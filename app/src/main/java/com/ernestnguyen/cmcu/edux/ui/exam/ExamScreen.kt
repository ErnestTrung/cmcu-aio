package com.ernestnguyen.cmcu.edux.ui.exam

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ernestnguyen.cmcu.edux.EduxContainer
import com.ernestnguyen.cmcu.edux.data.exam.ExamAnswer
import com.ernestnguyen.cmcu.edux.data.exam.ExamAvailability
import com.ernestnguyen.cmcu.edux.data.exam.ExamQuestion
import com.ernestnguyen.cmcu.edux.data.exam.ExamResult
import com.ernestnguyen.cmcu.edux.data.exam.Prompt
import com.ernestnguyen.cmcu.edux.ui.ExamRoute
import com.ernestnguyen.cmcu.edux.ui.common.AudioButton
import com.ernestnguyen.cmcu.ui.common.Centered
import com.ernestnguyen.cmcu.ui.common.LoadingState
import com.ernestnguyen.cmcu.edux.ui.common.Markdown
import com.ernestnguyen.cmcu.ui.common.MessageState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExamScreen(app: EduxContainer, route: ExamRoute, onBack: () -> Unit) {
    val vm = viewModel { ExamViewModel(app, route.modelId) }
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var confirmLeave by remember { mutableStateOf(false) }
    val inProgress = state.phase is ExamPhase.Taking || state.phase is ExamPhase.Grading

    LaunchedEffect(state.notice) {
        state.notice?.let {
            snackbar.showSnackbar(it)
            vm.noticeShown()
        }
    }
    BackHandler(enabled = inProgress) { confirmLeave = true }
    if (confirmLeave) {
        AlertDialog(
            onDismissRequest = { confirmLeave = false },
            title = { Text("Leave the test?") },
            text = { Text("Your answers are only kept on this screen, so leaving loses them. Nothing is submitted, so it doesn't use an attempt.") },
            confirmButton = { TextButton(onClick = { confirmLeave = false; onBack() }) { Text("Leave") } },
            dismissButton = { TextButton(onClick = { confirmLeave = false }) { Text("Keep going") } },
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    val paper = state.paper
                    if (paper != null) {
                        Column {
                            Text(clock(state.secondsLeft), color = if ((state.secondsLeft ?: 61) < 60) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
                            Text("${state.answeredCount} of ${paper.questions.size} answered", style = MaterialTheme.typography.labelMedium)
                        }
                    } else {
                        Text(route.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                },
                navigationIcon = {
                    IconButton(onClick = { if (inProgress) confirmLeave = true else onBack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        val modifier = Modifier.padding(padding)
        when (val phase = state.phase) {
            ExamPhase.Checking -> LoadingState(modifier)
            ExamPhase.Starting -> Busy("Generating your test…", modifier)
            ExamPhase.Grading -> Busy("Grading… essays can take a minute", modifier)
            is ExamPhase.Intro -> Intro(route.name, phase.availability, modifier, onStart = { vm.start(it) })
            is ExamPhase.Taking -> Taking(state, vm, modifier)
            is ExamPhase.Done -> ResultView(phase.result, modifier, onDone = onBack)
        }
    }
}

@Composable
private fun Busy(message: String, modifier: Modifier) {
    Centered(modifier) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            CircularProgressIndicator()
            Text(message)
        }
    }
}

@Composable
private fun Intro(name: String, availability: ExamAvailability, modifier: Modifier, onStart: (Context) -> Unit) {
    val context = LocalContext.current
    var confirm by remember { mutableStateOf(false) }
    val canStart = availability.available && availability.attemptsLeft > 0
    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Lesson test", style = MaterialTheme.typography.headlineSmall)
        Text(name, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        availability.message?.let { Text(it) }
        availability.deadline?.let { Text("Deadline: $it", style = MaterialTheme.typography.bodyMedium) }
        Text("Attempts used: ${availability.attemptsUsed} of ${ExamAvailability.MAX_ATTEMPTS}")
        Text(
            "A new paper is generated when you start and the timer begins straight away. " +
                "Answer every question to submit; if time runs out, what you've answered is handed in. " +
                "Only submitting uses an attempt.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        Button(onClick = { confirm = true }, enabled = canStart, modifier = Modifier.fillMaxWidth()) {
            Text(
                when {
                    !availability.available -> "Not available"
                    availability.attemptsLeft == 0 -> "No attempts left"
                    else -> "Start test"
                },
            )
        }
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Start the test now?") },
            text = {
                Text(
                    "The timer starts immediately. Submitting, including the automatic submit when time runs out, " +
                        "uses one of your ${availability.attemptsLeft} remaining attempts.",
                )
            },
            confirmButton = { TextButton(onClick = { confirm = false; onStart(context) }) { Text("Start") } },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Not yet") } },
        )
    }
}

@Composable
private fun Taking(state: ExamUiState, vm: ExamViewModel, modifier: Modifier) {
    val paper = state.paper ?: return
    var tab by rememberSaveable { mutableIntStateOf(0) }
    Column(modifier.fillMaxSize()) {
        if (state.passage != null) {
            PrimaryTabRow(selectedTabIndex = tab) {
                Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Questions") })
                Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Reading passage") })
            }
        }
        if (tab == 1 && state.passage != null) {
            Passage(state.passage, Modifier.weight(1f))
            return@Column
        }
        LazyColumn(
            Modifier.weight(1f),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            itemsIndexed(paper.questions, key = { _, q -> q.id }) { i, q ->
                QuestionCard(i + 1, q, state.answers[q.id], enabled = !state.timeUp, vm)
            }
        }
        Surface(tonalElevation = 2.dp) {
            val left = paper.questions.size - state.answeredCount
            Button(
                onClick = vm::submit,
                enabled = state.canSubmit,
                modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Text(if (state.canSubmit) "Submit" else "$left left to answer")
            }
        }
    }
}

@Composable
private fun QuestionCard(number: Int, q: ExamQuestion, answer: ExamAnswer?, enabled: Boolean, vm: ExamViewModel) {
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                "Question $number · ${typeLabel(q)}",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            PromptView(q.prompt, "Listen to the question")
            when (q) {
                is ExamQuestion.MultipleChoice -> Column {
                    val chosen = (answer as? ExamAnswer.Choice)?.letter
                    for ((letter, text) in q.options) {
                        Row(
                            Modifier.fillMaxWidth()
                                .selectable(selected = chosen == letter, enabled = enabled) { vm.choose(q.id, letter) }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = chosen == letter, onClick = null, enabled = enabled)
                            Text("$letter.", Modifier.padding(horizontal = 8.dp), fontWeight = FontWeight.SemiBold)
                            val audio = q.optionAudio[letter]
                            if (q.hideOptionText && audio != null) {
                                AudioButton(audio, "Listen")
                            } else {
                                Markdown(text, Modifier.weight(1f))
                            }
                        }
                    }
                }
                is ExamQuestion.FillBlank -> OutlinedTextField(
                    value = (answer as? ExamAnswer.Text)?.value.orEmpty(),
                    onValueChange = { vm.write(q.id, it) },
                    enabled = enabled,
                    singleLine = true,
                    placeholder = { Text("Your answer") },
                    modifier = Modifier.fillMaxWidth(),
                )
                is ExamQuestion.Essay -> OutlinedTextField(
                    value = (answer as? ExamAnswer.Text)?.value.orEmpty(),
                    onValueChange = { vm.write(q.id, it) },
                    enabled = enabled,
                    minLines = 5,
                    placeholder = { Text("Write your answer") },
                    modifier = Modifier.fillMaxWidth(),
                )
                is ExamQuestion.TrueFalse -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    val marks = (answer as? ExamAnswer.Statements)?.values.orEmpty()
                    q.statements.forEachIndexed { i, statement ->
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row {
                                Text("${i + 1}.", Modifier.padding(end = 8.dp), fontWeight = FontWeight.SemiBold)
                                PromptView(statement, "Listen", Modifier.weight(1f))
                            }
                            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                                listOf(true to "Đúng", false to "Sai").forEachIndexed { j, (value, label) ->
                                    SegmentedButton(
                                        selected = marks[i] == value,
                                        onClick = { vm.mark(q.id, i, value) },
                                        enabled = enabled,
                                        shape = SegmentedButtonDefaults.itemShape(j, 2),
                                    ) { Text(label) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Question or statement text, or only a play button for listening questions that hide it. */
@Composable
private fun PromptView(prompt: Prompt, listenLabel: String, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!(prompt.hideText && prompt.audioUrl != null)) Markdown(prompt.text, Modifier.fillMaxWidth())
        prompt.audioUrl?.let { AudioButton(it, listenLabel) }
    }
}

@Composable
private fun Passage(passage: PassageState, modifier: Modifier) {
    when (passage) {
        PassageState.Loading -> LoadingState(modifier)
        is PassageState.Unavailable -> MessageState(passage.reason, modifier)
        is PassageState.Text -> Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
            Text(passage.text, style = MaterialTheme.typography.bodyLarge)
        }
        is PassageState.Pages -> LazyColumn(modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(passage.pages) { page ->
                Image(page.asImageBitmap(), contentDescription = null, contentScale = ContentScale.FillWidth, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun ResultView(result: ExamResult, modifier: Modifier, onDone: () -> Unit) {
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(20.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Your score", style = MaterialTheme.typography.labelLarge)
                    Text("${score(result.totalScore)} / ${score(result.maxScore)}", style = MaterialTheme.typography.displaySmall)
                    result.durationSeconds?.let { Text("Took ${clock(it.toInt())}", style = MaterialTheme.typography.bodyMedium) }
                }
            }
        }
        result.overall?.let { item { Markdown(it, Modifier.fillMaxWidth()) } }
        bullets("What you've mastered", result.strengths)
        bullets("What to review", result.gaps)
        bullets("Recommendations", result.recommendations)
        if (result.details.isNotEmpty()) item { Text("Question by question", style = MaterialTheme.typography.titleMedium) }
        itemsIndexed(result.details) { i, d ->
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            if (d.correct) Icons.Filled.CheckCircle else Icons.Filled.Cancel,
                            contentDescription = if (d.correct) "Right" else "Wrong",
                            tint = if (d.correct) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                        )
                        Text("Question ${i + 1}", Modifier.padding(start = 8.dp).weight(1f), style = MaterialTheme.typography.labelLarge)
                        Text("${score(d.score)} / ${score(d.maxScore)}", style = MaterialTheme.typography.labelLarge)
                    }
                    Markdown(d.question, Modifier.fillMaxWidth())
                    Labeled("Your answer", d.yourAnswer)
                    if (!d.correct) Labeled("Correct answer", d.correctAnswer)
                    d.feedback?.let { Markdown(it, Modifier.fillMaxWidth()) }
                    d.explanation?.takeIf { it != d.feedback }?.let { Markdown(it, Modifier.fillMaxWidth()) }
                }
            }
        }
        item {
            Button(onClick = onDone, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) { Text("Back to the lesson") }
        }
    }
}

private fun LazyListScope.bullets(title: String, lines: List<String>) {
    if (lines.isEmpty()) return
    item {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            for (line in lines) Text("• $line")
        }
    }
}

@Composable
private fun Labeled(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value)
    }
}

private fun typeLabel(q: ExamQuestion) = when (q) {
    is ExamQuestion.MultipleChoice -> "Multiple choice"
    is ExamQuestion.FillBlank -> "Fill in the blank"
    is ExamQuestion.Essay -> "Essay"
    is ExamQuestion.TrueFalse -> "True or false"
}

private fun clock(seconds: Int?): String {
    if (seconds == null) return "--:--"
    return "%d:%02d".format(seconds / 60, seconds % 60)
}

private fun score(value: Double) = if (value % 1.0 == 0.0) value.toInt().toString() else "%.2f".format(value).trimEnd('0')
