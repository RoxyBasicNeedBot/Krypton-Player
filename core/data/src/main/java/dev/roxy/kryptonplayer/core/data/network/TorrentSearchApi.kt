package dev.roxy.kryptonplayer.core.data.network

import androidx.annotation.Keep
import com.google.gson.annotations.SerializedName
import retrofit2.http.GET
import retrofit2.http.Query

interface TorrentSearchApi {
    @GET("api/torrent/search")
    suspend fun searchTorrents(
        @Query("q") query: String,
        @Query("category") category: String,
        @Query("sort") sort: String,
        @Query("include_xxx") includeXxx: String,
        @Query("limit") limit: Int = 50,
    ): TorrentSearchResponseDto

    @GET("api/edge/zip/inspect")
    suspend fun inspectRemoteZip(
        @Query("url") url: String,
    ): EdgeZipInspectResponseDto
}

@Keep
data class EdgeZipInspectResponseDto(
    @SerializedName("ok") val ok: Boolean = false,
    @SerializedName("title") val title: String? = null,
    @SerializedName("url") val url: String? = null,
    @SerializedName("total_size") val totalSize: Long = 0L,
    @SerializedName("supports_range_stream") val supportsRangeStream: Boolean = false,
    @SerializedName("blocked_unsafe_count") val blockedUnsafeCount: Int = 0,
    @SerializedName("safe_count") val safeCount: Int = 0,
    @SerializedName("entries") val entries: List<EdgeZipEntryDto>? = null,
    @SerializedName("error") val error: String? = null,
)

@Keep
data class EdgeZipEntryDto(
    @SerializedName("index") val index: Int = 0,
    @SerializedName("name") val name: String? = null,
    @SerializedName("relative_path") val relativePath: String? = null,
    @SerializedName("compressed_size") val compressedSize: Long = 0L,
    @SerializedName("size") val size: Long = 0L,
    @SerializedName("method") val method: Int = 0,
    @SerializedName("category") val category: String? = null,
    @SerializedName("mime_type") val mimeType: String? = null,
)

@Keep
data class TorrentSearchResponseDto(
    @SerializedName("ok") val ok: Boolean = false,
    @SerializedName("query") val query: String? = null,
    @SerializedName("category") val category: String? = null,
    @SerializedName("sort") val sort: String? = null,
    @SerializedName("total") val total: Int = 0,
    @SerializedName("blocked_unsafe_count") val blockedUnsafeCount: Int = 0,
    @SerializedName("providers_succeeded") val providersSucceeded: List<String>? = null,
    @SerializedName("results") val results: List<TorrentSearchItemDto>? = null,
    @SerializedName("error") val error: String? = null,
)

@Keep
data class TorrentSearchItemDto(
    @SerializedName("info_hash") val infoHash: String? = null,
    @SerializedName("title") val title: String? = null,
    @SerializedName("magnet_uri") val magnetUri: String? = null,
    @SerializedName("torrent_url") val torrentUrl: String? = null,
    @SerializedName("size_bytes") val sizeBytes: Long = 0L,
    @SerializedName("formatted_size") val formattedSize: String? = null,
    @SerializedName("seeders") val seeders: Int = 0,
    @SerializedName("leechers") val leechers: Int = 0,
    @SerializedName("peers") val peers: Int = 0,
    @SerializedName("health_score") val healthScore: Int = 0,
    @SerializedName("category") val category: String? = null,
    @SerializedName("is_adult") val isAdult: Boolean = false,
    @SerializedName("sources") val sources: List<String>? = null,
    @SerializedName("published_unix") val publishedUnix: Long = 0L,
    @SerializedName("age_label") val ageLabel: String? = null,
    @SerializedName("poster_url") val posterUrl: String? = null,
    @SerializedName("quality") val quality: String? = null,
    @SerializedName("safety_verified") val safetyVerified: Boolean = false,
)
