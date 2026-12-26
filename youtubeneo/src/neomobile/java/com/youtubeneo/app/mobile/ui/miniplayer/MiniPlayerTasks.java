package com.youtubeneo.app.mobile.ui.miniplayer;

import android.app.ActivityManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import com.youtubeneo.app.mobile.ui.browse.MobileBrowseActivity;
import com.youtubeneo.app.mobile.ui.playback.MobilePlaybackActivity;
import com.youtubeneo.app.tv.ui.main.SplashActivity;

import java.util.List;

/**
 * Task helpers for the single-task phone app and mini-player (#96). All app screens share one task,
 * so Recent Apps shows one card; the retained playback session keeps the engine alive while the
 * minimised player Activity is finished. These helpers find the browse/app task, bring it forward
 * and expand the player (reusing a legacy separate player task when one exists).
 */
public final class MiniPlayerTasks {
    private MiniPlayerTasks() {}

    /** The app's browse task (any task whose root is not the player), or null when there is none. */
    private static ActivityManager.AppTask findBrowseTask(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP) {
            return null; // getAppTasks() is API 21 (#116)
        }
        try {
            ActivityManager am = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
            List<ActivityManager.AppTask> tasks = am != null ? am.getAppTasks() : null;
            if (tasks == null) {
                return null;
            }
            String player = MobilePlaybackActivity.class.getName();
            String splash = SplashActivity.class.getName();
            for (ActivityManager.AppTask task : tasks) {
                ActivityManager.RecentTaskInfo info = task.getTaskInfo();
                Intent base = info != null ? info.baseIntent : null;
                ComponentName root = base != null ? base.getComponent() : null;
                // The splash runs in its own hidden singleInstance task. It is not the browse
                // task; bringing it forward would only restart the splash instead of Home.
                if (root != null && !player.equals(root.getClassName())
                        && !splash.equals(root.getClassName()) && !isEmpty(info)) {
                    return task;
                }
            }
        } catch (RuntimeException e) {
            // Task lookup is best effort; callers fall back to starting Home.
        }
        return null;
    }

    /**
     * A task with no screens left is only a Recents entry: bringing it forward replays the intent
     * that created it, so after a cold start from a link the same video would just open again.
     */
    @SuppressWarnings("deprecation")
    private static boolean isEmpty(ActivityManager.RecentTaskInfo info) {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.M ? info.numActivities == 0 : info.id == -1;
    }

    public static boolean hasBrowseTask(Context context) {
        return findBrowseTask(context) != null;
    }

    /** A legacy separate player task, or null when there is none (or it has no live activity). */
    private static ActivityManager.AppTask findPlayerTask(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP) {
            return null;
        }
        try {
            ActivityManager am = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
            List<ActivityManager.AppTask> tasks = am != null ? am.getAppTasks() : null;
            if (tasks == null) {
                return null;
            }
            String player = MobilePlaybackActivity.class.getName();
            for (ActivityManager.AppTask task : tasks) {
                ActivityManager.RecentTaskInfo info = task.getTaskInfo();
                if (info == null || isEmpty(info)) {
                    continue;
                }
                Intent base = info.baseIntent;
                ComponentName root = base != null ? base.getComponent() : null;
                if (root != null && player.equals(root.getClassName())) {
                    return task;
                }
            }
        } catch (RuntimeException e) {
            // Best effort; caller falls back to starting the singleTask player.
        }
        return null;
    }

    /**
     * Brings an existing separate player task to the front without recreating its Activity, so the
     * same player engine / MediaSession stays attached. Returns false when no such task exists.
     */
    public static boolean bringExistingPlayerToFront(Context context) {
        ActivityManager.AppTask task = findPlayerTask(context);
        if (task == null || Build.VERSION.SDK_INT < 21) {
            return false;
        }
        try {
            task.moveToFront();
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** Extra on the expand intent: the player slides up into view (see MobilePlaybackActivity). */
    public static final String EXTRA_EXPAND = "mini_player_expand";

    /** Expand: bring the (parked) player to the front; it animates itself in. */
    public static void expandPlayer(Context context) {
        if (bringExistingPlayerToFront(context)) {
            return;
        }
        Intent intent = new Intent(context, MobilePlaybackActivity.class)
                .putExtra(EXTRA_EXPAND, true);
        context.startActivity(intent);
    }

    /**
     * Bring the browse task to the front as it was left, or Home when the task list has none. A link
     * opened while the app runs drops the still-live browse task from that list (the splash it goes
     * through shares its affinity), and there is no task list at all on Android 4.4. Home is
     * singleTask, so starting it finds the existing screen either way. ViewManager.startView() can't
     * be used for this: it believes Home is already on top and does nothing (#133).
     */
    public static void bringBrowseForward(Context context) {
        ActivityManager.AppTask task = findBrowseTask(context);
        if (task != null && Build.VERSION.SDK_INT >= 21) {
            try {
                task.moveToFront();
                return;
            } catch (RuntimeException e) {
                // fall through to starting Home
            }
        }
        Context appContext = context.getApplicationContext();
        (appContext != null ? appContext : context).startActivity(
                new Intent(context, MobileBrowseActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }
}
