package com.youtubeneo.app.mobile.ui.signin;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.os.Bundle;

import androidx.fragment.app.FragmentActivity;

import com.youtubeneo.app.common.app.presenters.SignInPresenter;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

import java.lang.reflect.Field;

/**
 * E-51/E-53 lifecycle regression:
 * - moving to the browser only pauses/stops the screen, so the poll keeps running;
 * - a configuration change keeps the poll and detaches the old screen;
 * - leaving the sign-in screen cancels the poll safely.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class MobileSignInLifecycleTest {

    public static final class RecreatingActivity extends FragmentActivity {
        @Override
        public boolean isChangingConfigurations() {
            return true;
        }
    }

    private static final class FakePresenter extends SignInPresenter {
        boolean running;
        boolean detached;
        boolean destroyed;

        FakePresenter() {
            super(RuntimeEnvironment.getApplication());
        }

        @Override
        public boolean isSignInRunning() {
            return running;
        }

        @Override
        public void detachView() {
            detached = true;
        }

        @Override
        public void onViewDestroyed() {
            destroyed = true;
            detachView();
        }
    }

    private static void setField(Object target, String name, Object value) throws Exception {
        Field field = MobileSignInFragment.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    private static MobileSignInFragment attach(FragmentActivity activity, FakePresenter presenter) {
        MobileSignInFragment fragment = new MobileSignInFragment();
        fragment.setPresenter(presenter);
        activity.getSupportFragmentManager().beginTransaction()
                .add(android.R.id.content, fragment)
                .commitNow();
        return fragment;
    }

    @Test
    public void movingToBrowserPausesScreenButDoesNotCancelPoll() {
        FakePresenter presenter = new FakePresenter();
        presenter.running = true;
        ActivityController<FragmentActivity> controller =
                Robolectric.buildActivity(FragmentActivity.class).setup();
        MobileSignInFragment fragment = attach(controller.get(), presenter);
        setFieldUnchecked(fragment, "mBrowserLaunched", true);

        controller.pause().stop();

        assertTrue(presenter.running);
        assertFalse(presenter.destroyed);
        assertFalse(presenter.detached);
    }

    @Test
    public void leavingAfterBrowserLaunchCancelsPoll() throws Exception {
        FakePresenter presenter = new FakePresenter();
        presenter.running = true;
        MobileSignInFragment fragment = new MobileSignInFragment();
        setField(fragment, "mPresenter", presenter);
        setField(fragment, "mBrowserLaunched", true);

        fragment.onDestroy();

        assertTrue(presenter.destroyed);
        assertTrue(presenter.detached);
    }

    @Test
    public void systemDestroyWhileBrowserInFrontDetachesViewButKeepsPoll() {
        // E-59: the system may destroy the stopped sign-in activity while the browser is in
        // front (not finishing, not a config change). The poll must survive for approval.
        FakePresenter presenter = new FakePresenter();
        presenter.running = true;
        ActivityController<FragmentActivity> controller =
                Robolectric.buildActivity(FragmentActivity.class).setup();
        MobileSignInFragment fragment = attach(controller.get(), presenter);
        setFieldUnchecked(fragment, "mBrowserLaunched", true);

        fragment.onDestroy();

        assertTrue(presenter.detached);
        assertFalse(presenter.destroyed);
    }

    @Test
    public void finishingActivityAfterBrowserLaunchCancelsPoll() {
        FakePresenter presenter = new FakePresenter();
        presenter.running = true;
        ActivityController<FragmentActivity> controller =
                Robolectric.buildActivity(FragmentActivity.class).setup();
        MobileSignInFragment fragment = attach(controller.get(), presenter);
        setFieldUnchecked(fragment, "mBrowserLaunched", true);
        controller.get().finish();

        fragment.onDestroy();

        assertTrue(presenter.destroyed);
    }

    @Test
    public void rotationDetachesOldScreenButKeepsPollAlive() {
        FakePresenter presenter = new FakePresenter();
        presenter.running = true;
        ActivityController<RecreatingActivity> controller =
                Robolectric.buildActivity(RecreatingActivity.class).setup();
        MobileSignInFragment fragment = attach(controller.get(), presenter);
        setFieldUnchecked(fragment, "mBrowserLaunched", true);

        fragment.onDestroy();

        assertTrue(presenter.detached);
        assertFalse(presenter.destroyed);
    }

    @Test
    public void savedBrowserStateIsRestoredInBundle() throws Exception {
        MobileSignInFragment fragment = new MobileSignInFragment();
        setField(fragment, "mBrowserLaunched", true);
        setField(fragment, "mFullSignInUrl", "https://youtube.com/qr/activate/ABCD-EFGH");
        Bundle state = new Bundle();

        fragment.onSaveInstanceState(state);

        assertTrue(state.getBoolean("browser_launched"));
        assertTrue("https://youtube.com/qr/activate/ABCD-EFGH".equals(state.getString("full_sign_in_url")));
    }

    @Test
    public void singleAccountPickerIsSuppressedButMultipleAccountsAreShown() {
        assertTrue(SignInUiPolicy.shouldSuppressAccountPicker(0));
        assertTrue(SignInUiPolicy.shouldSuppressAccountPicker(1));
        assertFalse(SignInUiPolicy.shouldSuppressAccountPicker(2));
        assertFalse(SignInUiPolicy.shouldSuppressAccountPicker(5));
    }

    private static void setFieldUnchecked(Object target, String name, Object value) {
        try {
            setField(target, name, value);
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }
}
