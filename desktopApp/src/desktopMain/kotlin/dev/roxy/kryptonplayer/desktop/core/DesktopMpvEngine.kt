package dev.roxy.kryptonplayer.desktop.core

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import com.google.gson.JsonParser
import com.sun.jna.Callback
import com.sun.jna.Library
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.StringArray
import com.sun.jna.Structure
import com.sun.jna.ptr.PointerByReference
import dev.roxy.kryptonplayer.core.model.LoopMode
import java.io.File
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.ImageInfo

enum class DesktopAnime4KQuality(
    val suffix: String,
    val displayName: String,
) {
    FAST("S", "Fast"),
    BALANCED("M", "Balanced"),
    HIGH("L", "High"),
}

enum class DesktopAnime4KMode(
    val displayName: String,
) {
    OFF("Off"),
    A("Mode A (Restore + Upscale)"),
    B("Mode B (Soft Restore + Upscale)"),
    C("Mode C (Denoise + Upscale)"),
    A_PLUS("Mode A+A (Heavy Restore)"),
    B_PLUS("Mode B+B (Heavy Soft)"),
    C_PLUS("Mode C+A (Denoise + Restore)"),
    ARTCNN("ArtCNN"),
}

data class DesktopTrackInfo(
    val id: Int,
    val index: Int,
    val type: String,
    val title: String,
    val language: String? = null,
    val codec: String? = null,
    val isSelected: Boolean = false,
    val isDefault: Boolean = false,
    val isForced: Boolean = false,
    val isExternal: Boolean = false,
    val channels: Int = 0,
    val sampleRate: Int = 0,
    val bitrate: Int = 0,
    val width: Int = 0,
    val height: Int = 0,
    val fps: Float = 0f,
)

data class DesktopMediaItem(
    val mediaId: String,
    val uri: String,
    val title: String = "",
    val durationMs: Long = 0L,
    val positionMs: Long = 0L,
    val headers: Map<String, String> = emptyMap(),
    val externalSubtitles: List<String> = emptyList(),
)

data class DesktopPlaybackSnapshot(
    val isAvailable: Boolean = false,
    val isInitialized: Boolean = false,
    val loadError: String? = null,
    val currentTitle: String = "",
    val currentUri: String = "",
    val isPlaying: Boolean = false,
    val isPaused: Boolean = true,
    val isCoreIdle: Boolean = true,
    val isBuffering: Boolean = false,
    val isLoading: Boolean = false,
    val isEnded: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val demuxerCacheSecs: Double = 0.0,
    val speed: Float = 1.0f,
    val repeatMode: LoopMode = LoopMode.OFF,
    val volumePercent: Double = 100.0,
    val isMuted: Boolean = false,
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
    val videoAspectRatio: Float = 0f,
    val containerFps: Float = 0f,
    val videoCodec: String? = null,
    val audioCodec: String? = null,
    val hwdecCurrent: String? = null,
    val videoBitrate: Long = 0L,
    val audioBitrate: Long = 0L,
    val subtitleDelayMs: Long = 0L,
    val skipSilenceEnabled: Boolean = false,
    val anime4kMode: DesktopAnime4KMode = DesktopAnime4KMode.OFF,
    val anime4kQuality: DesktopAnime4KQuality = DesktopAnime4KQuality.BALANCED,
    val videoTracks: List<DesktopTrackInfo> = emptyList(),
    val audioTracks: List<DesktopTrackInfo> = emptyList(),
    val subtitleTracks: List<DesktopTrackInfo> = emptyList(),
    val playlist: List<DesktopMediaItem> = emptyList(),
    val currentIndex: Int = -1,
    val error: String? = null,
) {
    val currentItem: DesktopMediaItem?
        get() = playlist.getOrNull(currentIndex)
}

/**
 * Pure Kotlin + JNA Windows `libmpv-2.dll` engine with software `mpv_render_context` (`"sw"` -> BGRA)
 * rendering into Skia `ImageBitmap` for `io.github.kyant0:backdrop` Liquid Glass refraction.
 */
