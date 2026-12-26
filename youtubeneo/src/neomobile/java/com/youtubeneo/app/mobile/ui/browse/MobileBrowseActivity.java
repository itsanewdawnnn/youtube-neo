package com.youtubeneo.app.mobile.ui.browse;

import android.Manifest;
import android.app.AlertDialog;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.bumptech.glide.signature.ObjectKey;
import com.youtubeneo.googlecommon.common.helpers.YouTubeHelper;
import com.youtubeneo.mediaserviceinterfaces.ServiceManager;
import com.youtubeneo.mediaserviceinterfaces.data.MediaGroup;
import com.youtubeneo.mediaserviceinterfaces.oauth.Account;
import com.youtubeneo.app.common.app.presenters.SearchPresenter;
import com.youtubeneo.app.common.misc.MediaServiceManager;
import com.youtubeneo.app.mobile.cast.CastController;
import com.youtubeneo.app.mobile.cast.CastPicker;
import com.youtubeneo.app.mobile.notifications.NotificationPollWorker;
import com.youtubeneo.app.mobile.stats.StatsDialogs;
import com.youtubeneo.app.mobile.ui.account.MobileProfileActivity;
import com.youtubeneo.app.mobile.ui.base.MobileActivity;
import com.youtubeneo.app.mobile.ui.prefs.MobileNotificationPrefs;
import com.youtubeneo.app.mobile.ui.signin.SignInReturnController;
import com.youtubeneo.app.mobile.ui.you.YouTabFragment;
import com.youtubeneo.app.mobile.update.LaunchUpdateNotices;
import com.youtubeneo.app.tv.R;
import com.youtubeneo.youtubeapi.service.YouTubeServiceManager;

public class MobileBrowseActivity extends MobileActivity {
    private static final int REQ_POST_NOTIFICATIONS = 1001;
    /** Re-ask for a revoked notification permission at most once per process, not on every screen. */
    private static boolean sPermissionRechecked;
    /** Next launch dialog, held while the system notification-permission dialog is up. */
    @Nullable
    private Runnable mAfterPermission;

    // Values are the indexes in mTabIds/mTabIconIds/mTabLabelIds (0..3).
    public static final int TAB_HOME = 0;
    public static final int TAB_SHORTS = 1;
    public static final int TAB_SUBSCRIPTIONS = 2;
    public static final int TAB_YOU = 3;

    private static final String TAG_BROWSE = "yn_browse";
    private static final String TAG_YOU = "yn_you";
    private static final String STATE_TAB = "yn_tab";
    private static final String STATE_SUBPAGE = "yn_subpage";
    private static final String STATE_SUBPAGE_TITLE = "yn_subpage_title";
    private static final String STATE_SUBPAGE_PARENT = "yn_subpage_parent";
    private static final String STATE_SUBPAGE_SECTION = "yn_subpage_section";

    /** One-shot navigation request from the player's bottom nav; consumed in onResume. */
    private static final class PendingNav {
        final int tab;

        PendingNav(int tab) {
            this.tab = tab;
        }
    }

    // Single volatile reference, so a multi-part request is read and cleared as one unit.
    private static volatile PendingNav sPendingNav;

    private MobileBrowseFragment mBrowseFragment;
    private YouTabFragment mYouFragment;
    private View mTopBar;
    private View mTopBarBack;
    private View mTopBarBrand;
    private View mAccountPill;
    private TextView mTopBarTitle;
    private View mBtnSearch;
    private View mBtnNotifications;
    private View mBtnCast;
    private View mBtnSettings;
    private boolean mYouIconIsAvatar;
    private final MediaServiceManager.AccountChangeListener mAccountListener = account -> {
        if (!isFinishing() && !isDestroyed()) {
            runOnUiThread(this::refreshAccountIcon);
        }
    };
    private OnBackPressedCallback mBackCallback;
    private int mNavSelectedIndex = TAB_HOME;
    private int mCurrentTab = TAB_HOME;
    private boolean mSubpage;
    @Nullable
    private String mSubpageTitle;
    private int mSubpageParentTab = TAB_HOME;
    private int mSubpageSectionId = -1;
    private final int[] mTabIds = {
            R.id.yn_tab_home, R.id.yn_tab_shorts,
            R.id.yn_tab_subscriptions, R.id.yn_tab_you};
    private final int[] mTabIconIds = {
            R.id.yn_tab_home_icon, R.id.yn_tab_shorts_icon,
            R.id.yn_tab_subs_icon, R.id.yn_tab_you_icon};
    private final int[] mTabLabelIds = {
            R.id.yn_tab_home_label, R.id.yn_tab_shorts_label,
            R.id.yn_tab_subs_label, R.id.yn_tab_you_label};

