package com.ernestnguyen.cmcu.edux.ui.subjects

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ernestnguyen.cmcu.edux.EduxContainer
import com.ernestnguyen.cmcu.edux.data.LessonProgress
import com.ernestnguyen.cmcu.edux.data.net.Subject
import com.ernestnguyen.cmcu.edux.data.net.TutorModel
import com.ernestnguyen.cmcu.edux.ui.SubjectRoute
import com.ernestnguyen.cmcu.ui.common.Loadable
import com.ernestnguyen.cmcu.ui.common.LoadingState
import com.ernestnguyen.cmcu.ui.common.MessageState
import com.ernestnguyen.cmcu.ui.theme.subjectTint

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubjectsScreen(app: EduxContainer, onOpen: (Subject) -> Unit, onSignOut: () -> Unit) {
    val vm = viewModel { SubjectsViewModel(app) }
    val state by vm.state.collectAsStateWithLifecycle()
    val hiddenIds by vm.hiddenIds.collectAsStateWithLifecycle()
    // Choosing mode lists every subject, hidden ones too, with a box to tick for the ones to show.
    var choosing by rememberSaveable { mutableStateOf(false) }
    BackHandler(choosing) { choosing = false }

    // Colours follow the subject rather than its row, so hiding one doesn't recolour the rest.
    val tints = remember(state.items) { state.items.map { it.id }.sorted().withIndex().associate { it.value to it.index } }
    val hiddenCount = state.items.count { it.id in hiddenIds }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (choosing) "Choose subjects to show" else "Your subjects") },
                actions = {
                    if (choosing) {
                        TextButton(onClick = { choosing = false }) { Text("Done") }
                    } else {
                        if (state.items.isNotEmpty()) {
                            IconButton(onClick = { choosing = true }) {
                                Icon(Icons.Filled.VisibilityOff, contentDescription = "Hide subjects")
                            }
                        }
                        IconButton(onClick = onSignOut) {
                            Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = "Sign out")
                        }
                    }
                },
            )
        },
    ) { padding ->
        ListBody(
            state,
            vm::load,
            Modifier.padding(padding),
            empty = "You haven't joined any subjects yet.",
            contentPadding = PaddingValues(vertical = 8.dp),
        ) {
            val shown = if (choosing) state.items else state.items.filterNot { it.id in hiddenIds }
            if (shown.isEmpty()) {
                item(key = "all-hidden") {
                    Text(
                        "You've hidden all your subjects.",
                        Modifier.padding(16.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(shown, key = { it.id }) { subject ->
                val hidden = subject.id in hiddenIds
                SubjectCard(
                    subject,
                    tint = subjectTint(tints[subject.id] ?: 0),
                    choosing = choosing,
                    hidden = hidden,
                    onClick = { if (choosing) vm.setHidden(subject, !hidden) else onOpen(subject) },
                )
            }
            if (!choosing && hiddenCount > 0) {
                item(key = "hidden") {
                    Box(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
                        TextButton(onClick = { choosing = true }) {
                            Text(if (hiddenCount == 1) "1 hidden subject" else "$hiddenCount hidden subjects")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SubjectCard(subject: Subject, tint: Color, choosing: Boolean, hidden: Boolean, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(containerColor = tint, contentColor = MaterialTheme.colorScheme.onSurface),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).alpha(if (choosing && hidden) 0.5f else 1f),
    ) {
        Row(Modifier.padding(start = 16.dp, top = 14.dp, end = 8.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(subject.name, style = MaterialTheme.typography.titleMedium)
                subject.code?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            // The card takes the tap, so the box only shows the state.
            if (choosing) Checkbox(checked = !hidden, onCheckedChange = null)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubjectScreen(app: EduxContainer, route: SubjectRoute, onBack: () -> Unit, onOpen: (TutorModel) -> Unit) {
    val vm = viewModel { SubjectViewModel(app, route.subjectId) }
    val state by vm.state.collectAsStateWithLifecycle()
    val progress by vm.progress.collectAsStateWithLifecycle()
    // Coming back from a lesson should show the slides just passed.
    LifecycleResumeEffect(Unit) {
        vm.refresh()
        onPauseOrDispose { }
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(route.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                },
            )
        },
    ) { padding ->
        ListBody(state, vm::load, Modifier.padding(padding), empty = "This subject has no AI tutors yet.") {
            // The website files tutors under chapters; ones without a chapter go last.
            val byChapter = state.items.groupBy { it.chapter?.let { c -> c.title ?: c.name } }
                .entries.sortedBy { it.key == null }
            for ((chapter, tutors) in byChapter) {
                item(key = "chapter:$chapter") {
                    Text(
                        chapter ?: "Other",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 4.dp),
                    )
                }
                items(tutors, key = { it.id }) { tutor ->
                    val description = tutor.description?.takeIf(String::isNotBlank)
                    val tracked = progress[tutor.id]?.takeIf { it.total > 0 }
                    ListItem(
                        headlineContent = { Text(tutor.displayName) },
                        supportingContent = if (description == null && tracked == null) null else ({
                            Column {
                                description?.let { Text(it, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                                tracked?.let { LessonProgressBar(it, Modifier.padding(top = 6.dp)) }
                            }
                        }),
                        trailingContent = if (tracked?.isFinished == true) ({
                            Icon(Icons.Filled.CheckCircle, contentDescription = "Finished", tint = MaterialTheme.colorScheme.primary)
                        }) else null,
                        modifier = Modifier.clickable { onOpen(tutor) },
                    )
                }
            }
        }
    }
}

@Composable
private fun LessonProgressBar(progress: LessonProgress, modifier: Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        LinearProgressIndicator(progress = { progress.fraction }, Modifier.weight(1f))
        Text("${progress.passed}/${progress.total} slides", style = MaterialTheme.typography.labelMedium)
    }
}

/** Pull-to-refresh list with the loading, error and empty states every list screen shares. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> ListBody(
    state: Loadable<T>,
    onRefresh: () -> Unit,
    modifier: Modifier,
    empty: String,
    /** For screens with rows of their own (a header card) that should show even when the list is empty. */
    showRowsWhenEmpty: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(),
    rows: LazyListScope.() -> Unit,
) {
    when {
        state.items.isEmpty() && state.loading -> LoadingState(modifier)
        state.items.isEmpty() && state.error != null -> MessageState(state.error, modifier, onRetry = onRefresh)
        else -> PullToRefreshBox(isRefreshing = state.loading, onRefresh = onRefresh, modifier = modifier.fillMaxSize()) {
            if (state.items.isEmpty() && !showRowsWhenEmpty) {
                MessageState(empty)
            } else {
                LazyColumn(Modifier.fillMaxSize(), contentPadding = contentPadding, content = rows)
            }
        }
    }
}
