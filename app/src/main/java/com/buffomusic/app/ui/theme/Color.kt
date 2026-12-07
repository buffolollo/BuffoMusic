package com.buffomusic.app.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * "Midnight vinyl": warm near-black surfaces with a restrained copper/amber accent and a
 * single cool secondary voice. Accent is deliberately scarce — it marks the current track,
 * the primary play action and active navigation, nothing else.
 */
private val Amber = Color(0xFFF2AB58)
private val Teal = Color(0xFF79C7BE)

val DarkColors = darkColorScheme(
    primary = Amber,
    onPrimary = Color(0xFF3A2103),
    primaryContainer = Color(0xFF6A3F13),
    onPrimaryContainer = Color(0xFFFFDDB0),
    secondary = Teal,
    onSecondary = Color(0xFF003530),
    secondaryContainer = Color(0xFF1D4D48),
    onSecondaryContainer = Color(0xFFB6F0E8),
    tertiary = Color(0xFFD7B3E8),
    onTertiary = Color(0xFF3C214B),
    background = Color(0xFF0E0C0B),
    onBackground = Color(0xFFF3EDE5),
    surface = Color(0xFF161311),
    onSurface = Color(0xFFF3EDE5),
    surfaceVariant = Color(0xFF312A24),
    onSurfaceVariant = Color(0xFFBEB2A5),
    surfaceContainerLowest = Color(0xFF090807),
    surfaceContainerLow = Color(0xFF120F0D),
    surfaceContainer = Color(0xFF1E1A17),
    surfaceContainerHigh = Color(0xFF28231F),
    surfaceContainerHighest = Color(0xFF342E28),
    outline = Color(0xFF4C433B),
    outlineVariant = Color(0xFF332C27),
    error = Color(0xFFFFB4A8),
    onError = Color(0xFF4A120C),
)

val LightColors = lightColorScheme(
    primary = Color(0xFF9A4E12),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFDDB0),
    onPrimaryContainer = Color(0xFF5C2E00),
    secondary = Color(0xFF246C64),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFB6F0E8),
    onSecondaryContainer = Color(0xFF0B3A35),
    tertiary = Color(0xFF6E4A85),
    onTertiary = Color(0xFFFFFFFF),
    background = Color(0xFFFBF7F1),
    onBackground = Color(0xFF241E19),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF241E19),
    surfaceVariant = Color(0xFFEDE4DA),
    onSurfaceVariant = Color(0xFF65594E),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFBF7F1),
    surfaceContainer = Color(0xFFF3ECE3),
    surfaceContainerHigh = Color(0xFFECE3D8),
    surfaceContainerHighest = Color(0xFFE4D9CD),
    outline = Color(0xFF85786C),
    outlineVariant = Color(0xFFD4C8BC),
    error = Color(0xFFB3261E),
    onError = Color(0xFFFFFFFF),
)

/** Tokens Material 3 has no role for: the hero glow, the now-playing scrim, positive state. */
@Immutable
data class ExtendedColors(
    val heroGlow: Color,
    val heroGlowSecondary: Color,
    val scrim: Color,
    val success: Color,
)

val LocalExtendedColors = staticCompositionLocalOf<ExtendedColors> {
    error("BuffoTheme is not applied")
}

object BuffoTheme {
    val colors: ExtendedColors
        @androidx.compose.runtime.Composable get() = LocalExtendedColors.current
}

val DarkExtended = ExtendedColors(
    heroGlow = Color(0xFF7A3B12),
    heroGlowSecondary = Color(0xFF173F3C),
    scrim = Color(0xB3000000),
    success = Color(0xFF7ED0A6),
)

val LightExtended = ExtendedColors(
    heroGlow = Color(0xFFF6C98C),
    heroGlowSecondary = Color(0xFFC4EAE4),
    scrim = Color(0x80000000),
    success = Color(0xFF2E7D57),
)
