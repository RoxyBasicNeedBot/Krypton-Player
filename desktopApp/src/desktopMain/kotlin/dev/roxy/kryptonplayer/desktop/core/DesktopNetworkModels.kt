package dev.roxy.kryptonplayer.desktop.core

import com.google.gson.annotations.SerializedName
import java.util.Locale

// ── Telegram & Channel DTOs ──────────────────────────────────────────────────

data class CreateShareRequest(
    @SerializedName("file_id") val fileId: String,
    @SerializedName("duration_hours") val durationHours: Int,
)

data class ShareResponse(
    @SerializedName("share_url") val shareUrl: String,
    @SerializedName("expires_at") val expiresAt: String,
)

data class StreamConfigDto(
    @SerializedName("bot_token") val botToken: String? = null,
    @SerializedName("api_id") val apiId: Int? = null,
    @SerializedName("api_hash") val apiHash: String? = null,
)

data class TelegramAuthResponse(
    @SerializedName("success") val success: Boolean,
    @SerializedName("user_id") val user_id: Long,
    @SerializedName("username") val username: String?,
    @SerializedName("first_name") val first_name: String?,
    @SerializedName("profile_photo") val profile_photo: String?,
    @SerializedName("stream_config") val streamConfig: StreamConfigDto? = null,
)

data class TelegramUserProfileResponse(
    @SerializedName("first_name") val firstName: String?,
    @SerializedName("username") val username: String?,
    @SerializedName("profile_photo") val profilePhoto: String?,
)

data class DeviceSignupRequestDto(
    @SerializedName("device_id") val deviceId: String,
    @SerializedName("brand") val brand: String,
    @SerializedName("model") val model: String,
    @SerializedName("android_version") val androidVersion: String,
)

data class DeviceSignupResponse(
    @SerializedName("status") val status: String,
    @SerializedName("approval_token") val approvalToken: String? = null,
    @SerializedName("message") val message: String? = null,
)

data class DeviceStatusResponse(
    @SerializedName("status") val status: String,
    @SerializedName("approval_token") val approvalToken: String? = null,
    @SerializedName("device_id") val deviceId: String? = null,
    @SerializedName("message") val message: String? = null,
)

data class TelegramVideoResponse(
    @SerializedName("videos") val videos: List<TelegramVideoDto>,
)

data class TelegramVideoDto(
    @SerializedName("_id") val id: String? = null,
    @SerializedName("file_id") val fileId: String? = null,
    @SerializedName("chat_id") val chatId: Long? = null,
    @SerializedName("channel_id") val channelId: Long? = null,
    @SerializedName("message_id") val messageId: Long? = null,
    @SerializedName("file_name") val fileName: String? = null,
    @SerializedName("file_size") val fileSize: Long? = null,
    @SerializedName("mime_type") val mimeType: String? = null,
    @SerializedName("user_id") val userId: Long? = null,
    @SerializedName("duration") val duration: Double? = null,
    @SerializedName("thumb_url") val thumbUrl: String? = null,
    @SerializedName("thumb_file_id") val thumbFileId: String? = null,
    @SerializedName("added_at") val addedAt: String? = null,
)

data class AddChannelRequest(
    @SerializedName("username") val username: String,
)

data class ChannelResponse(
    @SerializedName("channel_id") val channel_id: Long,
    @SerializedName("channel_username") val channel_username: String?,
    @SerializedName("channel_title") val channel_title: String?,
    @SerializedName("channel_photo") val channel_photo: String?,
    @SerializedName("member_count") val member_count: Int,
    @SerializedName("video_count") val video_count: Int,
    @SerializedName("post_count") val post_count: Int?,
    @SerializedName("last_scraped_at") val last_scraped_at: String?,
    @SerializedName("added_at") val added_at: String?,
)

data class ChannelsListResponse(
    @SerializedName("channels") val channels: List<ChannelResponse>,
)

data class ChannelPostDto(
    @SerializedName("post_id") val postId: String,
    @SerializedName("channel_id") val channelId: Long,
    @SerializedName("message_id") val messageId: Int,
    @SerializedName("post_type") val postType: String,
    @SerializedName("caption") val caption: String?,
    @SerializedName("date") val date: String?,
    @SerializedName("file_id") val fileId: String?,
    @SerializedName("file_name") val fileName: String?,
    @SerializedName("file_size") val fileSize: Long?,
    @SerializedName("mime_type") val mimeType: String?,
    @SerializedName("duration") val duration: Int?,
    @SerializedName("width") val width: Int?,
    @SerializedName("height") val height: Int?,
    @SerializedName("thumb_file_id") val thumbFileId: String?,
    @SerializedName("media_items") val mediaItems: List<MediaItemDto>?,
    @SerializedName("views") val views: Int?,
    @SerializedName("forwards") val forwards: Int?,
    @SerializedName("reactions") val reactions: Map<String, Int>?,
    @SerializedName("reply_count") val replyCount: Int?,
)

