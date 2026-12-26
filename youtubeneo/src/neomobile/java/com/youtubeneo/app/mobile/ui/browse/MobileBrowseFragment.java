package com.youtubeneo.app.mobile.ui.browse;

import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.youtubeneo.mediaserviceinterfaces.data.MediaGroup;
import com.youtubeneo.mediaserviceinterfaces.data.MediaItem;
import com.youtubeneo.mediaserviceinterfaces.oauth.Account;
import com.youtubeneo.app.common.app.models.data.BrowseSection;
import com.youtubeneo.app.common.app.models.data.SettingsGroup;
import com.youtubeneo.app.common.app.models.data.Video;
import com.youtubeneo.app.common.app.models.data.VideoGroup;
import com.youtubeneo.app.common.app.models.errors.CategoryEmptyError;
import com.youtubeneo.app.common.app.models.errors.ErrorFragmentData;
import com.youtubeneo.app.common.app.presenters.BrowsePresenter;
import com.youtubeneo.app.common.app.presenters.ChannelPresenter;
import com.youtubeneo.app.common.app.views.BrowseView;
import com.youtubeneo.app.common.utils.Utils;
import com.youtubeneo.app.mobile.ui.subscriptions.MobileSubscriptionsActivity;
import com.youtubeneo.app.tv.R;
import com.youtubeneo.youtubeapi.service.YouTubeServiceManager;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import io.reactivex.disposables.Disposable;

/**
 * YouTube Neo content host for the Home, Shorts and Subscriptions tabs. It still
 * implements {@link BrowseView} and is driven by the existing {@link BrowsePresenter}
 * unchanged. The top app bar, category chips host and bottom navigation live in
 * {@link MobileBrowseActivity}. ROW sections render shelves; GRID sections render a grid.
 */
public class MobileBrowseFragment extends Fragment implements BrowseView {
    private BrowsePresenter mPresenter;
    private RecyclerView mContentList;
    private RecyclerView mSectionList;
    private SwipeRefreshLayout mSwipeRefresh;
    private ProgressBar mProgressBar;
    private TextView mEmptyMessage;
    private TextView mEmptyTitle;
    private ImageView mEmptyIcon;
    private View mEmptyContainer;
    private Button mEmptyButton;
    private SectionAdapter mSectionAdapter;
    private VideoCardAdapter mGridAdapter;
    private ShelfAdapter mShelfAdapter;
    private SettingsItemAdapter mSettingsAdapter;
    private boolean mProgressShowing;
    /** Shorts tab waits for its feed with the grid hidden; keep a spinner on screen meanwhile. */
    private boolean mShortsWaiting;
    private boolean mSwipeRefreshing;
    private boolean mSectionSelected;
    private int mGridCardWidth;
    private int mGridSpan;
    private boolean mShortsGrid;
    private int mShelfCardWidth;
    /** Last section id passed to the presenter; avoids duplicate loads on shell restore. */
    private int mSelectedSectionId = -1;
    /** Shorts tab request: open the Shorts player as soon as the grid has a video. */
    private boolean mOpenShortsOnLoad;
    private ConnectivityManager.NetworkCallback mNetworkCallback;
    private boolean mErrorRetryable;
    private int mRetryAttempt;
    private static final long RETRY_MIN_MS = 1_500L;
    private static final long RETRY_MAX_MS = 30_000L;
    private final Runnable mRetryRunnable = this::retryIfErrorOnline;
    /**
     * First Short of the last loaded Shorts feed. The feed is a network request that can take
     * seconds, so the Shorts tab opens this one at once and lets the feed load in the background.
     * The video keeps its group, so swiping still moves through the whole feed.
     */
    private static Video sShortsFirstOnLastLoad;
    /** When the cached first Short was taken from a loaded feed (SystemClock.elapsedRealtime). */
    private static long sShortsFirstSavedAt;
    /**
     * The cache is only trusted for a short while. Shorts leave the feed when they are deleted or
     * age out, so an old id can point at a video that no longer plays.
     */
    private static final long SHORTS_FIRST_MAX_AGE_MS = 5 * 60 * 1000L;
        /** Section the shell wants shown; applied as soon as the section list is ready. */
    private int mPendingSectionId = -1;
    private boolean mChipsVisible = true;

