package dev.roxy.kryptonplayer.core.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import dev.roxy.kryptonplayer.core.common.extensions.extractFirstPlayableUrl
import dev.roxy.kryptonplayer.core.common.extensions.isValidPlayableUri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import coil3.request.ImageRequest
import coil3.request.crossfade
import dev.roxy.kryptonplayer.core.common.playback.PlaybackController
import dev.roxy.kryptonplayer.core.common.playback.PlaybackIntentExtras
import dev.roxy.kryptonplayer.core.common.playback.PlaybackStateSnapshot
import dev.roxy.kryptonplayer.core.data.network.extractor.DynamicHostRegistry
import dev.roxy.kryptonplayer.core.data.network.extractor.M3uPlaylist
import dev.roxy.kryptonplayer.core.data.network.extractor.M3uPlaylistParser
import dev.roxy.kryptonplayer.core.data.network.extractor.NetworkDownloadDestination
import dev.roxy.kryptonplayer.core.data.network.extractor.NetworkDownloadItem
import dev.roxy.kryptonplayer.core.data.network.extractor.NetworkDownloadStatus
import dev.roxy.kryptonplayer.core.data.network.extractor.NetworkStreamDownloader
import dev.roxy.kryptonplayer.core.data.network.extractor.NetworkStreamHostResolver
import dev.roxy.kryptonplayer.core.data.network.extractor.OpenDirectoryListing
import dev.roxy.kryptonplayer.core.data.network.extractor.OpenDirectoryParser
import dev.roxy.kryptonplayer.core.data.network.extractor.ResolvedStreamResult
import dev.roxy.kryptonplayer.core.data.network.extractor.ResolvedStreamSource
import dev.roxy.kryptonplayer.core.data.network.extractor.SmartStreamInputParser
import dev.roxy.kryptonplayer.core.data.network.extractor.StreamHostDetector
import dev.roxy.kryptonplayer.core.data.network.extractor.StreamHostKind
import dev.roxy.kryptonplayer.core.data.network.extractor.StreamSecurityGuard
import dev.roxy.kryptonplayer.core.ui.R as CoreUiR
import dev.roxy.kryptonplayer.core.ui.designsystem.NextIcons
import dev.roxy.kryptonplayer.core.ui.liquidglass.PlatformBackdrop
import dev.roxy.kryptonplayer.core.ui.theme.JioHotstarFontFamily
import dev.roxy.kryptonplayer.core.ui.theme.LocalPlaybackController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import kotlin.math.ceil

private val STREAM_SCHEMES = listOf("https://", "rtsp://", "rtmp://", "http://", "udp://", "tdlib://")

// Atmospheric warm-stone / obsidian-sage monochrome palette adapted from the Network Stream reference prototype
private val NS_STAGE_BG = Color(0xFF090A08)
private val NS_BG = Color(0xFF10120F)
private val NS_DOCK_BG = Color(0xFF0C0E0B)
private val NS_NAV_BG = Color(0xFF141613).copy(alpha = 0.96f)
private val NS_NAV_ACTIVE = Color(0xFF2B2F29)
private val NS_CARD_GLASS = Color(0xFF21241F).copy(alpha = 0.92f)
private val NS_CARD_DARK = Color(0xFF181B16).copy(alpha = 0.95f)
private val NS_SURFACE_ALT = Color(0xFF1B1E19)
private val NS_SHEET_BG = Color(0xFF1A1D18)
private val NS_TOAST_BG = Color(0xFF232721).copy(alpha = 0.96f)
private val NS_INPUT_BG = Color(0xFF111310).copy(alpha = 0.96f)
private val NS_SECONDARY_BTN = Color(0xFF2A2E28)
private val NS_ICON_CIRCLE = Color(0xFF242722)
private val NS_CONTROL_GLASS = Color.Black.copy(alpha = 0.42f)
private val NS_ACCENT = Color(0xFFB5BAB1)
private val NS_ACCENT_SOFT = Color(0xFFB5BAB1).copy(alpha = 0.20f)
private val NS_ACCENT_DOT = Color(0xFFC4D1BC)
private val NS_ACCENT_INK = Color(0xFF141613)
private val NS_ACTIVE_TITLE = Color(0xFFD8E3D0)
private val NS_TEXT_PRIMARY = Color(0xFFF3F5F1)
private val NS_TEXT_SECONDARY = Color(0xFFC7CBC2)
private val NS_TEXT_MUTED = Color(0xFF989D94)
private val NS_TEXT_DIM = Color(0xFF8E938A)
private val NS_PLACEHOLDER = Color(0xFF777C73)
private val NS_DANGER = Color(0xFFF07A70)

@androidx.annotation.RequiresApi(android.os.Build.VERSION_CODES.S)
private fun createNetworkSwipeBlurEffect(radiusPx: Float): androidx.compose.ui.graphics.RenderEffect? {
    if (radiusPx <= 0.35f) return null
    return android.graphics.RenderEffect
        .createBlurEffect(radiusPx, radiusPx, android.graphics.Shader.TileMode.DECAL)
        .asComposeRenderEffect()
}
private val NS_BORDER = Color.White.copy(alpha = 0.10f)
private val NS_BORDER_STRONG = Color.White.copy(alpha = 0.15f)
private val NS_DIVIDER = Color.White.copy(alpha = 0.07f)

/**
 * Stores the window bounds & corner radius of the tapped button/card launching Network Stream,
 * so the full-screen Network Stream window expands out of it and shrinks back on Back/close.
 */
object NetworkStreamLaunchAnchor {
    var boundsInWindow: Rect? = null
    var cornerRadius: Dp = 22.dp

    fun record(coords: LayoutCoordinates?, cornerRadius: Dp = 22.dp) {
        if (coords != null && coords.isAttached) {
            boundsInWindow = coords.boundsInWindow()
            this.cornerRadius = cornerRadius
        }
    }

    fun clear() {
        boundsInWindow = null
    }
}

private data class SupportedHostBadge(
    val label: String,
    val filterKey: String,
    val iconRes: Int? = null,
)

private val PROTOCOL_FILTER_CHIPS = listOf(
    "ALL",
    "MP4",
    "HLS",
    "MKV",
    "FileMoon",
    "LuluStream",
    "Streamtape",
    "DoodStream",
    "VidHide",
    "VOE",
    "GoFile",
    "Pixeldrain",
    "MediaFire",
    "StreamWish",
    "MixDrop",
    "Vidara",
    "Vidoza",
    "Mp4Upload",
    "Google Drive",
    "Dropbox",
    "Archive.org",
    "OK.ru",
    "VK Video",
    "Mail.ru",
    "Vidmoly",
    "Uqload",
    "Sendvid",
    "YourUpload",
    "Fireload",
    "Hexload",
    "1CloudFile",
    "RPMStream",
    "Savefiles",
    "Vimeos",
    "Instagram",
    "TikTok",
    "X / Twitter",
    "Facebook",
    "Reddit",
    "Dailymotion",
    "Vimeo",
    "Bilibili",
    "Twitch",
    "Streamable",
)

private val SUPPORTED_HOST_BADGES = listOf(
    SupportedHostBadge("FileMoon", "FileMoon", CoreUiR.drawable.host_icon_filemoon),
    SupportedHostBadge("LuluStream", "LuluStream", CoreUiR.drawable.host_icon_lulustream),
    SupportedHostBadge("Streamtape", "Streamtape", CoreUiR.drawable.host_icon_streamtape),
    SupportedHostBadge("DoodStream", "DoodStream", CoreUiR.drawable.host_icon_doodstream),
    SupportedHostBadge("GoFile", "GoFile", CoreUiR.drawable.host_icon_gofile),
    SupportedHostBadge("VidHide", "VidHide", CoreUiR.drawable.host_icon_vidhide),
    SupportedHostBadge("VOE", "VOE", CoreUiR.drawable.host_icon_voe),
    SupportedHostBadge("Pixeldrain", "Pixeldrain", CoreUiR.drawable.host_icon_pixeldrain),
    SupportedHostBadge("MediaFire", "MediaFire", CoreUiR.drawable.host_icon_mediafire),
    SupportedHostBadge("StreamWish", "StreamWish", CoreUiR.drawable.host_icon_streamwish),
    SupportedHostBadge("MixDrop", "MixDrop", CoreUiR.drawable.host_icon_mixdrop),
    SupportedHostBadge("Vidara", "Vidara", CoreUiR.drawable.host_icon_vidara),
    SupportedHostBadge("Vidoza", "Vidoza", CoreUiR.drawable.host_icon_vidoza),
    SupportedHostBadge("Mp4Upload", "Mp4Upload", CoreUiR.drawable.host_icon_mp4upload),
    SupportedHostBadge("Google Drive", "Google Drive", CoreUiR.drawable.host_icon_gdrive),
    SupportedHostBadge("Dropbox", "Dropbox", CoreUiR.drawable.host_icon_dropbox),
    SupportedHostBadge("Archive.org", "Archive.org", CoreUiR.drawable.host_icon_archiveorg),
    SupportedHostBadge("OK.ru", "OK.ru", CoreUiR.drawable.host_icon_okru),
    SupportedHostBadge("VK Video", "VK Video", CoreUiR.drawable.host_icon_vk),
    SupportedHostBadge("Mail.ru", "Mail.ru", CoreUiR.drawable.host_icon_mailru),
    SupportedHostBadge("Vidmoly", "Vidmoly", CoreUiR.drawable.host_icon_vidmoly),
    SupportedHostBadge("Uqload", "Uqload", CoreUiR.drawable.host_icon_uqload),
    SupportedHostBadge("Sendvid", "Sendvid", CoreUiR.drawable.host_icon_sendvid),
    SupportedHostBadge("YourUpload", "YourUpload", CoreUiR.drawable.host_icon_yourupload),
    SupportedHostBadge("Fireload", "Fireload", CoreUiR.drawable.host_icon_fireload),
    SupportedHostBadge("Hexload", "Hexload", CoreUiR.drawable.host_icon_hexload),
    SupportedHostBadge("1CloudFile", "1CloudFile", CoreUiR.drawable.host_icon_onecloudfile),
    SupportedHostBadge("RPMStream", "RPMStream", null),
    SupportedHostBadge("Savefiles", "Savefiles", CoreUiR.drawable.host_icon_savefiles),
    SupportedHostBadge("Vimeos", "Vimeos", CoreUiR.drawable.host_icon_vimeos),
    SupportedHostBadge("Instagram", "Instagram", CoreUiR.drawable.host_icon_instagram),
    SupportedHostBadge("TikTok", "TikTok", CoreUiR.drawable.host_icon_tiktok),
    SupportedHostBadge("X / Twitter", "X / Twitter", CoreUiR.drawable.host_icon_xtwitter),
    SupportedHostBadge("Facebook", "Facebook", CoreUiR.drawable.host_icon_facebook),
    SupportedHostBadge("Reddit", "Reddit", CoreUiR.drawable.host_icon_reddit),
    SupportedHostBadge("Dailymotion", "Dailymotion", CoreUiR.drawable.host_icon_dailymotion),
    SupportedHostBadge("Vimeo", "Vimeo", CoreUiR.drawable.host_icon_vimeo),
    SupportedHostBadge("Bilibili", "Bilibili", CoreUiR.drawable.host_icon_bilibili),
    SupportedHostBadge("Twitch", "Twitch", CoreUiR.drawable.host_icon_twitch),
    SupportedHostBadge("Streamable", "Streamable", CoreUiR.drawable.host_icon_streamable),
    SupportedHostBadge("HLS .m3u8", "HLS", null),
    SupportedHostBadge("MP4", "MP4", null),
    SupportedHostBadge("MKV", "MKV", null),
)

private fun hostIconForKey(key: String): Int? =
    SUPPORTED_HOST_BADGES.firstOrNull { it.filterKey.equals(key, ignoreCase = true) }?.iconRes

private val ACTIVE_EXTRACTION_HOST_COUNT: Int =
    StreamHostKind.entries.count { it.supportsExtraction && it != StreamHostKind.GENERIC_WEB }

private enum class NetworkStreamTab {
    STREAM,
    SEARCH,
    LIBRARY,
    HEADERS,
}

private enum class StreamLibraryFilter {
    ALL,
    DOWNLOADS,
    FAVORITES,
}

private data class NetworkStreamDescriptor(
    val badge: String,
    val isPlayable: Boolean,
    val hostKind: StreamHostKind,
)

private data class PendingDownloadTarget(
    val pageUrl: String,
    val source: ResolvedStreamSource?,
    val title: String?,
)

/**
 * Resolved stream payload passed into PlayerActivity with required CDN HTTP headers (`Referer`,
 * `User-Agent`, `Cookie`), extracted title/subtitles, and per-stream hardware-accel preference.
 */
data class NetworkStreamPlayPayload(
    val url: String,
    val title: String? = null,
    val headers: Map<String, String> = emptyMap(),
    val subtitleUrls: List<String> = emptyList(),
    val hwAccelEnabled: Boolean = true,
)

/**
 * Shared launcher that starts Krypton Player directly with optional `Referer`/`User-Agent`/`Cookie`
 * headers, subtitles, and hardware acceleration override attached to the Intent extras.
 */
fun launchNetworkStreamIntent(
    context: Context,
    payload: NetworkStreamPlayPayload,
) {
    val normalized = StreamHostDetector.normalizeUrl(payload.url)
    if (!isValidPlayableUri(normalized)) {
        Toast.makeText(context, "Enter a valid stream URL", Toast.LENGTH_SHORT).show()
        return
    }
    val lower = normalized.lowercase(Locale.US)
    if (lower.startsWith("http://") || lower.startsWith("https://")) {
        val threat = StreamSecurityGuard.inspectRequestUrl(normalized, blockPrivateNetwork = false)
        if (threat.isBlocked) {
            Toast.makeText(context, threat.reason ?: "Blocked unsafe URL", Toast.LENGTH_SHORT).show()
            return
        }
    }
    val parsedUri = Uri.parse(normalized)
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(parsedUri, "video/*")
        component = ComponentName(context.packageName, "dev.roxy.kryptonplayer.feature.player.PlayerActivity")
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        payload.title?.takeIf { it.isNotBlank() }?.let {
            putExtra(PlaybackIntentExtras.EXTRA_TITLE, it)
        }
        if (payload.headers.isNotEmpty()) {
            putExtra(
                PlaybackIntentExtras.EXTRA_HEADERS,
                PlaybackIntentExtras.toHeaderArray(payload.headers),
            )
        }
        if (payload.subtitleUrls.isNotEmpty()) {
            putParcelableArrayListExtra(
                PlaybackIntentExtras.EXTRA_SUBS,
                ArrayList(payload.subtitleUrls.map(Uri::parse)),
            )
        }
        if (!payload.hwAccelEnabled) {
            putExtra(PlaybackIntentExtras.EXTRA_HW_ACCEL, false)
        }
    }
    runCatching {
        context.startActivity(intent)
    }.onFailure {
        val fallbackIntent = Intent(Intent.ACTION_VIEW, parsedUri).apply {
            setDataAndType(parsedUri, "video/*")
            setPackage(context.packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            payload.title?.takeIf { it.isNotBlank() }?.let {
                putExtra(PlaybackIntentExtras.EXTRA_TITLE, it)
            }
            if (payload.headers.isNotEmpty()) {
                putExtra(
                    PlaybackIntentExtras.EXTRA_HEADERS,
                    PlaybackIntentExtras.toHeaderArray(payload.headers),
                )
            }
            if (!payload.hwAccelEnabled) {
                putExtra(PlaybackIntentExtras.EXTRA_HW_ACCEL, false)
            }
        }
        runCatching { context.startActivity(fallbackIntent) }
            .onFailure {
                Toast.makeText(context, "Could not open stream", Toast.LENGTH_SHORT).show()
            }
    }
}

/**
 * Glass Network Stream button matching the top bar aesthetic.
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
 * Full-screen atmospheric Network Stream experience implementing the 4-tab layout:
 * - **Stream Home**: Full-bleed hero backdrop, horizontal snap URL composer + supported hosters
 *   cards, live active download strip, and 3-row-per-column horizontal snap **Recent played** list.
 * - **Search & Protocols**: Live search and protocol/host filter chips over real recent streams.
 * - **Stream Library**: Segmented All / Downloads / Favorites views with real In-App & Local Storage downloads.
 * - **Stream Engine & Headers**: Persisted custom `Referer` / `User-Agent` headers, auto-resolve toggle,
 *   and hardware acceleration toggle wired directly to the resolver, downloader, and libmpv player.
 */
