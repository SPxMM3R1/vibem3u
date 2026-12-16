package cl.streambox.tv;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Rect;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.ViewTreeObserver;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class SettingsActivity extends Activity {
    // Orden de las pestañas: En reproducción · Video y audio · Interfaz · Recordatorios ·
    // Canales · Sistema.
    public static final int TAB_PLAYBACK = 0;
    public static final int TAB_GENERAL = 1;
    public static final int TAB_INTERFACE = 2;
    public static final int TAB_REMINDERS = 3;
    public static final int TAB_SOURCE = 4;
    public static final int TAB_UPDATES = 5;
    /** Source model that derives each M3U list from its address instead of a switch. */
    private static final int SOURCE_MODEL_URLS = 2;
    /** Lista 2 con dirección precargada e interruptor (0.6.13). */
    private static final int SOURCE_MODEL_SWITCH = 3;
    public static final String PREFS = "streambox_settings";
    /** Public Lista 1 used on a new installation. */
    public static final String DEFAULT_PLAYLIST_URL =
            "https://raw.githubusercontent.com/SPxMM3R1/lista-m3u/main/m3u.m3u";
    /** Public Lista 2 shown in the second source field on a new installation. */
    public static final String DEFAULT_PLAYLIST_URL_2 =
            "https://raw.githubusercontent.com/SPxMM3R1/lista-m3u/main/m3u-externa.m3u";
    /** Public Highfly/Stremio manifest used when a channel has no override. */
    public static final String DEFAULT_HIGHFLY_MANIFEST_URL =
            "https://sports.highfly.to/5f7381e4-5b0f-428a-83a9-7763f625e321.58af5eec92638265/manifest.json";
    /** Link viejo sin ID: el addon gratuito de Highfly ya no lo acepta. */
    public static final String LEGACY_HIGHFLY_MANIFEST_URL =
            "https://sports.highfly.to/manifest.json";
    public static final String KEY_PLAYLIST_URL = "playlist_url";
    public static final String KEY_PLAYLIST_URL_2 = "playlist_url_2";
    public static final String KEY_PLAYLIST_ENABLED = "playlist_enabled";
    public static final String KEY_PLAYLIST_ENABLED_2 = "playlist_enabled_2";
    public static final String KEY_HIGHFLY_MANIFEST_URL = "highfly_manifest_url";
    public static final String KEY_SOURCE_MODEL = "source_model";
    public static final String KEY_INVERT_CHANNEL_KEYS = "invert_channel_keys";
    public static final String KEY_NORMALIZE_VOLUME = "normalize_volume";
    /** Sistema › Audio MP2 por software (0.6.29). */
    public static final String KEY_SOFTWARE_MP2 = "software_mp2";
    /** Sistema › Modo túnel de video (0.6.42); apagado por omisión. */
    public static final String KEY_VIDEO_TUNNELING = "video_tunneling";
    public static final String KEY_AUTO_RECONNECT = "auto_reconnect";
    public static final String EXTRA_INITIAL_TAB = "initial_tab";
    public static final String EXTRA_HAS_PUBLISHED_PROVIDER_CHANNELS =
            "has_published_provider_channels";
    public static final String EXTRA_CHANNEL_INDEX = "channel_index";
    public static final String EXTRA_CHANNEL_TVG_ID = "channel_tvg_id";
    public static final String EXTRA_CHANNEL_NAME = "channel_name";
    /** Moderno (0.5.96): número publicado y programa en curso, para «● TVN · 001 · …». */
    public static final String EXTRA_CHANNEL_NUMBER = "channel_number";
    public static final String EXTRA_PROGRAMME_TITLE = "programme_title";
    public static final String EXTRA_QUALITY_LABELS = "quality_labels";
    public static final String EXTRA_QUALITY_BITRATES = "quality_bitrates";
    public static final String EXTRA_QUALITY_WIDTHS = "quality_widths";
    public static final String EXTRA_QUALITY_HEIGHTS = "quality_heights";
    public static final String EXTRA_QUALITY_SELECTED_INDEX = "quality_selected_index";
    public static final String EXTRA_QUALITY_AUTOMATIC = "quality_automatic";
    public static final String EXTRA_QUALITY_BITRATE = "quality_bitrate";
    public static final String EXTRA_QUALITY_WIDTH = "quality_width";
    public static final String EXTRA_QUALITY_HEIGHT = "quality_height";
    public static final String EXTRA_SUBTITLES_AVAILABLE = "subtitles_available";
    public static final String EXTRA_SUBTITLES_ENABLED = "subtitles_enabled";
    /** Pistas de audio del canal (0.6.11): nombres visibles, claves y la que suena. */
    public static final String EXTRA_AUDIO_LABELS = "audio_labels";
    public static final String EXTRA_AUDIO_KEYS = "audio_keys";
    public static final String EXTRA_AUDIO_SELECTED_INDEX = "audio_selected_index";
    /** Resultado: clave de la pista elegida. */
    public static final String EXTRA_AUDIO_KEY = "audio_key";
    /** Sincronía del audio guardada para el canal, en ms (0.6.29): se muestra en la fila. */
    public static final String EXTRA_AUDIO_SYNC_MS = "audio_sync_ms";
    /** Al volver, abrir el ajuste de sincronía sobre el video (0.6.31). */
    public static final String EXTRA_ADJUST_AUDIO_SYNC = "adjust_audio_sync";
    /** Idioma de la pista que suena, para «Información de la señal». */
    public static final String EXTRA_SIGNAL_AUDIO_LANGUAGE = "signal_audio_language";
    public static final String EXTRA_RESOLVER_IDS = "resolver_ids";
    public static final String EXTRA_RESOLVER_COUNTS = "resolver_counts";
    public static final String EXTRA_SIGNAL_VIDEO = "signal_video";
    public static final String EXTRA_SIGNAL_CODECS = "signal_codecs";
    /** Formato del stream, resolutor en uso y respaldo del canal (0.6.34). */
    public static final String EXTRA_SIGNAL_FORMAT = "signal_format";
    public static final String EXTRA_SIGNAL_RESOLVER = "signal_resolver";
    public static final String EXTRA_SIGNAL_BACKUP = "signal_backup";
    public static final String EXTRA_SIGNAL_VIDEO_DECODER = "signal_video_decoder";
    public static final String EXTRA_SIGNAL_AUDIO_DECODER = "signal_audio_decoder";
    public static final String EXTRA_STATUS_CHANNELS = "status_channels";
    public static final String EXTRA_STATUS_CATALOG_AT = "status_catalog_at";
    public static final String EXTRA_STATUS_EPG_AT = "status_epg_at";
    public static final String EXTRA_STATUS_HIGHFLY_COUNT = "status_highfly_count";
    public static final String EXTRA_STATUS_HIGHFLY_AT = "status_highfly_at";
    /** Resultado: abrir el selector de fuente del canal al volver al reproductor. */
    public static final String EXTRA_OPEN_SOURCE_SELECTOR = "open_source_selector";
    /** Al volver, MainActivity abre el ajuste en vivo del tamaño del logo (0.5.60). */
    public static final String EXTRA_ADJUST_LOGO_SIZE = "adjust_logo_size";
    public static final String EXTRA_CHANNEL_LOGO_KEY = "channel_logo_key";

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService updateExecutor = Executors.newSingleThreadExecutor();

    private EditText urlInput;
    private EditText urlInput2;
    /** Interruptores de las listas (0.6.13); null en el estilo clásico. */
    @Nullable private Switch playlistOneSwitch;
    @Nullable private Switch playlistTwoSwitch;
    @Nullable private TextView playlistOneLabel;
    @Nullable private TextView playlistTwoLabel;
    private EditText highflyManifestUrlInput;
    private TextView errorText;
    private Switch invertChannelKeys;
    private Switch normalizeVolume;
    private Switch autoReconnect;
    private View openSourceSelectorButton;
    private boolean openSourceSelectorOnSave;
    private boolean adjustLogoSizeOnSave;
    private Button updateButton;
    private TextView updateStatus;
    private TextView reminderStatus;
    private AppUpdater appUpdater;
    private boolean hasExistingUrl;
    private TextView[] tabs;
    private View[] tabPages;
    private Button saveButton;
    private Button cancelButton;
    private FrameLayout settingsRoot;
    private LinearLayout settingsPanel;
    private ScrollView settingsContent;
    private ViewTreeObserver.OnGlobalFocusChangeListener focusVisibilityListener;
    private int selectedTabIndex;
    /**
     * Moderno (0.6.02, opción A aprobada): «Proveedores» va entre Canales y Sistema, así que
     * Sistema pasa a ser la séptima pestaña. El clásico conserva sus seis.
     */
    private int providersTab = -1;
    private int updatesTab = TAB_UPDATES;
    private TextView currentChannelName;
    private LinearLayout qualityOptionsContainer;
    private TextView qualityStatus;
    private Switch subtitlesSwitch;
    private TextView subtitlesStatus;
    private LinearLayout resolverGroupsContainer;
    private ResolverCatalogRepository resolverCatalogRepository;
    private ResolverPreferences resolverPreferences;
    private ResolverCatalog resolverCatalog;
    private final Map<String, Switch> resolverGroupSwitches = new LinkedHashMap<>();
    private final Map<String, Integer> resolverGroupCounts = new LinkedHashMap<>();
    private View playbackFirstFocus;
    private int currentChannelIndex = -1;
    private String currentChannelTvgId = "";
    private boolean hasCurrentChannel;
    private boolean subtitlesAvailable;
    private ArrayList<String> audioLabels = new ArrayList<>();
    private ArrayList<String> audioKeys = new ArrayList<>();
    private int selectedAudioIndex = -1;
    private int initialAudioIndex = -1;
    private final List<ChoiceOption> audioOptionChoices = new ArrayList<>();
    private boolean adjustAudioSyncOnSave;
    private boolean automaticQuality;
    private int selectedQualityIndex = -1;
    private ArrayList<String> qualityLabels = new ArrayList<>();
    private ArrayList<Integer> qualityBitrates = new ArrayList<>();
    private ArrayList<Integer> qualityWidths = new ArrayList<>();
    private ArrayList<Integer> qualityHeights = new ArrayList<>();
    private ChoiceOption automaticQualityChoice;
    private final List<ChoiceOption> qualityOptionChoices = new ArrayList<>();
    private final List<View> qualityFocusButtons = new ArrayList<>();
    private final List<ChoiceOption> premiumRegionChoices = new ArrayList<>();
    private final List<HighflyPremiumRegion> premiumRegionValues = new ArrayList<>();
    /**
     * Seeds a completely unconfigured installation and fills only a missing
     * Highfly manifest. Existing playlist choices remain authoritative,
     * including an intentionally empty source.
     */
    public static void ensureDefaultPlaylistConfigured(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        boolean hasPlaylistPreferences = prefs.contains(KEY_PLAYLIST_URL)
                || prefs.contains(KEY_PLAYLIST_URL_2)
                || prefs.contains(KEY_PLAYLIST_ENABLED)
                || prefs.contains(KEY_PLAYLIST_ENABLED_2);
        SharedPreferences.Editor editor = null;
        String currentHighflyManifest = prefs.getString(KEY_HIGHFLY_MANIFEST_URL, "");
        if (!prefs.contains(KEY_HIGHFLY_MANIFEST_URL)
                || LEGACY_HIGHFLY_MANIFEST_URL.equals(currentHighflyManifest)) {
            if (editor == null) editor = prefs.edit();
            editor.putString(KEY_HIGHFLY_MANIFEST_URL, DEFAULT_HIGHFLY_MANIFEST_URL);
        }
        if (!hasPlaylistPreferences) {
            if (editor == null) editor = prefs.edit();
            // Lista 2 viene escrita y apagada (0.6.13): se enciende con su interruptor.
            editor.putString(KEY_PLAYLIST_URL, DEFAULT_PLAYLIST_URL)
                    .putBoolean(KEY_PLAYLIST_ENABLED, true)
                    .putString(KEY_PLAYLIST_URL_2, DEFAULT_PLAYLIST_URL_2)
                    .putBoolean(KEY_PLAYLIST_ENABLED_2, false);
        }
        if (editor != null) editor.apply();
        migrateSourceModel(prefs);
    }

    /**
     * Modelos de la Lista 2: 1 = interruptor por lista; 2 (0.5.15) = activa si tiene dirección,
     * y la dirección pública se borraba si estaba apagada; 3 (0.6.13) = dirección precargada más
     * interruptor. Al pasar al 3, una Lista 2 vacía recupera la dirección pública apagada; una
     * dirección propia queda como estaba.
     */
    private static void migrateSourceModel(SharedPreferences prefs) {
        int model = prefs.getInt(KEY_SOURCE_MODEL, 1);
        if (model >= SOURCE_MODEL_SWITCH) return;
        SharedPreferences.Editor editor = prefs.edit().putInt(KEY_SOURCE_MODEL, SOURCE_MODEL_SWITCH);
        String storedUrl2 = prefs.getString(KEY_PLAYLIST_URL_2, "");
        if (AppStrings.isBlank(storedUrl2)) {
            editor.putString(KEY_PLAYLIST_URL_2, DEFAULT_PLAYLIST_URL_2)
                    .putBoolean(KEY_PLAYLIST_ENABLED_2, false);
        } else if (model >= SOURCE_MODEL_URLS) {
            // En el modelo 2 una dirección escrita estaba en uso.
            editor.putBoolean(KEY_PLAYLIST_ENABLED_2, true);
        }
        editor.apply();
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);
        bindPremiumSection();
        bindSystemLinks();
        bindSoftwareMp2();
        bindVideoTunneling();
        enterImmersiveMode();

        settingsRoot = findViewById(R.id.settings_root);
        settingsPanel = findViewById(R.id.settings_panel);
        installMinimalFocus();
        // Animaciones B: el menú entra desde la izquierda con resorte.
        Motion.enterFromSide(settingsPanel, 0L, -24f * getResources().getDisplayMetrics().density);
        settingsRoot.addOnLayoutChangeListener((view, left, top, right, bottom,
                                                 oldLeft, oldTop, oldRight, oldBottom) ->
                updateSettingsPanelWidth()
        );
        settingsRoot.post(this::updateSettingsPanelWidth);

        ensureDefaultPlaylistConfigured(this);
        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        String existingUrl = prefs.getString(KEY_PLAYLIST_URL, "");
        String existingUrl2 = prefs.getString(KEY_PLAYLIST_URL_2, "");
        hasExistingUrl = (existingUrl != null && !AppStrings.isBlank(existingUrl))
                || (existingUrl2 != null && !AppStrings.isBlank(existingUrl2));
        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                    () -> {
                        if (hasExistingUrl) save();
                    });
        }

        urlInput = findViewById(R.id.playlist_url);
        urlInput2 = findViewById(R.id.playlist_url_2);
        playlistOneSwitch = findViewById(R.id.playlist_enabled_1);
        playlistTwoSwitch = findViewById(R.id.playlist_enabled_2);
        playlistOneLabel = findViewById(R.id.playlist_1_label);
        playlistTwoLabel = findViewById(R.id.playlist_2_label);
        highflyManifestUrlInput = findViewById(R.id.highfly_manifest_url);
        errorText = findViewById(R.id.url_error);
        invertChannelKeys = findViewById(R.id.invert_channel_keys);
        normalizeVolume = findViewById(R.id.normalize_volume);
        autoReconnect = findViewById(R.id.auto_reconnect);
        openSourceSelectorButton = findViewById(R.id.open_source_selector);
        updateButton = findViewById(R.id.check_updates_button);
        updateStatus = findViewById(R.id.update_status);
        reminderStatus = findViewById(R.id.reminder_status);
        findViewById(R.id.reminder_permission_button).setOnClickListener(v -> openOverlayPermission());
        findViewById(R.id.reminder_test_button).setOnClickListener(v -> scheduleReminderTest());
        refreshReminderStatus();
        refreshReminderList();
        cancelButton = findViewById(R.id.cancel_button);
        saveButton = findViewById(R.id.save_button);
        settingsContent = findViewById(R.id.settings_content);
        currentChannelName = findViewById(R.id.settings_current_channel_name);
        qualityOptionsContainer = findViewById(R.id.settings_quality_options);
        qualityStatus = findViewById(R.id.settings_quality_status);
        subtitlesSwitch = findViewById(R.id.settings_subtitles_switch);
        subtitlesStatus = findViewById(R.id.settings_subtitles_status);
        resolverGroupsContainer = findViewById(R.id.resolver_groups_container);
        int[] tabIds = {R.id.tab_playback, R.id.tab_general, R.id.tab_interface,
                R.id.tab_reminders, R.id.tab_source, R.id.tab_providers, R.id.tab_updates};
        int[] pageIds = {R.id.tab_page_playback, R.id.tab_page_general, R.id.tab_page_interface,
                R.id.tab_page_reminders, R.id.tab_page_source, R.id.tab_page_providers,
                R.id.tab_page_updates};
        ArrayList<TextView> foundTabs = new ArrayList<>();
        ArrayList<View> foundPages = new ArrayList<>();
        for (int index = 0; index < tabIds.length; index++) {
            TextView tab = findViewById(tabIds[index]);
            View page = findViewById(pageIds[index]);
            if (tab == null || page == null) continue; // el clásico no tiene «Proveedores»
            if (tabIds[index] == R.id.tab_providers) providersTab = foundTabs.size();
            foundTabs.add(tab);
            foundPages.add(page);
        }
        tabs = foundTabs.toArray(new TextView[0]);
        tabPages = foundPages.toArray(new View[0]);
        updatesTab = tabs.length - 1;

        appUpdater = new AppUpdater(this, updateExecutor, mainHandler);
        resolverCatalogRepository = new ResolverCatalogRepository(this);
        resolverPreferences = new ResolverPreferences(this);
        urlInput.setText(existingUrl);
        urlInput.setSelection(urlInput.length());
        urlInput2.setText(existingUrl2 == null ? "" : existingUrl2);
        // Cursor al final: con ▶ el foco pasa al interruptor sin recorrer la dirección.
        urlInput2.setSelection(urlInput2.length());
        for (Switch listSwitch : new Switch[] {playlistOneSwitch, playlistTwoSwitch}) {
            if (listSwitch == null) continue;
            listSwitch.setOnCheckedChangeListener((button, checked) -> updatePlaylistStates());
        }
        loadPlaylistSwitches(prefs);
        alignPlaylistRowsWithLastTab();
        String initialHighflyManifest = prefs.getString(
                KEY_HIGHFLY_MANIFEST_URL,
                DEFAULT_HIGHFLY_MANIFEST_URL
        );
        if (LEGACY_HIGHFLY_MANIFEST_URL.equals(initialHighflyManifest)
                || AppStrings.isBlank(initialHighflyManifest)) {
            initialHighflyManifest = DEFAULT_HIGHFLY_MANIFEST_URL;
        }
        highflyManifestUrlInput.setText(initialHighflyManifest);
        invertChannelKeys.setChecked(prefs.getBoolean(KEY_INVERT_CHANNEL_KEYS, false));
        normalizeVolume.setChecked(prefs.getBoolean(KEY_NORMALIZE_VOLUME, false));
        autoReconnect.setChecked(prefs.getBoolean(KEY_AUTO_RECONNECT, true));
        normalizeVolume.setText(twoLine(getString(R.string.normalize_volume),
                getString(R.string.normalize_volume_description)));
        autoReconnect.setText(twoLine(getString(R.string.settings_auto_reconnect),
                getString(R.string.settings_auto_reconnect_description)));
        // Mismo aire entre título y descripción que las demás filas de Opciones (0.5.94).
        for (TextView twoLineRow : new TextView[] {normalizeVolume, autoReconnect, subtitlesStatus, subtitlesSwitch}) {
            if (twoLineRow != null) twoLineRow.setLineSpacing(dp(3), 1f);
        }
        // Los interruptores se guardan al instante; las listas, con Guardar.
        normalizeVolume.setOnCheckedChangeListener((button, checked) ->
                persistToggle(KEY_NORMALIZE_VOLUME, checked));
        autoReconnect.setOnCheckedChangeListener((button, checked) ->
                persistToggle(KEY_AUTO_RECONNECT, checked));
        findViewById(R.id.channel_keys_standard).setOnClickListener(view ->
                setChannelKeysInverted(false));
        findViewById(R.id.channel_keys_inverted).setOnClickListener(view ->
                setChannelKeysInverted(true));
        updateChannelKeysSelection();
        TextView versionText = findViewById(R.id.current_version);
        versionText.setText(getString(R.string.settings_updated_title, BuildConfig.VERSION_NAME));
        bindSystemStatus(getIntent());
        initializeCurrentChannelOptions(getIntent());
        bindSignalInfo(getIntent());
        openSourceSelectorButton.setOnClickListener(view -> {
            openSourceSelectorOnSave = true;
            save();
        });
        bindLogoSizeRow(getIntent());
        initializeResolverOptions(getIntent());

        // Cancelar deshace lo escrito en las listas; no cierra Opciones.
        cancelButton.setOnClickListener(v -> revertPlaylistFields());
        saveButton.setOnClickListener(v -> save());
        if (BuildConfig.ENABLE_APP_UPDATES) {
            updateButton.setOnClickListener(v -> checkForUpdates());
        } else {
            updateButton.setEnabled(false);
            updateStatus.setText(R.string.experimental_updates_disabled);
            updateStatus.setVisibility(View.VISIBLE);
        }
        for (int index = 0; index < tabs.length; index++) {
            final int tabIndex = index;
            tabs[index].setOnClickListener(v -> showTab(tabIndex, true));
        }
        urlInput.setOnEditorActionListener((v, actionId, event) -> {
            save();
            return true;
        });
        urlInput2.setOnEditorActionListener((v, actionId, event) -> {
            save();
            return true;
        });
        focusVisibilityListener = (oldFocus, newFocus) -> {
            if (newFocus != null && settingsContent != null
                    && isDescendantOf(newFocus, settingsContent)) {
                ensureSettingsControlVisible(newFocus);
            }
        };
        getWindow().getDecorView().getViewTreeObserver()
                .addOnGlobalFocusChangeListener(focusVisibilityListener);

        int defaultTab = hasExistingUrl ? TAB_PLAYBACK : TAB_SOURCE;
        int initialTab = getIntent().getIntExtra(EXTRA_INITIAL_TAB, defaultTab);
        showTab(initialTab, false);
        tabs[selectedTabIndex].requestFocus();
    }

    private void loadPlaylistSwitches(SharedPreferences prefs) {
        if (playlistOneSwitch != null) {
            String url1 = prefs.getString(KEY_PLAYLIST_URL, "");
            playlistOneSwitch.setChecked(prefs.contains(KEY_PLAYLIST_ENABLED)
                    ? prefs.getBoolean(KEY_PLAYLIST_ENABLED, true)
                    : !AppStrings.isBlank(url1));
        }
        if (playlistTwoSwitch != null) {
            playlistTwoSwitch.setChecked(prefs.getBoolean(KEY_PLAYLIST_ENABLED_2, false));
        }
        updatePlaylistStates();
    }

    /**
     * Listas (0.6.13): cada interruptor dice «Encendida»/«Apagada», el título suma el estado y,
     * apagada, la dirección queda tenue (se conserva para volver a encenderla).
     */
    private void updatePlaylistStates() {
        updatePlaylistState(playlistOneSwitch, playlistOneLabel, urlInput,
                R.string.settings_primary_list_title, R.string.settings_primary_list_on);
        updatePlaylistState(playlistTwoSwitch, playlistTwoLabel, urlInput2,
                R.string.settings_secondary_list_title, R.string.settings_secondary_list_on);
    }

    private void updatePlaylistState(@Nullable Switch listSwitch, @Nullable TextView label,
                                     EditText input, int title, int onDetail) {
        if (listSwitch == null) return;
        boolean on = listSwitch.isChecked();
        listSwitch.setText(on ? R.string.settings_list_switch_on : R.string.settings_list_switch_off);
        // El texto nuevo pierde la negrita del foco: se vuelve a marcar.
        if (listSwitch.hasFocus()) styleMinimalFocus(listSwitch, true);
        if (label != null) label.setText(title);
        TextView detail = findViewById(listSwitch == playlistOneSwitch
                ? R.id.playlist_1_detail : R.id.playlist_2_detail);
        if (detail != null) detail.setText(onDetail);
        input.setAlpha(on ? 1f : 0.62f);
    }

    /** Ancho de la columna en la pestaña Canales (0 = el normal de 390 dp). */
    private int listsColumnWidth;

    /**
     * En la pestaña Canales la columna llega hasta donde termina la última pestaña («Sistema»):
     * así las direcciones caben completas y los interruptores quedan alineados con ella (pedido
     * del usuario, 0.6.13). Las demás pestañas conservan los 390 dp.
     */
    private void alignPlaylistRowsWithLastTab() {
        if (settingsContent == null || tabs.length == 0) return;
        TextView lastTab = tabs[tabs.length - 1];
        settingsContent.post(() -> {
            int[] tab = new int[2];
            int[] column = new int[2];
            lastTab.getLocationOnScreen(tab);
            settingsContent.getLocationOnScreen(column);
            int width = tab[0] + lastTab.getWidth() - lastTab.getPaddingEnd() - column[0];
            listsColumnWidth = width > settingsContent.getWidth() ? width : 0;
            applyContentWidth();
        });
    }

    private void applyContentWidth() {
        if (settingsContent == null) return;
        // Desde 0.7.07 todas las páginas usan el ancho completo (márgenes 32/36 dp del panel).
        ViewGroup.LayoutParams params = settingsContent.getLayoutParams();
        if (params.width == ViewGroup.LayoutParams.MATCH_PARENT) return;
        params.width = ViewGroup.LayoutParams.MATCH_PARENT;
        settingsContent.setLayoutParams(params);
    }

    /** Título en blanco y, debajo, la descripción más chica y tenue (filas del estilo moderno). */
    private CharSequence twoLine(String title, String description) {
        android.text.SpannableStringBuilder text = new android.text.SpannableStringBuilder(title)
                .append('\n');
        int start = text.length();
        text.append(description);
        text.setSpan(new android.text.style.RelativeSizeSpan(0.75f), start, text.length(),
                android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        // Color con estado de foco (0.5.94): antes era osd_muted fijo y sobre la fila blanca del
        // foco la descripción quedaba gris claro sobre blanco.
        text.setSpan(new android.text.style.TextAppearanceSpan(null, 0, 0,
                        getColorStateList(R.color.settings_row_detail), null),
                start, text.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return text;
    }

    private void persistToggle(String key, boolean value) {
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(key, value).apply();
    }

    private void setChannelKeysInverted(boolean inverted) {
        invertChannelKeys.setChecked(inverted);
        persistToggle(KEY_INVERT_CHANNEL_KEYS, inverted);
        updateChannelKeysSelection();
    }

    private void updateChannelKeysSelection() {
        boolean inverted = invertChannelKeys.isChecked();
        findViewById(R.id.channel_keys_standard).setSelected(!inverted);
        findViewById(R.id.channel_keys_inverted).setSelected(inverted);
        findViewById(R.id.channel_keys_standard_use).setVisibility(inverted ? View.GONE : View.VISIBLE);
        findViewById(R.id.channel_keys_inverted_use).setVisibility(inverted ? View.VISIBLE : View.GONE);
    }

    private void revertPlaylistFields() {
        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        urlInput.setText(prefs.getString(KEY_PLAYLIST_URL, ""));
        urlInput2.setText(prefs.getString(KEY_PLAYLIST_URL_2, ""));
        loadPlaylistSwitches(prefs);
        String manifest = prefs.getString(KEY_HIGHFLY_MANIFEST_URL, DEFAULT_HIGHFLY_MANIFEST_URL);
        if (AppStrings.isBlank(manifest) || LEGACY_HIGHFLY_MANIFEST_URL.equals(manifest)) {
            manifest = DEFAULT_HIGHFLY_MANIFEST_URL;
        }
        highflyManifestUrlInput.setText(manifest);
        errorText.setVisibility(View.GONE);
    }

    /** «Hardware · MediaTek» y, debajo, el nombre técnico más chico y tenue; sin dato, oculta. */
    private void setDecoderCell(int cellId, int valueId, String label) {
        View cell = findViewById(cellId);
        TextView value = findViewById(valueId);
        if (cell == null || value == null) return;
        String text = safeString(label);
        cell.setVisibility(text.isEmpty() ? View.GONE : View.VISIBLE);
        int split = text.indexOf('\n');
        if (split < 0) {
            value.setText(text);
            return;
        }
        android.text.SpannableStringBuilder line = new android.text.SpannableStringBuilder(text.substring(0, split));
        int start = line.length();
        line.append('\n').append(text.substring(split + 1));
        line.setSpan(new android.text.style.ForegroundColorSpan(0x80FFFFFF), start, line.length(),
                android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        line.setSpan(new android.text.style.RelativeSizeSpan(0.78f), start, line.length(),
                android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        value.setText(line);
    }

    /** En reproducción: imagen y códecs que muestra el OSD; la fuente solo con un canal. */
    private void bindSignalInfo(Intent intent) {
        String video = safeString(intent.getStringExtra(EXTRA_SIGNAL_VIDEO));
        String codecs = safeString(intent.getStringExtra(EXTRA_SIGNAL_CODECS));
        String unavailable = getString(R.string.settings_signal_unavailable);
        // «1920 × 1080 · 50 FPS» y «H.264 · AAC · 8,0 Mbps», como en el OSD.
        String[] picture = video.split(" · ");
        String[] codec = codecs.split(" · ");
        setSignalCell(R.id.signal_resolution, picture, 0);
        setSignalCell(R.id.signal_frame_rate, picture, 1);
        setSignalCell(R.id.signal_video, codec, 0);
        setSignalCell(R.id.signal_codecs, codec, 1);
        String audioLanguage = safeString(intent.getStringExtra(EXTRA_SIGNAL_AUDIO_LANGUAGE));
        TextView audioCell = findViewById(R.id.signal_codecs);
        if (audioCell != null && !audioLanguage.isEmpty() && !isUnavailable(codec, 1)) {
            audioCell.setText(codec[1].trim() + " · " + audioLanguage);
        }
        setSignalCell(R.id.signal_bitrate, codec, 2);
        setSignalText(R.id.signal_format, intent.getStringExtra(EXTRA_SIGNAL_FORMAT));
        setSignalText(R.id.signal_resolver, intent.getStringExtra(EXTRA_SIGNAL_RESOLVER));
        String backup = safeString(intent.getStringExtra(EXTRA_SIGNAL_BACKUP));
        View backupCell = findViewById(R.id.signal_backup_cell);
        if (backupCell != null) {
            // Sin respaldo no se muestra; INVISIBLE conserva la columna del resolutor.
            backupCell.setVisibility(backup.isEmpty() ? View.INVISIBLE : View.VISIBLE);
            setSignalText(R.id.signal_backup, backup);
        }
        // Decodificadores (0.6.48, mockup aprobado): «Hardware · MediaTek» y, debajo en chico,
        // el nombre técnico. Sin dato, la fila no se muestra.
        setDecoderCell(R.id.signal_video_decoder_cell, R.id.signal_video_decoder,
                intent.getStringExtra(EXTRA_SIGNAL_VIDEO_DECODER));
        setDecoderCell(R.id.signal_audio_decoder_cell, R.id.signal_audio_decoder,
                intent.getStringExtra(EXTRA_SIGNAL_AUDIO_DECODER));
        // Sin ningún dato: una sola línea (mockup aprobado 0.6.02).
        boolean noData = isUnavailable(picture, 0) && isUnavailable(picture, 1)
                && isUnavailable(codec, 0) && isUnavailable(codec, 1) && isUnavailable(codec, 2);
        findViewById(R.id.signal_info_grid).setVisibility(noData ? View.GONE : View.VISIBLE);
        findViewById(R.id.signal_info_empty).setVisibility(noData ? View.VISIBLE : View.GONE);
        int visibility = hasCurrentChannel ? View.VISIBLE : View.GONE;
        findViewById(R.id.signal_info_card).setVisibility(visibility);
        // En el clásico el botón vive en su tarjeta; en el moderno la fila es el botón.
        (openSourceSelectorButton)
                .setVisibility(visibility);
    }

    /** Fila «Tamaño del logo»: solo en el estilo moderno y con un canal con logo al aire. */
    private void bindLogoSizeRow(Intent intent) {
        View row = findViewById(R.id.logo_size_row);
        if (row == null) return;
        String logoKey = intent.getStringExtra(EXTRA_CHANNEL_LOGO_KEY);
        if (!hasCurrentChannel || AppStrings.isBlank(logoKey)) {
            row.setVisibility(View.GONE);
            return;
        }
        TextView description = findViewById(R.id.logo_size_description);
        TextView action = findViewById(R.id.logo_size_action);
        description.setText(getString(R.string.logo_size_description,
                currentChannelName.getText().toString()));
        int percent = Math.round(LogoScales.get(this, logoKey) * 100f);
        action.setText(getString(R.string.logo_size_action, percent));
        row.setVisibility(View.VISIBLE);
        row.setOnClickListener(view -> {
            adjustLogoSizeOnSave = true;
            save();
        });
    }

    private static boolean isUnavailable(String[] parts, int index) {
        String value = index < parts.length ? parts[index].trim() : "";
        return AppStrings.isBlank(value) || value.startsWith("—");
    }

    private void setSignalText(int viewId, String value) {
        TextView cell = findViewById(viewId);
        if (cell == null) return;
        cell.setText(AppStrings.isBlank(value)
                ? getString(R.string.settings_signal_unavailable) : value.trim());
    }

    private void setSignalCell(int viewId, String[] parts, int index) {
        TextView cell = findViewById(viewId);
        if (cell == null) return;
        String value = index < parts.length ? parts[index].trim() : "";
        cell.setText(AppStrings.isBlank(value) || value.startsWith("—")
                ? getString(R.string.settings_signal_unavailable) : value);
    }

    /** Sistema › Estado del servicio e Información. */
    private void bindSystemStatus(Intent intent) {
        int channelCount = intent.getIntExtra(EXTRA_STATUS_CHANNELS, 0);
        long catalogAt = intent.getLongExtra(EXTRA_STATUS_CATALOG_AT, 0L);
        long epgAt = intent.getLongExtra(EXTRA_STATUS_EPG_AT, 0L);
        int highflyCount = intent.getIntExtra(EXTRA_STATUS_HIGHFLY_COUNT, 0);
        long highflyAt = intent.getLongExtra(EXTRA_STATUS_HIGHFLY_AT, 0L);
        String unknown = getString(R.string.settings_status_unknown);
        TextView catalog = findViewById(R.id.status_catalog);
        TextView epg = findViewById(R.id.status_epg);
        TextView highfly = findViewById(R.id.status_highfly);
        TextView catalogTime = findViewById(R.id.status_catalog_time);
        TextView epgTime = findViewById(R.id.status_epg_time);
        TextView highflyTime = findViewById(R.id.status_highfly_time);
        catalog.setText(channelCount > 0
                ? getString(R.string.settings_status_channels_value, channelCount)
                : unknown);
        bindStatusTime(catalogTime, channelCount > 0 ? catalogAt : 0L);
        epg.setText(epgAt > 0 ? R.string.settings_status_updated_value : R.string.settings_status_unknown);
        bindStatusTime(epgTime, epgAt);
        highfly.setText(highflyCount > 0 && highflyAt > 0
                ? getString(R.string.settings_status_links_value, highflyCount)
                : unknown);
        bindStatusTime(highflyTime, highflyCount > 0 ? highflyAt : 0L);
        ((TextView) findViewById(R.id.info_app)).setText(getString(R.string.settings_info_app_value,
                BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE));
        ((TextView) findViewById(R.id.info_device)).setText(getString(
                R.string.settings_info_device_value, Build.MANUFACTURER, Build.MODEL,
                Build.VERSION.RELEASE));
    }

    private void bindStatusTime(TextView view, long millis) {
        if (view == null) return;
        if (millis > 0) {
            view.setText(statusTime(millis));
            view.setVisibility(View.VISIBLE);
        } else {
            view.setText("");
            view.setVisibility(View.GONE);
        }
    }

    private static String statusTime(long millis) {
        java.util.Calendar then = java.util.Calendar.getInstance();
        then.setTimeInMillis(millis);
        java.util.Calendar now = java.util.Calendar.getInstance();
        boolean today = then.get(java.util.Calendar.YEAR) == now.get(java.util.Calendar.YEAR)
                && then.get(java.util.Calendar.DAY_OF_YEAR) == now.get(java.util.Calendar.DAY_OF_YEAR);
        String pattern = today ? "'hoy' HH:mm" : "d MMM HH:mm";
        return new java.text.SimpleDateFormat(pattern, Locale.forLanguageTag("es-CL"))
                .format(new java.util.Date(millis));
    }

    private void updateSettingsPanelWidth() {
        if (settingsRoot == null || settingsPanel == null || settingsRoot.getWidth() <= 0) return;
        // Moderno (0.5.96): pantalla completa con la columna a la izquierda (el layout fija
        // 390 dp para el contenido); clásico: ancho de pantalla con márgenes.
        int width = settingsRoot.getWidth();
        int gravity = Gravity.TOP | Gravity.START;
        if (settingsPanel.getPaddingStart() != dp(32)) {
            settingsPanel.setPaddingRelative(dp(32), 0, dp(36), 0);
        }
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) settingsPanel.getLayoutParams();
        if (params.width == width && params.gravity == gravity) return;
        params.width = width;
        params.gravity = gravity;
        settingsPanel.setLayoutParams(params);
    }

    private void initializeCurrentChannelOptions(Intent intent) {
        currentChannelIndex = intent.getIntExtra(EXTRA_CHANNEL_INDEX, -1);
        currentChannelTvgId = safeString(intent.getStringExtra(EXTRA_CHANNEL_TVG_ID));
        String channelName = safeString(intent.getStringExtra(EXTRA_CHANNEL_NAME));
        hasCurrentChannel = currentChannelIndex >= 0 && !AppStrings.isBlank(channelName);
        currentChannelName.setText(hasCurrentChannel
                ? channelName
                : getString(R.string.settings_no_current_channel));
        TextView eyebrow = findViewById(R.id.settings_current_eyebrow);
        TextView programmeTitle = findViewById(R.id.settings_current_programme);
        if (eyebrow != null && programmeTitle != null) {
            // Diseño implícito: «TVN · 001 · EN REPRODUCCIÓN», sin punto.
            int number = intent.getIntExtra(EXTRA_CHANNEL_NUMBER, -1);
            String label = hasCurrentChannel ? channelName : getString(R.string.settings_no_current_channel);
            if (hasCurrentChannel && number > 0) label += " · " + String.format(Locale.ROOT, "%03d", number);
            if (hasCurrentChannel) label += " · " + getString(R.string.settings_tab_playback);
            eyebrow.setText(label);
            String programme = safeString(intent.getStringExtra(EXTRA_PROGRAMME_TITLE));
            programmeTitle.setText(programme);
            programmeTitle.setVisibility(AppStrings.isBlank(programme) ? View.GONE : View.VISIBLE);
            fitProgrammeTitle(programmeTitle, programme);
            currentChannelName.setVisibility(View.GONE);
        }
        if (!hasCurrentChannel) {
            findViewById(R.id.current_channel_playback_card).setVisibility(View.GONE);
        }

        ArrayList<String> labels = intent.getStringArrayListExtra(EXTRA_QUALITY_LABELS);
        if (labels != null) qualityLabels = labels;
        ArrayList<Integer> bitrates = intent.getIntegerArrayListExtra(EXTRA_QUALITY_BITRATES);
        if (bitrates != null) qualityBitrates = bitrates;
        ArrayList<Integer> widths = intent.getIntegerArrayListExtra(EXTRA_QUALITY_WIDTHS);
        if (widths != null) qualityWidths = widths;
        ArrayList<Integer> heights = intent.getIntegerArrayListExtra(EXTRA_QUALITY_HEIGHTS);
        if (heights != null) qualityHeights = heights;

        automaticQuality = intent.getBooleanExtra(EXTRA_QUALITY_AUTOMATIC, false)
                && qualityLabels.size() > 1;
        selectedQualityIndex = intent.getIntExtra(EXTRA_QUALITY_SELECTED_INDEX, -1);
        if (selectedQualityIndex < 0
                || selectedQualityIndex >= qualityLabels.size()) {
            selectedQualityIndex = automaticQuality || qualityLabels.isEmpty()
                    ? -1
                    : 0;
        }
        renderQualityOptions();

        subtitlesAvailable = intent.getBooleanExtra(EXTRA_SUBTITLES_AVAILABLE, false);
        subtitlesStatus.setText(twoLine(getString(R.string.settings_subtitles_title),
                getString(R.string.subtitles_waiting_for_text)));
        subtitlesSwitch.setVisibility(subtitlesAvailable ? View.VISIBLE : View.GONE);
        subtitlesStatus.setVisibility(subtitlesAvailable ? View.GONE : View.VISIBLE);
        if (subtitlesAvailable) {
            subtitlesSwitch.setChecked(intent.getBooleanExtra(EXTRA_SUBTITLES_ENABLED, true));
            updateSubtitleSwitchLabel();
            subtitlesSwitch.setOnCheckedChangeListener((button, checked) ->
                    updateSubtitleSwitchLabel());
        }
        bindAudioOptions(intent);
        bindAudioSync(intent);
        updatePlaybackFirstFocus();
    }

    /**
     * Baja el título del programa de 1 sp en 1 sp (23 → 17) hasta que quepa en la columna. Si
     * todavía no tiene ancho, espera al primer layout; con 17 sp y sin caber queda con «…».
     */
    private void fitProgrammeTitle(TextView view, String programme) {
        if (AppStrings.isBlank(programme)) return;
        view.post(() -> fitProgrammeTitleWhenSized(view, programme));
    }

    private void fitProgrammeTitleWhenSized(TextView view, String programme) {
        int available = view.getWidth() - view.getPaddingStart() - view.getPaddingEnd();
        if (available <= 0) {
            view.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
                @Override
                public void onLayoutChange(View changed, int left, int top, int right, int bottom,
                                           int oldLeft, int oldTop, int oldRight, int oldBottom) {
                    if (view.getWidth() - view.getPaddingStart() - view.getPaddingEnd() <= 0) return;
                    view.removeOnLayoutChangeListener(this);
                    view.post(() -> fitProgrammeTitleWhenSized(view, programme));
                }
            });
            return;
        }
        float size = 28f;
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, size);
        while (size > 20f && view.getPaint().measureText(programme) > available) {
            size -= 1f;
            view.setTextSize(TypedValue.COMPLEX_UNIT_SP, size);
        }
    }

    /** Fila «Audio» (0.6.11, mockup aprobado): solo en el moderno y con más de una pista. */
    private void bindAudioOptions(Intent intent) {
        View row = findViewById(R.id.settings_audio_row);
        LinearLayout container = findViewById(R.id.settings_audio_options);
        if (row == null || container == null) return;
        ArrayList<String> labels = intent.getStringArrayListExtra(EXTRA_AUDIO_LABELS);
        ArrayList<String> keys = intent.getStringArrayListExtra(EXTRA_AUDIO_KEYS);
        boolean valid = labels != null && keys != null
                && labels.size() > 1 && labels.size() == keys.size();
        row.setVisibility(valid ? View.VISIBLE : View.GONE);
        container.removeAllViews();
        audioOptionChoices.clear();
        if (!valid) return;
        audioLabels = labels;
        audioKeys = keys;
        selectedAudioIndex = intent.getIntExtra(EXTRA_AUDIO_SELECTED_INDEX, -1);
        if (selectedAudioIndex >= labels.size()) selectedAudioIndex = -1;
        initialAudioIndex = selectedAudioIndex;
        for (int index = 0; index < labels.size(); index++) {
            final int optionIndex = index;
            ChoiceOption choice = createChoiceOption(labels.get(index), "");
            choice.root.setOnClickListener(view -> {
                selectedAudioIndex = optionIndex;
                updateAudioOptionLabels();
            });
            addWrappedChoice(container, choice);
            audioOptionChoices.add(choice);
        }
        updateAudioOptionLabels();
    }

    private void updateAudioOptionLabels() {
        for (int index = 0; index < audioOptionChoices.size(); index++) {
            audioOptionChoices.get(index).setSelected(index == selectedAudioIndex);
        }
    }

    /** Fila «Sincronía del audio»: OK vuelve al video y el ajuste queda solo sobre él. */
    private void bindAudioSync(Intent intent) {
        View row = findViewById(R.id.settings_audio_sync_row);
        TextView action = findViewById(R.id.settings_audio_sync_action);
        if (row == null || action == null) return;
        if (!hasCurrentChannel) {
            row.setVisibility(View.GONE);
            return;
        }
        action.setText(getString(R.string.settings_audio_sync_action,
                AudioSyncOffset.label(intent.getIntExtra(EXTRA_AUDIO_SYNC_MS, 0))));
        row.setVisibility(View.VISIBLE);
        row.setOnClickListener(view -> {
            adjustAudioSyncOnSave = true;
            save();
        });
    }

    /** Sistema › Audio MP2 por software (0.6.29, mockup aprobado). */
    private void bindSoftwareMp2() {
        View on = findViewById(R.id.software_mp2_on);
        View off = findViewById(R.id.software_mp2_off);
        TextView status = findViewById(R.id.software_mp2_status);
        if (on == null || off == null) return;
        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        Runnable render = () -> {
            boolean enabled = prefs.getBoolean(KEY_SOFTWARE_MP2, true);
            on.setSelected(enabled);
            off.setSelected(!enabled);
            setChoiceInUse(R.id.software_mp2_on_use, enabled);
            setChoiceInUse(R.id.software_mp2_off_use, !enabled);
        };
        on.setOnClickListener(view -> {
            prefs.edit().putBoolean(KEY_SOFTWARE_MP2, true).apply();
            render.run();
        });
        off.setOnClickListener(view -> {
            prefs.edit().putBoolean(KEY_SOFTWARE_MP2, false).apply();
            render.run();
        });
        render.run();
        if (status != null) {
            status.setText(hasPlatformMp2Decoder()
                    ? R.string.software_mp2_device_has
                    : R.string.software_mp2_device_lacks);
        }
    }

    /** Sistema: Modo tunel de video, misma fila que el audio MP2. */
    private void bindVideoTunneling() {
        View on = findViewById(R.id.video_tunneling_on);
        View off = findViewById(R.id.video_tunneling_off);
        TextView status = findViewById(R.id.video_tunneling_status);
        if (on == null || off == null) return;
        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        Runnable render = () -> {
            boolean enabled = prefs.getBoolean(KEY_VIDEO_TUNNELING, false);
            on.setSelected(enabled);
            off.setSelected(!enabled);
            setChoiceInUse(R.id.video_tunneling_on_use, enabled);
            setChoiceInUse(R.id.video_tunneling_off_use, !enabled);
        };
        on.setOnClickListener(view -> {
            prefs.edit().putBoolean(KEY_VIDEO_TUNNELING, true).apply();
            render.run();
        });
        off.setOnClickListener(view -> {
            prefs.edit().putBoolean(KEY_VIDEO_TUNNELING, false).apply();
            render.run();
        });
        render.run();
        if (status != null) {
            status.setText(hasTunneledAvcDecoder()
                    ? R.string.video_tunneling_device_has
                    : R.string.video_tunneling_device_lacks);
        }
    }

    private void setChoiceInUse(int viewId, boolean inUse) {
        View caption = findViewById(viewId);
        if (caption != null) caption.setVisibility(inUse ? View.VISIBLE : View.GONE);
    }

    /** Algún decodificador H.264 del equipo admite el modo túnel. */
    private static boolean hasTunneledAvcDecoder() {
        try {
            for (android.media.MediaCodecInfo info : new android.media.MediaCodecList(
                    android.media.MediaCodecList.REGULAR_CODECS).getCodecInfos()) {
                if (info.isEncoder()) continue;
                for (String type : info.getSupportedTypes()) {
                    if (!androidx.media3.common.MimeTypes.VIDEO_H264.equalsIgnoreCase(type)) continue;
                    if (info.getCapabilitiesForType(type).isFeatureSupported(
                            android.media.MediaCodecInfo.CodecCapabilities.FEATURE_TunneledPlayback)) {
                        return true;
                    }
                }
            }
        } catch (RuntimeException ignored) {
            // Sin lista de códecs: se informa como no disponible.
        }
        return false;
    }

    /** El equipo trae decodificador MP2 propio (entonces el de software no se usa). */
    private static boolean hasPlatformMp2Decoder() {
        try {
            for (android.media.MediaCodecInfo info : new android.media.MediaCodecList(
                    android.media.MediaCodecList.REGULAR_CODECS).getCodecInfos()) {
                if (info.isEncoder()) continue;
                for (String type : info.getSupportedTypes()) {
                    if (androidx.media3.common.MimeTypes.AUDIO_MPEG_L2.equalsIgnoreCase(type)) {
                        return true;
                    }
                }
            }
        } catch (RuntimeException ignored) {
            // Sin lista de códecs: se informa como «sin decodificador propio».
        }
        return false;
    }

    private void renderQualityOptions() {
        qualityOptionsContainer.removeAllViews();
        qualityOptionChoices.clear();
        qualityFocusButtons.clear();
        automaticQualityChoice = null;

        if (qualityLabels.isEmpty()) {
            qualityStatus.setVisibility(View.VISIBLE);
            return;
        }
        qualityStatus.setVisibility(View.GONE);

        if (qualityLabels.size() > 1) {
            automaticQualityChoice = createChoiceOption(
                    getString(R.string.settings_quality_auto),
                    getString(R.string.settings_quality_auto_detail));
            automaticQualityChoice.root.setOnClickListener(view -> {
                automaticQuality = true;
                selectedQualityIndex = -1;
                updateQualityOptionLabels();
            });
            addWrappedChoice(qualityOptionsContainer, automaticQualityChoice);
            qualityFocusButtons.add(automaticQualityChoice.root);
        }

        for (int index = 0; index < qualityLabels.size(); index++) {
            final int optionIndex = index;
            String[] parts = qualityTitleAndDetail(qualityLabels.get(index), index);
            ChoiceOption choice = createChoiceOption(parts[0], parts[1]);
            choice.root.setOnClickListener(view -> {
                automaticQuality = false;
                selectedQualityIndex = optionIndex;
                updateQualityOptionLabels();
            });
            addWrappedChoice(qualityOptionsContainer, choice);
            qualityOptionChoices.add(choice);
            qualityFocusButtons.add(choice.root);
        }
        updateQualityOptionLabels();
    }

    /** «1080p · 5.2 Mbps» se separa en título y subvalor; si falta, se usa la tasa de bits. */
    private String[] qualityTitleAndDetail(String label, int index) {
        String text = label == null ? "" : label.trim();
        int split = text.indexOf(" \u00b7 ");
        String title = split > 0 ? text.substring(0, split).trim() : text;
        String detail = split > 0 ? text.substring(split + 3).trim() : "";
        if (detail.isEmpty() && index < qualityBitrates.size()) {
            int bitrate = qualityBitrates.get(index);
            if (bitrate > 0) detail = String.format(Locale.ROOT, "%.1f Mbps", bitrate / 1_000_000f);
        }
        return new String[]{title, detail};
    }

    /** Opción elegible de Opciones: título, subvalor opcional y «EN USO» cian si está elegida. */
    private ChoiceOption createChoiceOption(String titleText, String subtitleText) {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setFocusable(true);
        root.setFocusableInTouchMode(true);
        root.setBackgroundResource(R.drawable.segment_option);
        root.setPadding(0, 0, 0, 0);
        root.setMinimumWidth(0);

        TextView title = new TextView(this);
        title.setText(titleText);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        title.setIncludeFontPadding(false);
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        title.setTextColor(getColorStateList(R.color.settings_choice_title));
        title.setDuplicateParentStateEnabled(true);
        root.addView(title, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        float width = title.getPaint().measureText(titleText);

        TextView subtitle = null;
        if (!AppStrings.isBlank(subtitleText)) {
            subtitle = new TextView(this);
            subtitle.setText(subtitleText);
            subtitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 7f);
            subtitle.setFontFeatureSettings("tnum");
            subtitle.setIncludeFontPadding(false);
            subtitle.setSingleLine(true);
            subtitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
            subtitle.setTextColor(getColorStateList(R.color.settings_choice_subtitle));
            subtitle.setDuplicateParentStateEnabled(true);
            LinearLayout.LayoutParams subtitleParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            subtitleParams.topMargin = dp(1);
            root.addView(subtitle, subtitleParams);
            width = Math.max(width, subtitle.getPaint().measureText(subtitleText));
        }

        TextView caption = new TextView(this);
        caption.setText(getString(R.string.source_selector_screens_in_use).toUpperCase(Locale.ROOT));
        caption.setTextSize(TypedValue.COMPLEX_UNIT_SP, 6.2f);
        caption.setTypeface(AppFonts.medium(this));
        caption.setLetterSpacing(0.16f);
        caption.setIncludeFontPadding(false);
        caption.setSingleLine(true);
        caption.setTextColor(0xFF00B8D9);
        caption.setVisibility(View.GONE);
        LinearLayout.LayoutParams captionParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        captionParams.topMargin = dp(2);
        root.addView(caption, captionParams);

        ChoiceOption choice = new ChoiceOption(root, title, subtitle, caption,
                (int) Math.ceil(width) + dp(1));
        root.setTag(choice);
        return choice;
    }

    /** Agrega una opción elegible y pasa a otra línea cuando no cabe en la columna. */
    private void addWrappedChoice(LinearLayout container, ChoiceOption option) {
        int lines = container.getChildCount();
        LinearLayout line = lines == 0 ? null : (LinearLayout) container.getChildAt(lines - 1);
        int lineWidth = line != null && line.getTag() instanceof Integer ? (Integer) line.getTag() : 0;
        int gap = line != null && line.getChildCount() > 0 ? dp(19) : 0;
        if (line == null || (line.getChildCount() > 0
                && lineWidth + gap + option.width > dp(426))) {
            line = new LinearLayout(this);
            line.setOrientation(LinearLayout.HORIZONTAL);
            line.setBaselineAligned(false);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            if (lines > 0) params.topMargin = dp(9);
            container.addView(line, params);
            lineWidth = 0;
            gap = 0;
        }
        LinearLayout.LayoutParams optionParams = new LinearLayout.LayoutParams(
                option.width, LinearLayout.LayoutParams.WRAP_CONTENT);
        if (gap > 0) optionParams.setMarginStart(gap);
        line.addView(option.root, optionParams);
        line.setTag(lineWidth + gap + option.width);
    }

    private static final class ChoiceOption {
        final LinearLayout root;
        final TextView title;
        final TextView subtitle;
        final TextView caption;
        final int width;

        ChoiceOption(LinearLayout root, TextView title, TextView subtitle, TextView caption, int width) {
            this.root = root;
            this.title = title;
            this.subtitle = subtitle;
            this.caption = caption;
            this.width = width;
        }

        void setSelected(boolean selected) {
            root.setSelected(selected);
            caption.setVisibility(selected ? View.VISIBLE : View.GONE);
        }
    }

    private void updateQualityOptionLabels() {
        if (automaticQualityChoice != null) {
            automaticQualityChoice.setSelected(automaticQuality);
        }
        for (int index = 0; index < qualityOptionChoices.size(); index++) {
            qualityOptionChoices.get(index).setSelected(!automaticQuality
                    && index == selectedQualityIndex);
        }
    }

    private void updateSubtitleSwitchLabel() {
        subtitlesSwitch.setText(twoLine(getString(R.string.settings_subtitles_title),
                getString(subtitlesSwitch.isChecked()
                        ? R.string.settings_subtitles_on : R.string.settings_subtitles_off)));
    }

    private void updatePlaybackFirstFocus() {
        if (!qualityFocusButtons.isEmpty()) {
            playbackFirstFocus = qualityFocusButtons.get(0);
        } else if (subtitlesAvailable) {
            playbackFirstFocus = subtitlesSwitch;
        } else if (hasCurrentChannel) {
            playbackFirstFocus = openSourceSelectorButton;
        } else {
            // Sin canal en reproducción la pestaña no tiene controles: el foco queda en ella.
            playbackFirstFocus = null;
        }
    }

    private String safeString(String value) {
        return value == null ? "" : value;
    }

    private int dp(int value) {
        return Math.max(1, Math.round(value * getResources().getDisplayMetrics().density));
    }

    private void showTab(int selectedIndex, boolean requestFocus) {
        if (tabs == null || tabPages == null) return;
        int safeIndex = Math.max(0, Math.min(selectedIndex, tabs.length - 1));
        selectedTabIndex = safeIndex;
        for (int index = 0; index < tabs.length; index++) {
            boolean selected = index == safeIndex;
            tabs[index].setSelected(selected);
            tabs[index].setTextColor(getColorStateList(R.color.settings_tab_text));
            tabs[index].setTypeface(null, selected ? android.graphics.Typeface.BOLD
                    : android.graphics.Typeface.NORMAL);
            boolean pageAppears = selected && tabPages[index].getVisibility() != View.VISIBLE;
            tabPages[index].setVisibility(selected ? View.VISIBLE : View.GONE);
            if (pageAppears && tabPages[index] instanceof android.view.ViewGroup) {
                // Animaciones B: las filas de la pestaña nueva suben escalonadas.
                android.view.ViewGroup page = (android.view.ViewGroup) tabPages[index];
                View rows = page.getChildCount() == 1 && page.getChildAt(0) instanceof android.view.ViewGroup
                        ? page.getChildAt(0) : page;
                Motion.staggerChildren((android.view.ViewGroup) rows,
                        14f * getResources().getDisplayMetrics().density);
            }
            if (selected) {
                // Columna derecha con la información de la señal (0.6.33): solo en En reproducción.
                View side = findViewById(R.id.settings_side_column);
                if (side != null) {
                    side.setVisibility(tabPages[index].getId() == R.id.tab_page_playback
                            ? View.VISIBLE : View.GONE);
                }
            }
            View first = firstFocusForTab(index);
            if (first != null) tabs[index].setNextFocusDownId(first.getId());
        }
        applyContentWidth();
        if (requestFocus) tabs[safeIndex].requestFocus();
    }

    /** Un botón por recordatorio; OK lo elimina y el foco pasa al siguiente. */
    private void refreshReminderList() {
        android.widget.LinearLayout list = findViewById(R.id.reminders_list);
        View empty = findViewById(R.id.reminders_empty);
        if (list == null || empty == null) return;
        View focused = getCurrentFocus();
        int focusedIndex = focused != null && focused.getParent() == list
                ? list.indexOfChild(focused) : -1;
        list.removeAllViews();
        java.util.List<ProgramReminder> reminders = ReminderAlerts.list(this);
        empty.setVisibility(reminders.isEmpty() ? View.VISIBLE : View.GONE);
        for (ProgramReminder reminder : reminders) {
            Button item = new Button(this);
            item.setBackgroundResource(R.drawable.focus_button);
            item.setTextColor(getColorStateList(R.color.settings_row_title));
            item.setPadding(0, 0, 0, 0);
            item.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            item.setIncludeFontPadding(false);
            item.setMinHeight(0);
            item.setMinimumHeight(0);
            item.setMinWidth(0);
            item.setMinimumWidth(0);
            item.setStateListAnimator(null);
            item.setAllCaps(false);
            item.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
            item.setLineSpacing(dp(2), 1f);
            item.setMaxLines(2);
            item.setEllipsize(android.text.TextUtils.TruncateAt.END);
            // Titulo y, debajo, canal y hora: la hora del recordatorio va en cian.
            android.text.SpannableStringBuilder text =
                    new android.text.SpannableStringBuilder(reminder.title).append('\n');
            int metaStart = text.length();
            String prefix = AppStrings.isBlank(reminder.channelName)
                    ? "" : reminder.channelName + " \u00b7 ";
            String time = ReminderAlerts.when(reminder.startMillis);
            text.append(prefix).append(time);
            text.setSpan(new android.text.style.RelativeSizeSpan(9f / 13f),
                    metaStart, text.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            text.setSpan(new android.text.style.ForegroundColorSpan(0x6BFFFFFF),
                    metaStart, metaStart + prefix.length(),
                    android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            text.setSpan(new android.text.style.ForegroundColorSpan(0xFF00B8D9),
                    metaStart + prefix.length(), text.length(),
                    android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            item.setText(text);
            item.setOnClickListener(view -> {
                ReminderAlerts.remove(this, reminder.id());
                refreshReminderList();
            });
            android.widget.LinearLayout.LayoutParams params =
                    new android.widget.LinearLayout.LayoutParams(
                            dp(740), android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
            params.bottomMargin = dp(10);
            list.addView(item, params);
        }
        if (focusedIndex >= 0) {
            View next = list.getChildCount() == 0
                    ? findViewById(R.id.reminder_permission_button)
                    : list.getChildAt(Math.min(focusedIndex, list.getChildCount() - 1));
            if (next != null) next.requestFocus();
        }
    }

    private void refreshReminderStatus() {
        if (reminderStatus != null) reminderStatus.setText(ReminderAlerts.status(this));
    }

    private void openOverlayPermission() {
        Intent intent = new Intent(
                android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                android.net.Uri.parse("package:" + getPackageName())
        );
        try {
            startActivity(intent);
        } catch (android.content.ActivityNotFoundException | SecurityException error) {
            reminderStatus.setText(getString(
                    R.string.settings_reminders_no_permission_screen,
                    ReminderAlerts.ADB_GRANT_COMMAND
            ) + "\n" + ReminderAlerts.status(this));
        }
    }

    private void scheduleReminderTest() {
        try {
            ReminderAlerts.scheduleTest(this);
        } catch (RuntimeException error) {
            reminderStatus.setText("No se pudo programar la prueba: " + error.getMessage());
            return;
        }
        refreshReminderStatus();
    }

    private View firstFocusForTab(int tabIndex) {
        if (tabIndex == providersTab) {
            LinearLayout groups = resolverGroupsContainer;
            return groups != null && groups.getChildCount() > 0
                    ? groups.getChildAt(0) : findViewById(R.id.premium_account_row);
        }
        if (tabIndex == updatesTab) {
            // Moderno: Vinculaciones va arriba; antes ▲ desde «Buscar actualizaciones»
            // saltaba a las pestañas y GitHub quedaba fuera de alcance (0.5.98).
            LinearLayout links = findViewById(R.id.system_links_container);
            return links != null && links.getChildCount() > 0 ? links.getChildAt(0) : updateButton;
        }
        switch (tabIndex) {
            case TAB_GENERAL:
                return normalizeVolume;
            case TAB_INTERFACE:
                return findViewById(R.id.channel_keys_standard);
            case TAB_REMINDERS: {
                LinearLayout list = findViewById(R.id.reminders_list);
                return list != null && list.getChildCount() > 0
                        ? list.getChildAt(0)
                        : findViewById(R.id.reminder_permission_button);
            }
            case TAB_SOURCE:
                return urlInput;
            default:
                return playbackFirstFocus == null ? tabs[TAB_PLAYBACK] : playbackFirstFocus;
        }
    }

    private void initializeResolverOptions(Intent intent) {
        ArrayList<String> resolverIds = intent.getStringArrayListExtra(EXTRA_RESOLVER_IDS);
        ArrayList<Integer> resolverCounts = intent.getIntegerArrayListExtra(EXTRA_RESOLVER_COUNTS);
        if (resolverIds != null) {
            for (int index = 0; index < resolverIds.size(); index++) {
                int count = resolverCounts != null && index < resolverCounts.size()
                        ? resolverCounts.get(index)
                        : 0;
                resolverGroupCounts.put(resolverIds.get(index), Math.max(0, count));
            }
        }

        renderAdultChannels();
        try {
            resolverCatalog = resolverCatalogRepository.load();
            renderResolverOptions();
            linkProviderColumns();
            renderHiddenChannels();
        } catch (Exception error) {
            // The catalogue is bundled with the APK. A parse failure simply
            // leaves the resolver switches empty; there is no remote resolver
            // update path to fall back to.
        }
    }

    private void renderResolverOptions() {
        if (resolverCatalog == null) return;
        resolverGroupsContainer.removeAllViews();
        resolverGroupSwitches.clear();

        // Una fila por proveedor: nombre y, debajo, sus canales; interruptor a la derecha.
        for (ResolverDefinition definition : resolverCatalog.getProviders()) {
            Switch groupSwitch = createResolverGroupSwitch(definition);
            LinearLayout.LayoutParams row = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            row.topMargin = dp(9);
            resolverGroupsContainer.addView(groupSwitch, row);
            resolverGroupSwitches.put(definition.getId(), groupSwitch);
        }
    }

    private Switch createResolverGroupSwitch(ResolverDefinition definition) {
        Switch groupSwitch = new Switch(this);
        groupSwitch.setId(View.generateViewId());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        groupSwitch.setLayoutParams(params);
        groupSwitch.setBackgroundResource(R.drawable.settings_section_card);
        groupSwitch.setFocusable(true);
        groupSwitch.setGravity(Gravity.CENTER_VERTICAL);
        groupSwitch.setPadding(0, 0, 0, 0);
        groupSwitch.setShowText(false);
        groupSwitch.setIncludeFontPadding(false);
        groupSwitch.setSwitchPadding(dp(10));
        Integer storedCount = resolverGroupCounts.get(definition.getId());
        int channelCount = storedCount == null ? 0 : storedCount;
        // Nombre a 13 sp y, debajo, «N canales» a 9 sp en gris (claro con foco).
        String name = providerDisplayName(definition);
        String count = getResources().getQuantityString(
                R.plurals.resolver_group_count, channelCount, channelCount);
        android.text.SpannableString text = new android.text.SpannableString(name + "\n" + count);
        int start = name.length() + 1;
        text.setSpan(new android.text.style.RelativeSizeSpan(9f / 13f), start, text.length(), 0);
        text.setSpan(new android.text.style.ForegroundColorSpan(0), start, text.length(), 0);
        groupSwitch.setText(text);
        groupSwitch.setTextColor(getColorStateList(R.color.settings_row_title));
        groupSwitch.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        groupSwitch.setLineSpacing(dp(2), 1f);
        groupSwitch.setThumbResource(R.drawable.settings_switch_thumb);
        groupSwitch.setTrackResource(R.drawable.settings_switch_track);
        groupSwitch.setSwitchMinWidth(dp(26));
        groupSwitch.setThumbTintList(null);
        groupSwitch.setTrackTintList(null);
        groupSwitch.setOnFocusChangeListener((view, focused) -> tintProviderCount(groupSwitch, focused));
        tintProviderCount(groupSwitch, false);
        groupSwitch.setChecked(resolverPreferences.isEnabled(definition));
        return groupSwitch;
    }


    /**
     * Opciones › Canales › Canales de adultos (0.6.36): «Desbloquear» pide la clave del usuario;
     * «Bloquear» pide confirmación y los oculta de inmediato. La lista se rehace al volver.
     */
    private void renderAdultChannels() {
        LinearLayout container = findViewById(R.id.adult_channels_container);
        if (container == null) return;
        container.removeAllViews();
        boolean unlocked = AdultChannels.isUnlocked(this);
        View row = settingsActionRow(
                getString(R.string.adult_channels_row_title),
                getString(unlocked ? R.string.adult_channels_unlocked_detail
                        : R.string.adult_channels_locked_detail),
                getString(unlocked ? R.string.adult_channels_lock : R.string.adult_channels_unlock));
        Runnable refresh = () -> {
            renderAdultChannels();
            View first = container.getChildAt(0);
            if (first != null) first.requestFocus();
        };
        row.setOnClickListener(view -> {
            if (AdultChannels.isUnlocked(this)) {
                SceneDialog.hideHostWhileShown(AdultChannelScenes.showLockConfirm(this, () -> {
                    AdultChannels.lock(this);
                    refresh.run();
                }), settingsRoot);
            } else {
                SceneDialog.hideHostWhileShown(AdultChannelScenes.showUnlock(this, refresh), settingsRoot);
            }
        });
        container.addView(row);
    }

    /**
     * Proveedores en dos columnas (0.6.39): derecha desde un proveedor va a la columna de
     * Highfly Premium y Avanzado; izquierda desde esa columna vuelve al primer proveedor.
     */
    private void linkProviderColumns() {
        if (resolverGroupsContainer == null) return;
        View target = findViewById(R.id.premium_account_row);
        if (target == null || target.getVisibility() != View.VISIBLE) {
            target = findViewById(R.id.highfly_manifest_url);
        }
        View firstProvider = null;
        for (int index = 0; index < resolverGroupsContainer.getChildCount(); index++) {
            View child = resolverGroupsContainer.getChildAt(index);
            if (!child.isFocusable()) continue;
            if (child.getId() == View.NO_ID) child.setId(View.generateViewId());
            if (firstProvider == null) firstProvider = child;
            if (target != null) child.setNextFocusRightId(target.getId());
        }
        if (firstProvider == null) return;
        int[] rightColumn = {R.id.premium_account_row, R.id.premium_region_row,
                R.id.highfly_manifest_url};
        for (int id : rightColumn) {
            View view = findViewById(id);
            if (view != null) view.setNextFocusLeftId(firstProvider.getId());
        }
    }

    private boolean hiddenChannelsExpanded;

    /**
     * Opciones › Canales › Ocultos en esta TV (0.5.90): una fila resumen; OK despliega una fila
     * por canal y OK sobre un canal lo vuelve a mostrar. La lista de canales se rehace al volver.
     */
    private void renderHiddenChannels() {
        TextView title = findViewById(R.id.hidden_channels_title);
        LinearLayout container = findViewById(R.id.hidden_channels_container);
        if (title == null || container == null) return;
        java.util.List<ChannelVisibility.Entry> hidden = new ChannelVisibility(this).hiddenEntries();
        container.removeAllViews();
        // El mockup muestra siempre la sección, aunque no haya canales ocultos («0 canales ocultos»).
        title.setVisibility(View.VISIBLE);
        container.setVisibility(View.VISIBLE);
        if (hidden.isEmpty()) hiddenChannelsExpanded = false;
        View summary = settingsActionRow(
                getResources().getQuantityString(R.plurals.hidden_channels_summary, hidden.size(), hidden.size()),
                getString(R.string.hidden_channels_detail),
                getString(hiddenChannelsExpanded ? R.string.hidden_channels_hide_list
                        : R.string.hidden_channels_show_list));
        summary.setOnClickListener(view -> {
            hiddenChannelsExpanded = !hiddenChannelsExpanded;
            renderHiddenChannels();
            View first = container.getChildAt(0);
            if (first != null) first.requestFocus();
        });
        container.addView(summary);
        if (!hiddenChannelsExpanded) return;
        for (ChannelVisibility.Entry entry : hidden) {
            View row = settingsActionRow(
                    AppStrings.isBlank(entry.name) ? entry.key : entry.name,
                    getString(R.string.hidden_channel_detail),
                    getString(R.string.hidden_channel_show));
            row.setOnClickListener(view -> {
                new ChannelVisibility(this).show(entry.key);
                int index = container.indexOfChild(view);
                renderHiddenChannels();
                View next = container.getChildAt(Math.min(index, container.getChildCount() - 1));
                if (next == null) next = urlInput2;
                if (next != null) next.requestFocus();
            });
            container.addView(row);
        }
    }

    /** Fila de Opciones con título, detalle y valor a la derecha (estilo moderno 0.5.90). */
    private View settingsActionRow(String titleText, String detailText, String valueText) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackgroundResource(R.drawable.settings_section_card);
        row.setFocusable(true);
        row.setClickable(true);
        row.setId(View.generateViewId());
        row.setPadding(0, dp(4), 0, dp(4));
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setDuplicateParentStateEnabled(true);
        TextView title = new TextView(this);
        title.setText(titleText);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        title.setTextColor(getColorStateList(R.color.settings_row_title));
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        title.setIncludeFontPadding(false);
        title.setDuplicateParentStateEnabled(true);
        texts.addView(title);
        TextView detail = new TextView(this);
        detail.setText(detailText);
        detail.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f);
        detail.setTextColor(getColorStateList(R.color.settings_row_detail));
        detail.setIncludeFontPadding(false);
        detail.setDuplicateParentStateEnabled(true);
        LinearLayout.LayoutParams detailParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        detailParams.topMargin = dp(1);
        texts.addView(detail, detailParams);
        row.addView(texts, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView value = new TextView(this);
        value.setText(valueText);
        value.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        value.setTextColor(getColorStateList(R.color.settings_action_text));
        value.setIncludeFontPadding(false);
        value.setDuplicateParentStateEnabled(true);
        row.addView(value);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.bottomMargin = dp(4);
        row.setLayoutParams(params);
        return row;
    }

    /** Fila apilada: titulo, detalle y accion debajo (GitHub en Sistema). */
    private View settingsStackedActionRow(String titleText, String detailText, String actionText) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setBackgroundResource(R.drawable.settings_section_card);
        row.setFocusable(true);
        row.setClickable(true);
        row.setId(View.generateViewId());
        row.setPadding(0, 0, 0, 0);
        TextView title = new TextView(this);
        title.setText(titleText);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        title.setTextColor(getColorStateList(R.color.settings_row_title));
        title.setIncludeFontPadding(false);
        title.setDuplicateParentStateEnabled(true);
        row.addView(title, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        TextView detail = new TextView(this);
        detail.setText(detailText);
        detail.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f);
        detail.setTextColor(getColorStateList(R.color.settings_row_detail));
        detail.setIncludeFontPadding(false);
        detail.setLineSpacing(dp(2), 1f);
        detail.setDuplicateParentStateEnabled(true);
        LinearLayout.LayoutParams detailParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        detailParams.topMargin = dp(1);
        row.addView(detail, detailParams);
        TextView action = new TextView(this);
        action.setText(actionText);
        action.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        action.setTextColor(getColorStateList(R.color.settings_action_text));
        action.setIncludeFontPadding(false);
        action.setDuplicateParentStateEnabled(true);
        LinearLayout.LayoutParams actionParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        actionParams.topMargin = dp(6);
        row.addView(action, actionParams);
        return row;
    }

    /** Nombre corto del proveedor: el catálogo trae «Meganoticias dinamico» o «TvVoo externo». */
    static String providerDisplayName(ResolverDefinition definition) {
        String name = definition.getDisplayName() == null ? "" : definition.getDisplayName().trim();
        return name.replaceAll("(?i)\\s+(din[aá]mico|externo)$", "").trim();
    }

    /** La línea «N canales» va en gris; sobre la tarjeta blanca del foco, en gris oscuro. */
    /** Foco «Flotante minimalista» (0.5.96, DISENO.md): negrita y, en filas, línea fina. */
    private static final class FocusBold extends android.text.style.StyleSpan {
        FocusBold() { super(android.graphics.Typeface.BOLD); }
    }

    private static final class FocusLine extends android.text.style.UnderlineSpan {
    }

    /** Último texto marcado: se limpia siempre, aunque Android no avise quién perdió el foco. */
    private TextView minimalFocusTarget;

    private void installMinimalFocus() {
        getWindow().getDecorView().getViewTreeObserver().addOnGlobalFocusChangeListener(
                (oldFocus, newFocus) -> {
                    if (minimalFocusTarget != null) clearMinimalFocus(minimalFocusTarget);
                    minimalFocusTarget = null;
                    styleMinimalFocus(oldFocus, false);
                    styleMinimalFocus(newFocus, true);
                    // Animaciones B (2026-11-14): lo marcado crece con resorte.
                    focusMotion(oldFocus, false);
                    focusMotion(newFocus, true);
                });
    }

    /**
     * Pestañas, opciones y acciones de texto crecen 7 %. En una fila crece solo su título (si
     * creciera la fila entera, el valor de la derecha se cortaría contra el borde del panel);
     * los interruptores solo cambian a negrita.
     */
    private void focusMotion(View view, boolean focused) {
        if (view == null || view instanceof EditText || view instanceof Switch) return;
        View target = view instanceof android.view.ViewGroup
                ? firstTextView((android.view.ViewGroup) view) : view;
        if (target == null) return;
        // El pivote se decide según la columna que recorta (ScrollView), no según la pantalla:
        // así no se cortan «Buscar actualizaciones» ni «Vincular cuenta Premium».
        Motion.focusScaleWithin(target, focused, Motion.FOCUS_SCALE, nearestScrollView(target));
    }

    private static android.widget.ScrollView nearestScrollView(View view) {
        android.view.ViewParent parent = view.getParent();
        while (parent instanceof View) {
            if (parent instanceof android.widget.ScrollView) return (android.widget.ScrollView) parent;
            parent = parent.getParent();
        }
        return null;
    }

    /** Rebote corto cuando ◀ ▶ ▲ ▼ no tiene a dónde ir: «no hay más hacia allá». */
    private void bumpFocus(int keyCode) {
        View focused = getCurrentFocus();
        float step = 5f * getResources().getDisplayMetrics().density;
        if (keyCode == android.view.KeyEvent.KEYCODE_DPAD_LEFT) Motion.bump(focused, -step, 0f);
        else if (keyCode == android.view.KeyEvent.KEYCODE_DPAD_RIGHT) Motion.bump(focused, step, 0f);
        else if (keyCode == android.view.KeyEvent.KEYCODE_DPAD_UP) Motion.bump(focused, 0f, -step * 0.8f);
        else if (keyCode == android.view.KeyEvent.KEYCODE_DPAD_DOWN) Motion.bump(focused, 0f, step * 0.8f);
    }

    /** Pasa la tecla y, si el foco no se movió con una flecha, rebota. */
    private boolean dispatchWithBump(android.view.KeyEvent event) {
        View before = getCurrentFocus();
        boolean handled = super.dispatchKeyEvent(event);
        int key = event.getKeyCode();
        boolean arrow = key == android.view.KeyEvent.KEYCODE_DPAD_LEFT || key == android.view.KeyEvent.KEYCODE_DPAD_RIGHT
                || key == android.view.KeyEvent.KEYCODE_DPAD_UP || key == android.view.KeyEvent.KEYCODE_DPAD_DOWN;
        if (arrow && event.getAction() == android.view.KeyEvent.ACTION_DOWN && before != null
                && getCurrentFocus() == before && !(before instanceof EditText)) {
            bumpFocus(key);
        }
        return handled;
    }

    private static void clearMinimalFocus(TextView target) {
        CharSequence current = target.getText();
        if (!(current instanceof android.text.Spanned)) return;
        android.text.Spanned spanned = (android.text.Spanned) current;
        if (spanned.getSpans(0, spanned.length(), FocusBold.class).length == 0
                && spanned.getSpans(0, spanned.length(), FocusLine.class).length == 0) return;
        android.text.SpannableString text = new android.text.SpannableString(current);
        for (Object span : text.getSpans(0, text.length(), FocusBold.class)) text.removeSpan(span);
        for (Object span : text.getSpans(0, text.length(), FocusLine.class)) text.removeSpan(span);
        target.setText(text);
    }

    /**
     * Las filas (y los interruptores, salvo los de las listas) ponen su título en negrita con una
     * línea fina debajo;
     * las opciones y acciones de texto solo en negrita (su línea la dibuja el fondo). Los
     * spans propios se quitan al perder el foco, sin tocar el resto del texto.
     */
    private void styleMinimalFocus(View view, boolean focused) {
        if (view == null || view instanceof EditText) return;
        if (tabs != null) {
            for (TextView tab : tabs) if (tab == view) return;
        }
        TextView target;
        // Diseño implícito (0.7.07): el foco nunca dibuja línea; solo negrita en el primer texto.
        boolean line = false;
        if (view instanceof Switch) {
            target = (TextView) view;
        } else if (view instanceof TextView) {
            target = (TextView) view;
        } else if (view instanceof android.view.ViewGroup) {
            target = firstTextView((android.view.ViewGroup) view);
        } else {
            return;
        }
        if (target == null) return;
        CharSequence current = target.getText();
        if (current == null || current.length() == 0) return;
        android.text.SpannableString text = new android.text.SpannableString(current);
        for (Object span : text.getSpans(0, text.length(), FocusBold.class)) text.removeSpan(span);
        for (Object span : text.getSpans(0, text.length(), FocusLine.class)) text.removeSpan(span);
        if (focused) {
            int end = android.text.TextUtils.indexOf(text, '\n');
            if (end < 0) end = text.length();
            text.setSpan(new FocusBold(), 0, end, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            if (line) text.setSpan(new FocusLine(), 0, end, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            minimalFocusTarget = target;
        }
        target.setText(text);
    }

    private static TextView firstTextView(android.view.ViewGroup group) {
        for (int index = 0; index < group.getChildCount(); index++) {
            View child = group.getChildAt(index);
            if (child.getVisibility() != View.VISIBLE) continue;
            if (child instanceof TextView) return (TextView) child;
            if (child instanceof android.view.ViewGroup) {
                TextView found = firstTextView((android.view.ViewGroup) child);
                if (found != null) return found;
            }
        }
        return null;
    }

    private void tintProviderCount(Switch groupSwitch, boolean focused) {
        CharSequence current = groupSwitch.getText();
        if (!(current instanceof android.text.Spanned)) return;
        android.text.SpannableString text = new android.text.SpannableString(current);
        for (android.text.style.ForegroundColorSpan span
                : text.getSpans(0, text.length(), android.text.style.ForegroundColorSpan.class)) {
            int start = text.getSpanStart(span);
            int end = text.getSpanEnd(span);
            text.removeSpan(span);
            text.setSpan(new android.text.style.ForegroundColorSpan(
                    getColorStateList(R.color.settings_row_detail).getColorForState(
                            focused ? new int[]{android.R.attr.state_focused} : new int[0], 0)),
                    start, end, 0);
        }
        groupSwitch.setText(text);
    }

    private void moveTabFromRemote(int delta) {
        int nextIndex = (selectedTabIndex + delta + tabs.length) % tabs.length;
        showTab(nextIndex, false);
        tabs[nextIndex].requestFocus();
    }

    private boolean isTextFieldFocused() {
        return getCurrentFocus() instanceof EditText;
    }

    private boolean isTabFocused() {
        View focusedView = getCurrentFocus();
        if (focusedView == null || tabs == null) return false;
        for (TextView tab : tabs) {
            if (focusedView == tab) return true;
        }
        return false;
    }

    private boolean isDescendantOf(View view, View ancestor) {
        View current = view;
        while (current != null) {
            if (current == ancestor) return true;
            if (!(current.getParent() instanceof View)) return false;
            current = (View) current.getParent();
        }
        return false;
    }

    private void ensureSettingsControlVisible(View focusedView) {
        if (settingsContent == null || focusedView == null) return;
        focusedView.post(() -> {
            if (isFinishing() || settingsContent.getHeight() <= 0) return;
            Rect visibleRect = new Rect();
            focusedView.getDrawingRect(visibleRect);
            settingsContent.offsetDescendantRectToMyCoords(focusedView, visibleRect);

            int topEdge = settingsContent.getScrollY();
            int bottomEdge = topEdge + settingsContent.getHeight();
            int margin = dp(12);
            if (visibleRect.top < topEdge) {
                settingsContent.smoothScrollTo(
                        0,
                        Math.max(0, visibleRect.top - margin)
                );
            } else if (visibleRect.bottom > bottomEdge) {
                settingsContent.smoothScrollTo(
                        0,
                        Math.max(0, visibleRect.bottom - settingsContent.getHeight() + margin)
                );
            }
        });
    }

    private boolean hasHorizontalTargetInCurrentPage(int keyCode) {
        View focusedView = getCurrentFocus();
        if (focusedView == null || tabPages == null
                || selectedTabIndex < 0 || selectedTabIndex >= tabPages.length) {
            return false;
        }
        int direction = keyCode == android.view.KeyEvent.KEYCODE_DPAD_LEFT
                ? View.FOCUS_LEFT
                : View.FOCUS_RIGHT;
        View target = focusedView.focusSearch(direction);
        if (target == null) return false;
        return isDescendantOf(target, tabPages[selectedTabIndex]);
    }

    private boolean isFooterButtonFocused() {
        View focusedView = getCurrentFocus();
        return focusedView == saveButton || focusedView == cancelButton;
    }

    /** Búsqueda en curso: el botón no se deshabilita para no perder el foco (0.5.98). */
    private boolean checkingUpdates;

    private void checkForUpdates() {
        if (!BuildConfig.ENABLE_APP_UPDATES || checkingUpdates) return;
        checkingUpdates = true;
        updateStatus.setText(R.string.update_checking);
        updateStatus.setVisibility(View.VISIBLE);
        appUpdater.checkForUpdates(new AppUpdater.CheckListener() {
            @Override
            public void onUpdateAvailable(UpdateInfo update) {
                checkingUpdates = false;
                updateStatus.setText(getString(
                        R.string.update_found,
                        update.getVersionName()
                ));
            }

            @Override
            public void onUpToDate() {
                checkingUpdates = false;
                updateStatus.setText(R.string.update_up_to_date);
            }

            @Override
            public void onError(Throwable error) {
                checkingUpdates = false;
                updateStatus.setText(getString(
                        R.string.update_check_error,
                        error == null || error.getMessage() == null
                                ? getString(R.string.unknown_error)
                                : error.getMessage()
                ));
            }
        });
    }

    /**
     * Lista 2 en uso: el interruptor manda (moderno). El clásico no tiene interruptor: conserva el
     * estado guardado y enciende una dirección distinta de la pública que se escriba a mano.
     */
    private boolean playlistTwoEnabled(String value2) {
        if (playlistTwoSwitch != null) return playlistTwoSwitch.isChecked();
        return getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean(KEY_PLAYLIST_ENABLED_2, false)
                || !value2.equals(DEFAULT_PLAYLIST_URL_2);
    }

    /** Lista 1 en uso: su interruptor en el moderno; en el clásico, basta con la dirección. */
    private boolean playlistOneEnabled() {
        return playlistOneSwitch == null || playlistOneSwitch.isChecked();
    }

    private void save() {
        String value = urlInput.getText().toString().trim();
        String value2 = urlInput2.getText().toString().trim();
        String highflyManifest = highflyManifestUrlInput.getText().toString().trim();
        // Cada lista M3U se usa con dirección e interruptor encendido (0.6.13); apagada conserva
        // la dirección. El editor web decide qué canales se publican.
        boolean enabled1 = !AppStrings.isBlank(value) && playlistOneEnabled();
        boolean enabled2 = !AppStrings.isBlank(value2) && playlistTwoEnabled(value2);
        boolean hasPublishedProviderChannels = getIntent().getBooleanExtra(
                EXTRA_HAS_PUBLISHED_PROVIDER_CHANNELS,
                false
        );
        if (!enabled1 && !enabled2 && !hasPublishedProviderChannels) {
            errorText.setText(R.string.playlist_source_required);
            errorText.setVisibility(View.VISIBLE);
            showTab(TAB_SOURCE, false);
            urlInput.requestFocus();
            return;
        }
        if (enabled1 && !isValidPlaylistUrl(value)) {
            errorText.setText(R.string.url_required);
            errorText.setVisibility(View.VISIBLE);
            showTab(TAB_SOURCE, false);
            urlInput.requestFocus();
            return;
        }
        if (enabled2 && !isValidPlaylistUrl(value2)) {
            errorText.setText(R.string.url_required);
            errorText.setVisibility(View.VISIBLE);
            showTab(TAB_SOURCE, false);
            urlInput2.requestFocus();
            return;
        }
        if (!HighflyStreamResolver.isAllowedManifestUrl(highflyManifest)) {
            errorText.setText(R.string.highfly_manifest_url_required);
            errorText.setVisibility(View.VISIBLE);
            showTab(providersTab >= 0 ? providersTab : TAB_SOURCE, false);
            highflyManifestUrlInput.requestFocus();
            return;
        }
        getSharedPreferences(PREFS, MODE_PRIVATE)
                .edit()
                .putString(KEY_PLAYLIST_URL, value)
                .putString(KEY_PLAYLIST_URL_2, value2)
                .putString(KEY_HIGHFLY_MANIFEST_URL, highflyManifest)
                .putBoolean(KEY_PLAYLIST_ENABLED, enabled1)
                .putBoolean(KEY_PLAYLIST_ENABLED_2, enabled2)
                .putBoolean(KEY_INVERT_CHANNEL_KEYS, invertChannelKeys.isChecked())
                .putBoolean(KEY_NORMALIZE_VOLUME, normalizeVolume.isChecked())
                .putBoolean(KEY_AUTO_RECONNECT, autoReconnect.isChecked())
                .apply();
        for (Map.Entry<String, Switch> entry : resolverGroupSwitches.entrySet()) {
            ResolverDefinition definition = resolverCatalog == null
                    ? null
                    : resolverCatalog.getById(entry.getKey());
            if (definition != null) {
                resolverPreferences.setEnabled(definition, entry.getValue().isChecked());
            }
        }
        Intent result = new Intent()
                .putExtra(KEY_PLAYLIST_URL, value)
                .putExtra(KEY_PLAYLIST_URL_2, value2)
                .putExtra(KEY_PLAYLIST_ENABLED, enabled1)
                .putExtra(KEY_PLAYLIST_ENABLED_2, enabled2)
                .putExtra(EXTRA_OPEN_SOURCE_SELECTOR, openSourceSelectorOnSave)
                .putExtra(EXTRA_ADJUST_LOGO_SIZE, adjustLogoSizeOnSave)
                .putExtra(EXTRA_ADJUST_AUDIO_SYNC, adjustAudioSyncOnSave);
        adjustAudioSyncOnSave = false;
        openSourceSelectorOnSave = false;
        adjustLogoSizeOnSave = false;
        if (hasCurrentChannel) {
            result.putExtra(EXTRA_CHANNEL_INDEX, currentChannelIndex)
                    .putExtra(EXTRA_CHANNEL_TVG_ID, currentChannelTvgId)
                    .putExtra(EXTRA_CHANNEL_NAME, currentChannelName.getText().toString());
            if (!qualityLabels.isEmpty() && selectedQualityIndex >= 0
                && selectedQualityIndex < qualityLabels.size()) {
                result.putExtra(EXTRA_QUALITY_AUTOMATIC, false)
                        .putExtra(
                                EXTRA_QUALITY_BITRATE,
                                selectedQualityIndex < qualityBitrates.size()
                                        ? qualityBitrates.get(selectedQualityIndex)
                                        : 0
                        )
                        .putExtra(
                                EXTRA_QUALITY_WIDTH,
                                selectedQualityIndex < qualityWidths.size()
                                        ? qualityWidths.get(selectedQualityIndex)
                                        : 0
                        )
                        .putExtra(
                                EXTRA_QUALITY_HEIGHT,
                                selectedQualityIndex < qualityHeights.size()
                                        ? qualityHeights.get(selectedQualityIndex)
                                        : 0
                        );
            } else if (!qualityLabels.isEmpty()) {
                result.putExtra(EXTRA_QUALITY_AUTOMATIC, true);
            }
            if (subtitlesAvailable) {
                result.putExtra(EXTRA_SUBTITLES_ENABLED, subtitlesSwitch.isChecked());
            }
            if (selectedAudioIndex >= 0 && selectedAudioIndex != initialAudioIndex
                    && selectedAudioIndex < audioKeys.size()) {
                result.putExtra(EXTRA_AUDIO_KEY, audioKeys.get(selectedAudioIndex));
            }
        }
        setResult(RESULT_OK, result);
        finish();
    }

    private static boolean isValidPlaylistUrl(String value) {
        if (value == null || value.isEmpty()) return false;
        Uri uri = Uri.parse(value);
        String scheme = uri.getScheme();
        return scheme != null
                && (scheme.equalsIgnoreCase("http") || scheme.equalsIgnoreCase("https"))
                && uri.getHost() != null;
    }

    /**
     * Atrás aplica los cambios y vuelve al canal; sin lista configurada no se sale. Desde
     * Android 13 lo hace el {@code OnBackInvokedCallback} registrado en {@code onCreate}.
     */
    @Override
    @SuppressWarnings("deprecation")
    @android.annotation.SuppressLint("GestureBackNavigation")
    public void onBackPressed() {
        if (hasExistingUrl) save();
    }

    @Override
    public boolean dispatchKeyEvent(android.view.KeyEvent event) {
        if (event.getAction() == android.view.KeyEvent.ACTION_DOWN) {
            boolean horizontalKey = event.getKeyCode() == android.view.KeyEvent.KEYCODE_DPAD_LEFT
                    || event.getKeyCode() == android.view.KeyEvent.KEYCODE_DPAD_RIGHT;
            if (horizontalKey) {
                // Left/right changes tabs only while the tab bar itself has focus.
                // Content controls must receive the key and must never escape
                // to the tab bar.
                if (isTabFocused()) {
                    moveTabFromRemote(
                            event.getKeyCode() == android.view.KeyEvent.KEYCODE_DPAD_LEFT
                                    ? -1
                                    : 1
                    );
                    return true;
                }
                if (isTextFieldFocused() || isFooterButtonFocused()
                        || hasHorizontalTargetInCurrentPage(event.getKeyCode())) {
                    return dispatchWithBump(event);
                }
                // There is no horizontal control in this page. Keep focus where it
                // is instead of allowing Android's fallback search to reach a tab.
                bumpFocus(event.getKeyCode());
                return true;
            }
            if (event.getKeyCode() == android.view.KeyEvent.KEYCODE_DPAD_UP
                    && getCurrentFocus() == firstFocusForTab(selectedTabIndex)) {
                tabs[selectedTabIndex].requestFocus();
                return true;
            }
        }
        return dispatchWithBump(event);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        if (appUpdater != null && appUpdater.onActivityResult(requestCode)) return;
        super.onActivityResult(requestCode, resultCode, data);
    }

    /** Sistema › Vinculaciones (0.5.91): GitHub. Premium vive en Proveedores desde la 0.6.02. */
    private void bindSystemLinks() {
        refreshSystemLinks();
    }

    private void refreshSystemLinks() {
        LinearLayout container = findViewById(R.id.system_links_container);
        if (container == null) return;
        container.removeAllViews();
        GitHubCredentialStore githubStore = new GitHubCredentialStore(this);
        boolean githubLinked = githubStore.linked();
        container.addView(settingsStackedActionRow(
                getString(R.string.github_row_title),
                getString(githubLinked
                        ? R.string.github_link_row_detail_linked : R.string.github_link_row_detail),
                getString(githubLinked
                        ? R.string.github_link_linked : R.string.premium_link_action)));
        View githubRow = container.getChildAt(0);
        githubRow.setOnClickListener(view -> {
            Runnable startLink = () -> SceneDialog.hideHostWhileShown(
                    ChannelActionScenes.showGitHubLink(this, this::refreshSystemLinks), settingsRoot);
            if (new GitHubCredentialStore(this).linked()) {
                SceneDialog.hideHostWhileShown(
                        ChannelActionScenes.showGitHubRelinkConfirm(this, startLink), settingsRoot);
            } else {
                startLink.run();
            }
        });
    }

    private LinearLayout.LayoutParams linkRowParams() {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        // Igual separación que el resto de filas (0.5.94); antes quedaban pegadas.
        params.bottomMargin = dp(4);
        return params;
    }

    private void showPremiumPairing() {
        SceneDialog.hideHostWhileShown(
                PremiumScenes.showPairing(this, this::refreshPremiumSection), settingsRoot);
    }

    /** Sección «Highfly Premium» (solo en el estilo moderno). */
    private void bindPremiumSection() {
        View row = findViewById(R.id.premium_account_row);
        if (row == null) return;
        HighflyPremiumCredentialStore store = HighflyPremiumCredentialStore.getInstance(this);
        // Las escenas Premium se ven solas: el menu translucido se oculta mientras estan abiertas.
        row.setOnClickListener(view -> {
            if (store.hasCredential() && store.isUsable()) {
                SceneDialog.hideHostWhileShown(PremiumScenes.showManage(this,
                        this::showPremiumPairing,
                        this::refreshPremiumSection), settingsRoot);
            } else {
                showPremiumPairing();
            }
        });
        LinearLayout options = findViewById(R.id.premium_region_options);
        options.removeAllViews();
        premiumRegionChoices.clear();
        premiumRegionValues.clear();
        int[] labels = {
                R.string.premium_region_auto, R.string.premium_region_main,
                R.string.premium_region_us1, R.string.premium_region_us2,
                R.string.premium_region_eu1
        };
        HighflyPremiumRegion[] regions = HighflyPremiumRegion.values();
        for (int index = 0; index < regions.length; index++) {
            HighflyPremiumRegion region = regions[index];
            ChoiceOption choice = createChoiceOption(getString(labels[index]), "");
            choice.root.setOnClickListener(view -> {
                store.setRegion(region);
                refreshPremiumSection();
            });
            addWrappedChoice(options, choice);
            premiumRegionChoices.add(choice);
            premiumRegionValues.add(region);
        }
        refreshPremiumSection();
    }

    private void refreshPremiumSection() {
        TextView title = findViewById(R.id.premium_account_title);
        if (title == null) return;
        TextView detail = findViewById(R.id.premium_account_detail);
        TextView detail2 = findViewById(R.id.premium_account_detail2);
        TextView action = findViewById(R.id.premium_account_action);
        View regionRow = findViewById(R.id.premium_region_row);
        HighflyPremiumCredentialStore store = HighflyPremiumCredentialStore.getInstance(this);
        HighflyPremiumCredentialStore.State state = store.state();
        if (state.status == HighflyPremiumCredentialStore.Status.NOT_CONFIGURED) {
            title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
            title.setTypeface(null, android.graphics.Typeface.NORMAL);
            title.setTextColor(getColorStateList(R.color.settings_row_title));
            title.setText(R.string.premium_link_title);
            detail.setText(R.string.premium_link_description);
            if (detail2 != null) detail2.setVisibility(View.GONE);
            action.setText(R.string.premium_link_action);
            regionRow.setVisibility(View.GONE);
            return;
        }
        boolean valid = state.status == HighflyPremiumCredentialStore.Status.VALID;
        if (valid) {
            String plan = getString(planName(state.plan));
            title.setText(plan);
            title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f);
            title.setTypeface(null, android.graphics.Typeface.BOLD);
            title.setTextColor(getColor(R.color.white));
            if (state.expiresAtMillis > 0L) {
                detail.setText(getString(R.string.premium_plan_renews_expires, plan,
                        PremiumScenes.date(state.expiresAtMillis)));
            } else {
                detail.setText(getString(R.string.premium_plan_renews, plan));
            }
            java.util.Date verified = new java.util.Date(state.verifiedAtMillis);
            if (detail2 != null) {
                detail2.setText(getString(R.string.premium_verified_detail,
                        PremiumScenes.date(state.verifiedAtMillis),
                        new java.text.SimpleDateFormat("HH:mm", Locale.getDefault()).format(verified)));
                detail2.setVisibility(View.VISIBLE);
            }
            action.setText(R.string.premium_manage_action);
        } else {
            title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f);
            title.setTypeface(null, android.graphics.Typeface.BOLD);
            title.setTextColor(getColor(R.color.white));
            title.setText(R.string.premium_status_rejected);
            detail.setText(R.string.premium_status_rejected_detail);
            if (detail2 != null) detail2.setVisibility(View.GONE);
            action.setText(R.string.premium_link_action);
        }
        regionRow.setVisibility(valid ? View.VISIBLE : View.GONE);
        HighflyPremiumRegion selected = store.region();
        for (int index = 0; index < premiumRegionChoices.size(); index++) {
            premiumRegionChoices.get(index).setSelected(premiumRegionValues.get(index) == selected);
        }
    }

    private static int planName(HighflyPremiumAccount.Plan plan) {
        switch (plan) {
            case YEARLY: return R.string.premium_plan_yearly;
            case MONTHLY: return R.string.premium_plan_monthly;
            case STANDARD: return R.string.premium_plan_standard;
            case PRO: return R.string.premium_plan_pro;
            default: return R.string.premium_plan_premium;
        }
    }

    /** Reloj con fecha como en la Guía: «Lunes 28 · 21:38», la hora en blanco. */
    private final Runnable updateSettingsClock = new Runnable() {
        @Override public void run() {
            android.widget.TextView clock = findViewById(R.id.settings_clock);
            if (clock == null) return;
            java.util.Date now = new java.util.Date();
            String time = new java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault())
                    .format(now);
            String day = new java.text.SimpleDateFormat("EEEE d",
                    java.util.Locale.forLanguageTag("es-CL")).format(now);
            if (!day.isEmpty()) {
                day = day.substring(0, 1).toUpperCase(java.util.Locale.ROOT) + day.substring(1);
            }
            android.text.SpannableString text = new android.text.SpannableString(
                    day + "  ·  " + time);
            text.setSpan(new android.text.style.ForegroundColorSpan(getColor(R.color.white)),
                    text.length() - time.length(), text.length(),
                    android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            clock.setText(text);
            mainHandler.postDelayed(this, 30_000);
        }
    };

    @Override
    protected void onResume() {
        super.onResume();
        if (settingsRoot != null) settingsRoot.setVisibility(View.VISIBLE);
        mainHandler.removeCallbacks(updateSettingsClock);
        updateSettingsClock.run();
        refreshReminderStatus();
        refreshReminderList();
        refreshPremiumSection();
        enterImmersiveMode();
        if (appUpdater != null) appUpdater.onHostResume();
    }

    @Override
    protected void onPause() {
        mainHandler.removeCallbacks(updateSettingsClock);
        if (appUpdater != null) appUpdater.onHostPause();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (appUpdater != null) appUpdater.destroy();
        if (focusVisibilityListener != null) {
            ViewTreeObserver observer = getWindow().getDecorView().getViewTreeObserver();
            if (observer.isAlive()) {
                observer.removeOnGlobalFocusChangeListener(focusVisibilityListener);
            }
        }
        updateExecutor.shutdownNow();
        super.onDestroy();
    }

    private void enterImmersiveMode() {
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController controller = getWindow().getInsetsController();
            if (controller != null) {
                controller.hide(WindowInsets.Type.statusBars() | WindowInsets.Type.navigationBars());
                controller.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            }
        } else {
            getWindow().getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_FULLSCREEN |
                    View.SYSTEM_UI_FLAG_HIDE_NAVIGATION |
                    View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        }
    }
}
