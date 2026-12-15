package dev.roxy.kryptonplayer.desktop.ui.screens

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import coil3.compose.AsyncImage
import dev.roxy.kryptonplayer.core.model.TelegramAccount
import dev.roxy.kryptonplayer.desktop.core.AddChannelRequest
import dev.roxy.kryptonplayer.desktop.core.ChannelPostDto
import dev.roxy.kryptonplayer.desktop.core.ChannelResponse
import dev.roxy.kryptonplayer.desktop.core.CreateShareRequest
import dev.roxy.kryptonplayer.desktop.core.CreateSyncRoomRequest
import dev.roxy.kryptonplayer.desktop.core.DesktopMediaItem
import dev.roxy.kryptonplayer.desktop.core.DesktopNetworkConfig
import dev.roxy.kryptonplayer.desktop.core.DesktopTdlibController
import dev.roxy.kryptonplayer.desktop.core.TdlibDiagnosticsSnapshot
import dev.roxy.kryptonplayer.desktop.core.TelegramVideoDto
import dev.roxy.kryptonplayer.desktop.core.WatchLaterEntry
import dev.roxy.kryptonplayer.desktop.resources.Res
import dev.roxy.kryptonplayer.desktop.resources.ic_pause
import dev.roxy.kryptonplayer.desktop.resources.ic_play
import dev.roxy.kryptonplayer.desktop.resources.ic_reel
import dev.roxy.kryptonplayer.desktop.resources.ic_telegram_cloud
import dev.roxy.kryptonplayer.desktop.resources.ic_telegram_monochrome
import dev.roxy.kryptonplayer.desktop.resources.ic_telegram_nav_refresh
import dev.roxy.kryptonplayer.desktop.resources.ic_telegram_nav_search
import dev.roxy.kryptonplayer.desktop.resources.ic_volume
import dev.roxy.kryptonplayer.desktop.resources.ic_mute
import dev.roxy.kryptonplayer.desktop.ui.AnimatedHeaderBadge
import dev.roxy.kryptonplayer.desktop.ui.DesktopGlassCard
import dev.roxy.kryptonplayer.desktop.ui.DesktopLottieSticker
import dev.roxy.kryptonplayer.desktop.ui.LocalBackdrop
import dev.roxy.kryptonplayer.desktop.ui.LocalDesktopContainer
import dev.roxy.kryptonplayer.desktop.ui.MochiPalette
import dev.roxy.kryptonplayer.desktop.ui.MochiPillButton
import dev.roxy.kryptonplayer.desktop.ui.copyTextToClipboard
import dev.roxy.kryptonplayer.desktop.ui.decodeBase64ImageBitmap
import dev.roxy.kryptonplayer.desktop.ui.desktopInputGuard
import dev.roxy.kryptonplayer.desktop.ui.desktopLiquidGlass
import dev.roxy.kryptonplayer.desktop.ui.formatBytesCompact
import dev.roxy.kryptonplayer.desktop.ui.formatDurationMs
import dev.roxy.kryptonplayer.desktop.ui.openUrlInBrowser
import dev.roxy.kryptonplayer.desktop.ui.prettyMediaTitle
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource

private enum class CloudSubTab(val label: String) {
    MY_CLOUD("My Cloud"),
    CHANNELS("Channels"),
    LIBRARY("Library"),
}

private enum class CloudFilter { ALL, WATCH_LATER, LIKED }

