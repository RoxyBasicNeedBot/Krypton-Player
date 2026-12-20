package dev.roxy.kryptonplayer.core.data.network.extractor

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import dev.roxy.kryptonplayer.core.data.network.NetworkConfig

/**
 * Pure-Kotlin request builder and response parser for the Cobalt v10/v11 JSON API
 * served via Krypton Player's configured Cloudflare Worker URL ([NetworkConfig.BASE_URL]).
 * Kept Android-free so parsing is directly unit-testable on the JVM.
 */
object CobaltStreamParser {

    private const val PLACEHOLDER_WORKER = "your-worker.domain.workers.dev"

    fun resolveEndpointUrl(baseUrl: String = NetworkConfig.BASE_URL): String? {
        val trimmed = baseUrl.trim()
        if (trimmed.isBlank() || PLACEHOLDER_WORKER in trimmed) return null
        if (!trimmed.startsWith("https://", true) && !trimmed.startsWith("http://", true)) return null
        return if (trimmed.endsWith("/")) trimmed else "$trimmed/"
    }

    fun buildRequestJson(
        targetUrl: String,
        videoQuality: String = "1080",
    ): String {
        val obj = JsonObject().apply {
            addProperty("url", targetUrl)
            addProperty("videoQuality", videoQuality)
        }
        return obj.toString()
    }

    fun parseResponse(
        jsonBody: String,
        hostKind: StreamHostKind,
        originalUrl: String,
    ): ResolvedStreamResult {
        val root = runCatching { JsonParser.parseString(jsonBody).asJsonObject }.getOrNull()
            ?: return ResolvedStreamResult(
                originalUrl = originalUrl,
                hostKind = hostKind,
                hostDisplayName = hostKind.displayName,
                diagnosticMessage = "Cloudflare Cobalt API returned an invalid response",
            )

        val status = root.get("status")?.takeIf { it.isJsonPrimitive }?.asString?.lowercase().orEmpty()
        return when (status) {
            "tunnel", "redirect" -> {
                val url = root.get("url")?.takeIf { it.isJsonPrimitive }?.asString
                    ?.takeIf { it.startsWith("http://", true) || it.startsWith("https://", true) }
                    ?: return ResolvedStreamResult(
                        originalUrl = originalUrl,
                        hostKind = hostKind,
                        hostDisplayName = hostKind.displayName,
                        diagnosticMessage = "Cloudflare Cobalt API returned an empty stream URL",
                    )
                val filename = root.get("filename")?.takeIf { it.isJsonPrimitive }?.asString
                val isHls = ".m3u8" in url.lowercase()
                val isDash = ".mpd" in url.lowercase()
                ResolvedStreamResult(
                    originalUrl = originalUrl,
                    hostKind = hostKind,
                    hostDisplayName = hostKind.displayName,
                    title = filename?.substringBeforeLast('.')?.takeIf { it.isNotBlank() },
                    sources = listOf(
                        ResolvedStreamSource(
                            url = url,
                            label = if (status == "tunnel") "${hostKind.displayName} (Cobalt Tunnel)" else "${hostKind.displayName} (Direct)",
                            qualityLabel = when {
                                isHls -> "HLS"
                                isDash -> "DASH"
                                else -> "1080p"
                            },
                            isHls = isHls,
                            isDash = isDash,
                        ),
                    ),
                )
            }
            "picker" -> {
                val picker = root.getAsJsonArray("picker")
                val sources = picker?.mapIndexedNotNull { idx, elem ->
                    if (!elem.isJsonObject) return@mapIndexedNotNull null
                    val item = elem.asJsonObject
                    val type = item.get("type")?.takeIf { it.isJsonPrimitive }?.asString?.lowercase().orEmpty()
                    if (type == "photo" || type == "image") return@mapIndexedNotNull null
                    val url = item.get("url")?.takeIf { it.isJsonPrimitive }?.asString
                        ?.takeIf { it.startsWith("http://", true) || it.startsWith("https://", true) }
                        ?: return@mapIndexedNotNull null
                    val isHls = ".m3u8" in url.lowercase()
                    ResolvedStreamSource(
                        url = url,
                        label = "${hostKind.displayName} Clip ${idx + 1}",
                        qualityLabel = if (isHls) "HLS" else "MP4",
                        isHls = isHls,
                    )
                }.orEmpty()
                if (sources.isEmpty()) {
                    ResolvedStreamResult(
                        originalUrl = originalUrl,
                        hostKind = hostKind,
                        hostDisplayName = hostKind.displayName,
                        diagnosticMessage = "No playable video item found in ${hostKind.displayName} post",
                    )
                } else {
                    val thumb = picker?.firstOrNull { it.isJsonObject }?.asJsonObject
                        ?.get("thumb")?.takeIf { it.isJsonPrimitive }?.asString
                    ResolvedStreamResult(
                        originalUrl = originalUrl,
                        hostKind = hostKind,
                        hostDisplayName = hostKind.displayName,
                        thumbnailUrl = thumb,
                        sources = sources,
                    )
                }
            }
            "error" -> {
                val code = root.getAsJsonObject("error")
                    ?.get("code")?.takeIf { it.isJsonPrimitive }?.asString
                    ?: "unknown_error"
                ResolvedStreamResult(
                    originalUrl = originalUrl,
                    hostKind = hostKind,
                    hostDisplayName = hostKind.displayName,
                    diagnosticMessage = "Cobalt API error ($code) for ${hostKind.displayName}",
                )
            }
            else -> ResolvedStreamResult(
                originalUrl = originalUrl,
                hostKind = hostKind,
                hostDisplayName = hostKind.displayName,
                diagnosticMessage = "Unsupported Cobalt API status: ${status.ifBlank { "missing" }}",
            )
        }
    }
}
