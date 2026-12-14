package dev.roxy.kryptonplayer.core.data.update

import androidx.annotation.Keep
import com.google.gson.annotations.SerializedName
import java.net.URI
import java.util.Locale

@Keep
data class ReleaseHighlightItem(
    @field:SerializedName("id") val id: String,
    @field:SerializedName("eyebrow") val eyebrow: String,
    @field:SerializedName("title") val title: String,
    @field:SerializedName("description") val description: String,
    @field:SerializedName("imageUrl") val imageUrl: String? = null,
    @field:SerializedName("paletteIndex") val paletteIndex: Int = 0,
    @field:SerializedName("iconKey") val iconKey: String = "sparkle",
)

@Keep
data class WhatsNewPayload(
    @field:SerializedName("versionName") val versionName: String,
    @field:SerializedName("versionCode") val versionCode: Int,
    @field:SerializedName("tagName") val tagName: String,
    @field:SerializedName("releaseDate") val releaseDate: String,
    @field:SerializedName("releaseUrl") val releaseUrl: String,
    @field:SerializedName("rawMarkdown") val rawMarkdown: String,
    @field:SerializedName("galleryImageUrls") val galleryImageUrls: List<String> = emptyList(),
    @field:SerializedName("highlights") val highlights: List<ReleaseHighlightItem> = emptyList(),
    @field:SerializedName("isFromRemote") val isFromRemote: Boolean = false,
)

/**
 * Parses GitHub Release markdown notes, HTML `<img>` tags, and release image assets into
 * structured [ReleaseHighlightItem] cards and deduplicated gallery image URLs.
 */
object GitHubReleaseHighlights {

    const val MAX_HIGHLIGHTS = 7
    const val PALETTE_COUNT = 6

    private const val DEFAULT_RELEASES_URL = "https://github.com/RoxyBasicNeedBot/Krypton-Player/releases"

    private val IMAGE_EXTENSIONS = setOf("png", "jpg", "jpeg", "webp", "gif")

    private val BADGE_HOST_FRAGMENTS = listOf(
        "img.shields.io",
        "shields.io",
        "badgen.net",
        "badge.fury.io",
        "komarev.com",
        "hits.seeyoufarm.com",
        "visitor-badge",
        "codecov.io",
        "coveralls.io",
        "sonarcloud.io",
        "travis-ci.org",
        "travis-ci.com",
        "circleci.com",
        "app.codacy.com",
        "api.codeclimate.com",
        "david-dm.org",
        "contrib.rocks",
        "star-history.com",
        "avatars.githubusercontent.com",
    )

    private val GITHUB_HTTPS_HOSTS = setOf(
        "github.com",
        "www.github.com",
        "raw.githubusercontent.com",
        "user-images.githubusercontent.com",
        "private-user-images.githubusercontent.com",
        "camo.githubusercontent.com",
        "github.githubassets.com",
    )

    private val GENERIC_WRAPPER_TITLES = setOf(
        "what's new",
        "whats new",
        "what's changed",
        "whats changed",
        "changelog",
        "change log",
        "release notes",
        "highlights",
        "updates",
        "summary",
        "overview",
        "features",
        "new features",
        "improvements",
    )

    private val BOILERPLATE_SECTION_TITLES = setOf(
        "full changelog",
        "checksums",
        "sha256",
        "sha-256",
        "sha256 checksums",
        "downloads",
        "assets",
        "verification",
        "new contributors",
    )

    private val HTML_IMG_TAG_REGEX = Regex("""(?is)<\s*img\b([^>]*)/?>""")
    private val HTML_PICTURE_TAG_REGEX = Regex("""(?is)<\s*/?\s*(?:picture|source)\b[^>]*>""")
    private val HTML_ATTR_REGEX = Regex("""(?is)([a-zA-Z_:][a-zA-Z0-9_.:-]*)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s"'=<>`]+))""")
    private val REF_DEF_REGEX = Regex("""(?m)^\s*\[([^\]]+)\]:\s*<?([^\s>]+)>?(?:\s+(?:"[^"]*"|'[^']*'|\([^)]*\)))?\s*$""")
    private val REF_IMAGE_REGEX = Regex("""!\[([^\]]*)\]\[([^\]]*)\]""")
    private val LINKED_IMAGE_BADGE_REGEX = Regex("""\[\s*!\[([^\]]*)\]\(([^)]+)\)\s*\]\([^)]+\)""")
    private val MARKDOWN_LINK_REGEX = Regex("""\[([^\]]+)\]\(([^)]+)\)""")
    private val HEADING_REGEX = Regex("""^\s{0,3}(#{1,6})\s+(.+?)\s*#*\s*$""")
    private val TOP_BULLET_REGEX = Regex("""^\s{0,1}(?:[-*+\u2022]|\d+\.)\s+(.+)$""")
    private val SUB_BULLET_REGEX = Regex("""^(?:\s{2,}|\t)(?:[-*+\u2022]|\d+\.)\s+(.+)$""")
    private val GITHUB_BLOB_REGEX = Regex("""(?i)^https?://(?:www\.)?github\.com/([^/]+)/([^/]+)/(?:blob|raw)/(.+)$""")
    private val BARE_URL_REGEX = Regex("""(?i)\bhttps?://[^\s<>()\[\]"']+""")
    private val FULL_CHANGELOG_LINE_REGEX = Regex("""(?im)^\s*\*{0,2}full\s+changelog\*{0,2}\s*:\s*https?://\S+.*$""")
    private val PR_ATTRIBUTION_REGEX = Regex("""(?i)\s+by\s+@[A-Za-z0-9_.-]+\s+in\s+https?://github\.com/\S+""")
    private val HORIZONTAL_RULE_REGEX = Regex("""^\s*(?:[-*_]\s*){3,}$""")
    private val BLOCK_HTML_BREAK_REGEX = Regex("""(?is)<\s*(?:br\s*/?|/\s*(?:p|div|li|tr|h[1-6]|blockquote)|p\b[^>]*|div\b[^>]*)\s*>""")
    private val ANY_HTML_TAG_REGEX = Regex("""(?is)<[^>]+>""")
    private val HTML_ANCHOR_REGEX = Regex("""(?is)<\s*a\b[^>]*>(.*?)<\s*/\s*a\s*>""")
    private val EMOJI_CHAR_REGEX = Regex("""[\uD83C-\uD83E][\uDC00-\uDFFF]|[\u2600-\u27BF]|\uFE0F|\u200D|\u20E3""")

    private data class CategorySpec(
        val iconKey: String,
        val categoryLabel: String,
        val preferredPaletteIndex: Int,
        val keywords: Set<String>,
    )

