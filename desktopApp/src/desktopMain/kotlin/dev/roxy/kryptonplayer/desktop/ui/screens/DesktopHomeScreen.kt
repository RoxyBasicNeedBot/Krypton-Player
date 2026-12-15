package dev.roxy.kryptonplayer.desktop.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import dev.roxy.kryptonplayer.core.model.Folder
import dev.roxy.kryptonplayer.core.model.MediaLayoutMode
import dev.roxy.kryptonplayer.core.model.MediaViewMode
import dev.roxy.kryptonplayer.core.model.Sort
import dev.roxy.kryptonplayer.core.model.Video
import dev.roxy.kryptonplayer.desktop.core.DesktopMediaItem
import dev.roxy.kryptonplayer.desktop.resources.Res
import dev.roxy.kryptonplayer.desktop.resources.auth_welcome_banner
import dev.roxy.kryptonplayer.desktop.resources.ic_continue_play
import dev.roxy.kryptonplayer.desktop.resources.ic_network_stream
import dev.roxy.kryptonplayer.desktop.resources.ic_play
import dev.roxy.kryptonplayer.desktop.ui.DesktopGlassCard
import dev.roxy.kryptonplayer.desktop.ui.DesktopLottieSticker
import dev.roxy.kryptonplayer.desktop.ui.LocalDesktopContainer
import dev.roxy.kryptonplayer.desktop.ui.MochiPalette
import dev.roxy.kryptonplayer.desktop.ui.MochiPillButton
import dev.roxy.kryptonplayer.desktop.ui.desktopInputGuard
import dev.roxy.kryptonplayer.desktop.ui.formatDurationMs
import dev.roxy.kryptonplayer.desktop.ui.prettyMediaTitle
import java.io.File
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource

