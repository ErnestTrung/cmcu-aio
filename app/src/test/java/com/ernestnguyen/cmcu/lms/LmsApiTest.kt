package com.ernestnguyen.cmcu.lms

import com.ernestnguyen.cmcu.R
import com.ernestnguyen.cmcu.lms.data.net.LmsApi
import com.ernestnguyen.cmcu.lms.data.net.LmsException
import com.ernestnguyen.cmcu.lms.data.net.LmsJson
import com.ernestnguyen.cmcu.lms.data.net.UnauthenticatedInterceptor
import com.ernestnguyen.cmcu.lms.data.net.nextPage
import com.ernestnguyen.cmcu.ui.common.UiText
import kotlinx.coroutines.runBlocking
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

class LmsApiTest {
    private class Reply(val code: Int = 200, val body: String, val link: String? = null)

    private val requests = mutableListOf<Request>()
    private var signedOut = false

    /** An [LmsApi] whose server is [respond]; nothing touches the network. */
    private fun api(respond: (Request) -> Reply): LmsApi {
        val http = OkHttpClient.Builder()
            .addInterceptor(UnauthenticatedInterceptor { signedOut = true })
            .addInterceptor { chain ->
                val request = chain.request()
                requests += request
                val reply = respond(request)
                Response.Builder()
                    .request(request)
                    .protocol(Protocol.HTTP_1_1)
                    .code(reply.code)
                    .message("")
                    .apply { reply.link?.let { header("Link", it) } }
                    .body(reply.body.toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()
        return LmsApi(http, LmsJson)
    }

    @Test
    fun followsCanvasPagesToTheEnd() = runBlocking {
        val next = "https://lms.cmcu.edu.vn/api/v1/courses/3400/assignments?include%5B%5D=submission&page=2&per_page=100"
        val api = api { request ->
            if (request.url.queryParameter("page") == "2") {
                Reply(body = """[{"id":"2","name":"Assignment 2"}]""")
            } else {
                Reply(body = """[{"id":"1","name":"Assignment 1"}]""", link = """<$next>; rel="next", <https://lms.cmcu.edu.vn/x>; rel="first"""")
            }
        }
        assertEquals(listOf("1", "2"), api.assignments("3400").map { it.id })
        val first = requests[0].url
        assertEquals("/api/v1/courses/3400/assignments", first.encodedPath)
        assertEquals("submission", first.queryParameter("include[]"))
        assertEquals("100", first.queryParameter("per_page"))
        assertEquals(next, requests[1].url.toString())
        assertEquals("application/json+canvas-string-ids", requests[0].header("Accept"))
    }

    @Test
    fun readsJsonBehindCanvassGuard() = runBlocking {
        val api = api { Reply(body = """while(1);{"id":"10949","name":"NGUYỄN VĂN A"}""") }
        assertEquals("NGUYỄN VĂN A", api.self().name)
    }

    @Test
    fun decodesDashboardCardsAsTheWebsiteGetsThem() = runBlocking {
        val api = api {
            Reply(
                body = """[{"longName":"Khoa học dữ liệu-1-1-26(N01).LT/LT+TH - INFO3020-1-1-26(N01)",
                    "shortName":"Khoa học dữ liệu-1-1-26(N01).LT/LT+TH","originalName":"Khoa học dữ liệu-1-1-26(N01).LT/LT+TH",
                    "courseCode":"INFO3020-1-1-26(N01)","assetString":"course_3400","href":"/courses/3400","term":"Học kỳ I 2026-2027",
                    "id":"3400","isFavorited":true,"image":null,"color":null,"position":null,
                    "links":[{"css_class":"assignments","icon":"icon-assignment","hidden":null,"path":"/courses/3400/assignments","label":"Assignments"}]}]""",
            )
        }
        val course = api.dashboardCourses().single()
        assertEquals("3400", course.id)
        assertEquals("INFO3020-1-1-26(N01)", course.courseCode)
        assertEquals("Khoa học dữ liệu-1-1-26(N01).LT/LT+TH", course.originalName)
    }

    @Test
    fun toleratesNumericIdsAndNulls() = runBlocking {
        val api = api {
            Reply(
                body = """[{"id":27372,"course_id":3400,"name":"Assignment 2","due_at":"2026-09-20T16:59:59Z","points_possible":null,
                    "submission_types":["online_upload","online_text_entry","online_url"],"lock_explanation":null,
                    "submission":{"workflow_state":"unsubmitted","submitted_at":null,"score":null,"late":false,"missing":true,"excused":null},
                    "course":{"id":3400,"name":"Khoa học dữ liệu-1-1-26(N01).LT/LT+TH"}}]""",
            )
        }
        val missing = api.missingSubmissions().single()
        assertEquals("27372", missing.id)
        assertEquals("3400", missing.courseId)
        assertNull(missing.pointsPossible)
        assertTrue(missing.submission!!.missing)
        assertFalse(missing.submission.excused)
        assertEquals("3400", missing.course?.id)
        val url = requests.single().url
        assertEquals(listOf("submittable", "current_grading_period"), url.queryParameterValues("filter[]"))
        assertEquals("course", url.queryParameter("include[]"))
    }

    @Test
    fun anEndedSessionSignsOut() {
        val api = api { Reply(401, """{"status":"unauthenticated","errors":[{"message":"user authorization required"}]}""") }
        val e = assertThrows(LmsException::class.java) { runBlocking { api.dashboardCourses() } }
        assertEquals(401, e.status)
        assertEquals(UiText(R.string.lms_error_session_ended), e.text)
        assertTrue(signedOut)
    }

    @Test
    fun beingRefusedSomethingDoesNotSignOut() {
        val api = api { Reply(401, """{"status":"unauthorized","errors":[{"message":"user not authorized to perform that action"}]}""") }
        val e = assertThrows(LmsException::class.java) { runBlocking { api.modules("3379") } }
        assertEquals(UiText(R.string.lms_error_forbidden), e.text)
        assertFalse(signedOut)
    }

    @Test
    fun otherErrorsCarryCanvassReason() {
        val api = api { Reply(400, """{"errors":[{"message":"Invalid include"}]}""") }
        val e = assertThrows(LmsException::class.java) { runBlocking { api.assignments("3400") } }
        assertEquals(UiText.Raw("Invalid include"), e.text)
    }

    @Test
    fun unreadableBodiesBecomeLmsExceptions() {
        val api = api { Reply(body = "<html>Maintenance</html>") }
        val e = assertThrows(LmsException::class.java) { runBlocking { api.self() } }
        assertEquals(UiText(R.string.lms_error_unreadable), e.text)
    }

    @Test
    fun pageSlugsGoInThePath() = runBlocking {
        val api = api { Reply(body = """{"title":"Giới thiệu","body":"<p>Xin chào</p>"}""") }
        assertEquals("Giới thiệu", api.page("3591", "gioi-thieu").title)
        assertEquals("/api/v1/courses/3591/pages/gioi-thieu", requests.single().url.encodedPath)
    }

    @Test
    fun nextPageIsOnlyTheNextLink() {
        assertNull(nextPage(null))
        assertNull(nextPage("""<https://lms.cmcu.edu.vn/api/v1/x?page=1>; rel="current", <https://lms.cmcu.edu.vn/api/v1/x?page=1>; rel="last""""))
        assertEquals(
            "https://lms.cmcu.edu.vn/api/v1/x?page=3",
            nextPage("""<https://lms.cmcu.edu.vn/api/v1/x?page=2>; rel="current",<https://lms.cmcu.edu.vn/api/v1/x?page=3>; rel="next"""").toString(),
        )
    }
}
