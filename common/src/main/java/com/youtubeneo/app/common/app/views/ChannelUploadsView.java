package com.youtubeneo.app.common.app.views;

import com.youtubeneo.app.common.app.models.data.VideoGroup;

public interface ChannelUploadsView {
    void update(VideoGroup videoGroup);
    void showProgressBar(boolean show);
    void clear();
}