    // Subscriptions tab header (channel avatar strip + filter chips + "Most relevant").
    private View mSubsHeader;
    private RecyclerView mSubsChannelList;
    private LinearLayout mSubsChipRow;
    private SubscriptionsChannelAdapter mSubsChannelAdapter;
    private final List<TextView> mSubsChipViews = new ArrayList<>();
    private final List<Video> mSubsAllVideos = new ArrayList<>();
    private int mSubsFilter = SubscriptionsFeedFilter.ALL;
    private Disposable mSubsChannelsAction;
    private boolean mSubsChannelsLoading;
    private boolean mSubsChannelsLoaded;
    private String mSubsChannelsAccountKey;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.mobile_browse_fragment, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        mContentList = view.findViewById(R.id.content_list);
        mSectionList = view.findViewById(R.id.section_list);
        mSwipeRefresh = view.findViewById(R.id.swipe_refresh);
        mProgressBar = view.findViewById(R.id.progress_bar);
        mEmptyMessage = view.findViewById(R.id.empty_message);
        mEmptyTitle = view.findViewById(R.id.empty_title);
        mEmptyIcon = view.findViewById(R.id.empty_icon);
        mEmptyContainer = view.findViewById(R.id.empty_container);
        mEmptyButton = view.findViewById(R.id.empty_button);
        mSubsHeader = view.findViewById(R.id.subs_header);
        mSubsChannelList = view.findViewById(R.id.subs_channel_list);
        mSubsChipRow = view.findViewById(R.id.subs_chip_row);

        int screenWidth = getResources().getDisplayMetrics().widthPixels;
        mGridSpan = getResources().getInteger(R.integer.mobile_feed_span);
        mGridCardWidth = screenWidth / mGridSpan;
        mShelfCardWidth = screenWidth * getResources().getInteger(R.integer.mobile_shelf_card_percent) / 100;

        mSectionAdapter = new SectionAdapter(this::onSectionPicked);
        mSectionList.setLayoutManager(new LinearLayoutManager(getContext(), LinearLayoutManager.HORIZONTAL, false));
        mSectionList.setAdapter(mSectionAdapter);
        setChipsVisible(mChipsVisible);

        mSwipeRefresh.setColorSchemeResources(R.color.yn_accent);
        mSwipeRefresh.setProgressBackgroundColorSchemeResource(R.color.mobile_surface);
        mSwipeRefresh.setOnRefreshListener(() -> {
            if (mPresenter == null || mSettingsAdapter != null) {
                stopSwipeRefresh();
                return;
            }
            mSwipeRefreshing = true;
            if (mSelectedSectionId == MediaGroup.TYPE_SUBSCRIPTIONS) {
                loadSubsChannels(true);
            }
            mPresenter.refresh(false);
        });

        mSubsChannelAdapter = new SubscriptionsChannelAdapter(this::openSubsChannel);
        mSubsChannelList.setLayoutManager(
                new LinearLayoutManager(getContext(), LinearLayoutManager.HORIZONTAL, false));
        mSubsChannelList.setAdapter(mSubsChannelAdapter);
        view.findViewById(R.id.subs_all_link).setOnClickListener(v ->
                startActivity(new Intent(getContext(), MobileSubscriptionsActivity.class)));
        buildSubsChips();

