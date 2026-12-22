package dev.roxy.kryptonplayer.core.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import dev.roxy.kryptonplayer.core.data.network.extractor.NetworkStreamDownloader
import dev.roxy.kryptonplayer.core.data.network.extractor.StreamHostDetector
import dev.roxy.kryptonplayer.core.data.network.extractor.StreamHostKind
import dev.roxy.kryptonplayer.core.data.network.extractor.StreamSecurityGuard
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Persisted entry in the Network Stream Recent Played list.
 */
data class NetworkStreamHistoryEntry(
    val url: String,
    val title: String,
    val hostLabel: String,
    val thumbnailUrl: String? = null,
    val lastPlayedAtMs: Long,
    val durationMs: Long = 0L,
    val formatHint: String = "STREAM",
    val isDownloadedInApp: Boolean = false,
    val isFavorite: Boolean = false,
    val qualityLabel: String? = null,
)

/**
 * Persisted Stream Engine & custom request header configuration stored privately on-device.
 */
data class NetworkStreamEngineConfig(
    val customReferer: String = "",
    val customUserAgent: String = "",
    val autoResolveHosters: Boolean = true,
    val hwAccelEnabled: Boolean = true,
    val downloadNotificationsEnabled: Boolean = true,
) {
    fun toSafeHeadersMap(): Map<String, String> = buildMap {
        val referer = NetworkStreamEngineStore.sanitizeReferer(customReferer)
        val ua = NetworkStreamEngineStore.sanitizeUserAgent(customUserAgent)
        if (referer.isNotEmpty()) put("Referer", referer)
        if (ua.isNotEmpty()) put("User-Agent", ua)
    }

    val hasCustomHeaders: Boolean
        get() = customReferer.isNotBlank() || customUserAgent.isNotBlank()
}

object NetworkStreamEngineStore {
    private const val PREFS_NAME = "krypton_network_streams"
    private const val KEY_REFERER = "engine_custom_referer"
    private const val KEY_USER_AGENT = "engine_custom_user_agent"
    private const val KEY_AUTO_RESOLVE = "engine_auto_resolve_hosters"
    private const val KEY_HW_ACCEL = "engine_hw_accel"
    private const val KEY_DOWNLOAD_NOTIFICATIONS = NetworkStreamDownloader.KEY_DOWNLOAD_NOTIFICATIONS
    private const val MAX_UA_LENGTH = 256

    private val lock = Any()

    fun sanitizeReferer(raw: String): String {
        val cleaned = raw.replace("\r", "").replace("\n", "").trim()
        if (cleaned.isEmpty() || cleaned.contains(' ')) return ""
        val lower = cleaned.lowercase(Locale.US)
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) return ""
        val threat = StreamSecurityGuard.inspectRequestUrl(cleaned, blockPrivateNetwork = false)
        return if (threat.isBlocked) "" else cleaned
    }

    fun sanitizeUserAgent(raw: String): String =
        raw.replace("\r", "").replace("\n", "").trim().take(MAX_UA_LENGTH)

    fun load(context: Context): NetworkStreamEngineConfig {
        val appContext = context.applicationContext
        return synchronized(lock) {
            val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            NetworkStreamEngineConfig(
                customReferer = sanitizeReferer(prefs.getString(KEY_REFERER, "").orEmpty()),
                customUserAgent = sanitizeUserAgent(prefs.getString(KEY_USER_AGENT, "").orEmpty()),
                autoResolveHosters = prefs.getBoolean(KEY_AUTO_RESOLVE, true),
                hwAccelEnabled = prefs.getBoolean(KEY_HW_ACCEL, true),
                downloadNotificationsEnabled = prefs.getBoolean(KEY_DOWNLOAD_NOTIFICATIONS, true),
            )
        }
    }

    fun save(context: Context, config: NetworkStreamEngineConfig): NetworkStreamEngineConfig {
        val clean = config.copy(
            customReferer = sanitizeReferer(config.customReferer),
            customUserAgent = sanitizeUserAgent(config.customUserAgent),
        )
        val appContext = context.applicationContext
        synchronized(lock) {
            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_REFERER, clean.customReferer)
                .putString(KEY_USER_AGENT, clean.customUserAgent)
                .putBoolean(KEY_AUTO_RESOLVE, clean.autoResolveHosters)
                .putBoolean(KEY_HW_ACCEL, clean.hwAccelEnabled)
                .putBoolean(KEY_DOWNLOAD_NOTIFICATIONS, clean.downloadNotificationsEnabled)
                .apply()
        }
        return clean
    }
}

