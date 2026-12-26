package com.youtubeneo.app.common.app.models.playback.controllers;

import android.text.TextUtils;
import android.util.Pair;

import androidx.core.content.ContextCompat;

import com.youtubeneo.mediaserviceinterfaces.ContentService;
import com.youtubeneo.mediaserviceinterfaces.MediaItemService;
import com.youtubeneo.mediaserviceinterfaces.data.ChapterItem;
import com.youtubeneo.mediaserviceinterfaces.data.DislikeData;
import com.youtubeneo.mediaserviceinterfaces.data.MediaGroup;
import com.youtubeneo.mediaserviceinterfaces.data.MediaItem;
import com.youtubeneo.mediaserviceinterfaces.data.MediaItemMetadata;
import com.youtubeneo.sharedutils.helpers.Helpers;
import com.youtubeneo.sharedutils.helpers.MessageHelpers;
import com.youtubeneo.sharedutils.mylogger.Log;
import com.youtubeneo.sharedutils.rx.RxHelper;
import com.youtubeneo.app.common.R;
import com.youtubeneo.app.common.app.models.data.Playlist;
import com.youtubeneo.app.common.app.models.data.Video;
import com.youtubeneo.app.common.app.models.data.VideoGroup;
import com.youtubeneo.app.common.app.models.playback.BasePlayerController;
import com.youtubeneo.app.common.app.models.playback.manager.PlayerConstants;
import com.youtubeneo.app.common.app.models.playback.ui.OptionItem;
import com.youtubeneo.app.common.app.models.playback.ui.SeekBarSegment;
import com.youtubeneo.app.common.app.models.playback.ui.UiOptionItem;
import com.youtubeneo.app.common.app.presenters.AppDialogPresenter;
import com.youtubeneo.app.common.app.presenters.PlaybackPresenter;
import com.youtubeneo.app.common.misc.BrowseProcessorManager;
import com.youtubeneo.app.common.misc.MediaServiceManager;
import com.youtubeneo.app.common.prefs.GeneralData;
import com.youtubeneo.app.common.utils.Utils;
import com.youtubeneo.youtubeapi.service.YouTubeServiceManager;
import io.reactivex.Observable;
import io.reactivex.disposables.CompositeDisposable;
import io.reactivex.disposables.Disposable;

import java.util.ArrayList;
import java.util.List;

public class SuggestionsController extends BasePlayerController {
    private static final String TAG = SuggestionsController.class.getSimpleName();
    private final List<Disposable> mActions = new ArrayList<>();
    private final CompositeDisposable mPageActions = new CompositeDisposable();
    private MediaItemService mMediaItemService;
    private ContentService mContentService;
    private BrowseProcessorManager mBrowseProcessor;
    private Video mNextSectionVideo;
    private String mSuggestionsRequestVideoId;
    private int mFocusCount;
    private int mNextRetryCount;
    private volatile boolean mShortsPageLoading;
    private List<ChapterItem> mChapters;
    private final Runnable mChapterHandler = this::startChapterNotificationServiceIfNeededInt;
    private static final int MAX_PLAYLIST_CONTINUATIONS = 20;
    private static final int CHAPTER_NOTIFICATION_Id = 565;

    private interface OnVideoGroup {
        void onVideoGroup(VideoGroup group);
    }

    private interface OnMetadata {
        void onMetadata(MediaItemMetadata metadata);
    }

    @Override
    public void onInit() {
        mBrowseProcessor = new BrowseProcessorManager(getContext(), PlaybackPresenter.instance(getContext())::syncItem);
        mMediaItemService = YouTubeServiceManager.instance().getMediaItemService();
        mContentService = YouTubeServiceManager.instance().getContentService();
    }

    @Override
    public void onNewVideo(Video video) {
        // Remote control fix. Slow network fix. Suggestions may still be loading.
        // This could lead to changing current video info (title, id etc) to wrong one.
        disposeActions();
        mSuggestionsRequestVideoId = null;
        //mCurrentGroup = video.getGroup(); // disable garbage collected
        //appendNextSectionVideoIfNeeded(video); // ConcurrentModificationException error
    }

    /**
     * Improve video load time by running a fetch after load event. For Shorts, start the fetch
     * as soon as the source changes so the next Short's metadata is ready before the swipe.
     */
    @Override
    public void onVideoLoaded(Video item) {
        loadSuggestions(item);
    }

