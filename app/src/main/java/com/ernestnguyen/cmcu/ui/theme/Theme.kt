package com.ernestnguyen.cmcu.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.ernestnguyen.cmcu.R

/** CMC University's blue, from its logo. */
private val Light = lightColorScheme(
    primary = Color(0xFF0B78BE),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE3F0FB),
    onPrimaryContainer = Color(0xFF0A5A92),
    secondary = Color(0xFF12B8C4),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFEEF3F8),
    onSecondaryContainer = Color(0xFF0B2A4A),
    tertiary = Color(0xFF0B5E66),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFD2F5F5),
    onTertiaryContainer = Color(0xFF0B5E66),
    error = Color(0xFFD93A3A),
    errorContainer = Color(0xFFFCE4E4),
    onErrorContainer = Color(0xFF8C1D1D),
    background = Color.White,
    onBackground = Color(0xFF0B2A4A),
    surface = Color.White,
    onSurface = Color(0xFF0B2A4A),
    surfaceVariant = Color(0xFFEEF3F8),
    onSurfaceVariant = Color(0xFF52637A),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF0F4F8),
    surfaceContainer = Color(0xFFEEF3F8),
    surfaceContainerHigh = Color(0xFFE6EDF4),
    surfaceContainerHighest = Color(0xFFDFE7EF),
    outline = Color(0xFF8AA0B8),
    outlineVariant = Color(0xFFE6EDF4),
)

private val Dark = darkColorScheme(
    primary = Color(0xFF5CB4F0),
    onPrimary = Color(0xFF00253D),
    primaryContainer = Color(0xFF16344D),
    onPrimaryContainer = Color(0xFFB9DDF7),
    secondary = Color(0xFF3FD0DA),
    onSecondary = Color(0xFF00363A),
    secondaryContainer = Color(0xFF1A2430),
    onSecondaryContainer = Color(0xFFE3EAF2),
    tertiary = Color(0xFF7FDCE0),
    onTertiary = Color(0xFF00363A),
    tertiaryContainer = Color(0xFF123D41),
    onTertiaryContainer = Color(0xFF9FECEC),
    error = Color(0xFFFF8A80),
    errorContainer = Color(0xFF5C1E1E),
    onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF0E1621),
    onBackground = Color(0xFFE3EAF2),
    surface = Color(0xFF0E1621),
    onSurface = Color(0xFFE3EAF2),
    surfaceVariant = Color(0xFF1A2430),
    onSurfaceVariant = Color(0xFF9AABBF),
    surfaceContainerLowest = Color(0xFF0A1119),
    surfaceContainerLow = Color(0xFF131C27),
    surfaceContainer = Color(0xFF1A2430),
    surfaceContainerHigh = Color(0xFF222D3A),
    surfaceContainerHighest = Color(0xFF2B3745),
    outline = Color(0xFF6B7F96),
    outlineVariant = Color(0xFF263241),
)

/** A class the student was marked present for. */
val PresentGreen @Composable get() = if (isSystemInDarkTheme()) Color(0xFF81C995) else Color(0xFF1E9E57)

private val BeVietnamPro = FontFamily(
    Font(R.font.be_vietnam_pro_regular, FontWeight.Normal),
    Font(R.font.be_vietnam_pro_medium, FontWeight.Medium),
    Font(R.font.be_vietnam_pro_semibold, FontWeight.SemiBold),
    Font(R.font.be_vietnam_pro_bold, FontWeight.Bold),
    Font(R.font.be_vietnam_pro_extrabold, FontWeight.ExtraBold),
)

private val AppTypography = Typography().run {
    copy(
        displayLarge = displayLarge.copy(fontFamily = BeVietnamPro),
        displayMedium = displayMedium.copy(fontFamily = BeVietnamPro),
        displaySmall = displaySmall.copy(fontFamily = BeVietnamPro),
        headlineLarge = headlineLarge.copy(fontFamily = BeVietnamPro),
        headlineMedium = headlineMedium.copy(fontFamily = BeVietnamPro),
        headlineSmall = headlineSmall.copy(fontFamily = BeVietnamPro),
        titleLarge = titleLarge.copy(fontFamily = BeVietnamPro),
        titleMedium = titleMedium.copy(fontFamily = BeVietnamPro),
        titleSmall = titleSmall.copy(fontFamily = BeVietnamPro),
        bodyLarge = bodyLarge.copy(fontFamily = BeVietnamPro),
        bodyMedium = bodyMedium.copy(fontFamily = BeVietnamPro),
        bodySmall = bodySmall.copy(fontFamily = BeVietnamPro),
        labelLarge = labelLarge.copy(fontFamily = BeVietnamPro),
        labelMedium = labelMedium.copy(fontFamily = BeVietnamPro),
        labelSmall = labelSmall.copy(fontFamily = BeVietnamPro),
    )
}

/** Tints that tell subjects apart, as light/dark pairs of one hue. */
private val SubjectTints = listOf(
    Color(0xFFDCEBFA) to Color(0xFF2B3F6E), // blue
    Color(0xFFD2F5F5) to Color(0xFF1E4A44), // teal
    Color(0xFFFCECCB) to Color(0xFF55400F), // amber
    Color(0xFFE7E2FA) to Color(0xFF41316B), // purple
    Color(0xFFDDF3E6) to Color(0xFF2E4A24), // green
    Color(0xFFFFD9D0) to Color(0xFF5C2F25), // coral
    Color(0xFFCDEBFA) to Color(0xFF1D4558), // sky
    Color(0xFFFFD8E8) to Color(0xFF5A2A43), // pink
    Color(0xFFE6EBB8) to Color(0xFF434A16), // olive
)

val SubjectTintCount: Int get() = SubjectTints.size

/** A subject's background and the colour of what sits on it: the same hue, one pale and one deep. */
@Composable
fun subjectTint(index: Int): Pair<Color, Color> = subjectTintColors(index, isSystemInDarkTheme())

/** [subjectTint] outside Compose, for the home-screen widgets. */
fun subjectTintColors(index: Int, dark: Boolean): Pair<Color, Color> {
    val (light, deep) = SubjectTints[index.mod(SubjectTints.size)]
    return if (dark) deep to light else light to deep
}

@Composable
fun CmcuTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, typography = AppTypography, content = content)
}
