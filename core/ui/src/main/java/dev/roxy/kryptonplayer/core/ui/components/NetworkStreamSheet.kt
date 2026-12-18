package dev.roxy.kryptonplayer.core.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.rememberCoroutineScope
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
import dev.roxy.kryptonplayer.core.common.playback.PlaybackIntentExtras
import dev.roxy.kryptonplayer.core.data.network.extractor.NetworkStreamHostResolver
import dev.roxy.kryptonplayer.core.data.network.extractor.ResolvedStreamResult
import dev.roxy.kryptonplayer.core.data.network.extractor.ResolvedStreamSource
import dev.roxy.kryptonplayer.core.data.network.extractor.StreamHostDetector
import dev.roxy.kryptonplayer.core.data.network.extractor.StreamHostKind
import dev.roxy.kryptonplayer.core.data.network.extractor.StreamSecurityGuard
import dev.roxy.kryptonplayer.core.ui.designsystem.NextIcons
import dev.roxy.kryptonplayer.core.ui.liquidglass.PlatformBackdrop
import kotlinx.coroutines.launch
import org.json.JSONArray

private val STREAM_SCHEMES = listOf("https://", "rtsp://", "rtmp://", "http://", "udp://", "tdlib://")
private val STREAM_ACCENT = Color(0xFF38BDF8)

private data class SupportedHosterPreset(
    val kind: StreamHostKind,
    val label: String,
    val samplePrefix: String,
)

private val SUPPORTED_HOSTERS = listOf(
    SupportedHosterPreset(StreamHostKind.LULUSTREAM, "LuluStream", "https://lulustream.com/e/"),
    SupportedHosterPreset(StreamHostKind.STREAMTAPE, "Streamtape", "https://streamtape.com/v/"),
    SupportedHosterPreset(StreamHostKind.DOODSTREAM, "DoodStream", "https://dood.wf/e/"),
    SupportedHosterPreset(StreamHostKind.STREAMWISH, "StreamWish", "https://streamwish.to/e/"),
    SupportedHosterPreset(StreamHostKind.VIDHIDE, "VidHide", "https://vidhidepro.com/v/"),
    SupportedHosterPreset(StreamHostKind.FILEMOON, "FileMoon", "https://filemoon.sx/e/"),
    SupportedHosterPreset(StreamHostKind.MIXDROP, "MixDrop", "https://mixdrop.ag/e/"),
    SupportedHosterPreset(StreamHostKind.VOE, "VOE", "https://voe.sx/"),
    SupportedHosterPreset(StreamHostKind.PIXELDRAIN, "Pixeldrain", "https://pixeldrain.com/u/"),
    SupportedHosterPreset(StreamHostKind.GOFILE, "GoFile", "https://gofile.io/d/"),
)

