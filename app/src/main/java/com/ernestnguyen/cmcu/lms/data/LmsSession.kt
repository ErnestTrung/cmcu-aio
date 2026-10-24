package com.ernestnguyen.cmcu.lms.data

import android.content.Context
import androidx.core.content.edit
import com.ernestnguyen.cmcu.lms.data.net.LmsApi
import com.ernestnguyen.cmcu.lms.data.net.LmsUser
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.Json

/**
 * Who's signed in to the LMS. The session itself is Canvas's cookie in the WebView; this keeps
 * the user it signed in beside it, so the app knows it has one without asking Canvas first.
 */
class LmsSession(context: Context, private val api: LmsApi, private val json: Json) {
    sealed interface State {
        data object SignedOut : State
        data class SignedIn(val user: LmsUser) : State
    }

    private val prefs = context.getSharedPreferences("lms_session", Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(initialState())
    val state: StateFlow<State> = _state

    /** Checks the cookies the sign-in page left actually work for the API, and remembers whose they are. */
    suspend fun signIn() {
        val user = api.self()
        prefs.edit { putString(KEY_USER, json.encodeToString(LmsUser.serializer(), user)) }
        _state.value = State.SignedIn(user)
    }

    /** Canvas stopped recognising the cookie, or the app signed out. Called from OkHttp threads too. */
    fun expire() {
        prefs.edit { remove(KEY_USER) }
        _state.value = State.SignedOut
    }

    private fun initialState(): State =
        prefs.getString(KEY_USER, null)
            ?.let { runCatching { json.decodeFromString(LmsUser.serializer(), it) }.getOrNull() }
            ?.let(State::SignedIn)
            ?: State.SignedOut

    private companion object {
        const val KEY_USER = "user"
    }
}
