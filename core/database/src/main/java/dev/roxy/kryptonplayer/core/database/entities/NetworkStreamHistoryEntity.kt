package dev.roxy.kryptonplayer.core.database.entities

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "network_stream_history")
data class NetworkStreamHistoryEntity(
    @PrimaryKey val canonicalUrl: String,
    val url: String,
    val title: String,
    val hostLabel: String,
    val thumbnailUrl: String? = null,
    val lastPlayedAtMs: Long = 0L,
    val durationMs: Long = 0L,
    val lastPositionMs: Long = 0L,
    val formatHint: String = "STREAM",
    val isFavorite: Boolean = false,
    val qualityLabel: String? = null,
    val savedHeadersJson: String = "{}",
    val savedSubtitlesJson: String = "[]",
)
