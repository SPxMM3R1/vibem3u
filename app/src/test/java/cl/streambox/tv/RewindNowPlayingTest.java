package cl.streambox.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.net.URI;
import java.time.OffsetDateTime;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** RWND en vivo (#86): la media playlist pública → bloques para {@code RewindTV.cl@SD}. */
public final class RewindNowPlayingTest {
    private static long epoch(String isoDateTime) {
        return OffsetDateTime.parse(isoDateTime).toInstant().toEpochMilli();
    }

    /**
     * Forma real verificada el 2026-12-11: el PDT viene solo al principio de la ventana y en la
     * discontinuidad; los demás inicios se derivan acumulando EXTINF. El corte al siguiente tema
     * es el PDT exacto de su primer segmento.
     */
    @Test
    public void parsesCurrentAndNextWithSparseProgramDateTimes() {
        long firstStart = epoch("2026-12-11T02:09:47.337+00:00");
        long secondStart = epoch("2026-12-11T02:10:06.837+00:00");
        List<EpgProgramme> programmes = RewindNowPlaying.parse(String.join("\n",
                "#EXTM3U",
                "#EXT-X-VERSION:3",
                "#EXT-X-TARGETDURATION:17",
                "#EXT-X-MEDIA-SEQUENCE:480930",
                "#EXT-X-DISCONTINUITY-SEQUENCE:14742",
                "#EXT-X-PROGRAM-DATE-TIME:2026-12-11T02:09:47.337+00:00",
                "#EXTINF:6.700,",
                "https://video.rewindmusic.cl/hls/videos/savage-garden-i-knew-i-loved-you/gc/seg_00017.ts",
                "#EXTINF:7.300,",
                "https://video.rewindmusic.cl/hls/videos/savage-garden-i-knew-i-loved-you/gc/seg_00018.ts",
                "#EXTINF:5.500,",
                "https://video.rewindmusic.cl/hls/videos/savage-garden-i-knew-i-loved-you/gc/seg_00019.ts",
                "#EXT-X-DISCONTINUITY",
                "#EXT-X-PROGRAM-DATE-TIME:2026-12-11T02:10:06.837+00:00",
                "#EXTINF:6.006,",
                "https://video.rewindmusic.cl/hls/videos/gloria-estefan-don-t-wanna-lose-you/gc/seg_00000.ts",
                "#EXTINF:6.006,",
                "https://video.rewindmusic.cl/hls/videos/gloria-estefan-don-t-wanna-lose-you/gc/seg_00001.ts"));

        assertEquals(2, programmes.size());
        EpgProgramme current = programmes.get(0);
        assertEquals(RewindNowPlaying.CHANNEL_ID, current.getChannelId());
        assertEquals("Savage Garden I Knew I Loved You", current.getTitle());
        assertEquals(firstStart, current.getStartMillis());
        assertEquals(secondStart, current.getStopMillis());

        EpgProgramme next = programmes.get(1);
        assertEquals("Gloria Estefan Don T Wanna Lose You", next.getTitle());
        assertEquals(secondStart, next.getStartMillis());
        assertEquals(secondStart + 12_012L, next.getStopMillis());

        assertSame(current, RewindNowPlaying.findCurrent(programmes, firstStart + 1_000L));
        assertSame(next, RewindNowPlaying.findNextAfter(programmes, current.getStopMillis()));
        assertEquals(List.of(current, next),
                RewindNowPlaying.upcoming(programmes, firstStart + 1_000L, 2));
        // Vencidos los bloques observados, no hay vigente: manda el Live de la EPG.
        assertNull(RewindNowPlaying.findCurrent(programmes, next.getStopMillis()));
        assertNull(RewindNowPlaying.findCurrent(programmes, firstStart - 1L));
    }

    @Test
    public void curtainSegmentsAreIgnoredAndThePreviousThemeContinues() {
        long songStart = epoch("2026-12-11T02:00:00.000+00:00");
        long nextStart = epoch("2026-12-11T02:00:20.000+00:00");
        List<EpgProgramme> programmes = RewindNowPlaying.parse(String.join("\n",
                "#EXTM3U",
                "#EXT-X-TARGETDURATION:6",
                "#EXT-X-PROGRAM-DATE-TIME:2026-12-11T02:00:00.000+00:00",
                "#EXTINF:6.000,",
                "https://video.rewindmusic.cl/hls/videos/supertramp-the-logical-song/gc/seg_00040.ts",
                "#EXTINF:6.000,",
                "https://video.rewindmusic.cl/hls/videos/supertramp-the-logical-song/gc/seg_00041.ts",
                "#EXT-X-DISCONTINUITY",
                "#EXTINF:4.000,",
                "https://video.rewindmusic.cl/hls/cortinas/rewind-ident-uno/gc/seg_00000.ts",
                "#EXTINF:4.000,",
                "https://video.rewindmusic.cl/hls/cortinas/rewind-ident-uno/gc/seg_00001.ts",
                "#EXT-X-DISCONTINUITY",
                "#EXT-X-PROGRAM-DATE-TIME:2026-12-11T02:00:20.000+00:00",
                "#EXTINF:6.000,",
                "https://video.rewindmusic.cl/hls/videos/donna-lewis-i-love-you-always-forever/gc/seg_00000.ts"));

        assertEquals(2, programmes.size());
        assertEquals("Supertramp The Logical Song", programmes.get(0).getTitle());
        assertEquals(songStart, programmes.get(0).getStartMillis());
        // La cortina no cuenta como tema: el anterior sigue hasta que empieza el siguiente.
        assertEquals(nextStart, programmes.get(0).getStopMillis());
        assertEquals("Donna Lewis I Love You Always Forever", programmes.get(1).getTitle());
        assertEquals(nextStart, programmes.get(1).getStartMillis());
        assertEquals(nextStart + 6_000L, programmes.get(1).getStopMillis());
    }

    @Test
    public void derivesLaterStartsFromExtinfAndAcceptsOffsetFormats() {
        // PDT con offset -03:00 y sin milisegundos; sin PDT en los segmentos siguientes.
        long start = epoch("2026-12-10T23:01:00-03:00");
        List<EpgProgramme> programmes = RewindNowPlaying.parse(String.join("\n",
                "#EXTM3U",
                "#EXT-X-PROGRAM-DATE-TIME:2026-12-10T23:01:00-03:00",
                "#EXTINF:6.000,",
                "https://video.rewindmusic.cl/hls/videos/a-b-c/gc/seg_00001.ts",
                "#EXTINF:6.000,",
                "https://video.rewindmusic.cl/hls/videos/a-b-c/gc/seg_00002.ts",
                "#EXTINF:6.000,",
                "https://video.rewindmusic.cl/hls/videos/a-b-c/gc/seg_00003.ts"));

        assertEquals(1, programmes.size());
        assertEquals("A B C", programmes.get(0).getTitle());
        assertEquals(start, programmes.get(0).getStartMillis());
        assertEquals(start + 18_000L, programmes.get(0).getStopMillis());

        // Offset sin dos puntos (-0300) y sin EXTINF en el último segmento (cae al TARGETDURATION).
        List<EpgProgramme> noColon = RewindNowPlaying.parse(String.join("\n",
                "#EXTM3U",
                "#EXT-X-TARGETDURATION:6",
                "#EXT-X-PROGRAM-DATE-TIME:2026-12-11T02:01:00.000-0300",
                "#EXTINF:6.000,",
                "https://video.rewindmusic.cl/hls/videos/a-b-c/gc/seg_00001.ts",
                "https://video.rewindmusic.cl/hls/videos/a-b-c/gc/seg_00002.ts"));
        assertEquals(1, noColon.size());
        assertEquals(epoch("2026-12-11T02:01:00.000-03:00"), noColon.get(0).getStartMillis());
        assertEquals(epoch("2026-12-11T02:01:12.000-03:00"), noColon.get(0).getStopMillis());
    }

    @Test
    public void titlesAndSlugsComeFromTheVideoPathOnly() {
        assertEquals("Donna Lewis I Love You Always Forever",
                RewindNowPlaying.titleFromSlug("donna-lewis-i-love-you-always-forever"));
        assertEquals("Acdc Back In Black", RewindNowPlaying.titleFromSlug("acdc-back-in-black"));
        assertEquals("supertramp-the-logical-song", RewindNowPlaying.slugFromUri(
                "https://video.rewindmusic.cl/hls/videos/supertramp-the-logical-song/gc/seg_00001.ts"));
        assertEquals("acdc-back-in-black", RewindNowPlaying.slugFromUri(
                "../videos/acdc-back-in-black/gc/seg_00001.ts"));
        assertNull(RewindNowPlaying.slugFromUri(
                "https://video.rewindmusic.cl/hls/cortinas/rewind-ident-dos/gc/seg_00000.ts"));
        assertNull(RewindNowPlaying.slugFromUri("https://example.com/otros/seg_00001.ts"));
        assertEquals("", RewindNowPlaying.titleFromSlug(null));
    }

    @Test
    public void mergeWindowReplacesTheOverlapAndTrimsTheLiveBlock() {
        EpgProgramme live = new EpgProgramme(RewindNowPlaying.CHANNEL_ID, "Live",
                0L, 20_000L, "sinopsis");
        EpgProgramme observedA = new EpgProgramme(RewindNowPlaying.CHANNEL_ID, "Tema A",
                2_000L, 5_000L);
        EpgProgramme observedB = new EpgProgramme(RewindNowPlaying.CHANNEL_ID, "Tema B",
                5_000L, 8_000L);

        List<EpgProgramme> merged = RewindNowPlaying.mergeWindow(
                List.of(live), List.of(observedA, observedB), 0L, 10_000L);

        assertEquals(4, merged.size());
        assertEquals("Live", merged.get(0).getTitle());
        assertEquals(0L, merged.get(0).getStartMillis());
        assertEquals(2_000L, merged.get(0).getStopMillis());
        assertEquals("sinopsis", merged.get(0).getDescription());
        assertSame(observedA, merged.get(1));
        assertSame(observedB, merged.get(2));
        assertEquals("Live", merged.get(3).getTitle());
        assertEquals(8_000L, merged.get(3).getStartMillis());
        assertEquals(20_000L, merged.get(3).getStopMillis());

        // Sin observados que solapen la ventana, la EPG queda tal cual (misma lista e identidad).
        List<EpgProgramme> epg = List.of(live);
        assertSame(epg, RewindNowPlaying.mergeWindow(epg, Collections.emptyList(), 0L, 10_000L));
        assertSame(epg, RewindNowPlaying.mergeWindow(epg, List.of(observedA), 30_000L, 40_000L));
    }

    @Test
    public void guideRowStartsAtTheObservedThemeCurrentAndKeepsTheResidualLive() {
        EpgProgramme live = new EpgProgramme(RewindNowPlaying.CHANNEL_ID, "Live", 0L, 20_000L);
        EpgProgramme themeA = new EpgProgramme(RewindNowPlaying.CHANNEL_ID, "Tema A",
                2_000L, 5_000L);
        EpgProgramme themeB = new EpgProgramme(RewindNowPlaying.CHANNEL_ID, "Tema B",
                5_000L, 8_000L);
        List<EpgProgramme> merged = RewindNowPlaying.mergeWindow(
                List.of(live), List.of(themeA, themeB), 0L, 20_000L);

        // Vigente Tema B: la tira empieza en B (horas reales) y conserva el Live residual.
        assertSame(themeB, RewindNowPlaying.findCurrentTheme(merged, 6_000L));
        List<EpgProgramme> row = RewindNowPlaying.guideRow(merged, 6_000L);
        assertEquals(2, row.size());
        assertSame(themeB, row.get(0));
        assertEquals(5_000L, row.get(0).getStartMillis());
        assertEquals(8_000L, row.get(0).getStopMillis());
        assertEquals("Live", row.get(1).getTitle());
        assertEquals(8_000L, row.get(1).getStartMillis());
        assertEquals(20_000L, row.get(1).getStopMillis());

        // Vigente Tema A: A, B y el Live residual, también con horas reales.
        List<EpgProgramme> rowA = RewindNowPlaying.guideRow(merged, 3_000L);
        assertEquals(3, rowA.size());
        assertSame(themeA, rowA.get(0));
        assertSame(themeB, rowA.get(1));
        assertEquals(8_000L, rowA.get(2).getStartMillis());

        // Sobre el Live (sin tema vigente) no se recorta nada y manda el Live de la EPG.
        assertNull(RewindNowPlaying.findCurrentTheme(merged, 1_000L));
        List<EpgProgramme> liveOnly = List.of(live);
        assertSame(liveOnly, RewindNowPlaying.guideRow(liveOnly, 1_000L));
        assertSame(merged, RewindNowPlaying.guideRow(merged, 10_000L));

        // Si el tema vigente ya es el primero de la ventana, la lista queda igual.
        List<EpgProgramme> startsAtTheme = List.of(themeA, themeB);
        assertSame(startsAtTheme, RewindNowPlaying.guideRow(startsAtTheme, 3_000L));
        assertTrue(RewindNowPlaying.isLiveBlock(live));
        assertTrue(!RewindNowPlaying.isLiveBlock(themeA));
    }

    @Test
    public void emptyOrPointlessPlaylistsHaveNoProgrammes() {
        assertTrue(RewindNowPlaying.parse(null).isEmpty());
        assertTrue(RewindNowPlaying.parse("").isEmpty());
        assertTrue(RewindNowPlaying.parse(String.join("\n",
                "#EXTM3U",
                "#EXTINF:6.000,",
                "https://example.com/senal/seg_00001.ts")).isEmpty());
        assertTrue(RewindNowPlaying.parse(String.join("\n",
                "#EXTM3U",
                "#EXT-X-PROGRAM-DATE-TIME:2026-12-11T02:00:00.000+00:00",
                "#EXTINF:4.000,",
                "https://video.rewindmusic.cl/hls/cortinas/rewind-ident-uno/gc/seg_00000.ts"))
                .isEmpty());
    }

    @Test
    public void identifiesRewindByItsStableTvgIdOnly() {
        assertTrue(RewindNowPlaying.isRewind("RewindTV.cl@SD"));
        assertTrue(!RewindNowPlaying.isRewind("RewindTV.cl@HD"));
        assertTrue(!RewindNowPlaying.isRewind((String) null));
        assertTrue(!RewindNowPlaying.isRewind((Channel) null));
        assertTrue(RewindNowPlaying.isRewind(channel("RewindTV.cl@SD")));
        assertTrue(!RewindNowPlaying.isRewind(channel("Otro.cl@SD")));
    }

    private static Channel channel(String tvgId) {
        Map<String, String> attributes = new LinkedHashMap<>();
        attributes.put("tvg-id", tvgId);
        return new Channel("RWND", URI.create(
                "https://www.rewindmusic.cl/senal/m3u/playlist.m3u8"), null, "Música", attributes);
    }

    // ---- 0.7.03: duración real (VOD) y nombre oficial (iTunes) ----

    private static final String LIVE_WINDOW = String.join("\n",
            "#EXTM3U",
            "#EXT-X-TARGETDURATION:6",
            "#EXT-X-PROGRAM-DATE-TIME:2026-12-13T18:02:37.528+00:00",
            "#EXTINF:6.000,",
            "https://video.rewindmusic.cl/hls/videos/bandalos-chinos-sin-senal/gc/seg_00010.ts",
            "#EXTINF:6.000,",
            "https://video.rewindmusic.cl/hls/videos/bandalos-chinos-sin-senal/gc/seg_00011.ts");

    @Test
    public void lastSongStartsAndEndsAtItsRealTimesWithTheVodDurations() {
        long[] durations = new long[48];
        java.util.Arrays.fill(durations, 6_000L);
        durations[47] = 720L; // 47 × 6 s + 0,72 s = 282,72 s
        RewindNowPlaying.Video video = new RewindNowPlaying.Video(durations, "Bandalos Chinos – Sin Señal");
        List<EpgProgramme> programmes = RewindNowPlaying.parse(LIVE_WINDOW,
                slug -> "bandalos-chinos-sin-senal".equals(slug) ? video : null);

        assertEquals(1, programmes.size());
        EpgProgramme song = programmes.get(0);
        long firstSeen = epoch("2026-12-13T18:02:37.528+00:00");
        assertEquals("Bandalos Chinos – Sin Señal", song.getTitle());
        assertEquals(firstSeen - 60_000L, song.getStartMillis()); // seg_00010: 10 × 6 s antes
        assertEquals(firstSeen - 60_000L + 282_720L, song.getStopMillis());
    }

    @Test
    public void withoutVideoDataTheSlugNameAndTheDownloadedWindowStay() {
        List<EpgProgramme> programmes = RewindNowPlaying.parse(LIVE_WINDOW, slug -> null);
        long firstSeen = epoch("2026-12-13T18:02:37.528+00:00");
        assertEquals("Bandalos Chinos Sin Senal", programmes.get(0).getTitle());
        assertEquals(firstSeen, programmes.get(0).getStartMillis());
        assertEquals(firstSeen + 12_000L, programmes.get(0).getStopMillis());
    }

    @Test
    public void vodUrlsAndSegmentNumbersComeFromTheLiveSegments() {
        Map<String, String> urls = RewindNowPlaying.vodPlaylistUrls(LIVE_WINDOW
                + "\nhttps://video.rewindmusic.cl/hls/cortinas/rewind-ident-02/seg_00000.ts");
        assertEquals(1, urls.size());
        assertEquals("https://video.rewindmusic.cl/hls/videos/bandalos-chinos-sin-senal/gc/index.m3u8",
                urls.get("bandalos-chinos-sin-senal"));
        assertEquals(17, RewindNowPlaying.segmentIndex(".../gc/seg_00017.ts?x=1"));
        assertEquals(-1, RewindNowPlaying.segmentIndex(".../gc/index.m3u8"));
    }

    @Test
    public void vodDurationsNeedACompletePlaylist() {
        long[] durations = RewindNowPlaying.parseVodSegmentDurations(String.join("\n",
                "#EXTM3U", "#EXT-X-PLAYLIST-TYPE:VOD", "#EXTINF:6.000000,", "seg_00000.ts",
                "#EXTINF:4.720000,", "seg_00001.ts", "#EXT-X-ENDLIST"));
        assertEquals(2, durations.length);
        assertEquals(10_720L, new RewindNowPlaying.Video(durations, null).totalMs());
        assertNull(RewindNowPlaying.parseVodSegmentDurations("#EXTM3U\n#EXTINF:6,\nseg_00000.ts"));
    }

    private static String itunes(String... artistAndTrack) throws Exception {
        org.json.JSONArray results = new org.json.JSONArray();
        for (int i = 0; i < artistAndTrack.length; i += 2) {
            results.put(new org.json.JSONObject().put("artistName", artistAndTrack[i])
                    .put("trackName", artistAndTrack[i + 1]));
        }
        return new org.json.JSONObject().put("results", results).toString();
    }

    @Test
    public void officialNameOnlyWithAnExactMatch() throws Exception {
        assertEquals("Bandalos Chinos – Sin Señal", RewindNowPlaying.titleFromItunesJson(
                "bandalos-chinos-sin-senal",
                itunes("Bandalos Chinos", "Una Señal", "Bandalos Chinos", "Sin Señal")));
        // Mismo artista con otro orden o con «&»: vale, prefiriendo el orden del slug.
        assertEquals("Pete Yorn & Scarlett Johansson – Bad Dreams", RewindNowPlaying.titleFromItunesJson(
                "pete-yorn-scarlett-johansson-bad-dreams",
                itunes("Scarlett Johansson & Pete Yorn", "Bad Dreams",
                        "Pete Yorn & Scarlett Johansson", "Bad Dreams (Feed Me Remix)",
                        "Pete Yorn & Scarlett Johansson", "Bad Dreams")));
        assertEquals("Gloria Estefan – Don't Wanna Lose You", RewindNowPlaying.titleFromItunesJson(
                "gloria-estefan-don-t-wanna-lose-you",
                itunes("Gloria Estefan", "Don't Wanna Lose You")));
        // Un remix, otro artista o un JSON raro no se usan.
        assertEquals("", RewindNowPlaying.titleFromItunesJson("adele-easy-on-me",
                itunes("Adele", "Easy On Me (Live)", "Kelly Clarkson", "Easy On Me")));
        assertEquals("", RewindNowPlaying.titleFromItunesJson("adele-easy-on-me", "no es json"));
        assertEquals("bandalos+chinos+sin+senal", RewindNowPlaying.itunesTerm("bandalos-chinos-sin-senal"));
    }

    @Test
    public void viewerDelayIsWhatTheWindowLacksPlusThreeSegments() {
        long edge = epoch("2026-12-13T18:02:37.528+00:00") + 12_000L;
        assertEquals(18_000L, RewindNowPlaying.viewerDelayMs(LIVE_WINDOW, edge));
        assertEquals(28_000L, RewindNowPlaying.viewerDelayMs(LIVE_WINDOW, edge + 10_000L));
        assertEquals(18_000L, RewindNowPlaying.viewerDelayMs(LIVE_WINDOW, edge - 5_000L));
        assertEquals(0L, RewindNowPlaying.viewerDelayMs("#EXTM3U", edge));
        List<EpgProgramme> moved = RewindNowPlaying.shifted(RewindNowPlaying.parse(LIVE_WINDOW), 18_000L);
        assertEquals(epoch("2026-12-13T18:02:37.528+00:00") + 18_000L, moved.get(0).getStartMillis());
    }
}
