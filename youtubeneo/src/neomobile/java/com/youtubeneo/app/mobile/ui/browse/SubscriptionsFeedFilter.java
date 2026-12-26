package com.youtubeneo.app.mobile.ui.browse;

import com.youtubeneo.app.common.app.models.data.Video;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Pure filter logic for the Subscriptions tab chips (Semua / Hari ini / Video / Shorts / Live /
 * Podcast). Kept free of Android views so it can be unit-tested.
 */
public final class SubscriptionsFeedFilter {
    public static final int ALL = 0;
    public static final int TODAY = 1;
    public static final int VIDEOS = 2;
    public static final int SHORTS = 3;
    public static final int LIVE = 4;
    public static final int PODCAST = 5;

    /** Chips in the same order as the YouTube Subscriptions tab. */
    public static final int[] FILTERS = {ALL, TODAY, VIDEOS, SHORTS, LIVE, PODCAST};

    private static final Pattern TODAY_PATTERN = Pattern.compile(
            "(\\d+\\s*(detik|menit|jam|second|seconds|minute|minutes|hour|hours))"
                    + "|hari ini|today|baru saja|just now");

    private SubscriptionsFeedFilter() {
    }

    public static List<Video> apply(List<Video> videos, int filter) {
        List<Video> result = new ArrayList<>();
        if (videos == null) {
            return result;
        }
        for (Video video : videos) {
            if (video != null && matches(video, filter)) {
                result.add(video);
            }
        }
        return result;
    }

    public static boolean matches(Video video, int filter) {
        if (video == null) {
            return false;
        }
        switch (filter) {
            case TODAY:
                return isToday(video);
            case VIDEOS:
                return !video.isShorts && !video.isLive;
            case SHORTS:
                return video.isShorts;
            case LIVE:
                return video.isLive;
            case PODCAST:
                return isPodcast(video);
            case ALL:
            default:
                return true;
        }
    }

    /** Recent uploads: the metadata line says minutes/hours ago or today. */
    public static boolean isToday(Video video) {
        CharSequence second = video.getSecondTitle();
        if (second == null) {
            second = video.secondTitle;
        }
        if (second == null) {
            return false;
        }
        String info = second.toString().toLowerCase(Locale.ROOT);
        return TODAY_PATTERN.matcher(info).find();
    }

    /** Podcast heuristic: the title or channel name mentions "podcast". */
    public static boolean isPodcast(Video video) {
        String title = video.getTitle() != null ? video.getTitle().toLowerCase(Locale.ROOT) : "";
        String author = video.getAuthor() != null ? video.getAuthor().toLowerCase(Locale.ROOT) : "";
        return title.contains("podcast") || author.contains("podcast");
    }
}
