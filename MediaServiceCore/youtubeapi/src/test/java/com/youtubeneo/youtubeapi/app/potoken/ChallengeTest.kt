package com.youtubeneo.youtubeapi.app.potoken

import android.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class ChallengeTest {
    private fun scramble(json: String): String {
        val bytes = json.toByteArray(Charsets.UTF_8)
        val scrambled = ByteArray(bytes.size) { i -> (bytes[i].toInt() - 97).toByte() }
        return Base64.encodeToString(scrambled, Base64.DEFAULT)
    }

    private fun parse(vararg raw: String?): Challenge.Result {
        return Challenge().parseChallengeData(raw.toList())
    }

    @Test
    fun validChallengeParsesAllFields() {
        val json = """["mid",["script-1",null,null],null,"ihash","prog","gname",null,"blob"]"""
        val result = parse("x", scramble(json))

        assertEquals("mid", result.messageId)
        assertEquals("script-1", result.interpreterJavascript?.privateDoNotAccessOrElseSafeScriptWrappedValue)
        assertEquals("ihash", result.interpreterHash)
        assertEquals("prog", result.program)
        assertEquals("gname", result.globalName)
        assertEquals("blob", result.clientExperimentsStateBlob)
    }

    @Test
    fun olderChallengeWithoutTrailingFieldsStillParses() {
        val json = """["mid",["script"],null,"ihash","prog","gname"]"""
        val result = parse("x", scramble(json))

        assertEquals("mid", result.messageId)
        assertEquals("prog", result.program)
        assertNull(result.clientExperimentsStateBlob)
    }

    @Test
    fun malformedResponsesReturnEmptyResultWithoutCrash() {
        val cases = listOf(
            listOf<String?>(),
            listOf("only-one"),
            listOf("x", null),
            listOf("x", ""),
            listOf("x", "%%% not base64 %%%"),
            listOf("x", Base64.encodeToString("not json".toByteArray(), Base64.DEFAULT)),
            listOf("x", scramble("{\"not\":\"array\"}")),
            listOf("x", scramble("[1,2,3]")),
            listOf("x", scramble("[\"mid\",\"not-array\",null,\"h\",\"p\",\"g\",null,\"b\"]"))
        )

        for (raw in cases) {
            val result = Challenge().parseChallengeData(raw)
            assertNull("messageId for $raw", result.messageId)
            assertNull("script for $raw", result.interpreterJavascript?.privateDoNotAccessOrElseSafeScriptWrappedValue)
            assertNull("program for $raw", result.program)
            assertNull("blob for $raw", result.clientExperimentsStateBlob)
        }
    }

    @Test
    fun badOptionalElementDoesNotDiscardTheRest() {
        val json = """["mid",["script"],null,"ihash","prog","gname",null,{"bad":"blob"}]"""
        val result = parse("x", scramble(json))

        assertEquals("mid", result.messageId)
        assertEquals("prog", result.program)
        assertNull(result.clientExperimentsStateBlob)
    }
}
