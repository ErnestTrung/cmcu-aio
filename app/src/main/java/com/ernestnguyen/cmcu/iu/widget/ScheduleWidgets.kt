package com.ernestnguyen.cmcu.iu.widget

import android.content.Context
import android.graphics.Color
import android.view.View
import android.widget.RemoteViews
import com.ernestnguyen.cmcu.R
import com.ernestnguyen.cmcu.courses.displayName
import com.ernestnguyen.cmcu.courses.matchKey
import com.ernestnguyen.cmcu.courses.shortName
import com.ernestnguyen.cmcu.iu.portal.ScheduleEntry
import com.ernestnguyen.cmcu.iu.portal.startOfWeek
import com.ernestnguyen.cmcu.iu.ui.DayMark
import com.ernestnguyen.cmcu.iu.ui.dayMarks
import com.ernestnguyen.cmcu.widget.CmcuWidget
import com.ernestnguyen.cmcu.widget.Palette
import com.ernestnguyen.cmcu.widget.PlacedWidget
import com.ernestnguyen.cmcu.widget.SELECTED_DAY
import com.ernestnguyen.cmcu.widget.WidgetData
import com.ernestnguyen.cmcu.widget.fit
import com.ernestnguyen.cmcu.widget.locale
import com.ernestnguyen.cmcu.widget.openApp
import com.ernestnguyen.cmcu.widget.setBadge
import com.ernestnguyen.cmcu.widget.setMessage
import com.ernestnguyen.cmcu.widget.setStatus
import com.ernestnguyen.cmcu.widget.setTintedImage
import com.ernestnguyen.cmcu.widget.visibleRows
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle

// Heights in dp, from the layouts, for how many rows fit.
private const val DAY_HEADER = 66
private const val DAY_ROW = 64
private const val WEEK_HEADER = 143
private const val WEEK_ROW = 81
private const val COMPACT_HEADER = 63
private const val COMPACT_ROW = 76

/** Day: today's classes and exams. */
class DayWidget : CmcuWidget() {
    override fun views(context: Context, widget: PlacedWidget, data: WidgetData): RemoteViews =
        RemoteViews(context.packageName, R.layout.widget_day).apply {
            val palette = widget.palette
            val entries = data.entriesOn(data.today)
            setInt(R.id.widget_root, "setBackgroundResource", palette.background)
            setTextViewText(R.id.widget_date, data.today.format(DateTimeFormatter.ofPattern("EEE d MMM", context.locale)))
            setTextColor(R.id.widget_date, palette.text)
            val classes = entries.count { !it.isExam }
            setTextViewText(R.id.widget_count, if (classes > 0) context.resources.getQuantityString(R.plurals.schedule_class_count, classes, classes) else "")
            setTextColor(R.id.widget_count, palette.textVariant)
            setMessage(data.problem(context) ?: context.getString(R.string.schedule_no_classes).takeIf { entries.isEmpty() }, palette)
            removeAllViews(R.id.widget_rows)
            for (entry in visibleRows(entries, fit(widget.heightDp - DAY_HEADER, DAY_ROW), data.now)) {
                addView(R.id.widget_rows, RemoteViews(context.packageName, R.layout.widget_day_row).apply {
                    setInt(R.id.row_root, "setBackgroundResource", palette.row)
                    setTextViewText(R.id.row_time, entry.startTime)
                    setTextColor(R.id.row_time, palette.text)
                    setTextViewText(R.id.row_subject, data.icons.displayName(entry.subject))
                    setTextColor(R.id.row_subject, palette.text)
                    setTextViewText(R.id.row_room, entry.room?.let { context.getString(R.string.schedule_room, it) }.orEmpty())
                    setTextColor(R.id.row_room, palette.textVariant)
                    setViewVisibility(R.id.row_room, if (entry.room == null) View.GONE else View.VISIBLE)
                    setStatus(entry)
                })
            }
            setOnClickPendingIntent(R.id.widget_root, openApp(context, checkIn = data.current != null))
        }
}

/** Week: the week as the Schedule tab shows it. Tapping a day shows its classes until midnight. */
class WeekWidget : CmcuWidget() {
    override fun views(context: Context, widget: PlacedWidget, data: WidgetData): RemoteViews =
        RemoteViews(context.packageName, R.layout.widget_week).apply {
            val palette = widget.palette
            val locale = context.locale
            val day = widget.day
            setInt(R.id.widget_root, "setBackgroundResource", palette.background)
            setTextViewText(R.id.widget_weekday, day.format(DateTimeFormatter.ofPattern("EEEE", locale)).replaceFirstChar { it.titlecase(locale) })
            setTextColor(R.id.widget_weekday, palette.textVariant)
            setTextViewText(R.id.widget_date, day.format(DateTimeFormatter.ofPattern("d MMMM", locale)))
            setTextColor(R.id.widget_date, palette.text)
            // White on dark backgrounds, as the app's dark logo is.
            if (palette.dark) {
                setTintedImage(context, R.id.widget_logo, R.drawable.widget_logo, 24f, Color.WHITE)
            } else {
                setImageViewResource(R.id.widget_logo, R.drawable.widget_logo)
                setInt(R.id.widget_logo, "setColorFilter", 0)
            }
            // Below 4 columns the logo would squeeze the date to "16 Dece…".
            setViewVisibility(R.id.widget_logo, if (widget.widthDp >= 310) View.VISIBLE else View.GONE)

            val marks = dayMarks(data.week.orEmpty())
            removeAllViews(R.id.widget_days)
            for (date in weekOf(data.today)) {
                addView(R.id.widget_days, RemoteViews(context.packageName, R.layout.widget_week_day).apply {
                    val selected = date == day
                    val text = if (selected) Color.WHITE else palette.text
                    setTextViewText(R.id.cell_label, date.dayOfWeek.getDisplayName(TextStyle.SHORT, locale).uppercase(locale))
                    setTextColor(R.id.cell_label, text)
                    setTextViewText(R.id.cell_number, date.dayOfMonth.toString())
                    setTextColor(R.id.cell_number, text)
                    when {
                        selected -> setInt(R.id.cell_root, "setBackgroundResource", R.drawable.widget_day_selected)
                        date == data.today -> setInt(R.id.cell_root, "setBackgroundResource", R.drawable.widget_day_today)
                    }
                    val mark = marks[date]
                    setViewVisibility(R.id.cell_dot, if (mark == null) View.INVISIBLE else View.VISIBLE)
                    setTintedImage(context, R.id.cell_dot, R.drawable.widget_dot, 6f, if (mark == DayMark.Exam) palette.examMark else palette.classMark)
                    setOnClickPendingIntent(R.id.cell_root, selectDay(context, widget.id, date))
                })
            }

            val entries = data.entriesOn(day)
            setMessage(data.problem(context) ?: context.getString(R.string.schedule_no_classes).takeIf { entries.isEmpty() }, palette)
            removeAllViews(R.id.widget_rows)
            for (entry in visibleRows(entries, fit(widget.heightDp - WEEK_HEADER, WEEK_ROW), data.now)) {
                addView(R.id.widget_rows, weekRow(context, palette, entry, data.icons.displayName(entry.subject)))
            }
            setOnClickPendingIntent(R.id.widget_root, openApp(context, checkIn = data.current != null))
        }

