package com.liskovsoft.smartyoutubetv2.mobile.ui.browse;

import android.Manifest;
import android.app.AlertDialog;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;

import com.bumptech.glide.Glide;
import com.liskovsoft.mediaserviceinterfaces.ServiceManager;
import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup;
import com.liskovsoft.mediaserviceinterfaces.oauth.Account;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.service.VideoStateService;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.SearchPresenter;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.dialogs.AccountSelectionPresenter;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.settings.AccountSettingsPresenter;
import com.liskovsoft.smartyoutubetv2.common.misc.MediaServiceManager;
import com.liskovsoft.smartyoutubetv2.mobile.notifications.NotificationPollWorker;
import com.liskovsoft.smartyoutubetv2.mobile.stats.StatsDialogs;
import com.liskovsoft.smartyoutubetv2.mobile.ui.base.MobileActivity;
import com.liskovsoft.smartyoutubetv2.mobile.ui.prefs.MobileNotificationPrefs;
import com.liskovsoft.smartyoutubetv2.mobile.ui.you.YouTabFragment;
import com.liskovsoft.smartyoutubetv2.mobile.update.LaunchUpdateNotices;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.liskovsoft.youtubeapi.service.YouTubeServiceManager;

/**
 * YouTube Neo root shell. Hosts the top app bar, the five-item bottom navigation
 * (Home, Shorts, Create, Subscriptions, You), the content fragments and the Create
 * sheet. See docs/UI_UX_DESIGN.md §4.
 */
public class MobileBrowseActivity extends MobileActivity {
    private static final int REQ_POST_NOTIFICATIONS = 1001;
    /** Re-ask for a revoked notification permission at most once per process, not on every screen. */
    private static boolean sPermissionRechecked;
    /** Next launch dialog, held while the system notification-permission dialog is up. */
    @Nullable
    private Runnable mAfterPermission;

    public static final int TAB_HOME = 0;
    public static final int TAB_SHORTS = 1;
    public static final int TAB_SUBSCRIPTIONS = 3;
    public static final int TAB_YOU = 4;

    private static final String TAG_BROWSE = "yn_browse";
    private static final String TAG_YOU = "yn_you";
    private static final String STATE_TAB = "yn_tab";
    private static final String STATE_SUBPAGE = "yn_subpage";
    private static final String STATE_SUBPAGE_TITLE = "yn_subpage_title";
    private static final String STATE_SUBPAGE_PARENT = "yn_subpage_parent";

    // One-shot requests from the player's bottom nav; consumed in onResume.
    private static volatile int sPendingTab = -1;
    private static volatile boolean sPendingCreate;
    private static volatile int sPendingSubpageId = -1;
    private static volatile String sPendingSubpageTitle;

    private MobileBrowseFragment mBrowseFragment;
    private YouTabFragment mYouFragment;
    private View mTopBar;
    private View mTopBarBack;
    private View mTopBarBrand;
    private TextView mTopBarTitle;
    private View mBtnSearch;
    private View mBtnNotifications;
    private View mBtnAccount;
    private View mSheetOverlay;
    private int mCurrentTab = TAB_HOME;
    private boolean mSubpage;
    @Nullable
    private String mSubpageTitle;
    private int mSubpageParentTab = TAB_HOME;
    private final int[] mTabIds = {
            R.id.yn_tab_home, R.id.yn_tab_shorts, R.id.yn_tab_create,
            R.id.yn_tab_subscriptions, R.id.yn_tab_you};
    private final int[] mTabIconIds = {
            R.id.yn_tab_home_icon, R.id.yn_tab_shorts_icon, R.id.yn_create_icon,
            R.id.yn_tab_subs_icon, R.id.yn_tab_you_icon};
    private final int[] mTabLabelIds = {
            R.id.yn_tab_home_label, R.id.yn_tab_shorts_label, R.id.yn_create_label,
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
        sPendingTab = tab;
    }

    /** Called by the player's Create item before it closes: open the Create sheet on resume. */
    public static void requestCreateSheet() {
        sPendingCreate = true;
    }

    /** Called by the player's You sheet before it closes: open a section subpage on resume. */
    public static void requestSubpage(int sectionId, String title) {
        sPendingSubpageId = sectionId;
        sPendingSubpageTitle = title;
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
        }