    @Override
    public void onSourceChanged(Video item) {
        if (item != null && item.isShorts && item.videoId != null
                && !item.videoId.equals(mSuggestionsRequestVideoId)) {
            loadSuggestions(item);
        }
    }

    @Override
    public void onEngineReleased() {
        disposeActions();
        mPageActions.clear();
        mShortsPageLoading = false;
        mSuggestionsRequestVideoId = null;
    }

    @Override
    public void onFinish() {
        disposeActions();
        mPageActions.clear();
        mShortsPageLoading = false;
        mSuggestionsRequestVideoId = null;
    }

    /** Whether the Shorts feed still has a page to load after the one that holds this video. */
    public boolean hasMoreShorts(Video current) {
        VideoGroup group = current != null ? current.getGroup() : null;
        return group != null && !TextUtils.isEmpty(group.getNextPageKey());
    }

    /**
     * Load the next page of the Shorts feed into the current group. Called by the swipe wait
     * loop; not gated by a distance rule and not treated as prefetch.
     */
    public void requestNextShortsPage(Video current) {
        if (current == null || !current.isShorts || mShortsPageLoading) {
            return;
        }

        VideoGroup group = current.getGroup();
        if (group == null || group.isEmpty() || TextUtils.isEmpty(group.getNextPageKey())) {
            return;
        }
        if (group.getMediaGroup() == null || getPlayer() == null) {
            return;
        }

        mShortsPageLoading = true;
        final VideoGroup g = group;
        final Video requested = current;
        final java.util.concurrent.atomic.AtomicReference<Disposable> ref =
                new java.util.concurrent.atomic.AtomicReference<>();
        Disposable pageAction = mContentService.continueGroupObserve(g.getMediaGroup())
                .doFinally(() -> {
                    mShortsPageLoading = false;
                    Disposable done = ref.get();
                    if (done != null) {
                        mPageActions.delete(done);
                    }
                })
                .subscribe(
                        result -> {
                            if (getPlayer() == null || result == null || !sameVideo(getVideo(), requested)) {
                                return;
                            }
                            VideoGroup videoGroup = VideoGroup.from(g, result);
                            mBrowseProcessor.process(videoGroup);
                            getPlayer().updateSuggestions(videoGroup);
                            getPlayer().setNextTitle(getNext());
                            Log.d(TAG, "next shorts page appended, group size: %s", videoGroup.getSize());
                        },
                        error -> Log.e(TAG, "shorts page error: %s", error.getMessage())
                );
        ref.set(pageAction);
        if (!pageAction.isDisposed()) {
            mPageActions.add(pageAction);
        }
    }

    @Override
    public void onScrollEnd(Video item) {
        if (item == null) {
            Log.e(TAG, "Can't scroll. Video is null.");
            return;
        }

        VideoGroup group = item.getGroup();

        continueGroup(group);
    }

    @Override
    public void onSuggestionItemClicked(Video item) {
        markAsQueueIfNeeded(item);
    }

    @Override
    public void onControlsShown(boolean shown) {
        if (shown) {
            focusCurrentChapter();
        } else {
            startChapterNotificationServiceIfNeeded();
        }
    }

    @Override
    public void onSeekEnd() {
        if (getPlayer() == null) {
            return;
        }

        if (getPlayer().isControlsShown()) {
            focusCurrentChapter();
        } else {
            startChapterNotificationServiceIfNeeded();
        }
    }

    @Override
    public void onSeekPositionChanged(long positionMs) {
        if (getPlayer() != null && getPlayer().isControlsShown()) {
            updateSeekPreviewTitle(positionMs);
        }
    }

    public void onNextChapter() {
        if (getPlayer() == null) {
            return;
        }

        ChapterItem nextChapter = getNextChapter();
        getPlayer().setPositionMs(nextChapter != null ? nextChapter.getStartTimeMs() : getPlayer().getDurationMs());
        if (nextChapter != null) {
            MessageHelpers.showMessage(getContext(), nextChapter.getTitle());
        }
    }

    @Override
    public void onTickle() {
        updateLiveDescription();
    }

    private void updateLiveDescription() {
        if (getPlayer() == null || !getPlayer().isPlaying()) {
            return;
        }

        Video video = getVideo();

        if (video == null || !video.isLive || RxHelper.isAnyActionRunning(mActions)) {
            return;
        }

        loadMetadata(video, metadata -> syncCurrentVideo(metadata, video));
    }

