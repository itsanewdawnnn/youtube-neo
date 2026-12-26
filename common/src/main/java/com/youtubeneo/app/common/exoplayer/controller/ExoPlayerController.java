package com.youtubeneo.app.common.exoplayer.controller;

import android.content.Context;
import android.os.Build;
import android.os.Build.VERSION;

import com.google.android.exoplayer2.C;
import com.google.android.exoplayer2.ExoPlaybackException;
import com.google.android.exoplayer2.Format;
import com.google.android.exoplayer2.PlaybackParameters;
import com.google.android.exoplayer2.Player;
import com.google.android.exoplayer2.SimpleExoPlayer;
import com.google.android.exoplayer2.source.MediaSource;
import com.google.android.exoplayer2.source.MergingMediaSource;
import com.google.android.exoplayer2.source.TrackGroupArray;
import com.google.android.exoplayer2.source.sabr.manifest.SabrManifest;
import com.google.android.exoplayer2.trackselection.DefaultTrackSelector;
import com.google.android.exoplayer2.trackselection.TrackSelection;
import com.google.android.exoplayer2.trackselection.TrackSelectionArray;
import com.youtubeneo.mediaserviceinterfaces.data.MediaItemFormatInfo;
import com.youtubeneo.sharedutils.mylogger.Log;
import com.youtubeneo.app.common.BuildConfig;
import com.youtubeneo.app.common.app.models.data.Video;
import com.youtubeneo.app.common.app.models.playback.listener.PlayerEventListener;
import com.youtubeneo.app.common.app.models.playback.ui.LiveStateProvider;
import com.youtubeneo.app.common.exoplayer.ExoMediaSourceFactory;
import com.youtubeneo.app.common.exoplayer.cache.ShortsMediaCache;
import com.youtubeneo.app.common.exoplayer.errors.TrackErrorFixer;
import com.youtubeneo.app.common.exoplayer.selector.ExoFormatItem;
import com.youtubeneo.app.common.exoplayer.selector.FormatItem;
import com.youtubeneo.app.common.exoplayer.selector.TrackInfoFormatter2;
import com.youtubeneo.app.common.exoplayer.selector.TrackSelectorManager;
import com.youtubeneo.app.common.exoplayer.selector.TrackSelectorUtil;
import com.youtubeneo.app.common.exoplayer.selector.track.MediaTrack;
import com.youtubeneo.app.common.exoplayer.selector.track.VideoTrack;
import com.youtubeneo.app.common.exoplayer.versions.ExoUtils;
import com.youtubeneo.app.common.prefs.PlayerData;
import com.youtubeneo.app.common.prefs.PlayerTweaksData;

import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.util.List;

public class ExoPlayerController implements Player.EventListener, LiveStateProvider {
    private static final String TAG = ExoPlayerController.class.getSimpleName();
    private final Context mContext;
    private final ExoMediaSourceFactory mMediaSourceFactory;
    private final TrackSelectorManager mTrackSelectorManager;
    private final TrackInfoFormatter2 mTrackFormatter;
    private boolean mOnSourceChanged;
    private WeakReference<Video> mVideo;
    private final PlayerEventListener mEventListener;
    private SimpleExoPlayer mPlayer;
    private PlayerView mPlayerView;
    private boolean mIsEnded;
    private Runnable mOnVideoLoaded;
    private DefaultTrackSelector mTrackSelector;
    private Boolean mVideoTrackEnabled;

    public ExoPlayerController(Context context, PlayerEventListener eventListener) {
        PlayerTweaksData playerTweaksData = PlayerTweaksData.instance(context);
        mContext = context.getApplicationContext();
        mTrackSelectorManager = new TrackSelectorManager(context);
        mMediaSourceFactory = new ExoMediaSourceFactory(context);
        mTrackFormatter = new TrackInfoFormatter2();
        mTrackFormatter.enableBitrate(PlayerTweaksData.instance(context).isQualityInfoBitrateEnabled());

        mMediaSourceFactory.setTrackErrorFixer(new TrackErrorFixer(mTrackSelectorManager));
        mEventListener = eventListener;
        
        applyShield720pFix();
        VideoTrack.sIsAltPresetsEnabled = playerTweaksData.isAltPresetsEnabled();
        MediaTrack.setAvcOverVp9Preferred(playerTweaksData.isAvcOverVp9Preferred());
    }

