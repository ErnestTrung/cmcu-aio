package com.ernestnguyen.cmcu.edux

import com.ernestnguyen.cmcu.edux.data.slide.SlideQuestionCodec
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SlideQuestionCodecTest {
    // Shaped like GET /api/v1/sessions/{id}/question, as the website's slide viewer reads it.
    private val question = Json.parseToJsonElement(
        """
        {"id":"q-7","question":"What is **2+2**?","choices":{"C":"5","A":"4","B":"3","D":"22"},
         "correct_answers_count":1,"pass_questions_count":3,
         "hide_question_text":false,"hide_choices_text":false}
        """,
    ).jsonObject

    @Test
    fun questionReadsChoicesInOrder() {
        val q = SlideQuestionCodec.question(question)!!
        assertEquals("q-7", q.id)
        assertEquals("What is **2+2**?", q.text)
        assertEquals(listOf("A" to "4", "B" to "3", "C" to "5", "D" to "22"), q.choices)
        assertEquals(1, q.correctCount)
        assertEquals(3, q.passCount)
        assertFalse(q.hideText)
    }

    @Test
    fun questionAcceptsEnvelopeAndRejectsEmpty() {
        val wrapped = Json.parseToJsonElement("""{"code":"200","data":$question}""").jsonObject
        assertEquals("q-7", SlideQuestionCodec.question(wrapped)?.id)
        assertNull(SlideQuestionCodec.question(Json.parseToJsonElement("""{"question":null}""").jsonObject))
    }

    @Test
    fun gradeReadsVerdict() {
        val grade = SlideQuestionCodec.grade(
            Json.parseToJsonElement(
                """{"is_correct":false,"correct_answer":"A","correct_answer_text":"4",
                   "explanation":"Two plus two is four.","is_completed":false,
                   "current_questions":1,"pass_questions_count":3}""",
            ).jsonObject,
        )
        assertFalse(grade.isCorrect)
        assertEquals("A", grade.correctAnswer)
        assertEquals("4", grade.correctAnswerText)
        assertEquals("Two plus two is four.", grade.explanation)
        assertEquals(1, grade.currentQuestions)
        assertEquals(3, grade.passQuestions)
    }

    @Test
    fun gradeBodyIsSignedLikeTheWebsite() {
        // Expected value computed independently with HMAC-SHA256 over the sorted compact JSON.
        val body = SlideQuestionCodec.gradeBody("s1", "q1", "A", timestamp = 1700000000000)
        assertEquals("22ba650b988efbe0213f93528a2de8175f4ebe4ebf4ba00a754a58c9f719ca9d", body["signature"].toString().trim('"'))
        assertEquals("s1", body["id"].toString().trim('"'))
        assertEquals("q1", body["question_id"].toString().trim('"'))
        assertEquals("A", body["user_answer"].toString().trim('"'))
        assertEquals("1700000000000", body["timestamp"].toString())
    }

    @Test
    fun audioReadsOnlyEnabledParts() {
        val audio = SlideQuestionCodec.audio(
            Json.parseToJsonElement(
                """{"question_audio":true,"choices_audio":true,
                   "parts":{"question":{"audio_url":"q.wav"},"choice_A":{"audio_url":"a.wav"},
                            "choice_B":{"audio_url":"b.wav"}}}""",
            ).jsonObject,
        )
        assertEquals("q.wav", audio.questionUrl)
        assertEquals(mapOf("A" to "a.wav", "B" to "b.wav"), audio.choiceUrls)

        val off = SlideQuestionCodec.audio(
            Json.parseToJsonElement(
                """{"question_audio":false,"choices_audio":false,
                   "parts":{"question":{"audio_url":"q.wav"},"choice_A":{"audio_url":"a.wav"}}}""",
            ).jsonObject,
        )
        assertNull(off.questionUrl)
        assertTrue(off.choiceUrls.isEmpty())
    }

    @Test
    fun audioToleratesMissingPayload() {
        val audio = SlideQuestionCodec.audio(null)
        assertNull(audio.questionUrl)
        assertTrue(audio.choiceUrls.isEmpty())
        assertTrue(SlideQuestionCodec.audio(JsonObject(emptyMap())).choiceUrls.isEmpty())
    }
}
