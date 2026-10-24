package com.ernestnguyen.cmcu.edux.data.slide

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** One multiple-choice question attached to a lesson slide. */
data class SlideQuestion(
    val id: String,
    /** Markdown. */
    val text: String,
    /** Letter to option text, A first. */
    val choices: List<Pair<String, String>>,
    /** Right answers so far, as the server last reported them. */
    val correctCount: Int,
    /** Right answers needed to pass the slide. */
    val passCount: Int,
    val hideText: Boolean,
    val hideChoiceText: Boolean,
)

/** What the server says after grading one answer. */
data class SlideGrade(
    val isCorrect: Boolean,
    val correctAnswer: String?,
    val correctAnswerText: String?,
    val explanation: String?,
    /** True once the student has enough right answers and the slide is marked completed. */
    val isCompleted: Boolean,
    val currentQuestions: Int?,
    val passQuestions: Int?,
)

/** Narration for a slide question, when the teacher turned it on. */
data class SlideQuestionAudio(val questionUrl: String?, val choiceUrls: Map<String, String>)

/** Reads and writes the `/sessions/{id}/question` and `/grades` payloads the website's slide viewer uses. */
object SlideQuestionCodec {
    /** The website signs every grade request with this key; the server rejects unsigned ones. */
    private const val SIGNING_SECRET = "abccdjhjafkdshjksdahfjd"

    fun question(json: JsonObject): SlideQuestion? {
        // Some deployments wrap the payload in `{code, data}`; the website reads it bare.
        val body = (json["data"] as? JsonObject)?.takeIf { it["question"] != null } ?: json
        val text = body.text("question")?.takeIf(String::isNotBlank) ?: return null
        val choices = (body["choices"] as? JsonObject).orEmpty()
            .filterKeys { it.length == 1 && it[0] in 'A'..'Z' }
            .mapNotNull { (letter, value) -> value.text()?.let { letter to it } }
            .sortedBy { it.first }
        return SlideQuestion(
            id = body.text("id") ?: return null,
            text = text,
            choices = choices,
            correctCount = body.int("correct_answers_count") ?: 0,
            passCount = body.int("pass_questions_count") ?: 0,
            hideText = body.bool("hide_question_text"),
            hideChoiceText = body.bool("hide_choices_text"),
        )
    }

    fun grade(json: JsonObject): SlideGrade {
        val body = (json["data"] as? JsonObject)?.takeIf { it["is_correct"] != null } ?: json
        return SlideGrade(
            isCorrect = body.bool("is_correct"),
            correctAnswer = body.text("correct_answer")?.takeIf(String::isNotBlank),
            correctAnswerText = body.text("correct_answer_text")?.takeIf(String::isNotBlank),
            explanation = body.text("explanation")?.takeIf(String::isNotBlank),
            isCompleted = body.bool("is_completed"),
            currentQuestions = body.int("current_questions"),
            passQuestions = body.int("pass_questions_count"),
        )
    }

    /** `GET /api/v1/question-audio?source=slide&question_id=<document>:<question>`. */
    fun audio(json: JsonObject?): SlideQuestionAudio {
        val parts = json?.get("parts") as? JsonObject ?: return SlideQuestionAudio(null, emptyMap())
        fun url(key: String) = (parts[key] as? JsonObject)?.text("audio_url")?.takeIf(String::isNotBlank)
        val question = if (json.bool("question_audio")) url("question") else null
        val choices = if (json.bool("choices_audio")) {
            parts.entries
                .filter { it.key.startsWith("choice_") }
                .mapNotNull { (key, value) ->
                    (value as? JsonObject)?.text("audio_url")?.let { key.removePrefix("choice_") to it }
                }
                .toMap()
        } else {
            emptyMap()
        }
        return SlideQuestionAudio(question, choices)
    }

    /** `POST /api/v1/sessions/{id}/grades`, signed the way the website's axios call is. */
    fun gradeBody(
        sessionId: String,
        questionId: String,
        answer: String,
        timestamp: Long = System.currentTimeMillis(),
    ): JsonObject {
        // Keys go in sorted order because the signature is taken over the compact JSON.
        val payload = buildJsonObject {
            put("id", sessionId)
            put("question_id", questionId)
            put("timestamp", timestamp)
            put("user_answer", answer)
        }
        return buildJsonObject {
            put("id", sessionId)
            put("question_id", questionId)
            put("user_answer", answer)
            put("timestamp", timestamp)
            put("signature", sign(payload))
        }
    }

    /** HMAC-SHA256 over the compact JSON of [payload], hex encoded. */
    fun sign(payload: JsonObject): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(SIGNING_SECRET.toByteArray(), "HmacSHA256"))
        return mac.doFinal(payload.toString().toByteArray())
            .joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }
    }
}

private fun JsonObject.text(key: String): String? = this[key].text()

private fun JsonElement?.text(): String? =
    (this as? JsonPrimitive)?.takeUnless { it is JsonNull }?.contentOrNull

private fun JsonObject.bool(key: String): Boolean = (this[key] as? JsonPrimitive)?.booleanOrNull == true

private fun JsonObject.int(key: String): Int? =
    (this[key] as? JsonPrimitive)?.let { it.intOrNull ?: it.contentOrNull?.toIntOrNull() }
