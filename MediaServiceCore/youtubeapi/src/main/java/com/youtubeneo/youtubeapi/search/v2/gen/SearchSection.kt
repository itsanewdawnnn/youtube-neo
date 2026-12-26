package com.youtubeneo.youtubeapi.search.v2.gen

import com.youtubeneo.youtubeapi.common.models.gen.ItemWrapper

internal data class SearchSection(
    val title: String?,
    val nextPageKey: String?,
    val itemWrappers: List<ItemWrapper?>?
)