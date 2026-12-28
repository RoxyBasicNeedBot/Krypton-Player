package dev.roxy.kryptonplayer.core.data.network.extractor

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.Locale
import java.util.concurrent.TimeUnit

data class MirrorProbeResult(
    val source: ResolvedStreamSource,
    val isReachable: Boolean,
    val httpCode: Int = 0,
    val latencyMs: Long = -1L,
    val contentLengthBytes: Long = -1L,
    val isSeekable: Boolean = false,
)

/**
 * CloudStream-style parallel mirror health racer.
 *
 * Probes candidate [ResolvedStreamSource] mirrors concurrently (capped at 4 requests, 4.5s timeout),
 * measures real latency, byte-range seekability (`Accept-Ranges`), and content length, then ranks
 * healthy highest-quality lowest-latency mirrors first without dropping every mirror on HEAD-blocked CDNs.
 */
object MirrorHealthRacer {

    private const val MAX_CONCURRENCY = 4
    private const val PROBE_TIMEOUT_MS = 4_500L

    private val defaultProbeClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(PROBE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .readTimeout(PROBE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .callTimeout(PROBE_TIMEOUT_MS + 1000L, TimeUnit.MILLISECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    suspend fun raceAndRank(
        sources: List<ResolvedStreamSource>,
        client: OkHttpClient? = null,
        allowPrivateNetwork: Boolean = false,
    ): List<ResolvedStreamSource> = withContext(Dispatchers.IO) {
        if (sources.size <= 1) return@withContext sources
        val raceClient = (client ?: defaultProbeClient).newBuilder()
            .connectTimeout(PROBE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .readTimeout(PROBE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .callTimeout(PROBE_TIMEOUT_MS + 1000L, TimeUnit.MILLISECONDS)
            .build()
        val semaphore = Semaphore(MAX_CONCURRENCY)

        val results = coroutineScope {
            sources.map { source ->
                async {
                    semaphore.withPermit {
                        probeInternal(source, raceClient, allowPrivateNetwork)
                    }
                }
            }.awaitAll()
        }

        val healthy = results.filter { it.isReachable }
        val pool = if (healthy.isNotEmpty()) healthy else results
        pool.sortedWith(
            compareByDescending<MirrorProbeResult> { it.isReachable }
                .thenByDescending { it.source.isMediaVerified }
                .thenByDescending { qualityRank(it.source.qualityLabel) }
                .thenBy { if (it.latencyMs >= 0L) it.latencyMs else Long.MAX_VALUE },
        ).map { result ->
            result.source.copy(
                latencyMs = result.latencyMs,
                contentLengthBytes = result.contentLengthBytes,
                isSeekable = result.isSeekable,
            )
        }
    }

    suspend fun probeSingle(
        url: String,
        headers: Map<String, String> = emptyMap(),
        allowPrivateNetwork: Boolean = true,
    ): MirrorProbeResult = withContext(Dispatchers.IO) {
        val candidate = ResolvedStreamSource(
            url = url,
            label = "Probe",
            isHls = ".m3u8" in url.lowercase(Locale.US),
            isDash = ".mpd" in url.lowercase(Locale.US),
            headers = headers,
        )
        probeInternal(candidate, defaultProbeClient, allowPrivateNetwork)
    }

    private fun probeInternal(
        source: ResolvedStreamSource,
        client: OkHttpClient,
        allowPrivateNetwork: Boolean,
    ): MirrorProbeResult {
        val urlGate = StreamSecurityGuard.inspectRequestUrl(source.url, blockPrivateNetwork = !allowPrivateNetwork)
        if (urlGate.isBlocked) {
            return MirrorProbeResult(source = source, isReachable = false)
        }
        val parsed = source.url.toHttpUrlOrNull()
            ?: return MirrorProbeResult(source = source, isReachable = false)

        val startedNs = System.nanoTime()
        val reqBuilder = Request.Builder().url(parsed).get()
        source.headers.forEach { (k, v) -> reqBuilder.header(k, v) }
        reqBuilder.header("Range", "bytes=0-0")

        return runCatching {
            client.newCall(reqBuilder.build()).execute().use { resp ->
                val elapsedMs = ((System.nanoTime() - startedNs) / 1_000_000L).coerceAtLeast(0L)
                val code = resp.code
                val acceptRanges = resp.header("Accept-Ranges")?.lowercase(Locale.US).orEmpty()
                val contentRange = resp.header("Content-Range").orEmpty()
                val contentLengthHeader = resp.header("Content-Length")?.toLongOrNull() ?: -1L
                val totalBytes = parseTotalFromContentRange(contentRange) ?: contentLengthHeader
                val seekable = code == 206 || "bytes" in acceptRanges
                val reachable = code in 200..299 || code == 206
                MirrorProbeResult(
                    source = source,
                    isReachable = reachable,
                    httpCode = code,
                    latencyMs = elapsedMs,
                    contentLengthBytes = totalBytes,
                    isSeekable = seekable,
                )
            }
        }.getOrElse {
            MirrorProbeResult(source = source, isReachable = false)
        }
    }

    private fun parseTotalFromContentRange(header: String): Long? {
        val slash = header.substringAfter('/', "").trim()
        if (slash.isEmpty() || slash == "*") return null
        return slash.toLongOrNull()?.takeIf { it > 0L }
    }

    private fun qualityRank(raw: String): Int {
        val lower = raw.lowercase(Locale.US)
        return when {
            "2160" in lower || "4k" in lower || "uhd" in lower -> 600
            "1440" in lower || "2k" in lower -> 500
            "1080" in lower || "fhd" in lower -> 400
            "720" in lower || "hd" in lower -> 300
            "480" in lower || "sd" in lower -> 200
            "360" in lower -> 100
            "auto" in lower || "direct" in lower -> 250
            else -> 150
        }
    }
}
