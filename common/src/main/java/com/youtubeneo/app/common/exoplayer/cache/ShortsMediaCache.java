package com.youtubeneo.app.common.exoplayer.cache;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import androidx.annotation.Nullable;

import com.google.android.exoplayer2.upstream.DataSink;
import com.google.android.exoplayer2.upstream.DataSource;
import com.google.android.exoplayer2.upstream.DataSpec;
import com.google.android.exoplayer2.upstream.FileDataSourceFactory;
import com.google.android.exoplayer2.upstream.TransferListener;
import com.google.android.exoplayer2.upstream.cache.Cache;
import com.google.android.exoplayer2.upstream.cache.CacheDataSink;
import com.google.android.exoplayer2.upstream.cache.CacheDataSinkFactory;
import com.google.android.exoplayer2.upstream.cache.CacheDataSource;
import com.google.android.exoplayer2.upstream.cache.CacheDataSourceFactory;
import com.google.android.exoplayer2.upstream.cache.CacheKeyFactory;
import com.google.android.exoplayer2.upstream.cache.CacheUtil;
import com.google.android.exoplayer2.upstream.cache.LeastRecentlyUsedCacheEvictor;
import com.google.android.exoplayer2.upstream.cache.SimpleCache;
import com.youtubeneo.sharedutils.mylogger.Log;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Temporary, process-scoped media cache for Shorts only. ExoPlayer's SimpleCache stores the bytes
 * the player already downloaded, so replaying a finished Short reads from local storage instead of
 * downloading the stream again. The cache lives in the app cache directory, is capped by an LRU
 * evictor, and is wiped at process start to drop stale files from a previous run.
 *
 * Startup cleanup and eviction run on a private worker thread. While the cache is still opening
 * (or if it cannot be opened), wrap() falls back to the normal network source, so playback is
 * never delayed or broken by cache maintenance. When the active Short changes, the previous
 * Short's entries are evicted after a short grace period. The active video id is guarded under a
 * lock so cleanup can never remove the stream that is still playing or buffering.
 */
public final class ShortsMediaCache {
    private static final String TAG = ShortsMediaCache.class.getSimpleName();
    private static final String CACHE_DIR_NAME = "shorts_media";
    private static final long MAX_BYTES = 64L * 1024 * 1024;
    /** Old media source is replaced at prepare(); wait before unlinking its cached files. */
    private static final long EVICT_DELAY_MS = 600;

    private static ShortsMediaCache sInstance;

    private final File mCacheDir;
    private final Handler mMainHandler;
    private final ExecutorService mExecutor;
    private final Counters mStats = new Counters();
    private final Set<String> mPendingEvictions = new HashSet<>();
    private volatile Cache mCache;
    private volatile boolean mReady;
    private volatile boolean mFailed;
    private volatile long mInitMs = -1;
    private String mActiveVideoId;
    private int mPendingEvictionTasks;

    private ShortsMediaCache(File cacheDir) {
        mCacheDir = cacheDir;
        mMainHandler = new Handler(Looper.getMainLooper());
        mExecutor = Executors.newSingleThreadExecutor(runnable -> {
            Thread thread = new Thread(runnable, "ShortsCacheWorker");
            thread.setDaemon(true);
            return thread;
        });
        mExecutor.execute(this::initCache);
    }

    @Nullable
    public static synchronized ShortsMediaCache get(Context context) {
        if (sInstance != null) {
            return sInstance;
        }
        if (context == null) {
            return null;
        }
        try {
            File dir = new File(context.getApplicationContext().getCacheDir(), CACHE_DIR_NAME);
            sInstance = new ShortsMediaCache(dir);
            return sInstance;
        } catch (RuntimeException e) {
            // Disk full / cache folder locked: never break playback because of the temp cache.
            Log.e(TAG, "Shorts cache unavailable, playing from network: %s", e.getMessage());
            return null;
        }
    }

    /** Opens the cache off the main thread: removes stale files from the previous run, then creates it. */
    private void initCache() {
        long started = SystemClock.elapsedRealtime();
        try {
            SimpleCache.delete(mCacheDir, null);
            Cache cache = new SimpleCache(mCacheDir, new LeastRecentlyUsedCacheEvictor(MAX_BYTES));
            long elapsed = SystemClock.elapsedRealtime() - started;
            synchronized (this) {
                mCache = cache;
                mReady = true;
                mInitMs = elapsed;
                notifyAll();
            }
            Log.d(TAG, "Shorts cache ready in %sms (dir=%s)", elapsed, mCacheDir.getName());
            runPendingEvictionsAfterInit(cache);
        } catch (Exception e) {
            synchronized (this) {
                mFailed = true;
                notifyAll();
            }
            Log.e(TAG, "Shorts cache unavailable, playing from network: %s", e.getMessage());
        }
    }

