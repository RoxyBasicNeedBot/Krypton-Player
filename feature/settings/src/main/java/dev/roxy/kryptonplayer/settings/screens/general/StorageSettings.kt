/*
 * Data & Storage screen ported and adapted from
 * Mochy Music v10.4.0 (commit 5812043e), GPL-3.0:
 *   https://github.com/realidkroo/Mochy-Music
 *   - ui/screens/settings/storage/StorageScreen.kt
 *   - ui/screens/settings/storage/StorageParts.kt
 *
 * Licensed under the GNU General Public License v3.0 (GPL-3.0).
 */
package dev.roxy.kryptonplayer.settings.screens.general

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.roxy.kryptonplayer.core.data.cache.TelegramCacheManager
import dev.roxy.kryptonplayer.core.data.repository.PreferencesRepository
import dev.roxy.kryptonplayer.core.model.PlayerPreferences
import dev.roxy.kryptonplayer.core.ui.components.MochiSettingsColors
import dev.roxy.kryptonplayer.core.ui.components.mochyHighlightTarget
import dev.roxy.kryptonplayer.feature.settings.R as SettingsR
import dev.roxy.kryptonplayer.settings.composables.settings.MochyBarPart
import dev.roxy.kryptonplayer.settings.composables.settings.MochyLegendRow
import dev.roxy.kryptonplayer.settings.composables.settings.MochyLegendSwatch
import dev.roxy.kryptonplayer.settings.composables.settings.MochySettingsSection
import dev.roxy.kryptonplayer.settings.composables.settings.MochyStepSlider
import dev.roxy.kryptonplayer.settings.composables.settings.MochyStorageActionButton
import dev.roxy.kryptonplayer.settings.composables.settings.MochyStorageCard
import dev.roxy.kryptonplayer.settings.composables.settings.MochySubColors
import dev.roxy.kryptonplayer.settings.composables.settings.MochySubSettingsScaffold
import dev.roxy.kryptonplayer.settings.composables.settings.MochyUsageBar
import dev.roxy.kryptonplayer.settings.composables.settings.formatMochyBytes
import dev.roxy.kryptonplayer.settings.composables.settings.formatMochyPercent
import dev.roxy.kryptonplayer.settings.composables.settings.mochySwitchEntry
import dev.roxy.kryptonplayer.settings.composables.settings.mochyTextStyle
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@HiltViewModel
class StorageSettingsViewModel @Inject constructor(
    private val preferencesRepository: PreferencesRepository,
    private val telegramCacheManager: TelegramCacheManager,
) : ViewModel() {

    val playerPreferences = preferencesRepository.playerPreferences
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = PlayerPreferences(),
        )

    fun updateKeepMediaIndex(index: Int) {
        viewModelScope.launch {
            preferencesRepository.updatePlayerPreferences {
                it.copy(keepMediaIndex = index)
            }
        }
    }

    fun updateMaxCacheSizeIndex(index: Int) {
        viewModelScope.launch {
            preferencesRepository.updatePlayerPreferences {
                it.copy(maxCacheSizeIndex = index)
            }
        }
    }

    fun updateAutoSaveVideos(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.updatePlayerPreferences {
                it.copy(autoSaveVideosToGallery = enabled)
            }
        }
    }

    fun updateAutoSavePhotos(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.updatePlayerPreferences {
                it.copy(autoSavePhotosToGallery = enabled)
            }
        }
    }

    fun updateAutoDownloadMobile(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.updatePlayerPreferences {
                it.copy(autoDownloadMobileData = enabled)
            }
        }
    }

    fun updateAutoDownloadWifi(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.updatePlayerPreferences {
                it.copy(autoDownloadWifi = enabled)
            }
        }
    }

    fun getVideosCacheSize(): Long = telegramCacheManager.getTelegramVideosCacheSize()
    fun getThumbnailsCacheSize(): Long = telegramCacheManager.getThumbnailsCacheSize()
    fun getMetadataCacheSize(): Long = telegramCacheManager.getMetadataCacheSize()
    fun getTotalCacheSize(): Long = telegramCacheManager.getTotalCacheSize()
    fun getDeviceFreeSpace(): Long = telegramCacheManager.getDeviceFreeSpace()
    fun getDeviceTotalSpace(): Long = telegramCacheManager.getDeviceTotalSpace()

    fun clearVideosCache(onDone: () -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            telegramCacheManager.clearVideosCache()
            withContext(Dispatchers.Main) { onDone() }
        }
    }

    fun clearThumbnailsCache(onDone: () -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            telegramCacheManager.clearThumbnailsCache()
            withContext(Dispatchers.Main) { onDone() }
        }
    }

    fun clearAllCache(onDone: () -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            telegramCacheManager.clearAll()
            withContext(Dispatchers.Main) { onDone() }
        }
    }
}

