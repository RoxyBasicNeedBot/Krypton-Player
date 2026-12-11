package dev.roxy.kryptonplayer

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import coil3.ImageLoader
import coil3.Uri
import coil3.decode.DataSource
import coil3.decode.ImageSource
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.SourceFetchResult
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.CachePolicy
import coil3.request.Options
import coil3.request.crossfade
import coil3.size.pxOrElse
import coil3.toAndroidUri
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dev.roxy.kryptonplayer.core.common.AppDiagnosticsHub
import dev.roxy.kryptonplayer.core.common.playback.FrameThumbnailExtractor
import dev.roxy.kryptonplayer.core.data.archive.SafeArchiveRules
import dev.roxy.kryptonplayer.core.data.archive.SafeZipExtractor
import dev.roxy.kryptonplayer.core.data.repository.PreferencesRepository
import dev.roxy.kryptonplayer.core.data.telegram.TelegramBotPayloadRouter
import dev.roxy.kryptonplayer.core.data.torrent.TorrentUriParser
import dev.roxy.kryptonplayer.core.model.ThumbnailGenerationStrategy
import dev.roxy.kryptonplayer.core.torrent.TorrentByteStream
import dev.roxy.kryptonplayer.core.torrent.TorrentStreamProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Cache
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.Buffer
import okio.FileSystem
import okio.buffer
import okio.source
import java.io.ByteArrayOutputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object ImageLoaderModule {

    @Provides
    @Singleton
    fun provideImageLoader(
        @ApplicationContext context: Context,
        preferencesRepository: PreferencesRepository,
        okHttpClient: OkHttpClient,
        frameThumbnailExtractor: FrameThumbnailExtractor,
        torrentStreamProvider: TorrentStreamProvider,
        telegramBotPayloadRouter: TelegramBotPayloadRouter,
    ): ImageLoader {
        val imageOkHttpClient = okHttpClient.newBuilder()
            .dispatcher(
                Dispatcher().apply {
                    maxRequests = 128
                    maxRequestsPerHost = 32
                }
            )
            .connectionPool(ConnectionPool(32, 5, TimeUnit.MINUTES))
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .cache(Cache(context.cacheDir.resolve("http_image_cache"), 100L * 1024 * 1024))
            .addInterceptor { chain ->
                val original = chain.request()
                val newRequest = original.newBuilder()
                    .header("User-Agent", "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Mobile Safari/537.36")
                    .header("Accept", "image/avif,image/webp,image/apng,image/svg+xml,image/*,*/*;q=0.8")
                    .build()
                chain.proceed(newRequest)
            }
            .build()

        return ImageLoader.Builder(context)
            .components {
                add(TorrentImageFetcherFactory(torrentStreamProvider, frameThumbnailExtractor))
                add(TdlibImageFetcherFactory(telegramBotPayloadRouter, imageOkHttpClient))
                add(
                    OkHttpNetworkFetcherFactory(
                        callFactory = { imageOkHttpClient }
                    )
                )
                add(
                    VideoThumbnailDecoder.Factory(
                        thumbnailStrategy = {
                            val preferences = preferencesRepository.applicationPreferences.value
                            when (preferences.thumbnailGenerationStrategy) {
                                ThumbnailGenerationStrategy.FIRST_FRAME -> ThumbnailStrategy.FirstFrame
                                ThumbnailGenerationStrategy.FRAME_AT_PERCENTAGE -> ThumbnailStrategy.FrameAtPercentage(preferences.thumbnailFramePosition)
                                ThumbnailGenerationStrategy.HYBRID -> ThumbnailStrategy.Hybrid(preferences.thumbnailFramePosition)
                            }
                        },
                        frameThumbnailExtractor = frameThumbnailExtractor,
                    ),
                )
            }
            .memoryCachePolicy(CachePolicy.ENABLED)
            .memoryCache {
                MemoryCache.Builder()
                    .maxSizePercent(context, 0.30)
                    .strongReferencesEnabled(true)
                    .build()
            }
            .diskCachePolicy(CachePolicy.ENABLED)
            .diskCache(
                DiskCache.Builder()
                    .fileSystem(FileSystem.SYSTEM)
                    .directory(context.cacheDir.resolve("image_cache"))
                    .maxSizePercent(0.25)
                    .build(),
            )
            .crossfade(150)
            .build()
    }
}

