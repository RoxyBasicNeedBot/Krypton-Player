package dev.roxy.kryptonplayer.feature.videopicker.composables

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import dev.roxy.kryptonplayer.feature.videopicker.screens.mediapicker.ExploreItem
import androidx.compose.foundation.BorderStroke
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.roxy.kryptonplayer.core.data.network.models.TmdbCountry
import dev.roxy.kryptonplayer.core.data.network.models.TmdbReview
import dev.roxy.kryptonplayer.core.data.network.models.TmdbCrewMember
import java.util.Locale
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import kotlinx.coroutines.async
import kotlinx.coroutines.Job
import dev.roxy.kryptonplayer.core.data.network.models.ImdbAwardNominationsResponse
import dev.roxy.kryptonplayer.core.data.network.models.ImdbMetacritic
import dev.roxy.kryptonplayer.core.data.network.models.ImdbParentsGuideItem
import dev.roxy.kryptonplayer.core.data.network.models.ImdbParentsGuideResponse
import dev.roxy.kryptonplayer.core.data.network.models.ImdbBoxOffice
import dev.roxy.kryptonplayer.core.data.network.models.ImdbCertificate
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.palette.graphics.Palette
import coil3.compose.AsyncImage
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.roxy.kryptonplayer.core.data.repository.TmdbRepository
import dev.roxy.kryptonplayer.core.data.network.models.TmdbTvSeasonBrief
import dev.roxy.kryptonplayer.core.data.network.models.TmdbEpisode
import dev.roxy.kryptonplayer.core.data.network.models.TmdbWatchProviderCountry
import dev.roxy.kryptonplayer.core.data.network.models.TmdbCompany
import dev.roxy.kryptonplayer.core.data.network.models.MediaStill
import dev.roxy.kryptonplayer.core.data.network.models.StillSource
import dev.roxy.kryptonplayer.core.data.network.models.FancapsScrubState
import android.widget.Toast
import android.content.Context
import dev.roxy.kryptonplayer.core.model.Video
import dev.roxy.kryptonplayer.core.ui.theme.NextColors
import dev.roxy.kryptonplayer.core.ui.theme.PlayerBackgroundColorUtils
import dev.roxy.kryptonplayer.core.ui.theme.ForceDarkContent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

