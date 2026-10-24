package com.ernestnguyen.cmcu.edux.data.chat

import com.ernestnguyen.cmcu.edux.data.net.SOCKET_PATH
import com.ernestnguyen.cmcu.edux.data.net.SOCKET_URL
import io.socket.client.IO
import io.socket.client.Socket
import io.socket.engineio.client.transports.WebSocket
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import org.json.JSONObject
import java.net.URI

/**
 * The one Socket.IO connection to EduX, which streams tutor replies as `chat-events`.
 * The server only speaks the WebSocket transport (polling answers "Invalid transport").
 */
class ChatSocket(private val client: OkHttpClient, private val json: Json) {
    private val _events = MutableSharedFlow<ChatEvent>(extraBufferCapacity = 1024)
    val events: SharedFlow<ChatEvent> = _events

    private val socketId = MutableStateFlow<String?>(null)
    private var socket: Socket? = null
    private var token: String? = null

    @Synchronized
    fun connect(socketToken: String?) {
        if (socket != null && token == socketToken) return
        disconnect()
        token = socketToken
        val options = IO.Options().apply {
            path = SOCKET_PATH
            transports = arrayOf(WebSocket.NAME)
            // Shares the cookie jar, so the upgrade request carries the login like the browser's would.
            callFactory = client
            webSocketFactory = client
        }
        val s = IO.socket(URI.create(SOCKET_URL), options)
        s.on(Socket.EVENT_CONNECT) {
            s.emit("user-join", JSONObject().put("auth", JSONObject().put("token", socketToken ?: JSONObject.NULL)))
            socketId.value = s.id()
        }
        s.on(Socket.EVENT_DISCONNECT) { socketId.value = null }
        s.on("chat-events") { args ->
            (args.firstOrNull() as? JSONObject)?.let { ChatEventParser.parse(json, it.toString()) }?.forEach { _events.tryEmit(it) }
        }
        for (name in END_EVENTS) {
            s.on(name) { args ->
                (args.firstOrNull() as? JSONObject)?.let { ChatEventParser.parseEnd(json, it.toString()) }?.let { _events.tryEmit(it) }
            }
        }
        s.connect()
        socket = s
    }

    /** The live socket's id, which completion requests name as their `session_id`. */
    suspend fun awaitId(): String = withTimeout(15_000) { socketId.filterNotNull().first() }

    fun stop(taskId: String, chatId: String) {
        socket?.emit("stop-task", JSONObject().put("task_id", taskId).put("chat_id", chatId))
    }

    @Synchronized
    fun disconnect() {
        socket?.off()
        socket?.disconnect()
        socket = null
        socketId.value = null
    }
}
