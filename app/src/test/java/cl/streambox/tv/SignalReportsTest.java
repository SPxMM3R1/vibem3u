package cl.streambox.tv;

import org.json.JSONObject;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.TimeZone;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/** Informe de señales de la TV (0.7.04). */
public final class SignalReportsTest {
    private static final String URL = "http://181.78.8.199:8000/play/a08a/index.m3u8";

    @Rule public TemporaryFolder folder = new TemporaryFolder();

    private final AtomicLong clock = new AtomicLong();
    private final List<PlaybackStartupMetrics.Sample> finished = new ArrayList<>();

    private PlaybackStartupMetrics metrics() {
        PlaybackStartupMetrics metrics = new PlaybackStartupMetrics(clock::get);
        metrics.setFinishedListener(finished::add);
        return metrics;
    }

    private PlaybackStartupMetrics.Sample opened(String url, long ms, boolean rebuffer) {
        PlaybackStartupMetrics metrics = metrics();
        long id = metrics.begin("direct", PlaybackStartupMetrics.Reason.CHANNEL);
        metrics.source(id, url);
        clock.addAndGet(ms * 1_000_000L);
        metrics.firstFrame(id);
        if (rebuffer) {
            metrics.buffering(id, true);
            metrics.buffering(id, false);
        }
        metrics.finish();
        return finished.get(finished.size() - 1);
    }

    private PlaybackStartupMetrics.Sample failed(String url) {
        PlaybackStartupMetrics metrics = metrics();
        long id = metrics.begin("direct", PlaybackStartupMetrics.Reason.FALLBACK);
        metrics.source(id, url);
        metrics.failed(id);
        metrics.finish();
        return finished.get(finished.size() - 1);
    }

    private PlaybackStartupMetrics.Sample openedPlayed(String url, long playedMs, boolean rebuffer) {
        PlaybackStartupMetrics metrics = metrics();
        long id = metrics.begin("direct", PlaybackStartupMetrics.Reason.CHANNEL);
        metrics.source(id, url);
        clock.addAndGet(2_000 * 1_000_000L);
        metrics.firstFrame(id);
        metrics.playing(id, true);
        if (rebuffer) {
            metrics.buffering(id, true);
            metrics.buffering(id, false);
        }
        clock.addAndGet(playedMs * 1_000_000L);
        metrics.playing(id, false);
        metrics.finish();
        return finished.get(finished.size() - 1);
    }

    private JSONObject uploadedEntry(SignalReports reports, String day) throws Exception {
        File stored = new File(reports.directory(), day + ".json");
        String document = SignalReports.uploadDocument(
                new String(Files.readAllBytes(stored.toPath()), StandardCharsets.UTF_8), "0.7.04");
        return new JSONObject(document).getJSONObject("senales").getJSONObject(URL);
    }

    @Test
    public void onlyPublicUrlsWithoutTokensAreReported() {
        assertEquals(URL, SignalReports.reportableUrl(URL));
        assertNull(SignalReports.reportableUrl("https://x.cfd/m3u/a/live.m3u8?ft=abc"));
        assertNull(SignalReports.reportableUrl("http://1.2.3.4/sunshine/x/index.m3u8"));
        assertNull(SignalReports.reportableUrl("tvvoo://channel/spain"));
        assertNull(SignalReports.reportableUrl("http://127.0.0.1:8080/x.m3u8"));
        assertNull(SignalReports.reportableUrl("http://192.168.1.10/x.m3u8"));
        assertNull(SignalReports.reportableUrl(null));
    }

