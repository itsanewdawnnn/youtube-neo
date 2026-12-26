package com.youtubeneo.app.mobile.ui.browse;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.RadioGroup;

import androidx.appcompat.widget.SwitchCompat;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.youtubeneo.app.common.app.models.data.SettingsItem;
import com.youtubeneo.app.common.utils.SimplePlaybackSettings;
import com.youtubeneo.app.mobile.notifications.NotificationPollWorker;
import com.youtubeneo.app.mobile.stats.StatsDialogs;
import com.youtubeneo.app.mobile.stats.StatsReporter;
import com.youtubeneo.app.mobile.ui.prefs.MobileNotificationPrefs;
import com.youtubeneo.app.mobile.ui.prefs.MobileThemePrefs;
import com.youtubeneo.app.tv.R;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The phone Settings list: the phone-only rows plus the shared settings entries. Shared by the
 * Settings screen ({@link MobileSettingsActivity}) and the Settings section fallback in
 * {@link MobileBrowseFragment}.
 */
final class MobileSettingsRows {
    private static final int REQ_POST_NOTIFICATIONS = 4712;
    private static volatile boolean sThemeChanged;

    private MobileSettingsRows() {
    }

    /** True once after the Theme row changed the theme: the caller should recreate() to pick it up. */
    static boolean consumeThemeChanged() {
        boolean changed = sThemeChanged;
        sThemeChanged = false;
        return changed;
    }

    /**
     * The phone Settings list, grouped by topic with the most used groups first: the phone-only rows
     * (Theme, Notifications, ...) sit in their groups next to the shared entries, picked out by title.
     * The shared ColorScheme picker is TV-only (all 8 schemes are dark variants) and isn't
     * surfaced here, so Theme is a dedicated Day-Night dialog that drives {@link MobileThemePrefs}.
     */
    static List<SettingsItem> build(Activity context, List<SettingsItem> sharedItems) {
        List<SettingsItem> items = new ArrayList<>();
        if (context == null) {
            if (sharedItems != null) {
                items.addAll(sharedItems);
            }
            return items;
        }

        Map<String, SettingsItem> shared = new LinkedHashMap<>();
        if (sharedItems != null) {
            for (SettingsItem item : sharedItems) {
                shared.put(item.title, item);
            }
        }
        // Remote control and Auto frame rate are TV-side features.
        shared.remove(context.getString(R.string.settings_about));
        shared.remove(context.getString(R.string.settings_remote_control));
        shared.remove(context.getString(R.string.auto_frame_rate));

        // Playback
        items.add(header(context, R.string.mobile_settings_group_playback));
        shared.remove(context.getString(R.string.settings_player));
        items.add(row(context, R.string.playback_settings,
                () -> SimplePlaybackSettings.showPlaybackSettingsDialog(context), R.drawable.ic_modern_settings));
        take(context, shared, items, R.string.subtitle_category_title);
        take(context, shared, items, R.string.content_block_provider);
        take(context, shared, items, R.string.dearrow_provider);

        // Appearance
        items.add(header(context, R.string.mobile_settings_group_appearance));
        items.add(new PhoneSettingsItem(context.getString(R.string.mobile_theme_title),
                () -> showThemeDialog(context), R.drawable.settings_theme,
                context.getString(R.string.mobile_pure_black_title)));
        take(context, shared, items, R.string.settings_main_ui);

        // Content & notifications
        items.add(header(context, R.string.mobile_settings_group_content));
        take(context, shared, items, R.string.settings_general);
        take(context, shared, items, R.string.settings_search);
        items.add(row(context, R.string.mobile_notifications_title,
                () -> showNotificationsToggle(context), R.drawable.settings_notifications));

        // Account & data
        items.add(header(context, R.string.mobile_settings_group_account));
        take(context, shared, items, R.string.settings_accounts);
        take(context, shared, items, R.string.settings_language_country);
        take(context, shared, items, R.string.app_backup_restore);
        if (StatsReporter.isConfigured(context)) {
            items.add(row(context, R.string.mobile_stats_title,
                    () -> StatsDialogs.showSettingsPicker(context), R.drawable.settings_stats));
        }
        // Anything added by shared settings must still show up.
        items.addAll(shared.values());
        return items;
    }

