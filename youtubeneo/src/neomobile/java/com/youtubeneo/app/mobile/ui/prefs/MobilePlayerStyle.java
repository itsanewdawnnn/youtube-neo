package com.youtubeneo.app.mobile.ui.prefs;

/**
 * Phone player style. The Settings picker was removed, so the app always uses the Modern style:
 * phone-style controls (ModernPlayerChrome) and a tap on the video shows or hides them.
 * <ul>
 *   <li>{@link Style#CLASSIC}: the original Leanback control rows (kept for the player code paths
 *   that still reference them; no longer selectable).</li>
 *   <li>{@link Style#MODERN}: phone-style controls. The current, fixed style.</li>
 *   <li>{@link Style#TAP_TO_PAUSE}: Modern controls with tap-to-play/pause (no longer selectable).</li>
 * </ul>
 * Shorts keep their own tap-to-pause player regardless of this style.
 */
public final class MobilePlayerStyle {
    public enum Style {
        CLASSIC, MODERN, TAP_TO_PAUSE;

        /** Phone-style controls replace the Leanback control rows. */
        public boolean isModern() {
            return this != CLASSIC;
        }

        /** A tap on the video plays/pauses instead of showing/hiding the controls. */
        public boolean tapTogglesPlayback() {
            return this == TAP_TO_PAUSE;
        }
    }

    /** The style the app always uses: Modern. */
    private static final Style STYLE = Style.MODERN;

    private MobilePlayerStyle() {}

    public static Style get() {
        return STYLE;
    }
}
