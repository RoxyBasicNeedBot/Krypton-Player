/*
 * Visual kit & page chrome for Audio Lab, adapted from Mochy Music v10.4.0 (5812043e), GPL-3.0:
 *   https://github.com/realidkroo/Mochy-Music
 *   - ui/screens/audiolab/AudioLabPage.kt (dot-grid backdrop, shrinking blur header, curved #000 sheet)
 *   - ui/screens/audiolab/AudioLabKit.kt (LabCard, LabStage, LabToggleRow, LabSlider, LabPanel, LabChips, LabSegmented)
 *   - ui/screens/audiolab/AudioLabScreen.kt (BigHubCard, SmallHubCard, Equalizer/FX/Pass/Transition sketches)
 */
package dev.roxy.kryptonplayer.settings.screens.audio

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import dev.roxy.kryptonplayer.core.ui.components.MochiSwitch
import dev.roxy.kryptonplayer.core.ui.components.mochyItemPress
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

internal object LabColors {
    val PageBackdrop = Color(0xFF141416)
    val Sheet = Color.Black
    val Card = Color(0xFF1C1C1E)
    val Stage = Color(0xFF0E0E10)
    val StageLine = Color(0xFF2E2E32)
    val Row = Color(0xFF26262A)
    val Chip = Color(0xFF232327)
    val Primary = Color.White
    val Secondary = Color(0xFF9A9AA0)
    val Faint = Color(0xFF5C5C63)
    val Sketch = Color(0xFF6A6A70)
    val ActiveDot = Color(0xFF8BE07A)
    val BackButton = Color(0xFF5E5E62)

    val Nodes = listOf(
        Color(0xFFF28BA8),
        Color(0xFFF2A46B),
        Color(0xFF8FD98B),
        Color(0xFF6BBAF2),
        Color(0xFFB98CF2),
    )

    fun node(index: Int): Color = Nodes[index.mod(Nodes.size)]
}

internal data class LabTitle(
    val first: String,
    val second: String = "",
    val firstSize: TextUnit = 46.sp,
    val secondSize: TextUnit = 46.sp,
    val firstDim: Boolean = false,
    val secondDim: Boolean = false,
)

internal data class LabChipItem(
    val key: String,
    val label: String,
    val dot: Color? = null,
)

private val SheetCorner = 40.dp
private val SheetShape = RoundedCornerShape(topStart = SheetCorner, topEnd = SheetCorner)
private val ContentMaxWidth = 680.dp
private val SideMargin = 22.dp
private val BackSize = 34.dp
private val TopScrimBrush = Brush.verticalGradient(
    listOf(Color.Black, Color.Black.copy(alpha = 0.85f), Color.Transparent),
)
private val LabBackdropShapes = Array(61) { step -> RoundedCornerShape((step * 0.5f).dp) }

/**
 * Exact Mochi Audio Lab page frame: fixed GPU-tiled dot-grid header that shrinks, rounds,
 * dims, and blurs as the pure-black 40dp curved sheet scrolls smoothly over it.
 */
