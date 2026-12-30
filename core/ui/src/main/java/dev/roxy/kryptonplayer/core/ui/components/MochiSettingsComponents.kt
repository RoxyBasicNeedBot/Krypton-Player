package dev.roxy.kryptonplayer.core.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.roxy.kryptonplayer.core.ui.R
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/**
 * Cold matte obsidian palette modeled after Mochi Music's native settings surfaces.
 * Intentionally avoids warm grays, loud saturated borders, and shiny glass top highlights.
 */
object MochiSettingsColors {
    val Canvas = Color(0xFF000000)
    val Card = Color(0xFF141519)
    val CardElevated = Color(0xFF191B21)
    val Row = Color(0xFF1D1F26)
    val Stage = Color(0xFF0B0C10)
    val Border = Color(0xFF262832).copy(alpha = 0.72f)
    val BorderSubtle = Color.White.copy(alpha = 0.06f)
    val Divider = Color(0xFF23252D)
    val IconBadge = Color(0xFF21232B)
    val TextPrimary = Color(0xFFF4F5F8)
    val TextSecondary = Color(0xFF9499A7)
    val TextMuted = Color(0xFF6B707D)
    val AccentWhite = Color(0xFFF5F6FA)
    val SwitchTrackOn = Color(0xFF8E8E93)
    val SwitchThumbOff = Color(0xFF8E8E93)
    val SwitchBorderOff = Color(0xFF8E8E93).copy(alpha = 0.45f)
}

/**
 * Global one-shot navigation highlight coordinator so deep search hits in All Settings
 * automatically scroll to and highlight the target control on destination screens.
 */
object MochiSettingsHighlight {
    var pendingKey by mutableStateOf<String?>(null)

    fun trigger(key: String?) {
        pendingKey = key
    }

    fun clear() {
        pendingKey = null
    }
}

/**
 * Marks a settings row or card as a deep-linkable target for All Settings search.
 * When [MochiSettingsHighlight.pendingKey] matches [highlightKey], scrolls the item into view
 * and plays a brief cold white pulse ring.
 */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.mochyHighlightTarget(
    highlightKey: String,
    cornerRadius: Dp = 20.dp,
): Modifier = composed {
    val bringIntoViewRequester = remember { BringIntoViewRequester() }
    val pulse = remember { Animatable(0f) }
    val activePending = MochiSettingsHighlight.pendingKey

    LaunchedEffect(activePending, highlightKey) {
        if (activePending == highlightKey) {
            delay(130L)
            runCatching { bringIntoViewRequester.bringIntoView() }
            pulse.snapTo(1f)
            delay(950L)
            pulse.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 1100, easing = FastOutSlowInEasing),
            )
            if (MochiSettingsHighlight.pendingKey == highlightKey) {
                MochiSettingsHighlight.clear()
            }
        }
    }

    this
        .bringIntoViewRequester(bringIntoViewRequester)
        .drawWithContent {
            drawContent()
            val t = pulse.value
            if (t > 0.01f) {
                val radiusPx = cornerRadius.toPx()
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.09f * t),
                    cornerRadius = CornerRadius(radiusPx, radiusPx),
                )
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.48f * t),
                    cornerRadius = CornerRadius(radiusPx, radiusPx),
                    style = Stroke(width = 1.6.dp.toPx()),
                )
            }
        }
}

/**
 * Exact Mochy Music v10.4.0 outlined yellow BETA capsule badge (`#F5E27A`, monospace `11.sp`).
 */
@Composable
fun MochyBetaBadge(
    modifier: Modifier = Modifier,
    label: String = "BETA",
    color: Color = Color(0xFFF5E27A),
) {
    Text(
        text = label,
        color = color,
        fontSize = 11.sp,
        fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        letterSpacing = 1.sp,
        maxLines = 1,
        modifier = modifier
            .border(1.dp, color.copy(alpha = 0.8f), CircleShape)
            .padding(horizontal = 12.dp, vertical = 3.dp),
    )
}

/**
 * Exact Mochy Music v10.4.0 `AppSwitch` (`52×32.dp` capsule, `#8E8E93` track/thumb,
 * solid white thumb when ON, transparent bordered track when OFF, `0.38f` disabled alpha).
 */
