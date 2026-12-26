package com.youtubeneo.app.mobile.ui.main;

import android.app.Activity;
import android.app.Application;
import android.content.SharedPreferences;
import android.os.Bundle;

import com.youtubeneo.app.common.app.views.AppDialogView;
import com.youtubeneo.app.common.app.views.BrowseView;
import com.youtubeneo.app.common.app.views.ChannelUploadsView;
import com.youtubeneo.app.common.app.views.ChannelView;
import com.youtubeneo.app.common.app.views.PlaybackView;
import com.youtubeneo.app.common.app.views.SearchView;
import com.youtubeneo.app.common.app.views.SignInView;
import com.youtubeneo.app.common.app.views.SplashView;
import com.youtubeneo.app.common.app.views.ViewManager;
import com.youtubeneo.app.common.app.models.playback.controllers.HQDialogController;
import com.youtubeneo.app.common.app.models.playback.manager.PlayerConstants;
import com.youtubeneo.app.common.app.presenters.BrowsePresenter;
import com.youtubeneo.app.common.app.presenters.YTSignInPresenter;
import com.youtubeneo.app.common.app.presenters.RetainedPlaybackState;
import com.youtubeneo.app.common.app.presenters.settings.GeneralSettingsPresenter;
import com.youtubeneo.app.common.prefs.AppPrefs;
import com.youtubeneo.app.common.prefs.GeneralData;
import com.youtubeneo.app.common.prefs.PlayerData;
import com.youtubeneo.app.common.prefs.PlayerTweaksData;
import com.youtubeneo.app.common.utils.Utils;
import com.youtubeneo.app.mobile.ui.base.AppLifecycleTracker;
import com.youtubeneo.app.mobile.ui.browse.HomeFeedPolicy;
import com.youtubeneo.app.mobile.ui.browse.MobileBrowseActivity;
import com.youtubeneo.app.mobile.ui.channel.MobileChannelActivity;
import com.youtubeneo.app.mobile.ui.channeluploads.MobileChannelUploadsActivity;
import com.youtubeneo.app.mobile.ui.dialogs.MobileAppDialogActivity;
import com.youtubeneo.app.mobile.notifications.NotificationPollWorker;
import com.youtubeneo.app.mobile.ui.miniplayer.MiniPlayerTasks;
import com.youtubeneo.app.mobile.stats.StatsReporter;
import com.youtubeneo.app.mobile.update.ApkInstaller;
import com.youtubeneo.app.mobile.ui.playback.MobilePlaybackActivity;
import com.youtubeneo.app.mobile.ui.prefs.MobileNotificationPrefs;
import com.youtubeneo.app.mobile.ui.prefs.MobileThemePrefs;
import com.youtubeneo.app.mobile.ui.search.MobileSearchActivity;
import com.youtubeneo.app.mobile.ui.signin.MobileSignInActivity;
import com.youtubeneo.app.mobile.ui.signin.SignInReturnController;
import com.youtubeneo.app.tv.ui.main.MainApplication;
import com.youtubeneo.sharedutils.prefs.GlobalPreferences;
import com.youtubeneo.app.tv.ui.main.SplashActivity;

/**
 * Application class for the phone (neomobile) flavor.
 *
 * Overrides view routing so the phone build uses its own native portrait screens
 * ({@link MobileBrowseActivity}, {@link MobileSearchActivity}, ...) instead of the TV
 * Leanback ones. The remaining screens are reused from the TV code unchanged (later
 * phases will replace them in turn).
 */
public class MobileApplication extends MainApplication {
    private final AppPrefs.ProfileChangeListener mProfileChangeListener = () -> {
        // Account switched: forget the previous account's seen uploads so the new account
        // seeds fresh (no cross-account false alerts) and re-evaluate the poll schedule.
        MobileNotificationPrefs.clearSeenIds(this);
        NotificationPollWorker.schedule(this);
    };

    private java.lang.ref.WeakReference<Activity> mForeground;
    private boolean mForegroundStopped;
    private boolean mSplashActive;
    private int mHomeTaskId = -1;

