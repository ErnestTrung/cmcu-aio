package com.ernestnguyen.cmcu.edux.data.exam

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import java.time.Instant

/** A spoken prompt: listening questions hide their text and only give the audio. */
data class Prompt(val text: String, val audioUrl: String?, val hideText: Boolean)

sealed interface ExamQuestion {
    /** The paper's own id for the question, e.g. "12" or "mcq-12". */
    val id: String
    val prompt: Prompt
    val points: Double

    data class MultipleChoice(
        override val id: String,
        override val prompt: Prompt,
        override val points: Double,
        /** Letter to option text, A first. */
        val options: List<Pair<String, String>>,
        val optionAudio: Map<String, String>,
        val hideOptionText: Boolean,
    ) : ExamQuestion

    data class FillBlank(override val id: String, override val prompt: Prompt, override val points: Double) : ExamQuestion

    data class Essay(override val id: String, override val prompt: Prompt, override val points: Double) : ExamQuestion

    data class TrueFalse(
        override val id: String,
        override val prompt: Prompt,
        override val points: Double,
        val statements: List<Prompt>,
    ) : ExamQuestion
}

sealed interface ExamAnswer {
    data class Choice(val letter: String) : ExamAnswer
    data class Text(val value: String) : ExamAnswer
    /** Statement index to true/false; statements left unset are missing. */
    data class Statements(val values: Map<Int, Boolean>) : ExamAnswer
}

data class ExamPaper(
    /** Echoed back verbatim on submit, number or string as the server sent it. */
    val sessionId: JsonElement,
    val title: String?,
    val durationMinutes: Int,
    val disallowPaste: Boolean,
    /** "pdf", "docx", "text" or "unsupported" when the test comes with a reading passage. */
    val passageViewer: String?,
    val questions: List<ExamQuestion>,
)

data class ExamAvailability(
    val available: Boolean,
    val message: String?,
    val deadline: String?,
    val attemptsUsed: Int,
) {
    val attemptsLeft: Int get() = (MAX_ATTEMPTS - attemptsUsed).coerceAtLeast(0)

    companion object {
        /** Hard-coded on the website too. */
        const val MAX_ATTEMPTS = 3
    }
}

/** A test already handed in. */
data class ExamAttempt(
    val resultId: String,
    val score: Double,
    val maxScore: Double,
    val completedAt: Instant?,
    val durationSeconds: Long?,
)

data class ExamResult(
    val totalScore: Double,
    val maxScore: Double,
    val durationSeconds: Long?,
    val overall: String?,
    val strengths: List<String>,
    val gaps: List<String>,
    val recommendations: List<String>,
    val details: List<ResultDetail>,
)

data class ResultDetail(
    val question: String,
    val type: String,
    val correct: Boolean,
    val score: Double,
    val maxScore: Double,
    val yourAnswer: String,
    val correctAnswer: String,
    val feedback: String?,
    val explanation: String?,
)

/** Reads and writes the `/exam/…` payloads the way the website's test component does. */
object ExamCodec {
    fun startBody(modelId: String): JsonObject = buildJsonObject {
        put("model_id", modelId)
        // Literal values the website sends; the server picks the real subject from the model.
        put("subject", "string")
        put("difficulty", "medium")
        put("force_new_session", true)
    }

