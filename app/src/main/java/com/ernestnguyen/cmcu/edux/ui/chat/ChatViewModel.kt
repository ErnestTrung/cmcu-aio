package com.ernestnguyen.cmcu.edux.ui.chat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ernestnguyen.cmcu.R
import com.ernestnguyen.cmcu.edux.EduxContainer
import com.ernestnguyen.cmcu.edux.data.chat.ChatEvent
import com.ernestnguyen.cmcu.edux.data.chat.ChatHistory
import com.ernestnguyen.cmcu.edux.data.chat.ChatMessage
import com.ernestnguyen.cmcu.edux.data.chat.ChatRequests
import com.ernestnguyen.cmcu.edux.data.chat.isShownToStudent
import com.ernestnguyen.cmcu.edux.data.chat.tutorText
import com.ernestnguyen.cmcu.edux.ui.ChatRoute
import com.ernestnguyen.cmcu.ui.common.UiText
import com.ernestnguyen.cmcu.ui.common.userText
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.IOException
import java.time.Instant
import java.util.UUID

data class ChatUiState(
    val loading: Boolean = true,
    /** The chat exists on the server, so the student can type. */
    val ready: Boolean = false,
    /** What the student sees: the lesson brief and system messages stay hidden, as on the website. */
    val messages: List<ChatMessage> = emptyList(),
    /** The conversation ends on a student turn, possibly the hidden lesson brief. */
    val unanswered: Boolean = false,
    val generating: Boolean = false,
    val error: UiText? = null,
) {
    /** Nothing is answering the last student turn (a failed reply, or a brief the server seeded). */
    val canRetry: Boolean get() = !loading && !generating && unanswered
}

/**
 * One slide's tutor chat. All history edits happen on the main thread: socket events are
 * collected in [viewModelScope], and network calls suspend without touching the tree.
 */
class ChatViewModel(app: EduxContainer, private val route: ChatRoute) : ViewModel() {
    private val repo = app.repository
    private val socket = app.socket
    private val session = app.session

    private val _state = MutableStateFlow(ChatUiState())
    val state: StateFlow<ChatUiState> = _state

    private var chatId: String? = null
    private var model = route.modelId
    private var history = ChatHistory(emptyMap(), null)
    private var pending: Pending? = null

    private class Pending(val replyId: String) {
        var taskId: String? = null
    }

    init {
        socket.connect(session.user?.socketToken)
        viewModelScope.launch { socket.events.collect(::onEvent) }
        open()
    }

    fun open() {
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            try {
                val id = repo.lessonChatId(route.modelId, route.documentId, route.title)
                val chat = repo.chat(id)
                chatId = id
                history = ChatHistory.fromChat(chat)
                model = ChatHistory.modelOf(chat) ?: route.modelId
                _state.update { it.copy(loading = false, ready = true) }
                publish()
                // The lesson viewer seeds the opening prompt; the website answers it straight away.
                if (_state.value.canRetry) retry()
            } catch (e: IOException) {
                _state.update { it.copy(loading = false, error = e.userText(UiText(R.string.chat_error_open))) }
            }
        }
    }

    fun send(text: String) {
        if (chatId == null || pending != null || text.isBlank()) return
        val replyId = history.addUserTurn(text.trim(), model, nowSeconds(), ::newId)
        startReply(replyId)
    }

    fun retry() {
        val last = history.thread().lastOrNull() ?: return
        if (chatId == null || pending != null || last.role != "user") return
        startReply(history.addReply(last.id, model, nowSeconds(), newId()))
    }

    fun stop() {
        val p = pending ?: return
        val id = chatId ?: return
        p.taskId?.let { socket.stop(it, id) }
        finish(p.replyId)
    }

    fun dismissError() = _state.update { it.copy(error = null) }

    private fun startReply(replyId: String) {
        val id = chatId ?: return
        pending = Pending(replyId)
        publish()
        viewModelScope.launch {
            try {
                repo.saveChat(id, ChatRequests.save(model, history))
                val body = ChatRequests.completion(
                    model = model,
                    thread = history.thread(),
                    userName = session.user?.name,
                    socketId = socket.awaitId(),
                    chatId = id,
                    replyId = replyId,
                    now = Instant.now(),
                )
                // Stopped while connecting: don't start a reply nobody is waiting for.
                if (pending?.replyId != replyId) return@launch
                val taskId = repo.startCompletion(body)
                pending?.takeIf { it.replyId == replyId }?.taskId = taskId
            } catch (e: IOException) {
                fail(replyId, e.userText(UiText(R.string.chat_error_unreachable)))
            } catch (_: TimeoutCancellationException) {
                fail(replyId, UiText(R.string.chat_error_live))
            }
        }
    }

    private fun onEvent(event: ChatEvent) {
        val p = pending ?: return
        if (event.chatId != chatId) return
        // Updates are matched to the reply in flight: the backend may echo a different message id.
        val id = p.replyId
        when (event) {
            is ChatEvent.Append -> history.setContent(id, history.content(id) + event.text, done = false)
            is ChatEvent.Replace -> history.setContent(id, event.text, done = false)
            is ChatEvent.Failed -> return fail(id, event.reason?.let(UiText::Raw) ?: UiText(R.string.chat_error_no_answer))
            is ChatEvent.Finished -> return finish(id)
        }
        publish()
    }

    private fun finish(replyId: String) {
        if (pending?.replyId != replyId) return
        pending = null
        val text = tutorText(history.content(replyId))
        if (text.isEmpty()) {
            history.remove(replyId)
        } else {
            history.setContent(replyId, text, done = true)
            val id = chatId ?: return publish()
            viewModelScope.launch { runCatching { repo.saveChat(id, ChatRequests.save(model, history)) } }
        }
        publish()
    }

    private fun fail(replyId: String, reason: UiText) {
        if (pending?.replyId != replyId) return
        pending = null
        history.remove(replyId)
        _state.update { it.copy(error = reason) }
        publish()
    }

    private fun publish() {
        val thread = history.thread()
        _state.update {
            it.copy(
                messages = thread.filter { m -> m.isShownToStudent() },
                unanswered = thread.lastOrNull()?.role == "user",
                generating = pending != null,
            )
        }
    }

    private fun newId() = UUID.randomUUID().toString()

    private fun nowSeconds() = System.currentTimeMillis() / 1000
}