@Composable
fun DesktopTelegramCloudScreen(
    bottomContentPadding: Dp,
    externalSearchQuery: String? = null,
    onConsumeExternalSearch: () -> Unit = {},
    onOpenPlayer: () -> Unit,
    onLaunchReels: (items: List<DesktopMediaItem>, startIndex: Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val container = LocalDesktopContainer.current
    val scope = rememberCoroutineScope()
    val playerPrefs by container.preferencesStore.playerPreferences.collectAsState()
    val libraryState by container.preferencesStore.libraryState.collectAsState()
    val tdlibAuth by container.tdlibController.authState.collectAsState()
    val tdlibDiag by container.tdlibController.diagnostics.collectAsState()

    var selectedTab by rememberSaveable { mutableStateOf(CloudSubTab.MY_CLOUD) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var cloudFilter by rememberSaveable { mutableStateOf(CloudFilter.ALL) }
    var sortNewest by rememberSaveable { mutableStateOf(true) }

    var cloudVideos by remember { mutableStateOf<List<TelegramVideoDto>>(emptyList()) }
    var channels by remember { mutableStateOf<List<ChannelResponse>>(emptyList()) }
    var selectedChannel by remember { mutableStateOf<ChannelResponse?>(null) }
    var channelPosts by remember { mutableStateOf<List<ChannelPostDto>>(emptyList()) }
    var channelFallbackVideos by remember { mutableStateOf<List<TelegramVideoDto>>(emptyList()) }

    var isLoadingCloud by remember { mutableStateOf(false) }
    var isLoadingChannels by remember { mutableStateOf(false) }
    var cloudError by remember { mutableStateOf<String?>(null) }
    var statusBanner by remember { mutableStateOf<String?>(null) }

    var showDiagnosticsDialog by remember { mutableStateOf(false) }
    var showAddChannelDialog by remember { mutableStateOf(false) }
    var showWatchPartyDialog by remember { mutableStateOf(false) }
    var activeShareUrl by remember { mutableStateOf<String?>(null) }
    var activeSyncRoomCode by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(externalSearchQuery) {
        if (!externalSearchQuery.isNullOrBlank()) {
            searchQuery = externalSearchQuery
            selectedTab = CloudSubTab.MY_CLOUD
            onConsumeExternalSearch()
        }
    }

    fun buildPlayableUri(
        fileId: String,
        fileName: String,
        chatId: Long? = null,
        messageId: Long? = null,
        size: Long = 0L,
        channelUsername: String? = null,
    ): String {
        val token = playerPrefs.telegramToken
        val fallbackHttp = DesktopNetworkConfig.streamUrl(fileId, token)
        val encodedFallback = URLEncoder.encode(fallbackHttp, StandardCharsets.UTF_8.name())
        val encodedName = URLEncoder.encode(fileName.ifBlank { "video.mp4" }, StandardCharsets.UTF_8.name())
        val base = buildString {
            append("tdlib://stream?fileId=").append(URLEncoder.encode(fileId, StandardCharsets.UTF_8.name()))
            append("&fileName=").append(encodedName)
            if (chatId != null && chatId != 0L) append("&chatId=").append(chatId)
            if (messageId != null && messageId != 0L) append("&messageId=").append(messageId)
            if (size > 0L) append("&size=").append(size)
            if (!channelUsername.isNullOrBlank()) {
                append("&username=").append(URLEncoder.encode(channelUsername, StandardCharsets.UTF_8.name()))
            }
            append("&fallback=").append(encodedFallback)
        }
        return container.streamingProxy.registerStream(base)
    }

    fun dtoToMediaItem(dto: TelegramVideoDto, channelUsername: String? = null): DesktopMediaItem? {
        val fId = dto.fileId?.takeIf { it.isNotBlank() } ?: return null
        val name = dto.fileName?.takeIf { it.isNotBlank() } ?: "Telegram Video"
        val streamUri = buildPlayableUri(
            fileId = fId,
            fileName = name,
            chatId = dto.chatId ?: dto.channelId,
            messageId = dto.messageId,
            size = dto.fileSize ?: 0L,
            channelUsername = channelUsername,
        )
        return DesktopMediaItem(
            mediaId = fId,
            uri = streamUri,
            title = prettyMediaTitle(name),
            durationMs = ((dto.duration ?: 0.0) * 1000.0).toLong(),
        )
    }

    fun refreshCloudData() {
        val token = playerPrefs.telegramToken
        if (token.isBlank()) return
        scope.launch {
            isLoadingCloud = true
            cloudError = null
            runCatching {
                val resp = container.network.telegramApi.getVideos(token)
                cloudVideos = resp.videos
            }.onFailure { err ->
                cloudError = err.message ?: "Unable to fetch Telegram Cloud library"
            }
            isLoadingCloud = false

            runCatching {
                val chResp = container.network.telegramApi.getChannels(token)
                channels = chResp.channels
                chResp.channels.forEach { ch ->
                    ch.channel_username?.takeIf { it.isNotBlank() }?.let { uname ->
                        container.tdlibController.registerChannelUsername(ch.channel_id, uname)
                    }
                }
            }
        }
    }

    fun loadChannelFeed(ch: ChannelResponse) {
        val token = playerPrefs.telegramToken
        if (token.isBlank()) return
        selectedChannel = ch
        ch.channel_username?.takeIf { it.isNotBlank() }?.let { uname ->
            container.tdlibController.registerChannelUsername(ch.channel_id, uname)
        }
        scope.launch {
            isLoadingChannels = true
            channelPosts = emptyList()
            channelFallbackVideos = emptyList()
            runCatching {
                channelPosts = container.network.telegramApi.getChannelPosts(ch.channel_id, token).posts
            }
            if (channelPosts.isEmpty()) {
                runCatching {
                    channelFallbackVideos = container.network.telegramApi.getChannelVideos(ch.channel_id, token).videos
                }
            }
            isLoadingChannels = false
        }
    }

    LaunchedEffect(playerPrefs.telegramToken) {
        if (playerPrefs.telegramToken.isNotBlank()) {
            refreshCloudData()
        }
    }

    if (playerPrefs.telegramToken.isBlank()) {
        TelegramConnectView(
            savedAccounts = playerPrefs.savedTelegramAccounts,
            onConnected = { token, userId, username, firstName, photo, botToken, apiId, apiHash ->
                scope.launch {
                    val account = TelegramAccount(
                        token = token,
                        userId = userId,
                        username = username,
                        firstName = firstName,
                        profilePhoto = photo,
                        botToken = botToken,
                        apiId = apiId,
                        apiHash = apiHash,
                        addedAt = System.currentTimeMillis(),
                    )
                    container.preferencesStore.updatePlayerPreferences { prefs ->
                        val updatedSaved = (listOf(account) + prefs.savedTelegramAccounts.filterNot { it.userId == userId })
                            .take(6)
                        prefs.copy(
                            telegramToken = token,
                            telegramUserId = userId,
                            telegramUsername = username,
                            telegramFirstName = firstName,
                            telegramProfilePhoto = photo,
                            telegramBotToken = botToken.ifBlank { prefs.telegramBotToken },
                            telegramApiId = if (apiId != 0) apiId else prefs.telegramApiId,
                            telegramApiHash = apiHash.ifBlank { prefs.telegramApiHash },
                            savedTelegramAccounts = updatedSaved,
                        )
                    }
                    if (botToken.isNotBlank() && apiId != 0 && apiHash.isNotBlank()) {
                        container.tdlibController.initialize(botToken, apiId, apiHash)
                    }
                }
            },
            modifier = modifier,
        )
        return
    }

    val filteredCloudVideos = remember(
        cloudVideos,
        searchQuery,
        cloudFilter,
        sortNewest,
        libraryState.likedCloudIds,
        libraryState.watchLater,
    ) {
        val watchLaterIds = libraryState.watchLater.map { it.fileId }.toSet()
        val q = searchQuery.trim().lowercase(Locale.ROOT)
        val filtered = cloudVideos.filter { dto ->
            val fId = dto.fileId.orEmpty()
            val matchesFilter = when (cloudFilter) {
                CloudFilter.ALL -> true
                CloudFilter.WATCH_LATER -> fId in watchLaterIds
                CloudFilter.LIKED -> fId in libraryState.likedCloudIds || (dto.id ?: "") in libraryState.likedCloudIds
            }
            val matchesSearch = q.isEmpty() || (dto.fileName ?: "").lowercase(Locale.ROOT).contains(q)
            matchesFilter && matchesSearch
        }
        if (sortNewest) {
            filtered
        } else {
            filtered.sortedBy { (it.fileName ?: "").lowercase(Locale.ROOT) }
        }
    }

    val backdrop = LocalBackdrop.current

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MochiPalette.CloudCanvas),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Mochi Profile Hero Banner
            MochiCloudProfileHero(
                firstName = playerPrefs.telegramFirstName,
                username = playerPrefs.telegramUsername,
                profilePhotoBase64 = playerPrefs.telegramProfilePhoto,
                tdlibAuth = tdlibAuth,
                tdlibStatus = tdlibDiag.status,
                videoCount = cloudVideos.size,
                channelCount = channels.size,
                onPlayAll = {
                    val items = filteredCloudVideos.mapNotNull { dtoToMediaItem(it) }
                    if (items.isNotEmpty()) {
                        container.mpvEngine.setPlaylist(items, startIndex = 0, playWhenReady = true)
                        onOpenPlayer()
                    }
                },
                onShuffle = {
                    val items = filteredCloudVideos.mapNotNull { dtoToMediaItem(it) }.shuffled()
                    if (items.isNotEmpty()) {
                        container.mpvEngine.setPlaylist(items, startIndex = 0, playWhenReady = true)
                        onOpenPlayer()
                    }
                },
                onReels = {
                    val items = filteredCloudVideos.mapNotNull { dtoToMediaItem(it) }
                    if (items.isNotEmpty()) {
                        onLaunchReels(items, 0)
                    } else {
                        statusBanner = "No cloud videos available for Reels"
                    }
                },
                onWatchParty = { showWatchPartyDialog = true },
                onRefresh = { refreshCloudData() },
                onDiagnostics = { showDiagnosticsDialog = true },
                onSignOut = {
                    scope.launch {
                        container.preferencesStore.updatePlayerPreferences { prefs ->
                            prefs.copy(telegramToken = "")
                        }
                        cloudVideos = emptyList()
                        channels = emptyList()
                        selectedChannel = null
                    }
                },
            )

            // Floating Sub-Tab Capsule + Search Strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // Mochi 3-tab Sub-Pill: My Cloud | Channels | Library
                BoxWithConstraints(
                    modifier = Modifier
                        .width(340.dp)
                        .height(44.dp)
                        .desktopLiquidGlass(
                            backdrop = backdrop,
                            shape = RoundedCornerShape(50),
                            interactive = false,
                            surfaceAlpha = 0.56f,
                        )
                        .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(50))
                        .padding(4.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    val tabIdx = selectedTab.ordinal
                    val tabWidth = ((maxWidth - 2.dp) / 3f).coerceAtLeast(0.dp)
                    val offset by animateDpAsState(
                        targetValue = tabWidth * tabIdx,
                        animationSpec = spring(dampingRatio = 0.85f, stiffness = 460f),
                        label = "cloudSubTabOffset",
                    )

                    Box(
                        modifier = Modifier
                            .width(tabWidth)
                            .fillMaxHeight()
                            .padding(horizontal = 1.dp)
                            .graphicsLayerShim(offset.value)
                            .clip(RoundedCornerShape(50))
                            .background(Color.White.copy(alpha = 0.16f))
                            .border(0.75.dp, Color.White.copy(alpha = 0.24f), RoundedCornerShape(50)),
                    )

                    Row(modifier = Modifier.fillMaxSize()) {
                        CloudSubTab.entries.forEach { tab ->
                            val active = selectedTab == tab
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(50))
                                    .pointerHoverIcon(PointerIcon.Hand)
                                    .clickable { selectedTab = tab },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = tab.label,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                                    ),
                                    color = if (active) Color.White else MochiPalette.OnSurfaceVariant,
                                )
                            }
                        }
                    }
                }

                // Inline Search Bar
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = {
                        Text(
                            text = if (selectedTab == CloudSubTab.CHANNELS) {
                                "Filter channel posts..."
                            } else {
                                "Search Telegram Cloud videos..."
                            },
                            style = MaterialTheme.typography.bodySmall,
                        )
                    },
                    leadingIcon = {
                        Icon(
                            painter = painterResource(Res.drawable.ic_telegram_nav_search),
                            contentDescription = null,
                            tint = MochiPalette.OnSurfaceVariant,
                            modifier = Modifier.size(16.dp),
                        )
                    },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Rounded.Clear, contentDescription = "Clear", modifier = Modifier.size(16.dp))
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(50),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .desktopInputGuard(),
                )
            }

            statusBanner?.let { msg ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MochiPalette.ContainerHigh,
                    border = BorderStroke(1.dp, MochiPalette.AmberLaser.copy(alpha = 0.4f)),
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(msg, style = MaterialTheme.typography.bodySmall, color = Color.White)
                        IconButton(onClick = { statusBanner = null }, modifier = Modifier.size(22.dp)) {
                            Icon(Icons.Rounded.Close, contentDescription = "Dismiss", tint = Color.White, modifier = Modifier.size(14.dp))
                        }
                    }
                }
            }

            // Tab Body
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when (selectedTab) {
                    CloudSubTab.MY_CLOUD -> {
                        MyCloudTabContent(
                            videos = filteredCloudVideos,
                            isLoading = isLoadingCloud,
                            error = cloudError,
                            filter = cloudFilter,
                            sortNewest = sortNewest,
                            likedIds = libraryState.likedCloudIds,
                            watchLaterIds = libraryState.watchLater.map { it.fileId }.toSet(),
                            bottomContentPadding = bottomContentPadding,
                            onFilterChange = { cloudFilter = it },
                            onToggleSort = { sortNewest = !sortNewest },
                            onRetry = { refreshCloudData() },
                            onPlayIndex = { idx ->
                                val playlist = filteredCloudVideos.mapNotNull { dtoToMediaItem(it) }
                                if (playlist.isNotEmpty()) {
                                    container.mpvEngine.setPlaylist(
                                        items = playlist,
                                        startIndex = idx.coerceIn(0, playlist.lastIndex),
                                        playWhenReady = true,
                                    )
                                    onOpenPlayer()
                                }
                            },
                            onToggleLike = { dto ->
                                val id = dto.fileId ?: dto.id ?: return@MyCloudTabContent
                                scope.launch { container.preferencesStore.toggleLikedCloud(id) }
                            },
                            onToggleWatchLater = { dto ->
                                val fId = dto.fileId ?: return@MyCloudTabContent
                                val name = dto.fileName ?: "Cloud Video"
                                scope.launch {
                                    container.preferencesStore.toggleWatchLater(
                                        WatchLaterEntry(
                                            fileId = fId,
                                            chatId = dto.chatId ?: 0L,
                                            messageId = dto.messageId ?: 0L,
                                            title = prettyMediaTitle(name),
                                            fileSize = dto.fileSize ?: 0L,
                                            durationSeconds = (dto.duration ?: 0.0).toLong(),
                                            streamUrl = DesktopNetworkConfig.streamUrl(fId, playerPrefs.telegramToken),
                                            artworkUri = dto.thumbUrl,
                                        ),
                                    )
                                }
                            },
                            onCreateShare = { dto ->
                                val fId = dto.fileId ?: return@MyCloudTabContent
                                scope.launch {
                                    runCatching {
                                        val res = container.network.telegramApi.createShareLink(
                                            token = playerPrefs.telegramToken,
                                            body = CreateShareRequest(fileId = fId, durationHours = 24),
                                        )
                                        activeShareUrl = res.shareUrl
                                    }.onFailure {
                                        statusBanner = "Share link error: ${it.message}"
                                    }
                                }
                            },
                            onCreateWatchParty = { dto ->
                                val fId = dto.fileId ?: return@MyCloudTabContent
                                scope.launch {
                                    runCatching {
                                        val room = container.network.telegramApi.createSyncRoom(
                                            token = playerPrefs.telegramToken,
                                            body = CreateSyncRoomRequest(fileId = fId),
                                        )
                                        activeSyncRoomCode = room.roomId
                                        val item = dtoToMediaItem(dto)
                                        if (item != null) {
                                            container.network.syncClient.connect(room.roomId, playerPrefs.telegramToken)
                                            container.mpvEngine.setPlaylist(listOf(item), 0, playWhenReady = true)
                                        }
                                    }.onFailure {
                                        statusBanner = "Failed to start Watch Party: ${it.message}"
                                    }
                                }
                            },
                            onDeleteVideo = { dto ->
                                val dbId = dto.id ?: return@MyCloudTabContent
                                scope.launch {
                                    runCatching {
                                        container.network.telegramApi.deleteVideo(dbId, playerPrefs.telegramToken)
                                        cloudVideos = cloudVideos.filterNot { it.id == dbId }
                                    }.onFailure {
                                        statusBanner = "Delete failed: ${it.message}"
                                    }
                                }
                            },
                        )
                    }

                    CloudSubTab.CHANNELS -> {
                        ChannelsTabContent(
                            channels = channels,
                            selectedChannel = selectedChannel,
                            posts = channelPosts,
                            fallbackVideos = channelFallbackVideos,
                            searchQuery = searchQuery,
                            isLoading = isLoadingChannels,
                            bottomContentPadding = bottomContentPadding,
                            onSelectChannel = { loadChannelFeed(it) },
                            onAddChannelClick = { showAddChannelDialog = true },
                            onRefreshChannel = { ch ->
                                scope.launch {
                                    runCatching {
                                        container.network.telegramApi.refreshChannel(ch.channel_id, playerPrefs.telegramToken)
                                    }
                                    loadChannelFeed(ch)
                                }
                            },
                            onRemoveChannel = { ch ->
                                scope.launch {
                                    runCatching {
                                        container.network.telegramApi.removeChannel(ch.channel_id, playerPrefs.telegramToken)
                                        channels = channels.filterNot { it.channel_id == ch.channel_id }
                                        if (selectedChannel?.channel_id == ch.channel_id) {
                                            selectedChannel = channels.firstOrNull()
                                        }
                                    }
                                }
                            },
                            onPlayFile = { fileId, name, msgId, size ->
                                val ch = selectedChannel
                                val streamUri = buildPlayableUri(
                                    fileId = fileId,
                                    fileName = name,
                                    chatId = ch?.channel_id,
                                    messageId = msgId,
                                    size = size,
                                    channelUsername = ch?.channel_username,
                                )
                                container.mpvEngine.setPlaylist(
                                    items = listOf(DesktopMediaItem(mediaId = fileId, uri = streamUri, title = prettyMediaTitle(name))),
                                    startIndex = 0,
                                    playWhenReady = true,
                                )
                                onOpenPlayer()
                            },
                        )
                    }

                    CloudSubTab.LIBRARY -> {
                        CloudLibraryTabContent(
                            watchLater = libraryState.watchLater,
                            likedVideos = cloudVideos.filter {
                                (it.fileId ?: "") in libraryState.likedCloudIds || (it.id ?: "") in libraryState.likedCloudIds
                            },
                            bottomContentPadding = bottomContentPadding,
                            onPlayWatchLater = { entry ->
                                val streamUri = buildPlayableUri(
                                    fileId = entry.fileId,
                                    fileName = entry.title,
                                    chatId = entry.chatId.takeIf { it != 0L },
                                    messageId = entry.messageId.takeIf { it != 0L },
                                    size = entry.fileSize,
                                )
                                container.mpvEngine.setPlaylist(
                                    items = listOf(DesktopMediaItem(mediaId = entry.fileId, uri = streamUri, title = entry.title)),
                                    startIndex = 0,
                                    playWhenReady = true,
                                )
                                onOpenPlayer()
                            },
                            onRemoveWatchLater = { entry ->
                                scope.launch { container.preferencesStore.toggleWatchLater(entry) }
                            },
                            onPlayLiked = { dto ->
                                val item = dtoToMediaItem(dto) ?: return@CloudLibraryTabContent
                                container.mpvEngine.setPlaylist(listOf(item), 0, playWhenReady = true)
                                onOpenPlayer()
                            },
                        )
                    }
                }
            }
        }
    }

    if (showDiagnosticsDialog) {
        TdlibDiagnosticsDialog(
            snapshot = tdlibDiag,
            onReconnect = { container.tdlibController.reconnect() },
            onCopyReport = {
                copyTextToClipboard(container.buildAdvancedDumpReport())
                statusBanner = "Copied diagnostics dump report to clipboard"
            },
            onDismiss = { showDiagnosticsDialog = false },
        )
    }

    if (showAddChannelDialog) {
        AddChannelDialog(
            onDismiss = { showAddChannelDialog = false },
            onAdd = { username ->
                showAddChannelDialog = false
                scope.launch {
                    runCatching {
                        val added = container.network.telegramApi.addChannel(
                            token = playerPrefs.telegramToken,
                            body = AddChannelRequest(username = username.removePrefix("@")),
                        )
                        channels = (listOf(added) + channels).distinctBy { it.channel_id }
                        loadChannelFeed(added)
                    }.onFailure {
                        statusBanner = "Failed to add channel: ${it.message}"
                    }
                }
            },
        )
    }

    if (showWatchPartyDialog) {
        JoinWatchPartyDialog(
            onDismiss = { showWatchPartyDialog = false },
            onJoinRoom = { code ->
                showWatchPartyDialog = false
                scope.launch {
                    runCatching {
                        val resp = container.network.telegramApi.joinSyncRoom(code, playerPrefs.telegramToken)
                        val rawUrl = resp.streamUrl?.takeIf { it.isNotBlank() }
                            ?: DesktopNetworkConfig.streamUrl(resp.fileId, playerPrefs.telegramToken)
                        val proxied = container.streamingProxy.registerStream(rawUrl)
                        container.network.syncClient.connect(resp.roomId, playerPrefs.telegramToken)
                        container.mpvEngine.setPlaylist(
                            items = listOf(
                                DesktopMediaItem(
                                    mediaId = resp.fileId,
                                    uri = proxied,
                                    title = resp.videoName ?: "Watch Party ${resp.roomId}",
                                ),
                            ),
                            startIndex = 0,
                            playWhenReady = true,
                        )
                        onOpenPlayer()
                    }.onFailure {
                        statusBanner = "Watch Party join error: ${it.message}"
                    }
                }
            },
        )
    }

    if (activeShareUrl != null) {
        AlertDialog(
            onDismissRequest = { activeShareUrl = null },
            containerColor = MochiPalette.SheetBackground,
            shape = RoundedCornerShape(22.dp),
            title = { Text("24-Hour Share Link Ready", color = Color.White) },
            text = {
                Text(
                    text = activeShareUrl.orEmpty(),
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    color = MochiPalette.AmberLaser,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        copyTextToClipboard(activeShareUrl.orEmpty())
                        activeShareUrl = null
                        statusBanner = "Share link copied to clipboard"
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color(0xFF0D0D10)),
                ) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Copy Link", fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { activeShareUrl = null }) {
                    Text("Close", color = MochiPalette.OnSurfaceVariant)
                }
            },
        )
    }

    if (activeSyncRoomCode != null) {
        AlertDialog(
            onDismissRequest = { activeSyncRoomCode = null },
            containerColor = MochiPalette.SheetBackground,
            shape = RoundedCornerShape(22.dp),
            title = { Text("Watch Party Room Created", color = Color.White) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Share this room code with friends to watch in sync:", color = MochiPalette.OnSurfaceVariant)
                    Text(
                        text = activeSyncRoomCode.orEmpty(),
                        style = MaterialTheme.typography.headlineMedium,
                        color = MochiPalette.AmberLaser,
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val code = activeSyncRoomCode.orEmpty()
                        copyTextToClipboard(code)
                        activeSyncRoomCode = null
                        onOpenPlayer()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color(0xFF0D0D10)),
                ) {
                    Text("Copy & Open Player", fontWeight = FontWeight.SemiBold)
                }
            },
        )
    }
}

