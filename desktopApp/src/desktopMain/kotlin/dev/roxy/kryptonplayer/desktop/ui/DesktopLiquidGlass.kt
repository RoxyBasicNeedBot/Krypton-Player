package dev.roxy.kryptonplayer.desktop.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.colorControls
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import kotlinx.coroutines.launch

/**
 * Applies Krypton Player's Liquid Glass refraction + blur + specular rim using `io.github.kyant0:backdrop`.
 * Gracefully degrades to crisp translucent Mochi obsidian when `backdrop` is null or blur is disabled.
 */
@Composable
fun Modifier.desktopLiquidGlass(
    backdrop: LayerBackdrop? = LocalBackdrop.current,
    shape: Shape = CircleShape,
    interactive: Boolean = true,
    blurRadiusDp: Dp = 16.dp,
    surfaceAlpha: Float = 0.44f,
    borderColor: Color = Color.White.copy(alpha = 0.16f),
    highlight: Highlight = Highlight.Default,
): Modifier {
    val blurEnabled = LocalLiquidGlassBlurEnabled.current
    val configuredBlur = LocalLiquidGlassBlurRadius.current
    val effectiveBlurDp = (blurRadiusDp.value * (configuredBlur / 22f).coerceIn(0.45f, 1.8f)).dp
    val scope = rememberCoroutineScope()
    val pressScale = remember { Animatable(1f) }
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    val hoverScale by animateFloatAsState(
        targetValue = if (interactive && isHovered) 1.02f else 1f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 420f),
        label = "glassHoverScale",
    )

    val baseGlass = if (backdrop != null && blurEnabled) {
        this.drawBackdrop(
            backdrop = backdrop,
            shape = { shape },
            highlight = { highlight },
            effects = {
                runCatching {
                    vibrancy()
                    colorControls(
                        brightness = 0.04f,
                        contrast = 1.02f,
                        saturation = 1.45f,
                    )
                    blur(effectiveBlurDp.toPx())
                    if (size.minDimension > 8f) {
                        lens(
                            refractionHeight = (size.minDimension * 0.20f).coerceAtMost(24.dp.toPx()),
                            refractionAmount = (size.minDimension * 0.48f).coerceAtMost(44.dp.toPx()),
                            depthEffect = false,
                        )
                    }
                }
            },
            onDrawSurface = {
                drawRect(Color.Black.copy(alpha = surfaceAlpha))
                if (interactive && isHovered) {
                    drawRect(Color.White.copy(alpha = 0.05f))
                }
            },
        )
    } else {
        this
            .clip(shape)
            .background(MochiPalette.Container.copy(alpha = if (isHovered && interactive) 0.96f else 0.90f), shape)
            .border(
                BorderStroke(
                    width = 1.dp,
                    color = if (interactive && isHovered) Color.White.copy(alpha = 0.24f) else borderColor,
                ),
                shape = shape,
            )
    }

    return if (interactive) {
        baseGlass
            .hoverable(interactionSource)
            .graphicsLayer {
                val combined = pressScale.value * hoverScale
                scaleX = combined
                scaleY = combined
            }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitFirstDown(requireUnconsumed = false)
                        scope.launch {
                            pressScale.animateTo(0.97f, spring(dampingRatio = 0.7f, stiffness = 500f))
                        }
                        waitForUpOrCancellation()
                        scope.launch {
                            pressScale.animateTo(1f, spring(dampingRatio = 0.65f, stiffness = 420f))
                        }
                    }
                }
            }
    } else {
        baseGlass
    }
}

/**
 * Frosted Mochi Obsidian surface for floating chrome bars, HUD cards, and desktop dialogs.
 */