    @Test
    public void finishedAttemptsAddUpPerDayAndUrl() throws Exception {
        SignalReports reports = new SignalReports(folder.getRoot());
        reports.record(opened(URL, 2000, true), "2026-12-13");
        reports.record(opened(URL, 4000, false), "2026-12-13");
        reports.record(failed(URL), "2026-12-13");
        // Zapeo antes de la imagen: ni abre ni falla.
        PlaybackStartupMetrics metrics = metrics();
        long id = metrics.begin("direct", PlaybackStartupMetrics.Reason.CHANNEL);
        metrics.source(id, URL);
        metrics.finish();
        reports.record(finished.get(finished.size() - 1), "2026-12-13");

        File stored = new File(reports.directory(), "2026-12-13.json");
        String document = SignalReports.uploadDocument(
                new String(Files.readAllBytes(stored.toPath()), StandardCharsets.UTF_8), "0.7.04");
        JSONObject entry = new JSONObject(document).getJSONObject("senales").getJSONObject(URL);
        assertEquals(2, entry.getInt("abre"));
        assertEquals(1, entry.getInt("falla"));
        assertEquals(3000, entry.getLong("ms"));
        assertEquals(1, entry.getInt("cortes"));
        assertEquals("2026-12-13", new JSONObject(document).getString("fecha"));
        assertFalse(document.contains("ms_total"));
    }

    @Test
    public void watchedSecondsAndOneCutAreReported() throws Exception {
        SignalReports reports = new SignalReports(folder.getRoot());
        reports.record(openedPlayed(URL, 600_000, true), "2026-12-13");
        JSONObject entry = uploadedEntry(reports, "2026-12-13");
        assertEquals(600, entry.getLong("visto"));
        assertEquals(1, entry.getInt("cortes"));
    }

    @Test
    public void twoAttemptsOnTheSameDayAddUpWatchedSeconds() throws Exception {
        SignalReports reports = new SignalReports(folder.getRoot());
        reports.record(openedPlayed(URL, 600_000, false), "2026-12-13");
        reports.record(openedPlayed(URL, 300_000, false), "2026-12-13");
        JSONObject entry = uploadedEntry(reports, "2026-12-13");
        assertEquals(900, entry.getLong("visto"));
        assertEquals(2, entry.getInt("abre"));
    }

    @Test
    public void neverOpenedDoesNotAddWatchedSeconds() throws Exception {
        SignalReports reports = new SignalReports(folder.getRoot());
        reports.record(openedPlayed(URL, 600_000, false), "2026-12-13");
        // Playing antes del primer cuadro no cuenta y fallar no suma visto.
        PlaybackStartupMetrics metrics = metrics();
        long id = metrics.begin("direct", PlaybackStartupMetrics.Reason.FALLBACK);
        metrics.source(id, URL);
        metrics.playing(id, true);
        clock.addAndGet(300_000 * 1_000_000L);
        metrics.playing(id, false);
        metrics.failed(id);
        metrics.finish();
        PlaybackStartupMetrics.Sample failedSample = finished.get(finished.size() - 1);
        assertEquals(0, failedSample.playedMs);
        reports.record(failedSample, "2026-12-13");
        JSONObject entry = uploadedEntry(reports, "2026-12-13");
        assertEquals(600, entry.getLong("visto"));
        assertEquals(1, entry.getInt("abre"));
        assertEquals(1, entry.getInt("falla"));
    }

    @Test
    public void playingBeforeFirstFrameCountsFromFirstFrame() throws Exception {
        SignalReports reports = new SignalReports(folder.getRoot());
        PlaybackStartupMetrics metrics = metrics();
        long id = metrics.begin("direct", PlaybackStartupMetrics.Reason.CHANNEL);
        metrics.source(id, URL);
        // ExoPlayer suele avisar isPlaying antes que onRenderedFirstFrame.
        metrics.playing(id, true);
        clock.addAndGet(2_000 * 1_000_000L);
        metrics.firstFrame(id);
        clock.addAndGet(600_000 * 1_000_000L);
        metrics.playing(id, false);
        metrics.finish();
        reports.record(finished.get(finished.size() - 1), "2026-12-13");
        JSONObject entry = uploadedEntry(reports, "2026-12-13");
        assertEquals(600, entry.getLong("visto"));
    }

