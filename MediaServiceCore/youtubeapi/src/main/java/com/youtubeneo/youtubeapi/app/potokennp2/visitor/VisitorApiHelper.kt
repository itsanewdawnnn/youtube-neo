package com.youtubeneo.youtubeapi.app.potokennp2.visitor

import com.youtubeneo.youtubeapi.common.helpers.AppClient
import com.youtubeneo.youtubeapi.common.helpers.QueryBuilder

internal object VisitorApiHelper {
    fun getVisitorQuery(): String {
        return QueryBuilder(AppClient.WEB)
            .build()
    }
}