@Composable
fun Modifier.desktopGlassSurface(
    backdrop: LayerBackdrop? = LocalBackdrop.current,
    shape: Shape = RoundedCornerShape(20.dp),
    tint: Color = MochiPalette.DockChrome.copy(alpha = 0.84f),
    blurRadiusDp: Dp = 20.dp,
    borderColor: Color = MochiPalette.DockBorder,
): Modifier {
    val blurEnabled = LocalLiquidGlassBlurEnabled.current
    val configuredBlur = LocalLiquidGlassBlurRadius.current
    val effectiveBlurDp = (blurRadiusDp.value * (configuredBlur / 22f).coerceIn(0.45f, 1.8f)).dp

    return if (backdrop != null && blurEnabled) {
        this
            .clip(shape)
            .drawBackdrop(
                backdrop = backdrop,
                shape = { shape },
                highlight = null,
                shadow = null,
                innerShadow = null,
                effects = {
                    runCatching {
                        vibrancy()
                        colorControls(
                            brightness = -0.02f,
                            contrast = 1.03f,
                            saturation = 1.1f,
                        )
                        blur(effectiveBlurDp.toPx())
                    }
                },
                onDrawSurface = {
                    drawRect(tint)
                },
            )
            .border(width = 1.dp, color = borderColor, shape = shape)
    } else {
        this
            .clip(shape)
            .background(tint.copy(alpha = maxOf(tint.alpha, 0.94f)), shape)
            .border(width = 1.dp, color = borderColor, shape = shape)
    }
}

/**
 * Pure Compose Multiplatform animated amber laser orbit around capsule borders (zero `android.graphics.*`).
 */
@Composable
fun Modifier.liquidGlassBorderLaser(
    laserColor: Color = MochiPalette.AmberLaser,
    coreColor: Color = MochiPalette.AmberCore,
    haloColor: Color = MochiPalette.AmberHalo,
    speedMillis: Int = 3600,
    strokeWidth: Dp = 1.4.dp,
    glowWidth: Dp = 4.2.dp,
    cornerRadius: Dp? = null,
): Modifier {
    val infiniteTransition = rememberInfiniteTransition(label = "desktopBorderLaser")
    val animatedAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = speedMillis, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "desktopBorderLaserAngle",
    )

    return this.drawWithCache {
        val width = size.width
        val height = size.height
        val centerOffset = Offset(width / 2f, height / 2f)
        val resolvedCornerRadius = cornerRadius?.toPx() ?: (minOf(width, height) / 2f)
        val strokeWidthPx = strokeWidth.toPx()
        val glowWidthPx = glowWidth.toPx()
        val innerRadius = (resolvedCornerRadius - strokeWidthPx / 2f).coerceAtLeast(0f)
        val scaleX = if (width > height && height > 0f) width / height else 1f
        val scaleY = if (height > width && width > 0f) height / width else 1f
        val maxRadius = maxOf(width, height).coerceAtLeast(1f)
        val layerPaint = Paint()

        val sweepBrush = Brush.sweepGradient(
            0.00f to Color.Transparent,
            0.02f to haloColor.copy(alpha = 0.14f),
            0.06f to laserColor.copy(alpha = 0.72f),
            0.09f to coreColor.copy(alpha = 1.0f),
            0.12f to laserColor.copy(alpha = 0.85f),
            0.17f to haloColor.copy(alpha = 0.45f),
            0.22f to haloColor.copy(alpha = 0.10f),
            0.26f to Color.Transparent,
            1.00f to Color.Transparent,
            center = centerOffset,
        )

        val glassBgBrush = Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.09f),
                Color.White.copy(alpha = 0.02f),
                Color.Black.copy(alpha = 0.28f),
            ),
        )

        val staticRimBrush = Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.20f),
                Color.White.copy(alpha = 0.06f),
                Color.White.copy(alpha = 0.12f),
            ),
        )

        onDrawWithContent {
            val bounds = Rect(Offset.Zero, size)

            // 1. Ambient outer halo along the capsule border
            drawContext.canvas.saveLayer(bounds, layerPaint)
            drawRoundRect(
                color = Color.White,
                topLeft = Offset.Zero,
                size = size,
                cornerRadius = CornerRadius(resolvedCornerRadius, resolvedCornerRadius),
                style = Stroke(width = glowWidthPx),
                alpha = 0.36f,
            )
            withTransform(
                transformBlock = {
                    scale(scaleX = scaleX, scaleY = scaleY, pivot = center)
                    rotate(degrees = animatedAngle, pivot = center)
                },
            ) {
                drawCircle(
                    brush = sweepBrush,
                    radius = maxRadius,
                    center = center,
                    blendMode = BlendMode.SrcIn,
                )
            }
            drawContext.canvas.restore()

            // 2. Content inside capsule
            drawContent()

            // 3. Specular liquid sheen
            drawRoundRect(
                brush = glassBgBrush,
                topLeft = Offset.Zero,
                size = size,
                cornerRadius = CornerRadius(resolvedCornerRadius, resolvedCornerRadius),
                blendMode = BlendMode.SrcOver,
            )

            // 4. Static delicate glass border
            drawRoundRect(
                brush = staticRimBrush,
                topLeft = Offset(strokeWidthPx / 2f, strokeWidthPx / 2f),
                size = Size(
                    width = (width - strokeWidthPx).coerceAtLeast(0f),
                    height = (height - strokeWidthPx).coerceAtLeast(0f),
                ),
                cornerRadius = CornerRadius(innerRadius, innerRadius),
                style = Stroke(width = 1.dp.toPx()),
            )

            // 5. Crisp travelling amber laser beam around the capsule edge
            drawContext.canvas.saveLayer(bounds, layerPaint)
            drawRoundRect(
                color = Color.White,
                topLeft = Offset(strokeWidthPx / 2f, strokeWidthPx / 2f),
                size = Size(
                    width = (width - strokeWidthPx).coerceAtLeast(0f),
                    height = (height - strokeWidthPx).coerceAtLeast(0f),
                ),
                cornerRadius = CornerRadius(innerRadius, innerRadius),
                style = Stroke(width = strokeWidthPx),
            )
            withTransform(
                transformBlock = {
                    scale(scaleX = scaleX, scaleY = scaleY, pivot = center)
                    rotate(degrees = animatedAngle, pivot = center)
                },
            ) {
                drawCircle(
                    brush = sweepBrush,
                    radius = maxRadius,
                    center = center,
                    blendMode = BlendMode.SrcIn,
                )
            }
            drawContext.canvas.restore()
        }
    }
}

