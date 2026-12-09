package dev.roxy.kryptonplayer.settings.screens.medialibrary

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.roxy.kryptonplayer.core.ui.R
import dev.roxy.kryptonplayer.core.ui.base.DataState
import dev.roxy.kryptonplayer.core.ui.components.LottieStickerImage
import dev.roxy.kryptonplayer.core.ui.components.MochiSettingsCard
import dev.roxy.kryptonplayer.core.ui.components.MochiSettingsColors
import dev.roxy.kryptonplayer.core.ui.components.MochiSubScreenTopBar
import dev.roxy.kryptonplayer.core.ui.components.SelectablePreference
import dev.roxy.kryptonplayer.core.ui.theme.KryptonPlayerTheme

@Composable
fun FolderPreferencesScreen(
    onNavigateUp: () -> Unit,
    viewModel: FolderPreferencesViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle(minActiveState = Lifecycle.State.RESUMED)

    FolderPreferencesContent(
        uiState = uiState,
        onNavigateUp = onNavigateUp,
        onEvent = viewModel::onEvent,
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun FolderPreferencesContent(
    uiState: FolderPreferencesUiState,
    onNavigateUp: () -> Unit,
    onEvent: (FolderPreferencesUiEvent) -> Unit,
) {
    Scaffold(
        topBar = {
            MochiSubScreenTopBar(
                title = stringResource(id = R.string.manage_folders),
                onNavigateUp = onNavigateUp,
            )
        },
        containerColor = MochiSettingsColors.Canvas,
    ) { innerPadding ->
        when (uiState.foldersDataState) {
            is DataState.Loading -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                ) {
                    LoadingIndicator(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(56.dp),
                        color = MochiSettingsColors.AccentWhite,
                    )
                }
            }

            is DataState.Success -> {
                val folders = uiState.foldersDataState.value
                val excludedCount = folders.count { it.path in uiState.preferences.excludeFolders }

                if (folders.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                            .padding(horizontal = 16.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        EmptyFoldersStateCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 620.dp),
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        FolderSummaryPill(
                            excludedCount = excludedCount,
                            totalCount = folders.size,
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 620.dp)
                                .padding(start = 16.dp, end = 16.dp, top = 14.dp),
                        )

                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .widthIn(max = 620.dp),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                        ) {
                            itemsIndexed(folders) { index, folder ->
                                SelectablePreference(
                                    title = folder.name,
                                    description = folder.path,
                                    selected = folder.path in uiState.preferences.excludeFolders,
                                    onClick = { onEvent(FolderPreferencesUiEvent.UpdateExcludeList(folder.path)) },
                                    isFirstItem = index == 0,
                                    isLastItem = index == folders.lastIndex,
                                )
                            }
                        }
                    }
                }
            }

            is DataState.Error -> Unit
        }
    }
}

/**
 * Sleek obsidian summary pill displaying active and excluded folder counts above the folder list.
 */
@Composable
private fun FolderSummaryPill(
    excludedCount: Int,
    totalCount: Int,
    modifier: Modifier = Modifier,
) {
    val activeCount = (totalCount - excludedCount).coerceAtLeast(0)

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = MochiSettingsColors.Card,
        border = BorderStroke(0.75.dp, MochiSettingsColors.Border),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MochiSettingsColors.IconBadge,
                border = BorderStroke(0.6.dp, MochiSettingsColors.BorderSubtle),
                modifier = Modifier.size(36.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        painter = painterResource(id = R.drawable.mochy_ic_sdcard),
                        contentDescription = null,
                        tint = MochiSettingsColors.TextPrimary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                Text(
                    text = "Library Folder Scope",
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = MochiSettingsColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "$activeCount active in media scan",
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp),
                    color = MochiSettingsColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Surface(
                shape = RoundedCornerShape(9.dp),
                color = MochiSettingsColors.Row,
                border = BorderStroke(0.6.dp, MochiSettingsColors.BorderSubtle),
            ) {
                Text(
                    text = "$excludedCount / $totalCount excluded",
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = MochiSettingsColors.TextPrimary,
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * Matte obsidian empty state card with animated duck Lottie sticker when no media folders are indexed.
 */
@Composable
private fun EmptyFoldersStateCard(
    modifier: Modifier = Modifier,
) {
    MochiSettingsCard(
        modifier = modifier,
        cornerRadius = 22.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MochiSettingsColors.Stage,
                border = BorderStroke(0.75.dp, MochiSettingsColors.BorderSubtle),
                modifier = Modifier.size(116.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    LottieStickerImage(
                        resId = R.raw.anim_duck_empty,
                        size = 96.dp,
                        contentDescription = "No folders found",
                    )
                }
            }

            Text(
                text = "No Video Folders Found",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MochiSettingsColors.TextPrimary,
                textAlign = TextAlign.Center,
            )

            Text(
                text = "Indexed media folders from your storage will appear here so you can include or exclude them.",
                style = MaterialTheme.typography.bodySmall,
                color = MochiSettingsColors.TextSecondary,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@PreviewLightDark
@Composable
private fun FolderPreferencesScreenPreview() {
    KryptonPlayerTheme {
        FolderPreferencesContent(
            uiState = FolderPreferencesUiState(),
            onNavigateUp = {},
            onEvent = {},
        )
    }
}
