package dev.roxy.kryptonplayer.settings.screens.general

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.roxy.kryptonplayer.core.ui.components.HapticCue
import dev.roxy.kryptonplayer.core.ui.components.LocalMochyHaptics
import dev.roxy.kryptonplayer.core.ui.components.launchSafely
import dev.roxy.kryptonplayer.core.ui.components.mochyHighlightTarget
import dev.roxy.kryptonplayer.core.ui.components.mochyItemPress
import dev.roxy.kryptonplayer.feature.settings.R as SettingsR
import dev.roxy.kryptonplayer.settings.composables.settings.MochySettingEntry
import dev.roxy.kryptonplayer.settings.composables.settings.MochySettingsSection
import dev.roxy.kryptonplayer.settings.composables.settings.MochySubColors
import dev.roxy.kryptonplayer.settings.composables.settings.MochySubSettingsScaffold
import dev.roxy.kryptonplayer.settings.composables.settings.mochyTextStyle
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@HiltViewModel
class BackupRestoreViewModel @Inject constructor() : ViewModel() {

    private val uiStateInternal = MutableStateFlow<BackupRestoreState>(BackupRestoreState.Idle)
    val uiState = uiStateInternal.asStateFlow()

    fun performBackup(
        context: Context,
        uri: Uri,
        backupDb: Boolean,
        backupPrefs: Boolean,
        backupHistory: Boolean
    ) {
        uiStateInternal.value = BackupRestoreState.Loading("Creating backup zip...")
        viewModelScope.launch(Dispatchers.IO) {
            try {
                context.contentResolver.openOutputStream(uri)?.use { outputStream ->
                    ZipOutputStream(outputStream).use { zipOut ->
                        // 1. Backup Database
                        if (backupDb) {
                            val dbFile = context.getDatabasePath("media.db")
                            if (dbFile.exists()) {
                                addToZip(dbFile, "media.db", zipOut)
                            }
                            val dbWal = context.getDatabasePath("media.db-wal")
                            if (dbWal.exists()) {
                                addToZip(dbWal, "media.db-wal", zipOut)
                            }
                            val dbShm = context.getDatabasePath("media.db-shm")
                            if (dbShm.exists()) {
                                addToZip(dbShm, "media.db-shm", zipOut)
                            }
                        }

                        // 2. Backup Preferences
                        if (backupPrefs) {
                            val datastoreDir = File(context.filesDir, "datastore")
                            if (datastoreDir.exists()) {
                                datastoreDir.listFiles()?.forEach { file ->
                                    if (file.isFile && (file.name == "app_preferences.json" || file.name == "player_preferences.json")) {
                                        addToZip(file, "datastore/${file.name}", zipOut)
                                    }
                                }
                            }
                        }

                        // 3. Backup History/Search
                        if (backupHistory) {
                            val datastoreDir = File(context.filesDir, "datastore")
                            if (datastoreDir.exists()) {
                                val searchHistoryFile = File(datastoreDir, "search_history.json")
                                if (searchHistoryFile.exists()) {
                                    addToZip(searchHistoryFile, "datastore/search_history.json", zipOut)
                                }
                            }
                        }
                    }
                }
                withContext(Dispatchers.Main) {
                    uiStateInternal.value = BackupRestoreState.Success("Backup created successfully!")
                }
            } catch (e: Exception) {
                e.printStackTrace()
                withContext(Dispatchers.Main) {
                    uiStateInternal.value = BackupRestoreState.Error("Backup failed: ${e.localizedMessage}")
                }
            }
        }
    }

