package com.youtubeneo.app.mobile.ui.base;

import android.content.Context;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.os.Build;
import android.os.Bundle;
import android.util.DisplayMetrics;
import android.view.ViewGroup;

import androidx.annotation.Nullable;

import com.youtubeneo.app.common.app.presenters.PlaybackPresenter;
import com.youtubeneo.app.mobile.ui.miniplayer.MiniPlayerBar;
import com.youtubeneo.app.mobile.ui.miniplayer.MiniPlayerState;
import com.youtubeneo.app.mobile.ui.miniplayer.MiniPlayerTasks;
import com.youtubeneo.app.mobile.ui.playback.PlaybackLifecyclePolicy;

import com.youtubeneo.app.common.misc.MotherActivity;
import com.youtubeneo.app.mobile.ui.prefs.MobileThemePrefs;
import com.youtubeneo.app.tv.R;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.core.content.ContextCompat;

/**
 * Base for phone (neomobile) activities.
 *
 * Applies the AppCompat phone theme instead of MotherActivity's Leanback TV theme, and
 * restores the device's true display density (MotherActivity scales density for 10-foot
 * TV layouts, which makes everything tiny on a phone).
 *
 * Also forces the activity's {@link Configuration} uiMode bits to match the in-app
 * Theme pref. MotherActivity extends {@link androidx.fragment.app.FragmentActivity}
 * (not AppCompatActivity), so {@code AppCompatDelegate.setDefaultNightMode} does NOT
 * automatically drive uiMode/recreate here - we have to do it ourselves via
 * {@link #attachBaseContext}. SYSTEM leaves the inherited uiMode untouched (so the
 * system Settings -> Display -> Dark mode toggle still drives the app), LIGHT/DARK
 * force the corresponding bit.
 */
