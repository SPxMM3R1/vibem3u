package cl.streambox.tv;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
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


import org.json.JSONException;

import java.io.IOException;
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
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Guía de programación.
 * Capa de MainActivity (separada en la 0.6.03; el código se movió tal cual).
 */
@UnstableApi
abstract class MainGuide extends MainOverlays {
    /** Antigüedad máxima de la EPG en memoria antes de revalidarla al abrir la Guía. */
    static final long GUIDE_EPG_MAX_AGE_MS = 5L * 60L * 1000L;
    /** Mínimo entre intentos de revalidar la EPG desde la Guía (no repite en bucle si falla). */
    static final long GUIDE_EPG_RETRY_MS = 5L * 60L * 1000L;
    /** Último chequeo correcto de la EPG desde la Guía (aunque el archivo no cambiara). */
    long guideEpgCheckedAtMillis;
    /** Último intento de revalidar la EPG desde la Guía. */
    long guideEpgAttemptAtMillis;
    /** Hay una revalidación de EPG lanzada desde la Guía en curso. */
    boolean guideEpgRefreshRunning;

    boolean isGuideVisible() {
        return guideView != null && guideView.getVisibility() == View.VISIBLE;
    }

    /**
     * ¿Toca revalidar la EPG al abrir la Guía? Solo si pasó {@link #GUIDE_EPG_MAX_AGE_MS} desde
     * que se aplicó o se comprobó, y no se intentó hace menos de {@link #GUIDE_EPG_RETRY_MS}.
     * La decisión es pura para poder probarla sin Android.
     */
    static boolean shouldRefreshGuideEpg(long nowMillis, long epgUpdatedAtMillis,
            long checkedAtMillis, long attemptAtMillis) {
        long freshAt = Math.max(epgUpdatedAtMillis, checkedAtMillis);
        if (nowMillis - freshAt < GUIDE_EPG_MAX_AGE_MS) return false;
        return attemptAtMillis <= 0L || nowMillis - attemptAtMillis >= GUIDE_EPG_RETRY_MS;
    }

    /** Guía completa: filas de canales y bloques de programas; OK abre el canal enfocado. */
    void openGuide() {
        if (channels.isEmpty() || guideView == null || settingsOpen || exiting) return;
        closePlaybackSourceSelector();
        // Con la pantalla de error a la vista (la tecla GUÍA llega igual): se guarda y vuelve
        // al cerrar la Guía, para que no quede encima de la grilla (0.6.01).
        if (isPlaybackErrorVisible()) {
            playbackErrorOverlay.setVisibility(View.GONE);
            playbackErrorDeferred = true;
        }
        // Moderno (0.5.99): la carga del canal no se trasluce detrás de la Guía; desde la 0.6.00
        // tampoco el OSD (se veía tenue bajo la grilla).
        if (loadingPanel != null) loadingPanel.setAlpha(0f);
        hideOverlay.run();
        mainHandler.removeCallbacks(hideProgrammeDetailWithOverlay);
        hideProgrammeDetail.run();
        mainHandler.removeCallbacks(hideOverlay);
        overlayAwaitingPlayback = false;
        hideOverlay.run();
        long now = System.currentTimeMillis();
        rebuildGuideFilters();
        guideFiltersFocused = false;
        guideNavigator = new EpgGuideNavigator(guideRows.size(), guidePlayingRow(), now);
        refreshReminderIds();
        guideOkDown = false;
        guideOkLongHandled = false;
        guideSurface.bind(guideSource, guideNavigator, now);
        guideView.setVisibility(View.VISIBLE);
        // RWND en vivo (#86): al abrir la Guía se consultan sus bloques si vencieron (sin bloquear).
        requestRewindNowPlaying();
        startGuideClock();
        // Animaciones B (2026-11-14): las filas suben escalonadas y el detalle entra de lado.
        if (guideView instanceof EpgGuideView) ((EpgGuideView) guideView).playOpenAnimation();
    }