    private void applyShield720pFix() {
        PlayerData playerData = PlayerData.instance(mContext);
        mTrackSelectorManager.selectTrack(FormatItem.toMediaTrack(playerData.getFormat(FormatItem.TYPE_VIDEO)));
        mTrackSelectorManager.selectTrack(FormatItem.toMediaTrack(playerData.getFormat(FormatItem.TYPE_AUDIO)));
        mTrackSelectorManager.selectTrack(FormatItem.toMediaTrack(playerData.getFormat(FormatItem.TYPE_SUBTITLE)));
    }

    public void openSabr(MediaItemFormatInfo formatInfo) {
        mMediaSourceFactory.setCacheVideoId(null); // SABR uses POST chunks; not a GET cache source
        MediaSource mediaSource = mMediaSourceFactory.fromSabrFormatInfo(formatInfo);
        openMediaSource(mediaSource, null);
    }

    public void openDash(MediaItemFormatInfo formatInfo) {
        String cacheId = currentShortsCacheId();
        mMediaSourceFactory.setCacheVideoId(cacheId);
        MediaSource mediaSource;
        try {
            mediaSource = mMediaSourceFactory.fromDashFormatInfo(formatInfo);
        } finally {
            mMediaSourceFactory.setCacheVideoId(null);
        }
        openMediaSource(mediaSource, cacheId);
    }

    public void openDash(InputStream dashManifest) {
        mMediaSourceFactory.setCacheVideoId(null);
        MediaSource mediaSource = mMediaSourceFactory.fromDashManifest(dashManifest);
        openMediaSource(mediaSource, null);
    }

    public void openDashUrl(String dashManifestUrl) {
        mMediaSourceFactory.setCacheVideoId(null);
        MediaSource mediaSource = mMediaSourceFactory.fromDashManifestUrl(dashManifestUrl);
        openMediaSource(mediaSource, null);
    }

    public void openHlsUrl(String hlsPlaylistUrl) {
        mMediaSourceFactory.setCacheVideoId(null);
        MediaSource mediaSource = mMediaSourceFactory.fromHlsPlaylist(hlsPlaylistUrl);
        openMediaSource(mediaSource, null);
    }

    public void openUrlList(List<String> urlList) {
        String cacheId = currentShortsCacheId();
        mMediaSourceFactory.setCacheVideoId(cacheId);
        MediaSource mediaSource;
        try {
            mediaSource = mMediaSourceFactory.fromUrlList(urlList);
        } finally {
            mMediaSourceFactory.setCacheVideoId(null);
        }
        openMediaSource(mediaSource, cacheId);
    }

    public void openMerged(MediaItemFormatInfo formatInfo, String hlsPlaylistUrl) {
        mMediaSourceFactory.setCacheVideoId(null);
        MediaSource dashMediaSource = mMediaSourceFactory.fromDashFormatInfo(formatInfo);
        MediaSource hlsMediaSource = mMediaSourceFactory.fromHlsPlaylist(hlsPlaylistUrl);
        openMediaSource(new MergingMediaSource(dashMediaSource, hlsMediaSource), null);
    }

    public void openMerged(InputStream dashManifest, String hlsPlaylistUrl) {
        mMediaSourceFactory.setCacheVideoId(null);
        MediaSource dashMediaSource = mMediaSourceFactory.fromDashManifest(dashManifest);
        MediaSource hlsMediaSource = mMediaSourceFactory.fromHlsPlaylist(hlsPlaylistUrl);
        openMediaSource(new MergingMediaSource(dashMediaSource, hlsMediaSource), null);
    }

    /** Only short, non-live videos with a direct GET stream can use the temporary disk cache. */
    private String currentShortsCacheId() {
        Video video = getVideo();
        return video != null && video.isShorts && !video.isLive && video.videoId != null
                ? video.videoId : null;
    }

    /**
     * Rewind is forbidden (live stream without DVR)
     */
    @Override
    public boolean isSeekBlocked() {
        return false;
    }

    /**
     * Sabr timeline is static (fake long duration). The real end of the live stream is the video's live duration (as for DASH).
     * @return live duration or -1 if unknown
     */
    @Override
    public long getLiveDurationMs() {
        return getVideo() != null ? getVideo().getLiveDurationMs() : -1;
    }

    @Override
    public long getLiveStartMs() {
        return 0;
    }