@Composable
internal fun AudioLabPageScaffold(
    title: LabTitle,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    art: (@Composable BoxScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scroll = rememberScrollState()
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    SubcomposeLayout(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black),
    ) { constraints ->
        val maxWidth = constraints.maxWidth.toDp()
        val viewport = constraints.maxHeight.toDp()
        val wide = maxWidth > ContentMaxWidth + SideMargin * 2
        val inset = if (wide) (maxWidth - ContentMaxWidth) / 2 + SideMargin else SideMargin
        val titleScale = (maxWidth / 400.dp).coerceIn(1f, 1.55f)
        val loose = constraints.copy(minWidth = 0, minHeight = 0, maxHeight = Constraints.Infinity)

        val headerHeight = subcompose("measure") {
            LabHeader(title = title, subtitle = subtitle, inset = inset, statusTop = statusTop, scale = titleScale)
        }.maxOfOrNull { it.measure(loose).height } ?: 0
        val headerDp = headerHeight.toDp()

        val backdrop = subcompose("backdrop") {
            LabBackdrop(scroll = scroll, headerHeight = headerHeight) {
                if (art != null) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .fillMaxWidth(if (wide) 0.40f else 0.48f)
                            .height(headerDp + 52.dp)
                            .padding(top = statusTop + 20.dp),
                    ) {
                        art()
                    }
                }
                LabHeader(title = title, subtitle = subtitle, inset = inset, statusTop = statusTop, scale = titleScale)
            }
        }.map { it.measure(constraints) }

        val body = subcompose("body") {
            Box(Modifier.fillMaxSize().graphicsLayer()) {
                Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
                    Spacer(Modifier.height(headerDp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = viewport - headerDp + SheetCorner)
                            .background(LabColors.Sheet, SheetShape),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Column(
                            modifier = Modifier
                                .widthIn(max = ContentMaxWidth)
                                .fillMaxWidth()
                                .navigationBarsPadding()
                                .padding(horizontal = SideMargin)
                                .padding(top = 28.dp, bottom = 36.dp),
                            content = content,
                        )
                    }
                }
                LabTopScrim(scroll = scroll, headerHeight = headerHeight, statusTop = statusTop)
                LabBackButton(
                    onBack = onBack,
                    modifier = Modifier.padding(start = inset, top = statusTop + 14.dp),
                )
            }
        }.map { it.measure(constraints) }

        layout(constraints.maxWidth, constraints.maxHeight) {
            backdrop.forEach { it.place(0, 0) }
            body.forEach { it.place(0, 0) }
        }
    }
}

@Composable
private fun LabBackdrop(
    scroll: ScrollState,
    headerHeight: Int,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                val covered = (scroll.value / headerHeight.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                val scale = 1f - 0.07f * covered
                scaleX = scale
                scaleY = scale
                transformOrigin = TransformOrigin(0.5f, 0f)
                alpha = 1f - 0.40f * covered
                shape = LabBackdropShapes[(covered * 60f + 0.5f).toInt().coerceIn(0, 60)]
                clip = covered > 0f
                renderEffect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && covered > 0.02f) {
                    val radius = 16.dp.toPx() * covered
                    BlurEffect(radius, radius, TileMode.Decal)
                } else {
                    null
                }
            }
            .background(LabColors.PageBackdrop)
            .labDotGrid(),
        content = content,
    )
}

@Composable
private fun LabHeader(
    title: LabTitle,
    subtitle: String?,
    inset: Dp,
    statusTop: Dp,
    scale: Float,
) {
    val fontScale = LocalDensity.current.fontScale
    val keep = fontScale.coerceAtMost(1.15f) / fontScale * scale
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = inset,
                end = inset,
                top = statusTop + 14.dp + BackSize + 18.dp,
                bottom = SheetCorner + 24.dp,
            ),
    ) {
        Text(
            text = title.first,
            fontWeight = FontWeight.Bold,
            fontSize = title.firstSize * keep,
            lineHeight = title.firstSize * keep * 0.95f,
            letterSpacing = (-0.035).em,
            color = if (title.firstDim) Color(0xFF8A8A8E) else Color.White,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Clip,
        )
        if (title.second.isNotEmpty()) {
            Text(
                text = title.second,
                fontWeight = FontWeight.Bold,
                fontSize = title.secondSize * keep,
                lineHeight = title.secondSize * keep * 0.92f,
                letterSpacing = (-0.04).em,
                color = if (title.secondDim) Color(0xFF8A8A8E) else Color.White,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Clip,
                modifier = Modifier.offset(y = (-2).dp),
            )
        }
        if (!subtitle.isNullOrBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = subtitle.uppercase(),
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
                letterSpacing = 0.06.em,
                color = Color(0xFF8A8A8E),
                maxLines = 2,
                modifier = Modifier.widthIn(max = 220.dp),
            )
        }
    }
}

