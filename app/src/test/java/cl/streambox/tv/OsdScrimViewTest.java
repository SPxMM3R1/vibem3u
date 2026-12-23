package cl.streambox.tv;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public final class OsdScrimViewTest {
    @Test
    public void veilStartsJustAboveTheContent() {
        float scale = OsdScrimView.scale(1080, 746, 96, 800);
        assertEquals(746 - 96, 1080 - 800 * scale, .01f);
    }

    @Test
    public void tallerContentRaisesTheVeilUpToTheOldHeight() {
        assertEquals(.72f, OsdScrimView.scale(1080, 600, 96, 800), .001f);
        assertEquals(1f, OsdScrimView.scale(1080, 200, 96, 800), 0f);
    }

    @Test
    public void theFadeHasNoVisibleLine() {
        assertEquals(0f, OsdScrimView.smoothstep(0f), 0f);
        assertEquals(.5f, OsdScrimView.smoothstep(.5f), 0f);
        assertEquals(1f, OsdScrimView.smoothstep(1f), 0f);
        assertEquals(0f, OsdScrimView.smoothstep(.01f), .001f);
    }
}
