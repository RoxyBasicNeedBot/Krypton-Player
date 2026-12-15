package dev.roxy.kryptonplayer.desktop.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import dev.roxy.kryptonplayer.core.model.LoopMode
import dev.roxy.kryptonplayer.desktop.core.DesktopAnime4KMode
import dev.roxy.kryptonplayer.desktop.core.DesktopPaths
import dev.roxy.kryptonplayer.desktop.core.DesktopPlaybackSnapshot
import dev.roxy.kryptonplayer.desktop.core.OpenSubtitleData
import dev.roxy.kryptonplayer.desktop.core.OpenSubtitlesDownloadRequest
import dev.roxy.kryptonplayer.desktop.resources.Res
import dev.roxy.kryptonplayer.desktop.resources.ic_arrow_left
import dev.roxy.kryptonplayer.desktop.resources.ic_audio_track
import dev.roxy.kryptonplayer.desktop.resources.ic_feather_activity
import dev.roxy.kryptonplayer.desktop.resources.ic_fit_screen
import dev.roxy.kryptonplayer.desktop.resources.ic_lock
import dev.roxy.kryptonplayer.desktop.resources.ic_lock_open
import dev.roxy.kryptonplayer.desktop.resources.ic_loop_all
import dev.roxy.kryptonplayer.desktop.resources.ic_loop_off
import dev.roxy.kryptonplayer.desktop.resources.ic_loop_one
import dev.roxy.kryptonplayer.desktop.resources.ic_mute
import dev.roxy.kryptonplayer.desktop.resources.ic_pause
import dev.roxy.kryptonplayer.desktop.resources.ic_play
import dev.roxy.kryptonplayer.desktop.resources.ic_skip_next
import dev.roxy.kryptonplayer.desktop.resources.ic_skip_prev
import dev.roxy.kryptonplayer.desktop.resources.ic_speed
import dev.roxy.kryptonplayer.desktop.resources.ic_subtitle_track
import dev.roxy.kryptonplayer.desktop.resources.ic_volume
import dev.roxy.kryptonplayer.desktop.ui.LocalDesktopContainer
import dev.roxy.kryptonplayer.desktop.ui.MochiPalette
import dev.roxy.kryptonplayer.desktop.ui.MochiPillButton
import dev.roxy.kryptonplayer.desktop.ui.copyTextToClipboard
import dev.roxy.kryptonplayer.desktop.ui.desktopGlassSurface
import dev.roxy.kryptonplayer.desktop.ui.desktopInputGuard
import dev.roxy.kryptonplayer.desktop.ui.formatDurationMs
import dev.roxy.kryptonplayer.desktop.ui.openFileOrDirInExplorer
import dev.roxy.kryptonplayer.desktop.ui.prettyMediaTitle
import java.io.File
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.jetbrains.compose.resources.painterResource

