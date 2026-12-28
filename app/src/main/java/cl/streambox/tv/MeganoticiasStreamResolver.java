package cl.streambox.tv;

import java.io.IOException;
import java.net.URI;
import java.util.LinkedHashMap;
import java.util.Map;

/** Resolves Meganoticias Ahora's short-lived MediaStream token. */
public final class MeganoticiasStreamResolver implements StreamResolver {
    public static final String ID = "meganoticias";
    private static final String TVG_ID = "Meganoticias.cl";
    private static final String LEGACY_TVG_ID = "MeganoticiasAhora.cl";
    private static final String LIVE_PAGE =
            "https://www.meganoticias.cl/senal-en-vivo/meganoticias/";
    private static final String API_URL = "https://api-sitios.megamedia.cl/api/v1/mdstrm";
    private static final String PLAYLIST_BASE = "https://mdstrm.com/live-stream-playlist/";
    private static final long SESSION_TOKEN_CACHE_TTL_MILLIS = Long.MAX_VALUE;
    private static final long DEFAULT_RESOLUTION_BUDGET_MILLIS = 12_000L;

    private final ResolverDefinition definition;
    private final TokenHttpClient httpClient;
    private final HlsStreamValidator validator;
    private final TokenExpiryPolicy tokenExpiryPolicy;

    public MeganoticiasStreamResolver() {
        this(null, new TokenHttpClient());
    }

    public MeganoticiasStreamResolver(ResolverDefinition definition) {
        this(definition, new TokenHttpClient());
    }

    MeganoticiasStreamResolver(TokenHttpClient httpClient) {
        this(null, httpClient);
    }

    MeganoticiasStreamResolver(
            ResolverDefinition definition,
            TokenHttpClient httpClient
    ) {
        this.definition = definition;
        this.httpClient = httpClient;
        this.validator = new HlsStreamValidator(httpClient);
        this.tokenExpiryPolicy = new TokenExpiryPolicy(cacheTtlFor(definition));
    }

    @Override
    public String getId() {
        return definition == null ? ID : definition.getId();
    }

    @Override
    public boolean supports(Channel channel) {
        if (definition != null) {
            return definition.matchesExplicit(channel) || definition.matchesTvgId(channel);
        }
        if (channel == null) return false;
        String tvgId = channel.getTvgId().trim();
        return TVG_ID.equalsIgnoreCase(tvgId) || LEGACY_TVG_ID.equalsIgnoreCase(tvgId);
    }

    @Override public String stableSourceId(Channel channel) {
        return definition == null ? StreamResolver.super.stableSourceId(channel)
                : definition.stableSourceId(channel);
    }

    @Override public long cacheTtlMillis() {
        return cacheTtlFor(definition);
    }

    @Override public boolean cacheResolvedSource() {
        return cacheTtlMillis() > 0L;
    }

    @Override public boolean keepSessionSourceOnPlaybackPause() {
        return cacheResolvedSource();
    }

    @Override
    public ResolvedPlaybackSource resolve(Channel channel) throws IOException {
        return resolve(channel, ResolutionProgressListener.NONE);
    }

    @Override
    public ResolvedPlaybackSource resolve(
            Channel channel,
            ResolutionProgressListener listener
    ) throws IOException {
        ResolutionContext parent = ResolutionContext.current();
        long budget = resolutionBudgetMillis();
        ResolutionContext context = parent == null
                ? new ResolutionContext(budget)
                : parent.child(budget);
        try (ResolutionContext.Scope ignored = context.activate()) {
            context.check();
            return resolveInContext(channel, listener);
        }
    }

    private ResolvedPlaybackSource resolveInContext(
            Channel channel,
            ResolutionProgressListener listener
    ) throws IOException {
        // A valid master does not prove that its token authorizes the video.
        // Renew once on a rejected session, within the SAME total deadline.
        for (int attempt = 0; ; attempt++) {
            ResolutionContext.current().check();
            try {
                return resolveAttempt(channel, listener);
            } catch (IOException error) {
                if (attempt != 0 || !isAuthorizationFailure(error)) throw error;
                ResolutionContext.current().check();
            }
        }
    }

    private static boolean isAuthorizationFailure(IOException error) {
        Throwable cause = error;
        for (int depth = 0; cause != null && depth < 32; depth++, cause = cause.getCause()) {
            if (cause instanceof TokenHttpClient.HttpStatusException) {
                int status = ((TokenHttpClient.HttpStatusException) cause).getStatusCode();
                return status == 401 || status == 403;
            }
        }
        return false;
    }