    @Override
    protected boolean hostsMiniPlayer() {
        return true;
    }

    /** Host the mini-player between the content and the bottom navigation. */
    @Override
    protected ViewGroup miniPlayerHost() {
        return findViewById(R.id.yn_mini_player_host);
    }

    /** Called by the player's bottom nav before it closes: select a shell tab on resume. */
    public static void requestTab(int tab) {
        sPendingNav = new PendingNav(tab);
    }

    public static boolean hasPendingTabRequest() {
        return sPendingNav != null;
    }

    public static void clearPendingTabRequest() {
        sPendingNav = null;
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.mobile_browse_activity);

        if (savedInstanceState != null) {
            mCurrentTab = savedInstanceState.getInt(STATE_TAB, TAB_HOME);
            mSubpage = savedInstanceState.getBoolean(STATE_SUBPAGE, false);
            mSubpageTitle = savedInstanceState.getString(STATE_SUBPAGE_TITLE);
            mSubpageParentTab = savedInstanceState.getInt(STATE_SUBPAGE_PARENT, TAB_HOME);
            mSubpageSectionId = savedInstanceState.getInt(STATE_SUBPAGE_SECTION, -1);
        } else if (sPendingNav != null) {
            mCurrentTab = sPendingNav.tab;
            sPendingNav = null;
        }

