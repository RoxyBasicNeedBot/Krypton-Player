// Ported & adapted from Mochy Music's LyricsInterludeDots.kt:
// https://github.com/realidkroo/Mochy-Music
package dev.roxy.kryptonplayer.feature.player.ui.lyrics

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin

private val DotSize = 12.dp
private val DotGap = 7.dp
private val RowHeight = 56.dp
private const val DOT_COUNT = 3
private const val DOT_FADE_FRACTION = 0.55f
private const val FINALE_FRACTION = 0.88f
private const val REST_ALPHA = 0.30f
private const val GLOW_FADE_MS = 900f
private const val POP_STAGGER_MS = 70L

@Composable
internal fun LyricsInterludeRow(
    startMs: Long,
    endMs: Long,
    active: Boolean,
    isPlaying: Boolean,
    positionProvider: () -> Long,
    centered: Boolean = false,
    horizontalAlignment: Alignment.Horizontal? = null,
    modifier: Modifier = Modifier,
) {
    val resolvedAlign = horizontalAlignment ?: if (centered) Alignment.CenterHorizontally else Alignment.Start
    val boxAlign = when (resolvedAlign) {
        Alignment.CenterHorizontally -> Alignment.Center
        Alignment.End -> Alignment.CenterEnd
        else -> Alignment.CenterStart
    }
    val span = (endMs - startMs).coerceAtLeast(1L).toFloat()

    val expandState = animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = if (active) {
            spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessLow)
        } else {
            tween(durationMillis = LYRICS_RECENTER_DURATION_MS, easing = LyricsSmoothRecenterEasing)
        },
        label = "interludeExpand",
    )

    var popStage by remember(startMs, endMs) { mutableIntStateOf(0) }
    LaunchedEffect(active, startMs, endMs) {
        if (!active) {
            popStage = 0
            return@LaunchedEffect
        }
        popStage = 1
        delay(POP_STAGGER_MS)
        popStage = 2
        delay(POP_STAGGER_MS)
        popStage = 3
    }

    var framePosMs by remember(startMs, endMs) { mutableLongStateOf(positionProvider()) }
    LaunchedEffect(active, isPlaying, startMs, endMs) {
        var lastPos = positionProvider()
        while (active || expandState.value > 0.005f) {
            val pos = positionProvider()
            framePosMs = pos
            if (!isPlaying && pos == lastPos) {
                delay(180L)
            } else {
                lastPos = pos
                withFrameNanos { }
            }
        }
    }

    val pop0 by animateFloatAsState(
        targetValue = if (active && popStage >= 1) 1f else 0f,
        animationSpec = if (active) spring(dampingRatio = 0.55f, stiffness = 260f) else tween(475),
        label = "dotPop0",
    )
    val pop1 by animateFloatAsState(
        targetValue = if (active && popStage >= 2) 1f else 0f,
        animationSpec = if (active) spring(dampingRatio = 0.55f, stiffness = 260f) else tween(475),
        label = "dotPop1",
    )
    val pop2 by animateFloatAsState(
        targetValue = if (active && popStage >= 3) 1f else 0f,
        animationSpec = if (active) spring(dampingRatio = 0.55f, stiffness = 260f) else tween(475),
        label = "dotPop2",
    )

    val pops = remember(pop0, pop1, pop2) { floatArrayOf(pop0, pop1, pop2) }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints)
                val h = (placeable.height * expandState.value).roundToInt().coerceAtLeast(0)
                layout(placeable.width, h) {
                    placeable.placeRelative(0, 0)
                }
            }
            .graphicsLayer { alpha = expandState.value.coerceIn(0f, 1f) }
            .padding(horizontal = if (horizontalAlignment != null || centered) 0.dp else LYRICS_ANCHORED_PADDING),
        contentAlignment = boxAlign,
    ) {
        Canvas(
            modifier = Modifier
                .height(RowHeight)
                .fillMaxWidth(),
        ) {
            val dotPx = DotSize.toPx()
            val radius = dotPx / 2f
            val gapPx = DotGap.toPx()
            val totalDotsW = DOT_COUNT * dotPx + (DOT_COUNT - 1) * gapPx
            val startX = when (resolvedAlign) {
                Alignment.CenterHorizontally -> (size.width - totalDotsW) * 0.5f + radius
                Alignment.End -> size.width - totalDotsW + radius
                else -> radius
            }
            val progress = ((framePosMs - startMs) / span).coerceIn(0f, 1f)
            val finale = smoothStep((progress - FINALE_FRACTION) / (1f - FINALE_FRACTION))
            val finalePulse = sin(PI.toFloat() * finale) * 0.7f
            val nowMs = framePosMs.toFloat()

            for (i in 0 until DOT_COUNT) {
                val pop = pops[i].coerceIn(0f, 1.25f)
                val slotStart = i.toFloat() / DOT_COUNT.toFloat()
                val fill = smoothStep((progress - slotStart) * DOT_COUNT / DOT_FADE_FRACTION)
                val litAt = slotStart + DOT_FADE_FRACTION / DOT_COUNT.toFloat()
                val glowDecay = if (progress > litAt) {
                    exp(-((progress - litAt) * span) / GLOW_FADE_MS)
                } else {
                    fill
                }
                val glow = (glowDecay * 0.55f + finalePulse).coerceIn(0f, 1f)
                val bobY = sin((nowMs / 2600f) * (2f * PI.toFloat()) - i * 0.9f) * 1.8.dp.toPx()
                val cx = startX + i * (dotPx + gapPx)
                val cy = size.height / 2f + bobY
                val dotAlpha = ((REST_ALPHA + 0.70f * fill) * pop).coerceIn(0f, 1f)

                if (glow > 0.02f) {
                    drawCircle(
                        color = Color.White.copy(alpha = (0.28f * glow * pop).coerceIn(0f, 0.55f)),
                        radius = radius * (1.8f + 0.45f * glow),
                        center = Offset(cx, cy),
                    )
                }
                drawCircle(
                    color = Color.White.copy(alpha = (dotAlpha * (0.75f + 0.25f * fill)).coerceIn(0f, 1f)),
                    radius = (radius * pop).coerceAtLeast(0.1f),
                    center = Offset(cx, cy),
                )
            }
        }
    }
}
