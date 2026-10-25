package com.ernestnguyen.cmcu.elearning.ui

import android.annotation.SuppressLint
import android.content.pm.ActivityInfo
import android.os.SystemClock
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ernestnguyen.cmcu.R
import com.ernestnguyen.cmcu.elearning.ElearningContainer
import com.ernestnguyen.cmcu.elearning.data.Activity
import com.ernestnguyen.cmcu.elearning.data.LectureReport
import com.ernestnguyen.cmcu.elearning.data.LectureTracker
import com.ernestnguyen.cmcu.elearning.data.lecturePlayerUrl
import com.ernestnguyen.cmcu.elearning.data.net.ElearningJson
import com.ernestnguyen.cmcu.elearning.data.net.SITE_URL
import com.ernestnguyen.cmcu.ui.common.Centered
import com.ernestnguyen.cmcu.ui.common.UiText
import com.ernestnguyen.cmcu.ui.common.resolve
import com.ernestnguyen.cmcu.ui.common.unreachable
import com.ernestnguyen.cmcu.ui.common.userText
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import java.io.IOException

/** What the lecture player's page calls into the app as. */
internal const val PLAYER_BRIDGE = "CmcuLecture"

/** Tries at saving that a lecture is finished before asking the student to try again themselves. */
private const val FINISH_ATTEMPTS = 3

/**
 * Plays a lecture and saves the student's progress through it, standing in for the website's
 * lecture page: the school's own player plays the slides and voiceover (and the quizzes between
 * them), and this saves each slide change it reports exactly as the website's page would.
 */
class LectureViewModel(app: ElearningContainer, private val route: ElearningLectureRoute) : ViewModel() {
    data class State(val playerUrl: String? = null, val loading: Boolean = true, val error: UiText? = null)

    /** Something for the snackbar; [retry] offers saving the finish again. */
    data class Notice(val message: UiText, val retry: Boolean = false)

    private val repo = app.repository
    private val item = route.item

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state

    private val _notices = Channel<Notice>(Channel.BUFFERED)
    val notices: Flow<Notice> = _notices.receiveAsFlow()

    /** The player's messages, in order, as the JSON its page passes on. */
    private val messages = Channel<String>(Channel.UNLIMITED)
    private var tracker = LectureTracker(SystemClock.elapsedRealtime())
    private var sessionStarted = false
    private var progressFailing = false
    private var unsavedFinish: LectureReport.Finished? = null

    init {
        load()
        viewModelScope.launch {
            for (message in messages) handle(message)
        }
    }

    fun load() {
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            _state.value = try {
                val content = repo.itemContent(route.courseCode, route.itemId)
                val folder = content.content?.takeIf(String::isNotBlank)
                when {
                    !content.viewable -> State(loading = false, error = UiText(R.string.elearning_lecture_not_open))
                    folder == null -> State(loading = false, error = UiText(R.string.elearning_lecture_no_slides))
                    else -> {
                        if (!sessionStarted) {
                            sessionStarted = true
                            repo.log(item, Activity.StartSession)
                        }
                        State(lecturePlayerUrl(folder, content.metaData, route.completed, System.currentTimeMillis()), loading = false)
                    }
                }
            } catch (e: IOException) {
                State(loading = false, error = e.userText(unreachable(R.string.site_elearning)))
            }
        }
    }

    /** The player is opening, so the website's settling time starts again, as it does each time its lecture page opens. */
    fun playerOpened() {
        tracker = LectureTracker(SystemClock.elapsedRealtime())
    }

    /** A message the player posted to its page, as JSON. Comes on the WebView's own thread. */
    fun playerMessage(json: String) {
        messages.trySend(json)
    }

    fun retryFinish() {
        val finish = unsavedFinish ?: return
        viewModelScope.launch { saveFinish(finish) }
    }

    private suspend fun handle(json: String) {
        val message = runCatching { ElearningJson.parseToJsonElement(json) as JsonObject }.getOrNull() ?: return
        if ((message["type"] as? JsonPrimitive)?.contentOrNull != "SLIDE_CHANGED") return
        val slide = message.number("slide") ?: return
        val total = message.number("totalSlides") ?: return
        when (val report = tracker.slideChanged(slide, total, SystemClock.elapsedRealtime())) {
            is LectureReport.Progress -> saveProgress(report)
            is LectureReport.Finished -> saveFinish(report)
            null -> Unit
        }
    }

    private suspend fun saveProgress(report: LectureReport.Progress) {
        try {
            repo.saveProgressAsync(item, report.percent, completed = null, slide = report.slide.toString()).await()
            progressFailing = false
        } catch (e: IOException) {
            // Each slide saves again, so saying it once is enough until one gets through.
            if (!progressFailing) _notices.trySend(Notice(UiText(R.string.elearning_progress_failed, e.userText(UiText(R.string.elearning_no_answer)))))
            progressFailing = true
        }
    }

    private suspend fun saveFinish(report: LectureReport.Finished) {
        repeat(FINISH_ATTEMPTS) { attempt ->
            try {
                repo.saveProgressAsync(item, 100, completed = true, slide = report.lastSlide.toString()).await()
                unsavedFinish = null
                _notices.trySend(Notice(UiText(R.string.elearning_lecture_finished)))
                return
            } catch (e: IOException) {
                if (attempt == FINISH_ATTEMPTS - 1) {
                    unsavedFinish = report
                    _notices.trySend(Notice(UiText(R.string.elearning_finish_failed, e.userText(UiText(R.string.elearning_no_answer))), retry = true))
                } else {
                    delay(2_000L * (attempt + 1))
                }
            }
        }
    }

    override fun onCleared() {
        if (sessionStarted) repo.log(item, Activity.EndSession)
    }

    private fun JsonObject.number(key: String): Int? = (get(key) as? JsonPrimitive)?.doubleOrNull?.toInt()
}

