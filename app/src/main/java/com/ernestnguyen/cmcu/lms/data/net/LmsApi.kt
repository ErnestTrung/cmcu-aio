package com.ernestnguyen.cmcu.lms.data.net

import com.ernestnguyen.cmcu.R
import com.ernestnguyen.cmcu.ui.common.UiText
import com.ernestnguyen.cmcu.ui.common.UserFacingException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

const val LMS_HOST = "lms.cmcu.edu.vn"
const val LMS_URL = "https://$LMS_HOST"
private const val API_URL = "$LMS_URL/api/v1/"

/** Canvas puts this in front of JSON it serves to a session cookie, so other sites' pages can't read it as a script. */
private const val JSON_GUARD = "while(1);"

val LmsJson = Json {
    ignoreUnknownKeys = true
    // Canvas sends null for plenty of fields the DTOs default.
    coerceInputValues = true
    explicitNulls = false
    // Ids come as strings when asked for, but numbers wherever Canvas forgets.
    isLenient = true
}

/** A failed LMS call, with a reason meant for the student. */
class LmsException(val status: Int, text: UiText) : UserFacingException(text)

/**
 * The slice of Canvas's REST API the app needs, called with the website's own session cookie the
 * way its pages' scripts call it.
 */
class LmsApi(private val http: OkHttpClient, private val json: Json) {
    suspend fun self(): LmsUser = get("users/self")

    suspend fun dashboardCourses(): List<Course> = get("dashboard/dashboard_cards")

    /** Past-due assignments the student hasn't turned in, filtered the same way as on the website's dashboard. */
    suspend fun missingSubmissions(): List<Assignment> =
        getAll("users/self/missing_submissions?include[]=course&filter[]=submittable&filter[]=current_grading_period")

    suspend fun modules(courseId: String): List<Module> =
        getAll("courses/$courseId/modules?include[]=items&include[]=content_details")

    suspend fun moduleItems(courseId: String, moduleId: String): List<ModuleItem> =
        getAll("courses/$courseId/modules/$moduleId/items?include[]=content_details")

    suspend fun assignments(courseId: String): List<Assignment> =
        getAll("courses/$courseId/assignments?include[]=submission&order_by=due_at")

    suspend fun assignment(courseId: String, assignmentId: String): Assignment =
        get("courses/$courseId/assignments/$assignmentId?include[]=submission")

    suspend fun page(courseId: String, pageUrl: String): WikiPage =
        decode(fetch(apiUrl("courses/$courseId/pages").newBuilder().addPathSegment(pageUrl).build()).body)

    suspend fun file(fileId: String): LmsFile = get("files/$fileId")

    private suspend inline fun <reified T> get(path: String): T = decode(fetch(apiUrl(path)).body)

    /** Follows Canvas's pages to the end. */
    private suspend inline fun <reified T> getAll(path: String): List<T> {
        val items = mutableListOf<T>()
        var next: HttpUrl? = apiUrl(path).newBuilder().addQueryParameter("per_page", "100").build()
        while (next != null) {
            val page = fetch(next)
            items += decode<List<T>>(page.body)
            next = page.next
        }
        return items
    }

    private class Page(val body: String, val next: HttpUrl?)

    private suspend fun fetch(url: HttpUrl): Page = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(url).header("Accept", "application/json+canvas-string-ids").build()
        http.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) throw LmsException(response.code, errorMessage(response.code, body))
            Page(body, nextPage(response.header("Link")))
        }
    }

    private inline fun <reified T> decode(body: String): T = try {
        json.decodeFromString<T>(body.removePrefix(JSON_GUARD))
    } catch (e: IllegalArgumentException) {
        // SerializationException is one of these.
        throw LmsException(0, UiText(R.string.lms_error_unreadable))
    }

    private fun errorMessage(status: Int, body: String): UiText {
        val reason = runCatching { json.parseToJsonElement(body.removePrefix(JSON_GUARD)) as JsonObject }.getOrNull()?.let {
            val first = (it["errors"] as? JsonArray)?.firstOrNull() as? JsonObject
            (first?.get("message") as? JsonPrimitive ?: it["message"] as? JsonPrimitive)?.contentOrNull
        }
        return when {
            status == 401 && isUnauthenticated(body) -> UiText(R.string.lms_error_session_ended)
            status == 401 -> UiText(R.string.lms_error_forbidden)
            status == 404 -> UiText(R.string.lms_error_gone)
            else -> reason?.let(UiText::Raw) ?: UiText(R.string.lms_error_status, status)
        }
    }

    private fun apiUrl(path: String): HttpUrl = (API_URL + path).toHttpUrl()
}

/** The `rel="next"` link in a Canvas `Link` header, if there's another page. */
internal fun nextPage(link: String?): HttpUrl? = link?.split(',')
    ?.firstOrNull { "rel=\"next\"" in it }
    ?.substringAfter('<')?.substringBefore('>')
    ?.toHttpUrlOrNull()

/** Canvas answers 401 for "not allowed to see this" too; only this body means nobody is signed in. */
private fun isUnauthenticated(body: String) = "\"unauthenticated\"" in body

/** Signs the app out of the LMS when Canvas stops recognising the session cookie. */
class UnauthenticatedInterceptor(private val onUnauthenticated: () -> Unit) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val response = chain.proceed(chain.request())
        if (response.code == 401 && isUnauthenticated(response.peekBody(1024).string())) onUnauthenticated()
        return response
    }
}
