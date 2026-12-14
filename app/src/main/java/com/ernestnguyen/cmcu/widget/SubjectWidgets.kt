package com.ernestnguyen.cmcu.widget

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.View
import android.widget.RemoteViews
import androidx.annotation.LayoutRes
import com.ernestnguyen.cmcu.MainActivity
import com.ernestnguyen.cmcu.R
import com.ernestnguyen.cmcu.courses.SavedSubject
import com.ernestnguyen.cmcu.courses.displayName

/** Opens a subject; the intent's data is `subject:<key>`. */
const val ACTION_OPEN_SUBJECT = "com.ernestnguyen.cmcu.action.OPEN_SUBJECT"

/** Subjects: the Courses tab's subjects, each as its icon and name. */
class SubjectsWidget : CmcuWidget() {
    override fun views(context: Context, widget: PlacedWidget, data: WidgetData): RemoteViews =
        subjectGrid(context, widget, data, R.layout.widget_subject_row, cellWidthDp = 150, cellHeightDp = 58) { subject ->
            setInt(R.id.cell_card, "setBackgroundResource", widget.palette.row)
            setTextViewText(R.id.cell_name, data.icons.displayName(subject.route.name))
            setTextColor(R.id.cell_name, widget.palette.text)
            setBadge(context, subject, widget.palette.dark, sizeDp = 32)
        }
}

/** Subject icons: the same subjects as icons only. */
class SubjectIconsWidget : CmcuWidget() {
    override fun views(context: Context, widget: PlacedWidget, data: WidgetData): RemoteViews =
        subjectGrid(context, widget, data, R.layout.widget_subject_icon, cellWidthDp = 52, cellHeightDp = 56) { subject ->
            setContentDescription(R.id.cell_root, data.icons.displayName(subject.route.name))
            setBadge(context, subject, widget.palette.dark, sizeDp = 44)
        }
}

/**
 * [data]'s subjects in as many [cell] columns and rows as fit, each opening its subject.
 *
 * shortcut: subjects that don't fit are left out until the widget is made bigger; switch to a RemoteViewsService list if anyone has more courses than fit.
 */
private fun subjectGrid(
    context: Context,
    widget: PlacedWidget,
    data: WidgetData,
    @LayoutRes cell: Int,
    cellWidthDp: Int,
    cellHeightDp: Int,
    fill: RemoteViews.(SavedSubject) -> Unit,
): RemoteViews = RemoteViews(context.packageName, R.layout.widget_subjects).apply {
    val padding = 20
    setInt(R.id.widget_root, "setBackgroundResource", widget.palette.background)
    setMessage(context.getString(R.string.widget_subjects_empty).takeIf { data.subjects.isEmpty() }, widget.palette)
    removeAllViews(R.id.widget_grid)
    val columns = fit(widget.widthDp - padding, cellWidthDp)
    val shown = data.subjects.take(columns * fit(widget.heightDp - padding, cellHeightDp))
    for (row in shown.chunked(columns)) {
        val rowViews = RemoteViews(context.packageName, R.layout.widget_grid_row)
        for (i in 0 until columns) {
            val subject = row.getOrNull(i)
            rowViews.addView(R.id.grid_row, RemoteViews(context.packageName, cell).apply {
                // An empty cell still takes its share of the width, so the last row lines up with the rest.
                if (subject == null) {
                    setViewVisibility(R.id.cell_root, View.INVISIBLE)
                } else {
                    fill(subject)
                    setOnClickPendingIntent(R.id.cell_root, openSubject(context, subject))
                }
            })
        }
        addView(R.id.widget_grid, rowViews)
    }
    setOnClickPendingIntent(R.id.widget_root, openApp(context, checkIn = false))
}

private fun openSubject(context: Context, subject: SavedSubject): PendingIntent = PendingIntent.getActivity(
    context,
    0,
    // The key goes in the data rather than an extra, so each subject gets a PendingIntent of its own.
    Intent(context, MainActivity::class.java).setAction(ACTION_OPEN_SUBJECT).setData(Uri.fromParts("subject", subject.key, null)),
    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
)
