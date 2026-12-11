package dev.roxy.kryptonplayer.core.torrent

import android.webkit.MimeTypeMap
import java.io.Closeable
import java.io.File
import java.util.Locale
import kotlinx.coroutines.flow.Flow

/**
 * Coarse media/file category used to organize extracted torrent pack entries.
 */
enum class ExtractedFileCategory {
    VIDEO,
    IMAGE,
    SUBTITLE,
    ARCHIVE,
    OTHER,
}

private val VIDEO_EXTENSIONS = setOf(
    "mp4", "mkv", "avi", "mov", "webm", "m4v", "ts", "m2ts", "mts",
    "flv", "wmv", "mpg", "mpeg", "3gp", "3g2", "ogv", "vob", "rmvb",
)

private val IMAGE_EXTENSIONS = setOf(
    "jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif", "avif", "tiff",
)

private val SUBTITLE_EXTENSIONS = setOf(
    "srt", "ass", "ssa", "vtt", "sub", "idx", "sup", "smi", "ttml",
)

private val ARCHIVE_EXTENSIONS = setOf(
    "zip", "rar", "7z", "tar", "gz", "bz2", "xz", "iso", "cbz", "cbr",
)

private val MIME_FALLBACK_MAP = mapOf(
    "mp4" to "video/mp4",
    "m4v" to "video/mp4",
    "mkv" to "video/x-matroska",
    "webm" to "video/webm",
    "avi" to "video/x-msvideo",
    "mov" to "video/quicktime",
    "ts" to "video/mp2t",
    "m2ts" to "video/mp2t",
    "mts" to "video/mp2t",
    "flv" to "video/x-flv",
    "wmv" to "video/x-ms-wmv",
    "3gp" to "video/3gpp",
    "ogv" to "video/ogg",
    "mpg" to "video/mpeg",
    "mpeg" to "video/mpeg",
    "jpg" to "image/jpeg",
    "jpeg" to "image/jpeg",
    "png" to "image/png",
    "webp" to "image/webp",
    "gif" to "image/gif",
    "bmp" to "image/bmp",
    "heic" to "image/heic",
    "avif" to "image/avif",
    "srt" to "application/x-subrip",
    "vtt" to "text/vtt",
    "ass" to "text/x-ssa",
    "ssa" to "text/x-ssa",
    "sub" to "text/plain",
    "zip" to "application/zip",
    "rar" to "application/vnd.rar",
    "7z" to "application/x-7z-compressed",
)

/**
 * Classifies a file name (or relative path) into an [ExtractedFileCategory] by its extension.
 */
fun classifyMediaExtension(fileName: String): ExtractedFileCategory {
    val ext = extractLowerExtension(fileName) ?: return ExtractedFileCategory.OTHER
    return when (ext) {
        in VIDEO_EXTENSIONS -> ExtractedFileCategory.VIDEO
        in IMAGE_EXTENSIONS -> ExtractedFileCategory.IMAGE
        in SUBTITLE_EXTENSIONS -> ExtractedFileCategory.SUBTITLE
        in ARCHIVE_EXTENSIONS -> ExtractedFileCategory.ARCHIVE
        else -> ExtractedFileCategory.OTHER
    }
}

/**
 * Resolves a best-effort MIME type for HTTP streaming and player handoff.
 */
fun inferTorrentMimeType(fileName: String): String {
    val ext = extractLowerExtension(fileName) ?: return "application/octet-stream"
    MIME_FALLBACK_MAP[ext]?.let { return it }
    return MimeTypeMap.getSingleton()
        .getMimeTypeFromExtension(ext)
        ?.takeIf { it.isNotBlank() }
        ?: "application/octet-stream"
}

private fun extractLowerExtension(fileName: String): String? {
    val baseName = fileName.substringAfterLast('/').substringAfterLast('\\')
    val dotIndex = baseName.lastIndexOf('.')
    if (dotIndex <= 0 || dotIndex >= baseName.length - 1) return null
    return baseName.substring(dotIndex + 1).lowercase(Locale.US)
}

