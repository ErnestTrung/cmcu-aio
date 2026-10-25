package com.ernestnguyen.cmcu.edux.data

import android.net.Uri
import android.webkit.WebView
import com.ernestnguyen.cmcu.R
import com.ernestnguyen.cmcu.auth.SiteSignIn
import com.ernestnguyen.cmcu.edux.data.net.SITE_URL
import com.ernestnguyen.cmcu.ui.common.UiText
import com.ernestnguyen.cmcu.ui.common.unreachable
import com.ernestnguyen.cmcu.ui.common.userText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.IOException
import java.util.UUID

private const val TENANT = "67f466ec-d460-4f90-9465-f88465e460ef"
private const val CLIENT_ID = "1c0338c1-a2ee-451e-a10b-19888a7c47ee"
private const val CALLBACK_URL = "$SITE_URL/callback"

/**
 * Signs in to EduX the way its website's Microsoft button does, minus the website: the app sends
 * the WebView to EduX's own authorize URL, catches the code on its way back to /callback, and
 * swaps it for the session cookie itself. The site's `prompt=select_account` is left out so an
 * existing Microsoft session goes straight through without an account picker.
 */
class EduxSignIn(private val session: Session) : SiteSignIn {
    override val siteName = "EduX"
    override val displayName = R.string.site_edux

    override fun start(web: WebView, scope: CoroutineScope, finish: (failure: UiText?) -> Unit): SiteSignIn.Attempt {
        // The website makes its state up in the browser too; the server never checks it.
        val state = UUID.randomUUID().toString()
        web.loadUrl(authorizeUrl(state))
        return object : SiteSignIn.Attempt {
            var caught = false
            var exchange: Job? = null

            override fun intercept(url: Uri): Boolean {
                if (!url.toString().startsWith(CALLBACK_URL)) return false
                // The callback is never loaded: the website's page there would try the code itself.
                if (caught) return true
                caught = true
                val code = url.getQueryParameter("code")
                val error = url.getQueryParameter("error")
                when {
                    // Microsoft's descriptions run on with trace ids after the first line.
                    error != null -> finish(UiText.Raw(url.getQueryParameter("error_description")?.lineSequence()?.first() ?: error))
                    url.getQueryParameter("state") != state -> finish(UiText(R.string.signin_state_mismatch))
                    code == null -> finish(UiText(R.string.signin_no_code))
                    else -> exchange = scope.launch {
                        val failure = try {
                            session.signInWithMicrosoft(code, state)
                            null
                        } catch (e: IOException) {
                            e.userText(unreachable(R.string.site_edux))
                        }
                        finish(failure)
                    }
                }
                return true
            }

            override fun cancel() {
                exchange?.cancel()
            }
        }
    }

    private fun authorizeUrl(state: String): String =
        Uri.parse("https://login.microsoftonline.com/$TENANT/oauth2/v2.0/authorize").buildUpon()
            .appendQueryParameter("client_id", CLIENT_ID)
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("redirect_uri", CALLBACK_URL)
            .appendQueryParameter("scope", "openid profile email User.Read")
            .appendQueryParameter("state", state)
            .build()
            .toString()
}
