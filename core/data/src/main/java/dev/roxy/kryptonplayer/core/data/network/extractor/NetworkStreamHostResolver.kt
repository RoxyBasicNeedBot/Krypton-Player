package dev.roxy.kryptonplayer.core.data.network.extractor

import com.google.gson.JsonObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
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
        enableMirrorRace: Boolean = true,
    ): ResolvedStreamResult = withContext(Dispatchers.IO) {
        val normalized = StreamHostDetector.normalizeUrl(rawUrl)
        val kind = StreamHostDetector.detectHostKind(normalized)
        if (kind != StreamHostKind.DIRECT && DynamicHostRegistry.isHostBlocked(StreamHostDetector.extractHost(normalized))) {
            return@withContext ResolvedStreamResult(
                originalUrl = normalized,
                hostKind = kind,
                hostDisplayName = kind.displayName,
                needsBrowserSniff = false,
                diagnosticMessage = "Blocked host from dynamic alias blocklist",
            )
        }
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
            StreamHostKind.GOOGLE_DRIVE -> resolveGoogleDrive(normalized, scopedHttp, allowPrivateInput)
            StreamHostKind.DROPBOX -> resolveDropbox(normalized)
            StreamHostKind.ARCHIVE_ORG -> resolveArchiveOrg(normalized, scopedHttp, allowPrivateInput)
            StreamHostKind.OKRU -> resolveOkRu(normalized, scopedHttp, allowPrivateInput)
            StreamHostKind.VK -> resolveVk(normalized, scopedHttp, allowPrivateInput)
            StreamHostKind.MAILRU -> resolveMailRu(normalized, scopedHttp, allowPrivateInput)
            StreamHostKind.VIDMOLY -> resolveEmbedHost(normalized, StreamHostKind.VIDMOLY, scopedHttp, allowPrivateInput)
            StreamHostKind.UQLOAD -> resolveUqload(normalized, scopedHttp, allowPrivateInput)
            StreamHostKind.SENDVID -> resolveSendvid(normalized, scopedHttp, allowPrivateInput)
            StreamHostKind.YOURUPLOAD -> resolveYourUpload(normalized, scopedHttp, allowPrivateInput)
            StreamHostKind.FIRELOAD -> resolveFireload(normalized, scopedHttp, scopedNoRedirect, allowPrivateInput)
            StreamHostKind.HEXLOAD -> resolveHexload(normalized, scopedHttp, allowPrivateInput)
            StreamHostKind.ONECLOUDFILE -> resolveOneCloudFile(normalized, scopedHttp, allowPrivateInput)
            StreamHostKind.RPMSTREAM -> resolveRpmStream(normalized, scopedHttp, allowPrivateInput)
            StreamHostKind.SAVEFILES -> resolveSavefiles(normalized, scopedHttp, allowPrivateInput)
            StreamHostKind.VIMEOS -> resolveVimeos(normalized, scopedHttp, allowPrivateInput)
            StreamHostKind.INSTAGRAM -> resolveInstagram(normalized, scopedHttp, allowPrivateInput)
            StreamHostKind.TIKTOK -> resolveTikTok(normalized, scopedHttp, allowPrivateInput)
            StreamHostKind.TWITTER -> resolveTwitter(normalized, scopedHttp, allowPrivateInput)
            StreamHostKind.FACEBOOK -> resolveFacebook(normalized, scopedHttp, scopedNoRedirect, allowPrivateInput)
            StreamHostKind.REDDIT -> resolveReddit(normalized, scopedHttp, allowPrivateInput)
            StreamHostKind.DAILYMOTION -> resolveDailymotion(normalized, scopedHttp, allowPrivateInput)
            StreamHostKind.VIMEO -> resolveVimeo(normalized, scopedHttp, allowPrivateInput)
            StreamHostKind.BILIBILI -> resolveBilibili(normalized, scopedHttp, allowPrivateInput)
            StreamHostKind.TWITCH -> resolveTwitch(normalized, scopedHttp, allowPrivateInput)
            StreamHostKind.STREAMABLE -> resolveStreamable(normalized, scopedHttp, allowPrivateInput)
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
        val rankedSources = if (enableMirrorRace && safeSources.size > 1) {
            MirrorHealthRacer.raceAndRank(
                sources = safeSources,
                client = scopedHttp,
                allowPrivateNetwork = allowPrivateInput,
            )
        } else {
            safeSources
        }
        rawResult.copy(sources = rankedSources)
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
            ?: Regex("""/(?:embed-)?([A-Za-z0-9]+)(?:\.html)?$""")
                .find(url.substringBefore("?").substringBefore("#").trimEnd('/'))
                ?.groupValues?.getOrNull(1)
                ?.takeIf { it.isNotBlank() && it.length >= 4 && !it.contains('.') }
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
                val dlOrigin = StreamHostDetector.extractOrigin(resp.finalUrl)
                val dlUrl = if (dlOrigin.isNotBlank()) "$dlOrigin/dl" else null
                val dlResp = dlUrl?.let { postForm(it, bundle.xfsFormParams, buildHtmlHeaders(resp.finalUrl), scopedHttp, allowPrivate) }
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
        val origin = StreamHostDetector.extractOrigin(url).ifBlank { "https://streamtape.com" }
        val mediaId = Regex("""/(?:e|v)/([0-9A-Za-z]+)""").find(url)?.groupValues?.getOrNull(1)
        // Prefer /e/{id} first (matching ResolveURL streamtape.py), then /v/{id} and original URL.
        val normalizedCandidates = buildList {
            if (mediaId != null) {
                add("$origin/e/$mediaId")
                add("$origin/v/$mediaId")
            } else {
                add(rewritePathPrefix(url, listOf("/v/"), "/e/"))
                add(rewritePathPrefix(url, listOf("/e/"), "/v/"))
            }
            add(url)
        }.distinct()

        var lastTitle: String? = null
        var lastThumb: String? = null
        var cloudflareBlocked = false

        for (candidate in normalizedCandidates) {
            val candidateOrigin = StreamHostDetector.extractOrigin(candidate).ifBlank { origin }
            val pageHeaders = buildHtmlHeaders(candidate, refererOverride = "$candidateOrigin/")
            val resp = fetchPage(candidate, pageHeaders, scopedHttp, allowPrivate) ?: continue
            if (JsUnpacker.looksLikeCloudflareChallenge(resp.code, resp.body)) {
                cloudflareBlocked = true
                continue
            }
            lastTitle = lastTitle ?: JsUnpacker.extractHtmlTitle(resp.body)
            lastThumb = lastThumb ?: JsUnpacker.extractHtmlPoster(resp.body)

            val finalOrigin = StreamHostDetector.extractOrigin(resp.finalUrl).ifBlank { candidateOrigin }
            val rawTokenUrl = JsUnpacker.extractStreamtapeUrl(resp.body, pageOrigin = finalOrigin) ?: continue
            val playHeaders = mapOf(
                "User-Agent" to CHROME_UA,
                "Referer" to resp.finalUrl,
            )
            val finalCdnUrl = resolveRedirectLocation(rawTokenUrl, playHeaders, scopedNoRedirect, allowPrivate) ?: rawTokenUrl
            val subtitles = HostStreamParsers.extractHtmlCaptionTracks(resp.finalUrl, resp.body)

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
                subtitles = subtitles,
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
        val mediaId = Regex("""/(?:d|e|f)/([0-9A-Za-z]+)""").find(url)?.groupValues?.getOrNull(1)
            ?: url.substringBefore("?").substringBefore("#").trimEnd('/').substringAfterLast("/")
                .takeIf { it.isNotBlank() && it.all(Char::isLetterOrDigit) }
        val inputHost = StreamHostDetector.extractHost(url)
        val canonicalHosts = listOf("playmogo.com", "myvidplay.com", "doodstream.com")
        // Try the supplied URL first (preserving working mirrors), then ResolveURL/MoonGetter live canonical hosts.
        val entryCandidates = buildList {
            add(rewritePathPrefix(url, listOf("/f/"), "/e/"))
            if (mediaId != null) {
                for (host in canonicalHosts) {
                    if (!host.equals(inputHost, ignoreCase = true)) {
                        val pathPrefix = if (host == "playmogo.com") "/d/" else "/e/"
                        add("https://$host$pathPrefix$mediaId")
                    }
                }
            }
        }.distinct()

        var lastTitle: String? = null
        var lastThumb: String? = null
        var cloudflareBlocked = false
        var lastStatus: Int? = null

        for (candidate in entryCandidates) {
            val candidateOrigin = StreamHostDetector.extractOrigin(candidate)
            val entryHeaders = buildHtmlHeaders(
                candidate,
                refererOverride = if (candidateOrigin.isNotBlank()) "$candidateOrigin/" else candidate,
            )
            val resp = fetchPage(candidate, entryHeaders, scopedHttp, allowPrivate) ?: continue
            lastStatus = resp.code
            if (JsUnpacker.looksLikeCloudflareChallenge(resp.code, resp.body)) {
                cloudflareBlocked = true
                continue
            }
            if (resp.code !in 200..299 || resp.body.isBlank()) continue

            lastTitle = lastTitle ?: JsUnpacker.extractHtmlTitle(resp.body)
            lastThumb = lastThumb ?: JsUnpacker.extractHtmlPoster(resp.body)

            var effectiveRefererUrl = resp.finalUrl
            var intermediate = HostStreamParsers.parseDoodStreamMetadata(resp.finalUrl, resp.body)

            if (intermediate == null) {
                val redirectedOrigin = StreamHostDetector.extractOrigin(resp.finalUrl)
                val followUpUrls = buildList {
                    Regex("""<iframe[^>]+src=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
                        .findAll(resp.body)
                        .map { HostStreamParsers.resolveRelativeOrProtocolUrl(resp.finalUrl, JsUnpacker.cleanExtractedUrl(it.groupValues[1])) }
                        .filter { src ->
                            src.startsWith("http") &&
                                src != resp.finalUrl &&
                                !StreamSecurityGuard.inspectRequestUrl(src, blockPrivateNetwork = !allowPrivate).isBlocked
                        }
                        .take(2)
                        .forEach(::add)
                    if ("/d/" in resp.finalUrl) {
                        add(rewritePathPrefix(resp.finalUrl, listOf("/d/"), "/e/"))
                    } else if (mediaId != null && redirectedOrigin.isNotBlank()) {
                        val embedVariant = "$redirectedOrigin/e/$mediaId"
                        if (embedVariant != resp.finalUrl) add(embedVariant)
                    }
                }.distinct()

                for (followUrl in followUpUrls) {
                    val followResp = fetchPage(followUrl, buildHtmlHeaders(resp.finalUrl), scopedHttp, allowPrivate) ?: continue
                    lastStatus = followResp.code
                    if (JsUnpacker.looksLikeCloudflareChallenge(followResp.code, followResp.body)) {
                        cloudflareBlocked = true
                        continue
                    }
                    if (followResp.code !in 200..299 || followResp.body.isBlank()) continue
                    lastTitle = lastTitle ?: JsUnpacker.extractHtmlTitle(followResp.body)
                    lastThumb = lastThumb ?: JsUnpacker.extractHtmlPoster(followResp.body)
                    val parsed = HostStreamParsers.parseDoodStreamMetadata(followResp.finalUrl, followResp.body)
                    if (parsed != null) {
                        effectiveRefererUrl = followResp.finalUrl
                        intermediate = parsed
                        break
                    }
                }
            }

            if (intermediate == null) continue

            val passHeaders = buildHtmlHeaders(effectiveRefererUrl) + ("X-Requested-With" to "XMLHttpRequest")
            val passResp = fetchPage(intermediate.passMd5Url, passHeaders, scopedHttp, allowPrivate) ?: continue
            lastStatus = passResp.code
            if (JsUnpacker.looksLikeCloudflareChallenge(passResp.code, passResp.body)) {
                cloudflareBlocked = true
                continue
            }
            if (passResp.code !in 200..299) continue

            val nowMs = System.currentTimeMillis()
            val expiryValue = if (intermediate.usesSecondsExpiry) nowMs / 1000L else nowMs
            val finalUrl = HostStreamParsers.buildDoodFinalUrl(
                passMd5Prefix = passResp.body,
                token = intermediate.token,
                randomSuffix = randomAlphaNum(10),
                expiryMs = expiryValue,
                rawQuerySuffix = intermediate.rawQuerySuffix,
            ) ?: continue

            val titleQuality = Regex("""\b(\d{3,4}[pP])\b""")
                .find(lastTitle.orEmpty())
                ?.groupValues?.getOrNull(1)
                ?.lowercase()
            val resolvedQuality = intermediate.qualityLabel ?: titleQuality
            val quality = resolvedQuality ?: "HD MP4"
            return ResolvedStreamResult(
                originalUrl = url,
                hostKind = StreamHostKind.DOODSTREAM,
                hostDisplayName = StreamHostKind.DOODSTREAM.displayName,
                title = lastTitle,
                thumbnailUrl = lastThumb,
                sources = listOf(
                    ResolvedStreamSource(
                        url = finalUrl,
                        label = "DoodStream • ${if (resolvedQuality != null) "$resolvedQuality MP4" else "Direct MP4"}",
                        qualityLabel = quality,
                        isHls = ".m3u8" in finalUrl.lowercase(),
                        headers = buildPlaybackHeaders(effectiveRefererUrl),
                    ),
                ),
                subtitles = intermediate.subtitles,
            )
        }

        return ResolvedStreamResult(
            originalUrl = url,
            hostKind = StreamHostKind.DOODSTREAM,
            hostDisplayName = StreamHostKind.DOODSTREAM.displayName,
            title = lastTitle,
            thumbnailUrl = lastThumb,
            needsBrowserSniff = false,
            diagnosticMessage = when {
                cloudflareBlocked -> "DoodStream blocked direct HTTP access (Cloudflare challenge on mirrors) — try a different mirror link"
                lastStatus != null -> "Could not extract DoodStream pass_md5 link (HTTP $lastStatus) — file may be removed or changed"
                else -> "Could not reach DoodStream mirrors — check connection or try a different link"
            },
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

        // ResolveURL filemoon.org: direct data-hls-url attribute (no CAPTCHA/PoW)
        val directDataHls = Regex("""data-hls-url=["'](https?://[^"']+)["']""", RegexOption.IGNORE_CASE)
            .find(resp.body)?.groupValues?.getOrNull(1)
            ?.replace("&amp;", "&")
        if (!directDataHls.isNullOrBlank()) {
            val fmOrigin = StreamHostDetector.extractOrigin(resp.finalUrl)
            val dataHlsHeaders = buildMap {
                put("User-Agent", FIREFOX_137_UA)
                put("Referer", if (fmOrigin.isNotBlank()) "$fmOrigin/" else resp.finalUrl)
                if (fmOrigin.isNotBlank()) put("Origin", fmOrigin)
            }
            return ResolvedStreamResult(
                originalUrl = url,
                hostKind = StreamHostKind.FILEMOON,
                hostDisplayName = StreamHostKind.FILEMOON.displayName,
                title = title,
                thumbnailUrl = thumb,
                sources = listOf(
                    ResolvedStreamSource(
                        url = directDataHls,
                        label = "FileMoon • HLS",
                        qualityLabel = "HLS",
                        isHls = true,
                        headers = dataHlsHeaders,
                    ),
                ),
            )
        }

        // Detect Byse Frontend SPA (CAPTCHA / PoW gated) without bypassing any challenge
        if (resp.body.contains("Byse Frontend", ignoreCase = true) && resp.body.contains("id=\"root\"")) {
            return ResolvedStreamResult(
                originalUrl = url,
                hostKind = StreamHostKind.FILEMOON,
                hostDisplayName = StreamHostKind.FILEMOON.displayName,
                title = title,
                thumbnailUrl = thumb,
                needsBrowserSniff = false,
                diagnosticMessage = "FileMoon (Byse) requires CAPTCHA/PoW verification — try a mirror link or filemoon.org",
            )
        }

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
                StreamHostKind.VIDMOLY -> if ("/embed-" in url) {
                    url
                } else {
                    val id = Regex("""/(?:w/)?([A-Za-z0-9]+)(?:\.html)?$""").find(url.substringBefore('?'))?.groupValues?.getOrNull(1)
                    if (id != null && origin.isNotBlank()) "$origin/embed-$id.html" else url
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

    // MoonGetter (Apache-2.0) and cloud extractors

    private fun resolveGoogleDrive(
        url: String,
        scopedHttp: OkHttpClient,
        allowPrivate: Boolean,
    ): ResolvedStreamResult {
        val fileId = MoonGetterParsers.extractGoogleDriveFileId(url)
            ?: return ResolvedStreamResult(
                originalUrl = url,
                hostKind = StreamHostKind.GOOGLE_DRIVE,
                hostDisplayName = StreamHostKind.GOOGLE_DRIVE.displayName,
                diagnosticMessage = "Invalid Google Drive file URL — expected /file/d/{id} or ?id={id}",
            )
        val initialUrl = MoonGetterParsers.googleDriveDownloadUrl(fileId)
        val resp = fetchPage(
            url = initialUrl,
            headers = mapOf("User-Agent" to CHROME_UA, "Range" to "bytes=0-65535"),
            scopedHttp = scopedHttp,
            allowPrivate = allowPrivate,
        )
        val directUrl = when {
            resp == null -> initialUrl
            resp.code == 206 -> initialUrl
            resp.contentType.startsWith("video/", true) || resp.contentType.startsWith("application/octet-stream", true) -> initialUrl
            else -> MoonGetterParsers.parseGoogleDriveConfirmUrl(resp.body) ?: initialUrl
        }
        return ResolvedStreamResult(
            originalUrl = url,
            hostKind = StreamHostKind.GOOGLE_DRIVE,
            hostDisplayName = StreamHostKind.GOOGLE_DRIVE.displayName,
            sources = listOf(
                ResolvedStreamSource(
                    url = directUrl,
                    label = "Google Drive Direct",
                    qualityLabel = "Direct",
                    headers = mapOf("User-Agent" to CHROME_UA),
                ),
            ),
        )
    }

    private fun resolveDropbox(url: String): ResolvedStreamResult {
        val directUrl = MoonGetterParsers.buildDropboxDirectUrl(url)
            ?: return ResolvedStreamResult(
                originalUrl = url,
                hostKind = StreamHostKind.DROPBOX,
                hostDisplayName = StreamHostKind.DROPBOX.displayName,
                diagnosticMessage = "Invalid Dropbox share link",
            )
        return ResolvedStreamResult(
            originalUrl = url,
            hostKind = StreamHostKind.DROPBOX,
            hostDisplayName = StreamHostKind.DROPBOX.displayName,
            sources = listOf(
                ResolvedStreamSource(
                    url = directUrl,
                    label = "Dropbox Direct",
                    qualityLabel = "Direct",
                    headers = mapOf("User-Agent" to CHROME_UA),
                ),
            ),
        )
    }

    private fun resolveArchiveOrg(
        url: String,
        scopedHttp: OkHttpClient,
        allowPrivate: Boolean,
    ): ResolvedStreamResult {
        val id = MoonGetterParsers.extractArchiveOrgIdentifier(url)
            ?: return ResolvedStreamResult(
                originalUrl = url,
                hostKind = StreamHostKind.ARCHIVE_ORG,
                hostDisplayName = StreamHostKind.ARCHIVE_ORG.displayName,
                diagnosticMessage = "Could not find Archive.org item identifier",
            )
        val resp = fetchPage(
            url = "https://archive.org/metadata/$id",
            headers = mapOf("User-Agent" to CHROME_UA, "Accept" to "application/json"),
            scopedHttp = scopedHttp,
            allowPrivate = allowPrivate,
        )
        if (resp == null || resp.code !in 200..299) {
            return ResolvedStreamResult(
                originalUrl = url,
                hostKind = StreamHostKind.ARCHIVE_ORG,
                hostDisplayName = StreamHostKind.ARCHIVE_ORG.displayName,
                diagnosticMessage = "Archive.org metadata unavailable",
            )
        }
        val (title, sources) = MoonGetterParsers.parseArchiveOrgMetadata(
            identifier = id,
            jsonBody = resp.body,
            headers = mapOf("User-Agent" to CHROME_UA),
        )
        return ResolvedStreamResult(
            originalUrl = url,
            hostKind = StreamHostKind.ARCHIVE_ORG,
            hostDisplayName = StreamHostKind.ARCHIVE_ORG.displayName,
            title = title,
            sources = sources,
            diagnosticMessage = if (sources.isEmpty()) "No playable MP4/MKV/WebM files in this Archive.org item" else null,
        )
    }

    private fun resolveOkRu(
        url: String,
        scopedHttp: OkHttpClient,
        allowPrivate: Boolean,
    ): ResolvedStreamResult {
        val embedUrl = MoonGetterParsers.normalizeOkRuEmbedUrl(url)
        val resp = fetchPage(
            url = embedUrl,
            headers = mapOf(
                "User-Agent" to MoonGetterParsers.OKRU_MOBILE_UA,
                "Accept" to "text/html,application/xhtml+xml",
            ),
            scopedHttp = scopedHttp,
            allowPrivate = allowPrivate,
        )
        val sources = if (resp != null && resp.code in 200..299) {
            MoonGetterParsers.parseOkRuHtml(resp.body, mapOf("User-Agent" to MoonGetterParsers.OKRU_MOBILE_UA))
        } else {
            emptyList()
        }
        return ResolvedStreamResult(
            originalUrl = url,
            hostKind = StreamHostKind.OKRU,
            hostDisplayName = StreamHostKind.OKRU.displayName,
            title = resp?.body?.let { JsUnpacker.extractHtmlTitle(it) },
            thumbnailUrl = resp?.body?.let { JsUnpacker.extractHtmlPoster(it) },
            sources = sources,
            diagnosticMessage = if (sources.isEmpty()) "OK.ru did not return playable sources (private or removed video)" else null,
        )
    }

    private fun resolveVk(
        url: String,
        scopedHttp: OkHttpClient,
        allowPrivate: Boolean,
    ): ResolvedStreamResult {
        val ref = MoonGetterParsers.extractVkVideoRef(url)
        val embedUrl = MoonGetterParsers.normalizeVkEmbedUrl(url)
        val playHeaders = mapOf(
            "User-Agent" to CHROME_UA,
            "Accept" to "*/*",
            "Origin" to "https://vk.com",
            "Referer" to "https://vk.com/",
        )
        var diagnostic: String? = null
        var challengeHit = false
        var bestTitle: String? = null
        var bestThumb: String? = null
        var embedPageBody: String? = null
        var embedPageChallenged = false

        fun tryAlVideo(): ResolvedStreamResult? {
            if (ref == null) return null
            val form = buildMap {
                put("act", "show")
                put("al", "1")
                put("video", "${ref.ownerId}_${ref.videoId}")
                if (!ref.listId.isNullOrBlank()) put("list", ref.listId)
            }
            val alHeaders = mapOf(
                "User-Agent" to CHROME_UA,
                "Accept" to "*/*",
                "Accept-Language" to "en-US,en;q=0.9,ru;q=0.8",
                "Accept-Encoding" to "identity",
                "X-Requested-With" to "XMLHttpRequest",
                "Origin" to "https://vk.com",
                "Referer" to "https://vk.com/al_video.php",
            )
            val alResp = postForm(
                url = "https://vk.com/al_video.php",
                params = form,
                headers = alHeaders,
                scopedHttp = scopedHttp,
                allowPrivate = allowPrivate,
                defaultCharset = runCatching { java.nio.charset.Charset.forName("windows-1251") }.getOrDefault(Charsets.UTF_8),
            ) ?: return null
            if (alResp.code == 429 || MoonGetterParsers.isVkChallengeResponse(alResp.body, alResp.finalUrl)) {
                challengeHit = true
                diagnostic = "VK Video returned an anti-bot/rate-limit challenge for this network — try again later"
                return null
            }
            if (alResp.code !in 200..299) return null
            val parsed = MoonGetterParsers.parseVkAlVideoJson(alResp.body, playHeaders)
            if (parsed.challengeDetected) challengeHit = true
            if (bestTitle == null) bestTitle = parsed.title
            if (bestThumb == null) bestThumb = parsed.thumbnailUrl
            if (parsed.sources.isNotEmpty()) {
                return ResolvedStreamResult(
                    originalUrl = url,
                    hostKind = StreamHostKind.VK,
                    hostDisplayName = StreamHostKind.VK.displayName,
                    title = parsed.title,
                    thumbnailUrl = parsed.thumbnailUrl,
                    sources = parsed.sources,
                    subtitles = parsed.subtitles,
                )
            }
            if (parsed.errorMessage != null && diagnostic == null) {
                diagnostic = parsed.errorMessage
            }
            return null
        }

        fun tryEmbedApi(): ResolvedStreamResult? {
            val reqHeaders = mapOf(
                "User-Agent" to CHROME_UA,
                "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
                "Accept-Language" to "en-US,en;q=0.9",
                "Origin" to "https://vk.com",
                "Referer" to "https://vk.com/",
            )
            val resp = fetchPage(embedUrl, reqHeaders, scopedHttp, allowPrivate) ?: return null
            if (resp.code == 429 || MoonGetterParsers.isVkChallengeResponse(resp.body, resp.finalUrl)) {
                challengeHit = true
                embedPageChallenged = true
                diagnostic = "VK Video returned an anti-bot/rate-limit challenge for this network — try again later"
                return null
            }
            if (resp.code !in 200..299) return null
            embedPageBody = resp.body
            if (bestTitle == null) bestTitle = JsUnpacker.extractHtmlTitle(resp.body)

            // Modern VK embed player (Dec 2026): fetch guest access_token from video_ext.php,
            // then call api.vk.com/method/video.getEmbed?v=5.293.
            val token = MoonGetterParsers.extractVkGuestAccessToken(resp.body)
            if (ref != null && !token.isNullOrBlank()) {
                val apiForm = buildMap {
                    put("owner_id", ref.ownerId)
                    put("video_id", ref.videoId)
                    put("access_token", token)
                    if (!ref.hash.isNullOrBlank()) put("hash", ref.hash)
                }
                val apiResp = postForm(
                    url = "https://api.vk.com/method/video.getEmbed?v=5.293",
                    params = apiForm,
                    headers = playHeaders,
                    scopedHttp = scopedHttp,
                    allowPrivate = allowPrivate,
                )
                if (apiResp != null && apiResp.code in 200..299) {
                    val apiParsed = MoonGetterParsers.parseVkEmbedApiJson(apiResp.body, playHeaders)
                    if (bestTitle == null) bestTitle = apiParsed.title
                    if (bestThumb == null) bestThumb = apiParsed.thumbnailUrl
                    if (apiParsed.sources.isNotEmpty()) {
                        return ResolvedStreamResult(
                            originalUrl = url,
                            hostKind = StreamHostKind.VK,
                            hostDisplayName = StreamHostKind.VK.displayName,
                            title = apiParsed.title ?: bestTitle,
                            thumbnailUrl = apiParsed.thumbnailUrl ?: bestThumb,
                            sources = apiParsed.sources,
                        )
                    }
                    if (apiParsed.errorMessage != null) {
                        diagnostic = apiParsed.errorMessage
                    }
                }
            }
            return null
        }

        // Hashed/unlisted embed links require video.getEmbed (al_video.php does not take hash);
        // public video & clip links try al_video.php first, then fall back to video.getEmbed.
        if (ref?.hash != null) {
            tryEmbedApi()?.let { return it }
            if (!challengeHit) {
                tryAlVideo()?.let { return it }
            }
        } else {
            tryAlVideo()?.let { return it }
            if (!challengeHit) {
                tryEmbedApi()?.let { return it }
            }
        }

        // Legacy HTML fallback on already-fetched embed page
        embedPageBody?.let { body ->
            val htmlSources = MoonGetterParsers.parseVkHtml(body, playHeaders)
            if (htmlSources.isNotEmpty()) {
                return ResolvedStreamResult(
                    originalUrl = url,
                    hostKind = StreamHostKind.VK,
                    hostDisplayName = StreamHostKind.VK.displayName,
                    title = bestTitle ?: JsUnpacker.extractHtmlTitle(body),
                    thumbnailUrl = bestThumb,
                    sources = htmlSources,
                )
            }
        }

        // Final fallback: direct watch page HTML (only when not rate-limited/challenged)
        if (!embedPageChallenged && !challengeHit && ref != null) {
            val watchUrl = "https://vk.com/video${ref.ownerId}_${ref.videoId}"
            val watchResp = fetchPage(watchUrl, buildHtmlHeaders(watchUrl, "https://vk.com/"), scopedHttp, allowPrivate)
            if (watchResp != null && watchResp.code in 200..299) {
                if (MoonGetterParsers.isVkChallengeResponse(watchResp.body, watchResp.finalUrl)) {
                    diagnostic = "VK Video returned an anti-bot/rate-limit challenge for this network — try again later"
                } else {
                    val watchSources = MoonGetterParsers.parseVkHtml(watchResp.body, playHeaders)
                    if (watchSources.isNotEmpty()) {
                        return ResolvedStreamResult(
                            originalUrl = url,
                            hostKind = StreamHostKind.VK,
                            hostDisplayName = StreamHostKind.VK.displayName,
                            title = bestTitle ?: JsUnpacker.extractHtmlTitle(watchResp.body),
                            thumbnailUrl = bestThumb,
                            sources = watchSources,
                        )
                    }
                }
            }
        }

        return ResolvedStreamResult(
            originalUrl = url,
            hostKind = StreamHostKind.VK,
            hostDisplayName = StreamHostKind.VK.displayName,
            title = bestTitle,
            thumbnailUrl = bestThumb,
            sources = emptyList(),
            diagnosticMessage = diagnostic ?: "VK Video did not expose playable streams (private, login-gated, or removed)",
        )
    }

    private fun resolveMailRu(
        url: String,
        scopedHttp: OkHttpClient,
        allowPrivate: Boolean,
    ): ResolvedStreamResult {
        val embed = url.substringBefore('#')
        val id = MoonGetterParsers.extractMailRuEmbedId(embed)
            ?: return ResolvedStreamResult(
                originalUrl = url,
                hostKind = StreamHostKind.MAILRU,
                hostDisplayName = StreamHostKind.MAILRU.displayName,
                diagnosticMessage = "Invalid Mail.ru embed URL — expected my.mail.ru/video/embed/{id}",
            )
        val reqHeaders = mapOf(
            "User-Agent" to CHROME_UA,
            "Referer" to embed,
            "Origin" to "https://my.mail.ru",
        )
        val page = fetchPage(embed, reqHeaders, scopedHttp, allowPrivate)
            ?: return ResolvedStreamResult(url, StreamHostKind.MAILRU, StreamHostKind.MAILRU.displayName, diagnosticMessage = "Mail.ru embed fetch failed")
        val metadataUrl = MoonGetterParsers.extractMailRuMetadataUrl(page.body, id)
            ?: return ResolvedStreamResult(url, StreamHostKind.MAILRU, StreamHostKind.MAILRU.displayName, diagnosticMessage = "Mail.ru metadata endpoint not found")
        val metaResp = fetchPage(metadataUrl, reqHeaders, scopedHttp, allowPrivate)
            ?: return ResolvedStreamResult(url, StreamHostKind.MAILRU, StreamHostKind.MAILRU.displayName, diagnosticMessage = "Mail.ru metadata fetch failed")
        val videoKey = MoonGetterParsers.extractNamedCookie(metaResp.setCookies, "video_key")
        val mediaHeaders = buildMap {
            put("User-Agent", CHROME_UA)
            put("Referer", embed)
            put("Origin", "https://my.mail.ru")
            if (videoKey != null) put("Cookie", videoKey)
        }
        val sources = MoonGetterParsers.parseMailRuMetadata(metaResp.body, id, mediaHeaders)
        return ResolvedStreamResult(
            originalUrl = url,
            hostKind = StreamHostKind.MAILRU,
            hostDisplayName = StreamHostKind.MAILRU.displayName,
            sources = sources,
            diagnosticMessage = if (sources.isEmpty()) "Mail.ru metadata contained no playable sources" else null,
        )
    }

    private fun resolveUqload(
        url: String,
        scopedHttp: OkHttpClient,
        allowPrivate: Boolean,
    ): ResolvedStreamResult {
        val embedUrl = MoonGetterParsers.normalizeUqloadEmbedUrl(url)
        val resp = fetchPage(embedUrl, buildHtmlHeaders(embedUrl), scopedHttp, allowPrivate)
            ?: return ResolvedStreamResult(url, StreamHostKind.UQLOAD, StreamHostKind.UQLOAD.displayName, diagnosticMessage = "Uqload fetch failed")
        val playHeaders = buildPlaybackHeaders(resp.finalUrl)
        val sources = MoonGetterParsers.parseUqloadHtml(resp.finalUrl, resp.body, playHeaders)
        return ResolvedStreamResult(
            originalUrl = url,
            hostKind = StreamHostKind.UQLOAD,
            hostDisplayName = StreamHostKind.UQLOAD.displayName,
            title = JsUnpacker.extractHtmlTitle(resp.body),
            thumbnailUrl = JsUnpacker.extractHtmlPoster(resp.body),
            sources = sources,
            diagnosticMessage = if (sources.isEmpty()) "Uqload did not expose playable sources" else null,
        )
    }

    private fun resolveSendvid(
        url: String,
        scopedHttp: OkHttpClient,
        allowPrivate: Boolean,
    ): ResolvedStreamResult {
        val resp = fetchPage(url, buildHtmlHeaders(url), scopedHttp, allowPrivate)
            ?: return ResolvedStreamResult(url, StreamHostKind.SENDVID, StreamHostKind.SENDVID.displayName, diagnosticMessage = "Sendvid fetch failed")
        val sources = MoonGetterParsers.parseSendvidHtml(resp.finalUrl, resp.body, buildPlaybackHeaders(resp.finalUrl))
        return ResolvedStreamResult(
            originalUrl = url,
            hostKind = StreamHostKind.SENDVID,
            hostDisplayName = StreamHostKind.SENDVID.displayName,
            title = JsUnpacker.extractHtmlTitle(resp.body),
            thumbnailUrl = JsUnpacker.extractHtmlPoster(resp.body),
            sources = sources,
            diagnosticMessage = if (sources.isEmpty()) "Sendvid did not expose a direct video URL" else null,
        )
    }

    private fun resolveYourUpload(
        url: String,
        scopedHttp: OkHttpClient,
        allowPrivate: Boolean,
    ): ResolvedStreamResult {
        val embedUrl = rewritePathPrefix(url, listOf("/watch/"), "/embed/")
        val resp = fetchPage(embedUrl, buildHtmlHeaders(embedUrl), scopedHttp, allowPrivate)
            ?: return ResolvedStreamResult(url, StreamHostKind.YOURUPLOAD, StreamHostKind.YOURUPLOAD.displayName, diagnosticMessage = "YourUpload fetch failed")
        val headers = mapOf("User-Agent" to CHROME_UA, "Referer" to "https://www.yourupload.com/")
        val sources = MoonGetterParsers.parseYourUploadHtml(resp.finalUrl, resp.body, headers)
        return ResolvedStreamResult(
            originalUrl = url,
            hostKind = StreamHostKind.YOURUPLOAD,
            hostDisplayName = StreamHostKind.YOURUPLOAD.displayName,
            title = JsUnpacker.extractHtmlTitle(resp.body),
            sources = sources,
            diagnosticMessage = if (sources.isEmpty()) "YourUpload did not expose a playable video file" else null,
        )
    }

    private suspend fun resolveFireload(
        url: String,
        scopedHttp: OkHttpClient,
        scopedNoRedirect: OkHttpClient,
        allowPrivate: Boolean,
    ): ResolvedStreamResult {
        val id = MoonGetterParsers.extractFireloadFileId(url)
            ?: return ResolvedStreamResult(url, StreamHostKind.FIRELOAD, StreamHostKind.FIRELOAD.displayName, diagnosticMessage = "Invalid Fireload file URL")
        val page = fetchPage(url, buildHtmlHeaders(url), scopedHttp, allowPrivate)
            ?: return ResolvedStreamResult(url, StreamHostKind.FIRELOAD, StreamHostKind.FIRELOAD.displayName, diagnosticMessage = "Fireload fetch failed")
        val ticket = MoonGetterParsers.parseFireloadTicket(page.body, id)
            ?: return ResolvedStreamResult(url, StreamHostKind.FIRELOAD, StreamHostKind.FIRELOAD.displayName, diagnosticMessage = "Fireload download ticket not found")
        if (ticket.waitSeconds > 15L) {
            return ResolvedStreamResult(url, StreamHostKind.FIRELOAD, StreamHostKind.FIRELOAD.displayName, diagnosticMessage = "Fireload requested a ${ticket.waitSeconds}s wait — try again later")
        }
        if (ticket.waitSeconds > 0L) delay(ticket.waitSeconds * 1000L)
        val cookie = MoonGetterParsers.extractNamedCookie(page.setCookies, "filehosting")
        val playHeaders = buildPlaybackHeaders(page.finalUrl)
        val ticketHeaders = if (cookie != null) playHeaders + ("Cookie" to cookie) else playHeaders
        val redirected = resolveRedirectLocation(ticket.url, ticketHeaders, scopedNoRedirect, allowPrivate)
        val sourceUrl = redirected?.takeIf { MoonGetterParsers.isValidFireloadMediaUrl(it, id) }
            ?: return ResolvedStreamResult(url, StreamHostKind.FIRELOAD, StreamHostKind.FIRELOAD.displayName, diagnosticMessage = "Fireload ticket did not resolve to a valid media server")
        return ResolvedStreamResult(
            originalUrl = url,
            hostKind = StreamHostKind.FIRELOAD,
            hostDisplayName = StreamHostKind.FIRELOAD.displayName,
            sources = listOf(
                ResolvedStreamSource(
                    url = sourceUrl,
                    label = "Fireload Direct",
                    qualityLabel = "Direct",
                    headers = playHeaders,
                ),
            ),
        )
    }

    private fun resolveHexload(
        url: String,
        scopedHttp: OkHttpClient,
        allowPrivate: Boolean,
    ): ResolvedStreamResult {
        val normalized = url.replace("hexupload.net", "hexload.com").replace("hexupload.com", "hexload.com")
        val page = fetchPage(normalized, buildHtmlHeaders(normalized), scopedHttp, allowPrivate)
            ?: return ResolvedStreamResult(url, StreamHostKind.HEXLOAD, StreamHostKind.HEXLOAD.displayName, diagnosticMessage = "Hexload fetch failed")
        val formData = MoonGetterParsers.parseHexloadFormData(page.body)
        if (formData.isEmpty()) {
            return ResolvedStreamResult(url, StreamHostKind.HEXLOAD, StreamHostKind.HEXLOAD.displayName, diagnosticMessage = "Hexload form data not found")
        }
        val origin = StreamHostDetector.extractOrigin(page.finalUrl).ifBlank { "https://hexload.com" }
        val apiResp = postForm(
            url = "$origin/download",
            params = formData,
            headers = buildPlaybackHeaders(page.finalUrl),
            scopedHttp = scopedHttp,
            allowPrivate = allowPrivate,
        )
        val streamUrl = apiResp?.body?.let { MoonGetterParsers.parseHexloadResponseUrl(it) }
            ?: return ResolvedStreamResult(url, StreamHostKind.HEXLOAD, StreamHostKind.HEXLOAD.displayName, diagnosticMessage = "Hexload did not return a playable URL")
        return ResolvedStreamResult(
            originalUrl = url,
            hostKind = StreamHostKind.HEXLOAD,
            hostDisplayName = StreamHostKind.HEXLOAD.displayName,
            sources = listOf(
                ResolvedStreamSource(
                    url = streamUrl,
                    label = "Hexload Direct",
                    qualityLabel = "Direct",
                    headers = buildPlaybackHeaders(page.finalUrl),
                ),
            ),
        )
    }

    private fun resolveOneCloudFile(
        url: String,
        scopedHttp: OkHttpClient,
        allowPrivate: Boolean,
    ): ResolvedStreamResult {
        val page = fetchPage(url, buildHtmlHeaders(url), scopedHttp, allowPrivate)
            ?: return ResolvedStreamResult(url, StreamHostKind.ONECLOUDFILE, StreamHostKind.ONECLOUDFILE.displayName, diagnosticMessage = "1CloudFile fetch failed")
        val sourceUrl = MoonGetterParsers.parseOneCloudFileSource(page.body)
            ?: return ResolvedStreamResult(url, StreamHostKind.ONECLOUDFILE, StreamHostKind.ONECLOUDFILE.displayName, diagnosticMessage = "1CloudFile direct video link not found")
        return ResolvedStreamResult(
            originalUrl = url,
            hostKind = StreamHostKind.ONECLOUDFILE,
            hostDisplayName = StreamHostKind.ONECLOUDFILE.displayName,
            sources = listOf(
                ResolvedStreamSource(
                    url = sourceUrl,
                    label = "1CloudFile Direct",
                    qualityLabel = "Direct",
                    headers = mapOf(
                        "User-Agent" to CHROME_UA,
                        "Referer" to page.finalUrl,
                        "Origin" to "https://1cloudfile.com",
                    ),
                ),
            ),
        )
    }

    private fun resolveRpmStream(
        url: String,
        scopedHttp: OkHttpClient,
        allowPrivate: Boolean,
    ): ResolvedStreamResult {
        val link = MoonGetterParsers.parseRpmLink(url)
            ?: return ResolvedStreamResult(url, StreamHostKind.RPMSTREAM, StreamHostKind.RPMSTREAM.displayName, diagnosticMessage = "Invalid RPMStream embed URL")
        val playHeaders = mapOf(
            "User-Agent" to CHROME_UA,
            "Referer" to "${link.origin}/",
            "Origin" to link.origin,
        )
        val resp = fetchPage(
            url = "${link.origin}/api/v1/video?id=${link.id}&w=1920&h=1080&r=",
            headers = playHeaders,
            scopedHttp = scopedHttp,
            allowPrivate = allowPrivate,
        ) ?: return ResolvedStreamResult(url, StreamHostKind.RPMSTREAM, StreamHostKind.RPMSTREAM.displayName, diagnosticMessage = "RPMStream API fetch failed")
        val payload = MoonGetterParsers.decryptRpmPayload(resp.body)
            ?: return ResolvedStreamResult(url, StreamHostKind.RPMSTREAM, StreamHostKind.RPMSTREAM.displayName, diagnosticMessage = "RPMStream response could not be decrypted")
        val hlsUrl = MoonGetterParsers.extractRpmNativeHlsUrl(payload, link)
            ?: return ResolvedStreamResult(url, StreamHostKind.RPMSTREAM, StreamHostKind.RPMSTREAM.displayName, diagnosticMessage = "RPMStream did not provide a native HLS stream")
        return ResolvedStreamResult(
            originalUrl = url,
            hostKind = StreamHostKind.RPMSTREAM,
            hostDisplayName = StreamHostKind.RPMSTREAM.displayName,
            sources = listOf(
                ResolvedStreamSource(
                    url = hlsUrl,
                    label = "RPMStream HLS",
                    qualityLabel = "HLS",
                    isHls = true,
                    headers = playHeaders,
                ),
            ),
        )
    }

    private fun resolveSavefiles(
        url: String,
        scopedHttp: OkHttpClient,
        allowPrivate: Boolean,
    ): ResolvedStreamResult {
        val code = MoonGetterParsers.parseSavefilesEmbedCode(url)
            ?: return ResolvedStreamResult(url, StreamHostKind.SAVEFILES, StreamHostKind.SAVEFILES.displayName, diagnosticMessage = "Invalid Savefiles embed code")
        val origin = StreamHostDetector.extractOrigin(url).ifBlank { "https://savefiles.com" }
        val resp = postForm(
            url = "$origin/dl",
            params = mapOf("op" to "embed", "file_code" to code, "auto" to "1", "referer" to ""),
            headers = mapOf(
                "User-Agent" to CHROME_UA,
                "Accept" to "text/html",
                "Origin" to origin,
                "Referer" to url,
            ),
            scopedHttp = scopedHttp,
            allowPrivate = allowPrivate,
        ) ?: return ResolvedStreamResult(url, StreamHostKind.SAVEFILES, StreamHostKind.SAVEFILES.displayName, diagnosticMessage = "Savefiles embed request failed")
        if (JsUnpacker.looksLikeCloudflareChallenge(resp.code, resp.body)) {
            return ResolvedStreamResult(url, StreamHostKind.SAVEFILES, StreamHostKind.SAVEFILES.displayName, diagnosticMessage = "Savefiles blocked direct HTTP access (Cloudflare challenge)")
        }
        val sourceUrl = MoonGetterParsers.parseSavefilesSource(resp.body)
            ?: return ResolvedStreamResult(url, StreamHostKind.SAVEFILES, StreamHostKind.SAVEFILES.displayName, diagnosticMessage = "Savefiles returned no playable source")
        val isHls = ".m3u8" in sourceUrl.lowercase()
        return ResolvedStreamResult(
            originalUrl = url,
            hostKind = StreamHostKind.SAVEFILES,
            hostDisplayName = StreamHostKind.SAVEFILES.displayName,
            sources = listOf(
                ResolvedStreamSource(
                    url = sourceUrl,
                    label = if (isHls) "Savefiles HLS" else "Savefiles MP4",
                    qualityLabel = if (isHls) "HLS" else "MP4",
                    isHls = isHls,
                    headers = buildPlaybackHeaders(resp.finalUrl),
                ),
            ),
        )
    }

    private fun resolveVimeos(
        url: String,
        scopedHttp: OkHttpClient,
        allowPrivate: Boolean,
    ): ResolvedStreamResult {
        val resp = fetchPage(url, buildHtmlHeaders(url), scopedHttp, allowPrivate)
            ?: return ResolvedStreamResult(url, StreamHostKind.VIMEOS, StreamHostKind.VIMEOS.displayName, diagnosticMessage = "Vimeos fetch failed")
        val hlsUrl = MoonGetterParsers.parseVimeosHlsUrl(resp.body)
            ?: return ResolvedStreamResult(url, StreamHostKind.VIMEOS, StreamHostKind.VIMEOS.displayName, diagnosticMessage = "Vimeos did not expose an HLS stream")
        return ResolvedStreamResult(
            originalUrl = url,
            hostKind = StreamHostKind.VIMEOS,
            hostDisplayName = StreamHostKind.VIMEOS.displayName,
            title = JsUnpacker.extractHtmlTitle(resp.body),
            sources = listOf(
                ResolvedStreamSource(
                    url = hlsUrl,
                    label = "Vimeos HLS",
                    qualityLabel = "HLS",
                    isHls = true,
                    headers = buildPlaybackHeaders(resp.finalUrl),
                ),
            ),
        )
    }

    // Direct per-site social and creator extractors

    private fun resolveTwitter(
        url: String,
        scopedHttp: OkHttpClient,
        allowPrivate: Boolean,
    ): ResolvedStreamResult {
        val status = SocialStreamParsers.extractTwitterStatus(url)
            ?: return ResolvedStreamResult(url, StreamHostKind.TWITTER, StreamHostKind.TWITTER.displayName, diagnosticMessage = "Invalid X / Twitter status URL")
        // 1) BetterTwitFix (api.vxtwitter.com) — live-verified HTTP 200 with app User-Agent
        val vxResp = fetchPage(
            url = "https://api.vxtwitter.com/${status.user}/status/${status.statusId}",
            headers = mapOf("User-Agent" to SocialStreamParsers.KRYPTON_API_UA, "Accept" to "application/json"),
            scopedHttp = scopedHttp,
            allowPrivate = allowPrivate,
        )
        if (vxResp != null && vxResp.code in 200..299) {
            val vxRes = SocialStreamParsers.parseVxTwitterJson(vxResp.body, url)
            if (vxRes.isResolved) return vxRes
        }
        // 2) FixTweet (api.fxtwitter.com) fallback
        val fxResp = fetchPage(
            url = "https://api.fxtwitter.com/${status.user}/status/${status.statusId}",
            headers = mapOf("User-Agent" to SocialStreamParsers.KRYPTON_API_UA, "Accept" to "application/json"),
            scopedHttp = scopedHttp,
            allowPrivate = allowPrivate,
        )
        if (fxResp != null && fxResp.code in 200..299) {
            val fxRes = SocialStreamParsers.parseFxTwitterJson(fxResp.body, url)
            if (fxRes.isResolved) return fxRes
        }
        // 3) MoonGetter twdown.net fallback
        val twResp = postForm(
            url = "https://twdown.net/download.php",
            params = mapOf("URL" to url),
            headers = mapOf("User-Agent" to CHROME_UA, "Referer" to "https://twdown.net/", "Origin" to "https://twdown.net"),
            scopedHttp = scopedHttp,
            allowPrivate = allowPrivate,
        )
        if (twResp != null && twResp.code in 200..299) {
            val twRes = SocialStreamParsers.parseTwDownHtml(twResp.body, url)
            if (twRes.isResolved) return twRes
        }
        return ResolvedStreamResult(
            originalUrl = url,
            hostKind = StreamHostKind.TWITTER,
            hostDisplayName = StreamHostKind.TWITTER.displayName,
            diagnosticMessage = "Could not extract video from this X / Twitter post (post may be private or contain no video)",
        )
    }

    private fun resolveTikTok(
        url: String,
        scopedHttp: OkHttpClient,
        allowPrivate: Boolean,
    ): ResolvedStreamResult {
        val canonicalUrl = if ("vm.tiktok.com" in url.lowercase() || "vt.tiktok.com" in url.lowercase() || "tiktok.com/t/" in url.lowercase()) {
            fetchPage(url, buildHtmlHeaders(url), scopedHttp, allowPrivate)?.finalUrl ?: url
        } else url
        val encoded = java.net.URLEncoder.encode(canonicalUrl, Charsets.UTF_8.name())
        // 1) TikWM API (mexxz-01/TikTokDownloader-Android) — live-verified HTTP 200
        val tikWmResp = fetchPage(
            url = "https://www.tikwm.com/api/?url=$encoded&hd=1",
            headers = mapOf("User-Agent" to CHROME_UA, "Accept" to "application/json"),
            scopedHttp = scopedHttp,
            allowPrivate = allowPrivate,
        )
        if (tikWmResp != null && tikWmResp.code in 200..299) {
            val res = SocialStreamParsers.parseTikWmJson(tikWmResp.body, url)
            if (res.isResolved) return res
        }
        // 2) SSSTik fallback (universalDownloader/tiktokService.js)
        val sssResp = postForm(
            url = "https://ssstik.io/abc?url=dl",
            params = mapOf("id" to canonicalUrl, "locale" to "en", "tt" to "dHl6Ylg4"),
            headers = mapOf(
                "User-Agent" to CHROME_UA,
                "Accept" to "*/*",
                "Referer" to "https://ssstik.io/en-1",
                "Origin" to "https://ssstik.io",
                "hx-request" to "true",
                "hx-target" to "target",
                "hx-trigger" to "_gcaptcha_pt",
            ),
            scopedHttp = scopedHttp,
            allowPrivate = allowPrivate,
        )
        if (sssResp != null && sssResp.code in 200..299) {
            val res = SocialStreamParsers.parseSssTikHtml(sssResp.body, url)
            if (res.isResolved) return res
        }
        return ResolvedStreamResult(
            originalUrl = url,
            hostKind = StreamHostKind.TIKTOK,
            hostDisplayName = StreamHostKind.TIKTOK.displayName,
            diagnosticMessage = "Could not extract video from this TikTok link",
        )
    }

    private fun resolveFacebook(
        url: String,
        scopedHttp: OkHttpClient,
        scopedNoRedirect: OkHttpClient,
        allowPrivate: Boolean,
    ): ResolvedStreamResult {
        var resolvedUrl = url
        var videoId = SocialStreamParsers.extractFacebookVideoId(url)
        if (videoId == null && ("fb.watch" in url.lowercase() || "/share/" in url.lowercase() || "fb.com/" in url.lowercase())) {
            val redirected = resolveRedirectLocation(url, mapOf("User-Agent" to CHROME_UA), scopedNoRedirect, allowPrivate)
                ?: fetchPage(url, buildHtmlHeaders(url), scopedHttp, allowPrivate)?.finalUrl
            if (!redirected.isNullOrBlank()) {
                resolvedUrl = redirected
                videoId = SocialStreamParsers.extractFacebookVideoId(redirected)
            }
        }
        val fbHeaders = mapOf("User-Agent" to CHROME_UA, "Referer" to "https://www.facebook.com/", "Origin" to "https://www.facebook.com")
        // 1) ResolveURL embed flow (Gujal00/ResolveURL facebook.py)
        if (videoId != null) {
            val embedResp = fetchPage(
                url = "https://www.facebook.com/video/embed?video_id=$videoId",
                headers = fbHeaders,
                scopedHttp = scopedHttp,
                allowPrivate = allowPrivate,
            )
            if (embedResp != null && embedResp.code in 200..299) {
                val res = SocialStreamParsers.parseFacebookEmbedHtml(embedResp.body, url, fbHeaders)
                if (res.isResolved) return res
            }
        }
        // 2) MoonGetter fdown.net fallback
        val fdownResp = postForm(
            url = "https://fdown.net/download.php",
            params = mapOf("URLz" to resolvedUrl),
            headers = mapOf("User-Agent" to CHROME_UA, "Referer" to "https://fdown.net/", "Origin" to "https://fdown.net"),
            scopedHttp = scopedHttp,
            allowPrivate = allowPrivate,
        )
        if (fdownResp != null && fdownResp.code in 200..299) {
            val res = SocialStreamParsers.parseFDownHtml(fdownResp.body, url)
            if (res.isResolved) return res
        }
        return ResolvedStreamResult(
            originalUrl = url,
            hostKind = StreamHostKind.FACEBOOK,
            hostDisplayName = StreamHostKind.FACEBOOK.displayName,
            diagnosticMessage = "Could not extract video from this Facebook URL (video may be private)",
        )
    }

    private fun resolveDailymotion(
        url: String,
        scopedHttp: OkHttpClient,
        allowPrivate: Boolean,
    ): ResolvedStreamResult {
        val id = SocialStreamParsers.extractDailymotionVideoId(url)
            ?: return ResolvedStreamResult(url, StreamHostKind.DAILYMOTION, StreamHostKind.DAILYMOTION.displayName, diagnosticMessage = "Invalid Dailymotion video URL")
        val dmHeaders = mapOf(
            "User-Agent" to CHROME_UA,
            "Origin" to "https://www.dailymotion.com",
            "Referer" to "https://www.dailymotion.com/",
        )
        val resp = fetchPage(
            url = "https://www.dailymotion.com/player/metadata/video/$id",
            headers = dmHeaders + ("Accept" to "application/json"),
            scopedHttp = scopedHttp,
            allowPrivate = allowPrivate,
        ) ?: return ResolvedStreamResult(url, StreamHostKind.DAILYMOTION, StreamHostKind.DAILYMOTION.displayName, diagnosticMessage = "Dailymotion metadata fetch failed")
        return SocialStreamParsers.parseDailymotionMetadataJson(resp.body, url, dmHeaders)
    }

    private fun resolveVimeo(
        url: String,
        scopedHttp: OkHttpClient,
        allowPrivate: Boolean,
    ): ResolvedStreamResult {
        val target = SocialStreamParsers.extractVimeoTarget(url)
            ?: return ResolvedStreamResult(url, StreamHostKind.VIMEO, StreamHostKind.VIMEO.displayName, diagnosticMessage = "Invalid Vimeo video URL")
        val vmHeaders = mapOf(
            "User-Agent" to CHROME_UA,
            "Referer" to "https://vimeo.com/",
            "Origin" to "https://vimeo.com",
        )
        val hashQuery = target.unlistedHash?.let { "?h=$it" }.orEmpty()
        // 1) Direct player config JSON endpoint
        val cfgResp = fetchPage(
            url = "https://player.vimeo.com/video/${target.id}/config$hashQuery",
            headers = vmHeaders + ("Accept" to "application/json"),
            scopedHttp = scopedHttp,
            allowPrivate = allowPrivate,
        )
        if (cfgResp != null && cfgResp.code in 200..299) {
            val res = SocialStreamParsers.parseVimeoConfigJson(cfgResp.body, url, vmHeaders)
            if (res.isResolved) return res
        }
        // 2) ResolveURL HTML window.playerConfig fallback
        val htmlResp = fetchPage(
            url = "https://player.vimeo.com/video/${target.id}$hashQuery",
            headers = vmHeaders,
            scopedHttp = scopedHttp,
            allowPrivate = allowPrivate,
        )
        val cfgJson = htmlResp?.body?.let { SocialStreamParsers.extractVimeoPlayerConfigJson(it) }
        if (cfgJson != null) {
            val res = SocialStreamParsers.parseVimeoConfigJson(cfgJson, url, vmHeaders)
            if (res.isResolved) return res
        }
        return ResolvedStreamResult(
            originalUrl = url,
            hostKind = StreamHostKind.VIMEO,
            hostDisplayName = StreamHostKind.VIMEO.displayName,
            diagnosticMessage = "Could not extract Vimeo stream (video may be private or password-protected)",
        )
    }

    private fun resolveTwitch(
        url: String,
        scopedHttp: OkHttpClient,
        allowPrivate: Boolean,
    ): ResolvedStreamResult {
        val target = SocialStreamParsers.parseTwitchTarget(url)
            ?: return ResolvedStreamResult(url, StreamHostKind.TWITCH, StreamHostKind.TWITCH.displayName, diagnosticMessage = "Invalid Twitch channel, VOD, or clip URL")
        val gqlHeaders = mapOf(
            "User-Agent" to CHROME_UA,
            "Client-ID" to SocialStreamParsers.TWITCH_PUBLIC_CLIENT_ID,
            "Accept" to "application/json",
            "Content-Type" to "application/json",
        )
        if (target is SocialStreamParsers.TwitchTarget.Clip) {
            val resp = postJson(
                url = "https://gql.twitch.tv/gql",
                jsonBody = SocialStreamParsers.buildTwitchClipRequestJson(target.slug),
                headers = gqlHeaders,
                scopedHttp = scopedHttp,
                allowPrivate = allowPrivate,
            ) ?: return ResolvedStreamResult(url, StreamHostKind.TWITCH, StreamHostKind.TWITCH.displayName, diagnosticMessage = "Twitch GQL clip request failed")
            return SocialStreamParsers.parseTwitchClipJson(resp.body, url)
        }
        val resp = postJson(
            url = "https://gql.twitch.tv/gql",
            jsonBody = SocialStreamParsers.buildTwitchTokenRequestJson(target),
            headers = gqlHeaders,
            scopedHttp = scopedHttp,
            allowPrivate = allowPrivate,
        ) ?: return ResolvedStreamResult(url, StreamHostKind.TWITCH, StreamHostKind.TWITCH.displayName, diagnosticMessage = "Twitch GQL token request failed")
        val hlsUrl = SocialStreamParsers.parseTwitchPlaybackTokenUrl(resp.body, target)
            ?: return ResolvedStreamResult(url, StreamHostKind.TWITCH, StreamHostKind.TWITCH.displayName, diagnosticMessage = "Twitch playback token unavailable")
        val label = when (target) {
            is SocialStreamParsers.TwitchTarget.Live -> "Twitch Live (${target.channel})"
            is SocialStreamParsers.TwitchTarget.Vod -> "Twitch VOD (${target.vodId})"
            is SocialStreamParsers.TwitchTarget.Clip -> "Twitch Clip"
        }
        return ResolvedStreamResult(
            originalUrl = url,
            hostKind = StreamHostKind.TWITCH,
            hostDisplayName = StreamHostKind.TWITCH.displayName,
            title = label,
            sources = listOf(
                ResolvedStreamSource(
                    url = hlsUrl,
                    label = label,
                    qualityLabel = "HLS",
                    isHls = true,
                    headers = mapOf("User-Agent" to CHROME_UA, "Referer" to "https://www.twitch.tv/"),
                ),
            ),
        )
    }

    private fun resolveBilibili(
        url: String,
        scopedHttp: OkHttpClient,
        allowPrivate: Boolean,
    ): ResolvedStreamResult {
        val canonical = if ("b23.tv" in url.lowercase()) {
            fetchPage(url, buildHtmlHeaders(url), scopedHttp, allowPrivate)?.finalUrl ?: url
        } else url
        val vid = SocialStreamParsers.extractBilibiliId(canonical)
            ?: return ResolvedStreamResult(url, StreamHostKind.BILIBILI, StreamHostKind.BILIBILI.displayName, diagnosticMessage = "Invalid Bilibili video URL")
        val idParam = if (vid.bvid != null) "bvid=${vid.bvid}" else "aid=${vid.aid}"
        val biliHeaders = mapOf(
            "User-Agent" to CHROME_UA,
            "Referer" to "https://www.bilibili.com/",
            "Origin" to "https://www.bilibili.com",
        )
        val pageListResp = fetchPage(
            url = "https://api.bilibili.com/x/player/pagelist?$idParam",
            headers = biliHeaders + ("Accept" to "application/json"),
            scopedHttp = scopedHttp,
            allowPrivate = allowPrivate,
        ) ?: return ResolvedStreamResult(url, StreamHostKind.BILIBILI, StreamHostKind.BILIBILI.displayName, diagnosticMessage = "Bilibili pagelist fetch failed")
        val (cid, partTitle) = SocialStreamParsers.parseBilibiliPagelistJson(pageListResp.body)
            ?: return ResolvedStreamResult(url, StreamHostKind.BILIBILI, StreamHostKind.BILIBILI.displayName, diagnosticMessage = "Bilibili video cid not found")
        val playResp = fetchPage(
            url = "https://api.bilibili.com/x/player/playurl?$idParam&cid=$cid&qn=64&fnval=1&platform=html5&high_quality=1",
            headers = biliHeaders + ("Accept" to "application/json"),
            scopedHttp = scopedHttp,
            allowPrivate = allowPrivate,
        ) ?: return ResolvedStreamResult(url, StreamHostKind.BILIBILI, StreamHostKind.BILIBILI.displayName, diagnosticMessage = "Bilibili playurl fetch failed")
        return SocialStreamParsers.parseBilibiliPlayUrlJson(playResp.body, partTitle, url, biliHeaders)
    }

    private fun resolveReddit(
        url: String,
        scopedHttp: OkHttpClient,
        allowPrivate: Boolean,
    ): ResolvedStreamResult {
        val canonical = if ("redd.it/" in url.lowercase() || "/s/" in url.lowercase()) {
            fetchPage(url, mapOf("User-Agent" to CHROME_UA), scopedHttp, allowPrivate)?.finalUrl ?: url
        } else url
        // 1) Reddit native .json (www -> old fallback) for muxed HLS / fallback_url
        val jsonUrl = SocialStreamParsers.buildRedditJsonUrl(canonical)
        if (jsonUrl != null) {
            val candidates = listOf(jsonUrl, jsonUrl.replace("://www.reddit.com", "://old.reddit.com").replace("://reddit.com", "://old.reddit.com")).distinct()
            for (u in candidates) {
                val resp = fetchPage(
                    url = u,
                    headers = mapOf("User-Agent" to SocialStreamParsers.KRYPTON_API_UA, "Accept" to "application/json"),
                    scopedHttp = scopedHttp,
                    allowPrivate = allowPrivate,
                )
                if (resp != null && resp.code in 200..299 && resp.body.trimStart().let { it.startsWith("[") || it.startsWith("{") }) {
                    val res = SocialStreamParsers.parseRedditJson(resp.body, url)
                    if (res.isResolved) return res
                }
            }
        }
        // 2) RapidSave fallback (universalDownloader/redditService.js) — live-verified HTTP 200
        val enc = java.net.URLEncoder.encode(canonical, Charsets.UTF_8.name())
        val rapidResp = fetchPage(
            url = "https://rapidsave.com/info?url=$enc",
            headers = mapOf("User-Agent" to CHROME_UA, "Referer" to "https://rapidsave.com/"),
            scopedHttp = scopedHttp,
            allowPrivate = allowPrivate,
        )
        if (rapidResp != null && rapidResp.code in 200..299) {
            val res = SocialStreamParsers.parseRapidSaveHtml(rapidResp.body, url)
            if (res.isResolved) return res
        }
        return ResolvedStreamResult(
            originalUrl = url,
            hostKind = StreamHostKind.REDDIT,
            hostDisplayName = StreamHostKind.REDDIT.displayName,
            diagnosticMessage = "Could not extract video from this Reddit post",
        )
    }

    private fun resolveInstagram(
        url: String,
        scopedHttp: OkHttpClient,
        allowPrivate: Boolean,
    ): ResolvedStreamResult {
        val code = SocialStreamParsers.extractInstagramShortcode(url)
            ?: return ResolvedStreamResult(url, StreamHostKind.INSTAGRAM, StreamHostKind.INSTAGRAM.displayName, diagnosticMessage = "Invalid Instagram Reel/Post URL")
        val embedUrls = listOf(
            "https://www.instagram.com/reel/$code/embed/captioned/",
            "https://www.instagram.com/p/$code/embed/captioned/",
            "https://www.instagram.com/reel/$code/",
        )
        for (target in embedUrls) {
            val resp = fetchPage(
                url = target,
                headers = mapOf("User-Agent" to CHROME_UA, "Accept" to "text/html,application/xhtml+xml"),
                scopedHttp = scopedHttp,
                allowPrivate = allowPrivate,
            )
            if (resp != null && resp.code in 200..299) {
                val res = SocialStreamParsers.parseInstagramHtml(resp.body, url)
                if (res.isResolved) return res
            }
        }
        return ResolvedStreamResult(
            originalUrl = url,
            hostKind = StreamHostKind.INSTAGRAM,
            hostDisplayName = StreamHostKind.INSTAGRAM.displayName,
            diagnosticMessage = "Instagram blocked unauthenticated access or post contains no video",
        )
    }

    private fun resolveStreamable(
        url: String,
        scopedHttp: OkHttpClient,
        allowPrivate: Boolean,
    ): ResolvedStreamResult {
        val id = SocialStreamParsers.extractStreamableId(url)
            ?: return ResolvedStreamResult(url, StreamHostKind.STREAMABLE, StreamHostKind.STREAMABLE.displayName, diagnosticMessage = "Invalid Streamable URL")
        val stHeaders = mapOf("User-Agent" to CHROME_UA, "Referer" to "https://streamable.com/")
        // 1) Public JSON API
        val apiResp = fetchPage(
            url = "https://api.streamable.com/videos/$id",
            headers = stHeaders + ("Accept" to "application/json"),
            scopedHttp = scopedHttp,
            allowPrivate = allowPrivate,
        )
        if (apiResp != null && apiResp.code in 200..299) {
            val res = SocialStreamParsers.parseStreamableJson(apiResp.body, url, stHeaders)
            if (res.isResolved) return res
        }
        // 2) ResolveURL HTML videoObject fallback
        val htmlResp = fetchPage(
            url = "https://streamable.com/s/$id",
            headers = stHeaders,
            scopedHttp = scopedHttp,
            allowPrivate = allowPrivate,
        )
        val jsonText = htmlResp?.body?.let { SocialStreamParsers.extractStreamableVideoObjectJson(it) }
        if (jsonText != null) {
            val res = SocialStreamParsers.parseStreamableJson(jsonText, url, stHeaders)
            if (res.isResolved) return res
        }
        return ResolvedStreamResult(
            originalUrl = url,
            hostKind = StreamHostKind.STREAMABLE,
            hostDisplayName = StreamHostKind.STREAMABLE.displayName,
            diagnosticMessage = "Could not reach Streamable or video was removed",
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
                            val mime = item.optString("mime_type").lowercase()
                            val isSafeListItem = !StreamSecurityGuard.isDangerousPayloadResponse(mime, name, name)
                            if (isSafeListItem && id.isNotBlank() && (mime.startsWith("video") || mime.isBlank())) {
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
        val parsedUrl = url.toHttpUrlOrNull()
            ?: return DirectProbeOutcome.Blocked("Invalid URL format")
        val requestHeaders = mergeCustomHeaders(mapOf("User-Agent" to CHROME_UA), customHeaders)
        val reqBuilder = Request.Builder().url(parsedUrl).head()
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
        val parsedUrl = url.toHttpUrlOrNull() ?: return null
        val builder = Request.Builder().url(parsedUrl).get()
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
                    setCookies = resp.headers("Set-Cookie"),
                    contentType = resp.header("Content-Type").orEmpty(),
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
        val parsedUrl = url.toHttpUrlOrNull() ?: return null
        val body = jsonBody.toRequestBody("application/json; charset=utf-8".toMediaType())
        val builder = Request.Builder().url(parsedUrl).post(body)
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
                    setCookies = resp.headers("Set-Cookie"),
                    contentType = resp.header("Content-Type").orEmpty(),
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
        defaultCharset: java.nio.charset.Charset = Charsets.UTF_8,
    ): HttpPageResponse? {
        if (StreamSecurityGuard.inspectRequestUrl(url, blockPrivateNetwork = !allowPrivate).isBlocked) {
            return null
        }
        val parsedUrl = url.toHttpUrlOrNull() ?: return null
        val form = FormBody.Builder().apply {
            params.forEach { (k, v) -> add(k, v) }
        }.build()
        val builder = Request.Builder().url(parsedUrl).post(form)
        headers.forEach { (k, v) -> builder.header(k, v) }
        return runCatching {
            scopedHttp.newCall(builder.build()).execute().use { resp ->
                val finalUrl = resp.request.url.toString()
                val ctHeader = resp.header("Content-Type").orEmpty()
                if (StreamSecurityGuard.inspectRequestUrl(finalUrl, blockPrivateNetwork = !allowPrivate).isBlocked ||
                    StreamSecurityGuard.isDangerousPayloadResponse(ctHeader, resp.header("Content-Disposition"), finalUrl)
                ) {
                    return@use null
                }
                val responseCharset = Regex("""charset=([A-Za-z0-9._-]+)""", RegexOption.IGNORE_CASE)
                    .find(ctHeader)?.groupValues?.getOrNull(1)
                    ?.let { runCatching { java.nio.charset.Charset.forName(it) }.getOrNull() }
                    ?: defaultCharset
                HttpPageResponse(
                    code = resp.code,
                    finalUrl = finalUrl,
                    body = readBoundedBody(resp.body, charset = responseCharset),
                    setCookies = resp.headers("Set-Cookie"),
                    contentType = ctHeader,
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
        val parsedUrl = url.toHttpUrlOrNull() ?: return null
        val headBuilder = Request.Builder().url(parsedUrl).head()
        headers.forEach { (k, v) -> headBuilder.header(k, v) }
        val headLocation = runCatching {
            scopedNoRedirect.newCall(headBuilder.build()).execute().use { resp ->
                if (resp.code in 300..399) resp.header("Location") else null
            }
        }.getOrNull()
        val chosen = headLocation ?: run {
            val getBuilder = Request.Builder().url(parsedUrl).get().header("Range", "bytes=0-1")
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

    private fun readBoundedBody(
        body: okhttp3.ResponseBody?,
        maxBytes: Int = MAX_HTML_BYTES,
        charset: java.nio.charset.Charset = Charsets.UTF_8,
    ): String {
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
                out.toString(charset.name())
            }
        }.getOrDefault("")
    }

    private fun buildHtmlHeaders(pageUrl: String, refererOverride: String? = null): Map<String, String> {
        val referer = refererOverride?.takeIf { it.isNotBlank() } ?: pageUrl
        val origin = StreamHostDetector.extractOrigin(referer)
        return buildMap {
            put("User-Agent", CHROME_UA)
            put("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            put("Accept-Language", "en-US,en;q=0.9")
            put("Referer", referer)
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
        val setCookies: List<String> = emptyList(),
        val contentType: String = "",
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
