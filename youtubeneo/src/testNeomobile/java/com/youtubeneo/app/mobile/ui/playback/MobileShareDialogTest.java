package com.youtubeneo.app.mobile.ui.playback;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class MobileShareDialogTest {
    @Test
    public void shortsUseTheCanonicalShortsLink() {
        assertEquals("https://www.youtube.com/shorts/abc123",
                MobileShareDialog.shareUrl("abc123", true, 42));
    }

    @Test
    public void regularVideoUsesTheShortLinkFromTheStart() {
        assertEquals("https://youtu.be/abc123",
                MobileShareDialog.shareUrl("abc123", false, 0));
    }

    @Test
    public void regularVideoKeepsTheCurrentTime() {
        assertEquals("https://youtu.be/abc123?t=95",
                MobileShareDialog.shareUrl("abc123", false, 95));
    }
}
