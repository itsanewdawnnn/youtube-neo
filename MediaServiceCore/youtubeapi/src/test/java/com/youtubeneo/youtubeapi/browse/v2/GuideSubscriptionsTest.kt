package com.youtubeneo.youtubeapi.browse.v2

import com.google.gson.Gson
import com.youtubeneo.mediaserviceinterfaces.data.MediaGroup
import com.youtubeneo.youtubeapi.browse.v2.gen.GuideResult
import com.youtubeneo.youtubeapi.common.models.impl.mediagroup.GuideMediaGroup
import com.youtubeneo.youtubeapi.common.models.impl.mediagroup.MediaGroupOptions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Fixture test for the "All subscriptions" data source: the web guide response maps to rows
 * that all carry a real channel id, a name and an avatar (the TV tabs endpoint only carries
 * reload tokens and used to drop every row).
 */
@RunWith(RobolectricTestRunner::class)
class GuideSubscriptionsTest {

    @Test
    fun guideGroupMapsChannelsWithIdNameAndAvatar() {
        val json = javaClass.classLoader!!
            .getResource("browse/chrome/2023.02.23_channels(guide).json")!!
            .readText()
        val result = Gson().fromJson(json, GuideResult::class.java)
        val group = GuideMediaGroup(result,
            MediaGroupOptions.create(MediaGroup.TYPE_CHANNEL_UPLOADS))
        val items = group.mediaItems!!.filterNotNull()

        // Direct entries + collapsible (all) subscriptions are both present.
        assertTrue("Expected a large channel list, got ${items.size}", items.size > 500)
        assertTrue("Every row needs a channel id",
            items.all { !it.channelId.isNullOrEmpty() })
        assertTrue("Channel ids must be channel browse ids, not guide feature ids",
            items.all { it.channelId!!.startsWith("UC") })
        assertTrue("Every row needs a title",
            items.none { it.title.isNullOrEmpty() })
        assertTrue("Every row needs an avatar url",
            items.none { it.cardImageUrl.isNullOrEmpty() })
        assertTrue("Feature entries (Home, Shorts, ...) are excluded",
            items.none { it.channelId == "FEwhat_to_watch" || it.channelId == "FEshorts" })

        // The same channel can show up as a recent entry and in the full list; the phone list
        // policy de-duplicates by id, so unique ids must still cover the full list.
        val unique = items.mapNotNull { it.channelId }.toSet()
        assertTrue("Expected over 500 distinct channels, got ${unique.size}", unique.size > 500)

        val first = items.first()
        assertNotNull(first.title)
        assertFalse(first.title.isNullOrEmpty())
        assertFalse(first.cardImageUrl.isNullOrEmpty())
        assertEquals(first.channelId, items.first().channelId)
    }
}
