package dev.roxy.kryptonplayer.core.data.network.extractor

import com.google.gson.JsonObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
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

    suspend fun resolve(
        rawUrl: String,
        customHeaders: Map<String, String> = emptyMap(),
        autoResolveHosters: Boolean = true,
    ): ResolvedStreamResult = withContext(Dispatchers.IO) {
        val normalized = StreamHostDetector.normalizeUrl(rawUrl)
        val kind = StreamHostDetector.detectHostKind(normalized)
        val safeCustomHeaders = sanitizeCustomHeaders(customHeaders)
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
            if (!autoResolveHosters && kind != StreamHostKind.GENERIC_WEB) {
                return@withContext ResolvedStreamResult(
                    originalUrl = normalized,
                    hostKind = kind,
                    hostDisplayName = kind.displayName,
                    needsBrowserSniff = false,
                    diagnosticMessage = "Auto-resolve hosters is disabled in Engine settings — enable it or paste a direct stream URL",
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
                headers = safeCustomHeaders,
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
            when (val probe = probeDirectContentType(normalized, scopedHttp, allowPrivateInput, safeCustomHeaders)) {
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
            StreamHostKind.FILEMOON -> resolveFileMoon(normalized, scopedHttp, allowPrivateInput)
            StreamHostKind.VIDARA -> resolveVidara(normalized, scopedHttp, allowPrivateInput)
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

        val headerMergedSources = if (safeCustomHeaders.isEmpty()) {
            rawResult.sources
        } else {
            rawResult.sources.map { src ->
                src.copy(headers = mergeCustomHeaders(src.headers, safeCustomHeaders))
            }
        }

        // Final security + 64-byte magic header + M3U8 manifest validation across every resolved source
        val (safeSources, blockedReason) = verifyAndFilterSourcesInternal(
            sources = headerMergedSources,
            client = scopedHttp,
            allowPrivateNetwork = allowPrivateInput,
        )
        if (headerMergedSources.isNotEmpty() && safeSources.isEmpty()) {
            return@withContext rawResult.copy(
                sources = emptyList(),
                needsBrowserSniff = false,
                diagnosticMessage = blockedReason ?: "Blocked suspicious stream redirect (non-video or unsafe file)",
            )
        }
        rawResult.copy(sources = safeSources)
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

        // CloudStream LuluStream.kt: try direct POST /dl (`op=embed`) first if we have a file_code
        val origin = StreamHostDetector.extractOrigin(url)
        val fileCode = Regex("""/(?:e|d|f|v)/([A-Za-z0-9]+)""").find(url)?.groupValues?.getOrNull(1)
            ?: url.substringBefore("?").substringBefore("#").trimEnd('/').substringAfterLast("/")
                .takeIf { it.isNotBlank() && !it.contains('.') }
        if (origin.isNotBlank() && fileCode != null) {
            val dlResp = postForm(
                url = "$origin/dl",
                params = mapOf(
                    "op" to "embed",
                    "file_code" to fileCode,
                    "auto" to "1",
                    "referer" to "$origin/",
                ),
                headers = buildHtmlHeaders("$origin/"),
                scopedHttp = scopedHttp,
                allowPrivate = allowPrivate,
            )
            if (dlResp != null && dlResp.body.isNotBlank()) {
                if (JsUnpacker.looksLikeCloudflareChallenge(dlResp.code, dlResp.body)) {
                    cloudflareBlocked = true
                } else {
                    lastTitle = lastTitle ?: JsUnpacker.extractHtmlTitle(dlResp.body)
                    lastThumb = lastThumb ?: JsUnpacker.extractHtmlPoster(dlResp.body)
                    val dlBundle = HostStreamParsers.parseStandardPackedOrEmbedHtml(
                        pageUrl = dlResp.finalUrl,
                        html = dlResp.body,
                        headers = buildPlaybackHeaders("$origin/"),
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
            needsBrowserSniff = false,
            diagnosticMessage = if (cloudflareBlocked) {
                "LuluStream blocked direct HTTP access (Cloudflare challenge) — try a mirror link"
            } else {
                "No direct LuluStream source found — the file may be removed or protected"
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
            needsBrowserSniff = false,
            diagnosticMessage = if (cloudflareBlocked) {
                "Streamtape blocked direct HTTP access (Cloudflare challenge) — try a mirror link"
            } else {
                "Could not extract Streamtape direct MP4 link — file may be deleted or changed"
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
                needsBrowserSniff = false,
                diagnosticMessage = "DoodStream blocked direct HTTP access (Cloudflare challenge) — try a mirror link",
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
            needsBrowserSniff = false,
            diagnosticMessage = "Could not extract DoodStream pass_md5 link — try a mirror or check if removed",
        )
    }

    /**
     * CloudStream Vidara.kt + Decryptor vidara.js:
     * `POST $origin/api/stream` with JSON `{"filecode": "<id>", "device": "web"}` (fallback `"desktop"`).
     */
    private fun resolveVidara(
        url: String,
        scopedHttp: OkHttpClient,
        allowPrivate: Boolean,
    ): ResolvedStreamResult {
        val origin = StreamHostDetector.extractOrigin(url).ifBlank { "https://vidara.to" }
        val fileCode = HostStreamParsers.extractVidaraFileCode(url)
        if (fileCode.isNullOrBlank()) {
            return ResolvedStreamResult(
                originalUrl = url,
                hostKind = StreamHostKind.VIDARA,
                hostDisplayName = StreamHostKind.VIDARA.displayName,
                needsBrowserSniff = false,
                diagnosticMessage = "Could not parse Vidara filecode from URL",
            )
        }

        val apiUrl = "$origin/api/stream"
        val apiHeaders = buildMap {
            put("User-Agent", CHROME_UA)
            put("Referer", "$origin/")
            put("Origin", origin)
            put("Accept", "application/json")
            put("X-Requested-With", "XMLHttpRequest")
        }
        var lastStatus: Int? = null
        var cloudflareBlocked = false

        for (device in listOf("web", "desktop")) {
            val payload = JsonObject().apply {
                addProperty("filecode", fileCode)
                addProperty("device", device)
            }.toString()
            val resp = postJson(apiUrl, payload, apiHeaders, scopedHttp, allowPrivate) ?: continue
            lastStatus = resp.code
            if (JsUnpacker.looksLikeCloudflareChallenge(resp.code, resp.body)) {
                cloudflareBlocked = true
                continue
            }
            if (resp.code in 200..299 && resp.body.isNotBlank()) {
                val parsed = HostStreamParsers.parseVidaraJson(
                    pageUrl = url,
                    jsonBody = resp.body,
                    headers = buildPlaybackHeaders("$origin/"),
                )
                if (parsed != null && parsed.sources.isNotEmpty()) {
                    return ResolvedStreamResult(
                        originalUrl = url,
                        hostKind = StreamHostKind.VIDARA,
                        hostDisplayName = StreamHostKind.VIDARA.displayName,
                        title = parsed.title,
                        thumbnailUrl = parsed.thumbnailUrl,
                        sources = parsed.sources,
                        subtitles = parsed.subtitles,
                    )
                }
            }
        }

        return ResolvedStreamResult(
            originalUrl = url,
            hostKind = StreamHostKind.VIDARA,
            hostDisplayName = StreamHostKind.VIDARA.displayName,
            needsBrowserSniff = false,
            diagnosticMessage = when {
                cloudflareBlocked -> "Vidara blocked direct API access (Cloudflare challenge) — try a mirror link"
                lastStatus != null -> "Vidara API returned no playable stream (HTTP $lastStatus)"
                else -> "Could not reach Vidara stream API — check connection or try a mirror link"
            },
        )
    }

    /**
     * CloudStream Filemoon.kt: uses Firefox 137 UA + Sec-Fetch iframe navigation headers and
     * follows embedded iframe src with Accept-Language before Dean Edwards unpacking.
     */
    private fun resolveFileMoon(
        url: String,
        scopedHttp: OkHttpClient,
        allowPrivate: Boolean,
    ): ResolvedStreamResult {
        val fmHeaders = mapOf(
            "Referer" to url,
            "Sec-Fetch-Dest" to "iframe",
            "Sec-Fetch-Mode" to "navigate",
            "Sec-Fetch-Site" to "cross-site",
            "User-Agent" to FIREFOX_137_UA,
        )
        val resp = fetchPage(url, fmHeaders, scopedHttp, allowPrivate)
        if (resp == null || JsUnpacker.looksLikeCloudflareChallenge(resp.code, resp.body)) {
            return ResolvedStreamResult(
                originalUrl = url,
                hostKind = StreamHostKind.FILEMOON,
                hostDisplayName = StreamHostKind.FILEMOON.displayName,
                needsBrowserSniff = false,
                diagnosticMessage = "FileMoon blocked direct HTTP fetch (Cloudflare/mirror issue) — try a mirror link",
            )
        }

        val title = JsUnpacker.extractHtmlTitle(resp.body)
        val thumb = JsUnpacker.extractHtmlPoster(resp.body)
        val initialBundle = HostStreamParsers.parseStandardPackedOrEmbedHtml(
            pageUrl = resp.finalUrl,
            html = resp.body,
            headers = fmHeaders,
            hostLabelPrefix = StreamHostKind.FILEMOON.displayName,
        )

        if (initialBundle.iframeCandidates.isNotEmpty()) {
            val iframeHeaders = fmHeaders + ("Accept-Language" to "en-US,en;q=0.5")
            for (iframeUrl in initialBundle.iframeCandidates.take(2)) {
                val iframeResp = fetchPage(iframeUrl, iframeHeaders, scopedHttp, allowPrivate) ?: continue
                if (JsUnpacker.looksLikeCloudflareChallenge(iframeResp.code, iframeResp.body)) continue
                val iframeBundle = HostStreamParsers.parseStandardPackedOrEmbedHtml(
                    pageUrl = iframeResp.finalUrl,
                    html = iframeResp.body,
                    headers = buildMap {
                        put("User-Agent", FIREFOX_137_UA)
                        put("Referer", iframeResp.finalUrl)
                        StreamHostDetector.extractOrigin(iframeResp.finalUrl)
                            .takeIf { it.isNotBlank() }
                            ?.let { put("Origin", it) }
                    },
                    hostLabelPrefix = StreamHostKind.FILEMOON.displayName,
                )
                if (iframeBundle.sources.isNotEmpty()) {
                    return ResolvedStreamResult(
                        originalUrl = url,
                        hostKind = StreamHostKind.FILEMOON,
                        hostDisplayName = StreamHostKind.FILEMOON.displayName,
                        title = title ?: JsUnpacker.extractHtmlTitle(iframeResp.body),
                        thumbnailUrl = thumb ?: JsUnpacker.extractHtmlPoster(iframeResp.body),
                        sources = iframeBundle.sources,
                        subtitles = iframeBundle.subtitles,
                    )
                }
            }
        }

        if (initialBundle.sources.isNotEmpty()) {
            return ResolvedStreamResult(
                originalUrl = url,
                hostKind = StreamHostKind.FILEMOON,
                hostDisplayName = StreamHostKind.FILEMOON.displayName,
                title = title,
                thumbnailUrl = thumb,
                sources = initialBundle.sources,
                subtitles = initialBundle.subtitles,
            )
        }

        return ResolvedStreamResult(
            originalUrl = url,
            hostKind = StreamHostKind.FILEMOON,
            hostDisplayName = StreamHostKind.FILEMOON.displayName,
            title = title,
            thumbnailUrl = thumb,
            needsBrowserSniff = false,
            diagnosticMessage = "FileMoon did not expose a direct unpacked HLS/MP4 source",
        )
    }

    private fun resolveEmbedHost(
        url: String,
        kind: StreamHostKind,
        scopedHttp: OkHttpClient,
        allowPrivate: Boolean,
    ): ResolvedStreamResult {
        val origin = StreamHostDetector.extractOrigin(url)
        val candidates = buildList {
            val normalized = when (kind) {
                StreamHostKind.VIDHIDE -> rewritePathPrefix(url, listOf("/d/", "/download/", "/file/", "/f/"), "/v/")
                StreamHostKind.STREAMWISH -> when {
                    "/f/" in url && origin.isNotBlank() -> "$origin/${url.substringAfter("/f/")}"
                    "/e/" in url && origin.isNotBlank() -> "$origin/${url.substringAfter("/e/")}"
                    else -> url
                }
                else -> url
            }
            add(normalized)
            if (normalized != url) add(url)
        }

        var lastTitle: String? = null
        var lastThumb: String? = null
        var cloudflareBlocked = false

        val corsPlayHeaders: (String) -> Map<String, String> = { finalUrl ->
            val finalOrigin = StreamHostDetector.extractOrigin(finalUrl)
            buildMap {
                put("User-Agent", CHROME_UA)
                put("Accept", "*/*")
                put("Sec-Fetch-Dest", "empty")
                put("Sec-Fetch-Mode", "cors")
                put("Sec-Fetch-Site", "cross-site")
                put("Referer", if (finalOrigin.isNotBlank()) "$finalOrigin/" else finalUrl)
                if (finalOrigin.isNotBlank()) put("Origin", finalOrigin)
            }
        }

        for (candidate in candidates) {
            val resp = fetchPage(candidate, buildHtmlHeaders(candidate), scopedHttp, allowPrivate) ?: continue
            if (JsUnpacker.looksLikeCloudflareChallenge(resp.code, resp.body)) {
                cloudflareBlocked = true
                continue
            }

            val title = JsUnpacker.extractHtmlTitle(resp.body)
            val thumb = JsUnpacker.extractHtmlPoster(resp.body)
            lastTitle = lastTitle ?: title
            lastThumb = lastThumb ?: thumb
            val playHeaders = if (kind == StreamHostKind.VIDHIDE || kind == StreamHostKind.STREAMWISH) {
                corsPlayHeaders(resp.finalUrl)
            } else {
                buildPlaybackHeaders(resp.finalUrl)
            }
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
                if (JsUnpacker.looksLikeCloudflareChallenge(iframeResp.code, iframeResp.body)) {
                    cloudflareBlocked = true
                    continue
                }
                val iframeHeaders = if (kind == StreamHostKind.VIDHIDE || kind == StreamHostKind.STREAMWISH) {
                    corsPlayHeaders(iframeResp.finalUrl)
                } else {
                    buildPlaybackHeaders(iframeResp.finalUrl)
                }
                val iframeBundle = HostStreamParsers.parseStandardPackedOrEmbedHtml(
                    pageUrl = iframeResp.finalUrl,
                    html = iframeResp.body,
                    headers = iframeHeaders,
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
        }

        return ResolvedStreamResult(
            originalUrl = url,
            hostKind = kind,
            hostDisplayName = kind.displayName,
            title = lastTitle,
            thumbnailUrl = lastThumb,
            needsBrowserSniff = false,
            diagnosticMessage = if (cloudflareBlocked) {
                "${kind.displayName} blocked direct HTTP access (Cloudflare challenge) — try a mirror link"
            } else {
                "${kind.displayName} did not return a playable direct stream"
            },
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
            needsBrowserSniff = false,
            diagnosticMessage = "MixDrop did not expose a direct MP4 URL (challenge or removed file)",
        )
    }

    private fun resolveVoe(
        url: String,
        scopedHttp: OkHttpClient,
        allowPrivate: Boolean,
    ): ResolvedStreamResult {
        var currentUrl = url
        var refererUrl = url
        var lastResp: HttpPageResponse? = null

        repeat(3) {
            val resp = fetchPage(currentUrl, buildHtmlHeaders(refererUrl), scopedHttp, allowPrivate) ?: return@repeat
            lastResp = resp
            val parsed = HostStreamParsers.parseVoeHtml(
                resp.finalUrl,
                resp.body,
                buildPlaybackHeaders(resp.finalUrl),
            )
            if (parsed.sources.isNotEmpty()) {
                return ResolvedStreamResult(
                    originalUrl = url,
                    hostKind = StreamHostKind.VOE,
                    hostDisplayName = StreamHostKind.VOE.displayName,
                    title = JsUnpacker.extractHtmlTitle(resp.body),
                    thumbnailUrl = JsUnpacker.extractHtmlPoster(resp.body),
                    sources = parsed.sources,
                )
            }
            val nextUrl = parsed.redirectUrl ?: return@repeat
            if (nextUrl == currentUrl) return@repeat
            refererUrl = resp.finalUrl
            currentUrl = nextUrl
        }

        val cloudflareBlocked = lastResp?.let { JsUnpacker.looksLikeCloudflareChallenge(it.code, it.body) } == true
        return ResolvedStreamResult(
            originalUrl = url,
            hostKind = StreamHostKind.VOE,
            hostDisplayName = StreamHostKind.VOE.displayName,
            needsBrowserSniff = false,
            diagnosticMessage = if (cloudflareBlocked) {
                "VOE blocked direct HTTP access (Cloudflare challenge) — try a mirror link"
            } else {
                "Could not decode VOE obfuscated stream payload"
            },
        )
    }

    private fun resolvePixeldrain(
        url: String,
        scopedHttp: OkHttpClient,
    ): ResolvedStreamResult {
        val fileMatch = Regex("""pixeldrain\.(com|dev)/(?:u|api/file)/([A-Za-z0-9]+)""").find(url)
        if (fileMatch != null) {
            val baseOrigin = "https://pixeldrain.${fileMatch.groupValues[1]}"
            val fileId = fileMatch.groupValues[2]
            val infoResp = fetchPage(
                "$baseOrigin/api/file/$fileId/info",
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
                thumbnailUrl = "$baseOrigin/api/file/$fileId/thumbnail",
                sources = listOf(
                    ResolvedStreamSource(
                        url = "$baseOrigin/api/file/$fileId?download",
                        label = "Pixeldrain • Direct Original",
                        qualityLabel = "Original",
                        isHls = false,
                        headers = mapOf(
                            "User-Agent" to CHROME_UA,
                            "Referer" to url,
                        ),
                    ),
                ),
            )
        }

        val listMatch = Regex("""pixeldrain\.(com|dev)/l/([A-Za-z0-9]+)""").find(url)
        if (listMatch != null) {
            val baseOrigin = "https://pixeldrain.${listMatch.groupValues[1]}"
            val listId = listMatch.groupValues[2]
            val listResp = fetchPage(
                "$baseOrigin/api/list/$listId",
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
                                        url = "$baseOrigin/api/file/$id?download",
                                        label = name,
                                        qualityLabel = "File ${i + 1}",
                                        headers = mapOf(
                                            "User-Agent" to CHROME_UA,
                                            "Referer" to url,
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
            needsBrowserSniff = false,
            diagnosticMessage = "Could not read Pixeldrain link — verify the file ID or try again",
        )
    }

    private fun resolveGoFile(
        url: String,
        scopedHttp: OkHttpClient,
    ): ResolvedStreamResult {
        val contentId = HostStreamParsers.extractGoFileContentId(url)
        if (contentId == null) {
            return ResolvedStreamResult(
                originalUrl = url,
                hostKind = StreamHostKind.GOFILE,
                hostDisplayName = StreamHostKind.GOFILE.displayName,
                needsBrowserSniff = false,
                diagnosticMessage = "Invalid GoFile folder URL (expected /d/<id> or ?c=<id>)",
            )
        }

        val token = createGoFileGuestToken(scopedHttp)
        if (token.isNullOrBlank()) {
            return ResolvedStreamResult(
                originalUrl = url,
                hostKind = StreamHostKind.GOFILE,
                hostDisplayName = StreamHostKind.GOFILE.displayName,
                needsBrowserSniff = false,
                diagnosticMessage = "GoFile guest token API failed or rate-limited — try again shortly",
            )
        }

        // CloudStream Gofile.kt: dynamically fetch current X-Website-Token (`appdata.wt`) from config.js
        val websiteToken = fetchGoFileWebsiteToken(scopedHttp)
        val reqBuilder = Request.Builder()
            .url("https://api.gofile.io/contents/$contentId?contentFilter=&page=1&pageSize=1000&sortField=name&sortDirection=1")
            .header("User-Agent", CHROME_UA)
            .header("Authorization", "Bearer $token")
            .header("Origin", "https://gofile.io")
            .header("Referer", "https://gofile.io/")
        if (!websiteToken.isNullOrBlank()) {
            reqBuilder.header("X-Website-Token", websiteToken)
        }

        val body = runCatching {
            scopedHttp.newCall(reqBuilder.build()).execute().use { resp ->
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
                        val type = child.optString("type")
                        if (type.isNotBlank() && type != "file") return@forEach
                        val link = child.optString("link")
                        val name = child.optString("name").ifBlank { "GoFile Video" }
                        val sizeBytes = child.optLong("size", 0L)
                        val mime = child.optString("mimetype").lowercase()
                        val isSafe = StreamSecurityGuard.isSafeExtractedStreamUrl(link, allowPrivateNetwork = false) &&
                            !StreamSecurityGuard.isDangerousPayloadResponse(mime, name, name)
                        if (isSafe && link.startsWith("http") && ("video" in mime || mime.isEmpty() || name.endsWith(".mp4", true) || name.endsWith(".mkv", true))) {
                            val qualityHint = Regex("""(\d{3,4}[pP])""").find(name)?.groupValues?.getOrNull(1) ?: "Direct"
                            val sizeSuffix = if (sizeBytes > 0L) " [${formatBytes(sizeBytes)}]" else ""
                            sources.add(
                                ResolvedStreamSource(
                                    url = link,
                                    label = "$name$sizeSuffix",
                                    qualityLabel = qualityHint,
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
            needsBrowserSniff = false,
            diagnosticMessage = if (websiteToken.isNullOrBlank()) {
                "GoFile website token unavailable — try again later"
            } else {
                "GoFile folder is private, expired, or contains no playable videos"
            },
        )
    }

    private fun fetchGoFileWebsiteToken(scopedHttp: OkHttpClient): String? {
        val resp = fetchPage(
            url = "https://gofile.io/dist/js/config.js",
            headers = mapOf(
                "User-Agent" to CHROME_UA,
                "Referer" to "https://gofile.io/",
            ),
            scopedHttp = scopedHttp,
            allowPrivate = false,
        ) ?: return null
        return HostStreamParsers.parseGoFileConfigWebsiteToken(resp.body)
    }

    private fun formatBytes(bytes: Long): String {
        val mb = 1024.0 * 1024.0
        val gb = mb * 1024.0
        return if (bytes >= gb) {
            String.format(java.util.Locale.US, "%.2f GB", bytes / gb)
        } else {
            String.format(java.util.Locale.US, "%.1f MB", bytes / mb)
        }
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
            needsBrowserSniff = false,
            diagnosticMessage = "Could not extract MediaFire direct video link",
        )
    }

    private fun resolveMp4Upload(
        url: String,
        scopedHttp: OkHttpClient,
        allowPrivate: Boolean,
    ): ResolvedStreamResult {
        val embedUrl = HostStreamParsers.normalizeMp4UploadEmbedUrl(url)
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
            needsBrowserSniff = false,
            diagnosticMessage = "Could not extract Mp4Upload direct MP4 source",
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
                needsBrowserSniff = false,
                diagnosticMessage = "Page blocked direct HTTP fetch (Cloudflare or network error)",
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
            needsBrowserSniff = false,
            diagnosticMessage = "No supported direct video source found on this page",
        )
    }

    private fun probeDirectContentType(
        url: String,
        scopedHttp: OkHttpClient,
        allowPrivate: Boolean,
        customHeaders: Map<String, String> = emptyMap(),
    ): DirectProbeOutcome {
        if (StreamSecurityGuard.inspectRequestUrl(url, blockPrivateNetwork = !allowPrivate).isBlocked) {
            return DirectProbeOutcome.Blocked("Blocked unsafe or restricted URL")
        }
        val requestHeaders = mergeCustomHeaders(mapOf("User-Agent" to CHROME_UA), customHeaders)
        val reqBuilder = Request.Builder().url(url).head()
        requestHeaders.forEach { (k, v) -> reqBuilder.header(k, v) }
        val req = reqBuilder.build()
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
                    headers = requestHeaders,
                ),
            )
        }
    }

    private fun sanitizeCustomHeaders(raw: Map<String, String>): Map<String, String> {
        if (raw.isEmpty()) return emptyMap()
        val allowed = setOf("referer", "referrer", "user-agent", "origin", "cookie")
        val result = linkedMapOf<String, String>()
        raw.forEach { (rawKey, rawVal) ->
            val keyLower = rawKey.trim().lowercase()
            if (keyLower in allowed) {
                val cleanVal = rawVal.replace("\r", "").replace("\n", "").trim()
                if (cleanVal.isNotEmpty()) {
                    val canonicalKey = when (keyLower) {
                        "referer", "referrer" -> "Referer"
                        "user-agent" -> "User-Agent"
                        "origin" -> "Origin"
                        "cookie" -> "Cookie"
                        else -> rawKey.trim()
                    }
                    result[canonicalKey] = cleanVal
                }
            }
        }
        return result
    }

    private fun mergeCustomHeaders(
        base: Map<String, String>,
        overrides: Map<String, String>,
    ): Map<String, String> {
        if (overrides.isEmpty()) return base
        val merged = linkedMapOf<String, String>()
        base.forEach { (k, v) -> merged[k] = v }
        overrides.forEach { (overrideKey, overrideVal) ->
            val existingKeys = merged.keys.filter { it.equals(overrideKey, ignoreCase = true) }
            existingKeys.forEach { merged.remove(it) }
            merged[overrideKey] = overrideVal
        }
        return merged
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

    private fun postJson(
        url: String,
        jsonBody: String,
        headers: Map<String, String>,
        scopedHttp: OkHttpClient,
        allowPrivate: Boolean,
    ): HttpPageResponse? {
        if (StreamSecurityGuard.inspectRequestUrl(url, blockPrivateNetwork = !allowPrivate).isBlocked) {
            return null
        }
        val body = jsonBody.toRequestBody("application/json; charset=utf-8".toMediaType())
        val builder = Request.Builder().url(url).post(body)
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
        const val FIREFOX_137_UA =
            "Mozilla/5.0 (X11; Linux x86_64; rv:137.0) Gecko/20100101 Firefox/137.0"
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
