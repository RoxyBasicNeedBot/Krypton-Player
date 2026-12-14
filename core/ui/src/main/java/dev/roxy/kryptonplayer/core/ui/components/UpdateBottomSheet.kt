package dev.roxy.kryptonplayer.core.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import coil3.request.ImageRequest
import coil3.request.crossfade
import dev.roxy.kryptonplayer.core.data.update.AppUpdateInfo
import dev.roxy.kryptonplayer.core.data.update.UpdateState
import java.util.Locale

/**
 * Custom Made Liquid-Glass Update Sheet.
 *
 * Built strictly without Material 3 ModalBottomSheet to deliver a pristine,
 * fluid, translucent glass appearance that only appears when an update is
 * actually active or available.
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
    val isDownloading = updateState is UpdateState.Downloading
    val isVerifying = updateState is UpdateState.Verifying
    val isReady = updateState is UpdateState.ReadyToInstall
    val isError = updateState is UpdateState.Error

    val downloadProgress = (updateState as? UpdateState.Downloading)?.progress ?: -1
    val bytesDownloaded = (updateState as? UpdateState.Downloading)?.bytesDownloaded ?: 0L
    val totalBytes = (updateState as? UpdateState.Downloading)?.totalBytes?.takeIf { it > 0L } ?: info.fileSize
    val downloadSpeed = (updateState as? UpdateState.Downloading)?.speedBytesPerSec ?: 0L

    Dialog(
        onDismissRequest = {
            if (!isDownloading && !isVerifying) {
                onDismiss()
            }
        },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = !isDownloading && !isVerifying,
            dismissOnClickOutside = !isDownloading && !isVerifying,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.70f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    enabled = !isDownloading && !isVerifying,
                    onClick = onDismiss,
                ),
            contentAlignment = Alignment.BottomCenter,
        ) {
            AnimatedVisibility(
                visible = true,
                enter = slideInVertically(
                    initialOffsetY = { it },
                    animationSpec = tween(durationMillis = 350, easing = FastOutSlowInEasing),
                ) + fadeIn(animationSpec = tween(300)),
                exit = slideOutVertically(
                    targetOffsetY = { it },
                    animationSpec = tween(durationMillis = 250),
                ) + fadeOut(),
            ) {
                // Liquid Glass Card Container
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {}, // Prevent dismissing when clicking inside card
                        )
                        .clip(RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp))
                        .background(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color(0xFF161A24).copy(alpha = 0.98f),
                                    Color(0xFF0E1017).copy(alpha = 0.99f),
                                ),
                            ),
                        )
                        .navigationBarsPadding()
                        .statusBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        // ── Top Glass Pill Drag Indicator ────────────────────────────
                        Box(
                            modifier = Modifier
                                .width(40.dp)
                                .height(4.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(Color.White.copy(alpha = 0.25f)),
                        )

                        Spacer(modifier = Modifier.height(18.dp))

                        // ── Header: Glowing Status Icon + Dismiss Button ─────────────
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            // Glowing status badge
                            Box(
                                modifier = Modifier
                                    .size(54.dp)
                                    .clip(CircleShape)
                                    .background(
                                        when {
                                            isReady -> Color(0xFF10B981).copy(alpha = 0.18f)
                                            isError -> Color(0xFFEF4444).copy(alpha = 0.18f)
                                            isVerifying -> Color(0xFF8B5CF6).copy(alpha = 0.18f)
                                            isDownloading -> Color(0xFF38BDF8).copy(alpha = 0.18f)
                                            else -> Color(0xFF0284C7).copy(alpha = 0.20f)
                                        },
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                when {
                                    isReady -> Icon(
                                        imageVector = Icons.Rounded.CheckCircle,
                                        contentDescription = null,
                                        tint = Color(0xFF10B981),
                                        modifier = Modifier.size(28.dp),
                                    )
                                    isError -> Icon(
                                        imageVector = Icons.Rounded.WarningAmber,
                                        contentDescription = null,
                                        tint = Color(0xFFEF4444),
                                        modifier = Modifier.size(28.dp),
                                    )
                                    isVerifying -> {
                                        val transition = rememberInfiniteTransition(label = "verify_rot")
                                        val rotation by transition.animateFloat(
                                            initialValue = 0f,
                                            targetValue = 360f,
                                            animationSpec = infiniteRepeatable(
                                                animation = tween(1200, easing = LinearEasing),
                                                repeatMode = RepeatMode.Restart,
                                            ),
                                            label = "rot",
                                        )
                                        Icon(
                                            imageVector = Icons.Rounded.Security,
                                            contentDescription = null,
                                            tint = Color(0xFFA78BFA),
                                            modifier = Modifier
                                                .size(28.dp)
                                                .rotate(rotation),
                                        )
                                    }
                                    isDownloading -> Icon(
                                        imageVector = Icons.Rounded.Download,
                                        contentDescription = null,
                                        tint = Color(0xFF38BDF8),
                                        modifier = Modifier.size(28.dp),
                                    )
                                    else -> Icon(
                                        imageVector = Icons.Rounded.Download,
                                        contentDescription = null,
                                        tint = Color(0xFF38BDF8),
                                        modifier = Modifier.size(28.dp),
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.width(14.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = when {
                                        isReady -> "Ready to Install"
                                        isError -> "Update Failed"
                                        isVerifying -> "Verifying Signature…"
                                        isDownloading -> "Downloading Update…"
                                        else -> "Update Available"
                                    },
                                    style = MaterialTheme.typography.titleLarge.copy(
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = (-0.3).sp,
                                    ),
                                    color = Color.White,
                                )

                                Spacer(modifier = Modifier.height(2.dp))

                                Text(
                                    text = when {
                                        isReady -> "Package verified and ready to install"
                                        isError -> (updateState as? UpdateState.Error)?.message ?: "An error occurred during update"
                                        isVerifying -> "Checking APK cryptographic integrity"
                                        isDownloading -> if (downloadSpeed > 0) formatSpeed(downloadSpeed) else "Transferring package"
                                        else -> "Krypton Player v${info.versionName}"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White.copy(alpha = 0.65f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }

                            if (!isDownloading && !isVerifying) {
                                IconButton(
                                    onClick = onDismiss,
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .background(Color.White.copy(alpha = 0.08f)),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Close",
                                        tint = Color.White.copy(alpha = 0.8f),
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        // ── Version Comparison & Metadata Pills ──────────────────────
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color.White.copy(alpha = 0.05f))
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (currentVersionName.isNotBlank()) {
                                    Text(
                                        text = "v$currentVersionName",
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.Medium,
                                        ),
                                        color = Color.White.copy(alpha = 0.50f),
                                    )
                                    Text(
                                        text = "  →  ",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = Color(0xFF38BDF8),
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(Color(0xFF38BDF8).copy(alpha = 0.22f))
                                        .padding(horizontal = 8.dp, vertical = 3.dp),
                                ) {
                                    Text(
                                        text = "v${info.versionName}",
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.Bold,
                                        ),
                                        color = Color(0xFF7DD3FC),
                                    )
                                }
                            }

                            if (info.fileSize > 0L) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(Color.White.copy(alpha = 0.08f))
                                        .padding(horizontal = 8.dp, vertical = 3.dp),
                                ) {
                                    Text(
                                        text = formatSize(info.fileSize),
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFamily = FontFamily.Monospace,
                                        ),
                                        color = Color.White.copy(alpha = 0.75f),
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        // ── Changelog / Release Notes Box ────────────────────────────
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 210.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .background(Color.Black.copy(alpha = 0.35f))
                                .padding(14.dp),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .verticalScroll(rememberScrollState()),
                            ) {
                                Text(
                                    text = "RELEASE NOTES",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 1.sp,
                                    ),
                                    color = Color(0xFF38BDF8),
                                    modifier = Modifier.padding(bottom = 8.dp),
                                )

                                if (info.changelog.isNotBlank()) {
                                    CleanMarkdownText(
                                        markdown = info.changelog,
                                        accentColor = Color(0xFF38BDF8),
                                    )
                                } else {
                                    Text(
                                        text = "No release notes provided for this release.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color.White.copy(alpha = 0.50f),
                                    )
                                }
                            }
                        }

                        // ── Download Progress Bar (When Downloading) ─────────────────
                        if (isDownloading) {
                            Spacer(modifier = Modifier.height(16.dp))
                            Column(modifier = Modifier.fillMaxWidth()) {
                                if (downloadProgress in 0..100) {
                                    LinearProgressIndicator(
                                        progress = { downloadProgress / 100f },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(8.dp)
                                            .clip(CircleShape),
                                        color = Color(0xFF38BDF8),
                                        trackColor = Color.White.copy(alpha = 0.10f),
                                        strokeCap = StrokeCap.Round,
                                    )
                                } else {
                                    LinearProgressIndicator(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(8.dp)
                                            .clip(CircleShape),
                                        color = Color(0xFF38BDF8),
                                        trackColor = Color.White.copy(alpha = 0.10f),
                                        strokeCap = StrokeCap.Round,
                                    )
                                }

                                Spacer(modifier = Modifier.height(6.dp))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    val dlMb = formatSize(bytesDownloaded)
                                    val totalMb = if (totalBytes > 0L) formatSize(totalBytes) else "..."
                                    Text(
                                        text = "$dlMb / $totalMb • ${if (downloadProgress >= 0) "$downloadProgress%" else "Downloading"}",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFamily = FontFamily.Monospace,
                                        ),
                                        color = Color.White.copy(alpha = 0.70f),
                                    )
                                    if (downloadSpeed > 0) {
                                        Text(
                                            text = formatSpeed(downloadSpeed),
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontFamily = FontFamily.Monospace,
                                                fontWeight = FontWeight.SemiBold,
                                            ),
                                            color = Color(0xFF38BDF8),
                                        )
                                    }
                                }
                            }
                        }

                        // ── Verifying Indicator ──────────────────────────────────────
                        if (isVerifying) {
                            Spacer(modifier = Modifier.height(16.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color(0xFF8B5CF6).copy(alpha = 0.12f))
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = Color(0xFFA78BFA),
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = "Checking cryptographic package signatures...",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color(0xFFDDD6FE),
                                )
                            }
                        }

                        // ── Error Message Banner ─────────────────────────────────────
                        if (isError) {
                            Spacer(modifier = Modifier.height(14.dp))
                            val errMsg = (updateState as? UpdateState.Error)?.message
                                ?: "Failed to complete update."
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color(0xFFEF4444).copy(alpha = 0.15f))
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.WarningAmber,
                                    contentDescription = null,
                                    tint = Color(0xFFF87171),
                                    modifier = Modifier.size(20.dp),
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = errMsg,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFFFECACA),
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(20.dp))

                        // ── Action Buttons ───────────────────────────────────────────
                        when {
                            isDownloading -> {
                                Button(
                                    onClick = { onCancelDownload?.invoke() ?: onDismiss() },
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = Color.White.copy(alpha = 0.12f),
                                        contentColor = Color.White,
                                    ),
                                    shape = RoundedCornerShape(16.dp),
                                    contentPadding = PaddingValues(vertical = 14.dp),
                                ) {
                                    Text("Cancel Download", fontWeight = FontWeight.SemiBold)
                                }
                            }
                            isVerifying -> {
                                Button(
                                    onClick = {},
                                    enabled = false,
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(16.dp),
                                    contentPadding = PaddingValues(vertical = 14.dp),
                                ) {
                                    Text("Verifying...", fontWeight = FontWeight.SemiBold)
                                }
                            }
                            isReady -> {
                                Button(
                                    onClick = onInstall,
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = Color(0xFF10B981),
                                        contentColor = Color.White,
                                    ),
                                    shape = RoundedCornerShape(16.dp),
                                    contentPadding = PaddingValues(vertical = 14.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.CheckCircle,
                                        contentDescription = null,
                                        modifier = Modifier.size(20.dp),
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Install Update Now", fontWeight = FontWeight.Bold)
                                }
                            }
                            isError -> {
                                val canRetry = (updateState as? UpdateState.Error)?.canRetry ?: true
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    if (canRetry) {
                                        Button(
                                            onClick = onDownload,
                                            modifier = Modifier.weight(1f),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = Color(0xFF0284C7),
                                                contentColor = Color.White,
                                            ),
                                            shape = RoundedCornerShape(14.dp),
                                            contentPadding = PaddingValues(vertical = 12.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Refresh,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp),
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Retry", fontWeight = FontWeight.Bold)
                                        }
                                    }
                                    OutlinedButton(
                                        onClick = onDismiss,
                                        modifier = Modifier.weight(1f),
                                        shape = RoundedCornerShape(14.dp),
                                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.20f)),
                                        contentPadding = PaddingValues(vertical = 12.dp),
                                    ) {
                                        Text("Dismiss", color = Color.White.copy(alpha = 0.85f))
                                    }
                                }
                            }
                            else -> {
                                // Default Available State
                                Button(
                                    onClick = onDownload,
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = Color(0xFF0284C7),
                                        contentColor = Color.White,
                                    ),
                                    shape = RoundedCornerShape(16.dp),
                                    contentPadding = PaddingValues(vertical = 14.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Download,
                                        contentDescription = null,
                                        modifier = Modifier.size(20.dp),
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Update Now (v${info.versionName})", fontWeight = FontWeight.Bold)
                                }

                                Spacer(modifier = Modifier.height(10.dp))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    if (onSkipVersion != null && info.tagName.isNotBlank()) {
                                        TextButton(
                                            onClick = onSkipVersion,
                                            contentPadding = PaddingValues(horizontal = 8.dp),
                                        ) {
                                            Text(
                                                text = "Skip this version",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = Color.White.copy(alpha = 0.45f),
                                            )
                                        }
                                    } else {
                                        Spacer(modifier = Modifier.width(1.dp))
                                    }

                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (onOpenReleaseUrl != null && info.releaseUrl.isNotBlank()) {
                                            TextButton(
                                                onClick = onOpenReleaseUrl,
                                                contentPadding = PaddingValues(horizontal = 8.dp),
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.OpenInBrowser,
                                                    contentDescription = null,
                                                    tint = Color(0xFF38BDF8),
                                                    modifier = Modifier.size(16.dp),
                                                )
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text(
                                                    text = "Release Page",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = Color(0xFF38BDF8),
                                                )
                                            }
                                        }

                                        TextButton(
                                            onClick = onDismiss,
                                            contentPadding = PaddingValues(horizontal = 12.dp),
                                        ) {
                                            Text(
                                                text = "Later",
                                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                                                color = Color.White.copy(alpha = 0.70f),
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(6.dp))
                    }
                }
            }
        }
    }
}

private sealed interface CleanMdBlock {
    data class Heading(val level: Int, val text: String) : CleanMdBlock
    data class Paragraph(val text: String) : CleanMdBlock
    data class Bullet(val marker: String, val text: String) : CleanMdBlock
    data class Quote(val text: String) : CleanMdBlock
    data class Code(val text: String) : CleanMdBlock
    data class Image(val url: String, val alt: String) : CleanMdBlock
    data object Rule : CleanMdBlock
}

private val LinkedMdImageRegex = Regex(
    """\[!\[([^\]]*)]\(\s*<?([^)\s>]+)>?(?:\s+"([^"]*)")?\s*\)]\(\s*<?([^)\s>]+)>?(?:\s+"[^"]*")?\s*\)""",
)
private val MdImageRegex = Regex(
    """!\[([^\]]*)]\(\s*<?([^)\s>]+)>?(?:\s+"([^"]*)")?\s*\)""",
)
private val HtmlAnchorRegex = Regex(
    """<a\b[^>]*?\bhref\s*=\s*["']([^"']+)["'][^>]*>(.*?)</a>""",
    setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
)
private val HtmlImgRegex = Regex(
    """<img\b[^>]*>""",
    RegexOption.IGNORE_CASE,
)
private val HtmlSrcRegex = Regex(
    """\bsrc\s*=\s*(?:["']([^"']+)["']|([^\s>"']+))""",
    RegexOption.IGNORE_CASE,
)
private val HtmlAltRegex = Regex(
    """\balt\s*=\s*["']([^"']*)["']""",
    RegexOption.IGNORE_CASE,
)
private val HtmlCommentRegex = Regex("""<!--[\s\S]*?-->""")
private val HtmlTagRegex = Regex("""</?[a-zA-Z][^>]*>""")
private val BulletRegex = Regex("""^\s*[-*•]\s+(.*)$""")
private val NumberedRegex = Regex("""^\s*(\d+[.)])\s+(.*)$""")
private val RuleRegex = Regex("""^\s*([-*_])(\s*\1){2,}\s*$""")
private val FenceRegex = Regex("""^\s*(```|~~~)""")
private val InlineTokenRegex = Regex(
    """(\*\*|__)(.+?)\1""" +
        """|~~(.+?)~~""" +
        """|`([^`]+)`""" +
        """|\[([^\]]+)]\(\s*<?([^)\s>]+)>?(?:\s+"[^"]*")?\s*\)""" +
        """|(?<![\w*])\*(?![\s*])(.+?)(?<![\s*])\*(?![\w*])""" +
        """|(?<![\w_])_(?![\s_])(.+?)(?<![\s_])_(?![\w_])""" +
        """|(https?://[^\s<>()]+[^\s<>().,;:!?'"])""",
)

/**
 * Shared clean Markdown renderer for changelogs and GitHub release notes.
 * Handles headings (#, ##, ###), bullets, numbered lists, quotes, fenced code,
 * horizontal rules, inline formatting/links, and GitHub release images (`![alt](url)` and `<img src="url">`).
 */
