package com.buffomusic.app.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Fonts: the project uses the system sans family as a safe default. To fully adopt the
 * "characterful display + clean text" pairing from the design skills, drop licensed
 * .ttf files into `res/font/` and replace `FontFamily.Sans` with two `FontFamily` instances.
 * The hierarchy below already carries the intent: dramatic size/weight jumps, tight
 * display tracking, and tabular figures for times and counters.
 */
private val Base = FontFamily.Default

/** Display face for heroes, editorial headers and track titles. */
private val Display = FontFamily.Serif

object BuffoType {
    val Hero = TextStyle(
        fontFamily = Display,
        fontWeight = FontWeight.Bold,
        fontSize = 38.sp,
        lineHeight = 42.sp,
        letterSpacing = (-1.0).sp,
    )

    val Editorial = TextStyle(
        fontFamily = Display,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.4).sp,
    )

    val SectionTitle = TextStyle(
        fontFamily = Base,
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp,
        lineHeight = 24.sp,
    )

    val Tabular = TextStyle(
        fontFamily = Base,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        fontFeatureSettings = "tnum",
    )

    val Eyebrow = TextStyle(
        fontFamily = Base,
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.sp,
        letterSpacing = 1.1.sp,
    )
}

val BuffoTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = Display, fontWeight = FontWeight.Bold, fontSize = 40.sp,
        lineHeight = 44.sp, letterSpacing = (-0.8).sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = Display, fontWeight = FontWeight.Bold, fontSize = 28.sp,
        lineHeight = 34.sp, letterSpacing = (-0.4).sp,
    ),
    titleLarge = TextStyle(
        fontFamily = Base, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, lineHeight = 28.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = Base, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = Base, fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 24.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = Base, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = Base, fontWeight = FontWeight.SemiBold, fontSize = 14.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = Base, fontWeight = FontWeight.Medium, fontSize = 12.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = Base, fontWeight = FontWeight.Medium, fontSize = 11.sp, letterSpacing = 0.6.sp,
    ),
)
