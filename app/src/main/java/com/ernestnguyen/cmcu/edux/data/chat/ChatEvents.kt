package com.ernestnguyen.cmcu.edux.data.chat

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull

/** One update to a streaming tutor reply, decoded from the socket. */
sealed interface ChatEvent {
    val chatId: String
    val messageId: String?

    data class Append(override val chatId: String, override val messageId: String?, val text: String) : ChatEvent
    data class Replace(override val chatId: String, override val messageId: String?, val text: String) : ChatEvent
    /** [reason] is the server's, when it gave one. */
    data class Failed(override val chatId: String, override val messageId: String?, val reason: String?) : ChatEvent
    data class Finished(override val chatId: String, override val messageId: String?) : ChatEvent
}

/** Socket events that only mark the end of a reply (payload `{chat_id, message_id}`). */
val END_EVENTS = listOf("stream-end", "chat-completion", "completion-done", "message-done")

object ChatEventParser {
    /**
     * Decodes a `chat-events` payload: `{chat_id, message_id, data: {type, data}}`. A single
     * `chat:completion` can carry a delta, the full text so far and the done flag at once.
     */
    fun parse(json: Json, raw: String): List<ChatEvent> {
        val root = runCatching { json.parseToJsonElement(raw) as? JsonObject }.getOrNull() ?: return emptyList()
        val chatId = root.string("chat_id") ?: return emptyList()
        val messageId = root.string("message_id")
        val event = root["data"] as? JsonObject ?: return emptyList()
        val body = event["data"] as? JsonObject ?: return emptyList()
        return when (event.string("type")) {
            "chat:completion" -> buildList {
                val error = body["error"]
                if (error != null && error !is JsonNull) {
                    val reason = (error as? JsonObject)?.string("message") ?: (error as? JsonPrimitive)?.contentOrNull
                    add(ChatEvent.Failed(chatId, messageId, reason))
                    return@buildList
                }
                val delta = ((body["choices"] as? JsonArray)?.firstOrNull() as? JsonObject)
                    ?.let { it["delta"] as? JsonObject }?.string("content")
                if (!delta.isNullOrEmpty()) add(ChatEvent.Append(chatId, messageId, delta))
                body.string("content")?.let { add(ChatEvent.Replace(chatId, messageId, it)) }
                if ((body["done"] as? JsonPrimitive)?.booleanOrNull == true) add(ChatEvent.Finished(chatId, messageId))
            }
            "chat:message:delta", "message" ->
                listOfNotNull(body.string("content")?.let { ChatEvent.Append(chatId, messageId, it) })
            "chat:message", "replace" ->
                listOfNotNull(body.string("content")?.let { ChatEvent.Replace(chatId, messageId, it) })
            else -> emptyList()
        }
    }

    fun parseEnd(json: Json, raw: String): ChatEvent? {
        val root = runCatching { json.parseToJsonElement(raw) as? JsonObject }.getOrNull() ?: return null
        return ChatEvent.Finished(root.string("chat_id") ?: return null, root.string("message_id"))
    }
}

/**
 * The tutor marks a slide as passed or not with tags; the website swaps them for these labels
 * before showing and saving the reply, so this app does the same.
 */
fun tutorText(raw: String): String = raw
    .replace("[TUTOR_COMPLETED]", "( Đã đạt)")
    .replace("[TUTOR_EXPLAINED]", "( Chưa đạt)")
    .trim()

private const val UNAVAILABLE_REPLY = "Xin lỗi, tôi không thể xử lý yêu cầu của bạn lúc này."

/**
 * What the website leaves out of the tutor chat: system messages, the lesson brief it seeds each
 * chat with (sent to the model as a student turn), and its canned "can't answer right now" reply.
 */
fun ChatMessage.isShownToStudent(): Boolean = when (role) {
    "system" -> false
    "user" -> !(content.startsWith("Nội dung bài học:") || "Hãy bắt đầu buổi học" in content)
    else -> content.trim() != UNAVAILABLE_REPLY
}

private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
