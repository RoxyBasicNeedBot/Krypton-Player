// Ported and adapted from Mochi Music v10.4.0 (commit 5812043e, GPL-3.0):
// ui/screens/settings/MochySettingsScreen.kt, SettingsGridView.kt,
// SettingsPane.kt, SettingsRows.kt, SettingsRecommendations.kt & SettingsCatalog.kt
// Copyright (c) Mochy Music contributors. Adapted for Krypton Player under GPL-3.0.

package dev.roxy.kryptonplayer.settings.composables

import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.annotation.RequiresApi
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp as lerpDp
import androidx.compose.ui.unit.sp
import com.airbnb.lottie.compose.LottieConstants
import dev.roxy.kryptonplayer.core.data.update.UpdateState
import dev.roxy.kryptonplayer.core.ui.R
import dev.roxy.kryptonplayer.core.ui.components.HapticCue
import dev.roxy.kryptonplayer.core.ui.components.LocalMochyHaptics
import dev.roxy.kryptonplayer.core.ui.components.LottieStickerImage
import dev.roxy.kryptonplayer.core.ui.components.MochiSettingsColors
import dev.roxy.kryptonplayer.core.ui.components.MochyScrollBlurHeader
import dev.roxy.kryptonplayer.core.ui.components.SettingsGridTransition
import dev.roxy.kryptonplayer.core.ui.components.mochyScrollFadeEdge
import dev.roxy.kryptonplayer.core.ui.components.rememberMochyCollapseProgress
import dev.roxy.kryptonplayer.core.ui.designsystem.NextIcons
import dev.roxy.kryptonplayer.core.ui.liquidglass.PlatformBackdrop
import dev.roxy.kryptonplayer.core.ui.liquidglass.layerBackdrop
import dev.roxy.kryptonplayer.core.ui.liquidglass.rememberBackdrop
import dev.roxy.kryptonplayer.feature.settings.R as SettingsR
import dev.roxy.kryptonplayer.settings.Setting
import dev.roxy.kryptonplayer.settings.composables.settings.KryptonLocalizedLabels
import dev.roxy.kryptonplayer.settings.composables.settings.KryptonSettingsGridContent
import dev.roxy.kryptonplayer.settings.composables.settings.KryptonSettingsListContent
import dev.roxy.kryptonplayer.settings.composables.settings.KryptonSettingsViewSwitcher
import dev.roxy.kryptonplayer.settings.composables.settings.SettingsPaneSection
import dev.roxy.kryptonplayer.settings.composables.settings.SettingsSearchEmptyCard
import dev.roxy.kryptonplayer.settings.composables.settings.buildKryptonRecommendations
import dev.roxy.kryptonplayer.settings.composables.settings.buildKryptonSettingsLookup
import dev.roxy.kryptonplayer.settings.composables.settings.buildListSettingsGroups
import dev.roxy.kryptonplayer.settings.composables.settings.buildSubSettingsCatalog
import dev.roxy.kryptonplayer.settings.composables.settings.dismissRecommendationPref
import dev.roxy.kryptonplayer.settings.composables.settings.readDismissedRecommendations
import dev.roxy.kryptonplayer.settings.composables.settings.readHideRecommendationsCard
import dev.roxy.kryptonplayer.settings.composables.settings.readSettingsGridViewPref
import dev.roxy.kryptonplayer.settings.composables.settings.resetRecommendationsPrefs
import dev.roxy.kryptonplayer.settings.composables.settings.writeHideRecommendationsCard
import dev.roxy.kryptonplayer.settings.composables.settings.writeSettingsGridViewPref
import kotlin.math.PI
import kotlin.math.sin

