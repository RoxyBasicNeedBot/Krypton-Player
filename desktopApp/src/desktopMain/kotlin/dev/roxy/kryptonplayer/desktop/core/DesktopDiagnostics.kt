package dev.roxy.kryptonplayer.desktop.core

import dev.roxy.kryptonplayer.core.agni.AgniCoreEngine
import dev.roxy.kryptonplayer.desktop.DesktopBuildConfig
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.regex.Pattern
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class DesktopDiagnosticEvent(
    val timestamp: String,
    val category: String,
    val level: String,
    val message: String,
)

/**
 * Rolling ring-buffer diagnostics collector and sanitizer for Krypton Player Desktop.
 */
class DesktopDiagnostics(
    private val logsDir: File = DesktopPaths.logsDir,
) {
    private val lock = Any()
    private val ringBuffer = ArrayDeque<DesktopDiagnosticEvent>(MAX_EVENTS)
    private val timeFormat = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
    }

    private val _events = MutableStateFlow<List<DesktopDiagnosticEvent>>(emptyList())
    val events: StateFlow<List<DesktopDiagnosticEvent>> = _events.asStateFlow()

    fun log(category: String, level: String, message: String) {
        val cleanCategory = category.trim().ifBlank { "CORE" }
        val cleanLevel = level.trim().ifBlank { "INFO" }
        val sanitizedMessage = sanitize(message).trim()
        if (sanitizedMessage.isEmpty()) return

        val entry = DesktopDiagnosticEvent(
            timestamp = timeFormat.get()?.format(Date()).orEmpty(),
            category = cleanCategory,
            level = cleanLevel,
            message = sanitizedMessage,
        )

        synchronized(lock) {
            if (ringBuffer.size >= MAX_EVENTS) {
                ringBuffer.removeFirst()
            }
            ringBuffer.addLast(entry)
            _events.value = ringBuffer.toList()
        }
    }

    fun recentEvents(): List<DesktopDiagnosticEvent> = synchronized(lock) { ringBuffer.toList() }

    fun clear() {
        synchronized(lock) {
            ringBuffer.clear()
            _events.value = emptyList()
        }
        log("SYS", "INFO", "Diagnostics ring buffer cleared")
    }

    fun sanitize(line: String): String {
        if (line.isBlank()) return line
        var result = AgniCoreEngine.sanitizeLog(line)
        result = AUTHORIZATION_HEADER_PATTERN.matcher(result).replaceAll("$1[REDACTED]")
        result = SENSITIVE_HEADERS_PATTERN.matcher(result).replaceAll("$1[REDACTED]")
        result = BEARER_TOKEN_PATTERN.matcher(result).replaceAll("$1[REDACTED_BEARER_TOKEN]")
        result = GITHUB_CLASSIC_TOKEN_PATTERN.matcher(result).replaceAll("[REDACTED_GITHUB_TOKEN]")
        result = GITHUB_PAT_PATTERN.matcher(result).replaceAll("[REDACTED_GITHUB_TOKEN]")
        result = GOOGLE_API_KEY_PATTERN.matcher(result).replaceAll("[REDACTED_API_KEY]")
        result = TELEGRAM_BOT_TOKEN_PATTERN.matcher(result).replaceAll("bot[REDACTED_BOT_TOKEN]")
        result = BASIC_AUTH_URL_PATTERN.matcher(result).replaceAll("$1[REDACTED_CREDS]@")
        result = SENSITIVE_QUERY_PARAMS_PATTERN.matcher(result).replaceAll("$1[REDACTED]")
        result = SENSITIVE_JSON_KEYS_PATTERN.matcher(result).replaceAll("$1[REDACTED]$3")
        result = TELEGRAM_AUTH_HASH_PATTERN.matcher(result).replaceAll("$1=[REDACTED]")
        result = EMAIL_PATTERN.matcher(result).replaceAll("[REDACTED_EMAIL]")
        return result
    }

    fun sanitizeAll(content: String): String =
        content.lineSequence().map(::sanitize).joinToString("\n")

    fun buildAdvancedDumpReport(
        playbackState: DesktopPlaybackSnapshot?,
        tdlibStats: TdlibDiagnosticsSnapshot?,
    ): String {
        val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        val runtime = Runtime.getRuntime()
        val cpuCores = runtime.availableProcessors()
        val maxHeapMb = runtime.maxMemory() / (1024L * 1024L)
        val totalHeapMb = runtime.totalMemory() / (1024L * 1024L)
        val freeHeapMb = runtime.freeMemory() / (1024L * 1024L)
        val usedHeapMb = (totalHeapMb - freeHeapMb).coerceAtLeast(0L)
        val freeStorageMb = runCatching { DesktopPaths.rootDir.usableSpace / (1024L * 1024L) }.getOrDefault(-1L)
        val osName = System.getProperty("os.name") ?: "Windows"
        val osVersion = System.getProperty("os.version") ?: "unknown"
        val osArch = System.getProperty("os.arch") ?: "amd64"
        val javaVersion = System.getProperty("java.version") ?: "unknown"
        val nativeDir = DesktopPaths.resolveBundledNativeDir()?.absolutePath ?: "not-found"
        val snapshotLogs = recentEvents()

        val rawReport = buildString {
            appendLine("=================================================================")
            appendLine("             KRYPTON PLAYER ADVANCED DUMP LOG                    ")
            appendLine("=================================================================")
            appendLine("Generated At: $timestamp")
            appendLine()

            appendLine("----------------- SYSTEM, JVM & STORAGE -------------------------")
            appendLine("App Name: Krypton Player Desktop")
            appendLine("Version: ${DesktopBuildConfig.APP_VERSION_NAME} (${DesktopBuildConfig.APP_VERSION_CODE})")
            appendLine("OS=Windows | System: $osName $osVersion ($osArch)")
            appendLine("Java Runtime: $javaVersion | Agni Native Active: ${AgniCoreEngine.isNativeActive()} (v${AgniCoreEngine.version()})")
            appendLine("CPU Cores: $cpuCores")
            appendLine("JVM Memory: ${usedHeapMb}MB used / ${totalHeapMb}MB allocated (Max Heap: ${maxHeapMb}MB)")
            appendLine("Storage Root: ${DesktopPaths.rootDir.absolutePath}")
            appendLine("Free Storage: ${freeStorageMb}MB")
            appendLine("Bundled Native Dir: $nativeDir")
            appendLine()

            appendLine("----------- MPV PLAYER, VIDEO/AUDIO & RENDER DIAGNOSTICS --------")
            if (playbackState == null) {
                appendLine("MPV Engine: Not initialized")
            } else {
                val stateLabel = when {
                    !playbackState.isAvailable -> "UNAVAILABLE"
                    playbackState.error != null -> "ERROR"
                    playbackState.isLoading -> "LOADING"
                    playbackState.isBuffering -> "BUFFERING"
                    playbackState.isPlaying -> "PLAYING"
                    playbackState.isEnded -> "ENDED"
                    else -> "IDLE"
                }
                appendLine("MPV Available: ${playbackState.isAvailable} (Initialized: ${playbackState.isInitialized})")
                if (!playbackState.loadError.isNullOrBlank()) {
                    appendLine("MPV Load Error: ${playbackState.loadError}")
                }
                appendLine("Active Media: ${playbackState.currentTitle.ifBlank { "None" }}")
                appendLine("URI: ${playbackState.currentUri.ifBlank { "none" }}")
                appendLine("Playback State: $stateLabel (isPlaying=${playbackState.isPlaying}, paused=${playbackState.isPaused}, coreIdle=${playbackState.isCoreIdle})")
                appendLine("Position / Duration: ${playbackState.positionMs / 1000}s / ${playbackState.durationMs / 1000}s")
                appendLine("Demuxer Cache: ${"%.2f".format(Locale.US, playbackState.demuxerCacheSecs)}s | Speed: ${playbackState.speed}x | Repeat: ${playbackState.repeatMode}")
                appendLine("Video Format: ${playbackState.videoCodec ?: "unknown"} (${playbackState.videoWidth}x${playbackState.videoHeight} @ ${playbackState.containerFps}fps, aspect=${"%.2f".format(Locale.US, playbackState.videoAspectRatio)})")
                appendLine("Decoder (hwdec): ${playbackState.hwdecCurrent ?: "none"} | Video Bitrate: ${playbackState.videoBitrate}")
                appendLine("Audio Output: ${playbackState.audioCodec ?: "unknown"} | Volume: ${playbackState.volumePercent.toInt()}% (muted=${playbackState.isMuted}) | Bitrate: ${playbackState.audioBitrate}")
                appendLine("Shaders / Filters: Anime4K=${playbackState.anime4kMode.name}, SkipSilence=${playbackState.skipSilenceEnabled}, SubDelay=${playbackState.subtitleDelayMs}ms")
                appendLine("Tracks: video=${playbackState.videoTracks.size}, audio=${playbackState.audioTracks.size}, sub=${playbackState.subtitleTracks.size}")
                if (!playbackState.error.isNullOrBlank()) {
                    appendLine("Last Playback Error: ${playbackState.error}")
                }
            }
            appendLine()

            appendLine("------------- TDLIB / TELEGRAM SESSION DIAGNOSTICS --------------")
            if (tdlibStats == null) {
                appendLine("TDLib Status: Not initialized")
            } else {
                appendLine("Status: ${tdlibStats.status}")
                appendLine("Native DLL Loaded: ${tdlibStats.nativeLoaded} (${tdlibStats.nativeDllPath ?: "none"})")
                appendLine("Ready: ${tdlibStats.isReady} | Credentials Configured: ${tdlibStats.credentialsConfigured}")
                appendLine("Session ID: ${tdlibStats.sessionId} (${tdlibStats.sessionMode})")
                appendLine("Cached Files: ${tdlibStats.cachedFilesCount} | Resolved Chats: ${tdlibStats.resolvedChatsCount} | Active Leases: ${tdlibStats.activeLeasesCount}")
                appendLine("Streaming Status: ${tdlibStats.streamingStatus}")
                if (tdlibStats.activeFileName.isNotBlank()) {
                    appendLine("Active Stream: ${tdlibStats.activeFileName} (${tdlibStats.activeFileDownloadedBytes}/${tdlibStats.activeFileTotalBytes} bytes)")
                }
                if (tdlibStats.lastError.isNotBlank()) {
                    appendLine("Last TDLib Error: ${tdlibStats.lastError}")
                }
            }
            appendLine()

            appendLine("------------------- RECENT SANITIZED LOGS (${snapshotLogs.size}) -----------------")
            if (snapshotLogs.isEmpty()) {
                appendLine("(No recent diagnostic events recorded)")
            } else {
                snapshotLogs.forEach { ev ->
                    appendLine("[${ev.timestamp}] [${ev.level}/${ev.category}] ${ev.message}")
                }
            }
            appendLine("====================== END OF DUMP LOG ==========================")
        }

        return sanitizeAll(rawReport)
    }

    fun exportDumpReportToLogsDir(
        playbackState: DesktopPlaybackSnapshot?,
        tdlibStats: TdlibDiagnosticsSnapshot?,
    ): File {
        logsDir.mkdirs()
        logsDir.listFiles()
            ?.filter { it.isFile && it.name.startsWith("krypton-dump-") && it.name.endsWith(".txt") }
            ?.sortedByDescending { it.lastModified() }
            ?.drop(MAX_EXPORTED_FILES - 1)
            ?.forEach { oldFile -> runCatching { oldFile.delete() } }

        val timestamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val outFile = File(logsDir, "krypton-dump-$timestamp.txt")
        val content = buildAdvancedDumpReport(playbackState, tdlibStats)
        DesktopPaths.writeTextAtomically(outFile, content)
        return outFile
    }

    private companion object {
        const val MAX_EVENTS = 200
        const val MAX_EXPORTED_FILES = 10

        val BEARER_TOKEN_PATTERN: Pattern = Pattern.compile(
            """(?i)(Bearer\s+)[A-Za-z0-9._~+/-]+=*""",
        )
        val TELEGRAM_BOT_TOKEN_PATTERN: Pattern = Pattern.compile(
            """bot[0-9]{8,11}:[a-zA-Z0-9_-]{35}""",
        )
        val SENSITIVE_QUERY_PARAMS_PATTERN: Pattern = Pattern.compile(
            """(?i)([?&](?:token|auth|key|secret|apiKey|api_key|access_token|refresh_token|password|signature|sig)=)([^&\s"'>]+)""",
        )
        val SENSITIVE_JSON_KEYS_PATTERN: Pattern = Pattern.compile(
            """(?i)("(?:token|password|secret|apiKey|api_key|access_token|auth_token|client_secret|approval_token|bot_token)"\s*:\s*")([^"]+)(")""",
        )
        val AUTHORIZATION_HEADER_PATTERN: Pattern = Pattern.compile(
            """(?i)(Authorization:\s*)([^\r\n]+)""",
        )
        val SENSITIVE_HEADERS_PATTERN: Pattern = Pattern.compile(
            """(?i)\b((?:(?:Set-)?Cookie|X-Agni-Builder-Token|X-Arch-Client-Key|X-Approval-Token|X-Api-Key|Api-Key|Client-Key):\s*)([^\r\n]+)""",
        )
        val GITHUB_CLASSIC_TOKEN_PATTERN: Pattern = Pattern.compile(
            """\bgh[pousr]_[A-Za-z0-9]{20,}\b""",
        )
        val GITHUB_PAT_PATTERN: Pattern = Pattern.compile(
            """\bgithub_pat_[A-Za-z0-9_]{20,}\b""",
        )
        val GOOGLE_API_KEY_PATTERN: Pattern = Pattern.compile(
            """\bAIza[0-9A-Za-z_-]{35}\b""",
        )
        val BASIC_AUTH_URL_PATTERN: Pattern = Pattern.compile(
            """([a-zA-Z][a-zA-Z0-9+.-]*://)([^/\s:@]+:[^/\s@]+@)""",
        )
        val EMAIL_PATTERN: Pattern = Pattern.compile(
            """\b[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\.[A-Za-z]{2,}\b""",
        )
        val TELEGRAM_AUTH_HASH_PATTERN: Pattern = Pattern.compile(
            """(?i)(auth_key_id|session_key|secret_key|api_hash)=([a-zA-Z0-9_-]{16,})""",
        )
    }
}
