package com.youtubeneo.youtubeapi.app.potoken

import android.util.Base64
import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.youtubeneo.googlecommon.common.helpers.RetrofitHelper

internal class Challenge {
    data class Result(val messageId: String?,
                      val interpreterJavascript: InterpreterJavascript?,
                      val interpreterHash: String?,
                      val program: String?,
                      val globalName: String?,
                      val clientExperimentsStateBlob: String?) {
        data class InterpreterJavascript(val privateDoNotAccessOrElseSafeScriptWrappedValue: String?)
    }
    data class Data(val messageId: String?,
                    val wrappedScript: List<String?>?,
                    val unknown1: String?,
                    val interpreterHash: String?,
                    val program: String?,
                    val globalName: String?,
                    val unknown2: String?,
                    val clientExperimentsStateBlob: String?)

    fun create(bgConfig: BotGuardConfig, interpreterHash: String? = null): Result? {
        val requestKey = bgConfig.requestKey
        val payload = listOfNotNull(requestKey, interpreterHash)
        val wrapper = bgConfig.api.createChallenge(Gson().toJson(payload))

        val result = RetrofitHelper.get(wrapper) ?: return null

        return parseChallengeData(result)
    }

    /**
     * Parses the challenge response from /att/get (Create endpoint). Older or malformed
     * responses return an empty Result instead of throwing, so callers can fail gracefully.
     */
    internal fun parseChallengeData(rawData: List<String?>): Result {
        var challengeData: Data? = null

        try {
            val scrambled = rawData.getOrNull(1)
            if (!scrambled.isNullOrEmpty()) {
                val descrambled = descramble(scrambled)
                val jsonElements = descrambled?.let { Gson().fromJson(it, JsonArray::class.java) }

                val wrappedScript = jsonElements?.takeIf { it.size() >= 6 }?.optStringList(1)
                if (jsonElements != null && wrappedScript != null && jsonElements.size() >= 6) {
                    challengeData = Data(
                        jsonElements.optString(0),
                        wrappedScript,
                        null,
                        jsonElements.optString(3),
                        jsonElements.optString(4),
                        jsonElements.optString(5),
                        null,
                        jsonElements.optString(7),
                    )
                }
            }
        } catch (e: Exception) {
            // Malformed or unsupported challenge data must not crash the app.
            challengeData = null
        }

        val privateDoNotAccessOrElseSafeScriptWrappedValue =
            challengeData?.wrappedScript?.firstNotNullOfOrNull { it }

        return Result(
            challengeData?.messageId,
            Result.InterpreterJavascript(privateDoNotAccessOrElseSafeScriptWrappedValue),
            challengeData?.interpreterHash,
            challengeData?.program,
            challengeData?.globalName,
            challengeData?.clientExperimentsStateBlob
        )
    }

    private fun JsonArray.optString(index: Int): String? {
        val element = optElement(index) ?: return null
        if (element.isJsonNull || !element.isJsonPrimitive) {
            return null
        }
        return try {
            element.asString
        } catch (e: Exception) {
            null
        }
    }

    private fun JsonArray.optStringList(index: Int): List<String?>? {
        val element = optElement(index) ?: return null
        if (!element.isJsonArray) {
            return null
        }
        return try {
            element.asJsonArray.map { item ->
                if (item == null || item.isJsonNull || !item.isJsonPrimitive) null
                else try { item.asString } catch (e: Exception) { null }
            }
        } catch (e: Exception) {
            null
        }
    }

    private fun JsonArray.optElement(index: Int): JsonElement? {
        return if (index in 0 until size()) get(index) else null
    }

    /**
     * Descrambles the given challenge data.
     */
    private fun descramble(scrambledChallenge: String): String? {
        val buffer = Base64.decode(scrambledChallenge, Base64.DEFAULT)

        if (buffer.isEmpty())
            return null

        return buffer.map { (it + 97).toByte() }.toByteArray().toString(Charsets.UTF_8)
    }
}
