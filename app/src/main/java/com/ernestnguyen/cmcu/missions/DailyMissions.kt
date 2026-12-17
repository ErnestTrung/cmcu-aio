package com.ernestnguyen.cmcu.missions

import android.content.Context
import android.util.Log
import androidx.core.content.edit
import com.ernestnguyen.cmcu.AppContainer
import com.ernestnguyen.cmcu.edux.data.Session as EduxSession
import com.ernestnguyen.cmcu.edux.data.exam.ExamAttempt
import com.ernestnguyen.cmcu.elearning.data.ElearningSession
import com.ernestnguyen.cmcu.elearning.data.ItemStatus
import com.ernestnguyen.cmcu.elearning.data.itemStatus
import com.ernestnguyen.cmcu.elearning.data.lock
import com.ernestnguyen.cmcu.iu.portal.startOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

private const val TAG = "DailyMissions"

/** The most slides a day asks for. */
private const val SLIDE_GOAL = 20

/**
 * Ids as first seen today. None of the sites say when a slide or item was finished, so only
 * what was still to do when first seen counts once it's done.
 */
@Serializable
data class Tracker(val seen: Set<String> = emptySet(), val open: Set<String> = emptySet(), val finished: Set<String> = emptySet()) {
    /** [now] is each id and whether it's done. */
    fun update(now: Map<String, Boolean>): Tracker {
        val open = open + now.filter { (id, done) -> id !in seen && !done }.keys
        return Tracker(seen + now.keys, open, finished + now.filter { (id, done) -> done && id in open }.keys)
    }
}

/** What one look at the sites found: null where a site couldn't be checked. A signed-out site has nothing to give. */
data class MissionCheck(
    /** Slide id to passed, for the graded slides of the shown EduX subjects. */
    val slides: Map<String, Boolean>?,
    /** A shown lesson with a test has none handed in yet. */
    val untested: Boolean?,
    val testedToday: Boolean?,
    val classesToday: Boolean?,
    /** Graded E-Learning item to done. */
    val items: Map<String, Boolean>?,
    /** An E-Learning item is left that can be done now. */
    val itemsOpen: Boolean?,
)

/**
 * One day's missions. Each is settled on the first check of its site that day and kept; null until
 * then. A [slideGoal] of 0, or [test] or [elearning] false, means that mission isn't given today.
 */
@Serializable
data class MissionDay(
    val date: String,
    val opened: Boolean = false,
    val slideGoal: Int? = null,
    val test: Boolean? = null,
    val testDone: Boolean = false,
    val elearning: Boolean? = null,
    val slides: Tracker = Tracker(),
    val items: Tracker = Tracker(),
) {
    val slidesDone: Int get() = slides.finished.size
    val elearningDone: Boolean get() = items.finished.isNotEmpty()
    val undecided: Boolean get() = slideGoal == null || test == null || elearning == null

    /** Missions given today and not done yet. */
    val left: Int
        get() = listOf(!opened, (slideGoal ?: 0) > slidesDone, test == true && !testDone, elearning == true && !elearningDone).count { it }

    val isComplete: Boolean get() = !undecided && left == 0

    fun after(check: MissionCheck): MissionDay = copy(
        slideGoal = slideGoal ?: check.slides?.let { slides -> minOf(SLIDE_GOAL, slides.count { !it.value }) },
        // Only on days without classes, and only while some lesson's test hasn't been tried.
        test = test ?: when (check.classesToday) {
            null -> null
            true -> false
            false -> check.untested
        },
        testDone = testDone || check.testedToday == true,
        elearning = elearning ?: check.itemsOpen,
        slides = check.slides?.let(slides::update) ?: slides,
        items = check.items?.let(items::update) ?: items,
    )
}

/** Days in a row with every mission done, the last of them on [last]. */
@Serializable
data class Streak(val days: Int = 0, val last: String? = null) {
    /** Counts [today] in, once. */
    fun extend(today: LocalDate): Streak = when (last) {
        today.toString() -> this
        today.minusDays(1).toString() -> Streak(days + 1, today.toString())
        else -> Streak(1, today.toString())
    }

    /** Still going while yesterday or today is done. */
    fun current(today: LocalDate): Int = if (last == today.toString() || last == today.minusDays(1).toString()) days else 0
}

data class MissionsState(val day: MissionDay, val streak: Int, val checking: Boolean = false)

/**
 * Today's missions and the streak, kept on this device. Opening the app is always a mission; the
 * rest come from the shown subjects on EduX and E-Learning, and the IU schedule.
 */
