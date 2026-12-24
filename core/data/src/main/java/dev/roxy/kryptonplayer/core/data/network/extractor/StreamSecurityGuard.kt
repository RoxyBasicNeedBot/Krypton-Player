package dev.roxy.kryptonplayer.core.data.network.extractor

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.net.URI

enum class BlockedThreatCategory {
    TRACKER_TELEMETRY,
    AD_POPUP_REDIRECT,
    CRYPTO_MINER,
    EXECUTABLE_MALWARE,
    LOCAL_NETWORK_SSRF,
    UNSAFE_SCHEME,
}

data class ThreatCheckResult(
    val isBlocked: Boolean,
    val category: BlockedThreatCategory? = null,
    val reason: String? = null,
)

/**
 * Security & privacy guardrail for third-party video hosters (LuluStream, Streamtape, DoodStream, etc.).
 * Blocks executable malware traps (.apk/.exe), ad/pop-under networks, third-party analytics/telemetry,
 * crypto-miners, dangerous URI schemes (intent://, file://, javascript:), and private LAN SSRF hops.
 */
object StreamSecurityGuard {

    private val ALLOWED_WEB_SCHEMES = setOf("http", "https")

    private val EXECUTABLE_EXTENSIONS = listOf(
        ".apk", ".xapk", ".apkm", ".aab",
        ".exe", ".msi", ".msp", ".com", ".scr", ".pif",
        ".bat", ".cmd", ".ps1", ".vbs", ".vbe", ".jse", ".wsf",
        ".sh", ".deb", ".rpm", ".dmg", ".pkg", ".appimage",
        ".iso", ".img", ".jar", ".zip", ".rar", ".7z", ".tar", ".gz",
        ".wasm",
    )

    private val DANGEROUS_CONTENT_TYPES = listOf(
        "application/vnd.android.package-archive",
        "application/x-msdownload",
        "application/x-msdos-program",
        "application/x-executable",
        "application/x-sh",
        "application/x-bat",
        "application/x-debian-package",
        "application/x-apple-diskimage",
        "application/java-archive",
    )

    private val TRACKER_TELEMETRY_DOMAINS = listOf(
        "google-analytics.com",
        "analytics.google.com",
        "googletagmanager.com",
        "googletagservices.com",
        "mc.yandex.ru",
        "metrika.yandex",
        "cloudflareinsights.com",
        "histats.com",
        "whos.amung.us",
        "amung.us",
        "mixpanel.com",
        "amplitude.com",
        "segment.io",
        "segment.com",
        "hotjar.com",
        "clarity.ms",
        "fullstory.com",
        "sentry.io",
        "bugsnag.com",
        "newrelic.com",
        "datadoghq.com",
        "plausible.io",
        "matomo.",
        "connect.facebook.net",
        "facebook.com/tr",
        "scorecardresearch.com",
        "quantserve.com",
        "chartbeat.com",
        "omtrdc.net",
        "demdex.net",
        "browser-intake-datadoghq",
        "nr-data.net",
    )

    private val AD_POPUP_DOMAINS = listOf(
        "doubleclick.net",
        "googlesyndication.com",
        "googleadservices.com",
        "popads.net",
        "popcash.net",
        "exoclick.com",
        "exosrv.com",
        "realsrv.com",
        "magsrv.com",
        "juicyads.com",
        "adsterra",
        "propellerads",
        "monetag",
        "hilltopads",
        "tsyndicate.com",
        "acscdn.com",
        "highperformanceformat.com",
        "a-ads.com",
        "clickadu",
        "admaven",
        "ad-maven",
        "trafficjunky",
        "trafficstars",
        "plugrush",
        "bidvertiser",
        "revcontent",
        "taboola.com",
        "outbrain.com",
        "mgid.com",
        "pushwoosh",
        "onesignal.com",
        "richads",
        "adspyglass",
        "onclick",
        "betteradsystem",
        "adskeeper",
        "dtscout.com",
        "bidgear.com",
        "adnxs.com",
        "rubiconproject.com",
        "pubmatic.com",
        "openx.net",
        "criteo.com",
    )

    private val CRYPTO_MINER_SIGNATURES = listOf(
        "coinhive",
        "coin-hive",
        "jsecoin",
        "cryptonight",
        "minero.cc",
        "webminepool",
        "crypto-loot",
        "authedmine",
        "coinimp",
        "disable-devtool",
        "devtools-detector",
    )

    private val TRACKER_PATH_TOKENS = listOf(
        "/vast",
        "/vmap",
        "/pagead/",
        "/pixel.gif",
        "/beacon",
        "/telemetry",
        "/collect?",
        "/gtag/",
        "/analytics.js",
        "/matomo.js",
        "/piwik.js",
    )

    /**
     * Checks any HTTP/WebView request URL against malware, telemetry, ad-network, and SSRF rules.
     */
    fun inspectRequestUrl(
        rawUrl: String,
        blockPrivateNetwork: Boolean = true,
    ): ThreatCheckResult {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) {
            return ThreatCheckResult(true, BlockedThreatCategory.UNSAFE_SCHEME, "Empty URL")
        }

        val scheme = trimmed.substringBefore("://", "").substringBefore(":").lowercase()
        if (scheme !in ALLOWED_WEB_SCHEMES) {
            return ThreatCheckResult(
                isBlocked = true,
                category = BlockedThreatCategory.UNSAFE_SCHEME,
                reason = "Blocked non-HTTP scheme ($scheme)",
            )
        }

