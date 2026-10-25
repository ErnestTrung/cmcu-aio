package com.ernestnguyen.cmcu.lms

import com.ernestnguyen.cmcu.R
import com.ernestnguyen.cmcu.lms.data.AssignmentSection
import com.ernestnguyen.cmcu.lms.data.LmsLink
import com.ernestnguyen.cmcu.lms.data.SubmissionStatus
import com.ernestnguyen.cmcu.lms.data.awaitingSubmission
import com.ernestnguyen.cmcu.lms.data.courseTitle
import com.ernestnguyen.cmcu.lms.data.dateTimeLabel
import com.ernestnguyen.cmcu.lms.data.link
import com.ernestnguyen.cmcu.lms.data.sections
import com.ernestnguyen.cmcu.lms.data.status
import com.ernestnguyen.cmcu.lms.data.submissionTypeNames
import com.ernestnguyen.cmcu.lms.data.net.Assignment
import com.ernestnguyen.cmcu.lms.data.net.ModuleItem
import com.ernestnguyen.cmcu.lms.data.net.Submission
import com.ernestnguyen.cmcu.ui.common.UiText
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CourseworkTest {
    private val hanoi = ZoneId.of("Asia/Ho_Chi_Minh")
    private val now = Instant.parse("2026-10-24T08:00:00Z")

    private fun assignment(id: String, dueAt: String? = null, submission: Submission? = Submission(), points: Double? = 10.0) =
        Assignment(id = id, name = "A$id", dueAt = dueAt, pointsPossible = points, submission = submission)

    @Test
    fun courseTitleDropsTheClassSection() {
        assertEquals("Khoa học dữ liệu", courseTitle("Khoa học dữ liệu-1-1-26(N01).LT/LT+TH"))
        assertEquals("Chủ nghĩa xã hội khoa học", courseTitle("Chủ nghĩa xã hội khoa học-1-1-26(N02).EL"))
        // Hyphens inside the subject name stay.
        assertEquals("Lập trình Web - Nâng cao", courseTitle("Lập trình Web - Nâng cao-2-1-26(N03).TH"))
        assertEquals("Orientation week", courseTitle("Orientation week"))
    }

    @Test
    fun statusFollowsTheWebsitesLabels() {
        assertNull(assignment("1").status())
        assertNull(assignment("1", submission = null).status())
        assertEquals(
            SubmissionStatus(UiText(R.string.lms_status_missing), SubmissionStatus.Tone.Bad),
            assignment("1", submission = Submission(missing = true)).status(),
        )
        assertEquals(
            SubmissionStatus(UiText(R.string.lms_status_submitted), SubmissionStatus.Tone.Good),
            assignment("1", submission = Submission(workflowState = "submitted", submittedAt = "2026-09-16T11:21:00Z")).status(),
        )
        assertEquals(
            UiText(R.string.lms_status_late),
            assignment("1", submission = Submission(submittedAt = "2026-09-21T11:21:00Z", late = true)).status()?.label,
        )
        assertEquals(
            UiText(R.string.lms_status_graded, "7.5/10"),
            assignment("1", submission = Submission(workflowState = "graded", score = 7.5, submittedAt = "x")).status()?.label,
        )
        // A grade outranks the missing flag Canvas keeps after a teacher marks a zero.
        assertEquals(
            UiText(R.string.lms_status_graded, "0/10"),
            assignment("1", submission = Submission(workflowState = "graded", score = 0.0, missing = true)).status()?.label,
        )
        assertEquals(
            UiText(R.string.lms_status_graded, "A"),
            assignment("1", points = null, submission = Submission(workflowState = "graded", grade = "A")).status()?.label,
        )
        assertEquals(UiText(R.string.lms_status_excused), assignment("1", submission = Submission(excused = true, missing = true)).status()?.label)
        // Graded but not posted yet: Canvas hides the score, so it's still just submitted.
        assertEquals(UiText(R.string.lms_status_submitted), assignment("1", submission = Submission(workflowState = "graded", submittedAt = "x")).status()?.label)
    }

    @Test
    fun sectionsPutMissingFirstThenUpcomingSoonestFirst() {
        val sections = listOf(
            assignment("past-old", "2026-09-01T00:00:00Z"),
            assignment("upcoming-later", "2026-11-20T00:00:00Z"),
            assignment("missing", "2026-10-01T00:00:00Z", Submission(missing = true)),
            assignment("undated"),
            assignment("past-recent", "2026-10-20T00:00:00Z"),
            assignment("upcoming-soon", "2026-10-25T00:00:00Z"),
        ).sections(now)
        assertEquals(
            listOf(AssignmentSection.Missing, AssignmentSection.Upcoming, AssignmentSection.NoDueDate, AssignmentSection.Past),
            sections.map { it.first },
        )
        assertEquals(
            listOf(listOf("missing"), listOf("upcoming-soon", "upcoming-later"), listOf("undated"), listOf("past-recent", "past-old")),
            sections.map { (_, list) -> list.map { it.id } },
        )
    }

    @Test
    fun sectionsLeaveOutEmptyOnes() {
        assertEquals(listOf(AssignmentSection.Upcoming), listOf(assignment("1", "2026-11-01T00:00:00Z")).sections(now).map { it.first })
        assertTrue(emptyList<Assignment>().sections(now).isEmpty())
    }

    @Test
    fun dateTimeLabelUsesTodayTomorrowAndTheYearOnlyWhenNeeded() {
        fun label(iso: String) = dateTimeLabel(Instant.parse(iso), now, hanoi, Locale.ENGLISH)
        assertEquals(UiText(R.string.date_today_at, "15:00"), label("2026-10-24T08:00:00Z"))
        assertEquals(UiText(R.string.date_tomorrow_at, "09:00"), label("2026-10-25T02:00:00Z"))
        assertEquals(UiText(R.string.date_yesterday_at, "12:00"), label("2026-10-23T05:00:00Z"))
        assertEquals(UiText(R.string.date_at, "Sun 20 Sep", "23:59"), label("2026-09-20T16:59:59Z"))
        assertEquals(UiText(R.string.date_at, "Tue 5 Jan 2027", "10:00"), label("2027-01-05T03:00:00Z"))
        // 23:30 UTC on the 23rd is already the 24th in Hanoi.
        assertEquals(UiText(R.string.date_today_at, "06:30"), label("2026-10-23T23:30:00Z"))
    }

    @Test
    fun submissionTypesReadAsTheWebsiteNamesThem() {
        assertEquals(
            listOf(R.string.lms_type_upload, R.string.lms_type_text, R.string.lms_type_url),
            submissionTypeNames(listOf("online_upload", "online_text_entry", "online_url")),
        )
        assertEquals(listOf(R.string.lms_type_paper), submissionTypeNames(listOf("on_paper", "on_paper")))
        assertTrue(submissionTypeNames(emptyList()).isEmpty())
    }

    @Test
    fun awaitingSubmissionOnlyForOnlineTypesNotYetTurnedIn() {
        val upload = assignment("1").copy(submissionTypes = listOf("online_upload"))
        assertTrue(upload.awaitingSubmission)
        assertFalse(upload.copy(submission = Submission(submittedAt = "2026-09-16T11:21:00Z")).awaitingSubmission)
        assertFalse(upload.copy(lockedForUser = true).awaitingSubmission)
        assertFalse(assignment("1").copy(submissionTypes = listOf("on_paper")).awaitingSubmission)
    }

    @Test
    fun moduleItemsLinkToTheAppsOwnScreensWhereThereIsOne() {
        assertEquals(LmsLink.File("586979"), ModuleItem("1", type = "File", contentId = "586979").link("3591"))
        assertEquals(LmsLink.Page("3591", "gioi-thieu"), ModuleItem("1", type = "Page", pageUrl = "gioi-thieu").link("3591"))
        assertEquals(LmsLink.Assignment("3591", "27372"), ModuleItem("1", type = "Assignment", contentId = "27372").link("3591"))
        assertEquals(
            LmsLink.External("https://youtu.be/x"),
            ModuleItem("1", type = "ExternalUrl", externalUrl = "https://youtu.be/x").link("3591"),
        )
        assertEquals(
            LmsLink.Web("https://lms.cmcu.edu.vn/courses/3591/modules/items/9"),
            ModuleItem("1", type = "Quiz", htmlUrl = "https://lms.cmcu.edu.vn/courses/3591/modules/items/9").link("3591"),
        )
        assertNull(ModuleItem("1", type = "SubHeader", title = "Tuần 1").link("3591"))
    }
}
