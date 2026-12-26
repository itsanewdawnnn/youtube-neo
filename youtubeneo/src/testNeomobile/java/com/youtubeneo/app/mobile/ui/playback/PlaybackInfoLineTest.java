package com.youtubeneo.app.mobile.ui.playback;

import static org.junit.Assert.assertEquals;

import android.app.Application;

import com.youtubeneo.app.common.app.models.data.Video;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

/** E-24 regression tests for the extracted player info-line formatting. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class PlaybackInfoLineTest {
    private static Video cardVideo(String author, String secondTitle) {
        Video video = new Video();
        video.author = author;
        video.secondTitle = secondTitle;
        return video;
    }

    @Test
    public void secondTitlePartsRemovesLiveSuffixAndNullIsEmpty() {
        assertEquals(0, PlaybackInfoLine.secondTitleParts(null).length);
        String[] parts = PlaybackInfoLine.secondTitleParts("Channel • LIVE • 1.2k views");
        assertEquals(2, parts.length);
        assertEquals("Channel", parts[0].trim());
        assertEquals("1.2k views", parts[1].trim());
    }

    @Test
    public void extractViewsSkipsAuthorSegment() {
        Video video = cardVideo("Channel", "Channel • 31k views • 20 hr ago");
        assertEquals("31k views", PlaybackInfoLine.extractViews(video));
        assertEquals("", PlaybackInfoLine.extractViews(cardVideo(null, null)));
    }

    @Test
    public void formatsCollapsedCardStats() {
        Video video = cardVideo("Channel", "Channel • 31k views • 20 hr ago");
        assertEquals("31k views   20 hr ago",
                PlaybackInfoLine.format(video, false, "31,234 views", "Dec 19, 2026"));
    }

    @Test
    public void formatsExpandedWithExactViewsDateAndHashtags() {
        Video video = cardVideo("Channel", "Channel • 31k views • 20 hr ago");
        video.description = "Hello #one #two #three #four";
        String text = PlaybackInfoLine.format(video, true, "31,234 views", "Dec 19, 2026");
        assertEquals("31,234 views   Dec 19, 2026   #one #two #three", text);
    }

    @Test
    public void formatsHomeLockupMetadataWithNonBreakingSpaceParts() {
        Video video = cardVideo(null, "Universal Pictures \u2022 \u00a0 \u2022 47M \u2022 \u00a0 \u2022 10d ago");
        assertEquals("47M   10d ago", PlaybackInfoLine.format(video, false, null, null));
    }

    @Test
    public void formatsMetadataOrderAgeThenViews() throws Exception {
        Video video = new Video();
        video.secondTitle = "Channel";
        java.lang.reflect.Field metadata = Video.class.getDeclaredField("metadataSecondTitle");
        metadata.setAccessible(true);
        metadata.set(video, "Channel • 20 hr ago • 31k views");
        assertEquals("31k views   20 hr ago", PlaybackInfoLine.format(video, false, null, null));
        assertEquals("", PlaybackInfoLine.format(null, false, null, null));
    }
}