    fun paper(data: JsonObject): ExamPaper {
        val exam = data.obj("exam_data")
        val questions = buildList {
            exam?.array("multiple_choice")?.forEach { q ->
                val o = q as? JsonObject ?: return@forEach
                val options = o.obj("options").orEmpty()
                    .filterKeys { it.length == 1 && it[0] in 'A'..'Z' }
                    .mapNotNull { (k, v) -> v.text()?.let { k to it } }
                    .sortedBy { it.first }
                add(
                    ExamQuestion.MultipleChoice(
                        id = o.text("id") ?: return@forEach,
                        prompt = o.prompt(),
                        points = 2.0,
                        options = options,
                        optionAudio = o.obj("choices_audio").orEmpty().mapNotNull { (k, v) -> v.text()?.let { k to it } }.toMap(),
                        hideOptionText = o.bool("hide_choices_text"),
                    ),
                )
            }
            exam?.array("fill_in_blank")?.forEach { q ->
                val o = q as? JsonObject ?: return@forEach
                add(ExamQuestion.FillBlank(o.text("id") ?: return@forEach, o.prompt(), 1.0))
            }
            exam?.array("essay")?.forEach { q ->
                val o = q as? JsonObject ?: return@forEach
                add(ExamQuestion.Essay(o.text("id") ?: return@forEach, o.prompt(), o.number("max_points") ?: 5.0))
            }
            exam?.array("true_false")?.forEach { q ->
                val o = q as? JsonObject ?: return@forEach
                val statements = o.array("statements").orEmpty().mapNotNull { s ->
                    (s as? JsonObject)?.let { Prompt(it.text("text").orEmpty(), it.text("audio_url"), it.bool("hide_text")) }
                }
                add(ExamQuestion.TrueFalse(o.text("id") ?: return@forEach, o.prompt(), o.number("max_points") ?: 1.5, statements))
            }
        }
        val passage = data.obj("reading_passage")?.takeIf { it.bool("enabled") }
        return ExamPaper(
            sessionId = data["session_id"] ?: JsonNull,
            title = data.text("title"),
            durationMinutes = data.number("estimated_time")?.toInt()?.takeIf { it > 0 } ?: 45,
            // The website treats anything but an explicit false as "no pasting".
            disallowPaste = (data["disallow_paste"] as? JsonPrimitive)?.booleanOrNull != false,
            passageViewer = passage?.let { it.text("viewer") ?: "unsupported" },
            questions = questions,
        )
    }

    /** Whether the website would count [answer] as answered (needed before a manual submit). */
    fun isAnswered(question: ExamQuestion, answer: ExamAnswer?): Boolean = when (answer) {
        null -> false
        is ExamAnswer.Choice -> question is ExamQuestion.MultipleChoice
        is ExamAnswer.Text -> answer.value.isNotBlank()
        is ExamAnswer.Statements -> question is ExamQuestion.TrueFalse &&
            question.statements.isNotEmpty() && question.statements.indices.all { it in answer.values }
    }

    /**
     * `PUT /exam/submit`. Blank text answers are left out, as the website drops them; question ids
     * lose their "mcq-"/"fib-"/"essay-" prefix and go as numbers.
     */
    fun submitBody(paper: ExamPaper, answers: Map<String, ExamAnswer>): JsonObject = buildJsonObject {
        put("session_id", paper.sessionId)
        put("answers", buildJsonArray {
            for (q in paper.questions) {
                val value: JsonElement = when (val a = answers[q.id]) {
                    is ExamAnswer.Choice -> JsonPrimitive(a.letter)
                    is ExamAnswer.Text -> a.value.takeIf(String::isNotBlank)?.let { JsonPrimitive(it) } ?: continue
                    is ExamAnswer.Statements -> if (a.values.isEmpty()) continue else buildJsonObject {
                        for ((i, v) in a.values.toSortedMap()) put("stmt_${i + 1}", v)
                    }
                    null -> continue
                }
                add(buildJsonObject {
                    put("question_id", questionNumber(q.id))
                    put("answer", value)
                })
            }
        })
    }

    fun availability(deadline: JsonObject?, attempts: JsonObject?): ExamAvailability = ExamAvailability(
        // A failed check doesn't block the student on the website either.
        available = deadline?.let { (it["is_available"] as? JsonPrimitive)?.booleanOrNull } ?: true,
        message = deadline?.text("message")?.takeIf(String::isNotBlank),
        deadline = deadline?.text("exam_deadline"),
        attemptsUsed = (attempts?.get("attempt_count") as? JsonPrimitive)?.intOrNull ?: 0,
    )

