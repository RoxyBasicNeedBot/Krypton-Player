package dev.roxy.kryptonplayer.desktop.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.window.WindowDraggableArea
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CropSquare
import androidx.compose.material.icons.rounded.FilterNone
import androidx.compose.material.icons.rounded.Minimize
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.FrameWindowScope
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowState
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import dev.roxy.kryptonplayer.core.model.Video
import dev.roxy.kryptonplayer.desktop.DesktopBuildConfig
import dev.roxy.kryptonplayer.desktop.core.DesktopAnime4KMode
import dev.roxy.kryptonplayer.desktop.core.DesktopAppContainer
import dev.roxy.kryptonplayer.desktop.core.DesktopMediaItem
import dev.roxy.kryptonplayer.desktop.core.DesktopUpdateCheckResult
import dev.roxy.kryptonplayer.desktop.resources.Res
import dev.roxy.kryptonplayer.desktop.resources.logo
import dev.roxy.kryptonplayer.desktop.ui.screens.DesktopExploreNavTarget
import dev.roxy.kryptonplayer.desktop.ui.screens.DesktopExploreScreen
import dev.roxy.kryptonplayer.desktop.ui.screens.DesktopHomeScreen
import dev.roxy.kryptonplayer.desktop.ui.screens.DesktopPlayerOverlay
import dev.roxy.kryptonplayer.desktop.ui.screens.DesktopReelsOverlay
import dev.roxy.kryptonplayer.desktop.ui.screens.DesktopSearchScreen
import dev.roxy.kryptonplayer.desktop.ui.screens.DesktopSettingsScreen
import dev.roxy.kryptonplayer.desktop.ui.screens.DesktopShortcutCatalog
import dev.roxy.kryptonplayer.desktop.ui.screens.DesktopTelegramCloudScreen
import java.io.File
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource

