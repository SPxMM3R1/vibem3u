package cl.streambox.tv;

import android.app.Activity;
import android.app.Dialog;
import android.app.DownloadManager;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.os.Environment;
import android.os.Handler;
import android.os.SystemClock;
import android.util.Log;
import android.provider.Settings;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.core.content.FileProvider;

import java.io.File;
import java.security.MessageDigest;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ExecutorService;

final class AppUpdater {
    private static final String TAG = "VibeM3U-Update";
    static final int UNKNOWN_SOURCES_REQUEST = 1002;
    private static final String DOWNLOAD_PREFS = "vibem3u_update_download";
    private static final String DOWNLOAD_ID_KEY = "download_id";
    private static final String DOWNLOAD_FILE_KEY = "download_file";
    private static final long NO_DOWNLOAD_ID = -1L;
    /** No consultar GitHub más de una vez por minuto al volver el foco. */
    private static final long AUTO_RECHECK_MIN_MS = 60_000L;

    private final Activity activity;
    private final ExecutorService executor;
    private final Handler mainHandler;
    private final UpdateRepository repository = new UpdateRepository();

    private Dialog updateDialog;
    private UpdateInfo availableUpdate;
    private File pendingApk;
    private String deferredDialogMessage;
    private boolean autoCheckInFlight;
    private boolean autoCheckFailed;
    private long lastAutoCheckElapsedRealtime = -1L;
    private boolean manualCheckInProgress;
    private boolean downloading;
    private boolean installRequested;
    private boolean awaitingUnknownSources;
    private boolean hostResumed;
    private boolean destroyed;
    private boolean deferredThisSession;

    AppUpdater(Activity activity, ExecutorService executor, Handler mainHandler) {
        this.activity = activity;
        this.executor = executor;
        this.mainHandler = mainHandler;
    }

    interface CheckListener {
        void onUpdateAvailable(UpdateInfo update);
        void onUpToDate();
        void onError(Throwable error);
    }

    void checkForUpdates() {
        if (destroyed || autoCheckInFlight || lastAutoCheckElapsedRealtime >= 0L) return;
        startAutoCheck(SystemClock.elapsedRealtime());
    }

    /**
     * Al recuperar el foco: vuelve a consultar GitHub (con tope de 60 s), incluso si el intento
     * anterior falló. Mantiene «Más tarde» de esta sesión y no interfiere con una descarga o
     * instalación en curso.
     */
    void recheckAfterForeground() {
        if (destroyed || manualCheckInProgress || autoCheckInFlight || isInstallFlowActive()) {
            return;
        }
        long now = SystemClock.elapsedRealtime();
        if (!UpdateRecheckPolicy.shouldRecheck(
                lastAutoCheckElapsedRealtime, autoCheckFailed, now, AUTO_RECHECK_MIN_MS)) {
            return;
        }
        Log.i(TAG, "revisa actualización tras volver al primer plano");
        startAutoCheck(now);
    }

    private void startAutoCheck(long now) {
        autoCheckInFlight = true;
        autoCheckFailed = false;
        lastAutoCheckElapsedRealtime = now;
        runCheck(null, true);
    }

    void checkForUpdates(CheckListener listener) {
        if (manualCheckInProgress || destroyed) return;
        manualCheckInProgress = true;
        runCheck(listener, false);
    }

    boolean isInstallFlowActive() {
        return awaitingUnknownSources || installRequested || downloading;
    }

