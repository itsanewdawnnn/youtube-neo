package com.youtubeneo.app.common.app.models.playback.controllers;

import android.os.Build.VERSION;
import android.os.SystemClock;

import com.youtubeneo.mediaserviceinterfaces.MediaItemService;
import com.youtubeneo.mediaserviceinterfaces.ServiceManager;
import com.youtubeneo.mediaserviceinterfaces.data.MediaFormat;
import com.youtubeneo.mediaserviceinterfaces.data.MediaItemFormatInfo;
import com.youtubeneo.mediaserviceinterfaces.data.MediaItemMetadata;
import com.youtubeneo.sharedutils.helpers.Helpers;
import com.youtubeneo.sharedutils.helpers.MessageHelpers;
import com.youtubeneo.sharedutils.mylogger.Log;
import com.youtubeneo.sharedutils.rx.RxHelper;
import com.youtubeneo.app.common.R;
import com.youtubeneo.app.common.app.models.data.Playlist;
import com.youtubeneo.app.common.app.models.data.SimpleMediaItem;
import com.youtubeneo.app.common.app.models.data.Video;
import com.youtubeneo.app.common.app.models.data.VideoGroup;
import com.youtubeneo.app.common.app.models.playback.BasePlayerController;
import com.youtubeneo.app.common.app.models.playback.manager.PlayerConstants;
import com.youtubeneo.app.common.app.presenters.AppDialogPresenter;
import com.youtubeneo.app.common.app.presenters.dialogs.VideoActionPresenter;
import com.youtubeneo.app.common.app.views.PlaybackView;
import com.youtubeneo.app.common.exoplayer.cache.ShortsNextPreloader;
import com.youtubeneo.app.common.exoplayer.selector.FormatItem;
import com.youtubeneo.app.common.misc.MediaServiceManager;
import com.youtubeneo.app.common.prefs.PlayerData;
import com.youtubeneo.app.common.utils.Utils;
import com.youtubeneo.youtubeapi.service.YouTubeServiceManager;

import io.reactivex.Observable;
import io.reactivex.disposables.Disposable;
import java.util.concurrent.TimeUnit;

public class VideoLoaderController extends BasePlayerController {
    private static final String TAG = VideoLoaderController.class.getSimpleName();
    private static final int MIN_SHUFFLE_SIZE = 30;
    private static final long FORMAT_INFO_CACHE_TTL_MS = 60_000;
    private final Playlist mPlaylist;
    private Video mPendingVideo;
    private SuggestionsController mSuggestionsController;
    private ErrorFixerController mErrorFixerController;
    private Disposable mFormatInfoAction;
    private int mFormatInfoGeneration;
    private String mLastFormatErrorVideoId;
    private long mLastFormatErrorAt;
    private static final int MAX_FORMAT_RETRIES = 2;
    private static final long FORMAT_ERROR_COOLDOWN_MS = 30_000;
    private Disposable mPrefetchAction;
    private volatile String mPrefetchingVideoId;
    private volatile String mPendingPrefetchVideoId;
    private volatile int mPrefetchGeneration;
    private final Object mPrefetchLock = new Object();
    private String mPrefetchedVideoId;
    private MediaItemFormatInfo mPrefetchedFormatInfo;
    private long mPrefetchedAt;
    private final Runnable mReloadVideo = () -> {
        getMainController().onNewVideo(getVideo());
    };
    private final Runnable mLoadNext = this::loadNext;
    private final Runnable mMetadataSync = () -> {
        if (getPlayer() != null) {
            waitMetadataSync(getVideo(), false);
        }
    };
    private final Runnable mRestartEngine = () -> {
        if (getPlayer() != null) {
            getPlayer().restartEngine(); // properly save position of the current track
        }
    };
    private final Runnable mOnApplyPlaybackMode = () -> {
        if (getPlayer() != null && getPlayer().getPositionMs() >= getPlayer().getDurationMs()) {
            applyPlaybackMode(getPlaybackMode());
        }
    };
    private final Runnable mShowProgressBar = () -> {
        if (getPlayer() != null) {
            getPlayer().showProgressBar(true);
        }
    };

    public VideoLoaderController() {
        mPlaylist = Playlist.instance();
    }

    @Override
    public void onInit() {
        mSuggestionsController = getController(SuggestionsController.class);
        mErrorFixerController = getController(ErrorFixerController.class);
    }

    @Override
    public void onNewVideo(Video item) {
        if (item == null) {
            return;
        }

        item.isShuffled = false;

        if (!item.fromQueue && !item.belongsToPlaybackQueue()) {
            mPlaylist.add(item);
        } else {
            item.fromQueue = false;
        }

        if (getPlayer() != null && getPlayer().isEngineInitialized()) { // player is initialized
            // Fix improperly resized video after exit from PIP (Device Formuler Z8 Pro)
            loadVideo(item); // force play immediately even the same video
        } else {
            mPendingVideo = item;
        }
    }

