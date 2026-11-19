@file:OptIn(ExperimentalMaterial3Api::class)

package com.ernestnguyen.cmcu.iu.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.CalendarContract
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ernestnguyen.cmcu.R
import com.ernestnguyen.cmcu.iu.portal.ScheduleEntry
import com.ernestnguyen.cmcu.ui.common.LoadingLogo
import com.ernestnguyen.cmcu.ui.common.RefreshBox
import com.ernestnguyen.cmcu.ui.common.SectionTitle
import com.ernestnguyen.cmcu.ui.common.TabHeader
import com.ernestnguyen.cmcu.ui.common.appLocale
import com.ernestnguyen.cmcu.ui.common.resolve
import com.ernestnguyen.cmcu.ui.theme.PresentGreen
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

@Composable
fun ScheduleScreen(
    viewModel: ScheduleViewModel,
    /** The home-screen widget asked to check in to the current class. */
    checkInRequested: Boolean,
    onCheckInRequestHandled: () -> Unit,
    onOpenSettings: () -> Unit,
    onSessionExpired: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val checkIn by viewModel.checkIn.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current

    LaunchedEffect(state.sessionExpired) {
        if (state.sessionExpired) onSessionExpired()
    }
    LifecycleStartEffect(viewModel) {
        viewModel.offerCurrentClass()
        onStopOrDispose {}
    }
    LaunchedEffect(checkInRequested) {
        if (checkInRequested) {
            viewModel.checkInNow()
            onCheckInRequestHandled()
        }
    }
    LaunchedEffect(viewModel) {
        viewModel.state.map { it.notice }.filterNotNull().collect { notice ->
            viewModel.noticeShown()
            snackbar.showSnackbar(notice.resolve(context))
        }
    }

    val month = state.monthView
    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TabHeader(
                title = stringResource(R.string.schedule_title),
                subtitle = if (month) monthLabel(state.selectedDay) else weekLabel(state.weekStart),
                actions = {
                    FilledTonalIconButton(onClick = viewModel::goToToday) {
                        Icon(painterResource(R.drawable.ic_today), contentDescription = stringResource(R.string.schedule_today))
                    }
                    FilledTonalIconButton(onClick = onOpenSettings) {
                        Icon(Icons.Outlined.Settings, contentDescription = stringResource(R.string.settings_title))
                    }
                },
                trailing = {
                    FilledTonalIconButton(onClick = viewModel::previous) {
                        Icon(
                            painterResource(R.drawable.ic_chevron_left),
                            contentDescription = stringResource(if (month) R.string.schedule_previous_month else R.string.schedule_previous_week),
                        )
                    }
                    FilledTonalIconButton(onClick = viewModel::toggleMonthView) {
                        Icon(
                            if (month) Icons.Filled.KeyboardArrowDown else Icons.Filled.KeyboardArrowUp,
                            contentDescription = stringResource(if (month) R.string.schedule_show_week else R.string.schedule_show_month),
                        )
                    }
                    FilledTonalIconButton(onClick = viewModel::next) {
                        Icon(
                            painterResource(R.drawable.ic_chevron_right),
                            contentDescription = stringResource(if (month) R.string.schedule_next_month else R.string.schedule_next_week),
                        )
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            DayPicker(
                state = state,
                onSelect = viewModel::selectDay,
                onPrevious = viewModel::previous,
                onNext = viewModel::next,
                onToggleMonth = viewModel::toggleMonthView,
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            RefreshBox(
                isRefreshing = state.loading,
                onRefresh = viewModel::refresh,
                modifier = Modifier.fillMaxSize(),
            ) {
                DayList(state = state, onSelect = viewModel::selectDay, onRetry = viewModel::refresh, onOpen = viewModel::openCheckIn)
            }
        }
    }

    checkIn?.let { sheet ->
        CheckInSheet(state = sheet, onSubmit = viewModel::submitCheckIn, onDismiss = viewModel::dismissCheckIn)
    }
}

/**
 * The selected day's week, or its whole month with the weekdays named once above it. Swiping
 * sideways moves a week or month; down opens the month, up closes it.
 */
@Composable
internal fun DayPicker(
    state: ScheduleUiState,
    onSelect: (LocalDate) -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onToggleMonth: () -> Unit,
) {
    val today = LocalDate.now()
    val marks = remember(state.entries) { state.marks }
    val locale = appLocale()
    @Composable
    fun RowScope.Cell(day: LocalDate, label: String?) = DayCell(
        day = day,
        label = label,
        selected = day == state.selectedDay,
        isToday = day == today,
        mark = marks[day],
        onClick = { onSelect(day) },
        modifier = Modifier.weight(1f),
    )
    val swipeModifier = Modifier.onSwipe(state.monthView) {
        when (it) {
            Swipe.Left -> onNext()
            Swipe.Right -> onPrevious()
            Swipe.Down -> if (!state.monthView) onToggleMonth()
            Swipe.Up -> if (state.monthView) onToggleMonth()
        }
    }
    Column(Modifier.fillMaxWidth().then(swipeModifier).animateContentSize().padding(horizontal = 12.dp, vertical = 8.dp)) {
        if (!state.monthView) {
            Row { state.weekDays.forEach { Cell(it, weekdayLabel(it.dayOfWeek, locale)) } }
        } else {
            Row(Modifier.padding(bottom = 4.dp)) {
                DayOfWeek.entries.forEach {
                    Text(
                        weekdayLabel(it, locale),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            // Days of other months stay blank, so the selected day never leaves the month on screen.
            val first = state.selectedDay.withDayOfMonth(1)
            val days = List(first.dayOfWeek.value - 1) { null } + (0L until first.lengthOfMonth()).map { first.plusDays(it) }
            days.chunked(7).forEach { week ->
                Row {
                    for (i in 0 until 7) {
                        val day = week.getOrNull(i)
                        if (day == null) Spacer(Modifier.weight(1f)) else Cell(day, label = null)
                    }
                }
            }
        }
    }
}

@Composable
private fun DayCell(
    day: LocalDate,
    label: String?,
    selected: Boolean,
    isToday: Boolean,
    mark: DayMark?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(14.dp)
    val content = if (selected) colors.onPrimary else colors.onSurface
    Column(
        modifier = modifier
            .padding(2.dp)
            .clip(shape)
            .background(if (selected) colors.primary else Color.Transparent)
            .then(if (isToday && !selected) Modifier.border(2.dp, colors.secondary, shape) else Modifier)
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        label?.let { Text(it, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = content, maxLines = 1) }
        Text(day.dayOfMonth.toString(), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = content)
        val dot = when (mark) {
            DayMark.Exam -> colors.error
            DayMark.Class -> colors.secondary
            null -> Color.Transparent
        }
        val description = when (mark) {
            DayMark.Exam -> stringResource(R.string.schedule_exam)
            DayMark.Class -> stringResource(R.string.schedule_has_classes)
            null -> null
        }
        Box(
            Modifier.size(6.dp).clip(CircleShape).background(dot)
                .then(if (description != null) Modifier.semantics { contentDescription = description } else Modifier),
        )
    }
}

@Composable
internal fun DayList(
    state: ScheduleUiState,
    onSelect: (LocalDate) -> Unit,
    onRetry: () -> Unit,
    onOpen: (ScheduleEntry) -> Unit,
) {
    val entries = state.dayEntries
    LazyColumn(
        // Sideways only, so the list still scrolls and pulls to refresh.
        modifier = Modifier.fillMaxSize().onSwipe(state.selectedDay, sidewaysOnly = true) {
            onSelect(state.selectedDay.plusDays(if (it == Swipe.Left) 1 else -1))
        },
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            val classes = entries.count { !it.isExam }
            SectionTitle(state.selectedDay.format(DateTimeFormatter.ofPattern("EEEE, d MMMM", appLocale()))) {
                if (classes > 0) {
                    Text(
                        pluralStringResource(R.plurals.schedule_class_count, classes, classes),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
            }
        }
        state.error?.let { error ->
            item { ErrorCard(error.resolve(), onRetry) }
        }
        if (entries.isEmpty() && !state.loading && state.error == null) {
            item {
                Text(
                    stringResource(R.string.schedule_no_classes),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 24.dp),
                )
            }
        }
        items(entries, key = { it.id }) { entry ->
            EntryCard(entry = entry, onClick = { onOpen(entry) })
        }
    }
}

/** Which way the finger went. */
private enum class Swipe { Left, Right, Up, Down }

/**
 * Calls [onSwipe] when a drag of at least 48dp ends. [key] holds what [onSwipe] reads from the
 * screen state, so the gesture never acts on an old day or view.
 */
private fun Modifier.onSwipe(key: Any?, sidewaysOnly: Boolean = false, onSwipe: (Swipe) -> Unit) = pointerInput(key, sidewaysOnly) {
    val min = 48.dp.toPx()
    var drag = Offset.Zero
    val start = { _: Offset -> drag = Offset.Zero }
    val end: () -> Unit = {
        val (x, y) = drag
        when {
            abs(x) >= abs(y) && abs(x) > min -> onSwipe(if (x < 0) Swipe.Left else Swipe.Right)
            abs(y) > abs(x) && abs(y) > min -> onSwipe(if (y < 0) Swipe.Up else Swipe.Down)
        }
    }
    if (sidewaysOnly) {
        detectHorizontalDragGestures(onDragStart = start, onDragEnd = end) { change, x -> change.consume(); drag += Offset(x, 0f) }
    } else {
        detectDragGestures(onDragStart = start, onDragEnd = end) { change, amount -> change.consume(); drag += amount }
    }
}

/** A failed refresh, shown above the rows that are still on screen. */
@Composable
internal fun ErrorCard(message: String, onRetry: () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Text(message, color = MaterialTheme.colorScheme.onErrorContainer)
            TextButton(onClick = onRetry) { Text(stringResource(R.string.common_try_again)) }
        }
    }
}

/** Start and end time beside a white card with the subject, how attendance went and the room. */
@Composable
private fun EntryCard(entry: ScheduleEntry, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    // The excused note and any other the app has no icon for.
    val note = entry.attendance?.takeIf { entry.attended == null && it.isNotBlank() }
    Surface(onClick = onClick, shape = RoundedCornerShape(20.dp), color = colors.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(6.dp)) {
            Column(Modifier.width(64.dp).padding(start = 8.dp, top = 14.dp)) {
                Text(entry.startTime, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(entry.endTime, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            }
            Surface(shape = RoundedCornerShape(16.dp), color = colors.surface, modifier = Modifier.weight(1f)) {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(entry.subject, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        EntryStatus(entry)
                    }
                    if (entry.room != null || note != null) {
                        HorizontalDivider(Modifier.padding(vertical = 12.dp), color = colors.outlineVariant)
                    }
                    entry.room?.let {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Outlined.LocationOn, contentDescription = null, tint = colors.primary, modifier = Modifier.size(18.dp))
                            Text(stringResource(R.string.schedule_room, it), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        }
                    }
                    note?.let {
                        Text(it, style = MaterialTheme.typography.labelMedium, color = colors.tertiary, modifier = Modifier.padding(top = 4.dp))
                    }
                }
            }
        }
    }
}

/** An exam tag, or a tick or cross once the teacher has confirmed attendance. */
@Composable
private fun EntryStatus(entry: ScheduleEntry) {
    val colors = MaterialTheme.colorScheme
    if (entry.isExam) {
        Surface(shape = RoundedCornerShape(8.dp), color = colors.errorContainer, modifier = Modifier.padding(start = 8.dp)) {
            Text(
                stringResource(R.string.schedule_exam),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = colors.error,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            )
        }
        return
    }
    val (icon, color) = when (entry.attended) {
        true -> Icons.Filled.Check to PresentGreen
        false -> Icons.Filled.Close to colors.error
        null -> return
    }
    Box(Modifier.padding(start = 8.dp).size(32.dp).clip(CircleShape).background(color), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = entry.attendance, tint = Color.White, modifier = Modifier.size(18.dp))
    }
}

@Composable
internal fun CheckInSheet(
    state: CheckInUiState,
    onSubmit: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val entry = state.entry
    var keyword by rememberSaveable(entry.id) { mutableStateOf("") }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val focusRequester = remember { FocusRequester() }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(entry.subject, style = MaterialTheme.typography.titleLarge)
            Text(
                listOfNotNull(
                    entry.date.format(DateTimeFormatter.ofPattern("EEE d MMM", appLocale())),
                    timeLine(entry),
                    entry.room,
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            entry.attendance?.let {
                Text(it, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.tertiary)
            }
            if (entry.isExam) {
                val context = LocalContext.current
                var noCalendar by remember { mutableStateOf(false) }
                Button(
                    onClick = {
                        try {
                            context.startActivity(context.calendarIntent(entry))
                        } catch (_: ActivityNotFoundException) {
                            noCalendar = true
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.schedule_add_to_calendar))
                }
                if (noCalendar) {
                    Text(stringResource(R.string.schedule_no_calendar_app), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                }
                return@Column
            }
            OutlinedTextField(
                value = keyword,
                onValueChange = { keyword = it },
                label = { Text(stringResource(R.string.schedule_keyword)) },
                singleLine = true,
                enabled = !state.sending,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { onSubmit(keyword) }),
                modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
            )
            if (state.focusKeyword) {
                val keyboard = LocalSoftwareKeyboardController.current
                LaunchedEffect(entry.id) {
                    // Wait until the sheet has finished opening; before that its window has no focus and the keyboard won't show.
                    snapshotFlow { sheetState.isVisible }.first { it }
                    focusRequester.requestFocus()
                    keyboard?.show()
                }
            }
            Text(
                when {
                    state.ip == null -> stringResource(R.string.schedule_ip_looking_up)
                    state.ip.isBlank() -> stringResource(R.string.schedule_ip_unknown)
                    else -> stringResource(R.string.schedule_ip, state.ip)
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(
                onClick = { onSubmit(keyword) },
                enabled = keyword.isNotBlank() && !state.sending,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (state.sending) {
                    LoadingLogo(Modifier.size(18.dp), color = LocalContentColor.current)
                } else {
                    Text(stringResource(R.string.schedule_check_in))
                }
            }
            state.result?.let {
                Text(
                    it.resolve(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (state.succeeded) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

/** The portal's times are Vietnam's, wherever the phone is. */
private val PORTAL_ZONE: ZoneId = ZoneId.of("Asia/Ho_Chi_Minh")

/** Opens the phone's calendar app on a new event for [exam], which the student saves there. */
internal fun Context.calendarIntent(exam: ScheduleEntry): Intent {
    fun at(minutes: Int) = exam.date.atStartOfDay().plusMinutes(minutes.toLong()).atZone(PORTAL_ZONE).toInstant().toEpochMilli()
    val intent = Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
        .putExtra(CalendarContract.Events.TITLE, getString(R.string.schedule_exam_event, exam.subject))
        .putExtra(CalendarContract.Events.EVENT_LOCATION, exam.room)
        .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, at(exam.startMinutes))
    // A missing end time reads as midnight, so the calendar app's default length is left to apply.
    if (exam.endMinutes > exam.startMinutes) intent.putExtra(CalendarContract.EXTRA_EVENT_END_TIME, at(exam.endMinutes))
    return intent
}

@Composable
private fun timeLine(entry: ScheduleEntry): String {
    val detail = when {
        entry.isExam -> entry.examShift
        entry.firstPeriod != null -> stringResource(R.string.schedule_periods, entry.firstPeriod, entry.lastPeriod ?: entry.firstPeriod)
        else -> null
    }
    return listOfNotNull(entry.timeRange, detail).joinToString(" · ")
}

@Composable
private fun weekLabel(start: LocalDate): String {
    val end = start.plusDays(6)
    val format = DateTimeFormatter.ofPattern("d MMM", appLocale())
    return stringResource(R.string.schedule_week, start.format(format), end.format(format), end.year)
}

@Composable
private fun monthLabel(day: LocalDate): String {
    val locale = appLocale()
    return day.format(DateTimeFormatter.ofPattern("LLLL yyyy", locale)).replaceFirstChar { it.titlecase(locale) }
}

private fun weekdayLabel(day: DayOfWeek, locale: Locale) = day.getDisplayName(TextStyle.SHORT, locale).uppercase(locale)
