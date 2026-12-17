package com.ernestnguyen.cmcu.notifications

import com.ernestnguyen.cmcu.R
import com.ernestnguyen.cmcu.elearning.data.net.CourseDetail
import com.ernestnguyen.cmcu.elearning.data.net.ItemProgress
import com.ernestnguyen.cmcu.elearning.data.net.Lesson
import com.ernestnguyen.cmcu.elearning.data.net.LessonItem
import com.ernestnguyen.cmcu.elearning.data.net.OpenCondition
import com.ernestnguyen.cmcu.elearning.data.net.Section
import com.ernestnguyen.cmcu.elearning.data.net.TimeWindow
import com.ernestnguyen.cmcu.iu.portal.CourseGrade
import com.ernestnguyen.cmcu.iu.portal.LatestGrade
import com.ernestnguyen.cmcu.iu.portal.PORTAL_DATE
import com.ernestnguyen.cmcu.iu.portal.ScheduleEntry
import com.ernestnguyen.cmcu.iu.portal.Term
import com.ernestnguyen.cmcu.iu.portal.Transcript
import com.ernestnguyen.cmcu.lms.data.net.Assignment
import com.ernestnguyen.cmcu.lms.data.net.Submission
import com.ernestnguyen.cmcu.missions.MissionDay
import com.ernestnguyen.cmcu.missions.MissionsState
import com.ernestnguyen.cmcu.ui.common.UiText
import java.text.Normalizer
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private val ZONE: ZoneId = ZoneId.of("Asia/Ho_Chi_Minh")
private val TODAY: LocalDate = LocalDate.of(2026, 10, 13)

class RemindersTest {
    private fun entry(
        id: String = "s1",
        start: String = "13:00",
        end: String = "15:00",
        date: LocalDate = TODAY,
        isExam: Boolean = false,
        attendance: String? = null,
    ): ScheduleEntry {
        val (startHour, startMinute) = start.split(":")
        val (endHour, endMinute) = end.split(":")
        return ScheduleEntry(
            id = id,
            classSectionId = "L1",
            subject = "Toán",
            classSection = null,
            room = null,
            lecturer = null,
            date = date,
            dateText = date.format(PORTAL_DATE),
            startHour = startHour,
            startMinute = startMinute,
            endHour = endHour,
            endMinute = endMinute,
            firstPeriod = null,
            lastPeriod = null,
            isExam = isExam,
            examShift = null,
            attendance = attendance,
        )
    }

    private fun schedule(vararg entries: ScheduleEntry, hour: Int, minute: Int = 0) =
        scheduleReminders(entries.toList(), TODAY.atTime(hour, minute), Locale.ENGLISH) { it }

    @Test
    fun aNicknameIsInTheTextButNotTheKey() {
        val reminder = scheduleReminders(listOf(entry()), TODAY.atTime(11, 0), Locale.ENGLISH) { "Maths" }.single()
        assertEquals(UiText(R.string.reminder_class, "Maths", "13:00"), reminder.text)
        assertEquals(schedule(entry(), hour = 11).single().key, reminder.key)
    }

    @Test
    fun aClassIsAnnouncedOnlyInTheHoursBeforeItStarts() {
        val reminder = schedule(entry(), hour = 11).single()
        assertEquals(ReminderKind.Class, reminder.kind)
        assertEquals(UiText(R.string.reminder_class, "Toán", "13:00"), reminder.text)
        assertTrue(schedule(entry(), hour = 9).isEmpty())
        assertTrue(schedule(entry(), hour = 13).isEmpty())
        assertTrue(schedule(entry(date = TODAY.plusDays(1)), hour = 11).isEmpty())
    }

    @Test
    fun anAbsenceTheTeacherConfirmedIsAMissedCheckIn() {
        val reminder = schedule(entry(attendance = "Vắng mặt"), hour = 16).single()
        assertEquals(ReminderKind.Attendance, reminder.kind)
        assertEquals(UiText(R.string.reminder_missed_check_in, "Toán"), reminder.text)
        assertEquals("Teachers confirm during class", 1, schedule(entry(attendance = "Vắng mặt"), hour = 14).size)
        assertEquals("Accents can arrive as separate marks", 1, schedule(entry(attendance = Normalizer.normalize("Vắng mặt", Normalizer.Form.NFD)), hour = 16).size)
        assertEquals("With the portal's count", 1, schedule(entry(attendance = "Vắng mặt(3)"), hour = 16).size)
    }

