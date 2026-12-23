/*
 * Exact Mochy Music v10.4.0 Rewrap visual engine adapted for Krypton Player (GPL-3.0):
 *   https://github.com/realidkroo/Mochy-Music
 *   - ui/screens/recap/RecapVisuals.kt (easing, directional DECAL blur, OdometerText)
 *   - ui/screens/recap/RecapBackdrop.kt (FluidLiquidBackdrop double-domain AGSL shader + Canvas fallback)
 *   - ui/screens/recap/RewarpBackdrop.kt (slanted 4-tone sky + streaked panning thumbnail shader + fallback)
 *   - ui/screens/recap/RewarpSceneKit.kt (401x874 Mock frame, baseline-origin RwText, RwArt)
 *   - ui/screens/recap/RewarpTimeline.kt (continuous single clock with beat-gliding & overlap ranges)
 *
 * Licensed under the GNU General Public License v3.0 (GPL-3.0).
 */
package dev.roxy.kryptonplayer.feature.videopicker.composables

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import android.util.SparseArray
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.core.graphics.ColorUtils
import coil3.compose.AsyncImage
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import dev.roxy.kryptonplayer.core.ui.R as CoreUiR
import dev.roxy.kryptonplayer.feature.videopicker.R as PickerR
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/** Authentic Inter Bold family matching Mochy Music v10.4.0 Rewrap editorial typography. */
internal val RewrapInterFamily = FontFamily(
    Font(CoreUiR.font.inter_regular, FontWeight.Normal),
    Font(CoreUiR.font.inter_medium, FontWeight.Medium),
    Font(CoreUiR.font.inter_semibold, FontWeight.SemiBold),
    Font(PickerR.font.rewrap_inter_bold, FontWeight.Bold),
)

internal const val RwSoft = 0.72f
internal const val RwArtFull = 720
internal const val RwArtTile = 480
internal const val RwArtStream = 240
internal const val RwArtSmall = 160

/** Concept 401 x 874 frame mapped proportionally onto the real screen/container. */
@Immutable
internal class RewrapMock(val w: Float, val h: Float) {
    fun x(v: Float): Float = v / 401f * w
    fun y(v: Float): Float = v / 874f * h
    fun s(v: Float): Float = v / 401f * w
}

internal fun RewrapMock.sp(px: Float, density: Density): TextUnit =
    (s(px) / (density.density * density.fontScale)).sp

internal fun RewrapMock.dp(px: Float, density: Density): Dp =
    with(density) { s(px).toDp() }

internal fun RewrapMock.type(
    px: Float,
    density: Density,
    alpha: Float = 1f,
    lineHeight: Float = 1f,
    align: TextAlign = TextAlign.Start,
    color: Color = Color.White,
): TextStyle = TextStyle(
    fontFamily = RewrapInterFamily,
    fontWeight = FontWeight.Bold,
    fontSize = sp(px, density),
    letterSpacing = (-0.05).em,
    lineHeight = lineHeight.em,
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
    textAlign = align,
    color = color.copy(alpha = color.alpha * alpha),
)

// Curves matching Mochy's RecapTimeline.kt
internal val RwAppleSmooth: Easing = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)
internal val RwAppleEaseInOut: Easing = CubicBezierEasing(0.42f, 0.0f, 0.18f, 1.0f)
internal val RwAppleExit: Easing = CubicBezierEasing(0.32f, 0.0f, 0.67f, 0.0f)

internal fun rwLerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

internal fun rwEaseOutCubic(t: Float): Float = 1f - (1f - t) * (1f - t) * (1f - t)

internal fun rwSmootherStep(t: Float): Float {
    val x = t.coerceIn(0f, 1f)
    return x * x * x * (x * (x * 6f - 15f) + 10f)
}

internal fun rwSeg(t: Float, start: Float, end: Float): Float {
    if (end <= start) return if (t >= end) 1f else 0f
    return ((t - start) / (end - start)).coerceIn(0f, 1f)
}

internal fun rwSmoothSeg(t: Float, start: Float, end: Float): Float = RwAppleSmooth.transform(rwSeg(t, start, end))
internal fun rwMorphSeg(t: Float, start: Float, end: Float): Float = RwAppleEaseInOut.transform(rwSeg(t, start, end))
internal fun rwExitSeg(t: Float, start: Float, end: Float): Float = RwAppleExit.transform(rwSeg(t, start, end))

internal fun rwInAt(s: Float, start: Float, length: Float = 1f): Float = rwSmoothSeg(s, start, start + length)
internal fun rwOutAt(s: Float, start: Float, length: Float = 0.9f): Float = rwExitSeg(s, start, start + length)
internal fun rwMoveAt(s: Float, start: Float, length: Float = 1f): Float = rwMorphSeg(s, start, start + length)

internal fun rwStagger(progress: Float, index: Int, count: Int, length: Float = 0.55f): Float {
    if (count <= 1) return progress.coerceIn(0f, 1f)
    val start = index * (1f - length) / (count - 1)
    return ((progress - start) / length).coerceIn(0f, 1f)
}

internal fun rwFormatNumber(value: Long): String =
    NumberFormat.getIntegerInstance(Locale.getDefault()).format(value)

private val RwCornerShapeCache = SparseArray<RoundedCornerShape>()

internal fun rwCachedCornerShape(radiusPx: Float): RoundedCornerShape {
    val key = (radiusPx.coerceAtLeast(0f) * 2f).roundToInt()
    return RwCornerShapeCache.get(key)
        ?: RoundedCornerShape(key / 2f).also { RwCornerShapeCache.put(key, it) }
}

// Quantized directional DECAL motion blur caches (API 31+, zero allocations at 60/120fps)
private val RwBlurXCache = SparseArray<RenderEffect>()
private val RwBlurYCache = SparseArray<RenderEffect>()
private val RwBlurIsoCache = SparseArray<RenderEffect>()

private fun rwDirectionalBlur(cache: SparseArray<RenderEffect>, radius: Float, axis: Int): RenderEffect? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || radius <= 0.6f) return null
    val key = (radius.coerceAtMost(28f) * 2f).roundToInt().coerceAtLeast(1)
    cache.get(key)?.let { return it }
    val primary = key / 2f
    val secondary = (primary * 0.26f).coerceAtLeast(0.5f)
    val rx = if (axis == 1) secondary else primary
    val ry = if (axis == 0) secondary else primary
    return BlurEffect(rx, ry, TileMode.Decal).also { cache.put(key, it) }
}

