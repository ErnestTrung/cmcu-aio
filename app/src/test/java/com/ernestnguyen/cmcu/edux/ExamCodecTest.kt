package com.ernestnguyen.cmcu.edux

import com.ernestnguyen.cmcu.edux.data.exam.ExamAnswer
import com.ernestnguyen.cmcu.edux.data.exam.ExamAttempt
import com.ernestnguyen.cmcu.edux.data.exam.ExamCodec
import com.ernestnguyen.cmcu.edux.data.exam.ExamQuestion
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class ExamCodecTest {
    // Shaped like the `data` of POST /exam/start, as the website's test component reads it.
    private val start = Json.parseToJsonElement(
        """
        {"exam_id":5,"session_id":77,"estimated_time":30,
         "reading_passage":{"enabled":true,"viewer":"pdf"},
         "exam_data":{
           "multiple_choice":[{"id":"mcq-12","question":"2+2?","options":{"C":"5","A":"4","B":"3","D":"22"},
                               "choices_audio":{"A":"https://a/a.wav"},"hide_choices_text":false}],
           "fill_in_blank":[{"id":13,"question":"Capital of Vietnam: ___"}],
           "essay":[{"id":"essay-14","question":"Explain.","max_points":10}],
           "true_false":[{"id":15,"question":"Mark each","statements":[{"text":"a"},{"text":"b","audio_url":"u","hide_text":true}]}]
         }}
        """,
    ).jsonObject

    @Test
    fun paperReadsEveryQuestionType() {
        val paper = ExamCodec.paper(start)
        assertEquals(JsonPrimitive(77), paper.sessionId)
        assertEquals(30, paper.durationMinutes)
        assertEquals("pdf", paper.passageViewer)
        // No disallow_paste field means pasting is off, as on the website.
        assertTrue(paper.disallowPaste)
        assertEquals(listOf("mcq-12", "13", "essay-14", "15"), paper.questions.map { it.id })

        val mc = paper.questions[0] as ExamQuestion.MultipleChoice
        assertEquals(listOf("A" to "4", "B" to "3", "C" to "5", "D" to "22"), mc.options)
        assertEquals(mapOf("A" to "https://a/a.wav"), mc.optionAudio)
        assertEquals(10.0, paper.questions[2].points, 0.0)
        val tf = paper.questions[3] as ExamQuestion.TrueFalse
        assertTrue(tf.statements[1].hideText)
        assertEquals("u", tf.statements[1].audioUrl)
    }

    @Test
    fun submitBodyMatchesTheWebsite() {
        val paper = ExamCodec.paper(start)
        val body = ExamCodec.submitBody(
            paper,
            mapOf(
                "mcq-12" to ExamAnswer.Choice("A"),
                "13" to ExamAnswer.Text("   "),
                "essay-14" to ExamAnswer.Text("Because."),
                "15" to ExamAnswer.Statements(mapOf(1 to false, 0 to true)),
            ),
        )
        assertEquals(
            Json.parseToJsonElement(
                """
                {"session_id":77,"answers":[
                  {"question_id":12,"answer":"A"},
                  {"question_id":14,"answer":"Because."},
                  {"question_id":15,"answer":{"stmt_1":true,"stmt_2":false}}
                ]}
                """,
            ),
            body,
        )
    }

    @Test
    fun answeredMeansWhatTheWebsiteRequiresBeforeSubmitting() {
        val tf = ExamCodec.paper(start).questions[3]
        assertFalse(ExamCodec.isAnswered(tf, ExamAnswer.Statements(mapOf(0 to true))))
        assertTrue(ExamCodec.isAnswered(tf, ExamAnswer.Statements(mapOf(0 to true, 1 to false))))
        val essay = ExamCodec.paper(start).questions[2]
        assertFalse(ExamCodec.isAnswered(essay, ExamAnswer.Text(" ")))
        assertFalse(ExamCodec.isAnswered(essay, null))
    }

    // Shaped like the `data` of GET /exam/history, as the website's history component reads it.
    @Test
    fun historyIsNewestFirstAndSkipsWhatCantBeOpened() {
        val history = ExamCodec.history(
            Json.parseToJsonElement(
                """
                {"exam_history":[
                  {"result_id":"old","score":6,"max_score":10,"percentage":60,"completion_time":1764000000,"duration_seconds":125},
                  {"score":1,"max_score":10,"completion_time":1764000001},
                  {"result_id":"new","score":8.5,"max_score":10,"completion_time":1765000000.5,"duration_seconds":null}
                ],"statistics":null}
                """,
            ).jsonObject,
        )
        assertEquals(
            listOf(
                ExamAttempt("new", 8.5, 10.0, Instant.ofEpochSecond(1765000000), null),
                ExamAttempt("old", 6.0, 10.0, Instant.ofEpochSecond(1764000000), 125),
            ),
            history,
        )
        assertTrue(ExamCodec.history(Json.parseToJsonElement("""{"exam_history":null}""").jsonObject).isEmpty())
    }

    @Test
    fun resultAndAvailability() {
        val result = ExamCodec.result(
            Json.parseToJsonElement(
                """
                {"result_id":9,"grading_summary":{"total_score":7.5,"max_score":10},"duration_seconds":125,
                 "overall_assessment":{"general_comment":"Good","knowledge_mastered":["sums"],"knowledge_gaps":"capitals"},
                 "detailed_scores":[
                   {"question":"Mark each","question_type":"true_false","is_correct":false,"score":0.5,"max_score":1.5,
                    "user_answer":{"stmt_1":true,"stmt_2":true},"correct_answer":{"stmt_1":true,"stmt_2":false}}
                 ]}
                """,
            ).jsonObject,
        )
        assertEquals(7.5, result.totalScore, 0.0)
        assertEquals(125L, result.durationSeconds)
        assertEquals(listOf("sums"), result.strengths)
        assertEquals(listOf("capitals"), result.gaps)
        assertEquals("1. Đúng\n2. Sai", result.details.single().correctAnswer)

        val open = ExamCodec.availability(null, null)
        assertTrue(open.available)
        assertEquals(3, open.attemptsLeft)
        val used = ExamCodec.availability(
            Json.parseToJsonElement("""{"is_available":false,"message":"Closed"}""").jsonObject,
            Json.parseToJsonElement("""{"attempt_count":3}""").jsonObject,
        )
        assertFalse(used.available)
        assertEquals("Closed", used.message)
        assertEquals(0, used.attemptsLeft)
    }
}
