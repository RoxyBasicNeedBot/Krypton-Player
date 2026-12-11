package dev.roxy.kryptonplayer.core.torrent

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.roxy.kryptonplayer.core.common.Dispatcher
import dev.roxy.kryptonplayer.core.common.Logger
import dev.roxy.kryptonplayer.core.common.NextDispatchers
import dev.roxy.kryptonplayer.core.common.di.ApplicationScope
import dev.roxy.kryptonplayer.core.torrent.service.TorrentExtractService
import java.io.File
import java.io.IOException
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.SecureRandom
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.libtorrent4j.AlertListener
import org.libtorrent4j.AnnounceEntry
import org.libtorrent4j.Entry
import org.libtorrent4j.Priority
import org.libtorrent4j.SessionManager
import org.libtorrent4j.SessionParams
import org.libtorrent4j.SettingsPack
import org.libtorrent4j.Sha1Hash
import org.libtorrent4j.TorrentFlags
import org.libtorrent4j.TorrentHandle
import org.libtorrent4j.TorrentInfo
import org.libtorrent4j.TorrentStatus
import org.libtorrent4j.alerts.Alert
import org.libtorrent4j.alerts.AlertType
import org.libtorrent4j.alerts.MetadataReceivedAlert
import org.libtorrent4j.alerts.PieceFinishedAlert
import org.libtorrent4j.alerts.TorrentErrorAlert
import org.libtorrent4j.alerts.TorrentFinishedAlert
import org.libtorrent4j.swig.error_code
import org.libtorrent4j.swig.libtorrent
import org.libtorrent4j.swig.settings_pack

/**
 * Singleton BitTorrent session manager implementing [TorrentStreamProvider] on top of
 * `libtorrent4j`. Manages lazy session initialization, DHT state persistence, `.torrent`
 * metadata caching, 3-zone random-access streaming, and selective file downloads.
 */