    fun performRestore(
        context: Context,
        uri: Uri,
        restoreDb: Boolean,
        restorePrefs: Boolean,
        restoreHistory: Boolean
    ) {
        uiStateInternal.value = BackupRestoreState.Loading("Restoring data...")
        viewModelScope.launch(Dispatchers.IO) {
            try {
                context.contentResolver.openInputStream(uri)?.use { inputStream ->
                    ZipInputStream(inputStream).use { zipIn ->
                        var entry = zipIn.getNextEntry()
                        while (entry != null) {
                            val name = entry.name
                            if (name == "media.db" || name == "media.db-wal" || name == "media.db-shm") {
                                if (restoreDb) {
                                    val targetFile = context.getDatabasePath(name)
                                    targetFile.parentFile?.mkdirs()
                                    FileOutputStream(targetFile).use { fos ->
                                        zipIn.copyTo(fos)
                                    }
                                }
                            } else if (name.startsWith("datastore/")) {
                                val fileName = name.substringAfter("datastore/")
                                if (restorePrefs && (fileName == "app_preferences.json" || fileName == "player_preferences.json")) {
                                    val targetFile = File(File(context.filesDir, "datastore"), fileName)
                                    targetFile.parentFile?.mkdirs()
                                    FileOutputStream(targetFile).use { fos ->
                                        zipIn.copyTo(fos)
                                    }
                                } else if (restoreHistory && fileName == "search_history.json") {
                                    val targetFile = File(File(context.filesDir, "datastore"), fileName)
                                    targetFile.parentFile?.mkdirs()
                                    FileOutputStream(targetFile).use { fos ->
                                        zipIn.copyTo(fos)
                                    }
                                }
                            }
                            zipIn.closeEntry()
                            entry = zipIn.getNextEntry()
                        }
                    }
                }
                withContext(Dispatchers.Main) {
                    uiStateInternal.value = BackupRestoreState.Success("Restore complete! Please restart the app to apply changes.")
                }
            } catch (e: Exception) {
                e.printStackTrace()
                withContext(Dispatchers.Main) {
                    uiStateInternal.value = BackupRestoreState.Error("Restore failed: ${e.localizedMessage}")
                }
            }
        }
    }

    private fun addToZip(file: File, zipPath: String, zipOut: ZipOutputStream) {
        FileInputStream(file).use { fis ->
            val entry = ZipEntry(zipPath)
            zipOut.putNextEntry(entry)
            fis.copyTo(zipOut)
            zipOut.closeEntry()
        }
    }

    fun resetState() {
        uiStateInternal.value = BackupRestoreState.Idle
    }
}

sealed interface BackupRestoreState {
    data object Idle : BackupRestoreState
    data class Loading(val message: String) : BackupRestoreState
    data class Success(val message: String) : BackupRestoreState
    data class Error(val error: String) : BackupRestoreState
}

private val BackupCardShape = RoundedCornerShape(28.dp)

