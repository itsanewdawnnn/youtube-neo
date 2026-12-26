package com.youtubeneo.app.mobile.offline;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.LruCache;

import java.io.File;

/**
 * E-42: bounded bitmap cache for offline row thumbnails. Decoding from disk happens only on a
 * cache miss, so the 1-second progress refresh does not decode the same JPEG again.
 */
final class OfflineThumbCache {
    interface Decoder {
        Bitmap decode(File file);
    }

    private static final Decoder DEFAULT_DECODER = file -> {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inSampleSize = 2;
        return BitmapFactory.decodeFile(file.getAbsolutePath(), o);
    };

    private final LruCache<String, Bitmap> mCache;

    OfflineThumbCache() {
        this(12 * 1024 * 1024, DEFAULT_DECODER);
    }

    OfflineThumbCache(int maxBytes, Decoder decoder) {
        mCache = new LruCache<String, Bitmap>(maxBytes) {
            @Override
            protected int sizeOf(String key, Bitmap value) {
                return value != null ? value.getByteCount() : 0;
            }
        };
        mDecoder = decoder;
    }

    private final Decoder mDecoder;

    Bitmap get(String videoId, File thumbFile) {
        if (videoId == null) {
            return null;
        }
        Bitmap cached = mCache.get(videoId);
        if (cached != null) {
            return cached;
        }
        if (thumbFile == null || !thumbFile.exists()) {
            return null;
        }
        Bitmap decoded = mDecoder.decode(thumbFile);
        if (decoded != null) {
            mCache.put(videoId, decoded);
        }
        return decoded;
    }

    void remove(String videoId) {
        if (videoId != null) {
            mCache.remove(videoId);
        }
    }

    void clear() {
        mCache.evictAll();
    }
}
