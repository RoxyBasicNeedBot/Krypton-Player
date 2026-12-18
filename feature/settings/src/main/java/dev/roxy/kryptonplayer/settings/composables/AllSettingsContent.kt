package dev.roxy.kryptonplayer.settings.composables

import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.annotation.RequiresApi
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp as lerpDp
import androidx.compose.ui.unit.sp
import com.airbnb.lottie.compose.LottieConstants
import dev.roxy.kryptonplayer.core.data.update.UpdateState
import dev.roxy.kryptonplayer.core.ui.R
import dev.roxy.kryptonplayer.core.ui.components.LottieStickerImage
import dev.roxy.kryptonplayer.core.ui.components.MochiSettingsCard
import dev.roxy.kryptonplayer.core.ui.components.MochiSettingsColors
import dev.roxy.kryptonplayer.core.ui.components.MochiSettingsHighlight
import dev.roxy.kryptonplayer.core.ui.components.MochyScrollBlurHeader
import dev.roxy.kryptonplayer.core.ui.components.mochyItemPress
import dev.roxy.kryptonplayer.core.ui.components.mochyScrollFadeEdge
import dev.roxy.kryptonplayer.core.ui.components.rememberMochyCollapseProgress
import dev.roxy.kryptonplayer.core.ui.designsystem.NextIcons
import dev.roxy.kryptonplayer.core.ui.liquidglass.layerBackdrop
import dev.roxy.kryptonplayer.core.ui.liquidglass.rememberBackdrop
import dev.roxy.kryptonplayer.settings.Setting
import kotlin.math.PI
import kotlin.math.sin

private val SettingsPagePadding = 18.dp
private val SettingsActionButtonSize = 40.dp
private val SettingsHeaderTopPadding = 12.dp
private val SettingsActionCenterY = SettingsHeaderTopPadding + SettingsActionButtonSize / 2
private val SettingsExpandedTitleTop = SettingsHeaderTopPadding + SettingsActionButtonSize + 12.dp
private val SettingsCollapsedTitleX = SettingsActionButtonSize + 12.dp
private val SettingsExpandedHeaderHeight = 116.dp
private val SettingsSearchBarHeight = 48.dp
private val SettingsSearchGap = 14.dp
private const val SettingsCollapsedTitleScale = 0.64f
private const val SettingsTitleMorphMaxBlurPx = 6f
private val SettingsOverlayEasing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

