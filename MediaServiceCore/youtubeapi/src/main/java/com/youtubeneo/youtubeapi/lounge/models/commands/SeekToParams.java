package com.youtubeneo.youtubeapi.lounge.models.commands;

import com.youtubeneo.googlecommon.common.converters.jsonpath.JsonPath;

public class SeekToParams {
    @JsonPath("$.newTime")
    private String mNewTimeSec;

    public String getNewTimeSec() {
        return mNewTimeSec;
    }
}