    /** «Todos» más las categorías (grupos) de la lista, en el orden en que aparecen. */
    void rebuildGuideFilters() {
        String selected = guideFilterIndex > 0 && guideFilterIndex < guideFilters.size()
                ? guideFilters.get(guideFilterIndex) : null;
        guideFilters.clear();
        guideFilters.add(getString(R.string.guide_filter_all));
        Set<String> seen = new HashSet<>();
        for (Channel channel : channels) {
            String group = channel.getGroup();
            if (!AppStrings.isBlank(group) && seen.add(group.trim())) guideFilters.add(group.trim());
        }
        guideFilterIndex = selected == null ? 0 : Math.max(0, guideFilters.indexOf(selected));
        rebuildGuideRows();
    }

    void rebuildGuideRows() {
        guideRows.clear();
        String filter = guideFilterIndex > 0 && guideFilterIndex < guideFilters.size()
                ? guideFilters.get(guideFilterIndex) : null;
        for (int index = 0; index < channels.size(); index++) {
            String group = channels.get(index).getGroup();
            if (filter == null || (group != null && filter.equals(group.trim()))) guideRows.add(index);
        }
    }

    /** Fila del canal en reproducción dentro del filtro actual, o la primera. */
    int guidePlayingRow() {
        return Math.max(0, guideRows.indexOf(channelIndex));
    }

    /** Índice en {@link #channels} de una fila de la guía, o -1. */
    int guideChannelIndex(int row) {
        return row < 0 || row >= guideRows.size() ? -1 : guideRows.get(row);
    }

    Channel guideChannel(int row) {
        int index = guideChannelIndex(row);
        return index < 0 || index >= channels.size() ? null : channels.get(index);
    }

    void changeGuideFilter(int delta) {
        int next = Math.max(0, Math.min(guideFilters.size() - 1, guideFilterIndex + delta));
        if (next == guideFilterIndex) return;
        guideFilterIndex = next;
        rebuildGuideRows();
        long now = System.currentTimeMillis();
        guideNavigator = new EpgGuideNavigator(guideRows.size(), guidePlayingRow(), now);
        guideSurface.bind(guideSource, guideNavigator, now);
    }

    /** Logo de la guía: si no está en memoria se carga en segundo plano y se redibuja. */
    android.graphics.Bitmap guideLogo(Channel channel) {
        URI logoUri = channel.getLogoUri();
        if (logoUri == null || !("http".equalsIgnoreCase(logoUri.getScheme())
                || "https".equalsIgnoreCase(logoUri.getScheme()))) return null;
        String key = logoUri.toString();
        android.graphics.Bitmap bitmap = guideLogos.get(key);
        URI belowUri = LogoFit.below(logoUri) == null ? null : LogoFit.belowUri(logoUri);
        String belowKey = belowUri == null ? null : belowUri.toString();
        boolean rowReady = bitmap != null;
        boolean belowReady = belowKey == null || guideBelowLogos.get(belowKey) != null;
        boolean revalidateRow = !guideLogoRevalidatedThisSession.contains(key);
        boolean revalidateBelow = belowKey != null
                && !guideLogoRevalidatedThisSession.contains(belowKey);
        if (rowReady && belowReady && !revalidateRow && !revalidateBelow) return bitmap;
        if (!guideLogoRequests.add(key)) return bitmap;
        if (revalidateRow) guideLogoRevalidatedThisSession.add(key);
        if (revalidateBelow) guideLogoRevalidatedThisSession.add(belowKey);
        // HBO se pide a un destino amplio para no remuestrear sus apilados (miden hasta
        // 370×206): ahora se dibujan completos, con letras y texto a la misma escala.
        int width;
        int height;
        if (LogoFit.isHboFamily(logoUri)) {
            width = Math.max(osdLogoTargetWidthPx(), 400);
            height = Math.max(osdLogoTargetHeightPx(), 220);
        } else {
            width = dpToPx(90 * LogoFit.LOGO_SCALE);
            height = dpToPx(36 * LogoFit.LOGO_SCALE);
        }
        logoCacheExecutor.submit(() -> {
            android.graphics.Bitmap loaded = rowReady ? bitmap : null;
            if (loaded == null) {
                loaded = channelLogoCache.loadCached(logoUri, width, height);
                if (loaded == null) {
                    try {
                        loaded = channelLogoCache.load(logoUri, width, height);
                    } catch (Exception ignored) {
                        // Sin logo: la guía muestra el nombre del canal.
                    }
                }
            }
            android.graphics.Bitmap below = null;
            if (belowKey != null && !belowReady) {
                try {
                    below = channelLogoCache.loadCached(belowUri, width, height);
                    if (below == null) below = channelLogoCache.load(belowUri, width, height);
                } catch (Exception ignored) {
                    // Sin texto de abajo: se usa solo la fila.
                }
                below = LogoFit.canvasForDisplay(below);
            }
            android.graphics.Bitmap result = rowReady
                    ? bitmap : LogoFit.forGuideDisplay(LogoFit.trimForDisplay(loaded, logoUri), logoUri);
            android.graphics.Bitmap belowLoaded = below;
            mainHandler.post(() -> {
                boolean changed = false;
                if (!rowReady && result != null) {
                    guideLogos.put(key, result);
                    changed = true;
                }
                if (belowKey != null && belowLoaded != null) {
                    guideBelowLogos.put(belowKey, belowLoaded);
                    changed = true;
                }
                guideLogoRequests.remove(key);
                if (changed && isGuideVisible()) {
                    if (guideView instanceof EpgGuideView) ((EpgGuideView) guideView).invalidateScene();
                    else guideView.invalidate();
                }
            });
            if (!revalidateRow && !revalidateBelow) return;
            // La revisión va al final de la cola: si no, cada logo esperaría la red del
            // anterior y la Guía mostraría nombres mientras tanto.
            logoCacheExecutor.submit(() -> refreshGuideLogo(
                    revalidateRow ? logoUri : null, revalidateBelow ? belowUri : null,
                    width, height));
        });
        return bitmap;
    }

