package dev.roxy.kryptonplayer.feature.player.thumbnail

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.roxy.kryptonplayer.core.common.CrashBreadcrumbs
import dev.roxy.kryptonplayer.core.common.CrashReporter
import dev.roxy.kryptonplayer.core.common.playback.FrameThumbnailExtractor
import dev.roxy.kryptonplayer.core.data.tdlib.TelegramStreamingProxy
import `is`.xyz.mpv.FastThumbnails
import `is`.xyz.mpv.MPVLib
import `is`.xyz.mpv.Utils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.max

@Singleton
class MpvFrameExtractor @Inject constructor(
    @ApplicationContext private val context: Context,
    private val telegramStreamingProxy: TelegramStreamingProxy,
) : FrameThumbnailExtractor {
    private val mutex = Mutex()

    @Volatile
    private var fastThumbnailsInitialized = false

    @Volatile
    private var lastReportedErrorKey = ""

    private fun recordThumbnailError(stage: String, err: Throwable) {
        val msg = err.message ?: err.javaClass.simpleName
        CrashBreadcrumbs.recordError("Thumbnail", "$stage failed: $msg")
        val key = "$stage:${err.javaClass.simpleName}:${msg.take(80)}"
        if (key != lastReportedErrorKey) {
            lastReportedErrorKey = key
            CrashReporter.recordException(err, "Seekbar thumbnail $stage failed")
        }
    }

    override suspend fun extractFrame(
        uri: Uri,
        positionMs: Long,
        width: Int,
        height: Int,
        allowMmrFallback: Boolean,
    ): Bitmap? = withContext(Dispatchers.IO) {
        val maxDim = max(width, height).coerceIn(64, 1280)
        val posSec = (positionMs.coerceAtLeast(0L) / 1000.0)
        if (!posSec.isFinite()) return@withContext null
        val shouldProxy = telegramStreamingProxy.shouldProxy(uri)
        val proxyUrl = if (shouldProxy) {
            telegramStreamingProxy.registerUri(uri, isolated = true)
        } else {
            null
        }
        try {
            val targetPath = proxyUrl ?: resolvePathForThumbnailer(uri)
            if (targetPath == null) {
                return@withContext if (!shouldProxy && allowMmrFallback) {
                    mutex.withLock { extractViaMediaMetadataRetriever(uri, positionMs, maxDim) }
                } else {
                    null
                }
            }
            extractWithMpvOrRetriever(targetPath, uri, posSec, positionMs, maxDim, allowMmrFallback)
        } finally {
            if (proxyUrl != null) {
                runCatching { telegramStreamingProxy.unregisterUrl(proxyUrl) }
            }
        }
    }

    private suspend fun extractWithMpvOrRetriever(
        path: String,
        originalUri: Uri,
        posSec: Double,
        positionMs: Long,
        maxDim: Int,
        allowMmrFallback: Boolean,
    ): Bitmap? = mutex.withLock {
        ensureInitializedLocked()
        val fastBitmap = runCatching {
            FastThumbnails.generate(path, posSec, maxDim, false)
        }.onFailure { err ->
            recordThumbnailError("FastThumbnails", err)
        }.getOrNull()?.takeIf { it.isUsable() }
        if (fastBitmap != null) return@withLock fastBitmap

        // Always use software decode for seek-bar thumbnails to avoid contending
        // with active MediaCodec hardware decoders during rapid scrubbing.
        val mpvBitmap = runCatching {
            MPVLib.grabThumbnailFast(path, posSec, maxDim, false)
        }.onFailure { err ->
            recordThumbnailError("grabThumbnailFast", err)
        }.getOrNull()?.takeIf { it.isUsable() }
        if (mpvBitmap != null) return@withLock mpvBitmap

        if (allowMmrFallback &&
            !path.startsWith("http://", ignoreCase = true) &&
            !path.startsWith("https://", ignoreCase = true)
        ) {
            return@withLock extractViaMediaMetadataRetriever(originalUri, positionMs, maxDim)
        }
        null
    }

    private fun ensureInitializedLocked() {
        if (fastThumbnailsInitialized) return
        val ok = runCatching {
            Utils.copyAssets(context)
            MPVLib.setThumbnailJavaVM(context)
            FastThumbnails.initialize(context)
        }.onFailure { err ->
            recordThumbnailError("FastThumbnailsInit", err)
        }.isSuccess
        if (ok) {
            fastThumbnailsInitialized = true
        }
    }

    private fun resolvePathForThumbnailer(uri: Uri): String? {
        return when (uri.scheme?.lowercase()) {
            null, "file" -> uri.path ?: uri.toString()
            "http", "https" -> uri.toString()
            // Avoid detaching raw FDs that could leak or be double-closed across fallback calls;
            // fall back to MediaMetadataRetriever when no real filesystem path exists.
            "content" -> runCatching {
                context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                    Utils.findRealPath(pfd.fd)
                }
            }.getOrNull()
            else -> uri.toString()
        }
    }

    private fun extractViaMediaMetadataRetriever(
        uri: Uri,
        positionMs: Long,
        maxDim: Int,
    ): Bitmap? {
        val mmr = MediaMetadataRetriever()
        return try {
            mmr.setDataSource(context, uri)
            val timeUs = positionMs.coerceAtLeast(0L) * 1000L
            val frame = when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> {
                    val params = MediaMetadataRetriever.BitmapParams().apply {
                        preferredConfig = Bitmap.Config.ARGB_8888
                    }
                    runCatching {
                        mmr.getScaledFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, maxDim, maxDim, params)
                    }.getOrNull() ?: runCatching {
                        mmr.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, params)
                    }.getOrNull()
                }
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1 -> {
                    runCatching {
                        mmr.getScaledFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, maxDim, maxDim)
                    }.getOrNull() ?: mmr.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                }
                else -> mmr.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            }
            frame?.takeIf { it.isUsable() }
        } catch (err: Throwable) {
            recordThumbnailError("MMR", err)
            null
        } finally {
            runCatching { mmr.release() }
        }
    }

    private fun Bitmap.isUsable(): Boolean = !isRecycled && width > 0 && height > 0

    override fun release() {
        runCatching { FastThumbnails.clearCache() }
    }
}
