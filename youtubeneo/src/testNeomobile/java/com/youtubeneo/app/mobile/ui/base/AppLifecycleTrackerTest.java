package com.youtubeneo.app.mobile.ui.base;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Test;

public class AppLifecycleTrackerTest {
    @Before
    public void setUp() {
        AppLifecycleTracker.resetForTesting();
    }

    @Test
    public void singleStartedActivityMeansLeavingApp() {
        AppLifecycleTracker.onActivityStarted();
        // Called from the only started Activity's onStop, before its onActivityStopped callback.
        assertFalse(AppLifecycleTracker.hasOtherStartedActivity());
        AppLifecycleTracker.onActivityStopped();
    }

    @Test
    public void secondStartedActivityMeansInAppNavigation() {
        AppLifecycleTracker.onActivityStarted();
        AppLifecycleTracker.onActivityStarted();
        assertTrue(AppLifecycleTracker.hasOtherStartedActivity());
        AppLifecycleTracker.onActivityStopped();
        assertFalse(AppLifecycleTracker.hasOtherStartedActivity());
        AppLifecycleTracker.onActivityStopped();
    }

    @Test
    public void counterNeverGoesNegative() {
        AppLifecycleTracker.onActivityStopped();
        AppLifecycleTracker.onActivityStarted();
        assertFalse(AppLifecycleTracker.hasOtherStartedActivity());
        AppLifecycleTracker.onActivityStopped();
        AppLifecycleTracker.onActivityStopped();
        AppLifecycleTracker.onActivityStarted();
        assertFalse(AppLifecycleTracker.hasOtherStartedActivity());
    }
}