    @Test
    fun onlyAConfirmedAbsenceCountsAsMissed() {
        assertTrue("Blank until the teacher confirms, checked in or not", schedule(entry(), hour = 16).isEmpty())
        assertTrue("Present", schedule(entry(attendance = "Có mặt(3)"), hour = 16).isEmpty())
        assertTrue("Excused", schedule(entry(attendance = "Vắng mặt có phép(3)"), hour = 16).isEmpty())
        assertTrue("Yesterday's", schedule(entry(attendance = "Vắng mặt", date = TODAY.minusDays(1)), hour = 16).isEmpty())
    }

    @Test
    fun anExamIsAnnouncedByWeekdayUntilItStarts() {
        val thursday = LocalDate.of(2026, 10, 15)
        val reminder = schedule(entry(date = thursday, isExam = true), hour = 8).single()
        assertEquals(ReminderKind.Exam, reminder.kind)
        assertEquals(UiText(R.string.reminder_exam, "Toán", "Thursday"), reminder.text)
        assertEquals("Offered as a calendar event", thursday, reminder.exam?.date)
        assertEquals(null, schedule(entry(), hour = 11).single().exam)
        assertEquals(ReminderKind.Exam, schedule(entry(isExam = true), hour = 12).single().kind)
        assertTrue("Nothing to check in to, so nothing to miss", schedule(entry(isExam = true), hour = 16).isEmpty())
    }

    @Test
    fun aRescheduledExamIsNews() {
        val before = schedule(entry(date = TODAY.plusDays(2), isExam = true), hour = 8).single()
        val after = schedule(entry(date = TODAY.plusDays(3), isExam = true), hour = 8).single()
        assertTrue(before.key != after.key)
    }

    @Test
    fun aSessionKeepsItsKeyWhateverRowIdThePortalGivesIt() {
        assertEquals(schedule(entry(id = "a"), hour = 11).single().key, schedule(entry(id = "b"), hour = 11).single().key)
        val exam = { id: String -> schedule(entry(id = id, date = TODAY.plusDays(2), isExam = true), hour = 8).single().key }
        assertEquals(exam("a"), exam("b"))
        assertEquals(schedule(entry(id = "a", attendance = "Vắng mặt"), hour = 16).single().key, schedule(entry(id = "b", attendance = "Vắng mặt"), hour = 16).single().key)
    }

    private fun assignment(dueAt: String?, submission: Submission? = null, types: List<String> = listOf("online_upload"), locked: Boolean = false) =
        Assignment("a1", "Bài tập", dueAt = dueAt, submissionTypes = types, lockedForUser = locked, submission = submission)

    private fun assignments(vararg items: Assignment) = assignmentReminders("Toán", items.toList(), TODAY, ZONE)

    @Test
    fun anAssignmentStillToTurnInDueTomorrowIsAnnounced() {
        val reminder = assignments(assignment("2026-10-14T10:00:00Z")).single()
        assertEquals(UiText(R.string.reminder_assignment, "Toán"), reminder.text)
    }

    @Test
    fun tomorrowIsTheStudentsTomorrowNotUtcs() {
        // 23:59 on the 14th in Hanoi, though still the 14th in UTC only from 17:00 on the 13th.
        assertEquals(1, assignments(assignment("2026-10-14T16:59:00Z")).size)
        assertEquals(1, assignments(assignment("2026-10-13T17:00:00Z")).size)
        assertTrue("Due at 23:59 today", assignments(assignment("2026-10-13T16:59:00Z")).isEmpty())
        assertTrue("Due at 00:00 the day after", assignments(assignment("2026-10-14T17:00:00Z")).isEmpty())
    }

    @Test
    fun assignmentsThereIsNothingToDoAboutStayQuiet() {
        val due = "2026-10-14T10:00:00Z"
        assertTrue("Turned in", assignments(assignment(due, Submission(submittedAt = "2026-10-12T10:00:00Z"))).isEmpty())
        assertTrue("Excused", assignments(assignment(due, Submission(excused = true))).isEmpty())
        assertTrue("Handed in on paper", assignments(assignment(due, types = listOf("on_paper"))).isEmpty())
        assertTrue("Locked", assignments(assignment(due, locked = true)).isEmpty())
        assertTrue("No due date", assignments(assignment(null)).isEmpty())
    }

    private val week = TimeWindow("2026-09-27T17:00:00Z", "2026-10-04T17:00:00Z")
    private val always = TimeWindow("0001-01-01T00:00:00", "9999-12-31T23:59:59.9999999")

