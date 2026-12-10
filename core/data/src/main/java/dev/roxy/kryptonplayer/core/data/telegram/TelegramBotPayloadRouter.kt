package dev.roxy.kryptonplayer.core.data.telegram

import android.content.Context
import android.net.Uri
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.roxy.kryptonplayer.core.data.archive.ExtractedZipEntry
import dev.roxy.kryptonplayer.core.data.archive.SafeZipExtractor
import dev.roxy.kryptonplayer.core.data.cache.TelegramCacheManager
import dev.roxy.kryptonplayer.core.data.network.NetworkConfig
import dev.roxy.kryptonplayer.core.data.network.models.TelegramVideoDto
import dev.roxy.kryptonplayer.core.data.reporting.MediaDiagnosticsTracker
import dev.roxy.kryptonplayer.core.data.tdlib.TdlibManager
import dev.roxy.kryptonplayer.core.data.tdlib.TelegramStreamingProxy
import dev.roxy.kryptonplayer.core.data.torrent.TorrentUriParser
import dev.roxy.kryptonplayer.core.database.dao.ExtractedMediaDao
import dev.roxy.kryptonplayer.core.database.entities.ExtractedMediaEntity
import dev.roxy.kryptonplayer.core.database.entities.ExtractedPackEntity
import dev.roxy.kryptonplayer.core.model.SubtitleStreamInfo
import dev.roxy.kryptonplayer.core.model.Video
import dev.roxy.kryptonplayer.core.torrent.ExtractedFileCategory
import dev.roxy.kryptonplayer.core.torrent.TorrentFileMetadata
import dev.roxy.kryptonplayer.core.torrent.TorrentPackMetadata
import dev.roxy.kryptonplayer.core.torrent.TorrentStreamProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.coroutineContext

enum class BotPayloadKind {
    MAGNET,
    TORRENT_FILE,
    ZIP_ARCHIVE,
    DIRECT_MEDIA,
}

data class TelegramPackStatus(
    val packId: String,
    val sourceType: String,
    val title: String,
    val totalSize: Long,
    val status: String,
    val progress: Float,
    val errorMessage: String? = null,
)

/**
 * Classifies Telegram bot payloads (magnet links, `.torrent` files, `.zip` archives, and direct media),
 * downloads and extracts packs client-side into scoped app storage, pairs sibling subtitles,
 * persists categorized media entries in Room, and maps extracted packs into domain [Video] items.
 */
