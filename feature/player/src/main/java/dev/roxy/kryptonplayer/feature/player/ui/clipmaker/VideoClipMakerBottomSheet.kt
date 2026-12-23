@file:kotlin.OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
)

package dev.roxy.kryptonplayer.feature.player.ui.clipmaker

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import dev.roxy.kryptonplayer.core.data.media.VideoTrimmer
import dev.roxy.kryptonplayer.core.ui.R
import dev.roxy.kryptonplayer.core.ui.designsystem.NextIcons
import dev.roxy.kryptonplayer.core.ui.theme.JioHotstarFontFamily
import dev.roxy.kryptonplayer.feature.player.ui.FamPlayerMonochrome
import java.io.File
import java.util.Locale
import kotlinx.coroutines.launch

private data class ClipDurationOption(
    val seconds: Int,
    val title: String,
    val caption: String,
)

private val CLIP_DURATION_OPTIONS = listOf(
    ClipDurationOption(5, "5s", "Quick"),
    ClipDurationOption(10, "10s", "Status"),
    ClipDurationOption(15, "15s", "Reel"),
    ClipDurationOption(30, "30s", "Story"),
)

@Composable
fun VideoClipMakerBottomSheet(
    sourceUri: Uri,
    currentPositionMs: Long,
    durationMs: Long,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    var selectedDurationSeconds by remember { mutableIntStateOf(10) }
    var isExporting by remember { mutableStateOf(false) }
    var exportedFile by remember { mutableStateOf<File?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val requestedMs = selectedDurationSeconds * 1000L
    val safePositionMs = currentPositionMs.coerceAtLeast(0L)
    val rawStartMs = (safePositionMs - (requestedMs / 2L)).coerceAtLeast(0L)
    val startMs = if (durationMs > 0L) {
        rawStartMs.coerceAtMost((durationMs - requestedMs).coerceAtLeast(0L))
    } else {
        rawStartMs
    }
    val endMs = if (durationMs > 0L) {
        (startMs + requestedMs).coerceAtMost(durationMs)
    } else {
        startMs + requestedMs
    }
    val actualDurationSec = ((endMs - startMs).coerceAtLeast(0L) / 1000L)
    val canExport = endMs > startMs

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = FamPlayerMonochrome.Surface1.copy(alpha = 0.96f),
        scrimColor = Color.Black.copy(alpha = 0.35f),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 10.dp, bottom = 6.dp)
                    .size(width = 38.dp, height = 4.dp)
                    .clip(CircleShape)
                    .background(FamPlayerMonochrome.Handle),
            )
        },
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = FamPlayerMonochrome.Surface2,
                        border = BorderStroke(0.7.dp, FamPlayerMonochrome.BorderSubtle),
                        modifier = Modifier.size(40.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_scissors),
                                contentDescription = "Status Maker",
                                tint = FamPlayerMonochrome.White,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "1-Tap Status & Reel Maker",
                            fontFamily = JioHotstarFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                            letterSpacing = (-0.3).sp,
                            color = FamPlayerMonochrome.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "Trim instant clip for WhatsApp & Reels",
                            fontFamily = JioHotstarFontFamily,
                            fontSize = 12.sp,
                            color = FamPlayerMonochrome.Muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(34.dp),
                ) {
                    Icon(
                        imageVector = NextIcons.Close,
                        contentDescription = "Close",
                        tint = FamPlayerMonochrome.Silver,
                        modifier = Modifier.size(19.dp),
                    )
                }
            }

            HorizontalDivider(
                thickness = 0.75.dp,
                color = FamPlayerMonochrome.BorderSubtle.copy(alpha = 0.75f),
            )

            // Time Range Info Card
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = FamPlayerMonochrome.Surface2,
                border = BorderStroke(0.7.dp, FamPlayerMonochrome.BorderSubtle),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "CLIP TIME WINDOW",
                        fontFamily = JioHotstarFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        letterSpacing = 1.1.sp,
                        color = FamPlayerMonochrome.Muted,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = formatTime(startMs),
                            style = TextStyle(
                                fontFamily = JioHotstarFontFamily,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 27.sp,
                                fontFeatureSettings = "tnum",
                            ),
                            color = FamPlayerMonochrome.White,
                        )
                        Icon(
                            imageVector = NextIcons.ArrowForward,
                            contentDescription = null,
                            tint = FamPlayerMonochrome.Silver,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = formatTime(endMs),
                            style = TextStyle(
                                fontFamily = JioHotstarFontFamily,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 27.sp,
                                fontFeatureSettings = "tnum",
                            ),
                            color = FamPlayerMonochrome.White,
                        )
                    }
                    Text(
                        text = if (canExport) {
                            "Total length: ${actualDurationSec}s lossless clip"
                        } else {
                            "Unable to determine a valid clip range"
                        },
                        fontFamily = JioHotstarFontFamily,
                        fontSize = 12.sp,
                        color = FamPlayerMonochrome.Muted,
                    )
                }
            }

            // Duration Selector Pills
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Select Clip Length",
                    fontFamily = JioHotstarFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    color = FamPlayerMonochrome.Silver,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CLIP_DURATION_OPTIONS.forEach { option ->
                        val isSelected = selectedDurationSeconds == option.seconds
                        val bg by animateColorAsState(
                            targetValue = if (isSelected) FamPlayerMonochrome.White else FamPlayerMonochrome.Surface2,
                            animationSpec = spring(stiffness = 500f),
                            label = "clipDurBg",
                        )
                        val titleColor by animateColorAsState(
                            targetValue = when {
                                isExporting && !isSelected -> FamPlayerMonochrome.Disabled
                                isSelected -> FamPlayerMonochrome.InkOnWhite
                                else -> FamPlayerMonochrome.White
                            },
                            animationSpec = spring(stiffness = 500f),
                            label = "clipDurTitleFg",
                        )
                        val captionColor by animateColorAsState(
                            targetValue = when {
                                isExporting && !isSelected -> FamPlayerMonochrome.Disabled
                                isSelected -> FamPlayerMonochrome.InkOnWhite.copy(alpha = 0.72f)
                                else -> FamPlayerMonochrome.Muted
                            },
                            animationSpec = spring(stiffness = 500f),
                            label = "clipDurCaptionFg",
                        )
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(enabled = !isExporting) {
                                    if (selectedDurationSeconds != option.seconds) {
                                        selectedDurationSeconds = option.seconds
                                        exportedFile = null
                                        errorMessage = null
                                    }
                                },
                            shape = RoundedCornerShape(12.dp),
                            color = bg,
                            border = BorderStroke(
                                0.7.dp,
                                if (isSelected) FamPlayerMonochrome.White else FamPlayerMonochrome.BorderSubtle,
                            ),
                        ) {
                            Column(
                                modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(1.dp),
                            ) {
                                Text(
                                    text = option.title,
                                    style = TextStyle(
                                        fontFamily = JioHotstarFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.5.sp,
                                        fontFeatureSettings = "tnum",
                                    ),
                                    color = titleColor,
                                    maxLines = 1,
                                )
                                Text(
                                    text = option.caption,
                                    fontFamily = JioHotstarFontFamily,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 10.5.sp,
                                    color = captionColor,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }

            // Export Actions
            val currentExportedFile = exportedFile
            when {
                isExporting -> {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                        shape = RoundedCornerShape(14.dp),
                        color = FamPlayerMonochrome.Surface2,
                        border = BorderStroke(0.7.dp, FamPlayerMonochrome.BorderSubtle),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CircularProgressIndicator(
                                color = FamPlayerMonochrome.White,
                                trackColor = FamPlayerMonochrome.Surface3,
                                strokeWidth = 2.5.dp,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = "Lossless stream trim in progress...",
                                fontFamily = JioHotstarFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp,
                                color = FamPlayerMonochrome.Silver,
                            )
                        }
                    }
                }

                currentExportedFile != null -> {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = { shareToWhatsApp(context, currentExportedFile) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = FamPlayerMonochrome.White,
                                contentColor = FamPlayerMonochrome.InkOnWhite,
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp),
                        ) {
                            Icon(
                                imageVector = NextIcons.Share,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Send to WhatsApp Status / Chat",
                                fontFamily = JioHotstarFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                            )
                        }

                        OutlinedButton(
                            onClick = { shareGeneric(context, currentExportedFile) },
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(0.7.dp, FamPlayerMonochrome.BorderSubtle),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = FamPlayerMonochrome.Surface3,
                                contentColor = FamPlayerMonochrome.White,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                        ) {
                            Icon(
                                imageVector = NextIcons.Share,
                                contentDescription = null,
                                tint = FamPlayerMonochrome.Silver,
                                modifier = Modifier.size(17.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Share to Instagram / Other Apps",
                                fontFamily = JioHotstarFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.5.sp,
                            )
                        }
                    }
                }

                else -> {
                    Button(
                        enabled = canExport,
                        onClick = {
                            isExporting = true
                            errorMessage = null
                            coroutineScope.launch {
                                VideoTrimmer.trimVideoLossless(
                                    context = context,
                                    sourceUri = sourceUri,
                                    startMs = startMs,
                                    endMs = endMs,
                                ).onSuccess { file ->
                                    isExporting = false
                                    exportedFile = file
                                    Toast.makeText(
                                        context,
                                        "Clip ready (${file.length() / 1024} KB)",
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                }.onFailure { err ->
                                    isExporting = false
                                    errorMessage = err.message ?: "Failed to trim video"
                                    Toast.makeText(
                                        context,
                                        "Error: ${err.message ?: "Failed to trim video"}",
                                        Toast.LENGTH_LONG,
                                    ).show()
                                }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = FamPlayerMonochrome.White,
                            contentColor = FamPlayerMonochrome.InkOnWhite,
                            disabledContainerColor = FamPlayerMonochrome.Surface3,
                            disabledContentColor = FamPlayerMonochrome.Disabled,
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Bolt,
                            contentDescription = null,
                            modifier = Modifier.size(19.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (canExport) "Create ${actualDurationSec}s Instant Clip" else "Invalid Clip Range",
                            fontFamily = JioHotstarFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                        )
                    }
                }
            }

            errorMessage?.let { message ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = FamPlayerMonochrome.Surface2,
                    border = BorderStroke(0.7.dp, FamPlayerMonochrome.White.copy(alpha = 0.25f)),
                ) {
                    Text(
                        text = message,
                        fontFamily = JioHotstarFontFamily,
                        fontSize = 12.sp,
                        color = FamPlayerMonochrome.Silver,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    )
                }
            }
        }
    }
}

private fun formatTime(ms: Long): String {
    val totalSec = ms.coerceAtLeast(0L) / 1000L
    val hours = totalSec / 3600L
    val min = (totalSec % 3600L) / 60L
    val sec = totalSec % 60L
    return if (hours > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", hours, min, sec)
    } else {
        String.format(Locale.US, "%02d:%02d", min, sec)
    }
}

private fun shareToWhatsApp(context: Context, file: File) {
    if (!file.exists()) {
        Toast.makeText(context, "Exported clip not found.", Toast.LENGTH_SHORT).show()
        return
    }
    try {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file,
        )
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "video/mp4"
            putExtra(Intent.EXTRA_STREAM, uri)
            setPackage("com.whatsapp")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(intent)
    } catch (_: Exception) {
        shareGeneric(context, file)
    }
}

private fun shareGeneric(context: Context, file: File) {
    if (!file.exists()) {
        Toast.makeText(context, "Exported clip not found.", Toast.LENGTH_SHORT).show()
        return
    }
    try {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file,
        )
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "video/mp4"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share Video Clip"))
    } catch (e: Exception) {
        Toast.makeText(context, "Failed to share: ${e.message}", Toast.LENGTH_SHORT).show()
    }
}
