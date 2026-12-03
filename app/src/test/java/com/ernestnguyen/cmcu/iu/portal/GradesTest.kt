package com.ernestnguyen.cmcu.iu.portal

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GradesTest {
    @Test
    fun gradesPageFindsTheDropdownPropsInThePagePayload() {
        val flight = """
            0:{"P":null,"b":"build"}
            1:"${'$'}Sreact.fragment"
            5:T2c,text rows can mention "programs"
            and run over lines
            12:["${'$'}","div",null,{"className":"p-4","children":["${'$'}","${'$'}L24",null,{"programs":[{"id":"P1","name":"Công nghệ thông tin"},{"name":"no id"}],"initialProgramId":"P1","periods":[{"id":"R2","label":"2026_2027_1,1"},{"id":"R1","label":"2025_2026_1,3"}],"initialPeriodId":"R2","initialRegistration":{"current":[{"classId":"C1","classCode":"MATH2003-1-1-26(N01)","className":"Xác suất thống kê-1-1-26(N01).LT/LT+TH","credits":"3"}],"history":[]}}]}]
        """.trimIndent()
        val page = parseGradesPage(flight)
        assertEquals(listOf(Program("P1", "Công nghệ thông tin")), page.programs)
        assertEquals(listOf("2026_2027_1", "2025_2026_1"), page.periods.map { it.termKey })
        assertEquals("R2", page.initialPeriodId)
        assertEquals(listOf(RegisteredClass("C1", "MATH2003", "Xác suất thống kê", "3")), page.initialRegistration)
        assertTrue(parseGradesPage("<html>Login</html>").programs.isEmpty())
    }

    @Test
    fun registrationKeepsDashesInsideTheSubjectName() {
        val classes = parseRegistration(
            Json.parseToJsonElement(
                """
                {"current":[
                  {"classId":"C2","classCode":"GENE1002-1-1-26(N02)","className":"Kinh tế chính trị Mác - Lênin-1-1-26(N02).EL","credits":2},
                  {"classId":"C3","className":"Lớp lạ"},
                  {"className":"no id"}
                ],"history":[{"action":"DangKyHocTrucTiep"}]}
                """
            )
        )
        assertEquals(
            listOf(RegisteredClass("C2", "GENE1002", "Kinh tế chính trị Mác - Lênin", "2"), RegisteredClass("C3", null, "Lớp lạ", null)),
            classes,
        )
    }

    @Test
    fun ungradedProcessScoreIsNull() {
        val scores = parseProcessScores(Json.parseToJsonElement("""[{"componentName":"BT","score":"7.5"},{"componentName":"THIKTHP","score":""}]"""))
        assertEquals(listOf(ComponentScore("BT", "7.5"), ComponentScore("THIKTHP", null)), scores)
    }

    @Test
    fun summaryIsTheWholeProgram() {
        val summary = parseTranscript(Json.parseToJsonElement(TRANSCRIPT)).summary!!
        assertEquals("7.85", summary.average10)
        assertEquals("3.1", summary.average4)
        assertEquals("8", summary.cumulative10)
        assertEquals("3.2", summary.cumulative4)
        assertEquals("21", summary.creditsTaken)
        assertEquals("18", summary.creditsEarned)
        assertEquals("130", summary.programCredits)
    }

    @Test
    fun termsAreGroupedAndNewestFirst() {
        val terms = parseTranscript(Json.parseToJsonElement(TRANSCRIPT)).terms
        assertEquals(listOf("2025_2026" to "1", "2024_2025" to "2", "2024_2025" to "1"), terms.map { it.year to it.semester })
        assertEquals(listOf("c3"), terms[0].courses.map { it.id })
        assertEquals(listOf("c1", "c2"), terms[2].courses.map { it.id })
    }

    @Test
    fun termTakesItsOwnStats() {
        val terms = parseTranscript(Json.parseToJsonElement(TRANSCRIPT)).terms
        val term = terms.single { it.year == "2024_2025" && it.semester == "1" }
        assertEquals("7.5", term.average10)
        assertEquals("3", term.average4)
        assertEquals("7.6", term.cumulative10)
        assertEquals("3.05", term.cumulative4)
        assertEquals("9", term.credits)
        assertEquals("6", term.creditsEarned)
        assertNull(terms.single { it.semester == "2" }.average10)
    }

    @Test
    fun courseKeepsSiteValues() {
        val course = parseTranscript(Json.parseToJsonElement(TRANSCRIPT)).terms.flatMap { it.courses }.single { it.id == "c1" }
        assertEquals("IT101", course.code)
        assertEquals("Nhập môn lập trình", course.name)
        assertEquals("3", course.credits)
        assertEquals("1", course.studyAttempt)
        assertEquals("8", course.score10)
        assertEquals(8.0, course.scoreValue!!, 0.0)
        assertEquals("3.5", course.score4)
        assertEquals("B+", course.letter)
        assertEquals("Đạt", course.assessment)
        assertNull(course.note)
    }

    @Test
    fun latestAndOwedAreRead() {
        val transcript = parseTranscript(Json.parseToJsonElement(TRANSCRIPT))
        assertEquals(listOf(LatestGrade(code = "IT201", name = "Cấu trúc dữ liệu", score = "9.5")), transcript.latest)
        val owed = transcript.owed.single()
        assertEquals("Toán rời rạc", owed.name)
        assertEquals("2.5", owed.score)
        assertEquals("Không đạt", owed.assessment)
        assertEquals("2", owed.examAttempt)
        assertEquals("TRR.01", owed.classSection)
    }

    @Test
    fun missingSectionsGiveAnEmptyTranscript() {
        val transcript = parseTranscript(Json.parseToJsonElement("{}"))
        assertNull(transcript.summary)
        assertTrue(transcript.terms.isEmpty())
        assertTrue(transcript.latest.isEmpty())
        assertTrue(transcript.owed.isEmpty())
    }

    @Test
    fun componentScoresAreGroupedByAttempt() {
        val attempts = parseComponentScores(
            Json.parseToJsonElement(
                """
                [
                  {"componentName":"Chuyên cần","score":"10","attempt":"1","examAttempt":"1"},
                  {"componentName":"Giữa kỳ","score":"7.5","attempt":"1","examAttempt":"1"},
                  {"componentName":"Cuối kỳ","score":"","attempt":"1","examAttempt":"2"}
                ]
                """
            )
        )
        assertEquals(listOf("1" to "1", "1" to "2"), attempts.map { it.studyAttempt to it.examAttempt })
        assertEquals(listOf(ComponentScore("Chuyên cần", "10"), ComponentScore("Giữa kỳ", "7.5")), attempts[0].scores)
        assertEquals(listOf(ComponentScore("Cuối kỳ", null)), attempts[1].scores)
    }

    private companion object {
        /** Shaped like the transcript call's `data`. */
        const val TRANSCRIPT = """
        {
          "student": {"fullName":"A","studentCode":"S1"},
          "recentScores": [
            {"id":"n1","subjectCode":"IT201","subjectName":"Cấu trúc dữ liệu","score":9.5}
          ],
          "totalStats": {
            "totalCreditsProgram":"130","totalCreditsTaken":"21","cumulativeCredits":"18",
            "avg10":"7.85","avg4":"3.1","cumAvg10":"8","cumAvg4":"3.2"
          },
          "semesterStats": [
            {"year":"2024_2025","semester":"1","totalCredits":"9","cumCredits":"6","avg10":"7.5","avg4":"3","cumAvg10":"7.6","cumAvg4":"3.05"}
          ],
          "scores": [
            {"id":"c1","subjectCode":"IT101","subjectName":"Nhập môn lập trình","credits":"3","attempt":"1","examAttempt":"1",
             "score10":"8","score4":"3.5","scoreLetter":"B+","evaluation":"Đạt","note":"","year":"2024_2025","semester":"1","result":"passed"},
            {"id":"c2","subjectName":"Toán rời rạc","score10":"2.5","year":"2024_2025","semester":"1"},
            {"id":"c3","subjectName":"Cấu trúc dữ liệu","score10":"9.5","year":"2025_2026","semester":"1"},
            {"id":"c4","subjectName":"Mạng máy tính","score10":"7","year":"2024_2025","semester":"2"},
            {"subjectName":"row without id is skipped","year":"2024_2025","semester":"1"}
          ],
          "failedSubjects": [
            {"id":"f1","subjectCode":"MA102","subjectName":"Toán rời rạc","credits":"3","score":"2.5","evaluation":"Không đạt",
             "attempt":"1","examAttempt":"2","time":"HK1 2024-2025","className":"TRR.01"}
          ]
        }
        """
    }
}
