package dev.roxy.kryptonplayer.desktop.core

import fi.iki.elonen.NanoHTTPD
import java.io.ByteArrayInputStream
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import java.util.Base64
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response as OkHttpResponse
import org.drinkless.tdlib.TdApi

internal data class DesktopHttpByteRange(
    val start: Long,
    val endInclusive: Long,
) {
    val length: Long = endInclusive - start + 1L

    companion object {
        private val syntax = Regex("bytes=(\\d*)-(\\d*)", RegexOption.IGNORE_CASE)

        fun parse(header: String, completeLength: Long): DesktopHttpByteRange? {
            if (completeLength <= 0L) return null
            val match = syntax.matchEntire(header.trim()) ?: return null
            val startText = match.groupValues[1]
            val endText = match.groupValues[2]
            if (startText.isEmpty() && endText.isEmpty()) return null

            if (startText.isEmpty()) {
                val suffixLength = endText.toLongOrNull()?.takeIf { it > 0L } ?: return null
                val start = (completeLength - suffixLength).coerceAtLeast(0L)
                return DesktopHttpByteRange(start, completeLength - 1L)
            }

            val start = startText.toLongOrNull() ?: return null
            if (start >= completeLength) return null
            val requestedEnd = if (endText.isEmpty()) {
                completeLength - 1L
            } else {
                endText.toLongOrNull() ?: return null
            }
            if (requestedEnd < start) return null
            return DesktopHttpByteRange(start, requestedEnd.coerceAtMost(completeLength - 1L))
        }

        fun parseUnbounded(header: String): Pair<Long, Long?>? {
            val match = syntax.matchEntire(header.trim()) ?: return null
            val startText = match.groupValues[1]
            val endText = match.groupValues[2]
            if (startText.isEmpty()) return null

            val start = startText.toLongOrNull() ?: return null
            if (endText.isEmpty()) return start to null

            val end = endText.toLongOrNull() ?: return null
            if (end < start) return null
            return start to (end - start + 1L)
        }
    }
}

/**
 * Loopback HTTP proxy (`127.0.0.1:0`) bridging `libmpv-2.dll` to:
 * 1. Direct TDLib MTProto progressive byte-range streams (`tdlib://`)
 * 2. Protected Cloudflare Worker / Render `/api/stream/...` endpoints via [OkHttpClient]
 * 3. Local / offline cached media files
 */
