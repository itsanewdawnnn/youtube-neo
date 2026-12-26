package com.youtubeneo.app.common.app.views;

import com.youtubeneo.app.common.app.models.playback.manager.PlayerManager;
import com.youtubeneo.app.common.app.models.playback.listener.PlayerEventListener;

public interface PlaybackView extends PlayerManager {
    void showProgressBar(boolean show);
}
