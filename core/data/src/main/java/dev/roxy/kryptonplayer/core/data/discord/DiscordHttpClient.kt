package dev.roxy.kryptonplayer.core.data.discord

import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Isolated OkHttp transport dedicated solely to Discord REST & Gateway connections.
 * Never shares app-gateway headers or interceptors.
 */
@Singleton
class DiscordHttpClient @Inject constructor() {

    val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .writeTimeout(25, TimeUnit.SECONDS)
            .pingInterval(30, TimeUnit.SECONDS)
            .build()
    }

    data class Reply(
        val code: Int,
        val body: String,
        val retryAfterSeconds: Double? = null,
    ) {
        val ok: Boolean get() = code in 200..299
    }

    suspend fun get(path: String, authorizationHeader: String): Reply = send(
        Request.Builder()
            .url(API_BASE + path)
            .header("Authorization", authorizationHeader)
            .header("User-Agent", USER_AGENT)
            .build(),
    )

    suspend fun postForm(path: String, fields: Map<String, String>): Reply {
        val body = FormBody.Builder().apply {
            fields.forEach { (k, v) -> add(k, v) }
        }.build()
        return send(
            Request.Builder()
                .url(API_BASE + path)
                .header("User-Agent", USER_AGENT)
                .post(body)
                .build(),
        )
    }

    suspend fun postJson(path: String, authorizationHeader: String, json: String): Reply = send(
        Request.Builder()
            .url(API_BASE + path)
            .header("Authorization", authorizationHeader)
            .header("User-Agent", USER_AGENT)
            .post(json.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build(),
    )

    fun openGatewaySocket(listener: WebSocketListener): WebSocket =
        client.newWebSocket(
            Request.Builder()
                .url(GATEWAY_URL)
                .header("User-Agent", USER_AGENT)
                .build(),
            listener,
        )

    private suspend fun send(request: Request): Reply = client.newCall(request).awaitReply()

    private suspend fun Call.awaitReply(): Reply = suspendCancellableCoroutine { cont ->
        cont.invokeOnCancellation { cancel() }
        enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (!cont.isCancelled) cont.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                response.use { res ->
                    val bodyText = runCatching { res.body?.string().orEmpty() }.getOrDefault("")
                    val retryAfter = res.header("Retry-After")?.toDoubleOrNull()
                    if (cont.isActive) {
                        cont.resume(Reply(code = res.code, body = bodyText, retryAfterSeconds = retryAfter))
                    }
                }
            }
        })
    }

    companion object {
        const val API_BASE = "https://discord.com/api/v10"
        const val GATEWAY_URL = "wss://gateway.discord.gg/?v=10&encoding=json"
        private const val USER_AGENT = "KryptonPlayer-DiscordRPC/1.0 (Android)"
    }
}