    @Override
    public void onEngineInitialized() {
        if (getPlayer() == null) {
            return;
        }
        
        loadVideo(Helpers.firstNonNull(mPendingVideo, getVideo()));
        getPlayer().setButtonState(R.id.action_repeat, getPlayerData().getPlaybackMode());
        mPendingVideo = null;
    }

    /**
     * A player UI adopted an engine that outlived its Activity (mini-player expand). A video
     * requested while that UI was gone (e.g. a Short opened from the browse mini-player) was only
     * queued, so it must replace the parked video now. Same video = keep playing at its position.
     */
    public void loadRequestedVideoIfDifferent(Video parkedVideo) {
        Video requested = mPendingVideo != null ? mPendingVideo : getVideo();
        mPendingVideo = null;
        if (requested == null) {
            return;
        }
        if (parkedVideo != null && Helpers.equals(requested.videoId, parkedVideo.videoId)) {
            return;
        }
        loadVideo(requested);
    }

    @Override
    public void onEngineReleased() {
        disposeActions();
        disposePrefetch();
        clearPrefetchedFormatInfo();
        cancelShortsPreload();
    }

    @Override
    public void onFinish() {
        disposeActions();
        disposePrefetch();
        clearPrefetchedFormatInfo();
        cancelShortsPreload();
    }

    @Override
    public void onVideoLoaded(Video video) {
        if (getPlayer() == null) {
            return;
        }
        
        getPlayer().setButtonState(R.id.action_repeat, video.finishOnEnded ? PlayerConstants.PLAYBACK_MODE_CLOSE : getPlayerData().getPlaybackMode());
        // Can't set title at this point
        //checkSleepTimer();
        preloadNextVideoIfNeeded();
        Video current = getVideo();
        if (current != null && current.isShorts) {
            preloadNextShortMedia();
        }
    }

    @Override
    public void onPlay() {
        // Format info / next title often arrives while the active Short is still buffering.
        // Retry the single next-Short preload once playback is ready (deduped by the preloader).
        Video current = getVideo();
        if (current != null && current.isShorts) {
            preloadNextShortMedia();
        }
    }

    @Override
    public boolean onPreviousClicked() {
        loadPrevious();

        return true;
    }

    @Override
    public boolean onNextClicked() {
        if (getGeneralData().isChildModeEnabled()) {
            onPlayEnd();
        } else {
            loadNext();
        }

        return true;
    }

    public void loadPrevious() {
        if (getPlayer() == null) {
            return;
        }

        openVideoInt(mSuggestionsController.getPrevious());

        if (getPlayerTweaksData().isPlayerUiOnNextEnabled()) {
            getPlayer().showOverlay(true);
        }
    }

    public void loadNext() {
        if (getPlayer() == null || getVideo() == null) {
            return;
        }

        Video next = mSuggestionsController.getNext();

        if (next != null) {
            openVideoInt(next);
        } else {
            waitMetadataSync(getVideo(), true);
        }

        if (getPlayerTweaksData().isPlayerUiOnNextEnabled()) {
            getPlayer().showOverlay(true);
        }
    }

    @Override
    public void onPlayEnd() {
        if (getPlayer() == null) {
            return;
        }

        if (getPlayerData().getSleepTimerHours() < 0) {
            getPlayerData().setSleepTimerHours(0);
            stopPlayback();
            return;
        }

        // Stop the playback if the user is browsing options or reading comments
        int playbackMode = getPlaybackMode();
        if (getAppDialogPresenter().isDialogShown() && !getAppDialogPresenter().isOverlay() && playbackMode != PlayerConstants.PLAYBACK_MODE_ONE) {
            getAppDialogPresenter().setOnFinish(mOnApplyPlaybackMode);
        } else {
            applyPlaybackMode(playbackMode);
        }
    }

    @Override
    public void onSuggestionItemClicked(Video item) {
        openVideoInt(item);

        if (getPlayer() != null)
            getPlayer().showControls(false);
    }

    @Override
    public boolean onKeyDown(int keyCode) {
        Utils.removeCallbacks(mRestartEngine);

        return false;
    }

    /**
     * Force load and play!
     */
    private void loadVideo(Video item) {
        if (getPlayer() != null && item != null) {
            mPlaylist.setCurrent(item);
            getPlayer().setVideo(item);
            getPlayer().resetPlayerState();
            loadFormatInfo(item);
        }
    }

