package com.youtubeneo.app.mobile.ui.playback;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Lifecycle separation between the player UI and the background audio session. */
public class PlaybackLifecyclePolicyTest {
    @Test
    public void stopToBackgroundKeepsSessionEvenWithoutOnUserLeaveHint() {
        // Home / Recents / app switch: only this Activity was started, not finishing.
        assertTrue(PlaybackLifecyclePolicy.shouldKeepEngineOnStop(
                true, false, false, false, false, false));
    }

    @Test
    public void inAppNavigationDoesNotBlockBackgroundGuard() {
        assertFalse(PlaybackLifecyclePolicy.shouldKeepEngineOnStop(
                true, false, false, false, true, false));
        assertFalse(PlaybackLifecyclePolicy.shouldKeepEngineOnStop(
                true, false, false, false, false, true));
    }

    @Test
    public void explicitClosePipMiniPlayerAndOtherModesAreUntouched() {
        assertFalse(PlaybackLifecyclePolicy.shouldKeepEngineOnStop(
                true, true, false, false, false, false));
        assertFalse(PlaybackLifecyclePolicy.shouldKeepEngineOnStop(
                true, false, true, false, false, false));
        assertFalse(PlaybackLifecyclePolicy.shouldKeepEngineOnStop(
                true, false, false, true, false, false));
        assertFalse(PlaybackLifecyclePolicy.shouldKeepEngineOnStop(
                false, false, false, false, false, false));
    }

    @Test
    public void returningForegroundResumesOnlyLiveBackgroundSession() {
        assertTrue(PlaybackLifecyclePolicy.shouldResumePlayerOnForeground(
                true, true, false, false));
        assertFalse(PlaybackLifecyclePolicy.shouldResumePlayerOnForeground(
                false, true, false, false));
        assertFalse(PlaybackLifecyclePolicy.shouldResumePlayerOnForeground(
                true, false, false, false));
        assertFalse(PlaybackLifecyclePolicy.shouldResumePlayerOnForeground(
                true, true, true, false));
        assertFalse(PlaybackLifecyclePolicy.shouldResumePlayerOnForeground(
                true, true, false, true));
    }
}
