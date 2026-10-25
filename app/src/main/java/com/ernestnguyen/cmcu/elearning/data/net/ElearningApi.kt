package com.ernestnguyen.cmcu.elearning.data.net

import com.ernestnguyen.cmcu.R
import com.ernestnguyen.cmcu.elearning.data.MICROSOFT_CLIENT_ID
import com.ernestnguyen.cmcu.elearning.data.MICROSOFT_REDIRECT_URL
import com.ernestnguyen.cmcu.elearning.data.MICROSOFT_SCOPE
import com.ernestnguyen.cmcu.elearning.data.MICROSOFT_TOKEN_URL
import com.ernestnguyen.cmcu.ui.common.UiText
import com.ernestnguyen.cmcu.ui.common.UserFacingException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.put
import okhttp3.Authenticator
import okhttp3.CookieJar
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.Route

const val ELEARNING_HOST = "elearning.cmcu.edu.vn"
const val SITE_URL = "https://$ELEARNING_HOST"
const val API_HOST = "api.elearning.cmcu.edu.vn"
private const val API_URL = "https://$API_HOST/api/"

/** Where lectures, PDFs and the website's lecture player live. */
const val STATIC_URL = "https://static.elearning.cmcu.edu.vn/static-lms"

/** The school's tenant on the platform, which other schools share. The website looks it up from its host name. */
const val TENANT_ID = "28"

/** Calls the website makes before anyone is signed in, so they go without a token. */
private val ANONYMOUS_PATHS = setOf("/api/auth/sign-in", "/api/auth/google", "/api/auth/microsoft", "/api/auth/hoclieu")

private val JSON_TYPE = "application/json".toMediaType()

val ElearningJson = Json {
    ignoreUnknownKeys = true
    // The API sends null for plenty of fields the DTOs default.
    coerceInputValues = true
    explicitNulls = false
    // Ids and slide numbers come as strings in some places and numbers in others.
    isLenient = true
}

/** A failed E-Learning call, with a reason meant for the student. */
class ElearningException(val status: Int, text: UiText) : UserFacingException(text)

/** The slice of E-Learning's API the app needs, called the way the website's axios instance calls it. */
class ElearningApi(private val http: OkHttpClient, private val json: Json) {
    // The website's MSAL redeems the code with a cross-origin fetch, which sends no cookies.
    private val microsoft = http.newBuilder().cookieJar(CookieJar.NO_COOKIES).build()

