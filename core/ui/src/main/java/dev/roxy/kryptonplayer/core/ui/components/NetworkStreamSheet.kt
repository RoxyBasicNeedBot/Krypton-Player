package dev.roxy.kryptonplayer.core.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import coil3.request.ImageRequest
import coil3.request.crossfade
import dev.roxy.kryptonplayer.core.common.playback.PlaybackIntentExtras
import dev.roxy.kryptonplayer.core.data.network.extractor.NetworkDownloadDestination
import dev.roxy.kryptonplayer.core.data.network.extractor.NetworkDownloadItem
import dev.roxy.kryptonplayer.core.data.network.extractor.NetworkDownloadStatus
import dev.roxy.kryptonplayer.core.data.network.extractor.NetworkStreamDownloader
import dev.roxy.kryptonplayer.core.data.network.extractor.NetworkStreamHostResolver
import dev.roxy.kryptonplayer.core.data.network.extractor.ResolvedStreamResult
import dev.roxy.kryptonplayer.core.data.network.extractor.ResolvedStreamSource
import dev.roxy.kryptonplayer.core.data.network.extractor.StreamHostDetector
import dev.roxy.kryptonplayer.core.data.network.extractor.StreamHostKind
import dev.roxy.kryptonplayer.core.data.network.extractor.StreamSecurityGuard
import dev.roxy.kryptonplayer.core.ui.designsystem.NextIcons
import dev.roxy.kryptonplayer.core.ui.liquidglass.PlatformBackdrop
import dev.roxy.kryptonplayer.core.ui.liquidglass.layerBackdrop
import dev.roxy.kryptonplayer.core.ui.liquidglass.rememberBackdrop
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

private val STREAM_SCHEMES = listOf("https://", "rtsp://", "rtmp://", "http://", "udp://", "tdlib://")

// Pure OLED monochrome obsidian glass palette matching Telegram Cloud
private val MONO_BG = Color(0xFF000000)
private val MONO_SURFACE = Color(0xFF0E0E10)
private val MONO_WELL = Color(0xFF070709)
private val MONO_GLASS_FILL = Color.White.copy(alpha = 0.06f)
private val MONO_GLASS_STRONG = Color.White.copy(alpha = 0.10f)
private val MONO_ELEVATED = Color(0xFF1A1B20)
private val MONO_BORDER = Color.White.copy(alpha = 0.09f)
private val MONO_BORDER_STRONG = Color.White.copy(alpha = 0.16f)
private val MONO_DIVIDER = Color.White.copy(alpha = 0.07f)
private val MONO_PRIMARY = Color.White
private val MONO_INK_DARK = Color(0xFF111113)
private val MONO_SECONDARY = Color(0xFFA1A1AA)
private val MONO_MUTED = Color(0xFF8E8E93)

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
 * `User-Agent`, `Cookie`) and extracted title/subtitles.
 */
data class NetworkStreamPlayPayload(
    val url: String,
    val title: String? = null,
    val headers: Map<String, String> = emptyMap(),
    val subtitleUrls: List<String> = emptyList(),
)

/**
 * Shared launcher that starts Krypton Player directly with optional `Referer`/`User-Agent`/`Cookie`
 * headers and subtitles attached to the Intent extras.
 */
