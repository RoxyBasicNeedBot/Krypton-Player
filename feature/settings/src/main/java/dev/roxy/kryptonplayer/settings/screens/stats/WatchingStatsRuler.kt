/*
 * Adapted from Mochy Music v10.4.0 (5812043e) — recap/StatsRuler.kt
 * Upstream repository: https://github.com/realidkroo/Mochy-Music
 * License: GNU General Public License v3.0 (GPL-3.0)
 *
 * Interactive period ruler using java.util.Calendar so minSdk 24 is fully supported
 * without requiring java.time desugaring. Subtle tick heights scale with real watch activity.
 */
package dev.roxy.kryptonplayer.settings.screens.stats

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.roxy.kryptonplayer.core.ui.theme.JioHotstarFontFamily
import kotlinx.coroutines.launch
import java.text.DateFormatSymbols
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Calendar period represented on the interactive ruler.
 * [month] is 1-based (1 = January .. 12 = December) for [Kind.Month], and 1 for [Kind.Year].
 */
data class StatsPeriod(
    val kind: Kind,
    val year: Int,
    val month: Int = 1,
) {
    enum class Kind {
        Month,
        Year,
    }

    fun lengthOfMonth(): Int {
        val cal = Calendar.getInstance().apply {
            clear()
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, (month - 1).coerceIn(0, 11))
            set(Calendar.DAY_OF_MONTH, 1)
        }
        return cal.getActualMaximum(Calendar.DAY_OF_MONTH)
    }

    fun previous(): StatsPeriod = if (kind == Kind.Month) {
        if (month == 1) StatsPeriod(Kind.Month, year - 1, 12) else StatsPeriod(Kind.Month, year, month - 1)
    } else {
        StatsPeriod(Kind.Year, year - 1, 1)
    }

    fun displayLabel(locale: Locale = Locale.getDefault()): String = if (kind == Kind.Month) {
        statsMonthFullName(month, locale)
    } else {
        "$year"
    }

    fun fullTitle(locale: Locale = Locale.getDefault()): String = if (kind == Kind.Month) {
        "${statsMonthFullName(month, locale)} $year"
    } else {
        "$year"
    }
}

internal fun statsMonthFullName(month: Int, locale: Locale = Locale.getDefault()): String {
    val months = DateFormatSymbols.getInstance(locale).months
    return months.getOrNull((month - 1).coerceIn(0, 11)).orEmpty().ifBlank { "Month $month" }
}

internal fun statsMonthShortName(month: Int, locale: Locale = Locale.getDefault()): String {
    val months = DateFormatSymbols.getInstance(locale).shortMonths
    return months.getOrNull((month - 1).coerceIn(0, 11)).orEmpty().ifBlank { "M$month" }
}

private val RulerItemWidth = 160.dp
private val RulerHeight = 88.dp
private val RulerRestAnchor = 64.dp
private val RulerLabelBottom = 40.dp
private val RulerTicksCentre = 66.dp
private val RulerMajorTick = 34.dp
private val RulerMinorTick = 20.dp
private val RulerActivityBoost = 12.dp
private val RulerHighlightTick = 44.dp
private val RulerEdgeFade = 40.dp
private const val RulerSmallLabelScale = 0.48f

private val RulerGreyLabel = Color(0xFF474747)
private val RulerGreyLabelLit = Color(0xFF6E6E6E)

private val RulerBigLabelStyle = TextStyle(
    fontFamily = JioHotstarFontFamily,
    fontWeight = FontWeight.Bold,
    fontSize = 30.sp,
    letterSpacing = (-1.1).sp,
)

/**
 * Port of Mochi v10.4.0 StatsRuler:
 * - Horizontal scrubbing ruler of months (one tick per day) or years (one tick per month).
 * - Dragging lifts the highlight bar to the center with smooth spring physics and tick haptics.
 * - Releasing snaps to the nearest available period (bounces back if a period has no history).
 * - [tickActivity] keys are `"yyyy-M-d"` for month ticks and `"yyyy-M"` for year ticks (0f..1f).
 */
