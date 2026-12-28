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
    // MoonGetter (Apache-2.0) & CloudStream/ResolveURL pure-Kotlin additions
    GOOGLE_DRIVE("GDRIVE", "Google Drive", true),
    DROPBOX("DBOX", "Dropbox", true),
    ARCHIVE_ORG("ARCHIVE", "Archive.org", true),
    OKRU("OKRU", "OK.ru", true),
    VK("VK", "VK Video", true),
    MAILRU("MAILRU", "Mail.ru", true),
    VIDMOLY("MOLY", "Vidmoly", true),
    UQLOAD("UQLOAD", "Uqload", true),
    SENDVID("SNDVID", "Sendvid", true),
    YOURUPLOAD("YUP", "YourUpload", true),
    FIRELOAD("FIRELD", "Fireload", true),
    HEXLOAD("HEXL", "Hexload", true),
    ONECLOUDFILE("1CLOUD", "1CloudFile", true),
    RPMSTREAM("RPM", "RPMStream", true),
    SAVEFILES("SAVEF", "Savefiles", true),
    VIMEOS("VIMEOS", "Vimeos", true),
    // Direct Per-Site Social & Creator Extractors (zero Cobalt, zero YouTube)
    INSTAGRAM("IG", "Instagram", true),
    TIKTOK("TIKTOK", "TikTok", true),
    TWITTER("X", "X / Twitter", true),
    FACEBOOK("FB", "Facebook", true),
    REDDIT("REDDIT", "Reddit", true),
    DAILYMOTION("DMO", "Dailymotion", true),
    VIMEO("VIMEO", "Vimeo", true),
    BILIBILI("BILI", "Bilibili", true),
    TWITCH("TWITCH", "Twitch", true),
    STREAMABLE("STRMBL", "Streamable", true),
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
    val latencyMs: Long = -1L,
    val contentLengthBytes: Long = -1L,
    val isSeekable: Boolean = false,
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

    // Mirror lists refreshed from ResolveURL (https://github.com/Gujal00/ResolveURL)
    private val LULU_HOSTS = listOf(
        "lulustream", "luluvdo", "luluvdoo", "luluvid", "luluvido", "lulust", "lulu.st",
        "kinoger.pw", "732eg54de", "streamhihi.", "d00ds.site", "lplaygo.",
    )
    private val STREAMTAPE_HOSTS = listOf(
        "streamtape", "streamta.pe", "streamta.site", "shavetape", "watchadsontape",
        "strtape", "strcloud.", "strtpe.", "scloud.online", "stape.",
        "stapadblock", "tapeblocker", "gettapeads", "adblockeronstreamtape",
        "adblocktape.", "antiadtape.", "streamadblock", "streamnoads.",
        "tapeadvertisement.", "tapeadsenjoyer.", "tapewithadblock.",
        "tpead.", "advertape.", "advtpe.",
    )
    private val DOOD_HOSTS = listOf(
        "doodstream", "dood.", "doods.pro", "dsvplay", "dooood", "dooodster",
        "d000d", "d0000d", "d0o0d", "do0od", "ds2play", "ds2video", "doodcdn",
        "vidply", "myvidplay", "doply", "vide0", "vvide0", "playmogo",
        "all3do.", "do7go.", "d-s.io", "my3cloud.",
    )
    private val STREAMWISH_HOSTS = listOf(
        "streamwish", "wishfast", "wishembed", "mwish.", "awish.", "dwish.", "hgcloud.",
        "hglink.", "hgbazooka", "ghbrisk", "cybervynx", "dhcplay", "gradehgplus",
        "tryzendm", "dumbalag", "haxloppd", "davioad", "uasopt", "hanerix",
        "vsembed", "audinifer", "turboembed", "iplayerhls", "hlsflast", "swishsrv",
        "kravaxxa", "guxhag", "playembed.online", "hailindihg",
        "kswplayer.", "embedwish", "flaswish", "obeywish", "jodwish.", "swhoi.",
        "multimovies.", "uqloads.", "doodporn.", "cdnwish", "asnwish.", "nekowish.",
        "neko-stream.", "swdyu.", "sfastwish", "hlswish", "strwish", "wishonly",
        "playerwish", "streamhls.", "strmwis.", "vidmoviesb.", "javsw.",
    )
    private val VIDHIDE_HOSTS = listOf(
        "vidhide", "filelions.", "mlions.pro", "alions.pro", "dlions.pro", "fviplions",
        "javlion.", "kinoger.be", "smoothpre", "dhtpre", "peytonepre", "niikaptx",
        "callistanise", "mivalyo", "ryderjet", "movearnpre", "bingezove", "dingtezuni",
        "dinisglows", "dintezuvio", "minochinos", "earnvids", "morencius",
        "taylorplayer", "videoland.sbs", "moflix-stream", "lumiawatch", "azipcdn.",
    )
    private val FILEMOON_HOSTS = listOf("filemoon", "moonmov", "byse", "ico3c", "kerapoxy")
    private val VIDARA_HOSTS = listOf(
        "vidara.", "vidaarax.", "vidavaca.", "vidaratem.", "vidaraw.", "vidarax.",
        "vidaraa.", "odysseusa.", "handfacesnap.", "namefacesnap.", "thebesthosterv.",
        "vidmatrixa.", "vidchampions.", "antarcticadocs.", "nameitweb.",
    )
    private val MIXDROP_HOSTS = listOf(
        "mixdrop", "mxdrop.", "mixdrp.", "m1xdrop.", "miixdrop.", "miiixdrop.", "miiiixdrop.",
        "mdy48tn97", "md3b0j6hj", "mdbekjwqa", "mdfx9dc8n", "mdzsmutpcvykb", "mixdroop",
    )
    private val VOE_HOSTS = listOf(
        "voe.sx", "voe.", "voe-unblock", "voeunblock", "voeunbl0ck", "voeunblck",
        "voeunblk", "voe-un-block", "voeun-block", "v-o-e-unblock", "un-block-voe",
        "tubelessceliolymph", "simpulumlamerop", "urochsunloath", "nathanfromsubject",
        "yip.su", "metagnathtuggers", "donaldlineelse", "charlestoughrace",
        "jilliandescribecompany", "mikaylaarealike", "christopheruntilpoint",
        "walterprettytheir", "alejandrocenturyon", "richardsarabia", "dianaavoidthey",
        "lauradaydo", "jonathansociallike", "edwardarriveoften", "audaciousdefaulthouse",
        "launchreliantcleaverriver", "kennethofficialitem", "reputationsheriffkennethsand",
        "fittingcentermondaysunday", "lukecomparetwo", "housecardsummerbutton",
        "fraudclatterflyingcar", "wolfdyslectic", "bigclatterhomesguideservice",
        "uptodatefinishconferenceroom", "jayservicestuff", "realfinanceblogcenter",
        "tinycat-voe-fashion", "gamoneinterrupted", "chromotypic",
        "crownmakermacaronicism", "generatesnitrosate", "yodelswartlike",
        "figeterpiazine", "strawberriesporail", "valeronevijao", "timberwoodanotia",
        "apinchcaseation", "nectareousoverelate", "nonesnanking", "smoki.cc",
        "ogladaj.me", "crystaltreatmenteast", "lukesitturn", "chuckle-tube",
        "goofy-banana", "kinoger.ru",
    )
    private val VIDOZA_HOSTS = listOf("vidoza", "videzz")
    private val VIDMOLY_HOSTS = listOf("vidmoly.")
    private val UQLOAD_HOSTS = listOf("uqload.")
    private val SENDVID_HOSTS = listOf("sendvid.")
    private val YOURUPLOAD_HOSTS = listOf("yourupload.")
    private val OKRU_HOSTS = listOf("ok.ru", "odnoklassniki.ru")
    private val VK_HOSTS = listOf("vk.com", "vk.ru", "vkvideo.ru")
    private val RPMSTREAM_HOSTS = listOf("rpmstream.", "rpmvid.")

    private fun hostMatches(host: String, domain: String): Boolean =
        host == domain || host.endsWith(".$domain")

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
            hostMatches(host, "drive.google.com") && ("/file/d/" in lower || "id=" in lower) -> StreamHostKind.GOOGLE_DRIVE
            hostMatches(host, "dropbox.com") -> StreamHostKind.DROPBOX
            hostMatches(host, "archive.org") && ("/details/" in lower || "/embed/" in lower) -> StreamHostKind.ARCHIVE_ORG
            OKRU_HOSTS.any { hostMatches(host, it) } -> StreamHostKind.OKRU
            VK_HOSTS.any { hostMatches(host, it) } &&
                ("video" in lower || "/clip" in lower || "z=clip" in lower || "z=video" in lower) -> StreamHostKind.VK
            hostMatches(host, "my.mail.ru") && "/video/" in lower -> StreamHostKind.MAILRU
            VIDMOLY_HOSTS.any { it in host } -> StreamHostKind.VIDMOLY
            UQLOAD_HOSTS.any { it in host } -> StreamHostKind.UQLOAD
            SENDVID_HOSTS.any { it in host } -> StreamHostKind.SENDVID
            YOURUPLOAD_HOSTS.any { it in host } -> StreamHostKind.YOURUPLOAD
            hostMatches(host, "fireload.com") -> StreamHostKind.FIRELOAD
            "hexload." in host || "hexupload." in host -> StreamHostKind.HEXLOAD
            hostMatches(host, "1cloudfile.com") -> StreamHostKind.ONECLOUDFILE
            RPMSTREAM_HOSTS.any { it in host } && "#" in normalized -> StreamHostKind.RPMSTREAM
            hostMatches(host, "savefiles.com") && "/e/" in lower -> StreamHostKind.SAVEFILES
            hostMatches(host, "vimeos.net") -> StreamHostKind.VIMEOS
            isDirectMediaPath(normalized) -> StreamHostKind.DIRECT
            hostMatches(host, "instagram.com") -> StreamHostKind.INSTAGRAM
            hostMatches(host, "tiktok.com") -> StreamHostKind.TIKTOK
            hostMatches(host, "x.com") || hostMatches(host, "twitter.com") -> StreamHostKind.TWITTER
            hostMatches(host, "facebook.com") || hostMatches(host, "fb.watch") || hostMatches(host, "fb.com") -> StreamHostKind.FACEBOOK
            hostMatches(host, "reddit.com") || hostMatches(host, "redd.it") -> StreamHostKind.REDDIT
            hostMatches(host, "dailymotion.com") || hostMatches(host, "dai.ly") -> StreamHostKind.DAILYMOTION
            hostMatches(host, "vimeo.com") -> StreamHostKind.VIMEO
            hostMatches(host, "bilibili.com") || hostMatches(host, "b23.tv") -> StreamHostKind.BILIBILI
            hostMatches(host, "twitch.tv") -> StreamHostKind.TWITCH
            hostMatches(host, "streamable.com") -> StreamHostKind.STREAMABLE
            DynamicHostRegistry.detectDynamicHostKind(host) != null -> DynamicHostRegistry.detectDynamicHostKind(host)!!
            scheme == "http" || scheme == "https" -> StreamHostKind.GENERIC_WEB
            else -> StreamHostKind.DIRECT
        }
    }
}
