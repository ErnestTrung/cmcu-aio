package com.ernestnguyen.cmcu.auth

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.SystemClock
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.unit.dp
import com.ernestnguyen.cmcu.R
import com.ernestnguyen.cmcu.ui.common.Centered
import androidx.compose.runtime.snapshotFlow
import com.ernestnguyen.cmcu.ui.common.UiText
import com.ernestnguyen.cmcu.ui.common.appLocale
import com.ernestnguyen.cmcu.ui.common.joinedList
import com.ernestnguyen.cmcu.ui.common.resolve
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/** A sign-in page still showing after this long is waiting for the user; Microsoft's own hops move on sooner. */
private const val WAITING_PAGE_MS = 600L

/** A site that hasn't finished by now gets its page shown, whatever it is, so the user can see why. */
private const val STUCK_MS = 20_000L

/** A site that signs the app out again within this long of signing in isn't signed back in by itself. */
private const val RECENT_SIGN_IN_MS = 60_000L

/** When each site last signed in, so a session the site drops straight away can't loop through silent sign-ins. */
object SignInHistory {
    private val lastSignedIn = mutableMapOf<String, Long>()

    fun signedIn(site: SiteSignIn) {
        lastSignedIn[site.siteName] = SystemClock.elapsedRealtime()
    }

    fun signedInRecently(site: SiteSignIn): Boolean =
        lastSignedIn[site.siteName]?.let { SystemClock.elapsedRealtime() - it < RECENT_SIGN_IN_MS } == true

    /** Signing out on purpose isn't a site dropping its session. */
    fun clear() = lastSignedIn.clear()
}

/** Pages on these hosts are the sites' own; anything else mid-sign-in is Microsoft or the school asking the user something. */
private fun isSchoolSite(url: Uri) = url.host in setOf("iu.cmcu.edu.vn", "edux.cmcu.edu.vn", "lms.cmcu.edu.vn", "elearning.cmcu.edu.vn")

/** The sign-in WebView, and which site's [SiteSignIn.Attempt] its events go to. */
private class SignInDriver {
    var web by mutableStateOf<WebView?>(null)
    var attempt: SiteSignIn.Attempt? = null
    var waitingForUser by mutableStateOf(false)
    var stuck by mutableStateOf(false)
    var canGoBack by mutableStateOf(false)
    private var pagesStarted = 0

    val showWeb: Boolean get() = waitingForUser || stuck

    val client = object : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            val url = request.url
            if (attempt?.intercept(url) == true) return true
            if (url.scheme == "http" || url.scheme == "https") return false
            try {
                view.context.startActivity(Intent(Intent.ACTION_VIEW, url))
            } catch (e: ActivityNotFoundException) {
                // Nothing on the device handles this link; stay on the page.
            }
            return true
        }

        override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
            pagesStarted++
            val uri = Uri.parse(url)
            // Redirects don't always reach shouldOverrideUrlLoading.
            if (attempt?.intercept(uri) == true) {
                view.stopLoading()
                return
            }
            if (isSchoolSite(uri)) waitingForUser = false
        }

        override fun onPageFinished(view: WebView, url: String) {
            val uri = Uri.parse(url)
            attempt?.pageFinished(view, uri)
            if (isSchoolSite(uri) || (uri.scheme != "http" && uri.scheme != "https")) return
            val page = pagesStarted
            view.postDelayed({ if (page == pagesStarted) waitingForUser = true }, WAITING_PAGE_MS)
        }

        override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
            canGoBack = view.canGoBack()
        }
    }

    /** Runs one site's sign-in to the end; null on success, else why it failed. */
    suspend fun signIn(site: SiteSignIn, web: WebView): UiText? = coroutineScope {
        val scope = this
        // Time spent on a page waiting for the user doesn't count, so the timer restarts after each one.
        val stuckTimer = launch {
            snapshotFlow { waitingForUser }.collectLatest { waiting ->
                if (!waiting) {
                    delay(STUCK_MS)
                    stuck = true
                }
            }
        }
        try {
            suspendCancellableCoroutine { continuation ->
                val started = site.start(web, scope) { failure -> if (continuation.isActive) continuation.resume(failure) }
                attempt = started
                continuation.invokeOnCancellation { started.cancel() }
            }
        } finally {
            stuckTimer.cancel()
            attempt?.cancel()
            attempt = null
            stuck = false
            waitingForUser = false
        }
    }
}

