package dev.roxy.kryptonplayer.core.data.tdlib

import android.util.Log
import org.drinkless.tdlib.TdApi
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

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

class TdlibStreamClosedException(
    message: String = "[TDLib MTProto] Stream closed while prebuffering",
) : IOException(message)

class TdlibRandomAccessStream(
    private val tdlibManager: TdlibManager,
    private val tdlibFileId: Int,
    private val totalFileSize: Long,
    private val localFilePath: String,
) : Closeable {

    companion object {
        private const val TAG = "TdlibRandomAccessStream"
        private const val READ_WAIT_TIMEOUT_MS = 75_000L
        private const val MAX_YIELD_WALL_CLOCK_MS = 180_000L
        private const val POLL_INTERVAL_MS = 15L
        private const val YIELD_POLL_INTERVAL_MS = 50L
        private const val PREBUFFER_TIMEOUT_MS = 60_000L
        private const val ZERO_BYTE_PREBUFFER_TIMEOUT_MS = 25_000L
        private const val ZERO_BYTE_INACTIVE_FAIL_MS = 6_000L
        private const val STREAM_REISSUE_COOLDOWN_MS = 15_000L
        private const val SAME_REQUEST_RETRY_COOLDOWN_MS = 2_500L
        private const val CURSOR_SWITCH_DEBOUNCE_MS = 350L
        private const val BOUNDED_MAX_WAIT_MS = 35_000L
        private const val PREFIX_QUERY_INTERVAL_MS = 750L
        private const val TDLIB_OFFSET_ALIGNMENT_BYTES = 4096L
        private const val BOUNDED_PROBE_MIN_WINDOW = 512 * 1024L // 512 KB minimum bounded probe
        private const val CONTINUOUS_THRESHOLD_BYTES = 8 * 1024 * 1024L // Streams >= 8 MB pipeline continuously
        private const val WINDOW_EXTEND_STEP = 32 * 1024 * 1024L // 32 MB limit expansion step
        private const val PREFETCH_THRESHOLD = 16 * 1024 * 1024L // 16 MB prefetch ahead threshold
        private const val MAX_CACHED_COORDINATORS = 64
        const val LENGTH_UNSET = -1L
        const val END_OF_INPUT = -1

        private val streamSeqGenerator = AtomicLong(0L)
        private val fileCoordinators = ConcurrentHashMap<String, FileStreamCoordinator>()

        private fun alignOffsetDown(offset: Long): Long {
            if (offset <= 0L) return 0L
            return (offset / TDLIB_OFFSET_ALIGNMENT_BYTES) * TDLIB_OFFSET_ALIGNMENT_BYTES
        }

        private fun coordinatorKey(sessionId: String, fileId: Int): String {
            return "${sessionId.ifBlank { "default" }}:$fileId"
        }

        private fun coordinatorFor(sessionId: String, fileId: Int): FileStreamCoordinator {
            val key = coordinatorKey(sessionId, fileId)
            if (fileCoordinators.size > MAX_CACHED_COORDINATORS) {
                val it = fileCoordinators.entries.iterator()
                var evicted = 0
                while (it.hasNext() && evicted < 16) {
                    val entry = it.next()
                    if (entry.key != key && !entry.value.hasActiveStreams()) {
                        it.remove()
                        evicted++
                    }
                }
            }
            return fileCoordinators.computeIfAbsent(key) { FileStreamCoordinator(fileId) }
        }

        fun clearSessionCoordinators(sessionId: String) {
            val prefix = "${sessionId.ifBlank { "default" }}:"
            val it = fileCoordinators.entries.iterator()
            while (it.hasNext()) {
                val entry = it.next()
                if (entry.key.startsWith(prefix)) {
                    entry.value.notifyAllStreams()
                    it.remove()
                }
            }
        }

        fun prewarmHead(tdlibManager: TdlibManager, tdlibFileId: Int) {
            if (!tdlibManager.isReady() || tdlibManager.isExplicitFullDownload(tdlibFileId)) return
            val coord = coordinatorFor(tdlibManager.getActiveSessionId(), tdlibFileId)
            if (coord.hasActiveStreams()) return
            tdlibManager.getCachedFile(tdlibFileId)?.let { cached ->
                coord.recordFile(cached)
                if (cached.local.isDownloadingCompleted ||
                    (cached.local.downloadOffset == 0L && cached.local.downloadedPrefixSize >= 256 * 1024L)
                ) {
                    return
                }
            }
            tdlibManager.optimizeNetworkForDownload()
            coord.requestWindow(
                tdlibManager = tdlibManager,
                streamSeq = 0L,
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
        private data class ActiveStreamState(
            val streamSeq: Long,
            var isBounded: Boolean,
            var isOpening: Boolean,
            val waitLock: Object,
            val openedAtMs: Long,
        )

        private val coordLock = Any()
        private val verifiedRanges = ArrayList<LongRange>()
        private val activeStreams = LinkedHashMap<Long, ActiveStreamState>()

        var activePath: String = ""
        @Volatile
        var knownTotalSize: Long = 0L
        @Volatile
        var isCompleted: Boolean = false
        @Volatile
        var currentDownloadOffset: Long = 0L
        @Volatile
        var currentDownloadedPrefixSize: Long = 0L
        @Volatile
        var currentDownloadedSize: Long = 0L
        @Volatile
        var isDownloadingActive: Boolean = false
        @Volatile
        var lastProgressTimeMs: Long = 0L

        @Volatile
        var lastDownloadErrorCode: Int = 0
        @Volatile
        var lastDownloadErrorMessage: String? = null
        @Volatile
        var canBeDownloaded: Boolean = true
        @Volatile
        var observedFileUpdate: Boolean = false
        @Volatile
        var lastInactiveZeroTimeMs: Long = 0L

        private var lastRequestedOffset: Long = -1L
        private var lastRequestedLimit: Long = -1L
        private var lastRequestTimeMs: Long = 0L

        private fun notifyWaitLocks(locks: List<Object>) {
            for (i in locks.indices) {
                val wl = locks[i]
                synchronized(wl) {
                    wl.notifyAll()
                }
            }
        }

        fun notifyAllStreams() {
            val locksToNotify = synchronized(coordLock) {
                activeStreams.values.map { it.waitLock }
            }
            notifyWaitLocks(locksToNotify)
        }

        fun hasActiveStreams(): Boolean = synchronized(coordLock) { activeStreams.isNotEmpty() }

        fun registerStream(streamSeq: Long, isBounded: Boolean, isOpening: Boolean, waitLock: Object) {
            val locksToNotify: List<Object>
            synchronized(coordLock) {
                activeStreams[streamSeq] = ActiveStreamState(
                    streamSeq = streamSeq,
                    isBounded = isBounded,
                    isOpening = isOpening,
                    waitLock = waitLock,
                    openedAtMs = System.currentTimeMillis(),
                )
                locksToNotify = activeStreams.values.map { it.waitLock }
            }
            notifyWaitLocks(locksToNotify)
        }

        fun updateStreamState(streamSeq: Long, isOpening: Boolean, isBounded: Boolean) {
            val locksToNotify: List<Object>
            synchronized(coordLock) {
                val state = activeStreams[streamSeq] ?: return
                val changed = state.isOpening != isOpening || state.isBounded != isBounded
                state.isOpening = isOpening
                state.isBounded = isBounded
                locksToNotify = if (changed) activeStreams.values.map { it.waitLock } else emptyList()
            }
            if (locksToNotify.isNotEmpty()) {
                notifyWaitLocks(locksToNotify)
            }
        }

        fun unregisterStream(streamSeq: Long) {
            val locksToNotify: List<Object>
            synchronized(coordLock) {
                val removed = activeStreams.remove(streamSeq) ?: return
                locksToNotify = activeStreams.values.map { it.waitLock } + removed.waitLock
            }
            notifyWaitLocks(locksToNotify)
        }

        private fun selectWinningStreamSeqLocked(now: Long): Long? {
            if (activeStreams.isEmpty()) return null
            var bestOpeningBounded: Long? = null
            var bestOpeningAny: Long? = null
            var bestBounded: Long? = null
            var bestContinuous: Long? = null

            for (state in activeStreams.values) {
                if (state.isOpening) {
                    if (state.isBounded && (bestOpeningBounded == null || state.streamSeq > bestOpeningBounded)) {
                        bestOpeningBounded = state.streamSeq
                    }
                    if (bestOpeningAny == null || state.streamSeq > bestOpeningAny) {
                        bestOpeningAny = state.streamSeq
                    }
                } else if (state.isBounded && (now - state.openedAtMs) < BOUNDED_MAX_WAIT_MS) {
                    if (bestBounded == null || state.streamSeq > bestBounded) {
                        bestBounded = state.streamSeq
                    }
                } else {
                    if (bestContinuous == null || state.streamSeq > bestContinuous) {
                        bestContinuous = state.streamSeq
                    }
                }
            }
            return bestOpeningBounded ?: bestOpeningAny ?: bestBounded ?: bestContinuous
        }

        fun canDriveCursor(streamSeq: Long): Boolean {
            val now = System.currentTimeMillis()
            synchronized(coordLock) {
                if (streamSeq == 0L) return activeStreams.isEmpty()
                return selectWinningStreamSeqLocked(now) == streamSeq
            }
        }

        fun recordDownloadError(code: Int, message: String, extraWaitLock: Object? = null) {
            val locksToNotify: List<Object>
            synchronized(coordLock) {
                lastDownloadErrorCode = code
                lastDownloadErrorMessage = message
                locksToNotify = buildList {
                    activeStreams.values.forEach { add(it.waitLock) }
                    if (extraWaitLock != null) add(extraWaitLock)
                }
            }
            notifyWaitLocks(locksToNotify)
        }

        fun clearDownloadError() {
            synchronized(coordLock) {
                lastDownloadErrorCode = 0
                lastDownloadErrorMessage = null
            }
        }

        fun recordPrefixRange(offset: Long, prefixSize: Long) {
            if (prefixSize <= 0L) return
            val locksToNotify: List<Object>
            synchronized(coordLock) {
                addVerifiedRangeLocked(offset, offset + prefixSize)
                lastProgressTimeMs = System.currentTimeMillis()
                lastDownloadErrorCode = 0
                lastDownloadErrorMessage = null
                locksToNotify = activeStreams.values.map { it.waitLock }
            }
            notifyWaitLocks(locksToNotify)
        }

        fun recordFile(file: TdApi.File, extraWaitLock: Object? = null): String {
            val resolvedPath: String
            val locksToNotify: List<Object>
            val path = file.local.path
            val localFileLen = if (path.isNotEmpty()) {
                File(path).let { if (it.exists()) it.length() else 0L }
            } else {
                0L
            }
            synchronized(coordLock) {
                if (file.size > 0L) {
                    knownTotalSize = file.size
                }
                val expectedTotal = if (file.size > 0L) file.size else knownTotalSize
                val diskComplete = file.local.isDownloadingCompleted &&
                    path.isNotEmpty() &&
                    localFileLen > 0L &&
                    (expectedTotal <= 0L || localFileLen >= expectedTotal)
                if (path.isNotEmpty() && path != activePath) {
                    if (activePath.isNotEmpty()) {
                        verifiedRanges.clear()
                    }
                    activePath = path
                } else if (path.isNotEmpty() && localFileLen == 0L && !file.local.isDownloadingActive && !diskComplete) {
                    verifiedRanges.clear()
                }
                resolvedPath = activePath
                val prevDownloadedSize = currentDownloadedSize
                currentDownloadOffset = file.local.downloadOffset
                currentDownloadedPrefixSize = file.local.downloadedPrefixSize
                currentDownloadedSize = file.local.downloadedSize
                isDownloadingActive = file.local.isDownloadingActive
                isCompleted = diskComplete
                observedFileUpdate = true
                canBeDownloaded = file.local.canBeDownloaded || diskComplete
                val now = System.currentTimeMillis()
                if (file.local.downloadedSize > prevDownloadedSize) {
                    lastProgressTimeMs = now
                }
                if (diskComplete || file.local.isDownloadingActive || file.local.downloadedSize > 0L || file.local.downloadedPrefixSize > 0L) {
                    lastInactiveZeroTimeMs = 0L
                } else if (lastRequestTimeMs > 0L && (now - lastRequestTimeMs) >= 1_000L && lastInactiveZeroTimeMs == 0L) {
                    lastInactiveZeroTimeMs = now
                }
                if (path.isNotEmpty() && file.local.downloadedPrefixSize > 0L) {
                    val start = file.local.downloadOffset
                    val endExclusive = start + file.local.downloadedPrefixSize
                    addVerifiedRangeLocked(start, endExclusive)
                    lastProgressTimeMs = System.currentTimeMillis()
                    lastDownloadErrorCode = 0
                    lastDownloadErrorMessage = null
                }
                locksToNotify = buildList {
                    activeStreams.values.forEach { add(it.waitLock) }
                    if (extraWaitLock != null) add(extraWaitLock)
                }
            }
            notifyWaitLocks(locksToNotify)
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
            if (diskLen <= pos) return 0L
            synchronized(coordLock) {
                if (isCompleted) {
                    val total = if (knownTotalSize > 0L) minOf(knownTotalSize, diskLen) else diskLen
                    return maxOf(0L, total - pos)
                }
                for (i in verifiedRanges.indices) {
                    val r = verifiedRanges[i]
                    val rangeEndExclusive = r.last + 1L
                    if (pos in r.first until rangeEndExclusive) {
                        val safeEnd = minOf(rangeEndExclusive, diskLen)
                        if (pos < safeEnd) {
                            return safeEnd - pos
                        }
                    }
                }
                val offset = currentDownloadOffset
                val prefix = currentDownloadedPrefixSize
                val chunkEnd = offset + prefix
                if (prefix > 0L && pos in offset until chunkEnd) {
                    val safeEnd = minOf(chunkEnd, diskLen)
                    if (pos < safeEnd) {
                        return safeEnd - pos
                    }
                }
                return 0L
            }
        }

        fun requestWindow(
            tdlibManager: TdlibManager,
            streamSeq: Long,
            streamPos: Long,
            offset: Long,
            limit: Long,
        ): Boolean {
            if (limit < 0L) return false
            val now = System.currentTimeMillis()
            val tdOffset = alignOffsetDown(offset)
            val tdLimit: Long
            synchronized(coordLock) {
                if (isCompleted) return true

                if (streamSeq == 0L) {
                    if (activeStreams.isNotEmpty()) return false
                } else {
                    val winnerSeq = selectWinningStreamSeqLocked(now)
                    if (winnerSeq != null && winnerSeq != streamSeq) {
                        return false
                    }
                }

                val reachesEof = limit > 0L && knownTotalSize > 0L && (offset + limit) >= knownTotalSize
                tdLimit = when {
                    limit == 0L || reachesEof -> 0L
                    else -> limit + (offset - tdOffset)
                }

                val isContinuous = tdLimit == 0L
                val requestedEnd = if (isContinuous) Long.MAX_VALUE else tdOffset + tdLimit
                val prevEnd = when {
                    lastRequestedOffset < 0L || lastRequestedLimit < 0L -> -1L
                    lastRequestedLimit == 0L -> Long.MAX_VALUE
                    else -> lastRequestedOffset + lastRequestedLimit
                }

                // If TDLib is already actively downloading right at or just before streamPos in this window, avoid churn
                val activeStart = currentDownloadOffset
                val activeEnd = currentDownloadOffset + currentDownloadedPrefixSize
                if (isDownloadingActive && streamPos in activeStart..(activeEnd + 512 * 1024L)) {
                    if (tdOffset == lastRequestedOffset && requestedEnd <= prevEnd) {
                        val elapsedReq = now - lastRequestTimeMs
                        val elapsedProg = now - lastProgressTimeMs
                        if (elapsedReq < STREAM_REISSUE_COOLDOWN_MS || elapsedProg < STREAM_REISSUE_COOLDOWN_MS) {
                            return true
                        }
                    } else if ((now - lastRequestTimeMs) < CURSOR_SWITCH_DEBOUNCE_MS) {
                        return false
                    }
                }

                // Never rapidly cancel/re-send identical request parameters while TDLib is initiating the MTProto transfer
                if (tdOffset == lastRequestedOffset &&
                    tdLimit == lastRequestedLimit &&
                    (now - lastRequestTimeMs) < SAME_REQUEST_RETRY_COOLDOWN_MS
                ) {
                    return true
                }

                lastRequestedOffset = tdOffset
                lastRequestedLimit = tdLimit
                lastRequestTimeMs = now
                lastDownloadErrorCode = 0
                lastDownloadErrorMessage = null
            }
            tdlibManager.downloadFile(
                fileId = tdlibFileId,
                offset = tdOffset,
                limit = tdLimit,
                priority = 32,
            )
            return true
        }
    }

    private val streamSeq = streamSeqGenerator.incrementAndGet()

    private val closed = AtomicBoolean(false)
    private val leaseAcquired = AtomicBoolean(false)
    private val lock = Object()
    private val rafLock = Any()
    private val coordinator = coordinatorFor(tdlibManager.getActiveSessionId(), tdlibFileId)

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

    @Volatile
    private var lastPrefixQueryMs = 0L

    private fun isBoundedRange(length: Long): Boolean = length > 0L && length <= CONTINUOUS_THRESHOLD_BYTES

    private fun queryPrefixIfStale(now: Long, pos: Long) {
        if (now - lastPrefixQueryMs < PREFIX_QUERY_INTERVAL_MS) return
        lastPrefixQueryMs = now
        tdlibManager.getFileDownloadedPrefixSize(tdlibFileId, pos) { prefixSize ->
            if (!closed.get() && prefixSize > 0L) {
                coordinator.recordPrefixRange(pos, prefixSize)
            }
        }
    }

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
            streamSeq = streamSeq,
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
            throw TdlibStreamClosedException("[TDLib MTProto] Stream already closed")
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

        val initialBounded = isBoundedRange(bytesRemaining)
        Log.d(TAG, "open() seq=$streamSeq, position=$currentPosition, length=$bytesRemaining, bounded=$initialBounded, fileId=$tdlibFileId")

        try {
            if (leaseAcquired.compareAndSet(false, true)) {
                tdlibManager.acquireStreamingLease(tdlibFileId)
            }
            coordinator.clearDownloadError()
            coordinator.registerStream(
                streamSeq = streamSeq,
                isBounded = initialBounded,
                isOpening = true,
                waitLock = lock,
            )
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
                coordinator.unregisterStream(streamSeq)
                return 0L
            }

            currentStreamOffset = currentPosition
            currentRequestedLimit = computeWindowLimit(currentPosition, length)

            val isFullDownload = tdlibManager.isExplicitFullDownload(tdlibFileId)
            val minProbeCheck = if (currentRequestedLimit > 0L) minOf(512L, currentRequestedLimit) else 512L
            var lastReissueTime = 0L
            if (getAvailableBytesAt(currentPosition) < minProbeCheck) {
                queryPrefixIfStale(System.currentTimeMillis(), currentPosition)
                if (!(isFullDownload && currentPosition == 0L) && coordinator.canDriveCursor(streamSeq)) {
                    if (requestStreamWindow(currentStreamOffset, currentRequestedLimit)) {
                        lastReissueTime = System.currentTimeMillis()
                    }
                }
            }

            // Pre-buffer initial bytes so container probes start reliably
            val targetInitialBytes = if (currentPosition == 0L) {
                if (effectiveTotalSize > 0L) minOf(effectiveTotalSize, 131072L) else 131072L
            } else {
                if (bytesRemaining != LENGTH_UNSET) minOf(bytesRemaining, 32768L) else 32768L
            }
            val maxInitialRequired = if (bytesRemaining != LENGTH_UNSET && bytesRemaining > 0L) {
                minOf(4096L, bytesRemaining)
            } else {
                4096L
            }
            val minRequired = if (currentPosition == 0L) minOf(targetInitialBytes, maxInitialRequired) else 1L
            val openStartTimeMs = System.currentTimeMillis()
            val prebufferDeadline = openStartTimeMs + PREBUFFER_TIMEOUT_MS
            var wasOwner = false
            synchronized(lock) {
                while (!closed.get() &&
                    !coordinator.isCompleted &&
                    getAvailableBytesAt(currentPosition) < minRequired &&
                    System.currentTimeMillis() < prebufferDeadline
                ) {
                    if (!tdlibManager.isReady()) {
                        throw TdlibDownloadException(503, "TDLib session is not ready or switched while prebuffering")
                    }
                    val errMsg = coordinator.lastDownloadErrorMessage
                    val errCode = coordinator.lastDownloadErrorCode
                    if (!errMsg.isNullOrBlank()) {
                        throw TdlibDownloadException(errCode, errMsg)
                    }
                    if (coordinator.observedFileUpdate &&
                        !coordinator.canBeDownloaded &&
                        !coordinator.isCompleted &&
                        getAvailableBytesAt(currentPosition) == 0L
                    ) {
                        throw TdlibDownloadException(400, "TDLib file cannot be downloaded in active session")
                    }
                    val now = System.currentTimeMillis()
                    val zeroProgressSoFar = coordinator.currentDownloadedSize == 0L &&
                        coordinator.currentDownloadedPrefixSize == 0L &&
                        getAvailableBytesAt(currentPosition) == 0L
                    if (zeroProgressSoFar) {
                        val inactiveSince = coordinator.lastInactiveZeroTimeMs
                        if (inactiveSince > 0L &&
                            (now - openStartTimeMs) >= 7_000L &&
                            (now - inactiveSince) >= ZERO_BYTE_INACTIVE_FAIL_MS
                        ) {
                            throw TdlibDownloadException(504, "TDLib MTProto download stopped with 0 bytes (cross-bot file_id or expired file reference)")
                        }
                        if ((now - openStartTimeMs) >= ZERO_BYTE_PREBUFFER_TIMEOUT_MS) {
                            throw TdlibDownloadException(504, "TDLib MTProto received 0 bytes after ${ZERO_BYTE_PREBUFFER_TIMEOUT_MS / 1000}s")
                        }
                    }
                    queryPrefixIfStale(now, currentPosition)
                    val isOwner = coordinator.canDriveCursor(streamSeq)
                    if (isOwner) {
                        if (!(isFullDownload && currentPosition == 0L) &&
                            (!wasOwner || (now - lastReissueTime) >= SAME_REQUEST_RETRY_COOLDOWN_MS)
                        ) {
                            if (requestStreamWindow(currentStreamOffset, currentRequestedLimit)) {
                                lastReissueTime = now
                            }
                        }
                        wasOwner = true
                    } else {
                        wasOwner = false
                    }
                    try {
                        lock.wait(YIELD_POLL_INTERVAL_MS)
                    } catch (_: InterruptedException) {
                        Thread.currentThread().interrupt()
                        break
                    }
                }
            }

            if (closed.get()) {
                throw TdlibStreamClosedException("[TDLib MTProto] Stream closed while prebuffering")
            }

            Log.d(
                TAG,
                "Pre-buffer ready seq=$streamSeq at $currentPosition: available=${getAvailableBytesAt(currentPosition)} bytes (min: $minRequired)",
            )

            if (getAvailableBytesAt(currentPosition) < minRequired) {
                val diskLen = if (targetFile.exists()) targetFile.length() else 0L
                val knownTotal = getKnownTotalSize()
                if (coordinator.isCompleted && knownTotal > 0L && diskLen < knownTotal) {
                    throw IOException(
                        "[TDLib MTProto] Completed file truncated on disk at pos $currentPosition (disk=$diskLen < total=$knownTotal)",
                    )
                }
                if (!coordinator.isCompleted) {
                    throw IOException(
                        "[TDLib MTProto] Prebuffering timed out at pos $currentPosition (${getAvailableBytesAt(currentPosition)} < $minRequired bytes)",
                    )
                }
            }

            if (length < 0L && effectiveTotalSize > 0L) {
                bytesRemaining = maxOf(0L, effectiveTotalSize - currentPosition)
            }

            coordinator.updateStreamState(
                streamSeq = streamSeq,
                isOpening = false,
                isBounded = isBoundedRange(bytesRemaining),
            )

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
        if (bytesRemaining == 0L) {
            coordinator.unregisterStream(streamSeq)
            return END_OF_INPUT
        }

        val safeLength = if (bytesRemaining != LENGTH_UNSET) {
            if (bytesRemaining <= 0L) {
                coordinator.unregisterStream(streamSeq)
                return END_OF_INPUT
            }
            minOf(length.toLong(), bytesRemaining).toInt()
        } else {
            length
        }

        if (safeLength <= 0) {
            coordinator.unregisterStream(streamSeq)
            return END_OF_INPUT
        }

        var lastObservedProgressMs = coordinator.lastProgressTimeMs
        var stallDeadline = System.currentTimeMillis() + READ_WAIT_TIMEOUT_MS
        val wallClockDeadline = System.currentTimeMillis() + MAX_YIELD_WALL_CLOCK_MS
        var wasYielding = false
        val minNeeded = if (currentPosition == 0L) {
            minOf(8L, if (effectiveTotalSize > 0L) effectiveTotalSize else 8L)
        } else {
            1L
        }

        var hitKnownEof = false
        var hitCompletedEofCheck = false
        var eofKnownTotal = 0L
        synchronized(lock) {
            while (!coordinator.isCompleted && getAvailableBytesAt(currentPosition) < minNeeded) {
                if (closed.get()) {
                    throw IOException("[TDLib MTProto] Stream closed")
                }
                if (!tdlibManager.isReady()) {
                    throw TdlibDownloadException(503, "TDLib session is not ready or switched while reading")
                }
                val errMsg = coordinator.lastDownloadErrorMessage
                val errCode = coordinator.lastDownloadErrorCode
                if (!errMsg.isNullOrBlank()) {
                    throw TdlibDownloadException(errCode, errMsg)
                }
                if (coordinator.observedFileUpdate &&
                    !coordinator.canBeDownloaded &&
                    !coordinator.isCompleted &&
                    getAvailableBytesAt(currentPosition) == 0L
                ) {
                    throw TdlibDownloadException(400, "TDLib file cannot be downloaded in active session")
                }
                val knownTotal = getKnownTotalSize()
                if (knownTotal > 0L && currentPosition >= knownTotal) {
                    hitKnownEof = true
                    break
                }
                val now = System.currentTimeMillis()
                val latestProgressMs = coordinator.lastProgressTimeMs
                if (latestProgressMs > lastObservedProgressMs) {
                    lastObservedProgressMs = latestProgressMs
                    stallDeadline = now + READ_WAIT_TIMEOUT_MS
                }
                val canDrive = coordinator.canDriveCursor(streamSeq)
                if (canDrive && wasYielding) {
                    stallDeadline = now + READ_WAIT_TIMEOUT_MS
                    wasYielding = false
                } else if (!canDrive) {
                    wasYielding = true
                }

                val activeDeadline = if (canDrive) minOf(stallDeadline, wallClockDeadline) else wallClockDeadline
                if (now >= activeDeadline) {
                    val avail = getAvailableBytesAt(currentPosition)
                    if (avail > 0L) break
                    if (knownTotal > 0L && currentPosition >= knownTotal) {
                        hitKnownEof = true
                        break
                    }
                    if (coordinator.isCompleted) {
                        hitCompletedEofCheck = true
                        eofKnownTotal = knownTotal
                        break
                    }
                    throw IOException(
                        "[TDLib MTProto] Read timeout at pos $currentPosition (downloadOffset=${coordinator.currentDownloadOffset}, prefix=${coordinator.currentDownloadedPrefixSize}, disk=${targetFile.length()} bytes, total: $knownTotal)",
                    )
                }

                queryPrefixIfStale(now, currentPosition)

                if (canDrive) {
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
                }

                try {
                    lock.wait(if (canDrive) POLL_INTERVAL_MS else YIELD_POLL_INTERVAL_MS)
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                    throw IOException("[TDLib MTProto] Read interrupted")
                }
            }
        }

        if (hitKnownEof) {
            coordinator.unregisterStream(streamSeq)
            return END_OF_INPUT
        }
        if (hitCompletedEofCheck) {
            return handleCompletedOrTruncatedEof(eofKnownTotal)
        }
        if (closed.get()) {
            throw IOException("[TDLib MTProto] Stream closed")
        }

        val knownTotal = getKnownTotalSize()
        val available = getAvailableBytesAt(currentPosition)
        if (available <= 0L) {
            if (knownTotal > 0L && currentPosition >= knownTotal) {
                coordinator.unregisterStream(streamSeq)
                return END_OF_INPUT
            }
            if (coordinator.isCompleted) {
                coordinator.unregisterStream(streamSeq)
                return END_OF_INPUT
            }
            throw IOException(
                "[TDLib MTProto] Buffer stall: read pos $currentPosition (avail=$available, total=$knownTotal)",
            )
        }

        // Seamless progressive window expansion for bounded streams; limit=0 already streams continuously
        if (currentRequestedLimit > 0L && !coordinator.isCompleted && coordinator.canDriveCursor(streamSeq)) {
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
                coordinator.unregisterStream(streamSeq)
                return END_OF_INPUT
            }
            if (coordinator.isCompleted) {
                coordinator.unregisterStream(streamSeq)
                return END_OF_INPUT
            }
            return 0
        }

        var attempt = 0
        var readCount = -1
        while (attempt < 4) {
            readCount = synchronized(rafLock) {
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
            if (readCount > 0 || closed.get()) break
            attempt += 1
            if (attempt < 4) {
                try {
                    Thread.sleep(20L)
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                    throw IOException("[TDLib MTProto] Read interrupted")
                }
            }
        }

        if (closed.get()) {
            throw IOException("[TDLib MTProto] Stream closed")
        }

        if (readCount > 0) {
            currentPosition += readCount
            if (bytesRemaining != LENGTH_UNSET) {
                bytesRemaining = maxOf(0L, bytesRemaining - readCount)
                if (bytesRemaining == 0L) {
                    coordinator.unregisterStream(streamSeq)
                }
            } else if (knownTotal > 0L && currentPosition >= knownTotal) {
                coordinator.unregisterStream(streamSeq)
            }
            return readCount
        } else if (readCount < 0) {
            if (knownTotal > 0L && currentPosition >= knownTotal) {
                coordinator.unregisterStream(streamSeq)
                return END_OF_INPUT
            }
            if (coordinator.isCompleted) {
                return handleCompletedOrTruncatedEof(knownTotal)
            }
            throw IOException(
                "[TDLib MTProto] Unexpected EOF from disk at pos $currentPosition / $knownTotal (avail: $available)",
            )
        }

        if (knownTotal > 0L && currentPosition >= knownTotal) {
            coordinator.unregisterStream(streamSeq)
            return END_OF_INPUT
        }
        if (coordinator.isCompleted) {
            return handleCompletedOrTruncatedEof(knownTotal)
        }
        throw IOException(
            "[TDLib MTProto] Incomplete read at pos $currentPosition / $knownTotal (avail: $available)",
        )
    }

    private fun handleCompletedOrTruncatedEof(knownTotal: Long): Int {
        val diskLen = if (targetFile.exists()) targetFile.length() else 0L
        if (knownTotal > 0L && currentPosition < knownTotal && diskLen < knownTotal) {
            throw IOException(
                "[TDLib MTProto] Completed file truncated on disk at pos $currentPosition (disk=$diskLen < total=$knownTotal)",
            )
        }
        coordinator.unregisterStream(streamSeq)
        return END_OF_INPUT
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
            if (len == 0) return 0
            while (true) {
                val n = this@TdlibRandomAccessStream.read(b, off, len)
                if (n != 0) return n
            }
        }

        override fun close() {
            this@TdlibRandomAccessStream.close()
        }
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        Log.d(TAG, "close() seq=$streamSeq, fileId=$tdlibFileId")
        coordinator.unregisterStream(streamSeq)
        tdlibManager.unregisterFileListener(tdlibFileId, fileListener)
        tdlibManager.unregisterFileErrorListener(tdlibFileId, fileErrorListener)
        if (leaseAcquired.compareAndSet(true, false)) {
            if (tdlibManager.isExplicitFullDownload(tdlibFileId)) {
                tdlibManager.releaseStreamingLease(tdlibFileId, 0L)
                tdlibManager.downloadFile(tdlibFileId, offset = 0, limit = 0, priority = 32)
            } else {
                tdlibManager.releaseStreamingLease(tdlibFileId, 8000L)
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
