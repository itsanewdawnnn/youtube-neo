package com.youtubeneo.app.mobile.ui.browse;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import com.youtubeneo.mediaserviceinterfaces.data.MediaGroup;
import com.youtubeneo.mediaserviceinterfaces.data.MediaItem;

import org.junit.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Phone Home curation: no music, Shorts or channel shelves on Home. */
public class HomeFeedPolicyTest {
    @Test
    public void removesChannelMusicAndShortsShelves() {
        MediaGroup channels = group("Channel teratas yang Anda tonton", channelItem("UC1"), channelItem("UC2"));
        MediaGroup plain = group("plain", videoItem("v1"), videoItem("v2"));
        MediaGroup events = group("events", liveItem("l1"), upcomingItem("l2"));
        MediaGroup modes = group("Mix Mood dan Genre", playlistItem("p1", "RD1"), playlistItem("p2", "RD2"));
        MediaGroup listenAgain = group("Dengarkan Lagi", playlistItem("p3", "RD3"), playlistItem("p4", "RD4"));
        MediaGroup shorts = group("Shorts", shortItem("s1"), shortItem("s2"));
        MediaGroup musicItems = group("Rekomendasi", musicItem("m1"), musicItem("m2"));
        List<MediaGroup> input = new ArrayList<>(Arrays.asList(
                plain, channels, modes, events, listenAgain, shorts, musicItems));

        HomeFeedPolicy.filter(input);

        assertEquals(1, input.size());
        assertSame(events, input.get(0));
        assertFalse(input.contains(channels));
        assertFalse(input.contains(modes));
        assertFalse(input.contains(listenAgain));
        assertFalse(input.contains(shorts));
        assertFalse(input.contains(musicItems));
        assertFalse(input.contains(plain));
    }

    @Test
    public void removesKnownMusicTitlesEvenWithVideoItems() {
        MediaGroup startMix = group("Mulai Mix Musik", videoItem("v1"));
        MediaGroup recommended = group("Video Musik yang Direkomendasikan", videoItem("v2"));
        MediaGroup plain = group("plain", videoItem("v3"));
        List<MediaGroup> input = new ArrayList<>(Arrays.asList(startMix, recommended, plain));

        HomeFeedPolicy.filter(input);

        assertEquals(1, input.size());
        assertSame(plain, input.get(0));
    }

    @Test
    public void fallsBackToPlainShelvesWhenNothingCuratedExists() {
        MediaGroup plain1 = group("plain1", videoItem("v1"), videoItem("v2"));
        MediaGroup plain2 = group("plain2", videoItem("v3"));
        List<MediaGroup> input = new ArrayList<>(Arrays.asList(plain1, plain2));

        HomeFeedPolicy.filter(input);

        assertEquals(2, input.size());
        assertEquals("plain1", input.get(0).getTitle());
        assertEquals("plain2", input.get(1).getTitle());
    }

    @Test
    public void removesEverythingWhenOnlyRemovedShelvesExist() {
        MediaGroup shorts = group("Shorts", shortItem("s1"));
        MediaGroup music = group("Mulai Mix Musik", musicItem("m1"));
        MediaGroup channels = group("Channel teratas yang Anda tonton", channelItem("UC1"));
        List<MediaGroup> input = new ArrayList<>(Arrays.asList(shorts, music, channels));

        HomeFeedPolicy.filter(input);

        assertTrue(input.isEmpty());
    }

    @Test
    public void removesShortsAndMusicItemsFromMixedShelf() {
        MediaGroup mixed = mutableGroup("Rekomendasi",
                videoItem("v1"), shortItem("s1"), musicItem("m1"), channelItem("UC1"), videoItem("v2"));
        List<MediaGroup> input = new ArrayList<>(Arrays.asList(mixed));

        HomeFeedPolicy.filter(input);

        assertEquals(1, input.size());
        List<MediaItem> left = input.get(0).getMediaItems();
        assertEquals(2, left.size());
        assertEquals("v1", left.get(0).getVideoId());
        assertEquals("v2", left.get(1).getVideoId());
    }

    @Test
    public void dropsHalfShortsShelf() {
        // A shelf that is half Shorts is dropped whole so Shorts never show on Home.
        MediaGroup half = mutableGroup("Campuran", videoItem("v1"), shortItem("s1"));
        List<MediaGroup> input = new ArrayList<>(Arrays.asList(half));

        HomeFeedPolicy.filter(input);

        assertTrue(input.isEmpty());
    }

    @Test
    public void builtinHomeSinglePlainRowIsKept() {
        MediaGroup plain = group("plain", videoItem("v1"));
        List<MediaGroup> input = new ArrayList<>(Arrays.asList(plain));
        HomeFeedPolicy.filter(input);
        assertEquals(1, input.size());
        assertSame(plain, input.get(0));
    }

    private static MediaGroup mutableGroup(String title, MediaItem... items) {
        return groupWithList(title, new ArrayList<>(Arrays.asList(items)));
    }

    private static MediaGroup group(String title, MediaItem... items) {
        return groupWithList(title, Arrays.asList(items));
    }

    private static MediaGroup groupWithList(String title, final List<MediaItem> list) {
        return (MediaGroup) Proxy.newProxyInstance(MediaGroup.class.getClassLoader(),
                new Class<?>[]{MediaGroup.class}, (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "getTitle":
                            return title;
                        case "getMediaItems":
                            return list;
                        case "isEmpty":
                            return list.isEmpty();
                        default:
                            return defaultValue(method.getReturnType());
                    }
                });
    }

    private static MediaItem channelItem(String id) {
        return item(MediaItem.TYPE_CHANNEL, null, null, id, false, false, false);
    }

    private static MediaItem videoItem(String id) {
        return item(MediaItem.TYPE_VIDEO, id, null, "UCx", false, false, false);
    }

    private static MediaItem liveItem(String id) {
        return item(MediaItem.TYPE_VIDEO, id, null, "UCx", true, false, false);
    }

    private static MediaItem upcomingItem(String id) {
        return item(MediaItem.TYPE_VIDEO, id, null, "UCx", false, true, false);
    }

    private static MediaItem playlistItem(String id, String playlistId) {
        return item(MediaItem.TYPE_PLAYLIST, null, playlistId, "UCx", false, false, false);
    }

    private static MediaItem shortItem(String id) {
        return item(MediaItem.TYPE_VIDEO, id, null, "UCx", false, false, true);
    }

    private static MediaItem musicItem(String id) {
        return item(MediaItem.TYPE_MUSIC, id, null, "UCx", false, false, false);
    }

    private static MediaItem item(final int type, final String videoId, final String playlistId,
                                  final String channelId, final boolean live,
                                  final boolean upcoming, final boolean shorts) {
        return (MediaItem) Proxy.newProxyInstance(MediaItem.class.getClassLoader(),
                new Class<?>[]{MediaItem.class}, (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "getType":
                            return type;
                        case "getVideoId":
                            return videoId;
                        case "getPlaylistId":
                            return playlistId;
                        case "getChannelId":
                            return channelId;
                        case "isLive":
                            return live;
                        case "isUpcoming":
                            return upcoming;
                        case "isShorts":
                            return shorts;
                        default:
                            return defaultValue(method.getReturnType());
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
}
