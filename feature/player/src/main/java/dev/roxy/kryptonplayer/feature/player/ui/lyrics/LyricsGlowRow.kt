// Ported & adapted from Mochy Music's LyricsGlowLine.kt:
// https://github.com/realidkroo/Mochy-Music
package dev.roxy.kryptonplayer.feature.player.ui.lyrics

import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import dev.roxy.kryptonplayer.core.ui.theme.JioHotstarFontFamily
import kotlinx.coroutines.delay
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.roundToInt

internal val LYRICS_ANCHORED_PADDING = 28.dp
internal val LYRICS_ZOOM_PADDING = 36.dp
internal const val LYRICS_RECENTER_DURATION_MS = 950
internal val LyricsSmoothRecenterEasing = CubicBezierEasing(0.42f, 0f, 0.16f, 1f)

internal enum class LyricLineState {
    ACTIVE,
    UPCOMING,
    DEFAULT,
    PAST,
}

private const val ACTIVE_ALPHA = 1.0f
private const val UPCOMING_ALPHA = 0.50f
private const val DEFAULT_ALPHA = 0.38f
private const val PAST_ALPHA = 0.24f

private const val ACTIVE_SCALE = 1.06f
private const val UPCOMING_SCALE = 0.98f
private const val DEFAULT_SCALE = 0.95f
private const val PAST_SCALE = 0.93f

private const val ACTIVE_UNSUNG_ALPHA = 0.58f
private const val NEAR_BLUR_PX = 5f
private const val FAR_BLUR_PX = 12f
private const val EDGE_LEAD_PX = 6f
private const val EDGE_SOFT_EM = 0.55f
private const val BLOOM_RADIUS_DP = 1.1f
private const val BLOOM_STRENGTH = 1.2f

@RequiresApi(Build.VERSION_CODES.S)
private object LyricsBlurEffectFactory {
    private val cache = ConcurrentHashMap<Int, RenderEffect>()

    fun decalBlur(radiusPx: Float): RenderEffect? {
        if (radiusPx < 0.5f) return null
        val bucket = (radiusPx * 2f).roundToInt().coerceIn(1, 64)
        return cache.getOrPut(bucket) {
            val r = bucket / 2f
            AndroidRenderEffect.createBlurEffect(r, r, Shader.TileMode.DECAL).asComposeRenderEffect()
        }
    }
}

private const val BLOOM_AGSL = """
uniform shader content;
uniform float2 head;
uniform float rowTop;
uniform float rowBottom;
uniform float bloomSpan;
uniform float bloomStrength;
uniform float bloomRadius;

half4 main(float2 p) {
    half4 base = content.eval(p);
    if (bloomStrength <= 0.01) return base;
    float inRow = step(rowTop, p.y) * step(p.y, rowBottom);
    float dist = abs(p.x - head.x);
    float bell = (1.0 - smoothstep(0.0, bloomSpan, dist)) * inRow;
    if (bell <= 0.01) return base;
    float r = bloomRadius;
    half4 b = content.eval(p + float2(r, r))
            + content.eval(p + float2(-r, r))
            + content.eval(p + float2(r, -r))
            + content.eval(p + float2(-r, -r));
    return base + b * (0.25 * bloomStrength * bell);
}
"""

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private object LyricsBloomEffectFactory {
    private val shader by lazy { RuntimeShader(BLOOM_AGSL) }

    fun create(
        headX: Float,
        rowTop: Float,
        rowBottom: Float,
        bloomSpan: Float,
        strength: Float,
        radiusPx: Float,
    ): RenderEffect? {
        if (strength <= 0.01f) return null
        return runCatching {
            shader.setFloatUniform("head", headX, (rowTop + rowBottom) * 0.5f)
            shader.setFloatUniform("rowTop", rowTop)
            shader.setFloatUniform("rowBottom", rowBottom)
            shader.setFloatUniform("bloomSpan", bloomSpan.coerceAtLeast(16f))
            shader.setFloatUniform("bloomStrength", strength.coerceIn(0f, 1.8f))
            shader.setFloatUniform("bloomRadius", radiusPx.coerceIn(1f, 8f))
            AndroidRenderEffect.createRuntimeShaderEffect(shader, "content").asComposeRenderEffect()
        }.getOrNull()
    }
}

