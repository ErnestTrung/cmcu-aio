package com.ernestnguyen.cmcu.edux.ui.tutors

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewModelScope
import com.ernestnguyen.cmcu.R
import com.ernestnguyen.cmcu.edux.EduxContainer
import com.ernestnguyen.cmcu.edux.data.LessonProgress
import com.ernestnguyen.cmcu.edux.data.net.TutorModel
import com.ernestnguyen.cmcu.edux.data.progress
import com.ernestnguyen.cmcu.edux.ui.lessons.TestGreen
import com.ernestnguyen.cmcu.edux.ui.lessons.TestRed
import com.ernestnguyen.cmcu.ui.common.ListViewModel
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The AI tutors of a subject's EduX side (normally one EduX subject). */
class TutorsViewModel(app: EduxContainer, private val subjectIds: List<String>) : ListViewModel<TutorModel>(R.string.site_edux) {
    private val repo = app.repository

    private val _progress = MutableStateFlow<Map<String, LessonProgress>>(emptyMap())

    /** Each tutor's slide progress by tutor id, filled in as their slide lists arrive. */
    val progress: StateFlow<Map<String, LessonProgress>> = _progress

    private val _tests = MutableStateFlow<Map<String, Boolean>>(emptyMap())

    /** Whether each tutor with a test has one handed in, by tutor id. */
    val tests: StateFlow<Map<String, Boolean>> = _tests

    override suspend fun fetch() = coroutineScope {
        subjectIds.map { async { repo.tutors(it) } }.awaitAll().flatten().distinctBy { it.id }
    }.also(::loadProgress)

    /** EduX has no progress per tutor, so it's worked out from each tutor's slide list. */
    private fun loadProgress(tutors: List<TutorModel>) {
        for (tutor in tutors) {
            viewModelScope.launch {
                runCatching { repo.lessons(tutor.id) }
                    .onSuccess { docs -> _progress.update { it + (tutor.id to docs.progress()) } }
            }
            if (tutor.hasExam) viewModelScope.launch {
                runCatching { repo.examHistory(tutor.id) }
                    .onSuccess { history -> _tests.update { it + (tutor.id to history.isNotEmpty()) } }
            }
        }
    }
}

/**
 * Tutors filed under their chapters, as the website does; ones without a chapter go last. Every row
 * ends in the same ring, so titles and progress bars all line up.
 */
fun LazyListScope.tutorRows(
    tutors: List<TutorModel>,
    progress: Map<String, LessonProgress>,
    tests: Map<String, Boolean>,
    onOpen: (TutorModel) -> Unit,
) {
    val byChapter = tutors.groupBy { it.chapter?.let { c -> c.title ?: c.name } }.entries.sortedBy { it.key == null }
    for ((chapter, chapterTutors) in byChapter) {
        item(key = "chapter:$chapter") {
            Text(
                chapter ?: stringResource(R.string.tutors_other),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 4.dp),
            )
        }
        items(chapterTutors, key = { "tutor:${it.id}" }) { tutor ->
            val description = tutor.description?.takeIf(String::isNotBlank)
            val tracked = progress[tutor.id]?.takeIf { it.total > 0 }
            ListItem(
                headlineContent = { Text(tutor.displayName) },
                supportingContent = if (description == null && tracked == null) null else ({
                    Column {
                        description?.let { Text(it, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                        tracked?.let { LessonProgressBar(it, progress.values, Modifier.padding(top = 6.dp)) }
                    }
                }),
                trailingContent = { TestRing(tutor.hasExam, tests[tutor.id], finished = tracked?.isFinished == true) },
                modifier = Modifier.clickable { onOpen(tutor) },
            )
        }
    }
}

/** The count sits in a column as wide as the widest of [all], so every row's bar ends in the same place. */
@Composable
private fun LessonProgressBar(progress: LessonProgress, all: Collection<LessonProgress>, modifier: Modifier) {
    val style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum")
    val labels = all.map { pluralStringResource(R.plurals.tutors_progress, it.total, it.passed, it.total) }
    val measurer = rememberTextMeasurer()
    val width = remember(labels, style) { labels.maxOfOrNull { measurer.measure(it, style).size.width } ?: 0 }
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        LinearProgressIndicator(progress = { progress.fraction }, Modifier.weight(1f))
        Text(
            pluralStringResource(R.plurals.tutors_progress, progress.total, progress.passed, progress.total),
            Modifier.width(with(LocalDensity.current) { width.toDp() }),
            style = style,
            textAlign = TextAlign.End,
            maxLines = 1,
        )
    }
}

/** Red until the lesson's test has been handed in and green after, grey with no test; the check inside once its slides are passed. */
@Composable
private fun TestRing(hasTest: Boolean, tested: Boolean?, finished: Boolean) {
    val colour = when {
        !hasTest || tested == null -> MaterialTheme.colorScheme.outline
        tested -> TestGreen
        else -> TestRed
    }
    val description = listOfNotNull(
        if (finished) stringResource(R.string.tutors_finished) else null,
        if (hasTest && tested != null) stringResource(if (tested) R.string.tutors_test_taken else R.string.tutors_test_not_taken) else null,
    ).joinToString(". ")
    Box(
        Modifier.size(28.dp).border(2.dp, colour, CircleShape).semantics { if (description.isNotEmpty()) contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        if (finished) Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
    }
}
