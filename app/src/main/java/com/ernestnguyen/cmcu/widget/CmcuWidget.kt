package com.ernestnguyen.cmcu.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import androidx.annotation.DrawableRes
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.core.graphics.applyCanvas
import com.ernestnguyen.cmcu.MainActivity
import com.ernestnguyen.cmcu.R
import com.ernestnguyen.cmcu.courses.BadgeFontScale
import com.ernestnguyen.cmcu.courses.SavedSubject
import com.ernestnguyen.cmcu.courses.SavedSubjects
import com.ernestnguyen.cmcu.courses.SubjectIcon
import com.ernestnguyen.cmcu.courses.SubjectIcons
import com.ernestnguyen.cmcu.courses.badgeText
import com.ernestnguyen.cmcu.courses.graphemes
import com.ernestnguyen.cmcu.iu.portal.EARLY_CHECK_IN_MINUTES
import com.ernestnguyen.cmcu.iu.portal.ScheduleCache
import com.ernestnguyen.cmcu.iu.portal.ScheduleEntry
import com.ernestnguyen.cmcu.iu.portal.SessionStore
import com.ernestnguyen.cmcu.iu.portal.currentClass
import com.ernestnguyen.cmcu.iu.portal.startOfWeek
import com.ernestnguyen.cmcu.iu.widget.CheckInWidget
import com.ernestnguyen.cmcu.iu.widget.CompactWeekWidget
import com.ernestnguyen.cmcu.iu.widget.DayWidget
import com.ernestnguyen.cmcu.iu.widget.NextClassWidget
import com.ernestnguyen.cmcu.iu.widget.WeekWidget
import com.ernestnguyen.cmcu.ui.theme.subjectTintColors
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale
import kotlin.math.roundToInt

/**
 * The home-screen widgets. They draw only from what the app has stored (this week's schedule, the
 * Courses tab's subjects), never from the sites, and all redraw together.
 */
abstract class CmcuWidget : AppWidgetProvider() {
    /** This widget's look. Sets every changing property both ways: a launcher may apply it over the previous look rather than afresh. */
    internal abstract fun views(context: Context, widget: PlacedWidget, data: WidgetData): RemoteViews

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) = refreshAll(context)

    override fun onAppWidgetOptionsChanged(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int, newOptions: Bundle) =
        refreshAll(context)

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        val prefs = WidgetPrefs(context)
        appWidgetIds.forEach(prefs::remove)
    }

    /** The last of this kind is gone: stops the alarm if no widget is left. */
    override fun onDisabled(context: Context) = refreshAll(context)

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_REFRESH -> refreshAll(context)
            ACTION_SELECT_DAY -> {
                val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
                val day = intent.getStringExtra(EXTRA_DAY)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                if (day != null) WidgetPrefs(context).setDay(id, day, LocalDate.now())
                refreshAll(context)
            }
            else -> super.onReceive(context, intent)
        }
    }

    /** Shows [day] on widget [id] until midnight. */
    protected fun selectDay(context: Context, id: Int, day: LocalDate): PendingIntent = PendingIntent.getBroadcast(
        context,
        id * 7 + day.dayOfWeek.ordinal,
        Intent(context, javaClass)
            .setAction(ACTION_SELECT_DAY)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
            .putExtra(EXTRA_DAY, day.toString()),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    companion object {
        // The old check-in widget's, so the alarm it left pending is replaced rather than doubled.
        private const val ACTION_REFRESH = "com.ernestnguyen.cmcu.iu.action.REFRESH_WIDGET"
        private const val ACTION_SELECT_DAY = "com.ernestnguyen.cmcu.action.SELECT_DAY"
        private const val EXTRA_DAY = "day"

        private fun all(): List<CmcuWidget> =
            listOf(CheckInWidget(), NextClassWidget(), DayWidget(), WeekWidget(), CompactWeekWidget(), SubjectsWidget(), SubjectIconsWidget())

        /** Redraws every placed widget from what the app has stored. */
        fun refreshAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val placed = all().map { it to manager.getAppWidgetIds(ComponentName(context, it.javaClass)) }
            if (placed.all { (_, ids) -> ids.isEmpty() }) {
                context.getSystemService(AlarmManager::class.java).cancel(refreshIntent(context))
                return
            }
            val data = WidgetData.load(context)
            val prefs = WidgetPrefs(context)
            for ((widget, ids) in placed) {
                for (id in ids) manager.updateAppWidget(id, widget.views(context, placedWidget(context, manager, prefs, id, data.today), data))
            }
            scheduleNextRefresh(context, data)
        }

        private fun placedWidget(context: Context, manager: AppWidgetManager, prefs: WidgetPrefs, id: Int, today: LocalDate): PlacedWidget {
            val options = manager.getAppWidgetOptions(id)
            val info = manager.getAppWidgetInfo(id)
            val density = context.resources.displayMetrics.density
            // Portrait size. Before the launcher reports one, the widget's smallest, which info gives in pixels.
            fun size(option: String, minPx: Int?) = options.getInt(option).takeIf { it > 0 } ?: ((minPx ?: 0) / density).toInt()
            return PlacedWidget(
                id = id,
                widthDp = size(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, info?.minWidth),
                heightDp = size(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, info?.minHeight),
                palette = prefs.style(id).palette,
                day = prefs.day(id, today),
            )
        }

        /**
         * Wakes the widgets when one of today's classes or exams opens for check-in, starts or ends, or else at midnight.
         * The alarm is inexact and non-waking, so it needs no permission and costs no battery.
         */
        private fun scheduleNextRefresh(context: Context, data: WidgetData) {
            val minute = data.now.hour * 60 + data.now.minute
            val next = data.week.orEmpty()
                .filter { it.date == data.today }
                .flatMap { listOf(it.startMinutes - EARLY_CHECK_IN_MINUTES, it.startMinutes, it.endMinutes) }
                .filter { it > minute }
                .minOrNull()
            val at = next?.let { data.today.atStartOfDay().plusMinutes(it.toLong()) } ?: data.today.plusDays(1).atStartOfDay()
            context.getSystemService(AlarmManager::class.java).set(
                AlarmManager.RTC,
                at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(),
                refreshIntent(context),
            )
        }

        private fun refreshIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, CheckInWidget::class.java).setAction(ACTION_REFRESH),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }
}