/**
 * Safe, MODE_PRIVATE SharedPreferences history store for played network streams.
 * Preserves legacy prefs name/key (`krypton_network_streams` / `recent_urls`) and seamlessly
 * migrates plain-string URL entries into structured JSON entries with thumbnail metadata.
 */
object NetworkStreamHistoryStore {

    private const val PREFS_NAME = "krypton_network_streams"
    private const val KEY_HISTORY = "recent_urls"
    private const val MAX_ITEMS = 30

    private val storeLock = Any()
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun recordAndExtractAsync(
        context: Context,
        url: String,
        title: String? = null,
        hostLabel: String? = null,
        thumbnailUrl: String? = null,
        durationMs: Long = 0L,
        formatHint: String? = null,
        qualityLabel: String? = null,
        extractDirectPlayUrl: String? = null,
        extractHeaders: Map<String, String> = emptyMap(),
    ) {
        val appContext = context.applicationContext
        ioScope.launch {
            record(
                context = appContext,
                url = url,
                title = title,
                hostLabel = hostLabel,
                thumbnailUrl = thumbnailUrl,
                durationMs = durationMs,
                formatHint = formatHint,
                qualityLabel = qualityLabel,
            )
            if (thumbnailUrl.isNullOrBlank()) {
                NetworkStreamThumbnailCache.extractAndSaveForPlayedStream(
                    context = appContext,
                    historyUrl = url,
                    directPlayUrl = extractDirectPlayUrl,
                    headers = extractHeaders,
                )
            }
        }
    }

    fun load(context: Context): List<NetworkStreamHistoryEntry> {
        val appContext = context.applicationContext
        val raw = synchronized(storeLock) {
            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_HISTORY, null)
        } ?: return emptyList()

