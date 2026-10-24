package com.ernestnguyen.cmcu.elearning.data

import com.ernestnguyen.cmcu.elearning.data.net.CourseDetail
import com.ernestnguyen.cmcu.elearning.data.net.LessonItem
import com.ernestnguyen.cmcu.elearning.data.net.ReOpenCondition
import com.ernestnguyen.cmcu.elearning.data.net.Section
import com.ernestnguyen.cmcu.elearning.data.net.TimeWindow
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeParseException

/** Lesson items as the website numbers them. */
enum class ItemKind {
    Video,
    Quiz,
    Article,
    Assignment,
    Mixed,
    Survey,

    /** "H5P" on the website, though it's an iSpring presentation: slides with a recorded voiceover, and quizzes between them. */
    Lecture,
    Xapi,
    Other;

    companion object {
        fun of(type: Int): ItemKind = entries.getOrNull(type) ?: Other
    }
}

val LessonItem.kind: ItemKind get() = ItemKind.of(type)

/** Where a quiz or assignment is in being marked. */
object ScoringStatus {
    const val QUEUED = 0
    const val SCORING = 1
    const val SCORED = 2
    const val REJECTED = 3
    const val NO_CHECK = 4
    const val QUIZ_FINISHED = 5
}

/** What leaving a started quiz does, by [LessonItem.exitBehavior]. */
enum class ExitBehavior {
    SubmitQuiz,
    ContinueTimer,
    StopTimer;

    companion object {
        fun of(value: Int?): ExitBehavior? = value?.let(entries::getOrNull)
    }
}

/** A stretch of time something is open in; an end that's missing is open-ended. */
data class Window(val open: Instant?, val close: Instant?) {
    /** As the website checks it: a window missing either end is always open. */
    fun contains(now: Instant): Boolean = open == null || close == null || now in open..close
}

/**
 * The API's dates come with an offset ("2026-09-13T17:00:00Z") or without one
 * ("0001-01-01T00:00:00"), which the website, like any browser, reads as local time.
 */
fun parseDate(text: String?, zone: ZoneId): Instant? {
    if (text.isNullOrBlank()) return null
    return try {
        OffsetDateTime.parse(text).toInstant()
    } catch (e: DateTimeParseException) {
        try {
            LocalDateTime.parse(text).atZone(zone).toInstant()
        } catch (e: DateTimeParseException) {
            null
        }
    }
}

/** A real date, not 0001-01-01 or 9999-12-31 standing in for "always". */
fun Instant.isRealDate(zone: ZoneId): Boolean = atZone(zone).year in 1000..9000

private fun TimeWindow?.window(zone: ZoneId): Window? =
    this?.let { Window(parseDate(it.openDate, zone), parseDate(it.closeDate, zone)) }

private fun List<ReOpenCondition>?.windowsFor(email: String?, zone: ZoneId): List<Window> =
    if (email == null) emptyList() else this.orEmpty().filter { email in it.userEmails }.mapNotNull { it.reActiveTime.window(zone) }

private fun later(a: Instant?, b: Instant?): Instant? = if (a == null || b == null) a ?: b else maxOf(a, b)

private fun earlier(a: Instant?, b: Instant?): Instant? = if (a == null || b == null) a ?: b else minOf(a, b)

/** Where two windows overlap, or null when they don't. */
private fun overlap(a: Window?, b: Window?): Window? {
    if (a == null || b == null) return a ?: b
    val open = later(a.open, b.open)
    val close = earlier(a.close, b.close)
    return if (open != null && close != null && open > close) null else Window(open, close)
}

/** Overlapping windows joined into one, earliest first. As on the website, a missing end takes the other window's. */
private fun merge(windows: List<Window>): List<Window> {
    val sorted = windows.sortedBy { it.open ?: Instant.MIN }
    val merged = mutableListOf<Window>()
    for (window in sorted) {
        val last = merged.lastOrNull()
        if (last != null && (last.close == null || window.open == null || last.close >= window.open)) {
            merged[merged.lastIndex] = Window(earlier(last.open, window.open), later(last.close, window.close))
        } else {
            merged += window
        }
    }
    return merged
}

/**
 * The window that matters for an item now, worked out as the website's outline does: the item's
 * own window inside its section's, joined with any extensions the student was given; then the one
 * open now, else the next to open, else the last to close.
 */
fun itemWindow(section: Section, item: LessonItem, email: String?, now: Instant, zone: ZoneId): Window? {
    val base = overlap(section.openCondition?.activeTime.window(zone), item.activeTime.window(zone))
    val windows = merge(section.reOpenConditions.windowsFor(email, zone) + item.reOpenConditions.windowsFor(email, zone) + listOfNotNull(base))
    return windows.firstOrNull { it.open != null && it.close != null && now in it.open..it.close }
        ?: windows.filter { it.open != null && it.open > now }.minByOrNull { it.open!! }
        ?: windows.filter { it.close != null && it.close < now }.maxByOrNull { it.close!! }
}

