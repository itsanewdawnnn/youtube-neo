package com.youtubeneo.app.common.exoplayer.cache;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkInfo;
import android.net.Uri;
import android.os.Build;
import android.os.PowerManager;

import androidx.annotation.Nullable;

import com.google.android.exoplayer2.C;
import com.google.android.exoplayer2.upstream.DataSource;
import com.google.android.exoplayer2.upstream.DataSpec;
import com.youtubeneo.mediaserviceinterfaces.data.MediaItemFormatInfo;
import com.youtubeneo.sharedutils.mylogger.Log;
import com.youtubeneo.app.common.app.models.data.Video;
import com.youtubeneo.app.common.exoplayer.ExoMediaSourceFactory;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;

/**
 * Preloads the start of at most ONE next Short into {@link ShortsMediaCache} while the active
 * Short plays. The worker reads small capped prefixes (never a full download), checks
 * cancellation/network/budget between small chunks, and stores bytes under the same cache key
 * the player uses for the next Short, so swiping into it can start from cached media.
 *
 * Safety properties:
 *  - single daemon worker below normal thread priority; at most one preload exists at a time;
 *  - the active video is never preloaded and a video is not preloaded twice (bounded LRU set);
 *  - cancellation is cooperative and generation-guarded, so stale/rapid swipes cannot write
 *    from an old task or resurrect an old target;
 *  - no DataSource is shared across threads or left open (closed on the worker in finally);
 *  - unmetered budget is cancelled if the network turns metered, roaming or offline mid-read;
 *  - all failures are swallowed after logging: preload can never break playback.
 *
 * SABR Shorts are intentionally not byte-preloaded: SABR media is fetched with session-bound
 * POST requests (VideoPlaybackAbrRequest), which the GET byte cache cannot store or serve.
 * Their format info is still prefetched, and {@link ShortsPreloadPolicy} returns no media request.
 */
public final class ShortsNextPreloader {
    private static final String TAG = ShortsNextPreloader.class.getSimpleName();
    private static final int MAX_HANDLED_IDS = 24;
    private static final int MAX_CHUNK_BYTES = 16 * 1024;
    private static final long CACHE_READY_TIMEOUT_MS = 3_000;

    public interface NetworkProvider extends ShortsPreloadPolicy.NetworkState {
        boolean isOnline();
        boolean isMetered();
        boolean isRoaming();
        boolean isLowBattery();
    }

    interface UpstreamProvider {
        @Nullable DataSource.Factory get();
    }

    public static final class Stats {
        public int requested;
        public int started;
        public int skipped;
        public int completed;
        public int canceled;
        public int failed;
        public long bytes;
        public String lastTarget;

        Stats copy() {
            Stats copy = new Stats();
            copy.requested = requested;
            copy.started = started;
            copy.skipped = skipped;
            copy.completed = completed;
            copy.canceled = canceled;
            copy.failed = failed;
            copy.bytes = bytes;
            copy.lastTarget = lastTarget;
            return copy;
        }
    }

    private static volatile ShortsNextPreloader sInstance;

    private static ShortsNextPreloader getInstance(Context context) {
        ShortsNextPreloader instance = sInstance;
        if (instance == null) {
            synchronized (ShortsNextPreloader.class) {
                instance = sInstance;
                if (instance == null) {
                    final Context app = context.getApplicationContext() != null
                            ? context.getApplicationContext() : context;
                    instance = new ShortsNextPreloader(app, new AndroidNetworkProvider(app),
                            () -> new ExoMediaSourceFactory(app).createPreloadDataSourceFactory());
                    sInstance = instance;
                }
            }
        }
        return instance;
    }

    @Nullable
    public static ShortsNextPreloader get(@Nullable Context context) {
        return context != null ? getInstance(context) : null;
    }

    private final Context mContext;
    private final NetworkProvider mNetwork;
    private final UpstreamProvider mUpstream;
    private final ExecutorService mExecutor;
    private final Object mLock = new Object();
    private final LinkedHashSet<String> mHandled = new LinkedHashSet<>();
    private final Stats mStats = new Stats();
    private String mActiveId;
    private String mTargetId;
    private Task mTask;
    private int mGeneration;

    ShortsNextPreloader(Context context, NetworkProvider network, UpstreamProvider upstream) {
        mContext = context;
        mNetwork = network;
        mUpstream = upstream;
        mExecutor = Executors.newSingleThreadExecutor(new ThreadFactory() {
            @Override
            public Thread newThread(Runnable runnable) {
                Thread thread = new Thread(runnable, "shorts-next-preload");
                thread.setDaemon(true);
                thread.setPriority(Thread.MIN_PRIORITY);
                return thread;
            }
        });
    }

