package com.ernestnguyen.cmcu.settings

import android.content.ClipboardManager
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.ernestnguyen.cmcu.R
import com.ernestnguyen.cmcu.ui.theme.CmcuTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SettingsScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val signOut = context.getString(R.string.settings_sign_out)
    private val settings = AppSettings(context)
    private var signedOut = 0

    @Test
    fun signingOutAsksFirst() {
        show()
        compose.onNodeWithText(signOut).performScrollTo().performClick()
        assertEquals(0, signedOut)
        // The row and the dialog's button both say it; the dialog's is drawn last.
        compose.onAllNodesWithText(signOut).onLast().performClick()
        assertEquals(1, signedOut)
    }

    @Test
    fun cancellingKeepsYouSignedIn() {
        show()
        compose.onNodeWithText(signOut).performScrollTo().performClick()
        compose.onNodeWithText(context.getString(R.string.common_cancel)).performClick()
        compose.onAllNodesWithText(context.getString(R.string.settings_sign_out_title)).assertCountEquals(0)
        assertEquals(0, signedOut)
    }

    @Test
    fun theAssistantChosenIsKept() {
        val before = settings.assistant.value
        try {
            show()
            compose.onNodeWithText(context.getString(R.string.settings_assistant_choose)).performScrollTo().performClick()
            assertEquals(Assistant.Choose, AppSettings(context).assistant.value)
        } finally {
            settings.setAssistant(before)
        }
    }

    @Test
    fun copyingTheTutorPromptPutsItOnTheClipboard() {
        show()
        compose.onNodeWithContentDescription(context.getString(R.string.settings_tutor_prompt_copy)).performScrollTo().performClick()
        val clip = context.getSystemService(ClipboardManager::class.java).primaryClip
        assertEquals(context.getString(R.string.settings_tutor_prompt_text), clip?.getItemAt(0)?.text)
    }

    private fun show() {
        compose.setContent {
            CmcuTheme { SettingsScreen(settings, onBack = {}, onSignOut = { signedOut++ }) }
        }
    }
}