@Composable
fun CleanMarkdownText(
    markdown: String,
    modifier: Modifier = Modifier,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    onImageClick: ((String) -> Unit)? = null,
) {
    val uriHandler = LocalUriHandler.current
    val blocks = remember(markdown) { parseCleanMarkdownBlocks(markdown) }
    var internalPreviewUrl by remember { mutableStateOf<String?>(null) }

    val handleImageTap: (String) -> Unit = { url ->
        if (onImageClick != null) {
            onImageClick(url)
        } else {
            internalPreviewUrl = url
        }
    }

    val effectiveAccent = remember(accentColor) {
        if (accentColor.luminance() < 0.35f) lerp(accentColor, Color.White, 0.45f) else accentColor
    }
    val h3Color = remember(effectiveAccent) { lerp(effectiveAccent, Color.White, 0.35f) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        for (block in blocks) {
            when (block) {
                is CleanMdBlock.Heading -> {
                    when (block.level) {
                        1 -> Text(
                            text = parseInlineMarkdown(block.text, effectiveAccent, uriHandler),
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = Color.White,
                            modifier = Modifier.padding(top = 8.dp, bottom = 2.dp),
                        )

                        2 -> Text(
                            text = parseInlineMarkdown(block.text, effectiveAccent, uriHandler),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = Color.White,
                            modifier = Modifier.padding(top = 6.dp, bottom = 2.dp),
                        )

                        else -> Text(
                            text = parseInlineMarkdown(block.text, effectiveAccent, uriHandler),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = h3Color,
                            modifier = Modifier.padding(top = 4.dp, bottom = 2.dp),
                        )
                    }
                }

                is CleanMdBlock.Bullet -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Text(
                            text = block.marker,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                            color = effectiveAccent,
                            modifier = Modifier.padding(end = 8.dp),
                        )
                        Text(
                            text = parseInlineMarkdown(block.text, effectiveAccent, uriHandler),
                            style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 20.sp),
                            color = Color.White.copy(alpha = 0.88f),
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    }
                }

                is CleanMdBlock.Quote -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .heightIn(min = 18.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(effectiveAccent.copy(alpha = 0.85f)),
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = parseInlineMarkdown(block.text, effectiveAccent, uriHandler),
                            style = MaterialTheme.typography.bodyMedium.copy(
                                lineHeight = 20.sp,
                                fontStyle = FontStyle.Italic,
                            ),
                            color = Color.White.copy(alpha = 0.82f),
                        )
                    }
                }

                is CleanMdBlock.Code -> {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 3.dp),
                        shape = RoundedCornerShape(10.dp),
                        color = Color.White.copy(alpha = 0.06f),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.10f)),
                    ) {
                        Text(
                            text = block.text,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = FontFamily.Monospace,
                                lineHeight = 18.sp,
                            ),
                            color = Color.White.copy(alpha = 0.90f),
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                }

                is CleanMdBlock.Image -> {
                    MarkdownReleaseImageBanner(
                        imageUrl = block.url,
                        alt = block.alt,
                        onClick = { handleImageTap(block.url) },
                    )
                }

                CleanMdBlock.Rule -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .height(1.dp)
                            .background(Color.White.copy(alpha = 0.12f)),
                    )
                }

                is CleanMdBlock.Paragraph -> {
                    Text(
                        text = parseInlineMarkdown(block.text, effectiveAccent, uriHandler),
                        style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 20.sp),
                        color = Color.White.copy(alpha = 0.82f),
                    )
                }
            }
        }
    }

    internalPreviewUrl?.let { previewUrl ->
        FullscreenReleaseImageDialog(
            imageUrl = previewUrl,
            onDismiss = { internalPreviewUrl = null },
        )
    }
}

