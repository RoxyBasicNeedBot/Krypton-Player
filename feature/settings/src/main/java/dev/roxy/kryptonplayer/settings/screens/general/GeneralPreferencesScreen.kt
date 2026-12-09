package dev.roxy.kryptonplayer.settings.screens.general

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.roxy.kryptonplayer.core.ui.R
import dev.roxy.kryptonplayer.core.ui.components.CancelButton
import dev.roxy.kryptonplayer.core.ui.components.ClickablePreferenceItem
import dev.roxy.kryptonplayer.core.ui.components.MochiCategoryHeroCard
import dev.roxy.kryptonplayer.core.ui.components.MochiSectionLabel
import dev.roxy.kryptonplayer.core.ui.components.MochiSettingsCard
import dev.roxy.kryptonplayer.core.ui.components.MochiSettingsColors
import dev.roxy.kryptonplayer.core.ui.components.MochiSubScreenTopBar
import dev.roxy.kryptonplayer.core.ui.components.NextDialog
import dev.roxy.kryptonplayer.core.ui.components.mochyHighlightTarget
import dev.roxy.kryptonplayer.core.ui.components.mochyItemPress
import dev.roxy.kryptonplayer.core.ui.designsystem.NextIcons
import dev.roxy.kryptonplayer.core.ui.preview.DayNightPreview
import dev.roxy.kryptonplayer.core.ui.theme.KryptonPlayerTheme
import java.io.File
import java.util.Locale
import kotlin.math.log10
import kotlin.math.pow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
fun GeneralPreferencesScreen(
    onNavigateUp: () -> Unit,
    viewModel: GeneralPreferencesViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    GeneralPreferencesContent(
        uiState = uiState,
        onEvent = viewModel::onEvent,
        onNavigateUp = onNavigateUp,
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun GeneralPreferencesContent(
    uiState: GeneralPreferencesUiState,
    onEvent: (GeneralPreferencesUiEvent) -> Unit,
    onNavigateUp: () -> Unit,
) {
    val context = LocalContext.current
    var cacheRefreshNonce by remember { mutableIntStateOf(0) }
    var thumbnailCacheBytes by remember { mutableLongStateOf(0L) }
    var thumbnailCacheFiles by remember { mutableIntStateOf(0) }

    LaunchedEffect(cacheRefreshNonce) {
        if (cacheRefreshNonce > 0) {
            // Brief settle delay while Coil clears disk entries asynchronously.
            delay(250L)
        }
        val (bytes, count) = withContext(Dispatchers.IO) {
            measureDirectoryStats(File(context.cacheDir, "image_cache"))
        }
        thumbnailCacheBytes = bytes
        thumbnailCacheFiles = count
    }

    Scaffold(
        topBar = {
            MochiSubScreenTopBar(
                title = stringResource(id = R.string.general_name),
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
                    lottieRes = R.raw.mochy_anim_general_sliders,
                    title = "System & Maintenance",
                    subtitle = "Thumbnail cache housekeeping & defaults",
                    badges = listOf("Clean Cache", "Reset Prefs"),
                    lottieSize = 44.dp,
                    lottieSpeed = 0.45f,
                    lottieReverseOnRepeat = true,
                )

                MochiSectionLabel(text = "Quick Hygiene")
                QuickHygieneSummaryCard(
                    cacheBytes = thumbnailCacheBytes,
                    cachedFileCount = thumbnailCacheFiles,
                    onCleanCacheClick = {
                        onEvent(GeneralPreferencesUiEvent.ShowDialog(GeneralPreferencesDialog.ClearThumbnailCacheDialog))
                    },
                    onResetPrefsClick = {
                        onEvent(GeneralPreferencesUiEvent.ShowDialog(GeneralPreferencesDialog.ResetSettingsDialog))
                    },
                )

                MochiSectionLabel(text = stringResource(id = R.string.user_data))
                Column(
                    modifier = Modifier.mochyHighlightTarget("general_maintenance", cornerRadius = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                ) {
                    ClickablePreferenceItem(
                        title = stringResource(R.string.delete_thumbnail_cache),
                        description = stringResource(R.string.delete_thumbnail_cache_description),
                        icon = NextIcons.DeleteSweep,
                        onClick = { onEvent(GeneralPreferencesUiEvent.ShowDialog(GeneralPreferencesDialog.ClearThumbnailCacheDialog)) },
                        isFirstItem = true,
                    )
                    ClickablePreferenceItem(
                        title = stringResource(R.string.reset_settings),
                        description = stringResource(R.string.reset_settings_description),
                        icon = NextIcons.History,
                        onClick = { onEvent(GeneralPreferencesUiEvent.ShowDialog(GeneralPreferencesDialog.ResetSettingsDialog)) },
                        isLastItem = true,
                    )
                }

                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }

    uiState.showDialog?.let { dialog ->
        when (dialog) {
            GeneralPreferencesDialog.ClearThumbnailCacheDialog -> {
                NextDialog(
                    onDismissRequest = { onEvent(GeneralPreferencesUiEvent.ShowDialog(null)) },
                    title = {
                        Text(
                            text = stringResource(R.string.delete_thumbnail_cache),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    },
                    confirmButton = {
                        TextButton(
                            onClick = {
                                onEvent(GeneralPreferencesUiEvent.ClearThumbnailCache)
                                onEvent(GeneralPreferencesUiEvent.ShowDialog(null))
                                cacheRefreshNonce++
                            },
                        ) {
                            Text(text = stringResource(R.string.delete))
                        }
                    },
                    dismissButton = { CancelButton(onClick = { onEvent(GeneralPreferencesUiEvent.ShowDialog(null)) }) },
                    content = {
                        Text(
                            text = stringResource(R.string.delete_thumbnail_cache_confirmation),
                            style = MaterialTheme.typography.titleSmall,
                        )
                    },
                )
            }
            GeneralPreferencesDialog.ResetSettingsDialog -> {
                NextDialog(
                    onDismissRequest = { onEvent(GeneralPreferencesUiEvent.ShowDialog(null)) },
                    title = {
                        Text(
                            text = stringResource(R.string.reset_settings),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    },
                    confirmButton = {
                        TextButton(
                            onClick = {
                                onEvent(GeneralPreferencesUiEvent.ResetSettings)
                                onEvent(GeneralPreferencesUiEvent.ShowDialog(null))
                            },
                        ) {
                            Text(text = stringResource(R.string.reset))
                        }
                    },
                    dismissButton = { CancelButton(onClick = { onEvent(GeneralPreferencesUiEvent.ShowDialog(null)) }) },
                    content = {
                        Text(
                            text = stringResource(R.string.reset_settings_confirmation),
                            style = MaterialTheme.typography.titleSmall,
                        )
                    },
                )
            }
        }
    }
}

/**
 * Interactive Mochi matte obsidian summary card reporting thumbnail disk cache health
 * and providing single-tap housekeeping tiles wired into the confirmation dialogs.
 */
@Composable
private fun QuickHygieneSummaryCard(
    cacheBytes: Long,
    cachedFileCount: Int,
    onCleanCacheClick: () -> Unit,
    onResetPrefsClick: () -> Unit,
) {
    val formattedSize = remember(cacheBytes) { formatCacheBytes(cacheBytes) }
    val statusBadge = if (cacheBytes > 0L) formattedSize else "Clean"
    val statusSummary = if (cacheBytes > 0L) {
        "$cachedFileCount cached thumbnail ${if (cachedFileCount == 1) "entry" else "entries"} on disk"
    } else {
        "Thumbnail disk cache is currently empty"
    }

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
                        text = "Thumbnail Cache Health",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = MochiSettingsColors.TextPrimary,
                    )
                    Text(
                        text = statusSummary,
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                        color = MochiSettingsColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MochiSettingsColors.Row,
                    border = BorderStroke(0.6.dp, MochiSettingsColors.BorderSubtle),
                ) {
                    Text(
                        text = statusBadge,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MochiSettingsColors.TextPrimary,
                    )
                }
            }

            HorizontalDivider(
                thickness = 0.6.dp,
                color = MochiSettingsColors.Divider,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                QuickHygieneActionTile(
                    title = "Clean Cache",
                    subtitle = if (cacheBytes > 0L) formattedSize else "Up to date",
                    iconRes = R.drawable.mochy_ic_discover_tune,
                    onClick = onCleanCacheClick,
                    modifier = Modifier.weight(1f),
                )
                QuickHygieneActionTile(
                    title = "Reset Prefs",
                    subtitle = "Factory defaults",
                    iconRes = R.drawable.mochy_ic_replay,
                    onClick = onResetPrefsClick,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/**
 * Compact responsive action tile inside [QuickHygieneSummaryCard] using matte obsidian contrast.
 */
@Composable
private fun QuickHygieneActionTile(
    title: String,
    subtitle: String,
    @DrawableRes iconRes: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val tileShape = RoundedCornerShape(14.dp)

    Surface(
        modifier = modifier
            .mochyItemPress(interactionSource = interactionSource, pressedScale = 0.97f)
            .clip(tileShape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
        shape = tileShape,
        color = MochiSettingsColors.Row,
        border = BorderStroke(0.75.dp, MochiSettingsColors.BorderSubtle),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MochiSettingsColors.Stage,
                border = BorderStroke(0.6.dp, MochiSettingsColors.BorderSubtle),
                modifier = Modifier.size(34.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        painter = painterResource(id = iconRes),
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
                    text = title,
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = MochiSettingsColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                    color = MochiSettingsColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private fun measureDirectoryStats(directory: File): Pair<Long, Int> {
    return runCatching {
        if (!directory.exists()) return@runCatching 0L to 0
        var totalBytes = 0L
        var fileCount = 0
        directory.walkTopDown().forEach { file ->
            if (file.isFile) {
                totalBytes += file.length()
                fileCount++
            }
        }
        totalBytes to fileCount
    }.getOrDefault(0L to 0)
}

private fun formatCacheBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val units = listOf("B", "KB", "MB", "GB", "TB")
    val digitGroups = (log10(bytes.toDouble()) / log10(1024.0)).toInt().coerceIn(0, units.lastIndex)
    return String.format(Locale.getDefault(), "%.1f %s", bytes / 1024.0.pow(digitGroups.toDouble()), units[digitGroups])
}

@DayNightPreview
@Composable
private fun GeneralPreferencesScreenPreview() {
    KryptonPlayerTheme {
        GeneralPreferencesContent(
            uiState = GeneralPreferencesUiState(),
            onEvent = {},
            onNavigateUp = {},
        )
    }
}

