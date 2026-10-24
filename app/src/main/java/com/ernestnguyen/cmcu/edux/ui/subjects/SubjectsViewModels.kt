package com.ernestnguyen.cmcu.edux.ui.subjects

import androidx.lifecycle.viewModelScope
import com.ernestnguyen.cmcu.edux.EduxContainer
import com.ernestnguyen.cmcu.edux.data.LessonProgress
import com.ernestnguyen.cmcu.edux.data.net.Subject
import com.ernestnguyen.cmcu.edux.data.net.TutorModel
import com.ernestnguyen.cmcu.edux.data.progress
import com.ernestnguyen.cmcu.ui.common.ListViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class SubjectsViewModel(app: EduxContainer) : ListViewModel<Subject>("EduX") {
    private val repo = app.repository
    private val hidden = app.hiddenSubjects
    val hiddenIds: StateFlow<Set<String>> = hidden.ids

    fun setHidden(subject: Subject, hidden: Boolean) = this.hidden.setHidden(subject.id, hidden)

    init {
        load()
    }

    override suspend fun fetch() = repo.joinedSubjects()
}

class SubjectViewModel(app: EduxContainer, private val subjectId: String) : ListViewModel<TutorModel>("EduX") {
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