@Composable
fun DesktopHomeScreen(
    bottomContentPadding: androidx.compose.ui.unit.Dp,
    onPlayVideos: (videos: List<Video>, startIndex: Int) -> Unit,
    onPlayStreamUrl: (url: String, title: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val container = LocalDesktopContainer.current
    val scope = rememberCoroutineScope()
    val videos by container.mediaScanner.videos.collectAsState()
    val folders by container.mediaScanner.folders.collectAsState()
    val isScanning by container.mediaScanner.isScanning.collectAsState()
    val appPrefs by container.preferencesStore.appPreferences.collectAsState()
    val libraryState by container.preferencesStore.libraryState.collectAsState()

    var selectedFolderPath by rememberSaveable { mutableStateOf<String?>(null) }
    var showStreamDialog by remember { mutableStateOf(false) }
    var sortMenuExpanded by remember { mutableStateOf(false) }

    val selectedFolder = remember(folders, selectedFolderPath) {
        selectedFolderPath?.let { path -> folders.firstOrNull { it.path == path } }
    }

    val continueVideo = remember(videos, libraryState.watchHistory) {
        val lastWatchedKey = libraryState.watchHistory.entries
            .filter { it.value > 0L }
            .lastOrNull()?.key
        videos.firstOrNull { it.uriString == lastWatchedKey || it.path == lastWatchedKey }
            ?: videos.firstOrNull()
    }

    val displayedVideos = remember(videos, selectedFolder, appPrefs.mediaViewMode) {
        when {
            selectedFolder != null -> selectedFolder.mediaList
            appPrefs.mediaViewMode == MediaViewMode.VIDEOS -> videos
            else -> videos
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MochiPalette.PitchBlack)
            .padding(horizontal = 24.dp),
    ) {
        Spacer(modifier = Modifier.height(12.dp))

        // Top Mochi Hero Carousel
        if (selectedFolder == null) {
            MochiDesktopHeroCarousel(
                videos = videos,
                continueVideo = continueVideo,
                watchHistory = libraryState.watchHistory,
                onResumeVideo = { vid ->
                    val idx = videos.indexOfFirst { it.path == vid.path }.coerceAtLeast(0)
                    onPlayVideos(videos, idx)
                },
                onShufflePlay = {
                    if (videos.isNotEmpty()) {
                        onPlayVideos(videos.shuffled(), 0)
                    }
                },
                onStreamUrlClick = { showStreamDialog = true },
                onOpenFileClick = {
                    scope.launch {
                        val picked = container.mediaScanner.pickVideoFiles()
                        if (picked.isNotEmpty()) {
                            val items = picked.map { file ->
                                val v = container.mediaScanner.fileToVideo(file)
                                val subs = container.mediaScanner.findCompanionSubtitles(file).map { it.absolutePath }
                                DesktopMediaItem(
                                    mediaId = v.uriString,
                                    uri = v.uriString,
                                    title = v.displayName,
                                    externalSubtitles = subs,
                                )
                            }
                            container.mpvEngine.setPlaylist(items, startIndex = 0, playWhenReady = true)
                            onPlayVideos(picked.map { container.mediaScanner.fileToVideo(it) }, 0)
                        }
                    }
                },
            )
            Spacer(modifier = Modifier.height(14.dp))
        }

        // Quick Action & View Control Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (selectedFolder != null) {
                MochiPillButton(
                    text = "All Folders",
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    onClick = { selectedFolderPath = null },
                )
                Text(
                    text = "/ ${selectedFolder.name}",
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 6.dp),
                )
            } else {
                MochiPillButton(
                    text = "Open Video File",
                    icon = Icons.Rounded.VideoFile,
                    onClick = {
                        scope.launch {
                            val picked = container.mediaScanner.pickVideoFiles()
                            if (picked.isNotEmpty()) {
                                val mapped = picked.map { container.mediaScanner.fileToVideo(it) }
                                onPlayVideos(mapped, 0)
                            }
                        }
                    },
                )
                MochiPillButton(
                    text = "Add Folder",
                    icon = Icons.Rounded.CreateNewFolder,
                    onClick = {
                        scope.launch {
                            val dir = container.mediaScanner.pickFolder()
                            if (dir != null) {
                                container.preferencesStore.addCustomFolder(dir.absolutePath)
                                container.mediaScanner.refreshAsync()
                            }
                        }
                    },
                )
                MochiPillButton(
                    text = "Stream URL",
                    icon = Icons.Rounded.Link,
                    onClick = { showStreamDialog = true },
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            // Videos | Folders Toggle
            if (selectedFolder == null) {
                val isVideosMode = appPrefs.mediaViewMode == MediaViewMode.VIDEOS
                MochiPillButton(
                    text = "Videos (${videos.size})",
                    selected = isVideosMode,
                    onClick = {
                        scope.launch {
                            container.preferencesStore.updateAppPreferences {
                                it.copy(mediaViewMode = MediaViewMode.VIDEOS)
                            }
                        }
                    },
                )
                MochiPillButton(
                    text = "Folders (${folders.size})",
                    selected = !isVideosMode,
                    onClick = {
                        scope.launch {
                            container.preferencesStore.updateAppPreferences {
                                it.copy(mediaViewMode = MediaViewMode.FOLDERS)
                            }
                        }
                    },
                )
            }

            // Grid | List Toggle
            val isGrid = appPrefs.mediaLayoutMode == MediaLayoutMode.GRID
            MochiPillButton(
                text = if (isGrid) "Grid" else "List",
                icon = if (isGrid) Icons.Rounded.GridView else Icons.AutoMirrored.Rounded.ViewList,
                onClick = {
                    scope.launch {
                        container.preferencesStore.updateAppPreferences {
                            it.copy(
                                mediaLayoutMode = if (isGrid) MediaLayoutMode.LIST else MediaLayoutMode.GRID,
                            )
                        }
                    }
                },
            )

            // Sort Chip + Dropdown
            Box {
                MochiPillButton(
                    text = "Sort: ${appPrefs.sortBy.name.lowercase(Locale.ROOT).replaceFirstChar { it.uppercase() }}",
                    icon = Icons.AutoMirrored.Rounded.Sort,
                    onClick = { sortMenuExpanded = true },
                )
                DropdownMenu(
                    expanded = sortMenuExpanded,
                    onDismissRequest = { sortMenuExpanded = false },
                    modifier = Modifier.background(MochiPalette.ContainerHigh),
                ) {
                    listOf(Sort.By.TITLE, Sort.By.LENGTH, Sort.By.SIZE, Sort.By.DATE).forEach { sortKey ->
                        val active = appPrefs.sortBy == sortKey
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = if (active) {
                                        "${sortKey.name} (${appPrefs.sortOrder.name})"
                                    } else {
                                        sortKey.name
                                    },
                                    color = if (active) Color.White else MochiPalette.OnSurfaceVariant,
                                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                )
                            },
                            onClick = {
                                sortMenuExpanded = false
                                scope.launch {
                                    container.preferencesStore.updateAppPreferences { prefs ->
                                        val nextOrder = if (prefs.sortBy == sortKey) {
                                            if (prefs.sortOrder == Sort.Order.ASCENDING) {
                                                Sort.Order.DESCENDING
                                            } else {
                                                Sort.Order.ASCENDING
                                            }
                                        } else {
                                            Sort.Order.ASCENDING
                                        }
                                        prefs.copy(sortBy = sortKey, sortOrder = nextOrder)
                                    }
                                    container.mediaScanner.refreshAsync()
                                }
                            },
                        )
                    }
                }
            }

            // Refresh Scan Button
            Surface(
                onClick = { container.mediaScanner.refreshAsync() },
                shape = CircleShape,
                color = MochiPalette.ContainerHigh,
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)),
                modifier = Modifier
                    .size(36.dp)
                    .pointerHoverIcon(PointerIcon.Hand),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (isScanning) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = Color.White,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Refresh Library",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Main Content Area: Folders OR Videos Grid / List
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            val showingFolders = selectedFolder == null && appPrefs.mediaViewMode != MediaViewMode.VIDEOS
            val isEmpty = if (showingFolders) folders.isEmpty() else displayedVideos.isEmpty()

            if (isEmpty && !isScanning) {
                HomeEmptyLibraryView(
                    onOpenVideoFile = {
                        scope.launch {
                            val picked = container.mediaScanner.pickVideoFiles()
                            if (picked.isNotEmpty()) {
                                onPlayVideos(picked.map { container.mediaScanner.fileToVideo(it) }, 0)
                            }
                        }
                    },
                    onAddFolder = {
                        scope.launch {
                            val dir = container.mediaScanner.pickFolder()
                            if (dir != null) {
                                container.preferencesStore.addCustomFolder(dir.absolutePath)
                                container.mediaScanner.refreshAsync()
                            }
                        }
                    },
                )
            } else if (showingFolders) {
                if (appPrefs.mediaLayoutMode == MediaLayoutMode.GRID) {
                    val gridState = rememberLazyGridState()
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 220.dp),
                        state = gridState,
                        modifier = Modifier.fillMaxSize().padding(end = 10.dp),
                        contentPadding = PaddingValues(bottom = bottomContentPadding),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        itemsIndexed(folders, key = { _, f -> f.path }) { _, folder ->
                            DesktopFolderGridCard(
                                folder = folder,
                                onClick = { selectedFolderPath = folder.path },
                            )
                        }
                    }
                    VerticalScrollbar(
                        adapter = rememberScrollbarAdapter(gridState),
                        modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
                    )
                } else {
                    val listState = rememberLazyListState()
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize().padding(end = 10.dp),
                        contentPadding = PaddingValues(bottom = bottomContentPadding),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        itemsIndexed(folders, key = { _, f -> f.path }) { _, folder ->
                            DesktopFolderListRow(
                                folder = folder,
                                onClick = { selectedFolderPath = folder.path },
                            )
                        }
                    }
                    VerticalScrollbar(
                        adapter = rememberScrollbarAdapter(listState),
                        modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
                    )
                }
            } else {
                if (appPrefs.mediaLayoutMode == MediaLayoutMode.GRID) {
                    val gridState = rememberLazyGridState()
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 220.dp),
                        state = gridState,
                        modifier = Modifier.fillMaxSize().padding(end = 10.dp),
                        contentPadding = PaddingValues(bottom = bottomContentPadding),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        itemsIndexed(displayedVideos, key = { _, v -> v.path }) { index, video ->
                            val savedPos = libraryState.watchHistory[video.uriString]
                                ?: libraryState.watchHistory[video.path]
                                ?: video.playbackPosition
                            DesktopVideoGridCard(
                                video = video,
                                savedPositionMs = savedPos,
                                showExtension = appPrefs.showExtensionField,
                                showSize = appPrefs.showSizeField,
                                onClick = { onPlayVideos(displayedVideos, index) },
                            )
                        }
                    }
                    VerticalScrollbar(
                        adapter = rememberScrollbarAdapter(gridState),
                        modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
                    )
                } else {
                    val listState = rememberLazyListState()
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize().padding(end = 10.dp),
                        contentPadding = PaddingValues(bottom = bottomContentPadding),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        itemsIndexed(displayedVideos, key = { _, v -> v.path }) { index, video ->
                            val savedPos = libraryState.watchHistory[video.uriString]
                                ?: libraryState.watchHistory[video.path]
                                ?: video.playbackPosition
                            DesktopVideoListRow(
                                video = video,
                                savedPositionMs = savedPos,
                                onClick = { onPlayVideos(displayedVideos, index) },
                            )
                        }
                    }
                    VerticalScrollbar(
                        adapter = rememberScrollbarAdapter(listState),
                        modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
                    )
                }
            }
        }
    }

    if (showStreamDialog) {
        StreamUrlDialog(
            onDismiss = { showStreamDialog = false },
            onStream = { url, title ->
                showStreamDialog = false
                onPlayStreamUrl(url, title)
            },
        )
    }
}

