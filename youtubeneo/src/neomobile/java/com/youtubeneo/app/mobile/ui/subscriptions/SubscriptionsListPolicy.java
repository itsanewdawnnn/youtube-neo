package com.youtubeneo.app.mobile.ui.subscriptions;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Pure list logic for the "All subscriptions" screen: de-duplicate channels by id and
 * filter them locally as the user types. Kept free of Android views so it can be unit-tested.
 */
public final class SubscriptionsListPolicy {
    /** One row: a subscribed channel with a real channel id. */
    public static final class Channel {
        public final String channelId;
        public final String title;
        public final String info;
        public final String avatarUrl;

        public Channel(String channelId, String title, String info, String avatarUrl) {
            this.channelId = channelId != null ? channelId : "";
            this.title = title != null ? title : "";
            this.info = info != null ? info : "";
            this.avatarUrl = avatarUrl != null ? avatarUrl : "";
        }
    }

    private SubscriptionsListPolicy() {
    }

    /** Drops empty rows, rows without a channel id, and duplicate channel ids (first wins). */
    public static List<Channel> uniqueById(List<Channel> channels) {
        List<Channel> result = new ArrayList<>();
        if (channels == null) {
            return result;
        }
        Map<String, Channel> unique = new LinkedHashMap<>();
        for (Channel channel : channels) {
            if (channel == null || channel.channelId.isEmpty()) {
                continue;
            }
            if (!unique.containsKey(channel.channelId)) {
                unique.put(channel.channelId, channel);
            }
        }
        result.addAll(unique.values());
        return result;
    }

    /** Case-insensitive substring match on the channel name and secondary info. */
    public static List<Channel> filter(List<Channel> channels, String query) {
        List<Channel> result = new ArrayList<>();
        if (channels == null) {
            return result;
        }
        String needle = query != null ? query.trim().toLowerCase(Locale.ROOT) : "";
        for (Channel channel : channels) {
            if (channel == null) {
                continue;
            }
            if (needle.isEmpty() || matches(channel, needle)) {
                result.add(channel);
            }
        }
        return result;
    }

    private static boolean matches(Channel channel, String needle) {
        return channel.title.toLowerCase(Locale.ROOT).contains(needle)
                || channel.info.toLowerCase(Locale.ROOT).contains(needle);
    }
}
