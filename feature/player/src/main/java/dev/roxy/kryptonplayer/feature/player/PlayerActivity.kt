package dev.roxy.kryptonplayer.feature.player

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import androidx.core.net.toUri
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.activity.viewModels
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.util.Consumer
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import dagger.hilt.android.AndroidEntryPoint
import dev.roxy.kryptonplayer.core.common.extensions.getMediaContentUri
import dev.roxy.kryptonplayer.core.common.extensions.safeQueryParameter
import dev.roxy.kryptonplayer.core.common.playback.PlaybackController
import dev.roxy.kryptonplayer.core.common.playback.PlaybackEvent
import dev.roxy.kryptonplayer.core.common.playback.PlaybackLoopMode
import dev.roxy.kryptonplayer.core.data.modules.KryptonModuleRegistry
import dev.roxy.kryptonplayer.core.ui.theme.KryptonPlayerTheme
import dev.roxy.kryptonplayer.core.ui.theme.LocalPlaybackController
import dev.roxy.kryptonplayer.feature.player.extensions.registerForSuspendActivityResult
import dev.roxy.kryptonplayer.feature.player.extensions.seekBack
import dev.roxy.kryptonplayer.feature.player.extensions.seekForward
import dev.roxy.kryptonplayer.feature.player.utils.PlayerApi
import java.util.concurrent.CopyOnWriteArrayList
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

val LocalUseMaterialYouControls = compositionLocalOf { false }

@SuppressLint("UnsafeOptInUsageError")
@AndroidEntryPoint
class PlayerActivity : ComponentActivity() {

    private val viewModel: PlayerViewModel by viewModels()
    val playerPreferences get() = viewModel.uiState.value.playerPreferences

    private val onWindowAttributesChangedListener = CopyOnWriteArrayList<Consumer<WindowManager.LayoutParams?>>()

    private var isPlaybackFinished = false
    private var playInBackground: Boolean = false
    private var isIntentNew: Boolean = true
    private var isStarted: Boolean = false
    private var handledNewIntentInBackground: Boolean = false
    private var playVideoJob: Job? = null

    /**
     * Player
     */
    @Inject
    lateinit var playbackController: PlaybackController

    @Inject
    lateinit var moduleRegistry: KryptonModuleRegistry

    private var eventsJob: Job? = null
    private lateinit var playerApi: PlayerApi

