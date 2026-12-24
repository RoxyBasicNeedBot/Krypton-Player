package dev.roxy.kryptonplayer.core.data.repository

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import dev.roxy.kryptonplayer.core.data.mappers.toVideo
import dev.roxy.kryptonplayer.core.data.network.FanartApi
import dev.roxy.kryptonplayer.core.data.network.FancapsScraper
import dev.roxy.kryptonplayer.core.data.network.ImdbApi
import dev.roxy.kryptonplayer.core.data.network.ImdbWebBundle
import dev.roxy.kryptonplayer.core.data.network.ImdbWebExtractor
import dev.roxy.kryptonplayer.core.data.network.NetworkConfig
import dev.roxy.kryptonplayer.core.data.network.TmdbApi
import dev.roxy.kryptonplayer.core.data.network.models.*
import dev.roxy.kryptonplayer.core.data.network.subtitles.ImdbSuggestApi
import dev.roxy.kryptonplayer.core.database.dao.MediumDao
import dev.roxy.kryptonplayer.core.model.Video
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class TmdbRepositoryImpl @Inject constructor(
    private val tmdbApi: TmdbApi,
    private val imdbRepository: ImdbRepository,
    private val preferencesRepository: PreferencesRepository,
    private val mediumDao: MediumDao,
    private val fanartApi: FanartApi,
    private val fancapsScraper: FancapsScraper,
    private val imdbApi: ImdbApi,
    private val imdbSuggestApi: ImdbSuggestApi,
    private val imdbWebExtractor: ImdbWebExtractor,
    private val okHttpClient: OkHttpClient
) : TmdbRepository {

    private fun useImdb(): Boolean {
        return preferencesRepository.applicationPreferences.value.metadataProvider == "IMDB"
    }

    private val nsfwKeywordRegex = Regex(
        """\b(porn|pornstar|porno|pornhub|xvideos|xnxx|brazzers|onlyfans|playboy|penthouse|hentai|erotic|erotica|softcore|hardcore|jav|av\s*idol|av\s*actress|gravure|uncensored|stripper|camgirl|escort|brothel|incest|stepmom|stepdad|stepsister|stepson|milf|vivamax|ullu|kooku|altbalaji|kamasutra|xxx|adult\s*film|adult\s*video|adult\s*star)\b""",
        RegexOption.IGNORE_CASE
    )

    private fun isSfwText(vararg fields: String?): Boolean {
        for (raw in fields) {
            val s = raw?.takeIf { it.isNotBlank() } ?: continue
            if (nsfwKeywordRegex.containsMatchIn(s)) return false
        }
        return true
    }

    private fun isSafeMainstreamMovie(movie: TmdbMovie): Boolean {
        return movie.adult != true && isSfwText(movie.title, movie.overview)
    }

    private fun isSafeMainstreamTvShow(tv: TmdbTvShow): Boolean {
        return tv.adult != true && isSfwText(tv.name, tv.overview)
    }

    private fun isSafeMainstreamPerson(person: TmdbPerson, minKnownVotes: Int = 120): Boolean {
        if (person.id == 0 || person.name.isBlank() || person.adult == true) return false
        if (!isSfwText(person.name)) return false

        val credits = gsonSafeList<TmdbKnownForCredit>(person.known_for)
        if (credits.isEmpty()) return false
        if (credits.any { it.adult == true || !isSfwText(it.title, it.name, it.overview) }) {
            return false
        }

        val maxVotes = credits.maxOfOrNull { it.vote_count ?: 0 } ?: 0
        return maxVotes >= minKnownVotes
    }

    private suspend fun harvestVerifiedTrendingCast(limit: Int = 20): List<TmdbPerson> = coroutineScope {
        val moviesDeferred = async {
            withTimeoutOrNull(4000L) {
                runCatching {
                    tmdbApi.getTrendingMovies(page = 1).safeResults(TmdbMovie::sanitized)
                        .filter { isSafeMainstreamMovie(it) && (it.vote_count ?: 0) >= 120 }
                        .take(5)
                }.getOrNull()
            }.orEmpty()
        }
        val tvDeferred = async {
            withTimeoutOrNull(4000L) {
                runCatching {
                    tmdbApi.getTrendingTvShows(page = 1).safeResults(TmdbTvShow::sanitized)
                        .filter { isSafeMainstreamTvShow(it) && (it.vote_count ?: 0) >= 80 }
                        .take(4)
                }.getOrNull()
            }.orEmpty()
        }

        val trendingMovies = moviesDeferred.await()
        val trendingTv = tvDeferred.await()

        val harvested = mutableListOf<TmdbPerson>()
        val seenIds = hashSetOf<Int>()

        val movieDetailsList = trendingMovies.map { m ->
            async {
                m to withTimeoutOrNull(3500L) {
                    runCatching { tmdbApi.getMovieDetails(m.id).sanitized() }.getOrNull()
                }
            }
        }.mapNotNull { def ->
            val (movie, det) = def.await()
            det?.let { movie to it }
        }

        val tvDetailsList = trendingTv.map { s ->
            async {
                s to withTimeoutOrNull(3500L) {
                    runCatching { tmdbApi.getTvShowDetails(s.id).sanitized() }.getOrNull()
                }
            }
        }.mapNotNull { def ->
            val (show, det) = def.await()
            det?.let { show to it }
        }

        for ((movie, det) in movieDetailsList) {
            det.credits?.cast.orEmpty()
                .filter { it.id != 0 && it.name.isNotBlank() && !it.profile_path.isNullOrBlank() && isSfwText(it.name) }
                .take(4)
                .forEach { member ->
                    if (seenIds.add(member.id)) {
                        harvested.add(
                            TmdbPerson(
                                id = member.id,
                                name = member.name,
                                profile_path = member.profile_path,
                                known_for_department = "Acting",
                                popularity = movie.popularity ?: 50.0,
                                adult = false,
                                known_for = listOf(
                                    TmdbKnownForCredit(
                                        id = movie.id,
                                        title = movie.title,
                                        media_type = "movie",
                                        backdrop_path = movie.backdrop_path,
                                        poster_path = movie.poster_path,
                                        adult = false,
                                        vote_count = movie.vote_count ?: 250,
                                        vote_average = movie.vote_average,
                                    )
                                )
                            )
                        )
                    }
                }
        }

        for ((show, det) in tvDetailsList) {
            det.credits?.cast.orEmpty()
                .filter { it.id != 0 && it.name.isNotBlank() && !it.profile_path.isNullOrBlank() && isSfwText(it.name) }
                .take(4)
                .forEach { member ->
                    if (seenIds.add(member.id)) {
                        harvested.add(
                            TmdbPerson(
                                id = member.id,
                                name = member.name,
                                profile_path = member.profile_path,
                                known_for_department = "Acting",
                                popularity = show.popularity ?: 50.0,
                                adult = false,
                                known_for = listOf(
                                    TmdbKnownForCredit(
                                        id = show.id,
                                        name = show.name,
                                        media_type = "tv",
                                        backdrop_path = show.backdrop_path,
                                        poster_path = show.poster_path,
                                        adult = false,
                                        vote_count = show.vote_count ?: 250,
                                        vote_average = show.vote_average,
                                    )
                                )
                            )
                        )
                    }
                }
        }

        harvested.take(limit)
    }

    override suspend fun getPopularMovies(page: Int): Result<List<TmdbMovie>> {
        if (useImdb()) {
            val result = imdbRepository.getPopularMovies(page)
            if (result.isSuccess) return result
        }
        return runCatching {
            tmdbApi.getPopularMovies(page = page)
                .safeResults(TmdbMovie::sanitized)
                .filter(::isSafeMainstreamMovie)
        }
    }

    override suspend fun getPopularTvShows(page: Int): Result<List<TmdbTvShow>> {
        if (useImdb()) {
            val result = imdbRepository.getPopularTvShows(page)
            if (result.isSuccess) return result
        }
        return runCatching {
            tmdbApi.getPopularTvShows(page = page)
                .safeResults(TmdbTvShow::sanitized)
                .filter(::isSafeMainstreamTvShow)
        }
    }

    override suspend fun getTrendingMovies(page: Int): Result<List<TmdbMovie>> {
        if (useImdb()) {
            val result = imdbRepository.getTrendingMovies(page)
            if (result.isSuccess) return result
        }
        return runCatching {
            tmdbApi.getTrendingMovies(page = page)
                .safeResults(TmdbMovie::sanitized)
                .filter(::isSafeMainstreamMovie)
        }
    }

    override suspend fun getTrendingTvShows(page: Int): Result<List<TmdbTvShow>> {
        if (useImdb()) {
            val result = imdbRepository.getTrendingTvShows(page)
            if (result.isSuccess) return result
        }
        return runCatching {
            tmdbApi.getTrendingTvShows(page = page)
                .safeResults(TmdbTvShow::sanitized)
                .filter(::isSafeMainstreamTvShow)
        }
    }

    override suspend fun getPopularPeople(page: Int): Result<List<TmdbPerson>> = withContext(Dispatchers.IO) {
        if (useImdb()) {
            val result = imdbRepository.getPopularPeople(page)
            if (result.isSuccess) return@withContext result
        }
        runCatching {
            coroutineScope {
                val dailyTrendingDeferred = async {
                    withTimeoutOrNull(5000L) {
                        runCatching {
                            tmdbApi.getTrendingPeople(timeWindow = "day", page = page)
                                .safeResults(TmdbPerson::sanitized)
                                .filter { isSafeMainstreamPerson(it, minKnownVotes = 120) }
                        }.getOrNull()
                    }.orEmpty()
                }
                val weeklyTrendingDeferred = async {
                    withTimeoutOrNull(5000L) {
                        runCatching {
                            tmdbApi.getTrendingPeople(timeWindow = "week", page = page)
                                .safeResults(TmdbPerson::sanitized)
                                .filter { isSafeMainstreamPerson(it, minKnownVotes = 120) }
                        }.getOrNull()
                    }.orEmpty()
                }
                val popularDeferred = async {
                    withTimeoutOrNull(5000L) {
                        runCatching {
                            tmdbApi.getPopularPeople(page = page)
                                .safeResults(TmdbPerson::sanitized)
                                .filter { isSafeMainstreamPerson(it, minKnownVotes = 120) }
                        }.getOrNull()
                    }.orEmpty()
                }

                val daily = dailyTrendingDeferred.await()
                val weekly = weeklyTrendingDeferred.await()
                val popular = popularDeferred.await()

                val rankBonus = hashMapOf<Int, Double>()
                daily.forEachIndexed { idx, p ->
                    rankBonus[p.id] = maxOf(rankBonus[p.id] ?: 0.0, 200.0 - idx * 3.0)
                }
                weekly.forEachIndexed { idx, p ->
                    rankBonus[p.id] = maxOf(rankBonus[p.id] ?: 0.0, 120.0 - idx * 2.0)
                }
                popular.forEachIndexed { idx, p ->
                    rankBonus[p.id] = maxOf(rankBonus[p.id] ?: 0.0, 40.0 - idx * 1.0)
                }

                var combined = (daily + weekly + popular)
                    .distinctBy { it.id }

                // If TMDB spam filtering leaves too few stars on page 1, supplement strictly with
                // verified lead cast from mainstream trending movies & TV shows (never unverified adults)
                if (page == 1 && combined.size < 20) {
                    val harvested = harvestVerifiedTrendingCast(limit = 24)
                    harvested.forEachIndexed { idx, p ->
                        if (!rankBonus.containsKey(p.id)) {
                            rankBonus[p.id] = 95.0 - idx * 1.5
                        }
                    }
                    combined = (combined + harvested).distinctBy { it.id }
                }

                if (combined.isEmpty()) {
                    if (page > 1) return@coroutineScope emptyList()
                    throw IllegalStateException("No clean mainstream trending artists returned for page $page")
                }

                val withPhotos = combined.filter { !it.profile_path.isNullOrBlank() }
                val candidatePool = if (withPhotos.size >= 8) withPhotos else combined

                candidatePool.sortedByDescending { person ->
                    val deptBonus = if (person.known_for_department.equals("Acting", ignoreCase = true)) 25.0 else 0.0
                    val popScore = (person.popularity ?: 0.0).coerceAtMost(150.0) * 0.25
                    (rankBonus[person.id] ?: 0.0) + deptBonus + popScore
                }
            }
        }
    }

    override suspend fun getTrendingPeople(timeWindow: String, page: Int): Result<List<TmdbPerson>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val clean = tmdbApi.getTrendingPeople(timeWindow = timeWindow, page = page)
                    .safeResults(TmdbPerson::sanitized)
                    .filter { isSafeMainstreamPerson(it, minKnownVotes = 120) }
                if (clean.isEmpty() && page == 1) {
                    harvestVerifiedTrendingCast(limit = 20)
                } else {
                    clean
                }
            }
        }

    private fun recentMonthsCutoffIso(monthsBack: Int): String {
        val cal = java.util.Calendar.getInstance()
        cal.add(java.util.Calendar.MONTH, -monthsBack)
        return java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(cal.time)
    }

    override suspend fun getBestOfSeries(page: Int): Result<List<TmdbTvShow>> = withContext(Dispatchers.IO) {
        runCatching {
            val cutoff = recentMonthsCutoffIso(14)
            coroutineScope {
                val trendingDeferred = async {
                    withTimeoutOrNull(5000L) {
                        runCatching { tmdbApi.getTrendingTvShows(page = page).safeResults(TmdbTvShow::sanitized) }.getOrNull()
                    }.orEmpty()
                }
                val activeSeasonDeferred = async {
                    withTimeoutOrNull(5000L) {
                        runCatching {
                            tmdbApi.discoverTvChart(
                                airDateGte = cutoff,
                                minVotes = 25,
                                page = page
                            ).safeResults(TmdbTvShow::sanitized)
                        }.getOrNull()
                    }.orEmpty()
                }
                val popularDeferred = async {
                    withTimeoutOrNull(5000L) {
                        runCatching { tmdbApi.getPopularTvShows(page = page).safeResults(TmdbTvShow::sanitized) }.getOrNull()
                    }.orEmpty()
                }

                val trending = trendingDeferred.await()
                val activeSeason = activeSeasonDeferred.await()
                val popular = popularDeferred.await()

                val rankBonus = hashMapOf<Int, Double>()
                trending.forEachIndexed { idx, s ->
                    rankBonus[s.id] = maxOf(rankBonus[s.id] ?: 0.0, 200.0 - idx * 3.0)
                }
                activeSeason.forEachIndexed { idx, s ->
                    rankBonus[s.id] = maxOf(rankBonus[s.id] ?: 0.0, 150.0 - idx * 2.5)
                }
                popular.forEachIndexed { idx, s ->
                    rankBonus[s.id] = maxOf(rankBonus[s.id] ?: 0.0, 80.0 - idx * 2.0)
                }

                val merged = (trending + activeSeason + popular)
                    .filter { isSafeMainstreamTvShow(it) && it.id != 0 && it.name.isNotBlank() && !it.poster_path.isNullOrBlank() }
                    .distinctBy { it.id }

                if (merged.isEmpty()) throw IllegalStateException("Best Of Series unavailable")

                merged.sortedByDescending { show ->
                    val popBoost = ((show.popularity ?: 0.0).coerceAtMost(250.0)) * 0.2
                    (rankBonus[show.id] ?: 0.0) + popBoost
                }
            }
        }
    }

    override suspend fun getBestOfMovies(page: Int): Result<List<TmdbMovie>> = withContext(Dispatchers.IO) {
        runCatching {
            val cutoff = recentMonthsCutoffIso(14)
            coroutineScope {
                val trendingDeferred = async {
                    withTimeoutOrNull(5000L) {
                        runCatching { tmdbApi.getTrendingMovies(page = page).safeResults(TmdbMovie::sanitized) }.getOrNull()
                    }.orEmpty()
                }
                val recentHitsDeferred = async {
                    withTimeoutOrNull(5000L) {
                        runCatching {
                            tmdbApi.discoverMoviesChart(
                                releaseDateGte = cutoff,
                                minVotes = 40,
                                page = page
                            ).safeResults(TmdbMovie::sanitized)
                        }.getOrNull()
                    }.orEmpty()
                }
                val popularDeferred = async {
                    withTimeoutOrNull(5000L) {
                        runCatching { tmdbApi.getPopularMovies(page = page).safeResults(TmdbMovie::sanitized) }.getOrNull()
                    }.orEmpty()
                }

                val trending = trendingDeferred.await()
                val recentHits = recentHitsDeferred.await()
                val popular = popularDeferred.await()

                val rankBonus = hashMapOf<Int, Double>()
                trending.forEachIndexed { idx, m ->
                    rankBonus[m.id] = maxOf(rankBonus[m.id] ?: 0.0, 200.0 - idx * 3.0)
                }
                recentHits.forEachIndexed { idx, m ->
                    rankBonus[m.id] = maxOf(rankBonus[m.id] ?: 0.0, 150.0 - idx * 2.5)
                }
                popular.forEachIndexed { idx, m ->
                    rankBonus[m.id] = maxOf(rankBonus[m.id] ?: 0.0, 80.0 - idx * 2.0)
                }

                val merged = (trending + recentHits + popular)
                    .filter { isSafeMainstreamMovie(it) && it.id != 0 && it.title.isNotBlank() && !it.poster_path.isNullOrBlank() }
                    .distinctBy { it.id }

                if (merged.isEmpty()) throw IllegalStateException("Best Of Movies unavailable")

                merged.sortedByDescending { movie ->
                    val popBoost = ((movie.popularity ?: 0.0).coerceAtMost(250.0)) * 0.2
                    (rankBonus[movie.id] ?: 0.0) + popBoost
                }
            }
        }
    }

    override suspend fun getBestOfRegionalSeries(countryCode: String, page: Int): Result<List<TmdbTvShow>> = withContext(Dispatchers.IO) {
        runCatching {
            val safeRegion = countryCode.trim().uppercase(java.util.Locale.US).ifBlank { "US" }
            val cutoff = recentMonthsCutoffIso(20)
            coroutineScope {
                val recentRegionalDeferred = async {
                    withTimeoutOrNull(5000L) {
                        runCatching {
                            tmdbApi.discoverTvChart(
                                originCountry = safeRegion,
                                airDateGte = cutoff,
                                minVotes = 5,
                                page = page
                            ).safeResults(TmdbTvShow::sanitized)
                        }.getOrNull()
                    }.orEmpty()
                }
                val topRegionalDeferred = async {
                    withTimeoutOrNull(5000L) {
                        runCatching {
                            tmdbApi.discoverTvChart(
                                originCountry = safeRegion,
                                minVotes = 15,
                                page = page
                            ).safeResults(TmdbTvShow::sanitized)
                        }.getOrNull()
                    }.orEmpty()
                }

                val recent = recentRegionalDeferred.await()
                val popular = topRegionalDeferred.await()

                val rankBonus = hashMapOf<Int, Double>()
                recent.forEachIndexed { idx, s ->
                    rankBonus[s.id] = maxOf(rankBonus[s.id] ?: 0.0, 180.0 - idx * 3.0)
                }
                popular.forEachIndexed { idx, s ->
                    rankBonus[s.id] = maxOf(rankBonus[s.id] ?: 0.0, 100.0 - idx * 2.0)
                }

                val merged = (recent + popular)
                    .filter { isSafeMainstreamTvShow(it) && it.id != 0 && it.name.isNotBlank() && !it.poster_path.isNullOrBlank() }
                    .distinctBy { it.id }

                if (merged.isEmpty()) throw IllegalStateException("Best Of $safeRegion Series unavailable")

                merged.sortedByDescending { show ->
                    (rankBonus[show.id] ?: 0.0) + ((show.popularity ?: 0.0).coerceAtMost(200.0) * 0.2)
                }
            }
        }
    }

    override suspend fun getBestOfRegionalMovies(countryCode: String, page: Int): Result<List<TmdbMovie>> = withContext(Dispatchers.IO) {
        runCatching {
            val safeRegion = countryCode.trim().uppercase(java.util.Locale.US).ifBlank { "US" }
            val cutoff = recentMonthsCutoffIso(20)
            coroutineScope {
                val recentRegionalDeferred = async {
                    withTimeoutOrNull(5000L) {
                        runCatching {
                            tmdbApi.discoverMoviesChart(
                                originCountry = safeRegion,
                                releaseDateGte = cutoff,
                                minVotes = 10,
                                page = page
                            ).safeResults(TmdbMovie::sanitized)
                        }.getOrNull()
                    }.orEmpty()
                }
                val topRegionalDeferred = async {
                    withTimeoutOrNull(5000L) {
                        runCatching {
                            tmdbApi.discoverMoviesChart(
                                originCountry = safeRegion,
                                minVotes = 25,
                                page = page
                            ).safeResults(TmdbMovie::sanitized)
                        }.getOrNull()
                    }.orEmpty()
                }

                val recent = recentRegionalDeferred.await()
                val popular = topRegionalDeferred.await()

                val rankBonus = hashMapOf<Int, Double>()
                recent.forEachIndexed { idx, m ->
                    rankBonus[m.id] = maxOf(rankBonus[m.id] ?: 0.0, 180.0 - idx * 3.0)
                }
                popular.forEachIndexed { idx, m ->
                    rankBonus[m.id] = maxOf(rankBonus[m.id] ?: 0.0, 100.0 - idx * 2.0)
                }

                val merged = (recent + popular)
                    .filter { isSafeMainstreamMovie(it) && it.id != 0 && it.title.isNotBlank() && !it.poster_path.isNullOrBlank() }
                    .distinctBy { it.id }

                if (merged.isEmpty()) throw IllegalStateException("Best Of $safeRegion Movies unavailable")

                merged.sortedByDescending { movie ->
                    (rankBonus[movie.id] ?: 0.0) + ((movie.popularity ?: 0.0).coerceAtMost(200.0) * 0.2)
                }
            }
        }
    }

    private val bestOfCardCache = java.util.concurrent.ConcurrentHashMap<String, BestOfCardEnrichment>()

    override suspend fun getBestOfCardEnrichment(
        tmdbId: Int,
        isTvShow: Boolean,
        countryCode: String
    ): Result<BestOfCardEnrichment> = withContext(Dispatchers.IO) {
        val region = countryCode.trim().uppercase(java.util.Locale.US).ifBlank { "US" }
        val cacheKey = "${if (isTvShow) "tv" else "movie"}_${tmdbId}_$region"
        bestOfCardCache[cacheKey]?.let { return@withContext Result.success(it) }

        runCatching {
            fun extractProviders(resp: TmdbWatchProvidersResponse?): List<BestOfProviderBadge> {
                val resultsMap = resp?.results ?: return emptyList()
                val bucket = resultsMap[region]
                    ?: resultsMap["US"]
                    ?: resultsMap["IN"]
                    ?: resultsMap.values.firstOrNull()
                    ?: return emptyList()
                val picked = gsonSafeList<TmdbWatchProviderItem>(bucket.flatrate)
                    .ifEmpty { gsonSafeList<TmdbWatchProviderItem>(bucket.rent) }
                    .ifEmpty { gsonSafeList<TmdbWatchProviderItem>(bucket.buy) }
                return picked
                    .sortedBy { it.display_priority }
                    .distinctBy { it.provider_id }
                    .take(2)
                    .mapNotNull { item ->
                        val pName = gsonSafeString(item.provider_name).trim()
                        if (pName.isBlank()) null
                        else BestOfProviderBadge(
                            providerId = item.provider_id,
                            name = pName,
                            logoPath = gsonSafeString(item.logo_path).takeIf { it.isNotBlank() }
                        )
                    }
            }

            val enrichment = if (isTvShow) {
                val tv = getTvShowDetails(tmdbId).getOrThrow()
                val regularSeasons = gsonSafeList<TmdbTvSeasonBrief>(tv.seasons)
                    .count { it.season_number > 0 }
                    .takeIf { it > 0 }
                val seasonRange = regularSeasons?.let { cnt -> if (cnt == 1) "S1" else "S1-$cnt" }
                val durationLabel = regularSeasons?.let { cnt -> "$cnt ${if (cnt == 1) "season" else "seasons"}" }
                val ratings = gsonSafeList<TmdbContentRatingItem>(tv.content_ratings?.results)
                val cert = ratings.firstOrNull { it.iso_3166_1.equals(region, true) }?.rating?.takeIf { it.isNotBlank() }
                    ?: ratings.firstOrNull { it.iso_3166_1.equals("US", true) }?.rating?.takeIf { it.isNotBlank() }
                    ?: ratings.firstOrNull { it.rating.isNotBlank() }?.rating
                val genres = gsonSafeList<TmdbGenre>(tv.genres).map { it.name }.filter { it.isNotBlank() }.take(3)
                val cast = gsonSafeList<TmdbCastMember>(tv.credits?.cast)
                    .filter { it.id != 0 && it.name.isNotBlank() }
                    .distinctBy { it.id }
                    .take(4)
                    .map { member ->
                        BestOfCastPreview(
                            id = member.id,
                            name = member.name,
                            profilePath = member.profile_path,
                            character = member.character?.takeIf { it.isNotBlank() }
                        )
                    }

                BestOfCardEnrichment(
                    streamingProviders = extractProviders(tv.watch_providers),
                    seasonRangeLabel = seasonRange,
                    runtimeOrSeasonsLabel = durationLabel,
                    certification = cert,
                    tags = genres,
                    featuringCast = cast
                )
            } else {
                val movie = getMovieDetails(tmdbId).getOrThrow()
                val mins = movie.runtime ?: 0
                val runtimeLabel = when {
                    mins >= 60 -> "${mins / 60}h ${mins % 60}m"
                    mins > 0 -> "${mins}m"
                    else -> null
                }
                val relDates = gsonSafeList<TmdbReleaseDatesResult>(movie.release_dates?.results)
                val pickCertFor: (String) -> String? = { iso ->
                    relDates.firstOrNull { it.iso_3166_1.equals(iso, true) }
                        ?.release_dates
                        ?.firstOrNull { !it.certification.isNullOrBlank() }
                        ?.certification
                }
                val cert = pickCertFor(region)
                    ?: pickCertFor("US")
                    ?: relDates.firstNotNullOfOrNull { r ->
                        r.release_dates?.firstOrNull { !it.certification.isNullOrBlank() }?.certification
                    }
                val genres = gsonSafeList<TmdbGenre>(movie.genres).map { it.name }.filter { it.isNotBlank() }.take(3)
                val cast = gsonSafeList<TmdbCastMember>(movie.credits?.cast)
                    .filter { it.id != 0 && it.name.isNotBlank() }
                    .distinctBy { it.id }
                    .take(4)
                    .map { member ->
                        BestOfCastPreview(
                            id = member.id,
                            name = member.name,
                            profilePath = member.profile_path,
                            character = member.character?.takeIf { it.isNotBlank() }
                        )
                    }

                BestOfCardEnrichment(
                    streamingProviders = extractProviders(movie.watch_providers),
                    seasonRangeLabel = null,
                    runtimeOrSeasonsLabel = runtimeLabel,
                    certification = cert,
                    tags = genres,
                    featuringCast = cast
                )
            }
            bestOfCardCache[cacheKey] = enrichment
            enrichment
        }
    }

    override suspend fun discoverMovies(genreId: String, page: Int): Result<List<TmdbMovie>> {
        if (useImdb()) {
            val result = imdbRepository.discoverMovies(genreId, page)
            if (result.isSuccess) return result
        }
        return runCatching {
            tmdbApi.discoverMovies(genreId = genreId, page = page)
                .safeResults(TmdbMovie::sanitized)
                .filter(::isSafeMainstreamMovie)
        }
    }

    override suspend fun searchMulti(query: String, page: Int): Result<List<TmdbSearchResult>> {
        if (useImdb()) {
            val result = imdbRepository.searchMulti(query, page)
            if (result.isSuccess) return result
        }
        return runCatching {
            tmdbApi.searchMulti(query = query, page = page)
                .safeResults(TmdbSearchResult::sanitized)
                .filter { res ->
                    when (res) {
                        is TmdbSearchResult.Movie -> res.adult != true && isSfwText(res.title, res.overview)
                        is TmdbSearchResult.TvShow -> res.adult != true && isSfwText(res.name, res.overview)
                        is TmdbSearchResult.Person -> res.adult != true && isSfwText(res.name)
                    }
                }
        }
    }

    override suspend fun getMovieDetails(id: Int): Result<TmdbMovieDetails> {
        if (useImdb()) {
            val result = imdbRepository.getMovieDetails(id).map { it.sanitized() }
            if (result.isSuccess) return result
        }
        return runCatching {
            val details = tmdbApi.getMovieDetails(id).sanitized()
            if (details.id == 0 && details.title.isBlank()) {
                throw IllegalStateException("Movie details unavailable for id=$id")
            }
            details
        }
    }

    override suspend fun getTvShowDetails(id: Int): Result<TmdbTvShowDetails> {
        if (useImdb()) {
            val result = imdbRepository.getTvShowDetails(id).map { it.sanitized() }
            if (result.isSuccess) return result
        }
        return runCatching {
            val details = tmdbApi.getTvShowDetails(id).sanitized()
            if (details.id == 0 && details.name.isBlank()) {
                throw IllegalStateException("TV show details unavailable for id=$id")
            }
            details
        }
    }

    override suspend fun getPersonDetails(id: Int): Result<TmdbPersonDetails> {
        if (useImdb()) {
            val result = imdbRepository.getPersonDetails(id).map { it.sanitized() }
            if (result.isSuccess) return result
        }
        return runCatching {
            val details = tmdbApi.getPersonDetails(id).sanitized()
            if (details.id == 0 && details.name.isBlank()) {
                throw IllegalStateException("Person details unavailable for id=$id")
            }
            details
        }
    }

    override suspend fun getTvSeasonDetails(tvId: Int, seasonNumber: Int): Result<TmdbTvSeasonDetails> {
        if (useImdb()) {
            val result = imdbRepository.getTvSeasonDetails(tvId, seasonNumber).map { it.sanitized() }
            if (result.isSuccess) return result
        }
        return runCatching { tmdbApi.getTvSeasonDetails(tvId, seasonNumber).sanitized() }
    }

    override suspend fun getCollectionDetails(collectionId: Int): Result<TmdbCollectionDetails> {
        // IMDb doesn't have a direct equivalent of TMDB collections, so we always fall back or return empty
        return runCatching { tmdbApi.getCollectionDetails(collectionId).sanitized() }
    }

    override suspend fun getUpcomingMovies(page: Int): Result<List<TmdbMovie>> {
        if (useImdb()) {
            val result = imdbRepository.getUpcomingMovies(page)
            if (result.isSuccess) return result
        }
        return runCatching { tmdbApi.getUpcomingMovies(page = page).safeResults(TmdbMovie::sanitized) }
    }

    override suspend fun getTopRatedMovies(page: Int): Result<List<TmdbMovie>> {
        if (useImdb()) {
            val result = imdbRepository.getTopRatedMovies(page)
            if (result.isSuccess) return result
        }
        return runCatching { tmdbApi.getTopRatedMovies(page = page).safeResults(TmdbMovie::sanitized) }
    }

    override suspend fun getTopRatedTvShows(page: Int): Result<List<TmdbTvShow>> {
        if (useImdb()) {
            val result = imdbRepository.getTopRatedTvShows(page)
            if (result.isSuccess) return result
        }
        return runCatching { tmdbApi.getTopRatedTvShows(page = page).safeResults(TmdbTvShow::sanitized) }
    }

    override suspend fun findMatchingLocalVideo(title: String, alternativeTitles: List<String>): Video? {
        val allLocalMedia = runCatching { mediumDao.getAllWithInfo().first() }.getOrNull() ?: return null
        return allLocalMedia.map { it.toVideo() }.firstOrNull { video ->
            TmdbLocalMatcher.isFuzzyMatch(title, video.displayName, alternativeTitles)
        }
    }

    override suspend fun findMatchingLocalEpisode(
        showTitle: String,
        season: Int,
        episode: Int,
        alternativeTitles: List<String>
    ): Video? {
        val allLocalMedia = runCatching { mediumDao.getAllWithInfo().first() }.getOrNull() ?: return null
        return allLocalMedia.map { it.toVideo() }.firstOrNull { video ->
            TmdbLocalMatcher.isEpisodeMatch(showTitle, season, episode, video.displayName, alternativeTitles)
        }
    }

    private fun intToTitleId(id: Int): String {
        return "tt" + String.format("%07d", id)
    }

    private suspend fun resolveImdbId(
        id: Int,
        isTvShow: Boolean = false,
        title: String? = null,
        releaseYear: String? = null,
        knownImdbId: String? = null
    ): String? {
        val directKnown = knownImdbId?.trim()?.takeIf { it.startsWith("tt", ignoreCase = true) }
        if (directKnown != null) return directKnown.lowercase()

        if (useImdb()) {
            return intToTitleId(id)
        }

        val fromExternal = if (isTvShow) {
            runCatching { tmdbApi.getTvExternalIds(id) }.getOrNull()?.imdb_id
        } else {
            runCatching { tmdbApi.getMovieExternalIds(id) }.getOrNull()?.imdb_id
        }?.trim()?.takeIf { it.startsWith("tt", ignoreCase = true) }

        if (fromExternal != null) return fromExternal.lowercase()

        // Fallback: Search official IMDb suggest CDN first (fast + resilient), then api.imdbapi.dev search
        val queryTitle = title?.trim()?.takeIf { it.isNotBlank() } ?: return null
        val targetYear = releaseYear?.take(4)?.toIntOrNull()
        findImdbIdViaSuggest(
            queryTitle = queryTitle,
            isTvShow = isTvShow,
            targetYear = targetYear
        )?.let { return it }

        return findBestImdbTitleIdBySearch(
            queryTitle = queryTitle,
            isTvShow = isTvShow,
            targetYear = targetYear
        )
    }

    private suspend fun findImdbIdViaSuggest(
        queryTitle: String,
        isTvShow: Boolean,
        targetYear: Int?
    ): String? {
        fun norm(s: String): String {
            val normalized = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD)
                .replace(Regex("""\p{InCombiningDiacriticalMarks}+"""), "")
            return normalized.lowercase()
                .replace(Regex("""[^a-z0-9\s]"""), " ")
                .replace(Regex("""\s+"""), " ")
                .trim()
        }

        fun toSuggestSlug(s: String): String = norm(s).replace(" ", "_")

        val baseTitle = queryTitle.substringBefore(":").substringBefore(" - ").trim()
        val slugs = listOf(queryTitle, baseTitle)
            .map(::toSuggestSlug)
            .filter { it.isNotBlank() }
            .distinct()

        val targetNorm = norm(queryTitle)
        val baseNorm = norm(baseTitle)
        if (slugs.isEmpty() || targetNorm.isBlank()) return null

        var bestId: String? = null
        var bestScore = 0

        for (slug in slugs) {
            val items = runCatching { imdbSuggestApi.suggest(slug).d }.getOrNull().orEmpty()
            for (item in items) {
                val id = gsonSafeString(item.id).takeIf { it.startsWith("tt", ignoreCase = true) } ?: continue
                val candNorm = norm(gsonSafeString(item.title))
                if (candNorm.isBlank()) continue

                var score = when {
                    candNorm == targetNorm -> 130
                    baseNorm.isNotBlank() && candNorm == baseNorm -> 115
                    candNorm.contains(targetNorm) || targetNorm.contains(candNorm) -> 75
                    baseNorm.length >= 4 && (candNorm.contains(baseNorm) || baseNorm.contains(candNorm)) -> 60
                    else -> continue
                }

                val qid = gsonSafeString(item.typeId).lowercase()
                val typeDesc = gsonSafeString(item.typeDesc).lowercase()
                val isSeries = qid.contains("tvseries") || qid.contains("tvminiseries") ||
                    typeDesc.contains("tv series") || typeDesc.contains("tv mini")
                if (isTvShow && isSeries) score += 60
                else if (!isTvShow && (qid == "movie" || qid == "tvmovie" || typeDesc == "feature")) score += 60
                else if (qid.isNotBlank() || typeDesc.isNotBlank()) score -= 25

                if (targetYear != null && item.year != null) {
                    val diff = kotlin.math.abs(item.year - targetYear)
                    score += when {
                        diff == 0 -> 50
                        diff == 1 -> 25
                        diff > 3 -> -30
                        else -> 0
                    }
                }

                if (score > bestScore) {
                    bestScore = score
                    bestId = id
                }
            }
            if (bestScore >= 160) break
        }

        return bestId?.takeIf { bestScore >= 80 }
    }

    private suspend fun findBestImdbTitleIdBySearch(
        queryTitle: String,
        isTvShow: Boolean,
        targetYear: Int?
    ): String? {
        fun norm(s: String): String {
            val normalized = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD)
                .replace(Regex("""\p{InCombiningDiacriticalMarks}+"""), "")
            return normalized.lowercase()
                .replace(Regex("""[^a-z0-9\s]"""), " ")
                .replace(Regex("""\s+"""), " ")
                .trim()
        }

        val targetNorm = norm(queryTitle)
        if (targetNorm.isBlank()) return null

        val candidates = runCatching {
            gsonSafeList<ImdbTitle>(imdbApi.searchTitles(query = queryTitle, limit = 12).titles)
        }.getOrNull().orEmpty()
        if (candidates.isEmpty()) return null

        val scored = candidates.mapNotNull { candidate ->
            val candidateId = gsonSafeString(candidate.id).takeIf { it.startsWith("tt", ignoreCase = true) }
                ?: return@mapNotNull null
            val primaryNorm = norm(gsonSafeString(candidate.primaryTitle))
            val originalNorm = norm(gsonSafeString(candidate.originalTitle))
            val bestNameMatch = listOf(primaryNorm, originalNorm).filter { it.isNotBlank() }

            var score = 0
            when {
                bestNameMatch.any { it == targetNorm } -> score += 120
                bestNameMatch.any { it.contains(targetNorm) || targetNorm.contains(it) } -> score += 60
                else -> return@mapNotNull null
            }

            val candType = gsonSafeString(candidate.type).uppercase()
            val isCandSeries = candType.contains("TV_SERIES") || candType.contains("TV_MINI_SERIES") || candType.contains("TV_SPECIAL")
            if (isTvShow && isCandSeries) score += 60
            else if (!isTvShow && (candType == "MOVIE" || candType == "TV_MOVIE")) score += 60
            else if (candType.isNotBlank()) score -= 25

            if (targetYear != null && candidate.startYear != null) {
                val diff = kotlin.math.abs(candidate.startYear - targetYear)
                score += when {
                    diff == 0 -> 50
                    diff == 1 -> 25
                    diff > 3 -> -30
                    else -> 0
                }
            }

            candidateId to score
        }.maxByOrNull { it.second }

        return scored?.takeIf { it.second >= 80 }?.first
    }

    private suspend fun fetchSafeParentsGuide(titleId: String): ImdbParentsGuideResponse {
        val raw = imdbApi.getParentsGuide(titleId)
        val safeItems = gsonSafeList<ImdbParentsGuideItem>(raw.parentsGuide).map { item ->
            item.copy(
                category = gsonSafeString(item.category),
                severityBreakdowns = item.severityBreakdowns?.let { list ->
                    gsonSafeList<ImdbParentsGuideSeverity>(list).map { sev ->
                        sev.copy(severityLevel = gsonSafeString(sev.severityLevel))
                    }
                },
                reviews = item.reviews?.let { list ->
                    gsonSafeList<ImdbParentsGuideReview>(list).mapNotNull { rev ->
                        val text = gsonSafeString(rev.text).trim()
                        if (text.isBlank()) null else rev.copy(text = text)
                    }
                }
            )
        }
        return ImdbParentsGuideResponse(parentsGuide = safeItems)
    }

    private suspend fun fetchSafeAwardNominations(titleId: String): ImdbAwardNominationsResponse {
        val raw = imdbApi.getAwardNominations(titleId, pageSize = 50)
        val safeStats = raw.stats?.let { st ->
            ImdbAwardNominationStats(
                nominationCount = st.nominationCount.coerceAtLeast(0),
                winCount = st.winCount.coerceAtLeast(0)
            )
        }
        val safeNominations = gsonSafeList<ImdbAwardNomination>(raw.awardNominations).map { nom ->
            val rawEvent = (nom.event as Any?) as? ImdbAwardEvent
            val safeEvent = rawEvent?.let { ev ->
                ImdbAwardEvent(
                    id = gsonSafeString(ev.id),
                    name = gsonSafeString(ev.name)
                ).takeIf { !it.name.isNullOrBlank() }
            }
            val safeNominees = nom.nominees?.let { list ->
                gsonSafeList<ImdbName>(list).mapNotNull { person ->
                    val name = gsonSafeString(person.displayName)
                    if (name.isBlank()) null else person.copy(
                        id = gsonSafeString(person.id),
                        displayName = name
                    )
                }
            }
            nom.copy(
                event = safeEvent,
                nominees = safeNominees,
                text = gsonSafeString(nom.text).takeIf { it.isNotBlank() },
                category = gsonSafeString(nom.category).takeIf { it.isNotBlank() }
            )
        }
        return ImdbAwardNominationsResponse(
            stats = safeStats,
            awardNominations = safeNominations,
            nextPageToken = raw.nextPageToken
        )
    }

    private suspend fun fetchSafeBoxOffice(titleId: String): ImdbBoxOffice {
        val raw = imdbApi.getBoxOffice(titleId)
        fun ImdbMoney?.safeMoney(): ImdbMoney? = this?.copy(
            amount = gsonSafeString(amount),
            currency = gsonSafeString(currency, "USD")
        )?.takeIf { it.amount.isNotBlank() }

        return ImdbBoxOffice(
            domesticGross = raw.domesticGross.safeMoney(),
            worldwideGross = raw.worldwideGross.safeMoney(),
            openingWeekendGross = raw.openingWeekendGross?.let { ow ->
                val safeGross = ((ow.gross as Any?) as? ImdbMoney)?.safeMoney()
                val safeDate = (ow.weekendEndDate as Any?) as? ImdbPrecisionDate
                if (safeGross != null && safeDate != null) {
                    ImdbOpeningWeekendGross(gross = safeGross, weekendEndDate = safeDate)
                } else null
            },
            productionBudget = raw.productionBudget.safeMoney()
        )
    }

    private suspend fun fetchSafeCertificates(titleId: String): List<ImdbCertificate> {
        return gsonSafeList<ImdbCertificate>(imdbApi.getCertificates(titleId).certificates).mapNotNull { cert ->
            val rawCountry = (cert.country as Any?) as? ImdbCountry
            ImdbCertificate(
                rating = gsonSafeString(cert.rating),
                country = ImdbCountry(
                    code = gsonSafeString(rawCountry?.code),
                    name = gsonSafeString(rawCountry?.name)
                ),
                attributes = cert.attributes?.let { gsonSafeList<String>(it) }
            ).takeIf { it.rating.isNotBlank() }
        }
    }

    override suspend fun getImdbTitleExtras(
        tmdbId: Int,
        isTvShow: Boolean,
        title: String,
        releaseYear: String?,
        knownImdbId: String?
    ): Result<ImdbTitleExtras> = withContext(Dispatchers.IO) {
        runCatching {
            val imdbId = withTimeoutOrNull(4000L) {
                resolveImdbId(
                    id = tmdbId,
                    isTvShow = isTvShow,
                    title = title,
                    releaseYear = releaseYear,
                    knownImdbId = knownImdbId
                )
            } ?: throw IllegalStateException("IMDb ID unavailable for $title")

            coroutineScope {
                val imdbTitleDeferred = async {
                    withTimeoutOrNull(1800L) {
                        runCatching { imdbApi.getTitle(imdbId) }.getOrNull()?.let { raw ->
                            raw.copy(
                                primaryTitle = gsonSafeString(raw.primaryTitle).takeIf { it.isNotBlank() },
                                originalTitle = gsonSafeString(raw.originalTitle).takeIf { it.isNotBlank() },
                                metacritic = (raw.metacritic as Any?) as? ImdbMetacritic,
                                rating = (raw.rating as Any?) as? ImdbRating
                            )
                        }
                    }
                }
                val apiParentsGuideDeferred = async {
                    withTimeoutOrNull(1800L) { runCatching { fetchSafeParentsGuide(imdbId) }.getOrNull() }
                }
                val webParentsGuideDeferred = async {
                    withTimeoutOrNull(9000L) { runCatching { imdbWebExtractor.fetchParentsGuide(imdbId) }.getOrNull() }
                }
                val webBundleDeferred = async {
                    withTimeoutOrNull(9000L) { runCatching { imdbWebExtractor.fetchTitleBundle(imdbId) }.getOrNull() }
                }
                val awardsDeferred = async {
                    withTimeoutOrNull(1800L) { runCatching { fetchSafeAwardNominations(imdbId) }.getOrNull() }
                }
                val boxOfficeDeferred = async {
                    withTimeoutOrNull(1800L) { runCatching { fetchSafeBoxOffice(imdbId) }.getOrNull() }
                }
                val certificatesDeferred = async {
                    withTimeoutOrNull(1800L) { runCatching { fetchSafeCertificates(imdbId) }.getOrNull() }
                        ?: emptyList()
                }

                val apiTitle = imdbTitleDeferred.await()
                val webBundle: ImdbWebBundle? = webBundleDeferred.await()
                val apiGuideItems = gsonSafeList<ImdbParentsGuideItem>(apiParentsGuideDeferred.await()?.parentsGuide)
                val webGuideItems = gsonSafeList<ImdbParentsGuideItem>(webParentsGuideDeferred.await()?.parentsGuide)
                val mainPageGuideItems = gsonSafeList<ImdbParentsGuideItem>(webBundle?.parentsGuide?.parentsGuide)
                val mergedWebGuideItems = imdbWebExtractor.mergeParentsGuideLists(webGuideItems, mainPageGuideItems)
                val mergedGuideItems = imdbWebExtractor.mergeParentsGuideLists(apiGuideItems, mergedWebGuideItems)
                val mergedParentsGuide = mergedGuideItems.takeIf { it.isNotEmpty() }?.let {
                    ImdbParentsGuideResponse(parentsGuide = it)
                }

                val apiAwards = awardsDeferred.await()
                val webAwards = webBundle?.awardNominations
                val mergedAwards = when {
                    apiAwards == null -> webAwards
                    webAwards == null -> apiAwards
                    else -> {
                        val apiList = apiAwards.awardNominations.orEmpty()
                        val webList = webAwards.awardNominations.orEmpty()
                        val mergedStats = ImdbAwardNominationStats(
                            nominationCount = maxOf(apiAwards.stats?.nominationCount ?: 0, webAwards.stats?.nominationCount ?: 0),
                            winCount = maxOf(apiAwards.stats?.winCount ?: 0, webAwards.stats?.winCount ?: 0)
                        )
                        ImdbAwardNominationsResponse(
                            stats = mergedStats,
                            awardNominations = (apiList + webList).distinctBy {
                                "${it.event?.name}|${it.year}|${it.category}|${it.text}"
                            }.ifEmpty { null }
                        )
                    }
                }

                val mergedRating = apiTitle?.rating ?: webBundle?.rating
                val mergedMetacritic = apiTitle?.metacritic ?: webBundle?.metacritic
                val mergedTitle = when {
                    apiTitle != null -> apiTitle.copy(
                        rating = mergedRating,
                        metacritic = mergedMetacritic
                    )
                    mergedRating != null || mergedMetacritic != null -> ImdbTitle(
                        id = imdbId,
                        type = if (isTvShow) "tvSeries" else "movie",
                        primaryTitle = title,
                        originalTitle = title,
                        primaryImage = null,
                        startYear = releaseYear?.take(4)?.toIntOrNull(),
                        endYear = null,
                        runtimeSeconds = null,
                        genres = null,
                        rating = mergedRating,
                        metacritic = mergedMetacritic,
                        plot = null,
                        directors = null
                    )
                    else -> null
                }
                val mergedBoxOffice = boxOfficeDeferred.await() ?: webBundle?.boxOffice
                val mergedCertificates = certificatesDeferred.await().ifEmpty { webBundle?.certificates.orEmpty() }

                ImdbTitleExtras(
                    imdbId = imdbId,
                    imdbTitle = mergedTitle,
                    parentsGuide = mergedParentsGuide,
                    awardNominations = mergedAwards,
                    boxOffice = mergedBoxOffice,
                    certificates = mergedCertificates,
                    criticOutlets = webBundle?.criticOutlets.orEmpty(),
                    criticReviewsCount = webBundle?.criticReviewsCount ?: mergedMetacritic?.reviewCount ?: 0
                )
            }
        }
    }

    override suspend fun getParentsGuide(id: Int): Result<ImdbParentsGuideResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val titleId = resolveImdbId(id) ?: throw IllegalStateException("IMDb ID unavailable for $id")
            coroutineScope {
                val apiDeferred = async { withTimeoutOrNull(3500L) { runCatching { fetchSafeParentsGuide(titleId) }.getOrNull() } }
                val webDeferred = async { withTimeoutOrNull(6500L) { runCatching { imdbWebExtractor.fetchParentsGuide(titleId) }.getOrNull() } }
                val merged = imdbWebExtractor.mergeParentsGuideLists(
                    gsonSafeList<ImdbParentsGuideItem>(apiDeferred.await()?.parentsGuide),
                    gsonSafeList<ImdbParentsGuideItem>(webDeferred.await()?.parentsGuide)
                )
                ImdbParentsGuideResponse(parentsGuide = merged)
            }
        }
    }

    override suspend fun getBoxOffice(id: Int): Result<ImdbBoxOffice> {
        return runCatching {
            val titleId = resolveImdbId(id) ?: throw IllegalStateException("IMDb ID unavailable for $id")
            fetchSafeBoxOffice(titleId)
        }
    }

    override suspend fun getCertificates(id: Int): Result<List<ImdbCertificate>> {
        return runCatching {
            val titleId = resolveImdbId(id) ?: throw IllegalStateException("IMDb ID unavailable for $id")
            fetchSafeCertificates(titleId)
        }
    }

    override suspend fun getTrivia(personId: Int): Result<List<ImdbTriviaItem>> {
        return imdbRepository.getTrivia(personId)
    }

    override suspend fun getRelationships(personId: Int): Result<List<ImdbRelationshipItem>> {
        return imdbRepository.getRelationships(personId)
    }

    private fun sanitizeRemoteImageUrl(rawUrl: String?): String? {
        val cleaned = rawUrl?.trim()?.takeIf { it.isNotBlank() } ?: return null
        return when {
            cleaned.startsWith("//") -> "https:$cleaned"
            cleaned.startsWith("http://", ignoreCase = true) -> "https://${cleaned.substring(7)}"
            cleaned.startsWith("https://", ignoreCase = true) -> cleaned
            else -> null
        }
    }

    private fun List<FanartImage>?.toOrderedFanartStills(
        prefix: String,
        width: Int,
        height: Int,
        captionPrefix: String,
        mediaKind: String
    ): List<MediaStill> {
        val safeItems = gsonSafeList<FanartImage>(this)
        if (safeItems.isEmpty()) return emptyList()
        return safeItems
            .sortedWith(
                compareByDescending<FanartImage> { img ->
                    val lang = gsonSafeString(img.lang).lowercase()
                    when (lang) {
                        "en" -> 3
                        "", "00" -> 2
                        else -> 1
                    }
                }.thenByDescending { img ->
                    gsonSafeString(img.likes).toIntOrNull() ?: 0
                }
            )
            .mapIndexedNotNull { index, img ->
                val url = sanitizeRemoteImageUrl(gsonSafeString(img.url)) ?: return@mapIndexedNotNull null
                val itemId = gsonSafeString(img.id).ifBlank { index.toString() }
                MediaStill(
                    id = "${prefix}_${itemId}_$index",
                    thumbnailUrl = url,
                    fullUrl = url,
                    source = StillSource.FANART,
                    width = width,
                    height = height,
                    caption = "$captionPrefix #${index + 1}",
                    mediaKind = mediaKind
                )
            }
    }

    override suspend fun getMediaStills(
        id: Int,
        isTvShow: Boolean,
        title: String,
        releaseYear: String?,
        imdbId: String?,
        tvdbId: Int?
    ): Result<List<MediaStill>> = withContext(Dispatchers.IO) {
        runCatching {
            val stillsList = mutableListOf<MediaStill>()

            var resolvedImdbId = imdbId?.trim()?.takeIf { it.startsWith("tt", ignoreCase = true) }
            var resolvedTvdbId = tvdbId?.takeIf { it > 0 }

            if (isTvShow && (resolvedTvdbId == null || resolvedImdbId.isNullOrBlank())) {
                val ext = runCatching { tmdbApi.getTvExternalIds(id) }.getOrNull()
                if (resolvedImdbId.isNullOrBlank()) {
                    resolvedImdbId = ext?.imdb_id?.trim()?.takeIf { it.startsWith("tt", ignoreCase = true) }
                }
                if (resolvedTvdbId == null) {
                    resolvedTvdbId = ext?.tvdb_id?.takeIf { it > 0 }
                }
            } else if (!isTvShow && resolvedImdbId.isNullOrBlank()) {
                val ext = runCatching { tmdbApi.getMovieExternalIds(id) }.getOrNull()
                resolvedImdbId = ext?.imdb_id?.trim()?.takeIf { it.startsWith("tt", ignoreCase = true) }
            }

            if (resolvedImdbId.isNullOrBlank() && title.isNotBlank()) {
                resolvedImdbId = findBestImdbTitleIdBySearch(
                    queryTitle = title.trim(),
                    isTvShow = isTvShow,
                    targetYear = releaseYear?.take(4)?.toIntOrNull()
                )
            }

            val tmdbDeferred = async {
                runCatching {
                    val imgResponse = if (isTvShow) {
                        tmdbApi.getTvImages(id)
                    } else {
                        tmdbApi.getMovieImages(id)
                    }
                    imgResponse.backdrops?.mapIndexedNotNull { index, backdrop ->
                        val path = backdrop.file_path?.takeIf { it.isNotBlank() } ?: return@mapIndexedNotNull null
                        MediaStill(
                            id = "tmdb_${id}_$index",
                            thumbnailUrl = NetworkConfig.tmdbImageUrl("w780", path),
                            fullUrl = NetworkConfig.tmdbImageUrl("original", path),
                            source = StillSource.TMDB,
                            width = backdrop.width,
                            height = backdrop.height,
                            caption = "TMDB 4K Still #${index + 1}",
                            mediaKind = "backdrop"
                        )
                    } ?: emptyList()
                }.getOrElse { emptyList() }
            }

            val fanartDeferred = async {
                runCatching {
                    val apiKey = FanartApi.API_KEY.trim()
                    if (apiKey.isBlank() || apiKey.startsWith("your_")) {
                        return@runCatching emptyList()
                    }
                    val fanartStills = mutableListOf<MediaStill>()
                    if (isTvShow) {
                        val candidates = listOfNotNull(
                            resolvedTvdbId?.toString(),
                            resolvedImdbId,
                            id.toString()
                        ).distinct()
                        for (candidateId in candidates) {
                            val res = runCatching { fanartApi.getTvImages(candidateId, apiKey) }.getOrNull()
                                ?: continue
                            val batch = buildList {
                                addAll(res.showbackground.toOrderedFanartStills("fanart_tv_bg", 1920, 1080, "Fanart 1080p", "backdrop"))
                                addAll(res.tvthumb.toOrderedFanartStills("fanart_tv_thumb", 1000, 562, "Fanart Thumb", "thumb"))
                                addAll(res.tvposter.toOrderedFanartStills("fanart_tv_poster", 1000, 1426, "Fanart Poster", "poster"))
                                addAll(res.seasonposter.toOrderedFanartStills("fanart_tv_sposter", 1000, 1426, "Fanart Season Poster", "poster"))
                                addAll(res.tvbanner.toOrderedFanartStills("fanart_tv_banner", 1000, 185, "Fanart Banner", "banner"))
                                addAll(res.seasonthumb.toOrderedFanartStills("fanart_tv_sthumb", 1000, 562, "Fanart Season Thumb", "thumb"))
                                addAll(res.hdtvlogo.toOrderedFanartStills("fanart_tv_hdlogo", 800, 310, "Fanart ClearLogo HD", "logo"))
                                addAll(res.clearlogo.toOrderedFanartStills("fanart_tv_logo", 400, 155, "Fanart ClearLogo", "logo"))
                                addAll(res.hdclearart.toOrderedFanartStills("fanart_tv_hdart", 1000, 562, "Fanart ClearArt HD", "logo"))
                                addAll(res.clearart.toOrderedFanartStills("fanart_tv_art", 500, 281, "Fanart ClearArt", "logo"))
                            }
                            if (batch.isNotEmpty()) {
                                fanartStills.addAll(batch)
                                break
                            }
                        }
                    } else {
                        val candidates = listOfNotNull(
                            resolvedImdbId,
                            id.toString()
                        ).distinct()
                        for (candidateId in candidates) {
                            val res = runCatching { fanartApi.getMovieImages(candidateId, apiKey) }.getOrNull()
                                ?: continue
                            val batch = buildList {
                                addAll(res.movie4kbackground.toOrderedFanartStills("fanart_movie_4kbg", 3840, 2160, "Fanart 4K Backdrop", "backdrop"))
                                addAll(res.moviebackground.toOrderedFanartStills("fanart_movie_bg", 1920, 1080, "Fanart 1080p Backdrop", "backdrop"))
                                addAll(res.moviethumb.toOrderedFanartStills("fanart_movie_thumb", 1000, 562, "Fanart Thumb", "thumb"))
                                addAll(res.movieposter.toOrderedFanartStills("fanart_movie_poster", 1000, 1426, "Fanart Poster", "poster"))
                                addAll(res.moviebanner.toOrderedFanartStills("fanart_movie_banner", 1000, 185, "Fanart Banner", "banner"))
                                addAll(res.hdmovielogo.toOrderedFanartStills("fanart_movie_hdlogo", 800, 310, "Fanart ClearLogo HD", "logo"))
                                addAll(res.movielogo.toOrderedFanartStills("fanart_movie_logo", 400, 155, "Fanart ClearLogo", "logo"))
                                addAll(res.hdmovieclearart.toOrderedFanartStills("fanart_movie_hdart", 1000, 562, "Fanart ClearArt HD", "logo"))
                                addAll(res.movieart.toOrderedFanartStills("fanart_movie_art", 500, 281, "Fanart ClearArt", "logo"))
                            }
                            if (batch.isNotEmpty()) {
                                fanartStills.addAll(batch)
                                break
                            }
                        }
                    }
                    fanartStills.distinctBy { it.fullUrl }
                }.getOrElse { emptyList() }
            }

            val imdbDeferred = async {
                runCatching {
                    val targetImdbId = resolvedImdbId ?: return@runCatching emptyList()
                    val res = imdbApi.getImages(targetImdbId, pageSize = 50)
                    val images = res.images ?: emptyList()
                    val stills = images.filter { it.type == "still_frame" || it.type == "production" || it.type == null }
                    val listToUse = if (stills.isNotEmpty()) stills else images
                    listToUse.mapIndexedNotNull { index, img ->
                        val url = sanitizeRemoteImageUrl(img.url) ?: return@mapIndexedNotNull null
                        MediaStill(
                            id = "imdb_${targetImdbId}_$index",
                            thumbnailUrl = url,
                            fullUrl = url,
                            source = StillSource.IMDB,
                            width = img.width ?: 1920,
                            height = img.height ?: 1080,
                            caption = "IMDb Still #${index + 1}",
                            mediaKind = "backdrop"
                        )
                    }
                }.getOrElse { emptyList() }
            }

            val fancapsSampleDeferred = async {
                runCatching {
                    val fancapsUrl = if (isTvShow) {
                        fancapsScraper.searchTv(title)
                    } else {
                        fancapsScraper.searchMovie(title, releaseYear)
                    }
                    if (fancapsUrl != null) {
                        val pageResult = fancapsScraper.getFramesFromPage(fancapsUrl, page = 1, isTv = isTvShow)
                        pageResult.frames.take(40).map { frame ->
                            MediaStill(
                                id = "fancaps_${frame.frameId}",
                                thumbnailUrl = frame.thumbnailUrl,
                                fullUrl = frame.fullUrl,
                                source = StillSource.FANCAPS,
                                width = 1920,
                                height = 1080,
                                caption = "Frame #${frame.frameId}",
                                frameNumber = frame.frameId.toIntOrNull(),
                                mediaKind = "backdrop"
                            )
                        }
                    } else {
                        emptyList()
                    }
                }.getOrElse { emptyList() }
            }

            stillsList.addAll(tmdbDeferred.await())
            stillsList.addAll(fanartDeferred.await())
            stillsList.addAll(imdbDeferred.await())
            stillsList.addAll(fancapsSampleDeferred.await())

            stillsList
        }
    }

    override suspend fun getFancapsFrames(
        title: String,
        isTvShow: Boolean,
        season: Int,
        page: Int
    ): Result<FancapsPageResult> = withContext(Dispatchers.IO) {
        runCatching {
            val pageUrl = if (isTvShow) {
                fancapsScraper.searchTv(title, season)
            } else {
                fancapsScraper.searchMovie(title)
            } ?: throw IllegalStateException("No Fancaps archive found for $title")

            fancapsScraper.getFramesFromPage(pageUrl, page = page, isTv = isTvShow)
        }
    }

    override suspend fun setVideoCustomThumbnail(
        videoUri: String,
        imageUrl: String,
        context: Context
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        runCatching {
            val requestBuilder = Request.Builder().url(imageUrl)
            if (imageUrl.contains("fancaps.net")) {
                requestBuilder.header("Referer", "https://fancaps.net/")
                requestBuilder.header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36")
            } else if (dev.roxy.kryptonplayer.core.data.network.NetworkConfig.isWorkerUrl(imageUrl)) {
                requestBuilder.header("X-Arch-Client-Key", dev.roxy.kryptonplayer.core.data.network.NetworkConfig.CLIENT_KEY)
            }
            val bytes = okHttpClient.newCall(requestBuilder.build()).execute().use { response ->
                if (!response.isSuccessful) throw IllegalStateException("Download failed with HTTP ${response.code}")
                response.body?.bytes() ?: throw IllegalStateException("Empty body")
            }

            val thumbsDir = File(context.filesDir, "custom_thumbnails").apply { mkdirs() }
            val safeName = "thumb_" + Math.abs(videoUri.hashCode()) + ".jpg"
            val thumbFile = File(thumbsDir, safeName)
            thumbFile.writeBytes(bytes)

            val existingMedium = mediumDao.get(videoUri)
            if (existingMedium != null) {
                mediumDao.upsert(existingMedium.copy(thumbnailPath = thumbFile.absolutePath))
            }

            true
        }
    }

    override suspend fun saveImageToFramesFolder(
        imageUrl: String,
        title: String,
        context: Context
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val requestBuilder = Request.Builder().url(imageUrl)
            if (imageUrl.contains("fancaps.net")) {
                requestBuilder.header("Referer", "https://fancaps.net/")
                requestBuilder.header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36")
            } else if (dev.roxy.kryptonplayer.core.data.network.NetworkConfig.isWorkerUrl(imageUrl)) {
                requestBuilder.header("X-Arch-Client-Key", dev.roxy.kryptonplayer.core.data.network.NetworkConfig.CLIENT_KEY)
            }
            val bytes = okHttpClient.newCall(requestBuilder.build()).execute().use { response ->
                if (!response.isSuccessful) throw IllegalStateException("Download failed with HTTP ${response.code}")
                response.body?.bytes() ?: throw IllegalStateException("Empty body")
            }

            val cleanTitle = title.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(30)
            val fileName = "${cleanTitle}_frame_${System.currentTimeMillis()}.jpg"

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val contentValues = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                    put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/KryptonPlayer/Frames")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, contentValues)
                    ?: throw IllegalStateException("Failed to create MediaStore entry")

                resolver.openOutputStream(uri)?.use { out ->
                    out.write(bytes)
                } ?: throw IllegalStateException("Failed to open output stream")

                contentValues.clear()
                contentValues.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, contentValues, null, null)

                uri.toString()
            } else {
                val picturesDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
                val framesDir = File(picturesDir, "KryptonPlayer/Frames").apply { mkdirs() }
                val targetFile = File(framesDir, fileName)
                targetFile.writeBytes(bytes)
                targetFile.absolutePath
            }
        }
    }

    override suspend fun getReviews(id: Int, isTvShow: Boolean): Result<List<TmdbReview>> {
        return runCatching {
            if (isTvShow) {
                tmdbApi.getTvReviews(id).safeResults(TmdbReview::sanitized)
            } else {
                tmdbApi.getMovieReviews(id).safeResults(TmdbReview::sanitized)
            }
        }
    }
}