    /** The app's EntryCard. */
    private fun weekRow(context: Context, palette: Palette, entry: ScheduleEntry, subject: String) =
        RemoteViews(context.packageName, R.layout.widget_week_row).apply {
            setInt(R.id.row_root, "setBackgroundResource", palette.row)
            setInt(R.id.row_card, "setBackgroundResource", palette.card)
            setTextViewText(R.id.row_time, entry.startTime)
            setTextColor(R.id.row_time, palette.text)
            setTextViewText(R.id.row_end, entry.endTime)
            setTextColor(R.id.row_end, palette.textVariant)
            setTextViewText(R.id.row_subject, subject)
            setTextColor(R.id.row_subject, palette.text)
            setViewVisibility(R.id.row_room_line, if (entry.room == null) View.GONE else View.VISIBLE)
            setTextViewText(R.id.row_room, entry.room?.let { context.getString(R.string.schedule_room, it) }.orEmpty())
            setTextColor(R.id.row_room, palette.text)
            setTintedImage(context, R.id.row_room_icon, R.drawable.widget_ic_place, 14f, palette.accent)
            setStatus(entry)
        }
}

/** Compact week: a dot for each day, then the picked day's classes with their subject icons. */
class CompactWeekWidget : CmcuWidget() {
    override fun views(context: Context, widget: PlacedWidget, data: WidgetData): RemoteViews =
        RemoteViews(context.packageName, R.layout.widget_compact_week).apply {
            val palette = widget.palette
            val day = widget.day
            setInt(R.id.widget_root, "setBackgroundResource", palette.background)

            val marks = dayMarks(data.week.orEmpty())
            removeAllViews(R.id.widget_days)
            for (date in weekOf(data.today)) {
                addView(R.id.widget_days, RemoteViews(context.packageName, R.layout.widget_dot_day).apply {
                    val color = when {
                        date == day -> SELECTED_DAY
                        marks[date] == DayMark.Exam -> palette.examMark
                        marks[date] == DayMark.Class -> palette.classMark
                        else -> palette.noMark
                    }
                    setTintedImage(context, R.id.cell_dot, R.drawable.widget_dot, 12f, color)
                    setTextViewText(R.id.cell_label, date.format(DateTimeFormatter.ofPattern("dd/MM")))
                    setTextColor(R.id.cell_label, palette.text)
                    setViewVisibility(R.id.cell_label, if (date == day) View.VISIBLE else View.INVISIBLE)
                    setContentDescription(R.id.cell_root, date.format(DateTimeFormatter.ofPattern("EEEE d MMMM", context.locale)))
                    setOnClickPendingIntent(R.id.cell_root, selectDay(context, widget.id, date))
                })
            }

            val entries = data.entriesOn(day)
            setMessage(data.problem(context) ?: context.getString(R.string.schedule_no_classes).takeIf { entries.isEmpty() }, palette)
            val subjects = data.subjects.associateBy { it.key }
            removeAllViews(R.id.widget_rows)
            for (entry in visibleRows(entries, fit(widget.heightDp - COMPACT_HEADER, COMPACT_ROW), data.now)) {
                addView(R.id.widget_rows, RemoteViews(context.packageName, R.layout.widget_compact_row).apply {
                    setInt(R.id.row_root, "setBackgroundResource", palette.row)
                    setTextViewText(R.id.row_time, entry.timeRange)
                    setTextColor(R.id.row_time, palette.textVariant)
                    setTextViewText(R.id.row_subject, data.icons.shortName(entry.subject))
                    setTextColor(R.id.row_subject, palette.text)
                    // Courses icons go by the Courses tab's subject names, which match the portal's when the sites agree.
                    setBadge(context, subjects[matchKey(entry.subject)], palette.dark, sizeDp = 28)
                    setStatus(entry)
                })
            }
            setOnClickPendingIntent(R.id.widget_root, openApp(context, checkIn = data.current != null))
        }
}

private fun weekOf(day: LocalDate): List<LocalDate> = (0L..6L).map { day.startOfWeek().plusDays(it) }
