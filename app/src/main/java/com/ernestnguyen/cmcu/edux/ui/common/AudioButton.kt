package com.ernestnguyen.cmcu.edux.ui.common

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.util.Base64
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.ernestnguyen.cmcu.R
import com.ernestnguyen.cmcu.edux.data.net.SITE_URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Play/pause for lesson narration and listening questions, which the server gives as WAV links. */
@Composable
fun AudioButton(url: String, label: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var player by remember(url) { mutableStateOf<MediaPlayer?>(null) }
    var playing by remember(url) { mutableStateOf(false) }
    var preparing by remember(url) { mutableStateOf(false) }
    var failed by remember(url) { mutableStateOf(false) }

    DisposableEffect(url) {
        onDispose {
            player?.release()
            player = null
        }
    }

    FilledTonalButton(
        modifier = modifier,
        enabled = !preparing,
        onClick = {
            val p = player
            when {
                p == null -> {
                    preparing = true
                    failed = false
                    scope.launch {
                        val source = runCatching { playableSource(context, url) }.getOrNull()
                        if (source == null) {
                            preparing = false
                            failed = true
                            return@launch
                        }
                        player = MediaPlayer().apply {
                            setAudioAttributes(
                                AudioAttributes.Builder()
                                    .setUsage(AudioAttributes.USAGE_MEDIA)
                                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                                    .build(),
                            )
                            setOnPreparedListener {
                                preparing = false
                                it.start()
                                playing = true
                            }
                            setOnCompletionListener { playing = false }
                            setOnErrorListener { mp, _, _ ->
                                preparing = false
                                playing = false
                                failed = true
                                mp.release()
                                player = null
                                true
                            }
                            setDataSource(source)
                            prepareAsync()
                        }
                    }
                }
                p.isPlaying -> {
                    p.pause()
                    playing = false
                }
                else -> {
                    p.start()
                    playing = true
                }
            }
        },
    ) {
        if (preparing) {
            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
        } else {
            Icon(if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, contentDescription = null)
        }
        Spacer(Modifier.width(8.dp))
        Text(if (failed) stringResource(R.string.audio_failed) else label)
    }
}

/** MediaPlayer can't read data: URIs or site-relative paths, so those are turned into a file or a full URL. */
private suspend fun playableSource(context: Context, url: String): String = when {
    url.startsWith("data:") -> withContext(Dispatchers.IO) {
        val file = File(context.cacheDir, "audio-${url.hashCode()}.wav")
        if (!file.exists()) file.writeBytes(Base64.decode(url.substringAfter("base64,"), Base64.DEFAULT))
        file.absolutePath
    }
    url.startsWith("/") -> SITE_URL + url
    else -> url
}
