package com.ernestnguyen.cmcu.ui.common

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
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
    Centered(modifier) { LoadingLogo() }
}

/** The app's spinner: the university's logo, pulsing. Tinted, so inside a button pass the button's content colour. */
@Composable
fun LoadingLogo(modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.primary) {
    val pulse by rememberInfiniteTransition(label = "loading").animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse),
        label = "pulse",
    )
    LogoMark(
        // A caller's size comes first in the chain, so it wins over the default.
        modifier.width(56.dp)
            .semantics { progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate }
            .graphicsLayer {
                alpha = pulse
                scaleX = 0.85f + 0.15f * pulse
                scaleY = scaleX
            },
        color,
    )
}

/** Pull to refresh, with the logo in the indicator: fading in as it's pulled, then pulsing while it refreshes. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RefreshBox(isRefreshing: Boolean, onRefresh: () -> Unit, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val state = rememberPullToRefreshState()
    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = onRefresh,
        modifier = modifier,
        state = state,
        indicator = {
            PullToRefreshDefaults.IndicatorBox(state, isRefreshing, Modifier.align(Alignment.TopCenter)) {
                if (isRefreshing) {
                    LoadingLogo(Modifier.size(26.dp))
                } else {
                    LogoMark(Modifier.size(26.dp).graphicsLayer { alpha = state.distanceFraction.coerceIn(0f, 1f) }, MaterialTheme.colorScheme.primary)
                }
            }
        },
        content = content,
    )
}

@Composable
private fun LogoMark(modifier: Modifier, color: Color) {
    Image(painterResource(R.drawable.logo_icon), contentDescription = null, modifier = modifier, colorFilter = ColorFilter.tint(color))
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