    private static SettingsItem header(Context context, int titleRes) {
        return new SettingsHeader(context.getString(titleRes));
    }

    private static SettingsItem row(Context context, int titleRes, Runnable onClick, int iconRes) {
        return new SettingsItem(context.getString(titleRes), onClick, iconRes);
    }

    /** Move one shared entry, matched by its title, into the list. */
    private static void take(Context context, Map<String, SettingsItem> shared,
                             List<SettingsItem> items, int titleRes) {
        SettingsItem item = shared.remove(context.getString(titleRes));
        if (item != null) {
            items.add(item);
        }
    }

    /** Theme (System / Light / Dark) plus the pure-black switch, which only matters in dark. */
    private static void showThemeDialog(Activity context) {
        View view = LayoutInflater.from(context).inflate(R.layout.mobile_theme_dialog, null);
        RadioGroup group = view.findViewById(R.id.theme_modes);
        SwitchCompat pureBlack = view.findViewById(R.id.theme_pure_black);
        int[] ids = {R.id.theme_system, R.id.theme_light, R.id.theme_dark}; // Mode order
        MobileThemePrefs.Mode[] modes = MobileThemePrefs.Mode.values();
        MobileThemePrefs.Mode current = MobileThemePrefs.getMode(context);
        group.check(ids[current.ordinal()]);
        pureBlack.setChecked(MobileThemePrefs.isPureBlack(context));
        pureBlack.setEnabled(current != MobileThemePrefs.Mode.LIGHT);

        AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle(R.string.mobile_theme_title)
                .setView(view)
                .create();
        for (int i = 0; i < ids.length; i++) {
            MobileThemePrefs.Mode mode = modes[i];
            view.findViewById(ids[i]).setOnClickListener(v -> {
                dialog.dismiss();
                if (mode != current) {
                    MobileThemePrefs.setMode(context, mode);
                    applyTheme(context);
                }
            });
        }
        pureBlack.setOnCheckedChangeListener((button, checked) -> {
            dialog.dismiss();
            MobileThemePrefs.setPureBlack(context, checked);
            applyTheme(context);
        });
        dialog.show();
    }

    private static void applyTheme(Activity context) {
        // MotherActivity is a FragmentActivity (not AppCompatActivity), so setDefaultNightMode does
        // not auto-recreate. MobileActivity reads the pref in attachBaseContext, so a manual
        // recreate() pulls in the new uiMode override.
        // Screens underneath (Home under the Settings screen) re-check this when they resume.
        sThemeChanged = true;
        context.recreate();
    }

    /**
     * Phone-only "Upload notifications" off / all / bell-only choice (Part 2 — push). Drives
     * {@link MobileNotificationPrefs} and (re)schedules {@link NotificationPollWorker}. On enable,
     * asks for the Android 13+ POST_NOTIFICATIONS permission via the host activity.
     */
    private static void showNotificationsToggle(Activity context) {
        String[] labels = {
                context.getString(R.string.mobile_notifications_option_off),
                context.getString(R.string.mobile_notifications_option_all),
                context.getString(R.string.mobile_notifications_option_bell),
        };
        boolean enabled = MobileNotificationPrefs.isEnabled(context);
        int checked = !enabled ? 0 : MobileNotificationPrefs.isBellOnly(context) ? 2 : 1;
        new AlertDialog.Builder(context)
                .setTitle(R.string.mobile_notifications_title)
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    boolean turnOn = which != 0;
                    dialog.dismiss();
                    if (turnOn) {
                        MobileNotificationPrefs.setBellOnly(context, which == 2);
                    }
                    if (turnOn == enabled) {
                        return;
                    }
                    MobileNotificationPrefs.setEnabled(context, turnOn);
                    MobileNotificationPrefs.setPrompted(context); // chose here; never prompt on launch
                    NotificationPollWorker.schedule(context);
                    if (turnOn) {
                        requestPostNotificationsPermission(context);
                    }
                })
                .show();
    }

    /** Best-effort Android 13+ POST_NOTIFICATIONS request; posting silently no-ops without it. */
    private static void requestPostNotificationsPermission(Activity activity) {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(activity,
                Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(
                    activity, new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_POST_NOTIFICATIONS);
        }
    }
}