    private val subtitleFileSuspendLauncher = registerForSuspendActivityResult(OpenDocument())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        playerApi = PlayerApi(this)
        intent?.data?.let { initialUri ->
            if (initialUri.path?.contains("/sync/join/") != true && initialUri.host != "sync") {
                playbackController.prewarmUri(initialUri)
            }
        }
        // Eagerly materialize the Hilt ViewModel on the main thread before any background coroutines run.
        val playerViewModel = viewModel

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )

        setContent {
            val uiState by playerViewModel.uiState.collectAsStateWithLifecycle()
            val activeLook by moduleRegistry.activeLook.collectAsStateWithLifecycle()
            val appPreferences = uiState.applicationPreferences ?: dev.roxy.kryptonplayer.core.model.ApplicationPreferences()
            CompositionLocalProvider(
                LocalUseMaterialYouControls provides (uiState.playerPreferences?.useMaterialYouControls == true),
                LocalPlaybackController provides playbackController,
            ) {
                KryptonPlayerTheme(
                    darkTheme = true,
                    highContrastDarkTheme = appPreferences.useHighContrastDarkTheme,
                    dynamicColor = appPreferences.useDynamicColors,
                    customThemeValue = appPreferences.customThemeValue,
                    pureBlack = appPreferences.pureBlack,
                    activeLook = activeLook,
                ) {
                    MediaPlayerScreen(
                        player = playbackController,
                        viewModel = playerViewModel,
                        playerPreferences = uiState.playerPreferences ?: return@KryptonPlayerTheme,
                        appPreferences = appPreferences,
                        onSelectSubtitleClick = {
                            lifecycleScope.launch {
                                val uri = subtitleFileSuspendLauncher.launch(
                                    arrayOf(
                                        "application/x-subrip",
                                        "application/ttml+xml",
                                        "text/vtt",
                                        "text/x-ssa",
                                        "application/octet-stream",
                                        "text/*",
                                    ),
                                ) ?: return@launch
                                runCatching {
                                    contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                playbackController.addExternalSubtitle(uri, select = true)
                            }
                        },
                        onOnlineSubtitleSelected = { file ->
                            playbackController.addExternalSubtitle(Uri.fromFile(file), select = true)
                        },
                        onBackClick = {
                            if (playerPreferences?.autoBackgroundPlay == true && playbackController.state.value.currentItem != null) {
                                playInBackground = true
                                finish()
                            } else {
                                finishAndStopPlayerSession()
                            }
                        },
                        onPlayInBackgroundClick = {
                            playInBackground = true
                            finish()
                        },
                    )
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        isStarted = true
        eventsJob?.cancel()
        eventsJob = lifecycleScope.launch {
            playbackController.events.collect { event ->
                when (event) {
                    is PlaybackEvent.MediaItemTransition -> {
                        intent.data = event.item?.uri
                    }
                    is PlaybackEvent.IsPlayingChanged -> {
                        updateKeepScreenOnFlag()
                    }
                    is PlaybackEvent.PlaybackEnded -> {
                        if (playbackController.state.value.repeatMode == PlaybackLoopMode.OFF) {
                            isPlaybackFinished = true
                            finishAndStopPlayerSession()
                        }
                    }
                    else -> Unit
                }
            }
        }
        updateKeepScreenOnFlag()
        if (handledNewIntentInBackground) {
            handledNewIntentInBackground = false
        } else {
            startPlayback()
        }
    }

    override fun onStop() {
        isStarted = false
        val snap = playbackController.state.value
        viewModel.playWhenReady = snap.isPlaying || snap.isLoading
        eventsJob?.cancel()
        eventsJob = null

        val shouldPlayInBackground = playInBackground || playerPreferences?.autoBackgroundPlay == true
        if (subtitleFileSuspendLauncher.isAwaitingResult || !shouldPlayInBackground) {
            playbackController.pause()
        } else if (!snap.isIdle && snap.currentItem != null) {
            dev.roxy.kryptonplayer.feature.player.service.PlayerService.start(this)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && isInPictureInPictureMode) {
            finish()
            if (!shouldPlayInBackground) {
                playbackController.stop(clearPlaylist = true)
            }
        }
        super.onStop()
    }

    override fun onDestroy() {
        val shouldPlayInBackground = playInBackground || playerPreferences?.autoBackgroundPlay == true
        if (isFinishing && !isChangingConfigurations && !shouldPlayInBackground) {
            runCatching { playbackController.stop(clearPlaylist = true) }
        }
        super.onDestroy()
    }

    private fun startPlayback() {
        val uri = intent.data ?: return

        val isCustomScheme = (uri.scheme == "kryptonplayer" || uri.scheme == "nextplayer") && uri.host == "sync" && uri.pathSegments.firstOrNull() == "join"
        val isHttpsScheme = (uri.scheme == "http" || uri.scheme == "https") && dev.roxy.kryptonplayer.core.data.network.NetworkConfig.isWorkerHost(uri.host) && uri.path?.contains("/sync/join/") == true

        if (isCustomScheme || isHttpsScheme) {
            val roomId = uri.lastPathSegment
            if (roomId != null) {
                joinWatchPartyFromDeepLink(roomId)
                return
            }
        }

        val qualityUrls = intent.getStringArrayListExtra("quality_urls")
        if (qualityUrls != null) {
            viewModel.setQualityUrls(qualityUrls)
        }

        val wpRoomId = intent.getStringExtra("watch_party_room_id")?.trim()?.uppercase()?.takeIf { it.isNotBlank() }
        val wpToken = intent.getStringExtra("watch_party_token")?.takeIf {
            it.startsWith("tg_") || it.startsWith("guest_")
        }
        if (wpRoomId != null) {
            viewModel.activateWatchPartyRoom(roomId = wpRoomId, hostToken = wpToken)
            if (isIntentNew && wpToken == null) {
                // Guests stay paused until Watch Party room_info confirms the host has started playback.
                viewModel.playWhenReady = false
            }
        }

        val snap = playbackController.state.value
        val currentItem = snap.currentItem
        val incomingHeaders = playerApi.getHeaders()
        val isSessionActive = !snap.isEnded && !snap.isIdle && snap.error == null && snap.playlist.isNotEmpty()
        val returningFromBackground = !isIntentNew && currentItem != null && isSessionActive
        val isNewUriTheCurrentMediaItem = currentItem?.uri?.toString() == uri.toString() &&
            currentItem.httpHeaders == incomingHeaders &&
            isSessionActive

        if (returningFromBackground || isNewUriTheCurrentMediaItem) {
            isIntentNew = false
            if (viewModel.playWhenReady) {
                playbackController.play()
            } else {
                playbackController.pause()
            }
            return
        }

        isIntentNew = false

        playVideoJob?.cancel()
        playVideoJob = lifecycleScope.launch {
            playVideo(uri)
        }
    }

    private fun joinWatchPartyFromDeepLink(roomId: String) {
        val cleanRoom = roomId.trim().uppercase()
        viewModel.joinWatchPartyFromDeepLink(cleanRoom) { streamUrl, videoName, err ->
            if (err != null) {
                android.widget.Toast.makeText(this, err, android.widget.Toast.LENGTH_LONG).show()
                finish()
            } else if (streamUrl != null) {
                intent.data = Uri.parse(streamUrl)
                intent.putExtra("watch_party_room_id", cleanRoom)
                intent.removeExtra("watch_party_token")
                if (!videoName.isNullOrBlank()) {
                    intent.putExtra("title", videoName)
                }
                if (streamUrl.startsWith("tdlib://", ignoreCase = true)) {
                    intent.putExtra("is_telegram_cloud", true)
                }
                viewModel.playWhenReady = false
                viewModel.activateWatchPartyRoom(roomId = cleanRoom, hostToken = null)
                isIntentNew = true
                startPlayback()
            }
        }
    }

    private suspend fun playVideo(uri: Uri) = withContext(Dispatchers.Main.immediate) {
        val currentIntent = intent
        val isTelegramMedia = currentIntent.getBooleanExtra("is_telegram_cloud", false) ||
            uri.scheme == "tdlib" ||
            uri.path?.contains("offline_media") == true ||
            (uri.scheme == "file" && (uri.path?.contains("/files/") == true || uri.path?.contains("offline_media") == true))

        val apiPlaylist = playerApi.getPlaylist()
        val apiTitle = playerApi.title
        val apiPosition = playerApi.position?.toLong()
        val apiSubs = playerApi.getSubs().map { it.uri }
        val apiHeaders = playerApi.getHeaders()
        val apiArtworkUri = currentIntent.getStringExtra("artwork_uri")
            ?.takeIf { it.isNotBlank() }
            ?.toUri()

        val mediaContentUri = if (isTelegramMedia) {
            null
        } else {
            withContext(Dispatchers.IO) { getMediaContentUri(uri) }
        }

        val playlist = apiPlaylist.takeIf { it.isNotEmpty() }
            ?: mediaContentUri?.let { mediaUri ->
                // ViewModelLazy must be read on Main; getPlaylistFromUri already switches to Default internally.
                val sortedVideos = viewModel.getPlaylistFromUri(mediaUri)
                withContext(Dispatchers.Default) {
                    sortedVideos
                        .map { it.uriString }
                        .toMutableList()
                        .apply {
                            if (!contains(mediaUri.toString())) {
                                add(index = 0, element = mediaUri.toString())
                            }
                        }
                }
            } ?: listOf(uri.toString())

        val targetUriStr = (mediaContentUri ?: uri).toString()
        val (mediaItemIndexToPlay, mediaItems) = withContext(Dispatchers.Default) {
            val indexToPlay = playlist.indexOfFirst { it == targetUriStr }.takeIf { it >= 0 } ?: 0
            val items = playlist.mapIndexed { index, itemUriStr ->
                val parsedUri = itemUriStr.toUri()
                val streamTitle = if (index == indexToPlay) {
                    apiTitle?.takeIf { it.isNotBlank() && !it.startsWith("tdlib://", ignoreCase = true) }
                        ?: parsedUri.safeQueryParameter("title")?.takeIf { it.isNotBlank() }
                        ?: parsedUri.safeQueryParameter("fileName")?.takeIf { it.isNotBlank() }
                        ?: parsedUri.safeQueryParameter("name")?.takeIf { it.isNotBlank() }
                        ?: parsedUri.safeQueryParameter("caption")?.takeIf { it.isNotBlank() }
                        ?: parsedUri.lastPathSegment?.takeIf { it.isNotBlank() && !it.equals("stream", ignoreCase = true) }
                        ?: ""
                } else {
                    parsedUri.safeQueryParameter("fileName")?.takeIf { it.isNotBlank() }
                        ?: parsedUri.safeQueryParameter("name")?.takeIf { it.isNotBlank() }
                        ?: parsedUri.safeQueryParameter("title")?.takeIf { it.isNotBlank() }
                        ?: parsedUri.lastPathSegment?.takeIf { it.isNotBlank() && !it.equals("stream", ignoreCase = true) }
                        ?: ""
                }
                val itemSubs = if (index == indexToPlay) apiSubs else emptyList()
                val itemHeaders = if (index == indexToPlay) apiHeaders else emptyMap()
                dev.roxy.kryptonplayer.core.common.playback.PlaybackMediaItem(
                    mediaId = itemUriStr,
                    uri = parsedUri,
                    title = streamTitle,
                    artworkUri = if (index == indexToPlay) apiArtworkUri else null,
                    positionMs = if (index == indexToPlay) apiPosition ?: 0L else 0L,
                    externalSubtitles = itemSubs,
                    httpHeaders = itemHeaders,
                )
            }
            indexToPlay to items
        }

        val isWatchPartyGuest = !currentIntent.getStringExtra("watch_party_room_id").isNullOrBlank() &&
            currentIntent.getStringExtra("watch_party_token").isNullOrBlank()
        playbackController.setPlaylist(
            items = mediaItems,
            startIndex = mediaItemIndexToPlay,
            startPositionMs = apiPosition ?: -1L,
            playWhenReady = if (isWatchPartyGuest) false else viewModel.playWhenReady,
        )
    }

    override fun finish() {
        if (::playerApi.isInitialized && playerApi.shouldReturnResult) {
            val snap = playbackController.state.value
            val result = playerApi.getResult(
                isPlaybackFinished = isPlaybackFinished,
                duration = snap.durationMs.takeIf { it > 0L } ?: -1L,
                position = snap.currentPositionMs,
            )
            setResult(RESULT_OK, result)
        }
        super.finish()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val newUri = intent.data
        if (newUri != null) {
            if (newUri.path?.contains("/sync/join/") != true && newUri.host != "sync") {
                playbackController.prewarmUri(newUri)
            }
            setIntent(intent)
            playerApi = PlayerApi(this)
            isIntentNew = true
            if (newUri.path?.contains("/sync/join/") != true && newUri.host != "sync" &&
                intent.getStringExtra("watch_party_room_id").isNullOrBlank()
            ) {
                viewModel.playWhenReady = true
            }
            handledNewIntentInBackground = !isStarted
            startPlayback()
        }
    }

    private fun updateKeepScreenOnFlag() {
        if (playbackController.state.value.isPlaying) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    private fun finishAndStopPlayerSession() {
        finish()
        playbackController.stop(clearPlaylist = true)
    }

    override fun onWindowAttributesChanged(params: WindowManager.LayoutParams?) {
        super.onWindowAttributesChanged(params)
        for (listener in onWindowAttributesChangedListener) {
            listener.accept(params)
        }
    }

    fun addOnWindowAttributesChangedListener(listener: Consumer<WindowManager.LayoutParams?>) {
        onWindowAttributesChangedListener.add(listener)
    }

    fun removeOnWindowAttributesChangedListener(listener: Consumer<WindowManager.LayoutParams?>) {
        onWindowAttributesChangedListener.remove(listener)
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_RUNNING_LOW) {
            dev.roxy.kryptonplayer.feature.player.state.SeekbarThumbnailState.clearAllCaches()
            System.gc()
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        return when (keyCode) {
            KeyEvent.KEYCODE_DPAD_CENTER,
            KeyEvent.KEYCODE_ENTER,
            KeyEvent.KEYCODE_NUMPAD_ENTER,
            KeyEvent.KEYCODE_SPACE -> {
                playbackController.togglePlayPause()
                true
            }

            KeyEvent.KEYCODE_MEDIA_STOP -> {
                playbackController.pause()
                finish()
                true
            }

            KeyEvent.KEYCODE_DPAD_LEFT,
            KeyEvent.KEYCODE_MEDIA_REWIND -> {
                playbackController.seekBack()
                true
            }

            KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                playbackController.seekForward()
                true
            }

            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                playbackController.togglePlayPause()
                true
            }

            KeyEvent.KEYCODE_MEDIA_PLAY -> {
                playbackController.play()
                true
            }

            KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                playbackController.pause()
                true
            }

            KeyEvent.KEYCODE_MEDIA_NEXT -> {
                playbackController.seekToNext()
                true
            }

            KeyEvent.KEYCODE_MEDIA_PREVIOUS -> {
                playbackController.seekToPrevious()
                true
            }

            else -> super.onKeyDown(keyCode, event)
        }
    }
}
