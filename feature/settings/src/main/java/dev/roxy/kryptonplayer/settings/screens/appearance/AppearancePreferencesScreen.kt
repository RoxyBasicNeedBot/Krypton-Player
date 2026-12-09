package dev.roxy.kryptonplayer.settings.screens.appearance

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.ColorLens
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.roxy.kryptonplayer.core.model.ApplicationPreferences
import dev.roxy.kryptonplayer.core.ui.R
import dev.roxy.kryptonplayer.core.ui.components.MochiCategoryHeroCard
import dev.roxy.kryptonplayer.core.ui.components.MochiEffectCard
import dev.roxy.kryptonplayer.core.ui.components.MochiMiniSegmented
import dev.roxy.kryptonplayer.core.ui.components.MochiPreviewFrame
import dev.roxy.kryptonplayer.core.ui.components.MochiSectionLabel
import dev.roxy.kryptonplayer.core.ui.components.MochiSettingsCard
import dev.roxy.kryptonplayer.core.ui.components.MochiSettingsColors
import dev.roxy.kryptonplayer.core.ui.components.MochiSliderCard
import dev.roxy.kryptonplayer.core.ui.components.MochiSubScreenTopBar
import dev.roxy.kryptonplayer.core.ui.components.MochiSwitch
import dev.roxy.kryptonplayer.core.ui.components.RadioTextButton
import dev.roxy.kryptonplayer.core.ui.components.mochyHighlightTarget
import dev.roxy.kryptonplayer.core.ui.designsystem.NextIcons
import dev.roxy.kryptonplayer.core.ui.theme.KryptonPlayerTheme
import dev.roxy.kryptonplayer.core.ui.theme.PremiumMeshBackground
import dev.roxy.kryptonplayer.settings.composables.OptionsDialog
import kotlin.math.PI
import kotlin.math.sin

private const val NAV_STYLE_CURVED_DOCK = "CURVED_DOCK"
private const val NAV_STYLE_FLOATING_GLASS = "FLOATING_GLASS"

@Immutable
private data class NavStyleOption(
    val key: String,
    val title: String,
    val subtitle: String,
)

@Immutable
private data class SliderStyleOption(
    val key: String,
    val title: String,
    val subtitle: String,
)

private val NavStyleOptions = listOf(
    NavStyleOption(
        key = NAV_STYLE_CURVED_DOCK,
        title = "Cinema Curved Dock",
        subtitle = "Anchored matte obsidian dock",
    ),
    NavStyleOption(
        key = NAV_STYLE_FLOATING_GLASS,
        title = "Floating Glass Pill",
        subtitle = "Translucent hovering capsule",
    ),
)

private val SliderStyleOptions = listOf(
    SliderStyleOption(key = "STANDARD", title = "Standard", subtitle = "Classic seekbar"),
    SliderStyleOption(key = "WAVY", title = "Wavy", subtitle = "Organic wave track"),
    SliderStyleOption(key = "THICK", title = "Thick", subtitle = "Bold capsule bar"),
    SliderStyleOption(key = "SIMPLE", title = "Simple", subtitle = "Minimalist slim line"),
)

/**
 * Entry point for Appearance & Customisation preferences featuring Mochi cold matte obsidian
 * live preview cards, deep-link highlight targets, and interactive style selectors.
 */
@Composable
fun AppearancePreferencesScreen(
    onNavigateUp: () -> Unit,
    onThemeCreatorClick: () -> Unit = {},
    onPalettePickerClick: () -> Unit = {},
    viewModel: AppearancePreferencesViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    AppearancePreferencesContent(
        uiState = uiState,
        onEvent = viewModel::onEvent,
        onNavigateUp = onNavigateUp,
        onThemeCreatorClick = onThemeCreatorClick,
        onPalettePickerClick = onPalettePickerClick,
    )
}