fun launchNetworkStreamIntent(
    context: Context,
    payload: NetworkStreamPlayPayload,
) {
    val normalized = StreamHostDetector.normalizeUrl(payload.url)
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
 * Full-screen OLED monochrome frosted-glass Network Stream screen styled to match Telegram Cloud.
 * - Clean single URL paste composer for direct streams & supported video hosters.
 * - Direct playback + offline Download with **In-App** and **Local Storage** targets.
 * - Persistent **Recent Played** list with cached real video/poster thumbnails via Coil `AsyncImage`.
 */
@Composable
fun MochyNetworkStreamSheet(
    onDismiss: () -> Unit,
    onPlayStream: (String) -> Unit,
    initialUrl: String = "",
    onPlayResolvedStream: ((NetworkStreamPlayPayload) -> Unit)? = null,
) {
    val context = LocalContext.current
    val appContext = remember(context) { context.applicationContext }
    val scope = rememberCoroutineScope()
    val resolver = remember { NetworkStreamHostResolver.shared }
    val downloads by NetworkStreamDownloader.downloads.collectAsState()

    var url by rememberSaveable(initialUrl) { mutableStateOf(initialUrl) }
    var clipboardUrl by remember { mutableStateOf<String?>(null) }
    var isResolving by remember { mutableStateOf(false) }
    var resolvedResult by remember { mutableStateOf<ResolvedStreamResult?>(null) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var pendingDownload by remember { mutableStateOf<PendingDownloadTarget?>(null) }
    var showClearConfirm by remember { mutableStateOf(false) }
    var recentEntries by remember { mutableStateOf<List<NetworkStreamHistoryEntry>>(emptyList()) }
    var entered by remember { mutableStateOf(false) }

    val listState = rememberLazyListState()
    val sheetBackdrop = rememberBackdrop(color = MONO_BG)
    val scrollFraction by remember(listState) {
        derivedStateOf {
            if (listState.firstVisibleItemIndex > 0) {
                1f
            } else {
                (listState.firstVisibleItemScrollOffset / 110f).coerceIn(0f, 1f)
            }
        }
    }

    LaunchedEffect(Unit) {
        entered = true
        clipboardUrl = readClipboardStreamUrl(appContext)
        NetworkStreamDownloader.ensureSavedInAppLoaded(appContext)
        recentEntries = withContext(Dispatchers.IO) {
            NetworkStreamHistoryStore.load(appContext)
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
    val showClipboardSuggestion = clipboardUrl != null && !clipboardUrl.equals(url.trim(), ignoreCase = true)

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
        // Record history & extract thumbnail off main thread, chained so there is no race condition
        NetworkStreamHistoryStore.recordAndExtractAsync(
            context = appContext,
            url = normalizedPage,
            title = resolvedTitle,
            hostLabel = displayHost,
            thumbnailUrl = safeThumb,
            formatHint = formatHint,
            extractDirectPlayUrl = source?.url,
            extractHeaders = source?.headers.orEmpty(),
        )

        onDismiss()
        if (source == null) {
            onPlayStream(normalizedPage)
            return
        }
        val payload = NetworkStreamPlayPayload(
            url = source.url,
            title = resolvedTitle,
            headers = source.headers,
            subtitleUrls = subtitles,
        )
        val hasCustomExtras = payload.headers.isNotEmpty() || !payload.title.isNullOrBlank() || payload.subtitleUrls.isNotEmpty()
        if (onPlayResolvedStream != null) {
            onPlayResolvedStream(payload)
        } else if (hasCustomExtras || payload.url != normalizedPage) {
            launchNetworkStreamIntent(context, payload)
        } else {
            onPlayStream(payload.url)
        }
    }

    fun startResolve(
        rawInput: String,
        autoPlayOnSuccess: Boolean,
        downloadDestinationOnSuccess: NetworkDownloadDestination? = null,
    ) {
        val cleaned = normalizeStreamInput(rawInput)
        if (!detectNetworkStreamInfo(cleaned).isPlayable) {
            Toast.makeText(context, "Enter a valid stream URL", Toast.LENGTH_SHORT).show()
            return
        }
        val lowerCleaned = cleaned.lowercase(Locale.US)
        if (lowerCleaned.startsWith("http://") || lowerCleaned.startsWith("https://")) {
            val threat = StreamSecurityGuard.inspectRequestUrl(cleaned, blockPrivateNetwork = false)
            if (threat.isBlocked) {
                clearResolutionState()
                statusMessage = threat.reason ?: "Blocked unsafe URL"
                return
            }
        }
        val detectedKind = StreamHostDetector.detectHostKind(cleaned)
        val isHttpScheme = lowerCleaned.startsWith("http://") || lowerCleaned.startsWith("https://")
        if (downloadDestinationOnSuccess != null && !isHttpScheme) {
            Toast.makeText(context, "Only HTTP/HTTPS streams can be downloaded", Toast.LENGTH_SHORT).show()
            return
        }
        if (!detectedKind.supportsExtraction && !isHttpScheme && autoPlayOnSuccess) {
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

        clearResolutionState()
        isResolving = true
        statusMessage = if (detectedKind == StreamHostKind.DIRECT) {
            "Checking stream..."
        } else {
            "Extracting from ${detectedKind.displayName}..."
        }

        scope.launch {
            val result = resolver.resolve(cleaned)
            val resolvedSources = result.sources
            val resolvedTitle = result.title
            val resolvedThumb = result.thumbnailUrl
            val resolvedHostKind = result.hostKind
            val resolvedDiagnostic = result.diagnosticMessage
            val subUrls = result.subtitles.map { it.url }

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
                    // Keep history entry metadata fresh if already present or newly downloaded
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
                    Toast.makeText(
                        context,
                        "Downloading to ${downloadDestinationOnSuccess.label}",
                        Toast.LENGTH_SHORT,
                    ).show()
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
                    }
                }
            } else {
                statusMessage = resolvedDiagnostic ?: "No playable stream found"
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnClickOutside = false,
        ),
    ) {
        val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val topBarContentHeight = 60.dp

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MONO_BG),
        ) {
            AnimatedVisibility(
                visible = entered,
                enter = fadeIn(tween(220, easing = MochyMotion.EaseOut)) +
                    slideInVertically(tween(280, easing = MochyMotion.EaseOut)) { it / 18 },
                exit = fadeOut(tween(150)),
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    // Backdrop source layer: scrolling thumbnails & glass cards refract behind the pinned header
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .layerBackdrop(sheetBackdrop),
                    ) {
                        // Subtle pure-obsidian top atmospheric glow matching Telegram Cloud
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(260.dp)
                                .background(
                                    Brush.verticalGradient(
                                        0.0f to Color.White.copy(alpha = 0.055f),
                                        0.55f to Color.White.copy(alpha = 0.015f),
                                        1.0f to Color.Transparent,
                                    ),
                                ),
                        )

                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .fillMaxSize()
                                .navigationBarsPadding()
                                .imePadding(),
                            contentPadding = PaddingValues(
                                top = statusBarTop + topBarContentHeight + 12.dp,
                                bottom = 36.dp,
                                start = 16.dp,
                                end = 16.dp,
                            ),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            // 1. Focused URL Paste Composer
                            item(key = "composer") {
                                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    AnimatedVisibility(
                                        visible = showClipboardSuggestion,
                                        enter = expandVertically(tween(220, easing = MochyMotion.EaseOut)) + fadeIn(tween(200)),
                                        exit = shrinkVertically(tween(160)) + fadeOut(tween(140)),
                                    ) {
                                        val detected = clipboardUrl.orEmpty()
                                        Surface(
                                            onClick = {
                                                url = detected
                                                clipboardUrl = null
                                                clearResolutionState()
                                            },
                                            shape = RoundedCornerShape(16.dp),
                                            color = MONO_GLASS_FILL,
                                            border = BorderStroke(0.5.dp, MONO_BORDER_STRONG),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .bouncyPress(0.985f),
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 13.dp, vertical = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(30.dp)
                                                        .clip(CircleShape)
                                                        .background(MONO_GLASS_STRONG),
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Link,
                                                        contentDescription = null,
                                                        tint = MONO_PRIMARY,
                                                        modifier = Modifier.size(16.dp),
                                                    )
                                                }
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = "From clipboard",
                                                        fontSize = 10.5.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = MONO_PRIMARY,
                                                    )
                                                    Text(
                                                        text = detected,
                                                        fontSize = 11.5.sp,
                                                        color = MONO_SECONDARY,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                }
                                                Surface(
                                                    shape = CircleShape,
                                                    color = MONO_PRIMARY,
                                                ) {
                                                    Text(
                                                        text = "Use",
                                                        fontSize = 11.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = MONO_INK_DARK,
                                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    // Obsidian glass URL composer card
                                    Surface(
                                        shape = RoundedCornerShape(22.dp),
                                        color = MONO_SURFACE,
                                        border = BorderStroke(0.5.dp, MONO_BORDER),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .background(
                                                    Brush.verticalGradient(
                                                        0.0f to Color.White.copy(alpha = 0.045f),
                                                        0.4f to Color.Transparent,
                                                    ),
                                                )
                                                .padding(14.dp),
                                            verticalArrangement = Arrangement.spacedBy(12.dp),
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(30.dp)
                                                        .clip(CircleShape)
                                                        .background(MONO_GLASS_FILL)
                                                        .border(0.5.dp, MONO_BORDER_STRONG, CircleShape),
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    Icon(
                                                        painter = painterResource(id = NextIcons.NetworkStreamCustom),
                                                        contentDescription = null,
                                                        tint = MONO_PRIMARY,
                                                        modifier = Modifier.size(15.dp),
                                                    )
                                                }
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = "Paste stream URL",
                                                        fontSize = 13.5.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = MONO_PRIMARY,
                                                    )
                                                    Text(
                                                        text = "MP4 · MKV · HLS · FileMoon · LuluStream · VOE · GoFile · Pixeldrain",
                                                        fontSize = 10.5.sp,
                                                        color = MONO_MUTED,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                }
                                            }

                                            OutlinedTextField(
                                                value = url,
                                                onValueChange = {
                                                    url = it
                                                    clearResolutionState()
                                                },
                                                modifier = Modifier.fillMaxWidth(),
                                                maxLines = 3,
                                                placeholder = {
                                                    Text(
                                                        text = "https://example.com/video.m3u8 or host link",
                                                        color = Color.White.copy(alpha = 0.34f),
                                                        fontSize = 13.sp,
                                                    )
                                                },
                                                trailingIcon = {
                                                    if (url.isNotEmpty()) {
                                                        IconButton(
                                                            onClick = {
                                                                url = ""
                                                                clearResolutionState()
                                                            },
                                                        ) {
                                                            Icon(
                                                                imageVector = NextIcons.Close,
                                                                contentDescription = "Clear URL",
                                                                tint = MONO_SECONDARY,
                                                                modifier = Modifier.size(18.dp),
                                                            )
                                                        }
                                                    } else {
                                                        Surface(
                                                            onClick = {
                                                                val pasted = readClipboardText(appContext)
                                                                if (pasted.isNullOrBlank()) {
                                                                    Toast.makeText(context, "Clipboard is empty", Toast.LENGTH_SHORT).show()
                                                                } else {
                                                                    url = pasted
                                                                    clearResolutionState()
                                                                }
                                                            },
                                                            shape = CircleShape,
                                                            color = MONO_GLASS_STRONG,
                                                            border = BorderStroke(0.5.dp, MONO_BORDER_STRONG),
                                                            modifier = Modifier.padding(end = 8.dp),
                                                        ) {
                                                            Text(
                                                                text = "Paste",
                                                                fontSize = 11.5.sp,
                                                                fontWeight = FontWeight.SemiBold,
                                                                color = MONO_PRIMARY,
                                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                                            )
                                                        }
                                                    }
                                                },
                                                keyboardOptions = KeyboardOptions(
                                                    keyboardType = KeyboardType.Uri,
                                                    imeAction = ImeAction.Go,
                                                ),
                                                keyboardActions = KeyboardActions(
                                                    onGo = {
                                                        if (descriptor.isPlayable && !isResolving) {
                                                            startResolve(url, autoPlayOnSuccess = true)
                                                        }
                                                    },
                                                ),
                                                shape = RoundedCornerShape(16.dp),
                                                colors = OutlinedTextFieldDefaults.colors(
                                                    focusedContainerColor = MONO_WELL,
                                                    unfocusedContainerColor = MONO_WELL,
                                                    focusedBorderColor = Color.White.copy(alpha = 0.40f),
                                                    unfocusedBorderColor = MONO_BORDER,
                                                    focusedTextColor = MONO_PRIMARY,
                                                    unfocusedTextColor = MONO_PRIMARY,
                                                    cursorColor = MONO_PRIMARY,
                                                ),
                                            )

                                            // Primary Monochrome Pill Actions: Play + Download
                                            val actionEnabled = descriptor.isPlayable && !isResolving
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Surface(
                                                    onClick = {
                                                        if (actionEnabled) startResolve(url, autoPlayOnSuccess = true)
                                                    },
                                                    enabled = actionEnabled,
                                                    shape = CircleShape,
                                                    color = when {
                                                        actionEnabled -> MONO_PRIMARY
                                                        isResolving -> MONO_ELEVATED
                                                        else -> MONO_GLASS_FILL
                                                    },
                                                    border = if (!actionEnabled) BorderStroke(0.5.dp, MONO_BORDER) else null,
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .height(46.dp)
                                                        .bouncyPress(),
                                                ) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.Center,
                                                    ) {
                                                        if (isResolving) {
                                                            CircularProgressIndicator(
                                                                modifier = Modifier.size(16.dp),
                                                                strokeWidth = 2.dp,
                                                                color = MONO_PRIMARY,
                                                            )
                                                        } else {
                                                            Icon(
                                                                imageVector = NextIcons.Play,
                                                                contentDescription = null,
                                                                tint = if (actionEnabled) MONO_INK_DARK else MONO_MUTED,
                                                                modifier = Modifier.size(19.dp),
                                                            )
                                                        }
                                                        Spacer(modifier = Modifier.width(6.dp))
                                                        Text(
                                                            text = if (isResolving) "Resolving..." else "Play",
                                                            fontSize = 14.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            color = when {
                                                                isResolving -> MONO_PRIMARY
                                                                actionEnabled -> MONO_INK_DARK
                                                                else -> MONO_MUTED
                                                            },
                                                        )
                                                    }
                                                }

                                                Surface(
                                                    onClick = {
                                                        if (!actionEnabled) return@Surface
                                                        val cleaned = normalizeStreamInput(url)
                                                        val currentResolved = resolvedResult
                                                        val isSameResolved = currentResolved != null && currentResolved.originalUrl == cleaned
                                                        val matchingSource = if (isSameResolved) {
                                                            currentResolved?.sources?.firstOrNull()
                                                        } else {
                                                            null
                                                        }
                                                        val matchingTitle = if (isSameResolved) currentResolved?.title else null
                                                        pendingDownload = PendingDownloadTarget(
                                                            pageUrl = cleaned,
                                                            source = matchingSource,
                                                            title = matchingTitle,
                                                        )
                                                    },
                                                    enabled = actionEnabled,
                                                    shape = CircleShape,
                                                    color = if (actionEnabled) MONO_GLASS_STRONG else MONO_GLASS_FILL,
                                                    border = BorderStroke(
                                                        0.5.dp,
                                                        if (actionEnabled) MONO_BORDER_STRONG else MONO_BORDER,
                                                    ),
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .height(46.dp)
                                                        .bouncyPress(),
                                                ) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.Center,
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Rounded.Download,
                                                            contentDescription = null,
                                                            tint = if (actionEnabled) MONO_PRIMARY else MONO_MUTED,
                                                            modifier = Modifier.size(18.dp),
                                                        )
                                                        Spacer(modifier = Modifier.width(6.dp))
                                                        Text(
                                                            text = "Download",
                                                            fontSize = 14.sp,
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = if (actionEnabled) MONO_PRIMARY else MONO_MUTED,
                                                        )
                                                    }
                                                }
                                            }

                                            // Compact Copy / Share quick pills when URL is valid
                                            AnimatedVisibility(
                                                visible = descriptor.isPlayable,
                                                enter = expandVertically(tween(180)) + fadeIn(tween(160)),
                                                exit = shrinkVertically(tween(140)) + fadeOut(tween(120)),
                                            ) {
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(top = 2.dp),
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                                                ) {
                                                    MonochromeTextAction(
                                                        icon = NextIcons.Copy,
                                                        label = "Copy",
                                                        onClick = {
                                                            copyTextToClipboard(appContext, normalizeStreamInput(url))
                                                            Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
                                                        },
                                                    )
                                                    MonochromeTextAction(
                                                        icon = NextIcons.Share,
                                                        label = "Share",
                                                        onClick = { shareStreamUrl(context, normalizeStreamInput(url)) },
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            // 2. Animated Status / Error Banner
                            if (!statusMessage.isNullOrBlank()) {
                                item(key = "status") {
                                    AnimatedContent(
                                        targetState = statusMessage.orEmpty() to isResolving,
                                        transitionSpec = {
                                            fadeIn(tween(180)) togetherWith fadeOut(tween(140))
                                        },
                                        label = "streamStatusTransition",
                                    ) { (msg, resolving) ->
                                        val isBlocked = msg.startsWith("Blocked", ignoreCase = true)
                                        Surface(
                                            shape = RoundedCornerShape(16.dp),
                                            color = MONO_SURFACE,
                                            border = BorderStroke(0.5.dp, MONO_BORDER_STRONG),
                                            modifier = Modifier.fillMaxWidth(),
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
                                                        color = MONO_PRIMARY,
                                                    )
                                                } else {
                                                    Icon(
                                                        imageVector = Icons.Rounded.ErrorOutline,
                                                        contentDescription = null,
                                                        tint = MONO_SECONDARY,
                                                        modifier = Modifier.size(18.dp),
                                                    )
                                                }
                                                Text(
                                                    text = msg,
                                                    fontSize = 12.5.sp,
                                                    color = MONO_SECONDARY,
                                                    modifier = Modifier.weight(1f),
                                                )
                                                if (descriptor.isPlayable && !resolving && !isBlocked) {
                                                    Surface(
                                                        onClick = { startResolve(url, autoPlayOnSuccess = false) },
                                                        shape = CircleShape,
                                                        color = MONO_GLASS_STRONG,
                                                        border = BorderStroke(0.5.dp, MONO_BORDER_STRONG),
                                                    ) {
                                                        Text(
                                                            text = "Retry",
                                                            fontSize = 11.5.sp,
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = MONO_PRIMARY,
                                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            // 3. Resolved Sources Card (with preview thumbnail when extractor provides one)
                            val resolved = resolvedResult
                            val resolvedSources = resolved?.sources.orEmpty()
                            if (resolved != null && resolvedSources.isNotEmpty()) {
                                item(key = "resolved") {
                                    val resolvedSafeThumb = remember(resolved.thumbnailUrl) {
                                        NetworkStreamThumbnailCache.sanitizeRemoteImageUrl(resolved.thumbnailUrl)
                                    }
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        SectionHeaderRow(
                                            label = (resolved.title ?: resolved.hostDisplayName).uppercase(Locale.US),
                                            count = resolvedSources.size,
                                        )
                                        Surface(
                                            shape = RoundedCornerShape(18.dp),
                                            color = MONO_SURFACE,
                                            border = BorderStroke(0.5.dp, MONO_BORDER),
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            Column(modifier = Modifier.fillMaxWidth()) {
                                                if (resolvedSafeThumb != null) {
                                                    Row(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .padding(12.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                                    ) {
                                                        StreamThumbnailPreview(
                                                            thumbnailRef = resolvedSafeThumb,
                                                            formatBadge = resolved.hostKind.badge,
                                                            durationLabel = "",
                                                            showPlayOverlay = false,
                                                            cornerRadius = 10.dp,
                                                            modifier = Modifier
                                                                .width(96.dp)
                                                                .aspectRatio(16f / 10f),
                                                        )
                                                        Column(
                                                            modifier = Modifier.weight(1f),
                                                            verticalArrangement = Arrangement.spacedBy(2.dp),
                                                        ) {
                                                            Text(
                                                                text = resolved.title ?: resolved.hostDisplayName,
                                                                fontSize = 13.5.sp,
                                                                fontWeight = FontWeight.SemiBold,
                                                                color = MONO_PRIMARY,
                                                                maxLines = 2,
                                                                overflow = TextOverflow.Ellipsis,
                                                            )
                                                            Text(
                                                                text = "${resolved.hostDisplayName} · ${resolvedSources.size} source${if (resolvedSources.size == 1) "" else "s"}",
                                                                fontSize = 11.sp,
                                                                color = MONO_MUTED,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis,
                                                            )
                                                        }
                                                    }
                                                    HorizontalDivider(
                                                        thickness = 0.5.dp,
                                                        color = MONO_DIVIDER,
                                                        modifier = Modifier.padding(horizontal = 12.dp),
                                                    )
                                                }

                                                resolvedSources.forEachIndexed { idx, src ->
                                                    if (idx > 0) {
                                                        HorizontalDivider(
                                                            thickness = 0.5.dp,
                                                            color = MONO_DIVIDER,
                                                            modifier = Modifier.padding(horizontal = 14.dp),
                                                        )
                                                    }
                                                    Row(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .clickable {
                                                                dispatchPlayback(
                                                                    rawPageUrl = resolved.originalUrl,
                                                                    hostKind = resolved.hostKind,
                                                                    source = src,
                                                                    resolvedTitle = resolved.title,
                                                                    resolvedThumbUrl = resolved.thumbnailUrl,
                                                                    subtitles = resolved.subtitles.map { it.url },
                                                                )
                                                            }
                                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                                    ) {
                                                        Surface(
                                                            shape = RoundedCornerShape(7.dp),
                                                            color = MONO_GLASS_STRONG,
                                                            border = BorderStroke(0.5.dp, MONO_BORDER),
                                                        ) {
                                                            Text(
                                                                text = src.qualityLabel,
                                                                fontSize = 10.sp,
                                                                fontWeight = FontWeight.Bold,
                                                                color = MONO_PRIMARY,
                                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                                                            )
                                                        }
                                                        Column(modifier = Modifier.weight(1f)) {
                                                            Text(
                                                                text = src.label,
                                                                fontSize = 13.sp,
                                                                fontWeight = FontWeight.SemiBold,
                                                                color = MONO_PRIMARY,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis,
                                                            )
                                                            Text(
                                                                text = src.url,
                                                                fontSize = 11.sp,
                                                                color = MONO_MUTED,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis,
                                                            )
                                                        }
                                                        IconButton(
                                                            onClick = {
                                                                pendingDownload = PendingDownloadTarget(
                                                                    pageUrl = resolved.originalUrl,
                                                                    source = src,
                                                                    title = resolved.title,
                                                                )
                                                            },
                                                            modifier = Modifier.size(34.dp),
                                                        ) {
                                                            Icon(
                                                                imageVector = Icons.Rounded.Download,
                                                                contentDescription = "Download source",
                                                                tint = MONO_SECONDARY,
                                                                modifier = Modifier.size(18.dp),
                                                            )
                                                        }
                                                        Surface(
                                                            shape = CircleShape,
                                                            color = MONO_PRIMARY,
                                                        ) {
                                                            Icon(
                                                                imageVector = NextIcons.Play,
                                                                contentDescription = "Play source",
                                                                tint = MONO_INK_DARK,
                                                                modifier = Modifier
                                                                    .padding(6.dp)
                                                                    .size(14.dp),
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            // 4. Downloads Section (shown neatly when active/saved items exist)
                            if (downloads.isNotEmpty()) {
                                item(key = "downloads") {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        SectionHeaderRow(
                                            label = "DOWNLOADS",
                                            count = downloads.size,
                                        )
                                        Surface(
                                            shape = RoundedCornerShape(18.dp),
                                            color = MONO_SURFACE,
                                            border = BorderStroke(0.5.dp, MONO_BORDER),
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            Column(modifier = Modifier.fillMaxWidth()) {
                                                downloads.forEachIndexed { idx, item ->
                                                    if (idx > 0) {
                                                        HorizontalDivider(
                                                            thickness = 0.5.dp,
                                                            color = MONO_DIVIDER,
                                                            modifier = Modifier.padding(horizontal = 14.dp),
                                                        )
                                                    }
                                                    MonochromeDownloadRow(
                                                        item = item,
                                                        onPlay = {
                                                            val targetUri = item.localUriString ?: return@MonochromeDownloadRow
                                                            onDismiss()
                                                            launchNetworkStreamIntent(
                                                                context,
                                                                NetworkStreamPlayPayload(
                                                                    url = targetUri,
                                                                    title = item.title,
                                                                ),
                                                            )
                                                        },
                                                        onCancel = { NetworkStreamDownloader.cancel(item.id) },
                                                        onDelete = {
                                                            NetworkStreamDownloader.remove(appContext, item)
                                                            scope.launch {
                                                                recentEntries = withContext(Dispatchers.IO) {
                                                                    NetworkStreamHistoryStore.load(appContext)
                                                                }
                                                            }
                                                        },
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            // 5. Recent Played Section WITH Real Thumbnails
                            item(key = "recent_header") {
                                SectionHeaderRow(
                                    label = "RECENT PLAYED",
                                    count = recentEntries.size.takeIf { it > 0 },
                                    trailingActionLabel = if (recentEntries.isNotEmpty()) "Clear all" else null,
                                    onTrailingAction = { showClearConfirm = true },
                                )
                            }

                            if (recentEntries.isEmpty()) {
                                item(key = "recent_empty") {
                                    Surface(
                                        shape = RoundedCornerShape(18.dp),
                                        color = MONO_SURFACE,
                                        border = BorderStroke(0.5.dp, MONO_BORDER),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 24.dp, vertical = 28.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(44.dp)
                                                    .clip(CircleShape)
                                                    .background(MONO_GLASS_FILL)
                                                    .border(0.5.dp, MONO_BORDER_STRONG, CircleShape),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.History,
                                                    contentDescription = null,
                                                    tint = MONO_SECONDARY,
                                                    modifier = Modifier.size(21.dp),
                                                )
                                            }
                                            Text(
                                                text = "No recent streams yet",
                                                fontSize = 13.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MONO_PRIMARY,
                                                textAlign = TextAlign.Center,
                                            )
                                            Text(
                                                text = "Streams you play appear here with previews for quick replay or download.",
                                                fontSize = 11.5.sp,
                                                color = MONO_MUTED,
                                                textAlign = TextAlign.Center,
                                            )
                                        }
                                    }
                                }
                            } else {
                                itemsIndexed(
                                    items = recentEntries,
                                    key = { _, entry -> "recent_${entry.url}" },
                                ) { _, entry ->
                                    RecentStreamCard(
                                        entry = entry,
                                        onPlay = {
                                            url = entry.url
                                            startResolve(entry.url, autoPlayOnSuccess = true)
                                        },
                                        onDownload = {
                                            pendingDownload = PendingDownloadTarget(
                                                pageUrl = entry.url,
                                                source = null,
                                                title = entry.title,
                                            )
                                        },
                                        onCopy = {
                                            copyTextToClipboard(appContext, entry.url)
                                            Toast.makeText(context, "Copied URL", Toast.LENGTH_SHORT).show()
                                        },
                                        onRemove = {
                                            recentEntries = recentEntries.filterNot { it.url == entry.url }
                                            scope.launch {
                                                val updated = withContext(Dispatchers.IO) {
                                                    NetworkStreamHistoryStore.remove(appContext, entry.url)
                                                }
                                                recentEntries = updated
                                            }
                                        },
                                        onThumbnailResolved = { thumbPath, durationMs ->
                                            scope.launch {
                                                val updated = withContext(Dispatchers.IO) {
                                                    NetworkStreamHistoryStore.updateThumbnail(
                                                        context = appContext,
                                                        url = entry.url,
                                                        thumbnailPath = thumbPath,
                                                        durationMs = durationMs,
                                                    )
                                                }
                                                recentEntries = updated
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    }

                    // Pinned Frosted Glass Header (Telegram Cloud style, transparent at top, live blur on scroll)
                    MochyScrollBlurHeader(
                        scrollFraction = scrollFraction,
                        backdrop = sheetBackdrop,
                        tintColor = MONO_BG,
                        maxBlurRadius = 24.dp,
                        animateFraction = false,
                        applyStatusBarsPadding = true,
                        modifier = Modifier.align(Alignment.TopCenter),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(topBarContentHeight)
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Surface(
                                onClick = onDismiss,
                                shape = CircleShape,
                                color = MONO_GLASS_FILL,
                                border = BorderStroke(0.5.dp, MONO_BORDER_STRONG),
                                modifier = Modifier
                                    .size(38.dp)
                                    .bouncyPress(0.92f),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                        contentDescription = "Back",
                                        tint = MONO_PRIMARY,
                                        modifier = Modifier.size(19.dp),
                                    )
                                }
                            }

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Network Stream",
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = (-0.2).sp,
                                    color = MONO_PRIMARY,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = if (url.isNotBlank()) descriptor.hostKind.displayName else "Direct · HLS · Hosters",
                                    fontSize = 11.sp,
                                    color = MONO_MUTED,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }

                            AnimatedVisibility(
                                visible = url.isNotBlank(),
                                enter = fadeIn(tween(160)) + scaleIn(tween(160), initialScale = 0.85f),
                                exit = fadeOut(tween(120)) + scaleOut(tween(120), targetScale = 0.85f),
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = MONO_GLASS_STRONG,
                                    border = BorderStroke(0.5.dp, MONO_BORDER_STRONG),
                                ) {
                                    Text(
                                        text = descriptor.badge,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 0.4.sp,
                                        color = MONO_PRIMARY,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Monochrome 2-Option Download Destination Dialog (In-App vs Local Storage)
    val target = pendingDownload
    if (target != null) {
        Dialog(onDismissRequest = { pendingDownload = null }) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MONO_SURFACE,
                border = BorderStroke(0.5.dp, MONO_BORDER_STRONG),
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
                        fontSize = 16.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = MONO_PRIMARY,
                        modifier = Modifier.padding(horizontal = 20.dp),
                    )
                    Text(
                        text = target.title?.takeIf { it.isNotBlank() } ?: "Choose where to download this stream",
                        fontSize = 12.sp,
                        color = MONO_SECONDARY,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .padding(horizontal = 20.dp)
                            .padding(bottom = 8.dp),
                    )

                    HorizontalDivider(thickness = 0.5.dp, color = MONO_DIVIDER)

                    DownloadChoiceRow(
                        icon = Icons.Rounded.PhoneAndroid,
                        title = "In-App",
                        subtitle = "Save privately inside Krypton Player",
                        onClick = {
                            val chosen = target
                            pendingDownload = null
                            if (chosen.source != null) {
                                NetworkStreamDownloader.startDownload(
                                    context = appContext,
                                    source = chosen.source,
                                    title = chosen.title,
                                    destination = NetworkDownloadDestination.IN_APP_CACHE,
                                    originalPageUrl = chosen.pageUrl,
                                )
                                Toast.makeText(context, "Downloading to In-App storage", Toast.LENGTH_SHORT).show()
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
                        color = MONO_DIVIDER,
                        modifier = Modifier.padding(horizontal = 20.dp),
                    )

                    DownloadChoiceRow(
                        icon = Icons.Rounded.FolderOpen,
                        title = "Local Storage",
                        subtitle = "Save to Downloads / KryptonPlayer",
                        onClick = {
                            val chosen = target
                            pendingDownload = null
                            if (chosen.source != null) {
                                NetworkStreamDownloader.startDownload(
                                    context = appContext,
                                    source = chosen.source,
                                    title = chosen.title,
                                    destination = NetworkDownloadDestination.LOCAL_STORAGE,
                                    originalPageUrl = chosen.pageUrl,
                                )
                                Toast.makeText(context, "Downloading to Local Storage", Toast.LENGTH_SHORT).show()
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
                color = MONO_SURFACE,
                border = BorderStroke(0.5.dp, MONO_BORDER_STRONG),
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
                        fontSize = 16.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = MONO_PRIMARY,
                    )
                    Text(
                        text = "This removes your recent history and cached preview thumbnails. Downloaded videos are kept.",
                        fontSize = 12.5.sp,
                        color = MONO_SECONDARY,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Surface(
                            onClick = { showClearConfirm = false },
                            shape = CircleShape,
                            color = MONO_GLASS_FILL,
                            border = BorderStroke(0.5.dp, MONO_BORDER_STRONG),
                            modifier = Modifier
                                .weight(1f)
                                .height(42.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = "Cancel",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MONO_PRIMARY,
                                )
                            }
                        }
                        Surface(
                            onClick = {
                                showClearConfirm = false
                                recentEntries = emptyList()
                                scope.launch {
                                    withContext(Dispatchers.IO) {
                                        NetworkStreamHistoryStore.clear(appContext)
                                    }
                                }
                            },
                            shape = CircleShape,
                            color = MONO_PRIMARY,
                            modifier = Modifier
                                .weight(1f)
                                .height(42.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = "Clear",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MONO_INK_DARK,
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
private fun SectionHeaderRow(
    label: String,
    count: Int? = null,
    trailingActionLabel: String? = null,
    onTrailingAction: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = label,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.85.sp,
                color = MONO_MUTED,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (count != null && count > 0) {
                Surface(
                    shape = CircleShape,
                    color = MONO_GLASS_FILL,
                    border = BorderStroke(0.5.dp, MONO_BORDER),
                ) {
                    Text(
                        text = "$count",
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MONO_SECONDARY,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                    )
                }
            }
        }
        if (!trailingActionLabel.isNullOrBlank() && onTrailingAction != null) {
            Text(
                text = trailingActionLabel,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                color = MONO_SECONDARY,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(onClick = onTrailingAction)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
    }
}

@Composable
private fun RecentStreamCard(
    entry: NetworkStreamHistoryEntry,
    onPlay: () -> Unit,
    onDownload: () -> Unit,
    onCopy: () -> Unit,
    onRemove: () -> Unit,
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

    val durationLabel = remember(entry.durationMs) { formatStreamDuration(entry.durationMs) }
    val relativeTime = remember(entry.lastPlayedAtMs) { formatRelativeTime(entry.lastPlayedAtMs) }

    Surface(
        onClick = onPlay,
        shape = RoundedCornerShape(16.dp),
        color = MONO_SURFACE,
        border = BorderStroke(0.5.dp, MONO_BORDER),
        modifier = Modifier
            .fillMaxWidth()
            .bouncyPress(0.985f),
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
                durationLabel = durationLabel,
                showPlayOverlay = true,
                cornerRadius = 12.dp,
                modifier = Modifier
                    .width(120.dp)
                    .aspectRatio(16f / 10f),
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 75.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = entry.title,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        lineHeight = 16.5.sp,
                        color = MONO_PRIMARY,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${entry.hostLabel} · $relativeTime",
                        fontSize = 11.sp,
                        color = MONO_MUTED,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (entry.isDownloadedInApp) {
                        Surface(
                            shape = CircleShape,
                            color = MONO_GLASS_STRONG,
                            border = BorderStroke(0.5.dp, MONO_BORDER_STRONG),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = MONO_PRIMARY,
                                    modifier = Modifier.size(10.dp),
                                )
                                Text(
                                    text = "Saved",
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MONO_PRIMARY,
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.weight(1f))

                    RecentCardIconAction(
                        icon = Icons.Rounded.Download,
                        contentDescription = "Download stream",
                        tint = MONO_SECONDARY,
                        onClick = onDownload,
                    )
                    RecentCardIconAction(
                        icon = NextIcons.Copy,
                        contentDescription = "Copy URL",
                        tint = MONO_SECONDARY,
                        onClick = onCopy,
                    )
                    RecentCardIconAction(
                        icon = Icons.Rounded.DeleteOutline,
                        contentDescription = "Remove from recent",
                        tint = MONO_MUTED,
                        onClick = onRemove,
                    )
                }
            }
        }
    }
}

@Composable
private fun RecentCardIconAction(
    icon: ImageVector,
    contentDescription: String,
    tint: Color,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(28.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(15.dp),
        )
    }
}

@Composable
private fun StreamThumbnailPreview(
    thumbnailRef: String?,
    formatBadge: String,
    durationLabel: String,
    showPlayOverlay: Boolean,
    cornerRadius: Dp = 12.dp,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val shape = remember(cornerRadius) { RoundedCornerShape(cornerRadius) }
    var imageFailed by remember(thumbnailRef) { mutableStateOf(false) }
    var imageLoaded by remember(thumbnailRef) { mutableStateOf(false) }

    val imageModel = remember(thumbnailRef) {
        val raw = thumbnailRef?.trim()?.takeIf { it.isNotBlank() } ?: return@remember null
        when {
            raw.startsWith("https://", ignoreCase = true) || raw.startsWith("http://", ignoreCase = true) -> {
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

    Box(
        modifier = modifier
            .clip(shape)
            .background(
                Brush.linearGradient(
                    colors = listOf(Color(0xFF19191D), Color(0xFF0E0E11)),
                ),
            )
            .border(0.5.dp, Color.White.copy(alpha = 0.12f), shape),
    ) {
        // Ultra-clean monochrome cinema-frame fallback (never blank or broken)
        if (imageModel == null || imageFailed || !imageLoaded) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Movie,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.22f),
                    modifier = Modifier.size(26.dp),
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

        // Subtle scrim for crisp badge/overlay legibility
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color.Black.copy(alpha = 0.20f),
                        0.45f to Color.Transparent,
                        1.0f to Color.Black.copy(alpha = 0.56f),
                    ),
                ),
        )

        if (formatBadge.isNotBlank()) {
            Surface(
                shape = RoundedCornerShape(5.dp),
                color = Color.Black.copy(alpha = 0.68f),
                border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.18f)),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp),
            ) {
                Text(
                    text = formatBadge.take(6).uppercase(Locale.US),
                    fontSize = 8.5.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.35.sp,
                    color = MONO_PRIMARY,
                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                )
            }
        }

        if (showPlayOverlay) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.58f))
                    .border(0.5.dp, Color.White.copy(alpha = 0.35f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = NextIcons.Play,
                    contentDescription = null,
                    tint = MONO_PRIMARY,
                    modifier = Modifier.size(16.dp),
                )
            }
        }

        if (durationLabel.isNotBlank()) {
            Surface(
                shape = RoundedCornerShape(5.dp),
                color = Color.Black.copy(alpha = 0.72f),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(6.dp),
            ) {
                Text(
                    text = durationLabel,
                    fontSize = 8.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MONO_PRIMARY,
                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                )
            }
        }
    }
}

@Composable
private fun MonochromeTextAction(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = MONO_GLASS_FILL,
        border = BorderStroke(0.5.dp, MONO_BORDER_STRONG),
        modifier = Modifier.bouncyPress(0.95f),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = MONO_SECONDARY,
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = label,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                color = MONO_PRIMARY,
            )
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
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(MONO_GLASS_STRONG)
                .border(0.5.dp, MONO_BORDER_STRONG, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MONO_PRIMARY,
                modifier = Modifier.size(20.dp),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = MONO_PRIMARY,
            )
            Text(
                text = subtitle,
                fontSize = 12.sp,
                color = MONO_SECONDARY,
            )
        }
    }
}

@Composable
private fun MonochromeDownloadRow(
    item: NetworkDownloadItem,
    onPlay: () -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit,
) {
    val context = LocalContext.current
    val isDownloading = item.status == NetworkDownloadStatus.DOWNLOADING
    val isCompleted = item.status == NetworkDownloadStatus.COMPLETED
    val progress = if (item.totalBytes > 0L) {
        (item.downloadedBytes.toFloat() / item.totalBytes.toFloat()).coerceIn(0f, 1f)
    } else {
        -1f
    }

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

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = isCompleted, onClick = onPlay)
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            StreamThumbnailPreview(
                thumbnailRef = thumbPath,
                formatBadge = "",
                durationLabel = "",
                showPlayOverlay = isCompleted,
                cornerRadius = 8.dp,
                modifier = Modifier
                    .width(56.dp)
                    .aspectRatio(16f / 10f),
            )

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MONO_PRIMARY,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val statusText = when (item.status) {
                    NetworkDownloadStatus.DOWNLOADING -> {
                        val sizePart = if (item.totalBytes > 0L) {
                            "${formatMonoBytes(item.downloadedBytes)} / ${formatMonoBytes(item.totalBytes)}"
                        } else {
                            formatMonoBytes(item.downloadedBytes)
                        }
                        val speedPart = if (item.speedBytesPerSec > 0L) " · ${formatMonoBytes(item.speedBytesPerSec)}/s" else ""
                        "${item.destination.label} · $sizePart$speedPart"
                    }
                    NetworkDownloadStatus.COMPLETED -> "${item.destination.label} · ${formatMonoBytes(item.downloadedBytes)}"
                    NetworkDownloadStatus.FAILED -> "${item.destination.label} · ${item.errorMessage ?: "Failed"}"
                    NetworkDownloadStatus.CANCELLED -> "${item.destination.label} · Cancelled"
                }
                Text(
                    text = statusText,
                    fontSize = 10.5.sp,
                    color = MONO_MUTED,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (isDownloading) {
                IconButton(onClick = onCancel, modifier = Modifier.size(32.dp)) {
                    Icon(
                        imageVector = NextIcons.Close,
                        contentDescription = "Cancel download",
                        tint = MONO_SECONDARY,
                        modifier = Modifier.size(16.dp),
                    )
                }
            } else {
                if (isCompleted) {
                    Surface(
                        onClick = onPlay,
                        shape = CircleShape,
                        color = MONO_PRIMARY,
                    ) {
                        Icon(
                            imageVector = NextIcons.Play,
                            contentDescription = "Play downloaded video",
                            tint = MONO_INK_DARK,
                            modifier = Modifier
                                .padding(6.dp)
                                .size(13.dp),
                        )
                    }
                }
                IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Delete download",
                        tint = MONO_MUTED,
                        modifier = Modifier.size(17.dp),
                    )
                }
            }
        }

        if (isDownloading) {
            if (progress >= 0f) {
                LinearProgressIndicator(
                    progress = { progress },
                    color = MONO_PRIMARY,
                    trackColor = Color.White.copy(alpha = 0.14f),
                    strokeCap = StrokeCap.Round,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp),
                )
            } else {
                LinearProgressIndicator(
                    color = MONO_PRIMARY,
                    trackColor = Color.White.copy(alpha = 0.14f),
                    strokeCap = StrokeCap.Round,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp),
                )
            }
        }
    }
}

private fun formatMonoBytes(bytes: Long): String {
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
    val hasSchemeOrHost = "://" in lower || (trimmed.contains('.') && !trimmed.contains(' '))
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
    val parsed = runCatching { Uri.parse(normalizeStreamInput(trimmed)) }.getOrNull()
    val playable = hasSchemeOrHost && parsed != null && (!parsed.host.isNullOrBlank() || parsed.port > 0)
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
