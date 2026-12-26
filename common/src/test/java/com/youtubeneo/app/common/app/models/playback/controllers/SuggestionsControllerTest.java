package com.youtubeneo.app.common.app.models.playback.controllers;

import com.youtubeneo.app.common.app.models.data.Playlist;
import com.youtubeneo.app.common.app.models.data.SimpleMediaItem;
import com.youtubeneo.app.common.app.models.data.Video;
import com.youtubeneo.app.common.app.models.data.VideoGroup;
import com.youtubeneo.app.common.app.views.PlaybackView;
import com.youtubeneo.app.common.exoplayer.selector.TrackSelectorManager;
import com.youtubeneo.sharedutils.prefs.GlobalPreferences;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class SuggestionsControllerTest {
    @Before
    public void setUp() {
        GlobalPreferences.instance(RuntimeEnvironment.getApplication());
        Playlist.instance().clear();
    }

    @After
    public void tearDown() {
        Playlist.instance().clear();
    }

    @Test
    public void mixAutoplayPrefersInMixItemOverSection() throws Exception {
        Video current = video("current", "RDxxxx");
        Video mixNext = video("mixNext", "RDxxxx");
        current.nextMediaItem = SimpleMediaItem.from(mixNext);

        TestController controller = new TestController(current);
        controller.onNewVideo(current);

        Field field = SuggestionsController.class.getDeclaredField("mNextSectionVideo");
        field.setAccessible(true);
        field.set(controller, video("section", null));

        assertEquals("mixNext", controller.getNext().videoId);
    }

    @Test
    public void readdingVisitedShortKeepsPlaylistOrder() {
        Video a = shortVideo("a");
        Video b = shortVideo("b");
        Playlist playlist = Playlist.instance();
        playlist.add(a);
        playlist.setCurrent(a);
        playlist.add(b);
        playlist.setCurrent(b);
        // Swipe back to a: must keep [a, b] and forward must still be b.
        playlist.add(a);
        playlist.setCurrent(a);
        assertEquals(2, playlist.getAll().size());
        assertEquals("b", playlist.getNext().videoId);
        assertEquals("b", playlist.getNext().videoId); // getNext has no side effects
    }

    @Test
    public void shortsNextNeverFallsBackToVisitedShort() throws Exception {
        Video a = shortVideo("a");
        Video b = shortVideo("b");
        Playlist playlist = Playlist.instance();
        playlist.add(a);
        playlist.setCurrent(a);
        playlist.add(b);
        playlist.setCurrent(b);
        b.nextMediaItem = SimpleMediaItem.from(a);

        TestController controller = new TestController(b);
        controller.onNewVideo(b);

        assertNull(controller.getNext());

        Field field = SuggestionsController.class.getDeclaredField("mNextSectionVideo");
        field.setAccessible(true);
        field.set(controller, a);
        assertNull(controller.getNext());

        field.set(controller, shortVideo("c"));
        assertEquals("c", controller.getNext().videoId);
    }

    @Test
    public void videoGroupDeduplicatesByStableVideoId() {
        VideoGroup group = new VideoGroup();
        group.add(shortVideo("x"));
        Video duplicate = shortVideo("x");
        duplicate.mediaItem = SimpleMediaItem.from(shortVideo("x")); // different hash fields
        group.add(duplicate);
        assertEquals(1, group.getSize());
    }

    @Test
    public void dubbedAndDescriptiveTracksAreDetected() {
        assertTrue(TrackSelectorManager.isDubbedOrDescriptiveLanguage("de (dubbed-auto)"));
        assertTrue(TrackSelectorManager.isDubbedOrDescriptiveLanguage("en (descriptive)"));
        assertTrue(TrackSelectorManager.isOriginalLanguage("id (original)"));
        assertFalse(TrackSelectorManager.isOriginalLanguage("en (dubbed)"));
    }

    private static Video shortVideo(String videoId) {
        Video video = video(videoId, null);
        video.isShorts = true;
        return video;
    }

    private static Video video(String videoId, String playlistId) {
        Video video = new Video();
        video.videoId = videoId;
        video.playlistId = playlistId;
        return video;
    }

    private static class TestController extends SuggestionsController {
        private final PlaybackView mPlayer;
        private final Video mVideo;

        private TestController(Video video) {
            mPlayer = (PlaybackView) Proxy.newProxyInstance(
                    PlaybackView.class.getClassLoader(),
                    new Class<?>[]{PlaybackView.class},
                    (proxy, method, args) -> null);
            mVideo = video;
        }

        @Override
        public PlaybackView getPlayer() {
            return mPlayer;
        }

        @Override
        public Video getVideo() {
            return mVideo;
        }
    }
}