@HiltViewModel
class MovieDetailViewModel @Inject constructor(
    private val tmdbRepository: TmdbRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow<MovieDetailUiState>(MovieDetailUiState.Loading)
    val uiState = _uiState.asStateFlow()

    private val _matchingVideo = MutableStateFlow<Video?>(null)
    val matchingVideo = _matchingVideo.asStateFlow()

    private val _activeSeasonEpisodes = MutableStateFlow<List<TmdbEpisode>?>(null)
    val activeSeasonEpisodes = _activeSeasonEpisodes.asStateFlow()

    private val _seasonLoading = MutableStateFlow(false)
    val seasonLoading = _seasonLoading.asStateFlow()

    private val _seasonEpisodesMatch = MutableStateFlow<Map<Int, Video?>>(emptyMap())
    val seasonEpisodesMatch = _seasonEpisodesMatch.asStateFlow()

    private val _mediaStills = MutableStateFlow<List<MediaStill>>(emptyList())
    val mediaStills = _mediaStills.asStateFlow()

    private val _stillsLoading = MutableStateFlow(false)
    val stillsLoading = _stillsLoading.asStateFlow()

    private val _fancapsScrubState = MutableStateFlow(FancapsScrubState())
    val fancapsScrubState = _fancapsScrubState.asStateFlow()

    private val movieCache = mutableMapOf<Pair<Int, Boolean>, MovieDetailUiState.Success>()
    private val stillsCache = mutableMapOf<Pair<Int, Boolean>, List<MediaStill>>()
    private var activeLoadKey: Pair<Int, Boolean>? = null
    private var imdbExtrasJob: Job? = null
    private var stillsJob: Job? = null

    fun loadDetails(id: Int, isTvShow: Boolean) {
        val cacheKey = id to isTvShow
        activeLoadKey = cacheKey
        imdbExtrasJob?.cancel()
        stillsJob?.cancel()
        _stillsLoading.value = false

        val cached = movieCache[cacheKey]
        if (cached != null) {
            _uiState.value = cached
            val cachedStills = stillsCache[cacheKey].orEmpty()
            _mediaStills.value = cachedStills
            viewModelScope.launch {
                _matchingVideo.value = tmdbRepository.findMatchingLocalVideo(cached.data.title, cached.data.alternativeTitles)
            }
            if (cachedStills.isEmpty()) {
                loadStills(
                    id = id,
                    isTvShow = isTvShow,
                    title = cached.data.title,
                    releaseYear = cached.data.releaseDate?.take(4),
                    imdbId = cached.data.imdbId,
                    tvdbId = cached.data.tvdbId
                )
            }
            if (cached.data.isLoadingImdbExtras || (cached.data.imdbId == null && cached.data.parentsGuide == null && cached.data.awardNominations == null)) {
                fetchAndMergeImdbExtras(cacheKey, cached.data, cached.data.imdbId)
            }
            return
        }

        _mediaStills.value = emptyList()

        viewModelScope.launch {
            _uiState.value = MovieDetailUiState.Loading
            _matchingVideo.value = null
            _activeSeasonEpisodes.value = null
            _seasonEpisodesMatch.value = emptyMap()

            var resolvedKnownImdbId: String? = null
            var resolvedKnownTvdbId: Int? = null

            val result = if (isTvShow) {
                tmdbRepository.getTvShowDetails(id).map { details ->
                    resolvedKnownImdbId = details.external_ids?.imdb_id?.takeIf { it.startsWith("tt", ignoreCase = true) }
                    resolvedKnownTvdbId = details.external_ids?.tvdb_id?.takeIf { it > 0 }
                    val resolvedCert = details.content_ratings?.results
                        ?.firstOrNull { it.iso_3166_1.equals("US", ignoreCase = true) }?.rating
                        ?: details.content_ratings?.results?.firstOrNull { it.rating.isNotBlank() }?.rating
                    
                    val creatorName = details.credits?.crew?.firstOrNull {
                        it.job?.equals("Director", ignoreCase = true) == true ||
                        it.job?.equals("Executive Producer", ignoreCase = true) == true ||
                        it.job?.equals("Creator", ignoreCase = true) == true
                    }?.name

                    val recs = (details.recommendations?.results ?: emptyList()).map {
                        dev.roxy.kryptonplayer.feature.videopicker.screens.mediapicker.ExploreItem.TvShowItem(
                            it.id, it.name, it.poster_path, it.vote_average, it.first_air_date, it.backdrop_path, it.overview
                        )
                    }
                    val similar = (details.similar?.results ?: emptyList()).map {
                        dev.roxy.kryptonplayer.feature.videopicker.screens.mediapicker.ExploreItem.TvShowItem(
                            it.id, it.name, it.poster_path, it.vote_average, it.first_air_date, it.backdrop_path, it.overview
                        )
                    }

                    val resolvedLogo = details.images?.logos
                        ?.firstOrNull { it.iso_639_1?.equals("en", ignoreCase = true) == true }?.file_path
                        ?: details.images?.logos?.firstOrNull { it.iso_639_1.isNullOrBlank() }?.file_path
                        ?: details.images?.logos?.firstOrNull()?.file_path

                    val altTitles = details.alternative_titles?.allTitles ?: emptyList()

                    val posterImgs = details.images?.posters?.map { it.file_path } ?: emptyList()
                    val backdropImgs = details.images?.backdrops?.map { it.file_path } ?: emptyList()
                    val reviewsList = details.reviews?.results ?: emptyList()
                    val crewList = details.credits?.crew ?: emptyList()

                    MovieDetailData(
                        id = details.id,
                        title = details.name,
                        overview = details.overview,
                        posterPath = details.poster_path,
                        backdropPath = details.backdrop_path,
                        rating = details.vote_average,
                        releaseDate = details.first_air_date,
                        runtime = details.episode_run_time?.firstOrNull() ?: 0,
                        genres = details.genres?.map { it.name } ?: emptyList(),
                        cast = details.credits?.cast?.map { CastMemberData(it.id, it.name, it.character, it.profile_path) } ?: emptyList(),
                        trailerKey = details.videos?.results?.firstOrNull { it.type.lowercase() == "trailer" }?.key,
                        backdropImages = backdropImgs,
                        posterImages = posterImgs,
                        certification = resolvedCert,
                        director = creatorName,
                        recommendations = recs,
                        similar = similar,
                        logoPath = resolvedLogo,
                        alternativeTitles = altTitles,
                        watchProviders = details.watch_providers?.results,
                        seasons = details.seasons ?: emptyList(),
                        studios = details.production_companies ?: emptyList(),
                        networks = details.networks ?: emptyList(),
                        collectionParts = emptyList(),
                        collectionName = null,
                        imdbId = resolvedKnownImdbId,
                        tvdbId = resolvedKnownTvdbId,
                        isLoadingImdbExtras = true,
                        tagline = details.tagline,
                        status = details.status,
                        originalLanguage = details.original_language,
                        originalTitle = details.original_name,
                        budget = 0L,
                        revenue = 0L,
                        productionCountries = details.production_countries ?: emptyList(),
                        reviews = reviewsList,
                        crew = crewList
                    )
                }
            } else {
                val movieDetailsResult = tmdbRepository.getMovieDetails(id)
                if (movieDetailsResult.isSuccess) {
                    val details = movieDetailsResult.getOrThrow()
                    resolvedKnownImdbId = details.imdb_id?.takeIf { it.startsWith("tt", ignoreCase = true) }
                        ?: details.external_ids?.imdb_id?.takeIf { it.startsWith("tt", ignoreCase = true) }

                    val resolvedCert = details.release_dates?.results
                        ?.firstOrNull { it.iso_3166_1.equals("US", ignoreCase = true) }
                        ?.release_dates?.firstOrNull { it.certification.isNotBlank() }?.certification
                        ?: details.release_dates?.results
                            ?.firstOrNull { it.release_dates?.any { it.certification.isNotBlank() } == true }
                            ?.release_dates?.firstOrNull { it.certification.isNotBlank() }?.certification

                    val directorName = details.credits?.crew?.firstOrNull {
                        it.job?.equals("Director", ignoreCase = true) == true
                    }?.name

                    val recs = (details.recommendations?.results ?: emptyList()).map {
                        dev.roxy.kryptonplayer.feature.videopicker.screens.mediapicker.ExploreItem.MovieItem(
                            it.id, it.title, it.poster_path, it.vote_average, it.release_date, it.backdrop_path, it.overview
                        )
                    }
                    val similar = (details.similar?.results ?: emptyList()).map {
                        dev.roxy.kryptonplayer.feature.videopicker.screens.mediapicker.ExploreItem.MovieItem(
                            it.id, it.title, it.poster_path, it.vote_average, it.release_date, it.backdrop_path, it.overview
                        )
                    }

                    val resolvedLogo = details.images?.logos
                        ?.firstOrNull { it.iso_639_1?.equals("en", ignoreCase = true) == true }?.file_path
                        ?: details.images?.logos?.firstOrNull { it.iso_639_1.isNullOrBlank() }?.file_path
                        ?: details.images?.logos?.firstOrNull()?.file_path

                    val altTitles = details.alternative_titles?.allTitles ?: emptyList()

                    val belongsToCollection = details.belongs_to_collection
                    val collectionParts = if (belongsToCollection != null) {
                        tmdbRepository.getCollectionDetails(belongsToCollection.id).getOrNull()?.parts?.map {
                            dev.roxy.kryptonplayer.feature.videopicker.screens.mediapicker.ExploreItem.MovieItem(
                                id = it.id,
                                title = it.title,
                                posterPath = it.poster_path,
                                rating = it.vote_average,
                                releaseDate = it.release_date,
                                backdropPath = it.backdrop_path,
                                overview = it.overview
                            )
                        } ?: emptyList()
                    } else {
                        emptyList()
                    }

                    val posterImgs = details.images?.posters?.map { it.file_path } ?: emptyList()
                    val backdropImgs = details.images?.backdrops?.map { it.file_path } ?: emptyList()
                    val reviewsList = details.reviews?.results ?: emptyList()
                    val crewList = details.credits?.crew ?: emptyList()

                    val data = MovieDetailData(
                        id = details.id,
                        title = details.title,
                        overview = details.overview,
                        posterPath = details.poster_path,
                        backdropPath = details.backdrop_path,
                        rating = details.vote_average,
                        releaseDate = details.release_date,
                        runtime = details.runtime ?: 0,
                        genres = details.genres?.map { it.name } ?: emptyList(),
                        cast = details.credits?.cast?.map { CastMemberData(it.id, it.name, it.character, it.profile_path) } ?: emptyList(),
                        trailerKey = details.videos?.results?.firstOrNull { it.type.lowercase() == "trailer" }?.key,
                        backdropImages = backdropImgs,
                        posterImages = posterImgs,
                        certification = resolvedCert,
                        director = directorName,
                        recommendations = recs,
                        similar = similar,
                        logoPath = resolvedLogo,
                        alternativeTitles = altTitles,
                        watchProviders = details.watch_providers?.results,
                        seasons = emptyList(),
                        studios = details.production_companies ?: emptyList(),
                        networks = emptyList(),
                        collectionParts = collectionParts,
                        collectionName = details.belongs_to_collection?.name,
                        imdbId = resolvedKnownImdbId,
                        isLoadingImdbExtras = true,
                        tagline = details.tagline,
                        status = details.status,
                        originalLanguage = details.original_language,
                        originalTitle = details.original_title,
                        budget = details.budget ?: 0L,
                        revenue = details.revenue ?: 0L,
                        productionCountries = details.production_countries ?: emptyList(),
                        reviews = reviewsList,
                        crew = crewList
                    )
                    Result.success(data)
                } else {
                    Result.failure(movieDetailsResult.exceptionOrNull() ?: Exception("Failed to load details"))
                }
            }

            result.onSuccess { data ->
                if (activeLoadKey != cacheKey) return@onSuccess
                val successState = MovieDetailUiState.Success(data)
                movieCache[cacheKey] = successState
                _uiState.value = successState
                _matchingVideo.value = tmdbRepository.findMatchingLocalVideo(data.title, data.alternativeTitles)
                loadStills(id, isTvShow, data.title, data.releaseDate?.take(4), resolvedKnownImdbId, resolvedKnownTvdbId)
                fetchAndMergeImdbExtras(cacheKey, data, resolvedKnownImdbId)
            }.onFailure { error ->
                if (activeLoadKey != cacheKey) return@onFailure
                _uiState.value = MovieDetailUiState.Error(error.localizedMessage ?: "Failed to load details")
            }
        }
    }

    private fun fetchAndMergeImdbExtras(
        cacheKey: Pair<Int, Boolean>,
        baseData: MovieDetailData,
        knownImdbId: String?
    ) {
        val (id, isTvShow) = cacheKey
        imdbExtrasJob?.cancel()
        imdbExtrasJob = viewModelScope.launch {
            val extras = tmdbRepository.getImdbTitleExtras(
                tmdbId = id,
                isTvShow = isTvShow,
                title = baseData.title,
                releaseYear = baseData.releaseDate?.take(4),
                knownImdbId = knownImdbId
            ).getOrNull()

            val currentData = (movieCache[cacheKey]?.data) ?: baseData
            val updatedData = currentData.copy(
                imdbId = extras?.imdbId ?: currentData.imdbId,
                imdbRating = extras?.imdbTitle?.rating?.aggregateRating ?: currentData.imdbRating,
                imdbVoteCount = extras?.imdbTitle?.rating?.voteCount ?: currentData.imdbVoteCount,
                metacritic = extras?.imdbTitle?.metacritic ?: currentData.metacritic,
                awardNominations = extras?.awardNominations ?: currentData.awardNominations,
                parentsGuide = extras?.parentsGuide ?: currentData.parentsGuide,
                boxOffice = extras?.boxOffice ?: currentData.boxOffice,
                certificates = extras?.certificates?.takeIf { it.isNotEmpty() } ?: currentData.certificates,
                criticOutlets = extras?.criticOutlets?.takeIf { it.isNotEmpty() } ?: currentData.criticOutlets,
                criticReviewsCount = extras?.criticReviewsCount?.takeIf { it > 0 } ?: currentData.criticReviewsCount,
                isLoadingImdbExtras = false
            )
            val updatedState = MovieDetailUiState.Success(updatedData)
            movieCache[cacheKey] = updatedState
            if (activeLoadKey == cacheKey) {
                _uiState.value = updatedState
            }
        }
    }

    fun loadStills(
        id: Int,
        isTvShow: Boolean,
        title: String,
        releaseYear: String?,
        imdbId: String? = null,
        tvdbId: Int? = null
    ) {
        val targetKey = id to isTvShow
        stillsJob?.cancel()
        stillsJob = viewModelScope.launch {
            _stillsLoading.value = true
            val result = tmdbRepository.getMediaStills(id, isTvShow, title, releaseYear, imdbId, tvdbId)
            if (result.isSuccess) {
                val list = result.getOrDefault(emptyList())
                stillsCache[targetKey] = list
                if (activeLoadKey == targetKey) {
                    _mediaStills.value = list
                    val fancapsSample = list.filter { it.source == StillSource.FANCAPS }
                    if (fancapsSample.isNotEmpty()) {
                        _fancapsScrubState.update {
                            it.copy(
                                loadedFrames = fancapsSample,
                                totalEstimatedFrames = (fancapsSample.size * 20).coerceAtLeast(100)
                            )
                        }
                    }
                }
            }
            if (activeLoadKey == targetKey) {
                _stillsLoading.value = false
            }
        }
    }

    fun scrubFancaps(percentage: Float, title: String, isTvShow: Boolean) {
        viewModelScope.launch {
            val currentTotalPages = _fancapsScrubState.value.totalPages.coerceAtLeast(1)
            val targetPage = (1 + ((currentTotalPages - 1) * percentage)).toInt().coerceIn(1, currentTotalPages)
            _fancapsScrubState.update { it.copy(scrubPercentage = percentage, isLoading = true) }
            val pageRes = tmdbRepository.getFancapsFrames(title, isTvShow, page = targetPage).getOrNull()
            if (pageRes != null) {
                val mappedFrames = pageRes.frames.map { frame ->
                    MediaStill(
                        id = "fancaps_${frame.frameId}",
                        thumbnailUrl = frame.thumbnailUrl,
                        fullUrl = frame.fullUrl,
                        source = StillSource.FANCAPS,
                        width = 1920,
                        height = 1080,
                        caption = "Frame #${frame.frameId}",
                        frameNumber = frame.frameId.toIntOrNull()
                    )
                }
                _fancapsScrubState.update {
                    it.copy(
                        currentPage = pageRes.currentPage,
                        totalPages = pageRes.totalPages,
                        totalEstimatedFrames = pageRes.totalPages * 38,
                        loadedFrames = mappedFrames,
                        isLoading = false
                    )
                }
            } else {
                _fancapsScrubState.update { it.copy(isLoading = false) }
            }
        }
    }

    fun loadFancapsPage(page: Int, title: String, isTvShow: Boolean) {
        viewModelScope.launch {
            _fancapsScrubState.update { it.copy(isLoading = true) }
            val pageRes = tmdbRepository.getFancapsFrames(title, isTvShow, page = page).getOrNull()
            if (pageRes != null) {
                val mappedFrames = pageRes.frames.map { frame ->
                    MediaStill(
                        id = "fancaps_${frame.frameId}",
                        thumbnailUrl = frame.thumbnailUrl,
                        fullUrl = frame.fullUrl,
                        source = StillSource.FANCAPS,
                        width = 1920,
                        height = 1080,
                        caption = "Frame #${frame.frameId}",
                        frameNumber = frame.frameId.toIntOrNull()
                    )
                }
                val totalP = pageRes.totalPages.coerceAtLeast(1)
                _fancapsScrubState.update {
                    it.copy(
                        currentPage = pageRes.currentPage,
                        totalPages = totalP,
                        totalEstimatedFrames = totalP * 38,
                        scrubPercentage = (pageRes.currentPage - 1).toFloat() / totalP.toFloat(),
                        loadedFrames = mappedFrames,
                        isLoading = false
                    )
                }
            } else {
                _fancapsScrubState.update { it.copy(isLoading = false) }
            }
        }
    }

    fun setCustomThumbnail(still: MediaStill, context: Context) {
        viewModelScope.launch {
            val video = _matchingVideo.value
            if (video != null) {
                val success = tmdbRepository.setVideoCustomThumbnail(video.uriString, still.fullUrl, context).getOrDefault(false)
                if (success) {
                    Toast.makeText(context, "Thumbnail updated for ${video.displayName}!", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(context, "Failed to update thumbnail", Toast.LENGTH_SHORT).show()
                }
            } else {
                val success = tmdbRepository.setVideoCustomThumbnail("general_${still.id}", still.fullUrl, context).getOrDefault(false)
                Toast.makeText(context, "Saved as ready thumbnail!", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun saveFrameToDevice(still: MediaStill, title: String, context: Context) {
        viewModelScope.launch {
            Toast.makeText(context, "Saving frame to Pictures/KryptonPlayer/Frames...", Toast.LENGTH_SHORT).show()
            val result = tmdbRepository.saveImageToFramesFolder(still.fullUrl, title, context)
            if (result.isSuccess) {
                Toast.makeText(context, "Saved to Pictures/KryptonPlayer/Frames!", Toast.LENGTH_LONG).show()
            } else {
                Toast.makeText(context, "Failed to save frame: ${result.exceptionOrNull()?.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun loadSeasonDetails(tvId: Int, seasonNumber: Int, showTitle: String, alternativeTitles: List<String>) {
        viewModelScope.launch {
            _seasonLoading.value = true
            _activeSeasonEpisodes.value = null
            _seasonEpisodesMatch.value = emptyMap()

            tmdbRepository.getTvSeasonDetails(tvId, seasonNumber).onSuccess { details ->
                val episodes = details.episodes ?: emptyList()
                _activeSeasonEpisodes.value = episodes
                _seasonLoading.value = false

                // Scan local episodes in background
                val matches = mutableMapOf<Int, Video?>()
                episodes.forEach { episode ->
                    val matchedVideo = tmdbRepository.findMatchingLocalEpisode(
                        showTitle = showTitle,
                        season = seasonNumber,
                        episode = episode.episode_number,
                        alternativeTitles = alternativeTitles
                    )
                    matches[episode.episode_number] = matchedVideo
                }
                _seasonEpisodesMatch.value = matches
            }.onFailure {
                _seasonLoading.value = false
            }
        }
    }
}

sealed interface MovieDetailUiState {
    object Loading : MovieDetailUiState
    data class Success(val data: MovieDetailData) : MovieDetailUiState
    data class Error(val message: String) : MovieDetailUiState
}

data class MovieDetailData(
    val id: Int,
    val title: String,
    val overview: String?,
    val posterPath: String?,
    val backdropPath: String?,
    val rating: Double,
    val releaseDate: String?,
    val runtime: Int,
    val genres: List<String>,
    val cast: List<CastMemberData>,
    val trailerKey: String?,
    val backdropImages: List<String> = emptyList(),
    val certification: String? = null,
    val director: String? = null,
    val recommendations: List<dev.roxy.kryptonplayer.feature.videopicker.screens.mediapicker.ExploreItem> = emptyList(),
    val logoPath: String? = null,
    val alternativeTitles: List<String> = emptyList(),
    val watchProviders: Map<String, TmdbWatchProviderCountry>? = null,
    val seasons: List<TmdbTvSeasonBrief> = emptyList(),
    val studios: List<TmdbCompany> = emptyList(),
    val networks: List<TmdbCompany> = emptyList(),
    val collectionParts: List<dev.roxy.kryptonplayer.feature.videopicker.screens.mediapicker.ExploreItem> = emptyList(),
    val collectionName: String? = null,
    val imdbId: String? = null,
    val tvdbId: Int? = null,
    val imdbRating: Double? = null,
    val imdbVoteCount: Int? = null,
    val metacritic: ImdbMetacritic? = null,
    val awardNominations: ImdbAwardNominationsResponse? = null,
    val isLoadingImdbExtras: Boolean = false,
    val parentsGuide: ImdbParentsGuideResponse? = null,
    val boxOffice: ImdbBoxOffice? = null,
    val certificates: List<ImdbCertificate>? = null,
    val criticOutlets: List<String> = emptyList(),
    val criticReviewsCount: Int = 0,
    val posterImages: List<String> = emptyList(),
    val similar: List<dev.roxy.kryptonplayer.feature.videopicker.screens.mediapicker.ExploreItem> = emptyList(),
    val tagline: String? = null,
    val status: String? = null,
    val originalLanguage: String? = null,
    val originalTitle: String? = null,
    val budget: Long = 0L,
    val revenue: Long = 0L,
    val productionCountries: List<TmdbCountry> = emptyList(),
    val reviews: List<TmdbReview> = emptyList(),
    val crew: List<TmdbCrewMember> = emptyList()
)

data class CastMemberData(
    val id: Int,
    val name: String,
    val character: String?,
    val profilePath: String?
)

@Composable
fun rememberMeshGradientColors(imageUrl: String?): List<Color> {
    val context = LocalContext.current
    val surfaceColor = MaterialTheme.colorScheme.surface
    val fallbackColors = listOf(
        MaterialTheme.colorScheme.surfaceVariant,
        MaterialTheme.colorScheme.secondaryContainer,
        MaterialTheme.colorScheme.tertiaryContainer
    )
    var colors by remember(imageUrl) { mutableStateOf(fallbackColors) }

    LaunchedEffect(imageUrl) {
        if (imageUrl == null) {
            colors = fallbackColors
            return@LaunchedEffect
        }
        val request = ImageRequest.Builder(context)
            .data(imageUrl)
            .allowHardware(false) // required for Palette extraction
            .build()

        val result = runCatching { context.imageLoader.execute(request) }.getOrNull()
        if (result is SuccessResult) {
            val bitmap = result.image.toBitmap()
            val palette = withContext(Dispatchers.Default) {
                Palette.from(bitmap).maximumColorCount(16).generate()
            }
            val dominant = palette.dominantSwatch?.rgb?.let { Color(it) } ?: Color(palette.getDominantColor(surfaceColor.toArgb()))
            val darkMuted = palette.darkMutedSwatch?.rgb?.let { Color(it) } ?: Color(palette.getDarkMutedColor(surfaceColor.toArgb()))
            val lightMuted = palette.mutedSwatch?.rgb?.let { Color(it) } ?: Color(palette.getLightMutedColor(surfaceColor.toArgb()))
            colors = PlayerBackgroundColorUtils.buildMeshGradientColors(
                baseColors = listOf(dominant, darkMuted, lightMuted),
                fallbackSurface = surfaceColor
            )
        }
    }

    return colors.map { color ->
        animateColorAsState(
            targetValue = color,
            animationSpec = spring(stiffness = Spring.StiffnessLow),
            label = "gradientColor"
        ).value
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MovieDetailDialog(
    movieId: Int,
    isTvShow: Boolean,
    onDismiss: () -> Unit,
    onPlayVideo: (Video) -> Unit,
    onActorClick: (Int) -> Unit,
    onMovieClick: (Int, Boolean) -> Unit,
    viewModel: MovieDetailViewModel = hiltViewModel()
) {
    LaunchedEffect(movieId, isTvShow) {
        viewModel.loadDetails(movieId, isTvShow)
    }

    val uiState by viewModel.uiState.collectAsState()
    val matchingVideo by viewModel.matchingVideo.collectAsState()
    val context = LocalContext.current

    var selectedSeasonNumber by remember { mutableStateOf<Int?>(null) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        ForceDarkContent {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background
            ) {
            when (val state = uiState) {
                MovieDetailUiState.Loading -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .statusBarsPadding()
                            .navigationBarsPadding(),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                }
                is MovieDetailUiState.Error -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .statusBarsPadding()
                            .navigationBarsPadding()
                            .padding(24.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(state.message, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.error)
                        Spacer(modifier = Modifier.height(16.dp))
                        Button(onClick = onDismiss) {
                            Text("Close")
                        }
                    }
                }
                is MovieDetailUiState.Success -> {
                    val data = state.data
                    val posterUrl = data.posterPath?.let { dev.roxy.kryptonplayer.core.data.network.NetworkConfig.tmdbImageUrl("w500", it) }
                    val backdropUrl = data.backdropPath?.let { dev.roxy.kryptonplayer.core.data.network.NetworkConfig.tmdbImageUrl("w780", it) }
                    val gradientColors = rememberMeshGradientColors(posterUrl)

                    LaunchedEffect(data.seasons) {
                        if (isTvShow && selectedSeasonNumber == null && data.seasons.isNotEmpty()) {
                            val firstSeasonNum = data.seasons.first().season_number
                            selectedSeasonNumber = firstSeasonNum
                        }
                    }

                    LaunchedEffect(selectedSeasonNumber) {
                        val seasonNum = selectedSeasonNumber
                        if (isTvShow && seasonNum != null) {
                            viewModel.loadSeasonDetails(
                                tvId = data.id,
                                seasonNumber = seasonNum,
                                showTitle = data.title,
                                alternativeTitles = data.alternativeTitles
                            )
                        }
                    }

                    var showCommentsDialog by remember { mutableStateOf(false) }
                    var showAllAwardsDialog by remember { mutableStateOf(false) }
                    var showAllParentsGuideDialog by remember { mutableStateOf(false) }
                    var showMoreOptionsSheet by remember { mutableStateOf(false) }
                    var showInAppTrailer by remember { mutableStateOf(false) }
                    var showPostersGallerySheet by remember { mutableStateOf(false) }
                    var showBackdropsGallerySheet by remember { mutableStateOf(false) }
                    var lightboxStills by remember { mutableStateOf<List<MediaStill>?>(null) }
                    var lightboxInitialIndex by remember { mutableIntStateOf(0) }
                    var selectedActorId by remember { mutableStateOf<Int?>(null) }
                    var selectedMediaTab by remember { mutableIntStateOf(0) }
                    val mediaStills by viewModel.mediaStills.collectAsState()
                    val stillsLoading by viewModel.stillsLoading.collectAsState()
                    val fancapsScrubState by viewModel.fancapsScrubState.collectAsState()
                    val effectivePosters = remember(data.posterImages, data.posterPath) {
                        val list = if (data.posterImages.isNotEmpty()) {
                            data.posterImages
                        } else {
                            listOfNotNull(data.posterPath)
                        }
                        list.distinct()
                    }
                    val posterStills = remember(effectivePosters, mediaStills, data.title) {
                        val tmdbPosters = effectivePosters.mapIndexed { index, path ->
                            val isFullUrl = path.startsWith("http://") || path.startsWith("https://")
                            val fullUrl = if (isFullUrl) path else dev.roxy.kryptonplayer.core.data.network.NetworkConfig.tmdbImageUrl("original", path)
                            val thumbUrl = if (isFullUrl) path else dev.roxy.kryptonplayer.core.data.network.NetworkConfig.tmdbImageUrl("w500", path)
                            MediaStill(
                                id = "poster_$index",
                                thumbnailUrl = thumbUrl,
                                fullUrl = fullUrl,
                                source = StillSource.TMDB,
                                caption = "${data.title} • Poster #${index + 1}",
                                mediaKind = "poster"
                            )
                        }
                        val fanartPosters = mediaStills.filter {
                            it.source == StillSource.FANART && it.mediaKind == "poster"
                        }
                        (tmdbPosters + fanartPosters).distinctBy { it.fullUrl }
                    }

                    val effectiveBackdrops = remember(data.backdropImages, data.backdropPath) {
                        val list = if (data.backdropImages.isNotEmpty()) {
                            data.backdropImages
                        } else {
                            listOfNotNull(data.backdropPath)
                        }
                        list.distinct()
                    }
                    val backdropStills = remember(effectiveBackdrops, mediaStills, data.title) {
                        val tmdbBackdrops = effectiveBackdrops.mapIndexed { index, path ->
                            val isFullUrl = path.startsWith("http://") || path.startsWith("https://")
                            val fullUrl = if (isFullUrl) path else dev.roxy.kryptonplayer.core.data.network.NetworkConfig.tmdbImageUrl("original", path)
                            val thumbUrl = if (isFullUrl) path else dev.roxy.kryptonplayer.core.data.network.NetworkConfig.tmdbImageUrl("w780", path)
                            MediaStill(
                                id = "backdrop_$index",
                                thumbnailUrl = thumbUrl,
                                fullUrl = fullUrl,
                                source = StillSource.TMDB,
                                caption = "${data.title} • Backdrop #${index + 1}",
                                mediaKind = "backdrop"
                            )
                        }
                        val fanartBackdrops = mediaStills.filter {
                            it.source == StillSource.FANART && (it.mediaKind == "backdrop" || it.mediaKind == "thumb")
                        }
                        (tmdbBackdrops + fanartBackdrops).distinctBy { it.fullUrl }
                    }

                    val effectiveStills = remember(mediaStills, backdropStills) {
                        (mediaStills + backdropStills).distinctBy { it.fullUrl }
                    }
                    val effectiveReviews = data.reviews

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0xFF0E0F14))
                    ) {
                        // Blurred ambient aura backdrop
                        val ambientModel = backdropUrl ?: posterUrl
                        if (ambientModel != null) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(520.dp)
                            ) {
                                AsyncImage(
                                    model = ambientModel,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .blur(50.dp)
                                )

                                // Gradient fade overlay to pure dark within the aura container
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(
                                            Brush.verticalGradient(
                                                colorStops = arrayOf(
                                                    0.0f to Color(0xFF0E0F14).copy(alpha = 0.35f),
                                                    0.45f to Color(0xFF0E0F14).copy(alpha = 0.82f),
                                                    0.85f to Color(0xFF0E0F14).copy(alpha = 0.98f),
                                                    1.0f to Color(0xFF0E0F14)
                                                )
                                            )
                                        )
                                )
                            }
                        }

                        // Scrollable content
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                        ) {
                            // Top App Bar with Circular Back and Share buttons
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .statusBarsPadding()
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(
                                    onClick = onDismiss,
                                    modifier = Modifier
                                        .size(42.dp)
                                        .background(Color.White.copy(alpha = 0.12f), CircleShape)
                                        .border(1.dp, Color.White.copy(alpha = 0.15f), CircleShape)
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                        contentDescription = "Back",
                                        tint = Color.White,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }

                                Box {
                                    IconButton(
                                        onClick = { showMoreOptionsSheet = true },
                                        modifier = Modifier
                                            .size(42.dp)
                                            .background(Color.White.copy(alpha = 0.12f), CircleShape)
                                            .border(1.dp, Color.White.copy(alpha = 0.15f), CircleShape)
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                            contentDescription = "Options",
                                            tint = Color.White,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }

                                    DropdownMenu(
                                        expanded = showMoreOptionsSheet,
                                        onDismissRequest = { showMoreOptionsSheet = false },
                                        modifier = Modifier.background(Color(0xFF1E2028))
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text("Open in TMDB", color = Color.White) },
                                            onClick = {
                                                showMoreOptionsSheet = false
                                                val url = if (isTvShow) "https://www.themoviedb.org/tv/${data.id}" else "https://www.themoviedb.org/movie/${data.id}"
                                                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                                            },
                                            leadingIcon = {
                                                Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, tint = Color.White)
                                            }
                                        )
                                        if (!data.imdbId.isNullOrBlank()) {
                                            DropdownMenuItem(
                                                text = { Text("Open on IMDb", color = Color(0xFFF5C518)) },
                                                onClick = {
                                                    showMoreOptionsSheet = false
                                                    val url = "https://www.imdb.com/title/${data.imdbId}/"
                                                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                                                },
                                                leadingIcon = {
                                                    Icon(Icons.Rounded.Star, contentDescription = null, tint = Color(0xFFF5C518))
                                                }
                                            )
                                        }
                                        if (data.trailerKey != null) {
                                            DropdownMenuItem(
                                                text = { Text("Watch Trailer", color = Color.White) },
                                                onClick = {
                                                    showMoreOptionsSheet = false
                                                    showInAppTrailer = true
                                                },
                                                leadingIcon = {
                                                    Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = Color.White)
                                                }
                                            )
                                        }
                                        DropdownMenuItem(
                                            text = { Text("Share", color = Color.White) },
                                            onClick = {
                                                showMoreOptionsSheet = false
                                                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                                    type = "text/plain"
                                                    val url = if (isTvShow) "https://www.themoviedb.org/tv/${data.id}" else "https://www.themoviedb.org/movie/${data.id}"
                                                    putExtra(Intent.EXTRA_TEXT, "${data.title}: $url")
                                                }
                                                context.startActivity(Intent.createChooser(shareIntent, "Share"))
                                            },
                                            leadingIcon = {
                                                Icon(Icons.Rounded.Share, contentDescription = null, tint = Color.White)
                                            }
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(8.dp))

                            // Centered squircle poster card with play badge
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                val fullOriginalPoster = data.posterPath?.let { dev.roxy.kryptonplayer.core.data.network.NetworkConfig.tmdbImageUrl("original", it) } ?: posterUrl
                                Surface(
                                    shape = RoundedCornerShape(22.dp),
                                    border = BorderStroke(1.5.dp, Color.White.copy(alpha = 0.22f)),
                                    shadowElevation = 18.dp,
                                    color = Color(0xFF1B1D25),
                                    modifier = Modifier
                                        .width(165.dp)
                                        .height(245.dp)
                                        .clickable {
                                            if (posterStills.isNotEmpty()) {
                                                val targetIdx = posterStills.indexOfFirst {
                                                    it.fullUrl == fullOriginalPoster || it.thumbnailUrl == fullOriginalPoster
                                                }.coerceAtLeast(0)
                                                lightboxStills = posterStills
                                                lightboxInitialIndex = targetIdx
                                            } else if (fullOriginalPoster != null) {
                                                lightboxStills = listOf(
                                                    MediaStill(
                                                        id = "poster_preview",
                                                        thumbnailUrl = fullOriginalPoster,
                                                        fullUrl = fullOriginalPoster,
                                                        source = StillSource.TMDB,
                                                        caption = "${data.title} • Poster"
                                                    )
                                                )
                                                lightboxInitialIndex = 0
                                            }
                                        }
                                ) {
                                    Box(modifier = Modifier.fillMaxSize()) {
                                        if (posterUrl != null) {
                                            AsyncImage(
                                                model = posterUrl,
                                                contentDescription = data.title,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        } else {
                                            Box(
                                                modifier = Modifier.fillMaxSize(),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = data.title.take(2).uppercase(Locale.US),
                                                    fontSize = 42.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = Color.White
                                                )
                                            }
                                        }

                                        // Play badge overlay at bottom-right of poster
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.BottomEnd)
                                                .padding(10.dp)
                                                .size(38.dp)
                                                .clip(CircleShape)
                                                .background(Color(0xFFE50914).copy(alpha = 0.9f))
                                                .border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape)
                                                .clickable {
                                                    val localMatch = matchingVideo
                                                    if (localMatch != null) {
                                                        onPlayVideo(localMatch)
                                                    } else if (data.trailerKey != null) {
                                                        showInAppTrailer = true
                                                    } else {
                                                        Toast.makeText(context, "No local file or trailer available", Toast.LENGTH_SHORT).show()
                                                    }
                                                },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.PlayArrow,
                                                contentDescription = "Play",
                                                tint = Color.White,
                                                modifier = Modifier.size(22.dp)
                                            )
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(14.dp))

                                // Studio / network branding pill above title
                                val primaryStudio = data.studios.firstOrNull { !it.logo_path.isNullOrBlank() }
                                    ?: data.networks.firstOrNull { !it.logo_path.isNullOrBlank() }
                                if (primaryStudio != null) {
                                    Surface(
                                        shape = RoundedCornerShape(20.dp),
                                        color = Color.White.copy(alpha = 0.92f),
                                        modifier = Modifier.padding(bottom = 6.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                                        ) {
                                            AsyncImage(
                                                model = dev.roxy.kryptonplayer.core.data.network.NetworkConfig.tmdbImageUrl("w185", primaryStudio.logo_path.orEmpty()),
                                                contentDescription = primaryStudio.name,
                                                modifier = Modifier.height(18.dp).widthIn(max = 70.dp),
                                                contentScale = ContentScale.Fit
                                            )
                                            Text(
                                                text = primaryStudio.name,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = Color.Black
                                            )
                                        }
                                    }
                                }

                                // Official title logo (TMDB or Fanart.tv ClearLogo) or text title
                                val titleLogoUrl = remember(data.logoPath, mediaStills) {
                                    data.logoPath?.let { dev.roxy.kryptonplayer.core.data.network.NetworkConfig.tmdbImageUrl("w500", it) }
                                        ?: mediaStills.firstOrNull { it.source == StillSource.FANART && it.mediaKind == "logo" }?.fullUrl
                                }
                                if (titleLogoUrl != null) {
                                    AsyncImage(
                                        model = titleLogoUrl,
                                        contentDescription = data.title,
                                        modifier = Modifier
                                            .fillMaxWidth(0.72f)
                                            .heightIn(min = 55.dp, max = 95.dp)
                                            .padding(horizontal = 16.dp, vertical = 2.dp),
                                        contentScale = ContentScale.Fit
                                    )
                                    Spacer(modifier = Modifier.height(3.dp))
                                    Text(
                                        text = data.title,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = Color.White.copy(alpha = 0.7f),
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.padding(horizontal = 24.dp)
                                    )
                                } else {
                                    Text(
                                        text = data.title,
                                        fontSize = 24.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.padding(horizontal = 24.dp)
                                    )
                                }

                                // Studio logos row
                                val studioLogos = (data.studios + data.networks).filter { !it.logo_path.isNullOrBlank() }.distinctBy { it.id }
                                if (studioLogos.size > 1) {
                                    Spacer(modifier = Modifier.height(4.dp))
                                    LazyRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
                                    ) {
                                        items(studioLogos.take(5)) { studio ->
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = Color.White.copy(alpha = 0.9f),
                                                modifier = Modifier.height(26.dp)
                                            ) {
                                                AsyncImage(
                                                    model = dev.roxy.kryptonplayer.core.data.network.NetworkConfig.tmdbImageUrl("w185", studio.logo_path.orEmpty()),
                                                    contentDescription = studio.name,
                                                    modifier = Modifier
                                                        .padding(horizontal = 7.dp, vertical = 3.dp)
                                                        .height(20.dp)
                                                        .widthIn(max = 55.dp),
                                                    contentScale = ContentScale.Fit
                                                )
                                            }
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(6.dp))

                                // Centered Release Info & Netflix-style Metadata Row
                                val year = data.releaseDate?.take(4) ?: "N/A"
                                val runtimeText = if (data.runtime > 0) formatRuntimeMinutes(data.runtime) else if (isTvShow && data.seasons.isNotEmpty()) "${data.seasons.size} Seasons" else ""
                                val matchScore = ((data.imdbRating?.takeIf { it > 0.0 } ?: data.rating) * 10).coerceIn(60.0, 99.0).toInt()
                                val cert = data.certification
                                    ?: data.certificates?.firstOrNull { it.country.name.equals("India", ignoreCase = true) || it.country.name.equals("United States", ignoreCase = true) || it.country.code.equals("IN", ignoreCase = true) || it.country.code.equals("US", ignoreCase = true) }?.rating
                                    ?: data.certificates?.firstOrNull()?.rating
                                    ?: "U/A 13+"

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.padding(horizontal = 16.dp)
                                ) {
                                    // Match Score (Netflix Green)
                                    Text(
                                        text = "$matchScore% Match",
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF46D369)
                                    )

                                    Text(
                                        text = year,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = Color(0xFFA0A0AB)
                                    )

                                    // Age Certification Box
                                    Surface(
                                        shape = RoundedCornerShape(3.dp),
                                        color = Color.White.copy(alpha = 0.15f)
                                    ) {
                                        Text(
                                            text = cert,
                                            color = Color.White,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.5.dp)
                                        )
                                    }

                                    // Runtime / Seasons
                                    if (runtimeText.isNotBlank()) {
                                        Text(
                                            text = runtimeText,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = Color(0xFFA0A0AB)
                                        )
                                    }

                                    // Quality Badge: 4K / HD
                                    Surface(
                                        shape = RoundedCornerShape(3.dp),
                                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.35f)),
                                        color = Color.Transparent
                                    ) {
                                        Text(
                                            text = if (data.rating >= 7.5) "4K Ultra HD" else "HD",
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White.copy(alpha = 0.9f),
                                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                        )
                                    }

                                    // Audio Badge: 5.1
                                    Surface(
                                        shape = RoundedCornerShape(3.dp),
                                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.35f)),
                                        color = Color.Transparent
                                    ) {
                                        Text(
                                            text = "5.1",
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White.copy(alpha = 0.9f),
                                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                        )
                                    }
                                }

                                // Trending / Top 10 Row (Netflix style)
                                if (data.rating >= 7.0) {
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(2.dp),
                                            color = Color(0xFFE50914)
                                        ) {
                                            Text(
                                                text = "TOP 10",
                                                fontSize = 9.sp,
                                                fontWeight = FontWeight.Black,
                                                color = Color.White,
                                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                            )
                                        }
                                        Text(
                                            text = if (isTvShow) "#1 in TV Shows Today" else "#1 in Movies Today",
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(14.dp))

                                // Netflix Prominent White Play Button
                                Button(
                                    onClick = {
                                        val localMatch = matchingVideo
                                        if (localMatch != null) {
                                            onPlayVideo(localMatch)
                                        } else if (data.trailerKey != null) {
                                            showInAppTrailer = true
                                        } else {
                                            Toast.makeText(context, "No local file or trailer available", Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                    shape = RoundedCornerShape(6.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = Color.White,
                                        contentColor = Color.Black
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 20.dp)
                                        .height(46.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.PlayArrow,
                                        contentDescription = null,
                                        tint = Color.Black,
                                        modifier = Modifier.size(24.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = if (matchingVideo != null) "Play" else if (data.trailerKey != null) "Watch Trailer" else "Play",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 16.sp,
                                        color = Color.Black
                                    )
                                }

                                // Secondary Action Button (Trailer if local video is matched)
                                if (matchingVideo != null && data.trailerKey != null) {
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Button(
                                        onClick = {
                                            showInAppTrailer = true
                                        },
                                        shape = RoundedCornerShape(6.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = Color(0xFF2B2B2B),
                                            contentColor = Color.White
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 20.dp)
                                            .height(42.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Movie,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = "Trailer",
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 15.sp,
                                            color = Color.White
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(14.dp))

                                // Multi-source ratings badges row (TMDB, IMDb, Metascore)
                                TmdbMultiRatingsRow(
                                    rating = data.rating,
                                    imdbRating = data.imdbRating,
                                    imdbVoteCount = data.imdbVoteCount,
                                    metacriticScore = data.metacritic?.score,
                                    modifier = Modifier.padding(horizontal = 16.dp)
                                )

                                Spacer(modifier = Modifier.height(14.dp))

                                // Redesigned Explore Mini Nav Bar (persisted List / Save / Like / Rate / More)
                                TmdbActionCapsule(
                                    mediaId = data.id,
                                    isTvShow = isTvShow,
                                    movieTitle = data.title,
                                    posterPath = data.posterPath,
                                    backdropPath = data.backdropPath,
                                    rating = data.rating,
                                    year = data.releaseDate?.take(4),
                                    imdbId = data.imdbId,
                                    trailerKey = data.trailerKey,
                                    onWatchTrailer = if (data.trailerKey != null) {
                                        { showInAppTrailer = true }
                                    } else {
                                        null
                                    },
                                    onMoreClick = { showMoreOptionsSheet = true },
                                    modifier = Modifier.padding(horizontal = 20.dp),
                                )
                            }

                            Spacer(modifier = Modifier.height(24.dp))

                            // Tagline, expandable overview, and genre chips
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp)
                            ) {
                                // Tagline
                                if (!data.tagline.isNullOrBlank()) {
                                    Text(
                                        text = data.tagline,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                        lineHeight = 22.sp
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))
                                }

                                // Overview with collapsible MORE / LESS toggle
                                if (!data.overview.isNullOrBlank()) {
                                    var isOverviewExpanded by remember { mutableStateOf(false) }
                                    Text(
                                        text = data.overview,
                                        fontSize = 14.sp,
                                        color = Color.White.copy(alpha = 0.85f),
                                        lineHeight = 21.sp,
                                        maxLines = if (isOverviewExpanded) Int.MAX_VALUE else 3,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = if (isOverviewExpanded) "LESS" else "MORE",
                                        color = Color(0xFFE58B24),
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        modifier = Modifier
                                            .clickable { isOverviewExpanded = !isOverviewExpanded }
                                            .padding(vertical = 4.dp)
                                    )
                                    Spacer(modifier = Modifier.height(16.dp))
                                }

                                // Genre chips row
                                if (data.genres.isNotEmpty()) {
                                    LazyRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        items(data.genres) { genre ->
                                            Surface(
                                                shape = RoundedCornerShape(10.dp),
                                                color = Color(0xFF1E2028),
                                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f))
                                            ) {
                                                Text(
                                                    text = genre,
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    color = Color(0xFFDCDCE5),
                                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                                                )
                                            }
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(20.dp))
                                }



                                // TV Seasons & Episodes Selector (if TV show)
                                if (isTvShow && data.seasons.isNotEmpty()) {
                                    Text(
                                        text = "Episodes",
                                        fontSize = 20.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White
                                    )
                                    Spacer(modifier = Modifier.height(12.dp))

                                    LazyRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        items(data.seasons) { season ->
                                            val isSelected = selectedSeasonNumber == season.season_number
                                            FilterChip(
                                                selected = isSelected,
                                                onClick = { selectedSeasonNumber = season.season_number },
                                                label = { Text(season.name) },
                                                colors = FilterChipDefaults.filterChipColors(
                                                    containerColor = Color.White.copy(alpha = 0.12f),
                                                    labelColor = Color.White.copy(alpha = 0.8f),
                                                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                                                ),
                                                border = null
                                            )
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(14.dp))

                                    val episodesState by viewModel.activeSeasonEpisodes.collectAsState()
                                    val seasonLoadingState by viewModel.seasonLoading.collectAsState()
                                    val matchesMap by viewModel.seasonEpisodesMatch.collectAsState()

                                    if (seasonLoadingState) {
                                        Box(
                                            modifier = Modifier.fillMaxWidth().height(120.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            CircularProgressIndicator(color = Color(0xFFE58B24))
                                        }
                                    } else {
                                        episodesState?.let { episodes ->
                                            Column(
                                                verticalArrangement = Arrangement.spacedBy(14.dp),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                episodes.forEach { episode ->
                                                    val matchedVideo = matchesMap[episode.episode_number]
                                                    val airDate = episode.air_date
                                                    val epOverview = episode.overview
                                                    Card(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        shape = RoundedCornerShape(16.dp),
                                                        colors = CardDefaults.cardColors(containerColor = Color(0xFF181A22)),
                                                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f))
                                                    ) {
                                                        Column(modifier = Modifier.padding(12.dp)) {
                                                            Row(
                                                                modifier = Modifier.fillMaxWidth(),
                                                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                                                            ) {
                                                                val stillUrl = episode.still_path?.let { dev.roxy.kryptonplayer.core.data.network.NetworkConfig.tmdbImageUrl("w300", it) }
                                                                if (stillUrl != null) {
                                                                    AsyncImage(
                                                                        model = stillUrl,
                                                                        contentDescription = episode.name,
                                                                        modifier = Modifier
                                                                            .width(120.dp)
                                                                            .aspectRatio(16f / 9f)
                                                                            .clip(RoundedCornerShape(8.dp))
                                                                            .background(Color(0xFF22242E)),
                                                                        contentScale = ContentScale.Crop
                                                                    )
                                                                } else {
                                                                    Box(
                                                                        modifier = Modifier
                                                                            .width(120.dp)
                                                                            .aspectRatio(16f / 9f)
                                                                            .clip(RoundedCornerShape(8.dp))
                                                                            .background(Color.White.copy(alpha = 0.12f)),
                                                                        contentAlignment = Alignment.Center
                                                                    ) {
                                                                        Text("EP ${episode.episode_number}", color = Color.White)
                                                                    }
                                                                }

                                                                Column(modifier = Modifier.weight(1f)) {
                                                                    Text(
                                                                        text = "${episode.episode_number}. ${episode.name}",
                                                                        fontSize = 14.sp,
                                                                        fontWeight = FontWeight.Bold,
                                                                        color = Color.White,
                                                                        maxLines = 2,
                                                                        overflow = TextOverflow.Ellipsis
                                                                    )
                                                                    Spacer(modifier = Modifier.height(4.dp))
                                                                    Row(
                                                                        verticalAlignment = Alignment.CenterVertically,
                                                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                                    ) {
                                                                        Icon(
                                                                            imageVector = Icons.Filled.Star,
                                                                            contentDescription = null,
                                                                            tint = Color(0xFFFFD700),
                                                                            modifier = Modifier.size(12.dp)
                                                                        )
                                                                        Text(
                                                                            text = String.format(Locale.US, "%.1f", episode.vote_average),
                                                                            fontSize = 12.sp,
                                                                            fontWeight = FontWeight.Bold,
                                                                            color = Color.White
                                                                        )
                                                                        if (!airDate.isNullOrBlank()) {
                                                                            Text("•", fontSize = 12.sp, color = Color(0xFFA0A0AB))
                                                                            Text(airDate, fontSize = 12.sp, color = Color(0xFFA0A0AB))
                                                                        }
                                                                    }
                                                                }
                                                            }

                                                            if (!epOverview.isNullOrBlank()) {
                                                                Spacer(modifier = Modifier.height(8.dp))
                                                                Text(
                                                                    text = epOverview,
                                                                    fontSize = 12.sp,
                                                                    color = Color.White.copy(alpha = 0.75f),
                                                                    maxLines = 2,
                                                                    overflow = TextOverflow.Ellipsis
                                                                )
                                                            }

                                                            if (matchedVideo != null) {
                                                                Spacer(modifier = Modifier.height(8.dp))
                                                                Button(
                                                                    onClick = { onPlayVideo(matchedVideo) },
                                                                    modifier = Modifier.fillMaxWidth(),
                                                                    shape = RoundedCornerShape(10.dp),
                                                                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                                                                    contentPadding = PaddingValues(vertical = 6.dp)
                                                                ) {
                                                                    Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                                                    Spacer(modifier = Modifier.width(6.dp))
                                                                    Text("Play Local Episode", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(24.dp))
                                }

                                // Information section
                                TmdbInformationSection(
                                    runtime = data.runtime,
                                    status = data.status,
                                    originalLanguage = data.originalLanguage,
                                    originalTitle = data.originalTitle,
                                    budget = data.budget,
                                    revenue = data.revenue,
                                    countries = data.productionCountries,
                                    companies = data.studios,
                                    genres = data.genres,
                                    networks = data.networks,
                                    alternativeTitles = data.alternativeTitles,
                                    watchProviders = data.watchProviders
                                )

                                Spacer(modifier = Modifier.height(28.dp))

                                // Cast and crew section
                                TmdbCastAndCrewSection(
                                    cast = data.cast,
                                    crew = data.crew,
                                    director = data.director,
                                    onActorClick = { actorId ->
                                        selectedActorId = actorId
                                    }
                                )

                                // IMDb awards, critic reviews, and parents' guide
                                if (data.isLoadingImdbExtras) {
                                    Spacer(modifier = Modifier.height(22.dp))
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp,
                                            color = Color(0xFFF5C518)
                                        )
                                        Text(
                                            text = "Loading IMDb Awards, Critic Reviews & Parents' Guide...",
                                            fontSize = 12.sp,
                                            color = Color(0xFFA0A0AB)
                                        )
                                    }
                                }

                                data.awardNominations?.let { awards ->
                                    ImdbAwardsSection(
                                        awards = awards,
                                        onSeeAll = { showAllAwardsDialog = true }
                                    )
                                }

                                if (data.metacritic != null || effectiveReviews.isNotEmpty() || data.criticOutlets.isNotEmpty() || data.criticReviewsCount > 0 || !data.imdbId.isNullOrBlank()) {
                                    ImdbCriticReviewsSection(
                                        imdbId = data.imdbId,
                                        metacritic = data.metacritic,
                                        reviews = effectiveReviews,
                                        criticOutlets = data.criticOutlets,
                                        criticReviewsCount = data.criticReviewsCount,
                                        onSeeAllReviews = { showCommentsDialog = true },
                                        onOpenExternalUrl = { targetUrl ->
                                            runCatching {
                                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl)))
                                            }
                                        }
                                    )
                                }

                                val activeGuide = data.parentsGuide
                                if (activeGuide != null || !data.imdbId.isNullOrBlank()) {
                                    ImdbParentsGuideSection(
                                        parentsGuide = activeGuide ?: ImdbParentsGuideResponse(emptyList()),
                                        imdbId = data.imdbId,
                                        isLoading = data.isLoadingImdbExtras,
                                        onOpenExternalUrl = { targetUrl ->
                                            runCatching {
                                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl)))
                                            }
                                        },
                                        onSeeAll = { showAllParentsGuideDialog = true }
                                    )
                                }

                                data.boxOffice?.let { boxOffice ->
                                    ImdbBoxOfficeSection(boxOffice = boxOffice)
                                }

                                Spacer(modifier = Modifier.height(28.dp))

                                // Related carousel
                                val relatedList = data.similar.ifEmpty { data.recommendations }
                                if (relatedList.isNotEmpty()) {
                                    TmdbExploreItemsCarousel(
                                        title = "Related",
                                        items = relatedList,
                                        onItemClick = onMovieClick
                                    )
                                    Spacer(modifier = Modifier.height(28.dp))
                                }

                                // Recommended carousel
                                val recommendedList = data.recommendations.ifEmpty { data.similar }
                                if (recommendedList.isNotEmpty()) {
                                    TmdbExploreItemsCarousel(
                                        title = "Recommended",
                                        items = recommendedList,
                                        onItemClick = onMovieClick
                                    )
                                    Spacer(modifier = Modifier.height(28.dp))
                                }

                                // Media section
                                TmdbMediaSection(
                                    postersCount = posterStills.size.coerceAtLeast(1),
                                    backdropsCount = backdropStills.size.coerceAtLeast(1),
                                    posterUrl = posterUrl ?: posterStills.firstOrNull()?.thumbnailUrl,
                                    backdropUrl = backdropUrl ?: backdropStills.firstOrNull()?.thumbnailUrl,
                                    onPostersClick = {
                                        if (posterStills.isNotEmpty()) {
                                            lightboxStills = posterStills
                                            lightboxInitialIndex = 0
                                        }
                                    },
                                    onBackdropsClick = {
                                        if (backdropStills.isNotEmpty()) {
                                            lightboxStills = backdropStills
                                            lightboxInitialIndex = 0
                                        }
                                    }
                                )

                                Spacer(modifier = Modifier.height(14.dp))

                                // Media Sub-Tabs Switcher: Official Posters vs Backdrops vs Scene Stills & Scrubber
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState())
                                        .padding(horizontal = 4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    FilterChip(
                                        selected = selectedMediaTab == 0,
                                        onClick = { selectedMediaTab = 0 },
                                        label = {
                                            Text(
                                                text = "Official Posters (${posterStills.size})",
                                                fontSize = 12.sp,
                                                fontWeight = if (selectedMediaTab == 0) FontWeight.Bold else FontWeight.Normal
                                            )
                                        },
                                        colors = FilterChipDefaults.filterChipColors(
                                            containerColor = Color(0xFF1E2028),
                                            selectedContainerColor = Color(0xFFFF3366).copy(alpha = 0.22f),
                                            labelColor = Color.LightGray,
                                            selectedLabelColor = Color(0xFFFF3366)
                                        ),
                                        border = FilterChipDefaults.filterChipBorder(
                                            enabled = true,
                                            selected = selectedMediaTab == 0,
                                            borderColor = Color.White.copy(alpha = 0.15f),
                                            selectedBorderColor = Color(0xFFFF3366).copy(alpha = 0.8f)
                                        ),
                                        shape = RoundedCornerShape(16.dp)
                                    )

                                    FilterChip(
                                        selected = selectedMediaTab == 1,
                                        onClick = { selectedMediaTab = 1 },
                                        label = {
                                            Text(
                                                text = "Cinematic Backdrops (${backdropStills.size})",
                                                fontSize = 12.sp,
                                                fontWeight = if (selectedMediaTab == 1) FontWeight.Bold else FontWeight.Normal
                                            )
                                        },
                                        colors = FilterChipDefaults.filterChipColors(
                                            containerColor = Color(0xFF1E2028),
                                            selectedContainerColor = Color(0xFF00D6FF).copy(alpha = 0.22f),
                                            labelColor = Color.LightGray,
                                            selectedLabelColor = Color(0xFF00D6FF)
                                        ),
                                        border = FilterChipDefaults.filterChipBorder(
                                            enabled = true,
                                            selected = selectedMediaTab == 1,
                                            borderColor = Color.White.copy(alpha = 0.15f),
                                            selectedBorderColor = Color(0xFF00D6FF).copy(alpha = 0.8f)
                                        ),
                                        shape = RoundedCornerShape(16.dp)
                                    )

                                    FilterChip(
                                        selected = selectedMediaTab == 2,
                                        onClick = { selectedMediaTab = 2 },
                                        label = {
                                            Text(
                                                text = "Scene Stills & Scrubber (${effectiveStills.size})",
                                                fontSize = 12.sp,
                                                fontWeight = if (selectedMediaTab == 2) FontWeight.Bold else FontWeight.Normal
                                            )
                                        },
                                        colors = FilterChipDefaults.filterChipColors(
                                            containerColor = Color(0xFF1E2028),
                                            selectedContainerColor = Color(0xFFAB47BC).copy(alpha = 0.22f),
                                            labelColor = Color.LightGray,
                                            selectedLabelColor = Color(0xFFCE93D8)
                                        ),
                                        border = FilterChipDefaults.filterChipBorder(
                                            enabled = true,
                                            selected = selectedMediaTab == 2,
                                            borderColor = Color.White.copy(alpha = 0.15f),
                                            selectedBorderColor = Color(0xFFAB47BC).copy(alpha = 0.8f)
                                        ),
                                        shape = RoundedCornerShape(16.dp)
                                    )
                                }

                                Spacer(modifier = Modifier.height(10.dp))

                                if (selectedMediaTab == 0) {
                                    // Official Posters Horizontal Gallery Row
                                    Column(modifier = Modifier.fillMaxWidth()) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 4.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "Official Posters Gallery",
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = Color.White
                                            )
                                            TextButton(onClick = { showPostersGallerySheet = true }) {
                                                Text(
                                                    text = "View All (${posterStills.size})",
                                                    color = Color(0xFFFF3366),
                                                    fontWeight = FontWeight.SemiBold,
                                                    fontSize = 13.sp
                                                )
                                            }
                                        }
                                        Spacer(modifier = Modifier.height(8.dp))
                                        LazyRow(
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            itemsIndexed(posterStills) { index, still ->
                                                Surface(
                                                    onClick = {
                                                        lightboxStills = posterStills
                                                        lightboxInitialIndex = index
                                                    },
                                                    shape = RoundedCornerShape(14.dp),
                                                    color = Color(0xFF1B1D25),
                                                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.15f)),
                                                    shadowElevation = 6.dp,
                                                    modifier = Modifier
                                                        .width(120.dp)
                                                        .height(180.dp)
                                                ) {
                                                    Box(modifier = Modifier.fillMaxSize()) {
                                                        AsyncImage(
                                                            model = still.thumbnailUrl,
                                                            contentDescription = still.caption,
                                                            contentScale = ContentScale.Crop,
                                                            modifier = Modifier.fillMaxSize()
                                                        )
                                                        // Bottom badge
                                                        Box(
                                                            modifier = Modifier
                                                                .align(Alignment.BottomStart)
                                                                .padding(6.dp)
                                                                .clip(RoundedCornerShape(6.dp))
                                                                .background(Color.Black.copy(alpha = 0.7f))
                                                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                                        ) {
                                                            Text(
                                                                text = "#${index + 1}",
                                                                fontSize = 10.sp,
                                                                fontWeight = FontWeight.Bold,
                                                                color = Color.White
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                } else if (selectedMediaTab == 1) {
                                    // Backdrops Horizontal Gallery Row
                                    Column(modifier = Modifier.fillMaxWidth()) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 4.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "Cinematic Backdrops Gallery",
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = Color.White
                                            )
                                            TextButton(onClick = { showBackdropsGallerySheet = true }) {
                                                Text(
                                                    text = "View All (${backdropStills.size})",
                                                    color = Color(0xFF00D6FF),
                                                    fontWeight = FontWeight.SemiBold,
                                                    fontSize = 13.sp
                                                )
                                            }
                                        }
                                        Spacer(modifier = Modifier.height(8.dp))
                                        LazyRow(
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            itemsIndexed(backdropStills) { index, still ->
                                                Surface(
                                                    onClick = {
                                                        lightboxStills = backdropStills
                                                        lightboxInitialIndex = index
                                                    },
                                                    shape = RoundedCornerShape(14.dp),
                                                    color = Color(0xFF1B1D25),
                                                    border = BorderStroke(1.dp, Color(0xFF00D6FF).copy(alpha = 0.25f)),
                                                    shadowElevation = 6.dp,
                                                    modifier = Modifier
                                                        .width(185.dp)
                                                        .height(105.dp)
                                                ) {
                                                    Box(modifier = Modifier.fillMaxSize()) {
                                                        AsyncImage(
                                                            model = still.thumbnailUrl,
                                                            contentDescription = still.caption,
                                                            contentScale = ContentScale.Crop,
                                                            modifier = Modifier.fillMaxSize()
                                                        )
                                                        // Bottom badge
                                                        Box(
                                                            modifier = Modifier
                                                                .align(Alignment.BottomStart)
                                                                .padding(6.dp)
                                                                .clip(RoundedCornerShape(6.dp))
                                                                .background(Color.Black.copy(alpha = 0.7f))
                                                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                                        ) {
                                                            Text(
                                                                text = "#${index + 1}",
                                                                fontSize = 10.sp,
                                                                fontWeight = FontWeight.Bold,
                                                                color = Color.White
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                } else {
                                    // Scene Stills & Scrubber View (embedded inside Media section)
                                    SceneStillsGalleryView(
                                        stills = effectiveStills,
                                        fancapsScrubState = fancapsScrubState,
                                        title = data.title,
                                        isLoading = stillsLoading,
                                        onScrubChanged = { percent -> viewModel.scrubFancaps(percent, data.title, isTvShow) },
                                        onLoadFancapsPage = { page -> viewModel.loadFancapsPage(page, data.title, isTvShow) },
                                        onSetThumbnail = { still -> viewModel.setCustomThumbnail(still, context) },
                                        onSaveFrame = { still -> viewModel.saveFrameToDevice(still, data.title, context) },
                                        showHeader = false,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }

                                if (showPostersGallerySheet) {
                                    Dialog(
                                        onDismissRequest = { showPostersGallerySheet = false },
                                        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
                                    ) {
                                        Surface(
                                            modifier = Modifier.fillMaxSize(),
                                            color = Color(0xFF0E0F14)
                                        ) {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .statusBarsPadding()
                                                    .navigationBarsPadding()
                                            ) {
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(horizontal = 16.dp, vertical = 8.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.SpaceBetween
                                                ) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                    ) {
                                                        IconButton(onClick = { showPostersGallerySheet = false }) {
                                                            Icon(
                                                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                                                contentDescription = "Close",
                                                                tint = Color.White
                                                            )
                                                        }
                                                        Text(
                                                            text = "All Posters (${posterStills.size})",
                                                            fontSize = 18.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            color = Color.White
                                                        )
                                                    }
                                                    IconButton(onClick = { showPostersGallerySheet = false }) {
                                                        Icon(
                                                            imageVector = Icons.Rounded.Close,
                                                            contentDescription = "Close",
                                                            tint = Color.White
                                                        )
                                                    }
                                                }

                                                LazyVerticalGrid(
                                                    columns = GridCells.Fixed(3),
                                                    contentPadding = PaddingValues(12.dp),
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                                    modifier = Modifier.fillMaxSize()
                                                ) {
                                                    itemsIndexed(posterStills) { index, still ->
                                                        Surface(
                                                            onClick = {
                                                                lightboxStills = posterStills
                                                                lightboxInitialIndex = index
                                                            },
                                                            shape = RoundedCornerShape(12.dp),
                                                            color = Color(0xFF1B1D25),
                                                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)),
                                                            modifier = Modifier
                                                                .fillMaxWidth()
                                                                .aspectRatio(2f / 3f)
                                                        ) {
                                                            Box(modifier = Modifier.fillMaxSize()) {
                                                                AsyncImage(
                                                                    model = still.thumbnailUrl,
                                                                    contentDescription = still.caption,
                                                                    contentScale = ContentScale.Crop,
                                                                    modifier = Modifier.fillMaxSize()
                                                                )
                                                                Box(
                                                                    modifier = Modifier
                                                                        .align(Alignment.BottomStart)
                                                                        .padding(4.dp)
                                                                        .clip(RoundedCornerShape(4.dp))
                                                                        .background(Color.Black.copy(alpha = 0.7f))
                                                                        .padding(horizontal = 4.dp, vertical = 2.dp)
                                                                ) {
                                                                    Text(
                                                                        text = "#${index + 1}",
                                                                        fontSize = 9.sp,
                                                                        fontWeight = FontWeight.Bold,
                                                                        color = Color.White
                                                                    )
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }

                                if (showBackdropsGallerySheet) {
                                    Dialog(
                                        onDismissRequest = { showBackdropsGallerySheet = false },
                                        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
                                    ) {
                                        Surface(
                                            modifier = Modifier.fillMaxSize(),
                                            color = Color(0xFF0E0F14)
                                        ) {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .statusBarsPadding()
                                                    .navigationBarsPadding()
                                            ) {
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(horizontal = 16.dp, vertical = 8.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.SpaceBetween
                                                ) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                    ) {
                                                        IconButton(onClick = { showBackdropsGallerySheet = false }) {
                                                            Icon(
                                                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                                                contentDescription = "Close",
                                                                tint = Color.White
                                                            )
                                                        }
                                                        Text(
                                                            text = "All Backdrops (${backdropStills.size})",
                                                            fontSize = 18.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            color = Color.White
                                                        )
                                                    }
                                                    IconButton(onClick = { showBackdropsGallerySheet = false }) {
                                                        Icon(
                                                            imageVector = Icons.Rounded.Close,
                                                            contentDescription = "Close",
                                                            tint = Color.White
                                                        )
                                                    }
                                                }

                                                LazyVerticalGrid(
                                                    columns = GridCells.Fixed(2),
                                                    contentPadding = PaddingValues(12.dp),
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                                    modifier = Modifier.fillMaxSize()
                                                ) {
                                                    itemsIndexed(backdropStills) { index, still ->
                                                        Surface(
                                                            onClick = {
                                                                lightboxStills = backdropStills
                                                                lightboxInitialIndex = index
                                                            },
                                                            shape = RoundedCornerShape(12.dp),
                                                            color = Color(0xFF1B1D25),
                                                            border = BorderStroke(1.dp, Color(0xFF00D6FF).copy(alpha = 0.2f)),
                                                            modifier = Modifier
                                                                .fillMaxWidth()
                                                                .aspectRatio(16f / 9f)
                                                        ) {
                                                            Box(modifier = Modifier.fillMaxSize()) {
                                                                AsyncImage(
                                                                    model = still.thumbnailUrl,
                                                                    contentDescription = still.caption,
                                                                    contentScale = ContentScale.Crop,
                                                                    modifier = Modifier.fillMaxSize()
                                                                )
                                                                Box(
                                                                    modifier = Modifier
                                                                        .align(Alignment.BottomStart)
                                                                        .padding(4.dp)
                                                                        .clip(RoundedCornerShape(4.dp))
                                                                        .background(Color.Black.copy(alpha = 0.7f))
                                                                        .padding(horizontal = 4.dp, vertical = 2.dp)
                                                                ) {
                                                                    Text(
                                                                        text = "#${index + 1}",
                                                                        fontSize = 9.sp,
                                                                        fontWeight = FontWeight.Bold,
                                                                        color = Color.White
                                                                    )
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(24.dp))
                            }

                            Spacer(modifier = Modifier.navigationBarsPadding())
                        }
                    }

                    // Full IMDb Awards Dialog
                    if (showAllAwardsDialog && data.awardNominations != null) {
                        ImdbAwardsDetailDialog(
                            title = data.title,
                            awards = data.awardNominations,
                            onDismiss = { showAllAwardsDialog = false }
                        )
                    }

                    // Full IMDb Parents' Guide Dialog ("See all")
                    if (showAllParentsGuideDialog && data.parentsGuide != null) {
                        ImdbParentsGuideDetailDialog(
                            title = data.title,
                            parentsGuide = data.parentsGuide,
                            onDismiss = { showAllParentsGuideDialog = false }
                        )
                    }

                    // Full Comments / Reviews Dialog
                    if (showCommentsDialog) {
                        TmdbFullCommentsDialog(
                            movieTitle = data.title,
                            reviews = effectiveReviews,
                            onDismiss = { showCommentsDialog = false }
                        )
                    }

                    // Actor Detail Dialog Overlay
                    selectedActorId?.let { actorId ->
                        ActorDetailDialog(
                            actorId = actorId,
                            onDismiss = { selectedActorId = null },
                            onMediaClick = { mediaId, isTv ->
                                selectedActorId = null
                                onMovieClick(mediaId, isTv)
                            }
                        )
                    }

                    // Fullscreen Swiper Lightbox (Posters & Backdrops)
                    lightboxStills?.let { stills ->
                        SceneLightboxDialog(
                            stills = stills,
                            initialIndex = lightboxInitialIndex,
                            title = data.title,
                            onSetThumbnail = { still -> viewModel.setCustomThumbnail(still, context) },
                            onSaveFrame = { still -> viewModel.saveFrameToDevice(still, data.title, context) },
                            onDismiss = { lightboxStills = null }
                        )
                    }

                    // In-App Trailer Player Overlay
                    if (showInAppTrailer && data.trailerKey != null) {
                        TmdbInAppTrailerPlayerDialog(
                            trailerKey = data.trailerKey,
                            title = data.title,
                            onDismiss = { showInAppTrailer = false }
                        )
                    }
                }
            }
        }
    }
}
}

// FlowRow helper class for wrapping items in a row
@Composable
fun FlowRow(
    modifier: Modifier = Modifier,
    horizontalArrangement: Arrangement.Horizontal = Arrangement.Start,
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    content: @Composable () -> Unit
) {
    androidx.compose.ui.layout.Layout(
        content = content,
        modifier = modifier
    ) { measurables, constraints ->
        val placeables = measurables.map { it.measure(constraints.copy(minWidth = 0, minHeight = 0)) }
        val layoutWidth = constraints.maxWidth

        var rowWidth = 0
        var rowHeight = 0
        var totalHeight = 0

        class RowInfo(val placeables: List<androidx.compose.ui.layout.Placeable>, val width: Int, val height: Int)
        val rows = mutableListOf<RowInfo>()
        var currentRowPlaceables = mutableListOf<androidx.compose.ui.layout.Placeable>()

        val hSpacing = horizontalArrangement.spacing.roundToPx()
        val vSpacing = verticalArrangement.spacing.roundToPx()

        for (placeable in placeables) {
            if (rowWidth + placeable.width > layoutWidth && currentRowPlaceables.isNotEmpty()) {
                rows.add(RowInfo(currentRowPlaceables, rowWidth - hSpacing, rowHeight))
                totalHeight += rowHeight + vSpacing
                currentRowPlaceables = mutableListOf()
                rowWidth = 0
                rowHeight = 0
            }
            currentRowPlaceables.add(placeable)
            rowWidth += placeable.width + hSpacing
            rowHeight = maxOf(rowHeight, placeable.height)
        }
        if (currentRowPlaceables.isNotEmpty()) {
            rows.add(RowInfo(currentRowPlaceables, rowWidth - hSpacing, rowHeight))
            totalHeight += rowHeight
        }

        layout(layoutWidth, maxOf(totalHeight, constraints.minHeight)) {
            var currentY = 0
            for (row in rows) {
                var currentX = when (horizontalArrangement) {
                    Arrangement.Center -> (layoutWidth - row.width) / 2
                    Arrangement.End -> layoutWidth - row.width
                    else -> 0
                }
                for (placeable in row.placeables) {
                    placeable.placeRelative(currentX, currentY)
                    currentX += placeable.width + hSpacing
                }
                currentY += row.height + vSpacing
            }
        }
    }
}

@Composable
private fun ImdbSectionHeader(
    title: String,
    actionLabel: String? = null,
    onActionClick: (() -> Unit)? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(20.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Color(0xFFF5C518))
            )
            Text(
                text = title,
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
        }

        if (!actionLabel.isNullOrBlank() && onActionClick != null) {
            Text(
                text = actionLabel,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color(0xFF4BA3FF),
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onActionClick)
                    .padding(horizontal = 6.dp, vertical = 4.dp)
            )
        }
    }
}

@Composable
fun ImdbAwardsSection(
    awards: ImdbAwardNominationsResponse,
    onSeeAll: () -> Unit
) {
    val list = awards.awardNominations.orEmpty()
    val stats = awards.stats
    val winCount = stats?.winCount ?: list.count { it.isWinner }
    val nomCount = stats?.nominationCount ?: list.size
    if (winCount == 0 && nomCount == 0 && list.isEmpty()) return

    val headline = when {
        winCount > 0 && nomCount > 0 ->
            "$winCount ${if (winCount == 1) "win" else "wins"} & $nomCount ${if (nomCount == 1) "nomination" else "nominations"}"
        winCount > 0 ->
            "$winCount ${if (winCount == 1) "win" else "wins"}"
        else ->
            "$nomCount ${if (nomCount == 1) "nomination" else "nominations"}"
    }

    Spacer(modifier = Modifier.height(20.dp))
    ImdbSectionHeader(
        title = "Awards",
        actionLabel = if (list.isNotEmpty()) "See all" else null,
        onActionClick = if (list.isNotEmpty()) onSeeAll else null
    )
    Spacer(modifier = Modifier.height(10.dp))

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (list.isNotEmpty()) Modifier.clickable(onClick = onSeeAll) else Modifier),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF181A22)),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f))
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFF5C518).copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.EmojiEvents,
                            contentDescription = "Awards",
                            tint = Color(0xFFF5C518),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Text(
                        text = headline,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }

                if (list.isNotEmpty()) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = "View awards",
                        tint = Color(0xFFA0A0AB),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            if (list.isNotEmpty()) {
                HorizontalDivider(color = Color.White.copy(alpha = 0.07f), thickness = 0.6.dp)
                list.take(2).forEach { nom ->
                    val eventLabel = listOfNotNull(
                        nom.event?.name?.takeIf { it.isNotBlank() },
                        nom.year?.toString()
                    ).joinToString(" • ")
                    val categoryLabel = nom.text?.takeIf { it.isNotBlank() }
                        ?: nom.category?.takeIf { it.isNotBlank() }
                        ?: "Award Recognition"
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            if (eventLabel.isNotBlank()) {
                                Text(
                                    text = eventLabel,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color(0xFFA0A0AB),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                text = categoryLabel,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = Color.White,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = if (nom.isWinner) Color(0xFFF5C518) else Color.White.copy(alpha = 0.1f)
                        ) {
                            Text(
                                text = if (nom.isWinner) "Winner" else "Nominee",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (nom.isWinner) Color.Black else Color(0xFFD4D4D8),
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ImdbCriticReviewsSection(
    imdbId: String?,
    metacritic: ImdbMetacritic?,
    reviews: List<TmdbReview>,
    criticOutlets: List<String> = emptyList(),
    criticReviewsCount: Int = 0,
    onSeeAllReviews: () -> Unit,
    onOpenExternalUrl: (String) -> Unit
) {
    val externalCriticUrl = metacritic?.url?.takeIf { it.startsWith("http") }
        ?: imdbId?.let { "https://www.imdb.com/title/$it/externalreviews/" }

    Spacer(modifier = Modifier.height(22.dp))
    ImdbSectionHeader(
        title = "Critic reviews",
        actionLabel = when {
            reviews.isNotEmpty() -> "See all"
            externalCriticUrl != null -> "On IMDb"
            else -> null
        },
        onActionClick = {
            if (reviews.isNotEmpty()) {
                onSeeAllReviews()
            } else if (externalCriticUrl != null) {
                onOpenExternalUrl(externalCriticUrl)
            }
        }
    )
    Spacer(modifier = Modifier.height(10.dp))

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable {
                if (reviews.isNotEmpty()) {
                    onSeeAllReviews()
                } else if (externalCriticUrl != null) {
                    onOpenExternalUrl(externalCriticUrl)
                }
            },
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF181A22)),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f))
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (criticOutlets.isNotEmpty() || criticReviewsCount > 0) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = if (criticReviewsCount > 0) {
                            "Critic reviews ($criticReviewsCount)"
                        } else {
                            "Critic reviews"
                        },
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    val summaryLine = criticOutlets.takeIf { it.isNotEmpty() }?.joinToString(", ")
                        ?: "$criticReviewsCount external critic reviews on IMDb"
                    Text(
                        text = summaryLine,
                        fontSize = 13.sp,
                        color = Color(0xFFC2C6D2),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (metacritic != null && ((metacritic.score ?: 0) > 0 || (metacritic.reviewCount ?: 0) > 0)) {
                val score = metacritic.score ?: 0
                val metaBg = when {
                    score >= 61 -> Color(0xFF54A72A)
                    score >= 40 -> Color(0xFFE0A800)
                    else -> Color(0xFFD93025)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (score > 0) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(metaBg),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = score.toString(),
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Black,
                                color = if (score in 40..60) Color.Black else Color.White
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (score > 0) "Metascore Critics Consensus" else "Critic Reviews",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        val countText = metacritic.reviewCount?.takeIf { it > 0 }?.let { "$it critic reviews on Metacritic" }
                            ?: "Read external critic coverage"
                        Text(
                            text = countText,
                            fontSize = 12.5.sp,
                            color = Color(0xFFA0A0AB)
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                        contentDescription = "Open external reviews",
                        tint = Color(0xFF4BA3FF),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            if (reviews.isNotEmpty()) {
                val outletsLine = reviews.take(4).joinToString(", ") { it.author.trim().ifBlank { "Critic" } }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Critic & viewer reviews (${reviews.size})",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White
                    )
                    Text(
                        text = outletsLine,
                        fontSize = 12.5.sp,
                        color = Color(0xFFA0A0AB),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                val lead = reviews.first()
                Text(
                    text = "\"${lead.content.replace("\n", " ").trim()}\"",
                    fontSize = 13.sp,
                    color = Color(0xFFD4D4D8),
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 19.sp
                )
            } else if (externalCriticUrl != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(
                            text = "Critic reviews",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White
                        )
                        Text(
                            text = "Browse verified critic outlets & external reviews on IMDb",
                            fontSize = 12.5.sp,
                            color = Color(0xFFA0A0AB)
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                        contentDescription = "Open IMDb critic reviews",
                        tint = Color(0xFF4BA3FF),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

private val CANONICAL_PARENTS_GUIDE_ORDER = listOf(
    "SEXUAL_CONTENT" to "Sex and nudity",
    "VIOLENCE" to "Violence and gore",
    "PROFANITY" to "Profanity",
    "ALCOHOL_DRUGS" to "Alcohol, drugs and smoking",
    "FRIGHTENING_INTENSE_SCENES" to "Frightening and intense scenes"
)

private fun parentsGuideSeverityColor(level: String): Color {
    return when (level.trim().lowercase(Locale.US)) {
        "none" -> Color(0xFF2ECC71)
        "mild" -> Color(0xFFF5C518)
        "moderate" -> Color(0xFFFF9800)
        "severe" -> Color(0xFFE53935)
        else -> Color(0xFF6B7280)
    }
}

private fun parentsGuideCategoryTitle(rawCategory: String): String {
    return CANONICAL_PARENTS_GUIDE_ORDER.firstOrNull { it.first == rawCategory }?.second
        ?: rawCategory.lowercase(Locale.US)
            .split("_")
            .joinToString(" ") { word ->
                word.replaceFirstChar { it.uppercase(Locale.US) }
            }
}

private fun dominantSeverityLevel(item: ImdbParentsGuideItem?): String {
    val top = item?.severityBreakdowns?.maxByOrNull { it.voteCount }?.severityLevel
        ?.trim()?.takeIf { it.isNotBlank() }
        ?: return "None"
    return top.lowercase(Locale.US).replaceFirstChar { it.uppercase(Locale.US) }
}

@Composable
fun ImdbParentsGuideSection(
    parentsGuide: ImdbParentsGuideResponse,
    imdbId: String? = null,
    isLoading: Boolean = false,
    onOpenExternalUrl: (String) -> Unit = {},
    onSeeAll: () -> Unit = {}
) {
    val items = parentsGuide.parentsGuide.orEmpty()
    val externalGuideUrl = imdbId?.takeIf { it.isNotBlank() }
        ?.let { "https://www.imdb.com/title/$it/parentalguide/" }
    if (items.isEmpty() && externalGuideUrl == null) return

    var isExpanded by remember(parentsGuide) { mutableStateOf(true) }
    var expandedCategoryKey by remember(parentsGuide) { mutableStateOf<String?>(null) }
    var revealedSpoilerKeys by remember(parentsGuide) { mutableStateOf(setOf<String>()) }

    val itemsByCategory = remember(items) { items.associateBy { it.category } }
    val orderedRows = remember(items, itemsByCategory) {
        val extras = items.filter { item -> CANONICAL_PARENTS_GUIDE_ORDER.none { it.first == item.category } }
        CANONICAL_PARENTS_GUIDE_ORDER.map { (catKey, catLabel) ->
            Triple(catKey, catLabel, itemsByCategory[catKey])
        } + extras.map { extra ->
            Triple(extra.category, parentsGuideCategoryTitle(extra.category), extra)
        }
    }

    val openDetailsAction = {
        if (items.isNotEmpty()) {
            onSeeAll()
        } else if (externalGuideUrl != null) {
            onOpenExternalUrl(externalGuideUrl)
        }
    }

    Spacer(modifier = Modifier.height(22.dp))
    ImdbSectionHeader(
        title = "Parents' Guide",
        actionLabel = when {
            items.isNotEmpty() -> "See all"
            externalGuideUrl != null -> "On IMDb"
            else -> null
        },
        onActionClick = openDetailsAction
    )
    Spacer(modifier = Modifier.height(10.dp))

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF181A22)),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f))
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp)) {
            if (items.isEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = openDetailsAction)
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (isLoading) {
                            "Fetching IMDb content advisories..."
                        } else {
                            "View community content advisories on IMDb"
                        },
                        fontSize = 13.5.sp,
                        color = Color(0xFFD4D4D8),
                        modifier = Modifier.weight(1f)
                    )
                    if (externalGuideUrl != null && !isLoading) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                            contentDescription = "Open IMDb Parents' Guide",
                            tint = Color(0xFF4BA3FF),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            } else {
                AnimatedVisibility(
                    visible = isExpanded,
                    enter = expandVertically(),
                    exit = shrinkVertically()
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        orderedRows.forEach { (catKey, displayName, guideItem) ->
                            val severityLabel = if (guideItem != null) dominantSeverityLevel(guideItem) else "None"
                            val barColor = parentsGuideSeverityColor(severityLabel)
                            val totalVotes = guideItem?.severityBreakdowns?.sumOf { it.voteCount } ?: 0
                            val categoryReviews = guideItem?.reviews.orEmpty()
                            val isCatExpanded = expandedCategoryKey == catKey

                            Column(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable {
                                            if (categoryReviews.isNotEmpty()) {
                                                expandedCategoryKey = if (isCatExpanded) null else catKey
                                            } else {
                                                openDetailsAction()
                                            }
                                        }
                                        .padding(vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .width(4.dp)
                                            .height(18.dp)
                                            .clip(RoundedCornerShape(2.dp))
                                            .background(barColor)
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Text(
                                        text = "$displayName: ",
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    Text(
                                        text = severityLabel,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Normal,
                                        color = Color(0xFFD4D4D8)
                                    )
                                    Spacer(modifier = Modifier.weight(1f))
                                    if (categoryReviews.isNotEmpty()) {
                                        Text(
                                            text = if (isCatExpanded) "Hide" else "${categoryReviews.size} notes",
                                            fontSize = 11.5.sp,
                                            color = Color(0xFF4BA3FF),
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    } else if (totalVotes > 1) {
                                        Text(
                                            text = "$totalVotes",
                                            fontSize = 11.5.sp,
                                            color = Color(0xFF8E8E99)
                                        )
                                    }
                                }

                                AnimatedVisibility(visible = isCatExpanded && categoryReviews.isNotEmpty()) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(start = 16.dp, top = 8.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        categoryReviews.take(4).forEachIndexed { idx, rev ->
                                            val spoilerKey = "$catKey:$idx"
                                            val isSpoilerShown = !rev.isSpoiler || spoilerKey in revealedSpoilerKeys
                                            Surface(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clickable {
                                                        if (rev.isSpoiler && !isSpoilerShown) {
                                                            revealedSpoilerKeys = revealedSpoilerKeys + spoilerKey
                                                        } else {
                                                            onSeeAll()
                                                        }
                                                    },
                                                shape = RoundedCornerShape(8.dp),
                                                color = Color.White.copy(alpha = 0.04f)
                                            ) {
                                                Text(
                                                    text = if (isSpoilerShown) rev.text else "Spoiler advisory — Tap to reveal",
                                                    fontSize = 12.5.sp,
                                                    lineHeight = 18.sp,
                                                    color = if (isSpoilerShown) Color(0xFFD4D4D8) else Color(0xFFFFB74D),
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                                                )
                                            }
                                        }
                                        if (categoryReviews.size > 4) {
                                            Text(
                                                text = "See all ${categoryReviews.size} advisories →",
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = Color(0xFF4BA3FF),
                                                modifier = Modifier
                                                    .clickable(onClick = onSeeAll)
                                                    .padding(vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (!isExpanded) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = openDetailsAction),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Content advisories across 5 categories",
                            fontSize = 13.5.sp,
                            color = Color(0xFFD4D4D8)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { isExpanded = !isExpanded }
                        .padding(vertical = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isExpanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                        contentDescription = if (isExpanded) "Collapse Parents' Guide" else "Expand Parents' Guide",
                        tint = Color(0xFFA0A0AB),
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun ImdbParentsGuideDetailDialog(
    title: String,
    parentsGuide: ImdbParentsGuideResponse,
    onDismiss: () -> Unit
) {
    val itemsByCategory = remember(parentsGuide) {
        parentsGuide.parentsGuide.orEmpty().associateBy { it.category }
    }
    val categories = remember(parentsGuide, itemsByCategory) {
        val raw = parentsGuide.parentsGuide.orEmpty()
        val extras = raw.filter { item -> CANONICAL_PARENTS_GUIDE_ORDER.none { it.first == item.category } }
        CANONICAL_PARENTS_GUIDE_ORDER.map { (key, label) ->
            label to itemsByCategory[key]
        } + extras.map { parentsGuideCategoryTitle(it.category) to it }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = Color(0xFF0E0F14)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        IconButton(onClick = onDismiss) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Back",
                                tint = Color.White
                            )
                        }
                        Column {
                            Text(
                                text = "Parents' Guide",
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                            Text(
                                text = title,
                                fontSize = 12.5.sp,
                                color = Color(0xFFA0A0AB),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close",
                            tint = Color.White
                        )
                    }
                }

                HorizontalDivider(color = Color.White.copy(alpha = 0.08f), thickness = 0.8.dp)

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    categories.forEach { (categoryName, guideItem) ->
                        val severity = dominantSeverityLevel(guideItem)
                        val barColor = parentsGuideSeverityColor(severity)
                        val breakdowns = guideItem?.severityBreakdowns.orEmpty()
                        val reviews = guideItem?.reviews.orEmpty()
                        val totalVotes = breakdowns.sumOf { it.voteCount }.coerceAtLeast(1)

                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = Color(0xFF181A22)),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f))
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(
                                            modifier = Modifier
                                                .width(4.dp)
                                                .height(18.dp)
                                                .clip(RoundedCornerShape(2.dp))
                                                .background(barColor)
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Text(
                                            text = categoryName,
                                            fontSize = 15.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White
                                        )
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = barColor.copy(alpha = 0.2f),
                                        border = BorderStroke(0.8.dp, barColor.copy(alpha = 0.6f))
                                    ) {
                                        Text(
                                            text = severity,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = barColor,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }

                                if (breakdowns.isNotEmpty()) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(6.dp)
                                            .clip(RoundedCornerShape(3.dp))
                                            .background(Color.White.copy(alpha = 0.08f))
                                    ) {
                                        listOf("none", "mild", "moderate", "severe").forEach { level ->
                                            val count = breakdowns.firstOrNull {
                                                it.severityLevel.equals(level, ignoreCase = true)
                                            }?.voteCount ?: 0
                                            if (count > 0) {
                                                Box(
                                                    modifier = Modifier
                                                        .weight(count.toFloat() / totalVotes.toFloat())
                                                        .fillMaxHeight()
                                                        .background(parentsGuideSeverityColor(level))
                                                )
                                            }
                                        }
                                    }

                                    Text(
                                        text = breakdowns.filter { it.voteCount > 0 }
                                            .joinToString(" • ") { "${it.severityLevel}: ${it.voteCount}" }
                                            .ifBlank { "No community votes yet" },
                                        fontSize = 11.5.sp,
                                        color = Color(0xFFA0A0AB)
                                    )
                                }

                                if (reviews.isNotEmpty()) {
                                    HorizontalDivider(color = Color.White.copy(alpha = 0.07f), thickness = 0.6.dp)
                                    reviews.take(12).forEachIndexed { idx, rev ->
                                        var revealSpoiler by remember(categoryName, idx) { mutableStateOf(!rev.isSpoiler) }
                                        if (rev.isSpoiler && !revealSpoiler) {
                                            Surface(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clickable { revealSpoiler = true },
                                                shape = RoundedCornerShape(10.dp),
                                                color = Color(0xFF23181A),
                                                border = BorderStroke(0.8.dp, Color(0xFFE53935).copy(alpha = 0.4f))
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(10.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.SpaceBetween
                                                ) {
                                                    Text(
                                                        text = "Spoiler advisory note hidden",
                                                        fontSize = 12.5.sp,
                                                        fontWeight = FontWeight.Medium,
                                                        color = Color(0xFFFF8A80)
                                                    )
                                                    Text(
                                                        text = "Tap to reveal",
                                                        fontSize = 11.5.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = Color.White
                                                    )
                                                }
                                            }
                                        } else {
                                            Text(
                                                text = "• ${rev.text}",
                                                fontSize = 13.sp,
                                                color = Color(0xFFE4E4E7),
                                                lineHeight = 19.sp
                                            )
                                        }
                                    }
                                } else {
                                    Text(
                                        text = "No written advisory notes reported yet.",
                                        fontSize = 12.sp,
                                        color = Color(0xFF8E8E99)
                                    )
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(20.dp))
                }
            }
        }
    }
}

@Composable
fun ImdbAwardsDetailDialog(
    title: String,
    awards: ImdbAwardNominationsResponse,
    onDismiss: () -> Unit
) {
    val items = awards.awardNominations.orEmpty()
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = Color(0xFF0E0F14)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        IconButton(onClick = onDismiss) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Back",
                                tint = Color.White
                            )
                        }
                        Column {
                            Text(
                                text = "Awards & Nominations",
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                            Text(
                                text = title,
                                fontSize = 12.5.sp,
                                color = Color(0xFFA0A0AB),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close",
                            tint = Color.White
                        )
                    }
                }

                HorizontalDivider(color = Color.White.copy(alpha = 0.08f), thickness = 0.8.dp)

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items.forEach { nom ->
                        val eventTitle = listOfNotNull(
                            nom.event?.name?.takeIf { it.isNotBlank() },
                            nom.year?.toString()
                        ).joinToString(" • ").ifBlank { "Award Event" }
                        val categoryText = nom.text?.takeIf { it.isNotBlank() }
                            ?: nom.category?.takeIf { it.isNotBlank() }
                            ?: "Recognition"
                        val nomineesText = nom.nominees.orEmpty()
                            .mapNotNull { it.displayName?.takeIf(String::isNotBlank) }
                            .joinToString(", ")

                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = Color(0xFF181A22)),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f))
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = eventTitle,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFFF5C518),
                                        modifier = Modifier.weight(1f).padding(end = 8.dp)
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = if (nom.isWinner) Color(0xFFF5C518) else Color.White.copy(alpha = 0.1f)
                                    ) {
                                        Text(
                                            text = if (nom.isWinner) "Winner" else "Nominee",
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (nom.isWinner) Color.Black else Color(0xFFD4D4D8),
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = categoryText,
                                    fontSize = 14.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White
                                )
                                if (nomineesText.isNotBlank()) {
                                    Text(
                                        text = nomineesText,
                                        fontSize = 12.5.sp,
                                        color = Color(0xFFA0A0AB)
                                    )
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(20.dp))
                }
            }
        }
    }
}

