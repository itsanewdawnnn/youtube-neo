package com.youtubeneo.youtubeapi.videoinfo.V2;

import com.youtubeneo.googlecommon.common.converters.jsonpath.WithJsonPath;
import com.youtubeneo.youtubeapi.videoinfo.models.VideoInfo;
import com.youtubeneo.youtubeapi.videoinfo.models.VideoInfoHls;
import com.youtubeneo.youtubeapi.videoinfo.models.VideoInfoReel;

import retrofit2.Call;
import retrofit2.http.Body;
import retrofit2.http.Header;
import retrofit2.http.Headers;
import retrofit2.http.POST;

@WithJsonPath
public interface VideoInfoApi {
    @Headers("Content-Type: application/json")
    @POST("https://www.youtube.com/youtubei/v1/player")
    Call<VideoInfo> getVideoInfo(@Body String videoQuery, @Header("X-Goog-Visitor-Id") String visitorId, @Header("User-Agent") String userAgent,
                                 @Header("X-Youtube-Client-Name") String clientName, @Header("X-Youtube-Client-Version") String clientVersion);

    @Headers("Content-Type: application/json")
    @POST("https://youtubei.googleapis.com/youtubei/v1/reel/reel_item_watch")
    Call<VideoInfoReel> getVideoInfoReel(@Body String videoQuery, @Header("X-Goog-Visitor-Id") String visitorId, @Header("User-Agent") String userAgent,
                                 @Header("X-Youtube-Client-Name") String clientName, @Header("X-Youtube-Client-Version") String clientVersion);

    @Headers("Content-Type: application/json")
    @POST("https://www.youtube.com/youtubei/v1/player")
    Call<VideoInfoHls> getVideoInfoHls(@Body String videoQuery, @Header("X-Goog-Visitor-Id") String visitorId, @Header("User-Agent") String userAgent,
                                       @Header("X-Youtube-Client-Name") String clientName, @Header("X-Youtube-Client-Version") String clientVersion);
}
