package dev.roxy.kryptonplayer.core.data.network

import dev.roxy.kryptonplayer.core.common.AppDiagnosticsHub
import dev.roxy.kryptonplayer.core.data.reporting.LogSanitizer
import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException

/**
 * OkHttp interceptor that records sanitized HTTP request timings, status codes,
 * error payloads, and network exceptions into [AppDiagnosticsHub] so Dump Logs
 * capture every API call and failure across all subsystems.
 */
class ApiDiagnosticInterceptor(
    private val channelTag: String = "HTTP",
    private val isFailover: Boolean = false,
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val sanitizedUrl = LogSanitizer.sanitize(request.url.toString())
        val method = request.method
        val startNs = System.nanoTime()

        return try {
            val response = chain.proceed(request)
            val durationMs = (System.nanoTime() - startNs) / 1_000_000L
            val contentLength = response.body?.contentLength() ?: -1L

            if (response.isSuccessful) {
                AppDiagnosticsHub.recordApiCall(
                    method = "$channelTag/$method",
                    url = sanitizedUrl,
                    statusCode = response.code,
                    durationMs = durationMs,
                    bytesCount = contentLength,
                    isFailover = isFailover,
                )
            } else {
                val contentType = response.header("Content-Type").orEmpty().lowercase()
                val shouldPeekText = contentType.isBlank() ||
                    contentType.contains("json") ||
                    contentType.contains("text") ||
                    contentType.contains("xml") ||
                    contentType.contains("html")
                val snippet = if (shouldPeekText) {
                    runCatching { response.peekBody(1024).string() }.getOrNull()
                } else {
                    null
                }
                AppDiagnosticsHub.recordApiCall(
                    method = "$channelTag/$method",
                    url = sanitizedUrl,
                    statusCode = response.code,
                    durationMs = durationMs,
                    bytesCount = contentLength,
                    errorMessage = response.message.ifBlank { "HTTP ${response.code}" },
                    responseSnippet = snippet,
                    isFailover = isFailover,
                )
            }
            response
        } catch (ioe: IOException) {
            if (chain.call().isCanceled() || ioe.message.equals("Canceled", ignoreCase = true)) {
                throw ioe
            }
            val durationMs = (System.nanoTime() - startNs) / 1_000_000L
            AppDiagnosticsHub.recordApiCall(
                method = "$channelTag/$method",
                url = sanitizedUrl,
                statusCode = 0,
                durationMs = durationMs,
                errorMessage = "${ioe.javaClass.simpleName}: ${ioe.message ?: "Network failure"}",
                isFailover = isFailover,
            )
            throw ioe
        } catch (t: Throwable) {
            val durationMs = (System.nanoTime() - startNs) / 1_000_000L
            AppDiagnosticsHub.recordApiCall(
                method = "$channelTag/$method",
                url = sanitizedUrl,
                statusCode = 0,
                durationMs = durationMs,
                errorMessage = "${t.javaClass.simpleName}: ${t.message ?: "Unexpected failure"}",
                isFailover = isFailover,
            )
            throw t
        }
    }
}
