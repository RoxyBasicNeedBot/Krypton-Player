package dev.roxy.kryptonplayer.core.data.repository

import android.util.Xml
import dev.roxy.kryptonplayer.core.data.network.NetworkConfig
import dev.roxy.kryptonplayer.core.data.network.models.TmdbMovie
import dev.roxy.kryptonplayer.core.data.network.models.TmdbReview
import dev.roxy.kryptonplayer.core.data.network.models.TmdbSearchResult
import dev.roxy.kryptonplayer.core.model.CelebritySpotlight
import dev.roxy.kryptonplayer.core.model.EntertainmentHighlight
import dev.roxy.kryptonplayer.core.model.HighlightCategory
import dev.roxy.kryptonplayer.core.model.HighlightReview
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.xmlpull.v1.XmlPullParser
import java.io.StringReader
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

interface HighlightsRepository {
    suspend fun getCombinedHighlights(
        interests: List<String> = emptyList(),
        forceRefresh: Boolean = false,
    ): Result<List<EntertainmentHighlight>>
    suspend fun getHighlights(
        interests: List<String> = emptyList(),
        forceRefresh: Boolean = false,
    ): Result<List<EntertainmentHighlight>> = getCombinedHighlights(interests, forceRefresh)
    suspend fun getCelebritySpotlights(forceRefresh: Boolean = false): Result<List<CelebritySpotlight>>
    fun getCachedHighlights(interests: List<String> = emptyList()): List<EntertainmentHighlight> = emptyList()
    fun getCachedCelebrities(): List<CelebritySpotlight> = emptyList()
    suspend fun getHighlightDetails(highlightId: String): EntertainmentHighlight?
    suspend fun enrichHighlightDetails(highlight: EntertainmentHighlight): EntertainmentHighlight
    suspend fun getCurrentCountry(): CountryInfo

    companion object {
        val DEFAULT_INTEREST_SUGGESTIONS: List<String> = listOf(
            "New Releases",
            "Action",
            "Sci-Fi",
            "Thriller",
            "Comedy",
            "Anime & Animation",
            "Drama",
            "Horror",
            "Reviews",
            "Box Office",
            "Bollywood",
            "Hollywood",
        )
    }
}