@Composable
private fun AppearancePreferencesContent(
    uiState: AppearancePreferencesUiState,
    onEvent: (AppearancePreferencesEvent) -> Unit,
    onNavigateUp: () -> Unit = {},
    onThemeCreatorClick: () -> Unit = {},
    onPalettePickerClick: () -> Unit = {},
) {
    val prefs = uiState.preferences
    var showRestartDialog by rememberSaveable { mutableStateOf(false) }

    val selectNavigationBarStyle: (String) -> Unit = { styleKey ->
        if (styleKey != prefs.navigationBarStyle) {
            onEvent(AppearancePreferencesEvent.UpdateNavigationBarStyle(styleKey))
            showRestartDialog = true
        }
    }

    PremiumMeshBackground(enabled = prefs.enableMeshBackground) {
        Scaffold(
            topBar = {
                MochiSubScreenTopBar(
                    title = stringResource(id = R.string.appearance_name),
                    subtitle = "Obsidian theme, blur chrome & slider styles",
                    onNavigateUp = onNavigateUp,
                )
            },
            containerColor = if (prefs.enableMeshBackground) {
                Color.Transparent
            } else {
                MochiSettingsColors.Canvas
            },
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(state = rememberScrollState())
                    .padding(innerPadding),
                contentAlignment = Alignment.TopCenter,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 620.dp)
                        .padding(horizontal = 16.dp)
                        .navigationBarsPadding()
                        .padding(bottom = 28.dp),
                ) {
                    MochiCategoryHeroCard(
                        lottieRes = R.raw.anim_telegram_sparkles,
                        title = "Appearance & Chrome",
                        subtitle = "AMOLED obsidian contrast, frosted blur & navigation dock",
                        badges = listOf(
                            if (!prefs.disableBlur) "${prefs.blurRadius.toInt()}px Frost" else "Solid Chrome",
                            if (prefs.pureBlack) "Pure Black" else "Obsidian",
                            if (prefs.navigationBarStyle == NAV_STYLE_FLOATING_GLASS) "Floating Pill" else "Curved Dock",
                        ),
                        modifier = Modifier.padding(top = 14.dp, bottom = 4.dp),
                    )

                    BlurChromeSection(
                        prefs = prefs,
                        onEvent = onEvent,
                    )

                    NavigationBarStyleSection(
                        selectedStyle = prefs.navigationBarStyle,
                        onSelectStyle = selectNavigationBarStyle,
                        onOpenDialog = {
                            onEvent(
                                AppearancePreferencesEvent.ShowDialog(
                                    AppearancePreferenceDialog.NavigationBarStyle,
                                ),
                            )
                        },
                    )

                    PlayerSliderStyleSection(
                        selectedStyle = prefs.playerSliderStyle,
                        onSelectStyle = { style ->
                            onEvent(AppearancePreferencesEvent.UpdatePlayerSliderStyle(style))
                        },
                        onOpenDialog = {
                            onEvent(
                                AppearancePreferencesEvent.ShowDialog(
                                    AppearancePreferenceDialog.SliderStyle,
                                ),
                            )
                        },
                    )

                    ThemeAndColorsSection(
                        prefs = prefs,
                        onEvent = onEvent,
                        onPalettePickerClick = onPalettePickerClick,
                        onThemeCreatorClick = onThemeCreatorClick,
                    )
                }
            }
        }

        AppearanceDialogs(
            uiState = uiState,
            showRestartDialog = showRestartDialog,
            onDismissRestartDialog = { showRestartDialog = false },
            onSelectNavigationBarStyle = selectNavigationBarStyle,
            onEvent = onEvent,
        )
    }
}

@Composable
private fun BlurChromeSection(
    prefs: ApplicationPreferences,
    onEvent: (AppearancePreferencesEvent) -> Unit,
) {
    val blurEnabled = !prefs.disableBlur

    MochiSectionLabel(text = "Blur & Chrome")

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        MochiEffectCard(
            title = "Obsidian Blur & Glass",
            subtitle = "Frosted headers, docks & dialog backdrop depth",
            badge = if (blurEnabled) "ACTIVE" else "OFF",
            enabled = blurEnabled,
            onToggle = { onEvent(AppearancePreferencesEvent.ToggleDisableBlur) },
            modifier = Modifier.mochyHighlightTarget("appearance_blur"),
            preview = {
                BlurPreviewStage(
                    blurEnabled = blurEnabled,
                    blurRadius = prefs.blurRadius,
                )
            },
            footer = {
                BlurPresetFooter(
                    blurEnabled = blurEnabled,
                    blurRadius = prefs.blurRadius,
                    onSelectRadius = { radius ->
                        onEvent(AppearancePreferencesEvent.UpdateBlurRadius(radius))
                    },
                )
            },
        )

        MochiSliderCard(
            title = "Blur Strength",
            subtitle = "Adjust frosted chrome diffusion radius",
            valueText = "${prefs.blurRadius.toInt()}px",
            value = prefs.blurRadius.coerceIn(8f, 64f),
            valueRange = 8f..64f,
            enabled = blurEnabled,
            minLabel = "8px",
            maxLabel = "64px",
            onValueChange = { radius ->
                onEvent(AppearancePreferencesEvent.UpdateBlurRadius(radius))
            },
        )
    }
}

/**
 * Interactive miniature stage demonstrating live header & dock blur depth behind colorful
 * gradient artwork and card skeletons as [blurRadius] changes.
 */