    /** Revisa en la red la fila y su texto de abajo; null = no toca revisarlo. */
    private void refreshGuideLogo(URI logoUri, URI belowUri, int width, int height) {
        // Primera vez por sesión: el OSD pudo haber bajado un logo nuevo, pero el render
        // guardado para la Guía (otro tamaño) sigue viejo. Se revalida sin ocultar lo que
        // ya se mostró; sin red queda lo que había.
        if (logoUri != null) {
            try {
                ChannelLogoCache.RefreshResult refreshed = channelLogoCache.refreshIfChanged(
                        logoUri, width, height);
                if (refreshed.isChanged()) {
                    android.graphics.Bitmap fresh = LogoFit.forGuideDisplay(
                            LogoFit.trimForDisplay(refreshed.getBitmap(), logoUri), logoUri);
                    if (fresh != null) {
                        mainHandler.post(() -> {
                            guideLogos.put(logoUri.toString(), fresh);
                            if (isGuideVisible()) {
                                if (guideView instanceof EpgGuideView) {
                                    ((EpgGuideView) guideView).invalidateScene();
                                } else {
                                    guideView.invalidate();
                                }
                            }
                        });
                    }
                }
            } catch (Exception ignored) {
                // Sin red se conserva el logo en caché.
            }
        }
        if (belowUri != null) {
            try {
                ChannelLogoCache.RefreshResult refreshed = channelLogoCache.refreshIfChanged(
                        belowUri, width, height);
                if (refreshed.isChanged()) {
                    android.graphics.Bitmap fresh = LogoFit.canvasForDisplay(
                            refreshed.getBitmap());
                    if (fresh != null) {
                        mainHandler.post(() -> {
                            guideBelowLogos.put(belowUri.toString(), fresh);
                            if (isGuideVisible()) {
                                if (guideView instanceof EpgGuideView) {
                                    ((EpgGuideView) guideView).invalidateScene();
                                } else {
                                    guideView.invalidate();
                                }
                            }
                        });
                    }
                }
            } catch (Exception ignored) {
                // Sin red se conserva el texto de abajo en caché.
            }
        }
    }

    /** Texto de abajo del logo en la Guía, si ya se cargó (lo pide {@link #guideLogo}). */
    android.graphics.Bitmap guideBelow(Channel channel) {
        LogoFit.Below spec = LogoFit.below(channel.getLogoUri());
        if (spec == null) return null;
        URI belowUri = LogoFit.belowUri(channel.getLogoUri());
        return belowUri == null ? null : guideBelowLogos.get(belowUri.toString());
    }

    /** Con la Guía abierta: la hora avanza sola en cada minuto y el clima se renueva si venció. */
    final Runnable guideClockTicker = this::startGuideClock;

