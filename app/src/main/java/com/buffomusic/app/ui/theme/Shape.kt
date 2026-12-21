package com.buffomusic.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

/**
 * Shape is a language: crisp micro-labels, pill actions, soft sleeves and asymmetric
 * hero panels. Mixing sharp corners with generous radii is the M3 Expressive move.
 */
val BuffoShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(36.dp),
)

/** Large asymmetric album sleeve / player card. */
val HeroShape = RoundedCornerShape(
    topStart = 40.dp,
    topEnd = 14.dp,
    bottomStart = 14.dp,
    bottomEnd = 40.dp,
)

/** Album cover shape: generous sleeve corners with one clipped corner for character. */
val SleeveShape = RoundedCornerShape(
    topStart = 26.dp,
    topEnd = 26.dp,
    bottomStart = 26.dp,
    bottomEnd = 42.dp,
)

val TileShape = RoundedCornerShape(24.dp)

val TileCutShape = RoundedCornerShape(
    topStart = 28.dp,
    topEnd = 28.dp,
    bottomStart = 10.dp,
    bottomEnd = 28.dp,
)

val TileArchShape = RoundedCornerShape(
    topStart = 34.dp,
    topEnd = 34.dp,
    bottomStart = 16.dp,
    bottomEnd = 16.dp,
)

val DockShape = RoundedCornerShape(32.dp)
val PanelShape = RoundedCornerShape(30.dp)
val MiniPlayerShape = RoundedCornerShape(28.dp)
val PillShape = RoundedCornerShape(50)