data class MediaItemDto(
    @SerializedName("type") val type: String,
    @SerializedName("message_id") val messageId: Int?,
    @SerializedName("file_id") val fileId: String,
    @SerializedName("file_name") val fileName: String?,
    @SerializedName("file_size") val fileSize: Long?,
    @SerializedName("mime_type") val mimeType: String?,
    @SerializedName("duration") val duration: Int?,
    @SerializedName("width") val width: Int?,
    @SerializedName("height") val height: Int?,
    @SerializedName("thumb_file_id") val thumbFileId: String?,
)

data class ChannelPostsResponse(
    @SerializedName("posts") val posts: List<ChannelPostDto>,
)

data class ChannelStatsResponse(
    @SerializedName("total") val total: Int,
    @SerializedName("video") val video: Int,
    @SerializedName("photo") val photo: Int,
    @SerializedName("album") val album: Int,
    @SerializedName("text") val text: Int,
    @SerializedName("document") val document: Int,
    @SerializedName("audio") val audio: Int,
)

// ── Watch Party Sync DTOs ────────────────────────────────────────────────────

data class CreateSyncRoomRequest(
    @SerializedName("file_id") val fileId: String,
)

data class SyncRoomResponse(
    @SerializedName("room_id") val roomId: String,
    @SerializedName("file_id") val fileId: String,
    @SerializedName("host_username") val hostUsername: String,
    @SerializedName("stream_url") val streamUrl: String? = null,
    @SerializedName("video_name") val videoName: String? = null,
    @SerializedName("member_count") val memberCount: Int = 0,
)

sealed class SyncEvent {
    data class RoomInfo(
        val roomId: String,
        val fileId: String,
        val hostUsername: String,
        val members: List<SyncMember>,
        val memberCount: Int,
    ) : SyncEvent()

    data class Play(val positionMs: Long, val fromUser: String, val serverTime: Long = 0) : SyncEvent()
    data class Pause(val positionMs: Long, val fromUser: String, val serverTime: Long = 0) : SyncEvent()
    data class Seek(val positionMs: Long, val fromUser: String, val serverTime: Long = 0) : SyncEvent()
    data class UserJoined(val username: String, val memberCount: Int) : SyncEvent()
    data class UserLeft(val username: String, val memberCount: Int) : SyncEvent()
    data class Chat(val message: String, val fromUser: String, val timestamp: String) : SyncEvent()
    data class Error(val message: String) : SyncEvent()
    data object RoomClosed : SyncEvent()
    data object Disconnected : SyncEvent()
}

data class SyncMember(
    @SerializedName("user_id") val userId: Int,
    @SerializedName("username") val username: String,
)

data class ChatMessage(
    @SerializedName("type") val type: String = "chat",
    @SerializedName("message") val message: String,
)

// ── TMDB DTOs ────────────────────────────────────────────────────────────────

data class TmdbResponse<T>(
    @SerializedName("page") val page: Int,
    @SerializedName("results") val results: List<T>,
    @SerializedName("total_pages") val total_pages: Int,
    @SerializedName("total_results") val total_results: Int,
)

data class TmdbMovie(
    @SerializedName("id") val id: Int,
    @SerializedName("title") val title: String,
    @SerializedName("poster_path") val poster_path: String?,
    @SerializedName("backdrop_path") val backdrop_path: String?,
    @SerializedName("vote_average") val vote_average: Double,
    @SerializedName("release_date") val release_date: String?,
    @SerializedName("overview") val overview: String?,
)

data class TmdbTvShow(
    @SerializedName("id") val id: Int,
    @SerializedName("name") val name: String,
    @SerializedName("poster_path") val poster_path: String?,
    @SerializedName("backdrop_path") val backdrop_path: String?,
    @SerializedName("vote_average") val vote_average: Double,
    @SerializedName("first_air_date") val first_air_date: String?,
    @SerializedName("overview") val overview: String?,
)

data class TmdbPerson(
    @SerializedName("id") val id: Int,
    @SerializedName("name") val name: String,
    @SerializedName("profile_path") val profile_path: String?,
    @SerializedName("known_for_department") val known_for_department: String?,
)

sealed class TmdbSearchResult {
    data class Movie(
        @SerializedName("id") val id: Int,
        @SerializedName("title") val title: String,
        @SerializedName("poster_path") val poster_path: String?,
        @SerializedName("vote_average") val vote_average: Double,
        @SerializedName("release_date") val release_date: String?,
        @SerializedName("overview") val overview: String?,
    ) : TmdbSearchResult()

