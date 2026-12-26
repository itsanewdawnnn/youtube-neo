package com.youtubeneo.youtubeapi.lounge.models.bind;

import com.youtubeneo.googlecommon.common.converters.regexp.RegExp;

public class ScreenId {
    @RegExp(".*")
    private String mScreenId;

    public String getScreenId() {
        return mScreenId;
    }
}
