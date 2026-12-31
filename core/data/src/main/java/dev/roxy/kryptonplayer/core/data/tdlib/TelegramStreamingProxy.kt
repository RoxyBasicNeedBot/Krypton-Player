package dev.roxy.kryptonplayer.core.data.tdlib

import android.content.Context
import android.net.Uri
import android.util.Base64
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.roxy.kryptonplayer.core.data.download.TelegramDownloadManager
import dev.roxy.kryptonplayer.core.data.reporting.MediaDiagnosticsTracker
import dev.roxy.kryptonplayer.core.data.repository.PreferencesRepository
import fi.iki.elonen.NanoHTTPD
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.ByteArrayInputStream
import java.io.Closeable
import java.io.InputStream
import java.net.URLEncoder
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Loopback HTTP gateway (`127.0.0.1`) so `libmpv` can stream Telegram MTProto (`tdlib://`),
 * `/api/stream/`, `/proxy/stream`, offline files, and protected HTTP sources with byte-range seeking.
 */
@Singleton
class TelegramStreamingProxy @Inject constructor(
    @ApplicationContext private val context: Context,
    private val tdlibManager: TdlibManager,
    private val tdlibMediaResolver: TdlibMediaResolver,
    private val preferencesRepository: PreferencesRepository,
) : NanoHTTPD("127.0.0.1", 0) {

    companion object {
        private const val TAG = "TelegramStreamingProxy"
        private const val TOKEN_BYTES = 24
        private const val PROXY_SOCKET_READ_TIMEOUT_MS = 120_000
    }

    private data class RegisteredEntry(
        val token: String,
        val originalUri: Uri,
        val headers: Map<String, String>,
        val isolated: Boolean = false,
        val probeLock: Any = Any(),
        @Volatile var sessionId: String = "none",
        @Volatile var cachedProbe: SmartTelegramStreamResolver.ProbedSource? = null,
        val activeClosables: MutableSet<Closeable> = ConcurrentHashMap.newKeySet(),
    )

    private val resolver by lazy {
        SmartTelegramStreamResolver(
            context = context,
            tdlibManager = tdlibManager,
            tdlibMediaResolver = tdlibMediaResolver,
            preferencesRepository = preferencesRepository,
        )
    }
    private val random = SecureRandom()
    private val warmupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val startLock = Any()
    private val tokenByUriKey = ConcurrentHashMap<String, String>()
    private val entriesByToken = ConcurrentHashMap<String, RegisteredEntry>()

    @Volatile
    private var started = false

    fun ensureStarted(): Int {
        if (started && isAlive) return listeningPort
        synchronized(startLock) {
            if (!started || !isAlive) {
                start(PROXY_SOCKET_READ_TIMEOUT_MS, false)
                started = true
                Log.i(TAG, "Started TelegramStreamingProxy on 127.0.0.1:$listeningPort (readTimeout=${PROXY_SOCKET_READ_TIMEOUT_MS}ms)")
            }
            return listeningPort
        }
    }

    fun shouldProxy(uri: Uri): Boolean {
        val raw = uri.toString()
        val scheme = uri.scheme?.lowercase().orEmpty()
        return scheme == "tdlib" ||
            raw.contains("/api/stream/") ||
            raw.contains("/proxy/stream") ||
            raw.contains("arch-core") ||
            raw.contains("arch-stream") ||
            raw.contains("workers.dev") ||
            raw.contains("streamtape") ||
            raw.contains("scdn.st")
    }

    fun registerUri(
        uri: Uri,
        headers: Map<String, String> = emptyMap(),
        isolated: Boolean = false,
    ): String {
        if (!shouldProxy(uri)) {
            return uri.toString()
        }
        val port = ensureStarted()
        val activeSession = tdlibManager.getActiveSessionId()
        val uriKey = "${activeSession}|${uri}|${headers.entries.sortedBy { it.key }.joinToString()}"
        if (!isolated) {
            val existingToken = tokenByUriKey[uriKey]
            if (existingToken != null && entriesByToken.containsKey(existingToken)) {
                val fileName = extractSafeName(uri)
                return "http://127.0.0.1:$port/stream/$existingToken/$fileName"
            }
        }

        val token = generateToken()
        val entry = RegisteredEntry(
            token = token,
            originalUri = uri,
            headers = headers,
            isolated = isolated,
            sessionId = activeSession,
        )
        entriesByToken[token] = entry
        if (!isolated) {
            tokenByUriKey[uriKey] = token
        }
        val fileName = extractSafeName(uri)
        return "http://127.0.0.1:$port/stream/$token/$fileName"
    }

    fun warmupUriAsync(uri: Uri, headers: Map<String, String> = emptyMap()) {
        if (!shouldProxy(uri)) return
        warmupScope.launch {
            val proxyUrl = runCatching { registerUri(uri, headers) }.getOrNull() ?: return@launch
            prepareUrl(proxyUrl)
        }
    }

    fun prepareUrlAsync(proxyUrl: String) {
        warmupScope.launch {
            prepareUrl(proxyUrl)
        }
    }

    fun prepareUrl(proxyUrl: String) {
        val uri = runCatching { Uri.parse(proxyUrl) }.getOrNull() ?: return
        val segments = uri.pathSegments
        if (segments.size < 2 || segments[0] != "stream") return
        val entry = entriesByToken[segments[1]] ?: return
        runCatching {
            val meta = resolver.extractMetadata(entry.originalUri, entry.headers)
            val probed = getOrProbe(entry, meta)
            val fileId = probed.tdlibFileId
            if (fileId != null && probed.offlineFile == null) {
                resolver.prewarmTdlibHead(fileId)
            }
        }.onFailure { t ->
            Log.w(TAG, "Proxy warmup skipped/failed for ${entry.originalUri}: ${t.message}")
        }
    }

    fun unregisterUrl(proxyUrl: String) {
        val uri = runCatching { Uri.parse(proxyUrl) }.getOrNull() ?: return
        val segments = uri.pathSegments
        if (segments.size >= 2 && segments[0] == "stream") {
            val token = segments[1]
            val removed = entriesByToken.remove(token) ?: return
            if (!removed.isolated) {
                val uriKey = "${removed.sessionId}|${removed.originalUri}|${removed.headers.entries.sortedBy { it.key }.joinToString()}"
                tokenByUriKey.remove(uriKey, token)
            }
            removed.activeClosables.forEach { closable ->
                runCatching { closable.close() }
            }
            removed.activeClosables.clear()
            removed.cachedProbe?.tdlibFileId?.let { fileId ->
                val stillReferenced = entriesByToken.values.any { it.cachedProbe?.tdlibFileId == fileId }
                if (!stillReferenced) {
                    tdlibManager.cancelStreamingDownload(fileId, 1500L)
                }
            }
        }
    }

    private fun getOrProbe(
        entry: RegisteredEntry,
        meta: SmartTelegramStreamResolver.StreamMetadata,
    ): SmartTelegramStreamResolver.ProbedSource {
        val activeSession = tdlibManager.getActiveSessionId()
        entry.cachedProbe?.let { cached ->
            val offlineValid = cached.offlineFile?.let {
                it.exists() && it.length() >= TelegramDownloadManager.MIN_VALID_VIDEO_SIZE
            } ?: false
            if (offlineValid || (cached.offlineFile == null && entry.sessionId == activeSession)) {
                return cached
            }
        }
        synchronized(entry.probeLock) {
            val currentSession = tdlibManager.getActiveSessionId()
            entry.cachedProbe?.let { cached ->
                val offlineValid = cached.offlineFile?.let {
                    it.exists() && it.length() >= TelegramDownloadManager.MIN_VALID_VIDEO_SIZE
                } ?: false
                if (offlineValid || (cached.offlineFile == null && entry.sessionId == currentSession)) {
                    return cached
                }
                entry.cachedProbe = null
            }
            entry.sessionId = currentSession
            val probed = resolver.probeSource(meta)
            val isTdlibScheme = meta.originalUri.scheme.equals("tdlib", ignoreCase = true)
            val shouldCache = probed.offlineFile != null ||
                probed.tdlibFileId != null ||
                (!isTdlibScheme && probed.totalSize > 0L)
            if (shouldCache) {
                entry.cachedProbe = probed
            }
            return probed
        }
    }

    fun shutdown() {
        synchronized(startLock) {
            if (started) {
                runCatching { stop() }
                started = false
            }
            entriesByToken.values.forEach { entry ->
                entry.activeClosables.forEach { runCatching { it.close() } }
                entry.activeClosables.clear()
            }
            entriesByToken.clear()
            tokenByUriKey.clear()
        }
    }

    override fun serve(session: IHTTPSession): Response {
        val method = session.method
        if (method != Method.GET && method != Method.HEAD) {
            return emptyResponse(Response.Status.METHOD_NOT_ALLOWED, "text/plain", 0L)
        }

        val parts = session.uri.trimStart('/').split('/')
        if (parts.size < 2 || parts[0] != "stream") {
            return emptyResponse(Response.Status.NOT_FOUND, "text/plain", 0L)
        }
        val token = parts[1]
        val entry = entriesByToken[token] ?: return emptyResponse(Response.Status.NOT_FOUND, "text/plain", 0L)

        return try {
            val meta = resolver.extractMetadata(entry.originalUri, entry.headers)
            val probed = getOrProbe(entry, meta)
            if (probed.offlineFile == null && probed.tdlibFileId == null && probed.httpFallbackUrl.isNullOrBlank()) {
                val authStateName = tdlibManager.authState.value::class.java.simpleName
                val errDetail = probed.failureReason
                    ?: "No playable source for ${meta.fileName.ifBlank { entry.originalUri.toString() }} (tdlibAuth=$authStateName, size=${probed.totalSize})"
                MediaDiagnosticsTracker.recordTdlibEvent(
                    if (probed.isExpectedAuthFailure) "WARN" else "ERROR",
                    TAG,
                    errDetail,
                )
                // Avoid duplicate Crashlytics reports when SmartTelegramStreamResolver already reported
                // the failure or when TDLib is simply unauthenticated/Idle/expired.
                if (probed.failureReason == null && !probed.isExpectedAuthFailure) {
                    MediaDiagnosticsTracker.recordTdlibFailure("Proxy Probe Empty ($authStateName)", errDetail)
                }
                Log.w(TAG, errDetail)
                val status = when {
                    probed.isExpectedAuthFailure -> Response.Status.UNAUTHORIZED
                    authStateName == "Initializing" -> Response.Status.SERVICE_UNAVAILABLE
                    else -> Response.Status.INTERNAL_ERROR
                }
                return if (method == Method.HEAD) {
                    emptyResponse(status, "text/plain", 0L)
                } else {
                    val bodyBytes = errDetail.toByteArray(Charsets.UTF_8)
                    newFixedLengthResponse(status, "text/plain; charset=utf-8", ByteArrayInputStream(bodyBytes), bodyBytes.size.toLong()).apply {
                        addHeader("Connection", "close")
                    }
                }
            }
            val totalSize = probed.totalSize
            val rangeHeader = session.headers["range"] ?: session.headers["Range"]

            if (method == Method.HEAD) {
                if (totalSize > 0L) {
                    return emptyResponse(Response.Status.OK, probed.mimeType, totalSize).apply {
                        addHeader("Accept-Ranges", "bytes")
                        addHeader("Content-Length", totalSize.toString())
                        addHeader("Connection", "close")
                    }
                }
                return newChunkedResponse(Response.Status.OK, probed.mimeType, ByteArrayInputStream(ByteArray(0))).apply {
                    addHeader("Accept-Ranges", "bytes")
                    addHeader("Connection", "close")
                }
            }

            if (rangeHeader != null) {
                if (totalSize > 0L) {
                    val range = HttpByteRange.parse(rangeHeader, totalSize)
                        ?: return emptyResponse(Response.Status.RANGE_NOT_SATISFIABLE, "text/plain", 0L).apply {
                            addHeader("Content-Range", "bytes */$totalSize")
                        }
                    val opened = openTrackedStream(entry, meta, range.start, range.endInclusive, probed)
                    val actualTotal = if (opened.totalSize > 0L) opened.totalSize else totalSize
                    if (actualTotal != totalSize) {
                        entry.cachedProbe = (entry.cachedProbe ?: probed).copy(totalSize = actualTotal)
                    }
                    if (actualTotal > 0L && range.start >= actualTotal) {
                        runCatching { opened.inputStream.close() }
                        return emptyResponse(Response.Status.RANGE_NOT_SATISFIABLE, "text/plain", 0L).apply {
                            addHeader("Content-Range", "bytes */$actualTotal")
                        }
                    }
                    val requestedLen = if (opened.contentLength > 0L) opened.contentLength else range.length
                    val actualEnd = if (actualTotal > 0L) {
                        minOf(range.start + requestedLen - 1L, actualTotal - 1L)
                    } else {
                        range.endInclusive
                    }
                    val len = (actualEnd - range.start + 1L).coerceAtLeast(0L)
                    return newFixedLengthResponse(Response.Status.PARTIAL_CONTENT, opened.mimeType, opened.inputStream, len).apply {
                        addHeader("Accept-Ranges", "bytes")
                        addHeader("Content-Range", "bytes ${range.start}-$actualEnd/$actualTotal")
                        addHeader("Connection", "close")
                    }
                } else {
                    val unbounded = HttpByteRange.parseUnbounded(rangeHeader)
                    if (unbounded == null) {
                        return emptyResponse(Response.Status.RANGE_NOT_SATISFIABLE, "text/plain", 0L)
                    }
                    val (start, requestedLen) = unbounded
                    val end = requestedLen?.let { start + it - 1L }
                    val opened = openTrackedStream(entry, meta, start, end, probed)
                    if (opened.totalSize > 0L) {
                        entry.cachedProbe = (entry.cachedProbe ?: probed).copy(totalSize = opened.totalSize)
                        if (start >= opened.totalSize) {
                            runCatching { opened.inputStream.close() }
                            return emptyResponse(Response.Status.RANGE_NOT_SATISFIABLE, "text/plain", 0L).apply {
                                addHeader("Content-Range", "bytes */${opened.totalSize}")
                            }
                        }
                    }
                    val hasKnownTotal = opened.totalSize > 0L
                    val effectiveEnd = if (hasKnownTotal) {
                        minOf(opened.rangeEndInclusive, opened.totalSize - 1L).coerceAtLeast(start)
                    } else {
                        opened.rangeEndInclusive
                    }
                    val effectiveLen = if (hasKnownTotal) {
                        (effectiveEnd - start + 1L).coerceAtLeast(0L)
                    } else {
                        opened.contentLength
                    }
                    val status = if (hasKnownTotal || start > 0L) Response.Status.PARTIAL_CONTENT else Response.Status.OK
                    val response = if (effectiveLen > 0L) {
                        newFixedLengthResponse(status, opened.mimeType, opened.inputStream, effectiveLen)
                    } else {
                        newChunkedResponse(status, opened.mimeType, opened.inputStream)
                    }
                    return response.apply {
                        addHeader("Accept-Ranges", "bytes")
                        if (hasKnownTotal) {
                            addHeader("Content-Range", "bytes $start-$effectiveEnd/${opened.totalSize}")
                        }
                        addHeader("Connection", "close")
                    }
                }
            }

            val opened = openTrackedStream(entry, meta, 0L, null, probed)
            if (opened.totalSize > 0L && totalSize <= 0L) {
                entry.cachedProbe = (entry.cachedProbe ?: probed).copy(totalSize = opened.totalSize)
            }
            val response = if (opened.contentLength > 0L) {
                newFixedLengthResponse(Response.Status.OK, opened.mimeType, opened.inputStream, opened.contentLength)
            } else {
                newChunkedResponse(Response.Status.OK, opened.mimeType, opened.inputStream)
            }
            response.apply {
                addHeader("Accept-Ranges", "bytes")
                addHeader("Connection", "close")
            }
        } catch (e: TdlibStreamClosedException) {
            Log.d(TAG, "Proxy stream closed/cancelled while prebuffering for ${entry.originalUri}: ${e.message}")
            emptyResponse(Response.Status.INTERNAL_ERROR, "text/plain", 0L).apply {
                addHeader("Connection", "close")
            }
        } catch (e: Throwable) {
            if (!entriesByToken.containsKey(token)) {
                Log.d(TAG, "Proxy stream cancelled after unregister for ${entry.originalUri}: ${e.message}")
                return emptyResponse(Response.Status.INTERNAL_ERROR, "text/plain", 0L).apply {
                    addHeader("Connection", "close")
                }
            }
            if (!tdlibManager.isReady() || e is TdlibDownloadException) {
                entry.cachedProbe = null
            }
            val errMsg = e.message ?: e.javaClass.simpleName
            MediaDiagnosticsTracker.recordTdlibEvent("ERROR", TAG, "Proxy serve failed: $errMsg")
            MediaDiagnosticsTracker.recordTdlibFailure("Proxy Error: $errMsg", errMsg)
            Log.e(TAG, "Proxy stream serve failed for ${entry.originalUri}: $errMsg", e)
            emptyResponse(Response.Status.INTERNAL_ERROR, "text/plain", 0L)
        }
    }

    private fun openTrackedStream(
        entry: RegisteredEntry,
        meta: SmartTelegramStreamResolver.StreamMetadata,
        start: Long,
        end: Long?,
        probed: SmartTelegramStreamResolver.ProbedSource,
    ): SmartTelegramStreamResolver.OpenStreamResult {
        val created = ArrayList<Closeable>(2)
        val result = try {
            resolver.openStream(meta, start, end, probed) { closable ->
                created.add(closable)
                entry.activeClosables.add(closable)
                if (!entriesByToken.containsKey(entry.token)) {
                    runCatching { closable.close() }
                }
            }
        } catch (t: Throwable) {
            created.forEach {
                entry.activeClosables.remove(it)
                runCatching { it.close() }
            }
            throw t
        }
        if (result.usedHttpFallback && probed.tdlibFileId != null) {
            entry.cachedProbe = probed.copy(tdlibFileId = null, tdlibLocalPath = null)
        }
        val delegate = result.inputStream
        entry.activeClosables.add(delegate)
        if (!entriesByToken.containsKey(entry.token)) {
            runCatching { delegate.close() }
        }
        val loggedReadError = AtomicBoolean(false)
        val streamClosed = AtomicBoolean(false)
        val expectedLen = result.contentLength
        val wrapped = object : InputStream() {
            @Volatile
            private var bytesSent = 0L

            private fun recordReadFailure(err: Throwable) {
                if (streamClosed.get() || !entriesByToken.containsKey(entry.token)) return
                if (loggedReadError.compareAndSet(false, true)) {
                    val msg = err.message ?: err.javaClass.simpleName
                    MediaDiagnosticsTracker.recordTdlibEvent(
                        "ERROR",
                        TAG,
                        "Stream read aborted at pos=${start + bytesSent} (sent=$bytesSent/$expectedLen, isolated=${entry.isolated}): $msg",
                    )
                    Log.w(TAG, "Stream read aborted for ${entry.originalUri} at pos=${start + bytesSent} (sent=$bytesSent/$expectedLen): $msg")
                }
            }

            private fun recordPrematureStop(readResult: Int) {
                if (streamClosed.get() || !entriesByToken.containsKey(entry.token)) return
                if (expectedLen > 0L && bytesSent < expectedLen && loggedReadError.compareAndSet(false, true)) {
                    MediaDiagnosticsTracker.recordTdlibEvent(
                        "ERROR",
                        TAG,
                        "Stream ended early: read=$readResult sent=$bytesSent/$expectedLen start=$start total=${result.totalSize} isolated=${entry.isolated}",
                    )
                    Log.w(TAG, "Stream ended early for ${entry.originalUri}: read=$readResult sent=$bytesSent/$expectedLen start=$start")
                }
            }

            override fun read(): Int = try {
                val n = delegate.read()
                if (n >= 0) {
                    bytesSent += 1L
                } else {
                    recordPrematureStop(n)
                }
                n
            } catch (t: Throwable) {
                recordReadFailure(t)
                throw t
            }

            override fun read(b: ByteArray, off: Int, len: Int): Int = try {
                val n = delegate.read(b, off, len)
                if (n > 0) {
                    bytesSent += n.toLong()
                } else if (len > 0) {
                    recordPrematureStop(n)
                }
                n
            } catch (t: Throwable) {
                recordReadFailure(t)
                throw t
            }

            override fun available(): Int = delegate.available()

            override fun close() {
                streamClosed.set(true)
                entry.activeClosables.remove(delegate)
                created.forEach { entry.activeClosables.remove(it) }
                runCatching { delegate.close() }
            }
        }
        return result.copy(inputStream = wrapped)
    }

    private fun emptyResponse(status: Response.IStatus, mimeType: String, contentLength: Long): Response {
        return newFixedLengthResponse(status, mimeType, ByteArrayInputStream(ByteArray(0)), contentLength.coerceAtLeast(0L))
    }

    private fun generateToken(): String {
        val bytes = ByteArray(TOKEN_BYTES)
        random.nextBytes(bytes)
        return Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }

    private fun extractSafeName(uri: Uri): String {
        val raw = runCatching {
            uri.getQueryParameter("fileName") ?: uri.getQueryParameter("name") ?: uri.lastPathSegment ?: "video.mp4"
        }.getOrDefault("video.mp4")
        val sanitized = raw.replace(Regex("[\\/:*?\"<>|\\r\\n\\t]"), "_").trim().ifBlank { "video.mp4" }
        return runCatching { URLEncoder.encode(sanitized, "UTF-8") }.getOrDefault("video.mp4")
    }
}
