package dev.roxy.kryptonplayer

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Paint
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build.VERSION.SDK_INT
import android.os.CancellationSignal
import android.os.SystemClock
import android.util.Log
import androidx.core.graphics.applyCanvas
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.toDrawable
import androidx.core.graphics.get
import coil3.ImageLoader
import coil3.annotation.ExperimentalCoilApi
import coil3.asImage
import coil3.decode.ContentMetadata
import coil3.decode.DecodeResult
import coil3.decode.DecodeUtils
import coil3.decode.Decoder
import coil3.decode.ImageSource
import coil3.disk.DiskCache
import coil3.fetch.SourceFetchResult
import coil3.request.Options
import coil3.request.maxBitmapSize
import coil3.size.Precision
import coil3.size.Size
import coil3.size.pxOrElse
import coil3.toAndroidUri
import coil3.util.component1
import coil3.util.component2
import dev.roxy.kryptonplayer.core.common.playback.FrameThumbnailExtractor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okio.FileSystem
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

class VideoThumbnailDecoder(
    private val source: ImageSource,
    private val options: Options,
    private val strategy: ThumbnailStrategy,
    private val diskCache: Lazy<DiskCache?>,
    private val frameThumbnailExtractor: FrameThumbnailExtractor? = null,
) : Decoder {

    private val diskCacheKey: String
        get() = options.diskCacheKey ?: run {
            val metadata = source.metadata
            when {
                metadata is ContentMetadata -> metadata.uri.toAndroidUri().toString()
                else -> source.fileOrNull()?.toFile()?.path ?: error("Not supported")
            }
        }

    @OptIn(ExperimentalCoilApi::class)
    override suspend fun decode(): DecodeResult {
        tryReadCachedResult()?.let { return it }

        if (isRecentlyFailed(diskCacheKey)) {
            throw IllegalStateException("Thumbnail recently failed for $diskCacheKey")
        }

        val resolvedUri = when {
            source.metadata is ContentMetadata -> (source.metadata as ContentMetadata).uri.toAndroidUri()
            else -> source.fileOrNull()?.toFile()?.let(Uri::fromFile)
        }

        val targetBounds = computeBoundedRequestBounds()
        var knownDurationMs = 0L
        var fallbackToPercentage = false
        var bitmapFromExternalExtractor = false

        // 1. Fast path on API 29+: Android's MediaStore thumbnail pipeline handles 4K HEVC/10-bit/HDR
        //    videos cleanly using system-managed caches without saturating app MediaCodec pools.
        val platformThumb = if (SDK_INT >= 29 && resolvedUri != null && resolvedUri.scheme == "content") {
            loadPlatformThumbnail(resolvedUri, targetBounds.first, targetBounds.second)
        } else {
            null
        }

        val rawBitmap = if (platformThumb != null) {
            platformThumb
        } else {
            try {
                retrieverSemaphore.withPermit {
                    tryReadCachedResult()?.let { return it }

                    MediaMetadataRetriever().use { nativeRetriever ->
                        nativeRetriever.setDataSource(source)

                        val embeddedPicture = nativeRetriever.embeddedPicture
                        val embeddedPictureBitmap = embeddedPicture?.let { pictureBytes ->
                            decodeBoundedBitmap(pictureBytes, MAX_SCALED_FRAME_PX)
                        }
                        if (embeddedPictureBitmap != null) return@use embeddedPictureBitmap

                        knownDurationMs = nativeRetriever
                            .extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                            ?.toLongOrNull() ?: 0L

                        val frame = when (strategy) {
                            is ThumbnailStrategy.FirstFrame -> {
                                nativeRetriever.extractScaledFrame(0L, targetBounds.first, targetBounds.second)
                            }

                            is ThumbnailStrategy.FrameAtPercentage -> {
                                fallbackToPercentage = true
                                val timeUs = (knownDurationMs * strategy.percentage * 1000).toLong()
                                nativeRetriever.extractScaledFrame(timeUs, targetBounds.first, targetBounds.second)
                                    ?: if (timeUs > 0L) nativeRetriever.extractScaledFrame(0L, targetBounds.first, targetBounds.second) else null
                            }

                            is ThumbnailStrategy.Hybrid -> {
                                val firstFrame = nativeRetriever.extractScaledFrame(0L, targetBounds.first, targetBounds.second)
                                val isSolid = if (firstFrame != null) {
                                    val checkBmp = ensureSoftwareBitmap(firstFrame)
                                    val solid = isSolidColor(checkBmp)
                                    if (checkBmp !== firstFrame) {
                                        runCatching { checkBmp.recycle() }
                                    }
                                    solid
                                } else {
                                    true
                                }
                                if (firstFrame == null || isSolid) {
                                    fallbackToPercentage = true
                                    val timeUs = (knownDurationMs * strategy.percentage * 1000).toLong()
                                    val pctFrame = nativeRetriever.extractScaledFrame(timeUs, targetBounds.first, targetBounds.second)
                                    if (pctFrame != null) {
                                        if (firstFrame != null && pctFrame !== firstFrame) {
                                            runCatching { firstFrame.recycle() }
                                        }
                                        pctFrame
                                    } else {
                                        firstFrame
                                    }
                                } else {
                                    firstFrame
                                }
                            }
                        }
                        frame ?: throw IllegalStateException("Failed to extract frame from primary retriever.")
                    }
                }
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (e !is Exception && e !is OutOfMemoryError) throw e

                val extractor = frameThumbnailExtractor
                if (resolvedUri != null && extractor != null) {
                    val extracted = try {
                        val timeMs = when (strategy) {
                            is ThumbnailStrategy.FirstFrame -> 0L
                            is ThumbnailStrategy.FrameAtPercentage -> {
                                if (knownDurationMs > 0L) (knownDurationMs * strategy.percentage).toLong() else 2000L
                            }
                            is ThumbnailStrategy.Hybrid -> {
                                if (fallbackToPercentage && knownDurationMs > 0L) {
                                    (knownDurationMs * strategy.percentage).toLong()
                                } else {
                                    0L
                                }
                            }
                        }
                        withTimeoutOrNull(EXTRACTOR_FALLBACK_TIMEOUT_MS) {
                            extractor.extractFrame(
                                uri = resolvedUri,
                                positionMs = timeMs,
                                width = minOf(targetBounds.first, 480),
                                height = minOf(targetBounds.second, 480),
                                allowMmrFallback = false,
                            )
                        }
                    } catch (ex: Throwable) {
                        if (ex is CancellationException) throw ex
                        Log.w("VideoThumbnailDecoder", "FrameThumbnailExtractor fallback failed", ex)
                        null
                    }
                    if (extracted != null) {
                        bitmapFromExternalExtractor = true
                        extracted
                    } else {
                        markFailed(diskCacheKey)
                        throw e
                    }
                } else {
                    markFailed(diskCacheKey)
                    throw e
                }
            }
        }

        val safeRawBitmap = ensureSoftwareBitmap(rawBitmap)
        val rawWasCopied = safeRawBitmap !== rawBitmap
        if (rawWasCopied && !bitmapFromExternalExtractor) {
            runCatching { rawBitmap.recycle() }
        }
        val srcWidth = safeRawBitmap.width
        val srcHeight = safeRawBitmap.height
        val dstSize = computeDstSize(srcWidth, srcHeight)
        val scaledBitmap = normalizeBitmap(
            inBitmap = safeRawBitmap,
            srcWidth = srcWidth,
            srcHeight = srcHeight,
            dstSize = dstSize,
            allowRecycleSource = !bitmapFromExternalExtractor || rawWasCopied,
        )

        writeToDiskCache(scaledBitmap)
        clearFailed(diskCacheKey)

        return DecodeResult(
            image = scaledBitmap.toDrawable(options.context.resources).asImage(),
            isSampled = DecodeUtils.computeSizeMultiplier(
                srcWidth = srcWidth,
                srcHeight = srcHeight,
                dstWidth = scaledBitmap.width,
                dstHeight = scaledBitmap.height,
                scale = options.scale,
                maxSize = options.maxBitmapSize,
            ) < 1.0,
        )
    }

    private fun computeBoundedRequestBounds(): Pair<Int, Int> {
        val rawW = options.size.width.pxOrElse { 0 }
        val rawH = options.size.height.pxOrElse { 0 }
        val w = if (rawW > 0) rawW.coerceIn(64, MAX_SCALED_FRAME_PX) else DEFAULT_SCALED_FRAME_PX
        val h = if (rawH > 0) rawH.coerceIn(64, MAX_SCALED_FRAME_PX) else DEFAULT_SCALED_FRAME_PX
        return w to h
    }

    private suspend fun loadPlatformThumbnail(uri: Uri, targetW: Int, targetH: Int): Bitmap? {
        if (SDK_INT < 29) return null
        val appContext = options.context.applicationContext
        val signal = CancellationSignal()
        return try {
            withTimeoutOrNull(PLATFORM_THUMB_TIMEOUT_MS) {
                suspendCancellableCoroutine { cont ->
                    cont.invokeOnCancellation {
                        // Cancel Binder IPC off DefaultExecutor so timeout timers cannot stall.
                        thumbCancelScope.launch {
                            runCatching { signal.cancel() }
                        }
                    }
                    thumbIoScope.launch {
                        val bmp = runCatching {
                            appContext.contentResolver.loadThumbnail(
                                uri,
                                android.util.Size(targetW, targetH),
                                signal,
                            )
                        }.getOrNull()?.takeIf { !it.isRecycled && it.width > 0 && it.height > 0 }
                        if (cont.isActive) {
                            cont.resume(bmp)
                        } else if (bmp != null) {
                            runCatching { bmp.recycle() }
                        }
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        }
    }

    private fun decodeBoundedBitmap(bytes: ByteArray, maxDim: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val outW = bounds.outWidth
        val outH = bounds.outHeight
        if (outW <= 0 || outH <= 0) return null
        var sample = 1
        while ((outW / sample) > maxDim * 2 || (outH / sample) > maxDim * 2) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) }.getOrNull()
    }

    private fun ensureSoftwareBitmap(bitmap: Bitmap): Bitmap {
        val cfg = bitmap.config
        if (SDK_INT >= 26 && cfg == Bitmap.Config.HARDWARE) {
            return bitmap.copy(Bitmap.Config.ARGB_8888, false) ?: bitmap
        }
        if (cfg == null) {
            return bitmap.copy(Bitmap.Config.ARGB_8888, false) ?: bitmap
        }
        return bitmap
    }

    private fun tryReadCachedResult(): DecodeResult? {
        readFromDiskCache()?.use { snapshot ->
            val file = snapshot.data.toFile()

            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            file.inputStream().use { BitmapFactory.decodeStream(it, null, boundsOpts) }
            val cachedWidth = boundsOpts.outWidth
            val cachedHeight = boundsOpts.outHeight
            if (cachedWidth <= 0 || cachedHeight <= 0) return null

            val requestedWidth = options.size.width.pxOrElse { 0 }.coerceAtMost(MAX_SCALED_FRAME_PX)
            val requestedHeight = options.size.height.pxOrElse { 0 }.coerceAtMost(MAX_SCALED_FRAME_PX)

            val cacheIsSufficient = (requestedWidth == 0 || requestedWidth <= cachedWidth) &&
                (requestedHeight == 0 || requestedHeight <= cachedHeight)

            if (cacheIsSufficient) {
                val dstSize = computeDstSize(cachedWidth, cachedHeight)
                val sampledBitmap = file.inputStream().use { BitmapFactory.decodeStream(it) } ?: return null
                val normalizedBitmap = normalizeBitmap(
                    inBitmap = ensureSoftwareBitmap(sampledBitmap),
                    srcWidth = cachedWidth,
                    srcHeight = cachedHeight,
                    dstSize = dstSize,
                    allowRecycleSource = true,
                )
                return DecodeResult(
                    image = normalizedBitmap.toDrawable(options.context.resources).asImage(),
                    isSampled = DecodeUtils.computeSizeMultiplier(
                        srcWidth = cachedWidth,
                        srcHeight = cachedHeight,
                        dstWidth = normalizedBitmap.width,
                        dstHeight = normalizedBitmap.height,
                        scale = options.scale,
                        maxSize = options.maxBitmapSize,
                    ) < 1.0,
                )
            }
        }
        return null
    }

    private fun MediaMetadataRetriever.extractScaledFrame(timeUs: Long, reqW: Int, reqH: Int): Bitmap? {
        val boundedW = reqW.coerceIn(64, MAX_SCALED_FRAME_PX)
        val boundedH = reqH.coerceIn(64, MAX_SCALED_FRAME_PX)
        if (SDK_INT >= 30) {
            val params = MediaMetadataRetriever.BitmapParams().apply {
                preferredConfig = Bitmap.Config.ARGB_8888
            }
            val scaled = runCatching {
                getScaledFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, boundedW, boundedH, params)
            }.getOrNull()
            if (scaled != null) return scaled

            return runCatching {
                getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, params)
            }.getOrNull() ?: runCatching {
                getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST, params)
            }.getOrNull()
        }
        if (SDK_INT >= 27) {
            val scaled = runCatching {
                getScaledFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, boundedW, boundedH)
            }.getOrNull()
            if (scaled != null) return scaled
        }
        return runCatching { getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC) }.getOrNull()
            ?: runCatching { getFrameAtTime(timeUs) }.getOrNull()
    }

    private fun MediaMetadataRetriever.setDataSource(source: ImageSource) {
        val metadata = source.metadata
        when {
            metadata is ContentMetadata -> {
                setDataSource(options.context, metadata.uri.toAndroidUri())
            }

            source.fileSystem === FileSystem.SYSTEM -> {
                setDataSource(source.file().toFile().path)
            }

            else -> error("Not supported")
        }
    }

    private fun readFromDiskCache(): DiskCache.Snapshot? {
        return if (options.diskCachePolicy.readEnabled) {
            diskCache.value?.openSnapshot(diskCacheKey)
        } else {
            null
        }
    }

    private fun writeToDiskCache(inBitmap: Bitmap) {
        if (!options.diskCachePolicy.writeEnabled) return
        val editor = diskCache.value?.openEditor(diskCacheKey) ?: return
        try {
            editor.data.toFile().outputStream().use { output ->
                inBitmap.compress(Bitmap.CompressFormat.JPEG, 90, output)
            }
            editor.commit()
        } catch (_: Exception) {
            runCatching { editor.abort() }
        }
    }

    private fun normalizeBitmap(
        inBitmap: Bitmap,
        srcWidth: Int,
        srcHeight: Int,
        dstSize: Size,
        allowRecycleSource: Boolean,
    ): Bitmap {
        val maxTargetScale = MAX_SCALED_FRAME_PX.toFloat() / max(inBitmap.width, inBitmap.height).coerceAtLeast(1)
        val rawScale = DecodeUtils.computeSizeMultiplier(
            srcWidth = srcWidth,
            srcHeight = srcHeight,
            dstWidth = dstSize.width.pxOrElse { inBitmap.width },
            dstHeight = dstSize.height.pxOrElse { inBitmap.height },
            scale = options.scale,
            maxSize = options.maxBitmapSize,
        ).toFloat()
        val scale = if (maxTargetScale < 1f) minOf(rawScale, maxTargetScale) else rawScale

        if (abs(scale - 1f) < 0.01f) return inBitmap

        val dstWidth = (scale * inBitmap.width).roundToInt().coerceAtLeast(1)
        val dstHeight = (scale * inBitmap.height).roundToInt().coerceAtLeast(1)
        // Guard against passing a HARDWARE bitmap (e.g. if copy() failed under memory pressure) to software Canvas.
        if (SDK_INT >= 26 && inBitmap.config == Bitmap.Config.HARDWARE) return inBitmap
        val safeConfig = when (inBitmap.config) {
            Bitmap.Config.RGB_565 -> Bitmap.Config.RGB_565
            else -> Bitmap.Config.ARGB_8888
        }

        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val outBitmap = createBitmap(dstWidth, dstHeight, safeConfig)
        outBitmap.applyCanvas {
            scale(scale, scale)
            drawBitmap(inBitmap, 0f, 0f, paint)
        }
        if (allowRecycleSource) {
            runCatching { inBitmap.recycle() }
        }
        return outBitmap
    }

    @OptIn(ExperimentalCoilApi::class)
    private fun computeDstSize(srcWidth: Int, srcHeight: Int): Size {
        if (srcWidth <= 0 || srcHeight <= 0) return Size.ORIGINAL

        val (dstWidth, dstHeight) = DecodeUtils.computeDstSize(
            srcWidth = srcWidth,
            srcHeight = srcHeight,
            targetSize = options.size,
            scale = options.scale,
            maxSize = options.maxBitmapSize,
        )
        val rawScale = DecodeUtils.computeSizeMultiplier(
            srcWidth = srcWidth,
            srcHeight = srcHeight,
            dstWidth = dstWidth,
            dstHeight = dstHeight,
            scale = options.scale,
            maxSize = options.maxBitmapSize,
        )
        val finalScale = if (options.precision == Precision.INEXACT) {
            rawScale.coerceAtMost(1.0)
        } else {
            rawScale
        }
        return Size(
            (finalScale * srcWidth).roundToInt().coerceAtLeast(1),
            (finalScale * srcHeight).roundToInt().coerceAtLeast(1),
        )
    }

    class Factory(
        private val thumbnailStrategy: () -> ThumbnailStrategy,
        private val frameThumbnailExtractor: FrameThumbnailExtractor? = null,
    ) : Decoder.Factory {
        override fun create(
            result: SourceFetchResult,
            options: Options,
            imageLoader: ImageLoader,
        ): Decoder? {
            if (!isApplicable(result)) return null
            return VideoThumbnailDecoder(
                source = result.source,
                options = options,
                strategy = thumbnailStrategy(),
                diskCache = lazy { imageLoader.diskCache },
                frameThumbnailExtractor = frameThumbnailExtractor,
            )
        }

        private fun isApplicable(result: SourceFetchResult): Boolean {
            val mimeType = result.mimeType?.lowercase(Locale.ROOT)
            if (mimeType != null && mimeType.startsWith("video/")) return true
            if (mimeType != null && mimeType !in AMBIGUOUS_VIDEO_MIMES) return false

            val pathOrUri = when {
                result.source.metadata is ContentMetadata ->
                    (result.source.metadata as ContentMetadata).uri.toAndroidUri().toString()
                else -> result.source.fileOrNull()?.toFile()?.name.orEmpty()
            }.lowercase(Locale.ROOT)
            return VIDEO_EXTENSIONS.any { ext -> pathOrUri.endsWith(ext) }
        }
    }
}

