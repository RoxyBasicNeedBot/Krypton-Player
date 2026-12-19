package dev.roxy.kryptonplayer.core.data.network.extractor

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

enum class NetworkDownloadDestination(val label: String) {
    IN_APP_CACHE("In-App"),
    LOCAL_STORAGE("Local Storage"),
}

enum class NetworkDownloadStatus {
    DOWNLOADING,
    COMPLETED,
    FAILED,
    CANCELLED,
}

data class NetworkDownloadItem(
    val id: String,
    val title: String,
    val fileName: String,
    val sourceUrl: String,
    val destination: NetworkDownloadDestination,
    val status: NetworkDownloadStatus,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = -1L,
    val speedBytesPerSec: Long = 0L,
    val localUriString: String? = null,
    val errorMessage: String? = null,
)

/**
 * Self-contained, zero-telemetry downloader for Network Stream URLs supporting:
 * - In-App private storage (`filesDir/network_stream_cache/`)
 * - Local Storage (`Downloads/KryptonPlayer/` via MediaStore on API 29+ or legacy external dir)
 *
 * Enforces [StreamSecurityGuard] and [StreamMediaVerifier] magic-header checks before saving
 * bytes so disguised APKs/EXEs/HTML pages are never written to storage.
 */
object NetworkStreamDownloader {

    private const val IN_APP_DIR_NAME = "network_stream_cache"
    private const val LOCAL_FOLDER_NAME = "KryptonPlayer"
    private const val DOWNLOAD_META_PREFS = "krypton_network_downloads"
    private const val KEY_IN_APP_SOURCES = "in_app_sources"
    private const val MAX_HLS_SEGMENTS = 2_500
    private const val BUFFER_BYTES = 64 * 1024

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val metaLock = Any()
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val _downloads = MutableStateFlow<List<NetworkDownloadItem>>(emptyList())
    val downloads: StateFlow<List<NetworkDownloadItem>> = _downloads.asStateFlow()

    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val inAppPageUrls = ConcurrentHashMap<String, String>()
    private var inAppLoaded = false

    fun getInAppCacheDir(context: Context): File =
        File(context.applicationContext.filesDir, IN_APP_DIR_NAME)

    fun hasInAppDownload(
        context: Context,
        url: String,
        titleHint: String? = null,
    ): Boolean = findInAppFile(context, url, titleHint) != null

    fun findInAppFile(
        context: Context,
        url: String,
        titleHint: String? = null,
    ): File? {
        val dir = getInAppCacheDir(context)
        if (!dir.isDirectory) return null
        val normalizedTarget = StreamHostDetector.normalizeUrl(url).trim().trimEnd('/')
        if (normalizedTarget.isEmpty()) return null

        val dirCanonical = runCatching { dir.canonicalPath + File.separator }.getOrNull() ?: return null
        fun verifyInAppChild(candidate: File): File? {
            if (!candidate.isFile || candidate.length() <= 0L || candidate.name.endsWith(".part")) return null
            val canon = runCatching { candidate.canonicalPath }.getOrNull() ?: return null
            return if (canon.startsWith(dirCanonical)) candidate else null
        }

        // Direct file:// URI inside network_stream_cache
        if (url.startsWith("file://", ignoreCase = true)) {
            val path = runCatching { Uri.parse(url).path }.getOrNull()
            if (!path.isNullOrBlank()) {
                verifyInAppChild(File(path))?.let { return it }
            }
        }

        // Match live in-memory completed downloads
        _downloads.value.firstOrNull { item ->
            if (item.destination != NetworkDownloadDestination.IN_APP_CACHE ||
                item.status != NetworkDownloadStatus.COMPLETED
            ) {
                return@firstOrNull false
            }
            val srcNorm = StreamHostDetector.normalizeUrl(item.sourceUrl).trim().trimEnd('/')
            val pageNorm = inAppPageUrls[item.fileName]
                ?.let { StreamHostDetector.normalizeUrl(it).trim().trimEnd('/') }
            srcNorm.equals(normalizedTarget, ignoreCase = true) ||
                pageNorm?.equals(normalizedTarget, ignoreCase = true) == true
        }?.let { match ->
            verifyInAppChild(File(dir, match.fileName))?.let { return it }
        }

        // Match persisted sidecar metadata
        val metaMap = readInAppSourceMeta(context)
        for ((fileName, pair) in metaMap) {
            val srcNorm = pair.first.takeIf { it.isNotBlank() }
                ?.let { StreamHostDetector.normalizeUrl(it).trim().trimEnd('/') }
            val pageNorm = pair.second.takeIf { it.isNotBlank() }
                ?.let { StreamHostDetector.normalizeUrl(it).trim().trimEnd('/') }
            if (srcNorm.equals(normalizedTarget, ignoreCase = true) ||
                pageNorm.equals(normalizedTarget, ignoreCase = true)
            ) {
                verifyInAppChild(File(dir, fileName))?.let { return it }
            }
        }

        // Legacy fallback: sanitized title prefix + 5-digit timestamp suffix
        val safeTitle = titleHint?.trim()?.takeIf { it.length >= 4 }?.let(::sanitizeFileName)
        if (!safeTitle.isNullOrBlank() && safeTitle.length >= 4) {
            val pattern = Regex("^${Regex.escape(safeTitle)}_\\d{5}\\.(mp4|mkv|webm|ts)$", RegexOption.IGNORE_CASE)
            dir.listFiles()
                ?.filter { pattern.matches(it.name) }
                ?.sortedByDescending { it.lastModified() }
                ?.firstNotNullOfOrNull(::verifyInAppChild)
                ?.let { return it }
        }

        return null
    }