    private ResolvedPlaybackSource resolveAttempt(
            Channel channel,
            ResolutionProgressListener listener
    ) throws IOException {
        ResolutionProgressListener progress = listener == null
                ? ResolutionProgressListener.NONE
                : listener;
        String livePage = config("pageUrl", LIVE_PAGE);
        progress.onProgress(ResolutionProgress.of(
                ResolutionStage.PAGE_REQUEST,
                "GET " + SafePlaybackText.url(livePage)
                        + " · HTML · VideoSenalEnVivo"
        ));
        String page = httpClient.getText(livePage, pageHeaders(livePage));
        ProviderStreamParsers.MeganoticiasConfig providerConfig =
                ProviderStreamParsers.parseMeganoticiasConfig(
                        page,
                        config("idPattern", ""),
                        config("serverKeyPattern", "")
                );
        progress.onProgress(ResolutionProgress.of(
                ResolutionStage.PAGE_PARSED,
                "HTML válido · VideoSenalEnVivo · id=" + providerConfig.getStreamId()
                        + " · serverKey=[oculto]"
        ));

        Map<String, String> query = new LinkedHashMap<>();
        query.put("id", providerConfig.getStreamId());
        query.put("ua", TokenHttpClient.BROWSER_USER_AGENT);
        query.put("type", "live");
        query.put("process", "access_token");
        query.put("key", providerConfig.getServerKey());
        String tokenRequestUrl = TokenHttpClient.buildUrl(
                config("apiUrl", API_URL),
                query
        );
        progress.onProgress(ResolutionProgress.of(
                ResolutionStage.TOKEN_REQUEST,
                "GET " + SafePlaybackText.url(tokenRequestUrl)
                        + " · Accept: application/json · key/ua ocultos"
        ));
        String tokenJson = httpClient.getText(
                tokenRequestUrl,
                apiHeaders(livePage, config("playbackOrigin", "https://www.meganoticias.cl"))
        );
        long explicitExpiryAtMillis = ProviderStreamParsers.parseOptionalExpiryMillis(tokenJson);
        String accessToken = ProviderStreamParsers.parseMeganoticiasAccessToken(
                tokenJson,
                config("accessTokenPath", "access_token")
        );
        progress.onProgress(ResolutionProgress.of(
                ResolutionStage.TOKEN_PARSED,
                "JSON válido · access_token recibido · retenido solo en memoria"
        ));

        Map<String, String> playbackQuery = new LinkedHashMap<>();
        playbackQuery.put("access_token", accessToken);
        String template = config("playlistTemplate", PLAYLIST_BASE + "{streamId}.m3u8");
        String playbackUrl = TokenHttpClient.buildUrl(
                template.replace("{streamId}", providerConfig.getStreamId()),
                playbackQuery
        );
        URI playbackUri = URI.create(playbackUrl);
        progress.onProgress(ResolutionProgress.of(
                ResolutionStage.SOURCE_BUILDING,
                "GET " + SafePlaybackText.url(playbackUri)
                        + " · token solo en memoria"
        ));
        String playbackOrigin = config("playbackOrigin", "https://www.meganoticias.cl");
        Map<String, String> playbackHeaders = playbackHeaders(
                livePage,
                playbackOrigin
        );
        // Capture the accepted master + variant for Media3 only AFTER a recent
        // media segment was authorized. Never cache a master-only false positive.
        validator.validate(playbackUri, playbackHeaders, progress);
        progress.onProgress(ResolutionProgress.of(
                ResolutionStage.SOURCE_FOUND,
                "Playlist HLS válida · id=" + providerConfig.getStreamId()
                        + " · Referer=" + SafePlaybackText.url(livePage)
                        + " · Origin=" + SafePlaybackText.url(playbackOrigin)
                        + " · Media3 validará variante/segmento"
        ));
        return ResolvedPlaybackSource.dynamic(
                getId(),
                stableSourceId(channel),
                playbackUri,
                playbackHeaders,
                TokenHttpClient.BROWSER_USER_AGENT,
                expiresAt(explicitExpiryAtMillis)
        );
    }

    private static Map<String, String> pageHeaders(String livePage) {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Referer", livePage);
        headers.put("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8");
        headers.put("Accept-Language", "es-CL,es;q=0.9,en;q=0.8");
        return headers;
    }

    private static Map<String, String> apiHeaders(String livePage, String origin) {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Referer", livePage);
        headers.put("Origin", origin);
        headers.put("Accept", "application/json");
        return headers;
    }

    private static Map<String, String> playbackHeaders(String livePage, String origin) {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Referer", livePage);
        headers.put("Origin", origin);
        headers.put("Cache-Control", "no-store, no-cache, max-age=0");
        headers.put("Pragma", "no-cache");
        return headers;
    }

    private String config(String key, String fallback) {
        return definition == null ? fallback : definition.getConfig(key, fallback);
    }

    private static long cacheTtlFor(ResolverDefinition definition) {
        if (definition == null) return SESSION_TOKEN_CACHE_TTL_MILLIS;
        if (!definition.getBooleanConfig("cacheEnabled", true)) return 0L;
        long configured = definition.getCacheTtlMillis();
        return configured <= 0L
                ? SESSION_TOKEN_CACHE_TTL_MILLIS
                : Math.min(configured, SESSION_TOKEN_CACHE_TTL_MILLIS);
    }

    private long expiresAt() {
        return expiresAt(0L);
    }

    private long expiresAt(long explicitExpiryAtMillis) {
        long ttl = cacheTtlMillis();
        return ttl <= 0L
                ? 0L
                : tokenExpiryPolicy.effectiveExpiryAtMillis(
                        System.currentTimeMillis(),
                        explicitExpiryAtMillis > 0L
                                ? explicitExpiryAtMillis
                                : configuredExplicitExpiryAtMillis()
                );
    }

    private long resolutionBudgetMillis() {
        if (definition == null) return DEFAULT_RESOLUTION_BUDGET_MILLIS;
        return definition.getIntConfig(
                "resolutionBudgetMs",
                (int) DEFAULT_RESOLUTION_BUDGET_MILLIS,
                1_000,
                20_000
        );
    }

    /** Optional catalog metadata; zero means the provider supplied no expiry. */
    private long configuredExplicitExpiryAtMillis() {
        if (definition == null) return 0L;
        String value = definition.getConfig("tokenExpiresAtMillis", "");
        if (AppStrings.isBlank(value)) return 0L;
        try {
            long parsed = Long.parseLong(value);
            return parsed > 0L ? parsed : 0L;
        } catch (NumberFormatException ignored) {
            return 0L;
        }
    }
}