private class TorrentImageFetcherFactory(
    private val torrentStreamProvider: TorrentStreamProvider,
    private val frameThumbnailExtractor: FrameThumbnailExtractor,
) : Fetcher.Factory<Uri> {
    override fun create(data: Uri, options: Options, imageLoader: ImageLoader): Fetcher? {
        if (!data.scheme.equals(TorrentUriParser.SCHEME, ignoreCase = true)) return null
        val parsed = TorrentUriParser.parse(data.toString()) ?: return null
        val category = SafeZipExtractor.classifyFile(parsed.fileName)
        return when (category) {
            SafeZipExtractor.CATEGORY_VIDEO -> TorrentVideoThumbnailFetcher(
                parsed = parsed,
                androidUri = data.toAndroidUri(),
                options = options,
                frameThumbnailExtractor = frameThumbnailExtractor,
            )
            SafeZipExtractor.CATEGORY_IMAGE -> TorrentStreamImageFetcher(parsed, torrentStreamProvider)
            else -> null
        }
    }
}

private class TorrentVideoThumbnailFetcher(
    private val parsed: dev.roxy.kryptonplayer.core.data.torrent.ParsedTorrentUri,
    private val androidUri: android.net.Uri,
    private val options: Options,
    private val frameThumbnailExtractor: FrameThumbnailExtractor,
) : Fetcher {
    override suspend fun fetch(): FetchResult? {
        val targetWidth = options.size.width.pxOrElse { 480 }.coerceIn(128, 720)
        val targetHeight = options.size.height.pxOrElse { 270 }.coerceIn(128, 720)
        val bitmap = try {
            withTimeoutOrNull(25_000L) {
                frameThumbnailExtractor.extractFrame(
                    uri = androidUri,
                    positionMs = 5_000L,
                    width = targetWidth,
                    height = targetHeight,
                )
            }
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (t: Throwable) {
            AppDiagnosticsHub.recordError("TorrentVideoThumb", "Frame extract failed for ${parsed.fileName}", t, category = "IMAGE")
            throw t
        } ?: run {
            val err = IOException("Timed out or failed extracting video frame for ${parsed.fileName}")
            AppDiagnosticsHub.recordWarning("TorrentVideoThumb", err.message.orEmpty(), category = "IMAGE")
            throw err
        }

        val encodedBytes = runCatching {
            ByteArrayOutputStream().use { baos ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 88, baos)
                baos.toByteArray()
            }
        }.also {
            runCatching { if (!bitmap.isRecycled) bitmap.recycle() }
        }.getOrThrow()

        if (encodedBytes.isEmpty()) {
            throw IOException("Empty encoded thumbnail for ${parsed.fileName}")
        }
        val buffer = Buffer().write(encodedBytes)
        return SourceFetchResult(
            source = ImageSource(
                source = buffer,
                fileSystem = FileSystem.SYSTEM,
            ),
            mimeType = "image/jpeg",
            dataSource = DataSource.NETWORK,
        )
    }
}

private class TorrentStreamImageFetcher(
    private val parsed: dev.roxy.kryptonplayer.core.data.torrent.ParsedTorrentUri,
    private val torrentStreamProvider: TorrentStreamProvider,
) : Fetcher {
    override suspend fun fetch(): FetchResult? {
        val byteStream = try {
            torrentStreamProvider.openRangeStream(
                infoHash = parsed.hash,
                fileIndex = parsed.fileIndex,
                offset = 0L,
                length = parsed.fileSize.takeIf { it > 0L } ?: -1L,
            )
        } catch (t: Throwable) {
            AppDiagnosticsHub.recordError("TorrentImageFetcher", "Open stream failed for ${parsed.fileName}", t, category = "IMAGE")
            throw t
        } ?: run {
            val err = IOException("Unable to open torrent image stream: ${parsed.fileName}")
            AppDiagnosticsHub.recordError("TorrentImageFetcher", err.message.orEmpty(), err, category = "IMAGE")
            throw err
        }

        return runInterruptible(Dispatchers.IO) {
            val blockingStream = TorrentBlockingInputStream(byteStream)
            try {
                val headerBuf = ByteArray(SafeArchiveRules.HEADER_INSPECT_BYTES)
                var headerRead = 0
                while (headerRead < headerBuf.size) {
                    val read = blockingStream.read(headerBuf, headerRead, headerBuf.size - headerRead)
                    if (read < 0) break
                    headerRead += read
                }
                if (headerRead <= 0) {
                    throw IOException("Empty torrent image stream: ${parsed.fileName}")
                }
                val headerSlice = if (headerRead == headerBuf.size) headerBuf else headerBuf.copyOf(headerRead)

                SafeArchiveRules.detectDangerousMagic(headerSlice)?.let { dangerReason ->
                    throw SecurityException("Blocked unsafe torrent image payload (${parsed.fileName}): $dangerReason")
                }
                if (SafeArchiveRules.isZipMagic(headerSlice) || SafeArchiveRules.isTorrentMagic(headerSlice)) {
                    throw IOException("Non-image payload in torrent image stream: ${parsed.fileName}")
                }

                val sniffedMime = SafeArchiveRules.sniffImageMimeType(headerSlice)
                if (sniffedMime == null && !isIcoHeader(headerSlice)) {
                    throw IOException("Invalid or unsupported image header: ${parsed.fileName}")
                }

                val fallbackMime = SafeZipExtractor.mimeTypeFor(parsed.fileName)
                    .takeUnless { it == "application/octet-stream" || it.equals("image/svg+xml", ignoreCase = true) }
                val mime = sniffedMime ?: fallbackMime
                val prefixedStream = PrefixedInputStream(headerSlice, blockingStream)

                SourceFetchResult(
                    source = ImageSource(
                        source = prefixedStream.source().buffer(),
                        fileSystem = FileSystem.SYSTEM,
                    ),
                    mimeType = mime,
                    dataSource = DataSource.NETWORK,
                )
            } catch (t: Throwable) {
                AppDiagnosticsHub.recordError("TorrentImageFetcher", "Decode/read failed for ${parsed.fileName}", t, category = "IMAGE")
                runCatching { blockingStream.close() }
                throw t
            }
        }
    }

    private fun isIcoHeader(bytes: ByteArray): Boolean {
        if (bytes.size < 4) return false
        return bytes[0] == 0.toByte() &&
            bytes[1] == 0.toByte() &&
            (bytes[2] == 1.toByte() || bytes[2] == 2.toByte()) &&
            bytes[3] == 0.toByte()
    }
}