    private void runPendingEvictionsAfterInit(Cache cache) {
        List<String> pending;
        synchronized (this) {
            pending = new ArrayList<>(mPendingEvictions);
            mPendingEvictions.clear();
        }
        for (String id : pending) {
            evictIfInactive(id);
        }
    }

    /**
     * Waits for the background startup cleanup/open to finish. Used by tests and diagnostics;
     * production playback never waits because wrap() falls back to the network until ready.
     */
    public synchronized boolean awaitReady(long timeoutMs) {
        long deadline = SystemClock.elapsedRealtime() + timeoutMs;
        while (!mReady && !mFailed) {
            long remaining = deadline - SystemClock.elapsedRealtime();
            if (remaining <= 0) {
                return false;
            }
            try {
                wait(remaining);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
        return mReady;
    }

    public synchronized boolean isReady() {
        return mReady;
    }

    @Nullable
    Cache getCacheForTesting() {
        return mCache;
    }

    /** Waits until all scheduled eviction jobs have finished. Used by tests and diagnostics. */
    public synchronized boolean awaitEvictions(long timeoutMs) {
        long deadline = SystemClock.elapsedRealtime() + timeoutMs;
        while (mPendingEvictionTasks > 0) {
            long remaining = deadline - SystemClock.elapsedRealtime();
            if (remaining <= 0) {
                return false;
            }
            try {
                wait(remaining);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
        return true;
    }

    /** Snapshot of cache traffic and lifecycle counters for tests and on-device diagnostics. */
    public Stats getStats() {
        Cache cache = mCache;
        long space = cache != null ? cache.getCacheSpace() : 0;
        Stats s = new Stats();
        s.networkOpens = mStats.networkOpens.get();
        s.networkBytes = mStats.networkBytes.get();
        s.cachedRequests = mStats.cachedRequests.get();
        s.cachedBytes = mStats.cachedBytes.get();
        s.cacheWriteFailures = mStats.cacheWriteFailures.get();
        s.cacheIgnored = mStats.cacheIgnored.get();
        s.cacheBypassRequests = mStats.cacheBypassRequests.get();
        s.evictions = mStats.evictions.get();
        s.evictedEntries = mStats.evictedEntries.get();
        s.evictedBytes = mStats.evictedBytes.get();
        s.cacheSpaceBytes = space;
        s.ready = mReady;
        s.failed = mFailed;
        s.initMs = mInitMs;
        synchronized (this) {
            s.activeVideoId = mActiveVideoId;
        }
        s.cacheDir = mCacheDir.getAbsolutePath();
        return s;
    }

    /** Wraps a network data source factory so the bytes read for this video are cached on disk. */
    public DataSource.Factory wrap(final DataSource.Factory upstream, final String videoId) {
        if (upstream == null || videoId == null || videoId.isEmpty()) {
            return upstream;
        }
        final CacheKeyFactory keyFactory = new CacheKeyFactory() {
            @Override
            public String buildCacheKey(DataSpec dataSpec) {
                return ShortsCacheKeyPolicy.streamKey(videoId,
                        dataSpec.uri != null ? dataSpec.uri.toString() : null);
            }

            @Override
            public int maxDownloadParallelSegments() {
                return 1;
            }
        };
        final DataSource.Factory countingUpstream = () -> new CountingDataSource(upstream.createDataSource(), mStats);
        final CacheDataSource.EventListener listener = new CacheDataSource.EventListener() {
            @Override
            public void onCachedBytesRead(long cacheSizeBytes, long cachedBytesRead) {
                if (cachedBytesRead > 0) {
                    mStats.cachedRequests.incrementAndGet();
                    mStats.cachedBytes.addAndGet(cachedBytesRead);
                    Log.d(TAG, "Short %s read %s bytes from cache (cache=%s bytes)",
                            videoId, cachedBytesRead, cacheSizeBytes);
                }
            }

            @Override
            public void onCacheIgnored(int reason) {
                mStats.cacheIgnored.incrementAndGet();
                Log.d(TAG, "Short %s cache ignored, reason=%s", videoId, reason);
            }
        };

        // Lazy on purpose: createDataSource() runs on ExoPlayer's loading thread, possibly after
        // the background startup cleanup finished. Until then, stream straight from the network.
        return () -> {
            Cache cache = mCache;
            if (cache == null) {
                mStats.cacheBypassRequests.incrementAndGet();
                return countingUpstream.createDataSource();
            }
            DataSink.Factory sinkFactory = safeSinkFactory(
                    new CacheDataSinkFactory(cache, CacheDataSink.DEFAULT_FRAGMENT_SIZE),
                    () -> {
                        mStats.cacheWriteFailures.incrementAndGet();
                        Log.d(TAG, "Short %s cache write failed, keeping network playback", videoId);
                    });
            // On any cache read error, fall back to the network source instead of failing playback.
            return new CacheDataSourceFactory(cache, countingUpstream, new FileDataSourceFactory(),
                    sinkFactory, CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR, listener, keyFactory)
                    .createDataSource();
        };
    }

    /** Marks which Short is currently using the cache (null when no cached Short is active). */
    public static void setActive(Context context, String videoId) {
        ShortsMediaCache cache = get(context);
        if (cache != null) {
            cache.setActiveInternal(videoId);
        }
    }

    /** Evicts a Short that is no longer active. Safe to call repeatedly or while still active. */
    public static void evict(Context context, String videoId) {
        ShortsMediaCache cache = get(context);
        if (cache != null) {
            cache.scheduleEvict(videoId);
        }
    }

    /** A full or unwritable cache must never break playback: drop cache writes, keep streaming. */
    static DataSink.Factory safeSinkFactory(final DataSink.Factory delegate) {
        return safeSinkFactory(delegate, null);
    }

    static DataSink.Factory safeSinkFactory(final DataSink.Factory delegate, @Nullable final Runnable onFailure) {
        return new DataSink.Factory() {
            @Override
            public DataSink createDataSink() {
                return new SafeDataSink(delegate.createDataSink(), onFailure);
            }
        };
    }

    private static final class SafeDataSink implements DataSink {
        private final DataSink mDelegate;
        private final Runnable mOnFailure;
        private boolean mFailed;
        private boolean mReported;

        SafeDataSink(DataSink delegate, @Nullable Runnable onFailure) {
            mDelegate = delegate;
            mOnFailure = onFailure;
        }

        private void fail() {
            mFailed = true;
            if (!mReported && mOnFailure != null) {
                mReported = true;
                mOnFailure.run();
            }
        }

        @Override
        public void open(DataSpec dataSpec) {
            try {
                mDelegate.open(dataSpec);
            } catch (IOException e) {
                fail();
            }
        }

        @Override
        public void write(byte[] buffer, int offset, int length) {
            if (mFailed) {
                return;
            }
            try {
                mDelegate.write(buffer, offset, length);
            } catch (IOException e) {
                fail();
            }
        }

        @Override
        public void close() {
            try {
                mDelegate.close();
            } catch (IOException ignored) {
                // Cache write failed midway; cached prefix is optional and playback uses upstream.
                fail();
            }
        }
    }

    /** Counts upstream (network) opens and bytes so cache hits can be verified directly. */
    private static final class CountingDataSource implements DataSource {
        private final DataSource mDelegate;
        private final Counters mStats;

        CountingDataSource(DataSource delegate, Counters stats) {
            mDelegate = delegate;
            mStats = stats;
        }

        @Override
        public void addTransferListener(TransferListener transferListener) {
            mDelegate.addTransferListener(transferListener);
        }

        @Override
        public long open(DataSpec dataSpec) throws IOException {
            mStats.networkOpens.incrementAndGet();
            return mDelegate.open(dataSpec);
        }

        @Override
        public int read(byte[] buffer, int offset, int length) throws IOException {
            int read = mDelegate.read(buffer, offset, length);
            if (read > 0) {
                mStats.networkBytes.addAndGet(read);
            }
            return read;
        }

        @Override
        public void close() throws IOException {
            mDelegate.close();
        }

        @Override
        public Uri getUri() {
            return mDelegate.getUri();
        }
    }

    private static final class Counters {
        final AtomicLong networkOpens = new AtomicLong();
        final AtomicLong networkBytes = new AtomicLong();
        final AtomicLong cachedRequests = new AtomicLong();
        final AtomicLong cachedBytes = new AtomicLong();
        final AtomicLong cacheWriteFailures = new AtomicLong();
        final AtomicLong cacheIgnored = new AtomicLong();
        final AtomicLong cacheBypassRequests = new AtomicLong();
        final AtomicLong evictions = new AtomicLong();
        final AtomicLong evictedEntries = new AtomicLong();
        final AtomicLong evictedBytes = new AtomicLong();
    }

    public static final class Stats {
        public long networkOpens;
        public long networkBytes;
        public long cachedRequests;
        public long cachedBytes;
        public long cacheWriteFailures;
        public long cacheIgnored;
        public long cacheBypassRequests;
        public long evictions;
        public long evictedEntries;
        public long evictedBytes;
        public long cacheSpaceBytes;
        public boolean ready;
        public boolean failed;
        public long initMs;
        public String activeVideoId;
        public String cacheDir;

        @Override
        public String toString() {
            return "ShortsMediaCache.Stats{ready=" + ready + ", failed=" + failed
                    + ", initMs=" + initMs + ", active=" + activeVideoId
                    + ", cachedRequests=" + cachedRequests + ", cachedBytes=" + cachedBytes
                    + ", networkOpens=" + networkOpens + ", networkBytes=" + networkBytes
                    + ", bypass=" + cacheBypassRequests + ", writeFailures=" + cacheWriteFailures
                    + ", ignored=" + cacheIgnored + ", evictions=" + evictions
                    + ", evictedEntries=" + evictedEntries + ", evictedBytes=" + evictedBytes
                    + ", space=" + cacheSpaceBytes + "}";
        }
    }

    private synchronized void setActiveInternal(String videoId) {
        String previous = mActiveVideoId;
        mActiveVideoId = videoId;
        if (videoId != null) {
            mPendingEvictions.remove(videoId);
        }
        if (previous != null && !previous.equals(videoId)) {
            scheduleEvict(previous);
        }
        List<String> pending = new ArrayList<>(mPendingEvictions);
        for (String id : pending) {
            if (!id.equals(videoId)) {
                mPendingEvictions.remove(id);
                scheduleEvict(id);
            }
        }
        Log.d(TAG, "Active Short %s -> %s", previous, videoId);
    }

    private void scheduleEvict(final String videoId) {
        if (videoId == null || videoId.isEmpty()) {
            return;
        }
        synchronized (this) {
            mPendingEvictionTasks++;
        }
        mMainHandler.postDelayed(() -> {
            try {
                mExecutor.execute(() -> {
                    try {
                        evictIfInactive(videoId);
                    } finally {
                        synchronized (ShortsMediaCache.this) {
                            mPendingEvictionTasks--;
                            ShortsMediaCache.this.notifyAll();
                        }
                    }
                });
            } catch (RuntimeException e) {
                synchronized (this) {
                    mPendingEvictionTasks--;
                    notifyAll();
                }
            }
        }, EVICT_DELAY_MS);
    }

    private void evictIfInactive(String videoId) {
        if (videoId == null || videoId.isEmpty()) {
            return;
        }
        Cache cache = mCache;
        synchronized (this) {
            if (cache == null) {
                if (!mFailed) {
                    // Still opening: keep it for the post-init pass.
                    mPendingEvictions.add(videoId);
                }
                return;
            }
            if (videoId.equals(mActiveVideoId)) {
                // Still the playing video: keep the entries and retry when another Short becomes active.
                mPendingEvictions.add(videoId);
                return;
            }
            mPendingEvictions.remove(videoId);
        }
        evictNow(cache, videoId);
    }

    private void evictNow(Cache cache, String videoId) {
        int removed = 0;
        long before = cache.getCacheSpace();
        for (String key : new HashSet<>(cache.getKeys())) {
            if (!ShortsCacheKeyPolicy.belongsToVideo(key, videoId)) {
                continue;
            }
            synchronized (this) {
                // Re-check under the lock: a fast swipe back to this Short may have made it active
                // again after the scan started. Never unlink the stream that is playing now.
                if (videoId.equals(mActiveVideoId)) {
                    mPendingEvictions.add(videoId);
                    break;
                }
                try {
                    CacheUtil.remove(cache, key);
                    removed++;
                } catch (RuntimeException e) {
                    Log.e(TAG, "Can't evict cache entry for Short %s: %s", videoId, e.getMessage());
                }
            }
        }
        if (removed > 0) {
            long freed = Math.max(0, before - cache.getCacheSpace());
            mStats.evictions.incrementAndGet();
            mStats.evictedEntries.addAndGet(removed);
            mStats.evictedBytes.addAndGet(freed);
            Log.d(TAG, "Evicted %s cache entries (%s bytes) for Short %s",
                    removed, freed, videoId);
        }
    }
}
