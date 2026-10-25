package com.ernestnguyen.cmcu.elearning.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.ViewGroup
import android.webkit.WebView
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.ernestnguyen.cmcu.R
import com.ernestnguyen.cmcu.elearning.ElearningContainer
import com.ernestnguyen.cmcu.elearning.data.ElearningRepository
import com.ernestnguyen.cmcu.ui.common.UiText
import com.ernestnguyen.cmcu.ui.common.noAppFor
import com.ernestnguyen.cmcu.ui.common.resolve
import com.ernestnguyen.cmcu.ui.common.userText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.io.IOException

/** Sends the website's heartbeats while this screen is in front, as an open page of the website would. */
@Composable
fun KeepAlive(app: ElearningContainer) {
    val scope = rememberCoroutineScope()
    LifecycleResumeEffect(app) {
        val job = scope.launch { app.repository.keepAlive() }
        onPauseOrDispose { job.cancel() }
    }
}

/**
 * Sizes a WebView in an AndroidView to fill it. AndroidView leaves views at wrap_content, and a
 * WebView left that way lays its pages out as if the screen were zero pixels tall, so anything
 * sized to the screen (the lecture player's frame, the website's full-height pages) collapses.
 */
fun WebView.fillParent() {
    layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
}

/** Opens [url] in the phone's browser, or says why it couldn't. */
fun openInBrowser(context: Context, url: Uri, onFailure: (UiText) -> Unit = {}) {
    if (url.scheme != "http" && url.scheme != "https") return onFailure(UiText(R.string.common_link_unsupported))
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, url))
    } catch (e: ActivityNotFoundException) {
        onFailure(UiText(R.string.common_no_app_for_link))
    }
}

/** Downloads course files and opens them in whichever app views them, as the LMS's files open. */
@Stable
class FileOpener(
    private val repo: ElearningRepository,
    private val context: Context,
    private val scope: CoroutineScope,
    private val snackbar: SnackbarHostState,
) {
    /** Addresses of the files downloading right now. */
    var downloading by mutableStateOf(emptySet<String>())
        private set

    fun open(url: String, mimeType: String) {
        if (url in downloading) return
        downloading = downloading + url
        scope.launch {
            try {
                val download = repo.download(url, mimeType)
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", download.file)
                val intent = Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, download.mimeType)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                try {
                    context.startActivity(intent)
                } catch (e: ActivityNotFoundException) {
                    tell(noAppFor(download.file.extension))
                }
            } catch (e: IOException) {
                tell(e.userText(UiText(R.string.common_download_failed)))
            } finally {
                downloading = downloading - url
            }
        }
    }

    private fun tell(message: UiText) {
        scope.launch { snackbar.showSnackbar(message.resolve(context)) }
    }
}

@Composable
fun rememberFileOpener(app: ElearningContainer, snackbar: SnackbarHostState): FileOpener {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    return remember(app, context, scope, snackbar) { FileOpener(app.repository, context, scope, snackbar) }
}
