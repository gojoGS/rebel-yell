package com.rebelyell.soniox

import android.os.Handler
import android.os.Looper
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString.Companion.toByteString
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Minimal Soniox real-time STT client.
 *
 * Protocol: https://docs.soniox.com/api-reference/stt/websocket-api
 * - auth in the Authorization header
 * - first text frame is the JSON config
 * - binary frames are raw PCM s16le
 * - empty text frame ends the stream
 */
class SonioxRealtimeClient(
    private val apiKey: String,
    private val languages: List<String>,
    private val terms: List<String>,
    private val listener: Listener,
) {
    interface Listener {
        fun onOpen()
        fun onPartial(text: String)
        fun onFinished(text: String)
        fun onError(message: String)
    }

    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .build()

    private val handler = Handler(Looper.getMainLooper())
    private val lock = Any()
    private val finalText = StringBuilder()
    private var socket: WebSocket? = null
    private var opened = false
    private var finishing = false
    private var delivered = false

    val isOpen: Boolean
        get() = synchronized(lock) { opened && socket != null }

    fun connect() {
        val request = Request.Builder()
            .url(ENDPOINT)
            .header("Authorization", "Bearer $apiKey")
            .build()
        socket = http.newWebSocket(request, SocketListener())
    }

    fun sendAudio(data: ByteArray, offset: Int, length: Int) {
        if (length <= 0) return
        synchronized(lock) {
            socket?.send(data.toByteString(offset, length))
        }
    }

    /** Ask Soniox to finalize pending tokens, then end the stream. */
    fun finish() {
        synchronized(lock) {
            if (finishing) return
            finishing = true
            socket?.send("{\"type\":\"finalize\"}")
        }
        // The empty text frame is what actually ends the stream. Give the
        // finalize request a moment to flush pending tokens first.
        handler.postDelayed({
            synchronized(lock) { socket?.send("") }
        }, 300)
    }

    fun cancel() {
        synchronized(lock) {
            delivered = true
            socket?.cancel()
            socket = null
            opened = false
        }
    }

    /** Best-effort text received so far, for timeout fallbacks. */
    fun snapshot(): String = synchronized(lock) { finalText.toString() }

    private inner class SocketListener : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            synchronized(lock) {
                socket = webSocket
                opened = true
            }
            webSocket.send(buildConfig().toString())
            listener.onOpen()
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            try {
                val message = JSONObject(text)
                if (message.has("error_code")) {
                    fail(
                        message.optString("error_message").ifBlank {
                            "Soniox error ${message.optInt("error_code")}"
                        },
                    )
                    return
                }

                val nonFinal = StringBuilder()
                val tokens = message.optJSONArray("tokens")
                if (tokens != null) {
                    for (i in 0 until tokens.length()) {
                        val token = tokens.optJSONObject(i) ?: continue
                        val piece = token.optString("text")
                        // <end>, <fin> and friends are control tokens, not text.
                        if (piece.startsWith("<") && piece.endsWith(">")) continue
                        if (token.optBoolean("is_final", false)) {
                            finalText.append(piece)
                        } else {
                            nonFinal.append(piece)
                        }
                    }
                }
                listener.onPartial(finalText.toString() + nonFinal)

                if (message.optBoolean("finished", false)) {
                    deliverFinished()
                }
            } catch (e: Exception) {
                fail("Could not read Soniox response: ${e.message}")
            }
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            webSocket.close(1000, null)
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
            synchronized(lock) {
                socket = null
                opened = false
            }
            if (!delivered) {
                deliverFinished()
            }
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            synchronized(lock) {
                socket = null
                opened = false
            }
            if (!delivered) {
                fail(t.message ?: "Soniox connection failed")
            }
        }
    }

    private fun buildConfig(): JSONObject = JSONObject().apply {
        put("model", MODEL)
        put("audio_format", "pcm_s16le")
        put("sample_rate", SAMPLE_RATE)
        put("num_channels", 1)
        put("client_reference_id", "rebel-yell-android")
        val hints = languages.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (hints.isNotEmpty()) {
            // Hints only bias recognition; Soniox still detects other languages
            // and handles mixed-language speech in the same session.
            put("language_hints", JSONArray(hints))
        }
        // Dictation, not a voice agent: a pause is the user thinking, not the end
        // of a turn. Endpointing finalizes segments early and produces the
        // sentence breaks that sound wrong in a dictation, so it stays off. The
        // session ends with finalize() when the user taps stop.
        put("enable_endpoint_detection", false)
        if (terms.isNotEmpty()) {
            put(
                "context",
                JSONObject().put("terms", JSONArray(terms.take(200))),
            )
        }
    }

    private fun deliverFinished() {
        synchronized(lock) {
            if (delivered) return
            delivered = true
            socket = null
            opened = false
        }
        listener.onFinished(finalText.toString())
    }

    private fun fail(message: String) {
        synchronized(lock) {
            if (delivered) return
            delivered = true
            socket = null
            opened = false
        }
        listener.onError(message)
    }

    private companion object {
        const val ENDPOINT = "wss://stt-rt.soniox.com/transcribe-websocket"
        const val MODEL = "stt-rt-v6"
        const val SAMPLE_RATE = 16_000
    }
}
