package com.ernestnguyen.cmcu.ui.common

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.IOException

/** Loads a list once, keeping the old rows on screen while a refresh runs. [site] fills the offline message. */
abstract class ListViewModel<T>(@param:StringRes private val site: Int) : ViewModel() {
    private val _state = MutableStateFlow(Loadable<T>())
    val state: StateFlow<Loadable<T>> = _state

    protected abstract suspend fun fetch(): List<T>

    fun load() {
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            _state.value = try {
                Loadable(fetch(), loading = false)
            } catch (e: IOException) {
                _state.value.copy(loading = false, error = e.userText(unreachable(site)))
            }
        }
    }

    /** Loads the first time; after that refreshes behind the current rows, e.g. on returning to the screen. */
    fun refresh() {
        if (_state.value.items.isEmpty()) return load()
        viewModelScope.launch {
            runCatching { fetch() }.onSuccess { items -> _state.update { it.copy(items = items, error = null) } }
        }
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
        state.items.isEmpty() && state.error != null -> MessageState(state.error.resolve(), modifier, onRetry = onRefresh)
        else -> PullToRefreshBox(isRefreshing = state.loading, onRefresh = onRefresh, modifier = modifier.fillMaxSize()) {
            if (state.items.isEmpty() && !showRowsWhenEmpty) {
                MessageState(empty)
            } else {
                LazyColumn(Modifier.fillMaxSize(), contentPadding = contentPadding, content = rows)
            }
        }
    }
}
