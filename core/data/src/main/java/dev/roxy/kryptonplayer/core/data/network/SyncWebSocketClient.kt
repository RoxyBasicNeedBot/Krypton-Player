package dev.roxy.kryptonplayer.core.data.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.util.Log
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.roxy.kryptonplayer.core.data.network.models.SyncEvent
import dev.roxy.kryptonplayer.core.data.network.models.SyncMember
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.random.Random

/**
 * Zero-cost Cloudflare Durable Objects WebSocket client for Krypton Watch Party.
 *
 * Cost, speed & privacy guarantees:
 * - Derives `wss://` dynamically from [NetworkConfig.WATCH_PARTY_WS_URL] (no hardcoded Render dyno).
 * - Reuses the injected shared [OkHttpClient] connection/thread pools.
 * - Sends plain `"ping"` text frames answered by Cloudflare's `setWebSocketAutoResponse("ping", "pong")`
 *   so hibernated rooms stay asleep and incur zero compute duration when idle.
 * - Detects half-open mobile NAT drops (Android 11 / cellular), guards against stale-socket races,
 *   fires an NTP best-of-3 clock sync burst on connect, and reconnects instantly on network recovery.
 * - Never puts raw Telegram tokens in the WebSocket URL or logcat.
 */
@Singleton
class SyncWebSocketClient @Inject constructor(
    @ApplicationContext private val context: Context,
    private val sharedOkHttpClient: OkHttpClient,
) {

    companion object {
        private const val TAG = "SyncWebSocket"
        private const val KEEPALIVE_INTERVAL_MS = 25_000L
        private const val STALE_SOCKET_TIMEOUT_MS = 55_000L
        private const val MAX_RECONNECT_ATTEMPTS = 10
        private const val INITIAL_RECONNECT_DELAY_MS = 1_000L
        private const val MAX_RECONNECT_DELAY_MS = 15_000L
    }

    private val gson = Gson()
    private val wsScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val wsClient: OkHttpClient by lazy {
        sharedOkHttpClient.newBuilder()
            .pingInterval(0, TimeUnit.SECONDS) // Use text "ping" for Cloudflare auto-response hibernation
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .build()
    }

    @Volatile
    private var webSocket: WebSocket? = null
    private var keepaliveJob: Job? = null
    private var reconnectJob: Job? = null
    private var clockBurstJob: Job? = null
    private val lastInboundAtMs = AtomicLong(0L)
    private val socketGeneration = AtomicLong(0L)
    private var networkCallbackRegistered = false
    private val connectivityManager: ConnectivityManager? by lazy {
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    }

    @Volatile
    private var intentionalClose = false
    @Volatile
    private var reconnectAttempts = 0
    @Volatile
    private var activeRoomId: String? = null
    @Volatile
    private var activeUsername: String = "Guest"
    @Volatile
    private var activeClientId: String = ""

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            if (!intentionalClose && activeRoomId != null && !_isConnected.value && webSocket == null) {
                Log.d(TAG, "Network restored; reconnecting Watch Party immediately")
                reconnectAttempts = 0
                reconnectJob?.cancel()
                wsScope.launch {
                    val roomId = activeRoomId ?: return@launch
                    if (!intentionalClose && !_isConnected.value && webSocket == null) {
                        openSocket(roomId, activeUsername, activeClientId)
                    }
                }
            }
        }
    }

    private val _syncEvents = MutableSharedFlow<SyncEvent>(extraBufferCapacity = 64)
    val syncEvents: SharedFlow<SyncEvent> = _syncEvents.asSharedFlow()

    private val _isConnected = MutableStateFlow(false)
    val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

    fun connect(roomId: String, username: String, clientId: String) {
        val cleanRoom = roomId.trim().uppercase()
        val cleanUser = username.trim().ifBlank { "Guest" }.take(48)
        val cleanClientId = clientId.trim().ifBlank { "anon" }.take(64)

        disconnectInternal(resetTarget = true)
        intentionalClose = false
        reconnectAttempts = 0
        activeRoomId = cleanRoom
        activeUsername = cleanUser
        activeClientId = cleanClientId
        openSocket(cleanRoom, cleanUser, cleanClientId)
        registerNetworkCallback()
    }

    fun reconnectIfNeeded() {
        val roomId = activeRoomId ?: return
        if (intentionalClose || _isConnected.value) return
        if (hasValidatedNetwork()) {
            reconnectAttempts = 0
        }
        reconnectJob?.cancel()
        openSocket(roomId, activeUsername, activeClientId)
    }

    private fun hasValidatedNetwork(): Boolean = runCatching {
        val cm = connectivityManager ?: return@runCatching true
        val net = cm.activeNetwork ?: return@runCatching false
        val caps = cm.getNetworkCapabilities(net) ?: return@runCatching false
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }.getOrDefault(true)

    private fun registerNetworkCallback() {
        if (networkCallbackRegistered) return
        runCatching {
            connectivityManager?.registerDefaultNetworkCallback(networkCallback)
            networkCallbackRegistered = true
        }
    }

    private fun unregisterNetworkCallback() {
        if (!networkCallbackRegistered) return
        runCatching {
            connectivityManager?.unregisterNetworkCallback(networkCallback)
        }
        networkCallbackRegistered = false
    }

    private fun openSocket(roomId: String, username: String, clientId: String) {
        val gen = socketGeneration.incrementAndGet()
        val previous = webSocket
        webSocket = null
        previous?.cancel()

        val wsBase = NetworkConfig.WATCH_PARTY_WS_URL
        val url = Uri.parse("$wsBase/ws/sync/$roomId").buildUpon()
            .appendQueryParameter("username", username)
            .appendQueryParameter("client_id", clientId)
            .build()
            .toString()

        Log.d(TAG, "Connecting to room $roomId at $wsBase")

        val request = Request.Builder()
            .url(url)
            .build()

        webSocket = wsClient.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(ws: WebSocket, response: Response) {
                if (socketGeneration.get() != gen) {
                    ws.close(1000, "Superseded")
                    return
                }
                Log.d(TAG, "WebSocket connected to room $roomId")
                lastInboundAtMs.set(System.currentTimeMillis())
                _isConnected.value = true
                reconnectAttempts = 0
                startClockSyncBurst(ws, gen)
                startKeepalive(ws, gen)
            }

            override fun onMessage(ws: WebSocket, text: String) {
                if (socketGeneration.get() != gen) return
                lastInboundAtMs.set(System.currentTimeMillis())
                if (text == "pong") return
                try {
                    val json = JsonParser.parseString(text).asJsonObject
                    val event = parseEvent(json)
                    if (event != null) {
                        if (event is SyncEvent.RoomClosed) {
                            intentionalClose = true
                            unregisterNetworkCallback()
                        }
                        _syncEvents.tryEmit(event)
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Error parsing WS message: ${e.message}")
                }
            }

            override fun onClosing(ws: WebSocket, code: Int, reason: String) {
                if (socketGeneration.get() != gen) return
                _isConnected.value = false
                stopKeepalive()
                ws.close(1000, null)
            }

            override fun onClosed(ws: WebSocket, code: Int, reason: String) {
                if (socketGeneration.get() != gen) return
                webSocket = null
                _isConnected.value = false
                stopKeepalive()
                if (!intentionalClose) {
                    scheduleReconnect()
                } else {
                    _syncEvents.tryEmit(SyncEvent.Disconnected)
                }
            }

            override fun onFailure(ws: WebSocket, t: Throwable, response: Response?) {
                if (socketGeneration.get() != gen) return
                Log.w(TAG, "WebSocket failure for room $roomId: ${t.message}")
                webSocket = null
                _isConnected.value = false
                stopKeepalive()
                if (!intentionalClose && response?.code != 404 && response?.code != 409) {
                    scheduleReconnect()
                } else {
                    _syncEvents.tryEmit(SyncEvent.Disconnected)
                }
            }
        })
    }

    private fun startClockSyncBurst(socket: WebSocket, gen: Long) {
        clockBurstJob?.cancel()
        clockBurstJob = wsScope.launch {
            sendClockPing()
            delay(250L)
            if (socketGeneration.get() == gen && webSocket === socket && _isConnected.value) sendClockPing()
            delay(400L)
            if (socketGeneration.get() == gen && webSocket === socket && _isConnected.value) sendClockPing()
        }
    }

    private fun startKeepalive(socket: WebSocket, gen: Long) {
        stopKeepalive()
        keepaliveJob = wsScope.launch {
            while (_isConnected.value && socketGeneration.get() == gen) {
                delay(KEEPALIVE_INTERVAL_MS)
                if (!_isConnected.value || socketGeneration.get() != gen) break
                val idleMs = System.currentTimeMillis() - lastInboundAtMs.get()
                if (idleMs > STALE_SOCKET_TIMEOUT_MS) {
                    Log.w(TAG, "Half-open Watch Party socket detected (idle=${idleMs}ms); forcing reconnect")
                    socketGeneration.incrementAndGet()
                    webSocket = null
                    _isConnected.value = false
                    runCatching { socket.cancel() }
                    if (!intentionalClose) {
                        scheduleReconnect()
                    }
                    break
                }
                // Plain text "ping" hits Cloudflare Durable Object auto-response without waking it.
                runCatching { socket.send("ping") }
            }
        }
    }

    private fun stopKeepalive() {
        keepaliveJob?.cancel()
        keepaliveJob = null
        clockBurstJob?.cancel()
        clockBurstJob = null
    }

    private fun scheduleReconnect() {
        val roomId = activeRoomId ?: return
        if (reconnectAttempts >= MAX_RECONNECT_ATTEMPTS) {
            _syncEvents.tryEmit(SyncEvent.Disconnected)
            return
        }
        val attempt = ++reconnectAttempts
        val exp = (attempt - 1).coerceAtMost(4)
        val baseDelay = (INITIAL_RECONNECT_DELAY_MS * (1L shl exp)).coerceAtMost(MAX_RECONNECT_DELAY_MS)
        val jitterMs = Random.nextLong(0L, 450L)
        val delayMs = if (hasValidatedNetwork()) baseDelay + jitterMs else (baseDelay + 1_500L + jitterMs).coerceAtMost(MAX_RECONNECT_DELAY_MS)
        reconnectJob?.cancel()
        reconnectJob = wsScope.launch {
            delay(delayMs)
            if (!intentionalClose && activeRoomId == roomId && !_isConnected.value) {
                Log.d(TAG, "Reconnecting to room $roomId (attempt $attempt/$MAX_RECONNECT_ATTEMPTS)")
                openSocket(roomId, activeUsername, activeClientId)
            }
        }
    }

    private fun parseMembers(json: JsonObject): List<SyncMember> {
        return json.getAsJsonArray("members")?.mapNotNull { elem ->
            runCatching {
                val m = elem.asJsonObject
                SyncMember(
                    userId = m.get("user_id")?.asInt ?: 0,
                    username = m.get("username")?.asString ?: "Guest",
                    isHost = m.get("is_host")?.asBoolean ?: false,
                )
            }.getOrNull()
        } ?: emptyList()
    }

    private fun parseEvent(json: JsonObject): SyncEvent? {
        val serverTime = json.get("server_time")?.asLong ?: 0L
        val clientSentAt = json.get("client_sent_at")?.asLong ?: 0L
        val seq = json.get("seq")?.asLong ?: 0L
        return when (json.get("type")?.asString) {
            "room_info" -> SyncEvent.RoomInfo(
                roomId = json.get("room_id")?.asString ?: "",
                fileId = json.get("file_id")?.asString ?: "",
                hostUsername = json.get("host_username")?.asString ?: "",
                members = parseMembers(json),
                memberCount = json.get("member_count")?.asInt ?: 0,
                hostControlOnly = json.get("host_control_only")?.asBoolean ?: false,
                sourceType = json.get("source_type")?.asString ?: "tdlib",
                lastPositionMs = json.get("last_position_ms")?.asLong ?: 0L,
                lastState = json.get("last_state")?.asString ?: "pause",
                lastStateServerTime = json.get("last_state_server_time")?.asLong ?: 0L,
                serverTime = serverTime,
                seq = seq,
                videoName = json.get("video_name")?.asString ?: "",
                hasStarted = json.get("has_started")?.asBoolean
                    ?: ((json.get("last_state")?.asString == "play") || ((json.get("last_position_ms")?.asLong ?: 0L) > 0L)),
            )
            "play" -> SyncEvent.Play(
                positionMs = json.get("position_ms")?.asLong ?: 0L,
                fromUser = json.get("from_user")?.asString ?: "",
                serverTime = serverTime,
                clientSentAt = clientSentAt,
                seq = seq,
            )
            "pause" -> SyncEvent.Pause(
                positionMs = json.get("position_ms")?.asLong ?: 0L,
                fromUser = json.get("from_user")?.asString ?: "",
                serverTime = serverTime,
                clientSentAt = clientSentAt,
                seq = seq,
            )
            "seek" -> SyncEvent.Seek(
                positionMs = json.get("position_ms")?.asLong ?: 0L,
                fromUser = json.get("from_user")?.asString ?: "",
                serverTime = serverTime,
                clientSentAt = clientSentAt,
                seq = seq,
            )
            "sync_position" -> SyncEvent.SyncPosition(
                positionMs = json.get("position_ms")?.asLong ?: 0L,
                isPlaying = json.get("is_playing")?.asBoolean ?: true,
                fromUser = json.get("from_user")?.asString ?: "",
                serverTime = serverTime,
                clientSentAt = clientSentAt,
                seq = seq,
            )
            "pong_clock" -> SyncEvent.PongClock(
                clientSentAt = clientSentAt,
                serverTime = serverTime,
            )
            "user_joined" -> SyncEvent.UserJoined(
                username = json.get("username")?.asString ?: "",
                memberCount = json.get("member_count")?.asInt ?: 0,
                members = parseMembers(json),
            )
            "user_left" -> SyncEvent.UserLeft(
                username = json.get("username")?.asString ?: "",
                memberCount = json.get("member_count")?.asInt ?: 0,
                members = parseMembers(json),
            )
            "chat" -> SyncEvent.Chat(
                message = json.get("message")?.asString ?: "",
                fromUser = json.get("from_user")?.asString ?: "",
                timestamp = json.get("timestamp")?.asString ?: "",
                fromUserId = json.get("user_id")?.asInt ?: 0,
                isHost = json.get("is_host")?.asBoolean ?: false,
                serverTime = serverTime,
            )
            "error" -> SyncEvent.Error(
                message = json.get("message")?.asString ?: "Unknown error",
            )
            "room_closed" -> SyncEvent.RoomClosed
            else -> null
        }
    }

    fun sendClockPing() {
        sendJson(mapOf("type" to "ping_clock", "client_sent_at" to System.currentTimeMillis()))
    }

    fun sendRequestSync() {
        sendJson(mapOf("type" to "request_sync", "client_sent_at" to System.currentTimeMillis()))
    }

    fun sendPlay(positionMs: Long) {
        sendJson(mapOf("type" to "play", "position_ms" to positionMs, "client_sent_at" to System.currentTimeMillis()))
    }

    fun sendPause(positionMs: Long) {
        sendJson(mapOf("type" to "pause", "position_ms" to positionMs, "client_sent_at" to System.currentTimeMillis()))
    }

    fun sendSeek(positionMs: Long) {
        sendJson(mapOf("type" to "seek", "position_ms" to positionMs, "client_sent_at" to System.currentTimeMillis()))
    }

    fun sendChat(message: String) {
        sendJson(mapOf("type" to "chat", "message" to message.take(240)))
    }

    fun sendSyncPosition(positionMs: Long, isPlaying: Boolean) {
        sendJson(
            mapOf(
                "type" to "sync_position",
                "position_ms" to positionMs,
                "is_playing" to isPlaying,
                "client_sent_at" to System.currentTimeMillis(),
            ),
        )
    }

    private fun sendJson(data: Map<String, Any>) {
        val socket = webSocket ?: return
        val json = gson.toJson(data)
        runCatching { socket.send(json) }
    }

    fun disconnect() {
        disconnectInternal(resetTarget = true)
    }

    private fun disconnectInternal(resetTarget: Boolean) {
        intentionalClose = true
        socketGeneration.incrementAndGet()
        stopKeepalive()
        reconnectJob?.cancel()
        reconnectJob = null
        if (resetTarget) {
            unregisterNetworkCallback()
            activeRoomId = null
            reconnectAttempts = 0
        }
        _isConnected.value = false
        val closingSocket = webSocket
        webSocket = null
        closingSocket?.close(1000, "User disconnected")
    }
}
