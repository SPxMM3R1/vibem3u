package cl.streambox.tv;

import java.io.IOException;
import java.net.URI;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.junit.Test;
import static org.junit.Assert.*;

public final class VavooProtocolTest {
    @Test public void publishedHttpFailureRetainsOriginStatusWithoutTryingTls() throws Exception {
        URI published = URI.create("http://1.1.1.1:8008/sunshine/live/index.m3u8");
        java.util.List<URI> seen = new java.util.ArrayList<>();
        try {
            TvVooStreamResolver.validateCandidate((uri, headers, strict, progress) -> {
                seen.add(uri); throw new IOException("HTTP 502");
            }, published, true, Collections.emptyMap(), true, ResolutionProgressListener.NONE);
            fail("Expected origin failure");
        } catch (IOException expected) { assertEquals("HTTP 502", expected.getMessage()); }
        assertEquals(Collections.singletonList(published), seen);
    }

    @Test public void preservesProviderHttpMediaPortWithoutTryingTls() throws Exception {
        URI published = URI.create("http://8.8.8.8:8080/live/index.m3u8");
        java.util.List<URI> seen = new java.util.ArrayList<>();
        URI accepted = TvVooStreamResolver.validateCandidate(
                (uri, headers, strict, progress) -> { seen.add(uri); assertTrue(strict); },
                published, true, TvVooStreamResolver.playbackHeaders(), true, ResolutionProgressListener.NONE);
        assertEquals(published, accepted);
        assertEquals(Collections.singletonList(published), seen);
    }

    @Test public void httpsFailureDoesNotDowngradeOrDisableCertificateChecks() throws Exception {
        java.util.List<URI> seen = new java.util.ArrayList<>();
        URI source = URI.create("https://8.8.8.8/live/index.m3u8");
        try {
            TvVooStreamResolver.validateCandidate((uri, headers, strict, progress) -> {
                seen.add(uri); throw new javax.net.ssl.SSLHandshakeException("certificate expired");
            }, source, false, Collections.emptyMap(), true, ResolutionProgressListener.NONE);
            fail("Expected TLS failure");
        } catch (javax.net.ssl.SSLHandshakeException expected) { }
        assertEquals(Collections.singletonList(source), seen);
    }

    /**
     * 0.6.77: solo el índice público live2 y /live/resolve; nunca la vía firmada (ping,
     * mediahubmx-catalog, mediahubmx-resolve), muerta desde el 2026-11-22. Con el destino que
     * pide todas las copias se entregan las dos de la versión, no solo la primera.
     */
    @Test public void resolvesEveryCopyThroughLive2WithoutSignedApi() throws Exception {
        VavooSessionClient.clearMemoryCaches();
        java.util.List<String> requested = new java.util.ArrayList<>();
        TokenHttpClient fake = new TokenHttpClient() {
            @Override public String postJsonText(String url, Map<String,String> headers,
                    String json, int limit) {
                throw new AssertionError("vía firmada usada: " + url);
            }
            @Override public Response getPublicOnHosts(String url, Map<String, String> headers,
                    int maxResponseBytes, String range, java.util.Set<String> allowedHosts) {
                requested.add(url);
                String body;
                if (url.contains("/live2/index")) {
                    body = "[{\"group\":\"Spain\",\"name\":\"EUROSPORT 2 (1)\","
                            + "\"url\":\"https://vavoo.to/live2/play3/11.m3u8\"},"
                            + "{\"group\":\"Spain\",\"name\":\"EUROSPORT 2 (2)\","
                            + "\"url\":\"https://vavoo.to/live2/play3/22.m3u8\"},"
                            + "{\"group\":\"Portugal\",\"name\":\"EUROSPORT 2\","
                            + "\"url\":\"https://vavoo.to/live2/play3/33.m3u8\"}]";
                } else {
                    String id = url.contains("play%2F11") ? "11" : url.contains("play%2F22") ? "22" : "x";
                    body = "{\"url\":\"http://1.1.1.1:8008/sunshine/" + id + "/index.m3u8\"}";
                }
                return new Response(200, URI.create(url), "application/json",
                        Collections.emptyMap(), body.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            }
        };
        String alias = "vavoo_EUROSPORT%202%7Cgroup%3Aes";
        Channel channel = new Channel("EUROSPORT 2", URI.create("https://vavoo.to/"),
                null, "", Collections.singletonMap("x-resolver-id", alias));
        List<URI> copies = new java.util.ArrayList<>();
        new VavooSessionClient(ResolverDefinition.fallbackTvVoo(), fake, true).streamCandidates(
                channel, Collections.singletonList(alias), ResolutionProgressListener.NONE,
                new ResolutionDeadline(10000), (candidate, identity) -> { copies.add(candidate); return false; });
        assertEquals(java.util.Arrays.asList(
                URI.create("http://1.1.1.1:8008/sunshine/11/index.m3u8"),
                URI.create("http://1.1.1.1:8008/sunshine/22/index.m3u8")), copies);
        for (String url : requested) assertFalse(url, url.contains("mediahubmx") || url.contains("/api/app/ping"));
        VavooSessionClient.clearMemoryCaches();
    }

    @Test public void existingTvVooIdentitySelectsNativeResolver() {
        Channel channel = new Channel("TNT SPORTS 3", URI.create("https://example.com/live"),
                null, "Deportes", Collections.singletonMap("tvg-id", "TNTSports3.uk@TvVoo"));
        assertTrue(new StreamResolverRegistry().find(channel) instanceof TvVooStreamResolver);
    }
}