@Composable
fun ImdbBoxOfficeSection(boxOffice: ImdbBoxOffice) {
    val budget = boxOffice.productionBudget
    val worldwide = boxOffice.worldwideGross
    val domestic = boxOffice.domesticGross
    
    if (budget == null && worldwide == null && domestic == null) return
    
    Spacer(modifier = Modifier.height(22.dp))
    ImdbSectionHeader(title = "Box Office")
    Spacer(modifier = Modifier.height(10.dp))
    
    fun formatMoney(money: dev.roxy.kryptonplayer.core.data.network.models.ImdbMoney?): String? {
        if (money == null) return null
        val amountNum = money.amount.toDoubleOrNull() ?: return null
        return when {
            amountNum >= 1_000_000_000 -> String.format("$%.2f B", amountNum / 1_000_000_000)
            amountNum >= 1_000_000 -> String.format("$%.1f M", amountNum / 1_000_000)
            else -> String.format("$%,d", amountNum.toLong())
        } + " ${money.currency}"
    }
    
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = NextColors.cardColors(),
        border = NextColors.cardBorder()
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            budget?.let {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Budget", style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.6f))
                    Text(formatMoney(it) ?: "", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = Color.White)
                }
            }
            worldwide?.let {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Worldwide Gross", style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.6f))
                    Text(formatMoney(it) ?: "", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = Color(0xFF66BB6A))
                }
            }
            domestic?.let {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Domestic Gross", style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.6f))
                    Text(formatMoney(it) ?: "", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = Color.White)
                }
            }
        }
    }
}
