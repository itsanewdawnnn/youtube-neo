package com.youtubeneo.app.mobile.ui.miniplayer;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class MiniPlayerPolicyTest {
    // enabled, hasVideo, isShorts, inPip, engineInitialized
    @Test
    public void minimisesRegularVideo() {
        assertTrue(MiniPlayerPolicy.shouldMinimise(true, true, false, false, true));
    }

    @Test
    public void settingOffKeepsOldBack() {
        assertFalse(MiniPlayerPolicy.shouldMinimise(false, true, false, false, true));
    }

    @Test
    public void shortsAreNotMinimised() {
        assertFalse(MiniPlayerPolicy.shouldMinimise(true, true, true, false, true));
    }

    @Test
    public void alreadyInPipWindowKeepsItsOwnBack() {
        assertFalse(MiniPlayerPolicy.shouldMinimise(true, true, false, true, true));
    }

    @Test
    public void pipBackgroundModeDoesNotVeto() {
        // Background mode = PiP is not an input any more: the call below is the PiP-mode case.
        assertTrue(MiniPlayerPolicy.shouldMinimise(true, true, false, false, true));
    }

    @Test
    public void needsVideoAndLiveEngine() {
        assertFalse(MiniPlayerPolicy.shouldMinimise(true, false, false, false, true));
        assertFalse(MiniPlayerPolicy.shouldMinimise(true, true, false, false, false));
    }

    @Test
    public void barShowsOnlyWhileMinimisedAndAlive() {
        assertTrue(MiniPlayerPolicy.shouldShowBar(true, true, true));
        assertFalse(MiniPlayerPolicy.shouldShowBar(false, true, true));
        assertFalse(MiniPlayerPolicy.shouldShowBar(true, false, true));
        assertFalse(MiniPlayerPolicy.shouldShowBar(true, true, false));
    }

    @Test
    public void floatingMiniPlayerOnLeaveNeedsModeVideoEngineSupportAndPlaying() {
        assertTrue(MiniPlayerPolicy.shouldShowFloatingMiniPlayer(true, true, true, true, true, false));
        assertFalse(MiniPlayerPolicy.shouldShowFloatingMiniPlayer(false, true, true, true, true, false)); // Audio Only
        assertFalse(MiniPlayerPolicy.shouldShowFloatingMiniPlayer(true, false, true, true, true, false));
        assertFalse(MiniPlayerPolicy.shouldShowFloatingMiniPlayer(true, true, false, true, true, false));
        assertFalse(MiniPlayerPolicy.shouldShowFloatingMiniPlayer(true, true, true, false, true, false));
        assertFalse(MiniPlayerPolicy.shouldShowFloatingMiniPlayer(true, true, true, true, false, false)); // paused
        assertFalse(MiniPlayerPolicy.shouldShowFloatingMiniPlayer(true, true, true, true, true, true)); // already PiP
    }

    @Test
    public void staleWhenPlayerIsGone() {
        assertTrue(MiniPlayerPolicy.isStale(true, false));
        assertFalse(MiniPlayerPolicy.isStale(true, true));
        assertFalse(MiniPlayerPolicy.isStale(false, false));
    }
}