@Composable
fun MochyNetworkStreamSheet(
    onDismiss: () -> Unit,
    onPlayStream: (String) -> Unit,
    initialUrl: String = "",
    onPlayResolvedStream: ((NetworkStreamPlayPayload) -> Unit)? = null,
    onProfileClick: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val appContext = remember(context) { context.applicationContext }
    val profilePrefs = remember(appContext) {
        appContext.getSharedPreferences("krypton_profile_prefs", Context.MODE_PRIVATE)
    }
    var profilePicUri by remember(profilePrefs) {
        mutableStateOf(profilePrefs.getString("profile_pic_uri", null))
    }
    DisposableEffect(profilePrefs) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
            if (key == "profile_pic_uri") {
                profilePicUri = prefs.getString("profile_pic_uri", null)
            }
        }
        profilePrefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose {
            profilePrefs.unregisterOnSharedPreferenceChangeListener(listener)
        }
    }
    val scope = rememberCoroutineScope()
    val resolver = remember { NetworkStreamHostResolver.shared }
    val downloads by NetworkStreamDownloader.downloads.collectAsState()
    val haptics = LocalMochyHaptics.current
    val playbackController = LocalPlaybackController.current
    val playbackStateFlow = remember(playbackController) {
        playbackController?.state ?: MutableStateFlow(PlaybackStateSnapshot())
    }
    val playbackSnapshot by playbackStateFlow.collectAsState()
    val urlFocusRequester = remember { FocusRequester() }

    var activeTab by rememberSaveable { mutableStateOf(NetworkStreamTab.STREAM) }
    var url by rememberSaveable(initialUrl) { mutableStateOf(initialUrl) }
    var clipboardUrl by remember { mutableStateOf<String?>(null) }
    var isResolving by remember { mutableStateOf(false) }
    var resolvedResult by remember { mutableStateOf<ResolvedStreamResult?>(null) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var pendingDownload by remember { mutableStateOf<PendingDownloadTarget?>(null) }
    var menuEntry by remember { mutableStateOf<NetworkStreamHistoryEntry?>(null) }
    var showClearConfirm by remember { mutableStateOf(false) }
    var showWebViewSniffer by remember { mutableStateOf(false) }
    var activeM3uPlaylist by remember { mutableStateOf<M3uPlaylist?>(null) }
    var activeOpenDir by remember { mutableStateOf<OpenDirectoryListing?>(null) }
    var openDirHistory by remember { mutableStateOf<List<OpenDirectoryListing>>(emptyList()) }
    var openDirLoading by remember { mutableStateOf(false) }
    var recentEntries by remember { mutableStateOf<List<NetworkStreamHistoryEntry>>(emptyList()) }
    var engineConfig by remember { mutableStateOf(NetworkStreamEngineConfig()) }
    val aliasStatus by DynamicHostRegistry.status.collectAsState()
    val morph = remember { Animatable(0f) }
    var isClosing by remember { mutableStateOf(false) }
    val anchorRect = remember { NetworkStreamLaunchAnchor.boundsInWindow }
    val anchorCornerRadius = remember { NetworkStreamLaunchAnchor.cornerRadius }
    DisposableEffect(Unit) {
        onDispose { NetworkStreamLaunchAnchor.clear() }
    }

    // Search & Library filters
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var protocolFilter by rememberSaveable { mutableStateOf("ALL") }
    var libraryFilter by rememberSaveable { mutableStateOf(StreamLibraryFilter.ALL) }

    // Draft header fields inside Engine tab
    var draftReferer by rememberSaveable { mutableStateOf("") }
    var draftUserAgent by rememberSaveable { mutableStateOf("") }
    var draftCookie by rememberSaveable { mutableStateOf("") }
    var draftOrigin by rememberSaveable { mutableStateOf("") }
    var draftAuth by rememberSaveable { mutableStateOf("") }
    var draftExtraHeadersText by rememberSaveable { mutableStateOf("") }
    var draftSubtitleUrl by rememberSaveable { mutableStateOf("") }
    var draftAliasesUrl by rememberSaveable { mutableStateOf("") }

    // In-window floating toast pill
    var toastMessage by remember { mutableStateOf<String?>(null) }
    var toastSeq by remember { mutableStateOf(0) }

    fun showToastPill(message: String) {
        toastMessage = message
        toastSeq += 1
    }

    LaunchedEffect(toastSeq) {
        if (toastMessage == null) return@LaunchedEffect
        delay(2400L)
        toastMessage = null
    }

    LaunchedEffect(Unit) {
        launch {
            morph.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = MochyContainerMotion.ContainerOpenDamping,
                    stiffness = MochyContainerMotion.ContainerOpenStiffness,
                    visibilityThreshold = 0.001f,
                ),
            )
        }
        clipboardUrl = readClipboardStreamUrl(appContext)
        NetworkStreamDownloader.ensureSavedInAppLoaded(appContext)
        DynamicHostRegistry.ensureLoaded(appContext)
        val loadedHistory = withContext(Dispatchers.IO) {
            NetworkStreamHistoryStore.loadRoomFirst(appContext)
        }
        val loadedEngine = withContext(Dispatchers.IO) {
            NetworkStreamEngineStore.loadRoomFirst(appContext)
        }
        recentEntries = loadedHistory
        engineConfig = loadedEngine
        draftReferer = loadedEngine.customReferer
        draftUserAgent = loadedEngine.customUserAgent
        draftCookie = loadedEngine.customCookie
        draftOrigin = loadedEngine.customOrigin
        draftAuth = loadedEngine.customAuth
        draftExtraHeadersText = loadedEngine.extraHeaders.entries.joinToString("\n") { "${it.key}: ${it.value}" }
        draftAliasesUrl = loadedEngine.remoteAliasesUrl
        if (loadedEngine.remoteAliasesUrl.isNotBlank()) {
            scope.launch {
                DynamicHostRegistry.syncFromUrl(appContext, loadedEngine.remoteAliasesUrl, force = false)
            }
        }
    }

    // Reconcile In-App download badges & extract thumbnails as downloads finish
    val completedInAppSignature = remember(downloads) {
        downloads
            .filter {
                it.destination == NetworkDownloadDestination.IN_APP_CACHE &&
                    it.status == NetworkDownloadStatus.COMPLETED
            }
            .joinToString("|") { "${it.fileName}:${it.sourceUrl}" }
    }
    LaunchedEffect(completedInAppSignature) {
        if (completedInAppSignature.isBlank()) return@LaunchedEffect
        val refreshed = withContext(Dispatchers.IO) {
            val completedItems = NetworkStreamDownloader.downloads.value.filter {
                it.destination == NetworkDownloadDestination.IN_APP_CACHE &&
                    it.status == NetworkDownloadStatus.COMPLETED
            }
            completedItems.forEach { dl ->
                val localUri = dl.localUriString
                val sourceKey = dl.sourceUrl.takeIf { it.isNotBlank() } ?: localUri.orEmpty()
                if (!localUri.isNullOrBlank() && sourceKey.isNotBlank()) {
                    val extracted = NetworkStreamThumbnailCache.extractFromLocalFile(
                        context = appContext,
                        urlKey = sourceKey,
                        localPathOrUri = localUri,
                    )
                    if (extracted != null && dl.sourceUrl.isNotBlank()) {
                        NetworkStreamHistoryStore.updateThumbnail(
                            context = appContext,
                            url = dl.sourceUrl,
                            thumbnailPath = extracted.path,
                            durationMs = extracted.durationMs,
                        )
                    }
                }
            }
            NetworkStreamHistoryStore.load(appContext)
        }
        recentEntries = refreshed
    }

    val descriptor = remember(url) { detectNetworkStreamInfo(url) }
    val currentClipboardUrl = clipboardUrl
    val showClipboardSuggestion = currentClipboardUrl != null && !currentClipboardUrl.equals(url.trim(), ignoreCase = true)

    val heroEntry = remember(recentEntries, url) {
        val cleaned = if (url.isNotBlank()) normalizeStreamInput(url) else ""
        if (cleaned.isNotEmpty()) {
            recentEntries.firstOrNull { it.url.equals(cleaned, ignoreCase = true) }
                ?: recentEntries.firstOrNull { !it.thumbnailUrl.isNullOrBlank() }
                ?: recentEntries.firstOrNull()
        } else {
            recentEntries.firstOrNull { !it.thumbnailUrl.isNullOrBlank() }
                ?: recentEntries.firstOrNull()
        }
    }

    val currentResolved = resolvedResult
    val heroThumbnailRef = remember(currentResolved, heroEntry) {
        val resolvedSafe = currentResolved?.thumbnailUrl?.let(NetworkStreamThumbnailCache::sanitizeRemoteImageUrl)
        resolvedSafe ?: heroEntry?.thumbnailUrl
    }

    val activePlaybackItem = playbackSnapshot.currentItem
    val showMiniPlayer = activePlaybackItem != null && !playbackSnapshot.isIdle && !playbackSnapshot.isEnded
    val activePlayingUri = activePlaybackItem?.uri?.toString()

    fun clearResolutionState() {
        isResolving = false
        resolvedResult = null
        statusMessage = null
    }

    fun dispatchPlayback(
        rawPageUrl: String,
        hostKind: StreamHostKind,
        source: ResolvedStreamSource?,
        resolvedTitle: String?,
        resolvedThumbUrl: String?,
        subtitles: List<String>,
    ) {
        val safeThumb = NetworkStreamThumbnailCache.sanitizeRemoteImageUrl(resolvedThumbUrl)
        val normalizedPage = normalizeStreamInput(rawPageUrl)
        val displayHost = deriveHostLabel(normalizedPage, hostKind)
        val formatHint = deriveFormatHint(
            url = source?.url ?: normalizedPage,
            hostKind = hostKind,
            isHls = source?.isHls == true,
            isDash = source?.isDash == true,
        )
        val customHeaders = engineConfig.toSafeHeadersMap()
        val effectiveHeaders = if (source != null) source.headers else customHeaders
        val manualSub = draftSubtitleUrl.trim().takeIf {
            (it.startsWith("http://", true) || it.startsWith("https://", true)) &&
                !StreamSecurityGuard.inspectRequestUrl(it, blockPrivateNetwork = false).isBlocked
        }
        val mergedSubtitles = (subtitles + listOfNotNull(manualSub)).distinct()
        NetworkStreamHistoryStore.recordAndExtractAsync(
            context = appContext,
            url = normalizedPage,
            title = resolvedTitle,
            hostLabel = displayHost,
            thumbnailUrl = safeThumb,
            formatHint = formatHint,
            qualityLabel = source?.qualityLabel,
            savedHeaders = effectiveHeaders,
            savedSubtitles = mergedSubtitles,
            extractDirectPlayUrl = source?.url,
            extractHeaders = effectiveHeaders,
        )

        // Keep Network Stream open beneath PlayerActivity so returning from playback lands back here.
        val payload = NetworkStreamPlayPayload(
            url = source?.url ?: normalizedPage,
            title = resolvedTitle,
            headers = effectiveHeaders,
            subtitleUrls = mergedSubtitles,
            hwAccelEnabled = engineConfig.hwAccelEnabled,
        )
        val hasCustomExtras = payload.headers.isNotEmpty() ||
            !payload.title.isNullOrBlank() ||
            payload.subtitleUrls.isNotEmpty() ||
            !payload.hwAccelEnabled
        if (onPlayResolvedStream != null) {
            onPlayResolvedStream(payload)
        } else if (hasCustomExtras || payload.url != normalizedPage) {
            launchNetworkStreamIntent(context, payload)
        } else {
            onPlayStream(payload.url)
        }
    }

    fun applySmartPaste(rawInput: String): String {
        val parsed = SmartStreamInputParser.parse(rawInput)
        if (parsed.hasExtractedHeaders) {
            val next = engineConfig.copy(
                customReferer = if (parsed.referer.isNotBlank()) NetworkStreamEngineStore.sanitizeReferer(parsed.referer) else engineConfig.customReferer,
                customUserAgent = if (parsed.userAgent.isNotBlank()) NetworkStreamEngineStore.sanitizeUserAgent(parsed.userAgent) else engineConfig.customUserAgent,
                customCookie = if (parsed.cookie.isNotBlank()) NetworkStreamEngineStore.sanitizeHeaderValue(parsed.cookie, 4096) else engineConfig.customCookie,
                customOrigin = if (parsed.origin.isNotBlank()) NetworkStreamEngineStore.sanitizeReferer(parsed.origin) else engineConfig.customOrigin,
                customAuth = if (parsed.authorization.isNotBlank()) NetworkStreamEngineStore.sanitizeHeaderValue(parsed.authorization, 1024) else engineConfig.customAuth,
                extraHeaders = if (parsed.extraHeaders.isNotEmpty()) engineConfig.extraHeaders + parsed.extraHeaders else engineConfig.extraHeaders,
            )
            engineConfig = next
            draftReferer = next.customReferer
            draftUserAgent = next.customUserAgent
            draftCookie = next.customCookie
            draftOrigin = next.customOrigin
            draftAuth = next.customAuth
            draftExtraHeadersText = next.extraHeaders.entries.joinToString("\n") { "${it.key}: ${it.value}" }
            scope.launch {
                withContext(Dispatchers.IO) {
                    NetworkStreamEngineStore.saveRoom(appContext, next)
                }
            }
            val label = if (parsed.detectedFormat == "curl") "cURL" else "pipe"
            showToastPill("Parsed $label link + headers")
        }
        val baseUrl = parsed.url.ifBlank { rawInput.trim() }
        if (!parsed.hasExtractedHeaders && !isValidPlayableUri(baseUrl)) {
            extractFirstPlayableUrl(baseUrl)?.let { return it }
        }
        return baseUrl
    }

    fun startResolve(
        rawInput: String,
        autoPlayOnSuccess: Boolean,
        downloadDestinationOnSuccess: NetworkDownloadDestination? = null,
        overrideHeaders: Map<String, String> = emptyMap(),
        overrideSubtitles: List<String> = emptyList(),
    ) {
        val smartCleaned = applySmartPaste(rawInput)
        val cleaned = normalizeStreamInput(smartCleaned)
        if (!detectNetworkStreamInfo(cleaned).isPlayable) {
            haptics.play(HapticCue.REJECT)
            showToastPill("Enter a valid stream URL")
            return
        }
        val lowerCleaned = cleaned.lowercase(Locale.US)
        if (lowerCleaned.startsWith("http://") || lowerCleaned.startsWith("https://")) {
            val threat = StreamSecurityGuard.inspectRequestUrl(cleaned, blockPrivateNetwork = false)
            if (threat.isBlocked) {
                haptics.play(HapticCue.REJECT)
                clearResolutionState()
                statusMessage = threat.reason ?: "Blocked unsafe URL"
                return
            }
        }
        val detectedKind = StreamHostDetector.detectHostKind(cleaned)
        val isHttpScheme = lowerCleaned.startsWith("http://") || lowerCleaned.startsWith("https://")
        if (downloadDestinationOnSuccess != null && !isHttpScheme) {
            haptics.play(HapticCue.REJECT)
            showToastPill("Only HTTP/HTTPS streams can be downloaded")
            return
        }
        if (!detectedKind.supportsExtraction && !isHttpScheme && autoPlayOnSuccess) {
            haptics.play(HapticCue.PLAY)
            dispatchPlayback(
                rawPageUrl = cleaned,
                hostKind = detectedKind,
                source = null,
                resolvedTitle = null,
                resolvedThumbUrl = null,
                subtitles = emptyList(),
            )
            return
        }

        haptics.play(HapticCue.TAP)
        clearResolutionState()
        isResolving = true
        statusMessage = if (detectedKind == StreamHostKind.DIRECT) {
            "Checking stream..."
        } else {
            "Extracting from ${detectedKind.displayName}..."
        }

        val currentEngine = engineConfig
        val customHeaders = currentEngine.toSafeHeadersMap() + overrideHeaders

        scope.launch {
            // Check for multi-channel IPTV .m3u / .m3u8 playlists before single-video resolution
            if (isHttpScheme && downloadDestinationOnSuccess == null) {
                val lowerUrl = cleaned.lowercase(Locale.US)
                val pathOnly = lowerUrl.substringBefore('?').substringBefore('#')
                if (pathOnly.endsWith(".m3u") || pathOnly.endsWith(".m3u8") || "playlist" in lowerUrl) {
                    val m3u = M3uPlaylistParser.fetchAndParse(cleaned, customHeaders)
                    if (m3u != null && m3u.channels.size > 1) {
                        isResolving = false
                        statusMessage = null
                        activeM3uPlaylist = m3u
                        showToastPill("Loaded ${m3u.channels.size} channels")
                        return@launch
                    }
                }
            }

            val result = resolver.resolve(
                rawUrl = cleaned,
                customHeaders = customHeaders,
                autoResolveHosters = currentEngine.autoResolveHosters,
                enableMirrorRace = currentEngine.mirrorRaceEnabled,
            )
            val resolvedSources = result.sources
            val resolvedTitle = result.title
            val resolvedThumb = result.thumbnailUrl
            val resolvedHostKind = result.hostKind
            val resolvedDiagnostic = result.diagnosticMessage
            val subUrls = (result.subtitles.map { it.url } + overrideSubtitles).distinct()

            isResolving = false
            resolvedResult = result

            if (resolvedSources.isNotEmpty()) {
                statusMessage = null
                if (downloadDestinationOnSuccess != null) {
                    val primary = resolvedSources.first()
                    NetworkStreamDownloader.startDownload(
                        context = appContext,
                        source = primary,
                        title = resolvedTitle,
                        destination = downloadDestinationOnSuccess,
                        originalPageUrl = cleaned,
                    )
                    val safeThumb = NetworkStreamThumbnailCache.sanitizeRemoteImageUrl(resolvedThumb)
                    val updatedHistory = withContext(Dispatchers.IO) {
                        NetworkStreamHistoryStore.record(
                            context = appContext,
                            url = cleaned,
                            title = resolvedTitle,
                            hostLabel = deriveHostLabel(cleaned, resolvedHostKind),
                            thumbnailUrl = safeThumb,
                            formatHint = deriveFormatHint(
                                url = primary.url,
                                hostKind = resolvedHostKind,
                                isHls = primary.isHls,
                                isDash = primary.isDash,
                            ),
                            qualityLabel = primary.qualityLabel,
                        )
                    }
                    recentEntries = updatedHistory
                    if (safeThumb == null) {
                        NetworkStreamThumbnailCache.scheduleExtractionForPlayedStream(
                            context = appContext,
                            historyUrl = cleaned,
                            directPlayUrl = primary.url,
                            headers = primary.headers,
                        )
                    }
                    showToastPill("Downloading to ${downloadDestinationOnSuccess.label}")
                } else {
                    val isMultiFileCloudFolder = resolvedSources.size > 1 &&
                        (resolvedHostKind == StreamHostKind.GOFILE || resolvedHostKind == StreamHostKind.PIXELDRAIN)
                    if (autoPlayOnSuccess && !isMultiFileCloudFolder) {
                        dispatchPlayback(
                            rawPageUrl = cleaned,
                            hostKind = resolvedHostKind,
                            source = resolvedSources.first(),
                            resolvedTitle = resolvedTitle,
                            resolvedThumbUrl = resolvedThumb,
                            subtitles = subUrls,
                        )
                    } else if (isMultiFileCloudFolder) {
                        activeTab = NetworkStreamTab.STREAM
                        showToastPill("${resolvedSources.size} playable files found")
                    }
                }
            } else {
                // Fallback: auto-detect Apache / nginx / Caddy `Index of /...` open directories
                val openDir = if (isHttpScheme && downloadDestinationOnSuccess == null) {
                    OpenDirectoryParser.fetchAndParse(cleaned, customHeaders)
                } else {
                    null
                }
                if (openDir != null) {
                    statusMessage = null
                    openDirHistory = emptyList()
                    activeOpenDir = openDir
                    showToastPill("Opened folder (${openDir.videoCount} videos)")
                    return@launch
                }
                haptics.play(HapticCue.REJECT)
                statusMessage = if (result.needsBrowserSniff && currentEngine.autoSniffOnFail) {
                    (resolvedDiagnostic ?: "No direct stream found") + " — tap Sniff to capture in browser"
                } else {
                    resolvedDiagnostic ?: "No playable stream found"
                }
            }
        }
    }

    fun queueUrlToRecent(rawInput: String) {
        val cleaned = normalizeStreamInput(rawInput)
        if (!detectNetworkStreamInfo(cleaned).isPlayable) {
            haptics.play(HapticCue.REJECT)
            showToastPill("Paste a valid stream URL first")
            runCatching { urlFocusRequester.requestFocus() }
            return
        }
        val lowerCleaned = cleaned.lowercase(Locale.US)
        if (lowerCleaned.startsWith("http://") || lowerCleaned.startsWith("https://")) {
            val threat = StreamSecurityGuard.inspectRequestUrl(cleaned, blockPrivateNetwork = false)
            if (threat.isBlocked) {
                haptics.play(HapticCue.REJECT)
                showToastPill(threat.reason ?: "Blocked unsafe URL")
                return
            }
        }
        val hostKind = StreamHostDetector.detectHostKind(cleaned)
        haptics.play(HapticCue.CONFIRM)
        scope.launch {
            val updated = withContext(Dispatchers.IO) {
                NetworkStreamHistoryStore.record(
                    context = appContext,
                    url = cleaned,
                    hostLabel = deriveHostLabel(cleaned, hostKind),
                    formatHint = deriveFormatHint(cleaned, hostKind),
                )
            }
            recentEntries = updated
            val label = updated.firstOrNull()?.title ?: "stream"
            showToastPill("Added \"$label\" to Recent played")
            NetworkStreamThumbnailCache.scheduleExtractionForPlayedStream(
                context = appContext,
                historyUrl = cleaned,
                directPlayUrl = if (hostKind == StreamHostKind.DIRECT) cleaned else null,
                headers = engineConfig.toSafeHeadersMap(),
            )
        }
    }

    fun toggleFavoriteEntry(entry: NetworkStreamHistoryEntry) {
        val willFav = !entry.isFavorite
        haptics.play(if (willFav) HapticCue.LIKE else HapticCue.UNLIKE)
        recentEntries = recentEntries.map {
            if (it.url == entry.url) it.copy(isFavorite = willFav) else it
        }
        scope.launch {
            val updated = withContext(Dispatchers.IO) {
                NetworkStreamHistoryStore.toggleFavorite(appContext, entry.url)
            }
            recentEntries = updated
        }
        showToastPill(if (willFav) "Saved to Favorites" else "Removed from Favorites")
    }

    fun openDownloadDialog(pageUrl: String, source: ResolvedStreamSource?, title: String?) {
        val cleaned = normalizeStreamInput(pageUrl)
        if (!detectNetworkStreamInfo(cleaned).isPlayable) {
            haptics.play(HapticCue.REJECT)
            showToastPill("Enter a valid stream URL")
            return
        }
        haptics.play(HapticCue.SHEET_OPEN)
        pendingDownload = PendingDownloadTarget(
            pageUrl = cleaned,
            source = source,
            title = title,
        )
    }

    fun dismissWithMorph() {
        if (isClosing) return
        isClosing = true
        scope.launch {
            morph.animateTo(
                targetValue = 0f,
                animationSpec = tween(
                    durationMillis = MochyContainerMotion.ContainerCloseMillis,
                    easing = MochyContainerMotion.ContainerCloseEasing,
                ),
            )
            NetworkStreamLaunchAnchor.clear()
            onDismiss()
        }
    }

    Dialog(
        onDismissRequest = {
            when {
                menuEntry != null -> menuEntry = null
                activeTab != NetworkStreamTab.STREAM -> activeTab = NetworkStreamTab.STREAM
                else -> dismissWithMorph()
            }
        },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnClickOutside = false,
        ),
    ) {
        val dialogView = LocalView.current
        SideEffect {
            val win = (dialogView.parent as? DialogWindowProvider)?.window
            win?.setDimAmount(0f)
        }
        BackHandler {
            when {
                menuEntry != null -> {
                    haptics.play(HapticCue.SHEET_CLOSE)
                    menuEntry = null
                }
                pendingDownload != null -> {
                    haptics.play(HapticCue.SHEET_CLOSE)
                    pendingDownload = null
                }
                showClearConfirm -> showClearConfirm = false
                activeTab != NetworkStreamTab.STREAM -> {
                    haptics.play(HapticCue.TICK)
                    activeTab = NetworkStreamTab.STREAM
                }
                else -> dismissWithMorph()
            }
        }

        val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val activeDownloads = remember(downloads) {
            downloads.filter {
                it.status == NetworkDownloadStatus.DOWNLOADING || it.status == NetworkDownloadStatus.PAUSED
            }
        }
        val favoritesCount = remember(recentEntries) { recentEntries.count { it.isFavorite } }
        val bottomContentPadding = if (showMiniPlayer) 174.dp else 102.dp
        val density = LocalDensity.current
        var windowSize by remember { mutableStateOf(IntSize.Zero) }
        val startCornerPx = with(density) { anchorCornerRadius.toPx() }
        val fallbackOffsetPx = with(density) { 42.dp.toPx() }
        val fallbackCornerPx = with(density) { 28.dp.toPx() }
        val swipeOffsetX = remember { Animatable(0f) }
        var passedSwipeThreshold by remember { mutableStateOf(false) }
        val edgeZonePx = with(density) { 28.dp.toPx() }
        val minSwipePx = with(density) { 88.dp.toPx() }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { windowSize = it },
            contentAlignment = Alignment.TopCenter,
        ) {
            // Receding black dim synced to the morphing window open/close clock
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val p = morph.value.coerceIn(0f, 1f)
                        val w = windowSize.width.toFloat().coerceAtLeast(1f)
                        val swipeProgress = (swipeOffsetX.value / w).coerceIn(0f, 1f)
                        alpha = (p * 0.58f) * (1f - swipeProgress * 0.45f)
                    }
                    .background(Color.Black),
            )

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val p = morph.value.coerceIn(0f, 1f)
                        val w = windowSize.width.toFloat()
                        val h = windowSize.height.toFloat()
                        val dragPx = swipeOffsetX.value.coerceAtLeast(0f)
                        val swipeProgress = if (w > 1f) (dragPx / w).coerceIn(0f, 1f) else 0f
                        if (anchorRect != null && w > 1f && h > 1f) {
                            val startSx = (anchorRect.width / w).coerceIn(0.08f, 1f)
                            val startSy = (anchorRect.height / h).coerceIn(0.06f, 1f)
                            val startTx = anchorRect.center.x - w / 2f
                            val startTy = anchorRect.center.y - h / 2f
                            scaleX = startSx + (1f - startSx) * p
                            scaleY = startSy + (1f - startSy) * p
                            translationX = startTx * (1f - p) + dragPx
                            translationY = startTy * (1f - p)
                            val cornerPx = startCornerPx * (1f - p)
                            shape = RoundedCornerShape(cornerPx)
                            clip = p < 0.995f
                            alpha = (p / 0.14f).coerceIn(0f, 1f) * (1f - swipeProgress * 0.14f)
                        } else {
                            val s = 0.88f + 0.12f * p
                            scaleX = s
                            scaleY = s
                            translationX = dragPx
                            translationY = fallbackOffsetPx * (1f - p)
                            shape = RoundedCornerShape(fallbackCornerPx * (1f - p))
                            clip = p < 0.995f
                            alpha = (p / 0.45f).coerceIn(0f, 1f) * (1f - swipeProgress * 0.14f)
                        }
                        if (dragPx > 1f) {
                            shadowElevation = 24f * (1f - swipeProgress * 0.4f)
                        }
                        renderEffect = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S && swipeProgress > 0.005f) {
                            createNetworkSwipeBlurEffect(swipeProgress * 10f)
                        } else {
                            null
                        }
                    }
                    .background(NS_STAGE_BG),
                contentAlignment = Alignment.TopCenter,
            ) {
                // Subtle ambient backdrop blur on wide screens/tablets
                if (!heroThumbnailRef.isNullOrBlank()) {
                    StreamBackdropImage(
                        thumbnailRef = heroThumbnailRef,
                        modifier = Modifier
                            .fillMaxSize()
                            .alpha(0.22f)
                            .blur(48.dp),
                    )
                }

                // Core mobile-proportioned atmospheric column
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth()
                        .widthIn(max = 520.dp)
                        .background(NS_BG),
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        AnimatedContent(
                            targetState = activeTab,
                            transitionSpec = {
                                (fadeIn(tween(200, easing = MochyMotion.EaseOut)) +
                                    androidx.compose.animation.scaleIn(
                                        animationSpec = tween(200, easing = MochyMotion.EaseOut),
                                        initialScale = 0.985f,
                                    )) togetherWith
                                    (fadeOut(tween(130)) +
                                        androidx.compose.animation.scaleOut(
                                            animationSpec = tween(130),
                                            targetScale = 0.992f,
                                        ))
                            },
                            label = "networkStreamTab",
                            modifier = Modifier.fillMaxSize(),
                        ) { tab ->
                            when (tab) {
                                NetworkStreamTab.STREAM -> {
                                    StreamHomeTab(
                                        statusBarTop = statusBarTop,
                                        bottomPadding = bottomContentPadding,
                                        url = url,
                                        descriptor = descriptor,
                                        clipboardUrl = clipboardUrl,
                                        showClipboardSuggestion = showClipboardSuggestion,
                                        isResolving = isResolving,
                                        statusMessage = statusMessage,
                                        resolvedResult = resolvedResult,
                                        heroEntry = heroEntry,
                                        heroThumbnailRef = heroThumbnailRef,
                                        recentEntries = recentEntries,
                                        activeDownloads = activeDownloads,
                                        activePlayingUri = activePlayingUri,
                                        isCurrentlyPlaying = playbackSnapshot.isPlaying,
                                        profilePicUri = profilePicUri,
                                        subtitleUrlInput = draftSubtitleUrl,
                                        onSubtitleUrlChange = { draftSubtitleUrl = it },
                                        urlFocusRequester = urlFocusRequester,
                                        onBack = {
                                            haptics.play(HapticCue.TAP)
                                            dismissWithMorph()
                                        },
                                        onProfileClick = {
                                            haptics.play(HapticCue.TAP)
                                            if (onProfileClick != null) {
                                                onProfileClick()
                                            } else {
                                                dismissWithMorph()
                                            }
                                        },
                                        onOpenHeadersTab = {
                                            haptics.play(HapticCue.TICK)
                                            activeTab = NetworkStreamTab.HEADERS
                                        },
                                        onOpenLibraryTab = {
                                            haptics.play(HapticCue.TICK)
                                            activeTab = NetworkStreamTab.LIBRARY
                                        },
                                        onSelectProtocolBadge = { filterKey ->
                                            haptics.play(HapticCue.TICK)
                                            protocolFilter = filterKey
                                            activeTab = NetworkStreamTab.SEARCH
                                        },
                                        onUrlChange = { next ->
                                            url = next
                                            clearResolutionState()
                                        },
                                        onUseClipboardSuggestion = { detected ->
                                            haptics.play(HapticCue.TAP)
                                            url = applySmartPaste(detected)
                                            clipboardUrl = null
                                            clearResolutionState()
                                        },
                                        onPasteClick = {
                                            haptics.play(HapticCue.TAP)
                                            val pasted = readClipboardText(appContext)
                                            if (pasted.isNullOrBlank()) {
                                                showToastPill("Clipboard is empty")
                                            } else {
                                                val cleanPasted = applySmartPaste(pasted)
                                                url = cleanPasted
                                                clipboardUrl = null
                                                clearResolutionState()
                                                if (cleanPasted == pasted.trim()) {
                                                    showToastPill("Stream URL pasted from clipboard")
                                                }
                                            }
                                        },
                                        onHeroPlayClick = {
                                            when {
                                                descriptor.isPlayable -> startResolve(url, autoPlayOnSuccess = true)
                                                heroEntry != null -> {
                                                    url = heroEntry.url
                                                    startResolve(heroEntry.url, autoPlayOnSuccess = true)
                                                }
                                                else -> {
                                                    haptics.play(HapticCue.TAP)
                                                    runCatching { urlFocusRequester.requestFocus() }
                                                    showToastPill("Paste a stream URL to begin")
                                                }
                                            }
                                        },
                                        onHeroFavoriteClick = {
                                            val targetEntry = heroEntry
                                            if (targetEntry != null) {
                                                toggleFavoriteEntry(targetEntry)
                                            } else {
                                                showToastPill("Play or add a stream first to favorite it")
                                            }
                                        },
                                        onPlayInput = { startResolve(url, autoPlayOnSuccess = true) },
                                        onRetryResolve = { startResolve(url, autoPlayOnSuccess = false) },
                                        onOpenSniffer = {
                                            haptics.play(HapticCue.SHEET_OPEN)
                                            showWebViewSniffer = true
                                        },
                                        onQueueInput = { queueUrlToRecent(url) },
                                        onDownloadInput = {
                                            val cleaned = normalizeStreamInput(url)
                                            val currentRes = resolvedResult
                                            val isSameResolved = currentRes != null && currentRes.originalUrl == cleaned
                                            openDownloadDialog(
                                                pageUrl = cleaned,
                                                source = if (isSameResolved) currentRes?.sources?.firstOrNull() else null,
                                                title = if (isSameResolved) currentRes?.title else null,
                                            )
                                        },
                                        onPlayResolvedSource = { res, src ->
                                            haptics.play(HapticCue.PLAY)
                                            dispatchPlayback(
                                                rawPageUrl = res.originalUrl,
                                                hostKind = res.hostKind,
                                                source = src,
                                                resolvedTitle = res.title,
                                                resolvedThumbUrl = res.thumbnailUrl,
                                                subtitles = res.subtitles.map { it.url },
                                            )
                                        },
                                        onDownloadResolvedSource = { res, src ->
                                            openDownloadDialog(
                                                pageUrl = res.originalUrl,
                                                source = src,
                                                title = res.title,
                                            )
                                        },
                                        onPlayRecent = { entry ->
                                            url = entry.url
                                            startResolve(
                                                rawInput = entry.url,
                                                autoPlayOnSuccess = true,
                                                overrideHeaders = entry.savedHeaders,
                                                overrideSubtitles = entry.savedSubtitles,
                                            )
                                        },
                                        onOpenRecentMenu = { entry ->
                                            haptics.play(HapticCue.SHEET_OPEN)
                                            menuEntry = entry
                                        },
                                        onClearRecentClick = {
                                            haptics.play(HapticCue.TAP)
                                            showClearConfirm = true
                                        },
                                        onCancelDownload = { id ->
                                            haptics.play(HapticCue.TAP)
                                            NetworkStreamDownloader.cancel(id, appContext)
                                        },
                                        onPauseDownload = { id ->
                                            haptics.play(HapticCue.TAP)
                                            NetworkStreamDownloader.pause(appContext, id)
                                        },
                                        onResumeDownload = { item ->
                                            haptics.play(HapticCue.CONFIRM)
                                            NetworkStreamDownloader.resume(appContext, item.id)
                                        },
                                        onPlayDownloaded = { item ->
                                            val targetUri = item.localUriString ?: return@StreamHomeTab
                                            haptics.play(HapticCue.PLAY)
                                            launchNetworkStreamIntent(
                                                context,
                                                NetworkStreamPlayPayload(
                                                    url = targetUri,
                                                    title = item.title,
                                                    hwAccelEnabled = engineConfig.hwAccelEnabled,
                                                ),
                                            )
                                        },
                                        onDeleteDownload = { item ->
                                            haptics.play(HapticCue.TAP)
                                            NetworkStreamDownloader.remove(appContext, item)
                                            scope.launch {
                                                recentEntries = withContext(Dispatchers.IO) {
                                                    NetworkStreamHistoryStore.load(appContext)
                                                }
                                            }
                                        },
                                        onThumbnailResolved = { entryUrl, thumbPath, durationMs ->
                                            scope.launch {
                                                val updated = withContext(Dispatchers.IO) {
                                                    NetworkStreamHistoryStore.updateThumbnail(
                                                        context = appContext,
                                                        url = entryUrl,
                                                        thumbnailPath = thumbPath,
                                                        durationMs = durationMs,
                                                    )
                                                }
                                                recentEntries = updated
                                            }
                                        },
                                    )
                                }

                                NetworkStreamTab.SEARCH -> {
                                    SearchProtocolsTab(
                                        statusBarTop = statusBarTop,
                                        bottomPadding = bottomContentPadding,
                                        searchQuery = searchQuery,
                                        protocolFilter = protocolFilter,
                                        recentEntries = recentEntries,
                                        onBack = {
                                            haptics.play(HapticCue.TICK)
                                            activeTab = NetworkStreamTab.STREAM
                                        },
                                        onQueryChange = { searchQuery = it },
                                        onProtocolSelect = {
                                            haptics.play(HapticCue.TICK)
                                            protocolFilter = it
                                        },
                                        onPlayEntry = { entry ->
                                            url = entry.url
                                            startResolve(entry.url, autoPlayOnSuccess = true)
                                        },
                                        onOpenMenu = { entry ->
                                            haptics.play(HapticCue.SHEET_OPEN)
                                            menuEntry = entry
                                        },
                                    )
                                }

                                NetworkStreamTab.LIBRARY -> {
                                    StreamLibraryTab(
                                        statusBarTop = statusBarTop,
                                        bottomPadding = bottomContentPadding,
                                        selectedFilter = libraryFilter,
                                        recentEntries = recentEntries,
                                        downloads = downloads,
                                        favoritesCount = favoritesCount,
                                        onBack = {
                                            haptics.play(HapticCue.TICK)
                                            activeTab = NetworkStreamTab.STREAM
                                        },
                                        onFilterSelect = {
                                            haptics.play(HapticCue.TICK)
                                            libraryFilter = it
                                        },
                                        onPlayEntry = { entry ->
                                            url = entry.url
                                            startResolve(entry.url, autoPlayOnSuccess = true)
                                        },
                                        onOpenMenu = { entry ->
                                            haptics.play(HapticCue.SHEET_OPEN)
                                            menuEntry = entry
                                        },
                                        onPlayDownload = { item ->
                                            val targetUri = item.localUriString ?: return@StreamLibraryTab
                                            haptics.play(HapticCue.PLAY)
                                            launchNetworkStreamIntent(
                                                context,
                                                NetworkStreamPlayPayload(
                                                    url = targetUri,
                                                    title = item.title,
                                                    hwAccelEnabled = engineConfig.hwAccelEnabled,
                                                ),
                                            )
                                        },
                                        onCancelDownload = { id ->
                                            haptics.play(HapticCue.TAP)
                                            NetworkStreamDownloader.cancel(id, appContext)
                                        },
                                        onPauseDownload = { id ->
                                            haptics.play(HapticCue.TAP)
                                            NetworkStreamDownloader.pause(appContext, id)
                                        },
                                        onRetryDownload = { item ->
                                            haptics.play(HapticCue.CONFIRM)
                                            if (item.status == NetworkDownloadStatus.PAUSED || item.directUrl.isNotBlank() || item.pageUrl.isNotBlank()) {
                                                NetworkStreamDownloader.resume(appContext, item.id)
                                            } else if (item.sourceUrl.isNotBlank()) {
                                                startResolve(
                                                    rawInput = item.sourceUrl,
                                                    autoPlayOnSuccess = false,
                                                    downloadDestinationOnSuccess = item.destination,
                                                )
                                            }
                                            showToastPill(if (item.status == NetworkDownloadStatus.PAUSED) "Resuming download…" else "Retrying download…")
                                        },
                                        onDeleteDownload = { item ->
                                            haptics.play(HapticCue.TAP)
                                            NetworkStreamDownloader.remove(appContext, item)
                                            scope.launch {
                                                recentEntries = withContext(Dispatchers.IO) {
                                                    NetworkStreamHistoryStore.load(appContext)
                                                }
                                            }
                                        },
                                    )
                                }

                                NetworkStreamTab.HEADERS -> {
                                    StreamEngineHeadersTab(
                                        statusBarTop = statusBarTop,
                                        bottomPadding = bottomContentPadding,
                                        refererInput = draftReferer,
                                        userAgentInput = draftUserAgent,
                                        cookieInput = draftCookie,
                                        originInput = draftOrigin,
                                        authInput = draftAuth,
                                        extraHeadersInput = draftExtraHeadersText,
                                        aliasesUrlInput = draftAliasesUrl,
                                        aliasStatus = aliasStatus,
                                        engineConfig = engineConfig,
                                        onBack = {
                                            haptics.play(HapticCue.TICK)
                                            activeTab = NetworkStreamTab.STREAM
                                        },
                                        onRefererChange = { draftReferer = it },
                                        onUserAgentChange = { draftUserAgent = it },
                                        onCookieChange = { draftCookie = it },
                                        onOriginChange = { draftOrigin = it },
                                        onAuthChange = { draftAuth = it },
                                        onExtraHeadersChange = { draftExtraHeadersText = it },
                                        onAliasesUrlChange = { draftAliasesUrl = it },
                                        onApplyHeaders = {
                                            val rawRef = draftReferer.trim()
                                            val cleanRef = NetworkStreamEngineStore.sanitizeReferer(rawRef)
                                            if (rawRef.isNotEmpty() && cleanRef.isEmpty()) {
                                                haptics.play(HapticCue.REJECT)
                                                showToastPill("Referer must be a safe http:// or https:// URL")
                                                return@StreamEngineHeadersTab
                                            }
                                            val rawOrigin = draftOrigin.trim()
                                            val cleanOrigin = NetworkStreamEngineStore.sanitizeReferer(rawOrigin)
                                            if (rawOrigin.isNotEmpty() && cleanOrigin.isEmpty()) {
                                                haptics.play(HapticCue.REJECT)
                                                showToastPill("Origin must be a safe http:// or https:// URL")
                                                return@StreamEngineHeadersTab
                                            }
                                            val parsedExtras = buildMap<String, String> {
                                                draftExtraHeadersText.lineSequence().forEach { line ->
                                                    val colon = line.indexOf(':')
                                                    if (colon > 0) {
                                                        val k = NetworkStreamEngineStore.sanitizeHeaderKey(line.substring(0, colon))
                                                        val v = NetworkStreamEngineStore.sanitizeHeaderValue(line.substring(colon + 1), 1024)
                                                        if (k.isNotEmpty() && v.isNotEmpty()) put(k, v)
                                                    }
                                                }
                                            }
                                            val next = engineConfig.copy(
                                                customReferer = cleanRef,
                                                customUserAgent = NetworkStreamEngineStore.sanitizeUserAgent(draftUserAgent),
                                                customCookie = NetworkStreamEngineStore.sanitizeHeaderValue(draftCookie, 4096),
                                                customOrigin = cleanOrigin,
                                                customAuth = NetworkStreamEngineStore.sanitizeHeaderValue(draftAuth, 1024),
                                                extraHeaders = parsedExtras,
                                            )
                                            engineConfig = next
                                            draftReferer = next.customReferer
                                            draftUserAgent = next.customUserAgent
                                            draftCookie = next.customCookie
                                            draftOrigin = next.customOrigin
                                            draftAuth = next.customAuth
                                            draftExtraHeadersText = next.extraHeaders.entries.joinToString("\n") { "${it.key}: ${it.value}" }
                                            haptics.play(HapticCue.CONFIRM)
                                            scope.launch {
                                                withContext(Dispatchers.IO) {
                                                    NetworkStreamEngineStore.saveRoom(appContext, next)
                                                }
                                            }
                                            showToastPill("Request headers saved to Room DB")
                                        },
                                        onResetHeaders = {
                                            val next = engineConfig.copy(
                                                customReferer = "",
                                                customUserAgent = "",
                                                customCookie = "",
                                                customOrigin = "",
                                                customAuth = "",
                                                extraHeaders = emptyMap(),
                                            )
                                            engineConfig = next
                                            draftReferer = ""
                                            draftUserAgent = ""
                                            draftCookie = ""
                                            draftOrigin = ""
                                            draftAuth = ""
                                            draftExtraHeadersText = ""
                                            haptics.play(HapticCue.TAP)
                                            scope.launch {
                                                withContext(Dispatchers.IO) {
                                                    NetworkStreamEngineStore.saveRoom(appContext, next)
                                                }
                                            }
                                            showToastPill("Headers reset to defaults")
                                        },
                                        onToggleAutoResolve = { enabled ->
                                            haptics.play(if (enabled) HapticCue.TOGGLE_ON else HapticCue.TOGGLE_OFF)
                                            val next = engineConfig.copy(autoResolveHosters = enabled)
                                            engineConfig = next
                                            scope.launch {
                                                withContext(Dispatchers.IO) {
                                                    NetworkStreamEngineStore.saveRoom(appContext, next)
                                                }
                                            }
                                        },
                                        onToggleHwAccel = { enabled ->
                                            haptics.play(if (enabled) HapticCue.TOGGLE_ON else HapticCue.TOGGLE_OFF)
                                            val next = engineConfig.copy(hwAccelEnabled = enabled)
                                            engineConfig = next
                                            scope.launch {
                                                withContext(Dispatchers.IO) {
                                                    NetworkStreamEngineStore.saveRoom(appContext, next)
                                                }
                                            }
                                        },
                                        onToggleMirrorRace = { enabled ->
                                            haptics.play(if (enabled) HapticCue.TOGGLE_ON else HapticCue.TOGGLE_OFF)
                                            val next = engineConfig.copy(mirrorRaceEnabled = enabled)
                                            engineConfig = next
                                            scope.launch {
                                                withContext(Dispatchers.IO) {
                                                    NetworkStreamEngineStore.saveRoom(appContext, next)
                                                }
                                            }
                                        },
                                        onToggleAutoSniff = { enabled ->
                                            haptics.play(if (enabled) HapticCue.TOGGLE_ON else HapticCue.TOGGLE_OFF)
                                            val next = engineConfig.copy(autoSniffOnFail = enabled)
                                            engineConfig = next
                                            scope.launch {
                                                withContext(Dispatchers.IO) {
                                                    NetworkStreamEngineStore.saveRoom(appContext, next)
                                                }
                                            }
                                        },
                                        onSyncAliases = {
                                            val feed = draftAliasesUrl.trim()
                                            val next = engineConfig.copy(remoteAliasesUrl = feed)
                                            engineConfig = next
                                            haptics.play(HapticCue.TAP)
                                            scope.launch {
                                                withContext(Dispatchers.IO) {
                                                    NetworkStreamEngineStore.saveRoom(appContext, next)
                                                }
                                                val result = DynamicHostRegistry.syncFromUrl(appContext, feed, force = true)
                                                showToastPill(
                                                    result.lastError
                                                        ?: "Synced ${result.aliasCount} host aliases",
                                                )
                                            }
                                        },
                                        onClearAliases = {
                                            DynamicHostRegistry.clearAliases(appContext)
                                            val next = engineConfig.copy(remoteAliasesUrl = "")
                                            engineConfig = next
                                            draftAliasesUrl = ""
                                            haptics.play(HapticCue.TAP)
                                            scope.launch {
                                                withContext(Dispatchers.IO) {
                                                    NetworkStreamEngineStore.saveRoom(appContext, next)
                                                }
                                            }
                                            showToastPill("Dynamic host aliases cleared")
                                        },
                                        onToggleDownloadNotifications = { enabled ->
                                            haptics.play(if (enabled) HapticCue.TOGGLE_ON else HapticCue.TOGGLE_OFF)
                                            val next = engineConfig.copy(downloadNotificationsEnabled = enabled)
                                            engineConfig = next
                                            NetworkStreamDownloader.setNotificationsEnabled(appContext, enabled)
                                            scope.launch {
                                                withContext(Dispatchers.IO) {
                                                    NetworkStreamEngineStore.saveRoom(appContext, next)
                                                }
                                            }
                                            showToastPill(
                                                if (enabled) "Download notifications enabled"
                                                else "Download notifications disabled",
                                            )
                                        },
                                    )
                                }
                            }
                        }

                        // Fixed bottom dock: live smoked-glass mini-player (only when active playback exists) + Mochy capsule dock
                        StreamBottomDock(
                            activeTab = activeTab,
                            activeDownloads = activeDownloads,
                            playbackSnapshot = playbackSnapshot,
                            playbackController = playbackController,
                            showMiniPlayer = showMiniPlayer,
                            onSelectTab = { nextTab ->
                                if (activeTab != nextTab) {
                                    activeTab = nextTab
                                }
                            },
                            onOpenPlayer = {
                                haptics.play(HapticCue.TAP)
                                onDismiss()
                            },
                            onTogglePlayPause = {
                                haptics.play(if (playbackSnapshot.isPlaying) HapticCue.PAUSE else HapticCue.PLAY)
                                playbackController?.togglePlayPause()
                            },
                            onSeekNext = {
                                haptics.play(HapticCue.SKIP)
                                playbackController?.seekToNext()
                            },
                            modifier = Modifier.align(Alignment.BottomCenter),
                        )

                        // Floating toast pill at top center
                        AnimatedVisibility(
                            visible = toastMessage != null,
                            enter = fadeIn(tween(180)) + slideInVertically(tween(220, easing = MochyMotion.EaseOut)) { -it },
                            exit = fadeOut(tween(150)) + slideOutVertically(tween(180)) { -it },
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = statusBarTop + 12.dp, start = 20.dp, end = 20.dp),
                        ) {
                            val msg = toastMessage.orEmpty()
                            Surface(
                                shape = CircleShape,
                                color = NS_TOAST_BG,
                                border = BorderStroke(0.5.dp, NS_BORDER_STRONG),
                                shadowElevation = 12.dp,
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(7.dp)
                                            .clip(CircleShape)
                                            .background(NS_ACCENT_DOT),
                                    )
                                    Text(
                                        text = msg,
                                        fontFamily = JioHotstarFontFamily,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = NS_TEXT_PRIMARY,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }

                        // Stream options bottom sheet overlay
                        val sheetEntry = menuEntry
                        AnimatedVisibility(
                            visible = sheetEntry != null,
                            enter = fadeIn(tween(180)),
                            exit = fadeOut(tween(150)),
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            if (sheetEntry != null) {
                                StreamOptionsBottomSheet(
                                    entry = sheetEntry,
                                    onDismiss = {
                                        haptics.play(HapticCue.SHEET_CLOSE)
                                        menuEntry = null
                                    },
                                    onPlay = {
                                        menuEntry = null
                                        url = sheetEntry.url
                                        startResolve(sheetEntry.url, autoPlayOnSuccess = true)
                                    },
                                    onDownload = {
                                        menuEntry = null
                                        openDownloadDialog(
                                            pageUrl = sheetEntry.url,
                                            source = null,
                                            title = sheetEntry.title,
                                        )
                                    },
                                    onLoadIntoInput = {
                                        haptics.play(HapticCue.TAP)
                                        url = sheetEntry.url
                                        clearResolutionState()
                                        activeTab = NetworkStreamTab.STREAM
                                        menuEntry = null
                                        showToastPill("Loaded URL into stream box")
                                    },
                                    onToggleFavorite = {
                                        toggleFavoriteEntry(sheetEntry)
                                        menuEntry = null
                                    },
                                    onCopyUrl = {
                                        haptics.play(HapticCue.TAP)
                                        copyTextToClipboard(appContext, sheetEntry.url)
                                        menuEntry = null
                                        showToastPill("Copied URL")
                                    },
                                    onShareUrl = {
                                        haptics.play(HapticCue.TAP)
                                        shareStreamUrl(context, sheetEntry.url)
                                        menuEntry = null
                                    },
                                    onRemove = {
                                        haptics.play(HapticCue.TAP)
                                        recentEntries = recentEntries.filterNot { it.url == sheetEntry.url }
                                        menuEntry = null
                                        showToastPill("Removed from recent streams")
                                        scope.launch {
                                            val updated = withContext(Dispatchers.IO) {
                                                NetworkStreamHistoryStore.remove(appContext, sheetEntry.url)
                                            }
                                            recentEntries = updated
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
            }

            // Left-edge swipe-to-go-back gesture with live translation, fade & API 31+ DECAL blur
            if (menuEntry == null && pendingDownload == null && !showClearConfirm) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(top = statusBarTop + 62.dp)
                        .width(28.dp)
                        .fillMaxHeight()
                        .pointerInput(windowSize.width, activeTab) {
                            detectHorizontalDragGestures(
                                onDragStart = { passedSwipeThreshold = false },
                                onDragEnd = {
                                    val w = windowSize.width.toFloat().coerceAtLeast(1f)
                                    val threshold = maxOf(w * 0.28f, minSwipePx)
                                    if (swipeOffsetX.value >= threshold) {
                                        scope.launch {
                                            haptics.play(HapticCue.TAP)
                                            if (activeTab != NetworkStreamTab.STREAM) {
                                                swipeOffsetX.animateTo(0f, spring(dampingRatio = 0.86f, stiffness = 460f))
                                                activeTab = NetworkStreamTab.STREAM
                                            } else {
                                                swipeOffsetX.animateTo(w, tween(160, easing = FastOutLinearInEasing))
                                                dismissWithMorph()
                                            }
                                        }
                                    } else {
                                        scope.launch {
                                            swipeOffsetX.animateTo(0f, spring(dampingRatio = 0.84f, stiffness = 420f))
                                        }
                                    }
                                },
                                onDragCancel = {
                                    scope.launch {
                                        swipeOffsetX.animateTo(0f, spring(dampingRatio = 0.84f, stiffness = 420f))
                                    }
                                },
                                onHorizontalDrag = { change, dragAmount ->
                                    val next = (swipeOffsetX.value + dragAmount).coerceAtLeast(0f)
                                    if (next > 0f || dragAmount > 0f) {
                                        change.consume()
                                        val w = windowSize.width.toFloat().coerceAtLeast(1f)
                                        val threshold = maxOf(w * 0.28f, minSwipePx)
                                        val crossed = next >= threshold
                                        if (crossed != passedSwipeThreshold) {
                                            passedSwipeThreshold = crossed
                                            haptics.play(HapticCue.TICK)
                                        }
                                        scope.launch { swipeOffsetX.snapTo(next) }
                                    }
                                },
                            )
                        },
                )
            }
        }
    }

    // M3U / IPTV Playlist Channel Browser
    activeM3uPlaylist?.let { playlist ->
        M3uPlaylistBrowserDialog(
            playlist = playlist,
            onDismiss = { activeM3uPlaylist = null },
            onPlayChannel = { ch ->
                activeM3uPlaylist = null
                haptics.play(HapticCue.PLAY)
                dispatchPlayback(
                    rawPageUrl = ch.url,
                    hostKind = StreamHostDetector.detectHostKind(ch.url),
                    source = ResolvedStreamSource(
                        url = ch.url,
                        label = ch.name,
                        qualityLabel = ch.group,
                        isHls = ".m3u8" in ch.url.lowercase(Locale.US),
                        headers = engineConfig.toSafeHeadersMap() + ch.headers,
                    ),
                    resolvedTitle = ch.name,
                    resolvedThumbUrl = ch.logoUrl,
                    subtitles = emptyList(),
                )
            },
            onDownloadChannel = { ch ->
                activeM3uPlaylist = null
                openDownloadDialog(
                    pageUrl = ch.url,
                    source = ResolvedStreamSource(
                        url = ch.url,
                        label = ch.name,
                        isHls = ".m3u8" in ch.url.lowercase(Locale.US),
                        headers = engineConfig.toSafeHeadersMap() + ch.headers,
                    ),
                    title = ch.name,
                )
            },
        )
    }

    // Open-Directory (`Index of /...`) Folder & Episode Browser
    activeOpenDir?.let { listing ->
        OpenDirectoryBrowserDialog(
            listing = listing,
            canNavigateUp = openDirHistory.isNotEmpty(),
            isLoading = openDirLoading,
            onNavigateUp = {
                val prev = openDirHistory.lastOrNull()
                if (prev != null) {
                    openDirHistory = openDirHistory.dropLast(1)
                    activeOpenDir = prev
                }
            },
            onOpenFolder = { folder ->
                openDirLoading = true
                scope.launch {
                    val sub = OpenDirectoryParser.fetchAndParse(folder.url, engineConfig.toSafeHeadersMap())
                    openDirLoading = false
                    if (sub != null) {
                        openDirHistory = openDirHistory + listing
                        activeOpenDir = sub
                    } else {
                        showToastPill("Could not read folder listing")
                    }
                }
            },
            onPlayFile = { fileEntry ->
                activeOpenDir = null
                openDirHistory = emptyList()
                haptics.play(HapticCue.PLAY)
                dispatchPlayback(
                    rawPageUrl = fileEntry.url,
                    hostKind = StreamHostKind.DIRECT,
                    source = ResolvedStreamSource(
                        url = fileEntry.url,
                        label = fileEntry.name,
                        qualityLabel = fileEntry.sizeHint.ifBlank { "Direct" },
                        headers = engineConfig.toSafeHeadersMap(),
                    ),
                    resolvedTitle = fileEntry.name,
                    resolvedThumbUrl = null,
                    subtitles = fileEntry.matchingSubtitles,
                )
            },
            onDownloadFile = { fileEntry ->
                activeOpenDir = null
                openDirHistory = emptyList()
                openDownloadDialog(
                    pageUrl = fileEntry.url,
                    source = ResolvedStreamSource(
                        url = fileEntry.url,
                        label = fileEntry.name,
                        headers = engineConfig.toSafeHeadersMap(),
                    ),
                    title = fileEntry.name,
                )
            },
            onDismiss = {
                activeOpenDir = null
                openDirHistory = emptyList()
            },
        )
    }

    // 1DM-style visible in-app WebView Media Sniffer
    if (showWebViewSniffer) {
        WebViewMediaSnifferDialog(
            initialUrl = normalizeStreamInput(url).ifBlank { "https://example.com" },
            customUserAgent = engineConfig.customUserAgent,
            onDismiss = { showWebViewSniffer = false },
            onPlayCaptured = { item, subs ->
                showWebViewSniffer = false
                url = item.pageUrl
                haptics.play(HapticCue.PLAY)
                dispatchPlayback(
                    rawPageUrl = item.pageUrl,
                    hostKind = StreamHostDetector.detectHostKind(item.pageUrl),
                    source = item.toResolvedSource(),
                    resolvedTitle = item.pageTitle.takeIf { it.isNotBlank() },
                    resolvedThumbUrl = null,
                    subtitles = subs,
                )
            },
            onDownloadCaptured = { item ->
                showWebViewSniffer = false
                openDownloadDialog(
                    pageUrl = item.pageUrl,
                    source = item.toResolvedSource(),
                    title = item.pageTitle.takeIf { it.isNotBlank() },
                )
            },
        )
    }

    // 2-Option Download Destination Dialog (In-App vs Local Storage)
    val dlTarget = pendingDownload
    if (dlTarget != null) {
        Dialog(onDismissRequest = { pendingDownload = null }) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = NS_SHEET_BG,
                border = BorderStroke(0.5.dp, NS_BORDER_STRONG),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "Save Video",
                        fontFamily = JioHotstarFontFamily,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = NS_TEXT_PRIMARY,
                        modifier = Modifier.padding(horizontal = 20.dp),
                    )
                    Text(
                        text = dlTarget.title?.takeIf { it.isNotBlank() } ?: "Choose where to download this stream",
                        fontFamily = JioHotstarFontFamily,
                        fontSize = 12.5.sp,
                        color = NS_TEXT_MUTED,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .padding(horizontal = 20.dp)
                            .padding(bottom = 8.dp),
                    )

                    HorizontalDivider(thickness = 0.5.dp, color = NS_DIVIDER)

                    DownloadChoiceRow(
                        icon = Icons.Rounded.PhoneAndroid,
                        title = "In-App",
                        subtitle = "Save privately inside Krypton Player",
                        onClick = {
                            val chosen = dlTarget
                            pendingDownload = null
                            haptics.play(HapticCue.CONFIRM)
                            if (chosen.source != null) {
                                NetworkStreamDownloader.startDownload(
                                    context = appContext,
                                    source = chosen.source,
                                    title = chosen.title,
                                    destination = NetworkDownloadDestination.IN_APP_CACHE,
                                    originalPageUrl = chosen.pageUrl,
                                )
                                showToastPill("Downloading to In-App storage")
                            } else {
                                startResolve(
                                    rawInput = chosen.pageUrl,
                                    autoPlayOnSuccess = false,
                                    downloadDestinationOnSuccess = NetworkDownloadDestination.IN_APP_CACHE,
                                )
                            }
                        },
                    )

                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = NS_DIVIDER,
                        modifier = Modifier.padding(horizontal = 20.dp),
                    )

                    DownloadChoiceRow(
                        icon = Icons.Rounded.FolderOpen,
                        title = "Local Storage",
                        subtitle = "Save to Downloads / KryptonPlayer",
                        onClick = {
                            val chosen = dlTarget
                            pendingDownload = null
                            haptics.play(HapticCue.CONFIRM)
                            if (chosen.source != null) {
                                NetworkStreamDownloader.startDownload(
                                    context = appContext,
                                    source = chosen.source,
                                    title = chosen.title,
                                    destination = NetworkDownloadDestination.LOCAL_STORAGE,
                                    originalPageUrl = chosen.pageUrl,
                                )
                                showToastPill("Downloading to Local Storage")
                            } else {
                                startResolve(
                                    rawInput = chosen.pageUrl,
                                    autoPlayOnSuccess = false,
                                    downloadDestinationOnSuccess = NetworkDownloadDestination.LOCAL_STORAGE,
                                )
                            }
                        },
                    )
                }
            }
        }
    }

    // Clear Recent Played Confirmation Dialog
    if (showClearConfirm) {
        Dialog(onDismissRequest = { showClearConfirm = false }) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = NS_SHEET_BG,
                border = BorderStroke(0.5.dp, NS_BORDER_STRONG),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "Clear recent streams?",
                        fontFamily = JioHotstarFontFamily,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = NS_TEXT_PRIMARY,
                    )
                    Text(
                        text = "This removes your recent history and cached preview thumbnails. Downloaded videos are kept.",
                        fontFamily = JioHotstarFontFamily,
                        fontSize = 13.sp,
                        color = NS_TEXT_MUTED,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(42.dp)
                                .clip(CircleShape)
                                .background(NS_SECONDARY_BTN)
                                .border(0.5.dp, NS_BORDER, CircleShape)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = remember { RoundedHighlight(21.dp) },
                                    onClick = {
                                        haptics.play(HapticCue.TAP)
                                        showClearConfirm = false
                                    },
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "Cancel",
                                fontFamily = JioHotstarFontFamily,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = NS_TEXT_PRIMARY,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(42.dp)
                                .clip(CircleShape)
                                .background(NS_ACCENT)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = remember { RoundedHighlight(21.dp) },
                                    onClick = {
                                        haptics.play(HapticCue.CONFIRM)
                                        showClearConfirm = false
                                        recentEntries = emptyList()
                                        scope.launch {
                                            withContext(Dispatchers.IO) {
                                                NetworkStreamHistoryStore.clear(appContext)
                                            }
                                        }
                                        showToastPill("Cleared recent history")
                                    },
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "Clear",
                                fontFamily = JioHotstarFontFamily,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = NS_ACCENT_INK,
                            )
                        }
                    }
                }
            }
        }
    }
}

