package dev.roxy.kryptonplayer.settings.screens.medialibrary

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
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
import dev.roxy.kryptonplayer.core.ui.theme.JioHotstarFontFamily
import dev.roxy.kryptonplayer.core.ui.theme.KryptonPlayerTheme
import dev.roxy.kryptonplayer.feature.settings.R as SettingsR
import dev.roxy.kryptonplayer.settings.composables.settings.MochyCustomisePillSwitch
import dev.roxy.kryptonplayer.settings.composables.settings.MochySettingsSection
import dev.roxy.kryptonplayer.settings.composables.settings.MochySubColors
import dev.roxy.kryptonplayer.settings.composables.settings.MochySubSearchBar
import dev.roxy.kryptonplayer.settings.composables.settings.MochySubSettingsScaffold
import dev.roxy.kryptonplayer.settings.composables.settings.matchingQuery
import dev.roxy.kryptonplayer.settings.composables.settings.mochyLinkEntry
import dev.roxy.kryptonplayer.settings.composables.settings.mochySwitchEntry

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

@Composable
private fun MediaLibraryPreferencesContent(
    uiState: MediaLibraryPreferencesUiState,
    onNavigateUp: () -> Unit,
    onFolderSettingClick: () -> Unit,
    onThumbnailSettingClick: () -> Unit,
    onEvent: (MediaLibraryPreferencesUiEvent) -> Unit,
) {
    val preferences = uiState.preferences
    var query by rememberSaveable { mutableStateOf("") }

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

    val thumbnailStrategyLabel = when (preferences.thumbnailGenerationStrategy) {
        ThumbnailGenerationStrategy.FIRST_FRAME -> stringResource(id = R.string.first_frame)
        ThumbnailGenerationStrategy.FRAME_AT_PERCENTAGE -> stringResource(id = R.string.frame_at_position)
        ThumbnailGenerationStrategy.HYBRID -> stringResource(id = R.string.hybrid)
    }

    val libraryItems = listOf(
        mochySwitchEntry(
            key = "Mark last played media",
            title = stringResource(id = R.string.mark_last_played_media),
            description = stringResource(id = R.string.mark_last_played_media_desc),
            iconRes = SettingsR.drawable.mochy10_check,
            keywords = "last played resume badge highlight recent media",
            checked = preferences.markLastPlayedMedia,
            onCheckedChange = { onEvent(MediaLibraryPreferencesUiEvent.ToggleMarkLastPlayedMedia) },
        ),
    ).matchingQuery(query)

    val scanItems = listOf(
        mochyLinkEntry(
            key = "Manage folders",
            title = stringResource(id = R.string.manage_folders),
            value = stringResource(id = R.string.manage_folders_desc),
            iconRes = SettingsR.drawable.mochy10_folder,
            keywords = "folders directories exclude hide scan library path",
            highlightKey = "library_folders",
            onClick = onFolderSettingClick,
        ),
    ).matchingQuery(query)

    val thumbnailItems = listOf(
        mochyLinkEntry(
            key = "Thumbnail generation",
            title = stringResource(id = R.string.thumbnail_generation),
            value = thumbnailStrategyLabel,
            iconRes = SettingsR.drawable.mochy10_insert_photo,
            keywords = "thumbnail preview frame generation hybrid first position",
            onClick = onThumbnailSettingClick,
        ),
    ).matchingQuery(query)

    MochySubSettingsScaffold(
        title = stringResource(id = R.string.media_library),
        onBack = onNavigateUp,
        searchBar = {
            MochySubSearchBar(
                query = query,
                onQueryChange = { query = it },
                placeholder = "Search library settings...",
            )
        },
    ) {
        if (query.isBlank()) {
            InteractiveMediaRowPreviewCard(
                initialShowThumbnail = preferences.showThumbnailField,
                initialShowDuration = preferences.showDurationField,
                initialShowResolution = preferences.showResolutionField,
                initialShowProgress = preferences.showPlayedProgress,
                markLastPlayedMedia = preferences.markLastPlayedMedia,
                badges = listOf(resumeBadge, layoutBadge, viewBadge),
            )
            Spacer(modifier = Modifier.height(18.dp))
        }

        if (query.isNotBlank() && libraryItems.isEmpty() && scanItems.isEmpty() && thumbnailItems.isEmpty()) {
            Text(
                text = "Nothing matches \"$query\"",
                fontFamily = JioHotstarFontFamily,
                fontSize = 15.sp,
                color = Color.White.copy(alpha = 0.6f),
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 12.dp),
            )
        } else {
            MochySettingsSection(
                title = stringResource(id = R.string.media_library),
                items = libraryItems,
            )
            MochySettingsSection(
                title = stringResource(id = R.string.scan),
                items = scanItems,
            )
            MochySettingsSection(
                title = stringResource(id = R.string.thumbnail),
                items = thumbnailItems,
            )
        }

        Spacer(modifier = Modifier.height(24.dp))
    }
}

