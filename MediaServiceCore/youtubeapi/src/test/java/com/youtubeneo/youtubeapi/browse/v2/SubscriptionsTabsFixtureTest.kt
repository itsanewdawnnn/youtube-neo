package com.youtubeneo.youtubeapi.browse.v2

import com.google.gson.Gson
import com.youtubeneo.mediaserviceinterfaces.data.MediaGroup
import com.youtubeneo.youtubeapi.browse.v2.gen.BrowseResultTV
import com.youtubeneo.youtubeapi.browse.v2.gen.extractChannelIdFromParams
import com.youtubeneo.youtubeapi.browse.v2.gen.getChannelId
import com.youtubeneo.youtubeapi.browse.v2.gen.getTabs
import com.youtubeneo.youtubeapi.common.models.impl.mediagroup.ChannelListMediaGroup
import com.youtubeneo.youtubeapi.common.models.impl.mediagroup.MediaGroupOptions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Fixture test for the primary "All subscriptions" data source: the TV subscriptions tabs
 * response carries one tab per subscribed channel. The channel id lives inside the encoded
 * browse params (browseId is always FEsubscriptions), so every row must decode to a real UC id.
 */
@RunWith(RobolectricTestRunner::class)
class SubscriptionsTabsFixtureTest {

    @Test
    fun tvSubscriptionsTabsMapToClickableChannels() {
        val json = javaClass.classLoader!!
            .getResource("browse/tv/2026.02.21_subscriptions.json")!!
            .readText()
        val result = Gson().fromJson(json, BrowseResultTV::class.java)
        val tabs = result.getTabs()!!
        val group = ChannelListMediaGroup(tabs,
            MediaGroupOptions.create(MediaGroup.TYPE_CHANNEL_UPLOADS))
        val items = group.mediaItems!!.filterNotNull()

        // "All" tab is skipped; every other tab becomes one channel row.
        assertTrue("Expected a large channel list, got ${items.size}", items.size > 500)
        assertTrue("Every row needs a decoded UC channel id",
            items.all { it.channelId?.matches(Regex("UC[A-Za-z0-9_-]{22}")) == true })
        assertTrue("No FEsubscriptions pseudo id", items.none { it.channelId == "FEsubscriptions" })
        assertTrue("Every row needs a title", items.none { it.title.isNullOrEmpty() })
        assertTrue("Most rows need an avatar",
            items.count { !it.cardImageUrl.isNullOrEmpty() } > items.size - 20)
        val fakeGoer = items.first { it.title == "FastGoerTV" }
        assertEquals("UCYrxIIlUsH2xrWiQowOFqHw", fakeGoer.channelId)
        assertTrue("Rows keep the reload key needed for uploads",
            !fakeGoer.reloadPageKey.isNullOrEmpty())
    }

    @Test
    fun extractChannelIdHandlesEncodedAndPlainParams() {
        assertEquals("UCYrxIIlUsH2xrWiQowOFqHw",
            extractChannelIdFromParams("igMaChhVQ1lyeElJbFVzSDJ4cldpUW93T0ZxSHc%3D"))
        assertNull(extractChannelIdFromParams(""))
        assertNull(extractChannelIdFromParams("not-base64!!"))
    }
}
