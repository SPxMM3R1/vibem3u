package cl.streambox.tv;

import android.content.Context;

import androidx.media3.common.VideoFrameProcessingException;
import androidx.media3.common.util.GlUtil;
import androidx.media3.common.util.Size;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.effect.GlEffect;
import androidx.media3.effect.GlShaderProgram;

/**
 * Luz experimental (SDR): curva sobre la luma, preservando el color.
 * Nivel 1 = Suave (1,08), nivel 2 = Noche (1,22), adaptado de VibePlayer.
 */
@UnstableApi
final class ImageLightEffect implements GlEffect {
    private final int level;

    ImageLightEffect(int level) {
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
            super(context, useHdr, R.raw.vibem3u_image_light_es3);
            glProgram.setIntUniform("uLevel", level);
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
                drawQuad();
            } catch (GlUtil.GlException error) {
                throw new VideoFrameProcessingException(error, presentationTimeUs);
            }
        }
    }
}
