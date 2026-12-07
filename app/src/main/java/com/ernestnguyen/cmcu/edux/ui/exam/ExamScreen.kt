package com.ernestnguyen.cmcu.edux.ui.exam

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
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
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ernestnguyen.cmcu.R
import com.ernestnguyen.cmcu.edux.EduxContainer
import com.ernestnguyen.cmcu.edux.data.exam.ExamAnswer
import com.ernestnguyen.cmcu.edux.data.exam.ExamAttempt
import com.ernestnguyen.cmcu.edux.data.exam.ExamQuestion
import com.ernestnguyen.cmcu.edux.data.exam.ExamResult
import com.ernestnguyen.cmcu.edux.data.exam.Prompt
import com.ernestnguyen.cmcu.edux.ui.ExamRoute
import com.ernestnguyen.cmcu.edux.ui.common.AudioButton
import com.ernestnguyen.cmcu.ui.common.Centered
import com.ernestnguyen.cmcu.ui.common.LoadingLogo
import com.ernestnguyen.cmcu.ui.common.LoadingState
import com.ernestnguyen.cmcu.edux.ui.common.Markdown
import com.ernestnguyen.cmcu.lms.data.dateTimeLabel
import com.ernestnguyen.cmcu.ui.common.MessageState
import com.ernestnguyen.cmcu.ui.common.appLocale
import com.ernestnguyen.cmcu.ui.common.resolve
import java.time.Instant
import java.time.ZoneId

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExamScreen(app: EduxContainer, route: ExamRoute, onBack: () -> Unit) {
    val vm = viewModel { ExamViewModel(app, route.modelId) }
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    var confirmLeave by remember { mutableStateOf(false) }
    val inProgress = state.phase is ExamPhase.Taking || state.phase is ExamPhase.Grading

    LaunchedEffect(state.notice) {
        state.notice?.let {
            snackbar.showSnackbar(it.resolve(context))
            vm.noticeShown()
        }
    }
    val viewingAttempt = (state.phase as? ExamPhase.Done)?.intro != null
    val goBack = {
        when {
            inProgress -> confirmLeave = true
            viewingAttempt -> vm.closeAttempt()
            else -> onBack()
        }
    }
    BackHandler(enabled = inProgress || viewingAttempt, onBack = goBack)
    if (confirmLeave) {
        AlertDialog(
            onDismissRequest = { confirmLeave = false },
            title = { Text(stringResource(R.string.exam_leave_title)) },
            text = { Text(stringResource(R.string.exam_leave_message)) },
            confirmButton = { TextButton(onClick = { confirmLeave = false; onBack() }) { Text(stringResource(R.string.exam_leave)) } },
            dismissButton = { TextButton(onClick = { confirmLeave = false }) { Text(stringResource(R.string.exam_keep_going)) } },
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
                            Text(stringResource(R.string.exam_answered, state.answeredCount, paper.questions.size), style = MaterialTheme.typography.labelMedium)
                        }
                    } else {
                        Text(route.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                },
                navigationIcon = {
                    IconButton(onClick = goBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back))
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        val modifier = Modifier.padding(padding)
        when (val phase = state.phase) {
            ExamPhase.Checking -> LoadingState(modifier)
            ExamPhase.Starting -> Busy(stringResource(R.string.exam_generating), modifier)
            ExamPhase.Grading -> Busy(stringResource(R.string.exam_grading), modifier)
            is ExamPhase.Intro -> Intro(route.name, phase, modifier, onStart = { vm.start(it) }, onOpenAttempt = vm::openAttempt)
            is ExamPhase.Taking -> Taking(state, vm, modifier)
            is ExamPhase.Done -> ResultView(phase.result, modifier, onDone = onBack)
        }
    }
}

@Composable
private fun Busy(message: String, modifier: Modifier) {
    Centered(modifier) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            LoadingLogo()
            Text(message)
        }
    }
}

@Composable
private fun Intro(name: String, intro: ExamPhase.Intro, modifier: Modifier, onStart: (Context) -> Unit, onOpenAttempt: (ExamAttempt) -> Unit) {
    val context = LocalContext.current
    val availability = intro.availability
    var confirm by remember { mutableStateOf(false) }
    val canStart = availability.available && availability.attemptsLeft > 0
    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(R.string.lessons_test), style = MaterialTheme.typography.headlineSmall)
        Text(name, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        availability.message?.let { Text(it) }
        availability.deadline?.let { Text(stringResource(R.string.exam_deadline, it), style = MaterialTheme.typography.bodyMedium) }
        Text(pluralStringResource(R.plurals.exam_attempts_left, availability.attemptsLeft, availability.attemptsLeft))
        Spacer(Modifier.height(8.dp))
        Button(onClick = { confirm = true }, enabled = canStart, modifier = Modifier.fillMaxWidth()) {
            Text(
                when {
                    !availability.available -> stringResource(R.string.exam_not_available)
                    availability.attemptsLeft == 0 -> stringResource(R.string.exam_no_attempts)
                    else -> stringResource(R.string.exam_start_test)
                },
            )
        }
        if (intro.attempts.isNotEmpty()) {
            Text(stringResource(R.string.exam_past_attempts), Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleMedium)
            for (attempt in intro.attempts) AttemptCard(attempt, onClick = { onOpenAttempt(attempt) })
        }
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text(stringResource(R.string.exam_start_title)) },
            text = {
                Text(
                    pluralStringResource(R.plurals.exam_start_message, availability.attemptsLeft, availability.attemptsLeft),
                )
            },
            confirmButton = { TextButton(onClick = { confirm = false; onStart(context) }) { Text(stringResource(R.string.exam_start)) } },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.exam_not_yet)) } },
        )
    }
}

