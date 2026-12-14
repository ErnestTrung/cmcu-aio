@file:OptIn(ExperimentalMaterial3Api::class)

package com.ernestnguyen.cmcu.iu.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ernestnguyen.cmcu.R
import com.ernestnguyen.cmcu.courses.subjectName
import com.ernestnguyen.cmcu.iu.portal.Component
import com.ernestnguyen.cmcu.iu.portal.CourseGrade
import com.ernestnguyen.cmcu.iu.portal.Goal
import com.ernestnguyen.cmcu.iu.portal.GradeSummary
import com.ernestnguyen.cmcu.iu.portal.OwedCourse
import com.ernestnguyen.cmcu.iu.portal.Program
import com.ernestnguyen.cmcu.iu.portal.RegisteredClass
import com.ernestnguyen.cmcu.iu.portal.Term
import com.ernestnguyen.cmcu.iu.portal.Transcript
import com.ernestnguyen.cmcu.ui.common.LoadingLogo
import com.ernestnguyen.cmcu.ui.common.LoadingState
import com.ernestnguyen.cmcu.ui.common.MessageState
import com.ernestnguyen.cmcu.ui.common.RefreshBox
import com.ernestnguyen.cmcu.ui.common.SectionTitle
import com.ernestnguyen.cmcu.ui.common.TabHeader
import com.ernestnguyen.cmcu.ui.common.UiText
import com.ernestnguyen.cmcu.ui.common.appLocale
import com.ernestnguyen.cmcu.ui.common.resolve
import kotlin.math.roundToInt

@Composable
fun GradesScreen(
    viewModel: GradesViewModel,
    onOpenSettings: () -> Unit,
    onSessionExpired: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val course by viewModel.course.collectAsStateWithLifecycle()
    val classScores by viewModel.classScores.collectAsStateWithLifecycle()

    LaunchedEffect(state.sessionExpired) {
        if (state.sessionExpired) onSessionExpired()
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        topBar = {
            TabHeader(
                title = stringResource(R.string.grades_title),
                subtitle = state.program?.name,
                actions = {
                    if (state.programs.size > 1) {
                        ProgramMenu(state.programs, selectedId = state.programId, onSelect = viewModel::selectProgram)
                    }
                    FilledTonalIconButton(onClick = onOpenSettings) {
                        Icon(Icons.Outlined.Settings, contentDescription = stringResource(R.string.settings_title))
                    }
                },
            )
        },
    ) { padding ->
        val transcript = state.transcript
        when {
            transcript == null && state.loading -> LoadingState(Modifier.padding(padding))
            transcript == null -> MessageState(
                state.error?.resolve() ?: stringResource(R.string.grades_none),
                Modifier.padding(padding),
                onRetry = viewModel::refresh,
            )
            else -> RefreshBox(
                isRefreshing = state.loading,
                onRefresh = viewModel::refresh,
                modifier = Modifier.padding(padding).fillMaxSize(),
            ) {
                GradesList(
                    state = state,
                    transcript = transcript,
                    onRetry = viewModel::refresh,
                    onSelectTerm = viewModel::selectTerm,
                    onOpenCourse = viewModel::openCourse,
                    onOpenClass = viewModel::openClass,
                )
            }
        }
    }

    course?.let { sheet ->
        ComponentScoresSheet(state = sheet, onDismiss = viewModel::dismissCourse)
    }
    classScores?.let { sheet ->
        ClassScoresSheet(state = sheet, onGoal = viewModel::setGoal, onDismiss = viewModel::dismissClass)
    }
}

@Composable
private fun ProgramMenu(programs: List<Program>, selectedId: String?, onSelect: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        FilledTonalIconButton(onClick = { open = true }) {
            Icon(Icons.Filled.SwapHoriz, contentDescription = stringResource(R.string.grades_change_program))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            programs.forEach { program ->
                DropdownMenuItem(
                    text = { Text(program.name) },
                    onClick = {
                        open = false
                        onSelect(program.id)
                    },
                    leadingIcon = if (program.id == selectedId) {
                        { Icon(Icons.Filled.Check, contentDescription = stringResource(R.string.grades_selected)) }
                    } else {
                        null
                    },
                )
            }
        }
    }
}

