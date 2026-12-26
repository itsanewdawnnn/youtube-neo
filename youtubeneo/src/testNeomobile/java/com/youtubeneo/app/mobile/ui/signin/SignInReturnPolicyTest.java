package com.youtubeneo.app.mobile.ui.signin;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Tests for the background-return decision after a completed device-code sign-in. */
public class SignInReturnPolicyTest {
    @Test
    public void preAndroid10AlwaysAllowsAutoReturn() {
        assertTrue(SignInReturnPolicy.canAutoReturn(28, false, false));
        assertTrue(SignInReturnPolicy.canAutoReturn(21, false, false));
        assertFalse(SignInReturnPolicy.shouldPostFallback(28, false, false, true));
    }

    @Test
    public void android10NeedsVisibleAppOrOverlayPermission() {
        assertFalse(SignInReturnPolicy.canAutoReturn(29, false, false));
        assertTrue(SignInReturnPolicy.canAutoReturn(29, true, false)); // back in the app already
        assertTrue(SignInReturnPolicy.canAutoReturn(29, false, true)); // SYSTEM_ALERT_WINDOW granted
        assertTrue(SignInReturnPolicy.canAutoReturn(34, false, true));
    }

    @Test
    public void fallbackNotificationOnlyWhenBlockedAndAllowedForUser() {
        assertTrue(SignInReturnPolicy.shouldPostFallback(33, false, false, true));
        assertFalse(SignInReturnPolicy.shouldPostFallback(33, false, false, false)); // notifications off
        assertFalse(SignInReturnPolicy.shouldPostFallback(33, true, false, true));
        assertFalse(SignInReturnPolicy.shouldPostFallback(33, false, true, true));
    }

    @Test
    public void restoredScreenReattachesResumesOrShowsError() {
        // Rotation: poll from this process is alive.
        assertEquals(SignInReturnPolicy.RestoreAction.REATTACH,
                SignInReturnPolicy.restoredAction(true, false, false));
        // Process death with a still-valid saved session.
        assertEquals(SignInReturnPolicy.RestoreAction.RESUME_PENDING,
                SignInReturnPolicy.restoredAction(false, true, false));
        // Background poll finished while the screen was restoring.
        assertEquals(SignInReturnPolicy.RestoreAction.COMPLETED,
                SignInReturnPolicy.restoredAction(false, false, true));
        assertEquals(SignInReturnPolicy.RestoreAction.COMPLETED,
                SignInReturnPolicy.restoredAction(false, true, true));
        // Expired/cancelled/never saved: show Retry, never auto-open a browser.
        assertEquals(SignInReturnPolicy.RestoreAction.SHOW_ERROR,
                SignInReturnPolicy.restoredAction(false, false, false));
    }
}
