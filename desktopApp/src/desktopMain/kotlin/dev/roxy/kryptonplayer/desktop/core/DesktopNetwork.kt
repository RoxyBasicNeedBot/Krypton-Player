package dev.roxy.kryptonplayer.desktop.core

import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.JsonDeserializationContext
import com.google.gson.JsonDeserializer
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import dev.roxy.kryptonplayer.desktop.DesktopBuildConfig
import java.io.IOException
import java.lang.reflect.Type
import java.net.URI
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

object DesktopNetworkConfig {

    const val PRIMARY_GATEWAY_URL: String = "https://your-worker.domain.workers.dev/"
    const val BACKUP_RENDER_URL: String = "https://your-backup.onrender.com/"

    val BASE_URL: String
        get() {
            val raw = DesktopBuildConfig.ARCH_API_URL.trim()
            val effective = if (raw.isNotBlank() && !raw.contains("streamlit.app")) {
                raw
            } else {
                PRIMARY_GATEWAY_URL
            }
            return if (effective.endsWith("/")) effective else "$effective/"
        }

    val CLIENT_KEY: String
        get() = DesktopBuildConfig.ARCH_CLIENT_KEY.trim()

    val TMDB_BASE_URL: String
        get() = "${BASE_URL}tmdb/"

    val IMDB_BASE_URL: String
        get() = "${BASE_URL}imdb/"

    val UPDATE_URL: String
        get() = "${BASE_URL}api/app/update"

    fun streamUrl(fileId: String, tokenOrParams: String = ""): String {
        val query = when {
            tokenOrParams.isBlank() -> ""
            tokenOrParams.startsWith("?") -> tokenOrParams
            tokenOrParams.startsWith("&") -> "?${tokenOrParams.removePrefix("&")}"
            tokenOrParams.contains("=") -> "?$tokenOrParams"
            else -> "?token=$tokenOrParams"
        }
        return "${BASE_URL}api/stream/$fileId$query"
    }

    fun downloadUrl(fileId: String): String = "${BASE_URL}api/app/download/$fileId"

    fun thumbnailUrl(fileId: String): String = "${BASE_URL}api/thumbnail/$fileId"

    fun tmdbImageUrl(size: String, path: String?): String {
        if (path.isNullOrBlank()) return ""
        if (path.startsWith("http://") || path.startsWith("https://")) return path
        val cleanPath = if (path.startsWith("/")) path else "/$path"
        return "${BASE_URL}tmdb/image/$size$cleanPath"
    }

    fun imdbImageUrl(path: String?): String {
        if (path.isNullOrBlank()) return ""
        if (path.startsWith("http://") || path.startsWith("https://")) return path
        val cleanPath = if (path.startsWith("/")) path.removePrefix("/") else path
        return "${IMDB_BASE_URL}image/$cleanPath"
    }

    fun syncJoinUrl(roomId: String): String = "${BASE_URL}sync/join/$roomId"

    fun isWorkerHost(host: String?): Boolean {
        if (host.isNullOrBlank()) return false
        val baseHost = runCatching { URI(BASE_URL).host }.getOrNull()
        return baseHost != null && host.equals(baseHost, ignoreCase = true)
    }

    fun isWorkerUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        return url.startsWith(BASE_URL)
    }
}

class TmdbSearchResultDeserializer : JsonDeserializer<TmdbSearchResult> {
    override fun deserialize(
        json: JsonElement,
        typeOfT: Type,
        context: JsonDeserializationContext,
    ): TmdbSearchResult {
        if (!json.isJsonObject) {
            return TmdbSearchResult.Movie(
                id = 0,
                title = "",
                poster_path = null,
                vote_average = 0.0,
                release_date = null,
                overview = null,
            )
        }
        val jsonObject = json.asJsonObject
        val mediaTypeEl = jsonObject.get("media_type")
        val mediaType = if (mediaTypeEl != null && !mediaTypeEl.isJsonNull && mediaTypeEl.isJsonPrimitive) {
            mediaTypeEl.asString
        } else {
            "movie"
        }
        val parsed: TmdbSearchResult? = when (mediaType) {
            "movie" -> context.deserialize(json, TmdbSearchResult.Movie::class.java)
            "tv" -> context.deserialize(json, TmdbSearchResult.TvShow::class.java)
            "person" -> context.deserialize(json, TmdbSearchResult.Person::class.java)
            else -> context.deserialize(json, TmdbSearchResult.Movie::class.java)
        }
        return (
            parsed ?: TmdbSearchResult.Movie(
                id = 0,
                title = "",
                poster_path = null,
                vote_average = 0.0,
                release_date = null,
                overview = null,
            )
            ).sanitized()
    }
}

interface DesktopTelegramApi {
    @GET("api/videos")
    suspend fun getVideos(@Query("token") token: String): TelegramVideoResponse

    @DELETE("api/videos/{db_id}")
    suspend fun deleteVideo(
        @Path("db_id") dbId: String,
        @Query("token") token: String,
    )

    @GET("api/auth/verify")
    suspend fun verifyToken(@Query("token") token: String): TelegramAuthResponse

    @GET("api/user/profile")
    suspend fun getUserProfile(@Query("token") token: String): TelegramUserProfileResponse

    @POST("api/sync/create")
    suspend fun createSyncRoom(
        @Query("token") token: String,
        @Body body: CreateSyncRoomRequest,
    ): SyncRoomResponse

    @GET("api/sync/join/{roomId}")
    suspend fun joinSyncRoom(
        @Path("roomId") roomId: String,
        @Query("token") token: String,
    ): SyncRoomResponse

    @POST("api/share/create")
    suspend fun createShareLink(
        @Query("token") token: String,
        @Body body: CreateShareRequest,
    ): ShareResponse

    @POST("api/channels/add")
    suspend fun addChannel(
        @Query("token") token: String,
        @Body body: AddChannelRequest,
    ): ChannelResponse

    @GET("api/channels")
    suspend fun getChannels(@Query("token") token: String): ChannelsListResponse

    @DELETE("api/channels/{channelId}")
    suspend fun removeChannel(
        @Path("channelId") channelId: Long,
        @Query("token") token: String,
    )

    @GET("api/channels/{channelId}/videos")
    suspend fun getChannelVideos(
        @Path("channelId") channelId: Long,
        @Query("token") token: String,
        @Query("skip") skip: Int = 0,
        @Query("limit") limit: Int = 50,
        @Query("q") query: String? = null,
    ): TelegramVideoResponse

    @GET("api/channels/{channelId}/posts")
    suspend fun getChannelPosts(
        @Path("channelId") channelId: Long,
        @Query("token") token: String,
        @Query("skip") skip: Int = 0,
        @Query("limit") limit: Int = 30,
        @Query("q") searchQuery: String? = null,
        @Query("type") postType: String? = null,
    ): ChannelPostsResponse

    @GET("api/channels/{channelId}/stats")
    suspend fun getChannelStats(
        @Path("channelId") channelId: Long,
        @Query("token") token: String,
    ): ChannelStatsResponse