    private void continueGroup(VideoGroup group) {
        continueGroup(group, null, true);
    }

    private void continueGroup(VideoGroup group, boolean showLoading) {
        continueGroup(group, null, showLoading);
    }

    private void continueGroup(VideoGroup group, OnVideoGroup callback, boolean showLoading) {
        if (getPlayer() == null || group == null) {
            Log.e(TAG, "Can't continue group. The group is null.");
            return;
        }

        // A group without a continuation key cannot page. Requesting anyway cost a failed network
        // call per attempt (the Shorts next-video scan retries three times per video).
        if (TextUtils.isEmpty(group.getNextPageKey())) {
            return;
        }

        Log.d(TAG, "continueGroup: start continue group: " + group.getTitle());

        if (showLoading) {
            getPlayer().showProgressBar(true);
        }

        MediaGroup mediaGroup = group.getMediaGroup();

        Disposable continueAction = mContentService.continueGroupObserve(mediaGroup)
                .subscribe(
                        continueMediaGroup -> {
                            getPlayer().showProgressBar(false);

                            VideoGroup videoGroup = VideoGroup.from(group, continueMediaGroup);
                            getPlayer().updateSuggestions(videoGroup);
                            mBrowseProcessor.process(videoGroup);

                            mergeUserAndRemoteQueue(videoGroup);

                            if (callback != null) {
                                callback.onVideoGroup(videoGroup);
                            } else {
                                continueGroupIfNeeded(videoGroup);
                            }
                        },
                        error -> {
                            Log.e(TAG, "continueGroup error: %s", error.getMessage());
                            if (getPlayer() != null) {
                                getPlayer().showProgressBar(false);
                            }
                        },
                        () -> {
                            if (getPlayer() != null) {
                                getPlayer().showProgressBar(false);
                            }
                        }
                );

        mActions.add(continueAction);
    }

    private void syncCurrentVideo(MediaItemMetadata mediaItemMetadata, Video video) {
        if (getPlayer() == null) {
            return;
        }

        video.sync(mediaItemMetadata);
        getPlayer().setVideo(video);

        getPlayer().setNextTitle(getNext());

        appendDislikes(video);
    }

    /**
     * #147: YouTube's own "next video" is usually a long video, even after a Short. A Short must
     * only be followed by a Short (see findNextSectionVideo for the section list). A real
     * playlist keeps its order: the user chose it. Mixes ("RD") are YouTube's picks, so filtered.
     */
    static boolean canFollow(Video current, MediaItem next) {
        return next != null && (!current.isShorts || next.isShorts()
                || (current.hasPlaylist() && !Helpers.startsWith(current.getPlaylistId(), "RD")));
    }

    public void loadSuggestions(Video video) {
        if (isEmbedPlayer() || video == null) {
            return;
        }

        mSuggestionsRequestVideoId = video.videoId;
        clearSuggestionsIfNeeded(video);
        loadMetadata(video, metadata -> updateSuggestions(metadata, video));
    }

    private void loadMetadata(Video video, OnMetadata callback) {
        disposeActions();

        if (video == null) {
            Log.e(TAG, "loadSuggestions: video is null");
            return;
        }

        Observable<MediaItemMetadata> observable;

        // NOTE: Load suggestions from mediaItem isn't robust. Because playlistId may be initialized from RemoteControlManager.
        // Video might be loaded from Channels section (has playlistParams)
        observable = mMediaItemService.getMetadataObserve(video.videoId, video.getPlaylistId(), video.playlistIndex, video.playlistParams);

        Disposable metadataAction = observable
                .subscribe(
                        callback::onMetadata,
                        error -> {
                            // Usual errors here is something with title parsing
                            String message = error.getMessage();
                            Log.e(TAG, "loadSuggestions error: %s", message);
                            if (!Helpers.containsAny(message, "fromNullable result is null")) {
                                MessageHelpers.showLongMessage(getContext(), "loadSuggestions error: %s", message);
                            }
                            if (video.videoId != null && video.videoId.equals(mSuggestionsRequestVideoId)) {
                                mSuggestionsRequestVideoId = null;
                            }
                            error.printStackTrace();
                        }
                );

        mActions.add(metadataAction);
    }