@Composable
private fun Modifier.graphicsLayerShim(tx: Float): Modifier =
    graphicsLayer { translationX = tx }

@Composable
private fun TelegramConnectView(
    savedAccounts: List<TelegramAccount>,
    onConnected: (
        token: String,
        userId: Long,
        username: String,
        firstName: String,
        photo: String,
        botToken: String,
        apiId: Int,
        apiHash: String,
    ) -> Unit,
    modifier: Modifier = Modifier,
) {
    val container = LocalDesktopContainer.current
    val scope = rememberCoroutineScope()
    var tokenInput by remember { mutableStateOf("") }
    var isVerifying by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    fun submitToken(candidate: String) {
        val clean = candidate.trim()
        if (clean.isEmpty()) return
        scope.launch {
            isVerifying = true
            errorMessage = null
            runCatching {
                val res = container.network.telegramApi.verifyToken(clean)
                if (!res.success) {
                    errorMessage = "Token verification failed"
                } else {
                    onConnected(
                        clean,
                        res.user_id,
                        res.username.orEmpty(),
                        res.first_name.orEmpty(),
                        res.profile_photo.orEmpty(),
                        res.streamConfig?.botToken.orEmpty(),
                        res.streamConfig?.apiId ?: 0,
                        res.streamConfig?.apiHash.orEmpty(),
                    )
                }
            }.onFailure { err ->
                errorMessage = err.message ?: "Unable to connect to Telegram Cloud"
            }
            isVerifying = false
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MochiPalette.CloudCanvas),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier.widthIn(min = 420.dp, max = 560.dp).padding(24.dp),
            shape = RoundedCornerShape(28.dp),
            color = MochiPalette.SurfaceVariant,
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)),
        ) {
            Column(
                modifier = Modifier.padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                DesktopLottieSticker(assetName = "anim_telegram_logo.json", size = 96.dp)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        painter = painterResource(Res.drawable.ic_telegram_cloud),
                        contentDescription = null,
                        tint = Color(0xFF38BDF8),
                        modifier = Modifier.size(22.dp),
                    )
                    Text("Connect Telegram Cloud", style = MaterialTheme.typography.headlineSmall, color = Color.White)
                }
                Text(
                    text = "Open @kryptonplayerbot on Telegram, copy your Cloud Token, and paste it below to unlock TDLib MTProto streaming, Channels, and Watch Party sync.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MochiPalette.OnSurfaceVariant,
                )

                OutlinedTextField(
                    value = tokenInput,
                    onValueChange = {
                        tokenInput = it
                        errorMessage = null
                    },
                    label = { Text("Cloud Access Token") },
                    placeholder = { Text("Paste token from @kryptonplayerbot...") },
                    singleLine = true,
                    isError = errorMessage != null,
                    modifier = Modifier.fillMaxWidth().desktopInputGuard(),
                )

                if (errorMessage != null) {
                    Text(
                        text = errorMessage.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MochiPalette.DestructiveAccent,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = { openUrlInBrowser("https://t.me/kryptonplayerbot") },
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
                        modifier = Modifier.weight(1f).pointerHoverIcon(PointerIcon.Hand),
                    ) {
                        Text("Open Bot", color = Color.White)
                    }
                    Button(
                        onClick = { submitToken(tokenInput) },
                        enabled = !isVerifying && tokenInput.isNotBlank(),
                        shape = RoundedCornerShape(50),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color.White,
                            contentColor = Color(0xFF0D0D10),
                        ),
                        modifier = Modifier.weight(1f).pointerHoverIcon(PointerIcon.Hand),
                    ) {
                        if (isVerifying) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.Black)
                        } else {
                            Text("Connect Cloud", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                if (savedAccounts.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text("SAVED ACCOUNTS", style = MaterialTheme.typography.labelSmall, color = MochiPalette.OnSurfaceVariant)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(savedAccounts, key = { it.userId }) { acct ->
                            MochiPillButton(
                                text = acct.firstName.ifBlank { acct.username.ifBlank { "Account ${acct.userId}" } },
                                onClick = {
                                    onConnected(
                                        acct.token,
                                        acct.userId,
                                        acct.username,
                                        acct.firstName,
                                        acct.profilePhoto,
                                        acct.botToken,
                                        acct.apiId,
                                        acct.apiHash,
                                    )
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MochiCloudProfileHero(
    firstName: String,
    username: String,
    profilePhotoBase64: String,
    tdlibAuth: DesktopTdlibController.AuthState,
    tdlibStatus: String,
    videoCount: Int,
    channelCount: Int,
    onPlayAll: () -> Unit,
    onShuffle: () -> Unit,
    onReels: () -> Unit,
    onWatchParty: () -> Unit,
    onRefresh: () -> Unit,
    onDiagnostics: () -> Unit,
    onSignOut: () -> Unit,
) {
    val avatarBitmap = remember(profilePhotoBase64) { decodeBase64ImageBitmap(profilePhotoBase64) }
    val displayName = firstName.ifBlank { username.ifBlank { "Telegram Cloud" } }
    val statusColor = when (tdlibAuth) {
        is DesktopTdlibController.AuthState.Ready -> MochiPalette.EmeraldHud
        is DesktopTdlibController.AuthState.Initializing -> MochiPalette.AmberLaser
        is DesktopTdlibController.AuthState.NativeMissing -> Color(0xFF38BDF8)
        else -> MochiPalette.DestructiveAccent
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF161A26), MochiPalette.CloudCanvas),
                ),
            )
            .padding(horizontal = 24.dp, vertical = 14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(MochiPalette.ContainerHighest)
                        .border(1.5.dp, Color.White.copy(alpha = 0.22f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    if (avatarBitmap != null) {
                        Image(
                            bitmap = avatarBitmap,
                            contentDescription = displayName,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Icon(
                            painter = painterResource(Res.drawable.ic_telegram_monochrome),
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(28.dp),
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(displayName, style = MaterialTheme.typography.titleLarge, color = Color.White)
                        DesktopLottieSticker(assetName = "anim_verified_badge.json", size = 20.dp)
                        AnimatedHeaderBadge(label = "TDLib: $tdlibStatus", color = statusColor)
                    }
                    Text(
                        text = buildString {
                            if (username.isNotBlank()) append("@$username • ")
                            append("$videoCount cloud videos • $channelCount channels")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MochiPalette.OnSurfaceVariant,
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Button(
                    onClick = onPlayAll,
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.White,
                        contentColor = Color(0xFF0D0D10),
                    ),
                    modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Play All", fontWeight = FontWeight.SemiBold)
                }
                MochiPillButton(text = "Shuffle", icon = Icons.Rounded.Shuffle, onClick = onShuffle)
                Surface(
                    onClick = onReels,
                    shape = RoundedCornerShape(50),
                    color = MochiPalette.ContainerHigh,
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                    modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(painter = painterResource(Res.drawable.ic_reel), contentDescription = null, tint = Color.White, modifier = Modifier.size(15.dp))
                        Text("Reels", style = MaterialTheme.typography.labelMedium, color = Color.White)
                    }
                }
                MochiPillButton(text = "Watch Party", icon = Icons.Rounded.LiveTv, onClick = onWatchParty)
                IconButton(
                    onClick = onRefresh,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(MochiPalette.ContainerHigh)
                        .pointerHoverIcon(PointerIcon.Hand),
                ) {
                    Icon(
                        painter = painterResource(Res.drawable.ic_telegram_nav_refresh),
                        contentDescription = "Refresh",
                        tint = Color.White,
                        modifier = Modifier.size(17.dp),
                    )
                }
                IconButton(
                    onClick = onDiagnostics,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(MochiPalette.ContainerHigh)
                        .pointerHoverIcon(PointerIcon.Hand),
                ) {
                    Icon(Icons.Rounded.Terminal, contentDescription = "TDLib Diagnostics", tint = Color.White, modifier = Modifier.size(17.dp))
                }
                IconButton(
                    onClick = onSignOut,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(MochiPalette.DestructiveSurface)
                        .pointerHoverIcon(PointerIcon.Hand),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Logout,
                        contentDescription = "Sign Out",
                        tint = MochiPalette.DestructiveAccent,
                        modifier = Modifier.size(17.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun MyCloudTabContent(
    videos: List<TelegramVideoDto>,
    isLoading: Boolean,
    error: String?,
    filter: CloudFilter,
    sortNewest: Boolean,
    likedIds: Set<String>,
    watchLaterIds: Set<String>,
    bottomContentPadding: Dp,
    onFilterChange: (CloudFilter) -> Unit,
    onToggleSort: () -> Unit,
    onRetry: () -> Unit,
    onPlayIndex: (Int) -> Unit,
    onToggleLike: (TelegramVideoDto) -> Unit,
    onToggleWatchLater: (TelegramVideoDto) -> Unit,
    onCreateShare: (TelegramVideoDto) -> Unit,
    onCreateWatchParty: (TelegramVideoDto) -> Unit,
    onDeleteVideo: (TelegramVideoDto) -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MochiPillButton("All", selected = filter == CloudFilter.ALL, onClick = { onFilterChange(CloudFilter.ALL) })
            MochiPillButton("Watch Later", selected = filter == CloudFilter.WATCH_LATER, onClick = { onFilterChange(CloudFilter.WATCH_LATER) })
            MochiPillButton("Liked", selected = filter == CloudFilter.LIKED, onClick = { onFilterChange(CloudFilter.LIKED) })
            Spacer(modifier = Modifier.weight(1f))
            MochiPillButton(
                text = if (sortNewest) "Order: Latest" else "Order: A–Z",
                onClick = onToggleSort,
            )
        }
        Spacer(modifier = Modifier.height(12.dp))

        when {
            isLoading && videos.isEmpty() -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Color.White)
                }
            }
            error != null && videos.isEmpty() -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        DesktopLottieSticker("anim_telegram_link_broken.json", size = 96.dp)
                        Text(error, color = MochiPalette.OnSurfaceVariant)
                        MochiPillButton("Retry", icon = Icons.Rounded.Refresh, onClick = onRetry)
                    }
                }
            }
            videos.isEmpty() -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        DesktopLottieSticker("anim_duck_empty.json", size = 110.dp)
                        Text("No cloud videos match this view", color = MochiPalette.OnSurfaceVariant)
                    }
                }
            }
            else -> {
                val gridState = rememberLazyGridState()
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 240.dp),
                        state = gridState,
                        modifier = Modifier.fillMaxSize().padding(end = 10.dp),
                        contentPadding = PaddingValues(bottom = bottomContentPadding),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        itemsIndexed(videos, key = { idx, v -> v.id ?: v.fileId ?: "$idx" }) { index, dto ->
                            val fId = dto.fileId ?: dto.id.orEmpty()
                            val isLiked = fId in likedIds || (dto.id ?: "") in likedIds
                            val isWatchLater = (dto.fileId ?: "") in watchLaterIds
                            CloudVideoCard(
                                dto = dto,
                                isLiked = isLiked,
                                isWatchLater = isWatchLater,
                                onPlay = { onPlayIndex(index) },
                                onToggleLike = { onToggleLike(dto) },
                                onToggleWatchLater = { onToggleWatchLater(dto) },
                                onShare = { onCreateShare(dto) },
                                onWatchParty = { onCreateWatchParty(dto) },
                                onDelete = { onDeleteVideo(dto) },
                            )
                        }
                    }
                    VerticalScrollbar(
                        adapter = rememberScrollbarAdapter(gridState),
                        modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
                    )
                }
            }
        }
    }
}