@Composable
fun MochiSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onTrackColor: Color = MochiSettingsColors.SwitchTrackOn,
) {
    val mochyHaptics = LocalMochyHaptics.current
    val activeLook = dev.roxy.kryptonplayer.core.ui.modules.LocalKryptonActiveLook.current
    val interactionSource = remember { MutableInteractionSource() }

    val resolvedOnTrackColor = if (onTrackColor == MochiSettingsColors.SwitchTrackOn) {
        activeLook.switchOnColorArgb?.let { Color(it) } ?: onTrackColor
    } else {
        onTrackColor
    }
    val shapeMode = activeLook.switchShape
    val trackW = when (shapeMode) {
        "wide" -> 58.dp
        "square" -> 54.dp
        else -> 52.dp
    }
    val trackH = when (shapeMode) {
        "wide" -> 30.dp
        "square" -> 30.dp
        else -> 32.dp
    }
    val thumbW = when (shapeMode) {
        "wide" -> 34.dp
        "square" -> 26.dp
        else -> 24.dp
    }
    val thumbH = when (shapeMode) {
        "wide" -> 24.dp
        "square" -> 24.dp
        else -> 24.dp
    }
    val horizPad = if (shapeMode == "wide" || shapeMode == "square") 3.dp else 4.dp
    val trackShape = if (shapeMode == "square") RoundedCornerShape(9.dp) else CircleShape
    val thumbShape = if (shapeMode == "square") RoundedCornerShape(7.dp) else CircleShape
    val travelMax = (trackW - thumbW - horizPad * 2).coerceAtLeast(0.dp)

    val progress by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = tween(durationMillis = 150),
        label = "mochy_switch_progress",
    )

    val trackColor by animateColorAsState(
        targetValue = if (checked) resolvedOnTrackColor else Color.Transparent,
        animationSpec = tween(durationMillis = 150),
        label = "mochy_switch_track",
    )

    val thumbColor by animateColorAsState(
        targetValue = if (checked) Color.White else MochiSettingsColors.SwitchThumbOff,
        animationSpec = tween(durationMillis = 150),
        label = "mochy_switch_thumb",
    )

    val borderColor by animateColorAsState(
        targetValue = if (!enabled && checked) Color.Transparent else MochiSettingsColors.SwitchBorderOff,
        animationSpec = tween(durationMillis = 150),
        label = "mochy_switch_border",
    )

    Box(
        modifier = modifier
            .alpha(if (enabled) 1f else 0.38f)
            .size(width = trackW, height = trackH)
            .clip(trackShape)
            .background(trackColor)
            .border(width = 1.dp, color = borderColor, shape = trackShape)
            .semantics {
                role = Role.Switch
                toggleableState = ToggleableState(checked)
            }
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                onClick = {
                    val next = !checked
                    mochyHaptics.play(if (next) HapticCue.TOGGLE_ON else HapticCue.TOGGLE_OFF)
                    onCheckedChange(next)
                },
            )
            .padding(horizontal = horizPad),
        contentAlignment = Alignment.CenterStart,
    ) {
        val travelDp = travelMax * progress
        Box(
            modifier = Modifier
                .offset { IntOffset(travelDp.toPx().roundToInt(), 0) }
                .size(width = thumbW, height = thumbH)
                .clip(thumbShape)
                .background(thumbColor),
        )
    }
}

/**
 * Clean obsidian section header for Mochi settings subscreens.
 */
@Composable
fun MochiSectionLabel(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text.uppercase(),
        modifier = modifier.padding(start = 6.dp, top = 16.dp, bottom = 8.dp),
        style = MaterialTheme.typography.labelSmall.copy(
            fontSize = 11.5.sp,
            letterSpacing = 0.9.sp,
            fontWeight = FontWeight.SemiBold,
        ),
        color = MochiSettingsColors.TextSecondary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/**
 * Unified matte obsidian card container matching Mochi Music SettingsGroup surfaces.
 */
@Composable
fun MochiSettingsCard(
    modifier: Modifier = Modifier,
    containerColor: Color = MochiSettingsColors.Card,
    borderColor: Color = MochiSettingsColors.Border,
    cornerRadius: Dp = 20.dp,
    content: @Composable () -> Unit,
) {
    val activeLook = dev.roxy.kryptonplayer.core.ui.modules.LocalKryptonActiveLook.current
    val resolvedContainer = if (containerColor == MochiSettingsColors.Card) {
        activeLook.surfaceColorArgb?.let { Color(it) } ?: containerColor
    } else {
        containerColor
    }
    val resolvedBorder = if (borderColor == MochiSettingsColors.Border) {
        activeLook.lineColorArgb?.let { Color(it).copy(alpha = 0.35f) } ?: borderColor
    } else {
        borderColor
    }
    val resolvedCorner = if (cornerRadius == 20.dp) {
        activeLook.cardCornerDp?.dp ?: cornerRadius
    } else {
        cornerRadius
    }
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(resolvedCorner),
        color = resolvedContainer,
        border = BorderStroke(0.75.dp, resolvedBorder),
    ) {
        content()
    }
}

