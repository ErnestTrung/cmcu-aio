package com.ernestnguyen.cmcu.iu.portal

import android.net.Uri
import android.webkit.WebView
import com.ernestnguyen.cmcu.R
import com.ernestnguyen.cmcu.auth.SiteSignIn
import com.ernestnguyen.cmcu.ui.common.UiText
import com.ernestnguyen.cmcu.ui.common.unreachable
import com.ernestnguyen.cmcu.ui.common.userText
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val LOGIN_PATH = "/sinhvien/login/sinhvien"

/** Microsoft's redirect URI for the portal: the old portal's login page, which sets its `.Auth` cookie and sends the browser on. */
private const val MICROSOFT_RETURN_PATH = "/congthongtin/login.aspx"

/** Tries to wait out the WebView's cookie store catching up with the redirect that carried `.Auth`. */
private const val START_ATTEMPTS = 3
private const val START_RETRY_MS = 500L

/** The login page offers a password form too; this takes its Microsoft link instead. */
private const val FOLLOW_MICROSOFT_JS = """
(function () {
  var link = document.querySelector('a[href*="login.microsoftonline.com"]');
  if (link) location.href = link.href;
})();
"""

/**
 * Signs in to the student site the way its login page does: Microsoft sends the WebView back to the
 * old portal's login page, which sets `.Auth`, and the site's bridge turns that into a session.
 * The page the old portal moves on to is never loaded.
 */
class PortalSignIn(private val store: SessionStore, private val api: PortalApi) : SiteSignIn {
    override val siteName = "IU portal"
    override val displayName = R.string.site_portal

    override fun start(web: WebView, scope: CoroutineScope, finish: (failure: UiText?) -> Unit): SiteSignIn.Attempt {
        web.loadUrl(PORTAL_ORIGIN + LOGIN_PATH)
        return object : SiteSignIn.Attempt {
            var followedMicrosoft = false
            var check: Job? = null

            override fun intercept(url: Uri): Boolean {
                // Microsoft's return is part of the round trip; any other portal page after it means it's over.
                if (!followedMicrosoft || url.host != PORTAL_HOST || url.path.equals(MICROSOFT_RETURN_PATH, ignoreCase = true)) return false
                if (check == null) check = scope.launch { finish(startSession()) }
                return true
            }

            override fun pageFinished(web: WebView, url: Uri) {
                if (followedMicrosoft || url.host != PORTAL_HOST || url.path != LOGIN_PATH) return
                followedMicrosoft = true
                web.evaluateJavascript(FOLLOW_MICROSOFT_JS, null)
            }

            override fun cancel() {
                check?.cancel()
            }
        }
    }

    private suspend fun startSession(): UiText? {
        repeat(START_ATTEMPTS) { attempt ->
            try {
                api.startSession()
                store.save(Session(UUID.randomUUID().toString()))
                return null
            } catch (e: PortalException) {
                if (attempt == START_ATTEMPTS - 1) return e.text
                delay(START_RETRY_MS)
            } catch (e: IOException) {
                return e.userText(unreachable(R.string.site_portal))
            }
        }
        return null
    }
}
