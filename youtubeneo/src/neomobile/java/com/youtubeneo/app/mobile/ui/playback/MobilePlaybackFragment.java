package com.youtubeneo.app.mobile.ui.playback;

import com.youtubeneo.app.common.exoplayer.selector.FormatItem;
import android.app.Activity;
import android.content.Context;
import android.content.res.Configuration;
import android.os.Build.VERSION;
import android.os.Build.VERSION_CODES;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.support.v4.media.session.MediaSessionCompat;
import android.text.TextUtils;
import android.text.style.ClickableSpan;
import android.util.DisplayMetrics;
import android.util.LruCache;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.constraintlayout.widget.ConstraintLayout;
import androidx.constraintlayout.widget.ConstraintSet;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import com.youtubeneo.app.common.prefs.GeneralData;

import com.bumptech.glide.Glide;
import com.bumptech.glide.signature.ObjectKey;
import com.youtubeneo.mediaserviceinterfaces.MediaItemService;
import com.youtubeneo.mediaserviceinterfaces.data.MediaItemMetadata;
import com.youtubeneo.mediaserviceinterfaces.data.NotificationState;
import com.youtubeneo.mediaserviceinterfaces.oauth.Account;
import com.youtubeneo.sharedutils.helpers.MessageHelpers;
import com.youtubeneo.app.common.app.models.playback.controllers.ErrorFixerController;
import com.youtubeneo.sharedutils.rx.RxHelper;
import com.youtubeneo.app.common.app.models.data.Video;
import com.youtubeneo.app.common.app.models.data.VideoGroup;
import com.youtubeneo.app.common.app.models.playback.ui.ChatReceiver;
import com.youtubeneo.app.common.app.models.playback.ui.SeekBarSegment;
import com.youtubeneo.app.common.app.models.playback.controllers.SuggestionsController;
import com.youtubeneo.app.common.app.models.playback.controllers.VideoLoaderController;
import com.youtubeneo.googlecommon.common.helpers.YouTubeHelper;
import com.youtubeneo.app.common.app.models.playback.manager.PlayerUI;
import com.youtubeneo.app.common.app.presenters.ChannelPresenter;
import com.youtubeneo.app.common.app.presenters.PlaybackPresenter;
import com.youtubeneo.app.common.app.views.PlaybackView;
import com.youtubeneo.app.common.exoplayer.other.VideoZoomManager;
import com.youtubeneo.app.common.exoplayer.cache.ShortsMediaCache;
import com.youtubeneo.app.common.misc.MediaServiceManager;
import com.youtubeneo.app.mobile.cast.CastPicker;
import com.youtubeneo.app.mobile.notifications.MediaNotificationService;
import com.youtubeneo.app.mobile.ui.miniplayer.MiniPlayerGesturePolicy;
import com.youtubeneo.app.mobile.ui.miniplayer.MiniPlayerState;
import com.youtubeneo.app.common.prefs.PlayerData;
import com.youtubeneo.app.mobile.ui.base.CutoutGuard;
import com.youtubeneo.app.mobile.ui.base.TextLinks;
import com.youtubeneo.app.mobile.ui.browse.MobileBrowseActivity;
import com.youtubeneo.app.mobile.ui.browse.MobileSettingsActivity;
import com.youtubeneo.app.mobile.ui.prefs.MobilePlayerStyle;
import com.youtubeneo.app.mobile.ui.prefs.MobileThemePrefs;
import com.youtubeneo.app.tv.R;
import com.youtubeneo.app.tv.ui.playback.PlaybackFragment;
import com.youtubeneo.app.tv.ui.playback.other.VideoPlayerGlue;
import com.youtubeneo.youtubeapi.service.YouTubeServiceManager;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import io.reactivex.disposables.Disposable;

/**
 * Phone player fragment: adds the upright/portrait layout on top of the shared
 * {@link PlaybackFragment}. Swapped in via the neomobile override of {@code fragment_playback.xml}
 * (the activity looks the fragment up by tag and only checks {@code instanceof PlaybackFragment},
 * so the TV code is untouched).
 *
 * In portrait with a regular (non-Shorts) video the player is constrained to a 16:9 strip at the
 * top and a below-video panel (title + description + channel/stats + up-next) fills the rest; in
 * landscape, for Shorts, and in PiP the player stays full-screen exactly like the TV build. While
 * in the strip the control rows are trimmed to the core actions ({@link
 * VideoPlayerGlue#setCompactControls}) — the full set returns in landscape. The up-next list
 * mirrors the same {@link VideoGroup}s the Leanback suggestions rows receive, and a row tap goes
 * through the standard {@link PlaybackPresenter#onSuggestionItemClicked(Video)} path.
 */
public class MobilePlaybackFragment extends PlaybackFragment {
    private ConstraintLayout mRoot;
    private LinearLayout mPanel;
    private TextView mTitleView;
    private TextView mExpandView;
    private TextView mDescriptionView;
    private TextView mInfoView;
    private ImageView mBellBtn;
    private final PlaybackLinkCards mLinkCards = new PlaybackLinkCards(new PlaybackLinkCards.Host() {
        @Override public boolean isAdded() { return MobilePlaybackFragment.this.isAdded(); }
        @Override public Context getContext() { return MobilePlaybackFragment.this.getContext(); }
        @Override public Context getThemedContext() { return themedContext(); }
        @Override public androidx.fragment.app.Fragment getFragment() { return MobilePlaybackFragment.this; }
        @Override public boolean isDescriptionExpanded() {
            return mDescriptionView != null && mDescriptionView.getVisibility() == View.VISIBLE;
        }
        @Override public String[] secondTitleParts(CharSequence secondTitle) {
            return PlaybackInfoLine.secondTitleParts(secondTitle);
        }
        @Override public MediaItemService getItemService() {
            return YouTubeServiceManager.instance().getMediaItemService();
        }
        @Override public void openUrl(String url) {
            if (isAdded() && getContext() != null) TextLinks.openUrl(requireContext(), url);
        }
    });
    /** Exact view count + absolute upload date, fetched with the avatar metadata (expanded view). */
    private String mExactViews;
    private String mUploadDate;
    private TextView mChannelView;
    private TextView mSubsView;
    private TextView mViewsView;
    private RecyclerView mUpNextList;
    private UpNextRowAdapter mUpNextAdapter;
    private boolean mStripMode;
    // Vertical-video upright full-screen (VerticalFullscreenPolicy): portrait without the strip.
    private boolean mUprightFullscreen;
    private int mVideoWidth;
    private int mVideoHeight;
    private int mLastFormatW;
    private int mLastFormatH;
    /** Applied layout: 0 = full-screen, 1 = regular 16:9 strip, 2 = Shorts 9:16 strip. */
    private int mLayoutState;
    /** Shorts strip sized from the available height and centred (wide portrait screens, #30). */
    private boolean mShortsFit;
    private String mLastVideoId;
    private VideoPlayerGlue mLastGlue;
    private boolean mLastCompact;

    // Shorts-specific chrome (action rail + back button + info bar below video).
    private View mShortsActionRail;
    private ImageButton mShortsBackBtn;
    private LinearLayout mShortsInfoBar;
    private TextView mShortsTitleView;
    private TextView mShortsChannelView;
    private TextView mShortsSubscribeBtn;
    private View mShortsShareBtn;
    private View mShortsTopBar;
    private ShortsProgressBar mShortsProgress;
    /** True while the finger drags the Shorts progress line left/right to seek. */
    private boolean mShortsSeeking;
    /** Down landed on the progress line; the swipe direction is not known yet. */
    private boolean mShortsSeekPending;
    private float mShortsSeekDownX;
    private float mShortsSeekDownY;
    private long mShortsSeekTargetMs;
    private boolean mShortsZoomApplied;
    // Portrait meta-block like/dislike buttons (TextViews showing thumb + count) and channel avatar.
    private View mPortraitLikeBtn;
    private View mPortraitDislikeBtn;
    private ImageView mPortraitLikeIcon;
    private ImageView mPortraitDislikeIcon;
    private TextView mPortraitLikeCount;
    private TextView mPortraitDislikeCount;
    private TextView mPortraitSubscribeBtn;
    private ImageView mPortraitAvatarView;
    // Independent metadata fetch for the avatar — must NOT use the shared
    // MediaServiceManager singleton, whose single disposable is constantly disposed by the
    // player's own metadata loads (which would cancel our avatar request before it resolves).
    private Disposable mAvatarAction;
    private String mAvatarVideoId;
    private static final long AVATAR_CACHE_TTL_MS = 10 * 60 * 1000;
    private static final LruCache<String, CachedAvatar> sChannelAvatarCache = new LruCache<>(32);

    private static final class CachedAvatar {
        final String url;
        final long timestamp;

        CachedAvatar(String url) {
            this.url = url;
            this.timestamp = SystemClock.elapsedRealtime();
        }

        boolean isFresh() {
            return SystemClock.elapsedRealtime() - timestamp <= AVATAR_CACHE_TTL_MS;
        }
    }

    // Action rail buttons — resolved lazily from within the included layout.
    private ImageView mShortsLikeBtn;
    private TextView mShortsLikeCount;
    private ImageView mShortsDislikeBtn;
    private ImageView mShortsCommentsBtn;
    private TextView mShortsCommentsCount;
    private ImageView mShortsChannelBtn;

    // Centred play/pause indicator (Shorts only — visual only, not a button).
    private ImageView mShortsPlayPauseBtn;

    // Bottom navigation bar (Shorts only).
    private View mShortsNavBar;
    private boolean mShortsYouIsAvatar;

    // Full-page swipe pager: all views that translate together as one Shorts page.
    // Nav bar is intentionally excluded — it stays fixed at the bottom like YT Shorts.
    private View[] mVideoPageViews;
    // Filmstrip posters: full-screen thumbnails of the prev/next Short, parked one screen above
    // / below and slid in with the drag so the adjacent video is visible while scrolling.
    private ImageView mShortsNextPoster;
    private ImageView mShortsPrevPoster;
    // +1 = swipe-up / next, -1 = swipe-down / prev, 0 = no pending animation.
    private int mLastSwipeDirection;
    private final ShortsHistory<Video> mShortsHistory = new ShortsHistory<>();

    // E-24: gesture state (Shorts drag/tap, overlay tap, strip swipe) lives in a helper.
    private final PlayerGestureTracker mGestures = new PlayerGestureTracker();
    private final Runnable mPendingShortsTap = () -> {
        onShortsTap();
        revealShortsChrome();
    };
    private int     mDragThresholdPx; // initialised to 8dp in initShortsViews

    // While committing a swipe, the incoming poster stays on screen covering the (loading) surface
    // until the new video is actually rendering — eliminates the black flash. A timeout is the
    // safety net in case the play signal never arrives (e.g. unplayable video).
    private String  mSwipeFromVideoId;
    /** Shorts swiped away whose cache still has to be evicted once a newer Short is active. */
    private final Set<String> mSwipedAwayShortIds = new HashSet<>();
    // Tint applied to the rail like/dislike icon when active (YouTube blue).
    /** Room kept above the nav bar for the Shorts seek bar (and its thumb). */
    // Extra gap above the Leanback seek bar (its own height comes from the Leanback dimen).
    private static final int SHORTS_ACTIVE_TINT = 0xFF3EA6FF;
    // Height kept below a fitted Shorts strip for the info bar (padding + 2-line title + channel).
    private static final int SHORTS_INFO_BAR_RESERVE_DP = 112;

    // Held so we can re-send the lockscreen notification when the video changes.
    private MediaSessionCompat.Token mSessionToken;

    // Auto-hide for the Shorts overlay chrome (rail + back button).
    private final Handler mChromeHandler = new Handler(Looper.getMainLooper());
    // E-24: poster/frame transition and loop-cover state lives in a helper controller.
    private final ShortsTransitionController mTransitions = new ShortsTransitionController(
            new ShortsTransitionController.Scheduler() {
                @Override public void postDelayed(Runnable runnable, long delayMs) {
                    mChromeHandler.postDelayed(runnable, delayMs);
                }
                @Override public void removeCallbacks(Runnable runnable) {
                    mChromeHandler.removeCallbacks(runnable);
                }
            },
            new ShortsTransitionController.Host() {
                @Override public String currentVideoId() {
                    Context context = getContext();
                    if (context == null) return null;
                    Video video = PlaybackPresenter.instance(context).getVideo();
                    return video != null ? video.videoId : null;
                }
                @Override public boolean isPlaying() {
                    return MobilePlaybackFragment.this.isPlaying();
                }
                @Override public long getPositionMs() {
                    return MobilePlaybackFragment.this.getPositionMs();
                }
                @Override public void showLoopPoster() {
                    Context context = getContext();
                    if (context == null) return;
                    Video current = PlaybackPresenter.instance(context).getVideo();
                    loadPoster(mShortsNextPoster, current);
                }
                @Override public void onLoopFinished() {
                    fadeOutPoster(mShortsNextPoster);
                }
                @Override public void onTransitionFinished() {
                    finishShortsTransition();
                }
                @Override public void onTransitionTimedOutOnSameVideo() {
                    // Nothing new arrived: bring the current Short back on screen.
                    mLastSwipeDirection = 0;
                    resetPageViewsToZero();
                }
            });

    // Player style: always Modern now that the Settings picker is gone.
    private MobilePlayerStyle.Style mStyle = MobilePlayerStyle.get();
    private MobilePlayerStyle.Style mLastStyle;
    // Phone-style controls for the Modern and Tap to pause styles.
    private ModernPlayerChrome mModernChrome;
    private GoLiveButton mGoLive; // #151
    private View mSettingsBtn;
    private View mFullscreenBtn;
    private boolean mResumeAfterSettings;
    // Lets our own "resume → hide the controls" through the paused-controls hold in hideControlsOverlay.
    private boolean mForceHideControls;
    // Full-screen swipe gestures: down exits full screen, up / horizontal do nothing.
    private SwipeGestures mSwipe;
    // True between a DOWN fed to the double-tap adapter and its UP/CANCEL.
    private boolean mTapFedToAdapter;
    // Swipe down on the regular portrait player minimises it to the mini-player (same as Back).
    private final CollapseGestureTracker mCollapseGesture = new CollapseGestureTracker();
    private boolean mCollapseCandidate;
    private boolean mCollapseDragging;
    private float mCollapseSlop;
    // Pinch to zoom in the landscape player (#85): fit <-> fill via the player's resize mode.
    private PinchZoom mPinch;
    // Set once a pinch changed the resize mode, so leaving the landscape player puts the saved one back.
    // Set while SwipeGestures replays a held touch through the normal path, so it isn't re-captured.
    private boolean mReplayingTouch;
    // Display-cutout bands that cover the ends of an edge (#47, see CutoutGuard).
    private androidx.core.graphics.Insets mCutoutBands = androidx.core.graphics.Insets.NONE;
    private int mStatusBarTop;
    // E-24: chrome view visibility is delegated to a controller; the fragment supplies views/state.
    private final PlayerChromeController mChrome = new PlayerChromeController(new PlayerChromeController.Host() {
        @Override public View getRootView() { return getView(); }
        @Override public View getOverlaySearchRoot() {
            Activity activity = getActivity();
            return activity != null ? activity.getWindow().getDecorView() : null;
        }
        @Override public int getLayoutState() { return mLayoutState; }
        @Override public boolean isModern() { return mStyle.isModern(); }
        @Override public boolean isInPipMode() { return MobilePlaybackFragment.this.isInPipMode(); }
        @Override public boolean isLandscape() {
            View decor = getActivity() != null ? getActivity().getWindow().getDecorView() : null;
            return (decor != null && decor.getWidth() > decor.getHeight()) || mUprightFullscreen;
        }
        @Override public void toggleFullscreen() {
            if (getActivity() instanceof MobilePlaybackActivity) {
                ((MobilePlaybackActivity) getActivity()).toggleFullscreen();
            }
        }
        @Override public View getShortsActionRail() { return mShortsActionRail; }
        @Override public View getShortsBackButton() { return mShortsBackBtn; }
    });
    // Hides the Shorts chrome (action rail + back button + seek bar). Only ever scheduled when
    // the auto-hide setting is on, so firing always means "hide now".
    private final Runnable mHideShortsChr = () -> mChrome.setShortsChrome(false);
    // Drives the thin Shorts progress line while a Short is on screen.
    private final Runnable mShortsProgressTick = new Runnable() {
        @Override public void run() {
            if (mLayoutState != 2 || mShortsProgress == null) {
                return;
            }
            // Shorts shows only the thin progress line: keep the Leanback seek bar hidden even
            // if the controls row gets re-shown by the player glue.
            mChrome.hideShortsTransportRow();
            // While the user drags the line, the drag owns the indicator position.
            if (!mShortsSeeking) {
                long duration = getDurationMs();
                long position = getPositionMs();
                mShortsProgress.setProgress(duration > 0 ? (float) position / duration : 0f);
            }
            mChromeHandler.postDelayed(this, 250);
        }
    };