private enum class DesktopScaleMode(
    val label: String,
    val contentScale: ContentScale,
) {
    FIT("Fit", ContentScale.Fit),
    CROP("Fill / Crop", ContentScale.Crop),
    STRETCH("Stretch", ContentScale.FillBounds),
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun DesktopPlayerOverlay(
    isFullscreen: Boolean,
    showStatsHud: Boolean,
    showSubtitlePanel: Boolean,
    onToggleStatsHud: () -> Unit,
    onSetSubtitlePanelVisible: (Boolean) -> Unit,
    onToggleFullscreen: () -> Unit,
    onMinimizeToMiniPlayer: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val container = LocalDesktopContainer.current
    val scope = rememberCoroutineScope()
    val snapshot by container.mpvEngine.snapshot.collectAsState()
    val videoFrame by container.mpvEngine.videoFrame.collectAsState()
    val playerPrefs by container.preferencesStore.playerPreferences.collectAsState()

    val playerBackdrop = rememberLayerBackdrop()
    var canvasSize by remember { mutableStateOf(IntSize(1280, 720)) }
    var controlsLocked by remember { mutableStateOf(false) }
    var hudVisible by remember { mutableStateOf(true) }
    var hudActivityNonce by remember { mutableIntStateOf(0) }
    var showAudioSheet by remember { mutableStateOf(false) }
    var showSpeedMenu by remember { mutableStateOf(false) }
    var showRemainingTime by remember { mutableStateOf(false) }
    var scaleMode by remember { mutableStateOf(DesktopScaleMode.FIT) }
    var feedbackHudText by remember { mutableStateOf<String?>(null) }
    var feedbackNonce by remember { mutableIntStateOf(0) }

    var isScrubbing by remember { mutableStateOf(false) }
    var scrubFraction by remember { mutableFloatStateOf(0f) }

    val topHoverSource = remember { MutableInteractionSource() }
    val bottomHoverSource = remember { MutableInteractionSource() }
    val isTopHovered by topHoverSource.collectIsHoveredAsState()
    val isBottomHovered by bottomHoverSource.collectIsHoveredAsState()

    val anyOverlayOpen = showAudioSheet || showSubtitlePanel || showSpeedMenu || isTopHovered || isBottomHovered

    LaunchedEffect(hudActivityNonce, anyOverlayOpen, controlsLocked, playerPrefs.controllerAutoHideTimeout) {
        hudVisible = true
        if (anyOverlayOpen) return@LaunchedEffect
        val timeoutMs = playerPrefs.controllerAutoHideTimeout.coerceIn(2, 15) * 1000L
        delay(timeoutMs)
        hudVisible = false
    }

    LaunchedEffect(feedbackNonce) {
        if (feedbackNonce > 0) {
            delay(1400L)
            feedbackHudText = null
        }
    }

    fun showTransientFeedback(text: String) {
        feedbackHudText = text
        feedbackNonce += 1
    }

    fun bumpHud() {
        hudActivityNonce += 1
    }

    val maxVolume = if (playerPrefs.enableVolumeBoost) 200.0 else 100.0

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MochiPalette.PitchBlack)
            .onPointerEvent(PointerEventType.Move) {
                bumpHud()
            }
            .onPointerEvent(PointerEventType.Scroll) { event ->
                if (controlsLocked) return@onPointerEvent
                val dy = event.changes.fold(0f) { acc, c -> acc + c.scrollDelta.y }
                val pointerX = event.changes.firstOrNull()?.position?.x ?: (canvasSize.width / 2f)
                if (pointerX > canvasSize.width * 0.66f) {
                    val deltaVol = if (dy < 0f) 5.0 else -5.0
                    val nextVol = (snapshot.volumePercent + deltaVol).coerceIn(0.0, maxVolume)
                    container.mpvEngine.setVolumePercent(nextVol)
                    showTransientFeedback("Volume ${nextVol.toInt()}%")
                } else {
                    val deltaMs = if (dy < 0f) 5_000L else -5_000L
                    container.mpvEngine.seekBy(deltaMs)
                    showTransientFeedback(if (deltaMs > 0L) "+5s" else "-5s")
                }
                bumpHud()
            },
    ) {
        // 1. Live Video Frame Layer captured inside playerBackdrop for Liquid Glass HUD refraction
        Box(
            modifier = Modifier
                .fillMaxSize()
                .layerBackdrop(playerBackdrop)
                .onSizeChanged { sz ->
                    canvasSize = sz
                    if (sz.width > 64 && sz.height > 64) {
                        container.mpvEngine.setRenderViewportSize(
                            width = sz.width.coerceIn(320, 1920),
                            height = sz.height.coerceIn(180, 1080),
                        )
                    }
                }
                .pointerInput(controlsLocked) {
                    detectTapGestures(
                        onTap = {
                            if (controlsLocked) {
                                bumpHud()
                            } else {
                                container.mpvEngine.togglePlayPause()
                                bumpHud()
                            }
                        },
                        onDoubleTap = {
                            if (!controlsLocked) {
                                onToggleFullscreen()
                            }
                        },
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            val bmp = videoFrame
            if (bmp != null) {
                Image(
                    bitmap = bmp,
                    contentDescription = snapshot.currentTitle,
                    contentScale = scaleMode.contentScale,
                    modifier = Modifier.fillMaxSize(),
                )
            } else if (snapshot.loadError == null && snapshot.error == null) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (snapshot.isLoading || snapshot.isBuffering) {
                        CircularProgressIndicator(color = MochiPalette.AmberLaser)
                    }
                    Text(
                        text = snapshot.currentTitle.ifBlank { "Preparing Video..." },
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White.copy(alpha = 0.78f),
                    )
                }
            }

            if (snapshot.isBuffering && bmp != null) {
                CircularProgressIndicator(
                    color = MochiPalette.AmberLaser,
                    modifier = Modifier.size(44.dp),
                )
            }

            // Missing DLL / Error Banner
            val errMsg = snapshot.loadError ?: snapshot.error
            if (!errMsg.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MochiPalette.SheetBackground.copy(alpha = 0.94f),
                    border = BorderStroke(1.dp, MochiPalette.DestructiveAccent.copy(alpha = 0.45f)),
                    modifier = Modifier.widthIn(max = 560.dp).padding(24.dp),
                ) {
                    Column(
                        modifier = Modifier.padding(22.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(Icons.Rounded.Warning, contentDescription = null, tint = MochiPalette.AmberLaser)
                            Text("libmpv Engine Notice", style = MaterialTheme.typography.titleMedium, color = Color.White)
                        }
                        Text(
                            text = errMsg,
                            style = MaterialTheme.typography.bodySmall,
                            color = MochiPalette.OnSurfaceVariant,
                        )
                        Text(
                            text = "Place Windows `libmpv-2.dll` (or `mpv-2.dll`) in `desktopApp/resources/windows-x64` or system PATH to enable live hardware-accelerated playback.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.78f),
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            MochiPillButton(
                                text = "Open App Folder",
                                icon = Icons.Rounded.FolderOpen,
                                onClick = { openFileOrDirInExplorer(DesktopPaths.rootDir) },
                            )
                            MochiPillButton(
                                text = "Copy Diagnostics",
                                onClick = {
                                    copyTextToClipboard(container.buildAdvancedDumpReport())
                                    showTransientFeedback("Diagnostics copied")
                                },
                            )
                        }
                    }
                }
            }
        }

        // 2. Transient Feedback Pill (Volume / Seek / Anime4K)
        AnimatedVisibility(
            visible = feedbackHudText != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.Center),
        ) {
            Surface(
                shape = RoundedCornerShape(50),
                color = Color.Black.copy(alpha = 0.72f),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
            ) {
                Text(
                    text = feedbackHudText.orEmpty(),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                )
            }
        }

        // 3. ProMediaHudOverlay ("Stats for Nerds")
        AnimatedVisibility(
            visible = showStatsHud,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(top = 86.dp, start = 20.dp),
        ) {
            DesktopProMediaHudOverlay(
                snapshot = snapshot,
                onClose = onToggleStatsHud,
            )
        }

        // 4. Lock Only Overlay Button (when controlsLocked)
        AnimatedVisibility(
            visible = controlsLocked && hudVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(20.dp),
        ) {
            Surface(
                onClick = {
                    controlsLocked = false
                    bumpHud()
                },
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.72f),
                border = BorderStroke(1.dp, MochiPalette.AmberLaser.copy(alpha = 0.6f)),
                modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(painter = painterResource(Res.drawable.ic_lock), contentDescription = "Unlock", tint = MochiPalette.AmberLaser, modifier = Modifier.size(16.dp))
                    Text("Controls Locked — Click to Unlock", style = MaterialTheme.typography.labelMedium, color = Color.White)
                }
            }
        }

        // 5. Top Liquid Glass Bar
        AnimatedVisibility(
            visible = !controlsLocked && hudVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 16.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .desktopGlassSurface(
                        backdrop = playerBackdrop,
                        shape = RoundedCornerShape(18.dp),
                        tint = MochiPalette.DockChrome.copy(alpha = 0.72f),
                    )
                    .hoverable(topHoverSource)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                IconButton(
                    onClick = onMinimizeToMiniPlayer,
                    modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                ) {
                    Icon(
                        painter = painterResource(Res.drawable.ic_arrow_left),
                        contentDescription = "Minimize to MiniPlayer",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp),
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = prettyMediaTitle(snapshot.currentTitle.ifBlank { "Krypton Player" }),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val meta = listOfNotNull(
                        snapshot.videoCodec?.uppercase(Locale.ROOT),
                        if (snapshot.videoWidth > 0) "${snapshot.videoWidth}x${snapshot.videoHeight}" else null,
                        snapshot.hwdecCurrent?.takeIf { it.isNotBlank() },
                    ).joinToString(" • ")
                    if (meta.isNotBlank()) {
                        Text(meta, style = MaterialTheme.typography.labelSmall, color = MochiPalette.OnSurfaceVariant)
                    }
                }

                // Stats HUD Toggle
                MochiPillButton(
                    text = "Stats",
                    selected = showStatsHud,
                    onClick = onToggleStatsHud,
                )

                // Anime4K Pill Cycler
                MochiPillButton(
                    text = "Anime4K: ${snapshot.anime4kMode.name}",
                    selected = snapshot.anime4kMode != DesktopAnime4KMode.OFF,
                    onClick = {
                        val modes = DesktopAnime4KMode.entries
                        val next = modes[(modes.indexOf(snapshot.anime4kMode) + 1) % modes.size]
                        container.mpvEngine.setAnime4KMode(next)
                        showTransientFeedback("Anime4K: ${next.displayName}")
                        bumpHud()
                    },
                )

                // Audio Track Sheet
                IconButton(
                    onClick = {
                        showAudioSheet = !showAudioSheet
                        onSetSubtitlePanelVisible(false)
                    },
                    modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                ) {
                    Icon(
                        painter = painterResource(Res.drawable.ic_audio_track),
                        contentDescription = "Audio Tracks",
                        tint = if (showAudioSheet) MochiPalette.AmberLaser else Color.White,
                        modifier = Modifier.size(20.dp),
                    )
                }

                // Subtitle Track Sheet
                IconButton(
                    onClick = {
                        onSetSubtitlePanelVisible(!showSubtitlePanel)
                        showAudioSheet = false
                    },
                    modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                ) {
                    Icon(
                        painter = painterResource(Res.drawable.ic_subtitle_track),
                        contentDescription = "Subtitles",
                        tint = if (showSubtitlePanel) MochiPalette.AmberLaser else Color.White,
                        modifier = Modifier.size(20.dp),
                    )
                }

                // Lock Controls
                IconButton(
                    onClick = { controlsLocked = true },
                    modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                ) {
                    Icon(
                        painter = painterResource(Res.drawable.ic_lock_open),
                        contentDescription = "Lock Controls",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }

        // 6. Bottom Liquid Glass Control Bar
        AnimatedVisibility(
            visible = !controlsLocked && hudVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 18.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .desktopGlassSurface(
                        backdrop = playerBackdrop,
                        shape = RoundedCornerShape(22.dp),
                        tint = MochiPalette.DockChrome.copy(alpha = 0.76f),
                    )
                    .hoverable(bottomHoverSource)
                    .padding(horizontal = 18.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val durationMs = snapshot.durationMs.coerceAtLeast(0L)
                val liveFraction = if (durationMs > 0L) {
                    (snapshot.positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                } else {
                    0f
                }
                val sliderVal = if (isScrubbing) scrubFraction else liveFraction
                val displayPosMs = if (isScrubbing) (scrubFraction * durationMs).toLong() else snapshot.positionMs

                // Seek Slider + Timestamps
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = formatDurationMs(displayPosMs),
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                        color = Color.White,
                    )
                    Slider(
                        value = sliderVal,
                        onValueChange = { next ->
                            isScrubbing = true
                            scrubFraction = next
                            bumpHud()
                        },
                        onValueChangeFinished = {
                            if (durationMs > 0L) {
                                container.mpvEngine.seekTo((scrubFraction * durationMs).toLong())
                            }
                            isScrubbing = false
                        },
                        modifier = Modifier.weight(1f),
                        colors = SliderDefaults.colors(
                            thumbColor = MochiPalette.AmberLaser,
                            activeTrackColor = MochiPalette.AmberLaser,
                            inactiveTrackColor = Color.White.copy(alpha = 0.22f),
                        ),
                    )
                    Text(
                        text = if (showRemainingTime && durationMs > displayPosMs) {
                            "-${formatDurationMs(durationMs - displayPosMs)}"
                        } else {
                            formatDurationMs(durationMs)
                        },
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                        color = MochiPalette.OnSurfaceVariant,
                        modifier = Modifier
                            .pointerHoverIcon(PointerIcon.Hand)
                            .clickable { showRemainingTime = !showRemainingTime },
                    )
                }

                // Transport + Speed + Volume + Loop + Fullscreen
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    // Left: Speed + Repeat
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box {
                            Surface(
                                onClick = { showSpeedMenu = true },
                                shape = RoundedCornerShape(50),
                                color = MochiPalette.ContainerHigh,
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                                modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(
                                        painter = painterResource(Res.drawable.ic_speed),
                                        contentDescription = "Playback Speed",
                                        tint = Color.White,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Text(
                                        text = "${snapshot.speed}x",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = Color.White,
                                    )
                                }
                            }
                            DropdownMenu(
                                expanded = showSpeedMenu,
                                onDismissRequest = { showSpeedMenu = false },
                                modifier = Modifier.background(MochiPalette.ContainerHigh),
                            ) {
                                listOf(0.25f, 0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f, 3.0f).forEach { spd ->
                                    DropdownMenuItem(
                                        text = { Text("${spd}x", color = Color.White) },
                                        onClick = {
                                            showSpeedMenu = false
                                            container.mpvEngine.setSpeed(spd)
                                            showTransientFeedback("Speed ${spd}x")
                                        },
                                    )
                                }
                            }
                        }

                        IconButton(
                            onClick = {
                                val nextLoop = when (snapshot.repeatMode) {
                                    LoopMode.OFF -> LoopMode.ONE
                                    LoopMode.ONE -> LoopMode.ALL
                                    LoopMode.ALL -> LoopMode.OFF
                                }
                                container.mpvEngine.setRepeatMode(nextLoop)
                                showTransientFeedback("Repeat: ${nextLoop.name}")
                            },
                            modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                        ) {
                            Icon(
                                painter = painterResource(
                                    when (snapshot.repeatMode) {
                                        LoopMode.OFF -> Res.drawable.ic_loop_off
                                        LoopMode.ONE -> Res.drawable.ic_loop_one
                                        LoopMode.ALL -> Res.drawable.ic_loop_all
                                    },
                                ),
                                contentDescription = "Repeat",
                                tint = if (snapshot.repeatMode == LoopMode.OFF) Color.White.copy(alpha = 0.7f) else MochiPalette.AmberLaser,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }

                    // Center: Prev / -10s / Play-Pause / +10s / Next
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        IconButton(
                            onClick = { container.mpvEngine.previous() },
                            enabled = snapshot.playlist.size > 1,
                            modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                        ) {
                            Icon(
                                painter = painterResource(Res.drawable.ic_skip_prev),
                                contentDescription = "Previous",
                                tint = Color.White,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                        IconButton(
                            onClick = {
                                val stepMs = playerPrefs.seekIncrement.coerceIn(5, 60) * 1000L
                                container.mpvEngine.seekBy(-stepMs)
                            },
                            modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                        ) {
                            Icon(Icons.Rounded.Replay10, contentDescription = "Rewind", tint = Color.White, modifier = Modifier.size(26.dp))
                        }
                        IconButton(
                            onClick = { container.mpvEngine.togglePlayPause() },
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(Color.White)
                                .pointerHoverIcon(PointerIcon.Hand),
                        ) {
                            Icon(
                                painter = painterResource(if (snapshot.isPlaying) Res.drawable.ic_pause else Res.drawable.ic_play),
                                contentDescription = if (snapshot.isPlaying) "Pause" else "Play",
                                tint = Color(0xFF0D0D10),
                                modifier = Modifier.size(22.dp),
                            )
                        }
                        IconButton(
                            onClick = {
                                val stepMs = playerPrefs.seekIncrement.coerceIn(5, 60) * 1000L
                                container.mpvEngine.seekBy(stepMs)
                            },
                            modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                        ) {
                            Icon(Icons.Rounded.Forward10, contentDescription = "Forward", tint = Color.White, modifier = Modifier.size(26.dp))
                        }
                        IconButton(
                            onClick = { container.mpvEngine.next() },
                            enabled = snapshot.playlist.size > 1,
                            modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                        ) {
                            Icon(
                                painter = painterResource(Res.drawable.ic_skip_next),
                                contentDescription = "Next",
                                tint = Color.White,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }

                    // Right: Volume Slider + Mute + Fit + Fullscreen
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        IconButton(
                            onClick = { container.mpvEngine.toggleMute() },
                            modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                        ) {
                            Icon(
                                painter = painterResource(if (snapshot.isMuted) Res.drawable.ic_mute else Res.drawable.ic_volume),
                                contentDescription = "Mute",
                                tint = if (snapshot.isMuted) MochiPalette.DestructiveAccent else Color.White,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Slider(
                            value = snapshot.volumePercent.toFloat().coerceIn(0f, maxVolume.toFloat()),
                            onValueChange = { container.mpvEngine.setVolumePercent(it.toDouble()) },
                            valueRange = 0f..maxVolume.toFloat(),
                            modifier = Modifier.width(108.dp),
                            colors = SliderDefaults.colors(
                                thumbColor = Color.White,
                                activeTrackColor = Color.White,
                                inactiveTrackColor = Color.White.copy(alpha = 0.22f),
                            ),
                        )
                        Text(
                            text = "${snapshot.volumePercent.toInt()}%",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = MochiPalette.OnSurfaceVariant,
                            modifier = Modifier.width(36.dp),
                        )
                        IconButton(
                            onClick = {
                                val modes = DesktopScaleMode.entries
                                scaleMode = modes[(modes.indexOf(scaleMode) + 1) % modes.size]
                                showTransientFeedback("Scale: ${scaleMode.label}")
                            },
                            modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                        ) {
                            Icon(
                                painter = painterResource(Res.drawable.ic_fit_screen),
                                contentDescription = "Scale Mode",
                                tint = Color.White,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        IconButton(
                            onClick = onToggleFullscreen,
                            modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                        ) {
                            Icon(
                                imageVector = if (isFullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                                contentDescription = "Toggle Fullscreen",
                                tint = Color.White,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                }
            }
        }

        // 7. Audio Track Selector Side Sheet
        AnimatedVisibility(
            visible = showAudioSheet,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 86.dp, end = 20.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MochiPalette.SheetBackground.copy(alpha = 0.96f),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                modifier = Modifier.width(340.dp).heightIn(max = 420.dp),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Audio Tracks", style = MaterialTheme.typography.titleMedium, color = Color.White)
                        IconButton(onClick = { showAudioSheet = false }, modifier = Modifier.size(26.dp)) {
                            Icon(Icons.Rounded.Close, contentDescription = "Close", tint = Color.White, modifier = Modifier.size(16.dp))
                        }
                    }
                    HorizontalDivider(color = MochiPalette.Divider)
                    Column(
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        val noneSelected = snapshot.audioTracks.none { it.isSelected }
                        TrackOptionRow(
                            title = "Disable Audio",
                            subtitle = "Mute track output",
                            selected = noneSelected,
                            onClick = { container.mpvEngine.selectAudioTrack(-1) },
                        )
                        snapshot.audioTracks.forEach { track ->
                            TrackOptionRow(
                                title = track.title,
                                subtitle = listOfNotNull(
                                    track.codec?.uppercase(Locale.ROOT),
                                    if (track.channels > 0) "${track.channels}ch" else null,
                                    track.language,
                                ).joinToString(" • "),
                                selected = track.isSelected,
                                onClick = { container.mpvEngine.selectAudioTrack(track.id) },
                            )
                        }
                    }
                }
            }
        }

        // 8. Subtitle Track + External File + Online OpenSubtitles Sheet
        AnimatedVisibility(
            visible = showSubtitlePanel,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 86.dp, end = 20.dp),
        ) {
            DesktopSubtitleSidePanel(
                snapshot = snapshot,
                onSelectTrack = { id -> container.mpvEngine.selectSubtitleTrack(id) },
                onSetDelayMs = { delayMs -> container.mpvEngine.setSubtitleDelayMs(delayMs) },
                onPickExternalFile = {
                    scope.launch {
                        val file = container.mediaScanner.pickSubtitleFile()
                        if (file != null) {
                            container.mpvEngine.addExternalSubtitle(file.absolutePath, select = true)
                            showTransientFeedback("Loaded ${file.name}")
                        }
                    }
                },
                onClose = { onSetSubtitlePanelVisible(false) },
            )
        }
    }
}

@Composable
private fun DesktopProMediaHudOverlay(
    snapshot: DesktopPlaybackSnapshot,
    onClose: () -> Unit,
) {
    val resolution = if (snapshot.videoWidth > 0 && snapshot.videoHeight > 0) {
        "${snapshot.videoWidth}x${snapshot.videoHeight}"
    } else {
        "Detecting..."
    }
    val fps = if (snapshot.containerFps > 0f) {
        String.format(Locale.US, "%.2f fps", snapshot.containerFps)
    } else {
        "N/A"
    }
    val videoCodec = snapshot.videoCodec?.uppercase(Locale.ROOT) ?: "Auto"
    val audioCodec = snapshot.audioCodec?.uppercase(Locale.ROOT) ?: "N/A"
    val hwdec = snapshot.hwdecCurrent?.ifBlank { "software" } ?: "software"
    val cacheText = String.format(Locale.US, "%.1fs ahead", snapshot.demuxerCacheSecs)
    val videoBitrateText = if (snapshot.videoBitrate > 0L) "${snapshot.videoBitrate / 1000} kbps" else "N/A"
    val audioBitrateText = if (snapshot.audioBitrate > 0L) "${snapshot.audioBitrate / 1000} kbps" else "N/A"

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = Color(0xFF090D16).copy(alpha = 0.88f),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
        modifier = Modifier.width(320.dp),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(
                        painter = painterResource(Res.drawable.ic_feather_activity),
                        contentDescription = null,
                        tint = MochiPalette.EmeraldHud,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = "STATS FOR NERDS",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            letterSpacing = 1.sp,
                        ),
                        color = MochiPalette.EmeraldHud,
                    )
                }
                IconButton(onClick = onClose, modifier = Modifier.size(22.dp)) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close HUD", tint = Color.White, modifier = Modifier.size(14.dp))
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            HudSection("VIDEO STREAM")
            HudRow("Resolution", resolution)
            HudRow("Frame Rate", fps)
            HudRow("Codec", videoCodec)
            HudRow("Bitrate", videoBitrateText)
            HudRow("Anime4K", "${snapshot.anime4kMode.name} (${snapshot.anime4kQuality.suffix})")

            Spacer(modifier = Modifier.height(8.dp))
            HudSection("AUDIO STREAM")
            HudRow("Codec", audioCodec)
            HudRow("Bitrate", audioBitrateText)
            HudRow("Volume", "${snapshot.volumePercent.toInt()}%${if (snapshot.isMuted) " (Muted)" else ""}")

            Spacer(modifier = Modifier.height(8.dp))
            HudSection("PLAYBACK ENGINE (libmpv)")
            HudRow("Decoder", hwdec)
            HudRow("Demuxer Cache", cacheText)
            HudRow("Speed", String.format(Locale.US, "%.2fx", snapshot.speed))
        }
    }
}

@Composable
private fun HudSection(label: String) {
    Text(
        text = label,
        style = MaterialTheme.typography.labelSmall.copy(
            fontWeight = FontWeight.ExtraBold,
            fontSize = 9.5.sp,
            letterSpacing = 1.1.sp,
        ),
        color = Color(0xFF64748B),
        modifier = Modifier.padding(bottom = 2.dp),
    )
}

@Composable
private fun HudRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 1.5.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp), color = Color(0xFF94A3B8))
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall.copy(
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold,
                fontSize = 11.sp,
            ),
            color = Color(0xFFF1F5F9),
        )
    }
}