class DesktopStreamingProxy(
    private val tdlibController: DesktopTdlibController,
    private val preferencesStore: DesktopPreferencesStore,
    private val okHttpClient: OkHttpClient,
    private val diagnostics: DesktopDiagnostics,
) : NanoHTTPD("127.0.0.1", 0) {

    private data class StreamMetadata(
        val originalUri: String,
        val scheme: String,
        val chatId: Long?,
        val messageId: Long?,
        val fileId: String,
        val fileName: String,
        val fallbackUrl: String,
        val username: String?,
        val token: String,
        val knownContentLength: Long,
        val customHeaders: Map<String, String>,
    )

    private data class ProbedSource(
        val totalSize: Long,
        val mimeType: String,
        val offlineFile: File? = null,
        val tdlibFileId: Int? = null,
        val tdlibLocalPath: String? = null,
        val httpUrl: String? = null,
    )

    private data class OpenStreamResult(
        val inputStream: InputStream,
        val totalSize: Long,
        val contentLength: Long,
        val mimeType: String,
        val rangeStart: Long,
        val rangeEndInclusive: Long,
        val usedHttpFallback: Boolean = false,
    )

    private data class RegisteredEntry(
        val token: String,
        val originalUri: String,
        val headers: Map<String, String>,
        val probeLock: Any = Any(),
        @Volatile var sessionId: String = "none",
        @Volatile var cachedProbe: ProbedSource? = null,
        val activeClosables: MutableSet<Closeable> = ConcurrentHashMap.newKeySet(),
    )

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
                diagnostics.log("PROXY", "INFO", "Started DesktopStreamingProxy on 127.0.0.1:$listeningPort")
            }
            return listeningPort
        }
    }

    fun shouldProxy(uri: String): Boolean {
        val trimmed = uri.trim()
        if (trimmed.isEmpty()) return false
        val scheme = runCatching { URI(trimmed).scheme?.lowercase(Locale.ROOT) }.getOrNull().orEmpty()
        return scheme == "tdlib" ||
            trimmed.contains("/api/stream/") ||
            trimmed.contains("/proxy/stream") ||
            trimmed.contains("workers.dev") ||
            trimmed.contains("onrender.com") ||
            DesktopNetworkConfig.isWorkerUrl(trimmed)
    }

    fun registerStream(uri: String, headers: Map<String, String> = emptyMap()): String {
        val trimmed = uri.trim()
        if (!shouldProxy(trimmed) && !trimmed.startsWith("http://") && !trimmed.startsWith("https://")) {
            return trimmed
        }
        val port = ensureStarted()
        val activeSession = tdlibController.getActiveSessionId()
        val uriKey = "$activeSession|$trimmed|${headers.entries.sortedBy { it.key }.joinToString()}"
        val existingToken = tokenByUriKey[uriKey]
        if (existingToken != null && entriesByToken.containsKey(existingToken)) {
            val fileName = extractSafeName(trimmed)
            return "http://127.0.0.1:$port/stream/$existingToken/$fileName"
        }

        val token = generateToken()
        val entry = RegisteredEntry(
            token = token,
            originalUri = trimmed,
            headers = headers,
            sessionId = activeSession,
        )
        entriesByToken[token] = entry
        tokenByUriKey[uriKey] = token
        val fileName = extractSafeName(trimmed)
        return "http://127.0.0.1:$port/stream/$token/$fileName"
    }

    fun warmupStreamAsync(uri: String, headers: Map<String, String> = emptyMap()) {
        if (!shouldProxy(uri)) return
        warmupScope.launch {
            runCatching {
                val proxyUrl = registerStream(uri, headers)
                val token = extractTokenFromProxyUrl(proxyUrl) ?: return@runCatching
                val entry = entriesByToken[token] ?: return@runCatching
                val meta = parseMetadata(entry.originalUri, entry.headers)
                val probed = getOrProbe(entry, meta)
                val tdFileId = probed.tdlibFileId
                if (tdFileId != null && probed.offlineFile == null) {
                    DesktopTdlibRandomAccessStream.prewarmHead(tdlibController, tdFileId)
                }
            }
        }
    }

    fun unregisterUrl(proxyUrl: String) {
        val token = extractTokenFromProxyUrl(proxyUrl) ?: return
        val removed = entriesByToken.remove(token) ?: return
        val uriKey = "${removed.sessionId}|${removed.originalUri}|${removed.headers.entries.sortedBy { it.key }.joinToString()}"
        tokenByUriKey.remove(uriKey, token)
        removed.activeClosables.forEach { closable -> runCatching { closable.close() } }
        removed.activeClosables.clear()
        removed.cachedProbe?.tdlibFileId?.let { fileId ->
            tdlibController.cancelStreamingDownload(fileId, 1500L)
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
        diagnostics.log("PROXY", "INFO", "DesktopStreamingProxy stopped")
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
            val meta = parseMetadata(entry.originalUri, entry.headers)
            val probed = getOrProbe(entry, meta)
            if (probed.offlineFile == null && probed.tdlibFileId == null && probed.httpUrl.isNullOrBlank()) {
                diagnostics.log("PROXY", "ERROR", "No playable source for ${meta.fileName.ifBlank { entry.originalUri }}")
                return emptyResponse(Response.Status.INTERNAL_ERROR, "text/plain", 0L)
            }

            val totalSize = probed.totalSize
            val rangeHeader = session.headers["range"] ?: session.headers["Range"]

            if (method == Method.HEAD) {
                return if (totalSize > 0L) {
                    emptyResponse(Response.Status.OK, probed.mimeType, totalSize).apply {
                        addHeader("Accept-Ranges", "bytes")
                        addHeader("Content-Length", totalSize.toString())
                        addHeader("Connection", "close")
                    }
                } else {
                    newChunkedResponse(Response.Status.OK, probed.mimeType, ByteArrayInputStream(ByteArray(0))).apply {
                        addHeader("Accept-Ranges", "bytes")
                        addHeader("Connection", "close")
                    }
                }
            }

            if (rangeHeader != null) {
                if (totalSize > 0L) {
                    val range = DesktopHttpByteRange.parse(rangeHeader, totalSize)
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
                    val unbounded = DesktopHttpByteRange.parseUnbounded(rangeHeader)
                        ?: return emptyResponse(Response.Status.RANGE_NOT_SATISFIABLE, "text/plain", 0L)
                    val (start, reqLen) = unbounded
                    val end = reqLen?.let { start + it - 1L }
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
        } catch (t: Throwable) {
            if (!tdlibController.isReady()) {
                entry.cachedProbe = null
            }
            val errMsg = t.message ?: t.javaClass.simpleName
            diagnostics.log("PROXY", "ERROR", "Proxy serve failed: $errMsg")
            emptyResponse(Response.Status.INTERNAL_ERROR, "text/plain", 0L)
        }
    }

    private fun getOrProbe(entry: RegisteredEntry, meta: StreamMetadata): ProbedSource {
        val activeSession = tdlibController.getActiveSessionId()
        entry.cachedProbe?.let { cached ->
            if (entry.sessionId == activeSession || cached.offlineFile != null) {
                return cached
            }
        }
        synchronized(entry.probeLock) {
            val currentSession = tdlibController.getActiveSessionId()
            entry.cachedProbe?.let { cached ->
                if (entry.sessionId == currentSession || cached.offlineFile != null) {
                    return cached
                }
                entry.cachedProbe = null
            }
            entry.sessionId = currentSession
            val probed = probeSource(meta)
            val shouldCache = probed.offlineFile != null ||
                probed.tdlibFileId != null ||
                probed.totalSize > 0L
            if (shouldCache) {
                entry.cachedProbe = probed
            }
            return probed
        }
    }

    private fun probeSource(meta: StreamMetadata): ProbedSource {
        val mime = guessMimeType(meta.fileName.ifBlank { meta.originalUri })

        // 1. Local / offline file check
        findOfflineFile(meta)?.let { local ->
            return ProbedSource(
                totalSize = local.length(),
                mimeType = mime,
                offlineFile = local,
            )
        }

        // 2. Direct TDLib MTProto resolution (when native DLL is available and configured)
        val isTdlibUri = meta.scheme == "tdlib" || meta.originalUri.contains("/api/stream/")
        val prefs = preferencesStore.playerPreferences.value
        val hasBotCreds = prefs.telegramBotToken.isNotBlank() &&
            prefs.telegramApiId != 0 &&
            prefs.telegramApiHash.isNotBlank()

        if (isTdlibUri && tdlibController.ensureNativeLoaded() && !tdlibController.hasPermanentAuthFailure()) {
            if (hasBotCreds && !tdlibController.isInitializedFor(prefs.telegramBotToken, prefs.telegramApiId, prefs.telegramApiHash)) {
                tdlibController.initialize(prefs.telegramBotToken, prefs.telegramApiId, prefs.telegramApiHash)
            } else if (!tdlibController.isReady()) {
                tdlibController.initializeFromCachedSession()
            }

            if ((meta.chatId != null && meta.messageId != null) || meta.fileId.isNotEmpty()) {
                val tdFile = runCatching {
                    runBlocking {
                        if (meta.fileId.isNotEmpty()) {
                            tdlibController.resolveRemoteFile(meta.fileId)
                                ?: if (meta.chatId != null && meta.messageId != null) {
                                    tdlibController.resolveFileFromMessage(meta.chatId, meta.messageId, meta.username, meta.knownContentLength)
                                } else {
                                    null
                                }
                        } else if (meta.chatId != null && meta.messageId != null) {
                            tdlibController.resolveFileFromMessage(meta.chatId, meta.messageId, meta.username, meta.knownContentLength)
                        } else {
                            null
                        }
                    }
                }.getOrNull()

                if (tdFile != null) {
                    val effectiveSize = when {
                        tdFile.size > 65_536L -> tdFile.size
                        meta.knownContentLength > 65_536L -> meta.knownContentLength
                        tdFile.size > 0L -> tdFile.size
                        meta.knownContentLength > 0L -> meta.knownContentLength
                        else -> 0L
                    }
                    val localPath = tdFile.local.path.orEmpty()
                    val localFile = if (localPath.isNotEmpty()) File(localPath) else null
                    if (tdFile.local.isDownloadingCompleted && localFile != null && localFile.isFile && localFile.length() >= effectiveSize && localFile.length() >= MIN_VALID_VIDEO_SIZE) {
                        return ProbedSource(
                            totalSize = localFile.length(),
                            mimeType = mime,
                            offlineFile = localFile,
                        )
                    }
                    return ProbedSource(
                        totalSize = effectiveSize,
                        mimeType = mime,
                        tdlibFileId = tdFile.id,
                        tdlibLocalPath = localPath,
                    )
                }
            }
        }

        // 3. Protected HTTP / Worker fallback or direct HTTP URL
        val targetHttpUrl = when {
            meta.scheme == "http" || meta.scheme == "https" -> meta.originalUri
            meta.fallbackUrl.startsWith("http://") || meta.fallbackUrl.startsWith("https://") -> meta.fallbackUrl
            meta.fileId.isNotBlank() -> DesktopNetworkConfig.streamUrl(meta.fileId, meta.token)
            else -> ""
        }
        if (targetHttpUrl.isNotBlank()) {
            val headSize = if (meta.knownContentLength > 0L) {
                meta.knownContentLength
            } else {
                probeHttpContentLength(targetHttpUrl, meta.customHeaders)
            }
            return ProbedSource(
                totalSize = headSize,
                mimeType = mime,
                httpUrl = targetHttpUrl,
            )
        }

        return ProbedSource(
            totalSize = meta.knownContentLength,
            mimeType = mime,
        )
    }

    private fun openTrackedStream(
        entry: RegisteredEntry,
        meta: StreamMetadata,
        start: Long,
        end: Long?,
        probed: ProbedSource,
    ): OpenStreamResult {
        val created = ArrayList<Closeable>(2)
        val result = try {
            openStream(meta, start, end, probed) { closable ->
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

    private fun openStream(
        meta: StreamMetadata,
        rangeStart: Long,
        rangeEndInclusive: Long?,
        probed: ProbedSource,
        onStreamCreated: ((Closeable) -> Unit)? = null,
    ): OpenStreamResult {
        val start = rangeStart.coerceAtLeast(0L)

        // 1. Offline / local file
        val offline = probed.offlineFile
        if (offline != null && offline.exists() && start < offline.length()) {
            val fileLen = offline.length()
            val end = (rangeEndInclusive ?: (fileLen - 1L)).coerceAtMost(fileLen - 1L)
            val contentLen = (end - start + 1L).coerceAtLeast(0L)
            val raf = RandomAccessFile(offline, "r")
            raf.seek(start)
            val bounded = object : InputStream() {
                private var remaining = contentLen
                override fun read(): Int {
                    if (remaining <= 0L) return -1
                    val b = raf.read()
                    if (b >= 0) remaining--
                    return b
                }

                override fun read(b: ByteArray, off: Int, len: Int): Int {
                    if (remaining <= 0L) return -1
                    val toRead = minOf(len.toLong(), remaining).toInt()
                    val n = raf.read(b, off, toRead)
                    if (n > 0) remaining -= n
                    return n
                }

                override fun close() {
                    runCatching { raf.close() }
                }
            }
            return OpenStreamResult(
                inputStream = bounded,
                totalSize = fileLen,
                contentLength = contentLen,
                mimeType = probed.mimeType,
                rangeStart = start,
                rangeEndInclusive = end,
            )
        }

        // 2. TDLib progressive MTProto stream
        if (probed.tdlibFileId != null && probed.tdlibLocalPath != null) {
            try {
                val lengthToRead = if (rangeEndInclusive != null) {
                    (rangeEndInclusive - start + 1L).coerceAtLeast(0L)
                } else {
                    DesktopTdlibRandomAccessStream.LENGTH_UNSET
                }
                tdlibController.updateStreamingStats(
                    fileName = meta.fileName.ifBlank { "Telegram Video" },
                    totalBytes = probed.totalSize,
                    downloadedBytes = 0L,
                    status = "MTProto Direct Stream",
                )
                val tdStream = DesktopTdlibRandomAccessStream(
                    tdlibController = tdlibController,
                    tdlibFileId = probed.tdlibFileId,
                    totalFileSize = probed.totalSize,
                    localFilePath = probed.tdlibLocalPath,
                    diagnostics = diagnostics,
                )
                onStreamCreated?.invoke(tdStream)
                val openedLen = tdStream.open(offset = start, length = lengthToRead)
                val knownTotal = tdStream.getTotalFileSize().takeIf { it > 0L } ?: probed.totalSize
                val effectiveLen = when {
                    openedLen > 0L -> openedLen
                    knownTotal > start -> knownTotal - start
                    else -> -1L
                }
                val end = when {
                    rangeEndInclusive != null && knownTotal > 0L -> rangeEndInclusive.coerceAtMost(knownTotal - 1L)
                    rangeEndInclusive != null -> rangeEndInclusive
                    knownTotal > 0L -> knownTotal - 1L
                    else -> start
                }
                return OpenStreamResult(
                    inputStream = tdStream.asInputStream(),
                    totalSize = knownTotal,
                    contentLength = effectiveLen,
                    mimeType = probed.mimeType,
                    rangeStart = start,
                    rangeEndInclusive = end,
                )
            } catch (t: Throwable) {
                tdlibController.invalidateFileCache(probed.tdlibFileId, meta.fileId)
                val fallback = probed.httpUrl ?: meta.fallbackUrl.takeIf { it.startsWith("http") }
                if (fallback.isNullOrBlank()) {
                    throw if (t is IOException) t else IOException(t)
                }
                diagnostics.log("PROXY", "WARN", "TDLib stream failed; falling back to HTTP stream: ${t.message}")
            }
        }

        // 3. Protected HTTP / Worker stream
        val targetUrl = probed.httpUrl
            ?: meta.fallbackUrl.takeIf { it.startsWith("http") }
            ?: throw IOException("No HTTP fallback URL available for ${meta.originalUri}")

        val response = executeHttpGet(targetUrl, meta.customHeaders, start, rangeEndInclusive)
        if (!response.isSuccessful && response.code != 206) {
            val code = response.code
            response.close()
            throw IOException("HTTP stream error $code for $targetUrl")
        }
        val body = response.body ?: run {
            response.close()
            throw IOException("Empty HTTP response body for $targetUrl")
        }

        val contentRangeTotal = response.header("Content-Range")
            ?.substringAfter('/')
            ?.toLongOrNull()
        val bodyLen = body.contentLength()
        val totalSize = contentRangeTotal
            ?: if (response.code == 206 && bodyLen > 0L) start + bodyLen else if (bodyLen > 0L) bodyLen else meta.knownContentLength
        val effectiveLen = if (bodyLen > 0L) bodyLen else if (totalSize > start) totalSize - start else -1L
        val end = when {
            rangeEndInclusive != null && totalSize > 0L -> rangeEndInclusive.coerceAtMost(totalSize - 1L)
            totalSize > 0L -> totalSize - 1L
            bodyLen > 0L -> start + bodyLen - 1L
            else -> start
        }

        val rawStream = body.byteStream()
        val guardedStream = object : InputStream() {
            override fun read(): Int = rawStream.read()
            override fun read(b: ByteArray, off: Int, len: Int): Int = rawStream.read(b, off, len)
            override fun available(): Int = rawStream.available()
            override fun close() {
                runCatching { rawStream.close() }
                runCatching { response.close() }
            }
        }

        return OpenStreamResult(
            inputStream = guardedStream,
            totalSize = totalSize,
            contentLength = effectiveLen,
            mimeType = response.header("Content-Type") ?: probed.mimeType,
            rangeStart = start,
            rangeEndInclusive = end,
            usedHttpFallback = true,
        )
    }

    private fun executeHttpGet(
        url: String,
        headers: Map<String, String>,
        rangeStart: Long,
        rangeEndInclusive: Long?,
    ): OkHttpResponse {
        val builder = Request.Builder().url(url).get()
        headers.forEach { (k, v) -> builder.header(k, v) }
        if (rangeStart > 0L || rangeEndInclusive != null) {
            val rangeValue = if (rangeEndInclusive != null) "bytes=$rangeStart-$rangeEndInclusive" else "bytes=$rangeStart-"
            builder.header("Range", rangeValue)
        }
        return okHttpClient.newCall(builder.build()).execute()
    }

    private fun probeHttpContentLength(url: String, headers: Map<String, String>): Long {
        return runCatching {
            val req = Request.Builder().url(url).head().apply {
                headers.forEach { (k, v) -> header(k, v) }
            }.build()
            okHttpClient.newCall(req).execute().use { resp ->
                resp.header("Content-Length")?.toLongOrNull() ?: -1L
            }
        }.getOrDefault(-1L)
    }

    private fun findOfflineFile(meta: StreamMetadata): File? {
        if (meta.scheme == "file") {
            val local = runCatching { File(URI(meta.originalUri)) }.getOrNull()
            if (local != null && local.isFile && local.length() > 0L) return local
        }
        val candidates = linkedSetOf<String>()
        if (meta.fileName.isNotBlank()) {
            val sanitized = meta.fileName.replace(Regex("[\\\\/:*?\"<>|\\r\\n\\t]"), "_").trim()
            candidates += sanitized
            candidates += meta.fileName
        }
        if (meta.fileId.isNotBlank()) {
            candidates += "${meta.fileId}.mp4"
            candidates += meta.fileId
        }
        val dir = DesktopPaths.offlineMediaDir
        if (!dir.isDirectory) return null
        for (name in candidates) {
            val f = File(dir, name)
            if (f.isFile && !f.name.endsWith(".part") && !f.name.endsWith(".tmp") && f.length() >= MIN_VALID_VIDEO_SIZE) {
                return f
            }
        }
        return null
    }

    private fun parseMetadata(uriString: String, customHeaders: Map<String, String>): StreamMetadata {
        val parsed = runCatching { URI(uriString) }.getOrNull()
        val params = parseQueryParams(parsed?.rawQuery)
        val rawPathName = parsed?.path?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: ""
        val rawFileName = params["fileName"] ?: params["name"] ?: rawPathName
        val fileName = runCatching {
            if (rawFileName.contains("%")) URLDecoder.decode(rawFileName, StandardCharsets.UTF_8.name()) else rawFileName
        }.getOrDefault(rawFileName)

        val chatId = params["chatId"]?.toLongOrNull()
        val messageId = params["messageId"]?.toLongOrNull()
        val fileId = params["fileId"] ?: extractFileIdFromPath(parsed?.path)
        val fallbackUrl = params["fallback"].orEmpty()
        val username = params["username"] ?: chatId?.let { tdlibController.getRegisteredChannelUsername(it) }
        val token = params["token"]?.takeIf { it.isNotBlank() }
            ?: preferencesStore.playerPreferences.value.telegramToken
        val size = params["size"]?.toLongOrNull()?.takeIf { it > 0L } ?: -1L

        return StreamMetadata(
            originalUri = uriString,
            scheme = parsed?.scheme?.lowercase(Locale.ROOT).orEmpty(),
            chatId = chatId,
            messageId = messageId,
            fileId = fileId,
            fileName = fileName,
            fallbackUrl = fallbackUrl,
            username = username,
            token = token,
            knownContentLength = size,
            customHeaders = customHeaders,
        )
    }

    private fun extractFileIdFromPath(path: String?): String {
        if (path.isNullOrBlank()) return ""
        val marker = "/api/stream/"
        val idx = path.indexOf(marker)
        if (idx < 0) return ""
        return path.substring(idx + marker.length).substringBefore('/')
    }

    private fun parseQueryParams(rawQuery: String?): Map<String, String> {
        if (rawQuery.isNullOrBlank()) return emptyMap()
        val map = LinkedHashMap<String, String>()
        for (pair in rawQuery.split('&')) {
            if (pair.isBlank()) continue
            val eqIdx = pair.indexOf('=')
            val key = if (eqIdx > 0) pair.substring(0, eqIdx) else pair
            val value = if (eqIdx >= 0 && eqIdx + 1 < pair.length) pair.substring(eqIdx + 1) else ""
            val decodedKey = runCatching { URLDecoder.decode(key, StandardCharsets.UTF_8.name()) }.getOrDefault(key)
            val decodedVal = runCatching { URLDecoder.decode(value, StandardCharsets.UTF_8.name()) }.getOrDefault(value)
            map[decodedKey] = decodedVal
        }
        return map
    }

    private fun extractTokenFromProxyUrl(proxyUrl: String): String? {
        val path = runCatching { URI(proxyUrl).path }.getOrNull() ?: return null
        val segments = path.trimStart('/').split('/')
        return if (segments.size >= 2 && segments[0] == "stream") segments[1] else null
    }

    private fun extractSafeName(uriString: String): String {
        val parsed = runCatching { URI(uriString) }.getOrNull()
        val params = parseQueryParams(parsed?.rawQuery)
        val raw = params["fileName"]
            ?: params["name"]
            ?: parsed?.path?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
            ?: "video.mp4"
        val sanitized = raw.replace(Regex("[\\\\/:*?\"<>|\\r\\n\\t]"), "_").trim().ifBlank { "video.mp4" }
        return runCatching { URLEncoder.encode(sanitized, StandardCharsets.UTF_8.name()) }.getOrDefault("video.mp4")
    }

    private fun guessMimeType(nameOrUrl: String): String {
        val clean = nameOrUrl.substringBefore('?').substringBefore('#').lowercase(Locale.ROOT)
        return when (clean.substringAfterLast('.', "")) {
            "mkv" -> "video/x-matroska"
            "webm" -> "video/webm"
            "avi" -> "video/x-msvideo"
            "mov" -> "video/quicktime"
            "ts", "m2ts" -> "video/mp2t"
            "mp3" -> "audio/mpeg"
            "flac" -> "audio/flac"
            "m4a" -> "audio/mp4"
            else -> "video/mp4"
        }
    }

    private fun emptyResponse(status: Response.IStatus, mimeType: String, contentLength: Long): Response =
        newFixedLengthResponse(status, mimeType, ByteArrayInputStream(ByteArray(0)), contentLength.coerceAtLeast(0L))

    private fun generateToken(): String {
        val bytes = ByteArray(TOKEN_BYTES)
        random.nextBytes(bytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    private companion object {
        const val TOKEN_BYTES = 24
        const val PROXY_SOCKET_READ_TIMEOUT_MS = 120_000
        const val MIN_VALID_VIDEO_SIZE = 1024L
    }
}

private class DesktopTdlibRandomAccessStream(
    private val tdlibController: DesktopTdlibController,
    private val tdlibFileId: Int,
    private val totalFileSize: Long,
    private val localFilePath: String,
    private val diagnostics: DesktopDiagnostics,
) : Closeable {

    companion object {
        const val LENGTH_UNSET = -1L
        const val END_OF_INPUT = -1
        private const val READ_WAIT_TIMEOUT_MS = 75_000L
        private const val PREBUFFER_TIMEOUT_MS = 60_000L
        private const val POLL_INTERVAL_MS = 15L
        private const val TDLIB_OFFSET_ALIGNMENT_BYTES = 4096L
        private const val BOUNDED_PROBE_MIN_WINDOW = 512L * 1024L
        private const val CONTINUOUS_THRESHOLD_BYTES = 8L * 1024L * 1024L

        private val streamSeqGenerator = AtomicLong(0L)

        private fun alignOffsetDown(offset: Long): Long =
            if (offset <= 0L) 0L else (offset / TDLIB_OFFSET_ALIGNMENT_BYTES) * TDLIB_OFFSET_ALIGNMENT_BYTES

        fun prewarmHead(tdlibController: DesktopTdlibController, tdlibFileId: Int) {
            if (!tdlibController.isReady() || tdlibController.isExplicitFullDownload(tdlibFileId)) return
            val cached = tdlibController.getCachedFile(tdlibFileId)
            if (cached != null && (cached.local.isDownloadingCompleted || cached.local.downloadedPrefixSize >= 256L * 1024L)) {
                return
            }
            tdlibController.optimizeNetworkForDownload()
            tdlibController.downloadRange(fileId = tdlibFileId, offset = 0L, limit = 0L, priority = 32)
        }
    }

    private val streamSeq = streamSeqGenerator.incrementAndGet()
    private val closed = AtomicBoolean(false)
    private val leaseAcquired = AtomicBoolean(false)
    private val lock = Object()
    private val rafLock = Any()

    private var randomAccessFile: RandomAccessFile? = null
    private var currentPosition = 0L
    private var bytesRemaining = LENGTH_UNSET

    @Volatile
    private var activeFilePath = localFilePath

    @Volatile
    private var targetFile = if (localFilePath.isNotEmpty()) File(localFilePath) else File("")

    @Volatile
    private var effectiveTotalSize = totalFileSize.coerceAtLeast(0L)

    @Volatile
    private var downloadOffset = 0L

    @Volatile
    private var downloadedPrefixSize = 0L

    @Volatile
    private var isCompleted = false

    @Volatile
    private var lastErrorCode = 0

    @Volatile
    private var lastErrorMessage: String? = null

    private val fileListener: (TdApi.File) -> Unit = { file ->
        if (file.id == tdlibFileId && !closed.get()) {
            applyFileState(file)
            tdlibController.updateStreamingProgress(
                downloadedBytes = file.local.downloadedSize,
                totalBytes = if (file.size > 0L) file.size else effectiveTotalSize,
            )
        }
    }

    private val errorListener: (Int, String) -> Unit = { code, message ->
        if (!closed.get()) {
            lastErrorCode = code
            lastErrorMessage = message
            synchronized(lock) { lock.notifyAll() }
        }
    }

    private fun applyFileState(file: TdApi.File) {
        val path = file.local.path
        if (path.isNotEmpty() && path != activeFilePath) {
            activeFilePath = path
            targetFile = File(path)
            synchronized(rafLock) {
                runCatching { randomAccessFile?.close() }
                randomAccessFile = null
            }
        }
        if (file.size > 0L && effectiveTotalSize <= 0L) {
            effectiveTotalSize = file.size
        }
        downloadOffset = file.local.downloadOffset
        downloadedPrefixSize = file.local.downloadedPrefixSize
        isCompleted = file.local.isDownloadingCompleted &&
            activeFilePath.isNotEmpty() &&
            targetFile.let { it.exists() && it.length() > 0L }
        synchronized(lock) { lock.notifyAll() }
    }

    private fun getAvailableBytesAt(pos: Long): Long {
        val diskLen = if (targetFile.exists()) targetFile.length() else 0L
        if (isCompleted) {
            val total = if (effectiveTotalSize > 0L) effectiveTotalSize else diskLen
            return (total - pos).coerceAtLeast(0L)
        }
        val chunkEnd = downloadOffset + downloadedPrefixSize
        if (downloadedPrefixSize > 0L && pos in downloadOffset until chunkEnd) {
            val safeEnd = if (diskLen > 0L) minOf(chunkEnd, diskLen) else chunkEnd
            if (pos < safeEnd) return safeEnd - pos
        }
        return 0L
    }

    private fun requestWindow(offset: Long, requestedLen: Long) {
        val tdOffset = alignOffsetDown(offset)
        val rawLimit = if (requestedLen == LENGTH_UNSET || requestedLen > CONTINUOUS_THRESHOLD_BYTES) {
            0L
        } else {
            maxOf(requestedLen, BOUNDED_PROBE_MIN_WINDOW)
        }
        val tdLimit = if (rawLimit == 0L) 0L else rawLimit + (offset - tdOffset)
        tdlibController.downloadRange(
            fileId = tdlibFileId,
            offset = tdOffset,
            limit = tdLimit,
            priority = 32,
        )
    }

    fun open(offset: Long = 0L, length: Long = LENGTH_UNSET): Long {
        if (closed.get()) throw IOException("Stream already closed")
        currentPosition = offset.coerceAtLeast(0L)
        bytesRemaining = when {
            length >= 0L -> length
            effectiveTotalSize > 0L -> (effectiveTotalSize - currentPosition).coerceAtLeast(0L)
            else -> LENGTH_UNSET
        }

        if (leaseAcquired.compareAndSet(false, true)) {
            tdlibController.acquireStreamingLease(tdlibFileId)
        }
        tdlibController.registerFileErrorListener(tdlibFileId, errorListener)
        tdlibController.registerFileListener(tdlibFileId, fileListener)
        tdlibController.getCachedFile(tdlibFileId)?.let(::applyFileState)

        if (bytesRemaining == 0L) return 0L

        if (getAvailableBytesAt(currentPosition) < 512L && !isCompleted) {
            requestWindow(currentPosition, bytesRemaining)
        }

        val minRequired = if (currentPosition == 0L) 64L else 1L
        val deadline = System.currentTimeMillis() + PREBUFFER_TIMEOUT_MS
        synchronized(lock) {
            while (!closed.get() && !isCompleted && getAvailableBytesAt(currentPosition) < minRequired && System.currentTimeMillis() < deadline) {
                if (!tdlibController.isReady()) {
                    throw IOException("TDLib session not ready while prebuffering")
                }
                val err = lastErrorMessage
                if (!err.isNullOrBlank()) {
                    throw IOException("TDLib download error ($lastErrorCode): $err")
                }
                tdlibController.getFileDownloadedPrefixSize(tdlibFileId, currentPosition) { prefix ->
                    if (prefix > 0L) {
                        downloadOffset = currentPosition
                        downloadedPrefixSize = prefix
                        synchronized(lock) { lock.notifyAll() }
                    }
                }
                try {
                    lock.wait(POLL_INTERVAL_MS * 3)
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                    break
                }
            }
        }

        if (closed.get()) throw IOException("TDLib stream closed while opening")
        if (getAvailableBytesAt(currentPosition) < minRequired && !isCompleted) {
            throw IOException("TDLib prebuffering timed out at pos=$currentPosition (seq=$streamSeq)")
        }

        if (length < 0L && effectiveTotalSize > 0L) {
            bytesRemaining = (effectiveTotalSize - currentPosition).coerceAtLeast(0L)
        }

        synchronized(rafLock) {
            if (activeFilePath.isNotEmpty() && targetFile.exists()) {
                randomAccessFile = RandomAccessFile(activeFilePath, "r")
            }
        }
        return bytesRemaining
    }

    fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (closed.get()) throw IOException("Stream closed")
        if (bytesRemaining == 0L) return END_OF_INPUT

        val safeLength = if (bytesRemaining != LENGTH_UNSET) {
            minOf(length.toLong(), bytesRemaining).toInt()
        } else {
            length
        }
        if (safeLength <= 0) return END_OF_INPUT

        val deadline = System.currentTimeMillis() + READ_WAIT_TIMEOUT_MS
        var requested = false
        synchronized(lock) {
            while (!isCompleted && getAvailableBytesAt(currentPosition) < 1L) {
                if (closed.get()) throw IOException("Stream closed")
                if (!tdlibController.isReady()) throw IOException("TDLib disconnected")
                val err = lastErrorMessage
                if (!err.isNullOrBlank()) throw IOException("TDLib download error ($lastErrorCode): $err")
                if (effectiveTotalSize > 0L && currentPosition >= effectiveTotalSize) return END_OF_INPUT
                if (System.currentTimeMillis() >= deadline) {
                    throw IOException("TDLib read timeout at pos=$currentPosition")
                }
                if (!requested) {
                    requestWindow(currentPosition, bytesRemaining)
                    requested = true
                }
                tdlibController.getFileDownloadedPrefixSize(tdlibFileId, currentPosition) { prefix ->
                    if (prefix > 0L) {
                        downloadOffset = currentPosition
                        downloadedPrefixSize = prefix
                        synchronized(lock) { lock.notifyAll() }
                    }
                }
                try {
                    lock.wait(POLL_INTERVAL_MS * 3)
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                    throw IOException("TDLib read interrupted")
                }
            }
        }

        val avail = getAvailableBytesAt(currentPosition)
        if (avail <= 0L) {
            return if (isCompleted || (effectiveTotalSize > 0L && currentPosition >= effectiveTotalSize)) {
                END_OF_INPUT
            } else {
                0
            }
        }

        val toRead = minOf(safeLength.toLong(), avail).toInt()
        val readCount = synchronized(rafLock) {
            if (randomAccessFile == null && activeFilePath.isNotEmpty() && targetFile.exists()) {
                randomAccessFile = RandomAccessFile(activeFilePath, "r")
            }
            val raf = randomAccessFile ?: throw IOException("TDLib cache file unavailable: $activeFilePath")
            raf.seek(currentPosition)
            raf.read(buffer, offset, toRead)
        }
        if (readCount > 0) {
            currentPosition += readCount
            if (bytesRemaining != LENGTH_UNSET) {
                bytesRemaining = (bytesRemaining - readCount).coerceAtLeast(0L)
            }
        }
        return readCount
    }

    fun getTotalFileSize(): Long = if (effectiveTotalSize > 0L) effectiveTotalSize else totalFileSize

    fun asInputStream(): InputStream = object : InputStream() {
        private val oneByte = ByteArray(1)
        override fun read(): Int {
            val n = this@DesktopTdlibRandomAccessStream.read(oneByte, 0, 1)
            return if (n <= 0) -1 else oneByte[0].toInt() and 0xFF
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int =
            this@DesktopTdlibRandomAccessStream.read(b, off, len)

        override fun close() {
            this@DesktopTdlibRandomAccessStream.close()
        }
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        tdlibController.unregisterFileListener(tdlibFileId, fileListener)
        tdlibController.unregisterFileErrorListener(tdlibFileId, errorListener)
        if (leaseAcquired.compareAndSet(true, false)) {
            tdlibController.releaseStreamingLease(tdlibFileId, 6_000L)
        }
        synchronized(rafLock) {
            runCatching { randomAccessFile?.close() }
            randomAccessFile = null
        }
        synchronized(lock) { lock.notifyAll() }
        diagnostics.log("TDLIB", "INFO", "Closed MTProto stream seq=$streamSeq fileId=$tdlibFileId")
    }
}
