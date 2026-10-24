package com.ernestnguyen.cmcu.edux

import android.content.Context
import com.ernestnguyen.cmcu.edux.data.EduxRepository
import com.ernestnguyen.cmcu.edux.data.HiddenSubjects
import com.ernestnguyen.cmcu.edux.data.Session
import com.ernestnguyen.cmcu.edux.data.chat.ChatSocket
import com.ernestnguyen.cmcu.edux.data.net.API_BASE_URL
import com.ernestnguyen.cmcu.edux.data.net.EduxApi
import com.ernestnguyen.cmcu.edux.data.net.FallbackDns
import com.ernestnguyen.cmcu.edux.data.net.PersistentCookieJar
import com.ernestnguyen.cmcu.edux.data.net.UnauthorizedInterceptor
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.create
import java.util.concurrent.TimeUnit

class EduxContainer(context: Context) {
    val json = Json {
        ignoreUnknownKeys = true
        // EduX sends null for fields it hasn't filled; fall back to the DTO defaults.
        coerceInputValues = true
        explicitNulls = false
    }

    private val cookies = PersistentCookieJar(context, json)

    private val http: OkHttpClient = OkHttpClient.Builder()
        .dns(FallbackDns(json))
        .cookieJar(cookies)
        .addInterceptor(UnauthorizedInterceptor { session.expire() })
        // The website's axios instance sends this on every call, and the server's CSRF check rejects requests without it.
        .addInterceptor { chain ->
            chain.proceed(chain.request().newBuilder().header("X-Requested-With", "XMLHttpRequest").build())
        }
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    private val api: EduxApi = api(http)

    // Test grading runs AI over essays before answering, well past the usual read timeout.
    private val slowApi: EduxApi = api(http.newBuilder().readTimeout(5, TimeUnit.MINUTES).build())

    val socket = ChatSocket(http, json)
    val session: Session = Session(context, api, cookies, socket, json)
    val repository = EduxRepository(api, slowApi, http, json)
    val hiddenSubjects = HiddenSubjects(context)

    private fun api(client: OkHttpClient): EduxApi = Retrofit.Builder()
        .baseUrl(API_BASE_URL)
        .client(client)
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
        .build()
        .create()
}