    private val CATEGORY_SPECS = listOf(
        CategorySpec(
            iconKey = "playback",
            categoryLabel = "PLAYBACK",
            preferredPaletteIndex = 0,
            keywords = setOf(
                "playback", "player", "video", "audio", "mpv", "hdr", "hdr10", "dolby",
                "codec", "hevc", "av1", "vp9", "pip", "gesture", "gestures", "seek",
                "seeking", "volume", "brightness", "equalizer", "chapter", "chapters",
                "playlist", "zoom", "aspect", "frame", "audio track", "decoder",
            ),
        ),
        CategorySpec(
            iconKey = "cloud",
            categoryLabel = "CLOUD",
            preferredPaletteIndex = 2,
            keywords = setOf(
                "cloud", "drive", "gdrive", "google drive", "webdav", "smb", "ftp",
                "sftp", "nfs", "telegram", "stream", "streaming", "network", "server",
                "remote", "sync", "stremio", "addon", "proxy", "offline",
            ),
        ),
        CategorySpec(
            iconKey = "cast",
            categoryLabel = "CAST",
            preferredPaletteIndex = 3,
            keywords = setOf(
                "cast", "casting", "chromecast", "dlna", "upnp", "tv", "android tv",
                "miracast", "airplay", "wireless", "receiver",
            ),
        ),
        CategorySpec(
            iconKey = "subtitle",
            categoryLabel = "SUBTITLES",
            preferredPaletteIndex = 4,
            keywords = setOf(
                "subtitle", "subtitles", "caption", "captions", "srt", "ass", "ssa",
                "vtt", "opensubtitles", "translate", "translation", "lyrics", "lyric",
                "font", "fonts", "encoding", "utf-8",
            ),
        ),
        CategorySpec(
            iconKey = "speed",
            categoryLabel = "PERFORMANCE",
            preferredPaletteIndex = 5,
            keywords = setOf(
                "speed", "fast", "faster", "performance", "latency", "startup", "launch",
                "memory", "ram", "battery", "smooth", "60fps", "120fps", "hardware",
                "vulkan", "opengl", "cache", "buffer", "buffering", "optimization",
                "optimize", "optimized", "2x", "boost", "quicker",
            ),
        ),
        CategorySpec(
            iconKey = "palette",
            categoryLabel = "DESIGN",
            preferredPaletteIndex = 1,
            keywords = setOf(
                "theme", "themes", "ui", "ux", "design", "glass", "liquid", "material",
                "color", "colors", "palette", "dark", "amoled", "blur", "animation",
                "animations", "layout", "artwork", "poster", "tmdb", "imdb", "carousel",
                "card", "cards", "sheet", "icon",
            ),
        ),
        CategorySpec(
            iconKey = "security",
            categoryLabel = "SECURITY",
            preferredPaletteIndex = 2,
            keywords = setOf(
                "security", "privacy", "sha256", "sha-256", "checksum", "signature",
                "verify", "verified", "verification", "encrypt", "encrypted", "lock",
                "pin", "biometric", "auth", "oauth", "token", "certificate", "signing",
                "permission", "safe",
            ),
        ),
    )

    private data class RawSection(
        val heading: String?,
        val lines: List<String>,
        val images: List<String>,
    )

    private data class ParsedMarkdownImage(
        val startIndex: Int,
        val endIndex: Int,
        val alt: String,
        val url: String,
    )

    /**
     * Normalizes and validates a candidate image URL (including bare GitHub `/blob/` or `/raw/`
     * file URLs, protocol-relative URLs, angle-bracket wrappers, and HTML `&amp;` entities).
     * Returns `null` when the input is blank, malformed, or uses a non-HTTP(S) scheme.
     */
    fun sanitizeImageUrl(rawUrl: String?): String? {
        if (rawUrl.isNullOrBlank()) return null

        var candidate = rawUrl.trim()
        if (candidate.startsWith("<") && candidate.endsWith(">") && candidate.length > 2) {
            candidate = candidate.substring(1, candidate.length - 1).trim()
        }
        if ((candidate.startsWith("\"") && candidate.endsWith("\"")) ||
            (candidate.startsWith("'") && candidate.endsWith("'"))
        ) {
            if (candidate.length > 2) {
                candidate = candidate.substring(1, candidate.length - 1).trim()
            }
        }

        candidate = candidate
            .replace("&amp;", "&")
            .replace("&#38;", "&")
            .replace(" ", "%20")

        if (candidate.startsWith("//")) {
            candidate = "https:$candidate"
        }

        val lower = candidate.lowercase(Locale.ROOT)
        if (!lower.startsWith("https://") && !lower.startsWith("http://")) {
            return null
        }

        val blobMatch = GITHUB_BLOB_REGEX.matchEntire(candidate)
        if (blobMatch != null) {
            val owner = blobMatch.groupValues[1]
            val repo = blobMatch.groupValues[2]
            val tail = blobMatch.groupValues[3]
            val cleanedTail = stripRawTrueQueryParam(tail)
            candidate = "https://raw.githubusercontent.com/$owner/$repo/$cleanedTail"
        }

        val parsedUri = runCatching { URI(candidate) }.getOrNull() ?: return null
        val host = parsedUri.host?.lowercase(Locale.ROOT)?.takeIf { it.isNotBlank() } ?: return null
        if (candidate.startsWith("http://", ignoreCase = true) && host in GITHUB_HTTPS_HOSTS) {
            candidate = "https://" + candidate.substring("http://".length)
        }

        return candidate
    }

    /**
     * Returns `true` when [url] (or its surrounding metadata) represents a CI status badge,
     * shields.io pill, contributor avatar, tracking pixel, or tiny UI icon rather than a
     * feature screenshot.
     */
    fun isBadgeOrTrackingUrl(
        url: String,
        altText: String = "",
        widthAttr: Int? = null,
        heightAttr: Int? = null,
    ): Boolean {
        if (widthAttr != null && widthAttr in 1..47) return true
        if (heightAttr != null && heightAttr in 1..47) return true

        val lowerUrl = url.lowercase(Locale.ROOT)
        val parsedUri = runCatching { URI(lowerUrl) }.getOrNull()
        val host = parsedUri?.host.orEmpty()
        val path = parsedUri?.path.orEmpty()

        if (BADGE_HOST_FRAGMENTS.any { fragment -> host == fragment || host.endsWith(".$fragment") || lowerUrl.contains(fragment) }) {
            return true
        }

        if (host.contains("github.com") &&
            (path.contains("/actions/workflows/") || path.contains("/workflows/")) &&
            (path.contains("badge") || lowerUrl.endsWith(".svg"))
        ) {
            return true
        }

        if (host.contains("github.githubassets.com") && path.contains("/icons/")) {
            return true
        }

        if (path.endsWith("/badge.svg") || path.endsWith("/badge.png") || lowerUrl.contains("1x1.") || lowerUrl.contains("tracking-pixel")) {
            return true
        }

        val lowerAlt = altText.trim().lowercase(Locale.ROOT)
        if (host.contains("camo.githubusercontent.com") &&
            (lowerAlt == "build" || lowerAlt == "ci" || lowerAlt == "license" || lowerAlt == "downloads" || lowerAlt.endsWith(" badge"))
        ) {
            return true
        }

        return false
    }