// Stream Home tab (hero, horizontal snap carousel, 3-row recent pager)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StreamHomeTab(
    statusBarTop: Dp,
    bottomPadding: Dp,
    url: String,
    descriptor: NetworkStreamDescriptor,
    clipboardUrl: String?,
    showClipboardSuggestion: Boolean,
    isResolving: Boolean,
    statusMessage: String?,
    resolvedResult: ResolvedStreamResult?,
    heroEntry: NetworkStreamHistoryEntry?,
    heroThumbnailRef: String?,
    recentEntries: List<NetworkStreamHistoryEntry>,
    activeDownloads: List<NetworkDownloadItem>,
    activePlayingUri: String?,
    isCurrentlyPlaying: Boolean,
    profilePicUri: String?,
    subtitleUrlInput: String = "",
    onSubtitleUrlChange: (String) -> Unit = {},
    urlFocusRequester: FocusRequester,
    onBack: () -> Unit,
    onProfileClick: () -> Unit,
    onOpenHeadersTab: () -> Unit,
    onOpenLibraryTab: () -> Unit,
    onSelectProtocolBadge: (String) -> Unit,
    onUrlChange: (String) -> Unit,
    onUseClipboardSuggestion: (String) -> Unit,
    onPasteClick: () -> Unit,
    onHeroPlayClick: () -> Unit,
    onHeroFavoriteClick: () -> Unit,
    onPlayInput: () -> Unit,
    onRetryResolve: () -> Unit,
    onOpenSniffer: () -> Unit,
    onQueueInput: () -> Unit,
    onDownloadInput: () -> Unit,
    onPlayResolvedSource: (ResolvedStreamResult, ResolvedStreamSource) -> Unit,
    onDownloadResolvedSource: (ResolvedStreamResult, ResolvedStreamSource) -> Unit,
    onPlayRecent: (NetworkStreamHistoryEntry) -> Unit,
    onOpenRecentMenu: (NetworkStreamHistoryEntry) -> Unit,
    onClearRecentClick: () -> Unit,
    onCancelDownload: (String) -> Unit,
    onPauseDownload: (String) -> Unit = {},
    onResumeDownload: (NetworkDownloadItem) -> Unit = {},
    onPlayDownloaded: (NetworkDownloadItem) -> Unit,
    onDeleteDownload: (NetworkDownloadItem) -> Unit,
    onThumbnailResolved: (String, String, Long) -> Unit,
) {
    val recentPagerState = rememberLazyListState()
    val recentPagerFling = rememberSnapFlingBehavior(recentPagerState, SnapPosition.Start)
    val recentColumns = remember(recentEntries) { recentEntries.chunked(3) }
    var showAllSupported by rememberSaveable { mutableStateOf(false) }
    var showSubtitleField by rememberSaveable { mutableStateOf(subtitleUrlInput.isNotBlank()) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .imePadding(),
        contentPadding = PaddingValues(bottom = bottomPadding),
    ) {
        // 1. Full-Bleed Atmospheric Hero Header
        item(key = "hero") {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(332.dp + statusBarTop),
            ) {
                // Backdrop art or sculpted obsidian-sage mesh gradient
                if (!heroThumbnailRef.isNullOrBlank()) {
                    StreamBackdropImage(
                        thumbnailRef = heroThumbnailRef,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.linearGradient(
                                    colors = listOf(
                                        Color(0xFF282D26),
                                        Color(0xFF1A1E18),
                                        Color(0xFF111310),
                                    ),
                                ),
                            ),
                    ) {
                        Icon(
                            painter = painterResource(id = NextIcons.NetworkStreamCustom),
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.05f),
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .offset(x = 34.dp, y = (-12).dp)
                                .size(220.dp),
                        )
                    }
                }

                // Multi-stop vertical editorial vignette matching prototype
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0.0f to Color(0xFF0C0E0B).copy(alpha = 0.42f),
                                0.36f to NS_BG.copy(alpha = 0.08f),
                                0.72f to NS_BG.copy(alpha = 0.70f),
                                1.0f to NS_BG,
                            ),
                        ),
                )

                // Soft warm ambient radial mist above the hero title
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp)
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    Color(0xFFA8AEA2).copy(alpha = 0.18f),
                                    Color.Transparent,
                                ),
                            ),
                        ),
                )

                // Top floating controls (< Back and Profile avatar only)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = statusBarTop + 12.dp, start = 16.dp, end = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    GlassCircleButton(
                        icon = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back",
                        onClick = onBack,
                    )

                    NetworkStreamProfileAvatar(
                        profilePicUri = profilePicUri,
                        onClick = onProfileClick,
                    )
                }

                // Bottom hero display title, subtitle, and tactile warm-stone action pills
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 14.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "Network Stream",
                            fontFamily = JioHotstarFontFamily,
                            fontSize = 35.sp,
                            fontWeight = FontWeight.Bold,
                            lineHeight = 38.sp,
                            letterSpacing = (-1.0).sp,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        MochyBetaBadge(
                            label = "BETA",
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Direct · HLS · Hosters · ${recentEntries.size} stream${if (recentEntries.size == 1) "" else "s"} ready",
                        fontFamily = JioHotstarFontFamily,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = NS_TEXT_SECONDARY,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.height(14.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        // Primary warm-stone Play pill
                        Box(
                            modifier = Modifier
                                .height(44.dp)
                                .clip(CircleShape)
                                .background(NS_ACCENT)
                                .bouncyPress(0.96f)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = remember { RoundedHighlight(22.dp, color = Color.Black.copy(alpha = 0.10f)) },
                                    onClick = onHeroPlayClick,
                                )
                                .padding(horizontal = 22.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(7.dp),
                            ) {
                                if (isResolving) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = NS_ACCENT_INK,
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.PlayArrow,
                                        contentDescription = null,
                                        tint = NS_ACCENT_INK,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                                Text(
                                    text = if (descriptor.isPlayable) "Play URL" else "Play",
                                    fontFamily = JioHotstarFontFamily,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = NS_ACCENT_INK,
                                )
                            }
                        }

                        // Circular Favorite Heart button
                        val isHeroFavorite = heroEntry?.isFavorite == true
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(NS_ACCENT)
                                .bouncyPress(0.94f)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = remember { RoundedHighlight(22.dp, color = Color.Black.copy(alpha = 0.10f)) },
                                    onClick = onHeroFavoriteClick,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = if (isHeroFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                contentDescription = "Save stream to favorites",
                                tint = NS_ACCENT_INK,
                                modifier = Modifier.size(20.dp),
                            )
                        }

                        // Frosted Paste pill
                        Box(
                            modifier = Modifier
                                .height(44.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF262924).copy(alpha = 0.88f))
                                .border(0.5.dp, NS_BORDER_STRONG, CircleShape)
                                .bouncyPress(0.96f)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = remember { RoundedHighlight(22.dp) },
                                    onClick = onPasteClick,
                                )
                                .padding(horizontal = 16.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ContentPaste,
                                    contentDescription = null,
                                    tint = Color(0xFFECEFE9),
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = "Paste",
                                    fontFamily = JioHotstarFontFamily,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color(0xFFECEFE9),
                                )
                            }
                        }
                    }
                }
            }
        }

        // 2. Optional Clipboard Suggestion Banner
        if (showClipboardSuggestion) {
            item(key = "clipboard_hint") {
                val detected = clipboardUrl.orEmpty()
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = NS_SURFACE_ALT,
                    border = BorderStroke(0.5.dp, NS_BORDER_STRONG),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(top = 6.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .bouncyPress(0.985f)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = remember { RoundedHighlight(16.dp) },
                            onClick = { onUseClipboardSuggestion(detected) },
                        ),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(NS_SECONDARY_BTN),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Link,
                                contentDescription = null,
                                tint = NS_ACCENT,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Detected from clipboard",
                                fontFamily = JioHotstarFontFamily,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = NS_TEXT_PRIMARY,
                            )
                            Text(
                                text = detected,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                color = NS_TEXT_MUTED,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(NS_ACCENT)
                                .padding(horizontal = 12.dp, vertical = 5.dp),
                        ) {
                            Text(
                                text = "Use",
                                fontFamily = JioHotstarFontFamily,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = NS_ACCENT_INK,
                            )
                        }
                    }
                }
            }
        }

        // 3. Aligned URL Composer + Compact Supported Sites with Real Icons & "More" toggle
        item(key = "composer_and_supported") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(top = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Card 1: Full-width Paste stream URL composer (zero height mismatch gap)
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = NS_CARD_GLASS,
                    border = BorderStroke(0.5.dp, NS_BORDER_STRONG),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                                // Card header matching prototype "New release" card
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(46.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(Color(0xFF151814))
                                            .border(0.5.dp, NS_BORDER, RoundedCornerShape(12.dp)),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        if (!heroThumbnailRef.isNullOrBlank()) {
                                            StreamBackdropImage(
                                                thumbnailRef = heroThumbnailRef,
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .alpha(0.50f),
                                            )
                                        }
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .background(Color.Black.copy(alpha = 0.28f)),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(
                                                painter = painterResource(id = NextIcons.NetworkStreamCustom),
                                                contentDescription = null,
                                                tint = Color(0xFFEEF1EB),
                                                modifier = Modifier.size(20.dp),
                                            )
                                        }
                                    }

                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                        ) {
                                            Text(
                                                text = "Paste stream URL",
                                                fontFamily = JioHotstarFontFamily,
                                                fontSize = 15.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                letterSpacing = (-0.15).sp,
                                                color = Color.White,
                                                maxLines = 1,
                                            )
                                            Text(
                                                text = if (url.isNotBlank()) "${descriptor.badge} ready" else "$ACTIVE_EXTRACTION_HOST_COUNT hosters",
                                                fontFamily = JioHotstarFontFamily,
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.Medium,
                                                color = Color(0xFFA5AAA1),
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = "MP4 · MKV · HLS · FileMoon · LuluStream · VOE · GoFile",
                                            fontFamily = JioHotstarFontFamily,
                                            fontSize = 12.sp,
                                            color = Color(0xFF969B92),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }

                                // Full-width URL input well + Clear / Paste inline chip
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(NS_INPUT_BG)
                                        .border(
                                            0.5.dp,
                                            if (descriptor.isPlayable) NS_ACCENT.copy(alpha = 0.55f) else NS_BORDER,
                                            RoundedCornerShape(16.dp),
                                        )
                                        .padding(start = 14.dp, end = 8.dp, top = 7.dp, bottom = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Box(modifier = Modifier.weight(1f)) {
                                        if (url.isEmpty()) {
                                            Text(
                                                text = "https://example.com/video.m3u8 or host link",
                                                fontFamily = JioHotstarFontFamily,
                                                fontSize = 13.sp,
                                                color = NS_PLACEHOLDER,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        BasicTextField(
                                            value = url,
                                            onValueChange = onUrlChange,
                                            singleLine = true,
                                            textStyle = TextStyle(
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 12.5.sp,
                                                color = Color.White,
                                            ),
                                            cursorBrush = SolidColor(NS_ACCENT),
                                            keyboardOptions = KeyboardOptions(
                                                keyboardType = KeyboardType.Uri,
                                                imeAction = ImeAction.Go,
                                            ),
                                            keyboardActions = KeyboardActions(
                                                onGo = {
                                                    if (descriptor.isPlayable && !isResolving) onPlayInput()
                                                },
                                            ),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .focusRequester(urlFocusRequester),
                                        )
                                    }

                                    if (url.isNotEmpty()) {
                                        Box(
                                            modifier = Modifier
                                                .size(28.dp)
                                                .clip(CircleShape)
                                                .background(Color.White.copy(alpha = 0.10f))
                                                .clickable(onClick = { onUrlChange("") }),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Close,
                                                contentDescription = "Clear URL",
                                                tint = Color.White.copy(alpha = 0.78f),
                                                modifier = Modifier.size(14.dp),
                                            )
                                        }
                                    }

                                    Box(
                                        modifier = Modifier
                                            .height(32.dp)
                                            .clip(CircleShape)
                                            .background(Color(0xFF282C26))
                                            .border(0.5.dp, NS_BORDER, CircleShape)
                                            .clickable(
                                                interactionSource = remember { MutableInteractionSource() },
                                                indication = remember { RoundedHighlight(16.dp) },
                                                onClick = onPasteClick,
                                            )
                                            .padding(horizontal = 13.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = "Paste",
                                            fontFamily = JioHotstarFontFamily,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = Color(0xFFEEF1EB),
                                        )
                                    }
                                }

                                // Optional external subtitle URL attachment (collapsed until tapped)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = if (subtitleUrlInput.isNotBlank()) "Subtitle attached" else "+ Sub (.srt/.vtt)",
                                        fontFamily = JioHotstarFontFamily,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (subtitleUrlInput.isNotBlank()) NS_ACCENT else NS_TEXT_MUTED,
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(Color.White.copy(alpha = 0.06f))
                                            .clickable { showSubtitleField = !showSubtitleField }
                                            .padding(horizontal = 10.dp, vertical = 4.dp),
                                    )
                                    if (subtitleUrlInput.isNotBlank()) {
                                        Text(
                                            text = "Clear",
                                            fontFamily = JioHotstarFontFamily,
                                            fontSize = 11.sp,
                                            color = NS_TEXT_DIM,
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .clickable { onSubtitleUrlChange("") }
                                                .padding(horizontal = 6.dp, vertical = 4.dp),
                                        )
                                    }
                                }
                                AnimatedVisibility(visible = showSubtitleField) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(NS_INPUT_BG)
                                            .border(0.5.dp, NS_BORDER, RoundedCornerShape(12.dp))
                                            .padding(horizontal = 12.dp, vertical = 9.dp),
                                    ) {
                                        if (subtitleUrlInput.isEmpty()) {
                                            Text(
                                                text = "https://example.com/subtitles.srt",
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 11.5.sp,
                                                color = NS_PLACEHOLDER,
                                            )
                                        }
                                        BasicTextField(
                                            value = subtitleUrlInput,
                                            onValueChange = onSubtitleUrlChange,
                                            singleLine = true,
                                            textStyle = TextStyle(
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 11.5.sp,
                                                color = Color.White,
                                            ),
                                            cursorBrush = SolidColor(NS_ACCENT),
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                    }
                                }

                                // 3-control Action Row: Play / Download / + Queue
                                val actionEnabled = descriptor.isPlayable && !isResolving
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(42.dp)
                                            .clip(CircleShape)
                                            .background(
                                                when {
                                                    actionEnabled -> NS_ACCENT
                                                    isResolving -> NS_SECONDARY_BTN
                                                    else -> NS_ACCENT.copy(alpha = 0.32f)
                                                },
                                            )
                                            .bouncyPress(0.97f)
                                            .clickable(
                                                enabled = actionEnabled,
                                                interactionSource = remember { MutableInteractionSource() },
                                                indication = remember { RoundedHighlight(21.dp, color = Color.Black.copy(alpha = 0.10f)) },
                                                onClick = onPlayInput,
                                            ),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            if (isResolving) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(15.dp),
                                                    strokeWidth = 2.dp,
                                                    color = NS_TEXT_PRIMARY,
                                                )
                                            } else {
                                                Icon(
                                                    imageVector = Icons.Rounded.PlayArrow,
                                                    contentDescription = null,
                                                    tint = if (actionEnabled) NS_ACCENT_INK else NS_ACCENT_INK.copy(alpha = 0.6f),
                                                    modifier = Modifier.size(18.dp),
                                                )
                                            }
                                            Text(
                                                text = if (isResolving) "Resolving" else "Play",
                                                fontFamily = JioHotstarFontFamily,
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = when {
                                                    isResolving -> NS_TEXT_PRIMARY
                                                    actionEnabled -> NS_ACCENT_INK
                                                    else -> NS_ACCENT_INK.copy(alpha = 0.6f)
                                                },
                                            )
                                        }
                                    }

                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(42.dp)
                                            .clip(CircleShape)
                                            .background(if (actionEnabled) NS_SECONDARY_BTN else NS_SECONDARY_BTN.copy(alpha = 0.55f))
                                            .border(0.5.dp, NS_BORDER, CircleShape)
                                            .bouncyPress(0.97f)
                                            .clickable(
                                                enabled = actionEnabled,
                                                interactionSource = remember { MutableInteractionSource() },
                                                indication = remember { RoundedHighlight(21.dp) },
                                                onClick = onDownloadInput,
                                            ),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Download,
                                                contentDescription = null,
                                                tint = if (actionEnabled) Color(0xFFECEFE9) else NS_TEXT_DIM,
                                                modifier = Modifier.size(17.dp),
                                            )
                                            Text(
                                                text = "Download",
                                                fontFamily = JioHotstarFontFamily,
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (actionEnabled) Color(0xFFECEFE9) else NS_TEXT_DIM,
                                            )
                                        }
                                    }

                                    Box(
                                        modifier = Modifier
                                            .size(42.dp)
                                            .clip(CircleShape)
                                            .background(if (descriptor.isPlayable) NS_ACCENT else NS_ACCENT.copy(alpha = 0.32f))
                                            .bouncyPress(0.94f)
                                            .clickable(
                                                interactionSource = remember { MutableInteractionSource() },
                                                indication = remember { RoundedHighlight(21.dp, color = Color.Black.copy(alpha = 0.10f)) },
                                                onClick = onQueueInput,
                                            ),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Add,
                                            contentDescription = "Add URL to recent played",
                                            tint = if (descriptor.isPlayable) NS_ACCENT_INK else NS_ACCENT_INK.copy(alpha = 0.6f),
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }

                                    Box(
                                        modifier = Modifier
                                            .size(42.dp)
                                            .clip(CircleShape)
                                            .background(NS_SECONDARY_BTN)
                                            .border(0.5.dp, NS_BORDER_STRONG, CircleShape)
                                            .bouncyPress(0.94f)
                                            .clickable(
                                                interactionSource = remember { MutableInteractionSource() },
                                                indication = remember { RoundedHighlight(21.dp) },
                                                onClick = onOpenSniffer,
                                            ),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Radar,
                                            contentDescription = "Sniff stream in browser",
                                            tint = NS_ACCENT,
                                            modifier = Modifier.size(19.dp),
                                        )
                                    }
                                }
                            }
                        }

                // Card 2: Compact full-width Supported sites card with Mochy-Library-style gliding icon marquee + "More" toggle
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = NS_CARD_DARK,
                    border = BorderStroke(0.5.dp, NS_BORDER_STRONG),
                    modifier = Modifier
                        .fillMaxWidth()
                        .animateContentSize(
                            animationSpec = spring(
                                dampingRatio = 0.86f,
                                stiffness = 420f,
                            ),
                        ),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = "Supported sites",
                                    fontFamily = JioHotstarFontFamily,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = NS_TEXT_PRIMARY,
                                )
                                Surface(
                                    shape = CircleShape,
                                    color = NS_ACCENT_SOFT,
                                ) {
                                    Text(
                                        text = "$ACTIVE_EXTRACTION_HOST_COUNT active",
                                        fontFamily = JioHotstarFontFamily,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color(0xFFD2D7CE),
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .clickable(onClick = { showAllSupported = !showAllSupported })
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = if (showAllSupported) "Less" else "More",
                                    fontFamily = JioHotstarFontFamily,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = NS_ACCENT,
                                )
                                Icon(
                                    imageVector = if (showAllSupported) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                    contentDescription = if (showAllSupported) "Collapse supported sites" else "Show all supported sites",
                                    tint = NS_ACCENT,
                                    modifier = Modifier.size(15.dp),
                                )
                            }
                        }

                        if (!showAllSupported) {
                            MochyHostIconMarquee(
                                badges = SUPPORTED_HOST_BADGES,
                                onSelectProtocolBadge = onSelectProtocolBadge,
                            )
                        } else {
                            FlowRow(
                                modifier = Modifier.padding(horizontal = 14.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                SUPPORTED_HOST_BADGES.forEach { badge ->
                                    Row(
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(Color(0xFF1A1D18))
                                            .border(0.5.dp, NS_BORDER, CircleShape)
                                            .clickable(
                                                interactionSource = remember { MutableInteractionSource() },
                                                indication = remember { RoundedHighlight(14.dp) },
                                                onClick = { onSelectProtocolBadge(badge.filterKey) },
                                            )
                                            .padding(
                                                start = if (badge.iconRes != null) 6.dp else 10.dp,
                                                end = 10.dp,
                                                top = 5.dp,
                                                bottom = 5.dp,
                                            ),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        if (badge.iconRes != null) {
                                            Image(
                                                painter = painterResource(id = badge.iconRes),
                                                contentDescription = null,
                                                contentScale = ContentScale.Fit,
                                                modifier = Modifier
                                                    .size(16.dp)
                                                    .clip(RoundedCornerShape(4.dp)),
                                            )
                                        }
                                        Text(
                                            text = badge.label,
                                            fontFamily = JioHotstarFontFamily,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = Color(0xFFDFE3DC),
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 4. Animated Resolution Status / Error Banner
        if (!statusMessage.isNullOrBlank()) {
            item(key = "status_banner") {
                AnimatedContent(
                    targetState = statusMessage to isResolving,
                    transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(130)) },
                    label = "resolveStatus",
                ) { (msg, resolving) ->
                    val isBlocked = msg.startsWith("Blocked", ignoreCase = true)
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = NS_CARD_DARK,
                        border = BorderStroke(0.5.dp, NS_BORDER_STRONG),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .padding(top = 12.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            if (resolving) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = NS_ACCENT,
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.ErrorOutline,
                                    contentDescription = null,
                                    tint = if (isBlocked) NS_DANGER else NS_TEXT_SECONDARY,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            Text(
                                text = msg,
                                fontFamily = JioHotstarFontFamily,
                                fontSize = 12.5.sp,
                                color = if (isBlocked) NS_DANGER else NS_TEXT_SECONDARY,
                                modifier = Modifier.weight(1f),
                            )
                            if (descriptor.isPlayable && !resolving && !isBlocked) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Box(
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(NS_ACCENT)
                                            .clickable(onClick = onOpenSniffer)
                                            .padding(horizontal = 10.dp, vertical = 5.dp),
                                    ) {
                                        Text(
                                            text = "Sniff",
                                            fontFamily = JioHotstarFontFamily,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = NS_ACCENT_INK,
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(NS_SECONDARY_BTN)
                                            .border(0.5.dp, NS_BORDER_STRONG, CircleShape)
                                            .clickable(onClick = onRetryResolve)
                                            .padding(horizontal = 12.dp, vertical = 5.dp),
                                    ) {
                                        Text(
                                            text = "Retry",
                                            fontFamily = JioHotstarFontFamily,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = NS_TEXT_PRIMARY,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 5. Resolved Multi-Source Picker (GoFile / Pixeldrain folders or Retry inspects)
        val resolvedItem = resolvedResult
        val resolvedSources = resolvedItem?.sources.orEmpty()
        if (resolvedItem != null && resolvedSources.isNotEmpty()) {
            item(key = "resolved_sources") {
                val safeThumb = remember(resolvedItem.thumbnailUrl) {
                    NetworkStreamThumbnailCache.sanitizeRemoteImageUrl(resolvedItem.thumbnailUrl)
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(top = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = resolvedItem.title ?: resolvedItem.hostDisplayName,
                        fontFamily = JioHotstarFontFamily,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = NS_TEXT_PRIMARY,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = NS_CARD_DARK,
                        border = BorderStroke(0.5.dp, NS_BORDER),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            if (safeThumb != null) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    StreamThumbnailPreview(
                                        thumbnailRef = safeThumb,
                                        formatBadge = resolvedItem.hostKind.badge,
                                        durationLabel = "",
                                        showEqBars = false,
                                        cornerRadius = 10.dp,
                                        modifier = Modifier
                                            .width(86.dp)
                                            .aspectRatio(16f / 10f),
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = resolvedItem.title ?: resolvedItem.hostDisplayName,
                                            fontFamily = JioHotstarFontFamily,
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = NS_TEXT_PRIMARY,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = "${resolvedItem.hostDisplayName} · ${resolvedSources.size} source${if (resolvedSources.size == 1) "" else "s"}",
                                            fontFamily = JioHotstarFontFamily,
                                            fontSize = 11.5.sp,
                                            color = NS_TEXT_MUTED,
                                        )
                                    }
                                }
                                HorizontalDivider(thickness = 0.5.dp, color = NS_DIVIDER, modifier = Modifier.padding(horizontal = 12.dp))
                            }

                            resolvedSources.forEachIndexed { idx, src ->
                                if (idx > 0) {
                                    HorizontalDivider(thickness = 0.5.dp, color = NS_DIVIDER, modifier = Modifier.padding(horizontal = 14.dp))
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable(onClick = { onPlayResolvedSource(resolvedItem, src) })
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(7.dp))
                                            .background(NS_SECONDARY_BTN)
                                            .padding(horizontal = 7.dp, vertical = 4.dp),
                                    ) {
                                        Text(
                                            text = src.qualityLabel,
                                            fontFamily = JioHotstarFontFamily,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = NS_TEXT_PRIMARY,
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = src.label,
                                            fontFamily = JioHotstarFontFamily,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = NS_TEXT_PRIMARY,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = src.url,
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 10.5.sp,
                                            color = NS_TEXT_DIM,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        val telemetry = buildList {
                                            if (src.latencyMs >= 0L) add("${src.latencyMs}ms")
                                            if (src.isSeekable) add("Seekable")
                                            if (src.contentLengthBytes > 0L) add(NetworkStreamDownloader.formatFileSize(src.contentLengthBytes))
                                        }.joinToString(" · ")
                                        if (telemetry.isNotEmpty()) {
                                            Text(
                                                text = telemetry,
                                                fontFamily = JioHotstarFontFamily,
                                                fontSize = 10.sp,
                                                color = NS_ACCENT,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = { onDownloadResolvedSource(resolvedItem, src) },
                                        modifier = Modifier.size(34.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Download,
                                            contentDescription = "Download source",
                                            tint = NS_TEXT_SECONDARY,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .size(32.dp)
                                            .clip(CircleShape)
                                            .background(NS_ACCENT),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.PlayArrow,
                                            contentDescription = "Play source",
                                            tint = NS_ACCENT_INK,
                                            modifier = Modifier.size(17.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 6. Active Downloads Strip (compact progress card shown only while downloading)
        if (activeDownloads.isNotEmpty()) {
            item(key = "active_downloads") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(top = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "Active downloads",
                        fontFamily = JioHotstarFontFamily,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = NS_TEXT_PRIMARY,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = NS_CARD_DARK,
                        border = BorderStroke(0.5.dp, NS_BORDER),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            activeDownloads.forEachIndexed { idx, item ->
                                if (idx > 0) {
                                    HorizontalDivider(thickness = 0.5.dp, color = NS_DIVIDER, modifier = Modifier.padding(horizontal = 14.dp))
                                }
                                StreamDownloadRow(
                                    item = item,
                                    onPlay = { onPlayDownloaded(item) },
                                    onCancel = { onCancelDownload(item.id) },
                                    onPause = { onPauseDownload(item.id) },
                                    onRetry = { onResumeDownload(item) },
                                    onDelete = { onDeleteDownload(item) },
                                )
                            }
                        }
                    }
                }
            }
        }

        // 7. Recent Played Section ("Recent played ••• >" + Clear + 3-row horizontal snap pager)
        item(key = "recent_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = onOpenLibraryTab)
                        .padding(vertical = 4.dp, horizontal = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "Recent played",
                        fontFamily = JioHotstarFontFamily,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.4).sp,
                        color = Color.White,
                    )
                    Icon(
                        imageVector = Icons.Rounded.MoreHoriz,
                        contentDescription = null,
                        tint = NS_TEXT_DIM,
                        modifier = Modifier.size(18.dp),
                    )
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = "View Stream Library",
                        tint = NS_TEXT_DIM,
                        modifier = Modifier.size(19.dp),
                    )
                }

                if (recentEntries.isNotEmpty()) {
                    Text(
                        text = "Clear",
                        fontFamily = JioHotstarFontFamily,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = NS_TEXT_DIM,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable(onClick = onClearRecentClick)
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                }
            }
        }

        if (recentEntries.isEmpty()) {
            item(key = "recent_empty") {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = NS_CARD_DARK,
                    border = BorderStroke(0.5.dp, NS_BORDER),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 30.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(46.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF252923))
                                .border(0.5.dp, NS_BORDER_STRONG, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.History,
                                contentDescription = null,
                                tint = NS_TEXT_SECONDARY,
                                modifier = Modifier.size(21.dp),
                            )
                        }
                        Text(
                            text = "No recent streams yet",
                            fontFamily = JioHotstarFontFamily,
                            fontSize = 16.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            text = "Streams you play appear here with previews for quick replay or download.",
                            fontFamily = JioHotstarFontFamily,
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            color = Color(0xFF959A91),
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        } else {
            item(key = "recent_pager") {
                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    val columnWidth = if (recentColumns.size > 1) {
                        maxWidth * 0.87f
                    } else {
                        maxWidth - 32.dp
                    }
                    LazyRow(
                        state = recentPagerState,
                        flingBehavior = recentPagerFling,
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        items(
                            items = recentColumns,
                            key = { col -> col.firstOrNull()?.url ?: "empty" },
                        ) { col ->
                            Column(
                                modifier = Modifier.width(columnWidth),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                col.forEach { entry ->
                                    val isActiveRow = !activePlayingUri.isNullOrBlank() &&
                                        activePlayingUri.equals(entry.url, ignoreCase = true)
                                    RecentStreamCompactRow(
                                        entry = entry,
                                        isActive = isActiveRow,
                                        isPlaying = isActiveRow && isCurrentlyPlaying,
                                        onPlay = { onPlayRecent(entry) },
                                        onOpenMenu = { onOpenRecentMenu(entry) },
                                        onThumbnailResolved = { thumbPath, durationMs ->
                                            onThumbnailResolved(entry.url, thumbPath, durationMs)
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// Search and Protocols tab

@Composable
private fun SearchProtocolsTab(
    statusBarTop: Dp,
    bottomPadding: Dp,
    searchQuery: String,
    protocolFilter: String,
    recentEntries: List<NetworkStreamHistoryEntry>,
    onBack: () -> Unit,
    onQueryChange: (String) -> Unit,
    onProtocolSelect: (String) -> Unit,
    onPlayEntry: (NetworkStreamHistoryEntry) -> Unit,
    onOpenMenu: (NetworkStreamHistoryEntry) -> Unit,
) {
    val filtered = remember(recentEntries, searchQuery, protocolFilter) {
        val q = searchQuery.trim().lowercase(Locale.US)
        recentEntries.filter { entry ->
            val detectedKind = StreamHostDetector.detectHostKind(entry.url)
            val protoMatches = protocolFilter == "ALL" ||
                detectedKind.displayName.equals(protocolFilter, ignoreCase = true) ||
                entry.formatHint.equals(protocolFilter, ignoreCase = true) ||
                (protocolFilter in setOf("MP4", "HLS", "MKV") && (
                    entry.hostLabel.contains(protocolFilter, ignoreCase = true) ||
                        entry.url.contains(protocolFilter, ignoreCase = true)
                    ))
            val queryMatches = q.isEmpty() ||
                entry.title.lowercase(Locale.US).contains(q) ||
                entry.hostLabel.lowercase(Locale.US).contains(q) ||
                entry.formatHint.lowercase(Locale.US).contains(q) ||
                entry.url.lowercase(Locale.US).contains(q)
            protoMatches && queryMatches
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .imePadding(),
        contentPadding = PaddingValues(
            top = statusBarTop + 16.dp,
            bottom = bottomPadding,
            start = 16.dp,
            end = 16.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "search_header") {
            TabScreenHeader(
                title = "Search & Protocols",
                subtitle = "Filter recent links by host or protocol",
                onBack = onBack,
            )
        }

        item(key = "search_box") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(CircleShape)
                    .background(NS_SHEET_BG)
                    .border(0.5.dp, NS_BORDER_STRONG, CircleShape)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    tint = NS_TEXT_MUTED,
                    modifier = Modifier.size(19.dp),
                )
                Box(modifier = Modifier.weight(1f)) {
                    if (searchQuery.isEmpty()) {
                        Text(
                            text = "Search .m3u8, MP4, FileMoon, VOE...",
                            fontFamily = JioHotstarFontFamily,
                            fontSize = 14.sp,
                            color = NS_PLACEHOLDER,
                        )
                    }
                    BasicTextField(
                        value = searchQuery,
                        onValueChange = onQueryChange,
                        singleLine = true,
                        textStyle = TextStyle(
                            fontFamily = JioHotstarFontFamily,
                            fontSize = 14.sp,
                            color = Color.White,
                        ),
                        cursorBrush = SolidColor(NS_ACCENT),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (searchQuery.isNotEmpty()) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Clear search",
                        tint = NS_TEXT_MUTED,
                        modifier = Modifier
                            .size(18.dp)
                            .clickable(onClick = { onQueryChange("") }),
                    )
                }
            }
        }

        item(key = "proto_chips") {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                items(PROTOCOL_FILTER_CHIPS, key = { it }) { proto ->
                    val selected = protocolFilter.equals(proto, ignoreCase = true)
                    val bg by animateColorAsState(
                        targetValue = if (selected) NS_ACCENT else NS_SURFACE_ALT,
                        animationSpec = tween(160),
                        label = "protoChipBg",
                    )
                    val ink by animateColorAsState(
                        targetValue = if (selected) NS_ACCENT_INK else Color(0xFFAEB3AA),
                        animationSpec = tween(160),
                        label = "protoChipInk",
                    )
                    val chipIconRes = remember(proto) { hostIconForKey(proto) }
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(bg)
                            .border(
                                width = 0.5.dp,
                                color = if (selected) Color.Transparent else NS_BORDER,
                                shape = CircleShape,
                            )
                            .clickable(onClick = { onProtocolSelect(proto) })
                            .padding(
                                start = if (chipIconRes != null) 8.dp else 14.dp,
                                end = 14.dp,
                                top = 7.dp,
                                bottom = 7.dp,
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (chipIconRes != null) {
                            Image(
                                painter = painterResource(id = chipIconRes),
                                contentDescription = null,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .size(15.dp)
                                    .clip(RoundedCornerShape(4.dp)),
                            )
                        }
                        Text(
                            text = proto,
                            fontFamily = JioHotstarFontFamily,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = ink,
                        )
                    }
                }
            }
        }

        if (filtered.isEmpty()) {
            item(key = "search_empty") {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = NS_CARD_DARK,
                    border = BorderStroke(0.5.dp, NS_BORDER),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = if (recentEntries.isEmpty()) {
                            "No recent streams yet. Play or add a stream on the Home tab to filter it here."
                        } else {
                            "No matching streams found for this filter."
                        },
                        fontFamily = JioHotstarFontFamily,
                        fontSize = 13.5.sp,
                        color = Color(0xFF959A91),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(24.dp),
                    )
                }
            }
        } else {
            items(filtered, key = { "search_${it.url}" }) { entry ->
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = NS_CARD_DARK,
                    border = BorderStroke(0.5.dp, NS_BORDER),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .clickable(onClick = { onOpenMenu(entry) }),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        StreamThumbnailPreview(
                            thumbnailRef = entry.thumbnailUrl,
                            formatBadge = entry.formatHint,
                            durationLabel = "",
                            showEqBars = false,
                            cornerRadius = 12.dp,
                            modifier = Modifier.size(52.dp),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = entry.title,
                                fontFamily = JioHotstarFontFamily,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = entry.url,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                color = NS_TEXT_MUTED,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(NS_ACCENT)
                                .bouncyPress(0.92f)
                                .clickable(onClick = { onPlayEntry(entry) }),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = "Play stream",
                                tint = NS_ACCENT_INK,
                                modifier = Modifier.size(19.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

// Stream Library and Downloads tab

@Composable
private fun StreamLibraryTab(
    statusBarTop: Dp,
    bottomPadding: Dp,
    selectedFilter: StreamLibraryFilter,
    recentEntries: List<NetworkStreamHistoryEntry>,
    downloads: List<NetworkDownloadItem>,
    favoritesCount: Int,
    onBack: () -> Unit,
    onFilterSelect: (StreamLibraryFilter) -> Unit,
    onPlayEntry: (NetworkStreamHistoryEntry) -> Unit,
    onOpenMenu: (NetworkStreamHistoryEntry) -> Unit,
    onPlayDownload: (NetworkDownloadItem) -> Unit,
    onCancelDownload: (String) -> Unit,
    onPauseDownload: (String) -> Unit = {},
    onRetryDownload: (NetworkDownloadItem) -> Unit,
    onDeleteDownload: (NetworkDownloadItem) -> Unit,
) {
    val activeDownloads = remember(downloads) {
        downloads.filter { it.status == NetworkDownloadStatus.DOWNLOADING || it.status == NetworkDownloadStatus.PAUSED }
    }
    val otherDownloads = remember(downloads) {
        downloads.filter { it.status == NetworkDownloadStatus.FAILED || it.status == NetworkDownloadStatus.CANCELLED }
    }
    val completedDownloads = remember(downloads) {
        downloads.filter { it.status == NetworkDownloadStatus.COMPLETED }
    }
    val hasAnyRunning = remember(activeDownloads) {
        activeDownloads.any { it.status == NetworkDownloadStatus.DOWNLOADING }
    }
    val totalSpeedBytes = remember(activeDownloads) {
        activeDownloads
            .filter { it.status == NetworkDownloadStatus.DOWNLOADING }
            .sumOf { it.speedBytesPerSec }
    }
    val shownEntries = remember(recentEntries, selectedFilter) {
        when (selectedFilter) {
            StreamLibraryFilter.ALL -> recentEntries
            StreamLibraryFilter.FAVORITES -> recentEntries.filter { it.isFavorite }
            StreamLibraryFilter.DOWNLOADS -> emptyList()
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding(),
        contentPadding = PaddingValues(
            top = statusBarTop + 14.dp,
            bottom = bottomPadding,
            start = 16.dp,
            end = 16.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Header adapted from TelegramDownloadsSheet
        item(key = "lib_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(MochiTokens.CardSurface)
                        .border(0.75.dp, MochiTokens.HairlineBorder, CircleShape)
                        .clickable(onClick = onBack),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (activeDownloads.isNotEmpty()) Icons.Rounded.ArrowDownward else Icons.Rounded.VideoLibrary,
                        contentDescription = "Back",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp),
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Stream Library",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val subtitleText = when {
                        activeDownloads.isNotEmpty() && !hasAnyRunning -> "All downloads paused"
                        activeDownloads.isNotEmpty() -> "${formatStreamBytes(totalSpeedBytes)}/s transfer speed"
                        else -> "Downloads, saved favorites & recent links"
                    }
                    Text(
                        text = subtitleText,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        color = if (activeDownloads.isNotEmpty() && !hasAnyRunning) {
                            MochiTokens.PausedAccent
                        } else {
                            MochiTokens.SubtleText
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        // Full-width Pause All / Resume All & Cancel All controls (TelegramDownloadsSheet style)
        if (activeDownloads.isNotEmpty()) {
            item(key = "lib_bulk_actions") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val resumeContainer = if (hasAnyRunning) MochiTokens.CardSurface else Color.White
                    val resumeContent = if (hasAnyRunning) Color.White else MochiTokens.SheetBackground
                    FilledTonalButton(
                        onClick = {
                            if (hasAnyRunning) {
                                activeDownloads
                                    .filter { it.status == NetworkDownloadStatus.DOWNLOADING }
                                    .forEach { onPauseDownload(it.id) }
                            } else {
                                activeDownloads
                                    .filter { it.status == NetworkDownloadStatus.PAUSED }
                                    .forEach { onRetryDownload(it) }
                            }
                        },
                        shape = RoundedCornerShape(14.dp),
                        border = if (hasAnyRunning) BorderStroke(0.75.dp, MochiTokens.HairlineBorder) else null,
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = resumeContainer,
                            contentColor = resumeContent,
                        ),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(42.dp)
                            .bouncyPress(),
                    ) {
                        Icon(
                            imageVector = if (hasAnyRunning) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (hasAnyRunning) "Pause All" else "Resume All",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }

                    FilledTonalButton(
                        onClick = { activeDownloads.forEach { onCancelDownload(it.id) } },
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(0.75.dp, MochiTokens.DestructiveAccent.copy(alpha = 0.22f)),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = MochiTokens.DestructiveSurface,
                            contentColor = MochiTokens.DestructiveAccent,
                        ),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(42.dp)
                            .bouncyPress(),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Cancel All",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
        }

        // Mochi Pill Selector (TelegramDownloadsSheet style)
        item(key = "lib_tabs") {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(MochiTokens.CardSurface)
                    .border(0.75.dp, MochiTokens.HairlineBorder, RoundedCornerShape(16.dp))
                    .padding(4.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    StreamLibraryTabChip(
                        title = "Downloads",
                        count = downloads.size,
                        isSelected = selectedFilter == StreamLibraryFilter.DOWNLOADS,
                        modifier = Modifier.weight(1f),
                        onClick = { onFilterSelect(StreamLibraryFilter.DOWNLOADS) },
                    )
                    StreamLibraryTabChip(
                        title = "All",
                        count = recentEntries.size,
                        isSelected = selectedFilter == StreamLibraryFilter.ALL,
                        modifier = Modifier.weight(1f),
                        onClick = { onFilterSelect(StreamLibraryFilter.ALL) },
                    )
                    StreamLibraryTabChip(
                        title = "Favorites",
                        count = favoritesCount,
                        isSelected = selectedFilter == StreamLibraryFilter.FAVORITES,
                        modifier = Modifier.weight(1f),
                        onClick = { onFilterSelect(StreamLibraryFilter.FAVORITES) },
                    )
                }
            }
        }

        item(key = "lib_divider") {
            HorizontalDivider(color = MochiTokens.HairlineBorder)
        }

        if (selectedFilter == StreamLibraryFilter.DOWNLOADS) {
            if (downloads.isEmpty()) {
                item(key = "lib_dl_empty") {
                    StreamLibraryEmptyState(
                        icon = Icons.Rounded.DownloadDone,
                        title = "No downloads yet",
                        subtitle = "Downloads will appear here with live speed, progress, ETA, and one-tap replay.",
                    )
                }
            } else {
                // Active / Paused / Failed / Cancelled shown as TelegramDownloadsSheet large 178dp cards
                items(
                    items = activeDownloads + otherDownloads,
                    key = { "dl_active_${it.id}" },
                ) { item ->
                    StreamDownloadRow(
                        item = item,
                        onPlay = { onPlayDownload(item) },
                        onCancel = { onCancelDownload(item.id) },
                        onPause = { onPauseDownload(item.id) },
                        onRetry = { onRetryDownload(item) },
                        onDelete = { onDeleteDownload(item) },
                    )
                }

                if (completedDownloads.isNotEmpty()) {
                    if (activeDownloads.isNotEmpty() || otherDownloads.isNotEmpty()) {
                        item(key = "lib_completed_header") {
                            Text(
                                text = "Completed (${completedDownloads.size})",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MochiTokens.SubtleText,
                                modifier = Modifier.padding(top = 4.dp, start = 2.dp),
                            )
                        }
                    }
                    items(
                        items = completedDownloads,
                        key = { "dl_done_${it.id}" },
                    ) { item ->
                        StreamDownloadRow(
                            item = item,
                            onPlay = { onPlayDownload(item) },
                            onCancel = { onCancelDownload(item.id) },
                            onPause = { onPauseDownload(item.id) },
                            onRetry = { onRetryDownload(item) },
                            onDelete = { onDeleteDownload(item) },
                        )
                    }
                }
            }
        } else {
            if (shownEntries.isEmpty()) {
                item(key = "lib_entries_empty") {
                    StreamLibraryEmptyState(
                        icon = if (selectedFilter == StreamLibraryFilter.FAVORITES) {
                            Icons.Rounded.FavoriteBorder
                        } else {
                            Icons.Rounded.History
                        },
                        title = "Nothing saved here yet",
                        subtitle = "Play or favorite any stream link to keep it ready for instant replay.",
                    )
                }
            } else {
                items(shownEntries, key = { "lib_${it.url}" }) { entry ->
                    val relTime = remember(entry.lastPlayedAtMs) { formatRelativeTime(entry.lastPlayedAtMs) }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(MochiTokens.CardSurface)
                            .border(0.75.dp, MochiTokens.HairlineBorder, RoundedCornerShape(16.dp))
                            .clickable(onClick = { onOpenMenu(entry) })
                            .padding(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(width = 88.dp, height = 56.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color(0xFF14161F))
                                    .clickable(onClick = { onPlayEntry(entry) }),
                            ) {
                                StreamThumbnailPreview(
                                    thumbnailRef = entry.thumbnailUrl,
                                    formatBadge = "",
                                    durationLabel = "",
                                    showEqBars = false,
                                    cornerRadius = 12.dp,
                                    modifier = Modifier.fillMaxSize(),
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(Color.Black.copy(alpha = 0.28f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.PlayArrow,
                                        contentDescription = "Play",
                                        tint = Color.White,
                                        modifier = Modifier.size(24.dp),
                                    )
                                }
                            }

                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = entry.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    if (entry.isDownloadedInApp) {
                                        Icon(
                                            imageVector = Icons.Rounded.CheckCircle,
                                            contentDescription = null,
                                            tint = MochiTokens.SuccessAccent,
                                            modifier = Modifier.size(12.dp),
                                        )
                                    }
                                    if (entry.isFavorite) {
                                        Icon(
                                            imageVector = Icons.Rounded.Favorite,
                                            contentDescription = null,
                                            tint = MochiTokens.PausedAccent,
                                            modifier = Modifier.size(12.dp),
                                        )
                                    }
                                    Text(
                                        text = buildString {
                                            append(entry.formatHint)
                                            append(" · ")
                                            append(relTime)
                                            entry.qualityLabel?.takeIf { it.isNotBlank() }?.let {
                                                append(" · ")
                                                append(it)
                                            }
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        fontSize = 11.sp,
                                        color = MochiTokens.SubtleText,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }

                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.08f))
                                    .clickable(onClick = { onOpenMenu(entry) })
                                    .bouncyPress(),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.MoreHoriz,
                                    contentDescription = "Stream options",
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StreamLibraryTabChip(
    title: String,
    count: Int,
    isSelected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val bgColor by animateColorAsState(
        targetValue = if (isSelected) MochiTokens.ElevatedSurface else Color.Transparent,
        animationSpec = spring(stiffness = 520f),
        label = "streamLibTabBg",
    )
    val textColor by animateColorAsState(
        targetValue = if (isSelected) Color.White else MochiTokens.SubtleText,
        animationSpec = spring(stiffness = 520f),
        label = "streamLibTabText",
    )

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(bgColor)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .bouncyPress()
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                color = textColor,
                fontSize = 12.sp,
                maxLines = 1,
                softWrap = false,
            )
            if (count > 0) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (isSelected) Color.White else Color.White.copy(alpha = 0.14f))
                        .padding(horizontal = 6.dp, vertical = 1.dp),
                ) {
                    Text(
                        text = "$count",
                        color = if (isSelected) MochiTokens.SheetBackground else Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

@Composable
private fun StreamLibraryEmptyState(
    icon: ImageVector,
    title: String,
    subtitle: String,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 36.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.06f))
                    .border(
                        width = 1.dp,
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.20f),
                                Color.White.copy(alpha = 0.04f),
                            ),
                        ),
                        shape = CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MochiTokens.SubtleText,
                    modifier = Modifier.size(28.dp),
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MochiTokens.SubtleText,
                modifier = Modifier.padding(horizontal = 24.dp),
                textAlign = TextAlign.Center,
            )
        }
    }
}

// Stream Engine and Headers tab

@Composable
private fun StreamEngineHeadersTab(
    statusBarTop: Dp,
    bottomPadding: Dp,
    refererInput: String,
    userAgentInput: String,
    cookieInput: String,
    originInput: String,
    authInput: String,
    extraHeadersInput: String,
    aliasesUrlInput: String,
    aliasStatus: dev.roxy.kryptonplayer.core.data.network.extractor.DynamicHostRegistryStatus,
    engineConfig: NetworkStreamEngineConfig,
    onBack: () -> Unit,
    onRefererChange: (String) -> Unit,
    onUserAgentChange: (String) -> Unit,
    onCookieChange: (String) -> Unit,
    onOriginChange: (String) -> Unit,
    onAuthChange: (String) -> Unit,
    onExtraHeadersChange: (String) -> Unit,
    onAliasesUrlChange: (String) -> Unit,
    onApplyHeaders: () -> Unit,
    onResetHeaders: () -> Unit,
    onToggleAutoResolve: (Boolean) -> Unit,
    onToggleHwAccel: (Boolean) -> Unit,
    onToggleMirrorRace: (Boolean) -> Unit,
    onToggleAutoSniff: (Boolean) -> Unit,
    onSyncAliases: () -> Unit,
    onClearAliases: () -> Unit,
    onToggleDownloadNotifications: (Boolean) -> Unit = {},
) {
    var showAdvancedHeaders by rememberSaveable {
        mutableStateOf(
            engineConfig.hasCustomHeaders ||
                refererInput.isNotBlank() ||
                userAgentInput.isNotBlank() ||
                cookieInput.isNotBlank() ||
                originInput.isNotBlank() ||
                authInput.isNotBlank(),
        )
    }
    var showDynamicAliases by rememberSaveable {
        mutableStateOf(aliasesUrlInput.isNotBlank() || aliasStatus.aliasCount > 0)
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .imePadding(),
        contentPadding = PaddingValues(
            top = statusBarTop + 16.dp,
            bottom = bottomPadding,
            start = 16.dp,
            end = 16.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "eng_header") {
            TabScreenHeader(
                title = "Stream Settings",
                subtitle = "Notifications, link handling & playback options",
                onBack = onBack,
            )
        }

        // Plain-English controls first (what every user actually needs)
        item(key = "eng_toggles_card") {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = NS_SURFACE_ALT,
                border = BorderStroke(0.5.dp, NS_BORDER_STRONG),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    EngineToggleRow(
                        title = "Download notifications",
                        subtitle = "Shows live progress, speed, Pause & Resume in your notification shade and keeps downloads running when you leave the app.",
                        checked = engineConfig.downloadNotificationsEnabled,
                        onCheckedChange = onToggleDownloadNotifications,
                    )
                    HorizontalDivider(thickness = 0.5.dp, color = NS_DIVIDER)
                    EngineToggleRow(
                        title = "Auto-open hoster links",
                        subtitle = "Automatically pulls the playable video from FileMoon, LuluStream, VOE, GoFile & Streamtape instead of opening the webpage.",
                        checked = engineConfig.autoResolveHosters,
                        onCheckedChange = onToggleAutoResolve,
                    )
                    HorizontalDivider(thickness = 0.5.dp, color = NS_DIVIDER)
                    EngineToggleRow(
                        title = "Hardware video decoding",
                        subtitle = "Uses your phone's video chip for smoother HLS/MKV streams and lower battery use. Turn off if a stream stutters or shows green lines.",
                        checked = engineConfig.hwAccelEnabled,
                        onCheckedChange = onToggleHwAccel,
                    )
                    HorizontalDivider(thickness = 0.5.dp, color = NS_DIVIDER)
                    EngineToggleRow(
                        title = "Parallel mirror racing",
                        subtitle = "Probes multiple mirrors simultaneously to rank the fastest, seekable, highest-quality stream first.",
                        checked = engineConfig.mirrorRaceEnabled,
                        onCheckedChange = onToggleMirrorRace,
                    )
                    HorizontalDivider(thickness = 0.5.dp, color = NS_DIVIDER)
                    EngineToggleRow(
                        title = "Browser sniffer fallback",
                        subtitle = "Suggests the built-in 1DM-style browser sniffer when direct extraction cannot find a playable stream.",
                        checked = engineConfig.autoSniffOnFail,
                        onCheckedChange = onToggleAutoSniff,
                    )
                }
            }
        }

        // CloudStream-style dynamic host-domain alias feed
        item(key = "eng_dynamic_aliases_card") {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = NS_SURFACE_ALT,
                border = BorderStroke(0.5.dp, NS_BORDER_STRONG),
                modifier = Modifier
                    .fillMaxWidth()
                    .animateContentSize(animationSpec = tween(220)),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { showDynamicAliases = !showDynamicAliases }
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = "Dynamic host aliases",
                                fontFamily = JioHotstarFontFamily,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                            )
                            Text(
                                text = if (aliasStatus.aliasCount > 0) {
                                    "${aliasStatus.aliasCount} aliases · ${aliasStatus.blockedHostCount} blocked"
                                } else {
                                    "Update rotated FileMoon/VOE/StreamWish domains from an HTTPS JSON feed"
                                },
                                fontFamily = JioHotstarFontFamily,
                                fontSize = 11.5.sp,
                                color = Color(0xFF959A91),
                            )
                        }
                        Icon(
                            imageVector = if (showDynamicAliases) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.72f),
                        )
                    }

                    AnimatedVisibility(visible = showDynamicAliases) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(13.dp))
                                    .background(NS_INPUT_BG)
                                    .border(0.5.dp, NS_BORDER, RoundedCornerShape(13.dp))
                                    .padding(horizontal = 12.dp, vertical = 11.dp),
                            ) {
                                if (aliasesUrlInput.isEmpty()) {
                                    Text(
                                        text = "https://your-host/aliases.json",
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 12.sp,
                                        color = NS_PLACEHOLDER,
                                    )
                                }
                                BasicTextField(
                                    value = aliasesUrlInput,
                                    onValueChange = onAliasesUrlChange,
                                    singleLine = true,
                                    textStyle = TextStyle(
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 12.sp,
                                        color = Color.White,
                                    ),
                                    cursorBrush = SolidColor(NS_ACCENT),
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            aliasStatus.lastError?.takeIf { it.isNotBlank() }?.let { err ->
                                Text(
                                    text = err,
                                    fontFamily = JioHotstarFontFamily,
                                    fontSize = 11.5.sp,
                                    color = NS_DANGER,
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(40.dp)
                                        .clip(CircleShape)
                                        .background(NS_ACCENT)
                                        .clickable(enabled = !aliasStatus.isSyncing, onClick = onSyncAliases),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = if (aliasStatus.isSyncing) "Syncing…" else "Sync Now",
                                        fontFamily = JioHotstarFontFamily,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = NS_ACCENT_INK,
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .height(40.dp)
                                        .clip(CircleShape)
                                        .background(NS_SECONDARY_BTN)
                                        .border(0.5.dp, NS_BORDER, CircleShape)
                                        .clickable(onClick = onClearAliases)
                                        .padding(horizontal = 16.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = "Clear",
                                        fontFamily = JioHotstarFontFamily,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = NS_TEXT_PRIMARY,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Advanced Referer / User-Agent tucked cleanly behind an expandable section
        item(key = "eng_headers_card") {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = NS_SURFACE_ALT,
                border = BorderStroke(0.5.dp, NS_BORDER_STRONG),
                modifier = Modifier
                    .fillMaxWidth()
                    .animateContentSize(animationSpec = tween(220)),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { showAdvancedHeaders = !showAdvancedHeaders }
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = "Advanced: Website headers",
                                fontFamily = JioHotstarFontFamily,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                            )
                            Text(
                                text = "Only needed if a site blocks direct playback (403 errors). Leave blank for normal links.",
                                fontFamily = JioHotstarFontFamily,
                                fontSize = 11.5.sp,
                                color = Color(0xFF959A91),
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Icon(
                            imageVector = if (showAdvancedHeaders) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = if (showAdvancedHeaders) "Collapse" else "Expand",
                            tint = Color.White.copy(alpha = 0.72f),
                        )
                    }

                    AnimatedVisibility(visible = showAdvancedHeaders) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "Referer website URL",
                                    fontFamily = JioHotstarFontFamily,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color(0xFFCFD4CB),
                                )
                                if (engineConfig.hasCustomHeaders ||
                                    refererInput.isNotBlank() ||
                                    userAgentInput.isNotBlank() ||
                                    cookieInput.isNotBlank() ||
                                    originInput.isNotBlank() ||
                                    authInput.isNotBlank() ||
                                    extraHeadersInput.isNotBlank()
                                ) {
                                    Text(
                                        text = "Reset",
                                        fontFamily = JioHotstarFontFamily,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = NS_TEXT_MUTED,
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .clickable(onClick = onResetHeaders)
                                            .padding(horizontal = 8.dp, vertical = 2.dp),
                                    )
                                }
                            }

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(13.dp))
                                    .background(NS_INPUT_BG)
                                    .border(0.5.dp, NS_BORDER, RoundedCornerShape(13.dp))
                                    .padding(horizontal = 12.dp, vertical = 11.dp),
                            ) {
                                if (refererInput.isEmpty()) {
                                    Text(
                                        text = "https://example.com/",
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 12.sp,
                                        color = NS_PLACEHOLDER,
                                    )
                                }
                                BasicTextField(
                                    value = refererInput,
                                    onValueChange = onRefererChange,
                                    singleLine = true,
                                    textStyle = TextStyle(
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 12.sp,
                                        color = Color.White,
                                    ),
                                    cursorBrush = SolidColor(NS_ACCENT),
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }

                            Text(
                                text = "Custom browser ID (User-Agent)",
                                fontFamily = JioHotstarFontFamily,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFFCFD4CB),
                            )

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(13.dp))
                                    .background(NS_INPUT_BG)
                                    .border(0.5.dp, NS_BORDER, RoundedCornerShape(13.dp))
                                    .padding(horizontal = 12.dp, vertical = 11.dp),
                            ) {
                                if (userAgentInput.isEmpty()) {
                                    Text(
                                        text = "Leave blank to use default browser",
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 12.sp,
                                        color = NS_PLACEHOLDER,
                                    )
                                }
                                BasicTextField(
                                    value = userAgentInput,
                                    onValueChange = onUserAgentChange,
                                    minLines = 2,
                                    maxLines = 3,
                                    textStyle = TextStyle(
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 12.sp,
                                        color = Color.White,
                                    ),
                                    cursorBrush = SolidColor(NS_ACCENT),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }

                            LazyRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                items(SmartStreamInputParser.USER_AGENT_PRESETS, key = { it.label }) { preset ->
                                    val active = userAgentInput.trim() == preset.value
                                    Box(
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(if (active) NS_ACCENT else NS_SECONDARY_BTN)
                                            .border(0.5.dp, if (active) NS_ACCENT else NS_BORDER, CircleShape)
                                            .clickable { onUserAgentChange(preset.value) }
                                            .padding(horizontal = 10.dp, vertical = 5.dp),
                                    ) {
                                        Text(
                                            text = preset.label,
                                            fontFamily = JioHotstarFontFamily,
                                            fontSize = 11.sp,
                                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                            color = if (active) NS_ACCENT_INK else NS_TEXT_PRIMARY,
                                        )
                                    }
                                }
                            }

                            Text(
                                text = "Origin URL",
                                fontFamily = JioHotstarFontFamily,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFFCFD4CB),
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(13.dp))
                                    .background(NS_INPUT_BG)
                                    .border(0.5.dp, NS_BORDER, RoundedCornerShape(13.dp))
                                    .padding(horizontal = 12.dp, vertical = 11.dp),
                            ) {
                                if (originInput.isEmpty()) {
                                    Text(
                                        text = "https://example.com",
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 12.sp,
                                        color = NS_PLACEHOLDER,
                                    )
                                }
                                BasicTextField(
                                    value = originInput,
                                    onValueChange = onOriginChange,
                                    singleLine = true,
                                    textStyle = TextStyle(
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 12.sp,
                                        color = Color.White,
                                    ),
                                    cursorBrush = SolidColor(NS_ACCENT),
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }

                            Text(
                                text = "Cookie header",
                                fontFamily = JioHotstarFontFamily,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFFCFD4CB),
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(13.dp))
                                    .background(NS_INPUT_BG)
                                    .border(0.5.dp, NS_BORDER, RoundedCornerShape(13.dp))
                                    .padding(horizontal = 12.dp, vertical = 11.dp),
                            ) {
                                if (cookieInput.isEmpty()) {
                                    Text(
                                        text = "session=...; token=...",
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 12.sp,
                                        color = NS_PLACEHOLDER,
                                    )
                                }
                                BasicTextField(
                                    value = cookieInput,
                                    onValueChange = onCookieChange,
                                    minLines = 1,
                                    maxLines = 3,
                                    textStyle = TextStyle(
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 12.sp,
                                        color = Color.White,
                                    ),
                                    cursorBrush = SolidColor(NS_ACCENT),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }

                            Text(
                                text = "Authorization header",
                                fontFamily = JioHotstarFontFamily,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFFCFD4CB),
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(13.dp))
                                    .background(NS_INPUT_BG)
                                    .border(0.5.dp, NS_BORDER, RoundedCornerShape(13.dp))
                                    .padding(horizontal = 12.dp, vertical = 11.dp),
                            ) {
                                if (authInput.isEmpty()) {
                                    Text(
                                        text = "Bearer ...",
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 12.sp,
                                        color = NS_PLACEHOLDER,
                                    )
                                }
                                BasicTextField(
                                    value = authInput,
                                    onValueChange = onAuthChange,
                                    singleLine = true,
                                    textStyle = TextStyle(
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 12.sp,
                                        color = Color.White,
                                    ),
                                    cursorBrush = SolidColor(NS_ACCENT),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }

                            Text(
                                text = "Extra headers (Key: Value per line)",
                                fontFamily = JioHotstarFontFamily,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFFCFD4CB),
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(13.dp))
                                    .background(NS_INPUT_BG)
                                    .border(0.5.dp, NS_BORDER, RoundedCornerShape(13.dp))
                                    .padding(horizontal = 12.dp, vertical = 11.dp),
                            ) {
                                if (extraHeadersInput.isEmpty()) {
                                    Text(
                                        text = "X-Custom-Token: value\nAccept-Language: en-US",
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.5.sp,
                                        color = NS_PLACEHOLDER,
                                    )
                                }
                                BasicTextField(
                                    value = extraHeadersInput,
                                    onValueChange = onExtraHeadersChange,
                                    minLines = 2,
                                    maxLines = 4,
                                    textStyle = TextStyle(
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.5.sp,
                                        color = Color.White,
                                    ),
                                    cursorBrush = SolidColor(NS_ACCENT),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }

                            Spacer(modifier = Modifier.height(2.dp))

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(42.dp)
                                    .clip(CircleShape)
                                    .background(NS_ACCENT)
                                    .bouncyPress(0.97f)
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = remember { RoundedHighlight(21.dp, color = Color.Black.copy(alpha = 0.10f)) },
                                        onClick = onApplyHeaders,
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "Save Headers",
                                    fontFamily = JioHotstarFontFamily,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = NS_ACCENT_INK,
                                )
                            }
                        }
                    }
                }
            }
        }

        item(key = "eng_security_note") {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = NS_CARD_DARK,
                border = BorderStroke(0.5.dp, NS_BORDER),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Security,
                        contentDescription = null,
                        tint = NS_ACCENT,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "Every link is checked before playing or saving to block unsafe URLs, trackers, and fake non-video files automatically.",
                        fontFamily = JioHotstarFontFamily,
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp,
                        color = NS_TEXT_MUTED,
                    )
                }
            }
        }
    }
}

