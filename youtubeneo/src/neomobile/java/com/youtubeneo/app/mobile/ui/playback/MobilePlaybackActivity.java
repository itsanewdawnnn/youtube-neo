package com.youtubeneo.app.mobile.ui.playback;

import android.app.PendingIntent;
import android.app.PictureInPictureParams;
import android.app.RemoteAction;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.util.Log;
import android.util.Rational;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.OrientationEventListener;
import android.view.View;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.RequiresApi;
import androidx.core.content.ContextCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.Lifecycle;

import com.youtubeneo.app.common.app.models.data.Video;
import com.youtubeneo.app.common.app.models.playback.controllers.VideoLoaderController;
import com.youtubeneo.app.common.app.presenters.PlaybackPresenter;
import com.youtubeneo.app.common.prefs.GeneralData;
import com.youtubeneo.app.common.prefs.PlayerData;
import com.youtubeneo.app.mobile.ui.base.AppLifecycleTracker;
import com.youtubeneo.app.mobile.ui.browse.MobileBrowseActivity;
import com.youtubeneo.app.mobile.ui.prefs.MobileThemePrefs;
import com.youtubeneo.app.mobile.ui.base.ImmersiveBars;
import com.youtubeneo.app.mobile.ui.miniplayer.MiniPlayerPolicy;
import com.youtubeneo.app.mobile.ui.miniplayer.MiniPlayerState;
import com.youtubeneo.app.mobile.ui.miniplayer.MiniPlayerTasks;
import java.util.Collections;
import com.youtubeneo.app.tv.R;
import com.youtubeneo.app.tv.ui.playback.PlaybackActivity;

/**
 * Phone playback host for the neomobile flavor.
 *
 * Reuses the shared {@link PlaybackActivity} (the whole player — engine, controls, PIP —
 * is kept intact) and adds the phone behaviors: screen orientation by video type (Shorts lock
 * portrait, regular videos rotate freely for the upright strip layout) and touch-friendly
 * overlay handling (a tap on the faded player only reveals the controls — see
 * {@link MobilePlaybackFragment#interceptPlayerTouch}).
 *
 * Known limitation: orientation is decided when the activity is created / re-entered, so a
 * single player session that crosses a Short/regular-video boundary (e.g. autoplay) keeps
 * the first video's orientation until the activity is recreated.
 */
public class MobilePlaybackActivity extends PlaybackActivity {
    private MobilePlaybackFragment mMobileFragment;
    // Full-screen button (#46): the orientation it forced, and a sensor watch that hands rotation
    // back to the device once the phone is physically turned to match.
    private int mForcedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED;
    private OrientationEventListener mOrientationWatch;
    // Hidden system bars (#47): how long a rotation takes to settle, and how long to wait before
    // hiding bars the system has shown again (so a ROM that keeps showing them isn't a tight loop).
    private static final long ROTATION_SETTLE_MS = 600;
    private static final long REHIDE_DELAY_MS = 300;
    private final Runnable mReassertFullscreen = this::reassertFullscreen;
    private final ImmersiveBars.OverVideo mSystemBars = new ImmersiveBars.OverVideo();
    private boolean mThemeNight;
    private boolean mThemePureBlack;
    /** Set by the floating Mini Player's gear action; shown once the player leaves PiP. */

    @Override
    protected void attachBaseContext(Context newBase) {
        // Match every other phone screen: resolve resources against the in-app Theme pref.
        super.attachBaseContext(MobileThemePrefs.wrap(newBase));
    }

    /**
     * The player extends the TV MotherActivity, whose 10-foot density scaling shrinks or grows
     * every dp on the phone based on screen resolution. Phone screens (MobileActivity) use the
     * real display density; the player does the same so its dp sizes match the rest of the app
     * and the YouTube mobile web reference.
     */
    @Override
    protected boolean shouldRestoreRealDensity() {
        return true;
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mThemeNight = MobileThemePrefs.isNight(this);
        mThemePureBlack = MobileThemePrefs.isPureBlack(this);


        Fragment fragment =
                getSupportFragmentManager().findFragmentByTag(getString(R.string.playback_tag));
        if (fragment instanceof MobilePlaybackFragment) {
            mMobileFragment = (MobilePlaybackFragment) fragment;
        }

        applyOrientationForCurrentVideo();
        watchSystemBars();
        registerBackCallback();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (intent != null) {
            setIntent(intent);
        }
        mSlideUpPending = intent != null && intent.getBooleanExtra(MiniPlayerTasks.EXTRA_EXPAND, false);
        applyOrientationForCurrentVideo();
    }