@Composable
private fun LabTopScrim(scroll: ScrollState, headerHeight: Int, statusTop: Dp) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(statusTop + 64.dp)
            .graphicsLayer {
                val reach = headerHeight - (statusTop + 64.dp).toPx()
                alpha = ((scroll.value - reach) / 48.dp.toPx()).coerceIn(0f, 1f)
            }
            .background(TopScrimBrush),
    )
}

@Composable
private fun LabBackButton(onBack: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(BackSize)
            .clip(CircleShape)
            .background(LabColors.BackButton)
            .clickable(onClick = onBack),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
            contentDescription = "Back",
            tint = Color.White,
            modifier = Modifier.size(17.dp),
        )
    }
}

private fun Modifier.labDotGrid(): Modifier = drawWithCache {
    val step = 12.dp.toPx().roundToInt().coerceAtLeast(2)
    val tile = ImageBitmap(step, step)
    val paint = Paint().apply {
        color = Color.White.copy(alpha = 0.06f)
        isAntiAlias = true
    }
    androidx.compose.ui.graphics.Canvas(tile).drawCircle(
        center = Offset(step / 2f, step / 2f),
        radius = 0.9.dp.toPx(),
        paint = paint,
    )
    val brush = ShaderBrush(ImageShader(tile, TileMode.Repeated, TileMode.Repeated))
    onDrawBehind { drawRect(brush) }
}

@Composable
internal fun LabBigHubCard(
    title: String,
    status: String,
    on: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    sketch: @Composable BoxScope.() -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val dotColor by animateColorAsState(
        targetValue = if (on) LabColors.ActiveDot else LabColors.Faint,
        animationSpec = tween(300),
        label = "labBigDot",
    )
    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 128.dp)
            .mochyItemPress(interaction, pressedScale = 0.975f)
            .clip(RoundedCornerShape(26.dp))
            .background(LabColors.Card)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
    ) {
        Box(Modifier.matchParentSize()) { sketch() }
        Column(Modifier.padding(start = 24.dp, end = 24.dp, top = 20.dp, bottom = 18.dp)) {
            Row(Modifier.fillMaxWidth(0.68f), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(7.dp).clip(CircleShape).background(dotColor))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = status.uppercase(),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    color = Color(0xFF8A8A8E),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(30.dp))
            Text(
                text = title,
                fontWeight = FontWeight.Bold,
                fontSize = 30.sp,
                letterSpacing = (-0.03).em,
                color = Color.White,
            )
        }
    }
}

@Composable
internal fun LabSmallHubCard(
    title: String,
    status: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    sketch: @Composable BoxScope.() -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .mochyItemPress(interaction, pressedScale = 0.975f)
            .clip(RoundedCornerShape(20.dp))
            .background(LabColors.Card)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(Modifier.matchParentSize()) { sketch() }
        Column(
            modifier = Modifier
                .padding(horizontal = 20.dp, vertical = 14.dp)
                .fillMaxWidth(0.66f),
        ) {
            Text(
                text = title,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
                color = Color.White,
            )
            Text(
                text = status.uppercase(),
                fontFamily = FontFamily.Monospace,
                fontSize = 9.5.sp,
                color = Color(0xFF8A8A8E),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun LabCard(
    modifier: Modifier = Modifier,
    padding: Dp = 14.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(26.dp))
            .background(LabColors.Card)
            .padding(padding),
        content = content,
    )
}

@Composable
internal fun LabStage(
    modifier: Modifier = Modifier,
    height: Dp = 126.dp,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(18.dp))
            .background(LabColors.Stage)
            .border(1.dp, LabColors.StageLine, RoundedCornerShape(18.dp)),
        content = content,
    )
}

@Composable
internal fun LabPanel(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(LabColors.Row)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        content = content,
    )
}

@Composable
internal fun LabCollapsible(
    visible: Boolean,
    content: @Composable ColumnScope.() -> Unit,
) {
    AnimatedVisibility(
        visible = visible,
        enter = expandVertically(spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow)) + fadeIn(tween(220, 60)),
        exit = shrinkVertically(spring(dampingRatio = 1f, stiffness = Spring.StiffnessMedium)) + fadeOut(tween(140)),
    ) {
        Column(Modifier.fillMaxWidth(), content = content)
    }
}

