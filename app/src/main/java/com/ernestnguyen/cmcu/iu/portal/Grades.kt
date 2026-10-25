package com.ernestnguyen.cmcu.iu.portal

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** One entry of the grades page's program dropdown (`LayThongTinChuongTrinhHoc`). */
data class Program(
    /** `DAOTAO_TOCHUCCHUONGTRINH_ID`, sent as `strDaoTao_ChuongTrinh_Id`. */
    val id: String,
    val name: String,
)

/** What `KetQuaHocTapCaNhan` returns for one program, as the grades page lays it out. */
data class Transcript(
    val summary: GradeSummary?,
    /** `rsDiemMoiNhat`, the page's "Điểm mới" card. */
    val latest: List<LatestGrade>,
    /** Newest first. */
    val terms: List<Term>,
    /** `rsHocPhanChuaHoanThanh`, the page's "Học phần nợ" tab. */
    val owed: List<OwedCourse>,
)

/** The page's "Tổng điểm" card: the averages over the whole program. */
data class GradeSummary(
    val average10: String?,
    val average4: String?,
    val cumulative10: String?,
    val cumulative4: String?,
    val creditsTaken: String?,
    val creditsEarned: String?,
    val programCredits: String?,
)

data class Term(
    /** `NAMHOC`, e.g. "2025-2026". */
    val year: String,
    /** `HOCKY`. */
    val semester: String,
    val average10: String?,
    val average4: String?,
    val cumulative10: String?,
    val cumulative4: String?,
    val credits: String?,
    val creditsEarned: String?,
    val courses: List<CourseGrade>,
)

/** One row of `rsDiemKetThucHocPhan`. */
data class CourseGrade(
    /** Sent as `strDiem_NguoiHoc_TongKet_Id` for the component scores. */
    val id: String,
    val code: String?,
    val name: String,
    val credits: String?,
    val studyAttempt: String?,
    val examAttempt: String?,
    val score10: String?,
    val score4: String?,
    val letter: String?,
    val assessment: String?,
    val note: String?,
) {
    val scoreValue: Double? get() = score10?.toDoubleOrNull()
}

data class LatestGrade(val code: String?, val name: String, val score: String?) {
    val scoreValue: Double? get() = score?.toDoubleOrNull()
}

data class OwedCourse(
    val code: String?,
    val name: String,
    val credits: String?,
    val score: String?,
    val assessment: String?,
    val studyAttempt: String?,
    val examAttempt: String?,
    val time: String?,
    val classSection: String?,
)

/** The component scores of one study and exam attempt at a course. */
data class ComponentAttempt(val studyAttempt: String?, val examAttempt: String?, val scores: List<ComponentScore>)

data class ComponentScore(val name: String, val score: String?)

internal fun parsePrograms(data: JsonElement?): List<Program> =
    (data as? JsonArray).orEmpty().mapNotNull { row ->
        val obj = row as? JsonObject ?: return@mapNotNull null
        Program(
            id = obj.text("DAOTAO_TOCHUCCHUONGTRINH_ID") ?: return@mapNotNull null,
            name = obj.text("DAOTAO_CHUONGTRINH_TEN") ?: "—",
        )
    }

internal fun parseTranscript(data: JsonElement?): Transcript {
    val root = data as? JsonObject
    fun rows(key: String) = (root?.get(key) as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }

    val averages = rows("rsDiemTrungBinhChung")
    val courses = rows("rsDiemKetThucHocPhan").mapNotNull { row -> row.toCourseGrade()?.let { row to it } }
    val terms = courses
        .groupBy({ (row, _) -> (row.text("NAMHOC") ?: "") to (row.text("HOCKY") ?: "") }, { it.second })
        .map { (key, termCourses) ->
            val (year, semester) = key
            fun average(type: String, scale: String) = averages.firstOrNull { it.isTermAverage(type, scale, year, semester) }
            val average10 = average(AVERAGE, "10")
            val cumulative10 = average(CUMULATIVE, "10")
            Term(
                year = year,
                semester = semester,
                // The page shows the cumulative row here (genHtml_BangDiem reuses its variable); this is the term's own.
                average10 = average10?.text("DIEMTRUNGBINH"),
                average4 = average(AVERAGE, "4")?.text("DIEMTRUNGBINH"),
                cumulative10 = cumulative10?.text("DIEMTRUNGBINH"),
                cumulative4 = average(CUMULATIVE, "4")?.text("DIEMTRUNGBINH"),
                credits = average10?.text("TONGSOTINCHI"),
                creditsEarned = cumulative10?.text("TONGSOTINCHI"),
                courses = termCourses,
            )
        }
        .sortedWith(compareByDescending<Term> { it.year }.thenByDescending { it.semester.toIntOrNull() ?: 0 })

    return Transcript(
        summary = parseSummary(averages),
        latest = rows("rsDiemMoiNhat").map { row ->
            LatestGrade(code = row.text("DAOTAO_HOCPHAN_MA"), name = row.text("DAOTAO_HOCPHAN_TEN") ?: "—", score = row.text("DIEM"))
        },
        terms = terms,
        owed = rows("rsHocPhanChuaHoanThanh").map { row ->
            OwedCourse(
                code = row.text("DAOTAO_HOCPHAN_MA"),
                name = row.text("DAOTAO_HOCPHAN_TEN") ?: "—",
                credits = row.text("DAOTAO_HOCPHAN_HOCTRINH"),
                score = row.text("DIEM"),
                assessment = row.text("DANHGIA_TEN"),
                studyAttempt = row.text("LANHOC"),
                examAttempt = row.text("LANTHI"),
                time = row.text("THOIGIAN"),
                classSection = row.text("DIEM_DANHSACHHOC_TEN"),
            )
        },
    )
}