private data class NetworkStreamDescriptor(
    val badge: String,
    val description: String,
    val isPlayable: Boolean,
    val hostKind: StreamHostKind,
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
        // Fallback to package-scoped ACTION_VIEW resolution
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
 * Mochy-styled glass Network Stream button replacing the plain link icon.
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
 * Smart Mochy bottom sheet for network & web-host stream playback:
 * - Clipboard URL auto-detection + one-tap paste / resolve
 * - Protocol quick-fill chips (`https://`, `rtsp://`, `rtmp://`, `http://`, `udp://`, `tdlib://`)
 * - Built-in Multi-Host Stream Extractor for LuluStream, Streamtape, DoodStream, StreamWish,
 *   VidHide, FileMoon, MixDrop, VOE, Pixeldrain, GoFile, MediaFire & generic HTML5/HLS pages
 * - Automatic WebView Smart Browser Sniffer fallback for Cloudflare / dynamic JS embeds
 * - Quality & subtitle selector + persistent Recent Streams history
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

    var url by rememberSaveable(initialUrl) { mutableStateOf(initialUrl) }
    var clipboardUrl by remember { mutableStateOf<String?>(null) }
    var recentUrls by remember { mutableStateOf(NetworkStreamHistoryStore.load(context)) }

    var isResolving by remember { mutableStateOf(false) }
    var resolvedResult by remember { mutableStateOf<ResolvedStreamResult?>(null) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var sniffTargetUrl by remember { mutableStateOf<String?>(null) }
    var sniffAutoPlayPending by remember { mutableStateOf(false) }
    var sniffInteractiveMode by remember { mutableStateOf(false) }
    var sniffedTitle by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        clipboardUrl = readClipboardStreamUrl(context)
    }

    val descriptor = remember(url) { detectNetworkStreamInfo(url) }
    val showClipboardSuggestion = clipboardUrl != null && !clipboardUrl.equals(url.trim(), ignoreCase = true)

    fun clearResolutionState() {
        isResolving = false
        resolvedResult = null
        statusMessage = null
        sniffTargetUrl = null
        sniffAutoPlayPending = false
        sniffInteractiveMode = false
        sniffedTitle = null
    }

    fun dispatchPlayback(
        rawPageUrl: String,
        source: ResolvedStreamSource?,
        resolvedTitle: String?,
        subtitles: List<String>,
    ) {
        recentUrls = NetworkStreamHistoryStore.record(context, rawPageUrl)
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

    fun startResolve(rawInput: String, autoPlayOnSuccess: Boolean) {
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
                resolvedResult = ResolvedStreamResult(
                    originalUrl = cleaned,
                    hostKind = StreamHostDetector.detectHostKind(cleaned),
                    hostDisplayName = "Security Shield",
                    needsBrowserSniff = false,
                    diagnosticMessage = threat.reason ?: "Blocked unsafe URL",
                )
                statusMessage = threat.reason ?: "Blocked unsafe URL"
                return
            }
        }
        val detectedKind = StreamHostDetector.detectHostKind(cleaned)
        val isHttpScheme = lowerCleaned.startsWith("http://") || lowerCleaned.startsWith("https://")
        if (!detectedKind.supportsExtraction && !isHttpScheme && autoPlayOnSuccess) {
            recentUrls = NetworkStreamHistoryStore.record(context, cleaned)
            onDismiss()
            onPlayStream(cleaned)
            return
        }

        clearResolutionState()
        isResolving = true
        statusMessage = if (detectedKind == StreamHostKind.DIRECT) {
            "Verifying video stream & SSL safety..."
        } else {
            "Zero-JS extracting from ${detectedKind.displayName}..."
        }

        scope.launch {
            val result = resolver.resolve(cleaned)
            isResolving = false
            resolvedResult = result
            val subUrls = result.subtitles.map { it.url }

            if (result.sources.isNotEmpty()) {
                statusMessage = null
                val isMultiFileCloudFolder = result.sources.size > 1 &&
                    (result.hostKind == StreamHostKind.GOFILE || result.hostKind == StreamHostKind.PIXELDRAIN)
                if (autoPlayOnSuccess && !isMultiFileCloudFolder) {
                    dispatchPlayback(cleaned, result.sources.first(), result.title, subUrls)
                }
            } else if (result.needsBrowserSniff) {
                // Zero-JS default: never run page JavaScript automatically; let user opt in via "Sandboxed Sniff"
                statusMessage = result.diagnosticMessage
                    ?: "Needs JS player check — tap Sandboxed Sniff to run isolated browser"
            } else {
                // Explicitly blocked by StreamSecurityGuard / StreamMediaVerifier (e.g. .apk trap / HTML / SSRF)
                statusMessage = result.diagnosticMessage ?: "Blocked unsafe URL"
            }
        }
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
                            clearResolutionState()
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
                        val detectedBadge = remember(detected) { detectNetworkStreamInfo(detected).badge }
                        Text(
                            text = "Link detected in clipboard ($detectedBadge)",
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
                            clearResolutionState()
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
                        onClick = {
                            url = detected
                            clipboardUrl = null
                            startResolve(detected, autoPlayOnSuccess = true)
                        },
                        shape = CircleShape,
                        color = Color.White,
                    ) {
                        Icon(
                            imageVector = NextIcons.Play,
                            contentDescription = "Resolve & play clipboard stream",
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
                    onClick = {
                        url = applySchemeToUrl(url, scheme)
                        clearResolutionState()
                    },
                    shape = CircleShape,
                    color = if (active) Color.White else MochiTokens.CardSurface,
                    border = BorderStroke(
                        0.6.dp,
                        if (active) Color.White else MochiTokens.HairlineBorder,
                    ),
                    modifier = Modifier.bouncyPress(),
                ) {
                    Text(
                        text = scheme.removeSuffix("://"),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (active) Color.Black else Color.White.copy(alpha = 0.84f),
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                    )
                }
            }
        }

        // Supported Web Video Hosters Strip (LuluStream, Streamtape, DoodStream, StreamWish, etc.)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = null,
                tint = STREAM_ACCENT,
                modifier = Modifier.size(13.dp),
            )
            SUPPORTED_HOSTERS.forEach { preset ->
                val matched = descriptor.hostKind == preset.kind
                Surface(
                    onClick = {
                        if (url.isBlank() || SUPPORTED_HOSTERS.any { url == it.samplePrefix }) {
                            url = preset.samplePrefix
                            clearResolutionState()
                        } else {
                            Toast.makeText(
                                context,
                                "${preset.label} links auto-extract in Network Stream",
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                    },
                    shape = RoundedCornerShape(9.dp),
                    color = if (matched) STREAM_ACCENT.copy(alpha = 0.22f) else MochiTokens.CardSurface,
                    border = BorderStroke(
                        0.6.dp,
                        if (matched) STREAM_ACCENT else MochiTokens.HairlineBorder,
                    ),
                ) {
                    Text(
                        text = preset.label,
                        fontSize = 10.5.sp,
                        fontWeight = if (matched) FontWeight.Bold else FontWeight.Medium,
                        color = if (matched) Color.White else MochiTokens.SubtleText,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }
        }

        // URL Input Field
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
                    text = "Paste .m3u8, LuluStream, Streamtape, Dood, or GoFile URL",
                    color = MochiTokens.SubtleText,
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
                                    clearResolutionState()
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
                    if (descriptor.isPlayable && !isResolving) {
                        startResolve(url, autoPlayOnSuccess = true)
                    }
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

        // Primary Mochy Action Row: Resolve & Play / Play Stream + Inspect Qualities + Copy + Share
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val playEnabled = descriptor.isPlayable && !isResolving
            val needsExtraction = descriptor.hostKind.supportsExtraction
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(46.dp)
                    .clip(CircleShape)
                    .background(if (playEnabled) Color.White else MochiTokens.ElevatedSurface)
                    .bouncyPress()
                    .clickable(enabled = playEnabled) {
                        startResolve(url, autoPlayOnSuccess = true)
                    },
                contentAlignment = Alignment.Center,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    if (isResolving) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.2.dp,
                            color = Color.White,
                        )
                    } else {
                        Icon(
                            imageVector = NextIcons.Play,
                            contentDescription = null,
                            tint = if (playEnabled) Color.Black else MochiTokens.SubtleText,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = when {
                            isResolving -> "Resolving..."
                            needsExtraction -> "Resolve & Play"
                            else -> "Play Stream"
                        },
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = when {
                            isResolving -> Color.White
                            playEnabled -> Color.Black
                            else -> MochiTokens.SubtleText
                        },
                    )
                }
            }

            if (descriptor.isPlayable && needsExtraction && !isResolving) {
                Surface(
                    onClick = { startResolve(url, autoPlayOnSuccess = false) },
                    shape = CircleShape,
                    color = MochiTokens.CardSurface,
                    border = BorderStroke(0.6.dp, STREAM_ACCENT.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .size(46.dp)
                        .bouncyPress(),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.TravelExplore,
                            contentDescription = "Inspect sources & quality",
                            tint = STREAM_ACCENT,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                }
            }

            if (descriptor.isPlayable) {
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

        // Privacy & Security Shield status strip
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xFF10B981).copy(alpha = 0.08f))
                .padding(horizontal = 10.dp, vertical = 5.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Shield,
                contentDescription = null,
                tint = Color(0xFF34D399),
                modifier = Modifier.size(13.dp),
            )
            Text(
                text = "Shield Active • Zero telemetry · TLS + 64-byte video verify · Zero auto-JS",
                fontSize = 10.5.sp,
                color = Color(0xFFA7F3D0),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        // Extraction Status / Manual Web Sniffer Trigger
        AnimatedVisibility(visible = !statusMessage.isNullOrBlank() && sniffTargetUrl == null) {
            val isSecurityBlock = resolvedResult != null &&
                resolvedResult?.sources?.isEmpty() == true &&
                resolvedResult?.needsBrowserSniff == false
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MochiTokens.ElevatedSurface,
                border = BorderStroke(
                    0.6.dp,
                    if (isSecurityBlock) Color(0xFFEF4444).copy(alpha = 0.55f) else MochiTokens.HairlineBorder,
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = statusMessage.orEmpty(),
                        fontSize = 11.5.sp,
                        color = if (isSecurityBlock) Color(0xFFFCA5A5) else MochiTokens.SubtleText,
                        modifier = Modifier.weight(1f),
                    )
                    if (descriptor.isPlayable && !isResolving && !isSecurityBlock) {
                        Surface(
                            onClick = {
                                val normalized = normalizeStreamInput(url)
                                val threat = StreamSecurityGuard.inspectRequestUrl(normalized, blockPrivateNetwork = false)
                                if (threat.isBlocked) {
                                    statusMessage = threat.reason ?: "Blocked unsafe URL"
                                } else {
                                    sniffAutoPlayPending = false
                                    sniffTargetUrl = normalized
                                    sniffInteractiveMode = true
                                }
                            },
                            shape = CircleShape,
                            color = STREAM_ACCENT.copy(alpha = 0.2f),
                        ) {
                            Text(
                                text = "Sandboxed Sniff",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            )
                        }
                    }
                }
            }
        }

        // Embedded WebView Sniffer Fallback Panel
        val activeSniffUrl = sniffTargetUrl
        if (activeSniffUrl != null) {
            StreamWebSnifferPanel(
                targetUrl = activeSniffUrl,
                interactiveMode = sniffInteractiveMode,
                onToggleInteractive = { sniffInteractiveMode = it },
                onTitleDetected = { detected -> sniffedTitle = detected },
                onStreamCaptured = { capturedSources ->
                    val current = resolvedResult
                    val mergedTitle = current?.title ?: sniffedTitle
                    val mergedSubs = current?.subtitles.orEmpty()
                    val shouldAutoPlay = sniffAutoPlayPending
                    sniffTargetUrl = null
                    isResolving = true
                    statusMessage = "Verifying captured video bytes..."

                    scope.launch {
                        val (verifiedSources, blockedMsg) = resolver.verifyCapturedSources(activeSniffUrl, capturedSources)
                        isResolving = false
                        if (verifiedSources.isEmpty()) {
                            resolvedResult = ResolvedStreamResult(
                                originalUrl = activeSniffUrl,
                                hostKind = descriptor.hostKind,
                                hostDisplayName = descriptor.hostKind.displayName,
                                title = mergedTitle,
                                needsBrowserSniff = false,
                                diagnosticMessage = blockedMsg ?: "Blocked non-video / unsafe response from captured stream",
                            )
                            statusMessage = blockedMsg ?: "Blocked non-video / unsafe response"
                        } else if (shouldAutoPlay) {
                            statusMessage = null
                            dispatchPlayback(
                                rawPageUrl = normalizeStreamInput(url),
                                source = verifiedSources.first(),
                                resolvedTitle = mergedTitle,
                                subtitles = mergedSubs.map { it.url },
                            )
                        } else {
                            statusMessage = null
                            resolvedResult = ResolvedStreamResult(
                                originalUrl = activeSniffUrl,
                                hostKind = descriptor.hostKind,
                                hostDisplayName = descriptor.hostKind.displayName,
                                title = mergedTitle,
                                thumbnailUrl = current?.thumbnailUrl,
                                sources = verifiedSources,
                                subtitles = mergedSubs,
                            )
                        }
                    }
                },
                onCancel = {
                    sniffTargetUrl = null
                    sniffAutoPlayPending = false
                },
            )
        }

        // Resolved Stream Quality / Subtitle Picker Card
        val resolved = resolvedResult
        if (resolved != null && resolved.sources.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MochiTokens.ElevatedSurface,
                border = BorderStroke(0.8.dp, STREAM_ACCENT.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = resolved.title ?: "${resolved.hostDisplayName} Ready",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val subInfo = if (resolved.subtitles.isNotEmpty()) {
                                " • ${resolved.subtitles.size} subtitle${if (resolved.subtitles.size > 1) "s" else ""}"
                            } else {
                                ""
                            }
                            Text(
                                text = "${resolved.sources.size} stream source${if (resolved.sources.size > 1) "s" else ""}$subInfo",
                                fontSize = 11.sp,
                                color = STREAM_ACCENT,
                            )
                        }
                        Surface(
                            onClick = {
                                sniffAutoPlayPending = false
                                sniffTargetUrl = normalizeStreamInput(url)
                                sniffInteractiveMode = true
                            },
                            shape = CircleShape,
                            color = Color.White.copy(alpha = 0.1f),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Language,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(13.dp),
                                )
                                Text(
                                    text = "Sniff",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White,
                                )
                            }
                        }
                    }

                    resolved.sources.forEach { src ->
                        Surface(
                            onClick = {
                                dispatchPlayback(
                                    rawPageUrl = normalizeStreamInput(url),
                                    source = src,
                                    resolvedTitle = resolved.title,
                                    subtitles = resolved.subtitles.map { it.url },
                                )
                            },
                            shape = RoundedCornerShape(12.dp),
                            color = MochiTokens.CardSurface,
                            border = BorderStroke(0.6.dp, MochiTokens.HairlineBorder),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = STREAM_ACCENT.copy(alpha = 0.18f),
                                ) {
                                    Text(
                                        text = src.qualityLabel,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = STREAM_ACCENT,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    ) {
                                        Text(
                                            text = src.label,
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = Color.White,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false),
                                        )
                                        if (src.isMediaVerified) {
                                            Icon(
                                                imageVector = Icons.Rounded.Shield,
                                                contentDescription = "Verified video bytes",
                                                tint = Color(0xFF34D399),
                                                modifier = Modifier.size(13.dp),
                                            )
                                        }
                                    }
                                    Text(
                                        text = src.url,
                                        fontSize = 10.5.sp,
                                        color = MochiTokens.SubtleText,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        copyTextToClipboard(context, src.url)
                                        Toast.makeText(context, "Direct CDN URL copied", Toast.LENGTH_SHORT).show()
                                    },
                                    modifier = Modifier.size(30.dp),
                                ) {
                                    Icon(
                                        imageVector = NextIcons.Copy,
                                        contentDescription = "Copy direct link",
                                        tint = MochiTokens.SubtleText,
                                        modifier = Modifier.size(15.dp),
                                    )
                                }
                                Surface(
                                    shape = CircleShape,
                                    color = Color.White,
                                ) {
                                    Icon(
                                        imageVector = NextIcons.Play,
                                        contentDescription = "Play this source",
                                        tint = Color.Black,
                                        modifier = Modifier
                                            .padding(5.dp)
                                            .size(14.dp),
                                    )
                                }
                            }
                        }
                    }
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
                    onClick = {
                        url = historyItem
                        clearResolutionState()
                    },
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
                            onClick = {
                                url = historyItem
                                startResolve(historyItem, autoPlayOnSuccess = true)
                            },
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

