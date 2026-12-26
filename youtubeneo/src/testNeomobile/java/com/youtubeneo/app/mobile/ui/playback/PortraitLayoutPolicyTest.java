package com.youtubeneo.app.mobile.ui.playback;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** E-24 regression: layout decisions extracted from MobilePlaybackFragment.applyMobileLayout. */
public class PortraitLayoutPolicyTest {
    @Test
    public void portraitRegularVideoShowsStripAndPanel() {
        PortraitLayoutPolicy.State state = PortraitLayoutPolicy.resolve(
                true, false, true, false, false, false, 360, 640);
        assertTrue(state.strip);
        assertTrue(state.showPanel);
        assertEquals(PortraitLayoutPolicy.LAYOUT_STRIP, state.layoutState);
        assertEquals("H,16:9", state.ratio);
        assertFalse(state.shortsFit);
    }

    @Test
    public void portraitShortsShowsShortsLayoutWithoutPanel() {
        PortraitLayoutPolicy.State state = PortraitLayoutPolicy.resolve(
                true, false, true, true, true, false, 360, 640);
        assertTrue(state.strip);
        assertFalse(state.showPanel);
        assertEquals(PortraitLayoutPolicy.LAYOUT_SHORTS, state.layoutState);
        assertEquals("H,9:16", state.ratio);
        assertFalse(state.shortsFit);
    }

    @Test
    public void landscapeAndPipStayFullscreen() {
        PortraitLayoutPolicy.State landscape = PortraitLayoutPolicy.resolve(
                false, false, true, true, true, false, 640, 360);
        assertFalse(landscape.strip);
        assertEquals(PortraitLayoutPolicy.LAYOUT_FULLSCREEN, landscape.layoutState);

        PortraitLayoutPolicy.State pip = PortraitLayoutPolicy.resolve(
                true, true, true, true, true, false, 360, 640);
        assertFalse(pip.strip);
        assertEquals(PortraitLayoutPolicy.LAYOUT_FULLSCREEN, pip.layoutState);
        assertFalse(pip.shortsFit);
    }

    @Test
    public void uprightFullscreenOnlySurvivesForVerticalNonShorts() {
        PortraitLayoutPolicy.State kept = PortraitLayoutPolicy.resolve(
                true, false, true, false, true, true, 360, 640);
        assertTrue(kept.uprightFullscreen);
        assertFalse(kept.strip);
        assertEquals(PortraitLayoutPolicy.LAYOUT_FULLSCREEN, kept.layoutState);

        PortraitLayoutPolicy.State droppedForShorts = PortraitLayoutPolicy.resolve(
                true, false, true, true, true, true, 360, 640);
        assertFalse(droppedForShorts.uprightFullscreen);
        assertEquals(PortraitLayoutPolicy.LAYOUT_SHORTS, droppedForShorts.layoutState);
    }

    @Test
    public void widePortraitScreenFitsShortsInsideHeight() {
        // Tablet-ish 900x1280dp: 900*16 > 1280*10, so the 9:16 Short has to fit by height.
        PortraitLayoutPolicy.State wide = PortraitLayoutPolicy.resolve(
                true, false, true, true, true, false, 900, 1280);
        assertEquals(PortraitLayoutPolicy.LAYOUT_SHORTS, wide.layoutState);
        assertTrue(wide.shortsFit);

        // Regular videos keep the width-driven 16:9 strip, never the Shorts fit path.
        PortraitLayoutPolicy.State regularWide = PortraitLayoutPolicy.resolve(
                true, false, true, false, false, false, 900, 1280);
        assertEquals(PortraitLayoutPolicy.LAYOUT_STRIP, regularWide.layoutState);
        assertFalse(regularWide.shortsFit);
    }

    @Test
    public void noVideoIsFullscreen() {
        PortraitLayoutPolicy.State state = PortraitLayoutPolicy.resolve(
                true, false, false, false, false, false, 360, 640);
        assertFalse(state.strip);
        assertEquals(PortraitLayoutPolicy.LAYOUT_FULLSCREEN, state.layoutState);
    }
}
