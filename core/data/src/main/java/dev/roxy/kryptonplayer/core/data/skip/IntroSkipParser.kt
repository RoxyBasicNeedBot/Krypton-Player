package dev.roxy.kryptonplayer.core.data.skip

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import dev.roxy.kryptonplayer.core.model.IntroSkipProvider
import dev.roxy.kryptonplayer.core.model.SkipSegment
import dev.roxy.kryptonplayer.core.model.SkipSegmentType

data class ParsedEpisodeInfo(
    val cleanTitle: String,
    val season: Int? = null,
    val episode: Int? = null,
    val year: Int? = null,
    val isLikelyAnime: Boolean = false,
    val explicitImdbId: String? = null,
)

/**
 * Pure-Kotlin parsers for episode filenames/titles and public skip-segment APIs:
 * - AniSkip v2 (`api.aniskip.com/v2/skip-times/{malId}/{episode}`)
 * - IntroDB (`api.introdb.app/segments?imdb_id=...`)
 * - TheIntroDB v3 (`api.theintrodb.org/v3/media?tmdb_id=...`)
 * - SkipDB (`api.skipdb.tv/api/segments?imdb_id=...`)
 * - Jikan v4 MAL ID search (`api.jikan.moe/v4/anime?q=...`)
 */
object IntroSkipParser {

    private val FILE_EXT_REGEX = Regex("""\.(mkv|mp4|avi|mov|wmv|flv|webm|m4v|ts|m2ts)$""", RegexOption.IGNORE_CASE)
    private val IMDB_ID_REGEX = Regex("""\b(tt\d{6,10})\b""", RegexOption.IGNORE_CASE)
    private val BRACKET_TAG_REGEX = Regex("""\[[^\]]*]""")
    private val PAREN_YEAR_REGEX = Regex("""\((\d{4})\)""")
    private val BARE_YEAR_REGEX = Regex("""\b(19\d{2}|20\d{2})\b""")
    private val SXXEXX_REGEX = Regex("""\bS(\d{1,2})[\s._-]*E(\d{1,3})\b""", RegexOption.IGNORE_CASE)
    private val X_EP_REGEX = Regex("""\b(\d{1,2})x(\d{1,3})\b""", RegexOption.IGNORE_CASE)
    private val SEASON_EP_WORD_REGEX = Regex(
        """\bSeason[\s._-]*(\d{1,2})[\s._-]*(?:Episode|Ep)[\s._-]*(\d{1,3})\b""",
        RegexOption.IGNORE_CASE,
    )
    private val ANIME_DASH_EP_REGEX = Regex("""\s[-–—]\s(\d{1,4})(?:v\d)?(?=\s|$|\(|\[)""")
    private val EP_WORD_REGEX = Regex("""\b(?:Episode|Ep\.?|E)[\s._-]*(\d{1,4})(?:v\d)?\b""", RegexOption.IGNORE_CASE)
    private val SEASON_ONLY_REGEX = Regex("""\b(?:Season|S)[\s._-]*(\d{1,2})\b""", RegexOption.IGNORE_CASE)
    private val RELEASE_JUNK_REGEX = Regex(
        """\b(2160p|4k|1080p|720p|480p|360p|uhd|hdr10\+?|hdr|dv|dolby[\s._-]*vision|web[\s._-]*dl|webrip|bluray|blu[\s._-]*ray|bdrip|brrip|hdtv|remux|x264|x265|h[\s._-]*264|h[\s._-]*265|hevc|av1|aac\d?(?:\.\d)?|flac|eac3|ac3|ddp\d?(?:\.\d)?|dts|opus|10bit|8bit|dual[\s._-]*audio|multi[\s._-]*sub|esub|msub|hindi|eng|english|jpn|japanese|sub|dub|uncensored|repack|proper|extended|internal)\b.*$""",
        RegexOption.IGNORE_CASE,
    )
    private val FANSUB_HINT_REGEX = Regex(
        """\[(subsplease|erai-raws|judas|horriblesubs|ember|asw|toonshub|dkb|kayoanime|golumpa|cleop|mtbb|varyg|yameii)""",
        RegexOption.IGNORE_CASE,
    )

    private const val MIN_SEGMENT_DURATION_MS = 3_000L
    private const val MAX_SEGMENT_FRACTION = 0.90

