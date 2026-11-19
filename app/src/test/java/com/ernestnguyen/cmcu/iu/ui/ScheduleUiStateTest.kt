package com.ernestnguyen.cmcu.iu.ui

import com.ernestnguyen.cmcu.iu.portal.ScheduleEntry
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ScheduleUiStateTest {
    private val day = LocalDate.of(2026, 11, 19)

    @Test
    fun weekViewShowsTheSelectedWeek() {
        assertEquals(listOf(LocalDate.of(2026, 11, 16)), ScheduleUiState(selectedDay = day).weeks)
    }

    @Test
    fun monthViewShowsEveryWeekTheMonthTouches() {
        // November 2026 starts on a Sunday and ends on a Monday.
        val expected = listOf(26 to 10, 2 to 11, 9 to 11, 16 to 11, 23 to 11, 30 to 11).map { (d, m) -> LocalDate.of(2026, m, d) }
        assertEquals(expected, ScheduleUiState(selectedDay = day, monthView = true).weeks)
    }

    @Test
    fun examMarkWinsOverClass() {
        val entries = listOf(entry(day, isExam = false), entry(day, isExam = true), entry(day.plusDays(1), isExam = false))
        val marks = ScheduleUiState(selectedDay = day, entries = entries).marks
        assertEquals(DayMark.Exam, marks[day])
        assertEquals(DayMark.Class, marks[day.plusDays(1)])
        assertNull(marks[day.plusDays(2)])
    }

    private fun entry(date: LocalDate, isExam: Boolean) = ScheduleEntry(
        id = "$date:$isExam",
        classSectionId = "L",
        subject = "S",
        classSection = null,
        room = null,
        lecturer = null,
        date = date,
        dateText = date.toString(),
        startHour = "7",
        startMinute = "0",
        endHour = "9",
        endMinute = "0",
        firstPeriod = null,
        lastPeriod = null,
        isExam = isExam,
        examShift = null,
        attendance = null,
    )
}
