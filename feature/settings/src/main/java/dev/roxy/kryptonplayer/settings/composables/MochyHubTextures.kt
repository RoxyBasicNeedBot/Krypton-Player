// Ported & adapted from Mochy Music v10.4.0 (5812043e), GPL-3.0:
// https://github.com/realidkroo/Mochy-Music
package dev.roxy.kryptonplayer.settings.composables

import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.Shader
import android.os.Build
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
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import dev.roxy.kryptonplayer.core.ui.R
import dev.roxy.kryptonplayer.core.ui.components.HapticCue
import dev.roxy.kryptonplayer.core.ui.components.LocalMochyHaptics
import dev.roxy.kryptonplayer.core.ui.components.MochyMotion
import dev.roxy.kryptonplayer.core.ui.components.press3D
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Mochi Music v10.4.0 (`5812043e`) Hub surface & accent tokens adapted for pure AMOLED Krypton Player.
 */
internal object MochyV10Tokens {
    val Canvas = Color(0xFF000000)
    val PageCard = Color(0xFF131313)
    val PageCardPressed = Color(0xFF1B1B1F)
    val IdCardSurface = Color(0xFF171717)
    val IdCardStripBg = Color(0xFF222222)
    val IdCardStripText = Color(0xFFDCDCDC)
    val IdCardBodyText = Color(0xFFE0E0E0)
    val IdCardMutedText = Color(0xFF8A8A8A)
    val HeaderSurfaceDark = Color(0xFF0A0A0A)
    val HeaderSurfaceDots = Color(0xFF161616)
    val HeaderSurfaceText = Color(0xFF121212)
    val SectionHeadingColor = Color(0xFFD6D6D6)
    val TileLabelColor = Color(0xFFEAEAEA)
    val MutedLabelColor = Color(0xFFA0A0A0)
    val SubtleLabelColor = Color(0xFF8E8E8E)
    val StarWarmTint = Color(0xFF3A3522)
    val TriangleCoolTint = Color(0xFF282F37)
    val UpdatePillBg = Color(0xFF1F4D2A)
    val UpdatePillFg = Color(0xFF6EF087)
    val Border = Color(0xFF262933).copy(alpha = 0.72f)
    val BorderPressed = Color(0xFF3A3E4D).copy(alpha = 0.90f)
    val FlatBarScrimAlpha = 0.72f
}

/**
 * Retained card surface role enum for caller compatibility across Mochi Hub and All Settings.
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
 * Shared single-frame clock modeled after Mochi v10.4.0's `RecapTime`:
 * drives giant sliding wordmarks and subtle ID-card sway solely in draw/layer lambdas
 * so idle animations never trigger recomposition.
 */
internal object MochyV10Clock {
    private val epoch = System.nanoTime()
    fun seconds(frameNanos: Long): Double = (frameNanos - epoch) / 1_000_000_000.0
}

@Stable
internal class MochyV10Time {
    var frameNanos by mutableLongStateOf(System.nanoTime())

    val seconds: Double get() = MochyV10Clock.seconds(frameNanos)

    /** Seconds wrapped to a compact range for sin/cos sway precision. */
    val sway: Float get() = (seconds % 3600.0).toFloat()
}

@Composable
internal fun rememberMochyV10Time(
    running: Boolean = true,
    held: () -> Boolean = { false },
): MochyV10Time {
    val time = remember { MochyV10Time() }
    val isHeld by rememberUpdatedState(held)
    LaunchedEffect(running) {
        if (!running) return@LaunchedEffect
        while (true) {
            if (isHeld()) {
                snapshotFlow { isHeld() }.first { !it }
            }
            withInfiniteAnimationFrameNanos { time.frameNanos = it }
        }
    }
    return time
}

internal fun mochyEaseOutCubic(t: Float): Float {
    val inv = 1f - t.coerceIn(0f, 1f)
    return 1f - inv * inv * inv
}

internal fun mochyLerpF(a: Float, b: Float, t: Float): Float = a + (b - a) * t

/**
 * Lightweight draw-phase tactile press scale matching Mochi v10.4.0 `ProfileScreen.kt`.
 */
internal fun Modifier.mochyTactilePress(
    interactionSource: InteractionSource,
    pressedScale: Float = 0.972f,
    enableHaptic: Boolean = true,
): Modifier = composed {
    val haptics = LocalMochyHaptics.current
    val pressed by interactionSource.collectIsPressedAsState()
    LaunchedEffect(pressed, enableHaptic) {
        if (pressed && enableHaptic) {
            haptics.play(HapticCue.TAP)
        }
    }
    val scaleState = animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = spring(
            dampingRatio = 0.65f,
            stiffness = 620f,
        ),
        label = "mochy10_tactile_press",
    )
    graphicsLayer {
        val s = scaleState.value
        scaleX = s
        scaleY = s
    }
}

