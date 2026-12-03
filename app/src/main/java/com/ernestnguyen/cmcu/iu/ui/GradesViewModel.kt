package com.ernestnguyen.cmcu.iu.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ernestnguyen.cmcu.R
import com.ernestnguyen.cmcu.iu.portal.ComponentAttempt
import com.ernestnguyen.cmcu.iu.portal.ComponentScore
import com.ernestnguyen.cmcu.iu.portal.CourseGoals
import com.ernestnguyen.cmcu.iu.portal.CourseGrade
import com.ernestnguyen.cmcu.iu.portal.Goal
import com.ernestnguyen.cmcu.iu.portal.Period
import com.ernestnguyen.cmcu.iu.portal.PortalApi
import com.ernestnguyen.cmcu.iu.portal.PortalException
import com.ernestnguyen.cmcu.iu.portal.Program
import com.ernestnguyen.cmcu.iu.portal.Projection
import com.ernestnguyen.cmcu.iu.portal.RegisteredClass
import com.ernestnguyen.cmcu.iu.portal.SessionExpiredException
import com.ernestnguyen.cmcu.iu.portal.Term
import com.ernestnguyen.cmcu.iu.portal.Transcript
import com.ernestnguyen.cmcu.iu.portal.project
import com.ernestnguyen.cmcu.ui.common.UiText
import java.io.IOException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class GradesUiState(
    val programs: List<Program> = emptyList(),
    val programId: String? = null,
    val transcript: Transcript? = null,
    val periods: List<Period> = emptyList(),
    /** Registered classes by [Period.id], for the rounds loaded so far. */
    val registered: Map<String, List<RegisteredClass>> = emptyMap(),
    /** The picked term, as [Period.termKey]; null for the latest. */
    val termKey: String? = null,
    val loading: Boolean = true,
    val error: UiText? = null,
    val sessionExpired: Boolean = false,
) {
    val program: Program? get() = programs.firstOrNull { it.id == programId }

    /** Every term with grades or registrations, newest first. */
    val termKeys: List<String>
        get() = (transcript?.terms.orEmpty().map { it.key } + periods.map { it.termKey }).distinct().sortedDescending()

    val selectedTerm: String? get() = termKey ?: termKeys.firstOrNull()

    /** The selected term in the transcript: its finished courses and averages. */
    val term: Term? get() = transcript?.terms?.firstOrNull { it.key == selectedTerm }

    /** The selected term's registered classes that have no final grade yet. */
    val unfinished: List<RegisteredClass>
        get() {
            val finished = term?.courses.orEmpty().mapNotNull { it.code }.toSet()
            return periods.filter { it.termKey == selectedTerm }
                .flatMap { registered[it.id].orEmpty() }
                .distinctBy { it.classId }
                .filter { it.code !in finished }
        }
}

data class ComponentScoresUiState(
    val course: CourseGrade,
    /** Null while loading. */
    val attempts: List<ComponentAttempt>? = null,
    val error: UiText? = null,
)

/** The sheet of an unfinished class. */
data class ClassScoresUiState(
    val registeredClass: RegisteredClass,
    val goal: Goal,
    /** Null while loading. */
    val scores: List<ComponentScore>? = null,
    val error: UiText? = null,
) {
    val projection: Projection? get() = scores?.let { project(it, goal) }
}

