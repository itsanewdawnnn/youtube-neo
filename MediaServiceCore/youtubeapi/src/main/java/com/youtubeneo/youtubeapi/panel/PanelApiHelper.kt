package com.youtubeneo.youtubeapi.panel

import com.youtubeneo.youtubeapi.common.helpers.AppClient
import com.youtubeneo.youtubeapi.common.helpers.QueryBuilder

internal object PanelApiHelper {
    fun getPanelQuery(panelId: String, params: String): String {
        return QueryBuilder(AppClient.TV)
            .setPanelId(panelId)
            .setParams(params)
            .build()
    }
}