    fun ensureSavedInAppLoaded(context: Context) {
        if (inAppLoaded) return
        inAppLoaded = true
        scope.launch {
            val appContext = context.applicationContext
            val dir = getInAppCacheDir(appContext)
            val metaMap = readInAppSourceMeta(appContext)
            metaMap.forEach { (fileName, pair) ->
                if (pair.second.isNotBlank()) inAppPageUrls[fileName] = pair.second
            }
            val saved = dir.listFiles()
                ?.filter { it.isFile && it.length() > 0L && !it.name.endsWith(".part") }
                ?.sortedByDescending { it.lastModified() }
                ?.map { file ->
                    val pair = metaMap[file.name]
                    val savedSource = pair?.second?.takeIf { it.isNotBlank() }
                        ?: pair?.first.orEmpty()
                    NetworkDownloadItem(
                        id = "saved_${file.name}",
                        title = file.nameWithoutExtension.replace('_', ' ').ifBlank { file.name },
                        fileName = file.name,
                        sourceUrl = savedSource,
                        destination = NetworkDownloadDestination.IN_APP_CACHE,
                        status = NetworkDownloadStatus.COMPLETED,
                        downloadedBytes = file.length(),
                        totalBytes = file.length(),
                        localUriString = Uri.fromFile(file).toString(),
                    )
                }
                .orEmpty()
            if (saved.isNotEmpty()) {
                _downloads.update { current ->
                    val existingIds = current.map { it.id }.toSet()
                    current + saved.filterNot { it.id in existingIds }
                }
            }
        }
    }

