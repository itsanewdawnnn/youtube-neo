package com.youtubeneo.app.mobile.ui.signin;

/**
 * Decides how the app returns to the foreground when the device-code sign-in completes while the
 * browser is still showing Google's "device connected" page.
 *
 * Android 10 (API 29) blocks background activity launches. The documented exemptions include a
 * visible window, a system-sent PendingIntent (notification tap) and a user-granted
 * SYSTEM_ALERT_WINDOW permission
 * (https://developer.android.com/guide/components/activities/secure-bal-b).
 * When no automatic return is allowed, a tap-to-return notification is posted instead of relying on
 * a background launch the system will drop.
 */
public final class SignInReturnPolicy {
    static final int BAL_RESTRICTED_SDK = 29;
    /** Android 13 (API 33) requires the runtime POST_NOTIFICATIONS permission. */
    static final int NOTIFICATION_PERMISSION_SDK = 33;

    private SignInReturnPolicy() {}

    public static boolean canAutoReturn(int sdkInt, boolean resumed, boolean overlayPermission) {
        return sdkInt < BAL_RESTRICTED_SDK || resumed || overlayPermission;
    }

    public static boolean shouldPostFallback(int sdkInt, boolean resumed, boolean overlayPermission,
                                             boolean notificationsEnabled) {
        return notificationsEnabled && !canAutoReturn(sdkInt, resumed, overlayPermission);
    }

    /**
     * On Android 13+ the notification fallback needs the runtime permission. Ask for it BEFORE
     * the browser opens: asking and launching the Custom Tab in the same call leaves the system
     * dialog unanswered behind the browser, so the fallback notification could never be posted.
     */
    public static boolean needsNotificationPermissionRequest(int sdkInt, boolean granted) {
        return sdkInt >= NOTIFICATION_PERMISSION_SDK && !granted;
    }

    /** What a recreated sign-in screen should do after the process was killed. */
    public enum RestoreAction {
        /** A poll from this process is still alive (rotation): reattach to it. */
        REATTACH,
        /** A saved device-code session is still inside its polling window: resume it. */
        RESUME_PENDING,
        /** The background poll already completed: close the restored screen. */
        COMPLETED,
        /** Nothing to resume: show the error + Retry UI. */
        SHOW_ERROR
    }

    public static RestoreAction restoredAction(boolean running, boolean pendingSession,
                                               boolean completedInBackground) {
        if (running) {
            return RestoreAction.REATTACH;
        }
        if (completedInBackground) {
            return RestoreAction.COMPLETED;
        }
        if (pendingSession) {
            return RestoreAction.RESUME_PENDING;
        }
        return RestoreAction.SHOW_ERROR;
    }
}
