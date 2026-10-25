package com.ernestnguyen.cmcu.lms.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ernestnguyen.cmcu.R
import com.ernestnguyen.cmcu.lms.data.SubmissionStatus
import com.ernestnguyen.cmcu.ui.common.LoadingState
import com.ernestnguyen.cmcu.ui.common.MessageState
import com.ernestnguyen.cmcu.ui.common.UiText
import com.ernestnguyen.cmcu.ui.common.resolve
import com.ernestnguyen.cmcu.ui.common.unreachable
import com.ernestnguyen.cmcu.ui.common.userText
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.IOException

/** What a screen about one thing is showing: the thing, plus whether it's loading or failed to. */
data class LoadableItem<T : Any>(val item: T? = null, val loading: Boolean = true, val error: UiText? = null)

/** [com.ernestnguyen.cmcu.ui.common.ListViewModel] for a single thing. */
abstract class ItemViewModel<T : Any> : ViewModel() {
    private val _state = MutableStateFlow(LoadableItem<T>())
    val state: StateFlow<LoadableItem<T>> = _state

    protected abstract suspend fun fetch(): T

    fun load() {
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            _state.value = try {
                LoadableItem(fetch(), loading = false)
            } catch (e: IOException) {
                _state.value.copy(loading = false, error = e.userText(unreachable(R.string.site_lms)))
            }
        }
    }

    /** Loads the first time; after that refreshes behind what's on screen, e.g. on returning to it. */
    fun refresh() {
        if (_state.value.item == null) return load()
        viewModelScope.launch {
            runCatching { fetch() }.onSuccess { item -> _state.update { it.copy(item = item, error = null) } }
        }
    }
}

@Composable
fun <T : Any> ItemBody(state: LoadableItem<T>, onRetry: () -> Unit, modifier: Modifier, content: @Composable (T) -> Unit) {
    val item = state.item
    when {
        item != null -> content(item)
        state.error != null -> MessageState(state.error.resolve(), modifier, onRetry = onRetry)
        else -> LoadingState(modifier)
    }
}

@Composable
fun StatusChip(status: SubmissionStatus, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val (container, content) = when (status.tone) {
        SubmissionStatus.Tone.Bad -> colors.errorContainer to colors.onErrorContainer
        SubmissionStatus.Tone.Good -> colors.primaryContainer to colors.onPrimaryContainer
        SubmissionStatus.Tone.Neutral -> colors.surfaceContainerHighest to colors.onSurfaceVariant
    }
    Surface(modifier, shape = MaterialTheme.shapes.small, color = container, contentColor = content) {
        Text(status.label.resolve(), Modifier.padding(horizontal = 8.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
fun SectionHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 4.dp),
    )
}
