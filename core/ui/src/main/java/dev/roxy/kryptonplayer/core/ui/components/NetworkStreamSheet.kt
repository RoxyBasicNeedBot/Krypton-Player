package dev.roxy.kryptonplayer.core.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.roxy.kryptonplayer.core.data.torrent.NetworkTorrentBridge
import dev.roxy.kryptonplayer.core.ui.designsystem.NextIcons
import dev.roxy.kryptonplayer.core.ui.liquidglass.PlatformBackdrop
import org.json.JSONArray

private val STREAM_SCHEMES = listOf("magnet:?", "https://", "rtsp://", "rtmp://", "http://", "udp://", "tdlib://")
private val STREAM_ACCENT = Color(0xFF38BDF8)

private data class NetworkStreamDescriptor(
    val badge: String,
    val description: String,
    val isPlayable: Boolean,
    val isTorrentOrArchive: Boolean = false,
)

/**
 * Mochy-styled glass Network Stream button replacing the plain link icon.
 * Displays the broadcast-play icon cleanly without status badge clutter.
 */
@Composable
fun MochyNetworkStreamButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 38.dp,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    contentDescription: String = "Open network stream",
    backdrop: PlatformBackdrop? = null,
) {
    LiquidGlassIconButton(
        onClick = onClick,
        modifier = modifier,
        size = size,
        backdrop = backdrop,
    ) {
        Icon(
            painter = painterResource(id = NextIcons.NetworkStreamCustom),
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(20.dp),
        )
    }
}

/**
 * VLC-inspired Mochy bottom sheet for network stream playback:
 * - Clipboard URL auto-detection + one-tap paste / play
 * - Protocol quick-fill chips (`https://`, `rtsp://`, `rtmp://`, `http://`, `udp://`, `tdlib://`)
 * - Live container/protocol detection badge (`HLS`, `DASH`, `RTSP`, `MKV`, etc.)
 * - Persistent Recent Streams history with 1-tap replay, remove, and clear controls
 */
