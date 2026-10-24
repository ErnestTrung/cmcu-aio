package com.ernestnguyen.cmcu.courses

import com.ernestnguyen.cmcu.edux.data.net.Subject
import com.ernestnguyen.cmcu.elearning.data.net.ElearningCourse
import com.ernestnguyen.cmcu.lms.data.net.Course
import java.text.Normalizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CourseSubjectsTest {
    private fun lms(id: String, name: String, code: String? = null) = Course(id = id, originalName = name, courseCode = code)

    @Test
    fun sameNameSharesOneSubject() {
        val merged = mergeSubjects(
            edux = listOf(Subject("e1", "Xác suất thống kê")),
            lms = listOf(lms("3591", "Xác suất thống kê-1-1-26(N01).LT/LT+TH", "MATH2003-1-1-26(N01)")),
        ).single()
        assertEquals("Xác suất thống kê", merged.name)
        assertEquals(listOf("e1"), merged.edux.map { it.id })
        assertEquals(listOf("3591"), merged.lms.map { it.id })
    }

    @Test
    fun namesMatchWhateverTheirCaseSpacingOrAccentEncoding() {
        val decomposed = Normalizer.normalize("Trí tuệ nhân tạo", Normalizer.Form.NFD)
        val merged = mergeSubjects(
            edux = listOf(Subject("e1", "  TRÍ TUỆ   nhân tạo ")),
            lms = listOf(lms("3593", "$decomposed-1-1-26(N01).LT/LT+TH")),
        )
        assertEquals(1, merged.size)
    }

    @Test
    fun theSameSubjectCodeMatchesToo() {
        val merged = mergeSubjects(
            edux = listOf(Subject("e1", "Data Science", code = "INFO3020")),
            lms = listOf(lms("3400", "Khoa học dữ liệu-1-1-26(N01).LT/LT+TH", "INFO3020-1-1-26(N01)")),
        ).single()
        // EduX's name wins, and so does its code.
        assertEquals("Data Science", merged.name)
        assertEquals("INFO3020", merged.code)
    }

    @Test
    fun subjectsOnOneSiteStayOnTheirOwnInAlphabeticalOrder() {
        val merged = mergeSubjects(
            edux = listOf(Subject("e1", "Tiếng Anh 3"), Subject("e2", "Mạng máy tính và truyền thông")),
            lms = listOf(
                lms("3379", "Chủ nghĩa xã hội khoa học-1-1-26(N02).EL", "GENE1003-1-1-26(N02)"),
                lms("3442", "Mạng máy tính và truyền thông-1-1-26(N01).LT/LT+TH", "INFO3007-1-1-26(N01)"),
            ),
        )
        assertEquals(listOf("Chủ nghĩa xã hội khoa học", "Mạng máy tính và truyền thông", "Tiếng Anh 3"), merged.map { it.name })
        assertEquals(listOf(false to true, true to true, true to false), merged.map { it.onEdux to it.onLms })
        // An LMS-only subject shows the subject part of the LMS course code, like EduX's codes.
        assertEquals("GENE1003", merged[0].code)
        assertNull(merged[2].code)
    }

    @Test
    fun separateLmsSectionsOfOneSubjectShareItsButton() {
        val merged = mergeSubjects(
            edux = listOf(Subject("e1", "Lập trình Java")),
            lms = listOf(
                lms("1", "Lập trình Java-1-1-26(N01).LT", "INFO2010-1-1-26(N01)"),
                lms("2", "Lập trình Java-1-1-26(N01).TH", "INFO2010-1-1-26(N01)"),
            ),
        ).single()
        assertEquals(listOf("1", "2"), merged.lms.map { it.id })
    }

    @Test
    fun hidingCoversEverySiteASubjectIsOn() {
        val merged = mergeSubjects(listOf(Subject("e1", "A")), listOf(lms("9", "A-1-1-26(N01).LT"))).single()
        assertEquals(listOf("e1", "lms:9"), merged.hideKeys)
    }

    @Test
    fun anElearningCourseJoinsItsSubjectOnTheLms() {
        val merged = mergeSubjects(
            edux = emptyList(),
            lms = listOf(lms("3379", "Chủ nghĩa xã hội khoa học-1-1-26(N02).EL", "GENE1003-1-1-26(N02)")),
            elearning = listOf(ElearningCourse(322, "GENE1003-1-1-26(N02)", "Chủ nghĩa xã hội khoa học-1-1-26(N02).EL")),
        ).single()
        assertEquals("Chủ nghĩa xã hội khoa học", merged.name)
        assertEquals(listOf(322), merged.elearning.map { it.id })
        assertEquals(listOf("lms:3379", "elearning:322"), merged.hideKeys)
    }

    @Test
    fun anElearningOnlyCourseIsASubjectOfItsOwn() {
        val merged = mergeSubjects(
            edux = listOf(Subject("e1", "Tiếng Anh 3")),
            lms = emptyList(),
            elearning = listOf(ElearningCourse(317, "GENE1001-1-3-25(N01)", "Triết học Mác - Lênin-1-3-25(N01).EL")),
        )
        assertEquals(listOf("Tiếng Anh 3", "Triết học Mác - Lênin"), merged.map { it.name })
        assertEquals(listOf(false, true), merged.map { it.onElearning })
        assertEquals("GENE1001", merged[1].code)
    }
}