    private void openMediaSource(MediaSource mediaSource, String cacheVideoId) {
        if (mPlayer == null || mediaSource == null) {
            Log.e(TAG, "Can't open media source. Player or source is null.");
            return;
        }

        resetPlayerState(); // fixes occasional video artifacts and problems with quality switching
        setQualityInfo("");

        mTrackSelectorManager.setMergedSource(mediaSource instanceof MergingMediaSource);
        mTrackSelectorManager.invalidateForNewSource();
        mOnSourceChanged = true;
        ShortsMediaCache.setActive(mContext, cacheVideoId);
        mEventListener.onSourceChanged(getVideo());

        // Always a single, static MediaSource per video. Swapping children inside a live
        // timeline while the user swipes made the player window index race with the list
        // (e.g. "length=2; index=2"). Each video is now prepared from scratch.
        mPlayer.prepare(mediaSource);
    }

    public long getPositionMs() {
        if (mPlayer == null) {
            return -1;
        }

        return mPlayer.getCurrentPosition();
    }

    /**
     * NOTE: Pos gathered from content block data may slightly exceed video duration
     * (e.g. 302200 when duration is 302000).
     */
    public void setPositionMs(long positionMs) {
        // NOTE: Url list videos at load stage has undefined (-1) duration
        // NOTE: Avoid to check live streams duration here as ones may have undefined (-1) duration on loading stage.
        if (mPlayer != null && positionMs >= 0) {
            mPlayer.seekTo(positionMs);
        }
    }

    public long getDurationMs() {
        if (mPlayer == null) {
            return -1;
        }

        long duration = mPlayer.getDuration();

        if (duration == C.TIME_UNSET) {
            duration = -1;
        }

        if (duration != -1 && duration <= Video.MAX_LIVE_DURATION_MS) {
            return duration;
        }

        long liveDurationMs = getLiveDurationMs();

        return liveDurationMs != -1 ? liveDurationMs : duration;
    }

    public void setPlayWhenReady(boolean play) {
        if (mPlayer != null) {
            mPlayer.setPlayWhenReady(play);
        }
    }

    public boolean getPlayWhenReady() {
        if (mPlayer == null) {
            return false;
        }

        return mPlayer.getPlayWhenReady();
    }

    public boolean isPlaying() {
        return ExoUtils.isPlaying(mPlayer);
    }
    
    public boolean isLoading() {
        return ExoUtils.isLoading(mPlayer);
    }

    public boolean isBuffering() {
        return ExoUtils.isBuffering(mPlayer);
    }
    
    public boolean containsMedia() {
        if (mPlayer == null) {
            return false;
        }

        return mPlayer.getPlaybackState() != Player.STATE_IDLE;
    }
    
    public void release() {
        mTrackSelectorManager.release();
        mMediaSourceFactory.release();
        releasePlayer();
        ShortsMediaCache.setActive(mContext, null);
        mTrackSelector = null;
        mVideoTrackEnabled = null;
        mPlayerView = null;
        mOnSourceChanged = false;
        mOnVideoLoaded = null;
        mIsEnded = false;
        mVideo = null;
        // Don't destroy it (needed inside the bridge)!
        //mEventListener = null;
    }
    
    public void setPlayer(SimpleExoPlayer player) {
        if (mPlayer == player) {
            return;
        }

        if (mPlayer != null) {
            mPlayer.removeListener(this);
        }

        mPlayer = player;

        if (player != null) {
            player.addListener(this);
        }
    }

    //@Override
    //public void setEventListener(PlayerEventListener eventListener) {
    //    mEventListener = eventListener;
    //}
    
    public void setPlayerView(PlayerView playerView) {
        mPlayerView = playerView;
    }
    
    public void setTrackSelector(DefaultTrackSelector trackSelector) {
        mTrackSelectorManager.setTrackSelector(trackSelector);
        mTrackSelector = trackSelector;

        if (mContext != null && trackSelector != null && PlayerTweaksData.instance(mContext).isTunneledPlaybackEnabled()) {
            // Enable tunneling if supported by the current media and device configuration.
            if (VERSION.SDK_INT >= 21) {
                trackSelector.setParameters(trackSelector.buildUponParameters().setTunnelingAudioSessionId(C.generateAudioSessionIdV21(mContext)));
            }
        }

        applyVideoTrackEnabled();
    }

    public void setVideoTrackEnabled(boolean enabled) {
        if (mVideoTrackEnabled != null && mVideoTrackEnabled == enabled) {
            return;
        }

        mVideoTrackEnabled = enabled;
        applyVideoTrackEnabled();
    }