@Composable
private fun BlurPreviewStage(
    blurEnabled: Boolean,
    blurRadius: Float,
) {
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    var activeDockTab by remember { mutableIntStateOf(0) }

    val clampedRadius = blurRadius.coerceIn(0f, 64f)
    val intensity = (clampedRadius / 64f).coerceIn(0f, 1f)
    val blurDp by animateDpAsState(
        targetValue = if (blurEnabled) (clampedRadius * 0.34f).dp else 0.dp,
        animationSpec = tween(durationMillis = 160),
        label = "preview_blur_dp",
    )
    val chromeTintAlpha by animateFloatAsState(
        targetValue = if (blurEnabled) 0.56f + intensity * 0.24f else 0.94f,
        animationSpec = tween(durationMillis = 160),
        label = "preview_chrome_alpha",
    )
    val dockPillTravel by animateFloatAsState(
        targetValue = activeDockTab.toFloat(),
        animationSpec = spring(dampingRatio = 0.80f, stiffness = Spring.StiffnessMediumLow),
        label = "preview_dock_pill",
    )

    MochiPreviewFrame(
        aspectRatio = 16f / 9f,
        showBottomFade = true,
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val headerHeightPx = with(density) { 34.dp.toPx() }
            val dockHeightPx = with(density) { 28.dp.toPx() }
            val dockBottomOffsetPx = with(density) { 10.dp.toPx() }
            val maxDockWidthPx = with(density) { 210.dp.toPx() }
            val dockWidthDp = (maxWidth * 0.62f).coerceAtMost(210.dp)

            val chromeClipShape = remember(
                headerHeightPx,
                dockHeightPx,
                dockBottomOffsetPx,
                maxDockWidthPx,
            ) {
                GenericShape { size, _ ->
                    addRect(Rect(0f, 0f, size.width, headerHeightPx.coerceAtMost(size.height)))
                    val dockWidth = (size.width * 0.62f).coerceAtMost(maxDockWidthPx)
                    val dockLeft = (size.width - dockWidth) / 2f
                    val dockBottom = (size.height - dockBottomOffsetPx).coerceAtLeast(dockHeightPx)
                    val dockTop = dockBottom - dockHeightPx
                    addRoundRect(
                        RoundRect(
                            left = dockLeft,
                            top = dockTop,
                            right = dockLeft + dockWidth,
                            bottom = dockBottom,
                            cornerRadius = CornerRadius(dockHeightPx / 2f, dockHeightPx / 2f),
                        ),
                    )
                }
            }

            // Crisp background artwork & simulated content cards
            BlurStageArtwork(modifier = Modifier.fillMaxSize())

            // Live blurred copy revealed strictly behind top header & floating mini dock (API 31+)
            if (blurEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && blurDp > 0.dp) {
                BlurStageArtwork(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(chromeClipShape)
                        .blur(
                            radius = blurDp,
                            edgeTreatment = BlurredEdgeTreatment.Rectangle,
                        ),
                )
            }

            // Simulated frosted obsidian top header
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(34.dp)
                    .background(Color(0xFF101114).copy(alpha = chromeTintAlpha)),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(
                                    if (blurEnabled) Color(0xFF818CF8) else MochiSettingsColors.TextMuted,
                                ),
                        )
                        Text(
                            text = "Krypton",
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = MochiSettingsColors.TextPrimary,
                        )
                    }
                    Surface(
                        shape = CircleShape,
                        color = Color.White.copy(alpha = if (blurEnabled) 0.11f else 0.06f),
                        border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.12f)),
                    ) {
                        Text(
                            text = if (blurEnabled) "${clampedRadius.toInt()}px FROST" else "SOLID",
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Medium,
                            ),
                            color = MochiSettingsColors.TextSecondary,
                        )
                    }
                }
                HorizontalDivider(
                    thickness = 0.6.dp,
                    color = Color.White.copy(alpha = if (blurEnabled) 0.11f else 0.06f),
                )
            }

            // Simulated frosted floating mini dock
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 10.dp)
                    .width(dockWidthDp)
                    .height(28.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF101114).copy(alpha = chromeTintAlpha))
                    .border(
                        width = 0.75.dp,
                        color = Color.White.copy(alpha = if (blurEnabled) 0.16f else 0.08f),
                        shape = CircleShape,
                    )
                    .padding(horizontal = 4.dp, vertical = 3.dp),
            ) {
                MiniDockTabsRow(
                    tabCount = 4,
                    selectedTab = activeDockTab,
                    animatedSelection = dockPillTravel,
                    onSelectTab = { idx ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        activeDockTab = idx
                    },
                )
            }
        }
    }
}

