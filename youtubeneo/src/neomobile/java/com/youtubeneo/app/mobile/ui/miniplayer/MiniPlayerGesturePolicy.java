package com.youtubeneo.app.mobile.ui.miniplayer;

/**
 * Pure decisions for the swipe-down-to-mini-player gesture (YouTube-style collapse).
 *
 * The gesture is the touch equivalent of Back in the phone player: a downward drag on a regular
 * video in portrait minimises the player into the mini-player bar. Shorts, PiP, the mini-player
 * setting being off, a touch that starts on a control (seek bar, buttons) or on the panel below
 * the video never starts the gesture. Kept free of Android types so it unit-tests on the JVM.
 */
public final class MiniPlayerGesturePolicy {
    /** A drag starts only when mostly vertical: downward movement exceeds horizontal by 1.5x. */
    static final float START_SLOPE = 1.5f;
    /** Release commits after dragging 25 % of the screen height. */
    static final float COMMIT_FRACTION = 0.25f;
    /** Or a faster flick: at least 8 % of the height and 0.8 screen-heights per second. */
    static final float FLING_MIN_FRACTION = 0.08f;
    static final float FLING_VELOCITY_PER_SEC = 0.8f;

    private MiniPlayerGesturePolicy() {}

    /**
     * Whether a touch on the player may begin the collapse gesture.
     * Same inputs as {@link MiniPlayerPolicy#shouldMinimise} (so Back and the gesture always
     * agree), plus where the touch landed.
     */
    public static boolean canStart(boolean enabled, boolean hasVideo, boolean isShorts,
                                   boolean inPip, boolean engineInitialized, boolean portrait,
                                   boolean touchOnVideo, boolean onControl, boolean sheetOpen) {
        if (!portrait || !touchOnVideo || onControl || sheetOpen) {
            return false;
        }
        return MiniPlayerPolicy.shouldMinimise(enabled, hasVideo, isShorts, inPip, engineInitialized);
    }

    /** Whether the drag has moved past the touch slop in a mostly vertical downward direction. */
    public static boolean isDragStart(float dx, float dy, float touchSlop) {
        return dy > touchSlop && dy > START_SLOPE * Math.abs(dx);
    }

    /**
     * Whether releasing the drag should minimise. A long drag commits; a short fast downward
     * flick also commits; anything else springs back.
     */
    public static boolean shouldCommit(float dy, float velocityY, int height, float touchSlop) {
        if (height <= 0 || dy <= touchSlop) {
            return false;
        }
        if (dy >= height * COMMIT_FRACTION) {
            return true;
        }
        return dy >= height * FLING_MIN_FRACTION
                && velocityY >= height * FLING_VELOCITY_PER_SEC;
    }
}
