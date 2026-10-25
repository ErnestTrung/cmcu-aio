package com.ernestnguyen.cmcu.elearning

import com.ernestnguyen.cmcu.R
import com.ernestnguyen.cmcu.elearning.data.net.ElearningApi
import com.ernestnguyen.cmcu.elearning.data.net.ElearningException
import com.ernestnguyen.cmcu.elearning.data.net.ElearningJson
import com.ernestnguyen.cmcu.elearning.data.net.SignedInElsewhereInterceptor
import com.ernestnguyen.cmcu.elearning.data.net.SiteHeadersInterceptor
import com.ernestnguyen.cmcu.elearning.data.net.TokenAuthenticator
import com.ernestnguyen.cmcu.ui.common.UiText
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ElearningApiTest {
    private class Reply(val code: Int = 200, val body: String)

    private val requests = mutableListOf<Request>()
    private var signedOut = false

    /** An [ElearningApi] with the app's headers and sign-out, whose server is [respond]; nothing touches the network. */
    private fun api(respond: (Request) -> Reply): ElearningApi {
        val http = OkHttpClient.Builder()
            .addInterceptor(SignedInElsewhereInterceptor { signedOut = true })
            .addInterceptor(SiteHeadersInterceptor { "old" })
            .addInterceptor { chain ->
                val request = chain.request()
                requests += request
                val reply = respond(request)
                response(request, reply.code, reply.body)
            }
            .build()
        return ElearningApi(http, ElearningJson)
    }

    /** OkHttp keeps a prior response without its body, so [body] null leaves it out. */
    private fun response(request: Request, code: Int, body: String? = "", prior: Response? = null): Response = Response.Builder()
        .request(request)
        .protocol(Protocol.HTTP_1_1)
        .code(code)
        .message("")
        .priorResponse(prior)
        .apply { body?.let { body(it.toResponseBody("application/json".toMediaType())) } }
        .build()

    private fun apiRequest(path: String, token: String? = "old") = Request.Builder()
        .url("https://api.elearning.cmcu.edu.vn$path")
        .apply { token?.let { header("Authorization", "Bearer $it") } }
        .build()

    @Test
    fun callsCarryTheWebsitesHeadersAndUnwrapTheEnvelope() = runBlocking {
        val api = api {
            Reply(body = """{"error":null,"data":[{"id":322,"code":"GENE1003-1-1-26(N02)","title":"CNXHKH","tenantId":0}],"status":200,"statusText":"OK"}""")
        }
        assertEquals(listOf(322), api.enrolledCourses().map { it.id })
        val request = requests.single()
        assertEquals("/api/Courses/enrolled", request.url.encodedPath)
        assertEquals("true", request.url.queryParameter("timeSort"))
        assertEquals("Bearer old", request.header("Authorization"))
        assertEquals("28", request.header("X-Tenant-ID"))
        assertEquals("elearning.cmcu.edu.vn", request.header("Client-Host-Name"))
        assertEquals("WEB", request.header("Client-Device"))
    }

    @Test
    fun signingInGoesWithoutAToken() = runBlocking {
        val api = api { Reply(body = """{"data":{"accessToken":"jwt","user":{"id":"u1","email":"a@st.cmcu.edu.vn"}}}""") }
        val result = api.signInWithMicrosoft("id-token")
        assertEquals("jwt", result.accessToken)
        assertEquals("u1", result.user?.id)
        assertNull(requests.single().header("Authorization"))
    }

    @Test
    fun slideNumbersComeBackAsNumbersOrStrings() = runBlocking {
        val api = api { Reply(body = """{"data":{"content":"static-data/h5p/x","metaData":12,"viewable":true}}""") }
        assertEquals("12", api.itemContent("GENE1003-1-1-26(N02)", "d7624c1c").metaData)
        assertEquals("GENE1003-1-1-26(N02)", requests.single().url.queryParameter("CourseCode"))
    }

    @Test
    fun signingInSomewhereElseEndsTheSession() {
        val api = api { Reply(409, """{"error":"conflict"}""") }
        val error = assertThrows(ElearningException::class.java) { runBlocking { api.enrolledCourses() } }
        assertEquals(UiText(R.string.elearning_error_signed_in_elsewhere), error.text)
        assertTrue(signedOut)
    }

    @Test
    fun theServersOwnReasonIsKept() {
        val api = api { Reply(403, """{"error":{"details":"Bài học chưa mở"},"data":null,"status":403}""") }
        val error = assertThrows(ElearningException::class.java) { runBlocking { api.itemContent("c", "i") } }
        assertEquals(UiText.Raw("Bài học chưa mở"), error.text)
        assertFalse(signedOut)
    }

    @Test
    fun aProgressSaveReturnsWhatTheServerAnswered() = runBlocking {
        val api = api { Reply(body = """{"error":null,"data":true,"status":200}""") }
        val answer = api.saveProgress(buildJsonObject { put("progress", 33) })
        assertEquals(JsonPrimitive(true), answer)
        val request = requests.single()
        assertEquals("/api/CourseLessonItems/item-progress", request.url.encodedPath)
        assertEquals("POST", request.method)
    }

    @Test
    fun aTurnedDownTokenIsRefreshedForOneMoreTry() {
        var rejected = false
        val authenticator = TokenAuthenticator(refreshed = { if (it == "old") "new" else null }, rejected = { rejected = true })
        val request = apiRequest("/api/Courses/enrolled")
        val retry = authenticator.authenticate(null, response(request, 401))
        assertEquals("Bearer new", retry?.header("Authorization"))
        assertFalse(rejected)

        // A second 401, for the retry, means the fresh token doesn't work either.
        val again = response(retry!!, 401, prior = response(request, 401, body = null))
        assertNull(authenticator.authenticate(null, again))
        assertTrue(rejected)
    }

    @Test
    fun authCallsAndOtherHostsArentRetried() {
        val authenticator = TokenAuthenticator(refreshed = { "new" }, rejected = {})
        assertNull(authenticator.authenticate(null, response(apiRequest("/api/auth/refresh"), 401)))
        assertNull(authenticator.authenticate(null, response(apiRequest("/api/Courses/enrolled", token = null), 401)))
        val elsewhere = Request.Builder().url("https://static.elearning.cmcu.edu.vn/x").header("Authorization", "Bearer old").build()
        assertNull(authenticator.authenticate(null, response(elsewhere, 401)))
    }
}