    data class TvShow(
        @SerializedName("id") val id: Int,
        @SerializedName("name") val name: String,
        @SerializedName("poster_path") val poster_path: String?,
        @SerializedName("vote_average") val vote_average: Double,
        @SerializedName("first_air_date") val first_air_date: String?,
        @SerializedName("overview") val overview: String?,
    ) : TmdbSearchResult()

    data class Person(
        @SerializedName("id") val id: Int,
        @SerializedName("name") val name: String,
        @SerializedName("profile_path") val profile_path: String?,
        @SerializedName("known_for_department") val known_for_department: String?,
    ) : TmdbSearchResult()
}

data class TmdbImageResponse(
    @SerializedName("backdrops") val backdrops: List<TmdbImage>?,
    @SerializedName("posters") val posters: List<TmdbImage>?,
    @SerializedName("logos") val logos: List<TmdbImage>? = null,
)

data class TmdbImage(
    @SerializedName("file_path") val file_path: String,
    @SerializedName("width") val width: Int,
    @SerializedName("height") val height: Int,
    @SerializedName("aspect_ratio") val aspect_ratio: Double? = null,
    @SerializedName("iso_639_1") val iso_639_1: String? = null,
)

data class TmdbReleaseDatesResponse(
    @SerializedName("results") val results: List<TmdbReleaseDatesResult>?,
)

data class TmdbReleaseDatesResult(
    @SerializedName("iso_3166_1") val iso_3166_1: String,
    @SerializedName("release_dates") val release_dates: List<TmdbReleaseDateItem>?,
)

data class TmdbReleaseDateItem(
    @SerializedName("certification") val certification: String,
    @SerializedName("type") val type: Int?,
)

data class TmdbContentRatingsResponse(
    @SerializedName("results") val results: List<TmdbContentRatingItem>?,
)

data class TmdbContentRatingItem(
    @SerializedName("iso_3166_1") val iso_3166_1: String,
    @SerializedName("rating") val rating: String,
)

data class TmdbExternalIds(
    @SerializedName("imdb_id") val imdb_id: String? = null,
    @SerializedName("tvdb_id") val tvdb_id: Int? = null,
    @SerializedName("id") val id: Int? = null,
)

data class TmdbMovieDetails(
    @SerializedName("id") val id: Int,
    @SerializedName("title") val title: String,
    @SerializedName("overview") val overview: String?,
    @SerializedName("poster_path") val poster_path: String?,
    @SerializedName("backdrop_path") val backdrop_path: String?,
    @SerializedName("vote_average") val vote_average: Double,
    @SerializedName("release_date") val release_date: String?,
    @SerializedName("runtime") val runtime: Int?,
    @SerializedName("genres") val genres: List<TmdbGenre>?,
    @SerializedName("credits") val credits: TmdbCredits?,
    @SerializedName("videos") val videos: TmdbVideoResponse?,
    @SerializedName("images") val images: TmdbImageResponse?,
    @SerializedName("release_dates") val release_dates: TmdbReleaseDatesResponse?,
    @SerializedName("belongs_to_collection") val belongs_to_collection: TmdbCollectionBrief? = null,
    @SerializedName("production_companies") val production_companies: List<TmdbCompany>? = null,
    @SerializedName("similar") val similar: TmdbResponse<TmdbMovie>?,
    @SerializedName("recommendations") val recommendations: TmdbResponse<TmdbMovie>?,
    @SerializedName("watch/providers") val watch_providers: TmdbWatchProvidersResponse? = null,
    @SerializedName("alternative_titles") val alternative_titles: TmdbAlternativeTitlesResponse? = null,
    @SerializedName("imdb_id") val imdb_id: String? = null,
    @SerializedName("external_ids") val external_ids: TmdbExternalIds? = null,
    @SerializedName("tagline") val tagline: String? = null,
    @SerializedName("status") val status: String? = null,
    @SerializedName("original_language") val original_language: String? = null,
    @SerializedName("original_title") val original_title: String? = null,
    @SerializedName("budget") val budget: Long? = null,
    @SerializedName("revenue") val revenue: Long? = null,
    @SerializedName("production_countries") val production_countries: List<TmdbCountry>? = null,
    @SerializedName("reviews") val reviews: TmdbResponse<TmdbReview>? = null,
)