        if (trimmed.any { it == '\n' || it == '\r' || it == '\u0000' }) {
            return ThreatCheckResult(
                isBlocked = true,
                category = BlockedThreatCategory.UNSAFE_SCHEME,
                reason = "Invalid URL format",
            )
        }

        val parsedHttpUrl = trimmed.toHttpUrlOrNull()
            ?: return ThreatCheckResult(
                isBlocked = true,
                category = BlockedThreatCategory.UNSAFE_SCHEME,
                reason = "Invalid URL format",
            )

        val host = parsedHttpUrl.host.lowercase().removePrefix("www.")
        if (host.isBlank()) {
            return ThreatCheckResult(true, BlockedThreatCategory.UNSAFE_SCHEME, "Missing host")
        }

        if (blockPrivateNetwork && isPrivateOrLocalHost(host)) {
            return ThreatCheckResult(
                isBlocked = true,
                category = BlockedThreatCategory.LOCAL_NETWORK_SSRF,
                reason = "Blocked access to private/local network host ($host)",
            )
        }

        val lower = trimmed.lowercase()
        val pathPart = lower.substringBefore("?").substringBefore("#")

        if (EXECUTABLE_EXTENSIONS.any { ext -> pathPart.endsWith(ext) || "$ext?" in lower || "$ext&" in lower }) {
            return ThreatCheckResult(
                isBlocked = true,
                category = BlockedThreatCategory.EXECUTABLE_MALWARE,
                reason = "Blocked executable/archive payload URL",
            )
        }

        if (CRYPTO_MINER_SIGNATURES.any { it in lower }) {
            return ThreatCheckResult(
                isBlocked = true,
                category = BlockedThreatCategory.CRYPTO_MINER,
                reason = "Blocked crypto-miner / anti-debug script ($host)",
            )
        }

        if (TRACKER_TELEMETRY_DOMAINS.any { it in host || it in lower } || TRACKER_PATH_TOKENS.any { it in lower }) {
            return ThreatCheckResult(
                isBlocked = true,
                category = BlockedThreatCategory.TRACKER_TELEMETRY,
                reason = "Blocked third-party telemetry/analytics ($host)",
            )
        }

        if (AD_POPUP_DOMAINS.any { it in host }) {
            return ThreatCheckResult(
                isBlocked = true,
                category = BlockedThreatCategory.AD_POPUP_REDIRECT,
                reason = "Blocked popup/ad network ($host)",
            )
        }

        return ThreatCheckResult(isBlocked = false)
    }

    /**
     * Checks HTTP headers & filename hints for dangerous payloads (e.g. malicious `.apk` download responses).
     */
    fun isDangerousPayloadResponse(
        contentType: String?,
        contentDisposition: String?,
        finalUrl: String,
    ): Boolean {
        val ct = contentType?.lowercase().orEmpty()
        val cd = contentDisposition?.lowercase().orEmpty()
        if (DANGEROUS_CONTENT_TYPES.any { it in ct }) return true
        if (EXECUTABLE_EXTENSIONS.any { ext -> ext in cd }) return true
        return inspectRequestUrl(finalUrl, blockPrivateNetwork = false).category == BlockedThreatCategory.EXECUTABLE_MALWARE
    }

    /**
     * Validates an extracted stream candidate URL before exposing or launching it in `libmpv`.
     */
    fun isSafeExtractedStreamUrl(
        rawUrl: String,
        allowPrivateNetwork: Boolean = false,
    ): Boolean {
        val res = inspectRequestUrl(rawUrl, blockPrivateNetwork = !allowPrivateNetwork)
        return !res.isBlocked
    }

    /**
     * Returns true if [rawHost] points to loopback, RFC1918 LAN, link-local metadata, or internal `.local` hosts.
     */
    fun isPrivateOrLocalHost(rawHost: String): Boolean {
        val host = rawHost.trim().lowercase().trimStart('[').trimEnd(']')
        if (host.isEmpty()) return true
        if (host == "localhost" || host == "0.0.0.0" || host == "::1" || host.endsWith(".local") || host.endsWith(".internal") || host.endsWith(".localhost")) {
            return true
        }
        if (host.startsWith("fe80:") || host.startsWith("fc00:") || host.startsWith("fd") || host.startsWith("::ffff:127.") || host.startsWith("::ffff:10.") || host.startsWith("::ffff:192.168.")) {
            return true
        }
        val ipv4 = host.split('.')
        if (ipv4.size == 4 && ipv4.all { it.toIntOrNull() in 0..255 }) {
            val a = ipv4[0].toInt()
            val b = ipv4[1].toInt()
            return when {
                a == 0 -> true
                a == 10 -> true
                a == 127 -> true
                a == 169 && b == 254 -> true
                a == 172 && b in 16..31 -> true
                a == 192 && b == 168 -> true
                a == 100 && b in 64..127 -> true
                else -> false
            }
        }
        return false
    }

    fun isPublicOriginUrl(rawUrl: String): Boolean {
        val host = runCatching { URI(StreamHostDetector.normalizeUrl(rawUrl)).host.orEmpty() }
            .getOrElse { StreamHostDetector.extractHost(rawUrl) }
        return host.isNotBlank() && !isPrivateOrLocalHost(host)
    }
}
