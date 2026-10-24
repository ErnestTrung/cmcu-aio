package com.ernestnguyen.cmcu.edux

import com.ernestnguyen.cmcu.edux.data.chat.ChatHistory
import com.ernestnguyen.cmcu.edux.data.chat.ChatRequests
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset

class ChatHistoryTest {
    // Shaped like GET /chat/proxy/chats/{id}: a branch ("b2") the student regenerated away from.
    private val response = Json.parseToJsonElement(
        """
        {"id":"c1","title":"Slide 3","chat":{"models":["tutor-42"],"history":{"currentId":"a2","messages":{
          "u1":{"id":"u1","parentId":null,"childrenIds":["a1"],"role":"user","content":"Hi"},
          "a1":{"id":"a1","parentId":"u1","childrenIds":["u2","b2"],"role":"assistant","content":"Hello","done":true,"sources":[1]},
          "b2":{"id":"b2","parentId":"a1","childrenIds":[],"role":"user","content":"abandoned"},
          "u2":{"id":"u2","parentId":"a1","childrenIds":["a2"],"role":"user","content":"What is x?"},
          "a2":{"id":"a2","parentId":"u2","childrenIds":[],"role":"assistant","content":"x is 2","done":true}
        }}}}
        """,
    ).jsonObject

    @Test
    fun threadFollowsCurrentBranchFromRoot() {
        val history = ChatHistory.fromChat(response)
        assertEquals(listOf("u1", "a1", "u2", "a2"), history.thread().map { it.id })
        assertEquals("tutor-42", ChatHistory.modelOf(response))
    }

    @Test
    fun userTurnLinksIntoTreeAndBecomesLeaf() {
        val history = ChatHistory.fromChat(response)
        val ids = ArrayDeque(listOf("u3", "a3"))
        val replyId = history.addUserTurn("Why?", "tutor-42", 100, ids::removeFirst)

        assertEquals("a3", replyId)
        assertEquals("a3", history.currentId)
        assertEquals(listOf("u1", "a1", "u2", "a2", "u3", "a3"), history.thread().map { it.id })
        val messages = history.toJson()["messages"]!!.jsonObject
        assertEquals(listOf("u3"), messages["a2"]!!.jsonObject["childrenIds"]!!.jsonArray.map { it.jsonPrimitive.content })
        assertEquals("u3", messages["a3"]!!.jsonObject["parentId"]!!.jsonPrimitive.content)
        // Fields this app doesn't model survive a round trip.
        assertEquals(JsonArray(listOf(JsonPrimitive(1))), messages["a1"]!!.jsonObject["sources"])
    }

    @Test
    fun removingAFailedReplyMakesTheQuestionTheLeafAgain() {
        val history = ChatHistory.fromChat(response)
        val ids = ArrayDeque(listOf("u3", "a3"))
        history.addUserTurn("Why?", "tutor-42", 100, ids::removeFirst)
        history.remove("a3")

        assertEquals("u3", history.currentId)
        assertEquals("user", history.thread().last().role)
        val u3 = history.toJson()["messages"]!!.jsonObject["u3"]!!.jsonObject
        assertEquals(0, u3["childrenIds"]!!.jsonArray.size)
    }

    @Test
    fun firstMessageOfAnEmptyChatHasNoParent() {
        val history = ChatHistory(emptyMap(), null)
        val ids = ArrayDeque(listOf("u1", "a1"))
        history.addUserTurn("Hi", "m", 1, ids::removeFirst)
        assertEquals(listOf("u1", "a1"), history.thread().map { it.id })
        assertEquals(kotlinx.serialization.json.JsonNull, history.toJson()["messages"]!!.jsonObject["u1"]!!.jsonObject["parentId"])
    }

    @Test
    fun completionSendsOnlyNonEmptyTurnsAndTheReplyId() {
        val history = ChatHistory.fromChat(response)
        val ids = ArrayDeque(listOf("u3", "a3"))
        history.addUserTurn("Why?", "tutor-42", 100, ids::removeFirst)
        val body = ChatRequests.completion(
            model = "tutor-42",
            thread = history.thread(),
            userName = "An",
            socketId = "sid-1",
            chatId = "c1",
            replyId = "a3",
            now = Instant.parse("2026-10-21T14:05:09Z"),
            zone = ZoneOffset.ofHours(7),
        )
        val sent = body["messages"]!!.jsonArray.map { (it as JsonObject)["content"]!!.jsonPrimitive.content }
        assertEquals(listOf("Hi", "Hello", "What is x?", "x is 2", "Why?"), sent)
        assertEquals("a3", body["id"]!!.jsonPrimitive.content)
        assertEquals("sid-1", body["session_id"]!!.jsonPrimitive.content)
        val vars = body["variables"]!!.jsonObject
        assertEquals("2026-10-21 14:05:09", vars["{{CURRENT_DATETIME}}"]!!.jsonPrimitive.content)
        assertEquals("21:05:09", vars["{{CURRENT_TIME}}"]!!.jsonPrimitive.content)
        assertEquals("Wednesday", vars["{{CURRENT_WEEKDAY}}"]!!.jsonPrimitive.content)
    }

    @Test
    fun missingHistoryIsAnEmptyChat() {
        val history = ChatHistory.fromChat(Json.parseToJsonElement("""{"id":"c1","chat":{}}""").jsonObject)
        assertEquals(emptyList<Any>(), history.thread())
        assertNull(history.currentId)
    }
}
