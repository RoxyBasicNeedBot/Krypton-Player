package dev.roxy.kryptonplayer

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Paint
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build.VERSION.SDK_INT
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
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okio.FileSystem
import kotlin.math.abs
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
                source.fileSystem === FileSystem.SYSTEM -> source.file().toFile().path
                else -> error("Not supported")
            }
        }

    @OptIn(ExperimentalCoilApi::class)
    override suspend fun decode(): DecodeResult {
        tryReadCachedResult()?.let { return it }

        // Cache miss OR cache insufficient: throttle native MediaMetadataRetriever usage so
        // concurrent Coil requests cannot saturate mediaserver binder/codec pools.
        var knownDurationMs = 0L
        var fallbackToPercentage = false
        val rawBitmap = try {
            retrieverSemaphore.withPermit {
                tryReadCachedResult()?.let { return it }

                MediaMetadataRetriever().use { nativeRetriever ->
                    nativeRetriever.setDataSource(source)

                    // First, try to get embedded picture (album art/metadata thumbnail)
                    val embeddedPicture = nativeRetriever.embeddedPicture
                    val embeddedPictureBitmap = embeddedPicture?.let { pictureBytes ->
                        BitmapFactory.decodeByteArray(pictureBytes, 0, pictureBytes.size)
                    }

                    if (embeddedPictureBitmap != null) return@use embeddedPictureBitmap

                    knownDurationMs = nativeRetriever
                        .extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                        ?.toLongOrNull() ?: 0L

                    val frame = when (strategy) {
                        is ThumbnailStrategy.FirstFrame -> nativeRetriever.extractScaledFrame(0L)

                        is ThumbnailStrategy.FrameAtPercentage -> {
                            fallbackToPercentage = true
                            val timeUs = (knownDurationMs * strategy.percentage * 1000).toLong()
                            nativeRetriever.extractScaledFrame(timeUs)
                        }

                        is ThumbnailStrategy.Hybrid -> {
                            val firstFrame = nativeRetriever.extractScaledFrame(0L)
                            if (firstFrame == null || isSolidColor(firstFrame)) {
                                fallbackToPercentage = true
                                val timeUs = (knownDurationMs * strategy.percentage * 1000).toLong()
                                nativeRetriever.extractScaledFrame(timeUs)
                            } else {
                                firstFrame
                            }
                        }
                    }
                    frame ?: throw IllegalStateException("Failed to extract frame from primary retriever.")
                }
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            val uri = when {
                source.metadata is ContentMetadata -> (source.metadata as ContentMetadata).uri.toAndroidUri()
                source.fileSystem === FileSystem.SYSTEM -> Uri.fromFile(source.file().toFile())
                else -> null
            }
            val extractor = frameThumbnailExtractor
            if (uri != null && extractor != null) {
                val extracted = try {
                    val timeMs = when (strategy) {
                        is ThumbnailStrategy.FirstFrame -> 0L
                        is ThumbnailStrategy.FrameAtPercentage -> {
                            if (knownDurationMs > 0L) (knownDurationMs * strategy.percentage).toLong() else 5000L
                        }
                        is ThumbnailStrategy.Hybrid -> {
                            if (fallbackToPercentage && knownDurationMs > 0L) {
                                (knownDurationMs * strategy.percentage).toLong()
                            } else if (fallbackToPercentage) {
                                5000L
                            } else {
                                0L
                            }
                        }
                    }
                    extractor.extractFrame(uri, timeMs)
                } catch (ex: Exception) {
                    if (ex is CancellationException) throw ex
                    android.util.Log.e("VideoThumbnailDecoder", "FrameThumbnailExtractor fallback failed", ex)
                    null
                }
                extracted ?: throw e
            } else {
                throw e
            }
        }

        val srcWidth = rawBitmap.width
        val srcHeight = rawBitmap.height
        val dstSize = computeDstSize(srcWidth, srcHeight)
        val scaledBitmap = normalizeBitmap(
            inBitmap = rawBitmap,
            srcWidth = srcWidth,
            srcHeight = srcHeight,
            dstSize = dstSize,
        )

        writeToDiskCache(scaledBitmap)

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

    private fun tryReadCachedResult(): DecodeResult? {
        readFromDiskCache()?.use { snapshot ->
            val file = snapshot.data.toFile()

            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            file.inputStream().use { BitmapFactory.decodeStream(it, null, boundsOpts) }
            val cachedWidth = boundsOpts.outWidth
            val cachedHeight = boundsOpts.outHeight
            if (cachedWidth <= 0 || cachedHeight <= 0) return null

            val requestedWidth = options.size.width.pxOrElse { 0 }
            val requestedHeight = options.size.height.pxOrElse { 0 }

            val cacheIsSufficient = (requestedWidth == 0 || requestedWidth <= cachedWidth) &&
                    (requestedHeight == 0 || requestedHeight <= cachedHeight)

            if (cacheIsSufficient) {
                val dstSize = computeDstSize(cachedWidth, cachedHeight)
                val sampledBitmap = file.inputStream().use { BitmapFactory.decodeStream(it) } ?: return null
                val normalizedBitmap = normalizeBitmap(
                    inBitmap = sampledBitmap,
                    srcWidth = cachedWidth,
                    srcHeight = cachedHeight,
                    dstSize = dstSize,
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

    private fun MediaMetadataRetriever.extractScaledFrame(timeUs: Long): Bitmap? {
        if (SDK_INT >= 27) {
            val reqW = options.size.width.pxOrElse { 0 }
            val reqH = options.size.height.pxOrElse { 0 }
            if (reqW in 1..MAX_SCALED_FRAME_PX && reqH in 1..MAX_SCALED_FRAME_PX) {
                val scaled = runCatching {
                    getScaledFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, reqW, reqH)
                }.getOrNull()
                if (scaled != null) return scaled
            }
        }
        return getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            ?: getFrameAtTime(timeUs)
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

    private fun normalizeBitmap(inBitmap: Bitmap, srcWidth: Int, srcHeight: Int, dstSize: Size): Bitmap {
        val scale = DecodeUtils.computeSizeMultiplier(
            srcWidth = srcWidth,
            srcHeight = srcHeight,
            dstWidth = dstSize.width.pxOrElse { inBitmap.width },
            dstHeight = dstSize.height.pxOrElse { inBitmap.height },
            scale = options.scale,
            maxSize = options.maxBitmapSize,
        ).toFloat()

        if (scale == 1f) return inBitmap

        val dstWidth = (scale * inBitmap.width).roundToInt()
        val dstHeight = (scale * inBitmap.height).roundToInt()

        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val outBitmap = createBitmap(dstWidth, dstHeight, inBitmap.config ?: Bitmap.Config.ARGB_8888)
        outBitmap.applyCanvas {
            scale(scale, scale)
            drawBitmap(inBitmap, 0f, 0f, paint)
        }
        inBitmap.recycle()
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
            (finalScale * srcWidth).roundToInt(),
            (finalScale * srcHeight).roundToInt(),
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
            if (!isApplicable(result.mimeType)) return null
            return VideoThumbnailDecoder(
                source = result.source,
                options = options,
                strategy = thumbnailStrategy(),
                diskCache = lazy { imageLoader.diskCache },
                frameThumbnailExtractor = frameThumbnailExtractor,
            )
        }

        private fun isApplicable(mimeType: String?): Boolean {
            return mimeType != null && mimeType.startsWith("video/")
        }
    }
}

private const val MAX_CONCURRENT_RETRIEVERS = 2
private const val MAX_SCALED_FRAME_PX = 1024
private val retrieverSemaphore = Semaphore(permits = MAX_CONCURRENT_RETRIEVERS)

private inline fun <T> MediaMetadataRetriever.use(block: (MediaMetadataRetriever) -> T): T {
    try {
        return block(this)
    } finally {
        // Release explicitly and swallow teardown errors so primary exceptions are preserved.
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
 * Uses a scaling approach to sample the center region and compares pixels to the center color.
 * Returns true if [threshold] (default 95%) or more of sampled pixels are similar.
 */
private fun isSolidColor(bitmap: Bitmap, threshold: Float = 0.7f): Boolean {
    val width = bitmap.width
    val height = bitmap.height

    // Sample a grid in the center region (avoiding edges which may be black bars)
    val marginX = width / 10
    val marginY = height / 10
    val sampleAreaRight = width - marginX
    val sampleAreaBottom = height - marginY

    // Create a grid of sample points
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

    // Use the first color as reference
    val referenceColor = sampledColors[0]
    val referenceR = (referenceColor shr 16) and 0xFF
    val referenceG = (referenceColor shr 8) and 0xFF
    val referenceB = referenceColor and 0xFF

    // Count similar colors (within a tolerance)
    val tolerance = 30 // RGB tolerance
    val similarCount = sampledColors.count { color ->
        val r = (color shr 16) and 0xFF
        val g = (color shr 8) and 0xFF
        val b = color and 0xFF

        abs(r - referenceR) <= tolerance &&
                abs(g - referenceG) <= tolerance &&
                abs(b - referenceB) <= tolerance
    }

    val similarityRatio = similarCount.toFloat() / sampledColors.size
    return similarityRatio >= threshold
}