@Composable
fun BackupAndRestoreScreen(
    onNavigateUp: () -> Unit,
    viewModel: BackupRestoreViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsState()

    var backupDb by remember { mutableStateOf(true) }
    var backupPrefs by remember { mutableStateOf(true) }
    var backupHistory by remember { mutableStateOf(true) }

    val createBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        if (uri != null) {
            viewModel.performBackup(context, uri, backupDb, backupPrefs, backupHistory)
        }
    }

    val restoreBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.performRestore(context, uri, backupDb, backupPrefs, backupHistory)
        }
    }

    val selectedCount = listOf(backupDb, backupPrefs, backupHistory).count { it }
    val isBusy = uiState is BackupRestoreState.Loading
    val canRunAction = !isBusy && selectedCount > 0

    MochySubSettingsScaffold(
        title = "Backup & Restore",
        onBack = onNavigateUp,
    ) {
        Text(
            text = "Export your library database, preferences, and watch history into a single archive you can restore anytime.",
            style = mochyTextStyle(14f, FontWeight.Medium, MochySubColors.Muted, -0.1f),
            modifier = Modifier.padding(horizontal = 4.dp),
        )

        Spacer(modifier = Modifier.height(18.dp))

        BackupArchiveSummaryCard(
            selectedCount = selectedCount,
            totalCount = 3,
            modifier = Modifier.mochyHighlightTarget("backup_archive", cornerRadius = 28.dp),
        )

        Spacer(modifier = Modifier.height(12.dp))

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            BackupActionPillButton(
                label = "Back up now",
                iconRes = SettingsR.drawable.mochy10_backup,
                primary = true,
                enabled = canRunAction,
                onClick = {
                    val sdf = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault())
                    val fileName = "KryptonPlayer_Backup_${sdf.format(Date())}.npbackup"
                    createBackupLauncher.launchSafely(context, fileName)
                },
            )
            BackupActionPillButton(
                label = "Restore a backup",
                iconRes = SettingsR.drawable.mochy10_restore,
                primary = false,
                enabled = canRunAction,
                onClick = {
                    restoreBackupLauncher.launchSafely(
                        context,
                        arrayOf("application/zip", "application/octet-stream", "*/*"),
                    )
                },
            )
        }

        AnimatedVisibility(
            visible = uiState != BackupRestoreState.Idle,
            enter = expandVertically(tween(240)) + fadeIn(tween(240)),
            exit = shrinkVertically(tween(200)) + fadeOut(tween(180)),
        ) {
            Column {
                Spacer(modifier = Modifier.height(14.dp))
                BackupStatusCard(
                    state = uiState,
                    onDismiss = viewModel::resetState,
                )
            }
        }

        Spacer(modifier = Modifier.height(22.dp))

        MochySettingsSection(
            title = "What to include",
            items = listOf(
                MochySettingEntry(
                    key = "Library Database",
                    title = "Library Database",
                    description = "All scanned videos, folders metadata, and layouts",
                    iconRes = SettingsR.drawable.mochy10_storage,
                    onClick = { backupDb = !backupDb },
                    trailingContent = { BackupCheckCircle(checked = backupDb) },
                ),
                MochySettingEntry(
                    key = "App Preferences",
                    title = "App Preferences",
                    description = "Theming settings, custom seeds, and slider configurations",
                    iconRes = SettingsR.drawable.mochy10_tune,
                    onClick = { backupPrefs = !backupPrefs },
                    trailingContent = { BackupCheckCircle(checked = backupPrefs) },
                ),
                MochySettingEntry(
                    key = "Watch History & Search",
                    title = "Watch History & Search",
                    description = "Video playback states, durations watched, and search keywords",
                    iconRes = SettingsR.drawable.mochy10_history,
                    onClick = { backupHistory = !backupHistory },
                    trailingContent = { BackupCheckCircle(checked = backupHistory) },
                ),
            ),
        )

        if (selectedCount == 0) {
            Text(
                text = "Select at least one category above to create or restore a backup.",
                style = mochyTextStyle(13f, FontWeight.Medium, MochySubColors.Danger, -0.1f),
                modifier = Modifier.padding(start = 4.dp, end = 4.dp, bottom = 16.dp),
            )
        }

        MochySettingsSection(
            title = "Archive details",
            items = listOf(
                MochySettingEntry(
                    key = "Archive format",
                    title = "Archive format",
                    description = "Compressed ZIP package (.npbackup)",
                    iconRes = SettingsR.drawable.mochy10_download,
                ),
                MochySettingEntry(
                    key = "Storage location",
                    title = "Storage location",
                    description = "Saved locally via Android's file picker in your chosen folder",
                    iconRes = SettingsR.drawable.mochy10_security,
                ),
                MochySettingEntry(
                    key = "After restoring",
                    title = "After restoring",
                    description = "Restart the app to apply restored preferences and history",
                    iconRes = SettingsR.drawable.mochy10_warning,
                ),
            ),
        )
    }
}

