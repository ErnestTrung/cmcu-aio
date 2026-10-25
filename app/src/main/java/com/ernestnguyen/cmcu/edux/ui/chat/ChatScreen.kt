package com.ernestnguyen.cmcu.edux.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ernestnguyen.cmcu.R
import com.ernestnguyen.cmcu.edux.EduxContainer
import com.ernestnguyen.cmcu.edux.data.chat.ChatMessage
import com.ernestnguyen.cmcu.edux.data.chat.tutorText
import com.ernestnguyen.cmcu.edux.ui.ChatRoute
import com.ernestnguyen.cmcu.ui.common.LoadingState
import com.ernestnguyen.cmcu.edux.ui.common.Markdown
import com.ernestnguyen.cmcu.ui.common.MessageState
import com.ernestnguyen.cmcu.ui.common.resolve

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(app: EduxContainer, route: ChatRoute, onBack: () -> Unit) {
    val vm = viewModel { ChatViewModel(app, route) }
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    val listState = rememberLazyListState()

    // Errors after the chat opened go to a snackbar; before that they fill the screen.
    LaunchedEffect(state.error, state.messages.isEmpty()) {
        val error = state.error
        if (error != null && !(state.messages.isEmpty() && !state.loading)) {
            snackbar.showSnackbar(error.resolve(context))
            vm.dismissError()
        }
    }
    // Follow the conversation as it grows, including while a reply streams in.
    val last = state.messages.lastOrNull()
    LaunchedEffect(state.messages.size, last?.content?.length) {
        if (state.messages.isNotEmpty()) listState.scrollToItem(state.messages.lastIndex, Int.MAX_VALUE)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(route.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back)) }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            Composer(
                enabled = state.ready,
                generating = state.generating,
                onSend = vm::send,
                onStop = vm::stop,
            )
        },
    ) { padding ->
        val modifier = Modifier.padding(padding)
        when {
            state.loading -> LoadingState(modifier)
            state.messages.isEmpty() && state.error != null -> MessageState(state.error!!.resolve(), modifier, onRetry = vm::open)
            else -> LazyColumn(
                modifier.fillMaxSize(),
                state = listState,
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(state.messages, key = { it.id }) { Bubble(it) }
                if (state.canRetry) {
                    item(key = "retry") {
                        AssistChip(
                            onClick = vm::retry,
                            label = { Text(stringResource(R.string.chat_get_answer)) },
                            leadingIcon = { Icon(Icons.Filled.Refresh, contentDescription = null) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Bubble(message: ChatMessage) {
    if (message.role == "user") {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = RoundedCornerShape(16.dp, 16.dp, 4.dp, 16.dp),
                modifier = Modifier.widthIn(max = 320.dp),
            ) {
                Text(message.content, Modifier.padding(horizontal = 14.dp, vertical = 10.dp))
            }
        }
    } else if (message.content.isEmpty() && !message.done) {
        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
    } else {
        // Replies saved by the website are already relabelled; streaming ones aren't yet.
        Markdown(tutorText(message.content), Modifier.fillMaxWidth())
    }
}

@Composable
private fun Composer(enabled: Boolean, generating: Boolean, onSend: (String) -> Unit, onStop: () -> Unit) {
    var draft by rememberSaveable { mutableStateOf("") }
    Surface(tonalElevation = 2.dp) {
        Row(
            Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                placeholder = { Text(stringResource(R.string.chat_ask)) },
                enabled = enabled,
                maxLines = 5,
                modifier = Modifier.weight(1f),
            )
            if (generating) {
                IconButton(onClick = onStop) { Icon(Icons.Filled.Stop, contentDescription = stringResource(R.string.chat_stop)) }
            } else {
                IconButton(
                    onClick = {
                        onSend(draft)
                        draft = ""
                    },
                    enabled = enabled && draft.isNotBlank(),
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = stringResource(R.string.chat_send))
                }
            }
        }
    }
}
