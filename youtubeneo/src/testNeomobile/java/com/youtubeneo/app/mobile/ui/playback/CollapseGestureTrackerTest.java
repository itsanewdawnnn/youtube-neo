package com.youtubeneo.app.mobile.ui.playback;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Tests for the swipe-down-to-mini-player tracker. */
public class CollapseGestureTrackerTest {
    private static final float SLOP = 24f;

    @Test
    public void startsDraggingOnlyAfterSlopAndDownwardSlope() {
        CollapseGestureTracker tracker = new CollapseGestureTracker();
        tracker.down(100f, 400f, 1_000L);

        assertFalse(tracker.move(100f, 415f, 1_016L, SLOP)); // inside slop
        assertFalse(tracker.isDragging());

        assertFalse(tracker.move(180f, 460f, 1_032L, SLOP)); // diagonal: sideways dominates
        assertFalse(tracker.isDragging());

        assertTrue(tracker.move(110f, 460f, 1_048L, SLOP));
        assertTrue(tracker.isDragging());
        assertEquals(60f, tracker.deltaY(460f), 0.01f);
        assertEquals(0f, tracker.dragTranslationY(460f), 0.01f);
        assertEquals(40f, tracker.dragTranslationY(500f), 0.01f);
    }

    @Test
    public void dragStartsWithoutSlopJumpAndFollowsFingerOneToOne() {
        CollapseGestureTracker tracker = new CollapseGestureTracker();
        tracker.down(100f, 400f, 1_000L);
        assertTrue(tracker.move(100f, 426f, 1_016L, SLOP));
        assertEquals(0f, tracker.dragTranslationY(426f), 0.01f);
        assertEquals(74f, tracker.dragTranslationY(500f), 0.01f);
        assertEquals(0f, tracker.dragTranslationY(410f), 0.01f);
    }

    @Test
    public void wrongWayCancelsCandidate() {
        CollapseGestureTracker tracker = new CollapseGestureTracker();
        tracker.down(100f, 400f, 1_000L);

        assertTrue(tracker.movedWrongWay(100f, 360f, SLOP)); // upward
        assertTrue(tracker.movedWrongWay(160f, 390f, SLOP)); // sideways
        assertFalse(tracker.movedWrongWay(105f, 420f, SLOP)); // small / downward
    }

    @Test
    public void velocityIsSmoothedAndGoesStaleAfterPause() {
        CollapseGestureTracker tracker = new CollapseGestureTracker();
        tracker.down(100f, 400f, 1_000L);
        tracker.move(100f, 420f, 1_016L, SLOP);
        tracker.move(100f, 460f, 1_032L, SLOP);
        assertTrue(tracker.velocityY(1_040L) > 500f);

        tracker.move(100f, 461f, 1_200L, SLOP); // stopped before lifting
        assertEquals(0f, tracker.velocityY(1_220L), 0.01f);

        tracker.cancel();
        assertFalse(tracker.isDragging());
        assertEquals(0f, tracker.velocityY(1_032L), 0.01f);
    }
}