    fun parseMediaTitle(rawTitle: String, fallbackFileName: String? = null): ParsedEpisodeInfo {
        val combined = rawTitle.ifBlank { fallbackFileName.orEmpty() }.trim()
        if (combined.isEmpty()) return ParsedEpisodeInfo(cleanTitle = "")

        val explicitImdb = IMDB_ID_REGEX.find(combined)?.groupValues?.getOrNull(1)?.lowercase()
            ?: fallbackFileName?.let { IMDB_ID_REGEX.find(it)?.groupValues?.getOrNull(1)?.lowercase() }

        val likelyAnime = FANSUB_HINT_REGEX.containsMatchIn(combined) ||
            (fallbackFileName != null && FANSUB_HINT_REGEX.containsMatchIn(fallbackFileName))

        var work = combined
            .replace(FILE_EXT_REGEX, "")
            .replace(BRACKET_TAG_REGEX, " ")
            .replace('_', ' ')
            .replace('.', ' ')
            .replace(Regex("""\s+"""), " ")
            .trim()

        var season: Int? = null
        var episode: Int? = null
        var episodeMatchedByDash = false
        var titleCutIndex = work.length

        SXXEXX_REGEX.find(work)?.let { m ->
            season = m.groupValues[1].toIntOrNull()
            episode = m.groupValues[2].toIntOrNull()
            titleCutIndex = minOf(titleCutIndex, m.range.first)
        } ?: X_EP_REGEX.find(work)?.let { m ->
            season = m.groupValues[1].toIntOrNull()
            episode = m.groupValues[2].toIntOrNull()
            titleCutIndex = minOf(titleCutIndex, m.range.first)
        } ?: SEASON_EP_WORD_REGEX.find(work)?.let { m ->
            season = m.groupValues[1].toIntOrNull()
            episode = m.groupValues[2].toIntOrNull()
            titleCutIndex = minOf(titleCutIndex, m.range.first)
        } ?: ANIME_DASH_EP_REGEX.find(work)?.let { m ->
            episode = m.groupValues[1].toIntOrNull()
            episodeMatchedByDash = true
            titleCutIndex = minOf(titleCutIndex, m.range.first)
        } ?: EP_WORD_REGEX.find(work)?.let { m ->
            episode = m.groupValues[1].toIntOrNull()
            titleCutIndex = minOf(titleCutIndex, m.range.first)
        }

        val beforeEp = work.substring(0, titleCutIndex).trim()
        if (season == null) {
            SEASON_ONLY_REGEX.find(beforeEp)?.let { sm ->
                season = sm.groupValues[1].toIntOrNull()
            }
        }

        val year = PAREN_YEAR_REGEX.find(work)?.groupValues?.getOrNull(1)?.toIntOrNull()
            ?: BARE_YEAR_REGEX.find(beforeEp)?.groupValues?.getOrNull(1)?.toIntOrNull()

        var clean = beforeEp
            .replace(PAREN_YEAR_REGEX, " ")
            .replace(RELEASE_JUNK_REGEX, " ")
            .replace(SEASON_ONLY_REGEX, " ")
            .replace(Regex("""\s*[-–—:]+\s*$"""), "")
            .replace(Regex("""\s+"""), " ")
            .trim()

        // Strip trailing bare year only if title stays non-empty (keeps movies like "1917" / "2012")
        if (year != null && clean.endsWith(year.toString())) {
            val withoutYear = clean.removeSuffix(year.toString()).trim().trimEnd('-', ' ')
            if (withoutYear.length >= 2) clean = withoutYear
        }

        val isAnime = likelyAnime || (episodeMatchedByDash && season == null && episode != null)
        return ParsedEpisodeInfo(
            cleanTitle = clean.ifBlank { combined.replace(FILE_EXT_REGEX, "").trim() },
            season = season ?: if (episode != null) 1 else null,
            episode = episode,
            year = year,
            isLikelyAnime = isAnime,
            explicitImdbId = explicitImdb,
        )
    }