/**
 * Inner rounded preview pane used inside Mochi customization cards, with optional sunken bottom fade.
 */
@Composable
fun MochiPreviewFrame(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 14.dp,
    aspectRatio: Float? = null,
    backgroundColor: Color = MochiSettingsColors.Stage,
    borderColor: Color = Color.White.copy(alpha = 0.06f),
    showBottomFade: Boolean = false,
    content: @Composable BoxScope.() -> Unit,
) {
    val ratioModifier = if (aspectRatio != null) {
        modifier.aspectRatio(aspectRatio)
    } else {
        modifier
    }
    Box(
        modifier = ratioModifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(cornerRadius))
            .background(backgroundColor)
            .border(0.75.dp, borderColor, RoundedCornerShape(cornerRadius)),
    ) {
        content()
        if (showBottomFade) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(28.dp)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, backgroundColor.copy(alpha = 0.92f)),
                        ),
                    ),
            )
        }
    }
}

/**
 * Mochi signature customization effect card: title + optional badge + subtitle + MochiSwitch,
 * followed by a live miniature visual preview pane and optional footer control (e.g., Low | High pill).
 */
@Composable
fun MochiEffectCard(
    title: String,
    subtitle: String? = null,
    badge: String? = null,
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    preview: (@Composable () -> Unit)? = null,
    footer: (@Composable () -> Unit)? = null,
) {
    MochiSettingsCard(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontSize = 15.5.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = MochiSettingsColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (!badge.isNullOrBlank()) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MochiSettingsColors.IconBadge,
                                border = BorderStroke(0.6.dp, MochiSettingsColors.BorderSubtle),
                            ) {
                                Text(
                                    text = badge,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Medium,
                                    ),
                                    color = MochiSettingsColors.TextSecondary,
                                )
                            }
                        }
                    }
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontSize = 12.5.sp,
                                lineHeight = 16.sp,
                            ),
                            color = MochiSettingsColors.TextSecondary,
                        )
                    }
                }
                MochiSwitch(
                    checked = enabled,
                    onCheckedChange = onToggle,
                )
            }

            if (preview != null) {
                preview()
            }

            if (footer != null) {
                HorizontalDivider(
                    thickness = 0.6.dp,
                    color = MochiSettingsColors.Divider,
                )
                footer()
            }
        }
    }
}

/**
 * Bare, high-precision capsule slider with circular matte thumb and haptic step feedback,
 * modeled directly after Mochi Music's CustomiseSliderCard.
 */
