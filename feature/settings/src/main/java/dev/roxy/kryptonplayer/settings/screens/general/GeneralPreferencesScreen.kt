/*
 * General & System Maintenance screen ported and adapted from
 * Mochy Music v10.4.0 (commit 5812043e), GPL-3.0:
 *   https://github.com/realidkroo/Mochy-Music
 *   - ui/screens/settings/AppBehaviourSettingsScreen.kt
 *   - ui/component/SubSettingsScaffold.kt & SettingsGroup.kt
 *
 * Licensed under the GNU General Public License v3.0 (GPL-3.0).
 */
package dev.roxy.kryptonplayer.settings.screens.general

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.roxy.kryptonplayer.core.ui.R
import dev.roxy.kryptonplayer.core.ui.components.CancelButton
import dev.roxy.kryptonplayer.core.ui.components.NextDialog
import dev.roxy.kryptonplayer.core.ui.preview.DayNightPreview
import dev.roxy.kryptonplayer.core.ui.theme.JioHotstarFontFamily
import dev.roxy.kryptonplayer.core.ui.theme.KryptonPlayerTheme
import dev.roxy.kryptonplayer.feature.settings.R as SettingsR
import dev.roxy.kryptonplayer.settings.composables.settings.MochySettingsSection
import dev.roxy.kryptonplayer.settings.composables.settings.MochySubColors
import dev.roxy.kryptonplayer.settings.composables.settings.MochySubSearchBar
import dev.roxy.kryptonplayer.settings.composables.settings.MochySubSettingsScaffold
import dev.roxy.kryptonplayer.settings.composables.settings.formatMochyBytes
import dev.roxy.kryptonplayer.settings.composables.settings.matchingQuery
import dev.roxy.kryptonplayer.settings.composables.settings.mochyLinkEntry
import java.io.File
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

