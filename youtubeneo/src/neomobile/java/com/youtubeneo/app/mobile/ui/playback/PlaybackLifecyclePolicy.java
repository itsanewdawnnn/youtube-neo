package com.youtubeneo.app.mobile.ui.playback;

/**
 * Pure decisions for separating the phone player UI lifecycle from the playback session.
 *
 * Background audio must not depend on {@code onUserLeaveHint}: Home, Recents/Overview, app
 * switching and some OEM overview implementations deliver different lifecycle sequences. The
 * Activity's {@code onStop} is the reliable point where the UI leaves the foreground; whether
 * the media session should stay alive is decided from the state below.
 */
public final class PlaybackLifecyclePolicy {
    private PlaybackLifecyclePolicy() {}

    /**
     * True when the player Activity is stopping because the app itself went to the background
     * (Home, Recents, screen off, another app), so an active background-audio session must keep
     * its engine instead of releasing it in {@code PlaybackFragment.onStop()}.
     *
     * In-app navigation (another app Activity started: channel, search, settings, dialog) and
     * explicit close/minimise/PiP are not background audio and are left on their existing paths.
     */
    public static boolean shouldKeepEngineOnStop(boolean soundBackgroundMode, boolean finishing,
                                                 boolean inPip, boolean minimised,
                                                 boolean hasOtherAppActivityStarted,
                                                 boolean newViewPending) {
        return soundBackgroundMode
                && !finishing
                && !inPip
                && !minimised
                && !hasOtherAppActivityStarted
                && !newViewPending;
    }

    /**
     * True when a phone screen resumes and should hand the user back to the still-alive player
     * session (engine blocked in background audio) instead of pretending nothing is playing.
     * The mini-player and PiP keep their own visible surface and are excluded.
     */
    public static boolean shouldResumePlayerOnForeground(boolean engineInitialized,
                                                         boolean engineBlocked,
                                                         boolean minimised,
                                                         boolean inPip) {
        return engineInitialized && engineBlocked && !minimised && !inPip;
    }
}
