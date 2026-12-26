package com.youtubeneo.app.mobile.ui.signin;

import android.app.Activity;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.provider.Settings;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.LifecycleOwner;

import com.youtubeneo.app.mobile.ui.browse.MobileBrowseActivity;
import com.youtubeneo.app.tv.R;

/**
 * Brings YouTube Neo back to the foreground when the OAuth device-code flow completes while the
 * user is still looking at Google's browser page ("device connected").
 *
 * The completion signal is the validated token exchange (RFC 8628: the token endpoint returned an
 * access/refresh token which the account manager stored); the browser URL is never read or
 * matched. On Android 10+ the automatic return is only attempted when the app is allowed to start
 * an activity from the background; otherwise a system PendingIntent notification (tap to return) is
 * posted so the user is never stranded.
 */
public final class SignInReturnController {
    private static final String CHANNEL_ID = "sign_in_return";
    private static final int NOTIFICATION_ID = 0x594E; // "YN"

    private SignInReturnController() {}

    /** Returns to Home and finishes the sign-in screen. Safe to call when already in the foreground. */
    public static void returnToApp(Activity activity) {
        if (activity == null) {
            return;
        }
        Context context = activity.getApplicationContext();
        boolean resumed = !activity.isFinishing()
                && activity instanceof LifecycleOwner
                && ((LifecycleOwner) activity).getLifecycle().getCurrentState()
                        .isAtLeast(Lifecycle.State.RESUMED);
        returnToApp(context, resumed);
        if (!activity.isFinishing()) {
            activity.finish();
        }
    }

    /** Background completion: no Activity to finish; posts notification / attempts launch. */
    public static void returnToApp(Context context) {
        returnToApp(context, false);
    }

    /**
     * Context variant used by the phone app. {@code resumed} must be true when one of the app's
     * Activities is in the foreground, so a foreground completion does not post a redundant
     * "Tap to return" notification.
     */
    public static void returnToApp(Context context, boolean resumed) {
        if (context == null) {
            return;
        }
        int sdk = Build.VERSION.SDK_INT;
        boolean overlay = canDrawOverlays(context);
        boolean notifications = notificationsEnabled(context);

        if (SignInReturnPolicy.shouldPostFallback(sdk, resumed, overlay, notifications)) {
            postReturnNotification(context);
        }

        // Attempt an automatic return; on Android 10+ this is dropped when blocked, but the
        // notification fallback above covers that case. Never crash the completion path.
        try {
            Intent intent = new Intent(context, MobileBrowseActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP
                            | Intent.FLAG_ACTIVITY_SINGLE_TOP
                            | Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(intent);
        } catch (RuntimeException ignored) {
            // Fall back to the notification only.
        }
    }

    /** Removes the tap-to-return notification once Home is back in front. */
    public static void clear(Context context) {
        if (context == null) {
            return;
        }
        try {
            NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID);
        } catch (RuntimeException ignored) {
            // Best effort.
        }
    }

    private static boolean canDrawOverlays(Context context) {
        if (Build.VERSION.SDK_INT < 23) {
            return false;
        }
        try {
            return Settings.canDrawOverlays(context);
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static boolean notificationsEnabled(Context context) {
        try {
            return NotificationManagerCompat.from(context).areNotificationsEnabled();
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static void postReturnNotification(Context context) {
        ensureChannel(context);
        Intent open = new Intent(context, MobileBrowseActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP
                        | Intent.FLAG_ACTIVITY_SINGLE_TOP
                        | Intent.FLAG_ACTIVITY_NEW_TASK);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) {
            flags |= PendingIntent.FLAG_IMMUTABLE;
        }
        PendingIntent content = PendingIntent.getActivity(context, NOTIFICATION_ID, open, flags);
        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification_small)
                .setContentTitle(context.getString(R.string.mobile_signin_return_title))
                .setContentText(context.getString(R.string.mobile_signin_return_body))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(content);
        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, builder.build());
        } catch (RuntimeException ignored) {
            // Notification permission revoked between the check and notify: nothing else to do.
        }
    }

    private static void ensureChannel(Context context) {
        if (Build.VERSION.SDK_INT < 26) {
            return;
        }
        NotificationManager manager =
                (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null || manager.getNotificationChannel(CHANNEL_ID) != null) {
            return;
        }
        NotificationChannel channel = new NotificationChannel(CHANNEL_ID,
                context.getString(R.string.mobile_signin_return_channel),
                NotificationManager.IMPORTANCE_HIGH);
        manager.createNotificationChannel(channel);
    }
}