@Composable
private fun MarkdownReleaseImageBanner(
    imageUrl: String,
    alt: String,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    var painterState by remember(imageUrl) {
        mutableStateOf<AsyncImagePainter.State>(AsyncImagePainter.State.Empty)
    }
    val isLoading = painterState is AsyncImagePainter.State.Empty ||
        painterState is AsyncImagePainter.State.Loading
    val isError = painterState is AsyncImagePainter.State.Error
    val descriptiveAlt = remember(alt) { descriptiveAltOrNull(alt) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = if (isLoading) 140.dp else 48.dp, max = 240.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Color.White.copy(alpha = 0.05f))
                .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(14.dp))
                .clickable(enabled = !isError, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            if (!isError) {
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(imageUrl)
                        .crossfade(true)
                        .build(),
                    contentDescription = descriptiveAlt ?: "Release image",
                    contentScale = ContentScale.Crop,
                    onState = { painterState = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = if (isLoading) 140.dp else 0.dp, max = 240.dp),
                )
            }

            if (isLoading) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp)
                        .shimmer(
                            shimmerColor = Color.White.copy(alpha = 0.18f),
                            backgroundColor = Color.White.copy(alpha = 0.05f),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = Color.White.copy(alpha = 0.75f),
                    )
                }
            } else if (isError) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.BrokenImage,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.50f),
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = descriptiveAlt ?: "Image unavailable",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White.copy(alpha = 0.55f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.52f))
                        .padding(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ZoomIn,
                        contentDescription = "Enlarge image",
                        tint = Color.White,
                        modifier = Modifier.size(15.dp),
                    )
                }
            }
        }

        if (descriptiveAlt != null && !isError) {
            Text(
                text = descriptiveAlt,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.60f),
                modifier = Modifier.padding(top = 4.dp, start = 2.dp),
            )
        }
    }
}

