package com.ernestnguyen.cmcu.edux.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import android.util.Log
import android.util.LruCache
import com.ernestnguyen.cmcu.R
import com.ernestnguyen.cmcu.edux.data.exam.ExamAvailability
import com.ernestnguyen.cmcu.edux.data.exam.ExamCodec
import com.ernestnguyen.cmcu.edux.data.exam.ExamPaper
import com.ernestnguyen.cmcu.edux.data.exam.ExamResult
import com.ernestnguyen.cmcu.edux.data.net.ApiException
import com.ernestnguyen.cmcu.edux.data.net.ChatSessionRequest
import com.ernestnguyen.cmcu.edux.data.net.EduxApi
import com.ernestnguyen.cmcu.edux.data.net.Envelope
import com.ernestnguyen.cmcu.edux.data.net.LessonDocument
import com.ernestnguyen.cmcu.edux.data.net.SessionInit
import com.ernestnguyen.cmcu.edux.data.net.Subject
import com.ernestnguyen.cmcu.edux.data.net.TutorModel
import com.ernestnguyen.cmcu.edux.data.net.apiCall
import com.ernestnguyen.cmcu.edux.data.net.require
import com.ernestnguyen.cmcu.edux.data.slide.SlideGrade
import com.ernestnguyen.cmcu.edux.data.slide.SlideQuestion
import com.ernestnguyen.cmcu.edux.data.slide.SlideQuestionAudio
import com.ernestnguyen.cmcu.edux.data.slide.SlideQuestionCodec
import com.ernestnguyen.cmcu.ui.common.UiText
import com.ernestnguyen.cmcu.ui.common.unreachable
import com.ernestnguyen.cmcu.ui.common.userText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

/** One slide as the lesson viewer shows it: the slide picture, the lesson notes and their narration. */
data class SlideContent(
    val id: String,
    val title: String?,
    /** Base64 (PNG or JPEG), a data: URI or an http(s) URL. */
    val image: String?,
    /** Markdown. */
    val notes: String?,
    val audioUrl: String?,
)

