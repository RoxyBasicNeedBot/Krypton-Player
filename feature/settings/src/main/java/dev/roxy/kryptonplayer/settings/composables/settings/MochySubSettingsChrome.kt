/*
 * Shared inner settings chrome, grouped rows, sliders, and storage bar primitives
 * ported and adapted from Mochy Music v10.4.0 (commit 5812043e), GPL-3.0:
 *   https://github.com/realidkroo/Mochy-Music
 *   - ui/component/SubSettingsScaffold.kt
 *   - ui/component/SettingsGroup.kt
 *   - ui/screens/settings/SettingsRows.kt
 *   - ui/screens/gesture/CustomisationCards.kt & CustomisationPreviews.kt
 *   - ui/screens/settings/storage/StorageParts.kt
 *
 * Licensed under the GNU General Public License v3.0 (GPL-3.0).
 */
package dev.roxy.kryptonplayer.settings.composables.settings

import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.Shader
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.annotation.RequiresApi
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.lerp as lerpDp
import androidx.compose.ui.unit.sp
import dev.roxy.kryptonplayer.core.ui.R as CoreUiR
import dev.roxy.kryptonplayer.core.ui.components.HapticCue
import dev.roxy.kryptonplayer.core.ui.components.LocalMochyHaptics
import dev.roxy.kryptonplayer.core.ui.components.MochiSwitch
import dev.roxy.kryptonplayer.core.ui.components.MochyScrollBlurHeader
import dev.roxy.kryptonplayer.core.ui.components.mochyHighlightTarget
import dev.roxy.kryptonplayer.core.ui.components.mochyItemPress
import dev.roxy.kryptonplayer.core.ui.components.rememberMochyCollapseProgress
import dev.roxy.kryptonplayer.core.ui.liquidglass.layerBackdrop
import dev.roxy.kryptonplayer.core.ui.liquidglass.rememberBackdrop
import dev.roxy.kryptonplayer.core.ui.theme.JioHotstarFontFamily
import dev.roxy.kryptonplayer.feature.settings.R as SettingsR
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

internal object MochySubColors {
    val Canvas = Color(0xFF000000)
    val GroupCard = Color(0xFF1C1C1E)
    val LabCard = Color(0xFF18181A)
    val LabRow = Color(0xFF222224)
    val SubPill = Color(0xFF282830)
    val BackCircle = Color(0xFF2C2C2E)
    val IconCircle = Color(0xFFE5E5EA)
    val IconInk = Color(0xFF1C1C1E)
    val FrameFill = Color(0xFF2B2B2D)
    val Track = Color(0xFF3A3A3C)
    val Muted = Color(0xFF8E8E93)
    val Danger = Color(0xFFF07A70)
    val Green = Color(0xFF86EF7F)
    val OthersGrey = Color(0xFF6E6E73)
    val CacheOrange = Color(0xFFF5B26B)
    val DatabaseRed = Color(0xFFEE6E5E)
    val CoversYellow = Color(0xFFE9D86A)
    val AppDataBlue = Color(0xFF6878F0)
    val Ink = Color.White.copy(alpha = 0.92f)
    val Bone = Color.White.copy(alpha = 0.2f)
    val BoneDim = Color.White.copy(alpha = 0.1f)
}

internal val MochySubPageMargin = 20.dp
internal val MochyBackButtonSize = 40.dp
private val HeaderTopPadding = 16.dp
private val BackButtonCenterY = HeaderTopPadding + MochyBackButtonSize / 2
private val ExpandedTitleTop = HeaderTopPadding + MochyBackButtonSize + 12.dp
private val CollapsedTitleX = MochyBackButtonSize + 14.dp
private val ExpandedHeaderHeight = 118.dp
private const val CollapsedTitleScale = 0.62f
private const val TitleMorphMaxBlurPx = 22f
private val SearchBarHeight = 52.dp
private val OverlayEasing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
private val EmphasizedEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
private val GroupedCardShape = RoundedCornerShape(28.dp)
private val ClusterPillShape = RoundedCornerShape(22.dp)
private val SearchPillShape = RoundedCornerShape(26.dp)
private val CustomiseCardShape = RoundedCornerShape(22.dp)
private val CustomiseSliderCardShape = RoundedCornerShape(20.dp)
private val CustomisePillShape = RoundedCornerShape(14.dp)
private val PreviewFrameShape = RoundedCornerShape(topStart = 15.dp, topEnd = 15.dp)
private val FloatingPreviewFrameShape = RoundedCornerShape(15.dp)

internal val MochyCustomiseCardHeight = 187.dp
internal val MochyCustomiseTextInset = 22.dp
internal val MochyPreviewWidth = 133.dp

internal fun mochyTextStyle(
    size: Float,
    weight: FontWeight = FontWeight.Bold,
    color: Color = Color.White,
    tracking: Float = -0.35f,
) = TextStyle(
    fontFamily = JioHotstarFontFamily,
    fontWeight = weight,
    fontSize = size.sp,
    letterSpacing = tracking.sp,
    color = color,
)

internal fun mochyCardLabelStyle() = TextStyle(
    fontFamily = JioHotstarFontFamily,
    fontWeight = FontWeight.SemiBold,
    fontSize = 15.sp,
    lineHeight = 17.sp,
    letterSpacing = (-0.03).em,
    color = Color.White.copy(alpha = 0.9f),
)