// Bottom dock (mini-player when active + floating 4-slot capsule nav)

@Composable
private fun StreamBottomDock(
    activeTab: NetworkStreamTab,
    activeDownloads: List<NetworkDownloadItem>,
    playbackSnapshot: PlaybackStateSnapshot,
    playbackController: PlaybackController?,
    showMiniPlayer: Boolean,
    onSelectTab: (NetworkStreamTab) -> Unit,
    onOpenPlayer: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val dockTabs = remember {
        listOf(
            MochyNavTabItem(
                title = "Stream",
                unlitIconRes = CoreUiR.drawable.ic_nav_home_outline,
                litIconRes = CoreUiR.drawable.ic_nav_home_filled,
                iconSize = 22.dp,
            ),
            MochyNavTabItem(
                title = "Protocols",
                unlitIconRes = CoreUiR.drawable.ic_nav_search_outline,
                litIconRes = CoreUiR.drawable.ic_nav_search_filled,
                iconSize = 22.dp,
            ),
            MochyNavTabItem(
                title = "Library",
                unlitVector = Icons.Outlined.VideoLibrary,
                litVector = Icons.Rounded.VideoLibrary,
                iconSize = 23.dp,
            ),
            MochyNavTabItem(
                title = "Settings",
                unlitVector = Icons.Outlined.Settings,
                litVector = Icons.Rounded.Settings,
                iconSize = 23.dp,
            ),
        )
    }
    val selectedIndex = when (activeTab) {
        NetworkStreamTab.STREAM -> 0
        NetworkStreamTab.SEARCH -> 1
        NetworkStreamTab.LIBRARY -> 2
        NetworkStreamTab.HEADERS -> 3
    }
    val runningDownloads = activeDownloads.filter { it.status == NetworkDownloadStatus.DOWNLOADING }
    val isDownloading = runningDownloads.isNotEmpty()
    val knownTotal = runningDownloads.sumOf { if (it.totalBytes > 0L) it.totalBytes else 0L }
    val knownDone = runningDownloads.sumOf {
        if (it.totalBytes > 0L) it.downloadedBytes.coerceAtMost(it.totalBytes) else 0L
    }
    val targetDownloadFraction = if (knownTotal > 0L) {
        (knownDone.toFloat() / knownTotal.toFloat()).coerceIn(0f, 1f)
    } else if (isDownloading) {
        0.18f
    } else {
        0f
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    0.0f to Color.Transparent,
                    0.35f to NS_DOCK_BG.copy(alpha = 0.88f),
                    1.0f to NS_DOCK_BG,
                ),
            )
            .navigationBarsPadding()
            .padding(top = 12.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (showMiniPlayer && playbackController != null && playbackSnapshot.currentItem != null) {
            MochyMiniPlayerPill(
                playbackController = playbackController,
                playbackState = playbackSnapshot,
                onOpenPlayer = onOpenPlayer,
                horizontalInset = 14.dp,
            )
        }

        // Sliding liquid-pill floating capsule bar
        MochyFloatingCapsuleBar(
            tabs = dockTabs,
            selectedTabIndex = selectedIndex,
            onTabSelected = { index ->
                val target = when (index) {
                    0 -> NetworkStreamTab.STREAM
                    1 -> NetworkStreamTab.SEARCH
                    2 -> NetworkStreamTab.LIBRARY
                    else -> NetworkStreamTab.HEADERS
                }
                onSelectTab(target)
            },
            height = 58.dp,
            baseColor = Color(0xFF141613),
            outlineColor = Color.White.copy(alpha = 0.11f),
            highlightColor = Color(0xFFB5BAB1).copy(alpha = 0.22f),
            persistTransitionState = false,
            modifier = Modifier.padding(horizontal = 24.dp),
            iconOverlay = { index, defaultIcon ->
                if (index == 2) {
                    StreamLibraryDownloadBadge(
                        isDownloading = isDownloading,
                        progressFraction = targetDownloadFraction,
                        icon = defaultIcon,
                    )
                } else {
                    defaultIcon()
                }
            },
        )
    }
}

