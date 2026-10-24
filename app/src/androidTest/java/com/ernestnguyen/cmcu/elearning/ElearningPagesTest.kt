package com.ernestnguyen.cmcu.elearning

import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.ernestnguyen.cmcu.elearning.data.net.SITE_URL
import com.ernestnguyen.cmcu.elearning.ui.PLAYER_BRIDGE
import com.ernestnguyen.cmcu.elearning.ui.playerPage
import com.ernestnguyen.cmcu.elearning.ui.signedInPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** The pages the app puts in front of the website, in a real WebView; the website's own pages are stood in for, so nothing goes online. */
@RunWith(AndroidJUnit4::class)
class ElearningPagesTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    /** A WebView that answers [url]'s requests with [page] and leaves everything else alone. */
    private fun web(url: String, page: String, setUp: WebView.() -> Unit): WebView {
        lateinit var web: WebView
        instrumentation.runOnMainSync {
            web = WebView(context).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                webViewClient = object : WebViewClient() {
                    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                        if (request.url.toString().substringBefore('?') == url) WebResourceResponse("text/html", "utf-8", page.byteInputStream()) else null
                }
                setUp()
            }
        }
        return web
    }

    private fun evaluate(web: WebView, script: String): String? {
        val result = LinkedBlockingQueue<String>()
        instrumentation.runOnMainSync { web.evaluateJavascript(script) { result.add(it) } }
        return result.poll(5, TimeUnit.SECONDS)
    }

    @Test
    fun theWebsiteFindsTheAppsSessionWhereItKeepsItsOwn() {
        val target = "$SITE_URL/learning/gene1003-1-1-26(n02)"
        val web = web(target, "<!DOCTYPE html><title>Learning</title>") {
            loadDataWithBaseURL("$SITE_URL/", signedInPage("eyJ.token", "$target?lesson=2339"), "text/html", "utf-8", null)
        }
        // The WebView reports the setup page as finished rather than the one it goes on to, so this asks the page where it is.
        val script = """[location.href, localStorage.getItem("token-lms"), localStorage.getItem("tenant-lms"), localStorage.getItem("oauth-login")].join(" ")"""
        var result: String? = null
        for (attempt in 1..40) {
            result = evaluate(web, script)
            if (result?.startsWith("\"$target") == true) break
            Thread.sleep(250)
        }
        assertEquals("\"$target?lesson=2339 eyJ.token 28 1\"", result)
        instrumentation.runOnMainSync { web.destroy() }
    }

    @Test
    fun thePlayersSlideChangesReachTheApp() {
        val received = LinkedBlockingQueue<String>()
        val player = "https://static.elearning.cmcu.edu.vn/static-lms/h5p-content/index.html"
        // Posts what the school's player posts up to the website's lecture page.
        val standIn = """
            <!DOCTYPE html><script>
            window.parent.postMessage({ type: "H5P_READY", totalSlides: 35 }, "*");
            window.parent.postMessage({ type: "SLIDE_CHANGED", slide: 3, totalSlides: 35 }, "*");
            window.parent.postMessage("something else", "*");
            </script>
        """.trimIndent()
        val web = web(player, standIn) {
            addJavascriptInterface(Bridge(received), PLAYER_BRIDGE)
            loadDataWithBaseURL("$SITE_URL/", playerPage("$player?t=1&slideFolder=static-lms/x"), "text/html", "utf-8", null)
        }
        assertEquals("""{"type":"H5P_READY","totalSlides":35}""", received.poll(30, TimeUnit.SECONDS))
        assertEquals("""{"type":"SLIDE_CHANGED","slide":3,"totalSlides":35}""", received.poll(5, TimeUnit.SECONDS))
        assertNull(received.poll(2, TimeUnit.SECONDS))
        instrumentation.runOnMainSync { web.destroy() }
    }

    class Bridge(private val received: LinkedBlockingQueue<String>) {
        @JavascriptInterface
        fun post(message: String) {
            received.add(message)
        }
    }
}
