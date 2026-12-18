package dev.roxy.kryptonplayer.core.data.repository

import dev.roxy.kryptonplayer.core.data.network.models.*
import dev.roxy.kryptonplayer.core.model.Video

interface TmdbRepository {
    suspend fun getPopularMovies(page: Int = 1): Result<List<TmdbMovie>>
    suspend fun getPopularTvShows(page: Int = 1): Result<List<TmdbTvShow>>
    suspend fun getTrendingMovies(page: Int = 1): Result<List<TmdbMovie>>
    suspend fun getTrendingTvShows(page: Int = 1): Result<List<TmdbTvShow>>
    suspend fun getPopularPeople(page: Int = 1): Result<List<TmdbPerson>>
    suspend fun getTrendingPeople(timeWindow: String = "day", page: Int = 1): Result<List<TmdbPerson>>
    suspend fun getBestOfSeries(page: Int = 1): Result<List<TmdbTvShow>>
    suspend fun getBestOfMovies(page: Int = 1): Result<List<TmdbMovie>>
    suspend fun getBestOfRegionalSeries(countryCode: String, page: Int = 1): Result<List<TmdbTvShow>>
    suspend fun getBestOfRegionalMovies(countryCode: String, page: Int = 1): Result<List<TmdbMovie>>
    suspend fun getBestOfCardEnrichment(
        tmdbId: Int,
        isTvShow: Boolean,
        countryCode: String
    ): Result<BestOfCardEnrichment>
    suspend fun discoverMovies(genreId: String, page: Int = 1): Result<List<TmdbMovie>>
    suspend fun searchMulti(query: String, page: Int = 1): Result<List<TmdbSearchResult>>
    suspend fun getMovieDetails(id: Int): Result<TmdbMovieDetails>
    suspend fun getTvShowDetails(id: Int): Result<TmdbTvShowDetails>
    suspend fun getPersonDetails(id: Int): Result<TmdbPersonDetails>
    suspend fun getTvSeasonDetails(tvId: Int, seasonNumber: Int): Result<TmdbTvSeasonDetails>
    suspend fun getCollectionDetails(collectionId: Int): Result<TmdbCollectionDetails>
    suspend fun getUpcomingMovies(page: Int = 1): Result<List<TmdbMovie>>
    suspend fun getTopRatedMovies(page: Int = 1): Result<List<TmdbMovie>>
    suspend fun getTopRatedTvShows(page: Int = 1): Result<List<TmdbTvShow>>
    suspend fun findMatchingLocalVideo(title: String, alternativeTitles: List<String> = emptyList()): Video?
    suspend fun findMatchingLocalEpisode(showTitle: String, season: Int, episode: Int, alternativeTitles: List<String> = emptyList()): Video?
    
    // IMDb-specific additional features
    suspend fun getParentsGuide(id: Int): Result<ImdbParentsGuideResponse>
    suspend fun getBoxOffice(id: Int): Result<ImdbBoxOffice>
    suspend fun getCertificates(id: Int): Result<List<ImdbCertificate>>
    suspend fun getImdbTitleExtras(
        tmdbId: Int,
        isTvShow: Boolean,
        title: String,
        releaseYear: String? = null,
        knownImdbId: String? = null
    ): Result<ImdbTitleExtras>
    suspend fun getTrivia(personId: Int): Result<List<ImdbTriviaItem>>
    suspend fun getRelationships(personId: Int): Result<List<ImdbRelationshipItem>>

    // Scene Stills & Frame-by-Frame features
    suspend fun getMediaStills(
        id: Int,
        isTvShow: Boolean,
        title: String,
        releaseYear: String?,
        imdbId: String? = null,
        tvdbId: Int? = null
    ): Result<List<MediaStill>>

    suspend fun getFancapsFrames(
        title: String,
        isTvShow: Boolean,
        season: Int = 1,
        page: Int = 1
    ): Result<FancapsPageResult>

    suspend fun setVideoCustomThumbnail(
        videoUri: String,
        imageUrl: String,
        context: android.content.Context
    ): Result<Boolean>

    suspend fun saveImageToFramesFolder(
        imageUrl: String,
        title: String,
        context: android.content.Context
    ): Result<String>

    suspend fun getReviews(id: Int, isTvShow: Boolean): Result<List<TmdbReview>>
}
