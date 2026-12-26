package com.youtubeneo.app.mobile.ui.playback;

import com.youtubeneo.app.mobile.ui.miniplayer.MiniPlayerGesturePolicy;

/**
 * Tracks the downward drag that minimises the regular phone player into the mini-player.
 *
 * Candidates receive no DOWN capture (taps, seek bar and scroll stay untouched); the tracker only
 * reports when the move is past the touch slop and mostly downward. Once dragging, velocity is
 * sampled like the Shorts pager so a quick flick also commits. Pure state for unit tests.
 */
final class CollapseGestureTracker {
    private static final long VELOCITY_STALE_MS = 120;
    private static final long VELOCITY_SAMPLE_MAX_MS = 120;

    private float mDownX;
    private float mDownY;
    private boolean mDragging;
    private float mLastY;
    private long mLastTime;
    private float mVelocityY;
    private float mSlop;

    void down(float x, float y, long now) {
        mDownX = x;
        mDownY = y;
        mDragging = false;
        mLastY = y;
        mLastTime = now;
        mVelocityY = 0f;
        mSlop = 0f;
    }

    /** Returns true once the touch is a downward drag; samples velocity on every move. */
    boolean move(float x, float y, long now, float touchSlop) {
        long dt = now - mLastTime;
        if (dt > 0 && dt <= VELOCITY_SAMPLE_MAX_MS) {
            float instant = (y - mLastY) * 1000f / dt;
            mVelocityY = mVelocityY == 0f ? instant : mVelocityY * 0.4f + instant * 0.6f;
        } else if (dt > VELOCITY_SAMPLE_MAX_MS) {
            mVelocityY = 0f;
        }
        mLastY = y;
        mLastTime = now;

        if (!mDragging && MiniPlayerGesturePolicy.isDragStart(x - mDownX, y - mDownY, touchSlop)) {
            mDragging = true;
            mSlop = y - mDownY;
        }
        return mDragging;
    }

    /** True when a not-yet-dragging touch has clearly gone the wrong way (up or sideways). */
    boolean movedWrongWay(float x, float y, float touchSlop) {
        float dy = y - mDownY;
        float dx = x - mDownX;
        return dy < -touchSlop || (Math.abs(dx) > touchSlop && Math.abs(dx) >= Math.abs(dy));
    }

    boolean isDragging() {
        return mDragging;
    }

    float deltaY(float y) {
        return y - mDownY;
    }

    /** Visual offset for the player during the drag: starts at zero, without the slop jump. */
    float dragTranslationY(float y) {
        return Math.max(0f, y - mDownY - mSlop);
    }

    float velocityY(long now) {
        if (now - mLastTime > VELOCITY_STALE_MS) {
            return 0f;
        }
        return mVelocityY;
    }

    void cancel() {
        mDragging = false;
        mVelocityY = 0f;
    }
}