@Composable
fun MochyNetworkStreamSheet(
    onDismiss: () -> Unit,
    onPlayStream: (String) -> Unit,
    initialUrl: String = "",
) {
    val context = LocalContext.current
    androidx.compose.runtime.DisposableEffect(Unit) {
        dev.roxy.kryptonplayer.core.common.AppDiagnosticsHub.recordOverlay("MochyNetworkStreamSheet", true, "Main/Picker")
        onDispose {
            dev.roxy.kryptonplayer.core.common.AppDiagnosticsHub.recordOverlay("MochyNetworkStreamSheet", false, "Main/Picker")
        }
    }
    val torrentBridge = remember { NetworkTorrentBridge.getInstance() }
    var url by rememberSaveable(initialUrl) { mutableStateOf(initialUrl) }
    var clipboardUrl by remember { mutableStateOf<String?>(null) }
    var recentUrls by remember { mutableStateOf(NetworkStreamHistoryStore.load(context)) }
    var showTorrentExplorer by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        clipboardUrl = readClipboardStreamUrl(context)
    }

    val descriptor = remember(url) { detectNetworkStreamInfo(url) }
    val showClipboardSuggestion = clipboardUrl != null && !clipboardUrl.equals(url.trim(), ignoreCase = true)

    val torrentFilePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { pickedUri ->
        if (pickedUri != null) {
            if (torrentBridge != null) {
                torrentBridge.openPickedFile(pickedUri)
                showTorrentExplorer = true
            } else {
                Toast.makeText(context, "Torrent engine is still starting, retry in a second", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun launchStream(raw: String) {
        val cleaned = normalizeStreamInput(raw)
        val info = detectNetworkStreamInfo(cleaned)
        if (!info.isPlayable) {
            Toast.makeText(context, "Enter a valid stream, magnet, or .torrent URL", Toast.LENGTH_SHORT).show()
            return
        }
        recentUrls = NetworkStreamHistoryStore.record(context, cleaned)
        if (info.isTorrentOrArchive) {
            if (torrentBridge != null) {
                torrentBridge.openMagnetOrUrl(cleaned)
                showTorrentExplorer = true
            } else {
                Toast.makeText(context, "Torrent engine is still initializing", Toast.LENGTH_SHORT).show()
            }
            return
        }
        onDismiss()
        onPlayStream(cleaned)
    }

    if (showTorrentExplorer && torrentBridge != null) {
        NetworkTorrentExplorerSheet(
            bridge = torrentBridge,
            onBackToUrlInput = {
                torrentBridge.clearExplorer()
                showTorrentExplorer = false
            },
            onClose = {
                torrentBridge.clearExplorer()
                showTorrentExplorer = false
                onDismiss()
            },
            onPlayStream = { resolvedUri ->
                torrentBridge.clearExplorer()
                showTorrentExplorer = false
                onDismiss()
                onPlayStream(resolvedUri)
            },
        )
        return
    }

    MochiActionBottomSheet(onDismissRequest = onDismiss) {
        MochiActionSheetHeader(
            title = "Network Stream",
            subtitle = descriptor.description,
            leading = {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    STREAM_ACCENT.copy(alpha = 0.20f),
                                    MochiTokens.ElevatedSurface,
                                ),
                            ),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(id = NextIcons.NetworkStreamCustom),
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(23.dp),
                    )
                }
            },
            trailing = if (url.isNotBlank()) {
                {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = STREAM_ACCENT.copy(alpha = 0.16f),
                        border = BorderStroke(0.6.dp, STREAM_ACCENT.copy(alpha = 0.40f)),
                    ) {
                        Text(
                            text = descriptor.badge,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
            } else {
                null
            },
        )

        AnimatedVisibility(visible = showClipboardSuggestion) {
            val detected = clipboardUrl.orEmpty()
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MochiTokens.ElevatedSurface,
                border = BorderStroke(0.75.dp, STREAM_ACCENT.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            url = detected
                            clipboardUrl = null
                        }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(STREAM_ACCENT.copy(alpha = 0.18f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = NextIcons.Copy,
                            contentDescription = null,
                            tint = STREAM_ACCENT,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Link detected in clipboard",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                        )
                        Text(
                            text = detected,
                            fontSize = 11.sp,
                            color = MochiTokens.SubtleText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Surface(
                        onClick = {
                            url = detected
                            clipboardUrl = null
                        },
                        shape = CircleShape,
                        color = Color.White.copy(alpha = 0.14f),
                    ) {
                        Text(
                            text = "Paste",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        )
                    }
                    Surface(
                        onClick = { launchStream(detected) },
                        shape = CircleShape,
                        color = Color.White,
                    ) {
                        Icon(
                            imageVector = NextIcons.Play,
                            contentDescription = "Play clipboard stream",
                            tint = Color.Black,
                            modifier = Modifier
                                .padding(6.dp)
                                .size(15.dp),
                        )
                    }
                }
            }
        }

        // VLC Protocol Quick-Fill Strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            STREAM_SCHEMES.forEach { scheme ->
                val active = url.trim().lowercase().startsWith(scheme)
                Surface(
                    onClick = { url = applySchemeToUrl(url, scheme) },
                    shape = CircleShape,
                    color = if (active) Color.White else MochiTokens.CardSurface,
                    border = BorderStroke(
                        0.6.dp,
                        if (active) Color.White else MochiTokens.HairlineBorder,
                    ),
                    modifier = Modifier.bouncyPress(),
                ) {
                    Text(
                        text = if (scheme == "magnet:?") "magnet" else scheme.removeSuffix("://"),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (active) Color.Black else Color.White.copy(alpha = 0.84f),
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                    )
                }
            }
        }

        // URL Input Field
        OutlinedTextField(
            value = url,
            onValueChange = { url = it },
            modifier = Modifier.fillMaxWidth(),
            maxLines = 3,
            placeholder = {
                Text(
                    text = "magnet:?xt=... or https://.../stream.m3u8",
                    color = MochiTokens.SubtleText,
                )
            },
            trailingIcon = {
                if (url.isNotEmpty()) {
                    IconButton(onClick = { url = "" }) {
                        Icon(
                            imageVector = NextIcons.Close,
                            contentDescription = "Clear URL",
                            tint = MochiTokens.SubtleText,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                } else {
                    Text(
                        text = "Paste",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = STREAM_ACCENT,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                val pasted = readClipboardText(context)
                                if (pasted.isNullOrBlank()) {
                                    Toast.makeText(context, "Clipboard is empty", Toast.LENGTH_SHORT).show()
                                } else {
                                    url = pasted
                                }
                            }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            },
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Uri,
                imeAction = ImeAction.Go,
            ),
            keyboardActions = KeyboardActions(
                onGo = {
                    if (descriptor.isPlayable) launchStream(url)
                },
            ),
            shape = RoundedCornerShape(16.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = MochiTokens.CardSurface,
                unfocusedContainerColor = MochiTokens.CardSurface,
                focusedBorderColor = Color.White.copy(alpha = 0.72f),
                unfocusedBorderColor = MochiTokens.HairlineBorder,
                focusedTextColor = Color.White,
                unfocusedTextColor = Color.White,
                cursorColor = Color.White,
            ),
        )

        // Primary Mochy Play Button + Copy / Share Utility Pills
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val playEnabled = descriptor.isPlayable
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(46.dp)
                    .clip(CircleShape)
                    .background(if (playEnabled) Color.White else MochiTokens.ElevatedSurface)
                    .bouncyPress()
                    .clickable(enabled = playEnabled) { launchStream(url) },
                contentAlignment = Alignment.Center,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        imageVector = NextIcons.Play,
                        contentDescription = null,
                        tint = if (playEnabled) Color.Black else MochiTokens.SubtleText,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (descriptor.isTorrentOrArchive) "Open & Extract" else "Play Stream",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (playEnabled) Color.Black else MochiTokens.SubtleText,
                    )
                }
            }

            if (playEnabled) {
                Surface(
                    onClick = {
                        copyTextToClipboard(context, normalizeStreamInput(url))
                        Toast.makeText(context, "Stream URL copied", Toast.LENGTH_SHORT).show()
                    },
                    shape = CircleShape,
                    color = MochiTokens.CardSurface,
                    border = BorderStroke(0.6.dp, MochiTokens.HairlineBorder),
                    modifier = Modifier
                        .size(46.dp)
                        .bouncyPress(),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = NextIcons.Copy,
                            contentDescription = "Copy URL",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }

                Surface(
                    onClick = {
                        shareStreamUrl(context, normalizeStreamInput(url))
                    },
                    shape = CircleShape,
                    color = MochiTokens.CardSurface,
                    border = BorderStroke(0.6.dp, MochiTokens.HairlineBorder),
                    modifier = Modifier
                        .size(46.dp)
                        .bouncyPress(),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = NextIcons.Share,
                            contentDescription = "Share URL",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }

        // Pick local .torrent or .zip file
        Surface(
            onClick = {
                torrentFilePickerLauncher.launch(
                    arrayOf(
                        "application/x-bittorrent",
                        "application/zip",
                        "application/x-zip-compressed",
                        "application/octet-stream",
                        "*/*",
                    ),
                )
            },
            shape = RoundedCornerShape(14.dp),
            color = MochiTokens.CardSurface,
            border = BorderStroke(0.6.dp, MochiTokens.HairlineBorder),
            modifier = Modifier
                .fillMaxWidth()
                .bouncyPress(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = NextIcons.FileOpen,
                    contentDescription = null,
                    tint = STREAM_ACCENT,
                    modifier = Modifier.size(18.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Open .torrent or .zip File",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                    )
                    Text(
                        text = "Inspect files, stream videos, save to App Cache or Downloads",
                        fontSize = 11.sp,
                        color = MochiTokens.SubtleText,
                    )
                }
            }
        }

        // VLC-style Persistent Recent Streams History
        if (recentUrls.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp, start = 4.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = NextIcons.History,
                        contentDescription = null,
                        tint = MochiTokens.SubtleText,
                        modifier = Modifier.size(15.dp),
                    )
                    Text(
                        text = "Recent Streams",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White.copy(alpha = 0.85f),
                    )
                }
                Text(
                    text = "Clear all",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = MochiTokens.SubtleText,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                            NetworkStreamHistoryStore.clear(context)
                            recentUrls = emptyList()
                        }
                        .padding(horizontal = 6.dp, vertical = 3.dp),
                )
            }

            recentUrls.forEach { historyItem ->
                val info = remember(historyItem) { detectNetworkStreamInfo(historyItem) }
                val label = remember(historyItem) { extractStreamLabel(historyItem) }

                Surface(
                    onClick = { url = historyItem },
                    shape = RoundedCornerShape(14.dp),
                    color = MochiTokens.CardSurface,
                    border = BorderStroke(0.6.dp, MochiTokens.HairlineBorder),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 12.dp, end = 6.dp, top = 9.dp, bottom = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(7.dp),
                            color = MochiTokens.ElevatedSurface,
                        ) {
                            Text(
                                text = info.badge,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = STREAM_ACCENT,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                            )
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = label,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = historyItem,
                                fontSize = 11.sp,
                                color = MochiTokens.SubtleText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        IconButton(
                            onClick = { launchStream(historyItem) },
                            modifier = Modifier.size(34.dp),
                        ) {
                            Icon(
                                imageVector = NextIcons.Play,
                                contentDescription = "Play recent stream",
                                tint = Color.White,
                                modifier = Modifier.size(18.dp),
                            )
                        }

                        IconButton(
                            onClick = { recentUrls = NetworkStreamHistoryStore.remove(context, historyItem) },
                            modifier = Modifier.size(30.dp),
                        ) {
                            Icon(
                                imageVector = NextIcons.Close,
                                contentDescription = "Remove from history",
                                tint = MochiTokens.SubtleText,
                                modifier = Modifier.size(15.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

private object NetworkStreamHistoryStore {
    private const val PREFS_NAME = "krypton_network_streams"
    private const val KEY_HISTORY = "recent_urls"
    private const val MAX_ITEMS = 10

    fun load(context: Context): List<String> {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_HISTORY, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val item = array.optString(i).trim()
                    if (item.isNotEmpty()) add(item)
                }
            }
        }.getOrDefault(emptyList())
    }

    fun record(context: Context, url: String): List<String> {
        val cleaned = url.trim()
        if (cleaned.isEmpty()) return load(context)
        val updated = (listOf(cleaned) + load(context).filterNot { it == cleaned }).take(MAX_ITEMS)
        save(context, updated)
        return updated
    }

    fun remove(context: Context, url: String): List<String> {
        val updated = load(context).filterNot { it == url }
        save(context, updated)
        return updated
    }

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_HISTORY)
            .apply()
    }

    private fun save(context: Context, items: List<String>) {
        val array = JSONArray()
        items.forEach { array.put(it) }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_HISTORY, array.toString())
            .apply()
    }
}