    fun startDownload(
        context: Context,
        source: ResolvedStreamSource,
        title: String?,
        destination: NetworkDownloadDestination,
        originalPageUrl: String? = null,
    ): String {
        val appContext = context.applicationContext
        val id = UUID.randomUUID().toString()
        val displayTitle = title?.trim()?.takeIf { it.isNotBlank() } ?: inferTitleFromUrl(source.url)
        val ext = inferExtension(source)
        val mimeType = when (ext) {
            "mkv" -> "video/x-matroska"
            "webm" -> "video/webm"
            "ts" -> "video/mp2t"
            else -> "video/mp4"
        }
        val safeBase = sanitizeFileName(displayTitle).ifBlank { "krypton_stream" }
        val fileName = "${safeBase}_${System.currentTimeMillis().toString().takeLast(5)}.$ext"

        val cleanedPageUrl = originalPageUrl?.trim()?.takeIf { it.isNotBlank() }
        if (destination == NetworkDownloadDestination.IN_APP_CACHE && cleanedPageUrl != null) {
            inAppPageUrls[fileName] = cleanedPageUrl
        }
        val initialItem = NetworkDownloadItem(
            id = id,
            title = displayTitle,
            fileName = fileName,
            sourceUrl = cleanedPageUrl ?: source.url,
            destination = destination,
            status = NetworkDownloadStatus.DOWNLOADING,
        )
        _downloads.update { listOf(initialItem) + it }

        val job = scope.launch {
            try {
                val allowPrivate = !StreamSecurityGuard.isPublicOriginUrl(source.url)
                val urlGate = StreamSecurityGuard.inspectRequestUrl(source.url, blockPrivateNetwork = !allowPrivate)
                if (urlGate.isBlocked) {
                    updateItem(id) {
                        it.copy(
                            status = NetworkDownloadStatus.FAILED,
                            errorMessage = urlGate.reason ?: "Blocked unsafe URL",
                        )
                    }
                    return@launch
                }

                val isHlsStream = source.isHls || source.url.substringBefore("?").endsWith(".m3u8", ignoreCase = true)
                val resultUri = if (isHlsStream) {
                    downloadHls(appContext, id, source, fileName, mimeType, destination, allowPrivate)
                } else {
                    downloadProgressive(appContext, id, source, fileName, mimeType, destination, allowPrivate)
                }

                if (destination == NetworkDownloadDestination.IN_APP_CACHE) {
                    saveInAppSourceMeta(
                        context = appContext,
                        fileName = fileName,
                        sourceUrl = source.url,
                        pageUrl = cleanedPageUrl.orEmpty(),
                    )
                }

                updateItem(id) {
                    it.copy(
                        status = NetworkDownloadStatus.COMPLETED,
                        speedBytesPerSec = 0L,
                        totalBytes = if (it.totalBytes > 0L) maxOf(it.totalBytes, it.downloadedBytes) else it.downloadedBytes,
                        localUriString = resultUri,
                    )
                }
            } catch (_: CancellationException) {
                updateItem(id) {
                    it.copy(
                        status = NetworkDownloadStatus.CANCELLED,
                        speedBytesPerSec = 0L,
                        errorMessage = "Cancelled",
                    )
                }
            } catch (e: Exception) {
                updateItem(id) {
                    it.copy(
                        status = NetworkDownloadStatus.FAILED,
                        speedBytesPerSec = 0L,
                        errorMessage = e.message ?: "Download failed",
                    )
                }
            } finally {
                activeJobs.remove(id)
            }
        }
        activeJobs[id] = job
        return id
    }

    fun cancel(id: String) {
        activeJobs.remove(id)?.cancel()
        updateItem(id) {
            if (it.status == NetworkDownloadStatus.DOWNLOADING) {
                it.copy(
                    status = NetworkDownloadStatus.CANCELLED,
                    speedBytesPerSec = 0L,
                    errorMessage = "Cancelled",
                )
            } else {
                it
            }
        }
    }

    fun remove(context: Context, item: NetworkDownloadItem) {
        if (item.status == NetworkDownloadStatus.DOWNLOADING) {
            cancel(item.id)
        }
        inAppPageUrls.remove(item.fileName)
        val appContext = context.applicationContext
        scope.launch {
            if (item.destination == NetworkDownloadDestination.IN_APP_CACHE) {
                removeInAppSourceMeta(appContext, item.fileName)
            }
            item.localUriString?.let { raw ->
                runCatching {
                    val uri = Uri.parse(raw)
                    when (uri.scheme) {
                        "file" -> uri.path?.let { File(it).delete() }
                        "content" -> appContext.contentResolver.delete(uri, null, null)
                    }
                }
            }
        }
        _downloads.update { list -> list.filterNot { it.id == item.id } }
    }

