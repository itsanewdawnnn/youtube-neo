package com.youtubeneo.app.mobile.ui.signin;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

import java.util.Arrays;
import java.util.Collections;

/**
 * E-59: the sign-in activation URL must open in a real browser, never in the YouTube app or
 * in YouTube Neo itself (both resolve youtube.com links).
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class SignInBrowserPolicyTest {
    private static final String OWN = "com.youtubeneo.app";

    @Test
    public void prefersChromeEvenWhenYouTubeAndOwnAppComeFirst() {
        String chosen = SignInBrowserPolicy.choose(Arrays.asList(
                "com.google.android.youtube",
                OWN,
                "com.android.chrome",
                "org.mozilla.firefox"), OWN);
        assertEquals("com.android.chrome", chosen);
    }

    @Test
    public void skipsBlockedAppsAndPicksAnotherBrowser() {
        String chosen = SignInBrowserPolicy.choose(Arrays.asList(
                "com.google.android.youtube",
                "com.google.android.apps.youtube.music",
                OWN,
                "com.android.browser"), OWN);
        assertEquals("com.android.browser", chosen);
    }

    @Test
    public void returnsNullWhenOnlyBlockedHandlersExist() {
        assertNull(SignInBrowserPolicy.choose(Arrays.asList(
                "com.google.android.youtube",
                OWN), OWN));
        assertNull(SignInBrowserPolicy.choose(Collections.<String>emptyList(), OWN));
        assertNull(SignInBrowserPolicy.choose(null, OWN));
    }

    @Test
    public void allowsOnlyRealBrowsers() {
        assertTrue(SignInBrowserPolicy.isAllowed("com.android.chrome", OWN));
        assertFalse(SignInBrowserPolicy.isAllowed("com.google.android.youtube", OWN));
        assertFalse(SignInBrowserPolicy.isAllowed(OWN, OWN));
        assertFalse(SignInBrowserPolicy.isAllowed(null, OWN));
    }

    @Test
    public void blockedListCoversOwnPackageAndYouTubeApps() {
        assertTrue(SignInBrowserPolicy.isBlocked(OWN, OWN));
        assertTrue(SignInBrowserPolicy.isBlocked("com.google.android.youtube", OWN));
        assertTrue(SignInBrowserPolicy.isBlocked("com.google.android.apps.youtube.music", OWN));
        assertFalse(SignInBrowserPolicy.isBlocked("com.android.chrome", OWN));
    }
}
