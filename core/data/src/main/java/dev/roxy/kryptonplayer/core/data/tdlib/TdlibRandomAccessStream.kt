package dev.roxy.kryptonplayer.core.data.tdlib

import android.util.Log
import org.drinkless.tdlib.TdApi
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Pure Kotlin random-access stream that reads video directly from Telegram Data Centers
 * using progressive disk-buffered chunk streaming via TDLib MTProto.
 *
 * Coordinates with TDLib's internal download engine:
 * 1. Progressive streaming window: Keeps offset constant during sequential playback and smoothly
 *    expands the limit forward without resetting the streaming offset, preventing TDLib from
 *    canceling active in-flight MTProto chunk downloads.
 * 2. On explicit seek (random access), shifts stream offset to requested position with priority 32.
 * 3. Respects active background downloads ([TdlibManager.isExplicitFullDownload]) so playback
 *    never cancels ongoing full downloads.
 * 4. RandomAccessFile disk reads directly from TDLib's native local storage for zero-copy reads.
 */
class TdlibDownloadException(
    val errorCode: Int,
    val errorMessage: String,
    message: String = "[TDLib MTProto] DownloadFile failed ($errorCode): $errorMessage",
) : IOException(message)

class TdlibRandomAccessStream(
    private val tdlibManager: TdlibManager,
    private val tdlibFileId: Int,
    private val totalFileSize: Long,
    private val localFilePath: String,
) : AutoCloseable {

    companion object {
        private const val TAG = "TdlibRandomAccessStream"
        private const val READ_WAIT_TIMEOUT_MS = 60_000L
        private const val POLL_INTERVAL_MS = 10L
        private const val PREBUFFER_TIMEOUT_MS = 45_000L
        private const val STREAM_REISSUE_COOLDOWN_MS = 8_000L
        private const val CURSOR_SWITCH_DEBOUNCE_MS = 350L
        private const val BOUNDED_PROBE_PRIORITY_MS = 1_500L
        private const val BOUNDED_PROBE_MIN_WINDOW = 512 * 1024L // 512 KB minimum bounded probe
        private const val CONTINUOUS_THRESHOLD_BYTES = 8 * 1024 * 1024L // Streams >= 8 MB pipeline continuously
        private const val WINDOW_EXTEND_STEP = 32 * 1024 * 1024L // 32 MB limit expansion step
        private const val PREFETCH_THRESHOLD = 16 * 1024 * 1024L // 16 MB prefetch ahead threshold
        private const val MAX_CACHED_COORDINATORS = 64
        const val LENGTH_UNSET = -1L
        const val END_OF_INPUT = -1

        private val fileCoordinators = ConcurrentHashMap<Int, FileStreamCoordinator>()

        private fun coordinatorFor(fileId: Int): FileStreamCoordinator {
            if (fileCoordinators.size > MAX_CACHED_COORDINATORS) {
                val it = fileCoordinators.keys.iterator()
                var evicted = 0
                while (it.hasNext() && evicted < 16) {
                    val key = it.next()
                    if (key != fileId) {
                        it.remove()
                        evicted++
                    }
                }
            }
            return fileCoordinators.computeIfAbsent(fileId) { FileStreamCoordinator(fileId) }
        }

        fun prewarmHead(tdlibManager: TdlibManager, tdlibFileId: Int) {
            if (!tdlibManager.isReady() || tdlibManager.isExplicitFullDownload(tdlibFileId)) return
            val coord = coordinatorFor(tdlibFileId)
            tdlibManager.getCachedFile(tdlibFileId)?.let { cached ->
                coord.recordFile(cached, null)
                if (cached.local.isDownloadingCompleted ||
                    (cached.local.downloadOffset == 0L && cached.local.downloadedPrefixSize >= 256 * 1024L)
                ) {
                    return
                }
            }
            tdlibManager.optimizeNetworkForDownload()
            coord.requestWindow(
                tdlibManager = tdlibManager,
                streamPos = 0L,
                offset = 0L,
                limit = 0L,
            )
        }
    }

    /**
     * Coordinates TDLib's single-cursor `DownloadFile(offset, limit)` state across concurrent
     * HTTP Range streams for the same [tdlibFileId] (e.g., MKV header probe + EOF Cues seek),
     * and preserves merged contiguous byte ranges already flushed to disk.
     */
    private class FileStreamCoordinator(private val tdlibFileId: Int) {
        private val coordLock = Any()
        private val verifiedRanges = ArrayList<LongRange>()

        var activePath: String = ""
        var knownTotalSize: Long = 0L
        var isCompleted: Boolean = false
        var currentDownloadOffset: Long = 0L
        var currentDownloadedPrefixSize: Long = 0L
        var currentDownloadedSize: Long = 0L
        var isDownloadingActive: Boolean = false
        var lastProgressTimeMs: Long = 0L

        @Volatile
        var lastDownloadErrorCode: Int = 0
        @Volatile
        var lastDownloadErrorMessage: String? = null

        private var lastRequestedOffset: Long = -1L
        private var lastRequestedLimit: Long = -1L
        private var lastRequestTimeMs: Long = 0L
        private var boundedPriorityUntilMs: Long = 0L
        private var boundedPriorityStart: Long = 0L
        private var boundedPriorityEnd: Long = 0L

        fun recordDownloadError(code: Int, message: String, waitLock: Object?) {
            synchronized(coordLock) {
                lastDownloadErrorCode = code
                lastDownloadErrorMessage = message
            }
            if (waitLock != null) {
                synchronized(waitLock) {
                    waitLock.notifyAll()
                }
            }
        }

        fun clearDownloadError() {
            synchronized(coordLock) {
                lastDownloadErrorCode = 0
                lastDownloadErrorMessage = null
            }
        }

        fun releaseBoundedPriority(requestedOffset: Long) {
            synchronized(coordLock) {
                if (requestedOffset == boundedPriorityStart) {
                    boundedPriorityUntilMs = 0L
                }
            }
        }

        fun recordFile(file: TdApi.File, waitLock: Object?): String {
            val resolvedPath: String
            val diskComplete = file.local.isDownloadingCompleted &&
                file.local.path.isNotEmpty() &&
                File(file.local.path).let { it.exists() && it.length() > 0L }
            synchronized(coordLock) {
                val path = file.local.path
                if (path.isNotEmpty() && path != activePath) {
                    if (activePath.isNotEmpty()) {
                        verifiedRanges.clear()
                    }
                    activePath = path
                }
                resolvedPath = activePath
                currentDownloadOffset = file.local.downloadOffset
                currentDownloadedPrefixSize = file.local.downloadedPrefixSize
                currentDownloadedSize = file.local.downloadedSize
                isDownloadingActive = file.local.isDownloadingActive
                isCompleted = diskComplete
                if (file.size > 0L) {
                    knownTotalSize = file.size
                }
                if (file.local.path.isNotEmpty() && file.local.downloadedPrefixSize > 0L) {
                    val start = file.local.downloadOffset
                    val endExclusive = start + file.local.downloadedPrefixSize
                    addVerifiedRangeLocked(start, endExclusive)
                    lastProgressTimeMs = System.currentTimeMillis()
                    lastDownloadErrorCode = 0
                    lastDownloadErrorMessage = null
                    if (endExclusive >= boundedPriorityEnd && boundedPriorityUntilMs > 0L && start == boundedPriorityStart) {
                        boundedPriorityUntilMs = 0L
                    }
                }
            }
            if (waitLock != null) {
                synchronized(waitLock) {
                    waitLock.notifyAll()
                }
            }
            return resolvedPath
        }

        private fun addVerifiedRangeLocked(start: Long, endExclusive: Long) {
            if (endExclusive <= start) return
            var newStart = start
            var newEnd = endExclusive
            val iter = verifiedRanges.iterator()
            while (iter.hasNext()) {
                val r = iter.next()
                val existingEndExclusive = r.last + 1L
                if (newStart <= existingEndExclusive && r.first <= newEnd) {
                    newStart = minOf(newStart, r.first)
                    newEnd = maxOf(newEnd, existingEndExclusive)
                    iter.remove()
                }
            }
            verifiedRanges.add(newStart until newEnd)
            if (verifiedRanges.size > 48) {
                verifiedRanges.sortBy { it.first }
                while (verifiedRanges.size > 32) {
                    verifiedRanges.removeAt(0)
                }
            }
        }

        fun getAvailableBytesAt(pos: Long, file: File): Long {
            val diskLen = if (file.exists()) file.length() else 0L
            synchronized(coordLock) {
                if (isCompleted) {
                    val total = if (knownTotalSize > 0L) knownTotalSize else diskLen
                    return maxOf(0L, total - pos)
                }
                for (i in verifiedRanges.indices) {
                    val r = verifiedRanges[i]
                    val rangeEndExclusive = r.last + 1L
                    if (pos in r.first until rangeEndExclusive) {
                        val safeEnd = if (diskLen > 0L) minOf(rangeEndExclusive, diskLen) else rangeEndExclusive
                        if (pos < safeEnd) {
                            return safeEnd - pos
                        }
                    }
                }
                val offset = currentDownloadOffset
                val prefix = currentDownloadedPrefixSize
                val chunkEnd = offset + prefix
                if (prefix > 0L && pos in offset until chunkEnd) {
                    val safeEnd = if (diskLen > 0L) minOf(chunkEnd, diskLen) else chunkEnd
                    if (pos < safeEnd) {
                        return safeEnd - pos
                    }
                }
                return 0L
            }
        }

        fun requestWindow(
            tdlibManager: TdlibManager,
            streamPos: Long,
            offset: Long,
            limit: Long,
        ): Boolean {
            if (limit < 0L) return false
            val now = System.currentTimeMillis()
            val isContinuous = limit == 0L
            val requestedEnd = if (isContinuous) Long.MAX_VALUE else offset + limit
            synchronized(coordLock) {
                if (isCompleted) return true

                val prevEnd = when {
                    lastRequestedOffset < 0L || lastRequestedLimit < 0L -> -1L
                    lastRequestedLimit == 0L -> Long.MAX_VALUE
                    else -> lastRequestedOffset + lastRequestedLimit
                }

                // If TDLib is already actively downloading right at or just before streamPos in this window, avoid churn
                val activeStart = currentDownloadOffset
                val activeEnd = currentDownloadOffset + currentDownloadedPrefixSize
                if (isDownloadingActive && streamPos in activeStart..(activeEnd + 512 * 1024L)) {
                    if (offset == lastRequestedOffset && requestedEnd <= prevEnd) {
                        val elapsedReq = now - lastRequestTimeMs
                        val elapsedProg = now - lastProgressTimeMs
                        if (elapsedReq < STREAM_REISSUE_COOLDOWN_MS || elapsedProg < STREAM_REISSUE_COOLDOWN_MS) {
                            return true
                        }
                    } else if ((now - lastRequestTimeMs) < CURSOR_SWITCH_DEBOUNCE_MS) {
                        return false
                    }
                }

                // Let bounded metadata/seek probes (moov/Cues) finish before a continuous reader reclaims the single cursor
                if (isContinuous && now < boundedPriorityUntilMs &&
                    (offset < boundedPriorityStart || offset >= boundedPriorityEnd)
                ) {
                    return false
                }

                if (offset == lastRequestedOffset &&
                    limit == lastRequestedLimit &&
                    isDownloadingActive &&
                    (now - lastRequestTimeMs) < CURSOR_SWITCH_DEBOUNCE_MS
                ) {
                    return true
                }

                lastRequestedOffset = offset
                lastRequestedLimit = limit
                lastRequestTimeMs = now
                lastDownloadErrorCode = 0
                lastDownloadErrorMessage = null
                if (!isContinuous) {
                    boundedPriorityUntilMs = now + BOUNDED_PROBE_PRIORITY_MS
                    boundedPriorityStart = offset
                    boundedPriorityEnd = requestedEnd
                } else {
                    boundedPriorityUntilMs = 0L
                    boundedPriorityStart = 0L
                    boundedPriorityEnd = 0L
                }
            }
            tdlibManager.downloadFile(
                fileId = tdlibFileId,
                offset = offset,
                limit = limit,
                priority = 32,
            )
            return true
        }
    }

    private val closed = AtomicBoolean(false)
    private val leaseAcquired = AtomicBoolean(false)
    private val lock = Object()
    private val rafLock = Any()
    private val coordinator = coordinatorFor(tdlibFileId)

    private var randomAccessFile: RandomAccessFile? = null
    private var currentPosition = 0L
    private var bytesRemaining = LENGTH_UNSET

    @Volatile
    private var activeFilePath: String = localFilePath

    @Volatile
    private var targetFile: File = if (localFilePath.isNotEmpty()) File(localFilePath) else File("")

    @Volatile
    private var effectiveTotalSize: Long = when {
        totalFileSize > 0L -> totalFileSize
        else -> 0L
    }

    @Volatile
    private var currentStreamOffset = 0L

    @Volatile
    private var currentRequestedLimit = 0L

    private fun applyFileState(file: TdApi.File) {
        val resolvedPath = coordinator.recordFile(file, lock)
        if (resolvedPath.isNotEmpty() && (activeFilePath.isEmpty() || activeFilePath != resolvedPath || !targetFile.exists())) {
            activeFilePath = resolvedPath
            targetFile = File(resolvedPath)
            synchronized(rafLock) {
                runCatching { randomAccessFile?.close() }
                randomAccessFile = null
            }
        }
        if (file.size > 0L && (effectiveTotalSize <= 0L || effectiveTotalSize == 65536L)) {
            effectiveTotalSize = file.size
        }
    }

    private val fileListener: (TdApi.File) -> Unit = { file ->
        if (file.id == tdlibFileId && !closed.get()) {
            applyFileState(file)
            tdlibManager.updateStreamingProgress(
                downloadedBytes = file.local.downloadedSize,
                totalBytes = if (file.size > 0L) file.size else effectiveTotalSize,
            )
        }
    }

    private val fileErrorListener: (Int, String) -> Unit = { code, message ->
        if (!closed.get()) {
            coordinator.recordDownloadError(code, message, lock)
        }
    }

    private fun getAvailableBytesAt(pos: Long): Long = coordinator.getAvailableBytesAt(pos, targetFile)

    private fun computeWindowLimit(offset: Long, requestedLen: Long): Long {
        if (requestedLen == LENGTH_UNSET || requestedLen > CONTINUOUS_THRESHOLD_BYTES) {
            // limit = 0 lets TDLib pipeline MTProto chunks continuously until EOF without 32MB stalls
            return 0L
        }
        val bounded = maxOf(requestedLen, BOUNDED_PROBE_MIN_WINDOW)
        return if (effectiveTotalSize > 0L) {
            minOf(bounded, maxOf(1L, effectiveTotalSize - offset))
        } else {
            bounded
        }
    }

    private fun requestStreamWindow(offset: Long, limit: Long): Boolean {
        if (limit < 0L || coordinator.isCompleted || closed.get()) return false
        return coordinator.requestWindow(
            tdlibManager = tdlibManager,
            streamPos = currentPosition,
            offset = offset,
            limit = limit,
        )
    }

    /**
     * Opens the TDLib stream at [offset] for up to [length] bytes (or [LENGTH_UNSET] until EOF).
     * Pre-buffers initial header/seek bytes before returning remaining byte count or [LENGTH_UNSET].
     */
    @Throws(IOException::class)
    fun open(offset: Long = 0L, length: Long = LENGTH_UNSET): Long {
        if (closed.get()) {
            throw IOException("[TDLib MTProto] Stream already closed")
        }
        if (offset < 0L) {
            throw IOException("[TDLib MTProto] Invalid negative offset: $offset")
        }

        currentPosition = offset
        bytesRemaining = when {
            length >= 0L -> length
            effectiveTotalSize > 0L -> maxOf(0L, effectiveTotalSize - currentPosition)
            else -> LENGTH_UNSET
        }

        Log.d(TAG, "open() position=$currentPosition, length=$bytesRemaining, fileId=$tdlibFileId")

        try {
            if (leaseAcquired.compareAndSet(false, true)) {
                tdlibManager.acquireStreamingLease(tdlibFileId)
            }
            coordinator.clearDownloadError()
            tdlibManager.registerFileErrorListener(tdlibFileId, fileErrorListener)
            tdlibManager.registerFileListener(tdlibFileId, fileListener)

            // Seed immediately from cached TDLib file metadata so already-buffered chunks open in 0ms
            tdlibManager.getCachedFile(tdlibFileId)?.let { applyFileState(it) }
            if (activeFilePath.isEmpty()) {
                tdlibManager.getFile(tdlibFileId) { f ->
                    if (f != null && !closed.get()) {
                        applyFileState(f)
                    }
                }
            }

            if (activeFilePath.isNotEmpty() && !targetFile.exists()) {
                try {
                    targetFile.parentFile?.mkdirs()
                    targetFile.createNewFile()
                } catch (e: Exception) {
                    Log.e(TAG, "Error creating cache file: $activeFilePath", e)
                }
            }

            if (bytesRemaining == 0L) {
                return 0L
            }

            currentStreamOffset = currentPosition
            currentRequestedLimit = computeWindowLimit(currentPosition, length)

            val isFullDownload = tdlibManager.isExplicitFullDownload(tdlibFileId)
            val minProbeCheck = if (currentRequestedLimit > 0L) minOf(512L, currentRequestedLimit) else 512L
            var lastReissueTime = 0L
            if (getAvailableBytesAt(currentPosition) < minProbeCheck &&
                !(isFullDownload && currentPosition == 0L)
            ) {
                if (requestStreamWindow(currentStreamOffset, currentRequestedLimit)) {
                    lastReissueTime = System.currentTimeMillis()
                }
            }

            // Pre-buffer initial bytes so container probes start reliably
            val targetInitialBytes = if (currentPosition == 0L) {
                if (effectiveTotalSize > 0L) minOf(effectiveTotalSize, 131072L) else 131072L
            } else {
                if (bytesRemaining != LENGTH_UNSET) minOf(bytesRemaining, 32768L) else 32768L
            }
            val minRequired = if (currentPosition == 0L) minOf(targetInitialBytes, 64L) else 1L
            val prebufferDeadline = System.currentTimeMillis() + PREBUFFER_TIMEOUT_MS
            synchronized(lock) {
                while (!closed.get() &&
                    !coordinator.isCompleted &&
                    getAvailableBytesAt(currentPosition) < minRequired &&
                    System.currentTimeMillis() < prebufferDeadline
                ) {
                    val errMsg = coordinator.lastDownloadErrorMessage
                    val errCode = coordinator.lastDownloadErrorCode
                    if (!errMsg.isNullOrBlank()) {
                        throw TdlibDownloadException(errCode, errMsg)
                    }
                    val now = System.currentTimeMillis()
                    if (!(isFullDownload && currentPosition == 0L) && (now - lastReissueTime) >= 400L) {
                        if (requestStreamWindow(currentStreamOffset, currentRequestedLimit)) {
                            lastReissueTime = now
                        }
                    }
                    try {
                        lock.wait(50L)
                    } catch (_: InterruptedException) {
                        Thread.currentThread().interrupt()
                        break
                    }
                }
            }

            if (closed.get()) {
                throw IOException("[TDLib MTProto] Stream closed while prebuffering")
            }

            Log.d(
                TAG,
                "Pre-buffer ready at $currentPosition: available=${getAvailableBytesAt(currentPosition)} bytes (min: $minRequired)",
            )

            if (getAvailableBytesAt(currentPosition) < minRequired && !coordinator.isCompleted) {
                throw IOException(
                    "[TDLib MTProto] Prebuffering timed out at pos $currentPosition (${getAvailableBytesAt(currentPosition)} < $minRequired bytes)",
                )
            }

            if (length < 0L && effectiveTotalSize > 0L) {
                bytesRemaining = maxOf(0L, effectiveTotalSize - currentPosition)
            }

            synchronized(rafLock) {
                if (activeFilePath.isNotEmpty() && targetFile.exists()) {
                    randomAccessFile = RandomAccessFile(activeFilePath, "r")
                }
            }

            return bytesRemaining
        } catch (t: Throwable) {
            close()
            throw if (t is IOException) t else IOException(t)
        }
    }

    /**
     * Reads up to [length] bytes into [buffer] starting at [offset].
     * Returns the number of bytes read, or [END_OF_INPUT] (`-1`) on EOF.
     */
    @Throws(IOException::class)
    fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (offset < 0 || length < 0 || offset + length > buffer.size) {
            throw IndexOutOfBoundsException("offset=$offset, length=$length, size=${buffer.size}")
        }
        if (length == 0) return 0
        if (closed.get()) {
            throw IOException("[TDLib MTProto] Stream closed")
        }
        if (bytesRemaining == 0L) return END_OF_INPUT

        val safeLength = if (bytesRemaining != LENGTH_UNSET) {
            if (bytesRemaining <= 0L) return END_OF_INPUT
            minOf(length.toLong(), bytesRemaining).toInt()
        } else {
            length
        }

        if (safeLength <= 0) return END_OF_INPUT

        val deadline = System.currentTimeMillis() + READ_WAIT_TIMEOUT_MS
        val minNeeded = if (currentPosition == 0L) {
            minOf(8L, if (effectiveTotalSize > 0L) effectiveTotalSize else 8L)
        } else {
            1L
        }

        synchronized(lock) {
            while (!coordinator.isCompleted && getAvailableBytesAt(currentPosition) < minNeeded) {
                if (closed.get()) {
                    throw IOException("[TDLib MTProto] Stream closed")
                }
                val errMsg = coordinator.lastDownloadErrorMessage
                val errCode = coordinator.lastDownloadErrorCode
                if (!errMsg.isNullOrBlank()) {
                    throw TdlibDownloadException(errCode, errMsg)
                }
                val knownTotal = getKnownTotalSize()
                if (knownTotal > 0L && currentPosition >= knownTotal) {
                    return END_OF_INPUT
                }
                val timeLeft = deadline - System.currentTimeMillis()
                if (timeLeft <= 0L) {
                    val avail = getAvailableBytesAt(currentPosition)
                    if (avail > 0L) break
                    if (knownTotal > 0L && currentPosition >= knownTotal) {
                        return END_OF_INPUT
                    }
                    if (coordinator.isCompleted) {
                        return END_OF_INPUT
                    }
                    throw IOException(
                        "[TDLib MTProto] Read timeout at pos $currentPosition (downloadOffset=${coordinator.currentDownloadOffset}, prefix=${coordinator.currentDownloadedPrefixSize}, disk=${targetFile.length()} bytes, total: $knownTotal)",
                    )
                }

                // If pos is outside our stream window, or TDLib's cursor was moved by a sibling probe, reclaim cleanly
                val windowEnd = if (currentRequestedLimit == 0L) Long.MAX_VALUE else currentStreamOffset + currentRequestedLimit
                if (currentPosition < currentStreamOffset ||
                    currentPosition >= windowEnd ||
                    coordinator.currentDownloadOffset > currentPosition
                ) {
                    currentStreamOffset = currentPosition
                    currentRequestedLimit = computeWindowLimit(currentPosition, bytesRemaining)
                }

                requestStreamWindow(currentStreamOffset, currentRequestedLimit)

                try {
                    lock.wait(POLL_INTERVAL_MS)
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                    throw IOException("[TDLib MTProto] Read interrupted")
                }
            }
        }

        if (closed.get()) {
            throw IOException("[TDLib MTProto] Stream closed")
        }

        val knownTotal = getKnownTotalSize()
        val available = getAvailableBytesAt(currentPosition)
        if (available <= 0L) {
            if (knownTotal > 0L && currentPosition >= knownTotal) {
                return END_OF_INPUT
            }
            if (coordinator.isCompleted) {
                return END_OF_INPUT
            }
            throw IOException(
                "[TDLib MTProto] Buffer stall: read pos $currentPosition (avail=$available, total=$knownTotal)",
            )
        }

        // Seamless progressive window expansion for bounded streams; limit=0 already streams continuously
        if (currentRequestedLimit > 0L && !coordinator.isCompleted) {
            val remainingInWindow = (currentStreamOffset + currentRequestedLimit) - currentPosition
            val streamEndLimit = if (bytesRemaining >= 0L) currentPosition + bytesRemaining else Long.MAX_VALUE
            val fileEndLimit = if (effectiveTotalSize > 0L) effectiveTotalSize else Long.MAX_VALUE
            val maxAllowedEnd = minOf(streamEndLimit, fileEndLimit)
            val maxAllowedWindow = maxOf(0L, maxAllowedEnd - currentStreamOffset)
            if (remainingInWindow < PREFETCH_THRESHOLD && currentRequestedLimit < maxAllowedWindow) {
                currentRequestedLimit = minOf(currentRequestedLimit + WINDOW_EXTEND_STEP, maxAllowedWindow)
                requestStreamWindow(currentStreamOffset, currentRequestedLimit)
            }
        }

        val bytesToRead = minOf(safeLength.toLong(), available).toInt()
        if (bytesToRead <= 0) {
            if (knownTotal > 0L && currentPosition >= knownTotal) {
                return END_OF_INPUT
            }
            if (coordinator.isCompleted) {
                return END_OF_INPUT
            }
            return 0
        }

        val readCount = synchronized(rafLock) {
            if (closed.get()) {
                throw IOException("[TDLib MTProto] Stream closed")
            }
            if (randomAccessFile == null && activeFilePath.isNotEmpty() && targetFile.exists()) {
                randomAccessFile = RandomAccessFile(activeFilePath, "r")
            }
            val raf = randomAccessFile
                ?: throw IOException("[TDLib MTProto] Cache file not available on disk: $activeFilePath")
            raf.seek(currentPosition)
            raf.read(buffer, offset, bytesToRead)
        }

        if (readCount > 0) {
            currentPosition += readCount
            if (bytesRemaining != LENGTH_UNSET) {
                bytesRemaining = maxOf(0L, bytesRemaining - readCount)
            }
            return readCount
        } else if (readCount < 0) {
            if (knownTotal > 0L && currentPosition >= knownTotal) {
                return END_OF_INPUT
            }
            if (coordinator.isCompleted) {
                return END_OF_INPUT
            }
            throw IOException(
                "[TDLib MTProto] Unexpected EOF from disk at pos $currentPosition / $knownTotal (avail: $available)",
            )
        }

        if (knownTotal > 0L && currentPosition >= knownTotal) {
            return END_OF_INPUT
        }
        if (coordinator.isCompleted) {
            return END_OF_INPUT
        }
        throw IOException(
            "[TDLib MTProto] Incomplete read at pos $currentPosition / $knownTotal (avail: $available)",
        )
    }

    private fun getKnownTotalSize(): Long = if (effectiveTotalSize > 0L) effectiveTotalSize else totalFileSize

    fun getCurrentPosition(): Long = currentPosition

    fun getTotalFileSize(): Long = getKnownTotalSize()

    fun getBytesRemaining(): Long = bytesRemaining

    fun asInputStream(): InputStream = object : InputStream() {
        private val singleByte = ByteArray(1)

        override fun read(): Int {
            while (true) {
                val n = this@TdlibRandomAccessStream.read(singleByte, 0, 1)
                if (n < 0) return -1
                if (n > 0) return singleByte[0].toInt() and 0xFF
            }
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            return this@TdlibRandomAccessStream.read(b, off, len)
        }

        override fun close() {
            this@TdlibRandomAccessStream.close()
        }
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        Log.d(TAG, "close() fileId=$tdlibFileId")
        if (currentRequestedLimit > 0L) {
            coordinator.releaseBoundedPriority(currentStreamOffset)
        }
        tdlibManager.unregisterFileListener(tdlibFileId, fileListener)
        tdlibManager.unregisterFileErrorListener(tdlibFileId, fileErrorListener)
        if (leaseAcquired.compareAndSet(true, false)) {
            if (tdlibManager.isExplicitFullDownload(tdlibFileId)) {
                tdlibManager.releaseStreamingLease(tdlibFileId, 0L)
                tdlibManager.downloadFile(tdlibFileId, offset = 0, limit = 0, priority = 32)
            } else {
                tdlibManager.releaseStreamingLease(tdlibFileId, 2000L)
            }
        }
        synchronized(rafLock) {
            runCatching { randomAccessFile?.close() }
            randomAccessFile = null
        }
        synchronized(lock) {
            lock.notifyAll()
        }
    }
}