    /**
     * Suggestion groups in arrival order. In strip mode the Leanback suggestion rows are kept out
     * of the rows adapter entirely (they render inside the 16:9 strip and their cards remain
     * hit-testable under the video), so this cache replays them into the rows when the player
     * returns to full-screen.
     */
    private final List<VideoGroup> mSuggestionGroups = new ArrayList<>();

    /** Resumes from the same position when the network returns after a drop. See NetworkResumeHelper. */
    private final NetworkResumeHelper mNetworkResume = new NetworkResumeHelper(new NetworkResumeHelper.Host() {
        @Override public Context getContext() { return MobilePlaybackFragment.this.getContext(); }
        @Override public boolean isEngineActive() { return isEngineInitialized(); }
        @Override public boolean getPlayWhenReady() { return isEngineInitialized() && MobilePlaybackFragment.this.getPlayWhenReady(); }
        @Override public boolean isPlaying() { return isEngineInitialized() && MobilePlaybackFragment.this.isPlaying(); }
        @Override public boolean isErrorSkipped() { return ErrorFixerController.isErrorSkippedOffline(); }
        @Override public void pause() { MobilePlaybackFragment.this.setPlayWhenReady(false); }
        @Override public void restartEngine() { MobilePlaybackFragment.this.restartEngine(); }
        @Override public void showHint(int stringResId) {
            Context ctx = MobilePlaybackFragment.this.getContext();
            if (ctx != null) MessageHelpers.showMessage(ctx, ctx.getString(stringResId));
        }
    });

    @Override
    public void onStart() {
        super.onStart();
        mNetworkResume.start();
        if (!isInPIPMode()) {
            setVideoTrackEnabled(true);
        }
    }

    @Override
    public void onStop() {
        super.onStop();
        if (!isInPIPMode()) {
            setVideoTrackEnabled(false);
        }
    }

    /**
     * One Share flow for every control row: Classic's Leanback actions would otherwise open
     * the TV share dialog (QR/embed entries) while portrait and Modern open the phone
     * Sharesheet, the same one the Shorts rail uses.
     */
    @Override
    protected boolean onPlayerActionClicked(int actionId, int actionIndex) {
        if (actionId == R.id.action_share) {
            Context context = getContext();
            if (context != null) {
                MobileShareDialog.show(context);
                return true;
            }
        }
        return false;
    }

    @Override
    public void setPlayWhenReady(boolean play) {
        if (play) {
            mNetworkResume.onPlayRequested(); // offline hint / revive a player that died offline
        }
        super.setPlayWhenReady(play);
    }

    @Override
    public void onDestroy() {
        // Not onStop: background audio / mini-player must keep recovering while stopped.
        mNetworkResume.stop();
        super.onDestroy();
    }

    @Override
    public void onResume() {
        super.onResume();
        // PiP across lock/unlock (#69): the shared onResume clears the engine block, but unlocking
        // the phone resumes this fragment while the PiP window is still up, so the next lock's
        // onStop released the player and the video stopped. Keep the block while in PiP;
        // onPIPChanged drops it when the window expands back to the app.
        if (isInPIPMode()) {
            blockEngine(true);
        }
        // Returning from another screen (e.g. the channel page opened from a Short) can leave the
        // Leanback overlay re-shown and the chrome stale. Invalidate the cached layout state so
        // applyMobileLayout does a full re-apply (ratio + control/decor visibility + chrome)
        // instead of early-returning because the state looks unchanged.
        mLayoutState = -1;
        mStyle = MobilePlayerStyle.get();
        updateDoubleTapSeekSeconds((int) (PlayerData.instance(requireContext()).getSeekIncrementMs() / 1000));
        applyMobileLayout();
        refreshShortsNavAccountIcon();
        if (mModernChrome != null) mModernChrome.start();
        if (mGoLive != null) mGoLive.start();
        updateSettingsButton();
        if (mResumeAfterSettings) {
            // Back from the Settings screen that openAppSettings() paused us for.
            mResumeAfterSettings = false;
            setPlayWhenReady(true);
        }
    }

    /**
     * Pause, open the app's Settings screen over the player, and resume when the user comes back
     * (onResume). Entry points: the Modern gear sheet, the Classic portrait panel's gear, and the
     * Shorts "You" sheet.
     */
    void openAppSettings() {
        mResumeAfterSettings = getPlayWhenReady();
        setPlayWhenReady(false);
        MobileSettingsActivity.start(requireActivity(), true);
    }

    /**
     * "Play on TV": send the current video and position to a compatible TV, then pause here (only once the
     * TV has it, so a failed connect leaves this player running). Already casting: reopens the remote screen.
     */
    void playOnTv() {
        Video video = getVideo();
        if (video == null || video.videoId == null) {
            return;
        }
        long position = getPositionMs();
        CastPicker.show(requireActivity(), video.videoId, video.getTitle(), position, () -> setPlayWhenReady(false));
    }

    /** Classic has no gear sheet, so its portrait panel carries the Settings shortcut. */
    private void updateSettingsButton() {
        if (mSettingsBtn != null) {
            mSettingsBtn.setVisibility(mStyle.isModern() ? View.GONE : View.VISIBLE);
        }
        if (mFullscreenBtn != null) {
            mFullscreenBtn.setVisibility(mStyle.isModern() ? View.GONE : View.VISIBLE);
        }
    }

    @Override
    protected void onMediaSessionCreated(MediaSessionCompat session) {
        mSessionToken = session != null ? session.getSessionToken() : null;
        Context ctx = getContext();
        if (ctx == null) return;
        if (session != null) {
            // Tapping the notification (or the lockscreen / carousel player) reopens the player.
            session.setSessionActivity(MediaNotificationService.createActivityIntent(ctx));
            MediaNotificationService.start(ctx, mSessionToken);
        } else {
            // Session released: drop the notification rather than leave a dead, control-less card.
            MediaNotificationService.stop(ctx);
        }
    }

    /** Mini-player (#96): log engine blocking so a failed minimise can be read from logcat. */
    @Override
    public void blockEngine(boolean block) {
        super.blockEngine(block);
        android.util.Log.d("MiniPlayer", "blockEngine(" + block + ") minimised="
                + MiniPlayerState.isMinimised());
    }

    /**
     * Mini-player (#96): never release the engine while the player is minimised, whatever the
     * block flag says (the flag is cleared by several unrelated resume paths).
     */
    @Override
    public void maybeReleasePlayer() {
        boolean minimised = MiniPlayerState.isMinimised();
        android.util.Log.d("MiniPlayer", "maybeReleasePlayer(): minimised=" + minimised
                + " blocked=" + isEngineBlocked() + (minimised ? " -> kept" : ""));
        if (minimised) {
            return;
        }
        super.maybeReleasePlayer();
    }

    @Override
    public void onFinish() {
        if (MiniPlayerState.isMinimised()) {
            return;
        }
        super.onFinish();
    }

    @Override
    public void onPause() {
        super.onPause();
        mChromeHandler.removeCallbacks(mHideShortsChr);
        mChromeHandler.removeCallbacks(mPendingShortsTap);
        mChromeHandler.removeCallbacks(mShortsProgressTick);
        resetShortsSeek();
        mTransitions.onPause();
        if (mModernChrome != null) mModernChrome.stop();
        if (mGoLive != null) mGoLive.stop();
    }

    // ---- Live chat (read-only) -------------------------------------------------------------

    private final MobileLiveChat mLiveChat = new MobileLiveChat();
    /** Survives the fragment being destroyed by the mini-player, so the chat can be re-attached. */
    private static ChatReceiver sLiveChatReceiver;
    private boolean mLiveChatEntry;

    /** ChatController hands us the chat feed; the phone shows it in its own panel, not the TV overlay. */
    @Override
    public void setChatReceiver(ChatReceiver chatReceiver) {
        sLiveChatReceiver = chatReceiver;
        initPanelViews();
        mLiveChat.bind(getActivity());
        mLiveChat.setReceiver(chatReceiver);
        updateLiveChatEntryLabel();
        applyMobileLayout();
    }

    @Override
    public void onDestroyView() {
        if (mModernChrome != null) mModernChrome.stop();
        if (mGoLive != null) mGoLive.stop();
        // The next view needs its own pre-draw guard.
        mShortsGuardAttached = false;
        mShortsGuardRow = null;
        mShortsGuardProgress = null;
        mPendingShortsSwipe = false;
        mChromeHandler.removeCallbacks(mPendingShortsSwipeCommit);
        hideShortsLoadingIndicator();
        if (mShortsLoadingIndicator != null && mShortsLoadingIndicator.getParent() instanceof android.view.ViewGroup) {
            ((android.view.ViewGroup) mShortsLoadingIndicator.getParent()).removeView(mShortsLoadingIndicator);
            mShortsLoadingIndicator = null;
        }
        mGestures.reset();
        if (mCollapseDragging) {
            Activity activity = getActivity();
            if (activity instanceof MobilePlaybackActivity) {
                ((MobilePlaybackActivity) activity).endCollapseDrag(false);
            }
        }
        mCollapseDragging = false;
        mCollapseCandidate = false;
        mCollapseGesture.cancel();
        mTapFedToAdapter = false;
        if (mSwipe != null) mSwipe.cancel();
        cancelDoubleTapMode();
        RxHelper.disposeActions(mAvatarAction);
        mAvatarAction = null;
        mAvatarVideoId = null;
        mLinkCards.release();
        mLiveChat.release();
        mSwipedAwayShortIds.clear();
        // Keep the receiver while the view is merely recreated or minimised: ChatController keeps
        // feeding it and never re-sends it. Drop it only when the player is really being left.
        Activity activity = getActivity();
        if (!MiniPlayerState.isMinimised() && (activity == null || activity.isFinishing())) {
            sLiveChatReceiver = null;
        }
        super.onDestroyView();
    }

    /** Where the chat shows for the current layout; called from applyMobileLayout. */
    private void applyLiveChatLayout(boolean portraitPanel, boolean strip, boolean inPip, boolean hasVideo) {
        mLiveChat.bind(getActivity());
        if (!mLiveChat.isActive() && sLiveChatReceiver != null && !MiniPlayerState.isMinimised()) {
            mLiveChat.setReceiver(sLiveChatReceiver); // re-expanded from the mini-player
        }
        mLiveChat.layout(portraitPanel, hasVideo && !strip && !inPip,
                inPip || MiniPlayerState.isMinimised());
    }

    /** Live streams with chat turn the Comments card into a chat toggle; no chat + live = hide it. */
    private void updateLiveChatEntry(MediaItemMetadata metadata) {
        Activity activity = getActivity();
        View card = activity != null ? activity.findViewById(R.id.mobile_video_comments_card) : null;
        TextView title = activity != null ? activity.findViewById(R.id.mobile_video_comments_title) : null;
        if (card == null || title == null) {
            return;
        }
        boolean hasChat = metadata != null && metadata.getLiveChatKey() != null;
        mLiveChatEntry = hasChat;
        if (hasChat) {
            title.setText(R.string.mobile_player_live_chat);
        } else {
            String count = metadata != null ? metadata.getCommentCount() : null;
            title.setText(TextUtils.isEmpty(count)
                    ? getString(R.string.mobile_player_comments)
                    : getString(R.string.mobile_player_comments) + "  " + count);
        }
        card.setVisibility(metadata != null && metadata.isLive() && !hasChat ? View.GONE : View.VISIBLE);
        updateLiveChatEntryLabel();
    }

    private void updateLiveChatEntryLabel() {
        Activity activity = getActivity();
        TextView arrow = activity != null ? activity.findViewById(R.id.mobile_video_comments_arrow) : null;
        if (arrow != null) {
            arrow.setText(!mLiveChatEntry ? "›" : getString(mLiveChat.isActive()
                    ? R.string.mobile_live_chat_hide : R.string.mobile_live_chat_show));
        }
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        applyMobileLayout();
    }

    /**
     * The feed's Shorts badge is only a hint: YouTube also tags landscape clips as Shorts. The
     * portrait-locked 9:16 Shorts layout crops those and puts the nav bar over the picture, so once
     * the real frame size is known a landscape "Short" is demoted to a regular video.
     */
    @Override
    protected void onVideoSizeChanged(int width, int height) {
        super.onVideoSizeChanged(width, height);
        mVideoWidth = width;
        mVideoHeight = height;
        if (mUprightFullscreen && !isVideoVertical()) {
            setUprightFullscreen(false);
        }

        Video video = PlaybackPresenter.instance(getContext()).getVideo();
        if (video != null && video.isShorts && width > height) {
            video.isShorts = false;
            Activity activity = getActivity();
            if (activity instanceof MobilePlaybackActivity) {
                ((MobilePlaybackActivity) activity).applyOrientationForCurrentVideo();
            }
            applyMobileLayout();
        }
    }

    /**
     * The forced aspect ratio is sticky: VideoLoaderController only refreshes it for DASH formats,
     * so a Short that arrives after a landscape video (or one that loads without DASH formats)
     * kept the previous 16:9 and was stretched into a wide strip in the middle of the Shorts
     * layout. A Short always follows its own frame size (ratio 0 = use the decoded size), whatever
     * the user's global aspect-ratio setting says.
     */
    @Override
    public void setAspectRatio(float ratio) {
        Video video = PlaybackPresenter.instance(getContext()).getVideo();
        super.setAspectRatio(video != null && video.isShorts ? PlayerData.ASPECT_RATIO_DEFAULT : ratio);
    }

    @Override
    public void onPIPChanged(boolean isInPIP) {
        super.onPIPChanged(isInPIP);
        // Expanded back to the app (at least STARTED; a dismissed window arrives while only
        // CREATED and MobilePlaybackActivity finishes the player): drop the PiP block (#69).
        if (!isInPIP && getActivity() != null && getActivity().getLifecycle().getCurrentState()
                .isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) {
            blockEngine(false);
        }
        applyMobileLayout();
    }

    public boolean isVideoVertical() {
        int fw = 0;
        int fh = 0;
        try {
            // On-demand size from the player's selected format: unlike the cached callback size,
            // a setVideo()/glue-rebuild ordering can't wipe it.
            FormatItem format = getVideoFormat();
            if (format != null) {
                fw = format.getWidth();
                fh = format.getHeight();
            }
        } catch (RuntimeException ignored) {
            // engine not ready: fall back to the callback size
        }
        mLastFormatW = fw;
        mLastFormatH = fh;
        return VerticalFullscreenPolicy.isVertical(fw, fh, mVideoWidth, mVideoHeight);
    }

    /** For the fullscreen-tap debug log. */
    public String videoSizeDebug() {
        return "format=" + mLastFormatW + "x" + mLastFormatH + " callback=" + mVideoWidth + "x" + mVideoHeight;
    }

    /** Aspect ratio (width / height) of the current video, for the floating Mini Player window. */
    float videoAspectRatio() {
        try {
            FormatItem format = getVideoFormat();
            if (format != null && format.getWidth() > 0 && format.getHeight() > 0) {
                return (float) format.getWidth() / format.getHeight();
            }
        } catch (RuntimeException ignored) {
            // engine not ready: fall back to the callback size
        }
        if (mVideoWidth > 0 && mVideoHeight > 0) {
            return (float) mVideoWidth / mVideoHeight;
        }
        return 16f / 9f;
    }

    public boolean isUprightFullscreen() {
        return mUprightFullscreen;
    }

    public void setUprightFullscreen(boolean on) {
        if (mUprightFullscreen != on) {
            mUprightFullscreen = on;
            applyMobileLayout();
        }
    }

