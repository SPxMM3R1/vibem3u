package cl.streambox.tv;

import android.app.ActivityManager;
import android.app.Application;
import android.app.ApplicationExitInfo;
import android.app.Activity;
import android.os.Bundle;
import android.os.SystemClock;
import android.content.SharedPreferences;
import android.os.Build;
import android.util.Log;

import java.io.File;
import java.io.InputStream;
import java.util.List;

/**
 * Arranque de la app: guarda el informe de todo cierre (#110). Al caer por Java lo escribe el
 * manejador global de forma sincrónica y después deja que cierre el manejador anterior; los
 * cierres que no pasan por Java (ANR, nativo) se recogen al arrancar desde
 * {@code ApplicationExitInfo}. El envío a GitHub lo programa {@code CrashReportSender} tras
 * abrir el primer canal.
 */
public final class VibeApplication extends Application {
    private static final String PREFS = "crash_reports";
    private static final String KEY_LAST_EXIT = "last_exit_timestamp";

    @Override
    public void onCreate() {
        super.onCreate();
        installCrashHandler();
        startExitScan();
        registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override
            public void onActivityStarted(Activity activity) {
                AppForegroundTracker.get().activityStarted(
                        activity, SystemClock.elapsedRealtime());
            }

            @Override
            public void onActivityStopped(Activity activity) {
                AppForegroundTracker.get().activityStopped(
                        activity, SystemClock.elapsedRealtime());
            }

            @Override public void onActivityCreated(Activity activity, Bundle state) { }
            @Override public void onActivityResumed(Activity activity) { }
            @Override public void onActivityPaused(Activity activity) { }
            @Override public void onActivitySaveInstanceState(Activity activity, Bundle state) { }
            @Override public void onActivityDestroyed(Activity activity) { }
        });
    }

    /** Guarda el informe al caer y delega siempre en el manejador anterior (no traga el cierre). */
    private void installCrashHandler() {
        Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, throwable) -> {
            try {
                long now = System.currentTimeMillis();
                String report = CrashReports.buildReport(
                        BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE, BuildConfig.BUILD_TYPE,
                        Build.MANUFACTURER, Build.MODEL, Build.VERSION.SDK_INT, now,
                        thread == null ? "" : thread.getName(), throwable);
                CrashReports.writePending(
                        CrashReports.pendingDir(getFilesDir()), report, now);
                Log.i(CrashReports.LOG_TAG, "informe de cierre guardado");
            } catch (Throwable ignored) {
                // Guardar el informe nunca debe tapar el cierre original.
            } finally {
                if (previous != null) {
                    previous.uncaughtException(thread, throwable);
                }
            }
        });
    }

    /** En un hilo de fondo: leer {@code ApplicationExitInfo} y la traza ANR no compite con el arranque. */
    private void startExitScan() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return;
        new Thread(this::scanHistoricalExits, "crash-exit-scan").start();
    }

    private void scanHistoricalExits() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return;
        try {
            ActivityManager manager =
                    (ActivityManager) getSystemService(ACTIVITY_SERVICE);
            if (manager == null) return;
            SharedPreferences preferences = getSharedPreferences(PREFS, MODE_PRIVATE);
            long lastSeen = preferences.getLong(KEY_LAST_EXIT, 0L);
            List<ApplicationExitInfo> exits;
            try {
                exits = manager.getHistoricalProcessExitReasons(getPackageName(), 0, 5);
            } catch (Exception ignored) {
                return;
            }
            if (exits == null) return;

            File crashDir = CrashReports.pendingDir(getFilesDir());
            long newestSeen = lastSeen;
            for (ApplicationExitInfo exit : exits) {
                if (exit == null) continue;
                long timestamp = exit.getTimestamp();
                if (timestamp > newestSeen) newestSeen = timestamp;
                if (timestamp <= lastSeen) continue;
                int reason = exit.getReason();
                if (!CrashReports.isTrackedExitReason(reason)) continue;
                // Este cierre ya quedó guardado por el manejador Java de la vez anterior.
                if (reason == ApplicationExitInfo.REASON_CRASH
                        && CrashReports.hasNearbyPending(crashDir, timestamp)) {
                    continue;
                }
                String mainTrace = "";
                if (reason == ApplicationExitInfo.REASON_ANR) {
                    try (InputStream trace = exit.getTraceInputStream()) {
                        mainTrace = CrashReports.readMainSection(
                                trace, CrashReports.MAX_ANR_RAW_BYTES);
                    } catch (Exception ignored) {
                        mainTrace = "";
                    }
                }
                String report = CrashReports.buildExitReport(
                        BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE, BuildConfig.BUILD_TYPE,
                        Build.MANUFACTURER, Build.MODEL, Build.VERSION.SDK_INT, timestamp,
                        reason, exit.getStatus(), exit.getDescription(), mainTrace);
                try {
                    CrashReports.writePending(crashDir, report, timestamp);
                } catch (Exception ignored) {
                    // Sin disco no hay informe; el último visto igual avanza abajo.
                }
            }
            if (newestSeen > lastSeen) {
                preferences.edit().putLong(KEY_LAST_EXIT, newestSeen).commit();
            }
            if (!CrashReports.listPending(crashDir).isEmpty()) {
                Log.i(CrashReports.LOG_TAG, "informe de cierre guardado");
            }
        } catch (Throwable ignored) {
            // Recoger cierres viejos nunca debe tumbar el arranque.
        }
    }
}
