package com.ernestnguyen.cmcu.elearning.data

import android.content.Context
import androidx.core.content.edit
import com.ernestnguyen.cmcu.elearning.data.net.ElearningApi
import com.ernestnguyen.cmcu.elearning.data.net.ElearningException
import com.ernestnguyen.cmcu.elearning.data.net.ElearningUser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import java.io.IOException
import java.util.Base64

/** A token this close to running out is refreshed before it's handed to the website. */
private const val REFRESH_MARGIN_SECONDS = 10 * 60

/**
 * Who's signed in to E-Learning. The website keeps its access token in local storage and its
 * refresh token in a cookie on the API's host; the app keeps the access token here, and the
 * refresh cookie in the WebView's cookie store so the website screen can use it too.
 */
class ElearningSession(context: Context, private val api: ElearningApi, private val json: Json) {
    sealed interface State {
        data object SignedOut : State
        data class SignedIn(val user: ElearningUser) : State
    }

    private val prefs = context.getSharedPreferences("elearning_session", Context.MODE_PRIVATE)

    @Volatile
    private var token: String? = prefs.getString(KEY_TOKEN, null)

    private val _state = MutableStateFlow(initialState())
    val state: StateFlow<State> = _state

    /** The token API calls go with; read from OkHttp threads. */
    val accessToken: String? get() = token

    val user: ElearningUser? get() = (_state.value as? State.SignedIn)?.user

    /** Signs in with the code Microsoft sent to the website's redirect page, as the website's MSAL and login page do. */
    suspend fun signInWithMicrosoft(code: String, verifier: String) {
        val idToken = api.redeemMicrosoftCode(code, verifier)
        val result = api.signInWithMicrosoft(idToken)
        val claims = claims(result.accessToken)
        // The token names the student too, for when the answer leaves the user out.
        val user = (result.user ?: ElearningUser()).let { user ->
            user.copy(
                id = user.id.ifBlank { claims?.text("nameid").orEmpty() },
                email = user.email ?: claims?.text("email"),
            )
        }
        synchronized(this) {
            token = result.accessToken
            prefs.edit {
                putString(KEY_TOKEN, result.accessToken)
                putString(KEY_USER, json.encodeToString(ElearningUser.serializer(), user))
            }
        }
        _state.value = State.SignedIn(user)
    }

    /**
     * The token to retry a turned-down call with: whatever another call already refreshed it to,
     * or a new one from the API. Null when there's none to be had, signing out if the API says
     * the session is over. Blocks, for OkHttp's authenticator.
     */
    @Synchronized
    fun refreshed(expired: String): String? {
        val current = token ?: return null
        if (current != expired) return current
        return try {
            api.refresh(current).also { fresh ->
                token = fresh
                prefs.edit { putString(KEY_TOKEN, fresh) }
            }
        } catch (e: ElearningException) {
            // A server error isn't the session ending; the next call can try again.
            if (e.status in 400..499) expire()
            null
        } catch (e: IOException) {
            null
        }
    }

    /** A token with some life left in it, for handing to the website screen, which only refreshes once a call fails. */
    suspend fun freshToken(): String? {
        val current = token ?: return null
        val expires = claims(current)?.get("exp")?.let { (it as? JsonPrimitive)?.longOrNull } ?: return current
        if (expires - System.currentTimeMillis() / 1000 > REFRESH_MARGIN_SECONDS) return current
        return withContext(Dispatchers.IO) { refreshed(current) } ?: token
    }

    /** The API stopped taking the session, or the app signed out. Called from OkHttp threads too. */
    fun expire() {
        synchronized(this) {
            token = null
            prefs.edit {
                remove(KEY_TOKEN)
                remove(KEY_USER)
            }
        }
        _state.value = State.SignedOut
    }

    private fun initialState(): State {
        if (token == null) return State.SignedOut
        return prefs.getString(KEY_USER, null)
            ?.let { runCatching { json.decodeFromString(ElearningUser.serializer(), it) }.getOrNull() }
            ?.let(State::SignedIn)
            ?: State.SignedOut
    }

    /** The claims in a JWT's payload; the app reads them, never checks them. */
    private fun claims(jwt: String): JsonObject? = runCatching {
        val payload = jwt.split('.')[1]
        json.parseToJsonElement(String(Base64.getUrlDecoder().decode(payload))) as JsonObject
    }.getOrNull()

    private fun JsonObject.text(key: String): String? = (get(key) as? JsonPrimitive)?.contentOrNull?.takeIf(String::isNotBlank)

    private companion object {
        const val KEY_TOKEN = "access_token"
        const val KEY_USER = "user"
    }
}