@Composable
private fun MochiDesktopHeroCarousel(
    videos: List<Video>,
    continueVideo: Video?,
    watchHistory: Map<String, Long>,
    onResumeVideo: (Video) -> Unit,
    onShufflePlay: () -> Unit,
    onStreamUrlClick: () -> Unit,
    onOpenFileClick: () -> Unit,
) {
    val pagerState = rememberPagerState(pageCount = { 3 })
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        while (true) {
            delay(6000L)
            if (!pagerState.isScrollInProgress) {
                val next = (pagerState.currentPage + 1) % 3
                pagerState.animateScrollToPage(next)
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(176.dp)
            .clip(RoundedCornerShape(22.dp))
            .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(22.dp)),
    ) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
        ) { page ->
            when (page) {
                0 -> {
                    // Continue Watching Card
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.horizontalGradient(
                                    colors = listOf(Color(0xFF141722), Color(0xFF0A0B0F)),
                                ),
                            ),
                    ) {
                        if (continueVideo?.artworkUri != null) {
                            AsyncImage(
                                model = continueVideo.artworkUri,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.horizontalGradient(
                                            colors = listOf(
                                                Color(0xF00B0B0D),
                                                Color(0xBB0B0B0D),
                                                Color(0x660B0B0D),
                                            ),
                                        ),
                                    ),
                            )
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 24.dp, vertical = 18.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = if (continueVideo != null) "CONTINUE WATCHING" else "LOCAL MEDIA VAULT",
                                    style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.2.sp),
                                    color = MochiPalette.AmberLaser,
                                )
                                Text(
                                    text = continueVideo?.let { prettyMediaTitle(it.displayName) }
                                        ?: "Ready for Hardware-Accelerated Playback",
                                    style = MaterialTheme.typography.headlineSmall.copy(fontSize = 22.sp),
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                val resumePos = continueVideo?.let {
                                    watchHistory[it.uriString] ?: watchHistory[it.path] ?: 0L
                                } ?: 0L
                                Text(
                                    text = when {
                                        continueVideo != null && resumePos > 0L ->
                                            "Resume from ${formatDurationMs(resumePos)} • ${continueVideo.formattedFileSize}"
                                        continueVideo != null ->
                                            "${continueVideo.formattedFileSize} • ${continueVideo.format?.uppercase(Locale.ROOT) ?: "VIDEO"}"
                                        else ->
                                            "Drop any MP4, MKV, or folder straight onto the window"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MochiPalette.OnSurfaceVariant,
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Button(
                                    onClick = {
                                        if (continueVideo != null) {
                                            onResumeVideo(continueVideo)
                                        } else {
                                            onOpenFileClick()
                                        }
                                    },
                                    shape = RoundedCornerShape(50),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = Color.White,
                                        contentColor = Color(0xFF0D0D10),
                                    ),
                                    modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                                ) {
                                    Icon(
                                        painter = painterResource(Res.drawable.ic_continue_play),
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = if (continueVideo != null) "Resume Now" else "Open Video File",
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.width(16.dp))
                            Box(
                                modifier = Modifier
                                    .size(96.dp)
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(Color.White.copy(alpha = 0.05f))
                                    .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(18.dp)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    painter = painterResource(Res.drawable.ic_play),
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(36.dp),
                                )
                            }
                        }
                    }
                }

                1 -> {
                    // Random Shuffle Card
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.horizontalGradient(
                                    colors = listOf(Color(0xFF1A1324), Color(0xFF0B0B0D)),
                                ),
                            )
                            .padding(horizontal = 24.dp, vertical = 18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = "RANDOM SHUFFLE REEL",
                                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.2.sp),
                                color = Color(0xFFE879F9),
                            )
                            Text(
                                text = "Surprise Cinema From Your Library",
                                style = MaterialTheme.typography.headlineSmall.copy(fontSize = 22.sp),
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${videos.size} indexed local videos ready with Anime4K upscaling",
                                style = MaterialTheme.typography.bodySmall,
                                color = MochiPalette.OnSurfaceVariant,
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Button(
                                onClick = onShufflePlay,
                                enabled = videos.isNotEmpty(),
                                shape = RoundedCornerShape(50),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color.White,
                                    contentColor = Color(0xFF0D0D10),
                                ),
                                modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                            ) {
                                Icon(Icons.Rounded.Shuffle, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Shuffle Play", fontWeight = FontWeight.SemiBold)
                            }
                        }
                        DesktopLottieSticker(
                            assetName = "anim_duck_boost.json",
                            size = 110.dp,
                        )
                    }
                }

                else -> {
                    // Network / Cloud Stream Banner
                    Box(modifier = Modifier.fillMaxSize()) {
                        Image(
                            painter = painterResource(Res.drawable.auth_welcome_banner),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.horizontalGradient(
                                        colors = listOf(Color(0xEE0B0B0D), Color(0xBB0B0B0D), Color(0x550B0B0D)),
                                    ),
                                ),
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 24.dp, vertical = 18.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = "NETWORK & CLOUD STREAM",
                                    style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.2.sp),
                                    color = Color(0xFF38BDF8),
                                )
                                Text(
                                    text = "Direct URL, TDLib & Sync Streaming",
                                    style = MaterialTheme.typography.headlineSmall.copy(fontSize = 22.sp),
                                    color = Color.White,
                                )
                                Text(
                                    text = "Paste any direct stream URL, HLS playlist, or Telegram link",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MochiPalette.OnSurfaceVariant,
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Button(
                                    onClick = onStreamUrlClick,
                                    shape = RoundedCornerShape(50),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = Color.White,
                                        contentColor = Color(0xFF0D0D10),
                                    ),
                                    modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                                ) {
                                    Icon(
                                        painter = painterResource(Res.drawable.ic_network_stream),
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Open Network Stream", fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Prev / Next Arrows + Dots
        Row(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            repeat(3) { idx ->
                val active = pagerState.currentPage == idx
                Box(
                    modifier = Modifier
                        .height(6.dp)
                        .width(if (active) 20.dp else 6.dp)
                        .clip(CircleShape)
                        .background(if (active) Color.White else Color.White.copy(alpha = 0.3f))
                        .pointerHoverIcon(PointerIcon.Hand)
                        .clickable {
                            scope.launch { pagerState.animateScrollToPage(idx) }
                        },
                )
            }
            Spacer(modifier = Modifier.width(4.dp))
            IconButton(
                onClick = {
                    scope.launch {
                        pagerState.animateScrollToPage((pagerState.currentPage + 2) % 3)
                    }
                },
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.55f))
                    .pointerHoverIcon(PointerIcon.Hand),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                    contentDescription = "Previous Banner",
                    tint = Color.White,
                    modifier = Modifier.size(18.dp),
                )
            }
            IconButton(
                onClick = {
                    scope.launch {
                        pagerState.animateScrollToPage((pagerState.currentPage + 1) % 3)
                    }
                },
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.55f))
                    .pointerHoverIcon(PointerIcon.Hand),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = "Next Banner",
                    tint = Color.White,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun DesktopFolderGridCard(
    folder: Folder,
    onClick: () -> Unit,
) {
    DesktopGlassCard(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MochiPalette.ContainerHighest),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Folder,
                        contentDescription = null,
                        tint = MochiPalette.AmberLaser,
                        modifier = Modifier.size(24.dp),
                    )
                }
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MochiPalette.ContainerHigh,
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
                ) {
                    Text(
                        text = "${folder.mediaList.size} videos",
                        style = MaterialTheme.typography.labelSmall,
                        color = MochiPalette.OnSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = folder.name,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = folder.formattedMediaSize.ifBlank { "Local Folder" },
                style = MaterialTheme.typography.bodySmall,
                color = MochiPalette.OnSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun DesktopFolderListRow(
    folder: Folder,
    onClick: () -> Unit,
) {
    DesktopGlassCard(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.FolderOpen,
                contentDescription = null,
                tint = MochiPalette.AmberLaser,
                modifier = Modifier.size(24.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = folder.name,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = folder.path,
                    style = MaterialTheme.typography.bodySmall,
                    color = MochiPalette.OnSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = "${folder.mediaList.size} items • ${folder.formattedMediaSize}",
                style = MaterialTheme.typography.labelSmall,
                color = MochiPalette.OnSurfaceVariant,
            )
        }
    }
}

@Composable
private fun DesktopVideoGridCard(
    video: Video,
    savedPositionMs: Long,
    showExtension: Boolean,
    showSize: Boolean,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()

    DesktopGlassCard(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .hoverable(interactionSource),
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .background(Color(0xFF0A0B0E)),
            ) {
                if (!video.artworkUri.isNullOrBlank()) {
                    AsyncImage(
                        model = video.artworkUri,
                        contentDescription = video.displayName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.linearGradient(
                                    listOf(Color(0xFF181A24), Color(0xFF0C0D12)),
                                ),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Movie,
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.24f),
                            modifier = Modifier.size(34.dp),
                        )
                    }
                }

                // Format / Duration pills
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    val ext = video.format?.uppercase(Locale.ROOT)
                    if (showExtension || !ext.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = Color.Black.copy(alpha = 0.70f),
                        ) {
                            Text(
                                text = ext ?: "VIDEO",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }
                }

                if (video.formattedDuration.isNotBlank() || savedPositionMs > 0L) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = Color.Black.copy(alpha = 0.72f),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(8.dp),
                    ) {
                        Text(
                            text = if (video.formattedDuration.isNotBlank()) {
                                video.formattedDuration
                            } else {
                                "Resume ${formatDurationMs(savedPositionMs)}"
                            },
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = if (savedPositionMs > 0L) MochiPalette.AmberLaser else Color.White,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }

                // Hover Play Overlay
                androidx.compose.animation.AnimatedVisibility(
                    visible = isHovered,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier.align(Alignment.Center),
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.72f))
                            .border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = "Play",
                            tint = Color.White,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }

                if (savedPositionMs > 0L) {
                    val fraction = if (video.duration > 0L) {
                        (savedPositionMs.toFloat() / video.duration.toFloat()).coerceIn(0.05f, 1f)
                    } else {
                        0.28f
                    }
                    LinearProgressIndicator(
                        progress = { fraction },
                        color = MochiPalette.AmberLaser,
                        trackColor = Color.White.copy(alpha = 0.16f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.5.dp)
                            .align(Alignment.BottomCenter),
                    )
                }
            }

            Column(modifier = Modifier.padding(12.dp)) {
                Text(
                    text = prettyMediaTitle(video.displayName),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(3.dp))
                val meta = buildList {
                    if (showSize || video.formattedFileSize.isNotBlank()) {
                        add(video.formattedFileSize)
                    }
                    video.format?.uppercase(Locale.ROOT)?.let { add(it) }
                }.joinToString(" • ")
                Text(
                    text = meta.ifBlank { File(video.parentPath).name },
                    style = MaterialTheme.typography.bodySmall,
                    color = MochiPalette.OnSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun DesktopVideoListRow(
    video: Video,
    savedPositionMs: Long,
    onClick: () -> Unit,
) {
    DesktopGlassCard(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(width = 76.dp, height = 44.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MochiPalette.ContainerHighest),
                contentAlignment = Alignment.Center,
            ) {
                if (!video.artworkUri.isNullOrBlank()) {
                    AsyncImage(
                        model = video.artworkUri,
                        contentDescription = video.displayName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Movie,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.55f),
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = prettyMediaTitle(video.displayName),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val info = buildString {
                    append(video.formattedFileSize)
                    video.format?.let { append(" • ${it.uppercase(Locale.ROOT)}") }
                    if (savedPositionMs > 0L) {
                        append(" • Resume ${formatDurationMs(savedPositionMs)}")
                    }
                }
                Text(
                    text = info,
                    style = MaterialTheme.typography.bodySmall,
                    color = MochiPalette.OnSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Icon(
                imageVector = Icons.Rounded.PlayArrow,
                contentDescription = "Play",
                tint = Color.White,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun HomeEmptyLibraryView(
    onOpenVideoFile: () -> Unit,
    onAddFolder: () -> Unit,
) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(32.dp),
        ) {
            DesktopLottieSticker(assetName = "anim_duck_empty.json", size = 120.dp)
            Text(
                text = "No Videos Indexed Yet",
                style = MaterialTheme.typography.titleLarge,
                color = Color.White,
            )
            Text(
                text = "Add a Windows folder, drop videos directly onto this window, or open any media file.",
                style = MaterialTheme.typography.bodyMedium,
                color = MochiPalette.OnSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = onOpenVideoFile,
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.White,
                        contentColor = Color(0xFF0D0D10),
                    ),
                    modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                ) {
                    Icon(Icons.Rounded.VideoFile, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Open Video File", fontWeight = FontWeight.SemiBold)
                }
                OutlinedButton(
                    onClick = onAddFolder,
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
                    modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp), tint = Color.White)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Add Folder", color = Color.White)
                }
            }
        }
    }
}

@Composable
private fun StreamUrlDialog(
    onDismiss: () -> Unit,
    onStream: (url: String, title: String) -> Unit,
) {
    var urlInput by remember { mutableStateOf("") }
    var titleInput by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MochiPalette.SheetBackground,
        shape = RoundedCornerShape(24.dp),
        title = { Text("Stream Network / TDLib URL", color = Color.White) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Paste an HTTP/HTTPS stream, HLS `.m3u8`, or `tdlib://` URI to play directly inside Krypton Player.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MochiPalette.OnSurfaceVariant,
                )
                OutlinedTextField(
                    value = urlInput,
                    onValueChange = { urlInput = it },
                    label = { Text("Media URL") },
                    placeholder = { Text("https://... or tdlib://...") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .desktopInputGuard(),
                )
                OutlinedTextField(
                    value = titleInput,
                    onValueChange = { titleInput = it },
                    label = { Text("Custom Title (optional)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .desktopInputGuard(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val trimmed = urlInput.trim()
                    if (trimmed.isNotEmpty()) {
                        onStream(trimmed, titleInput.trim())
                    }
                },
                enabled = urlInput.trim().isNotEmpty(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color.White,
                    contentColor = Color(0xFF0D0D10),
                ),
            ) {
                Text("Play Stream", fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = MochiPalette.OnSurfaceVariant)
            }
        },
    )
}