internal fun GraphicsLayerScope.rwShowing(a: Float): Boolean {
    if (a <= 0.003f) {
        alpha = 0f
        renderEffect = null
        return false
    }
    alpha = a.coerceAtMost(1f)
    return true
}

internal fun GraphicsLayerScope.rwBlurAlong(sideways: Float, upDown: Float, both: Float = 0f) {
    renderEffect = when {
        both >= sideways && both >= upDown -> rwDirectionalBlur(RwBlurIsoCache, both, axis = 2)
        sideways >= upDown -> rwDirectionalBlur(RwBlurXCache, sideways, axis = 0)
        else -> rwDirectionalBlur(RwBlurYCache, upDown, axis = 1)
    }
}

internal fun Modifier.rwPlaceOrigin(): Modifier = layout { measurable, constraints ->
    val p = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
    layout(p.width, p.height) { p.place(0, 0) }
}

internal fun Modifier.rwBaselineOrigin(): Modifier = layout { measurable, constraints ->
    val p = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0, maxWidth = Constraints.Infinity))
    val baseline = p[FirstBaseline].let { if (it == AlignmentLine.Unspecified) 0 else it }
    layout(p.width.coerceAtMost(constraints.maxWidth), p.height) { p.place(0, -baseline) }
}

/** Baseline-anchored kinetic text line with optional auto-shrinking width box (API-safe). */
@Composable
internal fun RwText(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    width: Dp = Dp.Unspecified,
    minSize: TextUnit = TextUnit.Unspecified,
    layer: GraphicsLayerScope.() -> Unit,
) {
    val boxed = width != Dp.Unspecified
    val fittedStyle = if (boxed && minSize.isSpecified && width > 0.dp) {
        val density = LocalDensity.current
        val measurer = rememberTextMeasurer()
        val maxPx = with(density) { width.toPx() }
        remember(text, style, maxPx, minSize) {
            var currentSp = style.fontSize.value
            val minSp = minSize.value.coerceAtMost(currentSp)
            var candidate = style
            while (currentSp > minSp) {
                val measured = measurer.measure(text, candidate, softWrap = false, maxLines = 1)
                if (measured.size.width <= maxPx) break
                currentSp = (currentSp - 2f).coerceAtLeast(minSp)
                candidate = style.copy(fontSize = currentSp.sp)
            }
            candidate
        }
    } else {
        style
    }

    BasicText(
        text = text,
        style = fittedStyle,
        softWrap = boxed,
        maxLines = if (boxed) 1 else Int.MAX_VALUE,
        overflow = if (boxed) TextOverflow.Ellipsis else TextOverflow.Clip,
        modifier = modifier
            .rwBaselineOrigin()
            .graphicsLayer(layer)
            .then(if (boxed) Modifier.width(width) else Modifier),
    )
}

@Composable
internal fun RwArt(
    model: String?,
    m: RewrapMock,
    density: Density,
    size: Float,
    shape: Shape,
    decodePx: Int,
    layer: GraphicsLayerScope.() -> Unit,
) {
    val context = LocalContext.current
    val fallbackTint = Color(0x40FFFFFF)
    val painter = remember { ColorPainter(fallbackTint) }
    val request = remember(model, decodePx) {
        ImageRequest.Builder(context)
            .data(model)
            .size(decodePx)
            .build()
    }
    AsyncImage(
        model = request,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        placeholder = painter,
        error = painter,
        fallback = painter,
        modifier = Modifier
            .rwPlaceOrigin()
            .graphicsLayer(layer)
            .requiredSize(m.dp(size, density))
            .clip(shape)
            .background(fallbackTint),
    )
}

/** iOS-style rolling per-digit odometer counter from Mochy's RecapVisuals.kt. */
@Composable
internal fun RwOdometerText(
    text: String,
    style: TextStyle,
    progress: () -> Float,
    modifier: Modifier = Modifier,
    color: () -> Color = { style.color },
) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val tnum = remember(style) { style.copy(fontFeatureSettings = "tnum") }
    val full = remember(text, tnum) { measurer.measure(text, tnum, softWrap = false, maxLines = 1) }
    val lefts = remember(full) { FloatArray(text.length) { full.getBoundingBox(it).left } }
    val glyphs = remember(text, tnum) {
        val chars = (text.toSet() + ('0'..'9')).filter { it != ' ' }
        chars.associateWith { measurer.measure(it.toString(), tnum, softWrap = false, maxLines = 1) }
    }
    val stepCounts = remember(text) {
        IntArray(text.length).also { counts ->
            var runPos = 0
            for (i in text.indices) {
                val ch = text[i]
                when {
                    ch.isDigit() -> {
                        val digit = ch - '0'
                        counts[i] = if (runPos == 0) {
                            if (digit > 0) digit.coerceIn(1, 3) else 1
                        } else {
                            (2 + runPos).coerceAtMost(5)
                        }
                        runPos++
                    }
                    ch == ',' || ch == '.' -> Unit
                    else -> runPos = 0
                }
            }
        }
    }
    val width = with(density) { full.size.width.toDp() }
    val height = with(density) { full.size.height.toDp() }

    Spacer(
        modifier = modifier
            .size(width, height)
            .drawWithCache {
                val lineH = full.size.height.toFloat()
                val travel = lineH * 0.56f
                val maxBlur = lineH * 0.055f
                val layers = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    Array(text.length) { obtainGraphicsLayer() }
                } else {
                    null
                }
                onDrawBehind {
                    val p = progress().coerceIn(0f, 1f)
                    val c = color()
                    for (i in text.indices) {
                        val ch = text[i]
                        if (ch == ' ') continue
                        val local = rwStagger(p, i, text.length, length = 0.74f)
                        if (local <= 0f) continue
                        val glyph = glyphs[ch] ?: continue
                        val x = lefts[i]
                        if (local >= 0.998f) {
                            drawText(glyph, color = c, topLeft = Offset(x, 0f))
                            continue
                        }
                        val eased = RwAppleSmooth.transform(local)
                        val fadeIn = rwSmootherStep((local * 3.2f).coerceIn(0f, 1f))
                        if (ch.isDigit()) {
                            val total = stepCounts[i]
                            val startDigit = (((ch - '0') - total) % 10 + 10) % 10
                            val value = total * eased
                            val base = floor(value).toInt().coerceAtMost(total)
                            val frac = if (base >= total) 0f else (value - base)
                            val eps = 0.015f
                            val hi = (local + eps).coerceAtMost(1f)
                            val lo = (local - eps).coerceAtLeast(0f)
                            val slope = (RwAppleSmooth.transform(hi) - RwAppleSmooth.transform(lo)) / (hi - lo).coerceAtLeast(0.001f)
                            val blur = maxBlur * (((total * slope) - 1.0f) / 7.5f).coerceIn(0f, 1f)
                            val current = glyphs['0' + ((startDigit + base) % 10 + 10) % 10] ?: glyph
                            val next = glyphs['0' + ((startDigit + base + 1) % 10 + 10) % 10] ?: glyph
                            val gw = glyph.size.width.toFloat()
                            rwRollingGlyph(layers?.get(i), blur, x, glyph.size.width, lineH, travel) { weight ->
                                val outScale = rwLerp(1f, 0.88f, frac)
                                val outAlpha = (1f - frac) * (1f - frac * 0.25f) * fadeIn * weight
                                if (outAlpha > 0.004f) {
                                    withTransform({
                                        translate(top = -frac * travel)
                                        scale(outScale, outScale, pivot = Offset(gw * 0.5f, lineH * 0.5f))
                                    }) { drawText(current, color = c, alpha = outAlpha) }
                                }
                                if (frac > 0.001f) {
                                    val inScale = rwLerp(0.88f, 1f, frac)
                                    val inAlpha = frac * (0.75f + 0.25f * frac) * fadeIn * weight
                                    if (inAlpha > 0.004f) {
                                        withTransform({
                                            translate(top = (1f - frac) * travel)
                                            scale(inScale, inScale, pivot = Offset(gw * 0.5f, lineH * 0.5f))
                                        }) { drawText(next, color = c, alpha = inAlpha) }
                                    }
                                }
                            }
                        } else {
                            val gw = glyph.size.width.toFloat()
                            val sc = rwLerp(0.92f, 1f, eased)
                            val blur = (1f - eased) * maxBlur * 0.45f
                            rwRollingGlyph(layers?.get(i), blur, x, glyph.size.width, lineH, travel) { weight ->
                                withTransform({
                                    translate(top = (1f - eased) * lineH * 0.24f)
                                    scale(sc, sc, pivot = Offset(gw * 0.5f, lineH * 0.5f))
                                }) { drawText(glyph, color = c, alpha = fadeIn * weight) }
                            }
                        }
                    }
                }
            },
    )
}