    /**
     * Force load suggestions.
     */
    private void loadSuggestions(Video item) {
        if (getPlayer() == null) {
            return;
        }

        if (item != null) {
            mPlaylist.setCurrent(item);
            getPlayer().setVideo(item);
            mSuggestionsController.loadSuggestions(item);
        }
    }

    private void waitMetadataSync(Video current, boolean showLoadingMsg) {
        if (current == null) {
            return;
        }

        if (SuggestionsController.canFollow(current, current.nextMediaItem)) {
            openVideoInt(Video.from(current.nextMediaItem));
        } else if (!current.isSynced) { // Maybe there's nothing left. E.g. when casting from phone
            // Wait in a loop while suggestions have been loaded...
            if (showLoadingMsg) {
                MessageHelpers.showMessage(getContext(), R.string.wait_data_loading);
            }
            // Short videos next fix (suggestions aren't loaded yet)
            boolean isEnded = getPlayer() != null && Math.abs(getPlayer().getDurationMs() - getPlayer().getPositionMs()) < 100;
            if (isEnded) {
                Utils.postDelayed(mMetadataSync, 1_000);
            }
        }
    }

    private void loadFormatInfo(Video video) {
        if (getPlayer() == null || video == null) {
            return;
        }

        // The active Short must never be preloaded, and any preload for the previous position is
        // stale now (rapid swipe). The next Short is requested once this one is playing.
        updateShortsPreloadActive(video);

        disposeActions();
        final int generation = ++mFormatInfoGeneration;

        // A prefetched Short/next video already has its format info; skip the network round-trip.
        MediaItemFormatInfo prefetched = takePrefetchedFormatInfo(video.videoId);
        if (prefetched != null) {
            if (mPrefetchingVideoId != null && !video.videoId.equals(mPrefetchingVideoId)) {
                disposePrefetch();
            }
            if (generation == mFormatInfoGeneration) {
                processFormatInfo(prefetched);
            }
            return;
        }

        // Reuse an in-flight prefetch for the same video instead of starting a second request.
        if (video.videoId.equals(mPrefetchingVideoId) && mPrefetchAction != null && !mPrefetchAction.isDisposed()) {
            mPendingPrefetchVideoId = video.videoId;
            Utils.post(mShowProgressBar);
            return;
        }

        // A prefetch for a different video is no longer useful; release it before loading.
        if (mPrefetchingVideoId != null && !mPrefetchingVideoId.equals(video.videoId)) {
            disposePrefetch();
        }

        // Fix no progress on next video (the engine may still buffering a bit)
        //getPlayer().showProgressBar(true);
        Utils.post(mShowProgressBar);

        ServiceManager service = YouTubeServiceManager.instance();
        service.allowRestrictedVideos(!getGeneralData().isChildModeEnabled());
        MediaItemService mediaItemManager = service.getMediaItemService();
        final String requestVideoId = video.videoId;
        final int[] attempt = {0};
        mFormatInfoAction = mediaItemManager.getFormatInfoObserve(requestVideoId)
                .retryWhen(errors -> errors.flatMap(error -> {
                    if (isTransientNetworkError(error) && attempt[0] < MAX_FORMAT_RETRIES) {
                        attempt[0]++;
                        long backoffMs = (long) (Math.pow(2, attempt[0]) * 1_000L);
                        long jitterMs = (long) (Math.random() * 500L);
                        return Observable.timer(backoffMs + jitterMs, TimeUnit.MILLISECONDS);
                    }
                    return Observable.error(error);
                }))
                .subscribe(formatInfo -> {
                               if (generation != mFormatInfoGeneration) {
                                   return;
                               }
                               // A late response for the previous video must not be applied to the
                               // video that is currently active.
                               Video current = getVideo();
                               if (current == null || Helpers.equals(requestVideoId, current.videoId)) {
                                   processFormatInfo(formatInfo);
                               }
                           },
                           error -> {
                               if (generation != mFormatInfoGeneration) {
                                   return;
                               }
                               Video current = getVideo();
                               if (current == null || !Helpers.equals(requestVideoId, current.videoId)) {
                                   return;
                               }
                               handleFormatError(requestVideoId, error);
                           });
    }

