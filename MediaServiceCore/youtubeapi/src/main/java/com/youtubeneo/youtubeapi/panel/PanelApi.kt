package com.youtubeneo.youtubeapi.panel

import com.youtubeneo.googlecommon.common.converters.gson.WithGson
import com.youtubeneo.googlecommon.common.helpers.DefaultHeaders
import com.youtubeneo.youtubeapi.panel.gen.PanelResult
import retrofit2.Call
import retrofit2.http.Body
import retrofit2.http.Headers
import retrofit2.http.POST

@WithGson
internal interface PanelApi {
    @Headers(
        "Content-Type: application/json",
        "User-Agent: " + DefaultHeaders.USER_AGENT_TV,
        "Referer: https://www.youtube.com/tv"
    )
    @POST("https://www.youtube.com/youtubei/v1/get_panel")
    fun getPanel(@Body panelQuery: String): Call<PanelResult?>
}