private fun normalizeStreamInput(raw: String): String = StreamHostDetector.normalizeUrl(raw)

private fun applySchemeToUrl(current: String, newScheme: String): String {
    val trimmed = current.trim()
    if (trimmed.isEmpty()) return newScheme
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
            description = "Direct · HLS · LuluStream · Streamtape · Dood",
            isPlayable = false,
            hostKind = StreamHostKind.DIRECT,
        )
    }
    val lower = trimmed.lowercase()
    val hasSchemeOrHost = "://" in lower || (trimmed.contains('.') && !trimmed.contains(' '))
    val hostKind = StreamHostDetector.detectHostKind(trimmed)
    val (badge, desc) = when (hostKind) {
        StreamHostKind.LULUSTREAM -> hostKind.badge to "LuluStream / LuluVdo Video Host"
        StreamHostKind.STREAMTAPE -> hostKind.badge to "Streamtape Direct MP4 Extractor"
        StreamHostKind.DOODSTREAM -> hostKind.badge to "DoodStream / Mirror Extractor"
        StreamHostKind.STREAMWISH -> hostKind.badge to "StreamWish Embed Extractor"
        StreamHostKind.VIDHIDE -> hostKind.badge to "VidHide Embed Extractor"
        StreamHostKind.FILEMOON -> hostKind.badge to "FileMoon Embed Extractor"
        StreamHostKind.MIXDROP -> hostKind.badge to "MixDrop Direct MP4 Extractor"
        StreamHostKind.VOE -> hostKind.badge to "VOE Stream Extractor"
        StreamHostKind.PIXELDRAIN -> hostKind.badge to "Pixeldrain Cloud Video"
        StreamHostKind.GOFILE -> hostKind.badge to "GoFile Cloud Stream Extractor"
        StreamHostKind.MEDIAFIRE -> hostKind.badge to "MediaFire Direct Stream"
        StreamHostKind.VIDOZA -> hostKind.badge to "Vidoza Video Extractor"
        StreamHostKind.MP4UPLOAD -> hostKind.badge to "Mp4Upload Video Extractor"
        StreamHostKind.GENERIC_WEB -> hostKind.badge to "Web Page / Embed Auto-Extractor"
        StreamHostKind.DIRECT -> when {
            lower.startsWith("tdlib://") -> "TG" to "Telegram MTProto Stream"
            lower.contains(".m3u8") -> "HLS" to "HLS Live / Adaptive Stream (.m3u8)"
            lower.contains(".mpd") -> "DASH" to "MPEG-DASH Manifest (.mpd)"
            lower.startsWith("rtsp://") -> "RTSP" to "RTSP Live Network Feed"
            lower.startsWith("rtmp://") -> "RTMP" to "RTMP Live Broadcast"
            lower.startsWith("udp://") || lower.startsWith("rtp://") -> "UDP" to "UDP / RTP Multicast Stream"
            lower.contains(".mkv") -> "MKV" to "Matroska Video Stream (.mkv)"
            lower.contains(".mp4") -> "MP4" to "MP4 Direct Stream (.mp4)"
            else -> "STREAM" to "Direct Network Video Stream"
        }
    }
    val parsed = runCatching { Uri.parse(normalizeStreamInput(trimmed)) }.getOrNull()
    val playable = hasSchemeOrHost && parsed != null && (!parsed.host.isNullOrBlank() || parsed.port > 0)
    return NetworkStreamDescriptor(
        badge = badge,
        description = desc,
        isPlayable = playable,
        hostKind = hostKind,
    )
}

private fun extractStreamLabel(url: String): String {
    val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return url
    val lastSeg = uri.lastPathSegment?.takeIf { it.isNotBlank() && it != "/" }
    val host = uri.host?.takeIf { it.isNotBlank() }
    return when {
        lastSeg != null && host != null -> "$lastSeg • $host"
        lastSeg != null -> lastSeg
        host != null -> host
        else -> url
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
