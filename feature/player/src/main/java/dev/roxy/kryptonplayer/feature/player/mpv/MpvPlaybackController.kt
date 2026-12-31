package dev.roxy.kryptonplayer.feature.player.mpv

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.roxy.kryptonplayer.core.common.CrashBreadcrumbs
import dev.roxy.kryptonplayer.core.common.extensions.convertToUTF8
import dev.roxy.kryptonplayer.core.common.extensions.getFilenameFromUri
import dev.roxy.kryptonplayer.core.common.playback.PlaybackController
import dev.roxy.kryptonplayer.core.common.playback.PlaybackEvent
import dev.roxy.kryptonplayer.core.common.playback.PlaybackFailure
import dev.roxy.kryptonplayer.core.common.playback.PlaybackLoopMode
import dev.roxy.kryptonplayer.core.common.playback.PlaybackMediaItem
import dev.roxy.kryptonplayer.core.common.playback.PlaybackStateSnapshot
import dev.roxy.kryptonplayer.core.data.network.extractor.NetworkStreamRoomBridge
import dev.roxy.kryptonplayer.core.data.reporting.MediaDiagnosticsTracker
import dev.roxy.kryptonplayer.core.data.repository.MediaRepository
import dev.roxy.kryptonplayer.core.data.repository.PreferencesRepository
import dev.roxy.kryptonplayer.core.data.tdlib.TelegramStreamingProxy
import dev.roxy.kryptonplayer.core.model.LoopMode
import dev.roxy.kryptonplayer.core.model.Resume
import dev.roxy.kryptonplayer.feature.player.service.PlayerService
import `is`.xyz.mpv.MPVLib
import `is`.xyz.mpv.MPVNode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.charset.Charset
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MpvPlaybackController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val mediaRepository: MediaRepository,
    private val preferencesRepository: PreferencesRepository,
    private val telegramStreamingProxy: TelegramStreamingProxy,
) : PlaybackController, MPVLib.EventObserver {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _state = MutableStateFlow(
        PlaybackStateSnapshot(
            repeatMode = preferencesRepository.playerPreferences.value.loopMode.toPlaybackLoopMode(),
            playbackSpeed = preferencesRepository.playerPreferences.value.defaultPlaybackSpeed,
            isLoudnessGainSupported = true,
        ),
    )
    override val state: StateFlow<PlaybackStateSnapshot> = _state.asStateFlow()

    private val _events = MutableSharedFlow<PlaybackEvent>(
        extraBufferCapacity = 64,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    override val events: SharedFlow<PlaybackEvent> = _events.asSharedFlow()

    private val anime4KManager: Anime4KManager by lazy { Anime4KManager(context) }
    private val hdrToysManager: HdrToysManager by lazy { HdrToysManager(context, PlaybackSession) }

    private var activeProxyUrl: String? = null
    private var loadJob: Job? = null
    private var audioOnlyWatchdogJob: Job? = null
    @Volatile
    private var currentLoadGeneration: Long = 0L
    @Volatile
    private var hasFirstVideoFrameForGen: Long = 0L
    @Volatile
    private var attemptedAudioOnlyRecoveryGen: Long = 0L
    @Volatile
    private var pendingUserSeek: Boolean = false
    @Volatile
    private var isScrubbingMode: Boolean = false
    @Volatile
    private var pausedByCore: Boolean = true
    @Volatile
    private var pausedForCache: Boolean = false
    @Volatile
    private var hasDemuxerCacheDuration: Boolean = false
    @Volatile
    private var lastPositionPersistElapsedMs: Long = 0L
    @Volatile
    private var lastTimePosStateEmitElapsedMs: Long = 0L
    @Volatile
    private var lastCacheStateEmitElapsedMs: Long = 0L
    @Volatile
    private var lastCacheDiagEmitElapsedMs: Long = 0L
    private val watchLock = Any()
    private var activeWatchUri: String? = null
    private var lastActiveWatchTimestampMs: Long? = null
    private var pendingWatchMs: Long = 0L
    private var shuffleOrder: List<Int> = emptyList()
    private var externalSubAppliedForGeneration: Long = -1L

    init {
        PlaybackSession.addObserver(this)
    }

    override fun setPlaylist(
        items: List<PlaybackMediaItem>,
        startIndex: Int,
        startPositionMs: Long,
        playWhenReady: Boolean,
    ) {
        if (items.isEmpty()) {
            stop(clearPlaylist = true)
            return
        }
        flushWatchAndPositionAsync(clearActiveUri = true)
        val safeIndex = startIndex.coerceIn(0, items.lastIndex)
        val prefs = preferencesRepository.playerPreferences.value
        val loopMode = prefs.loopMode.toPlaybackLoopMode()
        shuffleOrder = buildShuffleOrder(items.size, safeIndex)
        externalSubAppliedForGeneration = -1L

        _state.update {
            it.copy(
                playlist = items,
                currentIndex = safeIndex,
                repeatMode = loopMode,
                isEnded = false,
                isIdle = false,
                isLoading = true,
                isPlaying = false,
                currentPositionMs = if (startPositionMs >= 0L) startPositionMs else items[safeIndex].positionMs.coerceAtLeast(0L),
                durationMs = items[safeIndex].durationMs.coerceAtLeast(0L),
                error = null,
            )
        }

        loadJob?.cancel()
        loadJob = scope.launch {
            loadIndex(safeIndex, overrideStartPositionMs = startPositionMs, playWhenReady = playWhenReady)
        }
    }

    override fun addMediaItem(index: Int, item: PlaybackMediaItem) {
        _state.update { current ->
            val mutable = current.playlist.toMutableList()
            val targetIdx = index.coerceIn(0, mutable.size)
            mutable.add(targetIdx, item)
            val newIndex = if (current.currentIndex >= targetIdx && current.playlist.isNotEmpty()) {
                current.currentIndex + 1
            } else {
                current.currentIndex.coerceAtLeast(0)
            }
            shuffleOrder = buildShuffleOrder(mutable.size, newIndex)
            current.copy(playlist = mutable, currentIndex = newIndex)
        }
    }

    override fun moveMediaItem(fromIndex: Int, toIndex: Int) {
        _state.update { current ->
            val list = current.playlist.toMutableList()
            if (fromIndex !in list.indices || toIndex !in list.indices || fromIndex == toIndex) {
                return@update current
            }
            val item = list.removeAt(fromIndex)
            list.add(toIndex, item)
            val updatedCurrent = when (current.currentIndex) {
                fromIndex -> toIndex
                in (toIndex until fromIndex) -> current.currentIndex + 1
                in ((fromIndex + 1)..toIndex) -> current.currentIndex - 1
                else -> current.currentIndex
            }
            shuffleOrder = buildShuffleOrder(list.size, updatedCurrent)
            current.copy(playlist = list, currentIndex = updatedCurrent)
        }
    }

    override fun removeMediaItem(index: Int) {
        val current = _state.value
        if (index !in current.playlist.indices) return
        if (current.playlist.size <= 1) {
            stop(clearPlaylist = true)
            return
        }
        val wasCurrent = index == current.currentIndex
        if (wasCurrent) {
            flushWatchAndPositionAsync(
                mediaId = current.currentItem?.mediaId,
                positionMs = current.currentPositionMs,
                clearActiveUri = true,
            )
        }
        val updatedList = current.playlist.toMutableList().apply { removeAt(index) }
        val nextIndex = when {
            index < current.currentIndex -> current.currentIndex - 1
            else -> current.currentIndex.coerceAtMost(updatedList.lastIndex)
        }
        shuffleOrder = buildShuffleOrder(updatedList.size, nextIndex)
        _state.update {
            it.copy(playlist = updatedList, currentIndex = nextIndex)
        }
        if (wasCurrent) {
            loadJob?.cancel()
            loadJob = scope.launch {
                loadIndex(nextIndex, overrideStartPositionMs = 0L, playWhenReady = current.isPlaying)
            }
        }
    }

    override fun play() {
        val current = _state.value
        if ((current.isEnded || current.isIdle) && current.currentItem != null) {
            val index = current.currentIndex
            if (index in current.playlist.indices) {
                val resumePos = if (current.isEnded) 0L else current.currentPositionMs.coerceAtLeast(0L)
                flushWatchAndPositionAsync(clearActiveUri = true)
                _state.update {
                    it.copy(
                        isEnded = false,
                        isIdle = false,
                        isLoading = true,
                        currentPositionMs = resumePos,
                        error = null,
                    )
                }
                loadJob?.cancel()
                loadJob = scope.launch {
                    loadIndex(index, overrideStartPositionMs = resumePos, playWhenReady = true)
                }
                return
            }
        }
        ensureHeadlessCoreInitialized()
        PlaybackSession.setPropertyBoolean("pause", false)
        PlayerService.start(context)
    }

    override fun pause() {
        PlaybackSession.setPropertyBoolean("pause", true)
        flushWatchAndPositionAsync(clearActiveUri = false)
    }

    override fun togglePlayPause() {
        if (_state.value.isPlaying) pause() else play()
    }

    override fun stop(clearPlaylist: Boolean) {
        loadJob?.cancel()
        loadJob = null
        flushWatchAndPositionAsync(clearActiveUri = true)
        currentLoadGeneration = 0L
        unregisterActiveProxy()
        pausedByCore = true
        hasDemuxerCacheDuration = false
        isScrubbingMode = false
        PlaybackSession.stop()
        _state.update { current ->
            current.copy(
                isIdle = true,
                isLoading = false,
                isBuffering = false,
                isPlaying = false,
                isEnded = false,
                playlist = if (clearPlaylist) emptyList() else current.playlist,
                currentIndex = if (clearPlaylist) -1 else current.currentIndex,
                currentPositionMs = 0L,
                durationMs = 0L,
                bufferedPositionMs = 0L,
                cacheDurationSeconds = 0f,
                cacheSpeedBytesPerSec = 0L,
                videoAspectOverride = if (clearPlaylist) "auto" else current.videoAspectOverride,
                videoTracks = emptyList(),
                audioTracks = emptyList(),
                subtitleTracks = emptyList(),
                error = null,
            )
        }
        PlayerService.stop(context)
    }

    override fun seekTo(positionMs: Long, isUserSeek: Boolean) {
        if (PlaybackSession.state.value.phase != PlaybackPhase.READY) return
        val duration = _state.value.durationMs
        val clamped = if (duration > 0L) positionMs.coerceIn(0L, duration) else positionMs.coerceAtLeast(0L)
        pendingUserSeek = isUserSeek
        if (isUserSeek) {
            CrashBreadcrumbs.recordPlayer(_state.value.currentItem?.title ?: "Media", "Seek ${clamped / 1000}s")
        }
        val seekMode = if (isScrubbingMode) "absolute+keyframes" else "absolute"
        val targetSeconds = clamped / 1000.0
        if (!targetSeconds.isFinite()) return
        PlaybackSession.command("seek", targetSeconds.toString(), seekMode)
        _state.update { it.copy(currentPositionMs = clamped, isEnded = false) }
    }

    override fun seekToItem(index: Int, positionMs: Long) {
        val current = _state.value
        if (index !in current.playlist.indices) return
        flushWatchAndPositionAsync(clearActiveUri = true)
        val keepPlaying = current.isPlaying || !pausedByCore
        _state.update {
            it.copy(
                currentIndex = index,
                isEnded = false,
                isLoading = true,
                currentPositionMs = positionMs.coerceAtLeast(0L),
            )
        }
        loadJob?.cancel()
        loadJob = scope.launch {
            loadIndex(index, overrideStartPositionMs = positionMs.coerceAtLeast(0L), playWhenReady = keepPlaying)
        }
    }

    override fun seekToNext() {
        val current = _state.value
        if (current.playlist.isEmpty()) return
        val nextIndex = if (current.shuffleEnabled && shuffleOrder.isNotEmpty()) {
            val pos = shuffleOrder.indexOf(current.currentIndex)
            if (pos >= 0 && pos < shuffleOrder.lastIndex) {
                shuffleOrder[pos + 1]
            } else if (current.repeatMode == PlaybackLoopMode.ALL) {
                shuffleOrder.first()
            } else {
                return
            }
        } else if (current.currentIndex + 1 < current.playlist.size) {
            current.currentIndex + 1
        } else if (current.repeatMode == PlaybackLoopMode.ALL) {
            0
        } else {
            return
        }
        seekToItem(nextIndex, 0L)
    }

    override fun seekToPrevious() {
        val current = _state.value
        if (current.playlist.isEmpty()) return
        val prevIndex = if (current.shuffleEnabled && shuffleOrder.isNotEmpty()) {
            val pos = shuffleOrder.indexOf(current.currentIndex)
            if (pos > 0) shuffleOrder[pos - 1]
            else if (current.repeatMode == PlaybackLoopMode.ALL) shuffleOrder.last()
            else return
        } else if (current.currentIndex > 0) {
            current.currentIndex - 1
        } else if (current.repeatMode == PlaybackLoopMode.ALL) {
            current.playlist.lastIndex
        } else {
            return
        }
        seekToItem(prevIndex, 0L)
    }

    override fun setPlaybackSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.25f, 4.0f)
        PlaybackSession.setPropertyDouble("speed", clamped.toDouble())
        _state.update { it.copy(playbackSpeed = clamped) }
        updateCurrentItemMetadata { it.copy(playbackSpeed = clamped) }
        _state.value.currentItem?.mediaId?.let { id ->
            scope.launch(Dispatchers.IO) { mediaRepository.updateMediumPlaybackSpeed(id, clamped) }
        }
        _events.tryEmit(PlaybackEvent.PlaybackParametersChanged(clamped))
    }

    override fun setRepeatMode(mode: PlaybackLoopMode) {
        applyLoopFileProperty(mode)
        _state.update { it.copy(repeatMode = mode) }
        scope.launch(Dispatchers.IO) {
            preferencesRepository.updatePlayerPreferences {
                it.copy(
                    loopMode = when (mode) {
                        PlaybackLoopMode.OFF -> LoopMode.OFF
                        PlaybackLoopMode.ONE -> LoopMode.ONE
                        PlaybackLoopMode.ALL -> LoopMode.ALL
                    },
                )
            }
        }
    }

    private fun applyLoopFileProperty(mode: PlaybackLoopMode) {
        PlaybackSession.setPropertyString("loop-file", if (mode == PlaybackLoopMode.ONE) "inf" else "no")
    }

    override fun setShuffleEnabled(enabled: Boolean) {
        val current = _state.value
        if (enabled) {
            shuffleOrder = buildShuffleOrder(current.playlist.size, current.currentIndex)
        }
        _state.update { it.copy(shuffleEnabled = enabled) }
    }

    override fun selectAudioTrack(index: Int) {
        val current = _state.value
        if (index < 0) {
            PlaybackSession.setPropertyString("aid", "no")
        } else {
            val track = current.audioTracks.getOrNull(index) ?: return
            PlaybackSession.setPropertyString("aid", track.id.toString())
        }
        updateCurrentItemMetadata { it.copy(audioTrackIndex = index) }
        CrashBreadcrumbs.recordPlayer(current.currentItem?.title ?: "Media", "Select Audio #$index")
        current.currentItem?.mediaId?.let { mediaId ->
            scope.launch(Dispatchers.IO) { mediaRepository.updateMediumAudioTrack(mediaId, index) }
        }
        refreshTracksFromMpv()
    }

    override fun selectSubtitleTrack(index: Int) {
        val current = _state.value
        if (index < 0) {
            PlaybackSession.setPropertyString("sid", "no")
        } else {
            val track = current.subtitleTracks.getOrNull(index) ?: return
            PlaybackSession.setPropertyString("sub-visibility", MpvLiveSubtitleObserver.effectiveSubVisibility())
            PlaybackSession.setPropertyString("sid", track.id.toString())
        }
        updateCurrentItemMetadata { it.copy(subtitleTrackIndex = index) }
        CrashBreadcrumbs.recordPlayer(current.currentItem?.title ?: "Media", "Select Sub #$index")
        current.currentItem?.mediaId?.let { mediaId ->
            scope.launch(Dispatchers.IO) { mediaRepository.updateMediumSubtitleTrack(mediaId, index) }
        }
        refreshTracksFromMpv()
    }

    override fun addExternalSubtitle(uri: Uri, select: Boolean) {
        val currentItem = _state.value.currentItem
        updateCurrentItemMetadata { item ->
            val updated = (item.externalSubtitles + uri).distinct()
            item.copy(externalSubtitles = updated)
        }
        if (currentItem != null) {
            scope.launch(Dispatchers.IO) {
                mediaRepository.addExternalSubtitleToMedium(currentItem.mediaId, uri)
            }
        }
        scope.launch {
            addExternalSubtitleInternal(uri, select)
        }
    }

    override fun setSubtitleDelayMs(delayMs: Long) {
        PlaybackSession.setPropertyDouble("sub-delay", delayMs / 1000.0)
        _state.update { it.copy(subtitleDelayMs = delayMs) }
        updateCurrentItemMetadata { it.copy(subtitleDelayMs = delayMs) }
        _state.value.currentItem?.mediaId?.let { id ->
            scope.launch(Dispatchers.IO) { mediaRepository.updateSubtitleDelay(id, delayMs) }
        }
    }

    override fun setSubtitleSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.25f, 4.0f)
        PlaybackSession.setPropertyDouble("sub-speed", clamped.toDouble())
        _state.update { it.copy(subtitleSpeed = clamped) }
        updateCurrentItemMetadata { it.copy(subtitleSpeed = clamped) }
        _state.value.currentItem?.mediaId?.let { id ->
            scope.launch(Dispatchers.IO) { mediaRepository.updateSubtitleSpeed(id, clamped) }
        }
    }

    override fun setSkipSilenceEnabled(enabled: Boolean) {
        PlaybackSession.command(
            "af",
            "set",
            if (enabled) "silenceremove=stop_periods=-1:stop_duration=0.3:stop_threshold=-40dB" else "",
        )
        _state.update { it.copy(skipSilenceEnabled = enabled) }
    }

    override fun setLoudnessGainMb(gainMb: Int) {
        val clampedMb = gainMb.coerceIn(0, 2000)
        val prefs = preferencesRepository.playerPreferences.value
        val volumePercent = if (clampedMb <= 0 || !prefs.enableVolumeBoost) {
            100.0
        } else {
            100.0 + (clampedMb / 2000.0) * 250.0
        }
        PlaybackSession.setPropertyDouble("volume", volumePercent)
        _state.update { it.copy(volumeBoostGainMb = clampedMb) }
    }

    override fun setScrubbingMode(enabled: Boolean) {
        if (isScrubbingMode == enabled) return
        isScrubbingMode = enabled
        if (!PlaybackSession.isInitialized) return
        PlaybackSession.setPropertyString("hr-seek", if (enabled) "no" else "yes")
    }

    override fun updateCurrentItemMetadata(transform: (PlaybackMediaItem) -> PlaybackMediaItem) {
        _state.update { current ->
            val idx = current.currentIndex
            if (idx !in current.playlist.indices) return@update current
            val mutable = current.playlist.toMutableList()
            mutable[idx] = transform(mutable[idx])
            current.copy(playlist = mutable)
        }
    }

    override fun setAnime4KMode(mode: String) {
        val parsedMode = Anime4KManager.Mode.entries.firstOrNull {
            it.name.equals(mode, ignoreCase = true) || it.displayName.equals(mode, ignoreCase = true)
        } ?: Anime4KManager.Mode.OFF
        _state.update { it.copy(anime4kMode = parsedMode.name) }
        if (!PlaybackSession.isInitialized) return
        if (parsedMode == Anime4KManager.Mode.OFF) {
            clearAnime4KShaders()
        } else {
            val selection = selectRuntimeStableAnime4K(parsedMode, Anime4KManager.DEFAULT_QUALITY, context)
            if (selection.mode == Anime4KManager.Mode.OFF) {
                clearAnime4KShaders()
            } else {
                applyAnime4KShaderChain(anime4KManager, selection.mode, selection.quality)
            }
        }
    }

    override fun setHdrMode(mode: String) {
        val screenMode = HdrScreenMode.entries.firstOrNull {
            it.name.equals(mode, ignoreCase = true)
        } ?: HdrScreenMode.OFF
        val toysProfile = HdrToysProfile.entries.firstOrNull {
            it.name.equals(mode, ignoreCase = true)
        } ?: HdrToysProfile.OFF
        _state.update { it.copy(hdrMode = mode) }
        if (!PlaybackSession.isInitialized) return
        HdrScreenOutput.applyProperties(screenMode, pipelineReady = false)
        if (toysProfile != HdrToysProfile.OFF) {
            hdrToysManager.apply(toysProfile)
        } else {
            hdrToysManager.clear()
        }
    }

    override fun setVideoAspectOverride(ratio: String) {
        val normalized = normalizeAspectOverride(ratio)
        _state.update { it.copy(videoAspectOverride = normalized) }
        if (!PlaybackSession.isInitialized) return
        applyAspectOverride(normalized)
    }

    override fun setVideoEqualizer(
        brightness: Int,
        contrast: Int,
        gamma: Int,
        saturation: Int,
        hue: Int,
    ) {
        val clampedBrightness = brightness.coerceIn(-100, 100)
        val clampedContrast = contrast.coerceIn(-100, 100)
        val clampedGamma = gamma.coerceIn(-100, 100)
        val clampedSaturation = saturation.coerceIn(-100, 100)
        val clampedHue = hue.coerceIn(-100, 100)
        _state.update {
            it.copy(
                videoBrightness = clampedBrightness,
                videoContrast = clampedContrast,
                videoGamma = clampedGamma,
                videoSaturation = clampedSaturation,
                videoHue = clampedHue,
            )
        }
        if (!PlaybackSession.isInitialized) return
        PlaybackSession.setPropertyInt("brightness", clampedBrightness)
        PlaybackSession.setPropertyInt("contrast", clampedContrast)
        PlaybackSession.setPropertyInt("gamma", clampedGamma)
        PlaybackSession.setPropertyInt("saturation", clampedSaturation)
        PlaybackSession.setPropertyInt("hue", clampedHue)
    }

    override fun resetVideoEqualizer() {
        setVideoEqualizer(
            brightness = 0,
            contrast = 0,
            gamma = 0,
            saturation = 0,
            hue = 0,
        )
    }

    override fun prewarmUri(uri: Uri) {
        telegramStreamingProxy.warmupUriAsync(uri)
    }

    private suspend fun loadIndex(
        index: Int,
        overrideStartPositionMs: Long,
        playWhenReady: Boolean,
    ) {
        val item = _state.value.playlist.getOrNull(index) ?: return
        ensureHeadlessCoreInitialized()
        setScrubbingMode(false)
        val prefs = preferencesRepository.playerPreferences.value
        val videoState = runCatching { mediaRepository.getVideoState(item.mediaId) }.getOrNull()

        val resolvedStartMs = when {
            overrideStartPositionMs >= 0L -> overrideStartPositionMs
            item.positionMs > 0L -> item.positionMs
            prefs.resume == Resume.YES -> videoState?.position ?: 0L
            else -> 0L
        }

        val resolvedItem = if (videoState != null && prefs.rememberSelections) {
            item.copy(
                playbackSpeed = item.playbackSpeed ?: videoState.playbackSpeed,
                audioTrackIndex = item.audioTrackIndex ?: videoState.audioTrackIndex,
                subtitleTrackIndex = item.subtitleTrackIndex ?: videoState.subtitleTrackIndex,
                subtitleDelayMs = item.subtitleDelayMs ?: videoState.subtitleDelayMilliseconds,
                subtitleSpeed = item.subtitleSpeed ?: videoState.subtitleSpeed,
                externalSubtitles = (item.externalSubtitles + videoState.externalSubs).distinct(),
                videoScale = item.videoScale ?: videoState.videoScale,
            )
        } else {
            item
        }
        updateCurrentItemMetadata { resolvedItem }

        val proxyUrl = if (telegramStreamingProxy.shouldProxy(resolvedItem.uri)) {
            withContext(Dispatchers.IO) {
                telegramStreamingProxy.registerUri(resolvedItem.uri)
            }.also { registered ->
                telegramStreamingProxy.prepareUrlAsync(registered)
            }
        } else {
            null
        }
        val startSeconds = resolvedStartMs.takeIf { it > 0L }?.div(1000.0)
        pausedByCore = !playWhenReady
        // Advance generation before tearing down the previous proxy token so any END_FILE
        // emitted by the superseded stream is ignored instead of crashing diagnostics.
        currentLoadGeneration = PlaybackSession.state.value.generation + 1L
        unregisterActiveProxy(keepUrl = proxyUrl)
        activeProxyUrl = proxyUrl

        val targetUriString = proxyUrl ?: resolvedItem.uri.toString()
        val isLocal = resolvedItem.uri.scheme.let { it.equals("file", true) || it.equals("content", true) }
        MediaDiagnosticsTracker.onPlaybackStart(
            title = resolvedItem.title.ifBlank { resolvedItem.uri.lastPathSegment ?: "Unknown" },
            uri = resolvedItem.uri.toString(),
            isLocalFile = isLocal,
        )
        MediaDiagnosticsTracker.onPlaybackStateChanged(
            state = "LOADING",
            playing = playWhenReady,
            positionMs = resolvedStartMs,
            durationMs = resolvedItem.durationMs,
        )
        val loadedGen = PlaybackSession.load(
            playableUri = targetUriString,
            initialPositionSeconds = startSeconds,
            startPaused = !playWhenReady,
            title = resolvedItem.title,
            headers = resolvedItem.httpHeaders,
        )
        if (loadedGen < 0L) {
            currentLoadGeneration = 0L
            pausedByCore = true
            _state.update {
                it.copy(
                    isLoading = false,
                    isBuffering = false,
                    isPlaying = false,
                    isIdle = true,
                    error = PlaybackFailure(
                        message = "Failed to initialize playback engine for this media",
                        errorCodeName = "MPV_LOAD_FAILED",
                        uri = resolvedItem.uri.toString(),
                    ),
                )
            }
            return
        }
        currentLoadGeneration = loadedGen
        applyLoopFileProperty(_state.value.repeatMode)
        if (playWhenReady) {
            PlayerService.start(context)
        }
        _events.tryEmit(PlaybackEvent.MediaItemTransition(resolvedItem, index))
    }

    private fun ensureHeadlessCoreInitialized() {
        if (PlaybackSession.isInitialized) return
        val prefs = preferencesRepository.playerPreferences.value
        val key = MPVView.computeCoreConfigKey(context, prefs)
        PlaybackSession.initialize(
            context = context,
            configDir = context.filesDir.path,
            cacheDir = context.cacheDir.path,
            coreConfigurationKey = key,
            initOptions = { MPVView.applyInitOptions(context, prefs) },
            postInitOptions = {},
            observeProperties = { MPVView.observeDefaultProperties() },
        )
    }

    private suspend fun addExternalSubtitleInternal(uri: Uri, select: Boolean) {
        if (!PlaybackSession.isInitialized) return
        val prefs = preferencesRepository.playerPreferences.value
        val (localPath, title) = withContext(Dispatchers.IO) {
            val charset = prefs.subtitleTextEncoding
                .takeIf { it.isNotBlank() && Charset.isSupported(it) }
                ?.let { Charset.forName(it) }
            val convertedUri = context.convertToUTF8(uri, charset)
            val path = copySubtitleToCacheIfNeeded(convertedUri, uri) ?: convertedUri.toString()
            val name = context.getFilenameFromUri(uri)
            path to name
        }
        val mode = if (select) "select" else "auto"
        if (select) {
            PlaybackSession.setPropertyString("sub-visibility", MpvLiveSubtitleObserver.effectiveSubVisibility())
        }
        PlaybackSession.command("sub-add", localPath, mode, title)
    }

    private fun copySubtitleToCacheIfNeeded(convertedUri: Uri, originalUri: Uri): String? {
        if (convertedUri.scheme.equals("file", ignoreCase = true) && !convertedUri.path.isNullOrBlank()) {
            return convertedUri.path
        }
        if (convertedUri.scheme.equals("http", ignoreCase = true) || convertedUri.scheme.equals("https", ignoreCase = true)) {
            return convertedUri.toString()
        }
        return runCatching {
            val subDir = File(context.cacheDir, "mpv_subs").apply { mkdirs() }
            val name = context.getFilenameFromUri(originalUri).replace(Regex("[^a-zA-Z0-9._-]"), "_")
            val dest = File(subDir, "${System.currentTimeMillis()}_$name")
            context.contentResolver.openInputStream(convertedUri)?.use { input ->
                dest.outputStream().use { output -> input.copyTo(output) }
            }
            dest.takeIf { it.exists() && it.length() > 0 }?.absolutePath
        }.getOrNull()
    }

    private fun unregisterActiveProxy(keepUrl: String? = null) {
        val prev = activeProxyUrl
        if (prev != null && prev != keepUrl) {
            runCatching { telegramStreamingProxy.unregisterUrl(prev) }
            activeProxyUrl = null
        }
    }

    private fun persistCurrentPositionAsync() {
        val current = _state.value
        val item = current.currentItem ?: return
        val pos = current.currentPositionMs
        if (pos <= 0L) return
        scope.launch(Dispatchers.IO) {
            mediaRepository.updateMediumPosition(item.mediaId, pos)
        }
    }

    private fun isActivelyWatchingSnapshot(snapshot: PlaybackStateSnapshot = _state.value): Boolean =
        snapshot.isPlaying &&
            !snapshot.isBuffering &&
            !pausedByCore &&
            !snapshot.isLoading &&
            !snapshot.isEnded &&
            snapshot.currentItem != null

    private fun startOrResumeWatchTracking(mediaId: String) {
        if (mediaId.isBlank()) return
        val now = SystemClock.elapsedRealtime()
        var previousFlush: Pair<String, Long>? = null
        synchronized(watchLock) {
            if (activeWatchUri != null && activeWatchUri != mediaId) {
                accumulateWatchElapsedLocked(now)
                if (pendingWatchMs > 0L) {
                    previousFlush = activeWatchUri!! to pendingWatchMs
                }
                pendingWatchMs = 0L
            }
            activeWatchUri = mediaId
            if (lastActiveWatchTimestampMs == null) {
                lastActiveWatchTimestampMs = now
            }
        }
        previousFlush?.let { (uri, deltaMs) ->
            scope.launch(Dispatchers.IO) { mediaRepository.addWatchDuration(uri, deltaMs) }
        }
    }

    private fun recordWatchTick(mediaId: String) {
        if (mediaId.isBlank()) return
        val now = SystemClock.elapsedRealtime()
        var previousFlush: Pair<String, Long>? = null
        var periodicFlush: Pair<String, Long>? = null
        synchronized(watchLock) {
            if (activeWatchUri != mediaId) {
                if (activeWatchUri != null) {
                    accumulateWatchElapsedLocked(now)
                    if (pendingWatchMs > 0L) {
                        previousFlush = activeWatchUri!! to pendingWatchMs
                    }
                    pendingWatchMs = 0L
                }
                activeWatchUri = mediaId
                lastActiveWatchTimestampMs = now
            } else {
                accumulateWatchElapsedLocked(now)
                if (lastActiveWatchTimestampMs == null) {
                    lastActiveWatchTimestampMs = now
                }
                if (pendingWatchMs >= WATCH_FLUSH_THRESHOLD_MS) {
                    periodicFlush = mediaId to pendingWatchMs
                    pendingWatchMs = 0L
                }
            }
        }
        previousFlush?.let { (uri, deltaMs) ->
            scope.launch(Dispatchers.IO) { mediaRepository.addWatchDuration(uri, deltaMs) }
        }
        periodicFlush?.let { (uri, deltaMs) ->
            scope.launch(Dispatchers.IO) { mediaRepository.addWatchDuration(uri, deltaMs) }
        }
    }

    private fun pauseWatchTimerOnly() {
        val now = SystemClock.elapsedRealtime()
        synchronized(watchLock) {
            accumulateWatchElapsedLocked(now)
            lastActiveWatchTimestampMs = null
        }
    }

    private fun drainPendingWatchDuration(clearActiveUri: Boolean): Pair<String, Long>? {
        val now = SystemClock.elapsedRealtime()
        return synchronized(watchLock) {
            accumulateWatchElapsedLocked(now)
            lastActiveWatchTimestampMs = null
            val uri = activeWatchUri
            val delta = pendingWatchMs
            pendingWatchMs = 0L
            if (clearActiveUri) {
                activeWatchUri = null
            }
            if (uri != null && delta > 0L) uri to delta else null
        }
    }

    private fun flushWatchDurationAsync(clearActiveUri: Boolean = false) {
        val flush = drainPendingWatchDuration(clearActiveUri = clearActiveUri) ?: return
        scope.launch(Dispatchers.IO) {
            mediaRepository.addWatchDuration(flush.first, flush.second)
        }
    }

    private fun flushWatchAndPositionAsync(
        mediaId: String? = _state.value.currentItem?.mediaId,
        positionMs: Long = _state.value.currentPositionMs,
        clearActiveUri: Boolean = false,
    ) {
        val watchFlush = drainPendingWatchDuration(clearActiveUri = clearActiveUri)
        val persistMediaId = mediaId?.takeIf { it.isNotBlank() && positionMs > 0L }
        val activeUriString = _state.value.currentItem?.uri?.toString().orEmpty()
        val isRemoteHttpStream = (activeUriString.startsWith("http://", true) || activeUriString.startsWith("https://", true)) &&
            !activeUriString.startsWith("http://127.0.0.1:", true) &&
            !activeUriString.startsWith("http://localhost:", true)
        val canonicalRemoteKey = if (isRemoteHttpStream && positionMs > 0L) {
            activeUriString.trim().trimEnd('/').lowercase(java.util.Locale.US)
        } else {
            null
        }
        val persistDurationMs = _state.value.durationMs.coerceAtLeast(0L)
        if (watchFlush == null && persistMediaId == null && canonicalRemoteKey == null) return
        scope.launch(Dispatchers.IO) {
            if (watchFlush != null) {
                mediaRepository.addWatchDuration(watchFlush.first, watchFlush.second)
            }
            if (persistMediaId != null) {
                mediaRepository.updateMediumPosition(persistMediaId, positionMs)
            }
            if (canonicalRemoteKey != null) {
                NetworkStreamRoomBridge.updatePlaybackPosition(
                    context = context,
                    canonicalUrl = canonicalRemoteKey,
                    positionMs = positionMs,
                    durationMs = persistDurationMs,
                    playedAtMs = System.currentTimeMillis(),
                )
            }
        }
    }

    private fun accumulateWatchElapsedLocked(nowElapsedMs: Long) {
        val last = lastActiveWatchTimestampMs ?: return
        if (activeWatchUri == null) {
            lastActiveWatchTimestampMs = null
            return
        }
        val delta = (nowElapsedMs - last).coerceIn(0L, MAX_WATCH_TICK_DELTA_MS)
        pendingWatchMs += delta
        lastActiveWatchTimestampMs = nowElapsedMs
    }

    private fun refreshTracksFromMpv(trackListNode: MPVNode? = null) {
        val node = trackListNode ?: PlaybackSession.getPropertyNode("track-list") ?: return
        val parsed = MpvTrackSelector.parseTrackList(node)
        val selectedVideo = parsed.videoTracks.firstOrNull { it.isSelected }
        val selectedAudio = parsed.audioTracks.firstOrNull { it.isSelected }
        _state.update {
            it.copy(
                videoTracks = parsed.videoTracks,
                audioTracks = parsed.audioTracks,
                subtitleTracks = parsed.subtitleTracks,
                videoCodec = selectedVideo?.codec ?: it.videoCodec,
                audioCodec = selectedAudio?.codec ?: it.audioCodec,
                videoWidth = selectedVideo?.width?.takeIf { w -> w > 0 } ?: it.videoWidth,
                videoHeight = selectedVideo?.height?.takeIf { h -> h > 0 } ?: it.videoHeight,
                containerFps = selectedVideo?.fps?.takeIf { fps -> fps > 0f } ?: it.containerFps,
                audioChannels = selectedAudio?.channels ?: it.audioChannels,
                audioSampleRate = selectedAudio?.sampleRate ?: it.audioSampleRate,
            )
        }
        val trackSummary = buildList {
            parsed.videoTracks.forEach { t ->
                add("V#${t.id} ${t.codec ?: "?"} ${t.width}x${t.height} sel=${t.isSelected}")
            }
            parsed.audioTracks.forEach { t ->
                add("A#${t.id} ${t.codec ?: "?"} ${t.channels}ch ${t.language ?: ""} sel=${t.isSelected}".trim())
            }
            parsed.subtitleTracks.forEach { t ->
                add("S#${t.id} ${t.codec ?: "?"} ${t.language ?: ""} sel=${t.isSelected}".trim())
            }
        }
        MediaDiagnosticsTracker.updateMpvTracks(trackSummary)
        _events.tryEmit(PlaybackEvent.TracksChanged)
    }

    private fun scheduleAudioOnlyWatchdog(generation: Long) {
        audioOnlyWatchdogJob?.cancel()
        audioOnlyWatchdogJob = scope.launch {
            delay(1_400L)
            if (generation != currentLoadGeneration) return@launch
            val snap = _state.value
            val sessionSnap = PlaybackSession.state.value
            if (!snap.isPlaying || !sessionSnap.surfaceAttached || snap.videoTracks.isEmpty()) {
                return@launch
            }
            val voConfigured = PlaybackSession.getPropertyBoolean("vo-configured")
            if (hasFirstVideoFrameForGen == generation && snap.videoWidth > 0 && voConfigured != false) {
                return@launch
            }
            if (snap.videoWidth > 0 && voConfigured == true) {
                return@launch
            }

            val curVo = PlaybackSession.getPropertyString("vo") ?: "unknown"
            val curVid = PlaybackSession.getPropertyString("vid") ?: "auto"
            val curHwdec = PlaybackSession.getPropertyString("hwdec-current") ?: "none"
            val hwdecOpt = PlaybackSession.getPropertyString("hwdec") ?: "unknown"
            val reason = "Audio active without video frame (res=${snap.videoWidth}x${snap.videoHeight}, vo=$curVo, voConfigured=$voConfigured, vid=$curVid, hwdec=$curHwdec [opt=$hwdecOpt], videoTracks=${snap.videoTracks.size})"
            MediaDiagnosticsTracker.recordAudioOnlyAnomaly(reason)
            CrashBreadcrumbs.recordError("MPV", reason)

            if (attemptedAudioOnlyRecoveryGen == generation) return@launch
            attemptedAudioOnlyRecoveryGen = generation

            // Step 1: re-select video track cleanly on the active attached surface
            PlaybackSession.setPropertyString("vid", "no")
            PlaybackSession.setPropertyString("vid", "auto")
            delay(700L)
            if (generation != currentLoadGeneration) return@launch

            val afterVidW = PlaybackSession.getPropertyInt("video-params/w") ?: _state.value.videoWidth
            val afterConfigured = PlaybackSession.getPropertyBoolean("vo-configured")
            if ((afterVidW <= 0 || afterConfigured == false) && hwdecOpt.contains("mediacodec") && !hwdecOpt.startsWith("no")) {
                PlaybackSession.setPropertyString("hwdec", "mediacodec-copy,no")
                PlaybackSession.setPropertyString("vid", "no")
                PlaybackSession.setPropertyString("vid", "auto")
                MediaDiagnosticsTracker.recordEvent("AUDIO_ONLY_AUTO_RECOVER: Switched hwdec=$hwdecOpt -> mediacodec-copy,no")
                CrashBreadcrumbs.recordSystem("MPV", "Audio-only auto-recover: switched hwdec to mediacodec-copy,no")
            }
        }
    }

    private fun applyPostLoadPreferences(generation: Long) {
        if (generation <= 0L || generation != currentLoadGeneration) return
        val item = _state.value.currentItem ?: return
        val prefs = preferencesRepository.playerPreferences.value

        item.playbackSpeed?.takeIf { it > 0f }?.let { speed ->
            PlaybackSession.setPropertyDouble("speed", speed.toDouble())
        } ?: run {
            PlaybackSession.setPropertyDouble("speed", prefs.defaultPlaybackSpeed.toDouble())
        }

        item.subtitleDelayMs?.let { delayMs ->
            PlaybackSession.setPropertyDouble("sub-delay", delayMs / 1000.0)
        }
        item.subtitleSpeed?.let { speed ->
            PlaybackSession.setPropertyDouble("sub-speed", speed.toDouble())
        }
        PlaybackSession.setPropertyString("sub-visibility", MpvLiveSubtitleObserver.effectiveSubVisibility())
        setLoudnessGainMb(_state.value.volumeBoostGainMb)
        if (_state.value.skipSilenceEnabled) {
            setSkipSilenceEnabled(true)
        }
        val currentSnap = _state.value
        applyAspectOverride(currentSnap.videoAspectOverride)
        PlaybackSession.setPropertyInt("brightness", currentSnap.videoBrightness)
        PlaybackSession.setPropertyInt("contrast", currentSnap.videoContrast)
        PlaybackSession.setPropertyInt("gamma", currentSnap.videoGamma)
        PlaybackSession.setPropertyInt("saturation", currentSnap.videoSaturation)
        PlaybackSession.setPropertyInt("hue", currentSnap.videoHue)

        if (externalSubAppliedForGeneration != generation) {
            externalSubAppliedForGeneration = generation
            scope.launch {
                if (generation != currentLoadGeneration) return@launch
                item.externalSubtitles.forEachIndexed { idx, subUri ->
                    if (generation != currentLoadGeneration) return@launch
                    addExternalSubtitleInternal(subUri, select = idx == 0 && item.subtitleTrackIndex == null)
                }
            }
        }

        val trackNode = PlaybackSession.getPropertyNode("track-list")
        val parsed = MpvTrackSelector.parseTrackList(trackNode)
        if (prefs.rememberSelections) {
            item.audioTrackIndex?.let { audioIdx ->
                if (audioIdx < 0) {
                    PlaybackSession.setPropertyString("aid", "no")
                } else {
                    parsed.audioTracks.getOrNull(audioIdx)?.let {
                        PlaybackSession.setPropertyString("aid", it.id.toString())
                    }
                }
            }
            item.subtitleTrackIndex?.let { subIdx ->
                if (subIdx < 0) {
                    PlaybackSession.setPropertyString("sid", "no")
                } else {
                    parsed.subtitleTracks.getOrNull(subIdx)?.let {
                        PlaybackSession.setPropertyString("sid", it.id.toString())
                    }
                }
            }
        }

        scope.launch(Dispatchers.IO) {
            mediaRepository.updateMediumLastPlayedTime(item.mediaId, System.currentTimeMillis())
        }
        if (generation == currentLoadGeneration) {
            refreshTracksFromMpv()
        }
    }

    override fun eventProperty(property: String) = Unit

    override fun eventProperty(property: String, value: Long) {
        when (property) {
            "video-params/w" -> _state.update {
                val w = value.toInt()
                if (w > 0 && it.videoHeight > 0) _events.tryEmit(PlaybackEvent.VideoSizeChanged(w, it.videoHeight))
                it.copy(videoWidth = w)
            }
            "video-params/h" -> _state.update {
                val h = value.toInt()
                if (it.videoWidth > 0 && h > 0) _events.tryEmit(PlaybackEvent.VideoSizeChanged(it.videoWidth, h))
                it.copy(videoHeight = h)
            }
            "video-bitrate" -> _state.update { it.copy(videoBitrate = value.toInt()) }
            "audio-bitrate" -> _state.update { it.copy(audioBitrate = value.toInt()) }
            "cache-speed" -> {
                val now = SystemClock.elapsedRealtime()
                val speed = value.coerceAtLeast(0L)
                if (now - lastCacheStateEmitElapsedMs >= 500L || speed == 0L) {
                    lastCacheStateEmitElapsedMs = now
                    _state.update { it.copy(cacheSpeedBytesPerSec = speed) }
                }
            }
        }
    }

    override fun eventProperty(property: String, value: Boolean) {
        when (property) {
            "pause" -> {
                val prevPlaying = _state.value.isPlaying
                pausedByCore = value
                val nowPlaying = !value && !pausedForCache && !_state.value.isLoading && !_state.value.isEnded
                _state.update { it.copy(isPlaying = nowPlaying) }
                if (nowPlaying && !pausedByCore && !pausedForCache) {
                    _state.value.currentItem?.mediaId?.let(::startOrResumeWatchTracking)
                    if (prevPlaying != nowPlaying) {
                        MediaDiagnosticsTracker.onPlaybackStateChanged(
                            state = "PLAYING",
                            playing = true,
                            positionMs = _state.value.currentPositionMs,
                            durationMs = _state.value.durationMs,
                        )
                        _events.tryEmit(PlaybackEvent.IsPlayingChanged(true))
                    }
                } else {
                    if (prevPlaying != nowPlaying) {
                        MediaDiagnosticsTracker.onPlaybackStateChanged(
                            state = "PAUSED",
                            playing = false,
                            positionMs = _state.value.currentPositionMs,
                            durationMs = _state.value.durationMs,
                        )
                        _events.tryEmit(PlaybackEvent.IsPlayingChanged(false))
                        flushWatchAndPositionAsync(clearActiveUri = false)
                    } else {
                        flushWatchDurationAsync(clearActiveUri = false)
                    }
                }
            }
            "paused-for-cache" -> {
                val prevPlaying = _state.value.isPlaying
                pausedForCache = value
                MediaDiagnosticsTracker.updateMpvEngineState(pausedForCache = value)
                val nowPlaying = !pausedByCore && !value && !_state.value.isLoading && !_state.value.isEnded
                _state.update { it.copy(isBuffering = value, isPlaying = nowPlaying) }
                if (nowPlaying && !pausedByCore && !pausedForCache) {
                    _state.value.currentItem?.mediaId?.let(::startOrResumeWatchTracking)
                } else {
                    flushWatchDurationAsync(clearActiveUri = false)
                }
                if (prevPlaying != nowPlaying) {
                    _events.tryEmit(PlaybackEvent.IsPlayingChanged(nowPlaying))
                }
            }
            "vo-configured" -> {
                MediaDiagnosticsTracker.updateMpvEngineState(voConfigured = value)
            }
        }
    }

    override fun eventProperty(property: String, value: String) {
        when (property) {
            "video-codec" -> {
                _state.update { it.copy(videoCodec = value) }
                val snap = _state.value
                MediaDiagnosticsTracker.onVideoFormatChanged(value, snap.videoWidth, snap.videoHeight, snap.containerFps)
            }
            "audio-codec" -> {
                _state.update { it.copy(audioCodec = value) }
                val snap = _state.value
                MediaDiagnosticsTracker.onAudioFormatChanged(value, snap.audioChannels, snap.audioSampleRate)
            }
            "vo" -> MediaDiagnosticsTracker.updateMpvEngineState(vo = value)
            "hwdec" -> MediaDiagnosticsTracker.updateMpvEngineState(hwdecOption = value)
            "hwdec-current" -> {
                _state.update { it.copy(hwdecCurrent = value) }
                MediaDiagnosticsTracker.updateMpvEngineState(hwdecCurrent = value)
            }
            "video-params/gamma" -> _state.update { it.copy(colorTransfer = value) }
            "vid" -> MediaDiagnosticsTracker.updateMpvEngineState(selectedVid = value)
            "aid" -> {
                MediaDiagnosticsTracker.updateMpvEngineState(selectedAid = value)
                refreshTracksFromMpv()
            }
            "sid" -> {
                MediaDiagnosticsTracker.updateMpvEngineState(selectedSid = value)
                refreshTracksFromMpv()
            }
        }
    }

    override fun eventProperty(property: String, value: Double) {
        when (property) {
            "time-pos" -> {
                val posMs = (value * 1000.0).toLong().coerceAtLeast(0L)
                val now = SystemClock.elapsedRealtime()
                val prevPosMs = _state.value.currentPositionMs
                if (now - lastTimePosStateEmitElapsedMs >= 100L || posMs == 0L || kotlin.math.abs(posMs - prevPosMs) >= 900L) {
                    lastTimePosStateEmitElapsedMs = now
                    _state.update { it.copy(currentPositionMs = posMs) }
                }
                val snap = _state.value
                if (isActivelyWatchingSnapshot(snap)) {
                    snap.currentItem?.mediaId?.let(::recordWatchTick)
                } else {
                    pauseWatchTimerOnly()
                }
                if (now - lastPositionPersistElapsedMs >= 3000L) {
                    lastPositionPersistElapsedMs = now
                    persistCurrentPositionAsync()
                }
            }
            "duration" -> {
                val durMs = (value * 1000.0).toLong().coerceAtLeast(0L)
                _state.update { it.copy(durationMs = durMs) }
            }
            "demuxer-cache-duration" -> {
                val cacheSec = value.takeIf { it.isFinite() && it >= 0.0 }?.toFloat() ?: 0f
                val cacheMs = (cacheSec * 1000.0).toLong().coerceAtLeast(0L)
                hasDemuxerCacheDuration = true
                val now = SystemClock.elapsedRealtime()
                if (now - lastCacheDiagEmitElapsedMs >= 1000L) {
                    lastCacheDiagEmitElapsedMs = now
                    MediaDiagnosticsTracker.updateMpvEngineState(demuxerCacheSecs = cacheSec.toDouble())
                }
                if (now - lastCacheStateEmitElapsedMs >= 500L || pausedForCache) {
                    lastCacheStateEmitElapsedMs = now
                    _state.update {
                        it.copy(
                            cacheDurationSeconds = cacheSec,
                            bufferedPositionMs = it.currentPositionMs + cacheMs,
                        )
                    }
                }
            }
            "demuxer-cache-time" -> {
                // libmpv demuxer-cache-time is an absolute timestamp (seconds), not a relative duration ahead.
                val cacheEndMs = value.takeIf { it.isFinite() && it >= 0.0 }?.let { (it * 1000.0).toLong() } ?: 0L
                val now = SystemClock.elapsedRealtime()
                if (now - lastCacheStateEmitElapsedMs >= 500L || pausedForCache) {
                    lastCacheStateEmitElapsedMs = now
                    _state.update { current ->
                        val resolvedBuffered = maxOf(cacheEndMs, current.currentPositionMs)
                        if (hasDemuxerCacheDuration) {
                            current.copy(bufferedPositionMs = resolvedBuffered)
                        } else {
                            val fallbackSec = ((resolvedBuffered - current.currentPositionMs).coerceAtLeast(0L)) / 1000f
                            if (now - lastCacheDiagEmitElapsedMs >= 1000L) {
                                lastCacheDiagEmitElapsedMs = now
                                MediaDiagnosticsTracker.updateMpvEngineState(demuxerCacheSecs = fallbackSec.toDouble())
                            }
                            current.copy(
                                bufferedPositionMs = resolvedBuffered,
                                cacheDurationSeconds = fallbackSec,
                            )
                        }
                    }
                }
            }
            "speed" -> {
                val speed = value.toFloat()
                _state.update { it.copy(playbackSpeed = speed) }
                _events.tryEmit(PlaybackEvent.PlaybackParametersChanged(speed))
            }
            "video-params/aspect" -> _state.update { it.copy(videoAspectRatio = value.toFloat()) }
            "container-fps" -> _state.update { it.copy(containerFps = value.toFloat()) }
            "cache-speed" -> {
                val now = SystemClock.elapsedRealtime()
                val speed = value.takeIf { v -> v.isFinite() && v >= 0.0 }?.toLong() ?: 0L
                if (now - lastCacheStateEmitElapsedMs >= 500L || speed == 0L) {
                    lastCacheStateEmitElapsedMs = now
                    _state.update { it.copy(cacheSpeedBytesPerSec = speed) }
                }
            }
        }
    }

    override fun eventProperty(property: String, value: MPVNode) {
        if (property == "track-list") {
            refreshTracksFromMpv(value)
        }
    }

    override fun event(eventId: Int, data: MPVNode) {
        when (eventId) {
            MPVLib.MpvEvent.MPV_EVENT_START_FILE -> {
                val sessionGen = PlaybackSession.state.value.generation
                if (currentLoadGeneration <= 0L || sessionGen != currentLoadGeneration) {
                    return
                }
                audioOnlyWatchdogJob?.cancel()
                pauseWatchTimerOnly()
                hasDemuxerCacheDuration = false
                _state.update {
                    it.copy(
                        isLoading = true,
                        isIdle = false,
                        isEnded = false,
                        bufferedPositionMs = 0L,
                        cacheDurationSeconds = 0f,
                        cacheSpeedBytesPerSec = 0L,
                        error = null,
                    )
                }
            }
            MPVLib.MpvEvent.MPV_EVENT_FILE_LOADED -> {
                val gen = PlaybackSession.state.value.generation
                if (currentLoadGeneration <= 0L || gen != currentLoadGeneration) {
                    return
                }
                val prevPlaying = _state.value.isPlaying
                val nowPlaying = !pausedByCore && !pausedForCache
                _state.update {
                    it.copy(
                        isInitialized = true,
                        isLoading = false,
                        isIdle = false,
                        isBuffering = pausedForCache,
                        isPlaying = nowPlaying,
                        error = null,
                    )
                }
                if (nowPlaying) {
                    _state.value.currentItem?.mediaId?.let(::startOrResumeWatchTracking)
                } else {
                    pauseWatchTimerOnly()
                }
                MediaDiagnosticsTracker.onPlaybackStateChanged(
                    state = if (nowPlaying) "PLAYING" else "READY",
                    playing = nowPlaying,
                    positionMs = _state.value.currentPositionMs,
                    durationMs = _state.value.durationMs,
                )
                if (!prevPlaying && nowPlaying) {
                    _events.tryEmit(PlaybackEvent.IsPlayingChanged(true))
                }
                scope.launch {
                    applyPostLoadPreferences(gen)
                    scheduleAudioOnlyWatchdog(gen)
                }
            }
            MPVLib.MpvEvent.MPV_EVENT_VIDEO_RECONFIG -> {
                val w = PlaybackSession.getPropertyInt("video-params/w") ?: 0
                val h = PlaybackSession.getPropertyInt("video-params/h") ?: 0
                val aspect = PlaybackSession.getPropertyDouble("video-params/aspect")?.toFloat() ?: 0f
                _state.update {
                    it.copy(
                        videoWidth = if (w > 0) w else it.videoWidth,
                        videoHeight = if (h > 0) h else it.videoHeight,
                        videoAspectRatio = if (aspect > 0f) aspect else it.videoAspectRatio,
                    )
                }
                if (w > 0 && h > 0) {
                    hasFirstVideoFrameForGen = currentLoadGeneration
                    MediaDiagnosticsTracker.recordAudioOnlyAnomaly("")
                    MediaDiagnosticsTracker.updateMpvEngineState(
                        firstFrameRendered = true,
                        voConfigured = true,
                    )
                    MediaDiagnosticsTracker.onVideoFormatChanged(_state.value.videoCodec, w, h, _state.value.containerFps)
                    _events.tryEmit(PlaybackEvent.VideoSizeChanged(w, h))
                }
                _events.tryEmit(PlaybackEvent.FirstFrameRendered)
            }
            MPVLib.MpvEvent.MPV_EVENT_PLAYBACK_RESTART -> {
                if (pendingUserSeek) {
                    val user = pendingUserSeek
                    pendingUserSeek = false
                    _events.tryEmit(PlaybackEvent.SeekCompleted(_state.value.currentPositionMs, user))
                }
                _events.tryEmit(PlaybackEvent.FirstFrameRendered)
            }
            MPVLib.MpvEvent.MPV_EVENT_SEEK -> {
                // Seek initiated; PLAYBACK_RESTART signals seek settle
            }
            MPVLib.MpvEvent.MPV_EVENT_END_FILE -> {
                val sessionState = PlaybackSession.state.value
                if (sessionState.phase == PlaybackPhase.STOPPING ||
                    currentLoadGeneration <= 0L ||
                    sessionState.generation != currentLoadGeneration
                ) {
                    return
                }
                when (PlaybackSession.parseEndFileReason(data)) {
                    MpvEndFileReason.EOF -> {
                        val handledGen = currentLoadGeneration
                        scope.launch {
                            if (handledGen != currentLoadGeneration) return@launch
                            val current = _state.value
                            val completedId = current.currentItem?.mediaId
                            val watchFlush = drainPendingWatchDuration(clearActiveUri = true)
                            if (watchFlush != null || completedId != null) {
                                scope.launch(Dispatchers.IO) {
                                    if (watchFlush != null) {
                                        mediaRepository.addWatchDuration(watchFlush.first, watchFlush.second)
                                    }
                                    if (completedId != null) {
                                        mediaRepository.updateMediumPosition(completedId, 0L)
                                    }
                                }
                            }
                            _state.update { it.copy(currentPositionMs = 0L) }
                            when {
                                current.repeatMode == PlaybackLoopMode.ONE -> seekToItem(current.currentIndex, 0L)
                                current.hasNext -> seekToNext()
                                current.repeatMode == PlaybackLoopMode.ALL && current.playlist.isNotEmpty() -> {
                                    val firstIdx = if (current.shuffleEnabled && shuffleOrder.isNotEmpty()) shuffleOrder.first() else 0
                                    seekToItem(firstIdx, 0L)
                                }
                                else -> {
                                    _state.update {
                                        it.copy(isEnded = true, isPlaying = false, isLoading = false, isBuffering = false)
                                    }
                                    _events.tryEmit(PlaybackEvent.IsPlayingChanged(false))
                                    _events.tryEmit(PlaybackEvent.PlaybackEnded)
                                }
                            }
                        }
                    }
                    MpvEndFileReason.ERROR -> {
                        flushWatchAndPositionAsync(clearActiveUri = true)
                        val msg = PlaybackSession.parseEndFileError(data) ?: "Playback error occurred"
                        val failure = PlaybackFailure(
                            message = msg,
                            uri = _state.value.currentItem?.uri?.toString(),
                        )
                        MediaDiagnosticsTracker.onPlaybackError(
                            errorCodeName = "MPV_END_FILE_ERROR",
                            errorCode = -1,
                            message = msg,
                            cause = null,
                        )
                        MediaDiagnosticsTracker.onPlaybackStateChanged(
                            state = "ERROR",
                            playing = false,
                            positionMs = _state.value.currentPositionMs,
                            durationMs = _state.value.durationMs,
                        )
                        _state.update {
                            it.copy(isLoading = false, isBuffering = false, isPlaying = false, error = failure)
                        }
                        _events.tryEmit(PlaybackEvent.Error(failure))
                    }
                    else -> Unit
                }
            }
            MPVLib.MpvEvent.MPV_EVENT_SHUTDOWN -> {
                flushWatchAndPositionAsync(clearActiveUri = true)
            }
        }
    }

    private fun buildShuffleOrder(size: Int, anchorIndex: Int): List<Int> {
        if (size <= 0) return emptyList()
        val others = (0 until size).filter { it != anchorIndex }.shuffled()
        return if (anchorIndex in 0 until size) listOf(anchorIndex) + others else others
    }

    private fun LoopMode.toPlaybackLoopMode(): PlaybackLoopMode = when (this) {
        LoopMode.OFF -> PlaybackLoopMode.OFF
        LoopMode.ONE -> PlaybackLoopMode.ONE
        LoopMode.ALL -> PlaybackLoopMode.ALL
    }

    private fun normalizeAspectOverride(raw: String): String {
        val trimmed = raw.trim().lowercase()
        return when (trimmed) {
            "", "auto", "-1", "no", "default" -> "auto"
            else -> trimmed
        }
    }

    private fun applyAspectOverride(normalized: String) {
        if (normalized == "auto" || normalized == "-1" || normalized == "no" || normalized == "default") {
            PlaybackSession.setPropertyString("video-aspect-override", "no")
        } else {
            val ratio = resolveAspectOverrideDouble(normalized)
            if (ratio > 0.0) {
                PlaybackSession.setPropertyDouble("video-aspect-override", ratio)
            } else {
                PlaybackSession.setPropertyString("video-aspect-override", "no")
            }
        }
    }

    private fun resolveAspectOverrideDouble(normalized: String): Double = when (normalized) {
        "auto", "-1", "no", "default" -> -1.0
        "16:9" -> 16.0 / 9.0
        "16:10" -> 16.0 / 10.0
        "4:3" -> 4.0 / 3.0
        "1:1" -> 1.0
        "2.35:1" -> 2.35
        "21:9" -> 21.0 / 9.0
        "18:9" -> 18.0 / 9.0
        "19.5:9" -> 19.5 / 9.0
        "5:4" -> 5.0 / 4.0
        "9:16" -> 9.0 / 16.0
        else -> {
            if (normalized.contains(':')) {
                val parts = normalized.split(':')
                val w = parts.getOrNull(0)?.toDoubleOrNull()
                val h = parts.getOrNull(1)?.toDoubleOrNull()
                if (w != null && h != null && w > 0.0 && h > 0.0) w / h else -1.0
            } else {
                normalized.toDoubleOrNull()?.takeIf { it > 0.0 } ?: -1.0
            }
        }
    }

    private companion object {
        const val WATCH_FLUSH_THRESHOLD_MS = 5_000L
        const val MAX_WATCH_TICK_DELTA_MS = 15_000L
    }
}
