package dev.roxy.kryptonplayer.settings.composables

import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.annotation.RequiresApi
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.SystemUpdate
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp as lerpDp
import androidx.compose.ui.unit.sp
import dev.roxy.kryptonplayer.core.data.update.UpdateState
import dev.roxy.kryptonplayer.core.ui.R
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
private const val SettingsTitleMorphMaxBlurPx = 14f
private val SettingsOverlayEasing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

/**
 * Dedicated "App Settings" screen opened from the featured App Settings card inside Mochi Hub.
 * Replicates Mochi Music's smooth latch-and-settle collapsing header, morphing title,
 * expandable Search Settings bar, and gradient-faded blur chrome with zero hard border lines.
 */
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
    val colorScheme = MaterialTheme.colorScheme
    val focusManager = LocalFocusManager.current
    val listState = rememberLazyListState()
    val backdrop = rememberBackdrop(colorScheme.background)

    val collapse = rememberMochyCollapseProgress(listState)
    val collapseProgress by collapse
    var titleHeightPx by remember { mutableIntStateOf(0) }

    var searchQuery by rememberSaveable { mutableStateOf("") }
    var isSearchFocused by remember { mutableStateOf(false) }
    var searchOverlayVisible by remember { mutableStateOf(false) }

    LaunchedEffect(collapse) {
        snapshotFlow { collapse.value < 0.5f }.collect { expanded ->
            if (expanded) searchOverlayVisible = false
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

    val groups = listOf(
        AllSettingsGroup(
            title = "Customisation & Interface",
            texture = MochyCardTexture.DOT_MATRIX,
            items = listOf(
                AllSettingsRowItem(
                    title = stringResource(id = R.string.appearance_name),
                    subtitle = "AMOLED black, palettes, dock & seekbar",
                    iconRes = R.drawable.palette,
                    testTag = "setting_appearance",
                    onClick = { onItemClick(Setting.APPEARANCE) },
                ),
                AllSettingsRowItem(
                    title = stringResource(id = R.string.media_library),
                    subtitle = stringResource(id = R.string.media_library_description),
                    iconRes = R.drawable.history,
                    testTag = "setting_media_library",
                    onClick = { onItemClick(Setting.MEDIA_LIBRARY) },
                ),
                AllSettingsRowItem(
                    title = "Storage & Cache",
                    subtitle = "Manage downloads, cache & local storage",
                    iconRes = R.drawable.storage,
                    testTag = "setting_storage",
                    onClick = { onItemClick(Setting.STORAGE) },
                ),
            ),
        ),
        AllSettingsGroup(
            title = "Playback & App Behaviour",
            texture = MochyCardTexture.DIAGONAL_GRAIN,
            items = listOf(
                AllSettingsRowItem(
                    title = stringResource(id = R.string.player_name),
                    subtitle = stringResource(id = R.string.player_description),
                    iconRes = R.drawable.tune,
                    testTag = "setting_player",
                    onClick = { onItemClick(Setting.PLAYER) },
                ),
                AllSettingsRowItem(
                    title = stringResource(id = R.string.gestures_name),
                    subtitle = stringResource(id = R.string.gestures_description),
                    iconRes = R.drawable.swipe,
                    testTag = "setting_gestures",
                    onClick = { onItemClick(Setting.GESTURES) },
                ),
                AllSettingsRowItem(
                    title = stringResource(id = R.string.audio),
                    subtitle = stringResource(id = R.string.audio_desc),
                    iconRes = R.drawable.equalizer,
                    testTag = "setting_audio",
                    onClick = { onItemClick(Setting.AUDIO) },
                ),
                AllSettingsRowItem(
                    title = stringResource(id = R.string.decoder),
                    subtitle = stringResource(id = R.string.decoder_desc),
                    iconRes = R.drawable.sliders,
                    testTag = "setting_decoder",
                    onClick = { onItemClick(Setting.DECODER) },
                ),
                AllSettingsRowItem(
                    title = stringResource(id = R.string.subtitle),
                    subtitle = stringResource(id = R.string.subtitle_desc),
                    iconRes = R.drawable.language,
                    testTag = "setting_subtitle",
                    onClick = { onItemClick(Setting.SUBTITLE) },
                ),
                AllSettingsRowItem(
                    title = "Lyrics",
                    subtitle = "Synced glow lyrics, style & providers",
                    iconRes = R.drawable.lyrics,
                    testTag = "setting_lyrics",
                    onClick = { onItemClick(Setting.LYRICS) },
                ),
                AllSettingsRowItem(
                    title = "Watch Party",
                    subtitle = "Telegram Cloud & synchronized playback",
                    iconRes = R.drawable.sync,
                    testTag = "setting_watch_party",
                    onClick = { onItemClick(Setting.WATCH_PARTY) },
                ),
            ),
        ),
        AllSettingsGroup(
            title = "System & Data",
            texture = MochyCardTexture.DOT_MATRIX,
            items = listOf(
                AllSettingsRowItem(
                    title = stringResource(id = R.string.general_name),
                    subtitle = stringResource(id = R.string.general_description),
                    iconRes = R.drawable.contrast,
                    testTag = "setting_general",
                    onClick = { onItemClick(Setting.GENERAL) },
                ),
                AllSettingsRowItem(
                    title = "Statistics",
                    subtitle = "Watch history & folder breakdown",
                    iconRes = R.drawable.stats,
                    testTag = "setting_stats",
                    onClick = { onItemClick(Setting.STATS) },
                ),
                AllSettingsRowItem(
                    title = "Backup & Restore",
                    subtitle = "Export, import & migrate preferences",
                    iconRes = R.drawable.backup,
                    testTag = "setting_backup_restore",
                    onClick = { onItemClick(Setting.BACKUP_RESTORE) },
                ),
            ),
        ),
        AllSettingsGroup(
            title = "Updates, Credits & About",
            texture = MochyCardTexture.CONCENTRIC_RADAR,
            items = listOf(
                AllSettingsRowItem(
                    title = "Updates",
                    subtitle = updateSubtitle,
                    iconVector = Icons.Rounded.SystemUpdate,
                    isLoading = isChecking,
                    testTag = "setting_check_updates",
                    onClick = onUpdateAction,
                ),
                AllSettingsRowItem(
                    title = stringResource(id = R.string.about_name),
                    subtitle = "Lead developer, contributors, support & licenses",
                    iconRes = R.drawable.info,
                    testTag = "setting_about",
                    onClick = { onItemClick(Setting.ABOUT) },
                ),
            ),
        ),
    )

    val filteredItems = remember(searchQuery, groups) {
        val q = searchQuery.trim()
        if (q.isEmpty()) {
            emptyList()
        } else {
            groups.flatMap { group ->
                group.items.filter { item ->
                    item.title.contains(q, ignoreCase = true) ||
                        item.subtitle.contains(q, ignoreCase = true) ||
                        group.title.contains(q, ignoreCase = true)
                }
            }
        }
    }

    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val expandedContentTop = SettingsExpandedHeaderHeight + SettingsSearchBarHeight + SettingsSearchGap

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colorScheme.background),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .layerBackdrop(backdrop)
                .background(colorScheme.background),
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
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                item(key = "all_settings_header_spacer") {
                    Spacer(
                        modifier = Modifier
                            .statusBarsPadding()
                            .height(expandedContentTop),
                    )
                }

                if (searchQuery.isNotBlank()) {
                    if (filteredItems.isEmpty()) {
                        item(key = "all_settings_search_empty") {
                            Text(
                                text = "No settings match \"$searchQuery\"",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 12.dp),
                            )
                        }
                    } else {
                        item(key = "all_settings_search_results") {
                            AllSettingsCardGroup(
                                title = "Search Results",
                                texture = MochyCardTexture.DOT_MATRIX,
                                items = filteredItems,
                            )
                        }
                    }
                } else {
                    groups.forEachIndexed { idx, group ->
                        item(key = "group_${group.title}") {
                            MochyStaggeredReveal(index = idx) {
                                AllSettingsCardGroup(
                                    title = group.title,
                                    texture = group.texture,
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

        // Progressive blur & seamless fade scrim behind the collapsing header (no bottom border line)
        MochyScrollBlurHeader(
            scrollFraction = collapseProgress,
            backdrop = backdrop,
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

        // Fixed header buttons + smooth diagonal morphing title + warping Search Settings pill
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
                    color = Color(0xFF2C2C2E).copy(alpha = 0.88f),
                    border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.14f)),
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
                            imageVector = NextIcons.ArrowBack,
                            contentDescription = stringResource(id = R.string.navigate_up),
                            tint = colorScheme.onSurface,
                            modifier = Modifier.size(19.dp),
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
                        color = Color(0xFF2C2C2E).copy(alpha = 0.88f),
                        border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.14f)),
                        modifier = Modifier.size(SettingsActionButtonSize),
                    ) {
                        IconButton(
                            onClick = onMoreMenuClick,
                            modifier = Modifier.testTag("all_settings_more_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = "Quick actions",
                                tint = colorScheme.onSurface,
                                modifier = Modifier.size(19.dp),
                            )
                        }
                    }
                    moreMenuContent()
                }

                // Morphing Headline: large bold "App Settings" shrinks & glides beside Back button on scroll
                Text(
                    text = "App Settings",
                    style = MaterialTheme.typography.headlineLarge,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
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
                            renderEffect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && blurPx > 0.5f) {
                                createTitleMorphBlurEffect(blurPx)
                            } else {
                                null
                            }
                        },
                )
            }

            // Warping Search Pill -> circular top-bar Search icon beside MoreVert when collapsed
            val iconTappable by remember { derivedStateOf { collapse.value > 0.6f } }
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
                    .background(Color(0xFF1C1C1E).copy(alpha = 0.94f))
                    .border(0.8.dp, Color.White.copy(alpha = 0.14f), CircleShape),
            ) {
                if (!iconTappable && !searchOverlayVisible) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { alpha = (1f - collapse.value / 0.6f).coerceIn(0f, 1f) },
                    ) {
                        SettingsSearchField(
                            query = searchQuery,
                            onQueryChange = { searchQuery = it },
                            onFocusChanged = { isSearchFocused = it },
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = ((collapse.value - 0.45f) / 0.55f).coerceIn(0f, 1f) }
                        .clip(CircleShape)
                        .then(
                            if (iconTappable) {
                                Modifier.clickable { searchOverlayVisible = !searchOverlayVisible }
                            } else {
                                Modifier
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (searchOverlayVisible) NextIcons.Close else NextIcons.Search,
                        contentDescription = if (searchOverlayVisible) "Hide search" else "Search settings",
                        tint = Color.White,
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
                    color = Color(0xFF1C1C1E),
                    border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.16f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(SettingsSearchBarHeight),
                ) {
                    SettingsSearchField(
                        query = searchQuery,
                        onQueryChange = { searchQuery = it },
                        onFocusChanged = { isSearchFocused = it },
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
            tint = Color.White.copy(alpha = 0.56f),
            modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.width(10.dp))
        Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (query.isEmpty()) {
                Text(
                    text = "Search settings",
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp),
                    color = Color.White.copy(alpha = 0.48f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = TextStyle(
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Normal,
                ),
                cursorBrush = SolidColor(Color.White),
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { onFocusChanged(it.isFocused) },
            )
        }
        if (query.isNotEmpty()) {
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                imageVector = NextIcons.Close,
                contentDescription = "Clear search",
                tint = Color.White.copy(alpha = 0.72f),
                modifier = Modifier
                    .size(18.dp)
                    .clip(CircleShape)
                    .clickable { onQueryChange("") },
            )
        }
    }
}

