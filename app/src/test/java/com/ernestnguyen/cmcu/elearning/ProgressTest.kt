package com.ernestnguyen.cmcu.elearning

import com.ernestnguyen.cmcu.elearning.data.Activity
import com.ernestnguyen.cmcu.elearning.data.LECTURE_SETTLE_MS
import com.ernestnguyen.cmcu.elearning.data.LectureReport
import com.ernestnguyen.cmcu.elearning.data.LectureTracker
import com.ernestnguyen.cmcu.elearning.data.OpenItem
import com.ernestnguyen.cmcu.elearning.data.activityEntry
import com.ernestnguyen.cmcu.elearning.data.checksum
import com.ernestnguyen.cmcu.elearning.data.codeChallenge
import com.ernestnguyen.cmcu.elearning.data.heartbeat
import com.ernestnguyen.cmcu.elearning.data.isTruthy
import com.ernestnguyen.cmcu.elearning.data.isoMillis
import com.ernestnguyen.cmcu.elearning.data.lecturePlayerUrl
import com.ernestnguyen.cmcu.elearning.data.progressReport
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

private const val ITEM = "d7624c1c-22c6-41ab-9e40-09659973e4ee"

class ProgressTest {
    // Expected values come from the website's own checksum function, run in Node on the same input.
    @Test
    fun checksumsMatchTheWebsites() {
        assertEquals("C536A7C6EE79A58639457FB369502987", checksum(322, ITEM, 33, false))
        assertEquals("C61A998D84D53C84147FD6A86CA899A9", checksum(322, ITEM, 100, true))
        assertEquals("B19333041B30C35D736E7377DBD2A7DE", checksum("119949c2-1608-452e-980d-960f172adb45", "2026-10-24T09:05:07.000Z"))
    }

    @Test
    fun timestampsAlwaysCarryMillisecondsLikeJavaScripts() {
        assertEquals("2026-10-24T09:05:07.000Z", isoMillis(Instant.parse("2026-10-24T09:05:07Z")))
        assertEquals("2026-10-24T09:05:07.120Z", isoMillis(Instant.parse("2026-10-24T09:05:07.12Z")))
    }

    @Test
    fun pkceChallengeMatchesRfc7636() {
        assertEquals("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM", codeChallenge("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"))
    }

    @Test
    fun aLectureSlideSavesWithNullsWhereTheWebsiteSendsThem() {
        val report = progressReport(322, ITEM, 33, completed = null, slide = "12")
        assertEquals(setOf("lessonItemId", "courseId", "isCompleted", "progress", "videoId", "metaData", "checkSum"), report.keys)
        assertEquals(JsonNull, report["isCompleted"])
        assertEquals(JsonNull, report["videoId"])
        assertEquals(JsonPrimitive("12"), report["metaData"])
        assertEquals(JsonPrimitive(322), report["courseId"])
        // A missing isCompleted counts as false in the checksum.
        assertEquals(JsonPrimitive("C536A7C6EE79A58639457FB369502987"), report["checkSum"])
    }

    @Test
    fun anArticleSavesWithoutVideoOrMetaData() {
        val report = progressReport(322, ITEM, 0, completed = true, slide = null)
        assertEquals(setOf("lessonItemId", "courseId", "isCompleted", "progress", "checkSum"), report.keys)
        assertEquals(JsonPrimitive(true), report["isCompleted"])
        assertEquals(JsonPrimitive(checksum(322, ITEM, 0, true)), report["checkSum"])
    }

