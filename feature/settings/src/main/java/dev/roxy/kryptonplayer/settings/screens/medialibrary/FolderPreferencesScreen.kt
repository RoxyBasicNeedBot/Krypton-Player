package dev.roxy.kryptonplayer.settings.screens.medialibrary

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import dev.roxy.kryptonplayer.core.ui.theme.JioHotstarFontFamily
import dev.roxy.kryptonplayer.core.ui.theme.KryptonPlayerTheme
import dev.roxy.kryptonplayer.feature.settings.R as SettingsR
import dev.roxy.kryptonplayer.settings.composables.settings.MochySettingEntry
import dev.roxy.kryptonplayer.settings.composables.settings.MochySettingsSection
import dev.roxy.kryptonplayer.settings.composables.settings.MochySubColors
import dev.roxy.kryptonplayer.settings.composables.settings.MochySubSearchBar
import dev.roxy.kryptonplayer.settings.composables.settings.MochySubSettingsScaffold
import dev.roxy.kryptonplayer.settings.composables.settings.matchingQuery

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

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun FolderPreferencesContent(
    uiState: FolderPreferencesUiState,
    onNavigateUp: () -> Unit,
    onEvent: (FolderPreferencesUiEvent) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val hasFolders = uiState.foldersDataState is DataState.Success && uiState.foldersDataState.value.isNotEmpty()

    MochySubSettingsScaffold(
        title = stringResource(id = R.string.manage_folders),
        onBack = onNavigateUp,
        searchBar = if (hasFolders) {
            {
                MochySubSearchBar(
                    query = query,
                    onQueryChange = { query = it },
                    placeholder = "Search folders...",
                )
            }
        } else {
            null
        },
    ) {
        when (uiState.foldersDataState) {
            is DataState.Loading -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 80.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    LoadingIndicator(
                        modifier = Modifier.size(48.dp),
                        color = Color.White,
                    )
                }
            }

            is DataState.Success -> {
                val folders = uiState.foldersDataState.value
                val excludedFolders = uiState.preferences.excludeFolders
                val excludedCount = folders.count { it.path in excludedFolders }

                if (folders.isEmpty()) {
                    EmptyFoldersStateCard()
                } else {
                    if (query.isBlank()) {
                        FolderSummaryPill(
                            excludedCount = excludedCount,
                            totalCount = folders.size,
                        )
                        Spacer(modifier = Modifier.height(18.dp))
                    }

                    val folderItems = folders.map { folder ->
                        val isExcluded = folder.path in excludedFolders
                        MochySettingEntry(
                            key = folder.path,
                            title = folder.name,
                            description = folder.path,
                            iconRes = if (isExcluded) {
                                SettingsR.drawable.mochy10_hide_image
                            } else {
                                SettingsR.drawable.mochy10_folder
                            },
                            keywords = "${folder.name} ${folder.path} ${if (isExcluded) "excluded hidden" else "active included"}",
                            onClick = { onEvent(FolderPreferencesUiEvent.UpdateExcludeList(folder.path)) },
                            trailingContent = {
                                FolderExcludeCheck(excluded = isExcluded)
                            },
                        )
                    }.matchingQuery(query)

                    if (folderItems.isEmpty()) {
                        Text(
                            text = "Nothing matches \"$query\"",
                            fontFamily = JioHotstarFontFamily,
                            fontSize = 15.sp,
                            color = Color.White.copy(alpha = 0.6f),
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 12.dp),
                        )
                    } else {
                        MochySettingsSection(
                            title = "Exclude from scan",
                            items = folderItems,
                        )
                    }
                }
            }

            is DataState.Error -> Unit
        }

        Spacer(modifier = Modifier.height(24.dp))
    }
}

/**
 * Monochrome obsidian summary card displaying active and excluded folder counts above the folder list.
 */
@Composable
private fun FolderSummaryPill(
    excludedCount: Int,
    totalCount: Int,
    modifier: Modifier = Modifier,
) {
    val activeCount = (totalCount - excludedCount).coerceAtLeast(0)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(MochySubColors.GroupCard)
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(MochySubColors.IconCircle),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(id = SettingsR.drawable.mochy10_sd_card),
                contentDescription = null,
                tint = MochySubColors.IconInk,
                modifier = Modifier.size(16.dp),
            )
        }

        Spacer(modifier = Modifier.width(16.dp))

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            Text(
                text = "Library Folder Scope",
                fontFamily = JioHotstarFontFamily,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = Color.White.copy(alpha = 0.92f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "$activeCount active in media scan",
                fontFamily = JioHotstarFontFamily,
                fontSize = 12.sp,
                color = MochySubColors.Muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Spacer(modifier = Modifier.width(10.dp))

        Box(
            modifier = Modifier
                .clip(CircleShape)
                .background(MochySubColors.SubPill)
                .padding(horizontal = 10.dp, vertical = 5.dp),
        ) {
            Text(
                text = "$excludedCount / $totalCount excluded",
                fontFamily = JioHotstarFontFamily,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White.copy(alpha = 0.9f),
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun FolderExcludeCheck(excluded: Boolean) {
    val bgColor by animateColorAsState(
        targetValue = if (excluded) Color.White else Color.Transparent,
        animationSpec = tween(180),
        label = "folder_exclude_bg",
    )
    val borderColor by animateColorAsState(
        targetValue = if (excluded) Color.White else Color.White.copy(alpha = 0.28f),
        animationSpec = tween(180),
        label = "folder_exclude_border",
    )

    Box(
        modifier = Modifier
            .size(22.dp)
            .clip(CircleShape)
            .background(bgColor)
            .border(width = 1.5.dp, color = borderColor, shape = CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (excluded) {
            Icon(
                painter = painterResource(id = SettingsR.drawable.mochy10_check),
                contentDescription = null,
                tint = MochySubColors.IconInk,
                modifier = Modifier.size(13.dp),
            )
        }
    }
}

/**
 * Borderless obsidian empty state card when no media folders are indexed.
 */
@Composable
private fun EmptyFoldersStateCard(
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(MochySubColors.GroupCard)
            .padding(horizontal = 24.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(MochySubColors.IconCircle),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(id = SettingsR.drawable.mochy10_folder),
                contentDescription = null,
                tint = MochySubColors.IconInk,
                modifier = Modifier.size(26.dp),
            )
        }

        Text(
            text = "No Video Folders Found",
            fontFamily = JioHotstarFontFamily,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            textAlign = TextAlign.Center,
        )

        Text(
            text = "Indexed media folders from your storage will appear here so you can include or exclude them.",
            fontFamily = JioHotstarFontFamily,
            fontSize = 13.sp,
            color = MochySubColors.Muted,
            textAlign = TextAlign.Center,
        )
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
