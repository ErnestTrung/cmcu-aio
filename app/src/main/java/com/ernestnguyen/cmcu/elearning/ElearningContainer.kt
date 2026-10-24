package com.ernestnguyen.cmcu.elearning

import android.content.Context
import com.ernestnguyen.cmcu.edux.data.net.FallbackDns
import com.ernestnguyen.cmcu.elearning.data.ElearningRepository
import com.ernestnguyen.cmcu.elearning.data.ElearningSession
import com.ernestnguyen.cmcu.elearning.data.net.ElearningApi
import com.ernestnguyen.cmcu.elearning.data.net.ElearningJson
import com.ernestnguyen.cmcu.elearning.data.net.MissingIntermediate
import com.ernestnguyen.cmcu.elearning.data.net.SignedInElsewhereInterceptor
import com.ernestnguyen.cmcu.elearning.data.net.SiteHeadersInterceptor
import com.ernestnguyen.cmcu.elearning.data.net.TokenAuthenticator
import com.ernestnguyen.cmcu.lms.data.net.WebViewCookieJar
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit

class ElearningContainer(context: Context) {
    /** Outlives screens, so a progress save or log entry started as one closes still gets sent. */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val http: OkHttpClient = OkHttpClient.Builder()
        // E-Learning's hosts are under cmcu.edu.vn too, with the same DNSSEC trouble as EduX's.
        .dns(FallbackDns(ElearningJson))
        // The refresh token is a cookie on the API's host; in the WebView's store, the website screen can refresh with it too.
        .cookieJar(WebViewCookieJar())
        .addInterceptor(SignedInElsewhereInterceptor { session.expire() })
        .addInterceptor(SiteHeadersInterceptor { session.accessToken })
        .authenticator(TokenAuthenticator(refreshed = { session.refreshed(it) }, rejected = { session.expire() }))
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    private val api = ElearningApi(http, ElearningJson)

    val session = ElearningSession(context, api, ElearningJson)
    val repository = ElearningRepository(api, session, http, File(context.cacheDir, "elearning"), scope)
    val missingIntermediate = MissingIntermediate(context.applicationContext)
}
