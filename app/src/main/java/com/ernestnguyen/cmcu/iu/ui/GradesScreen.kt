@file:OptIn(ExperimentalMaterial3Api::class)

package com.ernestnguyen.cmcu.iu.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ernestnguyen.cmcu.R
import com.ernestnguyen.cmcu.iu.portal.CourseGrade
import com.ernestnguyen.cmcu.iu.portal.GradeSummary
import com.ernestnguyen.cmcu.iu.portal.LatestGrade
import com.ernestnguyen.cmcu.iu.portal.OwedCourse
import com.ernestnguyen.cmcu.iu.portal.Program
import com.ernestnguyen.cmcu.iu.portal.Term
import com.ernestnguyen.cmcu.iu.portal.Transcript
import com.ernestnguyen.cmcu.ui.common.LoadingState
import com.ernestnguyen.cmcu.ui.common.MessageState
import com.ernestnguyen.cmcu.ui.common.UiText
import com.ernestnguyen.cmcu.ui.common.resolve

@Composable
fun GradesScreen(
    viewModel: GradesViewModel,
    onOpenSettings: () -> Unit,
    onSessionExpired: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val course by viewModel.course.collectAsStateWithLifecycle()

    LaunchedEffect(state.sessionExpired) {
        if (state.sessionExpired) onSessionExpired()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(stringResource(R.string.grades_title))
                        state.program?.let {
                            Text(
                                it.name,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                },
                actions = {
                    if (state.programs.size > 1) {
                        ProgramMenu(state.programs, selectedId = state.programId, onSelect = viewModel::selectProgram)
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Filled.Settings, contentDescription = stringResource(R.string.settings_title))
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
            else -> PullToRefreshBox(
                isRefreshing = state.loading,
                onRefresh = viewModel::refresh,
                modifier = Modifier.padding(padding).fillMaxSize(),
            ) {
                TranscriptList(transcript, error = state.error, onRetry = viewModel::refresh, onOpen = viewModel::openCourse)
            }
        }
    }

    course?.let { sheet ->
        ComponentScoresSheet(state = sheet, onDismiss = viewModel::dismissCourse)
    }
}

@Composable
private fun ProgramMenu(programs: List<Program>, selectedId: String?, onSelect: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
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
private fun TranscriptList(
    transcript: Transcript,
    error: UiText?,
    onRetry: () -> Unit,
    onOpen: (CourseGrade) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        error?.let { item { ErrorCard(it.resolve(), onRetry) } }
        transcript.summary?.let { item { SummaryCard(it) } }
        if (transcript.latest.isNotEmpty()) {
            item { SectionTitle(stringResource(R.string.grades_new)) }
            item { LatestCard(transcript.latest) }
        }
        for (term in transcript.terms) {
            item { TermHeader(term) }
            items(term.courses) { course -> CourseCard(course, onClick = { onOpen(course) }) }
        }
        if (transcript.owed.isNotEmpty()) {
            item { SectionTitle(stringResource(R.string.grades_owed)) }
            items(transcript.owed) { OwedCard(it) }
        }
        if (transcript.terms.isEmpty() && transcript.owed.isEmpty() && transcript.latest.isEmpty()) {
            item {
                Text(
                    stringResource(R.string.grades_none),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 24.dp),
                )
            }
        }
    }
}

@Composable
private fun SummaryCard(summary: GradeSummary) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row {
                AverageStat(stringResource(R.string.grades_cumulative_gpa), summary.cumulative4, summary.cumulative10, Modifier.weight(1f))
                AverageStat(stringResource(R.string.grades_average), summary.average4, summary.average10, Modifier.weight(1f))
            }
            val earned = summary.creditsEarned?.let { earned ->
                summary.programCredits?.let { stringResource(R.string.grades_credits_earned_of, earned, it) }
                    ?: stringResource(R.string.grades_credits_earned, earned)
            }
            val credits = listOfNotNull(earned, summary.creditsTaken?.let { stringResource(R.string.grades_credits_taken, it) }).joinToString(" · ")
            if (credits.isNotEmpty()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.2f))
                Text(credits, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
            }
        }
    }
}

@Composable
private fun AverageStat(label: String, scale4: String?, scale10: String?, modifier: Modifier = Modifier) {
    val content = MaterialTheme.colorScheme.onPrimaryContainer
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = content)
        Row(verticalAlignment = Alignment.Bottom) {
            Text(scale4 ?: "—", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold, color = content)
            if (scale4 != null) {
                Text(" / 4", style = MaterialTheme.typography.bodyMedium, color = content, modifier = Modifier.padding(bottom = 4.dp))
            }
        }
        scale10?.let { Text("$it / 10", style = MaterialTheme.typography.bodyMedium, color = content) }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 8.dp),
    )
}

@Composable
private fun LatestCard(latest: List<LatestGrade>) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            latest.forEach { grade ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(grade.name, style = MaterialTheme.typography.bodyLarge)
                        grade.code?.let {
                            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Text(
                        grade.score ?: "—",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = scoreColor(grade.scoreValue),
                        modifier = Modifier.padding(start = 12.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun TermHeader(term: Term) {
    Column(Modifier.padding(top = 8.dp)) {
        Text(
            // The portal writes years as "2025_2026".
            listOf(term.year.replace('_', '–'), stringResource(R.string.grades_semester, term.semester)).filter { it.isNotBlank() }.joinToString(" · "),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val stats = listOfNotNull(
            term.average4?.let { stringResource(R.string.grades_term_average, it) },
            term.average10?.let { "$it / 10" },
            term.credits?.let { stringResource(R.string.grades_credits, it) },
        )
        if (stats.isNotEmpty()) {
            Text(stats.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun CourseCard(course: CourseGrade, onClick: () -> Unit) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(course.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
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
            Column(horizontalAlignment = Alignment.End, modifier = Modifier.padding(start = 12.dp)) {
                Text(
                    course.score10 ?: "—",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = scoreColor(course.scoreValue),
                )
                val converted = listOfNotNull(course.score4, course.letter).joinToString(" · ")
                if (converted.isNotEmpty()) {
                    Text(converted, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun OwedCard(course: OwedCourse) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(course.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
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
            Text(course.name, style = MaterialTheme.typography.titleLarge)
            Text(
                listOfNotNull(course.code, course.score10?.let { "$it / 10" }, course.letter).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val attempts = state.attempts
            when {
                state.error != null -> Text(state.error.resolve(), color = MaterialTheme.colorScheme.error)
                attempts == null -> Box(Modifier.fillMaxWidth().padding(vertical = 16.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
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