private val KeepMediaLabels = listOf("3 days", "1 week", "1 month", "Forever")
private val MaxCacheLabels = listOf("2 GB", "5 GB", "10 GB", "50 GB", "No limit")

@Composable
fun StorageSettingsScreen(
    onNavigateUp: () -> Unit,
    viewModel: StorageSettingsViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val preferences by viewModel.playerPreferences.collectAsState()

    var videosCacheSize by remember { mutableLongStateOf(0L) }
    var thumbnailsCacheSize by remember { mutableLongStateOf(0L) }
    var metadataCacheSize by remember { mutableLongStateOf(0L) }
    var totalCacheSize by remember { mutableLongStateOf(0L) }
    var deviceFreeSpace by remember { mutableLongStateOf(0L) }
    var deviceTotalSpace by remember { mutableLongStateOf(0L) }
    var measured by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var showClearBottomSheet by remember { mutableStateOf(false) }

    fun refreshSizes() {
        coroutineScope.launch(Dispatchers.IO) {
            val videos = viewModel.getVideosCacheSize()
            val thumbs = viewModel.getThumbnailsCacheSize()
            val meta = viewModel.getMetadataCacheSize()
            val total = viewModel.getTotalCacheSize()
            val free = viewModel.getDeviceFreeSpace()
            val devTotal = viewModel.getDeviceTotalSpace()
            withContext(Dispatchers.Main) {
                videosCacheSize = videos
                thumbnailsCacheSize = thumbs
                metadataCacheSize = meta
                totalCacheSize = total
                deviceFreeSpace = free
                deviceTotalSpace = devTotal
                measured = true
            }
        }
    }

    LaunchedEffect(Unit) { refreshSizes() }

    val othersUsed = (deviceTotalSpace - deviceFreeSpace - totalCacheSize).coerceAtLeast(0L)
    val headlineText = when {
        !measured -> "Measuring storage..."
        totalCacheSize <= 0L -> "Krypton cache is clean"
        else -> "Krypton uses ${formatMochyPercent(totalCacheSize, deviceTotalSpace)} (${formatMochyBytes(totalCacheSize)})"
    }

    val nearlyFull = deviceTotalSpace > 0L && deviceFreeSpace * 10L < deviceTotalSpace
    val hintText = listOfNotNull(
        if (nearlyFull) "Device storage is running low." else null,
        if (videosCacheSize > 50_000_000L) "Clearing videos cache frees ${formatMochyBytes(videosCacheSize)} immediately." else null,
    ).joinToString(" ")

    MochySubSettingsScaffold(
        title = "Data and Storage",
        onBack = onNavigateUp,
    ) {
        // 1. Overall Device Storage Card (exact Mochy Music v10.4.0 layout)
        MochyStorageCard {
            Text(
                text = "Overall",
                style = mochyTextStyle(17f, FontWeight.Bold),
            )
            Spacer(modifier = Modifier.height(14.dp))
            MochyUsageBar(
                parts = listOf(
                    MochyBarPart(MochySubColors.Green, totalCacheSize),
                    MochyBarPart(MochySubColors.OthersGrey, othersUsed),
                ),
                total = deviceTotalSpace,
            )
            Spacer(modifier = Modifier.height(14.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                MochyLegendSwatch(MochySubColors.Green)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Krypton",
                    style = mochyTextStyle(15.5f, FontWeight.SemiBold),
                )
                Spacer(modifier = Modifier.width(16.dp))
                MochyLegendSwatch(MochySubColors.OthersGrey)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Others",
                    style = mochyTextStyle(15.5f, FontWeight.SemiBold),
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
                if (measured && deviceFreeSpace > 0L) {
                    Text(
                        text = "${formatMochyBytes(deviceFreeSpace)} free",
                        style = mochyTextStyle(12f, FontWeight.Medium, MochySubColors.Muted, 0f),
                    )
                }
            }
        }

        // 2. Breakdown Card
        Spacer(modifier = Modifier.height(22.dp))
        Text(
            text = headlineText,
            style = mochyTextStyle(17f, FontWeight.SemiBold),
            modifier = Modifier.padding(horizontal = 2.dp),
        )
        Spacer(modifier = Modifier.height(14.dp))
        MochyStorageCard {
            Text(
                text = "Breakdown",
                style = mochyTextStyle(17f, FontWeight.Bold),
            )
            Spacer(modifier = Modifier.height(14.dp))
            MochyUsageBar(
                parts = listOf(
                    MochyBarPart(MochySubColors.Green, videosCacheSize),
                    MochyBarPart(MochySubColors.CoversYellow, thumbnailsCacheSize),
                    MochyBarPart(MochySubColors.AppDataBlue, metadataCacheSize),
                ),
                total = totalCacheSize,
            )
            Spacer(modifier = Modifier.height(16.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                MochyLegendRow(MochySubColors.Green, "Videos cache", if (measured) formatMochyBytes(videosCacheSize) else null)
                MochyLegendRow(MochySubColors.CoversYellow, "Thumbnails & photos", if (measured) formatMochyBytes(thumbnailsCacheSize) else null)
                MochyLegendRow(MochySubColors.AppDataBlue, "Metadata & posts", if (measured) formatMochyBytes(metadataCacheSize) else null)
            }
        }

        // 3. Cache Limit & Cleanup (exact Mochy step sliders + pill action buttons)
        Spacer(modifier = Modifier.height(26.dp))
        Text(
            text = "Cache & cleanup",
            style = mochyTextStyle(17f, FontWeight.SemiBold),
            modifier = Modifier.padding(horizontal = 2.dp),
        )
        if (hintText.isNotBlank()) {
            Text(
                text = hintText,
                style = mochyTextStyle(13f, FontWeight.Medium, MochySubColors.Muted, -0.1f),
                modifier = Modifier.padding(start = 2.dp, end = 2.dp, top = 6.dp),
            )
        }
        Spacer(modifier = Modifier.height(14.dp))

        MochyStorageCard(
            modifier = Modifier.mochyHighlightTarget("storage_cache", cornerRadius = 24.dp),
        ) {
            StorageStepControl(
                iconRes = SettingsR.drawable.mochy10_cached,
                title = "Maximum cache size",
                labels = MaxCacheLabels,
                selectedIndex = preferences.maxCacheSizeIndex,
                onIndexChange = viewModel::updateMaxCacheSizeIndex,
            )
            Spacer(modifier = Modifier.height(18.dp))
            HorizontalDivider(thickness = 0.6.dp, color = Color.White.copy(alpha = 0.08f))
            Spacer(modifier = Modifier.height(18.dp))
            StorageStepControl(
                iconRes = SettingsR.drawable.mochy10_history,
                title = "Keep unused media",
                labels = KeepMediaLabels,
                selectedIndex = preferences.keepMediaIndex,
                onIndexChange = viewModel::updateKeepMediaIndex,
            )
        }

        Spacer(modifier = Modifier.height(12.dp))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            MochyStorageActionButton(
                label = "Clear videos cache",
                detail = if (videosCacheSize > 0L) formatMochyBytes(videosCacheSize) else "Nothing cached",
                danger = true,
                enabled = !busy && videosCacheSize > 0L,
                onClick = {
                    busy = true
                    viewModel.clearVideosCache {
                        busy = false
                        Toast.makeText(context, "Videos cache cleared", Toast.LENGTH_SHORT).show()
                        refreshSizes()
                    }
                },
            )
            MochyStorageActionButton(
                label = "Clear thumbnails cache",
                detail = if (thumbnailsCacheSize > 0L) formatMochyBytes(thumbnailsCacheSize) else "Nothing cached",
                danger = true,
                enabled = !busy && thumbnailsCacheSize > 0L,
                onClick = {
                    busy = true
                    viewModel.clearThumbnailsCache {
                        busy = false
                        Toast.makeText(context, "Thumbnails cache cleared", Toast.LENGTH_SHORT).show()
                        refreshSizes()
                    }
                },
            )
            MochyStorageActionButton(
                label = "Clear all cache",
                detail = if (totalCacheSize > 0L) formatMochyBytes(totalCacheSize) else "Cache is empty",
                danger = true,
                enabled = !busy && totalCacheSize > 0L,
                onClick = {
                    busy = true
                    viewModel.clearAllCache {
                        busy = false
                        Toast.makeText(context, "All cache cleared", Toast.LENGTH_SHORT).show()
                        refreshSizes()
                    }
                },
            )
            MochyStorageActionButton(
                label = "Manage cache items",
                enabled = !busy,
                onClick = { showClearBottomSheet = true },
            )
        }

        // 4. Save to Gallery & Auto-download (exact Mochy grouped rows)
        Spacer(modifier = Modifier.height(26.dp))
        MochySettingsSection(
            title = "Save to gallery",
            items = listOf(
                mochySwitchEntry(
                    key = "Save videos",
                    title = "Save videos to gallery",
                    description = "Copy downloaded videos into Movies/KryptonPlayer",
                    iconRes = SettingsR.drawable.mochy10_sd_card,
                    checked = preferences.autoSaveVideosToGallery,
                    onCheckedChange = viewModel::updateAutoSaveVideos,
                ),
                mochySwitchEntry(
                    key = "Save photos",
                    title = "Save photos to gallery",
                    description = "Copy downloaded photos into Pictures/KryptonPlayer",
                    iconRes = SettingsR.drawable.mochy10_insert_photo,
                    checked = preferences.autoSavePhotosToGallery,
                    onCheckedChange = viewModel::updateAutoSavePhotos,
                ),
            ),
        )

        MochySettingsSection(
            title = "Automatic downloads",
            items = listOf(
                mochySwitchEntry(
                    key = "Wi-Fi auto download",
                    title = "When connected to Wi-Fi",
                    description = "Pre-fetch media metadata and previews on Wi-Fi",
                    iconRes = SettingsR.drawable.mochy10_download,
                    checked = preferences.autoDownloadWifi,
                    onCheckedChange = viewModel::updateAutoDownloadWifi,
                ),
                mochySwitchEntry(
                    key = "Mobile data auto download",
                    title = "When using mobile data",
                    description = "Allow automatic pre-fetching over cellular networks",
                    iconRes = SettingsR.drawable.mochy10_smartphone,
                    checked = preferences.autoDownloadMobileData,
                    onCheckedChange = viewModel::updateAutoDownloadMobile,
                ),
            ),
        )
    }

    if (showClearBottomSheet) {
        ClearCacheBottomSheet(
            videosSize = videosCacheSize,
            thumbnailsSize = thumbnailsCacheSize,
            metadataSize = metadataCacheSize,
            onDismiss = { showClearBottomSheet = false },
            onClearSelected = { clearVideos, clearPhotos, clearMetadata ->
                coroutineScope.launch(Dispatchers.IO) {
                    if (clearVideos) viewModel.clearVideosCache {}
                    if (clearPhotos) viewModel.clearThumbnailsCache {}
                    if (clearMetadata) viewModel.clearAllCache {}
                    withContext(Dispatchers.Main) {
                        Toast.makeText(context, "Selected cache cleared", Toast.LENGTH_SHORT).show()
                        refreshSizes()
                        showClearBottomSheet = false
                    }
                }
            },
        )
    }
}

