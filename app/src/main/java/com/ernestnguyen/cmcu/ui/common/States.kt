package com.ernestnguyen.cmcu.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ernestnguyen.cmcu.R

/** What a list screen is showing: the rows, plus whether they're loading or failed to. */
data class Loadable<T>(val items: List<T> = emptyList(), val loading: Boolean = true, val error: UiText? = null)

@Composable
fun Centered(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) { content() }
}

@Composable
fun LoadingState(modifier: Modifier = Modifier) {
    Centered(modifier) { CircularProgressIndicator() }
}

@Composable
fun MessageState(message: String, modifier: Modifier = Modifier, onRetry: (() -> Unit)? = null) {
    Centered(modifier) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(message, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
            if (onRetry != null) TextButton(onClick = onRetry) { Text(stringResource(R.string.common_try_again)) }
        }
    }
}