    @Override
    public void setVideo(Video video) {
        super.setVideo(video);
        mVideoWidth = 0; // new video: size unknown until its first frame size arrives
        mVideoHeight = 0;
        mUprightFullscreen = false;

        // Drop the aspect ratio left over from the previous video (see setAspectRatio): a Short
        // follows its own frame size, a regular video goes back to the user's setting.
        if (video != null && getView() != null) {
            super.setAspectRatio(video.isShorts ? PlayerData.ASPECT_RATIO_DEFAULT
                    : PlayerData.instance(getContext()).getAspectRatio());
        }

        if (video != null) {
            if (video.isShorts && video.videoId != null) {
                mShortsHistory.visit(video.videoId, video);
            } else {
                mShortsHistory.clear();
            }
        }

        if (video != null && video.isShorts) {
            // Shorts have no description/up-next panel; initialise the views once, then skip the
            // heavy panel binding and only update the avatar + Shorts chrome. Keep mLastVideoId in
            // sync so returning to a regular video re-binds the panel correctly.
            mLastVideoId = video.videoId;
            initPanelViews();
            loadAvatar(video);
            bindShortsChrome(video);
        } else if (initPanelViews()) {
            bindHeader(video);
        }
        // The player glue rebuilds its control row for the new video (and shows it while the
        // video loads). In Shorts only the thin progress line belongs there.
        if (video != null && video.isShorts) {
            mChrome.hideShortsTransportRow();
            guardShortsTransportRow();
        }
        // A new video starts at the beginning: clear the previous Short's progress (and any seek
        // left half-finished) so the line doesn't show the old position.
        resetShortsSeek();
        if (mShortsProgress != null) {
            mShortsProgress.setProgress(0f);
        }
        applyMobileLayout();
        // Start warming the next Short as soon as this one is selected, not only after the
        // next suggestions row arrives. The format-info cache is consumed on the next swipe.
        if (video != null && video.isShorts) {
            warmNextShort();
        }

        // Keep the lockscreen notification header in sync with the current video.
        // The MediaSession persists across video changes, so onMediaSessionCreated isn't
        // re-fired — re-send it here so MediaNotificationService rebuilds from the
        // new PlaybackPresenter.getVideo() value.
        if (mSessionToken != null && video != null) {
            Context ctx = getContext();
            if (ctx != null) {
                MediaNotificationService.start(ctx, mSessionToken);
            }
        }

        // Committed Short arrived: the exit animation parked the incoming poster at screen-centre
        // showing this video's thumbnail. Snap the live surface back to centre *underneath* the
        // poster and keep the poster up — it covers the load until the video actually renders
        // (see ShortsTransitionController.awaitFrame), so there's no black flash.
        if (mLayoutState == 2 && mLastSwipeDirection != 0) {
            resetPageViewsToZero();
            ImageView keep = mLastSwipeDirection > 0 ? mShortsNextPoster : mShortsPrevPoster;
            ImageView drop = mLastSwipeDirection > 0 ? mShortsPrevPoster : mShortsNextPoster;
            if (drop != null) {
                drop.animate().cancel();
                drop.setVisibility(View.INVISIBLE);
                drop.setImageDrawable(null);
            }
            if (keep != null) {
                keep.animate().cancel();
                keep.setTranslationY(0); // hold centred, covering the loading surface
            }
            mLastSwipeDirection = 0;
        }
    }

    private void bindHeader(Video video) {
        if (video == null) {
            return;
        }

        // New video: start with the description collapsed (but don't collapse on the periodic
        // metadata refreshes of the same video).
        if (!TextUtils.equals(mLastVideoId, video.videoId)) {
            mLastVideoId = video.videoId;
            mExactViews = null;
            mUploadDate = null;
            setDescriptionExpanded(false);
            updateLiveChatEntry(null);
            loadAvatar(video);
        }

        mTitleView.setText(video.getTitleFull() != null ? video.getTitleFull() : "");
        if (mModernChrome != null) mModernChrome.bindVideo(video);
        mDescriptionView.setText(TextLinks.linkify(requireContext(), video.description,
                ms -> setPositionMs(ms)));
        mExpandView.setVisibility(TextUtils.isEmpty(video.description) ? View.GONE : View.VISIBLE);
        refreshInfoLine(video);
        updateBellButton(video);
        mLinkCards.load(video);

        mChannelView.setText(video.getAuthor() != null ? video.getAuthor() : "");
        mSubsView.setText(video.subscriberCount != null ? video.subscriberCount : "");
        mViewsView.setText(PlaybackInfoLine.extractViews(video));
        // The stats line under the title carries views now (YouTube parity).
        mViewsView.setVisibility(View.GONE);
        if (mPortraitLikeCount != null) {
            mPortraitLikeCount.setText(video.likeCount != null ? video.likeCount : "");
        }
        if (mPortraitDislikeCount != null) {
            mPortraitDislikeCount.setText(video.dislikeCount != null ? video.dislikeCount : "");
        }

        bindShortsChrome(video);
    }

    /**
     * Fetch the channel avatar for the portrait meta block. Uses an independent subscription on the
     * media service so it survives the player's own constant metadata loads (the shared
     * {@link MediaServiceManager} singleton disposes its single in-flight request on every call).
     */
    private void loadAvatar(Video video) {
        if (video == null || video.videoId == null) {
            return;
        }

        // Clear the stale portrait avatar while the new one loads. The Shorts rail channel button
        // keeps its default icon until the avatar arrives (it's always a visible action button).
        if (mPortraitAvatarView != null) mPortraitAvatarView.setVisibility(View.GONE);
        if (mShortsChannelBtn != null) mShortsChannelBtn.setImageResource(R.drawable.mobile_avatar_placeholder);
        mAvatarVideoId = video.videoId;
        RxHelper.disposeActions(mAvatarAction);

        final String fetchId = video.videoId;
        final String cacheKey = !TextUtils.isEmpty(video.channelId) ? video.channelId : video.author;
        CachedAvatar cached = cacheKey != null ? sChannelAvatarCache.get(cacheKey) : null;
        String cachedUrl = cached != null && cached.isFresh() ? cached.url : null;
        if (cached != null && cachedUrl == null) {
            sChannelAvatarCache.remove(cacheKey);
        }
        if (!TextUtils.isEmpty(cachedUrl)) {
            applyAvatarUrl(cachedUrl);
            if (video.isShorts) {
                // Shorts only need the avatar; skip the per-Short metadata request.
                return;
            }
        }

        MediaItemService itemService = YouTubeServiceManager.instance().getMediaItemService();
        if (itemService == null) {
            return;
        }

        mAvatarAction = RxHelper.execute(
                video.mediaItem != null
                        ? itemService.getMetadataObserve(video.mediaItem)
                        : itemService.getMetadataObserve(video.videoId, video.getPlaylistId(),
                                video.playlistIndex, video.playlistParams),
                (MediaItemMetadata metadata) -> {
                    if (!isAdded() || getView() == null || !TextUtils.equals(fetchId, mAvatarVideoId)) return;
                    if (metadata != null) {
                        updateLiveChatEntry(metadata);
                        mExactViews = metadata.getViewCount();
                        mUploadDate = metadata.getPublishedDate();
                        refreshInfoLine(PlaybackPresenter.instance(getContext()).getVideo());
                    }
                    String url = metadata != null ? metadata.getAuthorImageUrl() : null;
                    if (url == null || url.isEmpty()) return;
                    url = YouTubeHelper.avatarBlockFix(url);
                    if (cacheKey != null) {
                        sChannelAvatarCache.put(cacheKey, new CachedAvatar(url));
                    }
                    applyAvatarUrl(url);
                },
                error -> {});
    }

    private void applyAvatarUrl(String url) {
        if (!isAdded() || getView() == null || TextUtils.isEmpty(url)) {
            return;
        }
        ObjectKey signature = new ObjectKey(YouTubeHelper.getAvatarCacheKey(url));
        if (mPortraitAvatarView != null) {
            Glide.with(MobilePlaybackFragment.this).load(url).signature(signature).circleCrop()
                    .into(mPortraitAvatarView);
            mPortraitAvatarView.setVisibility(View.VISIBLE);
        }
        if (mShortsChannelBtn != null) {
            // The Shorts rail channel button doubles as the channel avatar.
            Glide.with(MobilePlaybackFragment.this).load(url).signature(signature).circleCrop()
                    .into(mShortsChannelBtn);
        }
    }

    private void bindShortsChrome(Video video) {
        if (mShortsTitleView != null) {
            mShortsTitleView.setText(video.getTitleFull() != null ? video.getTitleFull() : "");
        }
        if (mShortsSubscribeBtn != null) {
            syncPortraitSubscribe(getButtonState(R.id.action_subscribe) == PlayerUI.BUTTON_ON);
        }
        if (mShortsChannelView != null) {
            // Show the real channel handle from the API when present (e.g. @MUKindustri).
            String handle = video.authorHandle != null && !video.authorHandle.isEmpty()
                    ? video.authorHandle : video.getAuthor();
            mShortsChannelView.setText(handle != null ? handle : "");
        }
        if (mShortsLikeCount != null) {
            mShortsLikeCount.setText(video.likeCount != null ? video.likeCount : "");
        }
        if (mShortsCommentsCount != null) {
            mShortsCommentsCount.setText(video.commentCount != null ? video.commentCount : "");
        }
        // Reflect the like/dislike state if metadata is already known (async updates come through
        // the setButtonState override).
        applyShortsResize(mLayoutState, mShortsFit, true);
        syncLikeDislikeTint();
    }

    private void applyShortsResize(int layoutState, boolean shortsFit, boolean force) {
        boolean zoom = layoutState == 2 && !shortsFit;
        if (!force && zoom == mShortsZoomApplied) {
            return;
        }
        Context context = getContext();
        if (context == null) {
            return;
        }
        PlaybackView player = PlaybackPresenter.instance(context).getPlayer();
        if (player == null) {
            return;
        }
        mShortsZoomApplied = zoom;
        player.setResizeMode(zoom ? VideoZoomManager.MODE_FIT_BOTH : PlayerData.instance(context).getResizeMode());
    }

    private void syncLikeDislikeTint() {
        boolean liked    = getButtonState(R.id.action_thumbs_up)   == PlayerUI.BUTTON_ON;
        boolean disliked = getButtonState(R.id.action_thumbs_down) == PlayerUI.BUTTON_ON;
        if (mShortsLikeBtn    != null) tintRailButton(mShortsLikeBtn,    liked);
        if (mShortsDislikeBtn != null) tintRailButton(mShortsDislikeBtn, disliked);
        tintPortraitIcon(mPortraitLikeIcon,    liked);
        tintPortraitIcon(mPortraitDislikeIcon, disliked);
        syncPortraitSubscribe(getButtonState(R.id.action_subscribe) == PlayerUI.BUTTON_ON);
    }

    private void syncPortraitSubscribe(boolean subscribed) {
        Context context = themedContext();
        if (mPortraitSubscribeBtn != null && context != null) {
            mPortraitSubscribeBtn.setText(subscribed ? R.string.subscribed_to_channel : R.string.action_subscribe);
            mPortraitSubscribeBtn.setBackgroundResource(subscribed
                    ? R.drawable.bg_subscribe_pill_active : R.drawable.bg_subscribe_pill);
            int primary = ContextCompat.getColor(context, R.color.mobile_text_primary);
            int background = ContextCompat.getColor(context, R.color.mobile_background);
            mPortraitSubscribeBtn.setTextColor(subscribed ? primary : background);
        }
        if (mShortsSubscribeBtn != null) {
            mShortsSubscribeBtn.setText(subscribed ? R.string.subscribed_to_channel : R.string.action_subscribe);
            mShortsSubscribeBtn.setBackgroundResource(subscribed
                    ? R.drawable.bg_yn_shorts_subscribe_active : R.drawable.bg_yn_shorts_subscribe);
            mShortsSubscribeBtn.setTextColor(subscribed ? 0xFFFFFFFF : 0xFF0F0F0F);
        }
        updateBellButton(PlaybackPresenter.instance(getContext()).getVideo());
    }

    private void tintPortraitIcon(ImageView icon, boolean active) {
        Context context = themedContext();
        if (icon != null && context != null) {
            icon.setColorFilter(active ? SHORTS_ACTIVE_TINT
                    : ContextCompat.getColor(context, R.color.mobile_text_primary));
        }
    }

    /** Context that resolves colours against the current Theme pref (also after an in-place change). */
    private Context themedContext() {
        Context context = getContext();
        return context != null ? MobileThemePrefs.wrap(context) : null;
    }

    /**
     * Re-apply theme-dependent colours to the portrait panel, up-next rows and modern sheet
     * without recreating the activity (recreation would release the player and stop playback).
     */
    void refreshTheme() {
        if (!initPanelViews()) {
            return;
        }
        Context themed = themedContext();
        Activity activity = getActivity();
        if (themed == null || activity == null) {
            return;
        }
        PlayerThemeStyler.apply(activity, themed, mPanel, mLinkCards.getContainer());
        if (mUpNextAdapter != null) {
            mUpNextAdapter.notifyDataSetChanged();
        }
        if (mModernChrome != null) {
            mModernChrome.refreshTheme();
        }
        syncLikeDislikeTint();
    }

    private void tintRailButton(ImageView btn, boolean active) {
        if (active) {
            btn.setColorFilter(SHORTS_ACTIVE_TINT);
        } else {
            btn.clearColorFilter();
        }
    }

    private int currentButtonState(int buttonId) {
        return getButtonState(buttonId) == PlayerUI.BUTTON_ON ? PlayerUI.BUTTON_ON : PlayerUI.BUTTON_OFF;
    }

    /** Mirror Leanback button-state changes (metadata load + click toggles) onto the rail icons. */
    @Override
    public void setButtonState(int buttonId, int buttonState) {
        super.setButtonState(buttonId, buttonState);
        boolean active = buttonState == PlayerUI.BUTTON_ON;
        if (buttonId == R.id.action_thumbs_up) {
            if (mShortsLikeBtn    != null) tintRailButton(mShortsLikeBtn,    active);
            tintPortraitIcon(mPortraitLikeIcon, active);
        } else if (buttonId == R.id.action_thumbs_down) {
            if (mShortsDislikeBtn    != null) tintRailButton(mShortsDislikeBtn,    active);
            tintPortraitIcon(mPortraitDislikeIcon, active);
        } else if (buttonId == R.id.action_subscribe) {
            syncPortraitSubscribe(active);
        }
        if (mModernChrome != null) mModernChrome.update();
    }

    private void setDescriptionExpanded(boolean expanded) {
        if (mDescriptionView != null) {
            mDescriptionView.setVisibility(expanded ? View.VISIBLE : View.GONE);
            mExpandView.setText(expanded ? "▴" : "▾");
            LinearLayout linkCards = mLinkCards.getContainer();
            if (linkCards != null) {
                linkCards.setVisibility(expanded && linkCards.getChildCount() > 0 ? View.VISIBLE : View.GONE);
            }
            refreshInfoLine(PlaybackPresenter.instance(getContext()).getVideo());
        }
    }

    /**
     * Stats line under the title. Formatting is in {@link PlaybackInfoLine}; the fragment only
     * linkifies and renders it.
     */
    private void refreshInfoLine(Video video) {
        if (mInfoView == null || video == null) {
            return;
        }
        boolean expanded = mDescriptionView != null && mDescriptionView.getVisibility() == View.VISIBLE;
        String line = PlaybackInfoLine.format(video, expanded, mExactViews, mUploadDate);
        mInfoView.setText(TextLinks.linkify(requireContext(), line, null));
        mInfoView.setVisibility(line.length() > 0 ? View.VISIBLE : View.GONE);
    }

    private void updateBellButton(Video video) {
        if (mBellBtn == null) {
            return;
        }
        boolean show = video != null && video.notificationStates != null
                && !video.notificationStates.isEmpty()
                && getButtonState(R.id.action_subscribe) == PlayerUI.BUTTON_ON;
        mBellBtn.setVisibility(show ? View.VISIBLE : View.GONE);
    }

