package com.youtubeneo.app.common.app.models.playback.controllers;

import static org.junit.Assert.assertEquals;

import com.youtubeneo.mediaserviceinterfaces.data.SponsorSegment;
import com.youtubeneo.app.common.app.models.data.Video;
import com.youtubeneo.app.common.app.views.PlaybackView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class SponsorBlockControllerTest {
    @Test
    public void watcherWaitsWhenPlayerIsTemporarilyDetached() throws Exception {
        Video video = new Video();
        video.videoId = "v1";
        TestSponsorBlockController controller = new TestSponsorBlockController(video);
        List<SponsorSegment> segments = new ArrayList<>();
        segments.add(null);
        Field activeSegments = SponsorBlockController.class.getDeclaredField("mActiveSegments");
        activeSegments.setAccessible(true);
        activeSegments.set(controller, segments);
        Field videoId = SponsorBlockController.class.getDeclaredField("mVideoId");
        videoId.setAccessible(true);
        videoId.set(controller, "v1");
        Method skipSegment = SponsorBlockController.class.getDeclaredMethod("skipSegment", long.class);
        skipSegment.setAccessible(true);

        skipSegment.invoke(controller, 0L);

        assertEquals(1, ((List<?>) activeSegments.get(controller)).size());
    }

    private static class TestSponsorBlockController extends SponsorBlockController {
        private final Video mVideo;

        private TestSponsorBlockController(Video video) {
            mVideo = video;
        }

        @Override
        public PlaybackView getPlayer() {
            return null;
        }

        @Override
        public Video getVideo() {
            return mVideo;
        }
    }
}