class DesktopMpvEngine(
    private val preferencesStore: DesktopPreferencesStore,
    private val streamingProxy: DesktopStreamingProxy,
    private val diagnostics: DesktopDiagnostics,
) {
    private interface LibMpvApi : Library {
        fun mpv_create(): Pointer?
        fun mpv_initialize(ctx: Pointer): Int
        fun mpv_terminate_destroy(ctx: Pointer)
        fun mpv_set_option_string(ctx: Pointer, name: String, data: String): Int
        fun mpv_set_property_string(ctx: Pointer, name: String, data: String): Int
        fun mpv_get_property_string(ctx: Pointer, name: String): Pointer?
        fun mpv_set_property(ctx: Pointer, name: String, format: Int, data: Pointer): Int
        fun mpv_get_property(ctx: Pointer, name: String, format: Int, data: Pointer): Int
        fun mpv_observe_property(mpv: Pointer, replyUserdata: Long, name: String, format: Int): Int
        fun mpv_command(ctx: Pointer, args: StringArray): Int
        fun mpv_command_async(ctx: Pointer, replyUserdata: Long, args: StringArray): Int
        fun mpv_free(data: Pointer)
        fun mpv_request_log_messages(ctx: Pointer, minLevel: String): Int
        fun mpv_wait_event(ctx: Pointer, timeout: Double): Pointer?
        fun mpv_wakeup(ctx: Pointer)
        fun mpv_error_string(error: Int): String

        fun mpv_render_context_create(res: PointerByReference, mpv: Pointer, params: Pointer): Int
        fun mpv_render_context_set_update_callback(
            ctx: Pointer,
            callback: MpvRenderUpdateCallback?,
            callbackCtx: Pointer?,
        )
        fun mpv_render_context_update(ctx: Pointer): Long
        fun mpv_render_context_render(ctx: Pointer, params: Pointer): Int
        fun mpv_render_context_report_swap(ctx: Pointer)
        fun mpv_render_context_free(ctx: Pointer)
    }

    private fun interface MpvRenderUpdateCallback : Callback {
        fun invoke(callbackCtx: Pointer?)
    }

    @Structure.FieldOrder("event_id", "error", "reply_userdata", "data")
    open class MpvEventStruct(p: Pointer? = null) : Structure(p) {
        @JvmField
        var event_id: Int = 0

        @JvmField
        var error: Int = 0

        @JvmField
        var reply_userdata: Long = 0L

        @JvmField
        var data: Pointer? = null

        init {
            if (p != null) read()
        }
    }

    @Structure.FieldOrder("name", "format", "data")
    open class MpvEventPropertyStruct(p: Pointer? = null) : Structure(p) {
        @JvmField
        var name: String? = null

        @JvmField
        var format: Int = 0

        @JvmField
        var data: Pointer? = null

        init {
            if (p != null) read()
        }
    }

    @Structure.FieldOrder("prefix", "level", "text", "log_level")
    open class MpvEventLogMessageStruct(p: Pointer? = null) : Structure(p) {
        @JvmField
        var prefix: String? = null

        @JvmField
        var level: String? = null

        @JvmField
        var text: String? = null

        @JvmField
        var log_level: Int = 0

        init {
            if (p != null) read()
        }
    }

    @Structure.FieldOrder("type", "data")
    open class MpvRenderParamStruct : Structure() {
        @JvmField
        var type: Int = 0

        @JvmField
        var data: Pointer? = null
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val engineLock = ReentrantLock(true)
    private val renderBufferLock = Any()
    private val renderWakeLock = Object()
    private val running = AtomicBoolean(false)
    private val frameDirty = AtomicBoolean(false)

    private var lib: LibMpvApi? = null
    private var mpvHandle: Pointer? = null
    private var renderContext: Pointer? = null
    private var updateCallbackRef: MpvRenderUpdateCallback? = null
    private var eventThread: Thread? = null
    private var renderThread: Thread? = null
    private var positionPersistJob: Job? = null

    @Volatile
    private var activeProxyUrl: String? = null

    @Volatile
    private var viewportWidth = DEFAULT_VIEWPORT_WIDTH

    @Volatile
    private var viewportHeight = DEFAULT_VIEWPORT_HEIGHT

    @Volatile
    private var lastVolumeBeforeMute = 100.0

    @Volatile
    private var nativePixelBuffer: Memory? = null

    @Volatile
    private var managedPixelBytes: ByteArray = ByteArray(0)

    private var swSizeMem: Memory? = null
    private var swFormatMem: Memory? = null
    private var swStrideMem: Memory? = null
    private var swBlockTimeMem: Memory? = null
    private var renderParamsArray: Array<MpvRenderParamStruct>? = null

    private val _snapshot = MutableStateFlow(
        DesktopPlaybackSnapshot(
            repeatMode = preferencesStore.playerPreferences.value.loopMode,
            speed = preferencesStore.playerPreferences.value.defaultPlaybackSpeed,
        ),
    )
    val snapshot: StateFlow<DesktopPlaybackSnapshot> = _snapshot.asStateFlow()

    private val _videoFrame = MutableStateFlow<ImageBitmap?>(null)
    val videoFrame: StateFlow<ImageBitmap?> = _videoFrame.asStateFlow()

    private val _frameTick = MutableStateFlow(0L)
    val frameTick: StateFlow<Long> = _frameTick.asStateFlow()

    @Volatile
    var isAvailable: Boolean = false
        private set

    @Volatile
    var loadError: String? = null
        private set

    @Synchronized
    fun initialize(): Boolean = engineLock.withLock {
        if (mpvHandle != null && isAvailable) return true

        val loadedLib = loadNativeLibrary() ?: return false
        lib = loadedLib

        val handle = loadedLib.mpv_create()
        if (handle == null) {
            loadError = "mpv_create() returned null"
            isAvailable = false
            _snapshot.update { it.copy(isAvailable = false, isInitialized = false, loadError = loadError) }
            diagnostics.log("MPV", "ERROR", loadError ?: "mpv_create failed")
            return false
        }

        try {
            DesktopPaths.ensureDirectories()
            val prefs = preferencesStore.playerPreferences.value

            loadedLib.mpv_set_option_string(handle, "config", "no")
            loadedLib.mpv_set_option_string(handle, "ytdl", "no")
            loadedLib.mpv_set_option_string(handle, "config-dir", DesktopPaths.rootDir.absolutePath)
            loadedLib.mpv_set_option_string(handle, "gpu-shader-cache-dir", DesktopPaths.cacheDir.absolutePath)
            loadedLib.mpv_set_option_string(handle, "icc-cache-dir", DesktopPaths.cacheDir.absolutePath)
            loadedLib.mpv_set_option_string(handle, "vo", "libmpv")
            loadedLib.mpv_set_option_string(handle, "hwdec", "d3d11va-copy,dxva2-copy,auto-copy,no")
            loadedLib.mpv_set_option_string(handle, "ao", "wasapi")
            loadedLib.mpv_set_option_string(handle, "volume-max", "200")
            loadedLib.mpv_set_option_string(handle, "keep-open", "no")
            loadedLib.mpv_set_option_string(handle, "idle", "yes")
            loadedLib.mpv_set_option_string(handle, "hr-seek", "yes")
            loadedLib.mpv_set_option_string(handle, "hr-seek-framedrop", "yes")
            loadedLib.mpv_set_option_string(handle, "cache", "yes")
            loadedLib.mpv_set_option_string(handle, "cache-on-disk", "no")
            loadedLib.mpv_set_option_string(handle, "cache-secs", "120")
            loadedLib.mpv_set_option_string(handle, "demuxer-readahead-secs", "45")
            loadedLib.mpv_set_option_string(handle, "demuxer-max-bytes", "128MiB")
            loadedLib.mpv_set_option_string(handle, "demuxer-max-back-bytes", "48MiB")

            if (prefs.preferredAudioLanguage.isNotBlank()) {
                loadedLib.mpv_set_option_string(handle, "alang", prefs.preferredAudioLanguage)
            }
            if (prefs.preferredSubtitleLanguage.isNotBlank()) {
                loadedLib.mpv_set_option_string(handle, "slang", prefs.preferredSubtitleLanguage)
            }
            loadedLib.mpv_set_option_string(
                handle,
                "sub-ass-override",
                if (prefs.applyEmbeddedStyles) "no" else "force",
            )
            loadedLib.mpv_set_option_string(handle, "sub-font-size", (prefs.subtitleTextSize * 2).coerceIn(16, 120).toString())
            loadedLib.mpv_set_option_string(handle, "sub-bold", if (prefs.subtitleTextBold) "yes" else "no")
            if (prefs.subtitleBackground) {
                loadedLib.mpv_set_option_string(handle, "sub-back-color", "#80000000")
            }
            if (prefs.subtitleTextEncoding.isNotBlank()) {
                loadedLib.mpv_set_option_string(handle, "sub-codepage", prefs.subtitleTextEncoding)
            }

            loadedLib.mpv_request_log_messages(handle, "warn")

            val initRc = loadedLib.mpv_initialize(handle)
            if (initRc < 0) {
                val err = loadedLib.mpv_error_string(initRc)
                throw IllegalStateException("mpv_initialize failed ($initRc): $err")
            }

            val renderCtx = createSoftwareRenderContext(loadedLib, handle)
            mpvHandle = handle
            renderContext = renderCtx
            observeCoreProperties(loadedLib, handle)

            running.set(true)
            startEventLoop(loadedLib, handle)
            startRenderLoop(loadedLib, renderCtx)
            startPositionPersistLoop()

            isAvailable = true
            loadError = null
            _snapshot.update {
                it.copy(
                    isAvailable = true,
                    isInitialized = true,
                    loadError = null,
                )
            }
            diagnostics.log("MPV", "SUCCESS", "Desktop libmpv initialized (vo=libmpv, sw->bgra Skia)")
            true
        } catch (t: Throwable) {
            loadError = t.message ?: t.javaClass.simpleName
            isAvailable = false
            runCatching { renderContext?.let { loadedLib.mpv_render_context_free(it) } }
            renderContext = null
            runCatching { loadedLib.mpv_terminate_destroy(handle) }
            mpvHandle = null
            _snapshot.update {
                it.copy(
                    isAvailable = false,
                    isInitialized = false,
                    loadError = loadError,
                )
            }
            diagnostics.log("MPV", "ERROR", "libmpv initialization failed: $loadError")
            false
        }
    }

    private fun loadNativeLibrary(): LibMpvApi? {
        val fileCandidates = listOf("mpv-2.dll", "libmpv-2.dll", "mpv-1.dll", "libmpv.so.2", "libmpv.so", "libmpv.dylib")
        val bundledFile = DesktopPaths.findNativeLibraryFile(*fileCandidates.toTypedArray())
        if (bundledFile != null) {
            bundledFile.parentFile?.absolutePath?.let { nativeParent ->
                val currentPath = System.getProperty("jna.library.path").orEmpty()
                if (!currentPath.split(File.pathSeparatorChar).contains(nativeParent)) {
                    val updated = if (currentPath.isBlank()) nativeParent else "$nativeParent${File.pathSeparator}$currentPath"
                    System.setProperty("jna.library.path", updated)
                }
            }
            val loaded = runCatching {
                Native.load(bundledFile.absolutePath, LibMpvApi::class.java)
            }.onFailure { err ->
                diagnostics.log("MPV", "WARN", "Failed loading bundled ${bundledFile.name}: ${err.message}")
            }.getOrNull()
            if (loaded != null) {
                diagnostics.log("MPV", "INFO", "Loaded bundled libmpv from ${bundledFile.absolutePath}")
                return loaded
            }
        }

        val systemNames = listOf("mpv-2", "libmpv-2", "mpv-1", "mpv")
        for (name in systemNames) {
            val loaded = runCatching {
                Native.load(name, LibMpvApi::class.java)
            }.getOrNull()
            if (loaded != null) {
                diagnostics.log("MPV", "INFO", "Loaded system libmpv '$name'")
                return loaded
            }
        }

        loadError = "libmpv-2.dll not found in bundled native directory or system PATH"
        isAvailable = false
        _snapshot.update {
            it.copy(
                isAvailable = false,
                isInitialized = false,
                loadError = loadError,
            )
        }
        diagnostics.log("MPV", "WARN", loadError ?: "libmpv-2.dll unavailable")
        return null
    }

    @Suppress("UNCHECKED_CAST")
    private fun createSoftwareRenderContext(api: LibMpvApi, handle: Pointer): Pointer {
        val apiTypeMem = cStringMemory("sw")
        val advMem = Memory(4L).apply { setInt(0, 1) }
        val initParams = MpvRenderParamStruct().toArray(3) as Array<MpvRenderParamStruct>
        initParams[0].type = MPV_RENDER_PARAM_API_TYPE
        initParams[0].data = apiTypeMem
        initParams[1].type = MPV_RENDER_PARAM_ADVANCED_CONTROL
        initParams[1].data = advMem
        initParams[2].type = MPV_RENDER_PARAM_INVALID
        initParams[2].data = null
        initParams.forEach { it.write() }

        val ctxRef = PointerByReference()
        val rc = api.mpv_render_context_create(ctxRef, handle, initParams[0].pointer)
        if (rc < 0 || ctxRef.value == null) {
            val err = api.mpv_error_string(rc)
            throw IllegalStateException("mpv_render_context_create('sw') failed ($rc): $err")
        }
        val ctx = ctxRef.value

        swSizeMem = Memory(8L)
        swFormatMem = cStringMemory("bgra")
        swStrideMem = Memory(Native.SIZE_T_SIZE.toLong())
        swBlockTimeMem = Memory(4L).apply { setInt(0, 0) }
        renderParamsArray = MpvRenderParamStruct().toArray(6) as Array<MpvRenderParamStruct>

        val callback = MpvRenderUpdateCallback { _ ->
            frameDirty.set(true)
            synchronized(renderWakeLock) {
                renderWakeLock.notifyAll()
            }
        }
        updateCallbackRef = callback
        api.mpv_render_context_set_update_callback(ctx, callback, null)
        return ctx
    }

    private fun observeCoreProperties(api: LibMpvApi, handle: Pointer) {
        api.mpv_observe_property(handle, 0L, "time-pos", MPV_FORMAT_DOUBLE)
        api.mpv_observe_property(handle, 0L, "duration", MPV_FORMAT_DOUBLE)
        api.mpv_observe_property(handle, 0L, "demuxer-cache-duration", MPV_FORMAT_DOUBLE)
        api.mpv_observe_property(handle, 0L, "speed", MPV_FORMAT_DOUBLE)
        api.mpv_observe_property(handle, 0L, "video-params/aspect", MPV_FORMAT_DOUBLE)
        api.mpv_observe_property(handle, 0L, "container-fps", MPV_FORMAT_DOUBLE)

        api.mpv_observe_property(handle, 0L, "pause", MPV_FORMAT_FLAG)
        api.mpv_observe_property(handle, 0L, "core-idle", MPV_FORMAT_FLAG)
        api.mpv_observe_property(handle, 0L, "paused-for-cache", MPV_FORMAT_FLAG)
        api.mpv_observe_property(handle, 0L, "eof-reached", MPV_FORMAT_FLAG)

        api.mpv_observe_property(handle, 0L, "video-params/w", MPV_FORMAT_INT64)
        api.mpv_observe_property(handle, 0L, "video-params/h", MPV_FORMAT_INT64)
        api.mpv_observe_property(handle, 0L, "video-bitrate", MPV_FORMAT_INT64)
        api.mpv_observe_property(handle, 0L, "audio-bitrate", MPV_FORMAT_INT64)

        api.mpv_observe_property(handle, 0L, "video-codec", MPV_FORMAT_STRING)
        api.mpv_observe_property(handle, 0L, "audio-codec", MPV_FORMAT_STRING)
        api.mpv_observe_property(handle, 0L, "hwdec-current", MPV_FORMAT_STRING)
        api.mpv_observe_property(handle, 0L, "track-list", MPV_FORMAT_NONE)
    }

    private fun startEventLoop(api: LibMpvApi, handle: Pointer) {
        val thread = Thread(
            {
                while (running.get()) {
                    val eventPtr = runCatching { api.mpv_wait_event(handle, 0.25) }.getOrNull() ?: continue
                    val event = MpvEventStruct(eventPtr)
                    if (event.event_id == MPV_EVENT_NONE) continue
                    handleMpvEvent(api, handle, event)
                    if (event.event_id == MPV_EVENT_SHUTDOWN) break
                }
            },
            "krypton-mpv-events",
        ).apply {
            isDaemon = true
            start()
        }
        eventThread = thread
    }

    private fun startRenderLoop(api: LibMpvApi, ctx: Pointer) {
        val thread = Thread(
            {
                while (running.get()) {
                    synchronized(renderWakeLock) {
                        while (running.get() && !frameDirty.getAndSet(false)) {
                            try {
                                renderWakeLock.wait(250L)
                            } catch (_: InterruptedException) {
                                break
                            }
                        }
                    }
                    if (!running.get()) break
                    val flags = runCatching { api.mpv_render_context_update(ctx) }.getOrDefault(0L)
                    if ((flags and MPV_RENDER_UPDATE_FRAME) != 0L) {
                        renderSoftwareFrame(api, ctx)
                    }
                }
            },
            "krypton-mpv-render",
        ).apply {
            isDaemon = true
            start()
        }
        renderThread = thread
    }

    private fun renderSoftwareFrame(api: LibMpvApi, ctx: Pointer) {
        val w = viewportWidth.coerceIn(64, 3840)
        val h = viewportHeight.coerceIn(64, 2160)
        val stride = w * 4
        val byteSize = stride * h

        val (nativeBuf, byteBuf, paramsArr) = synchronized(renderBufferLock) {
            val currentMem = nativePixelBuffer
            val allocatedMem = if (currentMem == null || currentMem.size() < byteSize.toLong()) {
                Memory(byteSize.toLong()).also { nativePixelBuffer = it }
            } else {
                currentMem
            }
            if (managedPixelBytes.size != byteSize) {
                managedPixelBytes = ByteArray(byteSize)
            }
            val sizeMem = swSizeMem ?: return
            val fmtMem = swFormatMem ?: return
            val strideMem = swStrideMem ?: return
            val blockMem = swBlockTimeMem ?: return
            val params = renderParamsArray ?: return

            sizeMem.setInt(0L, w)
            sizeMem.setInt(4L, h)
            if (Native.SIZE_T_SIZE == 8) {
                strideMem.setLong(0L, stride.toLong())
            } else {
                strideMem.setInt(0L, stride)
            }

            params[0].type = MPV_RENDER_PARAM_SW_SIZE
            params[0].data = sizeMem
            params[1].type = MPV_RENDER_PARAM_SW_FORMAT
            params[1].data = fmtMem
            params[2].type = MPV_RENDER_PARAM_SW_STRIDE
            params[2].data = strideMem
            params[3].type = MPV_RENDER_PARAM_SW_POINTER
            params[3].data = allocatedMem
            params[4].type = MPV_RENDER_PARAM_BLOCK_FOR_TARGET_TIME
            params[4].data = blockMem
            params[5].type = MPV_RENDER_PARAM_INVALID
            params[5].data = null
            params.forEach { it.write() }

            Triple(allocatedMem, managedPixelBytes, params)
        }

        val rc = runCatching { api.mpv_render_context_render(ctx, paramsArr[0].pointer) }.getOrDefault(-1)
        if (rc < 0) return

        synchronized(renderBufferLock) {
            nativeBuf.read(0L, byteBuf, 0, byteSize)
            val info = ImageInfo(w, h, ColorType.BGRA_8888, ColorAlphaType.OPAQUE)
            val bitmap = Bitmap()
            if (bitmap.installPixels(info, byteBuf, stride)) {
                bitmap.setImmutable()
                _videoFrame.value = bitmap.asComposeImageBitmap()
                _frameTick.update { it + 1L }
            }
        }
        runCatching { api.mpv_render_context_report_swap(ctx) }
    }

    private fun startPositionPersistLoop() {
        positionPersistJob?.cancel()
        positionPersistJob = scope.launch {
            while (running.get()) {
                delay(3_000L)
                val snap = _snapshot.value
                val item = snap.currentItem
                if (snap.isPlaying && item != null && snap.positionMs > 0L) {
                    preferencesStore.savePlaybackPosition(item.uri, snap.positionMs)
                }
            }
        }
    }

    private fun handleMpvEvent(api: LibMpvApi, handle: Pointer, event: MpvEventStruct) {
        when (event.event_id) {
            MPV_EVENT_START_FILE -> {
                _snapshot.update { it.copy(isLoading = true, isEnded = false, error = null) }
            }
            MPV_EVENT_FILE_LOADED -> {
                refreshTracks(api, handle)
                _snapshot.update {
                    it.copy(
                        isLoading = false,
                        isPlaying = !it.isPaused && !it.isBuffering,
                        error = null,
                    )
                }
                diagnostics.log("MPV", "INFO", "File loaded: ${_snapshot.value.currentTitle}")
            }
            MPV_EVENT_VIDEO_RECONFIG -> {
                val w = getPropertyInt("video-params/w") ?: 0
                val h = getPropertyInt("video-params/h") ?: 0
                val aspect = getPropertyDouble("video-params/aspect")?.toFloat() ?: 0f
                _snapshot.update {
                    it.copy(
                        videoWidth = if (w > 0) w else it.videoWidth,
                        videoHeight = if (h > 0) h else it.videoHeight,
                        videoAspectRatio = if (aspect > 0f) aspect else it.videoAspectRatio,
                    )
                }
            }
            MPV_EVENT_PLAYBACK_RESTART -> {
                frameDirty.set(true)
                synchronized(renderWakeLock) { renderWakeLock.notifyAll() }
            }
            MPV_EVENT_END_FILE -> {
                val dataPtr = event.data
                val reason = dataPtr?.getInt(0L) ?: -1
                val errCode = dataPtr?.getInt(4L) ?: 0
                if (reason == MPV_END_FILE_REASON_EOF) {
                    handlePlaybackEof()
                } else if (reason == MPV_END_FILE_REASON_ERROR) {
                    val errText = if (errCode != 0) api.mpv_error_string(errCode) else "Playback error"
                    diagnostics.log("MPV", "ERROR", "MPV_EVENT_END_FILE error ($errCode): $errText")
                    _snapshot.update {
                        it.copy(
                            isLoading = false,
                            isBuffering = false,
                            isPlaying = false,
                            error = errText,
                        )
                    }
                }
            }
            MPV_EVENT_LOG_MESSAGE -> {
                val ptr = event.data ?: return
                val logMsg = MpvEventLogMessageStruct(ptr)
                val level = logMsg.level?.trim().orEmpty().uppercase(Locale.ROOT)
                val prefix = logMsg.prefix?.trim().orEmpty()
                val text = logMsg.text?.trim().orEmpty()
                if (text.isNotEmpty()) {
                    diagnostics.log("MPV/$prefix", level.ifBlank { "INFO" }, text)
                }
            }
            MPV_EVENT_PROPERTY_CHANGE -> {
                val ptr = event.data ?: return
                val prop = MpvEventPropertyStruct(ptr)
                val name = prop.name ?: return
                handlePropertyChange(api, handle, name, prop.format, prop.data)
            }
            MPV_EVENT_SHUTDOWN -> {
                running.set(false)
                _snapshot.update { it.copy(isInitialized = false, isPlaying = false) }
            }
        }
    }

    private fun handlePropertyChange(
        api: LibMpvApi,
        handle: Pointer,
        name: String,
        format: Int,
        data: Pointer?,
    ) {
        when (name) {
            "track-list" -> refreshTracks(api, handle)
            "time-pos" -> if (format == MPV_FORMAT_DOUBLE && data != null) {
                val posMs = (data.getDouble(0L) * 1000.0).toLong().coerceAtLeast(0L)
                _snapshot.update { it.copy(positionMs = posMs) }
            }
            "duration" -> if (format == MPV_FORMAT_DOUBLE && data != null) {
                val durMs = (data.getDouble(0L) * 1000.0).toLong().coerceAtLeast(0L)
                _snapshot.update { it.copy(durationMs = durMs) }
            }
            "demuxer-cache-duration" -> if (format == MPV_FORMAT_DOUBLE && data != null) {
                val secs = data.getDouble(0L).coerceAtLeast(0.0)
                _snapshot.update { it.copy(demuxerCacheSecs = secs) }
            }
            "speed" -> if (format == MPV_FORMAT_DOUBLE && data != null) {
                val spd = data.getDouble(0L).toFloat()
                _snapshot.update { it.copy(speed = spd) }
            }
            "video-params/aspect" -> if (format == MPV_FORMAT_DOUBLE && data != null) {
                val aspect = data.getDouble(0L).toFloat()
                _snapshot.update { it.copy(videoAspectRatio = aspect) }
            }
            "container-fps" -> if (format == MPV_FORMAT_DOUBLE && data != null) {
                val fps = data.getDouble(0L).toFloat()
                _snapshot.update { it.copy(containerFps = fps) }
            }
            "pause" -> if (format == MPV_FORMAT_FLAG && data != null) {
                val paused = data.getInt(0L) != 0
                _snapshot.update { snap ->
                    snap.copy(
                        isPaused = paused,
                        isPlaying = !paused && !snap.isBuffering && !snap.isLoading && !snap.isEnded,
                    )
                }
            }
            "core-idle" -> if (format == MPV_FORMAT_FLAG && data != null) {
                val idle = data.getInt(0L) != 0
                _snapshot.update { it.copy(isCoreIdle = idle) }
            }
            "paused-for-cache" -> if (format == MPV_FORMAT_FLAG && data != null) {
                val buffering = data.getInt(0L) != 0
                _snapshot.update { snap ->
                    snap.copy(
                        isBuffering = buffering,
                        isPlaying = !snap.isPaused && !buffering && !snap.isLoading && !snap.isEnded,
                    )
                }
            }
            "eof-reached" -> if (format == MPV_FORMAT_FLAG && data != null) {
                val eof = data.getInt(0L) != 0
                _snapshot.update { it.copy(isEnded = eof) }
            }
            "video-params/w" -> if (format == MPV_FORMAT_INT64 && data != null) {
                val w = data.getLong(0L).toInt()
                _snapshot.update { it.copy(videoWidth = w) }
            }
            "video-params/h" -> if (format == MPV_FORMAT_INT64 && data != null) {
                val h = data.getLong(0L).toInt()
                _snapshot.update { it.copy(videoHeight = h) }
            }
            "video-bitrate" -> if (format == MPV_FORMAT_INT64 && data != null) {
                val br = data.getLong(0L)
                _snapshot.update { it.copy(videoBitrate = br) }
            }
            "audio-bitrate" -> if (format == MPV_FORMAT_INT64 && data != null) {
                val br = data.getLong(0L)
                _snapshot.update { it.copy(audioBitrate = br) }
            }
            "video-codec" -> if (format == MPV_FORMAT_STRING && data != null) {
                val codec = data.getPointer(0L)?.getString(0L, "UTF-8")
                _snapshot.update { it.copy(videoCodec = codec) }
            }
            "audio-codec" -> if (format == MPV_FORMAT_STRING && data != null) {
                val codec = data.getPointer(0L)?.getString(0L, "UTF-8")
                _snapshot.update { it.copy(audioCodec = codec) }
            }
            "hwdec-current" -> if (format == MPV_FORMAT_STRING && data != null) {
                val hwdec = data.getPointer(0L)?.getString(0L, "UTF-8")
                _snapshot.update { it.copy(hwdecCurrent = hwdec) }
            }
        }
    }

    private fun refreshTracks(api: LibMpvApi, handle: Pointer) {
        val rawJson = getPropertyStringInternal(api, handle, "track-list") ?: return
        runCatching {
            val array = JsonParser.parseString(rawJson).asJsonArray
            val videoList = mutableListOf<DesktopTrackInfo>()
            val audioList = mutableListOf<DesktopTrackInfo>()
            val subList = mutableListOf<DesktopTrackInfo>()

            for (element in array) {
                if (!element.isJsonObject) continue
                val obj = element.asJsonObject
                val type = obj.get("type")?.takeIf { !it.isJsonNull }?.asString ?: continue
                val mpvId = obj.get("id")?.takeIf { !it.isJsonNull }?.asInt ?: continue
                val rawTitle = obj.get("title")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
                val lang = obj.get("lang")?.takeIf { !it.isJsonNull }?.asString
                val codec = obj.get("codec")?.takeIf { !it.isJsonNull }?.asString
                val selected = obj.get("selected")?.takeIf { !it.isJsonNull }?.asBoolean == true
                val isDefault = obj.get("default")?.takeIf { !it.isJsonNull }?.asBoolean == true
                val isForced = obj.get("forced")?.takeIf { !it.isJsonNull }?.asBoolean == true
                val isExternal = obj.get("external")?.takeIf { !it.isJsonNull }?.asBoolean == true
                val channels = obj.get("demux-channel-count")?.takeIf { !it.isJsonNull }?.asInt
                    ?: obj.get("audio-channels")?.takeIf { !it.isJsonNull }?.asInt
                    ?: 0
                val sampleRate = obj.get("demux-samplerate")?.takeIf { !it.isJsonNull }?.asInt ?: 0
                val bitrate = obj.get("demux-bitrate")?.takeIf { !it.isJsonNull }?.asInt ?: 0
                val width = obj.get("demux-w")?.takeIf { !it.isJsonNull }?.asInt ?: 0
                val height = obj.get("demux-h")?.takeIf { !it.isJsonNull }?.asInt ?: 0
                val fps = obj.get("demux-fps")?.takeIf { !it.isJsonNull }?.asFloat ?: 0f

                val target = when (type) {
                    "video" -> videoList
                    "audio" -> audioList
                    "sub" -> subList
                    else -> continue
                }
                val idx = target.size
                val title = buildTrackTitle(type, idx, lang, rawTitle)
                target += DesktopTrackInfo(
                    id = mpvId,
                    index = idx,
                    type = type,
                    title = title,
                    language = lang,
                    codec = codec,
                    isSelected = selected,
                    isDefault = isDefault,
                    isForced = isForced,
                    isExternal = isExternal,
                    channels = channels,
                    sampleRate = sampleRate,
                    bitrate = bitrate,
                    width = width,
                    height = height,
                    fps = fps,
                )
            }

            _snapshot.update {
                it.copy(
                    videoTracks = videoList,
                    audioTracks = audioList,
                    subtitleTracks = subList,
                )
            }
        }
    }

    private fun buildTrackTitle(type: String, index: Int, lang: String?, rawTitle: String): String {
        val cleanTitle = rawTitle.trim()
        val cleanLang = lang?.trim()?.takeIf { it.isNotEmpty() && !it.equals("und", ignoreCase = true) }
        return when {
            cleanTitle.isNotEmpty() && cleanLang != null && !cleanTitle.contains(cleanLang, ignoreCase = true) ->
                "$cleanTitle ($cleanLang)"
            cleanTitle.isNotEmpty() -> cleanTitle
            cleanLang != null -> "${cleanLang.uppercase(Locale.ROOT)} Track ${index + 1}"
            type == "audio" -> "Audio Track ${index + 1}"
            type == "sub" -> "Subtitle Track ${index + 1}"
            else -> "Video Track ${index + 1}"
        }
    }

    fun loadMedia(
        uri: String,
        title: String = "",
        startPositionMs: Long = 0L,
        playWhenReady: Boolean = true,
        headers: Map<String, String> = emptyMap(),
    ) {
        val item = DesktopMediaItem(
            mediaId = uri,
            uri = uri,
            title = title.ifBlank { File(uri).name },
            positionMs = startPositionMs,
            headers = headers,
        )
        setPlaylist(
            items = listOf(item),
            startIndex = 0,
            startPositionMs = startPositionMs,
            playWhenReady = playWhenReady,
        )
    }

    fun setPlaylist(
        items: List<DesktopMediaItem>,
        startIndex: Int = 0,
        startPositionMs: Long = -1L,
        playWhenReady: Boolean = true,
    ) {
        if (items.isEmpty()) {
            stop(clearPlaylist = true)
            return
        }
        val safeIdx = startIndex.coerceIn(0, items.lastIndex)
        val item = items[safeIdx]
        val savedHistoryPos = preferencesStore.libraryState.value.watchHistory[item.uri]
            ?: preferencesStore.libraryState.value.watchHistory[item.mediaId]
            ?: 0L
        val effectiveStartMs = when {
            startPositionMs >= 0L -> startPositionMs
            item.positionMs > 0L -> item.positionMs
            else -> savedHistoryPos
        }

        _snapshot.update {
            it.copy(
                playlist = items,
                currentIndex = safeIdx,
                currentTitle = item.title.ifBlank { item.uri },
                currentUri = item.uri,
                isLoading = true,
                isEnded = false,
                isPaused = !playWhenReady,
                isPlaying = false,
                positionMs = effectiveStartMs,
                durationMs = item.durationMs,
                error = null,
            )
        }

        scope.launch {
            loadPlaylistItem(item, effectiveStartMs, playWhenReady)
        }
    }

    private fun loadPlaylistItem(
        item: DesktopMediaItem,
        startPositionMs: Long,
        playWhenReady: Boolean,
    ) {
        if (!initialize()) return
        val api = lib ?: return
        val handle = mpvHandle ?: return

        val proxyUrl = if (streamingProxy.shouldProxy(item.uri)) {
            streamingProxy.registerStream(item.uri, item.headers)
        } else {
            null
        }
        unregisterActiveProxy(keepUrl = proxyUrl)
        activeProxyUrl = proxyUrl

        val playableUri = proxyUrl ?: item.uri

        engineLock.withLock {
            if (mpvHandle == null) return
            val userAgent = item.headers.entries.firstOrNull { it.key.equals("user-agent", ignoreCase = true) }?.value
            if (!userAgent.isNullOrBlank()) {
                api.mpv_set_property_string(handle, "user-agent", userAgent)
            }
            val extraHeaders = item.headers.entries
                .filterNot { it.key.equals("user-agent", ignoreCase = true) }
                .joinToString(",") { "${it.key}:${it.value}" }
            api.mpv_set_property_string(handle, "http-header-fields", extraHeaders)
            api.mpv_set_property_string(handle, "force-media-title", item.title)

            if (playableUri.startsWith("http://127.0.0.1") || playableUri.startsWith("http://localhost")) {
                api.mpv_set_property_string(
                    handle,
                    "demuxer-lavf-o",
                    "rw_timeout=120000000,reconnect=1,reconnect_on_network_error=1,reconnect_streamed=1,reconnect_delay_max=3",
                )
            }

            val opts = buildList {
                add("pause=${if (playWhenReady) "no" else "yes"}")
                if (startPositionMs > 0L) {
                    add("start=${startPositionMs / 1000.0}")
                }
            }.joinToString(",")

            command(api, handle, "loadfile", playableUri, "replace", "-1", opts)
            applyLoopProperty(api, handle, _snapshot.value.repeatMode)
            item.externalSubtitles.forEachIndexed { idx, subPath ->
                command(api, handle, "sub-add", subPath, if (idx == 0) "select" else "auto")
            }
        }
        diagnostics.log("MPV", "INFO", "Loading media: ${item.title.ifBlank { playableUri }}")
    }

    fun play() {
        val snap = _snapshot.value
        if (snap.isEnded && snap.currentItem != null) {
            setPlaylist(snap.playlist, snap.currentIndex, startPositionMs = 0L, playWhenReady = true)
            return
        }
        setPropertyFlag("pause", false)
    }

    fun pause() {
        setPropertyFlag("pause", true)
        persistSnapshotPositionAsync()
    }

    fun togglePlayPause() {
        if (_snapshot.value.isPlaying) pause() else play()
    }

    fun stop(clearPlaylist: Boolean = true) {
        persistSnapshotPositionAsync()
        unregisterActiveProxy()
        val api = lib
        val handle = mpvHandle
        if (api != null && handle != null) {
            engineLock.withLock {
                runCatching { setPropertyFlagInternal(api, handle, "pause", true) }
                runCatching { command(api, handle, "stop") }
            }
        }
        _snapshot.update { current ->
            current.copy(
                isLoading = false,
                isBuffering = false,
                isPlaying = false,
                isPaused = true,
                isEnded = false,
                positionMs = 0L,
                durationMs = 0L,
                videoTracks = emptyList(),
                audioTracks = emptyList(),
                subtitleTracks = emptyList(),
                playlist = if (clearPlaylist) emptyList() else current.playlist,
                currentIndex = if (clearPlaylist) -1 else current.currentIndex,
                currentTitle = if (clearPlaylist) "" else current.currentTitle,
                currentUri = if (clearPlaylist) "" else current.currentUri,
                error = null,
            )
        }
    }

    fun seekTo(positionMs: Long) {
        val duration = _snapshot.value.durationMs
        val clamped = if (duration > 0L) positionMs.coerceIn(0L, duration) else positionMs.coerceAtLeast(0L)
        val api = lib ?: return
        val handle = mpvHandle ?: return
        engineLock.withLock {
            command(api, handle, "seek", (clamped / 1000.0).toString(), "absolute")
        }
        _snapshot.update { it.copy(positionMs = clamped, isEnded = false) }
    }

    fun seekBy(deltaMs: Long) {
        seekTo(_snapshot.value.positionMs + deltaMs)
    }

    fun next() {
        val snap = _snapshot.value
        if (snap.playlist.isEmpty()) return
        val nextIdx = when {
            snap.currentIndex + 1 < snap.playlist.size -> snap.currentIndex + 1
            snap.repeatMode == LoopMode.ALL -> 0
            else -> return
        }
        setPlaylist(snap.playlist, nextIdx, startPositionMs = 0L, playWhenReady = true)
    }

    fun previous() {
        val snap = _snapshot.value
        if (snap.playlist.isEmpty()) return
        val prevIdx = when {
            snap.currentIndex > 0 -> snap.currentIndex - 1
            snap.repeatMode == LoopMode.ALL -> snap.playlist.lastIndex
            else -> return
        }
        setPlaylist(snap.playlist, prevIdx, startPositionMs = 0L, playWhenReady = true)
    }

    fun setSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.25f, 4.0f)
        setPropertyDouble("speed", clamped.toDouble())
        _snapshot.update { it.copy(speed = clamped) }
    }

    fun setRepeatMode(mode: LoopMode) {
        val api = lib
        val handle = mpvHandle
        if (api != null && handle != null) {
            engineLock.withLock {
                applyLoopProperty(api, handle, mode)
            }
        }
        _snapshot.update { it.copy(repeatMode = mode) }
    }

    private fun applyLoopProperty(api: LibMpvApi, handle: Pointer, mode: LoopMode) {
        api.mpv_set_property_string(handle, "loop-file", if (mode == LoopMode.ONE) "inf" else "no")
    }

    fun selectAudioTrack(trackId: Int) {
        val value = if (trackId <= 0) "no" else trackId.toString()
        setPropertyString("aid", value)
        val api = lib
        val handle = mpvHandle
        if (api != null && handle != null) refreshTracks(api, handle)
    }

    fun selectAudioTrackByIndex(index: Int) {
        if (index < 0) {
            selectAudioTrack(-1)
        } else {
            val track = _snapshot.value.audioTracks.getOrNull(index) ?: return
            selectAudioTrack(track.id)
        }
    }

    fun selectSubtitleTrack(trackId: Int) {
        val value = if (trackId <= 0) "no" else trackId.toString()
        setPropertyString("sid", value)
        val api = lib
        val handle = mpvHandle
        if (api != null && handle != null) refreshTracks(api, handle)
    }

    fun selectSubtitleTrackByIndex(index: Int) {
        if (index < 0) {
            selectSubtitleTrack(-1)
        } else {
            val track = _snapshot.value.subtitleTracks.getOrNull(index) ?: return
            selectSubtitleTrack(track.id)
        }
    }

    fun addExternalSubtitle(pathOrUri: String, select: Boolean = true) {
        val api = lib ?: return
        val handle = mpvHandle ?: return
        val mode = if (select) "select" else "auto"
        engineLock.withLock {
            command(api, handle, "sub-add", pathOrUri, mode)
            refreshTracks(api, handle)
        }
    }

    fun setSubtitleDelayMs(delayMs: Long) {
        setPropertyDouble("sub-delay", delayMs / 1000.0)
        _snapshot.update { it.copy(subtitleDelayMs = delayMs) }
    }

    fun setVolumePercent(volumePercent: Double) {
        val clamped = volumePercent.coerceIn(0.0, 200.0)
        if (clamped > 0.0) {
            lastVolumeBeforeMute = clamped
        }
        setPropertyDouble("volume", clamped)
        setPropertyFlag("mute", clamped == 0.0)
        _snapshot.update { it.copy(volumePercent = clamped, isMuted = clamped == 0.0) }
    }

    fun toggleMute() {
        val currentlyMuted = _snapshot.value.isMuted
        if (currentlyMuted) {
            val restore = lastVolumeBeforeMute.takeIf { it > 0.0 } ?: 100.0
            setPropertyFlag("mute", false)
            setPropertyDouble("volume", restore)
            _snapshot.update { it.copy(isMuted = false, volumePercent = restore) }
        } else {
            val currentVol = _snapshot.value.volumePercent
            if (currentVol > 0.0) lastVolumeBeforeMute = currentVol
            setPropertyFlag("mute", true)
            _snapshot.update { it.copy(isMuted = true) }
        }
    }

    fun setAnime4KMode(
        mode: DesktopAnime4KMode,
        quality: DesktopAnime4KQuality = _snapshot.value.anime4kQuality,
    ) {
        _snapshot.update { it.copy(anime4kMode = mode, anime4kQuality = quality) }
        val api = lib ?: return
        val handle = mpvHandle ?: return

        engineLock.withLock {
            command(api, handle, "change-list", "glsl-shaders", "clr", "")
            if (mode == DesktopAnime4KMode.OFF) {
                diagnostics.log("MPV", "INFO", "Anime4K shaders cleared")
                return@withLock
            }
            DesktopPaths.ensureBundledShadersInstalled()
            val shaderFiles = resolveAnime4KShaderFiles(mode, quality)
            if (shaderFiles.isEmpty()) {
                diagnostics.log("MPV", "WARN", "Anime4K shaders missing for $mode/$quality")
                return@withLock
            }
            shaderFiles.forEach { file ->
                command(api, handle, "change-list", "glsl-shaders", "append", file.absolutePath)
            }
            diagnostics.log("MPV", "INFO", "Applied Anime4K ${mode.name}/${quality.name} (${shaderFiles.size} shaders)")
        }
    }

    fun setAnime4KMode(modeName: String) {
        val parsed = DesktopAnime4KMode.entries.firstOrNull {
            it.name.equals(modeName, ignoreCase = true) || it.displayName.equals(modeName, ignoreCase = true)
        } ?: DesktopAnime4KMode.OFF
        setAnime4KMode(parsed)
    }

    private fun resolveAnime4KShaderFiles(
        mode: DesktopAnime4KMode,
        quality: DesktopAnime4KQuality,
    ): List<File> {
        if (mode == DesktopAnime4KMode.OFF) return emptyList()
        val dir = DesktopPaths.resolveBundledShadersDir("anime4k") ?: DesktopPaths.anime4kShadersDir
        if (!dir.isDirectory) return emptyList()
        val q = quality.suffix
        val names = mutableListOf("Anime4K_Clamp_Highlights.glsl")
        when (mode) {
            DesktopAnime4KMode.A -> {
                names += "Anime4K_Restore_CNN_$q.glsl"
                names += "Anime4K_Upscale_CNN_x2_$q.glsl"
                names += "Anime4K_AutoDownscalePre_x2.glsl"
                names += "Anime4K_Upscale_CNN_x2_$q.glsl"
            }
            DesktopAnime4KMode.B -> {
                names += "Anime4K_Restore_CNN_Soft_$q.glsl"
                names += "Anime4K_Upscale_CNN_x2_$q.glsl"
                names += "Anime4K_AutoDownscalePre_x2.glsl"
                names += "Anime4K_Upscale_CNN_x2_$q.glsl"
            }
            DesktopAnime4KMode.C -> {
                names += "Anime4K_Upscale_Denoise_CNN_x2_$q.glsl"
                names += "Anime4K_AutoDownscalePre_x2.glsl"
                names += "Anime4K_Upscale_CNN_x2_$q.glsl"
            }
            DesktopAnime4KMode.A_PLUS -> {
                names += "Anime4K_Restore_CNN_$q.glsl"
                names += "Anime4K_Upscale_CNN_x2_$q.glsl"
                names += "Anime4K_AutoDownscalePre_x2.glsl"
                names += "Anime4K_Restore_CNN_$q.glsl"
                names += "Anime4K_Upscale_CNN_x2_$q.glsl"
            }
            DesktopAnime4KMode.B_PLUS -> {
                names += "Anime4K_Restore_CNN_Soft_$q.glsl"
                names += "Anime4K_Upscale_CNN_x2_$q.glsl"
                names += "Anime4K_AutoDownscalePre_x2.glsl"
                names += "Anime4K_Restore_CNN_Soft_$q.glsl"
                names += "Anime4K_Upscale_CNN_x2_$q.glsl"
            }
            DesktopAnime4KMode.C_PLUS -> {
                names += "Anime4K_Upscale_Denoise_CNN_x2_$q.glsl"
                names += "Anime4K_AutoDownscalePre_x2.glsl"
                names += "Anime4K_Restore_CNN_$q.glsl"
                names += "Anime4K_Upscale_CNN_x2_$q.glsl"
            }
            DesktopAnime4KMode.ARTCNN -> {
                names += "Ani4Kv2_ArtCNN_C4F32_i2_CMP.glsl"
            }
            DesktopAnime4KMode.OFF -> Unit
        }
        names += if (quality == DesktopAnime4KQuality.FAST) "Anime4K_Darken_Fast.glsl" else "Anime4K_Darken_HQ.glsl"
        names += if (quality == DesktopAnime4KQuality.FAST) "Anime4K_Thin_Fast.glsl" else "Anime4K_Thin_HQ.glsl"
        val files = names.map { File(dir, it) }
        return if (files.all { it.isFile }) files else emptyList()
    }

    fun setSkipSilence(enabled: Boolean) {
        val api = lib
        val handle = mpvHandle
        if (api != null && handle != null) {
            engineLock.withLock {
                command(
                    api,
                    handle,
                    "af",
                    "set",
                    if (enabled) "silenceremove=stop_periods=-1:stop_duration=0.3:stop_threshold=-40dB" else "",
                )
            }
        }
        _snapshot.update { it.copy(skipSilenceEnabled = enabled) }
    }

    fun setRenderViewportSize(width: Int, height: Int) {
        val w = width.coerceIn(64, 3840)
        val h = height.coerceIn(64, 2160)
        if (w != viewportWidth || h != viewportHeight) {
            viewportWidth = w
            viewportHeight = h
            frameDirty.set(true)
            synchronized(renderWakeLock) { renderWakeLock.notifyAll() }
        }
    }

    private fun handlePlaybackEof() {
        persistSnapshotPositionAsync(resetToZero = true)
        val snap = _snapshot.value
        when {
            snap.repeatMode == LoopMode.ONE && snap.currentIndex in snap.playlist.indices -> {
                setPlaylist(snap.playlist, snap.currentIndex, startPositionMs = 0L, playWhenReady = true)
            }
            snap.currentIndex + 1 < snap.playlist.size -> {
                setPlaylist(snap.playlist, snap.currentIndex + 1, startPositionMs = 0L, playWhenReady = true)
            }
            snap.repeatMode == LoopMode.ALL && snap.playlist.isNotEmpty() -> {
                setPlaylist(snap.playlist, 0, startPositionMs = 0L, playWhenReady = true)
            }
            else -> {
                _snapshot.update {
                    it.copy(isEnded = true, isPlaying = false, isLoading = false, isBuffering = false)
                }
            }
        }
    }

    private fun persistSnapshotPositionAsync(resetToZero: Boolean = false) {
        val snap = _snapshot.value
        val item = snap.currentItem ?: return
        val pos = if (resetToZero) 0L else snap.positionMs
        scope.launch {
            preferencesStore.savePlaybackPosition(item.uri, pos)
        }
    }

    private fun unregisterActiveProxy(keepUrl: String? = null) {
        val prev = activeProxyUrl
        if (prev != null && prev != keepUrl) {
            runCatching { streamingProxy.unregisterUrl(prev) }
            activeProxyUrl = null
        }
    }

    private fun command(api: LibMpvApi, handle: Pointer, vararg args: String): Int =
        api.mpv_command(handle, StringArray(arrayOf(*args)))

    private fun setPropertyString(name: String, value: String) {
        val api = lib ?: return
        val handle = mpvHandle ?: return
        engineLock.withLock {
            api.mpv_set_property_string(handle, name, value)
        }
    }

    private fun setPropertyFlag(name: String, value: Boolean) {
        val api = lib ?: return
        val handle = mpvHandle ?: return
        engineLock.withLock {
            setPropertyFlagInternal(api, handle, name, value)
        }
    }

    private fun setPropertyFlagInternal(api: LibMpvApi, handle: Pointer, name: String, value: Boolean) {
        val mem = Memory(4L).apply { setInt(0L, if (value) 1 else 0) }
        api.mpv_set_property(handle, name, MPV_FORMAT_FLAG, mem)
    }

    private fun setPropertyDouble(name: String, value: Double) {
        val api = lib ?: return
        val handle = mpvHandle ?: return
        engineLock.withLock {
            val mem = Memory(8L).apply { setDouble(0L, value) }
            api.mpv_set_property(handle, name, MPV_FORMAT_DOUBLE, mem)
        }
    }

    private fun getPropertyInt(name: String): Int? {
        val api = lib ?: return null
        val handle = mpvHandle ?: return null
        return engineLock.withLock {
            val mem = Memory(8L)
            val rc = api.mpv_get_property(handle, name, MPV_FORMAT_INT64, mem)
            if (rc >= 0) mem.getLong(0L).toInt() else null
        }
    }

    private fun getPropertyDouble(name: String): Double? {
        val api = lib ?: return null
        val handle = mpvHandle ?: return null
        return engineLock.withLock {
            val mem = Memory(8L)
            val rc = api.mpv_get_property(handle, name, MPV_FORMAT_DOUBLE, mem)
            if (rc >= 0) mem.getDouble(0L) else null
        }
    }

    private fun getPropertyStringInternal(api: LibMpvApi, handle: Pointer, name: String): String? {
        val ptr = api.mpv_get_property_string(handle, name) ?: return null
        return try {
            ptr.getString(0L, "UTF-8")
        } finally {
            api.mpv_free(ptr)
        }
    }

    private fun cStringMemory(text: String): Memory {
        val bytes = text.toByteArray(Charsets.UTF_8)
        return Memory((bytes.size + 1).toLong()).apply {
            write(0L, bytes, 0, bytes.size)
            setByte(bytes.size.toLong(), 0)
        }
    }

    @Synchronized
    fun shutdown() {
        persistSnapshotPositionAsync()
        running.set(false)
        positionPersistJob?.cancel()
        positionPersistJob = null
        unregisterActiveProxy()

        synchronized(renderWakeLock) {
            renderWakeLock.notifyAll()
        }
        val api = lib
        val handle = mpvHandle
        if (api != null && handle != null) {
            runCatching { api.mpv_wakeup(handle) }
        }
        runCatching { renderThread?.join(1_500L) }
        runCatching { eventThread?.join(1_500L) }
        renderThread = null
        eventThread = null

        engineLock.withLock {
            val ctx = renderContext
            if (api != null && ctx != null) {
                runCatching { api.mpv_render_context_set_update_callback(ctx, null, null) }
                runCatching { api.mpv_render_context_free(ctx) }
            }
            renderContext = null
            updateCallbackRef = null
            if (api != null && handle != null) {
                runCatching { api.mpv_terminate_destroy(handle) }
            }
            mpvHandle = null
        }
        _snapshot.update {
            it.copy(
                isInitialized = false,
                isPlaying = false,
                isPaused = true,
            )
        }
        diagnostics.log("MPV", "INFO", "Desktop libmpv shut down")
    }

    private companion object {
        const val DEFAULT_VIEWPORT_WIDTH = 1280
        const val DEFAULT_VIEWPORT_HEIGHT = 720

        const val MPV_FORMAT_NONE = 0
        const val MPV_FORMAT_STRING = 1
        const val MPV_FORMAT_FLAG = 3
        const val MPV_FORMAT_INT64 = 4
        const val MPV_FORMAT_DOUBLE = 5

        const val MPV_EVENT_NONE = 0
        const val MPV_EVENT_SHUTDOWN = 1
        const val MPV_EVENT_LOG_MESSAGE = 2
        const val MPV_EVENT_START_FILE = 6
        const val MPV_EVENT_END_FILE = 7
        const val MPV_EVENT_FILE_LOADED = 8
        const val MPV_EVENT_VIDEO_RECONFIG = 17
        const val MPV_EVENT_PLAYBACK_RESTART = 21
        const val MPV_EVENT_PROPERTY_CHANGE = 22

        const val MPV_END_FILE_REASON_EOF = 0
        const val MPV_END_FILE_REASON_ERROR = 4

        const val MPV_RENDER_PARAM_INVALID = 0
        const val MPV_RENDER_PARAM_API_TYPE = 1
        const val MPV_RENDER_PARAM_ADVANCED_CONTROL = 10
        const val MPV_RENDER_PARAM_BLOCK_FOR_TARGET_TIME = 12
        const val MPV_RENDER_PARAM_SW_SIZE = 17
        const val MPV_RENDER_PARAM_SW_FORMAT = 18
        const val MPV_RENDER_PARAM_SW_STRIDE = 19
        const val MPV_RENDER_PARAM_SW_POINTER = 20

        const val MPV_RENDER_UPDATE_FRAME = 1L
    }
}
