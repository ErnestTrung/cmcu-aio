package com.ernestnguyen.cmcu.lms.data

import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebView
import com.ernestnguyen.cmcu.R
import com.ernestnguyen.cmcu.auth.SiteSignIn
import com.ernestnguyen.cmcu.lms.data.net.LMS_HOST
import com.ernestnguyen.cmcu.lms.data.net.LMS_URL
import com.ernestnguyen.cmcu.lms.data.net.LmsException
import com.ernestnguyen.cmcu.ui.common.UiText
import com.ernestnguyen.cmcu.ui.common.unreachable
import com.ernestnguyen.cmcu.ui.common.userText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.IOException

/** Where the website's login page sends everyone: Canvas's SAML login with the school's Microsoft tenant. */
private const val LOGIN_URL = "$LMS_URL/login/saml"

/** Tries to wait out the WebView's cookie store catching up with the redirect that carried the session. */
private const val CHECK_ATTEMPTS = 3
private const val CHECK_RETRY_MS = 500L

/**
 * Signs in to the LMS the way its website does: Canvas hands the WebView to Microsoft with a SAML
 * request, Microsoft posts the answer back, and Canvas sets its session cookie and redirects to
 * the dashboard. That redirect is never loaded; the app checks the cookie against the API instead.
 */
class LmsSignIn(private val session: LmsSession) : SiteSignIn {
    override val siteName = "LMS"
    override val displayName = R.string.site_lms

    override fun start(web: WebView, scope: CoroutineScope, finish: (failure: UiText?) -> Unit): SiteSignIn.Attempt {
        // Signing in anywhere else ends the app's Canvas session, and its leftover cookie keeps the next sign-in from taking.
        // Canvas sets its cookies host-only on "/", which is all this expires; Microsoft's stay, so it stays silent.
        val cookies = CookieManager.getInstance()
        cookies.getCookie(LMS_URL)?.split(';')?.forEach { cookies.setCookie(LMS_URL, "${it.substringBefore('=').trim()}=; Max-Age=0; Path=/") }
        web.loadUrl(LOGIN_URL)
        return object : SiteSignIn.Attempt {
            var check: Job? = null

            override fun intercept(url: Uri): Boolean {
                // Canvas's own login pages are part of the round trip; any other LMS page means it's over.
                if (url.host != LMS_HOST || url.path.orEmpty().startsWith("/login")) return false
                if (check == null) check = scope.launch { finish(confirm()) }
                return true
            }

            override fun cancel() {
                check?.cancel()
            }
        }
    }

    private suspend fun confirm(): UiText? {
        repeat(CHECK_ATTEMPTS) { attempt ->
            try {
                session.signIn()
                return null
            } catch (e: LmsException) {
                if (e.status != 401 || attempt == CHECK_ATTEMPTS - 1) return e.text
                delay(CHECK_RETRY_MS)
            } catch (e: IOException) {
                return e.userText(unreachable(R.string.site_lms))
            }
        }
        return null
    }
}
