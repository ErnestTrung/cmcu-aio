package com.ernestnguyen.cmcu.edux

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ernestnguyen.cmcu.edux.ui.common.Markdown
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MarkdownTapTest {
    @get:Rule
    val compose = createComposeRule()

    /** An answer's text fills most of its row, so a tap on it has to reach the row. */
    @Test
    fun tappingTextThatIsntSelectableReachesTheRow() {
        var taps = 0
        compose.setContent {
            Box(Modifier.testTag("row").clickable { taps++ }) { Markdown("Shapelet outlier, \$x^2\$", selectable = false) }
        }
        compose.onNodeWithTag("row").performTouchInput { click() }
        compose.runOnIdle { assertEquals(1, taps) }
    }
}