    /** All / Personalised / None picker, the same options the channel page bell offers. */
    private void showBellDialog() {
        Video video = PlaybackPresenter.instance(getContext()).getVideo();
        Activity activity = getActivity();
        if (video == null || activity == null || video.notificationStates == null
                || video.notificationStates.isEmpty()) {
            return;
        }
        final List<NotificationState> states = video.notificationStates;
        String[] titles = new String[states.size()];
        int checked = -1;
        for (int i = 0; i < states.size(); i++) {
            NotificationState s = states.get(i);
            titles[i] = s.getTitle() != null ? s.getTitle() : "";
            if (s.isSelected()) checked = i;
        }
        final int[] selected = {checked};
        new android.app.AlertDialog.Builder(activity)
                .setSingleChoiceItems(titles, checked, (dialog, which) -> selected[0] = which)
                .setPositiveButton(android.R.string.ok, (dialog, which) -> {
                    if (selected[0] >= 0 && selected[0] < states.size()) {
                        MediaServiceManager.instance().setNotificationState(states.get(selected[0]),
                                e -> MessageHelpers.showMessage(activity,
                                        activity.getString(R.string.mobile_notifications_update_failed)));
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    @Override
    public void updateSuggestions(VideoGroup group) {
        // In strip mode (and in the Modern styles, which have More videos instead) the rows stay
        // empty — see mSuggestionGroups.
        if (!mStripMode && !mStyle.isModern()) {
            super.updateSuggestions(group);
        }

        if (group != null && group.getAction() == VideoGroup.ACTION_SYNC) {
            // Percent-watched refresh of existing items: redraw the up-next watched bars.
            if (mUpNextAdapter != null) {
                mUpNextAdapter.sync(group.getVideos());
            }
            return;
        }

        if (group == null || group.isEmpty()) {
            return;
        }

        mSuggestionGroups.add(group);

        Video current = PlaybackPresenter.instance(getContext()).getVideo();
        if (current != null && current.isShorts) {
            warmNextShort();
        }

        // Chapters get their own labelled strip at the top of the list (tap = seek).
        if (group.isChapters()) {
            if (initPanelViews()) {
                mUpNextAdapter.setChapters(group.getVideos());
            }
            return;
        }

        // Shorts shelves are rows-only content — the panel is a plain up-next list.
        if (group.isShorts()) {
            return;
        }

        if (initPanelViews()) {
            if (group.getAction() == VideoGroup.ACTION_REPLACE) {
                mUpNextAdapter.clear();
            }
            mUpNextAdapter.appendVideos(filterCurrent(group.getVideos()));
        }
    }

    @Override
    public void removeSuggestions(VideoGroup group) {
        super.removeSuggestions(group);

        if (group != null) {
            mSuggestionGroups.remove(group);
            if (initPanelViews()) {
                mUpNextAdapter.remove(group.getVideos());
            }
        }
    }

    @Override
    public void clearSuggestions() {
        super.clearSuggestions();

        mSuggestionGroups.clear();
        if (initPanelViews()) {
            mUpNextAdapter.clear();
        }
    }

    /** The suggestions usually lead with the video that is already playing — skip it. */
    private List<Video> filterCurrent(List<Video> videos) {
        Video current = PlaybackPresenter.instance(getContext()).getVideo();
        if (videos == null || current == null || current.videoId == null) {
            return videos;
        }

        List<Video> result = new ArrayList<>(videos.size());
        for (Video video : videos) {
            if (video != null && !current.videoId.equals(video.videoId)) {
                result.add(video);
            }
        }
        return result;
    }

    @Override
    public void onDispatchTouchEvent(MotionEvent event) {
        // Touches below the 16:9 player strip belong to the up-next panel — ignore them.
        View playerView = getView();
        if (mStripMode && playerView != null && event.getY() > playerView.getBottom()) {
            return;
        }
        // In Shorts mode all touch is managed by interceptPlayerTouch (drag pager + tap-toggle).
        // Returning here prevents Leanback's double-tap seek from firing in Shorts.
        if (mLayoutState == 2) {
            return;
        }
        super.onDispatchTouchEvent(event);
    }

    /**
     * Touch fix for the faded overlay: Leanback "hides" the controls by fading them out, leaving
     * every button VISIBLE and hit-testable (fine on TV — no touchscreen). A tap on the supposedly
     * empty video could press an invisible control. In Shorts mode this also drives the vertical
     * pager drag and the tap-to-toggle play/pause behavior.
     * Called from the activity's dispatchTouchEvent; returns true to consume the event.
     */
    public boolean interceptPlayerTouch(MotionEvent event) {
        View playerView = getView();
        if (playerView == null) return false;

        // Modern styles' settings / More videos sheet: the card takes its own touches, a tap outside closes it.
        if (mModernChrome != null && mModernChrome.isSheetOpen()) {
            return mModernChrome.handleSheetTouch(event);
        }

        // Shorts: all touch is managed here (drag pager + tap-to-toggle).
        if (mLayoutState == 2) {
            return handleShortsTouchEvent(event);
        }

        // Regular portrait player: swipe down to minimise into the mini-player, like Back.
        if (!mReplayingTouch && handleCollapseGesture(event, playerView)) {
            return true;
        }

        // Pinch to zoom (#85): watches every touch in the landscape player; at the second finger the
        // pinch takes the gesture over and whatever the first finger started is cancelled.
        if (mPinch != null && !mReplayingTouch) {
            if (mPinch.isActive()) {
                return mPinch.handle(event);
            }
            if (pinchCanWatch() && mPinch.watch(event)) {
                cancelForPinch(event);
                return true;
            }
        }

        // Full-screen swipe gestures: swipe down (left or right side) exits full screen; swipe up
        // and all horizontal swipes do nothing. Brightness/volume swipes are disabled.
        if (mSwipe != null && !mReplayingTouch) {
            if (mSwipe.isActive()) {
                return mSwipe.handle(event, this::replayTouch, this::exitFullscreenBySwipe);
            }
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN && swipeCanStart(event, playerView)) {
                return mSwipe.start(event);
            }
        }

        // Non-Shorts: taps and double-taps (with the animated seek overlay) go through the same
        // adapter whether the controls are showing or hidden; controls shown only take touches
        // that land on a visible control.
        if (handleVideoTapTouch(event, playerView)) {
            return true;
        }

        // Controls showing: the touch belongs to the view tree (buttons, seek bar, rows).
        if (isOverlayShown()) return false;

        // Non-Shorts: original phantom-tap guard.
        if (event.getY() > playerView.getBottom()) return false;
        onDispatchTouchEvent(event); // fallback when the double-tap adapter is unavailable
        return true;
    }

    /**
     * Feeds a touch on empty video to the shared double-tap adapter, whether the controls are
     * shown or hidden. Single tap and double-tap behaviour is decided in {@link
     * #onDoubleTapSingleTap(MotionEvent)} (and the overlay animation in the adapter).
     */
    private boolean handleVideoTapTouch(MotionEvent event, View playerView) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            mTapFedToAdapter = false;
            if (isInPipMode() || event.getY() > playerView.getBottom()
                    || getDoubleTapPlayerAdapter() == null) {
                return false;
            }
            if (isOverlayShown()) {
                Activity activity = getActivity();
                View decor = activity != null ? activity.getWindow().getDecorView() : null;
                if (decor == null || hitsPlayerControl(decor, event.getRawX(), event.getRawY(),
                        playerView.getWidth() * playerView.getHeight() / 2)) {
                    return false; // a visible control owns this touch
                }
            }
            mTapFedToAdapter = true;
            getDoubleTapPlayerAdapter().onTouchEvent(event);
            return true;
        }
        if (!mTapFedToAdapter) {
            return false;
        }
        if (action == MotionEvent.ACTION_POINTER_DOWN) {
            cancelDoubleTapMode();
            mTapFedToAdapter = false;
            return true;
        }
        getDoubleTapPlayerAdapter().onTouchEvent(event);
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            mTapFedToAdapter = false;
        }
        return true;
    }

    /** Swipe down in full screen: leave full screen (upright full screen or landscape). */
    private void exitFullscreenBySwipe() {
        Activity activity = getActivity();
        if (activity instanceof MobilePlaybackActivity) {
            ((MobilePlaybackActivity) activity).exitFullscreenBySwipe();
        }
    }

    /**
     * A single tap on the video (after the double-tap window): Tap to pause toggles playback;
     * other styles hide the controls when shown and reveal them when hidden.
     */
    @Override
    protected void onDoubleTapSingleTap(MotionEvent event) {
        if (isInPipMode() || mLayoutState == 2) {
            return;
        }
        if (mStyle.tapTogglesPlayback()) {
            togglePlaybackFromTap();
            return;
        }
        if (isOverlayShown()) {
            hideControlsOverlay(true);
        } else {
            super.onDoubleTapSingleTap(event);
        }
    }

    /** Left half rewinds, right half forwards; the seek overlay animates the change. */
    @Override
    protected Boolean shouldDoubleTapForward(com.google.android.exoplayer2.Player player,
                                             com.github.vkay94.dtpv.DoubleTapPlayerView playerView,
                                             float posX) {
        if (player == null) {
            return null;
        }
        int state = player.getPlaybackState();
        if (state == com.google.android.exoplayer2.Player.STATE_IDLE
                || state == com.google.android.exoplayer2.Player.STATE_ENDED) {
            cancelDoubleTapMode();
            return null;
        }
        float width = playerView.getPlayerWidth();
        if (width <= 0f) {
            return null;
        }
        return posX >= width / 2f;
    }