@Composable
private fun GeneralPreferencesContent(
    uiState: GeneralPreferencesUiState,
    onEvent: (GeneralPreferencesUiEvent) -> Unit,
    onNavigateUp: () -> Unit,
) {
    val context = LocalContext.current
    var query by rememberSaveable { mutableStateOf("") }
    var cacheRefreshNonce by remember { mutableIntStateOf(0) }
    var thumbnailCacheBytes by remember { mutableLongStateOf(0L) }
    var thumbnailCacheFiles by remember { mutableIntStateOf(0) }

    LaunchedEffect(cacheRefreshNonce) {
        if (cacheRefreshNonce > 0) {
            delay(250L)
        }
        val (bytes, count) = withContext(Dispatchers.IO) {
            measureDirectoryStats(File(context.cacheDir, "image_cache"))
        }
        thumbnailCacheBytes = bytes
        thumbnailCacheFiles = count
    }

    val cacheSummary = remember(thumbnailCacheBytes, thumbnailCacheFiles) {
        if (thumbnailCacheBytes > 0L) {
            "${formatMochyBytes(thumbnailCacheBytes)} · $thumbnailCacheFiles ${if (thumbnailCacheFiles == 1) "file" else "files"}"
        } else {
            "Empty · up to date"
        }
    }

    val systemItems = listOf(
        mochyLinkEntry(
            key = "App language",
            title = "App language",
            value = "Open system per-app language settings",
            iconRes = SettingsR.drawable.mochy10_translate,
            keywords = "language locale region translate",
            onClick = { openSystemAppLanguage(context) },
        ),
        mochyLinkEntry(
            key = "System app info",
            title = "App permissions & info",
            value = "Manage Android permissions, battery & defaults",
            iconRes = SettingsR.drawable.mochy10_smartphone,
            keywords = "permissions info defaults battery android system",
            onClick = { openSystemAppDetails(context) },
        ),
    ).matchingQuery(query)

    val maintenanceItems = listOf(
        mochyLinkEntry(
            key = "Delete thumbnail cache",
            title = stringResource(R.string.delete_thumbnail_cache),
            value = cacheSummary,
            iconRes = SettingsR.drawable.mochy10_cached,
            keywords = "thumbnail cache disk clean image clear",
            highlightKey = "general_maintenance",
            onClick = {
                onEvent(GeneralPreferencesUiEvent.ShowDialog(GeneralPreferencesDialog.ClearThumbnailCacheDialog))
            },
        ),
        mochyLinkEntry(
            key = "Reset settings",
            title = stringResource(R.string.reset_settings),
            value = stringResource(R.string.reset_settings_description),
            iconRes = SettingsR.drawable.mochy10_delete_history,
            keywords = "reset factory defaults restore clear preferences",
            danger = true,
            onClick = {
                onEvent(GeneralPreferencesUiEvent.ShowDialog(GeneralPreferencesDialog.ResetSettingsDialog))
            },
        ),
    ).matchingQuery(query)

    MochySubSettingsScaffold(
        title = stringResource(id = R.string.general_name),
        onBack = onNavigateUp,
        searchBar = {
            MochySubSearchBar(
                query = query,
                onQueryChange = { query = it },
                placeholder = "Search general settings...",
            )
        },
    ) {
        if (systemItems.isEmpty() && maintenanceItems.isEmpty()) {
            Text(
                text = "Nothing matches \"$query\"",
                fontFamily = JioHotstarFontFamily,
                fontSize = 15.sp,
                color = Color.White.copy(alpha = 0.6f),
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 12.dp),
            )
        } else {
            MochySettingsSection(
                title = "System",
                items = systemItems,
            )
            MochySettingsSection(
                title = stringResource(id = R.string.user_data),
                items = maintenanceItems,
            )
        }
        Spacer(modifier = Modifier.height(24.dp))
    }

    uiState.showDialog?.let { dialog ->
        when (dialog) {
            GeneralPreferencesDialog.ClearThumbnailCacheDialog -> {
                NextDialog(
                    onDismissRequest = { onEvent(GeneralPreferencesUiEvent.ShowDialog(null)) },
                    title = {
                        Text(text = stringResource(R.string.delete_thumbnail_cache))
                    },
                    confirmButton = {
                        TextButton(
                            onClick = {
                                onEvent(GeneralPreferencesUiEvent.ClearThumbnailCache)
                                onEvent(GeneralPreferencesUiEvent.ShowDialog(null))
                                cacheRefreshNonce++
                            },
                        ) {
                            Text(text = stringResource(R.string.delete), color = MochySubColors.Danger)
                        }
                    },
                    dismissButton = {
                        CancelButton(onClick = { onEvent(GeneralPreferencesUiEvent.ShowDialog(null)) })
                    },
                    content = {
                        Text(
                            text = stringResource(R.string.delete_thumbnail_cache_confirmation),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    },
                )
            }
            GeneralPreferencesDialog.ResetSettingsDialog -> {
                NextDialog(
                    onDismissRequest = { onEvent(GeneralPreferencesUiEvent.ShowDialog(null)) },
                    title = {
                        Text(text = stringResource(R.string.reset_settings))
                    },
                    confirmButton = {
                        TextButton(
                            onClick = {
                                onEvent(GeneralPreferencesUiEvent.ResetSettings)
                                onEvent(GeneralPreferencesUiEvent.ShowDialog(null))
                            },
                        ) {
                            Text(text = stringResource(R.string.reset), color = MochySubColors.Danger)
                        }
                    },
                    dismissButton = {
                        CancelButton(onClick = { onEvent(GeneralPreferencesUiEvent.ShowDialog(null)) })
                    },
                    content = {
                        Text(
                            text = stringResource(R.string.reset_settings_confirmation),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    },
                )
            }
        }
    }
}

private fun openSystemAppDetails(context: Context) {
    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
        data = Uri.fromParts("package", context.packageName, null)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        try {
            context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
            Toast.makeText(context, "Unable to open system settings on this device", Toast.LENGTH_SHORT).show()
        }
    }
}

private fun openSystemAppLanguage(context: Context) {
    val primary = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Intent(Settings.ACTION_APP_LOCALE_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
        }
    } else {
        Intent(Settings.ACTION_LOCALE_SETTINGS)
    }
    primary.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        context.startActivity(primary)
    } catch (_: ActivityNotFoundException) {
        try {
            context.startActivity(Intent(Settings.ACTION_LOCALE_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
            Toast.makeText(context, "Unable to open language settings on this device", Toast.LENGTH_SHORT).show()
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
