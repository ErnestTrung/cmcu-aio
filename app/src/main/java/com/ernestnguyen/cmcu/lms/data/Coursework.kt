package com.ernestnguyen.cmcu.lms.data

import com.ernestnguyen.cmcu.lms.data.net.Assignment
import com.ernestnguyen.cmcu.lms.data.net.ModuleItem
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Locale

/** How the student's submission stands, labelled the way the website's assignment list does. */
data class SubmissionStatus(val label: String, val tone: Tone) {
    enum class Tone { Bad, Good, Neutral }
}

val Assignment.due: Instant? get() = instant(dueAt)

/** Null when there's nothing to say yet: not turned in, but not late either. */
fun Assignment.status(): SubmissionStatus? {
    val submission = submission ?: return null
    return when {
        submission.excused -> SubmissionStatus("Excused", SubmissionStatus.Tone.Neutral)
        submission.workflowState == "graded" && (submission.score != null || submission.grade != null) ->
            SubmissionStatus("Graded: ${scoreText()}", SubmissionStatus.Tone.Good)
        submission.missing -> SubmissionStatus("Missing", SubmissionStatus.Tone.Bad)
        submission.submittedAt != null && submission.late -> SubmissionStatus("Submitted late", SubmissionStatus.Tone.Neutral)
        submission.submittedAt != null -> SubmissionStatus("Submitted", SubmissionStatus.Tone.Good)
        else -> null
    }
}

/** Can be turned in on the LMS, and hasn't been yet. */
val Assignment.awaitingSubmission: Boolean
    get() = !lockedForUser && submission?.submittedAt == null && submissionTypes.any { it in ONLINE_SUBMISSION_TYPES }

private fun Assignment.scoreText(): String {
    val score = submission?.score
    val points = pointsPossible
    return when {
        score != null && points != null && points > 0 -> "${score.points()}/${points.points()}"
        score != null -> score.points()
        else -> submission?.grade.orEmpty()
    }
}

/** 10.0 → "10", 7.5 → "7.5". */
fun Double.points(): String = if (this % 1.0 == 0.0) toLong().toString() else toString()

/** The website's assignment list sections, in its order, leaving out empty ones. */
fun List<Assignment>.sections(now: Instant): List<Pair<String, List<Assignment>>> {
    val (missing, rest) = partition { it.submission?.missing == true }
    val (dated, undated) = rest.partition { it.due != null }
    val (upcoming, past) = dated.partition { it.due!! >= now }
    return listOf(
        "Missing" to missing.sortedBy { it.due },
        "Upcoming" to upcoming.sortedBy { it.due },
        "No due date" to undated,
        "Past" to past.sortedByDescending { it.due },
    ).filter { it.second.isNotEmpty() }
}

fun submissionTypesLabel(types: List<String>): String? =
    types.mapNotNull { SUBMISSION_TYPE_NAMES[it] }.distinct().joinToString(", ").ifEmpty { null }

/** "today, 23:59", "tomorrow, 09:00", "Sat 20 Sep, 23:59"; the year only when it isn't this year. */
fun dateTimeLabel(at: Instant, now: Instant, zone: ZoneId, locale: Locale): String {
    val time = at.atZone(zone)
    val today = now.atZone(zone).toLocalDate()
    val day = when (time.toLocalDate()) {
        today -> "today"
        today.plusDays(1) -> "tomorrow"
        today.minusDays(1) -> "yesterday"
        else -> time.format(DateTimeFormatter.ofPattern(if (time.year == today.year) "EEE d MMM" else "EEE d MMM yyyy", locale))
    }
    return "$day, ${time.format(DateTimeFormatter.ofPattern("HH:mm", locale))}"
}

/** "Khoa học dữ liệu-1-1-26(N01).LT/LT+TH" → "Khoa học dữ liệu": the subject, without the class section the school appends. */
fun courseTitle(name: String): String =
    SECTION_SUFFIX.find(name)?.let { name.substring(0, it.range.first).trim() }?.takeIf(String::isNotEmpty) ?: name

fun instant(iso: String?): Instant? = iso?.let {
    try {
        OffsetDateTime.parse(it).toInstant()
    } catch (e: DateTimeParseException) {
        null
    }
}

/** Where tapping a module item goes; null for sub-headers, which are only labels. */
fun ModuleItem.link(courseId: String): LmsLink? = when (type) {
    "File" -> contentId?.let(LmsLink::File)
    "Page" -> pageUrl?.let { LmsLink.Page(courseId, it) }
    "Assignment" -> contentId?.let { LmsLink.Assignment(courseId, it) }
    "ExternalUrl" -> externalUrl?.let(LmsLink::External)
    "SubHeader" -> null
    // Quizzes, discussions and external tools: the website's own page for them.
    else -> htmlUrl?.let(LmsLink::Web)
}

private val SECTION_SUFFIX = Regex("""-\d+-\d+-\d+\(""")

private val ONLINE_SUBMISSION_TYPES = setOf(
    "online_upload", "online_text_entry", "online_url", "online_quiz", "discussion_topic", "media_recording", "student_annotation",
)

private val SUBMISSION_TYPE_NAMES = mapOf(
    "online_upload" to "File upload",
    "online_text_entry" to "Text entry",
    "online_url" to "Website URL",
    "online_quiz" to "Quiz",
    "discussion_topic" to "Discussion",
    "media_recording" to "Media recording",
    "student_annotation" to "Annotation",
    "external_tool" to "External tool",
    "on_paper" to "On paper",
    "none" to "No submission",
)