private data class AllSettingsGroup(
    val title: String,
    val texture: MochyCardTexture,
    val items: List<AllSettingsRowItem>,
)

private data class AllSettingsRowItem(
    val title: String,
    val subtitle: String,
    @DrawableRes val iconRes: Int = 0,
    val iconVector: ImageVector? = null,
    val isLoading: Boolean = false,
    val testTag: String,
    val onClick: () -> Unit,
)

@Composable
private fun AllSettingsCardGroup(
    title: String,
    texture: MochyCardTexture,
    items: List<AllSettingsRowItem>,
) {
    val colorScheme = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title.uppercase(),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.9.sp,
            color = colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
            modifier = Modifier.padding(horizontal = 6.dp),
        )
        MochyGlassCard(
            modifier = Modifier.fillMaxWidth(),
            texture = texture,
            cornerRadius = 22.dp,
            enable3DTilt = false,
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                items.forEachIndexed { index, item ->
                    val interactionSource = remember { MutableInteractionSource() }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 60.dp)
                            .mochyItemPress(interactionSource, pressedScale = 0.985f)
                            .clickable(
                                interactionSource = interactionSource,
                                indication = null,
                                onClick = item.onClick,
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
                                .background(Color.White.copy(alpha = 0.08f))
                                .border(0.65.dp, Color.White.copy(alpha = 0.13f), RoundedCornerShape(11.dp)),
                            contentAlignment = Alignment.Center,
                        ) {
                            when {
                                item.isLoading -> CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = colorScheme.primary,
                                )
                                item.iconRes != 0 -> Icon(
                                    painter = painterResource(id = item.iconRes),
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(19.dp),
                                )
                                item.iconVector != null -> Icon(
                                    imageVector = item.iconVector,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(19.dp),
                                )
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
                                color = colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = item.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = null,
                            tint = colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                            modifier = Modifier.size(20.dp),
                        )
                    }

                    if (index < items.lastIndex) {
                        HorizontalDivider(
                            modifier = Modifier.padding(start = 68.dp, end = 16.dp),
                            thickness = 0.6.dp,
                            color = Color.White.copy(alpha = 0.07f),
                        )
                    }
                }
            }
        }
    }
}
