package com.ernestnguyen.cmcu.iu.portal

import com.ernestnguyen.cmcu.R
import com.ernestnguyen.cmcu.ui.common.UiText
import com.ernestnguyen.cmcu.ui.common.UserFacing
import java.io.IOException
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

internal const val PORTAL_HOST = "iu.cmcu.edu.vn"
internal const val PORTAL_ORIGIN = "https://$PORTAL_HOST"

/** The student site, a Next.js app under this path; its API routes are under `api/`. */
private const val SITE_URL = "$PORTAL_ORIGIN/sinhvien/"

private val JSON_TYPE = "application/json".toMediaType()

class SessionExpiredException : IOException("Session expired")

/** The portal turned something down, in its own words or the app's. */
class PortalException(override val text: UiText) : Exception(text.toString()), UserFacing

/**
 * Calls the student site the way its pages do: plain JSON, sent with the session cookie its
 * sign-in left in the WebView's store. [http] must not follow redirects: the site answers a
 * page request from a signed-out session with one to its login page.
 */
class PortalApi(private val http: OkHttpClient) {
    suspend fun weekSchedule(from: LocalDate, to: LocalDate): List<ScheduleEntry> {
        val url = siteUrl("api/timetable/week").newBuilder()
            .addQueryParameter("start", from.format(PORTAL_DATE))
            .addQueryParameter("end", to.format(PORTAL_DATE))
            .addQueryParameter("date", from.format(PORTAL_DATE))
            .build()
        return parseSchedule(call(get(url))["events"])
    }

    /** The grades page's dropdowns, which the site renders into the page instead of serving them from its API. */
    suspend fun gradesPage(): GradesPage = withContext(Dispatchers.IO) {
        // Asks for the page's React Server Components payload, which carries the dropdowns' props as JSON.
        val request = Request.Builder().url(siteUrl("congsinhvien/hoctap/diemhoc")).header("RSC", "1").build()
        http.newCall(request).execute().use { response ->
            response.requireSignedIn()
            if (!response.isSuccessful) throw IOException("The portal answered HTTP ${response.code}")
            parseGradesPage(response.body?.string().orEmpty())
        }
    }

    suspend fun programs(): List<Program> = gradesPage().programs

    /** The classes registered in one round ([Period.id]). */
    suspend fun registration(periodId: String): List<RegisteredClass> {
        val url = siteUrl("api/grades/registration").newBuilder().addQueryParameter("period", periodId).build()
        return parseRegistration(call(get(url))["data"])
    }

    /** The scores entered so far for one class ([RegisteredClass.classId]), finished or not. */
    suspend fun processScores(classId: String): List<ComponentScore> {
        val url = siteUrl("api/grades/process-scores").newBuilder().addQueryParameter("classId", classId).build()
        return parseProcessScores(call(get(url))["items"])
    }

    suspend fun transcript(programId: String): Transcript {
        val url = siteUrl("api/grades/transcript").newBuilder().addQueryParameter("program", programId).build()
        return parseTranscript(call(get(url))["data"])
    }

    /** Component scores of one course result ([CourseGrade.id]) in [programId]. */
    suspend fun componentScores(programId: String, courseResultId: String): List<ComponentAttempt> {
        val url = siteUrl("api/grades/component-scores").newBuilder()
            .addQueryParameter("program", programId)
            .addQueryParameter("id", courseResultId)
            .build()
        return parseComponentScores(call(get(url))["items"])
    }

    /** Submits the attendance keyword with the fields the site's class dialog sends. Returns the site's message. */
    suspend fun checkIn(entry: ScheduleEntry, keyword: String): UiText {
        val body = buildJsonObject {
            put("classListId", entry.classSectionId)
            put("date", entry.dateText)
            put("hour", entry.startHour.toInt())
            put("minute", entry.startMinute.toInt())
            put("keyword", keyword)
        }
        val response = call(post(siteUrl("api/timetable/roster"), body.toString()))
        return message(response)?.let(UiText::Raw) ?: UiText(R.string.schedule_checked_in)
    }

    /**
     * Turns the old portal's `.Auth` cookie, which Microsoft sign-in leaves behind, into a session on
     * the student site, as the site's own login page does after the same round trip.
     */
    suspend fun startSession() {
        val request = post(siteUrl("api/auth/legacy-bridge"), "").newBuilder()
            .header("x-legacy-bridge", "1")
            .header("x-bridge-auto", "1")
            .build()
        // Its 401 says why there's no session to start, rather than that one ended.
        call(request, signedIn = false)
    }

    private fun get(url: HttpUrl) = Request.Builder().url(url).header("Accept", "application/json").build()

    private fun post(url: HttpUrl, json: String) = Request.Builder().url(url)
        .header("Accept", "application/json")
        .header("Origin", PORTAL_ORIGIN)
        .post(json.toRequestBody(JSON_TYPE))
        .build()

    private suspend fun call(request: Request, signedIn: Boolean = true): JsonObject = withContext(Dispatchers.IO) {
        http.newCall(request).execute().use { response ->
            if (signedIn) response.requireSignedIn()
            parseResponse(response.code, response.body?.string().orEmpty())
        }
    }
}

private fun siteUrl(path: String): HttpUrl = (SITE_URL + path).toHttpUrl()

/** The API answers a signed-out call with 401, and a page with a redirect to the login page. */
private fun Response.requireSignedIn() {
    if (code == 401 || isRedirect) throw SessionExpiredException()
}

/** Reads the site's `{success, message, ...}` answer the way its pages' `requestJson` does; returns it on success. */
internal fun parseResponse(status: Int, body: String): JsonObject {
    val root = try {
        Json.parseToJsonElement(body) as? JsonObject
    } catch (e: SerializationException) {
        null
    }
    if (root == null) {
        if (status in 200..299) throw PortalException(UiText(R.string.portal_error_unexpected))
        throw IOException("The portal answered HTTP $status")
    }
    if ((root["success"] as? JsonPrimitive)?.booleanOrNull != true) {
        throw PortalException(message(root)?.let(UiText::Raw) ?: UiText(R.string.portal_error_rejected))
    }
    return root
}

/** The answer's `message`, trimmed as the site's `messageOf` does: what the backend puts before a "||" is a code. */
internal fun message(root: JsonObject): String? =
    (root["message"] as? JsonPrimitive)?.contentOrNull
        ?.substringAfterLast("||")
        ?.trimStart { it.isWhitespace() || it == ':' }
        ?.trim()
        ?.takeIf { it.isNotEmpty() }