class GradesViewModel(
    private val api: PortalApi,
    private val goals: CourseGoals,
    /** The session comes straight from sign-in rather than from storage. */
    private val freshSignIn: Boolean = false,
) : ViewModel() {
    private val _state = MutableStateFlow(GradesUiState())
    val state: StateFlow<GradesUiState> = _state.asStateFlow()

    private val _course = MutableStateFlow<ComponentScoresUiState?>(null)
    val course: StateFlow<ComponentScoresUiState?> = _course.asStateFlow()

    private val _classScores = MutableStateFlow<ClassScoresUiState?>(null)
    val classScores: StateFlow<ClassScoresUiState?> = _classScores.asStateFlow()

    private val componentScores = mutableMapOf<String, List<ComponentAttempt>>()
    private val processScores = mutableMapOf<String, List<ComponentScore>>()
    private var loadJob: Job? = null

    /** The portal has accepted this session at least once. */
    private var sessionAccepted = false

    init {
        load()
    }

    fun refresh() {
        // Scores of unfinished classes and their registrations change; final ones don't.
        processScores.clear()
        load(reload = true)
    }

    fun selectProgram(id: String) {
        if (id == _state.value.programId) return
        _state.update { it.copy(programId = id, transcript = null) }
        load()
    }

    fun selectTerm(key: String) {
        if (key == _state.value.selectedTerm) return
        _state.update { it.copy(termKey = key) }
        // A load under way picks up the new term when it gets to the registrations.
        if (loadJob?.isActive != true) launchLoad { loadRegistrations(reload = false) }
    }

    fun openCourse(course: CourseGrade) {
        val programId = _state.value.programId ?: return
        _course.value = ComponentScoresUiState(course, attempts = componentScores[course.id])
        if (course.id in componentScores) return
        viewModelScope.launch {
            val outcome = try {
                val attempts = api.componentScores(programId, course.id)
                sessionAccepted = true
                componentScores[course.id] = attempts
                ComponentScoresUiState(course, attempts = attempts)
            } catch (e: SessionExpiredException) {
                unauthorized()?.let { ComponentScoresUiState(course, error = it) }
            } catch (e: PortalException) {
                ComponentScoresUiState(course, error = e.text)
            } catch (e: IOException) {
                ComponentScoresUiState(course, error = OFFLINE_MESSAGE)
            }
            _course.update { if (it?.course?.id == course.id) outcome else it }
        }
    }

    fun dismissCourse() {
        _course.value = null
    }

    fun openClass(registeredClass: RegisteredClass) {
        val id = registeredClass.classId
        _classScores.value = ClassScoresUiState(registeredClass, goals.get(id), scores = processScores[id])
        if (id in processScores) return
        viewModelScope.launch {
            val error = try {
                processScores[id] = api.processScores(id)
                sessionAccepted = true
                null
            } catch (e: SessionExpiredException) {
                unauthorized() ?: run {
                    dismissClass()
                    return@launch
                }
            } catch (e: PortalException) {
                e.text
            } catch (e: IOException) {
                OFFLINE_MESSAGE
            }
            // Copied over rather than replaced, so a goal picked while loading stays.
            _classScores.update { if (it?.registeredClass?.classId == id) it.copy(scores = processScores[id], error = error) else it }
        }
    }

    fun setGoal(goal: Goal) {
        val current = _classScores.value ?: return
        goals.set(current.registeredClass.classId, goal)
        _classScores.value = current.copy(goal = goal)
    }

    fun dismissClass() {
        _classScores.value = null
    }

    /** Same rule as [ScheduleViewModel]: a session straight from sign-in that was never accepted hasn't expired. */
    private fun unauthorized(): UiText? {
        if (freshSignIn && !sessionAccepted) return REJECTED_MESSAGE
        _state.update { it.copy(loading = false, sessionExpired = true) }
        return null
    }

    /** [reload] fetches the registrations again instead of keeping those already loaded. */
    private fun load(reload: Boolean = false) = launchLoad {
        var current = _state.value
        if (current.programs.isEmpty()) {
            val page = api.gradesPage()
            sessionAccepted = true
            _state.update {
                it.copy(
                    programs = page.programs,
                    programId = it.programId ?: page.programs.firstOrNull()?.id,
                    periods = page.periods,
                    registered = page.initialPeriodId?.let { id -> mapOf(id to page.initialRegistration) }.orEmpty(),
                )
            }
            current = _state.value
        }
        val programId = current.programId
        if (programId == null) {
            _state.update { it.copy(error = UiText(R.string.grades_no_program)) }
            return@launchLoad
        }
        val transcript = api.transcript(programId)
        sessionAccepted = true
        _state.update { if (it.programId == programId) it.copy(transcript = transcript) else it }
        loadRegistrations(reload)
    }

    /** Fetches the selected term's rounds that aren't loaded; [reload] also drops what was. */
    private suspend fun loadRegistrations(reload: Boolean) {
        val loaded = if (reload) mutableMapOf() else _state.value.registered.toMutableMap()
        // Looks the term up again after each call, in case another was picked meanwhile.
        while (true) {
            val state = _state.value
            val period = state.periods.firstOrNull { it.termKey == state.selectedTerm && it.id !in loaded } ?: break
            loaded[period.id] = api.registration(period.id)
            sessionAccepted = true
        }
        _state.update { it.copy(registered = loaded) }
    }

    private fun launchLoad(block: suspend () -> Unit) {
        loadJob?.cancel()
        _state.update { it.copy(loading = true, error = null) }
        loadJob = viewModelScope.launch {
            try {
                block()
                _state.update { it.copy(loading = false) }
            } catch (e: SessionExpiredException) {
                val message = unauthorized()
                if (message != null) _state.update { it.copy(loading = false, error = message) }
            } catch (e: PortalException) {
                _state.update { it.copy(loading = false, error = e.text) }
            } catch (e: IOException) {
                _state.update { it.copy(loading = false, error = OFFLINE_MESSAGE) }
            }
        }
    }
}
