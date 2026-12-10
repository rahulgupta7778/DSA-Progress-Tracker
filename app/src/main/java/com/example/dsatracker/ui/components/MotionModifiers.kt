package com.example.dsatracker.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/**
 * Crisp Linear/LeetCode-style one-shot staggered card entrance:
 * subtle 12dp upward glide + alpha fade + gentle 0.98->1.0 settle.
 */
fun Modifier.staggeredEntrance(
    index: Int,
    maxStaggerIndex: Int = 7,
    staggerStepMillis: Long = 32L,
    key: Any = Unit,
): Modifier = composed {
    val progress = remember(key) { Animatable(0f) }
    val risePx = with(LocalDensity.current) { 12.dp.toPx() }

    LaunchedEffect(key) {
        val delayMs = (index.coerceIn(0, maxStaggerIndex)) * staggerStepMillis
        if (delayMs > 0L) {
            delay(delayMs)
        }
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(
                durationMillis = 280,
                easing = FastOutSlowInEasing,
            ),
        )
    }

    this.graphicsLayer {
        val p = progress.value
        alpha = p
        translationY = (1f - p) * risePx
        val s = 0.982f + (0.018f * p)
        scaleX = s
        scaleY = s
    }
}

/**
 * Tactile spring press scale feedback for interactive cards and buttons.
 */
fun Modifier.pressSpringScale(
    interactionSource: InteractionSource,
    pressedScale: Float = 0.97f,
): Modifier = composed {
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) pressedScale else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "press_spring_scale",
    )
    this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * Smoothly counts up an integer metric from 0 on initial mount and interpolates
 * seamlessly whenever [targetValue] changes.
 */
@Composable
fun rememberAnimatedInt(
    targetValue: Int,
    durationMillis: Int = 520,
): Int {
    val animatable = remember { Animatable(0f) }
    LaunchedEffect(targetValue) {
        animatable.animateTo(
            targetValue = targetValue.toFloat(),
            animationSpec = tween(
                durationMillis = durationMillis,
                easing = FastOutSlowInEasing,
            ),
        )
    }
    return animatable.value.roundToInt()
}

/**
 * Mount-animated progress ratio (0f -> targetFraction) for completion rings and progress bars.
 */
@Composable
fun rememberAnimatedProgress(
    targetFraction: Float,
    durationMillis: Int = 680,
    delayMillis: Int = 0,
): Float {
    val clamped = targetFraction.coerceIn(0f, 1f)
    val animatable = remember { Animatable(0f) }
    LaunchedEffect(clamped) {
        if (delayMillis > 0 && animatable.value == 0f) {
            delay(delayMillis.toLong())
        }
        animatable.animateTo(
            targetValue = clamped,
            animationSpec = tween(
                durationMillis = durationMillis,
                easing = FastOutSlowInEasing,
            ),
        )
    }
    return animatable.value
}

/**
 * Smoothly animated M3 progress bar that sweeps cleanly from 0 on first render
 * and eases smoothly when underlying progress updates.
 */
@Composable
fun SmoothAnimatedProgressBar(
    targetFraction: Float,
    modifier: Modifier = Modifier,
    height: Dp = 6.dp,
    color: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = MaterialTheme.colorScheme.surfaceVariant,
    delayMillis: Int = 0,
) {
    val animatedFraction = rememberAnimatedProgress(
        targetFraction = targetFraction,
        durationMillis = 640,
        delayMillis = delayMillis,
    )
    val corner = height / 2f
    LinearProgressIndicator(
        progress = { animatedFraction },
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(corner)),
        color = color,
        trackColor = trackColor,
    )
}