/**
 * Mochy Music-inspired Library nav icon morph: smoothly shrinks the VideoLibrary icon and pops a
 * circular download progress badge while active Network Stream downloads run, then restores it.
 */
@Composable
private fun StreamLibraryDownloadBadge(
    isDownloading: Boolean,
    progressFraction: Float,
    icon: @Composable () -> Unit,
) {
    val iconScale = remember { Animatable(1f) }
    val badgeScale = remember { Animatable(0f) }
    val smoothProgress by animateFloatAsState(
        targetValue = if (isDownloading) progressFraction else 1f,
        animationSpec = tween(durationMillis = 420),
        label = "streamLibDownloadProgress",
    )

    LaunchedEffect(isDownloading) {
        if (isDownloading) {
            iconScale.animateTo(0f, tween(150, easing = FastOutLinearInEasing))
            badgeScale.animateTo(1f, spring(dampingRatio = 0.48f, stiffness = 420f))
        } else if (badgeScale.value > 0f) {
            delay(450L)
            badgeScale.animateTo(1.12f, tween(110))
            badgeScale.animateTo(0f, tween(140, easing = FastOutLinearInEasing))
            iconScale.animateTo(1f, spring(dampingRatio = 0.52f, stiffness = 420f))
        }
    }

    Box(contentAlignment = Alignment.Center) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.graphicsLayer {
                scaleX = iconScale.value
                scaleY = iconScale.value
            },
        ) {
            icon()
        }

        if (badgeScale.value > 0.001f) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(25.dp)
                    .graphicsLayer {
                        scaleX = badgeScale.value
                        scaleY = badgeScale.value
                    },
            ) {
                Icon(
                    imageVector = Icons.Rounded.ArrowDownward,
                    contentDescription = "Downloading streams",
                    tint = Color.White,
                    modifier = Modifier.size(12.dp),
                )
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val stroke = 2.dp.toPx()
                    val inset = stroke / 2f
                    val arcSize = Size(size.width - stroke, size.height - stroke)
                    drawCircle(
                        color = Color.White.copy(alpha = 0.28f),
                        radius = size.minDimension / 2f - inset,
                        style = Stroke(stroke),
                    )
                    drawArc(
                        color = NS_ACCENT_DOT,
                        startAngle = -90f,
                        sweepAngle = 360f * smoothProgress.coerceIn(0.05f, 1f),
                        useCenter = false,
                        topLeft = Offset(inset, inset),
                        size = arcSize,
                        style = Stroke(stroke, cap = StrokeCap.Round),
                    )
                }
            }
        }
    }
}

