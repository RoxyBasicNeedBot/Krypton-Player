package dev.roxy.kryptonplayer.core.ui.components

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.net.Uri
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.roxy.kryptonplayer.core.data.network.extractor.ResolvedStreamSource
import dev.roxy.kryptonplayer.core.data.network.extractor.StreamHostDetector
import dev.roxy.kryptonplayer.core.data.network.extractor.StreamSecurityGuard
import dev.roxy.kryptonplayer.core.ui.theme.JioHotstarFontFamily
import java.io.ByteArrayInputStream
import java.util.Locale

enum class SniffedMediaKind(val badge: String, val priority: Int) {
    HLS("HLS", 4),
    DASH("DASH", 3),
    VIDEO("VIDEO", 2),
    SUBTITLE("SUB", 1),
}

data class SniffedMediaItem(
    val url: String,
    val pageUrl: String,
    val pageTitle: String,
    val kind: SniffedMediaKind,
    val headers: Map<String, String>,
    val detectedAtMs: Long = System.currentTimeMillis(),
) {
    fun toResolvedSource(): ResolvedStreamSource = ResolvedStreamSource(
        url = url,
        label = pageTitle.ifBlank { StreamHostDetector.extractHost(url).ifBlank { "Captured Stream" } },
        qualityLabel = kind.badge,
        isHls = kind == SniffedMediaKind.HLS,
        isDash = kind == SniffedMediaKind.DASH,
        headers = headers,
        isMediaVerified = false,
    )
}

private val SNIFFER_BG = Color(0xFF0E100D)
private val SNIFFER_BAR = Color(0xFF171A16)
private val SNIFFER_CARD = Color(0xFF1E221C)
private val SNIFFER_ACCENT = Color(0xFFC4D1BC)
private val SNIFFER_ACCENT_INK = Color(0xFF111410)
private val SNIFFER_MUTED = Color(0xFF989D94)
private val SNIFFER_BORDER = Color.White.copy(alpha = 0.12f)

private fun classifySniffedUrl(rawUrl: String): SniffedMediaKind? {
    val lower = rawUrl.lowercase(Locale.US)
    if (!lower.startsWith("http://") && !lower.startsWith("https://")) return null
    val path = lower.substringBefore('?').substringBefore('#')
    if (
        path.endsWith(".jpg") || path.endsWith(".jpeg") || path.endsWith(".png") ||
        path.endsWith(".webp") || path.endsWith(".gif") || path.endsWith(".svg") ||
        path.endsWith(".css") || path.endsWith(".js") || path.endsWith(".woff2") ||
        path.endsWith(".woff") || path.endsWith(".ico") || path.endsWith(".json")
    ) {
        return null
    }
    return when {
        path.endsWith(".m3u8") || ".m3u8?" in lower || "format=m3u8" in lower -> SniffedMediaKind.HLS
        path.endsWith(".mpd") || ".mpd?" in lower || "format=mpd" in lower -> SniffedMediaKind.DASH
        path.endsWith(".srt") || path.endsWith(".vtt") || path.endsWith(".ass") || path.endsWith(".ssa") -> SniffedMediaKind.SUBTITLE
        path.endsWith(".mp4") || path.endsWith(".mkv") || path.endsWith(".webm") ||
            path.endsWith(".mov") || path.endsWith(".m4v") || path.endsWith(".flv") ||
            "/get_video" in path || "/videoplayback" in path -> SniffedMediaKind.VIDEO
        else -> null
    }
}

private fun canonicalSniffKey(rawUrl: String): String =
    rawUrl.trim().substringBefore('#').trimEnd('/')

