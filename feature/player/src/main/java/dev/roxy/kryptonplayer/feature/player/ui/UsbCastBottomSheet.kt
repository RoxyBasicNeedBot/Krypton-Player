package dev.roxy.kryptonplayer.feature.player.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.roxy.kryptonplayer.core.common.playback.PlaybackController
import dev.roxy.kryptonplayer.core.ui.designsystem.NextIcons
import dev.roxy.kryptonplayer.core.ui.theme.JioHotstarFontFamily
import dev.roxy.kryptonplayer.feature.player.PlayerViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UsbCastBottomSheet(
    viewModel: PlayerViewModel,
    player: PlaybackController,
    videoTitle: String,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val context = LocalContext.current
    val isRunning by viewModel.isUsbServerRunning.collectAsStateWithLifecycle()
    val streamingUrls by viewModel.usbStreamingUrls.collectAsStateWithLifecycle()
    val playerSnapshot by player.state.collectAsStateWithLifecycle()
    val hasActiveMedia = playerSnapshot.currentItem != null

    LaunchedEffect(Unit) {
        viewModel.refreshUsbUrls()
    }

    var selectedIp by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(streamingUrls) {
        if (selectedIp == null || streamingUrls.none { it.ipAddress == selectedIp }) {
            selectedIp = streamingUrls.firstOrNull()?.ipAddress
        }
    }

    val currentIpInfo = streamingUrls.firstOrNull { it.ipAddress == selectedIp }
        ?: streamingUrls.firstOrNull()

    val activeIp = currentIpInfo?.ipAddress ?: "127.0.0.1"
    val webUrl = currentIpInfo?.browserUrl ?: "http://$activeIp:8080"
    val vlcUrl = currentIpInfo?.vlcUrl ?: "http://$activeIp:8080/stream/video"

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
                                imageVector = NextIcons.Tv,
                                contentDescription = null,
                                tint = FamPlayerMonochrome.White,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Play on PC (USB Cinema)",
                            fontFamily = JioHotstarFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                            letterSpacing = (-0.3).sp,
                            color = FamPlayerMonochrome.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "Zero-latency 4K streaming via USB or Wi-Fi",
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

            // Interface Selection Pills (if multiple interfaces detected)
            if (streamingUrls.size > 1) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    streamingUrls.forEach { info ->
                        val isSelected = info.ipAddress == activeIp
                        val bg by animateColorAsState(
                            targetValue = if (isSelected) FamPlayerMonochrome.White else FamPlayerMonochrome.Surface2,
                            animationSpec = spring(stiffness = 500f),
                            label = "usbInterfaceBg",
                        )
                        val fg by animateColorAsState(
                            targetValue = if (isSelected) FamPlayerMonochrome.InkOnWhite else FamPlayerMonochrome.Silver,
                            animationSpec = spring(stiffness = 500f),
                            label = "usbInterfaceFg",
                        )
                        Surface(
                            shape = CircleShape,
                            color = bg,
                            border = BorderStroke(
                                0.7.dp,
                                if (isSelected) FamPlayerMonochrome.White else FamPlayerMonochrome.BorderSubtle,
                            ),
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable { selectedIp = info.ipAddress },
                        ) {
                            Text(
                                text = "${info.typeLabel} (${info.ipAddress})",
                                fontFamily = JioHotstarFontFamily,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 11.5.sp,
                                color = fg,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 13.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
            }

            HorizontalDivider(
                thickness = 0.75.dp,
                color = FamPlayerMonochrome.BorderSubtle.copy(alpha = 0.75f),
            )

            // VLC Direct Stream Card
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = FamPlayerMonochrome.Surface2,
                border = BorderStroke(
                    0.7.dp,
                    if (isRunning) FamPlayerMonochrome.White.copy(alpha = 0.28f) else FamPlayerMonochrome.BorderSubtle,
                ),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = NextIcons.Play,
                                contentDescription = null,
                                tint = if (isRunning) FamPlayerMonochrome.White else FamPlayerMonochrome.Silver,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "VLC Stream Link (${currentIpInfo?.typeLabel ?: "USB"})",
                                fontFamily = JioHotstarFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp,
                                color = FamPlayerMonochrome.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        if (isRunning) {
                            Surface(
                                shape = CircleShape,
                                color = FamPlayerMonochrome.White,
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(5.dp)
                                            .clip(CircleShape)
                                            .background(FamPlayerMonochrome.InkOnWhite),
                                    )
                                    Text(
                                        text = "Live",
                                        fontFamily = JioHotstarFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.sp,
                                        color = FamPlayerMonochrome.InkOnWhite,
                                    )
                                }
                            }
                        } else {
                            Surface(
                                shape = CircleShape,
                                color = FamPlayerMonochrome.Surface3,
                                border = BorderStroke(0.7.dp, FamPlayerMonochrome.BorderSubtle),
                            ) {
                                Text(
                                    text = "Standby",
                                    fontFamily = JioHotstarFontFamily,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 11.sp,
                                    color = FamPlayerMonochrome.Muted,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                                )
                            }
                        }
                    }

                    // VLC URL Copy Box
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                copyUrlToClipboard(context, "VLC Stream URL", vlcUrl, "VLC Stream URL copied")
                            },
                        shape = RoundedCornerShape(10.dp),
                        color = FamPlayerMonochrome.Surface3,
                        border = BorderStroke(0.7.dp, FamPlayerMonochrome.BorderSubtle),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 11.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = vlcUrl,
                                style = TextStyle(
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.5.sp,
                                    fontFeatureSettings = "tnum",
                                ),
                                color = FamPlayerMonochrome.White,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 10.dp),
                            )
                            Icon(
                                imageVector = NextIcons.Copy,
                                contentDescription = "Copy VLC URL",
                                tint = FamPlayerMonochrome.Silver,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }

                    Text(
                        text = "VLC on PC: Press Ctrl+N (Media -> Open Network Stream) and paste this URL.",
                        fontFamily = JioHotstarFontFamily,
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp,
                        color = FamPlayerMonochrome.Muted,
                    )
                }
            }

            // Web Cinema Card
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = FamPlayerMonochrome.Surface2,
                border = BorderStroke(0.7.dp, FamPlayerMonochrome.BorderSubtle),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "PC Browser Link (Chrome / Edge / Firefox)",
                        fontFamily = JioHotstarFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.5.sp,
                        color = FamPlayerMonochrome.Silver,
                    )

                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                copyUrlToClipboard(context, "Browser URL", webUrl, "Browser URL copied")
                            },
                        shape = RoundedCornerShape(10.dp),
                        color = FamPlayerMonochrome.Surface3,
                        border = BorderStroke(0.7.dp, FamPlayerMonochrome.BorderSubtle),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = webUrl,
                                style = TextStyle(
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 12.sp,
                                    fontFeatureSettings = "tnum",
                                ),
                                color = FamPlayerMonochrome.Silver,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 10.dp),
                            )
                            Icon(
                                imageVector = NextIcons.Copy,
                                contentDescription = "Copy Browser URL",
                                tint = FamPlayerMonochrome.Muted,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }

            // Action: Start / Stop Server
            if (!isRunning) {
                Button(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                    enabled = hasActiveMedia,
                    onClick = {
                        val snap = player.state.value
                        val currentMedia = snap.currentItem
                        if (currentMedia != null) {
                            viewModel.startUsbStreaming(
                                videoUri = currentMedia.uri,
                                title = videoTitle,
                                initialPositionMs = snap.currentPositionMs,
                            )
                        } else {
                            Toast.makeText(context, "No active video loaded to stream.", Toast.LENGTH_SHORT).show()
                        }
                    },
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = FamPlayerMonochrome.White,
                        contentColor = FamPlayerMonochrome.InkOnWhite,
                        disabledContainerColor = FamPlayerMonochrome.Surface3,
                        disabledContentColor = FamPlayerMonochrome.Disabled,
                    ),
                ) {
                    Icon(
                        imageVector = NextIcons.Play,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (hasActiveMedia) "Start USB Cinema Server" else "No Active Video Loaded",
                        fontFamily = JioHotstarFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                    )
                }
            } else {
                OutlinedButton(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                    onClick = { viewModel.stopUsbStreaming() },
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(0.8.dp, FamPlayerMonochrome.White.copy(alpha = 0.28f)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = FamPlayerMonochrome.Surface3,
                        contentColor = FamPlayerMonochrome.White,
                    ),
                ) {
                    Icon(
                        imageVector = NextIcons.Pause,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Stop Streaming Server",
                        fontFamily = JioHotstarFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                    )
                }
            }

            // Quick Connect Guide
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = FamPlayerMonochrome.Surface2,
                border = BorderStroke(0.7.dp, FamPlayerMonochrome.BorderSubtle),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "Quick Connect Guide",
                        fontFamily = JioHotstarFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.5.sp,
                        color = FamPlayerMonochrome.White,
                    )
                    Text(
                        text = "1. Connect phone to PC using USB cable (or same Wi-Fi).\n" +
                            "2. Enable 'USB Tethering' in phone Settings -> Hotspot.\n" +
                            "3. In VLC on PC: Press Ctrl+N -> Paste the VLC link -> Play.\n" +
                            "4. Or open the browser link on PC to stream directly.",
                        fontFamily = JioHotstarFontFamily,
                        fontSize = 11.5.sp,
                        lineHeight = 18.sp,
                        color = FamPlayerMonochrome.Muted,
                    )
                }
            }
        }
    }
}

private fun copyUrlToClipboard(
    context: Context,
    label: String,
    value: String,
    toastMessage: String,
) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    if (clipboard != null) {
        clipboard.setPrimaryClip(ClipData.newPlainText(label, value))
        Toast.makeText(context, toastMessage, Toast.LENGTH_SHORT).show()
    } else {
        Toast.makeText(context, "Clipboard unavailable on this device", Toast.LENGTH_SHORT).show()
    }
}