@Composable
private fun BlurStageArtwork(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .background(Color(0xFF0A0B0F))
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        // Upper vibrant accent bars positioned underneath the top header for live frost sampling
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(34.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .weight(1.2f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(8.dp))
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(Color(0xFF4F46E5), Color(0xFF9333EA)),
                        ),
                    ),
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(8.dp))
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(Color(0xFFE11D48), Color(0xFFF59E0B)),
                        ),
                    ),
            )
        }

        // Crisp middle media card rows visible between header and dock
        Row(
            modifier = Modifier
                .align(Alignment.Center)
                .fillMaxWidth()
                .padding(top = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            StageMediaPlaceholderTile(
                modifier = Modifier.weight(1f),
                gradientColors = listOf(Color(0xFF0EA5E9), Color(0xFF6366F1)),
            )
            StageMediaPlaceholderTile(
                modifier = Modifier.weight(1f),
                gradientColors = listOf(Color(0xFFEC4899), Color(0xFF8B5CF6)),
            )
        }

        // Bottom colorful ribbon positioned directly behind the floating mini dock
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth(0.74f)
                .height(26.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(
                            Color(0xFF06B6D4),
                            Color(0xFF6366F1),
                            Color(0xFFD946EF),
                        ),
                    ),
                ),
        )
    }
}

@Composable
private fun StageMediaPlaceholderTile(
    gradientColors: List<Color>,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF151720))
            .border(0.6.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(10.dp))
            .padding(7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(Brush.linearGradient(gradientColors)),
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.85f)
                    .height(5.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.72f)),
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.55f)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.30f)),
            )
        }
    }
}

@Composable
private fun BlurPresetFooter(
    blurEnabled: Boolean,
    blurRadius: Float,
    onSelectRadius: (Float) -> Unit,
) {
    val selectedPreset = when {
        blurRadius < 26f -> 0
        blurRadius <= 44f -> 1
        else -> 2
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "Preset",
            style = MaterialTheme.typography.labelMedium.copy(
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
            ),
            color = MochiSettingsColors.TextSecondary,
        )
        MochiMiniSegmented(
            options = listOf("Soft", "Balanced", "Intense"),
            selectedIndex = selectedPreset,
            onSelect = { index ->
                val radius = when (index) {
                    0 -> 16f
                    1 -> 36f
                    else -> 52f
                }
                onSelectRadius(radius)
            },
            enabled = blurEnabled,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun NavigationBarStyleSection(
    selectedStyle: String,
    onSelectStyle: (String) -> Unit,
    onOpenDialog: () -> Unit,
) {
    val isFloatingGlass = selectedStyle == NAV_STYLE_FLOATING_GLASS
    val currentLabel = if (isFloatingGlass) "Floating Glass Pill" else "Cinema Curved Dock"

    MochiSectionLabel(text = "Navigation Bar")

    MochiSettingsCard(
        modifier = Modifier.mochyHighlightTarget("appearance_nav_style"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            MochiCardHeaderRow(
                title = "Navigation Bar Style",
                subtitle = currentLabel,
                onClick = onOpenDialog,
            )

            NavigationBarPreviewStage(
                isFloatingGlass = isFloatingGlass,
                onToggleStyle = {
                    val next = if (isFloatingGlass) NAV_STYLE_CURVED_DOCK else NAV_STYLE_FLOATING_GLASS
                    onSelectStyle(next)
                },
            )

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                NavStyleOptions.forEach { option ->
                    val isSelected = option.key == selectedStyle ||
                        (option.key == NAV_STYLE_CURVED_DOCK && !isFloatingGlass)
                    NavigationStyleOptionRow(
                        option = option,
                        selected = isSelected,
                        onClick = { onSelectStyle(option.key) },
                    )
                }
            }
        }
    }
}

@Composable
private fun NavigationBarPreviewStage(
    isFloatingGlass: Boolean,
    onToggleStyle: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    var selectedTab by remember { mutableIntStateOf(0) }

    val animatedTab by animateFloatAsState(
        targetValue = selectedTab.toFloat(),
        animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow),
        label = "nav_preview_tab",
    )
    val dockHorizontalPadding by animateDpAsState(
        targetValue = if (isFloatingGlass) 28.dp else 10.dp,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "nav_dock_h_pad",
    )
    val dockBottomPadding by animateDpAsState(
        targetValue = if (isFloatingGlass) 12.dp else 0.dp,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "nav_dock_b_pad",
    )
    val dockBottomCorner by animateDpAsState(
        targetValue = if (isFloatingGlass) 22.dp else 0.dp,
        animationSpec = tween(durationMillis = 200),
        label = "nav_dock_b_corner",
    )
    val dockColor by animateColorAsState(
        targetValue = if (isFloatingGlass) {
            Color(0xFF1D202A).copy(alpha = 0.82f)
        } else {
            Color(0xFF131419)
        },
        animationSpec = tween(durationMillis = 200),
        label = "nav_dock_color",
    )
    val dockBorderColor by animateColorAsState(
        targetValue = if (isFloatingGlass) {
            Color.White.copy(alpha = 0.16f)
        } else {
            MochiSettingsColors.Border
        },
        animationSpec = tween(durationMillis = 200),
        label = "nav_dock_border",
    )

    MochiPreviewFrame(
        cornerRadius = 14.dp,
        showBottomFade = false,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(126.dp)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFF10121A),
                            MochiSettingsColors.Stage,
                        ),
                    ),
                ),
        ) {
            // Subtle simulated content rows behind the bottom dock
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .width(86.dp)
                            .height(8.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.16f)),
                    )
                    Surface(
                        shape = CircleShape,
                        color = MochiSettingsColors.IconBadge,
                        border = BorderStroke(0.6.dp, MochiSettingsColors.BorderSubtle),
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onToggleStyle()
                        },
                    ) {
                        Text(
                            text = if (isFloatingGlass) "FLOATING GLASS" else "CURVED DOCK",
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = MochiSettingsColors.TextSecondary,
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    repeat(2) { index ->
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(34.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .background(
                                    Brush.horizontalGradient(
                                        colors = if (index == 0) {
                                            listOf(Color(0xFF1D2130), Color(0xFF171A24))
                                        } else {
                                            listOf(Color(0xFF211B2D), Color(0xFF171822))
                                        },
                                    ),
                                )
                                .border(0.6.dp, Color.White.copy(alpha = 0.05f), RoundedCornerShape(9.dp)),
                        )
                    }
                }
            }

            // Animated miniature dock
            val safeBottomCorner = dockBottomCorner.coerceAtLeast(0.dp)
            val dockShape = RoundedCornerShape(
                topStart = 20.dp,
                topEnd = 20.dp,
                bottomStart = safeBottomCorner,
                bottomEnd = safeBottomCorner,
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = dockHorizontalPadding.coerceAtLeast(0.dp))
                    .padding(bottom = dockBottomPadding.coerceAtLeast(0.dp))
                    .fillMaxWidth()
                    .height(40.dp)
                    .clip(dockShape)
                    .background(dockColor)
                    .border(0.8.dp, dockBorderColor, dockShape)
                    .padding(horizontal = 6.dp, vertical = 5.dp),
            ) {
                MiniDockTabsRow(
                    tabCount = 4,
                    selectedTab = selectedTab,
                    animatedSelection = animatedTab,
                    onSelectTab = { index ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        selectedTab = index
                    },
                )
            }
        }
    }
}

