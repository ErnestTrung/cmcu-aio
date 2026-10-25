package com.ernestnguyen.cmcu.edux.ui.lessons

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Assignment
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material3.Button
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ernestnguyen.cmcu.R
import com.ernestnguyen.cmcu.edux.EduxContainer
import com.ernestnguyen.cmcu.edux.data.net.LessonDocument
import com.ernestnguyen.cmcu.edux.data.resumeIndex
import com.ernestnguyen.cmcu.edux.ui.LessonsRoute
import com.ernestnguyen.cmcu.ui.common.ListBody
import com.ernestnguyen.cmcu.ui.common.ListViewModel

class LessonsViewModel(app: EduxContainer, private val modelId: String) : ListViewModel<LessonDocument>(R.string.site_edux) {
    private val repo = app.repository

    override suspend fun fetch() = repo.lessons(modelId)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LessonsScreen(
    app: EduxContainer,
    route: LessonsRoute,
    onBack: () -> Unit,
    onOpenSlide: (index: Int) -> Unit,
    onOpenTest: () -> Unit,
) {
    val vm = viewModel { LessonsViewModel(app, route.modelId) }
    val state by vm.state.collectAsStateWithLifecycle()
    // Statuses change while the student is away (a slide passed on the website, say).
    LifecycleResumeEffect(Unit) {
        vm.refresh()
        onPauseOrDispose { }
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(route.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back)) }
                },
            )
        },
        bottomBar = {
            if (state.items.isNotEmpty()) ContinueBar(state.items, onOpenSlide)
        },
    ) { padding ->
        val empty = stringResource(if (route.hasTest) R.string.lessons_only_test else R.string.lessons_none)
        ListBody(state, vm::load, Modifier.padding(padding), empty = empty, showRowsWhenEmpty = route.hasTest) {
            if (route.hasTest) {
                item(key = "test") {
                    ElevatedCard(onClick = onOpenTest, modifier = Modifier.padding(16.dp)) {
                        ListItem(
                            colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                            leadingContent = { Icon(Icons.AutoMirrored.Filled.Assignment, contentDescription = null) },
                            headlineContent = { Text(stringResource(R.string.lessons_test)) },
                            supportingContent = { Text(stringResource(R.string.lessons_test_detail)) },
                        )
                    }
                }
            }
            if (state.items.isEmpty()) {
                item(key = "empty") {
                    Text(empty, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            itemsIndexed(state.items, key = { _, doc -> doc.id }) { index, doc ->
                val passed = doc.passQuestions?.toIntOrNull()?.takeIf { it > 0 }
                ListItem(
                    overlineContent = doc.number?.let { { Text(stringResource(R.string.lessons_slide, it)) } },
                    headlineContent = { Text(doc.title ?: stringResource(R.string.lessons_untitled), maxLines = 2, overflow = TextOverflow.Ellipsis) },
                    supportingContent = when {
                        doc.isVideo -> ({ Text(stringResource(R.string.lessons_video)) })
                        !doc.isCompleted && passed != null -> ({ Text(pluralStringResource(R.plurals.lessons_right_to_pass, passed, passed)) })
                        else -> null
                    },
                    trailingContent = when {
                        doc.isVideo -> ({ Icon(Icons.Filled.PlayCircle, contentDescription = stringResource(R.string.lessons_video)) })
                        doc.isCompleted -> ({
                            Icon(Icons.Filled.CheckCircle, contentDescription = stringResource(R.string.slides_passed), tint = MaterialTheme.colorScheme.primary)
                        })
                        else -> null
                    },
                    modifier = Modifier.clickable { onOpenSlide(index) },
                )
                HorizontalDivider()
            }
        }
    }
}

/** Picks the lesson up at the first slide still to pass, or says it's done (and opens it from the top to review). */
@Composable
private fun ContinueBar(docs: List<LessonDocument>, onOpenSlide: (index: Int) -> Unit) {
    val resume = docs.resumeIndex()
    Surface(tonalElevation = 2.dp) {
        val modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp)
        if (resume == null) {
            FilledTonalButton(onClick = { onOpenSlide(0) }, modifier) {
                Icon(Icons.Filled.CheckCircle, contentDescription = null)
                Text(stringResource(R.string.lessons_completed), Modifier.padding(start = 8.dp))
            }
        } else {
            Button(onClick = { onOpenSlide(resume) }, modifier) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null)
                Text(stringResource(R.string.lessons_continue, resume + 1, docs.size), Modifier.padding(start = 8.dp))
            }
        }
    }
}
