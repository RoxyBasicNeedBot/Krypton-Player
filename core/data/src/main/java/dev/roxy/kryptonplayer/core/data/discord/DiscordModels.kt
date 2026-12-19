package dev.roxy.kryptonplayer.core.data.discord

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import dev.roxy.kryptonplayer.core.common.playback.PlaybackStateSnapshot
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

/** How Discord displays Krypton Player's Rich Presence activity. */
enum class PresenceKind(
    val wireName: String,
    val label: String,
    val discordType: Int,
) {
    WATCHING("watching", "Watching", 3),
    LISTENING("listening", "Listening", 2),
    PLAYING("playing", "Playing", 0),
    ;

    companion object {
        fun fromWire(value: String?): PresenceKind =
            entries.firstOrNull { it.wireName.equals(value, ignoreCase = true) } ?: WATCHING
    }
}

/** Picture source displayed inside Discord's Rich Presence card. */
enum class PresenceImage(
    val label: String,
    val forLargeImage: Boolean,
) {
    OFF("Turn off", false),
    ARTWORK("Video / Poster artwork", true),
    APP_LOGO("Krypton logo", true),
    PLAYBACK_STATUS("Playback status badge", false),
    CUSTOM("Custom image URL", true),
    ;

    companion object {
        val ForLarge: List<PresenceImage> = listOf(ARTWORK, APP_LOGO, CUSTOM, OFF)
        val ForSmall: List<PresenceImage> = listOf(PLAYBACK_STATUS, APP_LOGO, ARTWORK, CUSTOM, OFF)

        fun fromName(value: String?): PresenceImage? =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) }
    }
}

/** Action link opened when a friend clicks a Discord Rich Presence button. */
enum class PresenceButtonTarget(
    val label: String,
) {
    GITHUB("Krypton Player GitHub"),
    WEBSITE("Krypton Website"),
    TELEGRAM("Telegram Community"),
    TMDB_SEARCH("Search on TMDB"),
    IMDB_SEARCH("Search on IMDb"),
    ;

    fun urlFor(video: NowPlayingVideo): String {
        val query = URLEncoder.encode(video.title.trim(), StandardCharsets.UTF_8.name())
        return when (this) {
            GITHUB -> "https://github.com/RoxyBasicNeedBot/Krypton-Player"
            WEBSITE -> "https://roxybasicneedbot.github.io/Krypton-Player/"
            TELEGRAM -> "https://t.me/KryptonPlayer"
            TMDB_SEARCH -> "https://www.themoviedb.org/search?query=$query"
            IMDB_SEARCH -> "https://www.imdb.com/find/?q=$query"
        }
    }

    companion object {
        fun fromName(value: String?): PresenceButtonTarget =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: GITHUB
    }
}

data class PresenceButtonConfig(
    val text: String = "",
    val target: PresenceButtonTarget = PresenceButtonTarget.GITHUB,
)

enum class PresenceConnection(val label: String) {
    OFF("Off"),
    IDLE("Connected • Waiting for playback"),
    CONNECTING("Connecting to Discord Gateway…"),
    LIVE("Live on Discord"),
    RETRYING("Reconnecting to Discord…"),
}

/**
 * Zero-secret diagnostic snapshot surfaced in the Discord screen so users can verify
 * Client ID wiring, OAuth scope grants, Gateway READY/close state, assets, and playback detection.
 */
