package com.youtubeneo.app.common.app.presenters;

import com.youtubeneo.app.common.app.models.data.Video;

/**
 * Process-wide view of a playback session that outlives its player Activity.
 *
 * The phone flavor owns the ExoPlayer engine + MediaSession in a retained session
 * ({@code PlaybackEngineSession}) kept alive by the foreground media service. When the
 * Activity is destroyed by the system, {@link PlaybackPresenter} falls back to this state
 * instead of treating playback as stopped. Default (TV / retention disabled) is inactive.
 */
public final class RetainedPlaybackState {
    public interface Source {
        boolean isEngineInitialized();
        boolean isEngineBlocked();
        boolean isPlaying();
        Video getVideo();
        long getPositionMs();
        long getDurationMs();
        boolean getPlayWhenReady();
        void setPlayWhenReady(boolean play);
        void release();
    }

    private static Source sSource;
    private static boolean sEnabled;

    private RetainedPlaybackState() {}

    public static void setEnabled(boolean enabled) {
        sEnabled = enabled;
        if (!enabled) {
            sSource = null;
        }
    }

    public static boolean isEnabled() {
        return sEnabled;
    }

    public static void setSource(Source source) {
        sSource = source;
    }

    public static Source getSource() {
        return sSource;
    }

    public static boolean isEngineInitialized() {
        return sSource != null && sSource.isEngineInitialized();
    }

    public static boolean isEngineBlocked() {
        return sSource != null && sSource.isEngineBlocked();
    }

    public static boolean isPlaying() {
        return sSource != null && sSource.isPlaying();
    }

    public static Video getVideo() {
        return sSource != null ? sSource.getVideo() : null;
    }

    public static long getPositionMs() {
        return sSource != null ? sSource.getPositionMs() : 0;
    }

    public static long getDurationMs() {
        return sSource != null ? sSource.getDurationMs() : 0;
    }

    public static boolean getPlayWhenReady() {
        return sSource != null && sSource.getPlayWhenReady();
    }

    public static void setPlayWhenReady(boolean play) {
        if (sSource != null) {
            sSource.setPlayWhenReady(play);
        }
    }

    public static void release() {
        Source source = sSource;
        if (source != null) {
            source.release();
        }
    }
}