        registerNetworkRetry();
        mPresenter = BrowsePresenter.instance(getContext());
        mPresenter.setView(this);
        mPresenter.onViewInitialized();
    }

    /** Hide the category chip row (Shorts, Subscriptions and subpages). */
    public void setChipsVisible(boolean visible) {
        mChipsVisible = visible;
        if (mSectionList != null) {
            mSectionList.setVisibility(visible ? View.VISIBLE : View.GONE);
        }
    }

    /**
     * Shorts tab: load the Shorts section and open the full-screen Shorts player on its first
     * Short. The grid stays covered by the wait spinner until then. When the feed needs the
     * network, the last loaded first Short starts at once, if it is still fresh.
     */
    public void openShortsFeed() {
        mOpenShortsOnLoad = true;
        showGrid(false);
        showSection(MediaGroup.TYPE_SHORTS);
        if (openShortsIfReady()) {
            return;
        }
        Video cached = freshShortsFirst();
        if (cached != null) {
            mOpenShortsOnLoad = false;
            openVideo(cached);
        }
    }

    /** Remember the first Short of a loaded feed for the next Shorts-tab tap. */
    private static void rememberShortsFirst(@Nullable Video first) {
        if (first != null && !TextUtils.isEmpty(first.videoId)) {
            sShortsFirstOnLastLoad = first;
            sShortsFirstSavedAt = SystemClock.elapsedRealtime();
        }
    }

    /**
     * @return the cached first Short, or null when there is none or it is older than
     * {@link #SHORTS_FIRST_MAX_AGE_MS}. An outdated Short may be deleted or gone from the feed.
     */
    @Nullable
    private static Video freshShortsFirst() {
        if (sShortsFirstOnLastLoad == null) {
            return null;
        }
        long age = SystemClock.elapsedRealtime() - sShortsFirstSavedAt;
        return age >= 0 && age <= SHORTS_FIRST_MAX_AGE_MS ? sShortsFirstOnLastLoad : null;
    }

    /** Cancel a pending Shorts-tab auto-open (the user picked another tab or action). */
    public void cancelShortsFeed() {
        mOpenShortsOnLoad = false;
        showGrid(true);
    }

    /** Show the grid, or hide it behind the wait spinner while the Shorts feed loads. */
    private void showGrid(boolean visible) {
        mShortsWaiting = !visible;
        if (mContentList != null) {
            mContentList.setVisibility(visible ? View.VISIBLE : View.INVISIBLE);
        }
        updateProgressBar();
    }

    /** The wait spinner, or the load spinner from the presenter. Both can ask for it. */
    private void updateProgressBar() {
        if (mProgressBar == null) {
            return;
        }
        boolean show = mShortsWaiting || (mProgressShowing && !mSwipeRefreshing);
        mProgressBar.setVisibility(show ? View.VISIBLE : View.GONE);
    }

    /** @return true when the player was opened. */
    private boolean openShortsIfReady() {
        if (!mOpenShortsOnLoad || !mShortsGrid || mGridAdapter == null || mPresenter == null) {
            return false;
        }
        if (!isAdded() || isHidden() || getActivity() == null || getActivity().isFinishing()) {
            return false;
        }
        Video first = mGridAdapter.getFirst();
        if (first == null) {
            return false;
        }
        mOpenShortsOnLoad = false;
        openVideo(first);
        return true;
    }

    /** Open a video card: same path for a tap and for the Shorts-tab auto-open. */
    private void openVideo(Video video) {
        if (mPresenter == null || video == null) {
            return;
        }
        // On the "Channels" multi-grid section, onVideoItemSelected mirrors the TV
        // two-pane behavior: it replaces the grid with the tapped channel's uploads.
        // The phone has a single grid, so skip the selection step here;
        // onVideoItemClicked still opens the channel page.
        if (!mPresenter.isMultiGridChannelUploadsSection()) {
            mPresenter.onVideoItemSelected(video);
        }
        mPresenter.onVideoItemClicked(video);
    }

    /**
     * Ask the browse presenter for a section id (MediaGroup.TYPE_*). Uses the loaded
     * section list when possible; otherwise the presenter enables the section for the
     * session, exactly as the Shorts nav bar does.
     */
    public void showSection(int sectionId) {
        if (mSectionAdapter == null || mPresenter == null) {
            mPendingSectionId = sectionId;
            return;
        }
        int index = mSectionAdapter.indexOfId(sectionId);
        if (index != -1) {
            selectSection(index, true);
        } else {
            mPresenter.selectSection(sectionId);
        }
    }

    /** Re-apply a pending section request once the presenter has supplied sections. */
    private void applyPendingSection() {
        if (mPendingSectionId == -1 || mSectionAdapter == null || mSectionAdapter.getItemCount() == 0) {
            return;
        }
        int id = mPendingSectionId;
        mPendingSectionId = -1;
        showSection(id);
    }

    private void onSectionPicked(BrowseSection section) {
        if (section.getType() == BrowseSection.TYPE_SETTINGS_GRID && getContext() != null) {
            MobileSettingsActivity.start(getContext(), false);
            return;
        }
        selectSection(mSectionAdapter.indexOf(section), true);
    }

    @Override
    public void onResume() {
        super.onResume();
        // Back from the player (or a cancelled Shorts open): the grid must be visible again.
        if (!mOpenShortsOnLoad) {
            showGrid(true);
        }
        if (mShelfAdapter != null) {
            mShelfAdapter.resync();
        }
        if (mPresenter != null) {
            mPresenter.onViewResumed();
        }
        retryIfErrorOnline();
        if (mSelectedSectionId == MediaGroup.TYPE_SUBSCRIPTIONS) {
            updateSubsHeader();
        }
    }

    @Override
    public void onPause() {
        super.onPause();
        if (mPresenter != null) {
            mPresenter.onViewPaused();
        }
    }

    @Override
    public void onDestroyView() {
        disposeSubsChannels();
        unregisterNetworkRetry();
        super.onDestroyView();
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        if (mPresenter != null) {
            mPresenter.onViewDestroyed();
        }
    }

    // ----- BrowseView -----

    @Override
    public void addSection(int index, BrowseSection section) {
        if (mSectionAdapter != null && section != null) {
            mSectionAdapter.add(index, section);
            // Auto-open a default section so the user lands on videos rather than an empty
            // Home — notably after sign-in, where the section list is rebuilt. Deferred via
            // post() so a presenter-driven selection during the same load wins.
                        if (mContentList != null) {
                mContentList.post(() -> {
                    applyPendingSection();
                    autoSelectDefaultSection();
                });
            }
        }
    }

    private void autoSelectDefaultSection() {
        if (mSectionSelected || mSectionAdapter == null || mSectionAdapter.getItemCount() == 0) {
            return;
        }
        selectSection(0, false);
    }

    @Override
    public void removeSection(BrowseSection section) {
        if (mSectionAdapter != null) {
            mSectionAdapter.remove(section);
        }
    }

    @Override
    public void removeAllSections() {
        if (mSectionAdapter != null) {
            mSectionAdapter.clear();
        }
        // Section list is being rebuilt — re-arm the default-section auto-open.
        mSectionSelected = false;
    }

    @Override
    public void selectSection(int index, boolean focusOnContent) {
        if (mSectionAdapter == null || index < 0 || index >= mSectionAdapter.getItemCount()) {
            return;
        }
        BrowseSection section = mSectionAdapter.getItem(index);
        mSectionSelected = true;
        mSectionAdapter.setSelected(section);
        scrollSectionChipIntoView(section, index);
        boolean alreadySelected = section.getId() == mSelectedSectionId;
        // The Shorts section holds only upright videos (#136).
        mShortsGrid = section.getId() == MediaGroup.TYPE_SHORTS;
        if (!mShortsGrid) {
            cancelShortsFeed();
        }
        if (alreadySelected && mContentList != null && mContentList.getAdapter() != null) {
            // Re-selecting the loaded section must not wipe its adapter (no new load follows).
            if (mContentList.getLayoutManager() != null) {
                mContentList.scrollToPosition(0);
            }
            return;
        }
        mSelectedSectionId = section.getId();
        updateSubsHeader();
        setupContentForType(section.getType());
        if (mPresenter != null) {
            mPresenter.onSectionFocused(section.getId());
        }
    }

    /**
     * Scroll the chip row just enough to show the selected chip. smoothScrollToPosition is
     * bounded by the row's real content, unlike scrollToPosition which pins the chip to the
     * left edge and can leave blank space at the right end. Hidden chips (Subscriptions, You,
     * Settings) are zero-sized and never scrolled to.
     */
    private void scrollSectionChipIntoView(BrowseSection section, int index) {
        if (mSectionList == null || section == null || index < 0
                || section.getType() == BrowseSection.TYPE_SETTINGS_GRID
                || SectionAdapter.isHiddenChip(section.getId())) {
            return;
        }
        mSectionList.post(() -> {
            if (mSectionList != null && mSectionAdapter != null
                    && index < mSectionAdapter.getItemCount()) {
                mSectionList.smoothScrollToPosition(index);
            }
        });
    }

    @Override
    public void updateSection(VideoGroup group) {
        if (group == null || mContentList == null) {
            return;
        }
        switch (group.getAction()) {
            case VideoGroup.ACTION_REPLACE:
                if (mShelfAdapter != null) mShelfAdapter.clear();
                if (mGridAdapter != null) mGridAdapter.clear();
                if (isSubsFeed()) {
                    mSubsAllVideos.clear();
                }
                hideEmptyMessage();
                // Local grids (Notifications, Playback queue, Blocked channels) deliver their whole
                // list as one REPLACE group, not clear-then-append.
                if (!group.isEmpty() && mGridAdapter != null) {
                    mRetryAttempt = 0;
                    if (isSubsFeed()) {
                        mSubsAllVideos.addAll(group.getVideos());
                        applySubsFilter();
                    } else {
                        mGridAdapter.setVideos(group.getVideos());
                    }
                } else if (group.isEmpty() && mSelectedSectionId == MediaGroup.TYPE_NOTIFICATIONS
                        && mEmptyContainer != null) {
                    if (mEmptyIcon != null) {
                        mEmptyIcon.setVisibility(View.GONE);
                    }
                    if (mEmptyTitle != null) {
                        mEmptyTitle.setVisibility(View.GONE);
                    }
                    mEmptyMessage.setText(R.string.yn_notifications_empty);
                    mEmptyButton.setVisibility(View.GONE);
                    mEmptyContainer.setVisibility(View.VISIBLE);
                }
                break;
            case VideoGroup.ACTION_REMOVE:
            case VideoGroup.ACTION_REMOVE_AUTHOR:
                if (mGridAdapter != null) mGridAdapter.remove(group.getVideos());
                if (mShelfAdapter != null) mShelfAdapter.removeVideos(group.getVideos());
                break;
            case VideoGroup.ACTION_SYNC:
                // Percent-watched refresh (e.g. back from the player): redraw the watched bars.
                if (mGridAdapter != null) mGridAdapter.sync(group.getVideos());
                if (mShelfAdapter != null) mShelfAdapter.syncVideos(group.getVideos());
                break;
            default: // ACTION_APPEND / ACTION_PREPEND
                if (group.isEmpty()) {
                    break;
                }
                hideEmptyMessage();
                mRetryAttempt = 0;
                if (mShelfAdapter != null) {
                    mShelfAdapter.appendGroup(group);
                } else if (mGridAdapter != null) {
                    // A continuation carries the full cumulative list, so replace.
                    if (isSubsFeed()) {
                        mSubsAllVideos.clear();
                        mSubsAllVideos.addAll(group.getVideos());
                        applySubsFilter();
                    } else {
                        mGridAdapter.setVideos(group.getVideos());
                    }
                }
                break;
        }
        // Remember the first Short so the next Shorts-tab tap can start it before this feed
        // finishes loading.
        if (mShortsGrid && mGridAdapter != null) {
            rememberShortsFirst(mGridAdapter.getFirst());
        }
        openShortsIfReady();
    }

    @Override
    public void updateSection(SettingsGroup group) {
        if (group == null || mContentList == null) {
            return;
        }
        hideEmptyMessage();
        mShelfAdapter = null;
        mGridAdapter = null;
        mSettingsAdapter = new SettingsItemAdapter(MobileSettingsRows.build(getActivity(), group.getItems()));
        mContentList.setLayoutManager(new LinearLayoutManager(getContext()));
        mContentList.setAdapter(mSettingsAdapter);
    }

    @Override
    public void clearSection(BrowseSection section) {
        if (mShelfAdapter != null) mShelfAdapter.clear();
        if (mGridAdapter != null) mGridAdapter.clear();
    }

    @Override
    public void selectSectionItem(int index) {
        // Touch UI: no D-pad selection to restore.
    }

    @Override
    public void selectSectionItem(Video item) {
        // Touch UI: no D-pad selection to restore.
    }

    @Override
    public void showError(ErrorFragmentData data) {
        cancelShortsFeed();
        if (mEmptyContainer == null) {
            return;
        }
        // CategoryEmptyError's message is a raw stack trace; say what's wrong when offline.
        boolean subscriptions = mSelectedSectionId == MediaGroup.TYPE_SUBSCRIPTIONS;
        boolean offline = data instanceof CategoryEmptyError && Utils.isOffline(getContext());
        boolean loadFailed = data instanceof CategoryEmptyError && ((CategoryEmptyError) data).hasError();
        boolean signInPrompt = subscriptions && !offline;
        if (offline) {
            mEmptyMessage.setText(R.string.mobile_net_offline);
        } else if (subscriptions) {
            mEmptyMessage.setText(R.string.yn_subs_sign_in_prompt);
        } else if (loadFailed) {
            mEmptyMessage.setText(R.string.mobile_load_error);
        } else {
            mEmptyMessage.setText(data != null ? data.getMessage() : "");
        }
        if (mEmptyIcon != null) {
            if (signInPrompt) {
                mEmptyIcon.setImageResource(R.drawable.ic_shorts_nav_subs);
                mEmptyIcon.setVisibility(View.VISIBLE);
            } else {
                mEmptyIcon.setVisibility(View.GONE);
            }
        }
        if (mEmptyTitle != null) {
            mEmptyTitle.setText(R.string.yn_subs_empty_title);
            mEmptyTitle.setVisibility(signInPrompt ? View.VISIBLE : View.GONE);
        }
        mErrorRetryable = offline || (data instanceof CategoryEmptyError && ((CategoryEmptyError) data).hasError());
        if (mErrorRetryable) {
            scheduleRetry();
        } else {
            clearRetrySchedule();
        }
        if ((offline || (loadFailed && !subscriptions && (data == null || data.getActionText() == null))) && mPresenter != null) {
            // Give the user a direct retry instead of only pull-to-refresh.
            mEmptyButton.setText(R.string.yn_all_subs_retry);
            mEmptyButton.setOnClickListener(v -> {
                hideEmptyMessage();
                mPresenter.refresh(false);
            });
            mEmptyButton.setVisibility(View.VISIBLE);
        } else if (data != null && data.getActionText() != null) {
            mEmptyButton.setText(subscriptions ? getString(R.string.yn_sign_in) : data.getActionText());
            mEmptyButton.setOnClickListener(v -> data.onAction());
            mEmptyButton.setVisibility(View.VISIBLE);
        } else {
            mEmptyButton.setVisibility(View.GONE);
        }
        mEmptyContainer.setVisibility(View.VISIBLE);
    }

    @Override
    public void showProgressBar(boolean show) {
        mProgressShowing = show;
        // While pull-to-refresh is active the SwipeRefreshLayout spinner stands in for
        // the centre bar; don't show both.
        updateProgressBar();
        if (!show) {
            stopSwipeRefresh();
        }
    }

    private void stopSwipeRefresh() {
        mSwipeRefreshing = false;
        if (mSwipeRefresh != null) {
            mSwipeRefresh.setRefreshing(false);
        }
    }

    @Override
    public boolean isProgressBarShowing() {
        return mProgressShowing;
    }

    @Override
    public void focusOnContent() {
        // Touch UI: no focus to move.
    }

    @Override
    public boolean isEmpty() {
        return (mGridAdapter == null || mGridAdapter.getItemCount() == 0)
                && (mShelfAdapter == null || mShelfAdapter.getItemCount() == 0)
                && (mSettingsAdapter == null || mSettingsAdapter.getItemCount() == 0);
    }

    @Override
    public void updateBadge() {
        if (getActivity() instanceof MobileBrowseActivity) {
            ((MobileBrowseActivity) getActivity()).refreshAccountIcon();
        }
    }

    // ----- helpers -----

    private void applyGridSpan() {
        // Shorts cards are narrow and tall, so fit more across (as "View all" does).
        mGridSpan = mShortsGrid
                ? Math.max(3, getResources().getInteger(R.integer.mobile_grid_span) * 3 / 2)
                : getResources().getInteger(R.integer.mobile_feed_span);
        mGridCardWidth = getResources().getDisplayMetrics().widthPixels / mGridSpan;
    }

    private void setupContentForType(int type) {
        hideEmptyMessage();
        mContentList.clearOnScrollListeners();
        if (type == BrowseSection.TYPE_ROW) {
            mShelfAdapter = new ShelfAdapter(mShelfCardWidth, mVideoClick, mVideoLongClick,
                    mShelfScrollEnd);
            if (mSelectedSectionId == MediaGroup.TYPE_HOME) {
                // Home shelves repeat the section name ("Beranda"/"Home") on every row; show it once.
                mShelfAdapter.setSectionTitle(getString(R.string.header_home));
            }
            mGridAdapter = null;
            mSettingsAdapter = null;
            mContentList.setLayoutManager(new LinearLayoutManager(getContext()));
            mContentList.setAdapter(mShelfAdapter);
        } else if (type == BrowseSection.TYPE_SETTINGS_GRID) {
            // The adapter is supplied separately via updateSection(SettingsGroup).
            mShelfAdapter = null;
            mGridAdapter = null;
        } else {
            applyGridSpan();
            mGridAdapter = new VideoCardAdapter(mGridCardWidth, mVideoClick, mVideoLongClick);
            if (mShortsGrid) {
                mGridAdapter.setAdaptiveStyles(true);
                mGridAdapter.setVerticalShorts(true);
            }
            mShelfAdapter = null;
            mSettingsAdapter = null;
            mContentList.setLayoutManager(new GridLayoutManager(getContext(), mGridSpan));
            mContentList.setAdapter(mGridAdapter);
            mContentList.addOnScrollListener(mGridScrollListener);
        }
    }

    // Hosting activity declares configChanges="orientation|..." so it is NOT recreated on
    // rotation; re-read the grid span (values-sw600dp-land widens it) and resize cards.
    @Override
    public void onConfigurationChanged(@NonNull Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        applyGridSpan();
        if (mContentList != null && mContentList.getLayoutManager() instanceof GridLayoutManager) {
            ((GridLayoutManager) mContentList.getLayoutManager()).setSpanCount(mGridSpan);
        }
        if (mGridAdapter != null) {
            mGridAdapter.setCardWidth(mGridCardWidth);
        }
        mShelfCardWidth = getResources().getDisplayMetrics().widthPixels
                * getResources().getInteger(R.integer.mobile_shelf_card_percent) / 100;
        if (mShelfAdapter != null) {
            mShelfAdapter.setCardWidth(mShelfCardWidth);
        }
    }

    private final VideoCardAdapter.OnVideoAction mVideoClick = this::openVideo;

    private final VideoCardAdapter.OnVideoAction mVideoLongClick = video -> {
        if (mPresenter != null) {
            mPresenter.onVideoItemLongClicked(video);
        }
    };

    private final ShelfAdapter.OnShelfScrollEnd mShelfScrollEnd = last -> {
        if (mPresenter != null && last != null) {
            mPresenter.onScrollEnd(last);
        }
    };

    private final RecyclerView.OnScrollListener mGridScrollListener = new RecyclerView.OnScrollListener() {
        @Override
        public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
            if (dy <= 0 || mProgressShowing || mGridAdapter == null) {
                return;
            }
            RecyclerView.LayoutManager lm = recyclerView.getLayoutManager();
            if (!(lm instanceof GridLayoutManager)) {
                return;
            }
            int lastVisible = ((GridLayoutManager) lm).findLastVisibleItemPosition();
            if (lastVisible >= mGridAdapter.getItemCount() - 4) {
                Video last = mGridAdapter.getLast();
                if (last != null && mPresenter != null) {
                    mPresenter.onScrollEnd(last);
                }
            }
        }
    };

    private void hideEmptyMessage() {
        mErrorRetryable = false;
        clearRetrySchedule();
        if (mEmptyContainer != null) {
            mEmptyContainer.setVisibility(View.GONE);
        }
    }

    @android.annotation.TargetApi(Build.VERSION_CODES.LOLLIPOP)
    private void registerNetworkRetry() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP) {
            return;
        }
        Context context = getContext();
        if (context == null) {
            return;
        }
        ConnectivityManager cm = (ConnectivityManager) context.getApplicationContext()
                .getSystemService(Context.CONNECTIVITY_SERVICE);
        if (cm == null) {
            return;
        }
        mNetworkCallback = new ConnectivityManager.NetworkCallback() {
            @Override
            public void onAvailable(@NonNull Network network) {
                postRetryIfErrorOnline();
            }

            @Override
            public void onCapabilitiesChanged(@NonNull Network network, @NonNull NetworkCapabilities caps) {
                if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
                    postRetryIfErrorOnline();
                }
            }
        };
        try {
            NetworkRequest request = new NetworkRequest.Builder()
                    .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).build();
            cm.registerNetworkCallback(request, mNetworkCallback);
        } catch (RuntimeException e) {
            mNetworkCallback = null;
        }
    }

    @android.annotation.TargetApi(Build.VERSION_CODES.LOLLIPOP)
    private void unregisterNetworkRetry() {
        clearRetrySchedule();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP
                && mNetworkCallback != null && getContext() != null) {
            ConnectivityManager cm = (ConnectivityManager) getContext().getApplicationContext()
                    .getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm != null) {
                try {
                    cm.unregisterNetworkCallback(mNetworkCallback);
                } catch (RuntimeException ignored) {
                }
            }
        }
        mNetworkCallback = null;
    }

    private void postRetryIfErrorOnline() {
        if (mContentList != null) {
            mContentList.post(this::retryIfErrorOnline);
        }
    }

    private void retryIfErrorOnline() {
        if (mEmptyContainer == null || mEmptyContainer.getVisibility() != View.VISIBLE
                || !mErrorRetryable || mPresenter == null || getContext() == null
                || mProgressShowing || Utils.isOffline(getContext())) {
            return;
        }
        hideEmptyMessage();
        mPresenter.refresh(false);
    }

    private void scheduleRetry() {
        if (mContentList == null || getContext() == null || Utils.isOffline(getContext())) {
            return;
        }
        long delay = Math.min(RETRY_MAX_MS, RETRY_MIN_MS << Math.min(mRetryAttempt, 5));
        mRetryAttempt++;
        mContentList.removeCallbacks(mRetryRunnable);
        mContentList.postDelayed(mRetryRunnable, delay);
    }

    private void clearRetrySchedule() {
        if (mContentList != null) {
            mContentList.removeCallbacks(mRetryRunnable);
        }
    }

    // ----- Subscriptions tab header -----

    private boolean isSubsFeed() {
        return mSelectedSectionId == MediaGroup.TYPE_SUBSCRIPTIONS
                && mGridAdapter != null && mShelfAdapter == null;
    }

    private void updateSubsHeader() {
        if (mSubsHeader == null) {
            return;
        }
        boolean subscriptions = mSelectedSectionId == MediaGroup.TYPE_SUBSCRIPTIONS;
        boolean signedIn = isSignedIn();
        mSubsHeader.setVisibility(subscriptions && signedIn ? View.VISIBLE : View.GONE);
        if (!subscriptions || !signedIn) {
            disposeSubsChannels();
            mSubsChannelsLoaded = false;
            mSubsChannelsAccountKey = null;
            if (mSubsChannelAdapter != null) {
                mSubsChannelAdapter.setChannels(null);
            }
            return;
        }
        loadSubsChannels(false);
    }

    private void loadSubsChannels(boolean force) {
        if (mSubsHeader == null || getContext() == null) {
            return;
        }
        String accountKey = currentAccountKey();
        if (accountKey == null) {
            return;
        }
        if (!force && mSubsChannelsLoaded && TextUtils.equals(accountKey, mSubsChannelsAccountKey)) {
            return;
        }
        if (mSubsChannelsLoading && !force) {
            return;
        }
        disposeSubsChannels();
        if (!TextUtils.equals(accountKey, mSubsChannelsAccountKey) && mSubsChannelAdapter != null) {
            mSubsChannelAdapter.setChannels(null);
        }
        mSubsChannelsLoading = true;
        mSubsChannelsLoaded = false;
        try {
            mSubsChannelsAction = YouTubeServiceManager.instance()
                    .getContentService()
                    .getSubscribedChannelsObserve()
                    .subscribe(this::onSubsChannelsLoaded, this::onSubsChannelsError);
        } catch (RuntimeException e) {
            onSubsChannelsError(e);
        }
    }

    private void onSubsChannelsLoaded(MediaGroup group) {
        mSubsChannelsLoading = false;
        if (getContext() == null || mSubsChannelAdapter == null) {
            return;
        }
        List<Video> channels = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        if (group != null && group.getMediaItems() != null) {
            for (MediaItem item : group.getMediaItems()) {
                if (item == null || TextUtils.isEmpty(item.getChannelId())) {
                    continue;
                }
                String channelId = item.getChannelId();
                if (!channelId.startsWith("UC") || !seen.add(channelId)) {
                    continue;
                }
                Video channel = Video.from(item);
                if (TextUtils.isEmpty(channel.getCardImageUrl()) && !TextUtils.isEmpty(channel.title)) {
                    // Still show the name even when a channel has no avatar.
                }
                channels.add(channel);
            }
        }
        mSubsChannelsLoaded = true;
        mSubsChannelsAccountKey = currentAccountKey();
        mSubsChannelAdapter.setChannels(channels);
    }

    private void onSubsChannelsError(Throwable error) {
        mSubsChannelsLoading = false;
        mSubsChannelsLoaded = true;
        mSubsChannelsAccountKey = currentAccountKey();
        if (mSubsChannelAdapter != null) {
            mSubsChannelAdapter.setChannels(null);
        }
    }

    private void disposeSubsChannels() {
        if (mSubsChannelsAction != null && !mSubsChannelsAction.isDisposed()) {
            mSubsChannelsAction.dispose();
        }
        mSubsChannelsAction = null;
        mSubsChannelsLoading = false;
    }

    private void openSubsChannel(Video channel) {
        if (channel == null || TextUtils.isEmpty(channel.channelId) || getContext() == null) {
            return;
        }
        ChannelPresenter.instance(getContext()).openChannel(channel.channelId);
    }

    private void buildSubsChips() {
        if (mSubsChipRow == null || getContext() == null) {
            return;
        }
        mSubsChipRow.removeAllViews();
        mSubsChipViews.clear();
        for (int filter : SubscriptionsFeedFilter.FILTERS) {
            TextView chip = new TextView(getContext());
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, dp(32));
            params.setMarginEnd(dp(8));
            chip.setLayoutParams(params);
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(dp(12), 0, dp(12), 0);
            chip.setSingleLine(true);
            chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            chip.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            chip.setText(chipLabelRes(filter));
            chip.setClickable(true);
            chip.setFocusable(true);
            chip.setOnClickListener(v -> selectSubsFilter(filter));
            mSubsChipRow.addView(chip);
            mSubsChipViews.add(chip);
        }
        updateSubsChips();
    }

    private void selectSubsFilter(int filter) {
        mSubsFilter = filter;
        updateSubsChips();
        if (isSubsFeed()) {
            applySubsFilter();
        }
    }

    private void updateSubsChips() {
        for (int i = 0; i < mSubsChipViews.size(); i++) {
            TextView chip = mSubsChipViews.get(i);
            boolean selected = SubscriptionsFeedFilter.FILTERS[i] == mSubsFilter;
            chip.setBackgroundResource(selected
                    ? R.drawable.bg_yn_chip_selected : R.drawable.bg_yn_chip);
            chip.setTextColor(ContextCompat.getColor(getContext(), selected
                    ? R.color.yn_chip_selected_text : R.color.mobile_text_primary));
        }
    }

    private int chipLabelRes(int filter) {
        switch (filter) {
            case SubscriptionsFeedFilter.TODAY:
                return R.string.yn_subs_filter_today;
            case SubscriptionsFeedFilter.VIDEOS:
                return R.string.yn_subs_filter_videos;
            case SubscriptionsFeedFilter.SHORTS:
                return R.string.yn_subs_filter_shorts;
            case SubscriptionsFeedFilter.LIVE:
                return R.string.yn_subs_filter_live;
            case SubscriptionsFeedFilter.PODCAST:
                return R.string.yn_subs_filter_podcast;
            case SubscriptionsFeedFilter.ALL:
            default:
                return R.string.yn_subs_filter_all;
        }
    }

    private void applySubsFilter() {
        if (mGridAdapter == null) {
            return;
        }
        List<Video> filtered = SubscriptionsFeedFilter.apply(mSubsAllVideos, mSubsFilter);
        mGridAdapter.setVideos(filtered);
        if (filtered.isEmpty() && mSubsFilter != SubscriptionsFeedFilter.ALL && !mSubsAllVideos.isEmpty()) {
            mEmptyMessage.setText(R.string.yn_subs_filter_empty);
            if (mEmptyIcon != null) {
                mEmptyIcon.setVisibility(View.GONE);
            }
            if (mEmptyTitle != null) {
                mEmptyTitle.setVisibility(View.GONE);
            }
            mEmptyButton.setVisibility(View.GONE);
            mEmptyContainer.setVisibility(View.VISIBLE);
        } else if (!filtered.isEmpty()) {
            hideEmptyMessage();
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private static boolean isSignedIn() {
        try {
            return YouTubeServiceManager.instance().getSignInService() != null
                    && YouTubeServiceManager.instance().getSignInService().isSigned();
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static String currentAccountKey() {
        try {
            Account account = YouTubeServiceManager.instance().getSignInService().getSelectedAccount();
            return account != null ? account.getId() + ":" + account.getName() : null;
        } catch (RuntimeException e) {
            return null;
        }
    }
}
