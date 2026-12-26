package com.youtubeneo.youtubeapi.actions.models;

import com.youtubeneo.googlecommon.common.converters.jsonpath.JsonPath;

public class ActionResult {
    /**
     * Serves as result health checking
     */
    @JsonPath("$.responseContext.serviceTrackingParams[0].service")
    private String mTrackingParams;

    /**
     * Serves as result health checking
     */
    @JsonPath("$.responseContext.visitorData")
    private String mVisitorData;
}