private const val MAX_CONCURRENT_RETRIEVERS = 2
private const val MAX_SCALED_FRAME_PX = 1024
private const val DEFAULT_SCALED_FRAME_PX = 640
private const val PLATFORM_THUMB_TIMEOUT_MS = 2_500L
private const val EXTRACTOR_FALLBACK_TIMEOUT_MS = 8_000L
private const val FAILED_URI_CACHE_TTL_MS = 45_000L
private const val MAX_FAILED_CACHE_ENTRIES = 128

private val AMBIGUOUS_VIDEO_MIMES = setOf(
    "application/octet-stream",
    "application/x-matroska",
    "application/vnd.rn-realmedia",
    "application/mxf",
)

private val VIDEO_EXTENSIONS = listOf(
    ".mp4", ".mkv", ".mov", ".webm", ".ts", ".m2ts", ".avi", ".flv", ".wmv", ".m4v", ".3gp",
)

private val retrieverSemaphore = Semaphore(permits = MAX_CONCURRENT_RETRIEVERS)
private val thumbIoScope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(4))
private val thumbCancelScope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(2))
private val failedUriCacheLock = Any()
private val failedUriCache = object : LinkedHashMap<String, Long>(32, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>?): Boolean =
        size > MAX_FAILED_CACHE_ENTRIES
}

