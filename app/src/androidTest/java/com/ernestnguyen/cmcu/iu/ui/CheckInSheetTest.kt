package com.ernestnguyen.cmcu.iu.ui

import android.provider.CalendarContract
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.ernestnguyen.cmcu.R
import com.ernestnguyen.cmcu.iu.portal.ScheduleEntry
import com.ernestnguyen.cmcu.ui.theme.CmcuTheme
import java.time.Instant
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CheckInSheetTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun keywordFieldTakesFocusWhenOpenedForTheCurrentClass() {
        compose.setContent {
            CmcuTheme {
                CheckInSheet(CheckInUiState(sampleEntry(), focusKeyword = true, ip = ""), onSubmit = {}, onDismiss = {})
            }
        }
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodes(hasSetTextAction() and isFocused()).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun keywordFieldStaysUnfocusedWhenOpenedByHand() {
        compose.setContent {
            CmcuTheme {
                CheckInSheet(CheckInUiState(sampleEntry(), focusKeyword = false, ip = ""), onSubmit = {}, onDismiss = {})
            }
        }
        compose.waitForIdle()
        compose.onNode(hasSetTextAction()).assertIsNotFocused()
    }

    @Test
    fun anExamOffersTheCalendarInsteadOfCheckIn() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        compose.setContent {
            CmcuTheme {
                CheckInSheet(CheckInUiState(sampleEntry(isExam = true)), onSubmit = {}, onDismiss = {})
            }
        }
        compose.onNodeWithText(context.getString(R.string.schedule_add_to_calendar)).assertExists()
        compose.onNode(hasSetTextAction()).assertDoesNotExist()
    }

    @Test
    fun theCalendarEventIsTheExamInVietnamTime() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val intent = context.calendarIntent(sampleEntry(isExam = true).copy(date = LocalDate.of(2026, 12, 3)))
        assertEquals(Instant.parse("2026-12-03T06:30:00Z").toEpochMilli(), intent.getLongExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, 0))
        assertEquals(Instant.parse("2026-12-03T09:00:00Z").toEpochMilli(), intent.getLongExtra(CalendarContract.EXTRA_EVENT_END_TIME, 0))
        assertEquals("P.301", intent.getStringExtra(CalendarContract.Events.EVENT_LOCATION))
        assertTrue(intent.getStringExtra(CalendarContract.Events.TITLE)!!.contains("Lập trình di động"))
        val noEnd = context.calendarIntent(sampleEntry(isExam = true).copy(endHour = "0", endMinute = "0"))
        assertFalse("A missing end time is left to the calendar app", noEnd.hasExtra(CalendarContract.EXTRA_EVENT_END_TIME))
    }
}

internal fun sampleEntry(isExam: Boolean = false) = ScheduleEntry(
    id = "1",
    classSectionId = "L1",
    subject = "Lập trình di động",
    classSection = "LTDD.01",
    room = "P.301",
    lecturer = null,
    date = LocalDate.now(),
    dateText = "",
    startHour = "13",
    startMinute = "30",
    endHour = "16",
    endMinute = "0",
    firstPeriod = "7",
    lastPeriod = "9",
    isExam = isExam,
    examShift = null,
    attendance = null,
)
