package com.ernestnguyen.cmcu.iu.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ernestnguyen.cmcu.R
import com.ernestnguyen.cmcu.iu.portal.PortalApi
import com.ernestnguyen.cmcu.iu.portal.PortalException
import com.ernestnguyen.cmcu.iu.portal.PublicIp
import com.ernestnguyen.cmcu.iu.portal.ScheduleEntry
import com.ernestnguyen.cmcu.iu.portal.SessionExpiredException
import com.ernestnguyen.cmcu.iu.portal.currentClass
import com.ernestnguyen.cmcu.iu.portal.nextClass
import com.ernestnguyen.cmcu.iu.portal.startOfWeek
import com.ernestnguyen.cmcu.ui.common.UiText
import java.io.IOException
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal val OFFLINE_MESSAGE = UiText(R.string.portal_offline)
internal val REJECTED_MESSAGE = UiText(R.string.portal_rejected_sign_in)

/** The dot under a day: red for an exam, which wins over a class the same day. */
enum class DayMark { Class, Exam }

data class ScheduleUiState(
    val selectedDay: LocalDate,
    /** The selected day's whole month is shown instead of its week. */
    val monthView: Boolean = false,
    /** Everything on the portal for [weeks]. */
    val entries: List<ScheduleEntry> = emptyList(),
    val loading: Boolean = false,
    val error: UiText? = null,
    val sessionExpired: Boolean = false,
    /** One-off message for a snackbar. */
    val notice: UiText? = null,
) {
    val weekStart: LocalDate get() = selectedDay.startOfWeek()
    val weekDays: List<LocalDate> get() = (0L..6L).map { weekStart.plusDays(it) }

    /** Monday of each week on screen: the selected day's, or every one the month touches. */
    val weeks: List<LocalDate>
        get() {
            if (!monthView) return listOf(weekStart)
            val last = selectedDay.withDayOfMonth(selectedDay.lengthOfMonth())
            return generateSequence(selectedDay.withDayOfMonth(1).startOfWeek()) { it.plusWeeks(1) }.takeWhile { it <= last }.toList()
        }

    val marks: Map<LocalDate, DayMark>
        get() = entries.groupBy { it.date }.mapValues { (_, day) -> if (day.any { it.isExam }) DayMark.Exam else DayMark.Class }

    val dayEntries: List<ScheduleEntry> get() = entries.filter { it.date == selectedDay }
}

data class CheckInUiState(
    val entry: ScheduleEntry,
    /** Opened by itself for the class happening now, so the keyword field takes focus straight away. */
    val focusKeyword: Boolean = false,
    /** IP that will be reported; null while it is being looked up, blank if unknown. */
    val ip: String? = null,
    val sending: Boolean = false,
    val result: UiText? = null,
    val succeeded: Boolean = false,
)