private fun isRecentlyFailed(key: String): Boolean = synchronized(failedUriCacheLock) {
    val failedAt = failedUriCache[key] ?: return false
    if (SystemClock.elapsedRealtime() - failedAt > FAILED_URI_CACHE_TTL_MS) {
        failedUriCache.remove(key)
        return false
    }
    true
}

private fun markFailed(key: String) {
    synchronized(failedUriCacheLock) {
        failedUriCache[key] = SystemClock.elapsedRealtime()
    }
}

private fun clearFailed(key: String) {
    synchronized(failedUriCacheLock) {
        failedUriCache.remove(key)
    }
}

private inline fun <T> MediaMetadataRetriever.use(block: (MediaMetadataRetriever) -> T): T {
    try {
        return block(this)
    } finally {
        runCatching {
            if (SDK_INT >= 29) {
                close()
            } else {
                release()
            }
        }
    }
}

/**
 * Sealed class representing different thumbnail generation strategies
 */
sealed class ThumbnailStrategy {
    data object FirstFrame : ThumbnailStrategy()
    data class FrameAtPercentage(val percentage: Float = 0.33f) : ThumbnailStrategy()
    data class Hybrid(val percentage: Float = 0.33f) : ThumbnailStrategy()
}

/**
 * Checks if a bitmap is mostly a solid color.
 */
