package dev.roxy.kryptonplayer.core.data.reporting

import dev.roxy.kryptonplayer.core.common.AppDiagnosticsHub
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentLinkedQueue

/**
 * Snapshot of media playback, MPV video output/surface/track state,
 * and TDLib session diagnostics for advanced bug reporting and dump logs.
 */
data class MediaDiagnosticInfo(
    val title: String = "None",
    val uriString: String = "",
    val uriScheme: String = "none",
    val isLocalSource: Boolean = false,
    val localFileSizeFormatted: String = "N/A",
    val mimeType: String = "unknown",
    val videoCodec: String = "Unknown / Direct",
    val videoResolution: String = "N/A",
    val frameRate: Float = 0f,
    val audioCodec: String = "Unknown",
    val audioChannels: Int = 0,
    val audioSampleRate: Int = 0,
    val playbackState: String = "IDLE",
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val lastErrorCodeName: String = "",
    val lastErrorCode: Int = 0,
    val lastErrorMessage: String = "",
    val lastErrorCause: String = "",
    val httpResponseCode: Int = 0,
    val recentEvents: List<String> = emptyList(),
    // MPV Engine & Video/Surface Diagnostics
    val mpvVo: String = "uninitialized",
    val mpvVoConfigured: Boolean = false,
    val mpvHwdecOption: String = "unknown",
    val mpvHwdecCurrent: String = "none",
    val mpvSurfaceAttached: Boolean = false,
    val mpvSurfaceSize: String = "N/A",
    val mpvSelectedVid: String = "auto",
    val mpvSelectedAid: String = "auto",
    val mpvSelectedSid: String = "auto",
    val mpvFirstFrameRendered: Boolean = false,
    val mpvPausedForCache: Boolean = false,
    val mpvDemuxerCacheSecs: Double = 0.0,
    val mpvAudioOnlyAnomaly: String = "",
    val mpvTracksSummary: List<String> = emptyList(),
    val mpvLogs: List<String> = emptyList(),
    // TDLib Session & Streaming Diagnostics
    val tdlibAuthState: String = "Idle",
    val tdlibCredentialsConfigured: Boolean = false,
    val tdlibNativeLoaded: Boolean = true,
    val tdlibSessionId: String = "none",
    val tdlibSessionMode: String = "Not Initialized",
    val tdlibCachedFilesCount: Int = 0,
    val tdlibResolvedChatsCount: Int = 0,
    val tdlibActiveLeasesCount: Int = 0,
    val tdlibStreamingStatus: String = "Idle",
    val tdlibLastError: String = "",
    val tdlibEvents: List<String> = emptyList(),
    // Torrent, Zip & Payload Router Diagnostics
    val packStatus: String = "Idle",
    val packLastError: String = "",
    val packEvents: List<String> = emptyList(),
)

/**
 * Thread-safe collector for media playback engine state, MPV surface/decoder telemetry,
 * TDLib session cache state, and error diagnostics in Krypton Player.
 */
object MediaDiagnosticsTracker {

