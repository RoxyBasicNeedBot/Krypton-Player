/*
 * Adapted from Mochy Music v10.4.0 (5812043e) — recap/StatsCharts.kt & recap/RecapVisuals.kt
 * Upstream repository: https://github.com/realidkroo/Mochy-Music
 * License: GNU General Public License v3.0 (GPL-3.0)
 *
 * Adapted for Krypton Player's Watching Stats (real video watch durations, folder/format
 * breakdowns, weekday & hourly viewing curves, odometer totals, and ranked watch lists).
 */
package dev.roxy.kryptonplayer.settings.screens.stats

import android.os.Build
import android.util.SparseArray
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import dev.roxy.kryptonplayer.core.ui.R
import dev.roxy.kryptonplayer.core.ui.theme.JioHotstarFontFamily
import java.util.Locale
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// Mochi v10.4.0 Stats obsidian palette
internal val StatsCanvasColor = Color.Black
internal val StatsCardColor = Color(0xFF0F0F0F)
internal val StatsCardBorderColor = Color.White.copy(alpha = 0.06f)
internal val StatsChipBgColor = Color(0xFF2A2A2A)
internal val StatsTileBgColor = Color(0xFF1A1A1A)
internal val StatsDividerColor = Color(0xFF3A3A3A)
internal val StatsAccent = Color(0xFF88FF76)
internal val StatsInk = Color.White
internal val StatsInkSecondary = Color(0xFFB8B8B8)
internal val StatsInkMuted = Color(0xFF7A7A7A)
private val StatsGrid = Color(0xFF242424)
private val StatsBarRest = Color(0xFF3A3A3A)
private val StatsTooltipBg = Color(0xFF2C2C2C)

/** CVD-safe categorical palette ported from Mochi v10.4.0 StatsCharts.kt. */
internal val StatsDonutColors = listOf(
    Color(0xFF3987E5),
    Color(0xFFD95926),
    Color(0xFF199E70),
    Color(0xFFC98500),
    Color(0xFFD55181),
)
internal val StatsDonutOther = Color(0xFF5A5A5A)

internal val StatsEmphasized: Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
internal val StatsAppleSmooth: Easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

internal fun statsLerpFloat(a: Float, b: Float, t: Float): Float = a + (b - a) * t

internal fun statsSmootherStep(t: Float): Float {
    val x = t.coerceIn(0f, 1f)
    return x * x * x * (x * (x * 6f - 15f) + 10f)
}

internal fun statsStagger(progress: Float, index: Int, count: Int, length: Float = 0.55f): Float {
    if (count <= 1) return progress.coerceIn(0f, 1f)
    val start = index * (1f - length) / (count - 1)
    return ((progress - start) / length).coerceIn(0f, 1f)
}

internal fun statsTextStyle(
    size: Float,
    weight: FontWeight = FontWeight.Bold,
    color: Color = StatsInk,
    tracking: Float = -0.02f * size,
): TextStyle = TextStyle(
    fontFamily = JioHotstarFontFamily,
    fontWeight = weight,
    fontSize = size.sp,
    letterSpacing = tracking.sp,
    color = color,
)

private val AxisTextStyle = TextStyle(
    fontFamily = JioHotstarFontFamily,
    fontSize = 11.sp,
    fontWeight = FontWeight.Medium,
    color = StatsInkMuted,
)

private val TooltipTextStyle = TextStyle(
    fontFamily = JioHotstarFontFamily,
    fontSize = 12.sp,
    fontWeight = FontWeight.SemiBold,
    color = StatsInk,
)

/** "3h 05m", "45m", or "18s" for tooltips and compact summaries. */
internal fun shortWatchDuration(ms: Long): String {
    if (ms <= 0L) return "0m"
    if (ms < 60_000L) {
        val secs = (ms / 1_000L).coerceAtLeast(1L)
        return "${secs}s"
    }
    val m = ms / 60_000L
    return if (m >= 60L) {
        "${m / 60L}h ${(m % 60L).toString().padStart(2, '0')}m"
    } else {
        "${m}m"
    }
}

/** Decimal hours string like "2.4" or "0.5" matching Mochi's weekday/hour summaries. */
internal fun formatWatchHoursDecimal(ms: Long): String {
    val hours = ms / 3_600_000.0
    return if (hours >= 10.0) {
        String.format(Locale.US, "%.0f", hours)
    } else {
        String.format(Locale.US, "%.1f", hours)
    }
}

