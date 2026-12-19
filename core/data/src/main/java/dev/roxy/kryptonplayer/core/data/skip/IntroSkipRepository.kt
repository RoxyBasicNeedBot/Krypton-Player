package dev.roxy.kryptonplayer.core.data.skip

import dev.roxy.kryptonplayer.core.data.network.subtitles.ImdbSuggestApi
import dev.roxy.kryptonplayer.core.data.repository.TmdbRepository
import dev.roxy.kryptonplayer.core.model.IntroSkipProvider
import dev.roxy.kryptonplayer.core.model.SkipSegment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

data class IntroSkipLookupResult(
    val segments: List<SkipSegment>,
    val matchedLabel: String? = null,
    val resolvedProvider: IntroSkipProvider? = null,
)

/**
 * Clean multi-provider intro / recap / outro / credits / preview resolver built directly
 * against public community APIs (AniSkip v2, IntroDB, TheIntroDB v3, SkipDB, and Jikan v4).
 * Includes duration-aware caching matching mpvRx Hybrid behavior.
 */
@Singleton
class IntroSkipRepository @Inject constructor(
    private val tmdbRepository: TmdbRepository,
    private val imdbSuggestApi: ImdbSuggestApi,
) {
    // Dedicated clean client so no internal app headers/interceptors leak to public skip APIs
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .build()

    private val cache = ConcurrentHashMap<String, IntroSkipLookupResult>()

    suspend fun findSkipSegments(
        title: String,
        fileName: String?,
        durationMs: Long,
        preferredProvider: IntroSkipProvider,
    ): IntroSkipLookupResult = withContext(Dispatchers.IO) {
        val parsed = IntroSkipParser.parseMediaTitle(title, fileName)
        if (parsed.explicitImdbId.isNullOrBlank() && !IntroSkipParser.isReliableTitleQuery(parsed.cleanTitle)) {
            return@withContext IntroSkipLookupResult(emptyList())
        }

        val durationBucket = if (durationMs > 0L) durationMs / 10_000L else 0L
        val cacheKey = "${preferredProvider.id}|${parsed.cleanTitle.lowercase()}|S${parsed.season}|E${parsed.episode}|$durationBucket"
        cache[cacheKey]?.let { return@withContext it }

        val result = when (preferredProvider) {
            IntroSkipProvider.ANI_SKIP -> fetchAniSkip(parsed, durationMs)
            IntroSkipProvider.INTRO_DB -> fetchViaExternalIds(parsed, durationMs, onlyProvider = IntroSkipProvider.INTRO_DB)
            IntroSkipProvider.THE_INTRO_DB -> fetchViaExternalIds(parsed, durationMs, onlyProvider = IntroSkipProvider.THE_INTRO_DB)
            IntroSkipProvider.SKIP_DB -> fetchViaExternalIds(parsed, durationMs, onlyProvider = IntroSkipProvider.SKIP_DB)
            IntroSkipProvider.HYBRID -> fetchHybrid(parsed, durationMs)
        }

        if (cache.size > 120) {
            cache.clear()
        }
        cache[cacheKey] = result
        result
    }

    private suspend fun fetchHybrid(
        parsed: ParsedEpisodeInfo,
        durationMs: Long,
    ): IntroSkipLookupResult = coroutineScope {
        val idsDeferred = async { resolveExternalIds(parsed) }
        val aniSkipDeferred = if (parsed.episode != null) {
            async { fetchAniSkip(parsed, durationMs) }
        } else {
            null
        }

        // For anime files, check AniSkip first so OP/ED timings match fansub/anime cuts best
        if (parsed.isLikelyAnime && aniSkipDeferred != null) {
            val aniRes = aniSkipDeferred.await()
            if (aniRes.segments.isNotEmpty()) {
                return@coroutineScope aniRes
            }
        }

        val ids = idsDeferred.await()
        val idDeferreds = buildList {
            if (ids.imdbId != null) {
                add(async { fetchIntroDb(ids.imdbId, parsed.season, parsed.episode, durationMs) })
                add(async { fetchSkipDb(ids.imdbId, parsed.season, parsed.episode, durationMs) })
            }
            if (ids.tmdbId != null || ids.imdbId != null) {
                add(async { fetchTheIntroDb(ids.tmdbId, ids.imdbId, parsed.season, parsed.episode, durationMs) })
            }
        }

        val combined = mutableListOf<SkipSegment>()
        var firstProvider: IntroSkipProvider? = null
        for (deferred in idDeferreds) {
            val segs = deferred.await()
            if (segs.isNotEmpty()) {
                if (firstProvider == null) firstProvider = segs.first().provider
                combined.addAll(segs)
            }
        }

        if (!parsed.isLikelyAnime && aniSkipDeferred != null && combined.isEmpty()) {
            val aniRes = aniSkipDeferred.await()
            if (aniRes.segments.isNotEmpty()) {
                return@coroutineScope aniRes
            }
        }

        val merged = IntroSkipParser.normalizeAndDedupe(combined, durationMs)
        IntroSkipLookupResult(
            segments = merged,
            matchedLabel = parsed.cleanTitle,
            resolvedProvider = firstProvider ?: merged.firstOrNull()?.provider,
        )
    }

    private suspend fun fetchViaExternalIds(
        parsed: ParsedEpisodeInfo,
        durationMs: Long,
        onlyProvider: IntroSkipProvider,
    ): IntroSkipLookupResult {
        val ids = resolveExternalIds(parsed)
        val segments = when (onlyProvider) {
            IntroSkipProvider.INTRO_DB -> ids.imdbId?.let {
                fetchIntroDb(it, parsed.season, parsed.episode, durationMs)
            }.orEmpty()
            IntroSkipProvider.THE_INTRO_DB -> if (ids.tmdbId != null || ids.imdbId != null) {
                fetchTheIntroDb(ids.tmdbId, ids.imdbId, parsed.season, parsed.episode, durationMs)
            } else {
                emptyList()
            }
            IntroSkipProvider.SKIP_DB -> ids.imdbId?.let {
                fetchSkipDb(it, parsed.season, parsed.episode, durationMs)
            }.orEmpty()
            else -> emptyList()
        }
        return IntroSkipLookupResult(
            segments = segments,
            matchedLabel = parsed.cleanTitle,
            resolvedProvider = if (segments.isNotEmpty()) onlyProvider else null,
        )
    }

    private fun fetchAniSkip(
        parsed: ParsedEpisodeInfo,
        durationMs: Long,
    ): IntroSkipLookupResult {
        val episode = parsed.episode ?: return IntroSkipLookupResult(emptyList())
        val encodedQuery = runCatching { URLEncoder.encode(parsed.cleanTitle, Charsets.UTF_8.name()) }.getOrNull()
            ?: return IntroSkipLookupResult(emptyList())
        val jikanBody = httpGet("https://api.jikan.moe/v4/anime?q=$encodedQuery&limit=5") ?: return IntroSkipLookupResult(emptyList())
        val malId = IntroSkipParser.parseJikanMalId(jikanBody, parsed.cleanTitle) ?: return IntroSkipLookupResult(emptyList())
        val lengthSec = if (durationMs > 0L) durationMs / 1000.0 else 0.0
        val url = "https://api.aniskip.com/v2/skip-times/$malId/$episode" +
            "?types=op&types=ed&types=mixed-op&types=mixed-ed&types=recap&episodeLength=$lengthSec"
        val body = httpGet(url) ?: return IntroSkipLookupResult(emptyList())
        val segs = IntroSkipParser.parseAniSkipJson(body, durationMs)
        return IntroSkipLookupResult(
            segments = segs,
            matchedLabel = parsed.cleanTitle,
            resolvedProvider = if (segs.isNotEmpty()) IntroSkipProvider.ANI_SKIP else null,
        )
    }

    private fun fetchIntroDb(
        imdbId: String,
        season: Int?,
        episode: Int?,
        durationMs: Long,
    ): List<SkipSegment> {
        val params = buildString {
            append("imdb_id=").append(imdbId)
            if (season != null) append("&season=").append(season)
            if (episode != null) append("&episode=").append(episode)
        }
        val body = httpGet("https://api.introdb.app/segments?$params") ?: return emptyList()
        return IntroSkipParser.parseIntroDbJson(body, durationMs)
    }

    private fun fetchTheIntroDb(
        tmdbId: Int?,
        imdbId: String?,
        season: Int?,
        episode: Int?,
        durationMs: Long,
    ): List<SkipSegment> {
        val idParam = when {
            tmdbId != null -> "tmdb_id=$tmdbId"
            !imdbId.isNullOrBlank() -> "imdb_id=$imdbId"
            else -> return emptyList()
        }
        val params = buildString {
            append(idParam)
            if (season != null) append("&season=").append(season)
            if (episode != null) append("&episode=").append(episode)
        }
        val body = httpGet("https://api.theintrodb.org/v3/media?$params") ?: return emptyList()
        return IntroSkipParser.parseTheIntroDbJson(body, durationMs)
    }

    private fun fetchSkipDb(
        imdbId: String,
        season: Int?,
        episode: Int?,
        durationMs: Long,
    ): List<SkipSegment> {
        val params = buildString {
            append("imdb_id=").append(imdbId)
            if (season != null) append("&season=").append(season)
            if (episode != null) append("&episode=").append(episode)
            if (durationMs > 0L) append("&duration=").append(durationMs / 1000L)
        }
        val body = httpGet("https://api.skipdb.tv/api/segments?$params") ?: return emptyList()
        return IntroSkipParser.parseSkipDbJson(body, durationMs)
    }

    private data class ExternalIds(
        val tmdbId: Int? = null,
        val imdbId: String? = null,
    )

    private suspend fun resolveExternalIds(parsed: ParsedEpisodeInfo): ExternalIds {
        if (!parsed.explicitImdbId.isNullOrBlank()) {
            return ExternalIds(imdbId = parsed.explicitImdbId)
        }
        var tmdbId: Int? = null
        var imdbId: String? = null

        val searchResults = tmdbRepository.searchMulti(parsed.cleanTitle).getOrNull().orEmpty()
        val preferTv = parsed.episode != null
        val scoredMatches = searchResults.mapNotNull { result ->
            val (candidateTitle, candidateYear, isTv) = when (result) {
                is dev.roxy.kryptonplayer.core.data.network.models.TmdbSearchResult.TvShow ->
                    Triple(result.name, result.first_air_date?.take(4)?.toIntOrNull(), true)
                is dev.roxy.kryptonplayer.core.data.network.models.TmdbSearchResult.Movie ->
                    Triple(result.title, result.release_date?.take(4)?.toIntOrNull(), false)
                else -> return@mapNotNull null
            }
            var score = IntroSkipParser.titleSimilarityScore(parsed.cleanTitle, candidateTitle)
            if (score < 0.65) return@mapNotNull null
            if (preferTv == isTv) score += 0.12
            if (parsed.year != null && candidateYear == parsed.year) score += 0.18
            result to score
        }.sortedByDescending { it.second }

        val best = scoredMatches.firstOrNull()?.first

        when (best) {
            is dev.roxy.kryptonplayer.core.data.network.models.TmdbSearchResult.TvShow -> {
                tmdbId = best.id
                imdbId = tmdbRepository.getTvShowDetails(best.id).getOrNull()?.external_ids?.imdb_id
            }
            is dev.roxy.kryptonplayer.core.data.network.models.TmdbSearchResult.Movie -> {
                tmdbId = best.id
                val movieDetails = tmdbRepository.getMovieDetails(best.id).getOrNull()
                imdbId = movieDetails?.imdb_id ?: movieDetails?.external_ids?.imdb_id
            }
            else -> Unit
        }

        if (imdbId.isNullOrBlank()) {
            val suggestQuery = parsed.cleanTitle.lowercase().replace(Regex("[^a-z0-9]"), "_").take(25)
            if (suggestQuery.isNotBlank()) {
                val suggestResp = runCatching { imdbSuggestApi.suggest(suggestQuery) }.getOrNull()
                imdbId = suggestResp?.d
                    ?.filter { it.id?.startsWith("tt") == true && it.typeId != "name" }
                    ?.mapNotNull { item ->
                        val sim = IntroSkipParser.titleSimilarityScore(parsed.cleanTitle, item.title.orEmpty())
                        val yearBonus = if (parsed.year != null && item.year == parsed.year) 0.15 else 0.0
                        if (sim >= 0.65) item to (sim + yearBonus) else null
                    }
                    ?.maxByOrNull { it.second }
                    ?.first
                    ?.id
            }
        }

        return ExternalIds(tmdbId = tmdbId, imdbId = imdbId?.takeIf { it.isNotBlank() })
    }

    private fun httpGet(url: String): String? {
        val req = Request.Builder()
            .url(url)
            .get()
            .header("User-Agent", "KryptonPlayer/1.0")
            .header("Accept", "application/json")
            .build()
        return runCatching {
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                resp.body?.string()
            }
        }.getOrNull()
    }
}
