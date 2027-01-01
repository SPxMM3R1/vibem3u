package cl.streambox.tv;

import android.content.Context;
import android.util.Log;

import androidx.media3.common.VideoFrameProcessingException;
import androidx.media3.common.util.GlUtil;
import androidx.media3.common.util.Size;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.effect.GlEffect;
import androidx.media3.effect.GlShaderProgram;

/**
 * FSR 1.0 (EASU + RCAS) en dos pasadas. Solo amplía si el cuadro de entrada es menor que el
 * destino (hasta 1080p); si no, las dos pasadas copian el cuadro sin tocarlo.
 */
@UnstableApi
final class ImageFsrEasuEffect implements GlEffect {
    private final ImageFsrShared shared;

    ImageFsrEasuEffect(ImageFsrShared shared) {
        this.shared = shared;
    }

    @Override
    public GlShaderProgram toGlShaderProgram(Context context, boolean useHdr)
            throws VideoFrameProcessingException {
        if (useHdr) return new ImageCopyProgram(context, true);
        return new Program(context, useHdr, shared);
    }

    private static final class Program extends ImageShaderProgram {
        private final ImageFsrShared shared;
        private int outputWidth;
        private int outputHeight;
        private boolean active;
        private String loggedConfiguration;

        Program(Context context, boolean useHdr, ImageFsrShared shared)
                throws VideoFrameProcessingException {
            super(context, useHdr, R.raw.vibem3u_image_fsr_easu_es3);
            this.shared = shared;
        }

        @Override
        public Size configure(int inputWidth, int inputHeight) {
            this.inputWidth = inputWidth;
            this.inputHeight = inputHeight;
            int[] target = ImageQuality.targetSize(inputWidth, inputHeight);
            this.active = target[0] > inputWidth && target[1] > inputHeight;
            this.shared.active = active;
            this.outputWidth = active ? target[0] : inputWidth;
            this.outputHeight = active ? target[1] : inputHeight;
            String configuration = inputWidth + "x" + inputHeight + "->"
                    + outputWidth + "x" + outputHeight;
            if (!configuration.equals(loggedConfiguration)) {
                loggedConfiguration = configuration;
                Log.i("VibeM3U-Playback", "FSR " + (active ? "activo " : "no aplica ")
                        + configuration);
            }
            return new Size(outputWidth, outputHeight);
        }

        @Override
        public void drawFrame(int inputTexId, long presentationTimeUs)
                throws VideoFrameProcessingException {
            try {
                beginFrame(inputTexId);
                glProgram.setFloatsUniform("uInputSize",
                        new float[]{inputWidth, inputHeight});
                glProgram.setIntUniform("uActive", active ? 1 : 0);
                setTexelUniform();
                drawQuad();
            } catch (GlUtil.GlException error) {
                throw new VideoFrameProcessingException(error, presentationTimeUs);
            }
        }
    }
}
