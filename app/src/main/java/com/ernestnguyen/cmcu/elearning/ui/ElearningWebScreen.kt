package com.ernestnguyen.cmcu.elearning.ui

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.net.Uri
import android.net.http.SslError
import android.webkit.CookieManager
import android.webkit.SslErrorHandler
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.net.toUri
import com.ernestnguyen.cmcu.R
import com.ernestnguyen.cmcu.elearning.ElearningContainer
import com.ernestnguyen.cmcu.elearning.data.ExitBehavior
import com.ernestnguyen.cmcu.elearning.data.net.API_HOST
import com.ernestnguyen.cmcu.elearning.data.net.ELEARNING_HOST
import com.ernestnguyen.cmcu.elearning.data.net.SITE_URL
import com.ernestnguyen.cmcu.elearning.data.net.TENANT_ID
import com.ernestnguyen.cmcu.ui.common.UiText
import com.ernestnguyen.cmcu.ui.common.resolve
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonPrimitive

/** The website and the Microsoft pages it signs in again through when its session has run out. */
private fun staysInApp(url: Uri): Boolean {
    val host = url.host ?: return false
    return host == ELEARNING_HOST || host == API_HOST || host.endsWith(".elearning.cmcu.edu.vn") ||
        host.endsWith(".microsoftonline.com") || host == "login.live.com"
}

/**
 * The E-Learning website itself, signed in with the app's session: for quizzes and exams, which
 * are graded and timed, so they're left to the website's own pages rather than redone by the app,
 * and for anything else the app doesn't show itself.
 */
@SuppressLint("SetJavaScriptEnabled")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ElearningWebScreen(app: ElearningContainer, route: ElearningWebRoute, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var web by remember { mutableStateOf<WebView?>(null) }
    var title by remember { mutableStateOf(route.title) }
    var progress by remember { mutableIntStateOf(0) }
    var canGoBack by remember { mutableStateOf(false) }
    var confirmingLeave by remember { mutableStateOf(false) }
    var fileCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
    val pickFiles = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        fileCallback?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(result.resultCode, result.data))
        fileCallback = null
    }
    val exitBehavior = ExitBehavior.of(route.exitBehavior)
    val tell: (UiText) -> Unit = { message -> scope.launch { snackbar.showSnackbar(message.resolve(context)) } }
    // Leaving a started quiz can hand it in or leave its timer running, and the app's back skips the website's own warning.
    val leave: () -> Unit = {
        if (exitBehavior != null) {
            confirmingLeave = true
        } else {
            onBack()
        }
    }
    BackHandler(canGoBack) { web?.goBack() }
    BackHandler(!canGoBack && exitBehavior != null) { confirmingLeave = true }

    // The website reads its session from local storage, so it's put there before the page loads.
    LaunchedEffect(web) {
        val view = web ?: return@LaunchedEffect
        view.loadDataWithBaseURL("$SITE_URL/", signedInPage(app.session.freshToken(), route.url), "text/html", "utf-8", null)
    }

    if (confirmingLeave && exitBehavior != null) {
        AlertDialog(
            onDismissRequest = { confirmingLeave = false },
            title = { Text(stringResource(R.string.elearning_leave_quiz_title)) },
            text = { Text(stringResource(leaveWarning(exitBehavior))) },
            confirmButton = {
                TextButton(onClick = {
                    confirmingLeave = false
                    onBack()
                }) { Text(stringResource(R.string.exam_leave)) }
            },
            dismissButton = { TextButton(onClick = { confirmingLeave = false }) { Text(stringResource(R.string.elearning_stay)) } },
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = leave) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back)) }
                },
                actions = {
                    IconButton(onClick = { openInBrowser(context, (web?.url?.takeIf { it.startsWith("http") } ?: route.url).toUri(), tell) }) {
                        Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = stringResource(R.string.lms_open_in_browser))
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { viewContext ->
                    WebView(viewContext).apply {
                        fillParent()
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.mediaPlaybackRequiresUserGesture = false
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                                if (staysInApp(request.url)) return false
                                openInBrowser(view.context, request.url, tell)
                                return true
                            }

                            override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
                                if (app.missingIntermediate.explains(error)) handler.proceed() else handler.cancel()
                            }

                            override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
                                // The page that sets up the session goes in the history as about:blank; going back to it would only come straight forward again.
                                val history = view.copyBackForwardList()
                                canGoBack = history.getItemAtIndex(history.currentIndex - 1)?.url?.startsWith("http") == true
                            }
                        }
                        webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(view: WebView, newProgress: Int) {
                                progress = newProgress
                            }

                            override fun onReceivedTitle(view: WebView, pageTitle: String?) {
                                if (!pageTitle.isNullOrBlank() && !pageTitle.startsWith("http") && !pageTitle.startsWith("data:")) title = pageTitle
                            }

                            override fun onShowFileChooser(
                                view: WebView,
                                callback: ValueCallback<Array<Uri>>,
                                params: FileChooserParams,
                            ): Boolean {
                                fileCallback?.onReceiveValue(null)
                                fileCallback = callback
                                return try {
                                    pickFiles.launch(params.createIntent())
                                    true
                                } catch (e: ActivityNotFoundException) {
                                    fileCallback = null
                                    false
                                }
                            }
                        }
                        setDownloadListener { url, _, _, _, _ -> openInBrowser(context, url.toUri(), tell) }
                        web = this
                    }
                },
                onRelease = { view ->
                    view.stopLoading()
                    view.destroy()
                },
            )
            if (progress < 100) LinearProgressIndicator(progress = { progress / 100f }, Modifier.fillMaxWidth())
        }
    }
}

@StringRes
private fun leaveWarning(behavior: ExitBehavior): Int = when (behavior) {
    ExitBehavior.SubmitQuiz -> R.string.elearning_leave_submits
    ExitBehavior.ContinueTimer -> R.string.elearning_leave_timer_runs
    ExitBehavior.StopTimer -> R.string.elearning_leave_timer_stops
}

/**
 * A page on the website's origin that leaves the app's session where the website keeps its own
 * (the token, the school's tenant, and that it came from Microsoft) and then goes to [url].
 */
internal fun signedInPage(token: String?, url: String): String {
    // As JSON strings, with "</" broken up so nothing can close the script early.
    fun literal(text: String) = JsonPrimitive(text).toString().replace("</", "<\\/")
    val session = if (token == null) {
        """localStorage.removeItem("token-lms");"""
    } else {
        """localStorage.setItem("token-lms", ${literal(token)}); localStorage.setItem("oauth-login", "1");"""
    }
    return """
        <!DOCTYPE html>
        <script>
        try { $session localStorage.setItem("tenant-lms", ${literal(TENANT_ID)}); } catch (e) {}
        location.replace(${literal(url)});
        </script>
    """.trimIndent()
}