    /** Newest first. */
    fun history(data: JsonObject): List<ExamAttempt> = data.array("exam_history").orEmpty().mapNotNull { e ->
        val o = e as? JsonObject ?: return@mapNotNull null
        ExamAttempt(
            resultId = o.text("result_id") ?: return@mapNotNull null,
            score = o.number("score") ?: 0.0,
            maxScore = o.number("max_score") ?: 0.0,
            completedAt = o.number("completion_time")?.let { Instant.ofEpochSecond(it.toLong()) },
            durationSeconds = o.number("duration_seconds")?.toLong(),
        )
    }.sortedByDescending { it.completedAt }

    fun result(data: JsonObject): ExamResult {
        val summary = data.obj("grading_summary") ?: data.obj("scores")
        val assessment = data.obj("overall_assessment")
        return ExamResult(
            totalScore = summary?.number("total_score") ?: 0.0,
            maxScore = summary?.number("max_score") ?: 0.0,
            durationSeconds = data.number("duration_seconds")?.toLong(),
            overall = assessment?.text("general_comment") ?: data.text("message"),
            strengths = (assessment?.get("knowledge_mastered") ?: data["strengths"]).strings(),
            gaps = (assessment?.get("knowledge_gaps") ?: data["weaknesses"]).strings(),
            recommendations = assessment?.get("recommendations").strings(),
            details = data.array("detailed_scores").orEmpty().mapNotNull { d ->
                val o = d as? JsonObject ?: return@mapNotNull null
                ResultDetail(
                    question = o.text("question").orEmpty(),
                    type = o.text("question_type").orEmpty(),
                    correct = o.bool("is_correct"),
                    score = o.number("score") ?: 0.0,
                    maxScore = o.number("max_score") ?: 0.0,
                    yourAnswer = display(o["user_answer_content"] ?: o["user_answer"]),
                    correctAnswer = display(o["correct_answer_content"] ?: o["correct_answer"]),
                    feedback = o.text("feedback")?.takeIf(String::isNotBlank),
                    explanation = o.text("explanation")?.takeIf(String::isNotBlank),
                )
            },
        )
    }

    private fun questionNumber(id: String): JsonPrimitive {
        val bare = id.replace(Regex("^(mcq|fib|essay)-"), "")
        return bare.toLongOrNull()?.let { JsonPrimitive(it) } ?: JsonPrimitive(bare)
    }

    /** True/false answers come back as `{stmt_1: true, …}`; everything else is text. */
    private fun display(e: JsonElement?): String = when (e) {
        null, JsonNull -> "—"
        is JsonPrimitive -> when (e.booleanOrNull) {
            true -> "Đúng"
            false -> "Sai"
            null -> e.content
        }
        is JsonObject -> e.entries.joinToString("\n") { (k, v) -> "${k.removePrefix("stmt_")}. ${display(v)}" }
        is JsonArray -> e.joinToString("\n") { display(it) }
    }
}

private fun JsonObject.prompt() = Prompt(text("question").orEmpty(), text("question_audio_url"), bool("hide_question_text"))

private fun JsonObject.obj(key: String) = this[key] as? JsonObject

private fun JsonObject.array(key: String) = this[key] as? JsonArray

private fun JsonObject.text(key: String) = this[key].text()

private fun JsonElement?.text(): String? = (this as? JsonPrimitive)?.takeUnless { it is JsonNull }?.contentOrNull

private fun JsonObject.bool(key: String) = (this[key] as? JsonPrimitive)?.booleanOrNull == true

private fun JsonObject.number(key: String) = (this[key] as? JsonPrimitive)?.doubleOrNull

private fun JsonElement?.strings(): List<String> = when (this) {
    is JsonArray -> mapNotNull { it.text()?.takeIf(String::isNotBlank) }
    is JsonPrimitive -> listOfNotNull(text()?.takeIf(String::isNotBlank))
    else -> emptyList()
}
