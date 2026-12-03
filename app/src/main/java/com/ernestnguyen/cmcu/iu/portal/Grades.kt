package com.ernestnguyen.cmcu.iu.portal

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** One entry of the grades page's program dropdown. */
data class Program(
    /** Sent as `program` with the grades calls. */
    val id: String,
    val name: String,
)

/** What the site's transcript call returns for one program, as the grades page lays it out. */
data class Transcript(
    val summary: GradeSummary?,
    /** `recentScores`, the page's newest grades. */
    val latest: List<LatestGrade>,
    /** Newest first. */
    val terms: List<Term>,
    /** `failedSubjects`, the page's "Học phần nợ" tab. */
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
    /** e.g. "2025_2026". */
    val year: String,
    val semester: String,
    val average10: String?,
    val average4: String?,
    val cumulative10: String?,
    val cumulative4: String?,
    val credits: String?,
    val creditsEarned: String?,
    val courses: List<CourseGrade>,
) {
    /** As [Period.termKey] writes it. */
    val key: String get() = "${year}_$semester"
}

/** One row of the transcript's `scores`. */
data class CourseGrade(
    /** Sent as `id` for the component scores. */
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

/** What the grades page renders in rather than serving from its API. */
data class GradesPage(
    val programs: List<Program>,
    /** The "Kết quả đăng ký học" tab's dropdown, newest first. */
    val periods: List<Period>,
    val initialPeriodId: String?,
    /** The registered classes of [initialPeriodId]. */
    val initialRegistration: List<RegisteredClass>,
)

/** One registration round. */
data class Period(
    /** Sent as `period` with the registration call. */
    val id: String,
    /** e.g. "2026_2027_1,1": year, semester, then round. */
    val label: String,
) {
    /** The term as the transcript writes it ("2026_2027_1"); a term can have several rounds. */
    val termKey: String get() = label.substringBefore(',')
}

/** One class the student registered for, finished or not. */
data class RegisteredClass(
    /** Sent as `classId` for the process scores; the same id the timetable uses. */
    val classId: String,
    /** The subject code, as the transcript writes it. */
    val code: String?,
    val name: String,
    val credits: String?,
)

/**
 * The grades page's props, from its React Server Components payload. That is one `id:json` row
 * per line, and the props are an object with `programs` in one of them.
 */
internal fun parseGradesPage(flight: String): GradesPage {
    for (line in flight.lineSequence()) {
        if ("\"programs\"" !in line) continue
        val row = try {
            Json.parseToJsonElement(line.substringAfter(':'))
        } catch (e: SerializationException) {
            continue
        }
        val props = row.findObjectWith("programs") ?: continue
        fun rows(key: String) = (props[key] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
        return GradesPage(
            programs = rows("programs").mapNotNull { obj ->
                Program(id = obj.text("id") ?: return@mapNotNull null, name = obj.text("name") ?: "—")
            },
            periods = rows("periods").mapNotNull { obj ->
                Period(id = obj.text("id") ?: return@mapNotNull null, label = obj.text("label") ?: return@mapNotNull null)
            },
            initialPeriodId = props.text("initialPeriodId"),
            initialRegistration = parseRegistration(props["initialRegistration"]),
        )
    }
    return GradesPage(emptyList(), emptyList(), null, emptyList())
}

private fun JsonElement.findObjectWith(key: String): JsonObject? = when (this) {
    is JsonObject -> if (this[key] is JsonArray) this else values.firstNotNullOfOrNull { it.findObjectWith(key) }
    is JsonArray -> firstNotNullOfOrNull { it.findObjectWith(key) }
    else -> null
}

/** A class name ends in its section, as in "Xác suất thống kê-1-1-26(N01).LT/LT+TH". */
private val SECTION_SUFFIX = Regex("""-\d+-\d+-\d+\(""")

/** The registration call's `data`, or the page's `initialRegistration`: its `current` classes. */
internal fun parseRegistration(data: JsonElement?): List<RegisteredClass> =
    ((data as? JsonObject)?.get("current") as? JsonArray).orEmpty().mapNotNull { entry ->
        val obj = entry as? JsonObject ?: return@mapNotNull null
        val name = obj.text("className") ?: "—"
        RegisteredClass(
            classId = obj.text("classId") ?: return@mapNotNull null,
            code = obj.text("classCode")?.substringBefore('-'),
            name = SECTION_SUFFIX.findAll(name).lastOrNull()?.let { name.substring(0, it.range.first) } ?: name,
            credits = obj.text("credits"),
        )
    }

/** The process-scores call's `items`. An ungraded part comes as "", which reads as no score. */
internal fun parseProcessScores(data: JsonElement?): List<ComponentScore> =
    (data as? JsonArray).orEmpty()
        .mapNotNull { it as? JsonObject }
        .map { ComponentScore(name = it.text("componentName") ?: "—", score = it.text("score")) }

/** The transcript call's `data`. */
internal fun parseTranscript(data: JsonElement?): Transcript {
    val root = data as? JsonObject
    fun rows(key: String) = (root?.get(key) as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }

    val stats = rows("semesterStats")
    val terms = rows("scores")
        .mapNotNull { row -> row.toCourseGrade()?.let { row to it } }
        .groupBy({ (row, _) -> (row.text("year") ?: "") to (row.text("semester") ?: "") }, { it.second })
        .map { (key, termCourses) ->
            val (year, semester) = key
            val stat = stats.firstOrNull { it.text("year") == year && it.text("semester") == semester }
            Term(
                year = year,
                semester = semester,
                average10 = stat?.text("avg10"),
                average4 = stat?.text("avg4"),
                cumulative10 = stat?.text("cumAvg10"),
                cumulative4 = stat?.text("cumAvg4"),
                credits = stat?.text("totalCredits"),
                creditsEarned = stat?.text("cumCredits"),
                courses = termCourses,
            )
        }
        .sortedWith(compareByDescending<Term> { it.year }.thenByDescending { it.semester.toIntOrNull() ?: 0 })

    return Transcript(
        summary = (root?.get("totalStats") as? JsonObject)?.toSummary(),
        latest = rows("recentScores").map { row ->
            LatestGrade(code = row.text("subjectCode"), name = row.text("subjectName") ?: "—", score = row.text("score"))
        },
        terms = terms,
        owed = rows("failedSubjects").map { row ->
            OwedCourse(
                code = row.text("subjectCode"),
                name = row.text("subjectName") ?: "—",
                credits = row.text("credits"),
                score = row.text("score"),
                assessment = row.text("evaluation"),
                studyAttempt = row.text("attempt"),
                examAttempt = row.text("examAttempt"),
                time = row.text("time"),
                classSection = row.text("className"),
            )
        },
    )
}

/** The component-scores call's `items`, one block per attempt as the page's "Chi tiết" dialog shows them. */
internal fun parseComponentScores(data: JsonElement?): List<ComponentAttempt> =
    (data as? JsonArray).orEmpty()
        .mapNotNull { it as? JsonObject }
        .groupBy { it.text("attempt") to it.text("examAttempt") }
        .map { (attempt, rows) ->
            ComponentAttempt(
                studyAttempt = attempt.first,
                examAttempt = attempt.second,
                scores = rows
                    .map { ComponentScore(name = it.text("componentName") ?: "—", score = it.text("score")) }
                    .distinctBy { it.name },
            )
        }

/** The transcript's `totalStats`: the averages over the whole program. */
private fun JsonObject.toSummary(): GradeSummary? = GradeSummary(
    average10 = text("avg10"),
    average4 = text("avg4"),
    cumulative10 = text("cumAvg10"),
    cumulative4 = text("cumAvg4"),
    creditsTaken = text("totalCreditsTaken"),
    creditsEarned = text("cumulativeCredits"),
    programCredits = text("totalCreditsProgram"),
).takeIf { it != GradeSummary(null, null, null, null, null, null, null) }

private fun JsonObject.toCourseGrade(): CourseGrade? = CourseGrade(
    id = text("id") ?: return null,
    code = text("subjectCode"),
    name = text("subjectName") ?: "—",
    credits = text("credits"),
    studyAttempt = text("attempt"),
    examAttempt = text("examAttempt"),
    score10 = text("score10"),
    score4 = text("score4"),
    letter = text("scoreLetter"),
    assessment = text("evaluation"),
    note = text("note"),
)
