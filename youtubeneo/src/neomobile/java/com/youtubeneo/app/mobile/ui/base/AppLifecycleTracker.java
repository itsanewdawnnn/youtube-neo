package com.youtubeneo.app.mobile.ui.base;

/**
 * Counts this app's started Activities (updated from {@code ActivityLifecycleCallbacks}).
 * Used on an Activity's {@code onStop} to tell "the whole app went to background" (only this
 * Activity is started) from "another screen of this app opened on top" (two or more started).
 */
public final class AppLifecycleTracker {
    private static int sStartedActivities;

    private AppLifecycleTracker() {}

    public static synchronized void onActivityStarted() {
        sStartedActivities++;
    }

    public static synchronized void onActivityStopped() {
        if (sStartedActivities > 0) {
            sStartedActivities--;
        }
    }

    /** True when another app Activity is still started while the caller is in onStop. */
    public static synchronized boolean hasOtherStartedActivity() {
        return sStartedActivities > 1;
    }

    static synchronized void resetForTesting() {
        sStartedActivities = 0;
    }
}
