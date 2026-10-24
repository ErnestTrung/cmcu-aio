package com.ernestnguyen.cmcu.lms.data

import com.ernestnguyen.cmcu.lms.data.net.LMS_HOST
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Where a link from the LMS leads, so the app can show what it has screens for and pass on the rest. */
sealed interface LmsLink {
    data class File(val fileId: String) : LmsLink

    data class Assignment(val courseId: String, val assignmentId: String) : LmsLink

    data class Page(val courseId: String, val pageUrl: String) : LmsLink

    /** Any other LMS page, for the app's signed-in LMS browser. */
    data class Web(val url: String) : LmsLink

    /** Off the LMS, for the phone's browser or whichever app handles it. */
    data class External(val url: String) : LmsLink

    companion object {
        fun parse(url: String): LmsLink {
            val parsed = url.toHttpUrlOrNull()?.takeIf { it.host == LMS_HOST } ?: return External(url)
            val path = parsed.pathSegments.filter(String::isNotEmpty)
            fun at(i: Int) = path.getOrNull(i)
            fun idAt(i: Int) = at(i)?.takeIf { it.all(Char::isDigit) }
            return when {
                // /files/1/download, /courses/2/files/1, /courses/2/files/1/preview…
                at(0) == "files" && idAt(1) != null -> File(idAt(1)!!)
                at(0) == "courses" && at(2) == "files" && idAt(3) != null -> File(idAt(3)!!)
                at(0) == "courses" && at(2) == "assignments" && idAt(3) != null && path.size == 4 -> Assignment(at(1)!!, idAt(3)!!)
                at(0) == "courses" && at(2) == "pages" && at(3) != null && path.size == 4 -> Page(at(1)!!, at(3)!!)
                else -> Web(url)
            }
        }
    }
}