private inline fun DrawScope.rwRollingGlyph(
    layer: GraphicsLayer?,
    blur: Float,
    x: Float,
    glyphWidth: Int,
    lineH: Float,
    travel: Float,
    crossinline glyph: DrawScope.(weight: Float) -> Unit,
) {
    val effect = if (blur > 0.6f) rwDirectionalBlur(RwBlurYCache, blur, axis = 1) else null
    if (effect == null) {
        if (blur > 0.6f && layer == null) {
            translate(left = x) { glyph(0.55f) }
            val d = blur * 0.55f
            translate(left = x, top = -d) { glyph(0.225f) }
            translate(left = x, top = d) { glyph(0.225f) }
            return
        }
        translate(left = x) { glyph(1f) }
        return
    }
    if (layer != null) {
        val pad = (blur * 3f).roundToInt().coerceAtLeast(4)
        val cellW = glyphWidth + pad * 2
        val cellH = (lineH + travel * 2f).roundToInt() + pad * 2
        layer.renderEffect = effect
        layer.record(IntSize(cellW, cellH)) {
            translate(left = pad.toFloat(), top = pad + travel) { glyph(1f) }
        }
        layer.topLeft = IntOffset((x - pad).roundToInt(), (-travel - pad).roundToInt())
        drawLayer(layer)
        return
    }
    translate(left = x) { glyph(1f) }
}

// =================================================================================================
// FluidLiquidBackdrop — double-domain warped silk shader (API 33+) + matching Canvas fallback
// =================================================================================================

@Immutable
internal data class RewrapFluidPalette(
    val deep: Color,
    val mid: Color,
    val glow: Color,
    val secondary: Color,
    val highlight: Color,
) {
    companion object {
        val RewrapHero = RewrapFluidPalette(
            deep = Color(0xFF12191C),
            mid = Color(0xFF2E6168),
            glow = Color(0xFFD69A62),
            secondary = Color(0xFF6A4630),
            highlight = Color(0xFF9FD6DC),
        )
    }
}

internal fun rewrapPaletteForMonth(year: Int, monthZeroBased: Int): RewrapFluidPalette {
    val baseHues = floatArrayOf(208f, 146f, 274f, 22f, 182f, 336f, 232f, 118f, 42f, 304f, 164f, 356f)
    val order = baseHues.indices.toMutableList()
    val yrRng = Random(year * 7919L + 0x51A7L)
    for (i in order.lastIndex downTo 1) {
        val j = yrRng.nextInt(i + 1)
        val tmp = order[i]; order[i] = order[j]; order[j] = tmp
    }
    val rng = Random(year * 10007L + (monthZeroBased + 1) * 499L + 0x9E3779B9L)
    val baseHue = (baseHues[order[monthZeroBased.coerceIn(0, 11)]] + rng.nextFloat() * 22f - 11f + 360f) % 360f
    val secShift = if (rng.nextBoolean()) 28f + rng.nextFloat() * 24f else -(28f + rng.nextFloat() * 24f)
    val glowShift = if (rng.nextBoolean()) 12f + rng.nextFloat() * 14f else -(10f + rng.nextFloat() * 12f)
    val satBias = 0.88f + rng.nextFloat() * 0.24f
    fun hsl(h: Float, s: Float, l: Float) = Color(
        ColorUtils.HSLToColor(floatArrayOf((h + 360f) % 360f, s.coerceIn(0f, 1f), l.coerceIn(0f, 1f))),
    )
    return RewrapFluidPalette(
        deep = hsl(baseHue - 10f, 0.40f * satBias, 0.095f),
        mid = hsl(baseHue, 0.44f * satBias, 0.245f),
        glow = hsl(baseHue + glowShift, 0.52f * satBias, 0.435f),
        secondary = hsl(baseHue + secShift, 0.44f * satBias, 0.23f),
        highlight = hsl(baseHue + glowShift + 8f, 0.72f * satBias, 0.69f),
    )
}

