package com.youtubeneo.app.common.app.models.errors;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;

import com.youtubeneo.app.common.R;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = Application.class)
public class CategoryEmptyErrorTest {
    private static CategoryEmptyError error(Throwable throwable) {
        return new CategoryEmptyError(RuntimeEnvironment.getApplication(), throwable);
    }

    @Test
    public void loadFailureShowsFriendlyMessageWithoutStackTrace() {
        CategoryEmptyError data = error(new IllegalStateException("java.net.UnknownHostException: secret internal detail"));

        assertTrue(data.hasError());
        assertEquals(RuntimeEnvironment.getApplication().getString(R.string.msg_cant_load_content), data.getMessage());
        assertFalse(data.getMessage().contains("IllegalStateException"));
        assertFalse(data.getMessage().contains("UnknownHostException"));
        assertNull(data.getActionText());
    }

    @Test
    public void authFailureOffersSignIn() {
        CategoryEmptyError data = error(new IllegalStateException("AuthError: sign in required"));

        assertTrue(data.hasError());
        assertEquals(RuntimeEnvironment.getApplication().getString(R.string.action_signin), data.getActionText());
    }

    @Test
    public void emptyCategoryWithoutErrorIsNotAFailure() {
        CategoryEmptyError data = error(null);

        assertFalse(data.hasError());
        assertEquals(RuntimeEnvironment.getApplication().getString(R.string.msg_cant_load_content), data.getMessage());
        assertNull(data.getActionText());
    }
}
