package com.ernestnguyen.cmcu.courses

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.updateAndGet

/** Subjects the student took off their list, e.g. ones already finished. Kept on this device only. */
class HiddenSubjects(context: Context) {
    // Named for when only EduX subjects could be hidden, so those stay hidden.
    private val prefs = context.getSharedPreferences("subjects", Context.MODE_PRIVATE)

    private val _ids = MutableStateFlow(prefs.getStringSet(KEY_HIDDEN, null).orEmpty().toSet())
    val ids: StateFlow<Set<String>> = _ids

    fun isHidden(subject: CourseSubject, ids: Set<String>): Boolean = subject.hideKeys.any { it in ids }

    fun setHidden(subject: CourseSubject, hidden: Boolean) {
        val next = _ids.updateAndGet { if (hidden) it + subject.hideKeys else it - subject.hideKeys.toSet() }
        prefs.edit { putStringSet(KEY_HIDDEN, next) }
    }

    private companion object {
        const val KEY_HIDDEN = "hidden"
    }
}