@Stable
class DesktopShellController(
    initialOpenPlayer: Boolean = false,
) {
    var selectedDestination by mutableStateOf(DesktopDestination.HOME)
    var isPlayerOpen by mutableStateOf(initialOpenPlayer)
    var showStatsHud by mutableStateOf(false)
    var showSubtitlePanel by mutableStateOf(false)
    var isDragHovering by mutableStateOf(false)
    var dragNotice by mutableStateOf<String?>(null)
    var reelsPlaylist by mutableStateOf<Pair<List<DesktopMediaItem>, Int>?>(null)

    fun openPlayerWithVideos(
        container: DesktopAppContainer,
        videos: List<Video>,
        startIndex: Int,
    ) {
        if (videos.isEmpty()) return
        val items = videos.map { v ->
            val file = File(v.path)
            val subs = if (file.isFile) {
                container.mediaScanner.findCompanionSubtitles(file).map { it.absolutePath }
            } else {
                emptyList()
            }
            DesktopMediaItem(
                mediaId = v.uriString,
                uri = v.uriString,
                title = prettyMediaTitle(v.displayName),
                durationMs = v.duration,
                externalSubtitles = subs,
            )
        }
        container.mpvEngine.setPlaylist(items, startIndex = startIndex, playWhenReady = true)
        isPlayerOpen = true
    }

    fun openPlayerWithStream(
        container: DesktopAppContainer,
        rawUrl: String,
        title: String,
    ) {
        val cleanUrl = rawUrl.trim()
        if (cleanUrl.isEmpty()) return
        val proxied = container.streamingProxy.registerStream(cleanUrl)
        val display = title.ifBlank { cleanUrl.substringAfterLast('/').substringBefore('?').ifBlank { "Network Stream" } }
        container.mpvEngine.setPlaylist(
            items = listOf(
                DesktopMediaItem(
                    mediaId = cleanUrl,
                    uri = proxied,
                    title = prettyMediaTitle(display),
                ),
            ),
            startIndex = 0,
            playWhenReady = true,
        )
        isPlayerOpen = true
    }

    fun handleKeyEvent(
        event: KeyEvent,
        container: DesktopAppContainer,
        windowState: WindowState,
        keyboardGuard: DesktopKeyboardInputGuard,
    ): Boolean {
        if (event.type != KeyEventType.KeyDown) return false
        if (keyboardGuard.activeInputCount > 0) return false
        if (reelsPlaylist != null) return false

        if (event.key == Key.Escape) {
            if (windowState.placement == WindowPlacement.Fullscreen) {
                windowState.placement = WindowPlacement.Floating
                return true
            }
            if (showSubtitlePanel) {
                showSubtitlePanel = false
                return true
            }
            if (isPlayerOpen) {
                isPlayerOpen = false
                return true
            }
            return false
        }

        val customShortcuts = container.preferencesStore.libraryState.value.customShortcuts
        val pressedLabel = DesktopShortcutCatalog.formatComposeKey(event.key) ?: return false

        val snapshot = container.mpvEngine.snapshot.value
        val hasMedia = snapshot.currentItem != null || isPlayerOpen
        val playerPrefs = container.preferencesStore.playerPreferences.value

        fun matches(actionId: String): Boolean =
            DesktopShortcutCatalog.keyFor(actionId, customShortcuts).equals(pressedLabel, ignoreCase = true)

        return when {
            matches(DesktopShortcutCatalog.FULLSCREEN) -> {
                windowState.placement = if (windowState.placement == WindowPlacement.Fullscreen) {
                    WindowPlacement.Floating
                } else {
                    WindowPlacement.Fullscreen
                }
                true
            }
            hasMedia && matches(DesktopShortcutCatalog.PLAY_PAUSE) -> {
                container.mpvEngine.togglePlayPause()
                true
            }
            hasMedia && matches(DesktopShortcutCatalog.SEEK_BACK) -> {
                val delta = playerPrefs.seekIncrement.coerceIn(5, 60) * 1000L
                container.mpvEngine.seekBy(-delta)
                true
            }
            hasMedia && matches(DesktopShortcutCatalog.SEEK_FORWARD) -> {
                val delta = playerPrefs.seekIncrement.coerceIn(5, 60) * 1000L
                container.mpvEngine.seekBy(delta)
                true
            }
            hasMedia && matches(DesktopShortcutCatalog.VOLUME_UP) -> {
                val maxVol = if (playerPrefs.enableVolumeBoost) 200.0 else 100.0
                container.mpvEngine.setVolumePercent((snapshot.volumePercent + 5.0).coerceIn(0.0, maxVol))
                true
            }
            hasMedia && matches(DesktopShortcutCatalog.VOLUME_DOWN) -> {
                val maxVol = if (playerPrefs.enableVolumeBoost) 200.0 else 100.0
                container.mpvEngine.setVolumePercent((snapshot.volumePercent - 5.0).coerceIn(0.0, maxVol))
                true
            }
            hasMedia && matches(DesktopShortcutCatalog.MUTE) -> {
                container.mpvEngine.toggleMute()
                true
            }
            isPlayerOpen && matches(DesktopShortcutCatalog.STATS_HUD) -> {
                showStatsHud = !showStatsHud
                true
            }
            isPlayerOpen && matches(DesktopShortcutCatalog.SUBTITLES) -> {
                showSubtitlePanel = !showSubtitlePanel
                true
            }
            hasMedia && matches(DesktopShortcutCatalog.ANIME4K) -> {
                val modes = DesktopAnime4KMode.entries
                val next = modes[(modes.indexOf(snapshot.anime4kMode) + 1) % modes.size]
                container.mpvEngine.setAnime4KMode(next)
                true
            }
            else -> false
        }
    }
}