    private void processFormatInfo(MediaItemFormatInfo formatInfo) {
        PlaybackView player = getPlayer();

        if (player == null || getVideo() == null) {
            return;
        }

        String bgImageUrl = null;

        getVideo().sync(formatInfo);

        // Fix stretched video for a couple milliseconds (before the onVideoSizeChanged gets called)
        applyAspectRatio(formatInfo);

        if (formatInfo.getPaidContentText() != null && getSponsorBlockData().isPaidContentNotificationEnabled()) {
            MessageHelpers.showMessage(getContext(), formatInfo.getPaidContentText());
        }

        if (formatInfo.isUnplayable()) {
            if (isEmbedPlayer()) {
                player.finish();
                return;
            }

            player.setTitle(formatInfo.getPlayabilityReason());
            player.showProgressBar(false);
            mSuggestionsController.loadSuggestions(getVideo());
            bgImageUrl = getVideo().getBackgroundUrl();

            // 18+ video or the video is hidden/removed
            player.showOverlay(true);
            loadNextVideo(5_000);
        } else if (acceptAdaptiveFormats(formatInfo) && formatInfo.containsDashFormats()) {
            Log.d(TAG, "Loading regular video in dash format...");
            logFormatPath(formatInfo, "dash");

            if (getPlayerTweaksData().isHighBitrateFormatsEnabled() && formatInfo.hasExtendedHlsFormats()) {
                player.openMerged(formatInfo, formatInfo.getHlsManifestUrl());
            } else {
                player.openDash(formatInfo);
            }
        } else if (acceptAdaptiveFormats(formatInfo) && formatInfo.containsSabrFormats()) {
            Log.d(TAG, "Loading video in sabr format...");
            logFormatPath(formatInfo, "sabr");
            player.openSabr(formatInfo);
        } else if (acceptDashLive(formatInfo)) {
            Log.d(TAG, "Loading live video (current or past live stream) in dash format...");
            player.openDashUrl(formatInfo.getDashManifestUrl());
        } else if (formatInfo.isLive() && formatInfo.containsHlsUrl()) {
            Log.d(TAG, "Loading live video (current or past live stream) in hls format...");
            player.openHlsUrl(formatInfo.getHlsManifestUrl());
        } else if (formatInfo.containsUrlFormats()) {
            Log.d(TAG, "Loading url list video. This is always LQ...");
            logFormatPath(formatInfo, "urlList");
            player.openUrlList(formatInfo.createUrlList());
        } else {
            Log.d(TAG, "Empty format info received. Seems future live translation. No video data to pass to the player.");
            player.setTitle(formatInfo.getPlayabilityReason());
            player.showProgressBar(false);
            mSuggestionsController.loadSuggestions(getVideo());
            bgImageUrl = getVideo().getBackgroundUrl();
            player.showOverlay(true);
            reloadVideo(30 * 1_000);
        }

        player.showBackground(bgImageUrl); // remove bg (if video playing) or set another bg
    }

    private void reloadVideo(int delayMs) {
        if (getPlayer() == null) {
            return;
        }

        if (getPlayer().isEngineInitialized()) {
            Log.d(TAG, "Reloading the video...");
            Utils.postDelayed(mReloadVideo, delayMs);
        }
    }

    private void loadNextVideo(int delayMs) {
        if (getPlayer() == null) {
            return;
        }

        if (getPlayer().isEngineInitialized()) {
            Log.d(TAG, "Starting the next video...");
            Utils.postDelayed(mLoadNext, delayMs);
        }
    }

    private void restartEngine(int delayMs) {
        if (getPlayer() != null) {
            Log.d(TAG, "Restarting the engine...");
            Utils.postDelayed(mRestartEngine, delayMs);
        }
    }

    private void openVideoInt(Video item) {
        if (item == null) {
            return;
        }

        disposeActions();

        if (item.hasVideo()) {
            // NOTE: Next clicked: instant playback even a mix
            // NOTE: Bypass PIP fullscreen on next caused by startView
            getMainController().onNewVideo(item);
            //getPlayer().showOverlay(true);
        } else {
            VideoActionPresenter.instance(getContext()).apply(item);
        }
    }

    private boolean isActionsRunning() {
        return RxHelper.isAnyActionRunning(mFormatInfoAction);
    }

    private boolean isTransientNetworkError(Throwable error) {
        if (error == null) {
            return false;
        }
        Throwable current = error;
        while (current != null) {
            String name = current.getClass().getName();
            if (name.contains("SocketTimeoutException") || name.contains("UnknownHostException")
                    || name.contains("ConnectException") || name.contains("IOException")
                    || name.contains("SocketException")) {
                return true;
            }
            current = current.getCause();
        }
        String message = error.getMessage();
        if (message == null) {
            return false;
        }
        String lower = message.toLowerCase();
        return lower.contains("timeout") || lower.contains("unable to resolve host")
                || lower.contains("failed to connect") || lower.contains("network");
    }

    private void handleFormatError(String videoId, Throwable error) {
        PlaybackView player = getPlayer();
        if (player == null) {
            return;
        }
        player.showProgressBar(false);
        long now = SystemClock.elapsedRealtime();
        if (videoId != null && videoId.equals(mLastFormatErrorVideoId)
                && now - mLastFormatErrorAt < FORMAT_ERROR_COOLDOWN_MS) {
            return;
        }
        mLastFormatErrorVideoId = videoId;
        mLastFormatErrorAt = now;
        if (mErrorFixerController != null) {
            mErrorFixerController.runFormatErrorAction(error);
        }
    }