    /** Tells the preloader which Short is on screen now; cancels any stale preload. */
    public void setActiveVideo(@Nullable String videoId) {
        synchronized (mLock) {
            if (videoId == null ? mActiveId == null : videoId.equals(mActiveId)) {
                return;
            }
            mActiveId = videoId;
            cancelLocked();
        }
    }

    /** Cancels the pending preload (for example when playback ends or leaves Shorts). */
    public void cancelAll() {
        synchronized (mLock) {
            cancelLocked();
        }
    }

    /**
     * Requests a preload for the next Short. Only one target is kept; a different target replaces
     * the current one. Returns quickly; all I/O runs on the worker thread.
     */
    public void requestPreload(Video target, MediaItemFormatInfo info, boolean adaptiveAccepted,
                               boolean highBitrateMerged, int preferredVideoHeight) {
        if (target == null || target.videoId == null || target.videoId.isEmpty()
                || target.isLive || !target.isShorts || info == null) {
            return;
        }
        final String id = target.videoId;

        ShortsPreloadPolicy.Budget budget = ShortsPreloadPolicy.budgetFor(mNetwork);
        if (budget.totalBytes() <= 0) {
            synchronized (mLock) {
                mStats.requested++;
                mStats.skipped++;
            }
            return;
        }

        List<ShortsPreloadPolicy.Request> plan = ShortsPreloadPolicy.plan(
                info, adaptiveAccepted, highBitrateMerged, preferredVideoHeight, budget);

        synchronized (mLock) {
            mStats.requested++;
            if (id.equals(mActiveId) || mHandled.contains(id)) {
                mStats.skipped++;
                return;
            }
            if (plan.isEmpty()) {
                markHandledLocked(id);
                mStats.skipped++;
                Log.d(TAG, "Skip %s: no cacheable media plan (SABR/merged/live/unsupported)", id);
                return;
            }
            if (mTask != null && !mTask.cancelled && id.equals(mTask.videoId)) {
                mStats.skipped++;
                return;
            }
            cancelLocked();
            Task task = new Task(id, plan, mGeneration, mNetwork.isMetered());
            mTask = task;
            mTargetId = id;
            mStats.started++;
            mStats.lastTarget = id;
            long planBytes = 0;
            for (ShortsPreloadPolicy.Request request : plan) {
                planBytes += request.maxBytes;
            }
            Log.d(TAG, "Start preload target=%s parts=%s budgetBytes=%s metered=%s",
                    id, plan.size(), planBytes, task.metered);
            try {
                mExecutor.execute(() -> runTask(task));
            } catch (RuntimeException e) {
                mTask = null;
                if (id.equals(mTargetId)) {
                    mTargetId = null;
                }
                mStats.failed++;
                Log.e(TAG, "Can't start preload for %s: %s", id, e.getMessage());
                mLock.notifyAll();
            }
        }
    }

    private void cancelLocked() {
        mGeneration++;
        if (mTask != null) {
            mTask.cancelled = true;
        }
        mTargetId = null;
    }

    private void markHandledLocked(String videoId) {
        mHandled.remove(videoId);
        mHandled.add(videoId);
        while (mHandled.size() > MAX_HANDLED_IDS) {
            String oldest = mHandled.iterator().next();
            mHandled.remove(oldest);
        }
    }

    private boolean isCancelled(Task task) {
        synchronized (mLock) {
            return task.cancelled || task.generation != mGeneration;
        }
    }

    private boolean canContinue(Task task) {
        if (!mNetwork.isOnline() || mNetwork.isRoaming() || mNetwork.isLowBattery()) {
            return false;
        }
        // The budget was chosen for unmetered data; if the network switched to metered mid-read,
        // stop instead of spending cellular quota.
        return task.metered || !mNetwork.isMetered();
    }