@Composable
fun FrameWindowScope.DesktopMainShell(
    container: DesktopAppContainer,
    windowState: WindowState,
    shellController: DesktopShellController,
    keyboardGuard: DesktopKeyboardInputGuard,
    onCloseRequested: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val appPrefs by container.preferencesStore.appPreferences.collectAsState()
    val libraryState by container.preferencesStore.libraryState.collectAsState()
    val mpvSnapshot by container.mpvEngine.snapshot.collectAsState()
    val backdrop = rememberLayerBackdrop()

    var pendingCloudSearch by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingExploreTarget by remember { mutableStateOf<DesktopExploreNavTarget?>(null) }
    var latestUpdateResult by remember { mutableStateOf<DesktopUpdateCheckResult?>(null) }
    var showUpdateOverlay by remember { mutableStateOf(false) }
    var preFullscreenPlacement by remember { mutableStateOf(WindowPlacement.Floating) }

    fun toggleFullscreen() {
        if (windowState.placement == WindowPlacement.Fullscreen) {
            windowState.placement = preFullscreenPlacement
        } else {
            preFullscreenPlacement = windowState.placement
            windowState.placement = WindowPlacement.Fullscreen
        }
    }

    fun checkUpdates(forceOpen: Boolean) {
        scope.launch {
            container.network.updateChecker.checkLatestRelease().onSuccess { result ->
                latestUpdateResult = result
                val dismissed = libraryState.dismissedReleaseTag == result.tagName
                if (forceOpen || (result.isUpdateAvailable && !dismissed)) {
                    showUpdateOverlay = true
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        if (DesktopBuildConfig.ENABLE_SELF_UPDATE) {
            checkUpdates(forceOpen = false)
        }
    }

    KryptonDesktopTheme(
        container = container,
        appPreferences = appPrefs,
        backdrop = backdrop,
        keyboardInputGuard = keyboardGuard,
    ) {
        val isFullscreen = windowState.placement == WindowPlacement.Fullscreen
        val hasMiniPlayer = mpvSnapshot.currentItem != null && !shellController.isPlayerOpen && shellController.reelsPlaylist == null
        val bottomDockClearance = if (hasMiniPlayer) 168.dp else 96.dp

        Column(modifier = Modifier.fillMaxSize()) {
            // Custom 40dp Frameless Windows 11 Liquid Glass Titlebar
            if (!isFullscreen) {
                DesktopFramelessTitleBar(
                    windowState = windowState,
                    activeTitle = if (shellController.isPlayerOpen && mpvSnapshot.currentTitle.isNotBlank()) {
                        prettyMediaTitle(mpvSnapshot.currentTitle)
                    } else {
                        shellController.selectedDestination.label
                    },
                    hasUpdateAvailable = latestUpdateResult?.isUpdateAvailable == true,
                    onOpenVideoFile = {
                        scope.launch {
                            val picked = container.mediaScanner.pickVideoFiles()
                            if (picked.isNotEmpty()) {
                                val mapped = picked.map { container.mediaScanner.fileToVideo(it) }
                                shellController.openPlayerWithVideos(container, mapped, 0)
                            }
                        }
                    },
                    onCheckUpdates = {
                        val cached = latestUpdateResult
                        if (cached != null) {
                            showUpdateOverlay = true
                        } else {
                            checkUpdates(forceOpen = true)
                        }
                    },
                    onMinimize = { windowState.isMinimized = true },
                    onToggleMaximize = {
                        windowState.placement = if (windowState.placement == WindowPlacement.Maximized) {
                            WindowPlacement.Floating
                        } else {
                            WindowPlacement.Maximized
                        }
                    },
                    onClose = onCloseRequested,
                )
            }

            // Main Workspace + Overlays
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                // Content Layer captured inside LayerBackdrop for Dock & MiniPlayer Liquid Glass refraction
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .layerBackdrop(backdrop),
                ) {
                    AnimatedContent(
                        targetState = shellController.selectedDestination,
                        transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(150)) },
                        label = "desktopTabTransition",
                    ) { destination ->
                        when (destination) {
                            DesktopDestination.HOME -> DesktopHomeScreen(
                                bottomContentPadding = bottomDockClearance,
                                onPlayVideos = { list, idx ->
                                    shellController.openPlayerWithVideos(container, list, idx)
                                },
                                onPlayStreamUrl = { url, title ->
                                    shellController.openPlayerWithStream(container, url, title)
                                },
                            )

                            DesktopDestination.EXPLORE -> DesktopExploreScreen(
                                bottomContentPadding = bottomDockClearance,
                                externalTarget = pendingExploreTarget,
                                onConsumeExternalTarget = { pendingExploreTarget = null },
                                onSearchInCloud = { query ->
                                    pendingCloudSearch = query
                                    shellController.selectedDestination = DesktopDestination.CLOUD
                                },
                            )

                            DesktopDestination.CLOUD -> DesktopTelegramCloudScreen(
                                bottomContentPadding = bottomDockClearance,
                                externalSearchQuery = pendingCloudSearch,
                                onConsumeExternalSearch = { pendingCloudSearch = null },
                                onOpenPlayer = { shellController.isPlayerOpen = true },
                                onLaunchReels = { items, startIdx ->
                                    shellController.reelsPlaylist = items to startIdx
                                },
                            )

                            DesktopDestination.SEARCH -> DesktopSearchScreen(
                                bottomContentPadding = bottomDockClearance,
                                onPlayLocalVideos = { list, idx ->
                                    shellController.openPlayerWithVideos(container, list, idx)
                                },
                                onOpenTmdbMedia = { id, isTv ->
                                    pendingExploreTarget = DesktopExploreNavTarget.MediaDetail(id, isTv)
                                    shellController.selectedDestination = DesktopDestination.EXPLORE
                                },
                                onOpenTmdbActor = { personId ->
                                    pendingExploreTarget = DesktopExploreNavTarget.ActorDetail(personId)
                                    shellController.selectedDestination = DesktopDestination.EXPLORE
                                },
                            )

                            DesktopDestination.SETTINGS -> DesktopSettingsScreen(
                                bottomContentPadding = bottomDockClearance,
                                onCheckForUpdates = { checkUpdates(forceOpen = true) },
                            )
                        }
                    }
                }

                // Floating MiniPlayer + Mochi Navigation Dock
                if (!shellController.isPlayerOpen && shellController.reelsPlaylist == null) {
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        if (hasMiniPlayer) {
                            DesktopMiniPlayer(
                                mpvEngine = container.mpvEngine,
                                backdrop = backdrop,
                                onOpenPlayer = { shellController.isPlayerOpen = true },
                            )
                        }
                        MochiFloatingNavDock(
                            selectedDestination = shellController.selectedDestination,
                            onDestinationSelected = { shellController.selectedDestination = it },
                            backdrop = backdrop,
                        )
                    }
                }

                // Reels Overlay
                val activeReels = shellController.reelsPlaylist
                if (activeReels != null) {
                    DesktopReelsOverlay(
                        items = activeReels.first,
                        initialIndex = activeReels.second,
                        onClose = { shellController.reelsPlaylist = null },
                    )
                }

                // Fullscreen / In-Window Player Overlay
                androidx.compose.animation.AnimatedVisibility(
                    visible = shellController.isPlayerOpen,
                    enter = fadeIn(tween(180)),
                    exit = fadeOut(tween(150)),
                ) {
                    DesktopPlayerOverlay(
                        isFullscreen = isFullscreen,
                        showStatsHud = shellController.showStatsHud,
                        showSubtitlePanel = shellController.showSubtitlePanel,
                        onToggleStatsHud = { shellController.showStatsHud = !shellController.showStatsHud },
                        onSetSubtitlePanelVisible = { shellController.showSubtitlePanel = it },
                        onToggleFullscreen = { toggleFullscreen() },
                        onMinimizeToMiniPlayer = {
                            if (isFullscreen) {
                                windowState.placement = preFullscreenPlacement
                            }
                            shellController.isPlayerOpen = false
                        },
                    )
                }

                // Windows Explorer Drag-and-Drop Visual Indicator
                androidx.compose.animation.AnimatedVisibility(
                    visible = shellController.isDragHovering,
                    enter = fadeIn(),
                    exit = fadeOut(),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.72f))
                            .border(2.dp, MochiPalette.AmberLaser, RoundedCornerShape(16.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Surface(
                            shape = RoundedCornerShape(24.dp),
                            color = MochiPalette.SheetBackground,
                            border = BorderStroke(1.dp, MochiPalette.AmberLaser),
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 36.dp, vertical = 28.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(Icons.Rounded.VideoFile, contentDescription = null, tint = MochiPalette.AmberLaser, modifier = Modifier.size(44.dp))
                                Text("Drop Videos, Subtitles, or Folders", style = MaterialTheme.typography.titleLarge, color = Color.White)
                                Text("Videos play instantly • Subtitles attach to active playback", style = MaterialTheme.typography.bodySmall, color = MochiPalette.OnSurfaceVariant)
                            }
                        }
                    }
                }

                // Drag Notice Banner
                shellController.dragNotice?.let { notice ->
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MochiPalette.SheetBackground,
                        border = BorderStroke(1.dp, MochiPalette.AmberLaser.copy(alpha = 0.6f)),
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 12.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(notice, style = MaterialTheme.typography.labelMedium, color = Color.White)
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Dismiss",
                                tint = MochiPalette.OnSurfaceVariant,
                                modifier = Modifier
                                    .size(14.dp)
                                    .pointerHoverIcon(PointerIcon.Hand)
                                    .clickable { shellController.dragNotice = null },
                            )
                        }
                    }
                }
            }
        }
    }

    if (showUpdateOverlay && latestUpdateResult != null) {
        val updateResult = latestUpdateResult!!
        DesktopUpdateOverlay(
            result = updateResult,
            onDismiss = { skipTag ->
                showUpdateOverlay = false
                if (skipTag && updateResult.tagName.isNotBlank()) {
                    scope.launch {
                        container.preferencesStore.setDismissedReleaseTag(updateResult.tagName)
                    }
                }
            },
            onOpenReleaseUrl = { url -> openUrlInBrowser(url) },
        )
    }
}