internal fun mochyCardValueStyle() = TextStyle(
    fontFamily = JioHotstarFontFamily,
    fontWeight = FontWeight.Bold,
    fontSize = 32.sp,
    lineHeight = 34.sp,
    letterSpacing = (-0.045).em,
    color = Color.White,
)

internal fun mochyCaptionStyle() = TextStyle(
    fontFamily = JioHotstarFontFamily,
    fontWeight = FontWeight.Medium,
    fontSize = 10.5.sp,
    lineHeight = 14.sp,
    letterSpacing = (-0.01).em,
    color = Color.White.copy(alpha = 0.5f),
)

internal fun mochySmallLabelStyle() = TextStyle(
    fontFamily = JioHotstarFontFamily,
    fontWeight = FontWeight.Medium,
    fontSize = 9.5.sp,
    letterSpacing = (-0.01).em,
    color = Color.White.copy(alpha = 0.5f),
)

@RequiresApi(Build.VERSION_CODES.S)
private fun createDecalBlurEffect(radiusPx: Float): androidx.compose.ui.graphics.RenderEffect? {
    if (radiusPx <= 0.35f) return null
    return AndroidRenderEffect
        .createBlurEffect(radiusPx, radiusPx, Shader.TileMode.DECAL)
        .asComposeRenderEffect()
}

/**
 * Exact Mochy Music v10.4.0 circular back button (`40.dp`, `#2C2C2E`, `arrow_back_ios`).
 */
@Composable
internal fun MochyLabBackButton(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalMochyHaptics.current
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .size(MochyBackButtonSize)
            .mochyItemPress(interaction, pressedScale = 0.92f)
            .clip(CircleShape)
            .background(MochySubColors.BackCircle)
            .clickable(interactionSource = interaction, indication = null) {
                haptics.play(HapticCue.TAP)
                onBack()
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(id = CoreUiR.drawable.mochy_arrow_back_ios),
            contentDescription = "Back",
            tint = Color.White,
            modifier = Modifier.size(18.dp),
        )
    }
}

/**
 * Exact Mochy Music v10.4.0 collapsing frosted-blur sub-settings scaffold with warping search pill.
 */
