package cl.streambox.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.List;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class EpgSnapshotCacheTest {
    @Rule
    public final TemporaryFolder temporaryFolder = new TemporaryFolder();

    @Test
    public void reloadsParsedGuideOnlyForTheExactXmlBody() throws Exception {
        File directory = temporaryFolder.newFolder("epg-snapshots");
        String url = "https://example.test/epg.xml";
        byte[] xml = "<tv>version-1</tv>".getBytes(StandardCharsets.UTF_8);
        EpgData data = new EpgData(List.of(
                new EpgProgramme("0104", "Noticias", 1000L, 2000L),
                new EpgProgramme("0104", "Siguiente", 2000L, 3000L)
        ));

        EpgSnapshotCache first = new EpgSnapshotCache(directory);
        first.store(url, xml, data);

        EpgSnapshotCache second = new EpgSnapshotCache(directory);
        EpgData restored = second.load(url, xml);

        assertNotNull(restored);
        assertEquals(2, restored.getProgrammeCount());
        assertEquals("Noticias", restored.findCurrent("0104", 1500L).getTitle());
        assertNull(second.load(
                url,
                "<tv>version-2</tv>".getBytes(StandardCharsets.UTF_8)
        ));
    }

    @Test
    public void reloadsCategoriesAndDescriptionFromCurrentFormat() throws Exception {
        File directory = temporaryFolder.newFolder("epg-categories");
        String url = "https://example.test/epg-categories.xml";
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?><tv>"
                + "<programme channel=\"0104\" start=\"20260719180000 -0400\" "
                + "stop=\"20260719190000 -0400\">"
                + "<title>Acción total</title><desc>Sinopsis con acción.</desc>"
                + "<category> Acción </category><category>Película</category>"
                + "<category>Acción</category></programme></tv>";
        byte[] body = xml.getBytes(StandardCharsets.UTF_8);
        EpgData data = EpgParser.parse(new ByteArrayInputStream(body));

        EpgSnapshotCache cache = new EpgSnapshotCache(directory);
        cache.store(url, body, data);

        EpgData restored = new EpgSnapshotCache(directory).load(url, body);
        assertNotNull(restored);
        assertEquals(1, restored.getProgrammeCount());
        long now = EpgParser.parseXmlTvTime("20260719183000 -0400");
        EpgProgramme programme = restored.findCurrent("0104", now);
        assertNotNull(programme);
        assertEquals("Acción total", programme.getTitle());
        assertEquals("Sinopsis con acción.", programme.getDescription());
        assertEquals(Arrays.asList("Acción", "Película"), programme.getCategories());

        EpgData byDigest = new EpgSnapshotCache(directory).loadDigest(url, hex(sha256(body)));
        assertNotNull(byDigest);
        assertEquals(
                Arrays.asList("Acción", "Película"),
                byDigest.findCurrent("0104", now).getCategories()
        );
    }

    @Test
    public void loadsLegacySnapshotWithoutCategories() throws Exception {
        File directory = temporaryFolder.newFolder("legacy-epg");
        String url = "https://example.test/epg-legacy.xml";
        byte[] body = "<tv>legacy-v3</tv>".getBytes(StandardCharsets.UTF_8);
        byte[] fingerprint = sha256(body);
        File file = new File(directory, hex(sha256(url.getBytes(StandardCharsets.UTF_8))) + ".bin");
        try (DataOutputStream output = new DataOutputStream(new FileOutputStream(file))) {
            output.writeInt(0x56455047); // VEPG
            output.writeInt(3);          // formato anterior sin categorías
            output.writeInt(fingerprint.length);
            output.write(fingerprint);
            output.writeInt(2);
            writeString(output, "0104");
            writeString(output, "Noticias");
            output.writeLong(1_000L);
            output.writeLong(2_000L);
            writeString(output, "Sinopsis antigua");
            writeString(output, "0104");
            writeString(output, "Siguiente");
            output.writeLong(2_000L);
            output.writeLong(3_000L);
            writeString(output, "");
            output.writeInt(1); // un canal que comparte la guía del anterior
            writeString(output, "0105");
            writeString(output, "0104");
        }

        EpgData restored = new EpgSnapshotCache(directory).load(url, body);

        assertNotNull(restored);
        assertEquals(2, restored.getProgrammeCount());
        EpgProgramme current = restored.findCurrent("0104", 1_500L);
        assertNotNull(current);
        assertEquals("Noticias", current.getTitle());
        assertEquals("Sinopsis antigua", current.getDescription());
        assertTrue(current.getCategories().isEmpty());
        assertNotNull(restored.findCurrent("0105", 1_500L));
        assertEquals("Noticias", restored.findCurrent("0105", 1_500L).getTitle());
        assertTrue(file.isFile());
    }

    @Test
    public void sharesCategoryListsAndDescriptionsWhenLoadingSnapshot() throws Exception {
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?><tv>"
                + "<programme channel=\"a\" start=\"20260719180000 -0400\" stop=\"20260719190000 -0400\">"
                + "<title>Uno</title><desc>Misma sinopsis repetida.</desc>"
                + "<category>Acción</category><category>Película</category></programme>"
                + "<programme channel=\"a\" start=\"20260719190000 -0400\" stop=\"20260719200000 -0400\">"
                + "<title>Dos</title><desc>Misma sinopsis repetida.</desc>"
                + "<category>Acción</category><category>Película</category></programme>"
                + "<programme channel=\"a\" start=\"20260719200000 -0400\" stop=\"20260719210000 -0400\">"
                + "<title>Tres</title><desc>Otra sinopsis.</desc>"
                + "<category>Deporte</category></programme></tv>";
        byte[] body = xml.getBytes(StandardCharsets.UTF_8);
        File directory = temporaryFolder.newFolder("epg-shared");
        String url = "https://example.test/epg-shared.xml";
        new EpgSnapshotCache(directory).store(
                url, body, EpgParser.parse(new ByteArrayInputStream(body)));

        EpgData restored = new EpgSnapshotCache(directory).load(url, body);

        assertNotNull(restored);
        EpgProgramme first = restored.findCurrent(
                "a", EpgParser.parseXmlTvTime("20260719183000 -0400"));
        EpgProgramme second = restored.findCurrent(
                "a", EpgParser.parseXmlTvTime("20260719193000 -0400"));
        EpgProgramme third = restored.findCurrent(
                "a", EpgParser.parseXmlTvTime("20260719203000 -0400"));
        assertNotNull(first);
        assertNotNull(second);
        assertNotNull(third);
        assertEquals(Arrays.asList("Acción", "Película"), first.getCategories());
        assertSame(first.getCategories(), second.getCategories());
        assertSame(first.getDescription(), second.getDescription());
        assertEquals("Misma sinopsis repetida.", first.getDescription());
        assertEquals(Arrays.asList("Deporte"), third.getCategories());
        assertEquals("Otra sinopsis.", third.getDescription());
        assertThrows(UnsupportedOperationException.class,
                () -> first.getCategories().add("Drama"));
    }

    @Test
    public void loadsLegacyV2SnapshotWithoutAliasesOrCategories() throws Exception {
        File directory = temporaryFolder.newFolder("legacy-epg-v2");
        String url = "https://example.test/epg-v2.xml";
        byte[] body = "<tv>legacy-v2</tv>".getBytes(StandardCharsets.UTF_8);
        byte[] fingerprint = sha256(body);
        File file = new File(directory, hex(sha256(url.getBytes(StandardCharsets.UTF_8))) + ".bin");
        try (DataOutputStream output = new DataOutputStream(new FileOutputStream(file))) {
            output.writeInt(0x56455047); // VEPG
            output.writeInt(2);          // formato sin alias ni categorías
            output.writeInt(fingerprint.length);
            output.write(fingerprint);
            output.writeInt(2);
            writeString(output, "0104");
            writeString(output, "Noticias");
            output.writeLong(1_000L);
            output.writeLong(2_000L);
            writeString(output, "Sinopsis antigua");
            writeString(output, "0104");
            writeString(output, "Siguiente");
            output.writeLong(2_000L);
            output.writeLong(3_000L);
            writeString(output, "Otra sinopsis");
        }

        EpgData restored = new EpgSnapshotCache(directory).load(url, body);

        assertNotNull(restored);
        assertEquals(2, restored.getProgrammeCount());
        EpgProgramme current = restored.findCurrent("0104", 1_500L);
        assertNotNull(current);
        assertEquals("Noticias", current.getTitle());
        assertEquals("Sinopsis antigua", current.getDescription());
        assertTrue(current.getCategories().isEmpty());
        assertNull(restored.findCurrent("0105", 1_500L));
        assertTrue(file.isFile());
    }

    @Test
    public void removesUnsupportedLegacyVersion() throws Exception {
        File directory = temporaryFolder.newFolder("legacy-epg-v1");
        String url = "https://example.test/epg-v1.xml";
        byte[] body = "<tv>legacy-v1</tv>".getBytes(StandardCharsets.UTF_8);
        byte[] fingerprint = sha256(body);
        File file = new File(directory, hex(sha256(url.getBytes(StandardCharsets.UTF_8))) + ".bin");
        try (DataOutputStream output = new DataOutputStream(new FileOutputStream(file))) {
            output.writeInt(0x56455047);
            output.writeInt(1);
            output.writeInt(fingerprint.length);
            output.write(fingerprint);
            output.writeInt(0);
        }

        assertNull(new EpgSnapshotCache(directory).load(url, body));
        assertFalse(file.isFile());
    }

    @Test
    public void snapshotRoundTripKeepsIdentityOrder() throws Exception {
        File directory = temporaryFolder.newFolder("epg-order");
        String url = "https://example.test/epg-order.xml";
        byte[] body = "<tv>order</tv>".getBytes(StandardCharsets.UTF_8);
        EpgData data = new EpgData(List.of(
                new EpgProgramme("b", "B", 2_000L, 3_000L),
                new EpgProgramme("a", "A tarde", 2_000L, 3_000L),
                new EpgProgramme("a", "A misma hora", 1_000L, 2_000L),
                new EpgProgramme("a", "A ahora", 1_000L, 2_000L)
        ));
        EpgSnapshotCache cache = new EpgSnapshotCache(directory);
        cache.store(url, body, data);

        EpgData restored = cache.load(url, body);

        assertNotNull(restored);
        assertEquals(4, restored.getProgrammeCount());
        String[] expected = {"A ahora", "A misma hora", "A tarde", "B"};
        for (int index = 0; index < expected.length; index++) {
            assertEquals(expected[index], restored.getProgrammes().get(index).getTitle());
        }
    }

    private static void writeString(DataOutputStream output, String value) throws Exception {
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        output.writeInt(bytes.length);
        output.write(bytes);
    }

    private static byte[] sha256(byte[] bytes) throws Exception {
        return MessageDigest.getInstance("SHA-256").digest(bytes);
    }

    private static String hex(byte[] bytes) {
        StringBuilder result = new StringBuilder(bytes.length * 2);
        for (byte value : bytes) {
            result.append(Character.forDigit((value >>> 4) & 0xf, 16));
            result.append(Character.forDigit(value & 0xf, 16));
        }
        return result.toString();
    }
}
