/*
 * Floating navigation dock physics & tab crossfade calibrated against Mochy Music v10.4.0 (5812043e), GPL-3.0
 * (ui/component/AppNavigation.kt & ui/utils/MochyMotion.kt).
 */
package dev.roxy.kryptonplayer.core.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.colorControls
import com.kyant.backdrop.effects.vibrancy
import dev.roxy.kryptonplayer.core.ui.R
import dev.roxy.kryptonplayer.core.ui.liquidglass.PlatformBackdrop
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/** Mochy-matched Floating Navigation Bar Geometry */
internal val MochyNavBarHeight = 64.dp
internal val MochyNavBarShape = RoundedCornerShape(50)
private val NavHighlightInset = 8.dp
private val NavHighlightGap = 4.dp
private val NavRowPadding = NavHighlightInset - NavHighlightGap / 2

/** Asymmetric Spring Highlight Physics (stretches toward destination before settling) */
private val NavHighlightLead = spring<Float>(dampingRatio = 0.82f, stiffness = 700f)
private val NavHighlightTrail = spring<Float>(dampingRatio = 0.82f, stiffness = 320f)
private val PillRise = spring<Float>(dampingRatio = 0.72f, stiffness = 900f)
private val PillSettle = spring<Float>(dampingRatio = 0.75f, stiffness = 500f)
private const val TapSettleMs = 260L

/** Cold obsidian chrome surface tokens (#101114 matte frosted obsidian, faint cool outline, quiet pill) */
private val ChromeBaseColor = Color(0xFF101114)
private const val FrostTintAlpha = 0.84f
private const val FallbackTintAlpha = 0.94f
private const val ChromeOutlineWidthPx = 1.5f
private val ChromeOutlineColor = Color(0xFF2C2F3A).copy(alpha = 0.55f)
private val ChromeOutlineStroke = Stroke(ChromeOutlineWidthPx)
private val ChromeHighlightColor = Color.White.copy(alpha = 0.11f)
private val ChromeShadow = Shadow(
    radius = 8.dp,
    color = Color.Black.copy(alpha = 0.24f),
    spread = 1.dp,
)
private const val UnlitIconAlpha = 0.70f
private const val BrandUnlitIconAlpha = 0.70f
private val BrandTabScaleSpring = spring<Float>(
    dampingRatio = 0.82f,
    stiffness = 460f,
    visibilityThreshold = 0.001f,
)

/**
 * Remembers the last active dock index across screen transitions (e.g. MediaPickerScreen <-> Settings)
 * so the sliding pill glides smoothly even when another destination mounts its own dock instance.
 */
private object MochyNavTransitionState {
    var lastSettledIndex: Int = 0
}

data class MochyNavTabItem(
    val title: String,
    @DrawableRes val unlitIconRes: Int = 0,
    @DrawableRes val litIconRes: Int = 0,
    val iconSize: Dp = 22.dp,
    val unlitVector: ImageVector? = null,
    val litVector: ImageVector? = null,
)

/**
 * Floating Obsidian Frosted Chrome Navigation Bar modeled after Mochy:
 * - 4 balanced icon-only tabs: Home (0), Search (1), Explore (2), Settings (3).
 * - Smooth `#101114` matte frosted obsidian surface, faint cool hairline border, and soft ambient lift.
 * - Equal 8.dp inset borderless pill with asymmetric lead/trail springs + elastic tab pressBounce + 3D dock tilt.
 */
