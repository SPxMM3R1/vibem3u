package cl.streambox.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

import org.junit.Test;

public class ChannelLogoCacheTest {
    @Test
    public void renderKeyChangesWhenTheRawFileChanges() {
        String url = "https://example.test/logos/espn-premium.png";

        String oldKey = ChannelLogoCache.displayCacheKey(url, 360, 144, "e:etag-viejo");
        String newKey = ChannelLogoCache.displayCacheKey(url, 360, 144, "e:etag-nuevo");

        assertNotEquals(oldKey, newKey);
    }

    @Test
    public void renderKeyKeepsTheSameUrlAndSizeWithTheSameVersion() {
        String url = "https://example.test/logos/espn-premium.png";

        assertEquals(
                ChannelLogoCache.displayCacheKey(url, 360, 144, "e:etag-1"),
                ChannelLogoCache.displayCacheKey(url, 360, 144, "e:etag-1")
        );
        assertNotEquals(
                ChannelLogoCache.displayCacheKey(url, 360, 144, "e:etag-1"),
                ChannelLogoCache.displayCacheKey(url, 720, 288, "e:etag-1")
        );
    }

    @Test
    public void versionPrefersEtagAndFallsBackToTheBytesHash() {
        assertEquals("e:abc", ChannelLogoCache.renderVersion("abc", "0123456789abcdef"));
        assertEquals("h:0123456789ab", ChannelLogoCache.renderVersion("", "0123456789abcdef"));
        assertEquals("", ChannelLogoCache.renderVersion("", ""));
    }
}