    void startGuideClock() {
        mainHandler.removeCallbacks(guideClockTicker);
        if (!isGuideVisible() || exiting || resourcesReleased) return;
        long now = System.currentTimeMillis();
        String city = WeatherCity.saved(this);
        if (!city.equals(guideWeatherCity)) {
            // Cambió en Opciones: el clima de la otra ciudad ya no sirve.
            guideWeatherCity = city;
            guideWeather = null;
            guideWeatherRetryAtElapsed = 0L;
        }
        showGuideWeather(now);
        requestGuideWeather(now);
        // Una TV encendida todo el día conservaba la EPG de la mañana: al abrir la Guía (y cada
        // minuto mientras sigue abierta) se revalida solo la guía si está vieja. No toca listas ni
        // reproducción; si falla o no cambia, espera GUIDE_EPG_RETRY_MS antes de reintentar.
        refreshGuideEpgIfStale();
        guideSurface.refresh(now);
        mainHandler.postDelayed(guideClockTicker, 60_000L - now % 60_000L + 50L);
    }

    void showGuideWeather(long now) {
        if (!(guideView instanceof EpgGuideView)) return;
        GuideWeather weather = guideWeather;
        ((EpgGuideView) guideView).setWeather(
                weather != null && weather.showable(now) ? weather : null);
    }

    /** Ciudad (una vez al día) y clima (cada media hora) en segundo plano; un fallo solo lo oculta. */
    void requestGuideWeather(long now) {
        GuideWeather known = guideWeather;
        if (guideWeatherLoading || (known != null && !known.needsRefresh(now))) return;
        long elapsed = SystemClock.elapsedRealtime();
        if (guideWeatherRetryAtElapsed > elapsed) return;
        guideWeatherLoading = true;
        String city = guideWeatherCity;
        try {
            networkExecutor.execute(() -> {
                GuideWeather loaded = null;
                try {
                    loaded = loadGuideWeather(city, System.currentTimeMillis());
                } catch (IOException | JSONException | RuntimeException failed) {
                    Log.i("VibeM3U-Guide", "Clima no disponible: " + failed.getClass().getSimpleName());
                }
                GuideWeather result = loaded;
                mainHandler.post(() -> {
                    guideWeatherLoading = false;
                    if (!city.equals(guideWeatherCity)) {
                        // Se cambió de ciudad mientras llegaba la respuesta.
                        startGuideClock();
                        return;
                    }
                    if (result == null) {
                        guideWeatherRetryAtElapsed = SystemClock.elapsedRealtime() + GuideWeather.RETRY_MS;
                        return;
                    }
                    guideWeather = result;
                    if (isGuideVisible()) showGuideWeather(System.currentTimeMillis());
                });
            });
        } catch (java.util.concurrent.RejectedExecutionException closing) {
            guideWeatherLoading = false;
        }
    }

    private GuideWeather loadGuideWeather(String city, long now) throws IOException, JSONException {
        WeatherCity chosen = WeatherCity.fromJson(city);
        GuideWeather.Place place = chosen == null ? detectGuidePlace(now) : chosen.place;
        return GuideWeather.parseForecast(
                WeatherCity.fetch(GuideWeather.forecastUrl(place)), place.city, now);
    }

    private GuideWeather.Place detectGuidePlace(long now) throws IOException, JSONException {
        SharedPreferences saved = getSharedPreferences(WeatherCity.WEATHER_PREFS, MODE_PRIVATE);
        String placeJson = saved.getString(WeatherCity.KEY_PLACE, null);
        long age = now - saved.getLong(WeatherCity.KEY_PLACE_AT, 0L);
        if (placeJson == null || age < 0L || age >= GuideWeather.PLACE_TTL_MS) {
            try {
                String fresh = WeatherCity.fetch(GuideWeather.PLACE_URL);
                GuideWeather.parsePlace(fresh);
                placeJson = fresh;
                saved.edit().putString(WeatherCity.KEY_PLACE, fresh)
                        .putLong(WeatherCity.KEY_PLACE_AT, now).apply();
            } catch (IOException | JSONException failed) {
                // Mejor la ciudad de ayer que ninguna.
                if (placeJson == null) throw failed;
            }
        }
        return GuideWeather.parsePlace(placeJson);
    }