/** Animates 0f -> 1f whenever [key] changes for crisp chart reveals. */
@Composable
internal fun rememberChartGrowIn(key: Any?): Animatable<Float, *> {
    val anim = remember(key) { Animatable(0f) }
    LaunchedEffect(key) {
        anim.animateTo(1f, tween(durationMillis = 860, easing = StatsEmphasized))
    }
    return anim
}

/** Plays the odometer roll each time [key] changes. */
@Composable
internal fun rememberOdometerRoll(key: Any?): () -> Float {
    val anim = remember(key) { Animatable(0f) }
    LaunchedEffect(key) {
        anim.animateTo(1f, tween(durationMillis = 1250, easing = StatsEmphasized))
    }
    return { anim.value }
}

private val MotionBlurYCache = SparseArray<RenderEffect>()
private val MotionBlurIsoCache = SparseArray<RenderEffect>()

private fun cachedDirectionalBlur(
    cache: SparseArray<RenderEffect>,
    radius: Float,
    verticalOnly: Boolean,
): RenderEffect? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || radius <= 0.6f) return null
    val clamped = radius.coerceAtMost(24f)
    val key = (clamped * 2f).roundToInt().coerceAtLeast(1)
    cache.get(key)?.let { return it }
    val primary = key / 2f
    val secondary = if (verticalOnly) (primary * 0.26f).coerceAtLeast(0.5f) else primary
    return BlurEffect(secondary, primary, TileMode.Decal).also { cache.put(key, it) }
}

internal fun statsSoftElementBlur(radius: Float): RenderEffect? =
    cachedDirectionalBlur(MotionBlurIsoCache, radius, verticalOnly = false)

/**
 * Port of Mochi v10.4.0 OdometerText: staggered per-digit vertical roll with depth scale
 * and directional vertical blur on API 31+ (soft smear fallback on API 24-30).
 */
@Composable
internal fun OdometerWatchText(
    text: String,
    style: TextStyle,
    progress: () -> Float,
    modifier: Modifier = Modifier,
    color: () -> Color = { style.color },
) {
    if (text.isEmpty()) return
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val tnum = remember(style) { style.copy(fontFeatureSettings = "tnum") }
    val full = remember(text, tnum) { measurer.measure(text, tnum, softWrap = false, maxLines = 1) }
    val lefts = remember(full, text) { FloatArray(text.length) { full.getBoundingBox(it).left } }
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
                val canBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                val layers = if (canBlur) Array(text.length) { obtainGraphicsLayer() } else null
                onDrawBehind {
                    val p = progress().coerceIn(0f, 1f)
                    val c = color()
                    for (i in text.indices) {
                        val ch = text[i]
                        if (ch == ' ') continue
                        val local = statsStagger(p, i, text.length, length = 0.74f)
                        if (local <= 0f) continue
                        val glyph = glyphs[ch] ?: continue
                        val x = lefts[i]
                        if (local >= 0.998f) {
                            drawText(glyph, color = c, topLeft = Offset(x, 0f))
                            continue
                        }
                        val eased = StatsAppleSmooth.transform(local)
                        val fadeIn = statsSmootherStep((local * 3.2f).coerceIn(0f, 1f))
                        if (ch.isDigit()) {
                            val total = stepCounts[i]
                            val startDigit = Math.floorMod((ch - '0') - total, 10)
                            val value = total * eased
                            val base = floor(value).toInt().coerceAtMost(total)
                            val frac = if (base >= total) 0f else (value - base)
                            val eps = 0.015f
                            val hi = (local + eps).coerceAtMost(1f)
                            val lo = (local - eps).coerceAtLeast(0f)
                            val slope = (StatsAppleSmooth.transform(hi) - StatsAppleSmooth.transform(lo)) /
                                (hi - lo).coerceAtLeast(0.001f)
                            val speed = total * slope
                            val blur = maxBlur * ((speed - 1.0f) / 7.5f).coerceIn(0f, 1f)
                            val current = glyphs['0' + Math.floorMod(startDigit + base, 10)] ?: glyph
                            val next = glyphs['0' + Math.floorMod(startDigit + base + 1, 10)] ?: glyph
                            val gw = glyph.size.width.toFloat()
                            drawRollingGlyph(layers?.get(i), blur, x, glyph.size.width, lineH, travel) { weight ->
                                val outScale = statsLerpFloat(1f, 0.88f, frac)
                                val outAlpha = (1f - frac) * (1f - frac * 0.25f) * fadeIn * weight
                                if (outAlpha > 0.004f) {
                                    withTransform({
                                        translate(top = -frac * travel)
                                        scale(outScale, outScale, pivot = Offset(gw * 0.5f, lineH * 0.5f))
                                    }) {
                                        drawText(current, color = c, alpha = outAlpha)
                                    }
                                }
                                if (frac > 0.001f) {
                                    val inScale = statsLerpFloat(0.88f, 1f, frac)
                                    val inAlpha = frac * (0.75f + 0.25f * frac) * fadeIn * weight
                                    if (inAlpha > 0.004f) {
                                        withTransform({
                                            translate(top = (1f - frac) * travel)
                                            scale(inScale, inScale, pivot = Offset(gw * 0.5f, lineH * 0.5f))
                                        }) {
                                            drawText(next, color = c, alpha = inAlpha)
                                        }
                                    }
                                }
                            }
                        } else {
                            val gw = glyph.size.width.toFloat()
                            val sc = statsLerpFloat(0.92f, 1f, eased)
                            val blur = (1f - eased) * maxBlur * 0.45f
                            drawRollingGlyph(layers?.get(i), blur, x, glyph.size.width, lineH, travel) { weight ->
                                withTransform({
                                    translate(top = (1f - eased) * lineH * 0.24f)
                                    scale(sc, sc, pivot = Offset(gw * 0.5f, lineH * 0.5f))
                                }) {
                                    drawText(glyph, color = c, alpha = fadeIn * weight)
                                }
                            }
                        }
                    }
                }
            },
    )
}