    private const val MAX_EVENTS = 80
    private const val MAX_TDLIB_EVENTS = 120
    private const val MAX_PACK_EVENTS = 80
    private const val MAX_MPV_LOGS = 100
    private val eventQueue = ConcurrentLinkedQueue<String>()
    private val tdlibEventQueue = ConcurrentLinkedQueue<String>()
    private val packEventQueue = ConcurrentLinkedQueue<String>()
    private val mpvLogQueue = ConcurrentLinkedQueue<String>()
    private val timeFormatter = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
    }

    private fun nowTime(): String = timeFormatter.get()?.format(Date()) ?: ""

    @Volatile
    private var currentTitle: String = "None"

    @Volatile
    private var currentUri: String = ""

    @Volatile
    private var uriScheme: String = "none"

    @Volatile
    private var isLocal: Boolean = false

    @Volatile
    private var localFileSize: String = "N/A"

    @Volatile
    private var mimeType: String = "unknown"

    @Volatile
    private var videoCodec: String = "Hardware / libmpv Decoder"

    @Volatile
    private var videoResolution: String = "N/A"

    @Volatile
    private var frameRate: Float = 0f

    @Volatile
    private var audioCodec: String = "mpv AudioTrack"

    @Volatile
    private var audioChannels: Int = 0

    @Volatile
    private var audioSampleRate: Int = 0

    @Volatile
    private var playbackState: String = "IDLE"

    @Volatile
    private var isPlaying: Boolean = false

    @Volatile
    private var currentPositionMs: Long = 0L

    @Volatile
    private var currentDurationMs: Long = 0L

    @Volatile
    private var lastErrorCodeName: String = ""

    @Volatile
    private var lastErrorCode: Int = 0

    @Volatile
    private var lastErrorMessage: String = ""

    @Volatile
    private var lastErrorCause: String = ""

    @Volatile
    private var httpResponseCode: Int = 0

    @Volatile
    private var mpvVo: String = "uninitialized"

    @Volatile
    private var mpvVoConfigured: Boolean = false

    @Volatile
    private var mpvHwdecOption: String = "unknown"

    @Volatile
    private var mpvHwdecCurrent: String = "none"

    @Volatile
    private var mpvSurfaceAttached: Boolean = false

    @Volatile
    private var mpvSurfaceSize: String = "N/A"

    @Volatile
    private var mpvSelectedVid: String = "auto"

    @Volatile
    private var mpvSelectedAid: String = "auto"

    @Volatile
    private var mpvSelectedSid: String = "auto"

    @Volatile
    private var mpvFirstFrameRendered: Boolean = false

    @Volatile
    private var mpvPausedForCache: Boolean = false

    @Volatile
    private var mpvDemuxerCacheSecs: Double = 0.0

    @Volatile
    private var mpvAudioOnlyAnomaly: String = ""

    @Volatile
    private var mpvTracksSummary: List<String> = emptyList()

    @Volatile
    private var tdlibAuthState: String = "Idle"

    @Volatile
    private var tdlibCredentialsConfigured: Boolean = false

    @Volatile
    private var tdlibNativeLoaded: Boolean = true

    @Volatile
    private var tdlibSessionId: String = "none"

    @Volatile
    private var tdlibSessionMode: String = "Not Initialized"

    @Volatile
    private var tdlibCachedFilesCount: Int = 0

    @Volatile
    private var tdlibResolvedChatsCount: Int = 0

    @Volatile
    private var tdlibActiveLeasesCount: Int = 0

    @Volatile
    private var tdlibStreamingStatus: String = "Idle"

    @Volatile
    private var tdlibLastError: String = ""

    @Volatile
    private var packStatus: String = "Idle"

    @Volatile
    private var packLastError: String = ""

    fun updatePackStatus(status: String, error: String? = null) {
        packStatus = LogSanitizer.sanitize(status)
        if (!error.isNullOrBlank()) {
            packLastError = LogSanitizer.sanitize(error)
            AppDiagnosticsHub.recordError("PackRouter", packLastError, category = "TORRENT")
        } else if (status == "Ready" || status == "Idle") {
            packLastError = ""
        }
    }

    fun recordPackEvent(level: String, tag: String, message: String) {
        val cleanMsg = LogSanitizer.sanitize(message)
        val entry = "[${nowTime()}] [$level/$tag] $cleanMsg"
        packEventQueue.offer(entry)
        while (packEventQueue.size > MAX_PACK_EVENTS) {
            packEventQueue.poll()
        }
        when (level.uppercase(Locale.US)) {
            "ERROR", "FATAL" -> AppDiagnosticsHub.recordError(tag, cleanMsg, category = "TORRENT")
            "WARN" -> AppDiagnosticsHub.recordWarning(tag, cleanMsg, category = "TORRENT")
            else -> AppDiagnosticsHub.recordEvent("TORRENT", tag, cleanMsg)
        }
    }

    fun updateTdlibState(
        authState: String,
        credentialsConfigured: Boolean,
        nativeLoaded: Boolean = tdlibNativeLoaded,
        lastError: String? = null,
    ) {
        tdlibAuthState = authState
        tdlibCredentialsConfigured = credentialsConfigured
        tdlibNativeLoaded = nativeLoaded
        if (lastError != null) {
            tdlibLastError = LogSanitizer.sanitize(lastError)
        } else if (authState == "Ready") {
            tdlibLastError = ""
        }
    }

    fun updateTdlibSessionInfo(
        sessionId: String? = null,
        sessionMode: String? = null,
        cachedFilesCount: Int? = null,
        resolvedChatsCount: Int? = null,
        activeLeasesCount: Int? = null,
    ) {
        if (!sessionId.isNullOrBlank()) tdlibSessionId = sessionId
        if (!sessionMode.isNullOrBlank()) tdlibSessionMode = sessionMode
        if (cachedFilesCount != null) tdlibCachedFilesCount = cachedFilesCount
        if (resolvedChatsCount != null) tdlibResolvedChatsCount = resolvedChatsCount
        if (activeLeasesCount != null) tdlibActiveLeasesCount = activeLeasesCount
    }

    fun updateTdlibStreamStatus(status: String) {
        tdlibStreamingStatus = LogSanitizer.sanitize(status)
    }

    fun recordTdlibFailure(status: String, errorMessage: String) {
        tdlibStreamingStatus = LogSanitizer.sanitize(status)
        if (errorMessage.isNotBlank()) {
            tdlibLastError = LogSanitizer.sanitize(errorMessage)
            AppDiagnosticsHub.recordError("TDLib", "$tdlibStreamingStatus: $tdlibLastError", category = "TDLIB")
        }
    }

    fun recordTdlibEvent(level: String, tag: String, message: String) {
        val cleanMsg = LogSanitizer.sanitize(message)
        val entry = "[${nowTime()}] [$level/$tag] $cleanMsg"
        tdlibEventQueue.offer(entry)
        while (tdlibEventQueue.size > MAX_TDLIB_EVENTS) {
            tdlibEventQueue.poll()
        }
        when (level.uppercase(Locale.US)) {
            "ERROR", "FATAL" -> AppDiagnosticsHub.recordError(tag, cleanMsg, category = "TDLIB")
            "WARN" -> AppDiagnosticsHub.recordWarning(tag, cleanMsg, category = "TDLIB")
            "SUCCESS", "STREAM" -> AppDiagnosticsHub.recordEvent("TDLIB", tag, cleanMsg)
        }
    }

    fun updateMpvEngineState(
        vo: String? = null,
        voConfigured: Boolean? = null,
        hwdecOption: String? = null,
        hwdecCurrent: String? = null,
        surfaceAttached: Boolean? = null,
        surfaceSize: String? = null,
        selectedVid: String? = null,
        selectedAid: String? = null,
        selectedSid: String? = null,
        firstFrameRendered: Boolean? = null,
        pausedForCache: Boolean? = null,
        demuxerCacheSecs: Double? = null,
    ) {
        if (vo != null) mpvVo = vo
        if (voConfigured != null) mpvVoConfigured = voConfigured
        if (hwdecOption != null) mpvHwdecOption = hwdecOption
        if (hwdecCurrent != null) mpvHwdecCurrent = hwdecCurrent
        if (surfaceAttached != null) mpvSurfaceAttached = surfaceAttached
        if (surfaceSize != null) mpvSurfaceSize = surfaceSize
        if (selectedVid != null) mpvSelectedVid = selectedVid
        if (selectedAid != null) mpvSelectedAid = selectedAid
        if (selectedSid != null) mpvSelectedSid = selectedSid
        if (firstFrameRendered != null) mpvFirstFrameRendered = firstFrameRendered
        if (pausedForCache != null) mpvPausedForCache = pausedForCache
        if (demuxerCacheSecs != null) mpvDemuxerCacheSecs = demuxerCacheSecs
    }

    fun updateMpvTracks(tracks: List<String>) {
        mpvTracksSummary = tracks.take(24)
    }

    fun recordAudioOnlyAnomaly(reason: String) {
        mpvAudioOnlyAnomaly = LogSanitizer.sanitize(reason)
        if (reason.isNotBlank()) {
            recordEvent("AUDIO_ONLY_ANOMALY: $mpvAudioOnlyAnomaly")
            AppDiagnosticsHub.recordWarning("MPV", "Audio-only anomaly: $mpvAudioOnlyAnomaly", category = "MPV")
        }
    }

    fun recordMpvLog(levelLabel: String, prefix: String, message: String) {
        val cleanMsg = LogSanitizer.sanitize(message).trim()
        if (cleanMsg.isEmpty()) return
        val entry = "[${nowTime()}] [$levelLabel/$prefix] $cleanMsg"
        mpvLogQueue.offer(entry)
        while (mpvLogQueue.size > MAX_MPV_LOGS) {
            mpvLogQueue.poll()
        }
        when (levelLabel.lowercase(Locale.US)) {
            "fatal", "error" -> AppDiagnosticsHub.recordError("MPV/$prefix", cleanMsg, category = "MPV")
            "warn" -> AppDiagnosticsHub.recordWarning("MPV/$prefix", cleanMsg, category = "MPV")
        }
    }

    fun recordEvent(event: String) {
        val entry = "[${nowTime()}] ${LogSanitizer.sanitize(event)}"
        eventQueue.offer(entry)
        while (eventQueue.size > MAX_EVENTS) {
            eventQueue.poll()
        }
    }

    fun onPlaybackStart(
        title: String,
        uri: String,
        mime: String? = null,
        isLocalFile: Boolean = false,
        fileSizeFormatted: String = "N/A",
    ) {
        currentTitle = title
        currentUri = LogSanitizer.sanitize(uri)
        uriScheme = try {
            android.net.Uri.parse(uri).scheme ?: "unknown"
        } catch (_: Exception) {
            "unknown"
        }
        mimeType = mime ?: "video/*"
        isLocal = isLocalFile
        localFileSize = fileSizeFormatted
        lastErrorCodeName = ""
        lastErrorCode = 0
        lastErrorMessage = ""
        lastErrorCause = ""
        httpResponseCode = 0
        mpvFirstFrameRendered = false
        mpvAudioOnlyAnomaly = ""
        mpvTracksSummary = emptyList()
        videoResolution = "N/A"
        frameRate = 0f
        recordEvent("START: '$title' (Scheme: $uriScheme, Local: $isLocal)")
        AppDiagnosticsHub.recordEvent("MEDIA", "Player", "Start: $currentTitle (scheme=$uriScheme, local=$isLocal)")
    }

    fun onVideoFormatChanged(
        codec: String?,
        width: Int,
        height: Int,
        fps: Float = 0f,
    ) {
        if (!codec.isNullOrBlank()) videoCodec = codec
        if (width > 0 && height > 0) videoResolution = "${width}x${height}"
        if (fps > 0f) frameRate = fps
        recordEvent("VIDEO_FORMAT: codec=$videoCodec, res=$videoResolution, fps=$frameRate")
    }

    fun onAudioFormatChanged(
        codec: String?,
        channels: Int,
        sampleRate: Int,
    ) {
        if (!codec.isNullOrBlank()) audioCodec = codec
        if (channels > 0) audioChannels = channels
        if (sampleRate > 0) audioSampleRate = sampleRate
        recordEvent("AUDIO_FORMAT: codec=$audioCodec, channels=$audioChannels, rate=${audioSampleRate}Hz")
    }

    fun onPlaybackStateChanged(
        state: String,
        playing: Boolean,
        positionMs: Long = 0L,
        durationMs: Long = 0L,
    ) {
        playbackState = state
        isPlaying = playing
        currentPositionMs = positionMs
        currentDurationMs = durationMs
        recordEvent("STATE: $state, isPlaying=$playing, pos=${positionMs / 1000}s/${durationMs / 1000}s")
    }

    fun onPlaybackError(
        errorCodeName: String,
        errorCode: Int,
        message: String?,
        cause: Throwable?,
        httpCode: Int = 0,
    ) {
        lastErrorCodeName = errorCodeName
        this.lastErrorCode = errorCode
        lastErrorMessage = message ?: "Unknown playback error"
        lastErrorCause = cause?.let { "${it.javaClass.simpleName}: ${it.message}" } ?: "None"
        httpResponseCode = httpCode
        recordEvent("ERROR: code=$errorCodeName ($errorCode), http=$httpCode, msg=$lastErrorMessage")
        AppDiagnosticsHub.recordError(
            "Playback",
            "code=$errorCodeName ($errorCode) http=$httpCode msg=$lastErrorMessage",
            cause,
            category = "MEDIA",
        )
    }

    fun getDiagnostics(): MediaDiagnosticInfo {
        return MediaDiagnosticInfo(
            title = currentTitle,
            uriString = currentUri,
            uriScheme = uriScheme,
            isLocalSource = isLocal,
            localFileSizeFormatted = localFileSize,
            mimeType = mimeType,
            videoCodec = videoCodec,
            videoResolution = videoResolution,
            frameRate = frameRate,
            audioCodec = audioCodec,
            audioChannels = audioChannels,
            audioSampleRate = audioSampleRate,
            playbackState = playbackState,
            isPlaying = isPlaying,
            positionMs = currentPositionMs,
            durationMs = currentDurationMs,
            lastErrorCodeName = lastErrorCodeName,
            lastErrorCode = lastErrorCode,
            lastErrorMessage = lastErrorMessage,
            lastErrorCause = lastErrorCause,
            httpResponseCode = httpResponseCode,
            recentEvents = eventQueue.toList(),
            mpvVo = mpvVo,
            mpvVoConfigured = mpvVoConfigured,
            mpvHwdecOption = mpvHwdecOption,
            mpvHwdecCurrent = mpvHwdecCurrent,
            mpvSurfaceAttached = mpvSurfaceAttached,
            mpvSurfaceSize = mpvSurfaceSize,
            mpvSelectedVid = mpvSelectedVid,
            mpvSelectedAid = mpvSelectedAid,
            mpvSelectedSid = mpvSelectedSid,
            mpvFirstFrameRendered = mpvFirstFrameRendered,
            mpvPausedForCache = mpvPausedForCache,
            mpvDemuxerCacheSecs = mpvDemuxerCacheSecs,
            mpvAudioOnlyAnomaly = mpvAudioOnlyAnomaly,
            mpvTracksSummary = mpvTracksSummary,
            mpvLogs = mpvLogQueue.toList(),
            tdlibAuthState = tdlibAuthState,
            tdlibCredentialsConfigured = tdlibCredentialsConfigured,
            tdlibNativeLoaded = tdlibNativeLoaded,
            tdlibSessionId = tdlibSessionId,
            tdlibSessionMode = tdlibSessionMode,
            tdlibCachedFilesCount = tdlibCachedFilesCount,
            tdlibResolvedChatsCount = tdlibResolvedChatsCount,
            tdlibActiveLeasesCount = tdlibActiveLeasesCount,
            tdlibStreamingStatus = tdlibStreamingStatus,
            tdlibLastError = tdlibLastError,
            tdlibEvents = tdlibEventQueue.toList(),
            packStatus = packStatus,
            packLastError = packLastError,
            packEvents = packEventQueue.toList(),
        )
    }

    fun formatDiagnosticsMarkdown(maxEvents: Int = 20): String {
        val info = getDiagnostics()
        return buildString {
            appendLine("- **Active Media**: ${info.title}")
            appendLine("- **Source Type**: ${if (info.isLocalSource) "Local / Offline Media (${info.uriScheme})" else "Online Stream (${info.uriScheme})"}")
            if (info.isLocalSource && info.localFileSizeFormatted != "N/A") {
                appendLine("- **File Size**: ${info.localFileSizeFormatted}")
            }
            appendLine("- **Playback State**: ${info.playbackState} (isPlaying=${info.isPlaying}, pos=${info.positionMs / 1000}s/${info.durationMs / 1000}s, cache=${"%.1f".format(Locale.US, info.mpvDemuxerCacheSecs)}s, pausedForCache=${info.mpvPausedForCache})")
            appendLine("- **MPV Video & Surface**: vo=${info.mpvVo} (configured=${info.mpvVoConfigured}), surfaceAttached=${info.mpvSurfaceAttached} (${info.mpvSurfaceSize}), firstFrame=${info.mpvFirstFrameRendered}, hwdec=${info.mpvHwdecCurrent} [opt=${info.mpvHwdecOption}]")
            appendLine("- **MPV Selected Tracks**: vid=${info.mpvSelectedVid}, aid=${info.mpvSelectedAid}, sid=${info.mpvSelectedSid}")
            appendLine("- **Video Decoder**: ${info.videoCodec} (${info.videoResolution} @ ${info.frameRate}fps)")
            appendLine("- **Audio Output**: ${info.audioCodec} (${info.audioChannels}ch, ${info.audioSampleRate}Hz)")
            if (info.mpvAudioOnlyAnomaly.isNotBlank()) {
                appendLine("- **Audio-Only Video Alert**: ${info.mpvAudioOnlyAnomaly}")
            }
            if (info.mpvTracksSummary.isNotEmpty()) {
                appendLine("- **Track List (${info.mpvTracksSummary.size})**:")
                info.mpvTracksSummary.take(10).forEach { appendLine("  - `$it`") }
            }
            if (info.lastErrorCodeName.isNotBlank() || info.lastErrorMessage.isNotBlank()) {
                appendLine("- **Last Playback Error**: ${info.lastErrorCodeName} (Code: ${info.lastErrorCode})")
                appendLine("- **Error Message**: ${info.lastErrorMessage}")
                if (info.httpResponseCode > 0) {
                    appendLine("- **HTTP Status Code**: ${info.httpResponseCode}")
                }
                if (info.lastErrorCause.isNotBlank() && info.lastErrorCause != "None") {
                    appendLine("- **Root Cause**: ${info.lastErrorCause}")
                }
            }
            if (info.mpvLogs.isNotEmpty()) {
                appendLine("- **Recent MPV Logs**:")
                info.mpvLogs.takeLast(maxEvents).forEach { appendLine("  - `$it`") }
            }
            appendLine("- **TDLib Auth & Session**: ${info.tdlibAuthState} | Mode: ${info.tdlibSessionMode} | Session: `${info.tdlibSessionId}` (Creds: ${info.tdlibCredentialsConfigured}, Native: ${info.tdlibNativeLoaded})")
            appendLine("- **TDLib Cache Stats**: files=${info.tdlibCachedFilesCount}, chats=${info.tdlibResolvedChatsCount}, activeLeases=${info.tdlibActiveLeasesCount}")
            appendLine("- **TDLib Stream Status**: ${info.tdlibStreamingStatus}")
            if (info.tdlibLastError.isNotBlank()) {
                appendLine("- **TDLib Last Error**: ${info.tdlibLastError}")
            }
            if (info.tdlibEvents.isNotEmpty()) {
                appendLine("- **Recent TDLib Events**:")
                info.tdlibEvents.takeLast(maxEvents).forEach { appendLine("  - `$it`") }
            }
            if (info.packStatus != "Idle" || info.packLastError.isNotBlank() || info.packEvents.isNotEmpty()) {
                appendLine("- **Torrent / Zip / Payload Status**: ${info.packStatus}")
                if (info.packLastError.isNotBlank()) {
                    appendLine("- **Last Pack Error**: ${info.packLastError}")
                }
                if (info.packEvents.isNotEmpty()) {
                    appendLine("- **Recent Pack / Torrent / Zip Events**:")
                    info.packEvents.takeLast(maxEvents).forEach { appendLine("  - `$it`") }
                }
            }
        }.trimEnd()
    }
}