data class TmdbTvShowDetails(
    @SerializedName("id") val id: Int,
    @SerializedName("name") val name: String,
    @SerializedName("overview") val overview: String?,
    @SerializedName("poster_path") val poster_path: String?,
    @SerializedName("backdrop_path") val backdrop_path: String?,
    @SerializedName("vote_average") val vote_average: Double,
    @SerializedName("first_air_date") val first_air_date: String?,
    @SerializedName("episode_run_time") val episode_run_time: List<Int>?,
    @SerializedName("genres") val genres: List<TmdbGenre>?,
    @SerializedName("credits") val credits: TmdbCredits?,
    @SerializedName("videos") val videos: TmdbVideoResponse?,
    @SerializedName("images") val images: TmdbImageResponse?,
    @SerializedName("content_ratings") val content_ratings: TmdbContentRatingsResponse?,
    @SerializedName("production_companies") val production_companies: List<TmdbCompany>? = null,
    @SerializedName("networks") val networks: List<TmdbCompany>? = null,
    @SerializedName("similar") val similar: TmdbResponse<TmdbTvShow>?,
    @SerializedName("recommendations") val recommendations: TmdbResponse<TmdbTvShow>?,
    @SerializedName("seasons") val seasons: List<TmdbTvSeasonBrief>? = null,
    @SerializedName("watch/providers") val watch_providers: TmdbWatchProvidersResponse? = null,
    @SerializedName("alternative_titles") val alternative_titles: TmdbAlternativeTitlesResponse? = null,
    @SerializedName("external_ids") val external_ids: TmdbExternalIds? = null,
    @SerializedName("tagline") val tagline: String? = null,
    @SerializedName("status") val status: String? = null,
    @SerializedName("original_language") val original_language: String? = null,
    @SerializedName("original_name") val original_name: String? = null,
    @SerializedName("production_countries") val production_countries: List<TmdbCountry>? = null,
    @SerializedName("reviews") val reviews: TmdbResponse<TmdbReview>? = null,
)

data class TmdbCollectionBrief(
    @SerializedName("id") val id: Int,
    @SerializedName("name") val name: String,
    @SerializedName("poster_path") val poster_path: String?,
    @SerializedName("backdrop_path") val backdrop_path: String?,
)

data class TmdbCollectionDetails(
    @SerializedName("id") val id: Int,
    @SerializedName("name") val name: String,
    @SerializedName("overview") val overview: String?,
    @SerializedName("poster_path") val poster_path: String?,
    @SerializedName("backdrop_path") val backdrop_path: String?,
    @SerializedName("parts") val parts: List<TmdbMovie>?,
)

data class TmdbCompany(
    @SerializedName("id") val id: Int,
    @SerializedName("name") val name: String,
    @SerializedName("logo_path") val logo_path: String?,
    @SerializedName("origin_country") val origin_country: String?,
)

data class TmdbGenre(
    @SerializedName("id") val id: Int,
    @SerializedName("name") val name: String,
)

data class TmdbCredits(
    @SerializedName("cast") val cast: List<TmdbCastMember>?,
    @SerializedName("crew") val crew: List<TmdbCrewMember>?,
)

data class TmdbCastMember(
    @SerializedName("id") val id: Int,
    @SerializedName("name") val name: String,
    @SerializedName("character") val character: String?,
    @SerializedName("profile_path") val profile_path: String?,
)

data class TmdbCrewMember(
    @SerializedName("id") val id: Int,
    @SerializedName("name") val name: String,
    @SerializedName("job") val job: String?,
    @SerializedName("department") val department: String?,
    @SerializedName("profile_path") val profile_path: String?,
)

data class TmdbVideoResponse(
    @SerializedName("results") val results: List<TmdbVideo>?,
)

data class TmdbVideo(
    @SerializedName("key") val key: String,
    @SerializedName("site") val site: String,
    @SerializedName("type") val type: String,
)

data class TmdbPersonDetails(
    @SerializedName("id") val id: Int,
    @SerializedName("name") val name: String,
    @SerializedName("biography") val biography: String?,
    @SerializedName("profile_path") val profile_path: String?,
    @SerializedName("birthday") val birthday: String?,
    @SerializedName("place_of_birth") val place_of_birth: String?,
    @SerializedName("movie_credits") val movie_credits: TmdbPersonMovieCredits?,
    @SerializedName("tv_credits") val tv_credits: TmdbPersonTvCredits?,
)

data class TmdbPersonMovieCredits(
    @SerializedName("cast") val cast: List<TmdbMovie>?,
)

data class TmdbPersonTvCredits(
    @SerializedName("cast") val cast: List<TmdbTvShow>?,
)

data class TmdbWatchProvidersResponse(
    @SerializedName("results") val results: Map<String, TmdbWatchProviderCountry>?,
)

