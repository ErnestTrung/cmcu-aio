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

    fun load(): Session? {
        val token = prefs.getString(KEY_TOKEN, null) ?: return null
        val userId = prefs.getString(KEY_USER_ID, null) ?: return null
        return Session(
            token = token,
            userId = userId,
            chucNangId = prefs.getString(KEY_CHUC_NANG_ID, null).orEmpty(),
            portalIp = prefs.getString(KEY_PORTAL_IP, null).orEmpty(),
            gradesChucNangId = prefs.getString(KEY_GRADES_CHUC_NANG_ID, null).orEmpty(),
        )
    }

    fun save(session: Session) {
        prefs.edit {
            putString(KEY_TOKEN, session.token)
            putString(KEY_USER_ID, session.userId)
            putString(KEY_CHUC_NANG_ID, session.chucNangId)
            putString(KEY_PORTAL_IP, session.portalIp)
            putString(KEY_GRADES_CHUC_NANG_ID, session.gradesChucNangId)
        }
        _session.value = session
    }

    fun clear() {
        prefs.edit { clear() }
        _session.value = null
    }

    private companion object {
        const val KEY_TOKEN = "token"
        const val KEY_USER_ID = "user_id"
        const val KEY_CHUC_NANG_ID = "chuc_nang_id"
        const val KEY_PORTAL_IP = "portal_ip"
        const val KEY_GRADES_CHUC_NANG_ID = "grades_chuc_nang_id"
    }
}
