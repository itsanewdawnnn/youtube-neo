package com.youtubeneo.app.mobile.ui.channel;

/**
 * E-45: the channel sort highlight has two positions: the option the user asked for and the
 * option whose result is actually shown. A failed request rolls the requested index back to the
 * applied one without touching the list on screen.
 */
final class ChannelSortState {
    private int mRequested;
    private int mApplied;

    int requested() {
        return mRequested;
    }

    int applied() {
        return mApplied;
    }

    void reset() {
        mRequested = 0;
        mApplied = 0;
    }

    void select(int idx) {
        mRequested = idx;
    }

    void markApplied(int idx) {
        mApplied = idx;
        mRequested = idx;
    }

    /** Request failed: highlight returns to the sort whose result is still on screen. */
    int rollback() {
        mRequested = mApplied;
        return mRequested;
    }
}