/** One widget on the home screen. */
internal class PlacedWidget(
    val id: Int,
    /** Portrait size, in dp. */
    val widthDp: Int,
    val heightDp: Int,
    val palette: Palette,
    /** The day picked on it today, else today. */
    val day: LocalDate,
)

/** What the widgets draw from, read once per redraw. */
internal class WidgetData(
    val now: LocalDateTime,
    val signedIn: Boolean,
    /** This week's classes and exams, or null before the app has stored them. */
    val week: List<ScheduleEntry>?,
    val subjects: List<SavedSubject>,
    /** Nicknames and short names, hidden subjects' too, by [com.ernestnguyen.cmcu.courses.CourseSubject.key]. */
    val icons: Map<String, SubjectIcon>,
) {
    val today: LocalDate get() = now.toLocalDate()

    val current: ScheduleEntry? by lazy { week?.let { currentClass(it, now) } }

    fun entriesOn(day: LocalDate): List<ScheduleEntry> = week.orEmpty().filter { it.date == day }

    /** Why there's no schedule to show, or null when there is one. */
    fun problem(context: Context): String? = when {
        !signedIn -> context.getString(R.string.widget_sign_in_prompt)
        week == null -> context.getString(R.string.widget_not_loaded)
        else -> null
    }

    companion object {
        fun load(context: Context): WidgetData {
            val now = LocalDateTime.now()
            val signedIn = SessionStore(context).load() != null
            return WidgetData(
                now = now,
                signedIn = signedIn,
                week = if (signedIn) ScheduleCache(context).load(now.toLocalDate().startOfWeek()) else null,
                subjects = SavedSubjects(context).load(),
                icons = SubjectIcons(context).icons.value,
            )
        }
    }
}

/** Each placed widget's style and picked day, by widget id. */
internal class WidgetPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("widgets", Context.MODE_PRIVATE)

    fun style(id: Int): WidgetStyle = WidgetStyle.entries.firstOrNull { it.name == prefs.getString("style:$id", null) } ?: WidgetStyle.MatchPhone

    fun setStyle(id: Int, style: WidgetStyle) = prefs.edit { putString("style:$id", style.name) }

    fun day(id: Int, today: LocalDate): LocalDate = pickedDay(prefs.getString("day:$id", null), today)

    fun setDay(id: Int, day: LocalDate, today: LocalDate) = prefs.edit { putString("day:$id", "$today|$day") }

    fun remove(id: Int) = prefs.edit {
        remove("style:$id")
        remove("day:$id")
    }
}

/** The day in [saved] ("picked on|day") if it was picked [today], else [today]: a pick lasts until midnight. */
internal fun pickedDay(saved: String?, today: LocalDate): LocalDate {
    val (on, day) = saved?.split('|')?.takeIf { it.size == 2 } ?: return today
    if (on != today.toString()) return today
    return runCatching { LocalDate.parse(day) }.getOrDefault(today)
}

/** How many items of [itemDp] fit in [sizeDp]: at least one, so a widget never comes out blank. */
internal fun fit(sizeDp: Int, itemDp: Int): Int = (sizeDp / itemDp).coerceAtLeast(1)

