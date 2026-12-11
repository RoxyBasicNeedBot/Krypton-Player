package dev.roxy.kryptonplayer.core.data.archive

import android.os.StatFs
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
import java.util.zip.ZipFile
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

data class SafeZipReport(
    val extracted: List<ExtractedZipEntry>,
    val blockedEntries: List<String>,
    val skippedRatioBombs: Int,
)

@Singleton
class SafeZipExtractor @Inject constructor() {

    suspend fun extract(
        zipFile: File,
        destDir: File,
        onProgress: ((ExtractionProgress) -> Unit)? = null,
    ): List<ExtractedZipEntry> = extractSafely(
        zipFile = zipFile,
        destDir = destDir,
        recursionDepth = 0,
        onProgress = onProgress,
    ).extracted

    suspend fun extract(
        inputStream: InputStream,
        destDir: File,
        onProgress: ((ExtractionProgress) -> Unit)? = null,
    ): List<ExtractedZipEntry> = withContext(Dispatchers.IO) {
        extractFromStreamSafely(
            inputStream = inputStream,
            destDir = destDir,
            recursionDepth = 0,
            knownUncompressedBytes = 0L,
            onProgress = onProgress,
        ).extracted
    }

    suspend fun extractSafely(
        zipFile: File,
        destDir: File,
        recursionDepth: Int = 0,
        onProgress: ((ExtractionProgress) -> Unit)? = null,
    ): SafeZipReport = withContext(Dispatchers.IO) {
        if (recursionDepth > MAX_RECURSION_DEPTH) {
            throw SecurityException("Archive nesting depth exceeds limit ($MAX_RECURSION_DEPTH)")
        }
        if (!zipFile.exists() || !zipFile.isFile) {
            throw IOException("Zip file does not exist: ${zipFile.absolutePath}")
        }
        if (zipFile.length() <= 0L) {
            throw IOException("Zip file is empty: ${zipFile.name}")
        }

        val knownUncompressedBytes = runCatching {
            ZipFile(zipFile).use { zf ->
                var total = 0L
                val entries = zf.entries()
                while (entries.hasMoreElements()) {
                    val sz = entries.nextElement().size
                    if (sz > SafeArchiveRules.MAX_ENTRY_BYTES) {
                        throw SecurityException("Zip entry exceeds maximum size (4 GiB)")
                    }
                    if (sz > 0L) {
                        if (sz > MAX_TOTAL_BYTES - total) {
                            throw SecurityException("Zip archive exceeds maximum decompressed size ($MAX_TOTAL_BYTES bytes)")
                        }
                        total += sz
                    }
                }
                total
            }
        }.getOrElse { err ->
            if (err is SecurityException) throw err
            0L
        }

        FileInputStream(zipFile).use { stream ->
            extractFromStreamSafely(
                inputStream = stream,
                destDir = destDir,
                recursionDepth = recursionDepth,
                knownUncompressedBytes = knownUncompressedBytes,
                onProgress = onProgress,
            )
        }
    }