@Composable
private fun CloudVideoCard(
    dto: TelegramVideoDto,
    isLiked: Boolean,
    isWatchLater: Boolean,
    onPlay: () -> Unit,
    onToggleLike: () -> Unit,
    onToggleWatchLater: () -> Unit,
    onShare: () -> Unit,
    onWatchParty: () -> Unit,
    onDelete: () -> Unit,
) {
    val thumbUrl = dto.thumbUrl?.takeIf { it.isNotBlank() }
        ?: dto.thumbFileId?.takeIf { it.isNotBlank() }?.let { DesktopNetworkConfig.thumbnailUrl(it) }
        ?: dto.fileId?.takeIf { it.isNotBlank() }?.let { DesktopNetworkConfig.thumbnailUrl(it) }

    DesktopGlassCard(onClick = onPlay) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .background(Color(0xFF0A0C12)),
            ) {
                if (!thumbUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = thumbUrl,
                        contentDescription = dto.fileName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Movie, contentDescription = null, tint = Color.White.copy(alpha = 0.25f), modifier = Modifier.size(34.dp))
                    }
                }
                val durMs = ((dto.duration ?: 0.0) * 1000.0).toLong()
                if (durMs > 0L) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = Color.Black.copy(alpha = 0.72f),
                        modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp),
                    ) {
                        Text(
                            text = formatDurationMs(durMs),
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
            }

            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = prettyMediaTitle(dto.fileName ?: "Telegram Video"),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = formatBytesCompact(dto.fileSize ?: 0L),
                    style = MaterialTheme.typography.bodySmall,
                    color = MochiPalette.OnSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        IconButton(onClick = onToggleLike, modifier = Modifier.size(30.dp).pointerHoverIcon(PointerIcon.Hand)) {
                            Icon(
                                imageVector = if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                contentDescription = "Like",
                                tint = if (isLiked) Color(0xFFFF4B6E) else MochiPalette.OnSurfaceVariant,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                        IconButton(onClick = onToggleWatchLater, modifier = Modifier.size(30.dp).pointerHoverIcon(PointerIcon.Hand)) {
                            Icon(
                                imageVector = if (isWatchLater) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                                contentDescription = "Watch Later",
                                tint = if (isWatchLater) MochiPalette.AmberLaser else MochiPalette.OnSurfaceVariant,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                        IconButton(onClick = onShare, modifier = Modifier.size(30.dp).pointerHoverIcon(PointerIcon.Hand)) {
                            Icon(Icons.Rounded.Share, contentDescription = "Share", tint = MochiPalette.OnSurfaceVariant, modifier = Modifier.size(16.dp))
                        }
                        IconButton(onClick = onWatchParty, modifier = Modifier.size(30.dp).pointerHoverIcon(PointerIcon.Hand)) {
                            Icon(Icons.Rounded.Groups, contentDescription = "Watch Party", tint = MochiPalette.OnSurfaceVariant, modifier = Modifier.size(16.dp))
                        }
                    }
                    IconButton(onClick = onDelete, modifier = Modifier.size(30.dp).pointerHoverIcon(PointerIcon.Hand)) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Delete",
                            tint = MochiPalette.DestructiveAccent.copy(alpha = 0.8f),
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ChannelsTabContent(
    channels: List<ChannelResponse>,
    selectedChannel: ChannelResponse?,
    posts: List<ChannelPostDto>,
    fallbackVideos: List<TelegramVideoDto>,
    searchQuery: String,
    isLoading: Boolean,
    bottomContentPadding: Dp,
    onSelectChannel: (ChannelResponse) -> Unit,
    onAddChannelClick: () -> Unit,
    onRefreshChannel: (ChannelResponse) -> Unit,
    onRemoveChannel: (ChannelResponse) -> Unit,
    onPlayFile: (fileId: String, name: String, messageId: Long?, size: Long) -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
        // Channel Switcher Strip
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            item {
                MochiPillButton(
                    text = "Add @channel",
                    icon = Icons.Rounded.Add,
                    onClick = onAddChannelClick,
                )
            }
            items(channels, key = { it.channel_id }) { ch ->
                val title = ch.channel_title?.takeIf { it.isNotBlank() }
                    ?: ch.channel_username?.removePrefix("@")
                    ?: "Channel ${ch.channel_id}"
                MochiPillButton(
                    text = "$title (${ch.video_count})",
                    selected = selectedChannel?.channel_id == ch.channel_id,
                    onClick = { onSelectChannel(ch) },
                )
            }
        }

        if (selectedChannel != null) {
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = selectedChannel.channel_title ?: selectedChannel.channel_username.orEmpty(),
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MochiPillButton("Refresh", icon = Icons.Rounded.Refresh, onClick = { onRefreshChannel(selectedChannel) })
                    OutlinedButton(
                        onClick = { onRemoveChannel(selectedChannel) },
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.dp, MochiPalette.DestructiveAccent.copy(alpha = 0.5f)),
                        modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                    ) {
                        Text("Remove", color = MochiPalette.DestructiveAccent, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        when {
            selectedChannel == null -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Cloud, contentDescription = null, tint = Color.White.copy(alpha = 0.35f), modifier = Modifier.size(48.dp))
                        Text(
                            text = if (channels.isEmpty()) "Add a public Telegram @channel to browse posts" else "Select a channel above to inspect its posts",
                            color = MochiPalette.OnSurfaceVariant,
                        )
                    }
                }
            }
            isLoading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Color.White)
                }
            }
            else -> {
                val q = searchQuery.trim().lowercase(Locale.ROOT)
                val filteredPosts = posts.filter { post ->
                    q.isEmpty() ||
                        (post.caption ?: "").lowercase(Locale.ROOT).contains(q) ||
                        (post.fileName ?: "").lowercase(Locale.ROOT).contains(q)
                }
                val listState = rememberLazyListState()
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize().padding(end = 10.dp),
                        contentPadding = PaddingValues(bottom = bottomContentPadding),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (filteredPosts.isNotEmpty()) {
                            items(filteredPosts, key = { it.postId }) { post ->
                                DesktopGlassCard(shape = RoundedCornerShape(16.dp)) {
                                    Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                        ) {
                                            Text(
                                                text = post.postType.uppercase(Locale.ROOT),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MochiPalette.AmberLaser,
                                            )
                                            post.views?.let {
                                                Text("$it views", style = MaterialTheme.typography.labelSmall, color = MochiPalette.OnSurfaceVariant)
                                            }
                                        }
                                        post.caption?.takeIf { it.isNotBlank() }?.let {
                                            Text(it, style = MaterialTheme.typography.bodyMedium, color = Color.White)
                                        }
                                        if (!post.fileId.isNullOrBlank()) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Text(
                                                    text = "${post.fileName ?: "Media"} • ${formatBytesCompact(post.fileSize ?: 0L)}",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MochiPalette.OnSurfaceVariant,
                                                    modifier = Modifier.weight(1f),
                                                )
                                                MochiPillButton(
                                                    text = "Play",
                                                    icon = Icons.Rounded.PlayArrow,
                                                    selected = true,
                                                    onClick = {
                                                        onPlayFile(
                                                            post.fileId,
                                                            post.fileName ?: "Channel Video",
                                                            post.messageId.toLong(),
                                                            post.fileSize ?: 0L,
                                                        )
                                                    },
                                                )
                                            }
                                        }
                                        val album = post.mediaItems.orEmpty()
                                        if (album.isNotEmpty()) {
                                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                items(album) { media ->
                                                    MochiPillButton(
                                                        text = media.fileName ?: media.type,
                                                        icon = Icons.Rounded.PlayArrow,
                                                        onClick = {
                                                            onPlayFile(
                                                                media.fileId,
                                                                media.fileName ?: "Album Item",
                                                                (media.messageId ?: post.messageId).toLong(),
                                                                media.fileSize ?: 0L,
                                                            )
                                                        },
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                            items(fallbackVideos, key = { it.fileId ?: it.id ?: it.hashCode() }) { dto ->
                                val fId = dto.fileId ?: return@items
                                DesktopGlassCard(
                                    onClick = {
                                        onPlayFile(
                                            fId,
                                            dto.fileName ?: "Channel Video",
                                            dto.messageId,
                                            dto.fileSize ?: 0L,
                                        )
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(prettyMediaTitle(dto.fileName ?: "Video"), color = Color.White, style = MaterialTheme.typography.titleSmall)
                                            Text(formatBytesCompact(dto.fileSize ?: 0L), color = MochiPalette.OnSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                                        }
                                        Icon(Icons.Rounded.PlayArrow, contentDescription = "Play", tint = Color.White)
                                    }
                                }
                            }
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
}

@Composable
private fun CloudLibraryTabContent(
    watchLater: List<WatchLaterEntry>,
    likedVideos: List<TelegramVideoDto>,
    bottomContentPadding: Dp,
    onPlayWatchLater: (WatchLaterEntry) -> Unit,
    onRemoveWatchLater: (WatchLaterEntry) -> Unit,
    onPlayLiked: (TelegramVideoDto) -> Unit,
) {
    val listState = rememberLazyListState()
    Box(modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().padding(end = 10.dp),
            contentPadding = PaddingValues(bottom = bottomContentPadding),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    DesktopLottieSticker(assetName = "anim_library_trophy.json", size = 56.dp)
                    Column {
                        Text("Telegram Library", style = MaterialTheme.typography.titleLarge, color = Color.White)
                        Text(
                            text = "${watchLater.size} Watch Later • ${likedVideos.size} Liked Videos",
                            style = MaterialTheme.typography.bodySmall,
                            color = MochiPalette.OnSurfaceVariant,
                        )
                    }
                }
            }

            if (watchLater.isNotEmpty()) {
                item {
                    Text("Watch Later Queue", style = MaterialTheme.typography.titleMedium, color = Color.White)
                }
                items(watchLater, key = { it.fileId }) { entry ->
                    DesktopGlassCard(onClick = { onPlayWatchLater(entry) }, shape = RoundedCornerShape(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(entry.title, color = Color.White, style = MaterialTheme.typography.titleSmall)
                                Text(formatBytesCompact(entry.fileSize), color = MochiPalette.OnSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                            }
                            IconButton(onClick = { onRemoveWatchLater(entry) }) {
                                Icon(Icons.Rounded.Bookmark, contentDescription = "Remove", tint = MochiPalette.AmberLaser)
                            }
                        }
                    }
                }
            }

            if (likedVideos.isNotEmpty()) {
                item {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text("Liked Cloud Videos", style = MaterialTheme.typography.titleMedium, color = Color.White)
                }
                items(likedVideos, key = { it.fileId ?: it.id ?: it.hashCode() }) { dto ->
                    DesktopGlassCard(onClick = { onPlayLiked(dto) }, shape = RoundedCornerShape(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(prettyMediaTitle(dto.fileName ?: "Video"), color = Color.White, style = MaterialTheme.typography.titleSmall)
                                Text(formatBytesCompact(dto.fileSize ?: 0L), color = MochiPalette.OnSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                            }
                            Icon(Icons.Rounded.Favorite, contentDescription = null, tint = Color(0xFFFF4B6E))
                        }
                    }
                }
            }

            if (watchLater.isEmpty() && likedVideos.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 40.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "Tap the Heart or Bookmark icon on any cloud video to save it here.",
                            color = MochiPalette.OnSurfaceVariant,
                        )
                    }
                }
            }
        }
        VerticalScrollbar(
            adapter = rememberScrollbarAdapter(listState),
            modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
        )
    }
}

