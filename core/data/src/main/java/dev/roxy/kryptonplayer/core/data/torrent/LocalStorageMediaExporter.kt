package dev.roxy.kryptonplayer.core.data.torrent

import android.Manifest
import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.database.sqlite.SQLiteConstraintException
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.roxy.kryptonplayer.core.data.archive.SafeZipExtractor
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

sealed class LocalExportResult {
    data class Success(val uri: Uri, val displayLocation: String) : LocalExportResult()
    data class NeedsPermission(val permission: String) : LocalExportResult()
    data class Error(val message: String) : LocalExportResult()
}

@Singleton
class LocalStorageMediaExporter @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val legacyWriteMutex = Mutex()

    suspend fun exportToDeviceStorage(
        sourceFile: File,
        fileName: String,
        mimeType: String,
        category: String,
    ): LocalExportResult = withContext(Dispatchers.IO) {
        if (!sourceFile.exists() || !sourceFile.isFile) {
            return@withContext LocalExportResult.Error(
                "Source file does not exist or is not a file: ${sourceFile.absolutePath}",
            )
        }
        if (!sourceFile.canRead()) {
            return@withContext LocalExportResult.Error(
                "Source file is not readable: ${sourceFile.absolutePath}",
            )
        }

        val cleanFileName = sanitizeFileName(fileName, sourceFile.name)
        val normalizedCategory = normalizeCategory(category)
        val resolvedMimeType = resolveMimeType(mimeType, cleanFileName, normalizedCategory)
        val target = resolveExportTarget(normalizedCategory)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            exportWithMediaStoreApi29(
                sourceFile = sourceFile,
                cleanFileName = cleanFileName,
                resolvedMimeType = resolvedMimeType,
                target = target,
            )
        } else {
            exportToLegacyPublicDirectory(
                sourceFile = sourceFile,
                cleanFileName = cleanFileName,
                resolvedMimeType = resolvedMimeType,
                target = target,
            )
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private suspend fun exportWithMediaStoreApi29(
        sourceFile: File,
        cleanFileName: String,
        resolvedMimeType: String,
        target: ExportTarget,
    ): LocalExportResult {
        val resolver = context.contentResolver
        val collectionUri = when (target.normalizedCategory) {
            CATEGORY_VIDEO -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            CATEGORY_IMAGE -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            else -> MediaStore.Downloads.EXTERNAL_CONTENT_URI
        }

        var pendingUri: Uri? = null
        var insertedName = cleanFileName

        try {
            for (attempt in 0..MAX_MEDIASTORE_COLLISION_ATTEMPTS) {
                currentCoroutineContext().ensureActive()
                val candidateName = if (attempt == 0) {
                    cleanFileName
                } else {
                    buildDisambiguatedName(cleanFileName, attempt)
                }
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, candidateName)
                    put(MediaStore.MediaColumns.MIME_TYPE, resolvedMimeType)
                    put(MediaStore.MediaColumns.RELATIVE_PATH, target.relativeFolder)
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }

                val inserted = try {
                    resolver.insert(collectionUri, values)
                } catch (t: Throwable) {
                    if (t is CancellationException) throw t
                    if (attempt < MAX_MEDIASTORE_COLLISION_ATTEMPTS && isPotentialCollisionError(t)) {
                        null
                    } else {
                        throw t
                    }
                }

                if (inserted != null) {
                    pendingUri = inserted
                    insertedName = candidateName
                    break
                }
            }

            val targetUri = pendingUri
                ?: return LocalExportResult.Error("Failed to create MediaStore entry for $cleanFileName")

            resolver.openOutputStream(targetUri, "w")?.use { outputStream ->
                copyFileToStream(sourceFile, outputStream)
            } ?: throw IOException("Unable to open MediaStore output stream for $targetUri")

            val publishValues = ContentValues().apply {
                put(MediaStore.MediaColumns.IS_PENDING, 0)
            }
            val updatedRows = resolver.update(targetUri, publishValues, null, null)
            if (updatedRows == 0) {
                Log.w(TAG, "MediaStore IS_PENDING=0 update affected 0 rows for $targetUri")
            }

            val finalName = queryDisplayName(resolver, targetUri) ?: insertedName
            return LocalExportResult.Success(
                uri = targetUri,
                displayLocation = "${target.relativeFolder}/$finalName",
            )
        } catch (t: Throwable) {
            pendingUri?.let { uri ->
                runCatching { resolver.delete(uri, null, null) }
            }
            if (t is CancellationException) throw t
            Log.e(TAG, "Failed to export $cleanFileName via MediaStore", t)
            return LocalExportResult.Error(t.message ?: "Failed to export file to device storage")
        }
    }

    private suspend fun exportToLegacyPublicDirectory(
        sourceFile: File,
        cleanFileName: String,
        resolvedMimeType: String,
        target: ExportTarget,
    ): LocalExportResult {
        if (ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.WRITE_EXTERNAL_STORAGE,
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return LocalExportResult.NeedsPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }

        @Suppress("DEPRECATION")
        val publicRoot = Environment.getExternalStoragePublicDirectory(target.publicDirectoryType)
        val targetDir = File(publicRoot, APP_FOLDER)
        if (!targetDir.exists() && !targetDir.mkdirs() && !targetDir.isDirectory) {
            return LocalExportResult.Error("Failed to create export directory: ${targetDir.absolutePath}")
        }
        if (!targetDir.isDirectory) {
            return LocalExportResult.Error("Export path is not a directory: ${targetDir.absolutePath}")
        }

        var reservedFile: File? = null
        var createdNewFile = false
        return try {
            val resolution = legacyWriteMutex.withLock {
                resolveLegacyDestination(
                    sourceFile = sourceFile,
                    targetDir = targetDir,
                    cleanFileName = cleanFileName,
                )
            }

            val destFile = when (resolution) {
                is LegacyDestination.AlreadyPresent -> {
                    scanFileCleanly(resolution.file, resolvedMimeType)
                    return LocalExportResult.Success(
                        uri = Uri.fromFile(resolution.file),
                        displayLocation = "${target.relativeFolder}/${resolution.file.name}",
                    )
                }
                is LegacyDestination.ReservedNew -> {
                    reservedFile = resolution.file
                    createdNewFile = true
                    resolution.file
                }
            }

            FileOutputStream(destFile).use { outputStream ->
                copyFileToStream(sourceFile, outputStream)
            }
            scanFileCleanly(destFile, resolvedMimeType)
            LocalExportResult.Success(
                uri = Uri.fromFile(destFile),
                displayLocation = "${target.relativeFolder}/${destFile.name}",
            )
        } catch (t: Throwable) {
            if (createdNewFile) {
                reservedFile?.let { file -> runCatching { file.delete() } }
            }
            if (t is CancellationException) throw t
            Log.e(TAG, "Failed to export $cleanFileName to public directory", t)
            LocalExportResult.Error(t.message ?: "Failed to export file to device storage")
        }
    }

    private suspend fun resolveLegacyDestination(
        sourceFile: File,
        targetDir: File,
        cleanFileName: String,
    ): LegacyDestination {
        for (attempt in 0..MAX_LEGACY_COLLISION_ATTEMPTS) {
            currentCoroutineContext().ensureActive()
            val candidateName = if (attempt == 0) {
                cleanFileName
            } else {
                buildDisambiguatedName(cleanFileName, attempt)
            }
            val candidate = File(targetDir, candidateName)
            if (candidate.exists()) {
                if (candidate.isFile && hasIdenticalContent(sourceFile, candidate)) {
                    return LegacyDestination.AlreadyPresent(candidate)
                }
                continue
            }
            if (candidate.createNewFile()) {
                return LegacyDestination.ReservedNew(candidate)
            }
        }
        throw IOException("Could not allocate unique destination filename for $cleanFileName")
    }

    private suspend fun copyFileToStream(sourceFile: File, outputStream: OutputStream) {
        val buffer = ByteArray(COPY_BUFFER_SIZE)
        BufferedInputStream(FileInputStream(sourceFile), COPY_BUFFER_SIZE).use { input ->
            val bufferedOut = BufferedOutputStream(outputStream, COPY_BUFFER_SIZE)
            while (true) {
                currentCoroutineContext().ensureActive()
                val bytesRead = input.read(buffer)
                if (bytesRead < 0) break
                if (bytesRead > 0) {
                    bufferedOut.write(buffer, 0, bytesRead)
                }
            }
            bufferedOut.flush()
            outputStream.flush()
        }
    }

    private suspend fun hasIdenticalContent(first: File, second: File): Boolean {
        if (!first.exists() || !second.exists() || !first.isFile || !second.isFile) return false
        val sameCanonical = runCatching { first.canonicalFile == second.canonicalFile }.getOrDefault(false)
        if (sameCanonical) return true
        val length = first.length()
        if (length != second.length()) return false
        if (length == 0L) return true

        val buf1 = ByteArray(COMPARE_BUFFER_SIZE)
        val buf2 = ByteArray(COMPARE_BUFFER_SIZE)
        return BufferedInputStream(FileInputStream(first), COMPARE_BUFFER_SIZE).use { in1 ->
            BufferedInputStream(FileInputStream(second), COMPARE_BUFFER_SIZE).use { in2 ->
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val r1 = readFullChunk(in1, buf1)
                    val r2 = readFullChunk(in2, buf2)
                    if (r1 != r2) return@use false
                    if (r1 == 0) return@use true
                    for (i in 0 until r1) {
                        if (buf1[i] != buf2[i]) return@use false
                    }
                }
                @Suppress("UNREACHABLE_CODE")
                false
            }
        }
    }

    private fun readFullChunk(input: InputStream, buffer: ByteArray): Int {
        var totalRead = 0
        while (totalRead < buffer.size) {
            val count = input.read(buffer, totalRead, buffer.size - totalRead)
            if (count < 0) break
            totalRead += count
        }
        return totalRead
    }

    private suspend fun scanFileCleanly(file: File, mimeType: String) {
        withTimeoutOrNull(MEDIA_SCAN_TIMEOUT_MS) {
            suspendCancellableCoroutine { continuation ->
                try {
                    MediaScannerConnection.scanFile(
                        context,
                        arrayOf(file.absolutePath),
                        arrayOf(mimeType),
                    ) { _, _ ->
                        if (continuation.isActive) {
                            continuation.resume(Unit)
                        }
                    }
                } catch (t: Throwable) {
                    Log.w(TAG, "MediaScannerConnection.scanFile failed for ${file.absolutePath}", t)
                    if (continuation.isActive) {
                        continuation.resume(Unit)
                    }
                }
            }
        }
    }

    private fun queryDisplayName(resolver: ContentResolver, uri: Uri): String? =
        runCatching {
            resolver.query(
                uri,
                arrayOf(MediaStore.MediaColumns.DISPLAY_NAME),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val colIndex = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                    if (colIndex >= 0) {
                        cursor.getString(colIndex)?.takeIf { it.isNotBlank() }
                    } else {
                        null
                    }
                } else {
                    null
                }
            }
        }.getOrNull()

    private fun resolveExportTarget(normalizedCategory: String): ExportTarget {
        val publicDirectoryType = when (normalizedCategory) {
            CATEGORY_VIDEO -> Environment.DIRECTORY_MOVIES
            CATEGORY_IMAGE -> Environment.DIRECTORY_PICTURES
            else -> Environment.DIRECTORY_DOWNLOADS
        }
        return ExportTarget(
            relativeFolder = "$publicDirectoryType/$APP_FOLDER",
            publicDirectoryType = publicDirectoryType,
            normalizedCategory = normalizedCategory,
        )
    }

    private fun normalizeCategory(category: String): String =
        when (category.trim().uppercase(Locale.ROOT)) {
            CATEGORY_VIDEO -> CATEGORY_VIDEO
            CATEGORY_IMAGE -> CATEGORY_IMAGE
            CATEGORY_SUBTITLE -> CATEGORY_SUBTITLE
            CATEGORY_ARCHIVE -> CATEGORY_ARCHIVE
            else -> CATEGORY_OTHER
        }

    private fun resolveMimeType(
        providedMimeType: String,
        fileName: String,
        normalizedCategory: String,
    ): String {
        val trimmed = providedMimeType.trim()
        val inferred = SafeZipExtractor.mimeTypeFor(fileName)
        val candidate = when {
            trimmed.isNotBlank() &&
                trimmed.contains('/') &&
                !trimmed.equals("application/octet-stream", ignoreCase = true) -> trimmed
            !inferred.equals("application/octet-stream", ignoreCase = true) -> inferred
            trimmed.isNotBlank() && trimmed.contains('/') -> trimmed
            else -> "application/octet-stream"
        }

        return when (normalizedCategory) {
            CATEGORY_VIDEO -> when {
                candidate.startsWith("video/", ignoreCase = true) -> candidate
                inferred.startsWith("video/", ignoreCase = true) -> inferred
                else -> "video/mp4"
            }
            CATEGORY_IMAGE -> when {
                candidate.startsWith("image/", ignoreCase = true) -> candidate
                inferred.startsWith("image/", ignoreCase = true) -> inferred
                else -> "image/jpeg"
            }
            else -> candidate
        }
    }

    private fun sanitizeFileName(rawFileName: String, fallbackName: String): String {
        val candidateBase = rawFileName
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .trim()
            .ifBlank { fallbackName.substringAfterLast('/').substringAfterLast('\\').trim() }
            .ifBlank { DEFAULT_EXPORT_NAME }

        val sanitized = candidateBase
            .replace(INVALID_FILENAME_CHARS_REGEX, "_")
            .trim()
            .trim('.')
            .ifBlank { DEFAULT_EXPORT_NAME }

        if (sanitized.length <= MAX_FILE_NAME_LENGTH) return sanitized

        val (stem, ext) = splitStemAndExtension(sanitized)
        val maxStemLength = (MAX_FILE_NAME_LENGTH - ext.length).coerceAtLeast(16)
        return stem.take(maxStemLength) + ext
    }

    private fun buildDisambiguatedName(cleanFileName: String, index: Int): String {
        val (stem, ext) = splitStemAndExtension(cleanFileName)
        val suffix = " ($index)"
        val maxStemLength = (MAX_FILE_NAME_LENGTH - ext.length - suffix.length).coerceAtLeast(8)
        return "${stem.take(maxStemLength)}$suffix$ext"
    }

    private fun splitStemAndExtension(fileName: String): Pair<String, String> {
        val dotIndex = fileName.lastIndexOf('.')
        return if (dotIndex > 0 && dotIndex < fileName.length - 1) {
            fileName.substring(0, dotIndex) to fileName.substring(dotIndex)
        } else {
            fileName to ""
        }
    }

    private fun isPotentialCollisionError(error: Throwable): Boolean {
        if (error is SQLiteConstraintException) return true
        val message = error.message ?: return false
        return message.contains("unique", ignoreCase = true) ||
            message.contains("exist", ignoreCase = true) ||
            message.contains("collision", ignoreCase = true)
    }

    private data class ExportTarget(
        val relativeFolder: String,
        val publicDirectoryType: String,
        val normalizedCategory: String,
    )

    private sealed interface LegacyDestination {
        data class AlreadyPresent(val file: File) : LegacyDestination
        data class ReservedNew(val file: File) : LegacyDestination
    }

    companion object {
        private const val TAG = "LocalMediaExporter"
        private const val APP_FOLDER = "KryptonPlayer"
        private const val DEFAULT_EXPORT_NAME = "krypton_export"

        private const val CATEGORY_VIDEO = "VIDEO"
        private const val CATEGORY_IMAGE = "IMAGE"
        private const val CATEGORY_SUBTITLE = "SUBTITLE"
        private const val CATEGORY_ARCHIVE = "ARCHIVE"
        private const val CATEGORY_OTHER = "OTHER"

        private const val COPY_BUFFER_SIZE = 256 * 1024
        private const val COMPARE_BUFFER_SIZE = 64 * 1024
        private const val MAX_FILE_NAME_LENGTH = 200
        private const val MAX_MEDIASTORE_COLLISION_ATTEMPTS = 20
        private const val MAX_LEGACY_COLLISION_ATTEMPTS = 10_000
        private const val MEDIA_SCAN_TIMEOUT_MS = 2_500L

        private val INVALID_FILENAME_CHARS_REGEX = Regex("[\\u0000-\\u001F<>:\"/\\\\|?*]")
    }
}
