package dev.roxy.kryptonplayer.settings.screens.general

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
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
import dev.roxy.kryptonplayer.core.ui.R
import dev.roxy.kryptonplayer.core.ui.components.MochiCategoryHeroCard
import dev.roxy.kryptonplayer.core.ui.components.MochiSectionLabel
import dev.roxy.kryptonplayer.core.ui.components.MochiSettingsCard
import dev.roxy.kryptonplayer.core.ui.components.MochiSettingsColors
import dev.roxy.kryptonplayer.core.ui.components.MochiSubScreenTopBar
import dev.roxy.kryptonplayer.core.ui.components.MochiSwitch
import dev.roxy.kryptonplayer.core.ui.components.mochyHighlightTarget
import dev.roxy.kryptonplayer.core.ui.theme.PlayerSliderColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

@HiltViewModel
class StorageSettingsViewModel @Inject constructor(
    private val preferencesRepository: PreferencesRepository,
    private val telegramCacheManager: TelegramCacheManager,
) : ViewModel() {

    val playerPreferences = preferencesRepository.playerPreferences
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = PlayerPreferences()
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

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun StorageSettingsScreen(
    onNavigateUp: () -> Unit,
    viewModel: StorageSettingsViewModel = hiltViewModel()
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

    var showClearBottomSheet by remember { mutableStateOf(false) }

    fun refreshSizes() {
        coroutineScope.launch(Dispatchers.IO) {
            videosCacheSize = viewModel.getVideosCacheSize()
            thumbnailsCacheSize = viewModel.getThumbnailsCacheSize()
            metadataCacheSize = viewModel.getMetadataCacheSize()
            totalCacheSize = viewModel.getTotalCacheSize()
            deviceFreeSpace = viewModel.getDeviceFreeSpace()
            deviceTotalSpace = viewModel.getDeviceTotalSpace()
        }
    }

    LaunchedEffect(Unit) {
        refreshSizes()
    }

    val keepMediaLabels = listOf("3 days", "1 week", "1 month", "Forever")
    val maxCacheLabels = listOf("2 GB", "5 GB", "10 GB", "50 GB", "No limit")

    Scaffold(
        topBar = {
            MochiSubScreenTopBar(
                title = "Data and Storage",
                onNavigateUp = onNavigateUp,
            )
        },
        containerColor = MochiSettingsColors.Canvas,
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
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

                val cacheStatusBadge = if (totalCacheSize > 0L) formatBytes(totalCacheSize) else "Clean"
                val keepLabel = keepMediaLabels.getOrElse(preferences.keepMediaIndex) { "Forever" }
                val quotaLabel = maxCacheLabels.getOrElse(preferences.maxCacheSizeIndex) { "No limit" }

                MochiCategoryHeroCard(
                    lottieRes = R.raw.mochy_anim_storage_pulse,
                    title = "Storage & Cache",
                    subtitle = "Telegram media quota, offline files & auto-clean",
                    badges = listOf(cacheStatusBadge, keepLabel, quotaLabel),
                    lottieSize = 44.dp,
                    lottieSpeed = 0.7f,
                )

                Spacer(modifier = Modifier.height(14.dp))

                // ==================== 1. STORAGE DIAGRAM CARD ====================
                MochiSettingsCard(cornerRadius = 24.dp) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MochiSettingsColors.IconBadge,
                                    border = BorderStroke(0.6.dp, MochiSettingsColors.BorderSubtle),
                                    modifier = Modifier.size(32.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            painter = painterResource(id = R.drawable.mochy_ic_sdcard),
                                            contentDescription = null,
                                            tint = MochiSettingsColors.TextPrimary,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                                Text(
                                    text = "Storage Usage",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MochiSettingsColors.TextPrimary,
                                )
                            }

                            if (deviceFreeSpace > 0L) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = MochiSettingsColors.Row,
                                    border = BorderStroke(0.6.dp, MochiSettingsColors.BorderSubtle),
                                ) {
                                    Text(
                                        text = "${formatBytes(deviceFreeSpace)} free",
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Medium,
                                        color = MochiSettingsColors.TextSecondary,
                                    )
                                }
                            }
                        }

                        StorageDonutDiagram(
                            videosBytes = videosCacheSize,
                            thumbnailsBytes = thumbnailsCacheSize,
                            metadataBytes = metadataCacheSize,
                            totalCacheBytes = totalCacheSize,
                            freeBytes = deviceFreeSpace,
                            totalDeviceBytes = deviceTotalSpace,
                            modifier = Modifier.size(160.dp),
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                        ) {
                            StorageLegendItem(color = Color(0xFF2481CC), label = "Videos", size = formatBytes(videosCacheSize))
                            StorageLegendItem(color = Color(0xFF4BB34B), label = "Photos", size = formatBytes(thumbnailsCacheSize))
                            StorageLegendItem(color = Color(0xFFFFA000), label = "Metadata", size = formatBytes(metadataCacheSize))
                        }

                        Button(
                            onClick = { showClearBottomSheet = true },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(0.75.dp, MochiSettingsColors.Border),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (totalCacheSize > 0) MochiSettingsColors.Row else MochiSettingsColors.Stage,
                                contentColor = if (totalCacheSize > 0) MochiSettingsColors.TextPrimary else MochiSettingsColors.TextMuted,
                            ),
                            contentPadding = PaddingValues(vertical = 12.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Default.DeleteSweep,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (totalCacheSize > 0) "Clear Cache (${formatBytes(totalCacheSize)})" else "Cache is Empty",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }

                // ==================== 2. TELEGRAM CACHE & AUTO-DELETE LIMITS ====================
                MochiSectionLabel(text = "Telegram Cache & Auto-Delete")
                MochiSettingsCard(
                    modifier = Modifier.mochyHighlightTarget("storage_cache", cornerRadius = 20.dp),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        StorageLimitSliderBlock(
                            title = "Keep Media",
                            selectedLabel = keepMediaLabels.getOrElse(preferences.keepMediaIndex) { "Forever" },
                            value = preferences.keepMediaIndex.toFloat(),
                            valueRange = 0f..3f,
                            steps = 2,
                            labels = keepMediaLabels,
                            description = "Photos, videos and other files from cloud chats that you have not accessed during this period will be removed from this device to save disk space.",
                            onValueChange = { viewModel.updateKeepMediaIndex(it.toInt()) },
                        )

                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 18.dp),
                            thickness = 0.6.dp,
                            color = MochiSettingsColors.Divider,
                        )

                        StorageLimitSliderBlock(
                            title = "Maximum Cache Size",
                            selectedLabel = maxCacheLabels.getOrElse(preferences.maxCacheSizeIndex) { "No limit" },
                            value = preferences.maxCacheSizeIndex.toFloat(),
                            valueRange = 0f..4f,
                            steps = 3,
                            labels = maxCacheLabels,
                            description = "If your cache size exceeds this limit, the oldest unused media will be removed from the device automatically.",
                            onValueChange = { viewModel.updateMaxCacheSizeIndex(it.toInt()) },
                        )
                    }
                }

                // ==================== 3. SAVE TO GALLERY ====================
                MochiSectionLabel(text = "Save to Gallery")
                MochiSettingsCard {
                    Column {
                        MochiStorageSwitchRow(
                            icon = Icons.Default.Movie,
                            title = "Save Videos to Gallery",
                            subtitle = "Automatically copy downloaded videos to Movies/KryptonPlayer",
                            checked = preferences.autoSaveVideosToGallery,
                            onCheckedChange = { viewModel.updateAutoSaveVideos(it) },
                        )
                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            thickness = 0.6.dp,
                            color = MochiSettingsColors.Divider,
                        )
                        MochiStorageSwitchRow(
                            icon = Icons.Default.PhotoLibrary,
                            title = "Save Photos to Gallery",
                            subtitle = "Automatically copy downloaded photos to Pictures/KryptonPlayer",
                            checked = preferences.autoSavePhotosToGallery,
                            onCheckedChange = { viewModel.updateAutoSavePhotos(it) },
                        )
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }

    // ==================== CLEAR CACHE BOTTOM SHEET ====================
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
                        Toast.makeText(context, "Selected Cache Cleared", Toast.LENGTH_SHORT).show()
                        refreshSizes()
                        showClearBottomSheet = false
                    }
                }
            },
        )
    }
}