    @Override
    public void onCreate() {
        // E-20: phone links (settings/About/QR URLs) must not open the TV WebBrowserActivity WebView.
        Utils.setOpenLinkExternally(true);
        // Phone player keeps its engine/MediaSession across player Activity destruction (the
        // foreground media service keeps the process alive); a recreated Activity reattaches.
        RetainedPlaybackState.setEnabled(true);
        HQDialogController.sSimplified = true;
        // Apply the persisted Theme choice (System / Light / Dark) before any activity
        // is created so the first frame uses the correct values/ vs values-night/ tokens
        // - avoids a recreate-flicker on cold start.
        MobileThemePrefs.apply(this);
        // YouTube's notifications inbox endpoint is dead (HTTP 400 -> "Can't load content"), so the
        // Notifications tab shows the uploads the upload-notifications poll has picked up instead.
        // Set before super.onCreate() so it's in place before BrowsePresenter is ever created.
        BrowsePresenter.sNotificationsSource = () -> MobileNotificationPrefs.getHistory(this);
        // Phone: Home stays the default tab even on a fresh signed-out install (no Music swap).
        BrowsePresenter.sDisableEmptyHomeFallback = true;
        // Phone: Home shows curated shelves (channels, events, playlists/mixes) instead of plain
        // individual-video rows when curated shelves are present.
        BrowsePresenter.sHomeFeedFilter = HomeFeedPolicy::filter;
        // Phone: bring the app back when device-code sign-in completes while the sign-in screen is
        // no longer attached (user left it for the browser / background completion). Pass the
        // real foreground state so a completion while the app is already visible does not post a
        // redundant "Tap to return" notification.
        YTSignInPresenter.sReturnToAppHook =
                () -> SignInReturnController.returnToApp(this, isAppForeground());
        // Phone: let the track selector pick the best decodable audio stream (non-DRC, stereo,
        // highest bitrate, same language) instead of a codec-locked preset (AC3 5.1 / AAC only).
        // Save crashes locally for the opt-in crash reports. Installed BEFORE super.onCreate() so
        // the shared handler (MainApplication.setupGlobalExceptionHandler) wraps this one and the
        // exceptions it deliberately swallows are never recorded as crashes.
        StatsReporter.installCrashHandler(this);
        super.onCreate();

        // Resume a device-code sign-in that was in progress when the process was killed, so the
        // user's approval in the browser still completes and returns to the app.
        GlobalPreferences.instance(this);
        YTSignInPresenter.instance(this).resumePendingSignInIfNeeded();

        // Opt-in anonymous usage heartbeat: at most once a day, whenever any screen starts.
        // No-op unless the user opted in (see StatsReporter).
        registerActivityLifecycleCallbacks(new ActivityStartedCallback() {
            @Override
            public void onActivityStarted(Activity activity) {
                AppLifecycleTracker.onActivityStarted();
                StatsReporter.onForeground(activity);
            }

            @Override
            public void onActivityStopped(Activity activity) {
                AppLifecycleTracker.onActivityStopped();
            }
        });

        // Open the installer once an update downloaded in the app is ready.
        ApkInstaller.register(this);

        // Mini-player (#96): the player lives in its own task, so every screen it opens (dialogs,
        // channel, search) must start from the foreground activity to join that task. Track the
        // last resumed activity for ViewManager; shared code stays on its old path without this.
        registerActivityLifecycleCallbacks(new ActivityStartedCallback() {
            @Override
            public void onActivityStarted(Activity activity) {}

            @Override
            public void onActivityCreated(Activity activity, Bundle savedInstanceState) {
                if (activity instanceof SplashActivity) {
                    mSplashActive = true;
                } else if (activity instanceof MobileBrowseActivity) {
                    mHomeTaskId = activity.getTaskId();
                }
            }

            @Override
            public void onActivityResumed(Activity activity) {
                mForeground = new java.lang.ref.WeakReference<>(activity);
                mForegroundStopped = false;
            }

            @Override
            public void onActivityStopped(Activity activity) {
                if (mForeground != null && mForeground.get() == activity) {
                    mForegroundStopped = true;
                }
            }

            @Override
            public void onActivityDestroyed(Activity activity) {
                if (activity instanceof SplashActivity) {
                    mSplashActive = false;
                }
                if (mForeground != null && mForeground.get() == activity) {
                    mForeground = null;
                }
            }
        });
        ViewManager.instance(this).setForegroundActivityProvider(() -> {
            Activity a = mForeground != null ? mForeground.get() : null;
            if (a == null || a.isFinishing()) {
                return null;
            }
            // #120: relaunching from the launcher while the app sits in the background makes
            // SplashActivity start the default view from this stale, stopped activity. The system
            // refuses to bring a task to the front when the launching task isn't focused (seen on
            // Android 7/8), so the splash just falls back to the previous app. For the Home task,
            // skip the stale source: ViewManager then uses its NEW_TASK path, which brings the
            // existing task forward. A parked player's task keeps the source launch, because a
            // NEW_TASK launch of a screen opened over the player would not join that task.
            if (mForegroundStopped && mSplashActive && a.getTaskId() == mHomeTaskId) {
                return null;
            }
            return a;
        });

        // Notifications remain reachable via the top-bar bell and the You tab row; the section is
        // not surfaced as a chip on Home to match YouTube's Home layout.
        AppPrefs.instance(this).addListener(mProfileChangeListener);

        // Start (or, if the toggle is off, ensure-cancelled) the upload-notifications poll.
        // schedule() self-gates on MobileNotificationPrefs.isEnabled(); the worker no-ops when
        // signed out, so this is safe to call unconditionally on every cold start.
        NotificationPollWorker.schedule(this);

        hideScreenDimmingButtonOnce();
        keepVideoSizeUnderDialogsOnce();
        defaultBackgroundPlaybackOnce();
        leaveScreenTimeoutToPhoneOnce();
        showSystemBarsOnce();

        // Ticking a context-menu item in Settings > General just enables it (in its default slot)
        // instead of popping a "Position of …" picker after every tick — a TV-remote flow that
        // reads as broken on a touchscreen. Reordering stays under "Context menu sorting".
        GeneralSettingsPresenter.sAskMenuItemPosition = false;
    }

