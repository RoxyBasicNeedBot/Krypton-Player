package dev.roxy.kryptonplayer.feature.videopicker.screens.mediapicker

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.roxy.kryptonplayer.core.data.network.models.BestOfCardEnrichment
import dev.roxy.kryptonplayer.core.data.repository.CountryInfo
import dev.roxy.kryptonplayer.core.data.repository.ForYouRepository
import dev.roxy.kryptonplayer.core.data.repository.HighlightsRepository
import dev.roxy.kryptonplayer.core.data.repository.PreferencesRepository
import dev.roxy.kryptonplayer.core.data.repository.TmdbRepository
import dev.roxy.kryptonplayer.core.model.CelebritySpotlight
import dev.roxy.kryptonplayer.core.model.EntertainmentHighlight
import dev.roxy.kryptonplayer.core.model.ForYouFeaturedItem
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import javax.inject.Inject

enum class ExploreCategory(val displayName: String) {
    POPULAR_MOVIES("Popular Movies"),
    TRENDING_TV("Your Next Watch"),
    POPULAR_ACTORS("Trending & Popular Artists"),
    UPCOMING_MOVIES("Worth The Wait"),
    TOP_RATED_MOVIES("Critically Acclaimed Movies"),
    TOP_RATED_TV("Top Rated TV Series"),
    ACTION_MOVIES("Action & Adventure"),
    COMEDY_MOVIES("Comedies & Fun"),
    SCIFI_MOVIES("Sci-Fi & Supernatural")
}

enum class BestOfCategory(
    val defaultLabel: String,
    val badgePrefix: String,
    val subtitle: String,
) {
    HOME(
        defaultLabel = "Home",
        badgePrefix = "BEST OF",
        subtitle = "Most popular movies, series, stars & regional hits synced live from TMDB",
    ),
    MOVIES(
        defaultLabel = "Most Popular Movies",
        badgePrefix = "MOST POPULAR MOVIES",
        subtitle = "Global trending films & breakout releases updated live via TMDB",
    ),
    SERIES(
        defaultLabel = "Most Popular Series",
        badgePrefix = "MOST POPULAR SERIES",
        subtitle = "Global shows with active new seasons & highest TMDB popularity",
    ),
    STARS(
        defaultLabel = "Most Popular Stars",
        badgePrefix = "MOST POPULAR STARS",
        subtitle = "Breakout actors, actresses & trending artists worldwide",
    ),
    REGIONAL_MOVIES(
        defaultLabel = "Indian Movies",
        badgePrefix = "POPULAR REGIONAL MOVIES",
        subtitle = "Most popular theatrical & OTT films detected for your region",
    ),
    REGIONAL_SERIES(
        defaultLabel = "Indian Series",
        badgePrefix = "POPULAR REGIONAL SERIES",
        subtitle = "Most-watched web series & new seasons in your region",
    );

    fun resolveTabLabel(regionalAdjective: String): String = when (this) {
        REGIONAL_MOVIES -> "$regionalAdjective Movies"
        REGIONAL_SERIES -> "$regionalAdjective Series"
        else -> defaultLabel
    }

    fun resolveBadgePrefix(regionalAdjective: String): String = when (this) {
        REGIONAL_MOVIES -> "POPULAR ${regionalAdjective.uppercase()} MOVIES"
        REGIONAL_SERIES -> "POPULAR ${regionalAdjective.uppercase()} SERIES"
        else -> badgePrefix
    }

    fun resolveSubtitle(countryName: String, regionalAdjective: String): String = when (this) {
        REGIONAL_MOVIES -> "Live TMDB trending & popular $regionalAdjective movies based on your region ($countryName)"
        REGIONAL_SERIES -> "Live TMDB trending & popular $regionalAdjective series based on your region ($countryName)"
        else -> subtitle
    }
}

private fun countryToAdjective(country: CountryInfo): String {
    return when (country.countryCode.uppercase()) {
        "IN" -> "Indian"
        "US" -> "US"
        "GB", "UK" -> "British"
        "JP" -> "Japanese"
        "KR" -> "Korean"
        "CN" -> "Chinese"
        "FR" -> "French"
        "DE" -> "German"
        "ES" -> "Spanish"
        "IT" -> "Italian"
        "CA" -> "Canadian"
        "AU" -> "Australian"
        "BR" -> "Brazilian"
        "MX" -> "Mexican"
        "RU" -> "Russian"
        "TR" -> "Turkish"
        "ID" -> "Indonesian"
        "TH" -> "Thai"
        else -> country.countryName.ifBlank { country.countryCode }
    }
}

data class BestOfStarUi(
    val id: Int,
    val name: String,
    val profilePath: String?,
    val department: String?,
    val knownForTitles: List<String> = emptyList(),
    val isBreakout: Boolean = false,
    val popularity: Double = 0.0,
)

sealed interface ExploreItem {
    val id: Int
    val uniqueKey: String
        get() = when (this) {
            is MovieItem -> "tmdb_movie_$id"
            is TvShowItem -> "tmdb_tv_$id"
            is ActorItem -> "tmdb_actor_$id"
        }

    data class MovieItem(
        override val id: Int,
        val title: String,
        val posterPath: String?,
        val rating: Double,
        val releaseDate: String?,
        val backdropPath: String? = null,
        val overview: String? = null,
        val genreIds: List<Int> = emptyList(),
        val voteCount: Int = 0
    ) : ExploreItem

