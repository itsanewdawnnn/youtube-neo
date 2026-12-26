package com.youtubeneo.app.mobile.ui.playback;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.youtubeneo.app.common.exoplayer.PlaybackEngineRetentionPolicy;

import org.junit.Test;

public class PlaybackEngineRetentionPolicyTest {
    // enabled, hasLiveEngine, finishing, changingConfigurations, blocked, soundMode
    @Test
    public void retainsAcrossSystemDestroyOfStoppedBackgroundActivity() {
        assertTrue(PlaybackEngineRetentionPolicy.shouldRetainOnDestroy(
                true, true, false, false, true, true));
    }

    @Test
    public void retainsPausedBackgroundSessionForNotification() {
        assertTrue(PlaybackEngineRetentionPolicy.shouldRetainOnDestroy(
                true, true, false, false, true, true));
        assertTrue(PlaybackEngineRetentionPolicy.shouldRetainOnDestroy(
                true, true, false, false, false, true));
    }

    @Test
    public void retainsAcrossConfigurationChangeEvenWhilePlayingForeground() {
        assertTrue(PlaybackEngineRetentionPolicy.shouldRetainOnDestroy(
                true, true, false, true, false, false));
    }

    @Test
    public void explicitCloseReleasesEngine() {
        assertFalse(PlaybackEngineRetentionPolicy.shouldRetainOnDestroy(
                true, true, true, false, false, true));
        assertFalse(PlaybackEngineRetentionPolicy.shouldRetainOnDestroy(
                true, true, true, true, true, true));
    }

    @Test
    public void disabledRetentionAndMissingEngineNeverRetain() {
        assertFalse(PlaybackEngineRetentionPolicy.shouldRetainOnDestroy(
                false, true, false, true, true, true));
        assertFalse(PlaybackEngineRetentionPolicy.shouldRetainOnDestroy(
                true, false, false, false, true, true));
    }

    @Test
    public void nonRelevantDestroyWithoutSessionSupportDoesNotRetain() {
        assertFalse(PlaybackEngineRetentionPolicy.shouldRetainOnDestroy(
                true, true, false, false, false, false));
    }
}