/**
 * Reusable obsidian slider block for discrete Telegram storage retention and cache quota controls.
 */
@Composable
private fun StorageLimitSliderBlock(
    title: String,
    selectedLabel: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int,
    labels: List<String>,
    description: String,
    onValueChange: (Float) -> Unit,
) {
    Column(
        modifier = Modifier.padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MochiSettingsColors.TextPrimary,
            )
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MochiSettingsColors.Row,
                border = BorderStroke(0.6.dp, MochiSettingsColors.BorderSubtle),
            ) {
                Text(
                    text = selectedLabel,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = MochiSettingsColors.TextPrimary,
                )
            }
        }

        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            steps = steps,
            colors = PlayerSliderColors.standardSliderColors(MochiSettingsColors.AccentWhite),
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            labels.forEach { label ->
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MochiSettingsColors.TextMuted,
                )
            }
        }

        Text(
            text = description,
            style = MaterialTheme.typography.bodySmall,
            color = MochiSettingsColors.TextSecondary,
        )
    }
}

@Composable
private fun StorageDonutDiagram(
    videosBytes: Long,
    thumbnailsBytes: Long,
    metadataBytes: Long,
    totalCacheBytes: Long,
    @Suppress("UNUSED_PARAMETER") freeBytes: Long,
    totalDeviceBytes: Long,
    modifier: Modifier = Modifier,
) {
    val total = if (totalDeviceBytes > 0) totalDeviceBytes.toFloat() else 1f
    val videoPercent = (videosBytes.toFloat() / total).coerceIn(0.01f, 0.4f)
    val thumbPercent = (thumbnailsBytes.toFloat() / total).coerceIn(0.01f, 0.2f)
    val metaPercent = (metadataBytes.toFloat() / total).coerceIn(0.005f, 0.1f)

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize().padding(8.dp)) {
            val strokeWidth = 24f
            val diameter = size.minDimension - strokeWidth
            val arcSize = Size(diameter, diameter)
            val topLeft = Offset(strokeWidth / 2, strokeWidth / 2)

            drawArc(
                color = Color.White.copy(alpha = 0.08f),
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
            )

            if (totalCacheBytes > 0) {
                var currentAngle = -90f

                val sweepVideo = 360f * (videoPercent / (videoPercent + thumbPercent + metaPercent)).coerceIn(0.1f, 0.7f)
                drawArc(
                    color = Color(0xFF2481CC),
                    startAngle = currentAngle,
                    sweepAngle = sweepVideo,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
                )
                currentAngle += sweepVideo + 4f

                val sweepThumb = 360f * (thumbPercent / (videoPercent + thumbPercent + metaPercent)).coerceIn(0.05f, 0.5f)
                drawArc(
                    color = Color(0xFF4BB34B),
                    startAngle = currentAngle,
                    sweepAngle = sweepThumb,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
                )
                currentAngle += sweepThumb + 4f

                val sweepMeta = 360f * (metaPercent / (videoPercent + thumbPercent + metaPercent)).coerceIn(0.05f, 0.3f)
                drawArc(
                    color = Color(0xFFFFA000),
                    startAngle = currentAngle,
                    sweepAngle = sweepMeta,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
                )
            }
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = formatBytes(totalCacheBytes),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MochiSettingsColors.TextPrimary,
            )
            Text(
                text = "Total Cache",
                style = MaterialTheme.typography.labelSmall,
                color = MochiSettingsColors.TextSecondary,
            )
        }
    }
}

