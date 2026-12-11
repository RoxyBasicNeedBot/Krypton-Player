package dev.roxy.kryptonplayer.core.data.torrent

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.roxy.kryptonplayer.core.data.archive.ExtractedZipEntry
import dev.roxy.kryptonplayer.core.data.archive.SafeArchiveRules
import dev.roxy.kryptonplayer.core.data.archive.SafeZipExtractor
import dev.roxy.kryptonplayer.core.data.network.EdgeZipEntryDto
import dev.roxy.kryptonplayer.core.data.network.NetworkConfig
import dev.roxy.kryptonplayer.core.data.network.TorrentSearchApi
import dev.roxy.kryptonplayer.core.data.network.TorrentSearchItemDto
import dev.roxy.kryptonplayer.core.data.reporting.MediaDiagnosticsTracker
import dev.roxy.kryptonplayer.core.data.sandbox.TorrentSandbox
import dev.roxy.kryptonplayer.core.data.tdlib.TelegramStreamingProxy
import dev.roxy.kryptonplayer.core.database.dao.ExtractedMediaDao
import dev.roxy.kryptonplayer.core.database.entities.ExtractedMediaEntity
import dev.roxy.kryptonplayer.core.database.entities.ExtractedPackEntity
import dev.roxy.kryptonplayer.core.torrent.ExtractedFileCategory
import dev.roxy.kryptonplayer.core.torrent.TorrentPackMetadata
import dev.roxy.kryptonplayer.core.torrent.TorrentPrivacyConfig
import dev.roxy.kryptonplayer.core.torrent.TorrentStreamProvider
import dev.roxy.kryptonplayer.core.torrent.inferTorrentMimeType
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.URLDecoder
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

enum class NetworkFileKind { VIDEO, IMAGE, SUBTITLE, ARCHIVE, OTHER }

data class NetworkTorrentFileUi(
    val fileKey: String,
    val packId: String,
    val fileIndex: Int,
    val fileName: String,
    val relativePath: String,
    val size: Long,
    val formattedSize: String,
    val kind: NetworkFileKind,
    val mimeType: String,
    val infoHash: String?,
    val localCachePath: String?,
    val streamUri: String,
)

data class NetworkTorrentFileActionState(
    val fileKey: String,
    val progress: Float = 0f,
    val isWorking: Boolean = false,
    val isCached: Boolean = false,
    val cachedLocalPath: String? = null,
    val exportedDisplayPath: String? = null,
    val needsStoragePermission: Boolean = false,
    val errorMessage: String? = null,
)

sealed class NetworkTorrentUiState {
    object Idle : NetworkTorrentUiState()
    data class Resolving(
        val title: String,
        val detail: String,
        val progress: Float? = null,
    ) : NetworkTorrentUiState()
    data class Ready(
        val packId: String,
        val title: String,
        val sourceType: String,
        val infoHash: String?,
        val totalSize: Long,
        val formattedTotalSize: String,
        val files: List<NetworkTorrentFileUi>,
        val blockedUnsafeCount: Int = 0,
        val sandboxVerified: Boolean = true,
    ) : NetworkTorrentUiState()
    data class Error(val message: String) : NetworkTorrentUiState()
}

/**
 * Coordinates resolving magnet links, HTTP `.torrent`/`.zip`/`.cbz` URLs, picked local files,
 * and remote torrent search into an interactive sandboxed explorer backed by [TorrentStreamProvider],
 * [TorrentSandbox], [SafeZipExtractor], [ExtractedMediaDao], [TelegramStreamingProxy],
 * [TorrentSearchApi], and [LocalStorageMediaExporter].
 */