/** Rows of `LayDSDiemThanhPhanTheoTKHP`, one block per attempt as the page's "Chi tiết" modal shows them. */
internal fun parseComponentScores(data: JsonElement?): List<ComponentAttempt> =
    (data as? JsonArray).orEmpty()
        .mapNotNull { it as? JsonObject }
        .groupBy { it.text("LANHOC") to it.text("LANTHI") }
        .map { (attempt, rows) ->
            ComponentAttempt(
                studyAttempt = attempt.first,
                examAttempt = attempt.second,
                scores = rows
                    .map { ComponentScore(name = it.text("DIEM_THANHPHANDIEM_TEN") ?: "—", score = it.text("DIEM")) }
                    .distinctBy { it.name },
            )
        }

private const val AVERAGE = "TRUNGBINHCHUNG"
private const val CUMULATIVE = "TRUNGBINHTICHLUY"

/** The rows genHtml_TongDiem reads: over the whole program, not one term. */
private fun parseSummary(averages: List<JsonObject>): GradeSummary? {
    fun average(type: String, scale: String) = averages.firstOrNull {
        it.isAverage(type, scale) && it.text("DAOTAO_THOIGIANDAOTAO_ID") == null
    }
    val average10 = average(AVERAGE, "10")
    val cumulative10 = average(CUMULATIVE, "10")
    val summary = GradeSummary(
        average10 = average10?.text("DIEMTRUNGBINH"),
        average4 = average(AVERAGE, "4")?.text("DIEMTRUNGBINH"),
        cumulative10 = cumulative10?.text("DIEMTRUNGBINH"),
        cumulative4 = average(CUMULATIVE, "4")?.text("DIEMTRUNGBINH"),
        creditsTaken = average10?.text("TONGSOTINCHI"),
        creditsEarned = cumulative10?.text("TONGSOTINCHI"),
        programCredits = average10?.text("TONGSOTINCHICTDT"),
    )
    return summary.takeIf { it != GradeSummary(null, null, null, null, null, null, null) }
}

private fun JsonObject.isAverage(type: String, scale: String) =
    text("LOAIDIEMTRUNGBINH_MA") == type && text("THANGDIEM_MA") == scale && text("THUOCTINHLANTINH") == "0"

/** The rows genHtml_BangDiem reads for one term's footer. */
private fun JsonObject.isTermAverage(type: String, scale: String, year: String, semester: String) =
    isAverage(type, scale) &&
        text("DAOTAO_THOIGIANDAOTAO_ID") != null &&
        text("NAMHOC") == year &&
        text("DAOTAO_THOIGIANDAOTAO_KY") == semester &&
        text("DOTHOC") == null &&
        text("PHAMVITONGHOPDIEM_TEN") == "HOCKY"

private fun JsonObject.toCourseGrade(): CourseGrade? = CourseGrade(
    id = text("ID") ?: return null,
    code = text("DAOTAO_HOCPHAN_MA"),
    name = text("DAOTAO_HOCPHAN_TEN") ?: "—",
    credits = text("DAOTAO_HOCPHAN_HOCTRINH"),
    studyAttempt = text("LANHOC"),
    examAttempt = text("LANTHI"),
    score10 = text("DIEM"),
    score4 = text("DIEMQUYDOI"),
    letter = text("DIEMQUYDOI_TEN"),
    assessment = text("DANHGIA_TEN"),
    note = text("GHICHU"),
)
