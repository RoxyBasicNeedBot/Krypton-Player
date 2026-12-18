package dev.roxy.kryptonplayer.core.ui.components

import android.annotation.SuppressLint
import android.os.Build
import android.os.Message
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.JavascriptInterface
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.annotation.Keep
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import dev.roxy.kryptonplayer.core.data.network.extractor.BlockedThreatCategory
import dev.roxy.kryptonplayer.core.data.network.extractor.NetworkStreamHostResolver
import dev.roxy.kryptonplayer.core.data.network.extractor.ResolvedStreamSource
import dev.roxy.kryptonplayer.core.data.network.extractor.StreamHostDetector
import dev.roxy.kryptonplayer.core.data.network.extractor.StreamSecurityGuard
import dev.roxy.kryptonplayer.core.ui.designsystem.NextIcons
import kotlinx.coroutines.delay
import java.io.ByteArrayInputStream

/**
 * Sandboxed WebView stream interceptor used as fallback when hosters (LuluStream, Streamtape,
 * DoodStream, StreamWish, FileMoon, etc.) require live JavaScript execution or Cloudflare challenge.
 *
 * Security hardening:
 * - Blocks all adware/popups, analytics/telemetry beacons, crypto-miners, and `.apk`/`.exe` traps
 * - Blocks `intent://`, `market://`, `file://`, `javascript:` redirects & private LAN SSRF hops
 * - Disables file/content access, geolocation, camera/mic permissions, popup windows, and JS spam alerts
 * - Intercepts & cancels all browser file downloads cleanly
 * - Wipes session cookies, cache, WebStorage, and history when closed
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun StreamWebSnifferPanel(
    targetUrl: String,
    interactiveMode: Boolean,
    onToggleInteractive: (Boolean) -> Unit,
    onTitleDetected: (String) -> Unit,
    onStreamCaptured: (List<ResolvedStreamSource>) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val currentOnCaptured by rememberUpdatedState(onStreamCaptured)
    val currentOnTitle by rememberUpdatedState(onTitleDetected)

    val allowPrivate = remember(targetUrl) { !StreamSecurityGuard.isPublicOriginUrl(targetUrl) }
    val capturedSources = remember(targetUrl) { linkedMapOf<String, ResolvedStreamSource>() }
    var capturedCount by remember(targetUrl) { mutableIntStateOf(0) }
    var blockedThreatsCount by remember(targetUrl) { mutableIntStateOf(0) }
    var currentPageTitle by remember(targetUrl) { mutableStateOf("") }
    var elapsedSeconds by remember(targetUrl) { mutableIntStateOf(0) }
    var emittedOnce by remember(targetUrl) { mutableStateOf(false) }

    val webViewRef = remember { mutableStateOf<WebView?>(null) }

    LaunchedEffect(targetUrl) {
        while (true) {
            delay(1000L)
            elapsedSeconds++
            if (!emittedOnce) {
                webViewRef.value?.post {
                    webViewRef.value?.evaluateJavascript(DOM_PROBE_AND_PLAY_JS, null)
                }
            }
        }
    }

    fun recordBlockedThreat() {
        webViewRef.value?.post {
            blockedThreatsCount++
        } ?: run {
            blockedThreatsCount++
        }
    }

    fun recordCandidate(
        rawUrl: String,
        reqHeaders: Map<String, String> = emptyMap(),
        fromDom: Boolean = false,
    ) {
        val url = rawUrl.trim()
        if (!isPlayableSniffedMedia(url, allowPrivate)) return
        val lower = url.lowercase()
        val pageUrl = webViewRef.value?.url?.takeIf { it.startsWith("http") } ?: targetUrl
        val cookieStr = runCatching {
            listOfNotNull(
                CookieManager.getInstance().getCookie(url),
                CookieManager.getInstance().getCookie(pageUrl),
            ).filter { it.isNotBlank() }.joinToString("; ")
        }.getOrNull().orEmpty()

        val referer = reqHeaders["Referer"] ?: reqHeaders["referer"] ?: pageUrl
        val origin = StreamHostDetector.extractOrigin(referer)
        val mergedHeaders = buildMap {
            put("User-Agent", NetworkStreamHostResolver.CHROME_UA)
            if (referer.isNotBlank()) put("Referer", referer)
            if (origin.isNotBlank()) put("Origin", origin)
            if (cookieStr.isNotBlank()) put("Cookie", cookieStr)
        }

        val isHls = ".m3u8" in lower || "master.txt" in lower || "/hls" in lower
        val isDash = ".mpd" in lower
        val hostTag = StreamHostDetector.detectHostKind(targetUrl).displayName
        val quality = when {
            "2160" in lower || "4k" in lower -> "4K"
            "1080" in lower -> "1080p"
            "720" in lower -> "720p"
            "480" in lower -> "480p"
            isHls -> "Master HLS"
            isDash -> "DASH"
            fromDom -> "DOM Video"
            else -> "Live Stream"
        }

        val source = ResolvedStreamSource(
            url = url,
            label = "$hostTag • $quality (${if (isHls) "HLS" else "MP4"})",
            qualityLabel = quality,
            isHls = isHls,
            isDash = isDash,
            headers = mergedHeaders,
        )

        synchronized(capturedSources) {
            val isNew = url !in capturedSources
            capturedSources[url] = source
            if (isNew) {
                capturedCount = capturedSources.size
            }
            if (!emittedOnce) {
                emittedOnce = true
                val sorted = capturedSources.values.sortedByDescending { it.isHls }
                webViewRef.value?.post {
                    currentOnCaptured(sorted)
                }
            }
        }
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MochiTokens.ElevatedSurface,
        border = BorderStroke(0.8.dp, Color(0xFF38BDF8).copy(alpha = 0.40f)),
        modifier = modifier.fillMaxWidth(),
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
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = Color(0xFF38BDF8),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (capturedCount > 0) {
                            "Captured $capturedCount stream${if (capturedCount > 1) "s" else ""}"
                        } else {
                            "Sandboxed Sniffer (${elapsedSeconds}s)"
                        },
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                    )
                    Text(
                        text = currentPageTitle.ifBlank {
                            "Running isolated embed player & watching for .m3u8 / .mp4"
                        },
                        fontSize = 11.sp,
                        color = MochiTokens.SubtleText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Surface(
                    onClick = { onToggleInteractive(!interactiveMode) },
                    shape = CircleShape,
                    color = Color.White.copy(alpha = 0.12f),
                ) {
                    Text(
                        text = if (interactiveMode) "Minimize" else "Show Page",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                }

                Surface(
                    onClick = onCancel,
                    shape = CircleShape,
                    color = Color.White.copy(alpha = 0.08f),
                ) {
                    Icon(
                        imageVector = NextIcons.Close,
                        contentDescription = "Cancel sniffer",
                        tint = MochiTokens.SubtleText,
                        modifier = Modifier
                            .padding(6.dp)
                            .size(14.dp),
                    )
                }
            }

            // Live Security Shield telemetry bar
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xFF10B981).copy(alpha = 0.10f))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Shield,
                    contentDescription = null,
                    tint = Color(0xFF34D399),
                    modifier = Modifier.size(13.dp),
                )
                Text(
                    text = if (blockedThreatsCount > 0) {
                        "Shield Active • Blocked $blockedThreatsCount tracker/ad/popup requests · APKs & telemetry disabled"
                    } else {
                        "Shield Active • Ads, telemetry, popups & APK downloads strictly blocked"
                    },
                    fontSize = 10.5.sp,
                    color = Color(0xFFA7F3D0),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            // Stealth 1dp when background sniffing, or 210dp interactive card if Cloudflare / Play tap needed
            Box(
                modifier = if (interactiveMode) {
                    Modifier
                        .fillMaxWidth()
                        .height(210.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.Black)
                } else {
                    Modifier
                        .size(1.dp)
                        .alpha(0.01f)
                },
            ) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            webViewRef.value = this
                            CookieManager.getInstance().setAcceptCookie(true)
                            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)

                            @Suppress("DEPRECATION")
                            settings.apply {
                                javaScriptEnabled = true
                                domStorageEnabled = true
                                mediaPlaybackRequiresUserGesture = false
                                userAgentString = NetworkStreamHostResolver.CHROME_UA
                                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                                setSupportMultipleWindows(false)
                                javaScriptCanOpenWindowsAutomatically = false
                                allowFileAccess = false
                                allowContentAccess = false
                                allowFileAccessFromFileURLs = false
                                allowUniversalAccessFromFileURLs = false
                                databaseEnabled = false
                                setGeolocationEnabled(false)
                                saveFormData = false
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                    safeBrowsingEnabled = true
                                }
                            }

                            setDownloadListener { dlUrl, _, contentDisposition, mimeType, _ ->
                                val isDangerous = StreamSecurityGuard.isDangerousPayloadResponse(mimeType, contentDisposition, dlUrl)
                                if (!isDangerous && isPlayableSniffedMedia(dlUrl, allowPrivate)) {
                                    recordCandidate(dlUrl)
                                } else {
                                    recordBlockedThreat()
                                }
                            }

                            addJavascriptInterface(
                                SnifferJsBridge { foundUrl ->
                                    recordCandidate(foundUrl, fromDom = true)
                                },
                                "KryptonSniffer",
                            )

                            webChromeClient = object : WebChromeClient() {
                                override fun onReceivedTitle(view: WebView?, title: String?) {
                                    val clean = title?.trim().orEmpty()
                                    if (clean.isNotBlank() && "Just a moment" !in clean) {
                                        currentPageTitle = clean
                                        currentOnTitle(clean)
                                    }
                                }

                                override fun onPermissionRequest(request: PermissionRequest?) {
                                    request?.deny()
                                }

                                override fun onGeolocationPermissionsShowPrompt(
                                    origin: String?,
                                    callback: GeolocationPermissions.Callback?,
                                ) {
                                    callback?.invoke(origin, false, false)
                                }

                                override fun onCreateWindow(
                                    view: WebView?,
                                    isDialog: Boolean,
                                    isUserGesture: Boolean,
                                    resultMsg: Message?,
                                ): Boolean = false

                                override fun onJsAlert(
                                    view: WebView?,
                                    url: String?,
                                    message: String?,
                                    result: JsResult?,
                                ): Boolean {
                                    result?.cancel()
                                    recordBlockedThreat()
                                    return true
                                }

                                override fun onJsConfirm(
                                    view: WebView?,
                                    url: String?,
                                    message: String?,
                                    result: JsResult?,
                                ): Boolean {
                                    result?.cancel()
                                    recordBlockedThreat()
                                    return true
                                }

                                override fun onJsPrompt(
                                    view: WebView?,
                                    url: String?,
                                    message: String?,
                                    defaultValue: String?,
                                    result: JsPromptResult?,
                                ): Boolean {
                                    result?.cancel()
                                    recordBlockedThreat()
                                    return true
                                }
                            }

                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    request: WebResourceRequest?,
                                ): Boolean {
                                    val nextUrl = request?.url?.toString().orEmpty()
                                    val threat = StreamSecurityGuard.inspectRequestUrl(
                                        rawUrl = nextUrl,
                                        blockPrivateNetwork = !allowPrivate,
                                    )
                                    if (threat.isBlocked) {
                                        recordBlockedThreat()
                                        return true
                                    }
                                    if (isPlayableSniffedMedia(nextUrl, allowPrivate)) {
                                        recordCandidate(nextUrl, request?.requestHeaders.orEmpty())
                                        return true
                                    }
                                    val nextHost = StreamHostDetector.extractHost(nextUrl)
                                    val origHost = StreamHostDetector.extractHost(targetUrl)
                                    val origRoot = origHost.split('.').takeLast(2).joinToString(".")
                                    if (request?.isForMainFrame == true && origRoot.isNotEmpty() && origRoot !in nextHost) {
                                        recordBlockedThreat()
                                        return true
                                    }
                                    return false
                                }

                                override fun shouldInterceptRequest(
                                    view: WebView?,
                                    request: WebResourceRequest?,
                                ): WebResourceResponse? {
                                    val reqUrl = request?.url?.toString().orEmpty()
                                    val threat = StreamSecurityGuard.inspectRequestUrl(
                                        rawUrl = reqUrl,
                                        blockPrivateNetwork = !allowPrivate,
                                    )
                                    if (threat.isBlocked) {
                                        recordBlockedThreat()
                                        return emptyBlockedResponse()
                                    }
                                    if (isPlayableSniffedMedia(reqUrl, allowPrivate)) {
                                        recordCandidate(reqUrl, request?.requestHeaders.orEmpty())
                                    }
                                    return super.shouldInterceptRequest(view, request)
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    super.onPageFinished(view, url)
                                    view?.evaluateJavascript(DOM_PROBE_AND_PLAY_JS, null)
                                }
                            }

                            if (!StreamSecurityGuard.inspectRequestUrl(targetUrl, blockPrivateNetwork = !allowPrivate).isBlocked) {
                                val headers = buildMap {
                                    val origin = StreamHostDetector.extractOrigin(targetUrl)
                                    if (origin.isNotBlank()) put("Referer", "$origin/")
                                }
                                loadUrl(targetUrl, headers)
                            }
                        }
                    },
                    update = { webView ->
                        if (webView.tag != targetUrl &&
                            !StreamSecurityGuard.inspectRequestUrl(targetUrl, blockPrivateNetwork = !allowPrivate).isBlocked
                        ) {
                            webView.tag = targetUrl
                            val origin = StreamHostDetector.extractOrigin(targetUrl)
                            val headers = if (origin.isNotBlank()) mapOf("Referer" to "$origin/") else emptyMap()
                            webView.loadUrl(targetUrl, headers)
                        }
                    },
                )
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef.value?.apply {
                stopLoading()
                removeJavascriptInterface("KryptonSniffer")
                clearHistory()
                clearFormData()
                clearCache(true)
                removeAllViews()
                destroy()
            }
            webViewRef.value = null
            runCatching {
                CookieManager.getInstance().removeSessionCookies(null)
                CookieManager.getInstance().removeAllCookies(null)
                CookieManager.getInstance().flush()
                WebStorage.getInstance().deleteAllData()
            }
        }
    }
}

private fun emptyBlockedResponse(): WebResourceResponse =
    WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))

private fun isPlayableSniffedMedia(rawUrl: String, allowPrivateNetwork: Boolean): Boolean {
    val lower = rawUrl.lowercase()
    val threat = StreamSecurityGuard.inspectRequestUrl(rawUrl, blockPrivateNetwork = !allowPrivateNetwork)
    if (threat.isBlocked || threat.category == BlockedThreatCategory.EXECUTABLE_MALWARE) {
        return false
    }

    val path = lower.substringBefore("?").substringBefore("#")
    if (path.endsWith(".jpg") || path.endsWith(".jpeg") || path.endsWith(".png") ||
        path.endsWith(".webp") || path.endsWith(".gif") || path.endsWith(".css") ||
        path.endsWith(".js") || path.endsWith(".woff2") || path.endsWith(".svg") ||
        path.endsWith(".ts") || path.endsWith(".m4s")
    ) {
        return false
    }

    if (".m3u8" in path || ".mpd" in path || ".mp4" in path || ".mkv" in path || ".webm" in path) {
        return "thumb" !in lower && "preview" !in lower && "sprite" !in lower && "blank." !in lower
    }
    if ("tapecontent.net" in lower || "/get_video?" in lower) return true
    if ("/stream/" in path && ("token=" in lower || "expiry=" in lower)) return true
    return false
}

private val DOM_PROBE_AND_PLAY_JS = """
    (function() {
        try {
            var vids = document.querySelectorAll('video, video source');
            for (var i = 0; i < vids.length; i++) {
                var s = vids[i].currentSrc || vids[i].src || vids[i].getAttribute('src');
                if (s && s.indexOf('http') === 0 && window.KryptonSniffer) {
                    window.KryptonSniffer.onDomStreamFound(s);
                }
            }
            if (typeof jwplayer === 'function') {
                try {
                    var pl = jwplayer().getPlaylist();
                    if (pl && pl[0]) {
                        if (pl[0].file) window.KryptonSniffer.onDomStreamFound(pl[0].file);
                        if (pl[0].sources) {
                            pl[0].sources.forEach(function(src) {
                                if (src && src.file) window.KryptonSniffer.onDomStreamFound(src.file);
                            });
                        }
                    }
                } catch(e) {}
            }
            var playBtn = document.querySelector('.vjs-big-play-button, .jw-icon-display, .plyr__control--overlaid, #play, .play-button, video');
            if (playBtn && typeof playBtn.click === 'function') {
                playBtn.click();
            }
        } catch(err) {}
    })();
""".trimIndent()

@Keep
private class SnifferJsBridge(
    private val onUrlFound: (String) -> Unit,
) {
    @JavascriptInterface
    fun onDomStreamFound(foundUrl: String) {
        onUrlFound(foundUrl)
    }
}
