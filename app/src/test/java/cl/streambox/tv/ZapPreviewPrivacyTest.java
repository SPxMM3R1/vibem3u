package cl.streambox.tv;

import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import org.junit.Test;

/**
 * Zapeo rápido (privacidad): la primera vista previa corta el canal anterior para que
 * no se vea ni se oiga mientras se recorre con CH+/CH−; el velo no se abre ni el
 * vigilante recupera mientras el zapeo sigue pendiente. Sin Robolectric en el
 * proyecto, esto se vigila sobre el código fuente, como en AppFontsSourceTest.
 */
public final class ZapPreviewPrivacyTest {
    private static String source(String fileName) throws Exception {
        String relative = "src/main/java/cl/streambox/tv/" + fileName;
        File file = new File(relative);
        if (!file.exists()) file = new File("app", relative);
        assertTrue("Falta " + file, file.isFile());
        return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
    }

    private static String between(String text, String start, String end) {
        int from = text.indexOf(start);
        assertTrue("No se encontró «" + start + "»", from >= 0);
        int to = text.indexOf(end, from);
        assertTrue("No se encontró el fin tras «" + start + "»", to > from);
        return text.substring(from, to);
    }

    private static void inOrder(String body, String... tokens) {
        int previous = -1;
        for (String token : tokens) {
            int at = body.indexOf(token);
            assertTrue("Falta «" + token + "»", at >= 0);
            assertTrue("«" + token + "» va fuera de orden", at > previous);
            previous = at;
        }
    }

    @Test
    public void firstPreviewCutsPreviousChannelBeforeMarkingPending() throws Exception {
        String body = between(source("MainPlayback.java"),
                "void previewChannel(int requestedIndex)",
                "\n    void playChannel(int requestedIndex, boolean revalidateLogo)");
        inOrder(body,
                "if (!zapPreviewPending) {",
                "playbackGeneration++;",
                "mainHandler.removeCallbacks(openPendingChannel);",
                "pendingOpenChannel = null;",
                "cancelPlaybackResolution();",
                "player.stop();",
                "player.clearMediaItems();",
                "dropZapVeil();",
                "zapPreviewPending = true;");
    }

    @Test
    public void veilTimerDoesNotLiftWhileZapIsPending() throws Exception {
        String body = between(source("MainOverlays.java"),
                "final Runnable liftZapVeil",
                "\n    /** Al cambiar de canal:");
        inOrder(body,
                "zapVeil.getVisibility() != View.VISIBLE",
                "if (zapPreviewPending) return;",
                "Motion.fadeTo(zapVeil, 0f");
    }

    @Test
    public void watchdogSkipsStoppedPlayerWhileZapIsPending() throws Exception {
        String body = between(source("MainPlayback.java"),
                "void checkPlaybackHealth()",
                "long nowMs = SystemClock.elapsedRealtime();");
        assertTrue("checkPlaybackHealth debe salir si zapPreviewPending",
                body.contains("|| zapPreviewPending"));
    }
}
