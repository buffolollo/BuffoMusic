package com.buffomusic.app.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.buffomusic.app.ui.theme.BuffoMotion
import com.buffomusic.app.ui.theme.BuffoTheme
import com.buffomusic.app.ui.theme.PillShape
import kotlin.math.PI
import kotlin.math.sin

/** Small brand mark: the warm-to-cool gradient from the app icon, with a music note. */
@Composable
fun BrandMark(
    modifier: Modifier = Modifier,
    size: Dp = 42.dp,
    contentDescription: String? = null,
) {
    val shape = RoundedCornerShape(size * 0.32f)
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(
                        Color(0xFFFF7E5F),
                        Color(0xFFFFB56B),
                        Color(0xFF7ADCE8),
                    ),
                ),
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Default.MusicNote,
            contentDescription = contentDescription,
            tint = Color(0xFF1B0D08),
            modifier = Modifier.size(size * 0.54f),
        )
    }
}

/** Warm stage-light backdrop for hero screens. Content is drawn above the wash. */
@Composable
fun BuffoStageBackground(
    modifier: Modifier = Modifier,
    glow: Color = BuffoTheme.colors.stageGlow,
    glowSecondary: Color = BuffoTheme.colors.stageGlowSecondary,
    content: @Composable BoxScope.() -> Unit,
) {
    val background = MaterialTheme.colorScheme.background
    Box(modifier = modifier) {
        androidx.compose.foundation.Canvas(modifier = Modifier.fillMaxSize()) {
            drawRect(color = background)
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(glow.copy(alpha = 0.46f), Color.Transparent),
                    center = Offset(size.width * 0.16f, size.height * 0.10f),
                    radius = size.maxDimension * 0.78f,
                ),
            )
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(glowSecondary.copy(alpha = 0.30f), Color.Transparent),
                    center = Offset(size.width * 0.92f, size.height * 0.64f),
                    radius = size.maxDimension * 0.70f,
                ),
            )
        }
        content()
    }
}

/** A stylised vinyl record. Rotates gently while the track is playing. */
@Composable
fun VinylDisc(
    modifier: Modifier = Modifier,
    rotating: Boolean = false,
    accent: Color = MaterialTheme.colorScheme.primary,
) {
    val transition = rememberInfiniteTransition(label = "vinylSpin")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(9000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "vinylAngle",
    )
    val vinyl = BuffoTheme.colors.vinyl
    val tertiary = MaterialTheme.colorScheme.tertiary
    androidx.compose.foundation.Canvas(
        modifier = modifier.graphicsLayer {
            rotationZ = if (rotating) angle else 0f
        },
    ) {
        val radius = size.minDimension / 2f
        val center = Offset(size.width / 2f, size.height / 2f)
        drawCircle(color = vinyl, radius = radius)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color.White.copy(alpha = 0.12f), Color.Transparent),
                center = Offset(size.width * 0.32f, size.height * 0.26f),
                radius = radius * 0.85f,
            ),
            radius = radius,
        )
        for (index in 1..8) {
            val fraction = 0.52f + index * 0.055f
            drawCircle(
                color = Color.White.copy(alpha = 0.055f),
                radius = radius * fraction,
                center = center,
                style = Stroke(width = 1.dp.toPx()),
            )
        }
        drawCircle(
            brush = Brush.sweepGradient(
                colors = listOf(
                    accent.copy(alpha = 0.95f),
                    Color(0xFFFF7E5F),
                    tertiary.copy(alpha = 0.9f),
                    accent.copy(alpha = 0.95f),
                ),
            ),
            radius = radius * 0.30f,
            center = center,
        )
        drawCircle(color = vinyl, radius = radius * 0.065f, center = center)
        drawCircle(color = Color.White.copy(alpha = 0.22f), radius = radius * 0.02f, center = center)
        drawArc(
            color = Color.White.copy(alpha = 0.14f),
            startAngle = 205f,
            sweepAngle = 60f,
            useCenter = false,
            topLeft = Offset(center.x - radius * 0.84f, center.y - radius * 0.84f),
            size = Size(radius * 1.68f, radius * 1.68f),
            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round),
        )
    }
}

/** Four animated bars used as a live "now playing" indicator. */
@Composable
fun EqualizerBars(
    modifier: Modifier = Modifier,
    playing: Boolean,
    color: Color = MaterialTheme.colorScheme.primary,
) {
    val transition = rememberInfiniteTransition(label = "equalizer")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "equalizerPhase",
    )
    androidx.compose.foundation.Canvas(modifier = modifier) {
        val count = 4
        val gap = size.width / (count * 2f + 1f)
        val barWidth = gap
        for (index in 0 until count) {
            val wave = (sin(phase * 2f * PI.toFloat() + index * 1.35f) + 1f) / 2f
            val factor = if (playing) 0.28f + 0.72f * wave else 0.22f + 0.16f * index / count
            val barHeight = size.height * factor
            drawRoundRect(
                color = color.copy(alpha = if (playing) 0.95f else 0.45f),
                topLeft = Offset(gap + index * (barWidth + gap), size.height - barHeight),
                size = Size(barWidth, barHeight),
                cornerRadius = CornerRadius(barWidth / 2f),
            )
        }
    }
}

/** Circular tonal icon button with a small spring press. */
@Composable
fun BuffoIconButton(
    icon: ImageVector,
    onClick: () -> Unit,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    iconSize: Dp = 22.dp,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.9f else 1f,
        animationSpec = BuffoMotion.fastSpatial(),
        label = "iconButtonScale",
    )
    Box(
        modifier = modifier
            .size(48.dp)
            .scale(scale)
            .clip(PillShape)
            .background(containerColor)
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = contentColor,
            modifier = Modifier.size(iconSize),
        )
    }
}

/** Pill call-to-action with the warm primary fill and a springy press. */
@Composable
fun BuffoPrimaryPill(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(horizontal = 22.dp, vertical = 14.dp),
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.96f else 1f,
        animationSpec = BuffoMotion.fastSpatial(),
        label = "pillScale",
    )
    val color = if (enabled) MaterialTheme.colorScheme.primary
    else MaterialTheme.colorScheme.surfaceContainerHighest
    val contentColor = if (enabled) MaterialTheme.colorScheme.onPrimary
    else MaterialTheme.colorScheme.onSurfaceVariant
    Surface(
        shape = PillShape,
        color = color,
        contentColor = contentColor,
        modifier = modifier
            .scale(scale)
            .clip(PillShape)
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            ),
    ) {
        Row(
            modifier = Modifier.padding(contentPadding),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Small tonal label used for metadata over artwork or beside a heading. */
@Composable
fun BuffoTonalTag(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    contentColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    Surface(shape = PillShape, color = color, contentColor = contentColor, modifier = modifier) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
        )
    }
}
