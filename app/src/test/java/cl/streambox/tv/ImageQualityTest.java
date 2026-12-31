package cl.streambox.tv;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import androidx.media3.common.Effect;

import org.junit.Test;

import java.util.List;

public class ImageQualityTest {
    @Test
    public void defaultsAreOffAndProduceNoEffects() {
        ImageQuality.Config config = ImageQuality.Config.defaults();
        assertFalse(config.enabled);
        assertFalse(config.hasEffects());
        assertTrue(config.buildEffects().isEmpty());
        assertEquals("false:0:0:0:0", config.signature());
    }

    @Test
    public void fsrOnlyUpscalesWhenBothDimensionsGrow() {
        assertArrayEquals(new int[]{1920, 1080}, ImageQuality.targetSize(1920, 1080));
        assertArrayEquals(new int[]{1920, 1080}, ImageQuality.targetSize(1280, 720));
        assertArrayEquals(new int[]{1350, 1080}, ImageQuality.targetSize(720, 576));
        assertArrayEquals(new int[]{1920, 1080}, ImageQuality.targetSize(640, 360));
        assertArrayEquals(new int[]{3840, 2160}, ImageQuality.targetSize(3840, 2160));
        assertArrayEquals(new int[]{1440, 1080}, ImageQuality.targetSize(1440, 1080));
        assertArrayEquals(new int[]{1920, 800}, ImageQuality.targetSize(1920, 800));
        assertTrue(ImageQuality.fsrUpscales(1280, 720));
        assertTrue(ImageQuality.fsrUpscales(720, 576));
        assertFalse(ImageQuality.fsrUpscales(1920, 1080));
        assertFalse(ImageQuality.fsrUpscales(1440, 1080));
        assertFalse(ImageQuality.fsrUpscales(3840, 2160));
    }

    @Test
    public void buildEffectsKeepsDebandFsrCasLightOrder() {
        ImageQuality.Config config = new ImageQuality.Config(
                true,
                ImageQuality.SCALE_FSR,
                ImageQuality.DETAIL_NORMAL,
                ImageQuality.LIGHT_SOFT,
                ImageQuality.DEBAND_AUTO);
        List<Effect> effects = config.buildEffects();
        assertEquals(5, effects.size());
        assertTrue(effects.get(0) instanceof ImageDebandEffect);
        assertTrue(effects.get(1) instanceof ImageFsrEasuEffect);
        assertTrue(effects.get(2) instanceof ImageFsrRcasEffect);
        assertTrue(effects.get(3) instanceof ImageCasEffect);
        assertTrue(effects.get(4) instanceof ImageLightEffect);
        assertTrue(config.hasEffects());

        List<Effect> noFsr = config.buildEffects(false);
        assertEquals(3, noFsr.size());
        assertTrue(noFsr.get(0) instanceof ImageDebandEffect);
        assertTrue(noFsr.get(1) instanceof ImageCasEffect);
        assertTrue(noFsr.get(2) instanceof ImageLightEffect);
    }

    @Test
    public void masterOffIgnoresSelectedOptions() {
        ImageQuality.Config config = new ImageQuality.Config(
                false,
                ImageQuality.SCALE_FSR,
                ImageQuality.DETAIL_STRONG,
                ImageQuality.LIGHT_NIGHT,
                ImageQuality.DEBAND_STRONG);
        assertFalse(config.hasEffects());
        assertTrue(config.buildEffects().isEmpty());
    }

    @Test
    public void optionalEffectsAreIndependent() {
        ImageQuality.Config onlyCas = new ImageQuality.Config(
                true, ImageQuality.SCALE_NORMAL, ImageQuality.DETAIL_SOFT,
                ImageQuality.LIGHT_OFF, ImageQuality.DEBAND_OFF);
        assertEquals(1, onlyCas.buildEffects().size());
        assertTrue(onlyCas.buildEffects().get(0) instanceof ImageCasEffect);

        ImageQuality.Config onlyFsr = new ImageQuality.Config(
                true, ImageQuality.SCALE_FSR, ImageQuality.DETAIL_OFF,
                ImageQuality.LIGHT_OFF, ImageQuality.DEBAND_OFF);
        assertEquals(2, onlyFsr.buildEffects().size());

        ImageQuality.Config enabledButOff = new ImageQuality.Config(
                true, ImageQuality.SCALE_NORMAL, ImageQuality.DETAIL_OFF,
                ImageQuality.LIGHT_OFF, ImageQuality.DEBAND_OFF);
        assertFalse(enabledButOff.hasEffects());
    }

    @Test
    public void levelValuesMatchPortableTuning() {
        assertEquals(0.45f, ImageQuality.casSharpening(ImageQuality.DETAIL_SOFT), 0.0001f);
        assertEquals(0.72f, ImageQuality.casSharpening(ImageQuality.DETAIL_NORMAL), 0.0001f);
        assertEquals(1.0f, ImageQuality.casSharpening(ImageQuality.DETAIL_STRONG), 0.0001f);
        assertEquals(0.03f, ImageQuality.debandThreshold(ImageQuality.DEBAND_AUTO), 0.0001f);
        assertEquals(0.05f, ImageQuality.debandThreshold(ImageQuality.DEBAND_STRONG), 0.0001f);
        assertEquals(1, ImageQuality.debandRadius(ImageQuality.DEBAND_AUTO));
        assertEquals(2, ImageQuality.debandRadius(ImageQuality.DEBAND_STRONG));
    }
}