@Composable
internal fun MochySubSettingsScaffold(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    searchBar: (@Composable () -> Unit)? = null,
    maxContentWidth: Dp = 640.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val activeLook = dev.roxy.kryptonplayer.core.ui.modules.LocalKryptonActiveLook.current
    val canvasColor = activeLook.backgroundColorArgb?.let { Color(it) } ?: MochySubColors.Canvas
    val scrollState = rememberScrollState()
    val backdrop = rememberBackdrop(canvasColor)
    val collapse: State<Float> = rememberMochyCollapseProgress(scrollState, enterDp = 26.dp, exitDp = 8.dp)
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val totalHeaderHeight = statusBarTop + ExpandedHeaderHeight
    val collapseProgress by collapse
    var titleHeightPx by remember { mutableIntStateOf(0) }
    var searchOverlayVisible by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val currentOnBack by rememberUpdatedState(onBack)
    val density = LocalDensity.current
    val scaffoldHaptics = LocalMochyHaptics.current
    var pageWidthPx by remember { mutableFloatStateOf(0f) }
    val swipeOffsetX = remember { Animatable(0f) }
    var swipePastThreshold by remember { mutableStateOf(false) }

    LaunchedEffect(collapse) {
        snapshotFlow { collapse.value < 0.5f }.collect { expanded ->
            if (expanded) searchOverlayVisible = false
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(canvasColor)
            .onSizeChanged { pageWidthPx = it.width.toFloat() },
    ) {
        // Sliding page wrapper supporting interactive left-edge swipe-to-go-back with API 31+ DECAL blur
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val tx = swipeOffsetX.value.coerceAtLeast(0f)
                    val progress = if (pageWidthPx > 0f) (tx / pageWidthPx).coerceIn(0f, 1f) else 0f
                    translationX = tx
                    alpha = 1f - progress * 0.14f
                    renderEffect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && progress > 0.015f) {
                        createDecalBlurEffect(progress * 8f)
                    } else {
                        null
                    }
                }
                .drawBehind {
                    val tx = swipeOffsetX.value
                    if (tx > 0.5f && pageWidthPx > 0f) {
                        val progress = (tx / pageWidthPx).coerceIn(0f, 1f)
                        val shadowWidthPx = 24.dp.toPx()
                        drawRect(
                            brush = Brush.horizontalGradient(
                                colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.48f * progress)),
                                startX = -shadowWidthPx,
                                endX = 0f,
                            ),
                            topLeft = Offset(-shadowWidthPx, 0f),
                            size = Size(shadowWidthPx, size.height),
                        )
                        drawRect(
                            color = Color.White.copy(alpha = 0.09f * progress),
                            topLeft = Offset.Zero,
                            size = Size(1.dp.toPx(), size.height),
                        )
                    }
                },
        ) {
            // Scrollable content wrapped in sibling layerBackdrop so top bar blurs live beneath it
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .layerBackdrop(backdrop)
                    .background(canvasColor),
                contentAlignment = Alignment.TopCenter,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = maxContentWidth)
                        .verticalScroll(scrollState)
                        .padding(horizontal = MochySubPageMargin),
                ) {
                    Spacer(modifier = Modifier.height(totalHeaderHeight))
                    if (searchBar != null) {
                        Spacer(modifier = Modifier.height(SearchBarHeight + 16.dp))
                    }
                    content()
                    Spacer(
                        modifier = Modifier
                            .navigationBarsPadding()
                            .height(32.dp),
                    )
                }
            }

            // Progressive GPU frosted blur header once collapsed
            val headerBlurVisible by remember { derivedStateOf { collapse.value > 0.01f } }
            if (headerBlurVisible) {
                MochyScrollBlurHeader(
                    scrollFraction = collapseProgress,
                    backdrop = backdrop,
                    tintColor = canvasColor,
                    maxBlurRadius = if (activeLook.progressiveBlur == false) 0.dp else 24.dp,
                    animateFraction = false,
                    applyStatusBarsPadding = false,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(totalHeaderHeight)
                        .align(Alignment.TopCenter),
                ) {}
            }

            // Header chrome (centered to match maxContentWidth on tablets)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = maxContentWidth)
                    .align(Alignment.TopCenter),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(totalHeaderHeight)
                        .padding(top = statusBarTop, start = MochySubPageMargin, end = MochySubPageMargin),
                ) {
                    MochyLabBackButton(
                        onBack = onBack,
                        modifier = Modifier.padding(top = HeaderTopPadding),
                    )

                    Text(
                        text = title,
                        style = TextStyle(
                            fontFamily = JioHotstarFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 32.sp,
                            lineHeight = 36.sp,
                            letterSpacing = (-0.035).em,
                            color = Color.White,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .onSizeChanged { titleHeightPx = it.height }
                            .graphicsLayer {
                                val p = collapseProgress
                                transformOrigin = TransformOrigin(0f, 0f)
                                val s = lerpFloat(1f, CollapsedTitleScale, p)
                                scaleX = s
                                scaleY = s
                                val collapsedTop = BackButtonCenterY.toPx() - (titleHeightPx * CollapsedTitleScale) / 2f
                                translationX = lerpFloat(0f, CollapsedTitleX.toPx(), p)
                                translationY = lerpFloat(ExpandedTitleTop.toPx(), collapsedTop, p)
                                renderEffect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                    val blurPx = sin(p.coerceIn(0f, 1f) * PI.toFloat()) * TitleMorphMaxBlurPx
                                    createDecalBlurEffect(blurPx)
                                } else {
                                    null
                                }
                            },
                    )
                }

                if (searchBar != null) {
                    val haptics = LocalMochyHaptics.current
                    val iconTappable by remember { derivedStateOf { collapse.value > 0.6f } }
                    val expandedBarY = totalHeaderHeight
                    val collapsedBarY = statusBarTop + HeaderTopPadding

                    Box(
                        modifier = Modifier
                            .layout { measurable, constraints ->
                                val pageWidth = constraints.maxWidth.toDp()
                                val expandedBarWidth = (pageWidth - MochySubPageMargin * 2).coerceAtLeast(MochyBackButtonSize)
                                val collapsedBarX = (pageWidth - MochySubPageMargin - MochyBackButtonSize).coerceAtLeast(0.dp)
                                val p = collapse.value
                                val w = lerpDp(expandedBarWidth, MochyBackButtonSize, p).roundToPx().coerceAtLeast(0)
                                val h = lerpDp(SearchBarHeight, MochyBackButtonSize, p).roundToPx().coerceAtLeast(0)
                                val placeable = measurable.measure(Constraints.fixed(w, h))
                                layout(w, h) {
                                    placeable.place(
                                        lerpDp(MochySubPageMargin, collapsedBarX, p).roundToPx(),
                                        lerpDp(expandedBarY, collapsedBarY, p).roundToPx(),
                                    )
                                }
                            }
                            .graphicsLayer {
                                shape = CircleShape
                                clip = true
                            }
                            .background(if (iconTappable) MochySubColors.BackCircle else MochySubColors.GroupCard),
                    ) {
                        if (!iconTappable && !searchOverlayVisible) {
                            Box(
                                modifier = Modifier
                                    .layout { measurable, constraints ->
                                        val expandedPx = if (constraints.maxWidth > 0) {
                                            val p = collapse.value
                                            val backPx = MochyBackButtonSize.roundToPx()
                                            if (p < 0.95f) {
                                                ((constraints.maxWidth - backPx * p) / (1f - p)).toInt()
                                                    .coerceAtLeast(constraints.maxWidth)
                                            } else {
                                                constraints.maxWidth
                                            }
                                        } else {
                                            constraints.maxWidth
                                        }
                                        val placeable = measurable.measure(
                                            Constraints.fixed(expandedPx, SearchBarHeight.roundToPx()),
                                        )
                                        layout(constraints.maxWidth, constraints.maxHeight) {
                                            placeable.place(0, (constraints.maxHeight - placeable.height) / 2)
                                        }
                                    }
                                    .graphicsLayer { alpha = (1f - collapse.value / 0.6f).coerceIn(0f, 1f) },
                            ) {
                                searchBar()
                            }
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer { alpha = ((collapse.value - 0.45f) / 0.55f).coerceIn(0f, 1f) }
                                .clip(CircleShape)
                                .then(
                                    if (iconTappable) {
                                        Modifier.clickable {
                                            haptics.play(HapticCue.TAP)
                                            searchOverlayVisible = !searchOverlayVisible
                                        }
                                    } else {
                                        Modifier
                                    },
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painter = painterResource(
                                    id = if (searchOverlayVisible) {
                                        SettingsR.drawable.mochy10_close
                                    } else {
                                        SettingsR.drawable.mochy10_search_outline
                                    },
                                ),
                                contentDescription = if (searchOverlayVisible) "Hide search" else "Search",
                                tint = Color.White,
                                modifier = Modifier.size(if (searchOverlayVisible) 18.dp else 16.dp),
                            )
                        }
                    }

                    BackHandler(enabled = searchOverlayVisible) { searchOverlayVisible = false }

                    AnimatedVisibility(
                        visible = searchOverlayVisible,
                        enter = fadeIn(tween(240, easing = OverlayEasing)) +
                            slideInVertically(tween(240, easing = OverlayEasing)) { -it / 2 },
                        exit = fadeOut(tween(180)) + slideOutVertically(tween(180)) { -it / 2 },
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(
                                top = statusBarTop + HeaderTopPadding + MochyBackButtonSize + 10.dp,
                                start = MochySubPageMargin,
                                end = MochySubPageMargin,
                            ),
                    ) {
                        searchBar()
                    }
                }
            }
        }

        // Subtle left-edge swipe-to-go-back zone (<= 28.dp) below the back button;
        // does not add systemGestureExclusion so Android predictive back remains intact.
        if (!searchOverlayVisible) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(top = statusBarTop + HeaderTopPadding + MochyBackButtonSize)
                    .width(28.dp)
                    .fillMaxHeight()
                    .pointerInput(Unit) {
                        detectHorizontalDragGestures(
                            onDragStart = { swipePastThreshold = false },
                            onDragCancel = {
                                swipePastThreshold = false
                                scope.launch {
                                    swipeOffsetX.animateTo(
                                        targetValue = 0f,
                                        animationSpec = spring(dampingRatio = 0.84f, stiffness = 420f),
                                    )
                                }
                            },
                            onDragEnd = {
                                val minThresholdPx = with(density) { 88.dp.toPx() }
                                val threshold = (pageWidthPx * 0.28f).coerceAtLeast(minThresholdPx)
                                val shouldDismiss = pageWidthPx > 0f && swipeOffsetX.value >= threshold
                                swipePastThreshold = false
                                if (shouldDismiss) {
                                    scaffoldHaptics.play(HapticCue.TAP)
                                    scope.launch {
                                        swipeOffsetX.animateTo(
                                            targetValue = pageWidthPx,
                                            animationSpec = tween(durationMillis = 170, easing = OverlayEasing),
                                        )
                                        currentOnBack()
                                    }
                                } else {
                                    scope.launch {
                                        swipeOffsetX.animateTo(
                                            targetValue = 0f,
                                            animationSpec = spring(dampingRatio = 0.84f, stiffness = 420f),
                                        )
                                    }
                                }
                            },
                        ) { change, dragAmount ->
                            val next = (swipeOffsetX.value + dragAmount).coerceAtLeast(0f)
                            if (next > 0f || swipeOffsetX.value > 0f) {
                                change.consume()
                                val minThresholdPx = with(density) { 88.dp.toPx() }
                                val threshold = (pageWidthPx * 0.28f).coerceAtLeast(minThresholdPx)
                                val crossed = next >= threshold
                                if (crossed && !swipePastThreshold) {
                                    swipePastThreshold = true
                                    scaffoldHaptics.play(HapticCue.TICK)
                                } else if (!crossed && swipePastThreshold) {
                                    swipePastThreshold = false
                                }
                                scope.launch { swipeOffsetX.snapTo(next) }
                            }
                        }
                    },
            )
        }
    }
}