    private void runCheck(CheckListener listener, boolean automatic) {
        executor.submit(() -> {
            try {
                UpdateInfo update = repository.findAvailableUpdate(currentVersionName());
                mainHandler.post(() -> {
                    if (!automatic) manualCheckInProgress = false;
                    if (automatic) {
                        autoCheckInFlight = false;
                        autoCheckFailed = false;
                    }
                    if (destroyed) return;
                    if (update != null) availableUpdate = update;
                    restorePendingApk();
                    if (update == null) {
                        if (listener != null) {
                            if (availableUpdate != null) {
                                listener.onUpdateAvailable(availableUpdate);
                            } else {
                                listener.onUpToDate();
                            }
                        }
                        if (availableUpdate != null
                                && !deferredThisSession
                                && updateDialog == null
                                && canPresentDialog()) {
                            showUpdateDialog(availableUpdate, null);
                        }
                        return;
                    }
                    if (listener != null) listener.onUpdateAvailable(update);
                    if (canPresentDialog()
                            && !deferredThisSession
                            && updateDialog == null) {
                        showUpdateDialog(update, null);
                    }
                });
            } catch (Exception error) {
                mainHandler.post(() -> {
                    if (!automatic) manualCheckInProgress = false;
                    if (automatic) {
                        autoCheckInFlight = false;
                        autoCheckFailed = true;
                        Log.w(TAG, "no se pudo revisar la actualización", error);
                    }
                    if (!destroyed && listener != null) listener.onError(error);
                });
            }
        });
    }

    boolean onActivityResult(int requestCode) {
        if (requestCode != UNKNOWN_SOURCES_REQUEST) return false;
        awaitingUnknownSources = false;
        if (pendingApk == null || !pendingApk.isFile()) return true;

        if (activity.getPackageManager().canRequestPackageInstalls()) {
            launchInstaller(pendingApk);
        } else if (availableUpdate != null) {
            installRequested = false;
            deferredDialogMessage = activity.getString(R.string.update_permission_required);
        }
        return true;
    }

    void onHostResume() {
        hostResumed = true;
        restorePendingApk();
        if (awaitingUnknownSources && pendingApk != null && pendingApk.isFile()) {
            awaitingUnknownSources = false;
            if (activity.getPackageManager().canRequestPackageInstalls()) {
                launchInstaller(pendingApk);
                return;
            }
            installRequested = false;
            deferredDialogMessage =
                    activity.getString(R.string.update_permission_required);
        }

        if (installRequested && pendingApk != null && pendingApk.isFile()) {
            requestInstallPermissionOrLaunch();
            return;
        }

        if (availableUpdate != null && deferredDialogMessage != null) {
            String message = deferredDialogMessage;
            deferredDialogMessage = null;
            showUpdateDialog(availableUpdate, message);
        } else if (availableUpdate != null
                && updateDialog == null
                && !downloading
                && !deferredThisSession) {
            showUpdateDialog(availableUpdate, null);
        }
    }

    void onHostPause() {
        hostResumed = false;
    }

    void destroy() {
        destroyed = true;
        if (updateDialog != null) {
            updateDialog.dismiss();
            updateDialog = null;
        }
    }

    private void showUpdateDialog(UpdateInfo update, String statusMessage) {
        if (!canPresentDialog() || downloading) return;
        availableUpdate = update;
        if (updateDialog != null) updateDialog.dismiss();

        Dialog dialog;
        // Moderno: diálogo «escena» sobre el video (2026-10-03).
        dialog = SceneDialog.create(activity, R.layout.dialog_update);
        updateDialog = dialog;

        TextView message = dialog.findViewById(R.id.update_message);
        ProgressBar progress = dialog.findViewById(R.id.update_progress);
        View actions = dialog.findViewById(R.id.update_actions);
        Button laterButton = dialog.findViewById(R.id.update_later_button);
        Button installButton = dialog.findViewById(R.id.update_install_button);

        // Escena: el título dice la versión y el detalle cuánto pesa la descarga.
        TextView title = dialog.findViewById(R.id.update_title);
        if (title != null) {
            title.setText(activity.getString(R.string.update_scene_title, update.getVersionName()));
        }
        long size = update.getSizeBytes();
        String sceneMessage = size > 0
                ? activity.getString(R.string.update_scene_message, String.format(
                        java.util.Locale.forLanguageTag("es-CL"), "%.1f MB", size / 1_048_576.0))
                : activity.getString(R.string.update_scene_message_unknown);
        message.setText(statusMessage == null ? sceneMessage : statusMessage);
        progress.setVisibility(View.GONE);
        laterButton.setOnClickListener(view -> {
            deferredThisSession = true;
            dialog.dismiss();
            if (pendingApk == null || !pendingApk.isFile()) {
                downloadInBackground(update);
            }
        });
        installButton.setOnClickListener(view -> {
            if (pendingApk != null && pendingApk.isFile()) {
                installRequested = true;
                dialog.dismiss();
                requestInstallPermissionOrLaunch();
            } else {
                downloadAndInstall(update, message, progress, actions, laterButton, installButton);
            }
        });
        dialog.setOnShowListener(ignored -> installButton.requestFocus());
        dialog.setOnDismissListener(ignored -> {
            if (updateDialog == dialog) updateDialog = null;
        });

        Window window = dialog.getWindow();
        dialog.show();
        SceneDialog.hideSystemBars(dialog);
    }

