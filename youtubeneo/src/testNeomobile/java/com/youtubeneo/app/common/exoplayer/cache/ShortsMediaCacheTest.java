package com.youtubeneo.app.common.exoplayer.cache;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.net.Uri;
import android.os.Looper;

import com.google.android.exoplayer2.C;
import com.google.android.exoplayer2.upstream.DataSink;
import com.google.android.exoplayer2.upstream.DataSource;
import com.google.android.exoplayer2.upstream.DataSpec;
import com.google.android.exoplayer2.upstream.FileDataSource;
import com.google.android.exoplayer2.upstream.TransferListener;
import com.google.android.exoplayer2.upstream.cache.Cache;
import com.google.android.exoplayer2.upstream.cache.CacheDataSource;
import com.google.android.exoplayer2.upstream.cache.CacheKeyFactory;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

import java.io.File;
import java.io.IOException;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Regression for the Shorts temporary cache: a finished Short replays from local cache even when
 * the signed URL refreshes, an active Short stays cached, swiped-away Shorts are evicted after a
 * grace delay, rapid swipe race ordering protects the active Short, and a failing disk sink never
 * breaks playback. Cache statistics are asserted directly, not inferred from playback success.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class ShortsMediaCacheTest {
    @Test
    public void replayUsesCacheAndEvictsOnlyInactiveShort() throws Exception {
        Application app = RuntimeEnvironment.getApplication();
        ShortsMediaCache cache = ShortsMediaCache.get(app);
        assertNotNull(cache);
        assertTrue("cache startup cleanup must finish", cache.awaitReady(5_000));
        assertNotNull(cache.getCacheForTesting());

        byte[] payload = payload();
        AtomicInteger opensA = new AtomicInteger();
        AtomicInteger opensB = new AtomicInteger();
        DataSource.Factory upstreamA = () -> new ByteArrayDataSource(payload, opensA);
        DataSource.Factory upstreamB = () -> new ByteArrayDataSource(payload, opensB);

        String urlA = "https://rr1---sn.googlevideo.com/videoplayback?expire=111&itag=18&mime=video%2Fmp4&sig=AAA";
        String urlARefreshed = urlA.replace("expire=111", "expire=222").replace("sig=AAA", "sig=BBB");

        ShortsMediaCache.Stats before = cache.getStats();
        readAll(cache.wrap(upstreamA, "shortA"), urlA);
        ShortsMediaCache.Stats afterFirst = cache.getStats();
        assertEquals(1, opensA.get());
        assertEquals(1, afterFirst.networkOpens - before.networkOpens);
        assertEquals(payload.length, afterFirst.networkBytes - before.networkBytes);
        assertEquals("first play must not read from cache yet", 0, afterFirst.cachedBytes - before.cachedBytes);

        // Same video + itag with a freshly signed URL must be served from cache.
        readAll(cache.wrap(upstreamA, "shortA"), urlARefreshed);
        ShortsMediaCache.Stats afterReplay = cache.getStats();
        assertEquals(1, opensA.get());
        assertEquals(afterFirst.networkOpens, afterReplay.networkOpens);
        assertEquals(afterFirst.networkBytes, afterReplay.networkBytes);
        assertEquals(payload.length, afterReplay.cachedBytes - afterFirst.cachedBytes);
        assertTrue(afterReplay.cachedRequests > afterFirst.cachedRequests);

        readAll(cache.wrap(upstreamB, "shortB"), urlA);
        assertEquals(1, opensB.get());

        // Swipe A -> B: A becomes inactive and is deleted after the grace delay; B stays active.
        ShortsMediaCache.setActive(app, "shortA");
        ShortsMediaCache.setActive(app, "shortB");
        idleMainLooper(800);
        assertTrue("eviction worker must finish", cache.awaitEvictions(5_000));
        ShortsMediaCache.Stats afterEvict = cache.getStats();
        assertTrue(afterEvict.evictedEntries > before.evictedEntries);
        assertTrue(afterEvict.evictedBytes >= payload.length);
        assertFalse("inactive keys must be gone from the cache index",
                hasKeysFor(cache, "shortA"));

        readAll(cache.wrap(upstreamB, "shortB"), urlA);
        assertEquals("active Short must still hit cache", 1, opensB.get());
        readAll(cache.wrap(upstreamA, "shortA"), urlA);
        assertEquals("inactive Short must be downloaded again", 2, opensA.get());
        assertNoTempFiles(cache);

        // Swipe B -> A: B's cache is deleted now.
        ShortsMediaCache.setActive(app, "shortA");
        idleMainLooper(800);
        assertTrue(cache.awaitEvictions(5_000));
        assertFalse(hasKeysFor(cache, "shortB"));
        readAll(cache.wrap(upstreamB, "shortB"), urlA);
        assertEquals(2, opensB.get());
        assertNoTempFiles(cache);
    }

    @Test
    public void rapidSwipesNeverEvictTheShortThatBecameActiveAgain() throws Exception {
        Application app = RuntimeEnvironment.getApplication();
        ShortsMediaCache cache = ShortsMediaCache.get(app);
        assertNotNull(cache);
        assertTrue(cache.awaitReady(5_000));

        byte[] payload = payload();
        AtomicInteger opensA = new AtomicInteger();
        AtomicInteger opensB = new AtomicInteger();
        AtomicInteger opensC = new AtomicInteger();
        DataSource.Factory upstreamA = () -> new ByteArrayDataSource(payload, opensA);
        DataSource.Factory upstreamB = () -> new ByteArrayDataSource(payload, opensB);
        DataSource.Factory upstreamC = () -> new ByteArrayDataSource(payload, opensC);
        String url = "https://rr1---sn.googlevideo.com/videoplayback?expire=111&itag=18&mime=video%2Fmp4&sig=X";

        readAll(cache.wrap(upstreamA, "rapidA"), url);
        readAll(cache.wrap(upstreamB, "rapidB"), url);
        readAll(cache.wrap(upstreamC, "rapidC"), url);
        assertEquals(1, opensA.get());
        assertEquals(1, opensB.get());
        assertEquals(1, opensC.get());

        // Fast A -> B -> C -> B before the delayed eviction jobs run. Only B is active at the end.
        ShortsMediaCache.setActive(app, "rapidA");
        ShortsMediaCache.setActive(app, "rapidB");
        ShortsMediaCache.setActive(app, "rapidC");
        ShortsMediaCache.setActive(app, "rapidB");
        idleMainLooper(800);
        assertTrue(cache.awaitEvictions(5_000));

        assertTrue(hasKeysFor(cache, "rapidB"));
        assertFalse(hasKeysFor(cache, "rapidA"));
        assertFalse(hasKeysFor(cache, "rapidC"));
        assertNoTempFiles(cache);

        readAll(cache.wrap(upstreamB, "rapidB"), url);
        assertEquals("re-activated Short must not be evicted", 1, opensB.get());
        readAll(cache.wrap(upstreamA, "rapidA"), url);
        assertEquals(2, opensA.get());
        readAll(cache.wrap(upstreamC, "rapidC"), url);
        assertEquals(2, opensC.get());
    }

    @Test
    public void failedCacheSinkStillStreamsFullPayloadFromNetwork() throws Exception {
        Application app = RuntimeEnvironment.getApplication();
        ShortsMediaCache cache = ShortsMediaCache.get(app);
        assertNotNull(cache);
        assertTrue(cache.awaitReady(5_000));
        Cache realCache = cache.getCacheForTesting();
        assertNotNull(realCache);

        byte[] payload = payload();
        AtomicInteger opens = new AtomicInteger();
        AtomicInteger failures = new AtomicInteger();
        DataSource.Factory upstream = () -> new ByteArrayDataSource(payload, opens);
        DataSink.Factory failing = () -> new DataSink() {
            @Override public void open(DataSpec dataSpec) throws IOException {
                throw new IOException("disk full (fault injection)");
            }
            @Override public void write(byte[] buffer, int offset, int length) throws IOException {
                throw new IOException("disk full (fault injection)");
            }
            @Override public void close() throws IOException {
                throw new IOException("disk full (fault injection)");
            }
        };
        CacheKeyFactory keyFactory = new CacheKeyFactory() {
            @Override public String buildCacheKey(DataSpec dataSpec) {
                return "faultTest|" + dataSpec.uri;
            }
            @Override public int maxDownloadParallelSegments() {
                return 1;
            }
        };
        DataSource source = new CacheDataSource(realCache, upstream.createDataSource(),
                new FileDataSource(),
                ShortsMediaCache.safeSinkFactory(failing, failures::incrementAndGet).createDataSink(),
                CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR, null, keyFactory);
        readAll(source, "https://rr1---sn.googlevideo.com/videoplayback?itag=18&sig=FAULT");
        assertTrue("cache write failure must be reported to stats callback", failures.get() >= 1);
        assertEquals("network still supplies the stream", 1, opens.get());
    }

    @Test
    public void failedCacheWritesDoNotEscapeToPlayback() {
        final boolean[] closed = {false};
        AtomicInteger failures = new AtomicInteger();
        DataSink.Factory failing = () -> new DataSink() {
            @Override public void open(DataSpec dataSpec) throws IOException {
                throw new IOException("disk full");
            }
            @Override public void write(byte[] buffer, int offset, int length) throws IOException {
                throw new IOException("disk full");
            }
            @Override public void close() throws IOException {
                closed[0] = true;
                throw new IOException("disk full");
            }
        };
        DataSink sink = ShortsMediaCache.safeSinkFactory(failing, failures::incrementAndGet).createDataSink();
        try {
            sink.open(new DataSpec(Uri.parse("https://example.test/v"), 0));
            sink.write(new byte[16], 0, 16);
            sink.close();
        } catch (IOException e) {
            throw new AssertionError("cache write error must be swallowed", e);
        }
        assertTrue(closed[0]);
        assertEquals("failure reported once, not per write/close", 1, failures.get());
    }

    private static byte[] payload() {
        byte[] payload = new byte[64 * 1024];
        for (int i = 0; i < payload.length; i++) {
            payload[i] = (byte) (i * 31);
        }
        return payload;
    }

    private static void idleMainLooper(long ms) {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(ms, TimeUnit.MILLISECONDS);
    }

    private static boolean hasKeysFor(ShortsMediaCache cache, String videoId) {
        Cache realCache = cache.getCacheForTesting();
        if (realCache == null) {
            return false;
        }
        for (String key : realCache.getKeys()) {
            if (ShortsCacheKeyPolicy.belongsToVideo(key, videoId)) {
                return true;
            }
        }
        return false;
    }

    private static void assertNoTempFiles(ShortsMediaCache cache) {
        File dir = new File(cache.getStats().cacheDir);
        File[] files = dir.listFiles();
        if (files == null) {
            return;
        }
        for (File file : files) {
            assertFalse("temporary cache file left behind: " + file.getName(),
                    file.getName().endsWith(".temp"));
        }
    }

    private static void readAll(DataSource.Factory factory, String url) throws IOException {
        readAll(factory.createDataSource(), url);
    }

    private static void readAll(DataSource source, String url) throws IOException {
        DataSpec spec = new DataSpec(Uri.parse(url));
        source.open(spec);
        byte[] buffer = new byte[4096];
        int total = 0;
        int read;
        while ((read = source.read(buffer, 0, buffer.length)) != C.RESULT_END_OF_INPUT) {
            total += read;
        }
        source.close();
        assertTrue(total > 0);
    }

    private static final class ByteArrayDataSource implements DataSource {
        private final byte[] mData;
        private final AtomicInteger mOpens;
        private int mPosition;
        private Uri mUri;

        ByteArrayDataSource(byte[] data, AtomicInteger opens) {
            mData = data;
            mOpens = opens;
        }

        @Override
        public void addTransferListener(TransferListener transferListener) {}

        @Override
        public long open(DataSpec dataSpec) throws IOException {
            mOpens.incrementAndGet();
            mUri = dataSpec.uri;
            mPosition = (int) dataSpec.position;
            return mData.length - mPosition;
        }

        @Override
        public int read(byte[] buffer, int offset, int readLength) {
            int remaining = mData.length - mPosition;
            if (remaining <= 0) {
                return C.RESULT_END_OF_INPUT;
            }
            int count = Math.min(readLength, remaining);
            System.arraycopy(mData, mPosition, buffer, offset, count);
            mPosition += count;
            return count;
        }

        @Override
        public Uri getUri() {
            return mUri;
        }

        @Override
        public Map<String, List<String>> getResponseHeaders() {
            return Collections.emptyMap();
        }

        @Override
        public void close() {}
    }
}