private class PrefixedInputStream(
    private val prefix: ByteArray,
    private val delegate: InputStream,
) : InputStream() {
    private var offset = 0

    override fun read(): Int {
        if (offset < prefix.size) {
            return prefix[offset++].toInt() and 0xFF
        }
        return delegate.read()
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (len == 0) return 0
        if (offset < prefix.size) {
            val copyCount = minOf(len, prefix.size - offset)
            System.arraycopy(prefix, offset, b, off, copyCount)
            offset += copyCount
            return copyCount
        }
        return delegate.read(b, off, len)
    }

    override fun close() {
        delegate.close()
    }
}

private class TorrentBlockingInputStream(
    private val delegate: TorrentByteStream,
) : InputStream() {
    override fun read(): Int {
        val single = ByteArray(1)
        val count = read(single, 0, 1)
        return if (count < 0) -1 else single[0].toInt() and 0xFF
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (len == 0) return 0
        while (true) {
            val read = delegate.read(b, off, len)
            if (read != 0) return read
            if (Thread.currentThread().isInterrupted) {
                throw IOException("Torrent image stream interrupted")
            }
            try {
                Thread.sleep(10L)
            } catch (ie: InterruptedException) {
                Thread.currentThread().interrupt()
                throw IOException("Torrent image stream interrupted", ie)
            }
        }
    }

    override fun close() {
        delegate.close()
    }
}

private class TdlibImageFetcherFactory(
    private val telegramBotPayloadRouter: TelegramBotPayloadRouter,
    private val okHttpClient: OkHttpClient,
) : Fetcher.Factory<Uri> {
    override fun create(data: Uri, options: Options, imageLoader: ImageLoader): Fetcher? {
        if (!data.scheme.equals("tdlib", ignoreCase = true)) return null
        return TdlibStreamImageFetcher(data.toAndroidUri(), telegramBotPayloadRouter, okHttpClient)
    }
}

private class TdlibStreamImageFetcher(
    private val androidUri: android.net.Uri,
    private val telegramBotPayloadRouter: TelegramBotPayloadRouter,
    private val okHttpClient: OkHttpClient,
) : Fetcher {
    override suspend fun fetch(): FetchResult? = runInterruptible(Dispatchers.IO) {
        try {
            val proxyUrl = telegramBotPayloadRouter.registerLoopbackProxyUri(androidUri)
            val request = Request.Builder().url(proxyUrl).get().build()
            val response = okHttpClient.newCall(request).execute()
            if (!response.isSuccessful) {
                val code = response.code
                response.close()
                Log.w("ImageLoaderModule", "TDLib proxy image HTTP $code for $androidUri")
                AppDiagnosticsHub.recordWarning("TdlibImageFetcher", "HTTP $code for $androidUri", category = "IMAGE")
                throw IOException("HTTP $code loading $androidUri")
            }
            val body = response.body ?: run {
                response.close()
                throw IOException("Empty response body loading $androidUri")
            }
            val contentType = response.header("Content-Type")
                ?.substringBefore(';')
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
            val closingStream = object : FilterInputStream(body.byteStream()) {
                override fun close() {
                    try {
                        super.close()
                    } finally {
                        response.close()
                    }
                }
            }
            SourceFetchResult(
                source = ImageSource(
                    source = closingStream.source().buffer(),
                    fileSystem = FileSystem.SYSTEM,
                ),
                mimeType = contentType,
                dataSource = DataSource.NETWORK,
            )
        } catch (t: Throwable) {
            AppDiagnosticsHub.recordError("TdlibImageFetcher", "Image fetch failed for $androidUri", t, category = "IMAGE")
            throw t
        }
    }
}