    public Video getNext() {
        if (getPlayer() == null || getVideo() == null) {
            return null;
        }

        Video current = getVideo();
        Video result = null;
        Video next = Playlist.instance().getNext();
        // The Shorts feed group holds the following Shorts (the previous direction already reads
        // it). Without this fallback the next target only existed after the asynchronous section
        // scan finished, so a swipe up right after opening a Short found nothing and snapped back.
        Video groupNext = current.isShorts ? getNextFromGroup(current) : null;

        if (next != null && !sameVideo(next, current)) {
            result = next;
        } else if (!current.isShuffled &&
                Helpers.startsWith(current.getPlaylistId(), "RD") &&
                current.hasNextPlaylist() && canFollow(current, current.nextMediaItem)
                && isAcceptableNext(current, Video.from(current.nextMediaItem))) {
            result = Video.from(current.nextMediaItem);
        } else if (mNextSectionVideo != null && !current.isShuffled
                && isAcceptableNext(current, mNextSectionVideo)) {
            result = mNextSectionVideo;
        } else if (groupNext != null) {
            result = groupNext;
        } else if (canFollow(current, current.nextMediaItem)) {
            Video candidate = Video.from(current.nextMediaItem);
            if (isAcceptableNext(current, candidate)) {
                result = candidate;
            }
        }

        return result;
    }

    /**
     * For Shorts, never silently fall back to the current Short or to a Short already
     * watched earlier in the queue: that is what made the feed bounce between two videos.
     */
    private static boolean isAcceptableNext(Video current, Video candidate) {
        if (candidate == null || sameVideo(current, candidate)) {
            return false;
        }
        if (current.isShorts && candidate.videoId != null
                && Playlist.instance().containsVisited(candidate.videoId)) {
            return false;
        }
        return true;
    }

    /** The following item inside the current feed group (the next Short), or null. */
    private Video getNextFromGroup(Video current) {
        VideoGroup group = current.getGroup();
        if (group == null || group.isEmpty()) {
            return null;
        }

        List<Video> videos = group.getVideos();
        int index = -1;
        for (int i = 0; i < videos.size(); i++) {
            if (sameVideo(videos.get(i), current)) {
                index = i;
                break;
            }
        }
        if (index < 0) {
            return null;
        }

        for (int i = index + 1; i < videos.size(); i++) {
            Video candidate = videos.get(i);
            if (candidate.hasVideo() && !candidate.isUpcoming
                    && (!candidate.isShorts || current.isShorts)
                    && isAcceptableNext(current, candidate)) {
                return candidate;
            }
        }

        return null;
    }

    private static boolean sameVideo(Video first, Video second) {
        if (first == null || second == null) {
            return false;
        }
        if (first.videoId != null && second.videoId != null) {
            return first.videoId.equals(second.videoId);
        }
        return first.equals(second);
    }

    public Video getPrevious() {
        if (getPlayer() == null || getVideo() == null) {
            return null;
        }

        Video result = getPreviousFromGroup(getVideo());

        if (result == null) {
            Video previous = Playlist.instance().getPrevious();

            if (previous != null && !sameVideo(previous, getVideo())) {
                result = previous;
            }
        }

        return result;
    }

    private Video getPreviousFromGroup(Video current) {
        Video result = null;

        if (current != null) {
            VideoGroup group = current.getGroup();

            if (group != null && !group.isEmpty()) {
                Video previous = null;
                // #113: mirror findNextSectionVideo, swiping back from a Short stays on Shorts.
                boolean shortsOnly = current.isShorts;

                for (Video item : group.getVideos()) {
                    if (sameVideo(item, current)) {
                        result = previous;
                        break;
                    }

                    if (item.hasVideo() && !item.isUpcoming && (!shortsOnly || item.isShorts)) {
                        previous = item;
                    }
                }
            }
        }

        return result;
    }

    private void clearSuggestionsIfNeeded(Video video) {
        if (video == null || getPlayer() == null) {
            return;
        }

        // Frees a lot of memory
        if (video.isRemote || !getPlayer().isSuggestionsShown()) {
            getPlayer().clearSuggestions();
        }
    }

    private void updateSuggestions(MediaItemMetadata mediaItemMetadata, Video video) {
        Video current = getVideo();
        if (current != null && video != null && current.videoId != null
                && !current.videoId.equals(video.videoId)) {
            // A late response for the previous video must not overwrite the current one.
            return;
        }

        syncCurrentVideo(mediaItemMetadata, video);

        appendSuggestions(video, mediaItemMetadata);

        // After video suggestions
        callListener(mediaItemMetadata);
    }