/**
 * Metadata for an individual non-padding file inside a torrent pack.
 */
data class TorrentFileMetadata(
    val fileIndex: Int,
    val relativePath: String,
    val fileName: String,
    val size: Long,
    val category: ExtractedFileCategory,
)

/**
 * Resolved torrent pack descriptor returned from magnet or `.torrent` inspection.
 */
data class TorrentPackMetadata(
    val infoHash: String,
    val name: String,
    val totalSize: Long,
    val files: List<TorrentFileMetadata>,
)

/**
 * Real-time transfer and swarm state for an active torrent entry.
 */
data class TorrentProgressSnapshot(
    val infoHash: String,
    val state: String,
    val progress: Float,
    val downloadRateBytesPerSec: Long,
    val uploadRateBytesPerSec: Long,
    val numPeers: Int,
    val numSeeds: Int,
    val totalWantedBytes: Long,
    val totalWantedDoneBytes: Long,
    val errorMessage: String? = null,
)

/**
 * Seek-aware blocking byte stream backed by prioritized torrent pieces on disk.
 */
interface TorrentByteStream : Closeable {
    val totalSize: Long
    val fileName: String
    val mimeType: String
    fun read(buffer: ByteArray, offset: Int, length: Int): Int
}

/**
 * Privacy and sandboxing policy applied to the embedded BitTorrent session.
 */
data class TorrentPrivacyConfig(
    val sandboxEnabled: Boolean = true,
    val strictAnonymousMode: Boolean = false,
    val randomizePeerIdentity: Boolean = true,
)

/**
 * Engine contract for torrent metadata resolution, range streaming, and selective downloads.
 */
interface TorrentStreamProvider {
    suspend fun resolveMetadataFromMagnet(
        magnetUri: String,
        timeoutMs: Long = 45_000L,
    ): TorrentPackMetadata?

    suspend fun resolveMetadataFromTorrentFile(torrentFilePath: String): TorrentPackMetadata?

    fun getCachedMetadata(infoHash: String): TorrentPackMetadata?

    suspend fun openRangeStream(
        infoHash: String,
        fileIndex: Int,
        offset: Long,
        length: Long,
    ): TorrentByteStream?

    fun downloadFile(
        infoHash: String,
        fileIndex: Int,
        destDir: File? = null,
    ): Flow<TorrentProgressSnapshot>

    /**
     * Downloads multiple [fileIndices] in one warm torrent session without pausing between files,
     * copying each completed file into [destDir] and invoking [onFileReady] immediately upon completion.
     */
    suspend fun prefetchFiles(
        infoHash: String,
        fileIndices: List<Int>,
        destDir: File,
        onFileReady: suspend (fileIndex: Int, file: File) -> Unit = { _, _ -> },
    ) {
        destDir.mkdirs()
        val filesByIndex = getCachedMetadata(infoHash)?.files?.associateBy { it.fileIndex }.orEmpty()
        for (idx in fileIndices.distinct()) {
            var completed = false
            downloadFile(infoHash, idx, destDir).collect { snap ->
                if (!completed && snap.progress >= 1f && snap.errorMessage == null) {
                    completed = true
                    val rel = filesByIndex[idx]?.relativePath
                    val f = rel?.let { File(destDir, it) }
                    if (f != null && f.exists() && f.length() > 0L) {
                        onFileReady(idx, f)
                    }
                }
            }
        }
    }

    fun getProgressSnapshot(infoHash: String): TorrentProgressSnapshot?

    fun pauseOrCancel(infoHash: String, deleteFiles: Boolean = false)

    fun purgeAllCache(): Long

    fun configurePrivacy(config: TorrentPrivacyConfig) {}

    fun getPrivacyConfig(): TorrentPrivacyConfig = TorrentPrivacyConfig()

    fun releaseHandle(infoHash: String, deleteFiles: Boolean = false) {}
}
