package cl.streambox.tv;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public final class UpdateRepositoryTest {
    @Rule
    public final TemporaryFolder temporaryFolder = new TemporaryFolder();

    @Test
    public void detectsNewerSemanticVersions() {
        assertTrue(UpdateRepository.isNewerVersion("0.3.1", "0.3.0"));
        assertTrue(UpdateRepository.isNewerVersion("v1.0.0", "0.9.9"));
        assertTrue(UpdateRepository.isNewerVersion("0.10.0", "0.9.9"));
    }

    @Test
    public void rejectsEqualOrOlderVersions() {
        assertFalse(UpdateRepository.isNewerVersion("v0.3.0", "0.3.0"));
        assertFalse(UpdateRepository.isNewerVersion("0.2.9", "0.3.0"));
        assertFalse(UpdateRepository.isNewerVersion("0.3", "0.3.0"));
    }

    @Test
    public void cachedApkUsesTheCanonicalReleaseAsset() {
        UpdateInfo update = UpdateInfo.fromCachedApk("0.4.73");

        assertEquals("v0.4.73", update.getTagName());
        assertEquals("0.4.73", update.getVersionName());
        assertEquals(
                "https://github.com/SPxMM3R1/vibem3u/releases/download/"
                        + "v0.4.73/VibeM3U-v0.4.73.apk",
                update.getDownloadUri().toString()
        );
    }

    @Test
    public void noDowngradeRuleAfterTheRenumberingBridge() {
        // 0.6.2 aceptaba 0.5.33+ para volver a la línea 0.5; 0.5.33 ya no lo hace.
        assertFalse(UpdateRepository.isNewerVersion("0.5.34", "0.6.2"));
        assertTrue(UpdateRepository.isNewerVersion("0.5.34", "0.5.33"));
    }

    @Test
    public void bridge07TwoDigitThirdWinsOverOneDigit() {
        assertTrue(UpdateRepository.isNewerVersion("0.7.01", "0.7.9"));
        assertTrue(UpdateRepository.isNewerVersion("v0.7.01", "0.7.8"));
        assertTrue(UpdateRepository.isNewerVersion("0.7.01", "0.7.0"));
        assertTrue(UpdateRepository.isNewerVersion("0.7.00", "0.7.9"));
        assertTrue(UpdateRepository.isNewerVersion("0.7.02", "0.7.01"));
        assertTrue(UpdateRepository.isNewerVersion("0.7.10", "0.7.09"));
        assertTrue(UpdateRepository.isNewerVersion("0.7.10", "0.7.9"));
        assertTrue(UpdateRepository.isNewerVersion("0.7.9", "0.7.8"));
        assertTrue(UpdateRepository.isNewerVersion("0.8.00", "0.7.9"));
        assertTrue(UpdateRepository.isNewerVersion("0.8.00", "0.7.99"));
        assertTrue(UpdateRepository.isNewerVersion("0.7.01", "0.7.9-experimental"));
    }

    @Test
    public void bridge07OneDigitThirdLosesToTwoDigits() {
        assertFalse(UpdateRepository.isNewerVersion("0.7.9", "0.7.01"));
        assertFalse(UpdateRepository.isNewerVersion("0.7.8", "0.7.01"));
        assertFalse(UpdateRepository.isNewerVersion("0.7.01", "0.7.01"));
        assertFalse(UpdateRepository.isNewerVersion("0.7.01", "0.7.02"));
        assertFalse(UpdateRepository.isNewerVersion("0.7.99", "0.8.00"));
        assertFalse(UpdateRepository.isNewerVersion("0.6.9", "0.6.85"));
    }

    @Test(timeout = 10_000L)
    public void findsNewerReleaseViaMockWebServer() throws Exception {
        try (MockWebServer server = new MockWebServer()) {
            server.start();
            String apkUrl = server.url(
                    "/SPxMM3R1/vibem3u/releases/download/v0.7.7/VibeM3U-v0.7.7.apk").toString();
            String json = "{"
                    + "\"tag_name\":\"v0.7.7\",\"draft\":false,\"prerelease\":false,"
                    + "\"assets\":[{\"name\":\"VibeM3U-v0.7.7.apk\","
                    + "\"browser_download_url\":\"" + apkUrl + "\",\"size\":12345}]}";
            server.enqueue(new MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody(json));

            UpdateRepository repository = new UpdateRepository(
                    new OkHttpClient(),
                    server.url("/repos/SPxMM3R1/vibem3u/releases/latest").uri(),
                    300L);
            UpdateInfo update = repository.findAvailableUpdate("0.7.6");

            assertNotNull(update);
            assertEquals("v0.7.7", update.getTagName());
            assertEquals("0.7.7", update.getVersionName());
            assertEquals(apkUrl, update.getDownloadUri().toString());
            assertEquals(12345L, update.getSizeBytes());

            RecordedRequest request = server.takeRequest(2, TimeUnit.SECONDS);
            assertNotNull(request);
            assertEquals("application/vnd.github+json", request.getHeader("Accept"));
            assertEquals("2022-11-28", request.getHeader("X-GitHub-Api-Version"));
            assertEquals("VibeM3U-Android-TV", request.getHeader("User-Agent"));
        }
    }

    @Test(timeout = 10_000L)
    public void downloadsApkToDiskAndReportsProgress() throws Exception {
        File cacheDirectory = temporaryFolder.newFolder("update-cache");
        byte[] body = "fake-apk-bytes".repeat(100).getBytes(StandardCharsets.UTF_8);
        try (MockWebServer server = new MockWebServer()) {
            server.start();
            server.enqueue(new MockResponse()
                    .setResponseCode(200)
                    .setBody(new String(body, StandardCharsets.UTF_8)));

            UpdateRepository repository = new UpdateRepository(
                    new OkHttpClient(),
                    server.url("/latest").uri(),
                    30_000L);
            UpdateInfo update = new UpdateInfo(
                    "v0.7.7", "0.7.7", server.url("/VibeM3U-v0.7.7.apk").uri(), body.length);
            List<Integer> percents = new ArrayList<>();

            File apk = repository.download(
                    update, cacheDirectory, percent -> percents.add(percent));

            assertEquals(repository.completedApk(cacheDirectory), apk);
            assertArrayEquals(body, Files.readAllBytes(apk.toPath()));
            assertFalse(percents.isEmpty());
            assertEquals(Integer.valueOf(100), percents.get(percents.size() - 1));

            RecordedRequest request = server.takeRequest(2, TimeUnit.SECONDS);
            assertNotNull(request);
            assertEquals("VibeM3U-Android-TV", request.getHeader("User-Agent"));
        }
    }

    @Test(timeout = 10_000L)
    public void slowDownloadIsCutAsTooSlow() throws Exception {
        File cacheDirectory = temporaryFolder.newFolder("slow-update-cache");
        try (MockWebServer server = new MockWebServer()) {
            server.start();
            // 8 bytes cada 100 ms: en la ventana de prueba (300 ms) llegan ~24 bytes,
            // muy menos que los 64 KB mínimos. Solo el corte por velocidad puede parar
            // esto antes de que el cuerpo de 4096 bytes termine de llegar.
            server.enqueue(new MockResponse()
                    .setResponseCode(200)
                    .setBody("a".repeat(4096))
                    .throttleBody(8, 100, TimeUnit.MILLISECONDS));

            UpdateRepository repository = new UpdateRepository(
                    new OkHttpClient(),
                    server.url("/latest").uri(),
                    300L);
            UpdateInfo update = new UpdateInfo(
                    "v0.7.7", "0.7.7", server.url("/VibeM3U-v0.7.7.apk").uri(), 4096L);

            long startedNanos = System.nanoTime();
            try {
                repository.download(update, cacheDirectory, percent -> { });
                fail("La descarga lenta debió cortarse por velocidad mínima.");
            } catch (IOException expected) {
                assertEquals("Descarga demasiado lenta.", expected.getMessage());
            }
            long elapsedMillis = TimeUnit.NANOSECONDS.toMillis(
                    System.nanoTime() - startedNanos);

            assertTrue("tardó " + elapsedMillis + " ms", elapsedMillis < 5_000L);
            assertFalse(repository.completedApk(cacheDirectory).exists());
        }
    }
}
