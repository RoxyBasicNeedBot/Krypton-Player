package dev.roxy.kryptonplayer.settings.screens.medialibrary

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.roxy.kryptonplayer.core.model.MediaLayoutMode
import dev.roxy.kryptonplayer.core.model.MediaViewMode
import dev.roxy.kryptonplayer.core.model.ThumbnailGenerationStrategy
import dev.roxy.kryptonplayer.core.ui.R
import dev.roxy.kryptonplayer.core.ui.components.ClickablePreferenceItem
import dev.roxy.kryptonplayer.core.ui.components.MochiCategoryHeroCard
import dev.roxy.kryptonplayer.core.ui.components.MochiPreviewFrame
import dev.roxy.kryptonplayer.core.ui.components.MochiSectionLabel
import dev.roxy.kryptonplayer.core.ui.components.MochiSettingsCard
import dev.roxy.kryptonplayer.core.ui.components.MochiSettingsColors
import dev.roxy.kryptonplayer.core.ui.components.MochiSubScreenTopBar
import dev.roxy.kryptonplayer.core.ui.components.PreferenceSwitch
import dev.roxy.kryptonplayer.core.ui.components.mochyHighlightTarget
import dev.roxy.kryptonplayer.core.ui.components.mochyItemPress
import dev.roxy.kryptonplayer.core.ui.designsystem.NextIcons
import dev.roxy.kryptonplayer.core.ui.theme.KryptonPlayerTheme

