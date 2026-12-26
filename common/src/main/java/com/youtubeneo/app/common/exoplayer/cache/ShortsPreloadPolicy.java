package com.youtubeneo.app.common.exoplayer.cache;

import com.youtubeneo.mediaserviceinterfaces.data.MediaFormat;
import com.youtubeneo.mediaserviceinterfaces.data.MediaItemFormatInfo;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Pure, testable planning for the Shorts next-video preload ("double buffer").
 *
 * Only the cacheable playback paths are preloaded (DASH audio+video, or a URL-list stream).
 * SABR, merged HLS and live streams are streamed through paths the byte cache does not cover,
 * so they are skipped instead of downloading data that playback would never read.
 *
 * The budget is a small prefix, never a full download: the first bytes are what playback needs
 * to start while the active Short is still on screen.
 */
public final class ShortsPreloadPolicy {
    public static final long UNMETERED_VIDEO_BYTES = 1536L * 1024L;
    public static final long UNMETERED_AUDIO_BYTES = 256L * 1024L;
    public static final long METERED_VIDEO_BYTES = 384L * 1024L;
    public static final long METERED_AUDIO_BYTES = 96L * 1024L;

    private ShortsPreloadPolicy() {}

    public interface NetworkState {
        boolean isOnline();
        boolean isMetered();
        boolean isRoaming();
        boolean isLowBattery();
    }

    public static final class Budget {
        public static final Budget NONE = new Budget(0, 0);
        public final long videoBytes;
        public final long audioBytes;

        Budget(long videoBytes, long audioBytes) {
            this.videoBytes = Math.max(0, videoBytes);
            this.audioBytes = Math.max(0, audioBytes);
        }

        public long totalBytes() {
            return videoBytes + audioBytes;
        }
    }

    public static final class Request {
        public final String url;
        public final long maxBytes;
        public final String kind;

        Request(String url, long maxBytes, String kind) {
            this.url = url;
            this.maxBytes = maxBytes;
            this.kind = kind;
        }
    }

    public static Budget budgetFor(NetworkState network) {
        if (network == null || !network.isOnline() || network.isRoaming() || network.isLowBattery()) {
            return Budget.NONE;
        }
        if (network.isMetered()) {
            return new Budget(METERED_VIDEO_BYTES, METERED_AUDIO_BYTES);
        }
        return new Budget(UNMETERED_VIDEO_BYTES, UNMETERED_AUDIO_BYTES);
    }

    /**
     * Picks at most one audio + one video format for a DASH stream, or the first URL for a URL-list
     * stream. Returns an empty list when the stream cannot use the cache or the budget is empty.
     */
    public static List<Request> plan(MediaItemFormatInfo info, boolean adaptiveAccepted,
                                     boolean highBitrateMerged, int preferredVideoHeight,
                                     Budget budget) {
        if (info == null || budget == null || budget.totalBytes() <= 0) {
            return Collections.emptyList();
        }
        if (!info.containsMedia() || info.isUnplayable() || info.isLive()) {
            return Collections.emptyList();
        }

        if (adaptiveAccepted && info.containsDashFormats()) {
            if (highBitrateMerged && info.hasExtendedHlsFormats()) {
                return Collections.emptyList();
            }
            List<MediaFormat> formats = info.getAdaptiveFormats();
            if (formats == null) {
                return Collections.emptyList();
            }
            MediaFormat audio = pickAudio(formats);
            MediaFormat video = pickVideo(formats, preferredVideoHeight);
            List<Request> requests = new ArrayList<>(2);
            if (audio != null && budget.audioBytes > 0) {
                addRequest(requests, audio, budget.audioBytes, "audio");
            }
            if (video != null && budget.videoBytes > 0) {
                addRequest(requests, video, budget.videoBytes, "video");
            }
            return requests;
        }

        if (adaptiveAccepted && info.containsSabrFormats()) {
            // SABR uses POST chunk requests; the GET byte cache cannot serve it.
            return Collections.emptyList();
        }

        if (info.containsUrlFormats()) {
            List<String> urls = info.createUrlList();
            if (urls != null) {
                for (String url : urls) {
                    if (url != null && !url.isEmpty()) {
                        return Collections.singletonList(
                                new Request(url, budget.totalBytes(), "url"));
                    }
                }
            }
        }
        return Collections.emptyList();
    }

    private static void addRequest(List<Request> requests, MediaFormat format, long budgetBytes,
                                   String kind) {
        String url = format.getUrl();
        if (url == null || url.isEmpty()) {
            return;
        }
        long maxBytes = budgetBytes;
        long contentLength = parseLong(format.getClen());
        if (contentLength > 0) {
            maxBytes = Math.min(maxBytes, contentLength);
        }
        if (maxBytes > 0) {
            requests.add(new Request(url, maxBytes, kind));
        }
    }

    private static MediaFormat pickAudio(List<MediaFormat> formats) {
        MediaFormat best = null;
        long bestBitrate = -1;
        for (MediaFormat format : formats) {
            if (!isDash(format) || !isMime(format, "audio/")) {
                continue;
            }
            if (format.isDrc() || format.isVb()) {
                continue;
            }
            long bitrate = parseLong(format.getBitrate());
            if (best == null || bitrate > bestBitrate) {
                best = format;
                bestBitrate = bitrate;
            }
        }
        return best;
    }

    private static MediaFormat pickVideo(List<MediaFormat> formats, int preferredHeight) {
        MediaFormat best = null;
        long bestScore = Long.MIN_VALUE;
        for (MediaFormat format : formats) {
            if (!isDash(format) || !isMime(format, "video/") || format.isVb()) {
                continue;
            }
            int height = format.getHeight();
            if (height <= 0) {
                continue;
            }
            long score = videoScore(height, preferredHeight, parseLong(format.getBitrate()));
            if (best == null || score > bestScore) {
                best = format;
                bestScore = score;
            }
        }
        return best;
    }

    private static long videoScore(int height, int preferredHeight, long bitrate) {
        // Match the active video's height when known; otherwise cap the preload at 480p so a slow
        // cellular prefix still warms the start of the stream without fetching a huge first chunk.
        int target = preferredHeight > 0 ? preferredHeight : 480;
        if (preferredHeight > 0 && height == target) {
            return 1_000_000_000L + bitrate;
        }
        if (height <= target) {
            // Prefer the closest height at or below target.
            return height * 1_000_000L + (bitrate / 10_000L);
        }
        // Above target: prefer the smallest overshoot.
        return -height * 1_000_000L + (bitrate / 10_000L);
    }

    private static boolean isDash(MediaFormat format) {
        return format != null && format.getFormatType() == MediaFormat.FORMAT_TYPE_DASH;
    }

    private static boolean isMime(MediaFormat format, String prefix) {
        String mime = format.getMimeType();
        return mime != null && mime.startsWith(prefix);
    }

    private static long parseLong(String value) {
        if (value == null) {
            return -1;
        }
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException ignored) {
            return -1;
        }
    }
}
