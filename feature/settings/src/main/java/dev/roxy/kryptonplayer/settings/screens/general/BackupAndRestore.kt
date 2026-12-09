package dev.roxy.kryptonplayer.settings.screens.general

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.roxy.kryptonplayer.core.ui.components.MochiSettingsCard
import dev.roxy.kryptonplayer.core.ui.components.MochiSettingsColors
import dev.roxy.kryptonplayer.core.ui.components.MochiSubScreenTopBar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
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

    Scaffold(
        topBar = {
            MochiSubScreenTopBar(
                title = "Backup & Restore",
                onNavigateUp = onNavigateUp,
            )
        },
        containerColor = MochiSettingsColors.Canvas,
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Hero Card
            MochiSettingsCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
                containerColor = MochiSettingsColors.Card,
                borderColor = MochiSettingsColors.Border,
                cornerRadius = 22.dp,
            ) {
                Row(
                    modifier = Modifier.padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MochiSettingsColors.IconBadge,
                        border = BorderStroke(0.75.dp, MochiSettingsColors.Border),
                        modifier = Modifier.size(54.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Backup,
                                contentDescription = null,
                                tint = MochiSettingsColors.AccentWhite,
                                modifier = Modifier.size(28.dp),
                            )
                        }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Selective Cloud Backup",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MochiSettingsColors.TextPrimary,
                        )
                        Text(
                            text = "Keep your preferences, media library database, and watch history safe by exporting a backup file.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MochiSettingsColors.TextSecondary,
                        )
                    }
                }
            }

            // Options Selection
            MochiSettingsCard(
                modifier = Modifier.fillMaxWidth(),
                containerColor = MochiSettingsColors.Card,
                borderColor = MochiSettingsColors.Border,
                cornerRadius = 20.dp,
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "SELECTIVE BACKUP CATEGORIES",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.8.sp,
                        color = MochiSettingsColors.TextSecondary,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp),
                    )

                    BackupCategoryOption(
                        title = "Library Database",
                        subtitle = "All scanned videos, folders metadata, and layouts",
                        checked = backupDb,
                        onCheckedChange = { backupDb = it },
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        thickness = 0.6.dp,
                        color = MochiSettingsColors.Divider,
                    )
                    BackupCategoryOption(
                        title = "App Preferences",
                        subtitle = "Theming settings, custom seeds, and slider configurations",
                        checked = backupPrefs,
                        onCheckedChange = { backupPrefs = it },
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        thickness = 0.6.dp,
                        color = MochiSettingsColors.Divider,
                    )
                    BackupCategoryOption(
                        title = "Watch History & Search",
                        subtitle = "Video playback states, durations watched, and search keywords",
                        checked = backupHistory,
                        onCheckedChange = { backupHistory = it },
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                }
            }

            // Action Buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Button(
                    onClick = {
                        val sdf = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault())
                        val fileName = "KryptonPlayer_Backup_${sdf.format(Date())}.npbackup"
                        createBackupLauncher.launch(fileName)
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MochiSettingsColors.AccentWhite,
                        contentColor = MochiSettingsColors.Canvas,
                    ),
                ) {
                    Icon(imageVector = Icons.Default.Backup, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Export", fontWeight = FontWeight.SemiBold)
                }

                Button(
                    onClick = {
                        restoreBackupLauncher.launch(arrayOf("application/zip", "application/octet-stream", "*/*"))
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(0.75.dp, MochiSettingsColors.Border),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MochiSettingsColors.Row,
                        contentColor = MochiSettingsColors.TextPrimary,
                    ),
                ) {
                    Icon(imageVector = Icons.Default.Restore, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Import", fontWeight = FontWeight.SemiBold)
                }
            }

            // Status Loading/Success Dialogs
            AnimatedVisibility(visible = uiState != BackupRestoreState.Idle) {
                MochiSettingsCard(
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = MochiSettingsColors.CardElevated,
                    borderColor = MochiSettingsColors.Border,
                    cornerRadius = 18.dp,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        when (val state = uiState) {
                            is BackupRestoreState.Loading -> {
                                LoadingIndicator(
                                    modifier = Modifier.size(56.dp),
                                    color = MochiSettingsColors.AccentWhite,
                                )
                                Text(
                                    text = state.message,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MochiSettingsColors.TextPrimary,
                                )
                            }
                            is BackupRestoreState.Success -> {
                                Text(
                                    text = "Success",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = Color(0xFF4CAF50),
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = state.message,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MochiSettingsColors.TextSecondary,
                                )
                                TextButton(onClick = { viewModel.resetState() }) {
                                    Text("Dismiss", color = MochiSettingsColors.AccentWhite)
                                }
                            }
                            is BackupRestoreState.Error -> {
                                Text(
                                    text = "Error",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = Color(0xFFEF5350),
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = state.error,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MochiSettingsColors.TextSecondary,
                                )
                                TextButton(onClick = { viewModel.resetState() }) {
                                    Text("Dismiss", color = MochiSettingsColors.AccentWhite)
                                }
                            }
                            BackupRestoreState.Idle -> {}
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

/**
 * Selectable checkbox row for a single backup/restore category inside a matte obsidian card.
 */
@Composable
private fun BackupCategoryOption(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = CheckboxDefaults.colors(
                checkedColor = MochiSettingsColors.AccentWhite,
                uncheckedColor = MochiSettingsColors.TextMuted,
                checkmarkColor = MochiSettingsColors.Canvas,
            ),
        )
        Spacer(modifier = Modifier.width(8.dp))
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
}
