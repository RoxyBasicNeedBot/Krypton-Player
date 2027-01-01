package dev.roxy.kryptonplayer.core.data.lyrics

import android.net.Uri
import android.util.Base64
import android.util.Log
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.reflect.TypeToken
import dev.roxy.kryptonplayer.core.data.repository.PreferencesRepository
import dev.roxy.kryptonplayer.core.model.LyricsProviderOption
import dev.roxy.kryptonplayer.core.model.PlayerPreferences
import java.io.IOException
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

@Singleton
class LyricsRepository @Inject constructor(
    private val preferencesRepository: PreferencesRepository,
) {

    companion object {
        private const val TAG = "LyricsRepository"
        private const val USER_AGENT = "KryptonPlayer/1.0 (+https://github.com/RoxyBasicNeedBot/Krypton-Player)"
        private const val LRCLIB_URL = "https://lrclib.net/api"
        private const val BETTER_LYRICS_URL = "https://lyrics-api.boidu.dev"
        private const val UNISON_URL = "https://unison.betterlyrics.org"
        private const val LRC_RED_URL = "https://lrc.red"
        private const val DEEZER_API_URL = "https://api.deezer.com"
        private const val DEEZER_AUTH_URL = "https://auth.deezer.com/login/anonymous?jo=p&rto=c"
        private const val DEEZER_PIPE_URL = "https://pipe.deezer.com/api"
        private const val NETEASE_SEARCH_URL = "https://music.163.com/api/search/get"
        private const val NETEASE_LYRIC_URL = "https://music.163.com/api/song/lyric"
        private const val QQ_MUSIC_URL = "https://u.y.qq.com/cgi-bin/musicu.fcg"
        private const val KUGOU_SONG_SEARCH_URL = "https://mobileservice.kugou.com/api/v3/search/song"
        private const val KUGOU_LYRIC_SEARCH_URL = "https://lyrics.kugou.com/search"
        private const val KUGOU_LYRIC_DOWNLOAD_URL = "https://lyrics.kugou.com/download"
        private const val ITUNES_SEARCH_URL = "https://itunes.apple.com/search"
        private const val DURATION_TOLERANCE_SEC = 8
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private val YOULY_PLUS_SERVERS = listOf(
            "https://lyricsplus.prjktla.my.id",
            "https://lyricsplus.binimum.org",
        )
        private val DECORATION_REGEX = Regex("\\s*[(（\\[【「『《].*?[)）\\]】」』》]")
        private val NON_ALNUM_REGEX = Regex("[^\\p{L}\\p{N}]")

        fun cleanVideoSongTitle(rawTitle: String): String {
            var text = rawTitle
            if (text.contains("name=") || text.contains("fileName=")) {
                try {
                    val uri = Uri.parse(text)
                    val param = uri.getQueryParameter("name") ?: uri.getQueryParameter("fileName")
                    if (!param.isNullOrBlank()) text = param
                } catch (_: Exception) {}
            }
            try {
                text = URLDecoder.decode(text, "UTF-8")
            } catch (_: Exception) {}
            if (text.contains("/") || text.contains("\\")) {
                text = text.replace("\\", "/").substringAfterLast("/")
            }
            text = text.replace(Regex("(?i)\\.(mp4|mkv|webm|avi|mov|flv|ts|m4v|mp3|aac|flac|wav|ogg|opus|m4a)$"), "")
            text = text.replace("_", " ").replace("+", " ")
            text = text.replace(Regex("(?<!\\bfeat)(?<!\\bft)\\.", RegexOption.IGNORE_CASE), " ")
            text = text.replace(Regex("@[a-zA-Z0-9_]+"), "")
            text = text.replace(Regex("(?i)t\\.me/[a-zA-Z0-9_]+"), "")
            text = text.replace(Regex("(?i)\\b(1080p|720p|480p|360p|4k|2160p|8k|hdr|bluray|web-dl|webrip|dvdrip|x264|x265|hevc|60fps|aac|dts|hd)\\b"), "")
            text = text.replace(Regex("(?i)[\\[\\(\\{][^\\]\\)\\}]*?(?:official|video|audio|lyrics|lyric|remix|1080p|720p|4k|hd|song|teaser|trailer|lofi|slowed|visualizer|remaster)[^\\]\\)\\}]*?[\\]\\)\\}]"), "")
            text = text.replace(Regex("(?i)\\b(official music video|official video|music video|lyric video|lyrics video|lyrical video|full video|video song|full song|audio song|official audio|short film|visualizer|lyrics)\\b"), "")
            text = text.replace(Regex("[\\[\\(\\{]\\s*[\\]\\)\\}]"), "")
            if (text.contains("|")) {
                val pipes = text.split("|").map { it.trim() }.filter { it.isNotBlank() }
                text = pipes.take(2).joinToString(" - ")
            }
            val cleaned = text.replace(Regex("\\s+"), " ").trim()
            return if (cleaned.isBlank()) rawTitle.substringBeforeLast(".").trim() else cleaned
        }
    }

    private val gson = Gson()
    private val client = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    // In-memory cache keyed by (cleanTitle, artist, providerId, enabledMask)
    private val memoryCache = ConcurrentHashMap<String, LyricsData>()
    // Per-provider result cache so switching/probing avoids duplicate hits
    private val providerCache = ConcurrentHashMap<String, LyricsData>()

    // YouLyPlus last working server preference
    private val lastYouLyServer = AtomicReference<String?>(null)

    // Deezer anonymous JWT state
    private val deezerMutex = Mutex()
    private var deezerJwt: String? = null
    private var deezerJwtExpiresAtMs: Long = 0L

    suspend fun searchLyrics(
        rawTitle: String,
        artist: String? = null,
        durationSeconds: Int? = null,
        providerOverride: String? = null,
        forceRefresh: Boolean = false,
    ): Result<LyricsData> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanTitle = cleanVideoSongTitle(rawTitle)
            val prefs = preferencesRepository.playerPreferences.value
            val selectedProvider = LyricsProviderOption.fromId(providerOverride ?: prefs.lyricsProvider)
            val enabledMask = if (selectedProvider == LyricsProviderOption.AUTO) enabledProvidersMask(prefs) else selectedProvider.id
            val cacheKey = "${cleanTitle.lowercase()}_${(artist ?: "").lowercase()}_${selectedProvider.id}_${enabledMask}_${durationSeconds ?: 0}"

            if (!forceRefresh) {
                memoryCache[cacheKey]?.let { return@runCatching it }
            }

            val candidates = generateCandidates(cleanTitle, artist)
            Log.i(TAG, "Searching lyrics for '$rawTitle' -> '$cleanTitle' [provider=${selectedProvider.id}, candidates=${candidates.size}]")

            if (selectedProvider != LyricsProviderOption.AUTO) {
                val forced = fetchSingleProvider(selectedProvider, candidates, durationSeconds)
                    ?: throw IllegalStateException("No lyrics found on ${selectedProvider.displayName} for '$cleanTitle'")
                memoryCache[cacheKey] = forced
                providerCache["${cacheKeyPrefix(cleanTitle, artist)}_${selectedProvider.id}"] = forced
                return@runCatching forced
            }

            var bestPlain: LyricsData? = null
            for (provider in LyricsProviderOption.selectableProviders) {
                if (!isProviderEnabled(provider, prefs)) continue
                val res = fetchSingleProvider(provider, candidates, durationSeconds) ?: continue
                if (res.isSynced) {
                    Log.i(TAG, "[LYRICS] Found synced via ${provider.displayName}: ${res.trackName} - ${res.artistName} (${res.syncType})")
                    memoryCache[cacheKey] = res
                    providerCache["${cacheKeyPrefix(cleanTitle, artist)}_${provider.id}"] = res
                    return@runCatching res
                }
                if (bestPlain == null && !res.plainLyrics.isNullOrBlank()) {
                    bestPlain = res
                }
            }

            // Canonical resolution via iTunes for tricky filenames
            for (candidate in candidates.take(2)) {
                val q = if (!candidate.second.isNullOrBlank()) "${candidate.first} ${candidate.second}" else candidate.first
                val itunes = resolveCanonicalViaItunes(q) ?: continue
                val retryCandidates = listOf(itunes)
                val retryOrder = listOf(
                    LyricsProviderOption.BETTER_LYRICS,
                    LyricsProviderOption.LRCLIB,
                    LyricsProviderOption.NETEASE,
                )
                for (p in retryOrder) {
                    if (!isProviderEnabled(p, prefs)) continue
                    val res = fetchSingleProvider(p, retryCandidates, durationSeconds)
                    if (res != null && res.isSynced) {
                        memoryCache[cacheKey] = res
                        return@runCatching res
                    }
                    if (bestPlain == null && res != null && !res.plainLyrics.isNullOrBlank()) {
                        bestPlain = res
                    }
                }
            }

            if (bestPlain != null) {
                memoryCache[cacheKey] = bestPlain
                return@runCatching bestPlain
            }

            throw IllegalStateException("No lyrics found for '$cleanTitle'")
        }
    }

    /**
     * Probes every selectable lyrics provider concurrently (`Semaphore(2)`), mirroring Mochi Music's
     * `LyricsMenuViewModel.checkSources()`. Emits live status updates via [onProgress].
     */
    suspend fun probeAllProviders(
        rawTitle: String,
        artist: String? = null,
        durationSeconds: Int? = null,
        activeProviderId: String? = null,
        onProgress: (LyricsProviderProbeResult) -> Unit,
    ): List<LyricsProviderProbeResult> = withContext(Dispatchers.IO) {
        val cleanTitle = cleanVideoSongTitle(rawTitle)
        val candidates = generateCandidates(cleanTitle, artist)
        val prefix = cacheKeyPrefix(cleanTitle, artist)
        val semaphore = Semaphore(permits = 2)

        coroutineScope {
            LyricsProviderOption.selectableProviders.map { provider ->
                async {
                    val isActive = provider.id == activeProviderId
                    onProgress(
                        LyricsProviderProbeResult(
                            providerId = provider.id,
                            displayName = provider.displayName,
                            status = LyricsProbeStatus.CHECKING,
                            isActive = isActive,
                        ),
                    )
                    val result = semaphore.withPermit {
                        val cached = providerCache["${prefix}_${provider.id}"]
                        cached ?: fetchSingleProvider(provider, candidates.take(2), durationSeconds)?.also {
                            providerCache["${prefix}_${provider.id}"] = it
                        }
                    }
                    val probe = if (result != null && (result.isSynced || !result.plainLyrics.isNullOrBlank())) {
                        LyricsProviderProbeResult(
                            providerId = provider.id,
                            displayName = provider.displayName,
                            status = LyricsProbeStatus.FOUND,
                            syncType = result.syncType,
                            isActive = isActive,
                            lyrics = result,
                        )
                    } else {
                        LyricsProviderProbeResult(
                            providerId = provider.id,
                            displayName = provider.displayName,
                            status = LyricsProbeStatus.NOT_FOUND,
                            isActive = isActive,
                        )
                    }
                    onProgress(probe)
                    probe
                }
            }.awaitAll()
        }
    }

    private suspend fun fetchSingleProvider(
        provider: LyricsProviderOption,
        candidates: List<Pair<String, String?>>,
        durationSeconds: Int?,
    ): LyricsData? {
        for (candidate in candidates) {
            val title = candidate.first
            val artist = candidate.second
            val res = when (provider) {
                LyricsProviderOption.AUTO -> null
                LyricsProviderOption.BETTER_LYRICS -> fetchFromBetterLyrics(title, artist, durationSeconds)
                LyricsProviderOption.UNISON -> fetchFromUnison(title, artist, durationSeconds)
                LyricsProviderOption.YOULY_PLUS -> fetchFromYouLyPlus(title, artist, durationSeconds)
                LyricsProviderOption.LRC_RED -> fetchFromLrcRed(title, artist, durationSeconds)
                LyricsProviderOption.LRCLIB -> fetchFromLrcLib(title, artist, durationSeconds)
                LyricsProviderOption.DEEZER -> fetchFromDeezer(title, artist, durationSeconds)
                LyricsProviderOption.NETEASE -> fetchFromNetEase(title, artist, durationSeconds)
                LyricsProviderOption.QQ_MUSIC -> fetchFromQQMusic(title, artist, durationSeconds)
                LyricsProviderOption.KUGOU -> fetchFromKuGou(title, artist, durationSeconds)
                LyricsProviderOption.LYRICS_OVH -> if (!artist.isNullOrBlank()) fetchFromLyricsOvh(artist, title) else null
            }
            if (res != null && (res.isSynced || !res.plainLyrics.isNullOrBlank())) {
                return res
            }
        }
        return null
    }

    fun isProviderEnabled(provider: LyricsProviderOption, prefs: PlayerPreferences): Boolean = when (provider) {
        LyricsProviderOption.AUTO -> true
        LyricsProviderOption.BETTER_LYRICS -> prefs.enableBetterLyrics
        LyricsProviderOption.UNISON -> prefs.enableUnison
        LyricsProviderOption.YOULY_PLUS -> prefs.enableYouLyPlus
        LyricsProviderOption.LRC_RED -> prefs.enableLrcRed
        LyricsProviderOption.LRCLIB -> prefs.enableLrcLib
        LyricsProviderOption.DEEZER -> prefs.enableDeezer
        LyricsProviderOption.NETEASE -> prefs.enableNetEase
        LyricsProviderOption.QQ_MUSIC -> prefs.enableQQMusic
        LyricsProviderOption.KUGOU -> prefs.enableKugou
        LyricsProviderOption.LYRICS_OVH -> prefs.enableLyricsOvh
    }

    private fun enabledProvidersMask(prefs: PlayerPreferences): String =
        LyricsProviderOption.selectableProviders.joinToString("") { if (isProviderEnabled(it, prefs)) "1" else "0" }

    private fun cacheKeyPrefix(cleanTitle: String, artist: String?): String =
        "${cleanTitle.lowercase()}_${(artist ?: "").lowercase()}"

    private fun generateCandidates(cleanTitle: String, artist: String?): List<Pair<String, String?>> {
        val candidates = mutableListOf<Pair<String, String?>>()
        if (cleanTitle.contains(" - ")) {
            val parts = cleanTitle.split(" - ", limit = 2).map { it.trim() }.filter { it.isNotBlank() }
            if (parts.size >= 2) {
                val p1 = parts[0]
                val p2 = parts[1]
                candidates.add(Pair(p2, p1))
                candidates.add(Pair(p1, p2))
                candidates.add(Pair(p2, null))
                candidates.add(Pair(p1, null))
            }
        }
        val featMatch = Regex("(?i)\\b(feat\\.?|ft\\.?|featuring|with|x)\\b").find(cleanTitle)
        if (featMatch != null) {
            val before = cleanTitle.substring(0, featMatch.range.first).trim()
            val after = cleanTitle.substring(featMatch.range.last + 1).trim()
            if (before.isNotBlank()) {
                candidates.add(Pair(before, after.takeIf { it.isNotBlank() }))
                candidates.add(Pair(before, null))
            }
        }
        if (!artist.isNullOrBlank() && artist != "Unknown Artist") {
            candidates.add(Pair(cleanTitle, artist))
        }
        candidates.add(Pair(cleanTitle, null))
        val words = cleanTitle.split(" ").filter { it.isNotBlank() }
        if (words.size > 3) {
            candidates.add(Pair(words.take(3).joinToString(" "), null))
        }

        val seen = mutableSetOf<String>()
        val result = mutableListOf<Pair<String, String?>>()
        for ((t, a) in candidates) {
            val tClean = t.replace(Regex("[\\(\\[\\{].*?[\\)\\]\\}]"), "").trim()
            val finalT = if (tClean.isNotBlank()) tClean else t.trim()
            val key = "${finalT.lowercase()}_${(a ?: "").lowercase()}"
            if (finalT.isNotBlank() && seen.add(key)) {
                result.add(Pair(finalT, a?.trim()?.takeIf { it.isNotBlank() }))
            }
        }
        return result
    }

    // ---- Shared Mochi TrackMatch helper ----

    private data class TrackCandidate<T>(
        val titles: List<String>,
        val artists: List<String>,
        val durationSec: Int,
        val ref: T,
    )

    private fun normalizeForMatch(raw: String): String =
        raw.replace(DECORATION_REGEX, "")
            .lowercase()
            .replace(NON_ALNUM_REGEX, "")

    private fun <T> bestMatch(
        wantedTitle: String,
        wantedArtist: String?,
        wantedDurationSec: Int?,
        candidates: List<TrackCandidate<T>>,
    ): T? {
        val wt = normalizeForMatch(wantedTitle)
        if (wt.isEmpty()) return null
        val wa = wantedArtist?.let(::normalizeForMatch).orEmpty()
        val hasDur = wantedDurationSec != null && wantedDurationSec > 0

        var best: TrackCandidate<T>? = null
        var bestScore = -1
        for (c in candidates) {
            if (hasDur && c.durationSec > 0 && abs(c.durationSec - wantedDurationSec!!) > DURATION_TOLERANCE_SEC) {
                continue
            }
            var titleScore = 0
            for (t in c.titles) {
                val nt = normalizeForMatch(t)
                if (nt.isEmpty()) continue
                if (nt == wt) {
                    titleScore = maxOf(titleScore, 2)
                } else if (nt.contains(wt) || wt.contains(nt)) {
                    titleScore = maxOf(titleScore, 1)
                }
            }
            if (titleScore <= 0) continue
            val artistScore = if (wa.isNotEmpty() && c.artists.any { a ->
                    val na = normalizeForMatch(a)
                    na.isNotEmpty() && (na.contains(wa) || wa.contains(na))
                }
            ) 2 else 0
            val score = titleScore + artistScore
            if (score > bestScore) {
                bestScore = score
                best = c
            }
        }
        return best?.ref
    }

    private fun buildLyricsData(
        provider: LyricsProviderOption,
        rawContent: String,
        trackName: String,
        artistName: String,
        albumName: String? = null,
        durationSeconds: Double? = null,
        romalrc: String? = null,
        tlyric: String? = null,
        forceWordSynced: Boolean = false,
    ): LyricsData? {
        val parsed = LyricsParser.parseRich(rawContent)
        val mergedLines = LyricsParser.mergeSecondaryTracks(parsed.lines, romalrc = romalrc, tlyric = tlyric)
        val hasLines = mergedLines.isNotEmpty()
        val plain = parsed.plainText.ifBlank {
            rawContent.replace(Regex("<[^>]+>"), "")
                .replace(Regex("\\[\\d{1,3}:\\d{2}(?:[.:]\\d{1,3})?\\]"), "")
                .trim()
        }
        if (!hasLines && plain.isBlank()) return null
        val isWord = forceWordSynced || parsed.hasWordTiming
        val syncType = when {
            isWord && hasLines -> "WORD"
            hasLines -> "LINE"
            else -> "PLAIN"
        }
        return LyricsData(
            trackName = trackName,
            artistName = artistName,
            albumName = albumName,
            isSynced = hasLines,
            lines = mergedLines,
            plainLyrics = plain.takeIf { it.isNotBlank() },
            durationSeconds = durationSeconds,
            providerId = provider.id,
            providerName = provider.displayName,
            syncType = syncType,
            sourceCredit = parsed.sourceCredit,
            nativeRomanized = parsed.hasNativeRomanized || !romalrc.isNullOrBlank(),
            nativeTranslated = parsed.hasNativeTranslated || !tlyric.isNullOrBlank(),
        )
    }

    // ---- 1. BetterLyrics (Apple Music TTML) ----

    private fun fetchFromBetterLyrics(trackName: String, artistName: String?, durationSeconds: Int?): LyricsData? {
        if (trackName.isBlank() || artistName.isNullOrBlank()) return null
        val q = encode(trackName)
        val a = encode(artistName)
        val dParam = if (durationSeconds != null && durationSeconds > 0) "&d=$durationSeconds" else ""
        val urls = listOf(
            "$BETTER_LYRICS_URL/getLyrics?s=$q&a=$a$dParam",
            "$BETTER_LYRICS_URL/qq/getLyrics?s=$q&a=$a$dParam",
        )
        for (url in urls) {
            val body = httpGetString(url) ?: continue
            val ttml = if (body.trim().startsWith("<")) {
                body.trim()
            } else {
                try {
                    val obj = gson.fromJson(body, JsonObject::class.java)
                    obj?.get("ttml")?.takeIf { !it.isJsonNull }?.asString
                        ?: obj?.get("lyrics")?.takeIf { !it.isJsonNull }?.asString
                } catch (_: Exception) {
                    null
                }
            }
            if (!ttml.isNullOrBlank()) {
                buildLyricsData(LyricsProviderOption.BETTER_LYRICS, ttml, trackName, artistName)?.let { return it }
            }
        }
        return null
    }

    // ---- 2. Unison (Better Lyrics crowdsourced) ----

    private fun fetchFromUnison(trackName: String, artistName: String?, durationSeconds: Int?): LyricsData? {
        if (trackName.isBlank() || artistName.isNullOrBlank()) return null
        val durParam = if (durationSeconds != null && durationSeconds > 0) "&duration=$durationSeconds" else ""
        val leadArtist = artistName.substringBefore(",").substringBefore("&").substringBefore(" feat.").trim()
        val urls = buildList {
            add("$UNISON_URL/lyrics?song=${encode(trackName)}&artist=${encode(artistName)}$durParam")
            if (leadArtist.isNotBlank() && !leadArtist.equals(artistName, ignoreCase = true)) {
                add("$UNISON_URL/lyrics?song=${encode(trackName)}&artist=${encode(leadArtist)}$durParam")
            }
        }
        for (url in urls) {
            val body = httpGetString(url) ?: continue
            try {
                val root = gson.fromJson(body, JsonObject::class.java) ?: continue
                if (root.get("success")?.asBoolean != true) continue
                val data = root.getAsJsonObject("data") ?: continue
                val raw = data.get("lyrics")?.asString ?: continue
                val submitter = data.getAsJsonObject("submitter")?.get("displayName")?.asString?.trim()
                val tagged = if (!submitter.isNullOrBlank() && !raw.contains("[unison:")) {
                    val cleanSub = submitter.replace("|", " ").replace("]", " ").replace("\n", " ").trim()
                    "[unison:||$cleanSub]\n$raw"
                } else {
                    raw
                }
                val resolvedTitle = data.get("song")?.asString ?: trackName
                val resolvedArtist = data.get("artist")?.asString ?: artistName
                val resolvedAlbum = data.get("album")?.asString
                buildLyricsData(
                    provider = LyricsProviderOption.UNISON,
                    rawContent = tagged,
                    trackName = resolvedTitle,
                    artistName = resolvedArtist,
                    albumName = resolvedAlbum,
                )?.let { return it }
            } catch (_: Exception) {}
        }
        return null
    }

    // ---- 3. YouLyPlus (LyricsPlus v2 concurrent server race) ----

    private suspend fun fetchFromYouLyPlus(
        trackName: String,
        artistName: String?,
        durationSeconds: Int?,
    ): LyricsData? = coroutineScope {
        val last = lastYouLyServer.get()
        val ordered = if (last != null) {
            listOf(last) + YOULY_PLUS_SERVERS.filter { it != last }
        } else {
            YOULY_PLUS_SERVERS
        }
        val params = buildString {
            append("title=").append(encode(trackName))
            if (!artistName.isNullOrBlank()) append("&artist=").append(encode(artistName))
            if (durationSeconds != null && durationSeconds > 0) append("&duration=").append(durationSeconds)
        }
        val channel = Channel<Pair<String, LyricsData?>>(capacity = ordered.size)
        val jobs = ordered.map { base ->
            launch(Dispatchers.IO) {
                val res = fetchYouLyServer("$base/v2/lyrics/get?$params", trackName, artistName)
                channel.trySend(base to res)
            }
        }
        try {
            var winner: LyricsData? = null
            repeat(ordered.size) {
                val (server, res) = channel.receive()
                if (res != null) {
                    lastYouLyServer.set(server)
                    winner = res
                    jobs.forEach { it.cancel() }
                    channel.close()
                    return@coroutineScope winner
                }
            }
            channel.close()
            winner
        } catch (e: CancellationException) {
            jobs.forEach { it.cancel() }
            channel.close()
            throw e
        }
    }

    private suspend fun fetchYouLyServer(url: String, trackName: String, artistName: String?): LyricsData? {
        val body = httpGetStringCancellable(url) ?: return null
        return try {
            val obj = gson.fromJson(body, JsonObject::class.java) ?: return null
            val synced = obj.get("syncedLyrics")?.takeIf { !it.isJsonNull }?.asString
            val plain = obj.get("plainLyrics")?.takeIf { !it.isJsonNull }?.asString
            val items = obj.getAsJsonArray("lyrics")
            val converted = when {
                items != null && items.size() > 0 -> {
                    val sb = StringBuilder()
                    var hasWords = false
                    for (el in items) {
                        val item = el.asJsonObject
                        val timeMs = item.get("time")?.takeIf { !it.isJsonNull }?.asLong ?: continue
                        val text = item.get("text")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
                        val syllabus = item.getAsJsonArray("syllabus")
                        if (syllabus != null && syllabus.size() >= 2) hasWords = true
                        if (text.isNotBlank()) {
                            sb.append(formatLrcTime(timeMs)).append(text).append('\n')
                        }
                    }
                    if (sb.isNotBlank()) sb.toString() to hasWords else null
                }
                else -> null
            }
            val raw = converted?.first ?: synced ?: plain ?: return null
            val isWord = converted?.second == true
            buildLyricsData(
                provider = LyricsProviderOption.YOULY_PLUS,
                rawContent = raw,
                trackName = obj.get("trackName")?.takeIf { !it.isJsonNull }?.asString ?: trackName,
                artistName = obj.get("artistName")?.takeIf { !it.isJsonNull }?.asString ?: (artistName ?: "Unknown Artist"),
                albumName = obj.get("albumName")?.takeIf { !it.isJsonNull }?.asString,
                durationSeconds = obj.get("duration")?.takeIf { !it.isJsonNull }?.asDouble,
                forceWordSynced = isWord,
            )
        } catch (_: Exception) {
            null
        }
    }

    // ---- 4. lrc.red (ISRC TTML catalog) ----

    private fun fetchFromLrcRed(trackName: String, artistName: String?, durationSeconds: Int?): LyricsData? {
        val queries = buildList {
            if (!artistName.isNullOrBlank()) add("$trackName $artistName")
            add(trackName)
        }
        for (q in queries) {
            val body = httpGetString("$LRC_RED_URL/search.json?q=${encode(q)}") ?: continue
            try {
                val root = gson.fromJson(body, JsonObject::class.java) ?: continue
                val hits = root.getAsJsonArray("hits") ?: continue
                val cands = mutableListOf<TrackCandidate<JsonObject>>()
                for (el in hits) {
                    val h = el.asJsonObject
                    val t = h.get("title")?.takeIf { !it.isJsonNull }?.asString ?: continue
                    val a = h.get("artist")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
                    val dur = h.get("duration")?.takeIf { !it.isJsonNull }?.asDouble?.toInt() ?: 0
                    cands.add(TrackCandidate(listOf(t), listOf(a), dur, h))
                }
                val match = bestMatch(trackName, artistName, durationSeconds, cands) ?: continue
                val isrc = match.get("isrc")?.takeIf { !it.isJsonNull }?.asString ?: continue
                val ttml = httpGetString("$LRC_RED_URL/s/${encode(isrc)}.ttml") ?: continue
                buildLyricsData(
                    provider = LyricsProviderOption.LRC_RED,
                    rawContent = ttml,
                    trackName = match.get("title")?.asString ?: trackName,
                    artistName = match.get("artist")?.asString ?: (artistName ?: "Unknown Artist"),
                    durationSeconds = match.get("duration")?.takeIf { !it.isJsonNull }?.asDouble,
                )?.let { return it }
            } catch (_: Exception) {}
        }
        return null
    }

    // ---- 5. LRCLIB (with duration-aware matching) ----

    private fun fetchFromLrcLib(trackName: String, artistName: String?, durationSeconds: Int?): LyricsData? {
        if (!artistName.isNullOrBlank()) {
            val durPart = if (durationSeconds != null && durationSeconds > 0) "&duration=$durationSeconds" else ""
            val body = httpGetString(
                "$LRCLIB_URL/get?track_name=${encode(trackName)}&artist_name=${encode(artistName)}$durPart",
            )
            if (!body.isNullOrBlank()) {
                try {
                    val item = gson.fromJson(body, LrcLibResponse::class.java)
                    val raw = item?.syncedLyrics?.takeIf { it.isNotBlank() } ?: item?.plainLyrics?.takeIf { it.isNotBlank() }
                    if (raw != null) {
                        buildLyricsData(
                            provider = LyricsProviderOption.LRCLIB,
                            rawContent = raw,
                            trackName = item.trackName ?: trackName,
                            artistName = item.artistName ?: artistName,
                            albumName = item.albumName,
                            durationSeconds = item.duration,
                        )?.let { return it }
                    }
                } catch (_: Exception) {}
            }
        }

        val searchUrl = if (!artistName.isNullOrBlank()) {
            "$LRCLIB_URL/search?track_name=${encode(trackName)}&artist_name=${encode(artistName)}"
        } else {
            "$LRCLIB_URL/search?q=${encode(trackName)}"
        }
        val body = httpGetString(searchUrl) ?: return null
        return try {
            val type = object : TypeToken<List<LrcLibResponse>>() {}.type
            val list: List<LrcLibResponse> = gson.fromJson(body, type) ?: return null
            val hasDur = durationSeconds != null && durationSeconds > 0
            val syncedPool = list.filter { !it.syncedLyrics.isNullOrBlank() }
            val plainPool = list.filter { !it.plainLyrics.isNullOrBlank() }
            val best = (if (hasDur) syncedPool.firstOrNull { abs((it.duration ?: 0.0) - durationSeconds!!) <= 5.0 } else null)
                ?: syncedPool.firstOrNull()
                ?: (if (hasDur) plainPool.firstOrNull { abs((it.duration ?: 0.0) - durationSeconds!!) <= 5.0 } else null)
                ?: plainPool.firstOrNull()
                ?: return null
            val raw = best.syncedLyrics?.takeIf { it.isNotBlank() } ?: best.plainLyrics ?: return null
            buildLyricsData(
                provider = LyricsProviderOption.LRCLIB,
                rawContent = raw,
                trackName = best.trackName ?: trackName,
                artistName = best.artistName ?: (artistName ?: "Unknown Artist"),
                albumName = best.albumName,
                durationSeconds = best.duration,
            )
        } catch (e: Exception) {
            Log.w(TAG, "LRCLIB query failed for $trackName: ${e.message}")
            null
        }
    }

    // ---- 6. Deezer (anonymous JWT GraphQL, API 24 Base64 safe) ----

    private suspend fun fetchFromDeezer(trackName: String, artistName: String?, durationSeconds: Int?): LyricsData? {
        val q = if (!artistName.isNullOrBlank()) "$trackName $artistName" else trackName
        val searchBody = httpGetString("$DEEZER_API_URL/search?q=${encode(q)}&limit=10") ?: return null
        val trackId = try {
            val root = gson.fromJson(searchBody, JsonObject::class.java) ?: return null
            val data = root.getAsJsonArray("data") ?: return null
            val cands = mutableListOf<TrackCandidate<JsonObject>>()
            for (el in data) {
                val obj = el.asJsonObject
                val t = obj.get("title")?.takeIf { !it.isJsonNull }?.asString ?: continue
                val tShort = obj.get("title_short")?.takeIf { !it.isJsonNull }?.asString
                val a = obj.getAsJsonObject("artist")?.get("name")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
                val dur = obj.get("duration")?.takeIf { !it.isJsonNull }?.asInt ?: 0
                cands.add(TrackCandidate(listOfNotNull(t, tShort), listOf(a), dur, obj))
            }
            bestMatch(trackName, artistName, durationSeconds, cands)?.get("id")?.asLong
        } catch (_: Exception) {
            null
        } ?: return null

        val jwt = getDeezerJwt() ?: return null
        val gqlQuery = """{"query":"query { track(trackId: \"$trackId\") { lyrics { text synchronizedLines { milliseconds line } synchronizedWordByWordLines { start words { start end word } } } } }"}"""
        val req = Request.Builder()
            .url(DEEZER_PIPE_URL)
            .header("User-Agent", USER_AGENT)
            .header("Authorization", "Bearer $jwt")
            .post(gqlQuery.toRequestBody(JSON_MEDIA_TYPE))
            .build()
        return try {
            client.newCall(req).execute().use { resp ->
                if (resp.code == 401 || resp.code == 403) {
                    deezerMutex.withLock {
                        deezerJwt = null
                        deezerJwtExpiresAtMs = 0L
                    }
                    return null
                }
                if (!resp.isSuccessful) return null
                val body = resp.body?.string() ?: return null
                val root = gson.fromJson(body, JsonObject::class.java) ?: return null
                val lyrics = root.getAsJsonObject("data")
                    ?.getAsJsonObject("track")
                    ?.getAsJsonObject("lyrics") ?: return null
                val wordLines = lyrics.getAsJsonArray("synchronizedWordByWordLines")
                if (wordLines != null && wordLines.size() > 0) {
                    val sb = StringBuilder()
                    for (el in wordLines) {
                        val wl = el.asJsonObject
                        val startMs = wl.get("start")?.takeIf { !it.isJsonNull }?.asLong ?: continue
                        val words = wl.getAsJsonArray("words") ?: continue
                        val lineText = buildString {
                            for (wEl in words) {
                                val w = wEl.asJsonObject.get("word")?.takeIf { !it.isJsonNull }?.asString ?: continue
                                if (isNotEmpty() && !w.startsWith(",") && !w.startsWith(".") && !w.startsWith("!") && !w.startsWith("?")) {
                                    append(' ')
                                }
                                append(w)
                            }
                        }.trim()
                        if (lineText.isNotBlank()) sb.append(formatLrcTime(startMs)).append(lineText).append('\n')
                    }
                    if (sb.isNotBlank()) {
                        return buildLyricsData(
                            provider = LyricsProviderOption.DEEZER,
                            rawContent = sb.toString(),
                            trackName = trackName,
                            artistName = artistName ?: "Unknown Artist",
                            forceWordSynced = true,
                        )
                    }
                }
                val syncLines = lyrics.getAsJsonArray("synchronizedLines")
                if (syncLines != null && syncLines.size() > 0) {
                    val sb = StringBuilder()
                    for (el in syncLines) {
                        val sl = el.asJsonObject
                        val ms = sl.get("milliseconds")?.takeIf { !it.isJsonNull }?.asLong ?: continue
                        val line = sl.get("line")?.takeIf { !it.isJsonNull }?.asString.orEmpty().trim()
                        if (line.isNotBlank()) sb.append(formatLrcTime(ms)).append(line).append('\n')
                    }
                    if (sb.isNotBlank()) {
                        return buildLyricsData(
                            provider = LyricsProviderOption.DEEZER,
                            rawContent = sb.toString(),
                            trackName = trackName,
                            artistName = artistName ?: "Unknown Artist",
                        )
                    }
                }
                val text = lyrics.get("text")?.takeIf { !it.isJsonNull }?.asString
                if (!text.isNullOrBlank()) {
                    buildLyricsData(LyricsProviderOption.DEEZER, text, trackName, artistName ?: "Unknown Artist")
                } else null
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            deezerMutex.withLock {
                deezerJwt = null
                deezerJwtExpiresAtMs = 0L
            }
            null
        }
    }

    private suspend fun getDeezerJwt(): String? = deezerMutex.withLock {
        val now = System.currentTimeMillis()
        if (deezerJwt != null && now < deezerJwtExpiresAtMs - 30_000L) {
            return@withLock deezerJwt
        }
        val body = httpGetString(DEEZER_AUTH_URL) ?: return@withLock null
        try {
            val jwt = gson.fromJson(body, JsonObject::class.java)?.get("jwt")?.asString ?: return@withLock null
            val expMs = parseJwtExpiryMs(jwt) ?: (now + 5 * 60_000L)
            deezerJwt = jwt
            deezerJwtExpiresAtMs = expMs
            jwt
        } catch (_: Exception) {
            null
        }
    }

    private fun parseJwtExpiryMs(jwt: String): Long? = try {
        val parts = jwt.split(".")
        if (parts.size < 2) null else {
            val decoded = Base64.decode(parts[1], Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
            val obj = JsonParser.parseString(String(decoded, Charsets.UTF_8)).asJsonObject
            obj.get("exp")?.asLong?.times(1000L)
        }
    } catch (_: Exception) {
        null
    }

    // ---- 7. NetEase Cloud Music (YRC word-sync + LRC + native romalrc/tlyric) ----

    private fun fetchFromNetEase(trackName: String, artistName: String?, durationSeconds: Int?): LyricsData? {
        val q = if (!artistName.isNullOrBlank()) "$trackName $artistName" else trackName
        val searchUrl = "$NETEASE_SEARCH_URL?s=${encode(q)}&type=1&limit=10"
        val body = httpGetString(searchUrl, referer = "https://music.163.com/") ?: return null
        return try {
            val root = gson.fromJson(body, JsonObject::class.java) ?: return null
            val songs = root.getAsJsonObject("result")?.getAsJsonArray("songs") ?: return null
            val cands = mutableListOf<TrackCandidate<JsonObject>>()
            for (el in songs) {
                val s = el.asJsonObject
                val name = s.get("name")?.takeIf { !it.isJsonNull }?.asString ?: continue
                val artists = s.getAsJsonArray("artists")?.mapNotNull { it.asJsonObject.get("name")?.asString }.orEmpty()
                val aliases = s.getAsJsonArray("alias")?.mapNotNull { if (!it.isJsonNull) it.asString else null }.orEmpty()
                val durSec = (s.get("duration")?.takeIf { !it.isJsonNull }?.asLong ?: 0L) / 1000L
                cands.add(TrackCandidate(listOf(name) + aliases, artists, durSec.toInt(), s))
            }
            val song = bestMatch(trackName, artistName, durationSeconds, cands)
                ?: (if (songs.size() > 0) songs.get(0)?.asJsonObject else null)
                ?: return null
            val songId = song.get("id")?.asLong ?: return null
            val resolvedName = song.get("name")?.asString ?: trackName
            val resolvedArtist = song.getAsJsonArray("artists")?.firstOrNull()?.asJsonObject?.get("name")?.asString
                ?: (artistName ?: "Unknown Artist")

            val lyricBody = httpGetString(
                "$NETEASE_LYRIC_URL?id=$songId&lv=1&yv=1&tv=1&rv=1",
                referer = "https://music.163.com/",
            ) ?: return null
            val lrcJson = gson.fromJson(lyricBody, JsonObject::class.java) ?: return null
            val yrc = lrcJson.getAsJsonObject("yrc")?.get("lyric")?.takeIf { !it.isJsonNull }?.asString
            val lrc = lrcJson.getAsJsonObject("lrc")?.get("lyric")?.takeIf { !it.isJsonNull }?.asString
            val romalrc = lrcJson.getAsJsonObject("romalrc")?.get("lyric")?.takeIf { !it.isJsonNull }?.asString
            val tlyric = lrcJson.getAsJsonObject("tlyric")?.get("lyric")?.takeIf { !it.isJsonNull }?.asString

            val chosen = yrc?.takeIf { it.isNotBlank() }?.let { rawYrc ->
                buildLyricsData(LyricsProviderOption.NETEASE, rawYrc, resolvedName, resolvedArtist, romalrc = romalrc, tlyric = tlyric, forceWordSynced = true)
            } ?: lrc?.takeIf { it.isNotBlank() }?.let { rawLrc ->
                buildLyricsData(LyricsProviderOption.NETEASE, rawLrc, resolvedName, resolvedArtist, romalrc = romalrc, tlyric = tlyric)
            }
            chosen
        } catch (e: Exception) {
            Log.w(TAG, "NetEase query failed for $q: ${e.message}")
            null
        }
    }

    // ---- 8. QQ Music (Desktop LRC, API 24 Base64 safe) ----

    private fun fetchFromQQMusic(trackName: String, artistName: String?, durationSeconds: Int?): LyricsData? {
        val q = if (!artistName.isNullOrBlank()) "$trackName $artistName" else trackName
        val searchPayload = gson.toJson(
            mapOf(
                "req" to mapOf(
                    "module" to "music.search.SearchCgiService",
                    "method" to "DoSearchForQQMusicDesktop",
                    "param" to mapOf("query" to q, "num_per_page" to 10, "page_num" to 1, "search_type" to 0),
                ),
            ),
        )
        val searchBody = httpPostJson(QQ_MUSIC_URL, searchPayload) ?: return null
        return try {
            val root = gson.fromJson(searchBody, JsonObject::class.java) ?: return null
            val list = root.getAsJsonObject("req")
                ?.getAsJsonObject("data")
                ?.getAsJsonObject("body")
                ?.getAsJsonObject("song")
                ?.getAsJsonArray("list") ?: return null
            val cands = mutableListOf<TrackCandidate<JsonObject>>()
            for (el in list) {
                val s = el.asJsonObject
                val name = s.get("name")?.takeIf { !it.isJsonNull }?.asString ?: continue
                val singers = s.getAsJsonArray("singer")?.mapNotNull { it.asJsonObject.get("name")?.asString }.orEmpty()
                val dur = s.get("interval")?.takeIf { !it.isJsonNull }?.asInt ?: 0
                cands.add(TrackCandidate(listOf(name), singers, dur, s))
            }
            val song = bestMatch(trackName, artistName, durationSeconds, cands) ?: return null
            val songId = song.get("id")?.asLong ?: return null
            val songMid = song.get("mid")?.asString ?: return null
            val lyricPayload = gson.toJson(
                mapOf(
                    "req" to mapOf(
                        "module" to "music.musichallSong.PlayLyricInfo",
                        "method" to "GetPlayLyricInfo",
                        "param" to mapOf("songMID" to songMid, "songID" to songId),
                    ),
                ),
            )
            val lyricBody = httpPostJson(QQ_MUSIC_URL, lyricPayload) ?: return null
            val b64 = gson.fromJson(lyricBody, JsonObject::class.java)
                ?.getAsJsonObject("req")
                ?.getAsJsonObject("data")
                ?.get("lyric")?.takeIf { !it.isJsonNull }?.asString ?: return null
            val decoded = String(Base64.decode(b64, Base64.DEFAULT), Charsets.UTF_8)
            val resolvedArtist = song.getAsJsonArray("singer")?.firstOrNull()?.asJsonObject?.get("name")?.asString
                ?: (artistName ?: "Unknown Artist")
            buildLyricsData(
                provider = LyricsProviderOption.QQ_MUSIC,
                rawContent = decoded,
                trackName = song.get("name")?.asString ?: trackName,
                artistName = resolvedArtist,
            )
        } catch (_: Exception) {
            null
        }
    }

    // ---- 9. KuGou (hash search + duration filter + keyword fallback) ----

    private fun fetchFromKuGou(trackName: String, artistName: String?, durationSeconds: Int?): LyricsData? {
        try {
            val kwRaw = if (!artistName.isNullOrBlank()) "$trackName - $artistName" else trackName
            val kw = encode(kwRaw)
            val hashCandidates = mutableListOf<Pair<Long, String>>()

            val songBody = httpGetString("$KUGOU_SONG_SEARCH_URL?version=9108&plat=0&pagesize=8&showtype=0&keyword=$kw")
            if (!songBody.isNullOrBlank()) {
                val info = gson.fromJson(songBody, JsonObject::class.java)
                    ?.getAsJsonObject("data")?.getAsJsonArray("info")
                if (info != null) {
                    for (el in info) {
                        val s = el.asJsonObject
                        val dur = s.get("duration")?.takeIf { !it.isJsonNull }?.asInt ?: 0
                        if (durationSeconds != null && durationSeconds > 0 && dur > 0 && abs(dur - durationSeconds) > DURATION_TOLERANCE_SEC) {
                            continue
                        }
                        val hash = s.get("hash")?.takeIf { !it.isJsonNull }?.asString ?: continue
                        val hBody = httpGetString("$KUGOU_LYRIC_SEARCH_URL?ver=1&man=yes&client=pc&hash=$hash") ?: continue
                        val cands = gson.fromJson(hBody, JsonObject::class.java)?.getAsJsonArray("candidates") ?: continue
                        if (cands.size() > 0) {
                            val top = cands.get(0).asJsonObject
                            val id = top.get("id")?.asLong ?: continue
                            val key = top.get("accesskey")?.asString ?: continue
                            hashCandidates.add(id to key)
                            break
                        }
                    }
                }
            }

            if (hashCandidates.isEmpty()) {
                val durPart = if (durationSeconds != null && durationSeconds > 0) "&duration=${durationSeconds * 1000L}" else ""
                val searchBody = httpGetString("$KUGOU_LYRIC_SEARCH_URL?ver=1&man=yes&client=pc&keyword=$kw$durPart")
                if (!searchBody.isNullOrBlank()) {
                    val cands = gson.fromJson(searchBody, JsonObject::class.java)?.getAsJsonArray("candidates")
                    if (cands != null && cands.size() > 0) {
                        val top = cands.get(0).asJsonObject
                        val id = top.get("id")?.asLong
                        val key = top.get("accesskey")?.asString
                        if (id != null && !key.isNullOrBlank()) hashCandidates.add(id to key)
                    }
                }
            }

            val (id, accessKey) = hashCandidates.firstOrNull() ?: return null
            val dlBody = httpGetString(
                "$KUGOU_LYRIC_DOWNLOAD_URL?ver=1&client=pc&fmt=lrc&charset=utf8&id=$id&accesskey=$accessKey",
            ) ?: return null
            val b64 = gson.fromJson(dlBody, JsonObject::class.java)?.get("content")?.asString ?: return null
            val decoded = String(Base64.decode(b64, Base64.DEFAULT), Charsets.UTF_8)
            return buildLyricsData(
                provider = LyricsProviderOption.KUGOU,
                rawContent = decoded,
                trackName = trackName,
                artistName = artistName ?: "Unknown Artist",
            )
        } catch (_: Exception) {
            return null
        }
    }

    // ---- 10. Lyrics.ovh (plain fallback) ----

    private fun fetchFromLyricsOvh(artist: String, title: String): LyricsData? {
        val artistPath = encode(artist).replace("+", "%20")
        val titlePath = encode(title).replace("+", "%20")
        val body = httpGetString("https://api.lyrics.ovh/v1/$artistPath/$titlePath") ?: return null
        return try {
            val lyrics = gson.fromJson(body, JsonObject::class.java)?.get("lyrics")?.asString
            if (!lyrics.isNullOrBlank()) {
                LyricsData(
                    trackName = title,
                    artistName = artist,
                    isSynced = false,
                    lines = emptyList(),
                    plainLyrics = lyrics.trim(),
                    providerId = LyricsProviderOption.LYRICS_OVH.id,
                    providerName = LyricsProviderOption.LYRICS_OVH.displayName,
                    syncType = "PLAIN",
                )
            } else null
        } catch (_: Exception) {
            null
        }
    }

    private fun resolveCanonicalViaItunes(query: String): Pair<String, String>? {
        val body = httpGetString("$ITUNES_SEARCH_URL?term=${encode(query)}&media=music&limit=1") ?: return null
        return try {
            val results = gson.fromJson(body, JsonObject::class.java)?.getAsJsonArray("results") ?: return null
            if (results.size() > 0) {
                val item = results.get(0).asJsonObject
                val track = item.get("trackName")?.asString
                val artist = item.get("artistName")?.asString
                if (!track.isNullOrBlank() && !artist.isNullOrBlank()) Pair(track, artist) else null
            } else null
        } catch (_: Exception) {
            null
        }
    }

    // ---- HTTP helpers (always close Response with .use) ----

    private fun httpGetString(url: String, referer: String? = null): String? = try {
        val builder = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
        if (!referer.isNullOrBlank()) builder.header("Referer", referer)
        client.newCall(builder.build()).execute().use { resp ->
            if (resp.isSuccessful) resp.body?.string() else null
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    private suspend fun httpGetStringCancellable(url: String, referer: String? = null): String? =
        suspendCancellableCoroutine { cont ->
            val builder = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
            if (!referer.isNullOrBlank()) builder.header("Referer", referer)
            val call = client.newCall(builder.build())
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(
                object : Callback {
                    override fun onFailure(call: Call, e: IOException) {
                        if (cont.isActive) cont.resume(null)
                    }

                    override fun onResponse(call: Call, response: Response) {
                        val body = try {
                            response.use { resp ->
                                if (resp.isSuccessful) resp.body?.string() else null
                            }
                        } catch (_: Exception) {
                            null
                        }
                        if (cont.isActive) cont.resume(body)
                    }
                },
            )
        }

    private fun httpPostJson(url: String, jsonBody: String): String? = try {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .post(jsonBody.toRequestBody(JSON_MEDIA_TYPE))
            .build()
        client.newCall(req).execute().use { resp ->
            if (resp.isSuccessful) resp.body?.string() else null
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")

    private fun formatLrcTime(ms: Long): String {
        val safe = ms.coerceAtLeast(0L)
        val min = safe / 60_000L
        val sec = (safe % 60_000L) / 1_000L
        val millis = safe % 1_000L
        return String.format(java.util.Locale.US, "[%02d:%02d.%03d]", min, sec, millis)
    }

    fun clearCache() {
        memoryCache.clear()
        providerCache.clear()
    }

    val cacheCount: Int
        get() = memoryCache.size + providerCache.size
}
