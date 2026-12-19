@file:OptIn(ExperimentalMaterial3Api::class)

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
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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

// Telegram Cloud visual palette matching TelegramCloudSettingsSheet & FloatingDownloadBar
private val TG_SHEET_BG = Color(0xFF111319)
private val TG_CARD_BG = Color(0xFF131722)
private val TG_ELEVATED_BG = Color(0xFF191F2E)
private val TG_BLUE = Color(0xFF2AABEE)
private val TG_BORDER = Color.White.copy(alpha = 0.08f)
private val TG_DIVIDER = Color.White.copy(alpha = 0.09f)
private val TG_SUBTLE = Color.White.copy(alpha = 0.62f)
private val TG_SAFE_GREEN = Color(0xFF34D399)
private val TG_ERROR_RED = Color(0xFFFF6B6B)

private data class SupportedHosterPreset(
    val kind: StreamHostKind,
    val label: String,
    val samplePrefix: String,
)

private val SUPPORTED_HOSTERS = listOf(
    SupportedHosterPreset(StreamHostKind.VIDARA, "Vidara", "https://vidara.to/e/"),
    SupportedHosterPreset(StreamHostKind.FILEMOON, "FileMoon", "https://filemoon.sx/e/"),
    SupportedHosterPreset(StreamHostKind.LULUSTREAM, "LuluStream", "https://lulustream.com/e/"),
    SupportedHosterPreset(StreamHostKind.STREAMTAPE, "Streamtape", "https://streamtape.com/v/"),
    SupportedHosterPreset(StreamHostKind.DOODSTREAM, "DoodStream", "https://dood.wf/e/"),
    SupportedHosterPreset(StreamHostKind.STREAMWISH, "StreamWish", "https://streamwish.to/e/"),
    SupportedHosterPreset(StreamHostKind.VIDHIDE, "VidHide", "https://vidhidepro.com/v/"),
    SupportedHosterPreset(StreamHostKind.MIXDROP, "MixDrop", "https://mixdrop.ag/e/"),
    SupportedHosterPreset(StreamHostKind.VOE, "VOE", "https://voe.sx/"),
    SupportedHosterPreset(StreamHostKind.PIXELDRAIN, "Pixeldrain", "https://pixeldrain.com/u/"),
    SupportedHosterPreset(StreamHostKind.GOFILE, "GoFile", "https://gofile.io/d/"),
    SupportedHosterPreset(StreamHostKind.MEDIAFIRE, "MediaFire", "https://www.mediafire.com/file/"),
    SupportedHosterPreset(StreamHostKind.VIDOZA, "Vidoza", "https://vidoza.net/"),
    SupportedHosterPreset(StreamHostKind.MP4UPLOAD, "Mp4Upload", "https://www.mp4upload.com/embed-"),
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
 * Liquid Glass Network Stream button matching the top bar aesthetic.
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
 * Telegram Cloud styled bottom sheet for Network & Video-Host streaming:
 * - Obsidian `#111319` sheet + `#131722` grouped inset cards + Telegram Cloud Blue `#2AABEE` accents
 * - Clipboard URL auto-detection with one-tap Paste / Resolve & Play
 * - Proven CloudStream / Decryptor / voe-dl pure HTTP multi-host extractors (zero WebView sniffer)
 * - Quality & subtitle picker with `LottieTelegramCheck` / `LottieTelegramBolt` / `LottieTelegramWarning`
 * - Segmented bottom section: `Recent` history & `Hosters` quick-fill directory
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
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var url by rememberSaveable(initialUrl) { mutableStateOf(initialUrl) }
    var clipboardUrl by remember { mutableStateOf<String?>(null) }
    var recentUrls by remember { mutableStateOf(NetworkStreamHistoryStore.load(context)) }
    var selectedTab by rememberSaveable { mutableIntStateOf(if (recentUrls.isNotEmpty()) 0 else 1) }

    var isResolving by remember { mutableStateOf(false) }
    var resolvedResult by remember { mutableStateOf<ResolvedStreamResult?>(null) }
    var statusMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        clipboardUrl = readClipboardStreamUrl(context)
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
            "Verifying video stream & TLS safety..."
        } else {
            "Extracting direct stream from ${detectedKind.displayName}..."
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
            } else {
                statusMessage = result.diagnosticMessage ?: "No playable direct stream found"
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = TG_SHEET_BG,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 10.dp, bottom = 6.dp)
                    .width(36.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.28f)),
            )
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 18.dp)
                .padding(top = 4.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Telegram Cloud Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    TG_BLUE.copy(alpha = 0.26f),
                                    TG_CARD_BG,
                                ),
                            ),
                        )
                        .border(1.dp, TG_BLUE.copy(alpha = 0.32f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(id = NextIcons.NetworkStreamCustom),
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(22.dp),
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = "Network Stream",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = descriptor.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = TG_SUBTLE,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (url.isNotBlank()) {
                    Surface(
                        shape = CircleShape,
                        color = TG_BLUE.copy(alpha = 0.16f),
                        border = BorderStroke(0.8.dp, TG_BLUE.copy(alpha = 0.42f)),
                    ) {
                        Text(
                            text = descriptor.badge,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = TG_BLUE,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }
            }

            HorizontalDivider(color = TG_DIVIDER)

            // Clipboard Suggestion (Telegram Cloud inset card)
            AnimatedVisibility(visible = showClipboardSuggestion) {
                val detected = clipboardUrl.orEmpty()
                val detectedBadge = remember(detected) { detectNetworkStreamInfo(detected).badge }
                TelegramInsetCard(
                    borderColor = TG_BLUE.copy(alpha = 0.32f),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                url = detected
                                clipboardUrl = null
                                clearResolutionState()
                            }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(TG_BLUE.copy(alpha = 0.18f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Link,
                                contentDescription = null,
                                tint = TG_BLUE,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Link in clipboard · $detectedBadge",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                            )
                            Text(
                                text = detected,
                                fontSize = 11.sp,
                                color = TG_SUBTLE,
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
                            color = Color.White.copy(alpha = 0.10f),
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
                            color = TG_BLUE,
                            modifier = Modifier.bouncyPress(),
                        ) {
                            Icon(
                                imageVector = NextIcons.Play,
                                contentDescription = "Resolve & play clipboard stream",
                                tint = Color.White,
                                modifier = Modifier
                                    .padding(7.dp)
                                    .size(15.dp),
                            )
                        }
                    }
                }
            }

            // Section 1: Stream Link & Direct Controls
            TelegramSectionLabel("Stream Link")
            TelegramInsetCard {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    // Quick protocol chips row
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        STREAM_SCHEMES.forEach { scheme ->
                            val active = url.trim().lowercase().startsWith(scheme)
                            val bg by animateColorAsState(
                                targetValue = if (active) TG_BLUE else Color.White.copy(alpha = 0.06f),
                                animationSpec = tween(180),
                                label = "tgSchemeBg",
                            )
                            Surface(
                                onClick = {
                                    url = applySchemeToUrl(url, scheme)
                                    clearResolutionState()
                                },
                                shape = CircleShape,
                                color = bg,
                                border = BorderStroke(
                                    0.7.dp,
                                    if (active) TG_BLUE else TG_BORDER,
                                ),
                                modifier = Modifier.bouncyPress(),
                            ) {
                                Text(
                                    text = scheme.removeSuffix("://"),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (active) Color.White else Color.White.copy(alpha = 0.78f),
                                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp),
                                )
                            }
                        }
                    }

                    // Clean URL Input Field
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
                                text = "Paste .m3u8, Vidara, FileMoon, LuluStream, Streamtape, or GoFile URL",
                                color = TG_SUBTLE.copy(alpha = 0.8f),
                                fontSize = 12.5.sp,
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
                                        tint = TG_SUBTLE,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            } else {
                                Text(
                                    text = "Paste",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = TG_BLUE,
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
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = TG_SHEET_BG,
                            unfocusedContainerColor = TG_SHEET_BG,
                            focusedBorderColor = TG_BLUE.copy(alpha = 0.85f),
                            unfocusedBorderColor = TG_BORDER,
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            cursorColor = TG_BLUE,
                        ),
                    )

                    // Action Row: Primary Telegram Blue CTA + Circular Glass Secondary Actions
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
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (playEnabled) TG_BLUE else if (isResolving) TG_ELEVATED_BG else Color.White.copy(alpha = 0.08f),
                                )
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
                                        color = TG_BLUE,
                                    )
                                } else {
                                    Icon(
                                        imageVector = NextIcons.Play,
                                        contentDescription = null,
                                        tint = if (playEnabled) Color.White else TG_SUBTLE,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                                Spacer(modifier = Modifier.width(7.dp))
                                Text(
                                    text = when {
                                        isResolving -> "Resolving..."
                                        needsExtraction -> "Extract & Play"
                                        else -> "Play Stream"
                                    },
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = when {
                                        isResolving -> Color.White
                                        playEnabled -> Color.White
                                        else -> TG_SUBTLE
                                    },
                                )
                            }
                        }

                        if (descriptor.isPlayable && needsExtraction && !isResolving) {
                            TelegramActionCircle(
                                onClick = { startResolve(url, autoPlayOnSuccess = false) },
                                borderColor = TG_BLUE.copy(alpha = 0.42f),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.TravelExplore,
                                    contentDescription = "Inspect sources & quality",
                                    tint = TG_BLUE,
                                    modifier = Modifier.size(19.dp),
                                )
                            }
                        }

                        if (descriptor.isPlayable) {
                            TelegramActionCircle(
                                onClick = {
                                    copyTextToClipboard(context, normalizeStreamInput(url))
                                    Toast.makeText(context, "Stream URL copied", Toast.LENGTH_SHORT).show()
                                },
                            ) {
                                Icon(
                                    imageVector = NextIcons.Copy,
                                    contentDescription = "Copy URL",
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp),
                                )
                            }

                            TelegramActionCircle(
                                onClick = { shareStreamUrl(context, normalizeStreamInput(url)) },
                            ) {
                                Icon(
                                    imageVector = NextIcons.Share,
                                    contentDescription = "Share URL",
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = TG_DIVIDER)

                    // Compact Security Shield footer row inside the inset card
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(RoundedCornerShape(7.dp))
                                .background(TG_SAFE_GREEN.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Shield,
                                contentDescription = null,
                                tint = TG_SAFE_GREEN,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                        Text(
                            text = "Stream Shield · Zero telemetry · TLS & 64-byte video verify · Direct API",
                            fontSize = 11.sp,
                            color = TG_SAFE_GREEN.copy(alpha = 0.90f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            // Live Resolving / Error Status Banner
            AnimatedVisibility(visible = !statusMessage.isNullOrBlank()) {
                val msg = statusMessage.orEmpty()
                val isSecurityBlock = msg.startsWith("Blocked", ignoreCase = true)
                TelegramInsetCard(
                    borderColor = when {
                        isResolving -> TG_BLUE.copy(alpha = 0.35f)
                        isSecurityBlock -> TG_ERROR_RED.copy(alpha = 0.45f)
                        else -> Color(0xFFFF9800).copy(alpha = 0.35f)
                    },
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        when {
                            isResolving -> LottieTelegramBolt(size = 24.dp, isPlaying = true, tint = TG_BLUE)
                            isSecurityBlock -> Icon(
                                imageVector = Icons.Rounded.Shield,
                                contentDescription = null,
                                tint = TG_ERROR_RED,
                                modifier = Modifier.size(22.dp),
                            )
                            else -> LottieTelegramWarning(size = 24.dp, isPlaying = true)
                        }
                        Text(
                            text = msg,
                            fontSize = 12.sp,
                            color = if (isSecurityBlock) Color(0xFFFCA5A5) else Color.White.copy(alpha = 0.88f),
                            modifier = Modifier.weight(1f),
                        )
                        if (descriptor.isPlayable && !isResolving && !isSecurityBlock) {
                            Surface(
                                onClick = { startResolve(url, autoPlayOnSuccess = false) },
                                shape = CircleShape,
                                color = TG_BLUE.copy(alpha = 0.20f),
                            ) {
                                Text(
                                    text = "Retry",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = TG_BLUE,
                                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp),
                                )
                            }
                        }
                    }
                }
            }

            // Resolved Sources Inset Card
            val resolved = resolvedResult
            if (resolved != null && resolved.sources.isNotEmpty()) {
                TelegramSectionLabel("Ready to Play")
                TelegramInsetCard(borderColor = TG_BLUE.copy(alpha = 0.35f)) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            LottieTelegramCheck(size = 22.dp, isPlaying = true)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = resolved.title ?: "${resolved.hostDisplayName} Ready",
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                val subInfo = if (resolved.subtitles.isNotEmpty()) {
                                    " · ${resolved.subtitles.size} subtitle${if (resolved.subtitles.size > 1) "s" else ""}"
                                } else {
                                    ""
                                }
                                Text(
                                    text = "${resolved.sources.size} source${if (resolved.sources.size > 1) "s" else ""}$subInfo",
                                    fontSize = 11.sp,
                                    color = TG_BLUE,
                                )
                            }
                        }

                        resolved.sources.forEachIndexed { idx, src ->
                            HorizontalDivider(
                                color = TG_DIVIDER,
                                modifier = Modifier.padding(horizontal = 14.dp),
                            )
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
                                    .padding(horizontal = 14.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = TG_BLUE.copy(alpha = 0.16f),
                                ) {
                                    Text(
                                        text = src.qualityLabel,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = TG_BLUE,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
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
                                                tint = TG_SAFE_GREEN,
                                                modifier = Modifier.size(13.dp),
                                            )
                                        }
                                    }
                                    Text(
                                        text = src.url,
                                        fontSize = 10.5.sp,
                                        color = TG_SUBTLE,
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
                                        tint = TG_SUBTLE,
                                        modifier = Modifier.size(15.dp),
                                    )
                                }
                                Surface(
                                    shape = CircleShape,
                                    color = TG_BLUE,
                                ) {
                                    Icon(
                                        imageVector = NextIcons.Play,
                                        contentDescription = "Play source ${idx + 1}",
                                        tint = Color.White,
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

            // Segmented Tab Bar (TelegramDownloadsSheet style): Recent | Hosters
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(TG_CARD_BG)
                    .border(1.dp, TG_BORDER, RoundedCornerShape(14.dp))
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                TelegramTabPill(
                    title = "Recent",
                    count = recentUrls.size,
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    modifier = Modifier.weight(1f),
                )
                TelegramTabPill(
                    title = "Hosters",
                    count = SUPPORTED_HOSTERS.size,
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    modifier = Modifier.weight(1f),
                )
            }

            AnimatedContent(
                targetState = selectedTab,
                transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
                label = "tgNetworkTabContent",
            ) { tab ->
                if (tab == 0) {
                    if (recentUrls.isEmpty()) {
                        TelegramInsetCard {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 18.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Icon(
                                    imageVector = NextIcons.History,
                                    contentDescription = null,
                                    tint = TG_SUBTLE,
                                    modifier = Modifier.size(20.dp),
                                )
                                Text(
                                    text = "No recent network streams yet. Paste any URL above to start.",
                                    fontSize = 12.sp,
                                    color = TG_SUBTLE,
                                )
                            }
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                TelegramSectionLabel("History")
                                Text(
                                    text = "Clear all",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = TG_BLUE,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable {
                                            NetworkStreamHistoryStore.clear(context)
                                            recentUrls = emptyList()
                                        }
                                        .padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }

                            TelegramInsetCard {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    recentUrls.forEachIndexed { index, historyItem ->
                                        if (index > 0) {
                                            HorizontalDivider(
                                                color = TG_DIVIDER,
                                                modifier = Modifier.padding(horizontal = 14.dp),
                                            )
                                        }
                                        val info = remember(historyItem) { detectNetworkStreamInfo(historyItem) }
                                        val label = remember(historyItem) { extractStreamLabel(historyItem) }
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable {
                                                    url = historyItem
                                                    clearResolutionState()
                                                }
                                                .padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(9.dp))
                                                    .background(TG_BLUE.copy(alpha = 0.14f))
                                                    .padding(horizontal = 8.dp, vertical = 5.dp),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Text(
                                                    text = info.badge,
                                                    fontSize = 9.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = TG_BLUE,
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
                                                    color = TG_SUBTLE,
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
                                                    tint = TG_BLUE,
                                                    modifier = Modifier.size(19.dp),
                                                )
                                            }
                                            IconButton(
                                                onClick = {
                                                    recentUrls = NetworkStreamHistoryStore.remove(context, historyItem)
                                                },
                                                modifier = Modifier.size(30.dp),
                                            ) {
                                                Icon(
                                                    imageVector = NextIcons.Close,
                                                    contentDescription = "Remove from history",
                                                    tint = TG_SUBTLE,
                                                    modifier = Modifier.size(15.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    TelegramInsetCard {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(horizontal = 2.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoAwesome,
                                    contentDescription = null,
                                    tint = TG_BLUE,
                                    modifier = Modifier.size(14.dp),
                                )
                                Text(
                                    text = "Direct HTTP extractors · Tap any host to prefill",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = TG_SUBTLE,
                                )
                            }

                            SUPPORTED_HOSTERS.chunked(2).forEach { pair ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    pair.forEach { preset ->
                                        val matched = descriptor.hostKind == preset.kind
                                        Surface(
                                            onClick = {
                                                url = preset.samplePrefix
                                                clearResolutionState()
                                            },
                                            shape = RoundedCornerShape(11.dp),
                                            color = if (matched) TG_BLUE.copy(alpha = 0.20f) else TG_SHEET_BG,
                                            border = BorderStroke(
                                                0.8.dp,
                                                if (matched) TG_BLUE else TG_BORDER,
                                            ),
                                            modifier = Modifier
                                                .weight(1f)
                                                .bouncyPress(),
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 10.dp, vertical = 9.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                            ) {
                                                Text(
                                                    text = preset.label,
                                                    fontSize = 12.sp,
                                                    fontWeight = if (matched) FontWeight.Bold else FontWeight.Medium,
                                                    color = if (matched) Color.White else Color.White.copy(alpha = 0.86f),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                Icon(
                                                    imageVector = Icons.Rounded.ChevronRight,
                                                    contentDescription = null,
                                                    tint = if (matched) TG_BLUE else TG_SUBTLE.copy(alpha = 0.6f),
                                                    modifier = Modifier.size(15.dp),
                                                )
                                            }
                                        }
                                    }
                                    if (pair.size == 1) {
                                        Spacer(modifier = Modifier.weight(1f))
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

@Composable
private fun TelegramSectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.Bold,
        color = TG_BLUE,
        fontSize = 12.5.sp,
        modifier = Modifier.padding(horizontal = 4.dp),
    )
}

@Composable
private fun TelegramInsetCard(
    borderColor: Color = TG_BORDER,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(TG_CARD_BG)
            .border(1.dp, borderColor, RoundedCornerShape(16.dp)),
    ) {
        content()
    }
}

@Composable
private fun TelegramActionCircle(
    onClick: () -> Unit,
    borderColor: Color = TG_BORDER,
    content: @Composable () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = TG_SHEET_BG,
        border = BorderStroke(0.8.dp, borderColor),
        modifier = Modifier
            .size(46.dp)
            .bouncyPress(),
    ) {
        Box(contentAlignment = Alignment.Center) {
            content()
        }
    }
}

@Composable
private fun TelegramTabPill(
    title: String,
    count: Int,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bg by animateColorAsState(
        targetValue = if (selected) TG_BLUE else Color.Transparent,
        animationSpec = tween(200),
        label = "tgTabPillBg",
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) Color.White else TG_SUBTLE,
        animationSpec = tween(200),
        label = "tgTabPillContent",
    )
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = bg,
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                fontSize = 12.5.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = contentColor,
            )
            if (count > 0) {
                Spacer(modifier = Modifier.width(6.dp))
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(
                            if (selected) Color.White.copy(alpha = 0.24f) else Color.White.copy(alpha = 0.10f),
                        )
                        .padding(horizontal = 6.dp, vertical = 1.dp),
                ) {
                    Text(
                        text = count.toString(),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = contentColor,
                    )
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
            description = "Direct · HLS · Vidara · FileMoon · LuluStream · GoFile",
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
        StreamHostKind.VIDARA -> hostKind.badge to "Vidara Stream API Extractor"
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
        lastSeg != null && host != null -> "$lastSeg · $host"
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
