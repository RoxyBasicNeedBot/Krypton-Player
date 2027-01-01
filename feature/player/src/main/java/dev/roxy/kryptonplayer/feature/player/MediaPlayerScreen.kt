package dev.roxy.kryptonplayer.feature.player

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.derivedStateOf
import dev.roxy.kryptonplayer.feature.player.ui.ringtone.RingtoneMakerBottomSheet
import dev.roxy.kryptonplayer.feature.player.ui.clipmaker.VideoClipMakerBottomSheet
import dev.roxy.kryptonplayer.core.data.lyrics.LyricsUiState
import dev.roxy.kryptonplayer.feature.player.ui.lyrics.LyricsTogglePopover
import dev.roxy.kryptonplayer.feature.player.state.rememberAudioOutputState
import dev.roxy.kryptonplayer.feature.player.ui.AudioOutputBottomSheet
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.roxy.kryptonplayer.core.common.playback.PlaybackController
import dev.roxy.kryptonplayer.core.common.playback.PlaybackEvent
import dev.roxy.kryptonplayer.core.model.ApplicationPreferences
import dev.roxy.kryptonplayer.core.model.ControlButtonsPosition
import dev.roxy.kryptonplayer.core.model.PlayerPreferences
import dev.roxy.kryptonplayer.core.ui.R as coreUiR
import dev.roxy.kryptonplayer.core.ui.components.TelegramAnimatedEmoji
import dev.roxy.kryptonplayer.core.ui.components.TelegramAnimatedEmojis
import dev.roxy.kryptonplayer.core.ui.extensions.copy
import dev.roxy.kryptonplayer.feature.player.buttons.NextButton
import dev.roxy.kryptonplayer.feature.player.buttons.PlayPauseButton
import dev.roxy.kryptonplayer.feature.player.buttons.PlayerButton
import dev.roxy.kryptonplayer.feature.player.buttons.PreviousButton
import dev.roxy.kryptonplayer.feature.player.buttons.SeekBackButton
import dev.roxy.kryptonplayer.feature.player.buttons.SeekForwardButton
import dev.roxy.kryptonplayer.feature.player.state.ControlsVisibilityState
import dev.roxy.kryptonplayer.feature.player.state.VerticalGesture
import dev.roxy.kryptonplayer.feature.player.state.rememberBrightnessState
import dev.roxy.kryptonplayer.feature.player.state.rememberControlsVisibilityState
import dev.roxy.kryptonplayer.feature.player.state.rememberErrorState
import dev.roxy.kryptonplayer.feature.player.state.rememberMediaPresentationState
import dev.roxy.kryptonplayer.feature.player.state.rememberMetadataState
import dev.roxy.kryptonplayer.feature.player.state.rememberSeekbarThumbnailState
import dev.roxy.kryptonplayer.feature.player.state.rememberPictureInPictureState
import dev.roxy.kryptonplayer.feature.player.state.rememberRotationState
import dev.roxy.kryptonplayer.feature.player.state.rememberSeekGestureState
import dev.roxy.kryptonplayer.feature.player.state.rememberTapGestureState
import dev.roxy.kryptonplayer.feature.player.state.rememberVideoZoomAndContentScaleState
import dev.roxy.kryptonplayer.feature.player.state.rememberVolumeAndBrightnessGestureState
import dev.roxy.kryptonplayer.feature.player.state.rememberVolumeState
import dev.roxy.kryptonplayer.feature.player.extensions.nameRes
import dev.roxy.kryptonplayer.feature.player.state.seekAmountFormatted
import dev.roxy.kryptonplayer.feature.player.state.seekToPositionFormated
import dev.roxy.kryptonplayer.feature.player.ui.DoubleTapIndicator
import dev.roxy.kryptonplayer.feature.player.ui.OverlayShowView
import dev.roxy.kryptonplayer.feature.player.ui.OverlayView
import dev.roxy.kryptonplayer.feature.player.ui.SeekIndicatorOverlay
import dev.roxy.kryptonplayer.feature.player.ui.SpeedSliderHUD
import dev.roxy.kryptonplayer.feature.player.ui.VerticalProgressView
import dev.roxy.kryptonplayer.feature.player.ui.controls.ControlsBottomView
import dev.roxy.kryptonplayer.feature.player.ui.controls.ControlsTopView
import kotlin.time.Duration.Companion.seconds
import androidx.compose.runtime.DisposableEffect
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.IconButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.Image
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.foundation.clickable

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

val LocalControlsVisibilityState = compositionLocalOf<ControlsVisibilityState?> { null }