@Composable
private fun GradesList(
    state: GradesUiState,
    transcript: Transcript,
    onRetry: () -> Unit,
    onSelectTerm: (String) -> Unit,
    onOpenCourse: (CourseGrade) -> Unit,
    onOpenClass: (RegisteredClass) -> Unit,
) {
    val term = state.term
    val unfinished = state.unfinished
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        state.error?.let { item { ErrorCard(it.resolve(), onRetry) } }
        transcript.summary?.let { item { SummaryCard(it) } }
        state.selectedTerm?.let { selected ->
            item { TermHeader(state.termKeys, selected, term, onSelect = onSelectTerm) }
        }
        items(unfinished, key = { it.classId }) { registered -> ClassCard(registered, onClick = { onOpenClass(registered) }) }
        items(term?.courses.orEmpty(), key = { it.id }) { course -> CourseCard(course, onClick = { onOpenCourse(course) }) }
        if (unfinished.isEmpty() && term?.courses.isNullOrEmpty()) {
            item {
                Text(
                    stringResource(R.string.grades_none),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 24.dp),
                )
            }
        }
        if (transcript.owed.isNotEmpty()) {
            item { SectionTitle(stringResource(R.string.grades_owed), Modifier.padding(top = 8.dp)) }
            items(transcript.owed) { OwedCard(it) }
        }
    }
}

@Composable
private fun SummaryCard(summary: GradeSummary) {
    val colors = MaterialTheme.colorScheme
    val muted = colors.onPrimary.copy(alpha = 0.8f)
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = colors.primary, contentColor = colors.onPrimary),
    ) {
        Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    stringResource(R.string.grades_cumulative_gpa).uppercase(appLocale()),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp,
                    color = muted,
                )
                Row {
                    Text(summary.cumulative4 ?: "—", style = MaterialTheme.typography.displayMedium, fontWeight = FontWeight.ExtraBold, modifier = Modifier.alignByBaseline())
                    if (summary.cumulative4 != null) {
                        Text(" / 4", style = MaterialTheme.typography.titleMedium, color = muted, modifier = Modifier.alignByBaseline())
                    }
                }
                summary.cumulative10?.let { Text("$it / 10", style = MaterialTheme.typography.bodyMedium, color = muted) }
            }
            summary.creditsEarned?.let { earned ->
                val text = summary.programCredits?.let { stringResource(R.string.grades_credits_earned_of, earned, it) }
                    ?: stringResource(R.string.grades_credits_earned, earned)
                val total = summary.programCredits?.toFloatOrNull()?.takeIf { it > 0 }
                val progress = total?.let { earned.toFloatOrNull()?.div(it)?.coerceIn(0f, 1f) }
                Column(Modifier.weight(1f).padding(start = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            buildAnnotatedString {
                                append(text)
                                val at = text.indexOf(earned)
                                if (at >= 0) addStyle(SpanStyle(fontWeight = FontWeight.Bold, color = colors.onPrimary), at, at + earned.length)
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = muted,
                            modifier = Modifier.weight(1f),
                        )
                        progress?.let {
                            Text("${(it * 100).roundToInt()}%", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 8.dp))
                        }
                    }
                    progress?.let {
                        LinearProgressIndicator(
                            progress = { it },
                            modifier = Modifier.fillMaxWidth().height(8.dp),
                            color = colors.onPrimary,
                            trackColor = colors.onPrimary.copy(alpha = 0.3f),
                            strokeCap = StrokeCap.Round,
                            gapSize = 0.dp,
                            drawStopIndicator = {},
                        )
                    }
                }
            }
        }
    }
}

/** A score on a tint of its band's colour, all the same width so a column of them lines up. */
@Composable
private fun ScorePill(score: String?, value: Double?, modifier: Modifier = Modifier) {
    val color = scoreColor(value)
    Surface(modifier, shape = RoundedCornerShape(10.dp), color = color.copy(alpha = 0.14f)) {
        Text(
            score ?: "—",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = color,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(min = 64.dp).padding(horizontal = 12.dp, vertical = 4.dp),
        )
    }
}

