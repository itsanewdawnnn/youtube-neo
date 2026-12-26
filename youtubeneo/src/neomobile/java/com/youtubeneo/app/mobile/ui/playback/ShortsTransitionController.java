package com.youtubeneo.app.mobile.ui.playback;

/**
 * E-24: Shorts poster/frame transition and loop-cover state extracted from
 * {@link MobilePlaybackFragment}. It owns the awaiting flags, the 50 ms frame poll and the 2.5 s
 * safety timeout; the fragment supplies playback state, the handler scheduler and the poster /
 * chrome / cache actions through {@link Host}. No views or Android framework calls live here.
 */
final class ShortsTransitionController {
    static final long POLL_MS = 50;
    static final long TIMEOUT_MS = 8000;

    interface Scheduler {
        void postDelayed(Runnable runnable, long delayMs);
        void removeCallbacks(Runnable runnable);
    }

    interface Host {
        String currentVideoId();
        boolean isPlaying();
        long getPositionMs();
        void showLoopPoster();
        void onLoopFinished();
        void onTransitionFinished();
        void onTransitionTimedOutOnSameVideo();
    }

    private Scheduler mScheduler;
    private Host mHost;
    private boolean mAwaitingFrame;
    private boolean mAwaitingLoop;
    private String mSwipeFromVideoId;

    private final Runnable mFramePoll = new Runnable() {
        @Override
        public void run() {
            if (!mAwaitingFrame) {
                return;
            }
            String id = mHost.currentVideoId();
            boolean switched = id != null && !id.equals(mSwipeFromVideoId);
            if (switched && mHost.isPlaying()) {
                finishFrame();
            } else {
                mScheduler.postDelayed(this, POLL_MS);
            }
        }
    };

    private final Runnable mFrameTimeout = () -> {
        String id = mHost.currentVideoId();
        if (id == null || id.equals(mSwipeFromVideoId)) {
            // Nothing new arrived: bring the current Short back on screen.
            mHost.onTransitionTimedOutOnSameVideo();
        }
        finishFrame();
    };

    private final Runnable mLoopPoll = new Runnable() {
        @Override
        public void run() {
            if (!mAwaitingLoop) {
                return;
            }
            if (mHost.isPlaying() && mHost.getPositionMs() > 50) {
                finishLoop();
            } else {
                mScheduler.postDelayed(this, POLL_MS);
            }
        }
    };

    private final Runnable mLoopTimeout = this::finishLoop;

    ShortsTransitionController(Scheduler scheduler, Host host) {
        mScheduler = scheduler;
        mHost = host;
    }

    /** Starts covering the loading surface until the swiped-to Short is rendering. */
    void awaitFrame(String fromVideoId) {
        mSwipeFromVideoId = fromVideoId;
        mAwaitingFrame = true;
        mScheduler.removeCallbacks(mFramePoll);
        mScheduler.removeCallbacks(mFrameTimeout);
        mScheduler.postDelayed(mFramePoll, POLL_MS);
        mScheduler.postDelayed(mFrameTimeout, TIMEOUT_MS);
    }

    /** Abandons an in-flight swipe transition (new drag started or layout changed). */
    void cancelFrame() {
        mAwaitingFrame = false;
        mScheduler.removeCallbacks(mFramePoll);
        mScheduler.removeCallbacks(mFrameTimeout);
    }

    /** Pauses the player: drop pending frame and loop polls; flags reset like a fresh start. */
    void onPause() {
        cancelFrame();
        cancelLoop();
    }

    boolean isAwaitingFrame() {
        return mAwaitingFrame;
    }

    boolean isAwaitingLoop() {
        return mAwaitingLoop;
    }

    /**
     * Covers a Shorts loop restart (position 0 via PLAYBACK_MODE_ONE) with the poster while the
     * surface briefly blanks. Ignored while a swipe transition or an earlier loop cover is pending.
     */
    void beginLoopIfNeeded(boolean shortsLayout, long positionMs) {
        if (!shortsLayout || positionMs >= 500L || mAwaitingFrame || mAwaitingLoop) {
            return;
        }
        mAwaitingLoop = true;
        mScheduler.removeCallbacks(mLoopPoll);
        mScheduler.removeCallbacks(mLoopTimeout);
        mHost.showLoopPoster();
        mScheduler.postDelayed(mLoopPoll, POLL_MS);
        mScheduler.postDelayed(mLoopTimeout, TIMEOUT_MS);
    }

    private void cancelLoop() {
        mAwaitingLoop = false;
        mScheduler.removeCallbacks(mLoopPoll);
        mScheduler.removeCallbacks(mLoopTimeout);
    }

    private void finishFrame() {
        mAwaitingFrame = false;
        mScheduler.removeCallbacks(mFramePoll);
        mScheduler.removeCallbacks(mFrameTimeout);
        mHost.onTransitionFinished();
    }

    private void finishLoop() {
        mAwaitingLoop = false;
        mScheduler.removeCallbacks(mLoopPoll);
        mScheduler.removeCallbacks(mLoopTimeout);
        mHost.onLoopFinished();
    }
}