    @POST("api/channels/{channelId}/refresh")
    suspend fun refreshChannel(
        @Path("channelId") channelId: Long,
        @Query("token") token: String,
    )

    @POST("api/auth/signup")
    suspend fun signupDevice(@Body body: DeviceSignupRequestDto): DeviceSignupResponse

    @GET("api/auth/device-status")
    suspend fun getDeviceStatus(@Query("device_id") deviceId: String): DeviceStatusResponse
}

interface DesktopTmdbApi {
    @GET("movie/popular")
    suspend fun getPopularMovies(
        @Query("page") page: Int = 1,
        @Query("language") language: String = "en-US",
    ): TmdbResponse<TmdbMovie>

    @GET("tv/popular")
    suspend fun getPopularTvShows(
        @Query("page") page: Int = 1,
        @Query("language") language: String = "en-US",
    ): TmdbResponse<TmdbTvShow>

    @GET("trending/movie/week")
    suspend fun getTrendingMovies(
        @Query("page") page: Int = 1,
        @Query("language") language: String = "en-US",
    ): TmdbResponse<TmdbMovie>

    @GET("trending/tv/week")
    suspend fun getTrendingTvShows(
        @Query("page") page: Int = 1,
        @Query("language") language: String = "en-US",
    ): TmdbResponse<TmdbTvShow>

    @GET("person/popular")
    suspend fun getPopularPeople(
        @Query("page") page: Int = 1,
        @Query("language") language: String = "en-US",
    ): TmdbResponse<TmdbPerson>

    @GET("discover/movie")
    suspend fun discoverMovies(
        @Query("with_genres") genreId: String,
        @Query("sort_by") sortBy: String = "popularity.desc",
        @Query("vote_count.gte") minVotes: Int = 100,
        @Query("page") page: Int = 1,
        @Query("language") language: String = "en-US",
    ): TmdbResponse<TmdbMovie>

    @GET("search/person")
    suspend fun searchPerson(
        @Query("query") query: String,
        @Query("page") page: Int = 1,
        @Query("language") language: String = "en-US",
    ): TmdbResponse<TmdbPerson>

    @GET("search/multi")
    suspend fun searchMulti(
        @Query("query") query: String,
        @Query("page") page: Int = 1,
        @Query("language") language: String = "en-US",
    ): TmdbResponse<TmdbSearchResult>

    @GET("movie/{movie_id}")
    suspend fun getMovieDetails(
        @Path("movie_id") movieId: Int,
        @Query("append_to_response") appendToResponse: String = "credits,videos,images,release_dates,similar,recommendations,reviews,watch/providers,alternative_titles,external_ids",
        @Query("language") language: String = "en-US",
        @Query("include_image_language") includeImageLanguage: String = "en,null",
    ): TmdbMovieDetails

    @GET("tv/{tv_id}")
    suspend fun getTvShowDetails(
        @Path("tv_id") tvId: Int,
        @Query("append_to_response") appendToResponse: String = "credits,videos,images,content_ratings,similar,recommendations,reviews,watch/providers,alternative_titles,external_ids",
        @Query("language") language: String = "en-US",
        @Query("include_image_language") includeImageLanguage: String = "en,null",
    ): TmdbTvShowDetails

    @GET("tv/{tv_id}/season/{season_number}")
    suspend fun getTvSeasonDetails(
        @Path("tv_id") tvId: Int,
        @Path("season_number") seasonNumber: Int,
        @Query("language") language: String = "en-US",
    ): TmdbTvSeasonDetails

    @GET("person/{person_id}")
    suspend fun getPersonDetails(
        @Path("person_id") personId: Int,
        @Query("append_to_response") appendToResponse: String = "movie_credits,tv_credits",
        @Query("language") language: String = "en-US",
    ): TmdbPersonDetails

    @GET("collection/{collection_id}")
    suspend fun getCollectionDetails(
        @Path("collection_id") collectionId: Int,
        @Query("language") language: String = "en-US",
    ): TmdbCollectionDetails

    @GET("movie/upcoming")
    suspend fun getUpcomingMovies(
        @Query("page") page: Int = 1,
        @Query("language") language: String = "en-US",
    ): TmdbResponse<TmdbMovie>

    @GET("movie/top_rated")
    suspend fun getTopRatedMovies(
        @Query("page") page: Int = 1,
        @Query("language") language: String = "en-US",
    ): TmdbResponse<TmdbMovie>

    @GET("tv/top_rated")
    suspend fun getTopRatedTvShows(
        @Query("page") page: Int = 1,
        @Query("language") language: String = "en-US",
    ): TmdbResponse<TmdbTvShow>

    @GET("movie/{movie_id}/images")
    suspend fun getMovieImages(
        @Path("movie_id") movieId: Int,
        @Query("include_image_language") includeImageLanguage: String = "en,null",
    ): TmdbImageResponse

    @GET("tv/{tv_id}/images")
    suspend fun getTvImages(
        @Path("tv_id") tvId: Int,
        @Query("include_image_language") includeImageLanguage: String = "en,null",
    ): TmdbImageResponse

    @GET("movie/{movie_id}/external_ids")
    suspend fun getMovieExternalIds(
        @Path("movie_id") movieId: Int,
    ): TmdbExternalIds

    @GET("tv/{tv_id}/external_ids")
    suspend fun getTvExternalIds(
        @Path("tv_id") tvId: Int,
    ): TmdbExternalIds

    @GET("movie/{movie_id}/reviews")
    suspend fun getMovieReviews(
        @Path("movie_id") movieId: Int,
        @Query("page") page: Int = 1,
        @Query("language") language: String = "en-US",
    ): TmdbResponse<TmdbReview>

    @GET("tv/{tv_id}/reviews")
    suspend fun getTvReviews(
        @Path("tv_id") tvId: Int,
        @Query("page") page: Int = 1,
        @Query("language") language: String = "en-US",
    ): TmdbResponse<TmdbReview>
}

interface DesktopFanartApi {
    @GET("movies/{id}")
    suspend fun getMovieImages(
        @Path("id") id: String,
        @Query("api_key") apiKey: String = DesktopBuildConfig.FANART_API_KEY,
    ): FanartMovieResponse

    @GET("tv/{id}")
    suspend fun getTvImages(
        @Path("id") id: String,
        @Query("api_key") apiKey: String = DesktopBuildConfig.FANART_API_KEY,
    ): FanartTvResponse
}

interface DesktopImdbApi {
    @GET("titles/{id}")
    suspend fun getTitle(@Path("id") id: String): ImdbTitle

    @GET("titles:batchGet")
    suspend fun batchGetTitles(@Query("titleIds") ids: List<String>): ImdbTitleResponse

    @GET("titles")
    suspend fun listTitles(
        @Query("types") types: List<String>? = null,
        @Query("genres") genres: List<String>? = null,
        @Query("sortBy") sortBy: String? = null,
        @Query("sortOrder") sortOrder: String? = null,
        @Query("minAggregateRating") minRating: Float? = null,
        @Query("minVoteCount") minVotes: Int? = null,
        @Query("pageToken") pageToken: String? = null,
        @Query("pageSize") pageSize: Int? = null,
    ): ImdbTitleResponse