// Stream options bottom sheet

@Composable
private fun StreamOptionsBottomSheet(
    entry: NetworkStreamHistoryEntry,
    onDismiss: () -> Unit,
    onPlay: () -> Unit,
    onDownload: () -> Unit,
    onLoadIntoInput: () -> Unit,
    onToggleFavorite: () -> Unit,
    onCopyUrl: () -> Unit,
    onShareUrl: () -> Unit,
    onRemove: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.65f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            ),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Surface(
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            color = NS_SHEET_BG,
            border = BorderStroke(0.5.dp, NS_BORDER_STRONG),
            modifier = Modifier
                .fillMaxWidth()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                ),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .width(40.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.22f)),
                )
                Spacer(modifier = Modifier.height(16.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    StreamThumbnailPreview(
                        thumbnailRef = entry.thumbnailUrl,
                        formatBadge = entry.formatHint,
                        durationLabel = "",
                        showEqBars = false,
                        cornerRadius = 12.dp,
                        modifier = Modifier.size(48.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = entry.title,
                            fontFamily = JioHotstarFontFamily,
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = entry.url,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.5.sp,
                            color = NS_TEXT_MUTED,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                HorizontalDivider(thickness = 0.5.dp, color = NS_DIVIDER)
                Spacer(modifier = Modifier.height(12.dp))

                // 2-column Play stream / Download pills
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                            .clip(CircleShape)
                            .background(NS_ACCENT)
                            .bouncyPress(0.96f)
                            .clickable(onClick = onPlay),
                        contentAlignment = Alignment.Center,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                tint = NS_ACCENT_INK,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = "Play stream",
                                fontFamily = JioHotstarFontFamily,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = NS_ACCENT_INK,
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF262A24))
                            .border(0.5.dp, NS_BORDER, CircleShape)
                            .bouncyPress(0.96f)
                            .clickable(onClick = onDownload),
                        contentAlignment = Alignment.Center,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Download,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(17.dp),
                            )
                            Text(
                                text = "Download",
                                fontFamily = JioHotstarFontFamily,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                SheetActionRow(
                    label = "Load URL into stream box",
                    icon = Icons.Rounded.ContentPaste,
                    iconTint = Color(0xFF9CA198),
                    textColor = Color(0xFFE4E8E1),
                    onClick = onLoadIntoInput,
                )
                SheetActionRow(
                    label = if (entry.isFavorite) "Remove from Favorites" else "Save to Favorites",
                    icon = if (entry.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    iconTint = NS_ACCENT,
                    textColor = Color(0xFFE4E8E1),
                    onClick = onToggleFavorite,
                )
                SheetActionRow(
                    label = "Copy URL",
                    icon = NextIcons.Copy,
                    iconTint = Color(0xFF9CA198),
                    textColor = Color(0xFFE4E8E1),
                    onClick = onCopyUrl,
                )
                SheetActionRow(
                    label = "Share URL",
                    icon = NextIcons.Share,
                    iconTint = Color(0xFF9CA198),
                    textColor = Color(0xFFE4E8E1),
                    onClick = onShareUrl,
                )
                SheetActionRow(
                    label = "Remove from Recent played",
                    icon = Icons.Rounded.Close,
                    iconTint = NS_DANGER,
                    textColor = NS_DANGER,
                    onClick = onRemove,
                )
                Spacer(modifier = Modifier.height(6.dp))
            }
        }
    }
}

