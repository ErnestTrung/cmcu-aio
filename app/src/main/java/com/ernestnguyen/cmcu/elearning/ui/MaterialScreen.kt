package com.ernestnguyen.cmcu.elearning.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ernestnguyen.cmcu.R
import com.ernestnguyen.cmcu.elearning.ElearningContainer
import com.ernestnguyen.cmcu.elearning.data.Activity
import com.ernestnguyen.cmcu.elearning.data.EmbedKind
import com.ernestnguyen.cmcu.elearning.data.MaterialBlock
import com.ernestnguyen.cmcu.elearning.data.net.ELEARNING_HOST
import com.ernestnguyen.cmcu.elearning.data.net.ElearningJson
import com.ernestnguyen.cmcu.elearning.data.parseMaterial
import com.ernestnguyen.cmcu.ui.common.LoadingState
import com.ernestnguyen.cmcu.ui.common.MessageState
import com.ernestnguyen.cmcu.ui.common.UiText
import com.ernestnguyen.cmcu.ui.common.resolve
import com.ernestnguyen.cmcu.ui.common.unreachable
import com.ernestnguyen.cmcu.ui.common.userText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.IOException

/** An article's content, read the way the website's article page reads it, which also marks it done. */
class MaterialViewModel(app: ElearningContainer, private val route: ElearningMaterialRoute) : ViewModel() {
    data class State(val blocks: List<MaterialBlock>? = null, val loading: Boolean = true, val error: UiText? = null)

    private val repo = app.repository
    private val item = route.item

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state

    private var opened = false

    init {
        load()
    }

    fun load() {
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            _state.value = try {
                val content = repo.itemContent(route.courseCode, route.itemId)
                if (!content.viewable) {
                    State(loading = false, error = UiText(R.string.elearning_material_not_open))
                } else {
                    if (!opened) {
                        opened = true
                        repo.log(item, Activity.StartSession)
                        // The website's article page marks an article done as soon as it shows it.
                        repo.saveProgressAsync(item, progress = 0, completed = true, slide = null)
                    }
                    State(parseMaterial(ElearningJson, content.content.orEmpty()), loading = false)
                }
            } catch (e: IOException) {
                State(loading = false, error = e.userText(unreachable(R.string.site_elearning)))
            }
        }
    }

    override fun onCleared() {
        if (opened) repo.log(item, Activity.EndSession)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MaterialScreen(
    app: ElearningContainer,
    route: ElearningMaterialRoute,
    onBack: () -> Unit,
    /** Opens a page on the website in the app's website screen. */
    onOpenPage: (url: String, title: String) -> Unit,
    onOpenWebsite: () -> Unit,
) {
    val vm = viewModel(key = route.itemId) { MaterialViewModel(app, route) }
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val opener = rememberFileOpener(app, snackbar)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    KeepAlive(app)

    val open: (MaterialBlock.Embed) -> Unit = { embed ->
        when {
            embed.kind == EmbedKind.Pdf -> opener.open(embed.url, "application/pdf")
            embed.url.toUri().host == ELEARNING_HOST -> onOpenPage(embed.url, route.title)
            else -> openInBrowser(context, embed.url.toUri()) { message -> scope.tell(snackbar, message.resolve(context)) }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(route.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back)) }
                },
                actions = {
                    IconButton(onClick = onOpenWebsite) { Icon(Icons.Filled.Language, contentDescription = stringResource(R.string.elearning_open_website)) }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        val blocks = state.blocks
        val modifier = Modifier.padding(padding)
        when {
            blocks != null && blocks.isEmpty() -> MessageState(stringResource(R.string.elearning_material_empty), modifier, onRetry = null)
            blocks != null -> LazyColumn(
                modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(blocks) { block ->
                    when (block) {
                        is MaterialBlock.Text -> MaterialText(block)
                        is MaterialBlock.Embed -> EmbedCard(block, downloading = block.url in opener.downloading, onClick = { open(block) })
                    }
                }
            }
            state.error != null -> MessageState(state.error?.resolve().orEmpty(), modifier, onRetry = vm::load)
            else -> LoadingState(modifier)
        }
    }
}

@Composable
private fun MaterialText(block: MaterialBlock.Text) {
    val link = TextLinkStyles(SpanStyle(color = MaterialTheme.colorScheme.primary, textDecoration = TextDecoration.Underline))
    val text = remember(block, link) { styled(block, link) }
    val style = when (block.style) {
        MaterialBlock.Style.Heading -> MaterialTheme.typography.titleMedium
        MaterialBlock.Style.Quote -> MaterialTheme.typography.bodyLarge.copy(fontStyle = FontStyle.Italic)
        MaterialBlock.Style.Body -> MaterialTheme.typography.bodyLarge
    }
    Text(text, style = style)
}

private fun styled(block: MaterialBlock.Text, link: TextLinkStyles): AnnotatedString = buildAnnotatedString {
    for (span in block.spans) {
        val style = SpanStyle(
            fontWeight = if (span.bold) FontWeight.Bold else null,
            fontStyle = if (span.italic) FontStyle.Italic else null,
            textDecoration = if (span.underline) TextDecoration.Underline else null,
        )
        val url = span.url
        if (url != null) {
            withLink(LinkAnnotation.Url(url, link)) { withStyle(style) { append(span.text) } }
        } else {
            withStyle(style) { append(span.text) }
        }
    }
}

@Composable
private fun EmbedCard(embed: MaterialBlock.Embed, downloading: Boolean, onClick: () -> Unit) {
    val (icon, label, hint) = embedLabels(embed)
    OutlinedCard(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        ListItem(
            colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
            leadingContent = { Icon(icon, contentDescription = null) },
            headlineContent = { Text(label) },
            supportingContent = { Text(hint, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            trailingContent = {
                if (downloading) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                else Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null)
            },
        )
    }
}

@Composable
private fun embedLabels(embed: MaterialBlock.Embed): Triple<ImageVector, String, String> = when (embed.kind) {
    EmbedKind.Pdf -> Triple(Icons.Filled.PictureAsPdf, stringResource(R.string.elearning_embed_pdf), stringResource(R.string.elearning_embed_pdf_hint))
    EmbedKind.Video -> Triple(Icons.Filled.Movie, stringResource(R.string.lessons_video), embed.url.toUri().host.orEmpty())
    EmbedKind.Image -> Triple(Icons.Filled.Image, stringResource(R.string.elearning_embed_image), stringResource(R.string.lms_opens_in_browser))
    EmbedKind.Page -> Triple(Icons.Filled.Language, stringResource(R.string.elearning_embed_page), embed.url.toUri().host.orEmpty())
}

private fun CoroutineScope.tell(snackbar: SnackbarHostState, message: String) {
    launch { snackbar.showSnackbar(message) }
}
