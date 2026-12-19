package dev.roxy.kryptonplayer.core.data.discord

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Uploads local video frame thumbnails and picked gallery images to public HTTPS hosts
 * (`uguu.se`, `catbox.moe`, `litterbox.catbox.moe`) so Discord Rich Presence can render
 * real video artwork instead of dropping `content://` / `file://` / `127.0.0.1` URIs.
 *
 * Uses an isolated OkHttp client (zero app headers/cookies leaked) and caches results per source.
 */
internal class DiscordThumbnailUploader(
    private val context: Context,
    private val scope: CoroutineScope,
    private val resolveTelegramThumbnail: suspend (chatId: Long?, messageId: Long?, thumbFileId: String?, videoFileId: String?) -> String? = { _, _, _, _ -> null },
    private val onReady: () -> Unit,
    private val onStatus: (String) -> Unit = {},
) {
    private data class HostedAsset(
        val url: String,
        val usableUntilMs: Long,
    )

    private data class UploadHost(
        val name: String,
        val keepMs: Long,
        val upload: (bytes: ByteArray, fileName: String) -> String,
    )

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(25, TimeUnit.SECONDS)
        .build()

    private val cache = ConcurrentHashMap<String, HostedAsset>()
    private val failedAt = ConcurrentHashMap<String, Long>()
    private val inFlight = ConcurrentHashMap.newKeySet<String>()

    private val hosts = listOf(
        UploadHost("uguu.se", keepMs = 3 * HOUR_MS) { bytes, name ->
            val reply = postMultipart("https://uguu.se/upload", "files[]", bytes, name)
            com.google.gson.JsonParser.parseString(reply).asJsonObject
                .getAsJsonArray("files")
                ?.firstOrNull()
                ?.asJsonObject
                ?.optString("url")
                .orEmpty()
        },
        UploadHost("catbox.moe", keepMs = 30 * 24 * HOUR_MS) { bytes, name ->
            postMultipart("https://catbox.moe/user/api.php", "fileToUpload", bytes, name, "reqtype" to "fileupload")
        },
        UploadHost("litterbox.catbox.moe", keepMs = 72 * HOUR_MS) { bytes, name ->
            postMultipart(
                "https://litterbox.catbox.moe/resources/internals/api.php",
                "fileToUpload",
                bytes,
                name,
                "reqtype" to "fileupload",
                "time" to "72h",
            )
        },
    )

    /** Returns a cached public HTTPS URL immediately if ready, or kicks off async upload + [onReady]. */
    fun urlForVideo(video: NowPlayingVideo): String? {
        val publicArt = video.artworkUrl?.takeIf { it.isNotBlank() && NowPlayingVideo.isPublicHttpUrl(it) }
        if (publicArt != null) {
            onStatus("public url")
            return publicArt
        }

        val localArt = video.localArtworkSource?.takeIf { it.isNotBlank() }
        val videoUri = video.videoUri?.takeIf { it.isNotBlank() }
        val isTelegram = videoUri != null && isTelegramUri(videoUri)
        val isExtractableFile = videoUri != null && isExtractableVideoSource(videoUri)
        val key = localArt
            ?: videoUri?.takeIf { isTelegram || isExtractableFile }
            ?: run {
                onStatus("n/a (fallback logo)")
                return null
            }

        return requestUpload(
            cacheKey = "video:$key",
            loadBitmap = {
                loadLocalBitmap(localArt)
                    ?: if (isTelegram && videoUri != null) {
                        loadTelegramThumbnailBitmap(videoUri)
                    } else {
                        null
                    }
                    ?: if (isExtractableFile) {
                        extractVideoFrameBitmap(videoUri, video.durationMs)
                    } else {
                        null
                    }
            },
        )
    }

    private suspend fun loadTelegramThumbnailBitmap(videoUriStr: String): Bitmap? {
        val parsed = runCatching { Uri.parse(videoUriStr) }.getOrNull() ?: return null
        val chatId = runCatching { parsed.getQueryParameter("chatId")?.toLongOrNull() }.getOrNull()?.takeIf { it != 0L }
        val messageId = runCatching { parsed.getQueryParameter("messageId")?.toLongOrNull() }.getOrNull()?.takeIf { it != 0L }
        val thumbFileId = runCatching { parsed.getQueryParameter("thumbFileId") }.getOrNull()?.takeIf { it.isNotBlank() }
        val fileId = runCatching { parsed.getQueryParameter("fileId") }.getOrNull()?.takeIf { it.isNotBlank() }
        val resolvedPath = runCatching {
            resolveTelegramThumbnail(chatId, messageId, thumbFileId, fileId)
        }.getOrNull() ?: return null
        return loadLocalBitmap(resolvedPath)
    }

    /** Returns a cached public HTTPS URL for a user-picked local custom image (`content://` / `file://`). */
    fun urlForLocalImage(source: String): String? {
        val trimmed = source.trim()
        if (trimmed.isEmpty()) {
            onStatus("n/a")
            return null
        }
        if (NowPlayingVideo.isPublicHttpUrl(trimmed)) {
            onStatus("public url")
            return trimmed
        }
        if (!isLocalMediaSource(trimmed)) {
            onStatus("failed (invalid source)")
            return null
        }
        return requestUpload(
            cacheKey = "custom:$trimmed",
            loadBitmap = { loadLocalBitmap(trimmed) },
        )
    }

    private fun requestUpload(
        cacheKey: String,
        loadBitmap: suspend () -> Bitmap?,
    ): String? {
        val now = System.currentTimeMillis()
        cache[cacheKey]?.let {
            if (now < it.usableUntilMs) {
                onStatus("cached")
                return it.url
            }
        }
        failedAt[cacheKey]?.let {
            if (now - it < RETRY_COOLDOWN_MS) {
                onStatus("failed (retrying later)")
                return null
            }
        }

        if (inFlight.add(cacheKey)) {
            onStatus("uploading…")
            scope.launch(Dispatchers.IO) {
                try {
                    val raw = loadBitmap() ?: run {
                        failedAt[cacheKey] = System.currentTimeMillis()
                        onStatus("failed (no frame)")
                        return@launch
                    }
                    val cropped = centerCropSquare(raw, TARGET_SIZE_PX)
                    val jpegBytes = encodeJpeg(cropped)
                    if (cropped !== raw) raw.recycle()
                    val (uploaded, hostName) = uploadToFirstWorkingHost(jpegBytes, "krypton_thumb.jpg")
                    cropped.recycle()
                    cache[cacheKey] = uploaded
                    failedAt.remove(cacheKey)
                    onStatus("uploaded ($hostName)")
                    onReady()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    failedAt[cacheKey] = System.currentTimeMillis()
                    val shortErr = PresenceDiagnostics.sanitizeText(e.message ?: e.javaClass.simpleName, maxLen = 40)
                    onStatus("failed ($shortErr)")
                } finally {
                    inFlight.remove(cacheKey)
                }
            }
        }
        return null
    }

    private suspend fun loadLocalBitmap(source: String?): Bitmap? = withContext(Dispatchers.IO) {
        if (source.isNullOrBlank()) return@withContext null
        runCatching {
            when {
                source.startsWith("http://127.0.0.1") || source.startsWith("http://localhost") -> {
                    val req = Request.Builder().url(source).get().build()
                    client.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) return@use null
                        val bytes = resp.body?.bytes() ?: return@use null
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    }
                }
                source.startsWith("content://") -> {
                    context.contentResolver.openInputStream(Uri.parse(source))?.use { input ->
                        BitmapFactory.decodeStream(input)
                    }
                }
                source.startsWith("file://") -> {
                    val path = Uri.parse(source).path ?: return@runCatching null
                    BitmapFactory.decodeFile(path)
                }
                source.startsWith("/") -> {
                    val f = File(source)
                    if (f.isFile) BitmapFactory.decodeFile(f.absolutePath) else null
                }
                else -> null
            }
        }.getOrNull()
    }

    private suspend fun extractVideoFrameBitmap(videoUriStr: String?, durationMs: Long): Bitmap? =
        withContext(Dispatchers.IO) {
            if (videoUriStr.isNullOrBlank() || !isExtractableVideoSource(videoUriStr)) return@withContext null
            val retriever = MediaMetadataRetriever()
            try {
                when {
                    videoUriStr.startsWith("content://") -> retriever.setDataSource(context, Uri.parse(videoUriStr))
                    videoUriStr.startsWith("file://") -> retriever.setDataSource(Uri.parse(videoUriStr).path ?: return@withContext null)
                    videoUriStr.startsWith("/") -> retriever.setDataSource(videoUriStr)
                    else -> return@withContext null
                }
                val frameUs = when {
                    durationMs > 20_000L -> ((durationMs * 0.12).toLong().coerceIn(5_000L, 120_000L)) * 1_000L
                    durationMs > 3_000L -> (durationMs / 3L) * 1_000L
                    else -> 1_000_000L
                }
                retriever.getFrameAtTime(frameUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: retriever.frameAtTime
            } catch (_: Exception) {
                null
            } finally {
                runCatching { retriever.release() }
            }
        }

    private fun centerCropSquare(source: Bitmap, targetSize: Int): Bitmap {
        val side = minOf(source.width, source.height).coerceAtLeast(1)
        val x = ((source.width - side) / 2).coerceAtLeast(0)
        val y = ((source.height - side) / 2).coerceAtLeast(0)
        val square = if (source.width == side && source.height == side) {
            source
        } else {
            Bitmap.createBitmap(source, x, y, side, side)
        }
        return if (square.width > targetSize) {
            Bitmap.createScaledBitmap(square, targetSize, targetSize, true).also {
                if (square !== source && square !== it) square.recycle()
            }
        } else {
            square
        }
    }

    private suspend fun encodeJpeg(bitmap: Bitmap): ByteArray = withContext(Dispatchers.Default) {
        ByteArrayOutputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 88, out)
            out.toByteArray()
        }
    }

    private fun uploadToFirstWorkingHost(bytes: ByteArray, fileName: String): Pair<HostedAsset, String> {
        var lastError: Exception? = null
        for (host in hosts) {
            try {
                val url = host.upload(bytes, fileName).trim()
                check(url.startsWith("https://")) { "${host.name} returned invalid URL" }
                return HostedAsset(
                    url = url,
                    usableUntilMs = System.currentTimeMillis() + (host.keepMs * 9L) / 10L,
                ) to host.name
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = e
            }
        }
        throw lastError ?: IllegalStateException("No thumbnail host succeeded")
    }

    private fun postMultipart(
        url: String,
        fileField: String,
        bytes: ByteArray,
        fileName: String,
        vararg fields: Pair<String, String>,
    ): String {
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .apply {
                fields.forEach { (k, v) -> addFormDataPart(k, v) }
                addFormDataPart(fileField, fileName, bytes.toRequestBody("image/jpeg".toMediaType()))
            }
            .build()
        val req = Request.Builder().url(url).post(body).build()
        return client.newCall(req).execute().use { resp ->
            val text = resp.body?.string().orEmpty().trim()
            check(resp.isSuccessful) { "HTTP ${resp.code}" }
            text
        }
    }

    private fun isTelegramUri(raw: String): Boolean =
        raw.startsWith("tdlib://", ignoreCase = true)

    private fun isExtractableVideoSource(raw: String): Boolean =
        raw.startsWith("content://") ||
            raw.startsWith("file://") ||
            raw.startsWith("/")

    private fun isLocalMediaSource(raw: String): Boolean {
        return isExtractableVideoSource(raw) ||
            raw.startsWith("http://127.0.0.1") ||
            raw.startsWith("http://localhost")
    }

    companion object {
        private const val TARGET_SIZE_PX = 512
        private const val HOUR_MS = 60 * 60_000L
        private const val RETRY_COOLDOWN_MS = 10 * 60_000L
    }
}
