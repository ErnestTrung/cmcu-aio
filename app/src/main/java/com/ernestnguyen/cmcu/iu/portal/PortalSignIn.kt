package com.ernestnguyen.cmcu.iu.portal

import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebView
import com.ernestnguyen.cmcu.R
import com.ernestnguyen.cmcu.auth.SiteSignIn
import com.ernestnguyen.cmcu.ui.common.UiText
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The login page's Microsoft button: sets the `iu_ms_state` cookie and sends the browser to Microsoft. */
private const val MICROSOFT_START_PATH = "/sinhvien/api/auth/microsoft/start"

/** Microsoft returns here with `code`, and the page redirects to the site's callback, which sets [SESSION_COOKIE]. */
private const val LOGIN_PATH = "/sinhvien/login/sinhvien"
private const val MICROSOFT_AUTH_PREFIX = "/sinhvien/api/auth/microsoft/"

/** The session itself (signed JSON holding the backend's tokens), 7 days; the old bridge also set `iu_session`. */
private const val SESSION_COOKIE = "iu_user"

/** Tries to wait out the WebView's cookie store catching up with the redirect that carried the session cookie. */
private const val START_ATTEMPTS = 3
private const val START_RETRY_MS = 500L

/**
 * Signs in to the student site the way its login page's Microsoft button does: the site's own
 * authorize round trip, whose callback sets the session cookie and sends the browser on. The page it
 * sends the browser to is never loaded.
 */
class PortalSignIn(private val store: SessionStore) : SiteSignIn {
    override val siteName = "IU portal"
    override val displayName = R.string.site_portal

    override fun start(web: WebView, scope: CoroutineScope, finish: (failure: UiText?) -> Unit): SiteSignIn.Attempt {
        val oldSession = sessionCookie()
        web.loadUrl(PORTAL_ORIGIN + MICROSOFT_START_PATH)
        return object : SiteSignIn.Attempt {
            var check: Job? = null

            override fun intercept(url: Uri): Boolean {
                if (url.host == "login.microsoftonline.com" && url.getQueryParameter("prompt") != null) {
                    // The site asks for the account picker every time; without it a WebView signed in to Microsoft goes straight through.
                    val noPrompt = url.buildUpon().clearQuery()
                    url.queryParameterNames.filter { it != "prompt" }.forEach { noPrompt.appendQueryParameter(it, url.getQueryParameter(it)) }
                    // Posted: the caller may stop loading after this returns.
                    web.post { web.loadUrl(noPrompt.build().toString()) }
                    return true
                }
                val path = url.path.orEmpty()
                val roundTrip = path.startsWith(MICROSOFT_AUTH_PREFIX) || (path == LOGIN_PATH && url.getQueryParameter("code") != null)
                if (url.host != PORTAL_HOST || roundTrip) return false
                if (check == null) check = scope.launch { finish(result(url, oldSession)) }
                return true
            }

            override fun cancel() {
                check?.cancel()
            }
        }
    }

    /** [url] is where the callback sent the browser: back to the login page with `sso_error` (e.g. `ms_not_registered`), or on into the site. */
    private suspend fun result(url: Uri, oldSession: String?): UiText? {
        url.getQueryParameter("sso_error")?.let { return UiText.Raw(it) }
        repeat(START_ATTEMPTS) {
            val session = sessionCookie()
            if (session != null && session != oldSession) {
                store.save(Session(UUID.randomUUID().toString()))
                return null
            }
            delay(START_RETRY_MS)
        }
        return UiText(R.string.portal_error_rejected)
    }

    private fun sessionCookie(): String? = CookieManager.getInstance().getCookie("$PORTAL_ORIGIN/sinhvien/")
        ?.split(';')?.map { it.trim() }?.firstOrNull { it.startsWith("$SESSION_COOKIE=") }
}