@Composable
internal fun LabToggleRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    enabled: Boolean = true,
    leadingDot: Boolean = false,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(horizontal = 6.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leadingDot) {
            val dot by animateColorAsState(
                targetValue = if (checked) LabColors.ActiveDot else LabColors.Faint,
                animationSpec = tween(220),
                label = "labRowDot",
            )
            Box(Modifier.size(10.dp).clip(CircleShape).background(dot))
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                color = if (enabled) LabColors.Primary else LabColors.Faint,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    fontSize = 12.sp,
                    lineHeight = 15.sp,
                    color = if (enabled) LabColors.Secondary else LabColors.Faint,
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        MochiSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
            onTrackColor = Color(0xFF8BE07A).copy(alpha = 0.72f),
        )
    }
}

@Composable
internal fun LabSlider(
    label: String,
    valueText: String,
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    steps: Int = 0,
) {
    Column(modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = label,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                color = if (enabled) LabColors.Primary else LabColors.Faint,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = valueText,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.5.sp,
                color = if (enabled) LabColors.Primary else LabColors.Faint,
            )
        }
        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            valueRange = valueRange,
            steps = steps,
            enabled = enabled,
            colors = SliderDefaults.colors(
                thumbColor = Color.White,
                activeTrackColor = Color.White,
                inactiveTrackColor = Color.White.copy(alpha = 0.16f),
            ),
        )
    }
}

@Composable
internal fun LabSectionLabel(
    text: String,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text.uppercase(),
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp,
            letterSpacing = 1.4.sp,
            color = LabColors.Secondary,
            modifier = Modifier.weight(1f),
        )
        actions()
    }
}

