package com.youtubeneo.app.mobile.ui.playback;

import static org.junit.Assert.assertEquals;

import android.app.Activity;
import android.app.Application;
import android.view.View;
import android.widget.FrameLayout;

import com.youtubeneo.app.tv.R;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

import java.util.concurrent.atomic.AtomicInteger;

/** E-24 regression tests for the extracted phone player chrome controller. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class PlayerChromeControllerTest {
    private static final class FakeHost implements PlayerChromeController.Host {
        View root;
        View overlayRoot;
        View actionRail;
        View backButton;
        int layoutState;
        boolean modern;
        boolean pip;
        boolean landscape;
        final AtomicInteger toggles = new AtomicInteger();

        @Override public View getRootView() { return root; }
        @Override public View getOverlaySearchRoot() { return overlayRoot; }
        @Override public int getLayoutState() { return layoutState; }
        @Override public boolean isModern() { return modern; }
        @Override public boolean isInPipMode() { return pip; }
        @Override public boolean isLandscape() { return landscape; }
        @Override public void toggleFullscreen() { toggles.incrementAndGet(); }
        @Override public View getShortsActionRail() { return actionRail; }
        @Override public View getShortsBackButton() { return backButton; }
    }

    private static View view(Activity activity, int id) {
        View v = new View(activity);
        v.setId(id);
        return v;
    }

    @Test
    public void controlsDocksAndShortsChromeRespectLayoutState() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        FrameLayout root = new FrameLayout(activity);
        View transport = view(activity, R.id.transport_row);
        View progress = view(activity, R.id.playback_progress);
        View controlsDock = view(activity, R.id.controls_dock);
        View secondaryDock = view(activity, R.id.secondary_controls_dock);
        View timeInfo = view(activity, R.id.time_info);
        root.addView(transport);
        root.addView(progress);
        root.addView(controlsDock);
        root.addView(secondaryDock);
        root.addView(timeInfo);

        FakeHost host = new FakeHost();
        host.root = root;
        host.actionRail = view(activity, R.id.mobile_shorts_action_rail);
        host.backButton = view(activity, R.id.mobile_shorts_back_btn);
        PlayerChromeController controller = new PlayerChromeController(host);

        controller.setShortsControlsVisible(true);
        assertEquals(View.VISIBLE, transport.getVisibility());
        assertEquals(View.VISIBLE, progress.getVisibility());
        assertEquals(View.VISIBLE, controlsDock.getVisibility());
        controller.setShortsControlsVisible(false);
        assertEquals(View.INVISIBLE, transport.getVisibility());
        assertEquals(View.INVISIBLE, progress.getVisibility());

        host.layoutState = 2; // Shorts
        controller.applyShortsDocks();
        assertEquals(View.INVISIBLE, controlsDock.getVisibility());
        assertEquals(View.INVISIBLE, secondaryDock.getVisibility());
        assertEquals(View.INVISIBLE, timeInfo.getVisibility());

        controller.setShortsChrome(false);
        assertEquals(View.VISIBLE, host.actionRail.getVisibility());
        // Shorts header has no back arrow (like m.youtube.com/shorts).
        assertEquals(View.INVISIBLE, host.backButton.getVisibility());
        assertEquals(View.INVISIBLE, transport.getVisibility());

        // Shorts keeps the Leanback seek bar hidden even when the chrome is revealed: only the thin
        // Shorts progress line is shown.
        transport.setVisibility(View.VISIBLE);
        progress.setVisibility(View.VISIBLE);
        controller.setShortsChrome(true);
        assertEquals(View.VISIBLE, host.actionRail.getVisibility());
        assertEquals(View.INVISIBLE, host.backButton.getVisibility());
        assertEquals(View.INVISIBLE, transport.getVisibility());
        assertEquals(View.INVISIBLE, progress.getVisibility());

        transport.setVisibility(View.VISIBLE);
        progress.setVisibility(View.VISIBLE);
        controller.hideShortsTransportRow();
        assertEquals(View.INVISIBLE, transport.getVisibility());
        assertEquals(View.INVISIBLE, progress.getVisibility());

        host.layoutState = 0; // landscape full screen: back button is not touched by Shorts chrome
        host.backButton.setVisibility(View.VISIBLE);
        controller.setShortsChrome(false);
        assertEquals(View.INVISIBLE, host.actionRail.getVisibility());
        assertEquals(View.VISIBLE, host.backButton.getVisibility());
    }

    @Test
    public void overlayDecorHidesForStripAndModern() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        FrameLayout overlay = new FrameLayout(activity);
        View controlsCard = view(activity, R.id.controls_card);
        View qualityInfo = view(activity, R.id.quality_info);
        View dateTime = view(activity, R.id.date_time);
        overlay.addView(controlsCard);
        overlay.addView(qualityInfo);
        overlay.addView(dateTime);

        FakeHost host = new FakeHost();
        host.overlayRoot = overlay;
        PlayerChromeController controller = new PlayerChromeController(host);

        controller.applyOverlayDecorVisibility(false);
        assertEquals(View.VISIBLE, controlsCard.getVisibility());
        assertEquals(View.VISIBLE, qualityInfo.getVisibility());
        assertEquals(View.VISIBLE, dateTime.getVisibility());

        controller.applyOverlayDecorVisibility(true);
        assertEquals(View.GONE, controlsCard.getVisibility());
        assertEquals(View.GONE, qualityInfo.getVisibility());
        assertEquals(View.GONE, dateTime.getVisibility());

        controller.applyOverlayDecorVisibility(false);
        host.modern = true;
        controller.applyOverlayDecorVisibility(false);
        assertEquals(View.GONE, controlsCard.getVisibility());
        assertEquals(View.GONE, qualityInfo.getVisibility());
        assertEquals(View.GONE, dateTime.getVisibility());
    }

    @Test
    public void exitFullscreenButtonShowsOnlyInLandscapeClassicFullscreenAndClicksOnce() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        FrameLayout root = new FrameLayout(activity);
        View button = view(activity, R.id.mobile_exit_fullscreen);
        root.addView(button);

        FakeHost host = new FakeHost();
        host.root = root;
        PlayerChromeController controller = new PlayerChromeController(host);

        controller.updateExitFullscreenButton();
        assertEquals(View.GONE, button.getVisibility());

        host.landscape = true;
        controller.updateExitFullscreenButton();
        assertEquals(View.VISIBLE, button.getVisibility());
        button.performClick();
        assertEquals(1, host.toggles.get());

        controller.updateExitFullscreenButton();
        button.performClick();
        assertEquals(2, host.toggles.get()); // no duplicate listener

        host.pip = true;
        controller.updateExitFullscreenButton();
        assertEquals(View.GONE, button.getVisibility());

        host.pip = false;
        host.modern = true;
        controller.updateExitFullscreenButton();
        assertEquals(View.GONE, button.getVisibility());

        host.modern = false;
        host.layoutState = 1;
        controller.updateExitFullscreenButton();
        assertEquals(View.GONE, button.getVisibility());
    }
}