        val parsed = runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i)
                    if (obj != null) {
                        val url = StreamHostDetector.normalizeUrl(obj.optString("url"))
                        if (url.isBlank()) continue
                        val hostKind = StreamHostDetector.detectHostKind(url)
                        val title = obj.optString("title").trim().ifBlank {
                            deriveStreamTitle(url = url, hostKind = hostKind)
                        }
                        val hostLabel = obj.optString("hostLabel").trim().ifBlank {
                            deriveHostLabel(url = url, hostKind = hostKind)
                        }
                        val formatHint = obj.optString("formatHint").trim().ifBlank {
                            deriveFormatHint(url = url, hostKind = hostKind)
                        }
                        val safeThumb = sanitizePersistedThumbnailRef(
                            context = appContext,
                            rawRef = obj.optString("thumbnailUrl").takeIf { it.isNotBlank() },
                        ) ?: NetworkStreamThumbnailCache.getCachedThumbPath(appContext, url)
                        val lastPlayed = obj.optLong("lastPlayedAtMs", 0L)
                        val durationMs = obj.optLong("durationMs", 0L).coerceAtLeast(0L)
                        val isFavorite = obj.optBoolean("isFavorite", false)
                        val qualityLabel = obj.optString("qualityLabel").trim().takeIf { it.isNotBlank() }
                        add(
                            NetworkStreamHistoryEntry(
                                url = url,
                                title = title,
                                hostLabel = hostLabel,
                                thumbnailUrl = safeThumb,
                                lastPlayedAtMs = lastPlayed,
                                durationMs = durationMs,
                                formatHint = formatHint,
                                isDownloadedInApp = NetworkStreamDownloader.hasInAppDownload(appContext, url, title),
                                isFavorite = isFavorite,
                                qualityLabel = qualityLabel,
                            ),
                        )
                    } else {
                        val legacyUrl = array.optString(i).trim()
                        if (legacyUrl.isNotEmpty()) {
                            val normalized = StreamHostDetector.normalizeUrl(legacyUrl)
                            val hostKind = StreamHostDetector.detectHostKind(normalized)
                            val title = deriveStreamTitle(url = normalized, hostKind = hostKind)
                            add(
                                NetworkStreamHistoryEntry(
                                    url = normalized,
                                    title = title,
                                    hostLabel = deriveHostLabel(url = normalized, hostKind = hostKind),
                                    thumbnailUrl = NetworkStreamThumbnailCache.getCachedThumbPath(appContext, normalized),
                                    lastPlayedAtMs = 0L,
                                    durationMs = 0L,
                                    formatHint = deriveFormatHint(url = normalized, hostKind = hostKind),
                                    isDownloadedInApp = NetworkStreamDownloader.hasInAppDownload(appContext, normalized, title),
                                ),
                            )
                        }
                    }
                }
            }
        }.getOrDefault(emptyList())

        return parsed
            .distinctBy { canonicalUrlKey(it.url) }
            .sortedByDescending { it.lastPlayedAtMs }
            .take(MAX_ITEMS)
    }

    fun record(
        context: Context,
        url: String,
        title: String? = null,
        hostLabel: String? = null,
        thumbnailUrl: String? = null,
        durationMs: Long = 0L,
        formatHint: String? = null,
        qualityLabel: String? = null,
    ): List<NetworkStreamHistoryEntry> {
        val appContext = context.applicationContext
        val normalized = StreamHostDetector.normalizeUrl(url)
        if (normalized.isBlank()) return load(appContext)
        val key = canonicalUrlKey(normalized)
        val hostKind = StreamHostDetector.detectHostKind(normalized)
        val safeIncomingThumb = sanitizePersistedThumbnailRef(appContext, thumbnailUrl)

        return synchronized(storeLock) {
            val current = load(appContext)
            val existing = current.firstOrNull { canonicalUrlKey(it.url) == key }
            val resolvedTitle = title?.trim()?.takeIf { it.isNotBlank() }
                ?: existing?.title?.takeIf { it.isNotBlank() }
                ?: deriveStreamTitle(url = normalized, hostKind = hostKind)
            val resolvedHostLabel = hostLabel?.trim()?.takeIf { it.isNotBlank() }
                ?: existing?.hostLabel?.takeIf { it.isNotBlank() }
                ?: deriveHostLabel(url = normalized, hostKind = hostKind)
            val resolvedFormat = formatHint?.trim()?.takeIf { it.isNotBlank() }
                ?: deriveFormatHint(url = normalized, hostKind = hostKind)
            val resolvedQuality = qualityLabel?.trim()?.takeIf { it.isNotBlank() }
                ?: existing?.qualityLabel
            val cachedLocalThumb = NetworkStreamThumbnailCache.getCachedThumbPath(appContext, normalized)
            val resolvedThumb = cachedLocalThumb
                ?: safeIncomingThumb
                ?: existing?.thumbnailUrl
            val resolvedDuration = if (durationMs > 0L) durationMs else (existing?.durationMs ?: 0L)

            val updatedEntry = NetworkStreamHistoryEntry(
                url = normalized,
                title = resolvedTitle,
                hostLabel = resolvedHostLabel,
                thumbnailUrl = resolvedThumb,
                lastPlayedAtMs = System.currentTimeMillis(),
                durationMs = resolvedDuration,
                formatHint = resolvedFormat,
                isDownloadedInApp = NetworkStreamDownloader.hasInAppDownload(appContext, normalized, resolvedTitle),
                isFavorite = existing?.isFavorite ?: false,
                qualityLabel = resolvedQuality,
            )
            val updated = (listOf(updatedEntry) + current.filterNot { canonicalUrlKey(it.url) == key })
                .take(MAX_ITEMS)
            saveLocked(appContext, updated)
            updated
        }
    }

    fun toggleFavorite(context: Context, url: String): List<NetworkStreamHistoryEntry> {
        val appContext = context.applicationContext
        val key = canonicalUrlKey(url)
        return synchronized(storeLock) {
            val current = load(appContext)
            var changed = false
            val updated = current.map { entry ->
                if (canonicalUrlKey(entry.url) == key) {
                    changed = true
                    entry.copy(isFavorite = !entry.isFavorite)
                } else {
                    entry
                }
            }
            if (changed) saveLocked(appContext, updated)
            updated
        }
    }

    fun updateThumbnail(
        context: Context,
        url: String,
        thumbnailPath: String?,
        durationMs: Long = 0L,
    ): List<NetworkStreamHistoryEntry> {
        val appContext = context.applicationContext
        val key = canonicalUrlKey(url)
        val safeThumb = sanitizePersistedThumbnailRef(appContext, thumbnailPath)
        if (safeThumb == null && durationMs <= 0L) return load(appContext)

        return synchronized(storeLock) {
            val current = load(appContext)
            var changed = false
            val updated = current.map { entry ->
                if (canonicalUrlKey(entry.url) == key) {
                    val nextThumb = safeThumb ?: entry.thumbnailUrl
                    val nextDuration = if (durationMs > 0L) durationMs else entry.durationMs
                    if (nextThumb != entry.thumbnailUrl || nextDuration != entry.durationMs) {
                        changed = true
                        entry.copy(thumbnailUrl = nextThumb, durationMs = nextDuration)
                    } else {
                        entry
                    }
                } else {
                    entry
                }
            }
            if (changed) saveLocked(appContext, updated)
            updated
        }
    }

    fun remove(context: Context, url: String): List<NetworkStreamHistoryEntry> {
        val appContext = context.applicationContext
        val key = canonicalUrlKey(url)
        NetworkStreamThumbnailCache.deleteCachedThumb(appContext, url)
        return synchronized(storeLock) {
            val updated = load(appContext).filterNot { canonicalUrlKey(it.url) == key }
            saveLocked(appContext, updated)
            updated
        }
    }

    fun clear(context: Context) {
        val appContext = context.applicationContext
        NetworkStreamThumbnailCache.clearAll(appContext)
        synchronized(storeLock) {
            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .remove(KEY_HISTORY)
                .apply()
        }
    }

    private fun saveLocked(context: Context, items: List<NetworkStreamHistoryEntry>) {
        val array = JSONArray()
        items.forEach { entry ->
            array.put(
                JSONObject().apply {
                    put("url", entry.url)
                    put("title", entry.title)
                    put("hostLabel", entry.hostLabel)
                    if (!entry.thumbnailUrl.isNullOrBlank()) {
                        put("thumbnailUrl", entry.thumbnailUrl)
                    }
                    put("lastPlayedAtMs", entry.lastPlayedAtMs)
                    if (entry.durationMs > 0L) {
                        put("durationMs", entry.durationMs)
                    }
                    put("formatHint", entry.formatHint)
                    if (entry.isFavorite) {
                        put("isFavorite", true)
                    }
                    if (!entry.qualityLabel.isNullOrBlank()) {
                        put("qualityLabel", entry.qualityLabel)
                    }
                },
            )
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_HISTORY, array.toString())
            .apply()
    }

    private fun canonicalUrlKey(rawUrl: String): String =
        StreamHostDetector.normalizeUrl(rawUrl).trim().trimEnd('/').lowercase(Locale.US)
}

