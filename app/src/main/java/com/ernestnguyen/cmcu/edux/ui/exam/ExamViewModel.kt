package com.ernestnguyen.cmcu.edux.ui.exam

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ernestnguyen.cmcu.R
import com.ernestnguyen.cmcu.edux.EduxContainer
import com.ernestnguyen.cmcu.edux.data.exam.ExamAnswer
import com.ernestnguyen.cmcu.edux.data.exam.ExamAttempt
import com.ernestnguyen.cmcu.edux.data.exam.ExamAvailability
import com.ernestnguyen.cmcu.edux.data.exam.ExamCodec
import com.ernestnguyen.cmcu.edux.data.exam.ExamPaper
import com.ernestnguyen.cmcu.edux.data.exam.ExamResult
import com.ernestnguyen.cmcu.edux.data.userMessage
import com.ernestnguyen.cmcu.ui.common.UiText
import com.ernestnguyen.cmcu.ui.common.UserFacingException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.io.File
import java.io.IOException
import java.util.zip.ZipInputStream

sealed interface ExamPhase {
    data object Checking : ExamPhase
    data class Intro(val availability: ExamAvailability, val attempts: List<ExamAttempt>) : ExamPhase
    data object Starting : ExamPhase
    data class Taking(val paper: ExamPaper) : ExamPhase
    data object Grading : ExamPhase

    /** [intro] is where to go back to from a past attempt; a test just handed in has none. */
    data class Done(val result: ExamResult, val intro: Intro? = null) : ExamPhase
}

sealed interface PassageState {
    data object Loading : PassageState
    data class Text(val text: String) : PassageState
    data class Pages(val pages: List<Bitmap>) : PassageState
    data class Unavailable(val reason: UiText) : PassageState
}

data class ExamUiState(
    val phase: ExamPhase = ExamPhase.Checking,
    val answers: Map<String, ExamAnswer> = emptyMap(),
    val secondsLeft: Int? = null,
    val passage: PassageState? = null,
    /** A failure the screen shows once, then clears. */
    val notice: UiText? = null,
) {
    val paper: ExamPaper? get() = (phase as? ExamPhase.Taking)?.paper
    val answeredCount: Int get() = paper?.questions?.count { ExamCodec.isAnswered(it, answers[it.id]) } ?: 0
    val timeUp: Boolean get() = secondsLeft == 0
    /** Like the website: every question answered, unless the clock ran out. */
    val canSubmit: Boolean get() = paper?.let { timeUp || answeredCount == it.questions.size } == true
}

class ExamViewModel(app: EduxContainer, private val modelId: String) : ViewModel() {
    private val repo = app.repository

    private val _state = MutableStateFlow(ExamUiState())
    val state: StateFlow<ExamUiState> = _state

    private var timer: Job? = null
    private var takenPaper: ExamPaper? = null

    init {
        checkAvailability()
    }

    fun checkAvailability() {
        _state.update { it.copy(phase = ExamPhase.Checking) }
        viewModelScope.launch {
            val attempts = async {
                try {
                    repo.examHistory(modelId)
                } catch (e: IOException) {
                    _state.update { it.copy(notice = e.userMessage) }
                    emptyList()
                }
            }
            val intro = ExamPhase.Intro(repo.examAvailability(modelId), attempts.await())
            _state.update { it.copy(phase = intro) }
        }
    }

    fun openAttempt(attempt: ExamAttempt) {
        val intro = _state.value.phase as? ExamPhase.Intro ?: return
        _state.update { it.copy(phase = ExamPhase.Checking) }
        viewModelScope.launch {
            try {
                val result = repo.examResult(attempt.resultId)
                _state.update { it.copy(phase = ExamPhase.Done(result, intro)) }
            } catch (e: IOException) {
                _state.update { it.copy(phase = intro, notice = e.userMessage) }
            }
        }
    }

    fun closeAttempt() {
        val intro = (_state.value.phase as? ExamPhase.Done)?.intro ?: return
        _state.update { it.copy(phase = intro) }
    }

    fun start(context: Context) {
        val intro = _state.value.phase as? ExamPhase.Intro ?: return
        _state.update { it.copy(phase = ExamPhase.Starting) }
        viewModelScope.launch {
            try {
                val paper = repo.startExam(modelId)
                takenPaper = paper
                _state.update { ExamUiState(phase = ExamPhase.Taking(paper)) }
                startTimer(paper.durationMinutes)
                paper.passageViewer?.let { loadPassage(context.applicationContext, paper, it) }
            } catch (e: IOException) {
                _state.update { it.copy(phase = intro, notice = e.userMessage) }
            }
        }
    }

    fun choose(questionId: String, letter: String) = answer(questionId, ExamAnswer.Choice(letter))