@Composable
private fun NavigationStyleOptionRow(
    option: NavStyleOption,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val bgColor by animateColorAsState(
        targetValue = if (selected) MochiSettingsColors.Row else MochiSettingsColors.Stage,
        animationSpec = tween(durationMillis = 160),
        label = "nav_opt_bg",
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) Color.White.copy(alpha = 0.22f) else MochiSettingsColors.BorderSubtle,
        animationSpec = tween(durationMillis = 160),
        label = "nav_opt_border",
    )

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = bgColor,
        border = BorderStroke(0.75.dp, borderColor),
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(18.dp)
                    .clip(CircleShape)
                    .border(
                        width = 1.5.dp,
                        color = if (selected) MochiSettingsColors.AccentWhite else MochiSettingsColors.TextMuted,
                        shape = CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (selected) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(MochiSettingsColors.AccentWhite),
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = option.title,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = MochiSettingsColors.TextPrimary,
                )
                Text(
                    text = option.subtitle,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                    color = MochiSettingsColors.TextSecondary,
                )
            }

            if (selected) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = MochiSettingsColors.IconBadge,
                    border = BorderStroke(0.6.dp, MochiSettingsColors.BorderSubtle),
                ) {
                    Text(
                        text = "ACTIVE",
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = MochiSettingsColors.TextPrimary,
                    )
                }
            }
        }
    }
}

@Composable
private fun MiniDockTabsRow(
    tabCount: Int,
    selectedTab: Int,
    animatedSelection: Float,
    onSelectTab: (Int) -> Unit,
) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val segmentWidth = maxWidth / tabCount
        Box(
            modifier = Modifier
                .offset(x = segmentWidth * animatedSelection)
                .width(segmentWidth)
                .fillMaxHeight()
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.14f)),
        )
        Row(modifier = Modifier.fillMaxSize()) {
            for (index in 0 until tabCount) {
                val isSelected = index == selectedTab
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .clickable { onSelectTab(index) },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(if (isSelected) 7.dp else 5.5.dp)
                            .clip(CircleShape)
                            .background(
                                if (isSelected) {
                                    MochiSettingsColors.AccentWhite
                                } else {
                                    Color.White.copy(alpha = 0.42f)
                                },
                            ),
                    )
                }
            }
        }
    }
}

@Composable
private fun PlayerSliderStyleSection(
    selectedStyle: String,
    onSelectStyle: (String) -> Unit,
    onOpenDialog: () -> Unit,
) {
    val normalizedStyle = selectedStyle.uppercase()
    val currentOption = SliderStyleOptions.firstOrNull { it.key == normalizedStyle }
        ?: SliderStyleOptions.first()

    MochiSectionLabel(text = stringResource(id = R.string.player_name))

    MochiSettingsCard(
        modifier = Modifier.mochyHighlightTarget("appearance_slider_style"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            MochiCardHeaderRow(
                title = "Player Slider Style",
                subtitle = "${currentOption.title} • ${currentOption.subtitle}",
                onClick = onOpenDialog,
            )

            PlayerSliderPreviewGrid(
                selectedStyle = normalizedStyle,
                onSelectStyle = onSelectStyle,
            )
        }
    }
}

