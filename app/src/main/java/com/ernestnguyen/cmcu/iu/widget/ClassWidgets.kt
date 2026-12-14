package com.ernestnguyen.cmcu.iu.widget

import android.content.Context
import android.view.View
import android.widget.RemoteViews
import androidx.annotation.StringRes
import com.ernestnguyen.cmcu.R
import com.ernestnguyen.cmcu.courses.shortName
import com.ernestnguyen.cmcu.iu.portal.ScheduleEntry
import com.ernestnguyen.cmcu.iu.portal.upcoming
import com.ernestnguyen.cmcu.widget.CmcuWidget
import com.ernestnguyen.cmcu.widget.PlacedWidget
import com.ernestnguyen.cmcu.widget.WidgetData
import com.ernestnguyen.cmcu.widget.locale
import com.ernestnguyen.cmcu.widget.openApp
import com.ernestnguyen.cmcu.widget.setTintedImage
import java.time.format.TextStyle

/**
 * Current class: the one under way or starting within the check-in window. Tapping it then opens
 * the app's check-in sheet. Keeps the name of the check-in widget it replaced, so copies placed
 * before stay on home screens.
 */
class CheckInWidget : CmcuWidget() {
    override fun views(context: Context, widget: PlacedWidget, data: WidgetData): RemoteViews =
        classTile(context, widget, data, context.getString(R.string.widget_current_class), data.current, R.string.widget_no_class_now)

    companion object {
        const val ACTION_CHECK_IN_NOW = "com.ernestnguyen.cmcu.iu.action.CHECK_IN_NOW"
    }
}

/** Next class: the next class or exam this week after the current one, with its weekday when it isn't today. */
class NextClassWidget : CmcuWidget() {
    override fun views(context: Context, widget: PlacedWidget, data: WidgetData): RemoteViews {
        val next = data.week?.let { upcoming(it, data.now) }
        val label = listOfNotNull(
            context.getString(if (next?.isExam == true) R.string.schedule_exam else R.string.widget_next_class),
            next?.date?.takeIf { it != data.today }?.dayOfWeek?.getDisplayName(TextStyle.SHORT, context.locale),
        ).joinToString(" · ")
        return classTile(context, widget, data, label, next, R.string.widget_no_more_this_week)
    }
}

/** A large start time over the subject's short name and its room, or why there's none: [none] once the schedule is known. */
private fun classTile(
    context: Context,
    widget: PlacedWidget,
    data: WidgetData,
    label: String,
    entry: ScheduleEntry?,
    @StringRes none: Int,
): RemoteViews = RemoteViews(context.packageName, R.layout.widget_class).apply {
    val palette = widget.palette
    setInt(R.id.widget_root, "setBackgroundResource", palette.hero)
    setTextViewText(R.id.widget_label, label)
    setTextColor(R.id.widget_label, palette.heroVariant)
    setTextColor(R.id.widget_time, palette.heroText)
    setTextColor(R.id.widget_title, palette.heroText)
    setTextColor(R.id.widget_room, palette.heroText)
    setTintedImage(context, R.id.widget_room_icon, R.drawable.widget_ic_place, 16f, palette.heroAccent)

    setTextViewText(R.id.widget_time, entry?.startTime.orEmpty())
    setViewVisibility(R.id.widget_time, if (entry == null) View.GONE else View.VISIBLE)
    setTextViewText(R.id.widget_title, entry?.subject?.let(data.icons::shortName) ?: data.problem(context) ?: context.getString(none))
    setTextViewText(R.id.widget_room, entry?.room.orEmpty())
    setViewVisibility(R.id.widget_room_row, if (entry?.room == null) View.GONE else View.VISIBLE)
    setOnClickPendingIntent(R.id.widget_root, openApp(context, checkIn = data.current != null))
}
