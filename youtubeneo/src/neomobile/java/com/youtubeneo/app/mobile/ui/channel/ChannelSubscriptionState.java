package com.youtubeneo.app.mobile.ui.channel;

/**
 * E-44: subscription toggle state. The UI flips optimistically on click; a failed request rolls
 * the state back to the value before the click, and metadata can confirm the real value later.
 */
final class ChannelSubscriptionState {
    private boolean mSubscribed;

    boolean isSubscribed() {
        return mSubscribed;
    }

    void reset(boolean subscribed) {
        mSubscribed = subscribed;
    }

    /** Starts an optimistic toggle and returns the target state sent to the server. */
    boolean beginToggle() {
        mSubscribed = !mSubscribed;
        return mSubscribed;
    }

    /** Server confirmed a state (subscribe/unsubscribe response or metadata). */
    void confirm(boolean subscribed) {
        mSubscribed = subscribed;
    }

    /** Request for {@code attempted} failed: return to the opposite, confirmed state. */
    boolean rollback(boolean attempted) {
        mSubscribed = !attempted;
        return mSubscribed;
    }
}
