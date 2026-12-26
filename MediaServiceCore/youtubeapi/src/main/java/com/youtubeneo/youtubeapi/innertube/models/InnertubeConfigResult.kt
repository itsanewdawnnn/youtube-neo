package com.youtubeneo.youtubeapi.innertube.models

import com.youtubeneo.youtubeapi.common.models.gen.ResponseContext

internal data class InnertubeConfigResult(
    val responseContext: ResponseContext?,
    val configData: String?
)