@Composable
fun LectureScreen(app: ElearningContainer, route: ElearningLectureRoute, onBack: () -> Unit, onOpenWebsite: () -> Unit) {
    val vm = viewModel(key = route.itemId) { LectureViewModel(app, route) }
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    val tryAgain = stringResource(R.string.common_try_again)
    LaunchedEffect(vm) {
        vm.notices.collect { notice ->
            val result = snackbar.showSnackbar(
                notice.message.resolve(context),
                actionLabel = if (notice.retry) tryAgain else null,
                withDismissAction = notice.retry,
                duration = if (notice.retry) SnackbarDuration.Indefinite else SnackbarDuration.Short,
            )
            if (result == SnackbarResult.ActionPerformed) vm.retryFinish()
        }
    }
    KeepAlive(app)
    LectureWindow()

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        val url = state.playerUrl
        val error = state.error
        when {
            url != null -> key(url) { LecturePlayer(url, onOpened = vm::playerOpened, onMessage = vm::playerMessage) }
            error != null -> Surface(Modifier.fillMaxSize()) {
                Centered {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(error.resolve(), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
                        TextButton(onClick = vm::load) { Text(stringResource(R.string.common_try_again)) }
                        TextButton(onClick = onOpenWebsite) { Text(stringResource(R.string.elearning_open_website)) }
                    }
                }
            }
            else -> Centered { CircularProgressIndicator() }
        }
        FilledTonalIconButton(
            onClick = onBack,
            modifier = Modifier.align(Alignment.TopStart).padding(8.dp),
            colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = Color.Black.copy(alpha = 0.4f), contentColor = Color.White),
        ) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back))
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
    }
}

/** Slides are landscape, so the lecture takes the whole screen sideways, and keeps it on while the voiceover plays. */
@Composable
private fun LectureWindow() {
    val activity = LocalActivity.current ?: return
    val view = LocalView.current
    DisposableEffect(activity, view) {
        activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        val bars = WindowCompat.getInsetsController(activity.window, view)
        bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        bars.hide(WindowInsetsCompat.Type.systemBars())
        view.keepScreenOn = true
        onDispose {
            view.keepScreenOn = false
            bars.show(WindowInsetsCompat.Type.systemBars())
            // Turning sideways recreates the activity, and the lecture's next composition asks for landscape again.
            if (!activity.isChangingConfigurations) activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }
}

/**
 * The school's lecture player, in a page that stands where the website's lecture page would be
 * as its parent: the player posts its slide changes up to it, and the page passes them on.
 */
@Composable
private fun LecturePlayer(url: String, onOpened: () -> Unit, onMessage: (String) -> Unit) {
    val currentOnMessage by rememberUpdatedState(onMessage)
    var web by remember { mutableStateOf<WebView?>(null) }
    // Leaving the app pauses the lecture, voiceover and all.
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { web?.onPause() }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { web?.onResume() }
    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { context ->
            WebView(context).apply {
                fillParent()
                onOpened()
                openLecture(url) { currentOnMessage(it) }
                web = this
            }
        },
        onRelease = { view ->
            view.stopLoading()
            view.destroy()
        },
    )
}

/** Sets this WebView up as the lecture player's page, and opens the player at [url] in it. */
@SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
private fun WebView.openLecture(url: String, onMessage: (String) -> Unit) {
    setBackgroundColor(android.graphics.Color.BLACK)
    settings.javaScriptEnabled = true
    settings.domStorageEnabled = true
    // The player starts each slide's voiceover itself, long after the tap that started the lecture.
    settings.mediaPlaybackRequiresUserGesture = false
    webChromeClient = WebChromeClient()
    webViewClient = object : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            // The page itself never moves on; a link out of the lecture opens in the browser instead.
            if (!request.isForMainFrame) return false
            openInBrowser(view.context, request.url)
            return true
        }
    }
    addJavascriptInterface(PlayerBridge(onMessage), PLAYER_BRIDGE)
    loadDataWithBaseURL("$SITE_URL/", playerPage(url), "text/html", "utf-8", null)
}

private class PlayerBridge(private val onMessage: (String) -> Unit) {
    @JavascriptInterface
    fun post(message: String) = onMessage(message)
}

/**
 * The player's parent page. It has the website's origin, as the website's lecture page does. The
 * frame is left without `allowfullscreen`: the player asks for full screen as a lecture starts,
 * which the screen already is, and the website takes the student out of the lecture once full
 * screen ends.
 */
internal fun playerPage(playerUrl: String): String = """
    <!DOCTYPE html>
    <html>
    <head>
    <meta name="viewport" content="width=device-width,initial-scale=1">
    <style>html,body{margin:0;height:100%;background:#000;overflow:hidden}iframe{display:block;border:0;width:100%;height:100%}</style>
    </head>
    <body>
    <iframe src="${playerUrl.replace("&", "&amp;").replace("\"", "&quot;")}" allow="autoplay"></iframe>
    <script>
    window.addEventListener("message", function (event) {
      var data = event.data;
      if (data && typeof data === "object" && typeof data.type === "string") $PLAYER_BRIDGE.post(JSON.stringify(data));
    });
    </script>
    </body>
    </html>
""".trimIndent()