@Composable
private fun StorageLegendItem(color: Color, label: String, size: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(color),
        )
        Column {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = MochiSettingsColors.TextPrimary,
            )
            Text(
                text = size,
                style = MaterialTheme.typography.bodySmall,
                color = MochiSettingsColors.TextSecondary,
            )
        }
    }
}

@Composable
private fun MochiStorageSwitchRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MochiSettingsColors.IconBadge,
                border = BorderStroke(0.6.dp, MochiSettingsColors.BorderSubtle),
                modifier = Modifier.size(40.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MochiSettingsColors.TextPrimary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = MochiSettingsColors.TextPrimary,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MochiSettingsColors.TextSecondary,
                )
            }
        }
        MochiSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
        )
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
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        containerColor = MochiSettingsColors.Card,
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
                color = MochiSettingsColors.TextPrimary,
            )
            Text(
                text = "Select items to remove from local cache. This will not delete any files from Telegram Cloud.",
                style = MaterialTheme.typography.bodyMedium,
                color = MochiSettingsColors.TextSecondary,
            )

            MochiSettingsCard(
                containerColor = MochiSettingsColors.CardElevated,
                cornerRadius = 16.dp,
            ) {
                Column {
                    ClearCheckboxRow(
                        title = "Telegram Videos Cache",
                        size = formatBytes(videosSize),
                        checked = checkVideos,
                        onCheckedChange = { checkVideos = it },
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        thickness = 0.6.dp,
                        color = MochiSettingsColors.Divider,
                    )
                    ClearCheckboxRow(
                        title = "Thumbnails & Photos Cache",
                        size = formatBytes(thumbnailsSize),
                        checked = checkPhotos,
                        onCheckedChange = { checkPhotos = it },
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        thickness = 0.6.dp,
                        color = MochiSettingsColors.Divider,
                    )
                    ClearCheckboxRow(
                        title = "Channels & Posts Metadata Cache",
                        size = formatBytes(metadataSize),
                        checked = checkMetadata,
                        onCheckedChange = { checkMetadata = it },
                    )
                }
            }

            Button(
                onClick = { onClearSelected(checkVideos, checkPhotos, checkMetadata) },
                enabled = selectedBytes > 0,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                    disabledContainerColor = MochiSettingsColors.Row,
                    disabledContentColor = MochiSettingsColors.TextMuted,
                ),
                contentPadding = PaddingValues(vertical = 12.dp),
            ) {
                Text(
                    text = "Clear ${formatBytes(selectedBytes)}",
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
                color = MochiSettingsColors.TextPrimary,
            )
            Text(
                text = size,
                style = MaterialTheme.typography.bodySmall,
                color = MochiSettingsColors.TextSecondary,
            )
        }
        Checkbox(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = CheckboxDefaults.colors(
                checkedColor = MochiSettingsColors.AccentWhite,
                checkmarkColor = Color.Black,
                uncheckedColor = MochiSettingsColors.TextSecondary,
            ),
        )
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes <= 0) return "0 B"
    val units = listOf("B", "KB", "MB", "GB", "TB")
    val digitGroups = (Math.log10(bytes.toDouble()) / Math.log10(1024.0)).toInt()
    return String.format("%.1f %s", bytes / Math.pow(1024.0, digitGroups.toDouble()), units[digitGroups])
}
