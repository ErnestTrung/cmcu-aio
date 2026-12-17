package com.ernestnguyen.cmcu.missions

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MissionDayTest {
    private val today = LocalDate.of(2026, 12, 17)

    private fun check(
        slides: Map<String, Boolean>? = emptyMap(),
        untested: Boolean? = false,
        testedToday: Boolean? = false,
        classesToday: Boolean? = true,
        items: Map<String, Boolean>? = emptyMap(),
        itemsOpen: Boolean? = false,
    ) = MissionCheck(slides, untested, testedToday, classesToday, items, itemsOpen)

    private fun slides(passed: Int, left: Int, prefix: String = "s") =
        (0 until passed).associate { "$prefix$it" to true } + (passed until passed + left).associate { "$prefix$it" to false }

    @Test
    fun onlyWhatWasLeftWhenFirstSeenCounts() {
        val tracker = Tracker().update(mapOf("a" to true, "b" to false))
            .update(mapOf("a" to true, "b" to true, "c" to false))
            .update(mapOf("a" to true, "b" to true, "c" to true, "d" to true))
        // "a" was done before today and "d" was first seen done; "b" and "c" were passed today.
        assertEquals(setOf("b", "c"), tracker.finished)
    }

    @Test
    fun slideGoalIsCappedAtTwentyAndAtWhatsLeft() {
        assertEquals(20, MissionDay("d").after(check(slides = slides(5, 40))).slideGoal)
        assertEquals(7, MissionDay("d").after(check(slides = slides(5, 7))).slideGoal)
        val none = MissionDay("d").after(check(slides = slides(5, 0)))
        assertEquals(0, none.slideGoal)
        assertEquals(0, none.copy(opened = true).left)
    }

    @Test
    fun goalStaysForTheDayAndProgressCounts() {
        val start = MissionDay("d", opened = true).after(check(slides = slides(0, 3)))
        val later = start.after(check(slides = slides(2, 1)))
        assertEquals(3, later.slideGoal)
        assertEquals(2, later.slidesDone)
        assertFalse(later.isComplete)
        assertTrue(later.after(check(slides = slides(3, 0))).isComplete)
    }

    @Test
    fun testOnlyOnDaysWithoutClassesWhileALessonIsUntested() {
        assertEquals(false, MissionDay("d").after(check(classesToday = true, untested = true)).test)
        assertEquals(false, MissionDay("d").after(check(classesToday = false, untested = false)).test)
        assertEquals(true, MissionDay("d").after(check(classesToday = false, untested = true)).test)
        assertNull(MissionDay("d").after(check(classesToday = null, untested = true)).test)
        assertNull(MissionDay("d").after(check(classesToday = false, untested = null)).test)

        val given = MissionDay("d", opened = true).after(check(classesToday = false, untested = true))
        assertFalse(given.isComplete)
        assertTrue(given.after(check(classesToday = false, untested = false, testedToday = true)).isComplete)
    }

    @Test
    fun elearningItemDoneToday() {
        val given = MissionDay("d", opened = true).after(check(items = mapOf("x" to false, "y" to true), itemsOpen = true))
        assertEquals(true, given.elearning)
        assertFalse(given.isComplete)
        assertTrue(given.after(check(items = mapOf("x" to true, "y" to true))).isComplete)
    }

    @Test
    fun unsettledSiteBlocksTheDayUntilItAnswers() {
        val day = MissionDay("d", opened = true).after(check(slides = null))
        assertTrue(day.undecided)
        assertFalse(day.isComplete)
        assertTrue(day.after(check()).isComplete)
    }

    @Test
    fun notOpenedIsNotComplete() {
        assertFalse(MissionDay("d").after(check()).isComplete)
    }

    @Test
    fun streak() {
        val first = Streak().extend(today)
        assertEquals(Streak(1, "2026-12-17"), first)
        assertEquals(first, first.extend(today))
        assertEquals(2, first.extend(today.plusDays(1)).days)
        assertEquals(1, first.extend(today.plusDays(2)).days)

        assertEquals(1, first.current(today))
        assertEquals(1, first.current(today.plusDays(1)))
        assertEquals(0, first.current(today.plusDays(2)))
    }
}