data class PresenceDiagnostics(
    val clientIdConfigured: Boolean = false,
    val clientIdMasked: String = "Not set",
    val authMode: DiscordAuthMode? = null,
    val grantedScopes: String? = null,
    val hasSocialPresenceScope: Boolean = false,
    val gatewayState: String = "Disconnected",
    val lastSentAtMs: Long? = null,
    val lastSendAccepted: Boolean? = null,
    val lastAssetStatus: String = "Idle",
    val thumbnailStatus: String = "n/a",
    val playbackSeen: String = "None",
    val lastError: String? = null,
) {
    val hasMissingSocialScopeWarning: Boolean
        get() = authMode == DiscordAuthMode.OAUTH_BEARER &&
            !grantedScopes.isNullOrBlank() &&
            !hasSocialPresenceScope

    fun toShareableReport(): String = buildString {
        appendLine("Krypton Player — Discord RPC Diagnostics")
        appendLine("Client ID: ${if (clientIdConfigured) "Configured ($clientIdMasked)" else "Not configured"}")
        appendLine("Auth Mode: ${authMode?.wireName ?: "signed_out"}")
        val scopeSummary = when {
            authMode == null -> "none"
            grantedScopes.isNullOrBlank() -> "unknown (pasted token)"
            hasSocialPresenceScope -> "ok ($grantedScopes)"
            else -> "MISSING sdk.social_layer_presence ($grantedScopes)"
        }
        appendLine("Scopes: $scopeSummary")
        appendLine("Gateway: $gatewayState")
        val sendSummary = when (lastSendAccepted) {
            true -> "accepted"
            false -> "rejected"
            null -> "never"
        }
        appendLine("Last Send: $sendSummary")
        appendLine("Assets: $lastAssetStatus")
        appendLine("Thumbnail: $thumbnailStatus")
        appendLine("Playback: $playbackSeen")
        if (!lastError.isNullOrBlank()) {
            appendLine("Last Error: ${sanitizeText(lastError)}")
        }
    }.trim()

    companion object {
        private val BearerRegex = Regex("(?i)\\bBearer\\s+\\S+")
        private val TokenLikeRegex = Regex("[A-Za-z0-9._\\-]{28,}")
        private val QueryRegex = Regex("\\?\\S+")
        private val WhitespaceRegex = Regex("\\s+")

        fun maskClientId(clientId: String): String {
            val cleaned = clientId.trim().filter(Char::isDigit)
            return when {
                cleaned.isEmpty() -> "Not set"
                cleaned.length <= 4 -> "…$cleaned"
                else -> "…${cleaned.takeLast(4)}"
            }
        }

        fun sanitizeText(raw: String, maxLen: Int = 120): String {
            val scrubbed = raw
                .replace(BearerRegex, "Bearer [redacted]")
                .replace(QueryRegex, "")
                .replace(TokenLikeRegex, "[redacted]")
                .replace(WhitespaceRegex, " ")
                .trim()
            return if (scrubbed.length > maxLen) scrubbed.take(maxLen - 1).trimEnd() + "…" else scrubbed
        }
    }
}

sealed interface DiscordLoginState {
    data object Idle : DiscordLoginState
    data object InBrowser : DiscordLoginState
    data object Finishing : DiscordLoginState
    data class Failed(val message: String) : DiscordLoginState
}

enum class DiscordAuthMode(val wireName: String) {
    OAUTH_BEARER("oauth_bearer"),
    DIRECT_TOKEN("direct_token"),
    ;

    companion object {
        fun fromWire(value: String?): DiscordAuthMode =
            entries.firstOrNull { it.wireName == value } ?: OAUTH_BEARER
    }
}

data class DiscordProfile(
    val id: String,
    val username: String,
    val displayName: String,
    val avatarUrl: String? = null,
    val bannerUrl: String? = null,
    val bannerColor: Int? = null,
    val pronouns: String? = null,
    val bio: String? = null,
) {
    fun toJsonString(): String = JsonObject().apply {
        addProperty("id", id)
        addProperty("username", username)
        addProperty("displayName", displayName)
        avatarUrl?.let { addProperty("avatarUrl", it) }
        bannerUrl?.let { addProperty("bannerUrl", it) }
        bannerColor?.let { addProperty("bannerColor", it) }
        pronouns?.let { addProperty("pronouns", it) }
        bio?.let { addProperty("bio", it) }
    }.toString()

    companion object {
        const val CDN_BASE = "https://cdn.discordapp.com"

        fun fromJsonString(raw: String?): DiscordProfile? {
            if (raw.isNullOrBlank()) return null
            return runCatching {
                val obj = JsonParser.parseString(raw).asJsonObject
                val id = obj.optString("id") ?: return null
                val username = obj.optString("username") ?: id
                DiscordProfile(
                    id = id,
                    username = username,
                    displayName = obj.optString("displayName") ?: username,
                    avatarUrl = obj.optString("avatarUrl"),
                    bannerUrl = obj.optString("bannerUrl"),
                    bannerColor = obj.optInt("bannerColor"),
                    pronouns = obj.optString("pronouns"),
                    bio = obj.optString("bio"),
                )
            }.getOrNull()
        }

        fun fromApiResponses(meBody: String, profileBody: String? = null): DiscordProfile {
            val user = JsonParser.parseString(meBody).asJsonObject
            val id = user.optString("id") ?: error("Discord response missing user id")
            val username = user.optString("username") ?: id
            val extra = profileBody?.let {
                runCatching { JsonParser.parseString(it).asJsonObject }.getOrNull()
            }
            val extraUser = extra?.optObject("user")
            val userProfile = extra?.optObject("user_profile")

            val avatarHash = user.optString("avatar")
            val avatarUrl = when {
                !avatarHash.isNullOrBlank() -> {
                    val ext = if (avatarHash.startsWith("a_")) "gif" else "png"
                    "$CDN_BASE/avatars/$id/$avatarHash.$ext?size=256"
                }
                else -> {
                    val disc = user.optString("discriminator")
                    val index = if (!disc.isNullOrBlank() && disc != "0") {
                        (disc.toLongOrNull() ?: 0L) % 5L
                    } else {
                        ((id.toLongOrNull() ?: 0L) ushr 22) % 6L
                    }
                    "$CDN_BASE/embed/avatars/$index.png"
                }
            }

            val bannerHash = extraUser?.optString("banner") ?: user.optString("banner")
            val bannerUrl = bannerHash?.takeIf { it.isNotBlank() }?.let { hash ->
                val ext = if (hash.startsWith("a_")) "gif" else "png"
                "$CDN_BASE/banners/$id/$hash.$ext?size=600"
            }

            return DiscordProfile(
                id = id,
                username = username,
                displayName = user.optString("global_name") ?: username,
                avatarUrl = avatarUrl,
                bannerUrl = bannerUrl,
                bannerColor = extraUser?.optInt("accent_color") ?: user.optInt("accent_color"),
                pronouns = userProfile?.optString("pronouns"),
                bio = userProfile?.optString("bio") ?: user.optString("bio"),
            )
        }
    }
}