@Composable
private fun BackupArchiveSummaryCard(
    selectedCount: Int,
    totalCount: Int,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(BackupCardShape)
            .background(MochySubColors.GroupCard)
            .padding(horizontal = 20.dp, vertical = 18.dp),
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
                painter = painterResource(id = SettingsR.drawable.mochy10_cloud),
                contentDescription = null,
                tint = MochySubColors.IconInk,
                modifier = Modifier.size(16.dp),
            )
        }

        Spacer(modifier = Modifier.width(16.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Portable archive",
                style = mochyTextStyle(16f, FontWeight.Bold, MochySubColors.Ink, -0.25f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = "$selectedCount of $totalCount categories selected · .npbackup",
                style = mochyTextStyle(12.5f, FontWeight.Medium, MochySubColors.Muted, 0f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Spacer(modifier = Modifier.width(10.dp))

        Box(
            modifier = Modifier
                .clip(CircleShape)
                .background(MochySubColors.SubPill)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "$selectedCount/$totalCount",
                style = mochyTextStyle(12f, FontWeight.Bold, Color.White, 0f),
            )
        }
    }
}

@Composable
private fun BackupActionPillButton(
    label: String,
    iconRes: Int,
    primary: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalMochyHaptics.current
    val interaction = remember { MutableInteractionSource() }
    val bgColor = if (primary) Color.White else MochySubColors.GroupCard
    val contentColor = if (primary) MochySubColors.Canvas else Color.White

    Row(
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .mochyItemPress(interaction, pressedScale = 0.97f)
            .fillMaxWidth()
            .heightIn(min = 50.dp)
            .graphicsLayer { alpha = if (enabled) 1f else 0.4f }
            .clip(CircleShape)
            .background(bgColor)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
            ) {
                haptics.play(HapticCue.TAP)
                onClick()
            }
            .padding(horizontal = 20.dp, vertical = 12.dp),
    ) {
        Icon(
            painter = painterResource(id = iconRes),
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = label,
            style = mochyTextStyle(15f, FontWeight.SemiBold, contentColor, -0.3f),
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun BackupStatusCard(
    state: BackupRestoreState,
    onDismiss: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(BackupCardShape)
            .background(MochySubColors.GroupCard)
            .padding(horizontal = 20.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        when (state) {
            is BackupRestoreState.Loading -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Box(
                        modifier = Modifier.size(32.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            strokeWidth = 2.2.dp,
                            color = Color.White,
                            trackColor = MochySubColors.Track,
                        )
                    }
                    Text(
                        text = state.message,
                        style = mochyTextStyle(14.5f, FontWeight.Medium, MochySubColors.Ink, -0.1f),
                    )
                }
            }

            is BackupRestoreState.Success -> {
                StatusOutcomeRow(
                    iconRes = SettingsR.drawable.mochy10_check,
                    accent = MochySubColors.Green,
                    title = "Success",
                    message = state.message,
                )
                StatusDismissPill(onClick = onDismiss)
            }

            is BackupRestoreState.Error -> {
                StatusOutcomeRow(
                    iconRes = SettingsR.drawable.mochy10_warning,
                    accent = MochySubColors.Danger,
                    title = "Error",
                    message = state.error,
                )
                StatusDismissPill(onClick = onDismiss)
            }

            BackupRestoreState.Idle -> Unit
        }
    }
}

@Composable
private fun StatusOutcomeRow(
    iconRes: Int,
    accent: Color,
    title: String,
    message: String,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(accent.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(id = iconRes),
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(16.dp),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = mochyTextStyle(15f, FontWeight.Bold, accent, -0.2f),
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = message,
                style = mochyTextStyle(13f, FontWeight.Medium, MochySubColors.Muted, 0f),
            )
        }
    }
}

@Composable
private fun StatusDismissPill(onClick: () -> Unit) {
    val haptics = LocalMochyHaptics.current
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 42.dp)
            .mochyItemPress(interaction, pressedScale = 0.97f)
            .clip(CircleShape)
            .background(MochySubColors.SubPill)
            .clickable(interactionSource = interaction, indication = null) {
                haptics.play(HapticCue.TAP)
                onClick()
            }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "Dismiss",
            style = mochyTextStyle(14f, FontWeight.SemiBold, Color.White, -0.2f),
        )
    }
}

@Composable
private fun BackupCheckCircle(checked: Boolean) {
    val bg by animateColorAsState(
        targetValue = if (checked) Color.White else Color.Transparent,
        animationSpec = tween(180),
        label = "backup_check_bg",
    )
    val ring by animateColorAsState(
        targetValue = if (checked) Color.White else Color.White.copy(alpha = 0.28f),
        animationSpec = tween(180),
        label = "backup_check_ring",
    )
    Box(
        modifier = Modifier
            .size(22.dp)
            .clip(CircleShape)
            .background(bg)
            .border(1.4.dp, ring, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (checked) {
            Icon(
                painter = painterResource(id = SettingsR.drawable.mochy10_check),
                contentDescription = null,
                tint = MochySubColors.IconInk,
                modifier = Modifier.size(13.dp),
            )
        }
    }
}
