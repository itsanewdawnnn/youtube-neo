package com.youtubeneo.app.common.misc;

import com.youtubeneo.app.common.app.models.data.Video;
import com.youtubeneo.app.common.app.models.data.VideoGroup;

public interface BrowseProcessor {
    interface OnItemReady {
        void onItemReady(Video video);
    }
    void process(VideoGroup videoGroup);
    void dispose();
}
