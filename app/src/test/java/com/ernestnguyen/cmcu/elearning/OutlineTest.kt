package com.ernestnguyen.cmcu.elearning

import com.ernestnguyen.cmcu.elearning.data.ItemStatus
import com.ernestnguyen.cmcu.elearning.data.Lock
import com.ernestnguyen.cmcu.elearning.data.itemStatus
import com.ernestnguyen.cmcu.elearning.data.lock
import com.ernestnguyen.cmcu.elearning.data.net.CourseDetail
import com.ernestnguyen.cmcu.elearning.data.net.ElearningJson
import com.ernestnguyen.cmcu.elearning.data.net.ItemProgress
import com.ernestnguyen.cmcu.elearning.data.net.Lesson
import com.ernestnguyen.cmcu.elearning.data.net.LessonItem
import com.ernestnguyen.cmcu.elearning.data.net.OpenCondition
import com.ernestnguyen.cmcu.elearning.data.net.ReOpenCondition
import com.ernestnguyen.cmcu.elearning.data.net.Section
import com.ernestnguyen.cmcu.elearning.data.net.TimeWindow
import com.ernestnguyen.cmcu.elearning.data.parseDate
import com.ernestnguyen.cmcu.elearning.data.tidyTitle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

private val ZONE: ZoneId = ZoneId.of("Asia/Ho_Chi_Minh")
private const val ME = "BAI250064@st.cmcu.edu.vn"

// The API's placeholders for "always open".
private val ALWAYS = TimeWindow("0001-01-01T00:00:00", "9999-12-31T23:59:59.9999999")
private val WEEK_3 = TimeWindow("2026-09-27T17:00:00Z", "2026-10-04T17:00:00Z")

class OutlineTest {
    private fun lecture(id: String, done: Boolean = false) =
        LessonItem(id, "Chương 2 - Bài $id", type = 6, hasGrading = true, isCompleted = done, activeTime = ALWAYS, progress = ItemProgress(if (done) 100.0 else 0.0, done))

    private fun quiz(id: String, window: TimeWindow, done: Boolean = false, reOpen: List<ReOpenCondition>? = null) =
        LessonItem(id, "Bài tập", type = 1, hasGrading = true, isCompleted = done, activeTime = window, reOpenConditions = reOpen, maxScore = 10.0)

    private fun section(id: Int, vararg items: LessonItem, window: TimeWindow = WEEK_3, prerequisite: List<String> = emptyList(), reOpen: List<ReOpenCondition>? = null) =
        Section(id, "Tuần $id", sequentialLearning = true, openCondition = OpenCondition(window, prerequisite), reOpenConditions = reOpen, lessons = listOf(Lesson(id * 10, "Lesson", items = items.toList())))

    private fun course(vararg sections: Section) = CourseDetail(322, "GENE1003-1-1-26(N02)", sections = sections.toList())

    private val duringWeek3: Instant = Instant.parse("2026-10-01T03:00:00Z")
    private val afterWeek3: Instant = Instant.parse("2026-10-10T03:00:00Z")

    @Test
    fun datesWithoutAnOffsetAreLocalTimeAsInABrowser() {
        assertEquals(Instant.parse("2026-09-13T17:00:00Z"), parseDate("2026-09-14T00:00:00", ZONE))
        assertEquals(Instant.parse("2026-09-13T17:00:00Z"), parseDate("2026-09-13T17:00:00Z", ZONE))
        assertNull(parseDate("", ZONE))
    }

    @Test
    fun ungradedAndFinishedItemsAreNeverLocked() {
        val article = LessonItem("a", "Slides", type = 2, activeTime = ALWAYS)
        val done = quiz("q", WEEK_3, done = true)
        val week = section(3, article, done)
        assertNull(course(week).lock(week, article, ME, afterWeek3, ZONE))
        assertNull(course(week).lock(week, done, ME, afterWeek3, ZONE))
    }

    @Test
    fun aSequentialSectionWaitsForTheGradedItemBefore() {
        val first = lecture("3")
        val second = lecture("4")
        val week = section(3, first, second)
        assertNull(course(week).lock(week, first, ME, duringWeek3, ZONE))
        assertEquals(Lock.Sequence, course(week).lock(week, second, ME, duringWeek3, ZONE))
    }

    @Test
    fun unfinishedPrerequisitesComeFirst() {
        val week2 = section(2, lecture("1"))
        val week3 = section(3, lecture("3"), prerequisite = listOf("2"))
        assertEquals(Lock.Prerequisites(listOf("Tuần 2")), course(week2, week3).lock(week3, week3.lessons[0].items[0], ME, duringWeek3, ZONE))

        val finished = section(2, lecture("1", done = true))
        assertNull(course(finished, week3).lock(week3, week3.lessons[0].items[0], ME, duringWeek3, ZONE))
    }

    @Test
    fun aQuizClosesWithItsWindowUnlessTheStudentGotAnExtension() {
        val window = TimeWindow("2026-09-27T17:05:00Z", "2026-10-04T16:55:00Z")
        val late = quiz("q", window)
        val week = section(3, lecture("5", done = true), late)
        assertEquals(Lock.Closed(Instant.parse("2026-10-04T16:55:00Z")), course(week).lock(week, late, ME, afterWeek3, ZONE))

        val extension = listOf(ReOpenCondition(TimeWindow("2026-10-08T03:10:00Z", "2026-10-12T16:55:00Z"), listOf(ME)))
        val extended = quiz("q", window, reOpen = extension)
        val extendedWeek = section(3, lecture("5", done = true), extended)
        assertNull(course(extendedWeek).lock(extendedWeek, extended, ME, afterWeek3, ZONE))
        // Someone else's extension doesn't count.
        assertEquals(Lock.Closed(Instant.parse("2026-10-04T16:55:00Z")), course(extendedWeek).lock(extendedWeek, extended, "someone@st.cmcu.edu.vn", afterWeek3, ZONE))
    }