private fun captureRequestHeaders(
    requestUrl: String,
    pageUrl: String,
    requestHeaders: Map<String, String>?,
    customUserAgent: String,
): Map<String, String> = buildMap {
    val safeHeaders = requestHeaders.orEmpty()
    safeHeaders.entries.firstOrNull { it.key.equals("Referer", ignoreCase = true) }?.value
        ?.replace("\r", "")?.replace("\n", "")?.trim()
        ?.takeIf { it.startsWith("http://", true) || it.startsWith("https://", true) }
        ?.let { put("Referer", it) }
        ?: run {
            if (pageUrl.startsWith("http://", true) || pageUrl.startsWith("https://", true)) {
                put("Referer", pageUrl)
            }
        }

    safeHeaders.entries.firstOrNull { it.key.equals("Origin", ignoreCase = true) }?.value
        ?.replace("\r", "")?.replace("\n", "")?.trim()
        ?.takeIf { it.startsWith("http://", true) || it.startsWith("https://", true) }
        ?.let { put("Origin", it) }
        ?: run {
            val origin = StreamHostDetector.extractOrigin(pageUrl)
            if (origin.isNotBlank()) put("Origin", origin)
        }

    val ua = safeHeaders.entries.firstOrNull { it.key.equals("User-Agent", ignoreCase = true) }?.value
        ?: customUserAgent
    ua.replace("\r", "").replace("\n", "").trim().takeIf { it.isNotEmpty() }?.let {
        put("User-Agent", it)
    }

    val cookieHeader = runCatching { CookieManager.getInstance().getCookie(requestUrl) }.getOrNull()
        ?: runCatching { CookieManager.getInstance().getCookie(pageUrl) }.getOrNull()
    cookieHeader?.replace("\r", "")?.replace("\n", "")?.trim()?.takeIf { it.isNotEmpty() }?.let {
        put("Cookie", it)
    }
}

