package cl.streambox.tv;

import java.net.URI;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.json.JSONObject;
import org.junit.Test;

import static org.junit.Assert.*;

public final class RemovedBackupsTest {
    private static Channel primary() {
        Map<String, String> attributes = new LinkedHashMap<>();
        attributes.put("tvg-id", "0124");
        return new Channel("T13", URI.create("https://example.org/t13.m3u8"),
                URI.create("https://example.org/logo.png"), "Noticias", attributes);
    }

    private static Channel http(String name, String url, String id) {
        return new Channel(name, URI.create(url), null, "Noticias",
                Collections.singletonMap("tvg-id", id));
    }

    private static Channel withThreeBackups() {
        return TvVooBackup.withDirectBackups(primary(), Arrays.asList(
                http("A", "https://example.org/a.m3u8", "T13.a"),
                http("B", "https://example.org/b.m3u8", "T13.b"),
                http("C", "https://example.org/c.m3u8", "T13.c")));
    }

    @Test public void trashBackupDocumentCarriesActionAndBackupId() throws Exception {
        JSONObject document = GitHubChannelTrash.trashBackupDocument(
                "m3u:0124", "T13", "T13.b", "0.7.05", 0L);
        assertEquals("trash-backup", document.getString("action"));
        assertEquals("T13.b", document.getString("backupTvgId"));
        assertEquals("m3u:0124", document.getString("rowKey"));
    }

    @Test public void withoutDirectBackupRemovesMiddleAndRealignsIds() {
        Channel projected = withThreeBackups();
        Channel withoutSecond = TvVooBackup.withoutDirectBackup(
                projected, URI.create("https://example.org/b.m3u8"));
        assertEquals(Arrays.asList(
                URI.create("https://example.org/a.m3u8"),
                URI.create("https://example.org/c.m3u8")),
                TvVooBackup.directBackupsOf(withoutSecond));
        assertEquals("T13.a", TvVooBackup.directResolutionChannel(withoutSecond, 0).getTvgId());
        assertEquals("T13.c", TvVooBackup.directResolutionChannel(withoutSecond, 1).getTvgId());
        assertNull(TvVooBackup.directResolutionChannel(withoutSecond, 2));
        // El canal de entrada no se toca.
        assertEquals(3, TvVooBackup.directBackupsOf(projected).size());
    }

    @Test public void expiredEntryNoLongerApplies() {
        Channel projected = withThreeBackups();
        long now = 10L * RemovedBackups.MAX_MS;
        RemovedBackups.Entry fresh = new RemovedBackups.Entry(
                "0124", URI.create("https://example.org/b.m3u8"), now);
        Channel applied = RemovedBackups.apply(projected,
                Collections.singletonList(fresh), now);
        assertEquals(2, TvVooBackup.directBackupsOf(applied).size());
        assertFalse(TvVooBackup.directBackupsOf(applied)
                .contains(URI.create("https://example.org/b.m3u8")));

        RemovedBackups.Entry expired = new RemovedBackups.Entry(
                "0124", URI.create("https://example.org/b.m3u8"), now - RemovedBackups.MAX_MS - 1L);
        assertTrue(RemovedBackups.expired(expired, now));
        List<RemovedBackups.Entry> parsed = RemovedBackups.parse(
                RemovedBackups.serialize(Collections.singletonList(expired)));
        Channel untouched = RemovedBackups.apply(projected, parsed, now);
        assertEquals(TvVooBackup.directBackupsOf(projected),
                TvVooBackup.directBackupsOf(untouched));
    }
}
