package cl.streambox.tv;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.Dialog;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.Bundle;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.util.Log;
import android.util.TypedValue;
import android.view.KeyEvent;
import android.view.View;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;
import android.window.OnBackInvokedDispatcher;

import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.TrackSelectionOverride;
import androidx.media3.common.Tracks;
import androidx.media3.common.VideoSize;
import androidx.media3.common.text.Cue;
import androidx.media3.common.text.CueGroup;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.okhttp.OkHttpDataSource;
import androidx.media3.datasource.HttpDataSource;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.Renderer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.exoplayer.source.MediaSource;
import androidx.media3.exoplayer.video.MediaCodecVideoRenderer;
import androidx.media3.ui.PlayerView;

import okhttp3.OkHttpClient;

import java.net.URI;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Capas sobre el video: carga, OSD, logo, avisos y pantalla de error.
 * Capa de MainActivity (separada en la 0.6.03; el código se movió tal cual).
 */
@UnstableApi
abstract class MainOverlays extends MainPlayback {
    void showPlaylistError(String detail) {
        loadFailed = true;
        if (playbackErrorOverlay != null) {
            clearResourceWarning();
            stopLoadingTextAnimation();
            if (loadingPanel != null) loadingPanel.setVisibility(View.GONE);
            showPlaylistErrorScreen(detail);
            return;
        }
        clearResourceWarning();
        stopLoadingTextAnimation();
        loadingPanel.setVisibility(View.VISIBLE);
        if (loadingProgress != null) loadingProgress.setVisibility(View.GONE);
        loadingText.animate().cancel();
        loadingText.setAlpha(1f);
        loadingText.setTranslationY(0f);
        String message = getString(R.string.playlist_error);
        if (detail != null && !AppStrings.isBlank(detail)) {
            message += " · " + SafePlaybackText.detail(detail.replace('\n', ' '));
        }
        loadingText.setText(message);
    }

    void clearResourceWarning() {
        mainHandler.removeCallbacks(hideResourceWarning);
        resourceWarningVisible = false;
        resourceWarningUntilElapsedRealtime = 0L;
        // Sin aviso no hay sombra sobre el video y el rótulo vuelve a blanco al 62 %.
        if (loadingShadow != null) loadingShadow.setVisibility(View.GONE);
        if (loadingKicker != null) {
            loadingKicker.setText(R.string.loading_kicker);
            loadingKicker.setTextColor(0x9EFFFFFF);
        }
    }

    /**
     * Rótulo de la carga: «Conectando» blanco al 62 %, o «Señal inestable» en ámbar
     * {@code #FFC266} con su sombra ovalada detrás, solo sobre el video.
     */
    void setLoadingKickerUnstable(boolean unstable) {
        if (loadingKicker != null) {
            loadingKicker.setText(unstable
                    ? R.string.loading_kicker_unstable : R.string.loading_kicker);
            loadingKicker.setTextColor(unstable ? 0xFFFFC266 : 0x9EFFFFFF);
            loadingKicker.setVisibility(View.VISIBLE);
        }
        if (loadingShadow != null) {
            loadingShadow.setVisibility(unstable ? View.VISIBLE : View.GONE);
        }
    }

    void resetResourceWarningState() {
        clearResourceWarning();
        resourceWarningCooldownUntilElapsedRealtime = 0L;
        bufferWarningConditionActive = false;
        memoryWarningSamples = 0;
        memoryWarningCondition = PlaybackResourceWarningPolicy.Type.NONE;
    }

    boolean showResourceWarning(
            PlaybackResourceWarningPolicy.Type type,
            PlaybackBufferManager.Snapshot snapshot,
            int memoryPressureLevel
    ) {
        if (type == PlaybackResourceWarningPolicy.Type.NONE
                || playbackChannel == null
                || !playbackHasStarted
                || settingsOpen
                || loadFailed
                || !hasWindowFocus()
                || playbackAutoRecoveryInFlight
                || playbackRecoveryFailed) {
            return false;
        }
        long now = SystemClock.elapsedRealtime();
        if (now < resourceWarningCooldownUntilElapsedRealtime) return false;

        int messageId;
        switch (type) {
            case BUFFER:
                messageId = R.string.resource_warning_buffer;
                break;
            case MEMORY_CRITICAL:
                messageId = R.string.resource_warning_memory_critical;
                break;
            case MEMORY:
                messageId = R.string.resource_warning_memory;
                break;
            default:
                return false;
        }

        clearResourceWarning();
        showLoadingState(getString(messageId));
        resourceWarningVisible = true;
        setLoadingKickerUnstable(true);
        resourceWarningUntilElapsedRealtime = now + RESOURCE_WARNING_VISIBLE_MS;
        resourceWarningCooldownUntilElapsedRealtime =
                now + RESOURCE_WARNING_COOLDOWN_MS;
        mainHandler.postDelayed(hideResourceWarning, RESOURCE_WARNING_VISIBLE_MS);

        Log.w(
                RESOURCE_HEALTH_TAG,
                "warning type=" + type
                        + " bufferedMs=" + snapshot.bufferedDurationMs
                        + " heap=" + snapshot.heapPercent() + "%"
                        + " allocator=" + snapshot.allocatorPercent() + "%"
                        + " pressure=" + memoryPressureLevel
        );
        return true;
    }

    void updateResourceWarnings(int playbackState) {
        if (player == null || playbackChannel == null || settingsOpen || loadFailed
                || !playbackHasStarted || playbackResolutionTask != null
                || playbackAutoRecoveryInFlight || playbackRecoveryFailed) {
            return;
        }

        long now = SystemClock.elapsedRealtime();
        boolean userPaused = !player.getPlayWhenReady() && !player.isPlaying();
        if (userPaused) {
            bufferWarningConditionActive = false;
            memoryWarningSamples = 0;
            memoryWarningCondition = PlaybackResourceWarningPolicy.Type.NONE;
            return;
        }
        boolean loading = playbackState == Player.STATE_BUFFERING
                || playbackState == Player.STATE_IDLE
                || (playbackState == Player.STATE_READY && player.isLoading());
        PlaybackBufferManager.Snapshot snapshot = playbackBufferManager == null
                ? PlaybackBufferManager.Snapshot.EMPTY : playbackBufferManager.snapshot();

        boolean bufferWarning = PlaybackResourceWarningPolicy.isBufferWarning(
                playbackHasStarted,
                userPaused,
                loading,
                snapshot.bufferedDurationMs,
                playbackLoadingSinceElapsedRealtime,
                now
        );
        if (!bufferWarning) {
            bufferWarningConditionActive = false;
        } else if (!bufferWarningConditionActive
                && showResourceWarning(
                PlaybackResourceWarningPolicy.Type.BUFFER,
                snapshot,
                0
        )) {
            bufferWarningConditionActive = true;
        }

        PlaybackResourceWarningPolicy.Type memoryType =
                PlaybackResourceWarningPolicy.memoryType(
                        playbackHasStarted,
                        0,
                        snapshot.heapUsedBytes,
                        snapshot.heapMaxBytes,
                        snapshot.allocatedBytes,
                        snapshot.targetBytes
                );
        if (memoryType == PlaybackResourceWarningPolicy.Type.NONE) {
            memoryWarningSamples = 0;
            memoryWarningCondition = PlaybackResourceWarningPolicy.Type.NONE;
        } else {
            memoryWarningSamples = Math.min(2, memoryWarningSamples + 1);
        }
        if (memoryType != PlaybackResourceWarningPolicy.Type.NONE
                && memoryWarningSamples >= 2
                && (memoryWarningCondition == PlaybackResourceWarningPolicy.Type.NONE
                || (memoryType == PlaybackResourceWarningPolicy.Type.MEMORY_CRITICAL
                && memoryWarningCondition != PlaybackResourceWarningPolicy.Type.MEMORY_CRITICAL))) {
            if (showResourceWarning(memoryType, snapshot, 0)) {
                memoryWarningCondition = memoryType;
            }
        }
    }

    void handleMemoryPressure(int level) {
        // El índice live2 de Vavoo es estático y puede pesar varios MB; se
        // suelta en cuanto Android avisa. Se vuelve a descargar si hace falta.
        VavooSessionClient.clearMemoryCaches();
        if (playbackBufferManager != null) playbackBufferManager.onMemoryPressure(level);
        if (player == null || playbackChannel == null || !playbackHasStarted
                || settingsOpen || loadFailed || !hasWindowFocus()) return;
        if (!player.getPlayWhenReady() && !player.isPlaying()) return;

        PlaybackBufferManager.Snapshot snapshot = playbackBufferManager == null
                ? PlaybackBufferManager.Snapshot.EMPTY : playbackBufferManager.snapshot();
        PlaybackResourceWarningPolicy.Type type = PlaybackResourceWarningPolicy.memoryType(
                playbackHasStarted,
                level,
                snapshot.heapUsedBytes,
                snapshot.heapMaxBytes,
                snapshot.allocatedBytes,
                snapshot.targetBytes
        );
        if (type == PlaybackResourceWarningPolicy.Type.NONE) return;
        if (showResourceWarning(type, snapshot, level)) {
            memoryWarningSamples = 2;
            memoryWarningCondition = type;
        }
    }

    void showLoadingState(String message) {
        if (loadingPanel == null || isFinishing()) return;
        clearResourceWarning();
        loadingPanel.setVisibility(View.VISIBLE);
        // Pantalla negra (sin imagen todavía): todo lo que se ve encima, al 70 % (0.5.90).
        setBlackScreenDim(!hasRenderedVideoFrame());
        String safeMessage = SafePlaybackText.detail(message == null ? "" : message.trim());
        showModernLoadingStep(stripTrailingEllipsis(safeMessage));
    }

    void showResolutionProgress(ResolutionProgress progress) {
        if (progress == null || progress.getStage() == null) return;
        int current = progress.getCurrent();
        int total = progress.getTotal();
        String message;
        switch (progress.getStage()) {
            case SESSION:
                message = getString(R.string.loading_resolver_session);
                break;
            case CATALOG_REQUEST:
                message = getString(R.string.loading_resolver_catalog);
                break;
            case CATALOG_PAGE:
                message = getString(R.string.loading_resolver_catalog);
                break;
            case CATALOG_PARSED:
                message = getString(R.string.loading_resolver_catalog_parsed);
                break;
            case CATALOG_MATCHING:
                message = getString(R.string.loading_resolver_matching);
                break;
            case ALIAS_ATTEMPT:
                message = current > 0 && total > 1
                        ? getString(R.string.loading_resolver_alias, current, total)
                        : getString(R.string.loading_resolver_alias_unknown);
                break;
            case SOURCE_REQUEST:
                message = current > 0 && total > 1
                        ? getString(R.string.loading_resolver_source_request_count,
                        current,
                        total)
                        : getString(R.string.loading_resolver_source_request);
                break;
            case SOURCE_CANDIDATE:
                message = current > 0 && total > 1
                        ? getString(R.string.loading_resolver_candidate, current, total)
                        : getString(R.string.loading_resolver_candidate_unknown);
                break;
            case PAGE_REQUEST:
                message = getString(R.string.loading_resolver_page);
                break;
            case PAGE_PARSED:
                message = getString(R.string.loading_resolver_page_parsed);
                break;
            case TOKEN_REQUEST:
                message = getString(R.string.loading_resolver_token);
                break;
            case TOKEN_PARSED:
                message = getString(R.string.loading_resolver_token_parsed);
                break;
            case SOURCE_BUILDING:
                message = getString(R.string.loading_resolver_building);
                break;
            case HLS_PLAYLIST:
                message = getString(R.string.loading_hls_playlist);
                break;
            case HLS_VARIANT:
                message = getString(R.string.loading_hls_variant);
                break;
            case HLS_SEGMENT:
                message = getString(R.string.loading_validating_segment);
                break;
            case SOURCE_FOUND:
                message = getString(R.string.loading_resolver_source_ready);
                break;
            case CACHE_REUSED:
                message = getString(R.string.loading_resolver_cache_reused);
                break;
            default:
                return;
        }
        // Detailed endpoint information remains sanitized inside the progress
        // event for diagnostics, but the normal playback UI only shows the
        // short stage label. This keeps one stable, readable line and never
        // exposes a complete playback URL while a source is loading.
        showLoadingState(message);
    }

