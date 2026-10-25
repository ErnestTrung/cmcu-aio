package com.ernestnguyen.cmcu.lms.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ernestnguyen.cmcu.R
import com.ernestnguyen.cmcu.lms.LmsContainer
import com.ernestnguyen.cmcu.lms.data.LmsLink
import com.ernestnguyen.cmcu.lms.data.net.WikiPage
import com.ernestnguyen.cmcu.lms.data.plainText
import com.ernestnguyen.cmcu.ui.common.MessageState

class PageViewModel(app: LmsContainer, private val courseId: String, private val pageUrl: String) : ItemViewModel<WikiPage>() {
    private val repo = app.repository

    init {
        load()
    }

    override suspend fun fetch() = repo.page(courseId, pageUrl)
}

/** A course page from the website's modules: the teacher's own write-up, links and pictures. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LmsPageScreen(app: LmsContainer, route: LmsPageRoute, onBack: () -> Unit, onNavigate: (LmsLink, String) -> Unit) {
    val vm = viewModel { PageViewModel(app, route.courseId, route.pageUrl) }
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val opener = rememberLmsOpener(app, snackbar, onNavigate)
    val page = state.item
    val title = page?.title ?: route.title
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back)) }
                },
                actions = {
                    page?.htmlUrl?.let { url ->
                        IconButton(onClick = { onNavigate(LmsLink.Web(url), title) }) {
                            Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = stringResource(R.string.lms_open_on_lms))
                        }
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        ItemBody(state, vm::load, Modifier.padding(padding)) { loaded ->
            Column(Modifier.padding(padding).fillMaxSize()) {
                if (opener.downloading.isNotEmpty()) LinearProgressIndicator(Modifier.fillMaxWidth())
                val body = loaded.body?.takeIf(String::isNotBlank)
                when {
                    loaded.lockedForUser -> MessageState(loaded.lockExplanation?.let(::plainText)?.ifEmpty { null } ?: stringResource(R.string.lms_page_locked))
                    body == null -> MessageState(stringResource(R.string.lms_page_empty))
                    else -> HtmlContent(body, Modifier.fillMaxSize(), onLink = { opener.open(LmsLink.parse(it)) })
                }
            }
        }
    }
}