data class PresenceSettings(
    val enabled: Boolean = false,
    val clearOnPause: Boolean = true,
    val refreshSeconds: Int = 5,
    val kind: PresenceKind = PresenceKind.WATCHING,
    val activityName: String = "{app}",
    val details: String = "{title}",
    val state: String = "{quality} • {source}",
    val largeImage: PresenceImage = PresenceImage.ARTWORK,
    val largeText: String = "{resolution} {hdr}",
    val largeCustomImage: String = "",
    val smallImage: PresenceImage = PresenceImage.PLAYBACK_STATUS,
    val smallText: String = "{status}",
    val smallCustomImage: String = "",
    val button1: PresenceButtonConfig = PresenceButtonConfig("Get Krypton Player", PresenceButtonTarget.GITHUB),
    val button2: PresenceButtonConfig = PresenceButtonConfig("Join @KryptonPlayer", PresenceButtonTarget.TELEGRAM),
    val customClientId: String = "",
) {
    fun toJsonString(): String = JsonObject().apply {
        addProperty("enabled", enabled)
        addProperty("clearOnPause", clearOnPause)
        addProperty("refreshSeconds", refreshSeconds.coerceIn(3, 60))
        addProperty("kind", kind.wireName)
        addProperty("activityName", activityName)
        addProperty("details", details)
        addProperty("state", state)
        addProperty("largeImage", largeImage.name)
        addProperty("largeText", largeText)
        addProperty("largeCustomImage", largeCustomImage)
        addProperty("smallImage", smallImage.name)
        addProperty("smallText", smallText)
        addProperty("smallCustomImage", smallCustomImage)
        addProperty("button1Text", button1.text)
        addProperty("button1Target", button1.target.name)
        addProperty("button2Text", button2.text)
        addProperty("button2Target", button2.target.name)
        addProperty("customClientId", customClientId)
    }.toString()

    companion object {
        fun fromJsonString(raw: String?): PresenceSettings {
            if (raw.isNullOrBlank()) return PresenceSettings()
            return runCatching {
                val o = JsonParser.parseString(raw).asJsonObject
                val defaults = PresenceSettings()
                PresenceSettings(
                    enabled = o.optBoolean("enabled") ?: defaults.enabled,
                    clearOnPause = o.optBoolean("clearOnPause") ?: defaults.clearOnPause,
                    refreshSeconds = (o.optInt("refreshSeconds") ?: defaults.refreshSeconds).coerceIn(3, 60),
                    kind = PresenceKind.fromWire(o.optString("kind")),
                    activityName = o.optString("activityName") ?: defaults.activityName,
                    details = o.optString("details") ?: defaults.details,
                    state = o.optString("state") ?: defaults.state,
                    largeImage = PresenceImage.fromName(o.optString("largeImage")) ?: defaults.largeImage,
                    largeText = o.optString("largeText") ?: defaults.largeText,
                    largeCustomImage = o.optString("largeCustomImage").orEmpty(),
                    smallImage = PresenceImage.fromName(o.optString("smallImage")) ?: defaults.smallImage,
                    smallText = o.optString("smallText") ?: defaults.smallText,
                    smallCustomImage = o.optString("smallCustomImage").orEmpty(),
                    button1 = PresenceButtonConfig(
                        text = o.optString("button1Text") ?: defaults.button1.text,
                        target = PresenceButtonTarget.fromName(o.optString("button1Target")),
                    ),
                    button2 = PresenceButtonConfig(
                        text = o.optString("button2Text") ?: defaults.button2.text,
                        target = PresenceButtonTarget.fromName(o.optString("button2Target")),
                    ),
                    customClientId = o.optString("customClientId").orEmpty(),
                )
            }.getOrElse { PresenceSettings() }
        }
    }
}