@Composable
internal fun RewrapFluidBackdrop(
    palette: () -> RewrapFluidPalette,
    seconds: () -> Float,
    driftX: () -> Float = { 0f },
    driftY: () -> Float = { 0f },
    alpha: () -> Float = { 1f },
    modifier: Modifier = Modifier,
) {
    val shader = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { createRewrapFluidShader() }.getOrNull()
        } else {
            null
        }
    }
    Spacer(
        modifier = modifier.drawWithCache {
            onDrawBehind {
                val a = alpha().coerceIn(0f, 1f)
                if (a <= 0.003f) return@onDrawBehind
                val p = palette()
                val t = seconds() * 0.34f
                val dx = driftX()
                val dy = driftY()
                val aspect = (size.height / size.width.coerceAtLeast(1f)).coerceIn(0.4f, 3.0f)
                val pts = floatArrayOf(
                    0.16f + 0.24f * sin(t * 0.72f + dx * 0.5f), aspect * (0.14f + 0.12f * cos(t * 0.58f + dy * 0.4f)),
                    0.84f + 0.22f * cos(t * 0.64f + 1.4f - dx * 0.6f), aspect * (0.30f + 0.18f * sin(t * 0.52f + 0.9f)),
                    0.52f + 0.32f * sin(t * 0.48f + 2.6f + dx * 0.4f), aspect * (0.48f + 0.16f * cos(t * 0.62f + 1.8f + dy * 0.5f)),
                    0.20f + 0.26f * cos(t * 0.55f + 3.8f), aspect * (0.76f + 0.14f * sin(t * 0.74f + 2.2f)),
                    0.82f + 0.20f * sin(t * 0.68f + 5.1f), aspect * (0.90f + 0.10f * cos(t * 0.46f + 4.3f)),
                )
                if (shader != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    drawContext.canvas.nativeCanvas.isHardwareAccelerated
                ) {
                    applyRewrapFluidUniforms(shader, size.width, size.height, t, dx, dy, pts, p)
                    drawRect(ShaderBrush(shader as Shader), alpha = a)
                } else {
                    drawFluidFallback(p, t, dx, pts, a)
                }
            }
        },
    )
}

@RequiresApi(33)
private fun createRewrapFluidShader(): Any = RuntimeShader(RewrapFluidShaderSource)

@RequiresApi(33)
private fun applyRewrapFluidUniforms(
    shader: Any,
    w: Float,
    h: Float,
    t: Float,
    driftX: Float,
    driftY: Float,
    pts: FloatArray,
    p: RewrapFluidPalette,
) {
    val s = shader as RuntimeShader
    s.setFloatUniform("resolution", w, h)
    s.setFloatUniform("time", t)
    s.setFloatUniform("drift", driftX, driftY)
    s.setFloatUniform("p0", pts[0], pts[1])
    s.setFloatUniform("p1", pts[2], pts[3])
    s.setFloatUniform("p2", pts[4], pts[5])
    s.setFloatUniform("p3", pts[6], pts[7])
    s.setFloatUniform("p4", pts[8], pts[9])
    s.setFloatUniform("cDeep", p.deep.red, p.deep.green, p.deep.blue)
    s.setFloatUniform("cMid", p.mid.red, p.mid.green, p.mid.blue)
    s.setFloatUniform("cGlow", p.glow.red, p.glow.green, p.glow.blue)
    s.setFloatUniform("cSec", p.secondary.red, p.secondary.green, p.secondary.blue)
    s.setFloatUniform("cHi", p.highlight.red, p.highlight.green, p.highlight.blue)
}

private fun DrawScope.drawFluidFallback(
    p: RewrapFluidPalette,
    t: Float,
    dx: Float,
    pts: FloatArray,
    alpha: Float,
) {
    val w = size.width
    val h = size.height
    drawRect(Brush.linearGradient(listOf(p.deep, p.mid, p.deep), Offset.Zero, Offset(w, h)), alpha = alpha)
    val blobs = arrayOf(p.mid, p.glow, p.glow, p.secondary, p.mid)
    val radii = floatArrayOf(w * 0.95f, w * 1.05f, w * 0.98f, w * 0.92f, w * 0.90f)
    val alphas = floatArrayOf(0.75f, 0.80f, 0.65f, 0.72f, 0.68f)
    for (i in blobs.indices) {
        val center = Offset(pts[i * 2] * w, pts[i * 2 + 1] * w)
        val r = radii[i]
        if (r <= 0f) continue
        drawCircle(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0f to blobs[i].copy(alpha = alphas[i]),
                    0.55f to blobs[i].copy(alpha = alphas[i] * 0.38f),
                    1f to Color.Transparent,
                ),
                center = center,
                radius = r,
            ),
            radius = r,
            center = center,
            alpha = alpha,
        )
    }
    val shift = sin(t * 0.6f + dx * 0.8f) * w * 0.16f
    drawRect(
        brush = Brush.linearGradient(
            colorStops = arrayOf(
                0f to Color.Transparent,
                0.38f to p.glow.copy(alpha = 0.22f),
                0.50f to p.highlight.copy(alpha = 0.20f),
                0.64f to p.glow.copy(alpha = 0.12f),
                1f to Color.Transparent,
            ),
            start = Offset(shift - w * 0.2f, 0f),
            end = Offset(w + shift + w * 0.2f, h * 0.85f),
        ),
        alpha = alpha,
    )
    drawRect(
        brush = Brush.verticalGradient(
            colorStops = arrayOf(
                0f to p.deep.copy(alpha = 0.42f),
                0.24f to Color.Transparent,
                0.74f to Color.Transparent,
                1f to p.deep.copy(alpha = 0.62f),
            ),
        ),
        alpha = alpha,
    )
}