/**
 * Local JPEG frame thumbnail cache (`cacheDir/stream_thumbs/<sha256>.jpg`) with strict
 * [StreamSecurityGuard] validation, concurrency throttling, and failure cooldowns.
 */
object NetworkStreamThumbnailCache {

    private const val THUMB_DIR_NAME = "stream_thumbs"
    private const val MAX_THUMB_WIDTH = 640
    private const val JPEG_QUALITY = 84
    private const val FAILURE_COOLDOWN_MS = 10 * 60 * 1000L

    private val backgroundScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val extractionSemaphore = Semaphore(permits = 2)
    private val failureCooldowns = ConcurrentHashMap<String, Long>()
    private val inFlightKeys = ConcurrentHashMap.newKeySet<String>()

    private val ALLOWED_HEADER_KEYS = setOf("user-agent", "referer", "origin", "cookie")
    private val BLOCKED_IMAGE_EXTENSIONS = listOf(
        ".apk", ".xapk", ".exe", ".msi", ".zip", ".rar", ".7z",
        ".js", ".css", ".html", ".htm", ".m3u8", ".mpd", ".mp4", ".mkv", ".webm",
    )

    data class ThumbExtractionResult(
        val path: String,
        val durationMs: Long,
    )

    fun getThumbDir(context: Context): File =
        File(context.applicationContext.cacheDir, THUMB_DIR_NAME)