@Composable
private fun PlayerSliderPreviewGrid(
    selectedStyle: String,
    onSelectStyle: (String) -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val infiniteTransition = rememberInfiniteTransition(label = "slider_wave_transition")
    val wavePhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1600, easing = LinearEasing),
        ),
        label = "slider_wave_phase",
    )

    MochiPreviewFrame(cornerRadius = 14.dp) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SliderStyleOptions.chunked(2).forEach { rowOptions ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    rowOptions.forEach { option ->
                        SliderStylePreviewTile(
                            option = option,
                            selected = option.key == selectedStyle,
                            wavePhase = wavePhase,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelectStyle(option.key)
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SliderStylePreviewTile(
    option: SliderStyleOption,
    selected: Boolean,
    wavePhase: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bgColor by animateColorAsState(
        targetValue = if (selected) MochiSettingsColors.Row else MochiSettingsColors.Card,
        animationSpec = tween(durationMillis = 160),
        label = "slider_tile_bg",
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) Color.White.copy(alpha = 0.24f) else MochiSettingsColors.BorderSubtle,
        animationSpec = tween(durationMillis = 160),
        label = "slider_tile_border",
    )

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = bgColor,
        border = BorderStroke(0.75.dp, borderColor),
        onClick = onClick,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(24.dp),
            ) {
                val activeColor = if (selected) MochiSettingsColors.AccentWhite else Color.White.copy(alpha = 0.72f)
                val inactiveColor = Color.White.copy(alpha = 0.16f)
                val centerY = size.height / 2f
                val padX = 6.dp.toPx()
                val usableWidth = (size.width - padX * 2f).coerceAtLeast(1f)
                val thumbX = padX + usableWidth * 0.62f

                when (option.key) {
                    "WAVY" -> {
                        val strokeW = 2.4.dp.toPx()
                        val amp = 2.6.dp.toPx()
                        val wavelength = 13.dp.toPx()
                        val wavePath = Path().apply {
                            var x = padX
                            val firstY = centerY + sin(((x - padX) / wavelength) * 2f * PI.toFloat() - wavePhase) * amp
                            moveTo(x, firstY)
                            while (x < thumbX) {
                                x = (x + 2f).coerceAtMost(thumbX)
                                val y = centerY + sin(((x - padX) / wavelength) * 2f * PI.toFloat() - wavePhase) * amp
                                lineTo(x, y)
                            }
                        }
                        drawLine(
                            color = inactiveColor,
                            start = Offset(thumbX, centerY),
                            end = Offset(padX + usableWidth, centerY),
                            strokeWidth = strokeW,
                            cap = StrokeCap.Round,
                        )
                        drawPath(
                            path = wavePath,
                            color = activeColor,
                            style = Stroke(width = strokeW, cap = StrokeCap.Round),
                        )
                        drawRoundRect(
                            color = activeColor,
                            topLeft = Offset(thumbX - 2.dp.toPx(), centerY - 6.5.dp.toPx()),
                            size = Size(4.dp.toPx(), 13.dp.toPx()),
                            cornerRadius = CornerRadius(2.dp.toPx()),
                        )
                    }
                    "THICK" -> {
                        drawLinearPreviewTrack(
                            trackHeightPx = 7.5.dp.toPx(),
                            padX = padX,
                            usableWidth = usableWidth,
                            thumbX = thumbX,
                            centerY = centerY,
                            activeColor = activeColor,
                            inactiveColor = inactiveColor,
                        )
                        drawRoundRect(
                            color = activeColor,
                            topLeft = Offset(thumbX - 2.2.dp.toPx(), centerY - 7.5.dp.toPx()),
                            size = Size(4.4.dp.toPx(), 15.dp.toPx()),
                            cornerRadius = CornerRadius(2.2.dp.toPx()),
                        )
                    }
                    "SIMPLE" -> {
                        drawLinearPreviewTrack(
                            trackHeightPx = 1.8.dp.toPx(),
                            padX = padX,
                            usableWidth = usableWidth,
                            thumbX = thumbX,
                            centerY = centerY,
                            activeColor = activeColor,
                            inactiveColor = inactiveColor,
                        )
                        drawCircle(
                            color = activeColor,
                            radius = 3.2.dp.toPx(),
                            center = Offset(thumbX, centerY),
                        )
                    }
                    else -> {
                        drawLinearPreviewTrack(
                            trackHeightPx = 3.4.dp.toPx(),
                            padX = padX,
                            usableWidth = usableWidth,
                            thumbX = thumbX,
                            centerY = centerY,
                            activeColor = activeColor,
                            inactiveColor = inactiveColor,
                        )
                        drawCircle(
                            color = activeColor,
                            radius = 5.dp.toPx(),
                            center = Offset(thumbX, centerY),
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = option.title,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontSize = 12.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    ),
                    color = if (selected) MochiSettingsColors.TextPrimary else MochiSettingsColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (selected) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(MochiSettingsColors.AccentWhite),
                    )
                }
            }
        }
    }
}