// Shared building blocks

@Composable
private fun GlassCircleButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(NS_CONTROL_GLASS)
            .border(0.5.dp, NS_BORDER, CircleShape)
            .bouncyPress(0.92f)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = remember { RoundedHighlight(20.dp) },
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = Color.White.copy(alpha = 0.92f),
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun NetworkStreamProfileAvatar(
    profilePicUri: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    Box(
        modifier = modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(NS_CONTROL_GLASS)
            .border(0.5.dp, NS_BORDER, CircleShape)
            .bouncyPress(0.92f)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = remember { RoundedHighlight(20.dp) },
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (!profilePicUri.isNullOrBlank()) {
            val model = if (profilePicUri.contains("://")) profilePicUri else "file://$profilePicUri"
            val request = remember(model, context) {
                ImageRequest.Builder(context)
                    .data(model)
                    .crossfade(true)
                    .build()
            }
            AsyncImage(
                model = request,
                placeholder = painterResource(id = CoreUiR.drawable.person),
                error = painterResource(id = CoreUiR.drawable.person),
                contentDescription = "Profile",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape),
            )
        } else {
            Icon(
                painter = painterResource(id = CoreUiR.drawable.person),
                contentDescription = "Profile",
                tint = Color.White.copy(alpha = 0.92f),
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun TabScreenHeader(
    title: String,
    subtitle: String,
    onBack: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(NS_SURFACE_ALT)
                .border(0.5.dp, NS_BORDER, CircleShape)
                .bouncyPress(0.92f)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = remember { RoundedHighlight(20.dp) },
                    onClick = onBack,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = "Back to Stream",
                tint = Color.White,
                modifier = Modifier.size(20.dp),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontFamily = JioHotstarFontFamily,
                fontSize = 21.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.4).sp,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                fontFamily = JioHotstarFontFamily,
                fontSize = 12.5.sp,
                color = NS_TEXT_MUTED,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun LibrarySegmentPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val bg by animateColorAsState(
        targetValue = if (selected) NS_ACCENT else NS_SURFACE_ALT,
        animationSpec = tween(160),
        label = "libSegBg",
    )
    val ink by animateColorAsState(
        targetValue = if (selected) NS_ACCENT_INK else Color(0xFFB0B5AC),
        animationSpec = tween(160),
        label = "libSegInk",
    )
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(bg)
            .border(0.5.dp, if (selected) Color.Transparent else NS_BORDER, CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 7.dp),
    ) {
        Text(
            text = label,
            fontFamily = JioHotstarFontFamily,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = ink,
        )
    }
}

@Composable
private fun LibraryEmptyCard(
    title: String,
    message: String,
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = NS_CARD_DARK,
        border = BorderStroke(0.5.dp, NS_BORDER),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = title,
                fontFamily = JioHotstarFontFamily,
                fontSize = 15.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                textAlign = TextAlign.Center,
            )
            Text(
                text = message,
                fontFamily = JioHotstarFontFamily,
                fontSize = 13.sp,
                color = Color(0xFF959A91),
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun RecentStreamCompactRow(
    entry: NetworkStreamHistoryEntry,
    isActive: Boolean,
    isPlaying: Boolean,
    onPlay: () -> Unit,
    onOpenMenu: () -> Unit,
    onThumbnailResolved: (String, Long) -> Unit,
) {
    val context = LocalContext.current
    val appContext = remember(context) { context.applicationContext }

    // Lazily populate missing thumbnails from cache, In-App file, or direct progressive MP4/WebM URL
    LaunchedEffect(entry.url, entry.thumbnailUrl, entry.isDownloadedInApp) {
        val currentThumb = entry.thumbnailUrl
        val hasValidLocal = currentThumb != null &&
            currentThumb.startsWith("/") &&
            File(currentThumb).let { it.isFile && it.length() > 0L }
        val hasRemoteThumb = currentThumb != null &&
            (currentThumb.startsWith("https://", ignoreCase = true) ||
                currentThumb.startsWith("http://", ignoreCase = true))
        if (hasValidLocal || hasRemoteThumb) return@LaunchedEffect

        val resolved = withContext(Dispatchers.IO) {
            NetworkStreamThumbnailCache.getCachedThumbPath(appContext, entry.url)?.let { cached ->
                return@withContext NetworkStreamThumbnailCache.ThumbExtractionResult(cached, 0L)
            }
            val inAppFile = NetworkStreamDownloader.findInAppFile(appContext, entry.url, entry.title)
            if (inAppFile != null) {
                return@withContext NetworkStreamThumbnailCache.extractFromLocalFile(
                    context = appContext,
                    urlKey = entry.url,
                    localPathOrUri = inAppFile.absolutePath,
                )
            }
            if (isDirectProgressiveVideoUrl(entry.url)) {
                return@withContext NetworkStreamThumbnailCache.extractFromRemoteDirectVideo(
                    context = appContext,
                    urlKey = entry.url,
                    directUrl = entry.url,
                )
            }
            null
        }
        if (resolved != null) {
            onThumbnailResolved(resolved.path, resolved.durationMs)
        }
    }

    val relativeTime = remember(entry.lastPlayedAtMs) { formatRelativeTime(entry.lastPlayedAtMs) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = remember { RoundedHighlight(16.dp) },
                onClick = onPlay,
            )
            .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        StreamThumbnailPreview(
            thumbnailRef = entry.thumbnailUrl,
            formatBadge = entry.formatHint,
            durationLabel = "",
            showEqBars = isPlaying,
            cornerRadius = 12.dp,
            modifier = Modifier.size(54.dp),
        )

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = entry.title,
                fontFamily = JioHotstarFontFamily,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (isActive) NS_ACTIVE_TITLE else Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${entry.formatHint} · ${entry.hostLabel} · $relativeTime",
                fontFamily = JioHotstarFontFamily,
                fontSize = 12.5.sp,
                color = NS_TEXT_MUTED,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(NS_ICON_CIRCLE)
                .bouncyPress(0.90f)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = remember { RoundedHighlight(17.dp) },
                    onClick = onOpenMenu,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.MoreHoriz,
                contentDescription = "More options for ${entry.title}",
                tint = Color(0xFFCFD4CB),
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun EngineToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = { onCheckedChange(!checked) },
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontFamily = JioHotstarFontFamily,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
            )
            Text(
                text = subtitle,
                fontFamily = JioHotstarFontFamily,
                fontSize = 12.sp,
                color = Color(0xFF8E8E93),
            )
        }
        MochiSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
        )
    }
}

