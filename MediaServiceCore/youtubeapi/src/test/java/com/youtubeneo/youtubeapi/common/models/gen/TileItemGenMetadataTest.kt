package com.youtubeneo.youtubeapi.common.models.gen

import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Regression tests for the modern (BrowseService2) TV tile metadata helpers.
 * [TileItemMetadataTest] covers the legacy V2 path; both delegate to TileMetadataParser.
 */
@RunWith(RobolectricTestRunner::class)
class TileItemGenMetadataTest {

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
        return Gson().fromJson(json, TileItem::class.java)
    }

    private fun genFixtureTile(file: String, predicate: (TileItem) -> Boolean): TileItem {
        val json = javaClass.classLoader!!.getResource(file)!!.readText()
        val root = Gson().fromJson(json, com.google.gson.JsonElement::class.java)
        val tiles = ArrayList<com.google.gson.JsonElement>()
        fun collect(element: com.google.gson.JsonElement) {
            if (element.isJsonObject) {
                val obj = element.asJsonObject
                obj.get("tileRenderer")?.takeIf { it.isJsonObject }?.let { tiles.add(it) }
                obj.entrySet().forEach { collect(it.value) }
            } else if (element.isJsonArray) {
                element.asJsonArray.forEach { collect(it) }
            }
        }
        collect(root)
        val match = tiles.map { Gson().fromJson(it, TileItem::class.java) }.firstOrNull(predicate)
        org.junit.Assert.assertTrue("No matching tile in $file", match != null)
        return match!!
    }

    @Test
    fun authorStatsAndDateAreSeparated() {
        val item = tile(listOf(
            listOf("StopGame"),
            listOf("52K views", "\u2022", "5 days ago")
        ))
        assertEquals("StopGame", item.getUserName())
        assertEquals("52K views", item.getViewCountText().toString())
        assertEquals("5 days ago", item.getPublishedTime())
    }

    @Test
    fun liveWatchingHasNoDate() {
        val item = tile(listOf(
            listOf("FastGoerTV"),
            listOf("31 watching")
        ))
        assertEquals("FastGoerTV", item.getUserName())
        assertEquals("31 watching", item.getViewCountText().toString())
        assertNull(item.getPublishedTime())
    }

    @Test
    fun statsLineFirstIsStillHandled() {
        val item = tile(listOf(
            listOf("17K views", "\u2022", "5 hours ago"),
            listOf("FastGoerTV")
        ))
        assertEquals("FastGoerTV", item.getUserName())
        assertEquals("17K views", item.getViewCountText().toString())
        assertEquals("5 hours ago", item.getPublishedTime())
    }

    @Test
    fun realSubscriptionFixturesParseOnGenPath() {
        val fastGoer = genFixtureTile("browse/tv/2026.02.21_subscriptions.json") {
            it.getUserName() == "FastGoerTV"
        }
        assertEquals("31 watching", fastGoer.getViewCountText().toString())
        assertNull(fastGoer.getPublishedTime())

        val fourth = genFixtureTile("browse/tv/2026.02.21_subscriptions.json") {
            it.getUserName() == "Четвертое Измерение"
        }
        assertEquals("17K views", fourth.getViewCountText().toString())
        assertEquals("5 hours ago", fourth.getPublishedTime())

        val streamed = genFixtureTile("browse/tv/2025.10.31_subscriptions.json") {
            it.getUserName() == "FastGoerTV" && it.getPublishedTime() != null
        }
        assertEquals("863 views", streamed.getViewCountText().toString())
        assertEquals("Streamed 1 day ago", streamed.getPublishedTime())
    }

    @Test
    fun itemWrapperTileMetadataUsesSharedParser() {
        val json = """
            {
              "tileRenderer": {
                "metadata": {
                  "tileMetadataRenderer": {
                    "lines": [
                      {"lineRenderer": {"items": [{"lineItemRenderer": {"text": {"simpleText": "StopGame"}}}]}},
                      {"lineRenderer": {"items": [
                        {"lineItemRenderer": {"text": {"simpleText": "52K views"}}},
                        {"lineItemRenderer": {"text": {"simpleText": "\u2022"}}},
                        {"lineItemRenderer": {"text": {"simpleText": "5 days ago"}}}
                      ]}}
                    ]
                  }
                }
              }
            }
        """.trimIndent()
        val wrapper = Gson().fromJson(json, ItemWrapper::class.java)
        assertEquals("StopGame", wrapper.getUserName())
        assertEquals("52K views", wrapper.getViewCountText().toString())
        assertEquals("5 days ago", wrapper.getPublishedTime())
    }

    @Test
    fun lockupSubTitleDropsNonBreakingSpaceParts() {
        val json = """
            {
              "lockupViewModel": {
                "metadata": {
                  "lockupMetadataViewModel": {
                    "title": {"simpleText": "Test video"},
                    "metadata": {
                      "contentMetadataViewModel": {
                        "metadataRows": [
                          {"metadataParts": [{"text": {"simpleText": "Universal Pictures"}}]},
                          {"metadataParts": [
                            {"text": {"simpleText": "47M"}},
                            {"text": {"simpleText": "\u00a0"}},
                            {"text": {"simpleText": "10d ago"}}
                          ]}
                        ]
                      }
                    }
                  }
                }
              }
            }
        """.trimIndent()
        val wrapper = Gson().fromJson(json, ItemWrapper::class.java)
        assertEquals("Universal Pictures \u2022 47M \u2022 10d ago", wrapper.getSubTitle().toString())
    }

    @Test
    fun realHomeAndSearchFixturesParseLocalisedStatsOnGenPath() {
        val rightw = genFixtureTile("browse/tv/2025.04.06_home.json") {
            it.getUserName() == "Rightw"
        }
        assertEquals("7,3\u00a0тыс. просмотров", rightw.getViewCountText().toString())
        assertEquals("1 день назад", rightw.getPublishedTime())

        val music = genFixtureTile("search/2023.12.2_search.json") {
            it.getUserName() == "Original Soundtrack"
        }
        assertEquals("Композиция \u2022 59\u00a0тыс. просмотров", music.getViewCountText().toString())
        assertNull(music.getPublishedTime())
    }
}
