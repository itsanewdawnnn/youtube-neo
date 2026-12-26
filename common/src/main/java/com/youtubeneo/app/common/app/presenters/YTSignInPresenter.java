package com.youtubeneo.app.common.app.presenters;

import android.annotation.SuppressLint;
import android.content.Context;

import com.youtubeneo.mediaserviceinterfaces.ServiceManager;
import com.youtubeneo.sharedutils.helpers.MessageHelpers;
import com.youtubeneo.sharedutils.mylogger.Log;
import com.youtubeneo.sharedutils.rx.RxHelper;
import com.youtubeneo.app.common.app.presenters.dialogs.AccountSelectionPresenter;
import com.youtubeneo.app.common.app.views.SignInView;
import com.youtubeneo.youtubeapi.auth.V2.DeviceCodePollPolicy;
import com.youtubeneo.youtubeapi.auth.V2.DeviceCodeSessionStore;
import com.youtubeneo.youtubeapi.service.YouTubeServiceManager;

import io.reactivex.disposables.Disposable;

public class YTSignInPresenter extends SignInPresenter {
    private static final String TAG = YTSignInPresenter.class.getSimpleName();
    private static final String SIGN_IN_URL = "https://yt.be/activate"; // 18+, no search history
    private static final String QR_SIGN_IN_URL = "https://youtube.com/qr/activate/";
    //private static final String SIGN_IN_URL = "https://youtube.com/tv/activate"; // 18+, no search history
    //private static final String SIGN_IN_URL = "https://youtube.com/activate"; // age restricted, supports search history
    @SuppressLint("StaticFieldLeak")
    private static YTSignInPresenter sInstance;
    private final ServiceManager mService;
    private Disposable mSignInAction;
    /** Set when a detached sign-in completes; consumed by the restored sign-in screen. */
    private boolean mCompletedInBackground;

    /**
     * Phone-flavor hook used to bring the app back when sign-in completes while the sign-in
     * screen is no longer attached (background completion). Set by the phone application.
     */
    public static Runnable sReturnToAppHook;

    private YTSignInPresenter(Context context) {
        super(context);
        mService = YouTubeServiceManager.instance();
    }

    public static YTSignInPresenter instance(Context context) {
        if (sInstance == null) {
            sInstance = new YTSignInPresenter(context);
        }

        sInstance.setContext(context);

        return sInstance;
    }

    public void unhold() {
        RxHelper.disposeActions(mSignInAction);
        mSignInAction = null;
        mCompletedInBackground = false;
        detachView();
        sInstance = null;
    }

    /** True while the device-code poll is still active (also across a configuration change). */
    @Override
    public boolean isSignInRunning() {
        return mSignInAction != null && !mSignInAction.isDisposed();
    }

    @Override
    public boolean hasPendingSignIn() {
        return DeviceCodeSessionStore.hasValidSession(System.currentTimeMillis());
    }

    @Override
    public boolean consumeCompletedInBackground() {
        boolean completed = mCompletedInBackground;
        mCompletedInBackground = false;
        return completed;
    }

    /**
     * Phone startup hook: if app was killed while the device-code sign-in was pending, keep
     * polling in the background so approval still completes and the user gets the return
     * notification/activity. Safe to call repeatedly; never starts a second poll.
     */
    public void resumePendingSignInIfNeeded() {
        if (!isSignInRunning() && hasPendingSignIn()) {
            mCompletedInBackground = false;
            updateUserCode();
        }
    }

    @Override
    public void onViewDestroyed() {
        super.onViewDestroyed();
        unhold();
    }

    @Override
    public void onViewInitialized() {
        super.onViewInitialized();
        RxHelper.disposeActions(mSignInAction);
        mSignInAction = null;
        mCompletedInBackground = false;
        updateUserCode();
    }

    @Override
    public void onActionClicked() {
        if (getView() != null) {
            getView().close();
        }
    }

    private void updateUserCode() {
        mSignInAction = mService.getSignInService().signInObserve()
                .subscribe(
                        userCode -> {
                            SignInView view = getView();
                            if (view != null) {
                                view.showCode(userCode, SIGN_IN_URL, QR_SIGN_IN_URL + userCode.replace(" ", "-"));
                            }
                        },
                        error -> {
                            Log.e(TAG, "Sign in error: %s", error.getMessage());
                            SignInView view = getView();
                            if (view != null) {
                                view.showCode(error.getMessage(), "");
                            } else if (!isUserCancellation(error.getMessage())) {
                                // The phone's sign-in screen may have been left: don't fail silently.
                                // A cancellation/expiry after leaving the screen needs no toast.
                                MessageHelpers.showLongMessage(getContext(), error.getMessage());
                            }
                        },
                        () -> {
                            // Success
                            SignInView view = getView();
                            if (view != null) {
                                view.close();
                            } else {
                                // The sign-in screen is gone (the system recreated/destroyed it, or
                                // the flow completed while the app was backgrounded): remember the
                                // completion for a restored screen, and bring the app back via the
                                // phone flavor's hook. Completion was validated by the token exchange.
                                mCompletedInBackground = true;
                                if (sReturnToAppHook != null) {
                                    try {
                                        sReturnToAppHook.run();
                                    } catch (RuntimeException ignored) {
                                        // Best effort; the user can switch back manually.
                                    }
                                }
                            }

                            // Don't pop a picker over whatever is on screen when the phone flow
                            // completed in the background; the user can switch accounts later.
                            // On TV (no return hook) keep the existing multi-account picker.
                            java.util.List<com.youtubeneo.mediaserviceinterfaces.oauth.Account> accounts =
                                    mService.getSignInService().getAccounts();
                            boolean multiple = accounts != null && accounts.size() > 1;
                            if (view != null || (multiple && sReturnToAppHook == null)) {
                                AccountSelectionPresenter.instance(getContext()).show(true);
                            }
                        }
                 );
    }

    private static boolean isUserCancellation(String message) {
        return message != null && (message.contains(DeviceCodePollPolicy.ERROR_ACCESS_DENIED)
                || message.contains(DeviceCodePollPolicy.ERROR_EXPIRED_TOKEN));
    }

    public void start() {
        super.start();
        RxHelper.disposeActions(mSignInAction);
    }
}
