package com.youtubeneo.app.mobile.ui.playback;

/**
 * E-24: phone player gesture state extracted from {@link MobilePlaybackFragment}.
 * Holds the raw down position/time, drag state and tap candidates for the Shorts pager,
 * the overlay "tap empty video to hide controls" path and the strip swipe-up gesture.
 * It makes only decisions; the fragment still owns views, handlers and playback calls.
 */
final class PlayerGestureTracker {
    static final long TAP_TIMEOUT_MS = 350;
    /** Commit after a drag of 8% of the page (was 15%, which felt too stiff on phones). */
    private static final float RELEASE_FRACTION = 0.08f;
    /** A short flick can commit too: 2.5% minimum drag and 55% of page height per second. */
    private static final float FLING_MIN_DISTANCE_FRACTION = 0.025f;
    private static final float FLING_VELOCITY_FRACTION_PER_SEC = 0.55f;
    /** A pause before lifting the finger means the gesture is a drag, not a fling. */
    private static final long VELOCITY_STALE_MS = 120;
    private static final long VELOCITY_SAMPLE_MAX_MS = 120;

    enum DragResult { NONE, STARTED, DRAGGING }

    // Shorts pager.
    private float mShortsDownX;
    private float mShortsDownY;
    private long mShortsDownTime;
    private boolean mShortsDragging;
    private long mLastShortsTapTime;
    private float mShortsLastY;
    private long mShortsLastMoveTime;
    private float mShortsVelocityY; // px per second, negative when moving up

    // Non-Shorts overlay tap while controls are showing.
    private boolean mOverlayTapCandidate;
    private float mOverlayDownX;
    private float mOverlayDownY;
    private long mOverlayDownTime;

    // Portrait strip swipe-up (Modern / Tap to pause styles).
    private float mStripDownX;
    private float mStripDownY;
    private boolean mStripDownInVideo;

    void shortsDown(float x, float y, long now) {
        mShortsDownX = x;
        mShortsDownY = y;
        mShortsDownTime = now;
        mShortsDragging = false;
        mShortsLastY = y;
        mShortsLastMoveTime = now;
        mShortsVelocityY = 0f;
    }

    DragResult shortsMove(float x, float y, long now, float threshold) {
        long dt = now - mShortsLastMoveTime;
        if (dt > 0 && dt <= VELOCITY_SAMPLE_MAX_MS) {
            float instantVelocity = (y - mShortsLastY) * 1000f / dt;
            mShortsVelocityY = mShortsVelocityY == 0f
                    ? instantVelocity
                    : mShortsVelocityY * 0.4f + instantVelocity * 0.6f;
        } else if (dt > VELOCITY_SAMPLE_MAX_MS) {
            mShortsVelocityY = 0f;
        }
        mShortsLastY = y;
        mShortsLastMoveTime = now;

        float dy = y - mShortsDownY;
        float dx = x - mShortsDownX;
        // Start dragging only for a mostly vertical move so taps and buttons stay responsive.
        if (!mShortsDragging && Math.abs(dy) > threshold && Math.abs(dy) > Math.abs(dx)) {
            mShortsDragging = true;
            return DragResult.STARTED;
        }
        return mShortsDragging ? DragResult.DRAGGING : DragResult.NONE;
    }

    float shortsVelocityY(long now) {
        if (now - mShortsLastMoveTime > VELOCITY_STALE_MS) {
            return 0f;
        }
        return mShortsVelocityY;
    }

    boolean isShortsDragging() {
        return mShortsDragging;
    }

    float shortsDeltaY(float y) {
        return y - mShortsDownY;
    }

    boolean shortsUpIsTap(float x, float y, long now, float threshold) {
        return Math.abs(y - mShortsDownY) < threshold
                && Math.abs(x - mShortsDownX) < threshold
                && now - mShortsDownTime < TAP_TIMEOUT_MS;
    }

    void shortsEnd() {
        mShortsDragging = false;
        mShortsVelocityY = 0f;
    }

    /** Returns true when this tap is within the double-tap window of the previous tap. */
    boolean registerShortsTap(long now, long doubleTapTimeout) {
        boolean doubleTap = now - mLastShortsTapTime <= doubleTapTimeout;
        mLastShortsTapTime = now;
        return doubleTap;
    }

    /**
     * True when the drag would commit to a page if a target existed in that direction (same
     * thresholds as {@link #releaseDirection}). Used to tell "the user swiped" from "the user
     * tapped" when the target is missing at release time.
     */
    static boolean passesReleaseThreshold(float dy, float velocityY, int pageHeight) {
        if (pageHeight <= 0) {
            return false;
        }
        float distanceThreshold = pageHeight * RELEASE_FRACTION;
        float flingMinDistance = pageHeight * FLING_MIN_DISTANCE_FRACTION;
        float flingVelocityThreshold = pageHeight * FLING_VELOCITY_FRACTION_PER_SEC;
        return Math.abs(dy) > distanceThreshold
                || (Math.abs(dy) > flingMinDistance && Math.abs(velocityY) > flingVelocityThreshold);
    }

    /** +1 = commit next, -1 = commit previous, 0 = spring back. */
    static int releaseDirection(float dy, float velocityY, int pageHeight, boolean canNext, boolean canPrevious) {
        if (pageHeight <= 0) {
            return 0;
        }
        float distanceThreshold = pageHeight * RELEASE_FRACTION;
        float flingMinDistance = pageHeight * FLING_MIN_DISTANCE_FRACTION;
        float flingVelocityThreshold = pageHeight * FLING_VELOCITY_FRACTION_PER_SEC;
        boolean next = canNext && (dy < -distanceThreshold
                || (dy < -flingMinDistance && velocityY < -flingVelocityThreshold));
        boolean previous = canPrevious && (dy > distanceThreshold
                || (dy > flingMinDistance && velocityY > flingVelocityThreshold));
        if (next == previous) {
            return 0;
        }
        return next ? 1 : -1;
    }

    void overlayDown(float x, float y, long now, boolean tapCandidate) {
        mOverlayTapCandidate = tapCandidate;
        mOverlayDownX = x;
        mOverlayDownY = y;
        mOverlayDownTime = now;
    }

    /** Clears the tap candidate once the finger moves past the drag threshold. */
    boolean overlayMove(float x, float y, float threshold) {
        if (mOverlayTapCandidate
                && (Math.abs(x - mOverlayDownX) > threshold || Math.abs(y - mOverlayDownY) > threshold)) {
            mOverlayTapCandidate = false;
            return true;
        }
        return false;
    }

    boolean overlayUpIsTap(long now) {
        boolean tap = mOverlayTapCandidate && now - mOverlayDownTime < TAP_TIMEOUT_MS;
        mOverlayTapCandidate = false;
        return tap;
    }

    void overlayCancel() {
        mOverlayTapCandidate = false;
    }

    void stripDown(float x, float y, boolean inVideo) {
        mStripDownX = x;
        mStripDownY = y;
        mStripDownInVideo = inVideo;
    }

    boolean stripUp(float x, float y, float minDy) {
        boolean candidate = mStripDownInVideo;
        mStripDownInVideo = false;
        if (!candidate) {
            return false;
        }
        float dy = y - mStripDownY;
        float dx = x - mStripDownX;
        return -dy > minDy && -dy > 2 * Math.abs(dx);
    }

    void stripCancel() {
        mStripDownInVideo = false;
    }

    void reset() {
        mShortsDragging = false;
        mShortsVelocityY = 0f;
        mOverlayTapCandidate = false;
        mStripDownInVideo = false;
        mLastShortsTapTime = 0;
    }
}
