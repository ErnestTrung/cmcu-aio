package com.ernestnguyen.cmcu.edux.ui.lessons

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ernestnguyen.cmcu.R
import com.ernestnguyen.cmcu.edux.EduxContainer
import com.ernestnguyen.cmcu.edux.data.net.LessonDocument
import com.ernestnguyen.cmcu.edux.data.progress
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
            if (state.items.isNotEmpty() || (route.hasTest && !state.loading)) {
                LessonBar(state.items, onOpenSlide, onOpenTest.takeIf { route.hasTest })
            }
        },
    ) { padding ->
        val empty = stringResource(if (route.hasTest) R.string.lessons_only_test else R.string.lessons_none)
        // Made anew once the slides arrive, so the list opens on the last one passed.
        val listState = rememberSaveable(state.items.isEmpty(), saver = LazyListState.Saver) {
            LazyListState(state.items.indexOfLast { it.isCompleted }.coerceAtLeast(0))
        }
        ListBody(state, vm::load, Modifier.padding(padding), empty = empty, listState = listState) {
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

/** The lesson's test, and picking the lesson up at the first slide still to pass (or, once it's done, from the top to review). */
@Composable
private fun LessonBar(docs: List<LessonDocument>, onOpenSlide: (index: Int) -> Unit, onOpenTest: (() -> Unit)?) {
    val resume = docs.resumeIndex()
    Surface(tonalElevation = 2.dp) {
        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp).height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val modifier = Modifier.weight(1f).fillMaxHeight()
            if (onOpenTest != null) {
                Button(onOpenTest, modifier, colors = ButtonDefaults.buttonColors(TestRed, Color.White)) {
                    Text(stringResource(R.string.lessons_take_test), textAlign = TextAlign.Center)
                }
            }
            if (docs.isNotEmpty()) {
                Button(onClick = { onOpenSlide(resume ?: 0) }, modifier) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(stringResource(if (resume == null) R.string.lessons_completed else R.string.lessons_continue), textAlign = TextAlign.Center)
                        val progress = docs.progress()
                        if (resume != null && progress.total > 0) {
                            Text(stringResource(R.string.lessons_progress, progress.passed, progress.total), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
    }
}

/** The same in both themes: dark's error colour is closer to pink. */
internal val TestRed = Color(0xFFD93A3A)

/** A test handed in, beside [TestRed]. */
internal val TestGreen = Color(0xFF2E9D57)
