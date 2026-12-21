package dev.roxy.kryptonplayer.core.data.network.extractor

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.net.URLDecoder
import java.net.URLEncoder

/**
 * Pure-Kotlin request builders and response parsers for social & creator video platforms,
 * replacing the removed Cobalt API with direct, per-site upstream GitHub extractor protocols:
 * - X / Twitter : BetterTwitFix (`api.vxtwitter.com`), FixTweet (`api.fxtwitter.com`), MoonGetter (`twdown.net`)
 * - TikTok      : TikWM API (`mexxz-01/TikTokDownloader-Android`), SSSTik (`universalDownloader`)
 * - Facebook    : ResolveURL embed (`Gujal00/ResolveURL`), MoonGetter (`fdown.net`)
 * - Dailymotion : ResolveURL player metadata JSON (`Gujal00/ResolveURL`)
 * - Vimeo       : Player config JSON / `window.playerConfig` (`Gujal00/ResolveURL`)
 * - Twitch      : Public GQL `PlaybackAccessToken` -> Usher HLS / Clip MP4
 * - Bilibili    : Public `pagelist` + HTML5 `playurl` JSON
 * - Reddit      : RapidSave (`universalDownloader`), Reddit `.json`, `v.redd.it` HLS fallback
 * - Instagram   : Embed captioned HTML / `video_versions` / `og:video`
 * - Streamable  : Public `/videos/{id}` JSON / `videoObject` (`Gujal00/ResolveURL`)
 *
 * Kept Android-free so every parser is directly unit-testable on the JVM.
 */
object SocialStreamParsers {

    const val TWITCH_PUBLIC_CLIENT_ID = "kimne78kx3ncx6brgo4mv6wki5h1ko"
    const val KRYPTON_API_UA = "KryptonPlayer/1.0 (+https://github.com/RoxyBasicNeedBot/Krypton-Player)"

    // ---------- X / Twitter (BetterTwitFix / FixTweet / MoonGetter twdown.net) ----------

    data class TwitterStatusRef(val user: String, val statusId: String)

    private val TWITTER_STATUS_REGEX = Regex(
        """(?:twitter|x)\.com/([A-Za-z0-9_]{1,32})/status/(\d+)""",
        RegexOption.IGNORE_CASE,
    )

    fun extractTwitterStatus(url: String): TwitterStatusRef? {
        val m = TWITTER_STATUS_REGEX.find(url) ?: return null
        return TwitterStatusRef(user = m.groupValues[1], statusId = m.groupValues[2])
    }

    fun parseVxTwitterJson(jsonBody: String, originalUrl: String): ResolvedStreamResult {
        val root = parseJsonObject(jsonBody)
            ?: return emptyResult(originalUrl, StreamHostKind.TWITTER, "vxTwitter returned invalid JSON")
        val text = root.str("text")?.take(120)?.takeIf { it.isNotBlank() }
        val mediaArr = root.getAsJsonArray("media_extended")
        val sources = mutableListOf<ResolvedStreamSource>()
        var thumb: String? = null
        mediaArr?.forEachIndexed { idx, elem ->
            if (!elem.isJsonObject) return@forEachIndexed
            val obj = elem.asJsonObject
            val type = obj.str("type")?.lowercase().orEmpty()
            if (type != "video" && type != "gif") return@forEachIndexed
            val mediaUrl = obj.str("url")?.takeIf { isHttpUrl(it) } ?: return@forEachIndexed
            if (thumb == null) thumb = obj.str("thumbnail_url")?.takeIf { isHttpUrl(it) }
            val sizeObj = obj.getAsJsonObject("size")
            val height = sizeObj?.int("height")
            val qLabel = when {
                type == "gif" -> "GIF MP4"
                height != null && height > 0 -> "${height}p"
                else -> "MP4"
            }
            sources.add(
                ResolvedStreamSource(
                    url = mediaUrl,
                    label = if (mediaArr.size() > 1) "X / Twitter #${idx + 1} ($qLabel)" else "X / Twitter ($qLabel)",
                    qualityLabel = qLabel,
                    isHls = ".m3u8" in mediaUrl.lowercase(),
                ),
            )
        }
        return if (sources.isEmpty()) {
            emptyResult(originalUrl, StreamHostKind.TWITTER, "No playable video found in this X / Twitter post")
        } else {
            ResolvedStreamResult(
                originalUrl = originalUrl,
                hostKind = StreamHostKind.TWITTER,
                hostDisplayName = StreamHostKind.TWITTER.displayName,
                title = text,
                thumbnailUrl = thumb,
                sources = sources.distinctBy { it.url },
            )
        }
    }

