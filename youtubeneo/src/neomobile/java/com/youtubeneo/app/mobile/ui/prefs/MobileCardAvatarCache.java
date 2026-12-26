package com.youtubeneo.app.mobile.ui.prefs;

import android.content.Context;
import android.content.SharedPreferences;

/** neomobile-only cache: channel-id to avatar-url, used by the feed cards' channel avatars. */
public final class MobileCardAvatarCache {
    private static final String PREFS_NAME = "mobile_card_avatar_prefs";
    private static final String URL_PREFIX = "u_";

    private MobileCardAvatarCache() {}

    public static String getUrl(Context context, String channelId) {
        return prefs(context).getString(URL_PREFIX + channelId, null);
    }

    public static void putUrl(Context context, String channelId, String url) {
        prefs(context).edit().putString(URL_PREFIX + channelId, url).apply();
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }
}
