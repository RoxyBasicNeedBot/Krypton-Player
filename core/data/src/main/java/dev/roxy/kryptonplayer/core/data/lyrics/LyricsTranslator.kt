// Keyless Google Translate & romanization helper adapted from Mochy Music's GoogleTranslateEngine.kt:
// https://github.com/realidkroo/Mochy-Music
package dev.roxy.kryptonplayer.core.data.lyrics

import com.google.gson.JsonParser
import java.net.URLEncoder
import java.util.Collections
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

@Singleton
class LyricsTranslator @Inject constructor() {

    companion object {
        private const val GTX_URL = "https://translate.googleapis.com/translate_a/single"
        private const val LINE_MARKER = "\n@@@\n"
        private val MARKER_SPLIT_REGEX = Regex("\\s*@@@\\s*")
        private const val BATCH_CHAR_BUDGET = 1_500
        private const val MAX_CACHE_ENTRIES = 60
        private const val MAX_CONCURRENT_SINGLE_REQUESTS = 4
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()

    private val cacheLock = Any()
    private val cache: MutableMap<String, List<String?>> = Collections.synchronizedMap(
        object : LinkedHashMap<String, List<String?>>(32, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<String?>>?): Boolean =
                size > MAX_CACHE_ENTRIES
        },
    )

    /**
     * Translates lyric lines using Google's keyless `translate_a/single?client=gtx` endpoint
     * with Mochi Music's `\n@@@\n` batching and line-by-line fallback if markers are altered.
     */
    suspend fun translateLines(
        lines: List<LyricsLine>,
        targetLang: String,
    ): List<String?> = withContext(Dispatchers.IO) {
        if (lines.isEmpty() || targetLang.isBlank()) return@withContext emptyList()
        val cacheKey = buildCacheKey(lines, "tr", targetLang)
        synchronized(cacheLock) { cache[cacheKey] }?.let { return@withContext it }

        val out = arrayOfNulls<String>(lines.size)
        val pendingIndices = mutableListOf<Int>()
        for (i in lines.indices) {
            val native = lines[i].translatedText
            if (!native.isNullOrBlank()) {
                out[i] = native
            } else if (lines[i].text.isNotBlank()) {
                pendingIndices.add(i)
            }
        }

        if (pendingIndices.isNotEmpty()) {
            val batches = mutableListOf<List<Int>>()
            var currentBatch = mutableListOf<Int>()
            var currentChars = 0
            for (idx in pendingIndices) {
                val len = lines[idx].text.length + LINE_MARKER.length
                if (currentBatch.isNotEmpty() && currentChars + len > BATCH_CHAR_BUDGET) {
                    batches.add(currentBatch)
                    currentBatch = mutableListOf()
                    currentChars = 0
                }
                currentBatch.add(idx)
                currentChars += len
            }
            if (currentBatch.isNotEmpty()) batches.add(currentBatch)

            var anySucceeded = false
            for (batch in batches) {
                val texts = batch.map { lines[it].text }
                val batchResult = translateBatch(texts, targetLang)
                if (batchResult != null && batchResult.size == texts.size) {
                    for (j in batch.indices) {
                        val original = texts[j].trim()
                        val translated = batchResult[j].trim()
                        if (translated.isNotBlank() && !translated.equals(original, ignoreCase = true)) {
                            out[batch[j]] = translated
                            anySucceeded = true
                        }
                    }
                } else {
                    val semaphore = Semaphore(MAX_CONCURRENT_SINGLE_REQUESTS)
                    val singles = coroutineScope {
                        batch.map { idx ->
                            async {
                                semaphore.withPermit {
                                    idx to translateSingle(lines[idx].text, targetLang)
                                }
                            }
                        }.awaitAll()
                    }
                    for ((idx, tr) in singles) {
                        val original = lines[idx].text.trim()
                        if (!tr.isNullOrBlank() && !tr.trim().equals(original, ignoreCase = true)) {
                            out[idx] = tr.trim()
                            anySucceeded = true
                        }
                    }
                }
            }
            val resultList = out.toList()
            if (anySucceeded || lines.any { !it.translatedText.isNullOrBlank() }) {
                synchronized(cacheLock) { cache[cacheKey] = resultList }
            }
            return@withContext resultList
        }

        val resultList = out.toList()
        synchronized(cacheLock) { cache[cacheKey] = resultList }
        resultList
    }

