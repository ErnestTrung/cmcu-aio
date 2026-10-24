package com.ernestnguyen.cmcu.lms.ui

import android.annotation.SuppressLint
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.viewinterop.AndroidView
import com.ernestnguyen.cmcu.lms.data.net.LMS_URL

/**
 * Canvas's rich content (assignment descriptions, pages) as the website shows it, in the app's
 * colours. It loads against the LMS, so its images and equation pictures come with the session
 * cookie. Tapped links go to [onLink] instead of opening in place.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun HtmlContent(html: String, modifier: Modifier = Modifier, onLink: (url: String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val dark = isSystemInDarkTheme()
    val page = remember(html, colors, dark) { htmlPage(html, colors, dark) }
    val currentOnLink by rememberUpdatedState(onLink)
    AndroidView(
        modifier = modifier,
        factory = { context ->
            WebView(context).apply {
                setBackgroundColor(android.graphics.Color.TRANSPARENT)
                // For embedded videos.
                settings.javaScriptEnabled = true
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                        if (!request.isForMainFrame) return false
                        currentOnLink(request.url.toString())
                        return true
                    }
                }
            }
        },
        update = { view ->
            if (view.tag != page) {
                view.tag = page
                view.loadDataWithBaseURL("$LMS_URL/", page, "text/html", "utf-8", null)
            }
        },
        onRelease = { it.destroy() },
    )
}

private fun htmlPage(body: String, colors: ColorScheme, dark: Boolean): String {
    // Teachers paste content with black text and white backgrounds baked in, which vanish in dark mode.
    val darkFixes = if (dark) "[style*=color] { color: inherit !important; } [style*=background] { background: transparent !important; }" else ""
    return """
        <!DOCTYPE html><html><head>
        <meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">
        <style>
        body { margin: 16px; font: 16px/1.5 sans-serif; color: ${colors.onSurface.css()}; background: transparent; overflow-wrap: break-word; }
        a { color: ${colors.primary.css()}; }
        img, video { max-width: 100%; height: auto; }
        iframe { max-width: 100%; }
        table { border-collapse: collapse; display: block; overflow-x: auto; }
        td, th { border: 1px solid ${colors.outlineVariant.css()}; padding: 4px 8px; }
        pre { white-space: pre-wrap; }
        $darkFixes
        </style></head><body>
    """.trimIndent() + body + "</body></html>"
}

private fun Color.css(): String = "#%06X".format(toArgb() and 0xFFFFFF)