/** Why an item won't open yet, or anymore. */
sealed interface Lock {
    /** These sections have to be finished first. */
    data class Prerequisites(val sections: List<String>) : Lock

    /** The section goes in order, and the graded item before this one isn't done. */
    data object Sequence : Lock

    data class NotYetOpen(val opens: Instant?) : Lock

    data class Closed(val closed: Instant?) : Lock
}

/** A section counts as finished once every graded item in it is, as the website sees it; one with no lessons never is. */
fun Section.isFinished(): Boolean = lessons.isNotEmpty() && lessons.all { lesson -> lesson.items.all { !it.hasGrading || it.isCompleted } }

/**
 * What keeps an item locked, by the website's rules, or null when it's open. Only graded items
 * the student hasn't finished are ever locked. The server has the last word either way.
 */
fun CourseDetail.lock(section: Section, item: LessonItem, email: String?, now: Instant, zone: ZoneId): Lock? {
    if (!item.hasGrading || item.isCompleted) return null

    val unfinished = section.openCondition?.prerequisite.orEmpty().mapNotNull { id ->
        // A prerequisite the student can't see can't be finished either, so it doesn't hold them back.
        sections.firstOrNull { it.sectionId.toString() == id }?.takeIf { !it.isFinished() }
    }
    if (unfinished.isNotEmpty()) return Lock.Prerequisites(unfinished.map { it.title.tidyTitle() })

    val graded = section.lessons.flatMap { lesson -> lesson.items.filter(LessonItem::hasGrading) }
    val index = graded.indexOfFirst { it.itemId == item.itemId }
    if (section.sequentialLearning && index > 0 && !graded[index - 1].isCompleted) return Lock.Sequence

    val extended = (section.reOpenConditions.windowsFor(email, zone) + item.reOpenConditions.windowsFor(email, zone)).any { it.contains(now) }
    val inWindow = (item.activeTime.window(zone)?.contains(now) ?: true) && (section.openCondition?.activeTime.window(zone)?.contains(now) ?: true)
    if (inWindow || extended) return null

    val window = itemWindow(section, item, email, now, zone)
    return if (window?.open != null && window.open > now) Lock.NotYetOpen(window.open) else Lock.Closed(window?.close)
}

/** Where the student is with an item, for its row in the outline. */
sealed interface ItemStatus {
    data object Completed : ItemStatus

    data class InProgress(val percent: Int) : ItemStatus

    data object NotStarted : ItemStatus

    data class Scored(val score: Double, val outOf: Double) : ItemStatus

    /** Submitted, but the score stays hidden until the answers are released. */
    data object ScoreHidden : ItemStatus

    data object Grading : ItemStatus

    data object Rejected : ItemStatus

    data class NotSubmitted(val due: Instant?) : ItemStatus

    data class Opens(val at: Instant) : ItemStatus

    data object Overdue : ItemStatus
}

/** The status the website's outline shows under an item; null for items that don't count toward progress. */
fun itemStatus(section: Section, item: LessonItem, email: String?, now: Instant, zone: ZoneId): ItemStatus? {
    if (!item.hasGrading) return null
    val progress = item.progress
    return when (item.kind) {
        ItemKind.Quiz, ItemKind.Assignment -> {
            val status = progress?.scoringStatus
            val submitted = when (status) {
                null -> progress?.isCompleted == true || item.isCompleted
                ScoringStatus.SCORED, ScoringStatus.QUIZ_FINISHED, ScoringStatus.NO_CHECK -> true
                ScoringStatus.QUEUED, ScoringStatus.SCORING -> return ItemStatus.Grading
                ScoringStatus.REJECTED -> return ItemStatus.Rejected
                else -> false
            }
            if (submitted) {
                val released = parseDate(item.openAnswerTime, zone)?.let { it <= now } ?: true
                when {
                    item.scoringStrategy == 0 -> ItemStatus.Completed
                    !released -> ItemStatus.ScoreHidden
                    else -> ItemStatus.Scored(progress?.score ?: 0.0, item.maxScore ?: 0.0)
                }
            } else {
                val window = itemWindow(section, item, email, now, zone)
                when {
                    window?.open != null && now < window.open -> ItemStatus.Opens(window.open)
                    window?.close != null && now > window.close -> ItemStatus.Overdue
                    else -> ItemStatus.NotSubmitted(window?.close?.takeIf { it.isRealDate(zone) })
                }
            }
        }
        ItemKind.Lecture, ItemKind.Video -> when {
            progress?.isCompleted == true || item.isCompleted -> ItemStatus.Completed
            (progress?.progress ?: 0.0) > 0 -> ItemStatus.InProgress(progress!!.progress.toInt())
            else -> ItemStatus.NotStarted
        }
        else -> if (progress?.isCompleted == true || item.isCompleted) ItemStatus.Completed else ItemStatus.NotStarted
    }
}

/** Section and lesson titles come with tabs and doubled spaces from the website's editor. */
fun String.tidyTitle(): String = split(WHITESPACE).filter(String::isNotEmpty).joinToString(" ")

private val WHITESPACE = Regex("""\s+""")
