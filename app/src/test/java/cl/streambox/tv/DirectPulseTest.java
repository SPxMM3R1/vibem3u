package cl.streambox.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.List;

import org.junit.Test;

public final class DirectPulseTest {
    @Test
    public void readsDeclaredMasterAttributesEvenWithCommasInsideCodecs() {
        List<DirectPulse.Variant> variants = DirectPulse.variants(Arrays.asList(
                "#EXTM3U",
                "#EXT-X-STREAM-INF:BANDWIDTH=900000,RESOLUTION=640x360,FRAME-RATE=25.0,"
                        + "CODECS=\"avc1.4d401e,mp4a.40.2\"",
                "low/index.m3u8",
                "#EXT-X-STREAM-INF:BANDWIDTH=4500000,RESOLUTION=1920x1080,FRAME-RATE=59.94,"
                        + "CODECS=\"hvc1.1.6.L120.90,mp4a.40.2\"",
                "high/index.m3u8"
        ));

        assertEquals(2, variants.size());
        assertEquals("low/index.m3u8", variants.get(0).reference);
        assertEquals(900000L, variants.get(0).bandwidth);
        assertEquals(360, variants.get(0).height);
        assertEquals(25f, variants.get(0).fps, 0.001f);
        assertEquals("h264", variants.get(0).codec);
        assertEquals("high/index.m3u8", variants.get(1).reference);
        assertEquals(4500000L, variants.get(1).bandwidth);
        assertEquals(1080, variants.get(1).height);
        assertEquals(59.94f, variants.get(1).fps, 0.001f);
        assertEquals("hevc", variants.get(1).codec);
    }

    @Test
    public void readsSegmentsWithTheirExtinfDuration() {
        List<DirectPulse.Segment> segments = DirectPulse.segments(Arrays.asList(
                "#EXTM3U",
                "#EXT-X-TARGETDURATION:6",
                "#EXTINF:5.0,",
                "a.ts",
                "#EXTINF:4.5,title ignored",
                "b.ts",
                "#EXTINF:6.0,",
                "c.ts"
        ));

        assertEquals(3, segments.size());
        assertEquals("a.ts", segments.get(0).reference);
        assertEquals(5.0, segments.get(0).seconds, 0.001);
        assertEquals("c.ts", segments.get(2).reference);
        assertEquals(6.0, segments.get(2).seconds, 0.001);
    }

    @Test
    public void ignoresSegmentsWithoutUsableDuration() {
        List<DirectPulse.Segment> segments = DirectPulse.segments(Arrays.asList(
                "#EXTM3U",
                "a.ts",
                "#EXTINF:0,",
                "b.ts",
                "#EXTINF:not-a-number,",
                "c.ts",
                "#EXTINF:3.0,",
                "d.ts"
        ));

        assertEquals(1, segments.size());
        assertEquals("d.ts", segments.get(0).reference);
    }

    @Test
    public void computesKbpsFromContentLengthAndSegmentDuration() {
        assertEquals(3200, DirectPulse.kbps(2_000_000L, 5.0));
        assertEquals(0, DirectPulse.kbps(0L, 5.0));
        assertEquals(0, DirectPulse.kbps(2_000_000L, 0.0));
        assertEquals(Integer.MAX_VALUE, DirectPulse.kbps(Long.MAX_VALUE, 0.5));
    }

    @Test
    public void cacheExpiresAfterTenMinutes() {
        long measuredAt = 1_000_000L;
        assertTrue(DirectPulse.isFresh(measuredAt, measuredAt));
        assertTrue(DirectPulse.isFresh(measuredAt, measuredAt + DirectPulse.CACHE_MILLIS - 1));
        assertFalse(DirectPulse.isFresh(measuredAt, measuredAt + DirectPulse.CACHE_MILLIS));
        assertFalse(DirectPulse.isFresh(0L, 1L));
        assertFalse(DirectPulse.isFresh(measuredAt, measuredAt - 1));
    }

    @Test
    public void labelsDeclaredAndSampleCodecs() {
        assertEquals("H.264", DirectPulse.codecLabel("h264"));
        assertEquals("H.264", DirectPulse.codecLabel("avc1.640028"));
        assertEquals("H.265", DirectPulse.codecLabel("hevc"));
        assertEquals("H.265", DirectPulse.codecLabel("hvc1.1.6.L120.90"));
        assertEquals("AV1", DirectPulse.codecLabel("av01.0.04M.08"));
        assertEquals("VP9", DirectPulse.codecLabel("vp09.00.10.08"));
        assertEquals("", DirectPulse.codecLabel(""));
    }
}
