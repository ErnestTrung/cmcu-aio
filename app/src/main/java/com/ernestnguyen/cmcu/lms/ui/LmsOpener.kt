package com.ernestnguyen.cmcu.lms.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import com.ernestnguyen.cmcu.R
import com.ernestnguyen.cmcu.lms.LmsContainer
import com.ernestnguyen.cmcu.lms.data.LmsLink
import com.ernestnguyen.cmcu.lms.data.LmsRepository
import com.ernestnguyen.cmcu.ui.common.UiText
import com.ernestnguyen.cmcu.ui.common.noAppFor
import com.ernestnguyen.cmcu.ui.common.resolve
import com.ernestnguyen.cmcu.ui.common.userText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.io.IOException

/**
 * Opens LMS links from a screen: course files download and open in whatever app views them,
 * outside links go to the phone's browser, and the rest are [navigate]d to.
 */
@Stable
class LmsOpener(
    private val repo: LmsRepository,
    private val context: Context,
    private val scope: CoroutineScope,
    private val snackbar: SnackbarHostState,
    private val navigate: (LmsLink, title: String) -> Unit,
) {
    /** Ids of the files downloading right now. */
    var downloading by mutableStateOf(emptySet<String>())
        private set

    fun open(link: LmsLink, title: String = "") {
        when (link) {
            is LmsLink.File -> download(link.fileId)
            is LmsLink.External -> view(Intent(Intent.ACTION_VIEW, link.url.toUri()), UiText(R.string.common_no_app_for_link))
            else -> navigate(link, title)
        }
    }

    private fun download(fileId: String) {
        if (fileId in downloading) return
        downloading = downloading + fileId
        scope.launch {
            try {
                val download = repo.download(fileId)
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", download.file)
                val intent = Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, download.mimeType)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                view(intent, noAppFor(download.file.extension))
            } catch (e: IOException) {
                tell(e.userText(UiText(R.string.common_download_failed)))
            } finally {
                downloading = downloading - fileId
            }
        }
    }

    private fun view(intent: Intent, noApp: UiText) {
        try {
            context.startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            tell(noApp)
        }
    }

    private fun tell(message: UiText) {
        scope.launch { snackbar.showSnackbar(message.resolve(context)) }
    }
}

@Composable
fun rememberLmsOpener(app: LmsContainer, snackbar: SnackbarHostState, navigate: (LmsLink, title: String) -> Unit): LmsOpener {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentNavigate by rememberUpdatedState(navigate)
    return remember(app, context, scope, snackbar) {
        LmsOpener(app.repository, context, scope, snackbar) { link, title -> currentNavigate(link, title) }
    }
}
