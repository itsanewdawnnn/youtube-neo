package com.youtubeneo.app.common.exoplayer.cache;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.youtubeneo.mediaserviceinterfaces.data.MediaFormat;
import com.youtubeneo.mediaserviceinterfaces.data.MediaItemFormatInfo;

import org.junit.Test;

import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Pure policy checks for the Shorts next-video preload plan and adaptive budget. */
public class ShortsPreloadPolicyTest {
    @Test
    public void budgetIsSmallerOnMeteredAndEmptyWhenUnusable() {
        ShortsPreloadPolicy.Budget unmetered = ShortsPreloadPolicy.budgetFor(net(true, false, false, false));
        ShortsPreloadPolicy.Budget metered = ShortsPreloadPolicy.budgetFor(net(true, true, false, false));
        assertTrue(unmetered.totalBytes() > metered.totalBytes());
        assertEquals(0, ShortsPreloadPolicy.budgetFor(net(false, false, false, false)).totalBytes());
        assertEquals(0, ShortsPreloadPolicy.budgetFor(net(true, false, true, false)).totalBytes());
        assertEquals(0, ShortsPreloadPolicy.budgetFor(net(true, false, false, true)).totalBytes());
    }

    @Test
    public void dashPlanPreloadsAudioAndOneMatchingVideoWithinBudget() {
        MediaFormat audio = format(MediaFormat.FORMAT_TYPE_DASH, "https://x/a", "audio/mp4", "128000", 0, null, false, false);
        MediaFormat drcAudio = format(MediaFormat.FORMAT_TYPE_DASH, "https://x/adrc", "audio/mp4", "256000", 0, null, true, false);
        MediaFormat video360 = format(MediaFormat.FORMAT_TYPE_DASH, "https://x/v360", "video/mp4", "500000", 360, "4000", false, false);
        MediaFormat video720 = format(MediaFormat.FORMAT_TYPE_DASH, "https://x/v720", "video/mp4", "2000000", 720, null, false, false);
        MediaFormat video1080 = format(MediaFormat.FORMAT_TYPE_DASH, "https://x/v1080", "video/mp4", "4000000", 1080, null, false, false);
        MediaItemFormatInfo info = info(Arrays.asList(audio, drcAudio, video360, video720, video1080), true, Arrays.asList("https://x/url"));

        List<ShortsPreloadPolicy.Request> requests = ShortsPreloadPolicy.plan(
                info, true, false, 720, new ShortsPreloadPolicy.Budget(1024, 200));

        assertEquals(2, requests.size());
        assertEquals("audio", requests.get(0).kind);
        assertEquals("https://x/a", requests.get(0).url);
        assertEquals(200, requests.get(0).maxBytes);
        assertEquals("video", requests.get(1).kind);
        assertEquals("https://x/v720", requests.get(1).url);
        assertEquals(1024, requests.get(1).maxBytes);
    }

    @Test
    public void dashPlanWithoutPreferredHeightCapsAt480pAndClampsToContentLength() {
        MediaFormat video360 = format(MediaFormat.FORMAT_TYPE_DASH, "https://x/v360", "video/mp4", "500000", 360, "500", false, false);
        MediaFormat video480 = format(MediaFormat.FORMAT_TYPE_DASH, "https://x/v480", "video/mp4", "800000", 480, "5000", false, false);
        MediaFormat video1080 = format(MediaFormat.FORMAT_TYPE_DASH, "https://x/v1080", "video/mp4", "4000000", 1080, "9000", false, false);
        MediaItemFormatInfo info = info(Arrays.asList(video360, video480, video1080), true, null);

        List<ShortsPreloadPolicy.Request> requests = ShortsPreloadPolicy.plan(
                info, true, false, 0, new ShortsPreloadPolicy.Budget(1536, 256));

        assertEquals(1, requests.size());
        assertEquals("https://x/v480", requests.get(0).url);
        assertEquals(1536, requests.get(0).maxBytes);
    }