/** Snapshot of active video playback normalized for Discord Rich Presence & live preview. */
data class NowPlayingVideo(
    val mediaId: String,
    val title: String,
    val subtitle: String? = null,
    val artworkUrl: String? = null,
    val videoUri: String? = null,
    val localArtworkSource: String? = null,
    val durationMs: Long = 0L,
    val positionMs: Long = 0L,
    val isPlaying: Boolean = false,
    val speed: Float = 1.0f,
    val resolutionBadge: String = "",
    val codecBadge: String = "",
    val hdrBadge: String = "",
    val qualitySummary: String = "4K HDR Cinema",
    val sourceLabel: String = "Local Cinema",
    val readAtMs: Long = System.currentTimeMillis(),
) {
    fun positionAt(nowMs: Long): Long {
        if (!isPlaying) return positionMs.coerceAtLeast(0L)
        val elapsed = ((nowMs - readAtMs).coerceAtLeast(0L) * speed.coerceAtLeast(0.1f)).toLong()
        val raw = positionMs.coerceAtLeast(0L) + elapsed
        return if (durationMs > 0L) raw.coerceAtMost(durationMs) else raw
    }

    /**
     * Returns true when [other] represents the same logical playback state with only routine
     * timer/cache tick drift (preventing `collectLatest` from cancelling live gateway handshakes).
     */
    fun isSamePresenceMoment(other: NowPlayingVideo?): Boolean {
        if (other == null) return false
        if (mediaId != other.mediaId ||
            title != other.title ||
            subtitle != other.subtitle ||
            artworkUrl != other.artworkUrl ||
            videoUri != other.videoUri ||
            localArtworkSource != other.localArtworkSource ||
            isPlaying != other.isPlaying ||
            resolutionBadge != other.resolutionBadge ||
            codecBadge != other.codecBadge ||
            hdrBadge != other.hdrBadge ||
            sourceLabel != other.sourceLabel
        ) {
            return false
        }
        if (kotlin.math.abs(durationMs - other.durationMs) > 1_000L) return false
        if (kotlin.math.abs(speed - other.speed) > 0.05f) return false
        val expectedPos = if (isPlaying) positionAt(other.readAtMs) else positionMs.coerceAtLeast(0L)
        return kotlin.math.abs(other.positionMs.coerceAtLeast(0L) - expectedPos) <= POSITION_DRIFT_SLACK_MS
    }

    companion object {
        private const val POSITION_DRIFT_SLACK_MS = 2_500L
        val SamplePreview = NowPlayingVideo(
            mediaId = "sample-krypton-cinema",
            title = "Interstellar (2014) 2160p",
            subtitle = "Christopher Nolan • IMAX Edition",
            artworkUrl = null,
            durationMs = 10_140_000L,
            positionMs = 2_480_000L,
            isPlaying = true,
            speed = 1.0f,
            resolutionBadge = "4K UHD",
            codecBadge = "HEVC 10-bit",
            hdrBadge = "HDR10",
            qualitySummary = "4K UHD · HEVC · HDR10",
            sourceLabel = "libmpv Engine",
        )

        fun fromSnapshot(snapshot: PlaybackStateSnapshot): NowPlayingVideo? {
            if (snapshot.isIdle || snapshot.isEnded) return null
            val item = snapshot.currentItem ?: return null
            val uriStr = item.uri.toString()
            val rawTitle = item.title.takeIf { it.isNotBlank() }
                ?: item.uri.lastPathSegment
                ?: "Krypton Video"
            val cleanTitle = cleanVideoTitle(rawTitle)

            val resBadge = when {
                snapshot.videoHeight >= 2100 || snapshot.videoWidth >= 3800 -> "4K UHD"
                snapshot.videoHeight >= 1400 || snapshot.videoWidth >= 2500 -> "1440p QHD"
                snapshot.videoHeight >= 1000 || snapshot.videoWidth >= 1900 -> "1080p FHD"
                snapshot.videoHeight >= 700 || snapshot.videoWidth >= 1200 -> "720p HD"
                snapshot.videoHeight > 0 -> "${snapshot.videoHeight}p"
                else -> ""
            }
            val codecBadge = formatCodecName(snapshot.videoCodec)
            val hdrBadge = when {
                !snapshot.hdrMode.equals("OFF", ignoreCase = true) && snapshot.hdrMode.isNotBlank() -> snapshot.hdrMode.uppercase()
                snapshot.colorTransfer?.contains("pq", ignoreCase = true) == true -> "HDR10"
                snapshot.colorTransfer?.contains("hlg", ignoreCase = true) == true -> "HLG"
                else -> ""
            }
            val sourceLabel = when {
                uriStr.startsWith("tdlib://", ignoreCase = true) ||
                    uriStr.contains("offline_media", ignoreCase = true) ||
                    (uriStr.contains("127.0.0.1") && uriStr.contains("telegram", ignoreCase = true)) -> "Telegram Cloud"
                uriStr.startsWith("http://", ignoreCase = true) || uriStr.startsWith("https://", ignoreCase = true) -> "Network Stream"
                uriStr.startsWith("smb://", ignoreCase = true) || uriStr.startsWith("webdav", ignoreCase = true) -> "LAN Cinema"
                else -> "Local Cinema"
            }

            val qualityParts = listOf(resBadge, codecBadge, hdrBadge).filter { it.isNotBlank() }
            val qualitySummary = if (qualityParts.isNotEmpty()) qualityParts.joinToString(" · ") else "libmpv Engine"
            val rawArt = item.artworkUri?.toString()?.takeIf { it.isNotBlank() }
            val isPublicWebArt = rawArt != null && isPublicHttpUrl(rawArt)
            val publicArtUrl = if (isPublicWebArt) rawArt else null
            val localArtSource = if (rawArt != null && !isPublicWebArt) rawArt else null

            return NowPlayingVideo(
                mediaId = item.mediaId.ifBlank { uriStr },
                title = cleanTitle,
                subtitle = item.artist?.takeIf { it.isNotBlank() },
                artworkUrl = publicArtUrl,
                videoUri = uriStr,
                localArtworkSource = localArtSource,
                durationMs = snapshot.durationMs.coerceAtLeast(item.durationMs),
                positionMs = snapshot.currentPositionMs.coerceAtLeast(0L),
                isPlaying = snapshot.isPlaying,
                speed = snapshot.playbackSpeed,
                resolutionBadge = resBadge,
                codecBadge = codecBadge,
                hdrBadge = hdrBadge,
                qualitySummary = qualitySummary,
                sourceLabel = sourceLabel,
                readAtMs = System.currentTimeMillis(),
            )
        }

        fun isPublicHttpUrl(raw: String): Boolean {
            val lower = raw.trim().lowercase()
            if (!lower.startsWith("https://") && !lower.startsWith("http://")) return false
            val host = lower.substringAfter("://").substringBefore('/').substringBefore('?').substringBefore(':')
            return host.isNotBlank() &&
                host != "localhost" &&
                !host.startsWith("127.") &&
                !host.startsWith("10.") &&
                !host.startsWith("192.168.") &&
                !host.startsWith("169.254.") &&
                host != "::1"
        }

        private fun cleanVideoTitle(raw: String): String {
            val noExt = raw.substringBeforeLast('.', raw)
                .ifBlank { raw }
                .replace('_', ' ')
                .trim()
            return if (noExt.contains('.') && !noExt.contains(' ')) {
                noExt.replace('.', ' ').replace(Regex("\\s+"), " ").trim()
            } else {
                noExt
            }
        }

        private fun formatCodecName(codec: String?): String = when (codec?.lowercase()?.trim()) {
            null, "" -> ""
            "hevc", "h265" -> "HEVC"
            "h264", "avc" -> "H.264"
            "av1", "libdav1d" -> "AV1"
            "vp9" -> "VP9"
            else -> codec.uppercase().take(8)
        }
    }
}

internal fun JsonObject.optString(key: String): String? {
    val el = get(key) ?: return null
    if (el.isJsonNull) return null
    return runCatching { el.asString }.getOrNull()
}

internal fun JsonObject.optInt(key: String): Int? {
    val el = get(key) ?: return null
    if (el.isJsonNull) return null
    return runCatching { el.asInt }.getOrNull()
}

internal fun JsonObject.optBoolean(key: String): Boolean? {
    val el = get(key) ?: return null
    if (el.isJsonNull) return null
    return runCatching { el.asBoolean }.getOrNull()
}

internal fun JsonObject.optObject(key: String): JsonObject? {
    val el = get(key) ?: return null
    if (!el.isJsonObject) return null
    return el.asJsonObject
}

internal fun JsonArray.optObjectAt(index: Int): JsonObject? {
    if (index !in 0 until size()) return null
    val el = get(index)
    return if (el.isJsonObject) el.asJsonObject else null
}
