package com.ernestnguyen.cmcu.edux.ui.lessons

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Bitmap
import android.util.Log
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FabPosition
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ernestnguyen.cmcu.R
import com.ernestnguyen.cmcu.container
import com.ernestnguyen.cmcu.edux.EduxContainer
import com.ernestnguyen.cmcu.edux.data.SlideContent
import com.ernestnguyen.cmcu.edux.data.net.LessonDocument
import com.ernestnguyen.cmcu.edux.data.slide.SlideGrade
import com.ernestnguyen.cmcu.edux.ui.SlidesRoute
import com.ernestnguyen.cmcu.edux.ui.common.AudioButton
import com.ernestnguyen.cmcu.settings.appName
import com.ernestnguyen.cmcu.ui.common.LoadingLogo
import com.ernestnguyen.cmcu.ui.common.LoadingState
import com.ernestnguyen.cmcu.edux.ui.common.Markdown
import com.ernestnguyen.cmcu.ui.common.MessageState
import com.ernestnguyen.cmcu.ui.common.UiText
import com.ernestnguyen.cmcu.ui.common.resolve
import kotlinx.coroutines.launch
import java.io.IOException

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SlidesScreen(app: EduxContainer, route: SlidesRoute, onBack: () -> Unit) {
    val vm = viewModel { SlidesViewModel(app, route.modelId) }
    val state by vm.state.collectAsStateWithLifecycle()
    LifecycleResumeEffect(Unit) {
        vm.refreshStatuses()
        onPauseOrDispose { }
    }

    val docs = state.documents
    val pager = rememberPagerState(initialPage = route.index) { docs.size }
    LaunchedEffect(pager.currentPage, docs.size) { vm.visit(pager.currentPage) }
    val current = docs.getOrNull(pager.currentPage)
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    val assistant by context.container.settings.assistant.collectAsStateWithLifecycle()
    // Without the chosen app on the phone, the share sheet is what opens.
    val assistantIcon = remember(assistant) { assistant.icon.takeIf { assistant.packageName?.let(context::appName) != null } }
    var asking by remember { mutableStateOf(false) }

    fun askAssistant(slide: SlideContent) {
        asking = true
        scope.launch {
            try {
                context.openAssistant(slideShare(context, app.repository, slide), assistant.packageName)
            } catch (_: IOException) {
                launch { snackbar.showSnackbar(UiText(R.string.common_download_failed).resolve(context)) }
            } finally {
                asking = false
            }
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(current?.title ?: route.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (docs.isNotEmpty()) {
                            Text(
                                stringResource(R.string.slides_position, pager.currentPage + 1, docs.size, route.name),
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back)) }
                },
            )
        },
        floatingActionButtonPosition = FabPosition.Start,
        floatingActionButton = {
            if (current != null && !current.isVideo) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SlideStatus(current, state.questions[current.id])
                    val slide = (state.slides[current.id] as? SlideState.Loaded)?.content
                    if (slide != null && (slide.image != null || slide.notes != null)) {
                        FloatingActionButton(
                            onClick = { if (!asking) askAssistant(slide) },
                            modifier = Modifier.size(48.dp),
                            shape = CircleShape,
                            containerColor = MaterialTheme.colorScheme.primary,
                        ) {
                            Icon(
                                assistantIcon?.let { painterResource(it) } ?: rememberVectorPainter(Icons.AutoMirrored.Filled.Chat),
                                contentDescription = stringResource(R.string.slides_ask_assistant),
                                modifier = Modifier.size(24.dp),
                            )
                        }
                    }
                }
            }
        },
    ) { padding ->
        val modifier = Modifier.padding(padding)
        when {
            docs.isEmpty() && state.loading -> LoadingState(modifier)
            docs.isEmpty() -> MessageState(state.error?.resolve() ?: stringResource(R.string.slides_none), modifier, onRetry = vm::loadDocuments)
            else -> HorizontalPager(pager, modifier.fillMaxSize(), beyondViewportPageCount = 1, key = { docs[it].id }) { page ->
                val doc = docs[page]
                if (doc.isVideo) {
                    VideoPage(doc)
                } else {
                    when (val slide = state.slides[doc.id] ?: SlideState.Loading) {
                        SlideState.Loading -> LoadingState()
                        is SlideState.Failed -> MessageState(slide.reason.resolve(), onRetry = { vm.retry(doc.id) })
                        is SlideState.Loaded -> SlidePage(
                            app,
                            slide.content,
                            question = state.questions[doc.id],
                            onPick = { vm.pick(doc.id, it) },
                            onCheck = { vm.check(doc.id) },
                            onNext = { vm.nextQuestion(doc.id) },
                            onRetryQuestion = { vm.retryQuestion(doc.id) },
                            onAdvance = {
                                if (pager.currentPage < docs.lastIndex) {
                                    scope.launch { pager.animateScrollToPage(pager.currentPage + 1) }
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

/** Whether the slide is passed, or how close it is. */
@Composable
private fun SlideStatus(doc: LessonDocument, question: QuestionState?) {
    val live = question as? QuestionState.Loaded
    when {
        doc.isCompleted || live?.passed == true -> StatusBadge(stringResource(R.string.slides_passed)) {
            Icon(Icons.Filled.CheckCircle, contentDescription = null, Modifier.fillMaxSize(), tint = MaterialTheme.colorScheme.primary)
        }
        live != null && live.passCount > 0 -> StatusBadge(
            pluralStringResource(R.plurals.slides_progress_to_pass, live.passCount, live.correctCount, live.passCount),
        ) {
            CircularProgressIndicator(progress = { live.correctCount.toFloat() / live.passCount }, Modifier.fillMaxSize(), strokeWidth = 3.dp)
            Text("${live.correctCount}/${live.passCount}", style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun StatusBadge(label: String, content: @Composable BoxScope.() -> Unit) {
    Surface(shape = CircleShape, shadowElevation = 4.dp) {
        Box(Modifier.size(40.dp).clearAndSetSemantics { contentDescription = label }, contentAlignment = Alignment.Center, content = content)
    }
}

@Composable
private fun SlidePage(
    app: EduxContainer,
    slide: SlideContent,
    question: QuestionState?,
    onPick: (String) -> Unit,
    onCheck: () -> Unit,
    onNext: () -> Unit,
    onRetryQuestion: () -> Unit,
    onAdvance: () -> Unit,
) {
    var zoomed by remember { mutableStateOf<Bitmap?>(null) }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)
            // Room for the floating buttons, which a question's own empty corner already gives them.
            .padding(bottom = if (question is QuestionState.Loaded) 0.dp else 64.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        slide.image?.let { image ->
            val maxWidth = LocalContext.current.slideMaxWidth
            val bitmap by produceState<Bitmap?>(null, image) {
                value = runCatching { app.repository.slideBitmap(image, maxWidth) }
                    .onFailure { Log.w("SlidesScreen", "Couldn't show slide ${slide.id}", it) }
                    .getOrNull()
            }
            val b = bitmap
            if (b == null) {
                Box(
                    Modifier.fillMaxWidth().aspectRatio(16f / 9).clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                )
            } else {
                Image(
                    b.asImageBitmap(),
                    contentDescription = slide.title,
                    contentScale = ContentScale.FillWidth,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { zoomed = b },
                )
            }
        }
        if (slide.notes != null || slide.audioUrl != null) {
            LessonNotes(slide.notes, slide.audioUrl)
        }
        if (slide.image == null && slide.notes == null) {
            Text(stringResource(R.string.slides_no_content), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (question != null) {
            QuestionCard(question, onPick, onCheck, onNext, onRetryQuestion, onAdvance)
        }
    }
    zoomed?.let { ZoomDialog(it, onDismiss = { zoomed = null }) }
}

/**
 * The slide's notes, folded away until the student opens them. The narration stays outside the fold,
 * since closing it would dispose the player mid-sentence.
 */
@Composable
private fun LessonNotes(notes: String?, audioUrl: String?) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable(enabled = notes != null, onClickLabel = stringResource(if (expanded) R.string.slides_hide_notes else R.string.slides_show_notes)) {
                    expanded = !expanded
                }
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.slides_notes), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            if (notes != null) {
                Icon(if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, contentDescription = null)
            }
        }
        audioUrl?.let { AudioButton(it, stringResource(R.string.slides_listen)) }
        if (notes != null) {
            AnimatedVisibility(expanded) { Markdown(notes, Modifier.fillMaxWidth()) }
        }
    }
}

/** The slide's own multiple-choice question, with the website's check → verdict → next flow. */
@Composable
private fun QuestionCard(
    state: QuestionState,
    onPick: (String) -> Unit,
    onCheck: () -> Unit,
    onNext: () -> Unit,
    onRetry: () -> Unit,
    onAdvance: () -> Unit,
) {
    when (state) {
        QuestionState.Loading -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
            LoadingLogo()
        }
        QuestionState.None -> Unit
        is QuestionState.Failed -> MessageState(state.reason.resolve(), onRetry = onRetry)
        is QuestionState.Loaded -> LoadedQuestion(state, onPick, onCheck, onNext, onAdvance)
    }
}

@Composable
private fun LoadedQuestion(
    state: QuestionState.Loaded,
    onPick: (String) -> Unit,
    onCheck: () -> Unit,
    onNext: () -> Unit,
    onAdvance: () -> Unit,
) {
    val q = state.question
    val grade = state.grade
    val context = LocalContext.current
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.slides_question), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                IconButton(onClick = {
                    context.getSystemService(ClipboardManager::class.java)
                        .setPrimaryClip(ClipData.newPlainText(context.getString(R.string.slides_question), context.questionText(state)))
                    Toast.makeText(context, R.string.slides_copied, Toast.LENGTH_SHORT).show()
                }) {
                    Icon(Icons.Filled.ContentCopy, contentDescription = stringResource(R.string.slides_copy_question), Modifier.size(20.dp))
                }
                Spacer(Modifier.weight(1f))
                if (state.passCount > 0) {
                    Text(
                        stringResource(R.string.slides_question_progress, state.correctCount, state.passCount),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (!(q.hideText && state.audio.questionUrl != null)) Markdown(q.text, Modifier.fillMaxWidth())
            state.audio.questionUrl?.let { AudioButton(it, stringResource(R.string.slides_listen_question)) }

            for ((letter, text) in q.choices) {
                ChoiceRow(
                    letter = letter,
                    text = text,
                    audio = state.audio.choiceUrls[letter],
                    hideText = q.hideChoiceText,
                    picked = state.picked == letter,
                    grade = grade,
                    enabled = !state.answered && !state.checking,
                    onClick = { onPick(letter) },
                )
            }

            state.notice?.let { Text(it.resolve(), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }

            grade?.let { Verdict(it) }

            Box(Modifier.align(Alignment.End)) {
                when {
                    grade == null -> Button(onClick = onCheck, enabled = state.picked != null && !state.checking) {
                        if (state.checking) LoadingLogo(Modifier.size(18.dp), color = LocalContentColor.current)
                        else Text(stringResource(R.string.slides_check))
                    }
                    grade.isCorrect -> Button(onClick = { if (grade.isCompleted) onAdvance() else onNext() }, enabled = !state.checking) {
                        if (state.checking) LoadingLogo(Modifier.size(18.dp), color = LocalContentColor.current)
                        else Text(stringResource(if (grade.isCompleted) R.string.slides_next_slide else R.string.slides_next_question))
                    }
                    else -> Button(onClick = onNext, enabled = !state.checking) {
                        if (state.checking) LoadingLogo(Modifier.size(18.dp), color = LocalContentColor.current)
                        else Text(stringResource(R.string.slides_another_question))
                    }
                }
            }
        }
    }
}

@Composable
private fun ChoiceRow(
    letter: String,
    text: String,
    audio: String?,
    hideText: Boolean,
    picked: Boolean,
    grade: SlideGrade?,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val correct = grade?.correctAnswer == letter
    val wrongPick = grade != null && !grade.isCorrect && picked
    val container = when {
        grade != null && correct -> MaterialTheme.colorScheme.primaryContainer
        wrongPick -> MaterialTheme.colorScheme.errorContainer
        picked -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.surface
    }
    Row(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(container)
            .border(2.dp, if (picked && grade == null) MaterialTheme.colorScheme.primary else Color.Transparent, RoundedCornerShape(12.dp))
            .selectable(selected = picked, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = picked, onClick = null, enabled = enabled)
        Text("$letter.", Modifier.padding(horizontal = 8.dp), fontWeight = FontWeight.SemiBold)
        if (hideText && audio != null) {
            AudioButton(audio, stringResource(R.string.slides_listen))
        } else {
            Markdown(text, Modifier.weight(1f), selectable = false)
        }
        if (grade != null && correct) {
            Icon(Icons.Filled.CheckCircle, contentDescription = stringResource(R.string.slides_correct_answer), tint = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun Verdict(grade: SlideGrade) {
    val container = if (grade.isCorrect) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.errorContainer
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(container).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            stringResource(if (grade.isCorrect) R.string.slides_correct else R.string.slides_not_quite),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
        )
        if (!grade.isCorrect && grade.correctAnswer != null) {
            Text(stringResource(R.string.slides_correct_answer_was, grade.correctAnswer), style = MaterialTheme.typography.bodyMedium)
            grade.correctAnswerText?.let { Markdown(it, Modifier.fillMaxWidth()) }
        }
        grade.explanation?.let { Markdown(it, Modifier.fillMaxWidth()) }
        if (grade.isCompleted) {
            Text(stringResource(R.string.slides_you_passed), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun VideoPage(doc: LessonDocument) {
    val context = LocalContext.current
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(Icons.Filled.PlayCircle, contentDescription = null, Modifier.height(64.dp).aspectRatio(1f), tint = MaterialTheme.colorScheme.primary)
        Text(doc.title ?: stringResource(R.string.slides_video), style = MaterialTheme.typography.titleMedium)
        val url = doc.videoUrl
        if (url == null) {
            Text(stringResource(R.string.slides_video_no_link), color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            Button(onClick = {
                try {
                    context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
                } catch (_: ActivityNotFoundException) {
                }
            }) { Text(stringResource(R.string.slides_watch_video)) }
        }
    }
}

/** Full-screen slide with pinch to zoom, since slides are tiny across a phone in portrait. */
@Composable
private fun ZoomDialog(bitmap: Bitmap, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        var scale by remember { mutableFloatStateOf(1f) }
        var offset by remember { mutableStateOf(Offset.Zero) }
        // Scaled from the top-left corner, so the point under the fingers stays put while zooming.
        val transform = rememberTransformableState { centroid, zoom, pan, _ ->
            val next = (scale * zoom).coerceIn(1f, 6f)
            offset = if (next == 1f) Offset.Zero else centroid - (centroid - offset) * (next / scale) + pan
            scale = next
        }
        Box(Modifier.fillMaxSize().background(Color.Black).transformable(transform)) {
            Image(
                bitmap.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().graphicsLayer {
                    transformOrigin = TransformOrigin(0f, 0f)
                    scaleX = scale
                    scaleY = scale
                    translationX = offset.x
                    translationY = offset.y
                },
            )
            IconButton(onClick = onDismiss, modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)) {
                Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.common_close), tint = Color.White)
            }
        }
    }
}