    /**
     * Extracts valid non-badge image URLs from Markdown `![alt](url)` syntax, reference-style
     * images, and bare GitHub image URLs placed in [markdown].
     */
    fun extractMarkdownImageUrls(markdown: String?): List<String> {
        if (markdown.isNullOrBlank()) return emptyList()
        val result = LinkedHashSet<String>()
        val refMap = parseReferenceDefinitions(markdown)

        for (parsed in scanMarkdownImages(markdown)) {
            val sanitized = sanitizeImageUrl(parsed.url) ?: continue
            if (!isBadgeOrTrackingUrl(sanitized, parsed.alt)) {
                result.add(sanitized)
            }
        }

        REF_IMAGE_REGEX.findAll(markdown).forEach { match ->
            val alt = match.groupValues[1]
            val key = match.groupValues[2].ifBlank { alt }.trim().lowercase(Locale.ROOT)
            val rawUrl = refMap[key] ?: return@forEach
            val sanitized = sanitizeImageUrl(rawUrl) ?: return@forEach
            if (!isBadgeOrTrackingUrl(sanitized, alt)) {
                result.add(sanitized)
            }
        }

        // Also capture standalone bare GitHub image URLs (e.g. pasted user-attachments or raw PNG links)
        val strippedLinksAndImages = stripMarkdownImageAndLinkSyntaxForBareScan(markdown)
        BARE_URL_REGEX.findAll(strippedLinksAndImages).forEach { match ->
            val raw = match.value.trimEnd('.', ',', ';', ')', ']')
            if (isLikelyBareImageUrl(raw)) {
                val sanitized = sanitizeImageUrl(raw) ?: return@forEach
                if (!isBadgeOrTrackingUrl(sanitized)) {
                    result.add(sanitized)
                }
            }
        }

        return result.toList()
    }

    /**
     * Extracts valid non-badge image URLs from HTML `<img ... src="...">` tags (including single
     * quotes, double quotes, and multiline tags).
     */
    fun extractHtmlImageUrls(markdownOrHtml: String?): List<String> {
        if (markdownOrHtml.isNullOrBlank()) return emptyList()
        val result = LinkedHashSet<String>()

        HTML_IMG_TAG_REGEX.findAll(markdownOrHtml).forEach { match ->
            val attrsText = match.groupValues[1]
            val attrs = parseHtmlAttributes(attrsText)
            val src = attrs["src"] ?: attrs["data-src"] ?: return@forEach
            val alt = attrs["alt"].orEmpty()
            val width = attrs["width"]?.removeSuffix("px")?.trim()?.toIntOrNull()
            val height = attrs["height"]?.removeSuffix("px")?.trim()?.toIntOrNull()

            val sanitized = sanitizeImageUrl(src) ?: return@forEach
            if (!isBadgeOrTrackingUrl(sanitized, alt, width, height)) {
                result.add(sanitized)
            }
        }

        return result.toList()
    }

    /**
     * Extracts image URLs from GitHub Release [assets] where `content_type` starts with
     * `image/` or the asset filename ends with `.png`, `.jpg`, `.jpeg`, `.webp`, or `.gif`.
     */
    fun extractAssetImageUrls(assets: List<GitHubAssetDto>): List<String> {
        if (assets.isEmpty()) return emptyList()
        val result = LinkedHashSet<String>()
        for (asset in assets) {
            val isImageContentType = asset.contentType?.trim()?.startsWith("image/", ignoreCase = true) == true
            val isImageExt = hasImageExtension(asset.name)
            if (!isImageContentType && !isImageExt) continue

            val rawUrl = asset.browserDownloadUrl.ifBlank { asset.url.orEmpty() }
            val sanitized = sanitizeImageUrl(rawUrl) ?: continue
            if (!isBadgeOrTrackingUrl(sanitized, asset.name)) {
                result.add(sanitized)
            }
        }
        return result.toList()
    }

    /**
     * Extracts and deduplicates all feature image URLs across [markdown] (both Markdown and HTML
     * image syntax) and GitHub Release [assets].
     */
    fun extractReleaseImageUrls(
        markdown: String?,
        assets: List<GitHubAssetDto> = emptyList(),
    ): List<String> {
        val result = LinkedHashSet<String>()
        result.addAll(extractMarkdownImageUrls(markdown))
        result.addAll(extractHtmlImageUrls(markdown))
        result.addAll(extractAssetImageUrls(assets))
        return result.toList()
    }

