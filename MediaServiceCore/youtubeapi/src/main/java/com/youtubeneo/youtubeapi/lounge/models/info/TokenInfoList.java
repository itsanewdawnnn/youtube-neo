package com.youtubeneo.youtubeapi.lounge.models.info;

import com.youtubeneo.googlecommon.common.converters.jsonpath.JsonPath;

import java.util.List;

public class TokenInfoList {
    @JsonPath("$.screens[*]")
    private List<TokenInfo> mTokenInfos;

    public List<TokenInfo> getTokenInfos() {
        return mTokenInfos;
    }
}
