package com.ernestnguyen.cmcu.edux.data.net

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.jsonPrimitive

/** Most EduX endpoints answer `{code, message, data}`; errors carry the reason in `detail` too. */
@Serializable
data class Envelope<T>(val code: String? = null, val message: String? = null, val data: T? = null)

/** EduX ids (and a few counters) arrive as numbers from some endpoints and strings from others. */
object FlexStringSerializer : KSerializer<String> {
    override val descriptor = PrimitiveSerialDescriptor("FlexString", PrimitiveKind.STRING)
    override fun deserialize(decoder: Decoder): String =
        (decoder as? JsonDecoder)?.decodeJsonElement()?.jsonPrimitive?.content ?: decoder.decodeString()
    override fun serialize(encoder: Encoder, value: String) = encoder.encodeString(value)
}

typealias FlexString = @Serializable(with = FlexStringSerializer::class) String

@Serializable
data class MicrosoftCode(val code: String, val state: String)

@Serializable
data class User(
    val id: FlexString,
    val name: String? = null,
    val email: String? = null,
    /** "user" for students; "teacher", "manager", "director" or "admin" otherwise. */
    val role: String? = null,
    val avatar: String? = null,
    /** Sent in the Socket.IO `user-join` so the server knows which streams are ours. */
    @SerialName("socket_token") val socketToken: String? = null,
)

@Serializable
data class Subject(
    val id: FlexString,
    val name: String = "",
    @SerialName("subject_code") val code: String? = null,
)

@Serializable
data class Chapter(val id: FlexString, val title: String? = null, val name: String? = null)

/** A subject's "model": an AI tutor the teacher set up, usually walking through a deck of lesson slides. */
@Serializable
data class TutorModel(
    val id: FlexString,
    val title: String? = null,
    val name: String? = null,
    val description: String? = null,
    val chapter: Chapter? = null,
    /** The tutor has a timed test ("Bài kiểm tra") generated from its slides. */
    @SerialName("exist_exam") val hasExam: Boolean = false,
) {
    val displayName: String get() = title ?: name ?: id
}

@Serializable
data class DocumentSummary(val documents: List<LessonDocument> = emptyList())

/** One slide (or video) in a tutor's lesson. Each slide has its own tutor chat. */
@Serializable
data class LessonDocument(
    val id: FlexString,
    val title: String? = null,
    @SerialName("document_number") val number: FlexString? = null,
    /** "video" for clips; slides leave it unset or name another type. */
    @SerialName("item_type") val itemType: String? = null,
    /** "completed" once the student passed the slide's questions. */
    val status: String? = null,
    /** Right answers needed to pass the slide; 0 means it has no questions. */
    @SerialName("pass_questions_count") val passQuestions: FlexString? = null,
    @SerialName("video_url") val videoUrl: String? = null,
) {
    val isVideo: Boolean get() = itemType == "video"
    val isCompleted: Boolean get() = status == "completed"
    val hasQuestions: Boolean get() = !isVideo && passQuestions?.toIntOrNull() != 0
}

/** `GET /api/v1/sessions/exist`: [id] is the lesson session, [chatId] its tutor chat once one was opened. */
@Serializable
data class SessionLookup(
    val id: FlexString? = null,
    @SerialName("session_id") val chatId: FlexString? = null,
    val status: String? = null,
)

@Serializable
data class SessionInit(
    @SerialName("model_id") val modelId: String,
    @SerialName("document_id") val documentId: String,
)

@Serializable
data class IdOnly(val id: FlexString? = null)

@Serializable
data class ChatSessionRequest(val title: String, val id: String)

@Serializable
data class ChatSessionCreated(@SerialName("session_id") val chatId: FlexString? = null)

@Serializable
data class CompletionStarted(@SerialName("task_id") val taskId: String? = null)
