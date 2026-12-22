package dev.roxy.kryptonplayer.core.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import dev.roxy.kryptonplayer.core.data.update.AppUpdateInfo
import dev.roxy.kryptonplayer.core.data.update.UpdateState
import dev.roxy.kryptonplayer.core.ui.theme.JioHotstarFontFamily

/**
 * Monochrome obsidian update sheet matching Mochy Music v10.4.0's
 * `UpdatePromptSheet` + `VersionRing` + pill-filling download button.
 */
@Composable
fun UpdateBottomSheet(
    info: AppUpdateInfo,
    updateState: UpdateState,
    currentVersionName: String,
    onDownload: () -> Unit,
    onInstall: () -> Unit,
    onDismiss: () -> Unit,
    onSkipVersion: (() -> Unit)? = null,
    onCancelDownload: (() -> Unit)? = null,
    onOpenReleaseUrl: (() -> Unit)? = null,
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

    val targetShort = remember(info.versionName) { shortUpdateVersion(info.versionName) }
    val currentShort = remember(currentVersionName) { shortUpdateVersion(currentVersionName) }
    val detectedAbi = remember { detectDeviceAbi() }
    var previewImageUrl by remember { mutableStateOf<String?>(null) }

    Dialog(
        onDismissRequest = {
            if (!isBusy) onDismiss()
        },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = !isBusy,
            dismissOnClickOutside = !isBusy,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.72f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    enabled = !isBusy,
                    onClick = onDismiss,
                ),
            contentAlignment = Alignment.BottomCenter,
        ) {
            AnimatedVisibility(
                visible = true,
                enter = slideInVertically(
                    initialOffsetY = { it },
                    animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
                ) + fadeIn(tween(260)),
                exit = slideOutVertically(
                    targetOffsetY = { it },
                    animationSpec = tween(durationMillis = 220),
                ) + fadeOut(),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(top = 36.dp)
                        .clip(RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp))
                        .background(MochyUpdateColors.SheetBg)
                        .border(
                            width = 0.75.dp,
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = 0.14f),
                                    Color.White.copy(alpha = 0.04f),
                                ),
                            ),
                            shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
                        )
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {},
                        ),
                ) {
                    // Spinning version ring tucked into the top-right corner, zooming & blurring on scroll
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
                                    placeable.place(x = (-190).dp.roundToPx(), y = (-122).dp.roundToPx())
                                }
                            },
                    )

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .verticalScroll(scrollState)
                            .padding(horizontal = 24.dp)
                            .padding(top = 10.dp, bottom = 24.dp)
                            .animateContentSize(),
                    ) {
                        // Pill drag handle
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterHorizontally)
                                .width(38.dp)
                                .height(4.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.28f)),
                        )

                        Spacer(modifier = Modifier.height(18.dp))

                        MochyUpdateBrandBadge(size = 86.dp, circular = true)

                        Spacer(modifier = Modifier.height(16.dp))

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = "Update available",
                                fontFamily = JioHotstarFontFamily,
                                color = Color.White,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = (-0.3).sp,
                            )
                            MochyUpdateTagPill(
                                label = if (isReady) "READY" else "STABLE",
                                accentColor = MochyUpdateColors.StableGreen,
                            )
                        }

                        Spacer(modifier = Modifier.height(2.dp))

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
                                    text = "from $currentShort",
                                    fontFamily = JioHotstarFontFamily,
                                    color = MochyUpdateColors.Muted,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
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
                                modifier = Modifier.padding(top = 2.dp),
                            )
                        }

                        Spacer(modifier = Modifier.height(18.dp))

                        // Changelog Card
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(20.dp))
                                .background(MochyUpdateColors.CardSurface)
                                .border(0.75.dp, MochyUpdateColors.Hairline, RoundedCornerShape(20.dp))
                                .padding(16.dp),
                        ) {
                            Text(
                                text = "What's changed",
                                fontFamily = JioHotstarFontFamily,
                                color = Color.White,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = (-0.4).sp,
                            )
                            Spacer(modifier = Modifier.height(8.dp))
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

                            if (info.imageUrls.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(12.dp))
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    info.imageUrls.take(3).forEach { url ->
                                        AsyncImage(
                                            model = ImageRequest.Builder(context)
                                                .data(url)
                                                .crossfade(true)
                                                .build(),
                                            contentDescription = "Release preview",
                                            contentScale = ContentScale.FillWidth,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(max = 200.dp)
                                                .clip(RoundedCornerShape(12.dp))
                                                .clickable { previewImageUrl = url },
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(18.dp))

                        Text(
                            text = "TO BE INSTALLED",
                            color = MochyUpdateColors.Muted,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.8.sp,
                        )
                        Spacer(modifier = Modifier.height(8.dp))

                        MochyUpdateTargetCard(
                            fileName = info.fileName,
                            packageName = context.packageName,
                            fileSizeBytes = totalBytes,
                            abiBadge = detectedAbi,
                            isRecommended = true,
                        )

                        if (isError) {
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = (updateState as UpdateState.Error).message,
                                fontFamily = JioHotstarFontFamily,
                                color = MochyUpdateColors.ErrorRed,
                                fontSize = 12.5.sp,
                            )
                        }

                        Spacer(modifier = Modifier.height(22.dp))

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
                            trailingCancel = if (isDownloading && onCancelDownload != null) onCancelDownload else null,
                            onClick = {
                                if (isReady) onInstall() else onDownload()
                            },
                        )

                        if (onOpenReleaseUrl != null) {
                            Spacer(modifier = Modifier.height(10.dp))
                            MochyUpdatePillButton(
                                label = "Open on GitHub",
                                enabled = !isBusy,
                                dimmed = isBusy,
                                onClick = onOpenReleaseUrl,
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        MochyUpdatePillButton(
                            label = if (onSkipVersion != null && !isReady) "Skip this version" else "Later",
                            enabled = !isBusy,
                            dimmed = isBusy,
                            onClick = {
                                if (onSkipVersion != null && !isReady) onSkipVersion() else onDismiss()
                            },
                        )
                    }
                }
            }
        }
    }

    previewImageUrl?.let { imgUrl ->
        Dialog(
            onDismissRequest = { previewImageUrl = null },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.94f))
                    .clickable { previewImageUrl = null }
                    .padding(16.dp),
                contentAlignment = Alignment.Center,
            ) {
                AsyncImage(
                    model = ImageRequest.Builder(context).data(imgUrl).crossfade(true).build(),
                    contentDescription = "Preview",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp)),
                )
            }
        }
    }
}

/** Public markdown helper preserved for existing callers; delegates to [ChangelogMarkdown]. */
@Composable
fun CleanMarkdownText(
    markdown: String,
    modifier: Modifier = Modifier,
    accentColor: Color = Color.White,
    textColor: Color = MochyUpdateColors.SoftText,
    onImageClick: ((String) -> Unit)? = null,
) {
    ChangelogMarkdown(
        markdown = markdown,
        modifier = modifier,
        color = textColor,
        strongColor = Color.White,
        linkColor = accentColor,
        codeBackground = Color.White.copy(alpha = 0.08f),
        codeTextColor = Color.White.copy(alpha = 0.92f),
        fontSize = 12.5.sp,
        lineHeight = 18.sp,
        emptyText = "No changelog provided for this release.",
        onImageClick = onImageClick,
    )
}
