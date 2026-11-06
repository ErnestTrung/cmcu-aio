package com.ernestnguyen.cmcu.notifications

import android.content.Context
import androidx.core.content.edit
import java.time.LocalDate

/** Longer than any reminder can come round again, and short enough that the file stays small. */
private const val KEEP_DAYS = 60L

/** Which [Reminder]s and site checks are done with, by key and the day they were, and the grades seen so far. */
class SentReminders(context: Context) {
    private val prefs = context.getSharedPreferences("reminders", Context.MODE_PRIVATE)

    operator fun contains(key: String): Boolean = prefs.contains(key)

    fun mark(key: String) = prefs.edit { putLong(key, LocalDate.now().toEpochDay()) }

    /** Null until the first check, whose grades aren't news: they're simply what's already there. */
    var grades: Set<String>?
        get() = prefs.getStringSet(KEY_GRADES, null)
        set(value) = prefs.edit { putStringSet(KEY_GRADES, value) }

    fun prune() {
        val oldest = LocalDate.now().toEpochDay() - KEEP_DAYS
        prefs.edit { prefs.all.forEach { (key, day) -> if (day is Long && day < oldest) remove(key) } }
    }

    fun clear() = prefs.edit { clear() }

    private companion object {
        const val KEY_GRADES = "grades"
    }
}