private fun parseCleanMarkdownBlocks(markdown: String): List<CleanMdBlock> {
    if (markdown.isBlank()) return emptyList()

    val normalized = preprocessMarkdownOutsideCodeFences(
        markdown.replace("\r\n", "\n").replace('\r', '\n'),
    )
    val lines = normalized.lines()
    val blocks = mutableListOf<CleanMdBlock>()
    var i = 0

    while (i < lines.size) {
        val raw = lines[i]
        if (FenceRegex.containsMatchIn(raw)) {
            val code = StringBuilder()
            i++
            while (i < lines.size && !FenceRegex.containsMatchIn(lines[i])) {
                if (code.isNotEmpty()) code.append('\n')
                code.append(lines[i])
                i++
            }
            if (code.isNotEmpty()) {
                blocks += CleanMdBlock.Code(code.toString())
            }
            i++
            continue
        }

        val (strippedText, extractedImages) = extractImagesFromLine(raw)
        val trimmed = strippedText
            .replace(Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE), " ")
            .replace(HtmlTagRegex, "")
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .trim()

        if (trimmed.isNotBlank()) {
            when {
                RuleRegex.matches(trimmed) -> blocks += CleanMdBlock.Rule
                trimmed.startsWith("#### ") -> blocks += CleanMdBlock.Heading(3, trimmed.removePrefix("#### ").trim())
                trimmed.startsWith("### ") -> blocks += CleanMdBlock.Heading(3, trimmed.removePrefix("### ").trim())
                trimmed.startsWith("## ") -> blocks += CleanMdBlock.Heading(2, trimmed.removePrefix("## ").trim())
                trimmed.startsWith("# ") -> blocks += CleanMdBlock.Heading(1, trimmed.removePrefix("# ").trim())
                BulletRegex.matches(trimmed) -> {
                    val content = BulletRegex.find(trimmed)!!.groupValues[1].trim()
                    if (content.isNotEmpty()) blocks += CleanMdBlock.Bullet("•", content)
                }
                NumberedRegex.matches(trimmed) -> {
                    val match = NumberedRegex.find(trimmed)!!
                    val content = match.groupValues[2].trim()
                    if (content.isNotEmpty()) blocks += CleanMdBlock.Bullet(match.groupValues[1], content)
                }
                trimmed.startsWith(">") -> {
                    val quote = trimmed.removePrefix(">").trim()
                    if (quote.isNotEmpty()) blocks += CleanMdBlock.Quote(quote)
                }
                else -> blocks += CleanMdBlock.Paragraph(trimmed)
            }
        }

        for (img in extractedImages) {
            if (!isBadgeImageUrl(img.url) && isValidHttpImageUrl(img.url)) {
                blocks += img
            }
        }
        i++
    }
    return blocks
}

