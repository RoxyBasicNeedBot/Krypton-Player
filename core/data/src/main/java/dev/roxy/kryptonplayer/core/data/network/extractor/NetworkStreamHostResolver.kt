package dev.roxy.kryptonplayer.core.data.network.extractor

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.random.Random

/**
 * Resolves embed/watch links from popular video hosters (LuluStream, Streamtape, DoodStream,
 * StreamWish, VidHide, FileMoon, MixDrop, VOE, Pixeldrain, GoFile, MediaFire, Vidoza, Mp4Upload,
 * and generic HTML5/HLS pages) into directly playable CDN URLs + required HTTP headers.
 */
@Singleton
class NetworkStreamHostResolver private constructor(
    private val httpClient: OkHttpClient,
    private val noRedirectClient: OkHttpClient,
) {

    @Inject
    constructor() : this(
        httpClient = buildDefaultClient(followRedirects = true),
        noRedirectClient = buildDefaultClient(followRedirects = false),
    )

    internal constructor(testClient: OkHttpClient) : this(
        httpClient = testClient,
        noRedirectClient = testClient.newBuilder().followRedirects(false).build(),
    )

    suspend fun resolve(rawUrl: String): ResolvedStreamResult = withContext(Dispatchers.IO) {
        val normalized = StreamHostDetector.normalizeUrl(rawUrl)
        val kind = StreamHostDetector.detectHostKind(normalized)

        if (kind == StreamHostKind.DIRECT) {
            return@withContext ResolvedStreamResult(
                originalUrl = normalized,
                hostKind = StreamHostKind.DIRECT,
                hostDisplayName = kind.displayName,
                sources = listOf(
                    ResolvedStreamSource(
                        url = normalized,
                        label = "Direct Stream",
                        qualityLabel = "Direct",
                        isHls = ".m3u8" in normalized.lowercase(),
                        isDash = ".mpd" in normalized.lowercase(),
                    ),
                ),
            )
        }

        // First probe unknown generic web URLs via Content-Type in case the link is a redirect to .mp4 / .m3u8
        if (kind == StreamHostKind.GENERIC_WEB) {
            probeDirectContentType(normalized)?.let { directSource ->
                return@withContext ResolvedStreamResult(
                    originalUrl = normalized,
                    hostKind = StreamHostKind.DIRECT,
                    hostDisplayName = "Direct Network Stream",
                    sources = listOf(directSource),
                )
            }
        }

        when (kind) {
            StreamHostKind.LULUSTREAM -> resolveLuluStream(normalized)
            StreamHostKind.STREAMTAPE -> resolveStreamtape(normalized)
            StreamHostKind.DOODSTREAM -> resolveDoodStream(normalized)
            StreamHostKind.STREAMWISH -> resolveEmbedHost(normalized, StreamHostKind.STREAMWISH)
            StreamHostKind.VIDHIDE -> resolveEmbedHost(normalized, StreamHostKind.VIDHIDE)
            StreamHostKind.FILEMOON -> resolveEmbedHost(normalized, StreamHostKind.FILEMOON)
            StreamHostKind.MIXDROP -> resolveMixDrop(normalized)
            StreamHostKind.VOE -> resolveVoe(normalized)
            StreamHostKind.PIXELDRAIN -> resolvePixeldrain(normalized)
            StreamHostKind.GOFILE -> resolveGoFile(normalized)
            StreamHostKind.MEDIAFIRE -> resolveMediaFire(normalized)
            StreamHostKind.VIDOZA -> resolveEmbedHost(normalized, StreamHostKind.VIDOZA)
            StreamHostKind.MP4UPLOAD -> resolveMp4Upload(normalized)
            StreamHostKind.GENERIC_WEB -> resolveGenericWeb(normalized)
            StreamHostKind.DIRECT -> ResolvedStreamResult(normalized, StreamHostKind.DIRECT, kind.displayName)
        }
    }

    private fun resolveLuluStream(url: String): ResolvedStreamResult {
        val candidates = buildList {
            add(url)
            val embedVariant = rewritePathPrefix(url, fromPrefixes = listOf("/d/", "/f/", "/v/"), toPrefix = "/e/")
            if (embedVariant != url) add(embedVariant)
        }

        var lastTitle: String? = null
        var lastThumb: String? = null
        var cloudflareBlocked = false

        for (candidate in candidates) {
            val resp = fetchPage(candidate, buildHtmlHeaders(candidate)) ?: continue
            if (JsUnpacker.looksLikeCloudflareChallenge(resp.code, resp.body)) {
                cloudflareBlocked = true
                continue
            }
            lastTitle = lastTitle ?: JsUnpacker.extractHtmlTitle(resp.body)
            lastThumb = lastThumb ?: JsUnpacker.extractHtmlPoster(resp.body)

            val bundle = HostStreamParsers.parseStandardPackedOrEmbedHtml(
                pageUrl = resp.finalUrl,
                html = resp.body,
                headers = buildPlaybackHeaders(resp.finalUrl),
                hostLabelPrefix = "LuluStream",
            )
            if (bundle.sources.isNotEmpty()) {
                return ResolvedStreamResult(
                    originalUrl = url,
                    hostKind = StreamHostKind.LULUSTREAM,
                    hostDisplayName = StreamHostKind.LULUSTREAM.displayName,
                    title = lastTitle,
                    thumbnailUrl = lastThumb,
                    sources = bundle.sources,
                    subtitles = bundle.subtitles,
                )
            }

            // Follow XFileSharing /e/ iframe or `/dl` form if embedded one level deep
            for (iframeUrl in bundle.iframeCandidates.take(2)) {
                val iframeResp = fetchPage(iframeUrl, buildHtmlHeaders(resp.finalUrl)) ?: continue
                if (JsUnpacker.looksLikeCloudflareChallenge(iframeResp.code, iframeResp.body)) {
                    cloudflareBlocked = true
                    continue
                }
                val iframeBundle = HostStreamParsers.parseStandardPackedOrEmbedHtml(
                    pageUrl = iframeResp.finalUrl,
                    html = iframeResp.body,
                    headers = buildPlaybackHeaders(iframeResp.finalUrl),
                    hostLabelPrefix = "LuluStream",
                )
                if (iframeBundle.sources.isNotEmpty()) {
                    return ResolvedStreamResult(
                        originalUrl = url,
                        hostKind = StreamHostKind.LULUSTREAM,
                        hostDisplayName = StreamHostKind.LULUSTREAM.displayName,
                        title = lastTitle ?: JsUnpacker.extractHtmlTitle(iframeResp.body),
                        thumbnailUrl = lastThumb ?: JsUnpacker.extractHtmlPoster(iframeResp.body),
                        sources = iframeBundle.sources,
                        subtitles = iframeBundle.subtitles,
                    )
                }
            }

            if (bundle.xfsFormParams.isNotEmpty()) {
                val dlUrl = "${StreamHostDetector.extractOrigin(resp.finalUrl)}/dl"
                val dlResp = postForm(dlUrl, bundle.xfsFormParams, buildHtmlHeaders(resp.finalUrl))
                if (dlResp != null && dlResp.body.isNotBlank()) {
                    val dlBundle = HostStreamParsers.parseStandardPackedOrEmbedHtml(
                        pageUrl = dlResp.finalUrl,
                        html = dlResp.body,
                        headers = buildPlaybackHeaders(dlResp.finalUrl),
                        hostLabelPrefix = "LuluStream",
                    )
                    if (dlBundle.sources.isNotEmpty()) {
                        return ResolvedStreamResult(
                            originalUrl = url,
                            hostKind = StreamHostKind.LULUSTREAM,
                            hostDisplayName = StreamHostKind.LULUSTREAM.displayName,
                            title = lastTitle,
                            thumbnailUrl = lastThumb,
                            sources = dlBundle.sources,
                            subtitles = dlBundle.subtitles,
                        )
                    }
                }
            }
        }

        return ResolvedStreamResult(
            originalUrl = url,
            hostKind = StreamHostKind.LULUSTREAM,
            hostDisplayName = StreamHostKind.LULUSTREAM.displayName,
            title = lastTitle,
            thumbnailUrl = lastThumb,
            needsBrowserSniff = true,
            diagnosticMessage = if (cloudflareBlocked) {
                "LuluStream triggered a browser check — switching to Smart Browser Sniffer"
            } else {
                "LuluStream link needs JS player execution — tap Smart Browser Sniff"
            },
        )
    }

    private fun resolveStreamtape(url: String): ResolvedStreamResult {
        val normalizedCandidates = buildList {
            val asVideo = url.replace("/e/", "/v/")
            val asEmbed = url.replace("/v/", "/e/")
            add(asVideo)
            if (asEmbed != asVideo) add(asEmbed)
        }

        var lastTitle: String? = null
        var lastThumb: String? = null
        var cloudflareBlocked = false

        for (candidate in normalizedCandidates) {
            val resp = fetchPage(candidate, buildHtmlHeaders(candidate)) ?: continue
            if (JsUnpacker.looksLikeCloudflareChallenge(resp.code, resp.body)) {
                cloudflareBlocked = true
                continue
            }
            lastTitle = lastTitle ?: JsUnpacker.extractHtmlTitle(resp.body)
            lastThumb = lastThumb ?: JsUnpacker.extractHtmlPoster(resp.body)

            val rawTokenUrl = JsUnpacker.extractStreamtapeUrl(resp.body) ?: continue
            val playHeaders = buildPlaybackHeaders(resp.finalUrl)
            val finalCdnUrl = resolveRedirectLocation(rawTokenUrl, playHeaders) ?: rawTokenUrl

            return ResolvedStreamResult(
                originalUrl = url,
                hostKind = StreamHostKind.STREAMTAPE,
                hostDisplayName = StreamHostKind.STREAMTAPE.displayName,
                title = lastTitle,
                thumbnailUrl = lastThumb,
                sources = listOf(
                    ResolvedStreamSource(
                        url = finalCdnUrl,
                        label = "Streamtape • Direct MP4",
                        qualityLabel = "HD MP4",
                        isHls = false,
                        headers = playHeaders,
                    ),
                ),
            )
        }

        return ResolvedStreamResult(
            originalUrl = url,
            hostKind = StreamHostKind.STREAMTAPE,
            hostDisplayName = StreamHostKind.STREAMTAPE.displayName,
            title = lastTitle,
            thumbnailUrl = lastThumb,
            needsBrowserSniff = true,
            diagnosticMessage = if (cloudflareBlocked) {
                "Streamtape requires browser verification — use Smart Browser Sniff"
            } else {
                "Streamtape token obfuscation changed — use Smart Browser Sniff"
            },
        )
    }

    private fun resolveDoodStream(url: String): ResolvedStreamResult {
        val embedCandidate = rewritePathPrefix(url, listOf("/d/", "/f/"), "/e/")
        val resp = fetchPage(embedCandidate, buildHtmlHeaders(embedCandidate))
        if (resp == null || JsUnpacker.looksLikeCloudflareChallenge(resp.code, resp.body)) {
            return ResolvedStreamResult(
                originalUrl = url,
                hostKind = StreamHostKind.DOODSTREAM,
                hostDisplayName = StreamHostKind.DOODSTREAM.displayName,
                needsBrowserSniff = true,
                diagnosticMessage = "DoodStream uses Cloudflare protection — use Smart Browser Sniff",
            )
        }

        val title = JsUnpacker.extractHtmlTitle(resp.body)
        val thumb = JsUnpacker.extractHtmlPoster(resp.body)
        val headers = buildHtmlHeaders(resp.finalUrl)

        var intermediate = HostStreamParsers.parseDoodStreamMetadata(resp.finalUrl, resp.body)
        var effectiveRefererUrl = resp.finalUrl

        if (intermediate == null) {
            val iframeUrl = Regex("""<iframe[^>]+src=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
                .find(resp.body)?.groupValues?.getOrNull(1)
                ?.let { HostStreamParsers.resolveRelativeOrProtocolUrl(resp.finalUrl, it) }
            if (iframeUrl != null) {
                val iframeResp = fetchPage(iframeUrl, headers)
                if (iframeResp != null) {
                    effectiveRefererUrl = iframeResp.finalUrl
                    intermediate = HostStreamParsers.parseDoodStreamMetadata(iframeResp.finalUrl, iframeResp.body)
                }
            }
        }

        if (intermediate != null) {
            val passResp = fetchPage(intermediate.passMd5Url, buildHtmlHeaders(effectiveRefererUrl))
            if (passResp != null && passResp.code in 200..299) {
                val finalUrl = HostStreamParsers.buildDoodFinalUrl(
                    passMd5Prefix = passResp.body,
                    token = intermediate.token,
                    randomSuffix = randomAlphaNum(10),
                    expiryMs = System.currentTimeMillis(),
                )
                if (finalUrl != null) {
                    return ResolvedStreamResult(
                        originalUrl = url,
                        hostKind = StreamHostKind.DOODSTREAM,
                        hostDisplayName = StreamHostKind.DOODSTREAM.displayName,
                        title = title,
                        thumbnailUrl = thumb,
                        sources = listOf(
                            ResolvedStreamSource(
                                url = finalUrl,
                                label = "DoodStream • Direct MP4",
                                qualityLabel = "HD MP4",
                                isHls = ".m3u8" in finalUrl.lowercase(),
                                headers = buildPlaybackHeaders(effectiveRefererUrl),
                            ),
                        ),
                    )
                }
            }
        }

        return ResolvedStreamResult(
            originalUrl = url,
            hostKind = StreamHostKind.DOODSTREAM,
            hostDisplayName = StreamHostKind.DOODSTREAM.displayName,
            title = title,
            thumbnailUrl = thumb,
            needsBrowserSniff = true,
            diagnosticMessage = "DoodStream pass_md5 protected by challenge — use Smart Browser Sniff",
        )
    }

    private fun resolveEmbedHost(url: String, kind: StreamHostKind): ResolvedStreamResult {
        val resp = fetchPage(url, buildHtmlHeaders(url))
        if (resp == null || JsUnpacker.looksLikeCloudflareChallenge(resp.code, resp.body)) {
            return ResolvedStreamResult(
                originalUrl = url,
                hostKind = kind,
                hostDisplayName = kind.displayName,
                needsBrowserSniff = true,
                diagnosticMessage = "${kind.displayName} blocked direct fetch — use Smart Browser Sniff",
            )
        }

        val title = JsUnpacker.extractHtmlTitle(resp.body)
        val thumb = JsUnpacker.extractHtmlPoster(resp.body)
        val playHeaders = buildPlaybackHeaders(resp.finalUrl)
        val bundle = HostStreamParsers.parseStandardPackedOrEmbedHtml(
            pageUrl = resp.finalUrl,
            html = resp.body,
            headers = playHeaders,
            hostLabelPrefix = kind.displayName,
        )

        if (bundle.sources.isNotEmpty()) {
            return ResolvedStreamResult(
                originalUrl = url,
                hostKind = kind,
                hostDisplayName = kind.displayName,
                title = title,
                thumbnailUrl = thumb,
                sources = bundle.sources,
                subtitles = bundle.subtitles,
            )
        }

        // Try 1-level nested iframe if embed wraps another host player
        for (iframeUrl in bundle.iframeCandidates.take(2)) {
            val iframeResp = fetchPage(iframeUrl, buildHtmlHeaders(resp.finalUrl)) ?: continue
            val iframeBundle = HostStreamParsers.parseStandardPackedOrEmbedHtml(
                pageUrl = iframeResp.finalUrl,
                html = iframeResp.body,
                headers = buildPlaybackHeaders(iframeResp.finalUrl),
                hostLabelPrefix = kind.displayName,
            )
            if (iframeBundle.sources.isNotEmpty()) {
                return ResolvedStreamResult(
                    originalUrl = url,
                    hostKind = kind,
                    hostDisplayName = kind.displayName,
                    title = title ?: JsUnpacker.extractHtmlTitle(iframeResp.body),
                    thumbnailUrl = thumb ?: JsUnpacker.extractHtmlPoster(iframeResp.body),
                    sources = iframeBundle.sources,
                    subtitles = iframeBundle.subtitles,
                )
            }
        }

        return ResolvedStreamResult(
            originalUrl = url,
            hostKind = kind,
            hostDisplayName = kind.displayName,
            title = title,
            thumbnailUrl = thumb,
            needsBrowserSniff = true,
            diagnosticMessage = "${kind.displayName} uses dynamic JS — tap Smart Browser Sniff",
        )
    }

    private fun resolveMixDrop(url: String): ResolvedStreamResult {
        val embedUrl = rewritePathPrefix(url, listOf("/f/"), "/e/")
        val resp = fetchPage(embedUrl, buildHtmlHeaders(embedUrl))
        if (resp != null && !JsUnpacker.looksLikeCloudflareChallenge(resp.code, resp.body)) {
            val headers = buildPlaybackHeaders(resp.finalUrl)
            val sources = HostStreamParsers.parseMixDropHtml(resp.finalUrl, resp.body, headers)
            if (sources.isNotEmpty()) {
                return ResolvedStreamResult(
                    originalUrl = url,
                    hostKind = StreamHostKind.MIXDROP,
                    hostDisplayName = StreamHostKind.MIXDROP.displayName,
                    title = JsUnpacker.extractHtmlTitle(resp.body),
                    thumbnailUrl = JsUnpacker.extractHtmlPoster(resp.body),
                    sources = sources,
                )
            }
        }
        return ResolvedStreamResult(
            originalUrl = url,
            hostKind = StreamHostKind.MIXDROP,
            hostDisplayName = StreamHostKind.MIXDROP.displayName,
            needsBrowserSniff = true,
            diagnosticMessage = "MixDrop embed protected — tap Smart Browser Sniff",
        )
    }

    private fun resolveVoe(url: String): ResolvedStreamResult {
        val resp = fetchPage(url, buildHtmlHeaders(url))
        if (resp != null) {
            var parsed = HostStreamParsers.parseVoeHtml(resp.finalUrl, resp.body, buildPlaybackHeaders(resp.finalUrl))
            var effectiveResp = resp
            if (parsed.sources.isEmpty() && parsed.redirectUrl != null) {
                fetchPage(parsed.redirectUrl, buildHtmlHeaders(resp.finalUrl))?.let { nextResp ->
                    effectiveResp = nextResp
                    parsed = HostStreamParsers.parseVoeHtml(
                        nextResp.finalUrl,
                        nextResp.body,
                        buildPlaybackHeaders(nextResp.finalUrl),
                    )
                }
            }
            if (parsed.sources.isNotEmpty()) {
                return ResolvedStreamResult(
                    originalUrl = url,
                    hostKind = StreamHostKind.VOE,
                    hostDisplayName = StreamHostKind.VOE.displayName,
                    title = JsUnpacker.extractHtmlTitle(effectiveResp.body),
                    thumbnailUrl = JsUnpacker.extractHtmlPoster(effectiveResp.body),
                    sources = parsed.sources,
                )
            }
        }
        return ResolvedStreamResult(
            originalUrl = url,
            hostKind = StreamHostKind.VOE,
            hostDisplayName = StreamHostKind.VOE.displayName,
            needsBrowserSniff = true,
            diagnosticMessage = "VOE link requires JS execution — tap Smart Browser Sniff",
        )
    }

    private fun resolvePixeldrain(url: String): ResolvedStreamResult {
        val fileId = Regex("""pixeldrain\.com/(?:u|api/file)/([A-Za-z0-9]+)""").find(url)?.groupValues?.getOrNull(1)
        if (fileId != null) {
            val infoResp = fetchPage("https://pixeldrain.com/api/file/$fileId/info", mapOf("User-Agent" to CHROME_UA))
            val title = infoResp?.body?.let { body ->
                runCatching { JSONObject(body).optString("name").takeIf { it.isNotBlank() } }.getOrNull()
            }
            return ResolvedStreamResult(
                originalUrl = url,
                hostKind = StreamHostKind.PIXELDRAIN,
                hostDisplayName = StreamHostKind.PIXELDRAIN.displayName,
                title = title,
                thumbnailUrl = "https://pixeldrain.com/api/file/$fileId/thumbnail",
                sources = listOf(
                    ResolvedStreamSource(
                        url = "https://pixeldrain.com/api/file/$fileId",
                        label = "Pixeldrain • Direct Original",
                        qualityLabel = "Original",
                        isHls = false,
                        headers = mapOf("User-Agent" to CHROME_UA),
                    ),
                ),
            )
        }

        val listId = Regex("""pixeldrain\.com/l/([A-Za-z0-9]+)""").find(url)?.groupValues?.getOrNull(1)
        if (listId != null) {
            val listResp = fetchPage("https://pixeldrain.com/api/list/$listId", mapOf("User-Agent" to CHROME_UA))
            if (listResp != null && listResp.code in 200..299) {
                val sources = mutableListOf<ResolvedStreamSource>()
                var listTitle: String? = null
                runCatching {
                    val json = JSONObject(listResp.body)
                    listTitle = json.optString("title").takeIf { it.isNotBlank() }
                    val files = json.optJSONArray("files")
                    if (files != null) {
                        for (i in 0 until files.length()) {
                            val item = files.optJSONObject(i) ?: continue
                            val id = item.optString("id")
                            val name = item.optString("name").ifBlank { "File ${i + 1}" }
                            val mime = item.optString("mime_type")
                            if (id.isNotBlank() && (mime.startsWith("video") || mime.isBlank())) {
                                sources.add(
                                    ResolvedStreamSource(
                                        url = "https://pixeldrain.com/api/file/$id",
                                        label = name,
                                        qualityLabel = "File ${i + 1}",
                                        headers = mapOf("User-Agent" to CHROME_UA),
                                    ),
                                )
                            }
                        }
                    }
                }
                if (sources.isNotEmpty()) {
                    return ResolvedStreamResult(
                        originalUrl = url,
                        hostKind = StreamHostKind.PIXELDRAIN,
                        hostDisplayName = StreamHostKind.PIXELDRAIN.displayName,
                        title = listTitle,
                        sources = sources,
                    )
                }
            }
        }

        return ResolvedStreamResult(
            originalUrl = url,
            hostKind = StreamHostKind.PIXELDRAIN,
            hostDisplayName = StreamHostKind.PIXELDRAIN.displayName,
            needsBrowserSniff = true,
            diagnosticMessage = "Could not read Pixeldrain link — try Smart Browser Sniff",
        )
    }

    private fun resolveGoFile(url: String): ResolvedStreamResult {
        val contentId = Regex("""gofile\.io/d/([A-Za-z0-9_-]+)""").find(url)?.groupValues?.getOrNull(1)
        if (contentId == null) {
            return ResolvedStreamResult(
                originalUrl = url,
                hostKind = StreamHostKind.GOFILE,
                hostDisplayName = StreamHostKind.GOFILE.displayName,
                needsBrowserSniff = true,
                diagnosticMessage = "Invalid GoFile folder URL",
            )
        }

        val token = createGoFileGuestToken()
        if (token.isNullOrBlank()) {
            return ResolvedStreamResult(
                originalUrl = url,
                hostKind = StreamHostKind.GOFILE,
                hostDisplayName = StreamHostKind.GOFILE.displayName,
                needsBrowserSniff = true,
                diagnosticMessage = "GoFile API rate-limited — tap Smart Browser Sniff",
            )
        }

        val req = Request.Builder()
            .url("https://api.gofile.io/contents/$contentId?wt=4fd6sg89d7s6")
            .header("User-Agent", CHROME_UA)
            .header("Authorization", "Bearer $token")
            .header("Origin", "https://gofile.io")
            .header("Referer", "https://gofile.io/")
            .build()

        val body = runCatching {
            httpClient.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) resp.body?.string() else null
            }
        }.getOrNull()

        if (!body.isNullOrBlank()) {
            val sources = mutableListOf<ResolvedStreamSource>()
            var folderTitle: String? = null
            runCatching {
                val root = JSONObject(body)
                if (root.optString("status") == "ok") {
                    val data = root.optJSONObject("data")
                    folderTitle = data?.optString("name")?.takeIf { it.isNotBlank() }
                    val children = data?.optJSONObject("children")
                    children?.keys()?.forEach { key ->
                        val child = children.optJSONObject(key) ?: return@forEach
                        val link = child.optString("link")
                        val name = child.optString("name").ifBlank { "GoFile Video" }
                        val mime = child.optString("mimetype").lowercase()
                        if (link.startsWith("http") && ("video" in mime || mime.isEmpty() || name.endsWith(".mp4", true) || name.endsWith(".mkv", true))) {
                            sources.add(
                                ResolvedStreamSource(
                                    url = link,
                                    label = name,
                                    qualityLabel = "Direct",
                                    isHls = false,
                                    headers = mapOf(
                                        "User-Agent" to CHROME_UA,
                                        "Cookie" to "accountToken=$token",
                                        "Referer" to "https://gofile.io/",
                                    ),
                                ),
                            )
                        }
                    }
                }
            }
            if (sources.isNotEmpty()) {
                return ResolvedStreamResult(
                    originalUrl = url,
                    hostKind = StreamHostKind.GOFILE,
                    hostDisplayName = StreamHostKind.GOFILE.displayName,
                    title = folderTitle,
                    sources = sources,
                )
            }
        }

        return ResolvedStreamResult(
            originalUrl = url,
            hostKind = StreamHostKind.GOFILE,
            hostDisplayName = StreamHostKind.GOFILE.displayName,
            needsBrowserSniff = true,
            diagnosticMessage = "GoFile protected folder or token rejected — tap Smart Browser Sniff",
        )
    }

    private fun createGoFileGuestToken(): String? {
        val req = Request.Builder()
            .url("https://api.gofile.io/accounts")
            .post(FormBody.Builder().build())
            .header("User-Agent", CHROME_UA)
            .header("Origin", "https://gofile.io")
            .header("Referer", "https://gofile.io/")
            .build()
        return runCatching {
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val raw = resp.body?.string().orEmpty()
                JSONObject(raw).optJSONObject("data")?.optString("token")?.takeIf { it.isNotBlank() }
            }
        }.getOrNull()
    }

    private fun resolveMediaFire(url: String): ResolvedStreamResult {
        val resp = fetchPage(url, buildHtmlHeaders(url))
        if (resp != null) {
            val sources = HostStreamParsers.parseMediaFireHtml(resp.body, mapOf("User-Agent" to CHROME_UA))
            if (sources.isNotEmpty()) {
                return ResolvedStreamResult(
                    originalUrl = url,
                    hostKind = StreamHostKind.MEDIAFIRE,
                    hostDisplayName = StreamHostKind.MEDIAFIRE.displayName,
                    title = JsUnpacker.extractHtmlTitle(resp.body),
                    sources = sources,
                )
            }
        }
        return ResolvedStreamResult(
            originalUrl = url,
            hostKind = StreamHostKind.MEDIAFIRE,
            hostDisplayName = StreamHostKind.MEDIAFIRE.displayName,
            needsBrowserSniff = true,
            diagnosticMessage = "Could not extract MediaFire direct link — tap Smart Browser Sniff",
        )
    }

    private fun resolveMp4Upload(url: String): ResolvedStreamResult {
        val embedUrl = rewritePathPrefix(url, listOf("/v/"), "/embed-")
        val resp = fetchPage(embedUrl, buildHtmlHeaders(embedUrl))
        if (resp != null) {
            val sources = HostStreamParsers.parseMp4UploadHtml(
                resp.finalUrl,
                resp.body,
                buildPlaybackHeaders(resp.finalUrl),
            )
            if (sources.isNotEmpty()) {
                return ResolvedStreamResult(
                    originalUrl = url,
                    hostKind = StreamHostKind.MP4UPLOAD,
                    hostDisplayName = StreamHostKind.MP4UPLOAD.displayName,
                    title = JsUnpacker.extractHtmlTitle(resp.body),
                    thumbnailUrl = JsUnpacker.extractHtmlPoster(resp.body),
                    sources = sources,
                )
            }
        }
        return ResolvedStreamResult(
            originalUrl = url,
            hostKind = StreamHostKind.MP4UPLOAD,
            hostDisplayName = StreamHostKind.MP4UPLOAD.displayName,
            needsBrowserSniff = true,
            diagnosticMessage = "Mp4Upload stream requires browser verification",
        )
    }

    private fun resolveGenericWeb(url: String): ResolvedStreamResult {
        val resp = fetchPage(url, buildHtmlHeaders(url))
        if (resp == null || JsUnpacker.looksLikeCloudflareChallenge(resp.code, resp.body)) {
            return ResolvedStreamResult(
                originalUrl = url,
                hostKind = StreamHostKind.GENERIC_WEB,
                hostDisplayName = StreamHostKind.GENERIC_WEB.displayName,
                needsBrowserSniff = true,
                diagnosticMessage = "Page may need JavaScript playback detection — tap Smart Browser Sniff",
            )
        }

        val bundle = HostStreamParsers.parseStandardPackedOrEmbedHtml(
            pageUrl = resp.finalUrl,
            html = resp.body,
            headers = buildPlaybackHeaders(resp.finalUrl),
        )
        if (bundle.sources.isNotEmpty()) {
            return ResolvedStreamResult(
                originalUrl = url,
                hostKind = StreamHostKind.GENERIC_WEB,
                hostDisplayName = StreamHostDetector.extractHost(resp.finalUrl).ifBlank { "Web Video" },
                title = JsUnpacker.extractHtmlTitle(resp.body),
                thumbnailUrl = JsUnpacker.extractHtmlPoster(resp.body),
                sources = bundle.sources,
                subtitles = bundle.subtitles,
            )
        }

        return ResolvedStreamResult(
            originalUrl = url,
            hostKind = StreamHostKind.GENERIC_WEB,
            hostDisplayName = StreamHostDetector.extractHost(url).ifBlank { "Web Page" },
            title = JsUnpacker.extractHtmlTitle(resp.body),
            needsBrowserSniff = true,
            diagnosticMessage = "No static video tag found — use Smart Browser Sniff to capture the live player",
        )
    }

    private fun probeDirectContentType(url: String): ResolvedStreamSource? {
        val req = Request.Builder()
            .url(url)
            .head()
            .header("User-Agent", CHROME_UA)
            .build()
        val resp = runCatching { httpClient.newCall(req).execute() }.getOrNull() ?: return null
        resp.use {
            val ct = it.header("Content-Type")?.lowercase().orEmpty()
            val finalUrl = it.request.url.toString()
            val isHls = "mpegurl" in ct || ".m3u8" in finalUrl.lowercase()
            val isDash = "dash+xml" in ct || ".mpd" in finalUrl.lowercase()
            val isVideo = ct.startsWith("video/") || ct.startsWith("audio/") || isHls || isDash
            if (!isVideo && !(ct == "application/octet-stream" && StreamHostDetector.isDirectMediaPath(finalUrl))) {
                return null
            }
            return ResolvedStreamSource(
                url = finalUrl,
                label = when {
                    isHls -> "HLS Direct Stream"
                    isDash -> "DASH Direct Stream"
                    else -> "Direct Video Stream"
                },
                qualityLabel = if (isHls) "HLS" else "Direct",
                isHls = isHls,
                isDash = isDash,
                headers = mapOf("User-Agent" to CHROME_UA),
            )
        }
    }

    private fun fetchPage(url: String, headers: Map<String, String>): HttpPageResponse? {
        val builder = Request.Builder().url(url).get()
        headers.forEach { (k, v) -> builder.header(k, v) }
        return runCatching {
            httpClient.newCall(builder.build()).execute().use { resp ->
                HttpPageResponse(
                    code = resp.code,
                    finalUrl = resp.request.url.toString(),
                    body = resp.body?.string().orEmpty(),
                )
            }
        }.getOrNull()
    }

    private fun postForm(url: String, params: Map<String, String>, headers: Map<String, String>): HttpPageResponse? {
        val form = FormBody.Builder().apply {
            params.forEach { (k, v) -> add(k, v) }
        }.build()
        val builder = Request.Builder().url(url).post(form)
        headers.forEach { (k, v) -> builder.header(k, v) }
        return runCatching {
            httpClient.newCall(builder.build()).execute().use { resp ->
                HttpPageResponse(
                    code = resp.code,
                    finalUrl = resp.request.url.toString(),
                    body = resp.body?.string().orEmpty(),
                )
            }
        }.getOrNull()
    }

    private fun resolveRedirectLocation(url: String, headers: Map<String, String>): String? {
        val headBuilder = Request.Builder().url(url).head()
        headers.forEach { (k, v) -> headBuilder.header(k, v) }
        val headLocation = runCatching {
            noRedirectClient.newCall(headBuilder.build()).execute().use { resp ->
                if (resp.code in 300..399) resp.header("Location") else null
            }
        }.getOrNull()
        val chosen = headLocation ?: run {
            val getBuilder = Request.Builder().url(url).get().header("Range", "bytes=0-1")
            headers.forEach { (k, v) -> getBuilder.header(k, v) }
            runCatching {
                noRedirectClient.newCall(getBuilder.build()).execute().use { resp ->
                    if (resp.code in 300..399) resp.header("Location") else null
                }
            }.getOrNull()
        } ?: return null
        return HostStreamParsers.resolveRelativeOrProtocolUrl(url, chosen)
    }

    private fun buildHtmlHeaders(pageUrl: String): Map<String, String> {
        val origin = StreamHostDetector.extractOrigin(pageUrl)
        return buildMap {
            put("User-Agent", CHROME_UA)
            put("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            put("Accept-Language", "en-US,en;q=0.9")
            put("Referer", pageUrl)
            if (origin.isNotBlank()) put("Origin", origin)
        }
    }

    private fun buildPlaybackHeaders(pageUrl: String): Map<String, String> {
        val origin = StreamHostDetector.extractOrigin(pageUrl)
        return buildMap {
            put("User-Agent", CHROME_UA)
            put("Referer", pageUrl)
            if (origin.isNotBlank()) put("Origin", origin)
        }
    }

    private fun rewritePathPrefix(url: String, fromPrefixes: List<String>, toPrefix: String): String {
        for (prefix in fromPrefixes) {
            if (prefix in url) {
                return url.replaceFirst(prefix, toPrefix)
            }
        }
        return url
    }

    private fun randomAlphaNum(length: Int): String {
        val chars = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789"
        return buildString(length) {
            repeat(length) { append(chars[Random.nextInt(chars.length)]) }
        }
    }

    private data class HttpPageResponse(
        val code: Int,
        val finalUrl: String,
        val body: String,
    )

    companion object {
        const val CHROME_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

        val shared: NetworkStreamHostResolver by lazy { NetworkStreamHostResolver() }

        private fun buildDefaultClient(followRedirects: Boolean): OkHttpClient {
            val cookieStore = ConcurrentHashMap<String, MutableList<Cookie>>()
            return OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(15, TimeUnit.SECONDS)
                .followRedirects(followRedirects)
                .followSslRedirects(followRedirects)
                .cookieJar(
                    object : CookieJar {
                        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
                            if (cookies.isEmpty()) return
                            val hostKey = url.host
                            val current = cookieStore.getOrPut(hostKey) { mutableListOf() }
                            synchronized(current) {
                                cookies.forEach { incoming ->
                                    current.removeAll { it.name == incoming.name && it.domain == incoming.domain }
                                    current.add(incoming)
                                }
                            }
                        }

                        override fun loadForRequest(url: HttpUrl): List<Cookie> {
                            val now = System.currentTimeMillis()
                            val current = cookieStore[url.host] ?: return emptyList()
                            synchronized(current) {
                                current.removeAll { it.expiresAt < now }
                                return current.filter { it.matches(url) }
                            }
                        }
                    },
                )
                .build()
        }
    }
}