/**
 * Interactive monochrome preview card showing how toggling thumbnail, duration, resolution,
 * playback progress, and last-played badges affects a library row card.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InteractiveMediaRowPreviewCard(
    initialShowThumbnail: Boolean,
    initialShowDuration: Boolean,
    initialShowResolution: Boolean,
    initialShowProgress: Boolean,
    markLastPlayedMedia: Boolean,
    badges: List<String>,
) {
    var showThumbnail by remember(initialShowThumbnail) { mutableStateOf(initialShowThumbnail) }
    var showDuration by remember(initialShowDuration) { mutableStateOf(initialShowDuration) }
    var showResolution by remember(initialShowResolution) { mutableStateOf(initialShowResolution) }
    var showProgress by remember(initialShowProgress) { mutableStateOf(initialShowProgress) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(MochySubColors.GroupCard)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = "Row Metadata Preview",
                    fontFamily = JioHotstarFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = Color.White.copy(alpha = 0.92f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "Toggle pills below to preview card fields live",
                    fontFamily = JioHotstarFontFamily,
                    fontSize = 12.sp,
                    color = MochySubColors.Muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(MochySubColors.IconCircle),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(id = SettingsR.drawable.mochy10_play),
                    contentDescription = null,
                    tint = MochySubColors.IconInk,
                    modifier = Modifier.size(16.dp),
                )
            }
        }

        FlowRow(
            modifier = Modifier.padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            badges.forEach { badge ->
                PreviewMetadataTag(label = badge)
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(MochySubColors.LabCard)
                .padding(12.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(MochySubColors.LabRow)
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
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                Brush.linearGradient(
                                    colors = listOf(
                                        MochySubColors.FrameFill,
                                        MochySubColors.LabCard,
                                    ),
                                ),
                            ),
                    ) {
                        Icon(
                            painter = painterResource(id = SettingsR.drawable.mochy10_play),
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.85f),
                            modifier = Modifier
                                .align(Alignment.Center)
                                .size(18.dp),
                        )

                        if (showDuration) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(end = 5.dp, bottom = if (showProgress) 6.dp else 4.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(Color.Black.copy(alpha = 0.78f))
                                    .padding(horizontal = 4.dp, vertical = 1.dp),
                            ) {
                                Text(
                                    text = "24:18",
                                    fontFamily = JioHotstarFontFamily,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White,
                                )
                            }
                        }

                        if (showProgress) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .fillMaxWidth()
                                    .height(3.dp)
                                    .background(Color.White.copy(alpha = 0.16f)),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(0.62f)
                                        .fillMaxHeight()
                                        .background(Color.White),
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
                        fontFamily = JioHotstarFontFamily,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White.copy(alpha = 0.92f),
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
                                fontFamily = JioHotstarFontFamily,
                                fontSize = 10.5.sp,
                                color = MochySubColors.Muted,
                            )
                        }
                    }

                    if (showProgress && !showThumbnail) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.dp)
                                .clip(CircleShape)
                                .background(MochySubColors.Track),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.62f)
                                    .fillMaxHeight()
                                    .background(Color.White),
                            )
                        }
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    MochyCustomisePillSwitch(
                        title = "Thumbnail",
                        checked = showThumbnail,
                        onCheckedChange = { showThumbnail = it },
                    )
                }
                Box(modifier = Modifier.weight(1f)) {
                    MochyCustomisePillSwitch(
                        title = "Duration",
                        checked = showDuration,
                        onCheckedChange = { showDuration = it },
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    MochyCustomisePillSwitch(
                        title = "Resolution",
                        checked = showResolution,
                        onCheckedChange = { showResolution = it },
                    )
                }
                Box(modifier = Modifier.weight(1f)) {
                    MochyCustomisePillSwitch(
                        title = "Progress",
                        checked = showProgress,
                        onCheckedChange = { showProgress = it },
                    )
                }
            }
        }
    }
}

@Composable
private fun PreviewMetadataTag(
    label: String,
    highlighted: Boolean = false,
) {
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(
                if (highlighted) {
                    MochySubColors.IconCircle
                } else {
                    MochySubColors.SubPill
                },
            )
            .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        Text(
            text = label,
            fontFamily = JioHotstarFontFamily,
            fontSize = 10.sp,
            fontWeight = if (highlighted) FontWeight.SemiBold else FontWeight.Medium,
            color = if (highlighted) MochySubColors.IconInk else Color.White.copy(alpha = 0.78f),
            maxLines = 1,
        )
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