    private void disposeActions() {
        mFormatInfoGeneration++;
        MediaServiceManager.instance().disposeActions();
        RxHelper.disposeActions(mFormatInfoAction);
        mFormatInfoAction = null;
        Utils.removeCallbacks(mReloadVideo, mLoadNext, mRestartEngine, mMetadataSync);
    }

    public void restartEngine() {
        restartEngine(1_000);
    }

    public void reloadVideo() {
        reloadVideo(1_000);
    }

    private void applyPlaybackMode(int playbackMode) {
        if (getPlayer() == null) {
            return;
        }

        Video video = getVideo();
        // Fix simultaneous videos loading (e.g. when playback ends and user opens new video)
        if (video == null || isActionsRunning()) {
            return;
        }

        if (isEmbedPlayer()) {
            playbackMode = PlayerConstants.PLAYBACK_MODE_CLOSE;
        }

        // #147: a Short with no Short after it replays instead of stopping on its last frame
        if ((playbackMode == PlayerConstants.PLAYBACK_MODE_ALL || playbackMode == PlayerConstants.PLAYBACK_MODE_SHUFFLE)
                && video.isShorts && video.isSynced && mSuggestionsController.getNext() == null) {
            playbackMode = PlayerConstants.PLAYBACK_MODE_ONE;
        }

        switch (playbackMode) {
            case PlayerConstants.PLAYBACK_MODE_REVERSE_LIST:
                if (video.hasPlaylist() || video.belongsToChannelUploads() || video.belongsToChannel()) {
                    VideoGroup group = video.getGroup();
                    if (group != null && group.indexOf(video) != 0) { // stop after first
                        onPreviousClicked();
                    }
                    break;
                }
            case PlayerConstants.PLAYBACK_MODE_ALL:
            case PlayerConstants.PLAYBACK_MODE_SHUFFLE:
                loadNext();
                break;
            case PlayerConstants.PLAYBACK_MODE_ONE:
                if (VERSION.SDK_INT <= 19) {
                    // Fix frozen image on Android 4
                    restartEngine();
                } else {
                    getPlayer().setPositionMs(0);
                }
                break;
            case PlayerConstants.PLAYBACK_MODE_CLOSE:
                // Close player if suggestions not shown
                // Except when playing from queue
                if (mPlaylist.getNext() != null && !getPlayerTweaksData().isQueueRespectsPlaybackMode()) {
                    loadNext();
                } else {
                    AppDialogPresenter dialog = getAppDialogPresenter();
                    if (!getPlayer().isSuggestionsShown() && (!dialog.isDialogShown() || dialog.isOverlay())) {
                        dialog.closeDialog();
                        getPlayer().finishReally();
                    }
                }
                break;
            case PlayerConstants.PLAYBACK_MODE_PAUSE:
                // Stop player after each video.
                // Except when playing from queue
                if (mPlaylist.getNext() != null && !getPlayerTweaksData().isQueueRespectsPlaybackMode()) {
                    loadNext();
                } else {
                    stopPlayback();
                }
                break;
            case PlayerConstants.PLAYBACK_MODE_LIST:
                // if video has a playlist load next or restart playlist
                if (video.hasNextPlaylist() || mPlaylist.getNext() != null) {
                    loadNext();
                } else {
                    //restartPlaylistIfNeeded();
                    stopPlayback();
                }
                break;
            default:
                Log.e(TAG, "Undetected repeat mode " + playbackMode);
                break;
        }
    }

    private void stopPlayback() {
        if (getPlayer() == null) {
            return;
        }

        getPlayer().setPositionMs(getPlayer().getDurationMs());
        getPlayer().setPlayWhenReady(false);
        getPlayer().showSuggestions(true);
    }

    private void restartPlaylistIfNeeded() {
        if (getPlayer() == null || getVideo() == null) {
            return;
        }
        
        VideoGroup group = getVideo().getGroup(); // Get the VideoGroup (playlist)

        if (group != null && !group.isEmpty() && getVideo().belongsToSamePlaylistGroup()) {
            openVideoInt(group.get(0));
        } else {
            Log.e(TAG, "VideoGroup is null or empty. Can't restart playlist.");
            stopPlayback();
        }
    }

