package cl.streambox.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.json.JSONObject;
import org.junit.Test;

import java.util.concurrent.atomic.AtomicReference;

import okhttp3.OkHttpClient;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;

/** Envío de informes de cierre (#110 parte 2): el pedido al issue y la renovación compartida. */
public final class CrashReportSenderTest {
    @Test
    public void createIssuePostsTitleAndBodyAndReturnsItsNumber() throws Exception {
        try (MockWebServer server = new MockWebServer()) {
            server.enqueue(new MockResponse().setResponseCode(201)
                    .setBody("{\"number\":42,\"title\":\"Cierre\"}"));
            String issuesUrl = server.url("/repos/SPxMM3R1/vibem3u/issues").toString();

            long number = CrashReportSender.createIssue(new OkHttpClient(), issuesUrl,
                    "gho_accessToken0123456789ABCDEFGHIJ", "Cierre de la app: ANR en main",
                    "```\ninforme\n```\n");

            assertEquals(42L, number);
            assertEquals(1, server.getRequestCount());
            RecordedRequest request = server.takeRequest();
            assertEquals("POST", request.getMethod());
            assertEquals("/repos/SPxMM3R1/vibem3u/issues", request.getPath());
            assertEquals("Bearer gho_accessToken0123456789ABCDEFGHIJ",
                    request.getHeader("Authorization"));
            JSONObject body = new JSONObject(request.getBody().readUtf8());
            assertEquals("Cierre de la app: ANR en main", body.getString("title"));
            assertEquals("```\ninforme\n```\n", body.getString("body"));
        }
    }

    @Test
    public void createIssue401AsksForRenewal() throws Exception {
        try (MockWebServer server = new MockWebServer()) {
            server.enqueue(new MockResponse().setResponseCode(401).setBody("{}"));

            try {
                CrashReportSender.createIssue(new OkHttpClient(),
                        server.url("/issues").toString(),
                        "gho_accessToken0123456789ABCDEFGHIJ", "título", "cuerpo");
                fail("Un 401 debe señalar renovación, no un fallo genérico.");
            } catch (GitHubChannelTrash.InvalidAccessTokenException expected) {
                // Señal para requestWithRenewal, igual que en la papelera.
            }
            assertEquals(1, server.getRequestCount());
        }
    }

    @Test
    public void expiredAccessTokenRefreshesAndRetriesTheIssueOnce() throws Exception {
        try (MockWebServer server = new MockWebServer()) {
            server.enqueue(new MockResponse().setResponseCode(401).setBody("{}"));
            server.enqueue(new MockResponse().setResponseCode(200).setBody("{"
                    + "\"access_token\":\"gho_newAccessToken0123456789ABCDEFGHI\","
                    + "\"refresh_token\":\"ghr_newRefreshToken0123456789ABCDEFGHI\","
                    + "\"expires_in\":28800}"));
            server.enqueue(new MockResponse().setResponseCode(201).setBody("{\"number\":7}"));
            OkHttpClient client = new OkHttpClient();
            String base = server.url("/").toString();
            GitHubChannelTrash github = new GitHubChannelTrash(client,
                    base + "device", base + "oauth", base + "contents/");
            String issuesUrl = base + "issues";
            AtomicReference<GitHubCredentialStore.Credentials> persisted = new AtomicReference<>();
            long[] number = {-1L};

            GitHubCredentialStore.Credentials result = github.requestWithRenewal(
                    new GitHubCredentialStore.Credentials(
                            "gho_accessToken0123456789ABCDEFGHIJ",
                            "ghr_refreshToken0123456789ABCDEFGHIJ", 0L),
                    persisted::set,
                    token -> number[0] = CrashReportSender.createIssue(
                            client, issuesUrl, token, "título", "cuerpo"));

            assertEquals(7L, number[0]);
            assertEquals("gho_newAccessToken0123456789ABCDEFGHI", result.accessToken);
            assertEquals(result.accessToken, persisted.get().accessToken);
            assertEquals(3, server.getRequestCount());
            assertEquals("Bearer gho_accessToken0123456789ABCDEFGHIJ",
                    server.takeRequest().getHeader("Authorization"));
            assertTrue(server.takeRequest().getBody().readUtf8()
                    .contains("refresh_token=ghr_refreshToken0123456789ABCDEFGHIJ"));
            assertEquals("Bearer gho_newAccessToken0123456789ABCDEFGHI",
                    server.takeRequest().getHeader("Authorization"));
        }
    }
}
