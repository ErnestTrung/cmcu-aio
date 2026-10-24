package com.ernestnguyen.cmcu.edux

import com.ernestnguyen.cmcu.edux.data.LessonProgress
import com.ernestnguyen.cmcu.edux.data.net.LessonDocument
import com.ernestnguyen.cmcu.edux.data.progress
import com.ernestnguyen.cmcu.edux.data.resumeIndex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LessonProgressTest {
    private var nextId = 0

    private fun slide(passed: Boolean = false, questions: Int = 2) = LessonDocument(
        id = "${nextId++}",
        status = if (passed) "completed" else "active",
        passQuestions = "$questions",
    )

    private fun video() = LessonDocument(id = "${nextId++}", itemType = "video")

    @Test
    fun onlySlidesWithQuestionsCount() {
        val docs = listOf(slide(questions = 0), slide(passed = true), video(), slide(), slide(passed = true))
        assertEquals(LessonProgress(passed = 2, total = 3), docs.progress())
        assertFalse(docs.progress().isFinished)
    }

    @Test
    fun finishedOncePassingEverySlideWithQuestions() {
        val docs = listOf(slide(passed = true), video(), slide(questions = 0), slide(passed = true))
        assertTrue(docs.progress().isFinished)
        assertNull(docs.resumeIndex())
    }

    @Test
    fun resumesAtFirstSlideStillToPass() {
        val docs = listOf(slide(passed = true), slide(), slide(passed = true), slide())
        assertEquals(1, docs.resumeIndex())
    }

    @Test
    fun resumeBacksUpOverUnmarkedSlidesBeforeIt() {
        // A title slide, a passed slide, then a video and a question-free slide nobody marks.
        val docs = listOf(slide(questions = 0), slide(passed = true), video(), slide(questions = 0), slide())
        assertEquals(2, docs.resumeIndex())
        assertEquals(0, listOf(slide(questions = 0), slide()).resumeIndex())
    }

    @Test
    fun lessonWithoutQuestionsStartsFromTheTop() {
        val docs = listOf(video(), slide(questions = 0))
        assertEquals(0, docs.resumeIndex())
        assertFalse(docs.progress().isFinished)
        assertNull(emptyList<LessonDocument>().resumeIndex())
    }
}
