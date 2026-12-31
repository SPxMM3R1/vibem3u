package cl.streambox.tv;

import android.content.Context;

import androidx.media3.common.VideoFrameProcessingException;
import androidx.media3.common.util.GlUtil;
import androidx.media3.common.util.Size;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.effect.GlEffect;
import androidx.media3.effect.GlShaderProgram;

/** Deband SDR: suaviza bandas finas de luma sin tocar bordes fuertes. */
@UnstableApi
final class ImageDebandEffect implements GlEffect {
    private final int level;

    ImageDebandEffect(int level) {
        this.level = level;
    }

    @Override
    public GlShaderProgram toGlShaderProgram(Context context, boolean useHdr)
            throws VideoFrameProcessingException {
        if (useHdr) return new ImageCopyProgram(context, true);
        return new Program(context, useHdr, level);
    }

    private static final class Program extends ImageShaderProgram {
        Program(Context context, boolean useHdr, int level)
                throws VideoFrameProcessingException {
            super(context, useHdr, R.raw.vibem3u_image_deband_es3);
            glProgram.setFloatUniform("uThreshold", ImageQuality.debandThreshold(level));
            glProgram.setFloatUniform("uStrength", ImageQuality.debandStrength(level));
            glProgram.setIntUniform("uRadius", ImageQuality.debandRadius(level));
        }

        @Override
        public Size configure(int inputWidth, int inputHeight) {
            this.inputWidth = inputWidth;
            this.inputHeight = inputHeight;
            return new Size(inputWidth, inputHeight);
        }

        @Override
        public void drawFrame(int inputTexId, long presentationTimeUs)
                throws VideoFrameProcessingException {
            try {
                beginFrame(inputTexId);
                setTexelUniform();
                drawQuad();
            } catch (GlUtil.GlException error) {
                throw new VideoFrameProcessingException(error, presentationTimeUs);
            }
        }
    }
}
