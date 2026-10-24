package com.ernestnguyen.cmcu.edux.data.chat

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

data class ChatMessage(val id: String, val role: String, val content: String, val done: Boolean)

/**
 * The Open WebUI message tree behind an EduX tutor chat: `messages` keyed by id, each pointing at
 * its parent, with `currentId` marking the visible leaf. Messages stay raw JSON so fields this app
 * doesn't know about (sources, usage, …) survive when the chat is saved back.
 */
class ChatHistory(messages: Map<String, JsonObject>, currentId: String?) {
    private val messages = LinkedHashMap(messages)

    var currentId: String? = currentId
        private set

    /** The visible conversation, root first. */
    fun thread(): List<ChatMessage> {
        val path = ArrayList<ChatMessage>()
        val seen = HashSet<String>()
        var id = currentId
        while (id != null && seen.add(id)) {
            val m = messages[id] ?: break
            path += ChatMessage(id, m.string("role") ?: "assistant", m.string("content").orEmpty(), m.bool("done") ?: true)
            id = m.string("parentId")
        }
        return path.asReversed()
    }

    /** Appends the student's message plus an empty tutor reply to stream into; returns the reply's id. */
    fun addUserTurn(content: String, model: String, now: Long, newId: () -> String): String {
        val userId = newId()
        val replyId = newId()
        put(userId, buildJsonObject {
            put("id", userId)
            put("parentId", currentId?.let { JsonPrimitive(it) } ?: JsonNull)
            put("childrenIds", buildJsonArray { add(JsonPrimitive(replyId)) })
            put("role", "user")
            put("content", content)
            put("timestamp", now)
            put("models", buildJsonArray { add(JsonPrimitive(model)) })
        })
        currentId?.let { linkChild(it, userId) }
        put(replyId, reply(replyId, userId, model, now))
        currentId = replyId
        return replyId
    }

    /** Adds an empty tutor reply under an existing student message, e.g. one the server seeded. */
    fun addReply(parentId: String, model: String, now: Long, id: String): String {
        put(id, reply(id, parentId, model, now))
        linkChild(parentId, id)
        currentId = id
        return id
    }

    fun content(id: String): String = messages[id]?.string("content").orEmpty()

    fun setContent(id: String, content: String, done: Boolean) {
        val m = messages[id] ?: return
        put(id, JsonObject(m + mapOf("content" to JsonPrimitive(content), "done" to JsonPrimitive(done))))
    }

    /** Drops a reply that never arrived, so the student's message is the leaf again and can be retried. */
    fun remove(id: String) {
        val parent = messages.remove(id)?.string("parentId")
        if (parent != null) {
            messages[parent]?.let { p ->
                val children = (p["childrenIds"] as? JsonArray).orEmpty().filter { (it as? JsonPrimitive)?.content != id }
                put(parent, JsonObject(p + ("childrenIds" to JsonArray(children))))
            }
        }
        if (currentId == id) currentId = parent
    }

    fun toJson(): JsonObject = buildJsonObject {
        put("messages", JsonObject(messages))
        put("currentId", currentId?.let { JsonPrimitive(it) } ?: JsonNull)
    }

    fun messageList(): JsonArray = JsonArray(messages.values.toList())

    private fun put(id: String, message: JsonObject) {
        messages[id] = message
    }

    private fun linkChild(parentId: String, childId: String) {
        val p = messages[parentId] ?: return
        val children = (p["childrenIds"] as? JsonArray).orEmpty()
        if (children.any { (it as? JsonPrimitive)?.content == childId }) return
        put(parentId, JsonObject(p + ("childrenIds" to JsonArray(children + JsonPrimitive(childId)))))
    }

    private fun reply(id: String, parentId: String, model: String, now: Long) = buildJsonObject {
        put("id", id)
        put("parentId", parentId)
        put("childrenIds", JsonArray(emptyList()))
        put("role", "assistant")
        put("content", "")
        put("timestamp", now)
        put("model", model)
        put("modelName", model)
        put("modelIdx", 0)
        put("done", false)
    }

    companion object {
        /** Reads `chat.history` out of a `GET /chat/proxy/chats/{id}` response. */
        fun fromChat(response: JsonObject): ChatHistory {
            val history = (response["chat"] as? JsonObject)?.get("history") as? JsonObject
            val messages = (history?.get("messages") as? JsonObject).orEmpty()
                .mapNotNull { (id, m) -> (m as? JsonObject)?.let { id to it } }
                .toMap()
            return ChatHistory(messages, history?.string("currentId"))
        }

        /** The tutor model a chat was created with, if it recorded one. */
        fun modelOf(response: JsonObject): String? =
            ((response["chat"] as? JsonObject)?.get("models") as? JsonArray)
                ?.firstNotNullOfOrNull { (it as? JsonPrimitive)?.contentOrNull?.takeIf(String::isNotBlank) }
    }
}

private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

private fun JsonObject.bool(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull
