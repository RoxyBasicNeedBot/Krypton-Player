package dev.roxy.kryptonplayer.core.data.archive

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.Locale
import java.util.zip.ZipInputStream
import javax.inject.Inject
import javax.inject.Singleton

data class ExtractionProgress(
    val entriesProcessed: Int,
    val bytesWritten: Long,
    val currentEntryName: String,
)

data class ExtractedZipEntry(
    val relativePath: String,
    val file: File,
    val size: Long,
    val category: String,
)

@Singleton
class SafeZipExtractor @Inject constructor() {

    suspend fun extract(
        zipFile: File,
        destDir: File,
        onProgress: ((ExtractionProgress) -> Unit)? = null,
    ): List<ExtractedZipEntry> = withContext(Dispatchers.IO) {
        if (!zipFile.exists() || !zipFile.isFile) {
            throw IOException("Zip file does not exist: ${zipFile.absolutePath}")
        }
        FileInputStream(zipFile).use { stream ->
            extractFromStream(stream, destDir, onProgress)
        }
    }

    suspend fun extract(
        inputStream: InputStream,
        destDir: File,
        onProgress: ((ExtractionProgress) -> Unit)? = null,
    ): List<ExtractedZipEntry> = withContext(Dispatchers.IO) {
        extractFromStream(inputStream, destDir, onProgress)
    }

    private suspend fun extractFromStream(
        inputStream: InputStream,
        destDir: File,
        onProgress: ((ExtractionProgress) -> Unit)?,
    ): List<ExtractedZipEntry> {
        if (!destDir.exists() && !destDir.mkdirs() && !destDir.isDirectory) {
            throw IOException("Failed to create destination directory: ${destDir.absolutePath}")
        }
        if (destDir.exists() && !destDir.isDirectory) {
            throw IOException("Destination path is not a directory: ${destDir.absolutePath}")
        }

        val destRoot = destDir.canonicalFile
        val destRootPrefix = destRoot.canonicalPath.let { path ->
            if (path.endsWith(File.separator)) path else path + File.separator
        }

        val extractedEntries = mutableListOf<ExtractedZipEntry>()
        val buffer = ByteArray(BUFFER_SIZE)
        var entryCount = 0
        var entriesProcessed = 0
        var totalBytesWritten = 0L
        var lastProgressBytes = 0L

        val bufferedStream = if (inputStream is BufferedInputStream) {
            inputStream
        } else {
            BufferedInputStream(inputStream, BUFFER_SIZE)
        }

        ZipInputStream(bufferedStream).use { zipIn ->
            while (true) {
                currentCoroutineContext().ensureActive()
                val entry = zipIn.nextEntry ?: break

                entryCount++
                if (entryCount > MAX_ENTRIES) {
                    throw SecurityException("Zip archive exceeds maximum entry count ($MAX_ENTRIES)")
                }

                val targetFile = resolveSafeTarget(
                    destRoot = destRoot,
                    destRootPrefix = destRootPrefix,
                    entryName = entry.name,
                    isDirectory = entry.isDirectory,
                )

                if (targetFile == null) {
                    zipIn.closeEntry()
                    continue
                }

                if (entry.isDirectory) {
                    if (!targetFile.exists() && !targetFile.mkdirs() && !targetFile.isDirectory) {
                        throw IOException("Failed to create directory: ${targetFile.absolutePath}")
                    }
                    zipIn.closeEntry()
                    continue
                }

                val canonicalPath = targetFile.canonicalPath
                if (!canonicalPath.startsWith(destRootPrefix)) {
                    throw SecurityException("Zip-Slip vulnerability detected: ${entry.name}")
                }

                if (entry.size > 0 && entry.size > MAX_TOTAL_BYTES - totalBytesWritten) {
                    throw SecurityException(
                        "Zip archive exceeds maximum decompressed size ($MAX_TOTAL_BYTES bytes)",
                    )
                }

                val relativePath = canonicalPath
                    .removePrefix(destRootPrefix)
                    .replace(File.separatorChar, '/')

                val parentDir = targetFile.parentFile
                if (parentDir != null && ((!parentDir.exists() && !parentDir.mkdirs()) || !parentDir.isDirectory)) {
                    throw IOException("Failed to create parent directory: ${parentDir.absolutePath}")
                }
                if (targetFile.exists() && targetFile.isDirectory) {
                    throw IOException("Target path is an existing directory: $relativePath")
                }

                var entryBytesWritten = 0L
                try {
                    BufferedOutputStream(FileOutputStream(targetFile), BUFFER_SIZE).use { out ->
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val bytesRead = zipIn.read(buffer)
                            if (bytesRead < 0) break
                            if (bytesRead == 0) continue

                            if (bytesRead.toLong() > MAX_TOTAL_BYTES - totalBytesWritten) {
                                throw SecurityException(
                                    "Zip archive exceeds maximum decompressed size ($MAX_TOTAL_BYTES bytes)",
                                )
                            }

                            totalBytesWritten += bytesRead
                            entryBytesWritten += bytesRead
                            out.write(buffer, 0, bytesRead)

                            if (totalBytesWritten - lastProgressBytes >= PROGRESS_BYTE_INTERVAL) {
                                lastProgressBytes = totalBytesWritten
                                onProgress?.invoke(
                                    ExtractionProgress(
                                        entriesProcessed = entriesProcessed,
                                        bytesWritten = totalBytesWritten,
                                        currentEntryName = relativePath,
                                    ),
                                )
                            }
                        }
                    }
                } catch (t: Throwable) {
                    targetFile.delete()
                    throw t
                }

                entriesProcessed++
                extractedEntries.add(
                    ExtractedZipEntry(
                        relativePath = relativePath,
                        file = targetFile,
                        size = entryBytesWritten,
                        category = classifyFile(relativePath),
                    ),
                )
                lastProgressBytes = totalBytesWritten
                onProgress?.invoke(
                    ExtractionProgress(
                        entriesProcessed = entriesProcessed,
                        bytesWritten = totalBytesWritten,
                        currentEntryName = relativePath,
                    ),
                )
                zipIn.closeEntry()
            }
        }