    private void appendSuggestions(Video video, MediaItemMetadata mediaItemMetadata) {
        if (video == null || getPlayer() == null) {
            return;
        }

        if (!video.isRemote && getPlayer().isSuggestionsShown()) {
            Log.d(TAG, "Suggestions is opened. Seems that user want to stay here.");
            return;
        }

        getPlayer().clearSuggestions(); // clear previous videos

        appendChaptersIfNeeded(mediaItemMetadata);

        mergePlaybackAndRemoteQueueIfNeeded(video, mediaItemMetadata);

        appendSectionPlaylistIfNeeded(video);

        List<MediaGroup> suggestions = mediaItemMetadata.getSuggestions();

        if (suggestions == null) {
            String msg = "loadSuggestions: Can't obtain suggestions for video: " + video.getTitle();
            Log.e(TAG, msg);
            return;
        }

        int groupIndex = -1;
        int suggestRows = -1;

        if (GeneralData.instance(getContext()).isChildModeEnabled() || getPlayerTweaksData().isSuggestionsDisabled()) {
            suggestRows = video.hasPlaylist() ? 1 : 0;
        }

        for (MediaGroup group : suggestions) {
            groupIndex++;

            if (groupIndex == suggestRows) {
                break;
            }

            // Remove duplicated playlist
            if (groupIndex == 0 && video.isSectionPlaylistEnabled(getContext()) && video.belongsToSamePlaylistGroup()) {
                continue;
            }

            if (group != null && !group.isEmpty()) {
                VideoGroup videoGroup = VideoGroup.from(group);

                if (TextUtils.isEmpty(videoGroup.getTitle())) {
                    videoGroup.setTitle(getContext().getString(R.string.suggestions));
                    if (getPlayerTweaksData().isSuggestionsHorizontallyScrolled()) {
                        videoGroup.setId(videoGroup.getTitle().hashCode()); // merge by the id
                    }
                }

                getPlayer().updateSuggestions(videoGroup);
                mBrowseProcessor.process(videoGroup);

                if (groupIndex == 0) {
                    focusAndContinueIfNeeded(videoGroup);
                } else {
                    continueGroupIfNeeded(videoGroup);
                }
            }
        }
    }

    /**
     * Merge remote queue with player's queue (when phone cast just started or user clicked on playlist item)
     */
    private void mergePlaybackAndRemoteQueueIfNeeded(Video video, MediaItemMetadata metadata) {
        // Ensure that the user pressed video thumb on the phone
        if (video.isRemote && video.remotePlaylistId != null) {
            // Create user queue from remote queue

            List<MediaGroup> suggestions = metadata.getSuggestions();

            if (suggestions != null && !suggestions.isEmpty()) {
                MediaGroup remoteRow = suggestions.get(0);

                VideoGroup remoteGroup = VideoGroup.from(remoteRow);

                suggestions.remove(remoteRow);

                appendRemoteQueueIfNeeded(video, remoteGroup);
            }
        } else {
            appendPlaybackQueueIfNeeded();
        }
    }

    private void mergeUserAndRemoteQueue(VideoGroup videoGroup) {
        if (getPlayer() == null || getVideo() == null)
            return;

        Video video = getVideo();
        if (videoGroup.isQueue) {
            Playlist.instance().addAll(videoGroup.getVideos());
            Playlist.instance().setCurrent(video);
        }
    }

    private void appendPlaybackQueueIfNeeded() {
        if (getPlayer() == null)
            return;

        Playlist playlist = Playlist.instance();

        if (playlist.hasNext()) {
            List<Video> queue = playlist.getAllAfterCurrent();

            VideoGroup videoGroup = VideoGroup.from(queue);
            videoGroup.setTitle(getContext().getString(R.string.action_playback_queue));
            videoGroup.setId(videoGroup.getTitle().hashCode());
            videoGroup.setType(MediaGroup.TYPE_PLAYBACK_QUEUE);

            getPlayer().updateSuggestions(videoGroup);
        }
    }