        bindShell();
        setupTabs();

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
            mTopBarTitle.setText(mSubpageTitle);
            updateNavSelection(-1);
        } else {
            // Always re-select the visible tab's section: the presenter restores the last
            // section used (e.g. Playlists), which must not appear under the Home tab.
            applyTab(mCurrentTab, true);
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
        mBtnSearch = findViewById(R.id.yn_btn_search);
        mBtnNotifications = findViewById(R.id.yn_btn_notifications);
        mBtnAccount = findViewById(R.id.yn_btn_account);
        mSheetOverlay = findViewById(R.id.yn_sheet_overlay);

        mTopBarBack.setOnClickListener(v -> handleBack());
        mBtnSearch.setOnClickListener(v ->
                SearchPresenter.instance(this).startSearch(null));
        mBtnNotifications.setOnClickListener(v ->
                openSectionSubpage(MediaGroup.TYPE_NOTIFICATIONS, getString(R.string.yn_notifications_title)));
        mBtnAccount.setOnClickListener(v ->
                AccountSelectionPresenter.instance(this).nextAccountOrDialog());
        mBtnAccount.setOnLongClickListener(v -> {
            AccountSettingsPresenter.instance(this).show();
            return true;
        });
        refreshAccountIcon();
    }

    private void setupTabs() {
        findViewById(R.id.yn_tab_home).setOnClickListener(v -> selectTab(TAB_HOME));
        findViewById(R.id.yn_tab_shorts).setOnClickListener(v -> selectTab(TAB_SHORTS));
        findViewById(R.id.yn_tab_create).setOnClickListener(v -> openCreateSheet());
        findViewById(R.id.yn_tab_subscriptions).setOnClickListener(v -> selectTab(TAB_SUBSCRIPTIONS));
        findViewById(R.id.yn_tab_you).setOnClickListener(v -> selectTab(TAB_YOU));

        setupCreateSheet();
    }

    private void setupCreateSheet() {
        findViewById(R.id.yn_sheet_scrim).setOnClickListener(v -> closeCreateSheet());
        int[] rows = {R.id.yn_create_upload, R.id.yn_create_live, R.id.yn_create_post, R.id.yn_create_short};
        for (int id : rows) {
            findViewById(id).setOnClickListener(v -> {
                closeCreateSheet();
                Toast.makeText(this, R.string.yn_create_unavailable, Toast.LENGTH_LONG).show();
            });
        }
    }

    private void openCreateSheet() {
        if (mBrowseFragment != null) {
            mBrowseFragment.cancelShortsFeed();
        }
        if (mSheetOverlay.getVisibility() == View.VISIBLE) {
            return;
        }
        mSheetOverlay.setVisibility(View.VISIBLE);
        View scrim = findViewById(R.id.yn_sheet_scrim);
        View sheet = findViewById(R.id.yn_create_sheet);
        scrim.setAlpha(0f);
        scrim.animate().alpha(1f).setDuration(160).start();
        sheet.post(() -> {
            float h = sheet.getHeight() > 0 ? sheet.getHeight() : 400f;
            sheet.setTranslationY(h);
            sheet.animate().translationY(0f).setDuration(200).start();
        });
    }

    private void closeCreateSheet() {
        if (mSheetOverlay == null || mSheetOverlay.getVisibility() != View.VISIBLE) {
            return;
        }
        View scrim = findViewById(R.id.yn_sheet_scrim);
        View sheet = findViewById(R.id.yn_create_sheet);
        scrim.animate().alpha(0f).setDuration(150)
                .withEndAction(() -> mSheetOverlay.setVisibility(View.GONE)).start();
        sheet.animate().translationY(Math.max(sheet.getHeight(), 400)).setDuration(150).start();
    }

    /** Home feed, or the upstream guest fallback (Music) when anonymous with no history. */
    private int homeSectionId() {
        ServiceManager service = YouTubeServiceManager.instance();
        boolean signed = service.getSignInService() != null && service.getSignInService().isSigned();
        if (!signed && VideoStateService.instance(this).isEmpty()) {
            return MediaGroup.TYPE_MUSIC;
        }
        return MediaGroup.TYPE_HOME;
    }

    /** Bottom navigation tap. */
    public void selectTab(int tab) {
        if (mSheetOverlay != null && mSheetOverlay.getVisibility() == View.VISIBLE) {
            closeCreateSheet();
        }
        applyTab(tab, true);
    }

    private void applyTab(int tab, boolean navigate) {
        if (tab != TAB_SHORTS && mBrowseFragment != null) {
            mBrowseFragment.cancelShortsFeed();
        }
        mSubpage = false;
        mCurrentTab = tab;
        mTopBarBack.setVisibility(View.GONE);
        mTopBarBrand.setVisibility(View.VISIBLE);
        updateNavSelection(tab);

        switch (tab) {
            case TAB_SHORTS:
                mTopBarTitle.setText(R.string.yn_tab_shorts);
                mTopBarBrand.setVisibility(View.GONE);
                showBrowseFragment(true);
                if (navigate && mBrowseFragment != null) {
                    mBrowseFragment.setChipsVisible(false);
                    // Shorts tab opens the full-screen Shorts player on the first Short.
                    mBrowseFragment.openShortsFeed();
                }
                break;
            case TAB_SUBSCRIPTIONS:
                mTopBarTitle.setText(R.string.yn_tab_subscriptions);
                mTopBarBrand.setVisibility(View.GONE);
                showBrowseFragment(true);
                if (navigate && mBrowseFragment != null) {
                    mBrowseFragment.setChipsVisible(false);
                    mBrowseFragment.showSection(MediaGroup.TYPE_SUBSCRIPTIONS);
                }
                break;
            case TAB_YOU:
                mTopBarTitle.setText(R.string.yn_tab_you);
                mTopBarBrand.setVisibility(View.GONE);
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
                    // Match the presenter's guest fallback: anonymous users with an empty
                    // history get the Music feed instead of an empty Home sign-in prompt.
                    mBrowseFragment.showSection(homeSectionId());
                }
                break;
        }
    }

    /**
     * Open a section (History, Playlists, Notifications, Music, ...) as a subpage with a
     * top-bar Back arrow. Bottom navigation stays visible so every tab stays reachable.
     */
    public void openSectionSubpage(int sectionId, String title) {
        if (mCurrentTab != TAB_YOU && mCurrentTab != TAB_HOME) {
            mSubpageParentTab = mCurrentTab;
        } else {
            mSubpageParentTab = mCurrentTab;
        }
        if (mBrowseFragment != null) {
            mBrowseFragment.cancelShortsFeed();
        }
        mSubpage = true;
        mSubpageTitle = title;
        mTopBarBack.setVisibility(View.VISIBLE);
        mTopBarBrand.setVisibility(View.GONE);
        mTopBarTitle.setText(title);
        updateNavSelection(-1);
        showBrowseFragment(true);
        if (mBrowseFragment != null) {
            mBrowseFragment.setChipsVisible(false);
            mBrowseFragment.showSection(sectionId);
        }
    }

    private void showBrowseFragment(boolean showBrowse) {
        FragmentManager fm = getSupportFragmentManager();
        if (mBrowseFragment == null || mYouFragment == null) {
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
        int selected = ContextCompat.getColor(this, R.color.yn_nav_selected);
        int unselected = ContextCompat.getColor(this, R.color.yn_nav_unselected);
        for (int i = 0; i < mTabIds.length; i++) {
            boolean active = i == selectedTab;
            ImageView icon = findViewById(mTabIconIds[i]);
            TextView label = findViewById(mTabLabelIds[i]);
            int color = active ? selected : unselected;
            if (icon != null) {
                icon.setColorFilter(color);
            }
            if (label != null) {
                label.setTextColor(color);
            }
        }
    }

    /** Update the top-bar avatar from the selected account. */
    public void refreshAccountIcon() {
        ImageView account = findViewById(R.id.yn_btn_account);
        if (account == null) {
            return;
        }
        Account current = MediaServiceManager.instance().getSelectedAccount();
        if (current != null && current.getAvatarImageUrl() != null) {
            account.clearColorFilter();
            Glide.with(this)
                    .load(current.getAvatarImageUrl())
                    .placeholder(R.drawable.browse_title_account)
                    .circleCrop()
                    .into(account);
        } else {
            Glide.with(this).clear(account);
            account.setColorFilter(ContextCompat.getColor(this, R.color.mobile_text_primary));
            account.setImageResource(R.drawable.browse_title_account);
        }
    }

    @Override
    public void onBackPressed() {
        handleBack();
    }

    private void handleBack() {
        if (mSheetOverlay != null && mSheetOverlay.getVisibility() == View.VISIBLE) {
            closeCreateSheet();
            return;
        }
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
        super.onBackPressed();
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(STATE_TAB, mCurrentTab);
        outState.putBoolean(STATE_SUBPAGE, mSubpage);
        outState.putString(STATE_SUBPAGE_TITLE, mSubpageTitle);
        outState.putInt(STATE_SUBPAGE_PARENT, mSubpageParentTab);
    }

    /**
     * Upload notifications are opt-in and off by default, so a fresh install silently never
     * polls. Ask once, when signed in (the poll needs an account). If they're on but the
     * permission was revoked, ask for it again.
     */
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

    private static boolean isSignedIn() {
        ServiceManager service = YouTubeServiceManager.instance();
        return service.getSignInService() != null && service.getSignInService().isSigned();
    }

    /**
     * Ask for the Android 13+ POST_NOTIFICATIONS runtime permission. No-op below API 33 (granted at
     * install) or when already granted.
     */
    public void requestPostNotificationsPermission() {
        requestPostNotificationsPermission(null);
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
        refreshAccountIcon();
        // The theme was changed on the Settings screen that sat on top of us.
        if (MobileSettingsRows.consumeThemeChanged()) {
            recreate();
            return;
        }
        consumePlayerNavRequest();
    }

    /** Apply a one-shot tab/action request left by the player's bottom nav. */
    private void consumePlayerNavRequest() {
        int tab = sPendingTab;
        boolean create = sPendingCreate;
        int subpageId = sPendingSubpageId;
        String subpageTitle = sPendingSubpageTitle;
        sPendingTab = -1;
        sPendingCreate = false;
        sPendingSubpageId = -1;
        sPendingSubpageTitle = null;
        if (tab != -1 && tab != mCurrentTab) {
            applyTab(tab, true);
        } else if (tab == TAB_SHORTS && tab == mCurrentTab) {
            applyTab(tab, true); // reopen the Shorts feed in full-screen
        }
        if (subpageId != -1 && subpageTitle != null) {
            openSectionSubpage(subpageId, subpageTitle);
        }
        if (create) {
            openCreateSheet();
        }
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