    /**
     * Swaps the code Microsoft sent to the website's redirect page for an ID token, as MSAL does.
     * The site's app is registered as a single-page app, so Microsoft only redeems its codes for
     * requests that come from the website's origin.
     */
    suspend fun redeemMicrosoftCode(code: String, verifier: String): String {
        val form = FormBody.Builder()
            .add("client_id", MICROSOFT_CLIENT_ID)
            .add("scope", MICROSOFT_SCOPE)
            .add("code", code)
            .add("redirect_uri", MICROSOFT_REDIRECT_URL)
            .add("grant_type", "authorization_code")
            .add("code_verifier", verifier)
            .build()
        val request = Request.Builder().url(MICROSOFT_TOKEN_URL).header("Origin", SITE_URL).post(form).build()
        val body = withContext(Dispatchers.IO) {
            microsoft.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) throw ElearningException(response.code, microsoftError(body))
                body
            }
        }
        val token = (parse(body) as? JsonObject)?.get("id_token") as? JsonPrimitive
        return token?.contentOrNull ?: throw ElearningException(0, UiText(R.string.elearning_error_no_token))
    }

    suspend fun signInWithMicrosoft(idToken: String): AuthResult =
        data(fetch(post("auth/microsoft", buildJsonObject { put("idToken", idToken) })))

    /** Swaps an expired access token for a new one, with the refresh cookie set at sign-in. Blocks: OkHttp's authenticator calls it. */
    fun refresh(accessToken: String): String {
        val result = data<RefreshResult>(execute(post("auth/refresh", buildJsonObject { put("accessToken", accessToken) })))
        return result.accessToken?.takeIf(String::isNotBlank) ?: throw ElearningException(401, UiText(R.string.elearning_error_session_ended))
    }

    suspend fun enrolledCourses(): List<ElearningCourse> =
        data(fetch(get(apiUrl("Courses/enrolled").newBuilder().addQueryParameter("timeSort", "true").build())))

    suspend fun courseDetail(code: String): CourseDetail {
        val url = apiUrl("Courses/course-detail").newBuilder()
            .addQueryParameter("CourseCode", code)
            .addQueryParameter("IsGT", "false")
            .build()
        return data(fetch(get(url)))
    }

    suspend fun itemContent(courseCode: String, itemId: String): ItemContent {
        val url = apiUrl("CourseLessons/item-content").newBuilder()
            .addQueryParameter("CourseCode", courseCode)
            .addQueryParameter("LessonItemId", itemId)
            .build()
        return data(fetch(get(url)))
    }

    /** What the server answers in `data`: something truthy when the save finished the item. */
    suspend fun saveProgress(report: JsonObject): JsonElement =
        (parse(fetch(post("CourseLessonItems/item-progress", report))) as? JsonObject)?.get("data") ?: JsonNull

    suspend fun logActivity(entry: JsonObject) {
        fetch(post("LearnerActiveLog", entry))
    }

    suspend fun heartbeat(beat: JsonObject) {
        fetch(post("UserActivity/heartbeat", beat))
    }

    private fun get(url: HttpUrl): Request = Request.Builder().url(url).build()

    private fun post(path: String, body: JsonObject): Request =
        Request.Builder().url(apiUrl(path)).post(body.toString().toRequestBody(JSON_TYPE)).build()

    private suspend fun fetch(request: Request): String = withContext(Dispatchers.IO) { execute(request) }

    private fun execute(request: Request): String = http.newCall(request).execute().use { response ->
        val body = response.body?.string().orEmpty()
        if (!response.isSuccessful) throw ElearningException(response.code, errorMessage(response.code, body))
        body
    }

    /** The envelope's `data`, which the API leaves null when something went wrong without saying so in the status. */
    private inline fun <reified T> data(body: String): T {
        val envelope = parse(body) as? JsonObject ?: throw unreadable()
        val data = envelope["data"]
        if (data == null || data is JsonNull) throw ElearningException(0, reason(envelope)?.let(UiText::Raw) ?: UiText(R.string.elearning_error_empty))
        return try {
            json.decodeFromJsonElement<T>(data)
        } catch (e: IllegalArgumentException) {
            // SerializationException is one of these.
            throw unreadable()
        }
    }

    private fun parse(body: String): JsonElement? = runCatching { json.parseToJsonElement(body) }.getOrNull()

    private fun unreadable() = ElearningException(0, UiText(R.string.elearning_error_unreadable))

    private fun errorMessage(status: Int, body: String): UiText {
        val reason = (parse(body) as? JsonObject)?.let(::reason)?.let(UiText::Raw)
        return when (status) {
            401 -> UiText(R.string.elearning_error_session_ended)
            // The website treats every 409 this way: the account signed in somewhere else, which ends this session.
            409 -> UiText(R.string.elearning_error_signed_in_elsewhere)
            403 -> reason ?: UiText(R.string.elearning_error_forbidden)
            404 -> reason ?: UiText(R.string.elearning_error_gone)
            else -> reason ?: UiText(R.string.elearning_error_status, status)
        }
    }

    /** The explanation the website would show: `error` as text, or its `details`, `message` or `error`. */
    private fun reason(envelope: JsonObject): String? {
        val error = envelope["error"]
        (error as? JsonPrimitive)?.contentOrNull?.takeIf(String::isNotBlank)?.let { return it }
        val fields = error as? JsonObject ?: envelope
        return listOf("details", "message", "error", "title").firstNotNullOfOrNull { key ->
            (fields[key] as? JsonPrimitive)?.contentOrNull?.takeIf(String::isNotBlank)
        }
    }

    /** Microsoft's descriptions run on with trace ids after the first line. */
    private fun microsoftError(body: String): UiText {
        val error = parse(body) as? JsonObject
        val description = (error?.get("error_description") as? JsonPrimitive)?.contentOrNull
        val reason = description?.lineSequence()?.first()?.trim()?.takeIf(String::isNotEmpty)
            ?: (error?.get("error") as? JsonPrimitive)?.contentOrNull
        return reason?.let(UiText::Raw) ?: UiText(R.string.elearning_error_microsoft)
    }

    private fun apiUrl(path: String): HttpUrl = (API_URL + path).toHttpUrl()
}

/** Adds what the website's axios instance sends with every API call, the student's token included. */
class SiteHeadersInterceptor(private val token: () -> String?) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (request.url.host != API_HOST) return chain.proceed(request)
        val builder = request.newBuilder()
            .header("Accept", "application/json, text/plain, */*")
            .header("X-Tenant-ID", TENANT_ID)
            .header("Client-Host-Name", ELEARNING_HOST)
            .header("Client-Device", "WEB")
            .header("Client-Device-Type", "WEB")
            .header("Origin", SITE_URL)
            .header("Referer", "$SITE_URL/")
        val token = token()
        if (token != null && request.header("Authorization") == null && request.url.encodedPath !in ANONYMOUS_PATHS) {
            builder.header("Authorization", "Bearer $token")
        }
        return chain.proceed(builder.build())
    }
}

/**
 * Refreshes the access token when the API turns it down and tries the call once more, as the
 * website's axios interceptor does. [refreshed] gives the token to retry with, or null when there
 * isn't one; [rejected] runs when even a fresh token is turned down.
 */
class TokenAuthenticator(private val refreshed: (expired: String) -> String?, private val rejected: () -> Unit) : Authenticator {
    override fun authenticate(route: Route?, response: Response): Request? {
        val request = response.request
        if (request.url.host != API_HOST || request.url.encodedPath.startsWith("/api/auth/")) return null
        val sent = request.header("Authorization")?.removePrefix("Bearer ") ?: return null
        if (response.priorResponse != null) {
            rejected()
            return null
        }
        val fresh = refreshed(sent) ?: return null
        return request.newBuilder().header("Authorization", "Bearer $fresh").build()
    }
}

/** Signs the app out when the API says the account signed in somewhere else, which ends this session. */
class SignedInElsewhereInterceptor(private val onSignedInElsewhere: () -> Unit) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val response = chain.proceed(chain.request())
        if (response.code == 409 && chain.request().url.host == API_HOST) onSignedInElsewhere()
        return response
    }
}