        return extractedEntries
    }

    private fun resolveSafeTarget(
        destRoot: File,
        destRootPrefix: String,
        entryName: String,
        isDirectory: Boolean,
    ): File? {
        if (entryName.indexOf('\u0000') >= 0) {
            throw SecurityException("Invalid null byte in zip entry name")
        }
        val normalized = entryName.replace('\\', '/')
        if (normalized.isEmpty() || isMetadataJunkPath(normalized)) {
            return null
        }
        if (normalized.startsWith("/") || hasWindowsDrivePrefix(normalized)) {
            throw SecurityException("Zip-Slip vulnerability detected: $entryName")
        }

        val candidate = File(destRoot, normalized).canonicalFile
        val canonicalPath = candidate.canonicalPath
        if (isDirectory && canonicalPath == destRoot.canonicalPath) {
            return null
        }
        if (!canonicalPath.startsWith(destRootPrefix)) {
            throw SecurityException("Zip-Slip vulnerability detected: $entryName")
        }
        return candidate
    }

    private fun isMetadataJunkPath(normalizedPath: String): Boolean {
        val segments = normalizedPath.split('/').filter { it.isNotEmpty() }
        if (segments.isEmpty()) return true
        if (segments.any { it.equals("__MACOSX", ignoreCase = true) }) return true
        val leafName = segments.last()
        return leafName.startsWith("._") ||
            leafName.equals(".DS_Store", ignoreCase = true) ||
            leafName.equals("Thumbs.db", ignoreCase = true) ||
            leafName.equals("desktop.ini", ignoreCase = true)
    }

    private fun hasWindowsDrivePrefix(path: String): Boolean =
        path.length >= 2 && path[0].isLetter() && path[1] == ':'

    companion object {
        const val MAX_TOTAL_BYTES: Long = 16L * 1024 * 1024 * 1024
        const val MAX_ENTRIES: Int = 10_000

        private const val BUFFER_SIZE = 64 * 1024
        private const val PROGRESS_BYTE_INTERVAL = 256L * 1024L

        const val CATEGORY_VIDEO = "VIDEO"
        const val CATEGORY_IMAGE = "IMAGE"
        const val CATEGORY_SUBTITLE = "SUBTITLE"
        const val CATEGORY_ARCHIVE = "ARCHIVE"
        const val CATEGORY_OTHER = "OTHER"

        private val VIDEO_EXTENSIONS = setOf(
            "mp4", "mkv", "mov", "webm", "avi", "flv", "wmv", "m4v",
            "3gp", "3gpp", "3g2", "ts", "m2ts", "mts", "mpg", "mpeg",
            "m2v", "mpeg2", "vob", "ogv", "mxf", "rmvb", "rm", "asf",
            "f4v", "divx",
        )

        private val IMAGE_EXTENSIONS = setOf(
            "jpg", "jpeg", "png", "gif", "webp", "bmp", "tiff", "tif",
            "svg", "heic", "heif", "avif", "ico",
        )

        private val SUBTITLE_EXTENSIONS = setOf(
            "srt", "ssa", "ass", "vtt", "ttml", "sub", "idx", "smi",
            "sami", "lrc", "dfxp",
        )

        private val ARCHIVE_EXTENSIONS = setOf(
            "zip", "rar", "7z", "tar", "gz", "tgz", "bz2", "xz",
            "zst", "cbz", "cbr",
        )

        private val MIME_TYPES = mapOf(
            // Video
            "mp4" to "video/mp4",
            "m4v" to "video/mp4",
            "f4v" to "video/mp4",
            "mkv" to "video/x-matroska",
            "webm" to "video/webm",
            "mov" to "video/quicktime",
            "avi" to "video/x-msvideo",
            "flv" to "video/x-flv",
            "wmv" to "video/x-ms-wmv",
            "asf" to "video/x-ms-asf",
            "3gp" to "video/3gpp",
            "3gpp" to "video/3gpp",
            "3g2" to "video/3gpp2",
            "ts" to "video/mp2t",
            "m2ts" to "video/mp2t",
            "mts" to "video/mp2t",
            "mpg" to "video/mpeg",
            "mpeg" to "video/mpeg",
            "m2v" to "video/mpeg",
            "mpeg2" to "video/mpeg",
            "vob" to "video/dvd",
            "ogv" to "video/ogg",
            "mxf" to "application/mxf",
            "rm" to "application/vnd.rn-realmedia",
            "rmvb" to "application/vnd.rn-realmedia",
            "divx" to "video/divx",
            // Image
            "jpg" to "image/jpeg",
            "jpeg" to "image/jpeg",
            "png" to "image/png",
            "gif" to "image/gif",
            "webp" to "image/webp",
            "bmp" to "image/bmp",
            "tiff" to "image/tiff",
            "tif" to "image/tiff",
            "svg" to "image/svg+xml",
            "heic" to "image/heic",
            "heif" to "image/heif",
            "avif" to "image/avif",
            "ico" to "image/x-icon",
            // Subtitle
            "srt" to "application/x-subrip",
            "vtt" to "text/vtt",
            "ass" to "text/x-ssa",
            "ssa" to "text/x-ssa",
            "ttml" to "application/ttml+xml",
            "dfxp" to "application/ttml+xml",
            "sub" to "text/x-microdvd",
            "idx" to "application/x-vobsub",
            "smi" to "application/smil+xml",
            "sami" to "application/smil+xml",
            "lrc" to "text/plain",
            // Archive
            "zip" to "application/zip",
            "cbz" to "application/zip",
            "rar" to "application/vnd.rar",
            "cbr" to "application/vnd.rar",
            "7z" to "application/x-7z-compressed",
            "tar" to "application/x-tar",
            "gz" to "application/gzip",
            "tgz" to "application/gzip",
            "bz2" to "application/x-bzip2",
            "xz" to "application/x-xz",
            "zst" to "application/zstd",
            // Common OTHER media / metadata
            "mp3" to "audio/mpeg",
            "aac" to "audio/aac",
            "flac" to "audio/flac",
            "m4a" to "audio/mp4",
            "ogg" to "audio/ogg",
            "opus" to "audio/opus",
            "wav" to "audio/wav",
            "txt" to "text/plain",
            "nfo" to "text/plain",
            "json" to "application/json",
            "xml" to "application/xml",
            "pdf" to "application/pdf",
        )

        fun extractExtension(fileNameOrPath: String): String {
            val fileName = fileNameOrPath.substringAfterLast('/').substringAfterLast('\\')
            val dotIndex = fileName.lastIndexOf('.')
            if (dotIndex < 0 || dotIndex == fileName.lastIndex) return ""
            return fileName.substring(dotIndex + 1).lowercase(Locale.ROOT)
        }

        fun classifyExtension(extension: String): String {
            val normalized = extension.trim().trimStart('.').lowercase(Locale.ROOT)
            return when (normalized) {
                in VIDEO_EXTENSIONS -> CATEGORY_VIDEO
                in IMAGE_EXTENSIONS -> CATEGORY_IMAGE
                in SUBTITLE_EXTENSIONS -> CATEGORY_SUBTITLE
                in ARCHIVE_EXTENSIONS -> CATEGORY_ARCHIVE
                else -> CATEGORY_OTHER
            }
        }

        fun classifyFile(fileNameOrPath: String): String =
            classifyExtension(extractExtension(fileNameOrPath))

        fun mimeTypeForExtension(extension: String): String {
            val normalized = extension.trim().trimStart('.').lowercase(Locale.ROOT)
            return MIME_TYPES[normalized] ?: "application/octet-stream"
        }

        fun mimeTypeFor(fileNameOrPath: String): String =
            mimeTypeForExtension(extractExtension(fileNameOrPath))
    }
}
