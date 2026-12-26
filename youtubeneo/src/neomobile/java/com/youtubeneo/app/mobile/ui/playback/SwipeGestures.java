package com.youtubeneo.app.mobile.ui.playback;

import android.app.Activity;
import android.view.MotionEvent;
import android.view.ViewConfiguration;

/**
 * Swipe gestures in the full-screen phone player (landscape or upright full screen):
 * <ul>
 *   <li>swipe down on the video (left or right side) exits full screen;</li>
 *   <li>swipe up does nothing;</li>
 *   <li>horizontal swipes are disabled (they do nothing).</li>
 * </ul>
 * Brightness (left) and volume (right) swipes were removed: the player no longer changes the
 * screen brightness or the media volume on a vertical drag.
 *
 * A touch that might become a swipe holds its DOWN back (controls would otherwise tickle on
 * touch-down). A tap is replayed through the normal touch path with its original timestamps, so
 * single tap, double-tap seek and Tap to pause keep working. Once a gesture is classified as a
 * vertical or horizontal drag it is consumed and never reaches the controls.
 */
final class SwipeGestures {
    /** Re-dispatches an event through the player's normal (non-swipe) touch handling. */
    interface Router {
        boolean route(MotionEvent event);
    }

    /** Called when the user completes a downward swipe. */
    interface Host {
        void onSwipeDown();
    }

    private static final int IDLE = 0;
    private static final int PENDING = 1;
    private static final int SWIPING = 2;
    private static final int IGNORED = 3;
    private static final float MIN_SWIPE_DP = 64f;

    private final int mSlop;
    private final int mMinSwipePx;
    private int mState = IDLE;
    private MotionEvent mDown;
    private float mDownX;
    private float mDownY;

    static SwipeGestures create(Activity activity) {
        return new SwipeGestures(activity);
    }

    private SwipeGestures(Activity activity) {
        mSlop = ViewConfiguration.get(activity).getScaledTouchSlop();
        mMinSwipePx = (int) (MIN_SWIPE_DP * activity.getResources().getDisplayMetrics().density);
    }

    /** Whether a touch sequence is being held back or swiped. */
    boolean isActive() {
        return mState != IDLE;
    }

    /** A DOWN in the full-screen video area: hold it until the gesture shows what it is. */
    boolean start(MotionEvent down) {
        reset();
        mDown = MotionEvent.obtain(down);
        mDownX = down.getX();
        mDownY = down.getY();
        mState = PENDING;
        return true;
    }

    /** The rest of a held or swiping gesture. */
    boolean handle(MotionEvent event, Router router, Host host) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_MOVE: {
                if (mState == SWIPING || mState == IGNORED) {
                    return true;
                }
                float dx = Math.abs(event.getX() - mDownX);
                float dy = Math.abs(event.getY() - mDownY);
                if (dy > mSlop && dy >= dx) {
                    // Vertical drag: down exits full screen on release, up does nothing.
                    mState = SWIPING;
                } else if (dx > mSlop && dx > dy) {
                    // Horizontal swipes are disabled: swallow the drag so nothing reacts to it.
                    mState = IGNORED;
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
                if (mState == SWIPING) {
                    float dy = event.getY() - mDownY;
                    reset();
                    if (dy >= mMinSwipePx) {
                        host.onSwipeDown();
                    }
                    return true;
                }
                if (mState == IGNORED) {
                    reset();
                    return true;
                }
                return replay(event, router); // a tap (or the second tap of a double tap)
            case MotionEvent.ACTION_POINTER_DOWN:
                if (mState == PENDING) {
                    return replay(event, router); // multi-touch (pinch) isn't a swipe
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                reset();
                return true;
            default:
                return true;
        }
    }

    /** Drop a held or swiping gesture without replaying it (a pinch or hold took over). */
    void cancel() {
        reset();
    }

    /** Hand the held DOWN and this event to the normal touch path. */
    private boolean replay(MotionEvent event, Router router) {
        MotionEvent down = mDown;
        mDown = null;
        mState = IDLE;
        boolean consumed = false;
        if (down != null) {
            consumed = router.route(down);
            down.recycle();
        }
        return router.route(event) || consumed;
    }

    private void reset() {
        mState = IDLE;
        if (mDown != null) {
            mDown.recycle();
            mDown = null;
        }
    }
}
