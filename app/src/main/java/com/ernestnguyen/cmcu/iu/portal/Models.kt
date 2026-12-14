package com.ernestnguyen.cmcu.iu.portal

import com.ernestnguyen.cmcu.courses.matchKey
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.temporal.TemporalAdjusters
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * A sign-in to the student site. The session itself is the site's cookies in the WebView's store,
 * which every call sends; [id] tells one sign-in from the next.
 */
data class Session(val id: String)

/** One event of the site's timetable. Raw strings are kept where check-in echoes them back. */
data class ScheduleEntry(
    val id: String,
    /** `classId`, sent as `classListId` on check-in. */
    val classSectionId: String,
    val subject: String,
    val classSection: String?,
    val room: String?,
    val lecturer: String?,
    val date: LocalDate,
    /** `date` exactly as the site returned it. */
    val dateText: String,
    val startHour: String,
    val startMinute: String,
    val endHour: String,
    val endMinute: String,
    val firstPeriod: String?,
    val lastPeriod: String?,
    val isExam: Boolean,
    val examShift: String?,
    /** `attendanceInfo`, the attendance note the site shows next to the session. */
    val attendance: String?,
) {
    val startTime: String get() = clock(startHour, startMinute)

    val endTime: String get() = clock(endHour, endMinute)

    /**
     * What the teacher confirmed in [attendance]: "Có mặt" is true; "Vắng mặt" (no keyword, or the wrong one) is false.
     * Null for the excused "Vắng mặt có phép", and before the teacher confirms, whether or not the student checked in.
     * The portal adds a number in brackets, as in "Có mặt(3)".
     */
    val attended: Boolean?
        get() = when (matchKey(attendance.orEmpty().substringBefore('('))) {
            "có mặt" -> true
            "vắng mặt" -> false
            else -> null
        }

    val timeRange: String get() = "$startTime – $endTime"

    internal val startMinutes: Int
        get() = (startHour.toIntOrNull() ?: 0) * 60 + (startMinute.toIntOrNull() ?: 0)

    internal val endMinutes: Int
        get() = (endHour.toIntOrNull() ?: 0) * 60 + (endMinute.toIntOrNull() ?: 0)
}

/** How long before a class starts it already counts as the current one. */
internal const val EARLY_CHECK_IN_MINUTES = 15

/**
 * The class to check in to at [now]: today's non-exam session that is under way or starts within
 * [EARLY_CHECK_IN_MINUTES]. When sessions overlap, the one that started last wins.
 */
internal fun currentClass(entries: List<ScheduleEntry>, now: LocalDateTime): ScheduleEntry? {
    val minute = now.hour * 60 + now.minute
    return entries
        .filter { !it.isExam && it.date == now.toLocalDate() }
        .filter { it.startMinutes - EARLY_CHECK_IN_MINUTES <= minute && minute < it.endMinutes }
        .maxByOrNull { it.startMinutes }
}

/** Today's next class whose check-in window hasn't opened yet (see [currentClass]). */
internal fun nextClass(entries: List<ScheduleEntry>, now: LocalDateTime): ScheduleEntry? {
    val minute = now.hour * 60 + now.minute
    return entries
        .filter { !it.isExam && it.date == now.toLocalDate() && it.startMinutes - EARLY_CHECK_IN_MINUTES > minute }
        .minByOrNull { it.startMinutes }
}

/** The first class or exam in [entries] still to start at [now], today or later, other than the [currentClass]. */
internal fun upcoming(entries: List<ScheduleEntry>, now: LocalDateTime): ScheduleEntry? {
    val current = currentClass(entries, now)
    val today = now.toLocalDate()
    val minute = now.hour * 60 + now.minute
    return entries
        .filter { it != current && (it.date > today || it.date == today && it.startMinutes > minute) }
        .minWithOrNull(compareBy({ it.date }, { it.startMinutes }))
}

internal fun LocalDate.startOfWeek(): LocalDate = with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

internal fun encodeSchedule(entries: List<ScheduleEntry>): String =
    JsonArray(entries.map { it.toPortalJson() }).toString()

internal fun decodeSchedule(text: String): List<ScheduleEntry> = try {
    parseSchedule(Json.parseToJsonElement(text))
} catch (e: SerializationException) {
    emptyList()
}

/** Back to the site's event shape, so a stored week reads in through [parseSchedule] unchanged. */
private fun ScheduleEntry.toPortalJson(): JsonObject = buildJsonObject {
    put("id", id)
    put("classId", classSectionId)
    put("type", if (isExam) "exam" else "class")
    put("date", dateText)
    put("subjectName", subject)
    put("className", classSection)
    put("roomName", room)
    put("teacher", lecturer)
    put("startHour", startHour)
    put("startMinute", startMinute)
    put("endHour", endHour)
    put("endMinute", endMinute)
    put("startPeriod", firstPeriod)
    put("endPeriod", lastPeriod)
    put("examSession", examShift)
    put("attendanceInfo", attendance)
}

internal val PORTAL_DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy")
private val LENIENT_DATE = DateTimeFormatter.ofPattern("d/M/yyyy")

internal fun parseSchedule(data: JsonElement?): List<ScheduleEntry> =
    (data as? JsonArray).orEmpty()
        .mapNotNull { (it as? JsonObject)?.toScheduleEntry() }
        .sortedWith(compareBy({ it.date }, { it.startMinutes }))

private fun JsonObject.toScheduleEntry(): ScheduleEntry? {
    val id = text("id") ?: return null
    val dateText = text("date") ?: return null
    val date = try {
        LocalDate.parse(dateText, LENIENT_DATE)
    } catch (e: DateTimeParseException) {
        return null
    }
    return ScheduleEntry(
        id = id,
        classSectionId = text("classId").orEmpty(),
        subject = text("subjectName") ?: "—",
        classSection = text("className"),
        room = text("roomName"),
        lecturer = text("teacher"),
        date = date,
        dateText = dateText,
        startHour = text("startHour") ?: "0",
        startMinute = text("startMinute") ?: "0",
        endHour = text("endHour") ?: "0",
        endMinute = text("endMinute") ?: "0",
        firstPeriod = text("startPeriod"),
        lastPeriod = text("endPeriod"),
        isExam = text("type") == "exam",
        examShift = text("examSession"),
        attendance = text("attendanceInfo"),
    )
}

/** Field value as JavaScript would stringify it (numbers lose a trailing ".0"). */
internal fun JsonObject.text(key: String): String? {
    val value = this[key] as? JsonPrimitive ?: return null
    if (value is JsonNull) return null
    val text = if (value.isString) {
        value.content
    } else {
        val number = value.content.toDoubleOrNull()
        when {
            number == null -> value.content
            number % 1.0 == 0.0 -> number.toLong().toString()
            else -> number.toString()
        }
    }
    return text.trim().ifEmpty { null }
}

private fun clock(hour: String, minute: String) = "${hour.padStart(2, '0')}:${minute.padStart(2, '0')}"