/** The selected term's name, which opens the list of terms, and its averages if it has any. */
@Composable
private fun TermHeader(keys: List<String>, selected: String, term: Term?, onSelect: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Column(Modifier.padding(top = 8.dp)) {
        Box {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClickLabel = stringResource(R.string.grades_change_term)) { open = true },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(termLabel(selected), style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp), fontWeight = FontWeight.Bold)
                Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                keys.forEach { key ->
                    DropdownMenuItem(
                        text = { Text(termLabel(key)) },
                        onClick = {
                            open = false
                            onSelect(key)
                        },
                        leadingIcon = if (key == selected) {
                            { Icon(Icons.Filled.Check, contentDescription = stringResource(R.string.grades_selected)) }
                        } else {
                            null
                        },
                    )
                }
            }
        }
        val stats = listOfNotNull(
            term?.average4?.let { stringResource(R.string.grades_term_average, it) },
            term?.average10?.let { "$it / 10" },
            term?.credits?.let { stringResource(R.string.grades_credits, it) },
        )
        if (stats.isNotEmpty()) {
            Text(stats.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** "2025_2026_1" as "2025–2026 · Semester 1". */
@Composable
private fun termLabel(key: String): String {
    val year = key.substringBeforeLast('_', "")
    val semester = key.substringAfterLast('_')
    return listOf(year.replace('_', '–'), stringResource(R.string.grades_semester, semester)).filter { it.isNotBlank() }.joinToString(" · ")
}

@Composable
private fun CourseCard(course: CourseGrade, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(subjectName(course.name), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    listOfNotNull(
                        course.code,
                        course.credits?.let { stringResource(R.string.grades_credits, it) },
                        attemptLabel(course.studyAttempt, course.examAttempt),
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                listOfNotNull(course.assessment, course.note).forEach {
                    Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.tertiary)
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(start = 12.dp)) {
                ScorePill(course.score10, course.scoreValue)
                val converted = listOfNotNull(course.score4, course.letter).joinToString(" · ")
                if (converted.isNotEmpty()) {
                    Text(converted, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/** A class with no final grade yet. */
@Composable
private fun ClassCard(registered: RegisteredClass, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(subjectName(registered.name), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    listOfNotNull(registered.code, registered.credits?.let { stringResource(R.string.grades_credits, it) }).joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            ScorePill(null, null, Modifier.padding(start = 12.dp))
        }
    }
}

@Composable
private fun OwedCard(course: OwedCourse) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(subjectName(course.name), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(
                listOfNotNull(course.code, course.credits?.let { stringResource(R.string.grades_credits, it) }, course.classSection).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val result = listOfNotNull(
                course.score?.let { stringResource(R.string.grades_score, it) },
                course.assessment,
                attemptLabel(course.studyAttempt, course.examAttempt),
                course.time,
            ).joinToString(" · ")
            if (result.isNotEmpty()) {
                Text(result, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
internal fun ComponentScoresSheet(state: ComponentScoresUiState, onDismiss: () -> Unit) {
    val course = state.course
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(subjectName(course.name), style = MaterialTheme.typography.titleLarge)
            Text(
                listOfNotNull(course.code, course.score10?.let { "$it / 10" }, course.letter).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val attempts = state.attempts
            when {
                state.error != null -> Text(state.error.resolve(), color = MaterialTheme.colorScheme.error)
                attempts == null -> Box(Modifier.fillMaxWidth().padding(vertical = 16.dp), contentAlignment = Alignment.Center) {
                    LoadingLogo()
                }
                attempts.isEmpty() -> Text(
                    stringResource(R.string.grades_no_component_scores),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                else -> attempts.forEach { attempt ->
                    if (attempts.size > 1) {
                        Text(
                            stringResource(R.string.grades_attempt_heading, attempt.studyAttempt ?: "1", attempt.examAttempt ?: "1"),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    attempt.scores.forEach { score ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(score.name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                            Text(
                                score.score ?: "—",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = scoreColor(score.score?.toDoubleOrNull()),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ClassScoresSheet(state: ClassScoresUiState, onGoal: (Goal) -> Unit, onDismiss: () -> Unit) {
    val registered = state.registeredClass
    val colors = MaterialTheme.colorScheme
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(subjectName(registered.name), style = MaterialTheme.typography.titleLarge)
            Text(
                listOfNotNull(registered.code, registered.credits?.let { stringResource(R.string.grades_credits, it) }).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
            )
            val projection = state.projection
            when {
                state.error != null -> Text(state.error.resolve(), color = colors.error)
                projection == null -> Box(Modifier.fillMaxWidth().padding(vertical = 16.dp), contentAlignment = Alignment.Center) {
                    LoadingLogo()
                }
                else -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.grades_final_so_far), style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
                            Text(
                                projection.average?.toString() ?: "—",
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Bold,
                                color = scoreColor(projection.average),
                            )
                        }
                        GoalMenu(state.goal, onGoal)
                    }
                    if (!projection.reachable) {
                        Text(stringResource(R.string.grades_out_of_reach), style = MaterialTheme.typography.bodyMedium, color = colors.error)
                    }
                    HorizontalDivider(color = colors.outlineVariant)
                    val need = projection.need?.takeIf { projection.reachable }
                    projection.parts.forEach { (component, score) ->
                        PartRow(stringResource(component.label), "${component.weight}%") {
                            when {
                                score != null -> PartScore(score)
                                need != null -> Text(
                                    stringResource(R.string.grades_need, need.toString()),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colors.tertiary,
                                )
                                else -> PartScore(null)
                            }
                        }
                    }
                    projection.extras.forEach { PartRow(it.name, weight = null) { PartScore(it.score) } }
                }
            }
        }
    }
}

@Composable
private fun PartRow(label: String, weight: String?, value: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        weight?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp))
        }
        Box(Modifier.widthIn(min = 72.dp), contentAlignment = Alignment.CenterEnd) { value() }
    }
}

@Composable
private fun PartScore(score: String?) {
    Text(score ?: "—", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = scoreColor(score?.toDoubleOrNull()))
}

@Composable
private fun GoalMenu(goal: Goal, onSelect: (Goal) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Column(horizontalAlignment = Alignment.End) {
        Text(stringResource(R.string.grades_goal), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Box {
            FilledTonalButton(onClick = { open = true }, contentPadding = PaddingValues(start = 16.dp, end = 8.dp)) {
                Text(goalLabel(goal), fontWeight = FontWeight.Bold)
                Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                Goal.entries.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(goalLabel(option)) },
                        onClick = {
                            open = false
                            onSelect(option)
                        },
                        leadingIcon = if (option == goal) {
                            { Icon(Icons.Filled.Check, contentDescription = stringResource(R.string.grades_selected)) }
                        } else {
                            null
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun goalLabel(goal: Goal): String = goal.letter ?: stringResource(R.string.grades_goal_pass)

private val Component.label: Int
    get() = when (this) {
        Component.Attendance -> R.string.grades_part_attendance
        Component.SelfStudy -> R.string.grades_part_self_study
        Component.Assignments -> R.string.grades_part_assignments
        Component.Midterm -> R.string.grades_part_midterm
        Component.FinalExam -> R.string.grades_part_final_exam
    }

/** Shown only for a retake or resit. */
@Composable
private fun attemptLabel(study: String?, exam: String?): String? {
    val retaken = (study?.toIntOrNull() ?: 1) > 1 || (exam?.toIntOrNull() ?: 1) > 1
    return if (retaken) stringResource(R.string.grades_attempt, study ?: "1", exam ?: "1") else null
}

/** The grades page's bands (genHtml_DiemMoi): red, orange, plain, blue from 7, green from 8.5. */
@Composable
private fun scoreColor(score: Double?): Color {
    val colors = MaterialTheme.colorScheme
    val dark = isSystemInDarkTheme()
    return when {
        score == null -> colors.onSurface
        score >= 8.5 -> if (dark) Color(0xFF81C995) else Color(0xFF2E7D32)
        score >= 7 -> colors.primary
        score >= 5 -> colors.onSurface
        score >= 3 -> if (dark) Color(0xFFFFB86B) else Color(0xFFB25E00)
        else -> colors.error
    }
}