    private void applyVideoTrackEnabled() {
        if (mTrackSelector == null || mVideoTrackEnabled == null) {
            return;
        }

        mTrackSelectorManager.setVideoTrackEnabled(mVideoTrackEnabled);
        Log.d(TAG, "Video track " + (mVideoTrackEnabled ? "enabled" : "disabled (audio only)"));
    }
    
    public void setVideo(Video video) {
        mVideo = new WeakReference<>(video);
        mTrackSelectorManager.setShortsMode(video != null && video.isShorts);
    }
    
    public Video getVideo() {
        return mVideo != null ? mVideo.get() : null;
    }
    
    public List<FormatItem> getVideoFormats() {
        return ExoFormatItem.from(mTrackSelectorManager.getVideoTracks());
    }
    
    public List<FormatItem> getAudioFormats() {
        return ExoFormatItem.from(mTrackSelectorManager.getAudioTracks());
    }
    
    public List<FormatItem> getSubtitleFormats() {
        return ExoFormatItem.from(mTrackSelectorManager.getSubtitleTracks());
    }
    
    public void selectFormat(FormatItem formatItem) {
        if (formatItem != null && formatItem.getTrack() != null) {
            FormatItem selectedFormatItem = getSelectedFormat(formatItem.getTrack().rendererIndex);
            if (!formatItem.equals(selectedFormatItem)) {
                mTrackSelectorManager.selectTrack(formatItem.getTrack());
                mEventListener.onTrackSelected(formatItem);
            }
        }
    }

    public FormatItem getVideoFormat() {
        return getSelectedFormat(TrackSelectorManager.RENDERER_INDEX_VIDEO);
    }

    public FormatItem getAudioFormat() {
        return getSelectedFormat(TrackSelectorManager.RENDERER_INDEX_AUDIO);
    }

    public FormatItem getSubtitleFormat() {
        return getSelectedFormat(TrackSelectorManager.RENDERER_INDEX_SUBTITLE);
    }

    private FormatItem getSelectedFormat(int rendererIndex) {
        return ExoFormatItem.from(mTrackSelectorManager.getSelectedTrack(rendererIndex));
    }

    @Override
    public void onTracksChanged(TrackGroupArray trackGroups, TrackSelectionArray trackSelections) {
        Log.d(TAG, "onTracksChanged: start: groups length: " + trackGroups.length);

        if (trackGroups.length == 0) {
            Log.i(TAG, "onTracksChanged: Hmm. Strange. Received empty groups, no selections. Why is this happens only on next/prev videos?");
            return;
        }

        notifyOnVideoLoad();

        for (TrackSelection selection : trackSelections.getAll()) {
            if (selection != null) {
                // EXO: 2.12.1
                //Format format = selection.getSelectedFormat();

                // EXO: 2.13.1
                Format format = selection.getFormat(0);

                mEventListener.onTrackChanged(ExoFormatItem.from(format));

                mTrackFormatter.setFormat(format);
            }
        }
        
        setQualityInfo(mTrackFormatter.getQualityLabel());

        // Manage audio focus. E.g. use Spotify when audio is disabled. (NOT NEEDED!!!)
        //MediaTrack audioTrack = mTrackSelectorManager.getAudioTrack();
        //ExoPlayerInitializer.enableAudioFocus(mPlayer, audioTrack != null && !audioTrack.isEmpty());
    }

    private void notifyOnVideoLoad() {
        if (mOnSourceChanged) {
            mOnSourceChanged = false;

            mEventListener.onVideoLoaded(getVideo());

            if (mOnVideoLoaded != null) {
                mOnVideoLoaded.run();
            }

            // Produce thread sync problems
            // Attempt to read from field 'java.util.TreeMap$Node java.util.TreeMap$Node.left' on a null object reference
            //mTrackSelectorManager.fixTracksSelection();
        }
    }

    @Override
    public void onPlayerError(ExoPlaybackException error) {
        Log.e(TAG, "onPlayerError: " + error);

        // NOTE: Player is released at this point. So, there is no sense to restore the playback here.

        Throwable nested = error.getCause() != null ? error.getCause() : error;

        mEventListener.onEngineError(error.type, error.rendererIndex, nested);
    }

