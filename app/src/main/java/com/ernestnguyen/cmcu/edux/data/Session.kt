package com.ernestnguyen.cmcu.edux.data

import android.content.Context
import androidx.core.content.edit
import com.ernestnguyen.cmcu.R
import com.ernestnguyen.cmcu.edux.data.chat.ChatSocket
import com.ernestnguyen.cmcu.edux.data.net.ApiException
import com.ernestnguyen.cmcu.edux.data.net.EduxApi
import com.ernestnguyen.cmcu.edux.data.net.MicrosoftCode
import com.ernestnguyen.cmcu.edux.data.net.PersistentCookieJar
import com.ernestnguyen.cmcu.edux.data.net.User
import com.ernestnguyen.cmcu.edux.data.net.apiCall
import com.ernestnguyen.cmcu.edux.data.net.unwrapData
import com.ernestnguyen.cmcu.ui.common.UiText
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.io.IOException

/**
 * Who's signed in. EduX's login lives in a cookie; the user is cached beside it so the app opens
 * straight onto the student's subjects and only re-checks the session in the background.
 */
class Session(
    context: Context,
    private val api: EduxApi,
    private val cookies: PersistentCookieJar,
    private val socket: ChatSocket,
    private val json: Json,
) {
    sealed interface State {
        data object Checking : State
        data object SignedOut : State
        data class SignedIn(val user: User) : State
    }

    private val prefs = context.getSharedPreferences("edux_session", Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(initialState())
    val state: StateFlow<State> = _state

    val user: User? get() = (_state.value as? State.SignedIn)?.user

    /** Refreshes the cached user. Offline keeps the cached one; a dead session signs out. */
    suspend fun refresh() {
        if (_state.value == State.SignedOut) return
        try {
            signedIn(fetchMe())
        } catch (e: IOException) {
            if (e is ApiException && e.status == 401) expire()
            // No cached user to fall back on, so signing in again is the only way forward.
            else if (_state.value == State.Checking) _state.value = State.SignedOut
        }
    }

    /** Signs in with the code Microsoft returned to EduX's /callback, as the website's callback page does. */
    suspend fun signInWithMicrosoft(code: String, state: String) {
        val response = apiCall(json) { api.microsoftLogin(MicrosoftCode(code, state)) }
        // Some failures come back as HTTP 200 with an error code in the envelope.
        val body = response as? JsonObject
        val code = (body?.get("code") as? JsonPrimitive)?.contentOrNull?.toIntOrNull()
        if (code != null && code !in 200..299) {
            val reason = (body["detail"] as? JsonPrimitive ?: body["message"] as? JsonPrimitive)?.contentOrNull
            throw ApiException(code, reason?.let(UiText::Raw) ?: UiText(R.string.edux_error_sign_in))
        }
        signedIn(fetchMe())
    }

    suspend fun signOut() {
        runCatching { api.logout() }
        expire()
    }

    /** Called from OkHttp threads when any request comes back 401. */
    fun expire() {
        cookies.clear()
        socket.disconnect()
        prefs.edit { remove(KEY_USER) }
        _state.value = State.SignedOut
    }

    private suspend fun fetchMe(): User =
        json.decodeFromJsonElement(User.serializer(), apiCall(json) { api.me() }.unwrapData())

    private fun signedIn(user: User) {
        prefs.edit { putString(KEY_USER, json.encodeToString(User.serializer(), user)) }
        _state.value = State.SignedIn(user)
    }

    private fun initialState(): State {
        if (cookies.isEmpty()) return State.SignedOut
        val cached = prefs.getString(KEY_USER, null)
            ?.let { runCatching { json.decodeFromString(User.serializer(), it) }.getOrNull() }
        return cached?.let(State::SignedIn) ?: State.Checking
    }

    private companion object {
        const val KEY_USER = "user"
    }
}
