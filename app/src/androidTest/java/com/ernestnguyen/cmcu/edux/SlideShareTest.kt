package com.ernestnguyen.cmcu.edux

import android.content.Intent
import android.net.Uri
import androidx.core.content.IntentCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.ernestnguyen.cmcu.container
import com.ernestnguyen.cmcu.edux.data.SlideContent
import com.ernestnguyen.cmcu.edux.data.slide.SlideGrade
import com.ernestnguyen.cmcu.edux.data.slide.SlideQuestion
import com.ernestnguyen.cmcu.edux.ui.lessons.QuestionState
import com.ernestnguyen.cmcu.edux.ui.lessons.questionText
import com.ernestnguyen.cmcu.edux.ui.lessons.slideShare
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException

@RunWith(AndroidJUnit4::class)
class SlideShareTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun thePictureAndNotesAreSharedAsFiles() {
        val intent = share(SlideContent("42", "Slide", PNG, "Ghi chú: \$E = mc^2\$", null))
        assertEquals(Intent.ACTION_SEND_MULTIPLE, intent.action)
        assertTrue(intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        val (picture, notes) = IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)!!
        assertEquals("image/png", context.contentResolver.getType(picture))
        assertEquals("text/plain", context.contentResolver.getType(notes))
        assertEquals("Ghi chú: \$E = mc^2\$", context.contentResolver.openInputStream(notes)!!.use { it.reader().readText() })
    }

    @Test
    fun aPictureThatWontDecodeLeavesTheNotes() {
        assertEquals(Intent.ACTION_SEND, share(SlideContent("42", "Slide", "not base64!", "Notes", null)).action)
    }

    @Test
    fun nothingToShareIsAnError() {
        assertThrows(IOException::class.java) { share(SlideContent("42", "Slide", "not base64!", null, null)) }
    }

    @Test
    fun anUnansweredQuestionCopiesItsChoices() {
        assertEquals("Q?\n\nA. one\nB. two", context.questionText(QuestionState.Loaded(QUESTION)))
    }

    @Test
    fun aRightAnswerCopiesTheAnswerAndExplanation() {
        val state = QuestionState.Loaded(QUESTION, picked = "B", grade = grade(isCorrect = true, explanation = "Because."))
        assertEquals("Q?\n\nA. one\nB. two\n\nCorrect answer: B.\nExplanation: Because.", context.questionText(state))
    }

    @Test
    fun aWrongAnswerCopiesThePickAndTheRightOne() {
        val state = QuestionState.Loaded(QUESTION, picked = "A", grade = grade(isCorrect = false, explanation = null))
        assertEquals("Q?\n\nA. one\nB. two\n\nI chose A, correct answer is B.", context.questionText(state))
    }

    private fun grade(isCorrect: Boolean, explanation: String?) = SlideGrade(isCorrect, "B", "two", explanation, false, null, null)

    private fun share(slide: SlideContent) = runBlocking { slideShare(context, context.container.edux.repository, slide) }

    private companion object {
        val QUESTION = SlideQuestion("1", "Q?", listOf("A" to "one", "B" to "two"), 0, 0, hideText = false, hideChoiceText = false)

        /** One pixel. */
        const val PNG = "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg=="
    }
}