@Composable
internal fun LabChips(
    chips: List<LabChipItem>,
    selectedKey: String?,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        chips.forEach { chip ->
            key(chip.key) {
                val selected = chip.key == selectedKey
                val bg by animateColorAsState(if (selected) Color.White else LabColors.Chip, tween(180), label = "chipBg")
                val fg by animateColorAsState(if (selected) Color.Black else Color.White, tween(180), label = "chipFg")
                Row(
                    modifier = Modifier
                        .height(38.dp)
                        .clip(RoundedCornerShape(19.dp))
                        .background(bg)
                        .clickable { onSelect(chip.key) }
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (chip.dot != null) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(chip.dot))
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(
                        text = chip.label,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.5.sp,
                        color = fg,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
internal fun LabSegmented(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 46.dp,
) {
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(height / 2))
            .background(LabColors.Row)
            .border(1.dp, LabColors.StageLine, RoundedCornerShape(height / 2))
            .padding(4.dp),
    ) {
        val count = options.size.coerceAtLeast(1)
        val segWidth = maxWidth / count
        val offsetX by animateDpAsState(
            targetValue = segWidth * selectedIndex.coerceIn(0, count - 1),
            animationSpec = spring(dampingRatio = 0.82f, stiffness = 420f),
            label = "labSegPill",
        )
        Box(
            modifier = Modifier
                .offset(x = offsetX)
                .width(segWidth)
                .fillMaxHeight()
                .clip(RoundedCornerShape(height / 2))
                .background(Color.White),
        )
        Row(Modifier.fillMaxSize()) {
            options.forEachIndexed { idx, label ->
                val selected = idx == selectedIndex
                val textColor by animateColorAsState(
                    targetValue = if (selected) Color.Black else LabColors.Secondary,
                    animationSpec = tween(180),
                    label = "labSegText",
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(height / 2))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { onSelect(idx) },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                        color = textColor,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

// =================================================================================================
// MOCHI AUDIO LAB CANVAS SKETCHES
// =================================================================================================

@Composable
internal fun BoxScope.EqualizerSketch(eqEnabled: Boolean, bandsMb: List<Int>) {
    val low by animateFloatAsState(
        targetValue = if (eqEnabled) ((bandsMb.getOrNull(0) ?: 0) + (bandsMb.getOrNull(1) ?: 0)) / 200f else 0f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 140f),
        label = "eqLow",
    )
    val mid by animateFloatAsState(
        targetValue = if (eqEnabled) (bandsMb.getOrNull(2) ?: 0) / 100f else 0f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 140f),
        label = "eqMid",
    )
    val high by animateFloatAsState(
        targetValue = if (eqEnabled) ((bandsMb.getOrNull(3) ?: 0) + (bandsMb.getOrNull(4) ?: 0)) / 200f else 0f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 140f),
        label = "eqHigh",
    )
    val density = LocalDensity.current
    val panelStroke = remember(density) { Stroke(with(density) { 3.5.dp.toPx() }) }
    val knobStroke = remember(density) { Stroke(with(density) { 4.dp.toPx() }) }
    Canvas(Modifier.fillMaxSize()) {
        val panel = size.height * 1.05f
        val origin = Offset(size.width - panel * 0.78f, size.height * 0.05f)
        rotate(-14f, Offset(origin.x + panel / 2f, origin.y + panel / 2f)) {
            drawRoundRect(LabColors.Sketch, origin, Size(panel, panel), CornerRadius(panel * 0.2f), style = panelStroke)
            val top = origin.y + panel * 0.16f
            val bottom = origin.y + panel * 0.84f
            val midY = (top + bottom) / 2f
            val halfSpan = (bottom - top) / 2f
            val lineW = 4.dp.toPx()
            val knobR = 11.dp.toPx()
            val knobColor = if (eqEnabled) Color(0xFFB5B5BD) else LabColors.Sketch
            val gains = listOf(low, mid, high)
            for (i in 0..2) {
                val x = origin.x + panel * (0.25f + i * 0.22f)
                drawLine(LabColors.Sketch, Offset(x, top), Offset(x, bottom), lineW, StrokeCap.Round)
                val y = midY - (gains[i].coerceIn(-12f, 12f) / 12f) * halfSpan * 0.78f
                drawCircle(LabColors.Card, knobR, Offset(x, y))
                drawCircle(knobColor, knobR, Offset(x, y), style = knobStroke)
            }
        }
    }
}

@Composable
internal fun BoxScope.FxSketch(active: Boolean) {
    val measurer = rememberTextMeasurer()
    val glow by animateFloatAsState(if (active) 1f else 0f, tween(500), label = "fxGlow")
    val transition = rememberInfiniteTransition(label = "fxSweep")
    val sweep by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2800, easing = LinearEasing), RepeatMode.Restart),
        label = "fxSweepPos",
    )
    Box(
        Modifier
            .fillMaxSize()
            .drawWithCache {
                val style = TextStyle(
                    fontWeight = FontWeight.Light,
                    fontStyle = FontStyle.Italic,
                    fontSize = (size.height / density * 1.05f).sp,
                    drawStyle = Stroke(width = 1.6.dp.toPx()),
                )
                val layout = measurer.measure("FX", style)
                val topLeft = Offset(
                    size.width - layout.size.width * 0.86f,
                    (size.height - layout.size.height) / 2f + size.height * 0.08f,
                )
                val halfBand = 60.dp.toPx()
                onDrawBehind {
                    drawText(layout, color = LabColors.Sketch, topLeft = topLeft)
                    if (glow > 0.01f) {
                        val x = topLeft.x + layout.size.width * (sweep * 1.6f - 0.3f)
                        drawText(
                            layout,
                            brush = Brush.horizontalGradient(
                                listOf(Color.Transparent, Color.White.copy(alpha = 0.85f * glow), Color.Transparent),
                                startX = x - halfBand,
                                endX = x + halfBand,
                            ),
                            topLeft = topLeft,
                        )
                    }
                }
            },
    )
}