@Composable
fun DesktopGlassCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(18.dp),
    containerColor: Color = MochiPalette.SurfaceVariant,
    hoverBorderColor: Color = MochiPalette.CardBorderHover,
    baseBorderColor: Color = MochiPalette.CardBorder,
    onClick: (() -> Unit)? = null,
    contentAlignment: Alignment = Alignment.TopStart,
    content: @Composable BoxScope.() -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    val border = if (onClick != null && isHovered) hoverBorderColor else baseBorderColor

    Box(
        modifier = modifier
            .clip(shape)
            .background(
                color = if (onClick != null && isHovered) MochiPalette.ContainerHigh else containerColor,
                shape = shape,
            )
            .border(width = 1.dp, color = border, shape = shape)
            .then(
                if (onClick != null) {
                    Modifier
                        .hoverable(interactionSource)
                        .pointerHoverIcon(PointerIcon.Hand)
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            onClick = onClick,
                        )
                } else {
                    Modifier
                },
            ),
        contentAlignment = contentAlignment,
        content = content,
    )
}

/**
 * Suspends single-key desktop playback shortcuts while a text field holds keyboard focus.
 */
fun Modifier.desktopInputGuard(): Modifier = composed {
    val guard = LocalKeyboardInputGuard.current
    var wasFocused by remember { mutableStateOf(false) }

    DisposableEffect(guard) {
        onDispose {
            if (wasFocused) {
                guard.activeInputCount = (guard.activeInputCount - 1).coerceAtLeast(0)
                wasFocused = false
            }
        }
    }

    onFocusChanged { focusState ->
        val nowFocused = focusState.isFocused
        if (nowFocused != wasFocused) {
            wasFocused = nowFocused
            guard.activeInputCount = if (nowFocused) {
                guard.activeInputCount + 1
            } else {
                (guard.activeInputCount - 1).coerceAtLeast(0)
            }
        }
    }
}
