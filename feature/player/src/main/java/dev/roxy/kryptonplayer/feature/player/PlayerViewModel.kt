package dev.roxy.kryptonplayer.feature.player

import android.net.Uri
import androidx.compose.runtime.Stable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.roxy.kryptonplayer.core.data.repository.MediaRepository
import dev.roxy.kryptonplayer.core.data.repository.PreferencesRepository
import dev.roxy.kryptonplayer.core.domain.GetSortedPlaylistUseCase
import dev.roxy.kryptonplayer.core.model.ApplicationPreferences
import dev.roxy.kryptonplayer.core.model.LoopMode
import dev.roxy.kryptonplayer.core.model.PlayerPreferences
import dev.roxy.kryptonplayer.core.model.Video
import dev.roxy.kryptonplayer.core.model.VideoContentScale
import dev.roxy.kryptonplayer.feature.player.state.SubtitleOptionsEvent
import dev.roxy.kryptonplayer.feature.player.state.VideoZoomEvent
import javax.inject.Inject
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import android.content.Context
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

import androidx.lifecycle.SavedStateHandle
import dev.roxy.kryptonplayer.core.data.network.SyncWebSocketClient
import dev.roxy.kryptonplayer.core.data.network.models.SyncMember
import dev.roxy.kryptonplayer.core.data.repository.WatchPartyRepository
import dev.roxy.kryptonplayer.core.data.lyrics.LyricsRepository
import dev.roxy.kryptonplayer.core.data.lyrics.LyricsUiState
import dev.roxy.kryptonplayer.core.data.modules.KryptonModuleRegistry
import dev.roxy.kryptonplayer.feature.player.ui.SubtitleAnimationConfig
import dev.roxy.kryptonplayer.feature.player.ui.resolveSubtitleAnimationConfig

import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