private fun DrawScope.drawLinearPreviewTrack(
    trackHeightPx: Float,
    padX: Float,
    usableWidth: Float,
    thumbX: Float,
    centerY: Float,
    activeColor: Color,
    inactiveColor: Color,
) {
    val top = centerY - trackHeightPx / 2f
    val corner = CornerRadius(trackHeightPx / 2f)
    drawRoundRect(
        color = inactiveColor,
        topLeft = Offset(padX, top),
        size = Size(usableWidth, trackHeightPx),
        cornerRadius = corner,
    )
    drawRoundRect(
        color = activeColor,
        topLeft = Offset(padX, top),
        size = Size((thumbX - padX).coerceAtLeast(0f), trackHeightPx),
        cornerRadius = corner,
    )
}

@Composable
private fun ThemeAndColorsSection(
    prefs: ApplicationPreferences,
    onEvent: (AppearancePreferencesEvent) -> Unit,
    onPalettePickerClick: () -> Unit,
    onThemeCreatorClick: () -> Unit,
) {
    MochiSectionLabel(text = "Theme & Colors")

    MochiSettingsCard(
        modifier = Modifier.mochyHighlightTarget("appearance_theme_colors"),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            MochiSwitchRow(
                title = stringResource(id = R.string.pure_black_theme),
                description = stringResource(id = R.string.pure_black_theme_desc),
                icon = NextIcons.Contrast,
                checked = prefs.pureBlack,
                onToggle = { onEvent(AppearancePreferencesEvent.TogglePureBlack) },
            )
            MochiRowDivider()

            MochiSwitchRow(
                title = stringResource(id = R.string.premium_mesh_background),
                description = stringResource(id = R.string.premium_mesh_background_desc),
                icon = Icons.Rounded.AutoAwesome,
                checked = prefs.enableMeshBackground,
                onToggle = { onEvent(AppearancePreferencesEvent.ToggleEnableMeshBackground) },
            )
            MochiRowDivider()

            MochiSwitchRow(
                title = "System Font",
                description = "Use device default typeface for menus and controls",
                icon = NextIcons.Font,
                checked = prefs.useSystemFont,
                onToggle = { onEvent(AppearancePreferencesEvent.ToggleUseSystemFont) },
            )
            MochiRowDivider()

            MochiSwitchRow(
                title = stringResource(id = R.string.dynamic_theme),
                description = stringResource(id = R.string.dynamic_theme_description),
                icon = Icons.Rounded.ColorLens,
                checked = prefs.useDynamicColors,
                onToggle = { onEvent(AppearancePreferencesEvent.ToggleUseDynamicColors) },
            )
            MochiRowDivider()

            MochiSwitchRow(
                title = stringResource(id = R.string.high_contrast_dark_theme),
                description = stringResource(id = R.string.high_contrast_dark_theme_desc),
                icon = NextIcons.DarkMode,
                checked = prefs.useHighContrastDarkTheme,
                onToggle = { onEvent(AppearancePreferencesEvent.ToggleUseHighContrastDarkTheme) },
            )
            MochiRowDivider()

            MochiNavigationRow(
                title = "Color Palette",
                description = "Choose obsidian monochrome or custom accent palette",
                icon = Icons.Rounded.Palette,
                onClick = onPalettePickerClick,
            )
            MochiRowDivider()

            MochiNavigationRow(
                title = "Theme Creator",
                description = "Craft and export your own custom color theme",
                icon = Icons.Rounded.Brush,
                onClick = onThemeCreatorClick,
            )
        }
    }
}

