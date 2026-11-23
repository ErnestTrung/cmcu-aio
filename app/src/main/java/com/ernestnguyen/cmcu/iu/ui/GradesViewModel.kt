package com.ernestnguyen.cmcu.iu.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ernestnguyen.cmcu.R
import com.ernestnguyen.cmcu.iu.portal.ComponentAttempt
import com.ernestnguyen.cmcu.iu.portal.CourseGrade
import com.ernestnguyen.cmcu.iu.portal.PortalApi
import com.ernestnguyen.cmcu.iu.portal.PortalException
import com.ernestnguyen.cmcu.iu.portal.Program
import com.ernestnguyen.cmcu.iu.portal.SessionExpiredException
import com.ernestnguyen.cmcu.iu.portal.Transcript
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
    val loading: Boolean = true,
    val error: UiText? = null,
    val sessionExpired: Boolean = false,
) {
    val program: Program? get() = programs.firstOrNull { it.id == programId }
}

data class ComponentScoresUiState(
    val course: CourseGrade,
    /** Null while loading. */
    val attempts: List<ComponentAttempt>? = null,
    val error: UiText? = null,
)

class GradesViewModel(
    private val api: PortalApi,
    /** The session comes straight from sign-in rather than from storage. */
    private val freshSignIn: Boolean = false,
) : ViewModel() {
    private val _state = MutableStateFlow(GradesUiState())
    val state: StateFlow<GradesUiState> = _state.asStateFlow()

    private val _course = MutableStateFlow<ComponentScoresUiState?>(null)
    val course: StateFlow<ComponentScoresUiState?> = _course.asStateFlow()

    private val componentScores = mutableMapOf<String, List<ComponentAttempt>>()
    private var loadJob: Job? = null

    /** The portal has accepted this session at least once. */
    private var sessionAccepted = false

    init {
        load()
    }

    fun refresh() = load()

    fun selectProgram(id: String) {
        if (id == _state.value.programId) return
        _state.update { it.copy(programId = id, transcript = null) }
        load()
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

    /** Same rule as [ScheduleViewModel]: a session straight from sign-in that was never accepted hasn't expired. */
    private fun unauthorized(): UiText? {
        if (freshSignIn && !sessionAccepted) return REJECTED_MESSAGE
        _state.update { it.copy(loading = false, sessionExpired = true) }
        return null
    }

    private fun load() {
        loadJob?.cancel()
        _state.update { it.copy(loading = true, error = null) }
        loadJob = viewModelScope.launch {
            try {
                var current = _state.value
                if (current.programs.isEmpty()) {
                    val programs = api.programs()
                    sessionAccepted = true
                    _state.update { it.copy(programs = programs, programId = it.programId ?: programs.firstOrNull()?.id) }
                    current = _state.value
                }
                val programId = current.programId
                if (programId == null) {
                    _state.update { it.copy(loading = false, error = UiText(R.string.grades_no_program)) }
                    return@launch
                }
                val transcript = api.transcript(programId)
                sessionAccepted = true
                _state.update { if (it.programId == programId) it.copy(transcript = transcript, loading = false) else it }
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
