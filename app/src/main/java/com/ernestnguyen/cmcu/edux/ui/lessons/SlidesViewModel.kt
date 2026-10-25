package com.ernestnguyen.cmcu.edux.ui.lessons

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ernestnguyen.cmcu.edux.EduxContainer
import com.ernestnguyen.cmcu.edux.data.SlideContent
import com.ernestnguyen.cmcu.edux.data.net.LessonDocument
import com.ernestnguyen.cmcu.edux.data.slide.SlideGrade
import com.ernestnguyen.cmcu.edux.data.slide.SlideQuestion
import com.ernestnguyen.cmcu.edux.data.slide.SlideQuestionAudio
import com.ernestnguyen.cmcu.edux.data.userMessage
import com.ernestnguyen.cmcu.ui.common.UiText
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.IOException

sealed interface SlideState {
    data object Loading : SlideState
    data class Loaded(val content: SlideContent) : SlideState
    data class Failed(val reason: UiText) : SlideState
}

/** The per-slide quiz: the question on screen, the student's pick and the server's verdict. */
sealed interface QuestionState {
    data object Loading : QuestionState

    /** The slide has no questions, or the server has none left to give. */
    data object None : QuestionState

    data class Failed(val reason: UiText) : QuestionState

    data class Loaded(
        val question: SlideQuestion,
        /** The letter the student picked, before checking. */
        val picked: String? = null,
        /** Set once the answer was graded. */
        val grade: SlideGrade? = null,
        val audio: SlideQuestionAudio = SlideQuestionAudio(null, emptyMap()),
        val checking: Boolean = false,
        /** A failure from checking or fetching the next question, shown above the choices. */
        val notice: UiText? = null,
    ) : QuestionState {
        val answered: Boolean get() = grade != null
        val correctCount: Int get() = grade?.currentQuestions ?: question.correctCount
        val passCount: Int get() = grade?.passQuestions ?: question.passCount
        val passed: Boolean get() = grade?.isCompleted == true
    }
}

data class SlidesUiState(
    val documents: List<LessonDocument> = emptyList(),
    val loading: Boolean = true,
    val error: UiText? = null,
    val slides: Map<String, SlideState> = emptyMap(),
    val questions: Map<String, QuestionState> = emptyMap(),
)

/** Swipes through one tutor's slides, loading each the first time it comes near the screen. */
class SlidesViewModel(app: EduxContainer, private val modelId: String) : ViewModel() {
    private val repo = app.repository

    private val _state = MutableStateFlow(
        repo.cachedLessons(modelId)?.let { SlidesUiState(documents = it, loading = false) } ?: SlidesUiState(),
    )
    val state: StateFlow<SlidesUiState> = _state

    /** Lesson sessions are per slide and only needed once, so they're kept for the visit. */
    private val sessionIds = HashMap<String, String>()

    init {
        if (_state.value.documents.isEmpty()) loadDocuments()
    }

