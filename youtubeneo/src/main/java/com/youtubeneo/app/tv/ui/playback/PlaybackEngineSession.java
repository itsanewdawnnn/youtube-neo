package com.youtubeneo.app.tv.ui.playback;

import android.content.Context;
import android.os.Build.VERSION;
import android.support.v4.media.MediaMetadataCompat;
import android.support.v4.media.session.MediaSessionCompat;
import android.support.v4.media.session.PlaybackStateCompat;

import com.google.android.exoplayer2.ControlDispatcher;
import com.google.android.exoplayer2.DefaultControlDispatcher;
import com.google.android.exoplayer2.Player;
import com.google.android.exoplayer2.SimpleExoPlayer;
import com.google.android.exoplayer2.ext.mediasession.MediaSessionConnector;
import com.youtubeneo.sharedutils.helpers.Helpers;
import com.youtubeneo.sharedutils.mylogger.Log;
import com.youtubeneo.app.common.app.models.data.Video;
import com.youtubeneo.app.common.app.presenters.PlaybackPresenter;
import com.youtubeneo.app.common.app.presenters.RetainedPlaybackState;
import com.youtubeneo.app.common.exoplayer.controller.ExoPlayerController;
import com.youtubeneo.app.common.exoplayer.other.ExoPlayerInitializer;
import com.youtubeneo.app.common.prefs.PlayerData;
import com.youtubeneo.app.common.prefs.PlayerTweaksData;
import com.youtubeneo.app.tv.ui.playback.other.BackboneQueueNavigator;

/**
 * Phone playback session that is independent of the player Activity.
 *
 * It owns the ExoPlayer instance, its controller/initializer and the MediaSession/connector.
 * When the Activity is destroyed without finishing (configuration change, or the OS destroys
 * the stopped Activity while background audio plays), the fragment detaches its UI-only
 * objects and leaves this session alive. The foreground media service keeps the process alive
 * and the MediaSession remains attached to the player, so notification/lockscreen controls,
 * metadata and position keep working. A recreated Activity adopts the same session in
 * {@code PlaybackFragment.initializePlayer()} - no new player, MediaSession or service.
 */
public final class PlaybackEngineSession implements RetainedPlaybackState.Source {
    private static final String TAG = PlaybackEngineSession.class.getSimpleName();
    private static PlaybackEngineSession sActive;

    private final Context mAppContext;
    private final PlaybackPresenter mPresenter;
    private SimpleExoPlayer mPlayer;
    private ExoPlayerController mController;
    private ExoPlayerInitializer mInitializer;
    private MediaSessionCompat mMediaSession;
    private MediaSessionConnector mMediaSessionConnector;
    private Video mVideo;
    private boolean mBlocked;
    private boolean mDetached;

    private PlaybackEngineSession(Context context, PlaybackPresenter presenter,
                                  SimpleExoPlayer player, ExoPlayerController controller,
                                  ExoPlayerInitializer initializer) {
        mAppContext = context.getApplicationContext();
        mPresenter = presenter;
        mPlayer = player;
        mController = controller;
        mInitializer = initializer;
    }

    public static PlaybackEngineSession create(Context context, PlaybackPresenter presenter,
                                               SimpleExoPlayer player, ExoPlayerController controller,
                                               ExoPlayerInitializer initializer) {
        // A new engine replaces any stale retained one (defensive: release it first).
        if (sActive != null) {
            if (presenter != null) {
                presenter.onEngineReleased();
            }
            sActive.release();
        }
        PlaybackEngineSession session = new PlaybackEngineSession(context, presenter, player, controller, initializer);
        session.createMediaSession();
        sActive = session;
        RetainedPlaybackState.setSource(session);
        Log.d(TAG, "create: playback session retained by foreground media service");
        return session;
    }

    /** The live session left behind by a destroyed Activity, without claiming it yet. */
    public static PlaybackEngineSession peekDetached() {
        return sActive != null && sActive.mDetached && sActive.isEngineInitialized() ? sActive : null;
    }

    /** Returns the live session left behind by a destroyed Activity, and takes ownership. */
    public static PlaybackEngineSession claimDetached() {
        if (sActive != null && sActive.mDetached && sActive.isEngineInitialized()) {
            sActive.mDetached = false;
            Log.d(TAG, "claimDetached: reusing live player engine and MediaSession");
            return sActive;
        }
        return null;
    }

    /** Marks the UI as gone; engine/session stay alive for the background media service. */
    public void detach() {
        mDetached = true;
    }

    public boolean isEngineInitialized() {
        return mPlayer != null;
    }

    /**
     * The parked engine can no longer play (fatal error, or the stream died). Such a session
     * must not be adopted: the expanded player would show nothing and never recover.
     */
    public boolean isEngineDead() {
        if (mPlayer == null) {
            return false;
        }

        return mPlayer.getPlaybackError() != null
                || mPlayer.getPlaybackState() == Player.STATE_IDLE;
    }

    public boolean isEngineBlocked() {
        return mBlocked;
    }

    public boolean isPlaying() {
        return mController != null && mController.isPlaying();
    }

    public Video getVideo() {
        Video video = mController != null ? mController.getVideo() : null;
        return video != null ? video : mVideo;
    }

    public long getPositionMs() {
        return mController != null ? mController.getPositionMs() : 0;
    }

