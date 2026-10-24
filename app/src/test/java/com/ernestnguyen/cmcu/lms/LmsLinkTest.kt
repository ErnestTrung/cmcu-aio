package com.ernestnguyen.cmcu.lms

import com.ernestnguyen.cmcu.lms.data.LmsLink
import org.junit.Assert.assertEquals
import org.junit.Test

class LmsLinkTest {
    @Test
    fun courseFilesOpenAsFiles() {
        assertEquals(LmsLink.File("591709"), LmsLink.parse("https://lms.cmcu.edu.vn/courses/3400/files/591709?wrap=1"))
        assertEquals(LmsLink.File("591709"), LmsLink.parse("https://lms.cmcu.edu.vn/courses/3400/files/591709/download?download_frd=1"))
        assertEquals(LmsLink.File("100"), LmsLink.parse("https://lms.cmcu.edu.vn/files/100/download?verifier=abc"))
    }

    @Test
    fun assignmentsAndPagesOpenInTheApp() {
        assertEquals(LmsLink.Assignment("3400", "27372"), LmsLink.parse("https://lms.cmcu.edu.vn/courses/3400/assignments/27372"))
        assertEquals(LmsLink.Page("3591", "bai-tap-chuong-1"), LmsLink.parse("https://lms.cmcu.edu.vn/courses/3591/pages/bai-tap-chuong-1"))
    }

    @Test
    fun otherLmsPagesOpenInTheLmsBrowser() {
        for (url in listOf(
            "https://lms.cmcu.edu.vn/courses/3400/assignments/syllabus",
            "https://lms.cmcu.edu.vn/courses/3400/assignments/27372/submissions/10949",
            "https://lms.cmcu.edu.vn/courses/3400/quizzes/12",
            "https://lms.cmcu.edu.vn/courses/3400/files",
        )) {
            assertEquals(url, LmsLink.Web(url), LmsLink.parse(url))
        }
    }

    @Test
    fun otherSitesAreExternal() {
        assertEquals(LmsLink.External("https://www.youtube.com/watch?v=x"), LmsLink.parse("https://www.youtube.com/watch?v=x"))
        assertEquals(LmsLink.External("mailto:gv@cmcu.edu.vn"), LmsLink.parse("mailto:gv@cmcu.edu.vn"))
    }
}
