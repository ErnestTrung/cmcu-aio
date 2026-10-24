package com.ernestnguyen.cmcu.edux.ui.subjects

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ernestnguyen.cmcu.edux.EduxContainer
import com.ernestnguyen.cmcu.edux.data.LessonProgress
import com.ernestnguyen.cmcu.edux.data.net.Subject
import com.ernestnguyen.cmcu.edux.data.net.TutorModel
import com.ernestnguyen.cmcu.edux.data.progress
import com.ernestnguyen.cmcu.ui.common.Loadable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.IOException

/** Loads a list once, keeping the old rows on screen while a refresh runs. */
abstract class ListViewModel<T> : ViewModel() {
    private val _state = MutableStateFlow(Loadable<T>())
    val state: StateFlow<Loadable<T>> = _state

    protected abstract suspend fun fetch(): List<T>

    fun load() {
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            _state.value = try {
                Loadable(fetch(), loading = false)
            } catch (e: IOException) {
                _state.value.copy(loading = false, error = e.message ?: "Couldn't reach EduX")
            }
        }
    }

    /** Loads the first time; after that refreshes behind the current rows, e.g. on returning to the screen. */
    fun refresh() {
        if (_state.value.items.isEmpty()) return load()
        viewModelScope.launch {
            runCatching { fetch() }.onSuccess { items -> _state.update { it.copy(items = items, error = null) } }
        }
    }
}

class SubjectsViewModel(app: EduxContainer) : ListViewModel<Subject>() {
    private val repo = app.repository
    private val hidden = app.hiddenSubjects
    val hiddenIds: StateFlow<Set<String>> = hidden.ids

    fun setHidden(subject: Subject, hidden: Boolean) = this.hidden.setHidden(subject.id, hidden)

    init {
        load()
    }

    override suspend fun fetch() = repo.joinedSubjects()
}

class SubjectViewModel(app: EduxContainer, private val subjectId: String) : ListViewModel<TutorModel>() {
    private val repo = app.repository

    private val _progress = MutableStateFlow<Map<String, LessonProgress>>(emptyMap())

    /** Each tutor's slide progress by tutor id, filled in as their slide lists arrive. */
    val progress: StateFlow<Map<String, LessonProgress>> = _progress

    override suspend fun fetch() = repo.tutors(subjectId).also(::loadProgress)

    /** EduX has no progress per tutor, so it's worked out from each tutor's slide list. */
    private fun loadProgress(tutors: List<TutorModel>) {
        for (tutor in tutors) {
            viewModelScope.launch {
                runCatching { repo.lessons(tutor.id) }
                    .onSuccess { docs -> _progress.update { it + (tutor.id to docs.progress()) } }
            }
        }
    }
}