    /**
     * Swipe down in full screen: leave full screen. Upright full screen drops back to the strip;
     * landscape returns to portrait.
     */
    public void exitFullscreenBySwipe() {
        if (mMobileFragment != null && mMobileFragment.isUprightFullscreen()) {
            mMobileFragment.setUprightFullscreen(false);
            return;
        }
        if (getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE) {
            toggleFullscreen();
        }
    }

    /**
     * Phone Back UX (issue #23): pressing Back leaves the video for good.
     *
     * The shared {@link PlaybackActivity#finish()} keeps the player engine alive on Back when
     * background audio is on (the phone default, {@code BACKGROUND_MODE_SOUND}) and navigates to
     * the player's "parent view". That left audio playing after Back and parked a still-running
     * player activity beneath the channel page — pressing Back on the channel then revealed the
     * live player again, a channel↔player loop. Here we instead stop playback and finish the
     * player ({@link #finishReally()}), so Back drops back to the previous screen with no lingering
     * audio and nothing to loop into.
     *
     * Left to the base class:
     * - PIP (either already in PIP, or the user picked {@code BACKGROUND_MODE_PIP}) — Back should
     *   enter/keep PIP, an explicit opt-in feature, not be hijacked into a stop.
     * - Home / lock-screen background audio — that runs through onUserLeaveHint/onStop, a different
     *   path that this override doesn't touch, so listening with the screen off still works.
     */
    @Override
    public void onBackPressed() {
        handleBack("onBackPressed");
    }

