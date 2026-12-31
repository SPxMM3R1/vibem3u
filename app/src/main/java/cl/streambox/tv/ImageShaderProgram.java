package cl.streambox.tv;

import android.content.Context;
import android.opengl.GLES20;

import androidx.media3.common.VideoFrameProcessingException;
import androidx.media3.common.util.GlProgram;
import androidx.media3.common.util.GlUtil;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.effect.BaseGlShaderProgram;

import java.io.IOException;

/**
 * Base de los efectos GL de imagen (SDR). Los shaders traducen entre el RGB lineal que entrega
 * Media3 y el RGB gamma BT.709 en el que trabajan los algoritmos de VibePlayer.
 */
@UnstableApi
abstract class ImageShaderProgram extends BaseGlShaderProgram {
    final GlProgram glProgram;
    int inputWidth;
    int inputHeight;

    ImageShaderProgram(Context context, boolean useHdr, int fragmentShaderResource)
            throws VideoFrameProcessingException {
        super(useHdr, /* texturePoolCapacity= */ 1);
        try {
            glProgram = new GlProgram(
                    context,
                    R.raw.vibem3u_image_vertex_es3,
                    fragmentShaderResource);
        } catch (IOException | GlUtil.GlException error) {
            throw new VideoFrameProcessingException(error);
        }
        glProgram.setBufferAttribute(
                "aFramePosition",
                GlUtil.getNormalizedCoordinateBounds(),
                GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE);
        float[] identity = GlUtil.create4x4IdentityMatrix();
        glProgram.setFloatsUniform("uTransformationMatrix", identity);
        glProgram.setFloatsUniform("uTexTransformationMatrix", identity);
    }

    final void beginFrame(int inputTexId) throws GlUtil.GlException {
        glProgram.use();
        glProgram.setSamplerTexIdUniform("uTexSampler", inputTexId, 0);
    }

    final void drawQuad() throws GlUtil.GlException {
        glProgram.bindAttributesAndUniforms();
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
    }

    final void setTexelUniform() throws GlUtil.GlException {
        glProgram.setFloatsUniform("uTexel", new float[]{
                1.0f / Math.max(1, inputWidth),
                1.0f / Math.max(1, inputHeight)});
    }
}