    void closeGuide() {
        mainHandler.removeCallbacks(guideClockTicker);
        // Sin RWND sonando, cerrada la Guía ya no se consulta su playlist en vivo (#86).
        if (!RewindNowPlaying.isRewind(playbackChannel)) {
            cancelRewindNowPlayingQuery();
            mainHandler.removeCallbacks(rewindNowPlayingTicker);
            rewindNowPlayingTickerScheduled = false;
        }
        if (guideView != null) guideView.setVisibility(View.GONE);
        if (guideView instanceof EpgGuideView) ((EpgGuideView) guideView).releaseSceneCache();
        if (loadingPanel != null) loadingPanel.setAlpha(blackScreenDimmed ? BLACK_SCREEN_ALPHA : 1f);
        // Después de lo que hizo cerrar la Guía: si eligió otro canal, playChannel ya descartó
        // el error pendiente y no se muestra nada.
        if (playbackErrorDeferred) mainHandler.post(showDeferredPlaybackError);
    }

    /**
     * Revalida solo la EPG en memoria cuando la Guía se abre con datos viejos: mismo flujo de
     * caché/ETag que la carga normal ({@code epgRepository}), sin recargar las M3U ni tocar la
     * reproducción. Si no cambió o falla, la Guía sigue con lo que había y no se reintenta hasta
     * {@link #GUIDE_EPG_RETRY_MS}. Al llegar datos nuevos se rehace la vista de la Guía abierta.
     */
    void refreshGuideEpgIfStale() {
        long now = System.currentTimeMillis();
        if (exiting || resourcesReleased || isFinishing()) return;
        if (epgDataByUrl.isEmpty() || activeEpgUrls.isEmpty()) return;
        if (!shouldRefreshGuideEpg(now, epgUpdatedAtMillis, guideEpgCheckedAtMillis,
                guideEpgAttemptAtMillis)) return;
        if (guideEpgRefreshRunning || listOneEpgInFlight > 0 || !deferredEpgUris.isEmpty()) return;
        guideEpgAttemptAtMillis = now;
        guideEpgRefreshRunning = true;
        final int generation = playlistGeneration;
        final List<String> urls = new ArrayList<>(activeEpgUrls);
        final AtomicInteger pending = new AtomicInteger(urls.size());
        final AtomicBoolean failed = new AtomicBoolean(false);
        Log.i("VibeM3U-Guide", "EPG de la Guía: revalidando " + urls.size() + " guía(s)");
        for (String url : urls) {
            boolean hadData = epgDataByUrl.containsKey(url);
            try {
                epgExecutor.submit(() -> refreshGuideEpgOne(url, hadData, generation, pending, failed));
            } catch (java.util.concurrent.RejectedExecutionException closed) {
                failed.set(true);
                if (pending.decrementAndGet() == 0) finishGuideEpgRefresh(true);
            }
        }
    }

    private void refreshGuideEpgOne(String url, boolean hadData, int generation,
            AtomicInteger pending, AtomicBoolean failed) {
        try {
            URI uri = URI.create(url);
            EpgData local = null;
            if (!hadData) {
                try {
                    local = epgRepository.loadCached(uri);
                } catch (Exception ignored) {
                    // Sin caché legible se intenta la descarga igual.
                }
            }
            // Si la guía ya está en memoria, descartar el snapshot guardado y reconstruirlo
            // completo cada 5 min era puro trabajo y memoria temporal. Solo se revalida.
            EpgRepository.LoadResult result =
                    epgRepository.downloadIfChanged(uri, !hadData && local == null);
            EpgData data = result.getData();
            if (data == null && !hadData) data = local;
            if (data != null && (result.isChanged() || !hadData)) {
                EpgData fresh = data;
                mainHandler.post(() -> applyGuideEpgData(url, fresh, generation));
            }
        } catch (Exception error) {
            failed.set(true);
            Log.i("VibeM3U-Guide", "EPG no se pudo revalidar: " + error.getClass().getSimpleName());
        } finally {
            if (pending.decrementAndGet() == 0) {
                boolean anyFailed = failed.get();
                mainHandler.post(() -> finishGuideEpgRefresh(anyFailed));
            }
        }
    }

    private void finishGuideEpgRefresh(boolean failed) {
        guideEpgRefreshRunning = false;
        if (!failed) {
            guideEpgCheckedAtMillis = System.currentTimeMillis();
            Log.i("VibeM3U-Guide", "EPG de la Guía: revalidada");
        } else {
            Log.i("VibeM3U-Guide", "EPG de la Guía: falló la revalidación");
        }
    }

