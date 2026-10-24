package com.ernestnguyen.cmcu.elearning.data

import com.ernestnguyen.cmcu.elearning.data.net.STATIC_URL
import okhttp3.HttpUrl.Companion.toHttpUrl

/**
 * The website ignores the player's slide changes this long after it opens a lecture: the player
 * jumps to where the student left off as it starts, and that isn't the student moving on.
 */
const val LECTURE_SETTLE_MS = 6_000L

/**
 * The school's lecture player, which plays the iSpring presentation in [content] (the slide
 * folder the item's content names) from [startSlide], where the student left off.
 */
fun lecturePlayerUrl(content: String, startSlide: String?, completed: Boolean, now: Long): String =
    "$STATIC_URL/h5p-content/index.html".toHttpUrl().newBuilder()
        .addQueryParameter("t", now.toString())
        // Folders are named from the static host's root, which starts with the same path segment as STATIC_URL.
        .addQueryParameter("slideFolder", "${STATIC_URL.toHttpUrl().pathSegments.first()}/$content")
        .apply {
            if (!startSlide.isNullOrEmpty()) addQueryParameter("startSlide", startSlide)
            if (completed) addQueryParameter("isCompleted", "true")
        }
        .build()
        .toString()

/** A progress save the player's messages call for. */
sealed interface LectureReport {
    /** The student is on [slide] of the lecture, [percent] of the way through. */
    data class Progress(val slide: Int, val percent: Int) : LectureReport

    /** The player says the lecture is done: its last slide played out, and any quiz on it passed. */
    data class Finished(val lastSlide: Int) : LectureReport
}

/**
 * Turns the lecture player's `SLIDE_CHANGED` messages into progress saves, exactly as the
 * website's lecture page does. The player sends the index of each slide it moves to, and
 * `slide == totalSlides` once the last slide is complete.
 */
class LectureTracker(private val openedAt: Long) {
    private var totalSlides = 0
    private var lastSlide = 0

    fun slideChanged(slide: Int, total: Int, now: Long): LectureReport? {
        // The website only learns the slide count from the first message, so that one can't finish the lecture.
        val known = totalSlides
        if (known == 0) totalSlides = total
        if (slide == total && known > 0) return LectureReport.Finished(lastSlide)
        if (slide == 0 || total <= 0 || now - openedAt < LECTURE_SETTLE_MS) return null
        lastSlide = slide
        // As the website works it out, floating point and all: 29 of 100 slides is 28%.
        return LectureReport.Progress(slide, (slide.toDouble() / total * 100).toInt())
    }
}
