package com.youtubeneo.app.common.app.models.playback.listener;

import com.youtubeneo.mediaserviceinterfaces.data.MediaItemMetadata;
import com.youtubeneo.app.common.app.models.data.Video;
import com.youtubeneo.app.common.app.models.playback.manager.PlayerManager;
import com.youtubeneo.app.common.misc.TickleManager.TickleListener;

public interface PlayerEventListener extends PlayerUiEventListener, PlayerEngineEventListener, ViewEventListener, TickleListener {
    void onNewVideo(Video item);
    void onMetadata(MediaItemMetadata metadata);
    /**
     * Called after creation of {@link PlayerManager}
     */
    void onInit();
    void onFinish();
}
