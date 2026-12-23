@file:kotlin.OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
)

package dev.roxy.kryptonplayer.feature.player.ui.ringtone

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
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
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Phone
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
import androidx.compose.runtime.DisposableEffect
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
import dev.roxy.kryptonplayer.core.common.Utils
import dev.roxy.kryptonplayer.core.data.media.AudioRingtoneExtractor
import dev.roxy.kryptonplayer.core.ui.R
import dev.roxy.kryptonplayer.core.ui.designsystem.NextIcons
import dev.roxy.kryptonplayer.core.ui.theme.JioHotstarFontFamily
import dev.roxy.kryptonplayer.feature.player.ui.FamPlayerMonochrome
import java.io.File
import java.util.Locale
import kotlinx.coroutines.launch

private data class RingtoneDurationOption(
    val seconds: Int,
    val title: String,
    val caption: String,
)

private val RINGTONE_DURATION_OPTIONS = listOf(
    RingtoneDurationOption(15, "15s", "Tone"),
    RingtoneDurationOption(30, "30s", "Ringtone"),
    RingtoneDurationOption(45, "45s", "Extended"),
    RingtoneDurationOption(60, "60s", "Full"),
)

@Composable
fun RingtoneMakerBottomSheet(
    sourceUri: Uri,
    currentPositionMs: Long,
    durationMs: Long,
    mediaTitle: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    var selectedDurationSeconds by remember { mutableIntStateOf(30) }
    var isExtracting by remember { mutableStateOf(false) }
    var isSettingTone by remember { mutableStateOf(false) }
    var extractedAudioFile by remember { mutableStateOf<File?>(null) }
    var isPreviewPlaying by remember { mutableStateOf(false) }
    var mediaPlayer by remember { mutableStateOf<MediaPlayer?>(null) }
    var statusMessage by remember { mutableStateOf<String?>(null) }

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
    val canExtract = endMs > startMs

    fun releasePreviewPlayer() {
        runCatching { mediaPlayer?.stop() }
        runCatching { mediaPlayer?.release() }
        mediaPlayer = null
        isPreviewPlaying = false
    }

    DisposableEffect(Unit) {
        onDispose {
            releasePreviewPlayer()
        }
    }

    fun openWriteSettingsSafely() {
        val intents = listOf(
            Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS).apply {
                data = Uri.fromParts("package", context.packageName, null)
            },
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", context.packageName, null)
            },
            Intent(Settings.ACTION_SETTINGS),
        )
        for (intent in intents) {
            try {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                return
            } catch (_: ActivityNotFoundException) {
            } catch (_: SecurityException) {
            }
        }
        Toast.makeText(
            context,
            "Unable to open system settings on this device.",
            Toast.LENGTH_SHORT,
        ).show()
    }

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
                                painter = painterResource(id = R.drawable.ic_ringtone),
                                contentDescription = "Ringtone Maker",
                                tint = FamPlayerMonochrome.White,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Ringtone & Audio Extractor",
                            fontFamily = JioHotstarFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                            letterSpacing = (-0.3).sp,
                            color = FamPlayerMonochrome.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "Extract HQ audio & set as ringtone or alarm",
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

            // Time Window Card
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
                        text = "AUDIO EXTRACTION RANGE",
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
                        text = if (canExtract) {
                            "Lossless HQ audio (${actualDurationSec}s)"
                        } else {
                            "Unable to determine a valid audio range"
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
                    text = "Ringtone Length",
                    fontFamily = JioHotstarFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    color = FamPlayerMonochrome.Silver,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    RINGTONE_DURATION_OPTIONS.forEach { option ->
                        val isSelected = selectedDurationSeconds == option.seconds
                        val chipsLocked = isExtracting || isSettingTone
                        val bg by animateColorAsState(
                            targetValue = if (isSelected) FamPlayerMonochrome.White else FamPlayerMonochrome.Surface2,
                            animationSpec = spring(stiffness = 500f),
                            label = "ringtoneDurBg",
                        )
                        val titleColor by animateColorAsState(
                            targetValue = when {
                                chipsLocked && !isSelected -> FamPlayerMonochrome.Disabled
                                isSelected -> FamPlayerMonochrome.InkOnWhite
                                else -> FamPlayerMonochrome.White
                            },
                            animationSpec = spring(stiffness = 500f),
                            label = "ringtoneDurTitleFg",
                        )
                        val captionColor by animateColorAsState(
                            targetValue = when {
                                chipsLocked && !isSelected -> FamPlayerMonochrome.Disabled
                                isSelected -> FamPlayerMonochrome.InkOnWhite.copy(alpha = 0.72f)
                                else -> FamPlayerMonochrome.Muted
                            },
                            animationSpec = spring(stiffness = 500f),
                            label = "ringtoneDurCaptionFg",
                        )
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(enabled = !chipsLocked) {
                                    if (selectedDurationSeconds != option.seconds) {
                                        selectedDurationSeconds = option.seconds
                                        extractedAudioFile = null
                                        statusMessage = null
                                        releasePreviewPlayer()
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

            val currentAudioFile = extractedAudioFile
            when {
                isExtracting -> {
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
                                text = "Extracting lossless audio...",
                                fontFamily = JioHotstarFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp,
                                color = FamPlayerMonochrome.Silver,
                            )
                        }
                    }
                }

                currentAudioFile != null -> {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        // Preview Button
                        OutlinedButton(
                            onClick = {
                                if (isPreviewPlaying) {
                                    releasePreviewPlayer()
                                } else {
                                    if (!currentAudioFile.exists()) {
                                        statusMessage = "Extracted audio file is missing. Please extract again."
                                        return@OutlinedButton
                                    }
                                    releasePreviewPlayer()
                                    try {
                                        mediaPlayer = MediaPlayer().apply {
                                            setDataSource(currentAudioFile.absolutePath)
                                            prepare()
                                            setOnCompletionListener {
                                                releasePreviewPlayer()
                                            }
                                            setOnErrorListener { _, _, _ ->
                                                releasePreviewPlayer()
                                                statusMessage = "Unable to play audio preview."
                                                true
                                            }
                                            start()
                                        }
                                        isPreviewPlaying = true
                                    } catch (e: Exception) {
                                        releasePreviewPlayer()
                                        statusMessage = "Preview failed: ${e.message ?: "Unknown error"}"
                                    }
                                }
                            },
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(
                                0.7.dp,
                                if (isPreviewPlaying) {
                                    FamPlayerMonochrome.White.copy(alpha = 0.30f)
                                } else {
                                    FamPlayerMonochrome.BorderSubtle
                                },
                            ),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = FamPlayerMonochrome.Surface3,
                                contentColor = FamPlayerMonochrome.White,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                        ) {
                            Icon(
                                imageVector = if (isPreviewPlaying) NextIcons.Pause else NextIcons.Play,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (isPreviewPlaying) "Stop Audio Preview" else "Listen to Extracted Audio",
                                fontFamily = JioHotstarFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.5.sp,
                            )
                        }

                        // Set as Phone Ringtone (Primary)
                        Button(
                            enabled = !isSettingTone,
                            onClick = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.System.canWrite(context)) {
                                    Toast.makeText(
                                        context,
                                        "Please allow Write System Settings to set Ringtone",
                                        Toast.LENGTH_LONG,
                                    ).show()
                                    openWriteSettingsSafely()
                                    return@Button
                                }

                                isSettingTone = true
                                coroutineScope.launch {
                                    AudioRingtoneExtractor.saveAndSetRingtone(
                                        context = context,
                                        audioFile = currentAudioFile,
                                        title = Utils.cleanMediaTitle(mediaTitle).first,
                                        type = RingtoneManager.TYPE_RINGTONE,
                                    ).onSuccess {
                                        isSettingTone = false
                                        statusMessage = "Successfully set as Phone Ringtone"
                                        Toast.makeText(context, "Phone Ringtone updated", Toast.LENGTH_SHORT).show()
                                    }.onFailure { err ->
                                        isSettingTone = false
                                        statusMessage = "Error: ${err.message ?: "Failed to set ringtone"}"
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
                                imageVector = Icons.Rounded.Phone,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Set as Phone Ringtone",
                                fontFamily = JioHotstarFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                            )
                        }

                        // Set as Notification Sound (Secondary)
                        OutlinedButton(
                            enabled = !isSettingTone,
                            onClick = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.System.canWrite(context)) {
                                    Toast.makeText(
                                        context,
                                        "Please allow Write System Settings to set Notification Tone",
                                        Toast.LENGTH_LONG,
                                    ).show()
                                    openWriteSettingsSafely()
                                    return@OutlinedButton
                                }

                                isSettingTone = true
                                coroutineScope.launch {
                                    AudioRingtoneExtractor.saveAndSetRingtone(
                                        context = context,
                                        audioFile = currentAudioFile,
                                        title = Utils.cleanMediaTitle(mediaTitle).first,
                                        type = RingtoneManager.TYPE_NOTIFICATION,
                                    ).onSuccess {
                                        isSettingTone = false
                                        statusMessage = "Set as Notification Tone"
                                        Toast.makeText(context, "Notification sound updated", Toast.LENGTH_SHORT).show()
                                    }.onFailure { err ->
                                        isSettingTone = false
                                        statusMessage = "Error: ${err.message ?: "Failed to set tone"}"
                                    }
                                }
                            },
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(0.7.dp, FamPlayerMonochrome.BorderSubtle),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = FamPlayerMonochrome.Surface3,
                                contentColor = FamPlayerMonochrome.White,
                                disabledContainerColor = FamPlayerMonochrome.Surface2,
                                disabledContentColor = FamPlayerMonochrome.Disabled,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Notifications,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Set as Notification Sound",
                                fontFamily = JioHotstarFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.5.sp,
                            )
                        }

                        // Share Audio (Secondary)
                        OutlinedButton(
                            onClick = { shareAudio(context, currentAudioFile) },
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(0.7.dp, FamPlayerMonochrome.BorderSubtle),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = FamPlayerMonochrome.Surface2,
                                contentColor = FamPlayerMonochrome.Silver,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                        ) {
                            Icon(
                                imageVector = NextIcons.Share,
                                contentDescription = null,
                                modifier = Modifier.size(17.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Share Audio File (WhatsApp / Files)",
                                fontFamily = JioHotstarFontFamily,
                                fontWeight = FontWeight.Medium,
                                fontSize = 13.5.sp,
                            )
                        }
                    }
                }

                else -> {
                    Button(
                        enabled = canExtract,
                        onClick = {
                            isExtracting = true
                            statusMessage = null
                            coroutineScope.launch {
                                AudioRingtoneExtractor.extractAudio(
                                    context = context,
                                    sourceUri = sourceUri,
                                    startMs = startMs,
                                    endMs = endMs,
                                    trackTitle = mediaTitle,
                                ).onSuccess { file ->
                                    isExtracting = false
                                    extractedAudioFile = file
                                    Toast.makeText(
                                        context,
                                        "Audio extracted (${file.length() / 1024} KB)",
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                }.onFailure { err ->
                                    isExtracting = false
                                    statusMessage = err.message ?: "Failed to extract audio"
                                    Toast.makeText(
                                        context,
                                        "Error: ${err.message ?: "Failed to extract audio"}",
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
                            imageVector = Icons.Rounded.Audiotrack,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (canExtract) "Extract ${actualDurationSec}s HQ Audio" else "Invalid Audio Range",
                            fontFamily = JioHotstarFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                        )
                    }
                }
            }

            statusMessage?.let { message ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = FamPlayerMonochrome.Surface2,
                    border = BorderStroke(0.7.dp, FamPlayerMonochrome.White.copy(alpha = 0.25f)),
                ) {
                    Text(
                        text = message,
                        fontFamily = JioHotstarFontFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 12.5.sp,
                        color = FamPlayerMonochrome.White,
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

private fun shareAudio(context: Context, file: File) {
    if (!file.exists()) {
        Toast.makeText(context, "Extracted audio file not found.", Toast.LENGTH_SHORT).show()
        return
    }
    try {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file,
        )
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "audio/*"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share Ringtone Audio"))
    } catch (e: Exception) {
        Toast.makeText(context, "Failed to share: ${e.message}", Toast.LENGTH_SHORT).show()
    }
}
