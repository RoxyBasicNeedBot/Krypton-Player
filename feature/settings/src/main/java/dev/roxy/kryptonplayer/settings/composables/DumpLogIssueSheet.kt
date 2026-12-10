package dev.roxy.kryptonplayer.settings.composables

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.roxy.kryptonplayer.core.data.reporting.DumpLogBundle
import dev.roxy.kryptonplayer.core.data.reporting.DumpLogIssueReporter
import dev.roxy.kryptonplayer.core.data.reporting.DumpLogSubmitResult
import dev.roxy.kryptonplayer.core.ui.R
import dev.roxy.kryptonplayer.settings.screens.about.openUriOrToast
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DumpLogIssueSheet(
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.background,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        DumpLogIssueSheetContent(
            onClose = {
                scope.launch { sheetState.hide() }.invokeOnCompletion {
                    onDismiss()
                }
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DumpLogIssueSheetContent(
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    val colorScheme = MaterialTheme.colorScheme
    val bodyScrollState = rememberScrollState()

    val categories = remember {
        listOf(
            "Playback Error",
            "Telegram / TDLib",
            "Crash",
            "UI / Controls",
            "Network / Stream",
            "Audio / Subtitles",
            "Other",
        )
    }
    var selectedCategory by rememberSaveable { mutableStateOf(categories.first()) }
    var issueTitle by rememberSaveable { mutableStateOf("[Bug] Playback / App Log Report") }
    var notes by rememberSaveable { mutableStateOf("") }
    var previewBundle by remember { mutableStateOf<DumpLogBundle?>(null) }
    var isCollectingPreview by remember { mutableStateOf(true) }
    var showLogPreview by rememberSaveable { mutableStateOf(false) }
    var isSubmitting by remember { mutableStateOf(false) }
    var submitResult by remember { mutableStateOf<DumpLogSubmitResult?>(null) }

    androidx.compose.runtime.DisposableEffect(Unit) {
        dev.roxy.kryptonplayer.core.common.AppDiagnosticsHub.recordOverlay("DumpLogIssueSheet", true, "Settings")
        onDispose {
            dev.roxy.kryptonplayer.core.common.AppDiagnosticsHub.recordOverlay("DumpLogIssueSheet", false, "Settings")
        }
    }

    LaunchedEffect(Unit) {
        isCollectingPreview = true
        try {
            previewBundle = DumpLogIssueReporter.collectPreview(
                context = context,
                category = selectedCategory,
                description = notes,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            previewBundle = null
        } finally {
            isCollectingPreview = false
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight(0.90f)
            .navigationBarsPadding()
            .padding(horizontal = 20.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = colorScheme.surfaceContainerHigh,
                    border = BorderStroke(0.8.dp, colorScheme.outlineVariant),
                    modifier = Modifier.size(40.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.BugReport,
                            contentDescription = null,
                            tint = colorScheme.onSurface,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Column {
                    Text(
                        text = "Dump Log",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onSurface,
                    )
                    Text(
                        text = "Sanitized diagnostics & GitHub issue report",
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant,
                    )
                }
            }

            Row {
                IconButton(
                    enabled = !isCollectingPreview && !isSubmitting,
                    onClick = {
                        scope.launch {
                            isCollectingPreview = true
                            try {
                                previewBundle = DumpLogIssueReporter.collectPreview(
                                    context = context,
                                    category = selectedCategory,
                                    description = notes,
                                )
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                            } finally {
                                isCollectingPreview = false
                            }
                        }
                    },
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Refresh Dump Log",
                        tint = colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = onClose) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_close),
                        contentDescription = "Close",
                        tint = colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        HorizontalDivider(
            thickness = 0.6.dp,
            color = colorScheme.outlineVariant.copy(alpha = 0.65f),
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(bodyScrollState)
                .padding(vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = colorScheme.surfaceContainerLow,
                border = BorderStroke(0.9.dp, colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (isCollectingPreview) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                            )
                            Text(
                                text = "Collecting sanitized device specs, TDLib & logcat…",
                                style = MaterialTheme.typography.bodySmall,
                                color = colorScheme.onSurfaceVariant,
                            )
                        }
                    } else {
                        val bundle = previewBundle
                        if (bundle != null) {
                            val specs = bundle.specs
                            val diag = bundle.diagnostics
                            val appSnap = bundle.appSnapshot
                            val apiErrs = appSnap.apiStats.httpErrorCount + appSnap.apiStats.networkErrorCount
                            Text(
                                text = "Captured Engine & App Diagnostics",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = colorScheme.onSurface,
                            )
                            Text(
                                text = "${specs.manufacturer} ${specs.model} · Android ${specs.androidVersion} (API ${specs.sdkInt}) · ${specs.networkSummary}",
                                style = MaterialTheme.typography.bodySmall,
                                color = colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = "Window: ${appSnap.activeActivity} (${appSnap.activeRoute}) · Overlays: ${appSnap.openOverlays.size}",
                                style = MaterialTheme.typography.bodySmall,
                                color = colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = "v${specs.versionName} (${specs.versionCode}) · Heap ${specs.usedHeapMb}/${specs.maxHeapMb}MB · ${specs.mediaPermissionSummary}",
                                style = MaterialTheme.typography.bodySmall,
                                color = colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = "API: ${appSnap.apiStats.totalRequests} req (${apiErrs} err, ${appSnap.apiStats.failoverCount} failovers) · App Errors: ${appSnap.capturedErrors.size}",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (apiErrs > 0 || appSnap.capturedErrors.isNotEmpty()) colorScheme.error else colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = "TDLib: ${diag.tdlibAuthState} (${diag.tdlibSessionMode}, files=${diag.tdlibCachedFilesCount}, chats=${diag.tdlibResolvedChatsCount})",
                                style = MaterialTheme.typography.bodySmall,
                                color = colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = "MPV: ${diag.playbackState} · vo=${diag.mpvVo} (ok=${diag.mpvVoConfigured}) · hwdec=${diag.mpvHwdecCurrent} · surface=${diag.mpvSurfaceAttached}",
                                style = MaterialTheme.typography.bodySmall,
                                color = colorScheme.onSurfaceVariant,
                            )
                            if (diag.mpvAudioOnlyAnomaly.isNotBlank()) {
                                Text(
                                    text = "Audio-Only Video Alert: ${diag.mpvAudioOnlyAnomaly}",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colorScheme.error,
                                )
                            }
                            Text(
                                text = "Captured: ${bundle.logLineCount} logcat · ${appSnap.capturedErrors.size} errors · ${appSnap.apiStats.recentErrors.size} API err · ${diag.tdlibEvents.size} TDLib · ${diag.mpvLogs.size} MPV · ${appSnap.windowEvents.size} windows",
                                style = MaterialTheme.typography.labelSmall,
                                color = colorScheme.primary,
                            )

                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = colorScheme.surfaceContainer,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { showLogPreview = !showLogPreview }
                                    .testTag("dump_log_preview_toggle"),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = if (showLogPreview) "Hide Full Sanitized Dump Preview" else "Preview Complete Dump (Windows + API + Errors + Logcat)",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = colorScheme.onSurface,
                                    )
                                    Icon(
                                        imageVector = if (showLogPreview) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                                        contentDescription = null,
                                        tint = colorScheme.onSurfaceVariant,
                                    )
                                }
                            }

                            AnimatedVisibility(
                                visible = showLogPreview,
                                enter = expandVertically() + fadeIn(),
                                exit = shrinkVertically() + fadeOut(),
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = colorScheme.surfaceContainerLowest,
                                    border = BorderStroke(0.7.dp, colorScheme.outlineVariant),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 120.dp, max = 230.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .verticalScroll(rememberScrollState())
                                            .padding(10.dp),
                                    ) {
                                        Text(
                                            text = bundle.fullPlainTextDump.ifBlank {
                                                bundle.sanitizedLogcat.ifBlank { "No sanitized log lines captured." }
                                            },
                                            style = MaterialTheme.typography.bodySmall.copy(
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 11.sp,
                                                lineHeight = 15.sp,
                                            ),
                                            color = colorScheme.onSurface.copy(alpha = 0.88f),
                                        )
                                    }
                                }
                            }
                        } else {
                            Text(
                                text = "Unable to preview logcat automatically; you can still create or copy a diagnostics report.",
                                style = MaterialTheme.typography.bodySmall,
                                color = colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            when (val result = submitResult) {
                is DumpLogSubmitResult.IssueCreated -> {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = colorScheme.primaryContainer.copy(alpha = 0.45f),
                        border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.6f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("dump_log_issue_created"),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    tint = colorScheme.primary,
                                    modifier = Modifier.size(20.dp),
                                )
                                Text(
                                    text = "Issue #${result.issueNumber} created on GitHub!",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = colorScheme.onSurface,
                                )
                            }
                            Text(
                                text = result.issueUrl,
                                style = MaterialTheme.typography.bodySmall,
                                color = colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        copyToClipboard(
                                            context = context,
                                            label = "GitHub Issue URL",
                                            text = result.issueUrl,
                                            toastMessage = "Issue link copied",
                                        )
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ContentCopy,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Copy Link", maxLines = 1)
                                }
                                Button(
                                    onClick = { uriHandler.openUriOrToast(result.issueUrl, context) },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.weight(1.25f),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.OpenInBrowser,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Open Issue #${result.issueNumber}", maxLines = 1)
                                }
                            }
                        }
                    }
                }

                is DumpLogSubmitResult.FallbackReady -> {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = colorScheme.surfaceContainerHigh,
                        border = BorderStroke(1.dp, colorScheme.outline),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("dump_log_fallback_ready"),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Info,
                                    contentDescription = null,
                                    tint = colorScheme.primary,
                                    modifier = Modifier.size(20.dp),
                                )
                                Text(
                                    text = "Pre-filled GitHub Issue Ready",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = colorScheme.onSurface,
                                )
                            }
                            Text(
                                text = result.reason,
                                style = MaterialTheme.typography.bodySmall,
                                color = colorScheme.onSurfaceVariant,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        copyToClipboard(
                                            context = context,
                                            label = "Krypton Player Sanitized Report",
                                            text = result.markdownReport,
                                            toastMessage = "Sanitized report copied to clipboard",
                                        )
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ContentCopy,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Copy Report", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                OutlinedButton(
                                    onClick = {
                                        scope.launch {
                                            shareDumpTextFile(context, result.fullPlainTextDump)
                                        }
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Share,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Share .txt", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            Button(
                                onClick = { uriHandler.openUriOrToast(result.prefilledIssueUrl, context) },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.OpenInBrowser,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Open Pre-filled GitHub Issue")
                            }
                        }
                    }
                }

                null -> Unit
            }

            OutlinedTextField(
                value = issueTitle,
                onValueChange = { issueTitle = it },
                label = { Text("Issue Title") },
                singleLine = true,
                enabled = !isSubmitting,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("dump_log_title_input"),
            )

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Category",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = colorScheme.onSurface,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    categories.forEach { category ->
                        val selected = selectedCategory == category
                        FilterChip(
                            selected = selected,
                            onClick = { selectedCategory = category },
                            enabled = !isSubmitting,
                            label = {
                                Text(
                                    text = category,
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = colorScheme.primary,
                                selectedLabelColor = colorScheme.onPrimary,
                            ),
                        )
                    }
                }
            }

            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text("Notes / Steps to Reproduce (Optional)") },
                placeholder = { Text("Describe what happened, file format, or steps to reproduce…") },
                minLines = 3,
                maxLines = 5,
                enabled = !isSubmitting,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("dump_log_notes_input"),
            )
        }

        HorizontalDivider(
            thickness = 0.6.dp,
            color = colorScheme.outlineVariant.copy(alpha = 0.65f),
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(
                onClick = {
                    scope.launch {
                        val bundle = runCatching {
                            DumpLogIssueReporter.collectPreview(
                                context = context,
                                category = selectedCategory,
                                description = notes,
                            )
                        }.onFailure { if (it is CancellationException) throw it }.getOrNull() ?: previewBundle

                        if (bundle != null) {
                            previewBundle = bundle
                            copyToClipboard(
                                context = context,
                                label = "Krypton Player Dump Log",
                                text = bundle.fullPlainTextDump,
                                toastMessage = "Full sanitized dump copied",
                            )
                        } else {
                            Toast.makeText(context, "Unable to collect dump log", Toast.LENGTH_SHORT).show()
                        }
                    }
                },
                enabled = !isCollectingPreview && !isSubmitting,
                shape = RoundedCornerShape(14.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                modifier = Modifier
                    .weight(0.8f)
                    .height(46.dp)
                    .testTag("dump_log_copy_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.ContentCopy,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "Copy",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            OutlinedButton(
                onClick = {
                    scope.launch {
                        val bundle = runCatching {
                            DumpLogIssueReporter.collectPreview(
                                context = context,
                                category = selectedCategory,
                                description = notes,
                            )
                        }.onFailure { if (it is CancellationException) throw it }.getOrNull() ?: previewBundle

                        if (bundle != null) {
                            previewBundle = bundle
                            shareDumpTextFile(context, bundle.fullPlainTextDump)
                        } else {
                            Toast.makeText(context, "Unable to collect dump log", Toast.LENGTH_SHORT).show()
                        }
                    }
                },
                enabled = !isCollectingPreview && !isSubmitting,
                shape = RoundedCornerShape(14.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                modifier = Modifier
                    .weight(0.8f)
                    .height(46.dp)
                    .testTag("dump_log_share_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Share,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = ".txt",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Button(
                onClick = {
                    scope.launch {
                        isSubmitting = true
                        try {
                            val result = DumpLogIssueReporter.submitDumpLogIssue(
                                context = context,
                                title = issueTitle,
                                category = selectedCategory,
                                description = notes,
                            )
                            submitResult = result
                            bodyScrollState.animateScrollTo(0)
                            if (result is DumpLogSubmitResult.FallbackReady) {
                                copyToClipboard(
                                    context = context,
                                    label = "Krypton Player Sanitized Report",
                                    text = result.markdownReport,
                                    toastMessage = "Full report copied — opening GitHub issue",
                                )
                                uriHandler.openUriOrToast(result.prefilledIssueUrl, context)
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Toast.makeText(
                                context,
                                "Unable to create issue: ${e.message ?: "Unknown error"}",
                                Toast.LENGTH_SHORT,
                            ).show()
                        } finally {
                            isSubmitting = false
                        }
                    }
                },
                enabled = !isSubmitting && issueTitle.isNotBlank(),
                shape = RoundedCornerShape(14.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colorScheme.primary,
                    contentColor = colorScheme.onPrimary,
                ),
                modifier = Modifier
                    .weight(1.4f)
                    .height(46.dp)
                    .testTag("dump_log_submit_button"),
            ) {
                if (isSubmitting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = colorScheme.onPrimary,
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Creating…", fontWeight = FontWeight.Bold, maxLines = 1)
                } else {
                    Icon(
                        imageVector = Icons.Rounded.BugReport,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Create Issue",
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

private fun copyToClipboard(
    context: Context,
    label: String,
    text: String,
    toastMessage: String,
) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    if (clipboard != null) {
        clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
        Toast.makeText(context, toastMessage, Toast.LENGTH_SHORT).show()
    }
}

private suspend fun shareDumpTextFile(
    context: Context,
    fullDumpText: String,
) {
    runCatching {
        val file = DumpLogIssueReporter.exportDumpFile(context, fullDumpText)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "Krypton Player Advanced Dump Log")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(shareIntent, "Share Dump Log File"))
    }.onFailure { err ->
        if (err is CancellationException) throw err
        Toast.makeText(
            context,
            "Unable to share dump file: ${err.message ?: "Unknown error"}",
            Toast.LENGTH_SHORT,
        ).show()
    }
}