    fun parseJikanMalId(json: String, targetTitle: String): Int? {
        val root = parseObject(json) ?: return null
        val data = root.get("data")?.takeIf { it.isJsonArray }?.asJsonArray ?: return null
        if (data.size() == 0) return null

        val normTarget = normalizeCompare(targetTitle)
        var bestId: Int? = null
        var bestScore = Int.MIN_VALUE

        for (elem in data) {
            val obj = elem.takeIf { it.isJsonObject }?.asJsonObject ?: continue
            val malId = obj.optInt("mal_id") ?: continue
            val candidates = listOfNotNull(
                obj.optString("title"),
                obj.optString("title_english"),
                obj.optString("title_japanese"),
            )
            var score = 0
            for (cand in candidates) {
                val normCand = normalizeCompare(cand)
                when {
                    normCand == normTarget -> score = maxOf(score, 100)
                    normTarget.isNotEmpty() && normCand.contains(normTarget) -> score = maxOf(score, 70)
                    normCand.isNotEmpty() && normTarget.contains(normCand) -> score = maxOf(score, 60)
                }
            }
            if (score > bestScore) {
                bestScore = score
                bestId = malId
            }
        }
        return bestId
    }

    fun parseAniSkipJson(json: String, durationMs: Long): List<SkipSegment> {
        val root = parseObject(json) ?: return emptyList()
        val results = root.get("results")?.takeIf { it.isJsonArray }?.asJsonArray ?: return emptyList()
        val parsed = mutableListOf<SkipSegment>()
        for (elem in results) {
            val obj = elem.takeIf { it.isJsonObject }?.asJsonObject ?: continue
            val skipType = obj.optString("skipType")?.lowercase().orEmpty()
            val mappedType = when (skipType) {
                "op", "mixed-op" -> SkipSegmentType.INTRO
                "ed", "mixed-ed" -> SkipSegmentType.OUTRO
                "recap" -> SkipSegmentType.RECAP
                else -> continue
            }
            val interval = obj.get("interval")?.takeIf { it.isJsonObject }?.asJsonObject ?: continue
            val startSec = interval.optDouble("startTime") ?: continue
            val endSec = interval.optDouble("endTime") ?: continue
            parsed.add(
                SkipSegment(
                    type = mappedType,
                    startMs = (startSec * 1000.0).toLong().coerceAtLeast(0L),
                    endMs = (endSec * 1000.0).toLong().coerceAtLeast(0L),
                    provider = IntroSkipProvider.ANI_SKIP,
                ),
            )
        }
        return normalizeAndDedupe(parsed, durationMs)
    }

    fun parseIntroDbJson(json: String, durationMs: Long): List<SkipSegment> {
        val root = parseObject(json) ?: return emptyList()
        val parsed = mutableListOf<SkipSegment>()
        val mapping = listOf(
            "intro" to SkipSegmentType.INTRO,
            "recap" to SkipSegmentType.RECAP,
            "outro" to SkipSegmentType.OUTRO,
            "post_credits" to SkipSegmentType.CREDITS,
        )
        for ((key, type) in mapping) {
            val segObj = root.get(key)?.takeIf { it.isJsonObject }?.asJsonObject ?: continue
            val startMs = segObj.optLong("start_ms")
                ?: segObj.optDouble("start_sec")?.let { (it * 1000.0).toLong() }
                ?: continue
            val endMs = segObj.optLong("end_ms")
                ?: segObj.optDouble("end_sec")?.let { (it * 1000.0).toLong() }
                ?: continue
            val confidence = segObj.optDouble("confidence")
            parsed.add(
                SkipSegment(
                    type = type,
                    startMs = startMs.coerceAtLeast(0L),
                    endMs = endMs.coerceAtLeast(0L),
                    provider = IntroSkipProvider.INTRO_DB,
                    confidence = confidence,
                ),
            )
        }
        return normalizeAndDedupe(parsed, durationMs)
    }

    fun parseTheIntroDbJson(json: String, durationMs: Long): List<SkipSegment> {
        val root = parseObject(json) ?: return emptyList()
        val parsed = mutableListOf<SkipSegment>()
        val mapping = listOf(
            "intro" to SkipSegmentType.INTRO,
            "recap" to SkipSegmentType.RECAP,
            "outro" to SkipSegmentType.OUTRO,
            "credits" to SkipSegmentType.CREDITS,
            "preview" to SkipSegmentType.PREVIEW,
        )
        for ((key, type) in mapping) {
            val arr = root.get(key)?.takeIf { it.isJsonArray }?.asJsonArray ?: continue
            for (elem in arr) {
                val obj = elem.takeIf { it.isJsonObject }?.asJsonObject ?: continue
                val startMs = obj.optLong("start_ms") ?: 0L
                val endMs = obj.optLong("end_ms") ?: if (durationMs > 0L) durationMs else continue
                parsed.add(
                    SkipSegment(
                        type = type,
                        startMs = startMs.coerceAtLeast(0L),
                        endMs = endMs.coerceAtLeast(0L),
                        provider = IntroSkipProvider.THE_INTRO_DB,
                        confidence = obj.optDouble("confidence"),
                    ),
                )
            }
        }
        return normalizeAndDedupe(parsed, durationMs)
    }