    private void downloadAndInstall(
            UpdateInfo update,
            TextView message,
            ProgressBar progress,
            View actions,
            Button laterButton,
            Button installButton
    ) {
        if (downloading) return;
        clearDeferredDownload(true);
        downloading = true;
        installRequested = true;
        progress.setIndeterminate(update.getSizeBytes() <= 0);
        progress.setProgress(0);
        progress.setVisibility(View.VISIBLE);
        // Con la raya visible (borde superior a 52 dp) las acciones quedan 1 dp más abajo
        // que sin ella: su margen pasa de 15,5 a 17 dp y «Descargando» sube a base 66 dp.
        setUpdateActionsMargin(actions, 17f);
        message.setText(activity.getString(R.string.update_downloading, 0));
        setUpdateActionsDimmed(laterButton, installButton, true);

        executor.submit(() -> {
            try {
                File apk = repository.download(update, activity.getCacheDir(), percent ->
                        mainHandler.post(() -> {
                            if (destroyed || updateDialog == null) return;
                            progress.setIndeterminate(false);
                            progress.setProgress(percent);
                            message.setText(activity.getString(
                                    R.string.update_downloading,
                                    percent
                            ));
                        }));
                verifyDownloadedApk(apk);
                pendingApk = apk;
                mainHandler.post(() -> {
                    downloading = false;
                    if (!canUseActivity()) return;
                    if (updateDialog != null) updateDialog.dismiss();
                    if (hostResumed) requestInstallPermissionOrLaunch();
                });
            } catch (Exception error) {
                mainHandler.post(() -> {
                    downloading = false;
                    installRequested = false;
                    if (!canUseActivity()) return;
                    progress.setVisibility(View.GONE);
                    setUpdateActionsMargin(actions, 15.5f);
                    message.setText(activity.getString(
                            R.string.update_download_error,
                            shortMessage(error)
                    ));
                    setUpdateActionsDimmed(laterButton, installButton, false);
                    installButton.setText(R.string.retry);
                    installButton.requestFocus();
                });
            }
        });
    }

    /** Margen superior de las acciones: 15,5 dp normal y 17 dp con la raya visible. */
    private static void setUpdateActionsMargin(View actions, float marginDp) {
        if (actions == null) return;
        ViewGroup.LayoutParams params = actions.getLayoutParams();
        if (!(params instanceof ViewGroup.MarginLayoutParams)) return;
        float density = actions.getResources().getDisplayMetrics().density;
        ((ViewGroup.MarginLayoutParams) params).topMargin = Math.round(marginDp * density);
        actions.setLayoutParams(params);
    }

