package com.youtubeneo.app.mobile.ui.signin;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.core.content.ContextCompat;
import android.Manifest;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import androidx.browser.customtabs.CustomTabsClient;
import androidx.browser.customtabs.CustomTabsIntent;
import androidx.fragment.app.Fragment;

import java.util.ArrayList;
import java.util.List;

import com.youtubeneo.mediaserviceinterfaces.data.MediaGroup;
import com.youtubeneo.mediaserviceinterfaces.oauth.Account;
import com.youtubeneo.sharedutils.mylogger.Log;
import com.youtubeneo.app.common.app.presenters.BrowsePresenter;
import com.youtubeneo.app.common.app.presenters.SignInPresenter;
import com.youtubeneo.app.common.app.presenters.YTSignInPresenter;
import com.youtubeneo.app.common.app.views.SignInView;
import com.youtubeneo.app.mobile.ui.dialogs.MobileAppDialogActivity;
import com.youtubeneo.app.tv.R;
import com.youtubeneo.youtubeapi.auth.V2.DeviceCodePollPolicy;
import com.youtubeneo.youtubeapi.service.YouTubeServiceManager;
import com.youtubeneo.youtubeapi.service.internal.YouTubeAccountManager;

/**
 * Single-phone sign-in screen. Implements {@link SignInView}, driven directly by
 * {@link YTSignInPresenter}.
 *
 * The device-code flow is mandatory for this app: it is the only flow that yields
 * InnerTube-compatible credentials, and Google blocks OAuth inside embedded WebViews. Google's
 * device-connection page still requires the user to approve the account/code; the app cannot
 * skip that server-side consent step. To keep the phone flow short, the code is prefilled into
 * the URL and opened automatically in an in-app Chrome Custom Tab as soon as it arrives: the
 * user only taps Sign in, approves in Google's page, and the poll finishes the sign-in.
 */
public class MobileSignInFragment extends Fragment implements SignInView {
    private static final String TAG = MobileSignInFragment.class.getSimpleName();
    private SignInPresenter mPresenter;
    private View mTitleView;
    private TextView mStatusView;
    /** Waiting card (spinner + status) and the "what happens next" steps card. */
    private View mWaitBlock;
    private View mStepsBlock;
    private View mErrorBlock;
    private TextView mErrorBody;
    private boolean mBrowserLaunched;
    private String mFullSignInUrl;