@Composable
private fun StorageStepControl(
    iconRes: Int,
    title: String,
    labels: List<String>,
    selectedIndex: Int,
    onIndexChange: (Int) -> Unit,
) {
    val safeIndex = selectedIndex.coerceIn(0, labels.lastIndex)
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(Color(0xFFDADADA)),
            ) {
                Icon(
                    painter = painterResource(id = iconRes),
                    contentDescription = null,
                    tint = MochySubColors.GroupCard,
                    modifier = Modifier.size(16.dp),
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = title,
                style = mochyTextStyle(15f, FontWeight.SemiBold),
                modifier = Modifier.weight(1f),
            )
            Text(
                text = labels[safeIndex],
                style = mochyTextStyle(15f, FontWeight.Bold),
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        MochyStepSlider(
            stepCount = labels.size,
            selectedIndex = safeIndex,
            onIndexChange = onIndexChange,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp, start = 4.dp, end = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = labels.first(),
                style = mochyTextStyle(10.5f, FontWeight.Medium, MochySubColors.Muted, 0f),
            )
            Text(
                text = labels.last(),
                style = mochyTextStyle(10.5f, FontWeight.Medium, MochySubColors.Muted, 0f),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ClearCacheBottomSheet(
    videosSize: Long,
    thumbnailsSize: Long,
    metadataSize: Long,
    onDismiss: () -> Unit,
    onClearSelected: (clearVideos: Boolean, clearPhotos: Boolean, clearMetadata: Boolean) -> Unit,
) {
    var checkVideos by remember { mutableStateOf(true) }
    var checkPhotos by remember { mutableStateOf(true) }
    var checkMetadata by remember { mutableStateOf(false) }

    val selectedBytes = (if (checkVideos) videosSize else 0L) +
        (if (checkPhotos) thumbnailsSize else 0L) +
        (if (checkMetadata) metadataSize else 0L)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MochySubColors.GroupCard,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = "Clear Cache",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = Color.White,
            )
            Text(
                text = "Select local caches to remove. Files stored in Telegram Cloud stay untouched.",
                style = MaterialTheme.typography.bodyMedium,
                color = MochySubColors.Muted,
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(MochySubColors.LabRow),
            ) {
                ClearCheckboxRow("Videos cache", formatMochyBytes(videosSize), checkVideos) { checkVideos = it }
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), thickness = 0.6.dp, color = Color.White.copy(alpha = 0.08f))
                ClearCheckboxRow("Thumbnails & photos", formatMochyBytes(thumbnailsSize), checkPhotos) { checkPhotos = it }
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), thickness = 0.6.dp, color = Color.White.copy(alpha = 0.08f))
                ClearCheckboxRow("Metadata & posts", formatMochyBytes(metadataSize), checkMetadata) { checkMetadata = it }
            }

            Button(
                onClick = { onClearSelected(checkVideos, checkPhotos, checkMetadata) },
                enabled = selectedBytes > 0L,
                modifier = Modifier.fillMaxWidth(),
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MochySubColors.Danger,
                    contentColor = Color.Black,
                    disabledContainerColor = MochySubColors.Track,
                    disabledContentColor = MochiSettingsColors.TextMuted,
                ),
                contentPadding = PaddingValues(vertical = 14.dp),
            ) {
                Text(
                    text = "Clear ${formatMochyBytes(selectedBytes)}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
private fun ClearCheckboxRow(
    title: String,
    size: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = Color.White,
            )
            Text(
                text = size,
                style = MaterialTheme.typography.bodySmall,
                color = MochySubColors.Muted,
            )
        }
        Checkbox(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = CheckboxDefaults.colors(
                checkedColor = Color.White,
                checkmarkColor = Color.Black,
                uncheckedColor = MochySubColors.Muted,
            ),
        )
    }
}
