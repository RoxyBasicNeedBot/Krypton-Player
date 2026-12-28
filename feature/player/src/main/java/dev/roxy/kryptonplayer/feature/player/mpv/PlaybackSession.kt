package dev.roxy.kryptonplayer.feature.player.mpv

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Surface
import dev.roxy.kryptonplayer.core.common.CrashBreadcrumbs
import dev.roxy.kryptonplayer.core.common.CrashReporter
import dev.roxy.kryptonplayer.core.data.reporting.MediaDiagnosticsTracker
import `is`.xyz.mpv.MPVLib
import `is`.xyz.mpv.MPVNode
import `is`.xyz.mpv.Utils
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.File
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

enum class PlaybackPhase {
    UNINITIALIZED,
    INITIALIZING,
    IDLE,
    LOADING,
    READY,
    STOPPING,
    ERROR,
}

data class PlaybackSessionState(
    val phase: PlaybackPhase = PlaybackPhase.UNINITIALIZED,
    val generation: Long = 0L,
    val activeGeneration: Long = 0L,
    val surfaceAttached: Boolean = false,
    val paused: Boolean = true,
    val currentUri: String? = null,
    val error: String? = null,
)

enum class MpvEndFileReason {
    EOF,
    STOP,
    QUIT,
    ERROR,
    REDIRECT,
    UNKNOWN,
}

object PlaybackSession : MPVLib.EventObserver, MpvShaderRuntime {
    private const val TAG = "PlaybackSession"
    private const val SEEK_AUDIO_FALLBACK_RESTORE_MS = 220L
    private const val SEEK_AUDIO_RESTORE_DELAY_MS = 60L
    private const val TRANSITION_AUDIO_RESTORE_DELAY_MS = 80L
    private val STREAMING_OPTION_SCHEMES = setOf("http", "https", "rtsp", "rtmp", "rtmps")

    private val nativeLock = ReentrantLock(true)
    private val observers = CopyOnWriteArraySet<MPVLib.EventObserver>()
    private val _state = MutableStateFlow(PlaybackSessionState())
    val state: StateFlow<PlaybackSessionState> = _state.asStateFlow()

    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var initialized = false
    private var nativeCoreReady = false
    private var nativeCoreCreated = false
    private var applicationContext: Context? = null
    private var desiredVideoOutput = "gpu"
    private var activeCoreConfigurationKey: String? = null
    private var attachedSurfaceOwner: Any? = null
    private var desiredPaused = true
    private var loadedGeneration = 0L
    private var streamingOptionsApplied = false
    private var appliedLoopbackStreamMode: Boolean? = null
    private var assetsCopied = false
    private var defaultUserAgent: String? = null
    private var appliedUserAgent: String? = null

    private var seekAudioGuardPreviousMute: Boolean? = null
    private val seekAudioGuardRestoreRunnable = Runnable {
        nativeLock.withLock {
            if (!initialized || seekAudioGuardPreviousMute == null) return@withLock
            clearSeekAudioGuardLocked(restoreMute = true)
        }
    }
    private var transitionAudioGuardToken = 0L
    private var transitionAudioGuardPreviousMute: Boolean? = null
    private var transitionAudioGuardCanRestore = false

    @Volatile
    private var lastHwdecSoftwareFallbackGeneration: Long = -1L
    private var runtimeFallbackOriginalHwdec: String? = null
    @Volatile
    private var legacyEightBitFilterActive: Boolean = false
    private val legacyEightBitSyncRunnable = Runnable {
        syncLegacyEightBitVideoFilter()
    }