private inline fun DrawScope.drawRollingGlyph(
    layer: GraphicsLayer?,
    blur: Float,
    x: Float,
    glyphWidth: Int,
    lineH: Float,
    travel: Float,
    crossinline glyph: DrawScope.(weight: Float) -> Unit,
) {
    val effect = if (blur > 0.6f) cachedDirectionalBlur(MotionBlurYCache, blur, verticalOnly = true) else null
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
        val cellW = (glyphWidth + pad * 2).coerceAtLeast(1)
        val cellH = ((lineH + travel * 2f).roundToInt() + pad * 2).coerceAtLeast(1)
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

/** Animated expand/collapse chevron matching Mochi v10.4.0. */
@Composable
internal fun StatsExpandChevron(
    open: Boolean,
    sizeDp: Int = 18,
    tint: Color = StatsInk,
) {
    val turn by animateFloatAsState(
        targetValue = if (open) 180f else 0f,
        animationSpec = tween(durationMillis = 320, easing = StatsEmphasized),
        label = "stats_chevron_turn",
    )
    Icon(
        painter = painterResource(id = R.drawable.expand_more),
        contentDescription = if (open) "Collapse" else "Expand",
        tint = tint,
        modifier = Modifier
            .size(sizeDp.dp)
            .graphicsLayer { rotationZ = turn },
    )
}

/**
 * Port of Mochi v10.4.0 ListeningLine: smooth cubic Bezier curve with gradient area fill,
 * dashed half-gridline, horizontal clip-reveal animation, peak dot, and press-and-drag scrub tooltip.
 */
@Composable
internal fun WatchingLine(
    values: List<Long>,
    labelAt: (Int) -> String?,
    nameOf: (Int) -> String,
    modifier: Modifier = Modifier,
    accentColor: Color = StatsAccent,
    valueFormatter: (Long) -> String = ::shortWatchDuration,
) {
    val measurer = rememberTextMeasurer()
    val grow = rememberChartGrowIn(values)
    var touched by remember(values) { mutableIntStateOf(-1) }
    val peak = remember(values) {
        val maxVal = values.maxOrNull() ?: 0L
        if (maxVal > 0L) values.indexOfFirst { it == maxVal } else -1
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(150.dp)
            .chartScrub(values.size) { touched = it },
    ) {
        if (values.isEmpty()) return@Canvas
        val top = 22.dp.toPx()
        val bottom = size.height - 18.dp.toPx()
        val rawMax = values.maxOrNull() ?: 0L
        val maxV = max(rawMax, 60_000L).toFloat()
        val step = if (values.size > 1) size.width / (values.size - 1) else size.width
        fun pt(i: Int): Offset = if (values.size == 1) {
            Offset(size.width / 2f, bottom - (values[i] / maxV) * (bottom - top))
        } else {
            Offset(i * step, bottom - (values[i] / maxV) * (bottom - top))
        }

        // Recessive baseline and dashed midpoint gridline
        drawLine(StatsGrid, Offset(0f, bottom), Offset(size.width, bottom), strokeWidth = 1.dp.toPx())
        drawLine(
            color = StatsGrid,
            start = Offset(0f, (top + bottom) / 2f),
            end = Offset(size.width, (top + bottom) / 2f),
            strokeWidth = 1.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)),
        )
        drawAxisText(measurer, valueFormatter(maxV.toLong()), Offset(0f, top - 16.dp.toPx()))

        if (values.size == 1) {
            val p = pt(0)
            drawCircle(StatsCardColor, radius = 6.dp.toPx(), center = p)
            drawCircle(accentColor, radius = 4.dp.toPx(), center = p)
        } else {
            val line = Path()
            val area = Path()
            values.indices.forEach { i ->
                val p = pt(i)
                if (i == 0) {
                    line.moveTo(p.x, p.y)
                    area.moveTo(p.x, bottom)
                    area.lineTo(p.x, p.y)
                } else {
                    val prev = pt(i - 1)
                    val mid = (prev.x + p.x) / 2f
                    line.cubicTo(mid, prev.y, mid, p.y, p.x, p.y)
                    area.cubicTo(mid, prev.y, mid, p.y, p.x, p.y)
                }
            }
            area.lineTo((values.size - 1) * step, bottom)
            area.close()

            clipRect(right = size.width * grow.value) {
                drawPath(
                    path = area,
                    brush = Brush.verticalGradient(
                        colors = listOf(accentColor.copy(alpha = 0.22f), accentColor.copy(alpha = 0f)),
                        startY = top,
                        endY = bottom,
                    ),
                )
                drawPath(
                    path = line,
                    color = accentColor,
                    style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
            }
        }

        values.indices.forEach { i ->
            labelAt(i)?.let { lbl ->
                val lx = if (values.size == 1) size.width / 2f else i * step
                drawAxisText(measurer, lbl, Offset(lx, bottom + 4.dp.toPx()), center = true)
            }
        }

        val shown = if (touched in values.indices) touched else peak
        if (shown in values.indices && grow.value > 0.96f) {
            val p = pt(shown)
            if (touched >= 0) {
                drawLine(StatsInkMuted, Offset(p.x, top), Offset(p.x, bottom), strokeWidth = 1.dp.toPx())
            }
            drawCircle(StatsCardColor, radius = 6.dp.toPx(), center = p)
            drawCircle(accentColor, radius = 4.dp.toPx(), center = p)
            drawTooltip(measurer, "${nameOf(shown)} · ${valueFormatter(values[shown])}", p)
        }
    }
}

