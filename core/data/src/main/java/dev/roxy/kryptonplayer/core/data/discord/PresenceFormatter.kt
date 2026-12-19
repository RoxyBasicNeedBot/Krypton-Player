package dev.roxy.kryptonplayer.core.data.discord

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import kotlin.math.abs

/** Substitutes Krypton playback placeholders and enforces Discord's string boundaries. */
object PresenceFormatter {
    const val APP_NAME = "Krypton Player"

    /** Default public image assets verified present on GitHub main branch for Discord proxying. */
    const val LOGO_URL =
        "https://raw.githubusercontent.com/RoxyBasicNeedBot/Krypton-Player/main/assets/logo.png"
    const val STATUS_PLAY_URL =
        "https://raw.githubusercontent.com/RoxyBasicNeedBot/Krypton-Player/main/assets/icons/play-logo-badge.png"

    val Placeholders: List<Pair<String, String>> = listOf(
        "{title}" to "Video / Movie title",
        "{artist}" to "Subtitle, director or channel",
        "{quality}" to "Combined summary (e.g. 4K UHD · HEVC · HDR10)",
        "{resolution}" to "Video resolution badge",
        "{codec}" to "Video codec (HEVC, AV1, H.264)",
        "{hdr}" to "Dynamic range badge (HDR10, HLG)",
        "{source}" to "Playback source (Local, Telegram Cloud, Stream)",
        "{status}" to "Watching or Paused",
        "{app}" to APP_NAME,
    )

    fun fill(template: String, video: NowPlayingVideo): String = template
        .replace("{title}", video.title)
        .replace("{artist}", video.subtitle.orEmpty())
        .replace("{quality}", video.qualitySummary)
        .replace("{resolution}", video.resolutionBadge)
        .replace("{codec}", video.codecBadge)
        .replace("{hdr}", video.hdrBadge)
        .replace("{source}", video.sourceLabel)
        .replace("{status}", if (video.isPlaying) "Watching" else "Paused")
        .replace("{app}", APP_NAME)

    /**
     * Produces a Discord-valid line: blank becomes null, single characters get padded with a
     * Braille blank (`⠀`) since Discord rejects 1-char fields, and long lines truncate with `…`.
     */
    fun line(template: String, video: NowPlayingVideo, maxLength: Int = 128): String? {
        val text = fill(template, video)
            .trim()
            .replace(Whitespace, " ")
            .replace(TrailingSeparator, "")
            .replace(LeadingSeparator, "")
            .trim()
        return when {
            text.isEmpty() -> null
            text.length == 1 -> text + BRAILLE_BLANK
            text.length > maxLength -> text.take(maxLength - 1).trimEnd() + "…"
            else -> text
        }
    }

    private val Whitespace = Regex("\\s+")
    private val TrailingSeparator = Regex("\\s*[·•\\-|]+\\s*$")
    private val LeadingSeparator = Regex("^\\s*[·•\\-|]+\\s*")
    private const val BRAILLE_BLANK = "\u2800"
}

