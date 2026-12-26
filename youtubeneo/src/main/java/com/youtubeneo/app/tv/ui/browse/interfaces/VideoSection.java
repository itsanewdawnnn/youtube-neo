package com.youtubeneo.app.tv.ui.browse.interfaces;

import com.youtubeneo.app.common.app.models.data.Video;
import com.youtubeneo.app.common.app.models.data.VideoGroup;

public interface VideoSection extends Section {
    void update(VideoGroup group);
    int getPosition();
    void setPosition(int index);
    void selectItem(Video item);
}