@Composable
internal fun WatchingStatsRuler(
    selected: StatsPeriod,
    available: Set<StatsPeriod>,
    currentYear: Int,
    onSelect: (StatsPeriod) -> Unit,
    labelStart: Dp,
    modifier: Modifier = Modifier,
    tickActivity: Map<String, Float> = emptyMap(),
) {
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val measurer = rememberTextMeasurer()

    val itemsKey = if (selected.kind == StatsPeriod.Kind.Month) selected.year else 0
    val items = remember(selected.kind, itemsKey, currentYear, available) {
        if (selected.kind == StatsPeriod.Kind.Month) {
            (1..12).map { StatsPeriod(StatsPeriod.Kind.Month, selected.year, it) }
        } else {
            val minYear = minOf(available.minOfOrNull { it.year } ?: currentYear, currentYear) - 2
            val maxYear = maxOf(available.maxOfOrNull { it.year } ?: currentYear, currentYear) + 1
            (minYear..maxYear).map { StatsPeriod(StatsPeriod.Kind.Year, it, 1) }
        }
    }
    val labels = remember(items, measurer) {
        items.map { measurer.measure(it.displayLabel(), RulerBigLabelStyle, softWrap = false, maxLines = 1) }
    }

    val committed = items.indexOf(selected).coerceAtLeast(0)
    val currentCommitted by rememberUpdatedState(committed)
    val currentAvailable by rememberUpdatedState(available)
    val currentOnSelect by rememberUpdatedState(onSelect)

    val pos = remember(items) { Animatable(committed.toFloat()) }
    val lift = remember { Animatable(0f) }
    var dragging by remember { mutableStateOf(false) }
    var lastTick by remember { mutableIntStateOf(committed) }

    LaunchedEffect(committed, items) {
        if (!dragging && pos.targetValue != committed.toFloat()) {
            pos.animateTo(committed.toFloat(), spring(dampingRatio = 0.85f, stiffness = 240f))
        }
    }

    val itemPx = with(density) { RulerItemWidth.toPx() }

    fun settle(velocity: Float) {
        dragging = false
        val projected = pos.value - velocity / itemPx * 0.18f
        var target = projected.roundToInt().coerceIn(0, items.lastIndex)
        if (items[target] !in currentAvailable) target = currentCommitted
        scope.launch { lift.animateTo(0f, tween(durationMillis = 460, easing = StatsEmphasized)) }
        scope.launch { pos.animateTo(target.toFloat(), spring(dampingRatio = 0.82f, stiffness = 260f)) }
        if (target != currentCommitted) currentOnSelect(items[target])
    }

    val rulerDescription = "Watching stats period ruler, ${selected.fullTitle()}"

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(RulerHeight)
            .semantics { contentDescription = rulerDescription }
            .pointerInput(items) {
                val tracker = VelocityTracker()
                detectHorizontalDragGestures(
                    onDragStart = {
                        tracker.resetTracking()
                        dragging = true
                        scope.launch { pos.stop() }
                        scope.launch { lift.animateTo(1f, tween(durationMillis = 340, easing = StatsEmphasized)) }
                    },
                    onDragEnd = { settle(tracker.calculateVelocity().x) },
                    onDragCancel = { settle(0f) },
                ) { change, dx ->
                    change.consume()
                    tracker.addPosition(change.uptimeMillis, change.position)
                    scope.launch {
                        pos.snapTo((pos.value - dx / itemPx).coerceIn(-0.45f, items.lastIndex + 0.45f))
                        val under = pos.value.roundToInt().coerceIn(0, items.lastIndex)
                        if (under != lastTick) {
                            lastTick = under
                            haptic.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
                        }
                    }
                }
            }
            .pointerInput(items) {
                detectTapGestures { at ->
                    val anchor = RulerRestAnchor.toPx()
                    val idx = (pos.value + (at.x - anchor) / itemPx).roundToInt()
                    if (idx !in items.indices || items[idx] !in currentAvailable) return@detectTapGestures
                    lastTick = idx
                    haptic.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
                    scope.launch { pos.animateTo(idx.toFloat(), spring(dampingRatio = 0.82f, stiffness = 260f)) }
                    if (idx != currentCommitted) currentOnSelect(items[idx])
                }
            },
    ) {
        val p = pos.value
        val anchor = statsLerpFloat(RulerRestAnchor.toPx(), size.width / 2f, lift.value)
        val fade = RulerEdgeFade.toPx()
        val cy = RulerTicksCentre.toPx()
        val labelBottom = RulerLabelBottom.toPx()
        fun edge(x: Float): Float = rulerSmooth(x / fade) * rulerSmooth((size.width - x) / fade)

        items.forEachIndexed { i, period ->
            val x0 = anchor + (i - p) * itemPx
            if (x0 > size.width + itemPx || x0 + itemPx < -itemPx) return@forEachIndexed
            val open = period in available

            val ticks = if (period.kind == StatsPeriod.Kind.Month) period.lengthOfMonth() else 12
            val step = itemPx / ticks
            for (k in 0 until ticks) {
                val x = x0 + k * step
                if (x < -2f || x > size.width + 2f) continue
                val major = k == 0
                val key = if (period.kind == StatsPeriod.Kind.Month) {
                    "${period.year}-${period.month}-${k + 1}"
                } else {
                    "${period.year}-${k + 1}"
                }
                val activity = tickActivity[key] ?: 0f
                val h = if (major) {
                    max(RulerMajorTick.toPx(), (RulerMinorTick + RulerActivityBoost * activity).toPx())
                } else {
                    (RulerMinorTick + RulerActivityBoost * activity).toPx()
                }
                val baseAlpha = when {
                    activity > 0.05f -> 0.92f
                    open -> if (major) 0.88f else 0.50f
                    else -> if (major) 0.30f else 0.17f
                }
                val a = baseAlpha * edge(x)
                if (a <= 0.01f) continue
                val tickColor = if (activity > 0.25f) {
                    lerp(Color.White, StatsAccent, (activity * 0.85f).coerceIn(0f, 0.85f))
                } else {
                    Color.White
                }
                drawLine(
                    color = tickColor.copy(alpha = a),
                    start = Offset(x, cy - h / 2f),
                    end = Offset(x, cy + h / 2f),
                    strokeWidth = (if (major || activity > 0.25f) 2.dp else 1.3.dp).toPx(),
                    cap = StrokeCap.Round,
                )
            }

            // Label centered over its first tick; chosen period grows and aligns left at rest
            val near = (1f - abs(i - p)).coerceIn(0f, 1f)
            val layout = labels[i]
            val k = statsLerpFloat(RulerSmallLabelScale, 1f, near)
            val w = layout.size.width * k
            val h = layout.size.height * k
            val aligned = x0 - (RulerRestAnchor.toPx() - labelStart.toPx())
            val left = max(statsLerpFloat(x0 - w / 2f, aligned, near * (1f - lift.value)), 6.dp.toPx())
            val color = if (open) {
                lerp(StatsInkMuted, StatsInk, near)
            } else {
                lerp(RulerGreyLabel, RulerGreyLabelLit, near)
            }
            val alpha = max(edge(x0), near)
            if (alpha > 0.01f) {
                translate(left = left, top = labelBottom - h) {
                    scale(scaleX = k, scaleY = k, pivot = Offset.Zero) {
                        drawText(layout, color = color, alpha = alpha)
                    }
                }
            }
        }

        // Active center/rest highlight bar
        val under = p.roundToInt().coerceIn(0, items.lastIndex)
        val lit = items[under] in available
        val hh = RulerHighlightTick.toPx()
        drawLine(
            color = if (lit) StatsAccent else RulerGreyLabelLit,
            start = Offset(anchor, cy - hh / 2f),
            end = Offset(anchor, cy + hh / 2f),
            strokeWidth = 3.dp.toPx(),
            cap = StrokeCap.Round,
        )
    }
}

private fun rulerSmooth(x: Float): Float {
    val t = x.coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}