@Composable
private fun FrameWindowScope.DesktopFramelessTitleBar(
    windowState: WindowState,
    activeTitle: String,
    hasUpdateAvailable: Boolean,
    onOpenVideoFile: () -> Unit,
    onCheckUpdates: () -> Unit,
    onMinimize: () -> Unit,
    onToggleMaximize: () -> Unit,
    onClose: () -> Unit,
) {
    val isMaximized = windowState.placement == WindowPlacement.Maximized

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(40.dp)
            .background(Color(0xFF070709))
            .border(width = 0.5.dp, color = Color.White.copy(alpha = 0.06f)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        WindowDraggableArea(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Image(
                    painter = painterResource(Res.drawable.logo),
                    contentDescription = "Krypton Player",
                    modifier = Modifier
                        .size(20.dp)
                        .clip(RoundedCornerShape(6.dp)),
                )
                Text(
                    text = "Krypton Player",
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                    ),
                    color = Color.White,
                )
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = Color.White.copy(alpha = 0.08f),
                ) {
                    Text(
                        text = "v${DesktopBuildConfig.APP_VERSION_NAME}",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = MochiPalette.OnSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
                Text(
                    text = "• $activeTitle",
                    style = MaterialTheme.typography.bodySmall,
                    color = MochiPalette.OnSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        // Quick Actions + Windows 11 Min / Max / Close Controls
        Row(
            modifier = Modifier.fillMaxHeight(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                onClick = onOpenVideoFile,
                shape = RoundedCornerShape(50),
                color = Color.White.copy(alpha = 0.07f),
                border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.12f)),
                modifier = Modifier
                    .padding(end = 6.dp)
                    .pointerHoverIcon(PointerIcon.Hand),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(Icons.Rounded.VideoFile, contentDescription = null, tint = Color.White, modifier = Modifier.size(13.dp))
                    Text("Open Video", style = MaterialTheme.typography.labelSmall, color = Color.White)
                }
            }

            if (hasUpdateAvailable) {
                Surface(
                    onClick = onCheckUpdates,
                    shape = RoundedCornerShape(50),
                    color = MochiPalette.AmberHalo.copy(alpha = 0.20f),
                    border = BorderStroke(0.8.dp, MochiPalette.AmberLaser.copy(alpha = 0.65f)),
                    modifier = Modifier
                        .padding(end = 8.dp)
                        .pointerHoverIcon(PointerIcon.Hand),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = MochiPalette.AmberLaser, modifier = Modifier.size(13.dp))
                        Text("Update", style = MaterialTheme.typography.labelSmall, color = MochiPalette.AmberLaser)
                    }
                }
            } else {
                TitleBarCaptionButton(
                    icon = Icons.Rounded.SystemUpdate,
                    contentDescription = "Check Updates",
                    hoverColor = Color.White.copy(alpha = 0.10f),
                    onClick = onCheckUpdates,
                )
            }

            TitleBarCaptionButton(
                icon = Icons.Rounded.Minimize,
                contentDescription = "Minimize",
                hoverColor = Color.White.copy(alpha = 0.10f),
                onClick = onMinimize,
            )
            TitleBarCaptionButton(
                icon = if (isMaximized) Icons.Rounded.FilterNone else Icons.Rounded.CropSquare,
                contentDescription = if (isMaximized) "Restore" else "Maximize",
                hoverColor = Color.White.copy(alpha = 0.10f),
                onClick = onToggleMaximize,
            )
            TitleBarCaptionButton(
                icon = Icons.Rounded.Close,
                contentDescription = "Close",
                hoverColor = Color(0xFFC42B1C),
                onClick = onClose,
            )
        }
    }
}

@Composable
private fun TitleBarCaptionButton(
    icon: ImageVector,
    contentDescription: String,
    hoverColor: Color,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()

    Box(
        modifier = Modifier
            .width(46.dp)
            .fillMaxHeight()
            .background(if (isHovered) hoverColor else Color.Transparent)
            .hoverable(interactionSource)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = Color.White.copy(alpha = if (isHovered) 1f else 0.78f),
            modifier = Modifier.size(16.dp),
        )
    }
}