    private void appendRemoteQueueIfNeeded(Video video, VideoGroup remoteGroup) {
        if (getPlayer() == null)
            return;

        remoteGroup.removeAllBefore(video);
        remoteGroup.stripPlaylistInfo(); // prefer user queue even when a phone disconnected

        if (remoteGroup.contains(video)) {
            Playlist playlist = Playlist.instance();
            playlist.removeAllAfterCurrent();
            playlist.addAll(remoteGroup.getVideos());
            playlist.setCurrent(video);
        }

        remoteGroup.setTitle(getContext().getString(R.string.action_playback_queue));
        remoteGroup.setId(remoteGroup.getTitle().hashCode());
        remoteGroup.setType(MediaGroup.TYPE_PLAYBACK_QUEUE);
        remoteGroup.isQueue = true;

        remoteGroup.setAction(VideoGroup.ACTION_REPLACE);
        getPlayer().updateSuggestions(remoteGroup);

        if (!remoteGroup.contains(video) && remoteGroup.getSize() < 100) {
            continueGroup(remoteGroup, group -> appendRemoteQueueIfNeeded(video, group), false);
        }
    }

    private void addChapterMarkersIfNeeded() {
        if (getPlayer() == null || mChapters == null) {
            return;
        }

        getPlayer().setSeekBarSegments(toSeekBarSegments(mChapters));
    }

    private void appendChapterSuggestionsIfNeeded() {
        if (getPlayer() == null || mChapters == null) {
            return;
        }

        VideoGroup videoGroup = VideoGroup.fromChapters(mChapters, getContext().getString(R.string.chapters));

        getPlayer().updateSuggestions(videoGroup);
    }

    private void startChapterNotificationServiceIfNeeded() {
        if (getPlayerTweaksData().isChapterNotificationEnabled()) {
            Utils.postDelayed(mChapterHandler, 1_000); // small delay to give a chance to complete dialog transitions
        }
    }

    private void startChapterNotificationServiceIfNeededInt() {
        if (getPlayer() == null) {
            return;
        }

        Utils.removeCallbacks(mChapterHandler);

        Pair<ChapterItem, Integer> currentChapter = getCurrentChapter();
        showChapterDialog(currentChapter != null ? currentChapter.first : null);

        if (mChapters == null) {
            return;
        }

        long positionMs = getPlayer().getPositionMs();

        ChapterItem chapter = getNextChapter();

        if (chapter != null) {
            Utils.postDelayed(mChapterHandler, (long) ((chapter.getStartTimeMs() - positionMs) * getPlayer().getSpeed()));
        }
    }

    private void appendChaptersIfNeeded(MediaItemMetadata mediaItemMetadata) {
        mChapters = mediaItemMetadata.getChapters();
        
        addChapterMarkersIfNeeded();
        appendChapterSuggestionsIfNeeded();
        startChapterNotificationServiceIfNeeded();
        focusCurrentChapter();
    }

    private void appendSectionPlaylistIfNeeded(Video video) {
        if (getPlayer() == null) {
            return;
        }

        if (!video.isSectionPlaylistEnabled(getContext())) {
            // Important fix. Gives priority to playlist or suggestion.
            mNextSectionVideo = null;
            return;
        }

        VideoGroup group = video.getGroup();

        if (group != null) {
            // Make the index consistent with the other sections.
            group.setPosition(-1);
            getPlayer().updateSuggestions(group);
            focusAndContinueIfNeeded(group, () -> findNextSectionVideoIfNeeded(video));
        }
    }

    private void markAsQueueIfNeeded(Video item) {
        List<Video> afterCurrent = Playlist.instance().getAllAfterCurrent();

        if (afterCurrent != null && afterCurrent.contains(item)) {
            item.fromQueue = true;
        }
    }

    private void focusCurrentChapter() {
        if (getPlayer() == null || !getPlayer().isControlsShown()) {
            return;
        }

        VideoGroup group = getPlayer().getSuggestionsByIndex(0);

        if (group == null || group.isEmpty() || !group.getVideos().get(0).isChapter) {
            return;
        }

        Pair<ChapterItem, Integer> currentChapter = getCurrentChapter();

        if (currentChapter != null) {
            getPlayer().focusSuggestedItem(currentChapter.second);
            getPlayer().setSeekPreviewTitle(currentChapter.first.getTitle());
        }
    }

    private void updateSeekPreviewTitle(long positionMs) {
        if (getPlayer() == null || !getPlayer().isControlsShown()) {
            return;
        }

        Pair<ChapterItem, Integer> currentChapter = getCurrentChapter(positionMs);

        if (currentChapter != null) {
            getPlayer().setSeekPreviewTitle(currentChapter.first.getTitle());
        }
    }

