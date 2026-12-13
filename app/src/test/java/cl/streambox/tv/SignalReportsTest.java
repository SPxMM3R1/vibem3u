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
        assertEquals("2026-12-13-00abcd.json", SignalReportSender.fileName("2026-12-13", 0xabcd));
        assertEquals("2026-12-13", SignalReports.day(1_797_200_000_000L, TimeZone.getTimeZone("America/Santiago")));
        assertEquals(3, SignalReports.daysBetween("2026-12-10", "2026-12-13"));
    }
}
