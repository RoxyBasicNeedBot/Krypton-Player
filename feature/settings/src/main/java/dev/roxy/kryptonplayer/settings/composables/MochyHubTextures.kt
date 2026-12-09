package dev.roxy.kryptonplayer.settings.composables

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.roxy.kryptonplayer.core.ui.R
import dev.roxy.kryptonplayer.core.ui.components.MochyMotion
import dev.roxy.kryptonplayer.core.ui.components.press3D
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Retained card surface role enum for caller compatibility across Mochi Hub and All Settings.
 * All cards render with clean, velvety matte obsidian tones without procedural noise overlays.
 */
enum class MochyCardTexture {
    DOT_MATRIX,
    DIAGONAL_GRAIN,
    CONCENTRIC_RADAR,
    AURORA_MESH,
}

private val CardSurfaceTop = Color(0xFF16181E)
private val CardSurfaceTopElevated = Color(0xFF1A1C23)
private val CardSurfaceTopPressed = Color(0xFF1E2129)
private val CardSurfaceBottom = Color(0xFF121318)
private val CardSurfaceBottomPressed = Color(0xFF16181E)
private val CardHairlineBorderColor = Color(0xFF262933)
private const val CardHairlineBorderAlpha = 0.72f
private const val CardHairlineBorderPressedAlpha = 0.92f

/**
 * Staggered spring reveal used across Mochi Hub cards for fluid entrance choreography.
 */
@Composable
fun MochyStaggeredReveal(
    index: Int,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val progress = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        delay((index * 42L).coerceAtMost(320L))
        progress.animateTo(
            targetValue = 1f,
            animationSpec = MochyMotion.SpringSmooth,
        )
    }

    Box(
        modifier = modifier.graphicsLayer {
            val t = progress.value
            alpha = t.coerceIn(0f, 1f)
            translationY = (1f - t) * 26.dp.toPx()
            val s = 0.965f + 0.035f * t
            scaleX = s
            scaleY = s
        },
    ) {
        content()
    }
}

/**
 * Signature Mochi Music matte obsidian card with:
 * - Smooth velvety vertical matte gradient (`#16181E` / elevated `#1A1C23` -> `#121318`)
 * - Subtle `0.75.dp` cool hairline border without bright white top bevels or procedural noise
 * - Interactive 3D perspective tilt ([press3D]) towards touch position when clickable
 */
@Composable
fun MochyGlassCard(
    modifier: Modifier = Modifier,
    @Suppress("UNUSED_PARAMETER") texture: MochyCardTexture = MochyCardTexture.DOT_MATRIX,
    cornerRadius: Dp = 24.dp,
    enable3DTilt: Boolean = true,
    maxTilt: Float = 4.2f,
    @Suppress("UNUSED_PARAMETER") shimmerSweep: Boolean = false,
    elevated: Boolean = false,
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val shape = RoundedCornerShape(cornerRadius)
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val borderAlpha by animateFloatAsState(
        targetValue = if (isPressed && onClick != null) {
            CardHairlineBorderPressedAlpha
        } else {
            CardHairlineBorderAlpha
        },
        animationSpec = MochyMotion.SpringSnappy,
        label = "mochy_card_border_alpha",
    )

    val topSurface = when {
        isPressed && onClick != null -> CardSurfaceTopPressed
        elevated -> CardSurfaceTopElevated
        else -> CardSurfaceTop
    }
    val bottomSurface = if (isPressed && onClick != null) {
        CardSurfaceBottomPressed
    } else {
        CardSurfaceBottom
    }

    Box(
        modifier = modifier
            .then(
                if (enable3DTilt && onClick != null) {
                    Modifier.press3D(maxTilt = maxTilt, pressedScale = 0.978f)
                } else {
                    Modifier
                },
            )
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(topSurface, bottomSurface),
                ),
            )
            .border(
                width = 0.75.dp,
                color = CardHairlineBorderColor.copy(alpha = borderAlpha),
                shape = shape,
            )
            .then(
                if (onClick != null) {
                    Modifier.clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        onClick = onClick,
                    )
                } else {
                    Modifier
                },
            ),
        content = content,
    )
}

/**
 * Interactive floating Mochi mascot emblem with breathing float and tap-to-bounce spring reaction
 * framed in a clean matte obsidian card badge.
 */
@Composable
fun MochyFloatingMascotStage(
    modifier: Modifier = Modifier,
    size: Dp = 88.dp,
    onEasterEggTap: (() -> Unit)? = null,
) {
    val haptic = LocalHapticFeedback.current
    var tapCount by remember { mutableIntStateOf(0) }
    val popScale = remember { Animatable(1f) }
    val popRotation = remember { Animatable(0f) }

    val infiniteTransition = rememberInfiniteTransition(label = "mochy_mascot_stage")
    val floatY by infiniteTransition.animateFloat(
        initialValue = -3.5f,
        targetValue = 3.5f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "mascot_float",
    )

    LaunchedEffect(tapCount) {
        if (tapCount > 0) {
            launch {
                popScale.snapTo(0.84f)
                popScale.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMedium,
                    ),
                )
            }
            launch {
                val targetSpin = if (tapCount % 2 == 0) 14f else -14f
                popRotation.animateTo(targetSpin, tween(110))
                popRotation.animateTo(
                    targetValue = 0f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMedium,
                    ),
                )
            }
        }
    }

    Box(
        modifier = modifier
            .size(size)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                tapCount += 1
                onEasterEggTap?.invoke()
            },
        contentAlignment = Alignment.Center,
    ) {
        // Core matte obsidian emblem with floating Mochi mascot icon
        Box(
            modifier = Modifier
                .size(size * 0.72f)
                .graphicsLayer {
                    translationY = floatY.dp.toPx()
                    scaleX = popScale.value
                    scaleY = popScale.value
                    rotationZ = popRotation.value
                }
                .clip(RoundedCornerShape(20.dp))
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            CardSurfaceTopElevated,
                            CardSurfaceBottom,
                        ),
                    ),
                )
                .border(
                    width = 0.75.dp,
                    color = CardHairlineBorderColor.copy(alpha = CardHairlineBorderAlpha),
                    shape = RoundedCornerShape(20.dp),
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(id = R.drawable.ic_launcher_monochrome),
                contentDescription = "Krypton Hub Emblem",
                tint = Color.White,
                modifier = Modifier.size(size * 0.44f),
            )
        }
    }
}
