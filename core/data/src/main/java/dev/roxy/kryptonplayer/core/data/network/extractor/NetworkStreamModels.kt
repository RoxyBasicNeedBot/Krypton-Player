package dev.roxy.kryptonplayer.core.data.network.extractor

import java.net.URI

/**
 * Supported video-hosting & streaming link kinds recognized by Network Stream.
 */
enum class StreamHostKind(
    val badge: String,
    val displayName: String,
    val supportsExtraction: Boolean,
) {
    LULUSTREAM("LULU", "LuluStream", true),
    STREAMTAPE("TAPE", "Streamtape", true),
    DOODSTREAM("DOOD", "DoodStream", true),
    STREAMWISH("WISH", "StreamWish", true),
    VIDHIDE("HIDE", "VidHide", true),
    FILEMOON("MOON", "FileMoon", true),
    VIDARA("VIDARA", "Vidara", true),
    MIXDROP("MIX", "MixDrop", true),
    VOE("VOE", "VOE", true),
    PIXELDRAIN("PIXEL", "Pixeldrain", true),
    GOFILE("GOFILE", "GoFile", true),
    MEDIAFIRE("MFIRE", "MediaFire", true),
    VIDOZA("VIDOZA", "Vidoza", true),
    MP4UPLOAD("MP4UP", "Mp4Upload", true),
    GENERIC_WEB("WEB", "Web Embed", true),
    DIRECT("STREAM", "Direct Stream", false),
}

data class ResolvedSubtitleTrack(
    val url: String,
    val label: String = "Subtitle",
    val language: String? = null,
)

data class ResolvedStreamSource(
    val url: String,
    val label: String,
    val qualityLabel: String = "Auto",
    val isHls: Boolean = false,
    val isDash: Boolean = false,
    val headers: Map<String, String> = emptyMap(),
    val isMediaVerified: Boolean = false,
)

data class ResolvedStreamResult(
    val originalUrl: String,
    val hostKind: StreamHostKind,
    val hostDisplayName: String,
    val title: String? = null,
    val thumbnailUrl: String? = null,
    val sources: List<ResolvedStreamSource> = emptyList(),
    val subtitles: List<ResolvedSubtitleTrack> = emptyList(),
    val needsBrowserSniff: Boolean = false,
    val diagnosticMessage: String? = null,
) {
    val isResolved: Boolean get() = sources.isNotEmpty()
}

object StreamHostDetector {

    private val DIRECT_SCHEMES = setOf("tdlib", "rtsp", "rtmp", "rtmps", "rtmpe", "rtp", "udp", "mms", "mmst", "mmsh", "httplive", "content", "file")
    private val DIRECT_EXTENSIONS = listOf(".m3u8", ".mpd", ".mp4", ".mkv", ".webm", ".mov", ".avi", ".flv", ".ts", ".m4v", ".3gp")

    private val LULU_HOSTS = listOf("lulustream", "luluvdo", "luluvdoo", "luluvid", "lulust", "lulu.st", "kinoger.pw", "732eg54de")
    private val STREAMTAPE_HOSTS = listOf("streamtape", "streamta.pe", "shavetape", "watchadsontape", "strtape", "stapadblock", "tapeblocker", "gettapeads", "adblockeronstreamtape", "stape.")
    private val DOOD_HOSTS = listOf("doodstream", "dood.", "doods.pro", "dsvplay", "dooood", "d000d", "d0000d", "do0od", "ds2play", "ds2video", "doodcdn", "vidply", "myvidplay", "doply", "vide0", "playmogo")
    private val STREAMWISH_HOSTS = listOf(
        "streamwish", "wishfast", "wishembed", "mwish.", "awish.", "dwish.", "hgcloud.",
        "kswplayer.", "embedwish", "flaswish", "obeywish", "jodwish.", "swhoi.",
        "multimovies.", "uqloads.", "doodporn.", "cdnwish", "asnwish.", "nekowish.",
        "neko-stream.", "swdyu.", "sfastwish", "hlswish", "strwish", "wishonly",
        "playerwish", "streamhls.",
    )
    private val VIDHIDE_HOSTS = listOf("vidhide", "filelions.", "kinoger.be", "smoothpre", "dhtpre", "peytonepre", "niikaptx", "callistanise", "mivalyo", "ryderjet")
    private val FILEMOON_HOSTS = listOf("filemoon", "moonmov", "byse", "ico3c", "kerapoxy")
    private val VIDARA_HOSTS = listOf(
        "vidara.", "vidaarax.", "vidavaca.", "vidaratem.", "vidaraw.", "vidarax.",
        "vidaraa.", "odysseusa.", "handfacesnap.", "namefacesnap.", "thebesthosterv.",
        "vidmatrixa.", "vidchampions.", "antarcticadocs.", "nameitweb.",
    )
    private val MIXDROP_HOSTS = listOf("mixdrop", "mxdrop.", "mdy48tn97", "md3b0j6hj", "mdbekjwqa", "mdfx9dc8n", "mixdroop")
    private val VOE_HOSTS = listOf(
        "voe.sx", "voe.", "tubelessceliolymph", "simpulumlamerop", "urochsunloath",
        "nathanfromsubject", "yip.su", "metagnathtuggers", "donaldlineelse",
        "charlestoughrace", "jilliandescribecompany", "mikaylaarealike",
        "christopheruntilpoint", "walterprettytheir", "alejandrocenturyon",
        "richardsarabia", "dianaavoidthey", "lauradaydo",
    )
    private val VIDOZA_HOSTS = listOf("vidoza", "videzz")

