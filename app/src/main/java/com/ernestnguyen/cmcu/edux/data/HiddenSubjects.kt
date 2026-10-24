package com.ernestnguyen.cmcu.edux.data

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.updateAndGet

/** Subjects the student took off their list, e.g. ones already finished. Kept on this device only. */
class HiddenSubjects(context: Context) {
    private val prefs = context.getSharedPreferences("subjects", Context.MODE_PRIVATE)

    private val _ids = MutableStateFlow(prefs.getStringSet(KEY_HIDDEN, null).orEmpty().toSet())
    val ids: StateFlow<Set<String>> = _ids

    fun setHidden(subjectId: String, hidden: Boolean) {
        val next = _ids.updateAndGet { if (hidden) it + subjectId else it - subjectId }
        prefs.edit { putStringSet(KEY_HIDDEN, next) }
    }

    private companion object {
        const val KEY_HIDDEN = "hidden"
    }
}