/** Resolved Rich Presence activity rendered in both the live UI preview and Discord Gateway frames. */
data class PresenceActivityPayload(
    val kind: PresenceKind,
    val name: String,
    val details: String?,
    val state: String?,
    val largeImageUrl: String?,
    val largeText: String?,
    val smallImageUrl: String?,
    val smallText: String?,
    val startMs: Long?,
    val endMs: Long?,
    val buttons: List<ButtonLink>,
) {
    data class ButtonLink(val label: String, val url: String)

    fun looksLike(other: PresenceActivityPayload?): Boolean {
        if (other == null) return false
        fun near(a: Long?, b: Long?): Boolean =
            (a == null && b == null) || (a != null && b != null && abs(a - b) < TIME_SLACK_MS)

        return copy(startMs = null, endMs = null) == other.copy(startMs = null, endMs = null) &&
            near(startMs, other.startMs) &&
            near(endMs, other.endMs)
    }

    fun toGatewayJson(
        applicationId: String?,
        largeAsset: String?,
        smallAsset: String?,
    ): JsonObject = JsonObject().apply {
        addProperty("name", name)
        addProperty("type", kind.discordType)
        if (!applicationId.isNullOrBlank()) {
            addProperty("application_id", applicationId)
        }
        details?.let { addProperty("details", it) }
        state?.let { addProperty("state", it) }
        if (startMs != null) {
            val timestamps = JsonObject().apply {
                addProperty("start", startMs)
                endMs?.let { addProperty("end", it) }
            }
            add("timestamps", timestamps)
        }
        if (largeAsset != null) {
            val assets = JsonObject().apply {
                addProperty("large_image", largeAsset)
                largeText?.let { addProperty("large_text", it) }
                if (smallAsset != null) {
                    addProperty("small_image", smallAsset)
                    smallText?.let { addProperty("small_text", it) }
                }
            }
            add("assets", assets)
        }
        if (buttons.isNotEmpty() && !applicationId.isNullOrBlank()) {
            val labels = JsonArray().apply { buttons.forEach { add(it.label) } }
            val urls = JsonArray().apply { buttons.forEach { add(it.url) } }
            add("buttons", labels)
            add("metadata", JsonObject().apply { add("button_urls", urls) })
        }
    }

    companion object {
        private const val TIME_SLACK_MS = 2_500L

        fun build(
            video: NowPlayingVideo,
            settings: PresenceSettings,
            nowMs: Long = System.currentTimeMillis(),
            hostedLargeOverride: String? = null,
            hostedSmallOverride: String? = null,
        ): PresenceActivityPayload {
            val (start, end) = calculateTimestamps(video, settings.kind, nowMs)
            val resolvedLarge = resolvePictureUrl(
                choice = settings.largeImage,
                customUrl = settings.largeCustomImage,
                video = video,
                hostedOverride = hostedLargeOverride,
                defaultFallback = PresenceFormatter.LOGO_URL,
            )
            val resolvedSmall = resolvePictureUrl(
                choice = settings.smallImage,
                customUrl = settings.smallCustomImage,
                video = video,
                hostedOverride = hostedSmallOverride,
                defaultFallback = null,
            )
            val buttons = listOf(settings.button1, settings.button2).mapNotNull { config ->
                PresenceFormatter.line(config.text, video, maxLength = 32)?.let { label ->
                    ButtonLink(label = label, url = config.target.urlFor(video))
                }
            }
            return PresenceActivityPayload(
                kind = settings.kind,
                name = PresenceFormatter.line(settings.activityName, video) ?: PresenceFormatter.APP_NAME,
                details = PresenceFormatter.line(settings.details, video),
                state = PresenceFormatter.line(settings.state, video),
                largeImageUrl = resolvedLarge,
                largeText = PresenceFormatter.line(settings.largeText, video),
                smallImageUrl = resolvedSmall,
                smallText = PresenceFormatter.line(settings.smallText, video),
                startMs = start,
                endMs = end,
                buttons = buttons,
            )
        }

        private fun resolvePictureUrl(
            choice: PresenceImage,
            customUrl: String,
            video: NowPlayingVideo,
            hostedOverride: String?,
            defaultFallback: String?,
        ): String? = when (choice) {
            PresenceImage.OFF -> null
            PresenceImage.ARTWORK -> hostedOverride?.takeIf(NowPlayingVideo::isPublicHttpUrl)
                ?: video.artworkUrl?.takeIf(NowPlayingVideo::isPublicHttpUrl)
                ?: defaultFallback
                ?: PresenceFormatter.LOGO_URL
            PresenceImage.APP_LOGO -> PresenceFormatter.LOGO_URL
            PresenceImage.PLAYBACK_STATUS -> PresenceFormatter.STATUS_PLAY_URL
            PresenceImage.CUSTOM -> hostedOverride?.takeIf(NowPlayingVideo::isPublicHttpUrl)
                ?: customUrl.trim().takeIf(NowPlayingVideo::isPublicHttpUrl)
                ?: defaultFallback
        }

        private fun calculateTimestamps(
            video: NowPlayingVideo,
            kind: PresenceKind,
            nowMs: Long,
        ): Pair<Long?, Long?> {
            if (!video.isPlaying || video.durationMs <= 0L) return null to null
            val speed = video.speed.coerceAtLeast(0.1f)
            val start = nowMs - (video.positionAt(nowMs) / speed).toLong()
            val end = start + (video.durationMs / speed).toLong()
            return start to end.takeIf { kind != PresenceKind.PLAYING }
        }
    }
}
