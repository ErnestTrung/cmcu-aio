package com.ernestnguyen.cmcu.elearning.data

import android.webkit.MimeTypeMap
import com.ernestnguyen.cmcu.R
import com.ernestnguyen.cmcu.elearning.data.net.CourseDetail
import com.ernestnguyen.cmcu.elearning.data.net.ElearningApi
import com.ernestnguyen.cmcu.elearning.data.net.ElearningCourse
import com.ernestnguyen.cmcu.elearning.data.net.ElearningException
import com.ernestnguyen.cmcu.elearning.data.net.ItemContent
import com.ernestnguyen.cmcu.ui.common.UiText
import com.ernestnguyen.cmcu.ui.common.UserFacingException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.time.Instant

/** The website sends a heartbeat this often while any of its pages is open... */
private const val HEARTBEAT_EVERY_MS = 180_000L

/** ...and no sooner than this after the last one, however often pages open. */
private const val HEARTBEAT_MIN_GAP_MS = 162_000L

/** An item the student has open, with what the website's activity log and progress saves name it by. */
data class OpenItem(val courseId: Int, val courseTitle: String, val itemId: String, val title: String)

/** The website's activity log entries, by the number it sends. */
enum class Activity(val code: Int) {
    StartSession(1),
    EndSession(2),
    Complete(5),
}

/** A course file saved on the phone, ready for a viewer app. */
class DownloadedFile(val file: File, val mimeType: String)

class ElearningRepository(
    private val api: ElearningApi,
    private val session: ElearningSession,
    private val http: OkHttpClient,
    /** Where downloaded PDFs go. */
    private val filesDir: File,
    /** For saves and log entries that should finish even if the screen that started them closes. */
    private val scope: CoroutineScope,
) {
    @Volatile
    private var lastHeartbeat = 0L

    suspend fun courses(): List<ElearningCourse> = api.enrolledCourses()

    suspend fun course(code: String): CourseDetail = api.courseDetail(code)

    suspend fun itemContent(courseCode: String, itemId: String): ItemContent = api.itemContent(courseCode, itemId)

    /**
     * Saves an item's progress the way the website does, and logs the item complete when the
     * server says the save finished it. Runs to the end even if the caller stops waiting.
     * [slide] is where a lecture is up to; other items have none.
     */
    fun saveProgressAsync(item: OpenItem, progress: Int, completed: Boolean?, slide: String?): Deferred<Boolean> = scope.async {
        val finished = api.saveProgress(progressReport(item.courseId, item.itemId, progress, completed, slide)).isTruthy()
        if (finished) log(item, Activity.Complete)
        finished
    }

    /** Adds to the website's activity log, best effort, as the website does. */
    fun log(item: OpenItem, activity: Activity) {
        scope.launch {
            try {
                api.logActivity(activityEntry(item, activity, Instant.now()))
            } catch (e: IOException) {
                // The website doesn't retry these either.
            }
        }
    }

    /** Sends the website's heartbeats for as long as it runs, as an open page of the website would. */
    suspend fun keepAlive() {
        while (true) {
            val userId = session.user?.id?.takeIf(String::isNotBlank) ?: return
            if (System.currentTimeMillis() - lastHeartbeat >= HEARTBEAT_MIN_GAP_MS) {
                lastHeartbeat = System.currentTimeMillis()
                try {
                    api.heartbeat(heartbeat(userId, Instant.now()))
                } catch (e: ElearningException) {
                    // The website stops once it's told it isn't allowed to.
                    if (e.status == 401 || e.status == 403) return
                } catch (e: IOException) {
                    // Offline: the next one may get through.
                }
            }
            delay(HEARTBEAT_EVERY_MS)
        }
    }

    /** Downloads a file a material page embeds, or reuses the copy from last time: the static host names files by their content. */
    suspend fun download(url: String, fallbackMimeType: String): DownloadedFile = withContext(Dispatchers.IO) {
        val parsed = url.toHttpUrlOrNull() ?: throw UserFacingException(UiText(R.string.elearning_error_bad_file_address))
        val name = parsed.pathSegments.lastOrNull { it.isNotBlank() }?.replace(UNSAFE_NAME_CHARS, "_") ?: "file"
        val extension = MimeTypeMap.getSingleton().getExtensionFromMimeType(fallbackMimeType)
        val file = File(filesDir, if ('.' !in name && extension != null) "$name.$extension" else name)
        if (!file.exists()) {
            file.parentFile?.mkdirs()
            val part = File(file.path + ".part")
            http.newCall(Request.Builder().url(parsed).build()).execute().use { response ->
                val body = response.body
                if (!response.isSuccessful || body == null) {
                    throw ElearningException(response.code, UiText(R.string.elearning_error_file_status, response.code))
                }
                part.outputStream().use { body.byteStream().copyTo(it) }
            }
            if (!part.renameTo(file)) throw UserFacingException(UiText(R.string.common_save_failed))
        }
        val mimeType = MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension.lowercase()) ?: fallbackMimeType
        DownloadedFile(file, mimeType)
    }

    private companion object {
        val UNSAFE_NAME_CHARS = Regex("""[\\/:*?"<>|]""")
    }
}

/**
 * The body of the website's progress save. It sends `isCompleted` and `videoId` as null rather
 * than leaving them out, except for articles, which send neither `videoId` nor `metaData`; the
 * checksum counts a missing `isCompleted` as false.
 */
internal fun progressReport(courseId: Int, itemId: String, progress: Int, completed: Boolean?, slide: String?): JsonObject = buildJsonObject {
    put("lessonItemId", itemId)
    put("courseId", courseId)
    put("isCompleted", completed)
    put("progress", progress)
    if (slide != null) {
        put("videoId", JsonNull)
        put("metaData", slide)
    }
    put("checkSum", checksum(courseId, itemId, progress, completed ?: false))
}

internal fun activityEntry(item: OpenItem, activity: Activity, at: Instant): JsonObject = buildJsonObject {
    put("lessonItemId", item.itemId)
    put("courseTitle", item.courseTitle)
    put("lessonItemTitle", item.title)
    put("date", isoMillis(at))
    put("type", activity.code)
}

internal fun heartbeat(userId: String, at: Instant): JsonObject {
    val sentAt = isoMillis(at)
    return buildJsonObject {
        put("sentAtUtc", sentAt)
        put("checksum", checksum(userId, sentAt))
    }
}

/** Whether JavaScript would take this as true, as the website does with the save's answer. */
internal fun JsonElement.isTruthy(): Boolean = when (this) {
    is JsonNull -> false
    is JsonObject, is JsonArray -> true
    is JsonPrimitive -> when {
        isString -> content.isNotEmpty()
        booleanOrNull != null -> booleanOrNull!!
        else -> doubleOrNull?.let { it != 0.0 && !it.isNaN() } ?: false
    }
}