@HiltViewModel
class PlayerViewModel @Inject constructor(
    private val mediaRepository: MediaRepository,
    private val preferencesRepository: PreferencesRepository,
    private val getSortedPlaylistUseCase: GetSortedPlaylistUseCase,
    private val syncWebSocketClient: SyncWebSocketClient,
    private val watchPartyRepository: WatchPartyRepository,
    private val savedStateHandle: SavedStateHandle,
    private val onlineSubtitleRepository: dev.roxy.kryptonplayer.core.data.repository.OnlineSubtitleRepository,
    private val subtitleTranslator: dev.roxy.kryptonplayer.core.data.subtitles.SubtitleTranslator,
    private val usbMediaServer: dev.roxy.kryptonplayer.core.data.server.UsbMediaServer,
    private val usbConnectionHelper: dev.roxy.kryptonplayer.core.data.server.UsbConnectionHelper,
    private val bookmarkRepository: dev.roxy.kryptonplayer.core.data.repository.BookmarkRepository,
    private val tmdbRepository: dev.roxy.kryptonplayer.core.data.repository.TmdbRepository,
    private val soundtrackRepository: dev.roxy.kryptonplayer.core.data.repository.SoundtrackRepository,
    private val imdbSuggestApi: dev.roxy.kryptonplayer.core.data.network.subtitles.ImdbSuggestApi,
    private val lyricsRepository: dev.roxy.kryptonplayer.core.data.lyrics.LyricsRepository,
    private val lyricsTranslator: dev.roxy.kryptonplayer.core.data.lyrics.LyricsTranslator,
    private val introSkipRepository: dev.roxy.kryptonplayer.core.data.skip.IntroSkipRepository,
    val telegramLikedRepository: dev.roxy.kryptonplayer.core.data.repository.TelegramLikedRepository,
    private val moduleRegistry: KryptonModuleRegistry,
) : ViewModel() {

    val activeSubtitleAnimConfig: StateFlow<SubtitleAnimationConfig?> =
        moduleRegistry.activeSubtitleModule
            .map { resolveSubtitleAnimationConfig(it) }
            .distinctUntilChanged()
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000L),
                initialValue = resolveSubtitleAnimationConfig(moduleRegistry.activeSubtitleModule.value),
            )

    val likedKeys = telegramLikedRepository.likedKeys

    init {
        val initialToken = preferencesRepository.playerPreferences.value.telegramToken
        telegramLikedRepository.loadForUser(initialToken)
        viewModelScope.launch {
            preferencesRepository.playerPreferences
                .map { it.telegramToken }
                .distinctUntilChanged()
                .collect { token ->
                    telegramLikedRepository.loadForUser(token)
                }
        }
    }

    fun isMediaLiked(vararg candidateKeys: String?): Boolean {
        return candidateKeys.filterNotNull().any { telegramLikedRepository.isLiked(it) }
    }

    fun toggleLikeMedia(title: String, pathOrUri: String) {
        val token = preferencesRepository.playerPreferences.value.telegramToken
        val parsedUri = try { Uri.parse(pathOrUri) } catch (_: Exception) { null }
        val extractedId = when {
            pathOrUri.startsWith("tdlib://") -> parsedUri?.getQueryParameter("fileId")
            pathOrUri.contains("/api/stream/") -> pathOrUri.substringAfter("/api/stream/").substringBefore("?").substringBefore("/")
            else -> null
        }?.takeIf { it.isNotBlank() && it != "stream" }

        val resolvedTitle = when {
            pathOrUri.startsWith("tdlib://") -> parsedUri?.getQueryParameter("name") ?: title
            else -> title
        }

        val video = dev.roxy.kryptonplayer.core.model.Video(
            id = 0L,
            path = pathOrUri,
            parentPath = "Player",
            duration = 0L,
            uriString = pathOrUri,
            nameWithExtension = resolvedTitle,
            width = 0,
            height = 0,
            size = 0L,
            formattedDuration = "",
            formattedFileSize = "",
            artworkUri = null,
            externalId = extractedId ?: pathOrUri,
            isImage = false
        )
        telegramLikedRepository.toggleLike(video, token)
    }

    // Instant synced karaoke lyrics state
    val playerPreferences = preferencesRepository.playerPreferences

    private val _lyricsState = MutableStateFlow<LyricsUiState>(LyricsUiState.Idle)
    val lyricsState = _lyricsState.asStateFlow()

    private val _hasLyrics = MutableStateFlow(false)
    val hasLyrics = _hasLyrics.asStateFlow()

    private val _lyricsProbeResults = MutableStateFlow<Map<String, dev.roxy.kryptonplayer.core.data.lyrics.LyricsProviderProbeResult>>(emptyMap())
    val lyricsProbeResults = _lyricsProbeResults.asStateFlow()

    private val _isProbingLyricsProviders = MutableStateFlow(false)
    val isProbingLyricsProviders = _isProbingLyricsProviders.asStateFlow()

    private val _isTranslatingLyrics = MutableStateFlow(false)
    val isTranslatingLyrics = _isTranslatingLyrics.asStateFlow()

    private val _lyricsTranslationError = MutableStateFlow<String?>(null)
    val lyricsTranslationError = _lyricsTranslationError.asStateFlow()

    // Anime and TV intro / outro / recap skip segments
    private val _skipSegments = MutableStateFlow<List<dev.roxy.kryptonplayer.core.model.SkipSegment>>(emptyList())
    val skipSegments = _skipSegments.asStateFlow()

    private var introSkipJob: Job? = null
    private var lastIntroSkipKey: String? = null

    fun loadSkipSegmentsForMedia(
        mediaUri: String?,
        mediaTitle: String?,
        fileName: String?,
        durationMs: Long,
        enabled: Boolean,
        providerId: String,
    ) {
        if (!enabled) {
            introSkipJob?.cancel()
            lastIntroSkipKey = null
            _skipSegments.value = emptyList()
            return
        }
        val queryTitle = mediaTitle?.takeIf { it.isNotBlank() } ?: fileName?.takeIf { it.isNotBlank() } ?: return
        if (durationMs <= 15_000L) return

        val key = "$mediaUri|$queryTitle|$providerId|${durationMs / 10_000L}"
        if (key == lastIntroSkipKey) return
        lastIntroSkipKey = key

        _skipSegments.value = emptyList()
        introSkipJob?.cancel()
        introSkipJob = viewModelScope.launch(Dispatchers.IO) {
            val provider = dev.roxy.kryptonplayer.core.model.IntroSkipProvider.fromId(providerId)
            val result = runCatching {
                introSkipRepository.findSkipSegments(
                    title = queryTitle,
                    fileName = fileName,
                    durationMs = durationMs,
                    preferredProvider = provider,
                )
            }.getOrNull()
            if (key == lastIntroSkipKey) {
                _skipSegments.value = result?.segments.orEmpty()
            }
        }
    }

    private var lyricsSearchJob: kotlinx.coroutines.Job? = null
    private var lyricsProbeJob: kotlinx.coroutines.Job? = null
    private var lyricsTranslateJob: kotlinx.coroutines.Job? = null
    private val lyricsRequestGen = java.util.concurrent.atomic.AtomicLong(0L)
    private val lyricsProbeGen = java.util.concurrent.atomic.AtomicLong(0L)
    private val lyricsTranslateGen = java.util.concurrent.atomic.AtomicLong(0L)
    @Volatile private var baseLyricsData: dev.roxy.kryptonplayer.core.data.lyrics.LyricsData? = null
    @Volatile private var currentLyricsMediaUri: String? = null
    @Volatile private var lastSearchedLyricsKey: String? = null
    @Volatile private var lastLyricsDurationSec: Int? = null
    @Volatile private var lastResolvedTrack: Pair<String, String?>? = null

    fun checkAndLoadLyrics(
        context: Context? = null,
        videoUri: Uri? = null,
        mediaTitle: String,
        artist: String? = null,
        mediaUri: String? = null,
        durationMs: Long = 0L,
        forceRefresh: Boolean = false,
    ) {
        val clean = dev.roxy.kryptonplayer.core.data.lyrics.LyricsRepository.cleanVideoSongTitle(mediaTitle)
        if (clean.isBlank()) return
        val durationSec = if (durationMs > 0L) (durationMs / 1000L).toInt().takeIf { it > 0 } else lastLyricsDurationSec
        if (durationSec != null) lastLyricsDurationSec = durationSec

        val uriKey = mediaUri ?: videoUri?.toString()
        // If switching to a different media item/URI, reset state cleanly
        if (uriKey != null && uriKey != currentLyricsMediaUri) {
            resetLyricsStateOnly()
            currentLyricsMediaUri = uriKey
            lastLyricsDurationSec = if (durationMs > 0L) (durationMs / 1000L).toInt().takeIf { it > 0 } else null
        }

        val providerId = preferencesRepository.playerPreferences.value.lyricsProvider
        // Never overwrite already-loaded valid lyrics for current media unless forcing refresh
        if (!forceRefresh && _lyricsState.value is LyricsUiState.Available && _hasLyrics.value) {
            return
        }

        val searchKey = "${clean.lowercase()}_${(artist ?: "").lowercase()}_${uriKey}_$providerId"
        if (!forceRefresh && searchKey == lastSearchedLyricsKey && _lyricsState.value !is LyricsUiState.Idle) return
        lastSearchedLyricsKey = searchKey

        val gen = lyricsRequestGen.incrementAndGet()
        lyricsSearchJob?.cancel()
        lyricsSearchJob = viewModelScope.launch(Dispatchers.IO) {
            _lyricsState.value = LyricsUiState.Searching

            // 1. Direct song search if explicit ID3 artist metadata is present (authentic audio track)
            if (!artist.isNullOrBlank() && artist != "Unknown Artist") {
                val directResult = lyricsRepository.searchLyrics(
                    rawTitle = clean,
                    artist = artist,
                    durationSeconds = durationSec,
                    providerOverride = providerId,
                    forceRefresh = forceRefresh,
                )
                if (gen != lyricsRequestGen.get()) return@launch
                if (directResult.isSuccess) {
                    val data = directResult.getOrThrow()
                    if (data.isSynced || !data.plainLyrics.isNullOrBlank()) {
                        lastResolvedTrack = clean to artist
                        publishLoadedLyrics(data, gen)
                        return@launch
                    }
                }
            }

            // 2. For video/unverified media, fingerprint audio with Shazam (up to 3 minutes) to detect genuine song.
            val uriScheme = videoUri?.scheme?.lowercase()
            val supportsDirectExtraction = uriScheme == null || uriScheme == "file" || uriScheme == "content"
            if (context != null && videoUri != null && supportsDirectExtraction) {
                val sampleOffsetsMs = listOf(15_000L, 45_000L, 75_000L, 105_000L, 135_000L, 165_000L)
                for (samplePosMs in sampleOffsetsMs) {
                    if (!isActive || gen != lyricsRequestGen.get()) return@launch
                    try {
                        val shazamResult = soundtrackRepository.recognizeVideoAudio(
                            context = context,
                            videoUri = videoUri,
                            positionMs = samplePosMs,
                            boostMode = true,
                        )
                        if (gen != lyricsRequestGen.get()) return@launch
                        if (shazamResult.isSuccess) {
                            val track = shazamResult.getOrNull()
                            if (track != null && track.title.isNotBlank()) {
                                lastResolvedTrack = track.title to track.subtitle
                                val recognizedLyrics = lyricsRepository.searchLyrics(
                                    rawTitle = track.title,
                                    artist = track.subtitle,
                                    durationSeconds = durationSec,
                                    providerOverride = providerId,
                                    forceRefresh = forceRefresh,
                                )
                                if (gen != lyricsRequestGen.get()) return@launch
                                if (recognizedLyrics.isSuccess) {
                                    val data = recognizedLyrics.getOrThrow()
                                    if (data.isSynced || !data.plainLyrics.isNullOrBlank()) {
                                        publishLoadedLyrics(data, gen)
                                        return@launch
                                    }
                                }
                            }
                        }
                    } catch (_: Exception) {
                        // Continue to next sample window
                    }
                }
            }

            if (gen == lyricsRequestGen.get() && _lyricsState.value !is LyricsUiState.Available) {
                _lyricsState.value = LyricsUiState.Error("No song recognized in this video")
                _hasLyrics.value = false
            }
        }
    }

    fun checkAndLoadLyrics(mediaTitle: String, artist: String? = null, mediaUri: String? = null) {
        checkAndLoadLyrics(
            context = null,
            videoUri = null,
            mediaTitle = mediaTitle,
            artist = artist,
            mediaUri = mediaUri,
        )
    }

    fun searchLyricsManually(query: String) {
        if (query.isBlank()) return
        val parts = query.split(" - ", limit = 2)
        val track = if (parts.size > 1) parts[1].trim() else query.trim()
        val artist = if (parts.size > 1) parts[0].trim() else null
        lastResolvedTrack = track to artist
        lastSearchedLyricsKey = null
        val providerId = preferencesRepository.playerPreferences.value.lyricsProvider
        val gen = lyricsRequestGen.incrementAndGet()
        lyricsSearchJob?.cancel()
        lyricsSearchJob = viewModelScope.launch(Dispatchers.IO) {
            _lyricsState.value = LyricsUiState.Searching
            lyricsRepository.searchLyrics(
                rawTitle = track,
                artist = artist,
                durationSeconds = lastLyricsDurationSec,
                providerOverride = providerId,
                forceRefresh = true,
            )
                .onSuccess { data ->
                    if (gen != lyricsRequestGen.get()) return@onSuccess
                    publishLoadedLyrics(data, gen)
                }
                .onFailure { err ->
                    if (gen != lyricsRequestGen.get()) return@onFailure
                    baseLyricsData = null
                    _lyricsState.value = LyricsUiState.Error(err.message ?: "No lyrics found for '$query'")
                    _hasLyrics.value = false
                }
        }
    }

    fun selectLyricsProvider(providerId: String, videoTitle: String?, artist: String?) {
        val gen = lyricsRequestGen.incrementAndGet()
        lyricsSearchJob?.cancel()
        lyricsSearchJob = viewModelScope.launch(Dispatchers.IO) {
            preferencesRepository.updatePlayerPreferences { it.copy(lyricsProvider = providerId, lyricsEnabled = true) }
            if (gen != lyricsRequestGen.get()) return@launch
            val probeHit = _lyricsProbeResults.value[providerId]?.lyrics
            if (probeHit != null) {
                publishLoadedLyrics(probeHit, gen)
                return@launch
            }
            val target = lastResolvedTrack
                ?: videoTitle?.takeIf { it.isNotBlank() }?.let {
                    dev.roxy.kryptonplayer.core.data.lyrics.LyricsRepository.cleanVideoSongTitle(it) to artist
                }
                ?: return@launch
            _lyricsState.value = LyricsUiState.Searching
            lyricsRepository.searchLyrics(
                rawTitle = target.first,
                artist = target.second,
                durationSeconds = lastLyricsDurationSec,
                providerOverride = providerId,
                forceRefresh = true,
            )
                .onSuccess { data ->
                    if (gen == lyricsRequestGen.get()) publishLoadedLyrics(data, gen)
                }
                .onFailure { err ->
                    if (gen == lyricsRequestGen.get()) {
                        baseLyricsData = null
                        _lyricsState.value = LyricsUiState.Error(err.message ?: "No lyrics on selected provider")
                        _hasLyrics.value = false
                    }
                }
        }
    }

    fun probeLyricsProviders(videoTitle: String?, artist: String?) {
        val target = lastResolvedTrack
            ?: videoTitle?.takeIf { it.isNotBlank() }?.let {
                dev.roxy.kryptonplayer.core.data.lyrics.LyricsRepository.cleanVideoSongTitle(it) to artist
            }
            ?: return
        val activeId = (_lyricsState.value as? LyricsUiState.Available)?.lyrics?.providerId
        val pGen = lyricsProbeGen.incrementAndGet()
        lyricsProbeJob?.cancel()
        _isProbingLyricsProviders.value = true
        lyricsProbeJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                lyricsRepository.probeAllProviders(
                    rawTitle = target.first,
                    artist = target.second,
                    durationSeconds = lastLyricsDurationSec,
                    activeProviderId = activeId,
                    onProgress = { probe ->
                        if (pGen == lyricsProbeGen.get()) {
                            _lyricsProbeResults.update { it + (probe.providerId to probe) }
                        }
                    },
                )
            } finally {
                if (pGen == lyricsProbeGen.get()) {
                    _isProbingLyricsProviders.value = false
                }
            }
        }
    }

    fun setLyricsSecondaryMode(modeId: String) {
        viewModelScope.launch {
            preferencesRepository.updatePlayerPreferences {
                it.copy(
                    lyricsSecondaryMode = modeId,
                    lyricsRomanize = modeId == "ROMANIZE" || modeId == "BOTH",
                )
            }
            refreshLyricsSecondaryText()
        }
    }

    fun setLyricsTranslationLanguage(langCode: String) {
        viewModelScope.launch {
            preferencesRepository.updatePlayerPreferences { it.copy(lyricsTranslationTargetLang = langCode) }
            refreshLyricsSecondaryText()
        }
    }

    fun setLyricsInlinePosition(posId: String) {
        viewModelScope.launch {
            preferencesRepository.updatePlayerPreferences { it.copy(lyricsInlinePosition = posId) }
        }
    }

    fun setLyricsInlineLineCount(count: Int) {
        val clamped = count.coerceIn(
            dev.roxy.kryptonplayer.core.model.LyricsConfig.MIN_INLINE_LINES,
            dev.roxy.kryptonplayer.core.model.LyricsConfig.MAX_INLINE_LINES,
        )
        viewModelScope.launch {
            preferencesRepository.updatePlayerPreferences { it.copy(lyricsInlineLineCount = clamped) }
        }
    }

    fun refreshLyricsSecondaryText() {
        val base = baseLyricsData ?: return
        val prefs = preferencesRepository.playerPreferences.value
        val mode = dev.roxy.kryptonplayer.core.model.LyricsSecondaryMode.fromId(prefs.lyricsSecondaryMode)
        val targetLang = prefs.lyricsTranslationTargetLang
        val tGen = lyricsTranslateGen.incrementAndGet()
        lyricsTranslateJob?.cancel()
        _lyricsTranslationError.value = null

        if (mode == dev.roxy.kryptonplayer.core.model.LyricsSecondaryMode.OFF || !base.isSynced || base.lines.isEmpty()) {
            _isTranslatingLyrics.value = false
            _lyricsState.value = LyricsUiState.Available(base)
            return
        }

        // Start immediately with base lyrics, then decorate romanized / translated lines cleanly off Main
        lyricsTranslateJob = viewModelScope.launch(Dispatchers.IO) {
            _isTranslatingLyrics.value = true
            try {
                val wantRoman = mode == dev.roxy.kryptonplayer.core.model.LyricsSecondaryMode.ROMANIZE ||
                    mode == dev.roxy.kryptonplayer.core.model.LyricsSecondaryMode.BOTH
                val wantTrans = mode == dev.roxy.kryptonplayer.core.model.LyricsSecondaryMode.TRANSLATE ||
                    mode == dev.roxy.kryptonplayer.core.model.LyricsSecondaryMode.BOTH

                val romanized = if (wantRoman) lyricsTranslator.romanizeLines(base.lines) else null
                val translated = if (wantTrans) lyricsTranslator.translateLines(base.lines, targetLang) else null
                if (tGen != lyricsTranslateGen.get()) return@launch

                val decorated = base.lines.mapIndexed { idx, line ->
                    line.copy(
                        romanizedText = if (wantRoman) (romanized?.getOrNull(idx) ?: line.romanizedText) else line.romanizedText,
                        translatedText = if (wantTrans) (translated?.getOrNull(idx) ?: line.translatedText) else line.translatedText,
                    )
                }
                if (wantTrans && translated?.all { it.isNullOrBlank() } == true && base.lines.none { !it.translatedText.isNullOrBlank() }) {
                    _lyricsTranslationError.value = "Translation unavailable (check internet)"
                }
                _lyricsState.value = LyricsUiState.Available(base.copy(lines = decorated))
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                if (tGen == lyricsTranslateGen.get()) {
                    _lyricsTranslationError.value = "Could not process lyrics text"
                }
            } finally {
                if (tGen == lyricsTranslateGen.get()) {
                    _isTranslatingLyrics.value = false
                }
            }
        }
    }

    private fun publishLoadedLyrics(data: dev.roxy.kryptonplayer.core.data.lyrics.LyricsData, expectedGen: Long) {
        if (expectedGen != lyricsRequestGen.get()) return
        baseLyricsData = data
        _lyricsState.value = LyricsUiState.Available(data)
        _hasLyrics.value = data.isSynced || !data.plainLyrics.isNullOrBlank()
        refreshLyricsSecondaryText()
    }

    fun setLyricsSyncOffsetMs(offsetMs: Int) {
        val clamped = offsetMs.coerceIn(
            dev.roxy.kryptonplayer.core.model.LyricsConfig.MIN_OFFSET_MS,
            dev.roxy.kryptonplayer.core.model.LyricsConfig.MAX_OFFSET_MS,
        )
        viewModelScope.launch {
            preferencesRepository.updatePlayerPreferences {
                it.copy(lyricsSyncOffset = clamped)
            }
        }
    }

    fun updateLyricsSyncOffset(deltaMs: Int) {
        viewModelScope.launch {
            preferencesRepository.updatePlayerPreferences {
                val next = (it.lyricsSyncOffset + deltaMs).coerceIn(
                    dev.roxy.kryptonplayer.core.model.LyricsConfig.MIN_OFFSET_MS,
                    dev.roxy.kryptonplayer.core.model.LyricsConfig.MAX_OFFSET_MS,
                )
                it.copy(lyricsSyncOffset = next)
            }
        }
    }

    fun resetLyricsSyncOffset() {
        viewModelScope.launch {
            preferencesRepository.updatePlayerPreferences {
                it.copy(lyricsSyncOffset = 0)
            }
        }
    }

    /**
     * Resets only in-screen lyrics UI/job state without clearing shared caches (safe during video transitions).
     */
    fun resetLyricsStateOnly() {
        lyricsRequestGen.incrementAndGet()
        lyricsProbeGen.incrementAndGet()
        lyricsTranslateGen.incrementAndGet()
        lyricsSearchJob?.cancel()
        lyricsSearchJob = null
        lyricsProbeJob?.cancel()
        lyricsProbeJob = null
        lyricsTranslateJob?.cancel()
        lyricsTranslateJob = null
        baseLyricsData = null
        lastSearchedLyricsKey = null
        lastResolvedTrack = null
        _lyricsProbeResults.value = emptyMap()
        _isProbingLyricsProviders.value = false
        _isTranslatingLyrics.value = false
        _lyricsTranslationError.value = null
        _lyricsState.value = LyricsUiState.Idle
        _hasLyrics.value = false
    }

    fun clearLyricsCache() {
        resetLyricsStateOnly()
        lyricsRepository.clearCache()
        lyricsTranslator.clearCache()
    }

    // Amazon X-Ray live actor and character state
    private val _xRayState = MutableStateFlow<XRayUiState>(XRayUiState.Idle)
    val xRayState = _xRayState.asStateFlow()

    fun loadXRayData(mediaTitle: String) {
        viewModelScope.launch {
            _xRayState.value = XRayUiState.Loading
            try {
                val cleanSong = dev.roxy.kryptonplayer.core.data.lyrics.LyricsRepository.cleanVideoSongTitle(mediaTitle)
                var (cleanMovie, year) = dev.roxy.kryptonplayer.core.common.Utils.cleanMediaTitle(mediaTitle)

                // Check if title has strong music characteristics
                val hasMusicClues = mediaTitle.contains(" - ") ||
                    mediaTitle.contains(" | ") ||
                    mediaTitle.contains(Regex("(?i)\\b(feat|ft|official video|music video|lyric video|audio|song|mv|remix|lofi|slowed|ost|soundtrack)\\b"))

                // 1. If music clues exist, try ArchiveTune / Deezer / iTunes Artist & Song X-Ray FIRST!
                if (hasMusicClues || cleanSong.isNotBlank()) {
                    val musicCandidates = listOf(
                        cleanSong,
                        cleanMovie,
                        mediaTitle.replace(Regex("(?i)\\.(mp4|mkv|webm|avi|mov|flv|ts|m4v|mp3|aac|flac|wav)$"), "").replace("_", " ").trim()
                    ).distinct().filter { it.isNotBlank() }

                    for (mQuery in musicCandidates) {
                        val songXRay = fetchMusicVideoArtistXRay(mQuery, year)
                        if (songXRay != null) {
                            _xRayState.value = songXRay
                            return@launch
                        }
                    }
                }

                // 2. Try TMDb Multi Search for Movies & TV Shows
                try {
                    val searchCandidates = listOf(
                        cleanMovie,
                        cleanMovie.replace(Regex("[:\\-_]"), " ").replace(Regex("\\s+"), " ").trim()
                    ).distinct().filter { it.isNotBlank() }

                    for (candidate in searchCandidates) {
                        val searchRes = tmdbRepository.searchMulti(candidate)
                        val results = searchRes.getOrNull() ?: emptyList()
                        val topMatch = if (year != null) {
                            results.firstOrNull { r ->
                                when (r) {
                                    is dev.roxy.kryptonplayer.core.data.network.models.TmdbSearchResult.Movie -> r.release_date?.startsWith(year) == true
                                    is dev.roxy.kryptonplayer.core.data.network.models.TmdbSearchResult.TvShow -> r.first_air_date?.startsWith(year) == true
                                    else -> false
                                }
                            } ?: results.firstOrNull()
                        } else {
                            results.firstOrNull()
                        }

                        if (topMatch != null) {
                            when (topMatch) {
                                is dev.roxy.kryptonplayer.core.data.network.models.TmdbSearchResult.Movie -> {
                                    val details = tmdbRepository.getMovieDetails(topMatch.id).getOrNull()
                                    if (details != null && !details.credits?.cast.isNullOrEmpty()) {
                                        val director = details.credits?.crew?.firstOrNull { it.job?.equals("Director", ignoreCase = true) == true }?.name
                                        _xRayState.value = XRayUiState.Success(
                                            title = details.title,
                                            overview = details.overview,
                                            director = director,
                                            rating = details.vote_average,
                                            releaseYear = details.release_date?.take(4) ?: year,
                                            posterPath = details.poster_path,
                                            backdropPath = details.backdrop_path,
                                            genres = details.genres?.mapNotNull { it.name } ?: emptyList(),
                                            cast = details.credits?.cast ?: emptyList(),
                                            crew = details.credits?.crew ?: emptyList()
                                        )
                                        return@launch
                                    }
                                }
                                is dev.roxy.kryptonplayer.core.data.network.models.TmdbSearchResult.TvShow -> {
                                    val details = tmdbRepository.getTvShowDetails(topMatch.id).getOrNull()
                                    if (details != null && !details.credits?.cast.isNullOrEmpty()) {
                                        val director = details.credits?.crew?.firstOrNull {
                                            it.job?.equals("Director", ignoreCase = true) == true ||
                                            it.job?.equals("Executive Producer", ignoreCase = true) == true ||
                                            it.job?.equals("Creator", ignoreCase = true) == true
                                        }?.name
                                        _xRayState.value = XRayUiState.Success(
                                            title = details.name,
                                            overview = details.overview,
                                            director = director,
                                            rating = details.vote_average,
                                            releaseYear = details.first_air_date?.take(4) ?: year,
                                            posterPath = details.poster_path,
                                            backdropPath = details.backdrop_path,
                                            genres = details.genres?.mapNotNull { it.name } ?: emptyList(),
                                            cast = details.credits?.cast ?: emptyList(),
                                            crew = details.credits?.crew ?: emptyList()
                                        )
                                        return@launch
                                    }
                                }
                                else -> {}
                            }
                        }
                    }
                } catch (_: Exception) {
                    // Fall back to IMDb suggestion endpoint when TMDb lookup fails
                }

                // 3. Fallback: IMDb Suggestion API
                val cleanForSuggest = cleanMovie.lowercase().replace(Regex("[^a-zA-Z0-9]"), "_").take(25)
                val suggestResp = imdbSuggestApi.suggest(cleanForSuggest)
                val topMatch = suggestResp.d?.firstOrNull { it.typeId != "name" } ?: suggestResp.d?.firstOrNull()
                if (topMatch != null) {
                    val rawStars = topMatch.stars?.split(",")?.map { it.trim() }?.filter { it.isNotBlank() } ?: emptyList()
                    val starsList = rawStars.mapIndexed { index, starName ->
                        dev.roxy.kryptonplayer.core.data.network.models.TmdbCastMember(
                            id = index + 1,
                            name = starName,
                            character = "Main Cast",
                            profile_path = null
                        )
                    }

                    _xRayState.value = XRayUiState.Success(
                        title = topMatch.title ?: cleanMovie,
                        overview = "Starring ${topMatch.stars ?: "Cast"}. Recognized as ${topMatch.typeDesc ?: "Movie"}.",
                        director = topMatch.typeDesc ?: "Feature Presentation",
                        rating = 8.5,
                        releaseYear = topMatch.year?.toString() ?: year,
                        posterPath = topMatch.image?.imageUrl,
                        backdropPath = null,
                        genres = listOfNotNull(topMatch.typeDesc, "Cinema"),
                        cast = starsList,
                        crew = emptyList()
                    )
                    return@launch
                }

                _xRayState.value = XRayUiState.Error("No X-Ray information found for '$cleanMovie'")
            } catch (e: Exception) {
                _xRayState.value = XRayUiState.Error(e.message ?: "Failed to load X-Ray data")
            }
        }
    }

    private suspend fun fetchMusicVideoArtistXRay(query: String, fallbackYear: String?): XRayUiState.Success? = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        // A. Try Deezer Music & Artist Engine (ArchiveTune engine)
        try {
            val q = java.net.URLEncoder.encode(query, "UTF-8")
            val deezerUrl = "https://api.deezer.com/search?q=$q&limit=3"
            val conn = (java.net.URL(deezerUrl).openConnection() as java.net.HttpURLConnection).apply {
                setRequestProperty("User-Agent", "KryptonPlayer/1.0")
                connectTimeout = 4000
                readTimeout = 4000
            }
            if (conn.responseCode == 200) {
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                val json = org.json.JSONObject(body)
                val data = json.optJSONArray("data")
                if (data != null && data.length() > 0) {
                    val top = data.getJSONObject(0)
                    val trackTitle = top.optString("title", query)
                    val artistObj = top.optJSONObject("artist")
                    val leadArtistName = artistObj?.optString("name", "Artist") ?: "Artist"
                    val leadArtistPic = artistObj?.optString("picture_medium")?.takeIf { it.isNotBlank() } ?: artistObj?.optString("picture_big")
                    val albumObj = top.optJSONObject("album")
                    val albumTitle = albumObj?.optString("title")
                    val albumCover = albumObj?.optString("cover_big")?.takeIf { it.isNotBlank() } ?: albumObj?.optString("cover_medium")

                    val castList = mutableListOf<dev.roxy.kryptonplayer.core.data.network.models.TmdbCastMember>()
                    castList.add(
                        dev.roxy.kryptonplayer.core.data.network.models.TmdbCastMember(
                            id = 1,
                            name = leadArtistName,
                            character = "Lead Vocalist / Singer",
                            profile_path = leadArtistPic
                        )
                    )

                    // Check for featured artists
                    val artistNames = query.split(Regex("[,&]|(?i)\\b(feat\\.?|ft\\.?|featuring|with|x)\\b"))
                        .map { it.trim() }
                        .filter { it.isNotBlank() && !it.equals(leadArtistName, ignoreCase = true) }

                    for ((idx, fName) in artistNames.take(4).withIndex()) {
                        var fPic: String? = null
                        try {
                            val fSug = imdbSuggestApi.suggest(fName.lowercase().replace(Regex("[^a-zA-Z0-9]"), "_"))
                            fPic = fSug.d?.firstOrNull { it.image?.imageUrl != null }?.image?.imageUrl
                        } catch (_: Exception) {}

                        castList.add(
                            dev.roxy.kryptonplayer.core.data.network.models.TmdbCastMember(
                                id = idx + 2,
                                name = fName,
                                character = "Featured Artist / Composer",
                                profile_path = fPic
                            )
                        )
                    }

                    return@withContext XRayUiState.Success(
                        title = trackTitle,
                        overview = "Album: ${albumTitle ?: "Single"} • Lead Singer: $leadArtistName",
                        director = "Music Director",
                        rating = 9.2,
                        releaseYear = fallbackYear,
                        posterPath = albumCover,
                        backdropPath = albumCover,
                        genres = listOf("Music Video", "Song"),
                        cast = castList,
                        crew = emptyList()
                    )
                }
            }
        } catch (_: Exception) {}

        // B. Try iTunes Music Engine
        try {
            val itunesResults = soundtrackRepository.searchItunes(query)
            if (itunesResults.isNotEmpty()) {
                val topSong = itunesResults.first()
                val artistNames = topSong.artist.split(Regex("[,&]|(?i)\\b(feat\\.?|ft\\.?|featuring|with)\\b"))
                    .map { it.trim() }
                    .filter { it.isNotBlank() }

                val castList = artistNames.mapIndexed { index, name ->
                    var artistPic: String? = null
                    try {
                        val tmdbRes = tmdbRepository.searchMulti(name).getOrNull()
                        val pSearch = tmdbRes?.filterIsInstance<dev.roxy.kryptonplayer.core.data.network.models.TmdbSearchResult.Person>()?.firstOrNull()
                        if (pSearch?.profile_path != null) {
                            artistPic = "https://image.tmdb.org/t/p/w185${pSearch.profile_path}"
                        }
                    } catch (_: Exception) {}

                    if (artistPic == null) {
                        try {
                            val imdbSug = imdbSuggestApi.suggest(name.lowercase().replace(Regex("[^a-zA-Z0-9]"), "_"))
                            val m = imdbSug.d?.firstOrNull { it.typeId == "name" || it.typeDesc == "Actor" || it.typeDesc == "Actress" }
                                ?: imdbSug.d?.firstOrNull { it.image?.imageUrl != null }
                            artistPic = m?.image?.imageUrl
                        } catch (_: Exception) {}
                    }

                    dev.roxy.kryptonplayer.core.data.network.models.TmdbCastMember(
                        id = index + 100,
                        name = name,
                        character = if (index == 0) "Lead Artist / Singer" else "Featured Artist / Composer",
                        profile_path = artistPic
                    )
                }

                return@withContext XRayUiState.Success(
                    title = topSong.title,
                    overview = "Album: ${topSong.album} • Artist: ${topSong.artist}",
                    director = "Music Track",
                    rating = 9.2,
                    releaseYear = fallbackYear,
                    posterPath = topSong.coverUrl,
                    backdropPath = null,
                    genres = listOf("Music Video", "Song"),
                    cast = castList,
                    crew = emptyList()
                )
            }
        } catch (_: Exception) {}

        null
    }

    // Real-time audio recognition state
    private val _shazamState = MutableStateFlow<ShazamRecognitionUiState>(ShazamRecognitionUiState.Idle)
    val shazamState: StateFlow<ShazamRecognitionUiState> = _shazamState.asStateFlow()


    fun startVideoAudioShazamRecognition(
        context: android.content.Context,
        videoUri: android.net.Uri?,
        positionMs: Long,
        boostMode: Boolean = true
    ) {
        viewModelScope.launch {
            if (videoUri == null) {
                // Fallback to microphone
                startLiveShazamRecognition(context)
                return@launch
            }

            _shazamState.value = ShazamRecognitionUiState.Analyzing
            val result = soundtrackRepository.recognizeVideoAudio(context, videoUri, positionMs, boostMode = boostMode)
            result.onSuccess { track ->
                _shazamState.value = ShazamRecognitionUiState.Success(track)
            }.onFailure { err ->
                // If video extraction failed (e.g. streaming without range support), prompt mic option
                _shazamState.value = ShazamRecognitionUiState.Error(err.message ?: "Could not detect song in this video scene. Try Microphone.")
            }
        }
    }

    fun startLiveShazamRecognition(context: android.content.Context, boostMode: Boolean = true) {
        viewModelScope.launch {
            _shazamState.value = ShazamRecognitionUiState.Listening(0f)
            val result = soundtrackRepository.recognizeLiveAudio(
                context = context,
                boostMode = boostMode,
                onAmplitude = { amp ->
                    if (_shazamState.value is ShazamRecognitionUiState.Listening) {
                        _shazamState.value = ShazamRecognitionUiState.Listening(amp)
                    }
                }
            )
            _shazamState.value = ShazamRecognitionUiState.Analyzing
            result.onSuccess { track ->
                _shazamState.value = ShazamRecognitionUiState.Success(track)
            }.onFailure { err ->
                _shazamState.value = ShazamRecognitionUiState.Error(err.message ?: "No song match found. Please try again.")
            }
        }
    }

    fun resetShazamState() {
        _shazamState.value = ShazamRecognitionUiState.Idle
    }

    // In-player soundtrack and song finder state
    private val _soundtrackState = MutableStateFlow<SoundtrackUiState>(SoundtrackUiState.Idle)
    val soundtrackState = _soundtrackState.asStateFlow()

    fun loadSoundtracks(mediaTitle: String) {
        viewModelScope.launch {
            _soundtrackState.value = SoundtrackUiState.Loading
            try {
                val (clean, _) = dev.roxy.kryptonplayer.core.common.Utils.cleanMediaTitle(mediaTitle)
                val list = soundtrackRepository.getSoundtracksForMedia(clean)

                if (list.isEmpty()) {
                    _soundtrackState.value = SoundtrackUiState.Error("No soundtracks found for '$clean'")
                } else {
                    _soundtrackState.value = SoundtrackUiState.Success(list)
                    usbMediaServer.soundtrackList = list.map {
                        dev.roxy.kryptonplayer.core.data.server.SoundtrackSongItem(
                            title = it.title,
                            artist = it.artist,
                            previewUrl = it.previewUrl,
                            coverUrl = it.coverUrl
                        )
                    }
                }
            } catch (e: Exception) {
                _soundtrackState.value = SoundtrackUiState.Error(e.message ?: "Failed to load soundtracks")
            }
        }
    }


    // Smart scene bookmarks and time notes
    private val _currentMediaUri = MutableStateFlow<String?>(null)

    val bookmarks: StateFlow<List<dev.roxy.kryptonplayer.core.model.BookmarkItem>> = _currentMediaUri
        .filterNotNull()
        .flatMapLatest { uri -> bookmarkRepository.getBookmarks(uri) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun setMediaUriForBookmarks(uri: String) {
        _currentMediaUri.value = uri
    }

    fun addBookmark(
        mediaUri: String,
        title: String,
        positionMs: Long,
        formattedTime: String,
        thumbnailPath: String? = null
    ) {
        viewModelScope.launch {
            bookmarkRepository.addBookmark(
                mediaUri = mediaUri,
                title = title,
                positionMs = positionMs,
                formattedTime = formattedTime,
                thumbnailPath = thumbnailPath
            )
        }
    }

    fun deleteBookmark(id: Long) {
        viewModelScope.launch {
            bookmarkRepository.deleteBookmark(id)
        }
    }

    private val _onlineSubtitleState = MutableStateFlow<OnlineSubtitleSearchState>(OnlineSubtitleSearchState.Idle)
    val onlineSubtitleState = _onlineSubtitleState.asStateFlow()

    private val _downloadingSubtitleId = MutableStateFlow<String?>(null)
    val downloadingSubtitleId = _downloadingSubtitleId.asStateFlow()

    private val _translatingState = MutableStateFlow<TranslationState>(TranslationState.Idle)
    val translatingState = _translatingState.asStateFlow()

    // USB PC cinema streaming state
    val isUsbServerRunning = usbMediaServer.isServerRunning

    private val _usbStreamingUrls = MutableStateFlow<List<dev.roxy.kryptonplayer.core.data.server.UsbConnectionHelper.UsbIpInfo>>(emptyList())
    val usbStreamingUrls = _usbStreamingUrls.asStateFlow()

    fun getUsbPairingPin(): String = usbMediaServer.pairingPin

    fun startUsbStreaming(
        videoUri: Uri,
        title: String,
        subtitleFile: java.io.File? = null,
        initialPositionMs: Long = 0L
    ) {
        _usbStreamingUrls.value = usbConnectionHelper.getAvailableStreamingUrls()
        usbMediaServer.startServer(
            videoUri = videoUri,
            title = title,
            subtitleFile = subtitleFile,
            initialPositionMs = initialPositionMs
        )
    }

    fun stopUsbStreaming() {
        usbMediaServer.stopServer()
    }

    fun refreshUsbUrls() {
        _usbStreamingUrls.value = usbConnectionHelper.getAvailableStreamingUrls()
    }

    fun updateUsbMediaPosition(positionMs: Long, isPlaying: Boolean) {
        usbMediaServer.activePositionMs = positionMs
        usbMediaServer.isPlaying = isPlaying
    }

    fun searchOnlineSubtitles(query: String, languages: String? = null) {
        viewModelScope.launch {
            _onlineSubtitleState.value = OnlineSubtitleSearchState.Loading
            try {
                val results = onlineSubtitleRepository.searchSubtitles(query, languages)
                if (results.isEmpty()) {
                    _onlineSubtitleState.value = OnlineSubtitleSearchState.Error("No subtitles found. Try a different search query.")
                } else {
                    _onlineSubtitleState.value = OnlineSubtitleSearchState.Success(results)
                }
            } catch (e: Exception) {
                _onlineSubtitleState.value = OnlineSubtitleSearchState.Error(e.message ?: "Failed to search subtitles")
            }
        }
    }

    fun downloadAndApplySubtitle(
        item: dev.roxy.kryptonplayer.core.data.network.subtitles.OnlineSubtitleItem,
        onError: ((String) -> Unit)? = null,
        onFileReady: (java.io.File) -> Unit
    ) {
        viewModelScope.launch {
            _downloadingSubtitleId.value = item.id
            try {
                val file = onlineSubtitleRepository.downloadSubtitle(item)
                if (file != null && file.exists() && file.length() > 0) {
                    onFileReady(file)
                } else {
                    onError?.invoke("Could not download subtitle. Please try another provider or link.")
                }
            } catch (e: Exception) {
                onError?.invoke(e.message ?: "Failed to download subtitle")
            } finally {
                _downloadingSubtitleId.value = null
            }
        }
    }

    fun translateSubtitle(
        sourceFile: java.io.File,
        targetLang: String? = null,
        onError: ((String) -> Unit)? = null,
        onTranslated: (java.io.File) -> Unit
    ) {
        val effectiveTargetLang = targetLang ?: preferencesRepository.playerPreferences.value.subtitleTranslationTargetLang.takeIf { it.isNotBlank() } ?: "en"
        viewModelScope.launch {
            _translatingState.value = TranslationState.Translating(0f)
            try {
                val translatedFile = subtitleTranslator.translateSubtitleFile(
                    sourceFile = sourceFile,
                    targetLanguageCode = effectiveTargetLang,
                    onProgress = { p ->
                        _translatingState.value = TranslationState.Translating(p)
                    }
                )
                if (translatedFile != null && translatedFile.exists() && translatedFile.length() > 0) {
                    _translatingState.value = TranslationState.Success(translatedFile)
                    onTranslated(translatedFile)
                } else {
                    _translatingState.value = TranslationState.Error("Translation failed")
                    onError?.invoke("Translation failed. Please try again.")
                }
            } catch (e: Exception) {
                _translatingState.value = TranslationState.Error(e.message ?: "Failed to translate subtitle")
                onError?.invoke(e.message ?: "Failed to translate subtitle")
            }
        }
    }

    var playWhenReady: Boolean = true

    private val internalUiState = MutableStateFlow(
        PlayerUiState(
            playerPreferences = preferencesRepository.playerPreferences.value,
            applicationPreferences = preferencesRepository.applicationPreferences.value,
        ),
    )
    val uiState = internalUiState.asStateFlow()

    private val _watchPartyCommands = MutableSharedFlow<WatchPartyPlayerCommand>(
        extraBufferCapacity = 32,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val watchPartyCommands = _watchPartyCommands.asSharedFlow()

    // Sync state tracking
    private var heartbeatJob: Job? = null
    private var syncEventsJob: Job? = null
    @Volatile
    private var latestPlayerPositionMs: Long = -1L

    /**
     * Counter-based sync guard: incremented when a remote command starts,
     * decremented by the UI layer after the player has settled.
     * Any value > 0 means "we are applying a remote event, don't echo back."
     */
    private val _syncGuardCounter = AtomicInteger(0)
    val isSyncGuardActive: Boolean get() = _syncGuardCounter.get() > 0

    fun incrementSyncGuard() { _syncGuardCounter.incrementAndGet() }
    fun decrementSyncGuard() {
        val v = _syncGuardCounter.decrementAndGet()
        if (v < 0) _syncGuardCounter.set(0) // safety clamp
    }

    // Drift correction: track the "authority" position from the last sync event
    private var lastRemotePositionMs: Long = 0L
    private var lastRemoteServerTime: Long = 0L
    private var lastRemoteState: String = "pause" // "play" or "pause"
    private var lastAppliedSeq: Long = 0L
    private var serverClockOffsetMs: Long = 0L
    private var bestClockRttMs: Long = Long.MAX_VALUE
    private var hasReceivedInitialRoomSync: Boolean = false
    private var watchPartyHasStarted: Boolean = false
    private var hostSentInitialState: Boolean = false
    private var localIsPlaying: Boolean = false
    private var amIHost: Boolean = false
    private var activeWatchPartyRoomId: String? = null
    private var activeWatchPartyClientId: String = ""
    private var activeWatchPartyUsername: String = "Guest"
    private var nextChatMessageId: Long = 1L

    // Cooldowns to prevent feedback loops
    @Volatile var lastRemoteEventTime: Long = 0L // System.currentTimeMillis() of last remote event
        private set
    private var lastHardSyncTime: Long = 0L
    private var lastAdjustedSpeed: Float = NORMAL_SPEED

    companion object {
        private const val DRIFT_THRESHOLD_MS = 2800L // 2.8 seconds — hard seek
        private const val HEARTBEAT_INTERVAL_MS = 20_000L // host-only anchor every 20s while playing (0 while paused)
        private const val CATCH_UP_SPEED = 1.08f
        private const val SLOW_DOWN_SPEED = 0.92f
        private const val NORMAL_SPEED = 1.0f
        private const val SOFT_DRIFT_THRESHOLD_MS = 1000L // 1.0 second — smooth speed catch-up
        private const val REMOTE_EVENT_COOLDOWN_MS = 3000L // don't drift-correct within 3s of remote event
        private const val MIN_HARD_SYNC_INTERVAL_MS = 4500L // max 1 hard sync per 4.5s
        private const val MAX_TRANSIT_COMPENSATION_MS = 4000L
        private const val MAX_CHAT_MESSAGES = 100
    }

    private fun updateClockOffset(clientSentAt: Long, serverTime: Long) {
        if (clientSentAt <= 0L || serverTime <= 0L) return
        val now = System.currentTimeMillis()
        val rtt = now - clientSentAt
        if (rtt < 0L || rtt > 10_000L) return
        val sampleOffset = serverTime - (clientSentAt + rtt / 2L)
        if (bestClockRttMs == Long.MAX_VALUE || rtt <= bestClockRttMs) {
            // Lowest-RTT sample is the cleanest NTP estimate (ignores cellular lag spikes).
            bestClockRttMs = rtt
            serverClockOffsetMs = sampleOffset
        } else if (rtt <= 1_500L) {
            // Gradually track clock drift without letting spikes pull the offset off course.
            bestClockRttMs = (bestClockRttMs * 9L + rtt) / 10L
            serverClockOffsetMs = ((serverClockOffsetMs * 4L) + sampleOffset) / 5L
        }
    }

    private fun estimatedServerNowMs(): Long = System.currentTimeMillis() + serverClockOffsetMs

    private fun shouldAcceptSeq(seq: Long): Boolean {
        if (seq <= 0L) return true
        if (seq < lastAppliedSeq) return false
        lastAppliedSeq = seq
        return true
    }

    private fun computeLivePositionMs(basePositionMs: Long, state: String, eventServerTime: Long): Long {
        if (state != "play" || eventServerTime <= 0L) return basePositionMs.coerceAtLeast(0L)
        val elapsed = (estimatedServerNowMs() - eventServerTime).coerceIn(0L, MAX_TRANSIT_COMPENSATION_MS)
        return (basePositionMs + elapsed).coerceAtLeast(0L)
    }

    private fun computeIsHost(members: List<SyncMember>, hostUsername: String): Boolean {
        val myId = hashClientIdToPositiveInt(activeWatchPartyClientId)
        val byFlag = members.firstOrNull { it.isHost }
        if (byFlag != null) {
            return byFlag.userId == myId || (byFlag.userId == 0 && byFlag.username == activeWatchPartyUsername)
        }
        return hostUsername.isNotBlank() && hostUsername == activeWatchPartyUsername
    }

    private fun hashClientIdToPositiveInt(input: String): Int {
        var h = 0x811c9dc5.toInt()
        for (ch in input) {
            h = h xor ch.code
            h *= 0x01000193
        }
        return h and 0x7fffffff
    }

    init {
        viewModelScope.launch {
            preferencesRepository.playerPreferences.collect { prefs ->
                internalUiState.update { it.copy(playerPreferences = prefs) }
            }
        }
        viewModelScope.launch {
            preferencesRepository.applicationPreferences.collect { appPrefs ->
                internalUiState.update { it.copy(applicationPreferences = appPrefs) }
            }
        }

        val roomId = savedStateHandle.get<String>("watch_party_room_id")?.trim()?.uppercase()
        if (!roomId.isNullOrBlank() && dev.roxy.kryptonplayer.core.common.AppSecurityManager.watchPartyEnabled) {
            val passedClientId = savedStateHandle.get<String>("watch_party_token")?.takeIf {
                it.startsWith("tg_") || it.startsWith("guest_")
            }
            activateWatchPartyRoom(roomId = roomId, hostToken = passedClientId)
        }
    }

    fun activateWatchPartyRoom(roomId: String, hostToken: String? = null) {
        val cleanRoom = roomId.trim().uppercase()
        if (cleanRoom.isBlank()) return
        if (!dev.roxy.kryptonplayer.core.common.AppSecurityManager.watchPartyEnabled) return

        val prefs = preferencesRepository.playerPreferences.value
        val passedClientId = hostToken?.takeIf {
            it.startsWith("tg_") || it.startsWith("guest_")
        }
        val resolvedClientId = passedClientId
            ?: if (activeWatchPartyRoomId == cleanRoom && activeWatchPartyClientId.isNotBlank()) {
                activeWatchPartyClientId
            } else if (prefs.telegramUserId != 0L) {
                "tg_${prefs.telegramUserId}"
            } else {
                "guest_${java.util.UUID.randomUUID().toString().replace("-", "").take(12)}"
            }

        if (activeWatchPartyRoomId == cleanRoom &&
            activeWatchPartyClientId == resolvedClientId &&
            syncEventsJob?.isActive == true
        ) {
            syncWebSocketClient.reconnectIfNeeded()
            return
        }

        syncEventsJob?.cancel()
        stopHeartbeat()

        activeWatchPartyRoomId = cleanRoom
        activeWatchPartyClientId = resolvedClientId
        activeWatchPartyUsername = prefs.telegramFirstName
            .ifBlank { prefs.telegramUsername }
            .ifBlank { "Guest-${resolvedClientId.takeLast(4).uppercase()}" }
            .take(48)

        hasReceivedInitialRoomSync = false
        lastAppliedSeq = 0L
        lastRemotePositionMs = 0L
        lastRemoteServerTime = 0L
        lastRemoteState = "pause"
        watchPartyHasStarted = false
        hostSentInitialState = false
        amIHost = passedClientId != null

        internalUiState.update {
            it.copy(
                watchPartyRoomId = cleanRoom,
                isConnectedToWatchParty = false,
                isWatchPartyHost = amIHost,
                watchPartyRoomState = "pause",
                watchPartyHasStarted = false,
                watchPartyWaitingForHost = !amIHost,
                watchPartyHostUsername = null,
                watchPartyMembers = emptyList(),
                watchPartyMemberCount = 0,
                watchPartyMessages = emptyList(),
            )
        }

        syncWebSocketClient.connect(cleanRoom, activeWatchPartyUsername, activeWatchPartyClientId)

        syncEventsJob = viewModelScope.launch {
            syncWebSocketClient.syncEvents.collect { event ->
                when (event) {
                    is dev.roxy.kryptonplayer.core.data.network.models.SyncEvent.RoomInfo -> {
                        amIHost = computeIsHost(event.members, event.hostUsername)
                        val cleanVideoName = event.videoName.trim()
                            .takeIf { it.isNotBlank() && !it.startsWith("tdlib://", ignoreCase = true) }
                        val effectiveStarted = event.hasStarted || event.lastState == "play" || event.lastPositionMs > 0L
                        watchPartyHasStarted = effectiveStarted
                        val waitingForHost = !amIHost && !effectiveStarted && event.lastState == "pause"

                        internalUiState.update {
                            it.copy(
                                isConnectedToWatchParty = true,
                                isWatchPartyHost = amIHost,
                                watchPartyHostUsername = event.hostUsername,
                                watchPartyMembers = event.members,
                                watchPartyMemberCount = event.memberCount,
                                watchPartyHostControlOnly = event.hostControlOnly,
                                watchPartyVideoName = cleanVideoName ?: it.watchPartyVideoName,
                                watchPartyRoomState = event.lastState,
                                watchPartyHasStarted = effectiveStarted,
                                watchPartyWaitingForHost = waitingForHost,
                            )
                        }

                        val isNewerSeq = event.seq > lastAppliedSeq
                        if (!hasReceivedInitialRoomSync || isNewerSeq) {
                            hasReceivedInitialRoomSync = true
                            if (event.seq > lastAppliedSeq) {
                                lastAppliedSeq = event.seq
                            }
                            val refTime = event.lastStateServerTime.takeIf { it > 0L } ?: event.serverTime
                            val targetMs = if (event.lastState == "play" && refTime > 0L) {
                                computeLivePositionMs(event.lastPositionMs, "play", refTime)
                            } else {
                                event.lastPositionMs.coerceAtLeast(0L)
                            }
                            lastRemotePositionMs = event.lastPositionMs.coerceAtLeast(0L)
                            lastRemoteServerTime = refTime
                            lastRemoteState = event.lastState
                            if (!amIHost) {
                                val localPos = latestPlayerPositionMs
                                val needsSync = localPos < 0L ||
                                    kotlin.math.abs(localPos - targetMs) > SOFT_DRIFT_THRESHOLD_MS ||
                                    (event.lastState == "play") != localIsPlaying
                                if (needsSync) {
                                    lastRemoteEventTime = System.currentTimeMillis()
                                    if (event.lastState == "play") {
                                        _watchPartyCommands.tryEmit(WatchPartyPlayerCommand.SeekAndPlay(targetMs))
                                    } else {
                                        _watchPartyCommands.tryEmit(WatchPartyPlayerCommand.SeekAndPause(targetMs))
                                    }
                                }
                            }
                        }
                        startHeartbeat()
                    }
                    is dev.roxy.kryptonplayer.core.data.network.models.SyncEvent.PongClock -> {
                        updateClockOffset(event.clientSentAt, event.serverTime)
                    }
                    is dev.roxy.kryptonplayer.core.data.network.models.SyncEvent.Play -> {
                        updateClockOffset(event.clientSentAt, event.serverTime)
                        if (!shouldAcceptSeq(event.seq)) return@collect
                        watchPartyHasStarted = true
                        lastRemotePositionMs = event.positionMs.coerceAtLeast(0L)
                        lastRemoteServerTime = event.serverTime
                        lastRemoteState = "play"
                        lastRemoteEventTime = System.currentTimeMillis()
                        internalUiState.update {
                            it.copy(
                                watchPartyRoomState = "play",
                                watchPartyHasStarted = true,
                                watchPartyWaitingForHost = false,
                            )
                        }
                        val targetMs = computeLivePositionMs(event.positionMs, "play", event.serverTime)
                        _watchPartyCommands.tryEmit(WatchPartyPlayerCommand.SeekAndPlay(targetMs))
                        addSystemMessage("${event.fromUser} played")
                    }
                    is dev.roxy.kryptonplayer.core.data.network.models.SyncEvent.Pause -> {
                        updateClockOffset(event.clientSentAt, event.serverTime)
                        if (!shouldAcceptSeq(event.seq)) return@collect
                        lastRemotePositionMs = event.positionMs.coerceAtLeast(0L)
                        lastRemoteServerTime = event.serverTime
                        lastRemoteState = "pause"
                        lastRemoteEventTime = System.currentTimeMillis()
                        internalUiState.update {
                            it.copy(
                                watchPartyRoomState = "pause",
                                watchPartyWaitingForHost = !amIHost && !watchPartyHasStarted,
                            )
                        }
                        _watchPartyCommands.tryEmit(WatchPartyPlayerCommand.SeekAndPause(event.positionMs.coerceAtLeast(0L)))
                        addSystemMessage("${event.fromUser} paused")
                    }
                    is dev.roxy.kryptonplayer.core.data.network.models.SyncEvent.Seek -> {
                        updateClockOffset(event.clientSentAt, event.serverTime)
                        if (!shouldAcceptSeq(event.seq)) return@collect
                        if (event.positionMs > 0L) {
                            watchPartyHasStarted = true
                        }
                        lastRemotePositionMs = event.positionMs.coerceAtLeast(0L)
                        lastRemoteServerTime = event.serverTime
                        lastRemoteEventTime = System.currentTimeMillis()
                        internalUiState.update {
                            it.copy(
                                watchPartyHasStarted = watchPartyHasStarted,
                                watchPartyWaitingForHost = !amIHost && !watchPartyHasStarted && lastRemoteState == "pause",
                            )
                        }
                        val targetMs = computeLivePositionMs(event.positionMs, lastRemoteState, event.serverTime)
                        _watchPartyCommands.tryEmit(WatchPartyPlayerCommand.Seek(targetMs))
                        addSystemMessage("${event.fromUser} seeked to ${formatTime(event.positionMs)}")
                    }
                    is dev.roxy.kryptonplayer.core.data.network.models.SyncEvent.SyncPosition -> {
                        updateClockOffset(event.clientSentAt, event.serverTime)
                        if (!shouldAcceptSeq(event.seq)) return@collect
                        if (event.isPlaying) {
                            watchPartyHasStarted = true
                        }
                        lastRemotePositionMs = event.positionMs.coerceAtLeast(0L)
                        lastRemoteServerTime = event.serverTime
                        lastRemoteState = if (event.isPlaying) "play" else "pause"
                        internalUiState.update {
                            it.copy(
                                watchPartyRoomState = lastRemoteState,
                                watchPartyHasStarted = watchPartyHasStarted,
                                watchPartyWaitingForHost = !amIHost && !watchPartyHasStarted && lastRemoteState == "pause",
                            )
                        }
                    }
                    is dev.roxy.kryptonplayer.core.data.network.models.SyncEvent.UserJoined -> {
                        val nextMembers = event.members.ifEmpty { internalUiState.value.watchPartyMembers }
                        val hostName = nextMembers.firstOrNull { it.isHost }?.username
                            ?: internalUiState.value.watchPartyHostUsername
                        amIHost = computeIsHost(nextMembers, hostName.orEmpty())
                        internalUiState.update {
                            it.copy(
                                isWatchPartyHost = amIHost,
                                watchPartyHostUsername = hostName,
                                watchPartyMemberCount = event.memberCount,
                                watchPartyMembers = nextMembers,
                                watchPartyWaitingForHost = !amIHost && !watchPartyHasStarted && lastRemoteState == "pause",
                            )
                        }
                        addSystemMessage("${event.username} joined the party")
                    }
                    is dev.roxy.kryptonplayer.core.data.network.models.SyncEvent.UserLeft -> {
                        val nextMembers = event.members.ifEmpty { internalUiState.value.watchPartyMembers }
                        val newHost = nextMembers.firstOrNull { it.isHost }?.username
                            ?: internalUiState.value.watchPartyHostUsername
                        amIHost = computeIsHost(nextMembers, newHost.orEmpty())
                        internalUiState.update {
                            it.copy(
                                isWatchPartyHost = amIHost,
                                watchPartyMemberCount = event.memberCount,
                                watchPartyMembers = nextMembers,
                                watchPartyHostUsername = newHost,
                                watchPartyWaitingForHost = !amIHost && !watchPartyHasStarted && lastRemoteState == "pause",
                            )
                        }
                        addSystemMessage("${event.username} left the party")
                    }
                    is dev.roxy.kryptonplayer.core.data.network.models.SyncEvent.Chat -> {
                        val myUserId = hashClientIdToPositiveInt(activeWatchPartyClientId)
                        val isFromMe = if (event.fromUserId != 0) {
                            event.fromUserId == myUserId
                        } else {
                            event.fromUser == activeWatchPartyUsername
                        }
                        val formattedTime = if (event.serverTime > 0L) {
                            runCatching {
                                java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault())
                                    .format(java.util.Date(event.serverTime))
                            }.getOrDefault(event.timestamp)
                        } else {
                            event.timestamp
                        }
                        val isSenderHost = event.isHost ||
                            (event.fromUser.isNotBlank() && event.fromUser == internalUiState.value.watchPartyHostUsername)
                        val msg = WatchPartyMessage(
                            sender = event.fromUser,
                            message = event.message,
                            isSystem = false,
                            timestamp = formattedTime,
                            senderUserId = event.fromUserId,
                            isFromMe = isFromMe,
                            isHost = isSenderHost,
                            sentAtMs = event.serverTime,
                            id = nextChatMessageId++,
                        )
                        internalUiState.update {
                            it.copy(watchPartyMessages = (it.watchPartyMessages + msg).takeLast(MAX_CHAT_MESSAGES))
                        }
                    }
                    is dev.roxy.kryptonplayer.core.data.network.models.SyncEvent.RoomClosed -> {
                        addSystemMessage("Watch Party room was closed")
                        hasReceivedInitialRoomSync = false
                        lastAppliedSeq = 0L
                        internalUiState.update { it.copy(isConnectedToWatchParty = false, watchPartyWaitingForHost = false) }
                        stopHeartbeat()
                    }
                    is dev.roxy.kryptonplayer.core.data.network.models.SyncEvent.Disconnected -> {
                        addSystemMessage("Reconnecting to Watch Party...")
                        hasReceivedInitialRoomSync = false
                        lastAppliedSeq = 0L
                        internalUiState.update { it.copy(isConnectedToWatchParty = false) }
                        stopHeartbeat()
                    }
                    is dev.roxy.kryptonplayer.core.data.network.models.SyncEvent.Error -> {
                        addSystemMessage("Error: ${event.message}")
                    }
                }
            }
        }
    }

    private fun startHeartbeat() {
        heartbeatJob?.cancel()
        heartbeatJob = viewModelScope.launch {
            while (isActive) {
                delay(HEARTBEAT_INTERVAL_MS)
                // Zero-cost anchor: only the host sends a 20s position anchor, and only while playing.
                if (amIHost && localIsPlaying) {
                    val pos = latestPlayerPositionMs
                    if (pos >= 0L) {
                        syncWebSocketClient.sendSyncPosition(pos, isPlaying = true)
                    }
                }
            }
        }
    }

    private fun stopHeartbeat() {
        heartbeatJob?.cancel()
        heartbeatJob = null
    }

    /**
     * Called by the UI layer every ~2 seconds with the player's current position.
     * This method calculates drift against the last known remote position
     * and emits speed adjustment or hard-seek commands to keep devices in sync.
     *
     * COOLDOWNS:
     * - Won't drift-correct within 5s of the last remote Play/Pause/Seek event
     * - Won't hard-sync more than once per 5s
     * - Won't spam AdjustSpeed(NORMAL) if already at normal speed
     */
    fun updatePlayerPositionForSync(positionMs: Long) {
        if (positionMs >= 0L) {
            latestPlayerPositionMs = positionMs
        }
    }

    fun onWatchPartyForegroundResume() {
        if (uiState.value.watchPartyRoomId.isNullOrBlank()) return
        if (!dev.roxy.kryptonplayer.core.common.AppSecurityManager.watchPartyEnabled) return
        if (!syncWebSocketClient.isConnected.value) {
            syncWebSocketClient.reconnectIfNeeded()
        } else if (!amIHost) {
            syncWebSocketClient.sendRequestSync()
        }
    }

    fun requestWatchPartySync() {
        if (uiState.value.isConnectedToWatchParty && !amIHost) {
            syncWebSocketClient.sendRequestSync()
        }
    }

    fun onWatchPartyConnected(currentPositionMs: Long, isPlaying: Boolean, isLoading: Boolean) {
        if (!uiState.value.isConnectedToWatchParty) return
        if (amIHost && !isLoading && !hostSentInitialState) {
            if (isPlaying) {
                sendPlayToWatchParty(currentPositionMs.coerceAtLeast(0L))
                hostSentInitialState = true
            } else if (currentPositionMs > 0L) {
                sendPauseToWatchParty(currentPositionMs)
                hostSentInitialState = true
            }
        }
    }

    fun onWatchPartyMediaReady(currentPositionMs: Long, isPlaying: Boolean) {
        if (!uiState.value.isConnectedToWatchParty) return
        if (amIHost) {
            onWatchPartyConnected(currentPositionMs, isPlaying, isLoading = false)
            return
        }
        if (hasReceivedInitialRoomSync) {
            val targetMs = computeLivePositionMs(lastRemotePositionMs, lastRemoteState, lastRemoteServerTime)
            val needsSync = kotlin.math.abs(currentPositionMs - targetMs) > SOFT_DRIFT_THRESHOLD_MS ||
                (lastRemoteState == "play") != isPlaying
            if (needsSync) {
                lastRemoteEventTime = System.currentTimeMillis()
                if (lastRemoteState == "play") {
                    _watchPartyCommands.tryEmit(WatchPartyPlayerCommand.SeekAndPlay(targetMs))
                } else {
                    _watchPartyCommands.tryEmit(WatchPartyPlayerCommand.SeekAndPause(lastRemotePositionMs))
                }
            }
        }
        syncWebSocketClient.sendRequestSync()
    }

    fun reportLocalPosition(localPositionMs: Long, isPlaying: Boolean, isBuffering: Boolean = false) {
        localIsPlaying = isPlaying
        if (localPositionMs >= 0L) {
            latestPlayerPositionMs = localPositionMs
        }

        if (!uiState.value.isConnectedToWatchParty) return
        if (amIHost) return // Host is the clock authority; never chase other viewers
        if (isBuffering) return // Never hard-seek while buffering (resets TDLib stream buffer)
        if (lastRemoteServerTime == 0L) return // No remote reference yet
        if (lastRemoteState != "play" || !isPlaying) return // Only drift-correct during playback

        val now = System.currentTimeMillis()

        // COOLDOWN: Don't drift-correct right after receiving a remote event.
        if (now - lastRemoteEventTime < REMOTE_EVENT_COOLDOWN_MS) return

        // Calculate what the expected position should be using clock-offset-compensated server time.
        val elapsedSinceRemoteEvent = (estimatedServerNowMs() - lastRemoteServerTime).coerceAtLeast(0L)
        val expectedPosition = lastRemotePositionMs + elapsedSinceRemoteEvent
        val drift = localPositionMs - expectedPosition // positive = ahead, negative = behind

        val absDrift = kotlin.math.abs(drift)

        if (absDrift > DRIFT_THRESHOLD_MS) {
            if (now - lastHardSyncTime < MIN_HARD_SYNC_INTERVAL_MS) return
            lastHardSyncTime = now
            _watchPartyCommands.tryEmit(WatchPartyPlayerCommand.HardSync(expectedPosition))
        } else if (absDrift > SOFT_DRIFT_THRESHOLD_MS) {
            val speed = if (drift < 0) CATCH_UP_SPEED else SLOW_DOWN_SPEED
            if (lastAdjustedSpeed != speed) {
                lastAdjustedSpeed = speed
                _watchPartyCommands.tryEmit(WatchPartyPlayerCommand.AdjustSpeed(speed))
            }
        } else {
            if (lastAdjustedSpeed != NORMAL_SPEED) {
                lastAdjustedSpeed = NORMAL_SPEED
                _watchPartyCommands.tryEmit(WatchPartyPlayerCommand.AdjustSpeed(NORMAL_SPEED))
            }
        }
    }

    fun sendPlayToWatchParty(positionMs: Long) {
        if (!uiState.value.isConnectedToWatchParty) return
        if (uiState.value.watchPartyHostControlOnly && !amIHost) return
        if (!amIHost && (!hasReceivedInitialRoomSync || !watchPartyHasStarted)) return
        if (amIHost) {
            watchPartyHasStarted = true
            hostSentInitialState = true
            internalUiState.update {
                it.copy(
                    watchPartyRoomState = "play",
                    watchPartyHasStarted = true,
                    watchPartyWaitingForHost = false,
                )
            }
        }
        syncWebSocketClient.sendPlay(positionMs.coerceAtLeast(0L))
    }

    fun sendPauseToWatchParty(positionMs: Long) {
        if (!uiState.value.isConnectedToWatchParty) return
        if (uiState.value.watchPartyHostControlOnly && !amIHost) return
        if (!amIHost && (!hasReceivedInitialRoomSync || !watchPartyHasStarted)) return
        if (amIHost) {
            internalUiState.update { it.copy(watchPartyRoomState = "pause") }
        }
        syncWebSocketClient.sendPause(positionMs.coerceAtLeast(0L))
    }

    fun sendSeekToWatchParty(positionMs: Long) {
        if (!uiState.value.isConnectedToWatchParty) return
        if (uiState.value.watchPartyHostControlOnly && !amIHost) return
        if (!amIHost && (!hasReceivedInitialRoomSync || !watchPartyHasStarted)) return
        if (amIHost && positionMs > 0L) {
            watchPartyHasStarted = true
            internalUiState.update {
                it.copy(
                    watchPartyHasStarted = true,
                    watchPartyWaitingForHost = false,
                )
            }
        }
        syncWebSocketClient.sendSeek(positionMs.coerceAtLeast(0L))
    }

    fun sendChatMessage(message: String) {
        if (uiState.value.isConnectedToWatchParty && message.isNotBlank()) {
            syncWebSocketClient.sendChat(message)
        }
    }

    private fun formatTime(ms: Long): String {
        val seconds = (ms / 1000) % 60
        val minutes = (ms / (1000 * 60)) % 60
        val hours = (ms / (1000 * 60 * 60)) % 24
        return if (hours > 0) {
            String.format("%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format("%02d:%02d", minutes, seconds)
        }
    }

    private fun addSystemMessage(text: String) {
        val msg = WatchPartyMessage(
            sender = "System",
            message = text,
            isSystem = true,
            id = nextChatMessageId++,
        )
        internalUiState.update {
            it.copy(watchPartyMessages = (it.watchPartyMessages + msg).takeLast(MAX_CHAT_MESSAGES))
        }
    }

    private val roomPattern = Regex("^ROXY-[0-9A-Fa-f]{4}$")

    fun joinWatchPartyFromDeepLink(
        roomId: String,
        onResult: (streamUrl: String?, videoName: String?, error: String?) -> Unit
    ) {
        if (!dev.roxy.kryptonplayer.core.common.AppSecurityManager.watchPartyEnabled) {
            onResult(null, null, "Watch Party is temporarily paused.")
            return
        }
        val sanitizedRoomId = roomId.trim().uppercase()
        if (!roomPattern.matches(sanitizedRoomId)) {
            onResult(null, null, "Invalid Room Code format. Must be ROXY-XXXX.")
            return
        }

        viewModelScope.launch {
            internalUiState.update { it.copy(isJoiningFromDeepLink = true) }
            try {
                watchPartyRepository.joinSyncRoom(sanitizedRoomId)
                    .onSuccess { response ->
                        val playbackUri = response.toPlaybackUri()
                        if (playbackUri.isNullOrBlank()) {
                            onResult(
                                null,
                                response.videoName,
                                "This room uses a local video (${response.videoName ?: "unknown"}). Open that file on your device to join.",
                            )
                        } else {
                            onResult(playbackUri, response.videoName ?: "Watch Party Video", null)
                        }
                    }
                    .onFailure { err ->
                        onResult(null, null, err.message ?: "Watch Party room not found or expired.")
                    }
            } catch (e: Exception) {
                onResult(null, null, e.message ?: "Failed to connect to sync server.")
            } finally {
                internalUiState.update { it.copy(isJoiningFromDeepLink = false) }
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        stopHeartbeat()
        syncWebSocketClient.disconnect()
    }


    suspend fun getPlaylistFromUri(uri: Uri): List<Video> {
        return getSortedPlaylistUseCase.invoke(uri)
    }

    fun updateVideoZoom(uri: String, zoom: Float) {
        viewModelScope.launch {
            mediaRepository.updateMediumZoom(uri, zoom)
        }
    }

    fun updatePlayerBrightness(value: Float) {
        viewModelScope.launch {
            preferencesRepository.updatePlayerPreferences { it.copy(playerBrightness = value) }
        }
    }

    fun updateVideoContentScale(contentScale: VideoContentScale) {
        viewModelScope.launch {
            preferencesRepository.updatePlayerPreferences { it.copy(playerVideoZoom = contentScale) }
        }
    }

    fun setLoopMode(loopMode: LoopMode) {
        viewModelScope.launch {
            preferencesRepository.updatePlayerPreferences { it.copy(loopMode = loopMode) }
        }
    }

    fun updatePlayerPreferences(update: (PlayerPreferences) -> PlayerPreferences) {
        viewModelScope.launch {
            preferencesRepository.updatePlayerPreferences(update)
        }
    }

    fun updateApplicationPreferences(update: (ApplicationPreferences) -> ApplicationPreferences) {
        viewModelScope.launch {
            preferencesRepository.updateApplicationPreferences(update)
        }
    }

    fun setQualityUrls(urls: List<String>) {
        internalUiState.update { it.copy(qualityUrls = urls) }
    }

    fun onVideoZoomEvent(event: VideoZoomEvent) {
        when (event) {
            is VideoZoomEvent.ContentScaleChanged -> {
                updateVideoContentScale(event.contentScale)
            }
            is VideoZoomEvent.ZoomChanged -> {
                updateVideoZoom(event.mediaItem.mediaId, event.zoom)
            }
        }
    }

    fun onSubtitleOptionEvent(event: SubtitleOptionsEvent) {
        when (event) {
            is SubtitleOptionsEvent.DelayChanged -> {
                updateSubtitleDelay(event.mediaItem.mediaId, event.delay)
            }
            is SubtitleOptionsEvent.SpeedChanged -> {
                updateSubtitleSpeed(event.mediaItem.mediaId, event.speed)
            }
        }
    }

    private fun updateSubtitleDelay(uri: String, delay: Long) {
        viewModelScope.launch {
            mediaRepository.updateSubtitleDelay(uri, delay)
        }
    }

    private fun updateSubtitleSpeed(uri: String, speed: Float) {
        viewModelScope.launch {
            mediaRepository.updateSubtitleSpeed(uri, speed)
        }
    }
}

@Stable
data class PlayerUiState(
    val playerPreferences: PlayerPreferences? = null,
    val applicationPreferences: ApplicationPreferences? = null,
    val qualityUrls: List<String> = emptyList(),
    val watchPartyRoomId: String? = null,
    val isConnectedToWatchParty: Boolean = false,
    val isWatchPartyHost: Boolean = false,
    val watchPartyRoomState: String = "pause",
    val watchPartyHasStarted: Boolean = false,
    val watchPartyWaitingForHost: Boolean = false,
    val watchPartyHostUsername: String? = null,
    val watchPartyVideoName: String? = null,
    val watchPartyHostControlOnly: Boolean = false,
    val watchPartyMembers: List<SyncMember> = emptyList(),
    val watchPartyMemberCount: Int = 0,
    val watchPartyMessages: List<WatchPartyMessage> = emptyList(),
    val currentPlayerPositionMs: Long = -1L,
    val isJoiningFromDeepLink: Boolean = false
)

data class WatchPartyMessage(
    val sender: String,
    val message: String,
    val isSystem: Boolean = false,
    val timestamp: String = "",
    val senderUserId: Int = 0,
    val isFromMe: Boolean = false,
    val isHost: Boolean = false,
    val sentAtMs: Long = 0L,
    val id: Long = 0L,
)

sealed interface WatchPartyPlayerCommand {
    data class SeekAndPlay(val positionMs: Long) : WatchPartyPlayerCommand
    data class SeekAndPause(val positionMs: Long) : WatchPartyPlayerCommand
    data class Seek(val positionMs: Long) : WatchPartyPlayerCommand
    data class HardSync(val positionMs: Long) : WatchPartyPlayerCommand
    data class AdjustSpeed(val speed: Float) : WatchPartyPlayerCommand
}

sealed interface PlayerEvent

sealed interface OnlineSubtitleSearchState {
    data object Idle : OnlineSubtitleSearchState
    data object Loading : OnlineSubtitleSearchState
    data class Success(val subtitles: List<dev.roxy.kryptonplayer.core.data.network.subtitles.OnlineSubtitleItem>) : OnlineSubtitleSearchState
    data class Error(val message: String) : OnlineSubtitleSearchState
}

sealed interface TranslationState {
    data object Idle : TranslationState
    data class Translating(val progress: Float) : TranslationState
    data class Success(val file: java.io.File) : TranslationState
    data class Error(val message: String) : TranslationState
}

sealed interface XRayUiState {
    data object Idle : XRayUiState
    data object Loading : XRayUiState
    data class Success(
        val title: String,
        val overview: String?,
        val director: String?,
        val rating: Double,
        val releaseYear: String?,
        val posterPath: String? = null,
        val backdropPath: String? = null,
        val genres: List<String> = emptyList(),
        val cast: List<dev.roxy.kryptonplayer.core.data.network.models.TmdbCastMember>,
        val crew: List<dev.roxy.kryptonplayer.core.data.network.models.TmdbCrewMember> = emptyList()
    ) : XRayUiState
    data class Error(val message: String) : XRayUiState
}


sealed interface ShazamRecognitionUiState {
    data object Idle : ShazamRecognitionUiState
    data class Listening(val amplitude: Float = 0f) : ShazamRecognitionUiState
    data object Analyzing : ShazamRecognitionUiState
    data class Success(val track: dev.roxy.kryptonplayer.core.data.shazam.ShazamRecognizedTrack) : ShazamRecognitionUiState
    data class Error(val message: String) : ShazamRecognitionUiState
}

sealed interface SoundtrackUiState {
    data object Idle : SoundtrackUiState
    data object Loading : SoundtrackUiState
    data class Success(val tracks: List<dev.roxy.kryptonplayer.core.data.repository.SoundtrackItem>) : SoundtrackUiState
    data class Error(val message: String) : SoundtrackUiState
}