class EduxRepository(
    private val api: EduxApi,
    /** Same API on a client that waits minutes, for grading tests. */
    private val slowApi: EduxApi,
    private val http: OkHttpClient,
    private val json: Json,
) {
    private val lessons = HashMap<String, List<LessonDocument>>()

    /** Slides are mostly base64 images; keep roughly the last 16M chars of them. */
    private val slides = object : LruCache<String, SlideContent>(16_000_000) {
        override fun sizeOf(key: String, value: SlideContent) =
            (value.image?.length ?: 0) + (value.notes?.length ?: 0) + 1
    }

    private val bitmaps = object : LruCache<String, Bitmap>(48 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    suspend fun joinedSubjects(): List<Subject> = apiCall(json) { api.joinedSubjects() }.data.orEmpty()

    suspend fun tutors(subjectId: String): List<TutorModel> = apiCall(json) { api.subjectModels(subjectId) }.data.orEmpty()

    suspend fun lessons(modelId: String): List<LessonDocument> =
        apiCall(json) { api.documentSummary(modelId) }.require().documents
            .also { synchronized(lessons) { lessons[modelId] = it } }

    /** The list the lessons screen last loaded, so the slide pager opens on the same indices instantly. */
    fun cachedLessons(modelId: String): List<LessonDocument>? = synchronized(lessons) { lessons[modelId] }

    suspend fun slide(documentId: String): SlideContent {
        slides.get(documentId)?.let { return it }
        val data = apiCall(json) { api.document(documentId) }.require()
        val doc = data["current_document"] as? JsonObject ?: data
        fun text(key: String) = (doc[key] as? JsonPrimitive)?.contentOrNull?.takeIf(String::isNotBlank)
        return SlideContent(documentId, text("title"), text("image_base64"), text("content"), text("content_audio"))
            .also { slides.put(documentId, it) }
    }

    /** Decodes a slide picture, downscaled to at most [maxWidth] pixels across. */
    suspend fun slideBitmap(image: String, maxWidth: Int): Bitmap? {
        val key = "${image.hashCode()}:${image.length}:$maxWidth"
        bitmaps.get(key)?.let { return it }
        // Same rule as the website: links are http(s); everything else is base64, and JPEG base64 starts with "/9j/".
        val bytes = withContext(Dispatchers.IO) {
            if (image.startsWith("http://") || image.startsWith("https://")) {
                fetch(image)
            } else {
                Base64.decode(image.substringAfter("base64,"), Base64.DEFAULT)
            }
        }
        if (bytes == null) {
            Log.w(TAG, "Slide image didn't download: ${image.take(60)}")
            return null
        }
        val bitmap = withContext(Dispatchers.Default) {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= maxWidth) sample *= 2
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
        }
        if (bitmap == null) {
            Log.w(TAG, "Slide image isn't a bitmap Android decodes: ${image.take(60)} (${bytes.size} bytes, starts ${bytes.take(8)})")
        }
        return bitmap?.also { bitmaps.put(key, it) }
    }

    /**
     * Finds the tutor chat for one lesson slide, creating it if the student never opened it,
     * in the same three steps as the website's lesson viewer.
     */
    suspend fun lessonChatId(modelId: String, documentId: String, title: String): String = apiCall(json) {
        val found = api.findSession(documentId)
        found.chatId?.let { return@apiCall it }
        val lessonSession = found.id ?: api.initSession(SessionInit(modelId, documentId)).id
            ?: throw ApiException(0, UiText(R.string.edux_error_no_lesson_session))
        api.createChatSession(ChatSessionRequest(title, lessonSession)).chatId
            ?: throw ApiException(0, UiText(R.string.edux_error_no_chat))
    }

    /**
     * The lesson session that owns a slide's questions. The website reuses the session the chat
     * hangs off, and only starts one when the student has never opened the slide.
     */
    suspend fun lessonSessionId(modelId: String, documentId: String): String = apiCall(json) {
        api.findSession(documentId).id ?: api.initSession(SessionInit(modelId, documentId)).id
            ?: throw ApiException(0, UiText(R.string.edux_error_no_lesson_session))
    }

    /** The slide's next question, or null when the server has none left to give. */
    suspend fun slideQuestion(sessionId: String): SlideQuestion? =
        SlideQuestionCodec.question(apiCall(json) { api.slideQuestion(sessionId) })

    suspend fun gradeSlideQuestion(sessionId: String, questionId: String, answer: String): SlideGrade =
        SlideQuestionCodec.grade(
            apiCall(json) { api.gradeSlideQuestion(sessionId, SlideQuestionCodec.gradeBody(sessionId, questionId, answer)) },
        )

    suspend fun slideQuestionAudio(documentId: String, questionId: String): SlideQuestionAudio =
        SlideQuestionCodec.audio(
            runCatching { apiCall(json) { api.questionAudio("slide", "$documentId:$questionId") } }.getOrNull(),
        )

    suspend fun chat(chatId: String): JsonObject = apiCall(json) { api.chat(chatId) }

    suspend fun saveChat(chatId: String, body: JsonObject) {
        apiCall(json) { api.saveChat(chatId, body) }
    }

    /** Returns the task id, which is what stopping a reply needs. */
    suspend fun startCompletion(body: JsonObject): String? = apiCall(json) { api.completion(body) }.taskId

    suspend fun examAvailability(modelId: String): ExamAvailability = coroutineScope {
        // Either check failing leaves the website's default in place rather than blocking the test.
        val deadline = async { runCatching { apiCall(json) { api.examDeadline(modelId) }.data }.getOrNull() }
        val attempts = async { runCatching { apiCall(json) { api.examAttempts(modelId) }.data }.getOrNull() }
        ExamCodec.availability(deadline.await(), attempts.await())
    }

    suspend fun startExam(modelId: String): ExamPaper {
        val paper = ExamCodec.paper(apiCall(json) { api.startExam(ExamCodec.startBody(modelId)) }.requireOk())
        if (paper.questions.isEmpty()) throw ApiException(0, UiText(R.string.edux_error_no_questions))
        return paper
    }

    suspend fun submitExam(body: JsonObject): ExamResult =
        ExamCodec.result(apiCall(json) { slowApi.submitExam(body) }.requireOk())

    suspend fun examPassage(sessionId: String): ByteArray =
        apiCall(json) { api.examPassage(sessionId) }.use { withContext(Dispatchers.IO) { it.bytes() } }

    private fun fetch(url: String): ByteArray? =
        runCatching { http.newCall(Request.Builder().url(url).build()).execute().use { it.body?.bytes() } }.getOrNull()

    /** The exam endpoints answer HTTP 200 even on failure, with the real status in `code`. */
    private fun Envelope<JsonObject>.requireOk(): JsonObject {
        val status = code?.toIntOrNull()
        if (status != null && status !in 200..299) throw ApiException(status, message?.let(UiText::Raw) ?: UiText(R.string.edux_error_status, status))
        return data ?: throw ApiException(status ?: 0, message?.let(UiText::Raw) ?: UiText(R.string.edux_error_empty))
    }
}

private const val TAG = "EduxRepository"

/** IOExceptions from [EduxRepository] carry a message meant for the student. */
val IOException.userMessage: UiText get() = userText(unreachable(R.string.site_edux))
