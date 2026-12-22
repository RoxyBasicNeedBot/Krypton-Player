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
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

enum class NetworkDownloadDestination(val label: String) {
    IN_APP_CACHE("In-App"),
    LOCAL_STORAGE("Local Storage"),
}

enum class NetworkDownloadStatus {
    DOWNLOADING,
    PAUSED,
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
    val isHls: Boolean = false,
    val hlsSegmentIndex: Int = 0,
    val hlsTotalSegments: Int = 0,
    val pageUrl: String = "",
    val directUrl: String = "",
    val headers: Map<String, String> = emptyMap(),
)

/**
 * Self-contained, resumable downloader for Network Stream URLs supporting:
 * - In-App private storage (`filesDir/network_stream_cache/`)
 * - Local Storage (`Downloads/KryptonPlayer/` via MediaStore on API 29+ or legacy external dir)
 * - Background execution via [NetworkStreamDownloadService] (WakeLock + WifiLock + live notification)
 * - True Pause & Resume (HTTP `Range` for progressive MP4/MKV/WebM and segment index for HLS)
 * - Automatic fresh URL re-resolution on HTTP 401/403 (expired signed CDN tokens)
 * - Deduplication of failed/cancelled rows & persistence across process restarts
 *
 * Enforces [StreamSecurityGuard] and [StreamMediaVerifier] magic-header checks before saving
 * bytes so disguised APKs/EXEs/HTML pages are never written to storage.
 */
object NetworkStreamDownloader {

    const val ENGINE_PREFS_NAME = "krypton_network_streams"
    const val KEY_DOWNLOAD_NOTIFICATIONS = "engine_download_notifications"

    private const val IN_APP_DIR_NAME = "network_stream_cache"
    private const val LOCAL_FOLDER_NAME = "KryptonPlayer"
    private const val DOWNLOAD_META_PREFS = "krypton_network_downloads"
    private const val KEY_IN_APP_SOURCES = "in_app_sources"
    private const val KEY_TASKS_META = "download_tasks_meta"
    private const val MAX_HLS_SEGMENTS = 2_500
    private const val BUFFER_BYTES = 256 * 1024
    private const val MIN_PARALLEL_BYTES = 8L * 1024L * 1024L
    private const val PARALLEL_CONNECTIONS_DEFAULT = 4
    private const val PARALLEL_CONNECTIONS_THROTTLED = 8
    private const val MAX_CHUNK_RETRIES = 6
    private const val PROGRESS_TICK_MS = 350L
    private const val MAX_STALL_RETRIES = 6
    private const val MAX_TOTAL_RESUMES = 24
    private const val MAX_HLS_SEGMENT_RETRIES = 3
    private const val META_SAVE_THROTTLE_MS = 2_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val metaLock = Any()
    private val chunkLock = Any()
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .dispatcher(
            Dispatcher().apply {
                maxRequests = 32
                maxRequestsPerHost = 12
            },
        )
        .connectionPool(ConnectionPool(12, 5, TimeUnit.MINUTES))
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    // Dedicated HTTP/1.1 client so concurrent Range workers open distinct TCP sockets instead of
    // coalescing onto one HTTP/2 stream when a CDN (e.g. tapecontent.net) throttles per connection.
    private val parallelHttpClient: OkHttpClient = httpClient.newBuilder()
        .protocols(listOf(Protocol.HTTP_1_1))
        .dispatcher(
            Dispatcher().apply {
                maxRequests = 32
                maxRequestsPerHost = 16
            },
        )
        .connectionPool(ConnectionPool(16, 5, TimeUnit.MINUTES))
        .build()

    private val _downloads = MutableStateFlow<List<NetworkDownloadItem>>(emptyList())
    val downloads: StateFlow<List<NetworkDownloadItem>> = _downloads.asStateFlow()

    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val pausedIds = ConcurrentHashMap.newKeySet<String>()
    private val cancelledIds = ConcurrentHashMap.newKeySet<String>()
    private val inAppPageUrls = ConcurrentHashMap<String, String>()
    @Volatile private var inAppLoaded = false
    @Volatile private var lastMetaSaveMs = 0L

    fun isNotificationsEnabled(context: Context): Boolean = synchronized(metaLock) {
        context.applicationContext
            .getSharedPreferences(ENGINE_PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_DOWNLOAD_NOTIFICATIONS, true)
    }

    fun setNotificationsEnabled(context: Context, enabled: Boolean) {
        val appContext = context.applicationContext
        synchronized(metaLock) {
            appContext.getSharedPreferences(ENGINE_PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_DOWNLOAD_NOTIFICATIONS, enabled)
                .apply()
        }
        NetworkStreamDownloadService.onNotificationPreferenceChanged(appContext, enabled)
    }

    fun hasRunningDownloads(): Boolean =
        _downloads.value.any { it.status == NetworkDownloadStatus.DOWNLOADING }

    fun getInAppCacheDir(context: Context): File =
        File(context.applicationContext.filesDir, IN_APP_DIR_NAME)

    private fun getTempPartFile(context: Context, fileName: String): File =
        File(getInAppCacheDir(context).apply { mkdirs() }, "$fileName.part")

    private fun getChunkMetaFile(context: Context, fileName: String): File =
        File(getInAppCacheDir(context).apply { mkdirs() }, "$fileName.part.chunks.json")

    private fun getActualDownloadedBytes(context: Context, fileName: String, fallback: Long = 0L): Long {
        val metaFile = getChunkMetaFile(context, fileName)
        if (metaFile.isFile) {
            val loaded = readChunkMeta(metaFile)
            if (loaded != null) {
                return loaded.second.sumOf { (it.current - it.start).coerceAtLeast(0L) }
            }
        }
        val partFile = getTempPartFile(context, fileName)
        return if (partFile.isFile) partFile.length() else fallback
    }

    private fun deletePartFiles(context: Context, fileName: String) {
        runCatching { getTempPartFile(context, fileName).delete() }
        runCatching { getChunkMetaFile(context, fileName).delete() }
    }