    @Test
    fun logEntriesAndHeartbeatsAreShapedLikeTheWebsites() {
        val at = Instant.parse("2026-10-24T09:05:07Z")
        val entry = activityEntry(OpenItem(322, "Chủ nghĩa xã hội khoa học-1-1-26(N02).EL", ITEM, "Chương 1 - Bài 1"), Activity.EndSession, at)
        assertEquals(JsonPrimitive(2), entry["type"])
        assertEquals(JsonPrimitive("2026-10-24T09:05:07.000Z"), entry["date"])
        assertEquals(JsonPrimitive("Chương 1 - Bài 1"), entry["lessonItemTitle"])

        val beat = heartbeat("119949c2-1608-452e-980d-960f172adb45", at)
        assertEquals(JsonPrimitive("2026-10-24T09:05:07.000Z"), beat["sentAtUtc"])
        assertEquals(JsonPrimitive("B19333041B30C35D736E7377DBD2A7DE"), beat["checksum"])
    }

    @Test
    fun saveAnswersAreReadTheWayJavaScriptWould() {
        assertTrue(JsonPrimitive(true).isTruthy())
        assertTrue(JsonPrimitive(1).isTruthy())
        assertTrue(JsonObject(emptyMap()).isTruthy())
        assertTrue(JsonArray(emptyList()).isTruthy())
        assertFalse(JsonPrimitive(false).isTruthy())
        assertFalse(JsonPrimitive(0).isTruthy())
        assertFalse(JsonPrimitive("").isTruthy())
        assertFalse(JsonNull.isTruthy())
    }

    @Test
    fun slideChangesSaveOnlyOnceTheLectureHasSettled() {
        val tracker = LectureTracker(openedAt = 0)
        // The jump to where the student left off, as the player opens.
        assertNull(tracker.slideChanged(14, 35, now = 1_000))
        assertEquals(LectureReport.Progress(15, 42), tracker.slideChanged(15, 35, now = LECTURE_SETTLE_MS))
        // The first slide never saves.
        assertNull(tracker.slideChanged(0, 35, now = LECTURE_SETTLE_MS + 1))
    }

    @Test
    fun percentagesComeOutAsTheWebsitesFloatingPointDoes() {
        val tracker = LectureTracker(openedAt = 0)
        tracker.slideChanged(1, 100, now = LECTURE_SETTLE_MS)
        assertEquals(LectureReport.Progress(29, 28), tracker.slideChanged(29, 100, now = LECTURE_SETTLE_MS))
    }

    @Test
    fun theLastSlideFinishesTheLectureFromWhereItWas() {
        val tracker = LectureTracker(openedAt = 0)
        tracker.slideChanged(33, 35, now = LECTURE_SETTLE_MS)
        tracker.slideChanged(34, 35, now = LECTURE_SETTLE_MS)
        // Finishing isn't held back by the settling time.
        assertEquals(LectureReport.Finished(34), tracker.slideChanged(35, 35, now = LECTURE_SETTLE_MS))
    }

    @Test
    fun theFirstMessageCantFinishTheLecture() {
        // The website only knows the slide count once the first message has come, so it saves that one as plain progress.
        val tracker = LectureTracker(openedAt = 0)
        assertEquals(LectureReport.Progress(35, 100), tracker.slideChanged(35, 35, now = LECTURE_SETTLE_MS))
        assertEquals(LectureReport.Finished(35), tracker.slideChanged(35, 35, now = LECTURE_SETTLE_MS))
    }

    @Test
    fun thePlayerOpensTheSlideFolderWhereTheStudentLeftOff() {
        val url = lecturePlayerUrl("static-data/h5p/ABC123", startSlide = "14", completed = false, now = 1792834737000).toHttpUrl()
        assertEquals("static.elearning.cmcu.edu.vn", url.host)
        assertEquals("/static-lms/h5p-content/index.html", url.encodedPath)
        assertEquals("static-lms/static-data/h5p/ABC123", url.queryParameter("slideFolder"))
        assertEquals("14", url.queryParameter("startSlide"))
        assertNull(url.queryParameter("isCompleted"))

        val finished = lecturePlayerUrl("x", startSlide = null, completed = true, now = 0).toHttpUrl()
        assertNull(finished.queryParameter("startSlide"))
        assertEquals("true", finished.queryParameter("isCompleted"))
    }
}