private fun isSolidColor(bitmap: Bitmap, threshold: Float = 0.7f): Boolean {
    if (SDK_INT >= 26 && bitmap.config == Bitmap.Config.HARDWARE) return false
    val width = bitmap.width
    val height = bitmap.height

    val marginX = width / 10
    val marginY = height / 10
    val sampleAreaRight = width - marginX
    val sampleAreaBottom = height - marginY

    val gridSize = 10
    val stepX = (sampleAreaRight - marginX) / gridSize
    val stepY = (sampleAreaBottom - marginY) / gridSize

    if (stepX <= 0 || stepY <= 0) return false

    val sampledColors = mutableListOf<Int>()

    for (x in 0 until gridSize) {
        for (y in 0 until gridSize) {
            val pixelX = marginX + x * stepX
            val pixelY = marginY + y * stepY
            if (pixelX < width && pixelY < height) {
                sampledColors.add(bitmap[pixelX, pixelY])
            }
        }
    }

    if (sampledColors.isEmpty()) return false

    val referenceColor = sampledColors[0]
    val referenceR = (referenceColor shr 16) and 0xFF
    val referenceG = (referenceColor shr 8) and 0xFF
    val referenceB = referenceColor and 0xFF

    val tolerance = 30
    val similarCount = sampledColors.count { color ->
        val r = (color shr 16) and 0xFF
        val g = (color shr 8) and 0xFF
        val b = color and 0xFF

        abs(r - referenceR) <= tolerance &&
            abs(g - referenceG) <= tolerance &&
            abs(b - referenceB) <= tolerance
    }

    return similarCount.toFloat() / sampledColors.size >= threshold
}
