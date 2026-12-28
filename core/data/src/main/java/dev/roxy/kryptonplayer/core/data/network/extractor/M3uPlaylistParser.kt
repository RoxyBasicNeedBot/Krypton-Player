package dev.roxy.kryptonplayer.core.data.network.extractor

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.util.Locale
import java.util.concurrent.TimeUnit

data class M3uChannelEntry(
    val name: String,
    val url: String,
    val group: String = "General",
    val logoUrl: String? = null,
    val headers: Map<String, String> = emptyMap(),
)

data class M3uPlaylist(
    val sourceUrl: String,
    val title: String,
    val channels: List<M3uChannelEntry>,
) {
    val groups: List<String> by lazy {
        listOf("ALL") + channels.map { it.group }.distinct().sorted()
    }
}

/**
 * M3UAndroid-inspired parser for multi-channel IPTV / VOD `.m3u` & `.m3u8` playlists.
 * Cleanly distinguishes `#EXTINF` playlists from single HLS video manifests (`#EXT-X-TARGETDURATION` / `#EXT-X-STREAM-INF`).
 */
object M3uPlaylistParser {

    private const val MAX_PLAYLIST_BYTES = 4 * 1024 * 1024
    private const val MAX_CHANNELS = 2000

    private val LOGO_REGEX = Regex("""tvg-logo="([^"]*)"""", RegexOption.IGNORE_CASE)
    private val GROUP_REGEX = Regex("""group-title="([^"]*)"""", RegexOption.IGNORE_CASE)

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(18, TimeUnit.SECONDS)
            .callTimeout(25, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    fun isMultiChannelPlaylist(content: String): Boolean {
        val sample = content.take(8192)
        if ("#EXT-X-TARGETDURATION" in sample || "#EXT-X-STREAM-INF" in sample || "#EXT-X-MEDIA-SEQUENCE" in sample) {
            return false
        }
        val firstExtInf = sample.indexOf("#EXTINF", ignoreCase = true)
        if (firstExtInf < 0) return false
        // Require at least 2 entries or explicit non-HLS #EXTM3U + #EXTINF
        return sample.indexOf("#EXTINF", firstExtInf + 7, ignoreCase = true) > 0 ||
            sample.startsWith("#EXTM3U", ignoreCase = true)
    }

    suspend fun fetchAndParse(
        url: String,
        headers: Map<String, String> = emptyMap(),
    ): M3uPlaylist? = withContext(Dispatchers.IO) {
        val norm = StreamHostDetector.normalizeUrl(url)
        val lower = norm.lowercase(Locale.US)
        val path = lower.substringBefore('?').substringBefore('#')
        if (!path.endsWith(".m3u") && !path.endsWith(".m3u8") && "playlist" !in lower) {
            return@withContext null
        }
        val allowPrivate = !StreamSecurityGuard.isPublicOriginUrl(norm)
        if (StreamSecurityGuard.inspectRequestUrl(norm, blockPrivateNetwork = !allowPrivate).isBlocked) {
            return@withContext null
        }
        val req = Request.Builder().url(norm).get().apply {
            headers.forEach { (k, v) -> header(k, v) }
            if (headers.keys.none { it.equals("User-Agent", true) }) {
                header("User-Agent", "VLC/3.0.21 LibVLC/3.0.21")
            }
        }.build()

        runCatching {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val body = resp.body ?: return@use null
                val text = readBoundedUtf8(body, MAX_PLAYLIST_BYTES)
                if (!isMultiChannelPlaylist(text)) return@use null
                parseText(resp.request.url.toString(), text, allowPrivate)
            }
        }.getOrNull()
    }

    fun parseText(
        sourceUrl: String,
        text: String,
        allowPrivateNetwork: Boolean = true,
    ): M3uPlaylist? {
        if (!isMultiChannelPlaylist(text)) return null
        val channels = ArrayList<M3uChannelEntry>()
        var pendingName = ""
        var pendingGroup = "General"
        var pendingLogo: String? = null
        val pendingHeaders = LinkedHashMap<String, String>()

        text.lineSequence().forEach { rawLine ->
            if (channels.size >= MAX_CHANNELS) return@forEach
            val line = rawLine.trim()
            if (line.isEmpty()) return@forEach
            when {
                line.startsWith("#EXTINF", ignoreCase = true) -> {
                    pendingName = line.substringAfterLast(',', "").trim().ifBlank { "Channel ${channels.size + 1}" }
                    pendingGroup = GROUP_REGEX.find(line)?.groupValues?.getOrNull(1)?.trim().orEmpty().ifBlank { "General" }
                    pendingLogo = LOGO_REGEX.find(line)?.groupValues?.getOrNull(1)?.trim()?.takeIf {
                        it.startsWith("http://", true) || it.startsWith("https://", true)
                    }
                    pendingHeaders.clear()
                }
                line.startsWith("#EXTVLCOPT:", ignoreCase = true) -> {
                    val opt = line.substringAfter(':').trim()
                    when {
                        opt.startsWith("http-referrer=", true) ->
                            pendingHeaders["Referer"] = opt.substringAfter('=').trim()
                        opt.startsWith("http-user-agent=", true) ->
                            pendingHeaders["User-Agent"] = opt.substringAfter('=').trim()
                        opt.startsWith("http-origin=", true) ->
                            pendingHeaders["Origin"] = opt.substringAfter('=').trim()
                    }
                }
                line.startsWith("#KODIPROP:", ignoreCase = true) -> {
                    val prop = line.substringAfter(':').trim()
                    if (prop.startsWith("inputstream.adaptive.stream_headers=", true)) {
                        val parsed = SmartStreamInputParser.parse("https://placeholder/x|${prop.substringAfter('=')}")
                        if (parsed.referer.isNotBlank()) pendingHeaders["Referer"] = parsed.referer
                        if (parsed.userAgent.isNotBlank()) pendingHeaders["User-Agent"] = parsed.userAgent
                        if (parsed.cookie.isNotBlank()) pendingHeaders["Cookie"] = parsed.cookie
                        if (parsed.origin.isNotBlank()) pendingHeaders["Origin"] = parsed.origin
                        if (parsed.authorization.isNotBlank()) pendingHeaders["Authorization"] = parsed.authorization
                    }
                }
                line.startsWith("#") -> Unit
                else -> {
                    val parsedPipe = SmartStreamInputParser.parse(line)
                    val targetUrl = parsedPipe.url
                    val isHttp = targetUrl.startsWith("http://", true) || targetUrl.startsWith("https://", true)
                    val isAllowedScheme = isHttp || targetUrl.startsWith("rtsp://", true) ||
                        targetUrl.startsWith("rtmp://", true) || targetUrl.startsWith("udp://", true)
                    if (isAllowedScheme && (!isHttp || !StreamSecurityGuard.inspectRequestUrl(targetUrl, blockPrivateNetwork = !allowPrivateNetwork).isBlocked)) {
                        val merged = LinkedHashMap<String, String>(pendingHeaders)
                        if (parsedPipe.referer.isNotBlank()) merged["Referer"] = parsedPipe.referer
                        if (parsedPipe.userAgent.isNotBlank()) merged["User-Agent"] = parsedPipe.userAgent
                        if (parsedPipe.cookie.isNotBlank()) merged["Cookie"] = parsedPipe.cookie
                        if (parsedPipe.origin.isNotBlank()) merged["Origin"] = parsedPipe.origin
                        if (parsedPipe.authorization.isNotBlank()) merged["Authorization"] = parsedPipe.authorization
                        channels.add(
                            M3uChannelEntry(
                                name = pendingName.ifBlank { "Channel ${channels.size + 1}" },
                                url = targetUrl,
                                group = pendingGroup,
                                logoUrl = pendingLogo,
                                headers = merged,
                            ),
                        )
                    }
                    pendingName = ""
                    pendingGroup = "General"
                    pendingLogo = null
                    pendingHeaders.clear()
                }
            }
        }

        if (channels.isEmpty()) return null
        val playlistTitle = sourceUrl.substringBefore('?').substringAfterLast('/').ifBlank { "IPTV Playlist" }
        return M3uPlaylist(sourceUrl = sourceUrl, title = playlistTitle, channels = channels)
    }

    private fun readBoundedUtf8(body: okhttp3.ResponseBody, maxBytes: Int): String {
        val input = body.byteStream()
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (total < maxBytes) {
            val read = input.read(buf, 0, minOf(buf.size, maxBytes - total))
            if (read <= 0) break
            out.write(buf, 0, read)
            total += read
        }
        return out.toString(Charsets.UTF_8.name())
    }
}
