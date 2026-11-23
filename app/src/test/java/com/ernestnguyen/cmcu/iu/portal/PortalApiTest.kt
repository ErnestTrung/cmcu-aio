package com.ernestnguyen.cmcu.iu.portal

import com.ernestnguyen.cmcu.ui.common.UiText
import java.io.IOException
import java.time.LocalDate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PortalApiTest {
    @Test
    fun parseResponseReturnsSuccessfulAnswer() {
        val root = parseResponse(200, """{"success":true,"events":[]}""")
        assertTrue("events" in root)
    }

    @Test
    fun parseResponseSurfacesSiteMessageOnFailure() {
        val error = assertThrows(PortalException::class.java) {
            parseResponse(400, """{"success":false,"message":"Thiếu chương trình"}""")
        }
        assertEquals(UiText.Raw("Thiếu chương trình"), error.text)
    }

    @Test
    fun parseResponseRejectsNonJson() {
        assertThrows(PortalException::class.java) { parseResponse(200, "<html>Login</html>") }
        assertThrows(IOException::class.java) { parseResponse(502, "<html>Bad Gateway</html>") }
    }

    @Test
    fun messageDropsTheBackendsCodePrefix() {
        assertEquals("Từ khóa không đúng", message(json("""{"message":"ERR01|| : Từ khóa không đúng "}""")))
        assertEquals("Điểm danh thành công", message(json("""{"message":"Điểm danh thành công"}""")))
        assertNull(message(json("""{"message":" || "}""")))
        assertNull(message(json("""{"success":true}""")))
    }

    @Test
    fun parseScheduleKeepsSiteValuesAndSortsByTime() {
        val events = Json.parseToJsonElement(
            """
            [
              {"id":"b","classId":"L1","classListId":"X1","type":"class","date":"13/10/2026","subjectName":"Mạng máy tính",
               "className":"MMT.01<br>Có mặt<br>","roomName":"P.301","teacher":"","startHour":13,"startMinute":30,
               "endHour":16,"endMinute":0,"startPeriod":"7","endPeriod":"9","examSession":"","attendanceInfo":"Có mặt(3)"},
              {"id":"a","classId":"","classListId":"X2","type":"exam","date":"13/10/2026","subjectName":"Toán rời rạc",
               "className":"Tự luận","roomName":"P.302","teacher":"","startHour":7,"startMinute":0,"endHour":9,"endMinute":30,
               "startPeriod":"","endPeriod":"","examSession":"Ca 1","attendanceInfo":""},
              {"subjectName":"event without id is skipped","date":"13/10/2026"}
            ]
            """
        )

        val entries = parseSchedule(events)

        assertEquals(listOf("a", "b"), entries.map { it.id })
        val exam = entries[0]
        assertTrue(exam.isExam)
        assertEquals("07:00 – 09:30", exam.timeRange)
        assertEquals("Ca 1", exam.examShift)
        assertEquals("P.302", exam.room)
        assertNull(exam.attendance)

        val lesson = entries[1]
        assertFalse(lesson.isExam)
        assertEquals(LocalDate.of(2026, 10, 13), lesson.date)
        assertEquals("13/10/2026", lesson.dateText)
        assertEquals("L1", lesson.classSectionId)
        assertEquals("13", lesson.startHour)
        assertEquals("30", lesson.startMinute)
        assertNull(lesson.lecturer)
        assertEquals("7", lesson.firstPeriod)
        assertEquals(true, lesson.attended)
    }

    private fun json(text: String) = Json.parseToJsonElement(text) as JsonObject
}