data class TmdbWatchProviderCountry(
    @SerializedName("link") val link: String?,
    @SerializedName("flatrate") val flatrate: List<TmdbWatchProviderItem>?,
    @SerializedName("rent") val rent: List<TmdbWatchProviderItem>?,
    @SerializedName("buy") val buy: List<TmdbWatchProviderItem>?,
)

data class TmdbWatchProviderItem(
    @SerializedName("logo_path") val logo_path: String,
    @SerializedName("provider_id") val provider_id: Int,
    @SerializedName("provider_name") val provider_name: String,
    @SerializedName("display_priority") val display_priority: Int,
)

data class TmdbAlternativeTitlesResponse(
    @SerializedName("titles") val titles: List<TmdbAlternativeTitleItem>? = null,
    @SerializedName("results") val results: List<TmdbAlternativeTitleItem>? = null,
) {
    val allTitles: List<String>
        get() = (
            gsonSafeList<TmdbAlternativeTitleItem>(titles)
                .ifEmpty { gsonSafeList(results) }
            ).mapNotNull { gsonSafeString(it.title).takeIf(String::isNotBlank) }
}

data class TmdbAlternativeTitleItem(
    @SerializedName("iso_3166_1") val iso_3166_1: String,
    @SerializedName("title") val title: String,
    @SerializedName("type") val type: String?,
)

data class TmdbTvSeasonBrief(
    @SerializedName("id") val id: Int,
    @SerializedName("name") val name: String,
    @SerializedName("season_number") val season_number: Int,
    @SerializedName("episode_count") val episode_count: Int,
    @SerializedName("poster_path") val poster_path: String?,
    @SerializedName("air_date") val air_date: String?,
)

data class TmdbTvSeasonDetails(
    @SerializedName("id") val id: Int,
    @SerializedName("name") val name: String,
    @SerializedName("overview") val overview: String?,
    @SerializedName("season_number") val season_number: Int,
    @SerializedName("poster_path") val poster_path: String?,
    @SerializedName("episodes") val episodes: List<TmdbEpisode>?,
)

data class TmdbEpisode(
    @SerializedName("id") val id: Int,
    @SerializedName("name") val name: String,
    @SerializedName("overview") val overview: String?,
    @SerializedName("episode_number") val episode_number: Int,
    @SerializedName("season_number") val season_number: Int,
    @SerializedName("still_path") val still_path: String?,
    @SerializedName("air_date") val air_date: String?,
    @SerializedName("vote_average") val vote_average: Double,
)

data class TmdbCountry(
    @SerializedName("iso_3166_1") val iso_3166_1: String,
    @SerializedName("name") val name: String,
)

data class TmdbReview(
    @SerializedName("id") val id: String,
    @SerializedName("author") val author: String,
    @SerializedName("author_details") val author_details: TmdbAuthorDetails? = null,
    @SerializedName("content") val content: String,
    @SerializedName("created_at") val created_at: String? = null,
    @SerializedName("url") val url: String? = null,
)

data class TmdbAuthorDetails(
    @SerializedName("name") val name: String? = null,
    @SerializedName("username") val username: String? = null,
    @SerializedName("avatar_path") val avatar_path: String? = null,
    @SerializedName("rating") val rating: Double? = null,
)

// ── Fanart.tv DTOs ───────────────────────────────────────────────────────────

data class FanartImage(
    @SerializedName("id") val id: String,
    @SerializedName("url") val url: String,
    @SerializedName("lang") val lang: String? = null,
    @SerializedName("likes") val likes: String? = null,
)

data class FanartMovieResponse(
    @SerializedName("name") val name: String? = null,
    @SerializedName("tmdb_id") val tmdb_id: String? = null,
    @SerializedName("imdb_id") val imdb_id: String? = null,
    @SerializedName("moviebackground") val moviebackground: List<FanartImage>? = null,
    @SerializedName("movie4kbackground") val movie4kbackground: List<FanartImage>? = null,
)

data class FanartTvResponse(
    @SerializedName("name") val name: String? = null,
    @SerializedName("thetvdb_id") val thetvdb_id: String? = null,
    @SerializedName("showbackground") val showbackground: List<FanartImage>? = null,
    @SerializedName("seasonposter") val seasonposter: List<FanartImage>? = null,
)

// ── IMDb DTOs ────────────────────────────────────────────────────────────────

data class ImdbTitleResponse(
    @SerializedName("titles") val titles: List<ImdbTitle>,
    @SerializedName("totalCount") val totalCount: Int? = null,
    @SerializedName("nextPageToken") val nextPageToken: String? = null,
)

