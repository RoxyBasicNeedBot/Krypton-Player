package dev.roxy.kryptonplayer.settings.composables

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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Micro-animation variants for settings icons inspired by Mochi Music & animateicons:
 * - [SPIN]: gear rotation (updates, general, settings)
 * - [BOUNCE]: elastic scale pulse (player, audio)
 * - [SWIPE]: crisp horizontal slide (gestures, sliders)
 * - [PULSE]: scale + opacity heartbeat (appearance, lyrics, stats)
 * - [SHAKE]: subtle micro wiggle (notifications, alerts)
 * - [SLIDE_UP]: upward arrival + fade (backup, dump log, watch party)
 * - [GROW]: scale pop with spring overshoot (library, decoder, storage)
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
                    360f,
                    animationSpec = tween(durationMillis = 560, easing = FastOutSlowInEasing),
                )
            }
            SettingsIconAnimation.BOUNCE -> {
                scale.animateTo(0.84f, tween(90))
                scale.animateTo(1.14f, tween(170, easing = FastOutSlowInEasing))
                scale.animateTo(
                    1f,
                    spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
                )
            }
            SettingsIconAnimation.SWIPE -> {
                val shiftPx = with(density) { 3.5.dp.toPx() }
                offsetX.animateTo(shiftPx, tween(130, easing = FastOutSlowInEasing))
                offsetX.animateTo(-shiftPx, tween(170, easing = FastOutSlowInEasing))
                offsetX.animateTo(0f, spring(stiffness = Spring.StiffnessMediumLow))
            }
            SettingsIconAnimation.PULSE -> {
                alpha.animateTo(0.58f, tween(170, easing = FastOutSlowInEasing))
                scale.animateTo(1.12f, tween(170, easing = FastOutSlowInEasing))
                alpha.animateTo(1f, tween(210, easing = FastOutSlowInEasing))
                scale.animateTo(1f, tween(210, easing = FastOutSlowInEasing))
            }
            SettingsIconAnimation.SHAKE -> {
                rotationZ.animateTo(-5f, tween(55))
                rotationZ.animateTo(5f, tween(70))
                rotationZ.animateTo(-3.5f, tween(65))
                rotationZ.animateTo(3.5f, tween(65))
                rotationZ.animateTo(0f, spring(stiffness = Spring.StiffnessHigh))
            }
            SettingsIconAnimation.SLIDE_UP -> {
                val startPx = with(density) { 5.dp.toPx() }
                offsetY.snapTo(startPx)
                alpha.snapTo(0.25f)
                alpha.animateTo(1f, tween(260, easing = FastOutSlowInEasing))
                offsetY.animateTo(
                    0f,
                    spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
                )
            }
            SettingsIconAnimation.GROW -> {
                scale.snapTo(0.65f)
                scale.animateTo(1.12f, tween(240, easing = FastOutSlowInEasing))
                scale.animateTo(
                    1f,
                    spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
                )
            }
            SettingsIconAnimation.FLIP -> {
                rotationX.animateTo(
                    360f,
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
        },
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}
