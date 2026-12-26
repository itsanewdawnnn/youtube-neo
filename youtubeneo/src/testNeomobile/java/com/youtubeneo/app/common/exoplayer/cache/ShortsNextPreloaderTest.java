package com.youtubeneo.app.common.exoplayer.cache;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.net.Uri;

import com.google.android.exoplayer2.C;
import com.google.android.exoplayer2.upstream.DataSource;
import com.google.android.exoplayer2.upstream.DataSpec;
import com.youtubeneo.mediaserviceinterfaces.data.MediaFormat;
import com.youtubeneo.mediaserviceinterfaces.data.MediaItemFormatInfo;
import com.youtubeneo.app.common.app.models.data.Video;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Regression for the Shorts next-video preload worker: capped prefix read, no repeated preload,
 * active video is never preloaded, and cancellation stops further network reads.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class ShortsNextPreloaderTest {
    @Test
    public void preloadsCappedPrefixOnceAndNeverActiveVideo() throws Exception {
        Application app = RuntimeEnvironment.getApplication();
        assertTrue(ShortsMediaCache.get(app).awaitReady(5_000));

        FakeNetwork network = new FakeNetwork();
        network.metered = true;
        FakeUpstream upstream = new FakeUpstream(1024 * 1024, null, null);
        ShortsNextPreloader preloader = new ShortsNextPreloader(app, network, upstream);

        MediaItemFormatInfo info = dashInfo();
        Video active = shortVideo("activeShort");
        Video next = shortVideo("nextShort");

        preloader.setActiveVideo(active.videoId);
        preloader.requestPreload(active, info, true, false, 360);
        assertTrue(preloader.awaitIdle(5_000));
        assertEquals(0, preloader.getStats().started);
        assertEquals(0, upstream.opens.get());

        preloader.requestPreload(next, info, true, false, 360);
        assertTrue(preloader.awaitIdle(5_000));
        ShortsNextPreloader.Stats stats = preloader.getStats();
        assertEquals(1, stats.started);
        assertEquals(1, stats.completed);
        assertEquals(0, stats.canceled);
        long budget = ShortsPreloadPolicy.METERED_AUDIO_BYTES
                + ShortsPreloadPolicy.METERED_VIDEO_BYTES;
        assertEquals(budget, stats.bytes);
        assertEquals(budget, upstream.bytesRead.get());
        assertEquals(2, upstream.opens.get());

        // Asking again for the same video must not buffer it a second time.
        preloader.requestPreload(next, info, true, false, 360);
        assertTrue(preloader.awaitIdle(5_000));
        assertEquals(1, preloader.getStats().started);
        assertEquals(2, upstream.opens.get());
        assertEquals(budget, upstream.bytesRead.get());
    }

    @Test
    public void cancelStopsFurtherReadsAndClosesSource() throws Exception {
        Application app = RuntimeEnvironment.getApplication();
        assertTrue(ShortsMediaCache.get(app).awaitReady(5_000));

        FakeNetwork network = new FakeNetwork();
        network.metered = true;
        CountDownLatch blocked = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        FakeUpstream upstream = new FakeUpstream(1024 * 1024, blocked, release);
        ShortsNextPreloader preloader = new ShortsNextPreloader(app, network, upstream);

        preloader.setActiveVideo("shortA");
        preloader.requestPreload(shortVideo("shortB"), dashInfo(), true, false, 360);
        assertTrue("worker should reach the upstream read", blocked.await(5, TimeUnit.SECONDS));

        // Rapid swipe: B becomes active (or another Short replaces it) while B is still loading.
        preloader.setActiveVideo("shortC");
        release.countDown();
        assertTrue(preloader.awaitIdle(5_000));

        ShortsNextPreloader.Stats stats = preloader.getStats();
        assertEquals(1, stats.canceled);
        assertEquals(0, stats.failed);
        assertTrue("cancel must stop well before the full budget",
                upstream.bytesRead.get() <= 32 * 1024);
        assertEquals("every opened source must be closed", upstream.opens.get(), upstream.closes.get());

        // A cancelled partial preload counts as handled; it is not restarted in a loop.
        preloader.requestPreload(shortVideo("shortB"), dashInfo(), true, false, 360);
        assertTrue(preloader.awaitIdle(5_000));
        assertEquals(1, preloader.getStats().started);
    }

    @Test
    public void offlineOrMeteredSwitchUsesNoNetwork() throws Exception {
        Application app = RuntimeEnvironment.getApplication();
        assertTrue(ShortsMediaCache.get(app).awaitReady(5_000));

        FakeNetwork network = new FakeNetwork();
        network.online = false;
        FakeUpstream upstream = new FakeUpstream(1024 * 1024, null, null);
        ShortsNextPreloader preloader = new ShortsNextPreloader(app, network, upstream);
        preloader.requestPreload(shortVideo("shortB"), dashInfo(), true, false, 360);
        assertTrue(preloader.awaitIdle(5_000));
        assertEquals(0, upstream.opens.get());
        assertEquals(0, preloader.getStats().started);

        // Unmetered budget, but network turns metered before the worker reads: stop immediately.
        network.online = true;
        network.metered = false;
        CountDownLatch blocked = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        FakeUpstream upstream2 = new FakeUpstream(1024 * 1024, blocked, release);
        ShortsNextPreloader preloader2 = new ShortsNextPreloader(app, network, upstream2);
        preloader2.requestPreload(shortVideo("shortC"), dashInfo(), true, false, 360);
        assertTrue(blocked.await(5, TimeUnit.SECONDS));
        network.metered = true;
        release.countDown();
        assertTrue(preloader2.awaitIdle(5_000));
        assertTrue("metered switch must stop after the in-flight chunk",
                upstream2.bytesRead.get() <= 32 * 1024);
        assertTrue(upstream2.bytesRead.get() < ShortsPreloadPolicy.UNMETERED_VIDEO_BYTES);
        assertEquals(upstream2.opens.get(), upstream2.closes.get());
    }

    @Test
    public void sabrStreamsAreNeverPreloadedIntoGetCache() throws Exception {
        Application app = RuntimeEnvironment.getApplication();
        assertTrue(ShortsMediaCache.get(app).awaitReady(5_000));

        // SABR uses session-bound POST chunk requests. The GET byte cache cannot store or
        // serve that media, so planning must skip it even with an adaptive budget available.
        List<ShortsPreloadPolicy.Request> plan = ShortsPreloadPolicy.plan(
                sabrInfo(), true, false, 360, ShortsPreloadPolicy.budgetFor(new FakeNetwork()));
        assertTrue(plan.isEmpty());

        FakeNetwork network = new FakeNetwork();
        FakeUpstream upstream = new FakeUpstream(1024 * 1024, null, null);
        ShortsNextPreloader preloader = new ShortsNextPreloader(app, network, upstream);
        preloader.requestPreload(shortVideo("sabrNext"), sabrInfo(), true, false, 360);
        assertTrue(preloader.awaitIdle(5_000));
        assertEquals(0, preloader.getStats().started);
        assertEquals(0, upstream.opens.get());
    }

    private static Video shortVideo(String id) {
        Video video = new Video();
        video.videoId = id;
        video.isShorts = true;
        return video;
    }

    private static MediaItemFormatInfo dashInfo() {
        final MediaFormat audio = format("https://preload.test/audio", "audio/mp4", 0);
        final MediaFormat video = format("https://preload.test/video", "video/mp4", 360);
        final Map<String, Object> values = new HashMap<>();
        values.put("containsMedia", true);
        values.put("containsDashFormats", true);
        values.put("containsSabrFormats", false);
        values.put("containsUrlFormats", false);
        values.put("getAdaptiveFormats", Arrays.asList(audio, video));
        return (MediaItemFormatInfo) Proxy.newProxyInstance(MediaItemFormatInfo.class.getClassLoader(),
                new Class<?>[]{MediaItemFormatInfo.class}, (proxy, method, args) -> {
                    if (values.containsKey(method.getName())) {
                        return values.get(method.getName());
                    }
                    return defaultValue(method.getReturnType());
                });
    }

    private static MediaItemFormatInfo sabrInfo() {
        final MediaFormat audio = format("https://preload.test/audio", "audio/webm", 0);
        final MediaFormat video = format("https://preload.test/video", "video/webm", 360);
        final Map<String, Object> values = new HashMap<>();
        values.put("containsMedia", true);
        values.put("containsDashFormats", false);
        values.put("containsSabrFormats", true);
        values.put("containsUrlFormats", false);
        values.put("getAdaptiveFormats", Arrays.asList(audio, video));
        return (MediaItemFormatInfo) Proxy.newProxyInstance(MediaItemFormatInfo.class.getClassLoader(),
                new Class<?>[]{MediaItemFormatInfo.class}, (proxy, method, args) -> {
                    if (values.containsKey(method.getName())) {
                        return values.get(method.getName());
                    }
                    return defaultValue(method.getReturnType());
                });
    }

    private static MediaFormat format(final String url, final String mime, final int height) {
        return (MediaFormat) Proxy.newProxyInstance(MediaFormat.class.getClassLoader(),
                new Class<?>[]{MediaFormat.class}, (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "getFormatType": return MediaFormat.FORMAT_TYPE_DASH;
                        case "getUrl": return url;
                        case "getMimeType": return mime;
                        case "getBitrate": return "500000";
                        case "getHeight": return height;
                        default: return defaultValue(method.getReturnType());
                    }
                });
    }

    private static Object defaultValue(Class<?> type) {
        if (type == boolean.class) return false;
        if (type == int.class) return 0;
        if (type == long.class) return 0L;
        if (type == float.class) return 0f;
        if (type == double.class) return 0d;
        return null;
    }

    private static final class FakeNetwork implements ShortsNextPreloader.NetworkProvider {
        boolean online = true;
        boolean metered;
        boolean roaming;
        boolean lowBattery;

        @Override public boolean isOnline() { return online; }
        @Override public boolean isMetered() { return metered; }
        @Override public boolean isRoaming() { return roaming; }
        @Override public boolean isLowBattery() { return lowBattery; }
    }

    private static final class FakeUpstream implements ShortsNextPreloader.UpstreamProvider {
        final int payloadSize;
        final CountDownLatch blocked;
        final CountDownLatch release;
        final AtomicInteger opens = new AtomicInteger();
        final AtomicInteger closes = new AtomicInteger();
        final AtomicInteger bytesRead = new AtomicInteger();

        FakeUpstream(int payloadSize, CountDownLatch blocked, CountDownLatch release) {
            this.payloadSize = payloadSize;
            this.blocked = blocked;
            this.release = release;
        }

        @Override
        public DataSource.Factory get() {
            return () -> new DataSource() {
                final byte[] data = new byte[payloadSize];
                long position;
                long end;
                boolean firstRead = true;
                Uri uri = Uri.EMPTY;

                @Override
                public void addTransferListener(com.google.android.exoplayer2.upstream.TransferListener transferListener) {}

                @Override
                public long open(DataSpec dataSpec) {
                    opens.incrementAndGet();
                    uri = dataSpec.uri;
                    position = dataSpec.position;
                    long length = dataSpec.length == C.LENGTH_UNSET
                            ? payloadSize - position : Math.min(dataSpec.length, payloadSize - position);
                    end = position + Math.max(0, length);
                    return end - position;
                }

                @Override
                public int read(byte[] buffer, int offset, int length) throws java.io.IOException {
                    if (firstRead) {
                        firstRead = false;
                        if (blocked != null) {
                            blocked.countDown();
                        }
                        if (release != null) {
                            try {
                                release.await(5, TimeUnit.SECONDS);
                            } catch (InterruptedException e) {
                                Thread.currentThread().interrupt();
                                throw new java.io.IOException(e);
                            }
                        }
                    }
                    if (position >= end) {
                        return C.RESULT_END_OF_INPUT;
                    }
                    int count = (int) Math.min(Math.min(length, 16 * 1024), end - position);
                    System.arraycopy(data, 0, buffer, offset, count);
                    position += count;
                    bytesRead.addAndGet(count);
                    return count;
                }

                @Override
                public Uri getUri() {
                    return uri;
                }

                @Override
                public void close() {
                    closes.incrementAndGet();
                }
            };
        }
    }
}
