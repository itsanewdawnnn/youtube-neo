package com.youtubeneo.app.mobile;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.SystemClock;
import android.security.NetworkSecurityPolicy;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.google.android.exoplayer2.C;
import com.google.android.exoplayer2.upstream.DataSource;
import com.google.android.exoplayer2.upstream.DataSpec;
import com.google.android.exoplayer2.upstream.TransferListener;
import com.youtubeneo.app.common.exoplayer.cache.ShortsMediaCache;
import com.youtubeneo.app.mobile.offline.MobileOfflineActivity;
import com.youtubeneo.app.mobile.ui.account.MobileProfileActivity;
import com.youtubeneo.app.mobile.ui.browse.MobileBrowseActivity;
import com.youtubeneo.app.mobile.ui.browse.MobileSettingsActivity;
import com.youtubeneo.app.mobile.ui.search.MobileSearchActivity;
import com.youtubeneo.app.mobile.ui.subscriptions.MobileSubscriptionsActivity;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.IOException;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * E-27: minimal on-device smoke test. Launches the phone Home activity and checks that it starts
 * without crashing or finishing immediately. Content loading needs the network and is not asserted.
 */
@RunWith(AndroidJUnit4.class)
public class MobileSmokeTest {

    /** E-19: fixed public hosts deny cleartext in the network-security-config, LAN DIAL stays allowed. */
    @Test
    public void networkSecurityPolicyRestrictsCleartextHosts() {
        if (Build.VERSION.SDK_INT < 24) {
            return;
        }
        NetworkSecurityPolicy policy = NetworkSecurityPolicy.getInstance();
        assertFalse(policy.isCleartextTrafficPermitted("www.youtube.com"));
        assertFalse(policy.isCleartextTrafficPermitted("i.ytimg.com"));
        assertFalse(policy.isCleartextTrafficPermitted("api.github.com"));
        assertTrue(policy.isCleartextTrafficPermitted("192.168.1.20"));
        assertTrue(policy.isCleartextTrafficPermitted("10.0.0.5"));
    }

    @Test
    public void browseActivityStarts() throws Exception {
        launchAndFinish(MobileBrowseActivity.class);
    }

    /** E-37: the dedicated Profile screen opens from the You tab without crashing. */
    @Test
    public void profileActivityStarts() throws Exception {
        launchAndFinish(MobileProfileActivity.class);
    }

    @Test
    public void settingsActivityStarts() throws Exception {
        launchAndFinish(MobileSettingsActivity.class);
    }

    @Test
    public void offlineActivityStarts() throws Exception {
        launchAndFinish(MobileOfflineActivity.class);
    }

    @Test
    public void searchActivityStarts() throws Exception {
        launchAndFinish(MobileSearchActivity.class);
    }

    /** E-55: the "All subscriptions" screen opens without crashing (signed-out prompt or list). */
    @Test
    public void subscriptionsActivityStarts() throws Exception {
        launchAndFinish(MobileSubscriptionsActivity.class);
    }

        /** E-52: on-device check that Shorts replay hits disk cache and swipe eviction removes old files. */
    @Test
    public void shortsMediaCacheReplayAndEviction() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        ShortsMediaCache cache = ShortsMediaCache.get(context);
        assertNotNull(cache);
        assertTrue("cache startup cleanup must finish", cache.awaitReady(5_000));

        byte[] payload = new byte[32 * 1024];
        for (int i = 0; i < payload.length; i++) {
            payload[i] = (byte) (i * 17);
        }
        AtomicInteger opens = new AtomicInteger();
        DataSource.Factory upstream = () -> new SmokeDataSource(payload, opens);
        String urlA = "https://rr1---sn.googlevideo.com/videoplayback?expire=111&itag=18&mime=video%2Fmp4&sig=A";
        String urlARefreshed = urlA.replace("expire=111", "expire=222").replace("sig=A", "sig=B");

        ShortsMediaCache.Stats before = cache.getStats();
        drain(cache.wrap(upstream, "smokeShortA"), urlA);
        ShortsMediaCache.Stats first = cache.getStats();
        assertTrue(first.networkOpens - before.networkOpens == 1);
        assertTrue(first.networkBytes - before.networkBytes == payload.length);
        drain(cache.wrap(upstream, "smokeShortA"), urlARefreshed);
        ShortsMediaCache.Stats replay = cache.getStats();
        assertTrue("replay must read cache", opens.get() == 1);
        assertTrue(replay.cachedBytes - first.cachedBytes == payload.length);
        assertTrue(replay.networkOpens == first.networkOpens);

        drain(cache.wrap(upstream, "smokeShortB"), urlA);
        assertTrue(opens.get() == 2);
        ShortsMediaCache.setActive(context, "smokeShortA");
        ShortsMediaCache.setActive(context, "smokeShortB");
        SystemClock.sleep(900);
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
        assertTrue("eviction worker must finish", cache.awaitEvictions(5_000));
        ShortsMediaCache.Stats evicted = cache.getStats();
        assertTrue(evicted.evictedEntries > before.evictedEntries);

        drain(cache.wrap(upstream, "smokeShortB"), urlA);
        assertTrue("active Short stays cached", opens.get() == 2);
        drain(cache.wrap(upstream, "smokeShortA"), urlA);
        assertTrue("swiped-away Short is evicted", opens.get() == 3);
    }

    private static void drain(DataSource.Factory factory, String url) throws IOException {
        DataSource source = factory.createDataSource();
        source.open(new DataSpec(Uri.parse(url), 0));
        byte[] buffer = new byte[4096];
        while (source.read(buffer, 0, buffer.length) != C.RESULT_END_OF_INPUT) {
            // read through to populate the cache
        }
        source.close();
    }

    private static final class SmokeDataSource implements DataSource {
        private final byte[] mData;
        private final AtomicInteger mOpens;
        private int mPosition;
        private Uri mUri;

        SmokeDataSource(byte[] data, AtomicInteger opens) {
            mData = data;
            mOpens = opens;
        }

        @Override public void addTransferListener(TransferListener listener) {}

        @Override
        public long open(DataSpec dataSpec) {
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

        @Override public Uri getUri() { return mUri; }
        @Override public Map<String, List<String>> getResponseHeaders() { return Collections.emptyMap(); }
        @Override public void close() {}
    }

    private static void launchAndFinish(Class<? extends Activity> clazz) throws Exception {
        Intent intent = new Intent(InstrumentationRegistry.getInstrumentation().getTargetContext(),
                clazz);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        Activity activity = InstrumentationRegistry.getInstrumentation().startActivitySync(intent);
        try {
            assertNotNull(activity);
            assertFalse(activity.isFinishing());
            assertFalse(activity.isDestroyed());
        } finally {
            InstrumentationRegistry.getInstrumentation().runOnMainSync(activity::finish);
        }
    }
}
