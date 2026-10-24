package com.ernestnguyen.cmcu.lms

import android.content.Context
import com.ernestnguyen.cmcu.edux.data.net.FallbackDns
import com.ernestnguyen.cmcu.lms.data.LmsRepository
import com.ernestnguyen.cmcu.lms.data.LmsSession
import com.ernestnguyen.cmcu.lms.data.net.LmsApi
import com.ernestnguyen.cmcu.lms.data.net.LmsJson
import com.ernestnguyen.cmcu.lms.data.net.UnauthenticatedInterceptor
import com.ernestnguyen.cmcu.lms.data.net.WebViewCookieJar
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit

class LmsContainer(context: Context) {
    private val http: OkHttpClient = OkHttpClient.Builder()
        // lms.cmcu.edu.vn has the same DNSSEC trouble as EduX's hosts.
        .dns(FallbackDns(LmsJson))
        .cookieJar(WebViewCookieJar())
        .addInterceptor(UnauthenticatedInterceptor { session.expire() })
        // Canvas only leaves the while(1); guard off JSON for its own pages' XHRs, which send this.
        .addInterceptor { chain ->
            chain.proceed(chain.request().newBuilder().header("X-Requested-With", "XMLHttpRequest").build())
        }
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    private val api = LmsApi(http, LmsJson)

    val session = LmsSession(context, api, LmsJson)
    val repository = LmsRepository(api, http, File(context.cacheDir, "lms"))
}
