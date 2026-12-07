package com.ernestnguyen.cmcu.settings

import android.content.Context
import androidx.annotation.DrawableRes
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.edit
import androidx.core.os.LocaleListCompat
import com.ernestnguyen.cmcu.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

enum class ThemeMode(val nightMode: Int) {
    System(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM),
    Light(AppCompatDelegate.MODE_NIGHT_NO),
    Dark(AppCompatDelegate.MODE_NIGHT_YES),
}

/** [System] follows the phone's language, falling back to English for any but these two. */
enum class AppLanguage(val tag: String?) {
    System(null),
    English("en"),
    Vietnamese("vi"),
}

/** The app "Ask assistant" hands a slide to. [Choose] is the share sheet. */
enum class Assistant(val packageName: String?, @param:DrawableRes val icon: Int?) {
    Gemini("com.google.android.apps.bard", R.drawable.ic_gemini),
    ChatGpt("com.openai.chatgpt", R.drawable.ic_chatgpt),
    Claude("com.anthropic.claude", R.drawable.ic_claude),
    Choose(null, null),
}

/** The app's look, language and assistant. The first two apply through AppCompat, which recreates the activity when either changes. */
class AppSettings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private val _theme = MutableStateFlow(
        prefs.getString(KEY_THEME, null)?.let { name -> ThemeMode.entries.firstOrNull { it.name == name } } ?: ThemeMode.System,
    )
    val theme: StateFlow<ThemeMode> = _theme

    fun setTheme(mode: ThemeMode) {
        _theme.value = mode
        prefs.edit { putString(KEY_THEME, mode.name) }
        AppCompatDelegate.setDefaultNightMode(mode.nightMode)
    }

    private val _assistant = MutableStateFlow(
        prefs.getString(KEY_ASSISTANT, null)?.let { name -> Assistant.entries.firstOrNull { it.name == name } } ?: Assistant.Gemini,
    )
    val assistant: StateFlow<Assistant> = _assistant

    fun setAssistant(assistant: Assistant) {
        _assistant.value = assistant
        prefs.edit { putString(KEY_ASSISTANT, assistant.name) }
    }

    /** AppCompat stores the language itself (and Android 13+ lets it be changed from system settings), so it's read from there. */
    val language: AppLanguage
        get() {
            val tag = AppCompatDelegate.getApplicationLocales()[0]?.language ?: return AppLanguage.System
            return AppLanguage.entries.firstOrNull { it.tag == tag } ?: AppLanguage.System
        }

    fun setLanguage(language: AppLanguage) {
        AppCompatDelegate.setApplicationLocales(
            language.tag?.let { LocaleListCompat.forLanguageTags(it) } ?: LocaleListCompat.getEmptyLocaleList(),
        )
    }

    private companion object {
        const val KEY_THEME = "theme"
        const val KEY_ASSISTANT = "assistant"
    }
}