    void stopLoadingTextAnimation() {
        mainHandler.removeCallbacks(animateLoadingText);
        loadingAnimationScheduled = false;
        loadingMessageAnimating = false;
        loadingMessageBase = "";
        loadingDotCount = 0;
    }

    /**
     * Keep the three-dot slot in the text at all times. Only the dots change
     * visibility, so the fixed stage label does not move as the animation
     * advances while the TextView remains centered.
     */
    void renderAnimatedLoadingText() {
        if (loadingText == null) return;
        String dotSlot = "...";
        SpannableString rendered = new SpannableString(loadingMessageBase + dotSlot);
        int visibleDots = Math.min(Math.max(loadingDotCount, 0), dotSlot.length());
        if (visibleDots < dotSlot.length()) {
            rendered.setSpan(
                    new ForegroundColorSpan(Color.TRANSPARENT),
                    loadingMessageBase.length() + visibleDots,
                    loadingMessageBase.length() + dotSlot.length(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            );
        }
        loadingText.setText(rendered);
    }

    static String stripTrailingEllipsis(String value) {
        String result = value == null ? "" : value;
        while (result.endsWith("…")) result = result.substring(0, result.length() - 1);
        while (result.endsWith("...")) result = result.substring(0, result.length() - 3);
        return result.trim();
    }

    void hideLoadingState() {
        if (loadingKicker != null) loadingKicker.setVisibility(View.GONE);
        clearResourceWarning();
        stopLoadingTextAnimation();
        if (loadingPanel != null) loadingPanel.setVisibility(View.GONE);
        setBlackScreenDim(false);
    }

    /** Brillo del OSD y la carga sobre la pantalla negra (aprobado 2026-10-11): 70 %. */
    static final float BLACK_SCREEN_ALPHA = 0.7f;
    boolean blackScreenDimmed;

    void setBlackScreenDim(boolean dim) {
        if (dim == blackScreenDimmed) return;
        blackScreenDimmed = dim;
        float alpha = dim ? BLACK_SCREEN_ALPHA : 1f;
        for (View view : new View[]{channelOverlay, loadingPanel}) {
            if (view == null) continue;
            view.animate().cancel();
            // Con la Guía moderna abierta la carga no se ve (vuelve al cerrarla).
            float target = view == loadingPanel && guideCoversPlayback() ? 0f : alpha;
            if (dim) view.setAlpha(target);
            else view.animate().alpha(target).setDuration(250L).start();
        }
    }

    /** Guía moderna abierta: ni la carga ni el OSD se traslucen debajo (0.6.00). */
    boolean guideCoversPlayback() {
        // Opciones también (0.6.02): debajo del menú solo se ve el video.
        return isGuideVisible() || settingsOpen;
    }

    /**
     * Moderno: la onda anima la espera, así que el paso va sin puntos y entra con el
     * movimiento enfatizado de Material (sube y aparece). Mientras carga, el OSD se atenúa.
     */
    void showModernLoadingStep(String step) {
        if (loadingProgress != null) loadingProgress.setVisibility(View.VISIBLE);
        setLoadingKickerUnstable(resourceWarningVisible);
        if (step.equals(loadingMessageBase)) return;
        loadingMessageBase = step;
        loadingText.animate().cancel();
        loadingText.setText(step);
        loadingText.setAlpha(0f);
        loadingText.setTranslationY(dpToPx(5));
        loadingText.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(400L)
                .setInterpolator(new android.view.animation.PathInterpolator(0.2f, 0f, 0f, 1f))
                .start();
    }


    void hidePlaylistLoadingIfPlaybackPending() {
        if (playbackChannel != null) {
            boolean playbackPending = playbackResolutionTask != null
                    || player == null
                    || player.getPlaybackState() != Player.STATE_READY;
            if (playbackPending) return;
        }
        hideLoadingState();
    }
    /** Número del canal en el OSD; el moderno ya no muestra la categoría. El logo reemplaza al nombre. */
    void bindOsdChannel(int displayNumber, Channel channel) {
        channelNumber.setText(String.format(Locale.ROOT, "%03d", displayNumber));
        channelName.setText(channel.getName());
        if (osdEyebrow != null) {
            String eyebrow = String.format(Locale.ROOT, "%03d", displayNumber) + " · " + channel.getName();
            if (!AppStrings.isBlank(channel.getGroup())) eyebrow += " · " + channel.getGroup().trim();
            osdEyebrow.setText(eyebrow);
        }
    }

    SimpleDateFormat osdTimeFormat;
    Locale osdTimeLocale;

    /** Formato «HH:mm» del OSD, creado una vez (crearlo en cada zapeo costaba en la Hisense). */
    SimpleDateFormat osdTimeFormat() {
        Locale locale = Locale.getDefault();
        if (osdTimeFormat == null || !locale.equals(osdTimeLocale)) {
            osdTimeFormat = new SimpleDateFormat("HH:mm", locale);
            osdTimeLocale = locale;
        }
        osdTimeFormat.setTimeZone(java.util.TimeZone.getDefault());
        return osdTimeFormat;
    }

    /**
     * Programa vigente del canal: en RWND manda el tema observado en vivo (#86); si no hay bloque
     * sintético vigente (sin consulta, vencido o falló), el de la EPG ({@code Live}).
     */
    EpgProgramme currentProgrammeFor(Channel channel, long nowMillis) {
        if (RewindNowPlaying.isRewind(channel)) {
            EpgProgramme synthetic = RewindNowPlaying.findCurrent(rewindProgrammes, nowMillis);
            if (synthetic != null) return synthetic;
        }
        return epgData.findCurrent(channel.getTvgId(), nowMillis);
    }

    /** Vigente y siguientes: en RWND con tema en vivo, los bloques observados; si no, los de la EPG. */
    List<EpgProgramme> upcomingProgrammesFor(Channel channel, long nowMillis, int limit) {
        if (RewindNowPlaying.isRewind(channel)
                && RewindNowPlaying.findCurrent(rewindProgrammes, nowMillis) != null) {
            List<EpgProgramme> synthetic =
                    RewindNowPlaying.upcoming(rewindProgrammes, nowMillis, limit);
            if (!synthetic.isEmpty()) return synthetic;
        }
        return epgData.findUpcoming(channel.getTvgId(), nowMillis, limit);
    }

    void updateProgrammeInfo() {
        if (channels.isEmpty() || channelIndex < 0 || channelIndex >= channels.size()) return;
        Channel channel = channels.get(channelIndex);
        long now = System.currentTimeMillis();
        if (RewindNowPlaying.isRewind(channel)) requestRewindNowPlaying();
        EpgProgramme programme = currentProgrammeFor(channel, now);

        if (programme == null) {
            contentTitle.setText(AppStrings.isBlank(channel.getGroup())
                    ? getString(R.string.live_content)
                    : channel.getGroup());
            programmeTime.setVisibility(View.GONE);
            if (osdDescription != null) osdDescription.setVisibility(View.GONE);
            setOsdDetailLayout(false);
            if (osdNext != null) osdNext.setVisibility(View.GONE);
            liveProgress.setIndeterminate(true);
            updateProgrammeDetail();
            return;
        }

        contentTitle.setText(programme.getTitle());
        SimpleDateFormat timeFormat = osdTimeFormat();
        String timeRange = timeFormat.format(new Date(programme.getStartMillis()))
                + " – "
                + timeFormat.format(new Date(programme.getStopMillis()));
        String remaining = getString(R.string.guide_remaining,
                EpgGuideView.formatDuration(programme.getStopMillis() - now))
                .toUpperCase(Locale.forLanguageTag("es-CL"));
        // «QUEDAN 8 MIN» en cian (lo que estás viendo) y luego el horario tenue, sin «·».
        SpannableString timeText = new SpannableString(remaining + " " + timeRange);
        OsdLabelSpan.apply(this, timeText, remaining.length(), 0.14f, 0xFF00B8D9);
        programmeTime.setText(timeText);
        programmeTime.setVisibility(View.VISIBLE);

        String description = programme.getDescription();
        boolean descriptionVisible = false;
        if (osdDescription != null) {
            // Moderno (0.5.60): la descripción solo va en el detalle, que se abre con OK.
            osdDescription.setText(description);
            boolean blank = AppStrings.isBlank(description);
            if (blank) osdDescriptionOpen = false;
            descriptionVisible = !blank && osdDescriptionOpen;
            osdDescription.setVisibility(descriptionVisible ? View.VISIBLE : View.GONE);
        }
        setOsdDetailLayout(descriptionVisible);

        long duration = programme.getStopMillis() - programme.getStartMillis();
        int progress = duration <= 0 ? 0 : (int) Math.max(0, Math.min(1000,
                ((now - programme.getStartMillis()) * 1000L) / duration));
        liveProgress.setIndeterminate(false);
        liveProgress.setMax(1000);
        liveProgress.setProgress(progress);

        if (osdNext != null) {
            if (osdDescriptionOpen) osdNext.setVisibility(View.GONE);
            else bindOsdNext(channel, programme, timeFormat);
        }
        updateProgrammeDetail();
    }

    /** Con el detalle abierto cambian el velo y el aire sobre la fila del avance. */
    void setOsdDetailLayout(boolean descriptionVisible) {
        setOsdProgressTopMargin(descriptionVisible);
        View scrim = channelOverlay.findViewById(R.id.osd_scrim);
        if (scrim instanceof OsdScrimView) ((OsdScrimView) scrim).setDetail(descriptionVisible);
    }

    /** marginTop de la fila del avance en el OSD cerrado (osd_modern.xml), ritmo de 24 dp. */
    static final float OSD_PROGRESS_MARGIN_TOP_DP = 7.5f;

    /** Con el detalle abierto: el avance queda a 24 dp de la última línea de la descripción. */
    static final float OSD_PROGRESS_MARGIN_TOP_WITH_DESCRIPTION_DP = 12f;

    /** Solo con la descripción visible el avance baja de 7,5 a 12 dp; cerrado queda como en el XML. */
    void setOsdProgressTopMargin(boolean descriptionVisible) {
        if (programmeTime == null || !(programmeTime.getParent() instanceof View)) return;
        View row = (View) programmeTime.getParent();
        ViewGroup.LayoutParams params = row.getLayoutParams();
        if (!(params instanceof ViewGroup.MarginLayoutParams)) return;
        ViewGroup.MarginLayoutParams margins = (ViewGroup.MarginLayoutParams) params;
        int topMargin = dpToPx(descriptionVisible
                ? OSD_PROGRESS_MARGIN_TOP_WITH_DESCRIPTION_DP : OSD_PROGRESS_MARGIN_TOP_DP);
        if (margins.topMargin == topMargin) return;
        margins.topMargin = topMargin;
        row.setLayoutParams(margins);
    }

    /** «Después · 22:15 Programa», con la campana cyan si tiene recordatorio. */
    void bindOsdNext(Channel channel, EpgProgramme current, SimpleDateFormat timeFormat) {
        EpgProgramme next = null;
        if (RewindNowPlaying.isRewind(channel)) {
            // El siguiente observado en vivo reemplaza al Live de la EPG en «DESPUÉS» (#86).
            next = RewindNowPlaying.findNextAfter(rewindProgrammes, current.getStopMillis());
            if (next == null && RewindNowPlaying.findCurrent(rewindProgrammes,
                    current.getStartMillis()) == current) {
                // Sin el tema que sigue, el «Live» de la EPG desde que termina este (como la
                // Guía, que recorta ese bloque al final del tema).
                EpgProgramme live = epgData.findCurrent(channel.getTvgId(), current.getStopMillis());
                if (live != null && live.getStopMillis() > current.getStopMillis()) {
                    next = new EpgProgramme(live.getChannelId(), live.getTitle(),
                            current.getStopMillis(), live.getStopMillis(), live.getDescription());
                }
            }
        }
        if (next == null) {
            for (EpgProgramme candidate : epgData.findUpcoming(channel.getTvgId(),
                    current.getStopMillis(), 2)) {
                if (candidate.getStartMillis() >= current.getStopMillis()) {
                    next = candidate;
                    break;
                }
            }
        }
        if (next == null) {
            osdNext.setVisibility(View.GONE);
            return;
        }
        String prefix = getString(R.string.guide_next,
                timeFormat.format(new Date(next.getStartMillis())));
        // «DESPUÉS · 03:30» como etiqueta (mayúsculas espaciadas, tenue y más chica).
        prefix = prefix.toUpperCase(Locale.forLanguageTag("es-CL"));
        SpannableString text = new SpannableString(prefix + " " + next.getTitle());
        OsdLabelSpan.apply(this, text, prefix.length(), 0.2f, 0x73FFFFFF);
        osdNext.setText(text);
        refreshReminderIds();
        boolean reminded = reminderIds.contains(
                PlaybackPreferences.channelIdentity(channel) + "@" + next.getStartMillis());
        android.graphics.drawable.Drawable bell = null;
        if (reminded) {
            bell = getDrawable(R.drawable.ic_reminder_bell);
            if (bell != null) bell.setBounds(0, 0, dpToPx(10), dpToPx(10));
        }
        osdNext.setCompoundDrawablesRelative(bell, null, null, null);
        osdNext.setVisibility(View.VISIBLE);
    }

    void updateProgrammeDetail() {
        if (programmeDetailOverlay == null
                || programmeDetailOverlay.getVisibility() != View.VISIBLE
                || channels.isEmpty()
                || channelIndex < 0
                || channelIndex >= channels.size()) return;

        Channel channel = channels.get(channelIndex);
        long now = System.currentTimeMillis();
        SimpleDateFormat timeFormat = new SimpleDateFormat("HH:mm", Locale.getDefault());
        List<EpgProgramme> upcoming = upcomingProgrammesFor(channel, now, 3);
        EpgProgramme first = upcoming.isEmpty() ? null : upcoming.get(0);
        EpgProgramme current = first != null && first.getStartMillis() <= now ? first : null;

        if (first == null) {
            detailLive.setVisibility(View.GONE); // Moderno: sin «EN VIVO».
            detailLabel.setText(AppStrings.isBlank(channel.getGroup())
                    ? getString(R.string.live_content) : channel.getGroup());
            detailTitle.setText(R.string.epg_no_information);
            detailMeta.setText(channel.getName());
            detailProgress.setVisibility(View.GONE);
            detailDescription.setVisibility(View.GONE);
            detailSide.setVisibility(View.GONE);
            return;
        }

        detailLive.setVisibility(View.GONE);
        detailLabel.setText(current != null
                ? getString(R.string.light_epg_now)
                : getString(R.string.light_epg_next_at,
                        timeFormat.format(new Date(first.getStartMillis()))));
        detailTitle.setText(first.getTitle());
        String range = formatProgrammeRange(first, timeFormat);
        String duration = formatEpgDuration(first.getStopMillis() - first.getStartMillis());
        detailMeta.setText(current != null
                ? getString(R.string.detail_meta_live, range, duration,
                        formatEpgDuration(current.getStopMillis() - now))
                : getString(R.string.detail_meta, range, duration));
        if (current != null) {
            long total = current.getStopMillis() - current.getStartMillis();
            int progress = total <= 0 ? 0 : (int) Math.max(0, Math.min(1000,
                    ((now - current.getStartMillis()) * 1000L) / total));
            detailProgress.setMax(1000);
            detailProgress.setProgress(progress);
            detailProgress.setVisibility(View.VISIBLE);
        } else {
            detailProgress.setVisibility(View.GONE);
        }
        String description = first.getDescription();
        detailDescription.setText(description);
        detailDescription.setVisibility(description.isEmpty() ? View.GONE : View.VISIBLE);

        EpgProgramme next = upcoming.size() > 1 ? upcoming.get(1) : null;
        EpgProgramme after = upcoming.size() > 2 ? upcoming.get(2) : null;
        // Moderno (0.5.60): el detalle no muestra los próximos programas.
        detailSide.setVisibility(View.GONE);
        if (next != null) {
            detailNextLabel.setText(getString(R.string.light_epg_next_at,
                    timeFormat.format(new Date(next.getStartMillis()))));
            detailNextTitle.setText(next.getTitle());
        }
        detailAfterLabel.setVisibility(after == null ? View.GONE : View.VISIBLE);
        detailAfterTitle.setVisibility(after == null ? View.GONE : View.VISIBLE);
        if (after != null) {
            detailAfterLabel.setText(getString(R.string.light_epg_after_at,
                    timeFormat.format(new Date(after.getStartMillis()))));
            detailAfterTitle.setText(after.getTitle());
        }
    }

    String formatEpgDuration(long millis) {
        long totalMinutes = Math.max(1L, (millis + 59_999L) / 60_000L);
        int hours = (int) (totalMinutes / 60L);
        int minutes = (int) (totalMinutes % 60L);
        if (hours == 0) return getString(R.string.light_epg_minutes, minutes);
        if (minutes == 0) return getString(R.string.light_epg_hours, hours);
        return getString(R.string.light_epg_hours_minutes, hours, minutes);
    }

    static String formatProgrammeRange(
            EpgProgramme programme,
            SimpleDateFormat timeFormat
    ) {
        return timeFormat.format(new Date(programme.getStartMillis()))
                + " — "
                + timeFormat.format(new Date(programme.getStopMillis()));
    }

    void loadChannelLogo(Channel channel, boolean revalidate) {
        URI logoUri = channel.getLogoUri();
        // Sin logo: moderno muestra el nombre; clásico, las iniciales en el recuadro.
        String fallback = channel.getName();
        String expectedIdentity = PlaybackPreferences.channelIdentity(channel);
        long requestGeneration = ++logoRequestGeneration;
        boolean hasLogo = logoUri != null && ("http".equalsIgnoreCase(logoUri.getScheme())
                || "https".equalsIgnoreCase(logoUri.getScheme()));
        channelLogoFallback.setText(fallback);
        if (!expectedIdentity.equals(displayedLogoIdentity)) {
            finishLogoSizeAdjust(false);
            finishAudioSyncAdjust(false);
            displayedLogoBitmap = null;
            displayedLogoBelow = null;
            displayedLogoBelowSpec = null;
            displayedLogoKey = null;
            channelLogo.setImageDrawable(null);
            channelLogo.setColorFilter(null);
            displayedLogoIdentity = "";
            if (hasLogo) {
                // Con logo, el recuadro queda vacío hasta que llega (caché: unos cuadros).
                // Mostrar el nombre mientras tanto lo hacía parpadear al cambiar de canal.
                channelLogo.setVisibility(View.INVISIBLE);
                channelLogoFallback.setVisibility(View.GONE);
            } else {
                channelLogo.setVisibility(View.GONE);
                channelLogoFallback.setVisibility(View.VISIBLE);
                setOsdEyebrowTopMargin(dpToPx(OSD_LOGO_GAP_DP));
            }
        }
        if (!hasLogo) return;

        int expectedIndex = channelIndex;
        // Se carga con margen de sobra: el tamaño final lo fija el tamaño óptico.
        int targetWidthPx = osdLogoTargetWidthPx();
        int targetHeightPx = osdLogoTargetHeightPx();
        boolean shouldRevalidate = revalidate
                || logoRevalidatedThisSession.add(logoUri.toString());
        Future<?> previousTask = logoRequestTask;
        if (previousTask != null) previousTask.cancel(true);
        // Logo ya recortado y subido a la GPU (el de un vecino o uno reciente, 0.6.85): se
        // muestra en este mismo cuadro, sin leer el disco ni volver a recortarlo.
        String displayKey = osdLogoKey(logoUri, targetWidthPx, targetHeightPx);
        android.graphics.Bitmap ready = osdReadyLogos.get(displayKey);
        if (ready != null && ready.isRecycled()) {
            osdReadyLogos.remove(displayKey);
            ready = null;
        }
        if (ready != null) {
            showChannelLogo(ready, expectedIndex, expectedIdentity, requestGeneration);
        }
        prefetchNeighborLogos(targetWidthPx, targetHeightPx);
        String readyBelowKey = osdBelowKey(logoUri, targetWidthPx, targetHeightPx);
        boolean missingBelow = readyBelowKey != null
                && osdReadyLogos.get(readyBelowKey) == null;
        if (ready != null && !shouldRevalidate && !missingBelow) {
            logoRequestTask = null;
            return;
        }
        android.graphics.Bitmap alreadyShown = ready;
        logoRequestTask = logoCacheExecutor.submit(() -> {
            android.graphics.Bitmap cached = alreadyShown;
            if (cached == null) {
                cached = channelLogoCache.loadCached(
                        logoUri,
                        targetWidthPx,
                        targetHeightPx
                );
            }
            // Lo de abajo (ESPN 8 y Premium) baja en el mismo hilo y con el mismo destino de
            // tamaño que la fila. Si falta, el logo se ve igual que un ESPN normal.
            String belowKey = osdBelowKey(logoUri, targetWidthPx, targetHeightPx);
            android.graphics.Bitmap below = loadBelowLogo(
                    logoUri, targetWidthPx, targetHeightPx, false);
            if (below != null && belowKey != null) osdReadyLogos.put(belowKey, below);
            if (cached != null && alreadyShown == null) {
                android.graphics.Bitmap trimmedCached = LogoFit.trimForDisplay(cached, logoUri);
                if (trimmedCached != null) osdReadyLogos.put(displayKey, trimmedCached);
                mainHandler.post(() -> showChannelLogo(
                        trimmedCached,
                        expectedIndex,
                        expectedIdentity,
                        requestGeneration
                ));
            } else if (alreadyShown != null && below != null) {
                // La fila ya estaba lista (vecino/reciente) y ahora también llegó el texto.
                mainHandler.post(() -> showChannelLogo(
                        alreadyShown,
                        expectedIndex,
                        expectedIdentity,
                        requestGeneration
                ));
            }

            if (cached != null && !shouldRevalidate) return;
            // El texto de abajo se revisa igual que la fila: si no, seguiría el archivo viejo.
            android.graphics.Bitmap freshBelow = below == null
                    ? null : refreshBelowLogo(logoUri, targetWidthPx, targetHeightPx);
            if (freshBelow != null) {
                osdReadyLogos.put(belowKey, freshBelow);
                android.graphics.Bitmap row = osdReadyLogos.get(displayKey);
                if (row != null) {
                    mainHandler.post(() -> showChannelLogo(
                            row, expectedIndex, expectedIdentity, requestGeneration));
                }
            }
            try {
                ChannelLogoCache.RefreshResult refreshed = channelLogoCache.refreshIfChanged(
                        logoUri,
                        targetWidthPx,
                        targetHeightPx
                );
                if (cached != null && !refreshed.isChanged()) return;
                android.graphics.Bitmap trimmedRefreshed = LogoFit.trimForDisplay(refreshed.getBitmap(), logoUri);
                if (trimmedRefreshed != null) osdReadyLogos.put(displayKey, trimmedRefreshed);
                mainHandler.post(() -> showChannelLogo(
                        trimmedRefreshed,
                        expectedIndex,
                        expectedIdentity,
                        requestGeneration
                ));
            } catch (Exception ignored) {
                // El logo en caché ya mostrado permanece si falla la actualización. Sin caché
                // y sin red, el nombre ocupa el lugar del logo.
                if (cached == null) {
                    mainHandler.post(() -> showChannelLogoFallback(
                            expectedIndex, expectedIdentity, requestGeneration));
                }
            }
        });
    }

    static String osdLogoKey(URI logoUri, int widthPx, int heightPx) {
        return logoUri + "|" + widthPx + "x" + heightPx;
    }

    /** Clave con que se guarda el texto aparte de un logo, o null si no lleva. */
    static String osdBelowKey(URI logoUri, int widthPx, int heightPx) {
        URI belowUri = LogoFit.belowUri(logoUri);
        return belowUri == null ? null : osdLogoKey(belowUri, widthPx, heightPx);
    }

    /**
     * Baja el texto aparte con el mismo cargador y destino que la fila. Solo quita el margen
     * que agrega el cargador; el lienzo del archivo (con sus puntos de esquina) queda entero.
     */
    android.graphics.Bitmap loadBelowLogo(URI logoUri, int targetWidthPx, int targetHeightPx,
            boolean cachedOnly) {
        URI belowUri = LogoFit.belowUri(logoUri);
        if (belowUri == null) return null;
        try {
            android.graphics.Bitmap loaded = cachedOnly
                    ? channelLogoCache.loadCached(belowUri, targetWidthPx, targetHeightPx)
                    : channelLogoCache.load(belowUri, targetWidthPx, targetHeightPx);
            return LogoFit.canvasForDisplay(loaded);
        } catch (Exception ignored) {
            return null;
        }
    }

    /** El texto aparte ya actualizado, o null si no cambió o no hay red. */
    android.graphics.Bitmap refreshBelowLogo(URI logoUri, int targetWidthPx, int targetHeightPx) {
        URI belowUri = LogoFit.belowUri(logoUri);
        if (belowUri == null) return null;
        try {
            ChannelLogoCache.RefreshResult refreshed = channelLogoCache.refreshIfChanged(
                    belowUri, targetWidthPx, targetHeightPx);
            return refreshed.isChanged()
                    ? LogoFit.canvasForDisplay(refreshed.getBitmap()) : null;
        } catch (Exception ignored) {
            return null;
        }
    }

    /**
     * Deja listos (recortados y en la GPU) los logos del canal anterior y del siguiente, solo
     * desde la caché local y en el hilo de fondo (0.6.85): al zapear, el logo aparece en el
     * primer cuadro en vez de unos cuadros después. Nunca va a la red.
     */
    void prefetchNeighborLogos(int targetWidthPx, int targetHeightPx) {
        if (channels.size() < 2 || exiting || resourcesReleased) return;
        int size = channels.size();
        for (int delta : new int[] {1, -1}) {
            Channel neighbor = channels.get(((channelIndex + delta) % size + size) % size);
            URI neighborLogo = neighbor == null ? null : neighbor.getLogoUri();
            if (neighborLogo == null || !("http".equalsIgnoreCase(neighborLogo.getScheme())
                    || "https".equalsIgnoreCase(neighborLogo.getScheme()))) continue;
            String key = osdLogoKey(neighborLogo, targetWidthPx, targetHeightPx);
            if (osdReadyLogos.get(key) != null || !osdLogoPrefetching.add(key)) continue;
            try {
                prefetchExecutor.submit(() -> {
                    try {
                        android.graphics.Bitmap cached = channelLogoCache.loadCached(
                                neighborLogo, targetWidthPx, targetHeightPx);
                        if (cached == null) return;
                        android.graphics.Bitmap below = loadBelowLogo(
                                neighborLogo, targetWidthPx, targetHeightPx, true);
                        String belowKey = osdBelowKey(neighborLogo, targetWidthPx, targetHeightPx);
                        if (below != null && belowKey != null) osdReadyLogos.put(belowKey, below);
                        android.graphics.Bitmap trimmed = LogoFit.trimForDisplay(cached, neighborLogo);
                        if (trimmed != null) osdReadyLogos.put(key, trimmed);
                    } catch (Exception ignored) {
                        // Solo adelanta: el logo se carga igual al llegar al canal.
                    } finally {
                        osdLogoPrefetching.remove(key);
                    }
                });
            } catch (java.util.concurrent.RejectedExecutionException closed) {
                osdLogoPrefetching.remove(key);
                return;
            }
        }
    }

    void showChannelLogoFallback(int expectedIndex, String expectedIdentity,
            long requestGeneration) {
        if (requestGeneration != logoRequestGeneration
                || !isCurrentLogo(expectedIndex, expectedIdentity)
                || isFinishing()
                || expectedIdentity.equals(displayedLogoIdentity)) return;
        channelLogo.setVisibility(View.GONE);
        channelLogoFallback.setVisibility(View.VISIBLE);
        setOsdEyebrowTopMargin(dpToPx(OSD_LOGO_GAP_DP));
    }

    void showChannelLogo(
            android.graphics.Bitmap bitmap,
            int expectedIndex,
            String expectedIdentity,
            long requestGeneration
    ) {
        if (requestGeneration != logoRequestGeneration
                || !isCurrentLogo(expectedIndex, expectedIdentity)
                || isFinishing()) return;
        Channel channel = expectedIndex >= 0 && expectedIndex < channels.size()
                ? channels.get(expectedIndex) : null;
        URI channelLogoUri = channel == null ? null : channel.getLogoUri();
        // El texto aparte se busca antes de medir: sizeModernLogo ya lo compone si está.
        displayedLogoBelowSpec = LogoFit.below(channelLogoUri);
        displayedLogoBelow = null;
        if (displayedLogoBelowSpec != null) {
            int targetWidthPx = osdLogoTargetWidthPx();
            int targetHeightPx = osdLogoTargetHeightPx();
            String belowKey = osdBelowKey(channelLogoUri, targetWidthPx, targetHeightPx);
            android.graphics.Bitmap below = belowKey == null ? null : osdReadyLogos.get(belowKey);
            if (below != null && !below.isRecycled()) displayedLogoBelow = below;
        }
        // Fija tamaño, escala y bitmap mostrado (los apilados llevan texto achicado debajo).
        sizeModernLogo(bitmap);
        // Un wordmark negro sobre el OSD oscuro no se ve: se dibuja en blanco, conservando
        // la forma (la transparencia del bitmap).
        channelLogo.setColorFilter(LogoFit.isDarkMonochrome(bitmap)
                ? new android.graphics.PorterDuffColorFilter(android.graphics.Color.WHITE,
                        android.graphics.PorterDuff.Mode.SRC_IN)
                : null);
        channelLogo.setVisibility(View.VISIBLE);
        channelLogoFallback.setVisibility(View.GONE);
        displayedLogoIdentity = expectedIdentity;
        displayedLogoBitmap = bitmap;
        displayedLogoKey = channel == null ? null : LogoFit.logoKey(channelLogoUri);
    }

    /**
     * Tamaño óptico: la misma superficie visual para todos los logos (los UHD, igual de altos
     * que su versión normal), con la corrección por tinta y el ajuste a mano de ese logo.
     */
    /** Alto mínimo de channel_logo_frame en osd_modern.xml (minHeight). */
    static final float OSD_LOGO_FRAME_MIN_HEIGHT_DP = 42f;
    /** Hueco con que se mide si cabe el texto de abajo de un logo apilado. */
    static final float OSD_STACKED_ROOM_DP = 11f;
    /** Del pie visible del logo a la línea «027 · canal · categoría», igual para todos. */
    static final float OSD_LOGO_GAP_DP = 10f;
    /** Aire que queda entre el texto de abajo de un logo apilado y esa línea. */
    static final float OSD_STACKED_CLEARANCE_DP = 2f;

    /** Tamaño con que se pide el logo del OSD al cargador (con margen de sobra). */
    int osdLogoTargetWidthPx() {
        return dpToPx(LogoFit.OSD_LOGO_MAX_WIDTH_DP * 1.5f);
    }

    int osdLogoTargetHeightPx() {
        return dpToPx(LogoFit.OSD_LOGO_MAX_HEIGHT_DP * 2f);
    }

    void sizeModernLogo(android.graphics.Bitmap bitmap) {
        float[] size = LogoFit.opticalSize(bitmap,
                dpToPx(LogoFit.OSD_LOGO_AREA_WIDTH_DP) * (float) dpToPx(LogoFit.OSD_LOGO_AREA_HEIGHT_DP),
                dpToPx(LogoFit.OSD_LOGO_MAX_WIDTH_DP), dpToPx(LogoFit.OSD_LOGO_MAX_HEIGHT_DP));
        android.graphics.Bitmap shown = bitmap;
        android.graphics.Matrix matrix = null;
        int drawnTop = -1;
        LogoFit.Stacked stacked = LogoFit.stacked(bitmap);
        if (stacked != null) {
            // Apilados HBO: el cuadro mide exactamente lo que el del logo de su familia
            // (266×110) y la fila de letras se ubica ahí como FIT_CENTER ubicaría la del logo
            // base. El texto de abajo se dibuja en el hueco libre (achicado si no cabe), sin
            // contar en la medida: no se mueve el OSD.
            size = LogoFit.familyRowSize(bitmap,
                    dpToPx(LogoFit.OSD_LOGO_AREA_WIDTH_DP) * (float) dpToPx(LogoFit.OSD_LOGO_AREA_HEIGHT_DP),
                    dpToPx(LogoFit.OSD_LOGO_MAX_WIDTH_DP), dpToPx(LogoFit.OSD_LOGO_MAX_HEIGHT_DP),
                    osdLogoTargetWidthPx(), osdLogoTargetHeightPx());
        }
        int width = Math.max(1, Math.round(size[0]));
        int height = Math.max(1, Math.round(size[1]));
        if (stacked != null) {
            // Lo que FIT_CENTER hace con ESPN 7 (su bitmap tal como llega del cargador)...
            int[] family = stacked.familyBitmapSize(osdLogoTargetWidthPx(), osdLogoTargetHeightPx());
            float fit = Math.min(width / (float) family[0], height / (float) family[1]);
            float perFileX = fit * family[0] / stacked.familyWidth;
            float perFileY = fit * family[1] / stacked.familyHeight;
            // ...aplicado al logo apilado: el cargador ya lo recortó/escaló, así que se pasa de
            // sus píxeles a píxeles del archivo (alto y ancho conservan la proporción).
            float sourceScale = bitmap.getHeight() / (float) stacked.fileHeight;
            float scaleX = perFileX / sourceScale;
            float scaleY = perFileY / sourceScale;
            float scale = scaleY;
            int splitRows = stacked.splitRows(bitmap.getHeight());
            float top = (height - family[1] * fit) / 2f;
            float rowBottom = top + stacked.rowRows * perFileY;
            float frameHeight = Math.max(dpToPx(OSD_LOGO_FRAME_MIN_HEIGHT_DP), height);
            // Del borde de abajo de las letras a la línea «027 · …», menos un poco de aire.
            float budget = (frameHeight - height) / 2f + (height - rowBottom)
                    + dpToPx(OSD_STACKED_ROOM_DP) - dpToPx(OSD_STACKED_CLEARANCE_DP);
            // Entre las letras y el corte el hueco queda igual; lo que se achica es lo de abajo.
            float fixedGap = (splitRows - stacked.rowRows(bitmap.getHeight())) * scale;
            float natural = (bitmap.getHeight() - splitRows) * scale;
            // Los HBO apilados muestran su texto a tamaño oficial (escala 1); el resto se achica
            // si no cabe en el hueco.
            boolean hboStacked = LogoFit.isHboBitmap(bitmap);
            shown = LogoFit.stackedComposite(bitmap, splitRows,
                    LogoFit.stackedBelowScale(hboStacked, natural, budget - fixedGap));
            int scaledWidth = Math.max(1, Math.round(shown.getWidth() * scaleX));
            int scaledHeight = Math.max(1, Math.round(shown.getHeight() * scaleY));
            shown = LogoScaler.toSize(shown, scaledWidth, scaledHeight);
            matrix = new android.graphics.Matrix();
            drawnTop = Math.round(top);
            matrix.postTranslate(
                    Math.round((width - family[0] * fit) / 2f + stacked.contentLeft * perFileX),
                    drawnTop);
        } else if (bitmap != null) {
            int[] hboFile = LogoFit.hboRowFile(bitmap);
            if (hboFile != null) {
                // HBO, HBO 2 y HBO Plus comparten las letras: se escalan una vez con la misma
                // k y el sufijo va aparte, pegado a la derecha. Se dibuja 1:1 alineado a la
                // izquierda del cuadro (traslado x = 0), centrado en vertical.
                float k = size[1] / LogoFit.HBO_CANVAS_HEIGHT;
                int letterWidth = Math.max(1, Math.round(LogoFit.HBO_CANVAS_WIDTH * k));
                int letterHeight = Math.max(1, Math.round(LogoFit.HBO_CANVAS_HEIGHT * k));
                int suffixWidth = Math.max(0,
                        Math.round((hboFile[0] - LogoFit.HBO_CANVAS_WIDTH) * k));
                shown = LogoFit.hboRowForDisplay(bitmap, letterWidth, letterHeight,
                        suffixWidth, letterHeight);
                width = Math.max(width, shown.getWidth());
                height = Math.max(height, shown.getHeight());
                matrix = new android.graphics.Matrix();
                drawnTop = Math.round((height - shown.getHeight()) / 2f);
                matrix.postTranslate(0f, drawnTop);
            } else {
            // El bitmap se achica en la CPU a la medida óptica, que ya trae su proporción, y se
            // dibuja 1:1. Ajustarlo otra vez al cuadro redondeado le quitaba hasta 1 px de ancho.
            int exactWidth = width;
            int exactHeight = height;
            shown = LogoFit.exactForDisplay(bitmap, exactWidth, exactHeight);
            LogoFit.Below belowSpec = displayedLogoBelowSpec;
            android.graphics.Bitmap below = displayedLogoBelow;
            if (belowSpec != null && below != null && !below.isRecycled()) {
                // La fila ya está en su tamaño exacto: se copia sin volver a escalarla y lo de
                // abajo se agrega debajo, con el mismo factor de pantalla por píxel de archivo.
                // Va a su tamaño natural (hojas de logos aprobadas): la línea «027 · …» se corre
                // con el pie visible del logo, así que no hay tope de alto.
                int[] rowPixels = new int[exactWidth * exactHeight];
                shown.getPixels(rowPixels, 0, exactWidth, 0, 0, exactWidth, exactHeight);
                int belowWidth = below.getWidth();
                int belowHeight = below.getHeight();
                int[] belowPixels = new int[belowWidth * belowHeight];
                below.getPixels(belowPixels, 0, belowWidth, 0, 0, belowWidth, belowHeight);
                LogoFit.BelowComposite composite = LogoFit.composeBelow(
                        rowPixels, exactWidth, exactHeight, belowPixels, belowWidth, belowHeight,
                        belowSpec.gap, belowSpec.centerColumn, belowSpec.align,
                        Integer.MAX_VALUE);
                if (composite.width > 0 && composite.height > exactHeight) {
                    shown = android.graphics.Bitmap.createBitmap(composite.pixels,
                            composite.width, composite.height,
                            android.graphics.Bitmap.Config.ARGB_8888);
                    shown.prepareToDraw();
                    // Solo traslada (sin escalar): la fila queda donde la dejaría CENTER y el
                    // texto sale bajo la medida del cuadro, sin mover el OSD.
                    matrix = new android.graphics.Matrix();
                    drawnTop = Math.round((height - exactHeight) / 2f);
                    matrix.postTranslate(Math.round((width - exactWidth) / 2f), drawnTop);
                }
            }
            }
        }
        ViewGroup.LayoutParams logoParams = channelLogo.getLayoutParams();
        logoParams.width = width;
        logoParams.height = height;
        channelLogo.setLayoutParams(logoParams);
        if (matrix != null) {
            channelLogo.setScaleType(ImageView.ScaleType.MATRIX);
            channelLogo.setImageMatrix(matrix);
        } else {
            channelLogo.setScaleType(ImageView.ScaleType.CENTER);
        }
        android.graphics.drawable.Drawable current = channelLogo.getDrawable();
        if (!(current instanceof android.graphics.drawable.BitmapDrawable)
                || ((android.graphics.drawable.BitmapDrawable) current).getBitmap() != shown) {
            channelLogo.setImageBitmap(shown);
        }
        if (shown == null) return;
        if (drawnTop < 0) drawnTop = Math.round((height - shown.getHeight()) / 2f);
        int frameHeight = Math.max(dpToPx(OSD_LOGO_FRAME_MIN_HEIGHT_DP), height
                + channelLogoFrame.getPaddingTop() + channelLogoFrame.getPaddingBottom());
        setOsdEyebrowTopMargin(LogoFit.osdEyebrowMargin(frameHeight, height, drawnTop,
                shown.getHeight(), dpToPx(OSD_LOGO_GAP_DP)));
    }

    /** Aire entre el cuadro del logo y la línea «027 · …»; negativo si el logo no llena el cuadro. */
    void setOsdEyebrowTopMargin(int topMargin) {
        if (osdEyebrow == null) return;
        ViewGroup.LayoutParams params = osdEyebrow.getLayoutParams();
        if (!(params instanceof ViewGroup.MarginLayoutParams)) return;
        ViewGroup.MarginLayoutParams margins = (ViewGroup.MarginLayoutParams) params;
        if (margins.topMargin == topMargin) return;
        margins.topMargin = topMargin;
        osdEyebrow.setLayoutParams(margins);
    }

    // ---------------------------------------------------------------------------------
    // Tamaño del logo en vivo (0.5.60): Opciones › En reproducción › Tamaño del logo
    // ---------------------------------------------------------------------------------

    static final float LOGO_SIZE_STEP = 0.05f;

    void startLogoSizeAdjust() {
        if (logoSizeAdjust == null || channelLogoFrame == null
                || displayedLogoBitmap == null || displayedLogoKey == null || logoSizeAdjusting) return;
        logoSizeAdjusting = true;
        logoSizeKey = displayedLogoKey;
        logoSizeOriginal = LogoFit.userScale(logoSizeKey);
        logoSizeScale = logoSizeOriginal;
        showOverlay(true);
        int padding = dpToPx(8);
        channelLogoFrame.setBackgroundResource(R.drawable.logo_size_frame);
        channelLogoFrame.setPadding(padding, padding, padding, padding);
        logoSizeAdjust.setVisibility(View.VISIBLE);
        applyLogoSize();
    }

    void applyLogoSize() {
        LogoFit.setUserScale(logoSizeKey, logoSizeScale);
        if (displayedLogoBitmap != null) sizeModernLogo(displayedLogoBitmap);
        String value = getString(R.string.logo_size_value, Math.round(logoSizeScale * 100f));
        android.text.SpannableString styled = new android.text.SpannableString(value);
        for (int index = 0; index < value.length(); index++) {
            char c = value.charAt(index);
            if (c == '◀' || c == '▶') {
                styled.setSpan(new android.text.style.RelativeSizeSpan(0.5f), index, index + 1, 0);
                styled.setSpan(new android.text.style.ForegroundColorSpan(0x8CFFFFFF), index, index + 1, 0);
            }
        }
        logoSizeValue.setText(styled);
        positionLogoSizeAdjust();
    }

    /** El control va a la derecha del logo, centrado en su alto. */
    void positionLogoSizeAdjust() {
        if (logoSizeAdjust == null || channelLogoFrame == null
                || !(logoSizeAdjust.getParent() instanceof View)) return;
        int[] frame = new int[2];
        int[] parent = new int[2];
        channelLogoFrame.getLocationInWindow(frame);
        ((View) logoSizeAdjust.getParent()).getLocationInWindow(parent);
        float x = frame[0] - parent[0] + channelLogoFrame.getWidth() + dpToPx(20);
        float y = frame[1] - parent[1]
                + (channelLogoFrame.getHeight() - logoSizeAdjust.getHeight()) / 2f;
        if (logoSizeAdjust.getX() != x) logoSizeAdjust.setX(x);
        if (logoSizeAdjust.getY() != y) logoSizeAdjust.setY(y);
    }

    /** ◀ ▶ cambian de 5 en 5 %, ▼ vuelve al automático, OK guarda. Otra tecla cancela. */
    boolean handleLogoSizeKey(KeyEvent event) {
        int keyCode = event.getKeyCode();
        boolean ours = keyCode == KeyEvent.KEYCODE_DPAD_LEFT || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT
                || keyCode == KeyEvent.KEYCODE_DPAD_UP || keyCode == KeyEvent.KEYCODE_DPAD_DOWN
                || keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER;
        if (!ours) {
            // Atrás, cambio de canal u otra tecla: se deshace el ajuste y la tecla sigue su curso.
            // Si era Atrás, el callback de atrás (al soltar) no debe abrir «¿Salir de la app?»
            // (0.5.99): se marca como consumida; otra tecla no pasa por ese callback.
            if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                finishLogoSizeAdjust(false);
                markBackConsumedByPanel();
            }
            return false;
        }
        if (event.getAction() != KeyEvent.ACTION_DOWN) return true;
        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_LEFT:
                stepLogoSize(-LOGO_SIZE_STEP);
                return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                stepLogoSize(LOGO_SIZE_STEP);
                return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                logoSizeScale = 1f;
                applyLogoSize();
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
                if (event.getRepeatCount() == 0) finishLogoSizeAdjust(true);
                return true;
            default:
                return true;
        }
    }

    void stepLogoSize(float delta) {
        float next = Math.round((logoSizeScale + delta) * 20f) / 20f;
        logoSizeScale = Math.max(LogoFit.USER_SCALE_MIN, Math.min(LogoFit.USER_SCALE_MAX, next));
        applyLogoSize();
    }

    void finishLogoSizeAdjust(boolean save) {
        if (!logoSizeAdjusting) return;
        logoSizeAdjusting = false;
        if (save) LogoScales.save(this, logoSizeKey, logoSizeScale);
        else LogoFit.setUserScale(logoSizeKey, logoSizeOriginal);
        logoSizeAdjust.setVisibility(View.GONE);
        channelLogoFrame.setBackground(null);
        channelLogoFrame.setPadding(0, 0, 0, 0);
        if (displayedLogoBitmap != null) sizeModernLogo(displayedLogoBitmap);
        if (guideView != null) guideView.invalidate();
        mainHandler.removeCallbacks(hideOverlay);
        mainHandler.postDelayed(hideOverlay, OVERLAY_TIMEOUT_MS);
    }

    // ---------------------------------------------------------------------------------
    // Sincronía del audio sobre el video (0.6.31): Opciones › En reproducción › Sincronía
    // ---------------------------------------------------------------------------------

    void startAudioSyncAdjust() {
        if (audioSyncOverlay == null || audioSyncAdjusting
                || channelIndex < 0 || channelIndex >= channels.size()) return;
        audioSyncAdjusting = true;
        audioSyncOriginalMs = playbackPreferences.getAudioSyncMs(channels.get(channelIndex));
        audioSyncAdjustMs = audioSyncOriginalMs;
        // Solo el ajuste sobre el video: sin OSD.
        mainHandler.removeCallbacks(hideOverlay);
        hideOverlay.run();
        audioSyncOverlay.setVisibility(View.VISIBLE);
        applyAudioSyncAdjust();
    }

    void applyAudioSyncAdjust() {
        AudioSyncOffset.setMs(audioSyncAdjustMs); // se escucha al instante
        audioSyncValueView.setValue(AudioSyncOffset.label(audioSyncAdjustMs));
    }

    /** ◀ ▶ de a 20 ms, ▼ vuelve al original (0 ms), OK guarda. Otra tecla cancela. */
    boolean handleAudioSyncKey(KeyEvent event) {
        int keyCode = event.getKeyCode();
        boolean ours = keyCode == KeyEvent.KEYCODE_DPAD_LEFT || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT
                || keyCode == KeyEvent.KEYCODE_DPAD_UP || keyCode == KeyEvent.KEYCODE_DPAD_DOWN
                || keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER;
        if (!ours) {
            // Atrás lo cancela en el callback de atrás (handleBackAction), sin «¿Salir de la
            // app?»; otra tecla deshace el ajuste y sigue su curso.
            if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0
                    && !isBackKey(keyCode)) {
                finishAudioSyncAdjust(false);
            }
            return false;
        }
        if (event.getAction() != KeyEvent.ACTION_DOWN) return true;
        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                audioSyncAdjustMs = AudioSyncOffset.clampMs(audioSyncAdjustMs
                        + (keyCode == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1) * AudioSyncOffset.STEP_MS);
                applyAudioSyncAdjust();
                return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                audioSyncAdjustMs = 0;
                applyAudioSyncAdjust();
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
                if (event.getRepeatCount() == 0) finishAudioSyncAdjust(true);
                return true;
            default:
                return true;
        }
    }

    private static boolean isBackKey(int keyCode) {
        return keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_ESCAPE;
    }

    void finishAudioSyncAdjust(boolean save) {
        if (!audioSyncAdjusting) return;
        audioSyncAdjusting = false;
        if (save && channelIndex >= 0 && channelIndex < channels.size()) {
            playbackPreferences.rememberAudioSyncMs(channels.get(channelIndex), audioSyncAdjustMs);
            AudioSyncOffset.setMs(audioSyncAdjustMs);
        } else {
            AudioSyncOffset.setMs(audioSyncOriginalMs);
        }
        audioSyncOverlay.setVisibility(View.GONE);
    }

    boolean isCurrentLogo(int expectedIndex, String expectedIdentity) {
        if (expectedIndex != channelIndex || expectedIndex < 0 || expectedIndex >= channels.size()) {
            return false;
        }
        return expectedIdentity.equals(
                PlaybackPreferences.channelIdentity(channels.get(expectedIndex))
        );
    }

    int dpToPx(int dp) {
        return Math.max(1, Math.round(dp * getResources().getDisplayMetrics().density));
    }

    int dpToPx(float dp) {
        return Math.max(1, Math.round(dp * getResources().getDisplayMetrics().density));
    }

    int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    void setStatus(String text, int colorResource) {
        streamStatus.setText(text);
        statusDot.setTextColor(getColor(colorResource));
    }

    void showOverlay(boolean keepVisible) {
        // Moderno (0.5.95): con el selector abierto, el OSD del canal no compite con él; con la
        // Guía abierta tampoco (0.6.00: los pasos de carga lo volvían a mostrar debajo).
        if (isSourceSelectorVisible() || isGuideVisible() || settingsOpen) return;
        hideProgrammeDetail.run();
        mainHandler.removeCallbacks(hideProgrammeDetailWithOverlay);
        boolean appearing = channelOverlay.getVisibility() != View.VISIBLE || osdExiting;
        channelOverlay.setVisibility(View.VISIBLE);
        if (appearing) animateOsdIn();
        // Moderno: la hora y la fecha van dentro del OSD; el reloj aparte es del clásico.
        clock.setVisibility(View.GONE);
        updateDiagnosticsVisibility();
        maybeActivatePlaybackDiagnostics();
        updateDiagnostics();
        mainHandler.removeCallbacks(hideOverlay);
        if (!keepVisible) {
            mainHandler.postDelayed(hideOverlay, OVERLAY_TIMEOUT_MS);
        }
    }

    void showOverlayForChannelStart() {
        overlayAwaitingPlayback = true;
        boolean alreadyShown = channelOverlay.getVisibility() == View.VISIBLE && !osdExiting;
        showOverlay(true);
        // Otro canal con el OSD ya a la vista: su información entra de nuevo, escalonada.
        if (alreadyShown && channelIndex != osdAnimatedChannel) {
            long now = SystemClock.uptimeMillis();
            // Cambios seguidos (tecla mantenida o pulsaciones repetidas): si la entrada
            // anterior todavía se está animando, reiniciarla dejaría el nombre y el número
            // en alfa 0 la mayor parte del tiempo. Se actualiza al instante y se espera a
            // que el usuario se detenga para volver a animar.
            boolean rapid = zapPreviewPending
                    || now - osdChannelStartShownAtMs < OSD_SETTLE_WINDOW_MS;
            if (rapid) {
                settleOsdMotion();
            } else {
                animateOsdRefresh();
            }
        }
        osdChannelStartShownAtMs = SystemClock.uptimeMillis();
        osdAnimatedChannel = channelIndex;
    }

    /** Deja el OSD en reposo sin animar: el zapeo rápido necesita ver el canal al instante. */
    void settleOsdMotion() {
        for (View view : osdMotionViews(false)) Motion.settle(view);
    }

    /** Si el canal cambia otra vez dentro de esta ventana, el OSD no vuelve a animar. */
    static final long OSD_SETTLE_WINDOW_MS = 1_000L;
    long osdChannelStartShownAtMs;

    // ---- Movimiento del OSD (2026-11-14, animaciones B aprobadas) ----
    boolean osdExiting;
    int osdAnimatedChannel = -1;
    final Runnable finishOsdExit = () -> {
        if (!osdExiting) return;
        osdExiting = false;
        channelOverlay.setVisibility(View.GONE);
        clock.setVisibility(View.GONE);
        if (osdDescriptionOpen) hideProgrammeDetail.run();
        for (View view : osdMotionViews(true)) Motion.settle(view);
        updateDiagnosticsVisibility();
    };

    /** Partes del OSD moderno en el orden en que entran: logo, eyebrow, título, avance… */
    java.util.List<View> osdMotionViews(boolean withScrim) {
        java.util.List<View> views = new java.util.ArrayList<>();
        if (withScrim) views.add(channelOverlay.findViewById(R.id.osd_scrim));
        if (osdHero instanceof android.view.ViewGroup) {
            android.view.ViewGroup hero = (android.view.ViewGroup) osdHero;
            for (int index = 0; index < hero.getChildCount(); index++) views.add(hero.getChildAt(index));
        }
        views.add(channelOverlay.findViewById(R.id.channel_number));
        View clockBox = channelOverlay.findViewById(R.id.osd_clock);
        if (clockBox instanceof android.view.ViewGroup) {
            android.view.ViewGroup group = (android.view.ViewGroup) clockBox;
            for (int index = 0; index < group.getChildCount(); index++) views.add(group.getChildAt(index));
        }
        views.add(channelOverlay.findViewById(R.id.osd_tech));
        views.removeIf(java.util.Objects::isNull);
        return views;
    }

    void animateOsdIn() {
        mainHandler.removeCallbacks(finishOsdExit);
        osdExiting = false;
        osdAnimatedChannel = channelIndex;
        View scrim = channelOverlay.findViewById(R.id.osd_scrim);
        if (scrim != null) {
            scrim.setTranslationY(0f);
            scrim.setAlpha(0f);
            Motion.fadeTo(scrim, 1f, 400L, null);
        }
        Motion.staggerIn(osdMotionViews(false), dpToPx(22));
    }

    void animateOsdRefresh() {
        java.util.List<View> hero = new java.util.ArrayList<>();
        if (osdHero instanceof android.view.ViewGroup) {
            android.view.ViewGroup group = (android.view.ViewGroup) osdHero;
            for (int index = 0; index < group.getChildCount(); index++) hero.add(group.getChildAt(index));
        }
        hero.add(channelOverlay.findViewById(R.id.channel_number));
        hero.removeIf(java.util.Objects::isNull);
        Motion.staggerIn(hero, dpToPx(14));
    }

    @Override void animateOsdOut() {
        if (osdExiting) return;
        osdExiting = true;
        for (View view : osdMotionViews(true)) {
            if (view.getVisibility() == View.VISIBLE) Motion.exit(view, dpToPx(8), null);
        }
        mainHandler.removeCallbacks(finishOsdExit);
        mainHandler.postDelayed(finishOsdExit, Motion.EXIT_MS + 20L);
    }

    // ---- Velo del cambio de canal: el video viejo se apaga y el nuevo aparece ----
    View zapVeil;
    final Runnable liftZapVeil = () -> {
        if (zapVeil == null || zapVeil.getVisibility() != View.VISIBLE) return;
        // Zapeo rápido: el velo no se abre hasta abrir el canal elegido.
        if (zapPreviewPending) return;
        Motion.fadeTo(zapVeil, 0f, 450L, () -> zapVeil.setVisibility(View.GONE));
    };

    /** Al cambiar de canal: velo negro en 140 ms; se abre con el primer cuadro (o a los 6 s). */
    @Override void dropZapVeil() {
        if (zapVeil == null) zapVeil = findViewById(R.id.zap_veil);
        if (zapVeil == null) return;
        mainHandler.removeCallbacks(liftZapVeil);
        if (zapVeil.getVisibility() != View.VISIBLE) {
            zapVeil.setAlpha(0f);
            zapVeil.setVisibility(View.VISIBLE);
        }
        Motion.fadeTo(zapVeil, 1f, 140L, null);
        mainHandler.postDelayed(liftZapVeil, 6_000L);
    }

    @Override void liftZapVeilOnFirstFrame() {
        mainHandler.removeCallbacks(liftZapVeil);
        mainHandler.post(liftZapVeil);
    }

    boolean isProgrammeDetailVisible() {
        return osdDescriptionOpen || (programmeDetailOverlay != null
                && programmeDetailOverlay.getVisibility() == View.VISIBLE);
    }
    /** Aviso breve; el clásico sigue usando el Toast de Android. */
    void showNotice(int kind, int kickerId, String text, boolean longDuration) {
        if (noticeOverlay == null || noticeText == null) {
            Toast.makeText(this, text, longDuration ? Toast.LENGTH_LONG : Toast.LENGTH_SHORT).show();
            return;
        }
        boolean inGuide = isGuideVisible();
        String kicker = getString(kickerId);
        // Etiqueta 7,5 sp Medium con interletrado 0,2 al 55 % (como el OSD), aire de 9 dp
        // y mensaje 11 sp al 92 %: dentro de la Guía va en la línea de «Todos ▾» y fuera,
        // centrado abajo (mockup 22-aviso), con las mismas letras.
        android.text.SpannableStringBuilder line = new android.text.SpannableStringBuilder();
        String label = kicker.toUpperCase(Locale.forLanguageTag("es-CL"));
        line.append(label).append(' ').append(text);
        OsdLabelSpan.apply(this, line, label.length(), 0.2f, 0x8CFFFFFF, 9f);
        line.setSpan(new android.text.style.ForegroundColorSpan(0xEBFFFFFF),
                label.length() + 1, line.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        noticeText.setText(line);
        // Marca de 9 dp: relojito blanco si es recordatorio; si no, punto del color de hoy
        // centrado en ese mismo espacio (los avisos sin relojito siguen sin él). En la Guía
        // van 4 dp de aire (la etiqueta empieza a los 13 dp); fuera, 7 dp (mockup 22-aviso).
        int markSize = dpToPx(9);
        int dotColor = kind == NOTICE_WARN ? 0xFFFFC266
                : kind == NOTICE_PROGRESS ? 0xFF00B8D9 : 0xFF5BE9A0;
        GuideNoticeMark mark = new GuideNoticeMark(markSize, kind == NOTICE_REMINDER, dotColor);
        mark.setBounds(0, 0, markSize, markSize);
        noticeText.setCompoundDrawablesRelative(mark, null, null, null);
        noticeText.setCompoundDrawablePadding(dpToPx(inGuide ? 4 : 7));
        mainHandler.removeCallbacks(hideNotice);
        // Con la Guía visible el aviso va arriba a la derecha; fuera, donde siempre.
        applyNoticeLayout(inGuide);
        noticeOverlay.animate().cancel();
        boolean noticeAppearing = noticeOverlay.getVisibility() != View.VISIBLE || noticeOverlay.getAlpha() < 1f;
        noticeOverlay.setVisibility(View.VISIBLE);
        if (noticeAppearing && noticeText != null) {
            // Animaciones B: el texto baja con resorte mientras el aviso se funde.
            noticeText.setTranslationY(-dpToPx(14));
            noticeText.animate().translationY(0f).setDuration(Motion.ENTER_MS)
                    .setInterpolator(Motion.SPRING).start();
        }
        noticeOverlay.animate().alpha(1f).setDuration(Motion.FADE_IN_MS)
                .setInterpolator(Motion.EASE_OUT).start();
        mainHandler.postDelayed(hideNotice, longDuration ? 4_000L : 2_600L);
    }

    View noticeShade;
    View guideNoticeShade;

    /**
     * Posición del aviso según el modo. Fuera de la Guía: una línea centrada con la base
     * a 24 dp del borde inferior, sobre la sombra de `notice_overlay.xml`. Con la Guía
     * visible va en la línea de «Todos ▾»:
     * línea base a 36 dp del borde superior, alineado a la derecha a 36 dp del borde derecho,
     * con la sombra suave #020509 centrada en el aviso. Se rearma en cada aviso, así al volver
     * a mostrar uno fuera de la Guía no queda nada de esta posición.
     */
    private void applyNoticeLayout(boolean inGuide) {
        if (noticeOverlay == null || noticeText == null) return;
        if (noticeShade == null) noticeShade = noticeOverlay.findViewById(R.id.notice_shade_view);
        if (guideNoticeShade == null) {
            guideNoticeShade = noticeOverlay.findViewById(R.id.notice_guide_shade);
        }
        noticeOverlay.setTranslationY(0f);
        if (!inGuide) {
            FrameLayout.LayoutParams overlayParams = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dpToPx(170));
            overlayParams.gravity = Gravity.BOTTOM;
            noticeOverlay.setLayoutParams(overlayParams);
            FrameLayout.LayoutParams textParams = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            textParams.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
            // Línea base a 24 dp del borde inferior: el texto termina 24 dp menos su bajada.
            textParams.bottomMargin = dpToPx(24)
                    - noticeText.getPaint().getFontMetricsInt().descent;
            noticeText.setLayoutParams(textParams);
            if (noticeShade != null) noticeShade.setVisibility(View.VISIBLE);
            if (guideNoticeShade != null) guideNoticeShade.setVisibility(View.GONE);
            return;
        }

        FrameLayout.LayoutParams overlayParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dpToPx(80));
        overlayParams.gravity = Gravity.TOP;
        noticeOverlay.setLayoutParams(overlayParams);

        // Línea base a 36 dp del borde superior: el texto empieza a 36 dp menos su ascenso.
        int topMargin = dpToPx(36) + noticeText.getPaint().getFontMetricsInt().ascent;
        FrameLayout.LayoutParams textParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        textParams.gravity = Gravity.TOP | Gravity.RIGHT;
        textParams.topMargin = topMargin;
        textParams.rightMargin = dpToPx(36);
        noticeText.setLayoutParams(textParams);

        if (guideNoticeShade != null) {
            // Ancho del aviso ya armado (marca, etiqueta y mensaje) para centrar la sombra.
            int rootWidth = noticeOverlay.getWidth() > 0 ? noticeOverlay.getWidth()
                    : getResources().getDisplayMetrics().widthPixels;
            noticeText.measure(View.MeasureSpec.makeMeasureSpec(
                    Math.max(dpToPx(1), rootWidth - dpToPx(36)), View.MeasureSpec.AT_MOST),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            int noticeWidth = noticeText.getMeasuredWidth();
            int shadeSize = dpToPx(96);
            guideNoticeShade.setPivotX(shadeSize / 2f);
            guideNoticeShade.setPivotY(shadeSize / 2f);
            // Óvalo: radio vertical 48 dp y horizontal = medio aviso + 60 dp.
            guideNoticeShade.setScaleX(shadeSize > 0
                    ? (noticeWidth + dpToPx(120)) / (float) shadeSize : 1f);
            guideNoticeShade.setScaleY(1f);
            FrameLayout.LayoutParams shadeParams = new FrameLayout.LayoutParams(shadeSize, shadeSize);
            shadeParams.gravity = Gravity.TOP | Gravity.RIGHT;
            shadeParams.rightMargin = dpToPx(36) + noticeWidth / 2 - dpToPx(48);
            // Centrada 4 dp sobre la línea base del aviso.
            shadeParams.topMargin = dpToPx(32) - dpToPx(48);
            guideNoticeShade.setLayoutParams(shadeParams);
            guideNoticeShade.setVisibility(View.VISIBLE);
        }
        if (noticeShade != null) noticeShade.setVisibility(View.GONE);
    }

    /**
     * Marca del aviso (dentro y fuera de la Guía, y el relojito del recordatorio), en una
     * caja de 9 dp: relojito blanco (alfa 235) de 4,5 dp de radio y trazo de 1 dp —agujas
     * a las 12 y a las 3-4— o punto de 2,5 dp de radio centrado en la misma caja. La
     * TextView centra el dibujo sobre la línea, así el centro queda ~3,9 dp sobre la
     * línea base.
     */
    static final class GuideNoticeMark extends Drawable {
        private final int sizePx;
        private final boolean clock;
        private final int dotColor;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int alpha = 255;
        private android.graphics.ColorFilter colorFilter;

        GuideNoticeMark(int sizePx, boolean clock, int dotColor) {
            this.sizePx = sizePx;
            this.clock = clock;
            this.dotColor = dotColor;
        }

        @Override
        public void draw(Canvas canvas) {
            android.graphics.Rect bounds = getBounds();
            float cx = bounds.centerX();
            float cy = bounds.centerY();
            float radius = bounds.width() / 2f;
            paint.reset();
            paint.setAntiAlias(true);
            paint.setAlpha(alpha);
            paint.setColorFilter(colorFilter);
            if (clock) {
                // Trazo de 1 dp: la caja mide 9 dp.
                float stroke = bounds.width() / 9f;
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(stroke);
                paint.setStrokeCap(Paint.Cap.ROUND);
                paint.setColor(0xEBFFFFFF);
                canvas.drawCircle(cx, cy, radius - stroke / 2f, paint);
                canvas.drawLine(cx, cy, cx, cy - radius * 0.55f, paint);
                canvas.drawLine(cx, cy, cx + radius * 0.45f, cy + radius * 0.15f, paint);
            } else {
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(dotColor);
                canvas.drawCircle(cx, cy, bounds.width() * (2.5f / 9f), paint);
            }
        }

        @Override
        public int getIntrinsicWidth() {
            return sizePx;
        }

        @Override
        public int getIntrinsicHeight() {
            return sizePx;
        }

        @Override
        public void setAlpha(int alpha) {
            this.alpha = alpha;
        }

        @Override
        public void setColorFilter(android.graphics.ColorFilter colorFilter) {
            this.colorFilter = colorFilter;
        }

        @Override
        public int getOpacity() {
            return android.graphics.PixelFormat.TRANSLUCENT;
        }
    }

    boolean isPlaybackErrorVisible() {
        return playbackErrorOverlay != null && playbackErrorOverlay.getVisibility() == View.VISIBLE;
    }

    void hidePlaybackErrorScreen() {
        playbackErrorDeferred = false;
        if (playbackErrorOverlay == null || playbackErrorOverlay.getVisibility() != View.VISIBLE) return;
        playbackErrorOverlay.setVisibility(View.GONE);
    }

    /** Canal que no abrió o se cortó: logo, «SIN SEÑAL · 001 · TVN», causa y acciones. */
    void showPlaybackErrorScreen() {
        Channel channel = channels.isEmpty() || channelIndex < 0 || channelIndex >= channels.size()
                ? null : channels.get(channelIndex);
        playbackErrorIsPlaylist = false;
        liftZapVeilOnFirstFrame();
        mainHandler.removeCallbacks(hideOverlay);
        hideOverlay.run();
        android.graphics.drawable.Drawable logo = channelLogo == null ? null : channelLogo.getDrawable();
        playbackErrorLogo.setImageDrawable(logo);
        playbackErrorLogo.setVisibility(logo == null ? View.GONE : View.VISIBLE);
        String where = "";
        if (channel != null) {
            where = String.format(Locale.ROOT, "%03d",
                    publishedPlaybackCatalog.numberFor(channel, channelIndex + 1)) + " · " + channel.getName();
        }
        playbackErrorEyebrow.setText(warningEyebrow(getString(R.string.playback_error_no_signal), where));
        List<String> tried = channel == null ? Collections.emptyList() : triedSources(channel);
        if (tried.size() > 1) {
            playbackErrorTitle.setText(R.string.playback_error_title_all);
            playbackErrorMessage.setText(R.string.playback_error_all_message);
            // Cada nombre va seguido de un punto rosa de 4 dp (6 dp antes, 12 dp después),
            // centrado 3,5 dp sobre la línea base, como en el mockup 22-error-todas.
            android.text.SpannableStringBuilder line = new android.text.SpannableStringBuilder();
            TriedDotSpan dot = new TriedDotSpan(dpToPx(6), dpToPx(4), dpToPx(12), dpToPx(3.5f));
            for (String label : tried) {
                line.append(label);
                int start = line.length();
                line.append("●");
                line.setSpan(dot, start, start + 1, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            playbackErrorTried.setText(line);
            playbackErrorTried.setVisibility(View.VISIBLE);
        } else {
            playbackErrorTitle.setText(playbackHasStarted
                    ? R.string.playback_error_title_dropped : R.string.playback_error_title_open);
            playbackErrorMessage.setText(getString(playbackErrorCause(lastPlaybackDiagnosticCode))
                    + " " + getString(R.string.playback_error_suffix));
            playbackErrorTried.setVisibility(View.GONE);
        }
        String code = PlaybackDiagnosticCode.display(lastPlaybackDiagnosticCode);
        playbackErrorCode.setText(code.isEmpty() ? "" : getString(R.string.playback_error_code, code));
        playbackErrorSecondary.setText(R.string.playback_error_other_source);
        playbackErrorHint.setVisibility(View.VISIBLE);
        presentPlaybackErrorScreen();
    }

    void showPlaylistErrorScreen(String detail) {
        playbackErrorIsPlaylist = true;
        mainHandler.removeCallbacks(hideOverlay);
        hideOverlay.run();
        playbackErrorLogo.setVisibility(View.GONE);
        playbackErrorEyebrow.setText(warningEyebrow(getString(R.string.playback_error_no_connection),
                getString(R.string.playlist_error_kicker)));
        playbackErrorTitle.setText(R.string.playlist_error_title);
        playbackErrorMessage.setText(R.string.playlist_error_message);
        playbackErrorTried.setVisibility(View.GONE);
        playbackErrorCode.setText(detail == null || AppStrings.isBlank(detail) ? ""
                : SafePlaybackText.detail(detail.replace('\n', ' ')));
        playbackErrorSecondary.setText(R.string.playback_error_settings);
        // Sin ayuda visible, pero ocupando su sitio: las acciones quedan a 48 dp igual que
        // en el error de canal (mockup 22-error), no bajan al borde.
        playbackErrorHint.setVisibility(View.INVISIBLE);
        presentPlaybackErrorScreen();
    }

    void presentPlaybackErrorScreen() {
        if (playbackErrorHint != null) playbackErrorHint.setText(errorHintText());
        if (isGuideVisible() || settingsOpen) {
            playbackErrorDeferred = true;
            return;
        }
        playbackErrorDeferred = false;
        Date now = new Date();
        playbackErrorClock.setText(new SimpleDateFormat("HH:mm", Locale.getDefault()).format(now));
        playbackErrorDate.setText(new SimpleDateFormat("EEEE d 'de' MMMM",
                Locale.forLanguageTag("es-CL")).format(now));
        playbackErrorOverlay.setVisibility(View.VISIBLE);
        playbackErrorRetry.requestFocus();
        SceneDialog.applyAndAnchorWindow24Buttons(playbackErrorOverlay, playbackErrorRetry);
    }

    /** «▲ ▼ cambia de canal»: las flechas van a 7,5 sp, como en el mockup (DejaVu chico). */
    CharSequence errorHintText() {
        String hint = getString(R.string.playback_error_hint);
        android.text.SpannableStringBuilder text = new android.text.SpannableStringBuilder(hint);
        int words = hint.indexOf('c');
        if (words > 0) {
            text.setSpan(new android.text.style.RelativeSizeSpan(7.5f / 9f), 0, words,
                    android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return text;
    }

    /** «SIN SEÑAL · 001 · TVN»: estado en ámbar y el resto en blanco al 62 %. */
    CharSequence warningEyebrow(String state, String where) {
        android.text.SpannableStringBuilder text = new android.text.SpannableStringBuilder(state);
        text.setSpan(new android.text.style.ForegroundColorSpan(0xFFFFC266), 0, text.length(), 0);
        if (!AppStrings.isBlank(where)) {
            int start = text.length();
            text.append(" · ").append(where);
            text.setSpan(new android.text.style.ForegroundColorSpan(0x9EFFFFFF),
                    start, text.length(), 0);
        }
        return text;
    }

    /**
     * Punto rosa tras cada fuente probada en la pantalla de error: círculo de 4 dp al 85 %,
     * centrado {@code risePx} sobre la línea base, con el aire del mockup antes y después.
     * El alto de la línea no cambia (las métricas quedan las del texto de 10 sp).
     */
    private static final class TriedDotSpan extends android.text.style.ReplacementSpan {
        private final int gapBeforePx;
        private final int dotPx;
        private final int gapAfterPx;
        private final int risePx;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        TriedDotSpan(int gapBeforePx, int dotPx, int gapAfterPx, int risePx) {
            this.gapBeforePx = gapBeforePx;
            this.dotPx = dotPx;
            this.gapAfterPx = gapAfterPx;
            this.risePx = risePx;
        }

        @Override
        public int getSize(Paint paint, CharSequence text, int start, int end,
                           Paint.FontMetricsInt metrics) {
            return gapBeforePx + dotPx + gapAfterPx;
        }

        @Override
        public void draw(Canvas canvas, CharSequence text, int start, int end, float x, int top,
                         int y, int bottom, Paint paint) {
            this.paint.reset();
            this.paint.setAntiAlias(true);
            this.paint.setStyle(Paint.Style.FILL);
            this.paint.setColor(0xD9FF9A9A);
            canvas.drawCircle(x + gapBeforePx + dotPx / 2f, y - risePx, dotPx / 2f, this.paint);
        }
    }

    /**
     * Fuentes que la recuperación automática ya probó: con «Cambio automático» y respaldos,
     * al llegar aquí pasó por todas. Sin respaldos (o con el cambio apagado), solo una.
     */
    List<String> triedSources(Channel channel) {
        List<String> labels = new ArrayList<>();
        if (playbackPreferences == null || !playbackPreferences.isAutoBackupEnabled()) return labels;
        int backups = TvVooBackup.directBackupsOf(channel).size();
        if (backups == 0 && !TvVooBackup.hasTvVoo(channel)) return labels;
        labels.add(getString(R.string.source_selector_direct_label));
        if (TvVooBackup.hasTvVoo(channel)) {
            labels.add("TvVoo");
        } else if (backups == 1) {
            labels.add(getString(R.string.source_selector_backup_label));
        } else {
            for (int index = 0; index < backups; index++) {
                labels.add(getString(R.string.source_selector_backup_numbered_label, index + 1));
            }
        }
        return labels;
    }

    /** Frase según la familia del código (PPSSCCC, ver PlaybackDiagnosticCode). */
    static int playbackErrorCause(long code) {
        if (code <= 0) return R.string.playback_error_generic;
        if (code >= 1_000_000_000L) return R.string.playback_error_format;
        int subsystem = (int) (code / 100_000L);
        int cause = (int) (code % 1_000L);
        switch (subsystem) {
            case 30:
                if (cause == 401 || cause == 403) return R.string.playback_error_rejected;
                if (cause == 404 || cause == 410) return R.string.playback_error_not_found;
                if (cause >= 500 && cause <= 599) return R.string.playback_error_server;
                return R.string.playback_error_network;
            case 20:
                return R.string.playback_error_resolver;
            case 40:
                return R.string.playback_error_format;
            case 50:
                return R.string.playback_error_dropped;
            case 60:
                return R.string.playback_error_memory;
            default:
                return R.string.playback_error_generic;
        }
    }

    /** ◀ ▶ entre acciones, OK actúa; ▲ ▼ y el resto siguen su curso (cambiar de canal…). */
    boolean handlePlaybackErrorKey(KeyEvent event) {
        int keyCode = event.getKeyCode();
        boolean down = event.getAction() == KeyEvent.ACTION_DOWN;
        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_LEFT:
                if (down) playbackErrorRetry.requestFocus();
                return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (down) playbackErrorSecondary.requestFocus();
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
                if (down && event.getRepeatCount() == 0) {
                    boolean secondary = playbackErrorSecondary.isFocused();
                    hidePlaybackErrorScreen();
                    if (playbackErrorIsPlaylist) {
                        if (secondary) openSettings();
                        else refreshPlaylists(getPlaylistSources());
                    } else if (secondary) {
                        openPlaybackSourceSelector();
                    } else {
                        startPlaybackFromInput();
                    }
                }
                return true;
            default:
                if (isChannelNavigationKey(keyCode) && down) hidePlaybackErrorScreen();
                return false;
        }
    }
}
