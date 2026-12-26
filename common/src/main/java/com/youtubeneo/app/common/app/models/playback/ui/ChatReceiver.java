package com.youtubeneo.app.common.app.models.playback.ui;

import com.youtubeneo.mediaserviceinterfaces.data.ChatItem;

public interface ChatReceiver {
    interface Callback {
        void onChatItem(ChatItem chatItem);
    }
    void addChatItem(ChatItem chatItem);
    void setCallback(Callback callback);
}