    fun parseFxTwitterJson(jsonBody: String, originalUrl: String): ResolvedStreamResult {
        val root = parseJsonObject(jsonBody)
            ?: return emptyResult(originalUrl, StreamHostKind.TWITTER, "FxTwitter returned invalid JSON")
        val tweet = root.getAsJsonObject("tweet")
            ?: return emptyResult(originalUrl, StreamHostKind.TWITTER, "FxTwitter response missing tweet object")
        val text = tweet.str("text")?.take(120)?.takeIf { it.isNotBlank() }
        val videos = tweet.getAsJsonObject("media")?.getAsJsonArray("videos")
        val sources = mutableListOf<Pair<Int, ResolvedStreamSource>>()
        var thumb: String? = null
        videos?.forEachIndexed { idx, elem ->
            if (!elem.isJsonObject) return@forEachIndexed
            val vid = elem.asJsonObject
            if (thumb == null) thumb = vid.str("thumbnail_url")?.takeIf { isHttpUrl(it) }
            val variants = vid.getAsJsonArray("variants")
            val variantBest = variants
                ?.mapNotNull { v ->
                    if (!v.isJsonObject) return@mapNotNull null
                    val vo = v.asJsonObject
                    val ct = vo.str("content_type").orEmpty()
                    val vu = vo.str("url")?.takeIf { isHttpUrl(it) } ?: return@mapNotNull null
                    if ("mp4" !in ct.lowercase() && ".mp4" !in vu.lowercase() && ".m3u8" !in vu.lowercase()) {
                        return@mapNotNull null
                    }
                    val br = vo.int("bitrate") ?: 0
                    br to vu
                }
                ?.sortedByDescending { it.first }
                .orEmpty()
            if (variantBest.isNotEmpty()) {
                variantBest.take(3).forEach { (br, vu) ->
                    val qLabel = when {
                        ".m3u8" in vu.lowercase() -> "HLS"
                        br >= 2_000_000 -> "1080p"
                        br >= 800_000 -> "720p"
                        br > 0 -> "480p"
                        else -> "MP4"
                    }
                    sources.add(
                        br to ResolvedStreamSource(
                            url = vu,
                            label = if (videos.size() > 1) "X / Twitter #${idx + 1} ($qLabel)" else "X / Twitter ($qLabel)",
                            qualityLabel = qLabel,
                            isHls = ".m3u8" in vu.lowercase(),
                        ),
                    )
                }
            } else {
                val directUrl = vid.str("url")?.takeIf { isHttpUrl(it) } ?: return@forEachIndexed
                val h = vid.int("height")
                val qLabel = if (h != null && h > 0) "${h}p" else "MP4"
                sources.add(
                    (h ?: 0) to ResolvedStreamSource(
                        url = directUrl,
                        label = "X / Twitter ($qLabel)",
                        qualityLabel = qLabel,
                        isHls = ".m3u8" in directUrl.lowercase(),
                    ),
                )
            }
        }
        val distinct = sources.sortedByDescending { it.first }.map { it.second }.distinctBy { it.url }
        return if (distinct.isEmpty()) {
            emptyResult(originalUrl, StreamHostKind.TWITTER, "No playable video found in this X / Twitter post")
        } else {
            ResolvedStreamResult(
                originalUrl = originalUrl,
                hostKind = StreamHostKind.TWITTER,
                hostDisplayName = StreamHostKind.TWITTER.displayName,
                title = text,
                thumbnailUrl = thumb,
                sources = distinct,
            )
        }
    }

    fun parseTwDownHtml(html: String, originalUrl: String): ResolvedStreamResult {
        val matches = Regex("""<td>[\s\S]*?<a\s+[^>]*?href=['"]([^'"]+)['"]""", RegexOption.IGNORE_CASE)
            .findAll(html)
            .map { unescapeJsonAndHtml(it.groupValues[1]) }
            .filter { isHttpUrl(it) && "mp3.php?" !in it.lowercase() }
            .distinct()
            .toList()
        val sources = matches.mapNotNull { link ->
            val dim = Regex("""/(\d{3,4})x(\d{3,4})/""").find(link)
            val h = dim?.groupValues?.getOrNull(2)?.toIntOrNull() ?: 0
            val qLabel = if (dim != null) "${dim.groupValues[1]}x${dim.groupValues[2]}" else "MP4"
            h to ResolvedStreamSource(
                url = link,
                label = "X / Twitter ($qLabel)",
                qualityLabel = qLabel,
                isHls = ".m3u8" in link.lowercase(),
            )
        }.sortedByDescending { it.first }.map { it.second }
        return if (sources.isEmpty()) {
            emptyResult(originalUrl, StreamHostKind.TWITTER, "twdown returned no video download links")
        } else {
            ResolvedStreamResult(
                originalUrl = originalUrl,
                hostKind = StreamHostKind.TWITTER,
                hostDisplayName = StreamHostKind.TWITTER.displayName,
                sources = sources,
            )
        }
    }

    // ---------- TikTok (TikWM / SSSTik) ----------

    fun parseTikWmJson(jsonBody: String, originalUrl: String): ResolvedStreamResult {
        val root = parseJsonObject(jsonBody)
            ?: return emptyResult(originalUrl, StreamHostKind.TIKTOK, "TikWM returned invalid JSON")
        if ((root.int("code") ?: -1) != 0) {
            return emptyResult(
                originalUrl,
                StreamHostKind.TIKTOK,
                root.str("msg")?.takeIf { it.isNotBlank() } ?: "TikWM failed to resolve video",
            )
        }
        val data = root.getAsJsonObject("data")
            ?: return emptyResult(originalUrl, StreamHostKind.TIKTOK, "TikWM response missing data")
        fun norm(raw: String?): String? {
            val t = raw?.trim().orEmpty()
            if (t.isBlank()) return null
            val full = if (t.startsWith("/")) "https://www.tikwm.com$t" else t
            return full.takeIf { isHttpUrl(it) }
        }
        val title = data.str("title")?.take(120)?.takeIf { it.isNotBlank() }
        val thumb = norm(data.str("origin_cover")) ?: norm(data.str("cover"))
        val sources = buildList {
            norm(data.str("hdplay"))?.let {
                add(ResolvedStreamSource(url = it, label = "TikTok HD (No Watermark)", qualityLabel = "HD"))
            }
            norm(data.str("play"))?.let {
                add(ResolvedStreamSource(url = it, label = "TikTok (No Watermark)", qualityLabel = "MP4"))
            }
            if (isEmpty()) {
                norm(data.str("wmplay"))?.let {
                    add(ResolvedStreamSource(url = it, label = "TikTok Standard", qualityLabel = "SD"))
                }
            }
        }.distinctBy { it.url }
        return if (sources.isEmpty()) {
            emptyResult(originalUrl, StreamHostKind.TIKTOK, "No video URL found for this TikTok post")
        } else {
            ResolvedStreamResult(
                originalUrl = originalUrl,
                hostKind = StreamHostKind.TIKTOK,
                hostDisplayName = StreamHostKind.TIKTOK.displayName,
                title = title,
                thumbnailUrl = thumb,
                sources = sources,
            )
        }
    }

