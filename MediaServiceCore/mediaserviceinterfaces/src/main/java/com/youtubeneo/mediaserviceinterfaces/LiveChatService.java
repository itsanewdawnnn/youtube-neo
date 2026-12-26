package com.youtubeneo.mediaserviceinterfaces;

import com.youtubeneo.mediaserviceinterfaces.data.ChatItem;
import io.reactivex.Observable;

public interface LiveChatService {
    Observable<ChatItem> openLiveChatObserve(String chatKey);
}
