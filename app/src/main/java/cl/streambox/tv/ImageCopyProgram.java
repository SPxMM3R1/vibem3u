package cl.streambox.tv;

import android.content.Context;

import androidx.media3.common.VideoFrameProcessingException;
import androidx.media3.common.util.GlUtil;
import androidx.media3.common.util.Size;
import androidx.media3.common.util.UnstableApi;

/** Copia exacta del cuadro: se usa para dejar pasar HDR sin tocar el color. */
@UnstableApi
final class ImageCopyProgram extends ImageShaderProgram {
    ImageCopyProgram(Context context, boolean useHdr) throws VideoFrameProcessingException {
        super(context, useHdr, R.raw.vibem3u_image_copy_es3);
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