    data class TvShowItem(
        override val id: Int,
        val name: String,
        val posterPath: String?,
        val rating: Double,
        val firstAirDate: String?,
        val backdropPath: String? = null,
        val overview: String? = null,
        val genreIds: List<Int> = emptyList(),
        val voteCount: Int = 0
    ) : ExploreItem

    data class ActorItem(
        override val id: Int,
        val name: String,
        val profilePath: String?,
        val department: String?
    ) : ExploreItem
}


@HiltViewModel
class TmdbExploreViewModel @Inject constructor(
    private val tmdbRepository: TmdbRepository,
    private val forYouRepository: ForYouRepository,
    private val highlightsRepository: HighlightsRepository,
    private val preferencesRepository: PreferencesRepository,
) : ViewModel() {

    private val initialPrefs = preferencesRepository.applicationPreferences.value
    private val _uiState = MutableStateFlow(
        TmdbExploreUiState(
            selectedInterests = initialPrefs.highlightInterests,
            hideHighlightsIntro = initialPrefs.hideHighlightsIntroCard,
        )
    )
    val uiState: StateFlow<TmdbExploreUiState> = _uiState.asStateFlow()

    private var highlightEnrichJob: Job? = null
    private var highlightsRefreshJob: Job? = null
    private var bestOfRefreshJob: Job? = null
    private val loadedBestOfTabs = mutableSetOf<BestOfCategory>()
    private val enrichSemaphore = Semaphore(4)
    private val enrichingCardKeys = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    init {
        viewModelScope.launch {
            preferencesRepository.applicationPreferences
                .map { it.highlightInterests to it.hideHighlightsIntroCard }
                .distinctUntilChanged()
                .collect { (interests, hideIntro) ->
                    _uiState.update {
                        it.copy(
                            selectedInterests = interests,
                            hideHighlightsIntro = hideIntro,
                        )
                    }
                }
        }
        val cachedHighlights = highlightsRepository.getCachedHighlights(initialPrefs.highlightInterests)
        val cachedCelebrities = highlightsRepository.getCachedCelebrities()
        if (cachedHighlights.isNotEmpty() || cachedCelebrities.isNotEmpty()) {
            _uiState.update {
                it.copy(
                    highlights = cachedHighlights.ifEmpty { it.highlights },
                    celebrities = cachedCelebrities.ifEmpty { it.celebrities },
                )
            }
        }
        fetchAllData()
    }

    fun showSeeAll(category: ExploreCategory) {
        _uiState.update { it.copy(activeSeeAllCategory = category) }
    }

    fun clearSeeAll() {
        _uiState.update { it.copy(activeSeeAllCategory = null) }
    }

    fun selectBestOfCategory(category: BestOfCategory) {
        _uiState.update { it.copy(selectedBestOfCategory = category) }
        val state = _uiState.value
        val needsLoad = category !in loadedBestOfTabs || when (category) {
            BestOfCategory.HOME -> state.bestOfMovies.isEmpty() || state.bestOfSeries.isEmpty() ||
                state.bestOfRegionalMovies.isEmpty() || state.bestOfRegionalSeries.isEmpty()
            BestOfCategory.SERIES -> state.bestOfSeries.isEmpty()
            BestOfCategory.MOVIES -> state.bestOfMovies.isEmpty()
            BestOfCategory.STARS -> state.bestOfStars.isEmpty()
            BestOfCategory.REGIONAL_MOVIES -> state.bestOfRegionalMovies.isEmpty()
            BestOfCategory.REGIONAL_SERIES -> state.bestOfRegionalSeries.isEmpty()
        }
        if (needsLoad) {
            refreshBestOf(targetCategory = category)
        }
    }

    fun ensureBestOfCardEnriched(id: Int, isTvShow: Boolean) {
        if (id == 0) return
        val key = "${if (isTvShow) "tv" else "movie"}_$id"
        if (_uiState.value.bestOfEnrichments.containsKey(key) || !enrichingCardKeys.add(key)) return

        viewModelScope.launch {
            try {
                enrichSemaphore.withPermit {
                    val region = _uiState.value.countryCode.ifBlank {
                        highlightsRepository.getCurrentCountry().countryCode
                    }
                    val enrichment = tmdbRepository.getBestOfCardEnrichment(id, isTvShow, region).getOrNull()
                    if (enrichment != null) {
                        _uiState.update { st ->
                            st.copy(bestOfEnrichments = st.bestOfEnrichments + (key to enrichment))
                        }
                    }
                }
            } finally {
                enrichingCardKeys.remove(key)
            }
        }
    }

    private suspend fun fetchMoviesChart(regionalCode: String? = null): List<ExploreItem.MovieItem> {
        val res = if (regionalCode != null) {
            tmdbRepository.getBestOfRegionalMovies(regionalCode)
        } else {
            tmdbRepository.getBestOfMovies()
        }
        return res.getOrNull().orEmpty()
            .map {
                ExploreItem.MovieItem(
                    id = it.id,
                    title = it.title,
                    posterPath = it.poster_path,
                    rating = it.vote_average,
                    releaseDate = it.release_date,
                    backdropPath = it.backdrop_path,
                    overview = it.overview,
                    genreIds = it.genre_ids.orEmpty(),
                    voteCount = it.vote_count ?: 0
                )
            }.distinctBy { it.uniqueKey }.take(25)
    }

    private suspend fun fetchSeriesChart(regionalCode: String? = null): List<ExploreItem.TvShowItem> {
        val res = if (regionalCode != null) {
            tmdbRepository.getBestOfRegionalSeries(regionalCode)
        } else {
            tmdbRepository.getBestOfSeries()
        }
        return res.getOrNull().orEmpty()
            .map {
                ExploreItem.TvShowItem(
                    id = it.id,
                    name = it.name,
                    posterPath = it.poster_path,
                    rating = it.vote_average,
                    firstAirDate = it.first_air_date,
                    backdropPath = it.backdrop_path,
                    overview = it.overview,
                    genreIds = it.genre_ids.orEmpty(),
                    voteCount = it.vote_count ?: 0
                )
            }.distinctBy { it.uniqueKey }.take(25)
    }

    private suspend fun fetchStarsChart(): List<BestOfStarUi> {
        val dailyIds = tmdbRepository.getTrendingPeople("day", 1).getOrNull()
            .orEmpty().take(12).map { it.id }.toSet()
        return tmdbRepository.getPopularPeople(1).getOrNull().orEmpty()
            .mapIndexed { idx, p ->
                val knownFor = p.known_for.orEmpty()
                    .mapNotNull { credit -> (credit.title ?: credit.name)?.takeIf { t -> t.isNotBlank() } }
                    .distinct()
                    .take(2)
                BestOfStarUi(
                    id = p.id,
                    name = p.name,
                    profilePath = p.profile_path,
                    department = p.known_for_department,
                    knownForTitles = knownFor,
                    isBreakout = (p.id in dailyIds && idx < 15) || idx < 3,
                    popularity = p.popularity ?: 0.0,
                )
            }.distinctBy { it.id }.take(30)
    }

    fun refreshBestOf(targetCategory: BestOfCategory? = null) {
        bestOfRefreshJob?.cancel()
        bestOfRefreshJob = viewModelScope.launch {
            _uiState.update { it.copy(isRefreshingBestOf = true) }
            try {
                val country = highlightsRepository.getCurrentCountry()
                val regionalAdjective = countryToAdjective(country)
                _uiState.update {
                    it.copy(
                        countryCode = country.countryCode,
                        countryName = country.countryName,
                        regionalAdjective = regionalAdjective,
                    )
                }

                val categoryToFetch = targetCategory ?: _uiState.value.selectedBestOfCategory
                when (categoryToFetch) {
                    BestOfCategory.HOME -> coroutineScope {
                        val seriesDef = async { fetchSeriesChart() }
                        val moviesDef = async { fetchMoviesChart() }
                        val starsDef = async { fetchStarsChart() }
                        val regMoviesDef = async { fetchMoviesChart(country.countryCode) }
                        val regSeriesDef = async { fetchSeriesChart(country.countryCode) }

                        val sList = seriesDef.await()
                        val mList = moviesDef.await()
                        val stList = starsDef.await()
                        val rmList = regMoviesDef.await()
                        val rsList = regSeriesDef.await()

                        if (sList.isNotEmpty()) loadedBestOfTabs.add(BestOfCategory.SERIES)
                        if (mList.isNotEmpty()) loadedBestOfTabs.add(BestOfCategory.MOVIES)
                        if (stList.isNotEmpty()) loadedBestOfTabs.add(BestOfCategory.STARS)
                        if (rmList.isNotEmpty()) loadedBestOfTabs.add(BestOfCategory.REGIONAL_MOVIES)
                        if (rsList.isNotEmpty()) loadedBestOfTabs.add(BestOfCategory.REGIONAL_SERIES)
                        loadedBestOfTabs.add(BestOfCategory.HOME)

                        _uiState.update { st ->
                            st.copy(
                                bestOfSeries = sList.ifEmpty { st.bestOfSeries },
                                bestOfMovies = mList.ifEmpty { st.bestOfMovies },
                                bestOfStars = stList.ifEmpty { st.bestOfStars },
                                bestOfRegionalMovies = rmList.ifEmpty { st.bestOfRegionalMovies },
                                bestOfRegionalSeries = rsList.ifEmpty { st.bestOfRegionalSeries },
                            )
                        }
                    }
                    BestOfCategory.SERIES -> {
                        val list = fetchSeriesChart()
                        if (list.isNotEmpty()) {
                            loadedBestOfTabs.add(BestOfCategory.SERIES)
                            _uiState.update { it.copy(bestOfSeries = list) }
                        }
                    }
                    BestOfCategory.MOVIES -> {
                        val list = fetchMoviesChart()
                        if (list.isNotEmpty()) {
                            loadedBestOfTabs.add(BestOfCategory.MOVIES)
                            _uiState.update { it.copy(bestOfMovies = list) }
                        }
                    }
                    BestOfCategory.STARS -> {
                        val list = fetchStarsChart()
                        if (list.isNotEmpty()) {
                            loadedBestOfTabs.add(BestOfCategory.STARS)
                            _uiState.update { it.copy(bestOfStars = list) }
                        }
                    }
                    BestOfCategory.REGIONAL_MOVIES -> {
                        val list = fetchMoviesChart(country.countryCode)
                        if (list.isNotEmpty()) {
                            loadedBestOfTabs.add(BestOfCategory.REGIONAL_MOVIES)
                            _uiState.update { it.copy(bestOfRegionalMovies = list) }
                        }
                    }
                    BestOfCategory.REGIONAL_SERIES -> {
                        val list = fetchSeriesChart(country.countryCode)
                        if (list.isNotEmpty()) {
                            loadedBestOfTabs.add(BestOfCategory.REGIONAL_SERIES)
                            _uiState.update { it.copy(bestOfRegionalSeries = list) }
                        }
                    }
                }
            } finally {
                _uiState.update { it.copy(isRefreshingBestOf = false) }
            }
        }
    }

    fun toggleInterest(interest: String) {
        val clean = interest.trim()
        if (clean.isBlank()) return
        viewModelScope.launch {
            var updatedList = emptyList<String>()
            preferencesRepository.updateApplicationPreferences { prefs ->
                val exists = prefs.highlightInterests.any { it.equals(clean, ignoreCase = true) }
                updatedList = if (exists) {
                    prefs.highlightInterests.filterNot { it.equals(clean, ignoreCase = true) }
                } else {
                    (prefs.highlightInterests + clean).distinctBy { it.lowercase() }
                }
                prefs.copy(highlightInterests = updatedList)
            }
            refreshHighlights(updatedList)
        }
    }

    fun addCustomInterest(rawInterest: String) {
        val clean = rawInterest.trim()
        if (clean.isBlank()) return
        viewModelScope.launch {
            var updatedList = emptyList<String>()
            preferencesRepository.updateApplicationPreferences { prefs ->
                val exists = prefs.highlightInterests.any { it.equals(clean, ignoreCase = true) }
                updatedList = if (exists) {
                    prefs.highlightInterests
                } else {
                    prefs.highlightInterests + clean
                }
                prefs.copy(highlightInterests = updatedList)
            }
            refreshHighlights(updatedList)
        }
    }

    fun dismissHighlightsIntro() {
        viewModelScope.launch {
            preferencesRepository.updateApplicationPreferences { prefs ->
                prefs.copy(hideHighlightsIntroCard = true)
            }
        }
    }

    fun refreshHighlights(interestsOverride: List<String>? = null) {
        val targetInterests = interestsOverride ?: _uiState.value.selectedInterests
        highlightsRefreshJob?.cancel()
        highlightsRefreshJob = viewModelScope.launch {
            _uiState.update { it.copy(isRefreshingHighlights = true) }
            try {
                val highlightsDeferred = async { highlightsRepository.getHighlights(targetInterests, forceRefresh = true).getOrElse { _uiState.value.highlights } }
                val celebsDeferred = async { highlightsRepository.getCelebritySpotlights(forceRefresh = true).getOrElse { _uiState.value.celebrities } }
                val refreshedHighlights = highlightsDeferred.await()
                val refreshedCelebs = celebsDeferred.await()
                _uiState.update {
                    it.copy(
                        highlights = refreshedHighlights,
                        celebrities = refreshedCelebs,
                        isRefreshingHighlights = false,
                    )
                }
            } catch (_: Exception) {
                _uiState.update { it.copy(isRefreshingHighlights = false) }
            }
        }
    }

    fun openHighlight(highlight: EntertainmentHighlight) {
        val currentFeed = _uiState.value.highlights
        val related = computeRelatedHighlights(highlight, currentFeed)
        _uiState.update {
            it.copy(
                activeHighlightDetail = highlight,
                relatedHighlights = related,
                isLoadingHighlightDetail = true,
            )
        }
        highlightEnrichJob?.cancel()
        highlightEnrichJob = viewModelScope.launch {
            try {
                val enriched = highlightsRepository.enrichHighlightDetails(highlight)
                _uiState.update { state ->
                    // Only apply if user still has this same highlight open
                    val isStillOpen = state.activeHighlightDetail?.id == highlight.id
                    state.copy(
                        highlights = state.highlights.map { item -> if (item.id == enriched.id) enriched else item },
                        activeHighlightDetail = if (isStillOpen) enriched else state.activeHighlightDetail,
                        relatedHighlights = if (isStillOpen) computeRelatedHighlights(enriched, state.highlights) else state.relatedHighlights,
                        isLoadingHighlightDetail = if (isStillOpen) false else state.isLoadingHighlightDetail,
                    )
                }
            } catch (_: Exception) {
                _uiState.update { it.copy(isLoadingHighlightDetail = false) }
            }
        }
    }

    fun closeHighlight() {
        highlightEnrichJob?.cancel()
        _uiState.update {
            it.copy(
                activeHighlightDetail = null,
                isLoadingHighlightDetail = false,
            )
        }
    }

    private fun computeRelatedHighlights(
        target: EntertainmentHighlight,
        pool: List<EntertainmentHighlight>,
    ): List<EntertainmentHighlight> {
        val targetTags = (target.tags + target.matchedInterests + listOf(target.topicChip))
            .map { it.trim().lowercase() }
            .filter { it.isNotBlank() }
            .toSet()

        return pool.asSequence()
            .filter { it.id != target.id }
            .sortedByDescending { candidate ->
                var score = 0
                if (target.tmdbId != null && candidate.tmdbId == target.tmdbId) score += 100
                if (!target.topicChip.isBlank() && candidate.topicChip.equals(target.topicChip, ignoreCase = true)) score += 60
                val candTags = (candidate.tags + candidate.matchedInterests + listOf(candidate.topicChip))
                    .map { it.trim().lowercase() }
                score += candTags.count { it in targetTags } * 20
                if (candidate.category == target.category) score += 10
                if (!candidate.bannerUrl.isNullOrBlank()) score += 5
                score
            }
            .take(5)
            .toList()
    }

    private var exploreLoadJob: Job? = null

    fun fetchAllData(forceRefresh: Boolean = false) {
        if (!forceRefresh && (_uiState.value.trending.isNotEmpty() || _uiState.value.popularMovies.isNotEmpty())) {
            return
        }
        exploreLoadJob?.cancel()
        val activeInterests = _uiState.value.selectedInterests
        val hasCachedExplore = _uiState.value.trending.isNotEmpty() || _uiState.value.popularMovies.isNotEmpty()
        val hasCachedHighlights = _uiState.value.highlights.isNotEmpty()
        _uiState.update {
            it.copy(
                isLoading = !hasCachedExplore,
                isRefreshingHighlights = forceRefresh || !hasCachedHighlights,
                isRefreshingBestOf = forceRefresh || it.bestOfMovies.isEmpty() || it.bestOfSeries.isEmpty(),
                error = null,
            )
        }

        // Progressive multi-lane loading: Explore renders the instant Lane 1 arrives (~250-400ms),
        // while secondary rows, Highlights, and Best Of stream in independently with zero blocking.
        exploreLoadJob = viewModelScope.launch {
            val errorFlag = java.util.concurrent.atomic.AtomicBoolean(false)
            val firstError = java.util.concurrent.atomic.AtomicReference("")
            val lane1Remaining = java.util.concurrent.atomic.AtomicInteger(2)

            fun recordErr(msg: String) {
                errorFlag.set(true)
                firstError.compareAndSet("", msg)
            }

            fun finishCriticalItem() {
                if (lane1Remaining.decrementAndGet() <= 0) {
                    _uiState.update { st ->
                        if (st.trending.isEmpty() && st.popularMovies.isEmpty() && errorFlag.get()) {
                            st.copy(isLoading = false, error = firstError.get().ifBlank { "Failed to load Explore" })
                        } else {
                            st.copy(isLoading = false)
                        }
                    }
                }
            }

            // Lane 1A: Trending -> immediately unlocks hero + builds ForYou locally (zero duplicate call!)
            launch {
                val res = runCatching { tmdbRepository.getTrendingMovies() }.getOrElse { Result.failure(it) }
                val raw = res.getOrElse {
                    recordErr(it.localizedMessage ?: "Failed to fetch trending")
                    emptyList()
                }
                val items = raw.map {
                    ExploreItem.MovieItem(it.id, it.title, it.poster_path, it.vote_average, it.release_date, it.backdrop_path, it.overview)
                }.distinctBy { it.uniqueKey }
                if (items.isNotEmpty()) {
                    val countryName = _uiState.value.countryName.ifBlank { "your region" }
                    val forYou = raw.take(6).mapIndexedNotNull { idx, movie ->
                        val backdrop = movie.backdrop_path?.let { "https://image.tmdb.org/t/p/original$it" }
                            ?: movie.poster_path?.let { "https://image.tmdb.org/t/p/original$it" }
                        if (backdrop.isNullOrBlank()) null else ForYouFeaturedItem(
                            id = "foryou_${movie.id}",
                            title = movie.title,
                            tagline = "Trending #1 in $countryName",
                            overview = movie.overview?.takeIf { o -> o.isNotBlank() }
                                ?: "Trending spotlight synced live from TMDB.",
                            backdropUrl = backdrop,
                            posterUrl = movie.poster_path?.let { "https://image.tmdb.org/t/p/w780$it" },
                            rating = movie.vote_average.toFloat(),
                            matchScore = 90 + ((idx * 3) % 9),
                            releaseYear = movie.release_date?.take(4) ?: "2026",
                            ageRating = if (movie.vote_average >= 8.0) "U/A 16+" else "U",
                            qualityBadges = listOf("4K UHD", "Dolby Vision", "Dolby Atmos 5.1"),
                            genres = listOf("Action", "Drama", "Thriller"),
                            isHotstarSpecial = true,
                        )
                    }
                    _uiState.update { st ->
                        st.copy(
                            trending = items,
                            forYouItems = if (forYou.isNotEmpty()) forYou else st.forYouItems,
                            isLoading = false,
                            error = null,
                            categoryPages = ExploreCategory.values().associateWith { 1 },
                            hasReachedEnd = emptyMap(),
                        )
                    }
                }
                finishCriticalItem()
            }

            // Lane 1B: Popular Movies -> unlocks Explore immediately & seeds Best Of Movies fallback
            launch {
                val res = runCatching { tmdbRepository.getPopularMovies() }.getOrElse { Result.failure(it) }
                val items = res.getOrElse {
                    recordErr(it.localizedMessage ?: "Failed to fetch popular movies")
                    emptyList()
                }.map {
                    ExploreItem.MovieItem(it.id, it.title, it.poster_path, it.vote_average, it.release_date, it.backdrop_path, it.overview)
                }.distinctBy { it.uniqueKey }
                if (items.isNotEmpty()) {
                    _uiState.update { st ->
                        st.copy(
                            popularMovies = items,
                            bestOfMovies = st.bestOfMovies.ifEmpty { items.take(20) },
                            isLoading = false,
                            error = null,
                        )
                    }
                }
                finishCriticalItem()
            }

            // Lane 1C: Trending TV Shows
            launch {
                val items = runCatching { tmdbRepository.getTrendingTvShows() }.getOrNull()
                    ?.getOrNull().orEmpty()
                    .map { ExploreItem.TvShowItem(it.id, it.name, it.poster_path, it.vote_average, it.first_air_date, it.backdrop_path, it.overview) }
                    .distinctBy { it.uniqueKey }
                if (items.isNotEmpty()) {
                    _uiState.update { st ->
                        st.copy(
                            popularTvShows = items,
                            bestOfSeries = st.bestOfSeries.ifEmpty { items.take(20) },
                        )
                    }
                }
            }

            // Lane 1D: Popular Actors -> also seeds Best Of Stars (zero duplicate call!)
            launch {
                val raw = runCatching { tmdbRepository.getPopularPeople() }.getOrNull()
                    ?.getOrNull().orEmpty()
                if (raw.isNotEmpty()) {
                    val actors = raw.map { ExploreItem.ActorItem(it.id, it.name, it.profile_path, it.known_for_department) }
                        .distinctBy { it.uniqueKey }
                    val stars = raw.mapIndexed { idx, p ->
                        val knownFor = p.known_for.orEmpty()
                            .mapNotNull { credit -> (credit.title ?: credit.name)?.takeIf { t -> t.isNotBlank() } }
                            .distinct()
                            .take(2)
                        BestOfStarUi(
                            id = p.id,
                            name = p.name,
                            profilePath = p.profile_path,
                            department = p.known_for_department,
                            knownForTitles = knownFor,
                            isBreakout = idx < 8,
                            popularity = p.popularity ?: 0.0,
                        )
                    }.distinctBy { it.id }.take(30)
                    loadedBestOfTabs.add(BestOfCategory.STARS)
                    _uiState.update { st ->
                        st.copy(
                            popularActors = actors,
                            bestOfStars = stars.ifEmpty { st.bestOfStars },
                        )
                    }
                }
            }

            // Lane 2: Secondary Explore rows (each updates UI independently as soon as it arrives)
            launch {
                val items = runCatching { tmdbRepository.getUpcomingMovies() }.getOrNull()?.getOrNull().orEmpty()
                    .map { ExploreItem.MovieItem(it.id, it.title, it.poster_path, it.vote_average, it.release_date, it.backdrop_path, it.overview) }
                    .distinctBy { it.uniqueKey }
                if (items.isNotEmpty()) _uiState.update { it.copy(upcomingMovies = items) }
            }
            launch {
                val items = runCatching { tmdbRepository.getTopRatedMovies() }.getOrNull()?.getOrNull().orEmpty()
                    .map { ExploreItem.MovieItem(it.id, it.title, it.poster_path, it.vote_average, it.release_date, it.backdrop_path, it.overview) }
                    .distinctBy { it.uniqueKey }
                if (items.isNotEmpty()) _uiState.update { it.copy(topRatedMovies = items) }
            }
            launch {
                val items = runCatching { tmdbRepository.getTopRatedTvShows() }.getOrNull()?.getOrNull().orEmpty()
                    .map { ExploreItem.TvShowItem(it.id, it.name, it.poster_path, it.vote_average, it.first_air_date, it.backdrop_path, it.overview) }
                    .distinctBy { it.uniqueKey }
                if (items.isNotEmpty()) _uiState.update { it.copy(topRatedTvShows = items) }
            }
            launch {
                val items = runCatching { tmdbRepository.discoverMovies("28") }.getOrNull()?.getOrNull().orEmpty()
                    .map { ExploreItem.MovieItem(it.id, it.title, it.poster_path, it.vote_average, it.release_date, it.backdrop_path, it.overview) }
                    .distinctBy { it.uniqueKey }
                if (items.isNotEmpty()) _uiState.update { it.copy(actionMovies = items) }
            }
            launch {
                val items = runCatching { tmdbRepository.discoverMovies("35") }.getOrNull()?.getOrNull().orEmpty()
                    .map { ExploreItem.MovieItem(it.id, it.title, it.poster_path, it.vote_average, it.release_date, it.backdrop_path, it.overview) }
                    .distinctBy { it.uniqueKey }
                if (items.isNotEmpty()) _uiState.update { it.copy(comedyMovies = items) }
            }
            launch {
                val items = runCatching { tmdbRepository.discoverMovies("878") }.getOrNull()?.getOrNull().orEmpty()
                    .map { ExploreItem.MovieItem(it.id, it.title, it.poster_path, it.vote_average, it.release_date, it.backdrop_path, it.overview, it.genre_ids.orEmpty(), it.vote_count ?: 0) }
                    .distinctBy { it.uniqueKey }
                if (items.isNotEmpty()) _uiState.update { it.copy(scifiMovies = items) }
            }

            // Lane 3: Highlights & Celebrities (completely independent, never blocks Explore!)
            launch {
                try {
                    val countryDeferred = async { highlightsRepository.getCurrentCountry() }
                    val highlightsDeferred = async { highlightsRepository.getHighlights(activeInterests, forceRefresh).getOrElse { emptyList() } }
                    val celebsDeferred = async { highlightsRepository.getCelebritySpotlights(forceRefresh).getOrElse { emptyList() } }

                    val detectedCountry = countryDeferred.await()
                    _uiState.update {
                        it.copy(
                            countryCode = detectedCountry.countryCode,
                            countryName = detectedCountry.countryName,
                            regionalAdjective = countryToAdjective(detectedCountry),
                        )
                    }
                    val hl = highlightsDeferred.await()
                    val cel = celebsDeferred.await()
                    _uiState.update { st ->
                        st.copy(
                            highlights = hl.ifEmpty { st.highlights },
                            celebrities = cel.ifEmpty { st.celebrities },
                            isRefreshingHighlights = false,
                        )
                    }
                } catch (_: Exception) {
                    _uiState.update { it.copy(isRefreshingHighlights = false) }
                }
            }

            // Lane 4: Best Of charts (completely independent, streams each chart as it lands!)
            launch {
                try {
                    val detectedCountry = highlightsRepository.getCurrentCountry()
                    _uiState.update {
                        it.copy(
                            countryCode = detectedCountry.countryCode,
                            countryName = detectedCountry.countryName,
                            regionalAdjective = countryToAdjective(detectedCountry),
                        )
                    }
                    coroutineScope {
                        launch {
                            val list = fetchSeriesChart()
                            if (list.isNotEmpty()) {
                                loadedBestOfTabs.add(BestOfCategory.SERIES)
                                loadedBestOfTabs.add(BestOfCategory.HOME)
                                _uiState.update { it.copy(bestOfSeries = list) }
                            }
                        }
                        launch {
                            val list = fetchMoviesChart()
                            if (list.isNotEmpty()) {
                                loadedBestOfTabs.add(BestOfCategory.MOVIES)
                                loadedBestOfTabs.add(BestOfCategory.HOME)
                                _uiState.update { it.copy(bestOfMovies = list) }
                            }
                        }
                        launch {
                            val list = fetchMoviesChart(detectedCountry.countryCode)
                            if (list.isNotEmpty()) {
                                loadedBestOfTabs.add(BestOfCategory.REGIONAL_MOVIES)
                                _uiState.update { it.copy(bestOfRegionalMovies = list) }
                            }
                        }
                        launch {
                            val list = fetchSeriesChart(detectedCountry.countryCode)
                            if (list.isNotEmpty()) {
                                loadedBestOfTabs.add(BestOfCategory.REGIONAL_SERIES)
                                _uiState.update { it.copy(bestOfRegionalSeries = list) }
                            }
                        }
                    }
                } finally {
                    _uiState.update { it.copy(isRefreshingBestOf = false) }
                }
            }
        }
    }

    fun loadNextPage(category: ExploreCategory) {
        val currentState = _uiState.value
        if (currentState.isLoadingMore || currentState.hasReachedEnd[category] == true) return

        val currentPage = currentState.categoryPages[category] ?: 1
        val nextPage = currentPage + 1

        _uiState.update { it.copy(isLoadingMore = true) }

        viewModelScope.launch {
            try {
                val result = when (category) {
                    ExploreCategory.POPULAR_MOVIES -> tmdbRepository.getPopularMovies(nextPage).map { list ->
                        list.map { ExploreItem.MovieItem(it.id, it.title, it.poster_path, it.vote_average, it.release_date, it.backdrop_path, it.overview) }
                    }
                    ExploreCategory.TRENDING_TV -> tmdbRepository.getTrendingTvShows(nextPage).map { list ->
                        list.map { ExploreItem.TvShowItem(it.id, it.name, it.poster_path, it.vote_average, it.first_air_date, it.backdrop_path, it.overview) }
                    }
                    ExploreCategory.POPULAR_ACTORS -> tmdbRepository.getPopularPeople(nextPage).map { list ->
                        list.map { ExploreItem.ActorItem(it.id, it.name, it.profile_path, it.known_for_department) }
                    }
                    ExploreCategory.UPCOMING_MOVIES -> tmdbRepository.getUpcomingMovies(nextPage).map { list ->
                        list.map { ExploreItem.MovieItem(it.id, it.title, it.poster_path, it.vote_average, it.release_date, it.backdrop_path, it.overview) }
                    }
                    ExploreCategory.TOP_RATED_MOVIES -> tmdbRepository.getTopRatedMovies(nextPage).map { list ->
                        list.map { ExploreItem.MovieItem(it.id, it.title, it.poster_path, it.vote_average, it.release_date, it.backdrop_path, it.overview) }
                    }
                    ExploreCategory.TOP_RATED_TV -> tmdbRepository.getTopRatedTvShows(nextPage).map { list ->
                        list.map { ExploreItem.TvShowItem(it.id, it.name, it.poster_path, it.vote_average, it.first_air_date, it.backdrop_path, it.overview) }
                    }
                    ExploreCategory.ACTION_MOVIES -> tmdbRepository.discoverMovies("28", nextPage).map { list ->
                        list.map { ExploreItem.MovieItem(it.id, it.title, it.poster_path, it.vote_average, it.release_date, it.backdrop_path, it.overview) }
                    }
                    ExploreCategory.COMEDY_MOVIES -> tmdbRepository.discoverMovies("35", nextPage).map { list ->
                        list.map { ExploreItem.MovieItem(it.id, it.title, it.poster_path, it.vote_average, it.release_date, it.backdrop_path, it.overview) }
                    }
                    ExploreCategory.SCIFI_MOVIES -> tmdbRepository.discoverMovies("878", nextPage).map { list ->
                        list.map { ExploreItem.MovieItem(it.id, it.title, it.poster_path, it.vote_average, it.release_date, it.backdrop_path, it.overview) }
                    }
                }

                result.onSuccess { newItems ->
                    _uiState.update { state ->
                        val currentList = when (category) {
                            ExploreCategory.POPULAR_MOVIES -> state.popularMovies
                            ExploreCategory.TRENDING_TV -> state.popularTvShows
                            ExploreCategory.POPULAR_ACTORS -> state.popularActors
                            ExploreCategory.UPCOMING_MOVIES -> state.upcomingMovies
                            ExploreCategory.TOP_RATED_MOVIES -> state.topRatedMovies
                            ExploreCategory.TOP_RATED_TV -> state.topRatedTvShows
                            ExploreCategory.ACTION_MOVIES -> state.actionMovies
                            ExploreCategory.COMEDY_MOVIES -> state.comedyMovies
                            ExploreCategory.SCIFI_MOVIES -> state.scifiMovies
                        }
                        val existingKeys = currentList.map { it.uniqueKey }.toSet()
                        val uniqueNewItems = newItems.filterNot { it.uniqueKey in existingKeys }.distinctBy { it.uniqueKey }

                        if (newItems.isEmpty() || uniqueNewItems.isEmpty()) {
                            state.copy(
                                isLoadingMore = false,
                                hasReachedEnd = state.hasReachedEnd + (category to true)
                            )
                        } else {
                            val updatedList = currentList + uniqueNewItems
                            state.copy(
                                isLoadingMore = false,
                                popularMovies = if (category == ExploreCategory.POPULAR_MOVIES) updatedList else state.popularMovies,
                                popularTvShows = if (category == ExploreCategory.TRENDING_TV) updatedList else state.popularTvShows,
                                popularActors = if (category == ExploreCategory.POPULAR_ACTORS) updatedList else state.popularActors,
                                upcomingMovies = if (category == ExploreCategory.UPCOMING_MOVIES) updatedList else state.upcomingMovies,
                                topRatedMovies = if (category == ExploreCategory.TOP_RATED_MOVIES) updatedList else state.topRatedMovies,
                                topRatedTvShows = if (category == ExploreCategory.TOP_RATED_TV) updatedList else state.topRatedTvShows,
                                actionMovies = if (category == ExploreCategory.ACTION_MOVIES) updatedList else state.actionMovies,
                                comedyMovies = if (category == ExploreCategory.COMEDY_MOVIES) updatedList else state.comedyMovies,
                                scifiMovies = if (category == ExploreCategory.SCIFI_MOVIES) updatedList else state.scifiMovies,
                                categoryPages = state.categoryPages + (category to nextPage)
                            )
                        }
                    }
                }.onFailure {
                    _uiState.update { it.copy(isLoadingMore = false) }
                }
            } catch (e: Exception) {
                _uiState.update { it.copy(isLoadingMore = false) }
            }
        }
    }
}

