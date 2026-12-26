package com.youtubeneo.app.mobile.ui.base;

import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import android.app.Activity;
import android.app.Application;

import com.youtubeneo.app.common.app.presenters.base.BasePresenter;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

/** E-46 regression: detachView() drops the view reference while the presenter stays alive. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class BasePresenterViewTest {

    private static final class TestPresenter extends BasePresenter<Activity> {
        TestPresenter() {
            super(null);
        }
    }

    @Test
    public void detachViewClearsView() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        TestPresenter presenter = new TestPresenter();

        presenter.setView(activity);
        assertSame(activity, presenter.getView());

        presenter.detachView();
        assertNull(presenter.getView());
    }
}
