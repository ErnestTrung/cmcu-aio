package com.ernestnguyen.cmcu.edux.data.net

import com.ernestnguyen.cmcu.R
import com.ernestnguyen.cmcu.ui.common.UiText
import com.ernestnguyen.cmcu.ui.common.UserFacingException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.Interceptor
import okhttp3.Response
import retrofit2.HttpException

/** A failed EduX call, with the server's own explanation when it gave one. */
class ApiException(val status: Int, text: UiText) : UserFacingException(text)

/** Runs an API call, turning HTTP errors into [ApiException]s that carry the server's `detail`/`message`. */
suspend fun <T> apiCall(json: Json, block: suspend () -> T): T = try {
    block()
} catch (e: HttpException) {
    val body = e.response()?.errorBody()?.string().orEmpty()
    val reason = runCatching { json.parseToJsonElement(body) as JsonObject }.getOrNull()
        ?.let { (it["detail"] as? JsonPrimitive ?: it["message"] as? JsonPrimitive)?.content }
    throw ApiException(e.code(), reason?.let(UiText::Raw) ?: UiText(R.string.edux_error_status, e.code()))
}

fun <T> Envelope<T>.require(): T =
    data ?: throw ApiException(code?.toIntOrNull() ?: 0, message?.let(UiText::Raw) ?: UiText(R.string.edux_error_empty))

/** Some endpoints wrap their payload in `data`, others don't. */
fun JsonElement.unwrapData(): JsonElement = (this as? JsonObject)?.get("data")?.takeIf { it is JsonObject } ?: this

/** Signs the app out when the session cookie stops working, like the website's axios interceptor. */
class UnauthorizedInterceptor(private val onUnauthorized: () -> Unit) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val response = chain.proceed(chain.request())
        // A 401 from a login attempt just means a wrong password.
        if (response.code == 401 && "/auth/" !in chain.request().url.encodedPath) onUnauthorized()
        return response
    }
}