    fun parseSssTikHtml(html: String, originalUrl: String): ResolvedStreamResult {
        val sources = Regex("""<a[^>]+class=["'][^"']*download_link[^"']*["'][^>]+href=["']([^"']+)["'][^>]*>([\s\S]*?)</a>""", RegexOption.IGNORE_CASE)
            .findAll(html)
            .mapNotNull { m ->
                val rawTag = m.value.lowercase()
                if ("slide" in rawTag || "music" in rawTag) return@mapNotNull null
                val href = unescapeJsonAndHtml(m.groupValues[1])
                if (!isHttpUrl(href)) return@mapNotNull null
                val text = m.groupValues[2].replace(Regex("<[^>]+>"), " ").trim().lowercase()
                if ("mp3" in text || "audio" in text) return@mapNotNull null
                val isHd = "hd" in text
                val label = if (isHd) "TikTok HD (No Watermark)" else "TikTok (No Watermark)"
                (if (isHd) 2 else 1) to ResolvedStreamSource(
                    url = href,
                    label = label,
                    qualityLabel = if (isHd) "HD" else "MP4",
                )
            }
            .sortedByDescending { it.first }
            .map { it.second }
            .distinctBy { it.url }
            .toList()
        return if (sources.isEmpty()) {
            emptyResult(originalUrl, StreamHostKind.TIKTOK, "SSSTik returned no playable video links")
        } else {
            ResolvedStreamResult(
                originalUrl = originalUrl,
                hostKind = StreamHostKind.TIKTOK,
                hostDisplayName = StreamHostKind.TIKTOK.displayName,
                sources = sources,
            )
        }
    }

    // ---------- Facebook (ResolveURL embed / MoonGetter fdown.net) ----------

    fun extractFacebookVideoId(url: String): String? {
        val patterns = listOf(
            Regex("""[?&](?:v|video_id)=(\d{6,})"""),
            Regex("""/(?:videos|reel|watch)(?:/[^/?#]*)?/(\d{6,})"""),
        )
        for (p in patterns) {
            p.find(url)?.groupValues?.getOrNull(1)?.let { return it }
        }
        return null
    }

