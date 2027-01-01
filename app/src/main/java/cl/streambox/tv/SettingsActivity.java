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
    /** Resultado: volver todos los canales a su señal principal al volver al reproductor. */
    public static final String EXTRA_RESET_SOURCE_CHOICES = "reset_source_choices";
    /** Resultado: abrir el panel de voz al volver al reproductor (Labs › Probar búsqueda). */
    public static final String EXTRA_OPEN_VOICE_TEST = "open_voice_test";
    /** Al volver, MainActivity abre el ajuste en vivo del tamaño del logo (0.5.60). */
    public static final String EXTRA_ADJUST_LOGO_SIZE = "adjust_logo_size";
    public static final String EXTRA_CHANNEL_LOGO_KEY = "channel_logo_key";

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService updateExecutor = Executors.newSingleThreadExecutor();

    private WeatherCityEditor weatherCityEditor;
    private EditText urlInput;
    private EditText urlInput2;
    /** Interruptores de las listas (0.6.13); null en el estilo clásico. */
    @Nullable private Switch playlistOneSwitch;
    @Nullable private Switch playlistTwoSwitch;
    @Nullable private TextView playlistOneStatus;
    @Nullable private TextView playlistTwoStatus;
    /** Al cargar o revertir un interruptor de lista no se guarda de nuevo (solo actualiza). */
    private boolean suppressPlaylistAutoSave;
    private EditText highflyManifestUrlInput;
    private TextView errorText;
    private boolean channelKeysInverted;
    private RemoteShortcutsEditor shortcutsEditor;
    private Switch normalizeVolume;
    private Switch autoReconnect;
    private Switch autoBackup;
    private View openSourceSelectorButton;
    private View sourceResetRow;
    private boolean openSourceSelectorOnSave;
    private boolean sourceChoicesResetOnSave;
    private boolean adjustLogoSizeOnSave;
    private boolean openVoiceTestOnSave;
    private View updateButton;
    private TextView updateStatus;
    private TextView reminderStatus;
    private AppUpdater appUpdater;
    private boolean hasExistingUrl;
    private TextView[] tabs;
    private View[] tabPages;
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
    private int labsTab = -1;
    private LabsPanel labsPanel;
    private Runnable imageQualityRender;
    private TextView currentChannelName;
    private LinearLayout qualityOptionsContainer;
    private TextView qualityStatus;
    private Switch subtitlesSwitch;
    private TextView subtitlesStatus;
    /** Estado del interruptor de subtítulos, como texto a la derecha (rediseño). */
    private TextView subtitlesSwitchStatus;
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
    private final List<OptionChip> audioOptionButtons = new ArrayList<>();
    private boolean adjustAudioSyncOnSave;
    private boolean automaticQuality;
    private int selectedQualityIndex = -1;
    private ArrayList<String> qualityLabels = new ArrayList<>();
    private ArrayList<Integer> qualityBitrates = new ArrayList<>();
    private ArrayList<Integer> qualityWidths = new ArrayList<>();
    private ArrayList<Integer> qualityHeights = new ArrayList<>();
    private OptionChip automaticQualityButton;
    private final List<OptionChip> qualityOptionButtons = new ArrayList<>();
    private final List<View> qualityFocusButtons = new ArrayList<>();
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
        AppFonts.exact(getWindow().getDecorView());
        bindPremiumSection();
        bindSystemLinks();
        bindSoftwareMp2();
        bindVideoTunneling();
        bindImageQuality();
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
                    () -> handleSettingsBack());
        }

        urlInput = findViewById(R.id.playlist_url);
        urlInput2 = findViewById(R.id.playlist_url_2);
        playlistOneSwitch = findViewById(R.id.playlist_enabled_1);
        playlistTwoSwitch = findViewById(R.id.playlist_enabled_2);
        playlistOneStatus = findViewById(R.id.playlist_1_status);
        playlistTwoStatus = findViewById(R.id.playlist_2_status);
        highflyManifestUrlInput = findViewById(R.id.highfly_manifest_url);
        errorText = findViewById(R.id.url_error);
        normalizeVolume = findViewById(R.id.normalize_volume);
        autoReconnect = findViewById(R.id.auto_reconnect);
        autoBackup = findViewById(R.id.auto_backup);
        openSourceSelectorButton = findViewById(R.id.open_source_selector);
        updateButton = findViewById(R.id.check_updates_row);
        updateStatus = findViewById(R.id.update_status);
        reminderStatus = findViewById(R.id.reminder_status);
        findViewById(R.id.reminder_permission_button).setOnClickListener(v -> openOverlayPermission());
        findViewById(R.id.reminder_test_button).setOnClickListener(v -> scheduleReminderTest());
        refreshReminderStatus();
        refreshReminderList();
        settingsContent = findViewById(R.id.settings_content);
        currentChannelName = findViewById(R.id.settings_current_channel_name);
        qualityOptionsContainer = findViewById(R.id.settings_quality_options);
        qualityStatus = findViewById(R.id.settings_quality_status);
        subtitlesSwitch = findViewById(R.id.settings_subtitles_switch);
        subtitlesStatus = findViewById(R.id.settings_subtitles_status);
        subtitlesSwitchStatus = findViewById(R.id.settings_subtitles_switch_status);
        resolverGroupsContainer = findViewById(R.id.resolver_groups_container);
        int[] tabIds = {R.id.tab_playback, R.id.tab_general, R.id.tab_interface,
                R.id.tab_reminders, R.id.tab_source, R.id.tab_providers, R.id.tab_updates,
                R.id.tab_labs};
        int[] pageIds = {R.id.tab_page_playback, R.id.tab_page_general, R.id.tab_page_interface,
                R.id.tab_page_reminders, R.id.tab_page_source, R.id.tab_page_providers,
                R.id.tab_page_updates, R.id.tab_page_labs};
        ArrayList<TextView> foundTabs = new ArrayList<>();
        ArrayList<View> foundPages = new ArrayList<>();
        for (int index = 0; index < tabIds.length; index++) {
            TextView tab = findViewById(tabIds[index]);
            View page = findViewById(pageIds[index]);
            if (tab == null || page == null) continue; // el clásico no tiene «Proveedores»
            if (tabIds[index] == R.id.tab_providers) providersTab = foundTabs.size();
            if (tabIds[index] == R.id.tab_updates) updatesTab = foundTabs.size();
            if (tabIds[index] == R.id.tab_labs) labsTab = foundTabs.size();
            foundTabs.add(tab);
            foundPages.add(page);
        }
        tabs = foundTabs.toArray(new TextView[0]);
        tabPages = foundPages.toArray(new View[0]);
        labsPanel = new LabsPanel(this);
        labsPanel.bind();
        placeTabs();
        collectSectionLabels();

        appUpdater = new AppUpdater(this, updateExecutor, mainHandler);
        resolverCatalogRepository = new ResolverCatalogRepository(this);
        resolverPreferences = new ResolverPreferences(this);
        urlInput.setText(existingUrl);
        urlInput.setSelection(urlInput.length());
        urlInput2.setText(existingUrl2 == null ? "" : existingUrl2);
        // Cursor al final: con ▶ el foco pasa al interruptor sin recorrer la dirección.
        urlInput2.setSelection(urlInput2.length());
        // Sin «Guardar»: cada lista se guarda al instante al encenderla o apagarla.
        if (playlistOneSwitch != null) {
            playlistOneSwitch.setOnCheckedChangeListener(
                    (button, checked) -> onPlaylistToggled(playlistOneSwitch));
        }
        if (playlistTwoSwitch != null) {
            playlistTwoSwitch.setOnCheckedChangeListener(
                    (button, checked) -> onPlaylistToggled(playlistTwoSwitch));
        }
        loadPlaylistSwitches(prefs);
        String initialHighflyManifest = prefs.getString(
                KEY_HIGHFLY_MANIFEST_URL,
                DEFAULT_HIGHFLY_MANIFEST_URL
        );
        if (LEGACY_HIGHFLY_MANIFEST_URL.equals(initialHighflyManifest)
                || AppStrings.isBlank(initialHighflyManifest)) {
            initialHighflyManifest = DEFAULT_HIGHFLY_MANIFEST_URL;
        }
        highflyManifestUrlInput.setText(initialHighflyManifest);
        channelKeysInverted = prefs.getBoolean(KEY_INVERT_CHANNEL_KEYS, false);
        normalizeVolume.setChecked(prefs.getBoolean(KEY_NORMALIZE_VOLUME, false));
        autoReconnect.setChecked(prefs.getBoolean(KEY_AUTO_RECONNECT, true));
        PlaybackPreferences playbackPreferences = new PlaybackPreferences(this);
        autoBackup.setChecked(playbackPreferences.isAutoBackupEnabled());
        // Título a 13 sp y detalle a 9 sp en dos líneas del mismo Switch, con 15 dp entre
        // líneas base (rediseño).
        normalizeVolume.setText(twoLine(getString(R.string.normalize_volume),
                getString(R.string.normalize_volume_description), 9f / 13f, dp(15)));
        autoReconnect.setText(twoLine(getString(R.string.settings_auto_reconnect),
                getString(R.string.settings_auto_reconnect_description), 9f / 13f, dp(15)));
        autoBackup.setText(twoLine(getString(R.string.settings_auto_backup),
                getString(R.string.settings_auto_backup_description), 9f / 13f, dp(15)));
        // Los interruptores se guardan al instante, también los de las listas. El estado va
        // como texto a la derecha («Activado» en cian), sin tocar la bolita dibujada.
        TextView normalizeStatus = findViewById(R.id.normalize_volume_status);
        TextView reconnectStatus = findViewById(R.id.auto_reconnect_status);
        TextView autoBackupStatus = findViewById(R.id.auto_backup_status);
        updateSwitchStatus(normalizeStatus, normalizeVolume.isChecked());
        updateSwitchStatus(reconnectStatus, autoReconnect.isChecked());
        updateSwitchStatus(autoBackupStatus, autoBackup.isChecked());
        normalizeVolume.setOnCheckedChangeListener((button, checked) -> {
            persistToggle(KEY_NORMALIZE_VOLUME, checked);
            updateSwitchStatus(normalizeStatus, checked);
        });
        autoReconnect.setOnCheckedChangeListener((button, checked) -> {
            persistToggle(KEY_AUTO_RECONNECT, checked);
            updateSwitchStatus(reconnectStatus, checked);
        });
        autoBackup.setOnCheckedChangeListener((button, checked) -> {
            playbackPreferences.setAutoBackupEnabled(checked);
            updateSwitchStatus(autoBackupStatus, checked);
        });
        bindInterfacePage(playbackPreferences);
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
        readAsText(urlInput);
        readAsText(urlInput2);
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
        boolean previous = suppressPlaylistAutoSave;
        suppressPlaylistAutoSave = true;
        if (playlistOneSwitch != null) {
            String url1 = prefs.getString(KEY_PLAYLIST_URL, "");
            playlistOneSwitch.setChecked(prefs.contains(KEY_PLAYLIST_ENABLED)
                    ? prefs.getBoolean(KEY_PLAYLIST_ENABLED, true)
                    : !AppStrings.isBlank(url1));
        }
        if (playlistTwoSwitch != null) {
            playlistTwoSwitch.setChecked(prefs.getBoolean(KEY_PLAYLIST_ENABLED_2, false));
        }
        suppressPlaylistAutoSave = previous;
        updatePlaylistStates();
    }

    /**
     * Guardado automático de las listas (rediseño): al encender o apagar una se guarda al
     * instante, sin cerrar Opciones. Si el cambio no se puede guardar (las dos apagadas y
     * sin canales de proveedores, o una encendida con dirección vacía o inválida), el
     * interruptor vuelve a donde estaba y se muestra el error de siempre.
     */
    private void onPlaylistToggled(@Nullable Switch toggled) {
        updatePlaylistStates();
        if (suppressPlaylistAutoSave || toggled == null || urlInput == null || urlInput2 == null) {
            return;
        }
        String value = urlInput.getText().toString().trim();
        String value2 = urlInput2.getText().toString().trim();
        boolean hasPublishedProviderChannels = getIntent().getBooleanExtra(
                EXTRA_HAS_PUBLISHED_PROVIDER_CHANNELS, false);
        PlaylistSaveRules.Error error = playlistSaveError(value, value2,
                hasPublishedProviderChannels);
        if (error != PlaylistSaveRules.Error.NONE) {
            errorText.setText(playlistErrorText(error));
            errorText.setVisibility(View.VISIBLE);
            suppressPlaylistAutoSave = true;
            toggled.setChecked(!toggled.isChecked());
            suppressPlaylistAutoSave = false;
            updatePlaylistStates();
            return;
        }
        errorText.setVisibility(View.GONE);
        boolean enabled1 = PlaylistSaveRules.isEnabled(playlistOneEnabled(), value);
        boolean enabled2 = PlaylistSaveRules.isEnabled(playlistTwoEnabled(value2), value2);
        getSharedPreferences(PREFS, MODE_PRIVATE)
                .edit()
                .putString(KEY_PLAYLIST_URL, value)
                .putString(KEY_PLAYLIST_URL_2, value2)
                .putBoolean(KEY_PLAYLIST_ENABLED, enabled1)
                .putBoolean(KEY_PLAYLIST_ENABLED_2, enabled2)
                .apply();
        hasExistingUrl = true;
    }

    /** Las reglas de «se puede guardar» de las listas, con los campos tal como están ahora. */
    private PlaylistSaveRules.Error playlistSaveError(String value, String value2,
            boolean hasPublishedProviderChannels) {
        return PlaylistSaveRules.validate(
                playlistOneEnabled(), value, isValidPlaylistUrl(value),
                playlistTwoEnabled(value2), value2, isValidPlaylistUrl(value2),
                hasPublishedProviderChannels);
    }

    private int playlistErrorText(PlaylistSaveRules.Error error) {
        return error == PlaylistSaveRules.Error.SOURCE_REQUIRED
                ? R.string.playlist_source_required
                : R.string.url_required;
    }

    /**
     * Atrás aplica los cambios y vuelve al canal. La primera vez, sin lista guardada, se
     * puede salir después de escribir una dirección válida (ya no hay botón «Guardar»).
     */
    private void handleSettingsBack() {
        if (shortcutsEditor != null && shortcutsEditor.cancelLearning()) return;
        if (weatherCityEditor != null && weatherCityEditor.handleBack()) return;
        if (urlInput == null || urlInput2 == null) return;
        if (hasExistingUrl) {
            save();
            return;
        }
        String value = urlInput.getText().toString().trim();
        String value2 = urlInput2.getText().toString().trim();
        boolean hasPublishedProviderChannels = getIntent().getBooleanExtra(
                EXTRA_HAS_PUBLISHED_PROVIDER_CHANNELS, false);
        if (playlistSaveError(value, value2, hasPublishedProviderChannels)
                == PlaylistSaveRules.Error.NONE) {
            hasExistingUrl = true;
            save();
        }
    }

    /**
     * Listas (rediseño): el título y el detalle van en el mismo Switch («Encendida» en cian
     * o «Apagada» al 62 % a la derecha, en la línea base del título); la dirección se ve
     * igual encendida o apagada.
     */
    private void updatePlaylistStates() {
        updatePlaylistState(playlistOneSwitch, playlistOneStatus,
                R.string.settings_primary_list_title, R.string.settings_primary_list_on);
        updatePlaylistState(playlistTwoSwitch, playlistTwoStatus,
                R.string.settings_secondary_list_title, R.string.settings_secondary_list_on);
    }

    private void updatePlaylistState(@Nullable Switch listSwitch, @Nullable TextView status,
                                     int title, int onDetail) {
        if (listSwitch == null) return;
        boolean on = listSwitch.isChecked();
        listSwitch.setText(twoLine(getString(title),
                getString(on ? onDetail : R.string.settings_list_off), 9f / 13f, dp(15)));
        // El texto nuevo pierde la negrita del foco: se vuelve a marcar.
        if (listSwitch.hasFocus()) styleMinimalFocus(listSwitch, true);
        if (status != null) {
            status.setText(on ? R.string.settings_list_switch_on : R.string.settings_list_switch_off);
            status.setTextColor(on ? 0xFF00B8D9 : 0x9EFFFFFF);
        }
    }

    private void applyContentWidth() {
        if (settingsContent == null) return;
        int width = dp(430);
        ViewGroup.LayoutParams params = settingsContent.getLayoutParams();
        if (params.width == width) return;
        params.width = width;
        settingsContent.setLayoutParams(params);
    }

    /** Estado de un interruptor del rediseño, como texto a la derecha del título. */
    void updateSwitchStatus(TextView status, boolean checked) {
        if (status == null) return;
        status.setText(checked ? R.string.settings_switch_on_text : R.string.settings_switch_off_text);
        status.setTextColor(checked ? 0xFF00B8D9 : 0x9EFFFFFF);
    }

    /** Título en blanco y, debajo, la descripción más chica y tenue (filas del estilo moderno). */
    private CharSequence twoLine(String title, String description) {
        return twoLine(title, description, 0.75f, 0);
    }

    CharSequence twoLine(String title, String description, float detailFraction,
            int detailGapPx) {
        android.text.SpannableStringBuilder text = new android.text.SpannableStringBuilder(title)
                .append('\n');
        int start = text.length();
        text.append(description);
        text.setSpan(new android.text.style.RelativeSizeSpan(detailFraction), start, text.length(),
                android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        // Color con estado de foco (0.5.94): antes era osd_muted fijo y sobre la fila blanca del
        // foco la descripción quedaba gris claro sobre blanco.
        text.setSpan(new android.text.style.TextAppearanceSpan(null, 0, 0,
                        getColorStateList(R.color.settings_row_detail), null),
                start, text.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        if (detailGapPx > 0) {
            text.setSpan(new DetailGap(start, detailGapPx), 0, text.length(),
                    android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return text;
    }

    /** Distancia fija entre la línea base del título y la de la primera línea del detalle. */
    private static final class DetailGap implements android.text.style.LineHeightSpan {
        private final int detailStart;
        private final int gapPx;
        private int titleDescent;

        DetailGap(int detailStart, int gapPx) {
            this.detailStart = detailStart;
            this.gapPx = gapPx;
        }

        @Override public void chooseHeight(CharSequence text, int start, int end, int spanStartV,
                int lineTop, android.graphics.Paint.FontMetricsInt metrics) {
            if (start < detailStart) {
                titleDescent = metrics.descent;
            } else if (start == detailStart) {
                metrics.ascent = titleDescent - gapPx;
                metrics.top = metrics.ascent;
            }
        }
    }

    private void persistToggle(String key, boolean value) {
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(key, value).apply();
    }

    /** Interfaz: «Al apretar ▲» (siguiente = invertido, anterior = como siempre) y los atajos. */
    private void bindInterfacePage(PlaybackPreferences playbackPreferences) {
        TextView title = findViewById(R.id.channel_up_title);
        android.text.SpannableString text = new android.text.SpannableString(title.getText());
        int arrow = text.toString().indexOf('▲');
        if (arrow >= 0) {
            text.setSpan(new ArrowSpan(true, title.getTextSize() * 10f / 12f), arrow, arrow + 1,
                    android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            title.setText(text);
        }
        TextView next = findViewById(R.id.channel_up_next);
        TextView previous = findViewById(R.id.channel_up_previous);
        fixOptionWidth(next, 20f);
        fixOptionWidth(previous, 20f);
        View reset = findViewById(R.id.shortcuts_reset);
        next.setOnClickListener(view -> setChannelKeysInverted(true));
        previous.setOnClickListener(view -> setChannelKeysInverted(false));
        shortcutsEditor = new RemoteShortcutsEditor(findViewById(R.id.remote_control),
                playbackPreferences, () -> tabs[selectedTabIndex].requestFocus());
        reset.setOnClickListener(view -> shortcutsEditor.restoreDefaults());
        weatherCityEditor = new WeatherCityEditor(findViewById(R.id.weather_city),
                findViewById(R.id.weather_city_presets), findViewById(R.id.weather_city_status),
                findViewById(R.id.weather_city_results), updateExecutor);
    }

    /** ▶ desde la columna izquierda de Interfaz pasa al control dibujado. */
    private boolean enterRemoteControl(android.view.KeyEvent event) {
        if (event.getAction() != android.view.KeyEvent.ACTION_DOWN
                || event.getKeyCode() != android.view.KeyEvent.KEYCODE_DPAD_RIGHT) return false;
        View focused = getCurrentFocus();
        boolean fromPresetRow = focused != null && focused.getParent() instanceof View
                && ((View) focused.getParent()).getId() == R.id.weather_city_presets;
        if (focused == null || (!fromPresetRow && focused.getId() != R.id.channel_up_previous
                && !(focused.getId() == R.id.weather_city
                && ((EditText) focused).getSelectionEnd() == ((EditText) focused).length())
                && focused.getId() != R.id.shortcuts_reset)) return false;
        shortcutsEditor.enter(focused);
        return true;
    }

    private void setChannelKeysInverted(boolean inverted) {
        channelKeysInverted = inverted;
        persistToggle(KEY_INVERT_CHANNEL_KEYS, inverted);
        updateChannelKeysSelection();
    }

    private void updateChannelKeysSelection() {
        findViewById(R.id.channel_up_next).setSelected(channelKeysInverted);
        findViewById(R.id.channel_up_previous).setSelected(!channelKeysInverted);
    }

    /**
     * Decodificadores (rediseño): quinta fila de la grilla. «Hardware · MediaTek» como valor y,
     * debajo, el nombre técnico como detalle; sin dato la celda queda invisible y la fila se
     * oculta si ninguno de los dos trae dato.
     */
    private void setDecoderCells(String videoLabel, String audioLabel) {
        View row = findViewById(R.id.signal_decoder_row);
        if (row == null) return;
        boolean video = setDecoderCell(R.id.signal_video_decoder_cell,
                R.id.signal_video_decoder, R.id.signal_video_decoder_detail, videoLabel);
        boolean audio = setDecoderCell(R.id.signal_audio_decoder_cell,
                R.id.signal_audio_decoder, R.id.signal_audio_decoder_detail, audioLabel);
        row.setVisibility(video || audio ? View.VISIBLE : View.GONE);
    }

    private boolean setDecoderCell(int cellId, int valueId, int detailId, String label) {
        View cell = findViewById(cellId);
        TextView value = findViewById(valueId);
        TextView detail = findViewById(detailId);
        if (cell == null || value == null || detail == null) return false;
        String text = safeString(label);
        if (text.isEmpty()) {
            cell.setVisibility(View.INVISIBLE);
            return false;
        }
        cell.setVisibility(View.VISIBLE);
        int split = text.indexOf('\n');
        if (split < 0) {
            value.setText(text);
            detail.setText("");
            return true;
        }
        value.setText(text.substring(0, split));
        detail.setText(text.substring(split + 1));
        return true;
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
        // Decodificadores (rediseño): «Hardware · MediaTek» y el nombre técnico debajo, en la
        // quinta fila de la grilla. Sin dato en ambos, la fila no se muestra.
        setDecoderCells(intent.getStringExtra(EXTRA_SIGNAL_VIDEO_DECODER),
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
        ((TextView) findViewById(R.id.status_catalog)).setText(channelCount > 0
                ? getString(R.string.settings_status_channels, channelCount,
                        catalogAt > 0 ? statusTime(catalogAt) : "—")
                : unknown);
        ((TextView) findViewById(R.id.status_epg)).setText(epgAt > 0
                ? getString(R.string.settings_status_updated, statusTime(epgAt))
                : unknown);
        ((TextView) findViewById(R.id.status_highfly)).setText(highflyCount > 0 && highflyAt > 0
                ? getString(R.string.settings_status_links, highflyCount, statusTime(highflyAt))
                : unknown);
        ((TextView) findViewById(R.id.info_app)).setText(getString(R.string.settings_info_app_value,
                BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE));
        ((TextView) findViewById(R.id.info_device)).setText(getString(
                R.string.settings_info_device_value, Build.MANUFACTURER, Build.MODEL,
                Build.VERSION.RELEASE));
    }

    /** «hoy 21:38» o «28 sep 21:38». */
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
        // Rediseño: pantalla completa con la columna a la izquierda (el layout fija 430 dp
        // para el contenido), a 32 dp del borde izquierdo y 36 dp del derecho.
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
            // Rediseño: «TVN · 001 · EN REPRODUCCIÓN» en blanco al 62 %, sin punto de color.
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

        // Rótulo combinado de la calidad (rediseño): «CALIDAD DE VIDEO · SE RECUERDA PARA ESTE
        // CANAL», con el texto que ya traían el título y el detalle.
        TextView qualityLabel = findViewById(R.id.settings_quality_label);
        if (qualityLabel != null) {
            String remembered = getString(R.string.settings_quality_remembered);
            if (remembered.endsWith(".")) remembered = remembered.substring(0, remembered.length() - 1);
            qualityLabel.setText(getString(R.string.settings_quality_title) + " · " + remembered);
        }
        subtitlesAvailable = intent.getBooleanExtra(EXTRA_SUBTITLES_AVAILABLE, false);
        subtitlesStatus.setText(getString(R.string.subtitles_waiting_for_text));
        View subtitlesRow = findViewById(R.id.settings_subtitles_switch_row);
        View subtitlesUnavailable = findViewById(R.id.settings_subtitles_unavailable);
        if (subtitlesRow != null) {
            subtitlesRow.setVisibility(subtitlesAvailable ? View.VISIBLE : View.GONE);
        }
        if (subtitlesUnavailable != null) {
            subtitlesUnavailable.setVisibility(subtitlesAvailable ? View.GONE : View.VISIBLE);
        }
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
     * Baja el título del programa de 1 sp en 1 sp (28 → 17) hasta que quepa en la columna. Si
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
        android.graphics.Paint.FontMetricsInt full = view.getPaint().getFontMetricsInt();
        while (size > 17f && view.getPaint().measureText(programme) > available) {
            size -= 1f;
            view.setTextSize(TypedValue.COMPLEX_UNIT_SP, size);
        }
        // Con letra más chica la línea base y todo lo de abajo quedan donde los deja la de 28 sp.
        android.graphics.Paint.FontMetricsInt fitted = view.getPaint().getFontMetricsInt();
        view.setPaddingRelative(view.getPaddingStart(), fitted.ascent - full.ascent,
                view.getPaddingEnd(), full.descent - fitted.descent);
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
        audioOptionButtons.clear();
        if (!valid) return;
        audioLabels = labels;
        audioKeys = keys;
        selectedAudioIndex = intent.getIntExtra(EXTRA_AUDIO_SELECTED_INDEX, -1);
        if (selectedAudioIndex >= labels.size()) selectedAudioIndex = -1;
        initialAudioIndex = selectedAudioIndex;
        for (int index = 0; index < labels.size(); index++) {
            final int optionIndex = index;
            String[] parts = splitOptionLabel(labels.get(index));
            OptionChip chip = createQualityChip(parts[0], parts[1]);
            chip.setOnClickListener(view -> {
                selectedAudioIndex = optionIndex;
                for (int other = 0; other < audioOptionButtons.size(); other++) {
                    audioOptionButtons.get(other).setSelected(other == selectedAudioIndex);
                }
            });
            chip.setSelected(index == selectedAudioIndex);
            addWrappedOption(container, chip);
            audioOptionButtons.add(chip);
        }
    }

    /**
     * Fila «Sincronía del audio» (0.6.31, mockup aprobado): como «Tamaño del logo», OK vuelve
     * al video y el ajuste queda solo sobre él.
     */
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

    /**
     * Opción elegible (rediseño): ancho fijo medido en negrita, para que el foco no mueva a la
     * vecina, que queda a {@code gapDp} del texto en Regular, como en el mockup.
     */
    private void fixOptionWidth(TextView button, float gapDp) {
        float regular = AppFonts.width(button, AppFonts.regular(this));
        int width = (int) Math.ceil(AppFonts.width(button, AppFonts.bold(this)));
        ViewGroup.MarginLayoutParams params =
                (ViewGroup.MarginLayoutParams) button.getLayoutParams();
        params.width = width;
        params.setMarginEnd(Math.round(regular
                + gapDp * getResources().getDisplayMetrics().density) - width);
        button.setLayoutParams(params);
    }

    /** Sistema › Audio MP2 por software (0.6.29, mockup aprobado). */
    private void bindSoftwareMp2() {
        Button on = findViewById(R.id.software_mp2_on);
        Button off = findViewById(R.id.software_mp2_off);
        TextView status = findViewById(R.id.software_mp2_status);
        if (on == null || off == null) return;
        fixOptionWidth(on, 15f);
        fixOptionWidth(off, 15f);
        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        Runnable render = () -> {
            boolean enabled = prefs.getBoolean(KEY_SOFTWARE_MP2, true);
            on.setSelected(enabled);
            off.setSelected(!enabled);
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

    /** Sistema › Modo túnel de video (0.6.42): misma fila que el audio MP2. */
    private void bindVideoTunneling() {
        Button on = findViewById(R.id.video_tunneling_on);
        Button off = findViewById(R.id.video_tunneling_off);
        TextView status = findViewById(R.id.video_tunneling_status);
        if (on == null || off == null) return;
        fixOptionWidth(on, 15f);
        fixOptionWidth(off, 15f);
        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        Runnable render = () -> {
            boolean enabled = prefs.getBoolean(KEY_VIDEO_TUNNELING, false);
            on.setSelected(enabled);
            off.setSelected(!enabled);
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

    /** Labs › Calidad de imagen experimental (SDR; el normalizador no se toca). */
    private void bindImageQuality() {
        Switch master = findViewById(R.id.image_quality_enabled);
        TextView status = findViewById(R.id.image_quality_status);
        View options = findViewById(R.id.image_quality_options);
        if (master == null || options == null) return;
        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        Button[] scale = {
                findViewById(R.id.image_scale_normal),
                findViewById(R.id.image_scale_fsr)
        };
        Button[] detail = {
                findViewById(R.id.image_detail_off),
                findViewById(R.id.image_detail_soft),
                findViewById(R.id.image_detail_normal),
                findViewById(R.id.image_detail_strong)
        };
        Button[] light = {
                findViewById(R.id.image_light_off),
                findViewById(R.id.image_light_soft),
                findViewById(R.id.image_light_night)
        };
        Button[] deband = {
                findViewById(R.id.image_deband_off),
                findViewById(R.id.image_deband_auto),
                findViewById(R.id.image_deband_strong)
        };
        ArrayList<Button> all = new ArrayList<>();
        for (Button[] group : new Button[][]{scale, detail, light, deband}) {
            for (Button button : group) {
                if (button == null) return;
                fixOptionWidth(button, 15f);
                all.add(button);
            }
        }
        Runnable render = () -> {
            boolean enabled = prefs.getBoolean(ImageQuality.KEY_ENABLED, false);
            if (master.isChecked() != enabled) master.setChecked(enabled);
            if (status != null) {
                status.setText(enabled ? R.string.image_quality_on : R.string.image_quality_off);
            }
            options.setAlpha(enabled ? 1f : 0.5f);
            for (Button button : all) button.setEnabled(enabled);
            selectOption(scale, prefs.getInt(ImageQuality.KEY_SCALE, ImageQuality.SCALE_NORMAL));
            selectOption(detail, prefs.getInt(ImageQuality.KEY_DETAIL, ImageQuality.DETAIL_OFF));
            selectOption(light, prefs.getInt(ImageQuality.KEY_LIGHT, ImageQuality.LIGHT_OFF));
            selectOption(deband, prefs.getInt(ImageQuality.KEY_DEBAND, ImageQuality.DEBAND_OFF));
        };
        master.setOnCheckedChangeListener((button, checked) -> {
            if (prefs.getBoolean(ImageQuality.KEY_ENABLED, false) == checked) return;
            prefs.edit().putBoolean(ImageQuality.KEY_ENABLED, checked).apply();
            render.run();
        });
        bindImageOption(scale, ImageQuality.KEY_SCALE, render);
        bindImageOption(detail, ImageQuality.KEY_DETAIL, render);
        bindImageOption(light, ImageQuality.KEY_LIGHT, render);
        bindImageOption(deband, ImageQuality.KEY_DEBAND, render);
        imageQualityRender = render;
        render.run();
    }

    /** Relee las preferencias de imagen (Restablecer Labs no recrea la actividad). */
    void refreshImageQuality() {
        if (imageQualityRender != null) imageQualityRender.run();
    }

    private void bindImageOption(Button[] buttons, String key, Runnable render) {
        for (int index = 0; index < buttons.length; index++) {
            final int value = index;
            buttons[index].setOnClickListener(view -> {
                getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                        .putInt(key, value).apply();
                render.run();
            });
        }
    }

    private static void selectOption(Button[] buttons, int selected) {
        for (int index = 0; index < buttons.length; index++) {
            buttons[index].setSelected(index == selected);
        }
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
        qualityOptionButtons.clear();
        qualityFocusButtons.clear();
        automaticQualityButton = null;

        if (qualityLabels.isEmpty()) {
            qualityStatus.setVisibility(View.VISIBLE);
            return;
        }
        qualityStatus.setVisibility(View.GONE);

        if (qualityLabels.size() > 1) {
            automaticQualityButton = createQualityOptionButton(
                    getString(R.string.stream_quality_automatic),
                    getString(R.string.source_selector_screens_auto_detail)
            );
            automaticQualityButton.setOnClickListener(view -> {
                automaticQuality = true;
                selectedQualityIndex = -1;
                updateQualityOptionLabels();
            });
            addQualityOption(automaticQualityButton);
            qualityFocusButtons.add(automaticQualityButton);
        }

        for (int index = 0; index < qualityLabels.size(); index++) {
            final int optionIndex = index;
            String[] parts = splitOptionLabel(qualityLabels.get(index));
            OptionChip button = createQualityOptionButton(parts[0], parts[1]);
            button.setOnClickListener(view -> {
                automaticQuality = false;
                selectedQualityIndex = optionIndex;
                updateQualityOptionLabels();
            });
            addQualityOption(button);
            qualityOptionButtons.add(button);
            qualityFocusButtons.add(button);
        }
        updateQualityOptionLabels();
    }

    private OptionChip createQualityOptionButton(String value, String sub) {
        return createQualityChip(value, sub);
    }

    /**
     * Calidades y pistas (rediseño): opciones en fila con el valor a 12 sp y el subvalor a
     * 7 sp debajo (12 dp entre líneas base). Pasan a la línea siguiente cuando no caben en
     * la columna de 410 dp; nunca se parten.
     */
    private static final int QUALITY_COLUMN_DP = 410;

    private void addQualityOption(OptionChip option) {
        addWrappedOption(qualityOptionsContainer, option);
    }

    /** «480p · 1.2 Mbps» → valor «480p», subvalor «1.2 Mbps»; sin « · », solo valor. */
    private static String[] splitOptionLabel(String label) {
        int split = label.indexOf(" · ");
        if (split < 0) return new String[] {label, ""};
        return new String[] {label.substring(0, split), label.substring(split + 3)};
    }

    /** Agrega una opción y pasa a otra línea cuando no cabe en la columna. */
    private void addWrappedOption(LinearLayout container, View option) {
        int lines = container.getChildCount();
        LinearLayout line = lines == 0 ? null
                : (LinearLayout) container.getChildAt(lines - 1);
        int width = ((LinearLayout.LayoutParams) option.getLayoutParams()).width + dp(19);
        int lineWidth = line != null && line.getTag() instanceof Integer ? (Integer) line.getTag() : 0;
        if (line == null || (line.getChildCount() > 0
                && lineWidth + width > dp(QUALITY_COLUMN_DP))) {
            lineWidth = 0;
            line = new LinearLayout(this);
            line.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            if (lines > 0) params.topMargin = dp(8);
            container.addView(line, params);
        }
        if (line.getChildCount() == 0) {
            ((LinearLayout.LayoutParams) option.getLayoutParams()).setMarginStart(0);
        }
        line.addView(option);
        line.setTag(lineWidth + width);
    }

    /**
     * Opción de calidad o de pista (rediseño): valor y subvalor en dos líneas, con el ancho
     * fijo medido en negrita para que el foco (negrita) no mueva a las vecinas. En uso va en
     * cian por el color con estado de cada texto (ver segment_option_text y
     * settings_option_sub_text); el foco solo pone el valor en negrita.
     */
    private final class OptionChip extends LinearLayout {
        OptionChip(String value, String sub) {
            super(SettingsActivity.this);
            setOrientation(LinearLayout.VERTICAL);
            setTag("optionChip");
            setId(View.generateViewId());
            setFocusable(true);
            setClickable(true);
            setBackgroundResource(R.drawable.segment_option);
            TextView valueView = new TextView(SettingsActivity.this);
            AppFonts.exact(valueView);
            valueView.setDuplicateParentStateEnabled(true);
            valueView.setIncludeFontPadding(false);
            valueView.setSingleLine(true);
            valueView.setText(value);
            valueView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            valueView.setTextColor(getColorStateList(R.color.segment_option_text));
            addView(valueView);
            TextView subView = new TextView(SettingsActivity.this);
            AppFonts.exact(subView);
            subView.setDuplicateParentStateEnabled(true);
            subView.setIncludeFontPadding(false);
            subView.setSingleLine(true);
            subView.setText(sub);
            subView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 7f);
            subView.setTextColor(getColorStateList(R.color.settings_option_sub_text));
            subView.setVisibility(sub.isEmpty() ? View.GONE : View.VISIBLE);
            LinearLayout.LayoutParams subParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            subParams.topMargin = Math.round(
                    2.5f * getResources().getDisplayMetrics().density);
            addView(subView, subParams);
            int width = Math.max(measureBold(value), measureRegular(sub, 7f));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    Math.max(width, 1), LinearLayout.LayoutParams.WRAP_CONTENT);
            params.setMarginEnd(dp(19));
            setLayoutParams(params);
        }

        private int measureBold(String text) {
            android.graphics.Paint paint = new android.graphics.Paint();
            paint.setTypeface(android.graphics.Typeface.create(
                    AppFonts.regular(SettingsActivity.this), 700, false));
            paint.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 12f,
                    getResources().getDisplayMetrics()));
            return (int) Math.ceil(paint.measureText(text));
        }

        private int measureRegular(String text, float sp) {
            android.graphics.Paint paint = new android.graphics.Paint();
            paint.setTypeface(AppFonts.regular(SettingsActivity.this));
            paint.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp,
                    getResources().getDisplayMetrics()));
            return (int) Math.ceil(paint.measureText(text));
        }
    }

    private OptionChip createQualityChip(String value, String sub) {
        return new OptionChip(value, sub);
    }

    private void updateQualityOptionLabels() {
        // En uso va en cian (color con estado); sin punto verde (rediseño).
        if (automaticQualityButton != null) automaticQualityButton.setSelected(automaticQuality);
        for (int index = 0; index < qualityOptionButtons.size(); index++) {
            qualityOptionButtons.get(index).setSelected(!automaticQuality
                    && index == selectedQualityIndex);
        }
    }

    private void updateSubtitleSwitchLabel() {
        subtitlesSwitch.setText(getString(R.string.settings_subtitles_title));
        if (subtitlesSwitchStatus != null) {
            boolean checked = subtitlesSwitch.isChecked();
            subtitlesSwitchStatus.setText(checked
                    ? R.string.settings_subtitles_on : R.string.settings_subtitles_off);
            subtitlesSwitchStatus.setTextColor(checked ? 0xFF00B8D9 : 0x9EFFFFFF);
        }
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

    int dp(int value) {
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
                // Segunda columna de Proveedores (0.6.39): Highfly Premium y Avanzado.
                View providersSide = findViewById(R.id.providers_side_column);
                if (providersSide != null) {
                    providersSide.setVisibility(tabPages[index].getId() == R.id.tab_page_providers
                            ? View.VISIBLE : View.GONE);
                }
                // Columna de Sistema (rediseño): estado del servicio, solo informativa.
                View systemSide = findViewById(R.id.system_side_column);
                if (systemSide != null) {
                    systemSide.setVisibility(tabPages[index].getId() == R.id.tab_page_updates
                            ? View.VISIBLE : View.GONE);
                }
            }
            if (selected && shortcutsEditor != null) {
                boolean interfacePage = tabPages[index].getId() == R.id.tab_page_interface;
                if (interfacePage) shortcutsEditor.refreshModel();
                findViewById(R.id.remote_control).setVisibility(
                        interfacePage ? View.VISIBLE : View.GONE);
                ((SettingsScrimView) findViewById(R.id.settings_scrim))
                        .setInterfacePage(interfacePage);
            }
            View first = firstFocusForTab(index);
            if (first != null) tabs[index].setNextFocusDownId(first.getId());
        }
        applyContentWidth();
        placeTabs();
        refreshTabStyles();
        if (requestFocus) tabs[safeIndex].requestFocus();
        if (labsPanel != null) {
            if (safeIndex == labsTab) labsPanel.onTabShown(requestFocus);
            else labsPanel.onTabHidden();
        }
    }

    /** Roboto SemiBold (600) del rediseño, desde la fuente incluida. */
    private android.graphics.Typeface semiBoldTypeface() {
        return android.graphics.Typeface.create(AppFonts.regular(this), 600, false);
    }

    /**
     * Pestañas a la distancia del mockup: el ancho real de cada texto (SemiBold la actual,
     * Regular las demás) más 19 dp. Cada vista reserva el ancho SemiBold y la separación
     * descuenta ese sobrante, para que no se acumule hacia la derecha.
     */
    private void placeTabs() {
        if (tabs == null) return;
        // El mockup redondea hacia arriba el avance de cada letra: 0,0225 dp por pestaña dejan
        // las siete en su mismo píxel, sea cual sea la elegida.
        float gap = 19.0225f * getResources().getDisplayMetrics().density;
        float expected = 0f;
        int actual = 0;
        for (int index = 0; index < tabs.length; index++) {
            TextView tab = tabs[index];
            float semiBold = AppFonts.width(tab, semiBoldTypeface());
            float regular = AppFonts.width(tab, AppFonts.regular(this));
            int width = Math.max(1, (int) Math.ceil(Math.max(semiBold, regular)));
            expected += (index == selectedTabIndex ? semiBold : regular) + gap;
            int marginEnd = Math.round(expected) - actual - width;
            actual += width + marginEnd;
            LinearLayout.LayoutParams params =
                    (LinearLayout.LayoutParams) tab.getLayoutParams();
            if (params == null || params.width == width && params.getMarginEnd() == marginEnd) {
                continue;
            }
            params.width = width;
            params.setMarginEnd(marginEnd);
            tab.setLayoutParams(params);
        }
    }

    /** Actual y enfocada en SemiBold; las demás Regular. El color sale del selector de estado. */
    private void refreshTabStyles() {
        if (tabs == null) return;
        View focused = getCurrentFocus();
        for (int index = 0; index < tabs.length; index++) {
            boolean strong = index == selectedTabIndex || tabs[index] == focused;
            tabs[index].setTypeface(strong ? semiBoldTypeface() : AppFonts.regular(this));
        }
    }

    /** Un rótulo de sección y los bloques que le siguen hasta el rótulo siguiente. */
    private static final class SectionLabel {
        final TextView label;
        final List<View> zones = new ArrayList<>();
        boolean highlighted;

        SectionLabel(TextView label) { this.label = label; }
    }

    private final List<SectionLabel> sectionLabels = new ArrayList<>();

    /**
     * Rótulos de sección en las páginas (texto a 7,5 sp con interletrado 0,2): el del bloque
     * con foco va en amarillo SemiBold; el resto, blanco al 42 % en Medium. El encabezado de
     * En reproducción y el de la señal no son rótulos de bloque y quedan fuera.
     */
    private void collectSectionLabels() {
        sectionLabels.clear();
        if (tabPages != null) {
            for (View page : tabPages) {
                if (page instanceof ViewGroup) collectSectionLabels((ViewGroup) page);
            }
        }
        View providersSide = findViewById(R.id.providers_side_column);
        if (providersSide instanceof ViewGroup) {
            collectSectionLabels((ViewGroup) providersSide);
        }
        View labsSide = findViewById(R.id.labs_side_column);
        if (labsSide instanceof ViewGroup) collectSectionLabels((ViewGroup) labsSide);
        // Las acciones de ESTADO están en la columna derecha: cuentan como parte del bloque
        // cuyo rótulo vive a la izquierda.
        View labsActions = findViewById(R.id.labs_actions);
        if (labsActions != null) {
            for (SectionLabel section : sectionLabels) {
                if (section.label.getId() == R.id.labs_state_label) {
                    section.zones.add(labsActions);
                }
            }
        }
    }

    private void collectSectionLabels(ViewGroup parent) {
        SectionLabel current = null;
        for (int index = 0; index < parent.getChildCount(); index++) {
            View child = parent.getChildAt(index);
            if (isSectionLabel(child)) {
                current = new SectionLabel((TextView) child);
                sectionLabels.add(current);
                continue;
            }
            if (child.getId() == R.id.shortcuts_reset) {
                // Va al final de la columna, bajo el clima, pero es de los atajos.
                for (SectionLabel section : sectionLabels) {
                    if (section.label.getId() == R.id.shortcuts_section) section.zones.add(child);
                }
                continue;
            }
            if (current != null) current.zones.add(child);
            if (child instanceof ViewGroup) collectSectionLabels((ViewGroup) child);
        }
    }

    private boolean isSectionLabel(View view) {
        if (!(view instanceof TextView) || view.getId() == R.id.settings_current_eyebrow
                || view.getId() == R.id.settings_current_channel_name) {
            return false;
        }
        TextView text = (TextView) view;
        return text.getLetterSpacing() > 0.15f && text.getText().length() > 0;
    }

    private void refreshSectionLabels(View focused) {
        for (SectionLabel section : sectionLabels) {
            boolean highlighted = false;
            if (focused != null) {
                for (View zone : section.zones) {
                    if (focused == zone || isDescendantOf(focused, zone)) {
                        highlighted = true;
                        break;
                    }
                }
            }
            if (highlighted == section.highlighted) continue;
            section.highlighted = highlighted;
            section.label.setTextColor(highlighted ? 0xFFFFD54A : 0x6BFFFFFF);
            section.label.setTypeface(highlighted
                    ? semiBoldTypeface() : AppFonts.medium(this));
        }
    }

    /**
     * Un botón por recordatorio (rediseño): el programa como título y «cuándo · canal» como
     * detalle, sin anillo ni relleno; OK lo elimina y el foco pasa al siguiente. Ritmo de
     * opciones_tabs.py: rótulo → primer título 22 dp (8 dp de margen) y fin de bloque →
     * título siguiente 28 dp (14 dp). Sin recordatorios, la ayuda va 15 dp bajo el título
     * vacío (3,5 dp); con recordatorios queda como nota tras la lista, a 15 dp del último
     * detalle (4,5 dp).
     */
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
        View hint = findViewById(R.id.reminders_hint);
        if (hint != null && hint.getLayoutParams() instanceof android.view.ViewGroup.MarginLayoutParams) {
            float density = getResources().getDisplayMetrics().density;
            ((android.view.ViewGroup.MarginLayoutParams) hint.getLayoutParams()).topMargin =
                    Math.round((reminders.isEmpty() ? 3.5f : 4.5f) * density);
        }
        for (int index = 0; index < reminders.size(); index++) {
            ProgramReminder reminder = reminders.get(index);
            Button item = new Button(this);
            AppFonts.exact(item);
            item.setTag("rowTitle");
            item.setBackgroundResource(android.R.color.transparent);
            item.setStateListAnimator(null);
            item.setTextColor(getColorStateList(R.color.settings_row_title));
            item.setPadding(0, 0, 0, 0);
            item.setAllCaps(false);
            item.setGravity(android.view.Gravity.TOP | android.view.Gravity.START);
            item.setMaxLines(3);
            item.setEllipsize(android.text.TextUtils.TruncateAt.END);
            item.setIncludeFontPadding(false);
            item.setMinHeight(0);
            item.setMinimumHeight(0);
            item.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
            item.setText(twoLine(reminder.title,
                    ReminderAlerts.when(reminder.startMillis) + " · " + reminder.channelName,
                    9f / 13f, dp(15)));
            item.setOnClickListener(view -> {
                ReminderAlerts.remove(this, reminder.id());
                refreshReminderList();
            });
            android.widget.LinearLayout.LayoutParams params = new android.widget.LinearLayout.LayoutParams(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                    android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
            params.topMargin = dp(index == 0 ? 8 : 14);
            params.bottomMargin = 0;
            list.addView(item, params);
        }
        if (focusedIndex >= 0) {
            View next = list.getChildCount() == 0
                    ? findViewById(R.id.reminder_permission_button)
                    : list.getChildAt(Math.min(focusedIndex, list.getChildCount() - 1));
            if (next != null) next.requestFocus();
        }
    }

    /**
     * Una dirección se ve como texto liso: el cursor aparece recién al apretar OK para editar, y
     * ▲ sube de una vez en lugar de llevar primero el cursor al inicio.
     */
    private static void readAsText(EditText field) {
        field.setCursorVisible(false);
        TvKeyboard.openOnClick(field);
        field.setOnKeyListener((v, keyCode, event) -> {
            if (keyCode != android.view.KeyEvent.KEYCODE_DPAD_UP
                    || event.getAction() != android.view.KeyEvent.ACTION_DOWN) return false;
            View above = v.focusSearch(View.FOCUS_UP);
            if (above == null || !above.requestFocus(View.FOCUS_UP)) return false;
            field.setCursorVisible(false);
            return true;
        });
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
        if (tabIndex == labsTab) {
            return labsPanel != null ? labsPanel.firstFocus() : null;
        }
        if (tabIndex == providersTab) {
            return !resolverGroupSwitches.isEmpty()
                    ? resolverGroupSwitches.values().iterator().next()
                    : findViewById(R.id.premium_account_row);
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
                return findViewById(R.id.channel_up_next);
            case TAB_REMINDERS: {
                LinearLayout list = findViewById(R.id.reminders_list);
                return list != null && list.getChildCount() > 0
                        ? list.getChildAt(0)
                        : findViewById(R.id.reminder_permission_button);
            }
            case TAB_SOURCE:
                // Rediseño: ▼ desde la pestaña llega al interruptor de la lista principal;
                // ▼/▲ siguen interruptor → dirección → lista siguiente.
                return playlistOneSwitch != null ? playlistOneSwitch : urlInput;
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

        renderSourceReset();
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

        // Una fila por proveedor (rediseño): nombre a 13 sp y, debajo, «N canales» a 9 sp
        // (título → detalle 15 dp), con el estado a la derecha en la línea base del título.
        // Entre bloques, fin de bloque → título siguiente 28 dp (14 dp de margen).
        int index = 0;
        for (ResolverDefinition definition : resolverCatalog.getProviders()) {
            View row = createResolverGroupRow(definition);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            params.topMargin = index == 0 ? 0 : dp(14);
            resolverGroupsContainer.addView(row, params);
            index++;
        }
    }

    /**
     * Fila de un proveedor, con el patrón de Video y audio: el Switch dibuja el título y el
     * detalle en dos líneas (sin bolita ni riel) y el estado va como texto a la derecha
     * («Activado» en cian o «Desactivado» al 62 %), en la misma línea base del título.
     * Registra el interruptor en {@link #resolverGroupSwitches}.
     */
    private View createResolverGroupRow(ResolverDefinition definition) {
        Switch groupSwitch = new Switch(this);
        AppFonts.exact(groupSwitch);
        groupSwitch.setId(View.generateViewId());
        groupSwitch.setBackgroundResource(android.R.color.transparent);
        groupSwitch.setFocusable(true);
        groupSwitch.setGravity(Gravity.TOP | Gravity.START);
        groupSwitch.setPadding(0, 0, 0, 0);
        groupSwitch.setShowText(false);
        groupSwitch.setSwitchMinWidth(0);
        groupSwitch.setSwitchPadding(0);
        groupSwitch.setIncludeFontPadding(false);
        groupSwitch.setMinHeight(0);
        groupSwitch.setMinimumHeight(0);
        Integer storedCount = resolverGroupCounts.get(definition.getId());
        int channelCount = storedCount == null ? 0 : storedCount;
        groupSwitch.setText(twoLine(providerDisplayName(definition),
                getResources().getQuantityString(
                        R.plurals.resolver_group_count, channelCount, channelCount),
                9f / 13f, dp(15)));
        groupSwitch.setTextColor(getColorStateList(R.color.settings_row_title));
        groupSwitch.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        groupSwitch.setThumbResource(R.drawable.settings_switch_hidden);
        groupSwitch.setTrackResource(R.drawable.settings_switch_hidden);
        groupSwitch.setThumbTintList(null);
        groupSwitch.setTrackTintList(null);

        TextView status = new TextView(this);
        AppFonts.exact(status);
        status.setIncludeFontPadding(false);
        status.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        status.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.TOP);
        row.addView(groupSwitch, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams statusParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        statusParams.setMarginStart(dp(12));
        row.addView(status, statusParams);

        groupSwitch.setChecked(resolverPreferences.isEnabled(definition));
        updateSwitchStatus(status, groupSwitch.isChecked());
        groupSwitch.setOnCheckedChangeListener((button, checked) ->
                updateSwitchStatus(status, checked));
        resolverGroupSwitches.put(definition.getId(), groupSwitch);
        return row;
    }


    /** Opciones › Canales › Señales de los canales: olvida la fuente fijada en todos los canales. */
    private void renderSourceReset() {
        LinearLayout container = findViewById(R.id.reset_sources_container);
        if (container == null) return;
        container.removeAllViews();
        View row = settingsActionRow(
                getString(R.string.settings_sources_reset_title),
                getString(R.string.settings_sources_reset_detail),
                getString(R.string.settings_sources_reset_action));
        row.setOnClickListener(view -> resetSourceChoices());
        row.setNextFocusUpId(R.id.playlist_url_2);
        sourceResetRow = row;
        container.addView(row);
        if (urlInput2 != null) urlInput2.setNextFocusDownId(row.getId());
    }

    /** Guarda el reinicio de fuentes y vuelve al canal para reabrirlo en su señal principal. */
    private void resetSourceChoices() {
        new PlaybackPreferences(this).clearSourceChoices();
        new TvVooSourceHistory(this).clearAll();
        sourceChoicesResetOnSave = true;
        save();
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
                getString(R.string.adult_channels_section),
                getString(unlocked ? R.string.adult_channels_unlocked_detail
                        : R.string.adult_channels_locked_detail),
                getString(unlocked ? R.string.adult_channels_lock : R.string.adult_channels_unlock)
                        + " ›");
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
        // Cadena de foco del rediseño: dirección → señal principal → contenido adicional.
        row.setNextFocusUpId(sourceResetRow != null ? sourceResetRow.getId() : R.id.playlist_url_2);
        if (sourceResetRow != null) {
            sourceResetRow.setNextFocusDownId(row.getId());
        } else if (urlInput2 != null) {
            urlInput2.setNextFocusDownId(row.getId());
        }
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
            // Cada hijo es la fila del proveedor; el foco va en su interruptor.
            Switch provider = findSwitch(resolverGroupsContainer.getChildAt(index));
            if (provider == null) continue;
            if (provider.getId() == View.NO_ID) provider.setId(View.generateViewId());
            if (firstProvider == null) firstProvider = provider;
            if (target != null) provider.setNextFocusRightId(target.getId());
        }
        if (firstProvider == null) return;
        int[] rightColumn = {R.id.premium_account_row, R.id.premium_region_row,
                R.id.highfly_manifest_url};
        for (int id : rightColumn) {
            View view = findViewById(id);
            if (view != null) view.setNextFocusLeftId(firstProvider.getId());
        }
    }

    private static Switch findSwitch(View view) {
        if (view instanceof Switch) return (Switch) view;
        if (view instanceof android.view.ViewGroup) {
            android.view.ViewGroup group = (android.view.ViewGroup) view;
            for (int index = 0; index < group.getChildCount(); index++) {
                Switch found = findSwitch(group.getChildAt(index));
                if (found != null) return found;
            }
        }
        return null;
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
        int visibility = hidden.isEmpty() ? View.GONE : View.VISIBLE;
        title.setVisibility(visibility);
        container.setVisibility(visibility);
        if (hidden.isEmpty()) {
            hiddenChannelsExpanded = false;
            return;
        }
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

    /**
     * Fila de Opciones: título con la acción en su línea base y, debajo, el detalle a 15 dp,
     * que ocupa la columna menos 20 dp. Entre filas, 28 dp de línea base a línea base.
     */
    View settingsActionRow(String titleText, String detailText, String valueText) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setFocusable(true);
        row.setClickable(true);
        row.setId(View.generateViewId());
        LinearLayout heading = new LinearLayout(this);
        heading.setOrientation(LinearLayout.HORIZONTAL);
        heading.setGravity(Gravity.TOP);
        heading.setDuplicateParentStateEnabled(true);
        TextView title = rowText(titleText, 13f, getColorStateList(R.color.settings_row_title));
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        heading.addView(title, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams valueParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        valueParams.setMarginStart(dp(12));
        heading.addView(rowText(valueText, 11f,
                android.content.res.ColorStateList.valueOf(0x9EFFFFFF)), valueParams);
        row.addView(heading);
        TextView detail = rowText(detailText, 9f, getColorStateList(R.color.settings_row_detail));
        float density = getResources().getDisplayMetrics().density;
        detail.setLineSpacing(2.5f * density, 1f);
        LinearLayout.LayoutParams detailParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        detailParams.topMargin = Math.round(3.5f * density);
        detailParams.setMarginEnd(dp(20));
        row.addView(detail, detailParams);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.bottomMargin = dp(14);
        row.setLayoutParams(params);
        return row;
    }

    TextView rowText(String text, float sizeSp, android.content.res.ColorStateList color) {
        TextView view = new TextView(this);
        AppFonts.exact(view);
        view.setText(text);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp);
        view.setTextColor(color);
        view.setIncludeFontPadding(false);
        view.setDuplicateParentStateEnabled(true);
        return view;
    }

    /** Nombre corto del proveedor: el catálogo trae «Meganoticias dinamico» o «TvVoo externo». */
    static String providerDisplayName(ResolverDefinition definition) {
        String name = definition.getDisplayName() == null ? "" : definition.getDisplayName().trim();
        return name.replaceAll("(?i)\\s+(din[aá]mico|externo)$", "").trim();
    }

    /** Foco del rediseño: el título de la fila en amarillo y más peso, sin línea ni borde. */
    private static final class FocusBold extends android.text.style.StyleSpan {
        FocusBold() { super(android.graphics.Typeface.BOLD); }
    }

    private static final class FocusYellow extends android.text.style.ForegroundColorSpan {
        FocusYellow() { super(0xFFFFD54A); }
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
                    // Rediseño: sin agrandar lo marcado ni mover a las vecinas; el rótulo del
                    // bloque con foco y el peso de las pestañas siguen al foco.
                    refreshSectionLabels(newFocus);
                    refreshTabStyles();
                });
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
                && spanned.getSpans(0, spanned.length(), FocusYellow.class).length == 0) return;
        android.text.SpannableString text = new android.text.SpannableString(current);
        for (Object span : text.getSpans(0, text.length(), FocusBold.class)) text.removeSpan(span);
        for (Object span : text.getSpans(0, text.length(), FocusYellow.class)) text.removeSpan(span);
        target.setText(text);
    }

    /**
     * Foco del rediseño: el título de una fila (y el de un interruptor) va en amarillo y en
     * negrita, sin subrayado ni borde; las opciones de texto solo en negrita, con el color de
     * su estado (en uso, cian). Los spans propios se quitan al perder el foco, sin tocar el
     * resto del texto.
     */
    private void styleMinimalFocus(View view, boolean focused) {
        if (view == null || view instanceof EditText) return;
        if (tabs != null) {
            for (TextView tab : tabs) if (tab == view) return;
        }
        TextView target;
        boolean yellow;
        if (view instanceof Switch) {
            target = (TextView) view;
            yellow = true;
        } else if (view instanceof TextView) {
            target = (TextView) view;
            yellow = "rowTitle".equals(view.getTag());
        } else if (view instanceof android.view.ViewGroup) {
            target = firstTextView((android.view.ViewGroup) view);
            // Las opciones de calidad y pista son grupos con dos textos: foco solo en negrita
            // sobre el valor, con su color de estado (blanco o cian si está en uso).
            yellow = !"optionChip".equals(view.getTag());
        } else {
            return;
        }
        if (target == null) return;
        CharSequence current = target.getText();
        if (current == null || current.length() == 0) return;
        android.text.SpannableString text = new android.text.SpannableString(current);
        for (Object span : text.getSpans(0, text.length(), FocusBold.class)) text.removeSpan(span);
        for (Object span : text.getSpans(0, text.length(), FocusYellow.class)) text.removeSpan(span);
        if (focused) {
            int end = android.text.TextUtils.indexOf(text, '\n');
            if (end < 0) end = text.length();
            text.setSpan(new FocusBold(), 0, end, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            if (yellow) {
                text.setSpan(new FocusYellow(), 0, end, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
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
        if (isDescendantOf(target, tabPages[selectedTabIndex])) return true;
        // Segunda columna de Proveedores (0.6.39): está fuera de la página pero es de esa pestaña.
        View providersSide = findViewById(R.id.providers_side_column);
        if (providersSide != null && providersSide.getVisibility() == View.VISIBLE
                && (isDescendantOf(target, providersSide) || isDescendantOf(focusedView, providersSide))) {
            return true;
        }
        // Labs: la columna de IMAGEN y acciones vive fuera de la página izquierda, igual que
        // Proveedores. Sin esto, ◀ ▶ se bloquea y la columna derecha queda inalcanzable.
        View labsSide = findViewById(R.id.labs_side_column);
        return labsSide != null && labsSide.getVisibility() == View.VISIBLE
                && (isDescendantOf(target, labsSide) || isDescendantOf(focusedView, labsSide));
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
        boolean enabled1 = PlaylistSaveRules.isEnabled(playlistOneEnabled(), value);
        boolean enabled2 = PlaylistSaveRules.isEnabled(playlistTwoEnabled(value2), value2);
        boolean hasPublishedProviderChannels = getIntent().getBooleanExtra(
                EXTRA_HAS_PUBLISHED_PROVIDER_CHANNELS,
                false
        );
        // Al salir, una lista encendida pero sin dirección cuenta como apagada (como siempre).
        PlaylistSaveRules.Error playlistError = PlaylistSaveRules.validate(
                enabled1, value, isValidPlaylistUrl(value),
                enabled2, value2, isValidPlaylistUrl(value2), hasPublishedProviderChannels);
        if (playlistError == PlaylistSaveRules.Error.SOURCE_REQUIRED) {
            errorText.setText(R.string.playlist_source_required);
            errorText.setVisibility(View.VISIBLE);
            showTab(TAB_SOURCE, false);
            urlInput.requestFocus();
            return;
        }
        if (playlistError == PlaylistSaveRules.Error.FIRST_URL_REQUIRED) {
            errorText.setText(R.string.url_required);
            errorText.setVisibility(View.VISIBLE);
            showTab(TAB_SOURCE, false);
            urlInput.requestFocus();
            return;
        }
        if (playlistError == PlaylistSaveRules.Error.SECOND_URL_REQUIRED) {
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
                .putBoolean(KEY_INVERT_CHANNEL_KEYS, channelKeysInverted)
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
                .putExtra(EXTRA_ADJUST_AUDIO_SYNC, adjustAudioSyncOnSave)
                .putExtra(EXTRA_RESET_SOURCE_CHOICES, sourceChoicesResetOnSave)
                .putExtra(EXTRA_OPEN_VOICE_TEST, openVoiceTestOnSave);
        adjustAudioSyncOnSave = false;
        openSourceSelectorOnSave = false;
        adjustLogoSizeOnSave = false;
        sourceChoicesResetOnSave = false;
        openVoiceTestOnSave = false;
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

    /** Guarda las opciones y vuelve al reproductor con el panel de voz abierto. */
    void requestVoiceTest() {
        openVoiceTestOnSave = true;
        save();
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
        handleSettingsBack();
    }

    @Override
    public boolean dispatchKeyEvent(android.view.KeyEvent event) {
        if (shortcutsEditor != null
                && (shortcutsEditor.dispatchKey(event) || enterRemoteControl(event))) return true;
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
                if (isTextFieldFocused()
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
        container.addView(settingsActionRow(
                getString(R.string.github_link_row_title),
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

    private void showPremiumPairing() {
        SceneDialog.hideHostWhileShown(
                PremiumScenes.showPairing(this, this::refreshPremiumSection), settingsRoot);
    }

    /** Sección «Highfly Premium» (solo en el estilo moderno). */
    private void bindPremiumSection() {
        View row = findViewById(R.id.premium_account_row);
        if (row == null) return;
        HighflyPremiumCredentialStore store = HighflyPremiumCredentialStore.getInstance(this);
        // Las escenas Premium se ven solas: el menú translúcido se oculta mientras están abiertas.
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
        int[] labels = {
                R.string.premium_region_auto, R.string.premium_region_main,
                R.string.premium_region_us1, R.string.premium_region_us2,
                R.string.premium_region_eu1
        };
        HighflyPremiumRegion[] regions = HighflyPremiumRegion.values();
        for (int index = 0; index < regions.length; index++) {
            HighflyPremiumRegion region = regions[index];
            TextView chip = new TextView(this);
            AppFonts.exact(chip);
            LinearLayout.LayoutParams chipParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            chipParams.setMarginEnd(dp(15));
            chip.setLayoutParams(chipParams);
            chip.setBackgroundResource(R.drawable.segment_option);
            chip.setTextColor(getColorStateList(R.color.segment_option_text));
            chip.setIncludeFontPadding(false);
            chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            chip.setText(labels[index]);
            chip.setTag(region);
            chip.setClickable(true);
            chip.setFocusable(true);
            chip.setOnClickListener(view -> {
                store.setRegion(region);
                refreshPremiumSection();
            });
            options.addView(chip);
        }
        refreshPremiumSection();
    }

    private void refreshPremiumSection() {
        TextView title = findViewById(R.id.premium_account_title);
        if (title == null) return;
        TextView detail = findViewById(R.id.premium_account_detail);
        TextView action = findViewById(R.id.premium_account_action);
        View regionRow = findViewById(R.id.premium_region_row);
        HighflyPremiumCredentialStore store = HighflyPremiumCredentialStore.getInstance(this);
        HighflyPremiumCredentialStore.State state = store.state();
        if (state.status == HighflyPremiumCredentialStore.Status.NOT_CONFIGURED) {
            title.setText(R.string.premium_link_title);
            detail.setText(R.string.premium_link_description);
            action.setText(R.string.premium_link_action);
            regionRow.setVisibility(View.GONE);
            return;
        }
        boolean valid = state.status == HighflyPremiumCredentialStore.Status.VALID;
        String headline;
        if (valid) {
            String plan = getString(planName(state.plan));
            headline = state.expiresAtMillis > 0L
                    ? getString(R.string.premium_plan_expires, plan, PremiumScenes.date(state.expiresAtMillis))
                    : getString(R.string.premium_plan_renews, plan);
        } else {
            headline = getString(R.string.premium_status_rejected);
        }
        android.text.SpannableString text = new android.text.SpannableString("●  " + headline);
        text.setSpan(new android.text.style.ForegroundColorSpan(
                        getColor(valid ? R.color.green : R.color.amber)),
                0, 1, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        title.setText(text);
        if (valid) {
            java.util.Date verified = new java.util.Date(state.verifiedAtMillis);
            detail.setText(getString(R.string.premium_verified_detail,
                    PremiumScenes.date(state.verifiedAtMillis),
                    new java.text.SimpleDateFormat("HH:mm", Locale.getDefault()).format(verified)));
            action.setText(R.string.premium_manage_action);
        } else {
            detail.setText(R.string.premium_status_rejected_detail);
            action.setText(R.string.premium_link_action);
        }
        regionRow.setVisibility(valid ? View.VISIBLE : View.GONE);
        HighflyPremiumRegion selected = store.region();
        LinearLayout options = findViewById(R.id.premium_region_options);
        for (int index = 0; index < options.getChildCount(); index++) {
            View chip = options.getChildAt(index);
            chip.setSelected(chip.getTag() == selected);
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

    @Override
    protected void onResume() {
        super.onResume();
        if (settingsRoot != null) settingsRoot.setVisibility(View.VISIBLE);
        refreshReminderStatus();
        refreshReminderList();
        refreshPremiumSection();
        enterImmersiveMode();
        if (labsPanel != null) labsPanel.onResume();
        if (appUpdater != null) appUpdater.onHostResume();
    }

    @Override
    protected void onPause() {
        if (appUpdater != null) appUpdater.onHostPause();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (appUpdater != null) appUpdater.destroy();
        if (labsPanel != null) labsPanel.onDestroy();
        if (focusVisibilityListener != null) {
            ViewTreeObserver observer = getWindow().getDecorView().getViewTreeObserver();
            if (observer.isAlive()) {
                observer.removeOnGlobalFocusChangeListener(focusVisibilityListener);
            }
        }
        if (weatherCityEditor != null) weatherCityEditor.close();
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