    /**
     * Default phones to background audio playback. The shared default is BACKGROUND_MODE_DEFAULT,
     * which releases the player when the screen turns off — so locking the phone stops playback
     * and no lockscreen media controls appear. Phone users expect audio to keep playing, so we set
     * BACKGROUND_MODE_SOUND once. Done once so a user who deliberately changes it keeps their
     * choice. neomobile-only; shared common code is untouched.
     */
    private void defaultBackgroundPlaybackOnce() {
        SharedPreferences prefs = getSharedPreferences("mobile_player_prefs", MODE_PRIVATE);
        if (!prefs.getBoolean("background_sound_defaulted", false)) {
            PlayerData.instance(this).setBackgroundMode(PlayerConstants.BACKGROUND_MODE_SOUND);
            prefs.edit().putBoolean("background_sound_defaulted", true).apply();
        }
    }

    /**
     * Leave dimming and sleeping to the phone (#145). The TV defaults draw a black overlay
     * over the app after a minute idle, which "Disable screensaver" doesn't affect, while that box
     * (ticked by default) keeps the screen awake for as long as the app is open. Turn both off:
     * the phone's own screen timeout then applies, and playing video still keeps the screen on.
     * A dimming timeout the user picked themselves is left alone. Done once so later choices stick.
     * neomobile-only; shared common code is untouched.
     */
    private void leaveScreenTimeoutToPhoneOnce() {
        SharedPreferences prefs = getSharedPreferences("mobile_player_prefs", MODE_PRIVATE);
        if (!prefs.getBoolean("screen_timeout_defaulted", false)) {
            GeneralData generalData = GeneralData.instance(this);
            if (generalData.getScreensaverTimeoutMs() == 60 * 1_000) { // shared default
                generalData.setScreensaverTimeoutMs(GeneralData.SCREENSAVER_TIMEOUT_NEVER);
            }
            generalData.setScreensaverDisabled(false);
            prefs.edit().putBoolean("screen_timeout_defaulted", true).apply();
        }
    }

    /**
     * Hide the Screen Dimming player button on phones. It blacks the screen for audio-only /
     * battery saving with a TV remote, but on a phone it reads as a broken control (it just turns
     * the screen black) — and you can simply lock the phone instead. Done once so a user who
     * deliberately re-enables it in player settings keeps it. neomobile-only; shared common code
     * (the button is added by the TV {@code VideoPlayerGlue}) is untouched.
     */
    private void hideScreenDimmingButtonOnce() {
        SharedPreferences prefs = getSharedPreferences("mobile_player_prefs", MODE_PRIVATE);
        if (!prefs.getBoolean("screen_dimming_hidden", false)) {
            PlayerTweaksData.instance(this).setPlayerButtonDisabled(PlayerTweaksData.PLAYER_BUTTON_SCREEN_DIMMING);
            prefs.edit().putBoolean("screen_dimming_hidden", true).apply();
        }
    }

