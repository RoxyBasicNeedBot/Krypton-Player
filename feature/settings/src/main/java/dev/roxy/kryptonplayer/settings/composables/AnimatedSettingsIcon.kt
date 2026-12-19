// Adapted in part from Mochy Music v10.4.0 (5812043e), GPL-3.0:
// https://github.com/realidkroo/Mochy-Music
package dev.roxy.kryptonplayer.settings.composables

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * Micro-animation variants for settings & hub icons inspired by Mochy Music v10.4.0:
 * - [SPIN]: crisp gear rotation (updates, general, settings)
 * - [BOUNCE]: elastic spring scale pulse (player, audio)
 * - [SWIPE]: damped horizontal slide (gestures, sliders)
 * - [PULSE]: concurrent scale + opacity heartbeat (appearance, lyrics, stats)
 * - [SHAKE]: subtle micro wiggle (notifications, alerts)
 * - [SLIDE_UP]: concurrent upward spring arrival + fade (backup, dump log, watch party)
 * - [GROW]: spring pop with overshoot (library, decoder, storage)
 * - [FLIP]: subtle 3D tilt turn (about, licenses)
 */
enum class SettingsIconAnimation {
    SPIN,
    BOUNCE,
    SWIPE,
    PULSE,
    SHAKE,
    SLIDE_UP,
    GROW,
    FLIP,
}

@Composable
fun AnimatedSettingsIcon(
    icon: ImageVector,
    animationType: SettingsIconAnimation,
    tint: Color,
    modifier: Modifier = Modifier,
    triggerKey: Any = Unit,
    iconSize: Dp = 26.dp,
) {
    AnimatedSettingsIconContainer(
        animationType = animationType,
        triggerKey = triggerKey,
        modifier = modifier,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(iconSize),
        )
    }
}

@Composable
fun AnimatedSettingsIcon(
    painter: Painter,
    animationType: SettingsIconAnimation,
    tint: Color,
    modifier: Modifier = Modifier,
    triggerKey: Any = Unit,
    iconSize: Dp = 26.dp,
) {
    AnimatedSettingsIconContainer(
        animationType = animationType,
        triggerKey = triggerKey,
        modifier = modifier,
    ) {
        Icon(
            painter = painter,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(iconSize),
        )
    }
}

@Composable
fun AnimatedSettingsIcon(
    @DrawableRes iconRes: Int,
    animationType: SettingsIconAnimation,
    tint: Color,
    modifier: Modifier = Modifier,
    triggerKey: Any = Unit,
    iconSize: Dp = 26.dp,
) {
    AnimatedSettingsIconContainer(
        animationType = animationType,
        triggerKey = triggerKey,
        modifier = modifier,
    ) {
        Icon(
            painter = painterResource(id = iconRes),
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(iconSize),
        )
    }
}