@Composable
fun MochiBareSlider(
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    onValueChangeFinished: () -> Unit = {},
    enabled: Boolean = true,
    accentColor: Color = MochiSettingsColors.AccentWhite,
    trackColor: Color = MochiSettingsColors.Row,
) {
    val haptic = LocalHapticFeedback.current
    var widthPx by remember { mutableFloatStateOf(1f) }
    var lastHapticBucket by remember { mutableIntStateOf(-1) }

    val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(0.0001f)
    val fraction = ((value - valueRange.start) / span).coerceIn(0f, 1f)

    fun mapOffsetToValue(xPx: Float): Float {
        val ratio = (xPx / widthPx).coerceIn(0f, 1f)
        val bucket = (ratio * 20f).roundToInt()
        if (bucket != lastHapticBucket) {
            lastHapticBucket = bucket
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
        return valueRange.start + ratio * span
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(28.dp)
            .alpha(if (enabled) 1f else 0.45f)
            .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(enabled, valueRange) {
                if (!enabled) return@pointerInput
                detectTapGestures { offset ->
                    onValueChange(mapOffsetToValue(offset.x))
                    onValueChangeFinished()
                }
            }
            .pointerInput(enabled, valueRange) {
                if (!enabled) return@pointerInput
                detectHorizontalDragGestures(
                    onDragEnd = { onValueChangeFinished() },
                    onDragCancel = { onValueChangeFinished() },
                ) { change, _ ->
                    change.consume()
                    onValueChange(mapOffsetToValue(change.position.x))
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val trackHeight = 3.5.dp.toPx()
            val thumbRadius = 8.5.dp.toPx()
            val centerY = size.height / 2f
            val usableWidth = (size.width - thumbRadius * 2f).coerceAtLeast(1f)
            val thumbCenterX = thumbRadius + usableWidth * fraction

            drawRoundRect(
                color = trackColor,
                topLeft = Offset(thumbRadius, centerY - trackHeight / 2f),
                size = Size(usableWidth, trackHeight),
                cornerRadius = CornerRadius(trackHeight / 2f),
            )
            drawRoundRect(
                color = accentColor,
                topLeft = Offset(thumbRadius, centerY - trackHeight / 2f),
                size = Size((thumbCenterX - thumbRadius).coerceAtLeast(0f), trackHeight),
                cornerRadius = CornerRadius(trackHeight / 2f),
            )
            drawCircle(
                color = Color.Black.copy(alpha = 0.25f),
                radius = thumbRadius + 1.5.dp.toPx(),
                center = Offset(thumbCenterX, centerY),
            )
            drawCircle(
                color = accentColor,
                radius = thumbRadius,
                center = Offset(thumbCenterX, centerY),
            )
        }
    }
}

/**
 * Mochi Music styled slider card with title, right-aligned readout pill (e.g. "36px" / "1.0x"),
 * bare capsule slider, and optional range end labels.
 */
@Composable
fun MochiSliderCard(
    title: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    minLabel: String? = null,
    maxLabel: String? = null,
    onValueChangeFinished: () -> Unit = {},
    enabled: Boolean = true,
) {
    MochiSettingsCard(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = MochiSettingsColors.TextPrimary,
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                            color = MochiSettingsColors.TextSecondary,
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MochiSettingsColors.Row,
                    border = BorderStroke(0.6.dp, MochiSettingsColors.BorderSubtle),
                ) {
                    Text(
                        text = valueText,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = MochiSettingsColors.TextPrimary,
                    )
                }
            }

            MochiBareSlider(
                value = value,
                valueRange = valueRange,
                onValueChange = onValueChange,
                onValueChangeFinished = onValueChangeFinished,
                enabled = enabled,
            )

            if (minLabel != null || maxLabel != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = minLabel.orEmpty(),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                        color = MochiSettingsColors.TextMuted,
                    )
                    Text(
                        text = maxLabel.orEmpty(),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                        color = MochiSettingsColors.TextMuted,
                    )
                }
            }
        }
    }
}

/**
 * Compact sliding monochrome pill selector (e.g. Low | High blur quality).
 */
@Composable
fun MochiMiniSegmented(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    if (options.isEmpty()) return
    val clamped = selectedIndex.coerceIn(0, options.lastIndex)
    val animatedIndex by animateFloatAsState(
        targetValue = clamped.toFloat(),
        animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow),
        label = "mochy_segmented_index",
    )

    BoxWithConstraints(
        modifier = modifier
            .height(34.dp)
            .alpha(if (enabled) 1f else 0.45f)
            .clip(RoundedCornerShape(10.dp))
            .background(MochiSettingsColors.Stage)
            .border(0.7.dp, MochiSettingsColors.BorderSubtle, RoundedCornerShape(10.dp))
            .padding(3.dp),
    ) {
        val segmentWidth = maxWidth / options.size
        Box(
            modifier = Modifier
                .offset(x = segmentWidth * animatedIndex)
                .width(segmentWidth)
                .fillMaxHeight()
                .clip(RoundedCornerShape(7.dp))
                .background(MochiSettingsColors.Row)
                .border(0.6.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(7.dp)),
        )
        Row(modifier = Modifier.fillMaxSize()) {
            options.forEachIndexed { idx, label ->
                val isSelected = idx == clamped
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(7.dp))
                        .clickable(enabled = enabled) { onSelect(idx) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontSize = 12.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        ),
                        color = if (isSelected) MochiSettingsColors.TextPrimary else MochiSettingsColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/**
 * Clean Mochi-styled obsidian top header bar for settings subscreens with iOS back arrow
 * and subtle frosted hairline separation.
 */
@Composable
fun MochiSubScreenTopBar(
    title: String,
    onNavigateUp: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(MochiSettingsColors.Canvas)
            .statusBarsPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(60.dp)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(
                modifier = Modifier.size(38.dp),
                shape = CircleShape,
                color = MochiSettingsColors.CardElevated,
                border = BorderStroke(0.75.dp, MochiSettingsColors.Border),
                onClick = onNavigateUp,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        painter = painterResource(id = R.drawable.mochy_arrow_back_ios),
                        contentDescription = "Back",
                        tint = MochiSettingsColors.TextPrimary,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    color = MochiSettingsColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp),
                        color = MochiSettingsColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            actions()
        }
        HorizontalDivider(
            thickness = 0.6.dp,
            color = MochiSettingsColors.BorderSubtle,
        )
    }
}
