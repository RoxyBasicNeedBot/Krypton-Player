/*
 * Appearance & Customisation screen ported and adapted from
 * Mochy Music v10.4.0 (commit 5812043e), GPL-3.0:
 *   https://github.com/realidkroo/Mochy-Music
 *   - ui/screens/gesture/GestureScreen.kt (CustomisationScreen)
 *   - ui/screens/gesture/CustomisationCards.kt
 *   - ui/screens/gesture/CustomisationEffects.kt
 *   - ui/screens/gesture/CustomisationPreviews.kt
 *   - ui/screens/gesture/CustomisationFont.kt
 *
 * Licensed under the GNU General Public License v3.0 (GPL-3.0).
 */
package dev.roxy.kryptonplayer.settings.screens.appearance

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.roxy.kryptonplayer.core.model.ApplicationPreferences
import dev.roxy.kryptonplayer.core.ui.R
import dev.roxy.kryptonplayer.core.ui.components.MochiSettingsColors
import dev.roxy.kryptonplayer.core.ui.components.MochiSwitch
import dev.roxy.kryptonplayer.core.ui.components.RadioTextButton
import dev.roxy.kryptonplayer.core.ui.components.mochyHighlightTarget
import dev.roxy.kryptonplayer.core.ui.components.mochyItemPress
import dev.roxy.kryptonplayer.core.ui.theme.JioHotstarFontFamily
import dev.roxy.kryptonplayer.core.ui.theme.KryptonPlayerTheme
import dev.roxy.kryptonplayer.core.ui.theme.PremiumMeshBackground
import dev.roxy.kryptonplayer.feature.settings.R as SettingsR
import dev.roxy.kryptonplayer.settings.composables.OptionsDialog
import dev.roxy.kryptonplayer.settings.composables.settings.MochyBareSliderCard
import dev.roxy.kryptonplayer.settings.composables.settings.MochyCustomiseCardTitle
import dev.roxy.kryptonplayer.settings.composables.settings.MochyCustomisePreviewFrame
import dev.roxy.kryptonplayer.settings.composables.settings.MochyCustomiseSegmented
import dev.roxy.kryptonplayer.settings.composables.settings.MochyCustomiseTextInset
import dev.roxy.kryptonplayer.settings.composables.settings.MochyLabBackButton
import dev.roxy.kryptonplayer.settings.composables.settings.MochyPreviewWidth
import dev.roxy.kryptonplayer.settings.composables.settings.MochySettingsSection
import dev.roxy.kryptonplayer.settings.composables.settings.MochySubColors
import dev.roxy.kryptonplayer.settings.composables.settings.MochySubPageMargin
import dev.roxy.kryptonplayer.settings.composables.settings.MochySubSearchBar
import dev.roxy.kryptonplayer.settings.composables.settings.mochyCaptionStyle
import dev.roxy.kryptonplayer.settings.composables.settings.mochyCardLabelStyle
import dev.roxy.kryptonplayer.settings.composables.settings.mochyCardValueStyle
import dev.roxy.kryptonplayer.settings.composables.settings.mochyLinkEntry
import dev.roxy.kryptonplayer.settings.composables.settings.mochySwitchEntry
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val NAV_STYLE_CURVED_DOCK = "CURVED_DOCK"
private const val NAV_STYLE_FLOATING_GLASS = "FLOATING_GLASS"
private const val MIN_BLUR_PX = 8f
private const val MAX_BLUR_PX = 64f
private const val DEFAULT_BLUR_PX = 36f
private val PageMaxWidth = 680.dp
private val LandscapePageMaxWidth = 1080.dp
private val CardShape = RoundedCornerShape(22.dp)
private val CardHeight = 187.dp
private val BlurPreviewWidth = 108.dp
private val PreviewArt = Brush.linearGradient(
    listOf(Color(0xFFF28BA8), Color(0xFF8C9EF2), Color(0xFFF2A46B)),
)
private val PreviewTile = Brush.linearGradient(
    listOf(Color(0xFF6BD9C4), Color(0xFFB98CF2)),
)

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
        title = "Curved Dock",
        subtitle = "Anchored obsidian bar",
    ),
    NavStyleOption(
        key = NAV_STYLE_FLOATING_GLASS,
        title = "Floating Pill",
        subtitle = "Hovering glass capsule",
    ),
)

private val SliderStyleOptions = listOf(
    SliderStyleOption(key = "STANDARD", title = "Standard", subtitle = "Classic seekbar"),
    SliderStyleOption(key = "WAVY", title = "Wavy", subtitle = "Fluid animated track"),
    SliderStyleOption(key = "THICK", title = "Thick", subtitle = "Bold capsule bar"),
    SliderStyleOption(key = "SIMPLE", title = "Simple", subtitle = "Minimal slim line"),
)

