package cl.streambox.tv;

import android.util.Log;
import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.media3.common.Format;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.ExoPlaybackException;
import androidx.media3.exoplayer.mediacodec.MediaCodecAdapter;
import androidx.media3.exoplayer.video.MediaCodecVideoRenderer;

import java.nio.ByteBuffer;

/**
 * Renderer de video de Media3 que corrige las horas de los entrelazados con
 * {@link FieldTimestampSmoother}. En modo túnel los cuadros no pasan por aquí.
 */
@OptIn(markerClass = UnstableApi.class)
final class SmoothVideoRenderer extends MediaCodecVideoRenderer {
    private static final String TAG = "VibeM3U-Playback";

    private final FieldTimestampSmoother smoother = new FieldTimestampSmoother();
    private Format checkedFormat;
    private boolean interlaced;
    private boolean wasActive;
    /** Media3 insiste con el mismo cuadro hasta que toca mostrarlo: su hora se calcula una vez. */
    private boolean pending;
    private long pendingUs;

    SmoothVideoRenderer(Builder builder) {
        super(builder);
    }

    @Override
    protected boolean processOutputBuffer(long positionUs, long elapsedRealtimeUs,
            @Nullable MediaCodecAdapter codec, @Nullable ByteBuffer buffer, int bufferIndex,
            int bufferFlags, int sampleCount, long bufferPresentationTimeUs,
            boolean isDecodeOnlyBuffer, boolean isLastBuffer, Format format)
            throws ExoPlaybackException {
        if (!pending) {
            boolean smooth = !isDecodeOnlyBuffer && !isLastBuffer && isInterlaced(format);
            pendingUs = smooth ? smoother.next(bufferPresentationTimeUs) : bufferPresentationTimeUs;
            pending = true;
            if (smoother.active() != wasActive) {
                wasActive = smoother.active();
                Log.i(TAG, "ritmo parejo de entrelazado=" + wasActive);
            }
        }
        boolean processed = super.processOutputBuffer(positionUs, elapsedRealtimeUs, codec, buffer,
                bufferIndex, bufferFlags, sampleCount, pendingUs, isDecodeOnlyBuffer, isLastBuffer,
                format);
        if (processed) pending = false;
        return processed;
    }

    /** También al soltar el decodificador: ese cuadro ya no vuelve. */
    @Override
    protected void resetCodecStateForFlush() {
        super.resetCodecStateForFlush();
        pending = false;
        // Media3 lo llama desde su constructor, antes de crear estos campos.
        if (smoother != null) smoother.reset();
    }

    private boolean isInterlaced(Format format) {
        if (format == checkedFormat) return interlaced;
        checkedFormat = format;
        boolean value = false;
        for (byte[] data : format.initializationData) {
            VideoSampleInfo info = VideoSampleInfo.probe(data);
            if (info != null) {
                value = info.interlaced;
                break;
            }
        }
        if (value != interlaced) smoother.reset();
        interlaced = value;
        return value;
    }
}
