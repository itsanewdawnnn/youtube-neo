package com.youtubeneo.app.mobile.ui.playback;

/**
 * E-24: small pure decisions for the phone player chrome (control rows, Shorts docks,
 * overlay metadata and the landscape exit-fullscreen button). Keeping them here lets the
 * fragment wire views while the visibility rules stay unit-testable.
 */
final class PlayerChromePolicy {
    private PlayerChromePolicy() {}

    /** In Shorts only the seek bar is shown from the transport row; other modes show the row. */
    static boolean shortsTransportVisible(boolean shorts, boolean modern) {
        return !shorts && !modern;
    }

    /** Shorts hides the transport docks (buttons/time) but keeps the seek bar row visible. */
    static int shortsDocksVisibility(boolean shorts) {
        return shorts ? android.view.View.INVISIBLE : android.view.View.VISIBLE;
    }

    /** Overlay title/quality/clock are hidden in the strip and in Modern styles. */
    static boolean hideOverlayDecor(boolean strip, boolean modern) {
        return strip || modern;
    }

    static boolean exitFullscreenVisible(boolean landscape, boolean fullscreen, boolean modern, boolean pip) {
        return landscape && fullscreen && !modern && !pip;
    }

    static boolean modernChromeAllowed(int layoutState, boolean pip) {
        return (layoutState == 0 || layoutState == 1) && !pip;
    }

    /** Tap to pause keeps controls up while paused, except when forced (resume) or in PiP. */
    static boolean holdControlsWhilePaused(boolean tapTogglesPlayback, boolean forceHide,
                                           boolean playing, boolean pip) {
        return tapTogglesPlayback && !forceHide && !playing && !pip;
    }
}
