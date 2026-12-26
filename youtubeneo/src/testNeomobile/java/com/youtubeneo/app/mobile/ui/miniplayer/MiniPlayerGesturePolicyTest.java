package com.youtubeneo.app.mobile.ui.miniplayer;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Tests for swipe-down-to-mini-player decisions (matches Back semantics). */
public class MiniPlayerGesturePolicyTest {
    // enabled, hasVideo, isShorts, inPip, engineInitialized, portrait, touchOnVideo, onControl, sheetOpen
    private static boolean canStart(boolean enabled, boolean shorts, boolean onControl) {
        return MiniPlayerGesturePolicy.canStart(enabled, true, shorts, false, true, true,
                true, onControl, false);
    }

    @Test
    public void regularPortraitVideoCanStart() {
        assertTrue(canStart(true, false, false));
    }

    @Test
    public void disabledSettingShortsPipAndControlsDoNotStart() {
        assertFalse(canStart(false, false, false));
        assertFalse(canStart(true, true, false)); // Shorts keep their pager
        assertFalse(canStart(true, false, true)); // seek bar / buttons / overlay controls
        assertFalse(MiniPlayerGesturePolicy.canStart(true, true, false, false, true,
                false, true, false, false)); // landscape
        assertFalse(MiniPlayerGesturePolicy.canStart(true, true, false, false, true,
                true, false, false, false)); // touch on the panel below the video
        assertFalse(MiniPlayerGesturePolicy.canStart(true, true, false, true, true,
                true, true, false, false)); // already in a PiP window
        assertFalse(MiniPlayerGesturePolicy.canStart(true, true, false, false, false,
                true, true, false, false)); // engine gone
        assertFalse(MiniPlayerGesturePolicy.canStart(true, true, false, false, true,
                true, true, false, true)); // settings sheet open
    }

    @Test
    public void dragStartsOnlyPastSlopAndMostlyVertical() {
        assertFalse(MiniPlayerGesturePolicy.isDragStart(0f, 10f, 24f)); // within touch slop
        assertFalse(MiniPlayerGesturePolicy.isDragStart(0f, -80f, 24f)); // upward
        assertFalse(MiniPlayerGesturePolicy.isDragStart(80f, 60f, 24f)); // sideways dominates
        assertTrue(MiniPlayerGesturePolicy.isDragStart(20f, 60f, 24f));
    }

    @Test
    public void commitOnLongDragOrFlickButSpringBackOtherwise() {
        int height = 1000;
        float slop = 24f;
        assertTrue(MiniPlayerGesturePolicy.shouldCommit(300f, 0f, height, slop)); // 30 %
        assertTrue(MiniPlayerGesturePolicy.shouldCommit(260f, -500f, height, slop)); // distance wins
        assertTrue(MiniPlayerGesturePolicy.shouldCommit(120f, 1000f, height, slop)); // fast flick
        assertFalse(MiniPlayerGesturePolicy.shouldCommit(120f, 500f, height, slop)); // too slow
        assertFalse(MiniPlayerGesturePolicy.shouldCommit(70f, 3000f, height, slop)); // tiny flick
        assertFalse(MiniPlayerGesturePolicy.shouldCommit(20f, 3000f, height, slop)); // within slop
        assertFalse(MiniPlayerGesturePolicy.shouldCommit(-300f, 0f, height, slop)); // upward
        assertFalse(MiniPlayerGesturePolicy.shouldCommit(300f, 0f, 0, slop)); // no height
    }
}