@Singleton
class TorrentSessionManager @Inject constructor(
    @ApplicationContext private val context: Context,
    @Dispatcher(NextDispatchers.IO) private val ioDispatcher: CoroutineDispatcher,
    @ApplicationScope private val appScope: CoroutineScope,
) : TorrentStreamProvider, TorrentStreamCoordinator {

    companion object {
        private const val TAG = "TorrentSessionManager"
        private const val DEFAULT_LOW_UPLOAD_LIMIT_BYTES_PER_SEC = 16 * 1024
        private const val MAX_METADATA_BYTES = 10 * 1024 * 1024
        private const val CONNECTIONS_LIMIT = 200
        private const val ACTIVE_DOWNLOADS_LIMIT = 4
        private const val MAX_SAVED_DHT_NODES = 24
        private const val HANDLE_READY_POLL_MS = 25L
        private const val HANDLE_READY_MAX_ATTEMPTS = 40
        private const val DOWNLOAD_TICK_MS = 500L
        private const val PREFETCH_STALL_TIMEOUT_MS = 90_000L
        private const val PEER_ID_PREFIX = "-LT2000-"
        private const val PEER_ID_ALPHABET = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz"

        internal val CURATED_PUBLIC_TRACKERS = listOf(
            "udp://tracker.opentrackr.org:1337/announce",
            "udp://open.stealth.si:80/announce",
            "udp://tracker.torrent.eu.org:451/announce",
            "udp://exodus.desync.com:6969/announce",
            "udp://tracker.dler.org:6969/announce",
            "udp://open.demonii.com:1337/announce",
            "udp://explodie.org:6969/announce",
            "udp://tracker.openbittorrent.com:6969/announce",
            "https://tracker.tamersunion.org:443/announce",
            "https://tracker.gbitt.info:443/announce",
        )

        private val DEFAULT_DHT_BOOTSTRAP_NODES = listOf(
            "router.bittorrent.com:6881",
            "dht.transmissionbt.com:6881",
            "router.utorrent.com:6881",
            "dht.aelitis.com:6881",
        )
    }

    private data class PieceKey(
        val infoHash: String,
        val pieceIndex: Int,
    )

    private data class ActiveTorrentEntry(
        val infoHash: String,
        val saveDir: File,
        val torrentInfo: TorrentInfo,
        val streamFileRefs: ConcurrentHashMap<Int, AtomicInteger> = ConcurrentHashMap(),
        val downloadFileRefs: ConcurrentHashMap<Int, AtomicInteger> = ConcurrentHashMap(),
        val isSequential: AtomicBoolean = AtomicBoolean(false),
    ) {
        fun totalRefCount(): Int =
            streamFileRefs.values.sumOf { it.get() } + downloadFileRefs.values.sumOf { it.get() }

        fun activeFileIndices(): Set<Int> {
            val active = HashSet<Int>()
            streamFileRefs.forEach { (idx, count) -> if (count.get() > 0) active.add(idx) }
            downloadFileRefs.forEach { (idx, count) -> if (count.get() > 0) active.add(idx) }
            return active
        }
    }

    private val torrentRootDir: File by lazy { File(context.filesDir, "torrent") }
    private val sessionStateFile: File by lazy { File(torrentRootDir, "session.state") }
    private val metaDir: File by lazy { File(torrentRootDir, "meta") }
    private val tempMetaDir: File by lazy { File(torrentRootDir, "tmp_meta") }
    private val dataDir: File by lazy { File(torrentRootDir, "data") }

    private val sessionMutex = Mutex()
    private val perTorrentMutexes = ConcurrentHashMap<String, Mutex>()

    @Volatile
    private var sessionManager: SessionManager? = null

    @Volatile
    var stopSeedingOnCompletion: Boolean = true

    @Volatile
    private var maxUploadRateBytesPerSec: Int = DEFAULT_LOW_UPLOAD_LIMIT_BYTES_PER_SEC

    @Volatile
    private var privacyConfig: TorrentPrivacyConfig = TorrentPrivacyConfig()

    @Volatile
    private var sessionPeerFingerprint: ByteArray = generateRandomPeerFingerprint()

    private val metadataCache = ConcurrentHashMap<String, TorrentPackMetadata>()
    private val torrentInfoCache = ConcurrentHashMap<String, TorrentInfo>()
    private val pendingMetadataDeferreds =
        ConcurrentHashMap<String, CompletableDeferred<TorrentPackMetadata?>>()
    private val activeEntries = ConcurrentHashMap<String, ActiveTorrentEntry>()
    private val trackedHandles = ConcurrentHashMap<String, TorrentHandle>()
    private val pieceWaiters =
        ConcurrentHashMap<PieceKey, CopyOnWriteArrayList<CompletableDeferred<Unit>>>()
    private val progressSignals = ConcurrentHashMap<String, MutableSharedFlow<Unit>>()
    private val lastTorrentErrors = ConcurrentHashMap<String, String>()

    private val _activeDownloadsFlow =
        MutableStateFlow<Map<String, TorrentProgressSnapshot>>(emptyMap())
    val activeDownloadsFlow: StateFlow<Map<String, TorrentProgressSnapshot>> =
        _activeDownloadsFlow.asStateFlow()

    private val alertListener = object : AlertListener {
        override fun types(): IntArray = intArrayOf(
            AlertType.METADATA_RECEIVED.swig(),
            AlertType.PIECE_FINISHED.swig(),
            AlertType.TORRENT_FINISHED.swig(),
            AlertType.TORRENT_ERROR.swig(),
            AlertType.TORRENT_REMOVED.swig(),
        )

        override fun alert(alert: Alert<*>) {
            when (alert) {
                is MetadataReceivedAlert -> handleMetadataReceived(alert)
                is PieceFinishedAlert -> handlePieceFinished(alert)
                is TorrentFinishedAlert -> handleTorrentFinished(alert)
                is TorrentErrorAlert -> handleTorrentError(alert)
                else -> {
                    if (alert.type() == AlertType.TORRENT_REMOVED) {
                        // Signal progress listeners if any handle was removed externally.
                        progressSignals.values.forEach { it.tryEmit(Unit) }
                    }
                }
            }
        }
    }

    /**
     * Configures seeding and upload bandwidth policy dynamically.
     *
     * Note: libtorrent interprets `upload_rate_limit = 0` as unlimited. When [maxUploadLimitBytesPerSec]
     * is `<= 0` and [stopOnCompletion] is `true`, active downloads use a minimal choke limit
     * (`16 KiB/s`) and seeding is paused immediately upon completion.
     */
    fun configureSeedingPolicy(
        stopOnCompletion: Boolean,
        maxUploadLimitBytesPerSec: Int = DEFAULT_LOW_UPLOAD_LIMIT_BYTES_PER_SEC,
    ) {
        stopSeedingOnCompletion = stopOnCompletion
        val effectiveLimit = if (maxUploadLimitBytesPerSec <= 0) {
            if (stopOnCompletion) DEFAULT_LOW_UPLOAD_LIMIT_BYTES_PER_SEC else 1
        } else {
            maxUploadLimitBytesPerSec
        }
        maxUploadRateBytesPerSec = effectiveLimit
        sessionManager?.takeIf { it.isRunning }?.uploadRateLimit(effectiveLimit)
    }

    /**
     * Updates the session privacy configuration and reapplies settings immediately when running.
     */
    override fun configurePrivacy(config: TorrentPrivacyConfig) {
        val changed = privacyConfig != config
        privacyConfig = config
        if (changed && config.randomizePeerIdentity) {
            sessionPeerFingerprint = generateRandomPeerFingerprint()
        }
        val sm = sessionManager?.takeIf { it.isRunning } ?: return
        runCatching {
            sm.applySettings(buildSettingsPack())
        }.onFailure { err ->
            Logger.logError(TAG, "Failed to apply torrent privacy settings: ${err.message}")
        }
    }

    override fun getPrivacyConfig(): TorrentPrivacyConfig = privacyConfig

    override fun releaseHandle(infoHash: String, deleteFiles: Boolean) {
        val normalized = normalizeInfoHash(infoHash)
        if (activeEntries[normalized]?.totalRefCount() == 0) {
            pauseOrCancel(normalized, deleteFiles)
        }
    }

    override suspend fun resolveMetadataFromMagnet(
        magnetUri: String,
        timeoutMs: Long,
    ): TorrentPackMetadata? = withContext(ioDispatcher) {
        val trimmed = magnetUri.trim()
        if (!trimmed.startsWith("magnet:?", ignoreCase = true)) {
            Logger.logError(TAG, "Invalid magnet URI prefix")
            return@withContext null
        }

        val hydratedUri = hydrateMagnetTrackers(trimmed)
        val ec = error_code()
        val params = libtorrent.parse_magnet_uri(hydratedUri, ec)
        if (ec.value() != 0) {
            Logger.logError(TAG, "Failed to parse magnet URI: ${ec.message()}")
            return@withContext null
        }

        val infoHashes = params.getInfo_hashes()
        val v1Hex = if (infoHashes.has_v1()) normalizeInfoHash(Sha1Hash(infoHashes.getV1()).toHex()) else null
        val infoHash = v1Hex ?: run {
            Logger.logError(TAG, "Magnet URI contains no valid v1 info-hash")
            return@withContext null
        }

        getCachedMetadata(infoHash)?.let { return@withContext it }

        val sm = ensureSessionStarted()

        // Reuse already-loaded metadata if the torrent handle is active in the session.
        findHandle(sm, infoHash)?.let { existingHandle ->
            val existingInfo = runCatching { existingHandle.torrentFile() }.getOrNull()
            if (existingInfo != null && existingInfo.isValid) {
                return@withContext buildAndStoreMetadata(infoHash, existingInfo)
            }
        }

        tempMetaDir.mkdirs()
        val timeoutSeconds = (timeoutMs / 1000L).coerceIn(5L, 180L).toInt()
        val rawTorrentBytes = runCatching {
            sm.fetchMagnet(hydratedUri, timeoutSeconds, tempMetaDir)
        }.onFailure { err ->
            Logger.logError(TAG, "fetchMagnet failed for $infoHash: ${err.message}")
        }.getOrNull()

        if (rawTorrentBytes == null || rawTorrentBytes.isEmpty()) {
            return@withContext null
        }

        val ti = runCatching { TorrentInfo.bdecode(rawTorrentBytes) }.getOrNull()
        if (ti == null || !ti.isValid) {
            Logger.logError(TAG, "Decoded fetchMagnet metadata is invalid for $infoHash")
            return@withContext null
        }

        val resolvedHash = extractInfoHash(ti) ?: infoHash
        persistRawTorrentBytes(resolvedHash, rawTorrentBytes)
        buildAndStoreMetadata(resolvedHash, ti)
    }

    override suspend fun resolveMetadataFromTorrentFile(
        torrentFilePath: String,
    ): TorrentPackMetadata? = withContext(ioDispatcher) {
        val file = File(torrentFilePath)
        if (!file.exists() || !file.isFile) {
            Logger.logError(TAG, "Torrent file not found: $torrentFilePath")
            return@withContext null
        }

        val ti = runCatching { TorrentInfo(file) }.getOrNull()
        if (ti == null || !ti.isValid) {
            Logger.logError(TAG, "Failed to decode torrent file: $torrentFilePath")
            return@withContext null
        }

        val infoHash = extractInfoHash(ti) ?: return@withContext null
        cacheTorrentInfo(infoHash, ti, rawSourceFile = file)
    }

    override fun getCachedMetadata(infoHash: String): TorrentPackMetadata? {
        val normalized = normalizeInfoHash(infoHash)
        metadataCache[normalized]?.let { return it }

        val cachedTorrentFile = File(metaDir, "$normalized.torrent")
        if (!cachedTorrentFile.exists() || !cachedTorrentFile.isFile) return null

        val ti = runCatching { TorrentInfo(cachedTorrentFile) }.getOrNull()
        if (ti == null || !ti.isValid) return null

        return buildAndStoreMetadata(normalized, ti)
    }

    override suspend fun openRangeStream(
        infoHash: String,
        fileIndex: Int,
        offset: Long,
        length: Long,
    ): TorrentByteStream? = withContext(ioDispatcher) {
        val normalized = normalizeInfoHash(infoHash)
        if (offset < 0L) return@withContext null

        val mutex = perTorrentMutexes.computeIfAbsent(normalized) { Mutex() }
        val setup = mutex.withLock {
            val sm = ensureSessionStarted()
            val ti = loadTorrentInfo(normalized) ?: return@withLock null
            val fs = ti.files()
            if (fileIndex < 0 || fileIndex >= fs.numFiles() || fs.padFileAt(fileIndex)) {
                return@withLock null
            }

            val fileSize = fs.fileSize(fileIndex)
            if (fileSize <= 0L || offset >= fileSize) {
                return@withLock null
            }

            val pieceLength = ti.pieceLength().toLong()
            val numPieces = ti.numPieces()
            if (pieceLength <= 0L || numPieces <= 0) {
                return@withLock null
            }

            val saveDir = activeEntries[normalized]?.saveDir ?: File(dataDir, normalized)
            val handle = ensureTorrentActiveLocked(
                sm = sm,
                infoHash = normalized,
                ti = ti,
                fileIndex = fileIndex,
                saveDir = saveDir,
                sequential = true,
                isStream = true,
            ) ?: return@withLock null

            val relativePath = fs.filePath(fileIndex)
            val fileName = fs.fileName(fileIndex).takeIf { it.isNotBlank() }
                ?: relativePath.substringAfterLast('/').substringAfterLast('\\')
            val targetFile = File(saveDir, relativePath)
            val effectiveLength = if (length <= 0L) {
                fileSize - offset
            } else {
                minOf(length, fileSize - offset)
            }

            TorrentRandomAccessStream(
                infoHash = normalized,
                fileIndex = fileIndex,
                handle = handle,
                targetFile = targetFile,
                totalSize = fileSize,
                fileName = fileName,
                mimeType = inferTorrentMimeType(fileName),
                fileGlobalOffset = fs.fileOffset(fileIndex),
                pieceLength = pieceLength,
                numPieces = numPieces,
                startOffset = offset,
                rangeLength = effectiveLength,
                coordinator = this@TorrentSessionManager,
            )
        }
        setup
    }

    override fun downloadFile(
        infoHash: String,
        fileIndex: Int,
        destDir: File?,
    ): Flow<TorrentProgressSnapshot> = flow {
        val normalized = normalizeInfoHash(infoHash)
        val mutex = perTorrentMutexes.computeIfAbsent(normalized) { Mutex() }

        var expectedFileSize = 0L
        val handle = mutex.withLock {
            val sm = ensureSessionStarted()
            val ti = loadTorrentInfo(normalized) ?: return@withLock null
            val fs = ti.files()
            if (fileIndex < 0 || fileIndex >= fs.numFiles() || fs.padFileAt(fileIndex)) {
                return@withLock null
            }
            expectedFileSize = fs.fileSize(fileIndex)
            val targetDir = destDir ?: File(dataDir, normalized)
            ensureTorrentActiveLocked(
                sm = sm,
                infoHash = normalized,
                ti = ti,
                fileIndex = fileIndex,
                saveDir = targetDir,
                sequential = false,
                isStream = false,
            )
        }

        if (handle == null) {
            emit(
                TorrentProgressSnapshot(
                    infoHash = normalized,
                    state = "ERROR",
                    progress = 0f,
                    downloadRateBytesPerSec = 0L,
                    uploadRateBytesPerSec = 0L,
                    numPeers = 0,
                    numSeeds = 0,
                    totalWantedBytes = 0L,
                    totalWantedDoneBytes = 0L,
                    errorMessage = "Invalid torrent metadata or file index $fileIndex",
                ),
            )
            return@flow
        }

        lastTorrentErrors.remove(normalized)
        TorrentExtractService.start(context)

        val signalFlow = progressSignals.computeIfAbsent(normalized) {
            MutableSharedFlow(
                replay = 0,
                extraBufferCapacity = 16,
                onBufferOverflow = BufferOverflow.DROP_OLDEST,
            )
        }

        try {
            while (currentCoroutineContext().isActive) {
                val snapshot = buildProgressSnapshot(normalized, handle, fileIndex, expectedFileSize)
                updateActiveDownloadEntry(normalized, snapshot)
                emit(snapshot)

                if (snapshot.errorMessage != null) {
                    break
                }
                if (snapshot.progress >= 1f || isFileCompleted(handle, fileIndex, expectedFileSize)) {
                    val doneSnapshot = snapshot.copy(state = "FINISHED", progress = 1f)
                    updateActiveDownloadEntry(normalized, doneSnapshot)
                    emit(doneSnapshot)
                    break
                }

                // Wait for alert signal or periodic refresh tick without CPU spinning.
                withTimeoutOrNull(DOWNLOAD_TICK_MS) {
                    signalFlow.first()
                }
            }
        } finally {
            removeActiveDownloadEntry(normalized)
            releaseFileInterest(normalized, fileIndex, isStream = false)
            persistSessionState()
        }
    }.flowOn(ioDispatcher)

    override suspend fun prefetchFiles(
        infoHash: String,
        fileIndices: List<Int>,
        destDir: File,
        onFileReady: suspend (fileIndex: Int, file: File) -> Unit,
    ) {
        withContext(ioDispatcher) {
        val normalized = normalizeInfoHash(infoHash)
        val requested = fileIndices.distinct()
        if (requested.isEmpty()) return@withContext

        destDir.mkdirs()
        val mutex = perTorrentMutexes.computeIfAbsent(normalized) { Mutex() }

        val targetInfoMap = HashMap<Int, Pair<String, Long>>()
        val remaining = ArrayList<Int>()
        var backingDir = File(dataDir, normalized)

        val handle = mutex.withLock {
            val sm = ensureSessionStarted()
            val ti = loadTorrentInfo(normalized) ?: return@withLock null
            val fs = ti.files()
            backingDir = activeEntries[normalized]?.saveDir ?: File(dataDir, normalized)

            for (idx in requested) {
                if (idx < 0 || idx >= fs.numFiles() || fs.padFileAt(idx)) continue
                val relPath = fs.filePath(idx)
                val size = fs.fileSize(idx).coerceAtLeast(0L)
                val safeLeaf = sanitizeTorrentLeafName(
                    fs.fileName(idx).takeIf { it.isNotBlank() }
                        ?: relPath.substringAfterLast('/').substringAfterLast('\\')
                )
                val exportedFile = File(destDir, "${idx}_$safeLeaf")
                if (exportedFile.exists() && exportedFile.length() > 0L && (size <= 0L || exportedFile.length() >= size)) {
                    targetInfoMap[idx] = relPath to size
                    continue
                }
                val backingFile = File(backingDir, relPath)
                if (backingFile.exists() && size > 0L && backingFile.length() >= size) {
                    val activeEntry = activeEntries[normalized]
                    val alreadyHasHandleDone = activeEntry != null && findHandle(sm, normalized)
                        ?.takeIf { it.isValid }
                        ?.let { isFileCompleted(it, idx, size) } == true
                    if (alreadyHasHandleDone) {
                        targetInfoMap[idx] = relPath to size
                        continue
                    }
                }
                targetInfoMap[idx] = relPath to size
                remaining.add(idx)
            }

            if (remaining.isEmpty()) return@withLock null

            ensureTorrentFilesActiveLocked(
                sm = sm,
                infoHash = normalized,
                ti = ti,
                fileIndices = remaining,
                saveDir = backingDir,
                sequential = false,
                isStream = false,
            )
        }

        // Notify caller immediately for any files already present on disk.
        for (idx in requested) {
            if (idx !in remaining) {
                val (relPath, size) = targetInfoMap[idx] ?: continue
                val exportedFile = ensureExportedPrefetchFile(backingDir, relPath, destDir, idx, size)
                if (exportedFile != null) {
                    runCatching { onFileReady(idx, exportedFile) }
                }
            }
        }

        if (handle == null || remaining.isEmpty()) return@withContext

        lastTorrentErrors.remove(normalized)
        TorrentExtractService.start(context)

        val signalFlow = progressSignals.computeIfAbsent(normalized) {
            MutableSharedFlow(
                replay = 0,
                extraBufferCapacity = 16,
                onBufferOverflow = BufferOverflow.DROP_OLDEST,
            )
        }

        val pendingSet = remaining.toMutableSet()
        var lastByteTotal = -1L
        var lastProgressAt = System.currentTimeMillis()

        try {
            while (currentCoroutineContext().isActive && pendingSet.isNotEmpty()) {
                if (!handle.isValid) break

                val fileProgressArray = runCatching { handle.fileProgress() }.getOrNull()
                val snapshot = buildProgressSnapshot(normalized, handle, targetFileIndex = null, expectedFileSize = 0L)
                updateActiveDownloadEntry(normalized, snapshot)

                val aggregateDone = pendingSet.sumOf { idx -> fileProgressArray?.getOrNull(idx) ?: 0L }
                val now = System.currentTimeMillis()
                if (aggregateDone > lastByteTotal) {
                    lastByteTotal = aggregateDone
                    lastProgressAt = now
                }

                val finishedThisTick = ArrayList<Int>()
                for (idx in pendingSet) {
                    val (relPath, expectedSize) = targetInfoMap[idx] ?: continue
                    val doneBytes = fileProgressArray?.getOrNull(idx) ?: 0L
                    val completeByBytes = expectedSize <= 0L || doneBytes >= expectedSize
                    if (completeByBytes || isFileCompleted(handle, idx, expectedSize)) {
                        runCatching { handle.flushCache() }
                        val exported = exportCompletedPrefetchFile(
                            backingDir = backingDir,
                            relativePath = relPath,
                            destDir = destDir,
                            fileIndex = idx,
                            expectedSize = expectedSize,
                        )
                        if (exported != null) {
                            finishedThisTick.add(idx)
                            runCatching { onFileReady(idx, exported) }
                        }
                    }
                }
                pendingSet.removeAll(finishedThisTick.toSet())

                if (pendingSet.isEmpty() || snapshot.errorMessage != null) {
                    break
                }
                if (now - lastProgressAt >= PREFETCH_STALL_TIMEOUT_MS && snapshot.downloadRateBytesPerSec <= 0L) {
                    Logger.logError(TAG, "Prefetch stalled after ${PREFETCH_STALL_TIMEOUT_MS}ms for $normalized (${pendingSet.size} remaining, peers=${snapshot.numPeers})")
                    break
                }

                withTimeoutOrNull(DOWNLOAD_TICK_MS) {
                    signalFlow.first()
                }
            }
        } finally {
            removeActiveDownloadEntry(normalized)
            releaseFilesInterest(normalized, remaining, isStream = false)
            persistSessionState()
        }
        }
    }

    private suspend fun ensureExportedPrefetchFile(
        backingDir: File,
        relativePath: String,
        destDir: File,
        fileIndex: Int,
        expectedSize: Long,
    ): File? {
        val safeLeaf = sanitizeTorrentLeafName(relativePath.substringAfterLast('/').substringAfterLast('\\'))
        val destFile = File(destDir, "${fileIndex}_$safeLeaf")
        if (destFile.exists() && destFile.length() > 0L && (expectedSize <= 0L || destFile.length() >= expectedSize)) {
            return destFile
        }
        return exportCompletedPrefetchFile(backingDir, relativePath, destDir, fileIndex, expectedSize)
    }

    private suspend fun exportCompletedPrefetchFile(
        backingDir: File,
        relativePath: String,
        destDir: File,
        fileIndex: Int,
        expectedSize: Long,
    ): File? {
        val sourceFile = File(backingDir, relativePath)
        repeat(40) {
            if (sourceFile.exists() && sourceFile.length() > 0L && (expectedSize <= 0L || sourceFile.length() >= expectedSize)) {
                return@repeat
            }
            delay(25L)
        }
        if (!sourceFile.exists() || sourceFile.length() <= 0L) return null

        val safeLeaf = sanitizeTorrentLeafName(sourceFile.name)
        val destFile = File(destDir, "${fileIndex}_$safeLeaf")
        if (destFile.exists() && destFile.length() == sourceFile.length()) {
            return destFile
        }
        val partFile = File(destDir, "${destFile.name}.part")
        return runCatching {
            destDir.mkdirs()
            sourceFile.copyTo(partFile, overwrite = true)
            if (destFile.exists()) destFile.delete()
            if (!partFile.renameTo(destFile)) {
                partFile.copyTo(destFile, overwrite = true)
                partFile.delete()
            }
            destFile
        }.onFailure {
            runCatching { partFile.delete() }
        }.getOrNull()
    }

    private fun sanitizeTorrentLeafName(name: String): String =
        name.replace(Regex("[\\\\/:*?\"<>|\\r\\n\\t]"), "_").trim().ifBlank { "file" }

    override fun getProgressSnapshot(infoHash: String): TorrentProgressSnapshot? {
        val normalized = normalizeInfoHash(infoHash)
        val sm = sessionManager?.takeIf { it.isRunning } ?: return null
        val handle = findHandle(sm, normalized) ?: return null
        if (!handle.isValid) return null
        return buildProgressSnapshot(normalized, handle, targetFileIndex = null, expectedFileSize = 0L)
    }

    override fun pauseOrCancel(infoHash: String, deleteFiles: Boolean) {
        val normalized = normalizeInfoHash(infoHash)
        val sm = sessionManager
        val entry = activeEntries[normalized]
        val handle = sm?.takeIf { it.isRunning }?.let { findHandle(it, normalized) }

        if (handle != null && handle.isValid) {
            if (deleteFiles) {
                activeEntries.remove(normalized)
                trackedHandles.remove(normalized)
                removeActiveDownloadEntry(normalized)
                failWaitersForHash(normalized, IOException("Torrent cancelled"))
                runCatching { sm.remove(handle) }
                deleteEntryPayloadFiles(entry, normalized)
            } else {
                runCatching {
                    handle.unsetFlags(TorrentFlags.AUTO_MANAGED)
                    handle.pause()
                }
                removeActiveDownloadEntry(normalized)
            }
        } else if (deleteFiles) {
            activeEntries.remove(normalized)
            trackedHandles.remove(normalized)
            removeActiveDownloadEntry(normalized)
            failWaitersForHash(normalized, IOException("Torrent cancelled"))
            deleteEntryPayloadFiles(entry, normalized)
        }

        if (sm != null && sm.isRunning) {
            appScope.launch(ioDispatcher) { persistSessionState() }
        }
    }

    override fun purgeAllCache(): Long {
        val sm = sessionManager
        var reclaimedBytes = calculateDirectorySize(torrentRootDir)

        activeEntries.keys.toList().forEach { hash ->
            failWaitersForHash(hash, IOException("Torrent cache purged"))
        }
        activeEntries.clear()
        trackedHandles.clear()
        _activeDownloadsFlow.value = emptyMap()
        metadataCache.clear()
        torrentInfoCache.clear()
        lastTorrentErrors.clear()

        pendingMetadataDeferreds.entries.toList().forEach { (hash, deferred) ->
            pendingMetadataDeferreds.remove(hash, deferred)
            deferred.cancel()
        }

        if (sm != null && sm.isRunning) {
            runCatching {
                sm.removeListener(alertListener)
                sm.stop()
            }
        }
        sessionManager = null
        if (privacyConfig.randomizePeerIdentity) {
            sessionPeerFingerprint = generateRandomPeerFingerprint()
        }

        val remainingBytes = if (torrentRootDir.exists()) {
            torrentRootDir.deleteRecursively()
            if (torrentRootDir.exists()) calculateDirectorySize(torrentRootDir) else 0L
        } else {
            0L
        }
        reclaimedBytes = (reclaimedBytes - remainingBytes).coerceAtLeast(0L)
        return reclaimedBytes
    }

    override fun registerPieceWaiter(infoHash: String, pieceIndex: Int): CompletableDeferred<Unit> {
        val key = PieceKey(normalizeInfoHash(infoHash), pieceIndex)
        val deferred = CompletableDeferred<Unit>()
        pieceWaiters.computeIfAbsent(key) { CopyOnWriteArrayList() }.add(deferred)
        return deferred
    }

    override fun unregisterPieceWaiter(
        infoHash: String,
        pieceIndex: Int,
        waiter: CompletableDeferred<Unit>,
    ) {
        val key = PieceKey(normalizeInfoHash(infoHash), pieceIndex)
        pieceWaiters[key]?.let { list ->
            list.remove(waiter)
            if (list.isEmpty()) {
                pieceWaiters.remove(key, list)
            }
        }
    }

    override fun onStreamClosed(infoHash: String, fileIndex: Int) {
        val normalized = normalizeInfoHash(infoHash)
        appScope.launch(ioDispatcher) {
            releaseFileInterest(normalized, fileIndex, isStream = true)
        }
    }

    private suspend fun ensureSessionStarted(): SessionManager {
        sessionManager?.takeIf { it.isRunning }?.let { return it }

        return sessionMutex.withLock {
            sessionManager?.takeIf { it.isRunning }?.let { return@withLock it }

            ensureDirectories()
            val settings = buildSettingsPack()
            val params = SessionParams(settings)
            val sm = SessionManager()
            sm.addListener(alertListener)
            sm.start(params)
            sm.applySettings(buildSettingsPack())
            sessionManager = sm
            sm
        }
    }

    private fun buildSettingsPack(): SettingsPack {
        val config = privacyConfig
        val sandbox = config.sandboxEnabled
        val strictAnon = config.strictAnonymousMode

        val sp = SettingsPack()
        // Always enable libtorrent SSRF mitigation, HTTPS tracker validation, and DHT privacy.
        sp.setBoolean(settings_pack.bool_types.ssrf_mitigation.swigValue(), true)
        sp.setBoolean(settings_pack.bool_types.validate_https_trackers.swigValue(), true)
        sp.setBoolean(settings_pack.bool_types.always_send_user_agent.swigValue(), false)
        sp.setBoolean(settings_pack.bool_types.dht_privacy_lookups.swigValue(), true)
        sp.setBoolean(settings_pack.bool_types.dht_ignore_dark_internet.swigValue(), true)

        // Sandbox blocks LAN/router multicast and port-mapping leaks; strict anonymous disables DHT too.
        sp.setBoolean(settings_pack.bool_types.enable_lsd.swigValue(), !sandbox)
        sp.setBoolean(settings_pack.bool_types.enable_upnp.swigValue(), !sandbox)
        sp.setBoolean(settings_pack.bool_types.enable_natpmp.swigValue(), !sandbox)
        sp.setBoolean(settings_pack.bool_types.enable_dht.swigValue(), !strictAnon)
        sp.setBoolean(settings_pack.bool_types.anonymous_mode.swigValue(), strictAnon)

        val encPolicy = if (strictAnon) {
            settings_pack.enc_policy.pe_forced.swigValue()
        } else {
            settings_pack.enc_policy.pe_enabled.swigValue()
        }
        sp.setInteger(settings_pack.int_types.out_enc_policy.swigValue(), encPolicy)
        sp.setInteger(settings_pack.int_types.in_enc_policy.swigValue(), encPolicy)

        if (sandbox || strictAnon) {
            sp.setString(
                settings_pack.string_types.user_agent.swigValue(),
                if (strictAnon) "" else "libtorrent",
            )
            sp.setString(settings_pack.string_types.handshake_client_version.swigValue(), "")
        }
        if (config.randomizePeerIdentity) {
            sp.setPeerFingerprint(sessionPeerFingerprint)
        }

        sp.setBoolean(settings_pack.bool_types.announce_to_all_trackers.swigValue(), true)
        sp.setBoolean(settings_pack.bool_types.announce_to_all_tiers.swigValue(), true)
        sp.setInteger(settings_pack.int_types.connections_limit.swigValue(), CONNECTIONS_LIMIT)
        sp.setInteger(settings_pack.int_types.active_downloads.swigValue(), ACTIVE_DOWNLOADS_LIMIT)
        sp.setInteger(settings_pack.int_types.max_metadata_size.swigValue(), MAX_METADATA_BYTES)
        sp.uploadRateLimit(maxUploadRateBytesPerSec)

        if (!strictAnon) {
            val bootstrapNodes = buildDhtBootstrapList()
            if (bootstrapNodes.isNotEmpty()) {
                sp.setString(
                    settings_pack.string_types.dht_bootstrap_nodes.swigValue(),
                    bootstrapNodes.joinToString(","),
                )
            }
        }
        return sp
    }

    private fun generateRandomPeerFingerprint(): ByteArray {
        val prefix = PEER_ID_PREFIX.toByteArray(Charsets.US_ASCII)
        val result = ByteArray(20)
        prefix.copyInto(result)
        val random = SecureRandom()
        for (i in prefix.size until result.size) {
            result[i] = PEER_ID_ALPHABET[random.nextInt(PEER_ID_ALPHABET.length)].code.toByte()
        }
        return result
    }

    private fun buildDhtBootstrapList(): List<String> {
        val nodes = LinkedHashSet<String>()
        if (sessionStateFile.exists() && sessionStateFile.length() > 0L) {
            runCatching {
                val stateBytes = sessionStateFile.readBytes()
                val rootDict = Entry.bdecode(stateBytes).dictionary()
                val dhtStateDict = rootDict["dht-state"]?.dictionary()
                val compactNodesEntry = dhtStateDict?.get("nodes")
                if (compactNodesEntry != null) {
                    parseCompactIpv4NodesFromBencodedEntry(compactNodesEntry.bencode())
                        .take(MAX_SAVED_DHT_NODES)
                        .forEach { nodes.add(it) }
                }
            }
        }
        nodes.addAll(DEFAULT_DHT_BOOTSTRAP_NODES)
        return nodes.toList()
    }

    private fun parseCompactIpv4NodesFromBencodedEntry(bencoded: ByteArray): List<String> {
        val colonIndex = bencoded.indexOf(':'.code.toByte())
        if (colonIndex <= 0) return emptyList()
        val lengthStr = String(bencoded, 0, colonIndex, Charsets.US_ASCII)
        val byteLen = lengthStr.toIntOrNull() ?: return emptyList()
        val start = colonIndex + 1
        if (byteLen <= 0 || start + byteLen > bencoded.size) return emptyList()

        val result = ArrayList<String>()
        var idx = start
        val end = start + byteLen
        while (idx + 6 <= end) {
            val a = bencoded[idx].toInt() and 0xFF
            val b = bencoded[idx + 1].toInt() and 0xFF
            val c = bencoded[idx + 2].toInt() and 0xFF
            val d = bencoded[idx + 3].toInt() and 0xFF
            val port = ((bencoded[idx + 4].toInt() and 0xFF) shl 8) or (bencoded[idx + 5].toInt() and 0xFF)
            if (port in 1..65535 && !(a == 0 && b == 0 && c == 0 && d == 0)) {
                result.add("$a.$b.$c.$d:$port")
            }
            idx += 6
        }
        return result
    }

    private fun ensureDirectories() {
        listOf(torrentRootDir, metaDir, tempMetaDir, dataDir).forEach { it.mkdirs() }
        listOf(torrentRootDir, dataDir).forEach(::ensureNoMediaMarker)
    }

    private fun ensureNoMediaMarker(dir: File) {
        runCatching {
            File(dir, ".nomedia").takeIf { !it.exists() }?.createNewFile()
        }
    }

    private fun persistSessionState() {
        val sm = sessionManager?.takeIf { it.isRunning } ?: return
        val bytes = runCatching { sm.saveState() }.getOrNull() ?: return
        if (bytes.isEmpty()) return

        runCatching {
            ensureDirectories()
            val tmpFile = File(torrentRootDir, "session.state.tmp")
            tmpFile.writeBytes(bytes)
            if (!tmpFile.renameTo(sessionStateFile)) {
                sessionStateFile.writeBytes(bytes)
                tmpFile.delete()
            }
        }.onFailure { err ->
            Logger.logError(TAG, "Failed to persist session state: ${err.message}")
        }
    }

    private suspend fun ensureTorrentActiveLocked(
        sm: SessionManager,
        infoHash: String,
        ti: TorrentInfo,
        fileIndex: Int,
        saveDir: File,
        sequential: Boolean,
        isStream: Boolean,
    ): TorrentHandle? = ensureTorrentFilesActiveLocked(
        sm = sm,
        infoHash = infoHash,
        ti = ti,
        fileIndices = listOf(fileIndex),
        saveDir = saveDir,
        sequential = sequential,
        isStream = isStream,
    )

    private suspend fun ensureTorrentFilesActiveLocked(
        sm: SessionManager,
        infoHash: String,
        ti: TorrentInfo,
        fileIndices: Collection<Int>,
        saveDir: File,
        sequential: Boolean,
        isStream: Boolean,
    ): TorrentHandle? {
        saveDir.mkdirs()

        val existingEntry = activeEntries[infoHash]
        var handle = findHandle(sm, infoHash)

        // If caller explicitly targets a new directory and no streams/downloads are open, re-attach there.
        if (existingEntry != null &&
            existingEntry.saveDir.absolutePath != saveDir.absolutePath &&
            existingEntry.totalRefCount() == 0
        ) {
            if (handle != null && handle.isValid) {
                runCatching { sm.remove(handle) }
                handle = null
            }
            activeEntries.remove(infoHash)
        }

        val entry = activeEntries.computeIfAbsent(infoHash) {
            ActiveTorrentEntry(
                infoHash = infoHash,
                saveDir = saveDir,
                torrentInfo = ti,
            )
        }

        val map = if (isStream) entry.streamFileRefs else entry.downloadFileRefs
        for (idx in fileIndices) {
            map.computeIfAbsent(idx) { AtomicInteger(0) }.incrementAndGet()
        }
        if (sequential) {
            entry.isSequential.set(true)
        }

        val priorities = computePriorityArray(ti.files().numFiles(), entry.activeFileIndices())
        var newlyAdded = false

        if (handle == null || !handle.isValid) {
            newlyAdded = true
            val baseFlags = if (entry.isSequential.get()) {
                TorrentFlags.AUTO_MANAGED.or_(TorrentFlags.SEQUENTIAL_DOWNLOAD)
            } else {
                TorrentFlags.AUTO_MANAGED
            }
            runCatching {
                sm.download(ti, entry.saveDir, null, priorities, null, baseFlags)
            }.onFailure { err ->
                Logger.logError(TAG, "Failed to start torrent download for $infoHash: ${err.message}")
                rollbackFilesInterest(entry, fileIndices, isStream)
                return null
            }

            repeat(HANDLE_READY_MAX_ATTEMPTS) {
                handle = findHandle(sm, infoHash)
                if (handle != null && handle.isValid) return@repeat
                delay(HANDLE_READY_POLL_MS)
            }
        } else {
            runCatching {
                handle.prioritizeFiles(priorities)
                if (entry.isSequential.get()) {
                    handle.setFlags(TorrentFlags.SEQUENTIAL_DOWNLOAD)
                }
                handle.setFlags(TorrentFlags.AUTO_MANAGED)
                handle.resume()
            }
        }

        val activeHandle = handle
        if (activeHandle == null || !activeHandle.isValid) {
            rollbackFilesInterest(entry, fileIndices, isStream)
            return null
        }

        hydrateHandleTrackers(activeHandle, isPrivate = ti.isPrivate)
        if (newlyAdded) {
            runCatching {
                activeHandle.forceReannounce()
                if (!privacyConfig.strictAnonymousMode) {
                    activeHandle.forceDHTAnnounce()
                }
            }
        }
        trackedHandles[infoHash] = activeHandle
        return activeHandle
    }

    private fun rollbackFileInterest(
        entry: ActiveTorrentEntry,
        fileIndex: Int,
        isStream: Boolean,
    ) {
        rollbackFilesInterest(entry, listOf(fileIndex), isStream)
    }

    private fun rollbackFilesInterest(
        entry: ActiveTorrentEntry,
        fileIndices: Collection<Int>,
        isStream: Boolean,
    ) {
        val map = if (isStream) entry.streamFileRefs else entry.downloadFileRefs
        for (idx in fileIndices) {
            map[idx]?.updateAndGet { current -> (current - 1).coerceAtLeast(0) }
        }
    }

    private suspend fun releaseFileInterest(
        infoHash: String,
        fileIndex: Int,
        isStream: Boolean,
    ) {
        releaseFilesInterest(infoHash, listOf(fileIndex), isStream)
    }

    private suspend fun releaseFilesInterest(
        infoHash: String,
        fileIndices: Collection<Int>,
        isStream: Boolean,
    ) {
        val mutex = perTorrentMutexes.computeIfAbsent(infoHash) { Mutex() }
        mutex.withLock {
            val entry = activeEntries[infoHash] ?: return@withLock
            rollbackFilesInterest(entry, fileIndices, isStream)

            val activeIndices = entry.activeFileIndices()
            val sm = sessionManager?.takeIf { it.isRunning } ?: return@withLock
            val handle = findHandle(sm, infoHash)?.takeIf { it.isValid } ?: return@withLock

            if (activeIndices.isEmpty()) {
                if (stopSeedingOnCompletion) {
                    runCatching {
                        handle.unsetFlags(TorrentFlags.AUTO_MANAGED)
                        handle.pause()
                    }
                }
            } else {
                val priorities = computePriorityArray(entry.torrentInfo.files().numFiles(), activeIndices)
                runCatching { handle.prioritizeFiles(priorities) }
            }
        }
    }

    private fun computePriorityArray(numFiles: Int, activeIndices: Set<Int>): Array<Priority> {
        val priorities = Priority.array(Priority.IGNORE, numFiles)
        for (idx in activeIndices) {
            if (idx in 0 until numFiles) {
                priorities[idx] = Priority.TOP_PRIORITY
            }
        }
        return priorities
    }

    private fun loadTorrentInfo(infoHash: String): TorrentInfo? {
        torrentInfoCache[infoHash]?.takeIf { it.isValid }?.let { return it }

        val cachedFile = File(metaDir, "$infoHash.torrent")
        if (!cachedFile.exists() || !cachedFile.isFile) return null

        val ti = runCatching { TorrentInfo(cachedFile) }.getOrNull() ?: return null
        if (!ti.isValid) return null

        torrentInfoCache[infoHash] = ti
        return ti
    }

    private fun persistRawTorrentBytes(infoHash: String, rawBytes: ByteArray) {
        val normalized = normalizeInfoHash(infoHash)
        runCatching {
            ensureDirectories()
            val destFile = File(metaDir, "$normalized.torrent")
            destFile.writeBytes(rawBytes)
        }.onFailure { err ->
            Logger.logError(TAG, "Failed to persist .torrent bytes for $normalized: ${err.message}")
        }
    }

    private fun cacheTorrentInfo(
        infoHash: String,
        ti: TorrentInfo,
        rawSourceFile: File? = null,
    ): TorrentPackMetadata {
        val normalized = normalizeInfoHash(infoHash)
        val metadata = buildAndStoreMetadata(normalized, ti)

        if (rawSourceFile != null && rawSourceFile.exists()) {
            runCatching {
                ensureDirectories()
                val destFile = File(metaDir, "$normalized.torrent")
                rawSourceFile.copyTo(destFile, overwrite = true)
            }.onFailure { err ->
                Logger.logError(TAG, "Failed to persist .torrent cache for $normalized: ${err.message}")
            }
        }

        return metadata
    }

    private fun buildAndStoreMetadata(infoHash: String, ti: TorrentInfo): TorrentPackMetadata {
        torrentInfoCache[infoHash] = ti
        val fs = ti.files()
        val fileList = ArrayList<TorrentFileMetadata>(fs.numFiles())
        var totalPayloadBytes = 0L

        for (i in 0 until fs.numFiles()) {
            if (fs.padFileAt(i)) continue
            val size = fs.fileSize(i).coerceAtLeast(0L)
            val relativePath = fs.filePath(i)
            val fileName = fs.fileName(i).takeIf { it.isNotBlank() }
                ?: relativePath.substringAfterLast('/').substringAfterLast('\\')
            totalPayloadBytes += size
            fileList.add(
                TorrentFileMetadata(
                    fileIndex = i,
                    relativePath = relativePath,
                    fileName = fileName,
                    size = size,
                    category = classifyMediaExtension(fileName),
                ),
            )
        }

        val packName = ti.name().takeIf { it.isNotBlank() } ?: infoHash
        val pack = TorrentPackMetadata(
            infoHash = infoHash,
            name = packName,
            totalSize = totalPayloadBytes.takeIf { it > 0L } ?: ti.totalSize(),
            files = fileList,
        )
        metadataCache[infoHash] = pack
        return pack
    }

    private fun handleMetadataReceived(alert: MetadataReceivedAlert) {
        val handle = alert.handle()
        if (!handle.isValid) return

        val ti = runCatching { handle.torrentFile() }.getOrNull()
        if (ti == null || !ti.isValid) return

        val infoHash = extractInfoHash(ti) ?: normalizeInfoHash(handle.infoHash().toHex())
        val metadata = cacheTorrentInfo(infoHash, ti)

        pendingMetadataDeferreds.remove(infoHash)?.complete(metadata)

        if (!activeEntries.containsKey(infoHash)) {
            appScope.launch(ioDispatcher) {
                if (!activeEntries.containsKey(infoHash) && handle.isValid) {
                    trackedHandles.remove(infoHash)
                    runCatching { sessionManager?.remove(handle) }
                }
                persistSessionState()
            }
        }
    }

    private fun handlePieceFinished(alert: PieceFinishedAlert) {
        val handle = alert.handle()
        if (!handle.isValid) return
        val infoHash = resolveHandleInfoHash(handle)
        val pieceIndex = alert.pieceIndex()

        pieceWaiters.remove(PieceKey(infoHash, pieceIndex))?.forEach { deferred ->
            deferred.complete(Unit)
        }
        progressSignals[infoHash]?.tryEmit(Unit)
    }

    private fun handleTorrentFinished(alert: TorrentFinishedAlert) {
        val handle = alert.handle()
        if (!handle.isValid) return
        val infoHash = resolveHandleInfoHash(handle)

        completeAllWaitersForHash(infoHash)
        progressSignals[infoHash]?.tryEmit(Unit)

        appScope.launch(ioDispatcher) {
            if (stopSeedingOnCompletion && handle.isValid) {
                runCatching {
                    handle.flushCache()
                    handle.unsetFlags(TorrentFlags.AUTO_MANAGED)
                    handle.pause()
                }
            }
            persistSessionState()
        }
    }

    private fun handleTorrentError(alert: TorrentErrorAlert) {
        val handle = alert.handle()
        val infoHash = if (handle.isValid) resolveHandleInfoHash(handle) else return
        val errorMsg = alert.message().takeIf { it.isNotBlank() } ?: "Torrent engine error"

        lastTorrentErrors[infoHash] = errorMsg
        pendingMetadataDeferreds.remove(infoHash)?.complete(null)
        failWaitersForHash(infoHash, IOException(errorMsg))
        progressSignals[infoHash]?.tryEmit(Unit)
    }

    private fun resolveHandleInfoHash(handle: TorrentHandle): String {
        val ti = runCatching { handle.torrentFile() }.getOrNull()
        if (ti != null && ti.isValid) {
            extractInfoHash(ti)?.let { return it }
        }
        return normalizeInfoHash(handle.infoHash().toHex())
    }

    private fun completeAllWaitersForHash(infoHash: String) {
        val keys = pieceWaiters.keys.filter { it.infoHash == infoHash }
        for (key in keys) {
            pieceWaiters.remove(key)?.forEach { it.complete(Unit) }
        }
    }

    private fun failWaitersForHash(infoHash: String, error: Throwable) {
        val keys = pieceWaiters.keys.filter { it.infoHash == infoHash }
        for (key in keys) {
            pieceWaiters.remove(key)?.forEach { it.completeExceptionally(error) }
        }
    }

    private fun buildProgressSnapshot(
        infoHash: String,
        handle: TorrentHandle,
        targetFileIndex: Int?,
        expectedFileSize: Long,
    ): TorrentProgressSnapshot {
        val status: TorrentStatus = handle.status()
        val statusError = runCatching<String?> {
            val ec = status.errorCode()
            if (ec.isError) ec.getMessage() else null
        }.getOrNull()
        val errorMessage = statusError ?: lastTorrentErrors[infoHash]

        val fileDoneBytes = if (targetFileIndex != null && expectedFileSize > 0L) {
            runCatching { handle.fileProgress().getOrNull(targetFileIndex) }.getOrNull()
        } else {
            null
        }

        val totalWanted = if (targetFileIndex != null && expectedFileSize > 0L) {
            expectedFileSize
        } else {
            status.totalWanted()
        }

        val totalWantedDone = fileDoneBytes ?: status.totalWantedDone()
        val progress = when {
            totalWanted > 0L -> (totalWantedDone.toFloat() / totalWanted.toFloat()).coerceIn(0f, 1f)
            else -> status.progress().coerceIn(0f, 1f)
        }

        return TorrentProgressSnapshot(
            infoHash = infoHash,
            state = status.state().name,
            progress = progress,
            downloadRateBytesPerSec = status.downloadRate().toLong().coerceAtLeast(0L),
            uploadRateBytesPerSec = status.uploadRate().toLong().coerceAtLeast(0L),
            numPeers = status.numPeers(),
            numSeeds = status.numSeeds(),
            totalWantedBytes = totalWanted,
            totalWantedDoneBytes = totalWantedDone,
            errorMessage = errorMessage,
        )
    }

    private fun isFileCompleted(
        handle: TorrentHandle,
        fileIndex: Int,
        expectedFileSize: Long,
    ): Boolean {
        if (!handle.isValid) return false
        if (expectedFileSize <= 0L) return true
        val status = handle.status()
        if (status.state() == TorrentStatus.State.FINISHED ||
            status.state() == TorrentStatus.State.SEEDING
        ) {
            return true
        }
        val done = runCatching { handle.fileProgress().getOrNull(fileIndex) }.getOrNull() ?: 0L
        return done >= expectedFileSize
    }

    private fun findHandle(sm: SessionManager, infoHash: String): TorrentHandle? {
        trackedHandles[infoHash]?.takeIf { it.isValid }?.let { return it }
        val sha1 = hexToSha1Hash(infoHash) ?: return null
        return runCatching { sm.find(sha1) }.getOrNull()?.takeIf { it.isValid }?.also {
            trackedHandles[infoHash] = it
        }
    }

    private fun extractInfoHash(ti: TorrentInfo): String? {
        val primary = runCatching { ti.infoHash()?.toHex() }.getOrNull()
        if (!primary.isNullOrBlank()) return normalizeInfoHash(primary)
        val infoHashes = runCatching { ti.infoHashes() }.getOrNull()
        val v1 = if (infoHashes?.hasV1() == true) {
            runCatching { infoHashes.v1?.toHex() }.getOrNull()
        } else {
            null
        }
        return v1?.takeIf { it.isNotBlank() }?.let(::normalizeInfoHash)
    }

    private fun hydrateHandleTrackers(
        handle: TorrentHandle,
        isPrivate: Boolean = runCatching { handle.torrentFile()?.isPrivate == true }.getOrDefault(false),
    ) {
        if (!handle.isValid) return
        val currentTrackers = runCatching { handle.trackers() }.getOrDefault(emptyList())
        val safeExisting = currentTrackers.filter { isSafePublicTrackerUrl(it.url().orEmpty()) }
        val removedUnsafe = safeExisting.size != currentTrackers.size

        if (isPrivate) {
            if (removedUnsafe) {
                runCatching { handle.replaceTrackers(safeExisting) }
            }
            return
        }

        val existingUrls = safeExisting.mapNotNull { it.url()?.trim()?.lowercase(Locale.US) }.toSet()
        val missingCurated = CURATED_PUBLIC_TRACKERS
            .filter(::isSafePublicTrackerUrl)
            .filter { it.lowercase(Locale.US) !in existingUrls }

        if (removedUnsafe) {
            val sanitizedTrackers = safeExisting + missingCurated.map(::AnnounceEntry)
            runCatching { handle.replaceTrackers(sanitizedTrackers) }
        } else {
            missingCurated.forEach { trackerUrl ->
                runCatching { handle.addTracker(AnnounceEntry(trackerUrl)) }
            }
        }
    }

    private fun deleteEntryPayloadFiles(entry: ActiveTorrentEntry?, infoHash: String) {
        val defaultDir = File(dataDir, infoHash)
        if (entry == null || entry.saveDir.absolutePath == defaultDir.absolutePath) {
            defaultDir.deleteRecursively()
            return
        }

        // For custom destination folders, delete only files owned by this torrent pack.
        val fs = entry.torrentInfo.files()
        for (i in 0 until fs.numFiles()) {
            val file = File(entry.saveDir, fs.filePath(i))
            if (file.exists()) {
                file.delete()
            }
        }
    }

    private fun updateActiveDownloadEntry(infoHash: String, snapshot: TorrentProgressSnapshot) {
        _activeDownloadsFlow.value = _activeDownloadsFlow.value.toMutableMap().apply {
            put(infoHash, snapshot)
        }
    }

    private fun removeActiveDownloadEntry(infoHash: String) {
        if (!_activeDownloadsFlow.value.containsKey(infoHash)) return
        _activeDownloadsFlow.value = _activeDownloadsFlow.value.toMutableMap().apply {
            remove(infoHash)
        }
    }

    private fun calculateDirectorySize(dir: File): Long {
        if (!dir.exists()) return 0L
        return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }
}