    private void logFormatPath(MediaItemFormatInfo formatInfo, String chosen) {
        Video video = getVideo();
        Log.d(TAG, "Video %s format path=%s adaptive=%s dash=%s sabr=%s url=%s live=%s highBitrate=%s",
                video != null ? video.videoId : null, chosen, acceptAdaptiveFormats(formatInfo),
                formatInfo.containsDashFormats(), formatInfo.containsSabrFormats(),
                formatInfo.containsUrlFormats(), formatInfo.isLive(),
                getPlayerTweaksData().isHighBitrateFormatsEnabled());
    }

    private boolean acceptAdaptiveFormats(MediaItemFormatInfo formatInfo) {
        if (getPlayerData().isLegacyCodecsForced() && formatInfo.containsUrlFormats()) {
            return false;
        }

        if (getPlayerTweaksData().isHlsStreamsForced() && formatInfo.isLive() && formatInfo.containsHlsUrl()) {
            return false;
        }

        if (formatInfo.isLive() && getPlayerTweaksData().isDashUrlStreamsForced() && formatInfo.containsDashUrl()) {
            return false;
        }

        if (formatInfo.isLive() && getPlayerTweaksData().isHlsStreamsForced() && formatInfo.containsHlsUrl()) {
            return false;
        }

        return true;
    }

    private boolean preferSabrLive(MediaItemFormatInfo formatInfo) {
        return getMediaServiceData().isSabrLiveEnabled() && formatInfo.isLive() && formatInfo.containsSabrFormats();
    }

    private boolean acceptDashLive(MediaItemFormatInfo formatInfo) {
        if (getPlayerTweaksData().isHlsStreamsForced() && formatInfo.isLive() && formatInfo.containsHlsUrl()) {
            return false;
        }

        return formatInfo.isLive() && formatInfo.containsDashUrl();
    }

    @Override
    public void onMetadata(MediaItemMetadata metadata) {
        initRandomNext();
        // Suggestions often arrive after the Short starts playing. Retry the next-Short preload
        // now that getNext() can resolve, so swipe transitions stay warm.
        Video current = getVideo();
        if (current != null && current.isShorts) {
            preloadNextShortMedia();
        }
    }

    private void initRandomNext() {
        MediaServiceManager.instance().disposeActions();

        PlaybackView player = getPlayer();
        PlayerData playerData = getPlayerData();
        Video current = getVideo();

        if (player == null || playerData == null || current == null || current.playlistInfo == null ||
                playerData.getPlaybackMode() != PlayerConstants.PLAYBACK_MODE_SHUFFLE) {
            return;
        }

        // NOTE: Shuffle only user created playlists (size != -1)
        if (current.playlistInfo.getSize() > MIN_SHUFFLE_SIZE) {
            Video video = new Video();
            video.playlistId = current.playlistId;
            video.playlistIndex = Utils.getRandomIndex(current.playlistInfo.getCurrentIndex(), current.playlistInfo.getSize());
            MediaServiceManager.instance().loadMetadata(video, randomMetadata -> {
                if (randomMetadata.getNextVideo() == null) {
                    return;
                }

                current.nextMediaItem = SimpleMediaItem.from(randomMetadata);
                current.isShuffled = true;
                player.setNextTitle(Video.from(current.nextMediaItem));
            });
        }
        //else {
        //    VideoGroup topRow = player.getSuggestionsByIndex(0); // the playlist row
        //
        //    if (topRow != null && topRow.isChapters()) {
        //        topRow = player.getSuggestionsByIndex(1);
        //    }
        //
        //    if (topRow != null) {
        //        int currentIdx = topRow.indexOf(current);
        //        int randomIndex = Utils.getRandomIndex(currentIdx, topRow.getSize());
        //
        //        if (randomIndex != -1) {
        //            Video nextVideo = topRow.get(randomIndex);
        //            current.nextMediaItem = SimpleMediaItem.from(nextVideo);
        //            current.isShuffled = true;
        //            player.setNextTitle(nextVideo);
        //        }
        //    }
        //}
    }

    private int getPlaybackMode() {
        int playbackMode = getPlayerData().getPlaybackMode();

        Video video = getVideo();
        if (video != null && video.finishOnEnded) {
            playbackMode = PlayerConstants.PLAYBACK_MODE_CLOSE;
        } else if (video != null && video.belongsToShortsGroup() && getPlayerTweaksData().isLoopShortsEnabled()) {
            playbackMode = PlayerConstants.PLAYBACK_MODE_ONE;
        }
        return playbackMode;
    }