    /** Aplica la EPG revalidada desde la Guía sin reconstruir listas ni tocar la reproducción. */
    private void applyGuideEpgData(String url, EpgData data, int generation) {
        if (generation != playlistGeneration || isFinishing()) return;
        if (!activeEpgUrls.contains(url)) return;
        epgDataByUrl.put(url, data == null ? EpgData.empty() : data);
        scheduleGuideEpgMerge(generation);
    }

    /** El mismo índice que arma MainActivity: EpgData.merge en segundo plano y aviso a la vista. */
    private void scheduleGuideEpgMerge(int generation) {
        String inputSignature = EpgData.mergeSignature(epgDataByUrl);
        if (inputSignature.equals(epgMergeInputSignature)) return;
        epgMergeInputSignature = inputSignature;
        final long mergeGeneration = ++epgMergeGeneration;
        final List<EpgData> snapshot = Collections.unmodifiableList(
                new ArrayList<>(epgDataByUrl.values()));
        epgMergeExecutor.submit(() -> {
            EpgData merged = EpgData.merge(snapshot);
            mainHandler.post(() -> {
                if (generation != playlistGeneration || mergeGeneration != epgMergeGeneration
                        || isFinishing()) return;
                epgData = merged;
                epgUpdatedAtMillis = System.currentTimeMillis();
                guideEpgCheckedAtMillis = epgUpdatedAtMillis;
                Log.i("VibeM3U-Guide", "EPG de la Guía actualizada: "
                        + merged.getProgrammeCount() + " programas");
                mainHandler.removeCallbacks(updateProgramme);
                updateProgramme.run();
                if (isGuideVisible() && guideView instanceof EpgGuideView) {
                    ((EpgGuideView) guideView).invalidateProgrammes();
                }
                if (guideSurface != null) guideSurface.refresh(System.currentTimeMillis());
            });
        });
    }

    final Runnable showDeferredPlaybackError = () -> {
        if (!playbackErrorDeferred || isGuideVisible() || settingsOpen || exiting) return;
        mainHandler.removeCallbacks(hideOverlay);
        hideOverlay.run();
        presentPlaybackErrorScreen();
    };

    final EpgGuideView.Source guideSource = new EpgGuideView.Source() {
        @Override public int rowCount() { return guideRows.size(); }

        @Override public String number(int row) {
            Channel channel = guideChannel(row);
            if (channel == null) return "";
            int number = publishedPlaybackCatalog.numberFor(channel, guideChannelIndex(row) + 1);
            return String.format(Locale.ROOT, "%03d", number);
        }

        @Override public String name(int row) {
            Channel channel = guideChannel(row);
            return channel == null ? "" : channel.getName();
        }

        @Override public String category(int row) {
            Channel channel = guideChannel(row);
            return channel == null || AppStrings.isBlank(channel.getGroup()) ? "" : channel.getGroup().trim();
        }

        @Override public android.graphics.Bitmap logo(int row) {
            Channel channel = guideChannel(row);
            return channel == null ? null : guideLogo(channel);
        }

        @Override public android.graphics.Bitmap logoBelow(int row) {
            Channel channel = guideChannel(row);
            return channel == null ? null : guideBelow(channel);
        }

        @Override public List<EpgProgramme> programmes(int row, long fromMillis, long toMillis) {
            Channel channel = guideChannel(row);
            if (channel == null) return java.util.Collections.emptyList();
            return guideProgrammesFor(channel, fromMillis, toMillis);
        }

        @Override public int playingRow() { return guideRows.indexOf(channelIndex); }

        @Override public boolean hasReminder(int row, EpgProgramme programme) {
            Channel channel = guideChannel(row);
            if (channel == null || reminderIds.isEmpty()) return false;
            return reminderIds.contains(PlaybackPreferences.channelIdentity(channel)
                    + "@" + programme.getStartMillis());
        }

        @Override public List<String> filters() { return guideFilters; }

        @Override public int selectedFilter() { return guideFilterIndex; }

        @Override public boolean filtersFocused() { return guideFiltersFocused; }

        @Override public boolean liveNowStrip(int row) {
            return RewindNowPlaying.isRewind(guideChannel(row));
        }
    };

