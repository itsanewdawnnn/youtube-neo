package com.youtubeneo.app.common.exoplayer.controller;

import com.youtubeneo.app.common.app.models.data.Video;

public interface PlayerView {
    void setQualityInfo(String info);
    void setVideo(Video video);
}