    public long getDurationMs() {
        return mController != null ? mController.getDurationMs() : 0;
    }

    public boolean getPlayWhenReady() {
        return mController != null && mController.getPlayWhenReady();
    }

    public void setPlayWhenReady(boolean play) {
        if (mController != null) {
            mController.setPlayWhenReady(play);
        }
    }

    public void setVideo(Video video) {
        mVideo = video;
    }

    public void setBlocked(boolean blocked) {
        mBlocked = blocked;
    }

    public SimpleExoPlayer getPlayer() {
        return mPlayer;
    }

    public ExoPlayerController getController() {
        return mController;
    }

    public ExoPlayerInitializer getInitializer() {
        return mInitializer;
    }

    public MediaSessionCompat getMediaSession() {
        return mMediaSession;
    }

    public MediaSessionConnector getMediaSessionConnector() {
        return mMediaSessionConnector;
    }

    private void createMediaSession() {
        if (VERSION.SDK_INT <= 19) {
            // Fix Android 4.4 bug: IllegalArgumentException: MediaButtonReceiver component may not be null
            return;
        }
        if (mMediaSessionConnector != null) {
            return;
        }

        boolean disableNotifications = PlayerTweaksData.instance(mAppContext).isPlaybackNotificationsDisabled();
        mMediaSession = new MediaSessionCompat(mAppContext, mAppContext.getPackageName());
        mMediaSession.setActive(!disableNotifications);
        mMediaSessionConnector = new MediaSessionConnector(mMediaSession);

        try {
            mMediaSessionConnector.setPlayer(mPlayer);
        } catch (NoSuchMethodError e) {
            // Android 9, Sony
            Log.e(TAG, "MediaSessionConnector.setPlayer failed: %s", e.getMessage());
            return;
        }

        // Lambdas capture this application-scoped session, never the Activity/Fragment.
        mMediaSessionConnector.setMediaMetadataProvider(player -> {
            Video video = getVideo();
            if (video == null) {
                return null;
            }

            MediaMetadataCompat.Builder metadataBuilder = new MediaMetadataCompat.Builder();
            metadataBuilder.putString(MediaMetadataCompat.METADATA_KEY_MEDIA_ID, video.videoId);
            metadataBuilder.putString(MediaMetadataCompat.METADATA_KEY_TITLE, video.getTitleFull());
            metadataBuilder.putString(MediaMetadataCompat.METADATA_KEY_DISPLAY_TITLE, video.getTitleFull());
            metadataBuilder.putString(MediaMetadataCompat.METADATA_KEY_ARTIST, video.getAuthor());
            metadataBuilder.putString(MediaMetadataCompat.METADATA_KEY_DISPLAY_SUBTITLE, Helpers.toString(video.getSecondTitleFull()));
            metadataBuilder.putString(MediaMetadataCompat.METADATA_KEY_ALBUM_ART_URI, video.getCardImageUrl());
            metadataBuilder.putString(MediaMetadataCompat.METADATA_KEY_DISPLAY_ICON_URI, video.getCardImageUrl());
            metadataBuilder.putLong(MediaMetadataCompat.METADATA_KEY_DURATION, mController != null ? mController.getDurationMs() : 0);
            return metadataBuilder.build();
        });

        mMediaSessionConnector.setQueueNavigator(new BackboneQueueNavigator() {
            @Override
            public long getSupportedQueueNavigatorActions(Player player) {
                return PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS | PlaybackStateCompat.ACTION_SKIP_TO_NEXT;
            }

            @Override
            public void onSkipToPrevious(Player player, ControlDispatcher controlDispatcher) {
                mPresenter.onPreviousClicked();
            }

            @Override
            public void onSkipToNext(Player player, ControlDispatcher controlDispatcher) {
                mPresenter.onNextClicked();
            }
        });

        // Fix exoplayer pause when switching AFR. Kept identical to the fragment path.
        mMediaSessionConnector.setControlDispatcher(new DefaultControlDispatcher() {
            @Override
            public boolean dispatchSetPlayWhenReady(Player player, boolean playWhenReady) {
                if (System.currentTimeMillis() - PlayerData.instance(mAppContext).getAfrSwitchTimeMs() < 5_000) {
                    return false;
                }
                return super.dispatchSetPlayWhenReady(player, playWhenReady);
            }
        });
    }

    /** Releases the engine and MediaSession for good (player really closed or replaced). */
    public void release() {
        Log.d(TAG, "release: destroying retained playback session");
        if (mMediaSessionConnector != null) {
            mMediaSessionConnector.setPlayer(null);
            mMediaSessionConnector.setControlDispatcher(null);
            mMediaSessionConnector.setMediaMetadataProvider(null);
            mMediaSessionConnector.setQueueNavigator(null);
            mMediaSessionConnector = null;
        }
        if (mMediaSession != null) {
            mMediaSession.setActive(false);
            mMediaSession.release();
            mMediaSession = null;
        }
        if (mController != null) {
            mController.release();
            mController = null;
        }
        if (mInitializer != null) {
            mInitializer.release();
            mInitializer = null;
        }
        mPlayer = null;
        mVideo = null;
        mBlocked = false;
        mDetached = false;
        if (sActive == this) {
            sActive = null;
        }
        if (RetainedPlaybackState.getSource() == this) {
            RetainedPlaybackState.setSource(null);
        }
    }
}
