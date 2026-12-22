package dev.roxy.kryptonplayer.core.data.network.extractor

import com.google.gson.JsonParser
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
    private val DOOD_MAKE_PLAY_SUFFIX_REGEX = Regex(
        """makePlay[\s\S]*?return[^;]*?['"](\?token=[^'"]+)['"]""",
        RegexOption.IGNORE_CASE,
    )
    private val DOOD_USES_SECONDS_REGEX = Regex("""(?:Date\.now\(\)|getTime\(\))\s*/\s*1000""")
    private val DOOD_TOKEN_REGEX = Regex("""[?&]token=([^&'"\s]+)""")
    private val DOOD_REMOTE_TRACK_REGEX = Regex(
        """dsplayer\.addRemoteTextTrack\(\s*\{\s*src\s*:\s*['"]([^'"]+)['"]\s*,\s*label\s*:\s*['"]([^'"]*)['"]\s*,\s*kind\s*:\s*['"]captions['"]""",
        RegexOption.IGNORE_CASE,
    )
    private val HTML_TRACK_TAG_REGEX = Regex("""<track\b([^>]+)>""", RegexOption.IGNORE_CASE)
    private val TRACK_SRC_ATTR_REGEX = Regex("""\bsrc\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val TRACK_LABEL_ATTR_REGEX = Regex("""\blabel\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val TRACK_KIND_ATTR_REGEX = Regex("""\bkind\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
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
    private val VOE_APP_JSON_REGEX = Regex(
        """<script[^>]+type=["']application/json["'][^>]*>(.*?)</script>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    )
    private val VOE_MKGMA_REGEX = Regex("""MKGMa\s*=\s*["']([^"']+)["']""", RegexOption.DOT_MATCHES_ALL)
    private val VOE_A168C_REGEX = Regex("""a168c\s*=\s*['"]([^'"]+)['"]""", RegexOption.DOT_MATCHES_ALL)
    private val VOE_REDIRECT_REGEX = Regex(
        """window\.location\.href\s*=\s*['"](https?://[^'"]+)['"]""",
        RegexOption.IGNORE_CASE,
    )
    private val GOFILE_ID_REGEX = Regex("""gofile\.io(?:/\?c=|/d/|\?c=)([\da-zA-Z-]+)""")
    private val GOFILE_WT_REGEX = Regex("""appdata\.wt\s*=\s*["']([^"']+)["']""")
    private val GOFILE_WT_FALLBACK_REGEX = Regex("""\bwt\s*[:=]\s*["']([A-Za-z0-9_-]{8,})["']""")
    private val VIDARA_CODE_REGEX = Regex("""/(?:e|v|d)/([A-Za-z0-9_-]+)""")
    private val MP4UPLOAD_ID_REGEX = Regex("""mp4upload\.[a-z]+/(?:embed-|)([A-Za-z0-9]+)""", RegexOption.IGNORE_CASE)
    private val VOE_F7_PATTERNS = listOf("@$", "^^", "~@", "%?", "*~", "!!", "#&")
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
        val passMd5Url = resolveRelativeOrProtocolUrl(embedUrl, passPath)
        val rawQuerySuffix = DOOD_MAKE_PLAY_SUFFIX_REGEX.find(html)
            ?.groupValues?.getOrNull(1)
            ?.replace("&amp;", "&")
        val token = rawQuerySuffix?.let { DOOD_TOKEN_REGEX.find(it)?.groupValues?.getOrNull(1) }
            ?: DOOD_TOKEN_REGEX.find(html)?.groupValues?.getOrNull(1)
            ?: passPath.substringAfterLast('/').takeIf { it.isNotBlank() }
            ?: return null
        val allowPrivate = !StreamSecurityGuard.isPublicOriginUrl(embedUrl)
        val subtitles = DOOD_REMOTE_TRACK_REGEX.findAll(html).mapNotNull { match ->
            val label = match.groupValues[2].trim()
            if (label.length <= 1) return@mapNotNull null
            val subUrl = resolveRelativeOrProtocolUrl(embedUrl, JsUnpacker.cleanExtractedUrl(match.groupValues[1]))
            if (!subUrl.startsWith("http") ||
                !StreamSecurityGuard.isSafeExtractedStreamUrl(subUrl, allowPrivateNetwork = allowPrivate)
            ) {
                return@mapNotNull null
            }
            ResolvedSubtitleTrack(url = subUrl, label = label)
        }.distinctBy { it.url }.toList()
        val qualityLabel = Regex("""\b(\d{3,4}[pP])\b""")
            .find(JsUnpacker.extractHtmlTitle(html).orEmpty())
            ?.groupValues?.getOrNull(1)
            ?.lowercase()
        return DoodIntermediate(
            passMd5Url = passMd5Url,
            token = token,
            iframeUrl = IFRAME_SRC_REGEX.findAll(html)
                .map { resolveRelativeOrProtocolUrl(embedUrl, JsUnpacker.cleanExtractedUrl(it.groupValues[1])) }
                .firstOrNull { src ->
                    src.startsWith("http") &&
                        AD_OR_ASSET_FRAGMENTS.none { it in src.lowercase() } &&
                        !StreamSecurityGuard.inspectRequestUrl(src, blockPrivateNetwork = !allowPrivate).isBlocked &&
                        src != embedUrl
                },
            usesSecondsExpiry = DOOD_USES_SECONDS_REGEX.containsMatchIn(html),
            rawQuerySuffix = rawQuerySuffix,
            subtitles = subtitles,
            qualityLabel = qualityLabel,
        )
    }

    fun buildDoodFinalUrl(
        passMd5Prefix: String,
        token: String,
        randomSuffix: String,
        expiryMs: Long,
        rawQuerySuffix: String? = null,
    ): String? {
        val prefix = passMd5Prefix.trim()
        if (!prefix.startsWith("http") || prefix.any { it.isWhitespace() }) return null
        // ResolveURL doodstream.py: Cloudflare R2 / S3 pre-signed URLs must be returned verbatim.
        if ("cloudflarestorage." in prefix.lowercase()) {
            return prefix
        }
        val effectiveSuffix = rawQuerySuffix?.trim()?.takeIf { it.startsWith("?") }
        if (effectiveSuffix != null) {
            return when {
                effectiveSuffix.endsWith("expiry=", ignoreCase = true) -> "$prefix$randomSuffix$effectiveSuffix$expiryMs"
                "expiry=" in effectiveSuffix.lowercase() -> {
                    val refreshed = Regex("""expiry=[^&]*""", RegexOption.IGNORE_CASE)
                        .replace(effectiveSuffix, "expiry=$expiryMs")
                    "$prefix$randomSuffix$refreshed"
                }
                else -> "$prefix$randomSuffix$effectiveSuffix&expiry=$expiryMs"
            }
        }
        val cleanToken = token.trim()
        return when {
            cleanToken.startsWith("?token=", ignoreCase = true) && cleanToken.endsWith("expiry=", ignoreCase = true) ->
                "$prefix$randomSuffix$cleanToken$expiryMs"
            cleanToken.startsWith("?token=", ignoreCase = true) && "expiry=" in cleanToken.lowercase() -> {
                val refreshed = Regex("""expiry=[^&]*""", RegexOption.IGNORE_CASE)
                    .replace(cleanToken, "expiry=$expiryMs")
                "$prefix$randomSuffix$refreshed"
            }
            cleanToken.startsWith("?token=", ignoreCase = true) ->
                "$prefix$randomSuffix$cleanToken&expiry=$expiryMs"
            else -> "$prefix$randomSuffix?token=$cleanToken&expiry=$expiryMs"
        }
    }

    fun extractHtmlCaptionTracks(pageUrl: String, html: String): List<ResolvedSubtitleTrack> {
        val allowPrivate = !StreamSecurityGuard.isPublicOriginUrl(pageUrl)
        return HTML_TRACK_TAG_REGEX.findAll(html).mapNotNull { match ->
            val attrs = match.groupValues[1]
            val kind = TRACK_KIND_ATTR_REGEX.find(attrs)?.groupValues?.getOrNull(1)?.lowercase()
            if (kind != null && kind != "captions" && kind != "subtitles") return@mapNotNull null
            val rawSrc = TRACK_SRC_ATTR_REGEX.find(attrs)?.groupValues?.getOrNull(1) ?: return@mapNotNull null
            val subUrl = resolveRelativeOrProtocolUrl(pageUrl, JsUnpacker.cleanExtractedUrl(rawSrc))
            if (!subUrl.startsWith("http") ||
                !StreamSecurityGuard.isSafeExtractedStreamUrl(subUrl, allowPrivateNetwork = allowPrivate)
            ) {
                return@mapNotNull null
            }
            val label = TRACK_LABEL_ATTR_REGEX.find(attrs)?.groupValues?.getOrNull(1)?.trim()
                ?.takeIf { it.isNotBlank() } ?: "Subtitle"
            ResolvedSubtitleTrack(url = subUrl, label = label)
        }.distinctBy { it.url }.toList()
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

    fun extractVidaraFileCode(url: String): String? {
        val fromPath = VIDARA_CODE_REGEX.find(url)?.groupValues?.getOrNull(1)
        if (!fromPath.isNullOrBlank()) return fromPath
        val tail = url.substringBefore("?").substringBefore("#").trimEnd('/').substringAfterLast("/")
        return tail.takeIf { it.isNotBlank() && '.' !in it }
    }

    fun parseVidaraJson(
        pageUrl: String,
        jsonBody: String,
        headers: Map<String, String>,
    ): VidaraParsed? {
        val root = runCatching { JsonParser.parseString(jsonBody) }.getOrNull()
            ?.takeIf { it.isJsonObject }
            ?.asJsonObject ?: return null

        val rawStream = root.optString("streaming_url")?.takeIf { it.isNotBlank() }
            ?: root.optString("file")?.takeIf { it.isNotBlank() }
            ?: return null
        val cleanedUrl = resolveRelativeOrProtocolUrl(pageUrl, JsUnpacker.cleanExtractedUrl(rawStream))
        val allowPrivate = !StreamSecurityGuard.isPublicOriginUrl(pageUrl)
        if (!isLikelyPlayableVideoUrl(cleanedUrl, allowPrivateNetwork = allowPrivate)) return null

        val isHls = ".m3u8" in cleanedUrl.lowercase() || "master.txt" in cleanedUrl.lowercase()
        val isDash = ".mpd" in cleanedUrl.lowercase()
        val source = ResolvedStreamSource(
            url = cleanedUrl,
            label = when {
                isHls -> "Vidara • Master HLS"
                isDash -> "Vidara • DASH"
                else -> "Vidara • Direct MP4"
            },
            qualityLabel = when {
                isHls -> "HLS"
                isDash -> "DASH"
                else -> "MP4"
            },
            isHls = isHls,
            isDash = isDash,
            headers = headers,
        )

        val subtitles = mutableListOf<ResolvedSubtitleTrack>()
        root.get("subtitles")?.takeIf { it.isJsonArray }?.asJsonArray?.forEach { elem ->
            val obj = elem.takeIf { it.isJsonObject }?.asJsonObject ?: return@forEach
            val subRaw = obj.optString("file_path")?.takeIf { it.isNotBlank() }
                ?: obj.optString("file")?.takeIf { it.isNotBlank() }
                ?: return@forEach
            val subUrl = resolveRelativeOrProtocolUrl(pageUrl, JsUnpacker.cleanExtractedUrl(subRaw))
            val lang = obj.optString("language")?.takeIf { it.isNotBlank() }
                ?: obj.optString("label")?.takeIf { it.isNotBlank() }
                ?: "Subtitle"
            if (subUrl.startsWith("http") &&
                StreamSecurityGuard.isSafeExtractedStreamUrl(subUrl, allowPrivateNetwork = allowPrivate)
            ) {
                subtitles.add(ResolvedSubtitleTrack(url = subUrl, label = lang, language = lang))
            }
        }

        val thumb = root.optString("thumbnail")
            ?.takeIf { it.isNotBlank() }
            ?.let { resolveRelativeOrProtocolUrl(pageUrl, JsUnpacker.cleanExtractedUrl(it)) }
            ?.takeIf { it.startsWith("http") }

        return VidaraParsed(
            title = root.optString("title")?.takeIf { it.isNotBlank() },
            thumbnailUrl = thumb,
            sources = listOf(source),
            subtitles = subtitles.distinctBy { it.url },
        )
    }

    fun extractGoFileContentId(url: String): String? {
        return GOFILE_ID_REGEX.find(url)?.groupValues?.getOrNull(1)
    }

    fun parseGoFileConfigWebsiteToken(configJs: String): String? {
        return GOFILE_WT_REGEX.find(configJs)?.groupValues?.getOrNull(1)
            ?: GOFILE_WT_FALLBACK_REGEX.find(configJs)?.groupValues?.getOrNull(1)
    }

    fun normalizeMp4UploadEmbedUrl(url: String): String {
        val id = MP4UPLOAD_ID_REGEX.find(url)?.groupValues?.getOrNull(1) ?: return url
        val origin = StreamHostDetector.extractOrigin(url).ifBlank { "https://www.mp4upload.com" }
        return "$origin/embed-$id.html"
    }

    @OptIn(ExperimentalEncodingApi::class)
    fun parseVoeHtml(pageUrl: String, html: String, headers: Map<String, String>): VoeParsed {
        val redirect = VOE_REDIRECT_REGEX.find(html)?.groupValues?.getOrNull(1)
        val allowPrivate = !StreamSecurityGuard.isPublicOriginUrl(pageUrl)
        val sources = LinkedHashMap<String, ResolvedStreamSource>()

        fun addVoeSource(rawUrl: String, labelPrefix: String) {
            val cleaned = resolveRelativeOrProtocolUrl(pageUrl, JsUnpacker.cleanExtractedUrl(rawUrl))
            if (!cleaned.startsWith("http") || !isLikelyPlayableVideoUrl(cleaned, allowPrivate)) return
            if (cleaned in sources) return
            val isHls = ".m3u8" in cleaned.lowercase()
            sources[cleaned] = ResolvedStreamSource(
                url = cleaned,
                label = if (isHls) "VOE • $labelPrefix HLS" else "VOE • $labelPrefix MP4",
                qualityLabel = if (isHls) "HLS" else "MP4",
                isHls = isHls,
                headers = headers,
            )
        }

        fun consumeDecodedVoePayload(decoded: String, labelPrefix: String) {
            val jsonObj = runCatching { JsonParser.parseString(decoded) }.getOrNull()
                ?.takeIf { it.isJsonObject }
                ?.asJsonObject
            if (jsonObj != null) {
                val directAllowed = !jsonObj.has("direct_access_allowed") ||
                    runCatching { jsonObj.get("direct_access_allowed").asBoolean }.getOrDefault(true)
                jsonObj.optString("source")?.takeIf { it.isNotBlank() }?.let { addVoeSource(it, labelPrefix) }
                jsonObj.optString("hls")?.takeIf { it.isNotBlank() }?.let { addVoeSource(it, labelPrefix) }
                if (directAllowed) {
                    jsonObj.optString("direct_access_url")?.takeIf { it.isNotBlank() }?.let { addVoeSource(it, labelPrefix) }
                    jsonObj.optString("mp4")?.takeIf { it.isNotBlank() }?.let { addVoeSource(it, labelPrefix) }
                }
                if (sources.isNotEmpty()) return
            }
            RAW_MEDIA_URL_REGEX.findAll(decoded).forEach { addVoeSource(it.value, labelPrefix) }
        }

        // 1. CloudStream Voe.kt decryptF7 (application/json obfuscated array)
        VOE_APP_JSON_REGEX.findAll(html).forEach { match ->
            val rawScript = match.groupValues[1].trim()
            val encoded = if ("[\"" in rawScript && "\"]" in rawScript) {
                rawScript.substringAfter("[\"").substringBeforeLast("\"]")
            } else {
                rawScript.trim('"', '\'', '[', ']')
            }
            if (encoded.length >= 16) {
                decryptVoeF7(encoded)?.let { consumeDecodedVoePayload(it, "Decoded") }
            }
        }

        // 2. voe-dl Method 7: MKGMa="..."
        VOE_MKGMA_REGEX.findAll(html).forEach { match ->
            decryptVoeF7(match.groupValues[1], replaceSymbolPatterns = false)
                ?.let { consumeDecodedVoePayload(it, "Decoded") }
        }

        // 3. voe-dl Method 6: a168c='...' (base64 -> reverse)
        VOE_A168C_REGEX.findAll(html).forEach { match ->
            decodeBase64Utf8(match.groupValues[1])?.reversed()
                ?.let { consumeDecodedVoePayload(it, "Decoded") }
        }

        // 4. Legacy direct URLs & plain base64 sources
        VOE_DIRECT_REGEX.findAll(html).forEach { match ->
            addVoeSource(match.groupValues[1], "Master")
        }

        VOE_BASE64_REGEX.findAll(html).forEach { match ->
            decodeBase64Utf8(match.groupValues[1])?.let { addVoeSource(it, "Decoded") }
        }

        return VoeParsed(
            sources = sources.values.toList(),
            redirectUrl = redirect?.let { resolveRelativeOrProtocolUrl(pageUrl, it) },
        )
    }

    /**
     * Exact CloudStream Voe.kt `decryptF7` pipeline:
     * rot13 -> replace marker patterns with "_" -> strip "_" -> base64 -> char shift -3 -> reverse -> base64.
     */
    internal fun decryptVoeF7(encoded: String, replaceSymbolPatterns: Boolean = true): String? {
        return runCatching {
            val v1 = buildString(encoded.length) {
                for (c in encoded) {
                    append(
                        when (c) {
                            in 'A'..'Z' -> ((c - 'A' + 13) % 26 + 'A'.code).toChar()
                            in 'a'..'z' -> ((c - 'a' + 13) % 26 + 'a'.code).toChar()
                            else -> c
                        },
                    )
                }
            }
            val v2 = if (replaceSymbolPatterns) {
                VOE_F7_PATTERNS.fold(v1) { acc, pat -> acc.replace(pat, "_") }
            } else {
                v1
            }
            val v3 = v2.replace("_", "")
            val v4 = decodeBase64Utf8(v3) ?: return null
            val v5 = buildString(v4.length) {
                for (c in v4) append((c.code - 3).toChar())
            }
            val v6 = v5.reversed()
            decodeBase64Utf8(v6)
        }.getOrNull()
    }

    private fun com.google.gson.JsonObject.optString(key: String): String? {
        val elem = get(key) ?: return null
        if (!elem.isJsonPrimitive) return null
        return runCatching { elem.asString }.getOrNull()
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
        val clean = raw.filterNot(Char::isWhitespace).let {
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
        val usesSecondsExpiry: Boolean = false,
        val rawQuerySuffix: String? = null,
        val subtitles: List<ResolvedSubtitleTrack> = emptyList(),
        val qualityLabel: String? = null,
    )

    data class VidaraParsed(
        val title: String?,
        val thumbnailUrl: String?,
        val sources: List<ResolvedStreamSource>,
        val subtitles: List<ResolvedSubtitleTrack>,
    )

    data class VoeParsed(
        val sources: List<ResolvedStreamSource>,
        val redirectUrl: String?,
    )
}