    fun hashKey(urlKey: String): String {
        val normalized = StreamHostDetector.normalizeUrl(urlKey).trim().trimEnd('/').lowercase(Locale.US)
        val digest = MessageDigest.getInstance("SHA-256").digest(normalized.toByteArray(Charsets.UTF_8))
        return digest.take(12).joinToString("") { "%02x".format(it) }
    }

    fun getThumbFile(context: Context, urlKey: String): File =
        File(getThumbDir(context), "${hashKey(urlKey)}.jpg")

    fun getCachedThumbPath(context: Context, urlKey: String): String? {
        val file = getThumbFile(context, urlKey)
        return if (file.isFile && file.length() > 0L) file.absolutePath else null
    }

    fun isInsideThumbDir(context: Context, candidatePath: String): Boolean {
        val dir = getThumbDir(context)
        val dirCanonical = runCatching { dir.canonicalPath + File.separator }.getOrNull() ?: return false
        val file = File(candidatePath)
        if (!file.isFile || file.length() <= 0L) return false
        val canon = runCatching { file.canonicalPath }.getOrNull() ?: return false
        return canon.startsWith(dirCanonical)
    }

    fun deleteCachedThumb(context: Context, urlKey: String) {
        val hash = hashKey(urlKey)
        failureCooldowns.remove(hash)
        runCatching {
            val file = File(getThumbDir(context), "$hash.jpg")
            if (file.exists()) file.delete()
        }
    }

    fun clearAll(context: Context) {
        failureCooldowns.clear()
        runCatching {
            getThumbDir(context).listFiles()?.forEach { file ->
                if (file.isFile) file.delete()
            }
        }
    }

    fun sanitizeRemoteImageUrl(rawUrl: String?): String? {
        val cleaned = rawUrl?.trim()?.takeIf { it.isNotBlank() } ?: return null
        val lower = cleaned.lowercase(Locale.US)
        if (!lower.startsWith("https://") && !lower.startsWith("http://")) return null
        val pathOnly = lower.substringBefore("?").substringBefore("#")
        if (BLOCKED_IMAGE_EXTENSIONS.any { pathOnly.endsWith(it) }) return null
        if (!StreamSecurityGuard.isSafeExtractedStreamUrl(cleaned, allowPrivateNetwork = false)) {
            return null
        }
        return cleaned
    }

    /**
     * Extracts and persists a thumbnail frame for a played stream (must be called off main thread).
     */
    suspend fun extractAndSaveForPlayedStream(
        context: Context,
        historyUrl: String,
        directPlayUrl: String?,
        headers: Map<String, String>,
    ) {
        val appContext = context.applicationContext
        if (getCachedThumbPath(appContext, historyUrl) != null) return
        val localFile = NetworkStreamDownloader.findInAppFile(appContext, historyUrl)
        val result = if (localFile != null) {
            extractFromLocalFile(appContext, historyUrl, localFile.absolutePath)
        } else if (!directPlayUrl.isNullOrBlank() && isDirectProgressiveVideoUrl(directPlayUrl)) {
            extractFromRemoteDirectVideo(appContext, historyUrl, directPlayUrl, headers)
        } else if (isDirectProgressiveVideoUrl(historyUrl)) {
            extractFromRemoteDirectVideo(appContext, historyUrl, historyUrl, headers)
        } else {
            null
        }
        if (result != null) {
            NetworkStreamHistoryStore.updateThumbnail(
                context = appContext,
                url = historyUrl,
                thumbnailPath = result.path,
                durationMs = result.durationMs,
            )
        }
    }

