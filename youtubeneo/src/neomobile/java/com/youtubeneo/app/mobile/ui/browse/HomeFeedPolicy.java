package com.youtubeneo.app.mobile.ui.browse;

import com.youtubeneo.mediaserviceinterfaces.data.MediaGroup;
import com.youtubeneo.mediaserviceinterfaces.data.MediaItem;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Phone Home feed policy.
 *
 * The TV Home payload is a long list of shelves, many of which are plain lists of individual
 * videos. On a phone those duplicate the recommendation engine below them and push the shelves
 * that better fit YouTube's Home layout far down the page. This policy:
 *
 *  - removes channel shelves, Shorts shelves and music shelves from Home;
 *  - keeps curated shelves: live/upcoming events, playlists and mixes;
 *  - drops plain individual-video shelves when at least one curated shelf exists;
 *  - orders the kept shelves by recommendation value (events, playlists/mixes);
 *  - never re-adds a removed shelf: when no curated shelf is present the plain video shelves
 *    are kept untouched (and Home may end up empty if only removed shelves existed).
 *
 * Music recommendations live only in the Music section and Shorts live only in the Shorts
 * section, so neither is allowed on Home.
 *
 * Pure list logic so it can be unit tested without the network.
 */
public final class HomeFeedPolicy {
    static final int KEEP_EVENTS = 0;
    static final int KEEP_PLAYLISTS = 1;
    static final int PLAIN = -1;
    static final int DROP = -2;

    /** Lower-case shelf title fragments that mean "music shelf" (EN + ID + common variants). */
    private static final String[] MUSIC_TITLE_KEYS = {
            "music", "musik", "musique", "música", "musica",
            "mulai mix", "start mix", "music mix", "mix musik",
            "video musik", "music videos", "musik yang direkomendasikan",
            "recommended music", "dengarkan lagi", "listen again",
            "mix mood", "mood dan genre", "mood & genre", "mix genre"
    };

    private HomeFeedPolicy() {}

    public static void filter(List<MediaGroup> groups) {
        if (groups == null || groups.isEmpty()) {
            return;
        }

        List<Ranked> curated = new ArrayList<>();
        List<MediaGroup> plain = new ArrayList<>();
        int index = 0;
        for (MediaGroup group : groups) {
            int priority = classify(group);
            if (priority == DROP || !stripForeignItems(group)) {
                index++;
                continue;
            }
            if (priority != PLAIN) {
                curated.add(new Ranked(index, priority, group));
            } else {
                plain.add(group);
            }
            index++;
        }

        List<MediaGroup> result = new ArrayList<>();
        if (!curated.isEmpty()) {
            Collections.sort(curated, new Comparator<Ranked>() {
                @Override
                public int compare(Ranked a, Ranked b) {
                    if (a.priority != b.priority) {
                        return a.priority - b.priority;
                    }
                    return a.index - b.index;
                }
            });
            for (Ranked ranked : curated) {
                result.add(ranked.group);
            }
        } else {
            // No curated shelf: keep the plain individual-video shelves so Home still has
            // recommendations. Removed categories (music, Shorts, channels) never come back.
            result.addAll(plain);
        }

        try {
            groups.clear();
            groups.addAll(result);
        } catch (UnsupportedOperationException ignored) {
            // The shared code gives an immutable list; leave it untouched rather than crash Home.
        }
    }

    /** Returns the keep priority for a shelf, {@link #PLAIN} for a plain video shelf, or {@link #DROP}. */
    static int classify(MediaGroup group) {
        if (group == null || group.isEmpty()) {
            return DROP;
        }
        if (isMusicTitle(group.getTitle())) {
            return DROP;
        }
        List<MediaItem> items = group.getMediaItems();
        if (items == null || items.isEmpty()) {
            return DROP;
        }

        int total = 0;
        int channels = 0;
        int playlists = 0;
        int events = 0;
        int shorts = 0;
        int music = 0;

        for (MediaItem item : items) {
            if (item == null) {
                continue;
            }
            // Continuation placeholders carry no content of their own.
            if (item.getVideoId() == null && item.getPlaylistId() == null
                    && item.getChannelId() == null) {
                continue;
            }
            total++;
            boolean channel = isChannel(item);
            if (channel) {
                channels++;
            } else if (isPlaylist(item)) {
                playlists++;
            }
            if (item.isLive() || item.isUpcoming()) {
                events++;
            }
            if (item.isShorts()) {
                shorts++;
            }
            if (item.getType() == MediaItem.TYPE_MUSIC) {
                music++;
            }
        }

        if (total == 0) {
            return DROP;
        }

        int half = (total + 1) / 2;
        // Channel shelves ("Channel teratas yang Anda tonton"), Shorts shelves and music
        // shelves are not shown on Home at all.
        if (channels >= half || shorts >= half || music >= half) {
            return DROP;
        }
        if (events >= half) {
            return KEEP_EVENTS;
        }
        if (playlists >= half) {
            return KEEP_PLAYLISTS;
        }
        return PLAIN;
    }

    /**
     * Removes Shorts, music and channel items from a kept shelf so Shorts and music never
     * appear on Home even inside a mixed shelf. Returns false when nothing is left.
     */
    private static boolean stripForeignItems(MediaGroup group) {
        List<MediaItem> items = group.getMediaItems();
        if (items == null || items.isEmpty()) {
            return false;
        }
        int foreign = 0;
        int total = 0;
        for (MediaItem item : items) {
            if (item == null) {
                continue;
            }
            if (item.getVideoId() == null && item.getPlaylistId() == null
                    && item.getChannelId() == null) {
                continue; // continuation placeholder
            }
            total++;
            if (isForeign(item)) {
                foreign++;
            }
        }
        if (total == 0) {
            return false;
        }
        if (foreign == 0) {
            return true;
        }
        if (foreign == total) {
            return false;
        }
        try {
            for (int i = items.size() - 1; i >= 0; i--) {
                MediaItem item = items.get(i);
                if (item != null && isForeign(item)) {
                    items.remove(i);
                }
            }
        } catch (UnsupportedOperationException ignored) {
            // Immutable list: keep the shelf; shelf-level rules still removed the pure ones.
            return true;
        }
        return !items.isEmpty();
    }

    private static boolean isForeign(MediaItem item) {
        return isChannel(item) || item.isShorts() || item.getType() == MediaItem.TYPE_MUSIC;
    }

    private static boolean isMusicTitle(String title) {
        if (title == null) {
            return false;
        }
        String lower = title.toLowerCase(Locale.ROOT);
        for (String key : MUSIC_TITLE_KEYS) {
            if (lower.contains(key)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isChannel(MediaItem item) {
        return item.getVideoId() == null && item.getPlaylistId() == null
                && item.getChannelId() != null;
    }

    private static boolean isPlaylist(MediaItem item) {
        return item.getType() == MediaItem.TYPE_PLAYLIST
                || (item.getPlaylistId() != null && !isChannel(item));
    }

    private static final class Ranked {
        final int index;
        final int priority;
        final MediaGroup group;

        Ranked(int index, int priority, MediaGroup group) {
            this.index = index;
            this.priority = priority;
            this.group = group;
        }
    }
}
