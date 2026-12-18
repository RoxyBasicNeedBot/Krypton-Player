package dev.roxy.kryptonplayer.core.data.network.extractor

import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * Pure-Kotlin HTML & script extractors for popular streaming/file-hosting sites.
 * Kept Android-free so every parser is directly unit-testable on the JVM.
 */
object HostStreamParsers {

    private val JW_OBJECT_REGEX = Regex(
        """\{[^{}]*?file\s*:\s*["']([^"']+)["'][^{}]*?(?:label\s*:\s*["']([^"']*)["'])?[^{}]*?\}""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    )
    private val GENERIC_FILE_PROP_REGEX = Regex(
        """["']?(?:file|hls|hls2|hls3|hls4|src|video_url|stream_url|source)["']?\s*[:=]\s*["']((?:https?:|//)[^"'\s<>]+\.(?:m3u8|mpd|mp4|mkv|webm)[^"'\s<>]*)["']""",
        RegexOption.IGNORE_CASE,
    )
    private val LINKS_PROP_REGEX = Regex(
        """["'](hls[234]?)["']\s*:\s*["']([^"']+)["']""",
        RegexOption.IGNORE_CASE,
    )
    private val HTML_SOURCE_TAG_REGEX = Regex(
        """<(?:source|video)[^>]+src=["']((?:https?:|//)[^"']+)["']""",
        RegexOption.IGNORE_CASE,
    )
    private val OG_VIDEO_REGEX = Regex(
        """<meta[^>]+property=["']og:video(?::url|:secure_url)?["'][^>]+content=["']([^"']+)["']""",
        RegexOption.IGNORE_CASE,
    )
    private val RAW_MEDIA_URL_REGEX = Regex(
        """(?:https?:)?//[^\s"'<>\\]+\.(?:m3u8|mpd|mp4|mkv|webm)(?:\?[^\s"'<>\\]*)?""",
        RegexOption.IGNORE_CASE,
    )
    private val SUBTITLE_TRACK_REGEX = Regex(
        """\{[^{}]*?file\s*:\s*["']((?:https?:|//)[^"']+\.(?:vtt|srt|ass|ssa)[^"']*)["'][^{}]*\}""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    )
    private val SUBTITLE_LABEL_REGEX = Regex("""label\s*:\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)

    private val IFRAME_SRC_REGEX = Regex(
        """<iframe[^>]+src=["']((?:https?:|/)[^"']+)["']""",
        RegexOption.IGNORE_CASE,
    )

    private val DOOD_PASS_MD5_REGEX = Regex("""(/pass_md5/[^'"\s<]+)""")
    private val DOOD_TOKEN_REGEX = Regex("""[?&]token=([^&'"\s]+)""")
    private val MIXDROP_WURL_REGEX = Regex(
        """(?:MDCore\.wurl|wurl|vurl)\s*=\s*["']((?:https?:)?//[^"']+)["']""",
        RegexOption.IGNORE_CASE,
    )
    private val VOE_BASE64_REGEX = Regex(
        """['"](?:hls|mp4|fallback)['"]\s*:\s*['"]([A-Za-z0-9+/=]{16,})['"]""",
        RegexOption.IGNORE_CASE,
    )
    private val VOE_DIRECT_REGEX = Regex(
        """['"](?:hls|mp4|file)['"]\s*:\s*['"]((?:https?:)//[^"']+)['"]""",
        RegexOption.IGNORE_CASE,
    )
    private val VOE_REDIRECT_REGEX = Regex(
        """window\.location\.href\s*=\s*['"](https?://[^'"]+)['"]""",
        RegexOption.IGNORE_CASE,
    )
    private val MEDIAFIRE_DL_HREF_REGEX = Regex(
        """<a[^>]+(?:id=["']downloadButton["']|aria-label=["']Download file["'])[^>]+href=["'](https?://download[^"']+)["']""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    )
    private val MEDIAFIRE_SCRAMBLED_REGEX = Regex(
        """data-scrambled-url=["']([A-Za-z0-9+/=]+)["']""",
        RegexOption.IGNORE_CASE,
    )
    private val MP4UPLOAD_SRC_REGEX = Regex(
        """player\.src\(\s*(?:\{\s*type\s*:\s*["']video/mp4["']\s*,\s*src\s*:\s*)?["'](https?://[^"']+\.mp4[^"']*)["']""",
        RegexOption.IGNORE_CASE,
    )
    private val XFS_HIDDEN_INPUT_REGEX = Regex(
        """<input[^>]+type=["']hidden["'][^>]+name=["']([^"']+)["'][^>]+value=["']([^"']*)["']""",
        RegexOption.IGNORE_CASE,
    )

    private val AD_OR_ASSET_FRAGMENTS = listOf(
        "doubleclick",
        "googlesyndication",
        "juicyads",
        "exoclick",
        "popads",
        "popcash",
        "/thumbs/",
        "/thumb/",
        "sprite",
        "blank.mp4",
        "trailer_ad",
    )

    data class ExtractedMediaBundle(
        val sources: List<ResolvedStreamSource>,
        val subtitles: List<ResolvedSubtitleTrack>,
        val iframeCandidates: List<String> = emptyList(),
        val xfsFormParams: Map<String, String> = emptyMap(),
    )

    /**
     * Unpacks any Dean Edwards packer scripts in [html] and extracts JWPlayer / HLS / MP4 sources + subtitles.
     */
    fun parseStandardPackedOrEmbedHtml(
        pageUrl: String,
        html: String,
        headers: Map<String, String>,
        hostLabelPrefix: String = "",
    ): ExtractedMediaBundle {
        val scriptsAndHtml = listOf(html) + JsUnpacker.unpackAll(html)
        val combinedText = scriptsAndHtml.joinToString("\n")

        val sources = LinkedHashMap<String, ResolvedStreamSource>()
        val subtitles = LinkedHashMap<String, ResolvedSubtitleTrack>()

        fun addSource(rawUrl: String, label: String?, qualityHint: String?) {
            val cleaned = resolveRelativeOrProtocolUrl(pageUrl, JsUnpacker.cleanExtractedUrl(rawUrl))
            val allowPrivate = !StreamSecurityGuard.isPublicOriginUrl(pageUrl)
            if (!isLikelyPlayableVideoUrl(cleaned, allowPrivateNetwork = allowPrivate)) return
            val existing = sources[cleaned]
            if (existing != null && existing.qualityLabel != "Auto") return
            val lower = cleaned.lowercase()
            val isHls = ".m3u8" in lower || "master.txt" in lower
            val isDash = ".mpd" in lower
            val inferredQuality = qualityHint?.takeIf { it.isNotBlank() }
                ?: inferQualityFromUrlOrLabel(label, cleaned)
            val prefix = if (hostLabelPrefix.isNotBlank()) "$hostLabelPrefix • " else ""
            val tag = when {
                isHls -> "HLS"
                isDash -> "DASH"
                else -> "MP4"
            }
            sources[cleaned] = ResolvedStreamSource(
                url = cleaned,
                label = "$prefix$inferredQuality ($tag)",
                qualityLabel = inferredQuality,
                isHls = isHls,
                isDash = isDash,
                headers = headers,
            )
        }

        // 1. VidHide / StreamWish `links = {"hls2": ..., "hls3": ..., "hls4": ...}`
        LINKS_PROP_REGEX.findAll(combinedText).forEach { match ->
            val key = match.groupValues[1].uppercase()
            val rawUrl = match.groupValues[2]
            addSource(rawUrl, key, key)
        }

        // 2. JWPlayer `sources: [{ file: "...", label: "..." }]`
        JW_OBJECT_REGEX.findAll(combinedText).forEach { match ->
            val rawUrl = match.groupValues[1]
            val label = match.groupValues.getOrNull(2)?.trim()
            addSource(rawUrl, label, label)
        }

        // 3. Generic JS properties (`file:`, `hls:`, `src:`)
        GENERIC_FILE_PROP_REGEX.findAll(combinedText).forEach { match ->
            addSource(match.groupValues[1], null, null)
        }

        // 4. <video src=...> / <source src=...> & <meta property="og:video">
        HTML_SOURCE_TAG_REGEX.findAll(combinedText).forEach { match ->
            addSource(match.groupValues[1], "HTML5", null)
        }
        OG_VIDEO_REGEX.findAll(combinedText).forEach { match ->
            addSource(match.groupValues[1], "OG Video", null)
        }

        // 5. Fallback scan across raw/unpacked script text for `.m3u8` / `.mpd` / `.mp4` URLs
        RAW_MEDIA_URL_REGEX.findAll(combinedText).forEach { match ->
            addSource(match.value, null, null)
        }

        // 6. Subtitles (`tracks: [{ file: "...vtt", label: "English" }]`)
        SUBTITLE_TRACK_REGEX.findAll(combinedText).forEach { match ->
            val block = match.value
            val subUrl = resolveRelativeOrProtocolUrl(pageUrl, JsUnpacker.cleanExtractedUrl(match.groupValues[1]))
            val label = SUBTITLE_LABEL_REGEX.find(block)?.groupValues?.getOrNull(1)?.trim()
                ?.takeIf { it.isNotBlank() } ?: "Subtitle"
            val allowPrivate = !StreamSecurityGuard.isPublicOriginUrl(pageUrl)
            if (subUrl.startsWith("http") &&
                StreamSecurityGuard.isSafeExtractedStreamUrl(subUrl, allowPrivateNetwork = allowPrivate) &&
                subUrl !in subtitles
            ) {
                subtitles[subUrl] = ResolvedSubtitleTrack(url = subUrl, label = label)
            }
        }

        val allowPrivateIframe = !StreamSecurityGuard.isPublicOriginUrl(pageUrl)
        val iframes = IFRAME_SRC_REGEX.findAll(html)
            .map { resolveRelativeOrProtocolUrl(pageUrl, JsUnpacker.cleanExtractedUrl(it.groupValues[1])) }
            .filter { src ->
                src.startsWith("http") &&
                    AD_OR_ASSET_FRAGMENTS.none { it in src.lowercase() } &&
                    !StreamSecurityGuard.inspectRequestUrl(src, blockPrivateNetwork = !allowPrivateIframe).isBlocked &&
                    src != pageUrl
            }
            .distinct()
            .toList()

        val formParams = linkedMapOf<String, String>()
        if ("op" in html && ("download2" in html || "download1" in html || "/dl" in html)) {
            XFS_HIDDEN_INPUT_REGEX.findAll(html).forEach { match ->
                formParams[match.groupValues[1]] = match.groupValues[2]
            }
        }

        val sortedSources = sources.values.sortedWith(
            compareByDescending<ResolvedStreamSource> { it.isHls }
                .thenByDescending { qualityScore(it.qualityLabel) },
        )

        return ExtractedMediaBundle(
            sources = sortedSources,
            subtitles = subtitles.values.toList(),
            iframeCandidates = iframes,
            xfsFormParams = formParams,
        )
    }

    fun parseDoodStreamMetadata(embedUrl: String, html: String): DoodIntermediate? {
        val passMatch = DOOD_PASS_MD5_REGEX.find(html) ?: return null
        val passPath = passMatch.groupValues[1]
        val origin = StreamHostDetector.extractOrigin(embedUrl)
        val passMd5Url = if (passPath.startsWith("http")) passPath else "$origin$passPath"
        val token = DOOD_TOKEN_REGEX.find(html)?.groupValues?.getOrNull(1)
            ?: passPath.substringAfterLast('/').takeIf { it.isNotBlank() }
            ?: return null
        return DoodIntermediate(
            passMd5Url = passMd5Url,
            token = token,
            iframeUrl = IFRAME_SRC_REGEX.find(html)
                ?.groupValues?.getOrNull(1)
                ?.let { resolveRelativeOrProtocolUrl(embedUrl, it) },
        )
    }

    fun buildDoodFinalUrl(
        passMd5Prefix: String,
        token: String,
        randomSuffix: String,
        expiryMs: Long,
    ): String? {
        val prefix = passMd5Prefix.trim()
        if (!prefix.startsWith("http")) return null
        return "$prefix$randomSuffix?token=$token&expiry=$expiryMs"
    }

    fun parseMixDropHtml(pageUrl: String, html: String, headers: Map<String, String>): List<ResolvedStreamSource> {
        val combined = (listOf(html) + JsUnpacker.unpackAll(html)).joinToString("\n")
        val results = mutableListOf<ResolvedStreamSource>()
        val allowPrivate = !StreamSecurityGuard.isPublicOriginUrl(pageUrl)
        MIXDROP_WURL_REGEX.findAll(combined).forEach { match ->
            val cleaned = resolveRelativeOrProtocolUrl(pageUrl, JsUnpacker.cleanExtractedUrl(match.groupValues[1]))
            if (cleaned.startsWith("http") && isLikelyPlayableVideoUrl(cleaned, allowPrivate)) {
                results.add(
                    ResolvedStreamSource(
                        url = cleaned,
                        label = "MixDrop • Direct MP4",
                        qualityLabel = "HD MP4",
                        isHls = ".m3u8" in cleaned.lowercase(),
                        headers = headers,
                    ),
                )
            }
        }
        return results.distinctBy { it.url }
    }

    @OptIn(ExperimentalEncodingApi::class)
    fun parseVoeHtml(pageUrl: String, html: String, headers: Map<String, String>): VoeParsed {
        val redirect = VOE_REDIRECT_REGEX.find(html)?.groupValues?.getOrNull(1)
        val sources = LinkedHashMap<String, ResolvedStreamSource>()

        VOE_DIRECT_REGEX.findAll(html).forEach { match ->
            val url = JsUnpacker.cleanExtractedUrl(match.groupValues[1])
            if (isLikelyPlayableVideoUrl(url)) {
                val isHls = ".m3u8" in url.lowercase()
                sources[url] = ResolvedStreamSource(
                    url = url,
                    label = if (isHls) "VOE • Master HLS" else "VOE • Direct MP4",
                    qualityLabel = if (isHls) "HLS" else "MP4",
                    isHls = isHls,
                    headers = headers,
                )
            }
        }

        VOE_BASE64_REGEX.findAll(html).forEach { match ->
            val b64 = match.groupValues[1]
            val decoded = decodeBase64Utf8(b64).orEmpty()
            val cleaned = JsUnpacker.cleanExtractedUrl(decoded)
            if (cleaned.startsWith("http") && isLikelyPlayableVideoUrl(cleaned)) {
                val isHls = ".m3u8" in cleaned.lowercase()
                sources[cleaned] = ResolvedStreamSource(
                    url = cleaned,
                    label = if (isHls) "VOE • Decoded HLS" else "VOE • Decoded MP4",
                    qualityLabel = if (isHls) "HLS" else "MP4",
                    isHls = isHls,
                    headers = headers,
                )
            }
        }

        return VoeParsed(
            sources = sources.values.toList(),
            redirectUrl = redirect?.let { resolveRelativeOrProtocolUrl(pageUrl, it) },
        )
    }

    @OptIn(ExperimentalEncodingApi::class)
    fun parseMediaFireHtml(html: String, headers: Map<String, String>): List<ResolvedStreamSource> {
        val directHref = MEDIAFIRE_DL_HREF_REGEX.find(html)?.groupValues?.getOrNull(1)
        val scrambled = MEDIAFIRE_SCRAMBLED_REGEX.find(html)?.groupValues?.getOrNull(1)?.let { raw ->
            decodeBase64Utf8(raw)?.takeIf { it.startsWith("http") }
        }
        val rawUrl = directHref ?: scrambled ?: return emptyList()
        val url = JsUnpacker.cleanExtractedUrl(rawUrl)
        if (!StreamSecurityGuard.isSafeExtractedStreamUrl(url, allowPrivateNetwork = false)) {
            return emptyList()
        }
        return listOf(
            ResolvedStreamSource(
                url = url,
                label = "MediaFire • Direct Stream",
                qualityLabel = "Original",
                isHls = false,
                headers = headers,
            ),
        )
    }

    fun parseMp4UploadHtml(pageUrl: String, html: String, headers: Map<String, String>): List<ResolvedStreamSource> {
        val combined = (listOf(html) + JsUnpacker.unpackAll(html)).joinToString("\n")
        val urls = LinkedHashSet<String>()
        val allowPrivate = !StreamSecurityGuard.isPublicOriginUrl(pageUrl)
        MP4UPLOAD_SRC_REGEX.findAll(combined).forEach {
            val candidate = it.groupValues[1]
            if (isLikelyPlayableVideoUrl(candidate, allowPrivate)) urls.add(candidate)
        }
        parseStandardPackedOrEmbedHtml(pageUrl, combined, headers, "Mp4Upload").sources.forEach { urls.add(it.url) }
        return urls.map { url ->
            ResolvedStreamSource(
                url = url,
                label = "Mp4Upload • Direct MP4",
                qualityLabel = "HD MP4",
                isHls = ".m3u8" in url.lowercase(),
                headers = headers,
            )
        }
    }

    fun resolveRelativeOrProtocolUrl(baseUrl: String, rawTarget: String): String {
        val trimmed = rawTarget.trim()
        if (trimmed.isEmpty()) return ""
        return when {
            trimmed.startsWith("http://") || trimmed.startsWith("https://") -> trimmed
            trimmed.startsWith("//") -> "https:$trimmed"
            trimmed.startsWith("/") -> StreamHostDetector.extractOrigin(baseUrl) + trimmed
            else -> baseUrl.substringBeforeLast('/') + "/" + trimmed
        }
    }

    @OptIn(ExperimentalEncodingApi::class)
    private fun decodeBase64Utf8(raw: String): String? {
        val clean = raw.trim().let {
            val rem = it.length % 4
            if (rem == 0) it else it + "=".repeat(4 - rem)
        }
        return runCatching { Base64.Default.decode(clean).decodeToString() }.getOrNull()
            ?: runCatching { Base64.UrlSafe.decode(clean).decodeToString() }.getOrNull()
    }

    fun isLikelyPlayableVideoUrl(url: String, allowPrivateNetwork: Boolean = false): Boolean {
        val lower = url.lowercase()
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) return false
        if (AD_OR_ASSET_FRAGMENTS.any { it in lower }) return false
        if (!StreamSecurityGuard.isSafeExtractedStreamUrl(url, allowPrivateNetwork = allowPrivateNetwork)) {
            return false
        }
        val path = lower.substringBefore("?").substringBefore("#")
        if (path.endsWith(".jpg") || path.endsWith(".jpeg") || path.endsWith(".png") ||
            path.endsWith(".webp") || path.endsWith(".gif") || path.endsWith(".css") ||
            path.endsWith(".js") || path.endsWith(".svg") || path.endsWith(".vtt") || path.endsWith(".srt")
        ) {
            return false
        }
        return true
    }

    private fun inferQualityFromUrlOrLabel(label: String?, url: String): String {
        val candidate = listOfNotNull(label, url).joinToString(" ").lowercase()
        return when {
            "2160" in candidate || "4k" in candidate -> "4K"
            "1080" in candidate -> "1080p"
            "720" in candidate -> "720p"
            "480" in candidate -> "480p"
            "360" in candidate -> "360p"
            "master.m3u8" in candidate || ".m3u8" in candidate -> "Auto HLS"
            else -> "Direct"
        }
    }

    private fun qualityScore(label: String): Int {
        return when {
            "4k" in label.lowercase() || "2160" in label -> 2160
            "1080" in label -> 1080
            "720" in label -> 720
            "480" in label -> 480
            "360" in label -> 360
            "auto" in label.lowercase() || "hls" in label.lowercase() -> 900
            else -> 500
        }
    }

    data class DoodIntermediate(
        val passMd5Url: String,
        val token: String,
        val iframeUrl: String?,
    )

    data class VoeParsed(
        val sources: List<ResolvedStreamSource>,
        val redirectUrl: String?,
    )
}
