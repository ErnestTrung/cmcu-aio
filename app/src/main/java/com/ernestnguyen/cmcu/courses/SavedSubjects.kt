package com.ernestnguyen.cmcu.courses

import android.content.Context
import androidx.core.content.edit
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** A subject the Courses tab shows, with the icon and tint it has there. */
@Serializable
data class SavedSubject(val route: SubjectRoute, val icon: String = "", val tint: Int = 0) {
    /** [CourseSubject.key]. */
    val key: String get() = matchKey(route.name)
}

/** The Courses tab's subjects, minus hidden ones, kept for the home-screen widgets, which can't load the sites themselves. */
class SavedSubjects(context: Context) {
    private val prefs = context.getSharedPreferences("saved_subjects", Context.MODE_PRIVATE)

    fun load(): List<SavedSubject> =
        runCatching { Json.decodeFromString<List<SavedSubject>>(prefs.getString(KEY_SUBJECTS, null)!!) }.getOrNull().orEmpty()

    fun save(subjects: List<SavedSubject>) = prefs.edit { putString(KEY_SUBJECTS, Json.encodeToString(subjects)) }

    fun find(key: String): SavedSubject? = load().firstOrNull { it.key == key }

    fun clear() = prefs.edit { clear() }

    private companion object {
        const val KEY_SUBJECTS = "subjects"
    }
}
