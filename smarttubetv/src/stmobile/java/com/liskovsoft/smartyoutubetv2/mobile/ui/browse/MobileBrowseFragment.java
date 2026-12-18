package com.liskovsoft.smartyoutubetv2.mobile.ui.browse;

import android.content.res.Configuration;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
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

import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.BrowseSection;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.SettingsGroup;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.VideoGroup;
import com.liskovsoft.smartyoutubetv2.common.app.models.errors.CategoryEmptyError;
import com.liskovsoft.smartyoutubetv2.common.app.models.errors.ErrorFragmentData;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.BrowsePresenter;
import com.liskovsoft.smartyoutubetv2.common.app.views.BrowseView;
import com.liskovsoft.smartyoutubetv2.common.utils.Utils;
import com.liskovsoft.smartyoutubetv2.tv.R;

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
    private View mEmptyContainer;
    private Button mEmptyButton;
    private SectionAdapter mSectionAdapter;
    private VideoCardAdapter mGridAdapter;
    private ShelfAdapter mShelfAdapter;
    private SettingsItemAdapter mSettingsAdapter;
    private boolean mProgressShowing;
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
    /** Section the shell wants shown; applied as soon as the section list is ready. */
    private int mPendingSectionId = -1;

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
        mEmptyContainer = view.findViewById(R.id.empty_container);
        mEmptyButton = view.findViewById(R.id.empty_button);

        int screenWidth = getResources().getDisplayMetrics().widthPixels;
        mGridSpan = getResources().getInteger(R.integer.mobile_feed_span);
        mGridCardWidth = screenWidth / mGridSpan;
        mShelfCardWidth = screenWidth * getResources().getInteger(R.integer.mobile_shelf_card_percent) / 100;

        mSectionAdapter = new SectionAdapter(this::onSectionPicked);
        mSectionList.setLayoutManager(new LinearLayoutManager(getContext(), LinearLayoutManager.HORIZONTAL, false));
        mSectionList.setAdapter(mSectionAdapter);

        mSwipeRefresh.setColorSchemeResources(R.color.brand_accent);
        mSwipeRefresh.setProgressBackgroundColorSchemeResource(R.color.mobile_surface);
        mSwipeRefresh.setOnRefreshListener(() -> {
            if (mPresenter == null || mSettingsAdapter != null) {
                stopSwipeRefresh();
                return;
            }
            mSwipeRefreshing = true;
            mPresenter.refresh(false);
        });

        mPresenter = BrowsePresenter.instance(getContext());
        mPresenter.setView(this);
        mPresenter.onViewInitialized();
    }

    /** Hide the category chip row (Shorts, Subscriptions and subpages). */
    public void setChipsVisible(boolean visible) {
        if (mSectionList != null) {
            mSectionList.setVisibility(visible ? View.VISIBLE : View.GONE);
        }
    }

    /**
     * Shorts tab: load the Shorts section and open the full-screen Shorts player on its
     * first Short. If the grid is already loaded, open it right away; otherwise the open
     * happens when the section's first video arrives in {@link #updateSection(VideoGroup)}.
     */
    public void openShortsFeed() {
        mOpenShortsOnLoad = true;
        showSection(MediaGroup.TYPE_SHORTS);
        openShortsIfReady();
    }

    /** Cancel a pending Shorts-tab auto-open (the user picked another tab or action). */
    public void cancelShortsFeed() {
        mOpenShortsOnLoad = false;
    }

    private void openShortsIfReady() {
        if (!mOpenShortsOnLoad || !mShortsGrid || mGridAdapter == null || mPresenter == null) {
            return;
        }
        if (!isAdded() || isHidden() || getActivity() == null || getActivity().isFinishing()) {
            return;
        }
        Video first = mGridAdapter.getFirst();
        if (first == null) {
            return;
        }
        mOpenShortsOnLoad = false;
        openVideo(first);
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
        if (mShelfAdapter != null) {
            mShelfAdapter.resync();
        }
        if (mPresenter != null) {
            mPresenter.onViewResumed();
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
            if (!mSectionSelected && mContentList != null) {
                mContentList.post(this::autoSelectDefaultSection);
            }
            applyPendingSection();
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
        if (mSectionList != null) {
            mSectionList.scrollToPosition(index);
        }
        boolean alreadySelected = section.getId() == mSelectedSectionId;
        // The Shorts section holds only upright videos (#136).
        mShortsGrid = section.getId() == MediaGroup.TYPE_SHORTS;
        if (!mShortsGrid) {
            mOpenShortsOnLoad = false;
        }
        if (alreadySelected && mContentList != null && mContentList.getAdapter() != null) {
            // Re-selecting the loaded section must not wipe its adapter (no new load follows).
            if (mContentList.getLayoutManager() != null) {
                mContentList.scrollToPosition(0);
            }
            return;
        }
        mSelectedSectionId = section.getId();
        setupContentForType(section.getType());
        if (mPresenter != null) {
            mPresenter.onSectionFocused(section.getId());
        }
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
                hideEmptyMessage();
                // Local grids (Notifications, Playback queue, Blocked channels) deliver their whole
                // list as one REPLACE group, not clear-then-append.
                if (!group.isEmpty() && mGridAdapter != null) {
                    mGridAdapter.setVideos(group.getVideos());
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
                if (mShelfAdapter != null) {
                    mShelfAdapter.appendGroup(group);
                } else if (mGridAdapter != null) {
                    // A continuation carries the full cumulative list, so replace.
                    mGridAdapter.setVideos(group.getVideos());
                }
                break;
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
        mOpenShortsOnLoad = false;
        if (mEmptyContainer == null) {
            return;
        }
        // CategoryEmptyError's message is a raw stack trace; say what's wrong when offline.
        boolean subscriptions = mSelectedSectionId == MediaGroup.TYPE_SUBSCRIPTIONS;
        if (data instanceof CategoryEmptyError && Utils.isOffline(getContext())) {
            mEmptyMessage.setText(R.string.mobile_net_offline);
        } else if (subscriptions) {
            // YouTube-style signed-out Subscriptions prompt instead of upstream's Library text.
            mEmptyMessage.setText(R.string.yn_subs_sign_in_prompt);
        } else {
            mEmptyMessage.setText(data != null ? data.getMessage() : "");
        }
        if (data != null && data.getActionText() != null) {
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
        if (mProgressBar != null) {
            mProgressBar.setVisibility(show && !mSwipeRefreshing ? View.VISIBLE : View.GONE);
        }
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
            mShelfAdapter.setOnViewAll(group -> MobileRowActivity.start(getContext(), group));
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

    private void showEmptyMessage(String message) {
        if (mEmptyContainer == null) {
            return;
        }
        mEmptyMessage.setText(message);
        mEmptyButton.setVisibility(View.GONE);
        mEmptyContainer.setVisibility(View.VISIBLE);
    }

    private void hideEmptyMessage() {
        if (mEmptyContainer != null) {
            mEmptyContainer.setVisibility(View.GONE);
        }
    }
}
