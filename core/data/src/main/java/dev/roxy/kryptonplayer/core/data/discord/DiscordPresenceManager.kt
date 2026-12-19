package dev.roxy.kryptonplayer.core.data.discord

import android.content.Context
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.roxy.kryptonplayer.core.common.di.ApplicationScope
import dev.roxy.kryptonplayer.core.common.playback.PlaybackStateSnapshot
import dev.roxy.kryptonplayer.core.data.cache.TelegramImageDiskCache
import dev.roxy.kryptonplayer.core.data.tdlib.TdlibMediaResolver
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Coordinates live Discord Rich Presence broadcasts in lockstep with Krypton playback.
 */
@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
@Singleton
class DiscordPresenceManager @Inject constructor(
    @ApplicationContext private val context: Context,
    @ApplicationScope private val applicationScope: CoroutineScope,
    private val auth: DiscordAuthManager,
    private val http: DiscordHttpClient,
    private val telegramImageDiskCache: TelegramImageDiskCache,
    private val tdlibMediaResolver: TdlibMediaResolver,
) {
    private val prefs by lazy {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    private val _settings = MutableStateFlow(
        PresenceSettings.fromJsonString(prefs.getString(KEY_SETTINGS_JSON, null)),
    )
    val settings: StateFlow<PresenceSettings> = _settings.asStateFlow()

    private val _nowPlaying = MutableStateFlow<NowPlayingVideo?>(null)
    val nowPlaying: StateFlow<NowPlayingVideo?> = _nowPlaying.asStateFlow()

    private val _connection = MutableStateFlow(PresenceConnection.OFF)
    val connection: StateFlow<PresenceConnection> = _connection.asStateFlow()

    private val nudges = MutableStateFlow(0)
    private val gatewayLock = Mutex()

    private var gateway: DiscordGatewayClient? = null
    private var playbackObserverJob: Job? = null

    @Volatile
    private var connectFailures = 0

    @Volatile
    private var nextConnectAtMs = 0L

    @Volatile
    private var lastSent: SentFrame? = null

    private var lastAssetRetryMs = 0L
    private val recentSendTimestamps = ArrayDeque<Long>()

    private val assetCache = object : LinkedHashMap<String, String>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean = size > 256
    }
    private val refusedUrls = ConcurrentHashMap.newKeySet<String>()
    private val thumbnailUploader = DiscordThumbnailUploader(
        context = context,
        scope = applicationScope,
        resolveTelegramThumbnail = ::resolveTelegramThumbnailPath,
        onReady = ::nudge,
    )

    private suspend fun resolveTelegramThumbnailPath(
        chatId: Long?,
        messageId: Long?,
        thumbFileId: String?,
        videoFileId: String?,
    ): String? {
        val msgKey = if (chatId != null && messageId != null) "thumb_${chatId}_$messageId" else null
        val thumbKey = thumbFileId?.takeIf { it.isNotBlank() }?.let { "thumb_$it" }
        val fileKey = videoFileId?.takeIf { it.isNotBlank() }?.let { "thumb_$it" }
        val cached = (msgKey?.let { telegramImageDiskCache.getCachedFile(it) })
            ?: (thumbKey?.let { telegramImageDiskCache.getCachedFile(it) })
            ?: (fileKey?.let { telegramImageDiskCache.getCachedFile(it) })
        if (cached != null) return cached.absolutePath
        if (chatId == null && messageId == null && thumbFileId.isNullOrBlank()) return null
        return tdlibMediaResolver.resolveThumbnail(
            chatId = chatId,
            messageId = messageId,
            thumbFileId = thumbFileId,
        )
    }

    private data class SentFrame(
        val activity: PresenceActivityPayload,
        val largeAsset: String?,
        val smallAsset: String?,
    )

    init {
        applicationScope.launch(Dispatchers.IO) {
            followPresenceLifecycle()
        }
    }

    /** Attaches Krypton's app-wide PlaybackController snapshot stream once at application startup. */
    fun observePlayback(playbackState: StateFlow<PlaybackStateSnapshot>) {
        if (playbackObserverJob != null) return
        playbackObserverJob = applicationScope.launch(Dispatchers.Default) {
            playbackState
                .map(NowPlayingVideo::fromSnapshot)
                .collect { video ->
                    _nowPlaying.value = video
                }
        }
    }

    fun updateSettings(transform: PresenceSettings.() -> PresenceSettings) {
        val updated = _settings.value.transform()
        _settings.value = updated
        prefs.edit().putString(KEY_SETTINGS_JSON, updated.toJsonString()).apply()
        if (updated.customClientId != auth.effectiveClientId() && updated.customClientId.isNotBlank()) {
            auth.updateCustomClientId(updated.customClientId)
        }
        nudge()
    }

    fun nudge() {
        if (nextConnectAtMs == Long.MAX_VALUE) nextConnectAtMs = 0L
        nudges.update { it + 1 }
    }

    private suspend fun followPresenceLifecycle() {
        combine(
            auth.signedIn,
            _settings.debounce(SETTINGS_SETTLE_MS),
        ) { signedIn, currentSettings ->
            signedIn to currentSettings
        }.flatMapLatest { (signedIn, currentSettings) ->
            if (!signedIn || !currentSettings.enabled) {
                flowOf(Triple(false, currentSettings, null as NowPlayingVideo?))
            } else {
                combine(_nowPlaying, nudges) { video, _ ->
                    Triple(true, currentSettings, video)
                }
            }
        }.collectLatest { (active, currentSettings, video) ->
            when {
                !active -> {
                    clearAndDisconnect()
                    _connection.value = PresenceConnection.OFF
                }
                video == null || (!video.isPlaying && currentSettings.clearOnPause) -> {
                    clearAndDisconnect()
                    _connection.value = PresenceConnection.IDLE
                }
                else -> maintainPresence(video, currentSettings)
            }
        }
    }

    private suspend fun maintainPresence(video: NowPlayingVideo, currentSettings: PresenceSettings) {
        if (!video.isPlaying) {
            val now = System.currentTimeMillis()
            val remaining = KEEP_PAUSED_MS - (now - video.readAtMs)
            if (remaining <= 0L) {
                clearAndDisconnect()
                _connection.value = PresenceConnection.IDLE
                return
            }
            dispatchActivity(buildActivityWithThumbnails(video, currentSettings, now), currentSettings.refreshSeconds)
            delay(remaining)
            clearAndDisconnect()
            _connection.value = PresenceConnection.IDLE
            return
        }

        while (true) {
            val now = System.currentTimeMillis()
            dispatchActivity(buildActivityWithThumbnails(video, currentSettings, now), currentSettings.refreshSeconds)
            delay(currentSettings.refreshSeconds.coerceIn(3, 60) * 1000L)
        }
    }

    private fun buildActivityWithThumbnails(
        video: NowPlayingVideo,
        currentSettings: PresenceSettings,
        nowMs: Long,
    ): PresenceActivityPayload {
        val hostedLarge = when (currentSettings.largeImage) {
            PresenceImage.ARTWORK -> thumbnailUploader.urlForVideo(video)
            PresenceImage.CUSTOM -> thumbnailUploader.urlForLocalImage(currentSettings.largeCustomImage)
            else -> null
        }
        val hostedSmall = when (currentSettings.smallImage) {
            PresenceImage.ARTWORK -> thumbnailUploader.urlForVideo(video)
            PresenceImage.CUSTOM -> thumbnailUploader.urlForLocalImage(currentSettings.smallCustomImage)
            else -> null
        }
        return PresenceActivityPayload.build(
            video = video,
            settings = currentSettings,
            nowMs = nowMs,
            hostedLargeOverride = hostedLarge,
            hostedSmallOverride = hostedSmall,
        )
    }

    private suspend fun dispatchActivity(activity: PresenceActivityPayload, refreshSeconds: Int) {
        if (!shouldSend(activity, lastSent)) return

        enforceBurstLimit(refreshSeconds)
        val liveGateway = ensureConnectedGateway() ?: return
        val (authHeader, _) = auth.currentAuthHeader() ?: return
        val clientId = auth.effectiveClientId().ifBlank { null }
        val (largeAsset, smallAsset) = resolveExternalAssets(activity, clientId, authHeader)
        val payload = activity.toGatewayJson(clientId, largeAsset, smallAsset)

        if (liveGateway.sendPresence(payload)) {
            lastSent = SentFrame(activity, largeAsset, smallAsset)
            recentSendTimestamps.addLast(System.currentTimeMillis())
            _connection.value = PresenceConnection.LIVE
        } else {
            _connection.value = PresenceConnection.RETRYING
        }
    }

    private fun shouldSend(activity: PresenceActivityPayload, previous: SentFrame?): Boolean {
        if (previous == null || !activity.looksLike(previous.activity)) return true
        val missingAsset = (activity.largeImageUrl != null && previous.largeAsset == null) ||
            (activity.smallImageUrl != null && previous.smallAsset == null)
        val now = System.currentTimeMillis()
        if (missingAsset && now - lastAssetRetryMs > ASSET_RETRY_MS) {
            lastAssetRetryMs = now
            refusedUrls.clear()
            return true
        }
        return false
    }

    private suspend fun enforceBurstLimit(refreshSeconds: Int) {
        val now = System.currentTimeMillis()
        while (recentSendTimestamps.isNotEmpty() && now - recentSendTimestamps.first() > BURST_WINDOW_MS) {
            recentSendTimestamps.removeFirst()
        }
        val waitMs = if (recentSendTimestamps.size >= BURST_LIMIT) {
            BURST_WINDOW_MS - (now - recentSendTimestamps.first()) + 100L
        } else {
            val minGap = refreshSeconds.coerceAtLeast(3) * 1000L
            val last = recentSendTimestamps.lastOrNull() ?: 0L
            (last + minGap - now).coerceAtLeast(0L)
        }
        if (waitMs > 0L) delay(waitMs)
    }

    private suspend fun ensureConnectedGateway(): DiscordGatewayClient? = gatewayLock.withLock {
        gateway?.takeIf { it.isReady }?.let { return@withLock it }

        val now = System.currentTimeMillis()
        if (now < nextConnectAtMs) return@withLock null

        val (authHeader, _) = auth.currentAuthHeader() ?: return@withLock null
        _connection.value = if (connectFailures == 0) PresenceConnection.CONNECTING else PresenceConnection.RETRYING

        lateinit var client: DiscordGatewayClient
        client = DiscordGatewayClient(
            http = http,
            identifyToken = authHeader,
            onClosed = { code -> handleGatewayClosed(client, code, authHeader) },
        )
        val connected = try {
            client.connect()
        } catch (e: CancellationException) {
            client.close()
            throw e
        }
        return if (connected) {
            connectFailures = 0
            nextConnectAtMs = 0L
            gateway = client
            client
        } else {
            connectFailures++
            nextConnectAtMs = System.currentTimeMillis() + currentBackoffMs()
            _connection.value = PresenceConnection.RETRYING
            null
        }
    }

    private fun handleGatewayClosed(closed: DiscordGatewayClient, code: Int, authHeader: String) {
        applicationScope.launch(Dispatchers.IO) {
            val wasActive = gatewayLock.withLock {
                (gateway === closed).also { if (it) gateway = null }
            }
            if (!wasActive) return@launch
            lastSent = null
            if (code == DiscordGatewayClient.CLOSE_AUTH_FAILED) {
                auth.renew(authHeader)
            }
            connectFailures++
            val backoff = currentBackoffMs()
            nextConnectAtMs = System.currentTimeMillis() + backoff
            _connection.value = PresenceConnection.RETRYING
            delay(backoff)
            nudge()
        }
    }

    private suspend fun clearAndDisconnect() {
        lastSent = null
        val activeGateway = gatewayLock.withLock {
            gateway.also { gateway = null }
        } ?: return
        activeGateway.sendPresence(null)
        activeGateway.close()
    }

    private suspend fun resolveExternalAssets(
        activity: PresenceActivityPayload,
        clientId: String?,
        authHeader: String,
    ): Pair<String?, String?> {
        if (clientId.isNullOrBlank()) return null to null
        val candidates = listOfNotNull(activity.largeImageUrl, activity.smallImageUrl)
            .filter(NowPlayingVideo::isPublicHttpUrl)
            .distinct()
        val missing = candidates.filter { url ->
            url !in refusedUrls && synchronized(assetCache) { url !in assetCache }
        }
        if (missing.isNotEmpty()) {
            registerExternalAssets(clientId, missing, authHeader)
        }
        val resolvedLarge = activity.largeImageUrl?.let { synchronized(assetCache) { assetCache[it] } }
        val resolvedSmall = activity.smallImageUrl?.let { synchronized(assetCache) { assetCache[it] } }
        return resolvedLarge to resolvedSmall
    }

    private suspend fun registerExternalAssets(
        clientId: String,
        urls: List<String>,
        authHeader: String,
        retriedAfterRefresh: Boolean = false,
    ) {
        val body = JsonObject().apply {
            add("urls", JsonArray().apply { urls.forEach { add(it) } })
        }
        val reply = try {
            http.postJson("/applications/$clientId/external-assets", authHeader, body.toString())
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return
        }

        if (reply.code == 401 && !retriedAfterRefresh) {
            val refreshed = auth.renew(authHeader) ?: return
            registerExternalAssets(clientId, urls, "Bearer $refreshed", retriedAfterRefresh = true)
            return
        }
        if (!reply.ok) {
            // If a batch failed (e.g. Discord rejected one custom host), retry individually so valid images still appear
            if (urls.size > 1) {
                urls.forEach { singleUrl ->
                    registerExternalAssets(clientId, listOf(singleUrl), authHeader, retriedAfterRefresh = true)
                }
            }
            return
        }

        val registered = runCatching { JsonParser.parseString(reply.body).asJsonArray }.getOrNull() ?: return
        synchronized(assetCache) {
            urls.forEachIndexed { idx, originalUrl ->
                val path = registered.optObjectAt(idx)?.optString("external_asset_path")
                if (!path.isNullOrBlank()) {
                    assetCache[originalUrl] = "mp:$path"
                } else {
                    refusedUrls.add(originalUrl)
                }
            }
        }
    }

    private fun currentBackoffMs(): Long = BACKOFF_MS[(connectFailures - 1).coerceIn(0, BACKOFF_MS.lastIndex)]

    companion object {
        private const val PREFS_NAME = "krypton_discord_presence_prefs"
        private const val KEY_SETTINGS_JSON = "presence_settings_json"
        private const val SETTINGS_SETTLE_MS = 600L
        private const val KEEP_PAUSED_MS = 10 * 60_000L
        private const val ASSET_RETRY_MS = 60_000L
        private const val BURST_LIMIT = 5
        private const val BURST_WINDOW_MS = 20_000L
        private val BACKOFF_MS = longArrayOf(2_000L, 5_000L, 15_000L, 30_000L, 60_000L)
    }
}