/**
 * Signs in to [sites] one after another with the school's Microsoft account. The WebView stays
 * behind a progress screen unless a page needs the user, which is normally only Microsoft's own
 * sign-in the first time: after that every site goes straight through.
 *
 * [onFinished] runs once every site has been tried, whether or not they all worked. The screen
 * then shows what failed, with a way to try again, and with [onSkip] a way to carry on without.
 */
@SuppressLint("SetJavaScriptEnabled")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MicrosoftSignInScreen(
    sites: List<SiteSignIn>,
    modifier: Modifier = Modifier,
    onSkip: (() -> Unit)? = null,
    onFinished: () -> Unit = {},
) {
    val driver = remember { SignInDriver() }
    val currentOnFinished by rememberUpdatedState(onFinished)
    // Taken once: sites that sign in during the run shouldn't restart it.
    var pending by remember { mutableStateOf(sites) }
    var signingIn by remember { mutableStateOf<SiteSignIn?>(null) }
    var failures by remember { mutableStateOf<Map<SiteSignIn, UiText>>(emptyMap()) }
    // 0 holds the first run back until the user asks for it.
    var run by remember { mutableIntStateOf(if (sites.any(SignInHistory::signedInRecently)) 0 else 1) }

    LaunchedEffect(driver.web, run) {
        val web = driver.web ?: return@LaunchedEffect
        if (run == 0) return@LaunchedEffect
        val failed = mutableMapOf<SiteSignIn, UiText>()
        for (site in pending) {
            signingIn = site
            val failure = driver.signIn(site, web)
            if (failure == null) SignInHistory.signedIn(site) else failed[site] = failure
        }
        signingIn = null
        failures = failed
        pending = failed.keys.toList()
        web.loadUrl("about:blank")
        currentOnFinished()
    }

    BackHandler(enabled = driver.showWeb && driver.canGoBack) { driver.web?.goBack() }

    Scaffold(
        modifier = modifier,
        topBar = { if (driver.showWeb) TopAppBar(title = { Text(stringResource(R.string.signin_title)) }) },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { context ->
                    WebView(context).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.javaScriptCanOpenWindowsAutomatically = true
                        settings.setSupportMultipleWindows(false)
                        CookieManager.getInstance().setAcceptCookie(true)
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                        webViewClient = driver.client
                        driver.web = this
                    }
                },
                onRelease = { view ->
                    view.stopLoading()
                    view.destroy()
                },
            )
            if (!driver.showWeb) {
                Surface(Modifier.fillMaxSize()) {
                    val current = signingIn
                    when {
                        current != null -> Centered {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                CircularProgressIndicator()
                                Text(stringResource(R.string.signin_progress, stringResource(current.displayName)), style = MaterialTheme.typography.bodyLarge)
                            }
                        }
                        failures.isNotEmpty() -> Prompt(
                            failures.entries.map { (site, reason) ->
                                stringResource(R.string.signin_failed, stringResource(site.displayName), reason.resolve())
                            }.joinToString("\n\n"),
                            action = stringResource(R.string.common_try_again),
                            onClick = { run++ },
                            onSkip = onSkip,
                        )
                        run == 0 -> Prompt(
                            // Site names read mid-sentence ("the LMS"), and this one starts with them.
                            stringResource(R.string.signin_dropped, joinedList(pending.map { stringResource(it.displayName) }))
                                .replaceFirstChar { it.titlecase(appLocale()) },
                            action = stringResource(R.string.signin_again),
                            onClick = { run++ },
                            onSkip = onSkip,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Prompt(message: String, action: String, onClick: () -> Unit, onSkip: (() -> Unit)?) {
    Centered {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(message, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
            Button(onClick = onClick) { Text(action) }
            if (onSkip != null) TextButton(onClick = onSkip) { Text(stringResource(R.string.signin_not_now)) }
        }
    }
}