@Singleton
class HighlightsRepositoryImpl @Inject constructor(
    private val okHttpClient: OkHttpClient,
    private val tmdbRepository: TmdbRepository,
    private val countryDetector: CountryDetector,
) : HighlightsRepository {

    @Volatile
    private var cachedHighlights: List<EntertainmentHighlight> = emptyList()
    @Volatile
    private var cachedHighlightsAtMs: Long = 0L
    @Volatile
    private var cachedCelebrities: List<CelebritySpotlight> = emptyList()
    @Volatile
    private var cachedCelebritiesAtMs: Long = 0L
    @Volatile
    private var cachedInterests: List<String> = emptyList()
    @Volatile
    private var activeCountry: CountryInfo? = null

    private val feedClient: OkHttpClient by lazy {
        okHttpClient.newBuilder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    override fun getCachedHighlights(interests: List<String>): List<EntertainmentHighlight> {
        val normalized = interests.map { it.trim() }.filter { it.isNotBlank() }.distinctBy { it.lowercase() }
        return if (cachedHighlights.isNotEmpty() && normalized == cachedInterests) cachedHighlights else emptyList()
    }

    override fun getCachedCelebrities(): List<CelebritySpotlight> = cachedCelebrities

    override suspend fun getHighlights(interests: List<String>, forceRefresh: Boolean): Result<List<EntertainmentHighlight>> =
        getCombinedHighlights(interests, forceRefresh)

    override suspend fun getCurrentCountry(): CountryInfo {
        return activeCountry ?: countryDetector.detectCountry().also { activeCountry = it }
    }

    override suspend fun getCombinedHighlights(
        interests: List<String>,
        forceRefresh: Boolean,
    ): Result<List<EntertainmentHighlight>> =
        withContext(Dispatchers.IO) {
            try {
                val normalizedInterests = interests
                    .map { it.trim() }
                    .filter { it.isNotBlank() }
                    .distinctBy { it.lowercase() }

                val nowMs = System.currentTimeMillis()
                if (!forceRefresh &&
                    cachedHighlights.isNotEmpty() &&
                    normalizedInterests == cachedInterests &&
                    nowMs - cachedHighlightsAtMs < CACHE_TTL_MS
                ) {
                    return@withContext Result.success(cachedHighlights)
                }

                val country = getCurrentCountry()
                val rawPool = mutableListOf<EntertainmentHighlight>()

                coroutineScope {
                    val upcomingDeferred = async {
                        withTimeoutOrNull(4500L) {
                            tmdbRepository.getUpcomingMovies(1).getOrElse { emptyList() }
                        } ?: emptyList()
                    }
                    val trendingDeferred = async {
                        withTimeoutOrNull(4500L) {
                            tmdbRepository.getTrendingMovies(1).getOrElse { emptyList() }
                        } ?: emptyList()
                    }
                    val popularDeferred = async {
                        withTimeoutOrNull(4500L) {
                            tmdbRepository.getPopularMovies(1).getOrElse { emptyList() }
                        } ?: emptyList()
                    }
                    val interestMoviesDeferred = async {
                        fetchInterestMatchedMovies(normalizedInterests)
                    }
                    val varietyDeferred = async {
                        fetchStandardRssFeed(
                            feedUrl = "https://variety.com/v/film/feed/",
                            sourceLabel = "Variety",
                            maxItems = 8,
                        )
                    }
                    val deadlineDeferred = async {
                        fetchStandardRssFeed(
                            feedUrl = "https://deadline.com/v/film/feed/",
                            sourceLabel = "Deadline",
                            maxItems = 6,
                        )
                    }
                    val colliderDeferred = async {
                        fetchStandardRssFeed(
                            feedUrl = "https://collider.com/feed/",
                            sourceLabel = "Collider",
                            maxItems = 6,
                        )
                    }
                    val regionalNewsDeferred = async {
                        fetchGoogleNewsRss(
                            feedUrl = "https://news.google.com/rss/headlines/section/topic/ENTERTAINMENT?hl=en-${country.countryCode}&gl=${country.countryCode}&ceid=${country.countryCode}:en",
                            defaultTopic = if (country.isIndia) "Cinema Buzz" else "Entertainment",
                            maxItems = 10,
                        )
                    }
                    val interestNewsDeferred = normalizedInterests.take(3).map { interest ->
                        async {
                            val encoded = URLEncoder.encode("$interest movie OR cinema OR review", "UTF-8")
                            fetchGoogleNewsRss(
                                feedUrl = "https://news.google.com/rss/search?q=$encoded&hl=en-${country.countryCode}&gl=${country.countryCode}&ceid=${country.countryCode}:en",
                                defaultTopic = interest,
                                matchedInterest = interest,
                                maxItems = 5,
                            )
                        }
                    }

                    val upcomingMovies = upcomingDeferred.await()
                    val trendingMovies = trendingDeferred.await()
                    val popularMovies = popularDeferred.await()
                    val interestMoviesTagged = interestMoviesDeferred.await()
                    val interestMovies = interestMoviesTagged.map { it.second }.distinctBy { it.id }
                    val movieCatalog = (interestMovies + upcomingMovies + trendingMovies + popularMovies).distinctBy { it.id }

                    // Build TMDB new/trending/interest movie highlights with crisp w1280 artwork + real reviews
                    val movieHighlights = buildTmdbMovieHighlights(
                        upcoming = upcomingMovies,
                        trending = trendingMovies,
                        interestMoviesTagged = interestMoviesTagged,
                        userInterests = normalizedInterests,
                    )
                    rawPool.addAll(movieHighlights)

                    val rssArticles = varietyDeferred.await() +
                        deadlineDeferred.await() +
                        colliderDeferred.await() +
                        regionalNewsDeferred.await() +
                        interestNewsDeferred.awaitAll().flatten()

                    val enrichedArticles = resolveArticleArtworkAndLinks(
                        articles = rssArticles,
                        movieCatalog = movieCatalog,
                        userInterests = normalizedInterests,
                    )
                    rawPool.addAll(enrichedArticles)
                }

                if (rawPool.size < 4) {
                    rawPool.addAll(getCuratedHighlightsFallback(country))
                }

                val ranked = rankAndInterleaveHighlights(rawPool, normalizedInterests)
                cachedHighlights = ranked
                cachedHighlightsAtMs = System.currentTimeMillis()
                cachedInterests = normalizedInterests
                Result.success(ranked)
            } catch (_: Exception) {
                val country = getCurrentCountry()
                val fallback = getCuratedHighlightsFallback(country)
                cachedHighlights = fallback
                cachedHighlightsAtMs = System.currentTimeMillis()
                Result.success(fallback)
            }
        }

    override suspend fun getCelebritySpotlights(forceRefresh: Boolean): Result<List<CelebritySpotlight>> = withContext(Dispatchers.IO) {
        try {
            val nowMs = System.currentTimeMillis()
            if (!forceRefresh && cachedCelebrities.isNotEmpty() && nowMs - cachedCelebritiesAtMs < CACHE_TTL_MS) {
                return@withContext Result.success(cachedCelebrities)
            }
            val country = getCurrentCountry()
            val celebs = mutableListOf<CelebritySpotlight>()

            val popularPeople = withTimeoutOrNull(4500L) {
                tmdbRepository.getPopularPeople(1).getOrNull()
            }
            if (!popularPeople.isNullOrEmpty()) {
                popularPeople.take(14).forEach { person ->
                    val knownWork = person.known_for_department ?: "Featured Talent"
                    celebs.add(
                        CelebritySpotlight(
                            id = person.id.toString(),
                            name = person.name,
                            avatarUrl = person.profile_path?.let { NetworkConfig.tmdbImageUrl("w342", it) }
                                ?.takeIf { it.isNotBlank() },
                            knownFor = knownWork,
                            latestBuzz = "Trending in global cinema & recent releases",
                            isVerified = true,
                        )
                    )
                }
            }

            if (celebs.isEmpty()) {
                celebs.addAll(getRegionalCelebrities(country))
            }

            cachedCelebrities = celebs
            cachedCelebritiesAtMs = System.currentTimeMillis()
            Result.success(celebs)
        } catch (_: Exception) {
            val country = getCurrentCountry()
            val fallback = getRegionalCelebrities(country)
            cachedCelebrities = fallback
            cachedCelebritiesAtMs = System.currentTimeMillis()
            Result.success(fallback)
        }
    }

    override suspend fun getHighlightDetails(highlightId: String): EntertainmentHighlight? {
        return cachedHighlights.find { it.id == highlightId }
            ?: getCuratedHighlightsFallback(getCurrentCountry()).find { it.id == highlightId }
    }

    override suspend fun enrichHighlightDetails(highlight: EntertainmentHighlight): EntertainmentHighlight =
        withContext(Dispatchers.IO) {
            var enriched = highlight

            // 1. If we don't have a linked TMDB title yet, look up the headline/topic on TMDB cleanly
            if (enriched.tmdbId == null) {
                val query = extractSearchCandidate(enriched.topicChip.ifBlank { enriched.title })
                if (query.isNotBlank()) {
                    val searchHit = withTimeoutOrNull(4000L) {
                        tmdbRepository.searchMulti(query, 1).getOrNull()
                    }?.firstOrNull { it is TmdbSearchResult.Movie || it is TmdbSearchResult.TvShow }

                    when (searchHit) {
                        is TmdbSearchResult.Movie -> {
                            val poster = searchHit.poster_path?.let { NetworkConfig.tmdbImageUrl("w780", it) }
                                ?.takeIf { it.isNotBlank() }
                            enriched = enriched.copy(
                                tmdbId = searchHit.id,
                                isTvShow = false,
                                topicChip = enriched.topicChip.ifBlank { searchHit.title },
                                rating = enriched.rating ?: searchHit.vote_average.toFloat().takeIf { it > 0f },
                                bannerUrl = enriched.bannerUrl ?: poster,
                                fallbackPosterUrl = enriched.fallbackPosterUrl ?: poster,
                            )
                        }
                        is TmdbSearchResult.TvShow -> {
                            val poster = searchHit.poster_path?.let { NetworkConfig.tmdbImageUrl("w780", it) }
                                ?.takeIf { it.isNotBlank() }
                            enriched = enriched.copy(
                                tmdbId = searchHit.id,
                                isTvShow = true,
                                topicChip = enriched.topicChip.ifBlank { searchHit.name },
                                rating = enriched.rating ?: searchHit.vote_average.toFloat().takeIf { it > 0f },
                                bannerUrl = enriched.bannerUrl ?: poster,
                                fallbackPosterUrl = enriched.fallbackPosterUrl ?: poster,
                            )
                        }
                        else -> Unit
                    }
                }
            }

            // 2. Fetch full TMDB metadata (real critic/audience reviews, YouTube trailer, cast, w1280 backdrop)
            val resolvedTmdbId = enriched.tmdbId?.takeIf { it > 0 }
            if (resolvedTmdbId != null) {
                if (!enriched.isTvShow) {
                    val details = withTimeoutOrNull(5000L) {
                        tmdbRepository.getMovieDetails(resolvedTmdbId).getOrNull()
                    }
                    if (details != null) {
                        val backdrop = details.backdrop_path?.let { NetworkConfig.tmdbImageUrl("w1280", it) }
                            ?.takeIf { it.isNotBlank() }
                        val poster = details.poster_path?.let { NetworkConfig.tmdbImageUrl("w780", it) }
                            ?.takeIf { it.isNotBlank() }
                        val leadCast = details.credits?.cast?.firstOrNull()
                        val trailer = details.videos?.results
                            ?.firstOrNull {
                                it.site.equals("YouTube", ignoreCase = true) &&
                                    (it.type.equals("Trailer", ignoreCase = true) || it.type.equals("Teaser", ignoreCase = true))
                            }
                            ?.let { "https://www.youtube.com/watch?v=${it.key}" }
                        val apiReviews = details.reviews?.results
                            ?.mapNotNull { it.toHighlightReview() }
                            ?.take(6)
                            ?: emptyList()
                        val mergedReviews = apiReviews.ifEmpty {
                            withTimeoutOrNull(3500L) {
                                tmdbRepository.getReviews(resolvedTmdbId, false).getOrNull()
                            }?.mapNotNull { it.toHighlightReview() }?.take(6) ?: enriched.reviews
                        }
                        val genresList = details.genres?.map { it.name }.orEmpty()
                        val metaLine = buildList {
                            details.release_date?.take(4)?.takeIf { it.isNotBlank() }?.let { add(it) }
                            details.runtime?.takeIf { it > 0 }?.let { add("${it}m") }
                            if (genresList.isNotEmpty()) add(genresList.take(3).joinToString(" • "))
                        }.joinToString("  •  ")

                        val storyPrefix = buildString {
                            if (!details.tagline.isNullOrBlank()) {
                                append("\"${details.tagline}\"\n\n")
                            }
                            if (metaLine.isNotBlank()) {
                                append("$metaLine\n\n")
                            }
                        }
                        val updatedStory = if (enriched.fullStory.length < 220 && !details.overview.isNullOrBlank()) {
                            "$storyPrefix${enriched.fullStory}\n\n${details.overview}"
                        } else if (storyPrefix.isNotBlank() && !enriched.fullStory.contains(storyPrefix.trim())) {
                            "$storyPrefix${enriched.fullStory}"
                        } else {
                            enriched.fullStory
                        }

                        val resolvedBanner = backdrop ?: sanitizeArtworkUrl(enriched.bannerUrl) ?: poster
                        val resolvedFallback = poster?.takeIf { it != resolvedBanner }
                            ?: sanitizeArtworkUrl(enriched.fallbackPosterUrl)?.takeIf { it != resolvedBanner }

                        enriched = enriched.copy(
                            bannerUrl = resolvedBanner,
                            fallbackPosterUrl = resolvedFallback,
                            rating = enriched.rating ?: details.vote_average.toFloat().takeIf { it > 0f },
                            actorName = enriched.actorName ?: leadCast?.name,
                            actorAvatarUrl = enriched.actorAvatarUrl
                                ?: leadCast?.profile_path?.let { NetworkConfig.tmdbImageUrl("w185", it) }
                                    ?.takeIf { it.isNotBlank() },
                            trailerUrl = enriched.trailerUrl ?: trailer,
                            reviews = mergedReviews.ifEmpty { enriched.reviews },
                            tags = (enriched.tags + genresList).distinct().take(6),
                            fullStory = updatedStory,
                        )
                    }
                } else {
                    val tvDetails = withTimeoutOrNull(5000L) {
                        tmdbRepository.getTvShowDetails(resolvedTmdbId).getOrNull()
                    }
                    if (tvDetails != null) {
                        val backdrop = tvDetails.backdrop_path?.let { NetworkConfig.tmdbImageUrl("w1280", it) }
                            ?.takeIf { it.isNotBlank() }
                        val poster = tvDetails.poster_path?.let { NetworkConfig.tmdbImageUrl("w780", it) }
                            ?.takeIf { it.isNotBlank() }
                        val leadCast = tvDetails.credits?.cast?.firstOrNull()
                        val trailer = tvDetails.videos?.results
                            ?.firstOrNull {
                                it.site.equals("YouTube", ignoreCase = true) &&
                                    (it.type.equals("Trailer", ignoreCase = true) || it.type.equals("Teaser", ignoreCase = true))
                            }
                            ?.let { "https://www.youtube.com/watch?v=${it.key}" }
                        val apiReviews = tvDetails.reviews?.results
                            ?.mapNotNull { it.toHighlightReview() }
                            ?.take(6)
                            ?: emptyList()
                        val mergedReviews = apiReviews.ifEmpty {
                            withTimeoutOrNull(3500L) {
                                tmdbRepository.getReviews(resolvedTmdbId, true).getOrNull()
                            }?.mapNotNull { it.toHighlightReview() }?.take(6) ?: enriched.reviews
                        }
                        val resolvedBanner = backdrop ?: sanitizeArtworkUrl(enriched.bannerUrl) ?: poster
                        val resolvedFallback = poster?.takeIf { it != resolvedBanner }
                            ?: sanitizeArtworkUrl(enriched.fallbackPosterUrl)?.takeIf { it != resolvedBanner }

                        enriched = enriched.copy(
                            bannerUrl = resolvedBanner,
                            fallbackPosterUrl = resolvedFallback,
                            rating = enriched.rating ?: tvDetails.vote_average.toFloat().takeIf { it > 0f },
                            actorName = enriched.actorName ?: leadCast?.name,
                            actorAvatarUrl = enriched.actorAvatarUrl
                                ?: leadCast?.profile_path?.let { NetworkConfig.tmdbImageUrl("w185", it) }
                                    ?.takeIf { it.isNotBlank() },
                            trailerUrl = enriched.trailerUrl ?: trailer,
                            reviews = mergedReviews.ifEmpty { enriched.reviews },
                        )
                    }
                }
            }

            // 3. Optionally resolve og:image / rich summary if this is a direct article URL missing an image
            val url = enriched.articleUrl
            if (!url.isNullOrBlank() &&
                !url.contains("news.google.com", ignoreCase = true) &&
                (enriched.bannerUrl.isNullOrBlank() || enriched.fullStory.length < 260)
            ) {
                val meta = fetchArticleOpenGraphMeta(url)
                if (meta != null) {
                    val cleanImage = sanitizeArtworkUrl(meta.ogImage)
                    val cleanDesc = meta.description?.takeIf { it.length > 60 }
                    val updatedBanner = sanitizeArtworkUrl(enriched.bannerUrl) ?: cleanImage
                    val updatedFallback = sanitizeArtworkUrl(enriched.fallbackPosterUrl)
                        ?: cleanImage?.takeIf { it != updatedBanner }
                    enriched = enriched.copy(
                        bannerUrl = updatedBanner,
                        fallbackPosterUrl = updatedFallback,
                        fullStory = if (cleanDesc != null && !enriched.fullStory.contains(cleanDesc.take(40))) {
                            "${enriched.summary}\n\n$cleanDesc"
                        } else {
                            enriched.fullStory
                        },
                    )
                }
            }

            cachedHighlights = cachedHighlights.map { if (it.id == enriched.id) enriched else it }
            enriched
        }

    private suspend fun fetchInterestMatchedMovies(interests: List<String>): List<Pair<String, TmdbMovie>> =
        coroutineScope {
            if (interests.isEmpty()) return@coroutineScope emptyList()
            interests.take(4).map { interest ->
                async {
                    val genreId = interestToGenreId(interest)
                    val list = if (genreId != null) {
                        withTimeoutOrNull(5500L) {
                            tmdbRepository.discoverMovies(genreId, 1).getOrElse { emptyList() }
                        } ?: emptyList()
                    } else {
                        withTimeoutOrNull(5500L) {
                            tmdbRepository.searchMulti(interest, 1).getOrElse { emptyList() }
                        }?.filterIsInstance<TmdbSearchResult.Movie>()?.map {
                            TmdbMovie(
                                id = it.id,
                                title = it.title,
                                poster_path = it.poster_path,
                                backdrop_path = null,
                                vote_average = it.vote_average,
                                release_date = it.release_date,
                                overview = it.overview,
                            )
                        } ?: emptyList()
                    }
                    list.take(4).map { interest to it }
                }
            }.awaitAll().flatten()
        }

    private suspend fun buildTmdbMovieHighlights(
        upcoming: List<TmdbMovie>,
        trending: List<TmdbMovie>,
        interestMoviesTagged: List<Pair<String, TmdbMovie>>,
        userInterests: List<String>,
    ): List<EntertainmentHighlight> = coroutineScope {
        val taggedInterestMap = mutableMapOf<Int, MutableList<String>>()
        interestMoviesTagged.forEach { (interest, movie) ->
            val list = taggedInterestMap.getOrPut(movie.id) { mutableListOf() }
            if (interest !in list) list.add(interest)
        }
        val interestMatched = interestMoviesTagged.map { it.second }.distinctBy { it.id }
        if (userInterests.isNotEmpty()) {
            (upcoming + trending).forEach { movie ->
                val list = taggedInterestMap.getOrPut(movie.id) { mutableListOf() }
                val haystack = "${movie.title} ${movie.overview.orEmpty()}".lowercase(Locale.ENGLISH)
                userInterests.forEach { interest ->
                    if (haystack.contains(interest.lowercase(Locale.ENGLISH)) && interest !in list) {
                        list.add(interest)
                    }
                }
            }
        }

        val combined = (interestMatched.take(6) + upcoming.take(6) + trending.take(6))
            .distinctBy { it.id }

        // Reviews load on-demand in enrichHighlightDetails() so initial Highlights feed stays instant
        val preloadedReviews: Map<Int, List<HighlightReview>> = emptyMap()

        val upcomingIds = upcoming.map { it.id }.toSet()

        combined.map { movie ->
            val backdrop = movie.backdrop_path?.let { NetworkConfig.tmdbImageUrl("w1280", it) }
                ?.takeIf { it.isNotBlank() }
            val poster = movie.poster_path?.let { NetworkConfig.tmdbImageUrl("w780", it) }
                ?.takeIf { it.isNotBlank() }
            val isUpcoming = movie.id in upcomingIds
            val releaseYear = movie.release_date?.take(4)?.takeIf { it.isNotBlank() } ?: "New Release"
            val ratingText = if (movie.vote_average > 0.0) {
                String.format(Locale.US, "%.1f/10 on TMDB", movie.vote_average)
            } else {
                "Upcoming Cinema Release"
            }
            val overview = movie.overview?.takeIf { it.isNotBlank() }
                ?: "New spotlight release tracked on TMDB with cast, reviews, and full artwork available in-app."
            val reviews = preloadedReviews[movie.id].orEmpty()
            val matched = taggedInterestMap[movie.id].orEmpty()

            val headline = when {
                isUpcoming -> "${movie.title}: Premiere Buzz, Cast & First Look ($releaseYear)"
                reviews.isNotEmpty() -> "${movie.title}: Critic & Audience Reviews ($ratingText)"
                else -> "${movie.title}: Trending Release & Breakdown ($ratingText)"
            }

            val primaryArt = backdrop ?: poster
            val secondaryArt = poster?.takeIf { it != primaryArt } ?: backdrop?.takeIf { it != primaryArt }

            EntertainmentHighlight(
                id = "tmdb_movie_${movie.id}",
                title = headline,
                summary = overview,
                fullStory = "$overview\n\nRelease: ${movie.release_date ?: releaseYear} • $ratingText",
                category = when {
                    reviews.isNotEmpty() -> HighlightCategory.REVIEW
                    isUpcoming -> HighlightCategory.FIRST_LOOK
                    else -> HighlightCategory.TRENDING
                },
                bannerUrl = primaryArt,
                fallbackPosterUrl = secondaryArt,
                rating = movie.vote_average.toFloat().takeIf { it > 0f },
                formattedTime = if (isUpcoming) (movie.release_date ?: "Upcoming") else "Trending",
                timestamp = System.currentTimeMillis(),
                viewsCount = if (movie.vote_average > 0.0) {
                    "★ ${String.format(Locale.US, "%.1f", movie.vote_average)}"
                } else {
                    "New Release"
                },
                tags = (listOf(if (isUpcoming) "New Movie" else "Trending", releaseYear) + matched).distinct(),
                topicChip = movie.title,
                sourceName = "TMDB",
                tmdbId = movie.id,
                isTvShow = false,
                reviews = reviews,
                matchedInterests = matched,
            )
        }
    }

    private fun fetchStandardRssFeed(
        feedUrl: String,
        sourceLabel: String,
        maxItems: Int,
    ): List<EntertainmentHighlight> {
        val list = mutableListOf<EntertainmentHighlight>()
        try {
            val request = Request.Builder()
                .url(feedUrl)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) KryptonPlayer/1.0")
                .build()

            val xmlData = feedClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return emptyList()
                response.body?.string()
            } ?: return emptyList()

            val parser: XmlPullParser = Xml.newPullParser()
            parser.setInput(StringReader(xmlData))

            var eventType = parser.eventType
            var inItem = false
            var currentTitle = ""
            var currentPubDate = ""
            var currentLink = ""
            var currentDescription = ""
            var currentContentEncoded = ""
            var currentImageUrl: String? = null
            val currentCategories = mutableListOf<String>()

            while (eventType != XmlPullParser.END_DOCUMENT) {
                val tagName = parser.name?.lowercase(Locale.ENGLISH).orEmpty()
                when (eventType) {
                    XmlPullParser.START_TAG -> {
                        if (tagName == "item") {
                            inItem = true
                            currentTitle = ""
                            currentPubDate = ""
                            currentLink = ""
                            currentDescription = ""
                            currentContentEncoded = ""
                            currentImageUrl = null
                            currentCategories.clear()
                        } else if (inItem) {
                            when {
                                tagName == "title" -> currentTitle = safeNextText(parser)
                                tagName == "link" -> currentLink = safeNextText(parser)
                                tagName == "pubdate" -> currentPubDate = safeNextText(parser)
                                tagName == "description" -> currentDescription = safeNextText(parser)
                                tagName == "content:encoded" || tagName == "encoded" ->
                                    currentContentEncoded = safeNextText(parser)
                                tagName == "category" -> {
                                    val cat = cleanHtml(safeNextText(parser))
                                    if (cat.isNotBlank() && cat.length <= 28) {
                                        currentCategories.add(cat)
                                    }
                                }
                                tagName == "media:content" || tagName == "media:thumbnail" || tagName == "enclosure" -> {
                                    val sanitized = sanitizeArtworkUrl(parser.getAttributeValue(null, "url"))
                                    val type = parser.getAttributeValue(null, "type")
                                    if (sanitized != null &&
                                        (type == null || type.startsWith("image/") || tagName.startsWith("media:"))
                                    ) {
                                        val isGoodImage = currentImageUrl == null ||
                                            sanitized.contains("1280") ||
                                            sanitized.contains("large")
                                        if (isGoodImage) {
                                            currentImageUrl = sanitized
                                        }
                                    }
                                }
                            }
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        if (tagName == "item" && inItem) {
                            inItem = false
                            val headline = cleanHtml(currentTitle)
                            if (headline.isNotBlank()) {
                                val rawHtml = currentContentEncoded.ifBlank { currentDescription }
                                val inlineImg = extractImageFromHtml(rawHtml)
                                val resolvedImage = currentImageUrl ?: inlineImg
                                val plainBody = cleanHtml(rawHtml)
                                val paragraphs = splitCleanParagraphs(plainBody)
                                val summary = paragraphs.firstOrNull()?.take(260)
                                    ?: "$headline — latest film coverage and entertainment update from $sourceLabel."
                                val fullStory = if (paragraphs.isNotEmpty()) {
                                    paragraphs.joinToString("\n\n")
                                } else {
                                    summary
                                }
                                val category = selectDynamicCategory(headline, currentCategories)
                                val (timeAgo, parsedMillis) = formatPubDate(currentPubDate)
                                val topic = currentCategories.firstOrNull { !it.equals("News", ignoreCase = true) }
                                    ?: category.label
                                val cleanArticleUrl = sanitizeLinkUrl(currentLink)

                                list.add(
                                    EntertainmentHighlight(
                                        id = "rss_${stableIdHash("$sourceLabel|${cleanArticleUrl.orEmpty()}|$headline")}",
                                        title = headline,
                                        summary = summary,
                                        fullStory = fullStory,
                                        category = category,
                                        bannerUrl = resolvedImage,
                                        timestamp = parsedMillis,
                                        formattedTime = timeAgo,
                                        tags = currentCategories.distinct().take(4).ifEmpty { listOf("Cinema", category.label) },
                                        topicChip = topic,
                                        sourceName = sourceLabel,
                                        articleUrl = cleanArticleUrl,
                                    )
                                )
                            }
                        }
                    }
                }
                eventType = parser.next()
                if (list.size >= maxItems) break
            }
        } catch (_: Exception) {
            // Skip unreachable feeds cleanly without blocking other sources
        }
        return list
    }

    private fun fetchGoogleNewsRss(
        feedUrl: String,
        defaultTopic: String,
        matchedInterest: String? = null,
        maxItems: Int = 10,
    ): List<EntertainmentHighlight> {
        val list = mutableListOf<EntertainmentHighlight>()
        try {
            val request = Request.Builder()
                .url(feedUrl)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) KryptonPlayer/1.0")
                .build()

            val xmlData = feedClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return emptyList()
                response.body?.string()
            } ?: return emptyList()

            val parser: XmlPullParser = Xml.newPullParser()
            parser.setInput(StringReader(xmlData))

            var eventType = parser.eventType
            var inItem = false
            var currentTitle = ""
            var currentPubDate = ""
            var currentLink = ""
            var currentSource = ""
            var currentDescription = ""
            var currentImageUrl: String? = null

            while (eventType != XmlPullParser.END_DOCUMENT) {
                val tagName = parser.name?.lowercase(Locale.ENGLISH).orEmpty()
                when (eventType) {
                    XmlPullParser.START_TAG -> {
                        if (tagName == "item") {
                            inItem = true
                            currentTitle = ""
                            currentPubDate = ""
                            currentLink = ""
                            currentSource = ""
                            currentDescription = ""
                            currentImageUrl = null
                        } else if (inItem) {
                            when (tagName) {
                                "title" -> currentTitle = safeNextText(parser)
                                "pubdate" -> currentPubDate = safeNextText(parser)
                                "link" -> currentLink = safeNextText(parser)
                                "source" -> currentSource = cleanHtml(safeNextText(parser))
                                "description" -> currentDescription = safeNextText(parser)
                                "media:content", "media:thumbnail", "enclosure" -> {
                                    val sanitized = sanitizeArtworkUrl(parser.getAttributeValue(null, "url"))
                                    if (sanitized != null && currentImageUrl == null) {
                                        currentImageUrl = sanitized
                                    }
                                }
                            }
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        if (tagName == "item" && inItem) {
                            inItem = false
                            if (currentTitle.isNotBlank()) {
                                val (cleanedTitle, suffixSource) = splitTitleAndPublisher(cleanHtml(currentTitle))
                                val publisher = currentSource.ifBlank { suffixSource }.ifBlank { "Entertainment Desk" }
                                val category = selectDynamicCategory(cleanedTitle, emptyList())
                                val (timeAgo, parsedMillis) = formatPubDate(currentPubDate)
                                val cleanedDesc = cleanGoogleNewsDescription(currentDescription, publisher, cleanedTitle)
                                val cleanArticleUrl = sanitizeLinkUrl(currentLink)
                                val story = if (cleanedDesc.length > 35) {
                                    "$cleanedDesc\n\nReported by $publisher ($timeAgo). Tap the title chip above to explore cast, ratings, and related releases."
                                } else {
                                    "$cleanedTitle\n\nCoverage via $publisher ($timeAgo). Explore cast details, ratings, and related cinema stories right inside Krypton Player."
                                }

                                list.add(
                                    EntertainmentHighlight(
                                        id = "gnews_${stableIdHash("$publisher|${cleanArticleUrl.orEmpty()}|$cleanedTitle")}",
                                        title = cleanedTitle,
                                        summary = cleanedDesc.ifBlank { "$publisher report — $timeAgo" },
                                        fullStory = story,
                                        category = category,
                                        bannerUrl = currentImageUrl ?: extractImageFromHtml(currentDescription),
                                        timestamp = parsedMillis,
                                        formattedTime = timeAgo,
                                        tags = buildList {
                                            add(category.label)
                                            if (matchedInterest != null) add(matchedInterest)
                                        }.distinct(),
                                        topicChip = matchedInterest ?: if (category == HighlightCategory.TRENDING) defaultTopic else category.label,
                                        sourceName = publisher,
                                        articleUrl = cleanArticleUrl,
                                        matchedInterests = listOfNotNull(matchedInterest),
                                    )
                                )
                            }
                        }
                    }
                }
                eventType = parser.next()
                if (list.size >= maxItems) break
            }
        } catch (_: Exception) {
            // Silently ignore offline errors
        }
        return list
    }

    private suspend fun resolveArticleArtworkAndLinks(
        articles: List<EntertainmentHighlight>,
        movieCatalog: List<TmdbMovie>,
        userInterests: List<String>,
    ): List<EntertainmentHighlight> = coroutineScope {
        val normalizedCatalog = movieCatalog.map { movie ->
            val keywords = significantWords(movie.title)
            Triple(movie, keywords, movie.title.lowercase(Locale.ENGLISH))
        }

        // First match articles against the in-memory TMDB movie catalog using whole-word boundaries
        val catalogMatched = articles.map { item ->
            val cleanBanner = sanitizeArtworkUrl(item.bannerUrl)
            val cleanFallback = sanitizeArtworkUrl(item.fallbackPosterUrl)?.takeIf { it != cleanBanner }
            val lowerHeadline = item.title.lowercase(Locale.ENGLISH)
            val matchedInterests = buildList {
                addAll(item.matchedInterests)
                userInterests.forEach { interest ->
                    val lower = interest.lowercase(Locale.ENGLISH)
                    val haystack = "${item.title} ${item.summary} ${item.topicChip} ${item.tags.joinToString(" ")}".lowercase(Locale.ENGLISH)
                    if (haystack.contains(lower) && interest !in this) {
                        add(interest)
                    }
                }
            }

            val hit = normalizedCatalog.firstOrNull { (_, words, fullTitle) ->
                (fullTitle.length >= 5 && containsWholePhrase(lowerHeadline, fullTitle)) ||
                    (words.size >= 2 && words.all { word -> containsWholePhrase(lowerHeadline, word) })
            }?.first

            if (hit != null) {
                val backdrop = hit.backdrop_path?.let { NetworkConfig.tmdbImageUrl("w1280", it) }
                    ?.let(::sanitizeArtworkUrl)
                val poster = hit.poster_path?.let { NetworkConfig.tmdbImageUrl("w780", it) }
                    ?.let(::sanitizeArtworkUrl)
                val chosenBanner = cleanBanner ?: backdrop ?: poster
                val chosenFallback = cleanFallback
                    ?: poster?.takeIf { it != chosenBanner }
                    ?: backdrop?.takeIf { it != chosenBanner }
                item.copy(
                    tmdbId = item.tmdbId ?: hit.id,
                    topicChip = hit.title,
                    bannerUrl = chosenBanner,
                    fallbackPosterUrl = chosenFallback,
                    rating = item.rating ?: hit.vote_average.toFloat().takeIf { it > 0f },
                    matchedInterests = matchedInterests,
                )
            } else {
                item.copy(
                    bannerUrl = cleanBanner,
                    fallbackPosterUrl = cleanFallback,
                    matchedInterests = matchedInterests,
                )
            }
        }

        // Resolve artwork for top missing-banner articles with tight timeouts & concurrency;
        // remaining cards immediately use the verified TMDB cinema art pool (zero 10-35s waterfall).
        val needArtIndices = catalogMatched.indices
            .filter { idx -> catalogMatched[idx].bannerUrl.isNullOrBlank() }
            .take(6)
            .toSet()

        val concurrencyGate = Semaphore(6)
        val resolvedArt = if (needArtIndices.isEmpty()) {
            emptyMap()
        } else {
            needArtIndices.map { idx ->
                async {
                    concurrencyGate.withPermit {
                        var updated = catalogMatched[idx]
                        val query = extractSearchCandidate(updated.title)
                        val match = if (query.isNotBlank()) {
                            withTimeoutOrNull(1600L) {
                                tmdbRepository.searchMulti(query, 1).getOrNull()
                            }?.firstOrNull()
                        } else null

                        updated = when (match) {
                            is TmdbSearchResult.Movie -> {
                                val poster = match.poster_path?.let { NetworkConfig.tmdbImageUrl("w780", it) }
                                    ?.let(::sanitizeArtworkUrl)
                                val detailsBackdrop = withTimeoutOrNull(1400L) {
                                    tmdbRepository.getMovieDetails(match.id).getOrNull()?.backdrop_path
                                        ?.let { NetworkConfig.tmdbImageUrl("w1280", it) }
                                }?.let(::sanitizeArtworkUrl)
                                val primaryArt = detailsBackdrop ?: poster
                                val secondaryArt = poster?.takeIf { it != primaryArt }
                                updated.copy(
                                    tmdbId = match.id.takeIf { it > 0 },
                                    isTvShow = false,
                                    topicChip = match.title,
                                    bannerUrl = primaryArt,
                                    fallbackPosterUrl = secondaryArt,
                                    rating = updated.rating ?: match.vote_average.toFloat().takeIf { it > 0f },
                                )
                            }
                            is TmdbSearchResult.TvShow -> {
                                val poster = match.poster_path?.let { NetworkConfig.tmdbImageUrl("w780", it) }
                                    ?.let(::sanitizeArtworkUrl)
                                val detailsBackdrop = withTimeoutOrNull(1400L) {
                                    tmdbRepository.getTvShowDetails(match.id).getOrNull()?.backdrop_path
                                        ?.let { NetworkConfig.tmdbImageUrl("w1280", it) }
                                }?.let(::sanitizeArtworkUrl)
                                val primaryArt = detailsBackdrop ?: poster
                                val secondaryArt = poster?.takeIf { it != primaryArt }
                                updated.copy(
                                    tmdbId = match.id.takeIf { it > 0 },
                                    isTvShow = true,
                                    topicChip = match.name,
                                    bannerUrl = primaryArt,
                                    fallbackPosterUrl = secondaryArt,
                                    rating = updated.rating ?: match.vote_average.toFloat().takeIf { it > 0f },
                                )
                            }
                            is TmdbSearchResult.Person -> {
                                val avatar = match.profile_path?.let { NetworkConfig.tmdbImageUrl("w780", it) }
                                    ?.let(::sanitizeArtworkUrl)
                                updated.copy(
                                    topicChip = match.name,
                                    actorName = updated.actorName ?: match.name,
                                    actorAvatarUrl = updated.actorAvatarUrl ?: avatar,
                                    bannerUrl = avatar,
                                )
                            }
                            null -> updated
                        }

                        // If TMDB search left a direct editorial URL without artwork, fetch its OpenGraph image
                        val directUrl = updated.articleUrl
                        if (updated.bannerUrl.isNullOrBlank() &&
                            !directUrl.isNullOrBlank() &&
                            !directUrl.contains("news.google.com", ignoreCase = true)
                        ) {
                            val ogMeta = withTimeoutOrNull(1500L) { fetchArticleOpenGraphMeta(directUrl) }
                            val ogImage = sanitizeArtworkUrl(ogMeta?.ogImage)
                            val ogDesc = ogMeta?.description?.takeIf { it.length > 50 }
                            if (ogImage != null || ogDesc != null) {
                                updated = updated.copy(
                                    bannerUrl = ogImage ?: updated.bannerUrl,
                                    summary = ogDesc?.take(260) ?: updated.summary,
                                    fullStory = if (ogDesc != null && updated.fullStory.length < 220) {
                                        ogDesc
                                    } else {
                                        updated.fullStory
                                    },
                                )
                            }
                        }
                        idx to updated
                    }
                }
            }.awaitAll().toMap()
        }

        // Build a diverse pool of verified high-res TMDB cinema stills & posters so no tail card ever renders blank
        val cinemaArtPool = movieCatalog.mapNotNull { movie ->
            val backdrop = movie.backdrop_path?.let { NetworkConfig.tmdbImageUrl("w1280", it) }
                ?.let(::sanitizeArtworkUrl)
            val poster = movie.poster_path?.let { NetworkConfig.tmdbImageUrl("w780", it) }
                ?.let(::sanitizeArtworkUrl)
            val primary = backdrop ?: poster ?: return@mapNotNull null
            val secondary = poster?.takeIf { it != primary } ?: backdrop?.takeIf { it != primary }
            primary to secondary
        }

        catalogMatched.mapIndexed { idx, originalItem ->
            val item = resolvedArt[idx] ?: originalItem
            if (cinemaArtPool.isEmpty()) {
                item
            } else {
                val poolIndex = (idx * 7 + (item.title.hashCode() and Int.MAX_VALUE)) % cinemaArtPool.size
                val altPoolIndex = (poolIndex + 3) % cinemaArtPool.size
                val (poolBanner, poolPoster) = cinemaArtPool[poolIndex]
                val (altBanner, _) = cinemaArtPool[altPoolIndex]

                val guaranteedBanner = sanitizeArtworkUrl(item.bannerUrl) ?: poolBanner
                val guaranteedFallback = sanitizeArtworkUrl(item.fallbackPosterUrl)
                    ?.takeIf { it != guaranteedBanner }
                    ?: poolPoster?.takeIf { it != guaranteedBanner }
                    ?: poolBanner.takeIf { it != guaranteedBanner }
                    ?: altBanner.takeIf { it != guaranteedBanner }

                item.copy(
                    bannerUrl = guaranteedBanner,
                    fallbackPosterUrl = guaranteedFallback,
                )
            }
        }
    }

    private fun rankAndInterleaveHighlights(
        items: List<EntertainmentHighlight>,
        interests: List<String>,
    ): List<EntertainmentHighlight> {
        val unique = items
            .distinctBy { it.title.trim().lowercase(Locale.ENGLISH) }
            .distinctBy { it.id }
        val scored = unique.sortedWith(
            compareByDescending<EntertainmentHighlight> { item ->
                var score = 0
                if (item.matchedInterests.isNotEmpty()) score += 100
                if (interests.any { interest ->
                        val q = interest.lowercase(Locale.ENGLISH)
                        item.title.lowercase(Locale.ENGLISH).contains(q) ||
                            item.topicChip.lowercase(Locale.ENGLISH).contains(q)
                    }
                ) score += 80
                if (!item.bannerUrl.isNullOrBlank()) score += 40
                if (item.reviews.isNotEmpty()) score += 25
                if (item.tmdbId != null) score += 15
                score
            }.thenByDescending { it.timestamp }
        )

        // Interleave TMDB spotlights & editorial articles evenly so top and tail items feel uniformly rich
        val withArtwork = scored.filter { !it.bannerUrl.isNullOrBlank() }
        val textOnly = scored.filter { it.bannerUrl.isNullOrBlank() }
        val ordered = withArtwork + textOnly

        val tmdbDeck = ordered.filter { it.sourceName == "TMDB" }.toMutableList()
        val editorialDeck = ordered.filter { it.sourceName != "TMDB" }.toMutableList()
        val interleaved = mutableListOf<EntertainmentHighlight>()
        while (interleaved.size < 32 && (tmdbDeck.isNotEmpty() || editorialDeck.isNotEmpty())) {
            if (editorialDeck.isNotEmpty()) interleaved.add(editorialDeck.removeAt(0))
            if (interleaved.size < 32 && tmdbDeck.isNotEmpty()) interleaved.add(tmdbDeck.removeAt(0))
        }
        return interleaved.take(32)
    }

    private fun fetchArticleOpenGraphMeta(url: String): ArticleOgMeta? {
        return try {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) KryptonPlayer/1.0")
                .build()
            val html = feedClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                response.body?.string()?.take(65_000)
            } ?: return null

            val ogImage = Regex(
                """<meta[^>]+(?:property|name)=["'](?:og:image:secure_url|og:image|twitter:image)["'][^>]+content=["']([^"']+)["']""",
                RegexOption.IGNORE_CASE
            ).find(html)?.groupValues?.getOrNull(1)
                ?: Regex(
                    """<meta[^>]+content=["']([^"']+)["'][^>]+(?:property|name)=["'](?:og:image:secure_url|og:image|twitter:image)["']""",
                    RegexOption.IGNORE_CASE
                ).find(html)?.groupValues?.getOrNull(1)

            val ogDesc = Regex(
                """<meta[^>]+(?:property|name)=["'](?:og:description|description)["'][^>]+content=["']([^"']+)["']""",
                RegexOption.IGNORE_CASE
            ).find(html)?.groupValues?.getOrNull(1)
                ?: Regex(
                    """<meta[^>]+content=["']([^"']+)["'][^>]+(?:property|name)=["'](?:og:description|description)["']""",
                    RegexOption.IGNORE_CASE
                ).find(html)?.groupValues?.getOrNull(1)

            ArticleOgMeta(
                ogImage = ogImage?.let(::decodeEntities)?.let(::sanitizeArtworkUrl),
                description = ogDesc?.let(::cleanHtml),
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun interestToGenreId(interest: String): String? {
        return when (interest.trim().lowercase(Locale.ENGLISH)) {
            "action" -> "28"
            "adventure" -> "12"
            "anime", "anime & animation", "animation" -> "16"
            "comedy" -> "35"
            "crime" -> "80"
            "documentary" -> "99"
            "drama" -> "18"
            "family" -> "10751"
            "fantasy" -> "14"
            "history" -> "36"
            "horror" -> "27"
            "music" -> "10402"
            "mystery" -> "9648"
            "romance" -> "10749"
            "sci-fi", "science fiction", "scifi" -> "878"
            "thriller" -> "53"
            "war" -> "10752"
            else -> null
        }
    }

    private fun TmdbReview.toHighlightReview(): HighlightReview? {
        val cleanedContent = cleanHtml(content).trim()
        if (cleanedContent.isBlank()) return null
        val displayAuthor = author_details?.name?.takeIf { it.isNotBlank() }
            ?: author_details?.username?.takeIf { it.isNotBlank() }
            ?: author.ifBlank { "Critic" }
        return HighlightReview(
            id = id,
            author = displayAuthor,
            content = cleanedContent,
            rating = author_details?.rating,
            createdAt = created_at?.take(10),
        )
    }

    private fun splitTitleAndPublisher(title: String): Pair<String, String> {
        val dashIndex = title.lastIndexOf(" - ")
        return if (dashIndex > 10) {
            title.substring(0, dashIndex).trim() to title.substring(dashIndex + 3).trim()
        } else {
            title.trim() to ""
        }
    }

    private fun selectDynamicCategory(title: String, rssCategories: List<String>): HighlightCategory {
        val lower = (title + " " + rssCategories.joinToString(" ")).lowercase(Locale.ENGLISH)
        return when {
            lower.contains("review") || lower.contains("verdict") || lower.contains("rating") -> HighlightCategory.REVIEW
            lower.contains("trailer") || lower.contains("teaser") || lower.contains("first look") -> HighlightCategory.FIRST_LOOK
            lower.contains("box office") || lower.contains("million") || lower.contains("crore") || lower.contains("record") -> HighlightCategory.BOX_OFFICE
            lower.contains("star") || lower.contains("actor") || lower.contains("actress") || lower.contains("cast") || lower.contains("interview") -> HighlightCategory.STAR_SPOTLIGHT
            lower.contains("breaking") || lower.contains("confirmed") || lower.contains("officially") -> HighlightCategory.BREAKING
            lower.contains("exclusive") || lower.contains("revealed") -> HighlightCategory.EXCLUSIVE
            else -> HighlightCategory.TRENDING
        }
    }

    private fun formatPubDate(rawDate: String): Pair<String, Long> {
        if (rawDate.isBlank()) return "Recently" to System.currentTimeMillis()
        val formats = listOf(
            "EEE, dd MMM yyyy HH:mm:ss z",
            "EEE, dd MMM yyyy HH:mm:ss Z",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
        )
        for (pattern in formats) {
            try {
                val sdf = SimpleDateFormat(pattern, Locale.ENGLISH)
                val date = sdf.parse(rawDate.trim()) ?: continue
                val millis = date.time
                val diff = (System.currentTimeMillis() - millis).coerceAtLeast(0L)
                val minutes = diff / (1000 * 60)
                val hours = minutes / 60
                val label = when {
                    hours < 1 -> "${minutes.coerceAtLeast(1)}m ago"
                    hours < 24 -> "${hours}h ago"
                    hours < 24 * 7 -> "${hours / 24}d ago"
                    else -> SimpleDateFormat("MMM d", Locale.ENGLISH).format(date)
                }
                return label to millis
            } catch (_: Exception) {
                // try next date pattern
            }
        }
        return "Today" to System.currentTimeMillis()
    }

    private fun safeNextText(parser: XmlPullParser): String {
        return try {
            parser.nextText().orEmpty()
        } catch (_: Exception) {
            ""
        }
    }

    private fun extractImageFromHtml(html: String): String? {
        if (html.isBlank()) return null
        val match = Regex(
            """<img[^>]+(?:data-lazy-src|data-src|src)=["']([^"']+)["']""",
            RegexOption.IGNORE_CASE
        ).find(html)
        val rawUrl = match?.groupValues?.getOrNull(1)
            ?: Regex("""<img[^>]+srcset=["']([^"'\s,]+)""", RegexOption.IGNORE_CASE)
                .find(html)?.groupValues?.getOrNull(1)
        return sanitizeArtworkUrl(rawUrl)
    }

    private fun cleanGoogleNewsDescription(
        rawHtml: String,
        publisher: String,
        headline: String = "",
    ): String {
        val text = cleanHtml(rawHtml)
            .replace(publisher, "")
            .replace(headline, "", ignoreCase = true)
            .replace("View Full Coverage on Google News", "")
            .trim()
        return if (text.length <= 28) "" else text
    }

    private fun splitCleanParagraphs(plainText: String): List<String> {
        return plainText
            .split(Regex("""\n{2,}"""))
            .map { it.trim() }
            .filter { it.length > 25 && !it.startsWith("The post ", ignoreCase = true) }
    }

    private fun cleanHtml(input: String): String {
        val withoutTags = input
            .replace(Regex("""<br\s*/?>|</p>|</div>""", RegexOption.IGNORE_CASE), "\n\n")
            .replace(Regex("""<[^>]+>"""), " ")
        return decodeEntities(withoutTags)
            .replace(Regex("""[ \t]{2,}"""), " ")
            .replace(Regex("""\n{3,}"""), "\n\n")
            .trim()
    }

    private fun decodeEntities(input: String): String {
        return input
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&#039;", "'")
            .replace("&#8217;", "'")
            .replace("&#8216;", "'")
            .replace("&#8220;", "\"")
            .replace("&#8221;", "\"")
            .replace("&#8211;", "–")
            .replace("&#8212;", "—")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&nbsp;", " ")
    }

    private fun significantWords(title: String): List<String> {
        return title.lowercase(Locale.ENGLISH)
            .replace(Regex("""[^a-z0-9\s]"""), " ")
            .split(Regex("""\s+"""))
            .filter { it.length >= 4 && it !in STOP_WORDS }
    }

    private val headlineGenericPrefixes = setOf(
        "watch", "exclusive", "breaking", "report", "review", "trailer", "first", "look",
        "why", "how", "what", "when", "here", "new", "best", "top", "update", "official",
    )

    private fun extractSearchCandidate(title: String): String {
        // Quoted title inside headline is the highest-signal search query (e.g. 'Dune: Part Two')
        Regex("""['"‘’“”]([^'"‘’“”]{3,40})['"‘’“”]""").find(title)?.groupValues?.getOrNull(1)?.let {
            return it.trim()
        }
        val beforeColon = title.substringBefore(":").trim()
        if (beforeColon.length in 3..34 && beforeColon.lowercase(Locale.ENGLISH) !in headlineGenericPrefixes) {
            return beforeColon
        }
        return title.split(Regex("""\s+"""))
            .map { it.trim(',', '.', '!', '?', ':', ';', '-', '–', '—') }
            .filter {
                it.length > 2 &&
                    it.firstOrNull()?.isUpperCase() == true &&
                    it.lowercase(Locale.ENGLISH) !in headlineGenericPrefixes
            }
            .take(3)
            .joinToString(" ")
            .trim()
    }

    private fun containsWholePhrase(lowerHaystack: String, lowerNeedle: String): Boolean {
        if (lowerNeedle.isBlank()) return false
        return Regex("""\b${Regex.escape(lowerNeedle)}\b""").containsMatchIn(lowerHaystack)
    }

    private fun sanitizeLinkUrl(rawUrl: String?): String? {
        val cleaned = rawUrl?.trim()?.takeIf { it.startsWith("http://") || it.startsWith("https://") }
            ?: return null
        return decodeEntities(cleaned)
    }

    private fun sanitizeArtworkUrl(rawUrl: String?): String? {
        val cleaned = rawUrl?.trim()?.let(::decodeEntities)?.takeIf { it.isNotBlank() }
            ?: return null
        val upgraded = when {
            cleaned.startsWith("//") -> "https:$cleaned"
            cleaned.startsWith("http://", ignoreCase = true) -> "https://${cleaned.substring(7)}"
            else -> cleaned
        }
        if (!upgraded.startsWith("https://", ignoreCase = true)) return null
        val lower = upgraded.lowercase(Locale.ENGLISH)
        if (lower.endsWith(".svg") ||
            lower.endsWith(".gif") ||
            lower.contains("scorecardresearch") ||
            lower.contains("feedburner") ||
            lower.contains("doubleclick") ||
            lower.contains("gravatar") ||
            lower.contains("googlesyndication") ||
            lower.contains("/1x1") ||
            lower.contains("pixel.")
        ) {
            return null
        }
        return upgraded
    }

    private fun stableIdHash(seed: String): String {
        return seed.hashCode().toUInt().toString(16)
    }

    private fun getRegionalCelebrities(country: CountryInfo): List<CelebritySpotlight> {
        return if (country.isIndia) {
            listOf(
                CelebritySpotlight("35742", "Shah Rukh Khan", null, "Actor", "Upcoming feature projects & global buzz"),
                CelebritySpotlight("1234946", "Alia Bhatt", null, "Actor", "Featured spotlight & upcoming releases"),
                CelebritySpotlight("91555", "Rajinikanth", null, "Actor", "Action releases & pan-India headlines"),
                CelebritySpotlight("85034", "Ranbir Kapoor", null, "Actor", "Major upcoming theatrical productions"),
            )
        } else {
            listOf(
                CelebritySpotlight("2037", "Cillian Murphy", null, "Actor", "Featured dramatic performances"),
                CelebritySpotlight("505710", "Zendaya", null, "Actor", "Global releases & awards buzz"),
                CelebritySpotlight("500", "Tom Cruise", null, "Actor", "IMAX action releases"),
                CelebritySpotlight("1253360", "Pedro Pascal", null, "Actor", "Upcoming franchise premieres"),
            )
        }
    }

    private fun getCuratedHighlightsFallback(country: CountryInfo): List<EntertainmentHighlight> {
        return if (country.isIndia) {
            listOf(
                EntertainmentHighlight(
                    id = "curated_in_1",
                    title = "Regional Blockbusters & Pan-India Action Slate Leads Weekend Highlights",
                    summary = "Upcoming theatrical releases and streaming premieres are drawing record audience anticipation across India.",
                    fullStory = "Connect to the internet or select your favorite genres in Interests above to pull live TMDB premieres, audience reviews, and Variety/Collider/Entertainment updates tailored to what you watch.",
                    category = HighlightCategory.TRENDING,
                    bannerUrl = null,
                    formattedTime = "Offline Highlight",
                    tags = listOf("Cinema", "New Movies"),
                    topicChip = "Cinema Highlights",
                    sourceName = "Krypton Highlights",
                )
            )
        } else {
            listOf(
                EntertainmentHighlight(
                    id = "curated_global_1",
                    title = "Global Box Office & Sci-Fi Premieres Headline This Week's Picks",
                    summary = "Follow upcoming premieres, critic reviews, and entertainment stories customized by your interests.",
                    fullStory = "Select your favorite genres or add custom topics in Interests to load live TMDB new releases, audience reviews, and cinema stories right inside Krypton Player.",
                    category = HighlightCategory.TRENDING,
                    bannerUrl = null,
                    formattedTime = "Offline Highlight",
                    tags = listOf("Movies", "Reviews"),
                    topicChip = "New Releases",
                    sourceName = "Krypton Highlights",
                )
            )
        }
    }

    private data class ArticleOgMeta(
        val ogImage: String?,
        val description: String?,
    )

    companion object {
        private const val CACHE_TTL_MS = 10 * 60_000L
        private val STOP_WORDS = setOf(
            "with", "that", "this", "from", "about", "after", "before", "review", "trailer",
            "movie", "movies", "film", "films", "news", "first", "look", "recap", "release",
        )
    }
}
