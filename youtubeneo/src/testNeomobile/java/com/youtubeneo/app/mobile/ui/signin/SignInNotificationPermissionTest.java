package com.youtubeneo.app.mobile.ui.signin;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.view.View;

import androidx.fragment.app.FragmentActivity;

import com.youtubeneo.app.tv.R;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

/**
 * Android 13+ sign-in: POST_NOTIFICATIONS is requested BEFORE the browser opens, so the
 * tap-to-return fallback notification is not left behind an unanswered system dialog.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class SignInNotificationPermissionTest {
    private static final String CODE_URL = "https://youtube.com/qr/activate/ABCD-EFGH";

    private static MobileSignInFlowTest.TestFragment attach() {
        FragmentActivity activity = Robolectric.buildActivity(FragmentActivity.class).setup().get();
        MobileSignInFlowTest.TestFragment fragment = new MobileSignInFlowTest.TestFragment();
        fragment.setPresenter(new MobileSignInFlowTest.FakePresenter());
        activity.getSupportFragmentManager().beginTransaction()
                .add(android.R.id.content, fragment)
                .commitNow();
        return fragment;
    }

    @Test
    public void browserOpensOnlyAfterPermissionAnswer() {
        MobileSignInFlowTest.TestFragment fragment = attach();

        fragment.showCode("ABCD-EFGH", "https://yt.be/activate", CODE_URL);

        // Permission dialog shown first; browser must not launch on top of it.
        assertEquals(0, fragment.launches);
        assertEquals(View.VISIBLE, fragment.getView().findViewById(R.id.signin_status).getVisibility());

        fragment.onRequestPermissionsResult(MobileSignInFragment.REQ_NOTIFICATIONS,
                new String[]{"android.permission.POST_NOTIFICATIONS"}, new int[]{-1});

        assertEquals(1, fragment.launches);
        assertEquals(CODE_URL, fragment.lastUrl);
    }

    @Test
    public void permissionResultAfterLaunchDoesNotOpenSecondBrowser() {
        MobileSignInFlowTest.TestFragment fragment = attach();
        fragment.showCode("ABCD-EFGH", "https://yt.be/activate", CODE_URL);
        fragment.onRequestPermissionsResult(MobileSignInFragment.REQ_NOTIFICATIONS,
                new String[]{"android.permission.POST_NOTIFICATIONS"}, new int[]{0});
        assertEquals(1, fragment.launches);

        fragment.onRequestPermissionsResult(MobileSignInFragment.REQ_NOTIFICATIONS,
                new String[]{"android.permission.POST_NOTIFICATIONS"}, new int[]{0});
        assertEquals(1, fragment.launches);
    }

    @Test
    public void policyRequestsPermissionOnlyOnAndroid13WhenNotGranted() {
        assertTrue(SignInReturnPolicy.needsNotificationPermissionRequest(33, false));
        assertFalse(SignInReturnPolicy.needsNotificationPermissionRequest(33, true));
        assertFalse(SignInReturnPolicy.needsNotificationPermissionRequest(32, false));
        assertFalse(SignInReturnPolicy.needsNotificationPermissionRequest(28, false));
    }
}
