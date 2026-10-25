package com.ernestnguyen.cmcu.iu.portal

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GradesTest {
    @Test
    fun parseProgramsSkipsRowsWithoutId() {
        val programs = parsePrograms(
            Json.parseToJsonElement(
                """
                [
                  {"DAOTAO_TOCHUCCHUONGTRINH_ID":"P1","DAOTAO_CHUONGTRINH_TEN":"Công nghệ thông tin"},
                  {"DAOTAO_CHUONGTRINH_TEN":"no id"}
                ]
                """
            )
        )
        assertEquals(listOf(Program("P1", "Công nghệ thông tin")), programs)
    }

    @Test
    fun summaryTakesOnlyTheWholeProgramRows() {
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
        assertEquals(listOf("2025-2026" to "1", "2024-2025" to "2", "2024-2025" to "1"), terms.map { it.year to it.semester })
        assertEquals(listOf("c3"), terms[0].courses.map { it.id })
        assertEquals(listOf("c1", "c2"), terms[2].courses.map { it.id })
    }

    @Test
    fun termAverageIsTheTermsOwnNotTheCumulative() {
        val term = parseTranscript(Json.parseToJsonElement(TRANSCRIPT)).terms.single { it.year == "2024-2025" && it.semester == "1" }
        assertEquals("7.5", term.average10)
        assertEquals("3", term.average4)
        assertEquals("7.6", term.cumulative10)
        assertEquals("3.05", term.cumulative4)
        assertEquals("9", term.credits)
        assertEquals("6", term.creditsEarned)
    }

    @Test
    fun courseKeepsPortalValues() {
        val course = parseTranscript(Json.parseToJsonElement(TRANSCRIPT)).terms.flatMap { it.courses }.single { it.id == "c1" }
        assertEquals("IT101", course.code)
        assertEquals("Nhập môn lập trình", course.name)
        assertEquals("3", course.credits)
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
        assertEquals("TRR.01", owed.classSection)
    }

    @Test
    fun missingRecordsetsGiveAnEmptyTranscript() {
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
                  {"LANHOC":1,"LANTHI":1,"DIEM_THANHPHANDIEM_TEN":"Chuyên cần","DIEM":10},
                  {"LANHOC":1,"LANTHI":1,"DIEM_THANHPHANDIEM_TEN":"Giữa kỳ","DIEM":7.5},
                  {"LANHOC":1,"LANTHI":2,"DIEM_THANHPHANDIEM_TEN":"Cuối kỳ","DIEM":null}
                ]
                """
            )
        )
        assertEquals(listOf("1" to "1", "1" to "2"), attempts.map { it.studyAttempt to it.examAttempt })
        assertEquals(listOf(ComponentScore("Chuyên cần", "10"), ComponentScore("Giữa kỳ", "7.5")), attempts[0].scores)
        assertEquals(listOf(ComponentScore("Cuối kỳ", null)), attempts[1].scores)
    }

    private companion object {
        /** Shaped like KetQuaHocTapCaNhan's Data, with the decoys genHtml_TongDiem and genHtml_BangDiem filter out. */
        const val TRANSCRIPT = """
        {
          "rsDiemKetThucHocPhan": [
            {"ID":"c1","NAMHOC":"2024-2025","HOCKY":1,"DAOTAO_HOCPHAN_MA":"IT101","DAOTAO_HOCPHAN_TEN":"Nhập môn lập trình",
             "DAOTAO_HOCPHAN_HOCTRINH":3,"LANHOC":1,"LANTHI":1,"DIEM":8.0,"DIEMQUYDOI":3.5,"DIEMQUYDOI_TEN":"B+","DANHGIA_TEN":"Đạt","GHICHU":null},
            {"ID":"c2","NAMHOC":"2024-2025","HOCKY":1,"DAOTAO_HOCPHAN_TEN":"Toán rời rạc","DIEM":2.5},
            {"ID":"c3","NAMHOC":"2025-2026","HOCKY":"1","DAOTAO_HOCPHAN_TEN":"Cấu trúc dữ liệu","DIEM":9.5},
            {"ID":"c4","NAMHOC":"2024-2025","HOCKY":2,"DAOTAO_HOCPHAN_TEN":"Mạng máy tính","DIEM":7},
            {"NAMHOC":"2024-2025","HOCKY":1,"DAOTAO_HOCPHAN_TEN":"row without ID is skipped"}
          ],
          "rsDiemTrungBinhChung": [
            {"DAOTAO_THOIGIANDAOTAO_ID":null,"LOAIDIEMTRUNGBINH_MA":"TRUNGBINHCHUNG","THUOCTINHLANTINH":1,"THANGDIEM_MA":"10","DIEMTRUNGBINH":1.0},
            {"DAOTAO_THOIGIANDAOTAO_ID":null,"LOAIDIEMTRUNGBINH_MA":"TRUNGBINHCHUNG","THUOCTINHLANTINH":0,"THANGDIEM_MA":"10",
             "DIEMTRUNGBINH":7.85,"TONGSOTINCHI":21,"TONGSOTINCHICTDT":130},
            {"DAOTAO_THOIGIANDAOTAO_ID":null,"LOAIDIEMTRUNGBINH_MA":"TRUNGBINHCHUNG","THUOCTINHLANTINH":0,"THANGDIEM_MA":"4","DIEMTRUNGBINH":3.1},
            {"DAOTAO_THOIGIANDAOTAO_ID":null,"LOAIDIEMTRUNGBINH_MA":"TRUNGBINHTICHLUY","THUOCTINHLANTINH":0,"THANGDIEM_MA":"10",
             "DIEMTRUNGBINH":8.0,"TONGSOTINCHI":18},
            {"DAOTAO_THOIGIANDAOTAO_ID":null,"LOAIDIEMTRUNGBINH_MA":"TRUNGBINHTICHLUY","THUOCTINHLANTINH":0,"THANGDIEM_MA":"4","DIEMTRUNGBINH":3.2},
            {"DAOTAO_THOIGIANDAOTAO_ID":"T1","NAMHOC":"2024-2025","DAOTAO_THOIGIANDAOTAO_KY":1,"DOTHOC":"Đợt 1","PHAMVITONGHOPDIEM_TEN":"HOCKY",
             "LOAIDIEMTRUNGBINH_MA":"TRUNGBINHCHUNG","THUOCTINHLANTINH":0,"THANGDIEM_MA":"10","DIEMTRUNGBINH":1.0},
            {"DAOTAO_THOIGIANDAOTAO_ID":"T1","NAMHOC":"2024-2025","DAOTAO_THOIGIANDAOTAO_KY":1,"DOTHOC":null,"PHAMVITONGHOPDIEM_TEN":"HOCKY",
             "LOAIDIEMTRUNGBINH_MA":"TRUNGBINHCHUNG","THUOCTINHLANTINH":0,"THANGDIEM_MA":"10","DIEMTRUNGBINH":7.5,"TONGSOTINCHI":9},
            {"DAOTAO_THOIGIANDAOTAO_ID":"T1","NAMHOC":"2024-2025","DAOTAO_THOIGIANDAOTAO_KY":1,"DOTHOC":null,"PHAMVITONGHOPDIEM_TEN":"HOCKY",
             "LOAIDIEMTRUNGBINH_MA":"TRUNGBINHCHUNG","THUOCTINHLANTINH":0,"THANGDIEM_MA":"4","DIEMTRUNGBINH":3.0},
            {"DAOTAO_THOIGIANDAOTAO_ID":"T1","NAMHOC":"2024-2025","DAOTAO_THOIGIANDAOTAO_KY":1,"DOTHOC":null,"PHAMVITONGHOPDIEM_TEN":"HOCKY",
             "LOAIDIEMTRUNGBINH_MA":"TRUNGBINHTICHLUY","THUOCTINHLANTINH":0,"THANGDIEM_MA":"10","DIEMTRUNGBINH":7.6,"TONGSOTINCHI":6},
            {"DAOTAO_THOIGIANDAOTAO_ID":"T1","NAMHOC":"2024-2025","DAOTAO_THOIGIANDAOTAO_KY":1,"DOTHOC":null,"PHAMVITONGHOPDIEM_TEN":"HOCKY",
             "LOAIDIEMTRUNGBINH_MA":"TRUNGBINHTICHLUY","THUOCTINHLANTINH":0,"THANGDIEM_MA":"4","DIEMTRUNGBINH":3.05}
          ],
          "rsDiemMoiNhat": [
            {"ID":"n1","DAOTAO_HOCPHAN_MA":"IT201","DAOTAO_HOCPHAN_TEN":"Cấu trúc dữ liệu","DIEM":9.5}
          ],
          "rsHocPhanChuaHoanThanh": [
            {"DAOTAO_HOCPHAN_MA":"MA102","DAOTAO_HOCPHAN_TEN":"Toán rời rạc","DAOTAO_HOCPHAN_HOCTRINH":3,"DIEM":2.5,
             "DANHGIA_TEN":"Không đạt","LANHOC":1,"LANTHI":2,"THOIGIAN":"HK1 2024-2025","DIEM_DANHSACHHOC_TEN":"TRR.01"}
          ]
        }
        """
    }
}
