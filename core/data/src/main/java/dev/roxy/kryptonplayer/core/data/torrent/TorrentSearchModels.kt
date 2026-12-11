package dev.roxy.kryptonplayer.core.data.torrent

import androidx.annotation.Keep

enum class TorrentSearchCategory(
    val apiValue: String,
    val label: String,
) {
    ALL("all", "All"),
    MOVIES("movies", "Movies"),
    TV("tv", "TV Shows"),
    ANIME("anime", "Anime"),
    XXX("xxx", "18+ / Adult"),
    PACKS("packs", "Packs & ZIP"),
}

enum class TorrentSearchSort(
    val apiValue: String,
    val label: String,
) {
    PEERS("peers", "Top Peers"),
    SEEDERS("seeders", "Most Seeded"),
    LATEST("latest", "Latest"),
    SIZE("size", "Largest"),
}

@Keep
data class TorrentSearchResultUi(
    val infoHash: String,
    val title: String,
    val magnetUri: String,
    val torrentUrl: String?,
    val sizeBytes: Long,
    val formattedSize: String,
    val seeders: Int,
    val leechers: Int,
    val peers: Int,
    val healthScore: Int,
    val category: String,
    val isAdult: Boolean,
    val sources: List<String>,
    val publishedUnix: Long,
    val ageLabel: String,
    val posterUrl: String?,
    val quality: String?,
    val safetyVerified: Boolean,
)

sealed class TorrentSearchUiState {
    object Idle : TorrentSearchUiState()

    data class Loading(
        val query: String,
        val category: TorrentSearchCategory,
    ) : TorrentSearchUiState()

    data class Success(
        val query: String,
        val results: List<TorrentSearchResultUi>,
        val blockedUnsafeCount: Int = 0,
        val providersSucceeded: List<String> = emptyList(),
        val fromCache: Boolean = false,
    ) : TorrentSearchUiState()

    data class Error(
        val message: String,
    ) : TorrentSearchUiState()
}

data class SandboxPrivacyUiState(
    val sandboxEnabled: Boolean = true,
    val strictAnonymousMode: Boolean = false,
    val includeAdultInSearch: Boolean = false,
    val lastBlockedFilesCount: Int = 0,
    val lastBlockedSummary: String = "",
    val sandboxCacheBytes: Long = 0L,
    val isolatedProcessVerified: Boolean = true,
)