    /**
     * Al bajar, las dos acciones se apagan (Regular blanca al 35 %, sin foco); al volver
     * (error) recuperan el color y el peso según foco del estilo window24.
     */
    private void setUpdateActionsDimmed(Button laterButton, Button installButton, boolean dimmed) {
        for (Button button : new Button[] {laterButton, installButton}) {
            if (dimmed) button.clearFocus();
            button.setEnabled(!dimmed);
            if (dimmed) {
                button.setTextColor(0x59FFFFFF);
                button.setTypeface(AppFonts.regular(activity));
            } else {
                button.setTextColor(activity.getColorStateList(R.color.scene24_button_text));
                button.setTypeface(button.isFocused()
                        ? AppFonts.semiBold(activity) : AppFonts.regular(activity));
            }
        }
    }

    private void downloadInBackground(UpdateInfo update) {
        if (downloading || destroyed || update == null) return;
        if (pendingApk != null && pendingApk.isFile()) return;

        if (enqueueDeferredDownload(update)) {
            downloading = true;
            return;
        }

        downloading = true;
        executor.submit(() -> {
            try {
                File apk = repository.download(update, activity.getCacheDir(), percent -> {});
                verifyDownloadedApk(apk);
                mainHandler.post(() -> {
                    downloading = false;
                    if (destroyed) return;
                    pendingApk = apk;
                });
            } catch (Exception error) {
                Log.w(TAG, "Descarga de la actualización falló", error);
                mainHandler.post(() -> downloading = false);
            }
        });
    }

    private boolean enqueueDeferredDownload(UpdateInfo update) {
        DownloadManager manager = downloadManager();
        if (manager == null || update.getDownloadUri() == null) return false;

        File downloadDirectory = activity.getExternalFilesDir(
                Environment.DIRECTORY_DOWNLOADS
        );
        if (downloadDirectory == null) return false;

        String fileName = deferredDownloadFileName(update);
        File destination = new File(downloadDirectory, fileName);
        try {
            clearDeferredDownload(true);
            if (destination.isFile() && !destination.delete()) return false;

            DownloadManager.Request request = new DownloadManager.Request(
                    Uri.parse(update.getDownloadUri().toString())
            );
            request.setTitle(activity.getString(R.string.app_name));
            request.setDescription(
                    activity.getString(R.string.update_downloading_background)
            );
            request.setMimeType("application/vnd.android.package-archive");
            request.setNotificationVisibility(
                    DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED
            );
            request.setAllowedOverMetered(true);
            request.setAllowedOverRoaming(false);
            request.setDestinationInExternalFilesDir(
                    activity,
                    Environment.DIRECTORY_DOWNLOADS,
                    fileName
            );

            long downloadId = manager.enqueue(request);
            updateDownloadPreferences().edit()
                    .putLong(DOWNLOAD_ID_KEY, downloadId)
                    .putString(DOWNLOAD_FILE_KEY, fileName)
                    .apply();
            return true;
        } catch (Exception error) {
            Log.w(TAG, "Descarga diferida no válida", error);
            clearDeferredDownload(true);
            return false;
        }
    }

    private File findCompletedDeferredDownload() {
        SharedPreferences preferences = updateDownloadPreferences();
        long downloadId = preferences.getLong(DOWNLOAD_ID_KEY, NO_DOWNLOAD_ID);
        String fileName = preferences.getString(DOWNLOAD_FILE_KEY, "");
        if (downloadId == NO_DOWNLOAD_ID || AppStrings.isBlank(fileName)) return null;

        File downloadDirectory = activity.getExternalFilesDir(
                Environment.DIRECTORY_DOWNLOADS
        );
        if (downloadDirectory == null) return null;
        File destination = new File(downloadDirectory, fileName);
        DownloadManager manager = downloadManager();
        if (manager == null) return destination.isFile() ? destination : null;

        try (Cursor cursor = manager.query(
                new DownloadManager.Query().setFilterById(downloadId)
        )) {
            if (cursor == null || !cursor.moveToFirst()) {
                clearDeferredDownload(false);
                return destination.isFile() ? destination : null;
            }
            int status = cursor.getInt(cursor.getColumnIndexOrThrow(
                    DownloadManager.COLUMN_STATUS
            ));
            if (status == DownloadManager.STATUS_SUCCESSFUL && destination.isFile()) {
                downloading = false;
                return destination;
            }
            if (status == DownloadManager.STATUS_SUCCESSFUL) {
                clearDeferredDownload(true);
                return null;
            }
            if (status == DownloadManager.STATUS_FAILED) {
                clearDeferredDownload(true);
            }
            return null;
        } catch (Exception error) {
            Log.w(TAG, "Copia del APK descargado falló", error);
            return destination.isFile() ? destination : null;
        }
    }