/** The [fit] rows of one day's [entries] to show. On today, ones already over make room first. */
internal fun visibleRows(entries: List<ScheduleEntry>, fit: Int, now: LocalDateTime): List<ScheduleEntry> {
    val minute = now.hour * 60 + now.minute
    val over = entries.filter { it.date == now.toLocalDate() && it.endMinutes <= minute }
        .take((entries.size - fit).coerceAtLeast(0))
        .toSet()
    return (entries - over).take(fit)
}

/** Opens the app, straight into check-in while a class is on. */
internal fun openApp(context: Context, checkIn: Boolean): PendingIntent {
    val intent = Intent(context, MainActivity::class.java)
    if (checkIn) intent.action = CheckInWidget.ACTION_CHECK_IN_NOW
    return PendingIntent.getActivity(
        context,
        if (checkIn) 1 else 0,
        intent,
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
}

internal val Context.locale: Locale get() = resources.configuration.locales[0]

/** Shows [text] in the layout's `widget_message`, or hides it when null. */
internal fun RemoteViews.setMessage(text: String?, palette: Palette) {
    setViewVisibility(R.id.widget_message, if (text == null) View.GONE else View.VISIBLE)
    setTextViewText(R.id.widget_message, text.orEmpty())
    setTextColor(R.id.widget_message, palette.textVariant)
}

/** Fills a `widget_status`: a tick or cross once the teacher has confirmed attendance, or an exam tag. */
internal fun RemoteViews.setStatus(entry: ScheduleEntry) {
    if (entry.isExam) {
        setViewVisibility(R.id.row_exam, View.VISIBLE)
        return
    }
    val icon = when (entry.attended) {
        true -> R.drawable.widget_present
        false -> R.drawable.widget_absent
        null -> return
    }
    setImageViewResource(R.id.row_status, icon)
    setContentDescription(R.id.row_status, entry.attendance)
    setViewVisibility(R.id.row_status, View.VISIBLE)
}

/** Fills a `widget_badge` of [sizeDp] as the Courses tab draws it: the subject's icon, or a book, on its tint. */
internal fun RemoteViews.setBadge(context: Context, subject: SavedSubject?, dark: Boolean, sizeDp: Int) {
    val (background, content) = subjectTintColors(subject?.tint ?: 0, dark)
    setTintedImage(context, R.id.badge_bg, R.drawable.widget_badge, sizeDp.toFloat(), background.toArgb())
    val chars = graphemes(subject?.icon.orEmpty())
    setViewVisibility(R.id.badge_book, if (chars.isEmpty()) View.VISIBLE else View.GONE)
    setViewVisibility(R.id.badge_text, if (chars.isEmpty()) View.GONE else View.VISIBLE)
    if (chars.isEmpty()) {
        // The book fills 55% of the badge, as in the app.
        setTintedImage(context, R.id.badge_book, R.drawable.widget_ic_book, sizeDp * 0.55f, content.toArgb())
        val inset = (sizeDp * 0.225f * context.resources.displayMetrics.density).toInt()
        setViewPadding(R.id.badge_book, inset, inset, inset, inset)
        return
    }
    setTextViewText(R.id.badge_text, badgeText(chars))
    setTextColor(R.id.badge_text, content.toArgb())
    setTextViewTextSize(R.id.badge_text, TypedValue.COMPLEX_UNIT_DIP, sizeDp * BadgeFontScale[chars.size - 1])
}

/**
 * Shows [res] in [color], [heightDp] tall, in this view alone. HyperOS's launcher shares one drawable among the
 * views showing the same resource, so a colour filter on the resource recolours every one of them; a bitmap is the view's own.
 */
internal fun RemoteViews.setTintedImage(context: Context, viewId: Int, @DrawableRes res: Int, heightDp: Float, color: Int) {
    setImageViewBitmap(viewId, shape(context, res, heightDp))
    setInt(viewId, "setColorFilter", color)
}

private val shapes = HashMap<Pair<Int, Int>, Bitmap>()

/** [res] drawn once per size: the same bitmap object is sent once per update, however many views show it. */
private fun shape(context: Context, @DrawableRes res: Int, heightDp: Float): Bitmap = synchronized(shapes) {
    val height = (heightDp * context.resources.displayMetrics.density).roundToInt()
    shapes.getOrPut(res to height) {
        val drawable = ContextCompat.getDrawable(context, res)!!
        // Shapes have no size of their own; drawn square.
        val width = if (drawable.intrinsicHeight > 0) height * drawable.intrinsicWidth / drawable.intrinsicHeight else height
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).applyCanvas {
            drawable.setBounds(0, 0, width, height)
            drawable.draw(this)
        }
    }
}
