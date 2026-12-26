package com.youtubeneo.app.mobile.offline;

import java.util.List;

/**
 * E-42: list state signature for the offline screen. The 1-second progress timer only rebinds
 * the RecyclerView when this signature changes.
 */
final class OfflineListState {
    interface BytesOnDisk {
        long bytes(String videoId);
    }

    private OfflineListState() {}

    static String signature(List<SavedVideo> items, long used, BytesOnDisk bytesOnDisk) {
        StringBuilder signature = new StringBuilder().append(used);
        if (items != null) {
            for (SavedVideo v : items) {
                signature.append('|').append(v.videoId).append(':').append(v.state)
                        .append(':').append(v.totalBytes).append(':').append(v.title)
                        .append(':').append(v.qualityLabel).append(':').append(v.durationSec)
                        .append(':').append(v.reason);
                if (SavedVideo.DOWNLOADING.equals(v.state)) {
                    signature.append(':').append(bytesOnDisk != null ? bytesOnDisk.bytes(v.videoId) : 0);
                }
            }
        }
        return signature.toString();
    }
}