    private DownloadManager downloadManager() {
        Object service = activity.getSystemService(Context.DOWNLOAD_SERVICE);
        return service instanceof DownloadManager ? (DownloadManager) service : null;
    }

    private SharedPreferences updateDownloadPreferences() {
        return activity.getSharedPreferences(DOWNLOAD_PREFS, Context.MODE_PRIVATE);
    }

    private void clearDeferredDownload(boolean deleteFile) {
        SharedPreferences preferences = updateDownloadPreferences();
        long downloadId = preferences.getLong(DOWNLOAD_ID_KEY, NO_DOWNLOAD_ID);
        String fileName = preferences.getString(DOWNLOAD_FILE_KEY, "");
        DownloadManager manager = downloadManager();
        if (manager != null && downloadId != NO_DOWNLOAD_ID) {
            try {
                manager.remove(downloadId);
            } catch (Exception ignored) {
                // The system download may already have been removed.
            }
        }
        if (deleteFile && !AppStrings.isBlank(fileName)) {
            File directory = activity.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
            if (directory != null) {
                File file = new File(directory, fileName);
                if (file.isFile()) file.delete();
            }
        }
        preferences.edit().clear().apply();
    }

    private boolean isDeferredDownloadFile(File file) {
        if (file == null) return false;
        String fileName = updateDownloadPreferences().getString(DOWNLOAD_FILE_KEY, "");
        File directory = activity.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
        if (directory == null || AppStrings.isBlank(fileName)) return false;
        return new File(directory, fileName).getAbsoluteFile().equals(file.getAbsoluteFile());
    }

    private static String deferredDownloadFileName(UpdateInfo update) {
        String tag = update.getTagName() == null ? "update" : update.getTagName();
        String safeTag = tag.replaceAll("[^A-Za-z0-9._-]", "_");
        return "VibeM3U-" + safeTag + ".apk";
    }

