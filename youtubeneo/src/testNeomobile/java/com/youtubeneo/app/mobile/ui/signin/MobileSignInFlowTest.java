package com.youtubeneo.app.mobile.ui.signin;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.os.Looper;
import android.view.View;
import android.widget.TextView;

import androidx.fragment.app.FragmentActivity;

import com.youtubeneo.app.common.app.presenters.SignInPresenter;
import com.youtubeneo.app.tv.R;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

import java.util.concurrent.TimeUnit;

/**
 * Regression tests for the one-tap phone sign-in: the first user code opens the browser
 * automatically (no instruction screen/button), a browser failure is actionable and does not
 * loop, and terminal OAuth errors are shown as friendly messages.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class MobileSignInFlowTest {
    private static final String CODE_URL = "https://youtube.com/qr/activate/ABCD-EFGH";

    public static final class FakePresenter extends SignInPresenter {
        int initialized;
        boolean detached;
        boolean destroyed;

        FakePresenter() {
            super(RuntimeEnvironment.getApplication());
        }

        @Override
        public void onViewInitialized() {
            initialized++;
        }

        @Override
        public void detachView() {
            detached = true;
            super.detachView();
        }

        @Override
        public void onViewDestroyed() {
            destroyed = true;
            unhold();
        }
    }

    public static final class TestFragment extends MobileSignInFragment {
        boolean launchResult = true;
        int launches;
        String lastUrl;

        @Override
        boolean launchAuthUrl(String url) {
            launches++;
            lastUrl = url;
            return launchResult;
        }
    }

    private static TestFragment attach(FakePresenter presenter) {
        FragmentActivity activity = Robolectric.buildActivity(FragmentActivity.class).setup().get();
        TestFragment fragment = new TestFragment();
        fragment.setPresenter(presenter);
        activity.getSupportFragmentManager().beginTransaction()
                .add(android.R.id.content, fragment)
                .commitNow();
        return fragment;
    }

    private static int visibility(TestFragment fragment, int id) {
        return fragment.getView().findViewById(id).getVisibility();
    }

    private static String text(TestFragment fragment, int id) {
        return ((TextView) fragment.getView().findViewById(id)).getText().toString();
    }

    @Test
    public void firstCodeOpensBrowserAutomaticallyAndOnlyOnce() {
        FakePresenter presenter = new FakePresenter();
        TestFragment fragment = attach(presenter);

        assertEquals(1, presenter.initialized);
        assertEquals(View.VISIBLE, visibility(fragment, R.id.signin_status));

        fragment.showCode("ABCD-EFGH", "https://yt.be/activate", CODE_URL);

        assertEquals(1, fragment.launches);
        assertEquals(CODE_URL, fragment.lastUrl);
        assertEquals(View.GONE, visibility(fragment, R.id.signin_error_block));
        assertTrue(text(fragment, R.id.signin_status).contains("Waiting for Google"));

        // A duplicate delivery must not launch a second browser tab / form a loop.
        fragment.showCode("ABCD-EFGH", "https://yt.be/activate", CODE_URL);
        assertEquals(1, fragment.launches);
    }

    @Test
    public void browserLaunchFailureShowsActionableErrorAndRetryRearms() {
        FakePresenter presenter = new FakePresenter();
        TestFragment fragment = attach(presenter);
        fragment.launchResult = false;

        fragment.showCode("ABCD-EFGH", "https://yt.be/activate", CODE_URL);

        assertEquals(1, fragment.launches);
        assertEquals(1, presenter.initialized); // no automatic retry loop
        assertEquals(View.VISIBLE, visibility(fragment, R.id.signin_error_block));
        assertTrue(text(fragment, R.id.signin_error_body).contains("Couldn't open a browser"));

        fragment.launchResult = true;
        fragment.getView().findViewById(R.id.signin_retry_button).performClick();
        assertEquals(2, presenter.initialized);
        assertEquals(1, fragment.launches);

        fragment.showCode("ABCD-EFGH", "https://yt.be/activate", CODE_URL);
        assertEquals(2, fragment.launches);
        assertEquals(View.GONE, visibility(fragment, R.id.signin_error_block));
    }

    @Test
    public void cancelledSignInStopsAndDoesNotRelaunch() {
        FakePresenter presenter = new FakePresenter();
        TestFragment fragment = attach(presenter);
        fragment.showCode("ABCD-EFGH", "https://yt.be/activate", CODE_URL);
        assertEquals(1, fragment.launches);

        fragment.showCode("access_denied", "");

        assertEquals(1, fragment.launches);
        assertEquals(View.VISIBLE, visibility(fragment, R.id.signin_error_block));
        assertTrue(text(fragment, R.id.signin_error_body).contains("cancelled"));
    }

    @Test
    public void expiredCodeAndNetworkErrorUseFriendlyMessages() {
        FakePresenter presenter = new FakePresenter();
        TestFragment fragment = attach(presenter);
        fragment.showCode("ABCD-EFGH", "https://yt.be/activate", CODE_URL);

        fragment.showCode("expired_token", "");
        assertTrue(text(fragment, R.id.signin_error_body).contains("expired"));

        fragment.getView().findViewById(R.id.signin_retry_button).performClick();
        fragment.showCode("Unable to resolve host \"www.youtube.com\": No address associated with hostname", "");
        // One silent re-arm is scheduled after a transient pre-launch failure.
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(2100, TimeUnit.MILLISECONDS);
        assertEquals(3, presenter.initialized);

        fragment.showCode("java.net.UnknownHostException", "");
        fragment.showCode("java.net.UnknownHostException", "");
        fragment.showCode("java.net.UnknownHostException", "");
        assertEquals(View.VISIBLE, visibility(fragment, R.id.signin_error_block));
        assertTrue(text(fragment, R.id.signin_error_body).contains("Couldn't reach Google"));
    }

    @Test
    public void transientFetchFailureAutoRetriesAtMostThreeTimes() {
        FakePresenter presenter = new FakePresenter();
        TestFragment fragment = attach(presenter);
        // Initial onViewInitialized -> 1. Each of 3 auto-retries schedules reArm -> +1.
        for (int i = 0; i < 3; i++) {
            fragment.showCode("Unable to resolve host", "");
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(2100, TimeUnit.MILLISECONDS);
        }
        assertEquals(4, presenter.initialized);
        assertEquals(View.GONE, visibility(fragment, R.id.signin_error_block));

        // The fourth failure is not retried automatically; the manual error screen appears.
        fragment.showCode("Unable to resolve host", "");
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(5000, TimeUnit.MILLISECONDS);
        assertEquals(4, presenter.initialized);
        assertEquals(View.VISIBLE, visibility(fragment, R.id.signin_error_block));
    }

    @Test
    public void browserOpenFailureGenericDoesNotLeakInternalMessage() {
        FakePresenter presenter = new FakePresenter();
        TestFragment fragment = attach(presenter);
        fragment.showCode("ABCD-EFGH", "https://yt.be/activate", CODE_URL);

        fragment.showCode("internal debug: client_secret=secret-value", "");

        String shown = text(fragment, R.id.signin_error_body);
        assertTrue(shown.contains("Couldn't finish sign-in"));
        assertTrue(!shown.contains("secret-value"));
    }
}
