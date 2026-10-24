package com.ernestnguyen.cmcu.lms.data.net

import android.webkit.CookieManager
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl

/**
 * The WebView's cookies, seen from OkHttp. The LMS signs in through SAML in the sign-in WebView and
 * keeps the session in a cookie there, so the app's calls read it from the WebView, and hand back
 * the cookies Canvas renews so the WebView (and the app's LMS browser) stays signed in too.
 */
class WebViewCookieJar : CookieJar {
    override fun loadForRequest(url: HttpUrl): List<Cookie> =
        CookieManager.getInstance().getCookie(url.toString())
            ?.split(';')
            ?.mapNotNull { Cookie.parse(url, it.trim()) }
            .orEmpty()

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        val manager = CookieManager.getInstance()
        for (cookie in cookies) manager.setCookie(url.toString(), cookie.toString())
    }
}