    /**
     * Schedules thumbnail extraction without tying the coroutine to a closing Dialog's scope.
     */
    fun scheduleExtractionForPlayedStream(
        context: Context,
        historyUrl: String,
        directPlayUrl: String?,
        headers: Map<String, String>,
    ) {
        val appContext = context.applicationContext
        backgroundScope.launch {
            extractAndSaveForPlayedStream(
                context = appContext,
                historyUrl = historyUrl,
                directPlayUrl = directPlayUrl,
                headers = headers,
            )
        }
    }

    /**
     * Extracts a JPEG frame from a locally downloaded video file (e.g. In-App cache).
     */
    suspend fun extractFromLocalFile(
        context: Context,
        urlKey: String,
        localPathOrUri: String,
    ): ThumbExtractionResult? = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        getCachedThumbPath(appContext, urlKey)?.let { existing ->
            return@withContext ThumbExtractionResult(path = existing, durationMs = 0L)
        }
        val hash = hashKey(urlKey)
        if (!inFlightKeys.add(hash)) return@withContext null
        if (!extractionSemaphore.tryAcquire()) {
            inFlightKeys.remove(hash)
            return@withContext null
        }
        val retriever = MediaMetadataRetriever()
        try {
            when {
                localPathOrUri.startsWith("content://", ignoreCase = true) -> {
                    retriever.setDataSource(appContext, Uri.parse(localPathOrUri))
                }
                localPathOrUri.startsWith("file://", ignoreCase = true) -> {
                    val path = Uri.parse(localPathOrUri).path ?: return@withContext null
                    if (!File(path).isFile) return@withContext null
                    retriever.setDataSource(path)
                }
                localPathOrUri.startsWith("/") -> {
                    if (!File(localPathOrUri).isFile) return@withContext null
                    retriever.setDataSource(localPathOrUri)
                }
                else -> return@withContext null
            }
            extractAndPersistFrame(appContext, urlKey, retriever)
        } catch (_: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
            extractionSemaphore.release()
            inFlightKeys.remove(hash)
        }
    }

    /**
     * Safely extracts a JPEG frame from a user-played direct progressive HTTP(S) video URL.
     * Strictly gated by [StreamSecurityGuard], failure cooldowns, and concurrency throttling.
     */
    suspend fun extractFromRemoteDirectVideo(
        context: Context,
        urlKey: String,
        directUrl: String,
        headers: Map<String, String> = emptyMap(),
    ): ThumbExtractionResult? = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        getCachedThumbPath(appContext, urlKey)?.let { existing ->
            return@withContext ThumbExtractionResult(path = existing, durationMs = 0L)
        }
        val normalized = StreamHostDetector.normalizeUrl(directUrl)
        if (!isDirectProgressiveVideoUrl(normalized)) return@withContext null
        if (StreamSecurityGuard.inspectRequestUrl(normalized, blockPrivateNetwork = true).isBlocked) {
            return@withContext null
        }

        val hash = hashKey(urlKey)
        val lastFail = failureCooldowns[hash]
        if (lastFail != null && System.currentTimeMillis() - lastFail < FAILURE_COOLDOWN_MS) {
            return@withContext null
        }
        if (!inFlightKeys.add(hash)) return@withContext null
        if (!extractionSemaphore.tryAcquire()) {
            inFlightKeys.remove(hash)
            return@withContext null
        }

        val safeHeaders = sanitizeMediaHeaders(headers)
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(normalized, safeHeaders)
            val saved = extractAndPersistFrame(appContext, urlKey, retriever)
            if (saved == null) {
                failureCooldowns[hash] = System.currentTimeMillis()
            } else {
                failureCooldowns.remove(hash)
            }
            saved
        } catch (_: Exception) {
            failureCooldowns[hash] = System.currentTimeMillis()
            null
        } finally {
            runCatching { retriever.release() }
            extractionSemaphore.release()
            inFlightKeys.remove(hash)
        }
    }

    private fun extractAndPersistFrame(
        context: Context,
        urlKey: String,
        retriever: MediaMetadataRetriever,
    ): ThumbExtractionResult? {
        val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
            ?.toLongOrNull()
            ?.coerceAtLeast(0L)
            ?: 0L
        val frameUs = when {
            durationMs > 20_000L -> ((durationMs * 0.10).toLong().coerceIn(2_000L, 90_000L)) * 1_000L
            durationMs > 3_000L -> (durationMs / 3L) * 1_000L
            else -> 1_000_000L
        }
        val rawBitmap = retriever.getFrameAtTime(frameUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            ?: retriever.frameAtTime
            ?: return null

        val scaled = scaleDownKeepingAspect(rawBitmap, MAX_THUMB_WIDTH)
        val dir = getThumbDir(context).apply { mkdirs() }
        val finalFile = getThumbFile(context, urlKey)
        val tempFile = File(dir, "${finalFile.name}.tmp")
        var wrote = false
        try {
            FileOutputStream(tempFile).use { out ->
                wrote = scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
                out.flush()
            }
            if (!wrote || tempFile.length() <= 0L) {
                tempFile.delete()
                return null
            }
            if (!tempFile.renameTo(finalFile)) {
                tempFile.copyTo(finalFile, overwrite = true)
                tempFile.delete()
            }
            return ThumbExtractionResult(path = finalFile.absolutePath, durationMs = durationMs)
        } finally {
            if (scaled !== rawBitmap) scaled.recycle()
            rawBitmap.recycle()
            if (tempFile.exists()) tempFile.delete()
        }
    }

    private fun scaleDownKeepingAspect(source: Bitmap, maxWidth: Int): Bitmap {
        if (source.width <= maxWidth || source.width <= 0 || source.height <= 0) return source
        val targetWidth = maxWidth
        val targetHeight = ((source.height.toFloat() / source.width.toFloat()) * targetWidth)
            .toInt()
            .coerceAtLeast(1)
        return Bitmap.createScaledBitmap(source, targetWidth, targetHeight, true)
    }

    private fun sanitizeMediaHeaders(headers: Map<String, String>): Map<String, String> {
        val result = linkedMapOf<String, String>()
        headers.forEach { (rawKey, rawVal) ->
            val keyLower = rawKey.trim().lowercase(Locale.US)
            if (keyLower in ALLOWED_HEADER_KEYS) {
                val cleanVal = rawVal.replace("\r", "").replace("\n", "").trim()
                if (cleanVal.isNotEmpty()) {
                    result[rawKey.trim()] = cleanVal
                }
            }
        }
        if (result.keys.none { it.equals("user-agent", ignoreCase = true) }) {
            result["User-Agent"] = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
        }
        return result
    }
}