private fun normalizeStreamInput(raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return ""
    val lower = trimmed.lowercase()
    if (lower.startsWith("magnet:?") || lower.startsWith("content://") || lower.startsWith("file://") || "://" in trimmed) {
        return trimmed
    }
    return "https://$trimmed"
}

private fun applySchemeToUrl(current: String, newScheme: String): String {
    val trimmed = current.trim()
    if (trimmed.isEmpty()) return newScheme
    if (newScheme == "magnet:?") {
        return if (trimmed.lowercase().startsWith("magnet:?")) trimmed else "magnet:?$trimmed"
    }
    val idx = trimmed.indexOf("://")
    return if (idx >= 0) {
        newScheme + trimmed.substring(idx + 3)
    } else {
        newScheme + trimmed
    }
}

private fun detectNetworkStreamInfo(raw: String): NetworkStreamDescriptor {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) {
        return NetworkStreamDescriptor(
            badge = "STREAM",
            description = "Magnet · .torrent · HLS · DASH · RTSP · HTTP",
            isPlayable = false,
            isTorrentOrArchive = false,
        )
    }
    val lower = trimmed.lowercase()
    if (lower.startsWith("magnet:?")) {
        val validMagnet = lower.contains("xt=urn:btih:") || lower.contains("xt=urn:btmh:") || lower.contains("xt=urn:")
        return NetworkStreamDescriptor(
            badge = "MAGNET",
            description = "Magnet P2P Torrent Link (On-Device)",
            isPlayable = validMagnet,
            isTorrentOrArchive = true,
        )
    }

    val normalized = normalizeStreamInput(trimmed)
    val parsed = runCatching { Uri.parse(normalized) }.getOrNull()
    val urlPath = parsed?.path?.lowercase().orEmpty()
    val hasSchemeOrHost = "://" in lower || (trimmed.contains('.') && !trimmed.contains(' '))
    val hasHostOrPort = parsed != null && (!parsed.host.isNullOrBlank() || parsed.port > 0)

    if (urlPath.endsWith(".torrent") || lower.substringBefore('?').endsWith(".torrent")) {
        return NetworkStreamDescriptor(
            badge = "TORRENT",
            description = "BitTorrent File Metadata (.torrent)",
            isPlayable = hasSchemeOrHost && hasHostOrPort,
            isTorrentOrArchive = true,
        )
    }
    if (urlPath.endsWith(".zip") || lower.substringBefore('?').endsWith(".zip")) {
        return NetworkStreamDescriptor(
            badge = "ARCHIVE",
            description = "ZIP Media Archive (.zip)",
            isPlayable = hasSchemeOrHost && hasHostOrPort,
            isTorrentOrArchive = true,
        )
    }

    val (badge, desc) = when {
        lower.startsWith("torrent://") -> "P2P" to "Local P2P Torrent Stream"
        lower.startsWith("tdlib://") -> "TG" to "Telegram MTProto Stream"
        lower.contains(".m3u8") -> "HLS" to "HLS Live / Adaptive Stream (.m3u8)"
        lower.contains(".mpd") -> "DASH" to "MPEG-DASH Manifest (.mpd)"
        lower.startsWith("rtsp://") -> "RTSP" to "RTSP Live Network Feed"
        lower.startsWith("rtmp://") -> "RTMP" to "RTMP Live Broadcast"
        lower.startsWith("udp://") || lower.startsWith("rtp://") -> "UDP" to "UDP / RTP Multicast Stream"
        lower.contains(".mkv") -> "MKV" to "Matroska Video Stream (.mkv)"
        lower.contains(".mp4") -> "MP4" to "MP4 Direct Stream (.mp4)"
        lower.startsWith("http://") -> "HTTP" to "HTTP Direct Network Stream"
        lower.startsWith("https://") -> "HTTPS" to "HTTPS Secure Network Stream"
        else -> "URL" to "Direct Video or Playlist URL"
    }
    val playable = hasSchemeOrHost && hasHostOrPort
    return NetworkStreamDescriptor(badge = badge, description = desc, isPlayable = playable, isTorrentOrArchive = false)
}

