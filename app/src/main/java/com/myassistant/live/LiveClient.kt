package com.myassistant.live

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** Where the live connection goes: the owner's server (which holds the keys) or Google directly with the phone's own key. */
sealed class LiveRoute {
    class Server(val baseUrl: String, val token: String) : LiveRoute()
    class Direct(val apiKey: String) : LiveRoute()
}

/** One WebSocket to the Gemini Live API. Messages in both directions are JSON. */
class LiveClient(private val route: LiveRoute, private val listener: Listener) {
    interface Listener {
        fun onOpen()
        fun onMessage(message: JSONObject)
        /** [code] is the WebSocket close code, or 0 when the connection broke without one. */
        fun onClosed(code: Int, reason: String)
    }

    companion object {
        private const val GOOGLE =
            "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent"

        private val http = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS) // a live call has long quiet moments
            .pingInterval(20, TimeUnit.SECONDS)
            .build()

        /** https://host  ->  wss://host/live */
        fun serverUrl(baseUrl: String): String {
            val trimmed = baseUrl.trim().trimEnd('/')
            return when {
                trimmed.startsWith("https://") -> "wss://" + trimmed.removePrefix("https://") + "/live"
                trimmed.startsWith("http://") -> "ws://" + trimmed.removePrefix("http://") + "/live"
                else -> "wss://$trimmed/live"
            }
        }
    }

    @Volatile private var socket: WebSocket? = null
    @Volatile private var closed = false

    fun connect() {
        val request = when (route) {
            is LiveRoute.Server -> Request.Builder()
                .url(serverUrl(route.baseUrl))
                .header("Authorization", "Bearer ${route.token}")
                .build()
            is LiveRoute.Direct -> Request.Builder().url("$GOOGLE?key=${route.apiKey}").build()
        }
        socket = http.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) = listener.onOpen()

            override fun onMessage(webSocket: WebSocket, text: String) = deliver(text)

            // Google sends its JSON in binary frames.
            override fun onMessage(webSocket: WebSocket, bytes: ByteString) = deliver(bytes.utf8())

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) = end(code, reason)

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                val http = response?.code
                val detail = when {
                    http == 401 -> "The token is wrong. Check Settings > Server."
                    http == 403 -> "Access blocked for this token."
                    http == 429 -> "Realtime voice limit reached. Try later."
                    http != null -> "Server said $http."
                    else -> t.message ?: "Connection lost."
                }
                // A refusal by the server (wrong token, blocked, limit) is final: 1008 means "do not retry".
                end(if (http == 401 || http == 403 || http == 429) 1008 else 0, detail)
            }
        })
    }

    private fun deliver(text: String) {
        val json = try { JSONObject(text) } catch (e: Exception) { return }
        listener.onMessage(json)
    }

    private fun end(code: Int, reason: String) {
        if (closed) return
        closed = true
        listener.onClosed(code, reason)
    }

    fun send(message: JSONObject): Boolean = socket?.send(message.toString()) ?: false

    fun close() {
        closed = true
        socket?.close(1000, "bye")
        socket = null
    }
}
