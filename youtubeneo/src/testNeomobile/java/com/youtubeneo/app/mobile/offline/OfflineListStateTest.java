package com.youtubeneo.app.mobile.offline;

import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** E-42 regression: the 1-second offline refresh only rebinds when the list state changes. */
public class OfflineListStateTest {

    private static SavedVideo video(String id, String state) {
        SavedVideo v = new SavedVideo();
        v.videoId = id;
        v.title = "Title " + id;
        v.state = state;
        v.totalBytes = 1000;
        return v;
    }

    @Test
    public void sameStateProducesSameSignature() {
        List<SavedVideo> items = Collections.singletonList(video("aaaaaaaaaaa", SavedVideo.DONE));
        String first = OfflineListState.signature(items, 1000, id -> 100);
        String second = OfflineListState.signature(new ArrayList<>(items), 1000, id -> 999);
        assertEquals(first, second); // non-downloading rows ignore bytesOnDisk
    }

    @Test
    public void progressOfDownloadingItemChangesSignature() {
        List<SavedVideo> items = Collections.singletonList(video("aaaaaaaaaaa", SavedVideo.DOWNLOADING));
        String a = OfflineListState.signature(items, 100, id -> 100);
        String b = OfflineListState.signature(items, 100, id -> 200);
        assertNotEquals(a, b);
    }

    @Test
    public void stateOrUsageChangesSignature() {
        SavedVideo v = video("aaaaaaaaaaa", SavedVideo.DONE);
        List<SavedVideo> items = Collections.singletonList(v);
        String base = OfflineListState.signature(items, 100, id -> 0);
        assertNotEquals(base, OfflineListState.signature(items, 101, id -> 0));

        v.state = SavedVideo.PAUSED;
        assertNotEquals(base, OfflineListState.signature(items, 100, id -> 0));
    }

    @Test
    public void emptyListSignatureIsUsageOnly() {
        assertEquals("42", OfflineListState.signature(Collections.<SavedVideo>emptyList(), 42, id -> 0));
        assertEquals("42", OfflineListState.signature(null, 42, null));
    }
}