/**
 * Guarded API 31+ Gaussian blur RenderEffect for smooth element blur-morph transitions.
 */
internal fun createMochy10ElementBlur(radiusPx: Float): RenderEffect? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || radiusPx <= 0.5f) return null
    return runCatching {
        AndroidRenderEffect
            .createBlurEffect(radiusPx, radiusPx, Shader.TileMode.CLAMP)
            .asComposeRenderEffect()
    }.getOrNull()
}

/**
 * Mochi v10.4.0 square dot-grid pattern: a single tiled ImageBitmap rendered via ShaderBrush.
 */
internal fun Modifier.mochyDotGrid(
    color: () -> Color,
    alpha: () -> Float = { 1f },
    spacing: Dp = 17.dp,
    radius: Dp = 1.3.dp,
): Modifier = drawWithCache {
    val step = spacing.toPx().roundToInt().coerceAtLeast(4)
    val tile = ImageBitmap(step, step)
    Canvas(tile).drawCircle(
        center = Offset(step / 2f, step / 2f),
        radius = radius.toPx(),
        paint = Paint().apply {
            this.color = Color.White
            isAntiAlias = true
        },
    )
    val brush = ShaderBrush(ImageShader(tile, TileMode.Repeated, TileMode.Repeated))
    var lastColor = Color.Unspecified
    var filter: ColorFilter? = null
    onDrawBehind {
        val a = alpha()
        if (a <= 0.004f) return@onDrawBehind
        val c = color()
        if (c != lastColor) {
            lastColor = c
            filter = ColorFilter.tint(c, BlendMode.SrcIn)
        }
        drawRect(brush, alpha = a, colorFilter = filter)
    }
}

/**
 * Half-resolution cached wordmark texture matching Mochi v10.4.0's `GiantTextState` + `GiantPainter`:
 * renders a giant vertically-oriented scrolling column behind the dot-grid header with zero
 * per-frame glyph path fills or draw-phase allocations.
 */
internal fun Modifier.mochyGiantWordmarkColumn(
    word: String,
    time: MochyV10Time,
    measurer: TextMeasurer,
    color: () -> Color,
    centerXFraction: Float = 0.86f,
    fontSizeDp: Dp = 172.dp,
    speedDpPerSec: Dp = 22.dp,
): Modifier = drawWithCache {
    val renderScale = 0.5f
    val fontPx = fontSizeDp.toPx()
    val sizePx = fontPx * renderScale
    val style = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Black,
        fontSize = (sizePx / density / fontScale).sp,
        letterSpacing = (-0.03).em,
        color = Color.White,
    )
    val layout = measurer.measure(
        text = word,
        style = style,
        softWrap = false,
        maxLines = 1,
        overflow = TextOverflow.Visible,
    )
    val w = layout.size.width.coerceAtLeast(1)
    val h = layout.size.height.coerceAtLeast(1)
    val wordBitmap = ImageBitmap(w, h)
    CanvasDrawScope().draw(
        density = this,
        layoutDirection = LayoutDirection.Ltr,
        canvas = Canvas(wordBitmap),
        size = Size(w.toFloat(), h.toFloat()),
    ) {
        drawText(layout)
    }
    val capCenterY = (layout.firstBaseline - 0.727f * sizePx / 2f) / renderScale
    val tileWidth = (w + sizePx * 0.24f) / renderScale
    val drawSize = IntSize((w / renderScale).roundToInt(), (h / renderScale).roundToInt())
    val speedPx = speedDpPerSec.toPx()
    var lastColor = Color.Unspecified
    var filter: ColorFilter? = null

    onDrawBehind {
        val c = color()
        if (c != lastColor) {
            lastColor = c
            filter = ColorFilter.tint(c, BlendMode.SrcIn)
        }
        val span = hypot(size.width, size.height) * 1.15f
        val phase = -((time.seconds * speedPx) % tileWidth).toFloat()
        val tiles = ceil((phase + span / 2f) / tileWidth)
        var x = phase - tiles * tileWidth
        val top = -capCenterY

        translate(left = centerXFraction * size.width, top = size.height / 2f) {
            rotate(degrees = 90f, pivot = Offset.Zero) {
                while (x < span / 2f) {
                    drawImage(
                        image = wordBitmap,
                        dstOffset = IntOffset(x.roundToInt(), top.roundToInt()),
                        dstSize = drawSize,
                        colorFilter = filter,
                    )
                    x += tileWidth
                }
            }
        }
    }
}

