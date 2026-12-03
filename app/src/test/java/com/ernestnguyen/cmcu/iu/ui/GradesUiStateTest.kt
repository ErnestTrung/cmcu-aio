package com.ernestnguyen.cmcu.iu.ui

import com.ernestnguyen.cmcu.iu.portal.CourseGrade
import com.ernestnguyen.cmcu.iu.portal.Period
import com.ernestnguyen.cmcu.iu.portal.RegisteredClass
import com.ernestnguyen.cmcu.iu.portal.Term
import com.ernestnguyen.cmcu.iu.portal.Transcript
import org.junit.Assert.assertEquals
import org.junit.Test

class GradesUiStateTest {
    private val transcript = Transcript(
        summary = null,
        latest = emptyList(),
        terms = listOf(term("2025_2026", "2", "INFO2013"), term("2025_2026", "1", "MATH2002")),
        owed = emptyList(),
    )
    private val periods = listOf(Period("R3", "2026_2027_1,1"), Period("R2", "2025_2026_1,3"), Period("R1", "2025_2026_1,1"))

    @Test
    fun termsComeFromBothSourcesNewestFirst() {
        val state = GradesUiState(transcript = transcript, periods = periods)
        assertEquals(listOf("2026_2027_1", "2025_2026_2", "2025_2026_1"), state.termKeys)
        assertEquals("2026_2027_1", state.selectedTerm)
    }

    @Test
    fun unfinishedMergesTheTermsRoundsAndLeavesOutGradedCourses() {
        val registered = mapOf(
            "R1" to listOf(registered("A", "MATH2002"), registered("B", "GENE1009")),
            "R2" to listOf(registered("B", "GENE1009"), registered("C", "PROG2005")),
            "R3" to listOf(registered("D", "MATH2003")),
        )
        val state = GradesUiState(transcript = transcript, periods = periods, registered = registered, termKey = "2025_2026_1")
        assertEquals(listOf("B", "C"), state.unfinished.map { it.classId })
        assertEquals(listOf("MATH2002"), state.term?.courses?.map { it.code })
    }

    private fun registered(id: String, code: String) = RegisteredClass(id, code, code, "3")

    private fun term(year: String, semester: String, code: String) = Term(
        year = year,
        semester = semester,
        average10 = null,
        average4 = null,
        cumulative10 = null,
        cumulative4 = null,
        credits = null,
        creditsEarned = null,
        courses = listOf(CourseGrade(code, code, code, null, null, null, "8", null, null, null, null)),
    )
}