        // Predictive back (Android 13+): route system Back through the AndroidX dispatcher so the
        // tab/subpage pop is the same whether Back arrives from the gesture or the button.
        mBackCallback = new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                handleBack();
            }
        };
        getOnBackPressedDispatcher().addCallback(this, mBackCallback);

        bindShell();
        setupTabs();
        MediaServiceManager.instance().addAccountListener(mAccountListener);

        FragmentManager fm = getSupportFragmentManager();
        Fragment browse = fm.findFragmentByTag(TAG_BROWSE);
        if (browse instanceof MobileBrowseFragment) {
            mBrowseFragment = (MobileBrowseFragment) browse;
        } else {
            mBrowseFragment = new MobileBrowseFragment();
            fm.beginTransaction().add(R.id.mobile_browse_root, mBrowseFragment, TAG_BROWSE).commitNow();
        }
        Fragment you = fm.findFragmentByTag(TAG_YOU);
        if (you instanceof YouTabFragment) {
            mYouFragment = (YouTabFragment) you;
        } else {
            mYouFragment = new YouTabFragment();
            fm.beginTransaction().add(R.id.mobile_browse_root, mYouFragment, TAG_YOU)
                    .hide(mYouFragment).commitNow();
        }

        if (mSubpage && mSubpageTitle != null) {
            showBrowseFragment(true);
            mTopBarBack.setVisibility(View.VISIBLE);
            mTopBarBrand.setVisibility(View.GONE);
            mAccountPill.setVisibility(View.GONE);
            mBtnSettings.setVisibility(View.GONE);
            mTopBarTitle.setText(mSubpageTitle);
            updateNavSelection(-1);
            if (mSubpageSectionId != -1 && mBrowseFragment != null) {
                mBrowseFragment.setChipsVisible(false);
                mBrowseFragment.showSection(mSubpageSectionId);
            }
        } else {
            // Always re-select the visible tab's section: the presenter restores the last
            // section used (e.g. Playlists), which must not appear under the Home tab.
            applyTab(mCurrentTab, !(mCurrentTab == TAB_SHORTS && savedInstanceState != null));
        }

        // One-time launch dialogs, one after another - never stacked.
        LaunchDialogQueue dialogs = new LaunchDialogQueue(this);
        if (savedInstanceState == null) { // fresh start, not rotation/recreate
            dialogs.add(this::checkUploadNotifications);
            // Opt-in anonymous stats: one-time consent prompt, or offer to send last run's crash.
            dialogs.add(done -> StatsDialogs.maybeShowOnHome(this, done));
        }
        // update-available notice + one-time "What's new"
        dialogs.add(done -> LaunchUpdateNotices.onHomeCreated(this, done));
        dialogs.start();
    }

    private void bindShell() {
        mTopBar = findViewById(R.id.yn_top_bar);
        mTopBarBack = findViewById(R.id.yn_topbar_back);
        mTopBarBrand = findViewById(R.id.yn_topbar_brand);
        mTopBarTitle = findViewById(R.id.yn_topbar_title);
        mAccountPill = findViewById(R.id.yn_topbar_accounts);
        mBtnSearch = findViewById(R.id.yn_btn_search);
        mBtnNotifications = findViewById(R.id.yn_btn_notifications);
        mBtnCast = findViewById(R.id.yn_btn_cast);
        mBtnSettings = findViewById(R.id.yn_btn_settings);

        mTopBarBack.setOnClickListener(v -> handleBack());
        mAccountPill.setOnClickListener(v ->
                startActivity(new android.content.Intent(this, MobileProfileActivity.class)));
        mBtnSettings.setOnClickListener(v ->
                MobileSettingsActivity.start(this, false));
        mBtnSearch.setOnClickListener(v ->
                SearchPresenter.instance(this).startSearch(null));
        mBtnNotifications.setOnClickListener(v ->
                openSectionSubpage(MediaGroup.TYPE_NOTIFICATIONS, getString(R.string.yn_notifications_title)));
        mBtnCast.setVisibility(CastController.isAvailable(this) ? View.VISIBLE : View.GONE);
        mBtnCast.setOnClickListener(v -> CastPicker.connect(this));
        refreshAccountIcon();
    }

    private void setupTabs() {
        findViewById(R.id.yn_tab_home).setOnClickListener(v -> selectTab(TAB_HOME));
        findViewById(R.id.yn_tab_shorts).setOnClickListener(v -> selectTab(TAB_SHORTS));
        findViewById(R.id.yn_tab_subscriptions).setOnClickListener(v -> selectTab(TAB_SUBSCRIPTIONS));
        findViewById(R.id.yn_tab_you).setOnClickListener(v -> selectTab(TAB_YOU));
    }

    /**
     * Home always uses the Home feed, signed in or not. Music recommendations live only in
     * the Music section and Shorts only in the Shorts tab, so Home never falls back to the
     * TV Music feed for guests.
     */
    private int homeSectionId() {
        return MediaGroup.TYPE_HOME;
    }

    /** Bottom navigation tap. */
    public void selectTab(int tab) {
        applyTab(tab, true);
    }

    private void applyTab(int tab, boolean navigate) {
        if (tab != TAB_SHORTS && mBrowseFragment != null) {
            mBrowseFragment.cancelShortsFeed();
        }
        mSubpage = false;
        mCurrentTab = tab;
        applyTopBarForTab(tab);
        updateNavSelection(tab);

        switch (tab) {
            case TAB_SHORTS:
                mTopBarTitle.setText(R.string.yn_tab_shorts);
                showBrowseFragment(true);
                if (mBrowseFragment != null) {
                    mBrowseFragment.setChipsVisible(false);
                    if (navigate) {
                        // Shorts tab opens the full-screen Shorts player on the first Short.
                        mBrowseFragment.openShortsFeed();
                    } else {
                        mBrowseFragment.showSection(MediaGroup.TYPE_SHORTS);
                    }
                }
                break;
            case TAB_SUBSCRIPTIONS:
                // Like YouTube's Subscriptions tab: brand top bar (no page title), the
                // content itself carries the avatar strip, chips and "Most relevant" title.
                mTopBarTitle.setText(R.string.app_name);
                showBrowseFragment(true);
                if (navigate && mBrowseFragment != null) {
                    mBrowseFragment.setChipsVisible(false);
                    mBrowseFragment.showSection(MediaGroup.TYPE_SUBSCRIPTIONS);
                }
                break;
            case TAB_YOU:
                mTopBarTitle.setText("");
                showBrowseFragment(false);
                if (mYouFragment != null) {
                    mYouFragment.refreshAccount();
                }
                break;
            case TAB_HOME:
            default:
                mTopBarTitle.setText(R.string.app_name);
                showBrowseFragment(true);
                if (navigate && mBrowseFragment != null) {
                    mBrowseFragment.setChipsVisible(true);
                    mBrowseFragment.showSection(homeSectionId());
                }
                break;
        }
    }

    /**
     * Open a section (History, Playlists, Notifications, Music, ...) as a subpage with a
     * top-bar Back arrow. Bottom navigation stays visible so every tab stays reachable.
     */
    private void applyTopBarForTab(int tab) {
        boolean you = tab == TAB_YOU;
        boolean shorts = tab == TAB_SHORTS;
        mTopBarBack.setVisibility(View.GONE);
        mTopBarBrand.setVisibility(you || shorts ? View.GONE : View.VISIBLE);
        mAccountPill.setVisibility(you ? View.VISIBLE : View.GONE);
        mBtnSettings.setVisibility(you ? View.VISIBLE : View.GONE);
        if (mBtnCast != null) {
            mBtnCast.setVisibility(CastController.isAvailable(this) && !you ? View.VISIBLE : View.GONE);
        }
    }

    public void openSectionSubpage(int sectionId, String title) {
        mSubpageParentTab = mCurrentTab;
        if (mBrowseFragment != null) {
            mBrowseFragment.cancelShortsFeed();
        }
        mSubpage = true;
        mSubpageTitle = title;
        mSubpageSectionId = sectionId;
        mTopBarBack.setVisibility(View.VISIBLE);
        mTopBarBrand.setVisibility(View.GONE);
        mAccountPill.setVisibility(View.GONE);
        mBtnSettings.setVisibility(View.GONE);
        mTopBarTitle.setText(title);
        updateNavSelection(-1);
        showBrowseFragment(true);
        if (mBrowseFragment != null) {
            mBrowseFragment.setChipsVisible(false);
            mBrowseFragment.showSection(sectionId);
        }
    }

    private void showBrowseFragment(boolean showBrowse) {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        FragmentManager fm = getSupportFragmentManager();
        if (mBrowseFragment == null || mYouFragment == null || fm.isDestroyed()) {
            return;
        }
        androidx.fragment.app.FragmentTransaction tx = fm.beginTransaction();
        if (showBrowse) {
            if (mYouFragment.isAdded() && !mYouFragment.isHidden()) {
                tx.hide(mYouFragment);
            }
            if (!mBrowseFragment.isAdded()) {
                tx.add(R.id.mobile_browse_root, mBrowseFragment, TAG_BROWSE);
            } else if (mBrowseFragment.isHidden()) {
                tx.show(mBrowseFragment);
            }
        } else {
            if (mBrowseFragment.isAdded() && !mBrowseFragment.isHidden()) {
                tx.hide(mBrowseFragment);
            }
            if (!mYouFragment.isAdded()) {
                tx.add(R.id.mobile_browse_root, mYouFragment, TAG_YOU);
            } else if (mYouFragment.isHidden()) {
                tx.show(mYouFragment);
            }
        }
        tx.commitNow();
    }

    private void updateNavSelection(int selectedTab) {
        mNavSelectedIndex = selectedTab;
        int selected = ContextCompat.getColor(this, R.color.yn_nav_selected);
        int unselected = ContextCompat.getColor(this, R.color.yn_nav_unselected);
        for (int i = 0; i < mTabIds.length; i++) {
            boolean active = i == selectedTab;
            ImageView icon = findViewById(mTabIconIds[i]);
            TextView label = findViewById(mTabLabelIds[i]);
            int color = active ? selected : unselected;
            if (icon != null) {
                if (i == 3 && mYouIconIsAvatar) {
                    icon.clearColorFilter();
                } else {
                    icon.setImageResource(navIcon(i, active));
                    icon.setColorFilter(color);
                }
            }
            if (label != null) {
                label.setTextColor(color);
            }
        }
    }

    public static int navIcon(int index, boolean active) {
        switch (index) {
            case 0:
                return active ? R.drawable.ic_shorts_nav_home : R.drawable.ic_shorts_nav_home_outline;
            case 2:
                return active ? R.drawable.ic_shorts_nav_subs : R.drawable.ic_shorts_nav_subs_outline;
            case 3:
                return active ? R.drawable.ic_shorts_nav_you : R.drawable.ic_shorts_nav_you_outline;
            default:
                return active ? R.drawable.ic_yn_shorts : R.drawable.ic_yn_shorts_outline;
        }
    }

    /**
     * YouTube-style account entry: the You bottom-nav icon shows the signed-in account avatar
     * (and the outline person icon when signed out). The top bar no longer carries an avatar.
     */
    public void refreshAccountIcon() {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        ImageView you = findViewById(R.id.yn_tab_you_icon);
        if (you == null) {
            return;
        }
        Account current = MediaServiceManager.instance().getSelectedAccount();
        String avatarUrl = current != null ? current.getAvatarImageUrl() : null;
        if (!TextUtils.isEmpty(avatarUrl)) {
            mYouIconIsAvatar = true;
            you.clearColorFilter();
            Glide.with(this)
                    .load(avatarUrl)
                    .placeholder(R.drawable.mobile_avatar_placeholder)
                    .error(R.drawable.mobile_avatar_placeholder)
                    .diskCacheStrategy(DiskCacheStrategy.AUTOMATIC)
                    .signature(new ObjectKey(YouTubeHelper.getAvatarCacheKey(avatarUrl)))
                    .circleCrop()
                    .into(you);
        } else {
            mYouIconIsAvatar = false;
            Glide.with(this).clear(you);
            you.clearColorFilter();
            you.setImageResource(navIcon(3, mNavSelectedIndex == TAB_YOU));
        }
        updateNavSelection(mNavSelectedIndex);
    }

    @Override
    public void onBackPressed() {
        handleBack();
    }

    private void handleBack() {
        if (mSubpage) {
            int parent = mSubpageParentTab;
            mSubpage = false;
            if (parent == TAB_YOU) {
                applyTab(parent, false);
            } else {
                applyTab(parent, true);
            }
            return;
        }
        if (mCurrentTab != TAB_HOME) {
            applyTab(TAB_HOME, true);
            return;
        }
        // Leave Home to the system (exit / move task to back): pause our callback so the
        // dispatcher falls through to the platform's default Back handling.
        if (mBackCallback != null) {
            mBackCallback.setEnabled(false);
            try {
                super.onBackPressed();
            } finally {
                mBackCallback.setEnabled(true);
            }
        } else {
            super.onBackPressed();
        }
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(STATE_TAB, mCurrentTab);
        outState.putBoolean(STATE_SUBPAGE, mSubpage);
        outState.putString(STATE_SUBPAGE_TITLE, mSubpageTitle);
        outState.putInt(STATE_SUBPAGE_PARENT, mSubpageParentTab);
        outState.putInt(STATE_SUBPAGE_SECTION, mSubpageSectionId);
    }

    /**
     * Upload notifications are opt-in and off by default, so a fresh install silently never
     * polls. Ask once, when signed in (the poll needs an account). If they're on but the
     * permission was revoked, ask for it again.
     */
    private static boolean isSignedIn() {
        ServiceManager service = YouTubeServiceManager.instance();
        return service.getSignInService() != null && service.getSignInService().isSigned();
    }

    private void checkUploadNotifications(Runnable done) {
        if (MobileNotificationPrefs.isEnabled(this)) {
            if (!sPermissionRechecked) {
                sPermissionRechecked = true;
                requestPostNotificationsPermission(done);
            } else {
                done.run();
            }
            return;
        }

        if (MobileNotificationPrefs.wasPrompted(this) || !isSignedIn()) {
            done.run();
            return;
        }

        MobileNotificationPrefs.setPrompted(this);
        new AlertDialog.Builder(this)
                .setTitle(R.string.mobile_notifications_prompt_title)
                .setMessage(R.string.mobile_notifications_prompt_message)
                .setPositiveButton(R.string.mobile_notifications_prompt_yes, (dialog, which) -> {
                    MobileNotificationPrefs.setEnabled(this, true);
                    NotificationPollWorker.schedule(this);
                })
                .setNegativeButton(R.string.mobile_notifications_prompt_no, null)
                .setOnDismissListener(d -> {
                    if (MobileNotificationPrefs.isEnabled(this)) {
                        requestPostNotificationsPermission(done);
                    } else {
                        done.run();
                    }
                })
                .show();
    }

    /** As above; {@code then} runs once the system permission dialog is answered (or right away if none is shown). */
    private void requestPostNotificationsPermission(@Nullable Runnable then) {
        if (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(this,
                Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) {
            if (then != null) {
                then.run();
            }
            return;
        }
        mAfterPermission = then;
        ActivityCompat.requestPermissions(
                this, new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_POST_NOTIFICATIONS);
    }

    @Override
    protected void onResume() {
        super.onResume();
        SignInReturnController.clear(this);
        refreshAccountIcon();
        // The theme was changed on the Settings screen that sat on top of us.
        if (MobileSettingsRows.consumeThemeChanged()) {
            recreate();
            return;
        }
        if (sPendingNav != null) {
            getWindow().getDecorView().post(this::consumePlayerNavRequest);
        }
    }

    /** Apply a one-shot tab/action request left by the player's bottom nav. */
    private void consumePlayerNavRequest() {
        PendingNav nav = sPendingNav;
        if (nav == null) {
            return;
        }
        sPendingNav = null;
        if (isFinishing() || isDestroyed()) {
            return;
        }
        // Re-selecting Shorts must navigate again so the full-screen feed reopens; a subpage
        // must close even when its tab is the one requested.
        if (nav.tab != mCurrentTab || nav.tab == TAB_SHORTS || mSubpage) {
            applyTab(nav.tab, true);
        }
    }

    @Override
    protected void onDestroy() {
        MediaServiceManager.instance().removeAccountListener(mAccountListener);
        // Do not leave a request behind if the shell itself is closing.
        if (isFinishing()) {
            sPendingNav = null;
        }
        mAfterPermission = null;
        super.onDestroy();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_POST_NOTIFICATIONS && mAfterPermission != null) {
            Runnable then = mAfterPermission;
            mAfterPermission = null;
            then.run();
        }
    }
}
