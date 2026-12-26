package com.youtubeneo.app.mobile.ui.playback;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.view.View;

import org.junit.Test;

/** E-24 regression tests for the phone player chrome visibility rules. */
public class PlayerChromePolicyTest {
    @Test
    public void shortsTransportAndDocks() {
        assertFalse(PlayerChromePolicy.shortsTransportVisible(true, false));
        assertTrue(PlayerChromePolicy.shortsTransportVisible(false, false));
        assertFalse(PlayerChromePolicy.shortsTransportVisible(false, true));
        assertEquals(View.INVISIBLE, PlayerChromePolicy.shortsDocksVisibility(true));
        assertEquals(View.VISIBLE, PlayerChromePolicy.shortsDocksVisibility(false));
    }

    @Test
    public void overlayDecorHidesInStripAndModern() {
        assertFalse(PlayerChromePolicy.hideOverlayDecor(false, false));
        assertTrue(PlayerChromePolicy.hideOverlayDecor(true, false));
        assertTrue(PlayerChromePolicy.hideOverlayDecor(false, true));
        assertTrue(PlayerChromePolicy.hideOverlayDecor(true, true));
    }

    @Test
    public void exitFullscreenButtonRules() {
        assertTrue(PlayerChromePolicy.exitFullscreenVisible(true, true, false, false));
        assertFalse(PlayerChromePolicy.exitFullscreenVisible(false, true, false, false));
        assertFalse(PlayerChromePolicy.exitFullscreenVisible(true, false, false, false));
        assertFalse(PlayerChromePolicy.exitFullscreenVisible(true, true, true, false));
        assertFalse(PlayerChromePolicy.exitFullscreenVisible(true, true, false, true));
    }

    @Test
    public void modernChromeAndPausedControlsRules() {
        assertTrue(PlayerChromePolicy.modernChromeAllowed(0, false));
        assertTrue(PlayerChromePolicy.modernChromeAllowed(1, false));
        assertFalse(PlayerChromePolicy.modernChromeAllowed(2, false));
        assertFalse(PlayerChromePolicy.modernChromeAllowed(-1, false));
        assertFalse(PlayerChromePolicy.modernChromeAllowed(0, true));

        assertTrue(PlayerChromePolicy.holdControlsWhilePaused(true, false, false, false));
        assertFalse(PlayerChromePolicy.holdControlsWhilePaused(true, true, false, false));
        assertFalse(PlayerChromePolicy.holdControlsWhilePaused(true, false, true, false));
        assertFalse(PlayerChromePolicy.holdControlsWhilePaused(true, false, false, true));
        assertFalse(PlayerChromePolicy.holdControlsWhilePaused(false, false, false, false));
    }
}