private const val RewrapFluidShaderSource = """
uniform float2 resolution;
uniform float time;
uniform float2 drift;
uniform float2 p0;
uniform float2 p1;
uniform float2 p2;
uniform float2 p3;
uniform float2 p4;
uniform float3 cDeep;
uniform float3 cMid;
uniform float3 cGlow;
uniform float3 cSec;
uniform float3 cHi;

float well(float2 uv, float2 center, float spread) {
    float2 d = uv - center;
    float w = 1.0 / (0.045 + dot(d, d) * spread);
    return w * w;
}

half4 main(float2 fragCoord) {
    float2 uv = fragCoord / max(resolution.x, 1.0);
    float2 norm = fragCoord / max(resolution, float2(1.0));
    float2 w1 = float2(sin(uv.y * 2.5 + time * 1.35 + drift.x * 0.9), cos(uv.x * 2.3 - time * 1.15 + drift.y * 0.8));
    float2 warped = uv + 0.085 * w1;
    float2 w2 = float2(cos(warped.y * 3.6 - time * 0.95 + warped.x * 1.4), sin(warped.x * 3.2 + time * 1.10 - warped.y * 1.2));
    warped += 0.045 * w2;
    float w0 = well(warped, p0, 2.2);
    float wa = well(warped, p1, 1.9);
    float wb = well(warped, p2, 1.7);
    float wc = well(warped, p3, 2.1);
    float wd = well(warped, p4, 2.3);
    float sum = w0 + wa + wb + wc + wd;
    float3 col = (cDeep * w0 + cGlow * wa + cMid * wb + cSec * wc + cDeep * wd) / sum;
    float diag = (norm.x * 0.82 + norm.y * 0.56) + 0.14 * sin(norm.y * 3.1 + time * 0.85 + drift.x * 0.6) + 0.09 * cos(norm.x * 2.7 - time * 0.72);
    float ribbon = exp(-pow((diag - 0.68) * 3.4, 2.0));
    float ribbon2 = exp(-pow((diag - 0.34) * 4.2, 2.0));
    col = mix(col, cGlow, ribbon * 0.34);
    col += cHi * (ribbon * 0.12 + ribbon2 * 0.055);
    float topV = smoothstep(0.28, 0.0, norm.y);
    float botV = smoothstep(0.66, 1.0, norm.y);
    col = mix(col, cDeep * 0.72, topV * 0.38 + botV * 0.54);
    float n1 = fract(sin(dot(fragCoord, float2(12.9898, 78.233))) * 43758.5453);
    float n2 = fract(sin(dot(fragCoord + float2(1.7, 3.1), float2(39.346, 11.135))) * 43758.5453);
    col += (n1 - n2) * (1.2 / 255.0);
    return half4(half3(clamp(col, 0.0, 1.0)), 1.0);
}
"""

// =================================================================================================
// RewrapSky / RewarpBackdrop — slanted 4-tone color wash + streaked panning thumbnails + grain
// =================================================================================================

@Immutable
internal class RewrapTone(
    val glow: Color,
    val mid: Color,
    val low: Color,
    val bottom: Color,
    val stops: FloatArray,
    val slant: Float,
    val scrim: Float,
)

internal object RewrapTones {
    val Aurora = RewrapTone(Color(0xFF5E908C), Color(0xFF514CAB), Color(0xFF3D3944), Color(0xFF35321C), floatArrayOf(180f, 450f, 780f, 930f), 0.46f, 1f)
    val Warm = RewrapTone(Color(0xFFBD6565), Color(0xFFA28985), Color(0xFF9E8B7E), Color(0xFF9A8068), floatArrayOf(180f, 420f, 620f, 900f), 0.30f, 1f)
    val Rose = RewrapTone(Color(0xFFC76969), Color(0xFF9F807E), Color(0xFF8B6C6A), Color(0xFF7E5A57), floatArrayOf(180f, 430f, 690f, 900f), 0.36f, 1f)
    val Violet = RewrapTone(Color(0xFF936DC7), Color(0xFF8288A0), Color(0xFF6D848E), Color(0xFF577E7E), floatArrayOf(180f, 420f, 660f, 900f), 0.38f, 1f)
    val VioletBright = RewrapTone(Color(0xFF9E5CE0), Color(0xFF887DAE), Color(0xFF778795), Color(0xFF577E7E), floatArrayOf(30f, 330f, 540f, 900f), 0.38f, 0f)
    val Scrim = Color(0xFF1E2F3A)

    fun of(chapter: RewrapChapter): RewrapTone = when (chapter) {
        RewrapChapter.INTRO, RewrapChapter.SMALL_PART, RewrapChapter.OUTRO -> Aurora
        RewrapChapter.MINUTES -> Warm
        RewrapChapter.TOP_FOLDER, RewrapChapter.FOLDER_LIST -> Rose
        RewrapChapter.RHYTHM -> VioletBright
        else -> Violet
    }

    fun fromFluid(p: RewrapFluidPalette, brighten: Boolean = false): RewrapTone = RewrapTone(
        glow = if (brighten) p.highlight else p.glow,
        mid = p.mid,
        low = p.secondary,
        bottom = p.deep,
        stops = if (brighten) floatArrayOf(30f, 330f, 540f, 900f) else floatArrayOf(180f, 450f, 720f, 920f),
        slant = 0.36f,
        scrim = if (brighten) 0f else 1f,
    )
}

internal class RewrapSky {
    val tone = FloatArray(20)
    var photoA: String? = null
    var amountA = 0f
    var slideA = 0f
    var smearA = 0f
    var photoB: String? = null
    var amountB = 0f
    var slideB = 0f
    var smearB = 0f

    private val urls = arrayOfNulls<String>(6)
    private val amounts = FloatArray(6)
    private val slides = FloatArray(6)
    private val smears = FloatArray(6)
    private val orders = FloatArray(6)
    private var count = 0

    fun clearPhotos() {
        count = 0; photoA = null; amountA = 0f; photoB = null; amountB = 0f
    }

    fun offer(url: String, amount: Float, slide: Float, smear: Float, order: Float) {
        if (count == 6) return
        urls[count] = url; amounts[count] = amount; slides[count] = slide; smears[count] = smear; orders[count] = order
        count++
    }

    fun settle() {
        var first = -1; var second = -1
        for (i in 0 until count) {
            when {
                first < 0 || amounts[i] > amounts[first] -> { second = first; first = i }
                second < 0 || amounts[i] > amounts[second] -> second = i
            }
        }
        if (first < 0) return
        val older = if (second >= 0 && orders[second] < orders[first]) second else first
        val newer = if (older == first) second else first
        photoA = urls[older]; amountA = amounts[older]; slideA = slides[older]; smearA = smears[older]
        if (newer >= 0) {
            photoB = urls[newer]; amountB = amounts[newer]; slideB = slides[newer]; smearB = smears[newer]
        }
    }
}

internal fun writeSkyTone(a: RewrapTone, b: RewrapTone, t: Float, out: FloatArray) {
    fun put(at: Int, x: Color, y: Color) {
        out[at] = rwLerp(x.red, y.red, t)
        out[at + 1] = rwLerp(x.green, y.green, t)
        out[at + 2] = rwLerp(x.blue, y.blue, t)
    }
    put(0, a.glow, b.glow)
    put(3, a.mid, b.mid)
    put(6, a.low, b.low)
    put(9, a.bottom, b.bottom)
    for (k in 0 until 4) out[12 + k] = rwLerp(a.stops[k], b.stops[k], t)
    out[16] = rwLerp(a.slant, b.slant, t)
    out[17] = rwLerp(a.scrim, b.scrim, t)
}

