package cl.streambox.tv;

import org.junit.After;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/** Ids live2 por versión e índice reducido en disco (0.6.83). */
public final class VavooLive2StoreTest {
    private static final String ALIAS = "vavoo_ESPN%7Cgroup%3Aar";
    private static final long NOW = 1_800_000_000_000L;

    @Rule public TemporaryFolder folder = new TemporaryFolder();

    @After
    public void uninstall() {
        VavooLive2Store.install(null);
        VavooSessionClient.clearMemoryCaches();
    }

    @Test
    public void remembersIdsAcrossInstancesUntilTheyExpire() throws Exception {
        String key = VavooLive2Store.aliasKey(ALIAS);
        new VavooLive2Store(folder.getRoot()).rememberIds(key, Arrays.asList("11", "22", "x", "11"), NOW);

        VavooLive2Store reopened = new VavooLive2Store(folder.getRoot());
        assertEquals(Arrays.asList("11", "22"), reopened.ids(key, NOW + 1));
        assertTrue(reopened.ids(key, NOW + VavooLive2Store.IDS_TTL_MS + 1).isEmpty());
    }

    @Test
    public void promotesTheWorkingCopyAndForgetsDeadVersions() {
        VavooLive2Store store = new VavooLive2Store(folder.getRoot());
        String key = VavooLive2Store.aliasKey(ALIAS);
        store.rememberIds(key, Arrays.asList("11", "22"), NOW);
        store.promoteId(key, "22");
        assertEquals(Arrays.asList("22", "11"), new VavooLive2Store(folder.getRoot()).ids(key, NOW));
        store.forgetIds(key);
        assertTrue(new VavooLive2Store(folder.getRoot()).ids(key, NOW).isEmpty());
    }

    @Test
    public void compactIndexRoundTripsNamesAndCountries() {
        VavooLive2Store store = new VavooLive2Store(folder.getRoot());
        List<VavooSessionClient.CatalogEntry> entries = Arrays.asList(
                new VavooSessionClient.CatalogEntry("77", "ESPN\tHD", "Argentina", "Argentina ➾ Sports"),
                new VavooSessionClient.CatalogEntry("78", "TNT SPORTS", "Chile", "Chile"));
        store.writeIndex(entries, NOW);

        VavooLive2Store.Snapshot snapshot = new VavooLive2Store(folder.getRoot()).readIndex();
        assertNotNull(snapshot);
        assertEquals(NOW, snapshot.loadedAt);
        assertEquals(2, snapshot.entries.size());
        assertEquals("77", snapshot.entries.get(0).id);
        assertEquals("ESPN HD", snapshot.entries.get(0).name);
        assertEquals("Argentina", snapshot.entries.get(0).country);
        assertEquals("argentina", snapshot.entries.get(0).countryKey);
        // Los campos guardados son los mismos que se calcularían al leer el índice de la red.
        for (int index = 0; index < entries.size(); index++) {
            VavooSessionClient.CatalogEntry expected = entries.get(index);
            VavooSessionClient.CatalogEntry stored = snapshot.entries.get(index);
            assertEquals(expected.exactName, stored.exactName);
            assertEquals(expected.relaxedName, stored.relaxedName);
            assertEquals(expected.number, stored.number);
            assertEquals(expected.backupOrLocal, stored.backupOrLocal);
            assertEquals(expected.hd, stored.hd);
        }
    }

    @Test
    public void missingOrForeignIndexFileIsIgnored() throws Exception {
        assertNull(new VavooLive2Store(folder.getRoot()).readIndex());
        java.nio.file.Files.write(folder.newFile("vavoo_live2_index.tsv").toPath(),
                Collections.singletonList("otra cosa"));
        assertNull(new VavooLive2Store(folder.getRoot()).readIndex());
    }

    @Test
    public void streamingParserReadsOnlyPlay3EntriesWithEscapes() throws Exception {
        List<VavooSessionClient.CatalogEntry> entries = VavooSessionClient.parseLive2(
                "\uFEFF[{\"group\":\"Germany\",\"logo\":\"\",\"name\":\"DAS \\\"ERSTE\\\" (7)\","
                        + "\"tvg_id\":null,\"extra\":{\"a\":[1,2]},\"url\":\"https:\\/\\/vavoo.to\\/live2\\/play3\\/51258455.m3u8\"},"
                        + "{\"group\":\"Spain\",\"name\":\"SIN PLAY3\",\"url\":\"https://vavoo.to/other/1\"},"
                        + "{\"group\":\"Espa\\u00f1a\",\"name\":\"LA 1\",\"url\":\"https://vavoo.to/live2/play3/42.m3u8\"}]");
        assertEquals(2, entries.size());
        assertEquals("51258455", entries.get(0).id);
        assertEquals("DAS \"ERSTE\"", entries.get(0).name);
        assertEquals("España", entries.get(1).country);
    }
}