/**
 * Exact Mochy Music v10.4.0 `SubSettingsSearchBar` (`52.dp` `#1C1C1E` pill).
 */
@Composable
internal fun MochySubSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String = "Search settings...",
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(SearchBarHeight)
            .clip(SearchPillShape)
            .background(MochySubColors.GroupCard)
            .padding(horizontal = 20.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = TextStyle(
                    fontFamily = JioHotstarFontFamily,
                    fontSize = 16.sp,
                    color = Color.White,
                    fontWeight = FontWeight.Normal,
                ),
                cursorBrush = SolidColor(Color.White),
                modifier = Modifier.weight(1f),
                decorationBox = { innerTextField ->
                    if (query.isEmpty()) {
                        Text(
                            text = placeholder,
                            fontFamily = JioHotstarFontFamily,
                            fontSize = 16.sp,
                            color = Color.White.copy(alpha = 0.5f),
                        )
                    }
                    innerTextField()
                },
            )

            if (query.isNotEmpty()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .clickable { onQueryChange("") },
                ) {
                    Icon(
                        painter = painterResource(id = SettingsR.drawable.mochy10_close),
                        contentDescription = "Clear search",
                        tint = Color.White.copy(alpha = 0.7f),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

/**
 * Row model for [MochySettingsGroup] (`SettingsGroup.kt` + `SettingsRows.kt`).
 */
internal data class MochySettingEntry(
    val key: String,
    val title: String,
    val description: String? = null,
    @DrawableRes val iconRes: Int,
    val keywords: String = "",
    val enabled: Boolean = true,
    val isVisible: Boolean? = null,
    val isSubOption: Boolean = false,
    val danger: Boolean = false,
    val highlightKey: String? = null,
    val trailingContent: (@Composable () -> Unit)? = null,
    val onClick: (() -> Unit)? = null,
)

internal fun List<MochySettingEntry>.matchingQuery(query: String): List<MochySettingEntry> {
    if (query.isBlank()) return this
    val terms = query.trim().lowercase().split(' ').filter { it.isNotBlank() }
    if (terms.isEmpty()) return this
    return filter { entry ->
        val haystack = "${entry.key} ${entry.title} ${entry.description.orEmpty()} ${entry.keywords}".lowercase()
        terms.all { it in haystack }
    }
}

internal fun mochySwitchEntry(
    key: String,
    title: String,
    @DrawableRes iconRes: Int,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    description: String? = null,
    keywords: String = "",
    subOptionOf: Boolean? = null,
    visible: Boolean? = null,
    highlightKey: String? = null,
): MochySettingEntry = MochySettingEntry(
    key = key,
    title = title,
    description = description,
    iconRes = iconRes,
    keywords = keywords,
    enabled = subOptionOf != false,
    isVisible = if (subOptionOf == null) visible else visible != false && subOptionOf,
    isSubOption = subOptionOf != null,
    highlightKey = highlightKey,
    onClick = { onCheckedChange(!checked) },
    trailingContent = {
        MochiSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = subOptionOf != false,
        )
    },
)

internal fun mochyLinkEntry(
    key: String,
    title: String,
    @DrawableRes iconRes: Int,
    value: String? = null,
    keywords: String = "",
    danger: Boolean = false,
    enabled: Boolean = true,
    isSubOption: Boolean = false,
    visible: Boolean? = null,
    highlightKey: String? = null,
    onClick: () -> Unit,
): MochySettingEntry = MochySettingEntry(
    key = key,
    title = title,
    description = value,
    iconRes = iconRes,
    keywords = keywords,
    danger = danger,
    enabled = enabled,
    isSubOption = isSubOption,
    isVisible = visible,
    highlightKey = highlightKey,
    onClick = onClick,
    trailingContent = {
        Icon(
            painter = painterResource(id = SettingsR.drawable.mochy10_navigate_next),
            contentDescription = null,
            tint = if (danger) MochySubColors.Danger.copy(alpha = 0.7f) else Color.White.copy(alpha = 0.5f),
            modifier = Modifier.size(20.dp),
        )
    },
)

private class MochyItemCluster(
    val parent: MochySettingEntry,
    val subs: MutableList<MochySettingEntry> = mutableListOf(),
)

/**
 * Exact Mochy Music v10.4.0 `SettingsSection` + `SettingsGroup(Grouped)`:
 * `#1C1C1E` `28.dp` card with `32.dp` `#E5E5EA` icon circles & `#1C1C1E` `16.dp` tinted icons.
 */
@Composable
internal fun MochySettingsSection(
    title: String?,
    items: List<MochySettingEntry>,
    modifier: Modifier = Modifier,
) {
    if (items.isEmpty()) return
    val clusters = remember(items) {
        val out = ArrayList<MochyItemCluster>(items.size)
        items.forEach { item ->
            if (item.isSubOption && out.isNotEmpty()) {
                out.last().subs += item
            } else {
                out += MochyItemCluster(item)
            }
        }
        out
    }

    Column(modifier = modifier.fillMaxWidth()) {
        if (title != null) {
            Text(
                text = title,
                fontFamily = JioHotstarFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                color = Color.White,
                modifier = Modifier.padding(start = 4.dp, bottom = 10.dp),
            )
        }
        val look = dev.roxy.kryptonplayer.core.ui.modules.LocalKryptonActiveLook.current
        val groupColor = look.surfaceColorArgb?.let { Color(it) } ?: MochySubColors.GroupCard
        val groupShape = look.cardCornerDp?.let { RoundedCornerShape(it.dp) } ?: GroupedCardShape
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = groupShape,
            colors = CardDefaults.cardColors(containerColor = groupColor),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        ) {
            Column(modifier = Modifier.padding(vertical = 6.dp)) {
                clusters.forEach { cluster ->
                    MochyVisibleRow(cluster.parent.isVisible) {
                        if (cluster.subs.isEmpty()) {
                            MochyGroupedItemRow(cluster.parent)
                        } else {
                            val hasSubs = cluster.subs.any { it.isVisible != false }
                            val pillProgress by animateFloatAsState(
                                targetValue = if (hasSubs) 1f else 0f,
                                animationSpec = tween(300),
                                label = "mochy_cluster_pill",
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(
                                        horizontal = 6.dp * pillProgress,
                                        vertical = 3.dp * pillProgress,
                                    )
                                    .clip(ClusterPillShape)
                                    .drawBehind {
                                        if (pillProgress > 0.002f) {
                                            drawRect(MochySubColors.SubPill.copy(alpha = pillProgress))
                                        }
                                    },
                            ) {
                                Column {
                                    MochyGroupedItemRow(cluster.parent)
                                    cluster.subs.forEach { sub ->
                                        MochyVisibleRow(sub.isVisible) {
                                            MochyGroupedItemRow(sub)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(18.dp))
    }
}

@Composable
private fun MochyVisibleRow(
    visible: Boolean?,
    content: @Composable () -> Unit,
) {
    if (visible == null) {
        content()
    } else {
        AnimatedVisibility(
            visible = visible,
            enter = expandVertically(tween(260)) + fadeIn(tween(260)),
            exit = shrinkVertically(tween(260)) + fadeOut(tween(260)),
        ) {
            content()
        }
    }
}

@Composable
private fun MochyGroupedItemRow(entry: MochySettingEntry) {
    val haptics = LocalMochyHaptics.current
    val highlightMod = entry.highlightKey?.let {
        Modifier.mochyHighlightTarget(it, cornerRadius = 18.dp)
    } ?: Modifier

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(highlightMod)
            .clickable(enabled = entry.enabled && entry.onClick != null) {
                haptics.play(HapticCue.TAP)
                entry.onClick?.invoke()
            }
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(
                    if (entry.danger) {
                        MochySubColors.Danger.copy(alpha = 0.16f)
                    } else {
                        MochySubColors.IconCircle
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(id = entry.iconRes),
                contentDescription = null,
                tint = when {
                    entry.danger -> MochySubColors.Danger
                    !entry.enabled -> MochySubColors.IconInk.copy(alpha = 0.38f)
                    else -> MochySubColors.IconInk
                },
                modifier = Modifier.size(16.dp),
            )
        }

        Spacer(modifier = Modifier.width(16.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = entry.title,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontFamily = JioHotstarFontFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 15.sp,
                ),
                color = when {
                    entry.danger -> MochySubColors.Danger
                    !entry.enabled -> Color.White.copy(alpha = 0.38f)
                    else -> Color.White.copy(alpha = 0.92f)
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!entry.description.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(1.dp))
                Text(
                    text = entry.description,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontFamily = JioHotstarFontFamily,
                        fontSize = 12.sp,
                    ),
                    color = if (!entry.enabled) {
                        MochySubColors.Muted.copy(alpha = 0.4f)
                    } else {
                        MochySubColors.Muted
                    },
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        entry.trailingContent?.let { trailing ->
            Spacer(modifier = Modifier.width(10.dp))
            trailing()
        }
    }
}

/**
 * Exact Mochy Music v10.4.0 `CustomisationCards.CardTitle` with subtle reset icon (`mochy10_refresh`).
 */
@Composable
internal fun MochyCustomiseCardTitle(
    title: String,
    canReset: Boolean = false,
    onReset: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    Row(
        modifier = modifier.padding(start = MochyCustomiseTextInset, top = MochyCustomiseTextInset),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = mochyCardLabelStyle(),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (onReset != null) {
            Icon(
                painter = painterResource(id = SettingsR.drawable.mochy10_refresh),
                contentDescription = "Reset",
                tint = Color.White.copy(alpha = if (canReset) 0.8f else 0.25f),
                modifier = Modifier
                    .offset(x = 2.dp, y = (-1).dp)
                    .size(32.dp)
                    .clip(CircleShape)
                    .clickable(enabled = canReset) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onReset()
                    }
                    .padding(7.dp),
            )
        }
    }
}

/**
 * Exact Mochy Music v10.4.0 `CustomiseSliderCard` with slim rounded white `BareSlider`.
 */
@Composable
internal fun MochyBareSliderCard(
    title: String,
    startLabel: String,
    endLabel: String,
    fraction: Float,
    onFractionChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    valueText: String? = null,
    enabled: Boolean = true,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(CustomiseSliderCardShape)
            .background(MochySubColors.LabCard)
            .graphicsLayer { alpha = if (enabled) 1f else 0.45f }
            .padding(start = MochyCustomiseTextInset, end = MochyCustomiseTextInset, top = 16.dp, bottom = 12.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = title,
                style = TextStyle(
                    fontFamily = JioHotstarFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    letterSpacing = (-0.03).em,
                    color = Color.White,
                ),
                modifier = Modifier.weight(1f),
            )
            if (valueText != null) {
                Text(
                    text = valueText,
                    style = TextStyle(
                        fontFamily = JioHotstarFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        letterSpacing = (-0.03).em,
                        color = Color.White.copy(alpha = 0.7f),
                    ),
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        MochyBareSlider(fraction = fraction, onFractionChange = onFractionChange, enabled = enabled)
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(startLabel, style = mochySmallLabelStyle())
            Text(endLabel, style = mochySmallLabelStyle())
        }
    }
}

@Composable
private fun MochyBareSlider(
    fraction: Float,
    onFractionChange: (Float) -> Unit,
    enabled: Boolean,
) {
    var widthPx by remember { mutableFloatStateOf(1f) }
    val shown = fraction.coerceIn(0f, 1f)
    val currentShown by rememberUpdatedState(shown)
    val currentOnChange by rememberUpdatedState(onFractionChange)
    var dragX by remember { mutableFloatStateOf(0f) }

    val dragState = rememberDraggableState { delta ->
        dragX += delta
        currentOnChange((dragX / widthPx).coerceIn(0f, 1f))
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(22.dp)
            .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(enabled) {
                if (enabled) detectTapGestures { offset -> currentOnChange((offset.x / widthPx).coerceIn(0f, 1f)) }
            }
            .draggable(
                state = dragState,
                orientation = Orientation.Horizontal,
                enabled = enabled,
                onDragStarted = { dragX = currentShown * widthPx },
            )
            .drawBehind {
                val y = size.height / 2f
                val stroke = 3.dp.toPx()
                val start = stroke / 2f
                val end = size.width - stroke / 2f
                drawLine(Color.White.copy(alpha = 0.2f), Offset(start, y), Offset(end, y), stroke, StrokeCap.Round)
                drawLine(Color.White, Offset(start, y), Offset(start + (end - start) * shown, y), stroke, StrokeCap.Round)
            },
    )
}

/**
 * Exact Mochy Music v10.4.0 phone mockup frame peeking up from a style card's bottom-right.
 */
@Composable
internal fun MochyCustomisePreviewFrame(
    modifier: Modifier = Modifier,
    width: Dp = MochyPreviewWidth,
    top: Dp = 23.dp,
    floating: Boolean = false,
    backgroundColor: Color = MochySubColors.FrameFill,
    content: @Composable BoxScope.() -> Unit,
) {
    val sinkingFoot = remember {
        Modifier.drawWithCache {
            val fadeTop = size.height * 0.72f
            val brush = Brush.verticalGradient(
                0f to Color.Transparent,
                1f to MochySubColors.LabCard,
                startY = fadeTop,
                endY = size.height,
            )
            onDrawWithContent {
                drawContent()
                drawRect(brush, topLeft = Offset(0f, fadeTop))
            }
        }
    }

    Box(
        modifier = modifier
            .padding(top = top, end = 18.dp, bottom = if (floating) 18.dp else 0.dp)
            .width(width)
            .fillMaxHeight()
            .clip(if (floating) FloatingPreviewFrameShape else PreviewFrameShape)
            .background(backgroundColor)
            .then(if (floating) Modifier else sinkingFoot),
        content = content,
    )
}

/**
 * Exact Mochy Music v10.4.0 `PillSwitchRow` inside EffectCards.
 */
@Composable
internal fun MochyCustomisePillSwitch(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(CustomisePillShape)
            .background(MochySubColors.LabRow)
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
    ) {
        Text(
            text = title,
            style = TextStyle(
                fontFamily = JioHotstarFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 11.sp,
                letterSpacing = (-0.02).em,
                color = Color.White,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Box(modifier = Modifier.scale(0.72f)) {
            MochiSwitch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled)
        }
    }
}

/**
 * Exact Mochy Music v10.4.0 `MiniSegmented` control for compact preset switching inside cards.
 */
@Composable
internal fun MochyCustomiseSegmented(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Color.Black.copy(alpha = 0.42f))
            .padding(2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        options.forEachIndexed { index, label ->
            val selected = index == selectedIndex
            val bg by animateColorAsState(
                targetValue = if (selected) Color.White else Color.Transparent,
                animationSpec = tween(180),
                label = "mochy_mini_seg_bg",
            )
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .height(26.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(bg)
                    .clickable(enabled = enabled) {
                        if (!selected) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelect(index)
                        }
                    },
            ) {
                Text(
                    text = label,
                    style = TextStyle(
                        fontFamily = JioHotstarFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 10.5.sp,
                        color = if (selected) Color.Black else Color.White.copy(alpha = 0.72f),
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * Exact Mochy Music v10.4.0 `StorageCardColumn` (`#1C1C1E`, `24.dp` corner radius).
 */
@Composable
internal fun MochyStorageCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(MochySubColors.GroupCard)
            .padding(horizontal = 20.dp, vertical = 18.dp),
        content = content,
    )
}

internal class MochyBarPart(val color: Color, val bytes: Long)

/**
 * Exact Mochy Music v10.4.0 animated segmented `UsageBar` (`10.dp` pill, `3.dp` min sliver).
 */
@Composable
internal fun MochyUsageBar(
    parts: List<MochyBarPart>,
    total: Long,
    modifier: Modifier = Modifier,
) {
    val grow = remember { Animatable(0f) }
    val ready = total > 0L
    LaunchedEffect(ready) {
        if (ready) grow.animateTo(1f, tween(950, easing = EmphasizedEasing))
    }
    val fractions = parts.map { part ->
        animateFloatAsState(
            targetValue = if (total > 0L) (part.bytes.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f,
            animationSpec = spring(dampingRatio = 0.9f, stiffness = 120f),
            label = "mochy_usage_bar_part",
        )
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(10.dp)
            .clip(CircleShape)
            .background(MochySubColors.Track)
            .drawBehind {
                val minSliver = 3.dp.toPx()
                var x = 0f
                parts.forEachIndexed { i, part ->
                    if (part.bytes <= 0L) return@forEachIndexed
                    val width = (fractions[i].value * size.width).coerceAtLeast(minSliver) * grow.value
                    drawRect(
                        color = part.color,
                        topLeft = Offset(x, 0f),
                        size = Size(width.coerceAtMost((size.width - x).coerceAtLeast(0f)), size.height),
                    )
                    x += width
                }
            },
    )
}

@Composable
internal fun MochyLegendSwatch(color: Color, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(20.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(color),
    )
}

@Composable
internal fun MochyLegendRow(color: Color, label: String, sizeLabel: String?) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
    ) {
        MochyLegendSwatch(color)
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = label,
            style = mochyTextStyle(16f, FontWeight.SemiBold),
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (sizeLabel != null) {
            AnimatedContent(
                targetState = sizeLabel,
                transitionSpec = {
                    (slideInVertically { it / 2 } + fadeIn()).togetherWith(slideOutVertically { -it / 2 } + fadeOut())
                },
                label = "mochy_legend_size",
            ) { shown ->
                Text(
                    text = shown,
                    style = mochyTextStyle(12f, FontWeight.Medium, MochySubColors.Muted, 0f),
                )
            }
        }
    }
}

/**
 * Exact Mochy Music v10.4.0 tactile `32.dp` `StepSlider` pill with white fill, thumb grip bar,
 * stop dots on the empty track, drag swell, and haptic step ticks.
 */
@Composable
internal fun MochyStepSlider(
    stepCount: Int,
    selectedIndex: Int,
    onIndexChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val sliderHeight = 32.dp
    val haptic = LocalHapticFeedback.current
    val last = (stepCount - 1).coerceAtLeast(1).toFloat()
    val clamped = selectedIndex.coerceIn(0, (stepCount - 1).coerceAtLeast(0))
    var dragFraction by remember { mutableFloatStateOf(-1f) }
    val settled by animateFloatAsState(
        targetValue = clamped / last,
        animationSpec = spring(dampingRatio = 0.8f, stiffness = 420f),
        label = "mochy_step_slider_fill",
    )
    val held by animateFloatAsState(
        targetValue = if (dragFraction >= 0f) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 600f),
        label = "mochy_step_slider_held",
    )
    val currentIndex by rememberUpdatedState(clamped)
    val currentOnChange by rememberUpdatedState(onIndexChange)
    val pillPx = with(LocalDensity.current) { sliderHeight.toPx() }

    fun fractionAt(x: Float, width: Int): Float {
        val span = (width - pillPx).coerceAtLeast(1f)
        return ((x - pillPx / 2f) / span).coerceIn(0f, 1f)
    }

    fun pick(fraction: Float) {
        val i = (fraction * last).roundToInt().coerceIn(0, stepCount - 1)
        if (i != currentIndex) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            currentOnChange(i)
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(sliderHeight + 8.dp)
            .pointerInput(stepCount) {
                detectTapGestures { pick(fractionAt(it.x, size.width)) }
            }
            .pointerInput(stepCount) {
                detectHorizontalDragGestures(
                    onDragStart = { dragFraction = fractionAt(it.x, size.width) },
                    onDragEnd = { dragFraction = -1f },
                    onDragCancel = { dragFraction = -1f },
                ) { change, _ ->
                    dragFraction = fractionAt(change.position.x, size.width)
                    pick(dragFraction)
                }
            }
            .drawBehind {
                val h = pillPx + 6.dp.toPx() * held
                val top = (size.height - h) / 2f
                val cy = size.height / 2f
                val round = CornerRadius(h / 2f)
                val fraction = if (dragFraction >= 0f) dragFraction else settled
                val fill = pillPx + fraction * (size.width - pillPx).coerceAtLeast(0f)
                val gripX = fill - pillPx / 2f
                drawRoundRect(MochySubColors.Track, Offset(0f, top), Size(size.width, h), round)
                drawRoundRect(Color.White, Offset(0f, top), Size(fill.coerceAtMost(size.width), h), round)
                for (i in 0 until stepCount) {
                    val x = pillPx / 2f + i / last * (size.width - pillPx).coerceAtLeast(0f)
                    if (x > gripX + pillPx * 0.5f) {
                        drawCircle(Color.White.copy(alpha = 0.35f), radius = 2.dp.toPx(), center = Offset(x, cy))
                    }
                }
                val gripW = 3.dp.toPx()
                val gripH = h * 0.42f
                drawRoundRect(
                    color = MochySubColors.GroupCard.copy(alpha = 0.6f),
                    topLeft = Offset(gripX - gripW / 2f, cy - gripH / 2f),
                    size = Size(gripW, gripH),
                    cornerRadius = CornerRadius(gripW / 2f),
                )
            },
    )
}

/**
 * Exact Mochy Music v10.4.0 full-width `50.dp` pill button (`danger = true` uses `#F07A70`).
 */
@Composable
internal fun MochyStorageActionButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    detail: String? = null,
    danger: Boolean = false,
    enabled: Boolean = true,
) {
    val interaction = remember { MutableInteractionSource() }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .mochyItemPress(interaction, pressedScale = 0.97f)
            .fillMaxWidth()
            .heightIn(min = 50.dp)
            .graphicsLayer { alpha = if (enabled) 1f else 0.45f }
            .clip(CircleShape)
            .background(MochySubColors.GroupCard)
            .clickable(interactionSource = interaction, indication = null, enabled = enabled, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 10.dp),
    ) {
        Text(
            text = label,
            style = mochyTextStyle(
                15f,
                FontWeight.SemiBold,
                if (danger) MochySubColors.Danger else Color.White,
                -0.3f,
            ),
            textAlign = TextAlign.Center,
        )
        if (!detail.isNullOrBlank()) {
            Text(
                text = detail,
                style = mochyTextStyle(11f, FontWeight.Medium, MochySubColors.Muted, 0f),
                textAlign = TextAlign.Center,
            )
        }
    }
}

/**
 * Exact Mochy Music v10.4.0 decimal byte formatting (powers of 1000, `<0.1%` safe).
 */
internal fun formatMochyBytes(bytes: Long): String {
    val units = listOf("B", "KB", "MB", "GB", "TB")
    var value = bytes.coerceAtLeast(0L).toDouble()
    var unit = 0
    while (value >= 1000.0 && unit < units.lastIndex) {
        value /= 1000.0
        unit++
    }
    val num = if (value >= 10.0 || unit == 0) value.roundToInt().toString() else String.format("%.1f", value)
    return "$num ${units[unit]}"
}

private fun lerpFloat(start: Float, stop: Float, fraction: Float): Float =
    start + (stop - start) * fraction

internal fun formatMochyPercent(part: Long, total: Long): String {
    if (total <= 0L) return "0%"
    val p = part * 100.0 / total
    return when {
        p <= 0.0 -> "0%"
        p < 0.1 -> "<0.1%"
        p < 10.0 -> String.format("%.1f%%", p)
        else -> "${p.roundToInt()}%"
    }
}