@Immutable
internal class RewrapPhoto(val bitmap: Bitmap, val shownFrom: Float)

private const val RwPhotoPx = 320

internal suspend fun loadRewrapStreakedPhoto(context: Context, model: String): Bitmap? {
    val source = withContext(Dispatchers.IO) {
        runCatching {
            val request = ImageRequest.Builder(context)
                .data(model)
                .size(RwPhotoPx * 2)
                .allowHardware(false)
                .build()
            context.imageLoader.execute(request).image?.toBitmap()
        }.getOrNull()
    } ?: return null
    return withContext(Dispatchers.Default) {
        runCatching {
            val side = minOf(source.width, source.height).coerceAtLeast(1)
            val cropped = Bitmap.createBitmap(source, (source.width - side) / 2, (source.height - side) / 2, side, side)
            val square = Bitmap.createScaledBitmap(cropped, RwPhotoPx, RwPhotoPx, true)
            val px = IntArray(RwPhotoPx * RwPhotoPx)
            square.getPixels(px, 0, RwPhotoPx, 0, 0, RwPhotoPx, RwPhotoPx)
            repeat(2) { rwBoxBlur(px, RwPhotoPx, radius = 4, horizontal = true) }
            rwBoxBlur(px, RwPhotoPx, radius = 1, horizontal = false)
            Bitmap.createBitmap(px, RwPhotoPx, RwPhotoPx, Bitmap.Config.ARGB_8888)
        }.getOrNull()
    }
}

private fun rwBoxBlur(px: IntArray, size: Int, radius: Int, horizontal: Boolean) {
    val line = IntArray(size)
    val window = radius * 2 + 1
    for (a in 0 until size) {
        for (b in 0 until size) line[b] = px[if (horizontal) a * size + b else b * size + a]
        var r = 0; var g = 0; var bl = 0
        for (k in -radius..radius) {
            val c = line[k.coerceIn(0, size - 1)]
            r += (c shr 16) and 0xFF; g += (c shr 8) and 0xFF; bl += c and 0xFF
        }
        for (b in 0 until size) {
            px[if (horizontal) a * size + b else b * size + a] =
                (0xFF shl 24) or ((r / window) shl 16) or ((g / window) shl 8) or (bl / window)
            val leaving = line[(b - radius).coerceIn(0, size - 1)]
            val entering = line[(b + radius + 1).coerceIn(0, size - 1)]
            r += ((entering shr 16) and 0xFF) - ((leaving shr 16) and 0xFF)
            g += ((entering shr 8) and 0xFF) - ((leaving shr 8) and 0xFF)
            bl += (entering and 0xFF) - (leaving and 0xFF)
        }
    }
}

private val sharedRwSkyShader: Any? by lazy {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        runCatching { createRewrapSkyShader() }
            .onFailure { Log.e("MochyRewrap", "Sky shader compile failed", it) }
            .getOrNull()
    } else {
        null
    }
}

@RequiresApi(33)
private fun createRewrapSkyShader(): Any = RuntimeShader(RewrapSkyShaderSource)

@Composable
internal fun RewrapBackdrop(
    sky: (RewrapSky) -> Unit,
    photos: Map<String, RewrapPhoto>,
    modifier: Modifier = Modifier,
) {
    Spacer(
        modifier = modifier
            .rwHalfScaleLayer()
            .drawWithCache {
                val frame = RewrapSky()
                val shaders = HashMap<String, BitmapShader>()
                val images = HashMap<String, ImageBitmap>()
                for ((url, photo) in photos) {
                    shaders[url] = BitmapShader(photo.bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            filterMode = BitmapShader.FILTER_MODE_LINEAR
                        }
                    }
                    images[url] = photo.bitmap.asImageBitmap()
                }
                val blank = BitmapShader(
                    Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888),
                    Shader.TileMode.CLAMP,
                    Shader.TileMode.CLAMP,
                )
                val shader = sharedRwSkyShader
                val brush = if (shader != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    ShaderBrush(shader as Shader)
                } else {
                    null
                }
                val fallback = RwSkyFallback()
                onDrawBehind {
                    sky(frame)
                    if (shader != null && brush != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        drawContext.canvas.nativeCanvas.isHardwareAccelerated
                    ) {
                        applyRewrapSkyUniforms(
                            shader = shader,
                            w = size.width,
                            h = size.height,
                            sky = frame,
                            coverA = frame.photoA?.let(shaders::get) ?: blank,
                            coverB = frame.photoB?.let(shaders::get) ?: blank,
                        )
                        drawRect(brush)
                    } else {
                        fallback.draw(this, frame, images)
                    }
                }
            },
    )
}

private fun Modifier.rwHalfScaleLayer(): Modifier = layout { measurable, constraints ->
    val w = if (constraints.hasBoundedWidth) constraints.maxWidth else constraints.minWidth
    val h = if (constraints.hasBoundedHeight) constraints.maxHeight else constraints.minHeight
    val small = measurable.measure(Constraints.fixed(((w + 1) / 2).coerceAtLeast(1), ((h + 1) / 2).coerceAtLeast(1)))
    layout(w, h) {
        small.placeWithLayer(0, 0) {
            scaleX = 2f
            scaleY = 2f
            transformOrigin = TransformOrigin(0f, 0f)
            compositingStrategy = CompositingStrategy.Offscreen
        }
    }
}

private class RwSkyFallback {
    private val lastTone = FloatArray(20) { -1f }
    private var gradient: Brush? = null
    private var gradientSize = 0L
    private var scrim: Brush? = null