private enum class CustomiseSection(val title: String, val words: String) {
    FONT("Font", "font typeface system inter typography text"),
    BLUR("Blur", "blur glass frosted chrome strength radius quality"),
    NAV_BAR("Navigation Bar", "navigation bar dock pill bottom floating curved"),
    SEEKBAR("Slider Styles", "slider seekbar wavy thick simple standard progress"),
    PURE_BLACK("Pure Black", "pure black amoled oled dark contrast surface"),
    THEME_MORE("Theme & Colors", "theme colors dynamic palette creator mesh high contrast"),
    ;

    fun matches(query: String): Boolean {
        val terms = query.trim().lowercase().split(' ').filter { it.isNotBlank() }
        if (terms.isEmpty()) return true
        val haystack = "$title $words".lowercase()
        return terms.all { it in haystack }
    }
}

private data class SpecimenLook(
    val family: FontFamily,
    val weight: FontWeight = FontWeight.Bold,
    val style: FontStyle = FontStyle.Normal,
)

private val FontSpecimens = listOf(
    SpecimenLook(JioHotstarFontFamily, FontWeight.Bold, FontStyle.Normal),
    SpecimenLook(FontFamily.Serif, FontWeight.Bold, FontStyle.Italic),
    SpecimenLook(FontFamily.Monospace, FontWeight.Normal, FontStyle.Normal),
    SpecimenLook(JioHotstarFontFamily, FontWeight.Light, FontStyle.Normal),
    SpecimenLook(FontFamily.Default, FontWeight.Bold, FontStyle.Normal),
)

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
    var query by rememberSaveable { mutableStateOf("") }
    var showRestartDialog by rememberSaveable { mutableStateOf(false) }

    val selectNavStyle: (String) -> Unit = { styleKey ->
        if (styleKey != prefs.navigationBarStyle) {
            onEvent(AppearancePreferencesEvent.UpdateNavigationBarStyle(styleKey))
            showRestartDialog = true
        }
    }

    val shown = remember(query) { CustomiseSection.entries.filter { it.matches(query) } }
    val config = LocalConfiguration.current
    val landscape = config.screenWidthDp > config.screenHeightDp && config.screenWidthDp >= 600
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val cutout = WindowInsets.displayCutout.asPaddingValues()
    val layoutDir = LocalLayoutDirection.current
    val startCutout = if (layoutDir == androidx.compose.ui.unit.LayoutDirection.Ltr) {
        cutout.calculateLeftPadding(layoutDir)
    } else {
        cutout.calculateRightPadding(layoutDir)
    }
    val endCutout = if (layoutDir == androidx.compose.ui.unit.LayoutDirection.Ltr) {
        cutout.calculateRightPadding(layoutDir)
    } else {
        cutout.calculateLeftPadding(layoutDir)
    }
    val listState = rememberLazyListState()
    val pageTitle = stringResource(id = R.string.appearance_name)

    PremiumMeshBackground(enabled = prefs.enableMeshBackground) {
        Box(
            contentAlignment = Alignment.TopCenter,
            modifier = Modifier
                .fillMaxSize()
                .background(if (prefs.enableMeshBackground) Color.Transparent else MochySubColors.Canvas),
        ) {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(
                    start = startCutout + MochySubPageMargin,
                    end = endCutout + MochySubPageMargin,
                    top = statusTop + if (landscape) 12.dp else 18.dp,
                    bottom = 40.dp,
                ),
                modifier = Modifier
                    .widthIn(max = if (landscape) LandscapePageMaxWidth else PageMaxWidth)
                    .fillMaxSize()
                    .navigationBarsPadding(),
            ) {
                item(key = "customise_header") {
                    if (landscape) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            MochyLabBackButton(onBack = onNavigateUp)
                            Text(
                                text = pageTitle,
                                style = TextStyle(
                                    fontFamily = JioHotstarFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 26.sp,
                                    lineHeight = 30.sp,
                                    letterSpacing = (-0.04).em,
                                    color = Color.White,
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(modifier = Modifier.weight(1f))
                            Box(
                                modifier = Modifier
                                    .widthIn(max = 320.dp)
                                    .fillMaxWidth(),
                            ) {
                                MochySubSearchBar(
                                    query = query,
                                    onQueryChange = { query = it },
                                    placeholder = "Search appearance...",
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(16.dp))
                    } else {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            MochyLabBackButton(onBack = onNavigateUp)
                            Spacer(modifier = Modifier.height(14.dp))
                            Text(
                                text = pageTitle,
                                style = TextStyle(
                                    fontFamily = JioHotstarFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 34.sp,
                                    lineHeight = 38.sp,
                                    letterSpacing = (-0.04).em,
                                    color = Color.White,
                                ),
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                            MochySubSearchBar(
                                query = query,
                                onQueryChange = { query = it },
                                placeholder = "Search appearance...",
                            )
                            Spacer(modifier = Modifier.height(18.dp))
                        }
                    }
                }

                if (shown.isEmpty()) {
                    item(key = "customise_empty") {
                        Text(
                            text = "Nothing matches \"$query\"",
                            fontFamily = JioHotstarFontFamily,
                            fontSize = 15.sp,
                            color = Color.White.copy(alpha = 0.6f),
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 14.dp),
                        )
                    }
                } else if (landscape && shown.size > 1) {
                    val pairs = shown.chunked(2)
                    itemsIndexed(items = pairs, key = { _, pair -> "pair_${pair[0].name}" }) { rowIndex, pair ->
                        Column(modifier = Modifier.fillMaxWidth()) {
                            if (rowIndex > 0) SectionRule()
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(20.dp),
                                verticalAlignment = Alignment.Top,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Box(modifier = Modifier.weight(1f)) {
                                    RenderCustomiseSection(
                                        section = pair[0],
                                        prefs = prefs,
                                        bleedPager = false,
                                        onEvent = onEvent,
                                        onSelectNavStyle = selectNavStyle,
                                        onPalettePickerClick = onPalettePickerClick,
                                        onThemeCreatorClick = onThemeCreatorClick,
                                    )
                                }
                                if (pair.size > 1) {
                                    Box(modifier = Modifier.weight(1f)) {
                                        RenderCustomiseSection(
                                            section = pair[1],
                                            prefs = prefs,
                                            bleedPager = false,
                                            onEvent = onEvent,
                                            onSelectNavStyle = selectNavStyle,
                                            onPalettePickerClick = onPalettePickerClick,
                                            onThemeCreatorClick = onThemeCreatorClick,
                                        )
                                    }
                                } else {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                } else {
                    itemsIndexed(items = shown, key = { _, s -> s.name }) { index, section ->
                        Column(modifier = Modifier.fillMaxWidth()) {
                            if (index > 0) SectionRule()
                            RenderCustomiseSection(
                                section = section,
                                prefs = prefs,
                                bleedPager = !landscape,
                                onEvent = onEvent,
                                onSelectNavStyle = selectNavStyle,
                                onPalettePickerClick = onPalettePickerClick,
                                onThemeCreatorClick = onThemeCreatorClick,
                            )
                        }
                    }
                }
            }
        }

        AppearanceDialogs(
            uiState = uiState,
            showRestartDialog = showRestartDialog,
            onDismissRestartDialog = { showRestartDialog = false },
            onSelectNavigationBarStyle = selectNavStyle,
            onEvent = onEvent,
        )
    }
}

@Composable
private fun SectionRule() {
    HorizontalDivider(
        modifier = Modifier.padding(vertical = 20.dp),
        thickness = 0.6.dp,
        color = Color.White.copy(alpha = 0.08f),
    )
}

@Composable
private fun RenderCustomiseSection(
    section: CustomiseSection,
    prefs: ApplicationPreferences,
    bleedPager: Boolean,
    onEvent: (AppearancePreferencesEvent) -> Unit,
    onSelectNavStyle: (String) -> Unit,
    onPalettePickerClick: () -> Unit,
    onThemeCreatorClick: () -> Unit,
) {
    when (section) {
        CustomiseSection.FONT -> FontCustomiseCard(
            useSystemFont = prefs.useSystemFont,
            onToggle = { onEvent(AppearancePreferencesEvent.ToggleUseSystemFont) },
        )
        CustomiseSection.BLUR -> BlurCustomiseSection(
            prefs = prefs,
            onEvent = onEvent,
        )
        CustomiseSection.NAV_BAR -> StylePagerSection(
            category = "Navigation Bar",
            caption = "Swipe to browse · tap a card to apply (restarts app)",
            styles = NavStyleOptions,
            selected = NavStyleOptions.firstOrNull { it.key == prefs.navigationBarStyle } ?: NavStyleOptions.first(),
            nameOf = { it.title },
            onSelect = { onSelectNavStyle(it.key) },
            bleedMargin = if (bleedPager) MochySubPageMargin else 0.dp,
            highlightKey = "appearance_nav_style",
        ) { option ->
            NavStylePhonePreview(styleKey = option.key)
        }
        CustomiseSection.SEEKBAR -> {
            val wavePhase = rememberWavePhase()
            val current = SliderStyleOptions.firstOrNull {
                it.key.equals(prefs.playerSliderStyle, ignoreCase = true)
            } ?: SliderStyleOptions.first()
            StylePagerSection(
                category = "Slider Styles",
                caption = "Swipe to preview · tap a style to use it in the player",
                styles = SliderStyleOptions,
                selected = current,
                nameOf = { it.title },
                onSelect = { onEvent(AppearancePreferencesEvent.UpdatePlayerSliderStyle(it.key)) },
                bleedMargin = if (bleedPager) MochySubPageMargin else 0.dp,
                highlightKey = "appearance_slider_style",
            ) { option ->
                SliderStylePhonePreview(styleKey = option.key, wavePhase = wavePhase)
            }
        }
        CustomiseSection.PURE_BLACK -> PureBlackCard(
            pureBlack = prefs.pureBlack,
            onToggle = { onEvent(AppearancePreferencesEvent.TogglePureBlack) },
        )
        CustomiseSection.THEME_MORE -> ThemeExtrasSection(
            prefs = prefs,
            onEvent = onEvent,
            onPalettePickerClick = onPalettePickerClick,
            onThemeCreatorClick = onThemeCreatorClick,
        )
    }
}

/**
 * Verbatim Mochy Music v10.4.0 `CustomisationFont.kt` animated "Aa" specimen card,
 * wired directly to [ApplicationPreferences.useSystemFont].
 */
@Composable
private fun FontCustomiseCard(
    useSystemFont: Boolean,
    onToggle: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    var step by remember { mutableIntStateOf(0) }

    LaunchedEffect(useSystemFont) {
        if (useSystemFont) return@LaunchedEffect
        while (true) {
            delay(1800L)
            step = (step + 1) % FontSpecimens.size
        }
    }

    val look = if (useSystemFont) {
        SpecimenLook(FontFamily.Default, FontWeight.Bold, FontStyle.Normal)
    } else {
        FontSpecimens[step % FontSpecimens.size]
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .mochyItemPress(interaction, pressedScale = 0.98f)
            .clip(CardShape)
            .background(MochySubColors.LabCard)
            .clickable(interactionSource = interaction, indication = null) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onToggle()
            }
            .padding(horizontal = MochyCustomiseTextInset, vertical = 20.dp),
    ) {
        Box(
            contentAlignment = Alignment.CenterStart,
            modifier = Modifier
                .width(92.dp)
                .height(62.dp),
        ) {
            AnimatedContent(
                targetState = look,
                transitionSpec = {
                    (fadeIn(tween(300)) + slideInVertically(tween(300)) { it / 4 }) togetherWith
                        (fadeOut(tween(220)) + slideOutVertically(tween(220)) { -it / 4 })
                },
                label = "appearance_font_aa",
            ) { current ->
                Text(
                    text = "Aa",
                    style = TextStyle(
                        fontFamily = current.family,
                        fontWeight = current.weight,
                        fontStyle = current.style,
                        fontSize = 50.sp,
                        lineHeight = 54.sp,
                        letterSpacing = (-0.04).em,
                        color = Color.White,
                    ),
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
        Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "App font",
                style = mochyCardLabelStyle().copy(fontSize = 16.sp, lineHeight = 20.sp),
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = if (useSystemFont) "Device system default" else "Inter (Krypton default)",
                style = mochyCaptionStyle().copy(fontSize = 12.sp),
                color = Color.White.copy(alpha = 0.55f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(modifier = Modifier.width(10.dp))
        MochiSwitch(
            checked = !useSystemFont,
            onCheckedChange = { onToggle() },
        )
    }
}

/**
 * Verbatim Mochy Music v10.4.0 `CustomisationEffects.BlurSection`.
 */
@Composable
private fun BlurCustomiseSection(
    prefs: ApplicationPreferences,
    onEvent: (AppearancePreferencesEvent) -> Unit,
) {
    val blurOn = !prefs.disableBlur
    val strength = prefs.blurRadius.coerceIn(MIN_BLUR_PX, MAX_BLUR_PX)
    val changed = prefs.disableBlur || abs(strength - DEFAULT_BLUR_PX) >= 0.5f
    val haptic = LocalHapticFeedback.current
    var lastTick by remember { mutableIntStateOf((strength / 8f).roundToInt()) }

    val presetStops = listOf(16f, 36f, 56f)
    val presetIdx = presetStops.indices.minByOrNull { abs(presetStops[it] - strength) } ?: 1

    Column(modifier = Modifier.fillMaxWidth()) {
        MochyEffectCard(
            title = "Blur",
            checked = blurOn,
            onCheckedChange = { onEvent(AppearancePreferencesEvent.ToggleDisableBlur) },
            canReset = changed,
            onReset = {
                if (prefs.disableBlur) onEvent(AppearancePreferencesEvent.ToggleDisableBlur)
                onEvent(AppearancePreferencesEvent.UpdateBlurRadius(DEFAULT_BLUR_PX))
                lastTick = (DEFAULT_BLUR_PX / 8f).roundToInt()
            },
            previewWidth = BlurPreviewWidth,
            modifier = Modifier.mochyHighlightTarget("appearance_blur", cornerRadius = 22.dp),
            preview = { BlurLivePreview(blurOn = blurOn, radiusPx = strength) },
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(top = 6.dp),
            ) {
                Text(
                    text = "Frosted headers, docks & dialogs",
                    style = mochyCaptionStyle(),
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(MochySubColors.LabRow)
                        .padding(horizontal = 10.dp, vertical = 9.dp),
                ) {
                    Text(
                        text = "Preset",
                        style = TextStyle(
                            fontFamily = JioHotstarFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.sp,
                            color = Color.White,
                        ),
                    )
                    Spacer(modifier = Modifier.height(7.dp))
                    MochyCustomiseSegmented(
                        options = listOf("Soft", "Balanced", "Heavy"),
                        selectedIndex = presetIdx,
                        enabled = blurOn,
                        onSelect = { idx ->
                            val target = presetStops[idx]
                            if (!blurOn) onEvent(AppearancePreferencesEvent.ToggleDisableBlur)
                            onEvent(AppearancePreferencesEvent.UpdateBlurRadius(target))
                        },
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(11.dp))
        MochyBareSliderCard(
            title = "Blur strength",
            valueText = "${strength.roundToInt()}px",
            startLabel = "${MIN_BLUR_PX.roundToInt()}px",
            endLabel = "${MAX_BLUR_PX.roundToInt()}px",
            fraction = (strength - MIN_BLUR_PX) / (MAX_BLUR_PX - MIN_BLUR_PX),
            enabled = blurOn,
            onFractionChange = { f ->
                val next = MIN_BLUR_PX + f * (MAX_BLUR_PX - MIN_BLUR_PX)
                val tick = (next / 8f).roundToInt()
                if (tick != lastTick) {
                    lastTick = tick
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
                onEvent(AppearancePreferencesEvent.UpdateBlurRadius(next))
            },
        )
    }
}

@Composable
private fun PureBlackCard(
    pureBlack: Boolean,
    onToggle: () -> Unit,
) {
    MochyEffectCard(
        title = "Pure Black",
        checked = pureBlack,
        onCheckedChange = { onToggle() },
        value = if (pureBlack) "OLED" else "Obsidian",
        preview = { PureBlackPhonePreview(pureBlack = pureBlack) },
    ) {
        Text(
            text = if (pureBlack) {
                "True #000000 pixels turned off on OLED displays"
            } else {
                "Soft matte charcoal surface layers"
            },
            style = mochyCaptionStyle(),
        )
    }
}

@Composable
private fun ThemeExtrasSection(
    prefs: ApplicationPreferences,
    onEvent: (AppearancePreferencesEvent) -> Unit,
    onPalettePickerClick: () -> Unit,
    onThemeCreatorClick: () -> Unit,
) {
    MochySettingsSection(
        title = "Theme & Colors",
        modifier = Modifier.mochyHighlightTarget("appearance_theme_colors", cornerRadius = 28.dp),
        items = listOf(
            mochySwitchEntry(
                key = "High contrast dark",
                title = stringResource(id = R.string.high_contrast_dark_theme),
                description = stringResource(id = R.string.high_contrast_dark_theme_desc),
                iconRes = SettingsR.drawable.mochy10_bedtime,
                keywords = "contrast dark amoled",
                checked = prefs.useHighContrastDarkTheme,
                onCheckedChange = { onEvent(AppearancePreferencesEvent.ToggleUseHighContrastDarkTheme) },
            ),
            mochySwitchEntry(
                key = "Mesh background",
                title = stringResource(id = R.string.premium_mesh_background),
                description = stringResource(id = R.string.premium_mesh_background_desc),
                iconRes = SettingsR.drawable.mochy10_gradient,
                keywords = "mesh gradient glow backdrop",
                checked = prefs.enableMeshBackground,
                onCheckedChange = { onEvent(AppearancePreferencesEvent.ToggleEnableMeshBackground) },
            ),
            mochySwitchEntry(
                key = "Dynamic colors",
                title = stringResource(id = R.string.dynamic_theme),
                description = stringResource(id = R.string.dynamic_theme_description),
                iconRes = SettingsR.drawable.mochy10_palette,
                keywords = "material you wallpaper dynamic",
                checked = prefs.useDynamicColors,
                onCheckedChange = { onEvent(AppearancePreferencesEvent.ToggleUseDynamicColors) },
            ),
            mochyLinkEntry(
                key = "Color palette",
                title = "Color palette",
                value = "Monochrome obsidian or custom accent",
                iconRes = SettingsR.drawable.mochy10_discover_tune,
                keywords = "accent swatch palette",
                onClick = onPalettePickerClick,
            ),
            mochyLinkEntry(
                key = "Theme creator",
                title = "Theme creator",
                value = "Craft and export custom theme tokens",
                iconRes = SettingsR.drawable.mochy10_edit,
                keywords = "custom create export theme",
                onClick = onThemeCreatorClick,
            ),
        ),
    )
}

/**
 * Verbatim Mochy Music v10.4.0 `EffectCard` (`187.dp` `#18181A`, switch top-right,
 * peeking phone frame on right, optional large bold value bottom-left).
 */
@Composable
private fun MochyEffectCard(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    value: String? = null,
    previewWidth: Dp = MochyPreviewWidth,
    canReset: Boolean = false,
    onReset: (() -> Unit)? = null,
    preview: @Composable BoxScope.() -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(CardHeight)
            .clip(CardShape)
            .background(MochySubColors.LabCard),
    ) {
        MochyCustomisePreviewFrame(
            modifier = Modifier.align(Alignment.BottomEnd),
            width = previewWidth,
            top = 56.dp,
            content = preview,
        )
        MochyCustomiseCardTitle(title = title, canReset = canReset, onReset = onReset)
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 16.dp, end = 18.dp),
        ) {
            MochiSwitch(checked = checked, onCheckedChange = onCheckedChange)
        }
        Column(
            modifier = Modifier.padding(
                start = MochyCustomiseTextInset,
                top = 52.dp,
                end = previewWidth + 28.dp,
            ),
            content = content,
        )
        if (value != null) {
            Text(
                text = value,
                style = mochyCardValueStyle(),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = MochyCustomiseTextInset, bottom = 22.dp),
            )
        }
    }
}

/**
 * Verbatim Mochy Music v10.4.0 `StylePagerSection`: swipeable horizontal cards peeking
 * the next style from the right, active card outlined in crisp white.
 */
@Composable
private fun <T> StylePagerSection(
    category: String,
    caption: String,
    styles: List<T>,
    selected: T,
    nameOf: (T) -> String,
    onSelect: (T) -> Unit,
    bleedMargin: Dp,
    highlightKey: String? = null,
    preview: @Composable BoxScope.(T) -> Unit,
) {
    val pagerState = rememberPagerState(initialPage = styles.indexOf(selected).coerceAtLeast(0)) { styles.size }
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val highlightMod = highlightKey?.let { Modifier.mochyHighlightTarget(it, cornerRadius = 22.dp) } ?: Modifier

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(highlightMod),
    ) {
        HorizontalPager(
            state = pagerState,
            contentPadding = PaddingValues(start = bleedMargin, end = bleedMargin + 18.dp),
            pageSpacing = 14.dp,
            modifier = Modifier.fillMaxWidth(),
        ) { page ->
            val style = styles[page]
            val isPicked = style == selected
            val ring by animateColorAsState(
                targetValue = if (isPicked) Color.White.copy(alpha = 0.9f) else Color.Transparent,
                animationSpec = tween(200),
                label = "style_card_ring",
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(CardHeight)
                    .clip(CardShape)
                    .background(MochySubColors.LabCard)
                    .border(1.6.dp, ring, CardShape)
                    .clickable {
                        if (!isPicked) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelect(style)
                        }
                        if (pagerState.currentPage != page) {
                            scope.launch { pagerState.animateScrollToPage(page) }
                        }
                    },
            ) {
                MochyCustomisePreviewFrame(
                    modifier = Modifier.align(Alignment.BottomEnd),
                    top = 22.dp,
                ) {
                    preview(style)
                }
                Text(
                    text = category,
                    style = mochyCardLabelStyle(),
                    color = Color.White.copy(alpha = 0.72f),
                    modifier = Modifier.padding(start = MochyCustomiseTextInset, top = MochyCustomiseTextInset),
                )
                Text(
                    text = nameOf(style),
                    style = mochyCardValueStyle().copy(fontSize = 26.sp, lineHeight = 28.sp),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = MochyCustomiseTextInset, end = MochyPreviewWidth + 24.dp, bottom = 22.dp),
                )
            }
        }
        Text(
            text = caption,
            style = mochyCaptionStyle(),
            color = Color.White.copy(alpha = 0.45f),
            modifier = Modifier.padding(start = 2.dp, top = 10.dp),
        )
    }
}

@Composable
private fun BlurLivePreview(blurOn: Boolean, radiusPx: Float) {
    val blurDp by animateDpAsState(
        targetValue = if (blurOn) (radiusPx * 0.22f).dp else 0.dp,
        animationSpec = tween(160),
        label = "customise_blur_dp",
    )
    Box(modifier = Modifier.fillMaxSize()) {
        val page: @Composable (Modifier) -> Unit = { m ->
            Canvas(modifier = m) {
                drawRect(MochySubColors.FrameFill)
                val side = 8.dp.toPx()
                drawRoundRect(
                    brush = PreviewArt,
                    topLeft = Offset(side, 6.dp.toPx()),
                    size = Size(size.width - side * 2, 54.dp.toPx()),
                    cornerRadius = CornerRadius(8.dp.toPx()),
                )
                var y = 68.dp.toPx()
                repeat(3) { row ->
                    if (row == 1) {
                        drawRoundRect(
                            brush = PreviewTile,
                            topLeft = Offset(side, y),
                            size = Size(13.dp.toPx(), 13.dp.toPx()),
                            cornerRadius = CornerRadius(3.dp.toPx()),
                        )
                    } else {
                        drawRoundRect(
                            color = MochySubColors.Bone,
                            topLeft = Offset(side, y),
                            size = Size(13.dp.toPx(), 13.dp.toPx()),
                            cornerRadius = CornerRadius(3.dp.toPx()),
                        )
                    }
                    drawRoundRect(
                        color = MochySubColors.Ink.copy(alpha = 0.65f),
                        topLeft = Offset(side + 17.dp.toPx(), y + 2.dp.toPx()),
                        size = Size(34.dp.toPx(), 4.dp.toPx()),
                        cornerRadius = CornerRadius(2.dp.toPx()),
                    )
                    drawRoundRect(
                        color = MochySubColors.BoneDim,
                        topLeft = Offset(side + 17.dp.toPx(), y + 8.dp.toPx()),
                        size = Size(22.dp.toPx(), 3.dp.toPx()),
                        cornerRadius = CornerRadius(1.5.dp.toPx()),
                    )
                    y += 19.dp.toPx()
                }
            }
        }
        page(Modifier.fillMaxSize())
        if (blurOn && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && blurDp > 0.dp) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(34.dp)
                    .align(Alignment.TopCenter)
                    .clip(RoundedCornerShape(topStart = 15.dp, topEnd = 15.dp))
                    .blur(blurDp, BlurredEdgeTreatment.Rectangle),
            ) {
                page(Modifier.fillMaxSize())
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .height(30.dp)
                .background(Color.Black.copy(alpha = if (blurOn) 0.25f else 0.72f))
                .padding(horizontal = 9.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .background(MochySubColors.Ink.copy(alpha = 0.75f), CircleShape),
            )
            Spacer(modifier = Modifier.weight(1f))
            Box(
                modifier = Modifier
                    .size(width = 18.dp, height = 4.dp)
                    .background(MochySubColors.Ink.copy(alpha = 0.7f), CircleShape),
            )
        }
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 22.dp)
                .size(width = 66.dp, height = 16.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = if (blurOn) 0.22f else 0.14f))
                .border(0.6.dp, Color.White.copy(alpha = 0.22f), CircleShape),
        )
    }
}

