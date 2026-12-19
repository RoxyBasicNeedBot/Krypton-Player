package dev.roxy.kryptonplayer.core.data.discord

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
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
import kotlinx.coroutines.flow.distinctUntilChanged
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
 * Deduplicates routine playback ticks so WebSocket handshakes and asset uploads are never
 * cancelled mid-flight, and exposes zero-secret live diagnostics for troubleshooting.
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

    private val _diagnostics = MutableStateFlow(PresenceDiagnostics())
    val diagnostics: StateFlow<PresenceDiagnostics> = _diagnostics.asStateFlow()

    private val nudges = MutableStateFlow(0)
    private val testPresence = MutableStateFlow<NowPlayingVideo?>(null)
    private val gatewayLock = Mutex()
    private val sendRateLock = Any()

    private var gateway: DiscordGatewayClient? = null
    private var playbackObserverJob: Job? = null
    private var testClearJob: Job? = null

    @Volatile
    private var connectFailures = 0

    @Volatile
    private var nextConnectAtMs = 0L

    @Volatile
    private var bypassMinIntervalOnce = false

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
        onReady = {
            if (gateway?.isReady == true) nudge()
        },
        onStatus = { status ->
            _diagnostics.update { current ->
                if (current.thumbnailStatus == status) current else current.copy(thumbnailStatus = status)
            }
        },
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
        syncIdentityDiagnostics()
        applicationScope.launch(Dispatchers.IO) {
            combine(
                auth.signedIn,
                auth.authMode,
                auth.grantedScopes,
                _settings,
            ) { signedIn, mode, scopes, _ ->
                Triple(signedIn, mode, scopes)
            }.collect { (signedIn, mode, scopes) ->
                val clientId = auth.effectiveClientId()
                val hasScope = scopes
                    ?.split(Regex("\\s+"))
                    ?.any { it == DiscordAuthManager.SOCIAL_PRESENCE_SCOPE } == true
                _diagnostics.update {
                    it.copy(
                        clientIdConfigured = clientId.isNotBlank(),
                        clientIdMasked = PresenceDiagnostics.maskClientId(clientId),
                        authMode = if (signedIn) mode else null,
                        grantedScopes = if (signedIn) scopes else null,
                        hasSocialPresenceScope = signedIn && hasScope,
                    )
                }
            }
        }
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
                    val summary = if (video == null) {
                        "None"
                    } else {
                        val playLabel = if (video.isPlaying) "Playing" else "Paused"
                        PresenceDiagnostics.sanitizeText("${video.title} • $playLabel • ${video.sourceLabel}", maxLen = 96)
                    }
                    _diagnostics.update { current ->
                        if (current.playbackSeen == summary) current else current.copy(playbackSeen = summary)
                    }
                }
        }
    }

    fun updateSettings(transform: PresenceSettings.() -> PresenceSettings) {
        val previous = _settings.value
        val updated = previous.transform()
        _settings.value = updated
        prefs.edit().putString(KEY_SETTINGS_JSON, updated.toJsonString()).apply()
        if (updated.customClientId != auth.effectiveClientId() && updated.customClientId.isNotBlank()) {
            auth.updateCustomClientId(updated.customClientId)
        }
        if (!previous.enabled && updated.enabled) {
            connectFailures = 0
            nextConnectAtMs = 0L
        }
        syncIdentityDiagnostics()
        nudge()
    }

    fun nudge() {
        if (nextConnectAtMs == Long.MAX_VALUE) nextConnectAtMs = 0L
        nudges.update { it + 1 }
    }

    /**
     * Forces an immediate fresh presence sync (or sends a 20-second test card when nothing is playing)
     * so users can verify Discord Rich Presence directly from the settings screen.
     */
    fun sendTestPresence(): String {
        if (!auth.signedIn.value) {
            _diagnostics.update { it.copy(lastError = "Sign in with Discord first") }
            return "Sign in with Discord first."
        }
        if (!_settings.value.enabled) {
            _diagnostics.update { it.copy(lastError = "Enable Rich Presence toggle first") }
            return "Turn on Enable rich presence first."
        }
        connectFailures = 0
        nextConnectAtMs = 0L
        lastSent = null
        bypassMinIntervalOnce = true
        refusedUrls.clear()
        _diagnostics.update { it.copy(lastError = null, lastAssetStatus = "Sending…") }

        val activeVideo = _nowPlaying.value
        return if (activeVideo != null && (activeVideo.isPlaying || !_settings.value.clearOnPause)) {
            testClearJob?.cancel()
            testPresence.value = null
            nudge()
            "Sending live playback status…"
        } else {
            val now = System.currentTimeMillis()
            val sample = NowPlayingVideo.SamplePreview.copy(
                mediaId = "krypton-rpc-test-$now",
                title = "Krypton Player RPC Test",
                subtitle = "Live connection verified",
                isPlaying = true,
                positionMs = 0L,
                durationMs = TEST_PRESENCE_MS,
                readAtMs = now,
                sourceLabel = "Discord Diagnostics",
            )
            testPresence.value = sample
            testClearJob?.cancel()
            testClearJob = applicationScope.launch(Dispatchers.IO) {
                delay(TEST_PRESENCE_MS)
                if (testPresence.value?.mediaId == sample.mediaId) {
                    testPresence.value = null
                }
            }
            nudge()
            "Sending 20s test status to Discord…"
        }
    }

    private fun syncIdentityDiagnostics() {
        val clientId = auth.effectiveClientId()
        val signedIn = auth.signedIn.value
        val mode = if (signedIn) auth.authMode.value else null
        val scopes = if (signedIn) auth.grantedScopes.value else null
        _diagnostics.update {
            it.copy(
                clientIdConfigured = clientId.isNotBlank(),
                clientIdMasked = PresenceDiagnostics.maskClientId(clientId),
                authMode = mode,
                grantedScopes = scopes,
                hasSocialPresenceScope = signedIn && auth.hasSocialPresenceScope,
            )
        }
    }

    private suspend fun followPresenceLifecycle() {
        val stablePlayback = _nowPlaying.distinctUntilChanged { old, new ->
            when {
                old == null && new == null -> true
                old == null || new == null -> false
                else -> old.isSamePresenceMoment(new)
            }
        }

        combine(
            auth.signedIn,
            _settings.debounce(SETTINGS_SETTLE_MS),
        ) { signedIn, currentSettings ->
            signedIn to currentSettings
        }.flatMapLatest { (signedIn, currentSettings) ->
            if (!signedIn || !currentSettings.enabled) {
                testClearJob?.cancel()
                testPresence.value = null
                flowOf(LifecycleTick(active = false, settings = currentSettings, video = null))
            } else {
                combine(stablePlayback, testPresence, nudges) { video, testVideo, _ ->
                    val chosen = when {
                        video != null && (video.isPlaying || !currentSettings.clearOnPause) -> video
                        else -> testVideo
                    }
                    LifecycleTick(active = true, settings = currentSettings, video = chosen)
                }
            }
        }.collectLatest { tick ->
            when {
                !tick.active -> {
                    clearAndDisconnect()
                    _connection.value = PresenceConnection.OFF
                    _diagnostics.update {
                        it.copy(
                            gatewayState = "Disconnected",
                            lastAssetStatus = "Idle",
                        )
                    }
                }
                tick.video == null -> {
                    clearAndDisconnect()
                    _connection.value = PresenceConnection.IDLE
                    _diagnostics.update {
                        it.copy(
                            gatewayState = "Idle (waiting for playback)",
                            lastAssetStatus = "Idle",
                        )
                    }
                }
                else -> maintainPresence(tick.video, tick.settings)
            }
        }
    }

    private data class LifecycleTick(
        val active: Boolean,
        val settings: PresenceSettings,
        val video: NowPlayingVideo?,
    )

    private suspend fun maintainPresence(video: NowPlayingVideo, currentSettings: PresenceSettings) {
        if (!video.isPlaying) {
            val now = System.currentTimeMillis()
            val remaining = KEEP_PAUSED_MS - (now - video.readAtMs)
            if (remaining <= 0L) {
                clearAndDisconnect()
                _connection.value = PresenceConnection.IDLE
                return
            }
            dispatchActivity(buildActivityWithThumbnails(video, currentSettings, now), currentSettings)
            delay(remaining)
            clearAndDisconnect()
            _connection.value = PresenceConnection.IDLE
            return
        }

        while (true) {
            val now = System.currentTimeMillis()
            dispatchActivity(buildActivityWithThumbnails(video, currentSettings, now), currentSettings)
            delay(currentSettings.refreshSeconds.coerceIn(3, 60) * 1000L)
        }
    }

    private fun buildActivityWithThumbnails(
        video: NowPlayingVideo,
        currentSettings: PresenceSettings,
        nowMs: Long,
    ): PresenceActivityPayload {
        val usesUploader = currentSettings.largeImage == PresenceImage.ARTWORK ||
            currentSettings.smallImage == PresenceImage.ARTWORK ||
            currentSettings.largeImage == PresenceImage.CUSTOM ||
            currentSettings.smallImage == PresenceImage.CUSTOM
        if (!usesUploader) {
            _diagnostics.update { current ->
                if (current.thumbnailStatus == "n/a") current else current.copy(thumbnailStatus = "n/a")
            }
        }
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

    private suspend fun dispatchActivity(activity: PresenceActivityPayload, currentSettings: PresenceSettings) {
        if (!shouldSend(activity, lastSent)) return

        enforceBurstLimit(currentSettings.refreshSeconds)
        val liveGateway = ensureConnectedGateway() ?: return
        val (authHeader, _) = auth.currentAuthHeader() ?: run {
            _diagnostics.update {
                it.copy(
                    gatewayState = "Auth missing (sign in again)",
                    lastError = "No active auth token",
                )
            }
            return
        }
        val clientId = auth.effectiveClientId().ifBlank { null }
        val (largeAsset, smallAsset, assetStatus) = resolveExternalAssets(
            activity = activity,
            settings = currentSettings,
            clientId = clientId,
            authHeader = authHeader,
        )
        val payload = activity.toGatewayJson(clientId, largeAsset, smallAsset)
        val accepted = liveGateway.sendPresence(payload)
        val now = System.currentTimeMillis()
        if (accepted) {
            lastSent = SentFrame(activity, largeAsset, smallAsset)
            synchronized(sendRateLock) {
                recentSendTimestamps.addLast(now)
            }
            _connection.value = PresenceConnection.LIVE
            _diagnostics.update {
                it.copy(
                    gatewayState = "READY",
                    lastSentAtMs = now,
                    lastSendAccepted = true,
                    lastAssetStatus = assetStatus,
                    lastError = if (it.hasMissingSocialScopeWarning) {
                        "Missing sdk.social_layer_presence scope"
                    } else {
                        null
                    },
                )
            }
        } else {
            _connection.value = PresenceConnection.RETRYING
            _diagnostics.update {
                it.copy(
                    lastSentAtMs = now,
                    lastSendAccepted = false,
                    lastAssetStatus = assetStatus,
                    lastError = "Gateway rejected presence frame (socket not ready)",
                )
            }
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
        val bypassGap = bypassMinIntervalOnce
        bypassMinIntervalOnce = false
        val waitMs = synchronized(sendRateLock) {
            val now = System.currentTimeMillis()
            while (recentSendTimestamps.isNotEmpty() && now - recentSendTimestamps.first() > BURST_WINDOW_MS) {
                recentSendTimestamps.removeFirst()
            }
            if (recentSendTimestamps.size >= BURST_LIMIT) {
                (BURST_WINDOW_MS - (now - recentSendTimestamps.first()) + 100L).coerceAtLeast(0L)
            } else if (bypassGap) {
                0L
            } else {
                val minGap = refreshSeconds.coerceAtLeast(3) * 1000L
                val last = recentSendTimestamps.lastOrNull() ?: 0L
                (last + minGap - now).coerceAtLeast(0L)
            }
        }
        if (waitMs > 0L) delay(waitMs)
    }

    private suspend fun ensureConnectedGateway(): DiscordGatewayClient? = gatewayLock.withLock {
        gateway?.takeIf { it.isReady }?.let { return@withLock it }

        val now = System.currentTimeMillis()
        if (nextConnectAtMs == Long.MAX_VALUE && isNetworkAvailable()) {
            nextConnectAtMs = 0L
        }
        if (now < nextConnectAtMs) return@withLock null

        if (!isNetworkAvailable()) {
            nextConnectAtMs = Long.MAX_VALUE
            _connection.value = PresenceConnection.RETRYING
            _diagnostics.update {
                it.copy(
                    gatewayState = "Offline (no internet)",
                    lastError = "No active internet connection",
                )
            }
            return@withLock null
        }

        val (authHeader, _) = auth.currentAuthHeader() ?: run {
            _diagnostics.update {
                it.copy(
                    gatewayState = "Auth missing (sign in again)",
                    lastError = "Token expired or missing",
                )
            }
            return@withLock null
        }
        _connection.value = if (connectFailures == 0) PresenceConnection.CONNECTING else PresenceConnection.RETRYING
        _diagnostics.update { it.copy(gatewayState = "Connecting…") }

        var opened: DiscordGatewayClient? = null
        val client = DiscordGatewayClient(
            http = http,
            identifyToken = authHeader,
            onClosed = { code, reason -> opened?.let { handleGatewayClosed(it, code, reason, authHeader) } },
        )
        opened = client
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
            _diagnostics.update { it.copy(gatewayState = "READY", lastError = null) }
            client
        } else {
            val code = client.lastCloseCode
            val reason = DiscordGatewayClient.humanReasonForClose(code, client.lastCloseReason)
            if (code == DiscordGatewayClient.CLOSE_AUTH_FAILED) {
                val renewed = runCatching { auth.renew(authHeader) }.getOrNull()
                if (renewed == null) {
                    _diagnostics.update {
                        it.copy(
                            gatewayState = "Closed $code: $reason",
                            lastError = "Discord rejected token (4004). Please sign in again.",
                        )
                    }
                    return@withLock null
                }
            }
            connectFailures++
            val backoff = currentBackoffMs()
            nextConnectAtMs = System.currentTimeMillis() + backoff
            _connection.value = PresenceConnection.RETRYING
            _diagnostics.update {
                it.copy(
                    gatewayState = "Closed $code: $reason",
                    lastError = PresenceDiagnostics.sanitizeText("Gateway $code: $reason"),
                )
            }
            null
        }
    }

    private fun handleGatewayClosed(
        closed: DiscordGatewayClient,
        code: Int,
        reason: String,
        authHeader: String,
    ) {
        applicationScope.launch(Dispatchers.IO) {
            val wasActive = gatewayLock.withLock {
                (gateway === closed).also { if (it) gateway = null }
            }
            if (!wasActive) return@launch
            lastSent = null
            val readableReason = DiscordGatewayClient.humanReasonForClose(code, reason)
            if (code == DiscordGatewayClient.CLOSE_AUTH_FAILED) {
                val renewed = runCatching { auth.renew(authHeader) }.getOrNull()
                if (renewed == null) {
                    _diagnostics.update {
                        it.copy(
                            gatewayState = "Closed $code: $readableReason",
                            lastError = "Discord rejected token (4004). Please sign in again.",
                        )
                    }
                    return@launch
                }
            }
            connectFailures++
            val backoff = currentBackoffMs()
            nextConnectAtMs = System.currentTimeMillis() + backoff
            _connection.value = PresenceConnection.RETRYING
            _diagnostics.update {
                it.copy(
                    gatewayState = "Closed $code: $readableReason",
                    lastError = PresenceDiagnostics.sanitizeText("Gateway $code: $readableReason"),
                )
            }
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

    private data class AssetResolution(
        val largeAsset: String?,
        val smallAsset: String?,
        val statusSummary: String,
    )

    private suspend fun resolveExternalAssets(
        activity: PresenceActivityPayload,
        settings: PresenceSettings,
        clientId: String?,
        authHeader: String,
    ): AssetResolution {
        if (clientId.isNullOrBlank()) {
            return AssetResolution(null, null, "no client ID (images skipped)")
        }
        val candidates = listOfNotNull(activity.largeImageUrl, activity.smallImageUrl)
            .filter(NowPlayingVideo::isPublicHttpUrl)
            .distinct()
        var lastHttpNote: String? = null
        val missing = candidates.filter { url ->
            url !in refusedUrls && synchronized(assetCache) { url !in assetCache }
        }
        if (missing.isNotEmpty()) {
            lastHttpNote = registerExternalAssets(clientId, missing, authHeader)
        }
        var resolvedLarge = activity.largeImageUrl?.let { synchronized(assetCache) { assetCache[it] } }
        var usedFallbackLogo = false
        if (resolvedLarge == null &&
            settings.largeImage != PresenceImage.OFF &&
            activity.largeImageUrl != PresenceFormatter.LOGO_URL
        ) {
            val logoUrl = PresenceFormatter.LOGO_URL
            if (logoUrl !in refusedUrls && synchronized(assetCache) { logoUrl !in assetCache }) {
                val logoNote = registerExternalAssets(clientId, listOf(logoUrl), authHeader)
                if (lastHttpNote == null) lastHttpNote = logoNote
            }
            resolvedLarge = synchronized(assetCache) { assetCache[logoUrl] }
            usedFallbackLogo = resolvedLarge != null
        }
        val resolvedSmall = activity.smallImageUrl?.let { synchronized(assetCache) { assetCache[it] } }

        val largeLabel = when {
            settings.largeImage == PresenceImage.OFF -> "off"
            usedFallbackLogo -> "fallback logo"
            resolvedLarge != null -> "ok"
            activity.largeImageUrl != null && activity.largeImageUrl in refusedUrls -> "refused"
            lastHttpNote != null -> lastHttpNote
            else -> "pending"
        }
        val smallLabel = when {
            settings.smallImage == PresenceImage.OFF || activity.smallImageUrl == null -> "off"
            resolvedSmall != null -> "ok"
            activity.smallImageUrl in refusedUrls -> "refused"
            else -> "pending"
        }
        return AssetResolution(
            largeAsset = resolvedLarge,
            smallAsset = resolvedSmall,
            statusSummary = "large: $largeLabel, small: $smallLabel",
        )
    }

    private suspend fun registerExternalAssets(
        clientId: String,
        urls: List<String>,
        authHeader: String,
        retriedAfterRefresh: Boolean = false,
    ): String? {
        val body = JsonObject().apply {
            add("urls", JsonArray().apply { urls.forEach { add(it) } })
        }
        val reply = try {
            http.postJson("/applications/$clientId/external-assets", authHeader, body.toString())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return PresenceDiagnostics.sanitizeText(e.javaClass.simpleName, maxLen = 28)
        }

        if (reply.code == 401 && !retriedAfterRefresh) {
            val refreshed = auth.renew(authHeader) ?: return "HTTP 401"
            return registerExternalAssets(clientId, urls, "Bearer $refreshed", retriedAfterRefresh = true)
        }
        if (reply.code == 403) {
            _diagnostics.update { it.copy(lastError = "External assets forbidden (HTTP 403) — check app/scope") }
            return "HTTP 403"
        }
        if (reply.code == 429) {
            _diagnostics.update { it.copy(lastError = "Discord rate limit on assets (HTTP 429)") }
            return "HTTP 429"
        }
        if (!reply.ok) {
            // Only retry individually on 4xx client rejections (e.g. one blocked host), never on 429/5xx.
            if (urls.size > 1 && reply.code in 400..499) {
                var lastSingle: String? = null
                urls.forEach { singleUrl ->
                    lastSingle = registerExternalAssets(clientId, listOf(singleUrl), authHeader, retriedAfterRefresh = true)
                }
                return lastSingle
            }
            if (urls.size == 1 && reply.code in 400..499) {
                refusedUrls.add(urls.first())
            }
            return "HTTP ${reply.code}"
        }

        val registered = runCatching { JsonParser.parseString(reply.body).asJsonArray }.getOrNull()
            ?: return "invalid json"
        val byUrl = HashMap<String, String>()
        for (i in 0 until registered.size()) {
            val item = registered.optObjectAt(i) ?: continue
            val itemUrl = item.optString("url")
            val path = item.optString("external_asset_path")
            if (!itemUrl.isNullOrBlank() && !path.isNullOrBlank()) {
                byUrl[itemUrl] = path
            }
        }
        synchronized(assetCache) {
            urls.forEachIndexed { idx, originalUrl ->
                val path = byUrl[originalUrl] ?: registered.optObjectAt(idx)?.optString("external_asset_path")
                if (!path.isNullOrBlank()) {
                    assetCache[originalUrl] = "mp:$path"
                } else {
                    refusedUrls.add(originalUrl)
                }
            }
        }
        return null
    }

    private fun isNetworkAvailable(): Boolean {
        val cm = runCatching { context.getSystemService(ConnectivityManager::class.java) }.getOrNull()
            ?: return true
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun currentBackoffMs(): Long = BACKOFF_MS[(connectFailures - 1).coerceIn(0, BACKOFF_MS.lastIndex)]

    companion object {
        private const val PREFS_NAME = "krypton_discord_presence_prefs"
        private const val KEY_SETTINGS_JSON = "presence_settings_json"
        private const val SETTINGS_SETTLE_MS = 600L
        private const val KEEP_PAUSED_MS = 10 * 60_000L
        private const val TEST_PRESENCE_MS = 20_000L
        private const val ASSET_RETRY_MS = 60_000L
        private const val BURST_LIMIT = 5
        private const val BURST_WINDOW_MS = 20_000L
        private val BACKOFF_MS = longArrayOf(2_000L, 5_000L, 15_000L, 30_000L, 60_000L)
    }
}
