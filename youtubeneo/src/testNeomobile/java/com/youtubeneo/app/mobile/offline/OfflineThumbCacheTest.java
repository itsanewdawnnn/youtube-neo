package com.youtubeneo.app.mobile.offline;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertEquals;

import android.app.Application;
import android.graphics.Bitmap;

import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.rules.TemporaryFolder;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

import java.io.File;

/** E-42 regression: repeated refreshes hit the thumbnail cache and do not decode again. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class OfflineThumbCacheTest {
    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    @Test
    public void cacheHitSkipsDecoderAndEvictionDecodesAgain() throws Exception {
        File file = tmp.newFile("thumb.jpg");
        int[] decodes = {0};
        OfflineThumbCache cache = new OfflineThumbCache(1024 * 1024, f -> {
            decodes[0]++;
            return Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888);
        });

        Bitmap first = cache.get("aaaaaaaaaaa", file);
        assertNotNull(first);
        assertEquals(1, decodes[0]);

        Bitmap second = cache.get("aaaaaaaaaaa", file);
        assertSame(first, second);
        assertEquals(1, decodes[0]);

        cache.remove("aaaaaaaaaaa");
        Bitmap afterRemove = cache.get("aaaaaaaaaaa", file);
        assertNotNull(afterRemove);
        assertEquals(2, decodes[0]);

        cache.clear();
        cache.get("aaaaaaaaaaa", file);
        assertEquals(3, decodes[0]);
    }

    @Test
    public void missingThumbFileDoesNotDecode() throws Exception {
        int[] decodes = {0};
        OfflineThumbCache cache = new OfflineThumbCache(1024 * 1024, f -> {
            decodes[0]++;
            return Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888);
        });
        assertNull(cache.get("aaaaaaaaaaa", new File(tmp.getRoot(), "missing.jpg")));
        assertEquals(0, decodes[0]);
        assertNull(cache.get(null, tmp.newFile("x.jpg")));
        assertEquals(0, decodes[0]);
    }
}
