package com.youtubeneo.app.mobile.ui.playback;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/** E-24 regression: Shorts swipe transition / loop poster controller extracted from the fragment. */
public class ShortsTransitionControllerTest {
    @Test
    public void frameTransitionFinishesWhenNewShortIsPlaying() {
        FakeScheduler scheduler = new FakeScheduler();
        FakeHost host = new FakeHost();
        ShortsTransitionController controller = new ShortsTransitionController(scheduler, host);

        host.videoId = "A";
        controller.awaitFrame("A");
        assertTrue(controller.isAwaitingFrame());

        scheduler.advance(100);
        assertEquals(0, host.finishCount);

        host.videoId = "B";
        scheduler.advance(ShortsTransitionController.POLL_MS);
        assertEquals(0, host.finishCount); // switched but not playing yet

        host.playing = true;
        scheduler.advance(ShortsTransitionController.POLL_MS);
        assertEquals(1, host.finishCount);
        assertFalse(controller.isAwaitingFrame());
        assertEquals(0, scheduler.pendingCount());
    }

    @Test
    public void frameTransitionTimeoutRestoresSameVideoThenFinishes() {
        FakeScheduler scheduler = new FakeScheduler();
        FakeHost host = new FakeHost();
        ShortsTransitionController controller = new ShortsTransitionController(scheduler, host);

        host.videoId = "A";
        controller.awaitFrame("A");
        scheduler.advance(ShortsTransitionController.TIMEOUT_MS - 1);
        assertEquals(0, host.finishCount);
        assertEquals(0, host.sameVideoTimeouts);

        scheduler.advance(1);
        assertEquals(1, host.finishCount);
        assertEquals(1, host.sameVideoTimeouts);
        assertFalse(controller.isAwaitingFrame());
    }

    @Test
    public void frameTimeoutDoesNotResetWhenANewShortArrived() {
        FakeScheduler scheduler = new FakeScheduler();
        FakeHost host = new FakeHost();
        ShortsTransitionController controller = new ShortsTransitionController(scheduler, host);

        host.videoId = "A";
        controller.awaitFrame("A");
        host.videoId = "B"; // arrived, but still buffering at the timeout
        scheduler.advance(ShortsTransitionController.TIMEOUT_MS);
        assertEquals(1, host.finishCount);
        assertEquals(0, host.sameVideoTimeouts);
    }

    @Test
    public void cancelFrameDropsCallbacksAndRapidAwaitResetsDeadline() {
        FakeScheduler scheduler = new FakeScheduler();
        FakeHost host = new FakeHost();
        ShortsTransitionController controller = new ShortsTransitionController(scheduler, host);

        host.videoId = "A";
        controller.awaitFrame("A");
        scheduler.advance(2_000);
        controller.awaitFrame("B"); // new swipe before the old timeout
        host.videoId = "C";
        host.playing = true;
        scheduler.advance(ShortsTransitionController.POLL_MS);
        assertEquals(1, host.finishCount);
        assertFalse(controller.isAwaitingFrame());
        assertEquals(0, scheduler.pendingCount());

        controller.awaitFrame("C");
        controller.cancelFrame();
        assertFalse(controller.isAwaitingFrame());
        assertEquals(0, scheduler.pendingCount());
        scheduler.advance(ShortsTransitionController.TIMEOUT_MS * 2);
        assertEquals(1, host.finishCount);
    }

    @Test
    public void loopCoverShowsPosterThenHidesWhenPlayingPastSeekThreshold() {
        FakeScheduler scheduler = new FakeScheduler();
        FakeHost host = new FakeHost();
        ShortsTransitionController controller = new ShortsTransitionController(scheduler, host);

        host.playing = false;
        host.positionMs = 0;
        controller.beginLoopIfNeeded(true, 0);
        assertTrue(controller.isAwaitingLoop());
        assertEquals(1, host.loopPosterShows);
        assertEquals(0, host.loopFinished);

        scheduler.advance(ShortsTransitionController.POLL_MS * 4);
        assertEquals(0, host.loopFinished);

        host.playing = true;
        host.positionMs = 51;
        scheduler.advance(ShortsTransitionController.POLL_MS);
        assertEquals(1, host.loopFinished);
        assertFalse(controller.isAwaitingLoop());
        assertEquals(0, scheduler.pendingCount());
    }