    fun write(questionId: String, text: String) {
        val paper = _state.value.paper ?: return
        val old = (_state.value.answers[questionId] as? ExamAnswer.Text)?.value.orEmpty()
        // The teacher turned pasting off; a big jump in one edit is a paste, not typing or a suggestion.
        if (paper.disallowPaste && text.length - old.length > PASTE_THRESHOLD) {
            _state.update { it.copy(notice = UiText(R.string.exam_no_pasting)) }
            return
        }
        answer(questionId, ExamAnswer.Text(text))
    }

    fun mark(questionId: String, statement: Int, value: Boolean) {
        val current = (_state.value.answers[questionId] as? ExamAnswer.Statements)?.values.orEmpty()
        answer(questionId, ExamAnswer.Statements(current + (statement to value)))
    }

    fun submit() {
        val s = _state.value
        val paper = s.paper ?: return
        if (!s.canSubmit) return
        grade(paper, s.answers)
    }

    fun noticeShown() = _state.update { it.copy(notice = null) }

    private fun answer(questionId: String, answer: ExamAnswer) {
        if (_state.value.paper == null || _state.value.timeUp) return
        _state.update { it.copy(answers = it.answers + (questionId to answer)) }
    }

    private fun grade(paper: ExamPaper, answers: Map<String, ExamAnswer>) {
        _state.update { it.copy(phase = ExamPhase.Grading) }
        viewModelScope.launch {
            try {
                val result = repo.submitExam(ExamCodec.submitBody(paper, answers))
                timer?.cancel()
                _state.update { it.copy(phase = ExamPhase.Done(result), secondsLeft = null) }
            } catch (e: IOException) {
                // Back to the paper with the answers intact so the student can try submitting again.
                _state.update { it.copy(phase = ExamPhase.Taking(paper), notice = UiText(R.string.exam_submit_failed, e.userMessage)) }
            }
        }
    }

    private fun startTimer(minutes: Int) {
        val end = SystemClock.elapsedRealtime() + minutes * 60_000L
        timer = viewModelScope.launch {
            while (isActive) {
                val left = ((end - SystemClock.elapsedRealtime() + 999) / 1000).toInt().coerceAtLeast(0)
                _state.update { it.copy(secondsLeft = left) }
                if (left == 0) {
                    // Time's up: hand in whatever is answered, as the website does.
                    val paper = takenPaper ?: break
                    if (_state.value.phase is ExamPhase.Taking) grade(paper, _state.value.answers)
                    break
                }
                delay(1000)
            }
        }
    }

    private suspend fun loadPassage(context: Context, paper: ExamPaper, viewer: String) {
        _state.update { it.copy(passage = PassageState.Loading) }
        val sessionId = (paper.sessionId as? JsonPrimitive)?.contentOrNull
        val passage = try {
            if (sessionId == null) throw UserFacingException(UiText(R.string.exam_no_session))
            val bytes = repo.examPassage(sessionId)
            withContext(Dispatchers.IO) {
                when (viewer) {
                    "pdf" -> PassageState.Pages(renderPdf(context, bytes))
                    "docx" -> PassageState.Text(docxText(bytes))
                    "unsupported" -> PassageState.Unavailable(UiText(R.string.exam_passage_unsupported))
                    else -> PassageState.Text(bytes.toString(Charsets.UTF_8))
                }
            }
        } catch (e: IOException) {
            PassageState.Unavailable(e.userMessage)
        } catch (e: RuntimeException) {
            PassageState.Unavailable(UiText(R.string.exam_passage_failed))
        }
        _state.update { it.copy(passage = passage) }
    }

    private fun renderPdf(context: Context, bytes: ByteArray): List<Bitmap> {
        val file = File(context.cacheDir, "passage.pdf").apply { writeBytes(bytes) }
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            PdfRenderer(fd).use { pdf ->
                (0 until pdf.pageCount).map { i ->
                    pdf.openPage(i).use { page ->
                        val width = 1400
                        val bitmap = Bitmap.createBitmap(width, width * page.height / page.width, Bitmap.Config.ARGB_8888)
                        bitmap.eraseColor(Color.WHITE)
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        bitmap
                    }
                }
            }
        }
    }

    /** Word files: the text of each paragraph in word/document.xml, which is all a reading passage needs. */
    private fun docxText(bytes: ByteArray): String {
        ZipInputStream(bytes.inputStream()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.name != "word/document.xml") continue
                val xml = zip.readBytes().toString(Charsets.UTF_8)
                return xml.split("</w:p>").joinToString("\n\n") { p ->
                    Regex("<w:t[^>]*>([^<]*)</w:t>").findAll(p).joinToString("") { it.groupValues[1] }
                        .replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'").replace("&amp;", "&")
                }.replace(Regex("\n{3,}"), "\n\n").trim()
            }
        }
        throw UserFacingException(UiText(R.string.exam_passage_empty))
    }

    private companion object {
        const val PASTE_THRESHOLD = 12
    }
}
