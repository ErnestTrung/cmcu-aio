package com.ernestnguyen.cmcu.courses

import com.ernestnguyen.cmcu.edux.data.net.Subject
import com.ernestnguyen.cmcu.elearning.data.net.ElearningCourse
import com.ernestnguyen.cmcu.lms.data.courseTitle
import com.ernestnguyen.cmcu.lms.data.net.Course
import java.text.Collator
import java.text.Normalizer
import java.util.Locale

/**
 * One subject as the Courses tab lists it: its EduX subject, LMS course and E-Learning course,
 * when it has them. Usually one of each at most, but a subject taught as separate LMS courses (a
 * lab section, say) gathers all of them.
 */
data class CourseSubject(val name: String, val edux: List<Subject>, val lms: List<Course>, val elearning: List<ElearningCourse> = emptyList()) {
    val onEdux: Boolean get() = edux.isNotEmpty()
    val onLms: Boolean get() = lms.isNotEmpty()
    val onElearning: Boolean get() = elearning.isNotEmpty()

    /** "INFO3020": EduX's subject code, or the same part of the LMS or E-Learning course code. */
    val code: String?
        get() = edux.firstNotNullOfOrNull { it.code?.takeIf(String::isNotBlank) }
            ?: lms.firstNotNullOfOrNull { it.courseCode?.let(::subjectCode) }
            ?: elearning.firstOrNull()?.code?.let(::subjectCode)

    /** Stays the same whichever site is signed in, as long as the subject matched by name. */
    val key: String get() = matchKey(name)

    /** What [HiddenSubjects] keeps this subject under: EduX ids as they always were, the other sites' prefixed. */
    val hideKeys: List<String> get() = edux.map { it.id } + lms.map { "lms:${it.id}" } + elearning.map { "elearning:${it.id}" }
}

/**
 * Pairs EduX subjects with LMS and E-Learning courses of the same name (ignoring case, spacing
 * and the class section those two append), or of the same subject code, in Vietnamese
 * alphabetical order.
 */
fun mergeSubjects(edux: List<Subject>, lms: List<Course>, elearning: List<ElearningCourse> = emptyList()): List<CourseSubject> {
    class Group(val name: String) {
        val keys = mutableSetOf<String>()
        val edux = mutableListOf<Subject>()
        val lms = mutableListOf<Course>()
        val elearning = mutableListOf<ElearningCourse>()
    }
    val groups = mutableListOf<Group>()
    fun groupFor(name: String, code: String?): Group {
        val keys = setOfNotNull("name:${matchKey(name)}", code?.takeIf(String::isNotBlank)?.let { "code:${matchKey(it)}" })
        val group = groups.firstOrNull { group -> keys.any { it in group.keys } } ?: Group(name).also(groups::add)
        group.keys += keys
        return group
    }
    for (subject in edux) groupFor(subject.name, subject.code).edux += subject
    for (course in lms) {
        val name = courseTitle(course.originalName ?: course.shortName ?: course.courseCode ?: "Course ${course.id}")
        groupFor(name, course.courseCode?.let(::subjectCode)).lms += course
    }
    for (course in elearning) {
        groupFor(courseTitle(course.title.ifBlank { course.code }), subjectCode(course.code)).elearning += course
    }
    val collator = Collator.getInstance(Locale.forLanguageTag("vi"))
    return groups.map { CourseSubject(it.name, it.edux.toList(), it.lms.toList(), it.elearning.toList()) }.sortedWith(compareBy(collator) { it.name })
}

/** "INFO3020-1-1-26(N01)" → "INFO3020": an LMS or E-Learning course code without its class section. */
private fun subjectCode(courseCode: String): String = courseCode.substringBefore('-')

/** Unicode-normalised too: Vietnamese text can arrive with its accents composed or as separate marks. */
internal fun matchKey(text: String): String =
    Normalizer.normalize(text, Normalizer.Form.NFC).lowercase(Locale.ROOT).split(WHITESPACE).filter(String::isNotEmpty).joinToString(" ")

internal val WHITESPACE = Regex("""\s+""")