@Composable
fun MochyNavigationDock(
    selectedTabIndex: Int,
    onTabSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    onSearchDoubleTap: (() -> Unit)? = null,
    backdrop: PlatformBackdrop? = null,
) {
    val haptics = LocalMochyHaptics.current
    val viewConfiguration = LocalViewConfiguration.current
    val lastTap = remember { longArrayOf(0L) }

    val tabs = remember {
        listOf(
            MochyNavTabItem(
                title = "Home",
                unlitIconRes = R.drawable.ic_nav_home_outline,
                litIconRes = R.drawable.ic_nav_home_filled,
                iconSize = 22.dp,
            ),
            MochyNavTabItem(
                title = "Search",
                unlitIconRes = R.drawable.ic_nav_search_outline,
                litIconRes = R.drawable.ic_nav_search_filled,
                iconSize = 22.dp,
            ),
            MochyNavTabItem(
                title = "Explore",
                unlitVector = Icons.Outlined.Explore,
                litVector = Icons.Rounded.Explore,
                iconSize = 24.dp,
            ),
            MochyNavTabItem(
                title = "Settings",
                unlitIconRes = R.drawable.ic_launcher_monochrome,
                litIconRes = R.drawable.ic_launcher_monochrome,
                iconSize = 27.dp,
            ),
        )
    }

    val safeSelectedIndex = selectedTabIndex.coerceIn(0, tabs.lastIndex)
    val pill = rememberNavPill(safeSelectedIndex, tabs.size)

    val dockSurfaceModifier = if (backdrop != null) {
        Modifier
            .drawBackdrop(
                backdrop = backdrop,
                shape = { MochyNavBarShape },
                highlight = null,
                shadow = null,
                innerShadow = null,
                effects = {
                    runCatching {
                        vibrancy()
                        colorControls(
                            brightness = -0.02f,
                            contrast = 1.02f,
                            saturation = 1.0f,
                        )
                        blur(22.dp.toPx())
                    }
                },
                onDrawSurface = {
                    drawRect(ChromeBaseColor.copy(alpha = FrostTintAlpha))
                },
            )
    } else {
        Modifier
            .background(ChromeBaseColor.copy(alpha = FallbackTintAlpha))
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 8.dp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 420.dp)
                .height(MochyNavBarHeight)
                .press3D(maxTilt = 4f, pressedScale = 0.985f)
                .dropShadow(MochyNavBarShape, ChromeShadow)
                .clip(MochyNavBarShape)
                .then(dockSurfaceModifier)
                .drawWithContent {
                    drawContent()
                    val half = ChromeOutlineWidthPx / 2f
                    drawRoundRect(
                        color = ChromeOutlineColor,
                        topLeft = Offset(half, half),
                        size = Size(
                            width = (size.width - ChromeOutlineWidthPx).coerceAtLeast(0f),
                            height = (size.height - ChromeOutlineWidthPx).coerceAtLeast(0f),
                        ),
                        cornerRadius = CornerRadius((size.height / 2f - half).coerceAtLeast(0f)),
                        style = ChromeOutlineStroke,
                    )
                },
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = NavRowPadding)
                    .navHighlight(
                        pill = pill,
                        tabCount = tabs.size,
                        fillColor = ChromeHighlightColor,
                    )
                    .navPillDrag(
                        pill = pill,
                        tabCount = tabs.size,
                        selectedIndex = safeSelectedIndex,
                        onPick = { index ->
                            if (index in tabs.indices) {
                                onTabSelected(index)
                            }
                        },
                    ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                tabs.forEachIndexed { index, tab ->
                    MochyTabSlot(
                        tab = tab,
                        isSelected = index == safeSelectedIndex,
                        onClick = {
                            val now = android.os.SystemClock.uptimeMillis()
                            if (tab.title == "Search" &&
                                onSearchDoubleTap != null &&
                                now - lastTap[0] < viewConfiguration.doubleTapTimeoutMillis
                            ) {
                                lastTap[0] = 0L
                                haptics.play(HapticCue.CONFIRM)
                                onSearchDoubleTap()
                            } else {
                                lastTap[0] = now
                                haptics.play(HapticCue.TAP)
                                onTabSelected(index)
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun RowScope.MochyTabSlot(
    tab: MochyNavTabItem,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val lit = animateFloatAsState(
        targetValue = if (isSelected) 1f else 0f,
        animationSpec = tween(durationMillis = 200),
        label = "nav_tab_lit",
    )

    Box(
        modifier = Modifier
            .weight(1f)
            .fillMaxHeight()
            .pressBounce(interactionSource = interactionSource, pressedScale = 0.85f)
            .semantics {
                selected = isSelected
                contentDescription = tab.title
            }
            .clickable(
                interactionSource = interactionSource,
                indication = RemoteFocus,
                role = Role.Tab,
                onClick = onClick,
            )
            .testTag("mochy_nav_tab_${tab.title.lowercase()}"),
        contentAlignment = Alignment.Center,
    ) {
        TabIcons(tab = tab, isSelected = isSelected) { lit.value }
    }
}

/** Smoothly crossfades unlit and lit tab icons (or pops a single monochrome brand mark) over dark glass. */
@Composable
private fun TabIcons(
    tab: MochyNavTabItem,
    isSelected: Boolean,
    lit: () -> Float,
) {
    Box(contentAlignment = Alignment.Center) {
        if (tab.unlitVector != null && tab.litVector != null) {
            Icon(
                imageVector = tab.unlitVector,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier
                    .size(tab.iconSize)
                    .graphicsLayer {
                        alpha = UnlitIconAlpha * (1f - lit())
                        compositingStrategy = CompositingStrategy.ModulateAlpha
                    },
            )
            Icon(
                imageVector = tab.litVector,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier
                    .size(tab.iconSize)
                    .graphicsLayer {
                        alpha = lit()
                        compositingStrategy = CompositingStrategy.ModulateAlpha
                    },
            )
        } else if (tab.unlitIconRes != 0 && tab.unlitIconRes == tab.litIconRes) {
            // Single monochrome brand mark (4th tab): smooth alpha brighten + Mochi Snappy scale pop.
            val brandScale = animateFloatAsState(
                targetValue = if (isSelected) 1.08f else 0.94f,
                animationSpec = BrandTabScaleSpring,
                label = "nav_brand_tab_scale",
            )
            Icon(
                painter = painterResource(id = tab.litIconRes),
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier
                    .size(tab.iconSize)
                    .graphicsLayer {
                        val progress = lit()
                        val s = brandScale.value
                        alpha = BrandUnlitIconAlpha + (1f - BrandUnlitIconAlpha) * progress
                        scaleX = s
                        scaleY = s
                        compositingStrategy = CompositingStrategy.ModulateAlpha
                    },
            )
        } else {
            Icon(
                painter = painterResource(id = tab.unlitIconRes),
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier
                    .size(tab.iconSize)
                    .graphicsLayer {
                        alpha = UnlitIconAlpha * (1f - lit())
                        compositingStrategy = CompositingStrategy.ModulateAlpha
                    },
            )
            Icon(
                painter = painterResource(id = tab.litIconRes),
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier
                    .size(tab.iconSize)
                    .graphicsLayer {
                        alpha = lit()
                        compositingStrategy = CompositingStrategy.ModulateAlpha
                    },
            )
        }
    }
}

/**
 * Nav pill animation state ported from Mochy Music v10.4.0 (`NavPill.kt`, GPL-3.0):
 * Asymmetric lead/trail springs + press lift + sideways drag-to-switch with tick haptics.
 */
@Stable
private class NavPillState(initialIndex: Int) {
    val start = Animatable(initialIndex.toFloat())
    val end = Animatable(initialIndex.toFloat())
    val shown = Animatable(1f)
    val lift = Animatable(0f)

    suspend fun moveTo(target: Float) = coroutineScope {
        val movingRight = target > (start.value + end.value) / 2f
        launch { start.animateTo(target, if (movingRight) NavHighlightTrail else NavHighlightLead) }
        end.animateTo(target, if (movingRight) NavHighlightLead else NavHighlightTrail)
    }
}

@Composable
private fun rememberNavPill(selectedIndex: Int, tabCount: Int): NavPillState {
    val initialIndex = if (selectedIndex >= 0 && tabCount > 0) {
        MochyNavTransitionState.lastSettledIndex.coerceIn(0, tabCount - 1)
    } else {
        0
    }
    val pill = remember { NavPillState(initialIndex) }
    LaunchedEffect(selectedIndex) {
        if (selectedIndex < 0) {
            pill.shown.animateTo(0f, tween(200))
            return@LaunchedEffect
        }
        val target = selectedIndex.toFloat()
        MochyNavTransitionState.lastSettledIndex = selectedIndex
        if (pill.shown.value == 0f) {
            pill.start.snapTo(target)
            pill.end.snapTo(target)
        }
        launch { pill.shown.animateTo(1f, tween(200)) }
        pill.moveTo(target)
    }
    return pill
}

private fun Modifier.navHighlight(
    pill: NavPillState,
    tabCount: Int,
    fillColor: Color,
): Modifier = drawBehind {
    val alpha = pill.shown.value
    if (alpha <= 0f || tabCount <= 0) return@drawBehind
    val slot = size.width / tabCount
    val halfGap = NavHighlightGap.toPx() / 2f
    val inset = NavHighlightInset.toPx()
    val lift = pill.lift.value
    val grow = lift * 3.dp.toPx()
    val left = (pill.start.value * slot + halfGap - grow).coerceAtLeast(0f)
    val right = ((pill.end.value + 1f) * slot - halfGap + grow).coerceAtMost(size.width)
    val pillWidth = (right - left).coerceAtLeast(0f)
    val top = (inset - grow).coerceAtLeast(0f)
    val pillHeight = (size.height - top * 2f).coerceAtLeast(0f)
    val radius = CornerRadius(pillHeight / 2f)

    drawRoundRect(
        color = fillColor.copy(alpha = (fillColor.alpha * (1f + 0.7f * lift)).coerceIn(0f, 1f)),
        topLeft = Offset(left, top),
        size = Size(pillWidth, pillHeight),
        cornerRadius = radius,
        alpha = alpha,
    )
}

@Composable
private fun Modifier.navPillDrag(
    pill: NavPillState,
    tabCount: Int,
    selectedIndex: Int,
    onPick: (Int) -> Unit,
): Modifier {
    val lit by rememberUpdatedState(selectedIndex)
    val pick by rememberUpdatedState(onPick)
    val haptics = LocalMochyHaptics.current
    return pointerInput(pill, tabCount, haptics) {
        if (tabCount <= 0) return@pointerInput
        coroutineScope {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val slot = size.width.toFloat() / tabCount
                if (slot <= 0f) return@awaitEachGesture
                fun tabAt(x: Float): Float = (x / slot - 0.5f).coerceIn(0f, tabCount - 1f)
                launch { pill.lift.animateTo(1f, PillRise) }
                launch { pill.moveTo(tabAt(down.position.x)) }
                var dragging = false
                var travel = 0f
                var x = down.position.x
                var hoveredTab = tabAt(x).roundToInt()
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed) break
                    travel += change.positionChange().x
                    x = change.position.x
                    if (!dragging && abs(travel) > viewConfiguration.touchSlop) {
                        dragging = true
                        haptics.play(HapticCue.TICK)
                    }
                    if (dragging) {
                        change.consume()
                        val pos = tabAt(x)
                        val over = pos.roundToInt()
                        if (over != hoveredTab) {
                            hoveredTab = over
                            haptics.play(HapticCue.TICK)
                        }
                        launch { pill.moveTo(pos) }
                    }
                }
                launch { pill.lift.animateTo(0f, PillSettle) }
                val target = tabAt(x).roundToInt()
                launch { pill.moveTo(target.toFloat()) }
                if (dragging) {
                    haptics.play(HapticCue.TAP)
                    pick(target)
                } else {
                    launch {
                        delay(TapSettleMs)
                        val active = lit
                        if (active >= 0 && active != target) pill.moveTo(active.toFloat())
                    }
                }
            }
        }
    }
}