    private val monday: Instant = Instant.parse("2026-09-28T03:00:00Z")
    private val friday: Instant = Instant.parse("2026-10-02T03:00:00Z")
    private val nextTuesday: Instant = Instant.parse("2026-10-06T03:00:00Z")

    private fun lecture(done: Boolean = false, graded: Boolean = true, published: Boolean = true) =
        LessonItem("i1", "Bài 1", type = 6, hasGrading = graded, isCompleted = done, isPublished = published, activeTime = always, progress = ItemProgress(if (done) 100.0 else 0.0, done))

    private fun course(item: LessonItem, window: TimeWindow = week, locked: Boolean = false) = CourseDetail(
        322,
        "GENE1003-1-1-26(N02)",
        isLocked = locked,
        sections = listOf(Section(1, "Tuần 1", openCondition = OpenCondition(window), lessons = listOf(Lesson(10, "Bài", items = listOf(item))))),
    )

    @Test
    fun anUnfinishedWeekIsOnlyRaisedAsItComesToAClose() {
        assertTrue(course(lecture()).hasUnfinishedWeek(null, friday, ZONE))
        assertFalse("Plenty of time left", course(lecture()).hasUnfinishedWeek(null, monday, ZONE))
        assertFalse("Already closed", course(lecture()).hasUnfinishedWeek(null, nextTuesday, ZONE))
    }

    @Test
    fun aWeekWithNothingLeftToDoIsntRaised() {
        assertFalse("Done", course(lecture(done = true)).hasUnfinishedWeek(null, friday, ZONE))
        assertFalse("Doesn't count", course(lecture(graded = false)).hasUnfinishedWeek(null, friday, ZONE))
        assertFalse("Not published", course(lecture(published = false)).hasUnfinishedWeek(null, friday, ZONE))
        assertFalse("Course locked", course(lecture(), locked = true).hasUnfinishedWeek(null, friday, ZONE))
        assertFalse("Always open, so no week", course(lecture(), window = always).hasUnfinishedWeek(null, friday, ZONE))
    }

    private fun grade(name: String, score: String?, letter: String? = null) =
        CourseGrade("g-$name", null, name, null, null, null, score, null, letter, null, null)

    private fun transcript(vararg courses: CourseGrade, latest: List<LatestGrade> = emptyList()) =
        Transcript(null, latest, listOf(Term("2025-2026", "1", null, null, null, null, null, null, courses.toList())), emptyList())

    @Test
    fun onlyPostedGradesCount() {
        assertEquals(setOf("Toán|8.5", "Thể chất|A"), transcript(grade("Toán", "8.5"), grade("Thể chất", null, "A"), grade("Lý", null)).gradeKeys())
    }

    @Test
    fun theSameGradeInTheLatestCardAndTheTermIsOneGrade() {
        val keys = transcript(grade("Toán", "8.5"), latest = listOf(LatestGrade(null, "Toán", "8.5"))).gradeKeys()
        assertEquals(setOf("Toán|8.5"), keys)
    }

    @Test
    fun newAndCorrectedGradesAreAnnouncedOncePerCourse() {
        val known = setOf("Toán|8.5", "Lý|7")
        val reminders = gradeReminders(setOf("Toán|8.5", "Lý|7.5", "Hóa|9", "Hóa|8"), known) { it }
        assertEquals(
            listOf(UiText(R.string.reminder_grades, "Lý"), UiText(R.string.reminder_grades, "Hóa")),
            reminders.map { it.text },
        )
        assertTrue(gradeReminders(known, known) { it }.isEmpty())
    }

    @Test
    fun aCourseNameMayHoldTheSeparator() {
        assertEquals(UiText(R.string.reminder_grades, "A|B"), gradeReminders(setOf("A|B|9"), emptySet()) { it }.single().text)
    }

    @Test
    fun streakReminderInTheEveningWhileTodayIsUndone() {
        val undone = MissionsState(MissionDay("$TODAY", opened = true, slideGoal = 20, test = false, elearning = false), streak = 4)
        val evening = TODAY.atTime(20, 5)
        val reminder = missionsReminder(undone, evening)!!
        assertEquals(ReminderKind.Missions, reminder.kind)
        assertEquals(UiText.Plural(R.plurals.reminder_missions, 4), reminder.text)
        assertEquals("missions-streak:$TODAY", reminder.key)

        assertNull(missionsReminder(undone, TODAY.atTime(19, 59)))
        assertNull(missionsReminder(undone.copy(streak = 0), evening))
        val done = undone.day.copy(slideGoal = 0)
        assertNull(missionsReminder(undone.copy(day = done), evening))
    }
}
