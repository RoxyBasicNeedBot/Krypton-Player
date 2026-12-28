package dev.roxy.kryptonplayer.core.model

import java.io.Serializable
import java.util.Date

data class Video(
    val id: Long,
    val path: String,
    val parentPath: String = "",
    val duration: Long,
    val uriString: String,
    val nameWithExtension: String,
    val width: Int,
    val height: Int,
    val size: Long,
    val playbackPosition: Long = 200,
    val dateModified: Long = 0,
    val formattedDuration: String = "",
    val formattedFileSize: String = "",
    val format: String? = null,
    val lastPlayedAt: Date? = null,
    val videoStream: VideoStreamInfo? = null,
    val audioStreams: List<AudioStreamInfo> = emptyList(),
    val subtitleStreams: List<SubtitleStreamInfo> = emptyList(),
    val artworkUri: String? = null,
    val externalId: String? = null,
    val isImage: Boolean = false,
) : Serializable {

    val displayName: String = nameWithExtension.substringBeforeLast(".")
    val playedPercentage: Float = when {
        playbackPosition >= 0 && duration > 0L -> (playbackPosition.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
        playbackPosition >= 0 -> 0f
        else -> 1f
    }

    companion object {
        val sample = Video(
            id = 8,
            path = "/storage/emulated/0/Download/Avengers Endgame (2019) BluRay x264.mp4",
            parentPath = "/storage/emulated/0/Download",
            uriString = "",
            nameWithExtension = "Avengers Endgame (2019) BluRay x264.mp4",
            duration = 1000,
            width = 1920,
            height = 1080,
            size = 1000,
            formattedDuration = "29.36",
            formattedFileSize = "320KB",
            playbackPosition = 200,
        )
    }
}

fun List<Video>.recentPlayed(): Video? =
    filter { it.lastPlayedAt != null }.sortedByDescending { it.lastPlayedAt?.time }.firstOrNull()

/**
 * Ranks playable videos against a natural-language voice or Assistant query.
 */
fun List<Video>.rankByVoiceQuery(query: String): List<Video> {
    val normalized = query.trim().lowercase()
    val playable = filter { !it.isImage }
    if (normalized.isBlank()) {
        return playable.sortedWith(
            compareByDescending<Video> { it.lastPlayedAt?.time ?: 0L }
                .thenByDescending { it.dateModified },
        )
    }

    val tokens = normalized.split(Regex("\\s+")).filter { it.isNotBlank() }
    val multiWordRegex = if (tokens.size > 1) {
        Regex(tokens.joinToString(".*") { Regex.escape(it) }, RegexOption.IGNORE_CASE)
    } else {
        null
    }

    return playable.mapNotNull { video ->
        val candidates = listOf(
            video.displayName.lowercase(),
            video.nameWithExtension.lowercase(),
            video.path.lowercase(),
        )
        var bestScore = 0
        for (text in candidates) {
            val score = when {
                text == normalized -> 100
                text.startsWith(normalized) -> 85
                text.contains(normalized) -> 70
                multiWordRegex != null && multiWordRegex.containsMatchIn(text) -> 60
                tokens.size > 1 && tokens.all { text.contains(it) } -> 50
                else -> {
                    val matched = tokens.count { it.length >= 2 && text.contains(it) }
                    if (matched > 0) 20 * matched else 0
                }
            }
            if (score > bestScore) bestScore = score
        }
        if (bestScore > 0) video to bestScore else null
    }.sortedWith(
        compareByDescending<Pair<Video, Int>> { it.second }
            .thenByDescending { it.first.lastPlayedAt?.time ?: 0L }
            .thenByDescending { it.first.dateModified },
    ).map { it.first }
}