data class ImdbTitle(
    @SerializedName("id") val id: String,
    @SerializedName("type") val type: String?,
    @SerializedName("isAdult") val isAdult: Boolean? = null,
    @SerializedName("primaryTitle") val primaryTitle: String?,
    @SerializedName("originalTitle") val originalTitle: String?,
    @SerializedName("primaryImage") val primaryImage: ImdbImage?,
    @SerializedName("startYear") val startYear: Int?,
    @SerializedName("endYear") val endYear: Int?,
    @SerializedName("runtimeSeconds") val runtimeSeconds: Int?,
    @SerializedName("genres") val genres: List<String>?,
    @SerializedName("rating") val rating: ImdbRating?,
    @SerializedName("metacritic") val metacritic: ImdbMetacritic? = null,
    @SerializedName("plot") val plot: String?,
    @SerializedName("directors") val directors: List<ImdbName>?,
    @SerializedName("writers") val writers: List<ImdbName>? = null,
    @SerializedName("stars") val stars: List<ImdbName>? = null,
    @SerializedName("originCountries") val originCountries: List<ImdbCountry>? = null,
    @SerializedName("spokenLanguages") val spokenLanguages: List<ImdbLanguage>? = null,
)

data class ImdbImage(
    @SerializedName("url") val url: String?,
    @SerializedName("width") val width: Int?,
    @SerializedName("height") val height: Int?,
    @SerializedName("type") val type: String? = null,
)

data class ImdbRating(
    @SerializedName("aggregateRating") val aggregateRating: Double?,
    @SerializedName("voteCount") val voteCount: Int?,
)

data class ImdbMetacritic(
    @SerializedName("url") val url: String?,
    @SerializedName("score") val score: Int?,
    @SerializedName("reviewCount") val reviewCount: Int?,
)

data class ImdbName(
    @SerializedName("id") val id: String,
    @SerializedName("displayName") val displayName: String?,
    @SerializedName("alternativeNames") val alternativeNames: List<String>? = null,
    @SerializedName("primaryImage") val primaryImage: ImdbImage? = null,
    @SerializedName("primaryProfessions") val primaryProfessions: List<String>? = null,
    @SerializedName("biography") val biography: String? = null,
    @SerializedName("heightCm") val heightCm: Int? = null,
    @SerializedName("birthName") val birthName: String? = null,
    @SerializedName("birthDate") val birthDate: ImdbPrecisionDate? = null,
    @SerializedName("birthLocation") val birthLocation: String? = null,
    @SerializedName("deathDate") val deathDate: ImdbPrecisionDate? = null,
    @SerializedName("deathLocation") val deathLocation: String? = null,
    @SerializedName("deathReason") val deathReason: String? = null,
    @SerializedName("meterRanking") val meterRanking: ImdbNameMeterRanking? = null,
)

data class ImdbPrecisionDate(
    @SerializedName("year") val year: Int,
    @SerializedName("month") val month: Int? = null,
    @SerializedName("day") val day: Int? = null,
) {
    fun toReleaseDateString(): String = when {
        month != null && day != null -> String.format(Locale.US, "%04d-%02d-%02d", year, month, day)
        month != null -> String.format(Locale.US, "%04d-%02d-01", year, month)
        else -> String.format(Locale.US, "%04d-01-01", year)
    }
}

data class ImdbNameMeterRanking(
    @SerializedName("currentRank") val currentRank: Int,
    @SerializedName("changeDirection") val changeDirection: String,
    @SerializedName("difference") val difference: Int,
)

data class ImdbCountry(
    @SerializedName("code") val code: String,
    @SerializedName("name") val name: String,
)

data class ImdbLanguage(
    @SerializedName("code") val code: String,
    @SerializedName("name") val name: String,
)

data class ImdbCreditsResponse(
    @SerializedName("credits") val credits: List<ImdbCredit>,
    @SerializedName("totalCount") val totalCount: Int? = null,
    @SerializedName("nextPageToken") val nextPageToken: String? = null,
)

data class ImdbCredit(
    @SerializedName("title") val title: ImdbTitle? = null,
    @SerializedName("name") val name: ImdbName? = null,
    @SerializedName("category") val category: String?,
    @SerializedName("characters") val characters: List<String>? = null,
    @SerializedName("episodeCount") val episodeCount: Int? = null,
)

data class ImdbEpisodesResponse(
    @SerializedName("episodes") val episodes: List<ImdbEpisode>,
    @SerializedName("totalCount") val totalCount: Int? = null,
    @SerializedName("nextPageToken") val nextPageToken: String? = null,
)