/**
 * 1DM-style visible in-app WebView media sniffer.
 *
 * Lets the user browse a webpage normally (including manual sign-in or user-completed challenges)
 * while intercepting ad/tracker/malware URLs via [StreamSecurityGuard] and capturing live HLS,
 * DASH, MP4/MKV, and subtitle requests together with their exact `Referer`, `Origin`, `User-Agent`,
 * and `Cookie` headers for one-tap Play or Download.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebViewMediaSnifferDialog(
    initialUrl: String,
    customUserAgent: String = "",
    onDismiss: () -> Unit,
    onPlayCaptured: (item: SniffedMediaItem, subtitleUrls: List<String>) -> Unit,
    onDownloadCaptured: (item: SniffedMediaItem) -> Unit,
) {
    val startUrl = remember(initialUrl) {
        val norm = StreamHostDetector.normalizeUrl(initialUrl)
        if (norm.startsWith("http://", true) || norm.startsWith("https://", true)) norm else "https://example.com"
    }

    var addressInput by remember(startUrl) { mutableStateOf(startUrl) }
    var activePageUrl by remember(startUrl) { mutableStateOf(startUrl) }
    var activePageTitle by remember { mutableStateOf("") }
    var loadProgress by remember { mutableIntStateOf(0) }
    var canGoBack by remember { mutableStateOf(false) }
    var canGoForward by remember { mutableStateOf(false) }
    var blockedCount by remember { mutableIntStateOf(0) }
    var showCaptureDrawer by remember { mutableStateOf(false) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    val capturedItems = remember { mutableStateListOf<SniffedMediaItem>() }
    val seenKeys = remember { LinkedHashSet<String>() }

    fun recordCandidate(
        candidateUrl: String,
        reqHeaders: Map<String, String>?,
        pageUrlSnapshot: String,
        titleSnapshot: String,
    ) {
        val kind = classifySniffedUrl(candidateUrl) ?: return
        val threat = StreamSecurityGuard.inspectRequestUrl(candidateUrl, blockPrivateNetwork = false)
        if (threat.isBlocked) return
        val key = canonicalSniffKey(candidateUrl)
        if (!seenKeys.add(key)) return
        val headers = captureRequestHeaders(
            requestUrl = candidateUrl,
            pageUrl = pageUrlSnapshot,
            requestHeaders = reqHeaders,
            customUserAgent = customUserAgent,
        )
        capturedItems.add(
            0,
            SniffedMediaItem(
                url = candidateUrl,
                pageUrl = pageUrlSnapshot,
                pageTitle = titleSnapshot,
                kind = kind,
                headers = headers,
            ),
        )
        capturedItems.sortWith(
            compareByDescending<SniffedMediaItem> { it.kind.priority }
                .thenByDescending { it.detectedAtMs },
        )
    }

    fun navigateTo(raw: String) {
        val norm = StreamHostDetector.normalizeUrl(raw)
        if (!norm.startsWith("http://", true) && !norm.startsWith("https://", true)) return
        val threat = StreamSecurityGuard.inspectRequestUrl(norm, blockPrivateNetwork = false)
        if (threat.isBlocked) {
            blockedCount += 1
            return
        }
        addressInput = norm
        webViewRef?.loadUrl(norm)
    }

    val videoCount = capturedItems.count { it.kind != SniffedMediaKind.SUBTITLE }
    val subtitleUrls = capturedItems.filter { it.kind == SniffedMediaKind.SUBTITLE }.map { it.url }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = false,
        ),
    ) {
        BackHandler {
            val wv = webViewRef
            when {
                showCaptureDrawer -> showCaptureDrawer = false
                wv != null && wv.canGoBack() -> wv.goBack()
                else -> onDismiss()
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(SNIFFER_BG)
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Top Mini-Browser Toolbar
                Surface(color = SNIFFER_BAR, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 6.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            IconButton(
                                onClick = { webViewRef?.goBack() },
                                enabled = canGoBack,
                                modifier = Modifier.size(36.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = "Back",
                                    tint = if (canGoBack) Color.White else Color.White.copy(alpha = 0.28f),
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            IconButton(
                                onClick = { webViewRef?.goForward() },
                                enabled = canGoForward,
                                modifier = Modifier.size(36.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                    contentDescription = "Forward",
                                    tint = if (canGoForward) Color.White else Color.White.copy(alpha = 0.28f),
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color(0xFF0E100D))
                                    .border(0.6.dp, SNIFFER_BORDER, RoundedCornerShape(12.dp))
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                            ) {
                                BasicTextField(
                                    value = addressInput,
                                    onValueChange = { addressInput = it },
                                    singleLine = true,
                                    textStyle = TextStyle(
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.5.sp,
                                        color = Color.White,
                                    ),
                                    cursorBrush = SolidColor(SNIFFER_ACCENT),
                                    keyboardOptions = KeyboardOptions(
                                        keyboardType = KeyboardType.Uri,
                                        imeAction = ImeAction.Go,
                                    ),
                                    keyboardActions = KeyboardActions(
                                        onGo = { navigateTo(addressInput) },
                                    ),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            IconButton(
                                onClick = { webViewRef?.reload() },
                                modifier = Modifier.size(36.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = "Reload",
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            IconButton(
                                onClick = onDismiss,
                                modifier = Modifier.size(36.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Close browser sniffer",
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }

                        // Thin shield info strip
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Security,
                                    contentDescription = null,
                                    tint = SNIFFER_ACCENT,
                                    modifier = Modifier.size(13.dp),
                                )
                                Text(
                                    text = "Shield blocked $blockedCount ads/trackers · Tap play inside page to capture",
                                    fontFamily = JioHotstarFontFamily,
                                    fontSize = 10.5.sp,
                                    color = SNIFFER_MUTED,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        if (loadProgress in 1..99) {
                            LinearProgressIndicator(
                                progress = { loadProgress / 100f },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(2.dp),
                                color = SNIFFER_ACCENT,
                                trackColor = Color.Transparent,
                            )
                        }
                    }
                }

                // Live User-Driven WebView
                AndroidView(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT,
                            )
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.mediaPlaybackRequiresUserGesture = true
                            settings.javaScriptCanOpenWindowsAutomatically = false
                            settings.setSupportMultipleWindows(false)
                            settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                            settings.useWideViewPort = true
                            settings.loadWithOverviewMode = true
                            settings.builtInZoomControls = true
                            settings.displayZoomControls = false
                            if (customUserAgent.isNotBlank()) {
                                settings.userAgentString = customUserAgent
                            }
                            runCatching {
                                CookieManager.getInstance().setAcceptCookie(true)
                                CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                            }
                            webChromeClient = object : WebChromeClient() {
                                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                    loadProgress = newProgress
                                }

                                override fun onReceivedTitle(view: WebView?, title: String?) {
                                    if (!title.isNullOrBlank()) activePageTitle = title
                                }
                            }
                            webViewClient = object : WebViewClient() {
                                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                    if (!url.isNullOrBlank()) {
                                        activePageUrl = url
                                        addressInput = url
                                    }
                                    canGoBack = view?.canGoBack() == true
                                    canGoForward = view?.canGoForward() == true
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    if (!url.isNullOrBlank()) {
                                        activePageUrl = url
                                        addressInput = url
                                    }
                                    activePageTitle = view?.title.orEmpty()
                                    canGoBack = view?.canGoBack() == true
                                    canGoForward = view?.canGoForward() == true
                                }

                                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                                    val target = request?.url?.toString().orEmpty()
                                    val scheme = Uri.parse(target).scheme?.lowercase(Locale.US).orEmpty()
                                    if (scheme != "http" && scheme != "https") {
                                        blockedCount += 1
                                        return true
                                    }
                                    val threat = StreamSecurityGuard.inspectRequestUrl(target, blockPrivateNetwork = false)
                                    if (threat.isBlocked) {
                                        blockedCount += 1
                                        return true
                                    }
                                    return false
                                }

                                override fun shouldInterceptRequest(
                                    view: WebView?,
                                    request: WebResourceRequest?,
                                ): WebResourceResponse? {
                                    val reqUrl = request?.url?.toString().orEmpty()
                                    if (reqUrl.isBlank()) return null
                                    val lower = reqUrl.lowercase(Locale.US)
                                    if (lower.startsWith("http://") || lower.startsWith("https://")) {
                                        val threat = StreamSecurityGuard.inspectRequestUrl(reqUrl, blockPrivateNetwork = false)
                                        if (threat.isBlocked) {
                                            view?.post { blockedCount += 1 }
                                            return WebResourceResponse(
                                                "text/plain",
                                                "utf-8",
                                                ByteArrayInputStream(ByteArray(0)),
                                            )
                                        }
                                        if (classifySniffedUrl(reqUrl) != null) {
                                            val pageSnap = activePageUrl
                                            val titleSnap = activePageTitle
                                            val headersSnap = request?.requestHeaders
                                            view?.post {
                                                recordCandidate(reqUrl, headersSnap, pageSnap, titleSnap)
                                            }
                                        }
                                    }
                                    return super.shouldInterceptRequest(view, request)
                                }

                                override fun onLoadResource(view: WebView?, url: String?) {
                                    if (!url.isNullOrBlank() && classifySniffedUrl(url) != null) {
                                        val pageSnap = activePageUrl
                                        val titleSnap = activePageTitle
                                        view?.post {
                                            recordCandidate(url, null, pageSnap, titleSnap)
                                        }
                                    }
                                    super.onLoadResource(view, url)
                                }
                            }
                            webViewRef = this
                            loadUrl(startUrl)
                        }
                    },
                )
            }

            // Floating 1DM-style Capture Pill
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 16.dp, vertical = 14.dp)
                    .clip(CircleShape)
                    .background(if (videoCount > 0) SNIFFER_ACCENT else Color(0xE6222620))
                    .border(
                        width = 0.8.dp,
                        color = if (videoCount > 0) SNIFFER_ACCENT else SNIFFER_BORDER,
                        shape = CircleShape,
                    )
                    .clickable { showCaptureDrawer = !showCaptureDrawer }
                    .padding(horizontal = 18.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Radar,
                    contentDescription = null,
                    tint = if (videoCount > 0) SNIFFER_ACCENT_INK else Color.White,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = if (capturedItems.isEmpty()) {
                        "Listening for streams…"
                    } else {
                        "${capturedItems.size} captured · Tap to Play / Download"
                    },
                    fontFamily = JioHotstarFontFamily,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (videoCount > 0) SNIFFER_ACCENT_INK else Color.White,
                )
            }

            // Captured Streams Drawer
            AnimatedVisibility(
                visible = showCaptureDrawer,
                enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
                exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
                modifier = Modifier.align(Alignment.BottomCenter),
            ) {
                Surface(
                    shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                    color = SNIFFER_CARD,
                    border = BorderStroke(0.7.dp, SNIFFER_BORDER),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 380.dp),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "Captured Media (${capturedItems.size})",
                                fontFamily = JioHotstarFontFamily,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (capturedItems.isNotEmpty()) {
                                    IconButton(
                                        onClick = {
                                            capturedItems.clear()
                                            seenKeys.clear()
                                        },
                                        modifier = Modifier.size(34.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.DeleteOutline,
                                            contentDescription = "Clear captured",
                                            tint = SNIFFER_MUTED,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = { showCaptureDrawer = false },
                                    modifier = Modifier.size(34.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Close drawer",
                                        tint = Color.White,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                        HorizontalDivider(thickness = 0.6.dp, color = SNIFFER_BORDER)

                        if (capturedItems.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 30.dp, horizontal = 24.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "No streams detected yet.\nBrowse to the video and tap play in the page.",
                                    fontFamily = JioHotstarFontFamily,
                                    fontSize = 12.5.sp,
                                    color = SNIFFER_MUTED,
                                )
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier.fillMaxWidth(),
                                contentPadding = PaddingValues(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                items(capturedItems, key = { it.url }) { item ->
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = Color(0xFF141712),
                                        border = BorderStroke(0.5.dp, SNIFFER_BORDER),
                                        modifier = Modifier.fillMaxWidth(),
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
                                                    .clip(RoundedCornerShape(7.dp))
                                                    .background(SNIFFER_ACCENT.copy(alpha = 0.18f))
                                                    .padding(horizontal = 7.dp, vertical = 4.dp),
                                            ) {
                                                Text(
                                                    text = item.kind.badge,
                                                    fontFamily = JioHotstarFontFamily,
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = SNIFFER_ACCENT,
                                                )
                                            }
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = StreamHostDetector.extractHost(item.url).ifBlank { "Stream" },
                                                    fontFamily = JioHotstarFontFamily,
                                                    fontSize = 12.5.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = Color.White,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                Text(
                                                    text = item.url,
                                                    fontFamily = FontFamily.Monospace,
                                                    fontSize = 10.sp,
                                                    color = SNIFFER_MUTED,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                            if (item.kind != SniffedMediaKind.SUBTITLE) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(34.dp)
                                                        .clip(CircleShape)
                                                        .background(SNIFFER_ACCENT)
                                                        .clickable {
                                                            onPlayCaptured(item, subtitleUrls)
                                                        },
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.PlayArrow,
                                                        contentDescription = "Play captured stream",
                                                        tint = SNIFFER_ACCENT_INK,
                                                        modifier = Modifier.size(18.dp),
                                                    )
                                                }
                                                Box(
                                                    modifier = Modifier
                                                        .size(34.dp)
                                                        .clip(CircleShape)
                                                        .background(Color.White.copy(alpha = 0.10f))
                                                        .clickable {
                                                            onDownloadCaptured(item)
                                                        },
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Download,
                                                        contentDescription = "Download captured stream",
                                                        tint = Color.White,
                                                        modifier = Modifier.size(16.dp),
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
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching {
                webViewRef?.stopLoading()
                webViewRef?.loadUrl("about:blank")
                webViewRef?.removeAllViews()
                webViewRef?.destroy()
            }
            webViewRef = null
        }
    }
}
