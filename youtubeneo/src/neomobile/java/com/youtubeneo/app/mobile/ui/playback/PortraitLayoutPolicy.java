package com.youtubeneo.app.mobile.ui.playback;

/**
 * E-24: pure layout decision part extracted from {@link MobilePlaybackFragment#applyMobileLayout}.
 * Decides the portrait strip/full-screen state, whether the below-video panel or Shorts info bar
 * is shown, and whether a 9:16 Short has to be fitted (pillarboxed) on a wide portrait screen.
 * It makes only decisions; the fragment still applies constraints, chrome and dashboards.
 */
final class PortraitLayoutPolicy {
    static final int LAYOUT_FULLSCREEN = 0;
    static final int LAYOUT_STRIP = 1;
    static final int LAYOUT_SHORTS = 2;

    static final class State {
        final boolean uprightFullscreen;
        final boolean strip;
        final boolean showPanel;
        final String ratio;
        final int layoutState;
        final boolean shortsFit;

        State(boolean uprightFullscreen, boolean strip, boolean showPanel, String ratio,
              int layoutState, boolean shortsFit) {
            this.uprightFullscreen = uprightFullscreen;
            this.strip = strip;
            this.showPanel = showPanel;
            this.ratio = ratio;
            this.layoutState = layoutState;
            this.shortsFit = shortsFit;
        }
    }

    static State resolve(boolean portrait, boolean inPip, boolean hasVideo, boolean isShorts,
                         boolean videoVertical, boolean uprightFullscreen,
                         int screenWidthDp, int screenHeightDp) {
        boolean upright = VerticalFullscreenPolicy.stillValid(
                uprightFullscreen, portrait, isShorts, videoVertical);
        boolean strip = portrait && !inPip && hasVideo && !upright;
        boolean showPanel = strip && !isShorts;
        String ratio = isShorts ? "H,9:16" : "H,16:9";
        int layoutState = !strip ? LAYOUT_FULLSCREEN : (isShorts ? LAYOUT_SHORTS : LAYOUT_STRIP);
        boolean widePortrait = screenWidthDp * 16 > screenHeightDp * 10;
        boolean shortsFit = layoutState == LAYOUT_SHORTS && widePortrait;
        return new State(upright, strip, showPanel, ratio, layoutState, shortsFit);
    }

    private PortraitLayoutPolicy() {}
}