    @GET("search/titles")
    suspend fun searchTitles(
        @Query("query") query: String,
        @Query("limit") limit: Int = 20,
    ): ImdbTitleResponse

    @GET("titles/{id}/credits")
    suspend fun getCredits(
        @Path("id") id: String,
        @Query("categories") categories: List<String>? = null,
        @Query("pageSize") pageSize: Int = 20,
        @Query("pageToken") pageToken: String? = null,
    ): ImdbCreditsResponse

    @GET("titles/{id}/episodes")
    suspend fun getEpisodes(
        @Path("id") id: String,
        @Query("season") season: String? = null,
        @Query("pageSize") pageSize: Int = 20,
        @Query("pageToken") pageToken: String? = null,
    ): ImdbEpisodesResponse

    @GET("titles/{id}/seasons")
    suspend fun getSeasons(@Path("id") id: String): ImdbSeasonsResponse

    @GET("titles/{id}/parentsGuide")
    suspend fun getParentsGuide(@Path("id") id: String): ImdbParentsGuideResponse

    @GET("titles/{id}/boxOffice")
    suspend fun getBoxOffice(@Path("id") id: String): ImdbBoxOffice

    @GET("titles/{id}/certificates")
    suspend fun getCertificates(
        @Path("id") id: String,
        @Query("pageSize") pageSize: Int = 50,
    ): ImdbCertificatesResponse

    @GET("titles/{id}/akas")
    suspend fun getAKAs(@Path("id") id: String): ImdbAKAsResponse

    @GET("names/{id}")
    suspend fun getName(@Path("id") id: String): ImdbName

    @GET("names/{id}/filmography")
    suspend fun getFilmography(@Path("id") id: String): ImdbFilmographyResponse

    @GET("names/{id}/relationships")
    suspend fun getRelationships(@Path("id") id: String): ImdbRelationshipsResponse

    @GET("names/{id}/trivia")
    suspend fun getTrivia(@Path("id") id: String): ImdbTriviaResponse

    @GET("titles/{id}/images")
    suspend fun getImages(
        @Path("id") id: String,
        @Query("pageSize") pageSize: Int = 50,
        @Query("pageToken") pageToken: String? = null,
    ): ImdbImagesResponse
}

interface DesktopOpenSubtitlesApi {
    @GET("subtitles")
    suspend fun searchSubtitles(
        @Query("query") query: String,
        @Query("languages") languages: String? = null,
        @Header("Api-Key") apiKey: String = DesktopBuildConfig.OPENSUBTITLES_API_KEY,
        @Header("User-Agent") userAgent: String = "KryptonPlayer v1.0",
    ): OpenSubtitlesSearchResponse

    @POST("download")
    suspend fun getDownloadLink(
        @Body body: OpenSubtitlesDownloadRequest,
        @Header("Api-Key") apiKey: String = DesktopBuildConfig.OPENSUBTITLES_API_KEY,
        @Header("User-Agent") userAgent: String = "KryptonPlayer v1.0",
    ): OpenSubtitlesDownloadResponse
}

/**
 * Centralized desktop networking stack with Worker <-> Render failover and direct TMDB fallback.
 */