    /**
     * Back can arrive two ways: the legacy {@link #onBackPressed()}, or (predictive back, target
     * SDK 33+/Android 14+) the AndroidX dispatcher, which does NOT call a subclass's
     * onBackPressed override — it runs enabled callbacks and otherwise falls back to the
     * platform's own onBackPressed. Registering a callback makes both routes share this logic.
     */
    private void registerBackCallback() {
        mBackCallback = new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                handleBack("dispatcher");
            }
        };
        getOnBackPressedDispatcher().addCallback(this, mBackCallback);
    }

    private OnBackPressedCallback mBackCallback;

    private void handleBack(String source) {
        boolean pipMode = getPlayerData().getBackgroundMode() == PlayerData.BACKGROUND_MODE_PIP;
        boolean inPip = isInPipMode();
        if (inPip) {
            Log.d(TAG_MINI, "Back(" + source + "): already in PiP window -> base");
            // The base class must run without this callback re-entering handleBack().
            mBackCallback.setEnabled(false);
            try {
                super.onBackPressed();
            } finally {
                mBackCallback.setEnabled(true);
            }
            return;
        }

        if (mMobileFragment != null && mMobileFragment.isUprightFullscreen()) {
            mMobileFragment.setUprightFullscreen(false); // Back leaves upright full-screen first
            return;
        }

        PlaybackPresenter presenter = PlaybackPresenter.instance(this);
        Video video = presenter.getVideo();
        // The in-app mini-player (Back / swipe down) is always available; the Mini Player mode
        // setting only chooses between a floating PiP window and background audio on Home.
        boolean enabled = true;
        boolean hasVideo = video != null;
        boolean shorts = video != null && video.isShorts;
        boolean engine = presenter.isEngineInitialized();
        boolean minimise = MiniPlayerPolicy.shouldMinimise(enabled, hasVideo, shorts, false, engine);
        if (!minimise && pipMode && !shorts) {
            // Mini-player off (or no live engine) with Background mode = PiP: the base class
            // enters PiP on Back, as it always did.
            Log.d(TAG_MINI, "Back(" + source + "): enabled=" + enabled + " bgModePip -> base (PiP)");
            mBackCallback.setEnabled(false);
            try {
                super.onBackPressed();
            } finally {
                mBackCallback.setEnabled(true);
            }
            return;
        }
        Log.d(TAG_MINI, "Back(" + source + "): enabled=" + enabled + " hasVideo=" + hasVideo
                + " shorts=" + shorts + " engineInit=" + engine + " bgMode="
                + getPlayerData().getBackgroundMode() + " -> " + (minimise ? "minimise" : "finishReally"));
        if (minimise) {
            minimise();
            return;
        }

        finishReally();
    }

    private static final String TAG_MINI = "MiniPlayer";

    /**
     * Mini-player (#96): collapse this player to the bar (detach the Activity UI and finish it;
     * the engine stays alive in the retained playback session, blocked as for PiP / background
     * audio) and reveal the browse screen as it was left. The browse screens then show the bar.
     * With no browse task listed (opened by a link) Home is started.
     */
    private void minimise() {
        if (mSlidingDown) {
            return; // a second Back during the slide or drag
        }
        startMinimise();
    }

    /** Park the player and slide it out; shared by Back and the committed swipe-down gesture. */
    private void startMinimise() {
        if (MiniPlayerState.isMinimised()) {
            return;
        }
        MiniPlayerState.setMinimised(true);
        if (mMobileFragment != null) {
            mMobileFragment.blockEngine(true);
        }
        com.youtubeneo.app.common.app.views.ViewManager viewManager = getViewManager();
        if (viewManager != null) {
            viewManager.removeTop(this);
        }
        slideDownThen(() -> {
            if (mMobileFragment != null) {
                VideoLoaderController preloader = PlaybackPresenter.instance(this).getController(VideoLoaderController.class);
                if (preloader != null) {
                    preloader.cancelBackgroundPreloads();
                }
                mMobileFragment.detachForMiniPlayer();
            }
            finishMinimised();
            MiniPlayerTasks.bringBrowseForward(this);
            suppressSystemTransition();
        });
    }

    private void finishMinimised() {
        mFinishingForReal = false;
        super.finishReally();
    }

    // ---- Swipe down to mini-player -------------------------------------------------------------

    /** Starts a swipe-down drag on the regular portrait player; false when it can't collapse. */
    public boolean beginCollapseDrag() {
        if (mSlidingDown || isFinishing() || isInPipMode()) {
            return false;
        }
        android.view.Window window = getWindow();
        if (window == null || window.getDecorView() == null) {
            return false;
        }
        View decor = window.getDecorView();
        int height = decor.getHeight();
        if (height <= 0) {
            return false;
        }
        decor.animate().cancel();
        mDragDecor = decor;
        mDragHeight = height;
        mSlidingDown = true;
        return true;
    }

    /** Follows the finger: the whole player slides down with the drag. */
    public void dragCollapse(float translationY) {
        if (!mSlidingDown || mDragDecor == null) {
            return;
        }
        mDragDecor.setTranslationY(Math.max(0f, Math.min(translationY, mDragHeight)));
    }

    /** Ends the drag: commit runs the same minimise as Back; cancel springs back to place. */
    public void endCollapseDrag(boolean commit) {
        if (!mSlidingDown) {
            return;
        }
        if (commit) {
            startMinimise();
            return;
        }
        mSlidingDown = false;
        View decor = mDragDecor;
        mDragDecor = null;
        mDragHeight = 0;
        if (decor == null) {
            return;
        }
        decor.animate().cancel();
        decor.animate().translationY(0)
                .setDuration(SPRING_BACK_MS)
                .setInterpolator(new android.view.animation.DecelerateInterpolator())
                .start();
    }

    @Override
    protected void onFinishParentView() {
    }

    private static final long SLIDE_MS = 220;
    private static final long SPRING_BACK_MS = 200;
    private boolean mSlidingDown;
    private View mDragDecor;
    private int mDragHeight;
    private boolean mSlideUpPending;

    /**
     * The system task animation (a sideways slide on Samsung / WM Shell) can't be replaced by an
     * app, so the player slides itself down off screen first, and the task switch then only shows
     * the browse screen arriving (#96). Duration scales with the remaining distance so a committed
     * drag continues smoothly from where the finger left it.
     */
    private void slideDownThen(Runnable then) {
        android.view.Window window = getWindow();
        if (window == null || window.getDecorView() == null) {
            mSlidingDown = false;
            if (then != null) {
                then.run();
            }
            return;
        }
        View decor = window.getDecorView();
        int height = decor.getHeight();
        if (height <= 0) {
            mSlidingDown = false;
            if (then != null) {
                then.run();
            }
            return;
        }
        mSlidingDown = true;
        float remaining = Math.max(0f, height - decor.getTranslationY()) / height;
        long duration = Math.max(80L, (long) (SLIDE_MS * Math.max(0.25f, remaining)));
        decor.animate().cancel();
        decor.animate().translationY(height).setDuration(duration)
                .setInterpolator(new android.view.animation.DecelerateInterpolator())
                .withEndAction(() -> {
                    mSlidingDown = false;
                    then.run();
                }).start();
    }

    /** Play the entry slide-up once, when the bar asked to expand (see onNewIntent / onResume). */
    private void slideUpIfRequested() {
        android.view.Window window = getWindow();
        if (window == null) {
            return;
        }
        View decor = window.getDecorView();
        if (decor == null) {
            return;
        }
        decor.animate().cancel();
        int height = decor.getHeight();
        if (mSlideUpPending && height > 0) {
            decor.setTranslationY(height);
            decor.animate().translationY(0).setDuration(SLIDE_MS)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
        } else {
            decor.setTranslationY(0);
        }
        mSlideUpPending = false;
    }

    private void resetSlide() {
        android.view.Window window = getWindow();
        if (window == null) {
            mSlidingDown = false;
            return;
        }
        View decor = window.getDecorView();
        if (decor == null) {
            mSlidingDown = false;
            return;
        }
        decor.animate().cancel();
        decor.setTranslationY(0);
        mDragDecor = null;
        mDragHeight = 0;
        mSlidingDown = false;
    }

    @SuppressWarnings("deprecation")
    private void suppressSystemTransition() {
        try {
            if (android.os.Build.VERSION.SDK_INT >= 34) {
                overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0);
            } else {
                overridePendingTransition(0, 0);
            }
        } catch (RuntimeException ignored) {
            // cosmetic only
        }
    }

    @Override
    protected void onStop() {
        // Background audio must survive every way the UI leaves the foreground, not only
        // onUserLeaveHint (Home). Recents/Overview and some OEMs deliver onStop without it; the
        // fragment's onStop would then see an unblocked engine and release the player (audio
        // stops). Decide from the Activity lifecycle before the fragment is stopped.
        boolean soundMode = getPlayerData().getBackgroundMode() == PlayerData.BACKGROUND_MODE_SOUND;
        if (PlaybackLifecyclePolicy.shouldKeepEngineOnStop(soundMode, isFinishing(), isInPipMode(),
                MiniPlayerState.isMinimised(), AppLifecycleTracker.hasOtherStartedActivity(),
                getViewManager().isNewViewPending())) {
            if (mMobileFragment != null) {
                mMobileFragment.blockEngine(true);
            }
            getViewManager().blockTop(this);
            Log.d(TAG_MINI, "player onStop: background guard keeps playback session");
        }
        Log.d(TAG_MINI, "player onStop: minimised=" + MiniPlayerState.isMinimised() + " finishing="
                + isFinishing() + " engineBlocked=" + PlaybackPresenter.instance(this).isEngineBlocked()
                + " engineInit=" + PlaybackPresenter.instance(this).isEngineInitialized());
        resetSlide(); // parked / stopped: never leave the player offset
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        Log.d(TAG_MINI, "player onDestroy: minimised=" + MiniPlayerState.isMinimised() + " finishing=" + isFinishing());
        super.onDestroy();
    }

    /**
     * Leaving the app (Home / app switch) while a video plays shows the Mini Player (a resizable
     * Picture-in-Picture window) by default, instead of switching straight to background audio.
     * Audio Only mode keeps the old background-audio behaviour. In-app navigation (a new view or
     * another app activity) and the minimised in-app bar keep their own paths.
     */
    @Override
    public void onUserLeaveHint() {
        if (MiniPlayerState.isMinimised() || isBackPressed() || isFinishing() || isInPipMode()
                || getViewManager().isNewViewPending()
                || AppLifecycleTracker.hasOtherStartedActivity()) {
            return;
        }
        PlaybackPresenter presenter = PlaybackPresenter.instance(this);
        Video video = presenter.getVideo();
        boolean miniMode = true;
        boolean pipSupported = Build.VERSION.SDK_INT >= 24
                && getPackageManager().hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE);
        if (Build.VERSION.SDK_INT >= 24 && pipSupported
                && MiniPlayerPolicy.shouldShowFloatingMiniPlayer(miniMode, video != null,
                        presenter.isEngineInitialized(), pipSupported, presenter.getPlayWhenReady(), false)
                && enterMiniPlayerPip()) {
            if (mMobileFragment != null) {
                mMobileFragment.blockEngine(true);
            }
            getViewManager().blockTop(this);
            Log.d(TAG_MINI, "onUserLeaveHint: entering floating Mini Player (PiP)");
            return;
        }
        // PiP is unavailable or was not entered: fall back to background audio only, so the
        // video track is released and only audio keeps downloading/playing.
        if (mMobileFragment != null
                && getPlayerData().getBackgroundMode() == PlayerData.BACKGROUND_MODE_SOUND) {
            mMobileFragment.setVideoTrackEnabled(false);
            VideoLoaderController videoLoader = presenter.getController(VideoLoaderController.class);
            if (videoLoader != null) {
                videoLoader.cancelBackgroundPreloads();
            }
        }
        super.onUserLeaveHint();
    }

    /** Enters PiP with the video's aspect ratio, seamless resize and a settings action. */
    @RequiresApi(Build.VERSION_CODES.N)
    @SuppressWarnings("deprecation")
    private boolean enterMiniPlayerPip() {
        try {
            if (Build.VERSION.SDK_INT < 26) {
                enterPictureInPictureMode();
                return true;
            }
            PictureInPictureParams.Builder params = new PictureInPictureParams.Builder();
            params.setAspectRatio(miniPlayerAspectRatio());
            if (Build.VERSION.SDK_INT >= 31) {
                params.setSeamlessResizeEnabled(true);
                params.setAutoEnterEnabled(false);
            }
            if (Build.VERSION.SDK_INT >= 26 && !enterPictureInPictureMode(params.build())) {
                Log.d(TAG_MINI, "enterMiniPlayerPip: system refused PiP");
                return false;
            }
            return true;
        } catch (RuntimeException e) {
            Log.d(TAG_MINI, "enterMiniPlayerPip failed: " + e);
            return false;
        }
    }

    /** Legal PiP aspect ratio (~0.42..2.39) taken from the video frame (16:9 fallback). */
    @RequiresApi(Build.VERSION_CODES.LOLLIPOP)
    private Rational miniPlayerAspectRatio() {
        float ratio = mMobileFragment != null ? mMobileFragment.videoAspectRatio() : 16f / 9f;
        if (Float.isNaN(ratio) || Float.isInfinite(ratio) || ratio <= 0f) {
            ratio = 16f / 9f;
        }
        ratio = Math.max(0.42f, Math.min(2.39f, ratio));
        return new Rational(Math.round(ratio * 1000), 1000);
    }

    private boolean mFinishingForReal;

    /**
     * Closing the player (Back with the mini-player off, bar close, PiP dismiss): the base class
     * relaunches the "parent view" from this activity. This task only holds the player, so that
     * launch would land the parent inside it. When a browse task exists, suppress the launch (see
     * {@link #startActivity}) and bring that task forward instead.
     */
    @Override
    public void finishReally() {
        boolean hasBrowseTask = MiniPlayerTasks.hasBrowseTask(this);
        boolean hasTabRequest = MobileBrowseActivity.hasPendingTabRequest();
        Log.d(TAG_MINI, "finishReally(): browseTask=" + hasBrowseTask + " tabRequest=" + hasTabRequest);
        MiniPlayerState.setMinimised(false);
        mFinishingForReal = hasBrowseTask || hasTabRequest;
        super.finishReally();
        if (mFinishingForReal) {
            MiniPlayerTasks.bringBrowseForward(this);
        }
    }

    @Override
    public void startActivity(Intent intent, Bundle options) {
        if (mFinishingForReal
                && (intent.getComponent() == null
                    || !MobilePlaybackActivity.class.getName().equals(intent.getComponent().getClassName()))) {
            return;
        }
        super.startActivity(intent, options);
    }

    /**
     * PIP fix (#33): don't relaunch Home when the player drops into PIP.
     *
     * The shared base launches the parent activity here. On the phone, Home
     * ({@code MobileBrowseActivity}) is {@code singleTask} and already sits at the root of this
     * task, so it is revealed automatically the moment the player pins to a PIP window. Relaunching
     * it races with that task-pinning transition and can clear the player out of the task — the
     * player is destroyed, its engine released, and the pop-up shows Home instead of the video.
     *
     * We still do the one thing {@code startParentView} does that matters here: drop the player
     * from the ViewManager stack, so returning from PIP resolves correctly.
     */
    @Override
    protected void startParentViewOnPip() {
        getViewManager().removeTop(this);
    }

    /**
     * PIP audio-leak fix: stop playback when the PIP window is dismissed (the X).
     *
     * Entering PIP calls {@code blockEngine(true)} so the ExoPlayer survives the activity being
     * stopped — that's what keeps the video playing in the pop-up ({@code maybeReleasePlayer()}
     * deliberately no-ops while the engine is blocked). But closing the PIP window does NOT finish
     * this activity: the overridden {@link PlaybackActivity#finish()} treats a blocked engine as
     * "keep playing", so the activity just parks in the stopped state ({@code onStop} runs with
     * {@code isFinishing() == false} and no {@code onDestroy}) and the blocked engine keeps
     * playing audio behind the now-closed window.
     *
     * The reliable discriminator (verified on device) is the lifecycle state when PIP mode ends:
     * dismissing the window delivers {@code onPictureInPictureModeChanged(false)} while the activity
     * is only CREATED (stopped, not returning to the foreground); expanding PIP back to fullscreen
     * delivers it at STARTED/RESUMED. So on the dismiss case we unblock the engine and finish for
     * real ({@link #finishReally()} releases the now-unblocked player and tears the activity down).
     * Screen-off / Home background audio in {@code BACKGROUND_MODE_SOUND} never enters PIP, so this
     * path doesn't touch it.
     */
    @Override
    public void onPictureInPictureModeChanged(boolean isInPictureInPictureMode) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode);

        if (!isInPictureInPictureMode) {
            if (!getLifecycle().getCurrentState().isAtLeast(Lifecycle.State.STARTED)) {
                if (mMobileFragment != null) {
                    mMobileFragment.blockEngine(false);
                }
                finishReally();
            } else {
            }
        }
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        // Back closes an open Modern settings / More videos sheet (#46). Caught here, before the
        // player's own key handling, which would otherwise treat Back as leaving the video.
        if (event.getKeyCode() == KeyEvent.KEYCODE_BACK && mMobileFragment != null
                && mMobileFragment.isModernSheetOpen()) {
            if (event.getAction() == KeyEvent.ACTION_UP) {
                mMobileFragment.closeModernSheet();
            }
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        // While the overlay is faded out its buttons are still hit-testable (Leanback hides by
        // alpha, not visibility) — consume the tap so it only reveals the controls instead of
        // pressing an invisible button.
        if (mMobileFragment != null && mMobileFragment.interceptPlayerTouch(event)) {
            return true;
        }

        return super.dispatchTouchEvent(event);
    }

    /**
     * Full-screen button (#46, Modern player styles): force landscape from portrait, or portrait
     * from landscape. Once the phone is physically turned to match, rotation goes back to the
     * sensor (if auto-rotate is on), so turning the phone back later works as usual. With
     * auto-rotate off, this button is the only way into landscape, and the forced orientation stays
     * until it's pressed again.
     */
    public void toggleFullscreen() {
        boolean portrait = getResources().getConfiguration().orientation == Configuration.ORIENTATION_PORTRAIT;
        if (mMobileFragment != null) {
            // Vertical video: upright full-screen instead of landscape bars (and back again).
            boolean vertical = mMobileFragment.isVideoVertical();
            VerticalFullscreenPolicy.Action action = VerticalFullscreenPolicy.onFullscreenButton(portrait,
                    vertical, mMobileFragment.isUprightFullscreen());
            Log.d("VerticalFs", "fullscreen tap: " + mMobileFragment.videoSizeDebug() + " vertical=" + vertical
                    + " portrait=" + portrait + " -> " + action);
            switch (action) {
                case ENTER_PORTRAIT_FULL:
                    mMobileFragment.setUprightFullscreen(true);
                    return;
                case EXIT_PORTRAIT_FULL:
                    mMobileFragment.setUprightFullscreen(false);
                    return;
                default:
                    break;
            }
        }
        mForcedOrientation = portrait
                ? ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                : ActivityInfo.SCREEN_ORIENTATION_PORTRAIT;
        setRequestedOrientation(mForcedOrientation);
        watchForMatchingOrientation();
    }

    private void watchForMatchingOrientation() {
        stopOrientationWatch();
        if (!isAutoRotateOn()) {
            return; // rotation lock: keep the forced orientation
        }
        mOrientationWatch = new OrientationEventListener(this) {
            @Override
            public void onOrientationChanged(int degrees) {
                if (degrees == ORIENTATION_UNKNOWN) {
                    return;
                }
                boolean physicalLandscape = (degrees >= 60 && degrees <= 120) || (degrees >= 240 && degrees <= 300);
                boolean physicalPortrait = degrees <= 30 || degrees >= 330;
                boolean matches = mForcedOrientation == ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                        ? physicalLandscape : physicalPortrait;
                if (matches) {
                    releaseForcedOrientation();
                }
            }
        };
        if (mOrientationWatch.canDetectOrientation()) {
            mOrientationWatch.enable();
        } else {
            mOrientationWatch = null;
        }
    }

    private void releaseForcedOrientation() {
        stopOrientationWatch();
        mForcedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED;
        applyOrientationForCurrentVideo();
    }

    private void stopOrientationWatch() {
        if (mOrientationWatch != null) {
            mOrientationWatch.disable();
            mOrientationWatch = null;
        }
    }

    private boolean isAutoRotateOn() {
        return Settings.System.getInt(getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, 0) == 1;
    }

    /**
     * Hidden system bars over the player (#47): hide them again when focus comes back (shade or a
     * dialog closed) and after a rotation, which doesn't recreate this activity. See
     * {@link ImmersiveBars}. Not a MobileActivity, so this does what MobileActivity does there.
     */
    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            reapplyFullscreen();
        }
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        reapplyFullscreen();
        applyPhoneBars();
        // Again once the rotation has been laid out, and once it has settled: some ROMs (MIUI, a
        // Lenovo) show the status bar again as a rotation from portrait finishes.
        View decor = getWindow().getDecorView();
        decor.removeCallbacks(mReassertFullscreen);
        decor.post(mReassertFullscreen);
        decor.postDelayed(mReassertFullscreen, ROTATION_SETTLE_MS);
    }

    /**
     * Hide the bars again whenever the system reports them showing while the player has focus
     * (#47). Focus is lost while the notification shade or another screen is open, so those are
     * left alone. Bars peeking after a swipe aren't reported, so the swipe still works.
     */
    private void watchSystemBars() {
        View decor = getWindow().getDecorView();
        decor.setOnSystemUiVisibilityChangeListener(visibility -> {
            if ((visibility & View.SYSTEM_UI_FLAG_FULLSCREEN) == 0 && hasWindowFocus()) {
                decor.removeCallbacks(mReassertFullscreen);
                decor.postDelayed(mReassertFullscreen, REHIDE_DELAY_MS);
            }
        });
    }

    void reapplyFullscreen() {
        if (!isInPipMode()) {
            mSystemBars.update(this, videoFillsScreen(), false);
        }
    }

    private void reassertFullscreen() {
        if (!isInPipMode()) {
            mSystemBars.update(this, videoFillsScreen(), true);
        }
    }

    /**
     * Landscape or upright full screen: the bars hide then even with Fullscreen mode off (#148).
     * Not in split screen, where a "landscape" window can be the top half of an upright phone.
     */
    private boolean videoFillsScreen() {
        if (Build.VERSION.SDK_INT >= 24 && isInMultiWindowMode()) {
            return false;
        }
        return getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE
                || (mMobileFragment != null && mMobileFragment.isUprightFullscreen());
    }

    @Override
    protected void onPause() {
        getWindow().getDecorView().animate().cancel(); // never leave a slide running while paused
        // An uncommitted swipe-down drag must not leave the player offset when paused.
        if (mSlidingDown && !MiniPlayerState.isMinimised() && !isFinishing()) {
            resetSlide();
        }
        super.onPause();
        stopOrientationWatch();
    }

    @Override
    protected void onResume() {
        super.onResume();
        // The theme may have been changed on Settings while the player was in the background.
        // Never recreate here: destroying the activity releases the player and interrupts
        // playback. Refresh the panel/sheet colours and system bars in place instead.
        boolean night = MobileThemePrefs.isNight(this);
        boolean pureBlack = MobileThemePrefs.isPureBlack(this);
        if (night != mThemeNight || pureBlack != mThemePureBlack) {
            mThemeNight = night;
            mThemePureBlack = pureBlack;
            if (mMobileFragment != null) {
                mMobileFragment.refreshTheme();
            }
        }
        MiniPlayerState.setMinimised(false); // expanded (bar tap, notification, new video)
        slideUpIfRequested();
        reapplyFullscreen();
        applyPhoneBars();
        if (mForcedOrientation != ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED) {
            watchForMatchingOrientation();
        }
    }

    /**
     * System bars for the phone player: Shorts always get a dark bottom bar (like YouTube),
     * while the portrait regular-video page follows the app theme below the video strip.
     */
    void applyPhoneBars() {
        if (isFinishing() || isInPipMode()) {
            return;
        }
        boolean portrait = getResources().getConfiguration().orientation == Configuration.ORIENTATION_PORTRAIT;
        Video video = PlaybackPresenter.instance(this).getVideo();
        boolean shorts = video != null && video.isShorts;
        boolean light = !MobileThemePrefs.isNight(this);
        WindowInsetsControllerCompat controller =
                WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        if (Build.VERSION.SDK_INT >= 21) {
            getWindow().setStatusBarColor(0xFF000000);
        }
        controller.setAppearanceLightStatusBars(false);
        if (shorts) {
            if (Build.VERSION.SDK_INT >= 21) {
                getWindow().setNavigationBarColor(0xFF0F0F0F);
            }
            controller.setAppearanceLightNavigationBars(false);
        } else if (portrait && !GeneralData.instance(this).isFullscreenModeEnabled()) {
            boolean lightNav = light && Build.VERSION.SDK_INT >= 26;
            if (Build.VERSION.SDK_INT >= 21) {
                getWindow().setNavigationBarColor(lightNav
                        ? ContextCompat.getColor(this, R.color.mobile_background)
                        : 0xFF000000);
            }
            controller.setAppearanceLightNavigationBars(lightNav);
        } else {
            if (Build.VERSION.SDK_INT >= 21) {
                getWindow().setNavigationBarColor(0xFF000000);
            }
            controller.setAppearanceLightNavigationBars(false);
        }
    }

    void applyOrientationForCurrentVideo() {
        Video video = PlaybackPresenter.instance(this).getVideo();

        if (video != null && video.isShorts) {
            // Shorts are 9:16 — lock to portrait so they fill the screen.
            stopOrientationWatch();
            mForcedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED;
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        } else {
            // Regular videos rotate freely: landscape = full-screen, upright = 16:9 strip with
            // the up-next panel below (MobilePlaybackFragment.applyMobileLayout). The manifest
            // lists "orientation" in configChanges, so rotation never recreates the activity
            // (no rebuffer) — the fragment just re-applies constraints.
            // A full-screen button press (#46) keeps its forced orientation across videos.
            setRequestedOrientation(mForcedOrientation != ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                    ? mForcedOrientation : (Build.VERSION.SDK_INT >= 18
                            ? ActivityInfo.SCREEN_ORIENTATION_FULL_USER
                            : ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED));
        }
    }
}