@Composable
fun MediaLibraryPreferencesScreen(
    onNavigateUp: () -> Unit,
    onFolderSettingClick: () -> Unit = {},
    onThumbnailSettingClick: () -> Unit = {},
    viewModel: MediaLibraryPreferencesViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    MediaLibraryPreferencesContent(
        uiState = uiState,
        onNavigateUp = onNavigateUp,
        onFolderSettingClick = onFolderSettingClick,
        onThumbnailSettingClick = onThumbnailSettingClick,
        onEvent = viewModel::onEvent,
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun MediaLibraryPreferencesContent(
    uiState: MediaLibraryPreferencesUiState,
    onNavigateUp: () -> Unit,
    onFolderSettingClick: () -> Unit,
    onThumbnailSettingClick: () -> Unit,
    onEvent: (MediaLibraryPreferencesUiEvent) -> Unit,
) {
    val preferences = uiState.preferences
    val resumeBadge = if (preferences.markLastPlayedMedia) "Resume Badge On" else "Resume Badge Off"
    val layoutBadge = when (preferences.mediaLayoutMode) {
        MediaLayoutMode.LIST -> "List Layout"
        MediaLayoutMode.GRID -> "Grid Layout"
    }
    val viewBadge = when (preferences.mediaViewMode) {
        MediaViewMode.FOLDER_TREE -> "Tree View"
        MediaViewMode.FOLDERS -> "Folders View"
        MediaViewMode.VIDEOS -> "Videos View"
    }

    Scaffold(
        topBar = {
            MochiSubScreenTopBar(
                title = stringResource(id = R.string.media_library),
                onNavigateUp = onNavigateUp,
            )
        },
        containerColor = MochiSettingsColors.Canvas,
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
                    .padding(horizontal = 16.dp),
            ) {
                Spacer(modifier = Modifier.height(14.dp))

                MochiCategoryHeroCard(
                    lottieRes = R.raw.mochy_anim_library_stack,
                    title = "Media Library",
                    subtitle = "Folder scanning, resume badges & card metadata",
                    badges = listOf(resumeBadge, layoutBadge, viewBadge),
                    lottieSize = 44.dp,
                    lottieSpeed = 0.7f,
                )

                MochiSectionLabel(text = "Card Field Preview")
                InteractiveMediaRowPreviewCard(
                    initialShowThumbnail = preferences.showThumbnailField,
                    initialShowDuration = preferences.showDurationField,
                    initialShowResolution = preferences.showResolutionField,
                    initialShowProgress = preferences.showPlayedProgress,
                    markLastPlayedMedia = preferences.markLastPlayedMedia,
                )

                MochiSectionLabel(text = stringResource(id = R.string.media_library))
                Column(
                    verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                ) {
                    PreferenceSwitch(
                        title = stringResource(id = R.string.mark_last_played_media),
                        description = stringResource(
                            id = R.string.mark_last_played_media_desc,
                        ),
                        icon = NextIcons.Check,
                        isChecked = preferences.markLastPlayedMedia,
                        onClick = { onEvent(MediaLibraryPreferencesUiEvent.ToggleMarkLastPlayedMedia) },
                        isFirstItem = true,
                        isLastItem = true,
                    )
                }

                MochiSectionLabel(text = stringResource(id = R.string.scan))
                Column(
                    modifier = Modifier.mochyHighlightTarget("library_folders", cornerRadius = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                ) {
                    ClickablePreferenceItem(
                        title = stringResource(id = R.string.manage_folders),
                        description = stringResource(id = R.string.manage_folders_desc),
                        icon = NextIcons.FolderOff,
                        onClick = onFolderSettingClick,
                        isFirstItem = true,
                        isLastItem = true,
                    )
                }

                MochiSectionLabel(text = stringResource(id = R.string.thumbnail))
                Column(
                    verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                ) {
                    ClickablePreferenceItem(
                        title = stringResource(id = R.string.thumbnail_generation),
                        description = when (preferences.thumbnailGenerationStrategy) {
                            ThumbnailGenerationStrategy.FIRST_FRAME -> stringResource(id = R.string.first_frame)
                            ThumbnailGenerationStrategy.FRAME_AT_PERCENTAGE -> stringResource(R.string.frame_at_position)
                            ThumbnailGenerationStrategy.HYBRID -> stringResource(id = R.string.hybrid)
                        },
                        icon = NextIcons.Image,
                        onClick = onThumbnailSettingClick,
                        isFirstItem = true,
                        isLastItem = true,
                    )
                }

                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }
}

/**
 * Interactive Mochi preview card illustrating in real time how toggling thumbnail, duration,
 * resolution, playback progress, and last-played badges affects a library row card.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InteractiveMediaRowPreviewCard(
    initialShowThumbnail: Boolean,
    initialShowDuration: Boolean,
    initialShowResolution: Boolean,
    initialShowProgress: Boolean,
    markLastPlayedMedia: Boolean,
) {
    var showThumbnail by remember(initialShowThumbnail) { mutableStateOf(initialShowThumbnail) }
    var showDuration by remember(initialShowDuration) { mutableStateOf(initialShowDuration) }
    var showResolution by remember(initialShowResolution) { mutableStateOf(initialShowResolution) }
    var showProgress by remember(initialShowProgress) { mutableStateOf(initialShowProgress) }

    MochiSettingsCard(cornerRadius = 20.dp) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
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
                        text = "Row Metadata Preview",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = MochiSettingsColors.TextPrimary,
                    )
                    Text(
                        text = "Tap chips below to preview library card fields live",
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                        color = MochiSettingsColors.TextSecondary,
                    )
                }

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MochiSettingsColors.IconBadge,
                    border = BorderStroke(0.6.dp, MochiSettingsColors.BorderSubtle),
                    modifier = Modifier.size(34.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(id = R.drawable.mochy_ic_autoplay),
                            contentDescription = null,
                            tint = MochiSettingsColors.TextPrimary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            MochiPreviewFrame(cornerRadius = 14.dp) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                ) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = MochiSettingsColors.CardElevated,
                        border = BorderStroke(0.75.dp, MochiSettingsColors.Border),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            AnimatedVisibility(
                                visible = showThumbnail,
                                enter = fadeIn(tween(180)) + expandHorizontally(tween(220)),
                                exit = fadeOut(tween(150)) + shrinkHorizontally(tween(200)),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(width = 92.dp, height = 54.dp)
                                        .clip(RoundedCornerShape(9.dp))
                                        .background(
                                            Brush.linearGradient(
                                                colors = listOf(
                                                    Color(0xFF1F2430),
                                                    Color(0xFF11131A),
                                                ),
                                            ),
                                        )
                                        .border(0.6.dp, MochiSettingsColors.BorderSubtle, RoundedCornerShape(9.dp)),
                                ) {
                                    Icon(
                                        painter = painterResource(id = R.drawable.mochy_ic_autoplay),
                                        contentDescription = null,
                                        tint = MochiSettingsColors.TextPrimary.copy(alpha = 0.85f),
                                        modifier = Modifier
                                            .align(Alignment.Center)
                                            .size(20.dp),
                                    )

                                    if (showDuration) {
                                        Surface(
                                            modifier = Modifier
                                                .align(Alignment.BottomEnd)
                                                .padding(end = 5.dp, bottom = if (showProgress) 6.dp else 4.dp),
                                            shape = RoundedCornerShape(4.dp),
                                            color = Color.Black.copy(alpha = 0.78f),
                                        ) {
                                            Text(
                                                text = "24:18",
                                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    fontSize = 9.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                ),
                                                color = MochiSettingsColors.TextPrimary,
                                            )
                                        }
                                    }

                                    if (showProgress) {
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.BottomStart)
                                                .fillMaxWidth()
                                                .height(3.dp)
                                                .background(Color.White.copy(alpha = 0.14f)),
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth(0.62f)
                                                    .fillMaxHeight()
                                                    .background(MochiSettingsColors.AccentWhite),
                                            )
                                        }
                                    }
                                }
                            }

                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Text(
                                    text = "Cyberpunk_Edgerunners_E06.mkv",
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    ),
                                    color = MochiSettingsColors.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )

                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    if (markLastPlayedMedia) {
                                        PreviewMetadataTag(
                                            label = "Last Played",
                                            highlighted = true,
                                        )
                                    }
                                    if (showResolution) {
                                        PreviewMetadataTag(label = "2160p")
                                    }
                                    if (showDuration && !showThumbnail) {
                                        PreviewMetadataTag(label = "24:18")
                                    }
                                    if (showProgress) {
                                        PreviewMetadataTag(label = "62% watched")
                                    }
                                    if (!markLastPlayedMedia && !showResolution && (!showDuration || showThumbnail) && !showProgress) {
                                        Text(
                                            text = "Minimal title-only metadata",
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                                            color = MochiSettingsColors.TextMuted,
                                        )
                                    }
                                }

                                if (showProgress && !showThumbnail) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(3.dp)
                                            .clip(RoundedCornerShape(2.dp))
                                            .background(Color.White.copy(alpha = 0.12f)),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth(0.62f)
                                                .fillMaxHeight()
                                                .background(MochiSettingsColors.AccentWhite),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            HorizontalDivider(
                thickness = 0.6.dp,
                color = MochiSettingsColors.Divider,
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PreviewFieldChip(
                    label = "Thumbnail",
                    selected = showThumbnail,
                    onClick = { showThumbnail = !showThumbnail },
                )
                PreviewFieldChip(
                    label = "Duration",
                    selected = showDuration,
                    onClick = { showDuration = !showDuration },
                )
                PreviewFieldChip(
                    label = "Resolution",
                    selected = showResolution,
                    onClick = { showResolution = !showResolution },
                )
                PreviewFieldChip(
                    label = "Progress",
                    selected = showProgress,
                    onClick = { showProgress = !showProgress },
                )
            }
        }
    }
}

@Composable
private fun PreviewMetadataTag(
    label: String,
    highlighted: Boolean = false,
) {
    Surface(
        shape = RoundedCornerShape(5.dp),
        color = if (highlighted) MochiSettingsColors.AccentWhite.copy(alpha = 0.14f) else MochiSettingsColors.Row,
        border = BorderStroke(
            width = 0.6.dp,
            color = if (highlighted) MochiSettingsColors.AccentWhite.copy(alpha = 0.35f) else MochiSettingsColors.BorderSubtle,
        ),
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.sp,
                fontWeight = if (highlighted) FontWeight.SemiBold else FontWeight.Medium,
            ),
            color = if (highlighted) MochiSettingsColors.TextPrimary else MochiSettingsColors.TextSecondary,
        )
    }
}

@Composable
private fun PreviewFieldChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val chipShape = RoundedCornerShape(9.dp)
    val bgColor by animateColorAsState(
        targetValue = if (selected) MochiSettingsColors.Row else MochiSettingsColors.Stage,
        animationSpec = tween(160),
        label = "preview_chip_bg",
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) Color.White.copy(alpha = 0.24f) else MochiSettingsColors.BorderSubtle,
        animationSpec = tween(160),
        label = "preview_chip_border",
    )

    Surface(
        modifier = Modifier
            .mochyItemPress(interactionSource = interactionSource, pressedScale = 0.96f)
            .clip(chipShape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
        shape = chipShape,
        color = bgColor,
        border = BorderStroke(0.75.dp, borderColor),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(if (selected) MochiSettingsColors.AccentWhite else MochiSettingsColors.TextMuted),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontSize = 11.5.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                ),
                color = if (selected) MochiSettingsColors.TextPrimary else MochiSettingsColors.TextSecondary,
            )
        }
    }
}

@PreviewLightDark
@Composable
private fun MediaLibraryPreferencesScreenPreview() {
    KryptonPlayerTheme {
        MediaLibraryPreferencesContent(
            uiState = MediaLibraryPreferencesUiState(),
            onNavigateUp = {},
            onFolderSettingClick = {},
            onThumbnailSettingClick = {},
            onEvent = {},
        )
    }
}
