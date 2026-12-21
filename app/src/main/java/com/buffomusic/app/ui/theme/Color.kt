package com.buffomusic.app.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * "Midnight Vinyl" — an after-hours hi-fi palette. Warm ink surfaces, an ember/amber
 * primary, a cool stage-light teal and a lilac accent for small expressive moments.
 * Colour is deliberately scarce: album artwork supplies most of the chroma.
 */
private val Ember = Color(0xFFFFB56B)
private val Tide = Color(0xFF7ADCE8)
private val Orchid = Color(0xFFE8B4FF)

val DarkColors = darkColorScheme(
    primary = Ember,
    onPrimary = Color(0xFF3D1A00),
    primaryContainer = Color(0xFF6B2F08),
    onPrimaryContainer = Color(0xFFFFE0C2),
    secondary = Tide,
    onSecondary = Color(0xFF00363A),
    secondaryContainer = Color(0xFF144B50),
    onSecondaryContainer = Color(0xFFB8F4F7),
    tertiary = Orchid,
    onTertiary = Color(0xFF43165A),
    tertiaryContainer = Color(0xFF5B2475),
    onTertiaryContainer = Color(0xFFF6D9FF),
    background = Color(0xFF0B0A0F),
    onBackground = Color(0xFFF7EEE7),
    surface = Color(0xFF111017),
    onSurface = Color(0xFFF7EEE7),
    surfaceVariant = Color(0xFF2E2833),
    onSurfaceVariant = Color(0xFFC9BCC8),
    surfaceContainerLowest = Color(0xFF07060A),
    surfaceContainerLow = Color(0xFF0E0D13),
    surfaceContainer = Color(0xFF17151D),
    surfaceContainerHigh = Color(0xFF211E28),
    surfaceContainerHighest = Color(0xFF2C2734),
    surfaceDim = Color(0xFF0B0A0F),
    surfaceBright = Color(0xFF35303C),
    outline = Color(0xFF564D5C),
    outlineVariant = Color(0xFF38323F),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    inverseSurface = Color(0xFFF7EEE7),
    inverseOnSurface = Color(0xFF312D33),
    inversePrimary = Color(0xFF8B4A16),
    surfaceTint = Ember,
    scrim = Color(0xFF000000),
)

val LightColors = lightColorScheme(
    primary = Color(0xFF9A4A12),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFDCC2),
    onPrimaryContainer = Color(0xFF3A1800),
    secondary = Color(0xFF006A73),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFB8F4F7),
    onSecondaryContainer = Color(0xFF002022),
    tertiary = Color(0xFF7A3E9B),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFF6D9FF),
    onTertiaryContainer = Color(0xFF2F0A42),
    background = Color(0xFFFFF8F1),
    onBackground = Color(0xFF231A15),
    surface = Color(0xFFFFFBF7),
    onSurface = Color(0xFF231A15),
    surfaceVariant = Color(0xFFEDE0D8),
    onSurfaceVariant = Color(0xFF5D514A),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFF5EC),
    surfaceContainer = Color(0xFFF9EDE4),
    surfaceContainerHigh = Color(0xFFF3E7DE),
    surfaceContainerHighest = Color(0xFFEDE1D8),
    surfaceDim = Color(0xFFE8DDD5),
    surfaceBright = Color(0xFFFFFBF7),
    outline = Color(0xFF89736A),
    outlineVariant = Color(0xFFD8C7BE),
    error = Color(0xFFB3261E),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    inverseSurface = Color(0xFF392E29),
    inverseOnSurface = Color(0xFFFFEDE3),
    inversePrimary = Color(0xFFFFB56B),
    surfaceTint = Color(0xFF9A4A12),
    scrim = Color(0xFF000000),
)

/** Tokens Material 3 has no role for: stage light, vinyl texture and status accents. */
@Immutable
data class ExtendedColors(
    val heroGlow: Color,
    val heroGlowSecondary: Color,
    val scrim: Color,
    val success: Color,
    val stageGlow: Color,
    val stageGlowSecondary: Color,
    val vinyl: Color,
    val tileEdge: Color,
)

val LocalExtendedColors = staticCompositionLocalOf<ExtendedColors> {
    error("BuffoTheme is not applied")
}

object BuffoTheme {
    val colors: ExtendedColors
        @androidx.compose.runtime.Composable get() = LocalExtendedColors.current
}

val DarkExtended = ExtendedColors(
    heroGlow = Color(0xFF9A4518),
    heroGlowSecondary = Color(0xFF0D454D),
    scrim = Color(0xB3000000),
    success = Color(0xFF7ED0A6),
    stageGlow = Color(0xFF7A3414),
    stageGlowSecondary = Color(0xFF0C3F48),
    vinyl = Color(0xFF121016),
    tileEdge = Color(0x33FFFFFF),
)

val LightExtended = ExtendedColors(
    heroGlow = Color(0xFFFFC48F),
    heroGlowSecondary = Color(0xFFB6EFF4),
    scrim = Color(0x80000000),
    success = Color(0xFF2E7D57),
    stageGlow = Color(0xFFFFD4B0),
    stageGlowSecondary = Color(0xFFC9F2F5),
    vinyl = Color(0xFF211B22),
    tileEdge = Color(0x22000000),
)