internal fun normalizeInfoHash(raw: String): String = raw.trim().lowercase(Locale.US)

internal fun hexToBytes20(hex: String): ByteArray? {
    val clean = normalizeInfoHash(hex)
    if (clean.length != 40) return null
    val bytes = ByteArray(20)
    for (i in 0 until 20) {
        val hi = Character.digit(clean[i * 2], 16)
        val lo = Character.digit(clean[i * 2 + 1], 16)
        if (hi < 0 || lo < 0) return null
        bytes[i] = ((hi shl 4) or lo).toByte()
    }
    return bytes
}

internal fun hexToSha1Hash(hex: String): Sha1Hash? {
    val bytes = hexToBytes20(hex) ?: return null
    return Sha1Hash.fromBytes(bytes)
}

private val ALLOWED_TRACKER_SCHEMES = setOf("udp", "http", "https", "ws", "wss")
private val BLOCKED_TRACKER_EXACT_HOSTS = setOf(
    "localhost",
    "local",
    "internal",
    "localdomain",
    "ip6-localhost",
    "ip6-loopback",
)
private val BLOCKED_TRACKER_SUFFIXES = listOf(".localhost", ".local", ".internal", ".localdomain")

/**
 * Validates that [rawUrl] uses an allowed tracker scheme and targets a public, non-local host/IP
 * so malicious `.torrent` or magnet trackers cannot trigger SSRF against loopback or LAN peers.
 */