private fun sanitizePersistedThumbnailRef(context: Context, rawRef: String?): String? {
    val ref = rawRef?.trim()?.takeIf { it.isNotBlank() } ?: return null
    val lower = ref.lowercase(Locale.US)
    return when {
        lower.startsWith("https://") || lower.startsWith("http://") -> {
            NetworkStreamThumbnailCache.sanitizeRemoteImageUrl(ref)
        }
        lower.startsWith("file://") -> {
            val path = runCatching { Uri.parse(ref).path }.getOrNull() ?: return null
            if (NetworkStreamThumbnailCache.isInsideThumbDir(context, path)) path else null
        }
        ref.startsWith("/") -> {
            if (NetworkStreamThumbnailCache.isInsideThumbDir(context, ref)) ref else null
        }
        else -> null
    }
}

internal fun isDirectProgressiveVideoUrl(rawUrl: String): Boolean {
    val normalized = StreamHostDetector.normalizeUrl(rawUrl).lowercase(Locale.US)
    if (!normalized.startsWith("http://") && !normalized.startsWith("https://")) return false
    val path = normalized.substringBefore("?").substringBefore("#")
    if (path.endsWith(".m3u8") || path.endsWith(".mpd")) return false
    return path.endsWith(".mp4") ||
        path.endsWith(".webm") ||
        path.endsWith(".mkv") ||
        path.endsWith(".mov") ||
        path.endsWith(".m4v") ||
        path.endsWith(".3gp")
}

