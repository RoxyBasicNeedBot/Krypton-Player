package dev.roxy.kryptonplayer.core.ui.components

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.roxy.kryptonplayer.core.data.update.AppUpdateInfo
import dev.roxy.kryptonplayer.core.data.update.UpdateState
import dev.roxy.kryptonplayer.core.ui.theme.JioHotstarFontFamily

/** Detects the primary supported ABI of the current Android device. */
fun detectDeviceAbi(): String {
    val supportedAbis = Build.SUPPORTED_ABIS ?: emptyArray()
    for (abi in supportedAbis) {
        if (abi.contains("arm64-v8a") || abi.contains("arm64")) return "arm64-v8a"
        if (abi.contains("armeabi-v7a") || abi.contains("armv7")) return "armeabi-v7a"
        if (abi.contains("x86_64")) return "x86_64"
    }
    return "universal"
}

/**
 * Monochrome obsidian update bottom sheet preserving the public
 * [ExpressiveUpdateBottomSheet] contract while matching Mochy Music v10.4.0's
 * `UpdatePromptSheet`, spinning `VersionRing`, and pill-filling progress bar.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExpressiveUpdateBottomSheet(
    info: AppUpdateInfo,
    updateState: UpdateState,
    currentVersionName: String,
    onDownload: () -> Unit,
    onInstall: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    onRemindLater: (() -> Unit)? = null,
    onSkipVersion: (() -> Unit)? = null,
    onOpenReleaseUrl: (() -> Unit)? = null,
    sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
) {
    val context = LocalContext.current
    val scrollState = rememberScrollState()

    val isDownloading = updateState is UpdateState.Downloading
    val isVerifying = updateState is UpdateState.Verifying
    val isReady = updateState is UpdateState.ReadyToInstall
    val isError = updateState is UpdateState.Error
    val isBusy = isDownloading || isVerifying

    val dlState = updateState as? UpdateState.Downloading
    val downloadProgress = dlState?.progress ?: -1
    val bytesDownloaded = dlState?.bytesDownloaded ?: 0L
    val totalBytes = dlState?.totalBytes?.takeIf { it > 0L } ?: info.fileSize
    val downloadSpeed = dlState?.speedBytesPerSec ?: 0L
    val progressFraction = if (downloadProgress in 0..100) downloadProgress / 100f else 0f

    val detectedAbi = remember { detectDeviceAbi() }
    val targetShort = remember(info.versionName) { shortUpdateVersion(info.versionName) }
    val currentShort = remember(currentVersionName) { shortUpdateVersion(currentVersionName) }
    var isChangelogExpanded by remember { mutableStateOf(true) }

    ModalBottomSheet(
        onDismissRequest = {
            if (!isBusy) onDismiss()
        },
        sheetState = sheetState,
        containerColor = MochyUpdateColors.SheetBg,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 12.dp, bottom = 6.dp)
                    .width(38.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.28f)),
            )
        },
        modifier = modifier,
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            MochyVersionRing(
                text = "KRYPTON $targetShort",
                scrollProgress = { (scrollState.value / 320f).coerceIn(0f, 1f) },
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .layout { measurable, constraints ->
                        val placeable = measurable.measure(
                            constraints.copy(
                                minWidth = 0,
                                minHeight = 0,
                                maxWidth = Constraints.Infinity,
                                maxHeight = Constraints.Infinity,
                            ),
                        )
                        layout(0, 0) {
                            placeable.place(x = (-190).dp.roundToPx(), y = (-120).dp.roundToPx())
                        }
                    },
            )

            Column(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(scrollState)
                        .padding(horizontal = 24.dp)
                        .padding(top = 8.dp, bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    MochyUpdateBrandBadge(size = 84.dp, circular = true)

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = "Krypton Player Update",
                                fontFamily = JioHotstarFontFamily,
                                color = Color.White,
                                fontSize = 16.5.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = (-0.3).sp,
                            )
                            MochyUpdateTagPill(
                                label = if (isReady) "READY" else "STABLE",
                                accentColor = MochyUpdateColors.StableGreen,
                            )
                        }

                        Row(
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = targetShort,
                                fontFamily = JioHotstarFontFamily,
                                color = Color.White,
                                fontSize = 40.sp,
                                lineHeight = 44.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = (-1.8).sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (currentShort.isNotBlank()) {
                                Text(
                                    text = "$currentShort → $targetShort",
                                    fontFamily = JioHotstarFontFamily,
                                    color = MochyUpdateColors.Muted,
                                    fontSize = 12.5.sp,
                                    modifier = Modifier.padding(bottom = 8.dp),
                                )
                            }
                        }

                        if (info.releaseDate.isNotBlank()) {
                            Text(
                                text = "Released ${info.releaseDate}",
                                fontFamily = JioHotstarFontFamily,
                                color = MochyUpdateColors.Muted,
                                fontSize = 12.sp,
                            )
                        }
                    }

                    // Collapsible Changelog Card
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(MochyUpdateColors.CardSurface)
                            .border(0.75.dp, MochyUpdateColors.Hairline, RoundedCornerShape(20.dp))
                            .animateContentSize(tween(220))
                            .padding(16.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { isChangelogExpanded = !isChangelogExpanded },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "Changes in $targetShort",
                                fontFamily = JioHotstarFontFamily,
                                color = Color.White,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = (-0.3).sp,
                            )
                            Icon(
                                imageVector = if (isChangelogExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = if (isChangelogExpanded) "Collapse" else "Expand",
                                tint = Color.White.copy(alpha = 0.72f),
                                modifier = Modifier.size(20.dp),
                            )
                        }

                        AnimatedVisibility(visible = isChangelogExpanded) {
                            Column(modifier = Modifier.padding(top = 10.dp)) {
                                ChangelogMarkdown(
                                    markdown = info.changelog,
                                    color = MochyUpdateColors.SoftText,
                                    strongColor = Color.White,
                                    linkColor = Color.White,
                                    codeBackground = Color.White.copy(alpha = 0.08f),
                                    codeTextColor = Color.White.copy(alpha = 0.92f),
                                    fontSize = 12.5.sp,
                                    lineHeight = 18.sp,
                                    emptyText = "Bug fixes, polish, and performance improvements.",
                                )
                            }
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "TO BE INSTALLED",
                            color = MochyUpdateColors.Muted,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.8.sp,
                        )
                        MochyUpdateTargetCard(
                            fileName = info.fileName,
                            packageName = context.packageName,
                            fileSizeBytes = totalBytes,
                            abiBadge = detectedAbi,
                            isRecommended = true,
                        )
                    }

                    if (isError) {
                        Text(
                            text = (updateState as UpdateState.Error).message,
                            fontFamily = JioHotstarFontFamily,
                            color = MochyUpdateColors.ErrorRed,
                            fontSize = 12.5.sp,
                        )
                    }
                }

                // Sticky bottom action bar matching Mochy's stacked capsule buttons
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 24.dp)
                        .padding(top = 8.dp, bottom = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    val etaText = if (isDownloading) formatUpdateEta(bytesDownloaded, totalBytes, downloadSpeed) else ""
                    val speedText = if (isDownloading) formatMochyUpdateSpeed(downloadSpeed) else ""
                    val subTelemetry = when {
                        isDownloading -> listOfNotNull(
                            if (totalBytes > 0L) "${formatMochyUpdateBytes(bytesDownloaded)} / ${formatMochyUpdateBytes(totalBytes)}" else if (bytesDownloaded > 0L) formatMochyUpdateBytes(bytesDownloaded) else null,
                            speedText.takeIf { it.isNotBlank() },
                            etaText.takeIf { it.isNotBlank() },
                        ).joinToString(" · ").takeIf { it.isNotBlank() }
                        isVerifying -> (updateState as UpdateState.Verifying).message
                        else -> null
                    }

                    MochyUpdatePillButton(
                        label = when {
                            isDownloading && downloadProgress in 0..100 -> "Downloading… $downloadProgress%"
                            isDownloading -> "Preparing download…"
                            isVerifying -> "Verifying APK…"
                            isReady -> "Install Update"
                            isError -> "Retry Download"
                            else -> "Download & Install"
                        },
                        subtitle = subTelemetry,
                        enabled = !isBusy,
                        progress = when {
                            isDownloading -> progressFraction
                            isVerifying -> 1f
                            else -> 0f
                        },
                        indeterminate = isVerifying || (isDownloading && downloadProgress !in 0..100),
                        highlightWhite = isReady,
                        onClick = { if (isReady) onInstall() else onDownload() },
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (onOpenReleaseUrl != null) {
                            MochyUpdatePillButton(
                                label = "GitHub",
                                enabled = !isBusy,
                                dimmed = isBusy,
                                onClick = onOpenReleaseUrl,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        MochyUpdatePillButton(
                            label = if (onRemindLater != null) "Remind later" else if (onSkipVersion != null && !isReady) "Skip" else "Close",
                            enabled = !isBusy,
                            dimmed = isBusy,
                            onClick = {
                                when {
                                    onRemindLater != null -> onRemindLater()
                                    onSkipVersion != null && !isReady -> onSkipVersion()
                                    else -> onDismiss()
                                }
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}
