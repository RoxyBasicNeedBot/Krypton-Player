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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import dev.roxy.kryptonplayer.core.ui.R
import dev.roxy.kryptonplayer.core.ui.liquidglass.PlatformBackdrop
import dev.roxy.kryptonplayer.core.ui.modules.LocalKryptonActiveLook
import java.io.File
import kotlinx.coroutines.coroutineScope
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
private val NavHighlightLead = spring<Float>(dampingRatio = 0.86f, stiffness = 760f)
private val NavHighlightTrail = spring<Float>(dampingRatio = 0.86f, stiffness = 390f)
private val PillRise = spring<Float>(dampingRatio = 0.78f, stiffness = 920f)
private val PillSettle = spring<Float>(dampingRatio = 0.80f, stiffness = 560f)

/** Cold obsidian chrome surface tokens (#101114 matte frosted obsidian, faint cool outline, quiet pill) */
private val ChromeBaseColor = Color(0xFF101114)
private const val FrostTintAlpha = 0.86f
private const val FallbackTintAlpha = 0.94f
private const val ChromeOutlineWidthPx = 1.5f
private val ChromeOutlineColor = Color(0xFF2C2F3A).copy(alpha = 0.58f)
private val ChromeOutlineStroke = Stroke(ChromeOutlineWidthPx)
private val ChromeTopSheen = Brush.verticalGradient(
    colors = listOf(
        Color.White.copy(alpha = 0.08f),
        Color.Transparent,
    ),
)
private val ChromeHighlightColor = Color.White.copy(alpha = 0.12f)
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
    val activeLook = LocalKryptonActiveLook.current
    val barPlace = activeLook.barPlace ?: "floating"
    val barMaterial = activeLook.barMaterial ?: if (activeLook.glassEnabled) "glass" else null
    val barLabels = activeLook.barLabels ?: "never"
    val accentTint = activeLook.accentColorArgb?.let { Color(it) }

    val horizontalPad = when (barPlace) {
        "edge" -> 0.dp
        "compact", "hidden" -> 42.dp
        else -> 24.dp
    }
    val verticalPad = when (barPlace) {
        "edge" -> 0.dp
        "compact", "hidden" -> 6.dp
        else -> 8.dp
    }
    val dockHeight = when {
        barPlace == "compact" || barPlace == "hidden" -> if (barLabels == "never") 54.dp else 66.dp
        barLabels != "never" -> 68.dp
        else -> MochyNavBarHeight
    }
    val dockShape = if (barPlace == "edge") RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp) else MochyNavBarShape
    val maxWidth = when (barPlace) {
        "edge" -> Dp.Unspecified
        "compact", "hidden" -> 320.dp
        else -> 420.dp
    }

    val blurAllowed = activeLook.blurEnabled != false && activeLook.glassTabs != false
    val effectiveBlur = if (blurAllowed) (activeLook.glassBlurDp ?: 14f).coerceIn(0f, 32f).dp else 0.dp
    val effectiveBase = when (barMaterial) {
        "glass" -> activeLook.glassTintColorArgb?.let { Color(it) } ?: ChromeBaseColor.copy(alpha = 0.62f)
        "tint" -> (accentTint ?: ChromeBaseColor).copy(alpha = 0.24f)
        "clear" -> Color(0xFF0A0B0E).copy(alpha = 0.24f)
        "dark" -> Color(0xFF0E0F12).copy(alpha = 0.96f)
        else -> ChromeBaseColor
    }
    val effectiveFrostAlpha = when (barMaterial) {
        "glass" -> (activeLook.glassTintColorArgb?.let { Color(it).alpha } ?: 0.66f).coerceIn(0.28f, 0.90f)
        "tint" -> 0.56f
        "clear" -> 0.28f
        "dark" -> 0.95f
        else -> FrostTintAlpha
    }
    val hasExplicitMaterial = barMaterial != null
    val effectiveOutline = when {
        barMaterial == "glass" || barMaterial == "clear" ->
            activeLook.glassRimColorArgb?.let { Color(it) } ?: Color.White.copy(alpha = 0.22f)
        barMaterial == "tint" -> (accentTint ?: Color.White).copy(alpha = 0.32f)
        else -> ChromeOutlineColor
    }
    val effectiveHighlight = when {
        accentTint != null && activeLook.glassEnabled -> accentTint.copy(alpha = 0.20f)
        else -> ChromeHighlightColor
    }
    val sheenAlpha = (activeLook.glassSheenAlpha ?: 0.08f).coerceIn(0f, 0.32f)

    val dockPaddingModifier = if (barPlace == "edge") {
        modifier
    } else {
        modifier
            .navigationBarsPadding()
            .padding(horizontal = horizontalPad, vertical = verticalPad)
    }

    MochyFloatingCapsuleBar(
        tabs = tabs,
        selectedTabIndex = safeSelectedIndex,
        onTabSelected = onTabSelected,
        modifier = dockPaddingModifier,
        height = dockHeight,
        barShape = dockShape,
        maxBarWidth = maxWidth,
        isEdgeDocked = barPlace == "edge",
        baseColor = effectiveBase,
        frostAlpha = effectiveFrostAlpha,
        useFrostAlphaWithoutBackdrop = hasExplicitMaterial,
        blurRadius = effectiveBlur,
        sheenAlpha = sheenAlpha,
        outlineColor = effectiveOutline,
        highlightColor = effectiveHighlight,
        activeTint = accentTint ?: Color.White,
        barLabels = barLabels,
        tabIconPaths = activeLook.tabIconPaths,
        onSearchDoubleTap = onSearchDoubleTap,
        backdrop = backdrop,
        persistTransitionState = true,
    )
}