private fun preprocessMarkdownOutsideCodeFences(markdown: String): String {
    val lines = markdown.lines()
    val result = StringBuilder()
    var inFence = false
    var i = 0

    while (i < lines.size) {
        val line = lines[i]
        if (FenceRegex.containsMatchIn(line)) {
            inFence = !inFence
            result.append(line).append('\n')
            i++
            continue
        }
        if (inFence) {
            result.append(line).append('\n')
            i++
            continue
        }

        val chunk = StringBuilder(line)
        var lookahead = 0
        while ((hasUnclosedTag(chunk.toString(), "<img") || hasUnclosedComment(chunk.toString())) &&
            i + 1 < lines.size &&
            lookahead < 20
        ) {
            i++
            lookahead++
            chunk.append(' ').append(lines[i].trim())
        }

        val cleanedChunk = chunk.toString()
            .replace(HtmlCommentRegex, " ")
            .replace(HtmlImgRegex) { match ->
                match.value.replace(Regex("""\s+"""), " ")
            }
            .replace(HtmlAnchorRegex) { match ->
                val href = match.groupValues[1].trim()
                val inner = match.groupValues[2].trim()
                if (HtmlImgRegex.containsMatchIn(inner)) {
                    inner
                } else if (inner.isNotBlank() && isValidHttpLinkUrl(href)) {
                    "[$inner]($href)"
                } else {
                    inner
                }
            }

        result.append(cleanedChunk).append('\n')
        i++
    }
    return result.toString()
}

