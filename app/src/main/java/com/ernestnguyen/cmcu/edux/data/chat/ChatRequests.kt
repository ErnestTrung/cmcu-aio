package com.ernestnguyen.cmcu.edux.data.chat

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/** Request bodies for the chat proxy, field for field what the website's tutor chat sends. */
object ChatRequests {
    /** `POST /chat/proxy/chats/{id}`: saves the whole tree before each generation and after it. */
    fun save(model: String, history: ChatHistory): JsonObject = buildJsonObject {
        putJsonObject("chat") {
            put("models", buildJsonArray { add(JsonPrimitive(model)) })
            put("params", JsonObject(emptyMap()))
            put("history", history.toJson())
            put("messages", history.messageList())
            put("files", JsonArray(emptyList()))
        }
    }

    /**
     * `POST /chat/proxy/completions`. [replyId] names the empty reply the stream fills, and [socketId]
     * tells the server which socket to stream it to.
     */
    fun completion(
        model: String,
        thread: List<ChatMessage>,
        userName: String?,
        socketId: String,
        chatId: String,
        replyId: String,
        now: Instant,
        zone: ZoneId = ZoneId.systemDefault(),
    ): JsonObject = buildJsonObject {
        put("stream", true)
        put("model", model)
        put("messages", buildJsonArray {
            for (m in thread) if (m.content.isNotBlank()) {
                add(buildJsonObject {
                    put("role", m.role)
                    put("content", m.content)
                })
            }
        })
        put("params", JsonObject(emptyMap()))
        put("tool_servers", JsonArray(emptyList()))
        putJsonObject("features") {
            put("image_generation", false)
            put("code_interpreter", false)
            put("web_search", false)
            put("memory", false)
        }
        val utc = now.atOffset(ZoneOffset.UTC)
        val local = now.atZone(zone)
        putJsonObject("variables") {
            put("{{USER_NAME}}", userName ?: "Unknown User")
            put("{{USER_LOCATION}}", "Unknown")
            put("{{CURRENT_DATETIME}}", utc.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")))
            put("{{CURRENT_DATE}}", utc.format(DateTimeFormatter.ISO_LOCAL_DATE))
            put("{{CURRENT_TIME}}", local.format(DateTimeFormatter.ofPattern("HH:mm:ss")))
            put("{{CURRENT_WEEKDAY}}", local.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.US))
            put("{{CURRENT_TIMEZONE}}", "UTC")
            put("{{USER_LANGUAGE}}", "vi")
        }
        putJsonObject("model_item") {
            put("id", model)
            put("name", model)
            put("owned_by", "openai")
        }
        put("session_id", socketId)
        put("chat_id", chatId)
        put("id", replyId)
        putJsonObject("background_tasks") {
            put("follow_up_generation", false)
            put("title_generation", true)
            put("tags_generation", true)
        }
    }
}
