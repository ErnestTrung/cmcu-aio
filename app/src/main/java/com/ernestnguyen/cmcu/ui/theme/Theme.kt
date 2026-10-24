package com.ernestnguyen.cmcu.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** The website's header blue. */
val EduxBlue = Color(0xFF284297)

private val Light = lightColorScheme(
    primary = EduxBlue,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDCE1FF),
    onPrimaryContainer = Color(0xFF00164F),
)

private val Dark = darkColorScheme(
    primary = Color(0xFFB6C4FF),
    onPrimary = Color(0xFF00287D),
    primaryContainer = Color(0xFF1F3A8C),
    onPrimaryContainer = Color(0xFFDCE1FF),
)

/** Card backgrounds that tell subjects apart, as light/dark pairs that both take onSurface text. */
private val SubjectTints = listOf(
    Color(0xFFD8E2FF) to Color(0xFF2B3F6E), // blue
    Color(0xFFC8EDE6) to Color(0xFF1E4A44), // teal
    Color(0xFFFFE2B3) to Color(0xFF55400F), // amber
    Color(0xFFE9DDFF) to Color(0xFF41316B), // purple
    Color(0xFFD3EEC6) to Color(0xFF2E4A24), // green
    Color(0xFFFFD9D0) to Color(0xFF5C2F25), // coral
    Color(0xFFCDEBFA) to Color(0xFF1D4558), // sky
    Color(0xFFFFD8E8) to Color(0xFF5A2A43), // pink
    Color(0xFFE6EBB8) to Color(0xFF434A16), // olive
)

@Composable
fun subjectTint(index: Int): Color {
    val (light, dark) = SubjectTints[index.mod(SubjectTints.size)]
    return if (isSystemInDarkTheme()) dark else light
}

@Composable
fun CmcuTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, content = content)
}
