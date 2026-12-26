package com.youtubeneo.app.common.exoplayer.selector;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;

import com.google.android.exoplayer2.Format;
import com.google.android.exoplayer2.source.TrackGroup;
import com.google.android.exoplayer2.source.TrackGroupArray;
import com.google.android.exoplayer2.trackselection.DefaultTrackSelector;
import com.youtubeneo.app.common.exoplayer.selector.track.MediaTrack;
import com.youtubeneo.app.common.prefs.PlayerTweaksData;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = Application.class)
public class TrackSelectorManagerTest {
    private Application mApp;

    @Before
    public void setUp() {
        mApp = RuntimeEnvironment.getApplication();
        PlayerTweaksData.instance(mApp).setAllFormatsUnlocked(true);
    }

    @Test
    public void selectedTrackIsNullUntilSourceProvidesTrackGroups() {
        TrackSelectorManager manager = createManager();
        MediaTrack videoTrack = videoTrack("137", 1280, 720);

        manager.selectTrack(videoTrack);

        assertNull(manager.getSelectedTrack(TrackSelectorManager.RENDERER_INDEX_VIDEO));
        assertNull(manager.getVideoTracks());
    }

    @Test
    public void audioOnlyModeStaysDisabledWhenVideoFormatIsRestored() {
        TrackSelectorManager manager = createManager();
        DefaultTrackSelector selector = new DefaultTrackSelector();
        manager.setTrackSelector(selector);
        MediaTrack videoTrack = videoTrack("137", 1280, 720);
        TrackGroupArray groups = new TrackGroupArray(new TrackGroup(videoTrack.format));

        manager.selectTrack(videoTrack);
        manager.onSelectVideoTrack(groups, selector.getParameters());
        assertNotNull(manager.getSelectedTrack(TrackSelectorManager.RENDERER_INDEX_VIDEO));

        manager.setVideoTrackEnabled(false);
        assertTrue(selector.getParameters().getRendererDisabled(TrackSelectorManager.RENDERER_INDEX_VIDEO));

        manager.selectTrack(videoTrack);
        assertTrue(selector.getParameters().getRendererDisabled(TrackSelectorManager.RENDERER_INDEX_VIDEO));

        manager.setVideoTrackEnabled(true);
        assertFalse(selector.getParameters().getRendererDisabled(TrackSelectorManager.RENDERER_INDEX_VIDEO));

        manager.invalidateForNewSource();
        assertNull(manager.getSelectedTrack(TrackSelectorManager.RENDERER_INDEX_VIDEO));
        manager.onSelectVideoTrack(groups, selector.getParameters());
        MediaTrack selected = manager.getSelectedTrack(TrackSelectorManager.RENDERER_INDEX_VIDEO);
        assertNotNull(selected);
        assertEquals("137", selected.format.id);
    }

    @Test
    public void subtitleCanBeSelectedAgainAfterDisableAndSourceSwitch() {
        TrackSelectorManager manager = createManager();
        DefaultTrackSelector selector = new DefaultTrackSelector();
        manager.setTrackSelector(selector);
        MediaTrack subtitle = subtitleTrack("sub-en", "en");
        TrackGroupArray firstSource = new TrackGroupArray(new TrackGroup(subtitle.format));

        manager.selectTrack(subtitle);
        manager.onSelectSubtitleTrack(firstSource, selector.getParameters());
        assertEquals("en", manager.getSelectedTrack(TrackSelectorManager.RENDERER_INDEX_SUBTITLE).format.language);

        manager.selectTrack(FormatItem.fromLanguage(null).getTrack());
        assertTrue(selector.getParameters().getRendererDisabled(TrackSelectorManager.RENDERER_INDEX_SUBTITLE));

        manager.invalidateForNewSource();
        MediaTrack nextSubtitle = subtitleTrack("sub-en-next", "en");
        TrackGroupArray nextSource = new TrackGroupArray(new TrackGroup(nextSubtitle.format));

        manager.onSelectSubtitleTrack(nextSource, selector.getParameters());
        assertNotNull(manager.getSubtitleTracks());

        manager.selectTrack(nextSubtitle);
        assertFalse(selector.getParameters().getRendererDisabled(TrackSelectorManager.RENDERER_INDEX_SUBTITLE));
        assertNotNull(manager.getSelectedTrack(TrackSelectorManager.RENDERER_INDEX_SUBTITLE));
        assertEquals("en", manager.getSelectedTrack(TrackSelectorManager.RENDERER_INDEX_SUBTITLE).format.language);
    }

    private TrackSelectorManager createManager() {
        return new TrackSelectorManager(mApp);
    }

    private static MediaTrack subtitleTrack(String id, String language) {
        Format format = Format.createTextSampleFormat(id, "text/vtt", 0, language);
        MediaTrack track = MediaTrack.forRendererIndex(TrackSelectorManager.RENDERER_INDEX_SUBTITLE);
        track.format = format;
        track.groupIndex = 0;
        track.trackIndex = 0;
        return track;
    }

    private static MediaTrack videoTrack(String id, int width, int height) {
        Format format = Format.createVideoContainerFormat(id, "video/mp4", "video/avc",
                "avc1.64001F", Format.NO_VALUE, width, height, 30, null, 0);
        MediaTrack track = MediaTrack.forRendererIndex(TrackSelectorManager.RENDERER_INDEX_VIDEO);
        track.format = format;
        track.groupIndex = 0;
        track.trackIndex = 0;
        return track;
    }
}
