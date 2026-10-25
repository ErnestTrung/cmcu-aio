package com.ernestnguyen.cmcu.lms.data

import android.webkit.MimeTypeMap
import androidx.core.text.HtmlCompat
import com.ernestnguyen.cmcu.R
import com.ernestnguyen.cmcu.lms.data.net.Assignment
import com.ernestnguyen.cmcu.lms.data.net.Course
import com.ernestnguyen.cmcu.lms.data.net.LmsApi
import com.ernestnguyen.cmcu.lms.data.net.LmsException
import com.ernestnguyen.cmcu.lms.data.net.Module
import com.ernestnguyen.cmcu.lms.data.net.WikiPage
import com.ernestnguyen.cmcu.ui.common.UiText
import com.ernestnguyen.cmcu.ui.common.UserFacingException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File

/** A course file saved on the phone, ready for a viewer app. */
class DownloadedFile(val file: File, val mimeType: String)

class LmsRepository(
    private val api: LmsApi,
    private val http: OkHttpClient,
    /** Where downloaded course files go: one folder per file id. */
    private val filesDir: File,
) {
    private val _missing = MutableStateFlow<List<Assignment>?>(null)

    /** The student's missing assignments as last fetched, soonest due first; null before the first fetch. */
    val missing: StateFlow<List<Assignment>?> = _missing

    suspend fun courses(): List<Course> = api.dashboardCourses()

    suspend fun refreshMissing(): List<Assignment> =
        api.missingSubmissions().sortedBy { it.due }.also { _missing.value = it }

    /** Every module with its items, fetching separately the ones Canvas had too many items to inline. */
    suspend fun modules(courseId: String): List<Module> = coroutineScope {
        api.modules(courseId).map { module ->
            async {
                if (module.items == null && module.itemsCount > 0) module.copy(items = api.moduleItems(courseId, module.id)) else module
            }
        }.awaitAll()
    }

    suspend fun assignments(courseId: String): List<Assignment> = api.assignments(courseId)

    suspend fun assignment(courseId: String, assignmentId: String): Assignment = api.assignment(courseId, assignmentId)

    suspend fun page(courseId: String, pageUrl: String): WikiPage = api.page(courseId, pageUrl)

    /** Downloads a course file, or reuses the copy from last time when it's still the same size. */
    suspend fun download(fileId: String): DownloadedFile {
        val info = api.file(fileId)
        val url = info.url?.takeIf(String::isNotBlank)
            ?: throw LmsException(0, info.lockExplanation?.let(::plainText)?.let(UiText::Raw) ?: UiText(R.string.lms_error_file_locked))
        val name = (info.displayName ?: info.filename ?: "file-$fileId").replace(UNSAFE_NAME_CHARS, "_")
        val file = File(filesDir, "$fileId/$name")
        if (!file.exists() || (info.size != null && file.length() != info.size)) {
            withContext(Dispatchers.IO) {
                file.parentFile?.mkdirs()
                val part = File(file.path + ".part")
                http.newCall(Request.Builder().url(url).build()).execute().use { response ->
                    val body = response.body
                    if (!response.isSuccessful || body == null) {
                        throw LmsException(response.code, UiText(R.string.lms_error_file_status, response.code))
                    }
                    part.outputStream().use { body.byteStream().copyTo(it) }
                }
                if (!part.renameTo(file)) throw UserFacingException(UiText(R.string.common_save_failed))
            }
        }
        val mimeType = info.contentType?.takeIf { it.isNotBlank() && it != "application/octet-stream" }
            ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension.lowercase())
            ?: "application/octet-stream"
        return DownloadedFile(file, mimeType)
    }

    fun clear() {
        _missing.value = null
    }

    private companion object {
        val UNSAFE_NAME_CHARS = Regex("""[\\/:*?"<>|]""")
    }
}

/** Canvas's lock explanations carry a little HTML (a bold date, a link to the module). */
fun plainText(html: String): String = HtmlCompat.fromHtml(html, HtmlCompat.FROM_HTML_MODE_COMPACT).toString().trim()
