package com.youtubeneo.app.mobile.ui.search;

/**
 * E-43: trailing toolbar button visibility. Typing updates these through the TextWatcher, and
 * programmatic updates (tag pick, voice result, presenter startSearch) must use the same rules.
 */
final class SearchFieldPolicy {
    private SearchFieldPolicy() {}

    static boolean showClear(int length) {
        return length > 0;
    }

    static boolean showVoice(int length) {
        return length <= 0;
    }

    static boolean showFilter(boolean submitted, int length) {
        return submitted && length > 0;
    }
}