@Composable
private fun NavStylePhonePreview(styleKey: String) {
    val isFloating = styleKey == NAV_STYLE_FLOATING_GLASS
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = 14.dp, start = 10.dp, end = 10.dp, bottom = 14.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(66.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(Brush.verticalGradient(listOf(Color(0xFF636365), Color(0xFF3A3A3C)))),
        )
        Spacer(modifier = Modifier.height(8.dp))
        Box(
            modifier = Modifier
                .size(width = 58.dp, height = 5.dp)
                .background(MochySubColors.Ink, CircleShape),
        )
        Spacer(modifier = Modifier.height(4.dp))
        Box(
            modifier = Modifier
                .size(width = 36.dp, height = 4.dp)
                .background(MochySubColors.Bone, CircleShape),
        )
        Spacer(modifier = Modifier.weight(1f))
        Row(
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = if (isFloating) 8.dp else 0.dp)
                .height(if (isFloating) 22.dp else 26.dp)
                .clip(if (isFloating) CircleShape else RoundedCornerShape(8.dp))
                .background(
                    if (isFloating) Color.White.copy(alpha = 0.18f) else Color(0xFF141518),
                )
                .border(
                    width = 0.6.dp,
                    color = Color.White.copy(alpha = if (isFloating) 0.28f else 0.1f),
                    shape = if (isFloating) CircleShape else RoundedCornerShape(8.dp),
                ),
        ) {
            repeat(4) { i ->
                Box(
                    modifier = Modifier
                        .size(if (i == 0) 7.dp else 5.dp)
                        .background(
                            if (i == 0) Color.White else MochySubColors.Bone,
                            CircleShape,
                        ),
                )
            }
        }
    }
}

