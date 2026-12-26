package com.youtubeneo.youtubeapi.videoinfo.V2;

import com.youtubeneo.youtubeapi.app.PoTokenGate;
import com.youtubeneo.youtubeapi.app.ReloadPlaybackGate;
import com.youtubeneo.youtubeapi.common.helpers.AppClient;
import com.youtubeneo.youtubeapi.common.helpers.QueryBuilder;

public class VideoInfoApiHelper {
    public static String getVideoInfoQuery(AppClient client, String videoId, String clickTrackingParams) {
        return createCheckedQuery(client, videoId, clickTrackingParams, client == AppClient.GEO);
    }

    /**
     * NOTE: enableGeoFix - Should use protobuf to bypass geo blocking.
     */
    private static String createCheckedQuery(AppClient client, String videoId, String clickTrackingParams, boolean enableGeoFix) {
        // Important: use only for the clients that don't support auth.
        // Otherwise, google suggestions and history won't work (visitor data bug)
        return new QueryBuilder(client)
                .setVideoId(videoId)
                .setClickTrackingParams(clickTrackingParams)
                .setPoToken(PoTokenGate.getPoToken(client, videoId))
                .setLivingRoomPoTokenId(PoTokenGate.getLivingRoomPoTokenId(client))
                .setVisitorData(PoTokenGate.getVisitorData(client))
                .setReloadPlaybackToken(ReloadPlaybackGate.getToken(videoId))
                .enableGeoFix(enableGeoFix) // may break other functionality
                .build();
    }
}