    private val mpvLogObserver = object : MPVLib.LogObserver {
        override fun logMessage(prefix: String, level: Int, text: String) {
            val cleanText = text.trim()
            if (cleanText.isEmpty()) return
            val levelLabel = when {
                level <= 10 -> "FATAL"
                level <= 20 -> "ERROR"
                level <= 30 -> "WARN"
                level <= 40 -> "INFO"
                else -> "V"
            }
            MediaDiagnosticsTracker.recordMpvLog(levelLabel, prefix, cleanText)
            if (level <= 20 || (level <= 30 && (prefix.contains("vo", true) || prefix.contains("vd", true) || prefix.contains("mediacodec", true)))) {
                CrashBreadcrumbs.recordError("MPV/$prefix", cleanText.take(180))
            }
            // Runtime safety net for hardware decoders (e.g. legacy OMX HEVC) that fail mid-stream
            // with lost surface / dequeue buffer IllegalStateException: switch asynchronously to SW
            // decode and nudge back to a clean keyframe so playback recovers without corrupted POC frames.
            if (
                level <= 20 &&
                (cleanText.contains("Both surface and native_window are NULL", ignoreCase = true) ||
                    cleanText.contains("Failed to dequeue output buffer (status=-542398533)", ignoreCase = true))
            ) {
                val targetGeneration = state.value.activeGeneration
                if (targetGeneration > 0L && lastHwdecSoftwareFallbackGeneration != targetGeneration) {
                    lastHwdecSoftwareFallbackGeneration = targetGeneration
                    mainHandler.post {
                        runCatching {
                            nativeLock.withLock {
                                if (!nativeCoreReady || _state.value.activeGeneration != targetGeneration) return@withLock
                                val currentHwdec = MPVLib.getPropertyString("hwdec").orEmpty()
                                if (currentHwdec.contains("mediacodec") && !currentHwdec.startsWith("no")) {
                                    val posSec = MPVLib.getPropertyDouble("time-pos")?.takeIf { it.isFinite() && it >= 0.0 } ?: 0.0
                                    if (runtimeFallbackOriginalHwdec == null) {
                                        runtimeFallbackOriginalHwdec = currentHwdec
                                    }
                                    MPVLib.setPropertyString("hwdec", "no")
                                    MPVLib.setPropertyString("vid", "no")
                                    MPVLib.setPropertyString("vid", "auto")
                                    if (_state.value.phase == PlaybackPhase.READY) {
                                        beginSeekAudioGuardLocked()
                                        MPVLib.command("seek", posSec.toString(), "absolute+keyframes")
                                    }
                                    MediaDiagnosticsTracker.recordEvent("HWDEC_RUNTIME_FALLBACK: Switched hwdec=$currentHwdec -> no at ${posSec}s")
                                    CrashBreadcrumbs.recordSystem("MPV", "Runtime hwdec fallback to software decode at ${posSec}s")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    val isInitialized: Boolean
        get() = initialized

    internal val isNativeCorePendingInit: Boolean
        get() = nativeLock.withLock { !nativeCoreReady }

    fun invalidateCoreConfiguration() {
        nativeLock.withLock { activeCoreConfigurationKey = null }
    }

    internal fun prewarmNativeCore(context: Context) {
        nativeLock.withLock {
            if (nativeCoreCreated) return
            val appCtx = context.applicationContext
            applicationContext = appCtx
            ensureAssetsCopiedLocked(appCtx)
            runCatching { MPVLib.create(appCtx) }
                .onSuccess {
                    nativeCoreCreated = true
                    runCatching { MPVLib.setThumbnailJavaVM(appCtx) }
                }
                .onFailure { error ->
                    Log.w(TAG, "Failed to prewarm libmpv core", error)
                    CrashReporter.recordException(error, "MPV prewarmNativeCore failed")
                }
        }
    }

    fun initialize(
        context: Context,
        configDir: String,
        cacheDir: String,
        coreConfigurationKey: String,
        initOptions: () -> Unit,
        postInitOptions: () -> Unit,
        observeProperties: () -> Unit,
    ): Result<Boolean> = runCatching {
        nativeLock.withLock {
            if (initialized && activeCoreConfigurationKey == coreConfigurationKey) {
                return@withLock false
            }
            if (initialized) {
                destroyLocked()
            }

            val appCtx = context.applicationContext
            applicationContext = appCtx
            ensureAssetsCopiedLocked(appCtx)
            nativeCoreReady = false
            desiredPaused = true
            loadedGeneration = 0L
            legacyEightBitFilterActive = false
            streamingOptionsApplied = false
            appliedLoopbackStreamMode = null
            defaultUserAgent = null
            appliedUserAgent = null
            clearSeekAudioGuardLocked(restoreMute = false)
            clearTransitionAudioGuardLocked(restoreMute = false)
            updateState { it.copy(phase = PlaybackPhase.INITIALIZING, error = null) }

            try {
                if (!nativeCoreCreated) {
                    MPVLib.create(appCtx)
                    nativeCoreCreated = true
                    runCatching { MPVLib.setThumbnailJavaVM(appCtx) }
                }
                // Keep config=yes so libmpv preserves config-dir (mpv/options/path.c clears
                // global->configdir when config=no), allowing libass to find subfont.ttf / fonts.conf.
                MPVLib.setOptionString("config", "yes")
                MPVLib.setOptionString("ytdl", "no")
                MPVLib.setOptionString("load-scripts", "no")
                MPVLib.setOptionString("config-dir", configDir)
                MPVLib.setOptionString("gpu-shader-cache-dir", cacheDir)
                MPVLib.setOptionString("icc-cache-dir", cacheDir)
                runCatching {
                    MPVLib.setOptionString(
                        "msg-level",
                        "all=warn,cplayer=info,vo=info,vd=info,ad=info,sub=info,ffmpeg=warn,demux=info",
                    )
                }
                MPVLib.removeLogObserver(mpvLogObserver)
                MPVLib.addLogObserver(mpvLogObserver)
                initOptions()
                MPVLib.init()
                nativeCoreReady = true
                defaultUserAgent = runCatching { MPVLib.getPropertyString("user-agent") }.getOrNull()
                appliedUserAgent = defaultUserAgent
                postInitOptions()
                MPVLib.getPropertyString("vo")
                    ?.takeIf { it.isNotBlank() && it != "null" }
                    ?.let { desiredVideoOutput = it }
                MPVLib.setPropertyString("vo", "null")
                MPVLib.setOptionString("force-window", "no")
                MPVLib.setOptionString("idle", "yes")
                MPVLib.addObserver(this)
                observeProperties()
                initialized = true
                activeCoreConfigurationKey = coreConfigurationKey
                MediaDiagnosticsTracker.updateMpvEngineState(
                    vo = desiredVideoOutput,
                    hwdecOption = runCatching { MPVLib.getPropertyString("hwdec") }.getOrNull() ?: "unknown",
                    surfaceAttached = false,
                )
                updateState { it.copy(phase = PlaybackPhase.IDLE, paused = true, error = null) }
                true
            } catch (error: Throwable) {
                runCatching { MPVLib.removeLogObserver(mpvLogObserver) }
                runCatching { MPVLib.removeObserver(this) }
                runCatching { MPVLib.destroy() }
                CrashReporter.recordException(error, "MPV initialize failed (config=$coreConfigurationKey)")
                initialized = false
                nativeCoreReady = false
                nativeCoreCreated = false
                activeCoreConfigurationKey = null
                updateState {
                    it.copy(
                        phase = PlaybackPhase.ERROR,
                        error = error.message ?: error.javaClass.simpleName,
                    )
                }
                throw error
            }
        }
    }

    fun bindSurface(
        surface: Surface,
        width: Int? = null,
        height: Int? = null,
        owner: Any,
    ): Boolean = withCore(default = false) {
        if (!surface.isValid) return@withCore false
        val wasAlreadyAttached = _state.value.surfaceAttached && attachedSurfaceOwner === owner
        if (_state.value.surfaceAttached && attachedSurfaceOwner !== owner) {
            detachRendererSurfaceLocked()
        }
        MPVLib.attachSurface(surface)
        val sizeStr = if (width != null && width > 0 && height != null && height > 0) {
            "${width}x$height"
        } else {
            null
        }
        if (sizeStr != null) {
            MPVLib.setPropertyString("android-surface-size", sizeStr)
        }
        MPVLib.setPropertyString("force-window", "yes")
        MPVLib.setOptionString("force-window", "yes")
        MPVLib.setPropertyString("vo", desiredVideoOutput)
        attachedSurfaceOwner = owner
        updateState { it.copy(surfaceAttached = true) }
        ensureVideoTrackSelectedLocked()

        val activeLoaded = loadedGeneration > 0L && loadedGeneration == _state.value.generation
        val voConfigured = if (activeLoaded) runCatching { MPVLib.getPropertyBoolean("vo-configured") }.getOrNull() else null
        val videoWidth = if (activeLoaded) runCatching { MPVLib.getPropertyInt("video-params/w") }.getOrNull() ?: 0 else 0
        val vidInt = runCatching { MPVLib.getPropertyString("vid") }.getOrNull()?.trim()?.toIntOrNull()
        if (activeLoaded && !wasAlreadyAttached && vidInt != null && vidInt > 0 && (voConfigured != true || videoWidth <= 0)) {
            // Re-kick video track selection when surface attaches after FILE_LOADED under vo=null
            runCatching {
                MPVLib.setPropertyString("vid", "no")
                MPVLib.setPropertyString("vid", "auto")
            }
            MediaDiagnosticsTracker.recordEvent(
                "SURFACE_REBIND_POST_LOAD: vo=$desiredVideoOutput, prevConfigured=$voConfigured, vid=$vidInt, w=$videoWidth",
            )
        }

        val postBindConfigured = runCatching { MPVLib.getPropertyBoolean("vo-configured") }.getOrNull() ?: false
        MediaDiagnosticsTracker.updateMpvEngineState(
            vo = desiredVideoOutput,
            voConfigured = postBindConfigured,
            surfaceAttached = true,
            surfaceSize = sizeStr ?: "bound",
        )
        CrashBreadcrumbs.recordSystem("MPV", "Surface bound (vo=$desiredVideoOutput, size=${sizeStr ?: "?"}, configured=$postBindConfigured)")
        true
    }

    fun resizeSurface(
        width: Int,
        height: Int,
        owner: Any,
    ): Boolean = withCore(default = false) {
        if (width <= 0 || height <= 0 || attachedSurfaceOwner !== owner || !_state.value.surfaceAttached) {
            return@withCore false
        }
        val sizeStr = "${width}x$height"
        MPVLib.setPropertyString("android-surface-size", sizeStr)
        MediaDiagnosticsTracker.updateMpvEngineState(surfaceSize = sizeStr)
        true
    }

    fun unbindSurface(owner: Any): Boolean = withCore(default = false) {
        if (attachedSurfaceOwner !== owner || !_state.value.surfaceAttached) return@withCore false
        detachRendererSurfaceLocked()
        true
    }

    fun setVideoOutput(videoOutput: String) {
        if (videoOutput.isNotBlank() && videoOutput != "null") {
            desiredVideoOutput = videoOutput
        }
        withCore(Unit, allowInitializing = true) {
            MPVLib.setOptionString("vo", if (_state.value.surfaceAttached) desiredVideoOutput else "null")
        }
    }

    fun load(
        playableUri: String,
        initialPositionSeconds: Double? = null,
        startPaused: Boolean = false,
        title: String = "",
        headers: Map<String, String> = emptyMap(),
    ): Long = withCore(default = -1L) {
        val resolvedUri = resolvePlayablePath(playableUri)
        applyStreamingOptionsLocked(resolvedUri)
        desiredPaused = startPaused
        clearSeekAudioGuardLocked(restoreMute = true)
        beginTransitionAudioGuardLocked(canRestore = true)
        runtimeFallbackOriginalHwdec?.let { originalHwdec ->
            runtimeFallbackOriginalHwdec = null
            runCatching { MPVLib.setPropertyString("hwdec", originalHwdec) }
        }
        lastHwdecSoftwareFallbackGeneration = -1L

        val generation = _state.value.generation + 1L
        val initialPos = initialPositionSeconds?.takeIf { it.isFinite() && it > 0.0 }
        updateState {
            it.copy(
                phase = PlaybackPhase.LOADING,
                generation = generation,
                activeGeneration = generation,
                paused = startPaused,
                currentUri = playableUri,
                error = null,
            )
        }

        val sanitizedHeaders = headers.entries
            .mapNotNull { (rawKey, rawValue) ->
                val cleanKey = rawKey.replace("\r", "").replace("\n", "").trim()
                val cleanVal = rawValue.replace("\r", "").replace("\n", "").trim()
                if (cleanKey.isEmpty() || cleanVal.isEmpty()) null else cleanKey to cleanVal
            }

        val userAgent = sanitizedHeaders.firstOrNull { it.first.equals("user-agent", ignoreCase = true) }?.second
            ?: defaultUserAgent.orEmpty()
        if (userAgent != appliedUserAgent) {
            runCatching { MPVLib.setPropertyString("user-agent", userAgent) }
            appliedUserAgent = userAgent
        }

        val referer = sanitizedHeaders.firstOrNull {
            it.first.equals("referer", ignoreCase = true) || it.first.equals("referrer", ignoreCase = true)
        }?.second.orEmpty()
        runCatching { MPVLib.setPropertyString("referrer", referer) }

        val extraHeaders = sanitizedHeaders
            .filterNot {
                it.first.equals("user-agent", ignoreCase = true) ||
                    it.first.equals("referer", ignoreCase = true) ||
                    it.first.equals("referrer", ignoreCase = true)
            }
            .joinToString(",") { "${it.first}: ${it.second}" }
        runCatching { MPVLib.setPropertyString("http-header-fields", extraHeaders) }
        runCatching { MPVLib.setPropertyString("force-media-title", title) }

        if (!_state.value.surfaceAttached) {
            runCatching { MPVLib.setPropertyString("vo", "null") }
            runCatching { MPVLib.setOptionString("force-window", "no") }
        }

        val loadOptions = buildList {
            add("pause=yes")
            add("vid=auto")
            add("sid=auto")
            initialPos?.let { add("start=$it") }
        }.joinToString(",")

        MPVLib.command("loadfile", resolvedUri, "replace", "-1", loadOptions)
        generation
    }

    fun stop() {
        withCore(Unit) {
            desiredPaused = true
            loadedGeneration = 0L
            beginTransitionAudioGuardLocked(canRestore = false)
            clearSeekAudioGuardLocked(restoreMute = false)
            runCatching { MPVLib.setPropertyBoolean("pause", true) }
            val previousPhase = _state.value.phase
            updateState {
                it.copy(
                    phase = PlaybackPhase.STOPPING,
                    generation = it.generation + 1L,
                    activeGeneration = 0L,
                    paused = true,
                    error = null,
                )
            }
            if (previousPhase !in setOf(PlaybackPhase.LOADING, PlaybackPhase.READY)) {
                finalizeStopLocked()
            } else {
                runCatching { MPVLib.command("stop") }.onFailure { finalizeStopLocked() }
            }
        }
    }

    fun destroy() {
        nativeLock.withLock {
            if (!initialized) return
            destroyLocked()
        }
    }

    fun addObserver(observer: MPVLib.EventObserver) {
        observers += observer
    }

    fun removeObserver(observer: MPVLib.EventObserver) {
        observers -= observer
    }

    override fun command(vararg args: String) {
        withCore(Unit) {
            if (args.firstOrNull() == "seek") {
                if (_state.value.phase != PlaybackPhase.READY) return@withCore
                val posSec = args.getOrNull(1)?.toDoubleOrNull()
                if (posSec == null || !posSec.isFinite() || posSec < 0.0) return@withCore
                beginSeekAudioGuardLocked()
            }
            runCatching { MPVLib.command(*args) }
                .onFailure { err ->
                    val cmd = args.firstOrNull().orEmpty()
                    val msg = err.message ?: err.javaClass.simpleName
                    MediaDiagnosticsTracker.recordMpvLog("ERROR", "command", "$cmd failed: $msg")
                    CrashBreadcrumbs.recordError("MPV/cmd", "$cmd failed: $msg")
                    CrashReporter.recordException(err, "MPV command '$cmd' failed")
                }
        }
    }

    fun commandNode(vararg command: String): MPVNode? =
        withCore(null) { MPVLib.commandNode(*command) }

    fun observeProperty(
        property: String,
        format: Int,
    ) {
        withCore(Unit) {
            MPVLib.observeProperty(property, format)
        }
    }

    fun setOptionString(
        property: String,
        value: String,
    ) {
        withCore(Unit, allowInitializing = true) {
            MPVLib.setOptionString(property, value)
        }
    }

    fun getPropertyInt(property: String): Int? =
        withReadyCore(null) { MPVLib.getPropertyInt(property) }

    fun setPropertyInt(
        property: String,
        value: Int,
    ) {
        withReadyCore(Unit) { MPVLib.setPropertyInt(property, value) }
    }

    fun getPropertyDouble(property: String): Double? =
        withReadyCore(null) { MPVLib.getPropertyDouble(property) }

    fun setPropertyDouble(
        property: String,
        value: Double,
    ) {
        withReadyCore(Unit) { MPVLib.setPropertyDouble(property, value) }
    }

    fun getPropertyBoolean(property: String): Boolean? =
        withReadyCore(null) { MPVLib.getPropertyBoolean(property) }

    fun setPropertyBoolean(
        property: String,
        value: Boolean,
    ) {
        withReadyCore(Unit) {
            if (property == "pause") {
                desiredPaused = value
                if (value) clearTransitionAudioGuardLocked(restoreMute = true)
            }
            MPVLib.setPropertyBoolean(property, value)
            if (property == "pause") {
                updateState { it.copy(paused = value) }
            }
        }
    }

    override fun getPropertyString(property: String): String? =
        withReadyCore(null) { MPVLib.getPropertyString(property) }

    override fun setPropertyString(
        property: String,
        value: String,
    ) {
        withReadyCore(Unit) { MPVLib.setPropertyString(property, value) }
    }

    fun getPropertyNode(property: String): MPVNode? =
        withReadyCore(null) { MPVLib.getPropertyNode(property) }

    fun grabThumbnailFast(
        path: String,
        positionSeconds: Double,
        dimension: Int,
        useHwDec: Boolean = true,
    ): Bitmap? {
        if (!nativeLock.withLock { initialized }) return null
        return runCatching { MPVLib.grabThumbnailFast(path, positionSeconds, dimension, useHwDec) }.getOrNull()
    }

    override fun eventProperty(property: String) {
        observers.forEach { observer -> runCatching { observer.eventProperty(property) } }
    }

    override fun eventProperty(
        property: String,
        value: Long,
    ) {
        observers.forEach { observer -> runCatching { observer.eventProperty(property, value) } }
    }

    override fun eventProperty(
        property: String,
        value: Boolean,
    ) {
        val effectiveValue = if (property == "pause" && _state.value.phase == PlaybackPhase.LOADING) {
            _state.value.paused
        } else {
            value
        }
        if (property == "pause") {
            updateState { it.copy(paused = effectiveValue) }
        }
        observers.forEach { observer -> runCatching { observer.eventProperty(property, effectiveValue) } }
    }

    override fun eventProperty(
        property: String,
        value: String,
    ) {
        if (property == "video-params/pixelformat" || property == "hwdec-current") {
            scheduleLegacyEightBitFilterSync()
        }
        observers.forEach { observer -> runCatching { observer.eventProperty(property, value) } }
    }

    override fun eventProperty(
        property: String,
        value: Double,
    ) {
        observers.forEach { observer -> runCatching { observer.eventProperty(property, value) } }
    }

    override fun eventProperty(
        property: String,
        value: MPVNode,
    ) {
        observers.forEach { observer -> runCatching { observer.eventProperty(property, value) } }
    }

    override fun event(
        eventId: Int,
        data: MPVNode,
    ) {
        val forward = nativeLock.withLock {
            when (eventId) {
                MPVLib.MpvEvent.MPV_EVENT_START_FILE -> {
                    if (_state.value.phase != PlaybackPhase.STOPPING) {
                        updateState { it.copy(phase = PlaybackPhase.LOADING, activeGeneration = it.generation) }
                    }
                    true
                }
                MPVLib.MpvEvent.MPV_EVENT_FILE_LOADED -> {
                    val current = _state.value
                    if (current.phase == PlaybackPhase.STOPPING) {
                        runCatching { MPVLib.command("stop") }
                        return@withLock true
                    }
                    loadedGeneration = current.generation
                    if (current.surfaceAttached) {
                        val curVo = runCatching { MPVLib.getPropertyString("vo") }.getOrNull()?.trim()
                        if (curVo.isNullOrBlank() || curVo == "null") {
                            runCatching { MPVLib.setPropertyString("force-window", "yes") }
                            runCatching { MPVLib.setPropertyString("vo", desiredVideoOutput) }
                        }
                        ensureVideoTrackSelectedLocked()
                    }
                    MPVLib.setPropertyBoolean("pause", desiredPaused)
                    MediaDiagnosticsTracker.updateMpvEngineState(
                        vo = runCatching { MPVLib.getPropertyString("vo") }.getOrNull() ?: desiredVideoOutput,
                        voConfigured = runCatching { MPVLib.getPropertyBoolean("vo-configured") }.getOrNull() ?: false,
                        hwdecOption = runCatching { MPVLib.getPropertyString("hwdec") }.getOrNull(),
                        hwdecCurrent = runCatching { MPVLib.getPropertyString("hwdec-current") }.getOrNull() ?: "none",
                        surfaceAttached = current.surfaceAttached,
                        selectedVid = runCatching { MPVLib.getPropertyString("vid") }.getOrNull() ?: "auto",
                        selectedAid = runCatching { MPVLib.getPropertyString("aid") }.getOrNull() ?: "auto",
                        selectedSid = runCatching { MPVLib.getPropertyString("sid") }.getOrNull() ?: "auto",
                    )
                    updateState {
                        it.copy(
                            phase = PlaybackPhase.READY,
                            activeGeneration = it.generation,
                            paused = desiredPaused,
                            error = null,
                        )
                    }
                    true
                }
                MPVLib.MpvEvent.MPV_EVENT_PLAYBACK_RESTART -> {
                    scheduleSeekAudioGuardRestoreLocked(SEEK_AUDIO_RESTORE_DELAY_MS)
                    if (_state.value.phase != PlaybackPhase.STOPPING) {
                        scheduleTransitionAudioGuardRestoreLocked(TRANSITION_AUDIO_RESTORE_DELAY_MS)
                    }
                    true
                }
                MPVLib.MpvEvent.MPV_EVENT_END_FILE -> {
                    val current = _state.value
                    val reason = parseEndFileReason(data)
                    if (current.phase == PlaybackPhase.STOPPING) {
                        if (reason == MpvEndFileReason.REDIRECT) {
                            runCatching { MPVLib.command("stop") }
                        } else {
                            finalizeStopLocked()
                        }
                        return@withLock true
                    }
                    if (reason == MpvEndFileReason.REDIRECT && loadedGeneration != current.generation) {
                        updateState { it.copy(activeGeneration = 0L) }
                    } else {
                        val failedBeforeReady = loadedGeneration != current.generation
                        val isFailure = reason == MpvEndFileReason.ERROR ||
                            (failedBeforeReady && reason !in setOf(MpvEndFileReason.STOP, MpvEndFileReason.QUIT))
                        val error = if (isFailure) {
                            parseEndFileError(data) ?: "Playback failed (${reason.name.lowercase()})"
                        } else {
                            null
                        }
                        updateState {
                            it.copy(
                                phase = if (isFailure) PlaybackPhase.ERROR else PlaybackPhase.IDLE,
                                activeGeneration = 0L,
                                paused = true,
                                error = error,
                            )
                        }
                    }
                    true
                }
                MPVLib.MpvEvent.MPV_EVENT_SHUTDOWN -> {
                    initialized = false
                    nativeCoreReady = false
                    loadedGeneration = 0L
                    clearSeekAudioGuardLocked(restoreMute = false)
                    clearTransitionAudioGuardLocked(restoreMute = false)
                    updateState {
                        it.copy(phase = PlaybackPhase.UNINITIALIZED, surfaceAttached = false, paused = true)
                    }
                    true
                }
                else -> true
            }
        }
        if (forward) {
            observers.forEach { observer -> runCatching { observer.event(eventId, data) } }
        }
    }

    internal fun parseEndFileReason(data: MPVNode): MpvEndFileReason {
        val reasonNode = runCatching { data["reason"] }.getOrNull() ?: return MpvEndFileReason.UNKNOWN
        reasonNode.asString()?.lowercase()?.let { reason ->
            return when (reason) {
                "eof" -> MpvEndFileReason.EOF
                "stop" -> MpvEndFileReason.STOP
                "quit" -> MpvEndFileReason.QUIT
                "error" -> MpvEndFileReason.ERROR
                "redirect" -> MpvEndFileReason.REDIRECT
                else -> MpvEndFileReason.UNKNOWN
            }
        }
        return when (reasonNode.asInt()?.toInt()) {
            0 -> MpvEndFileReason.EOF
            2 -> MpvEndFileReason.STOP
            3 -> MpvEndFileReason.QUIT
            4 -> MpvEndFileReason.ERROR
            5 -> MpvEndFileReason.REDIRECT
            else -> MpvEndFileReason.UNKNOWN
        }
    }

    internal fun parseEndFileError(data: MPVNode): String? =
        sequenceOf(
            runCatching { data["error"] }.getOrNull(),
            runCatching { data["file_error"] }.getOrNull(),
        )
            .mapNotNull { node -> node?.asString() ?: node?.asInt()?.toString() }
            .firstOrNull { value -> value.isNotBlank() && value != "0" }

    private fun finalizeStopLocked() {
        updateState {
            it.copy(
                phase = PlaybackPhase.IDLE,
                activeGeneration = 0L,
                paused = true,
                currentUri = null,
                error = null,
            )
        }
    }

    private fun destroyLocked() {
        desiredPaused = true
        loadedGeneration = 0L
        runtimeFallbackOriginalHwdec = null
        lastHwdecSoftwareFallbackGeneration = -1L
        legacyEightBitFilterActive = false
        mainHandler.removeCallbacks(legacyEightBitSyncRunnable)
        clearSeekAudioGuardLocked(restoreMute = false)
        clearTransitionAudioGuardLocked(restoreMute = false)
        runCatching { MPVLib.setPropertyBoolean("mute", true) }
        runCatching { MPVLib.setPropertyBoolean("pause", true) }
        runCatching { MPVLib.setPropertyString("vo", "null") }
        runCatching { MPVLib.detachSurface() }
        attachedSurfaceOwner = null
        runCatching { MPVLib.removeLogObserver(mpvLogObserver) }
        runCatching { MPVLib.removeObserver(this) }
        runCatching { MPVLib.destroy() }
        initialized = false
        nativeCoreReady = false
        nativeCoreCreated = false
        activeCoreConfigurationKey = null
        updateState {
            it.copy(
                phase = PlaybackPhase.UNINITIALIZED,
                surfaceAttached = false,
                paused = true,
                currentUri = null,
            )
        }
    }

    private fun scheduleLegacyEightBitFilterSync() {
        val ctx = applicationContext ?: return
        if (!VideoCodecSupportInspector.isLowEndDevice(ctx) && Build.VERSION.SDK_INT > Build.VERSION_CODES.R) {
            return
        }
        mainHandler.removeCallbacks(legacyEightBitSyncRunnable)
        mainHandler.post(legacyEightBitSyncRunnable)
    }

    private fun syncLegacyEightBitVideoFilter() {
        val ctx = applicationContext ?: return
        if (!VideoCodecSupportInspector.isLowEndDevice(ctx) && Build.VERSION.SDK_INT > Build.VERSION_CODES.R) {
            return
        }
        nativeLock.withLock {
            if (!nativeCoreReady || _state.value.phase !in setOf(PlaybackPhase.LOADING, PlaybackPhase.READY)) {
                return
            }
            val pixFmt = runCatching { MPVLib.getPropertyString("video-params/pixelformat") }.getOrNull().orEmpty().lowercase()
            val hwdecCurrent = runCatching { MPVLib.getPropertyString("hwdec-current") }.getOrNull().orEmpty().lowercase()
            val isHighBitDepth = pixFmt.contains("10") || pixFmt.contains("12") || pixFmt == "p010"
            val needsEightBit = isHighBitDepth && hwdecCurrent != "mediacodec"
            if (needsEightBit && !legacyEightBitFilterActive) {
                legacyEightBitFilterActive = true
                val result = runCatching { MPVLib.command("vf", "add", "@legacy8bit:format=yuv420p") }
                if (result.isFailure) {
                    legacyEightBitFilterActive = false
                } else {
                    MediaDiagnosticsTracker.recordEvent("LEGACY_8BIT_VF: enabled for pixFmt=$pixFmt hwdec=$hwdecCurrent")
                }
            } else if (!needsEightBit && legacyEightBitFilterActive) {
                legacyEightBitFilterActive = false
                runCatching { MPVLib.command("vf", "remove", "@legacy8bit") }
            }
        }
    }

    private fun ensureVideoTrackSelectedLocked() {
        if (!nativeCoreReady) return
        val vidStr = runCatching { MPVLib.getPropertyString("vid") }.getOrNull()?.trim()
        val vidInt = vidStr?.toIntOrNull()
        val isAuto = vidStr.equals("auto", ignoreCase = true)
        val isDisabled = vidStr.isNullOrBlank() ||
            vidStr.equals("no", ignoreCase = true) ||
            vidStr.equals("false", ignoreCase = true) ||
            (!isAuto && (vidInt == null || vidInt <= 0))
        if (isDisabled) {
            runCatching { MPVLib.setPropertyString("vid", "auto") }
        }
    }

    private fun detachRendererSurfaceLocked() {
        runCatching { MPVLib.setPropertyString("vo", "null") }
        runCatching { MPVLib.setPropertyString("force-window", "no") }
        runCatching { MPVLib.setOptionString("force-window", "no") }
        runCatching { MPVLib.detachSurface() }
        attachedSurfaceOwner = null
        MediaDiagnosticsTracker.updateMpvEngineState(surfaceAttached = false, voConfigured = false)
        updateState { it.copy(surfaceAttached = false) }
    }

    private fun ensureAssetsCopiedLocked(context: Context) {
        if (assetsCopied) return
        runCatching { Utils.copyAssets(context) }
        val cacertFile = File(context.filesDir, "cacert.pem")
        if (!cacertFile.exists() || cacertFile.length() == 0L) {
            runCatching {
                context.assets.open("cacert.pem").use { input ->
                    cacertFile.outputStream().use { output ->
                        input.copyTo(output)
                    }
                }
            }
        }
        assetsCopied = true
    }

    private fun resolvePlayablePath(playableUri: String): String {
        val parsed = runCatching { Uri.parse(playableUri) }.getOrNull() ?: return playableUri
        if (!ContentResolver.SCHEME_CONTENT.equals(parsed.scheme, ignoreCase = true)) {
            return playableUri
        }
        val context = applicationContext ?: return playableUri
        return runCatching {
            context.contentResolver.openFileDescriptor(parsed, "r")?.use { pfd ->
                val fd = pfd.detachFd()
                "fd://$fd"
            }
        }.getOrNull() ?: playableUri
    }

    private fun applyStreamingOptionsLocked(playableUri: String) {
        val scheme = playableUri.substringBefore("://", missingDelimiterValue = "").lowercase()
        if (scheme !in STREAMING_OPTION_SCHEMES) return
        val context = applicationContext ?: return

        val isLoopback = playableUri.startsWith("http://127.0.0.1") || playableUri.startsWith("http://localhost")
        val cacert = File(context.filesDir, "cacert.pem")
        if (!isLoopback && scheme == "https" && cacert.exists()) {
            setPropertyString("tls-verify", "yes")
            setPropertyString("tls-ca-file", cacert.absolutePath)
        } else {
            setPropertyString("tls-verify", "no")
        }

        if (!streamingOptionsApplied) {
            streamingOptionsApplied = true
            val isLowEndDevice = VideoCodecSupportInspector.isLowEndDevice(context)
            setPropertyString("hls-bitrate", "no")
            setPropertyString("network-timeout", "120")
            setPropertyString("cache", "yes")
            setPropertyString("cache-on-disk", "no")
            setPropertyString("cache-pause", "yes")
            setPropertyString("cache-pause-wait", if (isLowEndDevice) "1.5" else "2.0")
            setPropertyString("cache-secs", if (isLowEndDevice) "45" else "120")
            setPropertyString("demuxer-readahead-secs", if (isLowEndDevice) "20" else "45")
            setPropertyString("demuxer-max-bytes", if (isLowEndDevice) "48MiB" else "128MiB")
            setPropertyString("demuxer-max-back-bytes", if (isLowEndDevice) "16MiB" else "48MiB")
        }

        if (appliedLoopbackStreamMode == isLoopback) return
        appliedLoopbackStreamMode = isLoopback
        if (isLoopback) {
            setPropertyString(
                "demuxer-lavf-o",
                "rw_timeout=120000000,reconnect=1,reconnect_on_network_error=1,reconnect_streamed=1," +
                    "reconnect_delay_max=3,reconnect_max_retries=6,reconnect_delay_total_max=45",
            )
            setPropertyString(
                "stream-lavf-o",
                "http_persistent=0,rw_timeout=120000000,reconnect=1,reconnect_on_network_error=1,reconnect_streamed=1," +
                    "reconnect_delay_max=3,reconnect_max_retries=6,reconnect_delay_total_max=45",
            )
        } else {
            setPropertyString(
                "demuxer-lavf-o",
                "rw_timeout=120000000,reconnect=1,reconnect_on_network_error=1,reconnect_streamed=1," +
                    "reconnect_delay_max=5,reconnect_max_retries=8,reconnect_delay_total_max=60",
            )
            setPropertyString(
                "stream-lavf-o",
                "http_persistent=0,rw_timeout=120000000,reconnect=1,reconnect_on_network_error=1,reconnect_on_http_error=5xx,reconnect_streamed=1," +
                    "reconnect_delay_max=5,reconnect_max_retries=8,reconnect_delay_total_max=60",
            )
        }
    }

    private fun beginSeekAudioGuardLocked() {
        if (_state.value.paused || _state.value.phase != PlaybackPhase.READY) return
        if (seekAudioGuardPreviousMute == null) {
            val wasMuted = runCatching { MPVLib.getPropertyBoolean("mute") }.getOrNull() ?: false
            seekAudioGuardPreviousMute = wasMuted
            if (!wasMuted) runCatching { MPVLib.setPropertyBoolean("mute", true) }
        }
        scheduleSeekAudioGuardRestoreLocked(SEEK_AUDIO_FALLBACK_RESTORE_MS)
    }

    private fun scheduleSeekAudioGuardRestoreLocked(delayMs: Long) {
        if (seekAudioGuardPreviousMute == null) return
        mainHandler.removeCallbacks(seekAudioGuardRestoreRunnable)
        mainHandler.postDelayed(seekAudioGuardRestoreRunnable, delayMs)
    }

    private fun clearSeekAudioGuardLocked(restoreMute: Boolean) {
        val previousMute = seekAudioGuardPreviousMute
        seekAudioGuardPreviousMute = null
        mainHandler.removeCallbacks(seekAudioGuardRestoreRunnable)
        if (restoreMute && initialized && previousMute != null) {
            runCatching { MPVLib.setPropertyBoolean("mute", previousMute) }
        }
    }

    private fun beginTransitionAudioGuardLocked(canRestore: Boolean) {
        if (transitionAudioGuardPreviousMute == null) {
            transitionAudioGuardPreviousMute = seekAudioGuardPreviousMute
                ?: runCatching { MPVLib.getPropertyBoolean("mute") }.getOrNull()
                ?: false
        }
        runCatching { MPVLib.setPropertyBoolean("mute", true) }
        transitionAudioGuardCanRestore = canRestore
        transitionAudioGuardToken++
    }

    private fun scheduleTransitionAudioGuardRestoreLocked(delayMs: Long) {
        if (transitionAudioGuardPreviousMute == null || !transitionAudioGuardCanRestore) return
        val token = ++transitionAudioGuardToken
        mainHandler.postDelayed(
            {
                nativeLock.withLock {
                    if (!initialized || token != transitionAudioGuardToken) return@withLock
                    clearTransitionAudioGuardLocked(restoreMute = true)
                }
            },
            delayMs,
        )
    }

    private fun clearTransitionAudioGuardLocked(restoreMute: Boolean) {
        val previousMute = transitionAudioGuardPreviousMute
        transitionAudioGuardPreviousMute = null
        transitionAudioGuardCanRestore = false
        transitionAudioGuardToken++
        if (restoreMute && initialized && previousMute != null) {
            runCatching { MPVLib.setPropertyBoolean("mute", previousMute) }
        }
    }

    private inline fun <T> withCore(
        default: T,
        allowInitializing: Boolean = true,
        block: () -> T,
    ): T = nativeLock.withLock {
        if (!initialized && !(allowInitializing && _state.value.phase == PlaybackPhase.INITIALIZING)) {
            return@withLock default
        }
        block()
    }

    private inline fun <T> withReadyCore(
        default: T,
        block: () -> T,
    ): T = nativeLock.withLock {
        if (!nativeCoreReady) return@withLock default
        block()
    }

    private inline fun updateState(transform: (PlaybackSessionState) -> PlaybackSessionState) {
        _state.update(transform)
    }
}