class DailyMissions(context: Context, private val app: AppContainer) {
    private val prefs = context.getSharedPreferences("missions", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    // The reminder job checks too.
    private val mutex = Mutex()

    private val _state = MutableStateFlow(stateFor(LocalDate.now()))
    val state: StateFlow<MissionsState> = _state

    /** Opening the app: that mission's done, and a day whose missions aren't all settled gets checked. */
    suspend fun open() {
        val today = LocalDate.now()
        val undecided = mutex.withLock {
            val day = day(today).copy(opened = true)
            save(today, day)
            _state.value = stateFor(today)
            day.undecided
        }
        if (undecided) check()
    }

    /** Asks the sites how today's missions are going. */
    suspend fun check() = mutex.withLock {
        val today = LocalDate.now()
        _state.value = stateFor(today, checking = true)
        try {
            save(today, day(today).after(look(today)))
        } finally {
            _state.value = stateFor(today)
        }
    }

    /** Today's missions as last saved, for when [state] may still be on a day that's over. */
    fun current(): MissionsState = stateFor(LocalDate.now())

    fun clear() {
        prefs.edit { clear() }
        _state.value = stateFor(LocalDate.now())
    }

    private fun day(today: LocalDate): MissionDay =
        prefs.getString(KEY_DAY, null)?.let { runCatching { json.decodeFromString<MissionDay>(it) }.getOrNull() }
            ?.takeIf { it.date == today.toString() } ?: MissionDay(today.toString())

    private fun streak(): Streak =
        prefs.getString(KEY_STREAK, null)?.let { runCatching { json.decodeFromString<Streak>(it) }.getOrNull() } ?: Streak()

    private fun stateFor(today: LocalDate, checking: Boolean = false) = MissionsState(day(today), streak().current(today), checking)

    private fun save(today: LocalDate, day: MissionDay) = prefs.edit {
        putString(KEY_DAY, json.encodeToString(day))
        if (day.isComplete) putString(KEY_STREAK, json.encodeToString(streak().extend(today)))
    }

    private suspend fun look(today: LocalDate): MissionCheck = coroutineScope {
        val hidden = app.hiddenSubjects.ids.value
        val zone = ZoneId.systemDefault()
        val edux = async {
            when (app.edux.session.state.value) {
                EduxSession.State.Checking -> null
                EduxSession.State.SignedOut -> EduxFound(emptyMap(), emptyList())
                is EduxSession.State.SignedIn -> attempt("EduX") { edux(hidden) }
            }
        }
        val elearning = async {
            when (app.elearning.session.state.value) {
                ElearningSession.State.SignedOut -> ItemsFound(emptyMap(), open = false)
                is ElearningSession.State.SignedIn -> attempt("E-Learning") { elearning(hidden, zone) }
            }
        }
        val classes = async {
            // Without the schedule there's no telling, so it counts as a class day: the test mission is for free days.
            if (app.iuSessions.session.value == null) {
                true
            } else {
                (app.scheduleCache.load(today.startOfWeek()) ?: attempt("the schedule") { app.portal.weekSchedule(today, today) })
                    ?.any { it.date == today }
            }
        }
        val found = edux.await()
        val items = elearning.await()
        MissionCheck(
            slides = found?.slides,
            untested = found?.tests?.any { it.isEmpty() },
            testedToday = found?.tests?.flatten()?.any { it.completedAt?.atZone(zone)?.toLocalDate() == today },
            classesToday = classes.await(),
            items = items?.done,
            itemsOpen = items?.open,
        )
    }

    private class EduxFound(val slides: Map<String, Boolean>, val tests: List<List<ExamAttempt>>)

    private suspend fun edux(hidden: Set<String>): EduxFound = coroutineScope {
        val repo = app.edux.repository
        val tutors = repo.joinedSubjects().filterNot { it.id in hidden }
            .map { async { repo.tutors(it.id) } }.awaitAll().flatten().distinctBy { it.id }
        val slides = tutors.map { async { repo.lessons(it.id) } }
        val tests = tutors.filter { it.hasExam }.map { async { repo.examHistory(it.id) } }
        EduxFound(slides.awaitAll().flatten().filter { it.hasQuestions }.associate { it.id to it.isCompleted }, tests.awaitAll())
    }

    private class ItemsFound(val done: Map<String, Boolean>, val open: Boolean)

    private suspend fun elearning(hidden: Set<String>, zone: ZoneId): ItemsFound = coroutineScope {
        val repo = app.elearning.repository
        val email = app.elearning.session.user?.email
        val now = Instant.now()
        val courses = repo.courses().filterNot { "elearning:${it.id}" in hidden }.map { async { repo.course(it.code) } }.awaitAll()
        val done = mutableMapOf<String, Boolean>()
        var open = false
        for (course in courses.filterNot { it.isLocked }) {
            for (section in course.sections.filter { it.isPublished }) {
                val items = section.lessons.filter { it.isPublished }.flatMap { it.items }.filter { it.isPublished && it.hasGrading }
                for (item in items) {
                    val status = itemStatus(section, item, email, now, zone)
                    val finished = status == ItemStatus.Completed || status is ItemStatus.Scored || status == ItemStatus.ScoreHidden ||
                        status == ItemStatus.Grading
                    done["${course.id}:${item.itemId}"] = finished
                    val toDo = status == ItemStatus.NotStarted || status is ItemStatus.InProgress || status is ItemStatus.NotSubmitted
                    if (toDo && course.lock(section, item, email, now, zone) == null) open = true
                }
            }
        }
        ItemsFound(done, open)
    }

    /** Runs [block], logging rather than throwing: a site that's offline or changed leaves its mission unsettled for the next check. */
    private suspend fun <T> attempt(site: String, block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "Couldn't check $site", e)
        null
    }

    private companion object {
        const val KEY_DAY = "day"
        const val KEY_STREAK = "streak"
    }
}
