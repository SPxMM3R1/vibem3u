package cl.streambox.tv;

import android.content.Context;

import androidx.media3.common.VideoFrameProcessingException;
import androidx.media3.common.util.GlUtil;
import androidx.media3.common.util.Size;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.effect.GlEffect;
import androidx.media3.effect.GlShaderProgram;

/** Segunda pasada de FSR: RCAS sobre la luma ya ampliada por EASU. */
@UnstableApi
final class ImageFsrRcasEffect implements GlEffect {
    private final ImageFsrShared shared;

    ImageFsrRcasEffect(ImageFsrShared shared) {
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
        private boolean active;

        Program(Context context, boolean useHdr, ImageFsrShared shared)
                throws VideoFrameProcessingException {
            super(context, useHdr, R.raw.vibem3u_image_fsr_rcas_es3);
            this.shared = shared;
        }

        @Override
        public Size configure(int inputWidth, int inputHeight) {
            this.inputWidth = inputWidth;
            this.inputHeight = inputHeight;
            this.active = shared.active;
            return new Size(inputWidth, inputHeight);
        }

        @Override
        public void drawFrame(int inputTexId, long presentationTimeUs)
                throws VideoFrameProcessingException {
            try {
                beginFrame(inputTexId);
                glProgram.setIntUniform("uActive", active ? 1 : 0);
                setTexelUniform();
                drawQuad();
            } catch (GlUtil.GlException error) {
                throw new VideoFrameProcessingException(error, presentationTimeUs);
            }
        }
    }
}
