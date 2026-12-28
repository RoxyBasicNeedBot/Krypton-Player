package dev.roxy.kryptonplayer.core.data.network.extractor

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.net.URI
import java.net.URLDecoder
import java.util.Locale
import java.util.concurrent.TimeUnit

data class OpenDirectoryEntry(
    val url: String,
    val name: String,
    val isFolder: Boolean,
    val sizeHint: String = "",
    val matchingSubtitles: List<String> = emptyList(),
)

data class OpenDirectoryListing(
    val baseUrl: String,
    val title: String,
    val entries: List<OpenDirectoryEntry>,
) {
    val videoCount: Int get() = entries.count { !it.isFolder }
    val folderCount: Int get() = entries.count { it.isFolder }
}

/**
 * Pure-Kotlin parser for Apache / nginx / Caddy / lighttpd / Python `Index of /...` open directories.
 * Automatically groups playable video files, navigable subfolders, and matching `.srt`/`.vtt` subtitles.
 */
object OpenDirectoryParser {

    private const val MAX_HTML_BYTES = 1024 * 1024
    private const val MAX_ENTRIES = 1000

    private val VIDEO_EXTS = setOf(".mp4", ".mkv", ".webm", ".mov", ".avi", ".m4v", ".flv", ".ts", ".3gp")
    private val SUBTITLE_EXTS = setOf(".srt", ".vtt", ".ass", ".ssa")
    private val HREF_REGEX = Regex("""<a\s+[^>]*href\s*=\s*["']([^"']+)["'][^>]*>(.*?)</a>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val SIZE_HINT_REGEX = Regex("""\b(\d+(?:\.\d+)?\s*(?:KB|MB|GB|TB|K|M|G))\b""", RegexOption.IGNORE_CASE)
    private val TAG_STRIP_REGEX = Regex("""<[^>]+>""")

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .callTimeout(20, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    fun looksLikeDirectoryListing(html: String): Boolean {
        val sample = html.take(4096).lowercase(Locale.US)
        return "<title>index of" in sample ||
            "<h1>index of" in sample ||
            "directory listing for" in sample ||
            "parent directory" in sample
    }

    suspend fun fetchAndParse(
        url: String,
        headers: Map<String, String> = emptyMap(),
    ): OpenDirectoryListing? = withContext(Dispatchers.IO) {
        val norm = StreamHostDetector.normalizeUrl(url)
        val allowPrivate = !StreamSecurityGuard.isPublicOriginUrl(norm)
        val gate = StreamSecurityGuard.inspectRequestUrl(norm, blockPrivateNetwork = !allowPrivate)
        if (gate.isBlocked) return@withContext null

        val req = Request.Builder().url(norm).get().apply {
            headers.forEach { (k, v) -> header(k, v) }
            if (headers.keys.none { it.equals("User-Agent", true) }) {
                header("User-Agent", SmartStreamInputParser.USER_AGENT_PRESETS.first().value)
            }
        }.build()

        runCatching {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val ct = resp.header("Content-Type")?.lowercase(Locale.US).orEmpty()
                if ("html" !in ct && ct.isNotBlank()) return@use null
                val body = resp.body ?: return@use null
                val html = readBoundedUtf8(body, MAX_HTML_BYTES)
                if (!looksLikeDirectoryListing(html)) return@use null
                parseHtml(resp.request.url.toString(), html, allowPrivate)
            }
        }.getOrNull()
    }

    fun parseHtml(
        baseUrl: String,
        html: String,
        allowPrivateNetwork: Boolean = true,
    ): OpenDirectoryListing? {
        if (!looksLikeDirectoryListing(html)) return null
        val baseUri = runCatching { URI(baseUrl) }.getOrNull() ?: return null
        val basePath = baseUri.path.orEmpty()

        val folders = LinkedHashMap<String, OpenDirectoryEntry>()
        val videos = LinkedHashMap<String, OpenDirectoryEntry>()
        val subtitles = LinkedHashMap<String, String>() // normalized baseName -> absolute url

        HREF_REGEX.findAll(html).forEach { match ->
            if (folders.size + videos.size >= MAX_ENTRIES) return@forEach
            val rawHref = match.groupValues[1].trim()
            val rawText = TAG_STRIP_REGEX.replace(match.groupValues[2], "").trim()
            if (rawHref.isEmpty() || rawHref.startsWith("?") || rawHref.startsWith("#")) return@forEach
            if (rawHref == "../" || rawHref == "./" || rawHref.equals("parent directory", true)) return@forEach
            if (rawText.equals("parent directory", true)) return@forEach

            val resolved = runCatching { baseUri.resolve(rawHref).toString() }.getOrNull() ?: return@forEach
            if (!resolved.startsWith("http://", true) && !resolved.startsWith("https://", true)) return@forEach
            if (StreamSecurityGuard.inspectRequestUrl(resolved, blockPrivateNetwork = !allowPrivateNetwork).isBlocked) return@forEach

            val resolvedUri = runCatching { URI(resolved) }.getOrNull() ?: return@forEach
            val resPath = resolvedUri.path.orEmpty()
            // Skip parent links pointing above current directory
            if (rawHref.startsWith("/") && basePath.isNotBlank() && resPath.length < basePath.length && basePath.startsWith(resPath)) {
                return@forEach
            }

            val lowerPath = resPath.lowercase(Locale.US)
            val tailAfterMatch = html.substring(match.range.last + 1, minOf(html.length, match.range.last + 90))
            val sizeHint = SIZE_HINT_REGEX.find(tailAfterMatch)?.groupValues?.getOrNull(1).orEmpty()

            val decodedName = runCatching {
                URLDecoder.decode(rawHref.trimEnd('/').substringAfterLast('/'), "UTF-8")
            }.getOrDefault(rawText.ifBlank { rawHref })

            when {
                rawHref.endsWith("/") -> {
                    if (resolved != baseUrl && decodedName.isNotBlank() && decodedName != "..") {
                        folders[resolved] = OpenDirectoryEntry(
                            url = resolved,
                            name = decodedName.ifBlank { rawText },
                            isFolder = true,
                        )
                    }
                }
                SUBTITLE_EXTS.any { lowerPath.endsWith(it) } -> {
                    val baseStem = decodedName.substringBeforeLast('.').lowercase(Locale.US)
                    if (baseStem.isNotEmpty()) subtitles[baseStem] = resolved
                }
                VIDEO_EXTS.any { lowerPath.endsWith(it) } -> {
                    videos[resolved] = OpenDirectoryEntry(
                        url = resolved,
                        name = decodedName.ifBlank { rawText },
                        isFolder = false,
                        sizeHint = sizeHint,
                    )
                }
            }
        }

        if (folders.isEmpty() && videos.isEmpty()) return null

        val matchedVideos = videos.values.map { vid ->
            val stem = vid.name.substringBeforeLast('.').lowercase(Locale.US)
            val matching = subtitles.entries
                .filter { (subStem, _) -> subStem == stem || subStem.startsWith("$stem.") }
                .map { it.value }
            vid.copy(matchingSubtitles = matching)
        }.sortedBy { it.name.lowercase(Locale.US) }

        val sortedFolders = folders.values.sortedBy { it.name.lowercase(Locale.US) }
        val title = runCatching {
            URLDecoder.decode(baseUri.path.orEmpty().trimEnd('/').substringAfterLast('/'), "UTF-8")
        }.getOrDefault("").ifBlank { baseUri.host.orEmpty().ifBlank { "Directory" } }

        return OpenDirectoryListing(
            baseUrl = baseUrl,
            title = title,
            entries = sortedFolders + matchedVideos,
        )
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