    /**
     * Programas de una fila en una ventana: en RWND, los bloques observados en vivo (#86) reemplazan
     * el tramo solapado de la EPG; al dibujarla se dispara la consulta si los datos vencieron.
     */
    List<EpgProgramme> guideProgrammesFor(Channel channel, long fromMillis, long toMillis) {
        List<EpgProgramme> epgProgrammes =
                epgData.findInWindow(channel.getTvgId(), fromMillis, toMillis);
        if (!RewindNowPlaying.isRewind(channel)) return epgProgrammes;
        requestRewindNowPlaying();
        return RewindNowPlaying.mergeWindow(epgProgrammes, rewindProgrammes, fromMillis, toMillis);
    }

    /** Al enfocar la fila de RWND con los datos vencidos se consulta la playlist en vivo (#86). */
    void maybeRequestRewindNowPlayingForGuideFocus() {
        if (RewindNowPlaying.isRewind(guideChannel(guideNavigator.getRow()))) {
            requestRewindNowPlaying();
        }
    }

    /** Programas de la fila enfocada en un rango amplio para saltar entre bloques. */
    List<EpgProgramme> guideRowProgrammes() {
        Channel channel = guideChannel(guideNavigator.getRow());
        if (channel == null) return java.util.Collections.emptyList();
        long now = System.currentTimeMillis();
        return guideProgrammesFor(channel,
                now - EpgGuideNavigator.WINDOW_MILLIS,
                now + EpgGuideNavigator.MAX_AHEAD_MILLIS + EpgGuideNavigator.WINDOW_MILLIS);
    }

