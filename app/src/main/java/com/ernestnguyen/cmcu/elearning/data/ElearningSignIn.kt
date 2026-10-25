package com.ernestnguyen.cmcu.elearning.data

import android.net.Uri
import android.webkit.WebView
import com.ernestnguyen.cmcu.R
import com.ernestnguyen.cmcu.auth.SiteSignIn
import com.ernestnguyen.cmcu.elearning.data.net.SITE_URL
import com.ernestnguyen.cmcu.ui.common.UiText
import com.ernestnguyen.cmcu.ui.common.unreachable
import com.ernestnguyen.cmcu.ui.common.userText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.IOException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID

private const val MICROSOFT_TENANT = "67f466ec-d460-4f90-9465-f88465e460ef"

/** The website's app in the school's Microsoft tenant, as the API's /api/Home hands it to the website. */
internal const val MICROSOFT_CLIENT_ID = "43cd2e25-8762-41a1-9089-72490457c45a"

/** The website's MSAL redirect page, used since the school set Microsoft sign-in to redirect rather than a popup. */
internal const val MICROSOFT_REDIRECT_URL = "$SITE_URL/microsoft"

internal const val MICROSOFT_SCOPE = "openid profile email"
internal const val MICROSOFT_TOKEN_URL = "https://login.microsoftonline.com/$MICROSOFT_TENANT/oauth2/v2.0/token"

/**
 * Signs in to E-Learning the way the website's Microsoft button does, minus the website: the app
 * runs MSAL's round trip itself (an authorization code with PKCE), catches the code on its way to
 * the website's redirect page, redeems it for an ID token, and hands that to the API. The redirect
 * page is never loaded: its MSAL would try the code itself.
 */
class ElearningSignIn(private val session: ElearningSession) : SiteSignIn {
    override val siteName = "E-Learning"
    override val displayName = R.string.site_elearning

    override fun start(web: WebView, scope: CoroutineScope, finish: (failure: UiText?) -> Unit): SiteSignIn.Attempt {
        val state = UUID.randomUUID().toString()
        val verifier = codeVerifier()
        web.loadUrl(authorizeUrl(state, codeChallenge(verifier)))
        return object : SiteSignIn.Attempt {
            var caught = false
            var exchange: Job? = null

            override fun intercept(url: Uri): Boolean {
                if (!url.toString().startsWith(MICROSOFT_REDIRECT_URL)) return false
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
                            session.signInWithMicrosoft(code, verifier)
                            null
                        } catch (e: IOException) {
                            e.userText(unreachable(R.string.site_elearning))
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

    private fun authorizeUrl(state: String, challenge: String): String =
        Uri.parse("https://login.microsoftonline.com/$MICROSOFT_TENANT/oauth2/v2.0/authorize").buildUpon()
            .appendQueryParameter("client_id", MICROSOFT_CLIENT_ID)
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("redirect_uri", MICROSOFT_REDIRECT_URL)
            .appendQueryParameter("scope", MICROSOFT_SCOPE)
            .appendQueryParameter("state", state)
            .appendQueryParameter("nonce", UUID.randomUUID().toString())
            .appendQueryParameter("code_challenge", challenge)
            .appendQueryParameter("code_challenge_method", "S256")
            .build()
            .toString()
}

private val random = SecureRandom()

/** PKCE's secret half: 32 random bytes, base64url. */
internal fun codeVerifier(): String {
    val bytes = ByteArray(32).also(random::nextBytes)
    return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
}

/** PKCE's public half, as RFC 7636's S256 method makes it. */
internal fun codeChallenge(verifier: String): String {
    val hash = MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII))
    return Base64.getUrlEncoder().withoutPadding().encodeToString(hash)
}