    // Bounded auto-retry of the user-code fetch. The device-code flow occasionally errors
    // on a transient OS-resolver miss (UnknownHostException) — the app's network stack is
    // fine (Home loads), it's a momentary DNS blip. Rather than dump the user straight to
    // the "Sign-in failed" screen, silently re-arm the flow a few times with a short
    // backoff first. Only applies BEFORE the browser is launched (a pre-approval failure to
    // even get a code); errors after that fall through to the manual error screen.
    private static final int MAX_AUTO_RETRIES = 3;
    private static final long AUTO_RETRY_DELAY_MS = 2000;
    private static final String STATE_BROWSER_LAUNCHED = "browser_launched";
    private static final String STATE_FULL_SIGN_IN_URL = "full_sign_in_url";
    private static final String STATE_PENDING_LAUNCH_URL = "pending_launch_url";
    private static final String STATE_PERMISSION_REQUESTED = "permission_requested";
    @VisibleForTesting
    static final int REQ_NOTIFICATIONS = 0x594E;
    private int mAutoRetries;
    /** URL waiting for the Android 13+ notification permission answer before the browser opens. */
    private String mPendingLaunchUrl;
    private boolean mPermissionRequested;
    private final android.os.Handler mHandler = new android.os.Handler(android.os.Looper.getMainLooper());

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // Use YTSignInPresenter directly. The base SignInPresenter is only a dispatcher:
        // it drives nothing unless a sub-presenter was pre-"armed" by a start() call,
        // which never happens when the screen is opened via startView(). Going direct
        // runs the OAuth device-code flow (updateUserCode) immediately.
        if (savedInstanceState != null) {
            mBrowserLaunched = savedInstanceState.getBoolean(STATE_BROWSER_LAUNCHED, false);
            mFullSignInUrl = savedInstanceState.getString(STATE_FULL_SIGN_IN_URL);
            mPendingLaunchUrl = savedInstanceState.getString(STATE_PENDING_LAUNCH_URL);
            mPermissionRequested = savedInstanceState.getBoolean(STATE_PERMISSION_REQUESTED, false);
        }
        if (mPresenter == null) {
            mPresenter = YTSignInPresenter.instance(getContext());
        }
        mPresenter.setView(this);
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean(STATE_BROWSER_LAUNCHED, mBrowserLaunched);
        outState.putString(STATE_FULL_SIGN_IN_URL, mFullSignInUrl);
        outState.putString(STATE_PENDING_LAUNCH_URL, mPendingLaunchUrl);
        outState.putBoolean(STATE_PERMISSION_REQUESTED, mPermissionRequested);
    }

    /** Test seam: lets unit tests drive the screen without starting a real network request. */
    @VisibleForTesting
    void setPresenter(@NonNull SignInPresenter presenter) {
        mPresenter = presenter;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.mobile_signin_fragment, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        mTitleView = view.findViewById(R.id.signin_title);
        mStatusView = view.findViewById(R.id.signin_status);
        mWaitBlock = view.findViewById(R.id.signin_wait_block);
        mStepsBlock = view.findViewById(R.id.signin_steps_block);
        mErrorBlock = view.findViewById(R.id.signin_error_block);
        mErrorBody = view.findViewById(R.id.signin_error_body);

        mStatusView.setText(R.string.mobile_signin_opening);
        mStatusView.setVisibility(View.VISIBLE);
        view.findViewById(R.id.signin_retry_button).setOnClickListener(v -> retrySignIn());

        if (savedInstanceState != null) {
            boolean running = mPresenter.isSignInRunning();
            boolean completed = !running && mPresenter.consumeCompletedInBackground();
            boolean pending = !running && !completed && mPresenter.hasPendingSignIn();
            SignInReturnPolicy.RestoreAction action =
                    SignInReturnPolicy.restoredAction(running, pending, completed);
            if (action == SignInReturnPolicy.RestoreAction.REATTACH) {
                // Configuration change: the poll outlived the old screen. Reattach to it
                // without fetching a new code or opening a second browser.
                if (mBrowserLaunched) {
                    showCheckingStatus();
                }
                return;
            }
            if (action == SignInReturnPolicy.RestoreAction.COMPLETED) {
                // The background poll already finished while the screen was being restored.
                close();
                return;
            }
            if (action == SignInReturnPolicy.RestoreAction.RESUME_PENDING) {
                // Process death: the saved, still-valid device-code session is polled again.
                // showCode() is called with the saved user code; because the browser was
                // already opened before the kill, it is not launched a second time.
                mPresenter.onViewInitialized();
                return;
            }
            // No resumable session (expired, cancelled or never saved). Don't start a fresh
            // flow and launch a second browser automatically on restore; show Retry instead.
            showErrorText(getString(R.string.mobile_signin_error_generic));
            return;
        }

        if (mPresenter.isSignInRunning()) {
            // Reattached after the screen was recreated (e.g. activity destroyed in the
            // background while the user approves in the browser): keep the running poll
            // instead of fetching a new code or opening a second browser.
            if (mBrowserLaunched) {
                showCheckingStatus();
            }
            return;
        }

        mPresenter.onViewInitialized();
    }

    @Override
    public void onResume() {
        super.onResume();
        // Back from the browser: the poll may still be waiting, so say the sign-in is being
        // checked rather than looking like nothing happened.
        if (mBrowserLaunched && mErrorBlock != null && mErrorBlock.getVisibility() != View.VISIBLE) {
            showCheckingStatus();
        }
    }

    private void showCheckingStatus() {
        if (mStatusView != null) {
            mStatusView.setText(R.string.mobile_signin_checking);
            mStatusView.setVisibility(View.VISIBLE);
        }
    }

    /**
     * Ask for POST_NOTIFICATIONS on Android 13+ so the sign-in return notification can be posted
     * when a background activity launch is blocked. Returns true when the request was shown; the
     * caller must wait for {@link #onRequestPermissionsResult} before opening the browser.
     */
    private boolean requestNotificationPermissionBeforeBrowser() {
        if (getContext() == null) {
            return false;
        }
        boolean granted = ContextCompat.checkSelfPermission(getContext(),
                Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;
        if (!SignInReturnPolicy.needsNotificationPermissionRequest(Build.VERSION.SDK_INT, granted)
                || mPermissionRequested) {
            return false;
        }
        mPermissionRequested = true;
        try {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIFICATIONS);
            return true;
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions,
                                           @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != REQ_NOTIFICATIONS) {
            return;
        }
        String url = mPendingLaunchUrl;
        mPendingLaunchUrl = null;
        if (!mBrowserLaunched && !TextUtils.isEmpty(url) && isAdded()) {
            // Whatever the answer, continue: a denied permission only removes the tap-to-return
            // notification on Android 10+; the sign-in itself still completes.
            launchBrowser(url);
        }
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        mHandler.removeCallbacksAndMessages(null);
        if (mPresenter == null) {
            return;
        }

        // Moving to the browser only pauses/stops this screen; it does NOT destroy it, so the
        // poll keeps running while the user approves on Google's page. A configuration change,
        // or the system destroying the activity while the browser is in front (browser open and
        // activity not finishing, e.g. stopped in background), keeps the poll alive and detaches
        // the old screen; a recreated screen reattaches in onViewCreated. Leaving the screen
        // (Back / finish / navigation away) cancels the poll safely so it stops polling and
        // never acts on a dead screen.
        boolean recreating = getActivity() != null && getActivity().isChangingConfigurations();
        boolean movedToBrowser = mBrowserLaunched && getActivity() != null
                && !getActivity().isFinishing();
        if ((recreating || movedToBrowser) && mPresenter.isSignInRunning()) {
            mPresenter.detachView();
        } else {
            mPresenter.onViewDestroyed();
        }
    }

    @Override
    public void showCode(String userCode, String signInUrl) {
        showCode(userCode, signInUrl, null);
    }

    @Override
    public void showCode(String userCode, String signInUrl, String fullSignInUrl) {
        if (!isAdded()) {
            return;
        }

        // YTSignInPresenter routes errors through this same callback with an empty
        // signInUrl and the error message in the userCode slot (see
        // YTSignInPresenter.updateUserCode -> error -> showCode(error.getMessage(), "")).
        if (TextUtils.isEmpty(signInUrl) && fullSignInUrl == null) {
            // Transient failure before the user ever opened the browser (e.g. a momentary
            // DNS miss fetching the user code): silently re-arm a few times before giving
            // up to the manual error screen.
            if (!mBrowserLaunched && mAutoRetries < MAX_AUTO_RETRIES) {
                mAutoRetries++;
                mHandler.postDelayed(this::reArmSignIn, AUTO_RETRY_DELAY_MS);
                return;
            }
            showError(userCode);
            return;
        }
        if (TextUtils.isEmpty(userCode)) {
            return;
        }

        mAutoRetries = 0; // got a code — reset the budget for any later re-arm
        hideError();
        mFullSignInUrl = fullSignInUrl != null
                ? fullSignInUrl
                : signInUrl + "?user_code=" + userCode.replace(" ", "-");

        if (!mBrowserLaunched) {
            // Ask for notification permission BEFORE opening the browser, and open only after the
            // answer arrives: opening the Custom Tab while the system dialog is still up leaves
            // the dialog unanswered behind the browser.
            if (requestNotificationPermissionBeforeBrowser()) {
                mPendingLaunchUrl = mFullSignInUrl;
                return;
            }
            launchBrowser(mFullSignInUrl);
        } else {
            // Resumed poll after process death: the browser was already opened earlier.
            showCheckingStatus();
        }
    }

    /** Open Google's page once. A failure shows an actionable error instead of looping. */
    private void launchBrowser(String url) {
        boolean launched = launchAuthUrl(url);
        if (!launched) {
            showErrorText(getString(R.string.mobile_signin_error_browser));
            return;
        }
        mBrowserLaunched = true;
        if (mStatusView != null) {
            mStatusView.setText(R.string.mobile_signin_checking);
            mStatusView.setVisibility(View.VISIBLE);
        }
    }

    private void showError(@Nullable String message) {
        showErrorText(describeError(message != null ? message : ""));
    }

    private void showErrorText(String text) {
        if (mErrorBody == null || mErrorBlock == null) {
            return; // callback arrived before the view existed or after it was destroyed
        }
        mErrorBody.setText(text);
        setWaiting(false);
        mErrorBlock.setVisibility(View.VISIBLE);

        if (mTitleView != null) mTitleView.setVisibility(View.GONE);
    }

    /** Show or hide the waiting card and the steps card together. */
    private void setWaiting(boolean waiting) {
        if (mWaitBlock != null) mWaitBlock.setVisibility(waiting ? View.VISIBLE : View.GONE);
        if (mStepsBlock != null) mStepsBlock.setVisibility(waiting ? View.VISIBLE : View.GONE);
    }

    /** Plain wording for the failures a user can act on; no internal/credential detail is shown. */
    private String describeError(String message) {
        if (message.contains(YouTubeAccountManager.ACCOUNTS_LOAD_FAILED)) {
            return getString(R.string.mobile_signin_error_account);
        }
        if (message.contains(DeviceCodePollPolicy.ERROR_ACCESS_DENIED)) {
            return getString(R.string.mobile_signin_error_cancelled);
        }
        if (message.contains(DeviceCodePollPolicy.ERROR_EXPIRED_TOKEN)) {
            return getString(R.string.mobile_signin_error_expired);
        }
        if (message.contains("java.net.") || message.contains("javax.net.ssl.")
                || message.contains("Unable to resolve host") || message.contains("timeout")) {
            return getString(R.string.mobile_signin_error_network);
        }
        return getString(R.string.mobile_signin_error_generic);
    }

    private void hideError() {
        if (mErrorBlock != null) mErrorBlock.setVisibility(View.GONE);
        if (mTitleView != null) mTitleView.setVisibility(View.VISIBLE);
        setWaiting(true);
        if (mStatusView != null) {
            mStatusView.setText(R.string.mobile_signin_opening);
            mStatusView.setVisibility(View.VISIBLE);
        }
    }

    /**
     * Re-arm the device-code observable from scratch. The previous attempt errored
     * and the observable terminated; calling {@code onViewInitialized()} disposes the
     * dead disposable and calls {@code updateUserCode()} again, yielding a fresh code.
     */
    private void retrySignIn() {
        if (mPresenter == null) {
            return;
        }
        mAutoRetries = 0; // manual retry restores the auto-retry budget
        mBrowserLaunched = false;
        mFullSignInUrl = null;
        mPendingLaunchUrl = null;
        hideError();
        mPresenter.onViewInitialized();
    }

    /**
     * Silent re-arm used by the bounded auto-retry: unlike {@link #retrySignIn()} it does
     * not reset the retry budget or touch the (still hidden) error UI — it just re-runs the
     * device-code fetch. Guards on still being added in case the user left during backoff.
     */
    private void reArmSignIn() {
        if (mPresenter == null || !isAdded()) {
            return;
        }
        mPresenter.onViewInitialized();
    }

    @Override
    public void close() {
        // Sign-in succeeded. Land on a clean Home: CLEAR_TOP finishes everything stacked
        // above the Home root — this sign-in screen AND any Settings/Accounts dialog the
        // sign-in was launched from — so the account-selection dialog the presenter opens
        // next sits over Home, and dismissing it returns to Home, not a stale Settings page.
        Activity activity = getActivity();
        if (activity == null) {
            return;
        }

        // Right after this returns, YTSignInPresenter force-shows the account-selection
        // dialog (show(true)) — even for a single account. On a fresh single-account
        // sign-in that picker is redundant (the service already auto-selected the new
        // account), and dismissing it strands the user on whatever section Home last
        // showed (Settings). Suppress that one redundant dialog when there's <=1 account;
        // MobileAppDialogActivity consumes the one-shot flag and finishes itself. With 2+
        // accounts we leave the picker so the user can choose.
        if (SignInUiPolicy.shouldSuppressAccountPicker(accountCount())) {
            MobileAppDialogActivity.suppressNextDialog();
        }

        // Bring the app back over the browser. The completion was validated by the OAuth token
        // exchange (RFC 8628), never by reading or matching a browser URL; on Android 10+ the
        // controller falls back to a tap-to-return notification when a background launch is not
        // allowed (see SignInReturnController / SignInReturnPolicy).
        SignInReturnController.returnToApp(activity);

        // Force Home onto the Home feed regardless of which section (e.g. Settings) was
        // showing when sign-in began — this is the equivalent of tapping the Home menu
        // item. No-ops safely if Home isn't ready yet; MobileBrowseFragment's
        // autoSelectDefaultSection is the backstop.
        BrowsePresenter.instance(activity).selectSection(MediaGroup.TYPE_HOME);
    }

    /** Read-only count of stored accounts; 0 if the service isn't available. */
    private int accountCount() {
        try {
            List<Account> accounts = YouTubeServiceManager.instance().getSignInService().getAccounts();
            return accounts != null ? accounts.size() : 0;
        } catch (Exception e) {
            return 0;
        }
    }

    /**
     * Finds a real browser package: a Custom Tabs provider from the preferred list, or else a
     * handler of an https VIEW intent (filtered by {@link SignInBrowserPolicy} so the YouTube
     * app and this app itself are never chosen). Returns null when no browser is installed.
     */
    private String resolveBrowserPackage() {
        Context context = getContext();
        if (context == null) {
            return null;
        }
        String ownPackage = context.getPackageName();
        try {
            String cct = CustomTabsClient.getPackageName(context,
                    SignInBrowserPolicy.preferredPackages());
            if (SignInBrowserPolicy.isAllowed(cct, ownPackage)) {
                return cct;
            }
        } catch (Exception e) {
            Log.e(TAG, "Custom Tabs lookup failed: %s", e.getMessage());
        }

        PackageManager pm = context.getPackageManager();
        Intent probe = new Intent(Intent.ACTION_VIEW,
                Uri.parse("https://accounts.google.com/"))
                .addCategory(Intent.CATEGORY_BROWSABLE);
        List<String> packages = new ArrayList<>();
        try {
            List<ResolveInfo> handlers = pm.queryIntentActivities(probe, 0);
            if (handlers != null) {
                for (ResolveInfo handler : handlers) {
                    if (handler.activityInfo != null) {
                        packages.add(handler.activityInfo.packageName);
                    }
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Browser query failed: %s", e.getMessage());
        }
        return SignInBrowserPolicy.choose(packages, ownPackage);
    }

    /**
     * Opens the activation URL in an in-app Chrome Custom Tab, pinned to a browser package so
     * Android's intent resolution can't hand youtube.com to the YouTube app's deep-link handler
     * or to this app's own SplashActivity. Falls back to an explicit ACTION_VIEW pinned to the
     * chosen browser package when Custom Tabs is unavailable. Returns false when no browser
     * could be opened, so the caller can show an actionable error.
     */
    @VisibleForTesting
    boolean launchAuthUrl(String url) {
        if (TextUtils.isEmpty(url) || getContext() == null) {
            return false;
        }
        Context context = getContext();
        String browserPkg = resolveBrowserPackage();
        if (browserPkg == null) {
            Log.e(TAG, "No browser available for sign-in");
            return false;
        }
        try {
            CustomTabsIntent customTabs = new CustomTabsIntent.Builder()
                    .setShowTitle(true)
                    .build();
            customTabs.intent.setPackage(browserPkg);
            customTabs.launchUrl(context, Uri.parse(url));
            return true;
        } catch (Exception e) {
            Log.e(TAG, "Custom Tab launch failed: %s", e.getMessage());
        }
        try {
            Intent view = new Intent(Intent.ACTION_VIEW, Uri.parse(url))
                    .addCategory(Intent.CATEGORY_BROWSABLE)
                    .setPackage(browserPkg);
            context.startActivity(view);
            return true;
        } catch (Exception e) {
            Log.e(TAG, "Browser launch failed: %s", e.getMessage());
            return false;
        }
    }
}