private val SettingsPagePadding = 16.dp
private val SettingsActionButtonSize = 38.dp
private val SettingsHeaderButtonGap = 6.dp
private val SettingsHeaderTopPadding = 12.dp
private val SettingsActionCenterY = SettingsHeaderTopPadding + SettingsActionButtonSize / 2
private val SettingsExpandedTitleTop = SettingsHeaderTopPadding + SettingsActionButtonSize + 12.dp
private val SettingsCollapsedTitleX = SettingsActionButtonSize + 10.dp
private val SettingsExpandedHeaderHeight = 114.dp
private val SettingsSearchBarHeight = 46.dp
private val SettingsSearchGap = 14.dp
private const val SettingsCollapsedTitleScale = 0.56f
private const val SettingsTitleMorphMaxBlurPx = 6f
private val SettingsOverlayEasing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
private val SettingsUpdateAccent = Color(0xFF4ADE80)

/**
 * Dedicated "App Settings" directory screen modeled after Mochi Music v10.4.0 (`5812043e`, GPL-3.0):
 * - Collapsing frosted blur top header ([MochyScrollBlurHeader] + sibling `layerBackdrop`) with
 *   warping search pill, Grid/List mode toggle, and quick-actions menu
 * - Persisted Grid ↔ List directory mode (`MODE_PRIVATE` SharedPreferences) with spring view switcher
 * - Mochi v10.4.0 asymmetric Grid View with cached `drawWithCache` vector artworks and spring press bounce
 * - Mochi v10.4.0 grouped List View (`SettingsPane`) with hairline dividers & trailing chevrons
 * - Dismissible Quick Setup / Recommended strip adapted for Krypton Player
 * - Instant deep search across all 15 [Setting] categories, App Updates, and sub-setting controls
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AllSettingsContent(
    appVersion: String,
    updateState: UpdateState,
    onBackToHub: () -> Unit,
    onItemClick: (Setting) -> Unit,
    onUpdateAction: () -> Unit,
    onMoreMenuClick: () -> Unit,
    moreMenuContent: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val haptics = LocalMochyHaptics.current
    val focusManager = LocalFocusManager.current
    val listState = rememberLazyListState()
    val backdrop = rememberBackdrop(MochiSettingsColors.Canvas)

    val collapse = rememberMochyCollapseProgress(listState)
    var titleHeightPx by remember { mutableIntStateOf(0) }

    var isGridView by remember { mutableStateOf(readSettingsGridViewPref(context)) }
    var dismissedTips by remember { mutableStateOf(readDismissedRecommendations(context)) }
    var hideTipsCard by remember { mutableStateOf(readHideRecommendationsCard(context)) }

    val setGridView: (Boolean) -> Unit = { grid ->
        if (isGridView != grid) {
            isGridView = grid
            writeSettingsGridViewPref(context, grid)
        }
    }

    val dismissTip: (String) -> Unit = { id ->
        dismissedTips = dismissRecommendationPref(context, id)
    }

    val hideAllTips: () -> Unit = {
        hideTipsCard = true
        writeHideRecommendationsCard(context, true)
    }

    val restoreTips: () -> Unit = {
        dismissedTips = emptySet()
        hideTipsCard = false
        resetRecommendationsPrefs(context)
    }

    var searchQuery by rememberSaveable { mutableStateOf("") }
    var isSearchFocused by remember { mutableStateOf(false) }
    var searchOverlayVisible by rememberSaveable { mutableStateOf(false) }
    val overlayFocusRequester = remember { FocusRequester() }

    // Only auto-dismiss floating overlay when header expands AND user isn't actively searching.
    LaunchedEffect(collapse) {
        snapshotFlow { collapse.value < 0.45f }.collect { expanded ->
            if (expanded && !isSearchFocused && searchQuery.isBlank()) {
                searchOverlayVisible = false
            }
        }
    }

    LaunchedEffect(searchOverlayVisible) {
        if (searchOverlayVisible) {
            runCatching { overlayFocusRequester.requestFocus() }
        }
    }

    BackHandler(enabled = searchOverlayVisible || isSearchFocused || searchQuery.isNotBlank()) {
        searchQuery = ""
        isSearchFocused = false
        searchOverlayVisible = false
        focusManager.clearFocus()
    }

    val labels = KryptonLocalizedLabels(
        appearanceName = stringResource(id = R.string.appearance_name),
        mediaLibraryName = stringResource(id = R.string.media_library),
        mediaLibraryDesc = stringResource(id = R.string.media_library_description),
        playerName = stringResource(id = R.string.player_name),
        playerDesc = stringResource(id = R.string.player_description),
        gesturesName = stringResource(id = R.string.gestures_name),
        gesturesDesc = stringResource(id = R.string.gestures_description),
        audioName = stringResource(id = R.string.audio),
        audioDesc = stringResource(id = R.string.audio_desc),
        decoderName = stringResource(id = R.string.decoder),
        decoderDesc = stringResource(id = R.string.decoder_desc),
        subtitleName = stringResource(id = R.string.subtitle),
        subtitleDesc = stringResource(id = R.string.subtitle_desc),
        generalName = stringResource(id = R.string.general_name),
        generalDesc = stringResource(id = R.string.general_description),
        aboutName = stringResource(id = R.string.about_name),
    )

    val settingsLookup = remember(labels, updateState, appVersion, onItemClick, onUpdateAction) {
        buildKryptonSettingsLookup(
            labels = labels,
            updateState = updateState,
            appVersion = appVersion,
            onItemClick = onItemClick,
            onUpdateAction = onUpdateAction,
        )
    }

    val listGroups = remember(settingsLookup) {
        buildListSettingsGroups(settingsLookup)
    }

    val allRecommendations = remember(onItemClick) {
        buildKryptonRecommendations(onItemClick)
    }

    val visibleRecommendations = remember(allRecommendations, dismissedTips) {
        allRecommendations.filterNot { it.id in dismissedTips }
    }

    val subItemsCatalog = remember(onItemClick) {
        buildSubSettingsCatalog(onItemClick)
    }

    val matchedCategories = remember(searchQuery, listGroups) {
        val terms = searchQuery.trim().lowercase().split(Regex("\\s+")).filter { it.isNotBlank() }
        if (terms.isEmpty()) {
            emptyList()
        } else {
            listGroups.flatMap { group ->
                group.items.filter { item ->
                    val haystack = "${item.title} ${item.shortTitle} ${item.subtitle} ${item.shortSubtitle} ${item.keywords} ${group.title}".lowercase()
                    terms.all { term -> haystack.contains(term) }
                }
            }
        }
    }

    val matchedSubItems = remember(searchQuery, subItemsCatalog) {
        val terms = searchQuery.trim().lowercase().split(Regex("\\s+")).filter { it.isNotBlank() }
        if (terms.isEmpty()) {
            emptyList()
        } else {
            subItemsCatalog.filter { entry ->
                val haystack = "${entry.title} ${entry.subtitle} ${entry.categoryLabel.orEmpty()} ${entry.keywords}".lowercase()
                terms.all { term -> haystack.contains(term) }
            }
        }
    }

    val hasActiveUpdateBanner = when (updateState) {
        is UpdateState.Available,
        is UpdateState.Downloading,
        is UpdateState.ReadyToInstall,
        -> true
        else -> false
    }

    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val expandedContentTop = SettingsExpandedHeaderHeight + SettingsSearchBarHeight + SettingsSearchGap

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MochiSettingsColors.Canvas),
    ) {
        // Sibling Layer 1: Backdrop capture container wrapping only scrollable directory content
        Box(
            modifier = Modifier
                .fillMaxSize()
                .layerBackdrop(backdrop)
                .background(MochiSettingsColors.Canvas),
            contentAlignment = Alignment.TopCenter,
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 640.dp)
                    .mochyScrollFadeEdge(topFadeHeight = 16.dp, bottomFadeHeight = 36.dp),
                contentPadding = PaddingValues(
                    start = SettingsPagePadding,
                    end = SettingsPagePadding,
                    top = 0.dp,
                    bottom = 48.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                item(key = "all_settings_header_spacer") {
                    Spacer(
                        modifier = Modifier
                            .statusBarsPadding()
                            .height(expandedContentTop),
                    )
                }

                if (searchQuery.isNotBlank()) {
                    if (matchedCategories.isEmpty() && matchedSubItems.isEmpty()) {
                        item(key = "all_settings_search_empty") {
                            SettingsSearchEmptyCard(
                                query = searchQuery.trim(),
                                onClearSearch = { searchQuery = "" },
                                onSuggestionClick = { searchQuery = it },
                                modifier = Modifier.animateItem(),
                            )
                        }
                    } else {
                        if (matchedCategories.isNotEmpty()) {
                            item(key = "all_settings_search_categories") {
                                SettingsPaneSection(
                                    title = "Categories",
                                    items = matchedCategories,
                                    modifier = Modifier.animateItem(),
                                )
                            }
                        }
                        if (matchedSubItems.isNotEmpty()) {
                            item(key = "all_settings_search_subitems") {
                                SettingsPaneSection(
                                    title = "Sub-Settings",
                                    items = matchedSubItems,
                                    modifier = Modifier.animateItem(),
                                )
                            }
                        }
                    }
                } else {
                    if (hasActiveUpdateBanner) {
                        item(key = "all_settings_update_banner") {
                            SettingsUpdateBanner(
                                updateState = updateState,
                                appVersion = appVersion,
                                onClick = {
                                    SettingsGridTransition.clearPending()
                                    onUpdateAction()
                                },
                                modifier = Modifier.animateItem(),
                            )
                        }
                    }

                    item(key = "all_settings_directory_content") {
                        AnimatedContent(
                            targetState = isGridView,
                            transitionSpec = {
                                (fadeIn(tween(240, easing = SettingsOverlayEasing)) +
                                    scaleIn(tween(260, easing = SettingsOverlayEasing), initialScale = 0.97f))
                                    .togetherWith(
                                        fadeOut(tween(170)) +
                                            scaleOut(tween(170), targetScale = 0.98f),
                                    )
                            },
                            label = "settings_grid_list_switch",
                        ) { gridMode ->
                            if (gridMode) {
                                KryptonSettingsGridContent(
                                    lookup = settingsLookup,
                                    recommendations = visibleRecommendations,
                                    hideRecommendationsCard = hideTipsCard,
                                    onDismissRecommendation = dismissTip,
                                    onDismissAllRecommendations = hideAllTips,
                                )
                            } else {
                                KryptonSettingsListContent(
                                    groups = listGroups,
                                    recommendations = visibleRecommendations,
                                    hideRecommendationsCard = hideTipsCard,
                                    onDismissRecommendation = dismissTip,
                                    onDismissAllRecommendations = hideAllTips,
                                )
                            }
                        }
                    }

                    item(key = "all_settings_view_switcher") {
                        KryptonSettingsViewSwitcher(
                            isGridView = isGridView,
                            onSelectGrid = setGridView,
                            showRestoreTips = hideTipsCard || visibleRecommendations.isEmpty(),
                            onRestoreTips = restoreTips,
                            modifier = Modifier.animateItem(),
                        )
                    }
                }

                item(key = "all_settings_nav_spacer") {
                    Spacer(modifier = Modifier.navigationBarsPadding())
                }
            }
        }

        // Sibling Layer 2: Isolated blur header scope so scroll frames never recompose the directory list
        AllSettingsBlurOverlay(
            collapse = collapse,
            backdrop = backdrop,
            modifier = Modifier.align(Alignment.TopCenter),
        )

        // Sibling Layer 3: Fixed header buttons + morphing title + view toggle + warping Search pill
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 640.dp)
                .align(Alignment.TopCenter),
        ) {
            val headerScopeMaxWidth = maxWidth
            val titleMaxWidth = ((headerScopeMaxWidth -
                SettingsPagePadding * 2 -
                SettingsCollapsedTitleX -
                SettingsActionButtonSize * 3 -
                SettingsHeaderButtonGap * 2 -
                12.dp) / SettingsCollapsedTitleScale).coerceAtLeast(140.dp)

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = SettingsPagePadding),
            ) {
                // Back button
                Surface(
                    shape = CircleShape,
                    color = MochiSettingsColors.CardElevated.copy(alpha = 0.92f),
                    border = BorderStroke(0.75.dp, MochiSettingsColors.Border),
                    modifier = Modifier
                        .padding(top = SettingsHeaderTopPadding)
                        .size(SettingsActionButtonSize)
                        .align(Alignment.TopStart),
                ) {
                    IconButton(
                        onClick = {
                            haptics.play(HapticCue.TAP)
                            onBackToHub()
                        },
                        modifier = Modifier.testTag("all_settings_back_button"),
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.mochy_arrow_back_ios),
                            contentDescription = stringResource(id = R.string.navigate_up),
                            tint = MochiSettingsColors.TextPrimary,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }

                // Right action cluster: Grid/List mode toggle + More menu
                Row(
                    modifier = Modifier
                        .padding(top = SettingsHeaderTopPadding)
                        .align(Alignment.TopEnd),
                    horizontalArrangement = Arrangement.spacedBy(SettingsHeaderButtonGap),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MochiSettingsColors.CardElevated.copy(alpha = 0.92f),
                        border = BorderStroke(0.75.dp, MochiSettingsColors.Border),
                        modifier = Modifier.size(SettingsActionButtonSize),
                    ) {
                        IconButton(
                            onClick = {
                                haptics.play(HapticCue.TAP)
                                setGridView(!isGridView)
                            },
                            modifier = Modifier.testTag("all_settings_view_toggle_button"),
                        ) {
                            AnimatedContent(
                                targetState = isGridView,
                                transitionSpec = {
                                    (fadeIn(tween(180)) + scaleIn(tween(180), initialScale = 0.78f))
                                        .togetherWith(fadeOut(tween(120)) + scaleOut(tween(120), targetScale = 0.78f))
                                },
                                label = "header_view_mode_icon",
                            ) { gridMode ->
                                Icon(
                                    painter = painterResource(
                                        id = if (gridMode) {
                                            SettingsR.drawable.mochy10_list
                                        } else {
                                            SettingsR.drawable.mochy10_grid_view
                                        },
                                    ),
                                    contentDescription = if (gridMode) "Switch to list view" else "Switch to grid view",
                                    tint = MochiSettingsColors.TextPrimary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }

                    Box {
                        Surface(
                            shape = CircleShape,
                            color = MochiSettingsColors.CardElevated.copy(alpha = 0.92f),
                            border = BorderStroke(0.75.dp, MochiSettingsColors.Border),
                            modifier = Modifier.size(SettingsActionButtonSize),
                        ) {
                            IconButton(
                                onClick = onMoreMenuClick,
                                modifier = Modifier.testTag("all_settings_more_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.MoreVert,
                                    contentDescription = "Quick actions",
                                    tint = MochiSettingsColors.TextPrimary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                        moreMenuContent()
                    }
                }

                // Morphing Headline with subtle Mochi rolling gear badge (fades out cleanly on collapse)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .widthIn(max = titleMaxWidth)
                        .onSizeChanged { titleHeightPx = it.height }
                        .graphicsLayer {
                            val p = collapse.value
                            transformOrigin = TransformOrigin(0f, 0f)
                            val scale = 1f - (1f - SettingsCollapsedTitleScale) * p
                            scaleX = scale
                            scaleY = scale

                            val collapsedTopPx =
                                SettingsActionCenterY.toPx() - (titleHeightPx * SettingsCollapsedTitleScale) / 2f
                            translationX = SettingsCollapsedTitleX.toPx() * p
                            translationY = SettingsExpandedTitleTop.toPx() +
                                (collapsedTopPx - SettingsExpandedTitleTop.toPx()) * p

                            val blurPx = sin(p.coerceIn(0f, 1f) * PI.toFloat()) * SettingsTitleMorphMaxBlurPx
                            renderEffect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && blurPx > 0.6f) {
                                createTitleMorphBlurEffect(blurPx)
                            } else {
                                null
                            }
                        },
                ) {
                    Text(
                        text = "App Settings",
                        style = MaterialTheme.typography.headlineLarge,
                        fontWeight = FontWeight.Bold,
                        color = MochiSettingsColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Box(
                        modifier = Modifier.graphicsLayer {
                            val gearAlpha = (1f - collapse.value / 0.55f).coerceIn(0f, 1f)
                            alpha = gearAlpha
                            scaleX = gearAlpha
                            scaleY = gearAlpha
                        },
                    ) {
                        LottieStickerImage(
                            resId = R.raw.mochy_settings_roll,
                            size = 24.dp,
                            iterations = LottieConstants.IterateForever,
                            speed = 0.55f,
                            contentDescription = null,
                        )
                    }
                }
            }

            // Warping Search Pill -> circular top-bar Search button left of View toggle when collapsed
            val iconTappable by remember { derivedStateOf { collapse.value > 0.55f } }
            val expandedBarWidth = (headerScopeMaxWidth - SettingsPagePadding * 2).coerceAtLeast(120.dp)
            val collapsedBarX = headerScopeMaxWidth -
                SettingsPagePadding -
                SettingsActionButtonSize * 3 -
                SettingsHeaderButtonGap * 2
            val expandedBarY = statusBarTop + SettingsExpandedHeaderHeight
            val collapsedBarY = statusBarTop + SettingsHeaderTopPadding

            Box(
                modifier = Modifier
                    .layout { measurable, constraints ->
                        val p = collapse.value
                        val width = lerpDp(expandedBarWidth, SettingsActionButtonSize, p).roundToPx()
                        val height = lerpDp(SettingsSearchBarHeight, SettingsActionButtonSize, p).roundToPx()
                        val placeX = lerpDp(SettingsPagePadding, collapsedBarX, p).roundToPx()
                        val placeY = lerpDp(expandedBarY, collapsedBarY, p).roundToPx()
                        val placeable = measurable.measure(Constraints.fixed(width, height))
                        layout((placeX + width).coerceAtMost(constraints.maxWidth), placeY + height) {
                            placeable.place(placeX, placeY)
                        }
                    }
                    .graphicsLayer {
                        shape = CircleShape
                        clip = true
                    }
                    .background(MochiSettingsColors.CardElevated.copy(alpha = 0.94f))
                    .border(0.75.dp, MochiSettingsColors.Border, CircleShape),
            ) {
                if (!iconTappable && !searchOverlayVisible) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { alpha = (1f - collapse.value / 0.5f).coerceIn(0f, 1f) },
                    ) {
                        SettingsSearchField(
                            query = searchQuery,
                            onQueryChange = { searchQuery = it },
                            onFocusChanged = { isSearchFocused = it },
                            onSearchAction = { focusManager.clearFocus() },
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = ((collapse.value - 0.55f) / 0.45f).coerceIn(0f, 1f) }
                        .clip(CircleShape)
                        .then(
                            if (iconTappable) {
                                Modifier.clickable {
                                    if (searchOverlayVisible) {
                                        searchOverlayVisible = false
                                        focusManager.clearFocus()
                                    } else {
                                        searchOverlayVisible = true
                                    }
                                }
                            } else {
                                Modifier
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (searchOverlayVisible) NextIcons.Close else NextIcons.Search,
                        contentDescription = if (searchOverlayVisible) "Hide search" else "Search settings",
                        tint = MochiSettingsColors.TextPrimary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            AnimatedVisibility(
                visible = searchOverlayVisible,
                enter = fadeIn(tween(240, easing = SettingsOverlayEasing)) +
                    slideInVertically(tween(240, easing = SettingsOverlayEasing)) { -it / 2 },
                exit = fadeOut(tween(180)) + slideOutVertically(tween(180)) { -it / 2 },
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(
                        top = statusBarTop + SettingsHeaderTopPadding + SettingsActionButtonSize + 10.dp,
                        start = SettingsPagePadding,
                        end = SettingsPagePadding,
                    ),
            ) {
                Surface(
                    shape = CircleShape,
                    color = MochiSettingsColors.CardElevated,
                    border = BorderStroke(0.75.dp, MochiSettingsColors.Border),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(SettingsSearchBarHeight),
                ) {
                    SettingsSearchField(
                        query = searchQuery,
                        onQueryChange = { searchQuery = it },
                        onFocusChanged = { isSearchFocused = it },
                        onSearchAction = { focusManager.clearFocus() },
                        focusRequester = overlayFocusRequester,
                    )
                }
            }
        }
    }
}

@RequiresApi(Build.VERSION_CODES.S)
private fun createTitleMorphBlurEffect(radiusPx: Float) =
    runCatching {
        RenderEffect.createBlurEffect(radiusPx, radiusPx, Shader.TileMode.CLAMP).asComposeRenderEffect()
    }.getOrNull()

@Composable
private fun SettingsUpdateBanner(
    updateState: UpdateState,
    appVersion: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val title = when (val state = updateState) {
        is UpdateState.Available -> "Update v${state.info.versionName} Available"
        is UpdateState.Downloading -> {
            if (state.progress in 0..100) "Downloading Update · ${state.progress}%" else "Downloading Update..."
        }
        is UpdateState.ReadyToInstall -> "Update Ready to Install"
        else -> "App Update Available"
    }
    val subtitle = when (val state = updateState) {
        is UpdateState.Available -> "Currently on v$appVersion · Tap to view changelog"
        is UpdateState.Downloading -> "Tap to monitor download progress"
        is UpdateState.ReadyToInstall -> "Tap to install downloaded release"
        else -> "Current version v$appVersion"
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Color(0xFF15221B))
            .border(0.75.dp, SettingsUpdateAccent.copy(alpha = 0.35f), RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .testTag("all_settings_update_banner"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(SettingsUpdateAccent.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(id = R.drawable.mochy_app_update),
                contentDescription = null,
                tint = SettingsUpdateAccent,
                modifier = Modifier.size(19.dp),
            )
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp),
                color = Color.White.copy(alpha = 0.68f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            painter = painterResource(id = R.drawable.mochy_chevron_right),
            contentDescription = null,
            tint = SettingsUpdateAccent,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun SettingsSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    onFocusChanged: (Boolean) -> Unit,
    onSearchAction: () -> Unit,
    focusRequester: FocusRequester? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = NextIcons.Search,
            contentDescription = null,
            tint = MochiSettingsColors.TextSecondary,
            modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.width(10.dp))
        Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (query.isEmpty()) {
                Text(
                    text = "Search settings & controls",
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.5.sp),
                    color = MochiSettingsColors.TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSearchAction() }),
                textStyle = TextStyle(
                    color = MochiSettingsColors.TextPrimary,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.Normal,
                ),
                cursorBrush = SolidColor(MochiSettingsColors.AccentWhite),
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                    .onFocusChanged { onFocusChanged(it.isFocused) },
            )
        }
        if (query.isNotEmpty()) {
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                painter = painterResource(id = SettingsR.drawable.mochy10_close),
                contentDescription = "Clear search",
                tint = MochiSettingsColors.TextSecondary,
                modifier = Modifier
                    .size(18.dp)
                    .clip(CircleShape)
                    .clickable { onQueryChange("") },
            )
        }
    }
}

/** Isolated scroll-collapse blur overlay so scrolling never recomposes the directory list. */
@Composable
private fun AllSettingsBlurOverlay(
    collapse: State<Float>,
    backdrop: PlatformBackdrop,
    modifier: Modifier = Modifier,
) {
    val progress = collapse.value
    MochyScrollBlurHeader(
        scrollFraction = progress,
        backdrop = backdrop,
        tintColor = MochiSettingsColors.Canvas,
        maxBlurRadius = 22.dp,
        animateFraction = false,
        modifier = modifier,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 640.dp)
                .align(Alignment.Center)
                .height(
                    lerpDp(
                        SettingsExpandedHeaderHeight,
                        SettingsHeaderTopPadding + SettingsActionButtonSize + 14.dp,
                        progress,
                    ),
                ),
        )
    }
}