@Singleton
class TelegramBotPayloadRouter @Inject constructor(
    @ApplicationContext private val context: Context,
    private val extractedMediaDao: ExtractedMediaDao,
    private val torrentStreamProvider: TorrentStreamProvider,
    private val safeZipExtractor: SafeZipExtractor,
    private val telegramStreamingProxy: TelegramStreamingProxy,
    private val tdlibManager: TdlibManager,
    private val telegramCacheManager: TelegramCacheManager,
    private val okHttpClient: OkHttpClient,
) {
    companion object {
        private const val TAG = "TelegramPayloadRouter"
        private const val PACKS_ROOT_DIR = "telegram_packs"
        private const val MAX_NESTED_ZIP_DEPTH = 2
        private const val STREAM_BUFFER_SIZE = 64 * 1024
        private const val PROGRESS_UPDATE_INTERVAL_MS = 500L
        private const val MAX_BOT_API_EDGE_FALLBACK_BYTES = 20L * 1024L * 1024L

        private val MAGNET_REGEX = Regex("""magnet:\?xt=[^\s"'<>]+""", RegexOption.IGNORE_CASE)
        private val BTIH_REGEX = Regex("""xt=urn:btih:([a-zA-Z0-9]+)""", RegexOption.IGNORE_CASE)
        private val SUBTITLE_EXTENSIONS = setOf("srt", "ass", "vtt", "ssa")
        private val SUBTITLE_FOLDER_NAMES = setOf("subs", "subtitles", "sub")
    }

    private val backgroundScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val packMutexes = ConcurrentHashMap<String, Mutex>()
    private val activePrefetchPackIds = ConcurrentHashMap.newKeySet<String>()
    private val deletedPacksPrefs by lazy {
        context.getSharedPreferences("telegram_deleted_packs", Context.MODE_PRIVATE)
    }
    private val packSourceIdsPrefs by lazy {
        context.getSharedPreferences("telegram_pack_sources", Context.MODE_PRIVATE)
    }
    private val packVersionPrefs by lazy {
        context.getSharedPreferences("telegram_pack_versions", Context.MODE_PRIVATE)
    }

    private val downloadHttpClient: OkHttpClient by lazy {
        okHttpClient.newBuilder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    fun classify(dto: TelegramVideoDto): BotPayloadKind {
        if (extractMagnetUri(dto) != null) {
            return BotPayloadKind.MAGNET
        }
        val mime = dto.mimeType?.trim().orEmpty()
        val name = dto.fileName?.trim().orEmpty()
        val sourceType = dto.sourceType?.trim().orEmpty()
        return when {
            mime.equals("application/x-bittorrent", ignoreCase = true) ||
                name.endsWith(".torrent", ignoreCase = true) ||
                sourceType.equals("torrent", ignoreCase = true) -> BotPayloadKind.TORRENT_FILE

            mime.contains("zip", ignoreCase = true) ||
                name.endsWith(".zip", ignoreCase = true) ||
                sourceType.equals("zip", ignoreCase = true) -> BotPayloadKind.ZIP_ARCHIVE

            else -> BotPayloadKind.DIRECT_MEDIA
        }
    }

    fun extractMagnetUri(dto: TelegramVideoDto): String? {
        val candidates = listOf(dto.magnetUri, dto.fileName, dto.fileId)
        for (candidate in candidates) {
            val trimmed = candidate?.trim()?.takeIf { it.isNotEmpty() } ?: continue
            val match = MAGNET_REGEX.find(trimmed)
            if (match != null) {
                return match.value
            }
        }
        return null
    }

    fun computePackId(
        dto: TelegramVideoDto,
        kind: BotPayloadKind = classify(dto),
    ): String {
        return when (kind) {
            BotPayloadKind.MAGNET -> {
                val magnetUri = extractMagnetUri(dto).orEmpty()
                val btih = BTIH_REGEX.find(magnetUri)?.groupValues?.getOrNull(1)?.lowercase(Locale.ROOT)
                if (!btih.isNullOrBlank()) {
                    "magnet_$btih"
                } else {
                    "magnet_${sha256Hex(magnetUri.ifBlank { dto.id ?: dto.fileId.orEmpty() }).take(32)}"
                }
            }

            BotPayloadKind.TORRENT_FILE,
            BotPayloadKind.ZIP_ARCHIVE -> {
                val keyMaterial = dto.fileId?.takeIf { it.isNotBlank() }
                    ?: dto.id?.takeIf { it.isNotBlank() }
                    ?: "${dto.chatId}:${dto.messageId}:${dto.fileName}:${dto.fileSize}"
                val prefix = if (kind == BotPayloadKind.TORRENT_FILE) "torrent" else "zip"
                "${prefix}_${sha256Hex(keyMaterial).take(32)}"
            }

            BotPayloadKind.DIRECT_MEDIA -> {
                val keyMaterial = dto.fileId ?: dto.id ?: "${dto.chatId}:${dto.messageId}:${dto.fileName}"
                "direct_${sha256Hex(keyMaterial).take(32)}"
            }
        }
    }

    /**
     * Routes a batch of DTOs asynchronously for non-direct payloads and immediately returns only [BotPayloadKind.DIRECT_MEDIA] DTOs.
     */
    fun routePayloadsAsync(
        dtos: List<TelegramVideoDto>,
        token: String = "",
    ): List<TelegramVideoDto> {
        val directDtos = ArrayList<TelegramVideoDto>(dtos.size)
        val packDtos = ArrayList<TelegramVideoDto>()
        for (dto in dtos) {
            if (classify(dto) == BotPayloadKind.DIRECT_MEDIA) {
                directDtos.add(dto)
            } else {
                packDtos.add(dto)
            }
        }
        if (packDtos.isNotEmpty()) {
            backgroundScope.launch {
                for (dto in packDtos) {
                    runCatching { routePayload(dto, token) }
                        .onFailure { t ->
                            if (t is CancellationException) throw t
                            Log.w(TAG, "Async payload route failed for ${dto.fileName ?: dto.fileId}: ${t.message}")
                        }
                }
            }
        }
        return directDtos
    }

    /**
     * Keeps `torrent://` artwork/gallery URIs directly Coil-addressable so [TorrentImageFetcherFactory] and
     * [TorrentVideoThumbnailFetcherFactory] handle images and video frame extraction without full HTTP reads.
     */
    fun resolveStreamingUrl(rawUrl: String?): String? {
        val raw = rawUrl?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return raw
    }

    /**
     * Registers [uri] with the loopback streaming proxy without leaking [TelegramStreamingProxy]'s `NanoHTTPD` supertype.
     */
    fun registerLoopbackProxyUri(uri: Uri): String = telegramStreamingProxy.registerUri(uri)

    /**
     * Routes a batch of DTOs suspending until all packs are processed and returns only [BotPayloadKind.DIRECT_MEDIA] DTOs.
     */
    suspend fun routePayloads(
        dtos: List<TelegramVideoDto>,
        token: String = "",
    ): List<TelegramVideoDto> {
        val directDtos = ArrayList<TelegramVideoDto>(dtos.size)
        for (dto in dtos) {
            if (classify(dto) == BotPayloadKind.DIRECT_MEDIA) {
                directDtos.add(dto)
            } else {
                routePayload(dto, token)
            }
        }
        return directDtos
    }

    /**
     * Classifies, deduplicates, downloads/resolves, extracts, and persists a single non-direct payload into Room.
     */
    suspend fun routePayload(
        dto: TelegramVideoDto,
        token: String = "",
    ): ExtractedPackEntity? {
        val kind = classify(dto)
        if (kind == BotPayloadKind.DIRECT_MEDIA) return null
        val packId = computePackId(dto, kind)
        val mutex = packMutexes.computeIfAbsent(packId) { Mutex() }

        return mutex.withLock {
            withContext(Dispatchers.IO) {
                recordPackSourceMetadata(packId, dto)
                if (isPackDeletedForDto(packId, dto)) {
                    return@withContext null
                }
                val existingPack = extractedMediaDao.getPack(packId)
                val existingMedia = if (existingPack != null) {
                    extractedMediaDao.getMediaForPack(packId)
                } else {
                    emptyList()
                }
                if (isPackAlreadyReady(kind, existingPack, existingMedia)) {
                    rewarmTorrentCacheIfNeeded(kind, existingPack!!, existingMedia)
                    return@withContext existingPack
                }

                val packDir = File(File(context.filesDir, PACKS_ROOT_DIR), packId).apply { mkdirs() }
                val sourceType = when (kind) {
                    BotPayloadKind.MAGNET -> ExtractedPackEntity.SOURCE_MAGNET
                    BotPayloadKind.TORRENT_FILE -> ExtractedPackEntity.SOURCE_TORRENT
                    BotPayloadKind.ZIP_ARCHIVE -> ExtractedPackEntity.SOURCE_ZIP
                    BotPayloadKind.DIRECT_MEDIA -> return@withContext null
                }
                val initialTitle = resolvePackTitle(dto, kind)
                val initialSourceUri = extractMagnetUri(dto) ?: dto.fileId ?: dto.fileName ?: packId
                val now = System.currentTimeMillis()
                val extractingPack = ExtractedPackEntity(
                    packId = packId,
                    sourceType = sourceType,
                    sourceUri = initialSourceUri,
                    infoHash = existingPack?.infoHash,
                    title = initialTitle,
                    totalSize = (dto.fileSize ?: 0L).coerceAtLeast(0L),
                    status = ExtractedPackEntity.STATUS_EXTRACTING,
                    progress = 0.05f,
                    errorMessage = null,
                    createdAt = existingPack?.createdAt ?: now,
                    updatedAt = now,
                )
                extractedMediaDao.upsertPack(extractingPack)
                MediaDiagnosticsTracker.updatePackStatus("Processing $sourceType: $initialTitle")
                MediaDiagnosticsTracker.recordPackEvent(
                    "INFO",
                    TAG,
                    "Start packId=$packId kind=$kind title=$initialTitle size=${dto.fileSize ?: 0L}",
                )

                try {
                    when (kind) {
                        BotPayloadKind.MAGNET -> {
                            val magnetUri = extractMagnetUri(dto)
                                ?: throw IOException("Magnet URI missing from payload")
                            val metadata = torrentStreamProvider.resolveMetadataFromMagnet(magnetUri)
                                ?: throw IOException("Timed out or failed resolving magnet metadata")
                            persistTorrentPack(
                                packId = packId,
                                sourceType = ExtractedPackEntity.SOURCE_MAGNET,
                                sourceUri = magnetUri,
                                fallbackTitle = initialTitle,
                                metadata = metadata,
                                packDir = packDir,
                                createdAt = extractingPack.createdAt,
                            ).also { ready ->
                                MediaDiagnosticsTracker.updatePackStatus("Ready")
                                MediaDiagnosticsTracker.recordPackEvent(
                                    "SUCCESS",
                                    TAG,
                                    "Magnet ready packId=$packId files=${metadata.files.size} title=${ready.title}",
                                )
                            }
                        }

                        BotPayloadKind.TORRENT_FILE -> {
                            val rawName = dto.fileName?.takeIf { it.isNotBlank() } ?: "$packId.torrent"
                            val safeName = ensureExtension(sanitizeFileName(rawName), ".torrent")
                            val torrentFile = File(packDir, safeName)
                            downloadPayloadToFile(dto, token, torrentFile, packId, progressScale = 0.5f)
                            val metadata = torrentStreamProvider.resolveMetadataFromTorrentFile(torrentFile.absolutePath)
                                ?: throw IOException("Failed to parse torrent metadata from $safeName")
                            persistTorrentPack(
                                packId = packId,
                                sourceType = ExtractedPackEntity.SOURCE_TORRENT,
                                sourceUri = torrentFile.absolutePath,
                                fallbackTitle = initialTitle,
                                metadata = metadata,
                                packDir = packDir,
                                createdAt = extractingPack.createdAt,
                            ).also { ready ->
                                MediaDiagnosticsTracker.updatePackStatus("Ready")
                                MediaDiagnosticsTracker.recordPackEvent(
                                    "SUCCESS",
                                    TAG,
                                    "Torrent ready packId=$packId files=${metadata.files.size} title=${ready.title}",
                                )
                            }
                        }

                        BotPayloadKind.ZIP_ARCHIVE -> {
                            val rawName = dto.fileName?.takeIf { it.isNotBlank() } ?: "$packId.zip"
                            val safeName = ensureExtension(sanitizeFileName(rawName), ".zip")
                            val zipFile = File(packDir, safeName)
                            downloadPayloadToFile(dto, token, zipFile, packId, progressScale = 0.5f)
                            val extractRoot = File(packDir, "extracted").apply { mkdirs() }
                            val indexCounter = AtomicInteger(0)
                            val entities = extractZipRecursive(
                                packId = packId,
                                zipFile = zipFile,
                                destDir = extractRoot,
                                relativePrefix = "",
                                indexCounter = indexCounter,
                                depth = 0,
                                deleteSourceAfterExtract = true,
                            )
                            if (entities.isEmpty()) {
                                throw IOException("Archive $safeName contains no supported video, image, or subtitle files")
                            }
                            val totalExtractedSize = entities.sumOf { it.size }
                            val finishedAt = System.currentTimeMillis()
                            val readyPack = ExtractedPackEntity(
                                packId = packId,
                                sourceType = ExtractedPackEntity.SOURCE_ZIP,
                                sourceUri = extractRoot.absolutePath,
                                infoHash = null,
                                title = initialTitle.removeSuffix(".zip").ifBlank { initialTitle },
                                totalSize = if (totalExtractedSize > 0L) totalExtractedSize else (dto.fileSize ?: 0L),
                                status = ExtractedPackEntity.STATUS_READY,
                                progress = 1f,
                                errorMessage = null,
                                createdAt = extractingPack.createdAt,
                                updatedAt = finishedAt,
                            )
                            extractedMediaDao.deleteMediaForPack(packId)
                            extractedMediaDao.upsertMediaItems(entities)
                            extractedMediaDao.upsertPack(readyPack)
                            MediaDiagnosticsTracker.updatePackStatus("Ready")
                            MediaDiagnosticsTracker.recordPackEvent(
                                "SUCCESS",
                                TAG,
                                "Zip extracted packId=$packId items=${entities.size} bytes=$totalExtractedSize",
                            )
                            readyPack
                        }

                        BotPayloadKind.DIRECT_MEDIA -> null
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (t: Throwable) {
                    val errMsg = formatThrowableChain(t)
                    Log.e(TAG, "Failed to process payload packId=$packId kind=$kind: $errMsg", t)
                    MediaDiagnosticsTracker.updatePackStatus("Error: $initialTitle", errMsg)
                    MediaDiagnosticsTracker.recordPackEvent(
                        "ERROR",
                        TAG,
                        "Failed packId=$packId kind=$kind title=$initialTitle: $errMsg",
                    )
                    extractedMediaDao.updatePackStatus(
                        packId = packId,
                        status = ExtractedPackEntity.STATUS_ERROR,
                        progress = 0f,
                        errorMessage = errMsg,
                        updatedAt = System.currentTimeMillis(),
                    )
                    null
                }
            }
        }
    }

    private suspend fun isPackAlreadyReady(
        kind: BotPayloadKind,
        existingPack: ExtractedPackEntity?,
        existingMedia: List<ExtractedMediaEntity>,
    ): Boolean {
        if (existingPack == null || existingPack.status != ExtractedPackEntity.STATUS_READY) {
            return false
        }
        if (existingMedia.isEmpty()) {
            return false
        }
        return if (kind == BotPayloadKind.ZIP_ARCHIVE) {
            existingMedia.any { item ->
                val path = item.localPath
                !path.isNullOrBlank() && File(path).exists()
            }
        } else {
            true
        }
    }

    private suspend fun rewarmTorrentCacheIfNeeded(
        kind: BotPayloadKind,
        existingPack: ExtractedPackEntity,
        existingMedia: List<ExtractedMediaEntity>,
    ) {
        val hash = existingPack.infoHash ?: return
        if (torrentStreamProvider.getCachedMetadata(hash) == null) {
            when (kind) {
                BotPayloadKind.TORRENT_FILE -> {
                    val torrentFile = existingPack.sourceUri.takeIf { it.isNotBlank() }?.let(::File)
                    if (torrentFile != null && torrentFile.exists()) {
                        runCatching { torrentStreamProvider.resolveMetadataFromTorrentFile(torrentFile.absolutePath) }
                    }
                }
                BotPayloadKind.MAGNET -> {
                    val magnetUri = existingPack.sourceUri.takeIf { it.startsWith("magnet:", ignoreCase = true) }
                    if (magnetUri != null) {
                        runCatching { torrentStreamProvider.resolveMetadataFromMagnet(magnetUri) }
                    }
                }
                else -> Unit
            }
        }
        val packDir = File(File(context.filesDir, PACKS_ROOT_DIR), existingPack.packId)
        scheduleSmallTorrentImagePrefetch(existingPack.packId, hash, packDir, existingMedia)
    }

    private suspend fun persistTorrentPack(
        packId: String,
        sourceType: String,
        sourceUri: String,
        fallbackTitle: String,
        metadata: TorrentPackMetadata,
        packDir: File,
        createdAt: Long,
    ): ExtractedPackEntity {
        val entities = ArrayList<ExtractedMediaEntity>(metadata.files.size)
        val syntheticIndexCounter = AtomicInteger(1_000_000)

        for (file in metadata.files) {
            coroutineContext.ensureActive()
            if (isMetadataJunkPath(file.relativePath, file.fileName)) continue
            when (file.category) {
                ExtractedFileCategory.VIDEO ->
                    entities.add(buildTorrentMediaEntity(packId, metadata.infoHash, file, ExtractedMediaEntity.CATEGORY_VIDEO))

                ExtractedFileCategory.IMAGE ->
                    entities.add(buildTorrentMediaEntity(packId, metadata.infoHash, file, ExtractedMediaEntity.CATEGORY_IMAGE))

                ExtractedFileCategory.SUBTITLE -> {
                    if (isSupportedSubtitle(file.fileName)) {
                        entities.add(buildTorrentMediaEntity(packId, metadata.infoHash, file, ExtractedMediaEntity.CATEGORY_SUBTITLE))
                    }
                }

                ExtractedFileCategory.ARCHIVE -> {
                    if (file.fileName.endsWith(".zip", ignoreCase = true) && file.size > 0L) {
                        val nestedResult = runCatching {
                            val nestedZip = File(packDir, "nested_${file.fileIndex}.zip")
                            downloadTorrentEntryToFile(
                                infoHash = metadata.infoHash,
                                fileIndex = file.fileIndex,
                                expectedSize = file.size,
                                destFile = nestedZip,
                            )
                            val nestedDir = File(packDir, "nested_${file.fileIndex}").apply { mkdirs() }
                            extractZipRecursive(
                                packId = packId,
                                zipFile = nestedZip,
                                destDir = nestedDir,
                                relativePrefix = file.relativePath.substringBeforeLast('.'),
                                indexCounter = syntheticIndexCounter,
                                depth = 1,
                                deleteSourceAfterExtract = true,
                            )
                        }
                        nestedResult.onSuccess { nestedEntities ->
                            entities.addAll(nestedEntities)
                        }.onFailure { t ->
                            if (t is CancellationException) throw t
                            Log.w(TAG, "Nested zip extraction skipped for ${file.relativePath}: ${t.message}")
                        }
                    }
                }

                ExtractedFileCategory.OTHER -> Unit
            }
        }

        val now = System.currentTimeMillis()
        val resolvedTitle = metadata.name.takeIf { it.isNotBlank() } ?: fallbackTitle
        val readyPack = ExtractedPackEntity(
            packId = packId,
            sourceType = sourceType,
            sourceUri = sourceUri,
            infoHash = metadata.infoHash,
            title = resolvedTitle,
            totalSize = metadata.totalSize,
            status = ExtractedPackEntity.STATUS_READY,
            progress = 1f,
            errorMessage = null,
            createdAt = createdAt,
            updatedAt = now,
        )
        extractedMediaDao.deleteMediaForPack(packId)
        if (entities.isNotEmpty()) {
            extractedMediaDao.upsertMediaItems(entities)
        }
        extractedMediaDao.upsertPack(readyPack)
        scheduleSmallTorrentImagePrefetch(packId, metadata.infoHash, packDir, entities)
        return readyPack
    }

    private fun scheduleSmallTorrentImagePrefetch(
        packId: String,
        infoHash: String,
        packDir: File,
        entities: List<ExtractedMediaEntity>,
    ) {
        val imageEntities = entities.filter { item ->
            val existingLocal = item.localPath?.takeIf { it.isNotBlank() }?.let(::File)
            item.category == ExtractedMediaEntity.CATEGORY_IMAGE &&
                (existingLocal == null || !existingLocal.exists() || existingLocal.length() <= 0L) &&
                item.size in 1L..(25L * 1024L * 1024L)
        }
        if (imageEntities.isEmpty()) return
        if (!activePrefetchPackIds.add(packId)) return

        val byFileIndex = imageEntities.associateBy { it.fileIndex }
        backgroundScope.launch {
            try {
                val imagesDir = File(packDir, "images").apply { mkdirs() }
                torrentStreamProvider.prefetchFiles(
                    infoHash = infoHash,
                    fileIndices = imageEntities.map { it.fileIndex },
                    destDir = imagesDir,
                ) { completedIndex, destFile ->
                    val entity = byFileIndex[completedIndex] ?: return@prefetchFiles
                    if (isValidLocalImageFile(destFile)) {
                        extractedMediaDao.upsertMediaItems(
                            listOf(
                                entity.copy(
                                    localPath = destFile.absolutePath,
                                    streamUri = Uri.fromFile(destFile).toString(),
                                    isDownloaded = true,
                                ),
                            ),
                        )
                    } else {
                        runCatching { destFile.delete() }
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Log.w(TAG, "Torrent image prefetch batch failed for packId=$packId: ${t.message}")
            } finally {
                activePrefetchPackIds.remove(packId)
            }
        }
    }

    fun observePackStatuses(): Flow<List<TelegramPackStatus>> =
        extractedMediaDao.observeAllPacks().map { packs ->
            packs.map { pack ->
                TelegramPackStatus(
                    packId = pack.packId,
                    sourceType = pack.sourceType,
                    title = pack.title,
                    totalSize = pack.totalSize,
                    status = pack.status,
                    progress = pack.progress,
                    errorMessage = pack.errorMessage,
                )
            }
        }

    suspend fun downloadTorrentMediaToPackCache(streamUri: String, onProgress: (Float) -> Unit): File? =
        withContext(Dispatchers.IO) {
            val parsed = TorrentUriParser.parse(streamUri) ?: return@withContext null
            val allMedia = extractedMediaDao.observeAllMedia().first()
            val targetEntity = allMedia.firstOrNull {
                it.streamUri == streamUri
            }
            val packId = targetEntity?.packId ?: "torrent_${parsed.hash.lowercase(Locale.ROOT)}"
            val packDir = File(File(context.filesDir, PACKS_ROOT_DIR), packId).apply { mkdirs() }
            val safeName = sanitizeFileName(parsed.fileName)
            val destFile = File(File(packDir, "offline").apply { mkdirs() }, "${parsed.fileIndex}_$safeName")
            if (destFile.exists() && destFile.length() > 0L && (parsed.fileSize <= 0L || destFile.length() == parsed.fileSize)) {
                return@withContext destFile
            }
            var lastEmitted = -1f
            torrentStreamProvider.downloadFile(parsed.hash, parsed.fileIndex, File(packDir, "offline"))
                .collect { snapshot ->
                    val p = snapshot.progress.coerceIn(0f, 1f)
                    if (p - lastEmitted >= 0.01f || p >= 1f) {
                        lastEmitted = p
                        onProgress(p)
                    }
                }
            val downloaded = File(File(packDir, "offline"), relativeTorrentPath(parsed.hash, parsed.fileIndex) ?: safeName)
                .takeIf { it.exists() && it.length() > 0L }
                ?: destFile.takeIf { it.exists() && it.length() > 0L }
            if (downloaded != null && targetEntity != null) {
                extractedMediaDao.upsertMediaItems(
                    listOf(
                        targetEntity.copy(
                            localPath = downloaded.absolutePath,
                            streamUri = Uri.fromFile(downloaded).toString(),
                            isDownloaded = true,
                        ),
                    ),
                )
            }
            downloaded
        }

    private fun relativeTorrentPath(infoHash: String, fileIndex: Int): String? =
        torrentStreamProvider.getCachedMetadata(infoHash)
            ?.files
            ?.firstOrNull { it.fileIndex == fileIndex }
            ?.relativePath

    suspend fun purgeAllExtractedCache(): Long = withContext(Dispatchers.IO) {
        val packs = extractedMediaDao.observeAllPacks().first()
        packs.forEach { pack ->
            extractedMediaDao.deletePackAndMedia(pack.packId)
        }
        val rootDir = File(context.filesDir, PACKS_ROOT_DIR)
        val packsBytes = if (rootDir.exists()) {
            val size = rootDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
            rootDir.deleteRecursively()
            size
        } else 0L
        val torrentBytes = runCatching { torrentStreamProvider.purgeAllCache() }.getOrDefault(0L)
        packsBytes + torrentBytes
    }

    suspend fun deleteExtractedPack(packId: String): List<String> = withContext(Dispatchers.IO) {
        val mutex = packMutexes.computeIfAbsent(packId) { Mutex() }
        mutex.withLock {
            deleteExtractedPackLocked(packId)
        }
    }

    suspend fun deleteExtractedItems(mediaKeys: Collection<String>): List<String> = withContext(Dispatchers.IO) {
        if (mediaKeys.isEmpty()) return@withContext emptyList()
        val remoteIdsToDelete = LinkedHashSet<String>()
        val grouped = mediaKeys
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .groupBy { it.substringBefore(":") }

        for ((packId, keysInPack) in grouped) {
            if (packId.isBlank()) continue
            val mutex = packMutexes.computeIfAbsent(packId) { Mutex() }
            mutex.withLock {
                for (mediaKey in keysInPack) {
                    if (!mediaKey.contains(":")) {
                        remoteIdsToDelete.addAll(deleteExtractedPackLocked(packId))
                        continue
                    }
                    val existing = extractedMediaDao.getMediaItem(mediaKey)
                    existing?.localPath?.takeIf { it.isNotBlank() }?.let { path ->
                        runCatching { File(path).delete() }
                    }
                    extractedMediaDao.deleteMediaItem(mediaKey)
                }
                if (extractedMediaDao.countPlayableMediaInPack(packId) <= 0) {
                    remoteIdsToDelete.addAll(deleteExtractedPackLocked(packId))
                }
            }
        }
        remoteIdsToDelete.toList()
    }

    private suspend fun deleteExtractedPackLocked(packId: String): List<String> {
        val pack = extractedMediaDao.getPack(packId)
        pack?.infoHash?.takeIf { it.isNotBlank() }?.let { hash ->
            runCatching { torrentStreamProvider.pauseOrCancel(hash, deleteFiles = true) }
        }
        val sourceIds = getStoredPackSourceIds(packId, pack)
        markPackDeleted(packId)
        extractedMediaDao.deletePackAndMedia(packId)
        val packDir = File(File(context.filesDir, PACKS_ROOT_DIR), packId)
        if (packDir.exists()) {
            runCatching { packDir.deleteRecursively() }
        }
        return sourceIds
    }

    private fun buildTorrentMediaEntity(
        packId: String,
        infoHash: String,
        file: TorrentFileMetadata,
        category: String,
    ): ExtractedMediaEntity = ExtractedMediaEntity(
        mediaKey = ExtractedMediaEntity.createMediaKey(packId, file.fileIndex),
        packId = packId,
        fileIndex = file.fileIndex,
        fileName = file.fileName,
        relativePath = file.relativePath,
        localPath = null,
        streamUri = TorrentUriParser.buildStreamUri(
            infoHash = infoHash,
            fileIndex = file.fileIndex,
            fileName = file.fileName,
            fileSize = file.size,
        ),
        size = file.size,
        category = category,
        mimeType = SafeZipExtractor.mimeTypeFor(file.fileName),
        isDownloaded = false,
    )

    private suspend fun extractZipRecursive(
        packId: String,
        zipFile: File,
        destDir: File,
        relativePrefix: String,
        indexCounter: AtomicInteger,
        depth: Int,
        deleteSourceAfterExtract: Boolean,
    ): List<ExtractedMediaEntity> {
        extractedMediaDao.updatePackStatus(
            packId = packId,
            status = ExtractedPackEntity.STATUS_EXTRACTING,
            progress = 0.55f,
            errorMessage = null,
            updatedAt = System.currentTimeMillis(),
        )
        val entries: List<ExtractedZipEntry> = safeZipExtractor.extract(zipFile, destDir)
        if (deleteSourceAfterExtract) {
            runCatching { zipFile.delete() }
        }

        val result = ArrayList<ExtractedMediaEntity>(entries.size)
        for (entry in entries) {
            coroutineContext.ensureActive()
            val fullRelPath = if (relativePrefix.isBlank()) {
                entry.relativePath
            } else {
                "$relativePrefix/${entry.relativePath}"
            }
            val fileName = entry.file.name
            if (isMetadataJunkPath(fullRelPath, fileName)) {
                runCatching { entry.file.delete() }
                continue
            }

            if (entry.category == SafeZipExtractor.CATEGORY_ARCHIVE &&
                fileName.endsWith(".zip", ignoreCase = true) &&
                depth < MAX_NESTED_ZIP_DEPTH
            ) {
                val nestedDest = File(
                    entry.file.parentFile ?: destDir,
                    "${entry.file.nameWithoutExtension}_unzipped_${indexCounter.get()}",
                )
                runCatching {
                    extractZipRecursive(
                        packId = packId,
                        zipFile = entry.file,
                        destDir = nestedDest,
                        relativePrefix = fullRelPath.substringBeforeLast('.'),
                        indexCounter = indexCounter,
                        depth = depth + 1,
                        deleteSourceAfterExtract = true,
                    )
                }.onSuccess { nested ->
                    result.addAll(nested)
                }.onFailure { t ->
                    if (t is CancellationException) throw t
                    Log.w(TAG, "Nested zip extraction failed for $fullRelPath: ${t.message}")
                }
                continue
            }

            val mappedCategory = when (entry.category) {
                SafeZipExtractor.CATEGORY_VIDEO -> ExtractedMediaEntity.CATEGORY_VIDEO
                SafeZipExtractor.CATEGORY_IMAGE -> {
                    if (isValidLocalImageFile(entry.file)) {
                        ExtractedMediaEntity.CATEGORY_IMAGE
                    } else {
                        runCatching { entry.file.delete() }
                        null
                    }
                }
                SafeZipExtractor.CATEGORY_SUBTITLE -> {
                    if (isSupportedSubtitle(fileName)) ExtractedMediaEntity.CATEGORY_SUBTITLE else null
                }
                else -> null
            } ?: continue

            val fileIndex = indexCounter.getAndIncrement()
            result.add(
                ExtractedMediaEntity(
                    mediaKey = ExtractedMediaEntity.createMediaKey(packId, fileIndex),
                    packId = packId,
                    fileIndex = fileIndex,
                    fileName = fileName,
                    relativePath = fullRelPath,
                    localPath = entry.file.absolutePath,
                    streamUri = Uri.fromFile(entry.file).toString(),
                    size = entry.size,
                    category = mappedCategory,
                    mimeType = SafeZipExtractor.mimeTypeFor(fileName),
                    isDownloaded = true,
                ),
            )
        }
        return result
    }

    private suspend fun downloadTorrentEntryToFile(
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
        ) ?: throw IOException("Unable to open torrent byte stream for fileIndex=$fileIndex")

        val buffer = ByteArray(STREAM_BUFFER_SIZE)
        try {
            stream.use { input ->
                FileOutputStream(partFile).use { output ->
                    while (true) {
                        coroutineContext.ensureActive()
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
            if (!partFile.exists() || partFile.length() <= 0L) {
                throw IOException("Downloaded torrent entry is empty: ${destFile.name}")
            }
            if (destFile.exists()) destFile.delete()
            if (!partFile.renameTo(destFile)) {
                partFile.copyTo(destFile, overwrite = true)
                partFile.delete()
            }
        } catch (t: Throwable) {
            runCatching { partFile.delete() }
            throw t
        }
    }

    private suspend fun downloadPayloadToFile(
        dto: TelegramVideoDto,
        token: String,
        destFile: File,
        packId: String,
        progressScale: Float,
    ) {
        val sourceUri = buildDownloadUri(dto, token)
            ?: throw IOException("No downloadable source reference for ${dto.fileName ?: dto.id}")

        destFile.parentFile?.mkdirs()
        if (sourceUri.scheme.equals("file", ignoreCase = true)) {
            val localFile = sourceUri.path?.let(::File)
                ?: throw IOException("Invalid file URI: $sourceUri")
            if (!localFile.exists() || !localFile.isFile) {
                throw IOException("Local payload file missing: ${localFile.absolutePath}")
            }
            if (localFile.canonicalPath != destFile.canonicalPath) {
                localFile.copyTo(destFile, overwrite = true)
            }
            return
        }

        val partFile = File(destFile.parentFile, "${destFile.name}.part")
        if (sourceUri.scheme.equals("content", ignoreCase = true)) {
            val input = context.contentResolver.openInputStream(sourceUri)
                ?: throw IOException("Could not open content URI: $sourceUri")
            try {
                input.use { src ->
                    FileOutputStream(partFile).use { out ->
                        src.copyTo(out, STREAM_BUFFER_SIZE)
                        out.flush()
                    }
                }
                finalizeDownloadedPart(partFile, destFile)
            } catch (t: Throwable) {
                runCatching { partFile.delete() }
                throw t
            }
            return
        }

        val shouldProxy = telegramStreamingProxy.shouldProxy(sourceUri)
        val fetchUrl = if (shouldProxy) telegramStreamingProxy.registerUri(sourceUri) else sourceUri.toString()
        MediaDiagnosticsTracker.recordPackEvent(
            "INFO",
            TAG,
            "Downloading ${dto.fileName ?: dto.fileId} scheme=${sourceUri.scheme} proxied=$shouldProxy",
        )
        try {
            downloadHttpUrlToFile(fetchUrl, dto, destFile, packId, progressScale)
        } catch (primaryErr: Throwable) {
            if (primaryErr is CancellationException) throw primaryErr
            val edgeFallbackUrl = if (shouldProxy) buildEdgeBotFileFallbackUrl(dto, token) else null
            if (edgeFallbackUrl != null) {
                val primaryMsg = formatThrowableChain(primaryErr)
                Log.w(TAG, "Primary TDLib/proxy download failed ($primaryMsg); retrying via edge bot file proxy")
                MediaDiagnosticsTracker.recordPackEvent(
                    "WARN",
                    TAG,
                    "Primary download failed ($primaryMsg); trying /api/telegram/file fallback",
                )
                downloadHttpUrlToFile(edgeFallbackUrl, dto, destFile, packId, progressScale)
            } else {
                throw primaryErr
            }
        } finally {
            if (shouldProxy) {
                runCatching { telegramStreamingProxy.unregisterUrl(fetchUrl) }
            }
        }
    }

    private suspend fun downloadHttpUrlToFile(
        fetchUrl: String,
        dto: TelegramVideoDto,
        destFile: File,
        packId: String,
        progressScale: Float,
    ) {
        val partFile = File(destFile.parentFile, "${destFile.name}.part")
        try {
            val request = Request.Builder().url(fetchUrl).get().build()
            downloadHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IOException("Payload download HTTP ${response.code} for ${dto.fileName ?: dto.fileId}")
                }
                val contentType = response.header("Content-Type").orEmpty()
                if (contentType.contains("text/html", ignoreCase = true)) {
                    throw IOException("Payload download returned HTML instead of binary file")
                }
                val body = response.body ?: throw IOException("Empty payload response body")
                val expectedBytes = body.contentLength().takeIf { it > 0L } ?: (dto.fileSize ?: 0L)
                val buffer = ByteArray(STREAM_BUFFER_SIZE)
                var totalRead = 0L
                var lastProgressAt = 0L

                body.byteStream().use { input ->
                    FileOutputStream(partFile).use { output ->
                        while (true) {
                            coroutineContext.ensureActive()
                            val n = input.read(buffer)
                            if (n < 0) break
                            if (n == 0) continue
                            output.write(buffer, 0, n)
                            totalRead += n
                            val now = System.currentTimeMillis()
                            if (expectedBytes > 0L && now - lastProgressAt >= PROGRESS_UPDATE_INTERVAL_MS) {
                                lastProgressAt = now
                                val fraction = (totalRead.toFloat() / expectedBytes.toFloat()).coerceIn(0f, 1f)
                                extractedMediaDao.updatePackStatus(
                                    packId = packId,
                                    status = ExtractedPackEntity.STATUS_EXTRACTING,
                                    progress = (fraction * progressScale).coerceIn(0.05f, progressScale),
                                    errorMessage = null,
                                    updatedAt = now,
                                )
                            }
                        }
                        output.flush()
                    }
                }
            }
            finalizeDownloadedPart(partFile, destFile)
        } catch (t: Throwable) {
            runCatching { partFile.delete() }
            throw t
        }
    }

    private fun buildEdgeBotFileFallbackUrl(dto: TelegramVideoDto, token: String): String? {
        val fileSize = dto.fileSize ?: 0L
        if (fileSize > MAX_BOT_API_EDGE_FALLBACK_BYTES) return null
        val rawFileId = dto.fileId?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (rawFileId.startsWith("http://", ignoreCase = true) ||
            rawFileId.startsWith("https://", ignoreCase = true) ||
            rawFileId.startsWith("file://", ignoreCase = true) ||
            rawFileId.startsWith("content://", ignoreCase = true)
        ) {
            return null
        }
        val base = NetworkConfig.BASE_URL.trimEnd('/')
        val encodedId = Uri.encode(rawFileId)
        val tokenQuery = if (token.isNotBlank()) "?token=${Uri.encode(token)}" else ""
        return "$base/api/telegram/file/$encodedId$tokenQuery"
    }

    private fun formatThrowableChain(error: Throwable): String {
        val primary = error.message?.takeIf { it.isNotBlank() } ?: error.javaClass.simpleName
        val causeMsg = error.cause?.message?.takeIf { it.isNotBlank() && !primary.contains(it) }
        return if (causeMsg != null) "$primary (cause: $causeMsg)" else primary
    }

    private fun finalizeDownloadedPart(partFile: File, destFile: File) {
        if (!partFile.exists() || partFile.length() <= 0L) {
            throw IOException("Downloaded payload file is empty: ${destFile.name}")
        }
        if (destFile.exists()) destFile.delete()
        if (!partFile.renameTo(destFile)) {
            partFile.copyTo(destFile, overwrite = true)
            partFile.delete()
        }
    }

    private fun buildDownloadUri(dto: TelegramVideoDto, token: String): Uri? {
        val rawFileId = dto.fileId?.trim()?.takeIf { it.isNotEmpty() }
        if (rawFileId != null && (
                rawFileId.startsWith("http://", ignoreCase = true) ||
                    rawFileId.startsWith("https://", ignoreCase = true) ||
                    rawFileId.startsWith("file://", ignoreCase = true) ||
                    rawFileId.startsWith("content://", ignoreCase = true)
                )
        ) {
            return Uri.parse(rawFileId)
        }

        val chatId = dto.chatId ?: dto.channelId ?: dto.userId
        val messageId = dto.messageId
        if (rawFileId == null && (chatId == null || messageId == null)) {
            return null
        }

        val fileName = dto.fileName?.takeIf { it.isNotBlank() } ?: "payload.bin"
        val fileSize = (dto.fileSize ?: 0L).coerceAtLeast(0L)
        val channelUsername = chatId?.let {
            tdlibManager.getRegisteredChannelUsername(it)
                ?: telegramCacheManager.getChannelUsername(it, token.ifBlank { null })
        }

        val builder = Uri.Builder()
            .scheme("tdlib")
            .authority("stream")
        if (chatId != null) builder.appendQueryParameter("chatId", chatId.toString())
        if (messageId != null) builder.appendQueryParameter("messageId", messageId.toString())
        if (rawFileId != null) {
            builder.appendQueryParameter("fileId", rawFileId)
            builder.appendQueryParameter("fallback", NetworkConfig.streamUrl(rawFileId, token))
        }
        builder.appendQueryParameter("size", fileSize.toString())
        builder.appendQueryParameter("name", fileName)
        if (!channelUsername.isNullOrBlank()) {
            builder.appendQueryParameter("username", channelUsername)
        }
        if (token.isNotBlank()) {
            builder.appendQueryParameter("token", token)
        }
        return builder.build()
    }

    /**
     * Pairs `.srt`/`.ass`/`.vtt`/`.ssa` subtitle entries in the same pack to a sibling [video] entry.
     */
    fun findPairedSubtitles(
        video: ExtractedMediaEntity,
        packMedia: List<ExtractedMediaEntity>,
    ): List<ExtractedMediaEntity> {
        if (video.category != ExtractedMediaEntity.CATEGORY_VIDEO) return emptyList()
        val subtitles = packMedia.filter {
            it.packId == video.packId &&
                it.category == ExtractedMediaEntity.CATEGORY_SUBTITLE &&
                isSupportedSubtitle(it.fileName)
        }
        if (subtitles.isEmpty()) return emptyList()

        val videoNormPath = normalizeRelPath(video.relativePath.ifBlank { video.fileName })
        val videoDir = videoNormPath.substringBeforeLast('/', missingDelimiterValue = "").lowercase(Locale.ROOT)
        val videoStem = video.fileName.substringBeforeLast('.').lowercase(Locale.ROOT)
        val videosInSameDir = packMedia.count {
            it.packId == video.packId &&
                it.category == ExtractedMediaEntity.CATEGORY_VIDEO &&
                normalizeRelPath(it.relativePath.ifBlank { it.fileName })
                    .substringBeforeLast('/', missingDelimiterValue = "")
                    .lowercase(Locale.ROOT) == videoDir
        }

        val matched = ArrayList<Pair<Int, ExtractedMediaEntity>>()
        for (sub in subtitles) {
            val subNormPath = normalizeRelPath(sub.relativePath.ifBlank { sub.fileName })
            val subDir = subNormPath.substringBeforeLast('/', missingDelimiterValue = "").lowercase(Locale.ROOT)
            val subStem = sub.fileName.substringBeforeLast('.').lowercase(Locale.ROOT)
            val isSameDir = subDir == videoDir
            val isSubFolder = isCompatibleSubtitleSubdir(videoDir, subDir, videoStem)
            if (!isSameDir && !isSubFolder) continue

            val stemMatchesExact = subStem == videoStem
            val stemMatchesPrefixed = subStem.startsWith("$videoStem.") ||
                subStem.startsWith("$videoStem ") ||
                subStem.startsWith("${videoStem}_") ||
                subStem.startsWith("${videoStem}-")

            val priority = when {
                isSameDir && stemMatchesExact -> 0
                isSameDir && stemMatchesPrefixed -> 1
                isSubFolder && (stemMatchesExact || stemMatchesPrefixed) -> 2
                videosInSameDir == 1 -> 3
                else -> -1
            }
            if (priority >= 0) {
                matched.add(priority to sub)
            }
        }
        return matched.sortedWith(
            compareBy<Pair<Int, ExtractedMediaEntity>> { it.first }
                .thenBy { it.second.fileIndex },
        ).map { it.second }
    }

    /**
     * Resolves paired external subtitle URIs (`file://...` or `torrent://...`) for an extracted video stream URI.
     */
    suspend fun getPairedSubtitleUris(videoStreamUri: String): List<Uri> = withContext(Dispatchers.IO) {
        if (videoStreamUri.isBlank()) return@withContext emptyList()
        val allMedia = extractedMediaDao.observeAllMedia().first()
        val normalizedTarget = videoStreamUri.removePrefix("file://")
        val targetVideo = allMedia.firstOrNull { item ->
            item.category == ExtractedMediaEntity.CATEGORY_VIDEO &&
                (item.streamUri == videoStreamUri || item.localPath == normalizedTarget)
        } ?: return@withContext emptyList()

        val packMedia = extractedMediaDao.getMediaForPack(targetVideo.packId)
        findPairedSubtitles(targetVideo, packMedia).map { sub ->
            val resolved = sub.localPath
                ?.takeIf { it.isNotBlank() && File(it).exists() }
                ?.let { Uri.fromFile(File(it)) }
                ?: Uri.parse(sub.streamUri)
            resolved
        }
    }

    /**
     * Converts ready [ExtractedPackEntity] and [ExtractedMediaEntity] rows into domain [Video] items for My Cloud.
     */
    fun mapExtractedEntitiesToVideos(
        packs: List<ExtractedPackEntity>,
        media: List<ExtractedMediaEntity>,
    ): List<Video> {
        val packById = packs.associateBy { it.packId }
        val mediaByPack = media.groupBy { it.packId }
        val playableItems = media.filter { item ->
            if (isMetadataJunkPath(item.relativePath, item.fileName) || isPackDeleted(item.packId)) {
                return@filter false
            }
            val pack = packById[item.packId]
            val packReady = pack == null || pack.status == ExtractedPackEntity.STATUS_READY
            val isMediaCategory = item.category == ExtractedMediaEntity.CATEGORY_VIDEO ||
                item.category == ExtractedMediaEntity.CATEGORY_IMAGE
            if (!packReady || !isMediaCategory) return@filter false
            val localFile = item.localPath?.takeIf { it.isNotBlank() }?.let(::File)
            if (localFile != null && !localFile.exists()) return@filter false
            if (item.category == ExtractedMediaEntity.CATEGORY_IMAGE && localFile != null && !isValidLocalImageFile(localFile)) {
                return@filter false
            }
            true
        }

        val sortedItems = playableItems.sortedWith(
            compareByDescending<ExtractedMediaEntity> { packById[it.packId]?.createdAt ?: it.createdAt }
                .thenBy { it.packId }
                .thenBy { it.fileIndex },
        )

        return sortedItems.map { item ->
            val pack = packById[item.packId]
            val isImage = item.category == ExtractedMediaEntity.CATEGORY_IMAGE
            val existingLocalFile = item.localPath
                ?.takeIf { it.isNotBlank() }
                ?.let(::File)
                ?.takeIf { it.exists() }
            val resolvedUri = existingLocalFile?.let { Uri.fromFile(it).toString() } ?: item.streamUri
            val resolvedPath = existingLocalFile?.absolutePath ?: item.streamUri

            val pairedSubs = if (!isImage) {
                val packSiblings = mediaByPack[item.packId].orEmpty()
                findPairedSubtitles(item, packSiblings).mapIndexed { index, sub ->
                    SubtitleStreamInfo(
                        index = index,
                        title = sub.fileName,
                        codecName = SafeZipExtractor.extractExtension(sub.fileName).ifBlank { "srt" },
                        language = inferSubtitleLanguage(sub.fileName),
                        disposition = 0,
                    )
                }
            } else {
                emptyList()
            }

            Video(
                id = stableLongId(item.mediaKey),
                path = resolvedPath,
                parentPath = pack?.title?.takeIf { it.isNotBlank() } ?: "Telegram Pack",
                duration = 0L,
                uriString = resolvedUri,
                nameWithExtension = item.fileName,
                width = 0,
                height = 0,
                size = item.size,
                playbackPosition = 0L,
                dateModified = item.createdAt,
                formattedDuration = "",
                formattedFileSize = formatFileSize(item.size),
                format = SafeZipExtractor.extractExtension(item.fileName).takeIf { it.isNotEmpty() },
                subtitleStreams = pairedSubs,
                artworkUri = resolvedUri,
                externalId = item.mediaKey,
                isImage = isImage,
            )
        }
    }

    private fun resolvePackTitle(dto: TelegramVideoDto, kind: BotPayloadKind): String {
        val rawName = dto.fileName?.trim()?.takeIf { it.isNotEmpty() && !it.startsWith("magnet:", ignoreCase = true) }
        if (rawName != null) return rawName
        if (kind == BotPayloadKind.MAGNET) {
            val magnetUri = extractMagnetUri(dto)
            val dn = magnetUri?.let { runCatching { Uri.parse(it).getQueryParameter("dn") }.getOrNull() }
                ?.takeIf { it.isNotBlank() }
            if (dn != null) return dn
        }
        return "Telegram Pack ${dto.messageId ?: dto.id ?: System.currentTimeMillis()}"
    }

    private fun isSupportedSubtitle(fileName: String): Boolean =
        SafeZipExtractor.extractExtension(fileName) in SUBTITLE_EXTENSIONS

    private fun isCompatibleSubtitleSubdir(
        videoDir: String,
        subDir: String,
        videoStem: String,
    ): Boolean {
        if (subDir.isEmpty()) return false
        val relSub = when {
            videoDir.isEmpty() -> subDir
            subDir.startsWith("$videoDir/") -> subDir.removePrefix("$videoDir/")
            else -> return false
        }
        val firstSegment = relSub.substringBefore('/').lowercase(Locale.ROOT)
        if (firstSegment !in SUBTITLE_FOLDER_NAMES) return false
        val remainder = relSub.substringAfter('/', missingDelimiterValue = "").lowercase(Locale.ROOT)
        return remainder.isEmpty() || remainder == videoStem
    }

    private fun normalizeRelPath(path: String): String =
        path.replace('\\', '/').trim('/')

    private fun inferSubtitleLanguage(fileName: String): String? {
        val withoutExt = fileName.substringBeforeLast('.')
        val suffix = withoutExt.substringAfterLast('.', missingDelimiterValue = "")
            .trim()
            .lowercase(Locale.ROOT)
        return suffix.takeIf { it.length in 2..3 && it.all(Char::isLetter) }
    }

    private fun sanitizeFileName(name: String): String =
        name.replace(Regex("[\\/:*?\"<>|\\r\\n\\t]"), "_").trim().ifBlank { "payload" }

    private fun ensureExtension(name: String, extension: String): String =
        if (name.endsWith(extension, ignoreCase = true)) name else "$name$extension"

    private fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString(separator = "") { "%02x".format(it) }
    }

    private fun stableLongId(key: String): Long {
        val digest = MessageDigest.getInstance("SHA-256").digest(key.toByteArray(Charsets.UTF_8))
        var result = 0L
        for (i in 0 until 8) {
            result = (result shl 8) or (digest[i].toLong() and 0xFFL)
        }
        val positive = result and Long.MAX_VALUE
        return if (positive == 0L) 1L else positive
    }

    private fun formatFileSize(size: Long): String {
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

    private fun computeDtoVersionKey(dto: TelegramVideoDto): String =
        listOfNotNull(dto.id?.trim(), dto.addedAt?.trim())
            .filter { it.isNotEmpty() }
            .joinToString("|")
            .ifBlank { "*" }

    private fun recordPackSourceMetadata(packId: String, dto: TelegramVideoDto) {
        val candidateIds = listOfNotNull(
            dto.id?.trim(),
            dto.fileId?.trim()?.takeUnless {
                it.startsWith("magnet:", ignoreCase = true) ||
                    it.startsWith("http://", ignoreCase = true) ||
                    it.startsWith("https://", ignoreCase = true)
            },
        ).filter { it.isNotEmpty() }.distinct()
        if (candidateIds.isNotEmpty()) {
            val existing = packSourceIdsPrefs.getString(packId, null)
                ?.split('\n')
                ?.filter { it.isNotBlank() }
                .orEmpty()
            val merged = (existing + candidateIds).distinct()
            packSourceIdsPrefs.edit().putString(packId, merged.joinToString("\n")).apply()
        }
        packVersionPrefs.edit().putString(packId, computeDtoVersionKey(dto)).apply()
    }

    private fun getStoredPackSourceIds(packId: String, pack: ExtractedPackEntity?): List<String> {
        val stored = packSourceIdsPrefs.getString(packId, null)
            ?.split('\n')
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            .orEmpty()
        val fallbackUri = pack?.sourceUri
            ?.trim()
            ?.takeIf {
                it.isNotEmpty() &&
                    !it.startsWith("/") &&
                    !it.startsWith("file://", ignoreCase = true) &&
                    !it.startsWith("magnet:", ignoreCase = true) &&
                    !it.startsWith("http://", ignoreCase = true) &&
                    !it.startsWith("https://", ignoreCase = true)
            }
        return (stored + listOfNotNull(fallbackUri)).distinct()
    }

    private fun markPackDeleted(packId: String) {
        val version = packVersionPrefs.getString(packId, null)?.takeIf { it.isNotBlank() } ?: "*"
        deletedPacksPrefs.edit().putString(packId, version).apply()
    }

    private fun isPackDeleted(packId: String): Boolean =
        deletedPacksPrefs.contains(packId)

    private fun isPackDeletedForDto(packId: String, dto: TelegramVideoDto): Boolean {
        val tombstone = deletedPacksPrefs.getString(packId, null) ?: return false
        val incomingVersion = computeDtoVersionKey(dto)
        if (tombstone != "*" && incomingVersion != "*" && tombstone != incomingVersion) {
            deletedPacksPrefs.edit().remove(packId).apply()
            return false
        }
        return true
    }

    private fun isMetadataJunkPath(relativePath: String, fileName: String): Boolean {
        val normalized = relativePath.replace('\\', '/')
        if (normalized.split('/').any { it.equals("__MACOSX", ignoreCase = true) }) {
            return true
        }
        val leaf = fileName.trim()
        return leaf.startsWith("._") ||
            leaf.equals(".DS_Store", ignoreCase = true) ||
            leaf.equals("Thumbs.db", ignoreCase = true) ||
            leaf.equals("desktop.ini", ignoreCase = true)
    }

    private fun isValidLocalImageFile(file: File): Boolean {
        if (!file.exists() || !file.isFile || file.length() <= 0L) return false
        val name = file.name
        if (name.startsWith("._")) return false
        if (name.endsWith(".svg", ignoreCase = true)) return true
        return runCatching {
            val header = ByteArray(4)
            val bytesRead = file.inputStream().use { it.read(header) }
            if (bytesRead < 4) return@runCatching false
            // Reject macOS AppleDouble resource-fork files (magic 0x00051607)
            if (header[0] == 0x00.toByte() &&
                header[1] == 0x05.toByte() &&
                header[2] == 0x16.toByte() &&
                header[3] == 0x07.toByte()
            ) {
                return@runCatching false
            }
            val opts = android.graphics.BitmapFactory.Options().apply {
                inJustDecodeBounds = true
            }
            android.graphics.BitmapFactory.decodeFile(file.absolutePath, opts)
            opts.outWidth > 0 && opts.outHeight > 0
        }.getOrDefault(false)
    }
}
