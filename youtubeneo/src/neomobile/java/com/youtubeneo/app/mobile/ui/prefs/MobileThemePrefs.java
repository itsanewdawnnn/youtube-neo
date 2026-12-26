package com.youtubeneo.app.mobile.ui.prefs;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;

import androidx.appcompat.app.AppCompatDelegate;

/**
 * Persistence for the in-app Theme setting (System / Light / Dark) and a single
 * entry point for applying the current choice to {@link AppCompatDelegate}.
 *
 * Default is {@link Mode#SYSTEM} (MODE_NIGHT_FOLLOW_SYSTEM). Apply on every
 * process start from {@code MobileApplication.onCreate} so the first activity
 * inflates with the correct mode (no recreate-flicker).
 */
public final class MobileThemePrefs {
    private static final String PREFS_NAME = "mobile_theme_prefs";
    private static final String KEY_MODE = "mode";

    public enum Mode {
        SYSTEM(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM),
        LIGHT(AppCompatDelegate.MODE_NIGHT_NO),
        DARK(AppCompatDelegate.MODE_NIGHT_YES);

        public final int delegateMode;

        Mode(int delegateMode) {
            this.delegateMode = delegateMode;
        }
    }

    private static final String KEY_PURE_BLACK = "pure_black";

    private MobileThemePrefs() {}

    /** True when dark mode should use true-black (AMOLED) surfaces. No effect in light mode. */
    public static boolean isPureBlack(Context context) {
        return prefs(context).getBoolean(KEY_PURE_BLACK, false);
    }

    public static void setPureBlack(Context context, boolean enabled) {
        prefs(context).edit().putBoolean(KEY_PURE_BLACK, enabled).apply();
    }

    public static Mode getMode(Context context) {
        String raw = prefs(context).getString(KEY_MODE, Mode.SYSTEM.name());
        try {
            return Mode.valueOf(raw);
        } catch (IllegalArgumentException e) {
            return Mode.SYSTEM;
        }
    }

    public static void setMode(Context context, Mode mode) {
        prefs(context).edit().putString(KEY_MODE, mode.name()).apply();
        apply(mode);
    }

    /** Apply the persisted mode now. Safe to call multiple times. */
    public static void apply(Context context) {
        apply(getMode(context));
    }

    /**
     * Wraps an activity base context so its resources resolve the persisted Theme choice
     * (values/ vs values-night/). Shared by every phone activity, including the player host.
     */
    public static Context wrap(Context base) {
        if (base == null) {
            return null;
        }
        Mode mode = getMode(base);
        boolean pureBlack = isPureBlack(base);
        if (mode == Mode.SYSTEM && !pureBlack) {
            return base; // Inherit whatever uiMode the system gave us.
        }
        // Copy the base configuration so density, size, locale and orientation survive the
        // override; a fresh Configuration would reset those fields to defaults.
        Configuration overrideConfig = new Configuration(base.getResources().getConfiguration());
        if (pureBlack) {
            overrideConfig.screenLayout = (base.getResources().getConfiguration().screenLayout
                    & ~Configuration.SCREENLAYOUT_ROUND_MASK) | Configuration.SCREENLAYOUT_ROUND_YES;
        }
        if (mode == Mode.SYSTEM) {
            return base.createConfigurationContext(overrideConfig);
        }
        int nightBit = (mode == Mode.DARK)
                ? Configuration.UI_MODE_NIGHT_YES
                : Configuration.UI_MODE_NIGHT_NO;
        int baseUiMode = base.getResources().getConfiguration().uiMode
                & ~Configuration.UI_MODE_NIGHT_MASK;
        overrideConfig.uiMode = baseUiMode | nightBit;
        return base.createConfigurationContext(overrideConfig);
    }

    /** True when the configured theme resolves to dark (for custom non-AppCompat screens). */
    public static boolean isNight(Context context) {
        Mode mode = getMode(context);
        if (mode == Mode.DARK) {
            return true;
        }
        if (mode == Mode.LIGHT) {
            return false;
        }
        return (context.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
    }

    private static void apply(Mode mode) {
        AppCompatDelegate.setDefaultNightMode(mode.delegateMode);
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }
}