class ScheduleViewModel(
    private val api: PortalApi,
    private val fallbackIp: String,
    /** The session comes straight from sign-in rather than from storage. */
    private val freshSignIn: Boolean = false,
    /** Receives the current week whenever it loads, for the home-screen widget. */
    private val onCurrentWeekLoaded: (weekStart: LocalDate, entries: List<ScheduleEntry>) -> Unit = { _, _ -> },
) : ViewModel() {
    private val _state = MutableStateFlow(
        ScheduleUiState(selectedDay = LocalDate.now())
    )
    val state: StateFlow<ScheduleUiState> = _state.asStateFlow()

    private val _checkIn = MutableStateFlow<CheckInUiState?>(null)
    val checkIn: StateFlow<CheckInUiState?> = _checkIn.asStateFlow()

    private val weeks = mutableMapOf<LocalDate, List<ScheduleEntry>>()
    private var loadJob: Job? = null

    /** Class whose check-in already opened by itself; never reopened, so returning to the app keeps a half-typed keyword. */
    private var autoOpenedId: String? = null

    /** The widget asked for check-in before this week's schedule had loaded. */
    private var checkInNowPending = false

    /** The portal has accepted this session at least once. */
    private var sessionAccepted = false

    init {
        load(force = false)
    }

    /** Opens check-in for the class happening now, even if it was dismissed before. Used by the home-screen widget. */
    fun checkInNow() {
        val now = LocalDateTime.now()
        val today = now.toLocalDate()
        val entries = weeks[today.startOfWeek()]
        if (entries == null) {
            // load() calls back here once this week arrives.
            checkInNowPending = true
            moveTo(today)
            // In month view, today's week can be on screen already without having loaded.
            if (loadJob?.isActive != true) load(force = false)
            return
        }
        checkInNowPending = false
        moveTo(today)
        val entry = currentClass(entries, now)
        if (entry == null) {
            val next = nextClass(entries, now)
            val notice = if (next != null) UiText(R.string.schedule_no_class_next, next.subject, next.startTime) else UiText(R.string.schedule_no_class)
            _state.update { it.copy(notice = notice) }
            return
        }
        autoOpenedId = entry.id
        // Keep an open sheet for the same class so a half-typed keyword survives.
        if (_checkIn.value?.entry?.id != entry.id) showCheckIn(entry, focusKeyword = true)
    }

    fun noticeShown() = _state.update { it.copy(notice = null) }

    /** Opens check-in for the class happening now, once per class. Called whenever the app comes to the foreground. */
    fun offerCurrentClass() {
        val now = LocalDateTime.now()
        val today = now.toLocalDate()
        val entries = weeks[today.startOfWeek()]
        if (entries == null) {
            // A new week may have begun while the app was in the background; load() offers again once it arrives.
            if (_state.value.weekStart != today.startOfWeek()) moveTo(today)
            return
        }
        if (_checkIn.value != null) return
        val entry = currentClass(entries, now) ?: return
        if (entry.id == autoOpenedId) return
        autoOpenedId = entry.id
        moveTo(today)
        showCheckIn(entry, focusKeyword = true)
    }

    fun previous() = _state.value.let { moveTo(if (it.monthView) it.selectedDay.minusMonths(1) else it.selectedDay.minusWeeks(1)) }

    fun next() = _state.value.let { moveTo(if (it.monthView) it.selectedDay.plusMonths(1) else it.selectedDay.plusWeeks(1)) }

    fun goToToday() = moveTo(LocalDate.now())

    fun selectDay(day: LocalDate) = moveTo(day)

    fun toggleMonthView() {
        _state.update { it.copy(monthView = !it.monthView) }
        load(force = false)
    }

    fun refresh() = load(force = true)

    fun openCheckIn(entry: ScheduleEntry) = showCheckIn(entry, focusKeyword = false)

    private fun showCheckIn(entry: ScheduleEntry, focusKeyword: Boolean) {
        _checkIn.value = CheckInUiState(entry, focusKeyword = focusKeyword)
        if (entry.isExam) return
        viewModelScope.launch {
            val ip = PublicIp.lookup() ?: fallbackIp
            _checkIn.update { current ->
                if (current?.entry?.id == entry.id && current.ip == null) current.copy(ip = ip) else current
            }
        }
    }

    fun dismissCheckIn() {
        _checkIn.value = null
    }

    fun submitCheckIn(keyword: String) {
        val current = _checkIn.value ?: return
        if (current.sending || current.entry.isExam || keyword.isBlank()) return
        _checkIn.value = current.copy(sending = true, result = null)
        viewModelScope.launch {
            val ip = current.ip ?: PublicIp.lookup() ?: fallbackIp
            val outcome = try {
                val message = api.checkIn(current.entry, keyword.trim(), ip)
                sessionAccepted = true
                current.copy(ip = ip, sending = false, result = message, succeeded = true)
            } catch (e: SessionExpiredException) {
                unauthorized()?.let { current.copy(ip = ip, sending = false, result = it, succeeded = false) }
            } catch (e: PortalException) {
                current.copy(ip = ip, sending = false, result = e.text, succeeded = false)
            } catch (e: IOException) {
                current.copy(ip = ip, sending = false, result = OFFLINE_MESSAGE, succeeded = false)
            }
            _checkIn.update { if (it?.entry?.id == current.entry.id) outcome else it }
            if (outcome?.succeeded == true) load(force = true)
        }
    }

    /**
     * Handles a 401. A session straight from sign-in that was never accepted has not expired, and
     * signing in again would only fetch another one the portal turns down, so that is reported
     * instead: returns the message to show, or null after flagging the session as expired.
     */
    private fun unauthorized(): UiText? {
        if (freshSignIn && !sessionAccepted) return REJECTED_MESSAGE
        _state.update { it.copy(loading = false, sessionExpired = true) }
        return null
    }

    private fun moveTo(day: LocalDate) {
        val before = _state.value.weeks
        _state.update { it.copy(selectedDay = day) }
        if (_state.value.weeks != before) load(force = false)
    }

    /** Loads every week on screen in one call, unless they are all cached already. */
    private fun load(force: Boolean) {
        val shown = _state.value.weeks
        val cached = shown.mapNotNull { weeks[it] }.flatten()
        loadJob?.cancel()
        if (!force && shown.all { it in weeks }) {
            _state.update { it.copy(entries = cached, loading = false, error = null) }
            return
        }
        _state.update { it.copy(entries = cached, loading = true, error = null) }
        loadJob = viewModelScope.launch {
            try {
                val entries = api.weekSchedule(shown.first(), shown.last().plusDays(6))
                sessionAccepted = true
                val byWeek = entries.groupBy { it.date.startOfWeek() }
                shown.forEach { weeks[it] = byWeek[it].orEmpty() }
                _state.update { if (it.weeks == shown) it.copy(entries = entries, loading = false) else it }
                val thisWeek = LocalDate.now().startOfWeek()
                if (thisWeek in shown) {
                    onCurrentWeekLoaded(thisWeek, weeks.getValue(thisWeek))
                    if (checkInNowPending) checkInNow() else offerCurrentClass()
                }
            } catch (e: SessionExpiredException) {
                val message = unauthorized()
                if (message != null) _state.update { it.copy(loading = false, error = message) }
            } catch (e: PortalException) {
                _state.update { if (it.weeks == shown) it.copy(loading = false, error = e.text) else it }
            } catch (e: IOException) {
                _state.update { if (it.weeks == shown) it.copy(loading = false, error = OFFLINE_MESSAGE) else it }
            }
        }
    }
}
