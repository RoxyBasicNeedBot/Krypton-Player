package dev.roxy.kryptonplayer.core.data.tdlib

import android.content.Context
import android.net.Uri
import android.util.Base64
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.roxy.kryptonplayer.core.data.reporting.MediaDiagnosticsTracker
import dev.roxy.kryptonplayer.core.data.repository.PreferencesRepository
import dev.roxy.kryptonplayer.core.data.torrent.ParsedTorrentUri
import dev.roxy.kryptonplayer.core.data.torrent.TorrentUriParser
import dev.roxy.kryptonplayer.core.torrent.TorrentByteStream
import dev.roxy.kryptonplayer.core.torrent.TorrentStreamProvider
import fi.iki.elonen.NanoHTTPD
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.io.ByteArrayInputStream
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.net.URLEncoder
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Loopback HTTP gateway (`127.0.0.1`) so `libmpv` can stream Telegram MTProto (`tdlib://`),
 * BitTorrent (`torrent://`), `/api/stream/`, `/proxy/stream`, offline files, and protected HTTP sources with byte-range seeking.
 */
@Singleton
class TelegramStreamingProxy @Inject constructor(
    @ApplicationContext private val context: Context,
    private val tdlibManager: TdlibManager,
    private val tdlibMediaResolver: TdlibMediaResolver,
    private val preferencesRepository: PreferencesRepository,
    private val torrentStreamProvider: TorrentStreamProvider,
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
            scheme == TorrentUriParser.SCHEME ||
            raw.contains("/api/stream/") ||
            raw.contains("/proxy/stream") ||
            raw.contains("arch-core") ||
            raw.contains("arch-stream") ||
            raw.contains("workers.dev") ||
            raw.contains("streamtape") ||
            raw.contains("scdn.st")
    }

    fun registerUri(uri: Uri, headers: Map<String, String> = emptyMap()): String {
        if (!shouldProxy(uri)) {
            return uri.toString()
        }
        val port = ensureStarted()
        val activeSession = tdlibManager.getActiveSessionId()
        val uriKey = "${activeSession}|${uri}|${headers.entries.sortedBy { it.key }.joinToString()}"
        val existingToken = tokenByUriKey[uriKey]
        if (existingToken != null && entriesByToken.containsKey(existingToken)) {
            val fileName = extractSafeName(uri)
            return "http://127.0.0.1:$port/stream/$existingToken/$fileName"
        }

        val token = generateToken()
        val entry = RegisteredEntry(
            token = token,
            originalUri = uri,
            headers = headers,
            sessionId = activeSession,
        )
        entriesByToken[token] = entry
        tokenByUriKey[uriKey] = token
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
        if (TorrentUriParser.isTorrentUri(entry.originalUri)) {
            runCatching {
                TorrentUriParser.parse(entry.originalUri)?.let { parsed ->
                    torrentStreamProvider.getCachedMetadata(parsed.hash)
                }
            }
            return
        }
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
            val uriKey = "${removed.sessionId}|${removed.originalUri}|${removed.headers.entries.sortedBy { it.key }.joinToString()}"
            tokenByUriKey.remove(uriKey, token)
            removed.activeClosables.forEach { closable ->
                runCatching { closable.close() }
            }
            removed.activeClosables.clear()
            removed.cachedProbe?.tdlibFileId?.let { fileId ->
                tdlibManager.cancelStreamingDownload(fileId, 1500L)
            }
        }
    }

    private fun getOrProbe(
        entry: RegisteredEntry,
        meta: SmartTelegramStreamResolver.StreamMetadata,
    ): SmartTelegramStreamResolver.ProbedSource {
        val activeSession = tdlibManager.getActiveSessionId()
        entry.cachedProbe?.let { cached ->
            if (entry.sessionId == activeSession || cached.offlineFile != null) {
                return cached
            }
        }
        synchronized(entry.probeLock) {
            val currentSession = tdlibManager.getActiveSessionId()
            entry.cachedProbe?.let { cached ->
                if (entry.sessionId == currentSession || cached.offlineFile != null) {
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

        if (TorrentUriParser.isTorrentUri(entry.originalUri)) {
            return serveTorrent(session, method, entry)
        }

        return try {
            val meta = resolver.extractMetadata(entry.originalUri, entry.headers)
            val probed = getOrProbe(entry, meta)
            if (probed.offlineFile == null && probed.tdlibFileId == null && probed.httpFallbackUrl.isNullOrBlank()) {
                val authStateName = tdlibManager.authState.value::class.java.simpleName
                val errDetail = "No playable source for ${meta.fileName.ifBlank { entry.originalUri.toString() }} (tdlibAuth=$authStateName, size=${probed.totalSize})"
                MediaDiagnosticsTracker.recordTdlibEvent("ERROR", TAG, errDetail)
                MediaDiagnosticsTracker.recordTdlibFailure("Proxy Probe Empty ($authStateName)", errDetail)
                Log.w(TAG, errDetail)
                return emptyResponse(Response.Status.INTERNAL_ERROR, "text/plain", 0L)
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
                    val len = if (opened.contentLength > 0L) opened.contentLength else range.length
                    return newFixedLengthResponse(Response.Status.PARTIAL_CONTENT, opened.mimeType, opened.inputStream, len).apply {
                        addHeader("Accept-Ranges", "bytes")
                        addHeader("Content-Range", "bytes ${range.start}-${range.endInclusive}/$totalSize")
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
                    }
                    val response = if (opened.contentLength > 0L) {
                        newFixedLengthResponse(Response.Status.PARTIAL_CONTENT, opened.mimeType, opened.inputStream, opened.contentLength)
                    } else {
                        newChunkedResponse(Response.Status.PARTIAL_CONTENT, opened.mimeType, opened.inputStream)
                    }
                    return response.apply {
                        addHeader("Accept-Ranges", "bytes")
                        if (opened.totalSize > 0L) {
                            addHeader("Content-Range", "bytes $start-${opened.rangeEndInclusive}/${opened.totalSize}")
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
        } catch (e: Throwable) {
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
        val wrapped = object : InputStream() {
            override fun read(): Int = delegate.read()
            override fun read(b: ByteArray, off: Int, len: Int): Int = delegate.read(b, off, len)
            override fun available(): Int = delegate.available()
            override fun close() {
                entry.activeClosables.remove(delegate)
                created.forEach { entry.activeClosables.remove(it) }
                runCatching { delegate.close() }
            }
        }
        return result.copy(inputStream = wrapped)
    }

    private fun serveTorrent(
        session: IHTTPSession,
        method: Method,
        entry: RegisteredEntry,
    ): Response {
        val parsed: ParsedTorrentUri = TorrentUriParser.parse(entry.originalUri)
            ?: return emptyResponse(Response.Status.BAD_REQUEST, "text/plain", 0L)

        return try {
            val cachedMeta = torrentStreamProvider.getCachedMetadata(parsed.hash)
            val fileMeta = cachedMeta?.files?.firstOrNull { it.fileIndex == parsed.fileIndex }
            val initialSize = (fileMeta?.size?.takeIf { it > 0L } ?: parsed.fileSize).coerceAtLeast(0L)
            val resolvedName = fileMeta?.fileName?.takeIf { it.isNotBlank() } ?: parsed.fileName
            val defaultMime = guessTorrentMimeType(resolvedName)
            val rangeHeader = session.headers["range"] ?: session.headers["Range"]

            if (method == Method.HEAD) {
                if (initialSize > 0L) {
                    return emptyResponse(Response.Status.OK, defaultMime, initialSize).apply {
                        addHeader("Accept-Ranges", "bytes")
                        addHeader("Content-Length", initialSize.toString())
                        addHeader("Connection", "close")
                    }
                }
                val probedStream = runBlocking {
                    torrentStreamProvider.openRangeStream(parsed.hash, parsed.fileIndex, 0L, 1L)
                } ?: return emptyResponse(Response.Status.INTERNAL_ERROR, "text/plain", 0L)
                var probedTotal = 0L
                var probedMime = defaultMime
                probedStream.use { stream ->
                    probedTotal = stream.totalSize
                    probedMime = stream.mimeType.takeIf { it.isNotBlank() } ?: defaultMime
                }
                if (probedTotal > 0L) {
                    return emptyResponse(Response.Status.OK, probedMime, probedTotal).apply {
                        addHeader("Accept-Ranges", "bytes")
                        addHeader("Content-Length", probedTotal.toString())
                        addHeader("Connection", "close")
                    }
                }
                return newChunkedResponse(Response.Status.OK, probedMime, ByteArrayInputStream(ByteArray(0))).apply {
                    addHeader("Accept-Ranges", "bytes")
                    addHeader("Connection", "close")
                }
            }

            if (rangeHeader != null) {
                if (initialSize > 0L) {
                    val range = HttpByteRange.parse(rangeHeader, initialSize)
                        ?: return emptyResponse(Response.Status.RANGE_NOT_SATISFIABLE, "text/plain", 0L).apply {
                            addHeader("Content-Range", "bytes */$initialSize")
                            addHeader("Connection", "close")
                        }
                    return serveTorrentPartialRange(
                        entry = entry,
                        parsed = parsed,
                        start = range.start,
                        requestedLen = range.length,
                        initialSize = initialSize,
                        defaultMime = defaultMime,
                    )
                }
                val unbounded = HttpByteRange.parseUnbounded(rangeHeader)
                    ?: return emptyResponse(Response.Status.RANGE_NOT_SATISFIABLE, "text/plain", 0L)
                return serveTorrentPartialRange(
                    entry = entry,
                    parsed = parsed,
                    start = unbounded.first,
                    requestedLen = unbounded.second,
                    initialSize = initialSize,
                    defaultMime = defaultMime,
                )
            }

            val requestLen = if (initialSize > 0L) initialSize else -1L
            val byteStream = runBlocking {
                torrentStreamProvider.openRangeStream(parsed.hash, parsed.fileIndex, 0L, requestLen)
            } ?: return emptyResponse(Response.Status.INTERNAL_ERROR, "text/plain", 0L)
            val totalSize = byteStream.totalSize.takeIf { it > 0L } ?: initialSize
            val mimeType = byteStream.mimeType.takeIf { it.isNotBlank() } ?: defaultMime
            val contentLen = if (totalSize > 0L) totalSize else -1L
            val inputStream = wrapTrackedTorrentStream(entry, byteStream, contentLen)
            val response = if (contentLen > 0L) {
                newFixedLengthResponse(Response.Status.OK, mimeType, inputStream, contentLen)
            } else {
                newChunkedResponse(Response.Status.OK, mimeType, inputStream)
            }
            response.apply {
                addHeader("Accept-Ranges", "bytes")
                addHeader("Connection", "close")
            }
        } catch (e: Throwable) {
            val errMsg = e.message ?: e.javaClass.simpleName
            MediaDiagnosticsTracker.recordPackEvent("ERROR", TAG, "Torrent stream serve failed for ${entry.originalUri}: $errMsg")
            MediaDiagnosticsTracker.updatePackStatus("Torrent Stream Error", errMsg)
            Log.e(TAG, "Torrent stream serve failed for ${entry.originalUri}: $errMsg", e)
            emptyResponse(Response.Status.INTERNAL_ERROR, "text/plain", 0L)
        }
    }

    private fun serveTorrentPartialRange(
        entry: RegisteredEntry,
        parsed: ParsedTorrentUri,
        start: Long,
        requestedLen: Long?,
        initialSize: Long,
        defaultMime: String,
    ): Response {
        val byteStream = runBlocking {
            torrentStreamProvider.openRangeStream(parsed.hash, parsed.fileIndex, start, requestedLen ?: -1L)
        } ?: return emptyResponse(Response.Status.INTERNAL_ERROR, "text/plain", 0L)
        val totalSize = byteStream.totalSize.takeIf { it > 0L } ?: initialSize
        if (totalSize > 0L && start >= totalSize) {
            runCatching { byteStream.close() }
            return emptyResponse(Response.Status.RANGE_NOT_SATISFIABLE, "text/plain", 0L).apply {
                addHeader("Content-Range", "bytes */$totalSize")
                addHeader("Connection", "close")
            }
        }
        val contentLen = when {
            totalSize > 0L && requestedLen != null -> minOf(requestedLen, totalSize - start)
            totalSize > 0L -> totalSize - start
            requestedLen != null -> requestedLen
            else -> -1L
        }
        val endInclusive = if (contentLen > 0L) start + contentLen - 1L else start
        val mimeType = byteStream.mimeType.takeIf { it.isNotBlank() } ?: defaultMime
        val inputStream = wrapTrackedTorrentStream(entry, byteStream, contentLen)
        val response = if (contentLen > 0L) {
            newFixedLengthResponse(Response.Status.PARTIAL_CONTENT, mimeType, inputStream, contentLen)
        } else {
            newChunkedResponse(Response.Status.PARTIAL_CONTENT, mimeType, inputStream)
        }
        return response.apply {
            addHeader("Accept-Ranges", "bytes")
            if (totalSize > 0L) {
                addHeader("Content-Range", "bytes $start-$endInclusive/$totalSize")
            }
            addHeader("Connection", "close")
        }
    }

    private fun wrapTrackedTorrentStream(
        entry: RegisteredEntry,
        byteStream: TorrentByteStream,
        maxBytes: Long,
    ): InputStream {
        val trackedStream = object : InputStream() {
            private val closed = AtomicBoolean(false)
            private val oneByte = ByteArray(1)
            private var remaining = maxBytes

            override fun read(): Int {
                val n = read(oneByte, 0, 1)
                return if (n < 0) -1 else oneByte[0].toInt() and 0xFF
            }

            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (off < 0 || len < 0 || len > b.size - off) {
                    throw IndexOutOfBoundsException("Invalid offset/length: off=$off, len=$len, size=${b.size}")
                }
                if (len == 0) return 0
                if (closed.get() || remaining == 0L) return -1
                val toRead = if (remaining > 0L) minOf(len.toLong(), remaining).toInt() else len
                val n = byteStream.read(b, off, toRead)
                if (n > 0 && remaining > 0L) {
                    remaining -= n
                }
                return n
            }

            override fun close() {
                if (closed.compareAndSet(false, true)) {
                    entry.activeClosables.remove(this)
                    runCatching { byteStream.close() }
                }
            }
        }
        entry.activeClosables.add(trackedStream)
        if (!entriesByToken.containsKey(entry.token)) {
            runCatching { trackedStream.close() }
            throw IOException("Torrent stream entry unregistered before read")
        }
        return trackedStream
    }

    private fun guessTorrentMimeType(name: String): String {
        val lower = name.lowercase()
        return when {
            lower.endsWith(".mkv") -> "video/x-matroska"
            lower.endsWith(".webm") -> "video/webm"
            lower.endsWith(".mov") -> "video/quicktime"
            lower.endsWith(".avi") -> "video/x-msvideo"
            lower.endsWith(".ts") -> "video/mp2t"
            lower.endsWith(".m3u8") -> "application/vnd.apple.mpegurl"
            lower.endsWith(".jpg") || lower.endsWith(".jpeg") -> "image/jpeg"
            lower.endsWith(".png") -> "image/png"
            lower.endsWith(".webp") -> "image/webp"
            lower.endsWith(".gif") -> "image/gif"
            lower.endsWith(".srt") -> "application/x-subrip"
            lower.endsWith(".ass") || lower.endsWith(".ssa") -> "text/x-ssa"
            lower.endsWith(".vtt") -> "text/vtt"
            else -> "video/mp4"
        }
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
