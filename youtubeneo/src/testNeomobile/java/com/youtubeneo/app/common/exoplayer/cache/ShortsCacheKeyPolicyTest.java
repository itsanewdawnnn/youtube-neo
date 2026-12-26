package com.youtubeneo.app.common.exoplayer.cache;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Regression tests for stable temporary Shorts cache keys and per-video eviction matching. */
public class ShortsCacheKeyPolicyTest {
    private static final String BASE = "https://rr1---sn.googlevideo.com/videoplayback";

    @Test
    public void sameVideoAndItagProduceSameKeyWhenSignedUrlRefreshes() {
        String first = BASE + "?expire=111&itag=18&mime=video%2Fmp4&sig=AAA&n=abc";
        String second = BASE + "?expire=222&itag=18&mime=video%2Fmp4&sig=BBB&n=xyz";

        String keyFirst = ShortsCacheKeyPolicy.streamKey("abc123", first);
        String keySecond = ShortsCacheKeyPolicy.streamKey("abc123", second);

        assertEquals(keyFirst, keySecond);
        assertTrue(ShortsCacheKeyPolicy.belongsToVideo(keyFirst, "abc123"));
    }

    @Test
    public void differentItagOrVideoNeverShareKeys() {
        String url720 = BASE + "?expire=111&itag=136&mime=video%2Fmp4";
        String urlAudio = BASE + "?expire=111&itag=140&mime=audio%2Fmp4";

        assertNotEquals(ShortsCacheKeyPolicy.streamKey("abc123", url720),
                ShortsCacheKeyPolicy.streamKey("abc123", urlAudio));
        assertNotEquals(ShortsCacheKeyPolicy.streamKey("abc123", url720),
                ShortsCacheKeyPolicy.streamKey("other99", url720));
    }

    @Test
    public void alternateAudioTrackParamsSeparateKeys() {
        String english = BASE + "?itag=140&xtags=acont%3Denglish&mime=audio%2Fmp4";
        String indonesian = BASE + "?itag=140&xtags=acont%3Dindonesian&mime=audio%2Fmp4";

        assertNotEquals(ShortsCacheKeyPolicy.streamKey("abc123", english),
                ShortsCacheKeyPolicy.streamKey("abc123", indonesian));
    }

    @Test
    public void missingItagFallsBackToFullUrlWithoutCollision() {
        String urlA = BASE + "?id=abc123&expire=111";
        String urlB = BASE + "?id=abc123&expire=222";

        assertNotEquals(ShortsCacheKeyPolicy.streamKey("abc123", urlA),
                ShortsCacheKeyPolicy.streamKey("abc123", urlB));
        assertEquals("", ShortsCacheKeyPolicy.streamKey("", urlA));
        assertFalse(ShortsCacheKeyPolicy.belongsToVideo(null, "abc123"));
        assertFalse(ShortsCacheKeyPolicy.belongsToVideo("abc123|i|18||", "abc1234"));
    }
}
