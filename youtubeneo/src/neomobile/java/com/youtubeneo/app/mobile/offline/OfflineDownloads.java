package com.youtubeneo.app.mobile.offline;

import android.app.Activity;
import android.content.Context;
import android.widget.Toast;

import androidx.work.BackoffPolicy;
import androidx.work.Constraints;
import androidx.work.Data;
import androidx.work.ExistingWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.OneTimeWorkRequest;
import androidx.work.WorkManager;

import com.youtubeneo.app.tv.R;

import java.io.IOException;
import java.util.concurrent.TimeUnit;

/** Entry points: start / pause / resume / cancel a save, and the "Save offline" user action. */
public final class OfflineDownloads {
    private OfflineDownloads() {}

    private static String workName(String videoId) {
        return "offline_" + videoId;
    }

    /** Same rule as OfflineStore: reject ids that could escape the library folder. */
    private static boolean isValidId(String videoId) {
        try {
            OfflineStore.sanitize(videoId);
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    /** Enqueue (or re-enqueue) the download. The constraint follows the Wi-Fi-only setting. */
    public static void enqueue(Context context, String videoId) {
        if (!isValidId(videoId)) return;
        Context app = context.getApplicationContext();
        Constraints constraints = new Constraints.Builder()
                .setRequiredNetworkType(OfflinePrefs.isWifiOnly(app) ? NetworkType.UNMETERED : NetworkType.CONNECTED)
                .build();
        OneTimeWorkRequest request = new OneTimeWorkRequest.Builder(OfflineDownloadWorker.class)
                .setConstraints(constraints)
                .setInputData(new Data.Builder().putString(OfflineDownloadWorker.KEY_VIDEO_ID, videoId).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build();
        // REPLACE, not KEEP: callers cancelUniqueWork first and that cancel is asynchronous, so KEEP
        // could keep the dying request and drop this one.
        WorkManager.getInstance(app).enqueueUniqueWork(workName(videoId), ExistingWorkPolicy.REPLACE, request);
    }

    /** Stop the transfer but keep the partial file; the library shows it as Paused. */
    public static void pause(Context context, String videoId) {
        if (!isValidId(videoId)) return;
        OfflineStore store = OfflinePrefs.store(context);
        SavedVideo meta = store.get(videoId);
        if (meta != null && !meta.isDone()) {
            meta.state = SavedVideo.PAUSED;
            try {
                store.put(meta);
            } catch (IOException ignored) {
                // worker will still stop
            }
        }
        WorkManager.getInstance(context.getApplicationContext()).cancelUniqueWork(workName(videoId));
    }

    public static void resume(Context context, String videoId) {
        if (!isValidId(videoId)) return;
        OfflineStore store = OfflinePrefs.store(context);
        SavedVideo meta = store.get(videoId);
        if (meta == null || meta.isDone()) return;
        meta.state = SavedVideo.QUEUED;
        meta.reason = null;
        try {
            store.put(meta);
        } catch (IOException ignored) {
            return;
        }
        WorkManager.getInstance(context.getApplicationContext()).cancelUniqueWork(workName(videoId));
        enqueue(context, videoId);
    }

    /** Cancel any running transfer and delete everything saved for the video. */
    public static void delete(Context context, String videoId) {
        if (!isValidId(videoId)) return;
        OfflineStore store = OfflinePrefs.store(context);
        // Cancel work first, then delete; the store delete is now synchronized
        WorkManager.getInstance(context.getApplicationContext()).cancelUniqueWork(workName(videoId));
        store.delete(videoId);
    }

    public static void deleteAll(Context context) {
        OfflineStore store = OfflinePrefs.store(context);
        // Cancel all work first
        for (SavedVideo v : store.list()) {
            WorkManager.getInstance(context.getApplicationContext()).cancelUniqueWork(workName(v.videoId));
        }
        // Then delete all folders (synchronized in store)
        store.deleteAll();
    }

    /**
     * The "Save offline" action. Shows the one-time notice first. Saveability itself is decided by
     * the worker from a fresh lookup; a refusal shows in the library with its reason.
     */
    public static void saveWithNotice(final Activity activity, final String videoId, final String title,
                                      final String author) {
        if (!isValidId(videoId) || !OfflineSupport.isSupported()) {
            return;
        }
        if (!OfflinePrefs.isNoticeShown(activity)) {
            OfflineDialogs.builder(activity)
                    .setTitle(R.string.mobile_offline_notice_title)
                    .setMessage(R.string.mobile_offline_notice_message)
                    .setPositiveButton(R.string.mobile_offline_notice_save, (d, w) -> {
                        OfflinePrefs.setNoticeShown(activity);
                        chooseQuality(activity, videoId, title, author);
                    })
                    .setNegativeButton(android.R.string.cancel, null)
                    .show();
        } else {
            chooseQuality(activity, videoId, title, author);
        }
    }

    static final int[] QUALITIES = {1080, 720, 480, 360, OfflineSelector.AUDIO_ONLY};

    private static void chooseQuality(final Activity activity, final String videoId, final String title,
                                      final String author) {
        SavedVideo existing = OfflinePrefs.store(activity).get(videoId);
        if (existing != null && existing.isDone()) {
            Toast.makeText(activity, R.string.mobile_offline_already, Toast.LENGTH_SHORT).show();
            return;
        }
        CharSequence[] labels = new CharSequence[QUALITIES.length];
        int checked = 1;
        for (int i = 0; i < QUALITIES.length; i++) {
            labels[i] = QUALITIES[i] == OfflineSelector.AUDIO_ONLY
                    ? activity.getString(R.string.mobile_offline_audio_only) : QUALITIES[i] + "p";
            if (QUALITIES[i] == OfflinePrefs.quality(activity)) checked = i;
        }
        OfflineDialogs.builder(activity)
                .setTitle(R.string.mobile_offline_quality_title)
                .setSingleChoiceItems(labels, checked, (d, which) -> {
                    d.dismiss();
                    OfflinePrefs.setQuality(activity, QUALITIES[which]);
                    start(activity, videoId, title, author, QUALITIES[which]);
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private static void start(Context context, String videoId, String title, String author, int maxHeight) {
        if (!isValidId(videoId)) return;
        OfflineStore store = OfflinePrefs.store(context);
        SavedVideo existing = store.get(videoId);
        if (existing != null && existing.isDone()) {
            Toast.makeText(context, R.string.mobile_offline_already, Toast.LENGTH_SHORT).show();
            return;
        }
        // An unfinished save in another quality starts over.
        if (existing != null && existing.maxHeight != maxHeight) {
            delete(context, videoId);
            existing = null;
        }
        SavedVideo v = existing != null ? existing : new SavedVideo();
        v.maxHeight = maxHeight;
        v.videoId = videoId;
        if (title != null) v.title = title;
        if (author != null) v.author = author;
        if (v.createdAt == 0) v.createdAt = System.currentTimeMillis();
        v.state = SavedVideo.QUEUED;
        v.reason = null;
        try {
            store.put(v);
        } catch (IOException e) {
            Toast.makeText(context, R.string.mobile_offline_cant_generic, Toast.LENGTH_LONG).show();
            return;
        }
        WorkManager.getInstance(context.getApplicationContext()).cancelUniqueWork(workName(videoId));
        enqueue(context, videoId);
        Toast.makeText(context, OfflinePrefs.isWifiOnly(context)
                ? R.string.mobile_offline_started_wifi : R.string.mobile_offline_started, Toast.LENGTH_LONG).show();
    }
}
