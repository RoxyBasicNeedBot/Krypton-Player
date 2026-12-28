package dev.roxy.kryptonplayer.core.data.network.extractor

import java.net.URLDecoder
import java.util.Locale

data class ParsedStreamInput(
    val url: String,
    val referer: String = "",
    val userAgent: String = "",
    val cookie: String = "",
    val origin: String = "",
    val authorization: String = "",
    val extraHeaders: Map<String, String> = emptyMap(),
    val detectedFormat: String = "url", // "url", "curl", "kodi_pipe"
) {
    val hasExtractedHeaders: Boolean
        get() = referer.isNotBlank() ||
            userAgent.isNotBlank() ||
            cookie.isNotBlank() ||
            origin.isNotBlank() ||
            authorization.isNotBlank() ||
            extraHeaders.isNotEmpty()
}

data class StreamUserAgentPreset(
    val label: String,
    val value: String,
)

/**
 * Universal smart paste parser supporting:
 * - Standard direct / hoster URLs
 * - Kodi pipe syntax (`https://cdn/video.m3u8|Referer=https://site/&User-Agent=...&Cookie=...`)
 * - Raw `curl` commands copied from Chrome/Edge/Firefox DevTools (`-H`, `-A`, `-e`, `-b`, `--url`)
 */
object SmartStreamInputParser {

    val USER_AGENT_PRESETS: List<StreamUserAgentPreset> = listOf(
        StreamUserAgentPreset(
            label = "Chrome Desktop",
            value = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36",
        ),
        StreamUserAgentPreset(
            label = "Chrome Mobile",
            value = "Mozilla/5.0 (Linux; Android 14; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36",
        ),
        StreamUserAgentPreset(
            label = "VLC",
            value = "VLC/3.0.21 LibVLC/3.0.21",
        ),
        StreamUserAgentPreset(
            label = "ExoPlayer",
            value = "ExoPlayerLib/2.19.1",
        ),
    )

    private val CURL_URL_REGEX = Regex("""(?:--url\s+|curl\s+(?:-[A-Za-z0-9-]+\s+(?:'[^']*'|"[^"]*"|\S+)\s+)*)(?:'(https?://[^']+)'|"(https?://[^"]+)"|(https?://\S+))""", RegexOption.IGNORE_CASE)
    private val CURL_HEADER_REGEX = Regex("""(?:-H|--header)\s+(?:'([^']+)'|"([^"]+)")""", RegexOption.IGNORE_CASE)
    private val CURL_UA_REGEX = Regex("""(?:-A|--user-agent)\s+(?:'([^']+)'|"([^"]+)"|(\S+))""", RegexOption.IGNORE_CASE)
    private val CURL_REF_REGEX = Regex("""(?:-e|--referer)\s+(?:'([^']+)'|"([^"]+)"|(\S+))""", RegexOption.IGNORE_CASE)
    private val CURL_COOKIE_REGEX = Regex("""(?:-b|--cookie)\s+(?:'([^']+)'|"([^"]+)"|(\S+))""", RegexOption.IGNORE_CASE)

    fun parse(raw: String): ParsedStreamInput {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ParsedStreamInput(url = "")

        if (trimmed.startsWith("curl ", ignoreCase = true) || trimmed.startsWith("curl\n", ignoreCase = true)) {
            val parsedCurl = parseCurl(trimmed)
            if (parsedCurl.url.isNotBlank()) return parsedCurl
        }

        if ('|' in trimmed && (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true))) {
            val parsedPipe = parseKodiPipe(trimmed)
            if (parsedPipe.hasExtractedHeaders) return parsedPipe
        }

        return ParsedStreamInput(url = trimmed, detectedFormat = "url")
    }

    private fun parseKodiPipe(raw: String): ParsedStreamInput {
        val urlPart = raw.substringBefore('|').trim()
        val headerPart = raw.substringAfter('|', "").trim()
        if (headerPart.isEmpty()) return ParsedStreamInput(url = urlPart)

        var referer = ""
        var userAgent = ""
        var cookie = ""
        var origin = ""
        var authorization = ""
        val extra = LinkedHashMap<String, String>()

        headerPart.split('&').forEach { pair ->
            val idx = pair.indexOf('=')
            if (idx <= 0) return@forEach
            val key = pair.substring(0, idx).trim()
            val rawVal = pair.substring(idx + 1).trim()
            val value = runCatching { URLDecoder.decode(rawVal, "UTF-8") }.getOrDefault(rawVal)
                .replace("\r", "").replace("\n", "").trim()
            if (value.isEmpty()) return@forEach
            when (key.lowercase(Locale.US)) {
                "referer", "referrer" -> referer = value
                "user-agent", "ua" -> userAgent = value
                "cookie" -> cookie = value
                "origin" -> origin = value
                "authorization", "auth" -> authorization = value
                else -> extra[key] = value
            }
        }
        return ParsedStreamInput(
            url = urlPart,
            referer = referer,
            userAgent = userAgent,
            cookie = cookie,
            origin = origin,
            authorization = authorization,
            extraHeaders = extra,
            detectedFormat = "kodi_pipe",
        )
    }

    private fun parseCurl(raw: String): ParsedStreamInput {
        val collapsed = raw
            .replace("\\\r\n", " ")
            .replace("\\\n", " ")
            .replace("^\r\n", " ")
            .replace("^\n", " ")
            .trim()

        val urlMatch = CURL_URL_REGEX.find(collapsed)
        val url = urlMatch?.groupValues?.drop(1)?.firstOrNull { it.isNotBlank() }.orEmpty()
            .ifBlank {
                Regex("""['"]?(https?://[^'"\s]+)['"]?""").find(collapsed)?.groupValues?.getOrNull(1).orEmpty()
            }

        var referer = ""
        var userAgent = ""
        var cookie = ""
        var origin = ""
        var authorization = ""
        val extra = LinkedHashMap<String, String>()

        CURL_HEADER_REGEX.findAll(collapsed).forEach { m ->
            val line = m.groupValues.drop(1).firstOrNull { it.isNotBlank() }.orEmpty()
            val colon = line.indexOf(':')
            if (colon <= 0) return@forEach
            val key = line.substring(0, colon).trim()
            val value = line.substring(colon + 1).replace("\r", "").replace("\n", "").trim()
            if (value.isEmpty()) return@forEach
            when (key.lowercase(Locale.US)) {
                "referer", "referrer" -> referer = value
                "user-agent" -> userAgent = value
                "cookie" -> cookie = value
                "origin" -> origin = value
                "authorization" -> authorization = value
                else -> extra[key] = value
            }
        }

        CURL_UA_REGEX.find(collapsed)?.groupValues?.drop(1)?.firstOrNull { it.isNotBlank() }?.let {
            if (userAgent.isBlank()) userAgent = it.trim()
        }
        CURL_REF_REGEX.find(collapsed)?.groupValues?.drop(1)?.firstOrNull { it.isNotBlank() }?.let {
            if (referer.isBlank()) referer = it.trim()
        }
        CURL_COOKIE_REGEX.find(collapsed)?.groupValues?.drop(1)?.firstOrNull { it.isNotBlank() }?.let {
            if (cookie.isBlank()) cookie = it.trim()
        }

        return ParsedStreamInput(
            url = url,
            referer = referer,
            userAgent = userAgent,
            cookie = cookie,
            origin = origin,
            authorization = authorization,
            extraHeaders = extra,
            detectedFormat = "curl",
        )
    }
}