    fun parseFacebookEmbedHtml(
        html: String,
        originalUrl: String,
        headers: Map<String, String>,
    ): ResolvedStreamResult {
        if ("Video Unavailable" in html) {
            return emptyResult(originalUrl, StreamHostKind.FACEBOOK, "Facebook video is unavailable or private")
        }
        val hdPatterns = listOf(
            Regex(""""hd_src_no_ratelimit"\s*:\s*"([^"]+)""""),
            Regex(""""hd_src"\s*:\s*"([^"]+)""""),
            Regex(""""playable_url_quality_hd"\s*:\s*"([^"]+)""""),
            Regex(""""browser_native_hd_url"\s*:\s*"([^"]+)""""),
        )
        val sdPatterns = listOf(
            Regex(""""sd_src_no_ratelimit"\s*:\s*"([^"]+)""""),
            Regex(""""sd_src"\s*:\s*"([^"]+)""""),
            Regex(""""playable_url"\s*:\s*"([^"]+)""""),
            Regex(""""browser_native_sd_url"\s*:\s*"([^"]+)""""),
        )
        fun cleanFb(raw: String): String? {
            val unesc = unescapeJsonAndHtml(raw.replace("\\u0025", "%"))
            val maybeDecoded = if ("%3A" in unesc || "%2F" in unesc) {
                runCatching { URLDecoder.decode(unesc, Charsets.UTF_8.name()) }.getOrDefault(unesc)
            } else unesc
            return maybeDecoded.takeIf { isHttpUrl(it) }
        }
        val sources = mutableListOf<ResolvedStreamSource>()
        hdPatterns.firstNotNullOfOrNull { p -> p.find(html)?.groupValues?.getOrNull(1)?.let(::cleanFb) }?.let {
            sources.add(ResolvedStreamSource(url = it, label = "Facebook HD", qualityLabel = "HD", headers = headers))
        }
        sdPatterns.firstNotNullOfOrNull { p -> p.find(html)?.groupValues?.getOrNull(1)?.let(::cleanFb) }?.let {
            sources.add(ResolvedStreamSource(url = it, label = "Facebook SD", qualityLabel = "SD", headers = headers))
        }
        val distinct = sources.distinctBy { it.url }
        return if (distinct.isEmpty()) {
            emptyResult(originalUrl, StreamHostKind.FACEBOOK, "No playable Facebook video stream found")
        } else {
            ResolvedStreamResult(
                originalUrl = originalUrl,
                hostKind = StreamHostKind.FACEBOOK,
                hostDisplayName = StreamHostKind.FACEBOOK.displayName,
                sources = distinct,
            )
        }
    }

    fun parseFDownHtml(html: String, originalUrl: String): ResolvedStreamResult {
        val sources = mutableListOf<ResolvedStreamSource>()
        Regex("""id=["']hdlink["'][^>]*?href=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
            .find(html)?.groupValues?.getOrNull(1)
            ?.let(::unescapeJsonAndHtml)
            ?.takeIf(::isHttpUrl)
            ?.let { sources.add(ResolvedStreamSource(url = it, label = "Facebook HD", qualityLabel = "HD")) }
        Regex("""id=["']sdlink["'][^>]*?href=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
            .find(html)?.groupValues?.getOrNull(1)
            ?.let(::unescapeJsonAndHtml)
            ?.takeIf(::isHttpUrl)
            ?.let { sources.add(ResolvedStreamSource(url = it, label = "Facebook SD", qualityLabel = "SD")) }
        return if (sources.isEmpty()) {
            emptyResult(originalUrl, StreamHostKind.FACEBOOK, "fdown returned no video links for this Facebook URL")
        } else {
            ResolvedStreamResult(
                originalUrl = originalUrl,
                hostKind = StreamHostKind.FACEBOOK,
                hostDisplayName = StreamHostKind.FACEBOOK.displayName,
                sources = sources.distinctBy { it.url },
            )
        }
    }

    // ---------- Dailymotion (ResolveURL metadata JSON) ----------

    fun extractDailymotionVideoId(url: String): String? {
        val patterns = listOf(
            Regex("""dai\.ly/([A-Za-z0-9]+)""", RegexOption.IGNORE_CASE),
            Regex("""dailymotion\.com/(?:embed/|player/metadata/)?video/([A-Za-z0-9]+)""", RegexOption.IGNORE_CASE),
            Regex("""dailymotion\.com/.*[?&]video=([A-Za-z0-9]+)""", RegexOption.IGNORE_CASE),
        )
        for (p in patterns) {
            p.find(url)?.groupValues?.getOrNull(1)?.let { return it }
        }
        return null
    }

    fun parseDailymotionMetadataJson(
        jsonBody: String,
        originalUrl: String,
        headers: Map<String, String>,
    ): ResolvedStreamResult {
        val root = parseJsonObject(jsonBody)
            ?: return emptyResult(originalUrl, StreamHostKind.DAILYMOTION, "Dailymotion returned invalid metadata JSON")
        root.getAsJsonObject("error")?.let { err ->
            val msg = err.str("title") ?: err.str("message") ?: "Dailymotion video unavailable"
            return emptyResult(originalUrl, StreamHostKind.DAILYMOTION, msg)
        }
        val title = root.str("title")?.takeIf { it.isNotBlank() }
        val posters = root.getAsJsonObject("posters")
        val thumb = listOf("720", "480", "360", "240").firstNotNullOfOrNull { posters?.str(it)?.takeIf(::isHttpUrl) }
        val sources = mutableListOf<ResolvedStreamSource>()
        val qualities = root.getAsJsonObject("qualities")
        qualities?.getAsJsonArray("auto")?.forEach { elem ->
            if (!elem.isJsonObject) return@forEach
            val u = elem.asJsonObject.str("url")?.takeIf(::isHttpUrl) ?: return@forEach
            val isHls = ".m3u8" in u.lowercase() || elem.asJsonObject.str("type")?.contains("mpegurl", true) == true
            sources.add(
                ResolvedStreamSource(
                    url = u,
                    label = "Dailymotion Auto HLS",
                    qualityLabel = "HLS",
                    isHls = isHls,
                    headers = headers,
                ),
            )
        }
        val subtitles = mutableListOf<ResolvedSubtitleTrack>()
        root.getAsJsonObject("subtitles")?.getAsJsonObject("data")?.entrySet()?.forEach { (lang, v) ->
            if (!v.isJsonObject) return@forEach
            val obj = v.asJsonObject
            val subUrl = obj.getAsJsonArray("urls")?.firstOrNull()
                ?.takeIf { it.isJsonPrimitive }?.asString?.takeIf(::isHttpUrl) ?: return@forEach
            subtitles.add(ResolvedSubtitleTrack(url = subUrl, label = obj.str("label") ?: lang, language = lang))
        }
        return if (sources.isEmpty()) {
            emptyResult(originalUrl, StreamHostKind.DAILYMOTION, "No playable Dailymotion stream found")
        } else {
            ResolvedStreamResult(
                originalUrl = originalUrl,
                hostKind = StreamHostKind.DAILYMOTION,
                hostDisplayName = StreamHostKind.DAILYMOTION.displayName,
                title = title,
                thumbnailUrl = thumb,
                sources = sources.distinctBy { it.url },
                subtitles = subtitles,
            )
        }
    }

    // ---------- Vimeo (ResolveURL playerConfig / player config JSON) ----------

    data class VimeoTarget(val id: String, val unlistedHash: String? = null)

    fun extractVimeoTarget(url: String): VimeoTarget? {
        val m = Regex("""vimeo\.com/(?:video/|channels/[^/]+/|groups/[^/]+/videos/)?(\d+)(?:/([a-f0-9]+))?""", RegexOption.IGNORE_CASE)
            .find(url) ?: return null
        val queryHash = Regex("""[?&]h=([a-f0-9]+)""", RegexOption.IGNORE_CASE).find(url)?.groupValues?.getOrNull(1)
        return VimeoTarget(id = m.groupValues[1], unlistedHash = m.groupValues.getOrNull(2)?.takeIf { it.isNotBlank() } ?: queryHash)
    }

    fun extractVimeoPlayerConfigJson(html: String): String? {
        val m = Regex("""window\.playerConfig\s*=\s*(\{[\s\S]*?\})\s*(?:;|</script>)""").find(html)
            ?: return null
        return m.groupValues[1]
    }

    fun parseVimeoConfigJson(
        jsonBody: String,
        originalUrl: String,
        headers: Map<String, String>,
    ): ResolvedStreamResult {
        val root = parseJsonObject(jsonBody)
            ?: return emptyResult(originalUrl, StreamHostKind.VIMEO, "Vimeo returned invalid player config")
        val video = root.getAsJsonObject("video")
        val title = video?.str("title")?.takeIf { it.isNotBlank() }
        val thumb = video?.getAsJsonObject("thumbs")?.let { t ->
            t.str("base") ?: t.str("1280") ?: t.str("960") ?: t.str("640")
        }?.takeIf(::isHttpUrl)
        val files = root.getAsJsonObject("request")?.getAsJsonObject("files")
        val sources = mutableListOf<Pair<Int, ResolvedStreamSource>>()

        files?.getAsJsonObject("hls")?.let { hls ->
            val defaultCdn = hls.str("default_cdn")
            val cdns = hls.getAsJsonObject("cdns")
            val preferred = defaultCdn?.let { cdns?.getAsJsonObject(it) }
            val hlsUrl = preferred?.str("url")?.takeIf(::isHttpUrl)
                ?: cdns?.entrySet()?.firstNotNullOfOrNull {
                    it.value.takeIf { v -> v.isJsonObject }?.asJsonObject?.str("url")?.takeIf(::isHttpUrl)
                }
            if (hlsUrl != null) {
                sources.add(
                    10_000 to ResolvedStreamSource(
                        url = hlsUrl,
                        label = "Vimeo Auto HLS",
                        qualityLabel = "HLS",
                        isHls = true,
                        headers = headers,
                    ),
                )
            }
        }
        files?.getAsJsonArray("progressive")?.forEach { elem ->
            if (!elem.isJsonObject) return@forEach
            val p = elem.asJsonObject
            val u = p.str("url")?.takeIf(::isHttpUrl) ?: return@forEach
            val h = p.int("height") ?: 0
            val qLabel = p.str("quality")?.takeIf { it.isNotBlank() } ?: if (h > 0) "${h}p" else "MP4"
            sources.add(
                h to ResolvedStreamSource(
                    url = u,
                    label = "Vimeo $qLabel",
                    qualityLabel = qLabel,
                    headers = headers,
                ),
            )
        }
        val subtitles = root.getAsJsonObject("request")?.getAsJsonArray("text_tracks")?.mapNotNull { elem ->
            if (!elem.isJsonObject) return@mapNotNull null
            val tt = elem.asJsonObject
            val rawUrl = tt.str("url") ?: return@mapNotNull null
            val fullUrl = when {
                rawUrl.startsWith("http", true) -> rawUrl
                rawUrl.startsWith("/") -> "https://vimeo.com$rawUrl"
                else -> return@mapNotNull null
            }
            ResolvedSubtitleTrack(
                url = fullUrl,
                label = tt.str("label") ?: tt.str("lang") ?: "Subtitle",
                language = tt.str("lang"),
            )
        }.orEmpty()

        val distinct = sources.sortedByDescending { it.first }.map { it.second }.distinctBy { it.url }
        return if (distinct.isEmpty()) {
            emptyResult(originalUrl, StreamHostKind.VIMEO, "No playable Vimeo HLS or MP4 stream found")
        } else {
            ResolvedStreamResult(
                originalUrl = originalUrl,
                hostKind = StreamHostKind.VIMEO,
                hostDisplayName = StreamHostKind.VIMEO.displayName,
                title = title,
                thumbnailUrl = thumb,
                sources = distinct,
                subtitles = subtitles,
            )
        }
    }

    // ---------- Twitch (Official public GQL PlaybackAccessToken -> Usher HLS / Clip MP4) ----------

    sealed interface TwitchTarget {
        data class Live(val channel: String) : TwitchTarget
        data class Vod(val vodId: String) : TwitchTarget
        data class Clip(val slug: String) : TwitchTarget
    }

    private val TWITCH_RESERVED = setOf(
        "directory", "videos", "user", "p", "jobs", "store", "login", "signup",
        "products", "search", "settings", "subscriptions", "inventory", "wallet",
        "turbo", "downloads", "moderator",
    )

    fun parseTwitchTarget(url: String): TwitchTarget? {
        Regex("""clips\.twitch\.tv/(?:embed\?clip=)?([A-Za-z0-9_-]+)""", RegexOption.IGNORE_CASE)
            .find(url)?.groupValues?.getOrNull(1)?.let { return TwitchTarget.Clip(it) }
        Regex("""twitch\.tv/[^/?#]+/clip/([A-Za-z0-9_-]+)""", RegexOption.IGNORE_CASE)
            .find(url)?.groupValues?.getOrNull(1)?.let { return TwitchTarget.Clip(it) }
        Regex("""twitch\.tv/videos/(\d+)""", RegexOption.IGNORE_CASE)
            .find(url)?.groupValues?.getOrNull(1)?.let { return TwitchTarget.Vod(it) }
        val ch = Regex("""twitch\.tv/([A-Za-z0-9_]{2,32})(?:[/?#]|$)""", RegexOption.IGNORE_CASE)
            .find(url)?.groupValues?.getOrNull(1)?.lowercase() ?: return null
        return if (ch in TWITCH_RESERVED) null else TwitchTarget.Live(ch)
    }

    fun buildTwitchTokenRequestJson(target: TwitchTarget): String {
        val isLive = target is TwitchTarget.Live
        val isVod = target is TwitchTarget.Vod
        val login = (target as? TwitchTarget.Live)?.channel.orEmpty()
        val vodId = (target as? TwitchTarget.Vod)?.vodId.orEmpty()
        val root = JsonObject().apply {
            addProperty("operationName", "PlaybackAccessToken_Template")
            addProperty(
                "query",
                """query PlaybackAccessToken_Template(${'$'}login: String!, ${'$'}isLive: Boolean!, ${'$'}vodID: ID!, ${'$'}isVod: Boolean!, ${'$'}playerType: String!, ${'$'}platform: String!) { streamPlaybackAccessToken(channelName: ${'$'}login, params: {platform: ${'$'}platform, playerBackend: "mediaplayer", playerType: ${'$'}playerType}) @include(if: ${'$'}isLive) { value signature } videoPlaybackAccessToken(id: ${'$'}vodID, params: {platform: ${'$'}platform, playerBackend: "mediaplayer", playerType: ${'$'}playerType}) @include(if: ${'$'}isVod) { value signature } }""",
            )
            add(
                "variables",
                JsonObject().apply {
                    addProperty("isLive", isLive)
                    addProperty("login", login)
                    addProperty("isVod", isVod)
                    addProperty("vodID", vodId)
                    addProperty("playerType", "site")
                    addProperty("platform", "web")
                },
            )
        }
        return root.toString()
    }

    fun buildTwitchClipRequestJson(slug: String): String {
        val root = JsonObject().apply {
            addProperty(
                "query",
                """query KryptonClip(${'$'}slug: ID!) { clip(slug: ${'$'}slug) { title thumbnailURL videoQualities { quality sourceURL } playbackAccessToken(params: { platform: "web", playerBackend: "mediaplayer", playerType: "site" }) { signature value } } }""",
            )
            add("variables", JsonObject().apply { addProperty("slug", slug) })
        }
        return root.toString()
    }

    fun parseTwitchPlaybackTokenUrl(jsonBody: String, target: TwitchTarget): String? {
        val data = parseJsonObject(jsonBody)?.getAsJsonObject("data") ?: return null
        val tokenObj = when (target) {
            is TwitchTarget.Live -> data.getAsJsonObject("streamPlaybackAccessToken")
            is TwitchTarget.Vod -> data.getAsJsonObject("videoPlaybackAccessToken")
            is TwitchTarget.Clip -> return null
        } ?: return null
        val token = tokenObj.str("value")?.takeIf { it.isNotBlank() } ?: return null
        val sig = tokenObj.str("signature")?.takeIf { it.isNotBlank() } ?: return null
        val encToken = URLEncoder.encode(token, Charsets.UTF_8.name())
        val encSig = URLEncoder.encode(sig, Charsets.UTF_8.name())
        return when (target) {
            is TwitchTarget.Live ->
                "https://usher.ttvnw.net/api/channel/hls/${target.channel}.m3u8?allow_source=true&allow_audio_only=true&fast_bread=true&sig=$encSig&token=$encToken"
            is TwitchTarget.Vod ->
                "https://usher.ttvnw.net/vod/${target.vodId}.m3u8?allow_source=true&sig=$encSig&token=$encToken"
            is TwitchTarget.Clip -> null
        }
    }

    fun parseTwitchClipJson(jsonBody: String, originalUrl: String): ResolvedStreamResult {
        val clip = parseJsonObject(jsonBody)?.getAsJsonObject("data")?.getAsJsonObject("clip")
            ?: return emptyResult(originalUrl, StreamHostKind.TWITCH, "Twitch clip not found")
        val title = clip.str("title")?.takeIf { it.isNotBlank() }
        val thumb = clip.str("thumbnailURL")?.takeIf(::isHttpUrl)
        val pat = clip.getAsJsonObject("playbackAccessToken")
        val sig = pat?.str("signature")
        val token = pat?.str("value")
        val sources = clip.getAsJsonArray("videoQualities")?.mapNotNull { elem ->
            if (!elem.isJsonObject) return@mapNotNull null
            val q = elem.asJsonObject
            val baseUrl = q.str("sourceURL")?.takeIf(::isHttpUrl) ?: return@mapNotNull null
            val quality = q.str("quality")?.takeIf { it.isNotBlank() } ?: "MP4"
            val score = quality.filter(Char::isDigit).toIntOrNull() ?: 0
            val signedUrl = if (!sig.isNullOrBlank() && !token.isNullOrBlank()) {
                val sep = if ("?" in baseUrl) "&" else "?"
                "$baseUrl${sep}sig=${URLEncoder.encode(sig, Charsets.UTF_8.name())}&token=${URLEncoder.encode(token, Charsets.UTF_8.name())}"
            } else baseUrl
            score to ResolvedStreamSource(
                url = signedUrl,
                label = "Twitch Clip ${quality}p",
                qualityLabel = if (quality.all(Char::isDigit)) "${quality}p" else quality,
            )
        }.orEmpty()
            .sortedByDescending { it.first }
            .map { it.second }
            .distinctBy { it.url }

        return if (sources.isEmpty()) {
            emptyResult(originalUrl, StreamHostKind.TWITCH, "No playable Twitch clip URL found")
        } else {
            ResolvedStreamResult(
                originalUrl = originalUrl,
                hostKind = StreamHostKind.TWITCH,
                hostDisplayName = StreamHostKind.TWITCH.displayName,
                title = title,
                thumbnailUrl = thumb,
                sources = sources,
            )
        }
    }

    // ---------- Bilibili (Public pagelist + HTML5 playurl JSON) ----------

    data class BilibiliVideoId(val bvid: String? = null, val aid: String? = null)

    fun extractBilibiliId(url: String): BilibiliVideoId? {
        Regex("""(BV[0-9A-Za-z]{10})""").find(url)?.groupValues?.getOrNull(1)?.let {
            return BilibiliVideoId(bvid = it)
        }
        Regex("""/video/av(\d+)""", RegexOption.IGNORE_CASE).find(url)?.groupValues?.getOrNull(1)?.let {
            return BilibiliVideoId(aid = it)
        }
        return null
    }

    fun parseBilibiliPagelistJson(jsonBody: String): Pair<Long, String?>? {
        val root = parseJsonObject(jsonBody) ?: return null
        if ((root.int("code") ?: -1) != 0) return null
        val first = root.getAsJsonArray("data")?.firstOrNull()?.takeIf { it.isJsonObject }?.asJsonObject ?: return null
        val cid = first.get("cid")?.takeIf { it.isJsonPrimitive }?.asLong ?: return null
        val title = first.str("part")?.takeIf { it.isNotBlank() }
        return cid to title
    }

    fun parseBilibiliPlayUrlJson(
        jsonBody: String,
        title: String?,
        originalUrl: String,
        headers: Map<String, String>,
    ): ResolvedStreamResult {
        val root = parseJsonObject(jsonBody)
            ?: return emptyResult(originalUrl, StreamHostKind.BILIBILI, "Bilibili playurl returned invalid JSON")
        if ((root.int("code") ?: -1) != 0) {
            return emptyResult(
                originalUrl,
                StreamHostKind.BILIBILI,
                root.str("message")?.takeIf { it.isNotBlank() } ?: "Bilibili video unavailable",
            )
        }
        val data = root.getAsJsonObject("data")
            ?: return emptyResult(originalUrl, StreamHostKind.BILIBILI, "Bilibili playurl missing data")
        val qn = data.int("quality") ?: 0
        val qLabel = when (qn) {
            116, 112, 80 -> "1080p"
            64 -> "720p"
            32 -> "480p"
            16 -> "360p"
            else -> "MP4"
        }
        val sources = mutableListOf<ResolvedStreamSource>()
        data.getAsJsonArray("durl")?.forEach { elem ->
            if (!elem.isJsonObject) return@forEach
            val item = elem.asJsonObject
            item.str("url")?.takeIf(::isHttpUrl)?.let {
                sources.add(ResolvedStreamSource(url = it, label = "Bilibili $qLabel", qualityLabel = qLabel, headers = headers))
            }
            item.getAsJsonArray("backup_url")?.forEachIndexed { idx, b ->
                val bu = b.takeIf { it.isJsonPrimitive }?.asString?.takeIf(::isHttpUrl) ?: return@forEachIndexed
                sources.add(
                    ResolvedStreamSource(
                        url = bu,
                        label = "Bilibili Backup ${idx + 1} ($qLabel)",
                        qualityLabel = qLabel,
                        headers = headers,
                    ),
                )
            }
        }
        val distinct = sources.distinctBy { it.url }
        return if (distinct.isEmpty()) {
            emptyResult(originalUrl, StreamHostKind.BILIBILI, "Bilibili returned no playable MP4 stream")
        } else {
            ResolvedStreamResult(
                originalUrl = originalUrl,
                hostKind = StreamHostKind.BILIBILI,
                hostDisplayName = StreamHostKind.BILIBILI.displayName,
                title = title,
                sources = distinct,
            )
        }
    }

    // ---------- Reddit (RapidSave / Reddit .json / v.redd.it HLS) ----------

    fun buildRedditJsonUrl(url: String): String? {
        val clean = url.substringBefore("?").substringBefore("#").trimEnd('/')
        if ("reddit.com/" !in clean.lowercase()) return null
        return if (clean.endsWith(".json")) "$clean?raw_json=1" else "$clean.json?raw_json=1"
    }

    fun parseRedditJson(jsonBody: String, originalUrl: String): ResolvedStreamResult {
        val parsed = runCatching { JsonParser.parseString(jsonBody) }.getOrNull()
            ?: return emptyResult(originalUrl, StreamHostKind.REDDIT, "Reddit returned invalid JSON")
        val listing = if (parsed.isJsonArray && parsed.asJsonArray.size() > 0) {
            parsed.asJsonArray[0].takeIf { it.isJsonObject }?.asJsonObject
        } else parsed.takeIf { it.isJsonObject }?.asJsonObject
        val postData = listing?.getAsJsonObject("data")
            ?.getAsJsonArray("children")?.firstOrNull()
            ?.takeIf { it.isJsonObject }?.asJsonObject
            ?.getAsJsonObject("data")
            ?: return emptyResult(originalUrl, StreamHostKind.REDDIT, "Reddit post data missing")

        val title = postData.str("title")?.take(120)?.takeIf { it.isNotBlank() }
        val thumb = postData.str("thumbnail")?.takeIf(::isHttpUrl)
        val crossParent = postData.getAsJsonArray("crosspost_parent_list")
            ?.firstOrNull()?.takeIf { it.isJsonObject }?.asJsonObject
        val rv = postData.getAsJsonObject("secure_media")?.getAsJsonObject("reddit_video")
            ?: postData.getAsJsonObject("media")?.getAsJsonObject("reddit_video")
            ?: crossParent?.getAsJsonObject("secure_media")?.getAsJsonObject("reddit_video")
            ?: return emptyResult(originalUrl, StreamHostKind.REDDIT, "Reddit post does not contain a hosted video")

        val sources = mutableListOf<ResolvedStreamSource>()
        rv.str("hls_url")?.let(::unescapeJsonAndHtml)?.takeIf(::isHttpUrl)?.let {
            sources.add(ResolvedStreamSource(url = it, label = "Reddit HLS (Audio + Video)", qualityLabel = "HLS", isHls = true))
        }
        rv.str("fallback_url")?.let(::unescapeJsonAndHtml)?.takeIf(::isHttpUrl)?.let {
            val h = rv.int("height")
            val qLabel = if (h != null && h > 0) "${h}p" else "MP4"
            sources.add(ResolvedStreamSource(url = it, label = "Reddit $qLabel (Video)", qualityLabel = qLabel))
        }
        rv.str("dash_url")?.let(::unescapeJsonAndHtml)?.takeIf(::isHttpUrl)?.let {
            sources.add(ResolvedStreamSource(url = it, label = "Reddit DASH", qualityLabel = "DASH", isDash = true))
        }
        return if (sources.isEmpty()) {
            emptyResult(originalUrl, StreamHostKind.REDDIT, "No playable Reddit video stream found")
        } else {
            ResolvedStreamResult(
                originalUrl = originalUrl,
                hostKind = StreamHostKind.REDDIT,
                hostDisplayName = StreamHostKind.REDDIT.displayName,
                title = title,
                thumbnailUrl = thumb,
                sources = sources.distinctBy { it.url },
            )
        }
    }

    fun parseRapidSaveHtml(html: String, originalUrl: String): ResolvedStreamResult {
        val m = Regex("""<a[^>]+class=["'][^"']*downloadbutton[^"']*["'][^>]+href=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
            .find(html)
            ?: Regex("""href=["']([^"']+)["'][^>]+class=["'][^"']*downloadbutton[^"']*["']""", RegexOption.IGNORE_CASE)
                .find(html)
        val dlUrl = m?.groupValues?.getOrNull(1)?.let(::unescapeJsonAndHtml)?.takeIf(::isHttpUrl)
            ?: return emptyResult(originalUrl, StreamHostKind.REDDIT, "RapidSave did not return a playable video URL")
        return ResolvedStreamResult(
            originalUrl = originalUrl,
            hostKind = StreamHostKind.REDDIT,
            hostDisplayName = StreamHostKind.REDDIT.displayName,
            sources = listOf(
                ResolvedStreamSource(
                    url = dlUrl,
                    label = "Reddit MP4 (Audio + Video)",
                    qualityLabel = "MP4",
                    isHls = ".m3u8" in dlUrl.lowercase(),
                ),
            ),
        )
    }

    // ---------- Instagram (Embed captioned / video_versions / og:video) ----------

    fun extractInstagramShortcode(url: String): String? =
        Regex("""instagram\.com/(?:reel|reels|p|tv)/([A-Za-z0-9_-]+)""", RegexOption.IGNORE_CASE)
            .find(url)?.groupValues?.getOrNull(1)

    fun parseInstagramHtml(html: String, originalUrl: String): ResolvedStreamResult {
        val candidates = mutableListOf<String>()
        val normalized = html.replace("\\\"", "\"").replace("\\\\/", "/").replace("\\/", "/")
        Regex(""""video_url"\s*:\s*"(https?:[^"]+)"""").findAll(normalized)
            .forEach { candidates.add(unescapeJsonAndHtml(it.groupValues[1])) }
        Regex(""""playable_url(?:_quality_hd)?"\s*:\s*"(https?:[^"]+)"""").findAll(normalized)
            .forEach { candidates.add(unescapeJsonAndHtml(it.groupValues[1])) }
        Regex(""""video_versions"\s*:\s*\[([\s\S]{10,4000}?)]""").findAll(normalized).forEach { arrMatch ->
            Regex(""""url"\s*:\s*"(https?:[^"]+)"""").findAll(arrMatch.groupValues[1])
                .forEach { candidates.add(unescapeJsonAndHtml(it.groupValues[1])) }
        }
        Regex("""<meta[^>]+property=["']og:video(?::secure_url|:url)?["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
            .findAll(html)
            .forEach { candidates.add(unescapeJsonAndHtml(it.groupValues[1])) }
        val sources = candidates
            .filter { isHttpUrl(it) && (".mp4" in it.lowercase() || "cdninstagram" in it.lowercase() || "fbcdn.net" in it.lowercase()) }
            .distinct()
            .take(4)
            .mapIndexed { idx, u ->
                ResolvedStreamSource(
                    url = u,
                    label = if (idx == 0) "Instagram HD" else "Instagram Mirror ${idx + 1}",
                    qualityLabel = if (idx == 0) "HD" else "MP4",
                )
            }
        val title = Regex("""<meta[^>]+property=["']og:title["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
            .find(html)?.groupValues?.getOrNull(1)?.let(::unescapeJsonAndHtml)?.take(100)
        val thumb = Regex("""<meta[^>]+property=["']og:image["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
            .find(html)?.groupValues?.getOrNull(1)?.let(::unescapeJsonAndHtml)?.takeIf(::isHttpUrl)
        return if (sources.isEmpty()) {
            emptyResult(originalUrl, StreamHostKind.INSTAGRAM, "Instagram blocked unauthenticated access or post has no video")
        } else {
            ResolvedStreamResult(
                originalUrl = originalUrl,
                hostKind = StreamHostKind.INSTAGRAM,
                hostDisplayName = StreamHostKind.INSTAGRAM.displayName,
                title = title,
                thumbnailUrl = thumb,
                sources = sources,
            )
        }
    }

    // ---------- Streamable (Public API JSON / ResolveURL videoObject) ----------

    fun extractStreamableId(url: String): String? =
        Regex("""streamable\.com/(?:[se]/)?([A-Za-z0-9]+)""", RegexOption.IGNORE_CASE)
            .find(url)?.groupValues?.getOrNull(1)

    fun extractStreamableVideoObjectJson(html: String): String? =
        Regex("""videoObject\s*=\s*(\{[\s\S]*?\})\s*;""").find(html)?.groupValues?.getOrNull(1)

    fun parseStreamableJson(
        jsonBody: String,
        originalUrl: String,
        headers: Map<String, String>,
    ): ResolvedStreamResult {
        val root = parseJsonObject(jsonBody)
            ?: return emptyResult(originalUrl, StreamHostKind.STREAMABLE, "Streamable returned invalid JSON")
        val title = root.str("title")?.takeIf { it.isNotBlank() }
        val thumb = root.str("thumbnail_url")?.let { if (it.startsWith("//")) "https:$it" else it }?.takeIf(::isHttpUrl)
        val files = root.getAsJsonObject("files")
            ?: return emptyResult(originalUrl, StreamHostKind.STREAMABLE, "Streamable response missing video files")
        val sources = files.entrySet().mapNotNull { (key, elem) ->
            if (!elem.isJsonObject) return@mapNotNull null
            val obj = elem.asJsonObject
            val rawUrl = obj.str("url") ?: return@mapNotNull null
            val fullUrl = (if (rawUrl.startsWith("//")) "https:$rawUrl" else rawUrl).replace("&amp;", "&")
            if (!isHttpUrl(fullUrl)) return@mapNotNull null
            val h = obj.int("height") ?: 0
            val qLabel = if (h > 0) "${h}p" else key.uppercase()
            h to ResolvedStreamSource(
                url = fullUrl,
                label = "Streamable $qLabel",
                qualityLabel = qLabel,
                headers = headers,
            )
        }.sortedByDescending { it.first }.map { it.second }.distinctBy { it.url }

        return if (sources.isEmpty()) {
            emptyResult(originalUrl, StreamHostKind.STREAMABLE, "No playable Streamable MP4 stream found")
        } else {
            ResolvedStreamResult(
                originalUrl = originalUrl,
                hostKind = StreamHostKind.STREAMABLE,
                hostDisplayName = StreamHostKind.STREAMABLE.displayName,
                title = title,
                thumbnailUrl = thumb,
                sources = sources,
            )
        }
    }

    // ---------- Helpers ----------

    private fun parseJsonObject(raw: String): JsonObject? =
        runCatching { JsonParser.parseString(raw).asJsonObject }.getOrNull()

    private fun JsonObject.str(key: String): String? =
        get(key)?.takeIf { it.isJsonPrimitive }?.asString

    private fun JsonObject.int(key: String): Int? =
        runCatching { get(key)?.takeIf { it.isJsonPrimitive }?.asInt }.getOrNull()

    private fun isHttpUrl(raw: String): Boolean =
        raw.startsWith("https://", ignoreCase = true) || raw.startsWith("http://", ignoreCase = true)

    private fun unescapeJsonAndHtml(input: String): String =
        input.replace("\\/", "/")
            .replace("\\u0026", "&")
            .replace("\\u003d", "=")
            .replace("\\u003D", "=")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")

    private fun emptyResult(url: String, kind: StreamHostKind, message: String) = ResolvedStreamResult(
        originalUrl = url,
        hostKind = kind,
        hostDisplayName = kind.displayName,
        diagnosticMessage = message,
    )
}
