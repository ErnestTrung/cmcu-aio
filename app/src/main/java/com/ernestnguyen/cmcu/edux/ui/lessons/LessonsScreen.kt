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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ernestnguyen.cmcu.edux.EduxContainer
import com.ernestnguyen.cmcu.edux.data.net.LessonDocument
import com.ernestnguyen.cmcu.edux.data.resumeIndex
import com.ernestnguyen.cmcu.edux.ui.LessonsRoute
import com.ernestnguyen.cmcu.edux.ui.subjects.ListBody
import com.ernestnguyen.cmcu.edux.ui.subjects.ListViewModel

class LessonsViewModel(app: EduxContainer, private val modelId: String) : ListViewModel<LessonDocument>() {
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
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                },
            )
        },
        bottomBar = {
            if (state.items.isNotEmpty()) ContinueBar(state.items, onOpenSlide)
        },
    ) { padding ->
        val empty = if (route.hasTest) "This tutor has a test but no slides." else "This tutor has no lessons yet."
        ListBody(state, vm::load, Modifier.padding(padding), empty = empty, showRowsWhenEmpty = route.hasTest) {
            if (route.hasTest) {
                item(key = "test") {
                    ElevatedCard(onClick = onOpenTest, modifier = Modifier.padding(16.dp)) {
                        ListItem(
                            colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                            leadingContent = { Icon(Icons.AutoMirrored.Filled.Assignment, contentDescription = null) },
                            headlineContent = { Text("Lesson test") },
                            supportingContent = { Text("A timed test made from these slides") },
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
                    overlineContent = doc.number?.let { { Text("Slide $it") } },
                    headlineContent = { Text(doc.title ?: "Untitled", maxLines = 2, overflow = TextOverflow.Ellipsis) },
                    supportingContent = when {
                        doc.isVideo -> ({ Text("Video") })
                        !doc.isCompleted && passed != null -> ({ Text("$passed right answers to pass") })
                        else -> null
                    },
                    trailingContent = when {
                        doc.isVideo -> ({ Icon(Icons.Filled.PlayCircle, contentDescription = "Video") })
                        doc.isCompleted -> ({
                            Icon(Icons.Filled.CheckCircle, contentDescription = "Passed", tint = MaterialTheme.colorScheme.primary)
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
                Text("Lesson Completed", Modifier.padding(start = 8.dp))
            }
        } else {
            Button(onClick = { onOpenSlide(resume) }, modifier) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null)
                Text("Continue Lesson (slide ${resume + 1}/${docs.size})", Modifier.padding(start = 8.dp))
            }
        }
    }
}