data class ImdbEpisode(
    @SerializedName("id") val id: String,
    @SerializedName("title") val title: String?,
    @SerializedName("primaryImage") val primaryImage: ImdbImage?,
    @SerializedName("season") val season: String?,
    @SerializedName("episodeNumber") val episodeNumber: Int?,
    @SerializedName("runtimeSeconds") val runtimeSeconds: Int?,
    @SerializedName("plot") val plot: String?,
    @SerializedName("rating") val rating: ImdbRating?,
    @SerializedName("releaseDate") val releaseDate: ImdbPrecisionDate?,
)

data class ImdbSeasonsResponse(
    @SerializedName("seasons") val seasons: List<ImdbSeason>,
)

data class ImdbSeason(
    @SerializedName("season") val season: String,
    @SerializedName("episodeCount") val episodeCount: Int,
)

data class ImdbParentsGuideResponse(
    @SerializedName("parentsGuide") val parentsGuide: List<ImdbParentsGuideItem>? = null,
)

data class ImdbParentsGuideItem(
    @SerializedName("category") val category: String,
    @SerializedName("severityBreakdowns") val severityBreakdowns: List<ImdbParentsGuideSeverity>? = null,
    @SerializedName("reviews") val reviews: List<ImdbParentsGuideReview>? = null,
)

data class ImdbParentsGuideSeverity(
    @SerializedName("severityLevel") val severityLevel: String,
    @SerializedName("voteCount") val voteCount: Int,
)

data class ImdbParentsGuideReview(
    @SerializedName("text") val text: String,
    @SerializedName("isSpoiler") val isSpoiler: Boolean,
)

data class ImdbBoxOffice(
    @SerializedName("domesticGross") val domesticGross: ImdbMoney? = null,
    @SerializedName("worldwideGross") val worldwideGross: ImdbMoney? = null,
    @SerializedName("openingWeekendGross") val openingWeekendGross: ImdbOpeningWeekendGross? = null,
    @SerializedName("productionBudget") val productionBudget: ImdbMoney? = null,
)

data class ImdbMoney(
    @SerializedName("amount") val amount: String,
    @SerializedName("currency") val currency: String,
)

data class ImdbOpeningWeekendGross(
    @SerializedName("gross") val gross: ImdbMoney,
    @SerializedName("weekendEndDate") val weekendEndDate: ImdbPrecisionDate,
)

data class ImdbCertificatesResponse(
    @SerializedName("certificates") val certificates: List<ImdbCertificate>? = null,
    @SerializedName("totalCount") val totalCount: Int? = null,
)

data class ImdbCertificate(
    @SerializedName("rating") val rating: String,
    @SerializedName("country") val country: ImdbCountry,
    @SerializedName("attributes") val attributes: List<String>? = null,
)

data class ImdbTriviaResponse(
    @SerializedName("trivia") val trivia: List<ImdbTriviaItem>? = null,
)

data class ImdbTriviaItem(
    @SerializedName("id") val id: String,
    @SerializedName("text") val text: String,
    @SerializedName("interestCount") val interestCount: Int? = null,
    @SerializedName("voteCount") val voteCount: Int? = null,
)

data class ImdbRelationshipsResponse(
    @SerializedName("relationships") val relationships: List<ImdbRelationshipItem>? = null,
)

data class ImdbRelationshipItem(
    @SerializedName("name") val name: ImdbName,
    @SerializedName("relationType") val relationType: String,
    @SerializedName("attributes") val attributes: List<String>? = null,
)

data class ImdbFilmographyResponse(
    @SerializedName("credits") val credits: List<ImdbCredit>,
)

data class ImdbAKAsResponse(
    @SerializedName("akas") val akas: List<ImdbAKA>,
)

data class ImdbAKA(
    @SerializedName("text") val text: String,
    @SerializedName("country") val country: ImdbCountry?,
    @SerializedName("language") val language: ImdbLanguage?,
    @SerializedName("attributes") val attributes: List<String>? = null,
)

data class ImdbImagesResponse(
    @SerializedName("images") val images: List<ImdbImage>? = null,
    @SerializedName("totalCount") val totalCount: Int? = null,
    @SerializedName("nextPageToken") val nextPageToken: String? = null,
)

// ── OpenSubtitles DTOs ───────────────────────────────────────────────────────

data class OnlineSubtitleItem(
    val id: String,
    val title: String,
    val language: String,
    val languageCode: String,
    val release: String,
    val downloadCount: Int,
    val rating: Float,
    val downloadUrl: String,
    val source: String,
    val isHearingImpaired: Boolean = false,
    val format: String = "srt",
)

data class OpenSubtitlesSearchResponse(
    @SerializedName("total_pages") val totalPages: Int? = null,
    @SerializedName("total_count") val totalCount: Int? = null,
    @SerializedName("data") val data: List<OpenSubtitleData>? = null,
)