    fun formatFileSize(bytes: Long): String {
        if (bytes < 0L) return "0 B"
        return when {
            bytes >= 1024L * 1024L * 1024L -> String.format(Locale.US, "%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0))
            bytes >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
            bytes >= 1024L -> String.format(Locale.US, "%.0f KB", bytes / 1024.0)
            else -> "$bytes B"
        }
    }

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

        if (url.startsWith("file://", ignoreCase = true)) {
            val path = runCatching { Uri.parse(url).path }.getOrNull()
            if (!path.isNullOrBlank()) {
                verifyInAppChild(File(path))?.let { return it }
            }
        }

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

        val metaMap = readInAppSourceMeta(context)
        for ((fileName, pair) in metaMap) {
            val srcNorm = pair.first.takeIf { it.isNotBlank() }
                ?.let { StreamHostDetector.normalizeUrl(it).trim().trimEnd('/') }
            val pageNorm = pair.second.takeIf { it.isNotBlank() }
                ?.let { StreamHostDetector.normalizeUrl(it).trim().trimEnd('/') }
            if (srcNorm.equals(normalizedTarget, ignoreCase = true) ||
                pageNorm?.equals(normalizedTarget, ignoreCase = true) == true
            ) {
                verifyInAppChild(File(dir, fileName))?.let { return it }
            }
        }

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
        val appContext = context.applicationContext
        scope.launch {
            val dir = getInAppCacheDir(appContext)
            val metaMap = readInAppSourceMeta(appContext)
            metaMap.forEach { (fileName, pair) ->
                if (pair.second.isNotBlank()) inAppPageUrls[fileName] = pair.second
            }
            val savedCompleted = dir.listFiles()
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

            val persistedTasks = readTasksMeta(appContext).map { task ->
                val partLen = getActualDownloadedBytes(appContext, task.fileName, fallback = 0L)
                val normalizedStatus = if (task.status == NetworkDownloadStatus.DOWNLOADING) {
                    NetworkDownloadStatus.PAUSED
                } else {
                    task.status
                }
                task.copy(
                    status = normalizedStatus,
                    speedBytesPerSec = 0L,
                    downloadedBytes = if (partLen > 0L) partLen else 0L,
                    hlsSegmentIndex = if (partLen > 0L) task.hlsSegmentIndex else 0,
                )
            }

            if (savedCompleted.isNotEmpty() || persistedTasks.isNotEmpty()) {
                _downloads.update { current ->
                    val existingIds = current.map { it.id }.toSet()
                    val existingFiles = current.map { it.fileName }.toSet()
                    val filteredTasks = persistedTasks.filterNot { it.id in existingIds || it.fileName in existingFiles }
                    val filteredCompleted = savedCompleted.filterNot { it.id in existingIds || it.fileName in existingFiles }
                    current + filteredTasks + filteredCompleted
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
        val isHlsStream = source.isHls || source.url.substringBefore("?").endsWith(".m3u8", ignoreCase = true)
        val ext = inferExtension(source)
        val safeBase = sanitizeFileName(displayTitle).ifBlank { "krypton_stream" }
        val fileName = "${safeBase}_${System.currentTimeMillis().toString().takeLast(5)}.$ext"
        val cleanedPageUrl = originalPageUrl?.trim()?.takeIf { it.isNotBlank() }.orEmpty()
        val effectiveSourceUrl = cleanedPageUrl.ifBlank { source.url }

        if (destination == NetworkDownloadDestination.IN_APP_CACHE && cleanedPageUrl.isNotBlank()) {
            inAppPageUrls[fileName] = cleanedPageUrl
        }

        val initialItem = NetworkDownloadItem(
            id = id,
            title = displayTitle,
            fileName = fileName,
            sourceUrl = effectiveSourceUrl,
            destination = destination,
            status = NetworkDownloadStatus.DOWNLOADING,
            isHls = isHlsStream,
            pageUrl = cleanedPageUrl,
            directUrl = source.url,
            headers = source.headers,
        )

        val normalizedKey = StreamHostDetector.normalizeUrl(effectiveSourceUrl).trim().trimEnd('/')
        var droppedItems: List<NetworkDownloadItem> = emptyList()
        _downloads.update { current ->
            val (stale, kept) = current.partition { existing ->
                existing.destination == destination &&
                    (existing.status == NetworkDownloadStatus.FAILED ||
                        existing.status == NetworkDownloadStatus.CANCELLED ||
                        existing.status == NetworkDownloadStatus.PAUSED) &&
                    StreamHostDetector.normalizeUrl(existing.sourceUrl).trim().trimEnd('/')
                        .equals(normalizedKey, ignoreCase = true)
            }
            droppedItems = stale
            listOf(initialItem) + kept
        }
        droppedItems.forEach { old ->
            activeJobs.remove(old.id)?.cancel()
            deletePartFiles(appContext, old.fileName)
        }
        saveTasksMeta(appContext, force = true)
        launchDownloadJob(appContext, initialItem)
        return id
    }

    fun pause(context: Context, id: String) {
        val appContext = context.applicationContext
        val existing = _downloads.value.firstOrNull { it.id == id } ?: return
        if (existing.status != NetworkDownloadStatus.DOWNLOADING) return
        pausedIds.add(id)
        cancelledIds.remove(id)
        activeJobs.remove(id)?.cancel()
        val hasChunks = getChunkMetaFile(appContext, existing.fileName).isFile
        val partLen = getActualDownloadedBytes(appContext, existing.fileName, fallback = existing.downloadedBytes)
        updateItem(id) {
            it.copy(
                status = NetworkDownloadStatus.PAUSED,
                speedBytesPerSec = 0L,
                downloadedBytes = if (hasChunks) partLen else maxOf(it.downloadedBytes, partLen),
            )
        }
        saveTasksMeta(appContext, force = true)
    }

    fun pauseAll(context: Context) {
        val appContext = context.applicationContext
        _downloads.value
            .filter { it.status == NetworkDownloadStatus.DOWNLOADING }
            .forEach { pause(appContext, it.id) }
    }

    fun resume(context: Context, id: String) {
        val appContext = context.applicationContext
        val existing = _downloads.value.firstOrNull { it.id == id } ?: return
        if (existing.status == NetworkDownloadStatus.COMPLETED || existing.status == NetworkDownloadStatus.DOWNLOADING) return
        if (activeJobs.containsKey(id)) return

        pausedIds.remove(id)
        cancelledIds.remove(id)
        val partBytes = getActualDownloadedBytes(appContext, existing.fileName, fallback = 0L)
        val resumed = existing.copy(
            status = NetworkDownloadStatus.DOWNLOADING,
            speedBytesPerSec = 0L,
            errorMessage = null,
            downloadedBytes = partBytes,
            hlsSegmentIndex = if (partBytes > 0L) existing.hlsSegmentIndex else 0,
        )
        updateItem(id) { resumed }
        saveTasksMeta(appContext, force = true)
        launchDownloadJob(appContext, resumed)
    }

    fun resumeAll(context: Context) {
        val appContext = context.applicationContext
        _downloads.value
            .filter { it.status == NetworkDownloadStatus.PAUSED }
            .forEach { resume(appContext, it.id) }
    }

    fun cancel(id: String, context: Context? = null) {
        val existing = _downloads.value.firstOrNull { it.id == id }
        pausedIds.remove(id)
        cancelledIds.add(id)
        activeJobs.remove(id)?.cancel()
        if (context != null && existing != null) {
            deletePartFiles(context.applicationContext, existing.fileName)
        }
        updateItem(id) {
            if (it.status == NetworkDownloadStatus.DOWNLOADING || it.status == NetworkDownloadStatus.PAUSED) {
                it.copy(
                    status = NetworkDownloadStatus.CANCELLED,
                    speedBytesPerSec = 0L,
                    downloadedBytes = 0L,
                    hlsSegmentIndex = 0,
                    errorMessage = "Cancelled",
                )
            } else {
                it
            }
        }
        if (context != null) {
            saveTasksMeta(context.applicationContext, force = true)
        }
    }

    fun cancelAll(context: Context) {
        val appContext = context.applicationContext
        _downloads.value
            .filter { it.status == NetworkDownloadStatus.DOWNLOADING || it.status == NetworkDownloadStatus.PAUSED }
            .forEach { cancel(it.id, appContext) }
    }

    fun remove(context: Context, item: NetworkDownloadItem) {
        val appContext = context.applicationContext
        if (item.status == NetworkDownloadStatus.DOWNLOADING || item.status == NetworkDownloadStatus.PAUSED) {
            cancel(item.id, appContext)
        }
        inAppPageUrls.remove(item.fileName)
        scope.launch {
            deletePartFiles(appContext, item.fileName)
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
        saveTasksMeta(appContext, force = true)
    }

    private fun launchDownloadJob(appContext: Context, item: NetworkDownloadItem) {
        if (isNotificationsEnabled(appContext)) {
            NetworkStreamDownloadService.start(appContext)
        }

        val id = item.id
        val job = scope.launch {
            try {
                var activeDirectUrl = item.directUrl.ifBlank { item.sourceUrl }
                var activeHeaders = item.headers
                var activeIsHls = item.isHls
                var reResolved = false

                // If we only have a hoster page URL (e.g., cold retry after app restart), resolve fresh link first.
                val needsInitialResolve = activeDirectUrl == item.pageUrl &&
                    item.pageUrl.isNotBlank() &&
                    StreamHostDetector.detectHostKind(item.pageUrl) != StreamHostKind.DIRECT &&
                    !StreamHostDetector.isDirectMediaPath(item.pageUrl)
                if (needsInitialResolve) {
                    val resolved = NetworkStreamHostResolver.shared.resolve(item.pageUrl)
                    val primary = resolved.sources.firstOrNull()
                        ?: throw IllegalStateException(resolved.diagnosticMessage ?: "Could not resolve download link")
                    activeDirectUrl = primary.url
                    activeHeaders = primary.headers
                    activeIsHls = primary.isHls
                    reResolved = true
                    updateItem(id) {
                        it.copy(directUrl = activeDirectUrl, headers = activeHeaders, isHls = activeIsHls)
                    }
                    saveTasksMeta(appContext, force = true)
                }

                val allowPrivate = !StreamSecurityGuard.isPublicOriginUrl(activeDirectUrl)
                val urlGate = StreamSecurityGuard.inspectRequestUrl(activeDirectUrl, blockPrivateNetwork = !allowPrivate)
                if (urlGate.isBlocked) {
                    throw SecurityException(urlGate.reason ?: "Blocked unsafe URL")
                }

                val mimeType = when {
                    item.fileName.endsWith(".mkv", true) -> "video/x-matroska"
                    item.fileName.endsWith(".webm", true) -> "video/webm"
                    item.fileName.endsWith(".ts", true) -> "video/mp2t"
                    else -> "video/mp4"
                }

                val resultUri = try {
                    val source = ResolvedStreamSource(
                        url = activeDirectUrl,
                        label = item.title,
                        isHls = activeIsHls,
                        headers = activeHeaders,
                    )
                    if (activeIsHls) {
                        downloadHls(appContext, id, source, item.fileName, mimeType, item.destination, allowPrivate, item.hlsSegmentIndex)
                    } else {
                        downloadProgressive(appContext, id, source, item.fileName, mimeType, item.destination, allowPrivate)
                    }
                } catch (authErr: HttpAuthExpiredException) {
                    if (reResolved || item.pageUrl.isBlank()) throw authErr
                    val refreshed = NetworkStreamHostResolver.shared.resolve(item.pageUrl)
                    val freshPrimary = refreshed.sources.firstOrNull() ?: throw authErr
                    activeDirectUrl = freshPrimary.url
                    activeHeaders = freshPrimary.headers
                    activeIsHls = freshPrimary.isHls
                    updateItem(id) {
                        it.copy(directUrl = activeDirectUrl, headers = activeHeaders, isHls = activeIsHls)
                    }
                    saveTasksMeta(appContext, force = true)
                    val freshAllowPrivate = !StreamSecurityGuard.isPublicOriginUrl(activeDirectUrl)
                    if (activeIsHls) {
                        downloadHls(appContext, id, freshPrimary, item.fileName, mimeType, item.destination, freshAllowPrivate, 0)
                    } else {
                        downloadProgressive(appContext, id, freshPrimary, item.fileName, mimeType, item.destination, freshAllowPrivate)
                    }
                }

                if (item.destination == NetworkDownloadDestination.IN_APP_CACHE) {
                    saveInAppSourceMeta(
                        context = appContext,
                        fileName = item.fileName,
                        sourceUrl = activeDirectUrl,
                        pageUrl = item.pageUrl,
                    )
                }

                updateItem(id) {
                    it.copy(
                        status = NetworkDownloadStatus.COMPLETED,
                        speedBytesPerSec = 0L,
                        totalBytes = if (it.totalBytes > 0L) maxOf(it.totalBytes, it.downloadedBytes) else it.downloadedBytes,
                        localUriString = resultUri,
                        errorMessage = null,
                    )
                }
                saveTasksMeta(appContext, force = true)
                if (isNotificationsEnabled(appContext)) {
                    NetworkStreamDownloadService.showCompletionNotification(appContext, item.title, id)
                }
            } catch (_: CancellationException) {
                if (pausedIds.remove(id)) {
                    val hasChunks = getChunkMetaFile(appContext, item.fileName).isFile
                    val partLen = getActualDownloadedBytes(appContext, item.fileName, fallback = 0L)
                    updateItem(id) {
                        it.copy(
                            status = NetworkDownloadStatus.PAUSED,
                            speedBytesPerSec = 0L,
                            downloadedBytes = if (hasChunks) partLen else maxOf(it.downloadedBytes, partLen),
                        )
                    }
                } else {
                    cancelledIds.remove(id)
                    deletePartFiles(appContext, item.fileName)
                    updateItem(id) {
                        it.copy(
                            status = NetworkDownloadStatus.CANCELLED,
                            speedBytesPerSec = 0L,
                            downloadedBytes = 0L,
                            hlsSegmentIndex = 0,
                            errorMessage = "Cancelled",
                        )
                    }
                }
                saveTasksMeta(appContext, force = true)
            } catch (e: Exception) {
                val msg = e.message ?: "Download failed"
                updateItem(id) {
                    it.copy(
                        status = NetworkDownloadStatus.FAILED,
                        speedBytesPerSec = 0L,
                        errorMessage = msg,
                    )
                }
                saveTasksMeta(appContext, force = true)
                if (isNotificationsEnabled(appContext)) {
                    NetworkStreamDownloadService.showFailureNotification(appContext, item.title, msg, id)
                }
            } finally {
                activeJobs.remove(id)
            }
        }
        activeJobs[id] = job
    }

    private class HttpAuthExpiredException(message: String) : IllegalStateException(message)

    private class ConcurrencyRejectedException(message: String) : IOException(message)

    private data class ChunkProgress(
        val start: Long,
        val end: Long,
        @Volatile var current: Long,
    )

    private suspend fun tryDownloadParallelRanges(
        context: Context,
        id: String,
        source: ResolvedStreamSource,
        fileName: String,
        mimeType: String,
        destination: NetworkDownloadDestination,
        allowPrivate: Boolean,
        headerVariants: List<Map<String, String>>,
    ): String? {
        val tempFile = getTempPartFile(context, fileName)
        val chunkMetaFile = getChunkMetaFile(context, fileName)
        val existingChunkState = if (chunkMetaFile.isFile) readChunkMeta(chunkMetaFile) else null

        val savedTotal: Long
        var chunks: List<ChunkProgress>
        var effectiveUrl = source.url
        var activeVariantIdx = 0
        var workerCountUsed = 0

        if (existingChunkState != null && tempFile.isFile && tempFile.length() == existingChunkState.first) {
            savedTotal = existingChunkState.first
            chunks = existingChunkState.second
            workerCountUsed = chunks.size
        } else {
            if (existingChunkState != null) {
                runCatching { chunkMetaFile.delete() }
            }
            // Respect existing non-parallel partial downloads by falling through to single-stream resume.
            if (tempFile.isFile && tempFile.length() > 0L) return null

            var probeTotal = -1L
            var supportsRange = false
            while (true) {
                currentCoroutineContext().ensureActive()
                val headers = headerVariants[activeVariantIdx.coerceIn(0, headerVariants.lastIndex)]
                val probeReq = Request.Builder()
                    .url(source.url)
                    .get()
                    .apply { headers.forEach { (k, v) -> header(k, v) } }
                    .header("Range", "bytes=0-1023")
                    .build()

                val outcome = try {
                    httpClient.newCall(probeReq).execute().use { resp ->
                        if (resp.code == 401 || resp.code == 403) {
                            if (activeVariantIdx < headerVariants.lastIndex) {
                                activeVariantIdx++
                                return@use "retry_variant"
                            }
                            throw HttpAuthExpiredException("Server returned HTTP ${resp.code} (link may have expired — tap Retry)")
                        }
                        if (resp.code != 206) {
                            return@use "no_range"
                        }
                        val finalUrl = resp.request.url.toString()
                        val ct = resp.header("Content-Type")
                        val cd = resp.header("Content-Disposition")
                        if (StreamSecurityGuard.inspectRequestUrl(finalUrl, blockPrivateNetwork = !allowPrivate).isBlocked ||
                            StreamSecurityGuard.isDangerousPayloadResponse(ct, cd, finalUrl)
                        ) {
                            throw SecurityException("Blocked unsafe or non-video response")
                        }
                        val cr = resp.header("Content-Range") ?: return@use "no_range"
                        val totalFromRange = cr.substringAfter('/', "").toLongOrNull() ?: return@use "no_range"
                        val body = resp.body ?: return@use "no_range"
                        val probeBytes = body.bytes()
                        if (probeBytes.isNotEmpty()) {
                            val verdict = StreamMediaVerifier.inspectMagicHeader(
                                prefix = probeBytes.copyOf(minOf(probeBytes.size, 512)),
                                contentType = ct,
                                url = finalUrl,
                                allowPrivateNetwork = allowPrivate,
                            )
                            if (verdict is MagicHeaderVerdict.Blocked) {
                                throw SecurityException(verdict.reason)
                            }
                        }
                        effectiveUrl = finalUrl
                        probeTotal = totalFromRange
                        supportsRange = totalFromRange >= MIN_PARALLEL_BYTES
                        "ok"
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: SecurityException) {
                    throw e
                } catch (e: HttpAuthExpiredException) {
                    throw e
                } catch (_: IOException) {
                    return null
                }

                if (outcome == "retry_variant") continue
                break
            }

            if (!supportsRange || probeTotal < MIN_PARALLEL_BYTES) return null

            val lowerUrl = effectiveUrl.lowercase()
            val isPerConnThrottledCdn = "tapecontent" in lowerUrl ||
                "streamtape" in lowerUrl ||
                "scdn.st" in lowerUrl ||
                "stape." in lowerUrl ||
                "strtape" in lowerUrl
            val workerCount = if (isPerConnThrottledCdn) PARALLEL_CONNECTIONS_THROTTLED else PARALLEL_CONNECTIONS_DEFAULT
            workerCountUsed = workerCount
            val baseChunkSize = probeTotal / workerCount
            val builtChunks = ArrayList<ChunkProgress>(workerCount)
            var cursor = 0L
            for (i in 0 until workerCount) {
                val end = if (i == workerCount - 1) probeTotal - 1L else (cursor + baseChunkSize - 1L)
                builtChunks.add(ChunkProgress(start = cursor, end = end, current = cursor))
                cursor = end + 1L
            }
            tempFile.parentFile?.mkdirs()
            RandomAccessFile(tempFile, "rw").use { it.setLength(probeTotal) }
            savedTotal = probeTotal
            chunks = builtChunks
            saveChunkMeta(chunkMetaFile, savedTotal, chunks)
        }

        val workerSource = if (effectiveUrl != source.url) source.copy(url = effectiveUrl) else source
        val activeHeaders = headerVariants[activeVariantIdx.coerceIn(0, headerVariants.lastIndex)]
        val initialDone = chunks.sumOf { (it.current - it.start).coerceAtLeast(0L) }
        val totalDownloaded = AtomicLong(initialDone)
        val bytesSinceTick = AtomicLong(0L)
        var completed = false

        try {
            var attemptChunks = chunks
            var allowStepDown = workerCountUsed > PARALLEL_CONNECTIONS_DEFAULT
            while (true) {
                try {
                    coroutineScope {
                        val ticker = launch {
                            var lastTickMs = System.currentTimeMillis()
                            var smoothedSpeed = 0L
                            while (isActive) {
                                delay(PROGRESS_TICK_MS)
                                val now = System.currentTimeMillis()
                                val elapsedSec = ((now - lastTickMs).coerceAtLeast(1L)) / 1000.0
                                val chunkBytes = bytesSinceTick.getAndSet(0L)
                                lastTickMs = now
                                val instantSpeed = (chunkBytes / elapsedSec).toLong()
                                smoothedSpeed = if (smoothedSpeed == 0L) instantSpeed else (instantSpeed * 0.65 + smoothedSpeed * 0.35).toLong()
                                val done = totalDownloaded.get().coerceAtMost(savedTotal)
                                updateItem(id) {
                                    it.copy(
                                        downloadedBytes = done,
                                        totalBytes = savedTotal,
                                        speedBytesPerSec = smoothedSpeed,
                                    )
                                }
                                saveChunkMeta(chunkMetaFile, savedTotal, attemptChunks)
                                saveTasksMeta(context)
                            }
                        }

                        try {
                            attemptChunks.filter { it.current <= it.end }.map { chunk ->
                                async(Dispatchers.IO) {
                                    downloadChunkWorker(
                                        source = workerSource,
                                        tempFile = tempFile,
                                        headers = activeHeaders,
                                        chunk = chunk,
                                        allowPrivate = allowPrivate,
                                        totalDownloaded = totalDownloaded,
                                        bytesSinceTick = bytesSinceTick,
                                    )
                                }
                            }.awaitAll()
                        } finally {
                            ticker.cancel()
                        }
                    }
                    chunks = attemptChunks
                    break
                } catch (_: ConcurrencyRejectedException) {
                    if (allowStepDown) {
                        allowStepDown = false
                        // Step down cleanly from 8 to 4 fresh HTTP/1.1 sockets before falling back to single stream.
                        val fallbackWorkers = PARALLEL_CONNECTIONS_DEFAULT
                        val baseChunkSize = savedTotal / fallbackWorkers
                        val rebuilt = ArrayList<ChunkProgress>(fallbackWorkers)
                        var cursor = 0L
                        for (i in 0 until fallbackWorkers) {
                            val end = if (i == fallbackWorkers - 1) savedTotal - 1L else (cursor + baseChunkSize - 1L)
                            rebuilt.add(ChunkProgress(start = cursor, end = end, current = cursor))
                            cursor = end + 1L
                        }
                        attemptChunks = rebuilt
                        chunks = rebuilt
                        totalDownloaded.set(0L)
                        bytesSinceTick.set(0L)
                        saveChunkMeta(chunkMetaFile, savedTotal, rebuilt)
                        continue
                    }
                    // Host rejected parallel Range sockets — fall back cleanly to 1 connection.
                    deletePartFiles(context, fileName)
                    return null
                }
            }

            if (chunks.any { it.current <= it.end }) {
                throw IOException("Incomplete parallel download")
            }
            completed = true
            runCatching { chunkMetaFile.delete() }
            val finalDone = totalDownloaded.get().coerceAtMost(savedTotal)
            updateItem(id) {
                it.copy(downloadedBytes = finalDone, totalBytes = savedTotal)
            }
            return finalizeToDestination(context, tempFile, fileName, mimeType, destination)
        } finally {
            if (!completed && !cancelledIds.contains(id)) {
                saveChunkMeta(chunkMetaFile, savedTotal, chunks)
            }
        }
    }

    private suspend fun downloadChunkWorker(
        source: ResolvedStreamSource,
        tempFile: File,
        headers: Map<String, String>,
        chunk: ChunkProgress,
        allowPrivate: Boolean,
        totalDownloaded: AtomicLong,
        bytesSinceTick: AtomicLong,
    ) {
        var retries = 0
        while (chunk.current <= chunk.end) {
            currentCoroutineContext().ensureActive()
            val req = Request.Builder()
                .url(source.url)
                .get()
                .apply { headers.forEach { (k, v) -> header(k, v) } }
                .header("Range", "bytes=${chunk.current}-${chunk.end}")
                .build()

            var bytesThisTry = 0L
            try {
                parallelHttpClient.newCall(req).execute().use { resp ->
                    if (resp.code == 403 || resp.code == 429 || resp.code == 503 || resp.code == 200) {
                        throw ConcurrencyRejectedException("Parallel Range rejected (HTTP ${resp.code})")
                    }
                    if (resp.code == 408 || resp.code in 500..599) {
                        throw IOException("Chunk HTTP ${resp.code}")
                    }
                    if (resp.code != 206) {
                        throw IOException("Unexpected chunk HTTP ${resp.code}")
                    }
                    val finalUrl = resp.request.url.toString()
                    val ct = resp.header("Content-Type")
                    val cd = resp.header("Content-Disposition")
                    if (StreamSecurityGuard.inspectRequestUrl(finalUrl, blockPrivateNetwork = !allowPrivate).isBlocked ||
                        StreamSecurityGuard.isDangerousPayloadResponse(ct, cd, finalUrl)
                    ) {
                        throw SecurityException("Blocked unsafe or non-video response")
                    }
                    val body = resp.body ?: throw IOException("Empty chunk body")
                    RandomAccessFile(tempFile, "rw").use { raf ->
                        raf.seek(chunk.current)
                        body.byteStream().use { input ->
                            val buffer = ByteArray(BUFFER_BYTES)
                            while (chunk.current <= chunk.end) {
                                currentCoroutineContext().ensureActive()
                                val remaining = (chunk.end - chunk.current + 1L)
                                val toRead = minOf(buffer.size.toLong(), remaining).toInt()
                                val read = input.read(buffer, 0, toRead)
                                if (read <= 0) break
                                raf.write(buffer, 0, read)
                                chunk.current += read
                                bytesThisTry += read
                                totalDownloaded.addAndGet(read.toLong())
                                bytesSinceTick.addAndGet(read.toLong())
                            }
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: SecurityException) {
                throw e
            } catch (e: ConcurrencyRejectedException) {
                throw e
            } catch (e: IOException) {
                if (bytesThisTry > 0L) {
                    retries = 0
                    delay(450L)
                } else if (retries < MAX_CHUNK_RETRIES) {
                    retries++
                    delay(minOf(4_000L, 650L * retries))
                } else {
                    throw e
                }
                continue
            }

            if (chunk.current <= chunk.end) {
                if (bytesThisTry > 0L) {
                    retries = 0
                    delay(350L)
                } else if (retries < MAX_CHUNK_RETRIES) {
                    retries++
                    delay(minOf(4_000L, 650L * retries))
                } else {
                    throw IOException("Chunk stalled at ${chunk.current}/${chunk.end}")
                }
            }
        }
    }

    private fun saveChunkMeta(file: File, totalBytes: Long, chunks: List<ChunkProgress>) = synchronized(chunkLock) {
        runCatching {
            val arr = JSONArray()
            chunks.forEach { c ->
                arr.put(
                    JSONObject().apply {
                        put("start", c.start)
                        put("end", c.end)
                        put("current", c.current)
                    },
                )
            }
            val root = JSONObject().apply {
                put("totalBytes", totalBytes)
                put("chunks", arr)
            }
            file.parentFile?.mkdirs()
            file.writeText(root.toString())
        }
    }

    private fun readChunkMeta(file: File): Pair<Long, List<ChunkProgress>>? = synchronized(chunkLock) {
        runCatching {
            val root = JSONObject(file.readText())
            val total = root.optLong("totalBytes", -1L)
            val arr = root.optJSONArray("chunks") ?: return null
            if (total < MIN_PARALLEL_BYTES || arr.length() == 0) return null
            val list = ArrayList<ChunkProgress>(arr.length())
            var expectedStart = 0L
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: return null
                val start = obj.optLong("start", -1L)
                val end = obj.optLong("end", -1L)
                val current = obj.optLong("current", -1L)
                if (start != expectedStart || end < start || current < start || current > end + 1L) return null
                list.add(ChunkProgress(start = start, end = end, current = current))
                expectedStart = end + 1L
            }
            if (expectedStart != total) return null
            total to list
        }.getOrNull()
    }

    private suspend fun downloadProgressive(
        context: Context,
        id: String,
        source: ResolvedStreamSource,
        fileName: String,
        mimeType: String,
        destination: NetworkDownloadDestination,
        allowPrivate: Boolean,
    ): String {
        val headerVariants = buildDownloadHeaderVariants(source.headers, source.url)
        tryDownloadParallelRanges(
            context = context,
            id = id,
            source = source,
            fileName = fileName,
            mimeType = mimeType,
            destination = destination,
            allowPrivate = allowPrivate,
            headerVariants = headerVariants,
        )?.let { return it }

        val tempFile = getTempPartFile(context, fileName)
        var variantIndex = 0
        var downloaded = if (tempFile.isFile) tempFile.length() else 0L
        var total = -1L
        var checkedMagic = downloaded > 0L
        var stallRetries = 0
        var totalResumes = 0
        var lastTickMs = System.currentTimeMillis()
        var bytesSinceTick = 0L
        var smoothedSpeed = 0L
        var outStream: FileOutputStream? = null

        fun openOrResetStream(append: Boolean): FileOutputStream {
            runCatching { outStream?.close() }
            if (!append) {
                runCatching { tempFile.delete() }
                runCatching { getChunkMetaFile(context, fileName).delete() }
                downloaded = 0L
                checkedMagic = false
            }
            tempFile.parentFile?.mkdirs()
            return FileOutputStream(tempFile, append).also { outStream = it }
        }

        try {
            while (true) {
                currentCoroutineContext().ensureActive()
                val headers = headerVariants[variantIndex.coerceIn(0, headerVariants.lastIndex)]
                val reqBuilder = Request.Builder().url(source.url).get()
                headers.forEach { (k, v) -> reqBuilder.header(k, v) }
                if (downloaded > 0L) {
                    reqBuilder.header("Range", "bytes=$downloaded-")
                }

                var bytesThisAttempt = 0L
                var retryDelayMs: Long? = null
                var retryError: Exception? = null

                try {
                    httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                        if (resp.code == 416 && downloaded > 0L) {
                            // Range starts at EOF — verify Content-Range total matches what we already have on disk.
                            val crTotal = resp.header("Content-Range")?.substringAfter('/')?.toLongOrNull()
                            if (crTotal == null || downloaded >= crTotal) {
                                if (crTotal != null && crTotal > 0L) total = crTotal
                                return@use
                            }
                            openOrResetStream(append = false)
                            retryDelayMs = 300L
                            return@use
                        }
                        if (resp.code == 403 || resp.code == 401) {
                            if (variantIndex < headerVariants.lastIndex) {
                                variantIndex++
                                retryDelayMs = 250L
                                return@use
                            }
                            throw HttpAuthExpiredException("Server returned HTTP ${resp.code} (link may have expired — tap Retry)")
                        }
                        if (resp.code in listOf(408, 429) || resp.code in 500..599) {
                            if (stallRetries < MAX_STALL_RETRIES) {
                                stallRetries++
                                retryDelayMs = minOf(5_000L, 700L * stallRetries)
                                retryError = IllegalStateException("Server returned HTTP ${resp.code}")
                                return@use
                            }
                            throw IllegalStateException("Server returned HTTP ${resp.code}")
                        }
                        if (!resp.isSuccessful && resp.code != 206) {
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
                        val bodyLen = body.contentLength()
                        val contentRange = resp.header("Content-Range")
                        val activeOut = when {
                            downloaded > 0L && resp.code == 200 -> openOrResetStream(append = false)
                            outStream == null -> openOrResetStream(append = downloaded > 0L && resp.code == 206)
                            else -> outStream!!
                        }

                        if (resp.code == 206 && contentRange != null) {
                            val rangeStart = contentRange.substringAfter("bytes ", "").substringBefore('-').toLongOrNull()
                            val rangeTotal = contentRange.substringAfter('/', "").toLongOrNull()
                            if (rangeStart != null && rangeStart != downloaded) {
                                if (rangeStart == 0L) {
                                    openOrResetStream(append = false)
                                } else {
                                    throw IOException("Server returned mismatched Content-Range ($contentRange)")
                                }
                            }
                            if (rangeTotal != null && rangeTotal > 0L) {
                                total = rangeTotal
                            }
                        } else if (bodyLen > 0L) {
                            total = if (resp.code == 206) downloaded + bodyLen else bodyLen
                        }

                        val currentOut = outStream ?: activeOut
                        body.byteStream().use { input ->
                            val buffer = ByteArray(BUFFER_BYTES)
                            while (true) {
                                currentCoroutineContext().ensureActive()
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
                                currentOut.write(buffer, 0, read)
                                downloaded += read
                                bytesThisAttempt += read
                                bytesSinceTick += read

                                val now = System.currentTimeMillis()
                                if (now - lastTickMs >= PROGRESS_TICK_MS || (total > 0L && downloaded >= total)) {
                                    val elapsedSec = ((now - lastTickMs).coerceAtLeast(1L)) / 1000.0
                                    val instantSpeed = (bytesSinceTick / elapsedSec).toLong()
                                    smoothedSpeed = if (smoothedSpeed == 0L) instantSpeed else (instantSpeed * 0.65 + smoothedSpeed * 0.35).toLong()
                                    lastTickMs = now
                                    bytesSinceTick = 0L
                                    updateItem(id) {
                                        it.copy(
                                            downloadedBytes = downloaded,
                                            totalBytes = total,
                                            speedBytesPerSec = smoothedSpeed,
                                        )
                                    }
                                    saveTasksMeta(context)
                                }
                            }
                        }
                        currentOut.flush()
                    }
                } catch (e: CancellationException) {
                    runCatching { outStream?.flush() }
                    throw e
                } catch (e: SecurityException) {
                    throw e
                } catch (e: HttpAuthExpiredException) {
                    throw e
                } catch (e: IOException) {
                    runCatching { outStream?.flush() }
                    retryError = e
                    if (bytesThisAttempt > 0L && totalResumes < MAX_TOTAL_RESUMES) {
                        stallRetries = 0
                        totalResumes++
                        retryDelayMs = 800L
                    } else if (stallRetries < MAX_STALL_RETRIES && totalResumes < MAX_TOTAL_RESUMES) {
                        stallRetries++
                        totalResumes++
                        retryDelayMs = minOf(5_000L, 900L * stallRetries)
                    } else {
                        throw e
                    }
                }

                if (retryDelayMs != null) {
                    updateItem(id) {
                        it.copy(downloadedBytes = downloaded, totalBytes = total, speedBytesPerSec = 0L)
                    }
                    saveTasksMeta(context, force = true)
                    delay(retryDelayMs!!)
                    continue
                }

                if (total > 0L && downloaded < total) {
                    if (bytesThisAttempt > 0L && totalResumes < MAX_TOTAL_RESUMES) {
                        stallRetries = 0
                        totalResumes++
                        delay(700L)
                        continue
                    } else if (stallRetries < MAX_STALL_RETRIES && totalResumes < MAX_TOTAL_RESUMES) {
                        stallRetries++
                        totalResumes++
                        delay(minOf(5_000L, 900L * stallRetries))
                        continue
                    }
                    throw retryError ?: IOException("Unexpected end of stream ($downloaded/$total bytes)")
                }
                break
            }

            outStream?.flush()
            outStream?.close()
            outStream = null
            if (!tempFile.isFile || tempFile.length() <= 0L) {
                throw IllegalStateException("Empty response body")
            }
            return finalizeToDestination(context, tempFile, fileName, mimeType, destination)
        } finally {
            runCatching { outStream?.close() }
        }
    }

    private suspend fun downloadHls(
        context: Context,
        id: String,
        source: ResolvedStreamSource,
        fileName: String,
        mimeType: String,
        destination: NetworkDownloadDestination,
        allowPrivate: Boolean,
        startSegmentIndex: Int = 0,
    ): String {
        val headerVariants = buildDownloadHeaderVariants(source.headers, source.url)
        val hlsHeaders = headerVariants.first()
        var playlistUrl = source.url
        var playlistStatus = 0
        var playlistText = fetchText(playlistUrl, hlsHeaders, allowPrivate) { playlistStatus = it }
        if (playlistText == null) {
            if (playlistStatus == 403 || playlistStatus == 401) {
                throw HttpAuthExpiredException("HLS playlist returned HTTP $playlistStatus")
            }
            throw IllegalStateException("Could not load HLS playlist")
        }

        if ("#EXT-X-STREAM-INF" in playlistText) {
            val variantUrl = pickBestHlsVariant(playlistUrl, playlistText)
                ?: throw IllegalStateException("No playable HLS variant found")
            playlistUrl = variantUrl
            playlistText = fetchText(playlistUrl, hlsHeaders, allowPrivate) { playlistStatus = it }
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

        val tempFile = getTempPartFile(context, fileName)
        val resumeIndex = if (startSegmentIndex in 1..segments.size && tempFile.isFile && tempFile.length() > 0L) {
            startSegmentIndex
        } else {
            runCatching { tempFile.delete() }
            0
        }
        val segCount = segments.size.toLong()
        var downloaded = if (resumeIndex > 0 && tempFile.isFile) tempFile.length() else 0L
        var lastTickMs = System.currentTimeMillis()
        var bytesSinceTick = 0L

        tempFile.parentFile?.mkdirs()
        FileOutputStream(tempFile, resumeIndex > 0).use { out ->
            for (idx in resumeIndex until segments.size) {
                currentCoroutineContext().ensureActive()
                val segUrl = segments[idx]
                if (StreamSecurityGuard.inspectRequestUrl(segUrl, blockPrivateNetwork = !allowPrivate).isBlocked) {
                    throw SecurityException("Blocked unsafe HLS segment URL")
                }
                var segBytes: ByteArray? = null
                var lastSegError: Exception? = null
                for (attempt in 1..MAX_HLS_SEGMENT_RETRIES) {
                    currentCoroutineContext().ensureActive()
                    try {
                        val reqBuilder = Request.Builder().url(segUrl).get()
                        hlsHeaders.forEach { (k, v) -> reqBuilder.header(k, v) }
                        httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                            if (resp.code == 403 || resp.code == 401) {
                                throw HttpAuthExpiredException("Segment ${idx + 1}/$segCount failed (HTTP ${resp.code})")
                            }
                            if (resp.code in listOf(408, 429) || resp.code in 500..599) {
                                throw IOException("Segment ${idx + 1}/$segCount failed (HTTP ${resp.code})")
                            }
                            if (!resp.isSuccessful) {
                                throw IllegalStateException("Segment ${idx + 1}/$segCount failed (HTTP ${resp.code})")
                            }
                            segBytes = resp.body?.bytes() ?: ByteArray(0)
                        }
                        break
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: HttpAuthExpiredException) {
                        throw e
                    } catch (e: IllegalStateException) {
                        throw e
                    } catch (e: IOException) {
                        lastSegError = e
                        if (attempt < MAX_HLS_SEGMENT_RETRIES) {
                            delay(500L * attempt)
                        }
                    }
                }
                val bytes = segBytes ?: throw (lastSegError ?: IOException("Segment ${idx + 1}/$segCount failed"))
                out.write(bytes)
                out.flush()
                downloaded += bytes.size
                bytesSinceTick += bytes.size
                val nextIndex = idx + 1
                val now = System.currentTimeMillis()
                if (now - lastTickMs >= 250L || idx == segments.lastIndex) {
                    val elapsedSec = ((now - lastTickMs).coerceAtLeast(1L)) / 1000.0
                    val speed = (bytesSinceTick / elapsedSec).toLong()
                    lastTickMs = now
                    bytesSinceTick = 0L
                    val estTotal = if (nextIndex > 0) (downloaded * segCount) / nextIndex else -1L
                    updateItem(id) {
                        it.copy(
                            downloadedBytes = downloaded,
                            totalBytes = estTotal,
                            speedBytesPerSec = speed,
                            hlsSegmentIndex = nextIndex,
                            hlsTotalSegments = segments.size,
                        )
                    }
                    saveTasksMeta(context)
                } else {
                    updateItem(id) {
                        it.copy(hlsSegmentIndex = nextIndex, hlsTotalSegments = segments.size)
                    }
                }
            }
            out.flush()
        }

        return finalizeToDestination(context, tempFile, fileName, mimeType, destination)
    }

    private fun finalizeToDestination(
        context: Context,
        tempFile: File,
        fileName: String,
        mimeType: String,
        destination: NetworkDownloadDestination,
    ): String {
        if (destination == NetworkDownloadDestination.IN_APP_CACHE) {
            val dir = getInAppCacheDir(context).apply { mkdirs() }
            val finalFile = File(dir, fileName)
            if (!tempFile.renameTo(finalFile)) {
                tempFile.copyTo(finalFile, overwrite = true)
                tempFile.delete()
            }
            return Uri.fromFile(finalFile).toString()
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
            try {
                resolver.openOutputStream(uri)?.use { out ->
                    FileInputStream(tempFile).use { input ->
                        input.copyTo(out, BUFFER_BYTES)
                    }
                    out.flush()
                } ?: throw IllegalStateException("Could not open Downloads output stream")
                val done = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
                resolver.update(uri, done, null, null)
                runCatching { tempFile.delete() }
                return uri.toString()
            } catch (t: Throwable) {
                runCatching { resolver.delete(uri, null, null) }
                throw t
            }
        }

        @Suppress("DEPRECATION")
        val downloadsDir = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            LOCAL_FOLDER_NAME,
        ).apply { mkdirs() }
        val finalFile = File(downloadsDir, fileName)
        if (!tempFile.renameTo(finalFile)) {
            tempFile.copyTo(finalFile, overwrite = true)
            tempFile.delete()
        }
        return Uri.fromFile(finalFile).toString()
    }

    private fun buildDownloadHeaderVariants(
        rawHeaders: Map<String, String>,
        url: String,
    ): List<Map<String, String>> {
        fun normalize(base: Map<String, String>): MutableMap<String, String> {
            val out = linkedMapOf<String, String>()
            base.forEach { (k, v) ->
                val cleanK = k.trim()
                val cleanV = v.replace("\r", "").replace("\n", "").trim()
                if (cleanK.isNotEmpty() && cleanV.isNotEmpty()) {
                    out.keys.filter { it.equals(cleanK, ignoreCase = true) }.forEach { out.remove(it) }
                    out[cleanK] = cleanV
                }
            }
            out.keys.filter { it.equals("accept", ignoreCase = true) || it.equals("accept-encoding", ignoreCase = true) }
                .forEach { out.remove(it) }
            out["Accept"] = "*/*"
            out["Accept-Encoding"] = "identity"
            if (out.keys.none { it.equals("user-agent", ignoreCase = true) }) {
                out["User-Agent"] = NetworkStreamHostResolver.CHROME_UA
            }
            return out
        }

        val v1 = normalize(rawHeaders)

        val v2 = normalize(rawHeaders)
        v2.keys.filter { it.equals("origin", ignoreCase = true) }.forEach { v2.remove(it) }
        val existingReferer = v2.entries.firstOrNull { it.key.equals("referer", ignoreCase = true) }?.value
        val refererRoot = existingReferer?.let { StreamHostDetector.extractOrigin(it) }
            ?.takeIf { it.isNotBlank() }
            ?: StreamHostDetector.extractOrigin(url).takeIf { it.isNotBlank() }
        if (refererRoot != null) {
            v2.keys.filter { it.equals("referer", ignoreCase = true) }.forEach { v2.remove(it) }
            v2["Referer"] = "$refererRoot/"
        }

        val ua = v1.entries.firstOrNull { it.key.equals("user-agent", ignoreCase = true) }?.value
            ?: NetworkStreamHostResolver.CHROME_UA
        val v3 = linkedMapOf(
            "User-Agent" to ua,
            "Accept" to "*/*",
            "Accept-Encoding" to "identity",
        )

        return listOf(v1, v2, v3).distinct()
    }

    private fun fetchText(
        url: String,
        headers: Map<String, String>,
        allowPrivate: Boolean,
        onStatusCode: ((Int) -> Unit)? = null,
    ): String? {
        if (StreamSecurityGuard.inspectRequestUrl(url, blockPrivateNetwork = !allowPrivate).isBlocked) return null
        val reqBuilder = Request.Builder().url(url).get()
        headers.forEach { (k, v) -> reqBuilder.header(k, v) }
        return runCatching {
            httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                onStatusCode?.invoke(resp.code)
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

    private fun saveTasksMeta(context: Context, force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && now - lastMetaSaveMs < META_SAVE_THROTTLE_MS) return
        lastMetaSaveMs = now
        val snapshot = _downloads.value.filter { it.status != NetworkDownloadStatus.COMPLETED }
        synchronized(metaLock) {
            val arr = JSONArray()
            snapshot.forEach { item ->
                val headersObj = JSONObject()
                item.headers.forEach { (k, v) -> headersObj.put(k, v) }
                arr.put(
                    JSONObject().apply {
                        put("id", item.id)
                        put("title", item.title)
                        put("fileName", item.fileName)
                        put("sourceUrl", item.sourceUrl)
                        put("destination", item.destination.name)
                        put("status", item.status.name)
                        put("downloadedBytes", item.downloadedBytes)
                        put("totalBytes", item.totalBytes)
                        put("errorMessage", item.errorMessage.orEmpty())
                        put("isHls", item.isHls)
                        put("hlsSegmentIndex", item.hlsSegmentIndex)
                        put("hlsTotalSegments", item.hlsTotalSegments)
                        put("pageUrl", item.pageUrl)
                        put("directUrl", item.directUrl)
                        put("headers", headersObj)
                    },
                )
            }
            context.applicationContext
                .getSharedPreferences(DOWNLOAD_META_PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_TASKS_META, arr.toString())
                .apply()
        }
    }

    private fun readTasksMeta(context: Context): List<NetworkDownloadItem> = synchronized(metaLock) {
        val raw = context.applicationContext
            .getSharedPreferences(DOWNLOAD_META_PREFS, Context.MODE_PRIVATE)
            .getString(KEY_TASKS_META, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id").takeIf { it.isNotBlank() } ?: continue
                    val fileName = obj.optString("fileName").takeIf { it.isNotBlank() } ?: continue
                    val dest = runCatching { NetworkDownloadDestination.valueOf(obj.optString("destination")) }
                        .getOrDefault(NetworkDownloadDestination.IN_APP_CACHE)
                    val status = runCatching { NetworkDownloadStatus.valueOf(obj.optString("status")) }
                        .getOrDefault(NetworkDownloadStatus.PAUSED)
                    val headersMap = buildMap {
                        val hObj = obj.optJSONObject("headers")
                        if (hObj != null) {
                            val keys = hObj.keys()
                            while (keys.hasNext()) {
                                val k = keys.next()
                                val v = hObj.optString(k)
                                if (k.isNotBlank() && v.isNotBlank()) put(k, v)
                            }
                        }
                    }
                    add(
                        NetworkDownloadItem(
                            id = id,
                            title = obj.optString("title").ifBlank { fileName },
                            fileName = fileName,
                            sourceUrl = obj.optString("sourceUrl"),
                            destination = dest,
                            status = status,
                            downloadedBytes = obj.optLong("downloadedBytes", 0L).coerceAtLeast(0L),
                            totalBytes = obj.optLong("totalBytes", -1L),
                            errorMessage = obj.optString("errorMessage").takeIf { it.isNotBlank() },
                            isHls = obj.optBoolean("isHls", false),
                            hlsSegmentIndex = obj.optInt("hlsSegmentIndex", 0).coerceAtLeast(0),
                            hlsTotalSegments = obj.optInt("hlsTotalSegments", 0).coerceAtLeast(0),
                            pageUrl = obj.optString("pageUrl"),
                            directUrl = obj.optString("directUrl"),
                            headers = headersMap,
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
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
