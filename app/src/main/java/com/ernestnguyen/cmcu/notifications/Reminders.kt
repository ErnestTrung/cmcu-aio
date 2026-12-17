package com.ernestnguyen.cmcu.notifications

import androidx.annotation.StringRes
import com.ernestnguyen.cmcu.R
import com.ernestnguyen.cmcu.elearning.data.ItemStatus
import com.ernestnguyen.cmcu.elearning.data.itemStatus
import com.ernestnguyen.cmcu.elearning.data.itemWindow
import com.ernestnguyen.cmcu.elearning.data.net.CourseDetail
import com.ernestnguyen.cmcu.iu.portal.ScheduleEntry
import com.ernestnguyen.cmcu.iu.portal.Transcript
import com.ernestnguyen.cmcu.lms.data.awaitingSubmission
import com.ernestnguyen.cmcu.lms.data.due
import com.ernestnguyen.cmcu.lms.data.net.Assignment
import com.ernestnguyen.cmcu.missions.MissionsState
import com.ernestnguyen.cmcu.ui.common.UiText
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

/** Long enough for a few hourly checks to land before a class, since the system can put them off. */
private const val CLASS_LEAD_MINUTES = 3 * 60

/** How long before E-Learning's week closes the student hears it isn't done: Friday, for weeks closing at the end of Sunday. */
private val ELEARNING_LEAD: Duration = Duration.ofDays(3)

/** From when a streak about to end is announced, leaving the evening to finish the day's missions. */
private const val MISSIONS_REMINDER_HOUR = 20

/** Each is a notification channel, so the student can turn them off one by one in the system's settings. */
enum class ReminderKind(@param:StringRes val channelName: Int) {
    Class(R.string.notification_channel_classes),
    Exam(R.string.notification_channel_exams),
    Assignment(R.string.notification_channel_assignments),
    Lessons(R.string.notification_channel_lessons),
    Attendance(R.string.notification_channel_attendance),
    Grades(R.string.notification_channel_grades),
    Missions(R.string.notification_channel_missions),
}

/** [key] says what this is about, and goes out once: the same key won't be sent again. An [exam] gets an "Add to calendar" button. */
data class Reminder(val key: String, val kind: ReminderKind, val text: UiText, val exam: ScheduleEntry? = null)

/**
 * Upcoming exams, classes starting soon, and today's classes the student was marked absent from.
 * Keys are the subject, date and start time, so a rescheduled exam is news. The text calls the subject by its [name],
 * which the key leaves out, so renaming a subject doesn't send its reminders again.
 */
internal fun scheduleReminders(entries: List<ScheduleEntry>, now: LocalDateTime, locale: Locale, name: (String) -> String): List<Reminder> {
    val today = now.toLocalDate()
    val minute = now.hour * 60 + now.minute
    return entries.mapNotNull { entry ->
        // Not the portal's row ID: keyed on it, the same class and exam went out again on later checks.
        val session = "${entry.subject}:${entry.date}:${entry.startTime}"
        when {
            entry.isExam -> Reminder(
                "exam:$session",
                ReminderKind.Exam,
                UiText(R.string.reminder_exam, name(entry.subject), entry.date.dayOfWeek.getDisplayName(TextStyle.FULL, locale)),
                exam = entry,
            ).takeIf { entry.date > today || entry.startMinutes > minute }
            entry.date != today -> null
            entry.startMinutes in (minute + 1)..(minute + CLASS_LEAD_MINUTES) ->
                Reminder("class:$session", ReminderKind.Class, UiText(R.string.reminder_class, name(entry.subject), entry.startTime))
            // shortcut: only today's classes are looked at, so an absence confirmed on a later day goes unannounced; look back a few days, with wording to match, if teachers often confirm late.
            entry.attended == false ->
                Reminder("missed:$session", ReminderKind.Attendance, UiText(R.string.reminder_missed_check_in, name(entry.subject)))
            else -> null
        }
    }
}

/** [assignments] of [course] still to turn in that are due tomorrow. Keyed by the deadline too, so an extended one comes round again. */
internal fun assignmentReminders(course: String, assignments: List<Assignment>, today: LocalDate, zone: ZoneId): List<Reminder> =
    assignments
        .filter { it.awaitingSubmission && it.submission?.excused != true && it.due?.atZone(zone)?.toLocalDate() == today.plusDays(1) }
        .map { Reminder("assignment:${it.id}:${it.dueAt}", ReminderKind.Assignment, UiText(R.string.reminder_assignment, course)) }

/** A graded item is open now, closes within [ELEARNING_LEAD] and isn't finished. Always-open items have no week to fall behind on. */
internal fun CourseDetail.hasUnfinishedWeek(email: String?, now: Instant, zone: ZoneId): Boolean {
    if (isLocked) return false
    return sections.filter { it.isPublished }.any { section ->
        section.lessons.filter { it.isPublished }.flatMap { it.items }.filter { it.isPublished }.any { item ->
            val window = itemWindow(section, item, email, now, zone) ?: return@any false
            val close = window.close ?: return@any false
            val unfinished = when (itemStatus(section, item, email, now, zone)) {
                is ItemStatus.InProgress, is ItemStatus.NotSubmitted, ItemStatus.NotStarted -> true
                else -> false
            }
            unfinished && window.contains(now) && now < close && close <= now + ELEARNING_LEAD
        }
    }
}

/** Every grade on the transcript as "course|score", so a corrected score counts as new too. */
internal fun Transcript.gradeKeys(): Set<String> {
    val courses = terms.flatMap { it.courses }.mapNotNull { course ->
        (course.score10 ?: course.letter ?: course.assessment)?.let { "${course.name}|$it" }
    }
    return (courses + latest.mapNotNull { grade -> grade.score?.let { "${grade.name}|$it" } }).toSet()
}

/** One reminder per course with a grade that isn't in [known], calling the course by its [name]. */
internal fun gradeReminders(grades: Set<String>, known: Set<String>, name: (String) -> String): List<Reminder> =
    (grades - known).groupBy { it.substringBeforeLast('|') }.map { (course, new) ->
        Reminder("grade:${new.first()}", ReminderKind.Grades, UiText(R.string.reminder_grades, name(course)))
    }

/** In the evening, while a streak is going and today's missions aren't all done. */
internal fun missionsReminder(state: MissionsState, now: LocalDateTime): Reminder? =
    if (now.hour < MISSIONS_REMINDER_HOUR || state.streak == 0 || state.day.isComplete) null
    else Reminder("missions-streak:${now.toLocalDate()}", ReminderKind.Missions, UiText.Plural(R.plurals.reminder_missions, state.streak))