    @Test
    public void sampleWhileStillPlayingCountsTheCurrentSegment() throws Exception {
        SignalReports reports = new SignalReports(folder.getRoot());
        PlaybackStartupMetrics metrics = metrics();
        long id = metrics.begin("direct", PlaybackStartupMetrics.Reason.CHANNEL);
        metrics.source(id, URL);
        clock.addAndGet(2_000 * 1_000_000L);
        metrics.firstFrame(id);
        metrics.playing(id, true);
        clock.addAndGet(600_000 * 1_000_000L);
        PlaybackStartupMetrics.Sample playing = metrics.snapshot();
        assertEquals(600_000, playing.playedMs);
        reports.record(playing, "2026-12-13");
        metrics.playing(id, false);
        JSONObject entry = uploadedEntry(reports, "2026-12-13");
        assertEquals(600, entry.getLong("visto"));
    }

    @Test
    public void onlyClosedDaysWithinAWeekAreSent() throws Exception {
        SignalReports reports = new SignalReports(folder.getRoot());
        for (String day : new String[] {"2026-12-01", "2026-12-10", "2026-12-12", "2026-12-13"}) {
            reports.record(opened(URL, 1000, false), day);
        }
        List<File> closed = reports.closedDays("2026-12-13");
        assertEquals(2, closed.size());
        assertEquals("2026-12-10.json", closed.get(0).getName());
        assertEquals("2026-12-12.json", closed.get(1).getName());
        assertFalse(new File(reports.directory(), "2026-12-01.json").exists());
        assertTrue(new File(reports.directory(), "2026-12-13.json").exists());
    }

    @Test
    public void namesAndDaysAreStable() {
        assertTrue(SignalReportSender.fileName(new java.security.SecureRandom()).matches("[0-9a-f]{24}\\.json"));
        assertEquals("2026-12-13", SignalReports.day(1_797_200_000_000L, TimeZone.getTimeZone("America/Santiago")));
        assertEquals(3, SignalReports.daysBetween("2026-12-10", "2026-12-13"));
    }

    @Test
    public void reportIsEncryptedWithTheListKey() throws Exception {
        java.security.KeyPairGenerator generator = java.security.KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        java.security.KeyPair pair = generator.generateKeyPair();
        String encrypted = TvReportCrypto.encrypt("{\"senales\":{\"" + URL + "\":1}}", pair.getPublic());
        JSONObject document = new JSONObject(encrypted);
        assertEquals("RSA-OAEP-256+A256GCM", document.getString("alg"));
        assertFalse(encrypted.contains("181.78.8.199"));
        javax.crypto.Cipher rsa = javax.crypto.Cipher.getInstance("RSA/ECB/OAEPPadding");
        rsa.init(javax.crypto.Cipher.DECRYPT_MODE, pair.getPrivate(), TvReportCrypto.oaep());
        byte[] key = rsa.doFinal(java.util.Base64.getDecoder().decode(document.getString("key")));
        javax.crypto.Cipher aes = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding");
        aes.init(javax.crypto.Cipher.DECRYPT_MODE, new javax.crypto.spec.SecretKeySpec(key, "AES"),
                new javax.crypto.spec.GCMParameterSpec(128, java.util.Base64.getDecoder().decode(document.getString("iv"))));
        String plain = new String(aes.doFinal(java.util.Base64.getDecoder().decode(document.getString("data"))),
                StandardCharsets.UTF_8);
        assertTrue(plain.contains(URL));
        // La llave de la app es la RSA 3072 de Lista M3U.
        assertEquals(3072, ((java.security.interfaces.RSAPublicKey) TvReportCrypto.publicKey(TvReportCrypto.PUBLIC_KEY))
                .getModulus().bitLength());
        // Muestra para comprobar con Python que Lista M3U la descifra.
        java.nio.file.Files.write(new File(System.getProperty("java.io.tmpdir"), "vibem3u-tv-report-sample.json").toPath(),
                TvReportCrypto.encrypt("{\"fecha\":\"2026-12-13\",\"senales\":{}}").getBytes(StandardCharsets.UTF_8));
    }
}