private fun hasUnclosedTag(text: String, tagPrefix: String): Boolean {
    val idx = text.lastIndexOf(tagPrefix, ignoreCase = true)
    if (idx == -1) return false
    return text.indexOf('>', startIndex = idx) == -1
}

private fun hasUnclosedComment(text: String): Boolean {
    val idx = text.lastIndexOf("<!--")
    if (idx == -1) return false
    return text.indexOf("-->", startIndex = idx + 4) == -1
}

private fun extractImagesFromLine(line: String): Pair<String, List<CleanMdBlock.Image>> {
    val images = mutableListOf<Pair<Int, CleanMdBlock.Image>>()

    var working = LinkedMdImageRegex.replace(line) { match ->
        val alt = match.groupValues[1].ifBlank { match.groupValues[3] }.trim()
        val imgUrl = match.groupValues[2].trim()
        if (imgUrl.isNotEmpty()) {
            images += match.range.first to CleanMdBlock.Image(url = imgUrl, alt = alt)
        }
        " "
    }

    MdImageRegex.findAll(working).forEach { match ->
        val alt = match.groupValues[1].ifBlank { match.groupValues[3] }.trim()
        val imgUrl = match.groupValues[2].trim()
        if (imgUrl.isNotEmpty()) {
            images += match.range.first to CleanMdBlock.Image(url = imgUrl, alt = alt)
        }
    }
    working = working.replace(MdImageRegex, " ")

    HtmlImgRegex.findAll(working).forEach { match ->
        val srcMatch = HtmlSrcRegex.find(match.value)
        val url = (srcMatch?.groupValues?.get(1)?.ifBlank { srcMatch.groupValues[2] }).orEmpty().trim()
        val alt = HtmlAltRegex.find(match.value)?.groupValues?.get(1).orEmpty().trim()
        if (url.isNotEmpty()) {
            images += match.range.first to CleanMdBlock.Image(url = url, alt = alt)
        }
    }
    working = working.replace(HtmlImgRegex, " ")

    return working to images.sortedBy { it.first }.map { it.second }
}

