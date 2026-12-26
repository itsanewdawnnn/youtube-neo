package com.youtubeneo.app.mobile.ui.browse;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.youtubeneo.app.common.app.models.data.Video;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Subscriptions tab chip filters: Semua / Hari ini / Video / Shorts / Live / Podcast. */
public class SubscriptionsFeedFilterTest {

    private static Video video(String title, String info, boolean shorts, boolean live) {
        Video v = new Video();
        v.title = title;
        v.author = "Channel";
        v.secondTitle = info;
        v.isShorts = shorts;
        v.isLive = live;
        return v;
    }

    @Test
    public void filtersSplitFeedByType() {
        Video today = video("Berita hari ini", "Channel • 12 rb x ditonton • 2 jam yang lalu", false, false);
        Video old = video("Video lama", "Channel • 40 rb x ditonton • 8 bulan yang lalu", false, false);
        Video shorts = video("Shorts lucu", "Channel • 5 rb x ditonton", true, false);
        Video live = video("Live sepak bola", "Channel", false, true);
        Video podcast = video("Podcast mingguan", "Channel", false, false);
        List<Video> feed = Arrays.asList(today, old, shorts, live, podcast);

        assertEquals(5, SubscriptionsFeedFilter.apply(feed, SubscriptionsFeedFilter.ALL).size());
        assertEquals(Arrays.asList(today), SubscriptionsFeedFilter.apply(feed, SubscriptionsFeedFilter.TODAY));
        assertEquals(Arrays.asList(shorts), SubscriptionsFeedFilter.apply(feed, SubscriptionsFeedFilter.SHORTS));
        assertEquals(Arrays.asList(live), SubscriptionsFeedFilter.apply(feed, SubscriptionsFeedFilter.LIVE));
        assertEquals(Arrays.asList(podcast), SubscriptionsFeedFilter.apply(feed, SubscriptionsFeedFilter.PODCAST));
        List<Video> videos = SubscriptionsFeedFilter.apply(feed, SubscriptionsFeedFilter.VIDEOS);
        assertFalse(videos.contains(shorts));
        assertFalse(videos.contains(live));
        assertTrue(videos.contains(today));
        assertTrue(videos.contains(old));
    }

    @Test
    public void todayMatchesEnglishAndIndonesianRecentTimes() {
        assertTrue(SubscriptionsFeedFilter.isToday(video("A", "250 x ditonton • 45 menit yang lalu", false, false)));
        assertTrue(SubscriptionsFeedFilter.isToday(video("A", "1.2 rb x ditonton • 3 hours ago", false, false)));
        assertTrue(SubscriptionsFeedFilter.isToday(video("A", "Streamed today", false, false)));
        assertFalse(SubscriptionsFeedFilter.isToday(video("A", "250 x ditonton • 1 hari yang lalu", false, false)));
        assertFalse(SubscriptionsFeedFilter.isToday(video("A", "250 x ditonton • 8 bulan yang lalu", false, false)));
        assertFalse(SubscriptionsFeedFilter.isToday(video("A", null, false, false)));
    }

    @Test
    public void nullInputsAreSafe() {
        assertEquals(0, SubscriptionsFeedFilter.apply(null, SubscriptionsFeedFilter.ALL).size());
        assertFalse(SubscriptionsFeedFilter.matches(null, SubscriptionsFeedFilter.ALL));
        List<Video> feed = new ArrayList<>();
        feed.add(null);
        assertEquals(0, SubscriptionsFeedFilter.apply(feed, SubscriptionsFeedFilter.ALL).size());
    }
}