@Composable
private fun MochiCardHeaderRow(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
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
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
                color = MochiSettingsColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            painter = painterResource(id = R.drawable.mochy_chevron_right),
            contentDescription = null,
            tint = MochiSettingsColors.TextMuted,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun MochiSwitchRow(
    title: String,
    description: String,
    icon: ImageVector,
    checked: Boolean,
    onToggle: () -> Unit,
) {
    MochiSettingRow(
        title = title,
        description = description,
        icon = icon,
        onClick = onToggle,
        trailing = {
            MochiSwitch(
                checked = checked,
                onCheckedChange = { onToggle() },
            )
        },
    )
}

@Composable
private fun MochiNavigationRow(
    title: String,
    description: String,
    icon: ImageVector,
    onClick: () -> Unit,
) {
    MochiSettingRow(
        title = title,
        description = description,
        icon = icon,
        onClick = onClick,
        trailing = {
            Icon(
                painter = painterResource(id = R.drawable.mochy_chevron_right),
                contentDescription = null,
                tint = MochiSettingsColors.TextMuted,
                modifier = Modifier.size(18.dp),
            )
        },
    )
}

@Composable
private fun MochiSettingRow(
    title: String,
    description: String,
    icon: ImageVector,
    onClick: () -> Unit,
    trailing: @Composable () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(MochiSettingsColors.IconBadge)
                .border(0.65.dp, MochiSettingsColors.BorderSubtle, RoundedCornerShape(11.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MochiSettingsColors.TextPrimary,
                modifier = Modifier.size(19.dp),
            )
        }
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
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontSize = 12.5.sp,
                    lineHeight = 16.sp,
                ),
                color = MochiSettingsColors.TextSecondary,
            )
        }
        trailing()
    }
}

@Composable
private fun MochiRowDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = 68.dp, end = 16.dp),
        thickness = 0.6.dp,
        color = MochiSettingsColors.Divider,
    )
}

@Composable
private fun AppearanceDialogs(
    uiState: AppearancePreferencesUiState,
    showRestartDialog: Boolean,
    onDismissRestartDialog: () -> Unit,
    onSelectNavigationBarStyle: (String) -> Unit,
    onEvent: (AppearancePreferencesEvent) -> Unit,
) {
    val activeDialog = uiState.showDialog
    if (activeDialog != null) {
        when (activeDialog) {
            AppearancePreferenceDialog.Theme -> Unit
            AppearancePreferenceDialog.SliderStyle -> {
                OptionsDialog(
                    text = "Player Slider Style",
                    onDismissClick = { onEvent(AppearancePreferencesEvent.ShowDialog(null)) },
                    options = {
                        items(SliderStyleOptions) { option ->
                            RadioTextButton(
                                text = option.title,
                                selected = option.key == uiState.preferences.playerSliderStyle.uppercase(),
                                onClick = {
                                    onEvent(AppearancePreferencesEvent.UpdatePlayerSliderStyle(option.key))
                                    onEvent(AppearancePreferencesEvent.ShowDialog(null))
                                },
                            )
                        }
                    },
                )
            }
            AppearancePreferenceDialog.NavigationBarStyle -> {
                OptionsDialog(
                    text = "Navigation Bar Style",
                    onDismissClick = { onEvent(AppearancePreferencesEvent.ShowDialog(null)) },
                    options = {
                        items(NavStyleOptions) { option ->
                            RadioTextButton(
                                text = option.title,
                                selected = option.key == uiState.preferences.navigationBarStyle,
                                onClick = {
                                    onSelectNavigationBarStyle(option.key)
                                    onEvent(AppearancePreferencesEvent.ShowDialog(null))
                                },
                            )
                        }
                    },
                )
            }
        }
    }

    if (showRestartDialog) {
        val context = LocalContext.current
        AlertDialog(
            onDismissRequest = onDismissRestartDialog,
            containerColor = MochiSettingsColors.CardElevated,
            titleContentColor = MochiSettingsColors.TextPrimary,
            textContentColor = MochiSettingsColors.TextSecondary,
            title = {
                Text(
                    text = "Restart App to Apply Style",
                    fontWeight = FontWeight.Bold,
                )
            },
            text = {
                Text(
                    text = "Krypton Player needs to restart for the new navigation bar layout to take effect cleanly.",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDismissRestartDialog()
                        restartApp(context)
                    },
                ) {
                    Text(
                        text = "Restart Now",
                        fontWeight = FontWeight.Bold,
                        color = MochiSettingsColors.AccentWhite,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissRestartDialog) {
                    Text(
                        text = "Later",
                        color = MochiSettingsColors.TextSecondary,
                    )
                }
            },
        )
    }
}

@PreviewLightDark
@Composable
private fun AppearancePreferencesScreenPreview() {
    KryptonPlayerTheme {
        AppearancePreferencesContent(
            uiState = AppearancePreferencesUiState(),
            onEvent = {},
        )
    }
}

private fun restartApp(context: Context) {
    try {
        val packageManager = context.packageManager
        val intent = packageManager.getLaunchIntentForPackage(context.packageName)
        val componentName = intent?.component
        val restartIntent = Intent.makeRestartActivityTask(componentName)
        context.startActivity(restartIntent)
        Runtime.getRuntime().exit(0)
    } catch (_: Exception) {
        val intent = context.packageManager.getLaunchIntentForPackage(context.packageName)
        intent?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        context.startActivity(intent)
        Runtime.getRuntime().exit(0)
    }
}
