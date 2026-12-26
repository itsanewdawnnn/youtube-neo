package com.youtubeneo.app.mobile.ui.subscriptions;

import android.os.Bundle;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.youtubeneo.mediaserviceinterfaces.ServiceManager;
import com.youtubeneo.mediaserviceinterfaces.data.MediaGroup;
import com.youtubeneo.mediaserviceinterfaces.data.MediaItem;
import com.youtubeneo.mediaserviceinterfaces.oauth.Account;
import com.youtubeneo.app.common.app.presenters.ChannelPresenter;
import com.youtubeneo.app.common.app.presenters.YTSignInPresenter;
import com.youtubeneo.app.mobile.ui.base.MobileActivity;
import com.youtubeneo.app.tv.R;
import com.youtubeneo.youtubeapi.service.YouTubeServiceManager;

import java.util.ArrayList;
import java.util.List;

import io.reactivex.disposables.Disposable;

/**
 * "All subscriptions" screen: every channel the signed-in account follows, with local search,
 * and a tap that opens the channel page. The channel list comes from
 * {@code getSubscribedChannelsGuide()}, which reads the TV subscriptions tabs (same session as
 * the subscriptions feed) and decodes each channel id from the tab browse params; the web
 * guide remains a fallback.
 */
public class MobileSubscriptionsActivity extends MobileActivity {
    private RecyclerView mList;
    private SwipeRefreshLayout mSwipeRefresh;
    private SubscriptionAdapter mAdapter;
    private EditText mSearch;
    private View mSearchContainer;
    private View mSearchClear;
    private ProgressBar mProgress;
    private View mEmptyContainer;
    private TextView mEmptyMessage;
    private Button mEmptyButton;