    @Test
    public void sabrLiveMergedAndEmptyBudgetAreSkipped() {
        MediaFormat sabr = format(MediaFormat.FORMAT_TYPE_SABR, "https://x/sabr", "video/mp4", "1000", 360, null, false, false);
        MediaItemFormatInfo sabrInfo = proxyInfo(new HashMap<String, Object>() {{
            put("containsMedia", true);
            put("containsSabrFormats", true);
            put("containsDashFormats", false);
            put("containsUrlFormats", false);
            put("getAdaptiveFormats", Collections.singletonList(sabr));
        }});
        assertTrue(ShortsPreloadPolicy.plan(sabrInfo, true, false, 0,
                new ShortsPreloadPolicy.Budget(1000, 100)).isEmpty());

        MediaFormat dashVideo = format(MediaFormat.FORMAT_TYPE_DASH, "https://x/v", "video/mp4", "1000", 360, null, false, false);
        MediaItemFormatInfo liveInfo = proxyInfo(new HashMap<String, Object>() {{
            put("containsMedia", true);
            put("containsDashFormats", true);
            put("isLive", true);
            put("getAdaptiveFormats", Collections.singletonList(dashVideo));
        }});
        assertTrue(ShortsPreloadPolicy.plan(liveInfo, true, false, 0,
                new ShortsPreloadPolicy.Budget(1000, 100)).isEmpty());

        MediaItemFormatInfo mergedInfo = proxyInfo(new HashMap<String, Object>() {{
            put("containsMedia", true);
            put("containsDashFormats", true);
            put("hasExtendedHlsFormats", true);
            put("getAdaptiveFormats", Collections.singletonList(dashVideo));
        }});
        assertTrue(ShortsPreloadPolicy.plan(mergedInfo, true, true, 0,
                new ShortsPreloadPolicy.Budget(1000, 100)).isEmpty());

        MediaItemFormatInfo dashInfo = info(Collections.singletonList(dashVideo), true, null);
        assertTrue(ShortsPreloadPolicy.plan(dashInfo, true, false, 0,
                ShortsPreloadPolicy.Budget.NONE).isEmpty());
    }

    @Test
    public void urlListPlanPreloadsOnlyTheFirstUrl() {
        MediaFormat regular = format(MediaFormat.FORMAT_TYPE_REGULAR, "https://x/first", "video/mp4", "500", 360, null, false, false);
        MediaItemFormatInfo info = proxyInfo(new HashMap<String, Object>() {{
            put("containsMedia", true);
            put("containsDashFormats", false);
            put("containsSabrFormats", false);
            put("containsUrlFormats", true);
            put("createUrlList", Arrays.asList("https://x/first", "https://x/second"));
            put("getAdaptiveFormats", Collections.singletonList(regular));
        }});

        List<ShortsPreloadPolicy.Request> requests = ShortsPreloadPolicy.plan(
                info, false, false, 0, new ShortsPreloadPolicy.Budget(1000, 200));

        assertEquals(1, requests.size());
        assertEquals("https://x/first", requests.get(0).url);
        assertEquals(1200, requests.get(0).maxBytes);
    }

    private static ShortsPreloadPolicy.NetworkState net(final boolean online, final boolean metered,
                                                        final boolean roaming, final boolean lowBattery) {
        return new ShortsPreloadPolicy.NetworkState() {
            @Override public boolean isOnline() { return online; }
            @Override public boolean isMetered() { return metered; }
            @Override public boolean isRoaming() { return roaming; }
            @Override public boolean isLowBattery() { return lowBattery; }
        };
    }

    private static MediaFormat format(final int type, final String url, final String mime,
                                       final String bitrate, final int height, final String clen,
                                       final boolean drc, final boolean vb) {
        return (MediaFormat) Proxy.newProxyInstance(MediaFormat.class.getClassLoader(),
                new Class<?>[]{MediaFormat.class}, (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "getFormatType": return type;
                        case "getUrl": return url;
                        case "getMimeType": return mime;
                        case "getBitrate": return bitrate;
                        case "getHeight": return height;
                        case "getClen": return clen;
                        case "isDrc": return drc;
                        case "isVb": return vb;
                        default: return defaultValue(method.getReturnType());
                    }
                });
    }

    private static MediaItemFormatInfo info(final List<MediaFormat> formats, final boolean dash,
                                            final List<String> urls) {
        final Map<String, Object> values = new HashMap<>();
        values.put("containsMedia", true);
        values.put("containsDashFormats", dash);
        values.put("containsSabrFormats", false);
        values.put("containsUrlFormats", urls != null);
        values.put("createUrlList", urls);
        values.put("getAdaptiveFormats", formats);
        return proxyInfo(values);
    }

    private static MediaItemFormatInfo proxyInfo(final Map<String, Object> values) {
        return (MediaItemFormatInfo) Proxy.newProxyInstance(MediaItemFormatInfo.class.getClassLoader(),
                new Class<?>[]{MediaItemFormatInfo.class}, (proxy, method, args) -> {
                    if (values.containsKey(method.getName())) {
                        return values.get(method.getName());
                    }
                    return defaultValue(method.getReturnType());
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
}