    /**
     * Romanizes lyric lines:
     * - Pure-Kotlin offline transliteration for Cyrillic, Korean Hangul, Japanese Kana,
     *   Hindi Devanagari, Punjabi Gurmukhi, Greek, and Arabic/Persian (API 24 safe, 0ms latency).
     * - Keyless Google `dt=rm` transliteration for CJK Han/Kanji lines (with Kana fallback).
     */
    suspend fun romanizeLines(lines: List<LyricsLine>): List<String?> = withContext(Dispatchers.IO) {
        if (lines.isEmpty()) return@withContext emptyList()
        val cacheKey = buildCacheKey(lines, "rm", "latn")
        synchronized(cacheLock) { cache[cacheKey] }?.let { return@withContext it }

        val out = arrayOfNulls<String>(lines.size)
        val hanIndices = mutableListOf<Int>()
        for (i in lines.indices) {
            val line = lines[i]
            val native = line.romanizedText
            if (!native.isNullOrBlank()) {
                out[i] = native
            } else if (LyricsRomanizer.hasHanCharacters(line.text)) {
                hanIndices.add(i)
            } else {
                out[i] = LyricsRomanizer.romanizeOffline(line.text)
            }
        }

        var hanFullyResolved = hanIndices.isEmpty()
        if (hanIndices.isNotEmpty()) {
            val semaphore = Semaphore(MAX_CONCURRENT_SINGLE_REQUESTS)
            val fetched = coroutineScope {
                hanIndices.map { idx ->
                    async {
                        semaphore.withPermit {
                            idx to fetchRomanizationGtx(lines[idx].text)
                        }
                    }
                }.awaitAll()
            }
            var resolvedCount = 0
            for ((idx, rm) in fetched) {
                val original = lines[idx].text.trim()
                val chosen = rm?.trim()?.takeIf { it.isNotBlank() && !it.equals(original, ignoreCase = true) }
                    ?: LyricsRomanizer.romanizeKanaFallback(original)
                if (chosen != null) {
                    out[idx] = chosen
                    resolvedCount++
                }
            }
            hanFullyResolved = resolvedCount == hanIndices.size
        }

        val resultList = out.toList()
        if (hanFullyResolved) {
            synchronized(cacheLock) { cache[cacheKey] = resultList }
        }
        resultList
    }

    private fun translateBatch(texts: List<String>, targetLang: String): List<String>? {
        val joined = texts.joinToString(LINE_MARKER)
        val full = requestGtxText(joined, targetLang, includeRomanization = false)?.first ?: return null
        val parts = full.split(MARKER_SPLIT_REGEX)
        return parts.takeIf { it.size == texts.size }
    }

    private fun translateSingle(text: String, targetLang: String): String? =
        requestGtxText(text, targetLang, includeRomanization = false)?.first

    private fun fetchRomanizationGtx(text: String): String? =
        requestGtxText(text, "en", includeRomanization = true)?.second

    /**
     * Returns Pair(translatedText, sourceRomanization).
     */
    private fun requestGtxText(
        text: String,
        targetLang: String,
        includeRomanization: Boolean,
    ): Pair<String?, String?>? {
        if (text.isBlank()) return null
        return try {
            val encoded = URLEncoder.encode(text, "UTF-8")
            val dtParam = if (includeRomanization) "dt=rm&dt=t" else "dt=t"
            val url = "$GTX_URL?client=gtx&sl=auto&tl=${URLEncoder.encode(targetLang, "UTF-8")}&$dtParam&q=$encoded"
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "Mozilla/5.0")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val body = resp.body?.string() ?: return null
                val root = JsonParser.parseString(body).asJsonArray
                if (root.size() == 0 || !root[0].isJsonArray) return null
                val sentences = root[0].asJsonArray
                val translated = StringBuilder()
                var srcTranslit: String? = null
                for (el in sentences) {
                    if (!el.isJsonArray) continue
                    val arr = el.asJsonArray
                    if (arr.size() > 0 && !arr[0].isJsonNull) {
                        translated.append(arr[0].asString)
                    }
                    if (includeRomanization) {
                        // In `client=gtx&dt=rm&dt=t`, the transliteration entry has [null, null, targetRm, srcRm]
                        val candidateSrc = if (arr.size() > 3 && !arr[3].isJsonNull) arr[3].asString else null
                        if (!candidateSrc.isNullOrBlank()) {
                            srcTranslit = if (srcTranslit.isNullOrBlank()) candidateSrc else "$srcTranslit $candidateSrc"
                        }
                    }
                }
                Pair(
                    translated.toString().takeIf { it.isNotBlank() },
                    srcTranslit?.takeIf { it.isNotBlank() },
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    private fun buildCacheKey(lines: List<LyricsLine>, mode: String, lang: String): String {
        val signature = lines.joinToString("\n") { it.text }.hashCode()
        return "${signature}_${lines.size}_${mode}_${lang.lowercase()}"
    }

    fun clearCache() {
        synchronized(cacheLock) { cache.clear() }
    }
}