    private final List<SubscriptionsListPolicy.Channel> mAllChannels = new ArrayList<>();
    private Disposable mLoadAction;
    private boolean mLoading;
    private boolean mLoaded;
    /** Account the loaded list belongs to, so switching accounts reloads instead of showing stale data. */
    private String mLoadedAccountKey;
    /** Account the in-flight request was started for, so its result can be discarded if it changed. */
    private String mLoadingAccountKey;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.mobile_subscriptions_activity);

        findViewById(R.id.btn_back).setOnClickListener(v -> finish());
        mSwipeRefresh = findViewById(R.id.subs_swipe);
        mSwipeRefresh.setColorSchemeResources(R.color.yn_accent);
        mSwipeRefresh.setOnRefreshListener(this::refreshChannels);
        mList = findViewById(R.id.subs_list);
        mSearchContainer = findViewById(R.id.subs_search_container);
        mSearch = findViewById(R.id.subs_search);
        mSearchClear = findViewById(R.id.subs_search_clear);
        mProgress = findViewById(R.id.subs_progress);
        mEmptyContainer = findViewById(R.id.subs_empty_container);
        mEmptyMessage = findViewById(R.id.subs_empty_message);
        mEmptyButton = findViewById(R.id.subs_empty_button);

        mAdapter = new SubscriptionAdapter(this::openChannel);
        mList.setLayoutManager(new LinearLayoutManager(this));
        mList.setAdapter(mAdapter);

        mSearchClear.setOnClickListener(v -> {
            mSearch.setText("");
            mSearch.requestFocus();
        });
        mSearch.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}

            @Override
            public void afterTextChanged(Editable s) {
                mSearchClear.setVisibility(TextUtils.isEmpty(s) ? View.GONE : View.VISIBLE);
                applyFilter();
            }
        });

        // UI only: the load starts in onResume via loadChannels().
        showLoading();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!isSignedIn()) {
            showSignedOut();
            return;
        }
        String accountKey = currentAccountKey();
        if (mLoaded && !TextUtils.equals(accountKey, mLoadedAccountKey)) {
            // Account switched while this screen was covered by Settings/account picker.
            mLoaded = false;
            mAllChannels.clear();
            mAdapter.setChannels(null);
            if (!TextUtils.isEmpty(mSearch.getText())) {
                mSearch.setText("");
            }
        }
        if (!mLoaded && !mLoading) {
            loadChannels();
        }
    }

    /** Pull-to-refresh: keep the current rows visible and reload in the background. */
    private void refreshChannels() {
        if (!isSignedIn()) {
            mSwipeRefresh.setRefreshing(false);
            showSignedOut();
            return;
        }
        if (mLoading) {
            return; // an initial load or another refresh is already running
        }
        loadChannels(true);
    }

    private void loadChannels() {
        loadChannels(false);
    }

    private void loadChannels(boolean fromSwipe) {
        if (!isSignedIn()) {
            mSwipeRefresh.setRefreshing(false);
            showSignedOut();
            return;
        }
        disposeLoad();
        mLoading = true;
        mLoaded = false;
        mLoadingAccountKey = currentAccountKey();
        if (fromSwipe && !mAllChannels.isEmpty()) {
            mEmptyContainer.setVisibility(View.GONE);
            mEmptyButton.setVisibility(View.GONE);
            mSwipeRefresh.setRefreshing(true);
        } else {
            showLoading();
        }
        mLoadAction = YouTubeServiceManager.instance()
                .getContentService()
                .getSubscribedChannelsGuideObserve()
                .subscribe(this::onChannelsLoaded, this::onLoadError);
    }

    private void onChannelsLoaded(MediaGroup group) {
        mLoading = false;
        mSwipeRefresh.setRefreshing(false);
        if (!isSignedIn()) {
            showSignedOut();
            return;
        }
        if (!TextUtils.equals(mLoadingAccountKey, currentAccountKey())) {
            // The account changed while this request was in flight: discard its rows and load
            // the list of the account that is selected now.
            mLoaded = false;
            mLoadingAccountKey = null;
            loadChannels();
            return;
        }
        mLoaded = true;
        mLoadedAccountKey = mLoadingAccountKey;
        List<SubscriptionsListPolicy.Channel> parsed = new ArrayList<>();
        if (group != null && group.getMediaItems() != null) {
            for (MediaItem item : group.getMediaItems()) {
                if (item == null || TextUtils.isEmpty(item.getChannelId())) {
                    continue;
                }
                CharSequence second = item.getSecondTitle();
                parsed.add(new SubscriptionsListPolicy.Channel(
                        item.getChannelId(),
                        item.getTitle(),
                        second != null ? second.toString() : null,
                        item.getCardImageUrl()));
            }
        }
        mAllChannels.clear();
        mAllChannels.addAll(SubscriptionsListPolicy.uniqueById(parsed));
        if (mAllChannels.isEmpty()) {
            mAdapter.setChannels(null);
            showEmpty(R.string.yn_all_subs_empty, false, R.string.yn_all_subs_retry,
                    true, this::loadChannels);
            return;
        }
        applyFilter();
    }

    private void onLoadError(Throwable error) {
        mLoading = false;
        mSwipeRefresh.setRefreshing(false);
        if (!isSignedIn()) {
            showSignedOut();
            return;
        }
        if (!TextUtils.equals(mLoadingAccountKey, currentAccountKey())) {
            mLoaded = false;
            mLoadingAccountKey = null;
            loadChannels();
            return;
        }
        mLoaded = true;
        mLoadedAccountKey = mLoadingAccountKey;
        mAllChannels.clear();
        mAdapter.setChannels(null);
        showEmpty(R.string.yn_all_subs_error, false, R.string.yn_all_subs_retry, true,
                this::loadChannels);
    }

    private void applyFilter() {
        if (mAllChannels.isEmpty()) {
            return;
        }
        String query = mSearch.getText() != null ? mSearch.getText().toString() : "";
        List<SubscriptionsListPolicy.Channel> filtered =
                SubscriptionsListPolicy.filter(mAllChannels, query);
        if (filtered.isEmpty()) {
            mAdapter.setChannels(filtered);
            showEmpty(R.string.yn_all_subs_no_results, true, 0, false, null);
            return;
        }
        mAdapter.setChannels(filtered);
        showContent();
    }

    private void openChannel(SubscriptionsListPolicy.Channel channel) {
        if (channel == null || TextUtils.isEmpty(channel.channelId)) {
            return;
        }
        ChannelPresenter.instance(this).openChannel(channel.channelId);
    }

    private void showLoading() {
        mSwipeRefresh.setRefreshing(false);
        mProgress.setVisibility(View.VISIBLE);
        mList.setVisibility(View.INVISIBLE);
        mEmptyContainer.setVisibility(View.GONE);
        mSearchContainer.setVisibility(View.GONE);
        mEmptyButton.setVisibility(View.GONE);
    }

    private void showContent() {
        mProgress.setVisibility(View.GONE);
        mEmptyContainer.setVisibility(View.GONE);
        mList.setVisibility(View.VISIBLE);
        mSearchContainer.setVisibility(View.VISIBLE);
        mEmptyButton.setVisibility(View.GONE);
    }

    private void showSignedOut() {
        disposeLoad();
        mLoading = false;
        mLoaded = false;
        mLoadedAccountKey = null;
        mLoadingAccountKey = null;
        mSwipeRefresh.setRefreshing(false);
        mAllChannels.clear();
        mAdapter.setChannels(null);
        showEmpty(R.string.yn_all_subs_sign_in_prompt, false, R.string.yn_sign_in, true,
                () -> YTSignInPresenter.instance(this).start());
    }

    private void showEmpty(int messageRes, boolean keepSearch, int buttonTextRes,
                           boolean showButton, @Nullable Runnable action) {
        mProgress.setVisibility(View.GONE);
        mList.setVisibility(View.GONE);
        mEmptyContainer.setVisibility(View.VISIBLE);
        mSearchContainer.setVisibility(keepSearch ? View.VISIBLE : View.GONE);
        mEmptyMessage.setText(messageRes);
        if (showButton && action != null) {
            mEmptyButton.setText(buttonTextRes);
            mEmptyButton.setOnClickListener(v -> action.run());
            mEmptyButton.setVisibility(View.VISIBLE);
        } else {
            mEmptyButton.setVisibility(View.GONE);
        }
    }

    private static boolean isSignedIn() {
        ServiceManager service = YouTubeServiceManager.instance();
        return service.getSignInService() != null && service.getSignInService().isSigned();
    }

    /** Stable key for the selected account (id + name), or null when signed out. */
    private static String currentAccountKey() {
        try {
            Account account = YouTubeServiceManager.instance().getSignInService().getSelectedAccount();
            if (account == null) {
                return null;
            }
            return account.getId() + ":" + account.getName();
        } catch (RuntimeException e) {
            return null;
        }
    }

    private void disposeLoad() {
        if (mLoadAction != null && !mLoadAction.isDisposed()) {
            mLoadAction.dispose();
        }
        mLoadAction = null;
    }

    @Override
    protected void onDestroy() {
        disposeLoad();
        super.onDestroy();
    }
}