internal fun isSafePublicTrackerUrl(rawUrl: String): Boolean {
    val trimmed = rawUrl.trim()
    if (trimmed.isEmpty() || trimmed.any { it.isWhitespace() || it.isISOControl() }) return false

    val uri = runCatching { URI(trimmed) }.getOrNull() ?: return false
    val scheme = uri.scheme?.lowercase(Locale.US) ?: return false
    if (scheme !in ALLOWED_TRACKER_SCHEMES) return false

    val rawHost = uri.host?.trim()?.lowercase(Locale.US)?.trimEnd('.') ?: return false
    if (rawHost.isEmpty()) return false

    val isBracketedIpv6 = rawHost.startsWith("[") && rawHost.endsWith("]")
    val host = if (isBracketedIpv6) {
        rawHost.substring(1, rawHost.length - 1).substringBefore('%')
    } else {
        rawHost
    }
    if (host.isEmpty()) return false

    if (isBracketedIpv6 || ':' in host) {
        val ipv6Bytes = parseIpv6Bytes(host) ?: return false
        return !isUnsafeIpv6Bytes(ipv6Bytes)
    }

    if (host in BLOCKED_TRACKER_EXACT_HOSTS || BLOCKED_TRACKER_SUFFIXES.any { host.endsWith(it) }) {
        return false
    }

    if (looksLikeNumericIpv4Host(host)) {
        val octets = parseIpv4Octets(host) ?: return false
        return !isUnsafeIpv4Octets(octets[0], octets[1], octets[2], octets[3])
    }

    return true
}