    /**
     * Fix stretched video for a couple milliseconds (before the onVideoSizeChanged gets called)
     */
    private void applyAspectRatio(MediaItemFormatInfo formatInfo) {
        if (getPlayer() == null) {
            return;
        }

        // Fix stretched video for a couple milliseconds (before the onVideoSizeChanged gets called)
        if (formatInfo.containsDashFormats() && formatInfo.getAdaptiveFormats() != null && !formatInfo.getAdaptiveFormats().isEmpty()) {
            MediaFormat format = formatInfo.getAdaptiveFormats().get(0);
            int width = format.getWidth();
            int height = format.getHeight();
            boolean isShorts = width < height;
            if (width > 0 && height > 0 && (getPlayerData().getAspectRatio() == PlayerData.ASPECT_RATIO_DEFAULT || isShorts)) {
                getPlayer().setAspectRatio((float) width / height);
            } else {
                getPlayer().setAspectRatio(getPlayerData().getAspectRatio());
            }
        }
    }

    private void preloadNextVideoIfNeeded() {
        if (isEmbedPlayer() || getPlayer() == null || getVideo() == null || getVideo().isLive) {
            return;
        }

        if (getPlayer().getDurationMs() - getPlayer().getPositionMs() < 50_000) {
            prefetchFormatInfo(mSuggestionsController.getNext());
        }
    }

    /**
     * Warm the single-slot format-info cache for the next Short/video. The result is consumed by
     * {@link #loadFormatInfo(Video)} when the user swipes or the next video starts.
     */
    public void prefetchFormatInfo(Video video) {
        if (video == null || video.videoId == null || video.isLive || isEmbedPlayer() || getPlayer() == null) {
            return;
        }

        MediaItemFormatInfo cached = null;
        synchronized (mPrefetchLock) {
            if (video.videoId.equals(mPrefetchedVideoId) && mPrefetchedFormatInfo != null
                    && SystemClock.elapsedRealtime() - mPrefetchedAt <= FORMAT_INFO_CACHE_TTL_MS) {
                cached = mPrefetchedFormatInfo;
            }
        }
        if (cached != null) {
            requestShortsPreload(video, cached);
            return;
        }

        if (video.videoId.equals(mPrefetchingVideoId) && mPrefetchAction != null && !mPrefetchAction.isDisposed()) {
            return;
        }

        ServiceManager manager = YouTubeServiceManager.instance();
        manager.allowRestrictedVideos(!getGeneralData().isChildModeEnabled());
        MediaItemService service = manager.getMediaItemService();
        if (service == null) {
            return;
        }

        RxHelper.disposeActions(mPrefetchAction);
        mPendingPrefetchVideoId = null;
        final int generation = ++mPrefetchGeneration;
        final String prefetchId = video.videoId;
        mPrefetchingVideoId = prefetchId;
        mPrefetchAction = service.getFormatInfoObserve(prefetchId)
                .subscribe(
                        info -> {
                            // A newer prefetch may have replaced this request; never let the old
                            // callback overwrite the new cache or clear its in-flight marker.
                            if (generation != mPrefetchGeneration
                                    || !prefetchId.equals(mPrefetchingVideoId)) {
                                return;
                            }
                            boolean pending = prefetchId.equals(mPendingPrefetchVideoId);
                            if (info != null && pending) {
                                Video current = getVideo();
                                if (current != null && Helpers.equals(prefetchId, current.videoId)) {
                                    mPendingPrefetchVideoId = null;
                                    mPrefetchingVideoId = null;
                                    processFormatInfo(info);
                                    return;
                                }
                            }
                            if (info != null) {
                                synchronized (mPrefetchLock) {
                                    mPrefetchedVideoId = prefetchId;
                                    mPrefetchedFormatInfo = info;
                                    mPrefetchedAt = SystemClock.elapsedRealtime();
                                }
                            }
                            mPendingPrefetchVideoId = null;
                            mPrefetchingVideoId = null;
                            if (info != null) {
                                requestShortsPreload(video, info);
                            }
                        },
                        error -> {
                            if (generation != mPrefetchGeneration
                                    || !prefetchId.equals(mPrefetchingVideoId)) {
                                return;
                            }
                            if (prefetchId.equals(mPendingPrefetchVideoId)) {
                                Video current = getVideo();
                                if (current != null && Helpers.equals(prefetchId, current.videoId)) {
                                    mPendingPrefetchVideoId = null;
                                    mPrefetchingVideoId = null;
                                    handleFormatError(prefetchId, error);
                                    return;
                                }
                            }
                            Log.e(TAG, "prefetchFormatInfo error: %s", error.getMessage());
                            mPendingPrefetchVideoId = null;
                            mPrefetchingVideoId = null;
                        });
    }

    private void updateShortsPreloadActive(Video video) {
        ShortsNextPreloader preloader = getShortsPreloader();
        if (preloader == null) {
            return;
        }
        if (video != null && video.isShorts && !video.isLive) {
            preloader.setActiveVideo(video.videoId);
        } else {
            cancelShortsPreloadPending();
            preloader.setActiveVideo(null);
        }
    }