@Composable
private fun TdlibDiagnosticsDialog(
    snapshot: TdlibDiagnosticsSnapshot,
    onReconnect: () -> Unit,
    onCopyReport: () -> Unit,
    onDismiss: () -> Unit,
) {
    val container = LocalDesktopContainer.current
    val logs by container.diagnostics.events.collectAsState()

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier.widthIn(min = 520.dp, max = 720.dp).heightIn(max = 620.dp),
            shape = RoundedCornerShape(24.dp),
            color = MochiPalette.SheetBackground,
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
        ) {
            Column(modifier = Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("TDLib MTProto Diagnostics", style = MaterialTheme.typography.titleLarge, color = Color.White)
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close", tint = Color.White)
                    }
                }

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MochiPalette.ContainerLow,
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Status: ${snapshot.status}", color = Color.White, style = MaterialTheme.typography.bodySmall)
                        Text("Native Loaded: ${snapshot.nativeLoaded} (${snapshot.nativeDllPath ?: "fallback HTTP"})", color = MochiPalette.OnSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                        Text("Session: ${snapshot.sessionId} (${snapshot.sessionMode})", color = MochiPalette.OnSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                        Text("Cached Files: ${snapshot.cachedFilesCount} • Resolved Chats: ${snapshot.resolvedChatsCount} • Leases: ${snapshot.activeLeasesCount}", color = MochiPalette.OnSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                        if (snapshot.lastError.isNotBlank()) {
                            Text("Last Error: ${snapshot.lastError}", color = MochiPalette.DestructiveAccent, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }

                Text("Recent Logs", style = MaterialTheme.typography.labelMedium, color = MochiPalette.OnSurfaceVariant)
                Surface(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = MochiPalette.PitchBlack,
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        logs.takeLast(40).reversed().forEach { ev ->
                            Text(
                                text = "[${ev.timestamp}] [${ev.level}/${ev.category}] ${ev.message}",
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = 11.sp),
                                color = MochiPalette.OnSurfaceVariant,
                            )
                        }
                    }
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    OutlinedButton(onClick = onCopyReport, shape = RoundedCornerShape(50)) {
                        Text("Copy Dump Log", color = Color.White)
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = onReconnect,
                        shape = RoundedCornerShape(50),
                        colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color(0xFF0D0D10)),
                    ) {
                        Text("Reconnect TDLib", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
private fun AddChannelDialog(
    onDismiss: () -> Unit,
    onAdd: (String) -> Unit,
) {
    var username by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MochiPalette.SheetBackground,
        shape = RoundedCornerShape(22.dp),
        title = { Text("Add Telegram Channel", color = Color.White) },
        text = {
            OutlinedTextField(
                value = username,
                onValueChange = { username = it },
                label = { Text("Channel @username") },
                placeholder = { Text("@channelname") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().desktopInputGuard(),
            )
        },
        confirmButton = {
            Button(
                onClick = { if (username.isNotBlank()) onAdd(username.trim()) },
                enabled = username.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color(0xFF0D0D10)),
            ) {
                Text("Add Channel", fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = MochiPalette.OnSurfaceVariant)
            }
        },
    )
}

@Composable
private fun JoinWatchPartyDialog(
    onDismiss: () -> Unit,
    onJoinRoom: (String) -> Unit,
) {
    var roomCode by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MochiPalette.SheetBackground,
        shape = RoundedCornerShape(22.dp),
        title = { Text("Join Watch Party", color = Color.White) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Enter a Watch Party room code to stream in sync.", style = MaterialTheme.typography.bodySmall, color = MochiPalette.OnSurfaceVariant)
                OutlinedTextField(
                    value = roomCode,
                    onValueChange = { roomCode = it.uppercase(Locale.ROOT) },
                    label = { Text("Room Code") },
                    placeholder = { Text("ROXY-XXXX") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().desktopInputGuard(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { if (roomCode.isNotBlank()) onJoinRoom(roomCode.trim()) },
                enabled = roomCode.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color(0xFF0D0D10)),
            ) {
                Text("Join Room", fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = MochiPalette.OnSurfaceVariant)
            }
        },
    )
}

/**
 * Vertical Reels short-video overlay driven by `DesktopMpvEngine` with wheel & Up/Down key navigation.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun DesktopReelsOverlay(
    items: List<DesktopMediaItem>,
    initialIndex: Int,
    onClose: () -> Unit,
) {
    val container = LocalDesktopContainer.current
    val scope = rememberCoroutineScope()
    val snapshot by container.mpvEngine.snapshot.collectAsState()
    val frame by container.mpvEngine.videoFrame.collectAsState()
    val pagerState = rememberPagerState(initialPage = initialIndex.coerceIn(0, (items.size - 1).coerceAtLeast(0))) {
        items.size
    }
    var lastWheelMs by remember { mutableStateOf(0L) }

    LaunchedEffect(pagerState.settledPage, items) {
        if (items.isNotEmpty()) {
            container.mpvEngine.setPlaylist(items, startIndex = pagerState.settledPage, playWhenReady = true)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            container.mpvEngine.stop(clearPlaylist = false)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MochiPalette.PitchBlack)
            .onPointerEvent(PointerEventType.Scroll) { event ->
                val now = System.currentTimeMillis()
                if (now - lastWheelMs < 350L) return@onPointerEvent
                val dy = event.changes.fold(0f) { acc, c -> acc + c.scrollDelta.y }
                if (dy > 0.2f && pagerState.currentPage < items.lastIndex) {
                    lastWheelMs = now
                    scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                } else if (dy < -0.2f && pagerState.currentPage > 0) {
                    lastWheelMs = now
                    scope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) }
                }
            }
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (keyEvent.key) {
                    Key.DirectionDown -> {
                        if (pagerState.currentPage < items.lastIndex) {
                            scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                        }
                        true
                    }
                    Key.DirectionUp -> {
                        if (pagerState.currentPage > 0) {
                            scope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) }
                        }
                        true
                    }
                    Key.Spacebar -> {
                        container.mpvEngine.togglePlayPause()
                        true
                    }
                    Key.Escape -> {
                        onClose()
                        true
                    }
                    else -> false
                }
            },
    ) {
        VerticalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
        ) { page ->
            val currentItem = items[page]
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { container.mpvEngine.togglePlayPause() },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                val bmp = frame
                if (bmp != null && page == pagerState.settledPage) {
                    Image(
                        bitmap = bmp,
                        contentDescription = currentItem.title,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    CircularProgressIndicator(color = Color.White)
                }

                // Bottom title & progress
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f)),
                            ),
                        )
                        .padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = currentItem.title,
                        style = MaterialTheme.typography.titleLarge,
                        color = Color.White,
                    )
                    val progress = if (snapshot.durationMs > 0L) {
                        (snapshot.positionMs.toFloat() / snapshot.durationMs.toFloat()).coerceIn(0f, 1f)
                    } else {
                        0f
                    }
                    LinearProgressIndicator(
                        progress = { progress },
                        color = MochiPalette.AmberLaser,
                        trackColor = Color.White.copy(alpha = 0.2f),
                        modifier = Modifier.fillMaxWidth().height(3.dp),
                    )
                }
            }
        }

        // Top close bar
        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .padding(20.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MochiPillButton(text = "Exit Reels", icon = Icons.Rounded.Close, onClick = onClose)
            Text(
                text = "${pagerState.currentPage + 1} / ${items.size}",
                style = MaterialTheme.typography.labelLarge,
                color = Color.White,
            )
        }

        // Right navigation & control rail
        Column(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            IconButton(
                onClick = {
                    if (pagerState.currentPage > 0) {
                        scope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) }
                    }
                },
                modifier = Modifier.size(44.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.6f)).pointerHoverIcon(PointerIcon.Hand),
            ) {
                Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "Previous Reel", tint = Color.White)
            }
            IconButton(
                onClick = { container.mpvEngine.togglePlayPause() },
                modifier = Modifier.size(48.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.16f)).pointerHoverIcon(PointerIcon.Hand),
            ) {
                Icon(
                    painter = painterResource(if (snapshot.isPlaying) Res.drawable.ic_pause else Res.drawable.ic_play),
                    contentDescription = "Play/Pause",
                    tint = Color.White,
                    modifier = Modifier.size(22.dp),
                )
            }
            IconButton(
                onClick = { container.mpvEngine.toggleMute() },
                modifier = Modifier.size(44.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.6f)).pointerHoverIcon(PointerIcon.Hand),
            ) {
                Icon(
                    painter = painterResource(if (snapshot.isMuted) Res.drawable.ic_mute else Res.drawable.ic_volume),
                    contentDescription = "Mute",
                    tint = Color.White,
                    modifier = Modifier.size(20.dp),
                )
            }
            IconButton(
                onClick = {
                    if (pagerState.currentPage < items.lastIndex) {
                        scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                    }
                },
                modifier = Modifier.size(44.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.6f)).pointerHoverIcon(PointerIcon.Hand),
            ) {
                Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Next Reel", tint = Color.White)
            }
        }
    }
}