    private fun downloadProgressive(
        context: Context,
        id: String,
        source: ResolvedStreamSource,
        fileName: String,
        mimeType: String,
        destination: NetworkDownloadDestination,
        allowPrivate: Boolean,
    ): String {
        val reqBuilder = Request.Builder().url(source.url).get()
        source.headers.forEach { (k, v) -> reqBuilder.header(k, v) }

        val target = openOutputTarget(context, fileName, mimeType, destination)
        var committed = false
        try {
            httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Server returned HTTP ${resp.code}")
                }
                val finalUrl = resp.request.url.toString()
                val ct = resp.header("Content-Type")
                val cd = resp.header("Content-Disposition")
                if (StreamSecurityGuard.inspectRequestUrl(finalUrl, blockPrivateNetwork = !allowPrivate).isBlocked ||
                    StreamSecurityGuard.isDangerousPayloadResponse(ct, cd, finalUrl)
                ) {
                    throw SecurityException("Blocked unsafe or non-video response")
                }

                val body = resp.body ?: throw IllegalStateException("Empty response body")
                val total = body.contentLength()
                var downloaded = 0L
                var checkedMagic = false
                var lastTickMs = System.currentTimeMillis()
                var bytesSinceTick = 0L

                target.stream.use { out ->
                    body.byteStream().use { input ->
                        val buffer = ByteArray(BUFFER_BYTES)
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            if (!checkedMagic) {
                                val probe = buffer.copyOf(minOf(read, 512))
                                val verdict = StreamMediaVerifier.inspectMagicHeader(
                                    prefix = probe,
                                    contentType = ct,
                                    url = finalUrl,
                                    allowPrivateNetwork = allowPrivate,
                                )
                                if (verdict is MagicHeaderVerdict.Blocked) {
                                    throw SecurityException(verdict.reason)
                                }
                                checkedMagic = true
                            }
                            out.write(buffer, 0, read)
                            downloaded += read
                            bytesSinceTick += read

                            val now = System.currentTimeMillis()
                            if (now - lastTickMs >= 250L || (total > 0 && downloaded >= total)) {
                                val elapsedSec = ((now - lastTickMs).coerceAtLeast(1L)) / 1000.0
                                val speed = (bytesSinceTick / elapsedSec).toLong()
                                lastTickMs = now
                                bytesSinceTick = 0L
                                updateItem(id) {
                                    it.copy(
                                        downloadedBytes = downloaded,
                                        totalBytes = total,
                                        speedBytesPerSec = speed,
                                    )
                                }
                            }
                        }
                    }
                    out.flush()
                }
            }
            val finalUri = target.commit()
            committed = true
            return finalUri
        } finally {
            if (!committed) target.abort()
        }
    }

    private fun downloadHls(
        context: Context,
        id: String,
        source: ResolvedStreamSource,
        fileName: String,
        mimeType: String,
        destination: NetworkDownloadDestination,
        allowPrivate: Boolean,
    ): String {
        var playlistUrl = source.url
        var playlistText = fetchText(playlistUrl, source.headers, allowPrivate)
            ?: throw IllegalStateException("Could not load HLS playlist")

        // Pick highest-bandwidth variant if this is a master playlist
        if ("#EXT-X-STREAM-INF" in playlistText) {
            val variantUrl = pickBestHlsVariant(playlistUrl, playlistText)
                ?: throw IllegalStateException("No playable HLS variant found")
            playlistUrl = variantUrl
            playlistText = fetchText(playlistUrl, source.headers, allowPrivate)
                ?: throw IllegalStateException("Could not load HLS media playlist")
        }

        if ("#EXT-X-KEY:" in playlistText && "METHOD=NONE" !in playlistText.uppercase()) {
            throw IllegalStateException("Encrypted HLS streams cannot be saved offline")
        }

        val manifestCheck = StreamMediaVerifier.validateM3u8Manifest(playlistText, playlistUrl, allowPrivate)
        if (!manifestCheck.isSafe) {
            throw SecurityException(manifestCheck.reason ?: "Blocked unsafe HLS playlist")
        }

        val segments = playlistText.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .map { HostStreamParsers.resolveRelativeOrProtocolUrl(playlistUrl, it) }
            .take(MAX_HLS_SEGMENTS)
            .toList()

        if (segments.isEmpty()) {
            throw IllegalStateException("HLS playlist has no downloadable segments")
        }

        val target = openOutputTarget(context, fileName, mimeType, destination)
        var committed = false
        try {
            var downloaded = 0L
            var lastTickMs = System.currentTimeMillis()
            var bytesSinceTick = 0L
            val segCount = segments.size.toLong()

            target.stream.use { out ->
                val buffer = ByteArray(BUFFER_BYTES)
                for ((idx, segUrl) in segments.withIndex()) {
                    if (StreamSecurityGuard.inspectRequestUrl(segUrl, blockPrivateNetwork = !allowPrivate).isBlocked) {
                        throw SecurityException("Blocked unsafe HLS segment URL")
                    }
                    val reqBuilder = Request.Builder().url(segUrl).get()
                    source.headers.forEach { (k, v) -> reqBuilder.header(k, v) }
                    httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                        if (!resp.isSuccessful) {
                            throw IllegalStateException("Segment ${idx + 1}/$segCount failed (HTTP ${resp.code})")
                        }
                        resp.body?.byteStream()?.use { input ->
                            while (true) {
                                val read = input.read(buffer)
                                if (read <= 0) break
                                out.write(buffer, 0, read)
                                downloaded += read
                                bytesSinceTick += read
                            }
                        }
                    }
                    val now = System.currentTimeMillis()
                    if (now - lastTickMs >= 250L || idx == segments.lastIndex) {
                        val elapsedSec = ((now - lastTickMs).coerceAtLeast(1L)) / 1000.0
                        val speed = (bytesSinceTick / elapsedSec).toLong()
                        lastTickMs = now
                        bytesSinceTick = 0L
                        val estTotal = if (idx + 1 > 0) (downloaded * segCount) / (idx + 1) else -1L
                        updateItem(id) {
                            it.copy(
                                downloadedBytes = downloaded,
                                totalBytes = estTotal,
                                speedBytesPerSec = speed,
                            )
                        }
                    }
                }
                out.flush()
            }
            val finalUri = target.commit()
            committed = true
            return finalUri
        } finally {
            if (!committed) target.abort()
        }
    }

    private fun fetchText(url: String, headers: Map<String, String>, allowPrivate: Boolean): String? {
        if (StreamSecurityGuard.inspectRequestUrl(url, blockPrivateNetwork = !allowPrivate).isBlocked) return null
        val reqBuilder = Request.Builder().url(url).get()
        headers.forEach { (k, v) -> reqBuilder.header(k, v) }
        return runCatching {
            httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                resp.body?.string()
            }
        }.getOrNull()
    }

    private fun pickBestHlsVariant(masterUrl: String, text: String): String? {
        val lines = text.lines().map { it.trim() }
        var bestBandwidth = -1L
        var bestUrl: String? = null
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            if (line.startsWith("#EXT-X-STREAM-INF")) {
                val bw = Regex("""BANDWIDTH=(\d+)""").find(line)?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 0L
                val nextUri = lines.drop(i + 1).firstOrNull { it.isNotEmpty() && !it.startsWith("#") }
                if (nextUri != null && bw >= bestBandwidth) {
                    bestBandwidth = bw
                    bestUrl = HostStreamParsers.resolveRelativeOrProtocolUrl(masterUrl, nextUri)
                }
            }
            i++
        }
        return bestUrl
    }

    private class OutputTarget(
        val stream: OutputStream,
        val commit: () -> String,
        val abort: () -> Unit,
    )

    private fun openOutputTarget(
        context: Context,
        fileName: String,
        mimeType: String,
        destination: NetworkDownloadDestination,
    ): OutputTarget {
        if (destination == NetworkDownloadDestination.IN_APP_CACHE) {
            val dir = File(context.filesDir, IN_APP_DIR_NAME).apply { mkdirs() }
            val tempFile = File(dir, "$fileName.part")
            val finalFile = File(dir, fileName)
            val stream = FileOutputStream(tempFile)
            return OutputTarget(
                stream = stream,
                commit = {
                    if (!tempFile.renameTo(finalFile)) {
                        tempFile.copyTo(finalFile, overwrite = true)
                        tempFile.delete()
                    }
                    Uri.fromFile(finalFile).toString()
                },
                abort = { tempFile.delete() },
            )
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, mimeType)
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/$LOCAL_FOLDER_NAME")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Could not create file in Downloads")
            val stream = resolver.openOutputStream(uri)
                ?: run {
                    resolver.delete(uri, null, null)
                    throw IllegalStateException("Could not open Downloads output stream")
                }
            return OutputTarget(
                stream = stream,
                commit = {
                    val done = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
                    resolver.update(uri, done, null, null)
                    uri.toString()
                },
                abort = {
                    runCatching { resolver.delete(uri, null, null) }
                },
            )
        }

        @Suppress("DEPRECATION")
        val downloadsDir = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            LOCAL_FOLDER_NAME,
        ).apply { mkdirs() }
        val tempFile = File(downloadsDir, "$fileName.part")
        val finalFile = File(downloadsDir, fileName)
        val stream = FileOutputStream(tempFile)
        return OutputTarget(
            stream = stream,
            commit = {
                if (!tempFile.renameTo(finalFile)) {
                    tempFile.copyTo(finalFile, overwrite = true)
                    tempFile.delete()
                }
                Uri.fromFile(finalFile).toString()
            },
            abort = { tempFile.delete() },
        )
    }

    private fun updateItem(id: String, transform: (NetworkDownloadItem) -> NetworkDownloadItem) {
        _downloads.update { list ->
            list.map { if (it.id == id) transform(it) else it }
        }
    }

    private fun inferExtension(source: ResolvedStreamSource): String {
        if (source.isHls) return "ts"
        val path = source.url.substringBefore("?").substringBefore("#").lowercase()
        return when {
            path.endsWith(".mkv") -> "mkv"
            path.endsWith(".webm") -> "webm"
            path.endsWith(".ts") -> "ts"
            else -> "mp4"
        }
    }

    private fun inferTitleFromUrl(url: String): String {
        val last = url.substringBefore("?").substringBefore("#").trimEnd('/').substringAfterLast('/')
        return last.substringBeforeLast('.').replace('_', ' ').replace('-', ' ').trim().ifBlank { "Stream" }
    }

    private fun sanitizeFileName(raw: String): String {
        return raw.replace(Regex("""[^A-Za-z0-9._ -]+"""), "_")
            .replace(Regex("""\s+"""), "_")
            .trim('_', '.', ' ')
            .take(64)
    }

    private fun readInAppSourceMeta(context: Context): Map<String, Pair<String, String>> = synchronized(metaLock) {
        val raw = context.applicationContext
            .getSharedPreferences(DOWNLOAD_META_PREFS, Context.MODE_PRIVATE)
            .getString(KEY_IN_APP_SOURCES, null) ?: return emptyMap()
        return runCatching {
            val root = JSONObject(raw)
            buildMap {
                val keys = root.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val obj = root.optJSONObject(key)
                    if (obj != null) {
                        put(key, obj.optString("sourceUrl") to obj.optString("pageUrl"))
                    } else {
                        put(key, root.optString(key) to "")
                    }
                }
            }
        }.getOrDefault(emptyMap())
    }

    private fun saveInAppSourceMeta(
        context: Context,
        fileName: String,
        sourceUrl: String,
        pageUrl: String,
    ) = synchronized(metaLock) {
        val prefs = context.applicationContext
            .getSharedPreferences(DOWNLOAD_META_PREFS, Context.MODE_PRIVATE)
        val root = runCatching {
            val existing = prefs.getString(KEY_IN_APP_SOURCES, null)
            if (existing.isNullOrBlank()) JSONObject() else JSONObject(existing)
        }.getOrDefault(JSONObject())
        root.put(
            fileName,
            JSONObject().apply {
                put("sourceUrl", sourceUrl)
                put("pageUrl", pageUrl)
            },
        )
        prefs.edit().putString(KEY_IN_APP_SOURCES, root.toString()).apply()
    }

    private fun removeInAppSourceMeta(
        context: Context,
        fileName: String,
    ) = synchronized(metaLock) {
        val prefs = context.applicationContext
            .getSharedPreferences(DOWNLOAD_META_PREFS, Context.MODE_PRIVATE)
        val existing = prefs.getString(KEY_IN_APP_SOURCES, null) ?: return
        val root = runCatching { JSONObject(existing) }.getOrNull() ?: return
        if (root.has(fileName)) {
            root.remove(fileName)
            prefs.edit().putString(KEY_IN_APP_SOURCES, root.toString()).apply()
        }
    }
}