@Composable
private fun rememberWavePhase(): Float {
    val transition = rememberInfiniteTransition(label = "slider_wave")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(2200, easing = LinearEasing)),
        label = "wave_phase",
    )
    return phase
}

@Composable
private fun SliderStylePhonePreview(styleKey: String, wavePhase: Float) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 14.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(68.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(Brush.verticalGradient(listOf(Color(0xFF636365), Color(0xFF3F3F41)))),
        )
        Spacer(modifier = Modifier.height(10.dp))
        Box(
            modifier = Modifier
                .size(width = 48.dp, height = 4.5.dp)
                .background(MochySubColors.Ink, CircleShape),
        )
        Spacer(modifier = Modifier.height(12.dp))
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(22.dp),
        ) {
            val cy = size.height / 2f
            val thumbX = size.width * 0.62f
            val active = Color.White
            val inactive = Color.White.copy(alpha = 0.2f)
            when (styleKey) {
                "WAVY" -> {
                    val path = Path().apply {
                        val amp = 2.4.dp.toPx()
                        val wl = 12.dp.toPx()
                        var x = 0f
                        moveTo(x, cy + sin((x / wl) * 2f * PI.toFloat() - wavePhase) * amp)
                        while (x < thumbX) {
                            x = (x + 2f).coerceAtMost(thumbX)
                            lineTo(x, cy + sin((x / wl) * 2f * PI.toFloat() - wavePhase) * amp)
                        }
                    }
                    drawLine(inactive, Offset(thumbX, cy), Offset(size.width, cy), 2.4.dp.toPx(), StrokeCap.Round)
                    drawPath(path, active, style = Stroke(2.4.dp.toPx(), cap = StrokeCap.Round))
                    drawRoundRect(active, Offset(thumbX - 1.8.dp.toPx(), cy - 6.dp.toPx()), Size(3.6.dp.toPx(), 12.dp.toPx()), CornerRadius(2.dp.toPx()))
                }
                "THICK" -> {
                    val h = 7.dp.toPx()
                    drawRoundRect(inactive, Offset(0f, cy - h / 2f), Size(size.width, h), CornerRadius(h / 2f))
                    drawRoundRect(active, Offset(0f, cy - h / 2f), Size(thumbX, h), CornerRadius(h / 2f))
                    drawRoundRect(active, Offset(thumbX - 2.dp.toPx(), cy - 7.dp.toPx()), Size(4.dp.toPx(), 14.dp.toPx()), CornerRadius(2.dp.toPx()))
                }
                "SIMPLE" -> {
                    val h = 1.8.dp.toPx()
                    drawRoundRect(inactive, Offset(0f, cy - h / 2f), Size(size.width, h), CornerRadius(h / 2f))
                    drawRoundRect(active, Offset(0f, cy - h / 2f), Size(thumbX, h), CornerRadius(h / 2f))
                    drawCircle(active, 3.dp.toPx(), Offset(thumbX, cy))
                }
                else -> {
                    val h = 3.2.dp.toPx()
                    drawRoundRect(inactive, Offset(0f, cy - h / 2f), Size(size.width, h), CornerRadius(h / 2f))
                    drawRoundRect(active, Offset(0f, cy - h / 2f), Size(thumbX, h), CornerRadius(h / 2f))
                    drawCircle(active, 4.8.dp.toPx(), Offset(thumbX, cy))
                }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Box(Modifier.size(8.dp).background(MochySubColors.Bone, CircleShape))
            Box(Modifier.size(13.dp).background(MochySubColors.Ink, CircleShape))
            Box(Modifier.size(8.dp).background(MochySubColors.Bone, CircleShape))
        }
    }
}