internal fun deriveStreamTitle(
    url: String,
    providedTitle: String? = null,
    hostKind: StreamHostKind = StreamHostDetector.detectHostKind(url),
): String {
    val cleanProvided = providedTitle?.trim()?.takeIf { it.isNotBlank() }
    if (cleanProvided != null) return cleanProvided

    val uri = runCatching { Uri.parse(url) }.getOrNull()
    val lastSeg = uri?.lastPathSegment
        ?.takeIf { it.isNotBlank() && it != "/" }
        ?.let { seg ->
            val withoutExt = seg.substringBeforeLast('.').ifBlank { seg }
            withoutExt.replace('_', ' ').replace('-', ' ').trim()
        }
        ?.takeIf { it.length >= 2 }

    if (lastSeg != null && hostKind == StreamHostKind.DIRECT) return lastSeg

    val host = deriveHostLabel(url, hostKind)
    return when {
        lastSeg != null && host.isNotBlank() -> "$host · $lastSeg"
        lastSeg != null -> lastSeg
        host.isNotBlank() -> host
        else -> url
    }
}

internal fun deriveHostLabel(
    url: String,
    hostKind: StreamHostKind = StreamHostDetector.detectHostKind(url),
): String {
    return if (hostKind != StreamHostKind.DIRECT && hostKind != StreamHostKind.GENERIC_WEB) {
        hostKind.displayName
    } else {
        StreamHostDetector.extractHost(url)
            .takeIf { it.isNotBlank() }
            ?: hostKind.displayName
    }
}

internal fun deriveFormatHint(
    url: String,
    hostKind: StreamHostKind = StreamHostDetector.detectHostKind(url),
    isHls: Boolean = false,
    isDash: Boolean = false,
): String {
    val lower = url.lowercase(Locale.US)
    val path = lower.substringBefore("?").substringBefore("#")
    return when {
        isHls || path.endsWith(".m3u8") || ".m3u8" in lower -> "HLS"
        isDash || path.endsWith(".mpd") || ".mpd" in lower -> "DASH"
        lower.startsWith("tdlib://") -> "TG"
        lower.startsWith("rtsp://") -> "RTSP"
        lower.startsWith("rtmp://") -> "RTMP"
        lower.startsWith("udp://") || lower.startsWith("rtp://") -> "UDP"
        path.endsWith(".mkv") -> "MKV"
        path.endsWith(".webm") -> "WEBM"
        path.endsWith(".mp4") || path.endsWith(".m4v") -> "MP4"
        path.endsWith(".mov") -> "MOV"
        hostKind != StreamHostKind.DIRECT -> hostKind.badge
        else -> "STREAM"
    }
}

internal fun formatRelativeTime(timestampMs: Long, nowMs: Long = System.currentTimeMillis()): String {
    if (timestampMs <= 0L) return "Recent"
    val diff = (nowMs - timestampMs).coerceAtLeast(0L)
    val minute = 60_000L
    val hour = 60L * minute
    val day = 24L * hour
    return when {
        diff < minute -> "Just now"
        diff < hour -> "${diff / minute}m ago"
        diff < day -> "${diff / hour}h ago"
        diff < 2L * day -> "Yesterday"
        diff < 7L * day -> "${diff / day}d ago"
        else -> SimpleDateFormat("MMM d", Locale.US).format(Date(timestampMs))
    }
}

internal fun formatStreamDuration(durationMs: Long): String {
    if (durationMs <= 0L) return ""
    val totalSec = durationMs / 1000L
    val hours = totalSec / 3600L
    val minutes = (totalSec % 3600L) / 60L
    val seconds = totalSec % 60L
    return if (hours > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }
}
