package cl.streambox.tv;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import org.junit.Test;

/**
 * Guardia barata del diseño implícito (0.7.06): la Guía y las pantallas se dibujan a mano, así
 * que una prueba de lógica no ve si vuelven las cajas, los puntos verdes o los subrayados.
 * Esto no reemplaza la captura en el emulador; evita que se cuelen de nuevo por descuido.
 */
public final class DesignContractTest {
    private static String read(String path) throws Exception {
        File file = new File("..", path);
        if (!file.isFile()) file = new File(path);
        return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
    }

    @Test
    public void focusAndInputsHaveNoUnderlineOrDot() throws Exception {
        for (String path : new String[] {
                "app/src/main/res/drawable/focus_button.xml",
                "app/src/main/res/drawable/scene_button.xml",
                "app/src/main/res/drawable/scene_button_danger.xml",
                "app/src/main/res/drawable/segment_option.xml",
                "app/src/main/res/drawable/settings_input.xml"}) {
            String xml = read(path);
            assertFalse(path + " no debe dibujar líneas ni puntos", xml.contains("layer-list") || xml.contains("oval"));
        }
        assertTrue(read("app/src/main/res/drawable/focus_button.xml").contains("@android:color/transparent"));
    }

    @Test
    public void selectedOptionIsCyanWithoutGreenDot() throws Exception {
        String colors = read("app/src/main/res/color/segment_option_text.xml");
        assertTrue(colors.contains("#00B8D9"));
        assertFalse(colors.contains("5BE9A0"));
        assertFalse(read("app/src/main/res/drawable/segment_option.xml").contains("oval"));
    }

    @Test
    public void guideKeepsImplicitDesign() throws Exception {
        String guide = read("app/src/main/java/cl/streambox/tv/EpgGuideView.java");
        assertFalse(guide.contains("TILE_ON_AIR"));
        assertFalse(guide.contains("TILE_FOCUS_BORDER"));
        assertFalse(guide.contains("drawRoundRect"));
        assertFalse(guide.contains("focusAnimator"));
        assertTrue(guide.contains("onAir ? CYAN"));
        assertTrue(guide.contains("focusedRow ? sp(10) : sp(9)"));
    }

    @Test
    public void noGreenDotsInMainScreens() throws Exception {
        for (String path : new String[] {
                "app/src/main/java/cl/streambox/tv/MainSelector.java",
                "app/src/main/java/cl/streambox/tv/MainOverlays.java",
                "app/src/main/java/cl/streambox/tv/SettingsActivity.java"}) {
            String source = read(path);
            assertFalse(path + " conserva el verde viejo", source.contains("5BE9A0"));
        }
        assertFalse(read("app/src/main/java/cl/streambox/tv/MainOverlays.java").contains("\"●  \""));
    }
}