@Composable
private fun DesktopSubtitleSidePanel(
    snapshot: DesktopPlaybackSnapshot,
    onSelectTrack: (Int) -> Unit,
    onSetDelayMs: (Long) -> Unit,
    onPickExternalFile: () -> Unit,
    onClose: () -> Unit,
) {
    val container = LocalDesktopContainer.current
    val scope = rememberCoroutineScope()
    var searchQuery by remember(snapshot.currentTitle) {
        mutableStateOf(prettyMediaTitle(snapshot.currentTitle))
    }
    var onlineResults by remember { mutableStateOf<List<OpenSubtitleData>>(emptyList()) }
    var isSearching by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf<String?>(null) }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MochiPalette.SheetBackground.copy(alpha = 0.96f),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
        modifier = Modifier.width(380.dp).heightIn(max = 520.dp),
    ) {
        Column(
            modifier = Modifier
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Subtitles & Sync", style = MaterialTheme.typography.titleMedium, color = Color.White)
                IconButton(onClick = onClose, modifier = Modifier.size(26.dp)) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close", tint = Color.White, modifier = Modifier.size(16.dp))
                }
            }

            HorizontalDivider(color = MochiPalette.Divider)

            // Embedded / Loaded Subtitle Tracks
            val offSelected = snapshot.subtitleTracks.none { it.isSelected }
            TrackOptionRow(
                title = "Off",
                subtitle = "Hide subtitles",
                selected = offSelected,
                onClick = { onSelectTrack(-1) },
            )
            snapshot.subtitleTracks.forEach { track ->
                TrackOptionRow(
                    title = track.title,
                    subtitle = listOfNotNull(track.codec, track.language, if (track.isExternal) "External" else null).joinToString(" • "),
                    selected = track.isSelected,
                    onClick = { onSelectTrack(track.id) },
                )
            }

            // Subtitle Delay Stepper
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Delay: ${snapshot.subtitleDelayMs} ms", style = MaterialTheme.typography.labelMedium, color = Color.White)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = { onSetDelayMs(snapshot.subtitleDelayMs - 100L) }, shape = RoundedCornerShape(50)) {
                        Text("-100ms", color = Color.White, fontSize = 11.sp)
                    }
                    OutlinedButton(onClick = { onSetDelayMs(0L) }, shape = RoundedCornerShape(50)) {
                        Text("0", color = Color.White, fontSize = 11.sp)
                    }
                    OutlinedButton(onClick = { onSetDelayMs(snapshot.subtitleDelayMs + 100L) }, shape = RoundedCornerShape(50)) {
                        Text("+100ms", color = Color.White, fontSize = 11.sp)
                    }
                }
            }

            MochiPillButton(
                text = "Load Local .srt / .ass File",
                icon = Icons.Rounded.Add,
                onClick = onPickExternalFile,
            )

            HorizontalDivider(color = MochiPalette.Divider)

            // Online Subtitles (OpenSubtitles)
            Text("Online Subtitles Search", style = MaterialTheme.typography.titleSmall, color = Color.White)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Movie / episode title...") },
                    singleLine = true,
                    modifier = Modifier.weight(1f).desktopInputGuard(),
                )
                IconButton(
                    onClick = {
                        if (searchQuery.isBlank()) return@IconButton
                        scope.launch {
                            isSearching = true
                            statusText = null
                            runCatching {
                                container.network.openSubtitlesApi.searchSubtitles(searchQuery.trim(), "en").data.orEmpty()
                            }.onSuccess { list ->
                                onlineResults = list
                                if (list.isEmpty()) statusText = "No online subtitles found"
                            }.onFailure { err ->
                                statusText = err.message ?: "Search failed"
                            }
                            isSearching = false
                        }
                    },
                    modifier = Modifier.size(40.dp).clip(CircleShape).background(Color.White).pointerHoverIcon(PointerIcon.Hand),
                ) {
                    if (isSearching) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.Black)
                    } else {
                        Icon(Icons.Rounded.Search, contentDescription = "Search Subtitles", tint = Color.Black)
                    }
                }
            }

            statusText?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MochiPalette.AmberLaser)
            }

            onlineResults.take(8).forEach { sub ->
                val attrs = sub.attributes
                val file = attrs?.files?.firstOrNull()
                val title = attrs?.release ?: file?.fileName ?: "Subtitle"
                val fileId = file?.fileId
                Surface(
                    onClick = {
                        if (fileId == null) return@Surface
                        scope.launch {
                            statusText = "Downloading $title..."
                            runCatching {
                                val dl = container.network.openSubtitlesApi.getDownloadLink(
                                    OpenSubtitlesDownloadRequest(fileId = fileId, subFormat = "srt"),
                                )
                                val link = dl.link ?: throw IllegalStateException(dl.message ?: "No download URL")
                                val savedFile = withContext(Dispatchers.IO) {
                                    DesktopPaths.subtitleCacheDir.mkdirs()
                                    val req = Request.Builder().url(link).get().build()
                                    container.network.okHttpClient.newCall(req).execute().use { resp ->
                                        val bytes = resp.body?.bytes() ?: ByteArray(0)
                                        val cleanName = (dl.fileName ?: file.fileName ?: "subtitle_$fileId.srt")
                                            .replace(Regex("[\\\\/:*?\"<>|]"), "_")
                                        val outFile = File(DesktopPaths.subtitleCacheDir, cleanName)
                                        outFile.writeBytes(bytes)
                                        outFile
                                    }
                                }
                                container.mpvEngine.addExternalSubtitle(savedFile.absolutePath, select = true)
                                statusText = "Applied: ${savedFile.name}"
                            }.onFailure { err ->
                                statusText = "Download failed: ${err.message}"
                            }
                        }
                    },
                    shape = RoundedCornerShape(10.dp),
                    color = MochiPalette.ContainerLow,
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
                    modifier = Modifier.fillMaxWidth().pointerHoverIcon(PointerIcon.Hand),
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(title, style = MaterialTheme.typography.bodySmall, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${attrs?.language ?: "en"} • ${attrs?.downloadCount ?: 0} downloads", style = MaterialTheme.typography.labelSmall, color = MochiPalette.OnSurfaceVariant)
                        }
                        Icon(Icons.Rounded.Download, contentDescription = "Apply", tint = MochiPalette.AmberLaser, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun TrackOptionRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (selected) Color.White.copy(alpha = 0.14f) else MochiPalette.ContainerLow,
        border = BorderStroke(1.dp, if (selected) Color.White.copy(alpha = 0.3f) else Color.White.copy(alpha = 0.06f)),
        modifier = Modifier.fillMaxWidth().pointerHoverIcon(PointerIcon.Hand),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (subtitle.isNotBlank()) {
                    Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MochiPalette.OnSurfaceVariant, maxLines = 1)
                }
            }
            if (selected) {
                Icon(Icons.Rounded.Check, contentDescription = null, tint = MochiPalette.AmberLaser, modifier = Modifier.size(16.dp))
            }
        }
    }
}