    boolean handleGuideKey(KeyEvent event) {
        int keyCode = event.getKeyCode();
        boolean down = event.getAction() == KeyEvent.ACTION_DOWN;
        if (keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_GUIDE) {
            if (down && event.getRepeatCount() == 0) {
                closeGuide();
                if (keyCode != KeyEvent.KEYCODE_GUIDE) markBackConsumedByPanel();
            }
            return true;
        }
        if (guideFiltersFocused) return handleGuideFilterKey(keyCode, down);
        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_UP:
                if (!down) return true;
                if (guideNavigator.moveRow(-1)) {
                    guideSurface.refresh(System.currentTimeMillis());
                    maybeRequestRewindNowPlayingForGuideFocus();
                } else if (event.getRepeatCount() == 0 && guideFilters.size() > 1) {
                    // Arriba desde el primer canal: foco a los filtros de categoría.
                    guideFiltersFocused = true;
                    guideSurface.refresh(System.currentTimeMillis());
                }
                return true;
            case KeyEvent.KEYCODE_CHANNEL_UP:
                if (down && guideNavigator.moveRow(-1)) {
                    guideSurface.refresh(System.currentTimeMillis());
                    maybeRequestRewindNowPlayingForGuideFocus();
                }
                return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:
            case KeyEvent.KEYCODE_CHANNEL_DOWN:
                if (down && guideNavigator.moveRow(1)) {
                    guideSurface.refresh(System.currentTimeMillis());
                    maybeRequestRewindNowPlayingForGuideFocus();
                }
                return true;
            case KeyEvent.KEYCODE_DPAD_LEFT:
                if (down && guideNavigator.moveTime(-1, guideRowProgrammes())) {
                    guideSurface.refresh(System.currentTimeMillis());
                }
                return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (down && guideNavigator.moveTime(1, guideRowProgrammes())) {
                    guideSurface.refresh(System.currentTimeMillis());
                }
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
                // OK corto (al soltar) abre el canal; OK mantenido programa o quita
                // el recordatorio del programa enfocado.
                if (down) {
                    if (event.getRepeatCount() == 0) {
                        guideOkDown = true;
                        guideOkLongHandled = false;
                    } else if (guideOkDown && !guideOkLongHandled) {
                        guideOkLongHandled = true;
                        toggleGuideReminder();
                    }
                } else if (event.getAction() == KeyEvent.ACTION_UP) {
                    boolean shortPress = guideOkDown && !guideOkLongHandled;
                    guideOkDown = false;
                    guideOkLongHandled = false;
                    if (shortPress) {
                        int row = guideChannelIndex(guideNavigator.getRow());
                        if (row < 0) return true;
                        closeGuide();
                        if (row != channelIndex) {
                            playChannel(row);
                        } else {
                            showOverlay(false);
                        }
                    }
                }
                return true;
            case KeyEvent.KEYCODE_MENU:
            case KeyEvent.KEYCODE_SETTINGS:
            case KeyEvent.KEYCODE_INFO:
                return true;
            default:
                return false;
        }
    }

    /** Teclas con el foco en los filtros: ◀ ▶ cambian la categoría; ▼ u OK vuelven a los canales. */
    boolean handleGuideFilterKey(int keyCode, boolean down) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_LEFT:
                if (down) changeGuideFilter(-1);
                return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (down) changeGuideFilter(1);
                return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
                if (down) {
                    guideFiltersFocused = false;
                    guideOkDown = false;
                    guideOkLongHandled = false;
                    guideSurface.refresh(System.currentTimeMillis());
                    maybeRequestRewindNowPlayingForGuideFocus();
                }
                return true;
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_MENU:
            case KeyEvent.KEYCODE_SETTINGS:
            case KeyEvent.KEYCODE_INFO:
                return true;
            default:
                return false;
        }
    }

    /** Si falló el enlace directo Highfly del runner, el próximo intento usa el resolutor. */
    void markPublishedHighflyLinkFailed() {
        if (currentPlaybackSource != null
                && "highfly".equalsIgnoreCase(currentPlaybackSource.getResolverId())) {
            PublishedHighflyLinks.markFailed(currentPlaybackSource.getStableSourceId());
        }
    }

    void refreshReminderIds() {
        reminderIds.clear();
        for (ProgramReminder reminder : ReminderAlerts.list(this)) reminderIds.add(reminder.id());
    }

    /** Programa o quita el recordatorio del programa enfocado en la Guía. */
    void toggleGuideReminder() {
        Channel channel = guideChannel(guideNavigator.getRow());
        if (channel == null) return;
        EpgProgramme programme = guideNavigator.focusedProgramme(guideRowProgrammes());
        if (programme == null) {
            showNotice(NOTICE_WARN, R.string.notice_guide, getString(R.string.reminder_no_programme), false);
            return;
        }
        ProgramReminder reminder = new ProgramReminder(
                PlaybackPreferences.channelIdentity(channel),
                channel.getName(),
                programme.getTitle(),
                programme.getStartMillis(),
                programme.getStopMillis()
        );
        boolean alreadySet = reminderIds.contains(reminder.id());
        if (!alreadySet && programme.getStartMillis() <= System.currentTimeMillis()) {
            showNotice(NOTICE_WARN, R.string.notice_guide, getString(R.string.reminder_already_started), false);
            return;
        }
        boolean added;
        try {
            added = ReminderAlerts.toggle(this, reminder);
        } catch (RuntimeException error) {
            Log.w(PLAYBACK_HEALTH_TAG, "no se pudo programar el recordatorio", error);
            return;
        }
        refreshReminderIds();
        if (guideView instanceof EpgGuideView) ((EpgGuideView) guideView).invalidateScene();
        guideSurface.refresh(System.currentTimeMillis());
        showNotice(NOTICE_REMINDER, R.string.notice_reminder, added
                ? getString(R.string.notice_reminder_added, programme.getTitle(),
                        ReminderAlerts.when(programme.getStartMillis()))
                : getString(R.string.notice_reminder_removed), false);
    }

    void showProgrammeDetail() {
        if (channels.isEmpty() || channelIndex < 0 || channelIndex >= channels.size()) return;
        showOsdDescription();
    }

    /** Moderno: OK abre la descripción en el mismo OSD; sin descripción no pasa nada. */
    void showOsdDescription() {
        if (osdDescription == null) return;
        EpgProgramme programme = currentProgrammeFor(channels.get(channelIndex),
                System.currentTimeMillis());
        if (programme == null || AppStrings.isBlank(programme.getDescription())) return;
        mainHandler.removeCallbacks(hideProgrammeDetailWithOverlay);
        showOverlay(true);
        osdDescriptionOpen = true;
        updateProgrammeInfo();
        mainHandler.postDelayed(hideProgrammeDetailWithOverlay, PROGRAMME_DETAIL_TIMEOUT_MS);
    }
}