private fun isBadgeImageUrl(url: String): Boolean {
    val lower = url.lowercase(Locale.US)
    return lower.contains("shields.io") ||
        lower.contains("badgen.net") ||
        lower.contains("badge.fury.io") ||
        lower.contains("codecov.io") ||
        lower.contains("sonarcloud.io") ||
        lower.contains("visitor-badge") ||
        (lower.contains("github.com") && lower.contains("/badge.svg"))
}

private fun isValidHttpImageUrl(url: String): Boolean {
    val lower = url.trim().lowercase(Locale.US)
    return lower.startsWith("https://") || lower.startsWith("http://")
}

private fun isValidHttpLinkUrl(url: String): Boolean {
    val lower = url.trim().lowercase(Locale.US)
    return lower.startsWith("https://") || lower.startsWith("http://") || lower.startsWith("mailto:")
}

private fun descriptiveAltOrNull(alt: String): String? {
    val cleaned = alt.trim()
    if (cleaned.isBlank()) return null
    val lower = cleaned.lowercase(Locale.US)
    if (lower in setOf("image", "img", "screenshot", "photo", "picture", "unnamed", "preview")) {
        return null
    }
    if (lower.endsWith(".png") || lower.endsWith(".jpg") || lower.endsWith(".jpeg") ||
        lower.endsWith(".webp") || lower.endsWith(".gif")
    ) {
        return null
    }
    return cleaned
}