/**
 * Port of Mochi v10.4.0 WeekdayBars: seven Monday-first rounded-top bars anchored square
 * on the baseline. Peak bar lights up in [accentColor]; press-and-drag scrubs tooltips.
 */
@Composable
internal fun WeekdayBars(
    values: List<Long>,
    labels: List<String>,
    modifier: Modifier = Modifier,
    counts: List<Int> = emptyList(),
    accentColor: Color = StatsAccent,
) {
    val measurer = rememberTextMeasurer()
    val grow = rememberChartGrowIn(values)
    var touched by remember(values) { mutableIntStateOf(-1) }
    val peak = remember(values) {
        val maxVal = values.maxOrNull() ?: 0L
        if (maxVal > 0L) values.indexOfFirst { it == maxVal } else -1
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(150.dp)
            .chartScrub(values.size, discrete = true) { touched = it },
    ) {
        if (values.isEmpty()) return@Canvas
        val top = 24.dp.toPx()
        val bottom = size.height - 18.dp.toPx()
        val rawMax = values.maxOrNull() ?: 0L
        val maxV = max(rawMax, 60_000L).toFloat()
        val slot = size.width / values.size
        val barW = min(slot * 0.46f, 22.dp.toPx())
        val cornerR = CornerRadius(4.dp.toPx())

        drawLine(StatsGrid, Offset(0f, bottom), Offset(size.width, bottom), strokeWidth = 1.dp.toPx())
        values.forEachIndexed { i, v ->
            val h = if (v > 0L) (v / maxV) * (bottom - top) * grow.value else 0f
            val x = slot * i + (slot - barW) / 2f
            val color = if (i == peak && v > 0L) accentColor else StatsBarRest
            if (h > 0.5f) {
                // Rounded only at the data end; square base sits cleanly on the baseline
                drawRoundRect(color, Offset(x, bottom - h), Size(barW, h), cornerR)
                drawRect(color, Offset(x, bottom - min(h, cornerR.y)), Size(barW, min(h, cornerR.y)))
            } else {
                // Subtle baseline tick for zero-activity days
                drawRect(
                    color = StatsGrid,
                    topLeft = Offset(x, bottom - 2.dp.toPx()),
                    size = Size(barW, 2.dp.toPx()),
                )
            }
            val label = labels.getOrNull(i).orEmpty()
            drawAxisText(measurer, label, Offset(slot * i + slot / 2f, bottom + 4.dp.toPx()), center = true)
        }

        val shown = if (touched in values.indices) touched else peak
        if (shown in values.indices && grow.value > 0.96f) {
            val v = values[shown]
            val h = if (v > 0L) (v / maxV) * (bottom - top) else 0f
            val count = counts.getOrNull(shown) ?: 0
            val tipText = if (count > 0) {
                val word = if (count == 1) "video" else "videos"
                "${shortWatchDuration(v)} · $count $word"
            } else {
                shortWatchDuration(v)
            }
            drawTooltip(measurer, tipText, Offset(slot * shown + slot / 2f, bottom - h))
        }
    }
}

