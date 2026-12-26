package com.youtubeneo.youtubeapi.browse.v2

import com.youtubeneo.mediaserviceinterfaces.data.MediaItem
import org.junit.Assert.assertNotNull

object BrowseTestHelper {
    fun checkMediaItem(mediaItem: MediaItem) {
        assertNotNull(mediaItem.title)
        assertNotNull(mediaItem.cardImageUrl)
        assertNotNull(mediaItem.videoId ?: mediaItem.playlistId)
    }

    fun checkGuideMediaItem(mediaItem: MediaItem) {
        assertNotNull(mediaItem.title)
        assertNotNull(mediaItem.channelId ?: mediaItem.reloadPageKey)
        assertNotNull(mediaItem.cardImageUrl)
        assertNotNull(mediaItem.backgroundImageUrl)
    }
}