package com.youtubeneo.googlecommon.common.constants

import com.youtubeneo.googlecommon.common.constants.data.ConstantsResult
import com.youtubeneo.youtubeapi.BuildConfig

internal object ConstantsService {
    @JvmStatic
    val constants: ConstantsResult by lazy {
        ConstantsResult(
            clientId = BuildConfig.NEO_OAUTH_CLIENT_ID,
            clientSecret = BuildConfig.NEO_OAUTH_CLIENT_SECRET,
            youtubeDataApiKey = BuildConfig.NEO_YOUTUBE_DATA_API_KEY
        )
    }
}