    fun draw(scope: DrawScope, sky: RewrapSky, images: Map<String, ImageBitmap>) = with(scope) {
        val sizeKey = (size.width.roundToInt().toLong() shl 32) or size.height.roundToInt().toLong()
        if (gradient == null || sizeKey != gradientSize || !sky.tone.contentEquals(lastTone)) {
            sky.tone.copyInto(lastTone)
            gradientSize = sizeKey
            val sx = size.width / 401f
            val sy = size.height / 874f
            val ax = sky.tone[16] / sx
            val ay = 1f / sy
            val reach = sky.tone[15].coerceAtLeast(1f)
            val dot = (ax * ax + ay * ay).coerceAtLeast(1e-6f)
            fun c(at: Int) = Color(sky.tone[at], sky.tone[at + 1], sky.tone[at + 2])
            gradient = Brush.linearGradient(
                colorStops = arrayOf(
                    0f to c(0),
                    (sky.tone[12] / reach).coerceIn(0f, 1f) to c(0),
                    (sky.tone[13] / reach).coerceIn(0f, 1f) to c(3),
                    (sky.tone[14] / reach).coerceIn(0f, 1f) to c(6),
                    1f to c(9),
                ),
                start = Offset.Zero,
                end = Offset(ax / dot * reach, ay / dot * reach),
            )
            scrim = Brush.verticalGradient(
                colorStops = arrayOf(
                    0f to RewrapTones.Scrim.copy(alpha = sky.tone[17]),
                    1f to Color.Transparent,
                ),
                startY = 0f,
                endY = size.height * 0.19f,
            )
        }
        drawRect(gradient!!)
        drawPic(images[sky.photoA ?: ""], sky.amountA, sky.slideA)
        drawPic(images[sky.photoB ?: ""], sky.amountB, sky.slideB)
        if (sky.tone[17] > 0.003f) drawRect(scrim!!)
    }

    private fun DrawScope.drawPic(image: ImageBitmap?, amount: Float, slide: Float) {
        if (image == null || amount <= 0.003f) return
        val side = size.height * 1.08f
        val left = (size.width - side) / 2f + slide * side
        drawImage(
            image = image,
            dstOffset = IntOffset(left.roundToInt(), ((size.height - side) / 2f).roundToInt()),
            dstSize = IntSize(side.roundToInt(), side.roundToInt()),
            alpha = (amount * 0.45f).coerceIn(0f, 1f),
        )
    }
}

@RequiresApi(33)
private fun applyRewrapSkyUniforms(
    shader: Any,
    w: Float,
    h: Float,
    sky: RewrapSky,
    coverA: BitmapShader,
    coverB: BitmapShader,
) {
    val s = shader as RuntimeShader
    val t = sky.tone
    s.setFloatUniform("resolution", w, h)
    s.setFloatUniform("photoSize", RwPhotoPx.toFloat(), RwPhotoPx.toFloat())
    s.setFloatUniform("glow", t[0], t[1], t[2], 1f)
    s.setFloatUniform("mid", t[3], t[4], t[5], 1f)
    s.setFloatUniform("low", t[6], t[7], t[8], 1f)
    s.setFloatUniform("bottom", t[9], t[10], t[11], 1f)
    s.setFloatUniform("stops", t[12], t[13], t[14], t[15])
    s.setFloatUniform("slant", t[16])
    s.setFloatUniform("scrim", t[17])
    s.setFloatUniform("scrimColor", RewrapTones.Scrim.red, RewrapTones.Scrim.green, RewrapTones.Scrim.blue, 1f)
    s.setFloatUniform("photoA", sky.amountA, sky.slideA, sky.smearA, 0f)
    s.setFloatUniform("photoB", sky.amountB, sky.slideB, sky.smearB, 0f)
    s.setInputShader("coverA", coverA)
    s.setInputShader("coverB", coverB)
}

private const val RewrapSkyShaderSource = """
uniform float2 resolution;
uniform float2 photoSize;
uniform half4 glow;
uniform half4 mid;
uniform half4 low;
uniform half4 bottom;
uniform float4 stops;
uniform float slant;
uniform float scrim;
uniform half4 scrimColor;
uniform float4 photoA;
uniform float4 photoB;
uniform shader coverA;
uniform shader coverB;

half3 toneAt(float g) {
    float a = clamp((g - stops.x) / max(stops.y - stops.x, 1.0), 0.0, 1.0);
    float b = clamp((g - stops.y) / max(stops.z - stops.y, 1.0), 0.0, 1.0);
    float c = clamp((g - stops.z) / max(stops.w - stops.z, 1.0), 0.0, 1.0);
    half3 col = mix(glow.rgb, mid.rgb, half(a));
    col = mix(col, low.rgb, half(b));
    return mix(col, bottom.rgb, half(c));
}

float2 fitted(float2 uv, float aspect, float slide) {
    float2 q = float2((uv.x - 0.5) / aspect + 0.5, uv.y);
    q = (q - 0.5) * 0.9 + 0.5;
    q.x -= slide;
    return q;
}

half3 laid(half3 base, half3 pic, float amount) {
    half lum = dot(pic, half3(0.299, 0.587, 0.114));
    half3 lit = base * (0.55 + 0.95 * lum);
    half3 own = mix(lit, pic, 0.5);
    return mix(base, own, half(clamp(amount * 0.96, 0.0, 1.0)));
}

half4 main(float2 fragCoord) {
    float2 res = max(resolution, float2(1.0));
    float2 uv = fragCoord / res;
    half3 col = toneAt(uv.y * 874.0 + slant * uv.x * 401.0);
    float aspect = res.y / res.x;
    float band = smoothstep(0.03, 0.15, uv.y) * (1.0 - smoothstep(0.80, 0.98, uv.y));
    if (photoA.x > 0.003) {
        float2 p = fitted(uv, aspect, photoA.y) * photoSize;
        float2 dir = float2((0.005 + photoA.z) * photoSize.x, 0.0);
        half3 s = coverA.eval(p).rgb * 0.30 + (coverA.eval(p - dir).rgb + coverA.eval(p + dir).rgb) * 0.22 + (coverA.eval(p - dir * 2.0).rgb + coverA.eval(p + dir * 2.0).rgb) * 0.13;
        col = laid(col, s, photoA.x * band);
    }
    if (photoB.x > 0.003) {
        float2 p = fitted(uv, aspect, photoB.y) * photoSize;
        float2 dir = float2((0.005 + photoB.z) * photoSize.x, 0.0);
        half3 s = coverB.eval(p).rgb * 0.30 + (coverB.eval(p - dir).rgb + coverB.eval(p + dir).rgb) * 0.22 + (coverB.eval(p - dir * 2.0).rgb + coverB.eval(p + dir * 2.0).rgb) * 0.13;
        col = laid(col, s, photoB.x * band);
    }
    float dark = scrim * clamp(1.0 - uv.y / 0.19, 0.0, 1.0);
    col = mix(col, scrimColor.rgb, half(dark));
    float grain = fract(sin(dot(fragCoord, float2(12.9898, 78.233))) * 43758.5453) - 0.5;
    col += half(grain / 255.0);
    return half4(col, 1.0);
}
"""

// =================================================================================================
// Single-clock chapter timeline with beat gliding & overlap mount ranges
// =================================================================================================

