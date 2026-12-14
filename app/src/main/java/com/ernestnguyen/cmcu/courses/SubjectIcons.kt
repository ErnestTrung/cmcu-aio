package com.ernestnguyen.cmcu.courses

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.core.content.edit
import java.text.BreakIterator
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * What a subject's badge shows (up to four letters, digits or emoji, and a `subjectTint` index) and
 * the names the student gave it. Empty/null means the default.
 */
@Serializable
data class SubjectIcon(val text: String = "", val tint: Int? = null, val nickname: String = "", val shorthand: String = "") {
    /** The nickname, else [name]. */
    fun displayName(name: String): String = nickname.trim().ifEmpty { name }

    /** The short name typed, else the initials of [displayName]. */
    fun shortName(name: String): String = shorthand.trim().ifEmpty { abbreviate(displayName(name)) }

    /** The icon typed, else the short name's first four characters. */
    fun badge(name: String): String = text.ifEmpty { iconText(shortName(name)) }
}

/** [name], from any site, as the student renamed it; matched by name, as the Courses tab matches sites. */
fun Map<String, SubjectIcon>.displayName(name: String): String = (this[matchKey(name)] ?: SubjectIcon()).displayName(name)

fun Map<String, SubjectIcon>.shortName(name: String): String = (this[matchKey(name)] ?: SubjectIcon()).shortName(name)

/** Every subject's [SubjectIcon], for screens outside the Courses tab. */
val LocalSubjectIcons = compositionLocalOf { emptyMap<String, SubjectIcon>() }

/** [name] with the nickname the student gave it, if any. */
@Composable
fun subjectName(name: String): String = LocalSubjectIcons.current.displayName(name)

/** Icons the student chose, by [CourseSubject.key]. Kept on this device only. */
class SubjectIcons(context: Context) {
    private val prefs = context.getSharedPreferences("subject_icons", Context.MODE_PRIVATE)

    private val _icons = MutableStateFlow(
        runCatching { Json.decodeFromString<Map<String, SubjectIcon>>(prefs.getString(KEY_ICONS, null)!!) }.getOrNull().orEmpty()
    )
    val icons: StateFlow<Map<String, SubjectIcon>> = _icons

    fun set(subject: CourseSubject, icon: SubjectIcon) {
        val next = _icons.updateAndGet { if (icon == SubjectIcon()) it - subject.key else it + (subject.key to icon) }
        prefs.edit { putString(KEY_ICONS, Json.encodeToString(next)) }
    }

    private companion object {
        const val KEY_ICONS = "icons"
    }
}

/** The characters of [text], each a whole emoji even when it's several code points. */
internal fun graphemes(text: String): List<String> {
    val breaks = BreakIterator.getCharacterInstance().apply { setText(text) }
    return generateSequence(breaks.first()) { breaks.next().takeIf { it != BreakIterator.DONE } }
        .zipWithNext { start, end -> text.substring(start, end) }
        .toList()
}

/** What the student typed, uppercased, keeping only letters, digits and emoji, at most four. */
internal fun iconText(input: String): String = graphemes(input.uppercase())
    .filter { val first = it.codePointAt(0); Character.isLetterOrDigit(first) || Character.getType(first) == Character.OTHER_SYMBOL.toInt() }
    .take(4)
    .joinToString("")

/** "Lập trình di động" → "LTDĐ", "Giải tích 2" → "GT2": each word's first letter, numbers whole. */
internal fun abbreviate(name: String): String = name.split(WHITESPACE).joinToString("") { word ->
    if (word.isNotEmpty() && word.all(Char::isDigit)) word
    else graphemes(word).firstOrNull { Character.isLetterOrDigit(it.codePointAt(0)) }.orEmpty()
}.uppercase()

/** A badge's [chars] as it shows them: four sit two by two. */
internal fun badgeText(chars: List<String>): String =
    if (chars.size == 4) chars.take(2).joinToString("") + "\n" + chars.drop(2).joinToString("") else chars.joinToString("")

/** Font size as a share of the badge, for one to four characters; an emoji is about 1.25 em wide. */
internal val BadgeFontScale = listOf(0.5f, 0.36f, 0.24f, 0.3f)
