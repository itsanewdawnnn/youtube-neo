package com.youtubeneo.app.mobile.ui.playback;

import static org.junit.Assert.assertEquals;

import android.app.Application;

import com.youtubeneo.app.common.app.models.data.Video;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

import java.util.Arrays;

/** E-48 regression: suggestions are de-duplicated both across groups and inside one batch. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class UpNextRowAdapterTest {

    private static Video video(String id) {
        Video video = new Video();
        video.videoId = id;
        return video;
    }

    @Test
    public void appendVideosDedupesWithinBatchAndAcrossCalls() {
        UpNextRowAdapter adapter = new UpNextRowAdapter(null);

        adapter.appendVideos(Arrays.asList(video("a"), video("b"), video("a")));
        assertEquals(2, adapter.getItemCount());

        adapter.appendVideos(Arrays.asList(video("b"), video("c"), video("c")));
        assertEquals(3, adapter.getItemCount());
    }

    @Test
    public void appendVideosIgnoresNullAndEmpty() {
        UpNextRowAdapter adapter = new UpNextRowAdapter(null);
        adapter.appendVideos(null);
        adapter.appendVideos(Arrays.asList((Video) null, video(null)));
        assertEquals(1, adapter.getItemCount()); // null id is kept, like the old behaviour
    }

    @Test
    public void chaptersOffsetShiftsVideoPositionsAndRemovalKeepsListConsistent() {
        UpNextRowAdapter adapter = new UpNextRowAdapter(null);
        Video chapter = video("chapter");
        chapter.isChapter = true;
        adapter.setChapters(Arrays.asList(chapter));
        adapter.appendVideos(Arrays.asList(video("a"), video("b")));

        assertEquals(3, adapter.getItemCount());
        assertEquals(1, adapter.getItemViewType(0)); // chapters strip
        assertEquals(0, adapter.getItemViewType(1)); // first video after chapters
        assertEquals(0, adapter.getItemViewType(2));

        adapter.remove(Arrays.asList(video("a")));
        assertEquals(2, adapter.getItemCount());

        adapter.setChapters(null);
        assertEquals(1, adapter.getItemCount());
        assertEquals(0, adapter.getItemViewType(0));

        adapter.clear();
        assertEquals(0, adapter.getItemCount());
    }
}
