package dev.roxy.kryptonplayer.core.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Link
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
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
import kotlinx.coroutines.launch
import java.util.Locale

private val STREAM_SCHEMES = listOf("https://", "rtsp://", "rtmp://", "http://", "udp://", "tdlib://")

// Pure monochrome black & white palette matching Telegram Cloud dark aesthetic
private val MONO_BG = Color(0xFF000000)
private val MONO_SURFACE = Color(0xFF111113)
private val MONO_ELEVATED = Color(0xFF1C1C1F)
private val MONO_BORDER = Color.White.copy(alpha = 0.09f)
private val MONO_DIVIDER = Color.White.copy(alpha = 0.07f)
private val MONO_PRIMARY = Color.White
private val MONO_SECONDARY = Color.White.copy(alpha = 0.58f)
private val MONO_MUTED = Color.White.copy(alpha = 0.38f)

private data class NetworkStreamDescriptor(
    val badge: String,
    val isPlayable: Boolean,
    val hostKind: StreamHostKind,
)

private data class PendingDownloadTarget(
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
    val lower = normalized.lowercase()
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
 * Full-screen OLED monochrome black & white Network Stream UI (not a bottom sheet).
 * - Clean single URL input supporting direct streams + Vidara, FileMoon, LuluStream, Streamtape,
 *   DoodStream, StreamWish, VidHide, MixDrop, VOE, Pixeldrain, GoFile, MediaFire, Mp4Upload.
 * - Direct playback + offline Download with two storage targets: **In-App** and **Local Storage**.
 */
@Composable
fun MochyNetworkStreamSheet(
    onDismiss: () -> Unit,
    onPlayStream: (String) -> Unit,
    initialUrl: String = "",
    onPlayResolvedStream: ((NetworkStreamPlayPayload) -> Unit)? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val resolver = remember { NetworkStreamHostResolver.shared }
    val downloads by NetworkStreamDownloader.downloads.collectAsState()

    var url by rememberSaveable(initialUrl) { mutableStateOf(initialUrl) }
    var clipboardUrl by remember { mutableStateOf<String?>(null) }
    var isResolving by remember { mutableStateOf(false) }
    var resolvedResult by remember { mutableStateOf<ResolvedStreamResult?>(null) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var pendingDownload by remember { mutableStateOf<PendingDownloadTarget?>(null) }
    var entered by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        entered = true
        clipboardUrl = readClipboardStreamUrl(context)
        NetworkStreamDownloader.ensureSavedInAppLoaded(context)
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
        source: ResolvedStreamSource?,
        resolvedTitle: String?,
        subtitles: List<String>,
    ) {
        onDismiss()
        if (source == null) {
            onPlayStream(rawPageUrl)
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
        } else if (hasCustomExtras || payload.url != rawPageUrl) {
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
        val lowerCleaned = cleaned.lowercase()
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
            onDismiss()
            onPlayStream(cleaned)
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
            isResolving = false
            resolvedResult = result
            val subUrls = result.subtitles.map { it.url }

            if (result.sources.isNotEmpty()) {
                statusMessage = null
                if (downloadDestinationOnSuccess != null) {
                    val primary = result.sources.first()
                    NetworkStreamDownloader.startDownload(
                        context = context,
                        source = primary,
                        title = result.title,
                        destination = downloadDestinationOnSuccess,
                    )
                    Toast.makeText(
                        context,
                        "Downloading to ${downloadDestinationOnSuccess.label}",
                        Toast.LENGTH_SHORT,
                    ).show()
                } else {
                    val isMultiFileCloudFolder = result.sources.size > 1 &&
                        (result.hostKind == StreamHostKind.GOFILE || result.hostKind == StreamHostKind.PIXELDRAIN)
                    if (autoPlayOnSuccess && !isMultiFileCloudFolder) {
                        dispatchPlayback(cleaned, result.sources.first(), result.title, subUrls)
                    }
                }
            } else {
                statusMessage = result.diagnosticMessage ?: "No playable stream found"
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
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MONO_BG,
        ) {
            AnimatedVisibility(
                visible = entered,
                enter = fadeIn(tween(180)) + slideInVertically(tween(220)) { it / 16 },
                exit = fadeOut(tween(140)),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .imePadding(),
                ) {
                    // Minimal Full-Screen Monochrome Top Bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = onDismiss) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Back",
                                tint = MONO_PRIMARY,
                            )
                        }
                        Text(
                            text = "Network Stream",
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold,
                            color = MONO_PRIMARY,
                            modifier = Modifier
                                .weight(1f)
                                .padding(start = 4.dp),
                        )
                        if (url.isNotBlank()) {
                            Surface(
                                shape = CircleShape,
                                color = MONO_SURFACE,
                                border = BorderStroke(0.8.dp, MONO_BORDER),
                                modifier = Modifier.padding(end = 8.dp),
                            ) {
                                Text(
                                    text = descriptor.badge,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MONO_PRIMARY,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = MONO_DIVIDER)

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 20.dp, vertical = 22.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp),
                    ) {
                        // Clean centered monochrome header mark
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(58.dp)
                                    .clip(CircleShape)
                                    .background(MONO_SURFACE)
                                    .border(0.8.dp, MONO_BORDER, CircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    painter = painterResource(id = NextIcons.NetworkStreamCustom),
                                    contentDescription = null,
                                    tint = MONO_PRIMARY,
                                    modifier = Modifier.size(26.dp),
                                )
                            }
                            Text(
                                text = "Paste a stream link to watch or download",
                                fontSize = 13.5.sp,
                                color = MONO_SECONDARY,
                            )
                        }

                        // Compact Monochrome Clipboard Suggestion
                        AnimatedVisibility(visible = showClipboardSuggestion) {
                            val detected = clipboardUrl.orEmpty()
                            Surface(
                                onClick = {
                                    url = detected
                                    clipboardUrl = null
                                    clearResolutionState()
                                },
                                shape = RoundedCornerShape(14.dp),
                                color = MONO_SURFACE,
                                border = BorderStroke(0.8.dp, MONO_BORDER),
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
                                        imageVector = Icons.Rounded.Link,
                                        contentDescription = null,
                                        tint = MONO_PRIMARY,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Text(
                                        text = detected,
                                        fontSize = 12.sp,
                                        color = MONO_SECONDARY,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Text(
                                        text = "Paste",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MONO_PRIMARY,
                                    )
                                }
                            }
                        }

                        // Single Clean URL Input Field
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
                                    text = "Paste .m3u8, MP4, FileMoon, LuluStream, Vidara, or GoFile URL",
                                    color = MONO_MUTED,
                                    fontSize = 13.sp,
                                )
                            },
                            trailingIcon = {
                                if (url.isNotEmpty()) {
                                    IconButton(onClick = {
                                        url = ""
                                        clearResolutionState()
                                    }) {
                                        Icon(
                                            imageVector = NextIcons.Close,
                                            contentDescription = "Clear URL",
                                            tint = MONO_SECONDARY,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                } else {
                                    Text(
                                        text = "Paste",
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MONO_PRIMARY,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable {
                                                val pasted = readClipboardText(context)
                                                if (pasted.isNullOrBlank()) {
                                                    Toast.makeText(context, "Clipboard is empty", Toast.LENGTH_SHORT).show()
                                                } else {
                                                    url = pasted
                                                    clearResolutionState()
                                                }
                                            }
                                            .padding(horizontal = 12.dp, vertical = 6.dp),
                                    )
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
                                focusedContainerColor = MONO_SURFACE,
                                unfocusedContainerColor = MONO_SURFACE,
                                focusedBorderColor = Color.White.copy(alpha = 0.65f),
                                unfocusedBorderColor = MONO_BORDER,
                                focusedTextColor = MONO_PRIMARY,
                                unfocusedTextColor = MONO_PRIMARY,
                                cursorColor = MONO_PRIMARY,
                            ),
                        )

                        // Primary Monochrome Actions: Play + Download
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
                                shape = RoundedCornerShape(14.dp),
                                color = when {
                                    actionEnabled -> MONO_PRIMARY
                                    isResolving -> MONO_ELEVATED
                                    else -> MONO_SURFACE
                                },
                                border = if (!actionEnabled && !isResolving) BorderStroke(0.8.dp, MONO_BORDER) else null,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .bouncyPress(),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center,
                                ) {
                                    if (isResolving) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(18.dp),
                                            strokeWidth = 2.dp,
                                            color = MONO_PRIMARY,
                                        )
                                    } else {
                                        Icon(
                                            imageVector = NextIcons.Play,
                                            contentDescription = null,
                                            tint = if (actionEnabled) Color.Black else MONO_MUTED,
                                            modifier = Modifier.size(19.dp),
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(7.dp))
                                    Text(
                                        text = when {
                                            isResolving -> "Loading..."
                                            descriptor.hostKind.supportsExtraction -> "Play"
                                            else -> "Play"
                                        },
                                        fontSize = 14.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = when {
                                            isResolving -> MONO_PRIMARY
                                            actionEnabled -> Color.Black
                                            else -> MONO_MUTED
                                        },
                                    )
                                }
                            }

                            Surface(
                                onClick = {
                                    if (!actionEnabled) return@Surface
                                    val firstSource = resolvedResult?.sources?.firstOrNull()
                                    pendingDownload = PendingDownloadTarget(
                                        source = firstSource,
                                        title = resolvedResult?.title,
                                    )
                                },
                                enabled = actionEnabled,
                                shape = RoundedCornerShape(14.dp),
                                color = MONO_SURFACE,
                                border = BorderStroke(
                                    0.8.dp,
                                    if (actionEnabled) Color.White.copy(alpha = 0.24f) else MONO_BORDER,
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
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
                                    Spacer(modifier = Modifier.width(7.dp))
                                    Text(
                                        text = "Download",
                                        fontSize = 14.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (actionEnabled) MONO_PRIMARY else MONO_MUTED,
                                    )
                                }
                            }
                        }

                        // Compact Copy / Share Row (only when URL is playable)
                        AnimatedVisibility(visible = descriptor.isPlayable) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                            ) {
                                MonochromeTextAction(
                                    icon = NextIcons.Copy,
                                    label = "Copy",
                                    onClick = {
                                        copyTextToClipboard(context, normalizeStreamInput(url))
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

                        // Minimal Monochrome Status / Error Card
                        AnimatedVisibility(visible = !statusMessage.isNullOrBlank()) {
                            val msg = statusMessage.orEmpty()
                            val isBlocked = msg.startsWith("Blocked", ignoreCase = true)
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MONO_SURFACE,
                                border = BorderStroke(0.8.dp, MONO_BORDER),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    if (isResolving) {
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
                                    if (descriptor.isPlayable && !isResolving && !isBlocked) {
                                        Surface(
                                            onClick = { startResolve(url, autoPlayOnSuccess = false) },
                                            shape = CircleShape,
                                            color = MONO_ELEVATED,
                                            border = BorderStroke(0.8.dp, MONO_BORDER),
                                        ) {
                                            Text(
                                                text = "Retry",
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MONO_PRIMARY,
                                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Resolved Sources Card (monochrome, only shown when sources are resolved)
                        val resolved = resolvedResult
                        if (resolved != null && resolved.sources.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = (resolved.title ?: resolved.hostDisplayName).uppercase(Locale.US),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    letterSpacing = 0.8.sp,
                                    color = MONO_MUTED,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 4.dp),
                                )
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = MONO_SURFACE,
                                    border = BorderStroke(0.8.dp, MONO_BORDER),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Column(modifier = Modifier.fillMaxWidth()) {
                                        resolved.sources.forEachIndexed { idx, src ->
                                            if (idx > 0) {
                                                HorizontalDivider(
                                                    color = MONO_DIVIDER,
                                                    modifier = Modifier.padding(horizontal = 14.dp),
                                                )
                                            }
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clickable {
                                                        dispatchPlayback(
                                                            rawPageUrl = normalizeStreamInput(url),
                                                            source = src,
                                                            resolvedTitle = resolved.title,
                                                            subtitles = resolved.subtitles.map { it.url },
                                                        )
                                                    }
                                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            ) {
                                                Surface(
                                                    shape = RoundedCornerShape(7.dp),
                                                    color = MONO_ELEVATED,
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
                                                        tint = Color.Black,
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

                        // Active & Saved Downloads (hidden completely when empty)
                        if (downloads.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = "DOWNLOADS",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    letterSpacing = 0.8.sp,
                                    color = MONO_MUTED,
                                    modifier = Modifier.padding(horizontal = 4.dp),
                                )
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = MONO_SURFACE,
                                    border = BorderStroke(0.8.dp, MONO_BORDER),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Column(modifier = Modifier.fillMaxWidth()) {
                                        downloads.forEachIndexed { idx, item ->
                                            if (idx > 0) {
                                                HorizontalDivider(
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
                                                onDelete = { NetworkStreamDownloader.remove(context, item) },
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
    }

    // Monochrome 2-Option Download Destination Dialog (In-App vs Local Storage)
    val target = pendingDownload
    if (target != null) {
        Dialog(onDismissRequest = { pendingDownload = null }) {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MONO_SURFACE,
                border = BorderStroke(0.8.dp, MONO_BORDER),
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
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = MONO_PRIMARY,
                        modifier = Modifier.padding(horizontal = 20.dp),
                    )
                    Text(
                        text = "Choose where to download this stream",
                        fontSize = 12.5.sp,
                        color = MONO_SECONDARY,
                        modifier = Modifier
                            .padding(horizontal = 20.dp)
                            .padding(bottom = 8.dp),
                    )

                    HorizontalDivider(color = MONO_DIVIDER)

                    DownloadChoiceRow(
                        icon = Icons.Rounded.PhoneAndroid,
                        title = "In-App",
                        subtitle = "Save privately inside Krypton Player",
                        onClick = {
                            val chosen = target
                            pendingDownload = null
                            if (chosen.source != null) {
                                NetworkStreamDownloader.startDownload(
                                    context = context,
                                    source = chosen.source,
                                    title = chosen.title,
                                    destination = NetworkDownloadDestination.IN_APP_CACHE,
                                )
                                Toast.makeText(context, "Downloading to In-App storage", Toast.LENGTH_SHORT).show()
                            } else {
                                startResolve(
                                    rawInput = url,
                                    autoPlayOnSuccess = false,
                                    downloadDestinationOnSuccess = NetworkDownloadDestination.IN_APP_CACHE,
                                )
                            }
                        },
                    )

                    HorizontalDivider(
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
                                    context = context,
                                    source = chosen.source,
                                    title = chosen.title,
                                    destination = NetworkDownloadDestination.LOCAL_STORAGE,
                                )
                                Toast.makeText(context, "Downloading to Local Storage", Toast.LENGTH_SHORT).show()
                            } else {
                                startResolve(
                                    rawInput = url,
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
}

@Composable
private fun MonochromeTextAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = MONO_SURFACE,
        border = BorderStroke(0.8.dp, MONO_BORDER),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = MONO_SECONDARY,
                modifier = Modifier.size(15.dp),
            )
            Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = MONO_PRIMARY,
            )
        }
    }
}

@Composable
private fun DownloadChoiceRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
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
                .background(MONO_ELEVATED),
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
    val isDownloading = item.status == NetworkDownloadStatus.DOWNLOADING
    val isCompleted = item.status == NetworkDownloadStatus.COMPLETED
    val progress = if (item.totalBytes > 0L) {
        (item.downloadedBytes.toFloat() / item.totalBytes.toFloat()).coerceIn(0f, 1f)
    } else {
        -1f
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = isCompleted, onClick = onPlay)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    fontSize = 13.sp,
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
                    fontSize = 11.sp,
                    color = MONO_SECONDARY,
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
                            tint = Color.Black,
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
    val lower = trimmed.lowercase()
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
    val lower = text.lowercase()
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