class DesktopNetwork(
    private val preferencesStore: DesktopPreferencesStore,
    private val diagnostics: DesktopDiagnostics,
) {
    val gson: Gson = Gson()

    val tmdbGson: Gson = GsonBuilder()
        .registerTypeAdapter(TmdbSearchResult::class.java, TmdbSearchResultDeserializer())
        .create()

    val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(45, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(45, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .followRedirects(true)
        .followSslRedirects(true)
        .addInterceptor(::gatewayFailoverInterceptor)
        .build()

    private val gatewayRetrofit: Retrofit = Retrofit.Builder()
        .baseUrl(DesktopNetworkConfig.BASE_URL)
        .client(okHttpClient)
        .addConverterFactory(GsonConverterFactory.create(gson))
        .build()

    private val tmdbRetrofit: Retrofit = Retrofit.Builder()
        .baseUrl(DesktopNetworkConfig.TMDB_BASE_URL)
        .client(okHttpClient)
        .addConverterFactory(GsonConverterFactory.create(tmdbGson))
        .build()

    private val imdbRetrofit: Retrofit = Retrofit.Builder()
        .baseUrl(DesktopNetworkConfig.IMDB_BASE_URL)
        .client(okHttpClient)
        .addConverterFactory(GsonConverterFactory.create(gson))
        .build()

    val telegramApi: DesktopTelegramApi = gatewayRetrofit.create(DesktopTelegramApi::class.java)
    val tmdbApi: DesktopTmdbApi = tmdbRetrofit.create(DesktopTmdbApi::class.java)
    val imdbApi: DesktopImdbApi = imdbRetrofit.create(DesktopImdbApi::class.java)

    val fanartApi: DesktopFanartApi = Retrofit.Builder()
        .baseUrl("https://webservice.fanart.tv/v3/")
        .client(okHttpClient)
        .addConverterFactory(GsonConverterFactory.create(gson))
        .build()
        .create(DesktopFanartApi::class.java)

    val openSubtitlesApi: DesktopOpenSubtitlesApi = Retrofit.Builder()
        .baseUrl("https://api.opensubtitles.com/api/v1/")
        .addConverterFactory(GsonConverterFactory.create(gson))
        .build()
        .create(DesktopOpenSubtitlesApi::class.java)

    val updateChecker: DesktopUpdateChecker = DesktopUpdateChecker(
        httpClient = okHttpClient,
        gson = gson,
        diagnostics = diagnostics,
    )

    val syncClient: DesktopSyncClient = DesktopSyncClient(
        gson = gson,
        diagnostics = diagnostics,
    )

    private fun gatewayFailoverInterceptor(chain: Interceptor.Chain): Response {
        val original = chain.request()
        val token = preferencesStore.libraryState.value.approvalToken
        val deviceId = DesktopPaths.getOrCreateDeviceId()

        val builder = original.newBuilder()
            .header("User-Agent", DESKTOP_USER_AGENT)
            .header("X-Arch-Client-Key", DesktopNetworkConfig.CLIENT_KEY)
            .header("X-Device-Id", deviceId)

        if (!token.isNullOrBlank()) {
            builder.header("X-Approval-Token", token)
        }

        val request = builder.build()
        val originalUrl = request.url
        val primaryHost = runCatching { URI(DesktopNetworkConfig.BASE_URL).host }.getOrNull()
            ?: "your-worker.domain.workers.dev"
        val backupHost = runCatching { URI(DesktopNetworkConfig.BACKUP_RENDER_URL).host }.getOrNull()
            ?: "your-backup.onrender.com"

        val isGatewayRequest = originalUrl.host.equals(primaryHost, ignoreCase = true) ||
            originalUrl.host.equals(backupHost, ignoreCase = true)

        if (!isGatewayRequest) {
            return chain.proceed(request)
        }

        return try {
            val response = chain.proceed(request)
            if (!response.isSuccessful && response.code in 502..504) {
                response.close()
                val altHost = if (originalUrl.host.equals(primaryHost, ignoreCase = true)) backupHost else primaryHost
                val altUrl = originalUrl.newBuilder().host(altHost).build()
                val altRequest = request.newBuilder().url(altUrl).build()
                diagnostics.log("NET", "WARN", "Gateway HTTP ${response.code} on ${originalUrl.host}; failing over to $altHost")
                try {
                    val altResp = chain.proceed(altRequest)
                    if (!altResp.isSuccessful && altResp.code in 502..504) {
                        val directResp = tryDirectTmdbIfApplicable(chain, request, originalUrl)
                        if (directResp != null) {
                            altResp.close()
                            return directResp
                        }
                    }
                    altResp
                } catch (e: IOException) {
                    tryDirectTmdbIfApplicable(chain, request, originalUrl) ?: throw e
                }
            } else {
                response
            }
        } catch (e: IOException) {
            val altHost = if (originalUrl.host.equals(primaryHost, ignoreCase = true)) backupHost else primaryHost
            val altUrl = originalUrl.newBuilder().host(altHost).build()
            val altRequest = request.newBuilder().url(altUrl).build()
            diagnostics.log("NET", "WARN", "Gateway IO error on ${originalUrl.host}; failing over to $altHost: ${e.message}")
            try {
                chain.proceed(altRequest)
            } catch (e2: IOException) {
                tryDirectTmdbIfApplicable(chain, request, originalUrl) ?: throw e2
            }
        }
    }

    private fun tryDirectTmdbIfApplicable(
        chain: Interceptor.Chain,
        originalRequest: Request,
        originalUrl: HttpUrl,
    ): Response? {
        val pathSegments = originalUrl.pathSegments
        val tmdbIndex = pathSegments.indexOf("tmdb")
        if (tmdbIndex == -1 || tmdbIndex == pathSegments.size - 1) return null

        val remainingPath = pathSegments.subList(tmdbIndex + 1, pathSegments.size)
        if (remainingPath.isNotEmpty() && remainingPath[0] == "image") {
            val imageSegments = remainingPath.subList(1, remainingPath.size)
            val directImageUrl = HttpUrl.Builder()
                .scheme("https")
                .host("image.tmdb.org")
                .addPathSegment("t")
                .addPathSegment("p")
            for (seg in imageSegments) {
                directImageUrl.addPathSegment(seg)
            }
            val directReq = originalRequest.newBuilder()
                .url(directImageUrl.build())
                .removeHeader("X-Arch-Client-Key")
                .removeHeader("X-Device-Id")
                .removeHeader("X-Approval-Token")
                .build()
            return runCatching { chain.proceed(directReq) }.getOrNull()
        }

        val apiKey = DesktopBuildConfig.TMDB_API_KEY.trim()
        if (apiKey.isEmpty()) return null

        val directApiUrl = HttpUrl.Builder()
            .scheme("https")
            .host("api.themoviedb.org")
            .addPathSegment("3")
        for (seg in remainingPath) {
            directApiUrl.addPathSegment(seg)
        }
        for (i in 0 until originalUrl.querySize) {
            val name = originalUrl.queryParameterName(i)
            val value = originalUrl.queryParameterValue(i) ?: ""
            if (name != "api_key") {
                directApiUrl.addQueryParameter(name, value)
            }
        }
        directApiUrl.addQueryParameter("api_key", apiKey)

        val directReq = originalRequest.newBuilder()
            .url(directApiUrl.build())
            .removeHeader("X-Arch-Client-Key")
            .removeHeader("X-Device-Id")
            .removeHeader("X-Approval-Token")
            .build()

        return runCatching { chain.proceed(directReq) }.getOrNull()
    }

    private companion object {
        const val DESKTOP_USER_AGENT = "KryptonPlayer/1.0 (Windows NT 10.0; Win64; x64)"
    }
}

/**
 * GitHub Releases checker + release notes / screenshot highlight extractor for Desktop.
 */
class DesktopUpdateChecker(
    private val httpClient: OkHttpClient,
    private val gson: Gson,
    private val diagnostics: DesktopDiagnostics,
) {
    suspend fun checkLatestRelease(
        currentVersionName: String = DesktopBuildConfig.APP_VERSION_NAME,
        currentVersionCode: Int = DesktopBuildConfig.APP_VERSION_CODE,
    ): Result<DesktopUpdateCheckResult> = withContext(Dispatchers.IO) {
        runCatching {
            val release = fetchLatestRelease()
                ?: throw IOException("Unable to retrieve GitHub release metadata")

            val remoteVersionName = cleanTag(release.tagName)
            val remoteVersionCode = extractVersionCode(release.tagName, release.name, release.body)
            val isUpdateAvailable = isUpdateAvailable(
                remoteVersionCode = remoteVersionCode,
                currentVersionCode = currentVersionCode,
                remoteVersionName = remoteVersionName,
                currentVersionName = currentVersionName,
            )

            val rawMarkdown = release.body?.trim().orEmpty()
            val cleanedChangelog = cleanMarkdownText(rawMarkdown)
            val galleryImages = extractReleaseImageUrls(rawMarkdown, release.assets)
            val highlights = parseHighlights(rawMarkdown, remoteVersionName, extractAssetImageUrls(release.assets))
            val windowsAsset = selectBestWindowsAsset(release.assets)

            diagnostics.log(
                "UPDATE",
                "INFO",
                "Checked GitHub latest release: remote=$remoteVersionName (code=$remoteVersionCode), current=$currentVersionName, available=$isUpdateAvailable",
            )

            DesktopUpdateCheckResult(
                currentVersionName = currentVersionName,
                currentVersionCode = currentVersionCode,
                remoteVersionName = remoteVersionName,
                remoteVersionCode = remoteVersionCode,
                tagName = release.tagName.ifBlank { if (remoteVersionName.isNotBlank()) "v$remoteVersionName" else "" },
                releaseDate = release.publishedAt.orEmpty(),
                releaseUrl = release.htmlUrl?.takeIf { it.isNotBlank() } ?: DEFAULT_RELEASES_URL,
                isUpdateAvailable = isUpdateAvailable,
                cleanedChangelog = cleanedChangelog,
                rawMarkdown = rawMarkdown,
                galleryImageUrls = galleryImages,
                highlights = highlights,
                windowsDownloadUrl = windowsAsset?.browserDownloadUrl?.takeIf { it.isNotBlank() },
                windowsAssetName = windowsAsset?.name?.takeIf { it.isNotBlank() },
                windowsAssetSize = windowsAsset?.size ?: 0L,
            )
        }
    }

    private fun fetchLatestRelease(): GitHubReleaseDto? {
        val latestReq = Request.Builder()
            .url(RELEASES_LATEST_URL)
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .header("User-Agent", USER_AGENT)
            .build()

        runCatching {
            httpClient.newCall(latestReq).execute().use { resp ->
                if (resp.isSuccessful) {
                    val jsonStr = resp.body?.string()?.trim()
                    if (!jsonStr.isNullOrBlank()) {
                        val dto = gson.fromJson(jsonStr, GitHubReleaseDto::class.java)
                        if (dto != null && dto.tagName.isNotBlank() && !dto.draft && !dto.prerelease) {
                            return dto
                        }
                    }
                }
            }
        }

        val allReq = Request.Builder()
            .url(RELEASES_ALL_URL)
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .header("User-Agent", USER_AGENT)
            .build()

        return runCatching {
            httpClient.newCall(allReq).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val jsonStr = resp.body?.string()?.trim() ?: return@use null
                val releases = gson.fromJson(jsonStr, Array<GitHubReleaseDto>::class.java) ?: return@use null
                releases
                    .filter { !it.draft && !it.prerelease && it.tagName.isNotBlank() }
                    .maxWithOrNull { a, b ->
                        compareSemver(cleanTag(a.tagName), cleanTag(b.tagName))
                    }
            }
        }.getOrNull()
    }

    private fun selectBestWindowsAsset(assets: List<GitHubAssetDto>): GitHubAssetDto? {
        val winAssets = assets.filter { asset ->
            val l = asset.name.lowercase(Locale.ROOT)
            l.endsWith(".msi") || l.endsWith(".exe") ||
                (l.endsWith(".zip") && (l.contains("win") || l.contains("x64") || l.contains("windows")))
        }
        if (winAssets.isEmpty()) return null
        return winAssets.firstOrNull { it.name.endsWith(".msi", ignoreCase = true) }
            ?: winAssets.firstOrNull { it.name.endsWith(".exe", ignoreCase = true) }
            ?: winAssets.firstOrNull()
    }

    fun cleanTag(raw: String): String {
        var cleaned = raw.trim()
        when {
            cleaned.startsWith("release-", ignoreCase = true) -> cleaned = cleaned.substring("release-".length).trim()
            cleaned.startsWith("release/", ignoreCase = true) -> cleaned = cleaned.substring("release/".length).trim()
            cleaned.startsWith("rel-", ignoreCase = true) -> cleaned = cleaned.substring("rel-".length).trim()
            cleaned.startsWith("win-v", ignoreCase = true) -> cleaned = cleaned.substring("win-v".length).trim()
            cleaned.startsWith("linux-v", ignoreCase = true) -> cleaned = cleaned.substring("linux-v".length).trim()
        }
        if (cleaned.startsWith("v", ignoreCase = true)) {
            cleaned = cleaned.substring(1).trim()
        }
        return cleaned
    }

    fun parseSegments(version: String): List<Int> {
        val cleaned = cleanTag(version)
        val mainPart = cleaned.split("-", "+", "_", " ").firstOrNull().orEmpty()
        return mainPart.split(".").map { seg ->
            seg.takeWhile(Char::isDigit).toIntOrNull() ?: 0
        }
    }

    fun compareSemver(v1: String, v2: String): Int {
        val segs1 = parseSegments(v1)
        val segs2 = parseSegments(v2)
        val maxLen = maxOf(segs1.size, segs2.size)
        for (i in 0 until maxLen) {
            val a = segs1.getOrElse(i) { 0 }
            val b = segs2.getOrElse(i) { 0 }
            if (a != b) return a.compareTo(b)
        }
        return 0
    }

    fun extractVersionCode(tag: String, name: String? = null, body: String? = null): Int {
        if (!body.isNullOrBlank()) {
            val match = Regex("""(?i)(?:versioncode|build\s*code|build\s*number|build)\s*[:=]\s*(\d+)""").find(body)
            match?.groupValues?.getOrNull(1)?.toIntOrNull()?.takeIf { it > 0 }?.let { return it }
        }
        val tagMatch = Regex("""(?i)(?:\+|build[-._]?|b[-._]?)(\d+)""").find(tag)
        tagMatch?.groupValues?.getOrNull(1)?.toIntOrNull()?.takeIf { it > 0 }?.let { return it }
        if (!name.isNullOrBlank()) {
            val nameMatch = Regex("""(?i)(?:\+|build[-._]?|b[-._]?)(\d+)""").find(name)
            nameMatch?.groupValues?.getOrNull(1)?.toIntOrNull()?.takeIf { it > 0 }?.let { return it }
        }
        val segs = parseSegments(tag)
        if (segs.size >= 4 && segs[3] > 0) return segs[3]
        return 0
    }

    fun isUpdateAvailable(
        remoteVersionCode: Int,
        currentVersionCode: Int,
        remoteVersionName: String,
        currentVersionName: String,
    ): Boolean {
        if (remoteVersionName.isBlank() && remoteVersionCode <= 0) return false
        val nameCmp = if (remoteVersionName.isNotBlank() && currentVersionName.isNotBlank()) {
            compareSemver(remoteVersionName, currentVersionName)
        } else {
            0
        }
        if (nameCmp > 0) return true
        if (nameCmp < 0) return false
        if (remoteVersionCode > 0 && currentVersionCode > 0) {
            return remoteVersionCode > currentVersionCode
        }
        return currentVersionName.isBlank() && remoteVersionName.isNotBlank()
    }

    fun extractReleaseImageUrls(
        markdown: String?,
        assets: List<GitHubAssetDto> = emptyList(),
    ): List<String> {
        val result = LinkedHashSet<String>()
        if (!markdown.isNullOrBlank()) {
            MARKDOWN_IMAGE_REGEX.findAll(markdown).forEach { match ->
                val alt = match.groupValues[1]
                val url = sanitizeImageUrl(match.groupValues[2].trim()) ?: return@forEach
                if (!isBadgeOrTrackingUrl(url, alt)) result.add(url)
            }
            HTML_IMG_TAG_REGEX.findAll(markdown).forEach { match ->
                val attrsText = match.groupValues[1]
                val attrs = parseHtmlAttributes(attrsText)
                val src = attrs["src"] ?: attrs["data-src"] ?: return@forEach
                val alt = attrs["alt"].orEmpty()
                val width = attrs["width"]?.removeSuffix("px")?.trim()?.toIntOrNull()
                val height = attrs["height"]?.removeSuffix("px")?.trim()?.toIntOrNull()
                val url = sanitizeImageUrl(src) ?: return@forEach
                if (!isBadgeOrTrackingUrl(url, alt, width, height)) result.add(url)
            }
            BARE_URL_REGEX.findAll(markdown).forEach { match ->
                val raw = match.value.trimEnd('.', ',', ';', ')', ']')
                if (isLikelyBareImageUrl(raw)) {
                    val url = sanitizeImageUrl(raw) ?: return@forEach
                    if (!isBadgeOrTrackingUrl(url)) result.add(url)
                }
            }
        }
        result.addAll(extractAssetImageUrls(assets))
        return result.toList()
    }

    private fun extractAssetImageUrls(assets: List<GitHubAssetDto>): List<String> {
        val result = LinkedHashSet<String>()
        for (asset in assets) {
            val isImgType = asset.contentType?.trim()?.startsWith("image/", ignoreCase = true) == true
            val isImgExt = hasImageExtension(asset.name)
            if (!isImgType && !isImgExt) continue
            val rawUrl = asset.browserDownloadUrl.ifBlank { asset.url.orEmpty() }
            val sanitized = sanitizeImageUrl(rawUrl) ?: continue
            if (!isBadgeOrTrackingUrl(sanitized, asset.name)) {
                result.add(sanitized)
            }
        }
        return result.toList()
    }

    fun cleanMarkdownText(markdown: String?): String {
        if (markdown.isNullOrBlank()) return ""
        var text = markdown.replace("\r\n", "\n").replace("\r", "\n")
        text = FULL_CHANGELOG_LINE_REGEX.replace(text, "")
        text = LINKED_IMAGE_BADGE_REGEX.replace(text, "")
        text = MARKDOWN_IMAGE_REGEX.replace(text, "")
        text = HTML_IMG_TAG_REGEX.replace(text, "")
        text = HTML_ANCHOR_REGEX.replace(text) { it.groupValues[1] }
        text = BLOCK_HTML_BREAK_REGEX.replace(text, "\n")
        text = ANY_HTML_TAG_REGEX.replace(text, "")
        text = unescapeHtmlEntities(text)
        text = MARKDOWN_LINK_REGEX.replace(text) { it.groupValues[1] }
        text = BARE_URL_REGEX.replace(text) { match ->
            if (isLikelyBareImageUrl(match.value.trimEnd('.', ',', ';', ')', ']'))) "" else match.value
        }
        text = PR_ATTRIBUTION_REGEX.replace(text, "")
        text = text.replace(Regex("""(?m)^\s*```[A-Za-z0-9_-]*\s*$"""), "")

        val cleanedLines = mutableListOf<String>()
        for (rawLine in text.lines()) {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty()) {
                if (cleanedLines.isNotEmpty() && cleanedLines.last().isNotEmpty()) {
                    cleanedLines.add("")
                }
                continue
            }
            if (HORIZONTAL_RULE_REGEX.matches(trimmed)) continue
            var line = trimmed
                .replace(Regex("""^(?:>\s*)+"""), "")
                .replace(Regex("""^#{1,6}\s+"""), "")
                .replace(Regex("""\s+#+$"""), "")

            val isBullet = TOP_BULLET_REGEX.matches(rawLine)
            if (isBullet) {
                line = line.replace(Regex("""^(?:[-*+\u2022]|\d+\.)\s+"""), "")
            }
            line = line
                .replace(Regex("""`([^`\n]+)`"""), "$1")
                .replace(Regex("""\*\*\*([^*\n]+)\*\*\*"""), "$1")
                .replace(Regex("""\*\*([^*\n]+)\*\*"""), "$1")
                .replace(Regex("""(?<!\*)\*([^*\n]+)\*(?!\*)"""), "$1")
                .replace(Regex("""~~([^~\n]+)~~"""), "$1")
                .replace(Regex("""[ \t]{2,}"""), " ")
                .trim()

            if (line.isBlank()) continue
            cleanedLines.add(if (isBullet) "\u2022 $line" else line)
        }
        while (cleanedLines.isNotEmpty() && cleanedLines.last().isEmpty()) {
            cleanedLines.removeAt(cleanedLines.lastIndex)
        }
        return cleanedLines.joinToString("\n")
    }

    fun parseHighlights(
        markdown: String?,
        versionName: String,
        extraImages: List<String> = emptyList(),
    ): List<ReleaseHighlightInfo> {
        val displayVer = cleanTag(versionName).ifBlank { "KRYPTON" }.uppercase(Locale.ROOT)
        if (markdown.isNullOrBlank()) {
            return buildFallbackHighlights(displayVer, extraImages)
        }

        val sections = splitByHeadings(markdown)
        val cards = mutableListOf<ReleaseHighlightInfo>()
        for ((index, section) in sections.withIndex()) {
            if (cards.size >= MAX_HIGHLIGHTS) break
            val title = cleanMarkdownText(section.first).replace("\n", " ").trim()
            val body = cleanMarkdownText(section.second)
            if (title.lowercase(Locale.ROOT) in BOILERPLATE_SECTION_TITLES) continue
            if (title.isBlank() && body.isBlank()) continue

            val effectiveTitle = title.ifBlank { body.lines().firstOrNull()?.removePrefix("\u2022")?.trim().orEmpty().take(60) }
                .ifBlank { "Release Highlight" }
            val effectiveBody = body.ifBlank { effectiveTitle }
            val sectionImages = extractReleaseImageUrls(section.second)
            cards.add(
                ReleaseHighlightInfo(
                    id = "${displayVer.lowercase(Locale.ROOT)}_${index}_${effectiveTitle.lowercase(Locale.ROOT).replace(Regex("""[^a-z0-9]+"""), "_").take(24)}",
                    eyebrow = "NEW IN $displayVer \u2022 RELEASE",
                    title = effectiveTitle,
                    description = effectiveBody,
                    imageUrl = sectionImages.firstOrNull() ?: extraImages.getOrNull(index),
                    paletteIndex = index % 6,
                    iconKey = classifyIconKey(effectiveTitle, effectiveBody),
                ),
            )
        }
        return cards.ifEmpty { buildFallbackHighlights(displayVer, extractReleaseImageUrls(markdown) + extraImages) }
    }

    private fun splitByHeadings(markdown: String): List<Pair<String, String>> {
        val result = mutableListOf<Pair<String, String>>()
        var currentHeading = ""
        val currentLines = mutableListOf<String>()
        for (line in markdown.lines()) {
            val match = HEADING_REGEX.matchEntire(line)
            if (match != null) {
                if (currentHeading.isNotBlank() || currentLines.any { it.isNotBlank() }) {
                    result.add(currentHeading to currentLines.joinToString("\n"))
                    currentLines.clear()
                }
                currentHeading = match.groupValues[2].trim()
            } else {
                currentLines.add(line)
            }
        }
        if (currentHeading.isNotBlank() || currentLines.any { it.isNotBlank() }) {
            result.add(currentHeading to currentLines.joinToString("\n"))
        }
        return result
    }

    private fun buildFallbackHighlights(
        displayVer: String,
        images: List<String>,
    ): List<ReleaseHighlightInfo> = listOf(
        ReleaseHighlightInfo(
            id = "${displayVer.lowercase(Locale.ROOT)}_0_playback",
            eyebrow = "NEW IN $displayVer \u2022 PLAYBACK",
            title = "Desktop libmpv & Anime4K Engine",
            description = "\u2022 Hardware-accelerated D3D11VA/DXVA2 decoding with Skia Liquid Glass rendering\n\u2022 Built-in Anime4K GLSL shaders and adaptive buffer control",
            imageUrl = images.getOrNull(0),
            paletteIndex = 0,
            iconKey = "playback",
        ),
        ReleaseHighlightInfo(
            id = "${displayVer.lowercase(Locale.ROOT)}_1_cloud",
            eyebrow = "NEW IN $displayVer \u2022 CLOUD",
            title = "Direct TDLib & Worker Streaming",
            description = "\u2022 Native Windows MTProto byte-range streaming proxy with HTTP fallback\n\u2022 Seamless Watch Party sync and instant metadata enrichment",
            imageUrl = images.getOrNull(1),
            paletteIndex = 2,
            iconKey = "cloud",
        ),
    )

    private fun classifyIconKey(title: String, body: String): String {
        val text = "$title $body".lowercase(Locale.ROOT)
        return when {
            text.contains("subtitle") || text.contains("caption") -> "subtitle"
            text.contains("telegram") || text.contains("cloud") || text.contains("stream") -> "cloud"
            text.contains("ui") || text.contains("glass") || text.contains("design") -> "palette"
            text.contains("speed") || text.contains("perf") || text.contains("shader") -> "speed"
            text.contains("security") || text.contains("store") -> "security"
            else -> "playback"
        }
    }

    private fun sanitizeImageUrl(rawUrl: String?): String? {
        if (rawUrl.isNullOrBlank()) return null
        var candidate = rawUrl.trim()
        if (candidate.startsWith("<") && candidate.endsWith(">") && candidate.length > 2) {
            candidate = candidate.substring(1, candidate.length - 1).trim()
        }
        candidate = candidate.replace("&amp;", "&").replace(" ", "%20")
        if (candidate.startsWith("//")) candidate = "https:$candidate"
        val lower = candidate.lowercase(Locale.ROOT)
        if (!lower.startsWith("https://") && !lower.startsWith("http://")) return null
        val blobMatch = GITHUB_BLOB_REGEX.matchEntire(candidate)
        if (blobMatch != null) {
            val owner = blobMatch.groupValues[1]
            val repo = blobMatch.groupValues[2]
            val tail = blobMatch.groupValues[3].substringBefore("?raw=")
            candidate = "https://raw.githubusercontent.com/$owner/$repo/$tail"
        }
        return runCatching { URI(candidate) }.getOrNull()?.host?.let { candidate }
    }

    private fun isBadgeOrTrackingUrl(
        url: String,
        altText: String = "",
        widthAttr: Int? = null,
        heightAttr: Int? = null,
    ): Boolean {
        if (widthAttr != null && widthAttr in 1..47) return true
        if (heightAttr != null && heightAttr in 1..47) return true
        val lowerUrl = url.lowercase(Locale.ROOT)
        if (BADGE_HOST_FRAGMENTS.any { lowerUrl.contains(it) }) return true
        if (lowerUrl.endsWith("/badge.svg") || lowerUrl.endsWith("/badge.png")) return true
        val lowerAlt = altText.trim().lowercase(Locale.ROOT)
        return lowerUrl.contains("camo.githubusercontent.com") &&
            (lowerAlt == "build" || lowerAlt == "ci" || lowerAlt.endsWith(" badge"))
    }

    private fun parseHtmlAttributes(attrsText: String): Map<String, String> {
        val attrs = HashMap<String, String>()
        HTML_ATTR_REGEX.findAll(attrsText).forEach { match ->
            val key = match.groupValues[1].lowercase(Locale.ROOT)
            val value = match.groupValues[2].ifEmpty {
                match.groupValues[3].ifEmpty { match.groupValues[4] }
            }
            attrs[key] = value.trim()
        }
        return attrs
    }

    private fun unescapeHtmlEntities(text: String): String = text
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&apos;", "'")
        .replace("&nbsp;", " ")

    private fun hasImageExtension(nameOrUrl: String): Boolean {
        val clean = nameOrUrl.substringBefore('?').substringBefore('#').lowercase(Locale.ROOT)
        val ext = clean.substringAfterLast('.', "")
        return ext in IMAGE_EXTENSIONS
    }

    private fun isLikelyBareImageUrl(url: String): Boolean {
        if (hasImageExtension(url)) return true
        val lower = url.lowercase(Locale.ROOT)
        return lower.contains("://user-images.githubusercontent.com/") ||
            lower.contains("://private-user-images.githubusercontent.com/") ||
            lower.contains("://github.com/user-attachments/assets/")
    }

    private companion object {
        const val GITHUB_REPO = "RoxyBasicNeedBot/Krypton-Player"
        const val RELEASES_LATEST_URL = "https://api.github.com/repos/$GITHUB_REPO/releases/latest"
        const val RELEASES_ALL_URL = "https://api.github.com/repos/$GITHUB_REPO/releases?per_page=30"
        const val DEFAULT_RELEASES_URL = "https://github.com/$GITHUB_REPO/releases"
        const val USER_AGENT = "KryptonPlayer-Desktop-SelfUpdate"
        const val MAX_HIGHLIGHTS = 7

        val IMAGE_EXTENSIONS = setOf("png", "jpg", "jpeg", "webp", "gif")
        val BADGE_HOST_FRAGMENTS = listOf(
            "img.shields.io",
            "shields.io",
            "badgen.net",
            "badge.fury.io",
            "avatars.githubusercontent.com",
            "star-history.com",
            "codecov.io",
        )
        val BOILERPLATE_SECTION_TITLES = setOf(
            "full changelog",
            "checksums",
            "sha256",
            "sha-256",
            "downloads",
            "assets",
            "new contributors",
        )

        val HTML_IMG_TAG_REGEX = Regex("""(?is)<\s*img\b([^>]*)/?>""")
        val HTML_ATTR_REGEX = Regex("""(?is)([a-zA-Z_:][a-zA-Z0-9_.:-]*)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s"'=<>`]+))""")
        val MARKDOWN_IMAGE_REGEX = Regex("""!\[([^\]]*)\]\(([^)\s]+)(?:\s+"[^"]*")?\)""")
        val LINKED_IMAGE_BADGE_REGEX = Regex("""\[\s*!\[([^\]]*)\]\(([^)]+)\)\s*\]\([^)]+\)""")
        val MARKDOWN_LINK_REGEX = Regex("""\[([^\]]+)\]\(([^)]+)\)""")
        val HEADING_REGEX = Regex("""^\s{0,3}(#{1,6})\s+(.+?)\s*#*\s*$""")
        val TOP_BULLET_REGEX = Regex("""^\s{0,1}(?:[-*+\u2022]|\d+\.)\s+(.+)$""")
        val GITHUB_BLOB_REGEX = Regex("""(?i)^https?://(?:www\.)?github\.com/([^/]+)/([^/]+)/(?:blob|raw)/(.+)$""")
        val BARE_URL_REGEX = Regex("""(?i)\bhttps?://[^\s<>()\[\]"']+""")
        val FULL_CHANGELOG_LINE_REGEX = Regex("""(?im)^\s*\*{0,2}full\s+changelog\*{0,2}\s*:\s*https?://\S+.*$""")
        val PR_ATTRIBUTION_REGEX = Regex("""(?i)\s+by\s+@[A-Za-z0-9_.-]+\s+in\s+https?://github\.com/\S+""")
        val HORIZONTAL_RULE_REGEX = Regex("""^\s*(?:[-*_]\s*){3,}$""")
        val BLOCK_HTML_BREAK_REGEX = Regex("""(?is)<\s*(?:br\s*/?|/\s*(?:p|div|li|tr|h[1-6]|blockquote)|p\b[^>]*|div\b[^>]*)\s*>""")
        val ANY_HTML_TAG_REGEX = Regex("""(?is)<[^>]+>""")
        val HTML_ANCHOR_REGEX = Regex("""(?is)<\s*a\b[^>]*>(.*?)<\s*/\s*a\s*>""")
    }
}

/**
 * Watch Party WebSocket client matching Android's `SyncWebSocketClient` protocol.
 */
class DesktopSyncClient(
    private val gson: Gson,
    private val diagnostics: DesktopDiagnostics,
) {
    private var webSocket: WebSocket? = null
    private var okHttpClient: OkHttpClient? = null

    private val _syncEvents = MutableSharedFlow<SyncEvent>(extraBufferCapacity = 64)
    val syncEvents: SharedFlow<SyncEvent> = _syncEvents.asSharedFlow()

    private val _isConnected = MutableStateFlow(false)
    val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

    fun connect(roomId: String, token: String) {
        disconnect()

        val client = OkHttpClient.Builder()
            .pingInterval(30, TimeUnit.SECONDS)
            .build()
        okHttpClient = client

        val url = "$BASE_WS_URL/ws/sync/$roomId?token=$token"
        diagnostics.log("SYNC", "INFO", "Connecting Watch Party WebSocket: roomId=$roomId")

        val request = Request.Builder()
            .url(url)
            .build()

        webSocket = client.newWebSocket(
            request,
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    diagnostics.log("SYNC", "SUCCESS", "Watch Party connected to room $roomId")
                    _isConnected.value = true
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    runCatching {
                        val json = JsonParser.parseString(text).asJsonObject
                        val event = parseEvent(json)
                        if (event != null) {
                            _syncEvents.tryEmit(event)
                        }
                    }.onFailure { err ->
                        diagnostics.log("SYNC", "ERROR", "Error parsing sync message: ${err.message}")
                    }
                }

                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    _isConnected.value = false
                    webSocket.close(1000, null)
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    diagnostics.log("SYNC", "INFO", "Watch Party closed ($code): $reason")
                    _isConnected.value = false
                    _syncEvents.tryEmit(SyncEvent.Disconnected)
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    diagnostics.log("SYNC", "ERROR", "Watch Party socket failure: ${t.message}")
                    _isConnected.value = false
                    _syncEvents.tryEmit(SyncEvent.Disconnected)
                }
            },
        )
    }

    private fun parseEvent(json: JsonObject): SyncEvent? {
        val serverTime = json.get("server_time")?.takeIf { !it.isJsonNull }?.asLong ?: 0L
        return when (json.get("type")?.takeIf { !it.isJsonNull }?.asString) {
            "room_info" -> SyncEvent.RoomInfo(
                roomId = json.get("room_id")?.takeIf { !it.isJsonNull }?.asString.orEmpty(),
                fileId = json.get("file_id")?.takeIf { !it.isJsonNull }?.asString.orEmpty(),
                hostUsername = json.get("host_username")?.takeIf { !it.isJsonNull }?.asString.orEmpty(),
                members = json.getAsJsonArray("members")?.mapNotNull { el ->
                    val obj = el.takeIf { it.isJsonObject }?.asJsonObject ?: return@mapNotNull null
                    SyncMember(
                        userId = obj.get("user_id")?.takeIf { !it.isJsonNull }?.asInt ?: 0,
                        username = obj.get("username")?.takeIf { !it.isJsonNull }?.asString.orEmpty(),
                    )
                }.orEmpty(),
                memberCount = json.get("member_count")?.takeIf { !it.isJsonNull }?.asInt ?: 0,
            )
            "play" -> SyncEvent.Play(
                positionMs = json.get("position_ms")?.takeIf { !it.isJsonNull }?.asLong ?: 0L,
                fromUser = json.get("from_user")?.takeIf { !it.isJsonNull }?.asString.orEmpty(),
                serverTime = serverTime,
            )
            "pause" -> SyncEvent.Pause(
                positionMs = json.get("position_ms")?.takeIf { !it.isJsonNull }?.asLong ?: 0L,
                fromUser = json.get("from_user")?.takeIf { !it.isJsonNull }?.asString.orEmpty(),
                serverTime = serverTime,
            )
            "seek" -> SyncEvent.Seek(
                positionMs = json.get("position_ms")?.takeIf { !it.isJsonNull }?.asLong ?: 0L,
                fromUser = json.get("from_user")?.takeIf { !it.isJsonNull }?.asString.orEmpty(),
                serverTime = serverTime,
            )
            "user_joined" -> SyncEvent.UserJoined(
                username = json.get("username")?.takeIf { !it.isJsonNull }?.asString.orEmpty(),
                memberCount = json.get("member_count")?.takeIf { !it.isJsonNull }?.asInt ?: 0,
            )
            "user_left" -> SyncEvent.UserLeft(
                username = json.get("username")?.takeIf { !it.isJsonNull }?.asString.orEmpty(),
                memberCount = json.get("member_count")?.takeIf { !it.isJsonNull }?.asInt ?: 0,
            )
            "chat" -> SyncEvent.Chat(
                message = json.get("message")?.takeIf { !it.isJsonNull }?.asString.orEmpty(),
                fromUser = json.get("from_user")?.takeIf { !it.isJsonNull }?.asString.orEmpty(),
                timestamp = json.get("timestamp")?.takeIf { !it.isJsonNull }?.asString.orEmpty(),
            )
            "error" -> SyncEvent.Error(
                message = json.get("message")?.takeIf { !it.isJsonNull }?.asString ?: "Unknown error",
            )
            "room_closed" -> SyncEvent.RoomClosed
            else -> null
        }
    }

    fun sendPlay(positionMs: Long) {
        sendJson(mapOf("type" to "play", "position_ms" to positionMs))
    }

    fun sendPause(positionMs: Long) {
        sendJson(mapOf("type" to "pause", "position_ms" to positionMs))
    }

    fun sendSeek(positionMs: Long) {
        sendJson(mapOf("type" to "seek", "position_ms" to positionMs))
    }

    fun sendChat(message: String) {
        sendJson(mapOf("type" to "chat", "message" to message))
    }

    fun sendSyncPosition(positionMs: Long) {
        sendJson(mapOf("type" to "sync_position", "position_ms" to positionMs))
    }

    private fun sendJson(data: Map<String, Any>) {
        val jsonStr = gson.toJson(data)
        webSocket?.send(jsonStr)
    }

    fun disconnect() {
        _isConnected.value = false
        runCatching { webSocket?.close(1000, "User disconnected") }
        webSocket = null
        runCatching { okHttpClient?.dispatcher?.executorService?.shutdown() }
        okHttpClient = null
    }

    private companion object {
        const val BASE_WS_URL = "wss://your-backup.onrender.com"
    }
}
