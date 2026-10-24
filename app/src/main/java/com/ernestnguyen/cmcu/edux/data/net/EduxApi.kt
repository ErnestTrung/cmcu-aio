package com.ernestnguyen.cmcu.edux.data.net

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query

const val SITE_URL = "https://edux.cmcu.edu.vn"
const val API_BASE_URL = "$SITE_URL/api/"
const val SOCKET_URL = "https://api-edux.cmcu.edu.vn"
const val SOCKET_PATH = "/ws/socket.io"

/**
 * The slice of the EduX web API a student needs, as the website's own bundle calls it.
 * The site's axios base is `…/api`, so its `/api/v1/…` calls really land on `…/api/api/v1/…`.
 */
interface EduxApi {
    /** What the website's /callback page does with the code Microsoft sends back: sets the session cookie. */
    @POST("auth/outlook/exchange-token")
    suspend fun microsoftLogin(@Body body: MicrosoftCode): JsonElement

    @POST("users/logout")
    suspend fun logout(): Response<Unit>

    /** The user, either bare or wrapped in an [Envelope]. */
    @GET("users/me")
    suspend fun me(): JsonElement

    @GET("subjects/joined")
    suspend fun joinedSubjects(): Envelope<List<Subject>>

    @GET("subjects/{id}/models")
    suspend fun subjectModels(@Path("id") subjectId: String): Envelope<List<TutorModel>>

    @GET("api/v1/presentation/document-summary")
    suspend fun documentSummary(
        @Query("model_id") modelId: String,
        @Query("edit") edit: Boolean = false,
    ): Envelope<DocumentSummary>

    /** One slide: `data` is either the document itself or `{current_document, total_documents}`. */
    @GET("api/v1/presentation/document/{id}")
    suspend fun document(@Path("id") documentId: String): Envelope<JsonObject>

    @GET("api/v1/sessions/exist")
    suspend fun findSession(@Query("document_id") documentId: String): SessionLookup

    /** The next question for a slide's lesson session: `{id, question, choices, correct_answers_count, …}`. */
    @GET("api/v1/sessions/{id}/question")
    suspend fun slideQuestion(@Path("id") sessionId: String): JsonObject

    /** Grades one slide answer; the body must carry the website's HMAC signature. */
    @POST("api/v1/sessions/{id}/grades")
    suspend fun gradeSlideQuestion(@Path("id") sessionId: String, @Body body: JsonObject): JsonObject

    /** Narration for a slide question: `{question_audio, choices_audio, parts: {question, choice_A, …}}`. */
    @GET("api/v1/question-audio")
    suspend fun questionAudio(
        @Query("source") source: String,
        @Query("question_id") questionId: String,
    ): JsonObject

    @POST("api/v1/sessions/init")
    suspend fun initSession(@Body body: SessionInit): IdOnly

    @POST("api/v1/sessions")
    suspend fun createChatSession(@Body body: ChatSessionRequest): ChatSessionCreated

    /** An Open WebUI chat: `{id, title, chat: {models, history: {messages, currentId}, …}}`. */
    @GET("chat/proxy/chats/{id}")
    suspend fun chat(@Path("id") chatId: String): JsonObject

    @POST("chat/proxy/chats/{id}")
    suspend fun saveChat(@Path("id") chatId: String, @Body body: JsonObject): JsonElement

    /** Starts generation; the reply itself arrives over the socket as `chat-events`. */
    @POST("chat/proxy/completions")
    suspend fun completion(@Body body: JsonObject): CompletionStarted

    /** `{is_available, status, message, exam_deadline}` for a tutor's test. */
    @GET("exam/deadline/check/{modelId}")
    suspend fun examDeadline(@Path("modelId") modelId: String): Envelope<JsonObject>

    /** `{attempt_count}`: the website allows three. */
    @GET("exam/attempts/{modelId}")
    suspend fun examAttempts(@Path("modelId") modelId: String): Envelope<JsonObject>

    /** Generates a fresh paper: `{exam_id, session_id, exam_data, estimated_time, disallow_paste, reading_passage}`. */
    @POST("exam/start")
    suspend fun startExam(@Body body: JsonObject): Envelope<JsonObject>

    /** Grades the paper; slow, since essays are graded by AI. */
    @PUT("exam/submit")
    suspend fun submitExam(@Body body: JsonObject): Envelope<JsonObject>

    /** The test's reading passage as a PDF, Word or text file. */
    @GET("exam/session/{sessionId}/passage")
    suspend fun examPassage(@Path("sessionId") sessionId: String): ResponseBody
}