    /**
     * Strips markdown image/HTML tags, bold/italic markers, PR attribution boilerplate, and
     * decorative emojis while keeping readable text and normalized `•` bullet summaries.
     */
    fun cleanMarkdownText(markdown: String?): String {
        if (markdown.isNullOrBlank()) return ""

        var text = markdown.replace("\r\n", "\n").replace("\r", "\n")

        // Remove reference link/image definitions
        text = REF_DEF_REGEX.replace(text, "")

        // Remove Full Changelog footer lines
        text = FULL_CHANGELOG_LINE_REGEX.replace(text, "")

        // Remove linked image badges first: [![alt](img)](link), then remaining markdown images
        text = LINKED_IMAGE_BADGE_REGEX.replace(text, "")
        text = removeMarkdownImages(text)
        text = text.replace(Regex("""\[\s*\]\([^)]+\)"""), "")
        text = REF_IMAGE_REGEX.replace(text, "")

        // Remove HTML <img> tags and <picture>/<source> wrappers
        text = HTML_IMG_TAG_REGEX.replace(text, "")
        text = HTML_PICTURE_TAG_REGEX.replace(text, "")

        // Preserve anchor inner text, convert block tags to breaks, then strip remaining HTML
        text = HTML_ANCHOR_REGEX.replace(text) { it.groupValues[1] }
        text = BLOCK_HTML_BREAK_REGEX.replace(text, "\n")
        text = ANY_HTML_TAG_REGEX.replace(text, "")
        text = unescapeHtmlEntities(text)

        // Convert markdown links [label](url) -> label
        text = MARKDOWN_LINK_REGEX.replace(text) { it.groupValues[1] }

        // Remove standalone bare image URLs that were embedded directly as release visuals
        text = BARE_URL_REGEX.replace(text) { match ->
            if (isLikelyBareImageUrl(match.value.trimEnd('.', ',', ';', ')', ']'))) "" else match.value
        }

        // Strip trailing GitHub PR attribution ("by @user in https://github.com/.../pull/12")
        text = PR_ATTRIBUTION_REGEX.replace(text, "")

        // Strip fenced code block markers
        text = text.replace(Regex("""(?m)^\s*```[A-Za-z0-9_-]*\s*$"""), "")

        val cleanedLines = mutableListOf<String>()
        for (rawLine in text.lines()) {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty()) {
                if (cleanedLines.isNotEmpty() && cleanedLines.last().isNotEmpty()) {
                    cleanedLines.add("")
                }
                continue
            }
            if (HORIZONTAL_RULE_REGEX.matches(trimmed)) continue

            var line = trimmed
            // Remove blockquote prefix
            line = line.replace(Regex("""^(?:>\s*)+"""), "")
            // Remove ATX heading markers
            line = line.replace(Regex("""^#{1,6}\s+"""), "").replace(Regex("""\s+#+$"""), "")

            val isBullet = TOP_BULLET_REGEX.matches(rawLine) || SUB_BULLET_REGEX.matches(rawLine)
            if (isBullet) {
                line = line.replace(Regex("""^(?:[-*+\u2022]|\d+\.)\s+"""), "")
            }

            line = stripInlineMarkdownFormatting(line)
            line = stripDecorativeEmojis(line)
            line = line.replace(Regex("""[ \t]{2,}"""), " ").trim()

            if (line.isBlank()) continue
            cleanedLines.add(if (isBullet) "\u2022 $line" else line)
        }

        while (cleanedLines.isNotEmpty() && cleanedLines.last().isEmpty()) {
            cleanedLines.removeAt(cleanedLines.lastIndex)
        }

