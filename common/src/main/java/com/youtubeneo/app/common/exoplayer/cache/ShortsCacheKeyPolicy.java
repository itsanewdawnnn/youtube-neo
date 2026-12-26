package com.youtubeneo.app.common.exoplayer.cache;

/**
 * Stable cache-key rules for the temporary Shorts media cache. The signed YouTube URLs contain
 * volatile query parameters (expire, sig, n, ...), so using the full URL as the cache key would
 * miss on every replay after format info is fetched again. The stream itag (plus xtags/mime, which
 * distinguish alternate audio tracks) identifies the same media bytes across URL refreshes.
 */
public final class ShortsCacheKeyPolicy {
    static final char SEPARATOR = '|';

    private ShortsCacheKeyPolicy() {}

    public static String streamKey(String videoId, String uri) {
        if (videoId == null || videoId.isEmpty()) {
            return "";
        }
        String itag = queryParam(uri, "itag");
        if (!itag.isEmpty()) {
            return videoId + SEPARATOR + "i" + SEPARATOR + itag
                    + SEPARATOR + queryParam(uri, "xtags")
                    + SEPARATOR + queryParam(uri, "mime");
        }
        // No itag: keep the URL as fallback. This still caches exact replay of the same URL and
        // never mixes bytes from different streams.
        return videoId + SEPARATOR + "u" + SEPARATOR + (uri != null ? uri : "");
    }

    public static boolean belongsToVideo(String key, String videoId) {
        return key != null && videoId != null && !videoId.isEmpty()
                && key.startsWith(videoId + SEPARATOR);
    }

    private static String queryParam(String uri, String name) {
        if (uri == null) {
            return "";
        }
        int query = uri.indexOf('?');
        if (query < 0 || query + 1 >= uri.length()) {
            return "";
        }
        String queryString = uri.substring(query + 1);
        int hash = queryString.indexOf('#');
        if (hash >= 0) {
            queryString = queryString.substring(0, hash);
        }
        for (String pair : queryString.split("&")) {
            int eq = pair.indexOf('=');
            if (eq > 0 && pair.substring(0, eq).equals(name)) {
                return pair.substring(eq + 1);
            }
        }
        return "";
    }
}