@Composable
private fun AttemptCard(attempt: ExamAttempt, onClick: () -> Unit) {
    val locale = appLocale()
    val date = attempt.completedAt?.let { dateTimeLabel(it, Instant.now(), ZoneId.systemDefault(), locale).resolve() }
    ElevatedCard(onClick) {
        ListItem(
            colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            headlineContent = { Text(date?.replaceFirstChar { it.titlecase(locale) } ?: "—") },
            supportingContent = attempt.durationSeconds?.let { { Text(stringResource(R.string.exam_took, clock(it.toInt()))) } },
            trailingContent = { Text("${score(attempt.score)} / ${score(attempt.maxScore)}", style = MaterialTheme.typography.titleMedium) },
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
                Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text(stringResource(R.string.exam_questions)) })
                Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text(stringResource(R.string.exam_passage)) })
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
                Text(if (state.canSubmit) stringResource(R.string.exam_submit) else pluralStringResource(R.plurals.exam_left, left, left))
            }
        }
    }
}

@Composable
private fun QuestionCard(number: Int, q: ExamQuestion, answer: ExamAnswer?, enabled: Boolean, vm: ExamViewModel) {
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                stringResource(R.string.exam_question_heading, number, stringResource(typeLabel(q))),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            PromptView(q.prompt, stringResource(R.string.slides_listen_question))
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
                                AudioButton(audio, stringResource(R.string.slides_listen))
                            } else {
                                Markdown(text, Modifier.weight(1f), selectable = false)
                            }
                        }
                    }
                }
                is ExamQuestion.FillBlank -> OutlinedTextField(
                    value = (answer as? ExamAnswer.Text)?.value.orEmpty(),
                    onValueChange = { vm.write(q.id, it) },
                    enabled = enabled,
                    singleLine = true,
                    placeholder = { Text(stringResource(R.string.exam_your_answer)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                is ExamQuestion.Essay -> OutlinedTextField(
                    value = (answer as? ExamAnswer.Text)?.value.orEmpty(),
                    onValueChange = { vm.write(q.id, it) },
                    enabled = enabled,
                    minLines = 5,
                    placeholder = { Text(stringResource(R.string.exam_write_answer)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                is ExamQuestion.TrueFalse -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    val marks = (answer as? ExamAnswer.Statements)?.values.orEmpty()
                    q.statements.forEachIndexed { i, statement ->
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row {
                                Text("${i + 1}.", Modifier.padding(end = 8.dp), fontWeight = FontWeight.SemiBold)
                                PromptView(statement, stringResource(R.string.slides_listen), Modifier.weight(1f))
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
        is PassageState.Unavailable -> MessageState(passage.reason.resolve(), modifier)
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
                    Text(stringResource(R.string.exam_your_score), style = MaterialTheme.typography.labelLarge)
                    Text("${score(result.totalScore)} / ${score(result.maxScore)}", style = MaterialTheme.typography.displaySmall)
                    result.durationSeconds?.let { Text(stringResource(R.string.exam_took, clock(it.toInt())), style = MaterialTheme.typography.bodyMedium) }
                }
            }
        }
        result.overall?.let { item { Markdown(it, Modifier.fillMaxWidth()) } }
        bullets(R.string.exam_strengths, result.strengths)
        bullets(R.string.exam_gaps, result.gaps)
        bullets(R.string.exam_recommendations, result.recommendations)
        if (result.details.isNotEmpty()) item { Text(stringResource(R.string.exam_by_question), style = MaterialTheme.typography.titleMedium) }
        itemsIndexed(result.details) { i, d ->
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            if (d.correct) Icons.Filled.CheckCircle else Icons.Filled.Cancel,
                            contentDescription = stringResource(if (d.correct) R.string.exam_right else R.string.exam_wrong),
                            tint = if (d.correct) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                        )
                        Text(stringResource(R.string.exam_question, i + 1), Modifier.padding(start = 8.dp).weight(1f), style = MaterialTheme.typography.labelLarge)
                        Text("${score(d.score)} / ${score(d.maxScore)}", style = MaterialTheme.typography.labelLarge)
                    }
                    Markdown(d.question, Modifier.fillMaxWidth())
                    Labeled(stringResource(R.string.exam_your_answer), d.yourAnswer)
                    if (!d.correct) Labeled(stringResource(R.string.slides_correct_answer), d.correctAnswer)
                    d.feedback?.let { Markdown(it, Modifier.fillMaxWidth()) }
                    d.explanation?.takeIf { it != d.feedback }?.let { Markdown(it, Modifier.fillMaxWidth()) }
                }
            }
        }
        item {
            Button(onClick = onDone, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) { Text(stringResource(R.string.exam_back_to_lesson)) }
        }
    }
}

private fun LazyListScope.bullets(@StringRes title: Int, lines: List<String>) {
    if (lines.isEmpty()) return
    item {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(title), style = MaterialTheme.typography.titleSmall)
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

@StringRes
private fun typeLabel(q: ExamQuestion) = when (q) {
    is ExamQuestion.MultipleChoice -> R.string.exam_type_choice
    is ExamQuestion.FillBlank -> R.string.exam_type_blank
    is ExamQuestion.Essay -> R.string.exam_type_essay
    is ExamQuestion.TrueFalse -> R.string.exam_type_true_false
}

private fun clock(seconds: Int?): String {
    if (seconds == null) return "--:--"
    return "%d:%02d".format(seconds / 60, seconds % 60)
}

private fun score(value: Double) = if (value % 1.0 == 0.0) value.toInt().toString() else "%.2f".format(value).trimEnd('0')
