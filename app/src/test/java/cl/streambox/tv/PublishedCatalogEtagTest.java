package cl.streambox.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;

import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public final class PublishedCatalogEtagTest {
    @Rule
    public final TemporaryFolder temporaryFolder = new TemporaryFolder();

    @Test
    public void etagOfIgnoresHeaderCase() {
        assertEquals("\"a\"", PublishedPlaybackCatalogRepository.etagOf(
                Collections.singletonMap("etag", "\"a\"")));
        assertEquals("\"b\"", PublishedPlaybackCatalogRepository.etagOf(
                Collections.singletonMap("ETag", "\"b\"")));
        assertEquals("\"c\"", PublishedPlaybackCatalogRepository.etagOf(
                Collections.singletonMap("eTaG", " \"c\" ")));
        assertNull(PublishedPlaybackCatalogRepository.etagOf(null));
        assertNull(PublishedPlaybackCatalogRepository.etagOf(
                Collections.singletonMap("Content-Type", "application/json")));
        assertNull(PublishedPlaybackCatalogRepository.etagOf(
                Collections.singletonMap("etag", "  ")));
    }

    @Test
    public void requestHeadersAddsIfNoneMatchOnlyWithEtag() {
        Map<String, String> without = PublishedPlaybackCatalogRepository.requestHeaders(null);
        assertEquals("application/json", without.get("Accept"));
        assertFalse(without.containsKey("If-None-Match"));
        assertFalse(PublishedPlaybackCatalogRepository.requestHeaders("  ")
                .containsKey("If-None-Match"));
        assertEquals("\"abc\"", PublishedPlaybackCatalogRepository.requestHeaders("\"abc\"")
                .get("If-None-Match"));
    }

    @Test
    public void notModifiedReturnsSavedDocumentAndSendsSavedEtag() throws Exception {
        File dir = temporaryFolder.newFolder();
        write(dir, PublishedPlaybackCatalogRepository.HIGHFLY_LINKS_FILE, "{\"old\":true}");
        write(dir, PublishedPlaybackCatalogRepository.HIGHFLY_LINKS_FILE + ".etag", "\"old-etag\"");
        FakeHttpClient http = new FakeHttpClient();
        http.body = "{\"new\":true}";
        http.notModifiedIfConditional = true;

        PublishedPlaybackCatalogRepository repository =
                new PublishedPlaybackCatalogRepository(dir, http);

        assertEquals("{\"old\":true}", repository.fetchHighflyLinks());
        assertEquals(1, http.requests.size());
        assertEquals("\"old-etag\"", http.requests.get(0).get("If-None-Match"));
        assertEquals("{\"old\":true}",
                repository.cached(PublishedPlaybackCatalogRepository.HIGHFLY_LINKS_FILE));
        assertEquals("\"old-etag\"",
                read(dir, PublishedPlaybackCatalogRepository.HIGHFLY_LINKS_FILE + ".etag"));
    }

    @Test
    public void downloadedDocumentSavesItsEtagIgnoringHeaderCase() throws Exception {
        File dir = temporaryFolder.newFolder();
        write(dir, PublishedPlaybackCatalogRepository.HIGHFLY_LINKS_FILE, "{\"old\":true}");
        write(dir, PublishedPlaybackCatalogRepository.HIGHFLY_LINKS_FILE + ".etag", "\"old-etag\"");
        FakeHttpClient http = new FakeHttpClient();
        http.body = "{\"new\":true}";
        http.responseHeaders = Collections.singletonMap("etag", "\"new-etag\"");

        PublishedPlaybackCatalogRepository repository =
                new PublishedPlaybackCatalogRepository(dir, http);

        assertEquals("{\"new\":true}", repository.fetchHighflyLinks());
        assertEquals("\"old-etag\"", http.requests.get(0).get("If-None-Match"));
        assertEquals("{\"new\":true}",
                repository.cached(PublishedPlaybackCatalogRepository.HIGHFLY_LINKS_FILE));
        assertEquals("\"new-etag\"",
                read(dir, PublishedPlaybackCatalogRepository.HIGHFLY_LINKS_FILE + ".etag"));
    }

    @Test
    public void doesNotSendValidatorWithoutSavedEtag() throws Exception {
        File dir = temporaryFolder.newFolder();
        write(dir, PublishedPlaybackCatalogRepository.HIGHFLY_LINKS_FILE, "{\"old\":true}");
        FakeHttpClient http = new FakeHttpClient();
        http.body = "{\"new\":true}";

        PublishedPlaybackCatalogRepository repository =
                new PublishedPlaybackCatalogRepository(dir, http);

        assertEquals("{\"new\":true}", repository.fetchHighflyLinks());
        assertFalse(http.requests.get(0).containsKey("If-None-Match"));
    }

    @Test
    public void notModifiedWithoutSavedCopyRetriesOnceWithoutValidator() throws Exception {
        File dir = temporaryFolder.newFolder();
        FakeHttpClient http = new FakeHttpClient();
        http.body = "{\"fresh\":true}";
        http.responseHeaders = Collections.singletonMap("ETag", "\"fresh-etag\"");
        http.notModifiedTimes = 1;

        PublishedPlaybackCatalogRepository repository =
                new PublishedPlaybackCatalogRepository(dir, http);

        assertEquals("{\"fresh\":true}", repository.fetchHighflyLinks());
        assertEquals(2, http.requests.size());
        assertFalse(http.requests.get(1).containsKey("If-None-Match"));
        assertEquals("{\"fresh\":true}",
                repository.cached(PublishedPlaybackCatalogRepository.HIGHFLY_LINKS_FILE));
        assertEquals("\"fresh-etag\"",
                read(dir, PublishedPlaybackCatalogRepository.HIGHFLY_LINKS_FILE + ".etag"));
    }

    private static void write(File dir, String name, String content) throws IOException {
        Files.write(new File(dir, name).toPath(), content.getBytes(StandardCharsets.UTF_8));
    }

    private static String read(File dir, String name) throws IOException {
        return new String(Files.readAllBytes(new File(dir, name).toPath()),
                StandardCharsets.UTF_8).trim();
    }

    private static final class FakeHttpClient extends TokenHttpClient {
        private final List<Map<String, String>> requests = new ArrayList<>();
        private String body = "";
        private Map<String, String> responseHeaders = Collections.emptyMap();
        private boolean notModifiedIfConditional;
        private int notModifiedTimes;

        @Override
        public Response getPublicOnHosts(
                String url,
                Map<String, String> headers,
                int maxResponseBytes,
                String range,
                Set<String> allowedHosts
        ) throws IOException {
            Map<String, String> sent = headers == null
                    ? Collections.<String, String>emptyMap()
                    : new LinkedHashMap<>(headers);
            requests.add(sent);
            if (notModifiedTimes > 0) {
                notModifiedTimes--;
                throw new HttpStatusException(304);
            }
            if (notModifiedIfConditional && sent.containsKey("If-None-Match")) {
                throw new HttpStatusException(304);
            }
            return new Response(
                    200,
                    URI.create("https://raw.githubusercontent.com/SPxMM3R1/lista-m3u/main/x.json"),
                    "application/json",
                    responseHeaders,
                    body.getBytes(StandardCharsets.UTF_8)
            );
        }
    }
}