data class OpenSubtitleData(
    @SerializedName("id") val id: String? = null,
    @SerializedName("type") val type: String? = null,
    @SerializedName("attributes") val attributes: OpenSubtitleAttributes? = null,
)

data class OpenSubtitleAttributes(
    @SerializedName("subtitle_id") val subtitleId: String? = null,
    @SerializedName("language") val language: String? = null,
    @SerializedName("download_count") val downloadCount: Int? = null,
    @SerializedName("ratings") val ratings: Float? = null,
    @SerializedName("release") val release: String? = null,
    @SerializedName("feature_details") val featureDetails: OpenSubtitleFeatureDetails? = null,
    @SerializedName("files") val files: List<OpenSubtitleFile>? = null,
    @SerializedName("hearing_impaired") val hearingImpaired: Boolean? = null,
)

data class OpenSubtitleFeatureDetails(
    @SerializedName("title") val title: String? = null,
    @SerializedName("movie_name") val movieName: String? = null,
    @SerializedName("year") val year: Int? = null,
)

data class OpenSubtitleFile(
    @SerializedName("file_id") val fileId: Int? = null,
    @SerializedName("cd_number") val cdNumber: Int? = null,
    @SerializedName("file_name") val fileName: String? = null,
)

data class OpenSubtitlesDownloadRequest(
    @SerializedName("file_id") val fileId: Int,
    @SerializedName("sub_format") val subFormat: String = "srt",
)

data class OpenSubtitlesDownloadResponse(
    @SerializedName("link") val link: String? = null,
    @SerializedName("file_name") val fileName: String? = null,
    @SerializedName("requests") val requests: Int? = null,
    @SerializedName("remaining") val remaining: Int? = null,
    @SerializedName("message") val message: String? = null,
)

// ── GitHub Update & Highlights DTOs ──────────────────────────────────────────

data class GitHubReleaseDto(
    @SerializedName("tag_name") val tagName: String = "",
    @SerializedName("name") val name: String? = null,
    @SerializedName("body") val body: String? = null,
    @SerializedName("published_at") val publishedAt: String? = null,
    @SerializedName("html_url") val htmlUrl: String? = null,
    @SerializedName("draft") val draft: Boolean = false,
    @SerializedName("prerelease") val prerelease: Boolean = false,
    @SerializedName("assets") val assets: List<GitHubAssetDto> = emptyList(),
)

data class GitHubAssetDto(
    @SerializedName("name") val name: String = "",
    @SerializedName("size") val size: Long = 0L,
    @SerializedName("browser_download_url") val browserDownloadUrl: String = "",
    @SerializedName("url") val url: String? = null,
    @SerializedName("digest") val digest: String? = null,
    @SerializedName("content_type") val contentType: String? = null,
)

data class ReleaseHighlightInfo(
    val id: String,
    val eyebrow: String,
    val title: String,
    val description: String,
    val imageUrl: String? = null,
    val paletteIndex: Int = 0,
    val iconKey: String = "sparkle",
)

data class DesktopUpdateCheckResult(
    val currentVersionName: String,
    val currentVersionCode: Int,
    val remoteVersionName: String,
    val remoteVersionCode: Int,
    val tagName: String,
    val releaseDate: String,
    val releaseUrl: String,
    val isUpdateAvailable: Boolean,
    val cleanedChangelog: String,
    val rawMarkdown: String,
    val galleryImageUrls: List<String>,
    val highlights: List<ReleaseHighlightInfo>,
    val windowsDownloadUrl: String?,
    val windowsAssetName: String?,
    val windowsAssetSize: Long,
)

// ── Gson Runtime Null-Safety Sanitizers ──────────────────────────────────────

internal fun gsonSafeString(value: Any?, fallback: String = ""): String =
    (value as? String) ?: fallback

@Suppress("UNCHECKED_CAST")
internal fun <T : Any> gsonSafeList(value: Any?): List<T> {
    val raw = value as? List<*> ?: return emptyList()
    return raw.mapNotNull { it as? T }
}

fun <T : Any> TmdbResponse<T>?.safeResults(transform: (T) -> T = { it }): List<T> {
    if (this == null) return emptyList()
    return gsonSafeList<T>(results).map(transform)
}

fun TmdbSearchResult.sanitized(): TmdbSearchResult = when (this) {
    is TmdbSearchResult.Movie -> copy(title = gsonSafeString(title))
    is TmdbSearchResult.TvShow -> copy(name = gsonSafeString(name))
    is TmdbSearchResult.Person -> copy(name = gsonSafeString(name))
}
