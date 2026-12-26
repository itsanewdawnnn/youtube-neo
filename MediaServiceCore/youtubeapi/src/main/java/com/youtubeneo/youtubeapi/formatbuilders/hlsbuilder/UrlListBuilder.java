package com.youtubeneo.youtubeapi.formatbuilders.hlsbuilder;

import com.youtubeneo.mediaserviceinterfaces.data.MediaFormat;

import java.util.List;

public interface UrlListBuilder {
    void append(MediaFormat mediaItem);
    boolean isEmpty();
    List<String> buildUriList();
}