private fun looksLikeNumericIpv4Host(host: String): Boolean {
    val parts = host.split('.')
    if (parts.size !in 1..4) return false
    return parts.all { part ->
        part.isNotEmpty() && (
            part.all { it in '0'..'9' } ||
                (part.startsWith("0x") && part.length > 2 && part.drop(2).all { it in '0'..'9' || it in 'a'..'f' })
            )
    }
}

private fun parseIpv4Octets(host: String): IntArray? {
    val parts = host.split('.')
    if (parts.size !in 1..4) return null
    val values = LongArray(parts.size)
    for (i in parts.indices) {
        val p = parts[i]
        val parsed = when {
            p.startsWith("0x") -> p.drop(2).toLongOrNull(16)
            p.length > 1 && p.startsWith('0') -> {
                if (p.all { it in '0'..'7' }) p.toLongOrNull(8) else null
            }
            else -> p.toLongOrNull(10)
        } ?: return null
        if (parsed < 0L) return null
        values[i] = parsed
    }

    val lastIdx = values.lastIndex
    for (i in 0 until lastIdx) {
        if (values[i] > 255L) return null
    }
    val tailLimit = when (values.size) {
        1 -> 0xFFFFFFFFL
        2 -> 0xFFFFFFL
        3 -> 0xFFFFL
        else -> 0xFFL
    }
    if (values[lastIdx] > tailLimit) return null

    val tail = values[lastIdx]
    return when (values.size) {
        1 -> intArrayOf(
            ((tail shr 24) and 0xFFL).toInt(),
            ((tail shr 16) and 0xFFL).toInt(),
            ((tail shr 8) and 0xFFL).toInt(),
            (tail and 0xFFL).toInt(),
        )
        2 -> intArrayOf(
            values[0].toInt(),
            ((tail shr 16) and 0xFFL).toInt(),
            ((tail shr 8) and 0xFFL).toInt(),
            (tail and 0xFFL).toInt(),
        )
        3 -> intArrayOf(
            values[0].toInt(),
            values[1].toInt(),
            ((tail shr 8) and 0xFFL).toInt(),
            (tail and 0xFFL).toInt(),
        )
        else -> intArrayOf(values[0].toInt(), values[1].toInt(), values[2].toInt(), values[3].toInt())
    }
}