public abstract class MobileActivity extends MotherActivity {
    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(MobileThemePrefs.wrap(newBase));
    }

    @Override
    protected boolean shouldApplyFitSystemWindowsTheme() {
        return false;
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // Phone screens draw behind the system bars and let SystemBarInsets pad the content.
        // This avoids the translucent FitSystemWindows theme's grey scrim and keeps the status
        // bar the same colour as the app background on every screen.
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        restoreRealDensity();
        allowLandscapeOnTablets();
    }

    private MiniPlayerBar mMiniPlayerBar;

    /** Whether this screen shows the mini-player bar (#96) while a video is minimised. */
    protected boolean hostsMiniPlayer() {
        return false;
    }

    /** Optional container for the mini-player bar (e.g. above a bottom navigation). */
    @Nullable
    protected ViewGroup miniPlayerHost() {
        return null;
    }

    @Override
    protected void onPostCreate(@Nullable Bundle savedInstanceState) {
        super.onPostCreate(savedInstanceState);
        if (hostsMiniPlayer()) {
            mMiniPlayerBar = MiniPlayerBar.attach(this, miniPlayerHost());
        }
        // After the subclass's setContentView. A no-op unless the OS draws us edge-to-edge (#37).
        if (appliesSystemBarInsets()) {
            SystemBarInsets.apply(this);
        }
    }

    /** Whether {@link SystemBarInsets} pads this activity's content clear of the system bars. */
    protected boolean appliesSystemBarInsets() {
        return true;
    }

    /**
     * The content activities (browse/search/channel/sign-in) are locked to portrait in
     * the manifest - the right default on a phone. On a tablet (smallestWidth >= 600dp)
     * we want them to rotate so the {@code values-sw600dp-land} resources (4-column grids)
     * can apply. A runtime {@code setRequestedOrientation} overrides the manifest lock.
     *
     * Guarded on the activity actually being portrait-locked, so activities that opt into
     * {@code screenOrientation="behind"} (the settings dialog, playback) keep their own
     * orientation behaviour untouched.
     */
    private void allowLandscapeOnTablets() {
        boolean isTablet = getResources().getConfiguration().smallestScreenWidthDp >= 600;
        if (isTablet && getRequestedOrientation() == ActivityInfo.SCREEN_ORIENTATION_PORTRAIT) {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_USER);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        restoreRealDensity();
        if (mMiniPlayerBar != null) {
            mMiniPlayerBar.onResume();
        }
        ImmersiveBars.apply(this); // #47: shared hide path, with the swipe behaviour set first
        applyBarIconColors();
        // Register in the ViewManager activity stack (the TV LeanbackActivity does the same).
        // Without this the stack only tracks TV/Leanback activities, so the player's
        // startParentView() can't see a phone screen as its caller and falls back to Home.
        if (registersInViewStack()) {
            getViewManager().addTop(this);
            resumeBackgroundPlaybackIfNeeded();
        }
    }

    private boolean mResumingPlayer;

    /**
     * Returning to the app through Recents can bring the browse task forward while the player
     * task is still alive in the background (engine blocked, audio playing). Hand the user back
     * to the existing player instead of showing a screen that looks stopped. The player task is
     * moved to the front, so the same Activity/engine/session is reused; no new player is made.
     */
    private void resumeBackgroundPlaybackIfNeeded() {
        if (mResumingPlayer) {
            return;
        }
        PlaybackPresenter presenter = PlaybackPresenter.instance(this);
        if (!PlaybackLifecyclePolicy.shouldResumePlayerOnForeground(
                presenter.isEngineInitialized(), presenter.isEngineBlocked(),
                MiniPlayerState.isMinimised(), presenter.isInPipMode())) {
            return;
        }
        mResumingPlayer = true;
        if (!MiniPlayerTasks.bringExistingPlayerToFront(this)) {
            // The OS destroyed the player Activity while the retained session kept playing:
            // recreate the player screen; it adopts the live engine instead of starting over.
            MiniPlayerTasks.expandPlayer(this);
        }
    }

    @Override
    protected void onPause() {
        mResumingPlayer = false;
        if (mMiniPlayerBar != null) {
            mMiniPlayerBar.onPause();
        }
        super.onPause();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        // #47: the bars can come back while we're covered (shade, dialogs); hide them again.
        if (hasFocus) {
            ImmersiveBars.apply(this);
            applyBarIconColors();
        }
    }

    /**
     * Dark status and navigation bar icons on the light theme: nothing else asks for them, so
     * the default white icons vanished into the white background with Fullscreen mode off.
     */
    private void applyBarIconColors() {
        boolean lightTheme = hasThemedBarBackground()
                && (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                        != Configuration.UI_MODE_NIGHT_YES;
        // Dark status icons need API 23; dark navigation icons need API 26. On older
        // versions keep the bar dark so the default white icons stay visible.
        boolean lightStatus = lightTheme && Build.VERSION.SDK_INT >= 23;
        boolean lightNav = lightTheme && Build.VERSION.SDK_INT >= 26;
        WindowInsetsControllerCompat controller =
                WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        controller.setAppearanceLightStatusBars(lightStatus);
        controller.setAppearanceLightNavigationBars(lightNav);

        // Keep the system bars the same colour as the app background on themed screens so
        // there is no black navigation bar (with invisible icons) in light mode.
        if (hasThemedBarBackground() && Build.VERSION.SDK_INT >= 21) {
            int barColor = ContextCompat.getColor(this, R.color.mobile_background);
            getWindow().setStatusBarColor(lightStatus ? barColor : 0xFF000000);
            getWindow().setNavigationBarColor(lightNav ? barColor : 0xFF000000);
        }
    }

    /** False for screens whose system bars sit over video, which keeps the white icons. */
    protected boolean hasThemedBarBackground() {
        return true;
    }

    /**
     * Whether this activity is a navigation destination that belongs in the ViewManager's
     * activity stack. Transient overlays (the settings dialog) return {@code false}: adding them
     * makes them a Back target, so pressing Back on the player would relaunch the just-closed
     * dialog — the player's {@code finishReally() → startParentView()} walks this very stack and
     * would pop to the dialog sitting just under it. Mirrors TV, where AppDialogActivity extends
     * MotherActivity (no addTop), not LeanbackActivity.
     */
    protected boolean registersInViewStack() {
        return true;
    }

    @Override
    protected void initTheme() {
        setTheme(R.style.Theme_YouTubeNeo_Mobile);
    }

    protected void restoreRealDensity() {
        DisplayMetrics real = Resources.getSystem().getDisplayMetrics();
        DisplayMetrics dm = getResources().getDisplayMetrics();
        dm.density = real.density;
        dm.scaledDensity = real.scaledDensity;
        dm.densityDpi = real.densityDpi;
    }
}
