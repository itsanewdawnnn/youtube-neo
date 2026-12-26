package com.youtubeneo.googlecommon.common.constants

import org.junit.Assert
import org.junit.Test

class ConstantsServiceTest {
    @Test
    fun testThatConstantsNotEmpty() {
        val constants = ConstantsService.constants

        Assert.assertNotNull("Has clientId", constants.clientId)
        Assert.assertNotNull("Has clientSecret", constants.clientSecret)
        Assert.assertNotNull("Has youtubeDataApiKey", constants.youtubeDataApiKey)
    }
}
