package com.ernestnguyen.cmcu.widget

import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.ernestnguyen.cmcu.R
import com.ernestnguyen.cmcu.courses.SavedSubject
import com.ernestnguyen.cmcu.courses.SubjectIcon
import com.ernestnguyen.cmcu.courses.matchKey
import com.ernestnguyen.cmcu.courses.SubjectRoute
import com.ernestnguyen.cmcu.iu.portal.ScheduleEntry
import com.ernestnguyen.cmcu.iu.widget.CheckInWidget
import com.ernestnguyen.cmcu.iu.widget.CompactWeekWidget
import com.ernestnguyen.cmcu.iu.widget.DayWidget
import com.ernestnguyen.cmcu.iu.widget.NextClassWidget
import com.ernestnguyen.cmcu.iu.widget.WeekWidget
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.TextStyle
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WidgetsTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    /** A Tuesday. */
    private val today = LocalDate.of(2026, 10, 13)
    private val lesson = entry("1", "Lập trình di động", 13, 30, 16, 0, today).copy(attendance = "Có mặt(3)")
    private val exam = entry("2", "Xác suất thống kê", 9, 0, 11, 0, today.plusDays(2)).copy(isExam = true)
    private val week = listOf(lesson, exam)

    @Test
    fun currentClassShowsTheClassUnderWay() {
        val view = render(CheckInWidget(), data(today.atTime(14, 0)))
        assertEquals(context.getString(R.string.widget_current_class), view.text(R.id.widget_label))
        assertEquals("13:30", view.text(R.id.widget_time))
        assertEquals("LTDĐ", view.text(R.id.widget_title))
        assertEquals("P.301", view.text(R.id.widget_room))
    }

    @Test
    fun currentClassSaysWhenThereIsNone() {
        val view = render(CheckInWidget(), data(today.atTime(9, 0)))
        assertEquals(context.getString(R.string.widget_no_class_now), view.text(R.id.widget_title))
        assertEquals(View.GONE, view.findViewById<View>(R.id.widget_time).visibility)
    }

    @Test
    fun nextClassNamesALaterDay() {
        val view = render(NextClassWidget(), data(today.atTime(14, 0)))
        val thursday = exam.date.dayOfWeek.getDisplayName(TextStyle.SHORT, context.resources.configuration.locales[0])
        assertEquals("${context.getString(R.string.schedule_exam)} · $thursday", view.text(R.id.widget_label))
        assertEquals("09:00", view.text(R.id.widget_time))
    }

    @Test
    fun signedOutAsksToSignIn() {
        val view = render(NextClassWidget(), WidgetData(today.atTime(14, 0), signedIn = false, week = null, subjects = emptyList(), icons = emptyMap()))
        assertEquals(context.getString(R.string.widget_sign_in_prompt), view.text(R.id.widget_title))
    }

    @Test
    fun dayListsTodaysClassesWithAttendance() {
        val view = render(DayWidget(), data(today.atTime(9, 0)))
        assertEquals(1, view.findViewById<ViewGroup>(R.id.widget_rows).childCount)
        assertEquals("Lập trình di động", view.text(R.id.row_subject))
        assertEquals(View.VISIBLE, view.findViewById<View>(R.id.row_status).visibility)
    }

    @Test
    fun weekShowsThePickedDay() {
        val view = render(WeekWidget(), data(today.atTime(9, 0)), day = exam.date)
        assertEquals(7, view.findViewById<ViewGroup>(R.id.widget_days).childCount)
        assertEquals("Xác suất thống kê", view.text(R.id.row_subject))
        assertEquals(View.VISIBLE, view.findViewById<View>(R.id.row_exam).visibility)
    }

    @Test
    fun compactWeekLabelsOnlyThePickedDot() {
        val view = render(CompactWeekWidget(), data(today.atTime(9, 0)))
        val days = view.findViewById<ViewGroup>(R.id.widget_days)
        val labels = (0 until days.childCount).map { days.getChildAt(it).findViewById<TextView>(R.id.cell_label) }
        assertEquals(listOf("13/10"), labels.filter { it.visibility == View.VISIBLE }.map { it.text.toString() })
    }

    @Test
    fun subjectsListEveryOneThatFits() {
        val subjects = listOf(
            SavedSubject(SubjectRoute("Lập trình di động", listOf("e1"), emptyList()), icon = "LT", tint = 2),
            SavedSubject(SubjectRoute("Xác suất thống kê", emptyList(), listOf("7"))),
        )
        val icons = mapOf(matchKey("Xác suất thống kê") to SubjectIcon(nickname = "Stats"))
        val view = render(SubjectsWidget(), WidgetData(today.atTime(9, 0), signedIn = true, week = week, subjects = subjects, icons = icons), width = 340, height = 130)
        assertEquals(listOf("Lập trình di động", "Stats"), view.all(R.id.cell_name).map { (it as TextView).text.toString() })
        assertEquals(listOf("LT"), view.all(R.id.badge_text).filter { it.visibility == View.VISIBLE }.map { (it as TextView).text.toString() })
    }

    @Test
    fun darkStyleUsesLightText() {
        val view = render(DayWidget(), data(today.atTime(9, 0)), style = WidgetStyle.Dark)
        assertEquals(0xFFE3EAF2.toInt(), view.findViewById<TextView>(R.id.widget_date).currentTextColor)
    }

    private fun data(now: LocalDateTime) = WidgetData(now, signedIn = true, week = week, subjects = emptyList(), icons = emptyMap())

    /** Inflates the widget the way a launcher would. */
    private fun render(
        widget: CmcuWidget,
        data: WidgetData,
        day: LocalDate = today,
        width: Int = 300,
        height: Int = 300,
        style: WidgetStyle = WidgetStyle.Light,
    ): View {
        lateinit var view: View
        instrumentation.runOnMainSync {
            view = widget.views(context, PlacedWidget(1, width, height, style.palette, day), data).apply(context, FrameLayout(context))
        }
        return view
    }

    private fun View.text(id: Int) = findViewById<TextView>(id).text.toString()

    /** Every view under this one with [id], in layout order. */
    private fun View.all(id: Int): List<View> =
        listOfNotNull(takeIf { it.id == id }) + ((this as? ViewGroup)?.let { group -> (0 until group.childCount).flatMap { group.getChildAt(it).all(id) } }.orEmpty())

    private fun entry(id: String, subject: String, startHour: Int, startMinute: Int, endHour: Int, endMinute: Int, date: LocalDate) = ScheduleEntry(
        id = id,
        classSectionId = "L$id",
        subject = subject,
        classSection = null,
        room = "P.301",
        lecturer = null,
        date = date,
        dateText = "",
        startHour = "$startHour",
        startMinute = "$startMinute",
        endHour = "$endHour",
        endMinute = "$endMinute",
        firstPeriod = null,
        lastPeriod = null,
        isExam = false,
        examShift = null,
        attendance = null,
    )
}