/**
 * Reusable Mochy-calibrated floating capsule nav bar with asymmetric lead/trail sliding pill,
 * press lift, sideways drag-to-switch with tick haptics, and optional per-slot icon overlays.
 */
@Composable
internal fun MochyFloatingCapsuleBar(
    tabs: List<MochyNavTabItem>,
    selectedTabIndex: Int,
    onTabSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = MochyNavBarHeight,
    barShape: androidx.compose.ui.graphics.Shape = MochyNavBarShape,
    maxBarWidth: Dp = 420.dp,
    isEdgeDocked: Boolean = false,
    baseColor: Color = ChromeBaseColor,
    frostAlpha: Float = FrostTintAlpha,
    useFrostAlphaWithoutBackdrop: Boolean = false,
    blurRadius: Dp = 14.dp,
    sheenAlpha: Float = 0.08f,
    outlineColor: Color = ChromeOutlineColor,
    highlightColor: Color = ChromeHighlightColor,
    activeTint: Color = Color.White,
    barLabels: String = "never",
    tabIconPaths: Map<String, String> = emptyMap(),
    onSearchDoubleTap: (() -> Unit)? = null,
    backdrop: PlatformBackdrop? = null,
    persistTransitionState: Boolean = false,
    iconOverlay: @Composable (index: Int, defaultIcon: @Composable () -> Unit) -> Unit = { _, defaultIcon -> defaultIcon() },
) {
    val haptics = LocalMochyHaptics.current
    val viewConfiguration = LocalViewConfiguration.current
    val lastTap = remember { longArrayOf(0L) }
    val safeSelectedIndex = selectedTabIndex.coerceIn(0, tabs.lastIndex.coerceAtLeast(0))
    val pill = rememberNavPill(
        selectedIndex = safeSelectedIndex,
        tabCount = tabs.size,
        persistTransitionState = persistTransitionState,
    )
    val outlineStroke = remember { ChromeOutlineStroke }
    val topSheen = remember(sheenAlpha) {
        Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = sheenAlpha),
                Color.Transparent,
            ),
        )
    }

    val dockSurfaceModifier = if (backdrop != null && blurRadius > 0.dp) {
        Modifier
            .drawBackdrop(
                backdrop = backdrop,
                shape = { barShape },
                highlight = null,
                shadow = null,
                innerShadow = null,
                effects = {
                    runCatching {
                        blur(blurRadius.toPx())
                    }
                },
                onDrawSurface = {
                    drawRect(baseColor.copy(alpha = frostAlpha))
                    drawRect(topSheen)
                },
            )
    } else {
        val alpha = if (backdrop != null || useFrostAlphaWithoutBackdrop) frostAlpha else FallbackTintAlpha
        Modifier
            .background(baseColor.copy(alpha = alpha))
            .background(topSheen)
    }

    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (maxBarWidth != Dp.Unspecified) Modifier.widthIn(max = maxBarWidth) else Modifier)
                .clip(barShape)
                .then(dockSurfaceModifier)
                .then(if (isEdgeDocked) Modifier.navigationBarsPadding() else Modifier)
                .height(height)
                .drawWithContent {
                    drawContent()
                    val half = ChromeOutlineWidthPx / 2f
                    if (isEdgeDocked) {
                        val r = 24.dp.toPx()
                        val path = androidx.compose.ui.graphics.Path().apply {
                            moveTo(half, size.height)
                            lineTo(half, r)
                            quadraticTo(half, half, r, half)
                            lineTo(size.width - r, half)
                            quadraticTo(size.width - half, half, size.width - half, r)
                            lineTo(size.width - half, size.height)
                        }
                        drawPath(path = path, color = outlineColor, style = outlineStroke)
                    } else {
                        drawRoundRect(
                            color = outlineColor,
                            topLeft = Offset(half, half),
                            size = Size(
                                width = (size.width - ChromeOutlineWidthPx).coerceAtLeast(0f),
                                height = (size.height - ChromeOutlineWidthPx).coerceAtLeast(0f),
                            ),
                            cornerRadius = CornerRadius((size.height / 2f - half).coerceAtLeast(0f)),
                            style = outlineStroke,
                        )
                    }
                },
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = NavRowPadding)
                    .navHighlight(
                        pill = pill,
                        tabCount = tabs.size,
                        fillColor = highlightColor,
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
                    val customIconPath = remember(tabIconPaths, tab.title) {
                        tabIconPaths[tab.title.lowercase()]
                            ?.let { path -> File(path).takeIf { it.isFile } }
                    }
                    MochyTabSlot(
                        tab = tab,
                        isSelected = index == safeSelectedIndex,
                        activeTint = activeTint,
                        showLabel = barLabels == "always" || (barLabels == "selected" && index == safeSelectedIndex),
                        customIconFile = customIconPath,
                        iconOverlay = { defaultIcon -> iconOverlay(index, defaultIcon) },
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
    activeTint: Color = Color.White,
    showLabel: Boolean = false,
    customIconFile: File? = null,
    iconOverlay: @Composable (defaultIcon: @Composable () -> Unit) -> Unit = { it() },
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
        iconOverlay {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                TabIcons(
                    tab = tab,
                    isSelected = isSelected,
                    activeTint = activeTint,
                    customIconFile = customIconFile,
                    compactForLabel = showLabel,
                ) { lit.value }
                if (showLabel) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = tab.title,
                        color = if (isSelected) activeTint else Color.White.copy(alpha = 0.72f),
                        fontSize = 9.5.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** Smoothly crossfades unlit and lit tab icons (or renders module PNG tab icons) over dark glass. */
@Composable
private fun TabIcons(
    tab: MochyNavTabItem,
    isSelected: Boolean,
    activeTint: Color,
    customIconFile: File?,
    compactForLabel: Boolean,
    lit: () -> Float,
) {
    val iconSize = if (compactForLabel) (tab.iconSize - 3.dp).coerceAtLeast(18.dp) else tab.iconSize
    var customIconFailed by remember(customIconFile) { mutableStateOf(false) }
    if (customIconFile != null && !customIconFailed) {
        val tintColor = if (isSelected) activeTint else Color.White.copy(alpha = UnlitIconAlpha)
        AsyncImage(
            model = customIconFile,
            contentDescription = null,
            colorFilter = ColorFilter.tint(tintColor),
            contentScale = ContentScale.Fit,
            onError = { customIconFailed = true },
            modifier = Modifier.size(iconSize),
        )
        return
    }
    Box(contentAlignment = Alignment.Center) {
        if (tab.unlitVector != null && tab.litVector != null) {
            Icon(
                imageVector = tab.unlitVector,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier
                    .size(iconSize)
                    .graphicsLayer {
                        alpha = UnlitIconAlpha * (1f - lit())
                        compositingStrategy = CompositingStrategy.ModulateAlpha
                    },
            )
            Icon(
                imageVector = tab.litVector,
                contentDescription = null,
                tint = activeTint,
                modifier = Modifier
                    .size(iconSize)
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
                tint = if (isSelected) activeTint else Color.White,
                modifier = Modifier
                    .size(iconSize)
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
                    .size(iconSize)
                    .graphicsLayer {
                        alpha = UnlitIconAlpha * (1f - lit())
                        compositingStrategy = CompositingStrategy.ModulateAlpha
                    },
            )
            Icon(
                painter = painterResource(id = tab.litIconRes),
                contentDescription = null,
                tint = activeTint,
                modifier = Modifier
                    .size(iconSize)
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
private fun rememberNavPill(
    selectedIndex: Int,
    tabCount: Int,
    persistTransitionState: Boolean = true,
): NavPillState {
    val initialIndex = if (persistTransitionState && selectedIndex >= 0 && tabCount > 0) {
        MochyNavTransitionState.lastSettledIndex.coerceIn(0, tabCount - 1)
    } else if (selectedIndex >= 0 && tabCount > 0) {
        selectedIndex.coerceIn(0, tabCount - 1)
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
        if (persistTransitionState) {
            MochyNavTransitionState.lastSettledIndex = selectedIndex
        }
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
                // Only lift the pill on press; let LaunchedEffect(selectedIndex) own tap movement
                // so quick taps never race or cancel the sliding spring animation.
                launch { pill.lift.animateTo(1f, PillRise) }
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
                if (dragging) {
                    val target = tabAt(x).roundToInt()
                    haptics.play(HapticCue.TAP)
                    if (target == lit) {
                        launch { pill.moveTo(target.toFloat()) }
                    }
                    pick(target)
                }
            }
        }
    }
}