data class TmdbExploreUiState(
    val forYouItems: List<ForYouFeaturedItem> = emptyList(),
    val highlights: List<EntertainmentHighlight> = emptyList(),
    val celebrities: List<CelebritySpotlight> = emptyList(),
    val trending: List<ExploreItem> = emptyList(),
    val popularMovies: List<ExploreItem> = emptyList(),
    val popularTvShows: List<ExploreItem> = emptyList(),
    val popularActors: List<ExploreItem> = emptyList(),
    val upcomingMovies: List<ExploreItem> = emptyList(),
    val topRatedMovies: List<ExploreItem> = emptyList(),
    val topRatedTvShows: List<ExploreItem> = emptyList(),
    val actionMovies: List<ExploreItem> = emptyList(),
    val comedyMovies: List<ExploreItem> = emptyList(),
    val scifiMovies: List<ExploreItem> = emptyList(),
    val isLoading: Boolean = true,
    val isLoadingMore: Boolean = false,
    val error: String? = null,
    val activeSeeAllCategory: ExploreCategory? = null,
    val categoryPages: Map<ExploreCategory, Int> = ExploreCategory.values().associateWith { 1 },
    val hasReachedEnd: Map<ExploreCategory, Boolean> = emptyMap(),
    val selectedInterests: List<String> = emptyList(),
    val hideHighlightsIntro: Boolean = false,
    val isRefreshingHighlights: Boolean = false,
    val activeHighlightDetail: EntertainmentHighlight? = null,
    val isLoadingHighlightDetail: Boolean = false,
    val relatedHighlights: List<EntertainmentHighlight> = emptyList(),
    val countryCode: String = "IN",
    val countryName: String = "India",
    val regionalAdjective: String = "Indian",
    val selectedBestOfCategory: BestOfCategory = BestOfCategory.HOME,
    val bestOfSeries: List<ExploreItem.TvShowItem> = emptyList(),
    val bestOfMovies: List<ExploreItem.MovieItem> = emptyList(),
    val bestOfStars: List<BestOfStarUi> = emptyList(),
    val bestOfRegionalMovies: List<ExploreItem.MovieItem> = emptyList(),
    val bestOfRegionalSeries: List<ExploreItem.TvShowItem> = emptyList(),
    val bestOfEnrichments: Map<String, BestOfCardEnrichment> = emptyMap(),
    val isRefreshingBestOf: Boolean = false,
)
