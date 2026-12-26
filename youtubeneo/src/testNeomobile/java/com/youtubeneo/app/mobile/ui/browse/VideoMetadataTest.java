package com.youtubeneo.app.mobile.ui.browse;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import android.app.Application;

import com.youtubeneo.app.common.app.models.data.Video;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.ConscryptMode;
import org.robolectric.annotation.Config;

/**
 * Regression tests for the Home card metadata line ("author" + "views • date").
 * Home lockup items send standalone non-breaking-space parts between fields, e.g.
 * "Author • \u00a0 • 1.1M • \u00a0 • 2w ago". They must not shift the author index.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class VideoMetadataTest {
    private static Video video(String author, String secondTitle) {
        Video video = new Video();
        video.author = author;
        video.secondTitle = secondTitle;
        return video;
    }

    @Test
    public void homeLockupNonBreakingSpacePartsDoNotShiftAuthor() {
        Video video = video(null, "Universal Pictures \u2022 \u00a0 \u2022 47M \u2022 \u00a0 \u2022 10d ago");

        assertEquals("Universal Pictures", video.getAuthor());
        assertEquals("47M \u2022 10d ago", video.getSecondTitleAfterAuthor());
    }

    @Test
    public void cleanedLockupMetadataStillWorks() {
        Video video = video(null, "Universal Pictures \u2022 47M \u2022 10d ago");

        assertEquals("Universal Pictures", video.getAuthor());
        assertEquals("47M \u2022 10d ago", video.getSecondTitleAfterAuthor());
    }

    @Test
    public void badgeLeadingLabelIsStillSkipped() {
        Video video = video(null, "4K \u2022 Channel \u2022 1.2M views \u2022 2w ago");

        assertEquals("Channel", video.getAuthor());
        assertEquals("1.2M views \u2022 2w ago", video.getSecondTitleAfterAuthor());
    }

    @Test
    public void handlePartIsSkipped() {
        Video video = video("@handle", "@handle \u2022 Channel \u2022 1.2M views \u2022 2w ago");

        assertEquals("Channel", video.getAuthor());
        assertEquals("1.2M views \u2022 2w ago", video.getSecondTitleAfterAuthor());
    }

    @Test
    public void nonBreakingSpaceOnlyMetadataHasNoAuthorOrStats() {
        Video video = video(null, "\u00a0 \u2022 \u00a0");
        assertNull(video.getAuthor());
        assertNull(video.getSecondTitleAfterAuthor());

        Video noInfo = video(null, "Channel");
        assertEquals("Channel", noInfo.getAuthor());
        assertNull(noInfo.getSecondTitleAfterAuthor());
    }

    @Test
    public void splitSecondTitleDropsEmptyAndNonBreakingSpaceParts() {
        String[] parts = Video.splitSecondTitle("Channel \u2022 \u00a0 \u2022 47M \u2022 LIVE");
        assertEquals(2, parts.length);
        assertEquals("Channel", parts[0]);
        assertEquals("47M", parts[1]);
    }
}
