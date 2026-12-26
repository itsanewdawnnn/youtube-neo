package com.youtubeneo.app.mobile.ui.playback;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** E-24 regression tests for the gesture logic extracted from MobilePlaybackFragment. */
public class PlayerGestureTrackerTest {
    @Test
    public void shortsDragStartsOnlyPastThreshold() {
        PlayerGestureTracker tracker = new PlayerGestureTracker();
        tracker.shortsDown(100f, 500f, 1_000L);

        assertEquals(PlayerGestureTracker.DragResult.NONE, tracker.shortsMove(100f, 480f, 1_016L, 30f));
        assertFalse(tracker.isShortsDragging());

        assertEquals(PlayerGestureTracker.DragResult.STARTED, tracker.shortsMove(100f, 460f, 1_032L, 30f));
        assertTrue(tracker.isShortsDragging());
        assertEquals(-40f, tracker.shortsDeltaY(460f), 0.01f);

        assertEquals(PlayerGestureTracker.DragResult.DRAGGING, tracker.shortsMove(100f, 300f, 1_048L, 30f));
        tracker.shortsEnd();
        assertFalse(tracker.isShortsDragging());
    }

    @Test
    public void horizontalMovesDoNotStartShortsDragButSmallMovesStayTaps() {
        PlayerGestureTracker tracker = new PlayerGestureTracker();
        tracker.shortsDown(100f, 500f, 1_000L);

        // Past the drag threshold vertically, but horizontal dominates: not a vertical swipe.
        assertEquals(PlayerGestureTracker.DragResult.NONE, tracker.shortsMove(150f, 475f, 1_016L, 24f));
        assertFalse(tracker.isShortsDragging());
        assertFalse(tracker.shortsUpIsTap(150f, 475f, 1_100L, 24f));

        tracker.shortsDown(100f, 500f, 2_000L);
        assertEquals(PlayerGestureTracker.DragResult.NONE, tracker.shortsMove(105f, 502f, 2_016L, 24f));
        assertFalse(tracker.isShortsDragging());
        assertTrue(tracker.shortsUpIsTap(105f, 502f, 2_100L, 24f));
    }

    @Test
    public void shortsTapRequiresSmallMovementAndShortDuration() {
        PlayerGestureTracker tracker = new PlayerGestureTracker();
        tracker.shortsDown(200f, 700f, 5_000L);

        assertTrue(tracker.shortsUpIsTap(205f, 702f, 5_200L, 30f));
        assertFalse(tracker.shortsUpIsTap(260f, 700f, 5_200L, 30f));
        assertFalse(tracker.shortsUpIsTap(200f, 702f, 5_400L, 30f));
    }

    @Test
    public void doubleTapWindowChainsHearts() {
        PlayerGestureTracker tracker = new PlayerGestureTracker();
        assertFalse(tracker.registerShortsTap(10_000L, 300L));
        assertTrue(tracker.registerShortsTap(10_250L, 300L));
        assertTrue(tracker.registerShortsTap(10_500L, 300L)); // third quick tap still counts
        assertFalse(tracker.registerShortsTap(10_900L, 300L));
    }

    @Test
    public void releaseDirectionCommitsAtEightPercentAndRespectsTargets() {
        assertEquals(1, PlayerGestureTracker.releaseDirection(-90f, 0f, 1_000, true, false));
        assertEquals(-1, PlayerGestureTracker.releaseDirection(90f, 0f, 1_000, false, true));
        assertEquals(0, PlayerGestureTracker.releaseDirection(-70f, 0f, 1_000, true, false)); // below 8%
        assertEquals(0, PlayerGestureTracker.releaseDirection(-200f, 0f, 1_000, false, true)); // no next target
        assertEquals(0, PlayerGestureTracker.releaseDirection(200f, 0f, 1_000, true, false)); // no prev target
        assertEquals(0, PlayerGestureTracker.releaseDirection(0f, 0f, 0, true, true));
    }