/**
 * Dedicated "App Settings" screen opened from Mochi Hub:
 * - Cold matte obsidian cards without harsh edge highlights
 * - Latch-and-settle collapsing header with Mochi rolling gear accent
 * - Deep indexed search across all 15 categories AND sub-settings (auto-scroll + pulse on arrival)
 * - Icon micro-animations via [AnimatedSettingsIcon] + Lottie empty state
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
    val focusManager = LocalFocusManager.current
    val listState = rememberLazyListState()
    val backdrop = rememberBackdrop(MochiSettingsColors.Canvas)

    val collapse = rememberMochyCollapseProgress(listState)
    val collapseProgress by collapse
    var titleHeightPx by remember { mutableIntStateOf(0) }

    var searchQuery by rememberSaveable { mutableStateOf("") }
    var isSearchFocused by remember { mutableStateOf(false) }
    var searchOverlayVisible by rememberSaveable { mutableStateOf(false) }
    val overlayFocusRequester = remember { FocusRequester() }

    // Only auto-dismiss floating overlay when header expands AND user isn't actively typing/searching.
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

    val isChecking = updateState is UpdateState.Checking
    val updateSubtitle = when (val state = updateState) {
        is UpdateState.Checking -> "Checking for updates..."
        is UpdateState.Available -> "Update v${state.info.versionName} available"
        is UpdateState.Downloading -> {
            if (state.progress in 0..100) "Downloading ${state.progress}%" else "Downloading update..."
        }
        is UpdateState.ReadyToInstall -> "Tap to install downloaded update"
        else -> "Current version v$appVersion"
    }

    val appearanceName = stringResource(id = R.string.appearance_name)
    val mediaLibraryName = stringResource(id = R.string.media_library)
    val mediaLibraryDesc = stringResource(id = R.string.media_library_description)
    val playerName = stringResource(id = R.string.player_name)
    val playerDesc = stringResource(id = R.string.player_description)
    val gesturesName = stringResource(id = R.string.gestures_name)
    val gesturesDesc = stringResource(id = R.string.gestures_description)
    val audioName = stringResource(id = R.string.audio)
    val audioDesc = stringResource(id = R.string.audio_desc)
    val decoderName = stringResource(id = R.string.decoder)
    val decoderDesc = stringResource(id = R.string.decoder_desc)
    val subtitleName = stringResource(id = R.string.subtitle)
    val subtitleDesc = stringResource(id = R.string.subtitle_desc)
    val generalName = stringResource(id = R.string.general_name)
    val generalDesc = stringResource(id = R.string.general_description)
    val aboutName = stringResource(id = R.string.about_name)

    val groups = remember(
        appearanceName, mediaLibraryName, mediaLibraryDesc, playerName, playerDesc,
        gesturesName, gesturesDesc, audioName, audioDesc, decoderName, decoderDesc,
        subtitleName, subtitleDesc, generalName, generalDesc, aboutName,
        updateSubtitle, isChecking,
    ) {
        listOf(
            AllSettingsGroup(
                title = "Customisation & Interface",
                items = listOf(
                    AllSettingsRowItem(
                        title = appearanceName,
                        subtitle = "Pure black, blur glass, palettes, dock & slider",
                        keywords = "theme dark amoled pure black dynamic color blur frosted dock slider font mesh",
                        iconRes = R.drawable.mochy_ic_discover_tune,
                        animation = SettingsIconAnimation.PULSE,
                        testTag = "setting_appearance",
                        onClick = { onItemClick(Setting.APPEARANCE) },
                    ),
                    AllSettingsRowItem(
                        title = mediaLibraryName,
                        subtitle = mediaLibraryDesc,
                        keywords = "folders hidden directories thumbnails first frame hybrid last played scan",
                        iconRes = R.drawable.folder_thumb,
                        animation = SettingsIconAnimation.GROW,
                        testTag = "setting_media_library",
                        onClick = { onItemClick(Setting.MEDIA_LIBRARY) },
                    ),
                    AllSettingsRowItem(
                        title = "Storage & Cache",
                        subtitle = "Manage downloads, cache & local storage",
                        keywords = "storage telegram cache limit auto delete wifi mobile network",
                        iconRes = R.drawable.storage,
                        animation = SettingsIconAnimation.SWIPE,
                        testTag = "setting_storage",
                        onClick = { onItemClick(Setting.STORAGE) },
                    ),
                ),
            ),
            AllSettingsGroup(
                title = "Playback & App Behaviour",
                items = listOf(
                    AllSettingsRowItem(
                        title = playerName,
                        subtitle = playerDesc,
                        keywords = "pip picture in picture autoplay speed background orientation resume seekbar thumbnails",
                        iconRes = R.drawable.mochy_ic_autoplay,
                        animation = SettingsIconAnimation.BOUNCE,
                        testTag = "setting_player",
                        onClick = { onItemClick(Setting.PLAYER) },
                    ),
                    AllSettingsRowItem(
                        title = gesturesName,
                        subtitle = gesturesDesc,
                        keywords = "swipe seek volume brightness double tap pinch zoom pan long press sensitivity",
                        iconRes = R.drawable.mochy_swipe,
                        animation = SettingsIconAnimation.SWIPE,
                        testTag = "setting_gestures",
                        onClick = { onItemClick(Setting.GESTURES) },
                    ),
                    AllSettingsRowItem(
                        title = audioName,
                        subtitle = audioDesc,
                        keywords = "volume boost equalizer audio focus headset bluetooth track language",
                        iconRes = R.drawable.mochy_ic_graphic_eq,
                        animation = SettingsIconAnimation.BOUNCE,
                        testTag = "setting_audio",
                        onClick = { onItemClick(Setting.AUDIO) },
                    ),
                    AllSettingsRowItem(
                        title = decoderName,
                        subtitle = decoderDesc,
                        keywords = "hardware software libmpv ffmpeg priority codecs",
                        iconRes = R.drawable.mochy_ic_memory,
                        animation = SettingsIconAnimation.SLIDE_UP,
                        testTag = "setting_decoder",
                        onClick = { onItemClick(Setting.DECODER) },
                    ),
                    AllSettingsRowItem(
                        title = subtitleName,
                        subtitle = subtitleDesc,
                        keywords = "ass ssa font size bold encoding charset caption ai translate cache",
                        iconRes = R.drawable.mochy_ic_translate,
                        animation = SettingsIconAnimation.PULSE,
                        testTag = "setting_subtitle",
                        onClick = { onItemClick(Setting.SUBTITLE) },
                    ),
                    AllSettingsRowItem(
                        title = "Lyrics",
                        subtitle = "Karaoke live glow, blur, providers & font size",
                        keywords = "karaoke lrclib betterlyrics kugou paxsenix netease romanize line spacing auto scroll",
                        iconRes = R.drawable.mochy_lyrics_card,
                        animation = SettingsIconAnimation.PULSE,
                        testTag = "setting_lyrics",
                        onClick = { onItemClick(Setting.LYRICS) },
                    ),
                    AllSettingsRowItem(
                        title = "Watch Party",
                        subtitle = "Telegram Cloud & synchronized playback",
                        keywords = "telegram cloud tdlib room stream together",
                        iconRes = R.drawable.sync,
                        animation = SettingsIconAnimation.SPIN,
                        testTag = "setting_watch_party",
                        onClick = { onItemClick(Setting.WATCH_PARTY) },
                    ),
                    AllSettingsRowItem(
                        title = "Discord Rich Presence",
                        subtitle = "Live Watching status, profile & custom RPC layout",
                        keywords = "discord rpc rich presence status watching playing profile oauth",
                        iconRes = NextIcons.Discord,
                        animation = SettingsIconAnimation.PULSE,
                        testTag = "setting_discord",
                        onClick = { onItemClick(Setting.DISCORD) },
                    ),
                ),
            ),
            AllSettingsGroup(
                title = "System & Data",
                items = listOf(
                    AllSettingsRowItem(
                        title = generalName,
                        subtitle = generalDesc,
                        keywords = "reset preferences clear thumbnail cache onboarding user profile",
                        iconRes = R.drawable.mochy_ic_support,
                        animation = SettingsIconAnimation.SPIN,
                        testTag = "setting_general",
                        onClick = { onItemClick(Setting.GENERAL) },
                    ),
                    AllSettingsRowItem(
                        title = "Statistics",
                        subtitle = "Watch history & folder breakdown",
                        keywords = "stats wrapped watch time history total played",
                        iconRes = R.drawable.mochy_ic_watch_time,
                        animation = SettingsIconAnimation.GROW,
                        testTag = "setting_stats",
                        onClick = { onItemClick(Setting.STATS) },
                    ),
                    AllSettingsRowItem(
                        title = "Backup & Restore",
                        subtitle = "Export, import & migrate preferences",
                        keywords = "zip export import backup restore history database",
                        iconRes = R.drawable.mochy_ic_replay,
                        animation = SettingsIconAnimation.SLIDE_UP,
                        testTag = "setting_backup_restore",
                        onClick = { onItemClick(Setting.BACKUP_RESTORE) },
                    ),
                ),
            ),
            AllSettingsGroup(
                title = "Updates, Credits & About",
                items = listOf(
                    AllSettingsRowItem(
                        title = "Updates",
                        subtitle = updateSubtitle,
                        keywords = "check version release changelog download install",
                        iconRes = R.drawable.mochy_app_update,
                        animation = SettingsIconAnimation.SLIDE_UP,
                        isLoading = isChecking,
                        testTag = "setting_check_updates",
                        onClick = onUpdateAction,
                    ),
                    AllSettingsRowItem(
                        title = aboutName,
                        subtitle = "Lead developer, contributors, support & licenses",
                        keywords = "roxy github telegram credits libraries open source licenses",
                        iconRes = R.drawable.mochy_ic_license,
                        animation = SettingsIconAnimation.FLIP,
                        testTag = "setting_about",
                        onClick = { onItemClick(Setting.ABOUT) },
                    ),
                ),
            ),
        )
    }

    val subItemsCatalog = remember {
        buildSubSettingsCatalog(onItemClick)
    }

    val matchedCategories = remember(searchQuery, groups) {
        val terms = searchQuery.trim().lowercase().split(Regex("\\s+")).filter { it.isNotBlank() }
        if (terms.isEmpty()) {
            emptyList()
        } else {
            groups.flatMap { group ->
                group.items.filter { item ->
                    val haystack = "${item.title} ${item.subtitle} ${item.keywords} ${group.title}".lowercase()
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
                val haystack = "${entry.title} ${entry.subtitle} ${entry.categoryLabel} ${entry.keywords}".lowercase()
                terms.all { term -> haystack.contains(term) }
            }
        }
    }

    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val expandedContentTop = SettingsExpandedHeaderHeight + SettingsSearchBarHeight + SettingsSearchGap

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MochiSettingsColors.Canvas),
    ) {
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
                                AllSettingsCardGroup(
                                    title = "Categories",
                                    items = matchedCategories,
                                    modifier = Modifier.animateItem(),
                                )
                            }
                        }
                        if (matchedSubItems.isNotEmpty()) {
                            item(key = "all_settings_search_subitems") {
                                AllSettingsCardGroup(
                                    title = "Sub-Settings",
                                    items = matchedSubItems,
                                    modifier = Modifier.animateItem(),
                                )
                            }
                        }
                    }
                } else {
                    groups.forEachIndexed { idx, group ->
                        item(key = "group_${group.title}") {
                            MochyStaggeredReveal(
                                index = idx,
                                modifier = Modifier.animateItem(),
                            ) {
                                AllSettingsCardGroup(
                                    title = group.title,
                                    items = group.items,
                                )
                            }
                        }
                    }
                }

                item(key = "all_settings_nav_spacer") {
                    Spacer(modifier = Modifier.navigationBarsPadding())
                }
            }
        }

        // Progressive blur & seamless fade scrim behind the collapsing header
        MochyScrollBlurHeader(
            scrollFraction = collapseProgress,
            backdrop = backdrop,
            tintColor = MochiSettingsColors.Canvas,
            maxBlurRadius = 22.dp,
            animateFraction = false,
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 640.dp)
                    .align(Alignment.Center)
                    .height(lerpDp(SettingsExpandedHeaderHeight, SettingsHeaderTopPadding + SettingsActionButtonSize + 14.dp, collapseProgress)),
            )
        }

        // Fixed header buttons + smooth diagonal morphing title + warping Search pill
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 640.dp)
                .align(Alignment.TopCenter),
        ) {
            val headerScopeMaxWidth = maxWidth
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = SettingsPagePadding),
            ) {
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
                        onClick = onBackToHub,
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

                Box(
                    modifier = Modifier
                        .padding(top = SettingsHeaderTopPadding)
                        .align(Alignment.TopEnd),
                ) {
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
                                modifier = Modifier.size(19.dp),
                            )
                        }
                    }
                    moreMenuContent()
                }

                // Morphing Headline with subtle Mochi rolling gear badge
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .onSizeChanged { titleHeightPx = it.height }
                        .graphicsLayer {
                            val p = collapseProgress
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
                    LottieStickerImage(
                        resId = R.raw.mochy_settings_roll,
                        size = 24.dp,
                        iterations = LottieConstants.IterateForever,
                        speed = 0.55f,
                        contentDescription = null,
                    )
                }
            }

            // Warping Search Pill -> circular top-bar Search button beside MoreVert when collapsed
            val iconTappable by remember { derivedStateOf { collapse.value > 0.55f } }
            val expandedBarWidth = (headerScopeMaxWidth - SettingsPagePadding * 2).coerceAtLeast(120.dp)
            val collapsedBarX = headerScopeMaxWidth - SettingsPagePadding - SettingsActionButtonSize * 2 - 8.dp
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
                imageVector = NextIcons.Close,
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SettingsSearchEmptyCard(
    query: String,
    onClearSearch: () -> Unit,
    onSuggestionClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val suggestions = remember { listOf("Blur", "Karaoke", "Double Tap", "Decoder", "Pure Black", "Cache") }
    MochiSettingsCard(
        modifier = modifier,
        containerColor = MochiSettingsColors.Card,
        borderColor = MochiSettingsColors.Border,
        cornerRadius = 22.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            LottieStickerImage(
                resId = R.raw.anim_duck_search,
                size = 86.dp,
                iterations = LottieConstants.IterateForever,
                speed = 0.9f,
                contentDescription = null,
            )
            Text(
                text = "Nothing matches \"$query\"",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MochiSettingsColors.TextPrimary,
                textAlign = TextAlign.Center,
            )
            Text(
                text = "Try searching for blur, lyrics mode, double tap, hardware decoder, or backup.",
                style = MaterialTheme.typography.bodySmall,
                color = MochiSettingsColors.TextSecondary,
                textAlign = TextAlign.Center,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(top = 4.dp),
            ) {
                suggestions.forEach { tag ->
                    Surface(
                        shape = CircleShape,
                        color = MochiSettingsColors.Row,
                        border = BorderStroke(0.7.dp, MochiSettingsColors.Border),
                        onClick = { onSuggestionClick(tag) },
                    ) {
                        Text(
                            text = tag,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            style = MaterialTheme.typography.labelMedium,
                            color = MochiSettingsColors.TextPrimary,
                        )
                    }
                }
            }
            Surface(
                shape = CircleShape,
                color = MochiSettingsColors.CardElevated,
                border = BorderStroke(0.75.dp, MochiSettingsColors.Border),
                onClick = onClearSearch,
                modifier = Modifier.padding(top = 4.dp),
            ) {
                Text(
                    text = "Clear search",
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = MochiSettingsColors.AccentWhite,
                )
            }
        }
    }
}

private data class AllSettingsGroup(
    val title: String,
    val items: List<AllSettingsRowItem>,
)

private data class AllSettingsRowItem(
    val title: String,
    val subtitle: String,
    val keywords: String = "",
    val categoryLabel: String? = null,
    @DrawableRes val iconRes: Int = 0,
    val iconVector: ImageVector? = null,
    val animation: SettingsIconAnimation = SettingsIconAnimation.BOUNCE,
    val isLoading: Boolean = false,
    val testTag: String,
    val onClick: () -> Unit,
)

private fun buildSubSettingsCatalog(onItemClick: (Setting) -> Unit): List<AllSettingsRowItem> {
    fun sub(
        title: String,
        subtitle: String,
        categoryLabel: String,
        keywords: String,
        setting: Setting,
        highlightKey: String,
        @DrawableRes iconRes: Int,
        animation: SettingsIconAnimation = SettingsIconAnimation.SWIPE,
    ) = AllSettingsRowItem(
        title = title,
        subtitle = "$categoryLabel · $subtitle",
        keywords = keywords,
        categoryLabel = categoryLabel,
        iconRes = iconRes,
        animation = animation,
        testTag = "sub_setting_$highlightKey",
        onClick = {
            MochiSettingsHighlight.trigger(highlightKey)
            onItemClick(setting)
        },
    )

    return listOf(
        // Appearance
        sub(
            title = "Blur & Obsidian Chrome",
            subtitle = "Toggle blur, quality & blur strength (px)",
            categoryLabel = "Appearance",
            keywords = "blur glass disable frost quality progressive strength radius",
            setting = Setting.APPEARANCE,
            highlightKey = "appearance_blur",
            iconRes = R.drawable.mochy_ic_discover_tune,
            animation = SettingsIconAnimation.PULSE,
        ),
        sub(
            title = "Navigation Bar Style",
            subtitle = "Curved Obsidian Dock or Floating Glass",
            categoryLabel = "Appearance",
            keywords = "navigation dock bottom bar curved floating glass",
            setting = Setting.APPEARANCE,
            highlightKey = "appearance_nav_style",
            iconRes = R.drawable.mochy_sliders,
        ),
        sub(
            title = "Player Slider Style",
            subtitle = "Standard, Wavy, Thick or Simple seekbar",
            categoryLabel = "Appearance",
            keywords = "slider seekbar wavy thick simple standard",
            setting = Setting.APPEARANCE,
            highlightKey = "appearance_slider_style",
            iconRes = R.drawable.mochy_ic_linear_scale,
        ),
        sub(
            title = "Pure AMOLED Black & Palette",
            subtitle = "OLED pitch black, dynamic colors & fonts",
            categoryLabel = "Appearance",
            keywords = "pure black oled amoled theme palette dynamic colors system font mesh",
            setting = Setting.APPEARANCE,
            highlightKey = "appearance_theme_colors",
            iconRes = R.drawable.mochy_ic_discover_tune,
            animation = SettingsIconAnimation.PULSE,
        ),
        // Player
        sub(
            title = "Autoplay & Background Play",
            subtitle = "Play next video automatically or keep playing in background",
            categoryLabel = "Player",
            keywords = "autoplay next background audio play resume pip picture in picture",
            setting = Setting.PLAYER,
            highlightKey = "player_playback",
            iconRes = R.drawable.mochy_ic_autoplay,
            animation = SettingsIconAnimation.BOUNCE,
        ),
        sub(
            title = "Default Playback Speed & Seekbar Previews",
            subtitle = "Adjust speed, timeout & seekbar thumbnails",
            categoryLabel = "Player",
            keywords = "playback speed timeout auto hide seekbar thumbnails orientation",
            setting = Setting.PLAYER,
            highlightKey = "player_interface",
            iconRes = R.drawable.mochy_ic_discover_tune,
        ),
        // Gestures
        sub(
            title = "Swipe Seek & Sensitivity",
            subtitle = "Horizontal drag seeking & sensitivity multiplier",
            categoryLabel = "Gestures",
            keywords = "seek swipe drag horizontal sensitivity",
            setting = Setting.GESTURES,
            highlightKey = "gesture_seek",
            iconRes = R.drawable.mochy_swipe,
        ),
        sub(
            title = "Brightness & Volume Swipes",
            subtitle = "Vertical edge gestures & drag sensitivity",
            categoryLabel = "Gestures",
            keywords = "brightness volume vertical edge swipe",
            setting = Setting.GESTURES,
            highlightKey = "gesture_vertical",
            iconRes = R.drawable.mochy_swipe,
        ),
        sub(
            title = "Double Tap, Zoom & Long Press Speed",
            subtitle = "Tap skip increment, pinch zoom & 2x hold speed",
            categoryLabel = "Gestures",
            keywords = "double tap pinch zoom pan long press speed increment",
            setting = Setting.GESTURES,
            highlightKey = "gesture_taps",
            iconRes = R.drawable.mochy_ic_touch_hold,
            animation = SettingsIconAnimation.BOUNCE,
        ),
        // Lyrics
        sub(
            title = "Lyrics Style Carousel",
            subtitle = "Live Karaoke, Synced Line-by-Line or Plain Text",
            categoryLabel = "Lyrics",
            keywords = "lyrics mode karaoke synced plain enhanced glow",
            setting = Setting.LYRICS,
            highlightKey = "lyrics_style",
            iconRes = R.drawable.mochy_lyrics_card,
            animation = SettingsIconAnimation.PULSE,
        ),
        sub(
            title = "Lyrics Text Size, Spacing & Blur",
            subtitle = "Typography scale, line gap & inactive blur",
            categoryLabel = "Lyrics",
            keywords = "lyrics font size spacing blur auto scroll click seek romanize",
            setting = Setting.LYRICS,
            highlightKey = "lyrics_typography",
            iconRes = R.drawable.mochy_lyrics_card,
        ),
        sub(
            title = "Lyrics Providers",
            subtitle = "LrcLib, BetterLyrics, Kugou, Paxsenix & NetEase",
            categoryLabel = "Lyrics",
            keywords = "provider lrclib betterlyrics kugou paxsenix netease",
            setting = Setting.LYRICS,
            highlightKey = "lyrics_providers",
            iconRes = R.drawable.mochy_lyrics_card,
        ),
        // Audio, Decoder, Subtitle
        sub(
            title = "Volume Boost & Equalizer",
            subtitle = "Extra gain amplification, audio focus & headset pause",
            categoryLabel = "Audio",
            keywords = "volume boost gain equalizer focus system volume headset",
            setting = Setting.AUDIO,
            highlightKey = "audio_controls",
            iconRes = R.drawable.mochy_ic_graphic_eq,
            animation = SettingsIconAnimation.BOUNCE,
        ),
        sub(
            title = "Hardware vs Software Decoder",
            subtitle = "Priority between HW+, MediaCodec & FFmpeg/libmpv",
            categoryLabel = "Decoder",
            keywords = "decoder hardware software priority libmpv ffmpeg codec",
            setting = Setting.DECODER,
            highlightKey = "decoder_priority",
            iconRes = R.drawable.mochy_ic_memory,
        ),
        sub(
            title = "Subtitle Style & AI Translation",
            subtitle = "Font, bold text, encoding & cached translations",
            categoryLabel = "Subtitle",
            keywords = "subtitle font size bold encoding charset ass translation",
            setting = Setting.SUBTITLE,
            highlightKey = "subtitle_appearance",
            iconRes = R.drawable.mochy_ic_translate,
            animation = SettingsIconAnimation.PULSE,
        ),
        // Media Library & Storage
        sub(
            title = "Folders & Thumbnail Generation",
            subtitle = "Hidden folders, thumbnail extraction strategy & sorting",
            categoryLabel = "Media Library",
            keywords = "folders directories hidden thumbnail strategy hybrid first frame",
            setting = Setting.MEDIA_LIBRARY,
            highlightKey = "library_folders",
            iconRes = R.drawable.folder_thumb,
            animation = SettingsIconAnimation.GROW,
        ),
        sub(
            title = "Telegram Cache & Auto-Delete",
            subtitle = "Storage quota slider, Wi-Fi/Cellular download limits",
            categoryLabel = "Storage",
            keywords = "telegram cache auto delete limit wifi mobile data storage",
            setting = Setting.STORAGE,
            highlightKey = "storage_cache",
            iconRes = R.drawable.storage,
        ),
        sub(
            title = "Clear Thumbnail Cache & Reset Settings",
            subtitle = "Housekeeping & factory preference restore",
            categoryLabel = "General",
            keywords = "reset clear thumbnail cache default preferences",
            setting = Setting.GENERAL,
            highlightKey = "general_maintenance",
            iconRes = R.drawable.mochy_ic_replay,
            animation = SettingsIconAnimation.SPIN,
        ),
        sub(
            title = "Discord Rich Presence Toggle & Customization",
            subtitle = "Live Watching activity, quality placeholders & buttons",
            categoryLabel = "Discord",
            keywords = "discord rpc rich presence status oauth token watching playing",
            setting = Setting.DISCORD,
            highlightKey = "discord_rpc_toggle",
            iconRes = NextIcons.Discord,
            animation = SettingsIconAnimation.PULSE,
        ),
    )
}

@Composable
private fun AllSettingsCardGroup(
    title: String,
    items: List<AllSettingsRowItem>,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.animateContentSize(animationSpec = tween(220)),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = title.uppercase(),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.9.sp,
            color = MochiSettingsColors.TextSecondary,
            modifier = Modifier.padding(horizontal = 6.dp),
        )
        MochiSettingsCard(
            containerColor = MochiSettingsColors.Card,
            borderColor = MochiSettingsColors.Border,
            cornerRadius = 22.dp,
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                items.forEachIndexed { index, item ->
                    val interactionSource = remember { MutableInteractionSource() }
                    val isPressed by interactionSource.collectIsPressedAsState()
                    var animTrigger by remember { mutableIntStateOf(0) }
                    val rowBg by animateColorAsState(
                        targetValue = if (isPressed) MochiSettingsColors.Row.copy(alpha = 0.65f) else MochiSettingsColors.Card,
                        animationSpec = tween(140),
                        label = "row_press_bg",
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 60.dp)
                            .background(rowBg)
                            .mochyItemPress(interactionSource, pressedScale = 0.985f)
                            .clickable(
                                interactionSource = interactionSource,
                                indication = null,
                                onClick = {
                                    animTrigger++
                                    item.onClick()
                                },
                            )
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                            .testTag(item.testTag),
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
                            AnimatedContent(
                                targetState = item.isLoading,
                                transitionSpec = { fadeIn(tween(150)).togetherWith(fadeOut(tween(150))) },
                                label = "settings_row_icon_loading",
                            ) { loading ->
                                when {
                                    loading -> CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = MochiSettingsColors.AccentWhite,
                                    )
                                    item.iconRes != 0 -> AnimatedSettingsIcon(
                                        painter = painterResource(id = item.iconRes),
                                        animationType = item.animation,
                                        tint = MochiSettingsColors.TextPrimary,
                                        triggerKey = animTrigger,
                                        iconSize = 19.dp,
                                    )
                                    item.iconVector != null -> AnimatedSettingsIcon(
                                        icon = item.iconVector,
                                        animationType = item.animation,
                                        tint = MochiSettingsColors.TextPrimary,
                                        triggerKey = animTrigger,
                                        iconSize = 19.dp,
                                    )
                                }
                            }
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = item.title,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium,
                                color = MochiSettingsColors.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = item.subtitle,
                                style = MaterialTheme.typography.bodySmall,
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

                    if (index < items.lastIndex) {
                        HorizontalDivider(
                            modifier = Modifier.padding(start = 68.dp, end = 16.dp),
                            thickness = 0.6.dp,
                            color = MochiSettingsColors.Divider,
                        )
                    }
                }
            }
        }
    }
}
