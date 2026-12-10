package dev.roxy.kryptonplayer.core.data.torrent

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.roxy.kryptonplayer.core.data.archive.ExtractedZipEntry
import dev.roxy.kryptonplayer.core.data.archive.SafeZipExtractor
import dev.roxy.kryptonplayer.core.data.reporting.MediaDiagnosticsTracker
import dev.roxy.kryptonplayer.core.data.tdlib.TelegramStreamingProxy
import dev.roxy.kryptonplayer.core.database.dao.ExtractedMediaDao
import dev.roxy.kryptonplayer.core.database.entities.ExtractedMediaEntity
import dev.roxy.kryptonplayer.core.database.entities.ExtractedPackEntity
import dev.roxy.kryptonplayer.core.torrent.ExtractedFileCategory
import dev.roxy.kryptonplayer.core.torrent.TorrentPackMetadata
import dev.roxy.kryptonplayer.core.torrent.TorrentStreamProvider
import dev.roxy.kryptonplayer.core.torrent.inferTorrentMimeType
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.URLDecoder
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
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
import kotlinx.coroutines.withContext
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
    ) : NetworkTorrentUiState()
    data class Error(val message: String) : NetworkTorrentUiState()
}

/**
 * Coordinates resolving magnet links, HTTP `.torrent`/`.zip` URLs, and picked local `.torrent`/`.zip`
 * files into an interactive explorer state backed by [TorrentStreamProvider], [SafeZipExtractor],
 * [ExtractedMediaDao], [TelegramStreamingProxy], and [LocalStorageMediaExporter].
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
) {
    init {
        instance = this
    }

    companion object {
        @Volatile
        private var instance: NetworkTorrentBridge? = null

        fun getInstance(): NetworkTorrentBridge? = instance

        private const val TAG = "NetworkTorrentBridge"
        private const val PACKS_ROOT_DIR = "network_packs"
        private const val MAX_TORRENT_FILE_BYTES = 25L * 1024L * 1024L
        private const val COPY_BUFFER_SIZE = 64 * 1024
        private const val PROGRESS_EMIT_INTERVAL_MS = 200L
        private const val SYNTHETIC_CHILD_INDEX_BASE = 1_000_000

        private val BTIH_REGEX = Regex("""xt=urn:btih:([a-zA-Z0-9]+)""", RegexOption.IGNORE_CASE)
    }

    private enum class SourceFormat {
        TORRENT,
        ZIP,
        UNKNOWN,
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val resolveLock = Any()
    private val resolveGeneration = AtomicLong(0L)
    private var resolveJob: Job? = null

    private val fileMutexes = ConcurrentHashMap<String, Mutex>()
    private val activeCacheKeys = ConcurrentHashMap.newKeySet<String>()
    private val activeExportKeys = ConcurrentHashMap.newKeySet<String>()

    private val downloadHttpClient: OkHttpClient by lazy {
        okHttpClient.newBuilder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    private val _uiState = MutableStateFlow<NetworkTorrentUiState>(NetworkTorrentUiState.Idle)
    val uiState: StateFlow<NetworkTorrentUiState> = _uiState.asStateFlow()

    private val _fileStates = MutableStateFlow<Map<String, NetworkTorrentFileActionState>>(emptyMap())
    val fileStates: StateFlow<Map<String, NetworkTorrentFileActionState>> = _fileStates.asStateFlow()

    fun openMagnetOrUrl(rawUrl: String) {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) {
            _uiState.value = NetworkTorrentUiState.Error("Enter a magnet link, .torrent URL, or .zip URL.")
            return
        }

        if (trimmed.startsWith("content://", ignoreCase = true) ||
            trimmed.startsWith("file://", ignoreCase = true)
        ) {
            openPickedFile(Uri.parse(trimmed))
            return
        }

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
                            "Unsupported URL. Enter a magnet link or an http(s) .torrent / .zip URL.",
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
        val generation = startNewResolveSession()
        val displayName = resolveDisplayName(uri) ?: "selected_file"
        emitResolvingIfCurrent(
            generation = generation,
            title = displayName,
            detail = "Copying file into app workspace...",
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

    fun resolveStreamUri(file: NetworkTorrentFileUi): String {
        val cachedFile = findExistingCachedFile(file)
        if (cachedFile != null) {
            return Uri.fromFile(cachedFile).toString()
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
        if (!activeCacheKeys.add(file.fileKey)) return
        val mutex = fileMutexes.computeIfAbsent(file.fileKey) { Mutex() }

        scope.launch {
            try {
                mutex.withLock {
                    updateFileState(file.fileKey) { prev ->
                        prev.copy(
                            isWorking = true,
                            errorMessage = null,
                        )
                    }

                    val cachedFile = ensureFileDownloadedToAppCache(file)

                    if (file.kind == NetworkFileKind.ARCHIVE &&
                        file.fileName.endsWith(".zip", ignoreCase = true)
                    ) {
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
            } finally {
                activeCacheKeys.remove(file.fileKey)
            }
        }
    }

    fun downloadFileToLocalStorage(file: NetworkTorrentFileUi) {
        if (!activeExportKeys.add(file.fileKey)) return
        val mutex = fileMutexes.computeIfAbsent(file.fileKey) { Mutex() }

        scope.launch {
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
            } finally {
                activeExportKeys.remove(file.fileKey)
            }
        }
    }

    fun clearExplorer() {
        synchronized(resolveLock) {
            resolveGeneration.incrementAndGet()
            resolveJob?.cancel()
            resolveJob = null
        }
        _uiState.value = NetworkTorrentUiState.Idle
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
        val httpUrl = rawUrl.toHttpUrlOrNull()
        if (httpUrl == null) {
            emitErrorIfCurrent(generation, "Invalid HTTP/HTTPS URL.")
            return
        }

        val urlGuess = httpUrl.pathSegments.lastOrNull { it.isNotBlank() } ?: httpUrl.host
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
                if (!response.isSuccessful) {
                    throw IOException("HTTP ${response.code} ${response.message}".trim())
                }

                val contentType = response.header("Content-Type").orEmpty()
                if (contentType.contains("text/html", ignoreCase = true)) {
                    throw IOException("URL returned an HTML webpage instead of a .torrent or .zip file.")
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

    private suspend fun handleSourceFile(
        packId: String,
        sourceFile: File,
        displayTitle: String,
        format: SourceFormat,
        generation: Long,
    ) {
        currentCoroutineContext().ensureActive()
        when (format) {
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
                    fallbackTitle = displayTitle.removeSuffix(".torrent").ifBlank { metadata.name },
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
                    detail = "Extracting archive securely...",
                )
                val entries = safeZipExtractor.extract(sourceFile, extractDir) { prog ->
                    val now = System.currentTimeMillis()
                    if (now - lastProgressAt >= PROGRESS_EMIT_INTERVAL_MS) {
                        lastProgressAt = now
                        emitResolvingIfCurrent(
                            generation = generation,
                            title = displayTitle,
                            detail = "Extracting ${prog.currentEntryName} (${prog.entriesProcessed} files)",
                        )
                    }
                }
                currentCoroutineContext().ensureActive()

                val filteredEntries = entries.filterNot { isMacOsMetadataEntry(it) }
                if (filteredEntries.isEmpty()) {
                    emitErrorIfCurrent(generation, "Archive contains no extractable media or files.")
                    return
                }

                persistAndEmitZipEntries(
                    packId = packId,
                    title = displayTitle.removeSuffix(".zip").ifBlank { displayTitle },
                    extractDir = extractDir,
                    entries = filteredEntries,
                    generation = generation,
                )
            }

            SourceFormat.UNKNOWN -> {
                runCatching { sourceFile.delete() }
                emitErrorIfCurrent(
                    generation,
                    "Unsupported file type. Expected a .torrent file or .zip archive.",
                )
            }
        }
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
        val existingMediaByKey = extractedMediaDao.getMediaForPack(packId)
            .associateBy { it.mediaKey }

        val uiFiles = ArrayList<NetworkTorrentFileUi>(metadata.files.size)
        val dbEntities = ArrayList<ExtractedMediaEntity>(metadata.files.size)
        val hydratedStates = HashMap<String, NetworkTorrentFileActionState>()

        for (file in metadata.files) {
            currentCoroutineContext().ensureActive()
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

            uiFiles.add(
                NetworkTorrentFileUi(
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
                ),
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

        if (resolveGeneration.get() == generation) {
            MediaDiagnosticsTracker.updatePackStatus("Ready")
            MediaDiagnosticsTracker.recordPackEvent(
                "SUCCESS",
                TAG,
                "Network torrent ready title=$resolvedTitle files=${uiFiles.size}",
            )
            _uiState.value = NetworkTorrentUiState.Ready(
                packId = packId,
                title = resolvedTitle,
                sourceType = sourceType,
                infoHash = metadata.infoHash,
                totalSize = metadata.totalSize,
                formattedTotalSize = formatByteSize(metadata.totalSize),
                files = uiFiles,
            )
        }
    }

    private suspend fun persistAndEmitZipEntries(
        packId: String,
        title: String,
        extractDir: File,
        entries: List<ExtractedZipEntry>,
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

        if (resolveGeneration.get() == generation) {
            MediaDiagnosticsTracker.updatePackStatus("Ready")
            MediaDiagnosticsTracker.recordPackEvent(
                "SUCCESS",
                TAG,
                "Network zip ready title=$title files=${uiFiles.size}",
            )
            _uiState.value = NetworkTorrentUiState.Ready(
                packId = packId,
                title = title,
                sourceType = ExtractedPackEntity.SOURCE_ZIP,
                infoHash = null,
                totalSize = totalSize,
                formattedTotalSize = formatByteSize(totalSize),
                files = uiFiles,
            )
        }
    }

    private suspend fun ensureFileDownloadedToAppCache(file: NetworkTorrentFileUi): File {
        findExistingCachedFile(file)?.let { existing ->
            persistCachedFileMetadata(file, existing)
            syncReadyFileCachePath(file, existing.absolutePath)
            return existing
        }

        val infoHash = file.infoHash?.takeIf { it.isNotBlank() }
            ?: TorrentUriParser.parse(file.streamUri)?.hash
            ?: throw IOException("Source file is missing and has no torrent info-hash.")

        val packDir = packDirFor(file.packId)
        val cacheDir = File(packDir, "cache").apply { mkdirs() }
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
            )
        }

        if (!targetCacheFile.exists() || !targetCacheFile.isFile ||
            (targetCacheFile.length() <= 0L && file.size > 0L)
        ) {
            throw IOException("Cached file could not be verified on disk.")
        }

        persistCachedFileMetadata(file, targetCacheFile)
        syncReadyFileCachePath(file, targetCacheFile.absolutePath)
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

        val extractedEntries = safeZipExtractor.extract(cachedZipFile, extractDir)
            .filterNot { isMacOsMetadataEntry(it) }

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
                )
            } else {
                state
            }
        }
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
    ) {
        destFile.parentFile?.mkdirs()
        val partFile = File(destFile.parentFile, "${destFile.name}.part")
        val stream = torrentStreamProvider.openRangeStream(
            infoHash = infoHash,
            fileIndex = fileIndex,
            offset = 0L,
            length = expectedSize,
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
            moveFileSafely(partFile, destFile)
        } catch (t: Throwable) {
            runCatching { partFile.delete() }
            throw t
        }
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

                    if (headBytes.size < 16) {
                        val take = minOf(n, 16 - headBytes.size)
                        headBytes += buffer.copyOfRange(0, take)
                        if (isHtmlHeader(headBytes)) {
                            throw IOException("Source returned an HTML page instead of a .torrent or .zip file.")
                        }
                        detectedZipFromBytes = isZipMagic(headBytes)
                        detectedTorrentFromBytes = !detectedZipFromBytes && isTorrentMagic(headBytes)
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
            SourceFormat.ZIP -> ensureExtension(rawSafeName, ".zip")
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
        val len = candidate.length()
        if (expectedSize > 0L) return len == expectedSize
        return len > 0L
    }

    private fun expectedCacheFile(packId: String, fileIndex: Int, fileName: String): File {
        val cacheDir = File(packDirFor(packId), "cache")
        return File(cacheDir, "${fileIndex}_${sanitizeFileName(fileName)}")
    }

    private fun packDirFor(packId: String): File =
        File(File(context.filesDir, PACKS_ROOT_DIR), packId)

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
        fileName.endsWith(".zip", ignoreCase = true) ||
            mimeType.contains("zip", ignoreCase = true) -> SourceFormat.ZIP
        else -> SourceFormat.UNKNOWN
    }

    private fun resolveFinalFormat(
        fileName: String,
        mimeType: String,
        headBytes: ByteArray,
    ): SourceFormat = when {
        isZipMagic(headBytes) -> SourceFormat.ZIP
        isTorrentMagic(headBytes) -> SourceFormat.TORRENT
        else -> detectPreliminaryFormat(fileName, mimeType)
    }

    private fun isZipMagic(bytes: ByteArray): Boolean {
        if (bytes.size < 4) return false
        val b0 = bytes[0].toInt() and 0xFF
        val b1 = bytes[1].toInt() and 0xFF
        val b2 = bytes[2].toInt() and 0xFF
        val b3 = bytes[3].toInt() and 0xFF
        return b0 == 0x50 && b1 == 0x4B && (
            (b2 == 0x03 && b3 == 0x04) ||
                (b2 == 0x05 && b3 == 0x06) ||
                (b2 == 0x07 && b3 == 0x08)
            )
    }

    private fun isTorrentMagic(bytes: ByteArray): Boolean {
        if (bytes.size < 2) return false
        return bytes[0] == 'd'.code.toByte() && (bytes[1].toInt() and 0xFF) in '0'.code..'9'.code
    }

    private fun isHtmlHeader(bytes: ByteArray): Boolean {
        if (bytes.isEmpty()) return false
        val prefix = String(bytes, Charsets.UTF_8).trimStart().lowercase(Locale.ROOT)
        return prefix.startsWith("<!doctype") || prefix.startsWith("<html")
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

    private fun isMacOsMetadataEntry(entry: ExtractedZipEntry): Boolean {
        val norm = entry.relativePath.replace('\\', '/')
        return norm.startsWith("__MACOSX/", ignoreCase = true) ||
            entry.file.name.startsWith("._")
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

    private fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString(separator = "") { "%02x".format(it) }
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
