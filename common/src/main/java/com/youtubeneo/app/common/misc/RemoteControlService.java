package com.youtubeneo.app.common.misc;

import android.app.Notification;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.IBinder;

import androidx.annotation.Nullable;

import com.youtubeneo.sharedutils.helpers.AppInfoHelpers;
import com.youtubeneo.sharedutils.helpers.Helpers;
import com.youtubeneo.sharedutils.mylogger.Log;
import com.youtubeneo.app.common.R;
import com.youtubeneo.app.common.app.presenters.PlaybackPresenter;
import com.youtubeneo.app.common.app.views.ViewManager;
import com.youtubeneo.app.common.prefs.RemoteControlData;
import com.youtubeneo.app.common.utils.Utils;
import com.youtubeneo.youtubeapi.service.YouTubeServiceManager;

public class RemoteControlService extends Service {
    private static final String TAG = RemoteControlService.class.getSimpleName();
    private static final int NOTIFICATION_ID = RemoteControlService.class.hashCode();

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        Log.d(TAG, "onBind: %s", Helpers.toString(intent));

        return null;
    }

    @Override
    public void onCreate() {
        super.onCreate();

        // https://stackoverflow.com/questions/46445265/android-8-0-java-lang-illegalstateexception-not-allowed-to-start-service-inten
        // NOTE: it's impossible to hide notification on Android 9 and above
        // https://stackoverflow.com/questions/10962418/how-to-startforeground-without-showing-notification
        try {
            startForeground(NOTIFICATION_ID, createNotification());
        } catch (Exception e) {
            // NullPointerException: Attempt to read from field 'int com.android.server.am.UidRecord.curProcState' on a null object reference
            // ForegroundServiceStartNotAllowedException: Service.startForeground() not allowed due to mAllowStartForeground false (Android 14)
            e.printStackTrace();
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        Log.d(TAG, "onStartCommand: %s", Helpers.toString(intent));

        PlaybackPresenter.instance(getApplicationContext()); // init RemoteControlListener
        StreamReminderService.instance(getApplicationContext()).startStop(); // init reminder service
        updateDialServer();

        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        DialServer.startStop(false, null);
        super.onDestroy();
    }

    /**
     * DIAL makes the device show up in the cast dialog of YouTube apps on the same network.
     */
    private void updateDialServer() {
        Context context = getApplicationContext();
        RemoteControlData data = RemoteControlData.instance(context);
        DialServer.startStop(data.isDialEnabled(), () -> new DialServer(
                context,
                data.getDialUdn(),
                String.format("%s (%s)", Helpers.getUserDeviceName(context), AppInfoHelpers.getAppLabel(context)),
                YouTubeServiceManager.instance().getRemoteControlService(),
                () -> ViewManager.instance(context).moveAppToForeground()));
    }

    private Notification createNotification() {
        String remoteControl = getString(R.string.settings_remote_control);
        String serviceStarted = getString(R.string.background_service_started);

        return Utils.createNotification(
                getApplicationContext(),
                getApplicationInfo().icon,
                String.format("%s: %s", remoteControl, serviceStarted),
                ViewManager.instance(getApplicationContext()).getRootActivity());
    }
}