internal enum class RewrapChapter(val durationSec: Float, val beats: FloatArray) {
    INTRO(13.2f, floatArrayOf(1.4f, 6.8f, 10.8f)),
    SMALL_PART(4.6f, floatArrayOf(1.5f)),
    MINUTES(10.2f, floatArrayOf(1.6f, 4.4f, 7.2f)),
    TOP_FOLDER(10.0f, floatArrayOf(1.4f, 6.6f)),
    FOLDER_LIST(6.4f, floatArrayOf(2.0f)),
    VIDEOS(7.6f, floatArrayOf(1.6f, 5.0f)),
    TOP_VIDEO(7.4f, floatArrayOf(1.9f)),
    RHYTHM(9.0f, floatArrayOf(1.6f, 6.2f)),
    OUTRO(6.0f, floatArrayOf(1.9f)),
}

internal const val RewrapLeadSec = 1.0f
internal const val RewrapTailSec = 1.8f

@Stable
internal class RewrapTimeline(initialChapters: List<RewrapChapter>) {
    var chapters by mutableStateOf(initialChapters)
        private set
    private var starts = startsOf(initialChapters)

    var storySeconds by mutableFloatStateOf(0f)
        private set
    var isPaused by mutableStateOf(false)
    var isShareOpen by mutableStateOf(false)
    var isHintOpen by mutableStateOf(false)
    var isTooShort by mutableStateOf(false)
    var finished by mutableStateOf(false)

    private var glideFrom = 0f
    private var glideTo = 0f
    private var glideElapsed = 0f
    private var glideLength = 0f

    val effectivelyPaused: Boolean get() = isPaused || isShareOpen || isHintOpen || isTooShort
    val totalSeconds: Float get() = starts[starts.lastIndex] + chapters.last().durationSec
    val chapterStarts: FloatArray get() = starts

    fun startOf(index: Int): Float = starts.getOrElse(index) { 0f }

    fun indexAt(seconds: Float): Int {
        var found = 0
        for (i in starts.indices) if (seconds >= starts[i]) found = i
        return found
    }

    val currentIndex: Int get() = indexAt(storySeconds)
    val currentChapter: RewrapChapter get() = chapters[currentIndex]

    fun progressOf(index: Int): Float {
        val chapter = chapters.getOrNull(index) ?: return 0f
        return ((storySeconds - startOf(index)) / chapter.durationSec).coerceIn(0f, 1f)
    }

    fun mountedRange(): Int {
        val t = storySeconds
        var first = -1; var last = -1
        for (i in chapters.indices) {
            val start = starts[i]
            if (t >= start - RewrapLeadSec && t <= start + chapters[i].durationSec + RewrapTailSec) {
                if (first < 0) first = i
                last = i
            }
        }
        if (first < 0) { first = currentIndex; last = first }
        return first * 32 + last
    }

    fun step(dtSec: Float) {
        val dt = dtSec.coerceIn(0f, 0.05f)
        if (glideLength > 0f) {
            glideElapsed += dt
            val f = (glideElapsed / glideLength).coerceAtMost(1f)
            storySeconds = rwLerp(glideFrom, glideTo, RwAppleEaseInOut.transform(f))
            if (f >= 1f) glideLength = 0f
            return
        }
        if (effectivelyPaused || finished) return
        storySeconds = (storySeconds + dt).coerceAtMost(totalSeconds)
        if (storySeconds >= totalSeconds) finished = true
    }

    fun tapNext(): Boolean {
        if (isShareOpen || isHintOpen) return false
        isPaused = false
        val from = if (glideLength > 0f) glideTo else storySeconds
        val next = nextAnchor(from)
        if (next == null) { finished = true; return true }
        glide(next)
        return true
    }

    fun tapPrevious(): Boolean {
        if (isShareOpen || isHintOpen) return false
        isPaused = false
        val from = if (glideLength > 0f) glideTo else storySeconds
        val idx = indexAt(from)
        val settled = starts[idx] + chapters[idx].beats.first()
        val target = when {
            from > settled + 0.7f -> settled
            idx > 0 -> starts[idx - 1] + chapters[idx - 1].beats.first()
            else -> 0f
        }
        glide(target)
        return true
    }

    fun togglePause(): Boolean {
        if (isShareOpen || isHintOpen) return false
        isPaused = !isPaused
        return isPaused
    }

    private fun nextAnchor(after: Float): Float? {
        for (i in chapters.indices) {
            for (beat in chapters[i].beats) {
                val at = starts[i] + beat
                if (at > after + 0.05f) return at
            }
        }
        return null
    }

    private fun glide(target: Float) {
        glideFrom = storySeconds
        glideTo = target
        glideElapsed = 0f
        glideLength = (0.45f + 0.06f * abs(target - storySeconds)).coerceIn(0.5f, 1.1f)
    }

    private companion object {
        fun startsOf(chapters: List<RewrapChapter>): FloatArray {
            val out = FloatArray(chapters.size.coerceAtLeast(1))
            var at = 0f
            for (i in chapters.indices) { out[i] = at; at += chapters[i].durationSec }
            return out
        }
    }
}

/** Captures a Compose [GraphicsLayer] into Pictures/KryptonPlayer/Rewrap and opens the share chooser. */
internal suspend fun exportRewrapLayerPng(
    context: Context,
    layer: GraphicsLayer,
    baseName: String,
): Boolean {
    val imageBitmap = runCatching { layer.toImageBitmap() }.getOrNull() ?: return false
    val bitmap = withContext(Dispatchers.Default) {
        val raw = imageBitmap.asAndroidBitmap()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && raw.config == Bitmap.Config.HARDWARE) {
            raw.copy(Bitmap.Config.ARGB_8888, false)
        } else {
            raw
        }
    }
    val fileName = "${baseName}_${System.currentTimeMillis()}.png"
    val shareUri: Uri? = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/KryptonPlayer/Rewrap")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return@withContext null
            val ok = runCatching {
                resolver.openOutputStream(uri)?.use { out ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                } == true
            }.getOrDefault(false)
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            if (ok) {
                resolver.update(uri, values, null, null)
                uri
            } else {
                resolver.delete(uri, null, null)
                null
            }
        } else {
            runCatching {
                val dir = File(context.cacheDir, "rewrap_shares").apply { mkdirs() }
                val file = File(dir, fileName)
                file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            }.getOrNull()
        }
    }
    if (shareUri != null) {
        runCatching {
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, shareUri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(send, "Share Rewrap"))
        }
        return true
    }
    return false
}
