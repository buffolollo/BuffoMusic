package com.buffomusic.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

/**
 * Shape is a language, not one radius everywhere: crisp chips/rows, a medium container,
 * and a very soft hero card. The asymmetry of large vs small is intentional.
 */
val BuffoShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(36.dp),
)

val HeroShape = RoundedCornerShape(
    topStart = 36.dp,
    topEnd = 12.dp,
    bottomStart = 12.dp,
    bottomEnd = 36.dp,
)