    fun parseSkipDbJson(json: String, durationMs: Long): List<SkipSegment> {
        val root = parseObject(json) ?: return emptyList()
        val container = root.get("segments")?.takeIf { it.isJsonObject }?.asJsonObject ?: return emptyList()
        val parsed = mutableListOf<SkipSegment>()
        val mapping = listOf(
            "intro" to SkipSegmentType.INTRO,
            "recap" to SkipSegmentType.RECAP,
            "outro" to SkipSegmentType.OUTRO,
            "preview" to SkipSegmentType.PREVIEW,
        )
        for ((key, type) in mapping) {
            val obj = container.get(key)?.takeIf { it.isJsonObject }?.asJsonObject ?: continue
            val startMs = obj.optLong("start_ms") ?: continue
            val endMs = obj.optLong("end_ms") ?: continue
            parsed.add(
                SkipSegment(
                    type = type,
                    startMs = startMs.coerceAtLeast(0L),
                    endMs = endMs.coerceAtLeast(0L),
                    provider = IntroSkipProvider.SKIP_DB,
                    confidence = obj.optDouble("confidence"),
                ),
            )
        }
        return normalizeAndDedupe(parsed, durationMs)
    }

    fun normalizeAndDedupe(segments: List<SkipSegment>, durationMs: Long): List<SkipSegment> {
        if (segments.isEmpty()) return emptyList()
        val valid = segments.mapNotNull { seg ->
            val clampedStart = if (durationMs > 0L) seg.startMs.coerceIn(0L, durationMs) else seg.startMs.coerceAtLeast(0L)
            val clampedEnd = if (durationMs > 0L) seg.endMs.coerceIn(0L, durationMs) else seg.endMs.coerceAtLeast(0L)
            val len = clampedEnd - clampedStart
            if (len < MIN_SEGMENT_DURATION_MS) return@mapNotNull null
            if (durationMs > 0L && len.toDouble() > durationMs.toDouble() * MAX_SEGMENT_FRACTION) return@mapNotNull null
            seg.copy(startMs = clampedStart, endMs = clampedEnd)
        }

        // Deduplicate per type keeping highest confidence (or first valid result)
        val byType = LinkedHashMap<SkipSegmentType, SkipSegment>()
        for (seg in valid) {
            val existing = byType[seg.type]
            if (existing == null) {
                byType[seg.type] = seg
            } else {
                val existingConf = existing.confidence ?: 0.5
                val newConf = seg.confidence ?: 0.5
                if (newConf > existingConf) byType[seg.type] = seg
            }
        }
        return byType.values.sortedBy { it.startMs }
    }

    private fun normalizeCompare(raw: String): String {
        return raw.lowercase().replace(Regex("[^a-z0-9]"), "")
    }

    private fun parseObject(raw: String): JsonObject? {
        if (raw.isBlank()) return null
        return runCatching { JsonParser.parseString(raw) }.getOrNull()
            ?.takeIf { it.isJsonObject }
            ?.asJsonObject
    }

    private fun JsonObject.optString(key: String): String? =
        get(key)?.takeIf(JsonElement::isJsonPrimitive)?.let { runCatching { it.asString }.getOrNull() }

    private fun JsonObject.optInt(key: String): Int? =
        get(key)?.takeIf(JsonElement::isJsonPrimitive)?.let { runCatching { it.asInt }.getOrNull() }

    private fun JsonObject.optLong(key: String): Long? =
        get(key)?.takeIf(JsonElement::isJsonPrimitive)?.let { runCatching { it.asLong }.getOrNull() }

    private fun JsonObject.optDouble(key: String): Double? =
        get(key)?.takeIf(JsonElement::isJsonPrimitive)?.let { runCatching { it.asDouble }.getOrNull() }
}
