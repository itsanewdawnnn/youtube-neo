package com.youtubeneo.app.mobile.offline;

import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.youtubeneo.app.mobile.ui.base.MobileActivity;
import com.youtubeneo.app.tv.R;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** "Saved videos": the offline library, with live progress for downloads in flight. */
public class MobileOfflineActivity extends MobileActivity {
    private static final long REFRESH_MS = 1000;
    private static final String TAG = MobileOfflineActivity.class.getSimpleName();

    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private final List<SavedVideo> mItems = new ArrayList<>();
    /** Decoded row thumbnails; a 1 s refresh must not decode the same files again. */
    private final OfflineThumbCache mThumbs = new OfflineThumbCache();
    /** Last rendered list state; the timer skips the rebind while nothing changed. */
    private String mLastSignature;
    private OfflineStore mStore;
    private RowAdapter mAdapter;
    private TextView mUsage;
    private View mEmpty;
    /** Disk scans and the list rebind run off the main thread; only the UI update is posted back. */
    private final ExecutorService mIo = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "OfflineLibrary");
        t.setDaemon(true);
        return t;
    });
    private boolean mPaused;
    private boolean mDestroyed;
    private boolean mRefreshInFlight;
    private boolean mRefreshAgain;

    private final Runnable mRefresh = this::requestRefresh;

    @Override
    protected boolean registersInViewStack() {
        return false;
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.mobile_offline_activity);
        mStore = OfflinePrefs.store(this);

        mUsage = findViewById(R.id.offline_usage);
        mEmpty = findViewById(R.id.offline_empty);
        findViewById(R.id.btn_back).setOnClickListener(v -> finish());
        findViewById(R.id.btn_delete_all).setOnClickListener(v -> confirmDeleteAll());

        CheckBox wifi = findViewById(R.id.offline_wifi_only);
        wifi.setChecked(OfflinePrefs.isWifiOnly(this));
        wifi.setOnCheckedChangeListener((b, checked) -> OfflinePrefs.setWifiOnly(this, checked));

        RecyclerView list = findViewById(R.id.offline_list);
        list.setLayoutManager(new LinearLayoutManager(this));
        mAdapter = new RowAdapter();
        list.setAdapter(mAdapter);
    }

    @Override
    protected void onResume() {
        super.onResume();
        mPaused = false;
        mHandler.removeCallbacks(mRefresh);
        mRefresh.run();
    }

    @Override
    protected void onPause() {
        super.onPause();
        mPaused = true;
        mHandler.removeCallbacks(mRefresh);
    }

    @Override
    protected void onDestroy() {
        mDestroyed = true;
        mPaused = true;
        mHandler.removeCallbacks(mRefresh);
        mIo.shutdownNow();
        mThumbs.clear();
        super.onDestroy();
    }

    private void requestRefresh() {
        if (mPaused || mDestroyed) return;
        if (mRefreshInFlight) {
            mRefreshAgain = true;
            return;
        }
        mRefreshInFlight = true;
        mIo.execute(() -> {
            try {
                List<SavedVideo> fresh = mStore.list();
                long used = mStore.totalUsedBytes();
                long free = OfflinePrefs.freeBytes(this);
                String sig = OfflineListState.signature(fresh, used, mStore::bytesOnDisk);
                mHandler.post(() -> applyRefresh(fresh, used, free, sig));
            } catch (RuntimeException e) {
                Log.w(TAG, "offline refresh failed", e);
                mHandler.post(() -> {
                    mRefreshInFlight = false;
                    if (!mPaused && !mDestroyed) {
                        mHandler.removeCallbacks(mRefresh);
                        mHandler.postDelayed(mRefresh, REFRESH_MS);
                    }
                });
            }
        });
    }

    private void applyRefresh(List<SavedVideo> fresh, long used, long free, String sig) {
        mRefreshInFlight = false;
        if (mPaused || mDestroyed || isFinishing()) return;
        if (mRefreshAgain) {
            mRefreshAgain = false;
            requestRefresh();
            return;
        }
        mUsage.setText(getString(R.string.mobile_offline_usage,
                OfflineFormat.bytes(used), OfflineFormat.bytes(free)));
        if (!sig.equals(mLastSignature)) {
            mLastSignature = sig;
            mItems.clear();
            mItems.addAll(fresh);
            mAdapter.notifyDataSetChanged();
            mEmpty.setVisibility(mItems.isEmpty() ? View.VISIBLE : View.GONE);
        }
        // Only poll while something is in flight; an idle library does not need 1 s disk scans.
        if (hasActiveDownload()) {
            mHandler.removeCallbacks(mRefresh);
            mHandler.postDelayed(mRefresh, REFRESH_MS);
        }
    }

    private void onRowClick(SavedVideo v) {
        if (v.isDone()) {
            Intent intent = new Intent(this, MobileOfflinePlayerActivity.class);
            intent.putExtra(MobileOfflinePlayerActivity.EXTRA_VIDEO_ID, v.videoId);
            startActivity(intent);
        } else if (SavedVideo.PAUSED.equals(v.state) || SavedVideo.FAILED.equals(v.state)) {
            OfflineDownloads.resume(this, v.videoId);
        } else {
            OfflineDownloads.pause(this, v.videoId);
        }
        mHandler.removeCallbacks(mRefresh);
        requestRefresh(); // resume polling if a download is now active
    }

    private boolean hasActiveDownload() {
        for (SavedVideo v : mItems) {
            if (!SavedVideo.DONE.equals(v.state) && !SavedVideo.PAUSED.equals(v.state)
                    && !SavedVideo.FAILED.equals(v.state)) {
                return true;
            }
        }
        return false;
    }

    private void confirmDelete(SavedVideo v) {
        OfflineDialogs.builder(this)
                .setMessage(getString(R.string.mobile_offline_delete_one, v.title != null ? v.title : v.videoId))
                .setPositiveButton(R.string.mobile_offline_delete, (d, w) -> {
                    OfflineDownloads.delete(this, v.videoId);
                    mThumbs.remove(v.videoId);
                    requestRefresh();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void confirmDeleteAll() {
        if (mItems.isEmpty()) return;
        OfflineDialogs.builder(this)
                .setMessage(R.string.mobile_offline_delete_all_confirm)
                .setPositiveButton(R.string.mobile_offline_delete, (d, w) -> {
                    OfflineDownloads.deleteAll(this);
                    mThumbs.clear();
                    requestRefresh();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private String statusText(SavedVideo v) {
        long onDisk = mStore.bytesOnDisk(v.videoId);
        switch (v.state) {
            case SavedVideo.DONE: {
                StringBuilder sb = new StringBuilder();
                if (v.qualityLabel != null) sb.append(v.qualityLabel).append(" · ");
                sb.append(OfflineFormat.bytes(v.totalBytes > 0 ? v.totalBytes : onDisk));
                String dur = OfflineFormat.duration(v.durationSec);
                if (!dur.isEmpty()) sb.append(" · ").append(dur);
                return sb.toString();
            }
            case SavedVideo.DOWNLOADING:
                return getString(R.string.mobile_offline_status_saving, OfflineDownloadPlan.percent(onDisk, v.totalBytes),
                        OfflineFormat.bytes(onDisk), OfflineFormat.bytes(v.totalBytes));
            case SavedVideo.PAUSED:
                return getString(R.string.mobile_offline_status_paused, OfflineFormat.bytes(onDisk));
            case SavedVideo.FAILED:
                return getString(R.string.mobile_offline_status_failed, v.reason != null ? v.reason : "");
            default:
                return getString(R.string.mobile_offline_status_waiting);
        }
    }

    private final class RowAdapter extends RecyclerView.Adapter<RowAdapter.Holder> {
        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new Holder(LayoutInflater.from(parent.getContext()).inflate(R.layout.mobile_offline_row, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull Holder h, int position) {
            SavedVideo v = mItems.get(position);
            h.title.setText(v.title != null ? v.title : v.videoId);
            h.status.setText(statusText(v));
            boolean inFlight = SavedVideo.DOWNLOADING.equals(v.state);
            h.progress.setVisibility(inFlight ? View.VISIBLE : View.GONE);
            if (inFlight) h.progress.setProgress(OfflineDownloadPlan.percent(mStore.bytesOnDisk(v.videoId), v.totalBytes));

            Bitmap bmp = mThumbs.get(v.videoId, mStore.thumbFile(v.videoId));
            h.thumb.setImageBitmap(bmp);

            h.itemView.setOnClickListener(x -> onRowClick(v));
            h.itemView.setOnLongClickListener(x -> {
                confirmDelete(v);
                return true;
            });
        }

        @Override
        public int getItemCount() {
            return mItems.size();
        }

        final class Holder extends RecyclerView.ViewHolder {
            final ImageView thumb;
            final TextView title;
            final TextView status;
            final ProgressBar progress;

            Holder(View itemView) {
                super(itemView);
                thumb = itemView.findViewById(R.id.offline_thumb);
                title = itemView.findViewById(R.id.offline_title);
                status = itemView.findViewById(R.id.offline_status);
                progress = itemView.findViewById(R.id.offline_progress);
            }
        }
    }
}
