package com.youtubeneo.app.mobile.ui.playback;

import android.view.View;

import com.youtubeneo.app.tv.R;

/**
 * E-24: owns the phone player chrome view visibility (Leanback transport row/docks, Shorts chrome,
 * overlay metadata and the Classic landscape exit-fullscreen button). The fragment supplies the
 * current views/state through {@link Host}; the decision rules live in {@link PlayerChromePolicy}.
 */
final class PlayerChromeController {
    interface Host {
        View getRootView();

        View getOverlaySearchRoot();

        int getLayoutState();

        boolean isModern();

        boolean isInPipMode();

        boolean isLandscape();

        void toggleFullscreen();

        View getShortsActionRail();

        View getShortsBackButton();
    }

    private final Host mHost;

    PlayerChromeController(Host host) {
        mHost = host;
    }

    /**
     * Toggle the Leanback control row. In Shorts the Leanback seek bar is replaced by the thin
     * Shorts progress line, so callers keep the row hidden; INVISIBLE keeps its layout slot so
     * nothing reflows when it comes back outside Shorts.
     */
    void setShortsControlsVisible(boolean visible) {
        View root = mHost.getRootView();
        if (root == null) {
            return;
        }
        boolean shorts = mHost.getLayoutState() == 2;
        // Shorts never shows the Leanback seek bar: the thin Shorts progress line replaces it.
        boolean show = visible && !shorts;
        View transportRow = root.findViewById(R.id.transport_row);
        if (transportRow != null) {
            transportRow.setVisibility(show ? View.VISIBLE : View.INVISIBLE);
        }
        View progress = root.findViewById(R.id.playback_progress);
        if (progress != null) {
            progress.setVisibility(show ? View.VISIBLE : View.INVISIBLE);
        }
        applyShortsDocks();
    }

    /** Shorts: keep the Leanback transport row and its seek bar hidden (one progress line only). */
    void hideShortsTransportRow() {
        View root = mHost.getRootView();
        if (root == null) {
            return;
        }
        for (int id : new int[]{R.id.transport_row, R.id.playback_progress}) {
            View view = root.findViewById(id);
            if (view != null && view.getVisibility() != View.INVISIBLE) {
                view.setVisibility(View.INVISIBLE);
            }
        }
    }

    /** Hide the Leanback button rows and time readout in Shorts, show them everywhere else. */
    void applyShortsDocks() {
        View root = mHost.getRootView();
        if (root == null) {
            return;
        }
        int docks = PlayerChromePolicy.shortsDocksVisibility(mHost.getLayoutState() == 2);
        for (int id : new int[]{R.id.controls_dock, R.id.secondary_controls_dock, R.id.time_info}) {
            View dock = root.findViewById(id);
            if (dock != null && dock.getVisibility() != docks) {
                dock.setVisibility(docks);
            }
        }
    }

    /** Hide/show the overlay metadata (title/quality/clock) in the strip and in Modern styles. */
    void applyOverlayDecorVisibility(boolean strip) {
        View searchRoot = mHost.getOverlaySearchRoot();
        if (searchRoot == null) {
            return;
        }
        boolean hide = PlayerChromePolicy.hideOverlayDecor(strip, mHost.isModern());
        for (int id : new int[]{R.id.controls_card, R.id.quality_info, R.id.date_time}) {
            View view = searchRoot.findViewById(id);
            if (view != null) {
                view.setVisibility(hide ? View.GONE : View.VISIBLE);
            }
        }
    }

    /**
     * Classic style's exit-full-screen button at the end of the landscape control row (#47).
     * Landscape comes from the window size or upright full-screen, not the resources, because the
     * layout state starts at 0 before the first layout and resources can lag behind a rotation.
     */
    void updateExitFullscreenButton() {
        View root = mHost.getRootView();
        if (root == null) {
            return;
        }
        View button = root.findViewById(R.id.mobile_exit_fullscreen);
        if (button == null) {
            return;
        }
        int visibility = PlayerChromePolicy.exitFullscreenVisible(mHost.isLandscape(),
                mHost.getLayoutState() == 0, mHost.isModern(), mHost.isInPipMode())
                ? View.VISIBLE : View.GONE;
        if (button.getVisibility() != visibility) {
            button.setVisibility(visibility);
        }
        if (!button.hasOnClickListeners()) {
            button.setOnClickListener(v -> mHost.toggleFullscreen());
        }
    }

    void setShortsChrome(boolean visible) {
        boolean shorts = mHost.getLayoutState() == 2;
        View actionRail = mHost.getShortsActionRail();
        if (actionRail != null) {
            actionRail.setVisibility(shorts ? View.VISIBLE : View.INVISIBLE);
        }
        View backButton = mHost.getShortsBackButton();
        if (backButton != null && shorts) {
            // Shorts has no back arrow in its header (like m.youtube.com/shorts); the back
            // button is for the other player layouts only.
            backButton.setVisibility(View.INVISIBLE);
        }
        if (shorts) {
            setShortsControlsVisible(false);
        }
    }
}