    private suspend fun extractFromStreamSafely(
        inputStream: InputStream,
        destDir: File,
        recursionDepth: Int,
        knownUncompressedBytes: Long,
        onProgress: ((ExtractionProgress) -> Unit)?,
    ): SafeZipReport {
        if (recursionDepth > MAX_RECURSION_DEPTH) {
            throw SecurityException("Archive nesting depth exceeds limit ($MAX_RECURSION_DEPTH)")
        }
        val destExistedNonEmpty = destDir.exists() && (destDir.list()?.isNotEmpty() == true)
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

        val availableBytes = StatFs(destRoot.absolutePath).availableBytes
        if (knownUncompressedBytes > 0L &&
            (availableBytes <= SafeArchiveRules.STORAGE_RESERVE_BYTES ||
                knownUncompressedBytes > availableBytes - SafeArchiveRules.STORAGE_RESERVE_BYTES)
        ) {
            throw IOException("Insufficient storage space for archive extraction.")
        }

        val extractedEntries = mutableListOf<ExtractedZipEntry>()
        val blockedEntries = mutableListOf<String>()
        var skippedRatioBombs = 0
        val buffer = ByteArray(BUFFER_SIZE)
        val headerBuffer = ByteArray(SafeArchiveRules.HEADER_INSPECT_BYTES)
        var entryCount = 0
        var entriesProcessed = 0
        var totalBytesWritten = 0L
        var lastProgressBytes = 0L
        var currentPartFile: File? = null

        val bufferedStream = if (inputStream is BufferedInputStream) {
            inputStream
        } else {
            BufferedInputStream(inputStream, BUFFER_SIZE)
        }

        try {
            ZipInputStream(bufferedStream).use { zipIn ->
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val entry = zipIn.nextEntry ?: break

                    entryCount++
                    if (entryCount > MAX_ENTRIES) {
                        throw SecurityException("Zip archive exceeds maximum entry count ($MAX_ENTRIES)")
                    }

                    val rawEntryName = entry.name.orEmpty()
                    if (SafeArchiveRules.isMetadataJunkPath(rawEntryName)) {
                        zipIn.closeEntry()
                        continue
                    }

                    if (SafeArchiveRules.isSuspiciousEntryPath(rawEntryName)) {
                        blockedEntries.add(rawEntryName)
                        zipIn.closeEntry()
                        continue
                    }

                    val targetFile = resolveSafeTarget(
                        destRoot = destRoot,
                        destRootPrefix = destRootPrefix,
                        entryName = rawEntryName,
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
                        throw SecurityException("Zip-Slip vulnerability detected: $rawEntryName")
                    }

                    val declaredSize = entry.size
                    if (declaredSize > SafeArchiveRules.MAX_ENTRY_BYTES) {
                        throw SecurityException("Zip entry exceeds maximum allowed size (4 GiB): $rawEntryName")
                    }
                    if (declaredSize > 0L) {
                        if (declaredSize > MAX_TOTAL_BYTES - totalBytesWritten) {
                            throw SecurityException(
                                "Zip archive exceeds maximum decompressed size ($MAX_TOTAL_BYTES bytes)",
                            )
                        }
                        if (availableBytes <= SafeArchiveRules.STORAGE_RESERVE_BYTES ||
                            totalBytesWritten + declaredSize > availableBytes - SafeArchiveRules.STORAGE_RESERVE_BYTES
                        ) {
                            throw IOException("Insufficient storage space for archive extraction.")
                        }
                        if (entry.compressedSize > 0L &&
                            SafeArchiveRules.isZipBombRatio(
                                totalWrittenBytes = totalBytesWritten + declaredSize,
                                entryBytes = declaredSize,
                                compressedBytes = entry.compressedSize,
                            )
                        ) {
                            skippedRatioBombs++
                            throw SecurityException("Zip-bomb compression ratio detected")
                        }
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

                    val partFile = File(parentDir ?: destRoot, ".${targetFile.name}.$entryCount.part")
                    if (!partFile.canonicalPath.startsWith(destRootPrefix)) {
                        throw SecurityException("Invalid temporary extraction path: $relativePath")
                    }
                    currentPartFile = partFile

                    var entryBytesWritten = 0L
                    var headerCollected = 0
                    var dangerousMagicFound = false

                    BufferedOutputStream(FileOutputStream(partFile), BUFFER_SIZE).use { out ->
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val bytesRead = zipIn.read(buffer)
                            if (bytesRead < 0) break
                            if (bytesRead == 0) continue

                            if (headerCollected < headerBuffer.size) {
                                val toCopy = minOf(bytesRead, headerBuffer.size - headerCollected)
                                System.arraycopy(buffer, 0, headerBuffer, headerCollected, toCopy)
                                headerCollected += toCopy
                                val slice = if (headerCollected == headerBuffer.size) {
                                    headerBuffer
                                } else {
                                    headerBuffer.copyOf(headerCollected)
                                }
                                if (SafeArchiveRules.detectDangerousMagic(slice) != null) {
                                    dangerousMagicFound = true
                                    break
                                }
                            }

                            if (bytesRead.toLong() > SafeArchiveRules.MAX_ENTRY_BYTES - entryBytesWritten) {
                                throw SecurityException("Zip entry exceeds maximum allowed size (4 GiB): $relativePath")
                            }
                            if (bytesRead.toLong() > MAX_TOTAL_BYTES - totalBytesWritten) {
                                throw SecurityException(
                                    "Zip archive exceeds maximum decompressed size ($MAX_TOTAL_BYTES bytes)",
                                )
                            }
                            if (availableBytes <= SafeArchiveRules.STORAGE_RESERVE_BYTES ||
                                totalBytesWritten + bytesRead > availableBytes - SafeArchiveRules.STORAGE_RESERVE_BYTES
                            ) {
                                throw IOException("Insufficient storage space for archive extraction.")
                            }

                            totalBytesWritten += bytesRead
                            entryBytesWritten += bytesRead

                            if (entry.compressedSize > 0L &&
                                SafeArchiveRules.isZipBombRatio(
                                    totalWrittenBytes = totalBytesWritten,
                                    entryBytes = entryBytesWritten,
                                    compressedBytes = entry.compressedSize,
                                )
                            ) {
                                skippedRatioBombs++
                                throw SecurityException("Zip-bomb compression ratio detected")
                            }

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
                        if (!dangerousMagicFound) {
                            out.flush()
                        }
                    }

                    if (dangerousMagicFound) {
                        runCatching { partFile.delete() }
                        currentPartFile = null
                        blockedEntries.add(relativePath)
                        zipIn.closeEntry()
                        continue
                    }

                    zipIn.closeEntry()

                    if (entry.compressedSize > 0L &&
                        SafeArchiveRules.isZipBombRatio(
                            totalWrittenBytes = totalBytesWritten,
                            entryBytes = entryBytesWritten,
                            compressedBytes = entry.compressedSize,
                        )
                    ) {
                        skippedRatioBombs++
                        throw SecurityException("Zip-bomb compression ratio detected")
                    }

                    if (targetFile.exists()) {
                        targetFile.delete()
                    }
                    if (!partFile.renameTo(targetFile)) {
                        partFile.copyTo(targetFile, overwrite = true)
                        partFile.delete()
                    }
                    currentPartFile = null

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
                }
            }
        } catch (t: Throwable) {
            runCatching { currentPartFile?.delete() }
            extractedEntries.forEach { runCatching { it.file.delete() } }
            if (!destExistedNonEmpty) {
                runCatching { destRoot.deleteRecursively() }
            } else {
                SafeArchiveRules.cleanupEmptyDirectories(destRoot)
            }
            throw t
        }

        return SafeZipReport(
            extracted = extractedEntries,
            blockedEntries = blockedEntries,
            skippedRatioBombs = skippedRatioBombs,
        )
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
        if (normalized.isEmpty() || SafeArchiveRules.isMetadataJunkPath(normalized)) {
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

    private fun hasWindowsDrivePrefix(path: String): Boolean =
        path.length >= 2 && path[0].isLetter() && path[1] == ':'

    companion object {
        const val MAX_TOTAL_BYTES: Long = 16L * 1024 * 1024 * 1024
        const val MAX_ENTRIES: Int = 10_000
        const val MAX_RECURSION_DEPTH: Int = 2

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
            "heic", "heif", "avif",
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