/**
 * Smooth C1-continuous scalloped/wavy left edge for the Cinema Profile ID card's side marquee strip,
 * ported directly from Mochi v10.4.0 `ProfileIdCard.kt`.
 */
internal fun Modifier.mochyScallopedStripBackground(
    color: Color,
    waves: Int = 6,
): Modifier = drawWithCache {
    val waveH = size.height / waves
    val amp = (size.width * 0.16f).coerceAtMost(8f * density)
    val c = waveH * 0.18f
    val path = Path().apply {
        moveTo(amp, 0f)
        for (i in 0 until waves) {
            val y0 = i * waveH
            val yMid = y0 + waveH * 0.5f
            val y1 = (i + 1) * waveH
            cubicTo(amp, y0 + c, 0f, yMid - c, 0f, yMid)
            cubicTo(0f, yMid + c, amp, y1 - c, amp, y1)
        }
        lineTo(size.width, size.height)
        lineTo(size.width, 0f)
        close()
    }
    onDrawBehind {
        drawPath(path, color = color)
    }
}

internal fun buildMochyRoundedStarPath(
    center: Offset,
    outerRadius: Float,
    innerRadius: Float,
    points: Int = 5,
    rotationDeg: Float = 0f,
    cornerRatio: Float = 0.26f,
): Path {
    val total = points * 2
    val baseRad = rotationDeg * (PI / 180.0)
    val verts = Array(total) { i ->
        val r = if (i % 2 == 0) outerRadius else innerRadius
        val angle = baseRad - PI / 2.0 + i * (PI / points)
        Offset(center.x + (cos(angle) * r).toFloat(), center.y + (sin(angle) * r).toFloat())
    }
    return buildMochyRoundedVertexPath(verts, cornerRatio)
}

internal fun buildMochyRoundedPolygonPath(
    center: Offset,
    radius: Float,
    sides: Int,
    rotationDeg: Float = 0f,
    cornerRatio: Float = 0.28f,
): Path {
    val baseRad = rotationDeg * (PI / 180.0)
    val verts = Array(sides) { i ->
        val angle = baseRad - PI / 2.0 + i * (2.0 * PI / sides)
        Offset(center.x + (cos(angle) * radius).toFloat(), center.y + (sin(angle) * radius).toFloat())
    }
    return buildMochyRoundedVertexPath(verts, cornerRatio)
}

private fun buildMochyRoundedVertexPath(verts: Array<Offset>, cornerRatio: Float): Path = Path().apply {
    val n = verts.size
    for (i in 0 until n) {
        val prev = verts[(i - 1 + n) % n]
        val curr = verts[i]
        val next = verts[(i + 1) % n]
        val pIn = Offset(curr.x + (prev.x - curr.x) * cornerRatio, curr.y + (prev.y - curr.y) * cornerRatio)
        val pOut = Offset(curr.x + (next.x - curr.x) * cornerRatio, curr.y + (next.y - curr.y) * cornerRatio)
        if (i == 0) moveTo(pIn.x, pIn.y) else lineTo(pIn.x, pIn.y)
        quadraticTo(curr.x, curr.y, pOut.x, pOut.y)
    }
    close()
}

/**
 * Staggered spring reveal used across Mochi Hub and All Settings cards for fluid entrance choreography.
 */
@Composable
fun MochyStaggeredReveal(
    index: Int,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val progress = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        delay((index * 36L).coerceAtMost(260L))
        progress.animateTo(
            targetValue = 1f,
            animationSpec = MochyMotion.SpringSmooth,
        )
    }

    Box(
        modifier = modifier.graphicsLayer {
            val t = progress.value
            alpha = t.coerceIn(0f, 1f)
            translationY = (1f - t) * 22.dp.toPx()
            val s = 0.97f + 0.03f * t
            scaleX = s
            scaleY = s
        },
    ) {
        content()
    }
}

/**
 * Signature Mochi Music matte obsidian card with:
 * - Smooth velvety vertical matte gradient
 * - Subtle `0.75.dp` cool hairline border
 * - Interactive 3D perspective tilt ([press3D]) towards touch position when clickable
 */
@Composable
fun MochyGlassCard(
    modifier: Modifier = Modifier,
    @Suppress("UNUSED_PARAMETER") texture: MochyCardTexture = MochyCardTexture.DOT_MATRIX,
    cornerRadius: Dp = 22.dp,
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
                    Modifier.press3D(maxTilt = maxTilt, pressedScale = 0.972f)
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
 * Interactive floating Krypton emblem with breathing float and tap-to-bounce spring reaction.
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
