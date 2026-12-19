package dev.roxy.kryptonplayer.core.data.discord

import com.google.gson.JsonArray
import com.google.gson.JsonNull
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.random.Random

/** Single WebSocket session with Discord's v9 Gateway supporting Social SDK Rich Presence frames. */
internal class DiscordGatewayClient(
    private val http: DiscordHttpClient,
    private val identifyToken: String,
    private val onClosed: (code: Int) -> Unit,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val readySignal = CompletableDeferred<Unit>()
    private val closed = AtomicBoolean(false)

    @Volatile
    private var webSocket: WebSocket? = null

    @Volatile
    private var lastSequence: Long? = null

    @Volatile
    private var heartbeatAcked = true

    private var heartbeatJob: Job? = null

    val isReady: Boolean
        get() = readySignal.isCompleted && !closed.get()

    suspend fun connect(): Boolean {
        webSocket = http.openGatewaySocket(Listener())
        val ok = try {
            withTimeoutOrNull(READY_TIMEOUT_MS) { readySignal.await() } != null
        } catch (_: Exception) {
            false
        }
        if (!ok) close(code = CLOSE_TIMEOUT)
        return ok
    }

    fun sendPresence(activityJson: JsonObject?): Boolean {
        if (!isReady) return false
        val data = JsonObject().apply {
            add("since", JsonNull.INSTANCE)
            add(
                "activities",
                JsonArray().apply {
                    if (activityJson != null) add(activityJson)
                },
            )
            addProperty("status", "online")
            addProperty("afk", false)
        }
        return sendFrame(OP_PRESENCE_UPDATE, data)
    }

    fun close(code: Int = 1000) {
        if (!closed.compareAndSet(false, true)) return
        readySignal.completeExceptionally(IOException("Discord gateway closed ($code)"))
        heartbeatJob?.cancel()
        runCatching { webSocket?.close(1000, null) }
        webSocket = null
        scope.cancel()
        onClosed(code)
    }

    private fun sendFrame(op: Int, data: com.google.gson.JsonElement): Boolean {
        val frame = JsonObject().apply {
            addProperty("op", op)
            add("d", data)
        }
        return webSocket?.send(frame.toString()) == true
    }

    private fun onMessage(raw: String) {
        val message = runCatching { JsonParser.parseString(raw).asJsonObject }.getOrNull() ?: return
        message.get("s")?.takeIf { !it.isJsonNull }?.let { seq ->
            runCatching { lastSequence = seq.asLong }
        }
        when (message.optInt("op")) {
            OP_HELLO -> {
                val intervalMs = message.optObject("d")
                    ?.get("heartbeat_interval")
                    ?.takeIf { !it.isJsonNull }
                    ?.asLong
                    ?: DEFAULT_HEARTBEAT_MS
                startHeartbeat(intervalMs)
                sendIdentify()
            }
            OP_HEARTBEAT_ACK -> heartbeatAcked = true
            OP_HEARTBEAT -> sendHeartbeat()
            OP_RECONNECT, OP_INVALID_SESSION -> close(code = CLOSE_RECONNECT)
            OP_DISPATCH -> if (message.optString("t") == "READY") {
                readySignal.complete(Unit)
            }
        }
    }

    private fun sendIdentify() {
        val properties = JsonObject().apply {
            addProperty("os", "Android")
            addProperty("browser", "Krypton Player")
            addProperty("device", "Android")
        }
        val payload = JsonObject().apply {
            addProperty("token", identifyToken)
            addProperty("capabilities", CAPABILITIES)
            addProperty("intents", INTENTS)
            add("properties", properties)
        }
        sendFrame(OP_IDENTIFY, payload)
    }

    private fun startHeartbeat(intervalMs: Long) {
        heartbeatJob?.cancel()
        heartbeatJob = scope.launch {
            delay((intervalMs * Random.nextDouble()).toLong())
            while (isActive) {
                if (!heartbeatAcked) {
                    close(code = CLOSE_ZOMBIE)
                    return@launch
                }
                sendHeartbeat()
                delay(intervalMs)
            }
        }
    }

    private fun sendHeartbeat() {
        heartbeatAcked = false
        val seqElement: com.google.gson.JsonElement =
            lastSequence?.let { com.google.gson.JsonPrimitive(it) } ?: JsonNull.INSTANCE
        sendFrame(OP_HEARTBEAT, seqElement)
    }

    private inner class Listener : WebSocketListener() {
        override fun onMessage(webSocket: WebSocket, text: String) {
            onMessage(text)
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            close(code)
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
            close(code)
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            close(code = response?.code ?: CLOSE_FAILURE)
        }
    }

    companion object {
        const val CLOSE_AUTH_FAILED = 4004
        private const val CLOSE_RECONNECT = 4000
        private const val CLOSE_ZOMBIE = 4008
        private const val CLOSE_TIMEOUT = 4009
        private const val CLOSE_FAILURE = 4010

        private const val OP_DISPATCH = 0
        private const val OP_HEARTBEAT = 1
        private const val OP_IDENTIFY = 2
        private const val OP_PRESENCE_UPDATE = 3
        private const val OP_RECONNECT = 7
        private const val OP_INVALID_SESSION = 9
        private const val OP_HELLO = 10
        private const val OP_HEARTBEAT_ACK = 11

        // Exact Discord Social SDK capability & intent bitmasks required for OAuth2 Rich Presence
        private const val CAPABILITIES = (1 shl 4) or (1 shl 5) or (1 shl 12) or (1 shl 16)
        private const val INTENTS = (1 shl 12) or (1 shl 18) or (1 shl 19) or (1 shl 22) or
            (1 shl 27) or (1 shl 28) or (1 shl 29)
        private const val DEFAULT_HEARTBEAT_MS = 41_250L
        private const val READY_TIMEOUT_MS = 20_000L
    }
}