@Singleton
class NetworkTorrentBridge @Inject constructor(
    @ApplicationContext private val context: Context,
    private val torrentStreamProvider: TorrentStreamProvider,
    private val extractedMediaDao: ExtractedMediaDao,
    private val safeZipExtractor: SafeZipExtractor,
    private val telegramStreamingProxy: TelegramStreamingProxy,
    private val localStorageMediaExporter: LocalStorageMediaExporter,
    private val okHttpClient: OkHttpClient,
    private val torrentSearchApi: TorrentSearchApi,
) {
    companion object {
        @Volatile
        private var instance: NetworkTorrentBridge? = null

        fun getInstance(): NetworkTorrentBridge? = instance

        private const val TAG = "NetworkTorrentBridge"
        private const val SANDBOX_ROOT_DIR = "torrent_sandbox"
        private const val SANDBOX_PACKS_SUBDIR = "packs"
        private const val LEGACY_PACKS_ROOT_DIR = "network_packs"
        private const val SANDBOX_PREFS_NAME = "krypton_torrent_sandbox_prefs"
        private const val PREF_STRICT_ANONYMOUS = "strict_anonymous_mode"
        private const val PREF_INCLUDE_ADULT = "include_adult_search"

        private const val MAX_TORRENT_FILE_BYTES = 25L * 1024L * 1024L
        private const val MAX_SANDBOX_CACHE_BYTES = 2L * 1024L * 1024L * 1024L
        private const val MAX_NESTED_ZIP_DEPTH = 2
        private const val COPY_BUFFER_SIZE = 64 * 1024
        private const val PROGRESS_EMIT_INTERVAL_MS = 200L
        private const val SYNTHETIC_CHILD_INDEX_BASE = 1_000_000
        private const val SEARCH_CACHE_TTL_MS = 3L * 60L * 1000L
        private const val MAX_SEARCH_CACHE_ENTRIES = 24

        private val BTIH_REGEX = Regex("""xt=urn:btih:([a-zA-Z0-9]+)""", RegexOption.IGNORE_CASE)
    }

    private enum class SourceFormat {
        TORRENT,
        ZIP,
        UNKNOWN,
    }

    private data class CachedSearchEntry(
        val timestampMs: Long,
        val state: TorrentSearchUiState.Success,
    )

    private data class RecursiveZipResult(
        val entries: List<ExtractedZipEntry>,
        val blockedCount: Int,
        val blockedSamples: List<String>,
        val sandboxVerified: Boolean,
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val resolveLock = Any()
    private val resolveGeneration = AtomicLong(0L)
    private var resolveJob: Job? = null
    private val searchLock = Any()
    private var searchJob: Job? = null

    private val fileMutexes = ConcurrentHashMap<String, Mutex>()
    private val activeCacheKeys = ConcurrentHashMap.newKeySet<String>()
    private val activeExportKeys = ConcurrentHashMap.newKeySet<String>()
    private val fileJobs = ConcurrentHashMap<String, Job>()
    private val filePackIds = ConcurrentHashMap<String, String>()
    private val fileInfoHashes = ConcurrentHashMap<String, String>()
    private val searchCache = LinkedHashMap<String, CachedSearchEntry>(MAX_SEARCH_CACHE_ENTRIES, 0.75f, true)

    private val sandboxPrefs by lazy {
        context.getSharedPreferences(SANDBOX_PREFS_NAME, Context.MODE_PRIVATE)
    }

    private val downloadHttpClient: OkHttpClient by lazy {
        okHttpClient.newBuilder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .addInterceptor { chain ->
                val req = chain.request()
                if (!SafeArchiveRules.isSafePublicHttpUrl(req.url.toString())) {
                    throw IOException("Blocked unsafe or private network URL: ${req.url.host}")
                }
                chain.proceed(req)
            }
            .addNetworkInterceptor { chain ->
                val req = chain.request()
                if (!SafeArchiveRules.isSafePublicHttpUrl(req.url.toString())) {
                    throw IOException("Blocked unsafe redirect target: ${req.url.host}")
                }
                chain.proceed(req)
            }
            .build()
    }

    private val _uiState = MutableStateFlow<NetworkTorrentUiState>(NetworkTorrentUiState.Idle)
    val uiState: StateFlow<NetworkTorrentUiState> = _uiState.asStateFlow()

    private val _fileStates = MutableStateFlow<Map<String, NetworkTorrentFileActionState>>(emptyMap())
    val fileStates: StateFlow<Map<String, NetworkTorrentFileActionState>> = _fileStates.asStateFlow()

    private val _searchState = MutableStateFlow<TorrentSearchUiState>(TorrentSearchUiState.Idle)
    val searchState: StateFlow<TorrentSearchUiState> = _searchState.asStateFlow()

    private val _sandboxState = MutableStateFlow(loadInitialSandboxState())
    val sandboxState: StateFlow<SandboxPrivacyUiState> = _sandboxState.asStateFlow()

    init {
        instance = this
        val strictAnon = _sandboxState.value.strictAnonymousMode
        runCatching {
            torrentStreamProvider.configurePrivacy(
                TorrentPrivacyConfig(
                    sandboxEnabled = true,
                    strictAnonymousMode = strictAnon,
                    randomizePeerIdentity = true,
                ),
            )
        }
        scope.launch {
            refreshSandboxStatsInternal()
        }
    }

    fun openMagnetOrUrl(rawUrl: String) {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) {
            _uiState.value = NetworkTorrentUiState.Error("Enter a magnet link, .torrent URL, or .zip/.cbz URL.")
            return
        }

        if (trimmed.startsWith("content://", ignoreCase = true) ||
            trimmed.startsWith("file://", ignoreCase = true)
        ) {
            openPickedFile(Uri.parse(trimmed))
            return
        }

        TorrentSandbox.warm(context)
        val generation = startNewResolveSession()

        resolveJob = scope.launch {
            try {
                when {
                    trimmed.startsWith("magnet:", ignoreCase = true) -> {
                        resolveMagnet(trimmed, generation)
                    }
                    trimmed.startsWith("http://", ignoreCase = true) ||
                        trimmed.startsWith("https://", ignoreCase = true) -> {
                        resolveHttpUrl(trimmed, generation)
                    }
                    else -> {
                        emitErrorIfCurrent(
                            generation,
                            "Unsupported URL. Enter a magnet link or an http(s) .torrent / .zip / .cbz URL.",
                        )
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                emitErrorIfCurrent(generation, t.message ?: "Failed to open network source.")
            }
        }
    }

    fun openPickedFile(uri: Uri) {
        TorrentSandbox.warm(context)
        val generation = startNewResolveSession()
        val displayName = resolveDisplayName(uri) ?: "selected_file"
        emitResolvingIfCurrent(
            generation = generation,
            title = displayName,
            detail = "Copying file into isolated sandbox workspace...",
        )

        resolveJob = scope.launch {
            try {
                val packId = "picked_${sha256Hex(uri.toString()).take(24)}"
                val packDir = packDirFor(packId)
                val sourceDir = File(packDir, "source").apply { mkdirs() }
                val safeName = sanitizeFileName(displayName)
                val partFile = File(sourceDir, "$safeName.part")

                val contentMime = runCatching { context.contentResolver.getType(uri).orEmpty() }
                    .getOrDefault("")
                val preliminaryFormat = detectPreliminaryFormat(safeName, contentMime)

                val headBytes = copyPickedUriToPartFile(
                    uri = uri,
                    partFile = partFile,
                    enforceTorrentLimit = preliminaryFormat == SourceFormat.TORRENT,
                    generation = generation,
                    title = displayName,
                )

                val format = resolveFinalFormat(
                    fileName = safeName,
                    mimeType = contentMime,
                    headBytes = headBytes,
                )

                val finalSourceFile = finalizeSourcePartFile(partFile, sourceDir, safeName, format)
                handleSourceFile(
                    packId = packId,
                    sourceFile = finalSourceFile,
                    displayTitle = displayName,
                    format = format,
                    generation = generation,
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                emitErrorIfCurrent(generation, t.message ?: "Failed to open selected file.")
            }
        }
    }

    fun searchTorrents(
        query: String,
        category: TorrentSearchCategory = TorrentSearchCategory.ALL,
        sort: TorrentSearchSort = TorrentSearchSort.PEERS,
        includeAdult: Boolean = _sandboxState.value.includeAdultInSearch,
    ) {
        executeTorrentSearch(
            query = query.trim(),
            category = category,
            sort = sort,
            includeAdult = includeAdult,
        )
    }

    fun loadTrendingTorrents(category: TorrentSearchCategory = TorrentSearchCategory.ALL) {
        executeTorrentSearch(
            query = "",
            category = category,
            sort = TorrentSearchSort.PEERS,
            includeAdult = _sandboxState.value.includeAdultInSearch,
        )
    }

    fun clearSearchResults() {
        synchronized(searchLock) {
            searchJob?.cancel()
            searchJob = null
        }
        _searchState.value = TorrentSearchUiState.Idle
    }

    fun setStrictAnonymousMode(enabled: Boolean) {
        sandboxPrefs.edit().putBoolean(PREF_STRICT_ANONYMOUS, enabled).apply()
        _sandboxState.update { it.copy(strictAnonymousMode = enabled) }
        runCatching {
            torrentStreamProvider.configurePrivacy(
                TorrentPrivacyConfig(
                    sandboxEnabled = true,
                    strictAnonymousMode = enabled,
                    randomizePeerIdentity = true,
                ),
            )
        }
    }

    fun setIncludeAdultSearch(enabled: Boolean) {
        sandboxPrefs.edit().putBoolean(PREF_INCLUDE_ADULT, enabled).apply()
        _sandboxState.update { it.copy(includeAdultInSearch = enabled) }
        synchronized(searchLock) {
            searchCache.clear()
        }
    }

    fun refreshSandboxStats() {
        scope.launch {
            refreshSandboxStatsInternal()
        }
    }

    fun clearSandboxCache(): Long {
        clearExplorer()
        var reclaimed = 0L

        val sandboxDir = sandboxRootDir()
        if (sandboxDir.exists()) {
            reclaimed += calculateDirectorySize(sandboxDir)
            sandboxDir.deleteRecursively()
        }
        val legacyDir = File(context.filesDir, LEGACY_PACKS_ROOT_DIR)
        if (legacyDir.exists()) {
            reclaimed += calculateDirectorySize(legacyDir)
            legacyDir.deleteRecursively()
        }
        reclaimed += runCatching { torrentStreamProvider.purgeAllCache() }.getOrDefault(0L)

        _fileStates.value = emptyMap()
        _sandboxState.update {
            it.copy(
                sandboxCacheBytes = 0L,
                lastBlockedFilesCount = 0,
                lastBlockedSummary = "",
            )
        }
        TorrentSandbox.unbindIfIdle()
        return reclaimed.coerceAtLeast(0L)
    }

    fun resolveStreamUri(file: NetworkTorrentFileUi): String {
        val cachedFile = findExistingCachedFile(file)
        if (cachedFile != null) {
            return Uri.fromFile(cachedFile).toString()
        }
        val parsed = runCatching { Uri.parse(file.streamUri) }.getOrNull()
        if (parsed != null && (parsed.scheme.equals("http", ignoreCase = true) || parsed.scheme.equals("https", ignoreCase = true))) {
            return runCatching { telegramStreamingProxy.registerUri(parsed) }.getOrDefault(file.streamUri)
        }
        return file.streamUri
    }

    fun resolvePreviewImageUrl(file: NetworkTorrentFileUi): String? {
        if (file.kind != NetworkFileKind.IMAGE) return null
        val cachedFile = findExistingCachedFile(file)
        if (cachedFile != null) {
            return Uri.fromFile(cachedFile).toString()
        }
        if (file.streamUri.isBlank()) return null
        val uri = runCatching { Uri.parse(file.streamUri) }.getOrNull() ?: return null
        if (uri.scheme.equals("file", ignoreCase = true)) {
            val localFile = uri.path?.let(::File)
            return if (localFile != null && localFile.exists() && localFile.isFile) file.streamUri else null
        }
        if (uri.scheme.equals(TorrentUriParser.SCHEME, ignoreCase = true) ||
            uri.scheme.equals("tdlib", ignoreCase = true)
        ) {
            return file.streamUri
        }
        return runCatching { telegramStreamingProxy.registerUri(uri) }.getOrNull()
    }

    fun saveFileToAppCache(file: NetworkTorrentFileUi) {
        launchFileCacheJob(file)
    }

    fun extractAllArchivesInPack(packId: String) {
        val ready = (_uiState.value as? NetworkTorrentUiState.Ready)
            ?.takeIf { it.packId == packId }
            ?: return
        val archives = ready.files.filter {
            it.kind == NetworkFileKind.ARCHIVE && isZipOrCbzFileName(it.fileName)
        }
        if (archives.isEmpty()) return

        scope.launch {
            for (archive in archives) {
                currentCoroutineContext().ensureActive()
                launchFileCacheJob(archive)?.join()
            }
        }
    }

    private fun launchFileCacheJob(file: NetworkTorrentFileUi): Job? =
        launchTrackedFileJob("cache", activeCacheKeys, file) {
            runCacheAndExtractFile(file)
        }

    fun downloadFileToLocalStorage(file: NetworkTorrentFileUi) {
        launchTrackedFileJob("export", activeExportKeys, file) {
            runExportFileToStorage(file)
        }
    }

    private fun launchTrackedFileJob(
        opPrefix: String,
        activeKeys: MutableSet<String>,
        file: NetworkTorrentFileUi,
        block: suspend () -> Unit,
    ): Job? {
        if (!activeKeys.add(file.fileKey)) return null
        val trackingKey = "$opPrefix:${file.fileKey}"
        lateinit var job: Job
        job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                block()
            } finally {
                activeKeys.remove(file.fileKey)
                fileJobs.remove(trackingKey, job)
                filePackIds.remove(trackingKey)
                fileInfoHashes.remove(trackingKey)
            }
        }
        fileJobs[trackingKey] = job
        filePackIds[trackingKey] = file.packId
        file.infoHash?.takeIf { it.isNotBlank() }?.let { fileInfoHashes[trackingKey] = it }
        job.start()
        return job
    }

    private suspend fun runExportFileToStorage(file: NetworkTorrentFileUi) {
        val mutex = fileMutexes.computeIfAbsent(file.fileKey) { Mutex() }
        try {
            mutex.withLock {
                val existingCache = findExistingCachedFile(file)
                updateFileState(file.fileKey) { prev ->
                    prev.copy(
                        isWorking = true,
                        isCached = existingCache != null || prev.isCached,
                        cachedLocalPath = existingCache?.absolutePath ?: prev.cachedLocalPath,
                        needsStoragePermission = false,
                        errorMessage = null,
                    )
                }

                val cachedFile = existingCache ?: ensureFileDownloadedToAppCache(file)

                updateFileState(file.fileKey) { prev ->
                    prev.copy(
                        progress = 1f,
                        isWorking = true,
                        isCached = true,
                        cachedLocalPath = cachedFile.absolutePath,
                        needsStoragePermission = false,
                        errorMessage = null,
                    )
                }

                val exportResult = localStorageMediaExporter.exportToDeviceStorage(
                    sourceFile = cachedFile,
                    fileName = file.fileName,
                    mimeType = file.mimeType,
                    category = file.kind.name,
                )

                when (exportResult) {
                    is LocalExportResult.Success -> {
                        updateFileState(file.fileKey) { prev ->
                            prev.copy(
                                progress = 1f,
                                isWorking = false,
                                isCached = true,
                                cachedLocalPath = cachedFile.absolutePath,
                                exportedDisplayPath = exportResult.displayLocation,
                                needsStoragePermission = false,
                                errorMessage = null,
                            )
                        }
                    }
                    is LocalExportResult.NeedsPermission -> {
                        updateFileState(file.fileKey) { prev ->
                            prev.copy(
                                progress = 1f,
                                isWorking = false,
                                isCached = true,
                                cachedLocalPath = cachedFile.absolutePath,
                                needsStoragePermission = true,
                                errorMessage = null,
                            )
                        }
                    }
                    is LocalExportResult.Error -> {
                        updateFileState(file.fileKey) { prev ->
                            prev.copy(
                                progress = 1f,
                                isWorking = false,
                                isCached = true,
                                cachedLocalPath = cachedFile.absolutePath,
                                needsStoragePermission = false,
                                errorMessage = exportResult.message,
                            )
                        }
                    }
                }
            }
        } catch (ce: CancellationException) {
            updateFileState(file.fileKey) { prev -> prev.copy(isWorking = false) }
            throw ce
        } catch (t: Throwable) {
            updateFileState(file.fileKey) { prev ->
                prev.copy(
                    isWorking = false,
                    errorMessage = t.message ?: "Failed to export file to device storage.",
                )
            }
        }
    }

    fun cancelFileOperation(file: NetworkTorrentFileUi) {
        val cacheKey = "cache:${file.fileKey}"
        val exportKey = "export:${file.fileKey}"
        fileJobs.remove(cacheKey)?.cancel()
        fileJobs.remove(exportKey)?.cancel()
        activeCacheKeys.remove(file.fileKey)
        activeExportKeys.remove(file.fileKey)
        filePackIds.remove(cacheKey)
        filePackIds.remove(exportKey)
        fileInfoHashes.remove(cacheKey)
        fileInfoHashes.remove(exportKey)

        updateFileState(file.fileKey) { prev ->
            prev.copy(isWorking = false, errorMessage = null)
        }

        val infoHash = file.infoHash?.takeIf { it.isNotBlank() }
        if (infoHash != null && !fileInfoHashes.containsValue(infoHash)) {
            runCatching { torrentStreamProvider.pauseOrCancel(infoHash, deleteFiles = false) }
        }
    }

    fun clearExplorer() {
        val previousReady = _uiState.value as? NetworkTorrentUiState.Ready
        synchronized(resolveLock) {
            resolveGeneration.incrementAndGet()
            resolveJob?.cancel()
            resolveJob = null
        }

        fileJobs.values.toList().forEach { it.cancel() }
        fileJobs.clear()
        activeCacheKeys.clear()
        activeExportKeys.clear()
        filePackIds.clear()
        fileInfoHashes.clear()

        val activeHash = previousReady?.infoHash?.takeIf { it.isNotBlank() }
        if (activeHash != null) {
            runCatching { torrentStreamProvider.releaseHandle(activeHash, deleteFiles = false) }
        }

        _uiState.value = NetworkTorrentUiState.Idle
        TorrentSandbox.unbindIfIdle()
    }

    private suspend fun runCacheAndExtractFile(file: NetworkTorrentFileUi) {
        val mutex = fileMutexes.computeIfAbsent(file.fileKey) { Mutex() }
        try {
            mutex.withLock {
                updateFileState(file.fileKey) { prev ->
                    prev.copy(
                        isWorking = true,
                        errorMessage = null,
                    )
                }

                val cachedFile = ensureFileDownloadedToAppCache(file)

                if (file.kind == NetworkFileKind.ARCHIVE && isZipOrCbzFileName(file.fileName)) {
                    updateFileState(file.fileKey) { prev ->
                        prev.copy(
                            isWorking = true,
                            isCached = true,
                            cachedLocalPath = cachedFile.absolutePath,
                            progress = 1f,
                            errorMessage = null,
                        )
                    }
                    extractZipEntryAndMerge(file, cachedFile)
                }

                updateFileState(file.fileKey) { prev ->
                    prev.copy(
                        progress = 1f,
                        isWorking = false,
                        isCached = true,
                        cachedLocalPath = cachedFile.absolutePath,
                        errorMessage = null,
                    )
                }
            }
        } catch (ce: CancellationException) {
            updateFileState(file.fileKey) { prev -> prev.copy(isWorking = false) }
            throw ce
        } catch (t: Throwable) {
            updateFileState(file.fileKey) { prev ->
                prev.copy(
                    isWorking = false,
                    errorMessage = t.message ?: "Failed to cache file.",
                )
            }
        }
    }

    private fun executeTorrentSearch(
        query: String,
        category: TorrentSearchCategory,
        sort: TorrentSearchSort,
        includeAdult: Boolean,
    ) {
        val effectiveAdult = includeAdult || category == TorrentSearchCategory.XXX
        val cacheKey = "${query.lowercase(Locale.US)}|${category.apiValue}|${sort.apiValue}|$effectiveAdult"
        val now = System.currentTimeMillis()
        val cachedState = synchronized(searchLock) {
            searchCache[cacheKey]?.takeIf { now - it.timestampMs <= SEARCH_CACHE_TTL_MS }?.state
        }

        synchronized(searchLock) {
            searchJob?.cancel()
            searchJob = null
        }

        if (cachedState != null) {
            _searchState.value = cachedState.copy(fromCache = true)
            return
        }

        _searchState.value = TorrentSearchUiState.Loading(query = query, category = category)
        val launchedJob = scope.launch {
            try {
                val response = torrentSearchApi.searchTorrents(
                    query = query,
                    category = category.apiValue,
                    sort = sort.apiValue,
                    includeXxx = if (effectiveAdult) "1" else "0",
                    limit = 50,
                )
                currentCoroutineContext().ensureActive()

                val rawItems = response.results.orEmpty()
                if (!response.ok && rawItems.isEmpty()) {
                    _searchState.value = TorrentSearchUiState.Error(
                        response.error?.takeIf { it.isNotBlank() } ?: "Torrent search failed.",
                    )
                    return@launch
                }

                val mappedResults = rawItems.mapNotNull { dto ->
                    mapSearchResult(dto, effectiveAdult)
                }

                val successState = TorrentSearchUiState.Success(
                    query = response.query?.takeIf { it.isNotBlank() } ?: query,
                    results = mappedResults,
                    blockedUnsafeCount = response.blockedUnsafeCount,
                    providersSucceeded = response.providersSucceeded.orEmpty(),
                    fromCache = false,
                )
                synchronized(searchLock) {
                    if (searchCache.size >= MAX_SEARCH_CACHE_ENTRIES) {
                        val oldestKey = searchCache.entries.firstOrNull()?.key
                        if (oldestKey != null) searchCache.remove(oldestKey)
                    }
                    searchCache[cacheKey] = CachedSearchEntry(
                        timestampMs = System.currentTimeMillis(),
                        state = successState,
                    )
                }
                _searchState.value = successState
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _searchState.value = TorrentSearchUiState.Error(
                    t.message ?: "Unable to search torrents right now.",
                )
            }
        }
        synchronized(searchLock) {
            searchJob = launchedJob
        }
    }

    private fun mapSearchResult(
        dto: TorrentSearchItemDto,
        allowAdult: Boolean,
    ): TorrentSearchResultUi? {
        if (!allowAdult && dto.isAdult) return null
        val magnet = dto.magnetUri.orEmpty().trim()
        val torrentUrl = dto.torrentUrl?.trim()?.takeIf {
            it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true)
        }
        if (magnet.isEmpty() && torrentUrl == null) return null

        val posterUrl = dto.posterUrl?.trim()?.takeIf {
            it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true)
        }
        val sizeBytes = dto.sizeBytes.coerceAtLeast(0L)
        val formattedSize = dto.formattedSize?.takeIf { it.isNotBlank() } ?: formatByteSize(sizeBytes)
        val ageLabel = dto.ageLabel?.takeIf { it.isNotBlank() } ?: formatRelativeAge(dto.publishedUnix)

        return TorrentSearchResultUi(
            infoHash = dto.infoHash.orEmpty().trim(),
            title = dto.title?.takeIf { it.isNotBlank() } ?: "Untitled Torrent",
            magnetUri = magnet,
            torrentUrl = torrentUrl,
            sizeBytes = sizeBytes,
            formattedSize = formattedSize,
            seeders = dto.seeders.coerceAtLeast(0),
            leechers = dto.leechers.coerceAtLeast(0),
            peers = dto.peers.coerceAtLeast(0),
            healthScore = dto.healthScore.coerceIn(0, 100),
            category = dto.category?.takeIf { it.isNotBlank() } ?: "all",
            isAdult = dto.isAdult,
            sources = dto.sources.orEmpty(),
            publishedUnix = dto.publishedUnix.coerceAtLeast(0L),
            ageLabel = ageLabel,
            posterUrl = posterUrl,
            quality = dto.quality?.takeIf { it.isNotBlank() },
            safetyVerified = dto.safetyVerified,
        )
    }

    private fun startNewResolveSession(): Long = synchronized(resolveLock) {
        val nextGeneration = resolveGeneration.incrementAndGet()
        resolveJob?.cancel()
        resolveJob = null
        nextGeneration
    }

    private suspend fun resolveMagnet(magnetUri: String, generation: Long) {
        if (!magnetUri.startsWith("magnet:?", ignoreCase = true) ||
            !magnetUri.contains("xt=", ignoreCase = true)
        ) {
            emitErrorIfCurrent(generation, "Invalid magnet link: missing xt info-hash parameter.")
            return
        }

        val displayName = runCatching { Uri.parse(magnetUri).getQueryParameter("dn") }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
        val btihHint = BTIH_REGEX.find(magnetUri)?.groupValues?.getOrNull(1)?.take(12)

        emitResolvingIfCurrent(
            generation = generation,
            title = displayName ?: "Magnet ${btihHint.orEmpty()}".trim(),
            detail = "Connecting to DHT & trackers to resolve torrent metadata...",
        )

        val metadata = torrentStreamProvider.resolveMetadataFromMagnet(magnetUri)
        currentCoroutineContext().ensureActive()
        if (metadata == null) {
            emitErrorIfCurrent(generation, "Timed out or failed to resolve magnet metadata.")
            return
        }
        if (metadata.files.isEmpty()) {
            emitErrorIfCurrent(generation, "Torrent metadata contains no files.")
            return
        }

        val packId = "magnet_${metadata.infoHash.lowercase(Locale.ROOT)}"
        persistAndEmitTorrentMetadata(
            packId = packId,
            sourceType = ExtractedPackEntity.SOURCE_MAGNET,
            sourceUri = magnetUri,
            fallbackTitle = displayName ?: metadata.name,
            metadata = metadata,
            generation = generation,
        )
    }

    private suspend fun resolveHttpUrl(rawUrl: String, generation: Long) {
        if (!SafeArchiveRules.isSafePublicHttpUrl(rawUrl)) {
            emitErrorIfCurrent(generation, "Blocked unsafe, local, or private network URL.")
            return
        }

        val httpUrl = rawUrl.toHttpUrlOrNull()
        if (httpUrl == null) {
            emitErrorIfCurrent(generation, "Invalid HTTP/HTTPS URL.")
            return
        }

        val urlGuess = httpUrl.pathSegments.lastOrNull { it.isNotBlank() } ?: httpUrl.host
        val lowerRaw = rawUrl.substringBefore('?').lowercase(Locale.US)
        if (!lowerRaw.endsWith(".torrent")) {
            val handledViaEdgeZip = tryResolveRemoteZipViaEdge(
                rawUrl = rawUrl,
                fallbackTitle = urlGuess,
                generation = generation,
            )
            if (handledViaEdgeZip) return
        }

        emitResolvingIfCurrent(
            generation = generation,
            title = urlGuess,
            detail = "Downloading from ${httpUrl.host}...",
        )

        val packId = "net_${sha256Hex(rawUrl).take(24)}"
        val sourceDir = File(packDirFor(packId), "source").apply { mkdirs() }
        val request = Request.Builder().url(httpUrl).get().build()
        val call = downloadHttpClient.newCall(request)
        val cancelHandle = coroutineContext[Job]?.invokeOnCompletion { cause ->
            if (cause != null) call.cancel()
        }

        val downloadedFile: File
        val resolvedTitle: String
        val detectedFormat: SourceFormat

        try {
            call.execute().use { response ->
                currentCoroutineContext().ensureActive()
                if (!SafeArchiveRules.isSafePublicHttpUrl(response.request.url.toString())) {
                    throw IOException("Blocked unsafe redirect target: ${response.request.url.host}")
                }
                if (!response.isSuccessful) {
                    throw IOException("HTTP ${response.code} ${response.message}".trim())
                }

                val contentType = response.header("Content-Type").orEmpty()
                if (contentType.contains("text/html", ignoreCase = true)) {
                    throw IOException("URL returned an HTML webpage instead of a .torrent or .zip/.cbz file.")
                }

                val dispositionName = parseContentDispositionFileName(response.header("Content-Disposition"))
                val rawName = dispositionName
                    ?: httpUrl.pathSegments.lastOrNull { it.isNotBlank() }
                    ?: "payload"
                val safeName = sanitizeFileName(rawName)
                resolvedTitle = rawName

                val body = response.body ?: throw IOException("Server returned an empty response body.")
                val contentLength = body.contentLength()
                val preliminaryFormat = detectPreliminaryFormat(safeName, contentType)

                if (preliminaryFormat == SourceFormat.TORRENT && contentLength > MAX_TORRENT_FILE_BYTES) {
                    throw IOException("Torrent file exceeds the 25 MB limit.")
                }

                val partFile = File(sourceDir, "$safeName.part")
                val headBytes = writeHttpBodyToPartFile(
                    inputStream = body.byteStream(),
                    partFile = partFile,
                    contentLength = contentLength,
                    enforceTorrentLimit = preliminaryFormat == SourceFormat.TORRENT,
                    isExplicitZip = preliminaryFormat == SourceFormat.ZIP,
                    generation = generation,
                    title = resolvedTitle,
                )

                detectedFormat = resolveFinalFormat(
                    fileName = safeName,
                    mimeType = contentType,
                    headBytes = headBytes,
                )
                if (detectedFormat == SourceFormat.TORRENT && partFile.length() > MAX_TORRENT_FILE_BYTES) {
                    runCatching { partFile.delete() }
                    throw IOException("Torrent file exceeds the 25 MB limit.")
                }

                downloadedFile = finalizeSourcePartFile(partFile, sourceDir, safeName, detectedFormat)
            }
        } finally {
            cancelHandle?.dispose()
        }

        handleSourceFile(
            packId = packId,
            sourceFile = downloadedFile,
            displayTitle = resolvedTitle,
            format = detectedFormat,
            generation = generation,
        )
    }

    private suspend fun tryResolveRemoteZipViaEdge(
        rawUrl: String,
        fallbackTitle: String,
        generation: Long,
    ): Boolean {
        emitResolvingIfCurrent(
            generation = generation,
            title = fallbackTitle,
            detail = "Inspecting archive contents at Cloudflare Edge...",
        )

        val response = runCatching {
            torrentSearchApi.inspectRemoteZip(rawUrl)
        }.getOrNull() ?: return false
        currentCoroutineContext().ensureActive()

        val entries = response.entries.orEmpty()
        if (!response.ok || !response.supportsRangeStream || entries.isEmpty()) {
            return false
        }

        val packId = "edgezip_${sha256Hex(rawUrl).take(24)}"
        val now = System.currentTimeMillis()
        val existingPack = extractedMediaDao.getPack(packId)
        val existingMediaByKey = extractedMediaDao.getMediaForPack(packId)
            .associateBy { it.mediaKey }

        val uiFiles = ArrayList<NetworkTorrentFileUi>(entries.size)
        val dbEntities = ArrayList<ExtractedMediaEntity>(entries.size)
        val hydratedStates = HashMap<String, NetworkTorrentFileActionState>()
        var totalSize = 0L

        for (entry in entries) {
            currentCoroutineContext().ensureActive()
            val relPath = (entry.relativePath ?: entry.name ?: "entry_${entry.index}").replace('\\', '/')
            if (SafeArchiveRules.isMetadataJunkPath(relPath) || SafeArchiveRules.isSuspiciousEntryPath(relPath)) {
                continue
            }

            val fileName = entry.name?.takeIf { it.isNotBlank() }
                ?: relPath.substringAfterLast('/')
            val kind = mapZipCategory(entry.category ?: SafeZipExtractor.classifyFile(fileName))
            val mimeType = entry.mimeType?.takeIf { it.isNotBlank() && it != "application/octet-stream" }
                ?: resolveMimeType(fileName)
            val edgeStreamUri = buildEdgeZipStreamUrl(rawUrl, entry)
            val fileKey = ExtractedMediaEntity.createMediaKey(packId, entry.index)

            val diskCache = resolveExistingDiskFile(
                packId = packId,
                fileIndex = entry.index,
                fileName = fileName,
                expectedSize = entry.size,
                recordedLocalPath = existingMediaByKey[fileKey]?.localPath,
            )
            val localPath = diskCache?.absolutePath
            val dbUri = diskCache?.let { Uri.fromFile(it).toString() } ?: edgeStreamUri
            totalSize += entry.size.coerceAtLeast(0L)

            uiFiles.add(
                NetworkTorrentFileUi(
                    fileKey = fileKey,
                    packId = packId,
                    fileIndex = entry.index,
                    fileName = fileName,
                    relativePath = relPath,
                    size = entry.size,
                    formattedSize = formatByteSize(entry.size),
                    kind = kind,
                    mimeType = mimeType,
                    infoHash = null,
                    localCachePath = localPath,
                    streamUri = edgeStreamUri,
                ),
            )

            dbEntities.add(
                ExtractedMediaEntity(
                    mediaKey = fileKey,
                    packId = packId,
                    fileIndex = entry.index,
                    fileName = fileName,
                    relativePath = relPath,
                    localPath = localPath,
                    streamUri = dbUri,
                    size = entry.size,
                    category = kind.name,
                    mimeType = mimeType,
                    isDownloaded = diskCache != null,
                    createdAt = existingMediaByKey[fileKey]?.createdAt ?: now,
                ),
            )

            if (diskCache != null) {
                hydratedStates[fileKey] = NetworkTorrentFileActionState(
                    fileKey = fileKey,
                    progress = 1f,
                    isWorking = false,
                    isCached = true,
                    cachedLocalPath = diskCache.absolutePath,
                )
            }
        }

        if (uiFiles.isEmpty()) {
            return false
        }

        val blockedCount = response.blockedUnsafeCount.coerceAtLeast(0)
        if (blockedCount > 0) {
            recordSandboxBlock(
                blockedCount = blockedCount,
                samples = listOf("Blocked $blockedCount unsafe file(s) at Cloudflare Edge"),
                isolatedVerified = true,
            )
        }

        val resolvedTitle = response.title?.takeIf { it.isNotBlank() } ?: fallbackTitle
        val packTotal = response.totalSize.takeIf { it > 0L } ?: totalSize
        val packEntity = ExtractedPackEntity(
            packId = packId,
            sourceType = ExtractedPackEntity.SOURCE_ZIP,
            sourceUri = rawUrl,
            infoHash = null,
            title = resolvedTitle,
            totalSize = packTotal,
            status = ExtractedPackEntity.STATUS_READY,
            progress = 1f,
            errorMessage = null,
            createdAt = existingPack?.createdAt ?: now,
            updatedAt = now,
        )

        extractedMediaDao.deleteMediaForPack(packId)
        extractedMediaDao.upsertMediaItems(dbEntities)
        extractedMediaDao.upsertPack(packEntity)

        if (hydratedStates.isNotEmpty()) {
            _fileStates.update { current ->
                val merged = current.toMutableMap()
                for ((key, hydrated) in hydratedStates) {
                    val existing = merged[key]
                    if (existing == null || (!existing.isWorking && !existing.isCached)) {
                        merged[key] = hydrated.copy(exportedDisplayPath = existing?.exportedDisplayPath)
                    }
                }
                merged
            }
        }

        trimSandboxCacheIfNeeded(excludePackId = packId)
        if (resolveGeneration.get() == generation) {
            MediaDiagnosticsTracker.updatePackStatus("Ready")
            MediaDiagnosticsTracker.recordPackEvent(
                "SUCCESS",
                TAG,
                "Edge ZIP ready title=$resolvedTitle files=${uiFiles.size} blocked=$blockedCount",
            )
            _uiState.value = NetworkTorrentUiState.Ready(
                packId = packId,
                title = resolvedTitle,
                sourceType = ExtractedPackEntity.SOURCE_ZIP,
                infoHash = null,
                totalSize = packTotal,
                formattedTotalSize = formatByteSize(packTotal),
                files = uiFiles,
                blockedUnsafeCount = blockedCount,
                sandboxVerified = true,
            )
        }
        return true
    }

    private fun buildEdgeZipStreamUrl(archiveUrl: String, entry: EdgeZipEntryDto): String {
        val cleanName = entry.name?.takeIf { it.isNotBlank() } ?: "entry_${entry.index}"
        return "${NetworkConfig.BASE_URL}api/edge/zip/stream?url=${Uri.encode(archiveUrl)}&index=${entry.index}&name=${Uri.encode(cleanName)}"
    }

    private suspend fun handleSourceFile(
        packId: String,
        sourceFile: File,
        displayTitle: String,
        format: SourceFormat,
        generation: Long,
    ) {
        currentCoroutineContext().ensureActive()

        emitResolvingIfCurrent(
            generation = generation,
            title = displayTitle,
            detail = "Inspecting payload in isolated sandbox...",
        )

        val payloadVerdict = TorrentSandbox.inspectPayload(context, sourceFile)
        currentCoroutineContext().ensureActive()
        if (!payloadVerdict.isSafe) {
            runCatching { sourceFile.delete() }
            recordSandboxBlock(
                blockedCount = 1,
                samples = listOf(payloadVerdict.reason ?: "Blocked ${payloadVerdict.detectedKind} payload"),
                isolatedVerified = payloadVerdict.isolatedProcessUsed,
            )
            emitErrorIfCurrent(
                generation,
                "Blocked unsafe payload (${payloadVerdict.detectedKind}): ${payloadVerdict.reason ?: "Security policy violation"}",
            )
            return
        }

        val verifiedFormat = when {
            payloadVerdict.detectedKind == "ZIP" -> SourceFormat.ZIP
            payloadVerdict.detectedKind == "TORRENT" -> SourceFormat.TORRENT
            format == SourceFormat.TORRENT -> {
                runCatching { sourceFile.delete() }
                emitErrorIfCurrent(generation, "Invalid .torrent payload (${payloadVerdict.detectedKind}).")
                return
            }
            else -> format
        }

        when (verifiedFormat) {
            SourceFormat.TORRENT -> {
                if (sourceFile.length() > MAX_TORRENT_FILE_BYTES) {
                    emitErrorIfCurrent(generation, "Torrent file exceeds the 25 MB limit.")
                    return
                }
                emitResolvingIfCurrent(
                    generation = generation,
                    title = displayTitle,
                    detail = "Parsing .torrent metadata...",
                )
                val metadata = torrentStreamProvider.resolveMetadataFromTorrentFile(sourceFile.absolutePath)
                currentCoroutineContext().ensureActive()
                if (metadata == null) {
                    emitErrorIfCurrent(generation, "Failed to parse .torrent metadata.")
                    return
                }
                if (metadata.files.isEmpty()) {
                    emitErrorIfCurrent(generation, "Torrent file contains no files.")
                    return
                }
                persistAndEmitTorrentMetadata(
                    packId = packId,
                    sourceType = ExtractedPackEntity.SOURCE_TORRENT,
                    sourceUri = sourceFile.absolutePath,
                    fallbackTitle = stripArchiveExtension(displayTitle, ".torrent").ifBlank { metadata.name },
                    metadata = metadata,
                    generation = generation,
                )
            }

            SourceFormat.ZIP -> {
                val extractDir = File(packDirFor(packId), "extracted")
                if (extractDir.exists()) {
                    extractDir.deleteRecursively()
                }
                extractDir.mkdirs()

                var lastProgressAt = 0L
                emitResolvingIfCurrent(
                    generation = generation,
                    title = displayTitle,
                    detail = "Scanning & extracting archive in sandbox...",
                )

                val zipResult = extractArchiveRecursively(
                    zipFile = sourceFile,
                    destDir = extractDir,
                    prefix = "",
                    depth = 0,
                    deleteNestedZipAfterExtract = false,
                ) { currentName, entriesProcessed ->
                    val now = System.currentTimeMillis()
                    if (now - lastProgressAt >= PROGRESS_EMIT_INTERVAL_MS) {
                        lastProgressAt = now
                        emitResolvingIfCurrent(
                            generation = generation,
                            title = displayTitle,
                            detail = "Extracting $currentName ($entriesProcessed files)",
                        )
                    }
                }
                currentCoroutineContext().ensureActive()

                if (zipResult.blockedCount > 0) {
                    recordSandboxBlock(
                        blockedCount = zipResult.blockedCount,
                        samples = zipResult.blockedSamples,
                        isolatedVerified = zipResult.sandboxVerified,
                    )
                } else {
                    _sandboxState.update { it.copy(isolatedProcessVerified = zipResult.sandboxVerified) }
                }

                if (zipResult.entries.isEmpty()) {
                    emitErrorIfCurrent(
                        generation,
                        if (zipResult.blockedCount > 0) {
                            "Archive contained only unsafe/blocked entries."
                        } else {
                            "Archive contains no extractable media or files."
                        },
                    )
                    return
                }

                persistAndEmitZipEntries(
                    packId = packId,
                    title = stripArchiveExtension(stripArchiveExtension(displayTitle, ".zip"), ".cbz")
                        .ifBlank { displayTitle },
                    extractDir = extractDir,
                    entries = zipResult.entries,
                    blockedUnsafeCount = zipResult.blockedCount,
                    sandboxVerified = zipResult.sandboxVerified,
                    generation = generation,
                )
            }

            SourceFormat.UNKNOWN -> {
                runCatching { sourceFile.delete() }
                emitErrorIfCurrent(
                    generation,
                    "Unsupported file type. Expected a .torrent file or .zip / .cbz archive.",
                )
            }
        }
    }

    private suspend fun extractArchiveRecursively(
        zipFile: File,
        destDir: File,
        prefix: String,
        depth: Int,
        deleteNestedZipAfterExtract: Boolean,
        onProgress: ((currentEntryName: String, entriesProcessed: Int) -> Unit)? = null,
    ): RecursiveZipResult {
        currentCoroutineContext().ensureActive()
        val inspection = TorrentSandbox.inspectZip(context, zipFile)
        currentCoroutineContext().ensureActive()

        if (!inspection.ok) {
            recordSandboxBlock(
                blockedCount = maxOf(1, inspection.blockedCount),
                samples = inspection.blockedReasons.ifEmpty {
                    listOf(inspection.error ?: "Blocked unsafe archive")
                },
                isolatedVerified = inspection.isolatedProcessUsed,
            )
            throw SecurityException(inspection.error ?: "Archive rejected by isolated sandbox")
        }

        val report = safeZipExtractor.extractSafely(
            zipFile = zipFile,
            destDir = destDir,
            recursionDepth = depth,
        ) { prog ->
            onProgress?.invoke(prog.currentEntryName, prog.entriesProcessed)
        }

        if (deleteNestedZipAfterExtract) {
            runCatching { zipFile.delete() }
        }

        val collected = ArrayList<ExtractedZipEntry>(report.extracted.size)
        val blockedSamples = (inspection.blockedReasons + report.blockedEntries).distinct().toMutableList()
        var blockedCount = maxOf(inspection.blockedCount, report.blockedEntries.size)
        var sandboxVerified = inspection.isolatedProcessUsed
        val nestedCounter = AtomicInteger(0)

        for (entry in report.extracted) {
            currentCoroutineContext().ensureActive()
            if (SafeArchiveRules.isMetadataJunkPath(entry.relativePath)) {
                runCatching { entry.file.delete() }
                continue
            }

            val fullRelPath = if (prefix.isBlank()) {
                entry.relativePath
            } else {
                "$prefix/${entry.relativePath}"
            }

            if (entry.category == SafeZipExtractor.CATEGORY_ARCHIVE &&
                isZipOrCbzFileName(entry.file.name) &&
                depth < MAX_NESTED_ZIP_DEPTH
            ) {
                val nestedDir = File(
                    entry.file.parentFile ?: destDir,
                    "${entry.file.nameWithoutExtension}_unzipped_${nestedCounter.incrementAndGet()}",
                )
                val nestedPrefix = fullRelPath.substringBeforeLast('.')
                val nestedResult = runCatching {
                    extractArchiveRecursively(
                        zipFile = entry.file,
                        destDir = nestedDir,
                        prefix = nestedPrefix,
                        depth = depth + 1,
                        deleteNestedZipAfterExtract = true,
                        onProgress = onProgress,
                    )
                }
                nestedResult.onSuccess { nested ->
                    collected.addAll(nested.entries)
                    blockedCount += nested.blockedCount
                    blockedSamples.addAll(nested.blockedSamples)
                    sandboxVerified = sandboxVerified && nested.sandboxVerified
                }.onFailure { err ->
                    if (err is CancellationException) throw err
                    if (err is SecurityException) {
                        runCatching { entry.file.delete() }
                        blockedCount++
                        blockedSamples.add("$fullRelPath (${err.message ?: "blocked nested archive"})")
                    } else {
                        Log.w(TAG, "Nested archive extract skipped for $fullRelPath: ${err.message}")
                        collected.add(entry.copy(relativePath = fullRelPath))
                    }
                }
                continue
            }

            collected.add(entry.copy(relativePath = fullRelPath))
        }

        return RecursiveZipResult(
            entries = collected,
            blockedCount = blockedCount,
            blockedSamples = blockedSamples.distinct(),
            sandboxVerified = sandboxVerified,
        )
    }

    private suspend fun persistAndEmitTorrentMetadata(
        packId: String,
        sourceType: String,
        sourceUri: String,
        fallbackTitle: String,
        metadata: TorrentPackMetadata,
        generation: Long,
    ) {
        val now = System.currentTimeMillis()
        val existingPack = extractedMediaDao.getPack(packId)
        val existingMediaList = extractedMediaDao.getMediaForPack(packId)
        val existingMediaByKey = existingMediaList.associateBy { it.mediaKey }

        // Preserve previously extracted synthetic ZIP/CBZ child entries whose files still exist on disk.
        val preservedChildren = existingMediaList.filter { item ->
            item.fileIndex >= SYNTHETIC_CHILD_INDEX_BASE &&
                !item.localPath.isNullOrBlank() &&
                File(item.localPath!!).let { it.exists() && it.isFile && it.length() > 0L }
        }

        val uiFiles = ArrayList<NetworkTorrentFileUi>(metadata.files.size + preservedChildren.size)
        val dbEntities = ArrayList<ExtractedMediaEntity>(metadata.files.size + preservedChildren.size)
        val hydratedStates = HashMap<String, NetworkTorrentFileActionState>()
        var blockedUnsafeCount = 0
        val blockedSamples = mutableListOf<String>()

        for (file in metadata.files) {
            currentCoroutineContext().ensureActive()
            if (SafeArchiveRules.isMetadataJunkPath(file.relativePath)) {
                continue
            }
            if (SafeArchiveRules.isSuspiciousEntryPath(file.relativePath)) {
                blockedUnsafeCount++
                if (blockedSamples.size < 25) {
                    blockedSamples.add(file.relativePath)
                }
                continue
            }

            val fileKey = ExtractedMediaEntity.createMediaKey(packId, file.fileIndex)
            val kind = mapTorrentCategory(file.category)
            val mimeType = resolveMimeType(file.fileName)
            val torrentStreamUri = TorrentUriParser.buildStreamUri(
                infoHash = metadata.infoHash,
                fileIndex = file.fileIndex,
                fileName = file.fileName,
                fileSize = file.size,
            )

            val diskCache = resolveExistingDiskFile(
                packId = packId,
                fileIndex = file.fileIndex,
                fileName = file.fileName,
                expectedSize = file.size,
                recordedLocalPath = existingMediaByKey[fileKey]?.localPath,
            )
            val localPath = diskCache?.absolutePath
            val dbStreamUri = if (diskCache != null) {
                Uri.fromFile(diskCache).toString()
            } else {
                torrentStreamUri
            }

            val uiItem = NetworkTorrentFileUi(
                fileKey = fileKey,
                packId = packId,
                fileIndex = file.fileIndex,
                fileName = file.fileName,
                relativePath = file.relativePath,
                size = file.size,
                formattedSize = formatByteSize(file.size),
                kind = kind,
                mimeType = mimeType,
                infoHash = metadata.infoHash,
                localCachePath = localPath,
                streamUri = torrentStreamUri,
            )

            dbEntities.add(
                ExtractedMediaEntity(
                    mediaKey = fileKey,
                    packId = packId,
                    fileIndex = file.fileIndex,
                    fileName = file.fileName,
                    relativePath = file.relativePath,
                    localPath = localPath,
                    streamUri = dbStreamUri,
                    size = file.size,
                    category = kind.name,
                    mimeType = mimeType,
                    isDownloaded = diskCache != null,
                    createdAt = existingMediaByKey[fileKey]?.createdAt ?: now,
                ),
            )

            if (diskCache != null) {
                hydratedStates[fileKey] = NetworkTorrentFileActionState(
                    fileKey = fileKey,
                    progress = 1f,
                    isWorking = false,
                    isCached = true,
                    cachedLocalPath = diskCache.absolutePath,
                )
            }

            // Replace an extracted parent archive in UI list with its preserved disk children if present.
            val matchingChildren = if (kind == NetworkFileKind.ARCHIVE && isZipOrCbzFileName(file.fileName)) {
                val archivePrefix = file.relativePath.replace('\\', '/').substringBeforeLast('.').trim('/')
                if (archivePrefix.isNotBlank()) {
                    preservedChildren.filter { child ->
                        child.relativePath.replace('\\', '/').startsWith("$archivePrefix/", ignoreCase = true)
                    }
                } else {
                    emptyList()
                }
            } else {
                emptyList()
            }

            if (matchingChildren.isNotEmpty()) {
                for (child in matchingChildren) {
                    uiFiles.add(entityToUiFile(child))
                }
            } else {
                uiFiles.add(uiItem)
            }
        }

        if (preservedChildren.isNotEmpty()) {
            val addedChildKeys = uiFiles.mapTo(HashSet()) { it.fileKey }
            val existingDbKeys = dbEntities.mapTo(HashSet()) { it.mediaKey }
            for (child in preservedChildren) {
                if (child.mediaKey !in existingDbKeys) {
                    dbEntities.add(child)
                    existingDbKeys.add(child.mediaKey)
                }
                if (child.mediaKey !in addedChildKeys) {
                    uiFiles.add(entityToUiFile(child))
                    addedChildKeys.add(child.mediaKey)
                }
                val childLocalPath = child.localPath
                if (!childLocalPath.isNullOrBlank()) {
                    hydratedStates[child.mediaKey] = NetworkTorrentFileActionState(
                        fileKey = child.mediaKey,
                        progress = 1f,
                        isWorking = false,
                        isCached = true,
                        cachedLocalPath = childLocalPath,
                    )
                }
            }
        }

        if (blockedUnsafeCount > 0) {
            recordSandboxBlock(
                blockedCount = blockedUnsafeCount,
                samples = blockedSamples,
                isolatedVerified = _sandboxState.value.isolatedProcessVerified,
            )
        }

        val resolvedTitle = metadata.name.takeIf { it.isNotBlank() } ?: fallbackTitle
        val packEntity = ExtractedPackEntity(
            packId = packId,
            sourceType = sourceType,
            sourceUri = sourceUri,
            infoHash = metadata.infoHash,
            title = resolvedTitle,
            totalSize = metadata.totalSize,
            status = ExtractedPackEntity.STATUS_READY,
            progress = 1f,
            errorMessage = null,
            createdAt = existingPack?.createdAt ?: now,
            updatedAt = now,
        )

        extractedMediaDao.deleteMediaForPack(packId)
        if (dbEntities.isNotEmpty()) {
            extractedMediaDao.upsertMediaItems(dbEntities)
        }
        extractedMediaDao.upsertPack(packEntity)

        if (hydratedStates.isNotEmpty()) {
            _fileStates.update { current ->
                val merged = current.toMutableMap()
                for ((key, hydrated) in hydratedStates) {
                    val existing = merged[key]
                    if (existing == null || (!existing.isWorking && !existing.isCached)) {
                        merged[key] = hydrated.copy(exportedDisplayPath = existing?.exportedDisplayPath)
                    }
                }
                merged
            }
        }

        trimSandboxCacheIfNeeded(excludePackId = packId)

        if (resolveGeneration.get() == generation) {
            MediaDiagnosticsTracker.updatePackStatus("Ready")
            MediaDiagnosticsTracker.recordPackEvent(
                "SUCCESS",
                TAG,
                "Network torrent ready title=$resolvedTitle files=${uiFiles.size} blocked=$blockedUnsafeCount",
            )
            _uiState.value = NetworkTorrentUiState.Ready(
                packId = packId,
                title = resolvedTitle,
                sourceType = sourceType,
                infoHash = metadata.infoHash,
                totalSize = metadata.totalSize,
                formattedTotalSize = formatByteSize(metadata.totalSize),
                files = uiFiles,
                blockedUnsafeCount = blockedUnsafeCount,
                sandboxVerified = _sandboxState.value.isolatedProcessVerified,
            )
        }
    }

    private suspend fun persistAndEmitZipEntries(
        packId: String,
        title: String,
        extractDir: File,
        entries: List<ExtractedZipEntry>,
        blockedUnsafeCount: Int,
        sandboxVerified: Boolean,
        generation: Long,
    ) {
        val now = System.currentTimeMillis()
        val existingPack = extractedMediaDao.getPack(packId)

        val uiFiles = ArrayList<NetworkTorrentFileUi>(entries.size)
        val dbEntities = ArrayList<ExtractedMediaEntity>(entries.size)
        val cachedStates = HashMap<String, NetworkTorrentFileActionState>(entries.size)
        var totalSize = 0L

        entries.forEachIndexed { index, entry ->
            currentCoroutineContext().ensureActive()
            val fileKey = ExtractedMediaEntity.createMediaKey(packId, index)
            val fileName = entry.file.name
            val kind = mapZipCategory(entry.category)
            val mimeType = resolveMimeType(fileName)
            val localUri = Uri.fromFile(entry.file).toString()
            val localPath = entry.file.absolutePath
            totalSize += entry.size.coerceAtLeast(0L)

            uiFiles.add(
                NetworkTorrentFileUi(
                    fileKey = fileKey,
                    packId = packId,
                    fileIndex = index,
                    fileName = fileName,
                    relativePath = entry.relativePath,
                    size = entry.size,
                    formattedSize = formatByteSize(entry.size),
                    kind = kind,
                    mimeType = mimeType,
                    infoHash = null,
                    localCachePath = localPath,
                    streamUri = localUri,
                ),
            )

            dbEntities.add(
                ExtractedMediaEntity(
                    mediaKey = fileKey,
                    packId = packId,
                    fileIndex = index,
                    fileName = fileName,
                    relativePath = entry.relativePath,
                    localPath = localPath,
                    streamUri = localUri,
                    size = entry.size,
                    category = kind.name,
                    mimeType = mimeType,
                    isDownloaded = true,
                    createdAt = now,
                ),
            )

            cachedStates[fileKey] = NetworkTorrentFileActionState(
                fileKey = fileKey,
                progress = 1f,
                isWorking = false,
                isCached = true,
                cachedLocalPath = localPath,
            )
        }

        val packEntity = ExtractedPackEntity(
            packId = packId,
            sourceType = ExtractedPackEntity.SOURCE_ZIP,
            sourceUri = extractDir.absolutePath,
            infoHash = null,
            title = title,
            totalSize = totalSize,
            status = ExtractedPackEntity.STATUS_READY,
            progress = 1f,
            errorMessage = null,
            createdAt = existingPack?.createdAt ?: now,
            updatedAt = now,
        )

        extractedMediaDao.deleteMediaForPack(packId)
        if (dbEntities.isNotEmpty()) {
            extractedMediaDao.upsertMediaItems(dbEntities)
        }
        extractedMediaDao.upsertPack(packEntity)

        _fileStates.update { current -> current + cachedStates }
        trimSandboxCacheIfNeeded(excludePackId = packId)

        if (resolveGeneration.get() == generation) {
            MediaDiagnosticsTracker.updatePackStatus("Ready")
            MediaDiagnosticsTracker.recordPackEvent(
                "SUCCESS",
                TAG,
                "Network zip ready title=$title files=${uiFiles.size} blocked=$blockedUnsafeCount",
            )
            _uiState.value = NetworkTorrentUiState.Ready(
                packId = packId,
                title = title,
                sourceType = ExtractedPackEntity.SOURCE_ZIP,
                infoHash = null,
                totalSize = totalSize,
                formattedTotalSize = formatByteSize(totalSize),
                files = uiFiles,
                blockedUnsafeCount = blockedUnsafeCount,
                sandboxVerified = sandboxVerified,
            )
        }
    }

    private suspend fun ensureFileDownloadedToAppCache(file: NetworkTorrentFileUi): File {
        findExistingCachedFile(file)?.let { existing ->
            if (file.kind == NetworkFileKind.IMAGE) {
                verifyImageIntegrity(existing)
            }
            persistCachedFileMetadata(file, existing)
            syncReadyFileCachePath(file, existing.absolutePath)
            return existing
        }

        val httpStreamUrl = file.streamUri.takeIf {
            it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true)
        }
        if (file.infoHash.isNullOrBlank() && httpStreamUrl != null) {
            return downloadHttpEntryToAppCache(file, httpStreamUrl)
        }

        val infoHash = file.infoHash?.takeIf { it.isNotBlank() }
            ?: TorrentUriParser.parse(file.streamUri)?.hash
            ?: throw IOException("Source file is missing and has no torrent info-hash.")

        val packDir = packDirFor(file.packId)
        File(packDir, "cache").mkdirs()
        val stagingDir = File(packDir, "staging").apply { mkdirs() }
        val targetCacheFile = expectedCacheFile(file.packId, file.fileIndex, file.fileName)

        var lastEmittedProgress = -1f
        var streamError: String? = null
        var lastSnapshotProgress = 0f

        torrentStreamProvider.downloadFile(infoHash, file.fileIndex, stagingDir).collect { snapshot ->
            currentCoroutineContext().ensureActive()
            if (!snapshot.errorMessage.isNullOrBlank()) {
                streamError = snapshot.errorMessage
                return@collect
            }
            val progress = snapshot.progress.coerceIn(0f, 1f)
            lastSnapshotProgress = progress
            if (progress - lastEmittedProgress >= 0.01f || progress >= 1f) {
                lastEmittedProgress = progress
                updateFileState(file.fileKey) { prev ->
                    prev.copy(
                        progress = progress,
                        isWorking = true,
                        errorMessage = null,
                    )
                }
            }
        }

        if (streamError != null) {
            throw IOException(streamError)
        }

        val normalizedRelPath = file.relativePath.replace('\\', '/').trimStart('/')
        val downloadedSource = sequenceOf(
            File(stagingDir, normalizedRelPath),
            File(stagingDir, file.fileName),
            File(
                File(File(context.filesDir, "torrent"), "data"),
                "${infoHash.lowercase(Locale.ROOT)}/$normalizedRelPath",
            ),
            targetCacheFile,
        ).firstOrNull { candidate ->
            candidate.exists() && candidate.isFile &&
                !candidate.name.endsWith(".part", ignoreCase = true) &&
                (candidate.length() > 0L || file.size == 0L) &&
                (file.size <= 0L || candidate.length() >= file.size)
        }

        if (downloadedSource != null) {
            if (downloadedSource.canonicalPath != targetCacheFile.canonicalPath) {
                val isPrivateStaging = downloadedSource.canonicalPath.startsWith(stagingDir.canonicalPath)
                if (isPrivateStaging) {
                    moveFileSafely(downloadedSource, targetCacheFile)
                } else {
                    copyFileSafely(downloadedSource, targetCacheFile)
                }
            }
        } else {
            if (lastSnapshotProgress < 1f) {
                throw IOException("Torrent download ended incomplete (${(lastSnapshotProgress * 100f).toInt()}%).")
            }
            streamTorrentEntryToFile(
                infoHash = infoHash,
                fileIndex = file.fileIndex,
                expectedSize = file.size,
                destFile = targetCacheFile,
                isImage = file.kind == NetworkFileKind.IMAGE,
            )
        }

        return finalizeCachedEntryFile(file, targetCacheFile)
    }

    private suspend fun downloadHttpEntryToAppCache(
        file: NetworkTorrentFileUi,
        httpStreamUrl: String,
    ): File {
        if (!SafeArchiveRules.isSafePublicHttpUrl(httpStreamUrl)) {
            throw IOException("Blocked unsafe or private network URL.")
        }
        val httpUrl = httpStreamUrl.toHttpUrlOrNull()
            ?: throw IOException("Invalid entry stream URL.")

        val targetCacheFile = expectedCacheFile(file.packId, file.fileIndex, file.fileName)
        targetCacheFile.parentFile?.mkdirs()
        val partFile = File(targetCacheFile.parentFile, "${targetCacheFile.name}.part")
        val call = downloadHttpClient.newCall(Request.Builder().url(httpUrl).get().build())
        val cancelHandle = coroutineContext[Job]?.invokeOnCompletion { cause ->
            if (cause != null) call.cancel()
        }

        try {
            call.execute().use { response ->
                currentCoroutineContext().ensureActive()
                if (!SafeArchiveRules.isSafePublicHttpUrl(response.request.url.toString())) {
                    throw IOException("Blocked unsafe redirect target.")
                }
                if (!response.isSuccessful) {
                    throw IOException("HTTP ${response.code} downloading ${file.fileName}")
                }
                val body = response.body ?: throw IOException("Empty response body for ${file.fileName}")
                val total = body.contentLength().takeIf { it > 0L } ?: file.size
                val buffer = ByteArray(COPY_BUFFER_SIZE)
                var readTotal = 0L
                var lastEmitAt = 0L
                body.byteStream().use { input ->
                    FileOutputStream(partFile).use { output ->
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val n = input.read(buffer)
                            if (n < 0) break
                            if (n == 0) continue
                            readTotal += n
                            output.write(buffer, 0, n)
                            val now = System.currentTimeMillis()
                            if (total > 0L && now - lastEmitAt >= PROGRESS_EMIT_INTERVAL_MS) {
                                lastEmitAt = now
                                val frac = (readTotal.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                                updateFileState(file.fileKey) { prev ->
                                    prev.copy(progress = frac, isWorking = true, errorMessage = null)
                                }
                            }
                        }
                        output.flush()
                    }
                }
            }
            moveFileSafely(partFile, targetCacheFile)
        } catch (t: Throwable) {
            runCatching { partFile.delete() }
            throw t
        } finally {
            cancelHandle?.dispose()
        }

        return finalizeCachedEntryFile(file, targetCacheFile)
    }

    private suspend fun finalizeCachedEntryFile(
        file: NetworkTorrentFileUi,
        targetCacheFile: File,
    ): File {
        if (!targetCacheFile.exists() || !targetCacheFile.isFile ||
            (targetCacheFile.length() <= 0L && file.size > 0L)
        ) {
            throw IOException("Cached file could not be verified on disk.")
        }

        if (file.kind == NetworkFileKind.IMAGE) {
            verifyImageIntegrity(targetCacheFile)
        } else {
            verifyFileMagicSafe(targetCacheFile)
        }

        persistCachedFileMetadata(file, targetCacheFile)
        syncReadyFileCachePath(file, targetCacheFile.absolutePath)
        trimSandboxCacheIfNeeded(excludePackId = file.packId)
        return targetCacheFile
    }

    private suspend fun extractZipEntryAndMerge(
        archiveFile: NetworkTorrentFileUi,
        cachedZipFile: File,
    ) {
        val packDir = packDirFor(archiveFile.packId)
        val extractDir = File(packDir, "extracted_zip_${archiveFile.fileIndex}")
        if (extractDir.exists()) {
            extractDir.deleteRecursively()
        }
        extractDir.mkdirs()

        val zipResult = extractArchiveRecursively(
            zipFile = cachedZipFile,
            destDir = extractDir,
            prefix = "",
            depth = 0,
            deleteNestedZipAfterExtract = false,
        )

        if (zipResult.blockedCount > 0) {
            recordSandboxBlock(
                blockedCount = zipResult.blockedCount,
                samples = zipResult.blockedSamples,
                isolatedVerified = zipResult.sandboxVerified,
            )
        }

        val extractedEntries = zipResult.entries
        if (extractedEntries.isEmpty()) {
            return
        }

        val daoMedia = extractedMediaDao.getMediaForPack(archiveFile.packId)
        val daoMaxIndex = daoMedia.maxOfOrNull { it.fileIndex } ?: -1
        val readyMaxIndex = (_uiState.value as? NetworkTorrentUiState.Ready)
            ?.takeIf { it.packId == archiveFile.packId }
            ?.files
            ?.maxOfOrNull { it.fileIndex }
            ?: -1
        var nextChildIndex = maxOf(SYNTHETIC_CHILD_INDEX_BASE, maxOf(daoMaxIndex, readyMaxIndex) + 1)

        val zipPrefix = archiveFile.relativePath
            .replace('\\', '/')
            .substringBeforeLast('.')
            .trim('/')
        val now = System.currentTimeMillis()

        val childrenUi = ArrayList<NetworkTorrentFileUi>(extractedEntries.size)
        val childrenDb = ArrayList<ExtractedMediaEntity>(extractedEntries.size)
        val childStates = HashMap<String, NetworkTorrentFileActionState>(extractedEntries.size)

        for (entry in extractedEntries) {
            currentCoroutineContext().ensureActive()
            val childIndex = nextChildIndex++
            val childKey = ExtractedMediaEntity.createMediaKey(archiveFile.packId, childIndex)
            val fileName = entry.file.name
            val childRelPath = if (zipPrefix.isBlank()) {
                entry.relativePath
            } else {
                "$zipPrefix/${entry.relativePath}"
            }
            val kind = mapZipCategory(entry.category)
            val mimeType = resolveMimeType(fileName)
            val localPath = entry.file.absolutePath
            val localUri = Uri.fromFile(entry.file).toString()

            childrenUi.add(
                NetworkTorrentFileUi(
                    fileKey = childKey,
                    packId = archiveFile.packId,
                    fileIndex = childIndex,
                    fileName = fileName,
                    relativePath = childRelPath,
                    size = entry.size,
                    formattedSize = formatByteSize(entry.size),
                    kind = kind,
                    mimeType = mimeType,
                    infoHash = null,
                    localCachePath = localPath,
                    streamUri = localUri,
                ),
            )

            childrenDb.add(
                ExtractedMediaEntity(
                    mediaKey = childKey,
                    packId = archiveFile.packId,
                    fileIndex = childIndex,
                    fileName = fileName,
                    relativePath = childRelPath,
                    localPath = localPath,
                    streamUri = localUri,
                    size = entry.size,
                    category = kind.name,
                    mimeType = mimeType,
                    isDownloaded = true,
                    createdAt = now,
                ),
            )

            childStates[childKey] = NetworkTorrentFileActionState(
                fileKey = childKey,
                progress = 1f,
                isWorking = false,
                isCached = true,
                cachedLocalPath = localPath,
            )
        }

        if (childrenDb.isNotEmpty()) {
            extractedMediaDao.upsertMediaItems(childrenDb)
        }

        _fileStates.update { current -> current + childStates }

        _uiState.update { state ->
            if (state is NetworkTorrentUiState.Ready && state.packId == archiveFile.packId) {
                val existingCachePaths = state.files.mapNotNullTo(HashSet()) { it.localCachePath }
                val newChildren = childrenUi.filter { it.localCachePath !in existingCachePaths }
                val mergedFiles = buildList {
                    var replaced = false
                    for (item in state.files) {
                        if (item.fileKey == archiveFile.fileKey) {
                            if (newChildren.isNotEmpty()) {
                                addAll(newChildren)
                            } else {
                                add(item.copy(localCachePath = cachedZipFile.absolutePath))
                            }
                            replaced = true
                        } else {
                            add(item)
                        }
                    }
                    if (!replaced) {
                        addAll(newChildren)
                    }
                }
                val newTotalSize = mergedFiles.sumOf { it.size.coerceAtLeast(0L) }
                    .takeIf { it > 0L } ?: state.totalSize
                state.copy(
                    totalSize = newTotalSize,
                    formattedTotalSize = formatByteSize(newTotalSize),
                    files = mergedFiles,
                    blockedUnsafeCount = state.blockedUnsafeCount + zipResult.blockedCount,
                    sandboxVerified = state.sandboxVerified && zipResult.sandboxVerified,
                )
            } else {
                state
            }
        }
        trimSandboxCacheIfNeeded(excludePackId = archiveFile.packId)
    }

    private suspend fun persistCachedFileMetadata(file: NetworkTorrentFileUi, cachedFile: File) {
        val fileUri = Uri.fromFile(cachedFile).toString()
        val resolvedSize = if (file.size > 0L) file.size else cachedFile.length()
        val existingEntity = extractedMediaDao.getMediaForPack(file.packId)
            .firstOrNull { it.mediaKey == file.fileKey }

        val updated = (existingEntity ?: ExtractedMediaEntity(
            mediaKey = file.fileKey,
            packId = file.packId,
            fileIndex = file.fileIndex,
            fileName = file.fileName,
            relativePath = file.relativePath,
            localPath = cachedFile.absolutePath,
            streamUri = fileUri,
            size = resolvedSize,
            category = file.kind.name,
            mimeType = file.mimeType,
            isDownloaded = true,
        )).copy(
            localPath = cachedFile.absolutePath,
            streamUri = fileUri,
            size = resolvedSize,
            isDownloaded = true,
        )
        extractedMediaDao.upsertMediaItems(listOf(updated))
    }

    private fun syncReadyFileCachePath(file: NetworkTorrentFileUi, localPath: String) {
        _uiState.update { state ->
            if (state is NetworkTorrentUiState.Ready && state.packId == file.packId) {
                val updatedFiles = state.files.map { item ->
                    if (item.fileKey == file.fileKey) {
                        item.copy(localCachePath = localPath)
                    } else {
                        item
                    }
                }
                state.copy(files = updatedFiles)
            } else {
                state
            }
        }
    }

    private suspend fun streamTorrentEntryToFile(
        infoHash: String,
        fileIndex: Int,
        expectedSize: Long,
        destFile: File,
        isImage: Boolean,
    ) {
        destFile.parentFile?.mkdirs()
        val partFile = File(destFile.parentFile, "${destFile.name}.part")
        val stream = torrentStreamProvider.openRangeStream(
            infoHash = infoHash,
            fileIndex = fileIndex,
            offset = 0L,
            length = expectedSize.takeIf { it > 0L } ?: -1L,
        ) ?: throw IOException("Unable to open torrent byte stream for file #$fileIndex.")

        val buffer = ByteArray(COPY_BUFFER_SIZE)
        try {
            stream.use { input ->
                FileOutputStream(partFile).use { output ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer, 0, buffer.size)
                        if (read < 0) break
                        if (read == 0) {
                            delay(10L)
                            continue
                        }
                        output.write(buffer, 0, read)
                    }
                    output.flush()
                }
            }
            if (!partFile.exists() || (partFile.length() <= 0L && expectedSize > 0L)) {
                throw IOException("Downloaded torrent entry is empty: ${destFile.name}")
            }
            if (isImage) {
                verifyImageIntegrity(partFile)
            } else {
                verifyFileMagicSafe(partFile)
            }
            moveFileSafely(partFile, destFile)
        } catch (t: Throwable) {
            runCatching { partFile.delete() }
            throw t
        }
    }

    private fun verifyImageIntegrity(imageFile: File) {
        val head = readHeaderBytes(imageFile, 64)
        SafeArchiveRules.detectDangerousMagic(head)?.let { reason ->
            runCatching { imageFile.delete() }
            recordSandboxBlock(1, listOf("${imageFile.name}: $reason"), _sandboxState.value.isolatedProcessVerified)
            throw SecurityException("Blocked unsafe image payload: $reason")
        }

        val validHeader = SafeArchiveRules.isValidImageHeader(head)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching { BitmapFactory.decodeFile(imageFile.absolutePath, bounds) }
        val validBounds = bounds.outWidth > 0 && bounds.outHeight > 0

        val ext = SafeZipExtractor.extractExtension(imageFile.name)
        val requiresStrictBounds = ext in setOf("jpg", "jpeg", "png", "gif", "webp", "bmp")

        if ((!validHeader && !validBounds) || (requiresStrictBounds && !validBounds)) {
            runCatching { imageFile.delete() }
            throw IOException("Corrupted or invalid image payload: ${imageFile.name}")
        }
    }

    private fun verifyFileMagicSafe(file: File) {
        val head = readHeaderBytes(file, SafeArchiveRules.HEADER_INSPECT_BYTES)
        SafeArchiveRules.detectDangerousMagic(head)?.let { reason ->
            runCatching { file.delete() }
            recordSandboxBlock(1, listOf("${file.name}: $reason"), _sandboxState.value.isolatedProcessVerified)
            throw SecurityException("Blocked unsafe payload (${file.name}): $reason")
        }
    }

    private fun readHeaderBytes(file: File, maxBytes: Int): ByteArray {
        if (!file.exists() || !file.isFile || file.length() <= 0L) return ByteArray(0)
        return runCatching {
            FileInputStream(file).use { input ->
                val buffer = ByteArray(maxBytes)
                var readTotal = 0
                while (readTotal < buffer.size) {
                    val n = input.read(buffer, readTotal, buffer.size - readTotal)
                    if (n <= 0) break
                    readTotal += n
                }
                if (readTotal == buffer.size) buffer else buffer.copyOf(readTotal)
            }
        }.getOrDefault(ByteArray(0))
    }

    private suspend fun copyPickedUriToPartFile(
        uri: Uri,
        partFile: File,
        enforceTorrentLimit: Boolean,
        generation: Long,
        title: String,
    ): ByteArray {
        val stream = runCatching { context.contentResolver.openInputStream(uri) }.getOrNull()
            ?: run {
                if (uri.scheme.equals("file", ignoreCase = true)) {
                    uri.path?.let(::File)?.takeIf { it.exists() && it.isFile }?.inputStream()
                } else {
                    null
                }
            }
            ?: throw IOException("Unable to read selected file.")

        return stream.use { input ->
            copyStreamToPartFile(
                inputStream = input,
                partFile = partFile,
                totalSize = -1L,
                enforceTorrentLimit = enforceTorrentLimit,
                isExplicitZip = false,
                generation = generation,
                title = title,
                detailPrefix = "Copying",
            )
        }
    }

    private suspend fun writeHttpBodyToPartFile(
        inputStream: InputStream,
        partFile: File,
        contentLength: Long,
        enforceTorrentLimit: Boolean,
        isExplicitZip: Boolean,
        generation: Long,
        title: String,
    ): ByteArray = inputStream.use { input ->
        copyStreamToPartFile(
            inputStream = input,
            partFile = partFile,
            totalSize = contentLength,
            enforceTorrentLimit = enforceTorrentLimit,
            isExplicitZip = isExplicitZip,
            generation = generation,
            title = title,
            detailPrefix = "Downloading",
        )
    }

    private suspend fun copyStreamToPartFile(
        inputStream: InputStream,
        partFile: File,
        totalSize: Long,
        enforceTorrentLimit: Boolean,
        isExplicitZip: Boolean,
        generation: Long,
        title: String,
        detailPrefix: String,
    ): ByteArray {
        val buffer = ByteArray(COPY_BUFFER_SIZE)
        var totalRead = 0L
        var lastEmitAt = 0L
        var headBytes = ByteArray(0)
        var detectedTorrentFromBytes = false
        var detectedZipFromBytes = false

        try {
            FileOutputStream(partFile).use { output ->
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val n = inputStream.read(buffer)
                    if (n < 0) break
                    if (n == 0) continue

                    if (headBytes.size < SafeArchiveRules.HEADER_INSPECT_BYTES) {
                        val take = minOf(n, SafeArchiveRules.HEADER_INSPECT_BYTES - headBytes.size)
                        headBytes += buffer.copyOfRange(0, take)
                        if (isHtmlHeader(headBytes)) {
                            throw IOException("Source returned an HTML page instead of a .torrent or .zip/.cbz file.")
                        }
                        SafeArchiveRules.detectDangerousMagic(headBytes)?.let { reason ->
                            throw SecurityException("Blocked unsafe download payload: $reason")
                        }
                        detectedZipFromBytes = SafeArchiveRules.isZipMagic(headBytes)
                        detectedTorrentFromBytes = !detectedZipFromBytes && SafeArchiveRules.isTorrentMagic(headBytes)
                    }

                    totalRead += n
                    val limitAsTorrent = enforceTorrentLimit ||
                        (detectedTorrentFromBytes && !isExplicitZip && !detectedZipFromBytes)
                    if (limitAsTorrent && totalRead > MAX_TORRENT_FILE_BYTES) {
                        throw IOException("Torrent file exceeds the 25 MB limit.")
                    }

                    output.write(buffer, 0, n)

                    val now = System.currentTimeMillis()
                    if (totalSize > 0L && now - lastEmitAt >= PROGRESS_EMIT_INTERVAL_MS) {
                        lastEmitAt = now
                        val fraction = (totalRead.toFloat() / totalSize.toFloat()).coerceIn(0f, 1f)
                        emitResolvingIfCurrent(
                            generation = generation,
                            title = title,
                            detail = "$detailPrefix ${formatByteSize(totalRead)} / ${formatByteSize(totalSize)}",
                            progress = fraction,
                        )
                    }
                }
                output.flush()
            }
        } catch (t: Throwable) {
            runCatching { partFile.delete() }
            throw t
        }

        if (totalRead <= 0L || !partFile.exists() || partFile.length() <= 0L) {
            runCatching { partFile.delete() }
            throw IOException("Source file is empty.")
        }

        return headBytes
    }

    private fun finalizeSourcePartFile(
        partFile: File,
        sourceDir: File,
        rawSafeName: String,
        format: SourceFormat,
    ): File {
        val targetName = when (format) {
            SourceFormat.TORRENT -> ensureExtension(rawSafeName, ".torrent")
            SourceFormat.ZIP -> {
                if (isZipOrCbzFileName(rawSafeName)) rawSafeName else ensureExtension(rawSafeName, ".zip")
            }
            SourceFormat.UNKNOWN -> rawSafeName
        }
        val destFile = File(sourceDir, targetName)
        moveFileSafely(partFile, destFile)
        return destFile
    }

    private fun findExistingCachedFile(file: NetworkTorrentFileUi): File? {
        val statePath = _fileStates.value[file.fileKey]?.cachedLocalPath
        return resolveExistingDiskFile(
            packId = file.packId,
            fileIndex = file.fileIndex,
            fileName = file.fileName,
            expectedSize = file.size,
            recordedLocalPath = statePath ?: file.localCachePath,
        )
    }

    private fun resolveExistingDiskFile(
        packId: String,
        fileIndex: Int,
        fileName: String,
        expectedSize: Long,
        recordedLocalPath: String?,
    ): File? {
        val canonicalCache = expectedCacheFile(packId, fileIndex, fileName)
        if (isValidCachedFile(canonicalCache, expectedSize)) {
            return canonicalCache
        }
        val legacyCache = File(
            File(legacyPackDirFor(packId), "cache"),
            "${fileIndex}_${sanitizeFileName(fileName)}",
        )
        if (isValidCachedFile(legacyCache, expectedSize)) {
            return legacyCache
        }
        if (!recordedLocalPath.isNullOrBlank()) {
            val recordedFile = File(recordedLocalPath)
            if (isValidCachedFile(recordedFile, expectedSize)) {
                return recordedFile
            }
        }
        return null
    }

    private fun isValidCachedFile(candidate: File, expectedSize: Long): Boolean {
        if (!candidate.exists() || !candidate.isFile) return false
        if (candidate.name.endsWith(".part", ignoreCase = true)) return false
        val len = candidate.length()
        if (expectedSize > 0L) return len == expectedSize
        return len > 0L
    }

    private fun expectedCacheFile(packId: String, fileIndex: Int, fileName: String): File {
        val cacheDir = File(packDirFor(packId), "cache")
        return File(cacheDir, "${fileIndex}_${sanitizeFileName(fileName)}")
    }

    private fun sandboxRootDir(): File = File(context.cacheDir, SANDBOX_ROOT_DIR)

    private fun sandboxPacksRootDir(): File {
        val sandboxRoot = sandboxRootDir().apply { mkdirs() }
        ensureNoMediaMarker(sandboxRoot)
        return File(sandboxRoot, SANDBOX_PACKS_SUBDIR).apply {
            mkdirs()
            ensureNoMediaMarker(this)
        }
    }

    private fun packDirFor(packId: String): File =
        File(sandboxPacksRootDir(), sanitizeFileName(packId))

    private fun legacyPackDirFor(packId: String): File =
        File(File(context.filesDir, LEGACY_PACKS_ROOT_DIR), sanitizeFileName(packId))

    private fun ensureNoMediaMarker(dir: File) {
        val nomedia = File(dir, ".nomedia")
        if (!nomedia.exists()) {
            runCatching { nomedia.createNewFile() }
        }
    }

    private fun trimSandboxCacheIfNeeded(excludePackId: String? = null) {
        runCatching {
            val packsRoot = sandboxPacksRootDir()
            val packDirs = packsRoot.listFiles()?.filter { it.isDirectory } ?: return@runCatching
            val protectedPackIds = buildSet {
                excludePackId?.let { add(sanitizeFileName(it)) }
                (_uiState.value as? NetworkTorrentUiState.Ready)?.packId?.let { add(sanitizeFileName(it)) }
                filePackIds.values.forEach { add(sanitizeFileName(it)) }
            }

            var totalBytes = packDirs.sumOf { calculateDirectorySize(it) }
            if (totalBytes > MAX_SANDBOX_CACHE_BYTES) {
                val evictable = packDirs
                    .filter { it.name !in protectedPackIds }
                    .sortedBy { it.lastModified() }
                for (dir in evictable) {
                    if (totalBytes <= MAX_SANDBOX_CACHE_BYTES) break
                    val dirSize = calculateDirectorySize(dir)
                    if (dir.deleteRecursively()) {
                        totalBytes = (totalBytes - dirSize).coerceAtLeast(0L)
                    }
                }
            }
            refreshSandboxStatsInternal()
        }
    }

    private fun refreshSandboxStatsInternal() {
        val sandboxBytes = calculateDirectorySize(sandboxRootDir())
        val legacyBytes = calculateDirectorySize(File(context.filesDir, LEGACY_PACKS_ROOT_DIR))
        _sandboxState.update { it.copy(sandboxCacheBytes = (sandboxBytes + legacyBytes).coerceAtLeast(0L)) }
    }

    private fun calculateDirectorySize(dir: File): Long {
        if (!dir.exists()) return 0L
        if (dir.isFile) return dir.length().coerceAtLeast(0L)
        var total = 0L
        dir.walkTopDown().forEach { node ->
            if (node.isFile) {
                total += node.length().coerceAtLeast(0L)
            }
        }
        return total
    }

    private fun loadInitialSandboxState(): SandboxPrivacyUiState {
        val strictAnon = runCatching { sandboxPrefs.getBoolean(PREF_STRICT_ANONYMOUS, false) }.getOrDefault(false)
        val includeAdult = runCatching { sandboxPrefs.getBoolean(PREF_INCLUDE_ADULT, false) }.getOrDefault(false)
        return SandboxPrivacyUiState(
            sandboxEnabled = true,
            strictAnonymousMode = strictAnon,
            includeAdultInSearch = includeAdult,
        )
    }

    private fun recordSandboxBlock(
        blockedCount: Int,
        samples: List<String>,
        isolatedVerified: Boolean,
    ) {
        if (blockedCount <= 0 && samples.isEmpty()) return
        val summary = samples.take(3).joinToString("; ")
        _sandboxState.update { prev ->
            prev.copy(
                lastBlockedFilesCount = blockedCount,
                lastBlockedSummary = summary.ifBlank { "$blockedCount unsafe item(s) blocked" },
                isolatedProcessVerified = isolatedVerified,
            )
        }
    }

    private fun entityToUiFile(entity: ExtractedMediaEntity): NetworkTorrentFileUi =
        NetworkTorrentFileUi(
            fileKey = entity.mediaKey,
            packId = entity.packId,
            fileIndex = entity.fileIndex,
            fileName = entity.fileName,
            relativePath = entity.relativePath,
            size = entity.size,
            formattedSize = formatByteSize(entity.size),
            kind = mapCategoryName(entity.category),
            mimeType = entity.mimeType,
            infoHash = null,
            localCachePath = entity.localPath,
            streamUri = entity.streamUri,
        )

    private fun resolveDisplayName(uri: Uri): String? {
        if (uri.scheme.equals("content", ignoreCase = true)) {
            runCatching {
                context.contentResolver.query(
                    uri,
                    arrayOf(OpenableColumns.DISPLAY_NAME),
                    null,
                    null,
                    null,
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) {
                            return cursor.getString(idx)?.takeIf { it.isNotBlank() }
                        }
                    }
                }
            }
        }
        return uri.lastPathSegment
            ?.substringAfterLast('/')
            ?.substringAfterLast(':')
            ?.takeIf { it.isNotBlank() }
    }

    private fun detectPreliminaryFormat(fileName: String, mimeType: String): SourceFormat = when {
        fileName.endsWith(".torrent", ignoreCase = true) ||
            mimeType.contains("bittorrent", ignoreCase = true) -> SourceFormat.TORRENT
        isZipOrCbzFileName(fileName) ||
            mimeType.contains("zip", ignoreCase = true) ||
            mimeType.contains("cbz", ignoreCase = true) -> SourceFormat.ZIP
        else -> SourceFormat.UNKNOWN
    }

    private fun resolveFinalFormat(
        fileName: String,
        mimeType: String,
        headBytes: ByteArray,
    ): SourceFormat = when {
        SafeArchiveRules.isZipMagic(headBytes) -> SourceFormat.ZIP
        SafeArchiveRules.isTorrentMagic(headBytes) -> SourceFormat.TORRENT
        else -> detectPreliminaryFormat(fileName, mimeType)
    }

    private fun isZipOrCbzFileName(fileName: String): Boolean =
        fileName.endsWith(".zip", ignoreCase = true) ||
            fileName.endsWith(".cbz", ignoreCase = true)

    private fun isHtmlHeader(bytes: ByteArray): Boolean {
        if (bytes.isEmpty()) return false
        val prefix = String(bytes, Charsets.UTF_8).trimStart().lowercase(Locale.ROOT)
        return prefix.startsWith("<!doctype") || prefix.startsWith("<html") || prefix.startsWith("<script")
    }

    private fun parseContentDispositionFileName(header: String?): String? {
        if (header.isNullOrBlank()) return null
        val extended = Regex("""filename\*\s*=\s*(?:[^']*'[^']*')?([^;]+)""", RegexOption.IGNORE_CASE)
            .find(header)
            ?.groupValues
            ?.getOrNull(1)
            ?.trim()
            ?.trim('"', '\'')
        if (!extended.isNullOrBlank()) {
            val decoded = runCatching { URLDecoder.decode(extended, "UTF-8") }.getOrNull()
            if (!decoded.isNullOrBlank()) return decoded
        }
        return Regex("""filename\s*=\s*"?([^";]+)"?""", RegexOption.IGNORE_CASE)
            .find(header)
            ?.groupValues
            ?.getOrNull(1)
            ?.trim()
            ?.takeIf { it.isNotBlank() }
    }

    private fun mapTorrentCategory(category: ExtractedFileCategory): NetworkFileKind = when (category) {
        ExtractedFileCategory.VIDEO -> NetworkFileKind.VIDEO
        ExtractedFileCategory.IMAGE -> NetworkFileKind.IMAGE
        ExtractedFileCategory.SUBTITLE -> NetworkFileKind.SUBTITLE
        ExtractedFileCategory.ARCHIVE -> NetworkFileKind.ARCHIVE
        ExtractedFileCategory.OTHER -> NetworkFileKind.OTHER
    }

    private fun mapZipCategory(category: String): NetworkFileKind = when (category) {
        SafeZipExtractor.CATEGORY_VIDEO -> NetworkFileKind.VIDEO
        SafeZipExtractor.CATEGORY_IMAGE -> NetworkFileKind.IMAGE
        SafeZipExtractor.CATEGORY_SUBTITLE -> NetworkFileKind.SUBTITLE
        SafeZipExtractor.CATEGORY_ARCHIVE -> NetworkFileKind.ARCHIVE
        else -> NetworkFileKind.OTHER
    }

    private fun mapCategoryName(category: String): NetworkFileKind = when (category.uppercase(Locale.ROOT)) {
        ExtractedMediaEntity.CATEGORY_VIDEO -> NetworkFileKind.VIDEO
        ExtractedMediaEntity.CATEGORY_IMAGE -> NetworkFileKind.IMAGE
        ExtractedMediaEntity.CATEGORY_SUBTITLE -> NetworkFileKind.SUBTITLE
        ExtractedMediaEntity.CATEGORY_ARCHIVE -> NetworkFileKind.ARCHIVE
        else -> NetworkFileKind.OTHER
    }

    private fun resolveMimeType(fileName: String): String {
        val fromZipMap = SafeZipExtractor.mimeTypeFor(fileName)
        if (fromZipMap != "application/octet-stream") return fromZipMap
        return inferTorrentMimeType(fileName)
    }

    private fun moveFileSafely(source: File, dest: File) {
        dest.parentFile?.mkdirs()
        if (dest.exists()) dest.delete()
        if (!source.renameTo(dest)) {
            source.copyTo(dest, overwrite = true)
            source.delete()
        }
    }

    private fun copyFileSafely(source: File, dest: File) {
        dest.parentFile?.mkdirs()
        val partFile = File(dest.parentFile, "${dest.name}.part")
        try {
            source.copyTo(partFile, overwrite = true)
            if (dest.exists()) dest.delete()
            if (!partFile.renameTo(dest)) {
                partFile.copyTo(dest, overwrite = true)
                partFile.delete()
            }
        } catch (t: Throwable) {
            runCatching { partFile.delete() }
            throw t
        }
    }

    private fun updateFileState(
        fileKey: String,
        transform: (NetworkTorrentFileActionState) -> NetworkTorrentFileActionState,
    ) {
        _fileStates.update { current ->
            val prev = current[fileKey] ?: NetworkTorrentFileActionState(fileKey = fileKey)
            current + (fileKey to transform(prev))
        }
    }

    private fun emitResolvingIfCurrent(
        generation: Long,
        title: String,
        detail: String,
        progress: Float? = null,
    ) {
        if (resolveGeneration.get() == generation) {
            MediaDiagnosticsTracker.updatePackStatus("Resolving: $title")
            _uiState.value = NetworkTorrentUiState.Resolving(
                title = title,
                detail = detail,
                progress = progress,
            )
        }
    }

    private fun emitErrorIfCurrent(generation: Long, message: String) {
        if (resolveGeneration.get() == generation) {
            Log.e(TAG, "Network explorer error: $message")
            MediaDiagnosticsTracker.updatePackStatus("Error", message)
            MediaDiagnosticsTracker.recordPackEvent("ERROR", TAG, message)
            _uiState.value = NetworkTorrentUiState.Error(message)
        }
    }

    private fun sanitizeFileName(name: String): String =
        name.replace(Regex("[\\/:*?\"<>|\\r\\n\\t]"), "_").trim().ifBlank { "payload" }

    private fun ensureExtension(name: String, extension: String): String =
        if (name.endsWith(extension, ignoreCase = true)) name else "$name$extension"

    private fun stripArchiveExtension(name: String, extension: String): String =
        if (name.endsWith(extension, ignoreCase = true)) {
            name.substring(0, name.length - extension.length)
        } else {
            name
        }

    private fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString(separator = "") { "%02x".format(it) }
    }

    private fun formatRelativeAge(publishedUnix: Long): String {
        if (publishedUnix <= 0L) return ""
        val nowSec = System.currentTimeMillis() / 1000L
        val diff = (nowSec - publishedUnix).coerceAtLeast(0L)
        return when {
            diff < 3600L -> "${(diff / 60L).coerceAtLeast(1L)}m ago"
            diff < 86400L -> "${diff / 3600L}h ago"
            diff < 86400L * 30L -> "${diff / 86400L}d ago"
            diff < 86400L * 365L -> "${diff / (86400L * 30L)}mo ago"
            else -> "${diff / (86400L * 365L)}y ago"
        }
    }

    private fun formatByteSize(size: Long): String {
        if (size <= 0L) return "0 B"
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        var value = size.toDouble()
        var unitIdx = 0
        while (value >= 1024.0 && unitIdx < units.lastIndex) {
            value /= 1024.0
            unitIdx++
        }
        return if (unitIdx == 0) {
            "$size B"
        } else {
            String.format(Locale.US, "%.1f %s", value, units[unitIdx])
        }
    }
}
