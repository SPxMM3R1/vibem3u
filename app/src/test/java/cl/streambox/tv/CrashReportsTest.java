package cl.streambox.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public final class CrashReportsTest {
    @Rule
    public final TemporaryFolder temporaryFolder = new TemporaryFolder();

    @Test
    public void sanitizeReplacesUrlsSecretsAuthorizationAndIps() {
        String clean = CrashReports.sanitize(
                "fallo en https://tv.example.com/lista.m3u?token=abc123 y http://10.0.0.9/a.m3u\n"
                        + "token=abc123 key=clave1 auth=secreto1 sig=firmada1\n"
                        + "Authorization: Bearer secreto123\n"
                        + "desde 192.168.1.20 puerto 999.999.999.999 versión 1.2.3");

        assertTrue(clean.contains("<url>"));
        assertTrue(clean.contains("token=<oculto>"));
        assertTrue(clean.contains("key=<oculto>"));
        assertTrue(clean.contains("auth=<oculto>"));
        assertTrue(clean.contains("sig=<oculto>"));
        assertTrue(clean.contains("Authorization: <oculto>"));
        assertTrue(clean.contains("<ip>"));
        assertFalse(clean.contains("tv.example.com"));
        assertFalse(clean.contains("abc123"));
        assertFalse(clean.contains("clave1"));
        assertFalse(clean.contains("secreto1"));
        assertFalse(clean.contains("firmada1"));
        assertFalse(clean.contains("secreto123"));
        assertFalse(clean.contains("192.168.1.20"));
        assertFalse(clean.contains("10.0.0.9"));
        // No es una IPv4: el texto queda tal cual.
        assertTrue(clean.contains("999.999.999.999"));
        assertTrue(clean.contains("1.2.3"));
        assertEquals("", CrashReports.sanitize(null));
        assertEquals("", CrashReports.sanitize(""));
    }

    @Test
    public void signatureIgnoresMessageButNotAppFrames() {
        StackTraceElement[] frames = {
            new StackTraceElement("okhttp3.OkHttpClient", "execute", null, 10),
            new StackTraceElement("cl.streambox.tv.MainActivity", "onCreate", "MainActivity.java", 42),
            new StackTraceElement("cl.streambox.tv.MainActivity", "loadGuide", "MainActivity.java", 77)
        };
        Throwable first = withFrames(new IllegalStateException("mensaje uno"), frames);
        Throwable sameWithOtherMessage = withFrames(
                new IllegalStateException("otro mensaje https://tv.example.com/x"), frames);
        Throwable otherFrame = withFrames(new IllegalStateException("mensaje uno"), new StackTraceElement[]{
            frames[0],
            new StackTraceElement("cl.streambox.tv.MainActivity", "onCreate", "MainActivity.java", 43),
            frames[2]
        });
        Throwable otherNonAppFrame = withFrames(new IllegalStateException("mensaje uno"), new StackTraceElement[]{
            new StackTraceElement("okhttp3.OkHttpClient", "newCall", null, 99),
            frames[1], frames[2]
        });

        assertEquals(64, CrashReports.signature(first).length());
        assertEquals(CrashReports.signature(first), CrashReports.signature(sameWithOtherMessage));
        assertEquals(CrashReports.signature(first), CrashReports.signature(otherNonAppFrame));
        assertFalse(CrashReports.signature(first).equals(CrashReports.signature(otherFrame)));

        StackTraceElement[] six = new StackTraceElement[6];
        for (int i = 0; i < six.length; i++) {
            six[i] = new StackTraceElement(
                    "cl.streambox.tv.MainActivity", "m" + i, "MainActivity.java", 100 + i);
        }
        StackTraceElement[] sixChangedLast = six.clone();
        sixChangedLast[5] = new StackTraceElement(
                "cl.streambox.tv.MainActivity", "m5", "MainActivity.java", 999);
        assertEquals(
                CrashReports.signature("java.lang.RuntimeException", six),
                CrashReports.signature("java.lang.RuntimeException", sixChangedLast));
    }

    @Test
    public void titleNamesExceptionAndFirstAppFrame() {
        Throwable error = withFrames(new IllegalStateException("boom"), new StackTraceElement[]{
            new StackTraceElement("okhttp3.OkHttpClient", "execute", null, 10),
            new StackTraceElement("cl.streambox.tv.MainActivity", "onCreate", "MainActivity.java", 42)
        });

        assertEquals("Cierre de la app: IllegalStateException en "
                + "cl.streambox.tv.MainActivity.onCreate:42", CrashReports.title(error));
        String main = "\"main\" prio=5\n"
                + "  at cl.streambox.tv.MainActivity.onCreate(MainActivity.java:42)\n";
        assertEquals("Cierre de la app: ANR en "
                + "cl.streambox.tv.MainActivity.onCreate(MainActivity.java:42)",
                CrashReports.exitTitle(CrashReports.REASON_ANR, main));
        assertEquals("Cierre de la app: CRASH_NATIVE",
                CrashReports.exitTitle(CrashReports.REASON_CRASH_NATIVE, ""));
    }

    @Test
    public void reportCarriesHeaderAndStaysWithinTwelveKb() {
        StringBuilder huge = new StringBuilder();
        for (int i = 0; i < 5000; i++) {
            huge.append("áhttps://tv.example.com/?token=abc123 192.168.1.20 ");
        }
        Throwable error = withFrames(new RuntimeException(huge.toString()), new StackTraceElement[]{
            new StackTraceElement("cl.streambox.tv.MainActivity", "onCreate", "MainActivity.java", 42)
        });

        String report = CrashReports.buildReport("0.7.6", 315, "release", "Hisense", "SmartTV 4K",
                31, 1_700_000_000_000L, "main", error);

        assertTrue(report.getBytes(StandardCharsets.UTF_8).length <= CrashReports.MAX_REPORT_BYTES);
        assertTrue(report.startsWith("VibeM3U 0.7.6 (315) release\n"));
        assertTrue(report.contains("fabricante=Hisense\n"));
        assertTrue(report.contains("modelo=SmartTV 4K\n"));
        assertTrue(report.contains("sdk=31\n"));
        assertTrue(report.contains("hora=1700000000000\n"));
        assertTrue(report.contains("hilo=main\n"));
        assertTrue(report.contains("cl.streambox.tv.MainActivity.onCreate"));
        assertFalse(report.contains("tv.example.com"));
        assertFalse(report.contains("abc123"));
        assertFalse(report.contains("192.168.1.20"));
    }

    @Test
    public void limitBytesNeverSplitsMultibyteCharacters() {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < 10_000; i++) text.append('á');

        String limited = CrashReports.limitBytes(text.toString(), CrashReports.MAX_REPORT_BYTES);

        assertEquals(CrashReports.MAX_REPORT_BYTES,
                limited.getBytes(StandardCharsets.UTF_8).length);
    }

    @Test
    public void pendingKeepsNewestThreeAndSanitizes() throws Exception {
        File crashDir = new File(temporaryFolder.newFolder(), "crash");

        CrashReports.writePending(crashDir, "uno token=secreto1", 1_000L);
        CrashReports.writePending(crashDir, "dos https://tv.example.com/x", 2_000L);
        CrashReports.writePending(crashDir, "tres 192.168.1.20", 3_000L);
        File newest = CrashReports.writePending(crashDir, "cuatro", 4_000L);

        List<File> pending = CrashReports.listPending(crashDir);
        assertEquals(CrashReports.MAX_PENDING, pending.size());
        assertEquals(2_000L, CrashReports.pendingMillis(pending.get(0)));
        assertEquals(3_000L, CrashReports.pendingMillis(pending.get(1)));
        assertEquals(4_000L, CrashReports.pendingMillis(pending.get(2)));
        assertEquals(newest, pending.get(2));
        assertFalse(new File(crashDir, "pending-1000.txt").exists());
        assertEquals("dos <url>", read(pending.get(0)));
        assertEquals("tres <ip>", read(pending.get(1)));

        StringBuilder huge = new StringBuilder();
        for (int i = 0; i < 9000; i++) huge.append('x');
        File oversized = CrashReports.writePending(crashDir, huge.toString(), 5_000L);
        assertTrue(Files.size(oversized.toPath()) <= CrashReports.MAX_REPORT_BYTES);
        assertEquals(CrashReports.MAX_PENDING, CrashReports.listPending(crashDir).size());
    }

    @Test
    public void pendingWithSameMillisDoesNotOverwrite() throws Exception {
        File crashDir = new File(temporaryFolder.newFolder(), "crash");

        CrashReports.writePending(crashDir, "primero", 1_000L);
        CrashReports.writePending(crashDir, "segundo", 1_000L);

        List<File> pending = CrashReports.listPending(crashDir);
        assertEquals(2, pending.size());
        assertEquals("primero", read(pending.get(0)));
        assertEquals("segundo", read(pending.get(1)));
    }

    @Test
    public void nearbyPendingUsesTenSecondWindow() throws Exception {
        File crashDir = new File(temporaryFolder.newFolder(), "crash");
        CrashReports.writePending(crashDir, "uno", 100_000L);
        Files.write(new File(crashDir, "otra.txt").toPath(), "x".getBytes(StandardCharsets.UTF_8));
        Files.write(new File(crashDir, "pending-abc.txt").toPath(),
                "x".getBytes(StandardCharsets.UTF_8));

        assertEquals(1, CrashReports.listPending(crashDir).size());
        assertTrue(CrashReports.hasNearbyPending(crashDir, 100_000L));
        assertTrue(CrashReports.hasNearbyPending(crashDir, 110_000L));
        assertTrue(CrashReports.hasNearbyPending(crashDir, 90_000L));
        assertFalse(CrashReports.hasNearbyPending(crashDir, 110_001L));
        assertFalse(CrashReports.hasNearbyPending(crashDir, 89_999L));
    }

    @Test
    public void anrTraceKeepsOnlyMainSectionSanitizedAndCapped() throws Exception {
        String trace = "----- pid 1 -----\n"
                + "\"Signal Catcher\" daemon prio=5\n"
                + "  at com.otro.Hilo.run(Hilo.java:1)\n"
                + "\n"
                + "\"main\" prio=5 tid=1 Native\n"
                + "  at cl.streambox.tv.MainActivity.onCreate(MainActivity.java:42)\n"
                + "  at https://tv.example.com/x 192.168.1.20 token=abc123\n"
                + "\"otro\" prio=5\n"
                + "  at com.otro.Despues.run(Despues.java:2)\n";

        String main = CrashReports.readMainSection(
                new ByteArrayInputStream(trace.getBytes(StandardCharsets.UTF_8)),
                CrashReports.MAX_ANR_RAW_BYTES);

        assertTrue(main.startsWith("\"main\""));
        assertTrue(main.contains("cl.streambox.tv.MainActivity.onCreate"));
        assertFalse(main.contains("Signal Catcher"));
        assertFalse(main.contains("com.otro"));
        assertFalse(main.contains("tv.example.com"));
        assertFalse(main.contains("192.168.1.20"));
        assertFalse(main.contains("abc123"));
        assertEquals("", CrashReports.extractMainThreadSection("sin traza de main\n"));
        assertEquals("", CrashReports.readMainSection(null, 10));

        StringBuilder hugeMain = new StringBuilder("\"main\"\n");
        for (int i = 0; i < 9000; i++) hugeMain.append('á');
        String capped = CrashReports.readMainSection(new ByteArrayInputStream(
                hugeMain.toString().getBytes(StandardCharsets.UTF_8)),
                CrashReports.MAX_ANR_RAW_BYTES);
        assertTrue(capped.getBytes(StandardCharsets.UTF_8).length
                <= CrashReports.MAX_ANR_TRACE_BYTES);
    }

    @Test
    public void trackedExitReasonsAreAnrNativeCrashAndJavaCrash() {
        assertTrue(CrashReports.isTrackedExitReason(CrashReports.REASON_ANR));
        assertTrue(CrashReports.isTrackedExitReason(CrashReports.REASON_CRASH_NATIVE));
        assertTrue(CrashReports.isTrackedExitReason(CrashReports.REASON_CRASH));
        assertEquals("ANR", CrashReports.reasonLabel(CrashReports.REASON_ANR));
        assertEquals("CRASH_NATIVE", CrashReports.reasonLabel(CrashReports.REASON_CRASH_NATIVE));
        assertEquals("CRASH", CrashReports.reasonLabel(CrashReports.REASON_CRASH));
        assertFalse(CrashReports.isTrackedExitReason(1));
        assertFalse(CrashReports.isTrackedExitReason(0));
    }

    @Test
    public void titleAndSignatureFromSavedReportMatchTheThrowable() {
        StackTraceElement[] frames = {
            new StackTraceElement("okhttp3.OkHttpClient", "execute", null, 10),
            new StackTraceElement("cl.streambox.tv.MainActivity", "onCreate", "MainActivity.java", 42),
            new StackTraceElement("cl.streambox.tv.MainActivity", "loadGuide", "MainActivity.java", 77)
        };
        Throwable error = withFrames(new IllegalStateException("mensaje uno"), frames);
        Throwable sameWithOtherMessage = withFrames(
                new IllegalStateException("otro mensaje https://tv.example.com/x"), frames);
        String report = CrashReports.buildReport("0.7.6", 315, "release", "Hisense", "SmartTV 4K",
                31, 1_700_000_000_000L, "main", error);
        String sameReport = CrashReports.buildReport("0.7.6", 315, "release", "Hisense",
                "SmartTV 4K", 31, 1_700_000_000_000L, "main", sameWithOtherMessage);

        assertEquals(CrashReports.title(error), CrashReports.titleFromReport(report));
        assertEquals(CrashReports.signature(error), CrashReports.signatureFromReport(report));
        assertEquals(CrashReports.signature(error), CrashReports.signatureFromReport(sameReport));
        assertEquals("Cierre de la app: sin excepción en sin marco",
                CrashReports.titleFromReport(null));
        assertEquals(CrashReports.signature((Throwable) null),
                CrashReports.signatureFromReport(""));
    }

    @Test
    public void titleAndSignatureFromSavedAnrReport() {
        String main = "\"main\" prio=5\n"
                + "  at cl.streambox.tv.MainActivity.onCreate(MainActivity.java:42)\n"
                + "  at cl.streambox.tv.MainActivity.loadGuide(MainActivity.java:77)\n";
        String report = CrashReports.buildExitReport("0.7.6", 315, "release", "Hisense",
                "SmartTV 4K", 31, 1_700_000_000_000L, CrashReports.REASON_ANR, 0, "Application Not Responding", main);
        String otherMain = main.replace("onCreate(MainActivity.java:42)",
                "onCreate(MainActivity.java:43)");
        String otherReport = CrashReports.buildExitReport("0.7.6", 315, "release", "Hisense",
                "SmartTV 4K", 31, 1_700_000_000_000L, CrashReports.REASON_ANR, 0,
                "Application Not Responding", otherMain);

        assertEquals(CrashReports.exitTitle(CrashReports.REASON_ANR, main),
                CrashReports.titleFromReport(report));
        assertFalse(CrashReports.signatureFromReport(report)
                .equals(CrashReports.signatureFromReport(otherReport)));

        String nativeReport = CrashReports.buildExitReport("0.7.6", 315, "release", "Hisense",
                "SmartTV 4K", 31, 1_700_000_000_000L, CrashReports.REASON_CRASH_NATIVE, 0, "", "");
        assertEquals("Cierre de la app: CRASH_NATIVE", CrashReports.titleFromReport(nativeReport));
    }

    @Test
    public void sameSignatureIsNotResentWithinSevenDays() {
        long now = 1_700_000_000_000L;
        long window = CrashReports.SIGNATURE_WINDOW_MS;
        Map<String, Long> sent = new HashMap<>();
        sent.put("firma-uno", now - window + 1L);

        assertTrue(CrashReports.hasSentSignatureWithin(sent, "firma-uno", now));
        assertFalse(CrashReports.hasSentSignatureWithin(sent, "otra-firma", now));
        assertFalse(CrashReports.hasSentSignatureWithin(null, "firma-uno", now));
        assertFalse(CrashReports.hasSentSignatureWithin(sent, null, now));

        sent.put("firma-uno", now - window);
        assertFalse("A los 7 días exactos ya se puede enviar de nuevo.",
                CrashReports.hasSentSignatureWithin(sent, "firma-uno", now));
    }

    @Test
    public void dailyLimitCountsOnlyTheLastDay() {
        long now = 1_700_000_000_000L;
        long day = CrashReports.DAY_MS;

        assertTrue(CrashReports.dailyLimitReached(
                Arrays.asList(now - 1_000L, now - 2_000L, now - 3_000L), now));
        assertFalse(CrashReports.dailyLimitReached(
                Arrays.asList(now - 1_000L, now - 2_000L), now));
        // Uno de hace exactamente 24 h ya no cuenta.
        assertFalse(CrashReports.dailyLimitReached(
                Arrays.asList(now - day, now - 1_000L, now - 2_000L), now));
        assertFalse(CrashReports.dailyLimitReached(
                Arrays.asList(now - day - 1L, now - day - 2L, now - day - 3L), now));
        assertFalse(CrashReports.dailyLimitReached(Collections.<Long>emptyList(), now));
        assertFalse(CrashReports.dailyLimitReached(null, now));
        assertEquals(CrashReports.MAX_ISSUES_PER_DAY, 3);
    }

    @Test
    public void filesAreDiscardedAfterFiveSendFailures() {
        assertFalse(CrashReports.shouldDiscardAfterFailures(0));
        assertFalse(CrashReports.shouldDiscardAfterFailures(4));
        assertTrue(CrashReports.shouldDiscardAfterFailures(5));
        assertTrue(CrashReports.shouldDiscardAfterFailures(6));
        assertEquals(CrashReports.MAX_SEND_FAILURES, 5);
    }

    @Test
    public void issueBodyCarriesSanitizedReportAndFooter() {
        String report = "fallo https://tv.example.com/lista.m3u?token=abc123 desde 192.168.1.20 token=xyz789\n"
                + "```\n";

        String body = CrashReports.issueBody(report, "0.7.6");

        assertTrue(body.startsWith("```\n"));
        assertTrue(body.contains("<url>"));
        assertTrue(body.contains("token=<oculto>"));
        assertTrue(body.contains("<ip>"));
        assertFalse(body.contains("tv.example.com"));
        assertFalse(body.contains("abc123"));
        assertFalse(body.contains("xyz789"));
        assertFalse(body.contains("192.168.1.20"));
        assertTrue(body.contains("\n```\n\nEnviado automáticamente por VibeM3U 0.7.6.\n"));
        assertTrue(body.endsWith("Enviado automáticamente por VibeM3U 0.7.6.\n"));
        assertTrue(CrashReports.issueBody(null, "0.7.6")
                .endsWith("Enviado automáticamente por VibeM3U 0.7.6.\n"));
    }

    @Test
    public void readReportStaysWithinTheCap() throws Exception {
        File crashDir = new File(temporaryFolder.newFolder(), "crash");
        StringBuilder huge = new StringBuilder();
        for (int i = 0; i < 9000; i++) huge.append('x');
        File file = CrashReports.writePending(crashDir, huge.toString(), 1_000L);

        String read = CrashReports.readReport(file);

        assertTrue(read.getBytes(StandardCharsets.UTF_8).length <= CrashReports.MAX_REPORT_BYTES);
        assertEquals(CrashReports.SEND_DELAY_MS, 20_000L);
    }

    private static Throwable withFrames(Throwable throwable, StackTraceElement[] frames) {
        throwable.setStackTrace(frames);
        return throwable;
    }

    private static String read(File file) throws Exception {
        return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
    }
}
