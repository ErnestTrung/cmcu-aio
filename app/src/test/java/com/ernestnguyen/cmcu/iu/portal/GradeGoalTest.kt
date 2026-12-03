package com.ernestnguyen.cmcu.iu.portal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GradeGoalTest {
    /** Xác suất thống kê on 2026-12-03: everything but the final exam. */
    private val probability = listOf(
        ComponentScore("BT", "7.5"),
        ComponentScore("CC", "9.3"),
        ComponentScore("THIKTHP", null),
        ComponentScore("TUHOC", "9.5"),
        ComponentScore("KTGK", "7.3"),
    )

    @Test
    fun averageAndNeedCountOnlyTheGradedParts() {
        val a = project(probability, Goal.A)
        assertEquals(7.8, a.average)
        assertEquals(9.2, a.need)
        assertTrue(a.reachable)
        assertEquals(8.2, project(probability, Goal.BPlus).need)
        assertFalse(project(probability, Goal.APlus).reachable)
    }

    @Test
    fun averageRoundsLikeThePortal() {
        // Khoa học dữ liệu: 8.35, which the transcript shows as 8.4.
        val scores = listOf("KTGK" to "9", "TUHOC" to "10", "THIKTHP" to "7.5", "BT" to "9", "CC" to "10").map { ComponentScore(it.first, it.second) }
        val projection = project(scores, Goal.APlus)
        assertEquals(8.4, projection.average)
        assertNull(projection.need)
        assertTrue(projection.reachable)
    }

    @Test
    fun elearningMidtermCountsAndAbsentPartsAreMissing() {
        val scores = listOf(ComponentScore("CC", "10"), ComponentScore("KTGKE", "8.8"), ComponentScore("BT", "8.5"), ComponentScore("VANDAP", "7"))
        val projection = project(scores, Goal.Pass)
        assertEquals("8.8", projection.parts.single { it.first == Component.Midterm }.second)
        assertNull(projection.parts.single { it.first == Component.SelfStudy }.second)
        assertEquals(listOf(ComponentScore("VANDAP", "7")), projection.extras)
        // 3.96 is in hand; the 55% left needs 0.04 / 0.55, rounded up to 0.1.
        assertEquals(0.1, projection.need)
    }

    @Test
    fun needIsZeroOnceTheGoalIsInHand() {
        val scores = listOf(ComponentScore("CC", "10"), ComponentScore("BT", "10"), ComponentScore("KTGK", "10"))
        assertEquals(0.0, project(scores, Goal.Pass).need)
    }

    @Test
    fun nothingGradedYet() {
        val projection = project(emptyList(), Goal.B)
        assertNull(projection.average)
        assertEquals(7.0, projection.need)
    }
}
