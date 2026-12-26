package com.youtubeneo.googlecommon.common.models.auth;

import com.youtubeneo.googlecommon.common.converters.jsonpath.JsonPath;

public class ErrorResponse {
    @JsonPath("$.error")
    private String mError;

    @JsonPath("$.error_description")
    private String mErrorDescription;

    public String getError() {
        return mError;
    }

    public String getErrorDescription() {
        return mErrorDescription;
    }

    public void setError(String error) {
        mError = error;
    }
}
