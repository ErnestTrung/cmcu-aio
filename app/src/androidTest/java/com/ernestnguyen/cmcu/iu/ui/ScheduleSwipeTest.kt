package com.ernestnguyen.cmcu.iu.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.swipeUp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ernestnguyen.cmcu.ui.theme.CmcuTheme
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ScheduleSwipeTest {
    @get:Rule
    val compose = createComposeRule()

    private val day = LocalDate.of(2026, 11, 19)

    @Test
    fun pickerSwipesMovePagesAndOpenOrCloseTheMonth() {
        val calls = mutableListOf<String>()
        var state by mutableStateOf(ScheduleUiState(selectedDay = day))
        compose.setContent {
            CmcuTheme {
                Box(Modifier.testTag("picker")) {
                    DayPicker(
                        state = state,
                        onSelect = {},
                        onPrevious = { calls += "previous" },
                        onNext = { calls += "next" },
                        onToggleMonth = { calls += "toggle"; state = state.copy(monthView = !state.monthView) },
                    )
                }
            }
        }
        val picker = compose.onNodeWithTag("picker")
        picker.performTouchInput { swipeLeft() }
        picker.performTouchInput { swipeRight() }
        picker.performTouchInput { swipeUp() } // already the week: nothing to close
        picker.performTouchInput { swipeDown() }
        compose.waitForIdle()
        picker.performTouchInput { swipeDown() } // already the month
        picker.performTouchInput { swipeUp() }
        compose.waitForIdle()
        assertEquals(listOf("next", "previous", "toggle", "toggle"), calls)
    }

    @Test
    fun listSwipesSidewaysMoveADay() {
        val selected = mutableListOf<LocalDate>()
        compose.setContent {
            CmcuTheme {
                Box(Modifier.fillMaxSize().testTag("list")) {
                    DayList(state = ScheduleUiState(selectedDay = day), onSelect = { selected += it }, onRetry = {}, onOpen = {})
                }
            }
        }
        val list = compose.onNodeWithTag("list")
        list.performTouchInput { swipeLeft() }
        list.performTouchInput { swipeRight() }
        list.performTouchInput { swipeDown() }
        compose.waitForIdle()
        assertEquals(listOf(day.plusDays(1), day.minusDays(1)), selected)
    }
}
