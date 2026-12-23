package dev.roxy.kryptonplayer.core.data.network.extractor

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.net.URI
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Pure-Kotlin stateless extractors ported from Apache-2.0 MoonGetter
 * (https://github.com/darkryh/MoonGetter) and community CloudStream/ResolveURL patterns.
 * Kept Android-free so every parser is directly unit-testable on the JVM.
 */
object MoonGetterParsers {

    // ---------- Google Drive ----------

    private val GDRIVE_ID_PATTERNS = listOf(
        Regex("""/file/d/([A-Za-z0-9_-]+)"""),
        Regex("""[?&]id=([A-Za-z0-9_-]+)"""),
    )

    fun extractGoogleDriveFileId(url: String): String? {
        for (pattern in GDRIVE_ID_PATTERNS) {
            val id = pattern.find(url)?.groupValues?.getOrNull(1)
            if (!id.isNullOrBlank()) return id
        }
        return null
    }

    fun googleDriveDownloadUrl(fileId: String): String =
        "https://drive.usercontent.google.com/download?id=$fileId&export=download"

    fun parseGoogleDriveConfirmUrl(html: String): String? {
        fun attr(name: String): String? =
            Regex("""name=["']$name["']\s+value=["']([^"']*)["']""", RegexOption.IGNORE_CASE)
                .find(html)?.groupValues?.getOrNull(1)
                ?: Regex("""value=["']([^"']*)["']\s+name=["']$name["']""", RegexOption.IGNORE_CASE)
                    .find(html)?.groupValues?.getOrNull(1)

        val id = attr("id")?.takeIf { it.isNotBlank() } ?: return null
        val export = attr("export")?.takeIf { it.isNotBlank() } ?: "download"
        val confirm = attr("confirm")?.takeIf { it.isNotBlank() } ?: return null
        val uuid = attr("uuid")?.takeIf { it.isNotBlank() }
        return buildString {
            append("https://drive.usercontent.google.com/download?id=").append(id)
            append("&export=").append(export)
            append("&authuser=0&confirm=").append(confirm)
            if (uuid != null) append("&uuid=").append(uuid)
        }
    }

    // ---------- Dropbox ----------

    fun buildDropboxDirectUrl(rawUrl: String): String? {
        val uri = runCatching { URI(rawUrl) }.getOrNull() ?: return null
        val host = uri.host?.lowercase()?.removePrefix("www.") ?: return null
        if (host != "dropbox.com" && host != "dl.dropboxusercontent.com") return null
        if (host == "dl.dropboxusercontent.com") return rawUrl
        val path = uri.rawPath ?: return null
        if (path.isBlank() || path == "/") return null
        val queryParts = uri.rawQuery.orEmpty()
            .split('&')
            .filter { it.isNotBlank() && !it.startsWith("dl=") && !it.startsWith("raw=") }
            .toMutableList()
        queryParts.add("dl=1")
        return "https://www.dropbox.com$path?${queryParts.joinToString("&")}"
    }

    // ---------- Archive.org ----------

    fun extractArchiveOrgIdentifier(url: String): String? {
        return Regex("""archive\.org/(?:details|embed|download)/([^/?#]+)""", RegexOption.IGNORE_CASE)
            .find(url)?.groupValues?.getOrNull(1)
            ?.takeIf { it.isNotBlank() }
    }

    fun parseArchiveOrgMetadata(
        identifier: String,
        jsonBody: String,
        headers: Map<String, String>,
    ): Pair<String?, List<ResolvedStreamSource>> {
        val root = runCatching { JsonParser.parseString(jsonBody).asJsonObject }.getOrNull()
            ?: return null to emptyList()
        val metadata = root.getAsJsonObject("metadata")
        val title = metadata?.get("title")?.takeIf { it.isJsonPrimitive }?.asString?.trim()?.takeIf { it.isNotEmpty() }
        val files = root.getAsJsonArray("files") ?: return title to emptyList()

        val encodedId = identifier.replace(" ", "%20")
        val preferredExts = listOf(".mp4", ".mkv", ".webm", ".m4v")
        val candidates = mutableListOf<Triple<Int, Long, ResolvedStreamSource>>()

        for (elem in files) {
            if (!elem.isJsonObject) continue
            val obj = elem.asJsonObject
            val name = obj.get("name")?.takeIf { it.isJsonPrimitive }?.asString ?: continue
            val lower = name.lowercase()
            val extRank = preferredExts.indexOfFirst { lower.endsWith(it) }
            if (extRank < 0) continue
            if ("_thumb" in lower || ".thumbs/" in lower) continue
            val size = obj.get("size")?.takeIf { it.isJsonPrimitive }?.asString?.toLongOrNull() ?: 0L
            val height = obj.get("height")?.takeIf { it.isJsonPrimitive }?.asString?.toIntOrNull()
            val formatLabel = obj.get("format")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
            val encodedPath = name.split('/').joinToString("/") { seg ->
                java.net.URLEncoder.encode(seg, Charsets.UTF_8.name()).replace("+", "%20")
            }
            val directUrl = "https://archive.org/download/$encodedId/$encodedPath"
            val qLabel = when {
                height != null && height > 0 -> "${height}p"
                formatLabel.isNotBlank() -> formatLabel.take(18)
                else -> lower.substringAfterLast('.').uppercase()
            }
            // Prefer MP4 (extRank == 0) then larger resolution/size
            val sourceScore = if (extRank == 0) 0 else extRank
            candidates.add(
                Triple(
                    sourceScore,
                    -(height?.toLong() ?: 0L) * 10_000_000L - size,
                    ResolvedStreamSource(
                        url = directUrl,
                        label = "Archive.org $qLabel",
                        qualityLabel = qLabel,
                        isHls = false,
                        headers = headers,
                    ),
                ),
            )
        }
        val sorted = candidates
            .sortedWith(compareBy<Triple<Int, Long, ResolvedStreamSource>> { it.first }.thenBy { it.second })
            .map { it.third }
            .distinctBy { it.url }
            .take(8)
        return title to sorted
    }

    // ---------- OK.ru ----------

    const val OKRU_MOBILE_UA =
        "Mozilla/5.0 (Linux; Android 12; Pixel 6) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"

    fun normalizeOkRuEmbedUrl(url: String): String {
        val id = Regex("""(?:videoembed|video)/(\d+)""").find(url)?.groupValues?.getOrNull(1)
        return if (id != null) "https://ok.ru/videoembed/$id" else url
    }

    fun parseOkRuHtml(
        html: String,
        headers: Map<String, String>,
    ): List<ResolvedStreamSource> {
        val rawOptions = Regex("""data-options="([^"]+)"""").find(html)?.groupValues?.getOrNull(1)
            ?: return emptyList()
        val unescaped = unescapeHtml(rawOptions)
        val root = runCatching { JsonParser.parseString(unescaped).asJsonObject }.getOrNull()
            ?: return emptyList()
        val metadataStr = root.getAsJsonObject("flashvars")
            ?.get("metadata")?.takeIf { it.isJsonPrimitive }?.asString
            ?: return emptyList()
        val metadata = runCatching { JsonParser.parseString(metadataStr).asJsonObject }.getOrNull()
            ?: return emptyList()
        val videos = metadata.getAsJsonArray("videos") ?: return emptyList()

        val rankMap = mapOf(
            "ultra" to ("2160p" to 2160),
            "quad" to ("1440p" to 1440),
            "full" to ("1080p" to 1080),
            "hd" to ("720p" to 720),
            "sd" to ("480p" to 480),
            "low" to ("360p" to 360),
            "lowest" to ("240p" to 240),
            "mobile" to ("144p" to 144),
        )
        return videos.mapNotNull { elem ->
            if (!elem.isJsonObject) return@mapNotNull null
            val obj = elem.asJsonObject
            val url = obj.get("url")?.takeIf { it.isJsonPrimitive }?.asString?.takeIf { it.startsWith("http") }
                ?: return@mapNotNull null
            val name = obj.get("name")?.takeIf { it.isJsonPrimitive }?.asString?.lowercase().orEmpty()
            val (label, score) = rankMap[name] ?: ("Auto" to 0)
            score to ResolvedStreamSource(
                url = url,
                label = "OK.ru $label",
                qualityLabel = label,
                isHls = ".m3u8" in url.lowercase(),
                headers = headers,
            )
        }.sortedByDescending { it.first }
            .map { it.second }
            .distinctBy { it.url }
    }

    // ---------- VK Video ----------

    data class VkVideoRef(
        val ownerId: String,
        val videoId: String,
        val hash: String? = null,
        val listId: String? = null,
    )

    data class VkParsedPayload(
        val title: String? = null,
        val thumbnailUrl: String? = null,
        val sources: List<ResolvedStreamSource> = emptyList(),
        val subtitles: List<ResolvedSubtitleTrack> = emptyList(),
        val errorMessage: String? = null,
        val loginRequired: Boolean = false,
        val challengeDetected: Boolean = false,
    )

    private val VK_EMBED_OID_REGEX = Regex("""[?&]oid=(-?\d+)""")
    private val VK_EMBED_ID_REGEX = Regex("""[?&]id=(\d+)""")
    private val VK_VIDEO_PAIR_REGEX = Regex("""(?:video|clip)(-?\d+)_(\d+)""")
    private val VK_HASH_REGEX = Regex("""[?&]hash=([A-Za-z0-9_-]+)""")
    private val VK_LIST_REGEX = Regex("""[?&]list=([A-Za-z0-9_-]+)""")
    private val VK_GUEST_TOKEN_REGEX = Regex(""""access_token"\s*:\s*"([^"]+)"""")
    private val VK_ANON_TOKEN_REGEX = Regex("""anonym\.eyJ[\w.\-]+""")
    private val VK_HTML_TAG_REGEX = Regex("""<[^>]+>""")

    fun extractVkVideoRef(url: String): VkVideoRef? {
        val hash = VK_HASH_REGEX.find(url)?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }
        val listId = VK_LIST_REGEX.find(url)?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }
        if ("video_ext.php" in url) {
            val oid = VK_EMBED_OID_REGEX.find(url)?.groupValues?.getOrNull(1)
            val id = VK_EMBED_ID_REGEX.find(url)?.groupValues?.getOrNull(1)
            if (!oid.isNullOrBlank() && !id.isNullOrBlank()) {
                return VkVideoRef(ownerId = oid, videoId = id, hash = hash, listId = listId)
            }
        }
        val m = VK_VIDEO_PAIR_REGEX.find(url) ?: return null
        return VkVideoRef(
            ownerId = m.groupValues[1],
            videoId = m.groupValues[2],
            hash = hash,
            listId = listId,
        )
    }

    fun normalizeVkEmbedUrl(url: String): String {
        if ("video_ext.php" in url) return url
        val ref = extractVkVideoRef(url) ?: return url
        return buildString {
            append("https://vk.com/video_ext.php?oid=${ref.ownerId}&id=${ref.videoId}")
            if (!ref.hash.isNullOrBlank()) append("&hash=${ref.hash}")
        }
    }

    fun isVkChallengeResponse(body: String, finalUrl: String = ""): Boolean {
        val lowerUrl = finalUrl.lowercase()
        if ("/challenge.html" in lowerUrl || "/429.html" in lowerUrl) return true
        return "hash429" in body || "challenge.html" in body
    }

    fun extractVkGuestAccessToken(html: String): String? =
        VK_GUEST_TOKEN_REGEX.find(html)?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }
            ?: VK_ANON_TOKEN_REGEX.find(html)?.value?.takeIf { it.isNotBlank() }

    private fun cleanVkUrl(raw: String): String {
        val unescaped = raw
            .replace("\\/", "/")
            .replace("\\u0026", "&")
            .replace("\\u003d", "=")
            .replace("\\u003a", ":")
            .replace("\\u003f", "?")
            .replace("\\u002f", "/")
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .trim()
        return when {
            unescaped.startsWith("//") -> "https:$unescaped"
            else -> unescaped
        }
    }

    private fun addVkSourceFromEntry(
        key: String,
        rawUrl: String,
        headers: Map<String, String>,
        out: MutableList<Pair<Int, ResolvedStreamSource>>,
    ) {
        val cleanUrl = cleanVkUrl(rawUrl)
        if (!cleanUrl.startsWith("http://", ignoreCase = true) && !cleanUrl.startsWith("https://", ignoreCase = true)) {
            return
        }
        val lowerKey = key.lowercase()
        val lowerUrl = cleanUrl.lowercase()
        if (lowerKey == "hls_live_playback" || lowerKey == "dash_live_playback" || lowerKey == "dash_uni") return
        val heightMatch = Regex("""^(?:url|cache|mp4_)(\d+)$""").find(lowerKey)
        if (heightMatch != null) {
            val q = heightMatch.groupValues[1].toIntOrNull() ?: 0
            out.add(
                q to ResolvedStreamSource(
                    url = cleanUrl,
                    label = if (q > 0) "VK ${q}p" else "VK MP4",
                    qualityLabel = if (q > 0) "${q}p" else "MP4",
                    isHls = ".m3u8" in lowerUrl,
                    isDash = ".mpd" in lowerUrl,
                    headers = headers,
                ),
            )
            return
        }
        when (lowerKey) {
            "postlive_mp4", "live_mp4", "extra_data" -> {
                out.add(
                    150 to ResolvedStreamSource(
                        url = cleanUrl,
                        label = "VK MP4",
                        qualityLabel = "MP4",
                        isHls = ".m3u8" in lowerUrl,
                        isDash = ".mpd" in lowerUrl,
                        headers = headers,
                    ),
                )
            }
            "hls_ondemand", "hls", "hls_fmp4", "hls_live" -> {
                val rank = when (lowerKey) {
                    "hls_ondemand" -> 100
                    "hls" -> 99
                    "hls_fmp4" -> 98
                    else -> 95
                }
                out.add(
                    rank to ResolvedStreamSource(
                        url = cleanUrl,
                        label = "VK HLS Auto",
                        qualityLabel = "HLS",
                        isHls = true,
                        headers = headers,
                    ),
                )
            }
            "dash_ondemand", "dash_sep", "dash_webm", "dash" -> {
                val rank = when (lowerKey) {
                    "dash_ondemand" -> 50
                    "dash_sep" -> 49
                    "dash_webm" -> 48
                    else -> 45
                }
                out.add(
                    rank to ResolvedStreamSource(
                        url = cleanUrl,
                        label = "VK DASH Auto",
                        qualityLabel = "DASH",
                        isDash = true,
                        headers = headers,
                    ),
                )
            }
        }
    }

    private fun extractVkTitle(obj: JsonObject?): String? {
        if (obj == null) return null
        return listOf("md_title", "title")
            .firstNotNullOfOrNull { key ->
                obj.get(key)?.takeIf { it.isJsonPrimitive }?.asString?.trim()?.takeIf { it.isNotEmpty() }
            }
            ?.let { it.replace(VK_HTML_TAG_REGEX, "").trim() }
            ?.takeIf { it.isNotEmpty() }
    }

    private fun extractVkPoster(obj: JsonObject?): String? {
        if (obj == null) return null
        for (key in listOf("jpg", "thumb")) {
            val raw = obj.get(key)?.takeIf { it.isJsonPrimitive }?.asString
            if (!raw.isNullOrBlank()) {
                val cleaned = cleanVkUrl(raw)
                if (cleaned.startsWith("http")) return cleaned
            }
        }
        val imageEl = obj.get("image") ?: return null
        if (imageEl.isJsonPrimitive) {
            val cleaned = cleanVkUrl(imageEl.asString)
            if (cleaned.startsWith("http")) return cleaned
        } else if (imageEl.isJsonArray) {
            val best = imageEl.asJsonArray
                .mapNotNull { el ->
                    val o = el.takeIf { it.isJsonObject }?.asJsonObject ?: return@mapNotNull null
                    val url = o.get("url")?.takeIf { it.isJsonPrimitive }?.asString ?: return@mapNotNull null
                    val width = o.get("width")?.takeIf { it.isJsonPrimitive }?.runCatching { asInt }?.getOrNull() ?: 0
                    width to cleanVkUrl(url)
                }
                .filter { it.second.startsWith("http") }
                .maxByOrNull { it.first }
            if (best != null) return best.second
        }
        return null
    }

    fun parseVkAlVideoJson(
        rawBody: String,
        headers: Map<String, String>,
    ): VkParsedPayload {
        if (isVkChallengeResponse(rawBody)) {
            return VkParsedPayload(
                challengeDetected = true,
                errorMessage = "VK Video returned an anti-bot/rate-limit challenge for this network",
            )
        }
        val start = rawBody.indexOf('{')
        if (start < 0) return VkParsedPayload()
        val root = runCatching { JsonParser.parseString(rawBody.substring(start)).asJsonObject }.getOrNull()
            ?: return VkParsedPayload()
        val payloadArr = root.getAsJsonArray("payload") ?: return VkParsedPayload()
        if (payloadArr.size() < 2) return VkParsedPayload()

        val code = payloadArr.get(0)?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
        val inner = payloadArr.get(1)?.takeIf { it.isJsonArray }?.asJsonArray
        if (code != "0") {
            return when (code) {
                "3" -> VkParsedPayload(
                    loginRequired = true,
                    errorMessage = "VK Video requires signing in to watch this video",
                )
                "8" -> {
                    val rawMsg = inner?.getOrNull(0)?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
                    val cleanedMsg = rawMsg.trim('"').replace(VK_HTML_TAG_REGEX, " ")
                        .replace(Regex("""\s+"""), " ").trim()
                    VkParsedPayload(
                        errorMessage = cleanedMsg.ifBlank { "VK Video is unavailable or removed" },
                    )
                }
                else -> VkParsedPayload(
                    errorMessage = "VK Video refused the request (code=$code)",
                )
            }
        }
        if (inner == null || inner.size() == 0) return VkParsedPayload()

        var opts: JsonObject? = null
        for (i in inner.size() - 1 downTo 0) {
            val candidate = inner.get(i)?.takeIf { it.isJsonObject }?.asJsonObject ?: continue
            if (candidate.has("player") || candidate.has("mvData") || candidate.has("player_unavailable")) {
                opts = candidate
                break
            }
        }
        if (opts == null) return VkParsedPayload()
        val unavailablePrim = opts.get("player_unavailable")?.takeIf { it.isJsonPrimitive }?.asJsonPrimitive
        if (unavailablePrim != null && (
                (unavailablePrim.isBoolean && unavailablePrim.asBoolean) ||
                    (unavailablePrim.isNumber && unavailablePrim.asInt == 1)
                )
        ) {
            return VkParsedPayload(errorMessage = "VK Video player is unavailable for this item")
        }

        val params = opts.getAsJsonObject("player")
            ?.getAsJsonArray("params")
            ?.takeIf { it.size() > 0 }
            ?.get(0)
            ?.takeIf { it.isJsonObject }
            ?.asJsonObject
            ?: return VkParsedPayload()
        val mvData = opts.getAsJsonObject("mvData")

        val sources = mutableListOf<Pair<Int, ResolvedStreamSource>>()
        params.entrySet().forEach { (key, value) ->
            if (value.isJsonPrimitive && value.asJsonPrimitive.isString) {
                addVkSourceFromEntry(key, value.asString, headers, sources)
            }
        }
        val subtitles = params.getAsJsonArray("subs")?.mapNotNull { el ->
            val subObj = el.takeIf { it.isJsonObject }?.asJsonObject ?: return@mapNotNull null
            val subUrl = subObj.get("url")?.takeIf { it.isJsonPrimitive }?.asString?.let(::cleanVkUrl)
                ?: return@mapNotNull null
            if (!subUrl.startsWith("http")) return@mapNotNull null
            val lang = subObj.get("lang")?.takeIf { it.isJsonPrimitive }?.asString
            val label = subObj.get("title")?.takeIf { it.isJsonPrimitive }?.asString
                ?: lang?.uppercase()
                ?: "Subtitle"
            ResolvedSubtitleTrack(url = subUrl, label = label, language = lang)
        }.orEmpty()

        return VkParsedPayload(
            title = extractVkTitle(params) ?: extractVkTitle(mvData),
            thumbnailUrl = extractVkPoster(params) ?: extractVkPoster(mvData),
            sources = sources.sortedByDescending { it.first }.map { it.second }.distinctBy { it.url },
            subtitles = subtitles,
        )
    }

    fun parseVkEmbedApiJson(
        rawBody: String,
        headers: Map<String, String>,
    ): VkParsedPayload {
        val root = runCatching { JsonParser.parseString(rawBody).asJsonObject }.getOrNull()
            ?: return VkParsedPayload()
        val errorMsg = root.getAsJsonObject("error")
            ?.get("error_msg")
            ?.takeIf { it.isJsonPrimitive }
            ?.asString
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
        if (errorMsg != null) {
            return VkParsedPayload(errorMessage = "VK Video: $errorMsg")
        }
        val response = root.getAsJsonObject("response") ?: return VkParsedPayload()
        val video = response.getAsJsonObject("video")
            ?: response.getAsJsonArray("items")?.takeIf { it.size() > 0 }?.get(0)
                ?.takeIf { it.isJsonObject }?.asJsonObject
            ?: return VkParsedPayload()

        val files = video.getAsJsonObject("files") ?: return VkParsedPayload(
            title = extractVkTitle(video),
            thumbnailUrl = extractVkPoster(video),
        )
        val sources = mutableListOf<Pair<Int, ResolvedStreamSource>>()
        files.entrySet().forEach { (key, value) ->
            if (value.isJsonPrimitive && value.asJsonPrimitive.isString) {
                addVkSourceFromEntry(key, value.asString, headers, sources)
            }
        }
        return VkParsedPayload(
            title = extractVkTitle(video),
            thumbnailUrl = extractVkPoster(video),
            sources = sources.sortedByDescending { it.first }.map { it.second }.distinctBy { it.url },
        )
    }

    private fun com.google.gson.JsonArray.getOrNull(index: Int) =
        if (index in 0 until size()) get(index) else null

    fun parseVkHtml(
        html: String,
        headers: Map<String, String>,
    ): List<ResolvedStreamSource> {
        val sources = mutableListOf<Pair<Int, ResolvedStreamSource>>()
        Regex(""""((?:url|cache|mp4_)\d+|postlive_mp4|live_mp4)"\s*:\s*"([^"]+)"""").findAll(html).forEach { m ->
            addVkSourceFromEntry(m.groupValues[1], m.groupValues[2], headers, sources)
        }
        Regex(""""(hls_ondemand|hls_fmp4|hls_live|hls)"\s*:\s*"((?:https?:|//)[^"]+)"""").findAll(html).forEach { m ->
            addVkSourceFromEntry(m.groupValues[1], m.groupValues[2], headers, sources)
        }
        Regex(""""(dash_ondemand|dash_sep|dash_webm|dash)"\s*:\s*"((?:https?:|//)[^"]+)"""").findAll(html).forEach { m ->
            addVkSourceFromEntry(m.groupValues[1], m.groupValues[2], headers, sources)
        }
        return sources.sortedByDescending { it.first }
            .map { it.second }
            .distinctBy { it.url }
    }

    // ---------- Mail.ru ----------

    fun extractMailRuEmbedId(url: String): String? =
        Regex("""^https?://(?:www\.)?my\.mail\.ru/video/embed/(\d+)""", RegexOption.IGNORE_CASE)
            .find(url.substringBefore('#'))?.groupValues?.getOrNull(1)

    fun extractMailRuMetadataUrl(html: String, id: String): String? {
        val matches = Regex("""["']metadataUrl["']\s*:\s*["']([^"']+)["']""").findAll(html)
        return matches.map { it.groupValues[1].replace("\\/", "/") }
            .map { raw ->
                when {
                    raw.startsWith("//") -> "https:$raw"
                    raw.startsWith("/") -> "https://my.mail.ru$raw"
                    else -> raw
                }
            }.firstOrNull { candidate ->
                runCatching {
                    val uri = URI(candidate)
                    uri.scheme.equals("https", true) &&
                        uri.host.equals("my.mail.ru", true) &&
                        uri.path == "/+/video/meta/$id"
                }.getOrDefault(false)
            }
    }

    fun parseMailRuMetadata(
        jsonBody: String,
        id: String,
        headers: Map<String, String>,
    ): List<ResolvedStreamSource> {
        val root = runCatching { JsonParser.parseString(jsonBody).asJsonObject }.getOrNull()
            ?: return emptyList()
        val metaId = root.getAsJsonObject("meta")?.get("id")?.takeIf { it.isJsonPrimitive }?.asString
        if (metaId != id) return emptyList()
        val videos = root.getAsJsonArray("videos") ?: return emptyList()
        return videos.mapNotNull { elem ->
            if (!elem.isJsonObject) return@mapNotNull null
            val obj = elem.asJsonObject
            val raw = obj.get("url")?.takeIf { it.isJsonPrimitive }?.asString ?: return@mapNotNull null
            val fullUrl = if (raw.startsWith("//")) "https:$raw" else raw
            val uri = runCatching { URI(fullUrl) }.getOrNull() ?: return@mapNotNull null
            if (!uri.scheme.equals("https", true) || uri.host?.lowercase()?.endsWith(".my.mail.ru") != true) {
                return@mapNotNull null
            }
            val key = obj.get("key")?.takeIf { it.isJsonPrimitive }?.asString?.takeIf { it.isNotBlank() } ?: "Auto"
            val score = Regex("""(\d+)""").find(key)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
            score to ResolvedStreamSource(
                url = fullUrl,
                label = "Mail.ru $key",
                qualityLabel = key,
                isHls = ".m3u8" in fullUrl.lowercase(),
                headers = headers,
            )
        }.sortedByDescending { it.first }
            .map { it.second }
            .distinctBy { it.url }
    }

    fun extractNamedCookie(setCookies: List<String>, cookieName: String): String? {
        val pattern = Regex("""(?:^|[,;]\s*)${Regex.escape(cookieName)}=([^;,\s]+)""")
        for (raw in setCookies) {
            val value = pattern.find(raw)?.groupValues?.getOrNull(1)
            if (!value.isNullOrBlank()) return "$cookieName=$value"
        }
        return null
    }

    // ---------- Uqload ----------

    fun normalizeUqloadEmbedUrl(url: String): String {
        if ("/embed-" in url) return url
        val m = Regex("""^(https?://[^/]+)/([A-Za-z0-9]+)(?:\.html)?""").find(url) ?: return url
        val code = m.groupValues[2]
        if (code.equals("embed", true)) return url
        return "${m.groupValues[1]}/embed-$code.html"
    }

    fun parseUqloadHtml(
        pageUrl: String,
        html: String,
        headers: Map<String, String>,
    ): List<ResolvedStreamSource> {
        val combined = JsUnpacker.unpackAll(html).joinToString("\n") + "\n" + html
        val arrays = Regex("""["']?sources["']?\s*:\s*\[([\s\S]*?)]""", RegexOption.IGNORE_CASE).findAll(combined)
        val urls = arrays.flatMap { array ->
            val body = array.groupValues[1]
            val objs = Regex("""["']?file["']?\s*:\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
                .findAll(body).map { it.groupValues[1] }.toList()
            if (objs.isNotEmpty()) objs.asSequence()
            else Regex("""["']([^"']+)["']""").findAll(body).map { it.groupValues[1] }
        }.map { it.replace("\\/", "/").replace("&amp;", "&") }
            .map { HostStreamParsers.resolveRelativeOrProtocolUrl(pageUrl, it) }
            .filter { value ->
                runCatching {
                    val uri = URI(value)
                    (uri.scheme.equals("https", true) || uri.scheme.equals("http", true)) &&
                        !uri.host.isNullOrBlank() &&
                        value.none(Char::isWhitespace) &&
                        (uri.path.endsWith(".m3u8", true) || uri.path.endsWith(".mp4", true))
                }.getOrDefault(false)
            }.distinct().toList()

        return urls.map { src ->
            val isHls = ".m3u8" in src.lowercase()
            ResolvedStreamSource(
                url = src,
                label = if (isHls) "Uqload HLS" else "Uqload MP4",
                qualityLabel = if (isHls) "HLS" else "MP4",
                isHls = isHls,
                headers = headers,
            )
        }
    }

    // ---------- Sendvid ----------

    fun parseSendvidHtml(
        pageUrl: String,
        html: String,
        headers: Map<String, String>,
    ): List<ResolvedStreamSource> {
        val candidates = mutableListOf<String>()
        Regex("""<source[^>]+src=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
            .findAll(html).forEach { candidates.add(it.groupValues[1]) }
        Regex("""<meta[^>]+property=["']og:video(?::url|:secure_url)?["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
            .findAll(html).forEach { candidates.add(it.groupValues[1]) }
        return candidates.map { HostStreamParsers.resolveRelativeOrProtocolUrl(pageUrl, it.replace("&amp;", "&")) }
            .filter { it.startsWith("http") && (".mp4" in it.lowercase() || ".m3u8" in it.lowercase()) }
            .distinct()
            .map { src ->
                val isHls = ".m3u8" in src.lowercase()
                ResolvedStreamSource(
                    url = src,
                    label = if (isHls) "Sendvid HLS" else "Sendvid MP4",
                    qualityLabel = if (isHls) "HLS" else "MP4",
                    isHls = isHls,
                    headers = headers,
                )
            }
    }

    // ---------- YourUpload ----------

    fun parseYourUploadHtml(
        pageUrl: String,
        html: String,
        headers: Map<String, String>,
    ): List<ResolvedStreamSource> {
        val file = Regex("""file\s*:\s*['"]([^'"]+)['"]""", RegexOption.IGNORE_CASE)
            .find(html)?.groupValues?.getOrNull(1)
            ?.takeIf { it.isNotBlank() && !it.contains("novideo", true) }
            ?: return emptyList()
        val resolved = HostStreamParsers.resolveRelativeOrProtocolUrl(pageUrl, file.replace("&amp;", "&"))
        if (!resolved.startsWith("http")) return emptyList()
        return listOf(
            ResolvedStreamSource(
                url = resolved,
                label = "YourUpload MP4",
                qualityLabel = "MP4",
                isHls = ".m3u8" in resolved.lowercase(),
                headers = headers,
            ),
        )
    }

    // ---------- Fireload ----------

    data class FireloadTicket(val url: String, val waitSeconds: Long)

    fun extractFireloadFileId(url: String): String? =
        Regex("""^https?://(?:www\.)?fireload\.com/([a-fA-F0-9]{16})(?:/[^\s?#]+)?(?:\?[^\s#]*)?$""", RegexOption.IGNORE_CASE)
            .find(url)?.groupValues?.getOrNull(1)

    fun parseFireloadTicket(html: String, id: String): FireloadTicket? {
        val startMatch = Regex("""\bwindow\.Fl\s*=\s*\{""").find(html) ?: return null
        val start = startMatch.range.last
        var quoted = false
        var escaped = false
        var depth = 0
        var end = -1
        for (i in start until minOf(html.length, start + 16_384)) {
            val c = html[i]
            if (quoted) {
                if (escaped) escaped = false
                else if (c == '\\') escaped = true
                else if (c == '"') quoted = false
            } else {
                when (c) {
                    '"' -> quoted = true
                    '{' -> depth++
                    '}' -> {
                        depth--
                        if (depth == 0) {
                            end = i
                            break
                        }
                    }
                }
            }
        }
        if (end < 0) return null
        val root = runCatching { JsonParser.parseString(html.substring(start, end + 1)).asJsonObject }.getOrNull()
            ?: return null
        val link = root.get("dlink")?.takeIf { it.isJsonPrimitive }?.asString ?: return null
        if (!extractFireloadFileId(link).equals(id, true)) return null
        val uri = runCatching { URI(link) }.getOrNull() ?: return null
        if (!uri.scheme.equals("https", true) || uri.userInfo != null || "pt=" !in uri.rawQuery.orEmpty()) return null
        val wait = root.get("dwait")?.takeIf { it.isJsonPrimitive }?.asString?.toLongOrNull() ?: 0L
        if (wait !in 0..60) return null
        return FireloadTicket(link, wait)
    }

    fun isValidFireloadMediaUrl(value: String, id: String): Boolean = runCatching {
        val uri = URI(value)
        val host = uri.host?.lowercase().orEmpty()
        val path = uri.path.orEmpty()
        uri.scheme.equals("https", true) &&
            Regex("""^srv[0-9]+\.fireload\.com$""").matches(host) &&
            uri.userInfo == null &&
            value.none { it.isWhitespace() || it.code < 32 } &&
            path.startsWith("/$id/", ignoreCase = true) &&
            listOf(".mp4", ".webm", ".mkv").any { path.endsWith(it, true) }
    }.getOrDefault(false)

    // ---------- Hexload ----------

    fun parseHexloadFormData(html: String): Map<String, String> {
        val dataContent = Regex("""data\s*:\s*\{\s*([\s\S]*?)\s*\}""", RegexOption.MULTILINE)
            .find(html)?.groupValues?.getOrNull(1) ?: return emptyMap()
        val params = linkedMapOf<String, String>()
        Regex("""(\w+)\s*:\s*['"]([^'"]+)['"]""").findAll(dataContent).forEach { m ->
            params[m.groupValues[1]] = m.groupValues[2]
        }
        return params
    }

    fun parseHexloadResponseUrl(jsonBody: String): String? {
        val root = runCatching { JsonParser.parseString(jsonBody).asJsonObject }.getOrNull() ?: return null
        val result = root.getAsJsonObject("result") ?: return null
        return result.get("url")?.takeIf { it.isJsonPrimitive }?.asString?.takeIf { it.startsWith("http") }
    }

    // ---------- 1CloudFile ----------

    fun parseOneCloudFileSource(html: String): String? {
        val match = Regex("""\b[A-Za-z_$][\w$]*\s*\(\s*["']([0-9a-fA-F]+)["']\s*,\s*["']DOWNLOAD FILE\b""")
            .find(html) ?: return null
        val hex = match.groupValues[1]
        if (hex.length % 2 != 0 || hex.length > 16_384) return null
        val decoded = runCatching {
            val bytes = ByteArray(hex.length / 2) { idx ->
                (hex.substring(idx * 2, idx * 2 + 2).toInt(16) xor 0x7a).toByte()
            }
            bytes.decodeToString(throwOnInvalidSequence = true)
        }.getOrNull() ?: return null
        return decoded.takeIf(::isValidOneCloudFileMediaUrl)
    }

    fun isValidOneCloudFileMediaUrl(value: String): Boolean = runCatching {
        val uri = URI(value)
        val host = uri.host?.lowercase().orEmpty()
        val path = uri.path.orEmpty()
        uri.scheme.equals("https", true) &&
            Regex("""^fs[0-9]+\.1cloudfile\.com$""").matches(host) &&
            uri.userInfo == null &&
            value.none { it.isWhitespace() || it.code < 32 } &&
            listOf(".mp4", ".webm", ".mkv").any { path.endsWith(it, true) }
    }.getOrDefault(false)

    // ---------- RPMStream (AES-128-CBC public player protocol) ----------

    data class RpmLink(val origin: String, val id: String)

    fun parseRpmLink(url: String): RpmLink? {
        val uri = runCatching { URI(url) }.getOrNull() ?: return null
        val host = uri.host?.lowercase()?.takeIf { it.isNotBlank() } ?: return null
        val rawFragment = uri.rawFragment?.takeIf { it.isNotBlank() } ?: return null
        val id = rawFragment.substringBefore('&')
        if (!Regex("""^[A-Za-z0-9_-]{2,64}$""").matches(id)) return null
        return RpmLink("https://$host", id)
    }

    fun decryptRpmPayload(hexBody: String): JsonObject? {
        val hex = hexBody.trim()
        if (hex.length !in 32..2_097_152 || hex.length % 32 != 0) return null
        if (!hex.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return null
        return runCatching {
            val cipherBytes = ByteArray(hex.length / 2) { i ->
                hex.substring(i * 2, i * 2 + 2).toInt(16).toByte()
            }
            val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
            val keySpec = SecretKeySpec("kiemtienmua911ca".toByteArray(Charsets.UTF_8), "AES")
            val ivSpec = IvParameterSpec("1234567890oiuytr".toByteArray(Charsets.UTF_8))
            cipher.init(Cipher.DECRYPT_MODE, keySpec, ivSpec)
            val plain = cipher.doFinal(cipherBytes).decodeToString(throwOnInvalidSequence = true)
            JsonParser.parseString(plain).asJsonObject
        }.getOrNull()
    }

    fun extractRpmNativeHlsUrl(payload: JsonObject, link: RpmLink): String? {
        val swarmId = payload.get("swarmId")?.takeIf { it.isJsonPrimitive }?.asString ?: return null
        if (swarmId != link.id) return null
        val player = payload.getAsJsonObject("player") ?: return null
        val restrictions = player.get("restrictCountry")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
        val visitor = payload.get("visitorCountry")?.takeIf { it.isJsonPrimitive }?.asString
        if (visitor != null && restrictions.contains("\"$visitor\"")) return null
        val source = payload.get("cfNative")?.takeIf { it.isJsonPrimitive }?.asString ?: return null
        if (source.any(Char::isWhitespace)) return null
        val uri = runCatching { URI(source) }.getOrNull() ?: return null
        val expectedHost = runCatching { URI(link.origin).host?.lowercase() }.getOrNull() ?: return null
        val query = uri.rawQuery.orEmpty()
        if (!uri.scheme.equals("https", true) ||
            !uri.host.equals(expectedHost, true) ||
            uri.userInfo != null ||
            !uri.path.endsWith(".m3u8", true) ||
            "k=" !in query || "kx=" !in query
        ) {
            return null
        }
        return source
    }

    // ---------- Savefiles ----------

    fun parseSavefilesEmbedCode(url: String): String? {
        val uri = runCatching { URI(url) }.getOrNull() ?: return null
        val last = uri.path.orEmpty().trimEnd('/').substringAfterLast('/')
        return last.takeIf { Regex("""^[A-Za-z0-9]+$""").matches(it) }
    }

    fun parseSavefilesSource(html: String): String? {
        val text = html + "\n" + JsUnpacker.unpackAll(html).joinToString("\n")
        val sources = Regex("""\bsources\s*:\s*\[([\s\S]*?)\]""", RegexOption.IGNORE_CASE)
            .find(text)?.groupValues?.getOrNull(1) ?: return null
        return Regex("""\bfile\s*:\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
            .findAll(sources)
            .map { it.groupValues[1].replace("\\/", "/").replace("&amp;", "&") }
            .firstOrNull { value ->
                value.startsWith("https://") && runCatching {
                    val path = URI(value).path.orEmpty()
                    path.endsWith(".m3u8", true) || path.endsWith(".mp4", true)
                }.getOrDefault(false)
            }
    }

    // ---------- Vimeos ----------

    fun parseVimeosHlsUrl(html: String): String? {
        val combined = JsUnpacker.unpackAll(html).joinToString("\n") + "\n" + html
        return Regex("""(https://[^\s"']+\.m3u8(?:\?[^\s"']*)?)""", RegexOption.IGNORE_CASE)
            .find(combined)?.groupValues?.getOrNull(1)
            ?.replace("\\/", "/")?.replace("&amp;", "&")
    }

    private fun unescapeHtml(input: String): String =
        input.replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
            .replace("&#39;", "'")
            .replace("&amp;", "&")
}