    private void runTask(Task task) {
        boolean failed = false;
        DataSource source = null;
        try {
            if (isCancelled(task)) {
                return;
            }
            ShortsMediaCache cache = ShortsMediaCache.get(mContext);
            if (cache == null || !cache.awaitReady(CACHE_READY_TIMEOUT_MS)) {
                failed = true;
                return;
            }
            if (!canContinue(task)) {
                return;
            }
            DataSource.Factory upstream = mUpstream.get();
            if (upstream == null) {
                failed = true;
                return;
            }
            DataSource.Factory wrapped = cache.wrap(upstream, task.videoId);
            byte[] buffer = new byte[MAX_CHUNK_BYTES];
            for (ShortsPreloadPolicy.Request request : task.requests) {
                if (isCancelled(task) || !canContinue(task)) {
                    break;
                }
                long read = 0;
                try {
                    source = wrapped.createDataSource();
                    DataSpec spec = new DataSpec(Uri.parse(request.url), 0, request.maxBytes, null);
                    source.open(spec);
                    while (read < request.maxBytes) {
                        if (isCancelled(task) || !canContinue(task)) {
                            break;
                        }
                        int want = (int) Math.min(buffer.length, request.maxBytes - read);
                        int count = source.read(buffer, 0, want);
                        if (count == C.RESULT_END_OF_INPUT || count < 0) {
                            break;
                        }
                        read += count;
                        task.bytes += count;
                    }
                } catch (Exception e) {
                    failed = true;
                    Log.d(TAG, "Preload failed for %s: %s", task.videoId, e.getMessage());
                } finally {
                    closeQuietly(source);
                    source = null;
                }
                if (failed) {
                    break;
                }
            }
        } catch (Exception e) {
            failed = true;
            Log.d(TAG, "Preload failed for %s: %s", task.videoId, e.getMessage());
        } finally {
            closeQuietly(source);
            synchronized (mLock) {
                boolean canceled = task.cancelled || task.generation != mGeneration;
                if (mTask == task) {
                    mTask = null;
                }
                if (task.videoId.equals(mTargetId)) {
                    mTargetId = null;
                }
                mStats.bytes += task.bytes;
                if (canceled) {
                    mStats.canceled++;
                    if (task.bytes > 0) {
                        markHandledLocked(task.videoId);
                    }
                } else if (failed) {
                    mStats.failed++;
                    if (task.bytes > 0) {
                        markHandledLocked(task.videoId);
                    }
                } else {
                    markHandledLocked(task.videoId);
                    if (task.bytes > 0) {
                        mStats.completed++;
                    } else {
                        mStats.skipped++;
                    }
                }
                Log.d(TAG, "Preload end target=%s bytes=%s canceled=%s failed=%s"
                        + " (started=%s completed=%s canceledTotal=%s failedTotal=%s)",
                        task.videoId, task.bytes, canceled, failed,
                        mStats.started, mStats.completed, mStats.canceled, mStats.failed);
                mLock.notifyAll();
            }
        }
    }

    private static void closeQuietly(@Nullable DataSource source) {
        if (source != null) {
            try {
                source.close();
            } catch (Exception ignored) {
            }
        }
    }

    public Stats getStats() {
        synchronized (mLock) {
            return mStats.copy();
        }
    }

    /** Waits for the worker to finish the current task. Used by tests and diagnostics. */
    public boolean awaitIdle(long timeoutMs) {
        long deadline = System.currentTimeMillis() + timeoutMs;
        synchronized (mLock) {
            while (mTask != null) {
                long remaining = deadline - System.currentTimeMillis();
                if (remaining <= 0) {
                    return false;
                }
                try {
                    mLock.wait(remaining);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return false;
                }
            }
            return true;
        }
    }

    private static final class Task {
        final String videoId;
        final List<ShortsPreloadPolicy.Request> requests;
        final int generation;
        final boolean metered;
        volatile boolean cancelled;
        long bytes;

        Task(String videoId, List<ShortsPreloadPolicy.Request> requests, int generation,
             boolean metered) {
            this.videoId = videoId;
            this.requests = requests;
            this.generation = generation;
            this.metered = metered;
        }
    }

    private static final class AndroidNetworkProvider implements NetworkProvider {
        private final Context mContext;

        AndroidNetworkProvider(Context context) {
            mContext = context;
        }

        @Override
        @SuppressWarnings("deprecation")
        public boolean isOnline() {
            ConnectivityManager cm = (ConnectivityManager)
                    mContext.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) {
                return false;
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                Network network = cm.getActiveNetwork();
                if (network == null) {
                    return false;
                }
                NetworkCapabilities caps = cm.getNetworkCapabilities(network);
                return caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
            }
            NetworkInfo info = cm.getActiveNetworkInfo();
            return info != null && info.isConnected();
        }

        @Override
        @SuppressWarnings("deprecation")
        public boolean isMetered() {
            ConnectivityManager cm = (ConnectivityManager)
                    mContext.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) {
                return true;
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                Network network = cm.getActiveNetwork();
                if (network == null) {
                    return true;
                }
                NetworkCapabilities caps = cm.getNetworkCapabilities(network);
                return caps == null || !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED);
            }
            return cm.isActiveNetworkMetered();
        }

        @Override
        @SuppressWarnings("deprecation")
        public boolean isRoaming() {
            ConnectivityManager cm = (ConnectivityManager)
                    mContext.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) {
                return false;
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                Network network = cm.getActiveNetwork();
                if (network == null) {
                    return false;
                }
                NetworkCapabilities caps = cm.getNetworkCapabilities(network);
                return caps != null && !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_ROAMING);
            }
            NetworkInfo info = cm.getActiveNetworkInfo();
            return info != null && info.isRoaming();
        }

        @Override
        public boolean isLowBattery() {
            PowerManager pm = (PowerManager) mContext.getSystemService(Context.POWER_SERVICE);
            return Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP
                    && pm != null && pm.isPowerSaveMode();
        }
    }
}