    private void requestInstallPermissionOrLaunch() {
        if (pendingApk == null || !pendingApk.isFile()) return;
        if (activity.getPackageManager().canRequestPackageInstalls()) {
            launchInstaller(pendingApk);
            return;
        }

        Intent settingsIntent = new Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:" + activity.getPackageName())
        );
        if (settingsIntent.resolveActivity(activity.getPackageManager()) == null) {
            installRequested = false;
            if (availableUpdate != null) {
                showUpdateDialog(
                        availableUpdate,
                        activity.getString(R.string.update_permission_unavailable)
                );
            }
            return;
        }
        awaitingUnknownSources = true;
        activity.startActivityForResult(settingsIntent, UNKNOWN_SOURCES_REQUEST);
    }

    private void launchInstaller(File apk) {
        try {
            Uri contentUri = FileProvider.getUriForFile(
                    activity,
                    activity.getPackageName() + ".fileprovider",
                    apk
            );
            Intent installIntent = new Intent(Intent.ACTION_INSTALL_PACKAGE);
            installIntent.setData(contentUri);
            installIntent.setClipData(ClipData.newRawUri("VibeM3U", contentUri));
            installIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            if (installIntent.resolveActivity(activity.getPackageManager()) == null) {
                throw new IllegalStateException("No hay un instalador de APK disponible.");
            }
            installRequested = false;
            activity.startActivity(installIntent);
        } catch (Exception error) {
            installRequested = false;
            if (availableUpdate != null && canUseActivity()) {
                String message = activity.getString(
                        R.string.update_download_error,
                        shortMessage(error)
                );
                if (canPresentDialog()) {
                    showUpdateDialog(availableUpdate, message);
                } else {
                    deferredDialogMessage = message;
                }
            }
        }
    }

    private void restorePendingApk() {
        File cached = pendingApk != null
                ? pendingApk
                : repository.completedApk(activity.getCacheDir());
        if (!cached.isFile()) cached = findCompletedDeferredDownload();
        if (cached == null || !cached.isFile()) {
            pendingApk = null;
            return;
        }

        try {
            String cachedVersion = verifyDownloadedApk(cached);
            if (availableUpdate != null
                    && UpdateRepository.isNewerVersion(
                    availableUpdate.getVersionName(),
                    cachedVersion
            )) {
                if (isDeferredDownloadFile(cached)) {
                    clearDeferredDownload(true);
                } else if (!cached.delete() && cached.isFile()) {
                    return;
                }
                pendingApk = null;
                return;
            }
            pendingApk = cached;
            if (availableUpdate == null) {
                availableUpdate = UpdateInfo.fromCachedApk(cachedVersion);
            }
        } catch (Exception error) {
            Log.w(TAG, "APK descargado no pasó la verificación", error);
            if (isDeferredDownloadFile(cached)) {
                clearDeferredDownload(true);
            } else if (cached.isFile()) {
                cached.delete();
            }
            pendingApk = null;
        }
    }

    private String verifyDownloadedApk(File apk) throws Exception {
        PackageManager packageManager = activity.getPackageManager();
        int flags = PackageManager.GET_SIGNING_CERTIFICATES;

        PackageInfo candidate = packageManager.getPackageArchiveInfo(apk.getAbsolutePath(), flags);
        PackageInfo installed = packageManager.getPackageInfo(activity.getPackageName(), flags);
        if (candidate == null || !activity.getPackageName().equals(candidate.packageName)) {
            throw new SecurityException("El APK no pertenece a VibeM3U.");
        }

        long candidateVersion = candidate.getLongVersionCode();
        long installedVersion = installed.getLongVersionCode();
        if (candidateVersion <= installedVersion) {
            throw new SecurityException("El APK no es una versión más reciente.");
        }

        Set<String> installedSigners = signerDigests(installed);
        Set<String> candidateSigners = signerDigests(candidate);
        if (installedSigners.isEmpty() || !installedSigners.equals(candidateSigners)) {
            throw new SecurityException("La firma del APK no coincide con la instalación.");
        }
        return candidate.versionName == null ? "" : candidate.versionName.trim();
    }

    private static Set<String> signerDigests(PackageInfo packageInfo) throws Exception {
        if (packageInfo.signingInfo == null) return new HashSet<>();
        Signature[] signatures = packageInfo.signingInfo.getApkContentsSigners();

        Set<String> result = new HashSet<>();
        if (signatures == null) return result;
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        for (Signature signature : signatures) {
            result.add(toHex(digest.digest(signature.toByteArray())));
        }
        return result;
    }

    private static String toHex(byte[] bytes) {
        StringBuilder result = new StringBuilder(bytes.length * 2);
        for (byte value : bytes) result.append(String.format("%02x", value & 0xff));
        return result.toString();
    }

    private boolean canUseActivity() {
        return !destroyed && !activity.isFinishing() && !activity.isDestroyed();
    }

    private String currentVersionName() {
        try {
            String versionName = activity.getPackageManager()
                    .getPackageInfo(activity.getPackageName(), 0)
                    .versionName;
            return versionName == null ? "0.0.0" : versionName;
        } catch (PackageManager.NameNotFoundException ignored) {
            return "0.0.0";
        }
    }

    private boolean canPresentDialog() {
        return hostResumed && canUseActivity();
    }

    private static String shortMessage(Throwable error) {
        String message = error == null ? null : error.getMessage();
        return message == null || AppStrings.isBlank(message) ? "Error desconocido." : message;
    }
}