private fun isUnsafeIpv4Octets(a: Int, b: Int, c: Int, d: Int): Boolean {
    return a == 0 ||
        a == 10 ||
        (a == 100 && b in 64..127) ||
        a == 127 ||
        (a == 169 && b == 254) ||
        (a == 172 && b in 16..31) ||
        (a == 192 && b == 168) ||
        (a == 192 && b == 0 && c == 0) ||
        a >= 224 ||
        (a == 255 && b == 255 && c == 255 && d == 255)
}

private fun parseIpv6Bytes(ip: String): ByteArray? {
    var working = ip
    var ipv4Tail: IntArray? = null
    val lastColon = working.lastIndexOf(':')
    if (lastColon >= 0 && '.' in working.substring(lastColon + 1)) {
        val tail = working.substring(lastColon + 1)
        val parts = tail.split('.')
        if (parts.size != 4 || parts.any { it.isEmpty() || !it.all { ch -> ch in '0'..'9' } }) {
            return null
        }
        val octets = IntArray(4)
        for (i in 0 until 4) {
            val v = parts[i].toIntOrNull() ?: return null
            if (v !in 0..255) return null
            octets[i] = v
        }
        ipv4Tail = octets
        working = working.substring(0, lastColon + 1) + "0:0"
    }

    val doubleColonIdx = working.indexOf("::")
    if (doubleColonIdx != -1 && working.indexOf("::", doubleColonIdx + 2) != -1) return null

    val groups = ArrayList<Int>(8)
    if (doubleColonIdx == -1) {
        val rawGroups = working.split(':')
        if (rawGroups.size != 8) return null
        for (g in rawGroups) {
            groups.add(parseHex16(g) ?: return null)
        }
    } else {
        val leftStr = working.substring(0, doubleColonIdx)
        val rightStr = working.substring(doubleColonIdx + 2)
        val left = if (leftStr.isEmpty()) emptyList() else leftStr.split(':')
        val right = if (rightStr.isEmpty()) emptyList() else rightStr.split(':')
        val missingZeros = 8 - (left.size + right.size)
        if (missingZeros < 1) return null
        for (g in left) groups.add(parseHex16(g) ?: return null)
        repeat(missingZeros) { groups.add(0) }
        for (g in right) groups.add(parseHex16(g) ?: return null)
    }

    if (groups.size != 8) return null
    val bytes = ByteArray(16)
    for (i in 0 until 8) {
        bytes[i * 2] = ((groups[i] ushr 8) and 0xFF).toByte()
        bytes[i * 2 + 1] = (groups[i] and 0xFF).toByte()
    }
    if (ipv4Tail != null) {
        for (i in 0 until 4) {
            bytes[12 + i] = ipv4Tail[i].toByte()
        }
    }
    return bytes
}

