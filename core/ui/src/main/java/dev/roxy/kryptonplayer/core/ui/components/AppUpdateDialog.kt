package dev.roxy.kryptonplayer.core.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.roxy.kryptonplayer.core.data.update.ApkAsset
import dev.roxy.kryptonplayer.core.data.update.GitHubCommitInfo
import dev.roxy.kryptonplayer.core.ui.theme.JioHotstarFontFamily

private fun formatApkSize(bytes: Long): String = formatMochyUpdateBytes(bytes)

/**
 * Monochrome obsidian update dialog preserving the public [AppUpdateDialog] contract,
 * adapted from Mochy Music v10.4.0's `UpdateSheet` + `VersionRing` + pill-filling progress button.
 */
@Composable
fun AppUpdateDialog(
    versionName: String,
    changelog: String,
    currentVersionName: String = "",
    fileSize: Long = 0L,
    releaseDate: String = "",
    downloadProgress: Int = -1,
    bytesDownloaded: Long = 0L,
    totalBytes: Long = 0L,
    isReadyToInstall: Boolean = false,
    apkAssets: List<ApkAsset> = emptyList(),
    commits: List<GitHubCommitInfo> = emptyList(),
    isUpToDate: Boolean = false,
    onDownload: () -> Unit,
    onDownloadAsset: ((ApkAsset) -> Unit)? = null,
    onInstall: () -> Unit = {},
    onDismiss: () -> Unit,
    onOpenReleaseUrl: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val scrollState = rememberScrollState()

    val isDownloading = downloadProgress in 0..100
    val effectiveSize = if (totalBytes > 0L) totalBytes else fileSize
    val targetShort = remember(versionName) { shortUpdateVersion(versionName) }
    val currentShort = remember(currentVersionName) { shortUpdateVersion(currentVersionName) }

    val effectiveAssets = remember(apkAssets, fileSize) {
        if (apkAssets.isNotEmpty()) {
            apkAssets
        } else {
            listOf(
                ApkAsset("app-arm64-v8a-release.apk", "", fileSize, "arm64-v8a", isRecommended = true),
                ApkAsset("app-armeabi-v7a-release.apk", "", fileSize, "armeabi-v7a", isRecommended = false),
                ApkAsset("app-universal-release.apk", "", fileSize, "universal", isRecommended = false),
            )
        }
    }

    var selectedTab by remember { mutableIntStateOf(0) } // 0: Builds, 1: Changelog, 2: Commits

    Dialog(
        onDismissRequest = { if (!isDownloading) onDismiss() },
        properties = DialogProperties(
            dismissOnBackPress = !isDownloading,
            dismissOnClickOutside = !isDownloading,
            usePlatformDefaultWidth = false,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .heightIn(max = 720.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(MochyUpdateColors.SheetBg)
                .border(0.75.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(28.dp)),
        ) {
            MochyVersionRing(
                text = "KRYPTON ${if (isUpToDate && currentShort.isNotBlank()) currentShort else targetShort}",
                scrollProgress = { (scrollState.value / 280f).coerceIn(0f, 1f) },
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
                            placeable.place(x = (-190).dp.roundToPx(), y = (-124).dp.roundToPx())
                        }
                    },
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(scrollState)
                    .padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                MochyUpdateBrandBadge(size = 76.dp, circular = false)

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Krypton Player",
                        fontFamily = JioHotstarFontFamily,
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        letterSpacing = (-0.3).sp,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = if (isUpToDate && currentShort.isNotBlank()) currentShort else targetShort,
                            fontFamily = JioHotstarFontFamily,
                            fontSize = 38.sp,
                            lineHeight = 42.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-1.6).sp,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        MochyUpdateTagPill(
                            label = if (isUpToDate) "LATEST" else "STABLE",
                            accentColor = MochyUpdateColors.StableGreen,
                        )
                    }
                    if (releaseDate.isNotBlank()) {
                        Text(
                            text = "Released $releaseDate",
                            fontFamily = JioHotstarFontFamily,
                            fontSize = 12.sp,
                            color = MochyUpdateColors.Muted,
                        )
                    }
                }

                MochyUpdateStatusCard(
                    eyebrow = when {
                        isUpToDate -> "Installed version"
                        isReadyToInstall -> "Ready to install"
                        isDownloading -> "Downloading update"
                        else -> "New update available"
                    },
                    bigValue = when {
                        isUpToDate -> "All good"
                        isDownloading -> "$downloadProgress%"
                        else -> targetShort
                    },
                    actionLabel = when {
                        isUpToDate || isDownloading -> null
                        isReadyToInstall -> "INSTALL"
                        else -> "UPDATE"
                    },
                    onAction = { if (isReadyToInstall) onInstall() else onDownload() },
                )

                // Monochrome 3-Tab Pill Switcher
                val tabs = remember { listOf("Builds", "Changelog", "Commits") }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(MochyUpdateColors.CardSurface)
                        .border(0.75.dp, MochyUpdateColors.Hairline, RoundedCornerShape(16.dp))
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    tabs.forEachIndexed { idx, title ->
                        val selected = selectedTab == idx
                        val bg by animateColorAsState(
                            targetValue = if (selected) MochyUpdateColors.ElevatedSurface else Color.Transparent,
                            animationSpec = spring(stiffness = 520f),
                            label = "updateDialogTabBg",
                        )
                        val fg by animateColorAsState(
                            targetValue = if (selected) Color.White else MochyUpdateColors.Muted,
                            animationSpec = spring(stiffness = 520f),
                            label = "updateDialogTabFg",
                        )
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(bg)
                                .clickable { selectedTab = idx }
                                .padding(vertical = 8.dp),
                        ) {
                            Text(
                                text = title,
                                fontFamily = JioHotstarFontFamily,
                                fontSize = 12.5.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = fg,
                                maxLines = 1,
                            )
                        }
                    }
                }

                when (selectedTab) {
                    0 -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "TO BE INSTALLED",
                            color = MochyUpdateColors.Muted,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.8.sp,
                        )
                        effectiveAssets.forEach { asset ->
                            val sizeLabel = if (asset.size > 0L) asset.size else effectiveSize
                            MochyUpdateTargetCard(
                                fileName = asset.name,
                                packageName = context.packageName,
                                fileSizeBytes = sizeLabel,
                                abiBadge = asset.abi,
                                isRecommended = asset.isRecommended,
                                onClick = if (!isDownloading && !isUpToDate) {
                                    {
                                        if (onDownloadAsset != null && asset.downloadUrl.isNotBlank()) {
                                            onDownloadAsset(asset)
                                        } else {
                                            onDownload()
                                        }
                                    }
                                } else {
                                    null
                                },
                            )
                        }
                    }

                    1 -> Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(MochyUpdateColors.CardSurface)
                            .border(0.75.dp, MochyUpdateColors.Hairline, RoundedCornerShape(20.dp))
                            .padding(16.dp),
                    ) {
                        Text(
                            text = "Changelog",
                            fontFamily = JioHotstarFontFamily,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        AppUpdateFormattedChangelog(changelog = changelog)
                    }

                    else -> Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(MochyUpdateColors.CardSurface)
                            .border(0.75.dp, MochyUpdateColors.Hairline, RoundedCornerShape(20.dp))
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (commits.isEmpty()) {
                            Text(
                                text = "No recent commits available for this release.",
                                fontFamily = JioHotstarFontFamily,
                                fontSize = 12.5.sp,
                                color = MochyUpdateColors.Muted,
                            )
                        } else {
                            commits.take(15).forEach { commit ->
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(Color.White.copy(alpha = 0.04f))
                                        .clickable {
                                            if (commit.commitUrl.isNotBlank()) {
                                                runCatching { uriHandler.openUri(commit.commitUrl) }
                                            }
                                        }
                                        .padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(
                                            text = commit.shortSha,
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White.copy(alpha = 0.85f),
                                        )
                                        Text(
                                            text = "· ${commit.authorName}",
                                            fontFamily = JioHotstarFontFamily,
                                            fontSize = 11.sp,
                                            color = MochyUpdateColors.Muted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Text(
                                        text = commit.message,
                                        fontFamily = JioHotstarFontFamily,
                                        fontSize = 12.5.sp,
                                        color = Color.White.copy(alpha = 0.90f),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (!isUpToDate) {
                        val dlSubtitle = if (isDownloading && totalBytes > 0L) {
                            "${formatApkSize(bytesDownloaded)} / ${formatApkSize(totalBytes)}"
                        } else {
                            null
                        }
                        MochyUpdatePillButton(
                            label = when {
                                isDownloading -> "Downloading… $downloadProgress%"
                                isReadyToInstall -> "Install Update"
                                else -> "Download & Install"
                            },
                            subtitle = dlSubtitle,
                            enabled = !isDownloading,
                            progress = if (isDownloading) downloadProgress / 100f else 0f,
                            highlightWhite = isReadyToInstall,
                            onClick = { if (isReadyToInstall) onInstall() else onDownload() },
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (onOpenReleaseUrl != null) {
                            MochyUpdatePillButton(
                                label = "Open on GitHub",
                                enabled = !isDownloading,
                                dimmed = isDownloading,
                                onClick = onOpenReleaseUrl,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        MochyUpdatePillButton(
                            label = "Done",
                            enabled = !isDownloading,
                            dimmed = isDownloading,
                            onClick = onDismiss,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

/** Public formatted changelog helper preserved for existing callers. */
@Composable
fun AppUpdateFormattedChangelog(
    changelog: String,
    modifier: Modifier = Modifier,
) {
    ChangelogMarkdown(
        markdown = changelog,
        modifier = modifier,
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
