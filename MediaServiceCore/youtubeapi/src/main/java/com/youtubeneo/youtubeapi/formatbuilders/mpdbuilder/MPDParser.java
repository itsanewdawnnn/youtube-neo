package com.youtubeneo.youtubeapi.formatbuilders.mpdbuilder;

import com.youtubeneo.mediaserviceinterfaces.data.MediaFormat;

import java.util.List;

public interface MPDParser {
    List<MediaFormat> parse();
}
