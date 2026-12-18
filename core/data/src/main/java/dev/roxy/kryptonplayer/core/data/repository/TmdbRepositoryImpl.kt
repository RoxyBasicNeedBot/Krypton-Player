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
import dev.roxy.kryptonplayer.core.data.network.NetworkConfig
import dev.roxy.kryptonplayer.core.data.network.TmdbApi
import dev.roxy.kryptonplayer.core.data.network.models.*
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
    private val okHttpClient: OkHttpClient
) : TmdbRepository {

    private fun useImdb(): Boolean {
        return preferencesRepository.applicationPreferences.value.metadataProvider == "IMDB"
    }

    override suspend fun getPopularMovies(page: Int): Result<List<TmdbMovie>> {
        if (useImdb()) {
            val result = imdbRepository.getPopularMovies(page)
            if (result.isSuccess) return result
        }
        return runCatching { tmdbApi.getPopularMovies(page = page).safeResults(TmdbMovie::sanitized) }
    }

    override suspend fun getPopularTvShows(page: Int): Result<List<TmdbTvShow>> {
        if (useImdb()) {
            val result = imdbRepository.getPopularTvShows(page)
            if (result.isSuccess) return result
        }
        return runCatching { tmdbApi.getPopularTvShows(page = page).safeResults(TmdbTvShow::sanitized) }
    }

    override suspend fun getTrendingMovies(page: Int): Result<List<TmdbMovie>> {
        if (useImdb()) {
            val result = imdbRepository.getTrendingMovies(page)
            if (result.isSuccess) return result
        }
        return runCatching { tmdbApi.getTrendingMovies(page = page).safeResults(TmdbMovie::sanitized) }
    }

    override suspend fun getTrendingTvShows(page: Int): Result<List<TmdbTvShow>> {
        if (useImdb()) {
            val result = imdbRepository.getTrendingTvShows(page)
            if (result.isSuccess) return result
        }
        return runCatching { tmdbApi.getTrendingTvShows(page = page).safeResults(TmdbTvShow::sanitized) }
    }

    override suspend fun getPopularPeople(page: Int): Result<List<TmdbPerson>> {
        if (useImdb()) {
            val result = imdbRepository.getPopularPeople(page)
            if (result.isSuccess) return result
        }
        return runCatching { tmdbApi.getPopularPeople(page = page).safeResults(TmdbPerson::sanitized) }
    }

    override suspend fun discoverMovies(genreId: String, page: Int): Result<List<TmdbMovie>> {
        if (useImdb()) {
            val result = imdbRepository.discoverMovies(genreId, page)
            if (result.isSuccess) return result
        }
        return runCatching { tmdbApi.discoverMovies(genreId = genreId, page = page).safeResults(TmdbMovie::sanitized) }
    }

    override suspend fun searchMulti(query: String, page: Int): Result<List<TmdbSearchResult>> {
        if (useImdb()) {
            val result = imdbRepository.searchMulti(query, page)
            if (result.isSuccess) return result
        }
        return runCatching { tmdbApi.searchMulti(query = query, page = page).safeResults(TmdbSearchResult::sanitized) }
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

        // Fallback: Search api.imdbapi.dev by title + releaseYear + type when TMDB lacks external imdb_id
        val queryTitle = title?.trim()?.takeIf { it.isNotBlank() } ?: return null
        return findBestImdbTitleIdBySearch(
            queryTitle = queryTitle,
            isTvShow = isTvShow,
            targetYear = releaseYear?.take(4)?.toIntOrNull()
        )
    }

    private suspend fun findBestImdbTitleIdBySearch(
        queryTitle: String,
        isTvShow: Boolean,
        targetYear: Int?
    ): String? {
        fun norm(s: String): String = s.lowercase()
            .replace(Regex("""[^a-z0-9\s]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()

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
                    withTimeoutOrNull(4500L) {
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
                val parentsGuideDeferred = async {
                    withTimeoutOrNull(4500L) { runCatching { fetchSafeParentsGuide(imdbId) }.getOrNull() }
                }
                val awardsDeferred = async {
                    withTimeoutOrNull(4500L) { runCatching { fetchSafeAwardNominations(imdbId) }.getOrNull() }
                }
                val boxOfficeDeferred = async {
                    withTimeoutOrNull(4000L) { runCatching { fetchSafeBoxOffice(imdbId) }.getOrNull() }
                }
                val certificatesDeferred = async {
                    withTimeoutOrNull(4000L) { runCatching { fetchSafeCertificates(imdbId) }.getOrNull() }
                        ?: emptyList()
                }

                ImdbTitleExtras(
                    imdbId = imdbId,
                    imdbTitle = imdbTitleDeferred.await(),
                    parentsGuide = parentsGuideDeferred.await(),
                    awardNominations = awardsDeferred.await(),
                    boxOffice = boxOfficeDeferred.await(),
                    certificates = certificatesDeferred.await()
                )
            }
        }
    }

    override suspend fun getParentsGuide(id: Int): Result<ImdbParentsGuideResponse> {
        return runCatching {
            val titleId = resolveImdbId(id) ?: throw IllegalStateException("IMDb ID unavailable for $id")
            fetchSafeParentsGuide(titleId)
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
