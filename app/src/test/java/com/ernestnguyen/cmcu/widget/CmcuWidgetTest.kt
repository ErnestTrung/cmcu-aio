package com.ernestnguyen.cmcu.widget

import com.ernestnguyen.cmcu.iu.portal.ScheduleEntry
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class CmcuWidgetTest {
    private val today = LocalDate.of(2026, 10, 13)
    private val morning = entry("morning", start = 7, end = 9)
    private val noon = entry("noon", start = 10, end = 12)
    private val afternoon = entry("afternoon", start = 13, end = 16)
    private val day = listOf(morning, noon, afternoon)

    @Test
    fun everyRowShowsWhenTheyFit() {
        assertEquals(day, visibleRows(day, fit = 3, now = today.atTime(17, 0)))
    }

    @Test
    fun finishedClassesMakeRoomFirst() {
        assertEquals(listOf(morning, noon), visibleRows(day, fit = 2, now = today.atTime(8, 0)))
        assertEquals(listOf(noon, afternoon), visibleRows(day, fit = 2, now = today.atTime(11, 0)))
        assertEquals(listOf(afternoon), visibleRows(day, fit = 1, now = today.atTime(17, 0)))
    }

    @Test
    fun otherDaysStartFromTheirFirstClass() {
        val later = day.map { it.copy(date = today.plusDays(1)) }
        assertEquals(later.take(1), visibleRows(later, fit = 1, now = today.atTime(17, 0)))
    }

    @Test
    fun pickedDayLastsUntilMidnight() {
        val thursday = today.plusDays(2)
        assertEquals(thursday, pickedDay("$today|$thursday", today))
        assertEquals(today.plusDays(1), pickedDay("$today|$thursday", today.plusDays(1)))
        assertEquals(today, pickedDay(null, today))
        assertEquals(today, pickedDay("$today|not a day", today))
    }

    @Test
    fun fitNeverLeavesAWidgetEmpty() {
        assertEquals(2, fit(130, 64))
        assertEquals(1, fit(10, 64))
    }

    private fun entry(id: String, start: Int, end: Int) = ScheduleEntry(
        id = id,
        classSectionId = id,
        subject = id,
        classSection = null,
        room = null,
        lecturer = null,
        date = today,
        dateText = "",
        startHour = "$start",
        startMinute = "0",
        endHour = "$end",
        endMinute = "0",
        firstPeriod = null,
        lastPeriod = null,
        isExam = false,
        examShift = null,
        attendance = null,
    )
}
