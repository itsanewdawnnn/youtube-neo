package com.youtubeneo.youtubeapi.common.models.V2

import com.google.gson.Gson
import com.jayway.jsonpath.Configuration
import com.jayway.jsonpath.JsonPath
import com.youtubeneo.googlecommon.common.converters.jsonpath.typeadapter.JsonPathTypeAdapter
import com.jayway.jsonpath.spi.json.GsonJsonProvider
import com.jayway.jsonpath.spi.mapper.GsonMappingProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Regression tests for subscription/home/search TV tile metadata parsing (Known Issue #135).
 * Reference: NewPipeExtractor #1492 (metadata rows have variable order and count of parts).
 */
@RunWith(RobolectricTestRunner::class)
class TileItemMetadataTest {

    private fun parse(json: String): TileItem {
        val conf = Configuration.builder()
            .mappingProvider(GsonMappingProvider())
            .jsonProvider(GsonJsonProvider())
            .build()
        return JsonPathTypeAdapter<TileItem>(JsonPath.using(conf), TileItem::class.java)
            .read(json.byteInputStream())
    }

    private fun tile(lines: List<List<String>>): TileItem {
        val linesJson = lines.joinToString(",") { parts ->
            val items = parts.joinToString(",") { part ->
                """{"lineItemRenderer":{"text":{"simpleText":"$part"}}}"""
            }
            """{"lineRenderer":{"items":[$items]}}"""
        }
        val json = """
            {
              "style": "TILE_STYLE_YTLR_DEFAULT",
              "contentType": "TILE_CONTENT_TYPE_VIDEO",
              "onSelectCommand": {"watchEndpoint": {"videoId": "abc123"}},
              "metadata": {
                "tileMetadataRenderer": {
                  "title": {"simpleText": "Test video"},
                  "lines": [$linesJson]
                }
              }
            }
        """.trimIndent()
        return parse(json)
    }

    private fun fixtureTile(file: String, predicate: (TileItem) -> Boolean): TileItem {
        val json = javaClass.classLoader!!.getResource(file)!!.readText()
        val gson = Gson()
        val tiles = ArrayList<com.google.gson.JsonElement>()
        fun collect(element: com.google.gson.JsonElement) {
            if (element.isJsonObject) {
                val obj = element.asJsonObject
                val tile = obj.get("tileRenderer")
                if (tile != null && tile.isJsonObject) {
                    tiles.add(tile)
                }
                obj.entrySet().forEach { collect(it.value) }
            } else if (element.isJsonArray) {
                element.asJsonArray.forEach { collect(it) }
            }
        }
        collect(gson.fromJson(json, com.google.gson.JsonElement::class.java))
        val items = tiles.map { parse(gson.toJson(it)) }
        val match = items.firstOrNull(predicate)
        assertTrue("No matching tile in $file", match != null)
        return match!!
    }

    @Test
    fun authorAndStatsAreSeparated() {
        val item = tile(listOf(
            listOf("StopGame"),
            listOf("129K views", "\u2022", "10 days ago")
        ))
        assertEquals("StopGame", item.userName)
        assertEquals("129K views", item.viewCountText.toString())
        assertEquals("10 days ago", item.publishedTime)
    }

    @Test
    fun liveWatchingKeepsCountAndNoDate() {
        val item = tile(listOf(
            listOf("FastGoerTV"),
            listOf("31 watching")
        ))
        assertEquals("FastGoerTV", item.userName)
        assertEquals("31 watching", item.viewCountText.toString())
        assertNull(item.publishedTime)
    }

    @Test
    fun reversedViewsAndDateOrderIsClassifiedByContent() {
        val item = tile(listOf(
            listOf("SpecterChannel"),
            listOf("2 days ago", "\u2022", "87K views")
        ))
        assertEquals("SpecterChannel", item.userName)
        assertEquals("87K views", item.viewCountText.toString())
        assertEquals("2 days ago", item.publishedTime)
    }

    @Test
    fun statsLineFirstStillFindsAuthor() {
        val item = tile(listOf(
            listOf("17K views", "\u2022", "5 hours ago"),
            listOf("FastGoerTV")
        ))
        assertEquals("FastGoerTV", item.userName)
        assertEquals("17K views", item.viewCountText.toString())
        assertEquals("5 hours ago", item.publishedTime)
    }

    @Test
    fun localisedStatsFallBackToPositionalOrder() {
        val item = tile(listOf(
            listOf("Kanal Lokal"),
            listOf("493 rb ditonton", "\u2022", "2 hari yang lalu")
        ))
        assertEquals("Kanal Lokal", item.userName)
        assertEquals("493 rb ditonton", item.viewCountText.toString())
        assertEquals("2 hari yang lalu", item.publishedTime)
    }

    @Test
    fun channelTileKeepsHandleAndBothCounts() {
        val item = tile(listOf(
            listOf("@captainjackofficial"),
            listOf("147K subscribers", "\u2022", "55 videos")
        ))
        assertEquals("@captainjackofficial", item.userName)
        assertEquals("147K subscribers \u2022 55 videos", item.viewCountText.toString())
        assertNull(item.publishedTime)
    }

    @Test
    fun singleStatsLineHasNoAuthor() {
        val item = tile(listOf(
            listOf("17K views", "\u2022", "5 hours ago")
        ))
        assertNull(item.userName)
        assertEquals("17K views", item.viewCountText.toString())
        assertEquals("5 hours ago", item.publishedTime)
    }

    @Test
    fun countContainingYearLikeNumberStaysCount() {
        val item = tile(listOf(
            listOf("News Channel"),
            listOf("2024 watching")
        ))
        assertEquals("News Channel", item.userName)
        assertEquals("2024 watching", item.viewCountText.toString())
        assertNull(item.publishedTime)
    }

    @Test
    fun russianTypeLabelAndViewsStayTogether() {
        val item = tile(listOf(
            listOf("Original Soundtrack"),
            listOf("Композиция", "\u2022", "59\u00a0тыс. просмотров")
        ))
        assertEquals("Original Soundtrack", item.userName)
        assertEquals("Композиция \u2022 59\u00a0тыс. просмотров", item.viewCountText.toString())
        assertNull(item.publishedTime)
    }

    @Test
    fun russianViewsAndRelativeDateAreSeparated() {
        val item = tile(listOf(
            listOf("Rightw"),
            listOf("7,3\u00a0тыс. просмотров", "\u2022", "1 день назад")
        ))
        assertEquals("Rightw", item.userName)
        assertEquals("7,3\u00a0тыс. просмотров", item.viewCountText.toString())
        assertEquals("1 день назад", item.publishedTime)
    }

    @Test
    fun russianLiveViewersStaysInCount() {
        val item = tile(listOf(
            listOf("Meghan Yeah"),
            listOf("Зрителей: 133")
        ))
        assertEquals("Meghan Yeah", item.userName)
        assertEquals("Зрителей: 133", item.viewCountText.toString())
        assertNull(item.publishedTime)
    }

    @Test
    fun russianUpdatedTodayIsDate() {
        val item = tile(listOf(
            listOf("Bethesda Softworks"),
            listOf("Обновлено сегодня")
        ))
        assertEquals("Bethesda Softworks", item.userName)
        assertNull(item.viewCountText)
        assertEquals("Обновлено сегодня", item.publishedTime)
    }

    @Test
    fun streamedPrefixIsDate() {
        val item = tile(listOf(
            listOf("FastGoerTV"),
            listOf("863 views", "\u2022", "Streamed 1 day ago")
        ))
        assertEquals("FastGoerTV", item.userName)
        assertEquals("863 views", item.viewCountText.toString())
        assertEquals("Streamed 1 day ago", item.publishedTime)
    }

    @Test
    fun spanishViewsAndDateAreSeparated() {
        val item = tile(listOf(
            listOf("Canal"),
            listOf("1,2 M de visualizaciones", "\u2022", "hace 2 días")
        ))
        assertEquals("Canal", item.userName)
        assertEquals("1,2 M de visualizaciones", item.viewCountText.toString())
        assertEquals("hace 2 días", item.publishedTime)
    }

    @Test
    fun authorOnlySingleLineHasNoStats() {
        val item = tile(listOf(listOf("Odds AnD EnDs")))
        assertEquals("Odds AnD EnDs", item.userName)
        assertNull(item.viewCountText)
        assertNull(item.publishedTime)
    }

    @Test
    fun emptySecondLineKeepsAuthor() {
        val item = tile(listOf(listOf("Shirrako"), emptyList()))
        assertEquals("Shirrako", item.userName)
        assertNull(item.viewCountText)
        assertNull(item.publishedTime)
    }

    @Test
    fun emptyLinesReturnNulls() {
        val item = tile(emptyList())
        assertNull(item.userName)
        assertNull(item.viewCountText)
        assertNull(item.publishedTime)
    }

    @Test
    fun middleDotSeparatorIsHandled() {
        val item = tile(listOf(
            listOf("Channel"),
            listOf("1K views", "\u00b7", "2 days ago")
        ))
        assertEquals("Channel", item.userName)
        assertEquals("1K views", item.viewCountText.toString())
        assertEquals("2 days ago", item.publishedTime)
    }

    @Test
    fun localisedStatsLineFirstIsRecognised() {
        val item = tile(listOf(
            listOf("31 menonton"),
            listOf("Kanal Lokal")
        ))
        assertEquals("Kanal Lokal", item.userName)
        assertEquals("31 menonton", item.viewCountText.toString())
        assertNull(item.publishedTime)
    }

    @Test
    fun singleLocalisedDateLineIsNotAuthor() {
        val item = tile(listOf(listOf("2 hari yang lalu")))
        assertNull(item.userName)
        assertNull(item.viewCountText)
        assertEquals("2 hari yang lalu", item.publishedTime)
    }

    @Test
    fun whitespaceAroundAuthorIsTrimmed() {
        val item = tile(listOf(
            listOf("  Kanal Lokal  "),
            listOf("17K views", "\u2022", "5 hours ago")
        ))
        assertEquals("Kanal Lokal", item.userName)
    }

    @Test
    fun realSubscriptionFixturesParseAuthorStatsAndDate() {
        val fastGoer = fixtureTile("browse/tv/2026.02.21_subscriptions.json") {
            it.userName == "FastGoerTV"
        }
        assertEquals("31 watching", fastGoer.viewCountText.toString())
        assertNull(fastGoer.publishedTime)

        val fourth = fixtureTile("browse/tv/2026.02.21_subscriptions.json") {
            it.userName == "Четвертое Измерение"
        }
        assertEquals("17K views", fourth.viewCountText.toString())
        assertEquals("5 hours ago", fourth.publishedTime)

        val streamed = fixtureTile("browse/tv/2025.10.31_subscriptions.json") {
            it.userName == "FastGoerTV" && it.publishedTime != null
        }
        assertEquals("863 views", streamed.viewCountText.toString())
        assertEquals("Streamed 1 day ago", streamed.publishedTime)
    }

    @Test
    fun realHomeEuropeanFixturesParseLocalisedStats() {
        val rightw = fixtureTile("browse/tv/2025.04.06_home.json") {
            it.userName == "Rightw"
        }
        assertEquals("7,3\u00a0тыс. просмотров", rightw.viewCountText.toString())
        assertEquals("1 день назад", rightw.publishedTime)

        val live = fixtureTile("browse/tv/2025.04.06_home.json") {
            it.userName == "Meghan Yeah"
        }
        assertEquals("Зрителей: 133", live.viewCountText.toString())
        assertNull(live.publishedTime)
    }

    @Test
    fun realSearchFixtureKeepsTypeLabelWithViews() {
        val music = fixtureTile("search/2023.12.2_search.json") {
            it.userName == "Original Soundtrack"
        }
        assertEquals("Композиция \u2022 59\u00a0тыс. просмотров", music.viewCountText.toString())
        assertNull(music.publishedTime)

        val updated = fixtureTile("search/2023.12.2_search.json") {
            it.userName == "Bethesda Softworks"
        }
        assertEquals("Обновлено сегодня", updated.publishedTime)
    }
}