    @Test
    public void loopCoverTimeoutsAndIgnoresNonShortsHighPositionOrSwipe() {
        FakeScheduler scheduler = new FakeScheduler();
        FakeHost host = new FakeHost();
        ShortsTransitionController controller = new ShortsTransitionController(scheduler, host);

        controller.beginLoopIfNeeded(false, 0);
        assertFalse(controller.isAwaitingLoop());
        controller.beginLoopIfNeeded(true, 500);
        assertFalse(controller.isAwaitingLoop());
        assertEquals(0, host.loopPosterShows);

        controller.beginLoopIfNeeded(true, 0);
        controller.beginLoopIfNeeded(true, 0); // duplicate restart: one cover only
        assertEquals(1, host.loopPosterShows);

        scheduler.advance(ShortsTransitionController.TIMEOUT_MS);
        assertEquals(1, host.loopFinished);

        // During a swipe transition the loop cover must not start.
        host.videoId = "A";
        controller.awaitFrame("A");
        controller.beginLoopIfNeeded(true, 0);
        assertFalse(controller.isAwaitingLoop());
        assertEquals(1, host.loopPosterShows);
    }

    @Test
    public void pauseCancelsBothPendingTransitions() {
        FakeScheduler scheduler = new FakeScheduler();
        FakeHost host = new FakeHost();
        ShortsTransitionController controller = new ShortsTransitionController(scheduler, host);

        host.videoId = "A";
        controller.awaitFrame("A");
        controller.onPause();
        assertFalse(controller.isAwaitingFrame());
        assertEquals(0, scheduler.pendingCount());

        controller.beginLoopIfNeeded(true, 0);
        controller.onPause();
        assertFalse(controller.isAwaitingLoop());
        assertEquals(0, scheduler.pendingCount());
        scheduler.advance(ShortsTransitionController.TIMEOUT_MS * 2);
        assertEquals(0, host.finishCount);
        assertEquals(0, host.loopFinished);
    }

    private static final class FakeHost implements ShortsTransitionController.Host {
        String videoId = "A";
        boolean playing;
        long positionMs;
        int finishCount;
        int sameVideoTimeouts;
        int loopPosterShows;
        int loopFinished;

        @Override public String currentVideoId() { return videoId; }
        @Override public boolean isPlaying() { return playing; }
        @Override public long getPositionMs() { return positionMs; }
        @Override public void showLoopPoster() { loopPosterShows++; }
        @Override public void onLoopFinished() { loopFinished++; }
        @Override public void onTransitionFinished() { finishCount++; }
        @Override public void onTransitionTimedOutOnSameVideo() { sameVideoTimeouts++; }
    }

    private static final class FakeScheduler implements ShortsTransitionController.Scheduler {
        private static final class Task {
            final Runnable runnable;
            final long due;
            Task(Runnable runnable, long due) {
                this.runnable = runnable;
                this.due = due;
            }
        }

        private final List<Task> mTasks = new ArrayList<>();
        private long mNow;

        @Override
        public void postDelayed(Runnable runnable, long delayMs) {
            mTasks.add(new Task(runnable, mNow + delayMs));
        }

        @Override
        public void removeCallbacks(Runnable runnable) {
            for (Iterator<Task> it = mTasks.iterator(); it.hasNext(); ) {
                if (it.next().runnable == runnable) {
                    it.remove();
                }
            }
        }

        int pendingCount() {
            return mTasks.size();
        }

        void advance(long ms) {
            long target = mNow + ms;
            while (true) {
                Task next = null;
                for (Task task : mTasks) {
                    if (task.due <= target && (next == null || task.due < next.due)) {
                        next = task;
                    }
                }
                if (next == null) {
                    break;
                }
                mTasks.remove(next);
                mNow = next.due;
                next.runnable.run();
            }
            mNow = target;
        }
    }
}