@Composable
private fun PureBlackPhonePreview(pureBlack: Boolean) {
    val bg by animateColorAsState(
        targetValue = if (pureBlack) Color.Black else Color(0xFF1A1B1F),
        animationSpec = tween(220),
        label = "pure_black_preview",
    )
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(bg)
            .padding(horizontal = 10.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        repeat(3) { idx ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(7.dp))
                    .background(if (pureBlack) Color(0xFF161618) else Color(0xFF28292F))
                    .padding(6.dp),
            ) {
                Box(Modifier.size(16.dp).background(MochySubColors.Bone, RoundedCornerShape(4.dp)))
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Box(Modifier.size(if (idx == 1) 44.dp else 54.dp, 4.dp).background(MochySubColors.Ink, CircleShape))
                    Box(Modifier.size(28.dp, 3.dp).background(MochySubColors.BoneDim, CircleShape))
                }
            }
        }
    }
}

@Composable
private fun AppearanceDialogs(
    uiState: AppearancePreferencesUiState,
    showRestartDialog: Boolean,
    onDismissRestartDialog: () -> Unit,
    onSelectNavigationBarStyle: (String) -> Unit,
    onEvent: (AppearancePreferencesEvent) -> Unit,
) {
    when (uiState.showDialog) {
        AppearancePreferenceDialog.Theme, null -> Unit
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

    if (showRestartDialog) {
        val context = LocalContext.current
        AlertDialog(
            onDismissRequest = onDismissRestartDialog,
            containerColor = MochySubColors.GroupCard,
            titleContentColor = Color.White,
            textContentColor = MochySubColors.Muted,
            title = { Text("Restart App to Apply Style", fontWeight = FontWeight.Bold) },
            text = { Text("Krypton Player needs to restart for the new navigation bar layout to take effect cleanly.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDismissRestartDialog()
                        restartApp(context)
                    },
                ) {
                    Text("Restart Now", fontWeight = FontWeight.Bold, color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissRestartDialog) {
                    Text("Later", color = MochiSettingsColors.TextSecondary)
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
        val intent = context.packageManager.getLaunchIntentForPackage(context.packageName)
        val restartIntent = Intent.makeRestartActivityTask(intent?.component)
        context.startActivity(restartIntent)
        Runtime.getRuntime().exit(0)
    } catch (_: Exception) {
        val intent = context.packageManager.getLaunchIntentForPackage(context.packageName)
        intent?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        context.startActivity(intent)
        Runtime.getRuntime().exit(0)
    }
}
