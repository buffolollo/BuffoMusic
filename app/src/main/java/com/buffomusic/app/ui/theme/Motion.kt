package com.buffomusic.app.ui.theme

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.spring
import androidx.compose.ui.unit.IntOffset

/**
 * Springs everywhere — no hardcoded tween(durationMillis). Spatial specs are slightly
 * underdamped so motion can be interrupted and retargeted; effect specs are critically
 * damped so colour/alpha never overshoot. Match speed to element size.
 */
object BuffoMotion {
    fun <T> fastSpatial(): FiniteAnimationSpec<T> = spring(dampingRatio = 0.65f, stiffness = 420f)
    fun <T> spatial(): FiniteAnimationSpec<T> = spring(dampingRatio = 0.62f, stiffness = 300f)
    fun <T> slowSpatial(): FiniteAnimationSpec<T> = spring(dampingRatio = 0.7f, stiffness = 200f)
    fun <T> effects(): FiniteAnimationSpec<T> = spring(dampingRatio = 1f, stiffness = 320f)

    /** Fast, overshoot-free fade for page transitions (settles in ~120 ms). */
    fun <T> navigation(): FiniteAnimationSpec<T> = spring(dampingRatio = 1f, stiffness = 900f)

    /** Critically damped slide for screen transitions and predictive back. */
    fun navigationSpatial(): FiniteAnimationSpec<IntOffset> =
        spring(dampingRatio = 1f, stiffness = 500f)
}