    /**
     * Show the status and navigation bars on phone content screens, like the YouTube app
     * (it hides them only in the fullscreen player). The TV default hides them
     * everywhere, which also triggers Android's one-time "Viewing full screen" notice.
     * Done once: the Settings toggle "Hide status and navigation bars" still works afterwards.
     */
    private void showSystemBarsOnce() {
        SharedPreferences prefs = getSharedPreferences("mobile_player_prefs", MODE_PRIVATE);
        if (!prefs.getBoolean("system_bars_defaulted", false)) {
            GeneralData.instance(this).setFullscreenModeEnabled(false);
            prefs.edit().putBoolean("system_bars_defaulted", true).apply();
        }
    }

    /**
     * Stop the player shrinking behind settings dialogs (#29). The TV "resize video to fit
     * dialog" zooms the video to ~63% and pins it to the left so a TV side-panel dialog doesn't
     * cover it; phone dialogs are bottom sheets or full screen, so in landscape it just leaves a
     * small video in the corner (#29), and in the portrait player opening Comments shrank the video
     * to the top-left with black space around it (#115). Turning on "Don't resize video to fit
     * dialog" skips it. Re-applied on every launch: the old one-shot flag left the zoom on for
     * anyone whose tweaks were reset/restored afterwards. neomobile-only; shared common code is
     * untouched.
     */
    private void keepVideoSizeUnderDialogsOnce() {
        PlayerTweaksData tweaks = PlayerTweaksData.instance(this);
        if (!tweaks.isDontResizeVideoToFitDialogEnabled()) {
            tweaks.setDontResizeVideoToFitDialogEnabled(true);
        }
        getSharedPreferences("mobile_player_prefs", MODE_PRIVATE).edit()
                .putBoolean("dialog_resize_disabled", true).apply();
    }

    private boolean isAppForeground() {
        Activity foreground = mForeground != null ? mForeground.get() : null;
        return foreground != null && !mForegroundStopped && !foreground.isFinishing();
    }

    @Override
    protected void setupViewManager() {
        ViewManager viewManager = ViewManager.instance(this);

        viewManager.setRoot(MobileBrowseActivity.class);
        viewManager.register(SplashView.class, SplashActivity.class); // root activity, no parent
        viewManager.register(BrowseView.class, MobileBrowseActivity.class); // phone Home
        viewManager.register(PlaybackView.class, MobilePlaybackActivity.class, MobileBrowseActivity.class);
        viewManager.register(AppDialogView.class, MobileAppDialogActivity.class, MobilePlaybackActivity.class);
        viewManager.register(SearchView.class, MobileSearchActivity.class, MobileBrowseActivity.class);
        viewManager.register(SignInView.class, MobileSignInActivity.class, MobileBrowseActivity.class);
        viewManager.register(ChannelView.class, MobileChannelActivity.class, MobileBrowseActivity.class);
        viewManager.register(ChannelUploadsView.class, MobileChannelUploadsActivity.class, MobileBrowseActivity.class);
        // Reuse the live player task (same engine/session) whenever a screen asks to open the
        // player again, e.g. launcher/Splash after Home background audio.
        viewManager.setPlayerTaskBringer(() -> MiniPlayerTasks.bringExistingPlayerToFront(this));
        // E-20: the TV AddDevice ("link with TV code") and WebBrowser screens are not exposed on
        // the phone (Cast has its own code path; links go to Custom Tabs via Utils.openLink).
    }

    /** Lifecycle callbacks with empty defaults, so callers override only what they need. */
    private abstract static class ActivityStartedCallback implements Application.ActivityLifecycleCallbacks {
        @Override public void onActivityCreated(Activity activity, Bundle savedInstanceState) {}
        @Override public void onActivityResumed(Activity activity) {}
        @Override public void onActivityPaused(Activity activity) {}
        @Override public void onActivityStopped(Activity activity) {}
        @Override public void onActivitySaveInstanceState(Activity activity, Bundle outState) {}
        @Override public void onActivityDestroyed(Activity activity) {}
    }
}
