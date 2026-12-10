package dev.roxy.kryptonplayer.core.torrent

import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.libtorrent4j.Priority
import org.libtorrent4j.TorrentHandle

internal interface TorrentStreamCoordinator {
    fun registerPieceWaiter(infoHash: String, pieceIndex: Int): CompletableDeferred<Unit>
    fun unregisterPieceWaiter(infoHash: String, pieceIndex: Int, waiter: CompletableDeferred<Unit>)
    fun onStreamClosed(infoHash: String, fileIndex: Int)
}

/**
 * Seek-aware [TorrentByteStream] using a 3-zone piece prioritization strategy:
 *  1. Head fast-start (~4 MiB) for container headers and initial frames
 *  2. Tail (~3 MiB) for MP4 `moov` atoms and MKV `Cues` seek tables
 *  3. Sequential sliding cursor ahead of the active read offset
 *
 * Waits on `PieceFinishedAlert`-driven [CompletableDeferred] signals without CPU busy polling.
 */
internal class TorrentRandomAccessStream(
    private val infoHash: String,
    private val fileIndex: Int,
    private val handle: TorrentHandle,
    private val targetFile: File,
    override val totalSize: Long,
    override val fileName: String,
    override val mimeType: String,
    private val fileGlobalOffset: Long,
    private val pieceLength: Long,
    private val numPieces: Int,
    startOffset: Long,
    rangeLength: Long,
    private val coordinator: TorrentStreamCoordinator,
) : TorrentByteStream {

    companion object {
        private const val HEAD_FAST_START_BYTES = 4L * 1024L * 1024L
        private const val TAIL_INDEX_BYTES = 3L * 1024L * 1024L
        private const val LOOKAHEAD_WINDOW_BYTES = 8L * 1024L * 1024L
        private const val PIECE_WAIT_TIMEOUT_MS = 60_000L
        private const val DISK_FLUSH_MAX_ATTEMPTS = 100
        private const val DISK_FLUSH_STEP_MS = 15L
    }

    private val firstFilePiece: Int =
        (fileGlobalOffset / pieceLength).toInt().coerceIn(0, (numPieces - 1).coerceAtLeast(0))
    private val lastFilePiece: Int =
        (((fileGlobalOffset + (totalSize - 1L).coerceAtLeast(0L)) / pieceLength).toInt())
            .coerceIn(firstFilePiece, (numPieces - 1).coerceAtLeast(firstFilePiece))

    private val rangeEndOffset: Long = (startOffset + rangeLength).coerceIn(startOffset, totalSize)
    private var currentFileOffset: Long = startOffset.coerceIn(0L, totalSize)
    private var lastCursorPiece: Int = -1

    private val closed = AtomicBoolean(false)
    private val ioLock = Any()
    private var randomAccessFile: RandomAccessFile? = null
    private val activeWaiters = CopyOnWriteArrayList<Pair<Int, CompletableDeferred<Unit>>>()

    init {
        prioritizeThreeZones(currentFileOffset)
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (offset < 0 || length < 0 || offset + length > buffer.size) {
            throw IndexOutOfBoundsException("Invalid buffer bounds: offset=$offset length=$length size=${buffer.size}")
        }
        if (length == 0) return 0
        if (closed.get()) throw IOException("TorrentByteStream is closed")
        if (currentFileOffset >= rangeEndOffset) return -1

        var totalBytesRead = 0
        while (totalBytesRead < length && currentFileOffset < rangeEndOffset) {
            if (closed.get()) throw IOException("TorrentByteStream is closed")

            val pieceIndex = pieceForFileOffset(currentFileOffset)
            if (pieceIndex != lastCursorPiece) {
                advanceSlidingCursor(currentFileOffset)
            }

            if (!hasPieceSafe(pieceIndex)) {
                if (totalBytesRead > 0) {
                    // Return buffered bytes immediately; caller will invoke read() again if needed.
                    break
                }
                awaitPiece(pieceIndex)
            }

            val pieceGlobalEnd = (pieceIndex.toLong() + 1L) * pieceLength
            val pieceEndInFile = (pieceGlobalEnd - fileGlobalOffset)
                .coerceIn(currentFileOffset + 1L, rangeEndOffset)
            val bytesToRead = minOf(
                (length - totalBytesRead).toLong(),
                rangeEndOffset - currentFileOffset,
                pieceEndInFile - currentFileOffset,
            ).toInt()
            if (bytesToRead <= 0) break

            val readCount = readFromDiskSafely(
                buffer = buffer,
                bufferOffset = offset + totalBytesRead,
                fileOffset = currentFileOffset,
                bytesToRead = bytesToRead,
            )
            if (readCount < 0) {
                if (totalBytesRead == 0) return -1
                break
            }
            currentFileOffset += readCount
            totalBytesRead += readCount
        }

        return if (totalBytesRead == 0 && currentFileOffset >= rangeEndOffset) -1 else totalBytesRead
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return

        for ((piece, waiter) in activeWaiters) {
            coordinator.unregisterPieceWaiter(infoHash, piece, waiter)
            waiter.cancel()
        }
        activeWaiters.clear()

        synchronized(ioLock) {
            runCatching { randomAccessFile?.close() }
            randomAccessFile = null
        }

        coordinator.onStreamClosed(infoHash, fileIndex)
    }

    private fun prioritizeThreeZones(initialOffset: Long) {
        if (!handle.isValid) return

        val headPieces = ((HEAD_FAST_START_BYTES + pieceLength - 1L) / pieceLength)
            .toInt()
            .coerceAtLeast(1)
        val headEndPiece = (firstFilePiece + headPieces - 1).coerceAtMost(lastFilePiece)
        for (piece in firstFilePiece..headEndPiece) {
            prioritizePieceIfMissing(piece, deadlineMs = 50 + (piece - firstFilePiece) * 40)
        }

        val tailPieces = ((TAIL_INDEX_BYTES + pieceLength - 1L) / pieceLength)
            .toInt()
            .coerceAtLeast(1)
        val tailStartPiece = (lastFilePiece - tailPieces + 1).coerceAtLeast(firstFilePiece)
        for (piece in tailStartPiece..lastFilePiece) {
            prioritizePieceIfMissing(piece, deadlineMs = 200 + (piece - tailStartPiece) * 40)
        }

        advanceSlidingCursor(initialOffset)
    }

    private fun advanceSlidingCursor(fileOffset: Long) {
        if (!handle.isValid) return
        val cursorPiece = pieceForFileOffset(fileOffset)
        lastCursorPiece = cursorPiece

        val lookaheadPieces = ((LOOKAHEAD_WINDOW_BYTES + pieceLength - 1L) / pieceLength)
            .toInt()
            .coerceIn(4, 32)
        val windowEnd = (cursorPiece + lookaheadPieces - 1).coerceAtMost(lastFilePiece)
        for (piece in cursorPiece..windowEnd) {
            val relativeStep = piece - cursorPiece
            prioritizePieceIfMissing(piece, deadlineMs = relativeStep * 80)
        }
    }

    private fun prioritizePieceIfMissing(pieceIndex: Int, deadlineMs: Int) {
        if (pieceIndex < firstFilePiece || pieceIndex > lastFilePiece) return
        if (!handle.isValid || handle.havePiece(pieceIndex)) return
        runCatching {
            handle.piecePriority(pieceIndex, Priority.TOP_PRIORITY)
            handle.setPieceDeadline(pieceIndex, deadlineMs.coerceAtLeast(0))
        }
    }

    private fun pieceForFileOffset(fileOffset: Long): Int {
        val globalByte = fileGlobalOffset + fileOffset.coerceIn(0L, (totalSize - 1L).coerceAtLeast(0L))
        return (globalByte / pieceLength).toInt().coerceIn(firstFilePiece, lastFilePiece)
    }

    private fun hasPieceSafe(pieceIndex: Int): Boolean {
        return handle.isValid && runCatching { handle.havePiece(pieceIndex) }.getOrDefault(false)
    }

    private fun awaitPiece(pieceIndex: Int) {
        if (hasPieceSafe(pieceIndex)) return
        if (closed.get()) throw IOException("TorrentByteStream closed while waiting for piece $pieceIndex")
        if (!handle.isValid) throw IOException("TorrentHandle became invalid for $infoHash")

        prioritizePieceIfMissing(pieceIndex, deadlineMs = 0)
        val waiter = coordinator.registerPieceWaiter(infoHash, pieceIndex)
        val registration = pieceIndex to waiter
        activeWaiters.add(registration)
        try {
            // Re-check immediately after registering to prevent lost-wakeup races.
            if (hasPieceSafe(pieceIndex)) return
            if (closed.get()) throw IOException("TorrentByteStream closed")

            runBlocking {
                withTimeoutOrNull(PIECE_WAIT_TIMEOUT_MS) {
                    waiter.await()
                }
            }

            if (closed.get()) throw IOException("TorrentByteStream closed")
            if (!hasPieceSafe(pieceIndex)) {
                throw IOException("Timed out waiting for piece $pieceIndex of $infoHash")
            }
        } finally {
            activeWaiters.remove(registration)
            coordinator.unregisterPieceWaiter(infoHash, pieceIndex, waiter)
        }
    }

    private fun readFromDiskSafely(
        buffer: ByteArray,
        bufferOffset: Int,
        fileOffset: Long,
        bytesToRead: Int,
    ): Int {
        val requiredEnd = fileOffset + bytesToRead
        if (!targetFile.exists() || targetFile.length() < requiredEnd) {
            if (handle.isValid) {
                runCatching { handle.flushCache() }
            }
            runBlocking {
                repeat(DISK_FLUSH_MAX_ATTEMPTS) {
                    if (closed.get()) return@runBlocking
                    if (targetFile.exists() && targetFile.length() >= requiredEnd) return@runBlocking
                    delay(DISK_FLUSH_STEP_MS)
                }
            }
        }

        if (closed.get()) throw IOException("TorrentByteStream closed")
        if (!targetFile.exists()) {
            throw IOException("Torrent backing file missing on disk: ${targetFile.absolutePath}")
        }

        synchronized(ioLock) {
            if (closed.get()) throw IOException("TorrentByteStream closed")
            val raf = randomAccessFile ?: RandomAccessFile(targetFile, "r").also {
                randomAccessFile = it
            }
            raf.seek(fileOffset)
            return raf.read(buffer, bufferOffset, bytesToRead)
        }
    }
}
