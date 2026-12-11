package com.rebelyell.gemini

import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Cleans up a Soniox transcript with Gemini Flash-Lite.
 *
 * The model only edits text: fillers, stutters and false starts go away,
 * spoken self-corrections resolve to the final intent, and punctuation is
 * fixed. Wording, language and meaning stay untouched.
 */
class GeminiCleanupClient(private val apiKey: String) {

    private val http = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .callTimeout(8, TimeUnit.SECONDS)
        .build()

    @Volatile
    private var call: Call? = null

    fun clean(text: String, onResult: (Result<String>) -> Unit) {
        val body = JSONObject().apply {
            put(
                "systemInstruction",
                JSONObject().put(
                    "parts",
                    arrayOf(JSONObject().put("text", PROMPT)),
                ),
            )
            put(
                "contents",
                arrayOf(
                    JSONObject().apply {
                        put("role", "user")
                        put(
                            "parts",
                            arrayOf(JSONObject().put("text", text)),
                        )
                    },
                ),
            )
            put(
                "generationConfig",
                JSONObject().apply {
                    put("temperature", 0)
                    put("maxOutputTokens", 2048)
                    put("responseMimeType", "text/plain")
                },
            )
        }

        val request = Request.Builder()
            .url(ENDPOINT)
            .header("x-goog-api-key", apiKey)
            .post(body.toString().toRequestBody(JSON))
            .build()

        val requestCall = http.newCall(request)
        call = requestCall
        val callback = object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                onResult(Result.failure(e))
            }

            override fun onResponse(call: Call, response: Response) {
                response.use {
                    val payload = it.body?.string().orEmpty()
                    if (!it.isSuccessful) {
                        val message = runCatching {
                            JSONObject(payload)
                                .optJSONObject("error")
                                ?.optString("message")
                        }.getOrNull()
                        onResult(
                            Result.failure(
                                IOException(
                                    message?.takeIf(String::isNotBlank)
                                        ?: "Gemini cleanup failed (${it.code})",
                                ),
                            ),
                        )
                        return
                    }
                    val cleaned = parseText(payload)
                    if (cleaned.isBlank()) {
                        onResult(Result.failure(IOException("Gemini returned no text")))
                    } else {
                        onResult(Result.success(cleaned))
                    }
                }
            }
        }
        try {
            requestCall.enqueue(callback)
        } catch (e: Exception) {
            onResult(Result.failure(e))
        }
    }

    fun cancel() {
        call?.cancel()
        call = null
    }

    private fun parseText(payload: String): String {
        val root = JSONObject(payload)
        val parts = root.optJSONArray("candidates")
            ?.optJSONObject(0)
            ?.optJSONObject("content")
            ?.optJSONArray("parts")
            ?: return ""
        return buildString {
            for (i in 0 until parts.length()) {
                append(parts.optJSONObject(i)?.optString("text").orEmpty())
            }
        }.trim()
    }

    private companion object {
        const val ENDPOINT =
            "https://generativelanguage.googleapis.com/v1beta/models/" +
                "gemini-3.5-flash-lite:generateContent"
        val JSON = "application/json; charset=utf-8".toMediaType()

        val PROMPT = """
            You clean up dictated text. Remove filler words, stutters and false
            starts. Resolve spoken self-corrections to the speaker's final intent.
            Fix punctuation, capitalization and spacing. Keep the speaker's
            language, wording, meaning and structure; do not add, remove or
            reorder content beyond that. Return only the cleaned text, with no
            quotes, explanation or markdown.
        """.trimIndent()
    }
}
