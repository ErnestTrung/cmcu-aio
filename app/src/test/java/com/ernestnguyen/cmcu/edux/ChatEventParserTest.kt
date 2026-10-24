package com.ernestnguyen.cmcu.edux

import com.ernestnguyen.cmcu.edux.data.chat.ChatEvent
import com.ernestnguyen.cmcu.edux.data.chat.ChatEventParser
import com.ernestnguyen.cmcu.edux.data.chat.ChatMessage
import com.ernestnguyen.cmcu.edux.data.chat.isShownToStudent
import com.ernestnguyen.cmcu.edux.data.chat.tutorText
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatEventParserTest {
    private val json = Json { ignoreUnknownKeys = true }

    private fun parse(type: String, data: String) =
        ChatEventParser.parse(json, """{"chat_id":"c1","message_id":"m1","data":{"type":"$type","data":$data}}""")

    @Test
    fun completionDeltaAppends() {
        assertEquals(
            listOf(ChatEvent.Append("c1", "m1", "Hel")),
            parse("chat:completion", """{"choices":[{"delta":{"content":"Hel"}}]}"""),
        )
    }

    @Test
    fun completionWithFullTextAndDoneReplacesThenFinishes() {
        assertEquals(
            listOf(ChatEvent.Replace("c1", "m1", "Hello"), ChatEvent.Finished("c1", "m1")),
            parse("chat:completion", """{"content":"Hello","done":true}"""),
        )
    }

    @Test
    fun completionErrorFails() {
        assertEquals(
            listOf(ChatEvent.Failed("c1", "m1", "quota")),
            parse("chat:completion", """{"error":{"message":"quota"},"content":"partial"}"""),
        )
    }

    @Test
    fun messageEvents() {
        assertEquals(listOf(ChatEvent.Append("c1", "m1", "x")), parse("chat:message:delta", """{"content":"x"}"""))
        assertEquals(listOf(ChatEvent.Replace("c1", "m1", "y")), parse("replace", """{"content":"y"}"""))
        assertEquals(emptyList<ChatEvent>(), parse("chat:title", """{"title":"t"}"""))
    }

    @Test
    fun endEventsAndGarbage() {
        assertEquals(ChatEvent.Finished("c1", "m1"), ChatEventParser.parseEnd(json, """{"chat_id":"c1","message_id":"m1"}"""))
        assertEquals(emptyList<ChatEvent>(), ChatEventParser.parse(json, "not json"))
        assertEquals(emptyList<ChatEvent>(), ChatEventParser.parse(json, """{"message_id":"m1"}"""))
    }

    @Test
    fun lessonBriefAndSystemMessagesAreHidden() {
        fun shown(role: String, content: String) = ChatMessage("m", role, content, done = true).isShownToStudent()
        assertFalse(shown("user", "Nội dung bài học: Định luật Ohm…"))
        assertFalse(shown("user", "Slide 3. Hãy bắt đầu buổi học."))
        assertFalse(shown("system", "Bạn là Trợ giảng AI"))
        assertFalse(shown("assistant", " Xin lỗi, tôi không thể xử lý yêu cầu của bạn lúc này. "))
        assertTrue(shown("user", "Nội dung này khó quá"))
        assertTrue(shown("assistant", "Chào bạn!"))
    }

    @Test
    fun tutorTagsBecomeTheWebsiteLabels() {
        assertEquals("Đúng rồi! ( Đã đạt)", tutorText("Đúng rồi! [TUTOR_COMPLETED]\n"))
        assertEquals("Chưa đúng ( Chưa đạt)", tutorText("Chưa đúng [TUTOR_EXPLAINED]"))
    }
}