    fun normalizeUrl(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        return when {
            trimmed.startsWith("//") -> "https:$trimmed"
            "://" in trimmed -> trimmed
            else -> "https://$trimmed"
        }
    }

    fun extractHost(rawUrl: String): String {
        val normalized = normalizeUrl(rawUrl)
        return runCatching { URI(normalized).host?.lowercase().orEmpty() }
            .getOrElse {
                normalized.substringAfter("://", normalized)
                    .substringBefore("/")
                    .substringBefore("?")
                    .substringBefore(":")
                    .lowercase()
            }
            .removePrefix("www.")
    }

    fun extractOrigin(rawUrl: String): String {
        val normalized = normalizeUrl(rawUrl)
        return runCatching {
            val uri = URI(normalized)
            val scheme = uri.scheme?.lowercase() ?: "https"
            val host = uri.host ?: return@runCatching ""
            val portSuffix = if (uri.port > 0 && uri.port != 80 && uri.port != 443) ":${uri.port}" else ""
            "$scheme://$host$portSuffix"
        }.getOrDefault("")
    }

    fun isDirectMediaPath(rawUrl: String): Boolean {
        val normalized = normalizeUrl(rawUrl).lowercase()
        val pathPart = normalized.substringBefore("?").substringBefore("#")
        if (DIRECT_EXTENSIONS.any { pathPart.endsWith(it) }) return true
        if ("/get_video" in pathPart && "streamtape" !in pathPart) return true
        if ("pixeldrain.com/api/file/" in normalized || "pixeldrain.dev/api/file/" in normalized) return true
        return false
    }

    fun detectHostKind(rawUrl: String): StreamHostKind {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return StreamHostKind.DIRECT
        val normalized = normalizeUrl(trimmed)
        val scheme = normalized.substringBefore("://", "").lowercase()
        if (scheme in DIRECT_SCHEMES) return StreamHostKind.DIRECT

        val host = extractHost(normalized)
        val lower = normalized.lowercase()

        // Already a Pixeldrain direct binary endpoint? Play directly.
        if ("pixeldrain.com/api/file/" in lower || "pixeldrain.dev/api/file/" in lower) return StreamHostKind.DIRECT

        return when {
            LULU_HOSTS.any { it in host } -> StreamHostKind.LULUSTREAM
            STREAMTAPE_HOSTS.any { it in host } -> StreamHostKind.STREAMTAPE
            STREAMWISH_HOSTS.any { it in host } -> StreamHostKind.STREAMWISH
            DOOD_HOSTS.any { it in host } -> StreamHostKind.DOODSTREAM
            VIDHIDE_HOSTS.any { it in host } -> StreamHostKind.VIDHIDE
            FILEMOON_HOSTS.any { it in host } -> StreamHostKind.FILEMOON
            VIDARA_HOSTS.any { it in host } -> StreamHostKind.VIDARA
            MIXDROP_HOSTS.any { it in host } -> StreamHostKind.MIXDROP
            VOE_HOSTS.any { it in host } -> StreamHostKind.VOE
            "pixeldrain." in host -> StreamHostKind.PIXELDRAIN
            "gofile.io" in host -> StreamHostKind.GOFILE
            "mediafire.com" in host -> StreamHostKind.MEDIAFIRE
            VIDOZA_HOSTS.any { it in host } -> StreamHostKind.VIDOZA
            "mp4upload." in host -> StreamHostKind.MP4UPLOAD
            isDirectMediaPath(normalized) -> StreamHostKind.DIRECT
            scheme == "http" || scheme == "https" -> StreamHostKind.GENERIC_WEB
            else -> StreamHostKind.DIRECT
        }
    }
}
