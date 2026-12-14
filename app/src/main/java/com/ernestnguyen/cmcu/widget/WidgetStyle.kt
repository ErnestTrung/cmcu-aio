package com.ernestnguyen.cmcu.widget

import android.content.res.Configuration
import android.content.res.Resources
import androidx.annotation.ColorInt
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.ernestnguyen.cmcu.R

/** A widget's background, chosen when it's placed. */
enum class WidgetStyle(@param:StringRes val label: Int) {
    MatchPhone(R.string.widget_style_match_phone),
    Light(R.string.widget_style_light),
    Dark(R.string.widget_style_dark),
    Translucent(R.string.widget_style_translucent);

    /**
     * shortcut: Match phone reads the phone's dark mode when the widget is drawn, so it follows a change only at the next
     * redraw (class times, the hourly check, opening the app); use RemoteViews.setColorInt day/night pairs on Android 12+ if that matters.
     */
    internal val palette: Palette
        get() = when (this) {
            // The phone's setting rather than the app's own theme, which the app context doesn't carry anyway.
            MatchPhone -> if (Resources.getSystem().configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES) DarkPalette else LightPalette
            Light -> LightPalette
            Dark -> DarkPalette
            Translucent -> ClearPalette
        }
}

/**
 * Theme.kt's colours for one style. Widgets set every colour from here rather than from resources,
 * so text always suits the background it sits on whatever the phone's dark mode.
 */
internal class Palette(
    @param:DrawableRes val background: Int,
    /** Current class and Next class. */
    @param:DrawableRes val hero: Int,
    @param:DrawableRes val row: Int,
    /** The white card inside a Week row. */
    @param:DrawableRes val card: Int,
    @param:ColorInt val text: Int,
    @param:ColorInt val textVariant: Int,
    @param:ColorInt val heroText: Int,
    @param:ColorInt val heroVariant: Int,
    /** The room's pin. */
    @param:ColorInt val accent: Int,
    @param:ColorInt val heroAccent: Int,
    @param:ColorInt val classMark: Int,
    @param:ColorInt val examMark: Int,
    /** A day with nothing on in Compact week. Opaque, like every colour used as a tint: a tint keeps the drawable's own alpha. */
    @param:ColorInt val noMark: Int,
    /** Subject badges and the logo take their dark-theme look. */
    val dark: Boolean,
)

/** The selected day, the same blue in every style so its white text always reads. */
@ColorInt internal const val SELECTED_DAY = 0xFF0B78BE.toInt()

private val LightPalette = Palette(
    background = R.drawable.widget_bg_light,
    hero = R.drawable.widget_hero_light,
    row = R.drawable.widget_row_light,
    card = R.drawable.widget_card_light,
    text = 0xFF0B2A4A.toInt(),
    textVariant = 0xFF52637A.toInt(),
    heroText = 0xFFFFFFFF.toInt(),
    heroVariant = 0xD9FFFFFF.toInt(),
    accent = 0xFF0B78BE.toInt(),
    heroAccent = 0xFF7FDCE0.toInt(),
    classMark = 0xFF12B8C4.toInt(),
    examMark = 0xFFD93A3A.toInt(),
    noMark = 0xFFD3DCE6.toInt(),
    dark = false,
)

private val DarkPalette = Palette(
    background = R.drawable.widget_bg_dark,
    hero = R.drawable.widget_hero_dark,
    row = R.drawable.widget_row_dark,
    card = R.drawable.widget_card_dark,
    text = 0xFFE3EAF2.toInt(),
    textVariant = 0xFF9AABBF.toInt(),
    heroText = 0xFFE3EAF2.toInt(),
    heroVariant = 0xFFB9DDF7.toInt(),
    accent = 0xFF5CB4F0.toInt(),
    heroAccent = 0xFF3FD0DA.toInt(),
    classMark = 0xFF3FD0DA.toInt(),
    examMark = 0xFFFF8A80.toInt(),
    noMark = 0xFF2B3745.toInt(),
    dark = true,
)

/** A dark tint with white text, which reads on any wallpaper. */
private val ClearPalette = Palette(
    background = R.drawable.widget_bg_clear,
    hero = R.drawable.widget_bg_clear,
    row = R.drawable.widget_row_clear,
    card = R.drawable.widget_card_clear,
    text = 0xFFFFFFFF.toInt(),
    textVariant = 0xD9FFFFFF.toInt(),
    heroText = 0xFFFFFFFF.toInt(),
    heroVariant = 0xD9FFFFFF.toInt(),
    accent = 0xFF7FDCE0.toInt(),
    heroAccent = 0xFF7FDCE0.toInt(),
    classMark = 0xFF3FD0DA.toInt(),
    examMark = 0xFFFF8A80.toInt(),
    noMark = 0xFF8E99A6.toInt(),
    dark = true,
)