    private List<SeekBarSegment> toSeekBarSegments(List<ChapterItem> chapters) {
        if (chapters == null) {
            return null;
        }

        List<SeekBarSegment> result = new ArrayList<>();
        long markLengthMs = getPlayer().getDurationMs() / 10000;

        for (ChapterItem chapter : chapters) {
            if (chapter.getStartTimeMs() == 0) {
                continue;
            }

            SeekBarSegment seekBarSegment = new SeekBarSegment();
            float startRatio = (float) chapter.getStartTimeMs() / getPlayer().getDurationMs(); // Range: [0, 1]
            float endRatio = (float) (chapter.getStartTimeMs() + markLengthMs) / getPlayer().getDurationMs(); // Range: [0, 1]
            seekBarSegment.startProgress = startRatio;
            seekBarSegment.endProgress = endRatio;
            seekBarSegment.color = ContextCompat.getColor(getContext(), R.color.black);
            result.add(seekBarSegment);
        }

        return result;
    }

    /**
     * Most tiny ui has 8 cards in a row or 24 in grid.
     */
    private void continueGroupIfNeeded(VideoGroup group) {
        if (getPlayer() == null) {
            return;
        }

        if (MediaServiceManager.instance().shouldContinueRowGroup(getContext(), group)) {
            continueGroup(group, getPlayer().isSuggestionsShown());
        }
    }

    private void focusAndContinueIfNeeded(VideoGroup group) {
       focusAndContinueIfNeeded(group, () -> {});
    }

    private void focusAndContinueIfNeeded(VideoGroup group, Runnable onDone) {
        if (getPlayer() == null) {
            return;
        }

        Video video = getVideo();

        if (group == null || group.isEmpty() || video == null || !video.hasVideo()) {
            return;
        }

        int index = group.getVideos().indexOf(video);

        if (index >= 0) { // continuation group starts with zero index
            Log.d(TAG, "Found current video index: %s", index);
            Video found = group.getVideos().get(index);
            if (!found.isMix() || video.isSectionPlaylistEnabled(getContext())) {
                getPlayer().focusSuggestedItem(found);
            }
            mFocusCount = 0; // Stop the continuation loop
            onDone.run();
        } else if (mFocusCount > MAX_PLAYLIST_CONTINUATIONS || !video.hasPlaylist()) {
            // Stop the continuation loop. Maybe the video isn't there.
            mFocusCount = 0;
            onDone.run();
        } else {
            // load more and repeat
            continueGroup(group, newGroup -> focusAndContinueIfNeeded(newGroup, onDone), getPlayer().isSuggestionsShown());
            mFocusCount++;
        }
    }

    private void findNextSectionVideoIfNeeded(Video video) {
        findNextSectionVideo(video, null);
    }

    private void findNextSectionVideoIfNeeded(Video video, VideoGroup group) {
        findNextSectionVideo(video, group);
    }

    private void findRandomSectionVideo(Video video) {
        if (getPlayer() == null) {
            return;
        }

        mNextSectionVideo = null;

        VideoGroup group = video.getGroup();

        if (group == null || group.isEmpty()) {
            return;
        }

        int currentIdx = group.indexOf(video);

        int nextIdx = Utils.getRandomIndex(currentIdx, group.getSize());

        mNextSectionVideo = group.get(nextIdx);
        getPlayer().setNextTitle(mNextSectionVideo);
    }

    private void findNextSectionVideo(Video video, VideoGroup group) {
        if (getPlayer() == null) {
            return;
        }

        mNextSectionVideo = null;

        if (group == null) {
            group = video.getGroup();
        }

        if (group == null || group.isEmpty()) {
            return;
        }

        List<Video> videos = group.getVideos();
        // A continuation page does not contain the current video: treat the first acceptable
        // item as the next one instead of waiting for a match that never comes.
        boolean containsCurrent = false;
        for (Video v : videos) {
            if (sameVideo(v, video)) {
                containsCurrent = true;
                break;
            }
        }
        boolean found = !containsCurrent;
        // #113: a Short must be followed by a Short. A Home/channel group mixes long videos in
        // (and its continuations add more), which flipped the player to the long-video layout.
        boolean shortsOnly = video.isShorts;

        for (Video current : videos) {
            if (found && current.hasVideo() && !current.isUpcoming && (!shortsOnly || current.isShorts)
                    && isAcceptableNext(video, current)) {
                mNextRetryCount = 0;
                mNextSectionVideo = current;
                getPlayer().setNextTitle(mNextSectionVideo);
                return;
            }

            if (sameVideo(current, video)) {
                found = true;
            }
        }

        // Shorts: keep paging a few times, the first continuation is often all long videos.
        if (mNextRetryCount >= (shortsOnly ? 3 : 1)) {
            mNextRetryCount = 0;
        } else {
            continueGroup(group, continuation -> findNextSectionVideoIfNeeded(video, continuation), getPlayer().isSuggestionsShown());
            mNextRetryCount++;
        }
    }

