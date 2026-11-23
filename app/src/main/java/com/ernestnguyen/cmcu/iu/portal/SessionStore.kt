package com.ernestnguyen.cmcu.iu.portal

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class SessionStore(context: Context) {
    private val prefs = context.getSharedPreferences("iu_session", Context.MODE_PRIVATE)

    private val _session = MutableStateFlow(load())

    /** The stored session as this instance last saved or cleared it; null when signed out. */
    val session: StateFlow<Session?> = _session.asStateFlow()

    /** Sessions from the old portal, stored under other keys, read as signed out, so the student site gets signed in to. */
    fun load(): Session? = prefs.getString(KEY_ID, null)?.let(::Session)

    fun save(session: Session) {
        prefs.edit {
            // Drops whatever an old-portal session left.
            clear()
            putString(KEY_ID, session.id)
        }
        _session.value = session
    }

    fun clear() {
        prefs.edit { clear() }
        _session.value = null
    }

    private companion object {
        const val KEY_ID = "site_session_id"
    }
}