@Composable
private fun AnimatedSettingsIconContainer(
    animationType: SettingsIconAnimation,
    triggerKey: Any,
    modifier: Modifier,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val scale = remember { Animatable(1f) }
    val alpha = remember { Animatable(1f) }
    val rotationZ = remember { Animatable(0f) }
    val rotationX = remember { Animatable(0f) }
    val offsetX = remember { Animatable(0f) }
    val offsetY = remember { Animatable(0f) }

    LaunchedEffect(triggerKey, animationType) {
        scale.snapTo(1f)
        alpha.snapTo(1f)
        rotationZ.snapTo(0f)
        rotationX.snapTo(0f)
        offsetX.snapTo(0f)
        offsetY.snapTo(0f)

        when (animationType) {
            SettingsIconAnimation.SPIN -> {
                rotationZ.animateTo(
                    targetValue = 360f,
                    animationSpec = spring(
                        dampingRatio = 0.72f,
                        stiffness = 220f,
                    ),
                )
            }
            SettingsIconAnimation.BOUNCE -> {
                scale.animateTo(0.84f, tween(durationMillis = 80, easing = FastOutSlowInEasing))
                scale.animateTo(1.14f, tween(durationMillis = 150, easing = FastOutSlowInEasing))
                scale.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(
                        dampingRatio = 0.52f,
                        stiffness = 440f,
                    ),
                )
            }
            SettingsIconAnimation.SWIPE -> {
                val shiftPx = with(density) { 3.5.dp.toPx() }
                offsetX.animateTo(shiftPx, tween(durationMillis = 120, easing = FastOutSlowInEasing))
                offsetX.animateTo(-shiftPx, tween(durationMillis = 150, easing = FastOutSlowInEasing))
                offsetX.animateTo(
                    targetValue = 0f,
                    animationSpec = spring(
                        dampingRatio = 0.68f,
                        stiffness = 380f,
                    ),
                )
            }
            SettingsIconAnimation.PULSE -> {
                coroutineScope {
                    launch {
                        alpha.animateTo(0.58f, tween(durationMillis = 155, easing = FastOutSlowInEasing))
                        alpha.animateTo(1f, tween(durationMillis = 220, easing = FastOutSlowInEasing))
                    }
                    launch {
                        scale.animateTo(1.12f, tween(durationMillis = 155, easing = FastOutSlowInEasing))
                        scale.animateTo(
                            targetValue = 1f,
                            animationSpec = spring(
                                dampingRatio = 0.62f,
                                stiffness = 420f,
                            ),
                        )
                    }
                }
            }
            SettingsIconAnimation.SHAKE -> {
                rotationZ.animateTo(-6f, tween(durationMillis = 50))
                rotationZ.animateTo(6f, tween(durationMillis = 65))
                rotationZ.animateTo(-3.5f, tween(durationMillis = 60))
                rotationZ.animateTo(3.5f, tween(durationMillis = 60))
                rotationZ.animateTo(
                    targetValue = 0f,
                    animationSpec = spring(
                        dampingRatio = 0.65f,
                        stiffness = Spring.StiffnessHigh,
                    ),
                )
            }
            SettingsIconAnimation.SLIDE_UP -> {
                val startPx = with(density) { 5.dp.toPx() }
                offsetY.snapTo(startPx)
                alpha.snapTo(0.25f)
                coroutineScope {
                    launch {
                        alpha.animateTo(1f, tween(durationMillis = 240, easing = FastOutSlowInEasing))
                    }
                    launch {
                        offsetY.animateTo(
                            targetValue = 0f,
                            animationSpec = spring(
                                dampingRatio = 0.66f,
                                stiffness = 420f,
                            ),
                        )
                    }
                }
            }
            SettingsIconAnimation.GROW -> {
                scale.snapTo(0.68f)
                alpha.snapTo(0.45f)
                coroutineScope {
                    launch {
                        alpha.animateTo(1f, tween(durationMillis = 180, easing = FastOutSlowInEasing))
                    }
                    launch {
                        scale.animateTo(1.12f, tween(durationMillis = 200, easing = FastOutSlowInEasing))
                        scale.animateTo(
                            targetValue = 1f,
                            animationSpec = spring(
                                dampingRatio = 0.55f,
                                stiffness = 460f,
                            ),
                        )
                    }
                }
            }
            SettingsIconAnimation.FLIP -> {
                rotationX.animateTo(
                    targetValue = 360f,
                    animationSpec = tween(durationMillis = 520, easing = FastOutSlowInEasing),
                )
            }
        }
    }

    Box(
        modifier = modifier.graphicsLayer {
            scaleX = scale.value
            scaleY = scale.value
            this.alpha = alpha.value
            this.rotationZ = rotationZ.value
            this.rotationX = rotationX.value
            this.translationX = offsetX.value
            this.translationY = offsetY.value
            cameraDistance = 12f * this.density
            compositingStrategy = CompositingStrategy.ModulateAlpha
        },
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}