internal data class DonutSliceDatum(
    val label: String,
    val valueMs: Long,
    val fraction: Float,
)

internal fun buildDonutSlices(items: List<DonutSliceDatum>): List<Pair<Float, Color>> {
    val top = items.take(StatsDonutColors.size)
    val rest = items.drop(StatsDonutColors.size).sumOf { it.fraction.toDouble() }.toFloat()
    return top.mapIndexed { i, item -> item.fraction to StatsDonutColors[i] } +
        if (rest > 0.001f) listOf(rest to StatsDonutOther) else emptyList()
}

/**
 * Port of Mochi v10.4.0 GenreDonut: top five slices in CVD-safe categorical order,
 * remainder folded into "Other", 2dp gaps, animated clockwise sweep reveal.
 */
@Composable
internal fun CategoryDonut(
    items: List<DonutSliceDatum>,
    modifier: Modifier = Modifier,
) {
    val grow = rememberChartGrowIn(items)
    val slices = remember(items) { buildDonutSlices(items) }
    Canvas(modifier = modifier.size(92.dp)) {
        val stroke = 13.dp.toPx()
        val gap = 2.dp.toPx()
        val radius = (size.minDimension / 2f - stroke / 2f).coerceAtLeast(1f)
        val gapDeg = if (slices.size > 1) {
            Math.toDegrees((gap / radius).toDouble()).toFloat()
        } else {
            0f
        }
        var start = -90f
        val total = 360f * grow.value
        slices.forEach { (fraction, color) ->
            val sweep = fraction * total
            val drawSweep = sweep - gapDeg
            if (drawSweep > 0.5f) {
                drawArc(
                    color = color,
                    startAngle = start + gapDeg / 2f,
                    sweepAngle = drawSweep,
                    useCenter = false,
                    topLeft = Offset(stroke / 2f, stroke / 2f),
                    size = Size(size.width - stroke, size.height - stroke),
                    style = Stroke(width = stroke, cap = StrokeCap.Butt),
                )
            }
            start += sweep
        }
    }
}

internal data class WatchingRankRow(
    val title: String,
    val detail: String,
    val value: Long,
    val imageModel: String? = null,
    val swatch: Color? = null,
    @DrawableRes val fallbackIconRes: Int? = null,
    val showMediaSlot: Boolean = true,
)

/**
 * Port of Mochi v10.4.0 RankList: monospace rank index (01..10), optional thumbnail/swatch/icon,
 * 2-line title & detail, and animated share bar normalized against rank #1.
 */