private class KaraokeEdgeFadePaint(val rtl: Boolean) {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        shader = LinearGradient(
            0f,
            0f,
            1f,
            0f,
            if (rtl) {
                intArrayOf(android.graphics.Color.TRANSPARENT, android.graphics.Color.BLACK)
            } else {
                intArrayOf(android.graphics.Color.BLACK, android.graphics.Color.TRANSPARENT)
            },
            null,
            Shader.TileMode.CLAMP,
        )
    }
    val matrix = Matrix()
}

internal fun smoothStep(x: Float): Float {
    val t = x.coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun LyricsGlowRow(
    text: String,
    startMs: Long,
    endMs: Long,
    state: LyricLineState,
    blurStage: Int,
    unsynced: Boolean,
    karaokeEnabled: Boolean,
    blurEnabled: Boolean,
    holdSharp: Boolean,
    fontSizeSp: Float,
    isPlaying: Boolean,
    positionProvider: () -> Long,
    staggerLagProvider: () -> Float,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isActive = unsynced || state == LyricLineState.ACTIVE
    val targetAlpha = when {
        unsynced -> 0.92f
        state == LyricLineState.ACTIVE -> ACTIVE_ALPHA
        state == LyricLineState.UPCOMING -> UPCOMING_ALPHA
        state == LyricLineState.DEFAULT -> DEFAULT_ALPHA
        else -> PAST_ALPHA
    }
    val targetScale = when {
        unsynced -> 1.0f
        state == LyricLineState.ACTIVE -> ACTIVE_SCALE
        state == LyricLineState.UPCOMING -> UPCOMING_SCALE
        state == LyricLineState.DEFAULT -> DEFAULT_SCALE
        else -> PAST_SCALE
    }
    val targetBlurPx = if (unsynced || !blurEnabled || holdSharp) {
        0f
    } else {
        when (blurStage) {
            0 -> 0f
            1 -> NEAR_BLUR_PX
            else -> FAR_BLUR_PX
        }
    }
    val targetDropDp = if (!unsynced && state != LyricLineState.ACTIVE) 3f else 0f

    val alpha by animateFloatAsState(
        targetValue = targetAlpha,
        animationSpec = tween(durationMillis = 600),
        label = "lyricAlpha",
    )
    val scale by animateFloatAsState(
        targetValue = targetScale,
        animationSpec = tween(durationMillis = 600),
        label = "lyricScale",
    )
    val blurPx by animateFloatAsState(
        targetValue = targetBlurPx,
        animationSpec = tween(durationMillis = 350),
        label = "lyricBlur",
    )
    val dropDp by animateFloatAsState(
        targetValue = targetDropDp,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessVeryLow),
        label = "lyricDrop",
    )
    val baseColor by animateColorAsState(
        targetValue = if (isActive) Color.White else Color.White.copy(alpha = 0.92f),
        animationSpec = tween(durationMillis = 600),
        label = "lyricColor",
    )

    var sweepProgress by remember(startMs, endMs, text) {
        mutableFloatStateOf(if (state == LyricLineState.PAST) 1f else 0f)
    }

    LaunchedEffect(state, isActive, karaokeEnabled, unsynced, isPlaying, startMs, endMs, text) {
        if (unsynced || !karaokeEnabled) {
            sweepProgress = 1f
            return@LaunchedEffect
        }
        if (!isActive) {
            sweepProgress = if (state == LyricLineState.PAST) 1f else 0f
            return@LaunchedEffect
        }
        val span = (endMs - startMs).coerceAtLeast(350L).toFloat()
        var lastPos = positionProvider()
        while (true) {
            val pos = positionProvider()
            sweepProgress = ((pos - startMs) / span).coerceIn(0f, 1f)
            if (!isPlaying && pos == lastPos) {
                delay(120L)
            } else {
                lastPos = pos
                withFrameNanos { }
            }
        }
    }

    val lineHeightSp = fontSizeSp * 1.25f
    val style = remember(fontSizeSp, lineHeightSp, isActive) {
        TextStyle(
            fontFamily = JioHotstarFontFamily,
            fontSize = fontSizeSp.sp,
            lineHeight = lineHeightSp.sp,
            fontWeight = if (isActive) FontWeight.ExtraBold else FontWeight.Bold,
            letterSpacing = (-0.04).em,
        )
    }

    val density = LocalDensity.current
    val ltrEdgePaint = remember { KaraokeEdgeFadePaint(rtl = false) }
    val rtlEdgePaint = remember { KaraokeEdgeFadePaint(rtl = true) }
    var textLayout by remember(text, fontSizeSp) { mutableStateOf<TextLayoutResult?>(null) }

    val fontPx = with(density) { fontSizeSp.sp.toPx() }
    val bloomSpanPx = fontPx * 2.6f
    val bloomRadiusPx = with(density) { BLOOM_RADIUS_DP.dp.toPx() }
    val showKaraokeSweep = isActive && !unsynced && karaokeEnabled && text.isNotEmpty()
    val effectiveBlur = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        LyricsBlurEffectFactory.decalBlur(blurPx)
    } else {
        null
    }

    val bloomEffect: RenderEffect? = if (
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        effectiveBlur == null &&
        showKaraokeSweep &&
        isPlaying &&
        sweepProgress in 0.02f..0.98f
    ) {
        val layout = textLayout
        if (layout != null && layout.lineCount > 0) {
            val totalChars = text.length.coerceAtLeast(1)
            val headIdx = (sweepProgress * totalChars).toInt().coerceIn(0, totalChars - 1)
            val headLine = layout.getLineForOffset(headIdx).coerceIn(0, layout.lineCount - 1)
            val headX = layout.getHorizontalPosition(headIdx, usePrimaryDirection = true)
            val strength = BLOOM_STRENGTH *
                smoothStep(sweepProgress / 0.14f) *
                smoothStep((1f - sweepProgress) / 0.12f)
            LyricsBloomEffectFactory.create(
                headX = headX,
                rowTop = layout.getLineTop(headLine),
                rowBottom = layout.getLineBottom(headLine),
                bloomSpan = bloomSpanPx,
                strength = strength,
                radiusPx = bloomRadiusPx,
            )
        } else {
            null
        }
    } else {
        null
    }

    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                start = LYRICS_ANCHORED_PADDING,
                end = LYRICS_ZOOM_PADDING,
                top = 12.dp,
                bottom = 12.dp,
            )
            .graphicsLayer {
                this.alpha = alpha
                scaleX = scale
                scaleY = scale
                transformOrigin = TransformOrigin(0f, 0.5f)
                translationY = with(density) { dropDp.dp.toPx() } + staggerLagProvider()
                renderEffect = effectiveBlur
                clip = false
            }
            .clip(RoundedCornerShape(14.dp))
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
                onLongClick = onLongClick,
            ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp)
                .graphicsLayer {
                    renderEffect = bloomEffect
                    clip = false
                },
        ) {
            if (showKaraokeSweep) {
                BasicText(
                    text = text,
                    style = style.copy(color = Color.White.copy(alpha = ACTIVE_UNSUNG_ALPHA)),
                    overflow = TextOverflow.Clip,
                    onTextLayout = { textLayout = it },
                )

                if (sweepProgress > 0.001f) {
                    val layout = textLayout
                    if (layout != null && layout.lineCount > 0) {
                        BasicText(
                            text = text,
                            style = style.copy(color = Color.White),
                            overflow = TextOverflow.Clip,
                            modifier = Modifier
                                .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                                .drawWithContent {
                                    val totalChars = text.length.coerceAtLeast(1)
                                    val exactOffset = (sweepProgress * totalChars).coerceIn(0f, totalChars.toFloat())
                                    val headIdx = exactOffset.toInt().coerceIn(0, totalChars - 1)
                                    val headLine = layout.getLineForOffset(headIdx).coerceIn(0, layout.lineCount - 1)
                                    val box = layout.getBoundingBox(headIdx)
                                    val isRtl = layout.getParagraphDirection(headIdx) == ResolvedTextDirection.Rtl
                                    val charFrac = (exactOffset - headIdx.toFloat()).coerceIn(0f, 1f)
                                    val headX = if (isRtl) {
                                        box.right - (box.right - box.left) * charFrac
                                    } else {
                                        box.left + (box.right - box.left) * charFrac
                                    }
                                    val featherW = (fontPx * EDGE_SOFT_EM).coerceAtLeast(18f)
                                    val lineTop = layout.getLineTop(headLine)
                                    val lineBottom = if (headLine + 1 < layout.lineCount) {
                                        maxOf(layout.getLineBottom(headLine), layout.getLineTop(headLine + 1))
                                    } else {
                                        size.height
                                    }

                                    // 1. Fully lit lines above active sweep line
                                    if (headLine > 0) {
                                        clipRect(left = 0f, top = 0f, right = size.width, bottom = lineTop) {
                                            this@drawWithContent.drawContent()
                                        }
                                    }

                                    // 2. Active line up to sweep head (LTR & RTL aware)
                                    if (isRtl) {
                                        val leftEdge = (headX - EDGE_LEAD_PX).coerceAtLeast(0f)
                                        val fadeEnd = (leftEdge + featherW).coerceAtMost(size.width)
                                        clipRect(left = leftEdge, top = lineTop, right = size.width, bottom = lineBottom) {
                                            this@drawWithContent.drawContent()
                                            if (sweepProgress < 0.995f && leftEdge > layout.getLineLeft(headLine) + 1f) {
                                                val spanX = (fadeEnd - leftEdge).coerceAtLeast(1f)
                                                drawIntoCanvas { canvas ->
                                                    rtlEdgePaint.matrix.reset()
                                                    rtlEdgePaint.matrix.setScale(spanX, 1f)
                                                    rtlEdgePaint.matrix.postTranslate(leftEdge, 0f)
                                                    rtlEdgePaint.paint.shader?.setLocalMatrix(rtlEdgePaint.matrix)
                                                    canvas.nativeCanvas.drawRect(
                                                        leftEdge,
                                                        lineTop,
                                                        fadeEnd,
                                                        lineBottom,
                                                        rtlEdgePaint.paint,
                                                    )
                                                }
                                            }
                                        }
                                    } else {
                                        val toX = (headX + EDGE_LEAD_PX).coerceAtMost(size.width)
                                        val fromX = (toX - featherW).coerceAtLeast(0f)
                                        clipRect(left = 0f, top = lineTop, right = toX, bottom = lineBottom) {
                                            this@drawWithContent.drawContent()
                                            if (sweepProgress < 0.995f && toX < layout.getLineRight(headLine) - 1f) {
                                                val spanX = (toX - fromX).coerceAtLeast(1f)
                                                drawIntoCanvas { canvas ->
                                                    ltrEdgePaint.matrix.reset()
                                                    ltrEdgePaint.matrix.setScale(spanX, 1f)
                                                    ltrEdgePaint.matrix.postTranslate(fromX, 0f)
                                                    ltrEdgePaint.paint.shader?.setLocalMatrix(ltrEdgePaint.matrix)
                                                    canvas.nativeCanvas.drawRect(
                                                        fromX,
                                                        lineTop,
                                                        toX,
                                                        lineBottom,
                                                        ltrEdgePaint.paint,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                },
                        )
                    } else if (abs(sweepProgress - 1f) < 0.01f) {
                        BasicText(
                            text = text,
                            style = style.copy(color = Color.White),
                            overflow = TextOverflow.Clip,
                        )
                    }
                }
            } else {
                BasicText(
                    text = text,
                    style = style.copy(color = baseColor),
                    overflow = TextOverflow.Clip,
                    onTextLayout = { textLayout = it },
                )
            }
        }
    }
}
