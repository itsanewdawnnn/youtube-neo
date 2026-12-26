package com.youtubeneo.youtubeapi.innertube.ytcfg

import com.youtubeneo.googlecommon.common.converters.regexp.RegExp

internal class YtCfgResult {
    @RegExp("ytcfg\\.set\\(\\s*(\\{[\\s\\S]*?\\})\\s*\\);")
    var ytCfg: String? = null
}