private fun parseHex16(group: String): Int? {
    if (group.length !in 1..4) return null
    if (!group.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return null
    return group.toIntOrNull(16)
}

private fun isUnsafeIpv6Bytes(bytes: ByteArray): Boolean {
    val allZeroPrefix10 = (0 until 10).all { bytes[it] == 0.toByte() }
    val allZeroPrefix12 = allZeroPrefix10 && bytes[10] == 0.toByte() && bytes[11] == 0.toByte()
    // Unspecified (::) and loopback (::1)
    if (allZeroPrefix12 && bytes[12] == 0.toByte() && bytes[13] == 0.toByte() && bytes[14] == 0.toByte()) {
        val last = bytes[15].toInt() and 0xFF
        if (last == 0 || last == 1) return true
    }

    val b0 = bytes[0].toInt() and 0xFF
    val b1 = bytes[1].toInt() and 0xFF
    // Unique local (fc00::/7 -> fc00:, fd00:), link-local (fe80::/10), site-local (fec0::/10), multicast (ff00::/8)
    if ((b0 and 0xFE) == 0xFC) return true
    if (b0 == 0xFE && (b1 and 0xC0) == 0x80) return true
    if (b0 == 0xFE && (b1 and 0xC0) == 0xC0) return true
    if (b0 == 0xFF) return true

    // IPv4-mapped (::ffff:0:0/96), IPv4-compatible (::0:0/96), and NAT64 (64:ff9b::/96)
    val isIpv4Mapped = allZeroPrefix10 && bytes[10] == 0xFF.toByte() && bytes[11] == 0xFF.toByte()
    val isNat64 = b0 == 0x00 && b1 == 0x64 &&
        (bytes[2].toInt() and 0xFF) == 0xFF && (bytes[3].toInt() and 0xFF) == 0x9B &&
        (4 until 12).all { bytes[it] == 0.toByte() }
    if (isIpv4Mapped || allZeroPrefix12 || isNat64) {
        return isUnsafeIpv4Octets(
            bytes[12].toInt() and 0xFF,
            bytes[13].toInt() and 0xFF,
            bytes[14].toInt() and 0xFF,
            bytes[15].toInt() and 0xFF,
        )
    }

    return false
}

internal fun hydrateMagnetTrackers(magnetUri: String): String {
    val questionIdx = magnetUri.indexOf('?')
    val base = if (questionIdx >= 0) magnetUri.substring(0, questionIdx) else magnetUri
    val query = if (questionIdx >= 0) magnetUri.substring(questionIdx + 1) else ""

    val keptParams = ArrayList<String>()
    val existingTrackerKeys = HashSet<String>()
    val uniqueSafeTrackers = HashSet<String>()
    var strippedUnsafeTracker = false

    if (query.isNotEmpty()) {
        for (param in query.split('&')) {
            if (param.isEmpty()) continue
            val eqIdx = param.indexOf('=')
            if (eqIdx > 0 && param.substring(0, eqIdx).equals("tr", ignoreCase = true)) {
                val rawValue = param.substring(eqIdx + 1)
                val decoded = runCatching {
                    URLDecoder.decode(rawValue.replace("+", "%2B"), "UTF-8")
                }.getOrNull()
                if (decoded != null && isSafePublicTrackerUrl(decoded)) {
                    keptParams.add(param)
                    val lowerDecoded = decoded.trim().lowercase(Locale.US)
                    existingTrackerKeys.add(rawValue.lowercase(Locale.US))
                    existingTrackerKeys.add(lowerDecoded)
                    uniqueSafeTrackers.add(lowerDecoded)
                } else {
                    strippedUnsafeTracker = true
                }
            } else {
                keptParams.add(param)
            }
        }
    }

    if (uniqueSafeTrackers.size >= 3) {
        return if (!strippedUnsafeTracker) {
            magnetUri
        } else if (keptParams.isEmpty()) {
            base
        } else {
            "$base?${keptParams.joinToString("&")}"
        }
    }

    val safeExtras = TorrentSessionManager.CURATED_PUBLIC_TRACKERS.filter(::isSafePublicTrackerUrl)
    val builder = StringBuilder(base)
    var hasQuery = false
    if (keptParams.isNotEmpty()) {
        builder.append('?').append(keptParams.joinToString("&"))
        hasQuery = true
    }

    for (tracker in safeExtras) {
        val encoded = URLEncoder.encode(tracker, "UTF-8")
        if (encoded.lowercase(Locale.US) !in existingTrackerKeys &&
            tracker.lowercase(Locale.US) !in existingTrackerKeys
        ) {
            builder.append(if (hasQuery) "&tr=" else "?tr=").append(encoded)
            hasQuery = true
        }
    }
    return builder.toString()
}