@Composable
private fun SheetActionRow(
    label: String,
    icon: ImageVector,
    iconTint: Color,
    textColor: Color,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = remember { RoundedHighlight(14.dp) },
                onClick = onClick,
            )
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            fontFamily = JioHotstarFontFamily,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            color = textColor,
        )
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun StreamBackdropImage(
    thumbnailRef: String,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val imageModel = remember(thumbnailRef) { buildStreamImageRequest(context, thumbnailRef) }
    if (imageModel != null) {
        AsyncImage(
            model = imageModel,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier,
        )
    }
}

@Composable
private fun StreamThumbnailPreview(
    thumbnailRef: String?,
    formatBadge: String,
    durationLabel: String,
    showEqBars: Boolean,
    cornerRadius: Dp = 12.dp,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val shape = remember(cornerRadius) { RoundedCornerShape(cornerRadius) }
    var imageFailed by remember(thumbnailRef) { mutableStateOf(false) }
    var imageLoaded by remember(thumbnailRef) { mutableStateOf(false) }

    val imageModel = remember(thumbnailRef) {
        thumbnailRef?.let { buildStreamImageRequest(context, it) }
    }

    Box(
        modifier = modifier
            .clip(shape)
            .background(
                Brush.linearGradient(
                    colors = listOf(Color(0xFF232721), Color(0xFF151814)),
                ),
            )
            .border(0.5.dp, Color.White.copy(alpha = 0.09f), shape),
    ) {
        if (imageModel == null || imageFailed || !imageLoaded) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Movie,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.25f),
                    modifier = Modifier.size(22.dp),
                )
            }
        }

        if (imageModel != null && !imageFailed) {
            AsyncImage(
                model = imageModel,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                onState = { state ->
                    when (state) {
                        is AsyncImagePainter.State.Success -> {
                            imageLoaded = true
                            imageFailed = false
                        }
                        is AsyncImagePainter.State.Error -> {
                            imageLoaded = false
                            imageFailed = true
                        }
                        else -> Unit
                    }
                },
            )
        }

        if (showEqBars) {
            val infiniteTransition = rememberInfiniteTransition(label = "eqBars")
            val bar1 by infiniteTransition.animateFloat(
                initialValue = 5f,
                targetValue = 15f,
                animationSpec = infiniteRepeatable(tween(420, easing = LinearEasing), RepeatMode.Reverse),
                label = "eq1",
            )
            val bar2 by infiniteTransition.animateFloat(
                initialValue = 14f,
                targetValue = 6f,
                animationSpec = infiniteRepeatable(tween(370, easing = LinearEasing), RepeatMode.Reverse),
                label = "eq2",
            )
            val bar3 by infiniteTransition.animateFloat(
                initialValue = 8f,
                targetValue = 16f,
                animationSpec = infiniteRepeatable(tween(470, easing = LinearEasing), RepeatMode.Reverse),
                label = "eq3",
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.48f)),
                contentAlignment = Alignment.Center,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.width(3.dp).height(bar1.dp).clip(CircleShape).background(Color(0xFFE6EBE2)))
                    Box(Modifier.width(3.dp).height(bar2.dp).clip(CircleShape).background(Color(0xFFE6EBE2)))
                    Box(Modifier.width(3.dp).height(bar3.dp).clip(CircleShape).background(Color(0xFFE6EBE2)))
                }
            }
        } else if (formatBadge.isNotBlank()) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(4.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color.Black.copy(alpha = 0.68f))
                    .padding(horizontal = 4.dp, vertical = 1.dp),
            ) {
                Text(
                    text = formatBadge.take(5).uppercase(Locale.US),
                    fontFamily = JioHotstarFontFamily,
                    fontSize = 8.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White.copy(alpha = 0.92f),
                )
            }
        }

        if (durationLabel.isNotBlank() && !showEqBars) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(4.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color.Black.copy(alpha = 0.72f))
                    .padding(horizontal = 4.dp, vertical = 1.dp),
            ) {
                Text(
                    text = durationLabel,
                    fontFamily = JioHotstarFontFamily,
                    fontSize = 8.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                )
            }
        }
    }
}

@Composable
private fun DownloadChoiceRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = remember { RoundedHighlight(12.dp) },
                onClick = onClick,
            )
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(NS_SECONDARY_BTN)
                .border(0.5.dp, NS_BORDER_STRONG, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = NS_ACCENT,
                modifier = Modifier.size(20.dp),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontFamily = JioHotstarFontFamily,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = NS_TEXT_PRIMARY,
            )
            Text(
                text = subtitle,
                fontFamily = JioHotstarFontFamily,
                fontSize = 12.sp,
                color = NS_TEXT_MUTED,
            )
        }
    }
}

@Composable
private fun StreamDownloadRow(
    item: NetworkDownloadItem,
    onPlay: () -> Unit,
    onCancel: () -> Unit,
    onPause: () -> Unit = {},
    onRetry: () -> Unit = {},
    onDelete: () -> Unit,
) {
    val context = LocalContext.current
    val isDownloading = item.status == NetworkDownloadStatus.DOWNLOADING
    val isPaused = item.status == NetworkDownloadStatus.PAUSED
    val isCompleted = item.status == NetworkDownloadStatus.COMPLETED
    val isFailed = item.status == NetworkDownloadStatus.FAILED

    val progressFraction = if (item.totalBytes > 0L) {
        (item.downloadedBytes.toFloat() / item.totalBytes.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    val hasKnownTotal = item.totalBytes > 0L
    val percentStr = String.format(java.util.Locale.US, "%.1f%%", progressFraction * 100f)

    val thumbPath by produceState<String?>(
        initialValue = null,
        key1 = item.sourceUrl,
        key2 = item.localUriString,
        key3 = isCompleted,
    ) {
        val key = item.sourceUrl.takeIf { it.isNotBlank() } ?: item.localUriString.orEmpty()
        value = if (key.isBlank()) {
            null
        } else {
            withContext(Dispatchers.IO) {
                NetworkStreamThumbnailCache.getCachedThumbPath(context.applicationContext, key)
            }
        }
    }

    if (isCompleted) {
        // Completed row styled directly after TelegramDownloadsSheet's CompletedLiquidGlassDownloadRow
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(MochiTokens.CardSurface)
                .border(0.75.dp, MochiTokens.HairlineBorder, RoundedCornerShape(16.dp))
                .clickable(onClick = onPlay)
                .padding(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(width = 88.dp, height = 56.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF14161F)),
                ) {
                    StreamThumbnailPreview(
                        thumbnailRef = thumbPath,
                        formatBadge = "",
                        durationLabel = "",
                        showEqBars = false,
                        cornerRadius = 12.dp,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.28f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = "Play",
                            tint = Color.White,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = MochiTokens.SuccessAccent,
                            modifier = Modifier.size(12.dp),
                        )
                        Text(
                            text = "Downloaded",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = MochiTokens.SuccessAccent,
                        )
                        Text(
                            text = "•",
                            fontSize = 11.sp,
                            color = MochiTokens.SubtleText,
                        )
                        Text(
                            text = "${formatStreamBytes(item.downloadedBytes)} · ${item.destination.label}",
                            style = MaterialTheme.typography.bodySmall,
                            fontSize = 11.sp,
                            color = MochiTokens.SubtleText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.28f))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onDelete,
                        )
                        .bouncyPress(),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Delete download",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
        return
    }

    // Active / Paused / Failed / Cancelled card styled directly after TelegramDownloadsSheet's 178.dp card
    val accentTint = when {
        isPaused -> MochiTokens.PausedAccent
        isFailed -> MochiTokens.DestructiveAccent
        else -> Color.White
    }
    val statusBadgeText = when (item.status) {
        NetworkDownloadStatus.DOWNLOADING -> "Downloading"
        NetworkDownloadStatus.PAUSED -> "Paused"
        NetworkDownloadStatus.FAILED -> "Failed"
        NetworkDownloadStatus.CANCELLED -> "Cancelled"
        NetworkDownloadStatus.COMPLETED -> "Downloaded"
    }
    val etaText = if (isDownloading && hasKnownTotal && item.speedBytesPerSec > 0L && item.downloadedBytes < item.totalBytes) {
        val secs = ((item.totalBytes - item.downloadedBytes) / item.speedBytesPerSec).coerceAtLeast(0L)
        when {
            secs < 60L -> String.format(java.util.Locale.US, "ETA 00:%02d", secs)
            secs < 3600L -> String.format(java.util.Locale.US, "ETA %02d:%02d", secs / 60L, secs % 60L)
            else -> String.format(java.util.Locale.US, "ETA %dh %02dm", secs / 3600L, (secs % 3600L) / 60L)
        }
    } else {
        "ETA --:--"
    }
    val telemetryLine = when (item.status) {
        NetworkDownloadStatus.DOWNLOADING -> if (hasKnownTotal) {
            "[$percentStr] ${formatStreamBytes(item.downloadedBytes)} / ${formatStreamBytes(item.totalBytes)} • ${formatStreamBytes(item.speedBytesPerSec)}/s • $etaText"
        } else {
            "${formatStreamBytes(item.downloadedBytes)} • ${formatStreamBytes(item.speedBytesPerSec)}/s"
        }
        NetworkDownloadStatus.PAUSED -> if (hasKnownTotal) {
            "[$percentStr] ${formatStreamBytes(item.downloadedBytes)} / ${formatStreamBytes(item.totalBytes)} • Paused"
        } else {
            "${formatStreamBytes(item.downloadedBytes)} • Paused"
        }
        NetworkDownloadStatus.FAILED -> item.errorMessage?.takeIf { it.isNotBlank() } ?: "Download failed • tap Retry"
        NetworkDownloadStatus.CANCELLED -> "${item.destination.label} • Cancelled"
        NetworkDownloadStatus.COMPLETED -> "${item.destination.label} • ${formatStreamBytes(item.downloadedBytes)}"
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(178.dp)
            .shadow(
                elevation = 8.dp,
                shape = RoundedCornerShape(20.dp),
                spotColor = Color.Black.copy(alpha = 0.45f),
            )
            .clip(RoundedCornerShape(20.dp))
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.34f),
                        Color.White.copy(alpha = 0.10f),
                        Color.White.copy(alpha = 0.04f),
                    ),
                ),
                shape = RoundedCornerShape(20.dp),
            )
            .background(Color(0xFF13151D)),
    ) {
        // Dark movie tile backdrop
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.linearGradient(
                        colors = listOf(Color(0xFF181A22), Color(0xFF0F1017)),
                    ),
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Movie,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.12f),
                modifier = Modifier.size(44.dp),
            )
        }

        // Full-bleed thumbnail when cached
        if (!thumbPath.isNullOrBlank()) {
            StreamThumbnailPreview(
                thumbnailRef = thumbPath,
                formatBadge = "",
                durationLabel = "",
                showEqBars = false,
                cornerRadius = 0.dp,
                modifier = Modifier.fillMaxSize(),
            )
        }

        // Progress fill tint across thumbnail
        if (progressFraction > 0f && (isDownloading || isPaused)) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(progressFraction)
                    .background(
                        if (isPaused) MochiTokens.PausedAccent.copy(alpha = 0.22f)
                        else Color.White.copy(alpha = 0.16f),
                    ),
            )
        } else if (isFailed) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MochiTokens.DestructiveAccent.copy(alpha = 0.10f)),
            )
        }

        // Top & bottom scrims for crisp readability
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(68.dp)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color(0xF008090D), Color(0xA008090D), Color.Transparent),
                    ),
                ),
        )
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(100.dp)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color.Transparent, Color(0xB308090D), Color(0xF808090D)),
                    ),
                ),
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            // Top bar: Left status/size chips, Right circular action buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(Color(0xEE161822))
                            .border(0.6.dp, Color.White.copy(alpha = 0.20f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Movie,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(14.dp),
                        )
                    }

                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xE614151A))
                            .border(0.6.dp, accentTint.copy(alpha = if (isDownloading) 0.26f else 0.45f), RoundedCornerShape(8.dp))
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = when {
                                    isPaused -> Icons.Rounded.Pause
                                    isFailed -> Icons.Rounded.ErrorOutline
                                    else -> Icons.Rounded.ArrowDownward
                                },
                                contentDescription = null,
                                tint = accentTint,
                                modifier = Modifier.size(11.dp),
                            )
                            Text(
                                text = statusBadgeText,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = accentTint,
                            )
                        }
                    }

                    if (hasKnownTotal) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xEE161822))
                                .border(0.6.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(8.dp))
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        ) {
                            Text(
                                text = formatStreamBytes(item.totalBytes),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White.copy(alpha = 0.92f),
                            )
                        }
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (isDownloading) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(MochiTokens.CardSurface.copy(alpha = 0.92f))
                                .border(0.75.dp, Color.White.copy(alpha = 0.20f), CircleShape)
                                .clickable(onClick = onPause)
                                .bouncyPress(),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Pause,
                                contentDescription = "Pause download",
                                tint = Color.White,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    } else if (isPaused || item.sourceUrl.isNotBlank()) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(
                                    if (isPaused) MochiTokens.PausedAccent.copy(alpha = 0.24f)
                                    else MochiTokens.CardSurface.copy(alpha = 0.92f),
                                )
                                .border(0.75.dp, Color.White.copy(alpha = 0.20f), CircleShape)
                                .clickable(onClick = onRetry)
                                .bouncyPress(),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = if (isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Refresh,
                                contentDescription = if (isPaused) "Resume download" else "Retry download",
                                tint = if (isPaused) MochiTokens.PausedAccent else Color.White,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.38f))
                            .border(0.75.dp, Color.White.copy(alpha = 0.22f), CircleShape)
                            .clickable(onClick = if (isDownloading) onCancel else onDelete)
                            .bouncyPress(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = if (isDownloading) Icons.Rounded.Close else Icons.Rounded.DeleteOutline,
                            contentDescription = if (isDownloading) "Cancel download" else "Delete download",
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            // Bottom title + monospace telemetry
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.Bold,
                        shadow = Shadow(
                            color = Color.Black.copy(alpha = 0.90f),
                            offset = Offset(2f, 2f),
                            blurRadius = 3f,
                        ),
                    ),
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = telemetryLine,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        shadow = Shadow(
                            color = Color.Black.copy(alpha = 0.95f),
                            offset = Offset(2f, 2f),
                            blurRadius = 3f,
                        ),
                    ),
                    color = when {
                        isPaused -> MochiTokens.PausedAccent
                        isFailed -> MochiTokens.DestructiveAccent
                        else -> Color(0xFFE5E7EB)
                    },
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        if (isDownloading || isPaused) {
            if (hasKnownTotal) {
                LinearProgressIndicator(
                    progress = { progressFraction },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(4.dp),
                    color = if (isPaused) MochiTokens.PausedAccent else Color.White,
                    trackColor = Color.White.copy(alpha = 0.16f),
                    strokeCap = StrokeCap.Round,
                )
            } else if (isDownloading) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(4.dp),
                    color = Color.White,
                    trackColor = Color.White.copy(alpha = 0.16f),
                    strokeCap = StrokeCap.Round,
                )
            }
        }
    }
}

private fun buildStreamImageRequest(context: Context, rawRef: String): ImageRequest? {
    val raw = rawRef.trim().takeIf { it.isNotBlank() } ?: return null
    return when {
        raw.startsWith("https://", ignoreCase = true) ||
            raw.startsWith("http://", ignoreCase = true) ||
            raw.startsWith("content://", ignoreCase = true) -> {
            ImageRequest.Builder(context)
                .data(raw)
                .crossfade(true)
                .build()
        }
        raw.startsWith("/") -> {
            val f = File(raw)
            if (f.isFile && f.length() > 0L) {
                ImageRequest.Builder(context)
                    .data(f)
                    .crossfade(true)
                    .build()
            } else {
                null
            }
        }
        else -> null
    }
}

private fun formatStreamBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 MB"
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    val gb = mb / 1024.0
    return when {
        gb >= 1.0 -> String.format(Locale.US, "%.2f GB", gb)
        mb >= 1.0 -> String.format(Locale.US, "%.1f MB", mb)
        else -> String.format(Locale.US, "%.0f KB", kb.coerceAtLeast(1.0))
    }
}

private fun normalizeStreamInput(raw: String): String = StreamHostDetector.normalizeUrl(raw)

private fun detectNetworkStreamInfo(raw: String): NetworkStreamDescriptor {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) {
        return NetworkStreamDescriptor(
            badge = "STREAM",
            isPlayable = false,
            hostKind = StreamHostKind.DIRECT,
        )
    }
    val lower = trimmed.lowercase(Locale.US)
    val hasControlChars = trimmed.any { it == '\n' || it == '\r' || it == '\u0000' }
    val hasSchemeOrHost = !hasControlChars && ("://" in lower || (trimmed.contains('.') && trimmed.none { it.isWhitespace() }))
    val hostKind = StreamHostDetector.detectHostKind(trimmed)
    val badge = when (hostKind) {
        StreamHostKind.DIRECT -> when {
            lower.startsWith("tdlib://") -> "TG"
            lower.contains(".m3u8") -> "HLS"
            lower.contains(".mpd") -> "DASH"
            lower.startsWith("rtsp://") -> "RTSP"
            lower.startsWith("rtmp://") -> "RTMP"
            lower.startsWith("udp://") || lower.startsWith("rtp://") -> "UDP"
            lower.contains(".mkv") -> "MKV"
            lower.contains(".webm") -> "WEBM"
            lower.contains(".mp4") -> "MP4"
            else -> "STREAM"
        }
        else -> hostKind.badge
    }
    val normalizedForCheck = normalizeStreamInput(trimmed)
    val playable = hasSchemeOrHost && isValidPlayableUri(normalizedForCheck)
    return NetworkStreamDescriptor(
        badge = badge,
        isPlayable = playable,
        hostKind = hostKind,
    )
}

private fun readClipboardText(context: Context): String? {
    return runCatching {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()?.trim()
    }.getOrNull()
}

private fun readClipboardStreamUrl(context: Context): String? {
    val text = readClipboardText(context)?.takeIf { it.isNotBlank() } ?: return null
    val lower = text.lowercase(Locale.US)
    val validPrefix = STREAM_SCHEMES.any { lower.startsWith(it) } || lower.startsWith("rtp://") || lower.startsWith("mms://")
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

/**
 * Continuously gliding horizontal squircle marquee of verified hoster icons with labels,
 * adapted from Mochy Music's Library `ProviderMarquee` (GPL-3.0, ui/screens/library/LibraryImport.kt).
 */
@Composable
private fun MochyHostIconMarquee(
    badges: List<SupportedHostBadge>,
    onSelectProtocolBadge: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val iconBadges = remember(badges) { badges.filter { it.iconRes != null } }
    if (iconBadges.isEmpty()) return

    val itemWidth = 64.dp
    val gap = 8.dp
    val tileShape = remember { RoundedCornerShape(12.dp) }
    val setWidth = (itemWidth + gap) * iconBadges.size
    val setPx = with(LocalDensity.current) { setWidth.toPx() }

    val travel = rememberInfiniteTransition(label = "hostIconMarquee").animateFloat(
        initialValue = 0f,
        targetValue = setPx,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200 * iconBadges.size, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "hostIconMarqueeTravel",
    )

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .clipToBounds(),
    ) {
        val sets = (ceil(maxWidth / setWidth).toInt() + 1).coerceAtLeast(2)
        Row(
            modifier = Modifier
                .wrapContentWidth(align = Alignment.Start, unbounded = true)
                .graphicsLayer { translationX = -travel.value },
            horizontalArrangement = Arrangement.spacedBy(gap),
        ) {
            repeat(sets) {
                iconBadges.forEach { badge ->
                    val iconRes = badge.iconRes ?: return@forEach
                    Column(
                        modifier = Modifier
                            .width(itemWidth)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = remember { RoundedHighlight(10.dp) },
                                onClick = { onSelectProtocolBadge(badge.filterKey) },
                            )
                            .padding(vertical = 2.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(tileShape)
                                .background(Color(0xFF171A15))
                                .border(0.5.dp, NS_BORDER_STRONG, tileShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Image(
                                painter = painterResource(id = iconRes),
                                contentDescription = badge.label,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .size(27.dp)
                                    .clip(RoundedCornerShape(7.dp)),
                            )
                        }
                        Text(
                            text = badge.label,
                            fontFamily = JioHotstarFontFamily,
                            fontSize = 9.5.sp,
                            lineHeight = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color(0xFFD2D7CE),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }

        // Soft left & right fade masks so icons emerge/vanish smoothly inside the card
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .width(22.dp)
                .height(62.dp)
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(NS_CARD_DARK, Color.Transparent),
                    ),
                ),
        )
        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .width(22.dp)
                .height(62.dp)
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(Color.Transparent, NS_CARD_DARK),
                    ),
                ),
        )
    }
}