    @Test
    public void passesReleaseThresholdSeparatesSwipeFromTap() {
        // A real swipe passes the same thresholds as a commit, in both directions.
        assertTrue(PlayerGestureTracker.passesReleaseThreshold(-90f, 0f, 1_000));
        assertTrue(PlayerGestureTracker.passesReleaseThreshold(90f, 0f, 1_000));
        // Short flicks count only with enough speed.
        assertTrue(PlayerGestureTracker.passesReleaseThreshold(-40f, -700f, 1_000));
        assertFalse(PlayerGestureTracker.passesReleaseThreshold(-40f, 0f, 1_000));
        assertFalse(PlayerGestureTracker.passesReleaseThreshold(-15f, -2_000f, 1_000));
        // Taps and a zero-height page never pass.
        assertFalse(PlayerGestureTracker.passesReleaseThreshold(6f, 0f, 1_000));
        assertFalse(PlayerGestureTracker.passesReleaseThreshold(-90f, 0f, 0));
    }

    @Test
    public void lightFlickCommitsButSlowOrStaleDragDoesNot() {
        // 40px up on a 1000px page is 4%; fast upward flick commits.
        assertEquals(1, PlayerGestureTracker.releaseDirection(-40f, -700f, 1_000, true, true));
        // Downward move with upward velocity is not a next flick and not far enough for previous.
        assertEquals(0, PlayerGestureTracker.releaseDirection(-40f, 0f, 1_000, true, true));
        assertEquals(0, PlayerGestureTracker.releaseDirection(-40f, -400f, 1_000, true, true));
        assertEquals(0, PlayerGestureTracker.releaseDirection(-15f, -2_000f, 1_000, true, true)); // below min flick drag
        // Previous flick mirrors the direction.
        assertEquals(-1, PlayerGestureTracker.releaseDirection(40f, 700f, 1_000, true, true));
        // No target in flick direction springs back.
        assertEquals(0, PlayerGestureTracker.releaseDirection(-40f, -700f, 1_000, false, true));
    }

    @Test
    public void trackerMeasuresFlickVelocityAndDecaysAfterPause() {
        PlayerGestureTracker tracker = new PlayerGestureTracker();
        tracker.shortsDown(100f, 600f, 1_000L);
        tracker.shortsMove(100f, 580f, 1_016L, 24f);
        tracker.shortsMove(100f, 550f, 1_032L, 24f);
        assertTrue(tracker.shortsVelocityY(1_040L) < -500f);

        tracker.shortsMove(100f, 548f, 1_200L, 24f); // pause before release: no stale fling
        assertEquals(0f, tracker.shortsVelocityY(1_220L), 0.01f);
        assertEquals(0f, tracker.shortsVelocityY(1_400L), 0.01f);
        tracker.shortsEnd();
        assertEquals(0f, tracker.shortsVelocityY(1_032L), 0.01f);
    }

    @Test
    public void overlayTapIsCancelledByDragOrCancelOrTimeout() {
        PlayerGestureTracker tracker = new PlayerGestureTracker();
        tracker.overlayDown(50f, 50f, 1_000L, true);
        assertFalse(tracker.overlayMove(55f, 55f, 30f));
        assertTrue(tracker.overlayMove(90f, 50f, 30f));
        assertFalse(tracker.overlayUpIsTap(1_100L));

        tracker.overlayDown(50f, 50f, 2_000L, true);
        assertTrue(tracker.overlayUpIsTap(2_200L));
        assertFalse(tracker.overlayUpIsTap(2_210L)); // already consumed

        tracker.overlayDown(50f, 50f, 3_000L, true);
        tracker.overlayCancel();
        assertFalse(tracker.overlayUpIsTap(3_100L));

        tracker.overlayDown(50f, 50f, 4_000L, true);
        assertFalse(tracker.overlayUpIsTap(4_500L)); // too slow for a tap
    }

    @Test
    public void stripSwipeUpNeedsVideoStartAndMostlyVerticalMove() {
        PlayerGestureTracker tracker = new PlayerGestureTracker();
        tracker.stripDown(100f, 300f, true);
        assertTrue(tracker.stripUp(110f, 180f, 50f));
        assertFalse(tracker.stripUp(110f, 180f, 50f)); // UP only counts once

        tracker.stripDown(100f, 300f, true);
        assertFalse(tracker.stripUp(250f, 180f, 50f)); // too horizontal

        tracker.stripDown(100f, 300f, true);
        assertFalse(tracker.stripUp(100f, 270f, 50f)); // not far enough

        tracker.stripDown(100f, 300f, false); // started below the video
        assertFalse(tracker.stripUp(100f, 100f, 50f));

        tracker.stripDown(100f, 300f, true);
        tracker.stripCancel();
        assertFalse(tracker.stripUp(100f, 100f, 50f));
    }
}