    private void showChapterDialog(ChapterItem chapter) {
        AppDialogPresenter dialogPresenter = AppDialogPresenter.instance(getContext());

        if (dialogPresenter.isDialogShown() && dialogPresenter.getId() != CHAPTER_NOTIFICATION_Id) {
            // Another dialog is opened. Don't distract a user.
            return;
        }

        if (dialogPresenter.isDialogShown() && getPlayer() != null && !getPlayer().isPlaying()) {
            return;
        }

        dialogPresenter.closeDialog(); // remove previous dialog

        if (chapter == null || getPlayer() == null || getPlayer().isOverlayShown() || getPlayer().isInPIPMode() ||
                Utils.isScreenOff(getContext())) {
            return;
        }

        OptionItem acceptOption = UiOptionItem.from(
                chapter.getTitle(),
                option -> {
                    // return to previous dialog or close if no other dialogs in stack
                    dialogPresenter.closeDialog();
                    onNextChapter();
                }
        );

        dialogPresenter.appendSingleButton(acceptOption);

        dialogPresenter.enableTransparent(true);
        dialogPresenter.enableOverlay(true);
        dialogPresenter.enableExpandable(false);
        dialogPresenter.setId(CHAPTER_NOTIFICATION_Id);
        dialogPresenter.showDialog();
    }

    private ChapterItem getNextChapter() {
        if (getPlayer() == null || mChapters == null) {
            return null;
        }

        long positionMs = getPlayer().getPositionMs();
        for (ChapterItem chapter : mChapters) {
            if (chapter.getStartTimeMs() > (positionMs + 3_000)) {
                return chapter;
            }
        }

        return null;
    }

    private Pair<ChapterItem, Integer> getCurrentChapter() {
        if (getPlayer() == null || mChapters == null) {
            return null;
        }

        return getCurrentChapter(getPlayer().getPositionMs());
    }

    private Pair<ChapterItem, Integer> getCurrentChapter(long positionMs) {
        if (mChapters == null) {
            return null;
        }

        ChapterItem currentChapter = null;
        int idx = -1;

        for (ChapterItem chapter : mChapters) {
            if (chapter.getStartTimeMs() > (positionMs + 3_000)) {
                break;
            }
            currentChapter = chapter;
            idx++;
        }

        return currentChapter != null ? new Pair<>(currentChapter, idx) : null;
    }

    private void callListener(MediaItemMetadata mediaItemMetadata) {
        if (mediaItemMetadata != null) {
            getMainController().onMetadata(mediaItemMetadata);
        }
    }

    private void disposeActions() {
        RxHelper.disposeActions(mActions);
        mChapters = null;
        mNextSectionVideo = null;
        if (mBrowseProcessor != null) {
            mBrowseProcessor.dispose();
        }
    }

    private void appendDislikes(Video video) {
        if (video == null) {
            return;
        }

        if (!getPlayerTweaksData().isLikesCounterEnabled()) {
            video.likeCount = null;
            video.dislikeCount = null;
            syncVideoIfActive(video);
            return;
        }

        Observable<DislikeData> dislikeDataObserve = mMediaItemService.getDislikeDataObserve(video.videoId);

        Disposable dislikeAction = dislikeDataObserve.subscribe(
                dislikeData -> {
                    video.sync(dislikeData);
                    // Async result of a previous video must not replace the current one.
                    syncVideoIfActive(video);
                },
                error -> Log.e(TAG, "Dislike not working...")
        );

        mActions.add(dislikeAction);
    }

    private void syncVideoIfActive(Video video) {
        Video current = getVideo();
        if (getPlayer() == null || current == null || video == null) {
            return;
        }
        if (current.videoId == null || video.videoId == null || current.videoId.equals(video.videoId)) {
            getPlayer().setVideo(video);
        }
    }
}