    @Test
    fun anItemNotOpenYetSaysWhenItWill() {
        val upcoming = quiz("q", TimeWindow("2026-11-08T17:05:00Z", "2026-11-15T16:55:00Z"))
        val week = section(9, upcoming, window = TimeWindow("2026-11-08T17:00:00Z", "2026-11-15T17:00:00Z"))
        assertEquals(Lock.NotYetOpen(Instant.parse("2026-11-08T17:05:00Z")), course(week).lock(week, upcoming, ME, duringWeek3, ZONE))
        assertEquals(ItemStatus.Opens(Instant.parse("2026-11-08T17:05:00Z")), itemStatus(week, upcoming, ME, duringWeek3, ZONE))
    }

    @Test
    fun statusesFollowTheWebsitesOutline() {
        val week = section(3)
        assertEquals(ItemStatus.Completed, itemStatus(week, lecture("1", done = true), ME, duringWeek3, ZONE))
        assertEquals(ItemStatus.NotStarted, itemStatus(week, lecture("1"), ME, duringWeek3, ZONE))
        val halfway = lecture("1").copy(progress = ItemProgress(progress = 45.0))
        assertEquals(ItemStatus.InProgress(45), itemStatus(week, halfway, ME, duringWeek3, ZONE))
        assertNull(itemStatus(week, LessonItem("a", type = 2), ME, duringWeek3, ZONE))

        val scored = quiz("q", WEEK_3, done = true).copy(progress = ItemProgress(score = 9.200000000000003, isCompleted = true))
        assertEquals(ItemStatus.Scored(9.200000000000003, 10.0), itemStatus(week, scored, ME, afterWeek3, ZONE))
        val hidden = scored.copy(openAnswerTime = "2026-12-01T00:00:00Z")
        assertEquals(ItemStatus.ScoreHidden, itemStatus(week, hidden, ME, afterWeek3, ZONE))
        val marking = quiz("q", WEEK_3).copy(progress = ItemProgress(scoringStatus = 0))
        assertEquals(ItemStatus.Grading, itemStatus(week, marking, ME, afterWeek3, ZONE))

        assertEquals(ItemStatus.NotSubmitted(Instant.parse("2026-10-04T17:00:00Z")), itemStatus(week, quiz("q", WEEK_3), ME, duringWeek3, ZONE))
        assertEquals(ItemStatus.Overdue, itemStatus(week, quiz("q", WEEK_3), ME, afterWeek3, ZONE))
    }

    @Test
    fun sectionTitlesLoseTheEditorsTabs() {
        assertEquals("Tuần 1 (14/09 - 20/09/2026)", "Tuần 1 (14/09\t- 20/09/2026)".tidyTitle())
    }

    @Test
    fun courseDetailDecodesFromTheApisShape() {
        // Trimmed from a real course-detail answer; sections without a window come as null.
        val body = """
            {"id":322,"code":"GENE1003-1-1-26(N02)","title":"Chủ nghĩa xã hội khoa học-1-1-26(N02).EL","progress":60,
             "sections":[
              {"sectionId":1247,"title":"Tuần 3 (28/09 - 04/10/2026)","progress":null,"sequentialLearning":true,"isPublished":true,
               "openCondition":{"activeTime":{"openDate":"2026-09-27T17:00:00Z","closeDate":"2026-10-04T17:00:00Z"},"prerequisite":["1246"]},
               "reOpenConditions":[],
               "lessons":[{"lessonId":2343,"title":"BÀI TẬP 1 KẾT THÚC CHƯƠNG","isPublished":true,"items":[
                 {"itemId":"3241bf04","title":"Bài tập 1 kết thúc chương","type":1,"hasGrading":true,"isCompleted":true,"isPublished":true,
                  "progress":{"lessonItemId":"3241bf04","progress":0,"isCompleted":false,"dueDate":null,"scoringStatus":null,"score":9.200000000000003},
                  "reOpenConditions":null,"activeTime":{"openDate":"2026-09-27T17:05:00","closeDate":"2026-10-04T16:55:00"},
                  "scoringStrategy":1,"exitBehavior":1,"maxScore":10,"openAnswerTime":"2026-09-27T17:00:00Z"}]}]},
              {"sectionId":1258,"title":"KIỂM TRA GIỮA KỲ","openCondition":null,"reOpenConditions":null,"sequentialLearning":false,
               "lessons":[{"lessonId":2356,"title":"Lưu ý: Kiểm tra giữa kỳ trực tiếp tại trường","items":[]}]}]}
        """.trimIndent()
        val course = ElearningJson.decodeFromString(CourseDetail.serializer(), body)
        val quiz = course.sections[0].lessons[0].items[0]
        assertEquals(1, quiz.exitBehavior)
        assertEquals(listOf("1246"), course.sections[0].openCondition?.prerequisite)
        assertNull(course.sections[1].openCondition)
        assertEquals(ItemStatus.Scored(9.200000000000003, 10.0), itemStatus(course.sections[0], quiz, ME, afterWeek3, ZONE))
    }
}
