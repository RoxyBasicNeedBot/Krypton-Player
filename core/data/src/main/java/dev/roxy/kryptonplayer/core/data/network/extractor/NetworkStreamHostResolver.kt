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
        val allowPrivateInput = !StreamSecurityGuard.isPublicOriginUrl(normalized)
        val sessionCookieJar = createEphemeralCookieJar()
        val scopedHttp = httpClient.newBuilder().cookieJar(sessionCookieJar).build()
        val scopedNoRedirect = noRedirectClient.newBuilder().cookieJar(sessionCookieJar).build()

        // Reject unsafe or executable links (.apk/.exe/tracker) right at the gate
        if (kind != StreamHostKind.DIRECT) {
            val gate = StreamSecurityGuard.inspectRequestUrl(normalized, blockPrivateNetwork = false)
            if (gate.isBlocked) {
                return@withContext ResolvedStreamResult(
                    originalUrl = normalized,
                    hostKind = kind,
                    hostDisplayName = kind.displayName,
                    needsBrowserSniff = false,
                    diagnosticMessage = gate.reason ?: "Blocked unsafe URL",
                )
            }
        } else {
            val mediaThreat = StreamSecurityGuard.inspectRequestUrl(normalized, blockPrivateNetwork = false)
            if (mediaThreat.category == BlockedThreatCategory.EXECUTABLE_MALWARE) {
                return@withContext ResolvedStreamResult(
                    originalUrl = normalized,
                    hostKind = kind,
                    hostDisplayName = kind.displayName,
                    needsBrowserSniff = false,
                    diagnosticMessage = mediaThreat.reason ?: "Blocked non-video executable file",
                )
            }
            val isRemoteHttp = normalized.startsWith("http://", true) || normalized.startsWith("https://", true)
            val directSource = ResolvedStreamSource(
                url = normalized,
                label = "Direct Stream",
                qualityLabel = "Direct",
                isHls = ".m3u8" in normalized.lowercase(),
                isDash = ".mpd" in normalized.lowercase(),
            )
            if (!isRemoteHttp) {
                return@withContext ResolvedStreamResult(
                    originalUrl = normalized,
                    hostKind = StreamHostKind.DIRECT,
                    hostDisplayName = kind.displayName,
                    sources = listOf(directSource),
                )
            }
            val (verifiedDirect, blockMsg) = verifyAndFilterSourcesInternal(
                sources = listOf(directSource),
                client = scopedHttp,
                allowPrivateNetwork = allowPrivateInput,
            )
            return@withContext if (verifiedDirect.isEmpty()) {
                ResolvedStreamResult(
                    originalUrl = normalized,
                    hostKind = StreamHostKind.DIRECT,
                    hostDisplayName = kind.displayName,
                    needsBrowserSniff = false,
                    diagnosticMessage = blockMsg ?: "Blocked non-video payload",
                )
            } else {
                ResolvedStreamResult(
                    originalUrl = normalized,
                    hostKind = StreamHostKind.DIRECT,
                    hostDisplayName = kind.displayName,
                    sources = verifiedDirect,
                )
            }
        }

        // First probe unknown generic web URLs via Content-Type in case the link is a redirect to .mp4 / .m3u8
        if (kind == StreamHostKind.GENERIC_WEB) {
            when (val probe = probeDirectContentType(normalized, scopedHttp, allowPrivateInput)) {
                is DirectProbeOutcome.Blocked -> {
                    return@withContext ResolvedStreamResult(
                        originalUrl = normalized,
                        hostKind = StreamHostKind.GENERIC_WEB,
                        hostDisplayName = StreamHostKind.GENERIC_WEB.displayName,
                        needsBrowserSniff = false,
                        diagnosticMessage = probe.reason,
                    )
                }
                is DirectProbeOutcome.DirectSource -> {
                    return@withContext ResolvedStreamResult(
                        originalUrl = normalized,
                        hostKind = StreamHostKind.DIRECT,
                        hostDisplayName = "Direct Network Stream",
                        sources = listOf(probe.source),
                    )
                }
                DirectProbeOutcome.NotDirectMedia -> Unit
            }
        }

        val rawResult = when (kind) {
            StreamHostKind.LULUSTREAM -> resolveLuluStream(normalized, scopedHttp, allowPrivateInput)
            StreamHostKind.STREAMTAPE -> resolveStreamtape(normalized, scopedHttp, scopedNoRedirect, allowPrivateInput)
            StreamHostKind.DOODSTREAM -> resolveDoodStream(normalized, scopedHttp, allowPrivateInput)
            StreamHostKind.STREAMWISH -> resolveEmbedHost(normalized, StreamHostKind.STREAMWISH, scopedHttp, allowPrivateInput)
            StreamHostKind.VIDHIDE -> resolveEmbedHost(normalized, StreamHostKind.VIDHIDE, scopedHttp, allowPrivateInput)
            StreamHostKind.FILEMOON -> resolveEmbedHost(normalized, StreamHostKind.FILEMOON, scopedHttp, allowPrivateInput)
            StreamHostKind.MIXDROP -> resolveMixDrop(normalized, scopedHttp, allowPrivateInput)
            StreamHostKind.VOE -> resolveVoe(normalized, scopedHttp, allowPrivateInput)
            StreamHostKind.PIXELDRAIN -> resolvePixeldrain(normalized, scopedHttp)
            StreamHostKind.GOFILE -> resolveGoFile(normalized, scopedHttp)
            StreamHostKind.MEDIAFIRE -> resolveMediaFire(normalized, scopedHttp)
            StreamHostKind.VIDOZA -> resolveEmbedHost(normalized, StreamHostKind.VIDOZA, scopedHttp, allowPrivateInput)
            StreamHostKind.MP4UPLOAD -> resolveMp4Upload(normalized, scopedHttp, allowPrivateInput)
            StreamHostKind.GENERIC_WEB -> resolveGenericWeb(normalized, scopedHttp, allowPrivateInput)
            StreamHostKind.DIRECT -> ResolvedStreamResult(normalized, StreamHostKind.DIRECT, kind.displayName)
        }

        // Final security + 64-byte magic header + M3U8 manifest validation across every resolved source
        val (safeSources, blockedReason) = verifyAndFilterSourcesInternal(
            sources = rawResult.sources,
            client = scopedHttp,
            allowPrivateNetwork = allowPrivateInput,
        )
        if (rawResult.sources.isNotEmpty() && safeSources.isEmpty()) {
            return@withContext rawResult.copy(
                sources = emptyList(),
                needsBrowserSniff = false,
                diagnosticMessage = blockedReason ?: "Blocked suspicious stream redirect (non-video or unsafe file)",
            )
        }
        rawResult.copy(sources = safeSources)
    }

    /**
     * Validates sources captured by the WebView sniffer against URL security rules,
     * magic video bytes, and HLS/DASH playlist URIs before playback.
     */
    suspend fun verifyCapturedSources(
        originalUrl: String,
        sources: List<ResolvedStreamSource>,
    ): Pair<List<ResolvedStreamSource>, String?> = withContext(Dispatchers.IO) {
        val allowPrivate = !StreamSecurityGuard.isPublicOriginUrl(StreamHostDetector.normalizeUrl(originalUrl))
        val scopedHttp = httpClient.newBuilder().cookieJar(createEphemeralCookieJar()).build()
        verifyAndFilterSourcesInternal(sources, scopedHttp, allowPrivate)
    }

    private fun verifyAndFilterSourcesInternal(
        sources: List<ResolvedStreamSource>,
        client: OkHttpClient,
        allowPrivateNetwork: Boolean,
    ): Pair<List<ResolvedStreamSource>, String?> {
        if (sources.isEmpty()) return emptyList<ResolvedStreamSource>() to null
        val accepted = mutableListOf<ResolvedStreamSource>()
        var lastBlockedReason: String? = null
        for (src in sources) {
            if (!StreamSecurityGuard.isSafeExtractedStreamUrl(src.url, allowPrivateNetwork = allowPrivateNetwork)) {
                lastBlockedReason = "Blocked unsafe or private network URL"
                continue
            }
            when (val verdict = StreamMediaVerifier.verifyPlayableSource(src, client, allowPrivateNetwork)) {
                is MagicHeaderVerdict.Blocked -> {
                    lastBlockedReason = verdict.reason
                }
                is MagicHeaderVerdict.VerifiedMedia -> {
                    accepted.add(src.copy(isMediaVerified = true))
                }
                MagicHeaderVerdict.Indeterminate -> {
                    accepted.add(src)
                }
            }
        }
        return accepted to lastBlockedReason
    }

    private sealed interface DirectProbeOutcome {
        data object NotDirectMedia : DirectProbeOutcome
        data class Blocked(val reason: String) : DirectProbeOutcome
        data class DirectSource(val source: ResolvedStreamSource) : DirectProbeOutcome
    }

    private fun resolveLuluStream(
        url: String,
        scopedHttp: OkHttpClient,
        allowPrivate: Boolean,
    ): ResolvedStreamResult {
        val candidates = buildList {
            add(url)
            val embedVariant = rewritePathPrefix(url, fromPrefixes = listOf("/d/", "/f/", "/v/"), toPrefix = "/e/")
            if (embedVariant != url) add(embedVariant)
        }

        var lastTitle: String? = null
        var lastThumb: String? = null
        var cloudflareBlocked = false

        for (candidate in candidates) {
            val resp = fetchPage(candidate, buildHtmlHeaders(candidate), scopedHttp, allowPrivate) ?: continue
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
                val iframeResp = fetchPage(iframeUrl, buildHtmlHeaders(resp.finalUrl), scopedHttp, allowPrivate) ?: continue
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
                val dlResp = postForm(dlUrl, bundle.xfsFormParams, buildHtmlHeaders(resp.finalUrl), scopedHttp, allowPrivate)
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

    private fun resolveStreamtape(
        url: String,
        scopedHttp: OkHttpClient,
        scopedNoRedirect: OkHttpClient,
        allowPrivate: Boolean,
    ): ResolvedStreamResult {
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
            val resp = fetchPage(candidate, buildHtmlHeaders(candidate), scopedHttp, allowPrivate) ?: continue
            if (JsUnpacker.looksLikeCloudflareChallenge(resp.code, resp.body)) {
                cloudflareBlocked = true
                continue
            }
            lastTitle = lastTitle ?: JsUnpacker.extractHtmlTitle(resp.body)
            lastThumb = lastThumb ?: JsUnpacker.extractHtmlPoster(resp.body)

            val rawTokenUrl = JsUnpacker.extractStreamtapeUrl(resp.body) ?: continue
            val playHeaders = buildPlaybackHeaders(resp.finalUrl)
            val finalCdnUrl = resolveRedirectLocation(rawTokenUrl, playHeaders, scopedNoRedirect, allowPrivate) ?: rawTokenUrl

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

    private fun resolveDoodStream(
        url: String,
        scopedHttp: OkHttpClient,
        allowPrivate: Boolean,
    ): ResolvedStreamResult {
        val embedCandidate = rewritePathPrefix(url, listOf("/d/", "/f/"), "/e/")
        val resp = fetchPage(embedCandidate, buildHtmlHeaders(embedCandidate), scopedHttp, allowPrivate)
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
                val iframeResp = fetchPage(iframeUrl, headers, scopedHttp, allowPrivate)
                if (iframeResp != null) {
                    effectiveRefererUrl = iframeResp.finalUrl
                    intermediate = HostStreamParsers.parseDoodStreamMetadata(iframeResp.finalUrl, iframeResp.body)
                }
            }
        }

        if (intermediate != null) {
            val passResp = fetchPage(intermediate.passMd5Url, buildHtmlHeaders(effectiveRefererUrl), scopedHttp, allowPrivate)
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

    private fun resolveEmbedHost(
        url: String,
        kind: StreamHostKind,
        scopedHttp: OkHttpClient,
        allowPrivate: Boolean,
    ): ResolvedStreamResult {
        val resp = fetchPage(url, buildHtmlHeaders(url), scopedHttp, allowPrivate)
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
            val iframeResp = fetchPage(iframeUrl, buildHtmlHeaders(resp.finalUrl), scopedHttp, allowPrivate) ?: continue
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

    private fun resolveMixDrop(
        url: String,
        scopedHttp: OkHttpClient,
        allowPrivate: Boolean,
    ): ResolvedStreamResult {
        val embedUrl = rewritePathPrefix(url, listOf("/f/"), "/e/")
        val resp = fetchPage(embedUrl, buildHtmlHeaders(embedUrl), scopedHttp, allowPrivate)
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

    private fun resolveVoe(
        url: String,
        scopedHttp: OkHttpClient,
        allowPrivate: Boolean,
    ): ResolvedStreamResult {
        val resp = fetchPage(url, buildHtmlHeaders(url), scopedHttp, allowPrivate)
        if (resp != null) {
            val initialParsed = HostStreamParsers.parseVoeHtml(resp.finalUrl, resp.body, buildPlaybackHeaders(resp.finalUrl))
            val redirectUrl = initialParsed.redirectUrl
            val nextResp = if (initialParsed.sources.isEmpty() && redirectUrl != null) {
                fetchPage(redirectUrl, buildHtmlHeaders(resp.finalUrl), scopedHttp, allowPrivate)
            } else {
                null
            }
            val finalParsed = if (nextResp != null) {
                HostStreamParsers.parseVoeHtml(
                    nextResp.finalUrl,
                    nextResp.body,
                    buildPlaybackHeaders(nextResp.finalUrl),
                )
            } else {
                initialParsed
            }
            val effectiveResp = nextResp ?: resp
            if (finalParsed.sources.isNotEmpty()) {
                return ResolvedStreamResult(
                    originalUrl = url,
                    hostKind = StreamHostKind.VOE,
                    hostDisplayName = StreamHostKind.VOE.displayName,
                    title = JsUnpacker.extractHtmlTitle(effectiveResp.body),
                    thumbnailUrl = JsUnpacker.extractHtmlPoster(effectiveResp.body),
                    sources = finalParsed.sources,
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

    private fun resolvePixeldrain(
        url: String,
        scopedHttp: OkHttpClient,
    ): ResolvedStreamResult {
        val fileId = Regex("""pixeldrain\.com/(?:u|api/file)/([A-Za-z0-9]+)""").find(url)?.groupValues?.getOrNull(1)
        if (fileId != null) {
            val infoResp = fetchPage(
                "https://pixeldrain.com/api/file/$fileId/info",
                mapOf("User-Agent" to CHROME_UA),
                scopedHttp,
                allowPrivate = false,
            )
            val parsedInfo = infoResp?.body?.let { body ->
                runCatching { JSONObject(body) }.getOrNull()
            }
            val mime = parsedInfo?.optString("mime_type")?.lowercase().orEmpty()
            val fileName = parsedInfo?.optString("name")?.takeIf { it.isNotBlank() }
            if (StreamSecurityGuard.isDangerousPayloadResponse(mime, fileName, fileName.orEmpty())) {
                return ResolvedStreamResult(
                    originalUrl = url,
                    hostKind = StreamHostKind.PIXELDRAIN,
                    hostDisplayName = StreamHostKind.PIXELDRAIN.displayName,
                    title = fileName,
                    needsBrowserSniff = false,
                    diagnosticMessage = "Blocked unsafe executable/archive file on Pixeldrain ($fileName)",
                )
            }
            return ResolvedStreamResult(
                originalUrl = url,
                hostKind = StreamHostKind.PIXELDRAIN,
                hostDisplayName = StreamHostKind.PIXELDRAIN.displayName,
                title = fileName,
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
            val listResp = fetchPage(
                "https://pixeldrain.com/api/list/$listId",
                mapOf("User-Agent" to CHROME_UA),
                scopedHttp,
                allowPrivate = false,
            )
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

    private fun resolveGoFile(
        url: String,
        scopedHttp: OkHttpClient,
    ): ResolvedStreamResult {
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

        val token = createGoFileGuestToken(scopedHttp)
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
            scopedHttp.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) readBoundedBody(resp.body) else null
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
                        val isSafe = StreamSecurityGuard.isSafeExtractedStreamUrl(link, allowPrivateNetwork = false) &&
                            !StreamSecurityGuard.isDangerousPayloadResponse(mime, name, name)
                        if (isSafe && link.startsWith("http") && ("video" in mime || mime.isEmpty() || name.endsWith(".mp4", true) || name.endsWith(".mkv", true))) {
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
            diagnosticMessage = "GoFile protected folder or non-video content — tap Smart Browser Sniff",
        )
    }

    private fun createGoFileGuestToken(scopedHttp: OkHttpClient): String? {
        val req = Request.Builder()
            .url("https://api.gofile.io/accounts")
            .post(FormBody.Builder().build())
            .header("User-Agent", CHROME_UA)
            .header("Origin", "https://gofile.io")
            .header("Referer", "https://gofile.io/")
            .build()
        return runCatching {
            scopedHttp.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val raw = readBoundedBody(resp.body)
                JSONObject(raw).optJSONObject("data")?.optString("token")?.takeIf { it.isNotBlank() }
            }
        }.getOrNull()
    }

    private fun resolveMediaFire(
        url: String,
        scopedHttp: OkHttpClient,
    ): ResolvedStreamResult {
        val resp = fetchPage(url, buildHtmlHeaders(url), scopedHttp, allowPrivate = false)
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
            // Reject non-video executable MediaFire links explicitly without falling into Sniffer
            val blockedTrap = Regex("""href=["'](https?://download[^"']+\.(?:apk|exe|msi|zip|rar|7z)[^"']*)["']""", RegexOption.IGNORE_CASE)
                .containsMatchIn(resp.body)
            if (blockedTrap) {
                return ResolvedStreamResult(
                    originalUrl = url,
                    hostKind = StreamHostKind.MEDIAFIRE,
                    hostDisplayName = StreamHostKind.MEDIAFIRE.displayName,
                    title = JsUnpacker.extractHtmlTitle(resp.body),
                    needsBrowserSniff = false,
                    diagnosticMessage = "Blocked APK/archive download on MediaFire (not a video stream)",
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

    private fun resolveMp4Upload(
        url: String,
        scopedHttp: OkHttpClient,
        allowPrivate: Boolean,
    ): ResolvedStreamResult {
        val embedUrl = rewritePathPrefix(url, listOf("/v/"), "/embed-")
        val resp = fetchPage(embedUrl, buildHtmlHeaders(embedUrl), scopedHttp, allowPrivate)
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

    private fun resolveGenericWeb(
        url: String,
        scopedHttp: OkHttpClient,
        allowPrivate: Boolean,
    ): ResolvedStreamResult {
        val resp = fetchPage(url, buildHtmlHeaders(url), scopedHttp, allowPrivate)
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

    private fun probeDirectContentType(
        url: String,
        scopedHttp: OkHttpClient,
        allowPrivate: Boolean,
    ): DirectProbeOutcome {
        if (StreamSecurityGuard.inspectRequestUrl(url, blockPrivateNetwork = !allowPrivate).isBlocked) {
            return DirectProbeOutcome.Blocked("Blocked unsafe or restricted URL")
        }
        val req = Request.Builder()
            .url(url)
            .head()
            .header("User-Agent", CHROME_UA)
            .build()
        val resp = runCatching { scopedHttp.newCall(req).execute() }.getOrNull() ?: return DirectProbeOutcome.NotDirectMedia
        resp.use {
            val ct = it.header("Content-Type")?.lowercase().orEmpty()
            val cd = it.header("Content-Disposition")
            val finalUrl = it.request.url.toString()
            if (StreamSecurityGuard.inspectRequestUrl(finalUrl, blockPrivateNetwork = !allowPrivate).isBlocked ||
                StreamSecurityGuard.isDangerousPayloadResponse(ct, cd, finalUrl)
            ) {
                return DirectProbeOutcome.Blocked("Blocked non-video / executable payload redirect")
            }
            val isHls = "mpegurl" in ct || ".m3u8" in finalUrl.lowercase()
            val isDash = "dash+xml" in ct || ".mpd" in finalUrl.lowercase()
            val isVideo = ct.startsWith("video/") || ct.startsWith("audio/") || isHls || isDash
            if (!isVideo && !(ct == "application/octet-stream" && StreamHostDetector.isDirectMediaPath(finalUrl))) {
                return DirectProbeOutcome.NotDirectMedia
            }
            return DirectProbeOutcome.DirectSource(
                ResolvedStreamSource(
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
                ),
            )
        }
    }

    private fun fetchPage(
        url: String,
        headers: Map<String, String>,
        scopedHttp: OkHttpClient,
        allowPrivate: Boolean,
    ): HttpPageResponse? {
        if (StreamSecurityGuard.inspectRequestUrl(url, blockPrivateNetwork = !allowPrivate).isBlocked) {
            return null
        }
        val builder = Request.Builder().url(url).get()
        headers.forEach { (k, v) -> builder.header(k, v) }
        return runCatching {
            scopedHttp.newCall(builder.build()).execute().use { resp ->
                val finalUrl = resp.request.url.toString()
                val ct = resp.header("Content-Type")
                val cd = resp.header("Content-Disposition")
                if (StreamSecurityGuard.inspectRequestUrl(finalUrl, blockPrivateNetwork = !allowPrivate).isBlocked ||
                    StreamSecurityGuard.isDangerousPayloadResponse(ct, cd, finalUrl)
                ) {
                    return@use null
                }
                HttpPageResponse(
                    code = resp.code,
                    finalUrl = finalUrl,
                    body = readBoundedBody(resp.body),
                )
            }
        }.getOrNull()
    }

    private fun postForm(
        url: String,
        params: Map<String, String>,
        headers: Map<String, String>,
        scopedHttp: OkHttpClient,
        allowPrivate: Boolean,
    ): HttpPageResponse? {
        if (StreamSecurityGuard.inspectRequestUrl(url, blockPrivateNetwork = !allowPrivate).isBlocked) {
            return null
        }
        val form = FormBody.Builder().apply {
            params.forEach { (k, v) -> add(k, v) }
        }.build()
        val builder = Request.Builder().url(url).post(form)
        headers.forEach { (k, v) -> builder.header(k, v) }
        return runCatching {
            scopedHttp.newCall(builder.build()).execute().use { resp ->
                val finalUrl = resp.request.url.toString()
                if (StreamSecurityGuard.inspectRequestUrl(finalUrl, blockPrivateNetwork = !allowPrivate).isBlocked ||
                    StreamSecurityGuard.isDangerousPayloadResponse(resp.header("Content-Type"), resp.header("Content-Disposition"), finalUrl)
                ) {
                    return@use null
                }
                HttpPageResponse(
                    code = resp.code,
                    finalUrl = finalUrl,
                    body = readBoundedBody(resp.body),
                )
            }
        }.getOrNull()
    }

    private fun resolveRedirectLocation(
        url: String,
        headers: Map<String, String>,
        scopedNoRedirect: OkHttpClient,
        allowPrivate: Boolean,
    ): String? {
        if (StreamSecurityGuard.inspectRequestUrl(url, blockPrivateNetwork = !allowPrivate).isBlocked) {
            return null
        }
        val headBuilder = Request.Builder().url(url).head()
        headers.forEach { (k, v) -> headBuilder.header(k, v) }
        val headLocation = runCatching {
            scopedNoRedirect.newCall(headBuilder.build()).execute().use { resp ->
                if (resp.code in 300..399) resp.header("Location") else null
            }
        }.getOrNull()
        val chosen = headLocation ?: run {
            val getBuilder = Request.Builder().url(url).get().header("Range", "bytes=0-1")
            headers.forEach { (k, v) -> getBuilder.header(k, v) }
            runCatching {
                scopedNoRedirect.newCall(getBuilder.build()).execute().use { resp ->
                    if (resp.code in 300..399) resp.header("Location") else null
                }
            }.getOrNull()
        } ?: return null
        val target = HostStreamParsers.resolveRelativeOrProtocolUrl(url, chosen)
        return if (StreamSecurityGuard.isSafeExtractedStreamUrl(target, allowPrivateNetwork = allowPrivate)) {
            target
        } else {
            null
        }
    }

    private fun readBoundedBody(body: okhttp3.ResponseBody?, maxBytes: Int = MAX_HTML_BYTES): String {
        if (body == null) return ""
        return runCatching {
            body.byteStream().use { input ->
                val buffer = ByteArray(8192)
                val out = java.io.ByteArrayOutputStream()
                var total = 0
                while (total < maxBytes) {
                    val toRead = minOf(buffer.size, maxBytes - total)
                    val n = input.read(buffer, 0, toRead)
                    if (n <= 0) break
                    out.write(buffer, 0, n)
                    total += n
                }
                out.toString(Charsets.UTF_8.name())
            }
        }.getOrDefault("")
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
        private const val MAX_HTML_BYTES = 2 * 1024 * 1024

        val shared: NetworkStreamHostResolver by lazy { NetworkStreamHostResolver() }

        private fun createEphemeralCookieJar(): CookieJar {
            val cookieStore = ConcurrentHashMap<String, MutableList<Cookie>>()
            return object : CookieJar {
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
            }
        }

        private fun buildDefaultClient(followRedirects: Boolean): OkHttpClient {
            return OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(15, TimeUnit.SECONDS)
                .followRedirects(followRedirects)
                .followSslRedirects(followRedirects)
                .build()
        }
    }
}