        return cleanedLines.joinToString("\n")
    }

    /**
     * Parses [markdown] release notes into up to [MAX_HIGHLIGHTS] cohesive [ReleaseHighlightItem]
     * cards. Falls back to [buildFallbackHighlights] when [markdown] has no usable content.
     */
    fun parseHighlights(
        markdown: String?,
        versionName: String,
        extraImageUrls: List<String> = emptyList(),
    ): List<ReleaseHighlightItem> {
        val cleanVersion = normalizeDisplayVersion(versionName)
        val sanitizedExtras = extraImageUrls.mapNotNull { sanitizeImageUrl(it) }
            .filterNot { isBadgeOrTrackingUrl(it) }
            .distinct()

        if (markdown.isNullOrBlank()) {
            return pairFallbackWithImages(buildFallbackHighlights(cleanVersion), sanitizedExtras)
        }

        val normalized = markdown.replace("\r\n", "\n").replace("\r", "\n")
        val rawSections = splitIntoSections(normalized)

        val candidateCards = buildCardsFromSections(rawSections, cleanVersion)
        if (candidateCards.isEmpty()) {
            val allBodyImages = extractReleaseImageUrls(normalized)
            return pairFallbackWithImages(
                buildFallbackHighlights(cleanVersion),
                (allBodyImages + sanitizedExtras).distinct(),
            )
        }

        // Pair remaining unused images cleanly with cards that don't yet have an inline image
        val usedImages = candidateCards.mapNotNullTo(mutableSetOf()) { it.imageUrl }
        val pool = LinkedHashSet<String>()
        for (section in rawSections) {
            section.images.forEach { if (it !in usedImages) pool.add(it) }
        }
        extractReleaseImageUrls(normalized).forEach { if (it !in usedImages) pool.add(it) }
        sanitizedExtras.forEach { if (it !in usedImages) pool.add(it) }

        val unusedIterator = pool.iterator()
        return candidateCards.map { item ->
            if (item.imageUrl == null && unusedIterator.hasNext()) {
                val nextImg = unusedIterator.next()
                usedImages.add(nextImg)
                item.copy(imageUrl = nextImg)
            } else {
                item
            }
        }
    }

    /**
     * Parses a full [GitHubReleaseDto] (body markdown + release assets) into a [WhatsNewPayload].
     */
    fun parseRelease(
        release: GitHubReleaseDto,
        fallbackVersionName: String = "",
        fallbackVersionCode: Int = 0,
        defaultReleaseUrl: String = DEFAULT_RELEASES_URL,
    ): WhatsNewPayload {
        val cleanVersion = VersionComparator.cleanTag(release.tagName)
            .ifBlank { VersionComparator.cleanTag(fallbackVersionName) }
        val parsedCode = VersionComparator.extractVersionCode(
            tag = release.tagName,
            name = release.name,
            body = release.body,
        )
        val effectiveCode = if (parsedCode > 0) parsedCode else fallbackVersionCode
        val rawBody = release.body?.trim().orEmpty()
        val assetImages = extractAssetImageUrls(release.assets)
        val galleryImages = extractReleaseImageUrls(rawBody, release.assets)
        val highlights = parseHighlights(
            markdown = rawBody,
            versionName = cleanVersion,
            extraImageUrls = assetImages,
        )
        val hasRemoteContent = rawBody.isNotBlank() || galleryImages.isNotEmpty()

        return WhatsNewPayload(
            versionName = cleanVersion,
            versionCode = effectiveCode,
            tagName = release.tagName.ifBlank { if (cleanVersion.isNotBlank()) "v$cleanVersion" else "" },
            releaseDate = release.publishedAt.orEmpty(),
            releaseUrl = release.htmlUrl?.takeIf { it.isNotBlank() } ?: defaultReleaseUrl,
            rawMarkdown = rawBody,
            galleryImageUrls = galleryImages,
            highlights = highlights,
            isFromRemote = hasRemoteContent,
        )
    }

    /**
     * Converts an [AppUpdateInfo] (which already carries pre-extracted `imageUrls` and `changelog`)
     * into a [WhatsNewPayload].
     */
    fun fromUpdateInfo(
        info: AppUpdateInfo,
        isFromRemote: Boolean = info.changelog.isNotBlank() || info.imageUrls.isNotEmpty(),
    ): WhatsNewPayload {
        val cleanVersion = VersionComparator.cleanTag(info.versionName)
            .ifBlank { VersionComparator.cleanTag(info.tagName) }
        val sanitizedInfoImages = info.imageUrls.mapNotNull { sanitizeImageUrl(it) }
            .filterNot { isBadgeOrTrackingUrl(it) }
            .distinct()
        val bodyImages = extractReleaseImageUrls(info.changelog)
        val galleryImages = (bodyImages + sanitizedInfoImages).distinct()
        val highlights = parseHighlights(
            markdown = info.changelog,
            versionName = cleanVersion,
            extraImageUrls = sanitizedInfoImages,
        )

        return WhatsNewPayload(
            versionName = cleanVersion,
            versionCode = info.versionCode,
            tagName = info.tagName.ifBlank { if (cleanVersion.isNotBlank()) "v$cleanVersion" else "" },
            releaseDate = info.releaseDate,
            releaseUrl = info.releaseUrl.ifBlank { DEFAULT_RELEASES_URL },
            rawMarkdown = info.changelog.trim(),
            galleryImageUrls = galleryImages,
            highlights = highlights,
            isFromRemote = isFromRemote && (info.changelog.isNotBlank() || galleryImages.isNotEmpty()),
        )
    }

    /**
     * Curated offline fallback highlights for Krypton Player so the carousel stays rich and
     * complete even when release notes are absent or the device launches offline.
     */
    fun buildFallbackHighlights(versionName: String): List<ReleaseHighlightItem> {
        val displayVersion = normalizeDisplayVersion(versionName)
        return listOf(
            ReleaseHighlightItem(
                id = "${displayVersion.lowercase(Locale.ROOT)}_0_playback",
                eyebrow = "NEW IN $displayVersion • PLAYBACK",
                title = "Refined Playback & Gesture Engine",
                description = "• Smoother scrubbing, 2x long-press speed boost, and responsive volume/brightness gestures\n• Crisp hardware-accelerated video decoding with Auto-PiP support",
                imageUrl = null,
                paletteIndex = 0,
                iconKey = "playback",
            ),
            ReleaseHighlightItem(
                id = "${displayVersion.lowercase(Locale.ROOT)}_1_palette",
                eyebrow = "NEW IN $displayVersion • DESIGN",
                title = "Liquid Glass Interface Polish",
                description = "• Refined translucent panels, adaptive color palettes, and fluid sheet transitions\n• Cleaner library browsing across folders, series, and metadata cards",
                imageUrl = null,
                paletteIndex = 1,
                iconKey = "palette",
            ),
            ReleaseHighlightItem(
                id = "${displayVersion.lowercase(Locale.ROOT)}_2_cloud",
                eyebrow = "NEW IN $displayVersion • CLOUD",
                title = "Seamless Cloud & Network Streaming",
                description = "• Reliable streaming over Google Drive, WebDAV, SMB, and remote media servers\n• Smarter local HTTP proxy buffering for uninterrupted playback",
                imageUrl = null,
                paletteIndex = 2,
                iconKey = "cloud",
            ),
            ReleaseHighlightItem(
                id = "${displayVersion.lowercase(Locale.ROOT)}_3_subtitle",
                eyebrow = "NEW IN $displayVersion • SUBTITLES",
                title = "Enhanced Subtitles & Lyrics Blur",
                description = "• Clean subtitle rendering with synced delay controls and optional line blur\n• Built-in multi-language translation support for downloaded captions",
                imageUrl = null,
                paletteIndex = 4,
                iconKey = "subtitle",
            ),
            ReleaseHighlightItem(
                id = "${displayVersion.lowercase(Locale.ROOT)}_4_security",
                eyebrow = "NEW IN $displayVersion • SECURITY",
                title = "Verified In-App Updates",
                description = "• Automatic SHA-256 checksum and signing certificate verification before every install\n• Instant offline release highlights ready right after updating",
                imageUrl = null,
                paletteIndex = 3,
                iconKey = "security",
            ),
        )
    }

    fun buildFallbackPayload(
        versionName: String,
        versionCode: Int = 0,
        tagName: String = "",
        releaseDate: String = "",
        releaseUrl: String = DEFAULT_RELEASES_URL,
    ): WhatsNewPayload {
        val cleanVersion = VersionComparator.cleanTag(versionName)
        return WhatsNewPayload(
            versionName = cleanVersion,
            versionCode = versionCode,
            tagName = tagName.ifBlank { if (cleanVersion.isNotBlank()) "v$cleanVersion" else "" },
            releaseDate = releaseDate,
            releaseUrl = releaseUrl.ifBlank { DEFAULT_RELEASES_URL },
            rawMarkdown = "",
            galleryImageUrls = emptyList(),
            highlights = buildFallbackHighlights(cleanVersion),
            isFromRemote = false,
        )
    }

    private fun pairFallbackWithImages(
        items: List<ReleaseHighlightItem>,
        images: List<String>,
    ): List<ReleaseHighlightItem> {
        if (images.isEmpty()) return items
        return items.mapIndexed { index, item ->
            val img = images.getOrNull(index)
            if (img != null && item.imageUrl == null) item.copy(imageUrl = img) else item
        }
    }

    private fun buildCardsFromSections(
        sections: List<RawSection>,
        cleanVersion: String,
    ): List<ReleaseHighlightItem> {
        // Drop empty wrapper headings and boilerplate checksum/changelog-only sections when real sections exist
        val meaningfulSections = sections.filter { section ->
            val cleanedTitle = cleanHeadingTitle(section.heading)
            val cleanedBody = cleanMarkdownText(section.lines.joinToString("\n"))
            val isBoilerplate = cleanedTitle.lowercase(Locale.ROOT) in BOILERPLATE_SECTION_TITLES
            !isBoilerplate && (cleanedBody.isNotBlank() || (cleanedTitle.isNotBlank() && section.images.isNotEmpty()))
        }

        if (meaningfulSections.isEmpty()) {
            return emptyList()
        }

        val sectionsToRender = if (meaningfulSections.size == 1 && shouldExpandSingleSectionIntoBullets(meaningfulSections.first())) {
            splitSectionIntoBulletClusters(meaningfulSections.first())
        } else {
            meaningfulSections
        }

        val boundedSections = condenseToMaxSections(sectionsToRender, MAX_HIGHLIGHTS)
        val result = mutableListOf<ReleaseHighlightItem>()
        var lastPaletteIndex = -1

        for ((index, section) in boundedSections.withIndex()) {
            val card = buildHighlightItem(
                section = section,
                index = index,
                cleanVersion = cleanVersion,
                previousPaletteIndex = lastPaletteIndex,
            ) ?: continue
            lastPaletteIndex = card.paletteIndex
            result.add(card)
        }

        return result
    }

    private fun shouldExpandSingleSectionIntoBullets(section: RawSection): Boolean {
        val headingLower = cleanHeadingTitle(section.heading).lowercase(Locale.ROOT)
        val isNoHeading = headingLower.isBlank()
        val isGenericWrapper = headingLower in GENERIC_WRAPPER_TITLES ||
            headingLower.startsWith("what's new") ||
            headingLower.startsWith("whats new") ||
            headingLower.startsWith("krypton player") ||
            headingLower.startsWith("release ")
        if (!isNoHeading && !isGenericWrapper) return false

        val topLevelBulletCount = section.lines.count { TOP_BULLET_REGEX.matches(it) }
        return topLevelBulletCount >= 2
    }

    private fun splitSectionIntoBulletClusters(section: RawSection): List<RawSection> {
        val clusters = mutableListOf<RawSection>()
        var currentLines = mutableListOf<String>()
        var currentImages = mutableListOf<String>()
        var orphanPrefixImages = mutableListOf<String>()
        var inCodeFence = false

        fun flushCurrent() {
            if (currentLines.isNotEmpty()) {
                val mergedImages = (orphanPrefixImages + currentImages).distinct()
                orphanPrefixImages = mutableListOf()
                clusters.add(RawSection(heading = null, lines = currentLines, images = mergedImages))
                currentLines = mutableListOf()
                currentImages = mutableListOf()
            }
        }

        for (line in section.lines) {
            val trimmed = line.trim()
            if (trimmed.startsWith("```")) {
                inCodeFence = !inCodeFence
            }

            if (!inCodeFence && TOP_BULLET_REGEX.matches(line)) {
                flushCurrent()
                currentLines.add(line)
                currentImages.addAll(extractReleaseImageUrls(line))
            } else {
                val lineImages = extractReleaseImageUrls(line)
                if (currentLines.isEmpty()) {
                    orphanPrefixImages.addAll(lineImages)
                } else {
                    currentLines.add(line)
                    currentImages.addAll(lineImages)
                }
            }
        }
        flushCurrent()

        if (clusters.isEmpty()) {
            return listOf(section)
        }

        // Preserve any section-level images not yet attached to a specific bullet
        val usedInClusters = clusters.flatMapTo(mutableSetOf()) { it.images }
        val leftover = section.images.filter { it !in usedInClusters }
        if (leftover.isNotEmpty()) {
            val firstWithoutImg = clusters.indexOfFirst { it.images.isEmpty() }.takeIf { it >= 0 } ?: 0
            val target = clusters[firstWithoutImg]
            clusters[firstWithoutImg] = target.copy(images = (target.images + leftover).distinct())
        }

        return clusters
    }

    private fun condenseToMaxSections(
        sections: List<RawSection>,
        maxCount: Int,
    ): List<RawSection> {
        if (sections.size <= maxCount) return sections

        val head = sections.take(maxCount - 1)
        val tail = sections.drop(maxCount - 1)
        val mergedLines = mutableListOf<String>()
        val mergedImages = LinkedHashSet<String>()

        for (item in tail) {
            val itemTitle = cleanHeadingTitle(item.heading)
            val bodyText = item.lines.joinToString("\n").trim()
            if (itemTitle.isNotBlank() && bodyText.isNotBlank()) {
                mergedLines.add("- **$itemTitle**: ${cleanMarkdownText(bodyText).replace("\n", " ")}")
            } else if (bodyText.isNotBlank()) {
                mergedLines.addAll(item.lines)
            } else if (itemTitle.isNotBlank()) {
                mergedLines.add("- $itemTitle")
            }
            mergedImages.addAll(item.images)
        }

        return head + RawSection(
            heading = "More Improvements",
            lines = mergedLines,
            images = mergedImages.toList(),
        )
    }

    private fun splitIntoSections(markdown: String): List<RawSection> {
        val lines = markdown.lines()
        val hasHeadings = hasAtxHeadings(lines)
        if (hasHeadings) {
            return splitByHeadings(lines)
        }

        val hasBullets = hasTopLevelBullets(lines)
        if (hasBullets) {
            return splitSectionIntoBulletClusters(
                RawSection(
                    heading = null,
                    lines = lines,
                    images = extractReleaseImageUrls(markdown),
                ),
            )
        }

        return splitByParagraphs(lines)
    }

    private fun hasAtxHeadings(lines: List<String>): Boolean {
        var inFence = false
        for (line in lines) {
            if (line.trim().startsWith("```")) {
                inFence = !inFence
                continue
            }
            if (!inFence && HEADING_REGEX.matches(line)) {
                return true
            }
        }
        return false
    }

    private fun hasTopLevelBullets(lines: List<String>): Boolean {
        var inFence = false
        for (line in lines) {
            if (line.trim().startsWith("```")) {
                inFence = !inFence
                continue
            }
            if (!inFence && TOP_BULLET_REGEX.matches(line)) {
                return true
            }
        }
        return false
    }

    private fun splitByHeadings(lines: List<String>): List<RawSection> {
        val sections = mutableListOf<RawSection>()
        var currentHeading: String? = null
        var currentLines = mutableListOf<String>()
        var inFence = false

        fun flush() {
            if (currentHeading != null || currentLines.any { it.isNotBlank() }) {
                val block = currentLines.joinToString("\n")
                sections.add(
                    RawSection(
                        heading = currentHeading,
                        lines = currentLines,
                        images = extractReleaseImageUrls(block),
                    ),
                )
            }
            currentLines = mutableListOf()
        }

        for (line in lines) {
            val trimmed = line.trim()
            if (trimmed.startsWith("```")) {
                inFence = !inFence
            }
            val headingMatch = if (!inFence) HEADING_REGEX.matchEntire(line) else null
            if (headingMatch != null) {
                flush()
                currentHeading = headingMatch.groupValues[2].trim()
            } else {
                currentLines.add(line)
            }
        }
        flush()

        return sections
    }

    private fun splitByParagraphs(lines: List<String>): List<RawSection> {
        val sections = mutableListOf<RawSection>()
        var currentLines = mutableListOf<String>()

        fun flush() {
            if (currentLines.any { it.isNotBlank() }) {
                val block = currentLines.joinToString("\n")
                sections.add(
                    RawSection(
                        heading = null,
                        lines = currentLines,
                        images = extractReleaseImageUrls(block),
                    ),
                )
            }
            currentLines = mutableListOf()
        }

        for (line in lines) {
            if (line.isBlank()) {
                flush()
            } else {
                currentLines.add(line)
            }
        }
        flush()
        return sections
    }

    private fun buildHighlightItem(
        section: RawSection,
        index: Int,
        cleanVersion: String,
        previousPaletteIndex: Int,
    ): ReleaseHighlightItem? {
        val rawBody = section.lines.joinToString("\n")
        val cleanedBody = cleanMarkdownText(rawBody)
        val headingTitle = cleanHeadingTitle(section.heading)

        val (title, description) = if (headingTitle.isNotBlank()) {
            val effectiveDesc = cleanedBody.ifBlank { headingTitle }
            headingTitle to effectiveDesc
        } else {
            deriveTitleAndDescriptionFromBody(cleanedBody)
        }

        if (title.isBlank() && description.isBlank()) return null

        val finalTitle = title.ifBlank { "Release Highlight" }
        val finalDescription = description.ifBlank { finalTitle }
        val category = classifyCategory(finalTitle, finalDescription, index, previousPaletteIndex)
        val slug = finalTitle.lowercase(Locale.ROOT)
            .replace(Regex("""[^a-z0-9]+"""), "_")
            .trim('_')
            .take(24)
            .ifBlank { "item" }

        return ReleaseHighlightItem(
            id = "${cleanVersion.lowercase(Locale.ROOT)}_${index}_$slug",
            eyebrow = "NEW IN $cleanVersion \u2022 ${category.categoryLabel}",
            title = finalTitle,
            description = finalDescription,
            imageUrl = section.images.firstOrNull(),
            paletteIndex = category.paletteIndex,
            iconKey = category.iconKey,
        )
    }

    private fun deriveTitleAndDescriptionFromBody(cleanedBody: String): Pair<String, String> {
        if (cleanedBody.isBlank()) return "" to ""
        val lines = cleanedBody.lines().filter { it.isNotBlank() }
        if (lines.isEmpty()) return "" to ""

        val firstLineRaw = lines.first().removePrefix("\u2022").trim()
        val remainingLines = lines.drop(1)

        // Check for "Headline: Detail" or "Headline — Detail" or "Headline - Detail"
        val separatorMatch = Regex("""^([^:—–]{3,56}?)\s*(?::|—|–|\s-\s)\s+(.+)$""").matchEntire(firstLineRaw)
        if (separatorMatch != null) {
            val headline = separatorMatch.groupValues[1].trim()
            val detail = separatorMatch.groupValues[2].trim()
            val descLines = if (remainingLines.isEmpty()) {
                detail
            } else {
                (listOf(detail) + remainingLines).joinToString("\n")
            }
            return headline to descLines
        }

        if (remainingLines.isNotEmpty()) {
            val headline = if (firstLineRaw.length <= 60) {
                firstLineRaw
            } else {
                truncateAtWordBoundary(firstLineRaw, 56) + "\u2026"
            }
            val desc = if (firstLineRaw.length > 60) {
                lines.joinToString("\n")
            } else {
                remainingLines.joinToString("\n")
            }
            return headline to desc
        }

        val headline = if (firstLineRaw.length <= 60) {
            firstLineRaw
        } else {
            truncateAtWordBoundary(firstLineRaw, 56) + "\u2026"
        }
        return headline to firstLineRaw
    }

    private data class ResolvedCategory(
        val iconKey: String,
        val categoryLabel: String,
        val paletteIndex: Int,
    )

    private fun classifyCategory(
        title: String,
        description: String,
        cardIndex: Int,
        previousPaletteIndex: Int,
    ): ResolvedCategory {
        val lowerTitle = title.lowercase(Locale.ROOT)
        val lowerDesc = description.lowercase(Locale.ROOT)

        var bestSpec: CategorySpec? = null
        var bestScore = 0

        for (spec in CATEGORY_SPECS) {
            var score = 0
            for (keyword in spec.keywords) {
                val pattern = keywordRegex(keyword)
                if (pattern.containsMatchIn(lowerTitle)) {
                    score += 3
                } else if (pattern.containsMatchIn(lowerDesc)) {
                    score += 1
                }
            }
            if (score > bestScore) {
                bestScore = score
                bestSpec = spec
            }
        }

        val iconKey = bestSpec?.iconKey ?: "sparkle"
        val categoryLabel = bestSpec?.categoryLabel ?: "HIGHLIGHT"
        var paletteIndex = bestSpec?.preferredPaletteIndex ?: (cardIndex % PALETTE_COUNT)
        if (paletteIndex == previousPaletteIndex) {
            paletteIndex = (paletteIndex + 1) % PALETTE_COUNT
        }
        return ResolvedCategory(
            iconKey = iconKey,
            categoryLabel = categoryLabel,
            paletteIndex = paletteIndex.coerceIn(0, PALETTE_COUNT - 1),
        )
    }

    private val keywordRegexCache = HashMap<String, Regex>()

    private fun keywordRegex(keyword: String): Regex {
        return keywordRegexCache.getOrPut(keyword) {
            Regex("""(?i)(?<![a-z0-9])${Regex.escape(keyword)}(?![a-z0-9])""")
        }
    }

    private fun cleanHeadingTitle(heading: String?): String {
        if (heading.isNullOrBlank()) return ""
        return cleanMarkdownText(heading)
            .removePrefix("\u2022")
            .replace("\n", " ")
            .trim()
    }

    private fun normalizeDisplayVersion(versionName: String): String {
        val cleaned = VersionComparator.cleanTag(versionName)
        return if (cleaned.isNotBlank()) cleaned.uppercase(Locale.ROOT) else "KRYPTON"
    }

    private fun truncateAtWordBoundary(text: String, maxChars: Int): String {
        if (text.length <= maxChars) return text
        val cut = text.substring(0, maxChars)
        val lastSpace = cut.lastIndexOf(' ')
        return if (lastSpace >= maxChars / 2) cut.substring(0, lastSpace).trimEnd(',', ';', ':') else cut.trimEnd()
    }

    private fun stripInlineMarkdownFormatting(line: String): String {
        var out = line
        // Inline code `code`
        out = out.replace(Regex("""`([^`\n]+)`"""), "$1")
        // Bold + italic ***text*** or ___text___
        out = out.replace(Regex("""\*\*\*([^*\n]+)\*\*\*"""), "$1")
        out = out.replace(Regex("""(?<!\w)___([^_\n]+)___(?!\w)"""), "$1")
        // Bold **text** or __text__
        out = out.replace(Regex("""\*\*([^*\n]+)\*\*"""), "$1")
        out = out.replace(Regex("""(?<!\w)__([^_\n]+)__(?!\w)"""), "$1")
        // Italic *text* or _text_
        out = out.replace(Regex("""(?<!\*)\*([^*\n]+)\*(?!\*)"""), "$1")
        out = out.replace(Regex("""(?<!\w)_([^_\n]+)_(?!\w)"""), "$1")
        // Strikethrough ~~text~~
        out = out.replace(Regex("""~~([^~\n]+)~~"""), "$1")
        return out
    }

    private fun stripDecorativeEmojis(text: String): String {
        return EMOJI_CHAR_REGEX.replace(text, "")
            .replace(Regex("""\s+([,.;:!?])"""), "$1")
            .trim()
    }

    private fun unescapeHtmlEntities(text: String): String {
        return text
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&nbsp;", " ")
    }

    private fun parseReferenceDefinitions(markdown: String): Map<String, String> {
        val map = HashMap<String, String>()
        REF_DEF_REGEX.findAll(markdown).forEach { match ->
            val key = match.groupValues[1].trim().lowercase(Locale.ROOT)
            val url = match.groupValues[2].trim()
            if (key.isNotEmpty() && url.isNotEmpty()) {
                map[key] = url
            }
        }
        return map
    }

    /**
     * Scans `![alt](...)` constructs with balanced parentheses and optional `<...>` or `"title"`
     * wrappers so URLs containing parentheses (e.g. `shot_(1).png`) are never truncated.
     */
    private fun scanMarkdownImages(markdown: String): List<ParsedMarkdownImage> {
        val images = mutableListOf<ParsedMarkdownImage>()
        var i = 0
        while (i < markdown.length - 4) {
            if (markdown[i] == '!' && markdown[i + 1] == '[') {
                val altEnd = markdown.indexOf(']', startIndex = i + 2)
                if (altEnd != -1 && altEnd + 1 < markdown.length && markdown[altEnd + 1] == '(') {
                    val urlStart = altEnd + 2
                    val parenEnd = findClosingParen(markdown, urlStart)
                    if (parenEnd != -1) {
                        val alt = markdown.substring(i + 2, altEnd)
                        val inner = markdown.substring(urlStart, parenEnd).trim()
                        val extractedUrl = extractUrlFromMarkdownTarget(inner)
                        if (extractedUrl.isNotBlank()) {
                            images.add(
                                ParsedMarkdownImage(
                                    startIndex = i,
                                    endIndex = parenEnd + 1,
                                    alt = alt,
                                    url = extractedUrl,
                                ),
                            )
                        }
                        i = parenEnd + 1
                        continue
                    }
                }
            }
            i++
        }
        return images
    }

    private fun removeMarkdownImages(markdown: String): String {
        val parsed = scanMarkdownImages(markdown)
        if (parsed.isEmpty()) return markdown
        val sb = StringBuilder(markdown.length)
        var cursor = 0
        for (img in parsed) {
            if (img.startIndex >= cursor) {
                sb.append(markdown, cursor, img.startIndex)
                cursor = img.endIndex
            }
        }
        if (cursor < markdown.length) {
            sb.append(markdown, cursor, markdown.length)
        }
        return sb.toString()
    }

    private fun stripMarkdownImageAndLinkSyntaxForBareScan(markdown: String): String {
        var stripped = LINKED_IMAGE_BADGE_REGEX.replace(markdown, " ")
        stripped = removeMarkdownImages(stripped)
        stripped = MARKDOWN_LINK_REGEX.replace(stripped, " ")
        stripped = HTML_IMG_TAG_REGEX.replace(stripped, " ")
        stripped = REF_DEF_REGEX.replace(stripped, " ")
        return stripped
    }

    private fun findClosingParen(text: String, startIndex: Int): Int {
        var depth = 1
        var i = startIndex
        var inAngle = false
        var quoteChar: Char? = null

        while (i < text.length) {
            val c = text[i]
            if (c == '\n' && depth == 1 && !inAngle && quoteChar == null) {
                return -1
            }
            if (quoteChar != null) {
                if (c == quoteChar && (i == 0 || text[i - 1] != '\\')) {
                    quoteChar = null
                }
            } else if (inAngle) {
                if (c == '>') {
                    inAngle = false
                }
            } else {
                when (c) {
                    '<' -> inAngle = true
                    '"', '\'' -> quoteChar = c
                    '(' -> depth++
                    ')' -> {
                        depth--
                        if (depth == 0) return i
                    }
                }
            }
            i++
        }
        return -1
    }

    private fun extractUrlFromMarkdownTarget(inner: String): String {
        if (inner.isBlank()) return ""
        if (inner.startsWith("<")) {
            val closeAngle = inner.indexOf('>')
            if (closeAngle > 1) {
                return inner.substring(1, closeAngle).trim()
            }
        }
        // Strip optional title ("title" or 'title') after whitespace
        val spaceIdx = inner.indexOfFirst { it.isWhitespace() }
        return if (spaceIdx > 0) inner.substring(0, spaceIdx).trim() else inner.trim()
    }

    private fun parseHtmlAttributes(attrsText: String): Map<String, String> {
        val attrs = HashMap<String, String>()
        HTML_ATTR_REGEX.findAll(attrsText).forEach { match ->
            val key = match.groupValues[1].lowercase(Locale.ROOT)
            val value = match.groupValues[2].ifEmpty {
                match.groupValues[3].ifEmpty { match.groupValues[4] }
            }
            attrs[key] = value.trim()
        }
        return attrs
    }

    private fun stripRawTrueQueryParam(tail: String): String {
        val qIdx = tail.indexOf('?')
        if (qIdx == -1) return tail
        val pathPart = tail.substring(0, qIdx)
        val queryPart = tail.substring(qIdx + 1)
        val keptParams = queryPart.split('&')
            .filter { it.isNotBlank() && !it.equals("raw=true", ignoreCase = true) && !it.equals("raw=1", ignoreCase = true) }
        return if (keptParams.isEmpty()) pathPart else "$pathPart?${keptParams.joinToString("&")}"
    }

    private fun hasImageExtension(nameOrUrl: String): Boolean {
        val withoutQuery = nameOrUrl.substringBefore('?').substringBefore('#').lowercase(Locale.ROOT)
        val dotIdx = withoutQuery.lastIndexOf('.')
        if (dotIdx == -1 || dotIdx == withoutQuery.length - 1) return false
        return withoutQuery.substring(dotIdx + 1) in IMAGE_EXTENSIONS
    }

    private fun isLikelyBareImageUrl(url: String): Boolean {
        if (hasImageExtension(url)) return true
        val lower = url.lowercase(Locale.ROOT)
        return lower.contains("://user-images.githubusercontent.com/") ||
            lower.contains("://private-user-images.githubusercontent.com/") ||
            lower.contains("://github.com/user-attachments/assets/")
    }
}