    @Override
    public void onPlayerStateChanged(boolean playWhenReady, int playbackState) {
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "onPlayerStateChanged: " + TrackSelectorUtil.stateToString(playbackState));
        }

        boolean isPlayPressed = Player.STATE_READY == playbackState && playWhenReady;
        boolean isPausePressed = Player.STATE_READY == playbackState && !playWhenReady;
        boolean isPlaybackEnded = Player.STATE_ENDED == playbackState && playWhenReady;
        boolean isBuffering = Player.STATE_BUFFERING == playbackState && playWhenReady;

        // Fix chapters (seek and play) after playback ends
        if (isPlaybackEnded && mIsEnded) {
            return;
        }

        if (isPlayPressed) {
            mEventListener.onPlay();
        } else if (isPausePressed) {
            mEventListener.onPause();
        } else if (isPlaybackEnded) {
            mEventListener.onPlayEnd();
            mIsEnded = true;
        } else if (isBuffering) {
            mEventListener.onBuffering();
        }

        if (getPositionMs() < getDurationMs()) {
            mIsEnded = false;
        }
    }

    @Override
    public void onPositionDiscontinuity(int reason) {
        Log.e(TAG, "onPositionDiscontinuity");

        // Fix video loop on 480p with legacy codes enabled
        if (reason == Player.DISCONTINUITY_REASON_PERIOD_TRANSITION && mPlayer != null) {
            mPlayer.stop();
            mEventListener.onPlayEnd();
        }
    }

    @Override
    public void onSeekProcessed() {
        mEventListener.onSeekEnd();
    }

    public float getSpeed() {
        if (mPlayer != null) {
            return mPlayer.getPlaybackParameters().speed;
        } else {
            return -1;
        }
    }

    public void setSpeed(float speed) {
        if (mPlayer != null && speed > 0) {
            PlaybackParameters current = mPlayer.getPlaybackParameters();
            float pitch = PlayerTweaksData.instance(mContext).isAudioTimeStretchingEnabled() ? current.pitch : speed;
            boolean changed = current.speed != speed || current.pitch != pitch;

            if (changed) {
                mPlayer.setPlaybackParameters(new PlaybackParameters(speed, pitch));
            }

            mTrackFormatter.setSpeed(speed);
            setQualityInfo(mTrackFormatter.getQualityLabel());

            if (changed) {
                mEventListener.onSpeedChanged(speed);
            }
        }
    }

    public float getPitch() {
        if (mPlayer != null) {
            return mPlayer.getPlaybackParameters().pitch;
        } else {
            return -1;
        }
    }

    public void setPitch(float pitch) {
        if (mPlayer != null && pitch > 0) {
            PlaybackParameters current = mPlayer.getPlaybackParameters();
            if (current.pitch != pitch) {
                mPlayer.setPlaybackParameters(new PlaybackParameters(current.speed, pitch));
            }
        }
    }

    public void setVolume(float volume) {
        if (mPlayer != null && volume >= 0) {
            mPlayer.setVolume(Math.min(volume, 1f));
        }
    }
    
    public float getVolume() {
        if (mPlayer != null) {
            return mPlayer.getVolume();
        } else {
            return 1;
        }
    }

    /**
     * Fixes video artifacts when switching to the next video.<br/>
     * Also could help with memory leaks(??)<br/>
     * Without this also you'll have problems with track quality switching(??).
     */
    public void resetPlayerState() {
        mOnSourceChanged = false;
        mIsEnded = false;
        if (containsMedia()) {
            mPlayer.stop(true);
        }
    }
    
    public void setOnVideoLoaded(Runnable onVideoLoaded) {
        mOnVideoLoaded = onVideoLoaded;
    }

    public Throwable getUnthrownError() {
        if (mPlayer == null) {
            return null;
        }

        Object manifest = mPlayer.getCurrentManifest();

        if (manifest instanceof SabrManifest) {
            return ((SabrManifest) manifest).getUnthrownError();
        }

        return null;
    }

    private void setQualityInfo(String qualityInfoStr) {
        if (mPlayerView != null && qualityInfoStr != null) {
            mPlayerView.setQualityInfo(qualityInfoStr);
        }
    }

    private void releasePlayer() {
        if (mPlayer == null) {
            return;
        }

        try {
            mPlayer.removeListener(this);
            mPlayer.stop(true); // Cause input lags due to high cpu load?
            mPlayer.clearVideoSurface();
            mPlayer.release();
        } catch (ArrayIndexOutOfBoundsException e) { // thrown on stop()
            e.printStackTrace();
        } finally {
            mPlayer = null;
        }
    }
}