    fun loadDocuments() {
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            try {
                val docs = repo.lessons(modelId)
                _state.update { it.copy(documents = docs, loading = false) }
            } catch (e: IOException) {
                _state.update { it.copy(loading = false, error = e.userMessage) }
            }
        }
    }

    /** Refreshes slide statuses quietly, e.g. after coming back from the tutor chat. */
    fun refreshStatuses() {
        viewModelScope.launch {
            runCatching { repo.lessons(modelId) }.onSuccess { docs ->
                // Only adopt the new list if the slides are the same, so the pager doesn't jump.
                if (docs.map { it.id } == _state.value.documents.map { it.id }) _state.update { it.copy(documents = docs) }
            }
        }
    }

    /** Makes sure the slide at [index] is loaded, and starts on the next one so swiping feels instant. */
    fun visit(index: Int) {
        val docs = _state.value.documents
        for (i in listOf(index, index + 1, index - 1)) {
            val doc = docs.getOrNull(i) ?: continue
            if (!doc.isVideo) load(doc.id, retry = false)
        }
        docs.getOrNull(index)?.takeIf { it.hasQuestions }?.let { loadQuestion(it.id, retry = false) }
    }

    fun retry(documentId: String) = load(documentId, retry = true)

    fun retryQuestion(documentId: String) = loadQuestion(documentId, retry = true)

    /** Records the student's pick; nothing is sent until they check it. */
    fun pick(documentId: String, letter: String) = updateQuestion(documentId) { q ->
        if (q.answered || q.checking) q else q.copy(picked = letter, notice = null)
    }

    /** Sends the pick for grading, like the website's "Kiểm tra" button. */
    fun check(documentId: String) {
        val q = _state.value.questions[documentId] as? QuestionState.Loaded ?: return
        val letter = q.picked ?: return
        if (q.answered || q.checking) return
        updateQuestion(documentId) { it.copy(checking = true, notice = null) }
        viewModelScope.launch {
            try {
                val grade = repo.gradeSlideQuestion(sessionId(documentId), q.question.id, letter)
                updateQuestion(documentId) { it.copy(checking = false, grade = grade) }
                if (grade.isCompleted) markCompleted(documentId)
            } catch (e: IOException) {
                updateQuestion(documentId) { it.copy(checking = false, notice = e.userMessage) }
            }
        }
    }

    /** Fetches the slide's next question after a right answer, or a fresh one after a wrong one. */
    fun nextQuestion(documentId: String) {
        val q = _state.value.questions[documentId] as? QuestionState.Loaded ?: return
        if (q.checking) return
        updateQuestion(documentId) { it.copy(checking = true, notice = null) }
        viewModelScope.launch {
            try {
                val next = repo.slideQuestion(sessionId(documentId))
                if (next == null) {
                    updateQuestion(documentId, QuestionState.None)
                } else {
                    updateQuestion(documentId, QuestionState.Loaded(next, audio = repo.slideQuestionAudio(documentId, next.id)))
                }
            } catch (e: IOException) {
                updateQuestion(documentId) { it.copy(checking = false, notice = e.userMessage) }
            }
        }
    }

    private suspend fun sessionId(documentId: String): String = sessionIds[documentId]
        ?: repo.lessonSessionId(modelId, documentId).also { sessionIds[documentId] = it }

    private fun loadQuestion(documentId: String, retry: Boolean) {
        val current = _state.value.questions[documentId]
        if (current is QuestionState.Loading || current is QuestionState.Loaded) return
        if (current is QuestionState.Failed && !retry) return
        updateQuestion(documentId, QuestionState.Loading)
        viewModelScope.launch {
            val next = try {
                val question = repo.slideQuestion(sessionId(documentId))
                if (question == null) {
                    QuestionState.None
                } else {
                    QuestionState.Loaded(question, audio = repo.slideQuestionAudio(documentId, question.id))
                }
            } catch (e: IOException) {
                QuestionState.Failed(e.userMessage)
            }
            updateQuestion(documentId, next)
        }
    }

    /** The slide is passed now, so the pager's status and the lessons list should say so. */
    private fun markCompleted(documentId: String) {
        _state.update { s ->
            s.copy(documents = s.documents.map { if (it.id == documentId) it.copy(status = "completed") else it })
        }
    }

    private fun updateQuestion(documentId: String, transform: (QuestionState.Loaded) -> QuestionState) {
        _state.update { s ->
            val current = s.questions[documentId] as? QuestionState.Loaded ?: return@update s
            s.copy(questions = s.questions + (documentId to transform(current)))
        }
    }

    private fun updateQuestion(documentId: String, next: QuestionState) {
        _state.update { it.copy(questions = it.questions + (documentId to next)) }
    }

    private fun load(documentId: String, retry: Boolean) {
        val current = _state.value.slides[documentId]
        if (current is SlideState.Loading || current is SlideState.Loaded) return
        if (current is SlideState.Failed && !retry) return
        _state.update { it.copy(slides = it.slides + (documentId to SlideState.Loading)) }
        viewModelScope.launch {
            val next = try {
                SlideState.Loaded(repo.slide(documentId))
            } catch (e: IOException) {
                SlideState.Failed(e.userMessage)
            }
            _state.update { it.copy(slides = it.slides + (documentId to next)) }
        }
    }
}