    private void cancelShortsPreloadPending() {
        ShortsNextPreloader preloader = getShortsPreloader();
        if (preloader != null) {
            preloader.cancelAll();
        }
    }

    private void cancelShortsPreload() {
        ShortsNextPreloader preloader = getShortsPreloader();
        if (preloader != null) {
            preloader.cancelAll();
            preloader.setActiveVideo(null);
        }
    }

    /**
     * Cancel any next-video/next-Short prefetch and media preload that would keep downloading
     * video data while the player is in audio-only background mode.
     */
    public void cancelBackgroundPreloads() {
        disposePrefetch();
        clearPrefetchedFormatInfo();
        cancelShortsPreloadPending();
    }

    private ShortsNextPreloader getShortsPreloader() {
        return ShortsNextPreloader.get(getContext());
    }

    /**
     * After a Short starts playing (or after a swipe replaced it), warm at most the immediate next
     * Short: format info first, then the capped media prefix when its info arrives.
     */
    private void preloadNextShortMedia() {
        Video current = getVideo();
        if (current == null || !current.isShorts || current.isLive || isEmbedPlayer() || getPlayer() == null) {
            return;
        }
        Video next = mSuggestionsController != null ? mSuggestionsController.getNext() : null;
        if (next == null || !next.isShorts || next.isLive) {
            cancelShortsPreloadPending();
            return;
        }
        MediaItemFormatInfo cached = peekPrefetchedFormatInfo(next.videoId);
        if (cached != null) {
            requestShortsPreload(next, cached);
        } else {
            prefetchFormatInfo(next);
        }
    }

    private void requestShortsPreload(Video target, MediaItemFormatInfo info) {
        if (target == null || !target.isShorts || target.isLive || info == null) {
            return;
        }
        Video current = getVideo();
        if (current == null || !current.isShorts || Helpers.equals(current.videoId, target.videoId)) {
            return;
        }
        PlaybackView player = getPlayer();
        // Do not compete while the active Short is stalled on buffering; onPlay retries later.
        // Paused Shorts still preload the next one so the following swipe starts warm.
        if (player == null || player.isLoading()
                || (!player.isPlaying() && player.getPlayWhenReady())) {
            return;
        }
        ShortsNextPreloader preloader = getShortsPreloader();
        if (preloader == null) {
            return;
        }
        int preferredHeight = 0;
        FormatItem videoFormat = player.getVideoFormat();
        if (videoFormat != null && videoFormat.getHeight() > 0) {
            preferredHeight = videoFormat.getHeight();
        }
        boolean adaptiveAccepted = acceptAdaptiveFormats(info);
        boolean highBitrateMerged = getPlayerTweaksData().isHighBitrateFormatsEnabled()
                && info.hasExtendedHlsFormats();
        preloader.requestPreload(target, info, adaptiveAccepted, highBitrateMerged, preferredHeight);
    }

    private MediaItemFormatInfo peekPrefetchedFormatInfo(String videoId) {
        if (videoId == null) {
            return null;
        }
        synchronized (mPrefetchLock) {
            if (mPrefetchedFormatInfo != null && videoId.equals(mPrefetchedVideoId)
                    && SystemClock.elapsedRealtime() - mPrefetchedAt <= FORMAT_INFO_CACHE_TTL_MS) {
                return mPrefetchedFormatInfo;
            }
            return null;
        }
    }

    private MediaItemFormatInfo takePrefetchedFormatInfo(String videoId) {
        if (videoId == null) {
            return null;
        }

        synchronized (mPrefetchLock) {
            if (mPrefetchedFormatInfo == null) {
                return null;
            }
            if (SystemClock.elapsedRealtime() - mPrefetchedAt > FORMAT_INFO_CACHE_TTL_MS) {
                mPrefetchedVideoId = null;
                mPrefetchedFormatInfo = null;
                return null;
            }
            if (videoId.equals(mPrefetchedVideoId)) {
                MediaItemFormatInfo info = mPrefetchedFormatInfo;
                mPrefetchedVideoId = null;
                mPrefetchedFormatInfo = null;
                return info;
            }
            return null;
        }
    }

    private void clearPrefetchedFormatInfo() {
        synchronized (mPrefetchLock) {
            mPrefetchedVideoId = null;
            mPrefetchedFormatInfo = null;
            mPrefetchedAt = 0;
        }
    }

    private void disposePrefetch() {
        mPrefetchGeneration++;
        RxHelper.disposeActions(mPrefetchAction);
        mPrefetchAction = null;
        mPrefetchingVideoId = null;
        mPendingPrefetchVideoId = null;
    }
}