private fun extractStreamLabel(url: String): String {
    val trimmed = url.trim()
    val uri = runCatching { Uri.parse(trimmed) }.getOrNull() ?: return trimmed
    if (trimmed.lowercase().startsWith("magnet:?")) {
        val dn = uri.getQueryParameter("dn")?.takeIf { it.isNotBlank() }
        if (dn != null) return "Magnet • $dn"
        val xt = uri.getQueryParameter("xt").orEmpty().substringAfterLast(':')
        if (xt.isNotBlank()) return "Magnet • ${xt.take(10)}..."
        return "Magnet Link"
    }
    val lastSeg = uri.lastPathSegment?.takeIf { it.isNotBlank() && it != "/" }
    val host = uri.host?.takeIf { it.isNotBlank() }
    return when {
        lastSeg != null && host != null -> "$lastSeg • $host"
        lastSeg != null -> lastSeg
        host != null -> host
        else -> trimmed
    }
}

private fun readClipboardText(context: Context): String? {
    return runCatching {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()?.trim()
    }.getOrNull()
}

private fun readClipboardStreamUrl(context: Context): String? {
    val text = readClipboardText(context)?.takeIf { it.isNotBlank() } ?: return null
    val lower = text.lowercase()
    val validPrefix = STREAM_SCHEMES.any { lower.startsWith(it) } ||
        lower.startsWith("magnet:?") ||
        lower.startsWith("rtp://") ||
        lower.startsWith("mms://")
    return if (validPrefix && !text.contains('\n')) text else null
}

private fun copyTextToClipboard(context: Context, text: String) {
    runCatching {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText("Stream URL", text))
    }
}

private fun shareStreamUrl(context: Context, text: String) {
    runCatching {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(Intent.createChooser(intent, "Share stream URL"))
    }.onFailure {
        Toast.makeText(context, "Unable to share link", Toast.LENGTH_SHORT).show()
    }
}