/**
 * Parses bold, italic, strikethrough, inline code, markdown links, and bare URLs into an [AnnotatedString].
 */
private fun parseInlineMarkdown(
    text: String,
    accentColor: Color,
    uriHandler: UriHandler,
): AnnotatedString {
    return buildAnnotatedString {
        appendInlineMarkdown(text = text, accentColor = accentColor, uriHandler = uriHandler)
    }
}

private fun AnnotatedString.Builder.appendInlineMarkdown(
    text: String,
    accentColor: Color,
    uriHandler: UriHandler,
) {
    val linkStyle = TextLinkStyles(
        style = SpanStyle(
            color = accentColor,
            textDecoration = TextDecoration.Underline,
            fontWeight = FontWeight.Medium,
        ),
    )
    var cursor = 0
    while (cursor < text.length) {
        val match = InlineTokenRegex.find(text, cursor)
        if (match == null) {
            append(text.substring(cursor))
            return
        }
        append(text.substring(cursor, match.range.first))
        val g = match.groupValues
        when {
            g[2].isNotEmpty() -> {
                withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = Color.White)) {
                    appendInlineMarkdown(g[2], accentColor, uriHandler)
                }
            }

            g[3].isNotEmpty() -> {
                withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) {
                    appendInlineMarkdown(g[3], accentColor, uriHandler)
                }
            }

            g[4].isNotEmpty() -> {
                withStyle(
                    SpanStyle(
                        fontFamily = FontFamily.Monospace,
                        color = accentColor,
                        background = Color.White.copy(alpha = 0.08f),
                    ),
                ) {
                    append(" ${g[4]} ")
                }
            }

            g[5].isNotEmpty() -> {
                val url = g[6].trim()
                if (isValidHttpLinkUrl(url)) {
                    withLink(
                        LinkAnnotation.Url(
                            url = url,
                            styles = linkStyle,
                            linkInteractionListener = { runCatching { uriHandler.openUri(url) } },
                        ),
                    ) {
                        appendInlineMarkdown(g[5], accentColor, uriHandler)
                    }
                } else {
                    appendInlineMarkdown(g[5], accentColor, uriHandler)
                }
            }

            g[7].isNotEmpty() -> {
                withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                    appendInlineMarkdown(g[7], accentColor, uriHandler)
                }
            }

            g[8].isNotEmpty() -> {
                withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                    appendInlineMarkdown(g[8], accentColor, uriHandler)
                }
            }

            g[9].isNotEmpty() -> {
                val url = g[9].trim()
                withLink(
                    LinkAnnotation.Url(
                        url = url,
                        styles = linkStyle,
                        linkInteractionListener = { runCatching { uriHandler.openUri(url) } },
                    ),
                ) {
                    append(url)
                }
            }
        }
        cursor = match.range.last + 1
    }
}

private fun formatSize(bytes: Long): String {
    if (bytes <= 0L) return "0 MB"
    val mb = bytes / (1024.0 * 1024.0)
    val gb = mb / 1024.0
    return when {
        gb >= 1.0 -> String.format(Locale.US, "%.1f GB", gb)
        mb >= 1.0 -> String.format(Locale.US, "%.1f MB", mb)
        else -> String.format(Locale.US, "%.0f KB", bytes / 1024.0)
    }
}

private fun formatSpeed(bytesPerSec: Long): String {
    if (bytesPerSec <= 0L) return ""
    val kb = bytesPerSec / 1024.0
    val mb = kb / 1024.0
    return if (mb >= 1.0) {
        String.format(Locale.US, "%.1f MB/s", mb)
    } else {
        String.format(Locale.US, "%.0f KB/s", kb)
    }
}