@Composable
internal fun BoxScope.PlaybackFocusSketch(active: Boolean) {
    val alpha by animateFloatAsState(if (active) 1f else 0.4f, tween(400), label = "focusSketch")
    Canvas(
        Modifier
            .fillMaxHeight()
            .width(56.dp)
            .align(Alignment.CenterEnd)
            .padding(end = 14.dp, top = 18.dp, bottom = 18.dp),
    ) {
        val w = size.width
        val h = size.height
        val out = Path().apply { moveTo(0f, 0f); cubicTo(w * 0.5f, 0f, w * 0.5f, h, w, h) }
        val inn = Path().apply { moveTo(0f, h); cubicTo(w * 0.5f, h, w * 0.5f, 0f, w, 0f) }
        drawPath(out, LabColors.Sketch.copy(alpha = alpha), style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
        drawPath(inn, LabColors.Sketch.copy(alpha = alpha), style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
    }
}

@Composable
internal fun BoxScope.PassSketch(plugged: Boolean) {
    val alpha by animateFloatAsState(if (plugged) 1f else 0.45f, tween(400), label = "passSketch")
    val density = LocalDensity.current
    val headStroke = remember(density) { Stroke(with(density) { 1.6.dp.toPx() }) }
    val bodyStroke = remember(density) { Stroke(with(density) { 2.dp.toPx() }) }
    Canvas(
        Modifier
            .fillMaxHeight()
            .width(72.dp)
            .align(Alignment.CenterEnd)
            .padding(end = 14.dp, top = 20.dp, bottom = 20.dp),
    ) {
        val mid = size.height / 2f
        val color = if (plugged) Color.White.copy(alpha = 0.85f) else LabColors.Sketch.copy(alpha = alpha)
        val head = Size(size.width * 0.18f, size.height * 0.36f)
        drawRoundRect(color, Offset(0f, mid - head.height / 2f), head, CornerRadius(1.5.dp.toPx()), style = headStroke)
        val body = Size(size.width * 0.42f, size.height * 0.62f)
        drawRoundRect(color, Offset(head.width, mid - body.height / 2f), body, CornerRadius(4.dp.toPx()), style = bodyStroke)
        drawLine(color, Offset(head.width + body.width, mid), Offset(size.width, mid), 2.dp.toPx(), StrokeCap.Round)
    }
}

@Composable
internal fun LabAnimatedBarsStage(
    active: Boolean,
    intensity: Float,
    label: String,
    accentColor: Color = Color.White,
) {
    val transition = rememberInfiniteTransition(label = "labBars")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(2400, easing = LinearEasing), RepeatMode.Restart),
        label = "labBarsPhase",
    )
    val gain by animateFloatAsState(
        targetValue = if (active) (0.45f + intensity * 0.55f).coerceIn(0.2f, 1f) else 0.16f,
        animationSpec = tween(260),
        label = "labBarsGain",
    )
    Box(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 14.dp)) {
        Text(
            text = label.uppercase(),
            fontFamily = FontFamily.Monospace,
            fontSize = 10.sp,
            letterSpacing = 0.08.em,
            color = if (active) LabColors.Secondary else LabColors.Faint,
            modifier = Modifier.align(Alignment.TopStart),
        )
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(72.dp)
                .align(Alignment.BottomCenter),
        ) {
            val count = 20
            val slot = size.width / count
            val barW = (slot * 0.52f).coerceAtLeast(3.dp.toPx())
            for (i in 0 until count) {
                val wave = 0.5f + 0.5f * sin(phase * (1f + (i % 3) * 0.35f) + i * 0.62f)
                val h = (size.height * (0.14f + 0.86f * wave) * gain).coerceIn(barW, size.height)
                val x = i * slot + (slot - barW) / 2f
                drawRoundRect(
                    color = if (active) accentColor.copy(alpha = 0.35f + 0.65f * wave) else LabColors.Faint.copy(alpha = 0.45f),
                    topLeft = Offset(x, size.height - h),
                    size = Size(barW, h),
                    cornerRadius = CornerRadius(barW / 2f, barW / 2f),
                )
            }
        }
    }
}
