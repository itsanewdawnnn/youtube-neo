package com.youtubeneo.app.common.exoplayer;

/**
 * Decides when the phone player fragment must hand the live engine + MediaSession to the
 * retained session instead of releasing them in {@code onDestroy}.
 */
public final class PlaybackEngineRetentionPolicy {
    private PlaybackEngineRetentionPolicy() {}

    /**
     * Keep the session when the Activity is not finishing and the engine is still alive:
     * - configuration change (system recreates the Activity),
     * - system destroyed the stopped Activity while background audio/mini-player was active,
     * - or background mode is sound (session may be paused but must stay in the notification).
     */
    public static boolean shouldRetainOnDestroy(boolean retentionEnabled, boolean hasLiveEngine,
                                                boolean finishing, boolean changingConfigurations,
                                                boolean engineBlocked, boolean soundBackgroundMode) {
        return retentionEnabled
                && hasLiveEngine
                && !finishing
                && (changingConfigurations || engineBlocked || soundBackgroundMode);
    }
}