@Composable
internal fun WatchingRankList(
    rows: List<WatchingRankRow>,
    circleMedia: Boolean,
    modifier: Modifier = Modifier,
    accentColor: Color = StatsAccent,
) {
    val best = remember(rows) { rows.maxOfOrNull { it.value }?.coerceAtLeast(1L) ?: 1L }
    val grow = rememberChartGrowIn(rows)
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        rows.forEachIndexed { i, row ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "${i + 1}".padStart(2, '0'),
                    style = TextStyle(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 13.sp,
                        color = if (i == 0) accentColor else StatsInkMuted,
                        fontWeight = if (i == 0) FontWeight.Bold else FontWeight.Normal,
                    ),
                    modifier = Modifier.width(28.dp),
                )

                val mediaShape = if (circleMedia) CircleShape else RoundedCornerShape(8.dp)
                val rowImage = row.imageModel
                val rowSwatch = row.swatch
                val rowIcon = row.fallbackIconRes
                when {
                    row.showMediaSlot && !rowImage.isNullOrBlank() -> {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(mediaShape)
                                .background(StatsChipBgColor),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (rowIcon != null) {
                                Icon(
                                    painter = painterResource(id = rowIcon),
                                    contentDescription = null,
                                    tint = StatsInkMuted,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            AsyncImage(
                                model = rowImage,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(mediaShape),
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                    }
                    row.showMediaSlot && rowIcon != null -> {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(mediaShape)
                                .background(StatsTileBgColor),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painter = painterResource(id = rowIcon),
                                contentDescription = null,
                                tint = if (i == 0) accentColor else StatsInkSecondary,
                                modifier = Modifier.size(19.dp),
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                    }
                    rowSwatch != null -> {
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .clip(CircleShape)
                                .background(rowSwatch),
                        )
                        Spacer(Modifier.width(12.dp))
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = row.title,
                        style = TextStyle(
                            fontFamily = JioHotstarFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = StatsInk,
                        ),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = row.detail,
                        style = TextStyle(
                            fontFamily = JioHotstarFontFamily,
                            fontWeight = FontWeight.Medium,
                            fontSize = 12.sp,
                            color = StatsInkMuted,
                        ),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(6.dp))
                    val targetFraction = (row.value.toFloat() / best).coerceIn(0.02f, 1f)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(CircleShape)
                            .background(StatsGrid),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth((targetFraction * grow.value).coerceIn(0.02f, 1f))
                                .height(3.dp)
                                .clip(CircleShape)
                                .background(
                                    if (i == 0) {
                                        accentColor
                                    } else {
                                        rowSwatch?.copy(alpha = 0.72f) ?: StatsInkSecondary.copy(alpha = 0.55f)
                                    },
                                ),
                        )
                    }
                }
            }
        }
    }
}

// --- Canvas drawing helpers -------------------------------------------------------------------

private fun DrawScope.drawAxisText(
    measurer: TextMeasurer,
    text: String,
    at: Offset,
    center: Boolean = false,
) {
    if (text.isEmpty()) return
    val layout = measurer.measure(text, AxisTextStyle, softWrap = false, maxLines = 1)
    val maxX = (size.width - layout.size.width).coerceAtLeast(0f)
    val x = if (center) (at.x - layout.size.width / 2f).coerceIn(0f, maxX) else at.x
    drawText(layout, topLeft = Offset(x, at.y))
}

private fun DrawScope.drawTooltip(
    measurer: TextMeasurer,
    text: String,
    anchor: Offset,
) {
    if (text.isEmpty()) return
    val layout = measurer.measure(text, TooltipTextStyle, softWrap = false, maxLines = 1)
    val padH = 8.dp.toPx()
    val padV = 4.dp.toPx()
    val w = layout.size.width + padH * 2f
    val h = layout.size.height + padV * 2f
    val maxX = (size.width - w).coerceAtLeast(0f)
    val x = (anchor.x - w / 2f).coerceIn(0f, maxX)
    val y = (anchor.y - h - 8.dp.toPx()).coerceAtLeast(0f)
    drawRoundRect(StatsTooltipBg, Offset(x, y), Size(w, h), CornerRadius(h / 2f))
    drawText(layout, topLeft = Offset(x + padH, y + padV))
}

/** Press-and-drag to scrub the nearest point or bar; lifting releases the readout back to peak. */
private fun Modifier.chartScrub(
    count: Int,
    discrete: Boolean = false,
    onIndex: (Int) -> Unit,
): Modifier = pointerInput(count, discrete) {
    if (count == 0) return@pointerInput
    fun indexAt(x: Float): Int = if (discrete) {
        (x / (size.width.toFloat() / count)).toInt().coerceIn(0, count - 1)
    } else {
        (x / (size.width.toFloat() / max(1, count - 1))).roundToInt().coerceIn(0, count - 1)
    }
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        onIndex(indexAt(down.position.x))
        while (true) {
            val event = awaitPointerEvent()
            val change = event.changes.firstOrNull { it.id == down.id } ?: break
            if (!change.pressed) break
            onIndex(indexAt(change.position.x))
        }
        onIndex(-1)
    }
}