@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MediaPlayerScreen(
    player: PlaybackController?,
    viewModel: PlayerViewModel,
    playerPreferences: PlayerPreferences,
    appPreferences: ApplicationPreferences,
    modifier: Modifier = Modifier,
    onSelectSubtitleClick: () -> Unit,
    onOnlineSubtitleSelected: (java.io.File) -> Unit = {},
    onBackClick: () -> Unit,
    onPlayInBackgroundClick: () -> Unit,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var showOnlineSubtitlesSheet by remember { mutableStateOf(false) }
    val volumeState = rememberVolumeState(
        player = player,
        showVolumePanelIfHeadsetIsOn = playerPreferences.showSystemVolumePanel,
        enableVolumeBoost = playerPreferences.enableVolumeBoost,
    )
    player ?: return
    val metadataState = rememberMetadataState(player)
    val mediaPresentationState = rememberMediaPresentationState(player)
    val seekbarThumbnailState = rememberSeekbarThumbnailState()
    // Set video URI for thumbnail extraction — keyed on currentUri state which updates on media item transition
    LaunchedEffect(mediaPresentationState.currentUri) {
        seekbarThumbnailState.setVideoUri(mediaPresentationState.currentUri)
    }
    val controlsVisibilityState = rememberControlsVisibilityState(
        player = player,
        hideAfter = playerPreferences.controllerAutoHideTimeout.seconds,
    )
    val tapGestureState = rememberTapGestureState(
        player = player,
        doubleTapGesture = playerPreferences.doubleTapGesture,
        seekIncrementMillis = playerPreferences.seekIncrement.seconds.inWholeMilliseconds,
        useLongPressGesture = playerPreferences.useLongPressControls,
        longPressSpeed = playerPreferences.longPressControlsSpeed,
    )
    val seekGestureState = rememberSeekGestureState(
        player = player,
        sensitivity = playerPreferences.seekSensitivity,
        enableSeekGesture = playerPreferences.useSeekControls,
    )
    val pictureInPictureState = rememberPictureInPictureState(
        player = player,
        autoEnter = playerPreferences.autoPip,
    )
    val videoZoomAndContentScaleState = rememberVideoZoomAndContentScaleState(
        player = player,
        initialContentScale = playerPreferences.playerVideoZoom,
        enableZoomGesture = playerPreferences.useZoomControls,
        enablePanGesture = playerPreferences.enablePanGesture,
        onEvent = viewModel::onVideoZoomEvent,
    )
    val brightnessState = rememberBrightnessState()
    val volumeAndBrightnessGestureState = rememberVolumeAndBrightnessGestureState(
        volumeState = volumeState,
        brightnessState = brightnessState,
        enableVolumeGesture = playerPreferences.enableVolumeSwipeGesture,
        enableBrightnessGesture = playerPreferences.enableBrightnessSwipeGesture,
        volumeGestureSensitivity = playerPreferences.volumeGestureSensitivity,
        brightnessGestureSensitivity = playerPreferences.brightnessGestureSensitivity,
    )
    val rotationState = rememberRotationState(
        player = player,
        screenOrientation = playerPreferences.playerScreenOrientation,
    )
    val errorState = rememberErrorState(player = player)


    var showChatPanel by remember { mutableStateOf(false) }
    var lastSeenChatMsgId by remember { mutableStateOf(0L) }
    val unreadChatCount by remember(uiState.watchPartyMessages, showChatPanel, lastSeenChatMsgId) {
        derivedStateOf {
            if (showChatPanel) 0
            else uiState.watchPartyMessages.count { !it.isSystem && !it.isFromMe && it.id > lastSeenChatMsgId }
        }
    }
    LaunchedEffect(showChatPanel, uiState.watchPartyMessages.size) {
        if (showChatPanel) {
            val maxId = uiState.watchPartyMessages.maxOfOrNull { it.id } ?: 0L
            if (maxId > lastSeenChatMsgId) lastSeenChatMsgId = maxId
        }
    }
    var showWatchPartyInfoDialog by remember { mutableStateOf(false) }
    var showUsbCastSheet by remember { mutableStateOf(false) }
    var showBookmarkSheet by remember { mutableStateOf(false) }
    var showXRaySheet by remember { mutableStateOf(false) }
    var showSoundtrackSheet by remember { mutableStateOf(false) }
    var showProHud by remember { mutableStateOf(false) }
    var showLiveLyricsSheet by rememberSaveable { mutableStateOf(false) }
    var showClipMakerSheet by rememberSaveable { mutableStateOf(false) }
    var showRingtoneMakerSheet by rememberSaveable { mutableStateOf(false) }
    val audioOutputState = rememberAudioOutputState()
    var showAudioOutputSheet by rememberSaveable { mutableStateOf(false) }
    val hasLyrics by viewModel.hasLyrics.collectAsStateWithLifecycle()
    val lyricsUiState by viewModel.lyricsState.collectAsStateWithLifecycle()
    val activeInlineLyrics = (lyricsUiState as? LyricsUiState.Available)?.lyrics
    val skipSegments by viewModel.skipSegments.collectAsStateWithLifecycle()
    val context = androidx.compose.ui.platform.LocalContext.current
    val hostView = androidx.compose.ui.platform.LocalView.current

    androidx.compose.runtime.DisposableEffect(hostView, playerPreferences.keepAwakeAlways) {
        val previousKeepScreenOn = hostView.keepScreenOn
        if (playerPreferences.keepAwakeAlways) {
            hostView.keepScreenOn = true
        }
        onDispose {
            hostView.keepScreenOn = previousKeepScreenOn
        }
    }

    // Trigger multi-provider Intro / Outro / Recap / Credits / Preview lookup once duration is known
    LaunchedEffect(
        mediaPresentationState.currentUri,
        metadataState.title,
        mediaPresentationState.duration,
        playerPreferences.enableIntroSkip,
        playerPreferences.introSkipProvider,
    ) {
        viewModel.loadSkipSegmentsForMedia(
            mediaUri = mediaPresentationState.currentUri?.toString(),
            mediaTitle = metadataState.title,
            fileName = mediaPresentationState.currentUri?.lastPathSegment,
            durationMs = mediaPresentationState.duration,
            enabled = playerPreferences.enableIntroSkip,
            providerId = playerPreferences.introSkipProvider,
        )
    }

    val handledAutoSkipKeys = remember(mediaPresentationState.currentUri) { mutableSetOf<String>() }
    val dismissedSkipKeys = remember(mediaPresentationState.currentUri) { mutableSetOf<String>() }
    var dismissedVersion by remember(mediaPresentationState.currentUri) { mutableStateOf(0) }

    val activeSkipSegment by remember(skipSegments, dismissedVersion) {
        derivedStateOf {
            val pos = mediaPresentationState.position
            skipSegments.firstOrNull { seg ->
                val endGate = (seg.endMs - 2_000L).coerceAtLeast(seg.startMs + 2_000L)
                pos in seg.startMs until endGate && seg.uniqueKey !in dismissedSkipKeys
            }
        }
    }

    LaunchedEffect(
        activeSkipSegment?.uniqueKey,
        playerPreferences.autoSkipIntro,
        playerPreferences.autoSkipOutro,
        playerPreferences.autoSkipRecap,
    ) {
        val seg = activeSkipSegment ?: return@LaunchedEffect
        val shouldAutoSkip = when (seg.type) {
            dev.roxy.kryptonplayer.core.model.SkipSegmentType.INTRO -> playerPreferences.autoSkipIntro
            dev.roxy.kryptonplayer.core.model.SkipSegmentType.OUTRO,
            dev.roxy.kryptonplayer.core.model.SkipSegmentType.CREDITS -> playerPreferences.autoSkipOutro
            dev.roxy.kryptonplayer.core.model.SkipSegmentType.RECAP -> playerPreferences.autoSkipRecap
            dev.roxy.kryptonplayer.core.model.SkipSegmentType.PREVIEW -> false
        }
        if (shouldAutoSkip && handledAutoSkipKeys.add(seg.uniqueKey)) {
            val dur = mediaPresentationState.duration
            val safeTarget = if (dur > 0L && seg.endMs >= dur - 1_500L) {
                (dur - 1_000L).coerceAtLeast(seg.startMs)
            } else {
                seg.endMs
            }
            dismissedSkipKeys.add(seg.uniqueKey)
            dismissedVersion++
            player.seekTo(safeTarget)
            Toast.makeText(context, "Skipped ${seg.type.displayName}", Toast.LENGTH_SHORT).show()
        }
    }

    LaunchedEffect(mediaPresentationState.currentUri, metadataState.title, metadataState.artist, playerPreferences.lyricsEnabled) {
        if (!playerPreferences.lyricsEnabled) return@LaunchedEffect
        val currentTitle = metadataState.title
        if (currentTitle.isNullOrBlank()) {
            if (mediaPresentationState.currentUri != null) {
                viewModel.resetLyricsStateOnly()
            }
            return@LaunchedEffect
        }
        viewModel.checkAndLoadLyrics(
            context = context,
            videoUri = mediaPresentationState.currentUri,
            mediaTitle = currentTitle,
            artist = metadataState.artist,
            mediaUri = mediaPresentationState.currentUri?.toString(),
            durationMs = mediaPresentationState.duration,
        )
    }
    LaunchedEffect(playerPreferences.lyricsSecondaryMode, playerPreferences.lyricsTranslationTargetLang) {
        viewModel.refreshLyricsSecondaryText()
    }
    // Push host state as soon as the WebSocket connects so rooms never stay stuck at pause.
    LaunchedEffect(player, uiState.isConnectedToWatchParty) {
        if (uiState.isConnectedToWatchParty) {
            val snap = player.state.value
            viewModel.onWatchPartyConnected(
                currentPositionMs = snap.currentPositionMs,
                isPlaying = snap.isPlaying,
                isLoading = snap.isLoading,
            )
            var wasBuffering = snap.isBuffering
            var wasLoading = snap.isLoading
            player.events.collect { event ->
                val currentSnap = player.state.value
                if (wasLoading && !currentSnap.isLoading) {
                    viewModel.onWatchPartyMediaReady(currentSnap.currentPositionMs, currentSnap.isPlaying)
                } else if (wasBuffering && !currentSnap.isBuffering) {
                    viewModel.requestWatchPartySync()
                }
                wasLoading = currentSnap.isLoading
                wasBuffering = currentSnap.isBuffering

                if (viewModel.isSyncGuardActive) return@collect
                val timeSinceRemote = System.currentTimeMillis() - viewModel.lastRemoteEventTime
                if (timeSinceRemote < 1200L) return@collect
                when (event) {
                    is PlaybackEvent.IsPlayingChanged -> {
                        if (event.isPlaying) {
                            viewModel.sendPlayToWatchParty(currentSnap.currentPositionMs)
                        } else if (!currentSnap.isBuffering && !currentSnap.isLoading) {
                            viewModel.sendPauseToWatchParty(currentSnap.currentPositionMs)
                        }
                    }
                    is PlaybackEvent.SeekCompleted -> {
                        if (event.userInitiated) {
                            viewModel.sendSeekToWatchParty(event.positionMs)
                        }
                    }
                    else -> Unit
                }
            }
        }
    }

    LaunchedEffect(player, uiState.isConnectedToWatchParty) {
        if (uiState.isConnectedToWatchParty) {
            while (true) {
                kotlinx.coroutines.delay(500L)
                val pos = player.state.value.currentPositionMs
                if (pos >= 0L) {
                    viewModel.updatePlayerPositionForSync(pos)
                }
            }
        }
    }

    // Handle incoming Watch Party commands without blocking the collector
    LaunchedEffect(player, uiState.isConnectedToWatchParty) {
        if (uiState.isConnectedToWatchParty) {
            var guardReleaseJob: kotlinx.coroutines.Job? = null
            viewModel.watchPartyCommands.collect { command ->
                viewModel.incrementSyncGuard()
                guardReleaseJob?.cancel()
                when (command) {
                    is WatchPartyPlayerCommand.SeekAndPlay -> {
                        if (command.positionMs > 0L || player.state.value.currentPositionMs > 500L) {
                            player.seekTo(command.positionMs, isUserSeek = false)
                        }
                        player.play()
                    }
                    is WatchPartyPlayerCommand.SeekAndPause -> {
                        player.pause()
                        if (kotlin.math.abs(player.state.value.currentPositionMs - command.positionMs) > 800L) {
                            player.seekTo(command.positionMs, isUserSeek = false)
                        }
                    }
                    is WatchPartyPlayerCommand.Seek -> {
                        player.seekTo(command.positionMs, isUserSeek = false)
                    }
                    is WatchPartyPlayerCommand.HardSync -> {
                        player.seekTo(command.positionMs, isUserSeek = false)
                    }
                    is WatchPartyPlayerCommand.AdjustSpeed -> {
                        if (player.state.value.playbackSpeed != command.speed) {
                            player.setPlaybackSpeed(command.speed)
                        }
                    }
                }
                guardReleaseJob = launch {
                    try {
                        kotlinx.coroutines.delay(850L)
                    } finally {
                        viewModel.decrementSyncGuard()
                    }
                }
            }
        }
    }

    // Periodic position reporter for drift correction (buffering-safe)
    LaunchedEffect(player, uiState.isConnectedToWatchParty) {
        if (uiState.isConnectedToWatchParty) {
            while (true) {
                kotlinx.coroutines.delay(1500L)
                val snap = player.state.value
                viewModel.reportLocalPosition(snap.currentPositionMs, snap.isPlaying, snap.isBuffering)
            }
        }
    }

    LaunchedEffect(pictureInPictureState.isInPictureInPictureMode) {
        if (pictureInPictureState.isInPictureInPictureMode) {
            controlsVisibilityState.hideControls()
            showLiveLyricsSheet = false
        }
    }


    LaunchedEffect(tapGestureState.isLongPressGestureInAction) {
        if (tapGestureState.isLongPressGestureInAction) {
            controlsVisibilityState.hideControls()
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_START) {
        if (playerPreferences.rememberPlayerBrightness) {
            brightnessState.setBrightness(playerPreferences.playerBrightness)
        }
        viewModel.onWatchPartyForegroundResume()
    }

    LaunchedEffect(brightnessState.currentBrightness) {
        if (playerPreferences.rememberPlayerBrightness) {
            viewModel.updatePlayerBrightness(brightnessState.currentBrightness)
        }
    }
    val currentMediaUriStr = mediaPresentationState.currentUri?.toString()
        ?: player.state.value.currentItem?.uri?.toString()
        ?: player.state.value.currentItem?.mediaId
        ?: (context as? android.app.Activity)?.intent?.data?.toString()
        ?: ""
    val isTelegramMedia = currentMediaUriStr.startsWith("tdlib://") ||
                          currentMediaUriStr.contains("/api/stream/") ||
                          currentMediaUriStr.contains("arch-core") ||
                          currentMediaUriStr.contains("arch-stream") ||
                          currentMediaUriStr.contains("workers.dev") ||
                          (context as? android.app.Activity)?.intent?.getBooleanExtra("is_telegram_cloud", false) == true

    val likedKeys by viewModel.likedKeys.collectAsStateWithLifecycle()
    // Optimistic local toggle so the heart immediately stays red/unliked
    var localLikeOverride by remember { mutableStateOf<Boolean?>(null) }
    // Reset the local override whenever the backing StateFlow catches up
    val repoLiked by remember {
        derivedStateOf { viewModel.isMediaLiked(currentMediaUriStr, metadataState.title) }
    }
    LaunchedEffect(repoLiked) { localLikeOverride = null }
    val isCurrentMediaLiked = localLikeOverride ?: repoLiked

    var overlayView by remember { mutableStateOf<OverlayView?>(null) }
    val subtitleAnimConfig by viewModel.activeSubtitleAnimConfig.collectAsStateWithLifecycle()
    val subtitleOptionsState = dev.roxy.kryptonplayer.feature.player.state.rememberSubtitleOptionsState(
        player = player,
        onEvent = viewModel::onSubtitleOptionEvent,
    )

    CompositionLocalProvider(LocalControlsVisibilityState provides controlsVisibilityState) {
        Box {
            Box(
                modifier = modifier
                    .fillMaxSize(),
            ) {
                PlayerContentFrame(
                    player = player,
                    playerPreferences = playerPreferences,
                    pictureInPictureState = pictureInPictureState,
                    controlsVisibilityState = controlsVisibilityState,
                    tapGestureState = tapGestureState,
                    seekGestureState = seekGestureState,
                    videoZoomAndContentScaleState = videoZoomAndContentScaleState,
                    volumeAndBrightnessGestureState = volumeAndBrightnessGestureState,
                    subtitleOptionsState = subtitleOptionsState,
                    subtitleAnimConfig = subtitleAnimConfig,
                    inlineLyrics = activeInlineLyrics,
                )

                AnimatedVisibility(
                    visible = controlsVisibilityState.controlsVisible && !controlsVisibilityState.controlsLocked,
                    enter = fadeIn(),
                    exit = fadeOut(),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.3f)),
                    )
                }

                // In-video Buffering & Initial Loading overlay
                val isInitialLoading = (mediaPresentationState.isLoading || mediaPresentationState.isIdle) &&
                    mediaPresentationState.position == 0L &&
                    !mediaPresentationState.isPlaying

                if (isInitialLoading) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.radialGradient(
                                    colors = listOf(
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.15f),
                                        Color.Black
                                    ),
                                    radius = 2200f
                                )
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(
                            color = MaterialTheme.colorScheme.primary,
                            strokeWidth = 4.dp,
                            modifier = Modifier.size(56.dp)
                        )
                    }
                } else if (mediaPresentationState.isBuffering) {
                    // Separate Buffering overlay if video stalls during playback (matching Nosved Player 1:1)
                    CircularProgressIndicator(
                        color = MaterialTheme.colorScheme.primary,
                        strokeWidth = 4.dp,
                        modifier = Modifier
                            .size(56.dp)
                            .align(Alignment.Center)
                    )
                }

                AnimatedVisibility(
                    modifier = Modifier
                        .safeDrawingPadding()
                        .padding(top = 14.dp)
                        .align(Alignment.TopCenter),
                    visible = tapGestureState.isLongPressGestureInAction,
                    enter = fadeIn(tween(120)) + scaleIn(initialScale = 0.88f, animationSpec = tween(150, easing = FastOutSlowInEasing)),
                    exit = fadeOut(tween(100)) + scaleOut(targetScale = 0.90f, animationSpec = tween(120)),
                ) {
                    SpeedSliderHUD(
                        playbackSpeed = tapGestureState.currentDynamicSpeed,
                    )
                }

                val watchPartyBannerText = when {
                    uiState.watchPartyRoomId.isNullOrBlank() || controlsVisibilityState.controlsLocked -> null
                    !uiState.isConnectedToWatchParty -> "Connecting to Watch Party…"
                    uiState.watchPartyWaitingForHost -> "Waiting for host to start…"
                    else -> null
                }
                if (watchPartyBannerText != null) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = Color(0xD90E1015),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .safeDrawingPadding()
                            .padding(top = 66.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            CircularProgressIndicator(
                                color = if (uiState.isConnectedToWatchParty) Color(0xFF00E676) else Color(0xFFFFC107),
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(13.dp),
                            )
                            Text(
                                text = watchPartyBannerText,
                                color = Color.White,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }

                // Horizontal Swipe Seek Indicator (TopCenter with 50dp padding matching Nosved Player 1:1)
                AnimatedVisibility(
                    visible = seekGestureState.isSeeking && seekGestureState.seekAmount != null,
                    enter = fadeIn(animationSpec = tween(120)) + slideInVertically(
                        initialOffsetY = { -it / 3 },
                        animationSpec = tween(180, easing = androidx.compose.animation.core.FastOutSlowInEasing),
                    ),
                    exit = fadeOut(animationSpec = tween(120)) + slideOutVertically(
                        targetOffsetY = { -it / 3 },
                        animationSpec = tween(150),
                    ),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 50.dp),
                ) {
                    val currentPos = mediaPresentationState.position.coerceAtLeast(0L)
                    val totalDur = mediaPresentationState.duration.coerceAtLeast(0L)
                    val deltaSec = ((seekGestureState.seekAmount ?: 0L) / 1000).toInt()
                    SeekIndicatorOverlay(
                        currentSeekPos = currentPos,
                        duration = totalDur,
                        seekDeltaSeconds = deltaSec,
                    )
                }

                if (controlsVisibilityState.controlsVisible && controlsVisibilityState.controlsLocked) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .safeDrawingPadding()
                            .padding(horizontal = 16.dp, vertical = 20.dp),
                    ) {
                        PlayerButton(
                            containerColor = Color.Black.copy(0.5f),
                            onClick = { controlsVisibilityState.unlockControls() }
                        ) {
                            Icon(
                                painter = painterResource(coreUiR.drawable.ic_lock),
                                contentDescription = stringResource(coreUiR.string.controls_unlock),
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                } else {
                    PlayerControlsView(
                        topView = {
                            AnimatedVisibility(
                                visible = controlsVisibilityState.controlsVisible,
                                enter = fadeIn(),
                                exit = fadeOut(),
                            ) {
                                val displayTitle = metadataState.title
                                    ?.takeIf {
                                        it.isNotBlank() &&
                                            !it.startsWith("tdlib://", ignoreCase = true) &&
                                            !it.equals("stream", ignoreCase = true)
                                    }
                                    ?: uiState.watchPartyVideoName?.takeIf { it.isNotBlank() }
                                    ?: metadataState.title.orEmpty()
                                ControlsTopView(
                                    title = displayTitle,
                                    onAudioClick = {
                                        controlsVisibilityState.hideControls()
                                        overlayView = OverlayView.AUDIO_SELECTOR
                                    },
                                    onSubtitleClick = {
                                        controlsVisibilityState.hideControls()
                                        overlayView = OverlayView.SUBTITLE_SELECTOR
                                    },
                                    onBackClick = onBackClick,
                                    onMoreOptionsClick = {
                                        controlsVisibilityState.hideControls()
                                        overlayView = OverlayView.QUICK_TOOLS
                                    },
                                    decoderText = "HW",
                                    onDecoderClick = {
                                        Toast.makeText(context, "Hardware Decoder (HW)", Toast.LENGTH_SHORT).show()
                                    },
                                    watchPartyRoomId = uiState.watchPartyRoomId,
                                    watchPartyConnected = uiState.isConnectedToWatchParty,
                                    watchPartyMemberCount = uiState.watchPartyMemberCount,
                                    watchPartyUnreadCount = unreadChatCount,
                                    onWatchPartyChatClick = {
                                        controlsVisibilityState.hideControls()
                                        showChatPanel = !showChatPanel
                                    },
                                    onWatchPartyInfoClick = {
                                        showWatchPartyInfoDialog = true
                                    },
                                    hasLyrics = hasLyrics,
                                    lyricsEnabled = playerPreferences.lyricsEnabled,
                                    onLyricsClick = {
                                        showLiveLyricsSheet = !showLiveLyricsSheet
                                    },
                                    showLikeButton = isTelegramMedia,
                                    isLiked = isCurrentMediaLiked,
                                    onToggleLike = {
                                        localLikeOverride = !isCurrentMediaLiked
                                        val key = currentMediaUriStr.ifEmpty { metadataState.title ?: "Playing Video" }
                                        viewModel.toggleLikeMedia(metadataState.title ?: "Playing Video", key)
                                    },
                                    showBatteryClockOverlay = playerPreferences.showBatteryClockOverlay,
                                )

                            }
                        },
                        middleView = {
                            when {
                                videoZoomAndContentScaleState.isZooming -> InfoView(info = "${(videoZoomAndContentScaleState.zoom * 100).toInt()}%")
                                videoZoomAndContentScaleState.showContentScaleIndicator -> InfoView(info = stringResource(videoZoomAndContentScaleState.videoContentScale.nameRes()))
                                controlsVisibilityState.controlsVisible -> {
                                    val bufferHud by remember(player) {
                                        player.state
                                            .map { Triple(it.isBuffering, it.cacheSpeedBytesPerSec, it.cacheDurationSeconds) }
                                            .distinctUntilChanged()
                                    }.collectAsStateWithLifecycle(
                                        initialValue = Triple(
                                            player.state.value.isBuffering,
                                            player.state.value.cacheSpeedBytesPerSec,
                                            player.state.value.cacheDurationSeconds,
                                        ),
                                    )
                                    ControlsMiddleView(
                                        player = player,
                                        seekDurationSeconds = playerPreferences.seekIncrement,
                                        showBufferSpeed = playerPreferences.showBufferSpeed,
                                        showSeekButtons = playerPreferences.showSeekButtons,
                                        showNextPrevButtons = playerPreferences.showNextPrevButtons,
                                        isBuffering = bufferHud.first,
                                        cacheSpeedBytesPerSec = bufferHud.second,
                                        cacheDurationSeconds = bufferHud.third,
                                    )
                                }
                                playerPreferences.showBufferSpeed -> {
                                    val bufferHud by remember(player) {
                                        player.state
                                            .map { Triple(it.isBuffering, it.cacheSpeedBytesPerSec, it.cacheDurationSeconds) }
                                            .distinctUntilChanged()
                                    }.collectAsStateWithLifecycle(
                                        initialValue = Triple(
                                            player.state.value.isBuffering,
                                            player.state.value.cacheSpeedBytesPerSec,
                                            player.state.value.cacheDurationSeconds,
                                        ),
                                    )
                                    if (bufferHud.first) {
                                        BufferSpeedPill(
                                            isBuffering = true,
                                            cacheSpeedBytesPerSec = bufferHud.second,
                                            cacheDurationSeconds = bufferHud.third,
                                            modifier = Modifier.offset(y = (-52).dp),
                                        )
                                    }
                                }
                                else -> Unit
                            }
                        },
                        bottomView = {
                            AnimatedVisibility(
                                visible = controlsVisibilityState.controlsVisible && !controlsVisibilityState.controlsLocked,
                                enter = fadeIn(),
                                exit = fadeOut(),
                            ) {
                                ControlsBottomView(
                                    player = player,
                                    mediaPresentationState = mediaPresentationState,
                                    controlsAlignment = when (playerPreferences.controlButtonsPosition) {
                                        ControlButtonsPosition.LEFT -> Alignment.Start
                                        ControlButtonsPosition.RIGHT -> Alignment.End
                                    },
                                    videoContentScale = videoZoomAndContentScaleState.videoContentScale,
                                    isPipSupported = pictureInPictureState.isPipSupported,
                                    onSeek = { pos ->
                                        controlsVisibilityState.updateSeekbarInteracting(true)
                                        seekGestureState.onSeek(pos)
                                    },
                                    onSeekEnd = {
                                        seekGestureState.onSeekEnd()
                                        controlsVisibilityState.updateSeekbarInteracting(false)
                                    },
                                    onSeekbarInteractionChanged = controlsVisibilityState::updateSeekbarInteracting,
                                    onRotateClick = rotationState::rotate,
                                    onPlayInBackgroundClick = onPlayInBackgroundClick,
                                    onPlaylistClick = {
                                        controlsVisibilityState.hideControls()
                                        overlayView = OverlayView.PLAYLIST
                                    },
                                    showLikeButton = isTelegramMedia,
                                    isLiked = isCurrentMediaLiked,
                                    onToggleLike = {
                                        localLikeOverride = !isCurrentMediaLiked
                                        val key = currentMediaUriStr.ifEmpty { metadataState.title ?: "Playing Video" }
                                        viewModel.toggleLikeMedia(metadataState.title ?: "Playing Video", key)
                                    },
                                    onUsbCastClick = {
                                        showUsbCastSheet = true
                                    },
                                    onLockControlsClick = {

                                        controlsVisibilityState.showControls()
                                        controlsVisibilityState.lockControls()
                                    },
                                    onVideoContentScaleClick = {
                                        controlsVisibilityState.showControls()
                                        videoZoomAndContentScaleState.switchToNextVideoContentScale()
                                    },
                                    onVideoContentScaleLongClick = {
                                        controlsVisibilityState.hideControls()
                                        overlayView = OverlayView.VIDEO_CONTENT_SCALE
                                    },
                                    onPictureInPictureClick = {
                                        if (!pictureInPictureState.hasPipPermission()) {
                                            Toast.makeText(context, coreUiR.string.enable_pip_from_settings, Toast.LENGTH_SHORT).show()
                                            pictureInPictureState.openPictureInPictureSettings()
                                        } else {
                                            pictureInPictureState.enterPictureInPictureMode()
                                        }
                                    },
                                    sliderStyle = appPreferences.playerSliderStyle,
                                    showThumbnails = playerPreferences.showSeekbarThumbnails,
                                    thumbnailState = seekbarThumbnailState,
                                    audioOutputDevice = audioOutputState.currentDevice,
                                    onAudioOutputClick = {
                                        showAudioOutputSheet = true
                                    },
                                    skipSegments = skipSegments,
                                    showRemainingTime = playerPreferences.showRemainingTime,
                                    onToggleRemainingTime = { next ->
                                        viewModel.updatePlayerPreferences { it.copy(showRemainingTime = next) }
                                    },
                                )
                            }
                        },
                    )
                }

                DoubleTapIndicator(tapGestureState = tapGestureState)

                // Floating One-Tap Skip Pill (clean monochrome black/white pill — no pink or provider clutter)
                val skipBottomPadding = if (controlsVisibilityState.controlsVisible && !controlsVisibilityState.controlsLocked) 144.dp else 30.dp
                AnimatedVisibility(
                    visible = playerPreferences.enableIntroSkip && activeSkipSegment != null && !controlsVisibilityState.controlsLocked,
                    enter = fadeIn(tween(180)) + slideInHorizontally(initialOffsetX = { it / 3 }, animationSpec = tween(220, easing = FastOutSlowInEasing)),
                    exit = fadeOut(tween(160)) + slideOutHorizontally(targetOffsetX = { it / 3 }, animationSpec = tween(180)),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .safeDrawingPadding()
                        .padding(end = 18.dp, bottom = skipBottomPadding),
                ) {
                    val seg = activeSkipSegment
                    if (seg != null) {
                        val remainingSec = ((seg.endMs - mediaPresentationState.position).coerceAtLeast(0L) / 1000L)
                        Surface(
                            onClick = {
                                val dur = mediaPresentationState.duration
                                val safeTarget = if (dur > 0L && seg.endMs >= dur - 1_500L) {
                                    (dur - 1_000L).coerceAtLeast(seg.startMs)
                                } else {
                                    seg.endMs
                                }
                                handledAutoSkipKeys.add(seg.uniqueKey)
                                dismissedSkipKeys.add(seg.uniqueKey)
                                dismissedVersion++
                                player.seekTo(safeTarget)
                            },
                            shape = RoundedCornerShape(10.dp),
                            color = Color(0xEC0D0D10),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.28f)),
                            shadowElevation = 6.dp,
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 13.dp, end = 6.dp, top = 7.dp, bottom = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(7.dp),
                            ) {
                                Text(
                                    text = seg.type.buttonLabel,
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                if (remainingSec > 0L) {
                                    Text(
                                        text = "${remainingSec}s",
                                        color = Color.White.copy(alpha = 0.55f),
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Rounded.SkipNext,
                                    contentDescription = seg.type.buttonLabel,
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp),
                                )
                                IconButton(
                                    onClick = {
                                        dismissedSkipKeys.add(seg.uniqueKey)
                                        dismissedVersion++
                                    },
                                    modifier = Modifier.size(24.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Dismiss skip prompt",
                                        tint = Color.White.copy(alpha = 0.55f),
                                        modifier = Modifier.size(14.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                val systemBarsPadding = WindowInsets.systemBars.asPaddingValues()
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .displayCutoutPadding()
                        .padding(systemBarsPadding.copy(top = 0.dp, bottom = 0.dp))
                        .padding(24.dp),
                ) {
                    AnimatedVisibility(
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .padding(start = 12.dp),
                        visible = volumeAndBrightnessGestureState.activeGesture == VerticalGesture.BRIGHTNESS,
                        enter = fadeIn(tween(durationMillis = 250, easing = LinearOutSlowInEasing)) +
                            slideInHorizontally(tween(durationMillis = 250, easing = LinearOutSlowInEasing), initialOffsetX = { -it }),
                        exit = fadeOut(tween(durationMillis = 300, easing = FastOutSlowInEasing)) +
                            slideOutHorizontally(tween(durationMillis = 300, easing = FastOutSlowInEasing), targetOffsetX = { -it }),
                    ) {
                        VerticalProgressView(
                            value = volumeAndBrightnessGestureState.displayBrightnessPercentage,
                            isVolume = false,
                        )
                    }

                    AnimatedVisibility(
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .padding(end = 12.dp),
                        visible = volumeAndBrightnessGestureState.activeGesture == VerticalGesture.VOLUME,
                        enter = fadeIn(tween(durationMillis = 250, easing = LinearOutSlowInEasing)) +
                            slideInHorizontally(tween(durationMillis = 250, easing = LinearOutSlowInEasing), initialOffsetX = { it }),
                        exit = fadeOut(tween(durationMillis = 300, easing = FastOutSlowInEasing)) +
                            slideOutHorizontally(tween(durationMillis = 300, easing = FastOutSlowInEasing), targetOffsetX = { it }),
                    ) {
                        VerticalProgressView(
                            value = volumeAndBrightnessGestureState.displayVolumePercentage,
                            maxValue = volumeState.maxVolumePercentage,
                            isVolume = true,
                        )
                    }
                }
            }

            OverlayShowView(
                player = player,
                overlayView = overlayView,
                videoContentScale = videoZoomAndContentScaleState.videoContentScale,
                playerPreferences = playerPreferences,
                appPreferences = appPreferences,
                onUpdatePlayerPreferences = { viewModel.updatePlayerPreferences(it) },
                onUpdateApplicationPreferences = { viewModel.updateApplicationPreferences(it) },
                qualityUrls = uiState.qualityUrls,
                currentQualityUrl = mediaPresentationState.currentUri?.toString() ?: "",
                onDismiss = { overlayView = null },
                onSelectSubtitleClick = onSelectSubtitleClick,
                onDownloadOnlineSubtitleClick = { showOnlineSubtitlesSheet = true },
                onSubtitleOptionEvent = viewModel::onSubtitleOptionEvent,
                onVideoContentScaleChanged = { videoZoomAndContentScaleState.onVideoContentScaleChanged(it) },
                onLockControlsClick = {
                    controlsVisibilityState.lockControls()
                },
                onQualitySelected = { url ->
                    val snap = player.state.value
                    val position = snap.currentPositionMs
                    val isPlaying = snap.isPlaying
                    val currentItem = snap.currentItem
                    val updatedItem = dev.roxy.kryptonplayer.core.common.playback.PlaybackMediaItem(
                        mediaId = url,
                        uri = android.net.Uri.parse(url),
                        title = currentItem?.title ?: metadataState.title ?: "",
                        artist = currentItem?.artist,
                        artworkUri = currentItem?.artworkUri,
                    )
                    player.setPlaylist(
                        items = listOf(updatedItem),
                        startIndex = 0,
                        startPositionMs = position,
                        playWhenReady = isPlaying,
                    )
                },
                onRingtoneMakerClick = { showRingtoneMakerSheet = true },
                onClipMakerClick = { showClipMakerSheet = true },
                onLyricsClick = { showLiveLyricsSheet = true },
                onBookmarkClick = { showBookmarkSheet = true },
                onXRayClick = { showXRaySheet = true },
                onSoundtrackClick = { showSoundtrackSheet = true },
                onPlaybackSpeedClick = {
                    overlayView = OverlayView.PLAYBACK_SPEED
                },
                onPlaylistClick = {
                    overlayView = OverlayView.PLAYLIST
                },
                isProHudVisible = showProHud,
                onProHudToggle = { showProHud = !showProHud },
                onUsbCastClick = { showUsbCastSheet = true },
                onQualityClick = if (uiState.qualityUrls.size > 1) {
                    { overlayView = OverlayView.VIDEO_QUALITY }
                } else null
            )

            if (showOnlineSubtitlesSheet) {
                val currentTitle = metadataState.title?.takeIf { it.isNotBlank() }
                    ?: player.state.value.currentItem?.title?.takeIf { it.isNotBlank() }
                    ?: "Movie"
                dev.roxy.kryptonplayer.feature.player.ui.OnlineSubtitleBottomSheet(
                    viewModel = viewModel,
                    initialTitle = currentTitle,
                    onSubtitleSelected = { file ->
                        onOnlineSubtitleSelected(file)
                    },
                    onDismiss = { showOnlineSubtitlesSheet = false }
                )
            }

            if (showUsbCastSheet) {
                val currentTitle = metadataState.title?.takeIf { it.isNotBlank() }
                    ?: player.state.value.currentItem?.title?.takeIf { it.isNotBlank() }
                    ?: "Krypton Player Video"
                dev.roxy.kryptonplayer.feature.player.ui.UsbCastBottomSheet(
                    viewModel = viewModel,
                    player = player,
                    videoTitle = currentTitle,
                    onDismiss = { showUsbCastSheet = false }
                )
            }

            if (showAudioOutputSheet) {
                AudioOutputBottomSheet(
                    audioOutputState = audioOutputState,
                    onDismiss = { showAudioOutputSheet = false }
                )
            }

            if (showBookmarkSheet) {
                val currentMediaUri = mediaPresentationState.currentUri?.toString()?.takeIf { it.isNotBlank() }
                    ?: player.state.value.currentItem?.mediaId?.takeIf { it.isNotBlank() }
                    ?: metadataState.title?.takeIf { it.isNotBlank() }
                    ?: "current_media"
                dev.roxy.kryptonplayer.feature.player.ui.BookmarkBottomSheet(
                    viewModel = viewModel,
                    player = player,
                    mediaUri = currentMediaUri,
                    onSeekTo = { player.seekTo(it) },
                    onDismiss = { showBookmarkSheet = false }
                )
            }

            if (showXRaySheet) {
                val currentTitle = metadataState.title?.takeIf { it.isNotBlank() }
                    ?: player.state.value.currentItem?.title?.takeIf { it.isNotBlank() }
                    ?: "Movie"
                dev.roxy.kryptonplayer.feature.player.ui.xray.XRayCastBottomSheet(
                    player = player,
                    viewModel = viewModel,
                    videoTitle = currentTitle,
                    onDismiss = { showXRaySheet = false }
                )
            }

            if (showRingtoneMakerSheet) {
        val uri = mediaPresentationState.currentUri
        if (uri != null) {
            RingtoneMakerBottomSheet(
                sourceUri = uri,
                currentPositionMs = mediaPresentationState.position,
                durationMs = mediaPresentationState.duration,
                mediaTitle = metadataState.title ?: "Ringtone",
                onDismiss = { showRingtoneMakerSheet = false }
            )
        }
    }

    if (showClipMakerSheet) {
        val uri = mediaPresentationState.currentUri
        if (uri != null) {
            VideoClipMakerBottomSheet(
                sourceUri = uri,
                currentPositionMs = mediaPresentationState.position,
                durationMs = mediaPresentationState.duration,
                onDismiss = { showClipMakerSheet = false }
            )
        }
    }

    AnimatedVisibility(
        visible = showLiveLyricsSheet && !pictureInPictureState.isInPictureInPictureMode,
        enter = fadeIn(tween(180)) + slideInVertically(
            initialOffsetY = { -it / 6 },
            animationSpec = androidx.compose.animation.core.spring(dampingRatio = 0.86f, stiffness = 360f),
        ),
        exit = fadeOut(tween(140)) + slideOutVertically(
            targetOffsetY = { -it / 6 },
            animationSpec = androidx.compose.animation.core.spring(dampingRatio = 0.90f, stiffness = 460f),
        ),
    ) {
        LyricsTogglePopover(
            viewModel = viewModel,
            preferences = playerPreferences,
            videoTitle = metadataState.title,
            artist = metadataState.artist,
            onSearch = { q ->
                viewModel.updatePlayerPreferences { it.copy(lyricsEnabled = true) }
                viewModel.searchLyricsManually(q)
            },
            onRefresh = {
                viewModel.updatePlayerPreferences { it.copy(lyricsEnabled = true) }
                viewModel.clearLyricsCache()
                val title = metadataState.title.orEmpty()
                if (title.isNotBlank()) {
                    viewModel.checkAndLoadLyrics(
                        context = context,
                        videoUri = mediaPresentationState.currentUri,
                        mediaTitle = title,
                        artist = metadataState.artist,
                        mediaUri = mediaPresentationState.currentUri?.toString(),
                        durationMs = mediaPresentationState.duration,
                        forceRefresh = true,
                    )
                }
            },
            onDismiss = { showLiveLyricsSheet = false },
        )
    }

    if (showSoundtrackSheet) {
                val currentTitle = metadataState.title?.takeIf { it.isNotBlank() }
                    ?: player.state.value.currentItem?.title?.takeIf { it.isNotBlank() }
                    ?: "Movie"
                dev.roxy.kryptonplayer.feature.player.ui.soundtrack.SoundtrackFinderBottomSheet(
                    viewModel = viewModel,
                    videoTitle = currentTitle,
                    videoUri = mediaPresentationState.currentUri,
                    currentPositionMs = mediaPresentationState.position,
                    onDismiss = { showSoundtrackSheet = false }
                )
            }

            if (showProHud) {
                dev.roxy.kryptonplayer.feature.player.ui.hud.ProMediaHudOverlay(
                    player = player,
                    onClose = { showProHud = false },
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(top = 70.dp, start = 16.dp)
                )
            }
            
            AnimatedVisibility(
                visible = showChatPanel && !uiState.watchPartyRoomId.isNullOrBlank(),
                enter = slideInHorizontally(
                    initialOffsetX = { it },
                    animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
                ) + fadeIn(tween(180)),
                exit = slideOutHorizontally(
                    targetOffsetX = { it },
                    animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
                ) + fadeOut(tween(150)),
                modifier = Modifier.align(Alignment.CenterEnd),
            ) {
                WatchPartyChatOverlay(
                    messages = uiState.watchPartyMessages,
                    roomId = uiState.watchPartyRoomId.orEmpty(),
                    memberCount = uiState.watchPartyMemberCount,
                    isConnected = uiState.isConnectedToWatchParty,
                    onSendMessage = { viewModel.sendChatMessage(it) },
                    onClose = { showChatPanel = false },
                )
            }

            if (showWatchPartyInfoDialog && uiState.watchPartyRoomId != null) {
                val roomId = uiState.watchPartyRoomId!!
                val inviteLink = dev.roxy.kryptonplayer.core.data.network.NetworkConfig.syncJoinUrl(roomId)
                val qrMembers = remember(uiState.watchPartyMembers, uiState.watchPartyHostUsername) {
                    uiState.watchPartyMembers.map { member ->
                        dev.roxy.kryptonplayer.core.ui.components.WatchPartyQrMember(
                            username = member.username,
                            isHost = member.username == uiState.watchPartyHostUsername,
                        )
                    }
                }

                dev.roxy.kryptonplayer.core.ui.components.AnimatedWatchPartyQrDialog(
                    roomId = roomId,
                    inviteLink = inviteLink,
                    title = uiState.watchPartyVideoName?.takeIf { it.isNotBlank() }
                        ?: metadataState.title?.takeIf {
                            it.isNotBlank() &&
                                !it.startsWith("tdlib://", ignoreCase = true) &&
                                !it.equals("stream", ignoreCase = true)
                        }
                        ?: "Watch Party Info",
                    members = qrMembers,
                    onDismiss = { showWatchPartyInfoDialog = false },
                )
            }

            if (uiState.isJoiningFromDeepLink) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.8f))
                        .clickable(enabled = false) {},
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        LoadingIndicator(
                            modifier = Modifier.size(56.dp),
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Joining Watch Party...",
                            color = Color.White,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }


    errorState.error?.let { error ->
        dev.roxy.kryptonplayer.feature.player.ui.PlayerErrorDiagnosticsDialog(
            error = error,
            player = player,
            onDismiss = { errorState.dismiss() },
            onBackClick = {
                errorState.dismiss()
                onBackClick()
            }
        )
    }

    BackHandler {
        if (showWatchPartyInfoDialog) {
            showWatchPartyInfoDialog = false
        } else if (showLiveLyricsSheet) {
            showLiveLyricsSheet = false
        } else if (showChatPanel) {
            showChatPanel = false
        } else if (overlayView != null) {
            overlayView = null
        } else {
            onBackClick()
        }
    }
}

private val ChatSenderColors = listOf(
    Color(0xFF4FC3F7),
    Color(0xFFFFB74D),
    Color(0xFFBA68C8),
    Color(0xFF81C784),
    Color(0xFFFF8A80),
    Color(0xFFFFD54F),
    Color(0xFF4DD0E1),
    Color(0xFFF06292),
)

private val QuickChatEmojis = TelegramAnimatedEmojis.quickChatReactions

private fun colorForSender(senderUserId: Int, senderName: String): Color {
    val seed = if (senderUserId != 0) senderUserId else senderName.hashCode()
    val index = ((seed % ChatSenderColors.size) + ChatSenderColors.size) % ChatSenderColors.size
    return ChatSenderColors[index]
}

private fun isEmojiOnlyMessage(raw: String): Boolean {
    val trimmed = raw.trim()
    if (trimmed.isEmpty() || trimmed.length > 10) return false
    return trimmed.none { it.isLetterOrDigit() || it in ".,!?;:'\"()[]{}-_+=/\\@#\$%^&*~`<>" }
}

@Composable
fun WatchPartyChatOverlay(
    messages: List<WatchPartyMessage>,
    roomId: String = "",
    memberCount: Int = 0,
    isConnected: Boolean = true,
    onSendMessage: (String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    var text by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    val sendCurrent: () -> Unit = {
        val cleaned = text.replace("\r", " ").replace("\n", " ").trim().take(240)
        if (cleaned.isNotEmpty() && isConnected) {
            onSendMessage(cleaned)
            text = ""
        }
    }

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.size - 1)
        }
    }

    Column(
        modifier = modifier
            .fillMaxHeight()
            .widthIn(min = 288.dp, max = 352.dp)
            .fillMaxWidth(0.86f)
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xF2111318),
                        Color(0xF00B0C10),
                    ),
                ),
            )
            .border(
                width = 0.75.dp,
                color = Color.White.copy(alpha = 0.12f),
            )
            .clickable(enabled = false) {}
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Watch Party Chat",
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(if (isConnected) Color(0xFF00E676) else Color(0xFFFFC107)),
                    )
                    Text(
                        text = buildString {
                            if (isConnected) {
                                append("$memberCount online")
                            } else {
                                append("Reconnecting…")
                            }
                            if (roomId.isNotBlank()) {
                                append(" · $roomId")
                            }
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.65f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            IconButton(
                onClick = onClose,
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.08f)),
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Close chat",
                    tint = Color.White,
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        HorizontalDivider(color = Color.White.copy(alpha = 0.09f), thickness = 0.6.dp)

        // Messages List
        if (messages.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "No messages yet.\nSay hi to start chatting.",
                    color = Color.White.copy(alpha = 0.45f),
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center,
                )
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                itemsIndexed(
                    items = messages,
                    key = { index, msg -> if (msg.id != 0L) msg.id else index.toLong() * -1L - 1L },
                ) { index, msg ->
                    val prev = messages.getOrNull(index - 1)
                    val next = messages.getOrNull(index + 1)

                    if (msg.isSystem) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = msg.message,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                                color = Color.White.copy(alpha = 0.62f),
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(Color.White.copy(alpha = 0.08f))
                                    .padding(horizontal = 10.dp, vertical = 3.dp),
                            )
                        }
                    } else {
                        val sameAsPrev = prev != null &&
                            !prev.isSystem &&
                            prev.isFromMe == msg.isFromMe &&
                            (if (msg.senderUserId != 0 && prev.senderUserId != 0) prev.senderUserId == msg.senderUserId else prev.sender == msg.sender)
                        val sameAsNext = next != null &&
                            !next.isSystem &&
                            next.isFromMe == msg.isFromMe &&
                            (if (msg.senderUserId != 0 && next.senderUserId != 0) next.senderUserId == msg.senderUserId else next.sender == msg.sender)

                        val topGap = if (sameAsPrev) 1.dp else 7.dp
                        val animatedEmojiRes = TelegramAnimatedEmojis.resolveRawRes(msg.message)
                        val emojiOnly = animatedEmojiRes != null || isEmojiOnlyMessage(msg.message)
                        val senderColor = colorForSender(msg.senderUserId, msg.sender)

                        val bubbleShape = if (msg.isFromMe) {
                            RoundedCornerShape(
                                topStart = 16.dp,
                                topEnd = if (sameAsPrev) 6.dp else 16.dp,
                                bottomStart = 16.dp,
                                bottomEnd = if (sameAsNext) 6.dp else 4.dp,
                            )
                        } else {
                            RoundedCornerShape(
                                topStart = if (sameAsPrev) 6.dp else 16.dp,
                                topEnd = 16.dp,
                                bottomStart = if (sameAsNext) 6.dp else 4.dp,
                                bottomEnd = 16.dp,
                            )
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = topGap),
                            horizontalArrangement = if (msg.isFromMe) Arrangement.End else Arrangement.Start,
                            verticalAlignment = Alignment.Bottom,
                        ) {
                            if (!msg.isFromMe) {
                                if (!sameAsNext) {
                                    Box(
                                        modifier = Modifier
                                            .padding(end = 6.dp)
                                            .size(26.dp)
                                            .clip(CircleShape)
                                            .background(senderColor.copy(alpha = 0.22f))
                                            .border(0.75.dp, senderColor.copy(alpha = 0.55f), CircleShape),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = msg.sender.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?",
                                            color = senderColor,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                } else {
                                    Spacer(modifier = Modifier.width(32.dp))
                                }
                            }

                            Column(
                                modifier = Modifier
                                    .widthIn(max = 248.dp)
                                    .clip(bubbleShape)
                                    .background(
                                        when {
                                            emojiOnly -> Color.Transparent
                                            msg.isFromMe -> Color(0xFF1F473A)
                                            else -> Color(0xFF1B1E26)
                                        },
                                    )
                                    .then(
                                        if (!emojiOnly && !msg.isFromMe) {
                                            Modifier.border(0.6.dp, Color.White.copy(alpha = 0.08f), bubbleShape)
                                        } else {
                                            Modifier
                                        },
                                    )
                                    .padding(
                                        horizontal = if (emojiOnly) 4.dp else 11.dp,
                                        vertical = if (emojiOnly) 2.dp else 7.dp,
                                    ),
                                horizontalAlignment = if (msg.isFromMe && emojiOnly) Alignment.End else Alignment.Start,
                            ) {
                                if (!msg.isFromMe && !sameAsPrev) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                        modifier = Modifier.padding(bottom = 2.dp),
                                    ) {
                                        Text(
                                            text = msg.sender.ifBlank { "Guest" },
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                            ),
                                            color = senderColor,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (msg.isHost) {
                                            Text(
                                                text = "HOST",
                                                color = Color(0xFF0B0C10),
                                                fontSize = 8.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                lineHeight = 9.sp,
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(4.dp))
                                                    .background(Color(0xFFFFD166))
                                                    .padding(horizontal = 4.dp, vertical = 1.dp),
                                            )
                                        }
                                    }
                                }

                                if (animatedEmojiRes != null) {
                                    TelegramAnimatedEmoji(
                                        rawRes = animatedEmojiRes,
                                        size = 54.dp,
                                        fallbackText = msg.message,
                                    )
                                } else {
                                    Text(
                                        text = msg.message,
                                        style = if (emojiOnly) {
                                            MaterialTheme.typography.headlineSmall.copy(fontSize = 26.sp, lineHeight = 30.sp)
                                        } else {
                                            MaterialTheme.typography.bodyMedium.copy(fontSize = 13.5.sp, lineHeight = 18.sp)
                                        },
                                        color = Color.White,
                                    )
                                }

                                if (msg.timestamp.isNotBlank()) {
                                    Text(
                                        text = msg.timestamp,
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                                        color = if (msg.isFromMe) {
                                            Color.White.copy(alpha = 0.62f)
                                        } else {
                                            Color.White.copy(alpha = 0.45f)
                                        },
                                        modifier = Modifier
                                            .align(Alignment.End)
                                            .padding(top = 2.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        HorizontalDivider(color = Color.White.copy(alpha = 0.08f), thickness = 0.6.dp)

        // Quick Reaction Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            QuickChatEmojis.forEach { emoji ->
                val emojiRaw = TelegramAnimatedEmojis.resolveRawRes(emoji)
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.08f))
                        .clickable(enabled = isConnected) { onSendMessage(emoji) },
                    contentAlignment = Alignment.Center,
                ) {
                    if (emojiRaw != null) {
                        TelegramAnimatedEmoji(
                            rawRes = emojiRaw,
                            size = 24.dp,
                            fallbackText = emoji,
                        )
                    } else {
                        Text(text = emoji, fontSize = 16.sp)
                    }
                }
            }
        }

        // Message Composer (IME Action = Send)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 10.dp, bottom = 10.dp, top = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TextField(
                value = text,
                onValueChange = { incoming ->
                    text = incoming.replace("\r", "").replace("\n", " ").take(240)
                },
                placeholder = {
                    Text(
                        text = if (isConnected) "Message…" else "Connecting…",
                        color = Color.White.copy(alpha = 0.45f),
                        fontSize = 13.5.sp,
                    )
                },
                enabled = isConnected,
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                    imeAction = ImeAction.Send,
                ),
                keyboardActions = KeyboardActions(
                    onSend = { sendCurrent() },
                ),
                modifier = Modifier.weight(1f),
                textStyle = MaterialTheme.typography.bodyMedium.copy(
                    color = Color.White,
                    fontSize = 13.5.sp,
                ),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color(0xFF1E2129),
                    unfocusedContainerColor = Color(0xFF191C23),
                    disabledContainerColor = Color(0xFF14171D),
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    cursorColor = Color(0xFF00E676),
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    disabledIndicatorColor = Color.Transparent,
                ),
                shape = RoundedCornerShape(24.dp),
            )

            val canSend = isConnected && text.isNotBlank()
            IconButton(
                onClick = sendCurrent,
                enabled = canSend,
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(if (canSend) Color(0xFF1F7A5E) else Color(0xFF232730)),
            ) {
                Icon(
                    imageVector = Icons.Default.Send,
                    contentDescription = "Send",
                    tint = if (canSend) Color.White else Color.White.copy(alpha = 0.35f),
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}


@Composable
fun InfoView(
    modifier: Modifier = Modifier,
    info: String,
    textStyle: TextStyle = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = info,
            style = textStyle,
            color = Color.White,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
fun ControlsMiddleView(
    modifier: Modifier = Modifier,
    player: PlaybackController,
    seekDurationSeconds: Int = 10,
    showBufferSpeed: Boolean = false,
    showSeekButtons: Boolean = true,
    showNextPrevButtons: Boolean = true,
    isBuffering: Boolean = false,
    cacheSpeedBytesPerSec: Long = 0L,
    cacheDurationSeconds: Float = 0f,
    onSeekAnimated: ((Long) -> Unit)? = null,
) {
    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center,
    ) {
        if (showBufferSpeed) {
            BufferSpeedPill(
                isBuffering = isBuffering,
                cacheSpeedBytesPerSec = cacheSpeedBytesPerSec,
                cacheDurationSeconds = cacheDurationSeconds,
                modifier = Modifier.offset(y = (-52).dp),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(18.dp, alignment = Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showNextPrevButtons) {
                PreviousButton(player = player, modifier = Modifier.size(46.dp))
            }
            if (showSeekButtons) {
                SeekBackButton(player = player, modifier = Modifier.size(50.dp), seekDurationSeconds = seekDurationSeconds, onSeekAnimated = onSeekAnimated)
            }
            PlayPauseButton(player = player)
            if (showSeekButtons) {
                SeekForwardButton(player = player, modifier = Modifier.size(50.dp), seekDurationSeconds = seekDurationSeconds, onSeekAnimated = onSeekAnimated)
            }
            if (showNextPrevButtons) {
                NextButton(player = player, modifier = Modifier.size(46.dp))
            }
        }
    }
}

@Composable
private fun BufferSpeedPill(
    isBuffering: Boolean,
    cacheSpeedBytesPerSec: Long,
    cacheDurationSeconds: Float,
    modifier: Modifier = Modifier,
) {
    val label = remember(isBuffering, cacheSpeedBytesPerSec, cacheDurationSeconds) {
        val speedPart = when {
            cacheSpeedBytesPerSec > 0L -> {
                val mbps = (cacheSpeedBytesPerSec * 8.0) / 1_000_000.0
                if (mbps >= 1.0) {
                    String.format(java.util.Locale.US, "%.1f Mbps", mbps)
                } else {
                    String.format(java.util.Locale.US, "%.0f Kbps", (cacheSpeedBytesPerSec * 8.0) / 1_000.0)
                }
            }
            isBuffering -> "0 Kbps"
            else -> null
        }
        val cachePart = if (cacheDurationSeconds > 0f) {
            String.format(java.util.Locale.US, "%.1fs", cacheDurationSeconds)
        } else {
            null
        }
        when {
            speedPart != null && cachePart != null -> "$speedPart · $cachePart"
            speedPart != null -> speedPart
            cachePart != null -> "Cache $cachePart"
            isBuffering -> "Buffering…"
            else -> ""
        }
    }
    if (label.isEmpty()) return

    Text(
        text = label,
        style = MaterialTheme.typography.labelSmall.copy(
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            fontFeatureSettings = "tnum",
        ),
        color = Color.White.copy(alpha = 0.92f),
        maxLines = 1,
        modifier = modifier
            .background(Color.Black.copy(alpha = 0.62f), shape = RoundedCornerShape(50))
            .border(0.75.dp, Color.White.copy(alpha = 0.16f), shape = RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

@Composable
fun PlayerControlsView(
    modifier: Modifier = Modifier,
    topView: @Composable () -> Unit,
    middleView: @Composable BoxScope.() -> Unit,
    bottomView: @Composable () -> Unit,
) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        Column {
            topView()
            Spacer(modifier = Modifier.weight(1f))
            bottomView()
        }

        middleView()
    }
}