    /**
     * Swipe down on the 16:9 strip in portrait: drags the whole player down and, past the commit
     * threshold (distance or flick), runs the same minimise as Back. A candidate DOWN/MOVE is not
     * consumed, so taps, seek bar, controls and the panel scroll keep working; once the drag starts
     * the child touch is cancelled (to prevent a button press) and the rest is consumed.
     */
    private boolean handleCollapseGesture(MotionEvent event, View playerView) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mCollapseGesture.cancel();
                mCollapseDragging = false;
                mCollapseCandidate = collapseCanStart(event, playerView);
                if (!mCollapseCandidate) {
                    return false;
                }
                mCollapseSlop = collapseTouchSlop();
                mCollapseGesture.down(event.getX(), event.getY(), event.getEventTime());
                return false;
            case MotionEvent.ACTION_MOVE: {
                if (!mCollapseCandidate) {
                    return false;
                }
                float slop = mCollapseSlop;
                if (!mCollapseDragging && mCollapseGesture.movedWrongWay(event.getX(), event.getY(), slop)) {
                    mCollapseCandidate = false;
                    mCollapseGesture.cancel();
                    return false;
                }
                if (!mCollapseDragging) {
                    if (!mCollapseGesture.move(event.getX(), event.getY(), event.getEventTime(), slop)) {
                        return false;
                    }
                    Activity activity = getActivity();
                    if (!(activity instanceof MobilePlaybackActivity)
                            || !((MobilePlaybackActivity) activity).beginCollapseDrag()) {
                        mCollapseCandidate = false;
                        mCollapseGesture.cancel();
                        return false;
                    }
                    mCollapseDragging = true;
                    mGestures.stripCancel();
                    cancelChildTouch(event);
                }
                Activity activity = getActivity();
                if (activity instanceof MobilePlaybackActivity) {
                    ((MobilePlaybackActivity) activity).dragCollapse(mCollapseGesture.dragTranslationY(event.getY()));
                }
                return true;
            }
            case MotionEvent.ACTION_UP: {
                if (!mCollapseDragging) {
                    mCollapseCandidate = false;
                    mCollapseGesture.cancel();
                    return false;
                }
                mCollapseGesture.move(event.getX(), event.getY(), event.getEventTime(), mCollapseSlop);
                float dy = mCollapseGesture.deltaY(event.getY());
                float velocityY = mCollapseGesture.velocityY(event.getEventTime());
                mCollapseDragging = false;
                mCollapseCandidate = false;
                mCollapseGesture.cancel();
                Activity activity = getActivity();
                android.view.Window window = activity != null ? activity.getWindow() : null;
                View decor = window != null ? window.getDecorView() : null;
                int height = decor != null ? decor.getHeight() : 0;
                boolean commit = MiniPlayerGesturePolicy.shouldCommit(dy, velocityY, height, mCollapseSlop);
                if (activity instanceof MobilePlaybackActivity) {
                    ((MobilePlaybackActivity) activity).endCollapseDrag(commit);
                }
                return true;
            }
            case MotionEvent.ACTION_CANCEL: {
                boolean wasDragging = mCollapseDragging;
                mCollapseDragging = false;
                mCollapseCandidate = false;
                mCollapseGesture.cancel();
                if (wasDragging) {
                    Activity activity = getActivity();
                    if (activity instanceof MobilePlaybackActivity) {
                        ((MobilePlaybackActivity) activity).endCollapseDrag(false);
                    }
                    return true;
                }
                return false;
            }
            default:
                return mCollapseDragging;
        }
    }

    /** Gesture only starts on the video itself (not the panel, seek bar or any visible control). */
    private boolean collapseCanStart(MotionEvent down, View playerView) {
        Activity activity = getActivity();
        if (!(activity instanceof MobilePlaybackActivity) || mLayoutState != 1 || isInPipMode()
                || playerView == null || down.getY() > playerView.getBottom()) {
            return false;
        }
        Context context = getContext();
        if (context == null || activity.getWindow() == null) {
            return false;
        }
        View decor = activity.getWindow().getDecorView();
        boolean onControl = isOverlayShown() && decor != null && hitsPlayerControl(
                decor, down.getRawX(), down.getRawY(),
                playerView.getWidth() * playerView.getHeight() / 2);
        PlaybackPresenter presenter = PlaybackPresenter.instance(context);
        Video video = presenter != null ? presenter.getVideo() : null;
        // The in-app mini-player (Back / swipe down) is always available; the Mini Player mode
        // setting only chooses between a floating PiP window and background audio on Home.
        boolean enabled = true;
        boolean sheetOpen = mModernChrome != null && mModernChrome.isSheetOpen();
        boolean portrait = getResources().getConfiguration().orientation
                == Configuration.ORIENTATION_PORTRAIT;
        return MiniPlayerGesturePolicy.canStart(enabled, video != null,
                video != null && video.isShorts, false,
                presenter != null && presenter.isEngineInitialized(), portrait, true, onControl, sheetOpen);
    }

    private float collapseTouchSlop() {
        return Math.max(mDragThresholdPx,
                ViewConfiguration.get(requireContext()).getScaledTouchSlop());
    }

    /** Sends CANCEL through the normal touch path so no button press comes out of a drag. */
    private void cancelChildTouch(MotionEvent event) {
        MotionEvent cancel = MotionEvent.obtain(event);
        cancel.setAction(MotionEvent.ACTION_CANCEL);
        replayTouch(cancel);
        cancel.recycle();
    }

    /**
     * Full-screen swipe start: on the video area (either side), not on a visible control. Works in
     * landscape and upright full screen, controls showing or hidden.
     */
    private boolean swipeCanStart(MotionEvent down, View playerView) {
        if (mLayoutState != 0 || isInPipMode() || down.getY() > playerView.getBottom()) {
            return false;
        }
        boolean landscape = getResources().getConfiguration().orientation
                == Configuration.ORIENTATION_LANDSCAPE;
        if (!landscape && !mUprightFullscreen) {
            return false;
        }
        if (isOverlayShown()) {
            Activity activity = getActivity();
            View decor = activity != null ? activity.getWindow().getDecorView() : null;
            if (decor == null || hitsPlayerControl(decor, down.getRawX(), down.getRawY(),
                    playerView.getWidth() * playerView.getHeight() / 2)) {
                return false;
            }
        }
        return true;
    }

    /** Pinch to zoom works in the landscape full-screen player, controls showing or not. */
    private boolean pinchCanWatch() {
        return mLayoutState == 0 && !isInPipMode()
                && getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
    }

    /**
     * A pinch just began: a held swipe is dropped (its DOWN never reached anything else);
     * otherwise the normal path and the view tree (controls showing: buttons, seek bar), which
     * have seen the first finger, get a CANCEL so no tap, double-tap seek or button press comes
     * out of it.
     */
    private void cancelForPinch(MotionEvent event) {
        if (mSwipe != null && mSwipe.isActive()) {
            mSwipe.cancel();
            return;
        }
        MotionEvent cancel = MotionEvent.obtain(event);
        cancel.setAction(MotionEvent.ACTION_CANCEL);
        replayTouch(cancel);
        requireActivity().getWindow().superDispatchTouchEvent(cancel);
        cancel.recycle();
    }

    /** PinchZoom's target: the video view (the aspect-ratio frame holding the surface). */
    private final PinchZoom.Target mPinchTarget = () -> getView() != null ? getView().findViewById(R.id.surface_root) : null;

    /** Leaving the landscape player: back to the whole picture. */
    private void resetPinchZoom() {
        if (mPinch != null) {
            mPinch.reset(false);
        }
    }

    /** SwipeGestures hands back a touch that wasn't a swipe: run it through the normal path. */
    private boolean replayTouch(MotionEvent event) {
        mReplayingTouch = true;
        try {
            return interceptPlayerTouch(event);
        } finally {
            mReplayingTouch = false;
        }
    }

    /**
     * Tap to pause style: pausing brings up the controls (their centre button then shows ▶);
     * resuming hides them and flashes the play icon, like the Shorts player.
     */
    void togglePlaybackFromTap() {
        boolean play = !getPlayWhenReady();
        setPlayWhenReady(play);
        if (play) {
            mForceHideControls = true;
            hideControlsOverlay(true);
            mForceHideControls = false;
            showShortsPlayPauseIcon(true);
        } else {
            showControlsOverlay(true);
        }
    }

    /**
     * Whether a visible player control sits under the raw point: a clickable view or a focusable
     * leaf (the Leanback action buttons, seek bar, suggestion cards and the back button). Views at
     * least {@code containerArea} in size are treated as containers, not controls, so a
     * full-screen clickable host can't swallow every tap.
     */
    private boolean hitsPlayerControl(View v, float rawX, float rawY, int containerArea) {
        if (v.getVisibility() != View.VISIBLE || v.getAlpha() == 0f
                || !viewContainsRaw(v, rawX, rawY)) {
            return false;
        }
        boolean isGroup = v instanceof ViewGroup;
        boolean interactive = v.isClickable() || v.isLongClickable() || (!isGroup && v.isFocusable());
        if (interactive && v.getWidth() * v.getHeight() < containerArea) {
            return true;
        }
        if (isGroup) {
            ViewGroup group = (ViewGroup) v;
            for (int i = 0; i < group.getChildCount(); i++) {
                if (hitsPlayerControl(group.getChildAt(i), rawX, rawY, containerArea)) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean handleShortsTouchEvent(MotionEvent event) {
        // Dragging the thin progress line seeks left/right, like the YouTube Shorts player.
        if (handleShortsSeekTouch(event)) {
            return true;
        }
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mGestures.shortsDown(event.getX(), event.getY(), event.getEventTime());
                return false; // let DOWN propagate so button OnClickListeners still work

            case MotionEvent.ACTION_MOVE: {
                PlayerGestureTracker.DragResult result = mGestures.shortsMove(
                        event.getX(), event.getY(), event.getEventTime(), mDragThresholdPx);
                if (result == PlayerGestureTracker.DragResult.STARTED) {
                    mChromeHandler.removeCallbacks(mPendingShortsTap);
                    mChromeHandler.removeCallbacks(mHideShortsChr);
                    mChrome.setShortsChrome(false);
                    // Abandon any in-flight transition from a previous swipe before starting fresh.
                    mTransitions.cancelFrame();
                    prepareShortsPosters(); // load prev/next thumbnails for the filmstrip
                }
                if (result != PlayerGestureTracker.DragResult.NONE) {
                    setShortsPageTranslation(mGestures.shortsDeltaY(event.getY()));
                    return true;
                }
                return false;
            }

            case MotionEvent.ACTION_UP: {
                if (mGestures.isShortsDragging()) {
                    long now = event.getEventTime();
                    float velocityY = mGestures.shortsVelocityY(now);
                    float dy = mGestures.shortsDeltaY(event.getY());
                    mGestures.shortsEnd();
                    onShortsSwipeReleased(dy, velocityY);
                    return true;
                }
                if (mGestures.shortsUpIsTap(event.getX(), event.getY(),
                        event.getEventTime(), mDragThresholdPx)) {
                    if (touchHitsButton(event.getRawX(), event.getRawY())) {
                        return false; // let normal dispatch fire the button's onClick
                    }
                    onShortsTapUp(event.getRawX(), event.getRawY());
                    return true;
                }
                return false;
            }

            case MotionEvent.ACTION_CANCEL:
                if (mGestures.isShortsDragging()) {
                    mGestures.shortsEnd();
                    animateShortsPageTo(0, this::hideShortsPosters);
                }
                return false;
        }
        return false;
    }

    /**
     * Shorts progress line drag-to-seek. The view is only 12dp tall, so the hit area reaches a
     * little above and below it. MOVE previews the position on the line; UP applies the seek.
     * Returns true when the event belongs to the seek gesture.
     */
    private boolean handleShortsSeekTouch(MotionEvent event) {
        if (mShortsProgress == null || mShortsProgress.getVisibility() != View.VISIBLE
                || mShortsProgress.getWidth() <= 0) {
            resetShortsSeek();
            return false;
        }
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            if (!isOnShortsProgress(event.getRawX(), event.getRawY())) {
                return false;
            }
            // Don't claim the gesture yet. The line sits at the very bottom, where a swipe up/down
            // changes the Short. Wait for the finger to move sideways first.
            mShortsSeekPending = true;
            mShortsSeeking = false;
            mShortsSeekDownX = event.getRawX();
            mShortsSeekDownY = event.getRawY();
            return false;
        }
        if (mShortsSeeking) {
            switch (action) {
                case MotionEvent.ACTION_MOVE:
                    previewShortsSeek(event.getRawX());
                    return true;
                case MotionEvent.ACTION_UP:
                    previewShortsSeek(event.getRawX());
                    mShortsSeeking = false;
                    setPositionMs(mShortsSeekTargetMs);
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    resetShortsSeek();
                    return true;
                default:
                    return true;
            }
        }
        if (!mShortsSeekPending) {
            return false;
        }
        if (action == MotionEvent.ACTION_CANCEL) {
            resetShortsSeek();
            return false;
        }
        if (action == MotionEvent.ACTION_UP) {
            // A tap on the line that never turned into a sideways drag: leave it to the tap logic.
            mShortsSeekPending = false;
            return false;
        }
        // ACTION_MOVE: sideways means seek; up/down means the Shorts swipe. Deciding here keeps
        // one gesture from blocking the other (a stuck seek froze the line for the whole Short).
        float dx = Math.abs(event.getRawX() - mShortsSeekDownX);
        float dy = Math.abs(event.getRawY() - mShortsSeekDownY);
        int slop = mShortsSeekSlop();
        if (dx > slop && dx > dy) {
            mShortsSeeking = true;
            mShortsSeekPending = false;
            mChromeHandler.removeCallbacks(mHideShortsChr);
            previewShortsSeek(event.getRawX());
            return true;
        }
        if (dy > slop) {
            mShortsSeekPending = false; // vertical swipe: let the Shorts pager take it
        }
        return false;
    }

    private int mShortsSeekSlop = -1;

    private int mShortsSeekSlop() {
        if (mShortsSeekSlop < 0) {
            Context ctx = getContext();
            mShortsSeekSlop = ctx != null
                    ? ViewConfiguration.get(ctx).getScaledTouchSlop()
                    : mDragThresholdPx;
        }
        return mShortsSeekSlop;
    }

    private void resetShortsSeek() {
        mShortsSeeking = false;
        mShortsSeekPending = false;
    }

    private boolean isOnShortsProgress(float rawX, float rawY) {
        int[] loc = new int[2];
        mShortsProgress.getLocationOnScreen(loc);
        float density = getResources().getDisplayMetrics().density;
        float slopAbove = 12f * density;
        float slopBelow = 4f * density;
        return rawX >= loc[0] && rawX <= loc[0] + mShortsProgress.getWidth()
                && rawY >= loc[1] - slopAbove && rawY <= loc[1] + mShortsProgress.getHeight() + slopBelow;
    }

    private void previewShortsSeek(float rawX) {
        int[] loc = new int[2];
        mShortsProgress.getLocationOnScreen(loc);
        int width = mShortsProgress.getWidth();
        float progress = width > 0 ? (rawX - loc[0]) / width : 0f;
        progress = Math.max(0f, Math.min(1f, progress));
        mShortsProgress.setProgress(progress);
        long duration = getDurationMs();
        mShortsSeekTargetMs = duration > 0 ? (long) (progress * duration) : 0L;
    }

    private boolean touchHitsButton(float rawX, float rawY) {
        return viewContainsRaw(mShortsActionRail, rawX, rawY)
            || viewContainsRaw(mShortsBackBtn, rawX, rawY)
            || viewContainsRaw(mShortsTopBar, rawX, rawY)
            || viewContainsRaw(mShortsInfoBar, rawX, rawY)
            || viewContainsRaw(mShortsNavBar, rawX, rawY);
    }

    private boolean viewContainsRaw(View v, float rawX, float rawY) {
        if (v == null || v.getVisibility() != View.VISIBLE) return false;
        int[] loc = new int[2];
        v.getLocationOnScreen(loc);
        return rawX >= loc[0] && rawX <= loc[0] + v.getWidth()
            && rawY >= loc[1] && rawY <= loc[1] + v.getHeight();
    }

    /** Re-evaluate and apply strip vs full-screen layout. Safe to call at any time. */
    public void applyMobileLayout() {
        if (!initPanelViews()) {
            return;
        }

        boolean portrait = getResources().getConfiguration().orientation == Configuration.ORIENTATION_PORTRAIT;
        Video video = PlaybackPresenter.instance(getContext()).getVideo();
        if (video != null && mAvatarVideoId == null) {
            // View was recreated (e.g. expanded from the mini-player) without a new setVideo().
            loadAvatar(video);
        }
        boolean isShorts = video != null && video.isShorts;
        boolean inPip = isInPipMode();

        // Strip mode now also covers Shorts: the player becomes a top-aligned aspect-ratio strip
        // instead of a vertically-centered full-screen surface. Regular videos get a 16:9 strip with
        // the up-next panel below; a Short gets a 9:16 strip with the Shorts info bar + action rail.
        DisplayMetrics metrics = getResources().getDisplayMetrics();
        float density = metrics.density > 0 ? metrics.density : 1f;
        PortraitLayoutPolicy.State layout = PortraitLayoutPolicy.resolve(
                portrait, inPip, video != null, isShorts, isVideoVertical(), mUprightFullscreen,
                Math.round(metrics.widthPixels / density), Math.round(metrics.heightPixels / density));
        mUprightFullscreen = layout.uprightFullscreen;
        boolean strip = layout.strip;
        boolean showPanel = layout.showPanel;
        String ratio = layout.ratio;

        syncCompactControls(strip);

        mChrome.applyOverlayDecorVisibility(strip);

        // Upright full screen starts and ends here without a rotation (#148).
        if (getActivity() instanceof MobilePlaybackActivity) {
            ((MobilePlaybackActivity) getActivity()).reapplyFullscreen();
        }

        // Before the unchanged-state early return: PIP entry/exit and a style change don't change
        // the layout state but do change whether the modern controls belong on screen.
        applyCutoutPadding();
        if (mModernChrome != null) {
            mModernChrome.applyOrientation(!portrait);
            mModernChrome.sync();
        }
        if (mGoLive != null) {
            mGoLive.applyOrientation(!portrait);
            mGoLive.sync();
        }
        mChrome.updateExitFullscreenButton();
        applyLiveChatLayout(showPanel, strip, inPip, video != null);

        // Keyed on the 3-value state (not just the boolean) so a regular<->Shorts switch — both of
        // which are "strip" — still re-applies the new dimension ratio.
        int layoutState = layout.layoutState;
        // A pinch zoom (#85) belongs to the landscape player only; PIP and the strips show the whole picture.
        if (layoutState != 0 || inPip) {
            resetPinchZoom();
        }
        // #30: on a portrait screen wider than ~10:16 (tablets, foldables) a full-width 9:16 strip
        // is taller than the screen and the Short gets cropped. Fit it instead: size the strip from
        // the height above the info bar + nav bar and centre it (pillarbox).
        boolean shortsFit = layout.shortsFit;
        applyShortsResize(layoutState, shortsFit, false);
        if (layoutState == mLayoutState && shortsFit == mShortsFit) {
            return;
        }
        mLayoutState = layoutState;
        mShortsFit = shortsFit;
        mChrome.updateExitFullscreenButton();
        mStripMode = strip;

        // Hide auto-hide chrome immediately on any layout change.
        mChromeHandler.removeCallbacks(mHideShortsChr);
        mChrome.setShortsChrome(false);
        // Reset any in-progress swipe animation / pending frame wait.
        mTransitions.cancelFrame();
        setShortsPageTranslation(0);
        hideShortsPosters();

        // Show/hide the Shorts info bar vs. the regular panel.
        if (mShortsInfoBar != null) {
            mShortsInfoBar.setVisibility(isShorts && strip ? View.VISIBLE : View.GONE);
        }
        if (mShortsNavBar != null) {
            mShortsNavBar.setVisibility(layoutState == 2 ? View.VISIBLE : View.GONE);
        }
        if (mShortsProgress != null) {
            mShortsProgress.setVisibility(layoutState == 2 ? View.VISIBLE : View.GONE);
        }
        // The Leanback seek bar must never appear in Shorts, not even while the video is still
        // loading: hide it now that the next layout is known (mLayoutState is still the old value
        // here, so mShortsProgressTick would return early and leave the bar visible).
        if (layoutState == 2) {
            mChrome.hideShortsTransportRow();
        }
        mChromeHandler.removeCallbacks(mShortsProgressTick);
        updateShortsNavSelection(isShorts);

        // Leanback suggestion rows: removed while in the strip (they draw inside the small video
        // area and stay clickable underneath it), replayed from the cache on return to full-screen.
        // The Modern styles never show them: their landscape controls have More videos instead,
        // and with the Leanback control row hidden, focus would drop onto the rows and scroll them
        // into view behind the controls (#46).
        if (strip || mStyle.isModern()) {
            super.clearSuggestions();
        } else {
            for (VideoGroup group : mSuggestionGroups) {
                super.updateSuggestions(group);
            }
        }

        ConstraintSet set = new ConstraintSet();
        set.clone(mRoot);
        if (shortsFit) {
            // Tablet: video starts below the top bar; height runs down to the nav bar, less room
            // for the info bar; width follows from 9:16 and the start/end constraints centre it.
            set.connect(R.id.playback_controls_fragment, ConstraintSet.TOP,
                    R.id.mobile_shorts_top_bar, ConstraintSet.BOTTOM);
            int infoBarReserve = (int) (SHORTS_INFO_BAR_RESERVE_DP * getResources().getDisplayMetrics().density);
            set.connect(R.id.playback_controls_fragment, ConstraintSet.BOTTOM,
                    R.id.mobile_shorts_nav_bar, ConstraintSet.TOP, infoBarReserve);
            set.setDimensionRatio(R.id.playback_controls_fragment, "W,9:16");
        } else if (layoutState == 2) {
            // Phone Shorts (like the reference): the video is a bounded box, full width, from
            // below the top bar down to the top of the black info block. It no longer runs
            // behind the top bar or behind the bottom info/nav area. The player zoom mode fills
            // this box; the info block and the progress line live below it.
            set.connect(R.id.playback_controls_fragment, ConstraintSet.TOP,
                    R.id.mobile_shorts_top_bar, ConstraintSet.BOTTOM);
            set.connect(R.id.playback_controls_fragment, ConstraintSet.BOTTOM,
                    R.id.mobile_shorts_info_bar, ConstraintSet.TOP);
            set.setDimensionRatio(R.id.playback_controls_fragment, null);
        } else if (strip) {
            set.clear(R.id.playback_controls_fragment, ConstraintSet.BOTTOM);
            set.setDimensionRatio(R.id.playback_controls_fragment, ratio);
        }
        if (layoutState == 2 && !shortsFit) {
            // Info block is a black panel below the video, directly above the thin progress
            // line that hugs the top of the bottom navigation.
            set.constrainHeight(R.id.mobile_shorts_info_bar, ConstraintSet.WRAP_CONTENT);
            set.connect(R.id.mobile_shorts_info_bar, ConstraintSet.TOP,
                    R.id.playback_controls_fragment, ConstraintSet.BOTTOM);
            set.connect(R.id.mobile_shorts_info_bar, ConstraintSet.BOTTOM,
                    R.id.mobile_shorts_progress, ConstraintSet.TOP);
        } else {
            set.connect(R.id.mobile_shorts_info_bar, ConstraintSet.TOP,
                    R.id.playback_controls_fragment, ConstraintSet.BOTTOM);
            set.constrainHeight(R.id.mobile_shorts_info_bar, 0);
            set.connect(R.id.mobile_shorts_info_bar, ConstraintSet.BOTTOM,
                    R.id.mobile_shorts_nav_bar, ConstraintSet.TOP, 0);
        }
        // Action rail sits at the bottom-right of the video, with a gap above the video's bottom
        // edge like the reference (share label ~56dp above the video bottom); inside the fitted
        // tablet strip it only needs a small bottom gap.
        int railBottomMargin = (int) ((shortsFit ? 12 : 56) * getResources().getDisplayMetrics().density);
        set.setMargin(R.id.mobile_shorts_action_rail, ConstraintSet.TOP, 0);
        set.setMargin(R.id.mobile_shorts_action_rail, ConstraintSet.BOTTOM, railBottomMargin);
        if (strip) {
            set.setVisibility(R.id.mobile_below_video_panel, showPanel ? View.VISIBLE : View.GONE);
            set.setVisibility(R.id.mobile_shorts_info_bar, isShorts ? View.VISIBLE : View.GONE);
            set.setVisibility(R.id.mobile_shorts_top_bar, layoutState == 2 ? View.VISIBLE : View.GONE);
            set.setVisibility(R.id.mobile_shorts_progress, layoutState == 2 ? View.VISIBLE : View.GONE);
            set.setVisibility(R.id.mobile_shorts_nav_bar, layoutState == 2 ? View.VISIBLE : View.GONE);
        } else {
            set.connect(R.id.playback_controls_fragment, ConstraintSet.TOP,
                    ConstraintSet.PARENT_ID, ConstraintSet.TOP);
            set.connect(R.id.playback_controls_fragment, ConstraintSet.BOTTOM,
                    ConstraintSet.PARENT_ID, ConstraintSet.BOTTOM);
            set.setDimensionRatio(R.id.playback_controls_fragment, null);
            set.setVisibility(R.id.mobile_below_video_panel, View.GONE);
            set.setVisibility(R.id.mobile_shorts_info_bar, View.GONE);
            set.setVisibility(R.id.mobile_shorts_top_bar, View.GONE);
            set.setVisibility(R.id.mobile_shorts_progress, View.GONE);
            set.setVisibility(R.id.mobile_shorts_nav_bar, View.GONE);
        }
        set.applyTo(mRoot);

        if (getActivity() instanceof MobilePlaybackActivity) {
            ((MobilePlaybackActivity) getActivity()).applyPhoneBars();
        }

        // Non-Shorts: make sure the Leanback control row is visible (a prior Shorts auto-hide
        // may have left it INVISIBLE). In Shorts, setShortsChrome owns the control row.
        if (layoutState != 2) mChrome.setShortsControlsVisible(
                PlayerChromePolicy.shortsTransportVisible(false, mStyle.isModern()));

        // Shorts shows only the seek bar over full-bleed video — kill the Leanback dim scrim
        // (BG_LIGHT, set at fragment creation) so the video isn't darkened. Restore it for
        // regular/full-screen playback.
        setBackgroundType(layoutState == 2 ? BG_NONE : BG_LIGHT);

        if (layoutState == 2) {
            // The overlay was hidden by onStart()/createPlayerGlue() before mLayoutState reached
            // 2. Bring it to its rest position once (and lazy-inflate the rows); the guard in
            // hideControlsOverlay then keeps it shown for the whole Shorts session. From here the
            // seek bar is shown/hidden by setShortsChrome (direct view visibility), never via
            // Leanback's translate animation — which was leaving it stuck near the top.
            showControlsOverlay(false);
            revealShortsChrome();
            guardShortsTransportRow();
        }
    }

    @Override
    public void showControlsOverlay(boolean runAnimation) {
        super.showControlsOverlay(runAnimation);
        // The overlay row views are created lazily on the first reveal — re-apply here so the
        // strip tweaks land no matter when the views appear.
        mChrome.applyOverlayDecorVisibility(mStripMode);
        // Non-Shorts: ensure the control row is visible after the lazy inflate. In Shorts the
        // Leanback control row (buttons + seek bar + time) stays hidden: the thin Shorts progress
        // line is the only progress indicator. Modern styles draw their own controls (#46).
        if (mLayoutState == 2) {
            mChrome.setShortsControlsVisible(false);
            guardShortsTransportRow();
        } else {
            mChrome.setShortsControlsVisible(
                    PlayerChromePolicy.shortsTransportVisible(false, mStyle.isModern()));
        }
        mChrome.updateExitFullscreenButton();
        // Back button follows the player controls on all non-Shorts pages (Modern has its own).
        if (mShortsBackBtn != null && mLayoutState != 2) {
            mShortsBackBtn.setVisibility(mStyle.isModern() ? View.INVISIBLE : View.VISIBLE);
        }
        if (mModernChrome != null) mModernChrome.sync();
    }

    @Override
    public void hideControlsOverlay(boolean runAnimation) {
        // In Shorts the Leanback overlay stays shown for the whole session: its only visible
        // part is the seek bar, which we show/hide directly via setShortsChrome. Blocking the
        // Leanback hide here (used by e.g. PlayerUIController's auto-hide) avoids the translate
        // animation that left the seek bar stuck near the top of the screen.
        if (mLayoutState == 2) {
            mChrome.hideShortsTransportRow();
            return;
        }
        // Tap to pause style (#46): while paused the controls stay up (it's how you reach them), so
        // hold off auto-hides until playback resumes. Our own resume path forces the hide.
        if (PlayerChromePolicy.holdControlsWhilePaused(mStyle.tapTogglesPlayback(), mForceHideControls,
                getPlayWhenReady(), isInPipMode())) {
            return;
        }
        if (mShortsBackBtn != null) mShortsBackBtn.setVisibility(View.INVISIBLE);
        super.hideControlsOverlay(runAnimation);
        if (mModernChrome != null) mModernChrome.sync();
    }

    /** Modern controls belong on screen only over a regular video (full screen or strip), never in PIP. */
    boolean modernChromeAllowed() {
        return PlayerChromePolicy.modernChromeAllowed(mLayoutState, isInPipMode());
    }

    boolean isShortsLayout() {
        return mLayoutState == 2;
    }

    MobilePlayerStyle.Style style() {
        return mStyle;
    }

    VideoPlayerGlue glue() {
        return getPlayerGlue();
    }

    UpNextRowAdapter upNextAdapter() {
        return mUpNextAdapter;
    }

    /** The current video's chapters (each a Video with startTimeMs), in order; empty if none. */
    List<Video> chapters() {
        for (int i = mSuggestionGroups.size() - 1; i >= 0; i--) {
            VideoGroup group = mSuggestionGroups.get(i);
            if (group.isChapters()) {
                return group.getVideos();
            }
        }
        return java.util.Collections.emptyList();
    }

    @Override
    public void setSeekBarSegments(List<SeekBarSegment> segments) {
        super.setSeekBarSegments(segments);
        // The Modern seek bar mirrors the Leanback one (SponsorBlock + chapter marks).
        if (mModernChrome != null) mModernChrome.setSeekBarSegments(segments);
    }

    @Override
    public void loadStoryboard() {
        super.loadStoryboard();
        // Storyboard frames for the Modern seek bar's scrub preview.
        if (mModernChrome != null) mModernChrome.loadStoryboard(getVideo(), getDurationMs());
    }

    RecyclerView upNextList() {
        return mUpNextList;
    }

    /** Next up video for the landscape "More videos" pill thumbnail (null when none yet). */
    Video nextVideo() {
        return mUpNextAdapter != null ? mUpNextAdapter.firstVideo() : null;
    }

    boolean isModernSheetOpen() {
        return mModernChrome != null && mModernChrome.isSheetOpen();
    }

    /** Back: leaves a modern sub-panel or closes the settings / More videos sheet. */
    boolean closeModernSheet() {
        return mModernChrome != null && mModernChrome.handleBack();
    }

    /**
     * Notched phones (#47): the player runs full screen into the cutout area. That's fine for a
     * centred camera hole, but a corner notch or MIUI's blacked-out notch strip covers the back
     * button and the top of the video. Track the bands to avoid as the insets change.
     */
    private void initCutoutGuard(Activity activity) {
        ViewCompat.setOnApplyWindowInsetsListener(mRoot, (v, insets) -> {
            mCutoutBands = CutoutGuard.bands(activity, insets);
            mStatusBarTop = insets.getInsets(WindowInsetsCompat.Type.statusBars()).top;
            v.post(this::applyCutoutPadding);
            if (!isBelowStatusBar()) {
                return insets; // pass through untouched: the player's own views lay out as before
            }
            // The root is padded below the status bar, so nothing inside may inset for it again.
            return insets.replaceSystemWindowInsets(insets.getSystemWindowInsetLeft(), 0,
                    insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
        });
        // Nor may the video inset for the navigation bar, which is nowhere near the portrait strip:
        // inside a 16:9 box that only makes the picture smaller.
        View player = getView();
        if (player != null) {
            ViewCompat.setOnApplyWindowInsetsListener(player, (v, insets) -> {
                if (!isBelowStatusBar()) {
                    return ViewCompat.onApplyWindowInsets(v, insets);
                }
                v.setPadding(0, 0, 0, 0);
                return insets.consumeSystemWindowInsets();
            });
        }
        // The tab row under the portrait player has a fixed height: grow it by the navigation bar,
        // or the inset squeezes out its icons and labels.
        if (mShortsNavBar != null) {
            // Capture the base height once: re-reading the LayoutParams inside the listener would
            // compound the inset on every inset change (rotation, bar show/hide).
            final int baseHeight = mShortsNavBar.getLayoutParams().height;
            ViewCompat.setOnApplyWindowInsetsListener(mShortsNavBar, (v, insets) -> {
                int bottom = isBelowStatusBar() ? insets.getSystemWindowInsetBottom() : 0;
                ViewGroup.LayoutParams lp = v.getLayoutParams();
                if (lp.height != baseHeight + bottom) {
                    lp.height = baseHeight + bottom;
                    v.setLayoutParams(lp);
                }
                v.setPadding(0, 0, 0, bottom);
                if (!isBelowStatusBar()) {
                    return ViewCompat.onApplyWindowInsets(v, insets);
                }
                return insets.consumeSystemWindowInsets();
            });
        }
        ViewCompat.requestApplyInsets(mRoot);
    }

    /**
     * Portrait: move the whole player (strip, controls, panel) below a top band (the cutout, or the
     * status bar when it shows), minus anything a parent already fitted. Landscape: the video is letterboxed clear of a side notch anyway, so
     * only the Modern controls need to keep off the band (ModernPlayerChrome).
     */
    private void applyCutoutPadding() {
        // Posted from the insets listener: can run after the fragment has been detached (#111).
        if (mRoot == null || !isAdded()) return;
        boolean portrait = getResources().getConfiguration().orientation == Configuration.ORIENTATION_PORTRAIT;
        int top = 0;
        if (portrait && mCutoutBands.top > 0) {
            int[] loc = new int[2];
            mRoot.getLocationInWindow(loc);
            top = Math.max(0, mCutoutBands.top - loc[1]);
        }
        if (isBelowStatusBar()) {
            top = Math.max(top, mStatusBarTop);
        }
        if (mRoot.getPaddingTop() != top) {
            mRoot.setPadding(mRoot.getPaddingLeft(), top, mRoot.getPaddingRight(), mRoot.getPaddingBottom());
        }
        if (mModernChrome != null) {
            mModernChrome.setCutoutBands(mCutoutBands);
        }
    }

    /** Portrait with Fullscreen mode off: the status bar shows and the player sits below it. */
    private boolean isBelowStatusBar() {
        return isAdded()
                && getResources().getConfiguration().orientation == Configuration.ORIENTATION_PORTRAIT
                && !GeneralData.instance(getContext()).isFullscreenModeEnabled();
    }

    @Override
    protected void setBackgroundResource(int resId) {
        // Skip the overlay scrim in Shorts — only the seek bar shows, and the dim would just
        // darken the video. Belt-and-suspenders with BG_NONE in applyMobileLayout, since
        // PlaybackFragment.updatePlayerBackground re-applies this drawable on every show.
        if (mLayoutState == 2) return;
        super.setBackgroundResource(resId);
    }

    /**
     * Shorts (phone-width portrait): the player view runs down to the nav bar so the Leanback seek
     * bar sits right above it, like YouTube Shorts / TikTok, with the title + channel above the bar.
     * The video itself stays top-aligned in its 9:16 strip: the surface is centred in the taller
     * view, so lift it by half of the extra height. Run on every layout pass, so it follows size and
     * aspect-ratio changes. Outside Shorts (and in the tablet fit mode, where the view is already
     * strip-sized) nothing is shifted.
     */
    private void anchorSeekBarToVideo() {
        View root = getView();
        if (root == null) return;
        View video = root.findViewById(R.id.surface_root);
        if (video == null) return;
        // A pinch zoom (#85) owns the video's transform while it's zoomed in.
        if (mPinch != null && mPinch.isZoomed()) return;
        float shift = 0f;
        if (mLayoutState == 2 && !mShortsFit && root.getWidth() > 0 && root.getHeight() > 0) {
            float strip = Math.min(root.getHeight(), root.getWidth() * 16f / 9f);
            shift = (strip - root.getHeight()) / 2f;
        }
        if (video.getTranslationY() != shift) video.setTranslationY(shift);
    }

    /**
     * The player glue re-shows the Leanback transport row every time it rebuilds its controls
     * (e.g. while a new Short buffers), which put the seek bar back above the Shorts info block
     * for the whole load. A pre-draw check keeps the row INVISIBLE while the Shorts layout is
     * active. A layout listener is not enough here: the glue shows the row by flipping INVISIBLE
     * to VISIBLE, which triggers no layout pass, so the row stayed visible until playback began.
     */
    private boolean mShortsGuardAttached;
    private View mShortsGuardRow;
    private View mShortsGuardProgress;

    private void guardShortsTransportRow() {
        View root = getView();
        if (root == null) {
            return;
        }
        if (!mShortsGuardAttached) {
            mShortsGuardAttached = true;
            root.getViewTreeObserver().addOnPreDrawListener(() -> {
                if (mLayoutState == 2) {
                    hideShortsLeanbackRow();
                }
                return true; // never skip a frame
            });
        }
        hideShortsLeanbackRow();
    }

    /** Hide the Leanback seek bar pair while the Shorts layout owns the progress indicator. */
    private void hideShortsLeanbackRow() {
        View root = getView();
        if (root == null) {
            return;
        }
        if (mShortsGuardRow == null) {
            mShortsGuardRow = root.findViewById(R.id.transport_row);
        }
        if (mShortsGuardProgress == null) {
            mShortsGuardProgress = root.findViewById(R.id.playback_progress);
        }
        if (mShortsGuardRow != null && mShortsGuardRow.getVisibility() == View.VISIBLE) {
            mShortsGuardRow.setVisibility(View.INVISIBLE);
        }
        if (mShortsGuardProgress != null && mShortsGuardProgress.getVisibility() == View.VISIBLE) {
            mShortsGuardProgress.setVisibility(View.INVISIBLE);
        }
    }

    /**
     * Reveal the Shorts overlay chrome, then auto-hide after 3 seconds — but only when the player
     * UI auto-hide setting is enabled. When it's set to "Never" (timeout 0) the chrome stays put.
     * No-op outside Shorts.
     */
    private void revealShortsChrome() {
        if (mLayoutState != 2) return;
        // A Short→Short swipe rebuilds the glue with everything visible and skips applyMobileLayout
        // (same layout state), so re-hide the strip decor (title/quality/date) on every reveal.
        mChrome.applyOverlayDecorVisibility(true);
        mChrome.setShortsChrome(true);
        // The Leanback seek bar is replaced by the thin Shorts progress line.
        mChrome.setShortsControlsVisible(false);
        // Like m.youtube.com/shorts, the action rail, channel info and progress bar stay
        // visible for the whole Short (no auto-hide).
        mChromeHandler.removeCallbacks(mHideShortsChr);
        mChromeHandler.removeCallbacks(mShortsProgressTick);
        mShortsProgressTick.run();
    }

    /**
     * A tap on the video area. The first tap waits one double-tap window: if a second tap lands in
     * it, that's a like (heart burst, never an unlike); otherwise it toggles pause as before.
     */
    private void onShortsTapUp(float x, float y) {
        long now = android.os.SystemClock.uptimeMillis();
        boolean doubleTap = mGestures.registerShortsTap(now, ViewConfiguration.getDoubleTapTimeout());
        mChromeHandler.removeCallbacks(mPendingShortsTap);
        if (!doubleTap) {
            mChromeHandler.postDelayed(mPendingShortsTap, ViewConfiguration.getDoubleTapTimeout());
            return;
        }
        if (getButtonState(R.id.action_thumbs_up) != PlayerUI.BUTTON_ON) {
            PlaybackPresenter.instance(getContext())
                    .onButtonClicked(R.id.action_thumbs_up, PlayerUI.BUTTON_OFF);
        }
        showShortsHeart(x, y);
    }

    /** Heart burst at the tap point (screen coordinates). */
    private void showShortsHeart(float rawX, float rawY) {
        if (mRoot == null) return;
        int[] loc = new int[2];
        mRoot.getLocationOnScreen(loc);
        float x = rawX - loc[0];
        float y = rawY - loc[1];
        int size = (int) (96 * getResources().getDisplayMetrics().density);
        ImageView heart = new ImageView(requireContext());
        heart.setImageResource(R.drawable.ic_shorts_heart);
        heart.setColorFilter(0xFFFF3B5C);
        heart.setLayoutParams(new ViewGroup.LayoutParams(size, size));
        heart.setX(x - size / 2f);
        heart.setY(y - size / 2f);
        heart.setScaleX(0.4f);
        heart.setScaleY(0.4f);
        heart.setAlpha(1f);
        if (VERSION.SDK_INT >= 21) {
            heart.setElevation(64f);
        }
        mRoot.addView(heart);
        heart.animate().scaleX(1.2f).scaleY(1.2f).setDuration(220)
                .withEndAction(() -> heart.animate().alpha(0f).scaleX(1.4f).scaleY(1.4f)
                        .setStartDelay(150).setDuration(250)
                        .withEndAction(() -> mRoot.removeView(heart)).start())
                .start();
    }

    /** Tap on the video area: toggle play/pause and flash the indicator icon. */
    private void onShortsTap() {
        boolean wasPlaying = isPlaying();
        // setPlayWhenReady drives the ExoPlayer engine directly (same path the landscape
        // transport play/pause button uses) — onPlayClicked/onPauseClicked only notify
        // listeners and don't actually toggle the engine.
        setPlayWhenReady(!wasPlaying);
        showShortsPlayPauseIcon(!wasPlaying);
    }

    /** Flash the play/pause indicator icon briefly, then fade it out. */
    private void showShortsPlayPauseIcon(boolean isPlay) {
        if (mShortsPlayPauseBtn == null) return;
        mShortsPlayPauseBtn.setImageResource(
                isPlay ? R.drawable.ic_shorts_play : R.drawable.ic_shorts_pause);
        mShortsPlayPauseBtn.setAlpha(1f);
        mShortsPlayPauseBtn.setVisibility(View.VISIBLE);
        mShortsPlayPauseBtn.animate().cancel();
        mShortsPlayPauseBtn.animate()
                .alpha(0f).setDuration(600).setStartDelay(600)
                .withEndAction(() -> {
                    mShortsPlayPauseBtn.setVisibility(View.INVISIBLE);
                    mShortsPlayPauseBtn.setAlpha(1f);
                }).start();
    }

    /** Ask the shell to switch tab, then close the player (or minimise it when allowed). */
    private void leavePlayerToTab(int tab) {
        MobileBrowseActivity.requestTab(tab);
        requireActivity().onBackPressed();
    }

    /** Highlight the active item of the in-player bottom nav (Shorts in Shorts mode). */
    private void updateShortsNavSelection(boolean isShorts) {
        if (mShortsNavBar == null) return;
        // Shorts uses the dark YouTube palette on its bottom nav in every app theme.
        int selected = 0xFFFFFFFF;
        int unselected = 0xFFAAAAAA;
        int[] icons = {R.id.shorts_nav_home_icon, R.id.shorts_nav_shorts_icon,
                R.id.shorts_nav_subs_icon, R.id.shorts_nav_you_icon};
        int[] labels = {R.id.shorts_nav_home_label, R.id.shorts_nav_shorts_label,
                R.id.shorts_nav_subs_label, R.id.shorts_nav_you_label};
        for (int i = 0; i < icons.length; i++) {
            boolean active = isShorts && i == 1;
            int color = active ? selected : unselected;
            ImageView icon = mShortsNavBar.findViewById(icons[i]);
            TextView label = mShortsNavBar.findViewById(labels[i]);
            if (icon != null) {
                if (i == 3 && mShortsYouIsAvatar) {
                    icon.clearColorFilter();
                } else {
                    icon.setImageResource(MobileBrowseActivity.navIcon(i, active));
                    icon.setColorFilter(color);
                }
            }
            if (label != null) label.setTextColor(color);
        }
    }

    private void refreshShortsNavAccountIcon() {
        if (mShortsNavBar == null || !isAdded() || getView() == null) return;
        ImageView you = mShortsNavBar.findViewById(R.id.shorts_nav_you_icon);
        if (you == null) return;
        Account current = MediaServiceManager.instance().getSelectedAccount();
        String avatarUrl = current != null ? current.getAvatarImageUrl() : null;
        if (!TextUtils.isEmpty(avatarUrl)) {
            mShortsYouIsAvatar = true;
            you.clearColorFilter();
            Glide.with(this)
                    .load(avatarUrl)
                    .placeholder(R.drawable.mobile_avatar_placeholder)
                    .error(R.drawable.mobile_avatar_placeholder)
                    .signature(new ObjectKey(YouTubeHelper.getAvatarCacheKey(avatarUrl)))
                    .circleCrop()
                    .into(you);
        } else {
            mShortsYouIsAvatar = false;
            Glide.with(this).clear(you);
            you.clearColorFilter();
            you.setImageResource(R.drawable.ic_shorts_nav_you_outline);
        }
        updateShortsNavSelection(true);
    }

    /** Full-screen height used as the page stride and poster park distance. */
    private int shortsPageHeight() {
        if (mRoot != null && mRoot.getHeight() > 0) return mRoot.getHeight();
        return getView() != null ? getView().getHeight() : 0;
    }

    /**
     * Apply a logical drag offset {@code d} to the whole pager (null-safe):
     * the current page sits at {@code d}, the next poster one screen below at {@code screenH + d},
     * the previous poster one screen above at {@code -screenH + d}.
     */
    private void setShortsPageTranslation(float d) {
        int screenH = shortsPageHeight();
        if (mVideoPageViews != null) {
            for (View v : mVideoPageViews) {
                if (v == null) continue;
                v.animate().cancel(); // a snap must win over any in-flight commit animation
                v.setTranslationY(d);
            }
        }
        if (mShortsNextPoster != null) {
            mShortsNextPoster.animate().cancel();
            mShortsNextPoster.setTranslationY(screenH + d);
        }
        if (mShortsPrevPoster != null) {
            mShortsPrevPoster.animate().cancel();
            mShortsPrevPoster.setTranslationY(-screenH + d);
        }
    }

    /** Animate the whole pager to logical drag offset {@code d}. Callback fires once, at the end. */
    private void animateShortsPageTo(float d, Runnable onEnd) {
        int screenH = shortsPageHeight();
        boolean firedCallback = false;
        if (mVideoPageViews != null) {
            for (View v : mVideoPageViews) {
                if (v == null) continue;
                v.animate().cancel();
                android.view.ViewPropertyAnimator anim = v.animate().translationY(d).setDuration(250);
                if (onEnd != null && !firedCallback) {
                    anim.withEndAction(onEnd);
                    firedCallback = true;
                }
                anim.start();
            }
        }
        animatePoster(mShortsNextPoster, screenH + d);
        animatePoster(mShortsPrevPoster, -screenH + d);
    }

    private void animatePoster(View poster, float target) {
        if (poster == null) return;
        poster.animate().cancel();
        poster.animate().translationY(target).setDuration(250).start();
    }

    /** Load the prev/next Short thumbnails and reveal the posters for the duration of a drag. */
    private void prepareShortsPosters() {
        SuggestionsController sc =
                PlaybackPresenter.instance(getContext()).getController(SuggestionsController.class);
        loadPoster(mShortsNextPoster, sc != null ? sc.getNext() : null);
        loadPoster(mShortsPrevPoster, shortsPreviousTarget());
    }

    /** False while there's no Short to swipe on to: the page springs back instead (#147). */
    private boolean hasShortsNextTarget() {
        SuggestionsController sc =
                PlaybackPresenter.instance(getContext()).getController(SuggestionsController.class);
        return sc != null && sc.getNext() != null;
    }

    /** The Short a swipe back leads to, or null when there is none. */
    private Video shortsPreviousTarget() {
        Video watched = mShortsHistory.previous();
        if (watched != null) return watched;

        // First Short of the session: the one before it in the feed or the queue.
        SuggestionsController sc =
                PlaybackPresenter.instance(getContext()).getController(SuggestionsController.class);
        Video earlier = sc != null ? sc.getPrevious() : null;
        // The queue is reordered by swiping back, so it can offer one already watched: that would
        // bounce between the same Shorts.
        return earlier != null && earlier.isShorts && !mShortsHistory.seen(earlier.videoId) ? earlier : null;
    }

    private void loadPoster(ImageView poster, Video video) {
        if (poster == null) return;
        String url = video != null ? video.getCardImageUrl() : null;
        if (url != null) {
            poster.animate().cancel();
            poster.setAlpha(1f);
            poster.setVisibility(View.VISIBLE);
            Glide.with(this).load(url).into(poster);
        } else {
            poster.setVisibility(View.INVISIBLE);
            poster.setImageDrawable(null);
        }
    }

    private void hideShortsPosters() {
        if (mShortsNextPoster != null) {
            mShortsNextPoster.setVisibility(View.INVISIBLE);
            mShortsNextPoster.setImageDrawable(null);
        }
        if (mShortsPrevPoster != null) {
            mShortsPrevPoster.setVisibility(View.INVISIBLE);
            mShortsPrevPoster.setImageDrawable(null);
        }
    }

    /** Re-check interval while a committed swipe waits for its Short (the feed loads a page). */
    private static final long SHORTS_SWIPE_RETRY_MS = 400;
    /** ~8 s of retries: long enough for one feed page on a slow network, short enough to not hang. */
    private static final int SHORTS_SWIPE_MAX_ATTEMPTS = 20;
    private boolean mPendingShortsSwipe;
    private int mPendingShortsSwipeAttempts;
    private android.widget.ProgressBar mShortsLoadingIndicator;
    /**
     * A committed swipe up whose target had not arrived yet. The next Shorts page is requested on
     * the first try, then the target is re-checked until it arrives (or the retries run out), so
     * a swipe at a page boundary continues the feed instead of snapping back.
     */
    private final Runnable mPendingShortsSwipeCommit = this::checkPendingShortsSwipe;

    private void checkPendingShortsSwipe() {
        if (!mPendingShortsSwipe) {
            return;
        }
        if (mLayoutState != 2 || mGestures.isShortsDragging()) {
            mPendingShortsSwipe = false;
            hideShortsLoadingIndicator();
            return; // left Shorts or the user already started another gesture
        }
        if (hasShortsNextTarget()) {
            mPendingShortsSwipe = false;
            hideShortsLoadingIndicator();
            mLastSwipeDirection = 1;
            animateShortsPageTo(-shortsPageHeight(), null);
            commitShortsNavigation(true);
            return;
        }
        mPendingShortsSwipeAttempts++;
        if (mPendingShortsSwipeAttempts >= SHORTS_SWIPE_MAX_ATTEMPTS) {
            mPendingShortsSwipe = false;
            hideShortsLoadingIndicator();
            animateShortsPageTo(0, this::hideShortsPosters);
            return;
        }
        requestShortsNextPage();
        mChromeHandler.postDelayed(mPendingShortsSwipeCommit, SHORTS_SWIPE_RETRY_MS);
    }

    /** False at the end of the feed: a swipe then springs back at once instead of waiting. */
    private boolean hasMoreShorts() {
        if (getContext() == null) {
            return false;
        }
        SuggestionsController sc =
                PlaybackPresenter.instance(getContext()).getController(SuggestionsController.class);
        return sc != null && sc.hasMoreShorts(PlaybackPresenter.instance(getContext()).getVideo());
    }

    /** Ask the feed to append its next page so the waiting swipe gets a target. */
    private void requestShortsNextPage() {
        if (getContext() == null) {
            return;
        }
        SuggestionsController sc =
                PlaybackPresenter.instance(getContext()).getController(SuggestionsController.class);
        Video current = PlaybackPresenter.instance(getContext()).getVideo();
        if (sc != null && current != null) {
            sc.requestNextShortsPage(current);
        }
    }

    /** Show a small indeterminate bar at the bottom of the screen while a swipe-up waits for its Short. */
    private void showShortsLoadingIndicator() {
        if (mShortsLoadingIndicator != null) {
            mShortsLoadingIndicator.setVisibility(View.VISIBLE);
            return;
        }
        android.app.Activity activity = getActivity();
        if (activity == null) {
            return;
        }
        android.view.ViewGroup root = (android.view.ViewGroup) activity.findViewById(android.R.id.content);
        if (root == null) {
            return;
        }
        android.widget.ProgressBar bar = new android.widget.ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal);
        bar.setIndeterminate(true);
        if (android.os.Build.VERSION.SDK_INT >= 21) {
            bar.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(android.graphics.Color.WHITE));
        }
        int heightPx = (int) (8 * activity.getResources().getDisplayMetrics().density + 0.5f);
        int marginPx = (int) (56 * activity.getResources().getDisplayMetrics().density + 0.5f);
        android.widget.FrameLayout.LayoutParams lp =
                new android.widget.FrameLayout.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, heightPx);
        lp.gravity = android.view.Gravity.BOTTOM;
        lp.bottomMargin = marginPx;
        bar.setLayoutParams(lp);
        root.addView(bar);
        mShortsLoadingIndicator = bar;
        bar.setVisibility(View.VISIBLE);
    }

    private void hideShortsLoadingIndicator() {
        if (mShortsLoadingIndicator != null) {
            mShortsLoadingIndicator.setVisibility(View.GONE);
        }
    }

    /** On finger release, commit to next/prev or spring back based on drag distance or flick speed. */
    private void onShortsSwipeReleased(float dy, float velocityY) {
        int screenH = shortsPageHeight();
        boolean canNext = hasShortsNextTarget();
        boolean canPrevious = shortsPreviousTarget() != null;
        int direction = PlayerGestureTracker.releaseDirection(
                dy, velocityY, screenH, canNext, canPrevious);
        if (direction > 0) {
            mLastSwipeDirection = 1;
            animateShortsPageTo(-screenH, null); // current page exits up, next poster fills screen
            commitShortsNavigation(true);
        } else if (direction < 0) {
            mLastSwipeDirection = -1;
            animateShortsPageTo(screenH, null); // current page exits down, prev poster fills screen
            commitShortsNavigation(false);
        } else if (!canPrevious && dy > 0
                && PlayerGestureTracker.passesReleaseThreshold(dy, velocityY, screenH)) {
            // Swipe down on the first Short: leave the Shorts player, like YouTube. Previously the
            // page only sprang back, so the down swipe looked broken right after opening Shorts.
            leaveShortsPlayer();
        } else if (!canNext && dy < 0 && hasMoreShorts()
                && PlayerGestureTracker.passesReleaseThreshold(dy, velocityY, screenH)) {
            // Committed swipe up, but its target is still loading. Hold the page and commit as
            // soon as the target exists instead of snapping back.
            mPendingShortsSwipe = true;
            mPendingShortsSwipeAttempts = 0;
            mChromeHandler.removeCallbacks(mPendingShortsSwipeCommit);
            showShortsLoadingIndicator();
            requestShortsNextPage();
            mChromeHandler.postDelayed(mPendingShortsSwipeCommit, SHORTS_SWIPE_RETRY_MS);
        } else {
            // Below threshold: spring back and drop the posters once we're home.
            mPendingShortsSwipe = false;
            mChromeHandler.removeCallbacks(mPendingShortsSwipeCommit);
            animateShortsPageTo(0, this::hideShortsPosters);
        }
    }

    /** Swipe down on the first Short and the Shorts exit both land on the screen behind. */
    private void leaveShortsPlayer() {
        mPendingShortsSwipe = false;
        mChromeHandler.removeCallbacks(mPendingShortsSwipeCommit);
        hideShortsLoadingIndicator();
        Activity activity = getActivity();
        if (activity != null) {
            activity.onBackPressed();
        }
    }

    private void commitShortsNavigation(boolean next) {
        Video current = PlaybackPresenter.instance(getContext()).getVideo();
        mSwipeFromVideoId = current != null ? current.videoId : null;
        if (mSwipeFromVideoId != null) {
            mSwipedAwayShortIds.add(mSwipeFromVideoId);
        }
        if (next) {
            PlaybackPresenter.instance(getContext()).onNextClicked();
        } else {
            Video target = shortsPreviousTarget();
            mShortsHistory.markBack();
            PlaybackPresenter.instance(getContext()).onNewVideo(target);
        }
        mTransitions.awaitFrame(mSwipeFromVideoId);
    }

    /** Snap the page views (video surface + chrome) back to centre — posters are left untouched. */
    private void resetPageViewsToZero() {
        if (mVideoPageViews == null) return;
        for (View v : mVideoPageViews) {
            if (v == null) continue;
            v.animate().cancel();
            v.setTranslationY(0);
        }
    }

    // Covers the black frame at position 0 that occurs when a Short loops via PLAYBACK_MODE_ONE.
    // In 31.94 the shared player changed setPositionMs(100) → setPositionMs(0); the seek briefly blanks
    // the surface. The transition controller shows a poster and removes it once rendering resumes.
    @Override
    public void setPositionMs(long positionMs) {
        mTransitions.beginLoopIfNeeded(mLayoutState == 2, positionMs);
        super.setPositionMs(positionMs);
    }

    /** New Short is rendering (or timed out): fade the covering poster away and warm the next one. */
    private void finishShortsTransition() {
        fadeOutPoster(mShortsNextPoster);
        fadeOutPoster(mShortsPrevPoster);
        evictSwipedShortCache();
        // The swipe hid the chrome + seek bar; bring them back for the freshly-loaded Short and
        // restart the auto-hide cycle (no-op if the overlay isn't in Shorts mode anymore).
        revealShortsChrome();
        warmNextShort();
    }

    /**
     * Drops the temporary media cache of every Short swiped away from, never the active one.
     * A queue is kept instead of only the last id: quick consecutive swipes may skip an
     * intermediate Short's transition callback, and its cache must still be released.
     */
    private void evictSwipedShortCache() {
        if (getContext() == null || mSwipedAwayShortIds.isEmpty()) {
            return;
        }
        Video current = PlaybackPresenter.instance(getContext()).getVideo();
        for (String videoId : new ArrayList<>(mSwipedAwayShortIds)) {
            if (current != null && TextUtils.equals(current.videoId, videoId)) {
                continue; // still current (e.g. timeout): keep it for the next committed swipe
            }
            ShortsMediaCache.evict(getContext(), videoId);
            mSwipedAwayShortIds.remove(videoId);
        }
    }

    private void fadeOutPoster(ImageView poster) {
        if (poster == null || poster.getVisibility() != View.VISIBLE) return;
        poster.animate().cancel();
        poster.animate().alpha(0f).setDuration(150).withEndAction(() -> {
            poster.setVisibility(View.INVISIBLE);
            poster.setImageDrawable(null);
            poster.setAlpha(1f);
        }).start();
    }

    /**
     * The first next-video title arrives after metadata/next-section parsing. This is the
     * reliable moment the next Short becomes known, so start format-info/media preload now
     * (setVideo/updateSuggestions often run before the next item exists).
     */
    @Override
    public void setNextTitle(Video nextVideo) {
        super.setNextTitle(nextVideo);
        if (nextVideo != null && nextVideo.isShorts) {
            warmNextShort();
        }
    }

    /**
     * Pre-fetch the next Short's format info so the following swipe loads faster. The format-info
     * cache is single-slot, so we only warm the most-likely direction (next).
     */
    private void warmNextShort() {
        PlaybackPresenter presenter = PlaybackPresenter.instance(getContext());
        SuggestionsController sc = presenter.getController(SuggestionsController.class);
        Video next = sc != null ? sc.getNext() : null;
        if (next == null) {
            return;
        }
        VideoLoaderController loader = presenter.getController(VideoLoaderController.class);
        if (loader != null) {
            loader.prefetchFormatInfo(next);
        }
        String posterUrl = next.getCardImageUrl();
        if (!TextUtils.isEmpty(posterUrl) && isAdded() && getView() != null) {
            Glide.with(this).load(posterUrl).preload();
        }
    }

    /**
     * The overlay's metadata block (title/views/date over the video) duplicates the header below
     * the strip, and the quality badge + clock collide with the buttons in the narrow strip —
     * hide all three there; landscape full-screen keeps them (no header exists).
     */
    /**
     * Trim/restore the control rows for the current mode. The glue is recreated with the full
     * action set on every engine init, so re-apply whenever the instance or the mode changes.
     */
    private void syncCompactControls(boolean compact) {
        VideoPlayerGlue glue = getPlayerGlue();
        if (glue != null && (glue != mLastGlue || compact != mLastCompact || mStyle != mLastStyle)) {
            // Modern styles hide the row but keep the full action set: the settings sheet lists it.
            glue.setCompactControls(compact && !mStyle.isModern());
            mLastGlue = glue;
            mLastCompact = compact;
            mLastStyle = mStyle;
        }
    }

    private boolean isInPipMode() {
        Activity activity = getActivity();
        return VERSION.SDK_INT >= VERSION_CODES.N && activity != null && activity.isInPictureInPictureMode();
    }

    /**
     * The panel views are siblings of this fragment in the activity layout and don't exist yet
     * while the fragment itself is being inflated — resolve them lazily.
     */
    private boolean initPanelViews() {
        if (mPanel != null) {
            return true;
        }

        Activity activity = getActivity();
        if (activity == null) {
            return false;
        }

        mRoot = activity.findViewById(R.id.mobile_playback_root);
        mPanel = activity.findViewById(R.id.mobile_below_video_panel);
        mTitleView = activity.findViewById(R.id.mobile_video_title);
        mExpandView = activity.findViewById(R.id.mobile_video_expand);
        mFullscreenBtn = activity.findViewById(R.id.mobile_video_fullscreen);
        if (mFullscreenBtn != null) {
            mFullscreenBtn.setOnClickListener(v -> {
                if (getActivity() instanceof MobilePlaybackActivity) {
                    ((MobilePlaybackActivity) getActivity()).toggleFullscreen();
                }
            });
        }
        mSettingsBtn = activity.findViewById(R.id.mobile_video_settings);
        if (mSettingsBtn != null) {
            mSettingsBtn.setOnClickListener(v -> openAppSettings());
            updateSettingsButton();
        }
        mDescriptionView = activity.findViewById(R.id.mobile_video_description);
        mInfoView = activity.findViewById(R.id.mobile_video_info);
        mBellBtn = activity.findViewById(R.id.mobile_video_bell_btn);
        mLinkCards.attach((LinearLayout) activity.findViewById(R.id.mobile_video_link_cards));
        mChannelView = activity.findViewById(R.id.mobile_video_channel);
        mSubsView = activity.findViewById(R.id.mobile_video_subs);
        mViewsView = activity.findViewById(R.id.mobile_video_views);
        mUpNextList = activity.findViewById(R.id.mobile_up_next_list);

        if (mPanel == null || mRoot == null) {
            mPanel = null;
            return false;
        }

        // Keep the Shorts button rows and strip decor (title/quality/date) hidden across glue
        // rebuilds (#50). Outside Shorts both are handled by the layout/overlay paths already.
        mRoot.getViewTreeObserver().addOnGlobalLayoutListener(() -> {
            anchorSeekBarToVideo();
            mChrome.updateExitFullscreenButton(); // the control row is inflated lazily and rebound by glue rebuilds
            if (mLayoutState != 2) return;
            mChrome.applyShortsDocks();
            mChrome.applyOverlayDecorVisibility(true);
        });

        View titleRow = activity.findViewById(R.id.mobile_video_title_row);
        if (titleRow != null) {
            titleRow.setOnClickListener(v ->
                    setDescriptionExpanded(mDescriptionView.getVisibility() != View.VISIBLE));
        }
        // Long descriptions scroll inside the text view instead of pushing the list away.
        mDescriptionView.setMovementMethod(new android.text.method.ScrollingMovementMethod());
        // Tap collapses, but a drag-to-scroll must not: a plain OnClickListener also fires after a
        // scroll gesture (ScrollingMovementMethod doesn't consume the ACTION_UP), so the opened
        // description closed as soon as the user scrolled it. Only collapse on a real tap.
        final int touchSlop = android.view.ViewConfiguration.get(activity).getScaledTouchSlop();
        final float[] downXY = new float[2];
        final boolean[] moved = new boolean[1];
        final ClickableSpan[] downSpan = new ClickableSpan[1];
        mDescriptionView.setOnTouchListener((v, event) -> {
            switch (event.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN:
                    downXY[0] = event.getX();
                    downXY[1] = event.getY();
                    moved[0] = false;
                    downSpan[0] = TextLinks.spanAt(mDescriptionView, event);
                    break;
                case android.view.MotionEvent.ACTION_MOVE:
                    if (Math.abs(event.getX() - downXY[0]) > touchSlop
                            || Math.abs(event.getY() - downXY[1]) > touchSlop) {
                        moved[0] = true;
                    }
                    break;
                case android.view.MotionEvent.ACTION_UP:
                    if (!moved[0]) {
                        // A tap on a link opens it; a tap anywhere else collapses the box.
                        if (downSpan[0] != null && downSpan[0] == TextLinks.spanAt(mDescriptionView, event)) {
                            downSpan[0].onClick(mDescriptionView);
                        } else {
                            setDescriptionExpanded(false);
                        }
                    }
                    break;
                default:
                    break;
            }
            return false; // let the text view keep scrolling
        });

        if (mInfoView != null) {
            mInfoView.setOnTouchListener((v, event) -> {
                if (event.getActionMasked() == android.view.MotionEvent.ACTION_UP) {
                    ClickableSpan span = TextLinks.spanAt(mInfoView, event);
                    if (span != null) {
                        span.onClick(mInfoView);
                    } else {
                        setDescriptionExpanded(mDescriptionView.getVisibility() != View.VISIBLE);
                    }
                }
                return true;
            });
        }
        if (mBellBtn != null) {
            mBellBtn.setOnClickListener(v -> showBellDialog());
        }

        // Tap only: long-press on a video row was removed with the rest of the phone long-press
        // features, so this adapter takes the click handler alone.
        mUpNextAdapter = new UpNextRowAdapter(
                video -> PlaybackPresenter.instance(getContext()).onSuggestionItemClicked(video));
        mUpNextList.setLayoutManager(new LinearLayoutManager(getContext()));
        mUpNextList.setAdapter(mUpNextAdapter);

        View channelRow = activity.findViewById(R.id.mobile_video_channel_row);
        if (channelRow != null) {
            channelRow.setOnClickListener(v -> {
                Video current = PlaybackPresenter.instance(getContext()).getVideo();
                if (current != null) ChannelPresenter.instance(getContext()).openChannel(current);
            });
        }

        mPortraitAvatarView = activity.findViewById(R.id.mobile_video_channel_avatar);
        mPortraitLikeBtn = activity.findViewById(R.id.mobile_video_like_btn);
        mPortraitDislikeBtn = activity.findViewById(R.id.mobile_video_dislike_btn);
        mPortraitLikeIcon = activity.findViewById(R.id.mobile_video_like_icon);
        mPortraitDislikeIcon = activity.findViewById(R.id.mobile_video_dislike_icon);
        mPortraitLikeCount = activity.findViewById(R.id.mobile_video_like_count);
        mPortraitDislikeCount = activity.findViewById(R.id.mobile_video_dislike_count);
        if (mPortraitLikeBtn != null) {
            mPortraitLikeBtn.setOnClickListener(v ->
                    PlaybackPresenter.instance(getContext())
                            .onButtonClicked(R.id.action_thumbs_up,
                                    currentButtonState(R.id.action_thumbs_up)));
        }
        if (mPortraitDislikeBtn != null) {
            mPortraitDislikeBtn.setOnClickListener(v ->
                    PlaybackPresenter.instance(getContext())
                            .onButtonClicked(R.id.action_thumbs_down,
                                    currentButtonState(R.id.action_thumbs_down)));
        }

        // Actions under the video. They go straight to the presenter, so they work whether or not
        // the matching button is enabled in the user's "Setup player buttons" list.
        mPortraitSubscribeBtn = activity.findViewById(R.id.mobile_video_subscribe_btn);
        bindPanelAction(activity, R.id.mobile_video_subscribe_btn, R.id.action_subscribe);
        View shareBtn = activity.findViewById(R.id.mobile_video_share_btn);
        if (shareBtn != null) {
            shareBtn.setOnClickListener(v -> MobileShareDialog.show(activity)); // "start at" option (#83)
        }
        bindPanelAction(activity, R.id.mobile_video_save_btn, R.id.action_playlist_add);
        bindPanelAction(activity, R.id.mobile_video_queue_btn, R.id.action_playback_queue);
        bindPanelAction(activity, R.id.mobile_video_comments_card, R.id.action_chat);

        initShortsViews(activity);
        mModernChrome = ModernPlayerChrome.create(this, activity);
        mGoLive = GoLiveButton.create(this, activity);
        mSwipe = SwipeGestures.create(activity);
        mPinch = PinchZoom.create(activity, mPinchTarget);
        initCutoutGuard(activity);

        return true;
    }

    private void bindPanelAction(Activity activity, int viewId, int actionId) {
        View view = activity.findViewById(viewId);
        if (view != null) {
            view.setOnClickListener(v ->
                    PlaybackPresenter.instance(getContext()).onButtonClicked(actionId, currentButtonState(actionId)));
        }
    }

    private void initShortsViews(Activity activity) {
        mShortsTopBar = activity.findViewById(R.id.mobile_shorts_top_bar);
        mShortsBackBtn = activity.findViewById(R.id.mobile_shorts_back_btn);
        mShortsProgress = activity.findViewById(R.id.mobile_shorts_progress);
        mShortsActionRail = activity.findViewById(R.id.mobile_shorts_action_rail);
        mShortsInfoBar = activity.findViewById(R.id.mobile_shorts_info_bar);
        if (mShortsInfoBar != null) {
            // Enforce the YouTube-style left/right inset as physical padding. paddingStart alone
            // can collapse to 0 on some devices/layout directions, leaving the avatar and title
            // stuck to the left edge.
            int gap = Math.round(20f * activity.getResources().getDisplayMetrics().density);
            mShortsInfoBar.setPadding(gap, mShortsInfoBar.getPaddingTop(), gap,
                    mShortsInfoBar.getPaddingBottom());
        }
        mShortsTitleView = activity.findViewById(R.id.shorts_bar_title);
        mShortsChannelView = activity.findViewById(R.id.shorts_bar_channel);
        mShortsChannelBtn = activity.findViewById(R.id.mobile_shorts_channel_btn);
        mShortsSubscribeBtn = activity.findViewById(R.id.mobile_shorts_subscribe_btn);
        if (mShortsSubscribeBtn != null) {
            mShortsSubscribeBtn.setOnClickListener(v ->
                    PlaybackPresenter.instance(getContext())
                            .onButtonClicked(R.id.action_subscribe, currentButtonState(R.id.action_subscribe)));
        }
        if (mShortsChannelBtn != null) {
            mShortsChannelBtn.setOnClickListener(v ->
                    PlaybackPresenter.instance(getContext()).onButtonClicked(R.id.action_channel, 0));
        }
        if (mShortsChannelView != null && mShortsChannelBtn != null) {
            // The handle next to the avatar opens the channel too, like the YouTube app.
            mShortsChannelView.setOnClickListener(v -> mShortsChannelBtn.performClick());
        }
        // Rail holds only Like, Comments and Share (like m.youtube.com/shorts).
        if (mShortsActionRail != null) {
            mShortsLikeBtn = mShortsActionRail.findViewById(R.id.mobile_shorts_like_btn);
            mShortsLikeCount = mShortsActionRail.findViewById(R.id.mobile_shorts_like_count);
            mShortsCommentsBtn = mShortsActionRail.findViewById(R.id.mobile_shorts_comments_btn);
            mShortsCommentsCount = mShortsActionRail.findViewById(R.id.mobile_shorts_comments_count);
            mShortsShareBtn = mShortsActionRail.findViewById(R.id.mobile_shorts_share_btn);

            if (mShortsLikeBtn != null) {
                // Pass the CURRENT state so the controller toggles correctly (BUTTON_ON -> remove).
                mShortsLikeBtn.setOnClickListener(v ->
                        PlaybackPresenter.instance(getContext())
                                .onButtonClicked(R.id.action_thumbs_up, currentButtonState(R.id.action_thumbs_up)));
            }
            if (mShortsCommentsBtn != null) {
                // Comments are triggered via the chat action (CommentsController listens for action_chat).
                mShortsCommentsBtn.setOnClickListener(v ->
                        PlaybackPresenter.instance(getContext()).onButtonClicked(R.id.action_chat, 0));
            }
            if (mShortsShareBtn != null) {
                mShortsShareBtn.setOnClickListener(v -> MobileShareDialog.show(activity));
            }
            // The counts and the "Share" caption are part of each button on YouTube: tapping them
            // runs the same action instead of falling through to the video tap (pause).
            if (mShortsLikeCount != null && mShortsLikeBtn != null) {
                mShortsLikeCount.setOnClickListener(v -> mShortsLikeBtn.performClick());
            }
            if (mShortsCommentsCount != null && mShortsCommentsBtn != null) {
                mShortsCommentsCount.setOnClickListener(v -> mShortsCommentsBtn.performClick());
            }
            View shareLabel = mShortsActionRail.findViewById(R.id.mobile_shorts_share_label);
            if (shareLabel != null && mShortsShareBtn != null) {
                shareLabel.setOnClickListener(v -> mShortsShareBtn.performClick());
            }
        }

        if (mShortsBackBtn != null) {
            mShortsBackBtn.setOnClickListener(v -> requireActivity().onBackPressed());
        }

        // Centred play/pause indicator (ImageView — visual only, not tappable directly).
        mShortsPlayPauseBtn = activity.findViewById(R.id.mobile_shorts_play_pause_btn);

        mShortsNavBar = activity.findViewById(R.id.mobile_shorts_nav_bar);
        if (mShortsNavBar != null) {
            mShortsNavBar.bringToFront();
            mShortsNavBar.findViewById(R.id.shorts_nav_home).setOnClickListener(v ->
                    leavePlayerToTab(MobileBrowseActivity.TAB_HOME));
            mShortsNavBar.findViewById(R.id.shorts_nav_shorts).setOnClickListener(v -> {
                Video current = PlaybackPresenter.instance(getContext()).getVideo();
                if (current != null && current.isShorts) {
                    return;
                }
                leavePlayerToTab(MobileBrowseActivity.TAB_SHORTS);
            });
            mShortsNavBar.findViewById(R.id.shorts_nav_subscriptions).setOnClickListener(v ->
                    leavePlayerToTab(MobileBrowseActivity.TAB_SUBSCRIPTIONS));
            mShortsNavBar.findViewById(R.id.shorts_nav_you).setOnClickListener(v ->
                    leavePlayerToTab(MobileBrowseActivity.TAB_YOU));
            refreshShortsNavAccountIcon();
        }

        // Filmstrip posters for the swipe pager.
        mShortsNextPoster = activity.findViewById(R.id.mobile_shorts_next_poster);
        mShortsPrevPoster = activity.findViewById(R.id.mobile_shorts_prev_poster);

        // Drag threshold: 15dp before a MOVE is classified as a page drag (not a tap).
        mDragThresholdPx = (int) (8 * getResources().getDisplayMetrics().density);

        // All views that translate together as one Shorts page.
        // Nav bar is excluded — it stays fixed at the bottom of the screen.
        // Header and nav bar stay fixed while the page (video + rail + info) moves.
        mVideoPageViews = new View[]{
            getView(),          // video surface + Leanback overlay
            mShortsActionRail,
            mShortsPlayPauseBtn,
            mShortsInfoBar
        };
    }
}
