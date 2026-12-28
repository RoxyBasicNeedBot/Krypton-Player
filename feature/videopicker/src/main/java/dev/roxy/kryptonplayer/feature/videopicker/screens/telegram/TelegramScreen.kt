@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package dev.roxy.kryptonplayer.feature.videopicker.screens.telegram

import android.net.Uri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.roxy.kryptonplayer.core.ui.theme.LocalPlaybackController
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.zIndex
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.material3.*
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.MoreVert
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.hilt.navigation.compose.hiltViewModel
import android.graphics.Bitmap
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.Image
import coil3.compose.AsyncImage
import dev.roxy.kryptonplayer.core.model.Video
import dev.roxy.kryptonplayer.core.ui.components.MochyScrollBlurHeader
import dev.roxy.kryptonplayer.core.ui.components.MochiActionBottomSheet
import dev.roxy.kryptonplayer.core.ui.components.MochiActionSheetHeader
import dev.roxy.kryptonplayer.core.ui.components.MochiActionSheetRow
import dev.roxy.kryptonplayer.core.ui.components.MochiDownloadActionControl
import dev.roxy.kryptonplayer.core.ui.components.MochiQuickActionTile
import dev.roxy.kryptonplayer.core.ui.components.tvFocusable
import dev.roxy.kryptonplayer.core.ui.components.MochiTokens
import dev.roxy.kryptonplayer.core.ui.components.NextTopAppBar
import dev.roxy.kryptonplayer.core.ui.components.LottieVerifiedBadge
import dev.roxy.kryptonplayer.core.ui.components.LottieHeartLikeButton
import dev.roxy.kryptonplayer.core.ui.components.LottieTelegramBoost
import dev.roxy.kryptonplayer.core.ui.components.LottieTelegramDelete
import dev.roxy.kryptonplayer.core.ui.designsystem.NextIcons
import dev.roxy.kryptonplayer.core.ui.theme.PremiumMeshBackground
import dev.roxy.kryptonplayer.core.ui.theme.NextColors
import dev.roxy.kryptonplayer.core.ui.components.AmbientThemeGlow
import dev.roxy.kryptonplayer.core.ui.components.AnimatedStickerImage
import dev.roxy.kryptonplayer.core.ui.components.LottieStickerImage
import dev.roxy.kryptonplayer.core.ui.components.ChannelLoadingPlaceholder
import dev.roxy.kryptonplayer.core.ui.R as UiR

import dev.roxy.kryptonplayer.core.ui.liquidglass.PlatformBackdrop
import dev.roxy.kryptonplayer.core.ui.liquidglass.drawInteractiveGlass
import dev.roxy.kryptonplayer.core.ui.liquidglass.layerBackdrop
import dev.roxy.kryptonplayer.core.ui.liquidglass.rememberBackdrop
import dev.roxy.kryptonplayer.core.ui.liquidglass.rememberGlassInteraction
import dev.roxy.kryptonplayer.core.ui.components.bouncyPress
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.TopAppBarDefaults

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.withStyle

import android.os.Build
import android.content.Context
import android.widget.Toast
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import dev.roxy.kryptonplayer.core.ui.components.MochyMotion
import dev.roxy.kryptonplayer.core.ui.components.createMochyElementBlurEffect
import dev.roxy.kryptonplayer.core.ui.components.rememberMochyCollapseProgress
import kotlin.math.PI
import kotlin.math.sin

enum class SearchUiMode {
    NONE,
    LIST,
    CHAT
}

@Composable
fun TelegramRoute(
    viewModel: TelegramViewModel = hiltViewModel(),
    onNavigateUp: () -> Unit,
    onPlayVideo: (Uri, String, String?, String?) -> Unit,
    onImageClick: (List<Video>, Int) -> Unit,
    onReelsClick: (List<Video>, Int, String) -> Unit
) {
    val uiState by viewModel.uiState.collectAsState()
    val downloadProgress by viewModel.downloadProgress.collectAsState()
    val downloadedKeys by viewModel.downloadedKeys.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    val sortOrder by viewModel.sortOrder.collectAsState()
    val showDownloadedOnly by viewModel.showDownloadedOnly.collectAsState()
    val playerPreferences by viewModel.playerPreferences.collectAsState()
    val isLinking by viewModel.isLinking.collectAsState()
    val linkError by viewModel.linkError.collectAsState()
    val context = LocalContext.current

    // Watch Party UI states
    var showJoinDialog by remember { mutableStateOf(false) }
    var joinRoomCode by remember { mutableStateOf("") }
    var joinError by remember { mutableStateOf<String?>(null) }
    var isJoiningRoom by remember { mutableStateOf(false) }

    var showCreatedDialog by remember { mutableStateOf(false) }
    var createdRoomCode by remember { mutableStateOf<String?>(null) }
    var createdClientId by remember { mutableStateOf<String?>(null) }
    var createdVideo by remember { mutableStateOf<Video?>(null) }
    var activeVideoOptions by remember { mutableStateOf<Video?>(null) }
    val channels by viewModel.filteredChannels.collectAsState()
    val selectedChannel by viewModel.selectedChannel.collectAsState()
    val channelVideos by viewModel.filteredChannelVideos.collectAsState()
    val isChannelLoading by viewModel.isChannelLoading.collectAsState()
    val continueWatchingCloudVideo by viewModel.continueWatchingCloudVideo.collectAsState()
    val continueWatchingChannelVideo by viewModel.continueWatchingChannelVideo.collectAsState()

    var showShareDialog by remember { mutableStateOf<Video?>(null) }
    var showStorageSettings by remember { mutableStateOf(false) }
    var showTdlibDiagnostics by remember { mutableStateOf(false) }

    if (playerPreferences.telegramToken.isEmpty()) {
        TelegramConnectScreen(
            isLinking = isLinking,
            linkError = linkError,
            onLinkClick = { code ->
                viewModel.linkAccount(code) { _ -> }
            },
            onNavigateUp = onNavigateUp
        )
    } else {
        TelegramScreen(
            uiState = uiState,
            downloadProgressMap = downloadProgress,
            searchQuery = searchQuery,
            sortOrder = sortOrder,
            showDownloadedOnly = showDownloadedOnly,
            telegramFirstName = playerPreferences.telegramFirstName,
            telegramProfilePhoto = playerPreferences.telegramProfilePhoto,
            channels = channels,
            selectedChannel = selectedChannel,
            channelVideos = channelVideos,
            isChannelLoading = isChannelLoading,
            continueWatchingCloudVideo = continueWatchingCloudVideo,
            continueWatchingChannelVideo = continueWatchingChannelVideo,
            onLoadMoreChannelVideos = viewModel::loadMoreChannelVideos,
            onSearchQueryChange = viewModel::setSearchQuery,
            onSortOrderChange = viewModel::setSortOrder,
            onShowDownloadedOnlyChange = viewModel::setShowDownloadedOnly,
            onDisconnect = viewModel::disconnectAccount,
            onNavigateUp = onNavigateUp,
            onPlayVideo = { uri, title -> onPlayVideo(uri, title, null, null) },
            onImageClick = onImageClick,
            onReelsClick = onReelsClick,
            onRefresh = { 
                viewModel.fetchVideos()
                viewModel.fetchChannels()
                viewModel.selectedChannel.value?.let { viewModel.selectChannel(it) }
                viewModel.refreshUserProfile()
            },
            onDelete = { video -> video.externalId?.let { viewModel.deleteVideo(it) } },
            onDownload = { video -> viewModel.downloadToWatch(video) },
            onItemLongClick = { video -> activeVideoOptions = video },
            onJoinWatchPartyClick = { showJoinDialog = true },
            onOpenStorageSettings = { showStorageSettings = true },
            onOpenTdlibDiagnostics = { showTdlibDiagnostics = true },
            onAddChannel = { username -> 
                viewModel.addChannel(username) { success, msg -> 
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                }
            },
            onRemoveChannel = viewModel::removeChannel,
            onSelectChannel = viewModel::selectChannel,
            viewModel = viewModel
        )
    }

    if (showStorageSettings) {
        StorageControlBottomSheet(
            viewModel = viewModel,
            telegramCacheManager = viewModel.telegramCacheManager,
            onPlayMedia = { file, name ->
                showStorageSettings = false
                onPlayVideo(android.net.Uri.fromFile(file), name, null, null)
            },
            onDismissRequest = { showStorageSettings = false }
        )
    }

    // TDLib engine diagnostics UI disabled

    // Video Options Sheet (Mochi Dark Obsidian 3-dot Sheet)
    if (activeVideoOptions != null) {
        val video = activeVideoOptions!!
        val isOffline = remember(video, downloadedKeys) { viewModel.isVideoDownloaded(video, downloadedKeys) }
        val statusSummary = remember(video, isOffline) {
            listOfNotNull(
                video.formattedDuration.takeIf { it.isNotEmpty() },
                video.formattedFileSize.takeIf { it.isNotEmpty() },
                if (isOffline) "Offline cached" else "Cloud stream",
            ).joinToString(" • ")
        }

        MochiActionBottomSheet(
            onDismissRequest = { activeVideoOptions = null },
        ) {
            MochiActionSheetHeader(
                title = video.nameWithExtension,
                subtitle = statusSummary,
                leading = {
                    Icon(
                        imageVector = Icons.Rounded.Movie,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(22.dp),
                    )
                },
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                MochiQuickActionTile(
                    label = if (isOffline) "Play" else "Stream",
                    icon = Icons.Rounded.PlayArrow,
                    onClick = {
                        activeVideoOptions = null
                        onPlayVideo(viewModel.getPlayableUri(video), video.nameWithExtension, null, null)
                    },
                    modifier = Modifier.weight(1f),
                )
                MochiQuickActionTile(
                    label = "Watch Party",
                    icon = Icons.Rounded.LiveTv,
                    onClick = {
                        activeVideoOptions = null
                        viewModel.createSyncRoom(video) { roomId, clientId, err ->
                            if (roomId != null) {
                                createdRoomCode = roomId
                                createdClientId = clientId
                                createdVideo = video
                                showCreatedDialog = true
                            } else {
                                Toast.makeText(context, err ?: "Failed to create Watch Party", Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                    modifier = Modifier.weight(1f),
                )
            }

            if (isOffline) {
                MochiActionSheetRow(
                    title = "Remove from In-App Cache",
                    subtitle = "Delete local copy to free phone storage",
                    icon = Icons.Rounded.DeleteOutline,
                    isDestructive = true,
                    onClick = {
                        activeVideoOptions = null
                        viewModel.deleteFromOffline(video)
                    },
                )
            } else {
                MochiActionSheetRow(
                    title = "Download to In-App Cache",
                    subtitle = "Save inside app for 100% offline instant playback",
                    icon = Icons.Rounded.ArrowDownward,
                    onClick = {
                        activeVideoOptions = null
                        viewModel.downloadToWatch(video)
                    },
                )
            }

            MochiActionSheetRow(
                title = "Save to Gallery",
                subtitle = "Export to Movies/KryptonPlayer on device storage",
                icon = Icons.Rounded.PhotoLibrary,
                onClick = {
                    activeVideoOptions = null
                    viewModel.saveToGallery(video)
                },
            )

            MochiActionSheetRow(
                title = "Share Link",
                subtitle = "App-only TDLib stream link & QR (no Cloudflare)",
                icon = Icons.Rounded.Share,
                onClick = {
                    showShareDialog = video
                    activeVideoOptions = null
                },
            )

            MochiActionSheetRow(
                title = "Delete from Cloud",
                icon = Icons.Rounded.DeleteForever,
                isDestructive = true,
                onClick = {
                    video.externalId?.let { viewModel.deleteVideo(it) }
                    activeVideoOptions = null
                },
            )
        }
    }

    // Share Link Dialog
    if (showShareDialog != null) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        var generatedShareUrl by remember(showShareDialog) { mutableStateOf<String?>(null) }
        var generatedShareExpiryLabel by remember(showShareDialog) { mutableStateOf("") }
        var generatedShareExpiryHours by remember(showShareDialog) { mutableStateOf(0) }
        var showShareQr by remember(showShareDialog) { mutableStateOf(false) }

        val shareUrlNow = generatedShareUrl
        if (showShareQr && shareUrlNow != null) {
            dev.roxy.kryptonplayer.core.ui.components.AnimatedWatchPartyQrDialog(
                roomId = "SHARE",
                inviteLink = shareUrlNow,
                title = showShareDialog!!.nameWithExtension.ifBlank { "Shared Video" },
                subtitle = "Scan with Krypton Player QR scanner. Plays only inside Krypton Player.",
                expiresInSeconds = if (generatedShareExpiryHours > 0) generatedShareExpiryHours * 3600 else 24 * 3600,
                onDismiss = {
                    showShareQr = false
                    showShareDialog = null
                },
            )
        } else {
            AlertDialog(
                onDismissRequest = { showShareDialog = null },
                title = { Text("Share Link") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (shareUrlNow == null) {
                            Text("Generate a direct TDLib link for ${showShareDialog!!.nameWithExtension}. Plays only inside Krypton Player (no Cloudflare server used).")
                            Text("Select Expiry:", style = MaterialTheme.typography.labelLarge)

                            val options = listOf(
                                "1 Hour" to 1,
                                "24 Hours" to 24,
                                "7 Days" to 168,
                                "No Expiry" to 0,
                            )

                            options.forEach { (label, hours) ->
                                OutlinedButton(
                                    onClick = {
                                        val video = showShareDialog!!
                                        val parsedUri = runCatching { Uri.parse(video.uriString) }.getOrNull()
                                        val resolvedFileId = when {
                                            parsedUri?.scheme.equals("tdlib", ignoreCase = true) ->
                                                parsedUri?.getQueryParameter("fileId").orEmpty()
                                            video.uriString.contains("/api/stream/") ->
                                                video.uriString.substringAfter("/api/stream/").substringBefore('?').substringBefore('/')
                                            !video.externalId.isNullOrBlank() -> video.externalId.orEmpty()
                                            else -> video.uriString.substringAfterLast("/").substringBefore('?')
                                        }.trim()
                                        if (resolvedFileId.isBlank()) {
                                            Toast.makeText(context, "Missing Telegram file ID for this video", Toast.LENGTH_SHORT).show()
                                            return@OutlinedButton
                                        }
                                        val chatId = parsedUri?.getQueryParameter("chatId")?.takeIf { it.isNotBlank() }
                                        val messageId = parsedUri?.getQueryParameter("messageId")?.toLongOrNull()
                                        val username = parsedUri?.getQueryParameter("username")?.takeIf { it.isNotBlank() }
                                        val fileName = parsedUri?.getQueryParameter("fileName")?.takeIf { it.isNotBlank() }
                                            ?: parsedUri?.getQueryParameter("name")?.takeIf { it.isNotBlank() }
                                            ?: video.nameWithExtension.takeIf { it.isNotBlank() }
                                        val size = parsedUri?.getQueryParameter("size")?.toLongOrNull() ?: video.size.takeIf { it > 0L }

                                        // Build pure app-only tdlib:// URI (no token, no Cloudflare fallback URL)
                                        val builder = Uri.Builder()
                                            .scheme("tdlib")
                                            .authority("stream")
                                            .appendQueryParameter("fileId", resolvedFileId)
                                        if (chatId != null) builder.appendQueryParameter("chatId", chatId)
                                        if (messageId != null && messageId > 0L) builder.appendQueryParameter("messageId", messageId.toString())
                                        if (username != null) builder.appendQueryParameter("username", username)
                                        if (fileName != null) builder.appendQueryParameter("fileName", fileName)
                                        if (size != null && size > 0L) builder.appendQueryParameter("size", size.toString())
                                        if (hours > 0) {
                                            val expiresAtMs = System.currentTimeMillis() + hours * 3600_000L
                                            builder.appendQueryParameter("exp", expiresAtMs.toString())
                                        }
                                        val directTdlibUrl = builder.build().toString()
                                        generatedShareExpiryLabel = label
                                        generatedShareExpiryHours = hours
                                        generatedShareUrl = directTdlibUrl
                                        clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Share Link", directTdlibUrl))
                                        Toast.makeText(context, "TDLib link copied ($label) — Krypton Player only", Toast.LENGTH_LONG).show()
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(label)
                                }
                            }
                        } else {
                            Text(
                                text = if (generatedShareExpiryHours > 0) {
                                    "Link copied! Expires in $generatedShareExpiryLabel. Plays only in Krypton Player."
                                } else {
                                    "Link copied! Plays only in Krypton Player."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = shareUrlNow,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Button(
                                onClick = { showShareQr = true },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text("Show Animated QR")
                            }
                            OutlinedButton(
                                onClick = {
                                    clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Share Link", shareUrlNow))
                                    Toast.makeText(context, "Share link copied!", Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text("Copy Link")
                            }
                        }
                    }
                },
                confirmButton = {
                    if (shareUrlNow != null) {
                        TextButton(onClick = {
                            val shareIntent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(android.content.Intent.EXTRA_TEXT, shareUrlNow)
                            }
                            runCatching { context.startActivity(android.content.Intent.createChooser(shareIntent, "Share Video Link")) }
                        }) {
                            Text("Share")
                        }
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showShareDialog = null }) {
                        Text(if (shareUrlNow != null) "Close" else "Cancel")
                    }
                },
            )
        }
    }

    // Join Watch Party Dialog
    if (showJoinDialog) {
        AlertDialog(
            onDismissRequest = { 
                showJoinDialog = false 
                joinError = null
            },
            title = { Text("Join Watch Party") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Enter the Room Code shared by your friend to watch synchronously.")
                    OutlinedTextField(
                        value = joinRoomCode,
                        onValueChange = { 
                            joinRoomCode = it.uppercase()
                            joinError = null
                        },
                        label = { Text("Room Code") },
                        placeholder = { Text("ROXY-XXXX") },
                        singleLine = true,
                        isError = joinError != null,
                        supportingText = {
                            if (joinError != null) {
                                Text(joinError!!, color = MaterialTheme.colorScheme.error)
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (joinRoomCode.isBlank()) {
                            joinError = "Code cannot be empty"
                            return@Button
                        }
                        isJoiningRoom = true
                        viewModel.joinSyncRoom(joinRoomCode) { streamUrl, videoName, err ->
                            isJoiningRoom = false
                            if (err != null) {
                                joinError = err
                            } else if (streamUrl != null) {
                                showJoinDialog = false
                                onPlayVideo(
                                    Uri.parse(streamUrl),
                                    videoName ?: "Watch Party",
                                    joinRoomCode.trim().uppercase(),
                                    null
                                )
                            }
                        }
                    },
                    enabled = !isJoiningRoom && joinRoomCode.isNotBlank()
                ) {
                    if (isJoiningRoom) {
                        LoadingIndicator(modifier = Modifier.size(24.dp), color = MaterialTheme.colorScheme.secondary)
                    } else {
                        Text("Join")
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { 
                    showJoinDialog = false 
                    joinError = null
                }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Room Created Dialog
    if (showCreatedDialog && createdRoomCode != null && createdVideo != null) {
        val roomId = createdRoomCode!!
        val inviteLink = dev.roxy.kryptonplayer.core.data.network.NetworkConfig.syncJoinUrl(roomId)

        dev.roxy.kryptonplayer.core.ui.components.AnimatedWatchPartyQrDialog(
            roomId = roomId,
            inviteLink = inviteLink,
            title = "Watch Party Created",
            subtitle = "Zero server bandwidth • Shared channels, direct links & matching local files sync best.",
            primaryActionLabel = "Start Watch Party",
            onPrimaryAction = {
                showCreatedDialog = false
                onPlayVideo(
                    Uri.parse(createdVideo!!.uriString),
                    createdVideo!!.nameWithExtension,
                    createdRoomCode,
                    createdClientId,
                )
            },
            onDismiss = { showCreatedDialog = false },
        )
    }
}


@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun TelegramScreen(
    uiState: TelegramUiState,
    downloadProgressMap: Map<String, Float>,
    searchQuery: String,
    sortOrder: TelegramSortOrder,
    showDownloadedOnly: Boolean,
    telegramFirstName: String,
    telegramProfilePhoto: String,
    channels: List<dev.roxy.kryptonplayer.core.data.network.models.ChannelResponse>,
    selectedChannel: dev.roxy.kryptonplayer.core.data.network.models.ChannelResponse?,
    channelVideos: List<Video>,
    isChannelLoading: Boolean,
    continueWatchingCloudVideo: Video?,
    continueWatchingChannelVideo: Video?,
    onSearchQueryChange: (String) -> Unit,
    onSortOrderChange: (TelegramSortOrder) -> Unit,
    onShowDownloadedOnlyChange: (Boolean) -> Unit,
    onDisconnect: () -> Unit,
    onNavigateUp: () -> Unit,
    onPlayVideo: (Uri, String) -> Unit,
    onImageClick: (List<Video>, Int) -> Unit,
    onReelsClick: (List<Video>, Int, String) -> Unit,
    onRefresh: () -> Unit,
    onDelete: (Video) -> Unit,
    onDownload: (Video) -> Unit,
    onItemLongClick: (Video) -> Unit,
    onJoinWatchPartyClick: () -> Unit,
    onOpenStorageSettings: () -> Unit = {},
    onOpenTdlibDiagnostics: () -> Unit = {},
    onAddChannel: (String) -> Unit,
    onRemoveChannel: (Long) -> Unit,
    onSelectChannel: (dev.roxy.kryptonplayer.core.data.network.models.ChannelResponse?) -> Unit,
    onLoadMoreChannelVideos: () -> Unit = {},
    viewModel: TelegramViewModel,
) {
    // Ensure screenshots remain allowed on Telegram Cloud screen
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        (context as? android.app.Activity)?.window?.clearFlags(
            android.view.WindowManager.LayoutParams.FLAG_SECURE
        )
    }

    // 2. Security verdict re-checked on every resume + refresh counts/recents on return
    var securityVerdict by remember { 
        mutableStateOf(dev.roxy.kryptonplayer.core.common.AppSecurityManager.verifyTelegramCloudAccess(context)) 
    }
    var hasSeenInitialResume by remember { mutableStateOf(false) }
    var lastResumeRefreshMs by remember { mutableLongStateOf(0L) }
    val currentOnRefresh by rememberUpdatedState(onRefresh)
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                securityVerdict = dev.roxy.kryptonplayer.core.common.AppSecurityManager.verifyTelegramCloudAccess(context)
                if (hasSeenInitialResume) {
                    viewModel.refreshDownloadedVideos()
                    val now = System.currentTimeMillis()
                    if (now - lastResumeRefreshMs >= 10_000L) {
                        lastResumeRefreshMs = now
                        currentOnRefresh()
                    }
                } else {
                    hasSeenInitialResume = true
                    lastResumeRefreshMs = System.currentTimeMillis()
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    if (securityVerdict is dev.roxy.kryptonplayer.core.common.SecurityVerdict.Blocked) {
        val blocked = securityVerdict as dev.roxy.kryptonplayer.core.common.SecurityVerdict.Blocked
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF000000))
                .statusBarsPadding()
                .navigationBarsPadding(),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier.padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Warning,
                    contentDescription = null,
                    tint = Color(0xFFF43F5E),
                    modifier = Modifier.size(56.dp)
                )
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = "Security Notice",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = blocked.reason,
                    fontSize = 14.sp,
                    color = Color(0xFFA1A1AA),
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(24.dp))
                if (blocked.openSettingsAction) {
                    Button(
                        onClick = {
                            try {
                                context.startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
                            } catch (_: Exception) {
                                try {
                                    context.startActivity(android.content.Intent(android.provider.Settings.ACTION_SETTINGS))
                                } catch (_: Exception) {}
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black),
                        shape = RoundedCornerShape(50)
                    ) {
                        Text("Developer Settings")
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                }
                OutlinedButton(
                    onClick = onNavigateUp,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                    border = BorderStroke(1.dp, Color(0xFF2E2E32)),
                    shape = RoundedCornerShape(50)
                ) {
                    Text("Go Back")
                }
            }
        }
        return
    }

    var selectedTabIndex by rememberSaveable { mutableIntStateOf(0) }
    val backdrop = rememberBackdrop()
    val continueFabInteraction = rememberGlassInteraction()
    val pillInteraction = rememberGlassInteraction()
    val reelsFabInteraction = rememberGlassInteraction()

    val profileBitmap = remember(telegramProfilePhoto) {
        if (telegramProfilePhoto.isNotEmpty()) {
            try {
                val byteArray = Base64.decode(telegramProfilePhoto, Base64.DEFAULT)
                BitmapFactory.decodeByteArray(byteArray, 0, byteArray.size)
            } catch (_: Exception) {
                null
            }
        } else null
    }
    val profileDisplayName = remember(telegramFirstName) {
        resolveTelegramDisplayName(
            firstName = telegramFirstName,
            fallback = "Telegram Cloud",
        )
    }
    val defaultObsidianBg = Color(0xFF07080A)
    var extractedHeroBg by remember(profileBitmap) { mutableStateOf(defaultObsidianBg) }
    LaunchedEffect(profileBitmap) {
        if (profileBitmap == null) {
            extractedHeroBg = defaultObsidianBg
        } else {
            val resolved = withContext(Dispatchers.Default) {
                runCatching {
                    val palette = androidx.palette.graphics.Palette.from(profileBitmap).maximumColorCount(12).generate()
                    val argb = palette.darkMutedSwatch?.rgb
                        ?: palette.darkVibrantSwatch?.rgb
                        ?: palette.mutedSwatch?.rgb
                        ?: palette.dominantSwatch?.rgb
                    argb?.let { androidx.compose.ui.graphics.lerp(Color(it), Color(0xFF060709), 0.74f) }
                        ?: defaultObsidianBg
                }.getOrDefault(defaultObsidianBg)
            }
            extractedHeroBg = resolved
        }
    }
    val heroBgColor by animateColorAsState(
        targetValue = extractedHeroBg,
        animationSpec = tween(550),
        label = "myCloudHeroBg",
    )

    LaunchedEffect(selectedTabIndex) {
        val tabName = when (selectedTabIndex) {
            0 -> "My Cloud"
            1 -> "Channels Feed"
            2 -> "Library / Downloads"
            else -> "Tab $selectedTabIndex"
        }
        dev.roxy.kryptonplayer.core.common.CrashBreadcrumbs.recordNav("Telegram -> $tabName")
    }

    val downloadedKeys by viewModel.downloadedKeys.collectAsState()
    val playbackProgressMap by viewModel.playbackProgress.collectAsState()
    val activeDownloadTasks by viewModel.activeDownloadTasks.collectAsState()
    var cachedFullCloudCount by remember { mutableIntStateOf(0) }
    var cachedFullCloudDownloadedCount by remember { mutableIntStateOf(0) }
    var cachedFullCloudBytes by remember { mutableLongStateOf(0L) }
    // Keep the last cards above the download bar and floating navigation.
    val listBottomPadding = 24.dp
    val cloudLazyListState = rememberLazyListState()
    val channelLazyListState = rememberLazyListState()
    val playbackController = LocalPlaybackController.current
    val playbackState = playbackController?.state?.collectAsStateWithLifecycle()?.value
    val isMiniPlayerVisible = playbackState != null &&
        playbackState.currentItem != null &&
        !playbackState.isIdle

    // Search and navigation states
    var searchUiMode by rememberSaveable { mutableStateOf(SearchUiMode.NONE) }
    var typedQuery by rememberSaveable { mutableStateOf("") }
    var debouncedTypedQuery by rememberSaveable { mutableStateOf("") }
    var channelSearchFilter by rememberSaveable { mutableStateOf("") }

    LaunchedEffect(typedQuery) {
        kotlinx.coroutines.delay(300)
        debouncedTypedQuery = typedQuery
    }

    val allChannelPosts by viewModel.channelPosts.collectAsState()
    var matchingPosts by remember { mutableStateOf(emptyList<dev.roxy.kryptonplayer.core.data.network.models.ChannelPostDto>()) }
    var currentMatchIndex by remember { mutableIntStateOf(0) }

    LaunchedEffect(selectedChannel) {
        typedQuery = ""
        debouncedTypedQuery = ""
        searchUiMode = SearchUiMode.NONE
    }

    LaunchedEffect(debouncedTypedQuery, allChannelPosts, selectedChannel?.channel_id) {
        val q = debouncedTypedQuery.trim().lowercase()
        val curCh = selectedChannel
        val channelAbsId = curCh?.channel_id?.let { kotlin.math.abs(it) } ?: 0L
        val bareId = if (channelAbsId > 1000000000000L) channelAbsId - 1000000000000L else channelAbsId

        matchingPosts = if (q.isBlank()) {
            emptyList()
        } else {
            allChannelPosts.map { post ->
                if (curCh != null && post.channelId == 0L) post.copy(channelId = curCh.channel_id) else post
            }.filter { post ->
                val postMatchesChannel = if (curCh == null) true else {
                    val postAbs = kotlin.math.abs(post.channelId)
                    val postBare = if (postAbs > 1000000000000L) postAbs - 1000000000000L else postAbs
                    postBare == bareId
                }
                if (!postMatchesChannel) return@filter false

                val captionMatch = post.caption?.lowercase()?.contains(q) == true
                val fileNameMatch = post.fileName?.lowercase()?.contains(q) == true
                val albumItemMatch = post.mediaItems?.any { item ->
                    (item.fileName ?: "").lowercase().contains(q)
                } == true
                val messageIdMatch = post.messageId.toString().contains(q)
                captionMatch || fileNameMatch || albumItemMatch || messageIdMatch
            }.distinctBy { it.postId }
        }
        if (currentMatchIndex >= matchingPosts.size) {
            currentMatchIndex = 0
        }
    }


    var scrollToPostId by remember { mutableStateOf<String?>(null) }
    var scrollToTopTrigger by remember { mutableStateOf(false) }
    var scrollToVideoId by remember { mutableStateOf<Long?>(null) }
    val coroutineScope = rememberCoroutineScope()

    LaunchedEffect(currentMatchIndex, matchingPosts) {
        if (searchUiMode == SearchUiMode.CHAT && matchingPosts.isNotEmpty()) {
            scrollToPostId = matchingPosts[currentMatchIndex].postId
        }
    }

    var isSearchActive by rememberSaveable { mutableStateOf(false) }
    var cloudTypedQuery by rememberSaveable { mutableStateOf(searchQuery) }
    LaunchedEffect(searchQuery) {
        if (cloudTypedQuery != searchQuery) {
            cloudTypedQuery = searchQuery
        }
    }
    
    LaunchedEffect(cloudTypedQuery) {
        kotlinx.coroutines.delay(500)
        if (cloudTypedQuery != searchQuery) {
            onSearchQueryChange(cloudTypedQuery)
        }
    }

    // Scroll to target match in Cloud search results
    LaunchedEffect(scrollToVideoId, uiState) {
        val id = scrollToVideoId
        if (id != null && uiState is TelegramUiState.Success) {
            val distinctVideos = uiState.videos.distinctBy { it.id }
            val index = distinctVideos.indexOfFirst { it.id == id }
            if (index >= 0) {
                cloudLazyListState.animateScrollToItem(index)
                scrollToVideoId = null
            }
        }
    }

    var showSortDialog by rememberSaveable { mutableStateOf(false) }
    var showDownloadsSheet by rememberSaveable { mutableStateOf(false) }
    var showCloudSettingsSheet by rememberSaveable { mutableStateOf(false) }
    var showAddChannelDialog by remember { mutableStateOf(false) }
    var showAccountSwitcherSheet by remember { mutableStateOf(false) }
    val playerPreferences by viewModel.playerPreferences.collectAsState()
    val savedAccounts by viewModel.savedAccounts.collectAsState()
    val tdlibLiveStats by viewModel.tdlibStreamingStats.collectAsState()
    val tdlibAuth by viewModel.tdlibAuthState.collectAsState()
    val statusColor = when {
        tdlibLiveStats != null -> Color.White
        tdlibAuth is dev.roxy.kryptonplayer.core.data.tdlib.TdlibManager.AuthState.Ready -> Color(0xFF4ADE80)
        tdlibAuth is dev.roxy.kryptonplayer.core.data.tdlib.TdlibManager.AuthState.Initializing -> MochiTokens.PausedAccent
        else -> MochiTokens.DestructiveAccent
    }
    var showSwitchChannelSheet by remember { mutableStateOf(false) }
    var showWatchLaterSheet by remember { mutableStateOf(false) }
    var channelToRemoveConfirm by remember { mutableStateOf<dev.roxy.kryptonplayer.core.data.network.models.ChannelResponse?>(null) }
    var boostChannelTarget by remember { mutableStateOf<dev.roxy.kryptonplayer.core.data.network.models.ChannelResponse?>(null) }
    var isTurboBoostActive by rememberSaveable { mutableStateOf(false) }
    val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current

    // Batch selection state
    var isSelectionMode by rememberSaveable { mutableStateOf(false) }
    val selectedIds = remember { mutableStateListOf<Long>() }

    // Exit selection/search mode on back press
    if (isSelectionMode) {
        androidx.activity.compose.BackHandler {
            isSelectionMode = false
            selectedIds.clear()
        }
    }
    if (searchUiMode != SearchUiMode.NONE) {
        androidx.activity.compose.BackHandler {
            if (searchUiMode == SearchUiMode.CHAT) {
                searchUiMode = SearchUiMode.LIST
            } else {
                searchUiMode = SearchUiMode.NONE
                typedQuery = ""
                viewModel.setSearchQuery("")
            }
        }
    }
    if (selectedChannel != null && !isSelectionMode && searchUiMode == SearchUiMode.NONE && !isSearchActive) {
        androidx.activity.compose.BackHandler {
            onSelectChannel(null)
        }
    }
    if (selectedTabIndex == 1 && selectedChannel == null && channelSearchFilter.isNotEmpty() && !isSelectionMode && searchUiMode == SearchUiMode.NONE && !isSearchActive) {
        androidx.activity.compose.BackHandler {
            channelSearchFilter = ""
        }
    }
    if (selectedTabIndex != 0 && selectedChannel == null && channelSearchFilter.isEmpty() && !isSelectionMode && searchUiMode == SearchUiMode.NONE && !isSearchActive) {
        androidx.activity.compose.BackHandler {
            selectedTabIndex = 0
        }
    }
    if (isSearchActive) {
        androidx.activity.compose.BackHandler {
            isSearchActive = false
            cloudTypedQuery = ""
            onSearchQueryChange("")
        }
    }

    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior(androidx.compose.material3.rememberTopAppBarState())
    val density = androidx.compose.ui.platform.LocalDensity.current
    val screenHeightDp = LocalConfiguration.current.screenHeightDp
    val heroBannerHeight = (screenHeightDp * 0.48f).dp.coerceIn(330.dp, 430.dp)
    val heroBannerHeightPx = with(density) { heroBannerHeight.toPx() }
    val isMyCloudHeroActive = selectedTabIndex == 0 &&
        !isSelectionMode &&
        !isSearchActive &&
        uiState is TelegramUiState.Success
    val cloudScrollProgress by remember(cloudLazyListState, heroBannerHeightPx) {
        derivedStateOf {
            if (cloudLazyListState.firstVisibleItemIndex > 0) 1f
            else (cloudLazyListState.firstVisibleItemScrollOffset / heroBannerHeightPx).coerceIn(0f, 1f)
        }
    }
    val isMyCloudCollapsed by remember(cloudScrollProgress, isMyCloudHeroActive) {
        derivedStateOf { !isMyCloudHeroActive || cloudScrollProgress > 0.56f }
    }
    val cloudTopBarMorph by animateFloatAsState(
        targetValue = if (isMyCloudCollapsed) 1f else 0f,
        animationSpec = tween(
            durationMillis = MochyMotion.CollapseDurationMs,
            easing = MochyMotion.CollapseEasing,
        ),
        label = "myCloudTopBarMorph",
    )
    val channelCollapseProgress by rememberMochyCollapseProgress(channelLazyListState, enterDp = 24.dp, exitDp = 6.dp)
    val isLibraryScrolled by remember(scrollBehavior) {
        derivedStateOf { -scrollBehavior.state.contentOffset > with(density) { 24.dp.toPx() } }
    }
    val libraryCollapseProgress by animateFloatAsState(
        targetValue = if (isLibraryScrolled) 1f else 0f,
        animationSpec = tween(
            durationMillis = MochyMotion.CollapseDurationMs,
            easing = MochyMotion.CollapseEasing,
        ),
        label = "libraryCollapseProgress",
    )

    PremiumMeshBackground {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (selectedTabIndex == 0) Modifier.background(heroBgColor)
                    else Modifier
                )
        ) {
            Scaffold(
                modifier = if (selectedTabIndex == 0) {
                    Modifier
                } else {
                    Modifier.nestedScroll(scrollBehavior.nestedScrollConnection)
                },
                containerColor = Color.Transparent,
                topBar = {
                    if (isSelectionMode) {
                        // Selection mode top bar (seamless borderless header)
                        val currentVideos = (uiState as? TelegramUiState.Success)?.videos ?: emptyList()
                        MochyScrollBlurHeader(
                            scrollFraction = 1f,
                            backdrop = backdrop,
                            animateFraction = false,
                            applyStatusBarsPadding = false,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            TopAppBar(
                                title = {
                                    Text(
                                        text = "${selectedIds.size} selected",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                },
                                navigationIcon = {
                                    IconButton(onClick = {
                                        isSelectionMode = false
                                        selectedIds.clear()
                                    }) {
                                        Icon(imageVector = Icons.Filled.Close, contentDescription = "Cancel")
                                    }
                                },
                                actions = {
                                    IconButton(onClick = {
                                        if (selectedIds.size == currentVideos.size) {
                                            selectedIds.clear()
                                        } else {
                                            selectedIds.clear()
                                            selectedIds.addAll(currentVideos.map { it.id })
                                        }
                                    }) {
                                        Icon(
                                            imageVector = Icons.Filled.SelectAll,
                                            contentDescription = "Select All",
                                            tint = if (selectedIds.size == currentVideos.size && currentVideos.isNotEmpty())
                                                MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            currentVideos.filter { it.id in selectedIds }.forEach { onDownload(it) }
                                            isSelectionMode = false
                                            selectedIds.clear()
                                        },
                                        enabled = selectedIds.isNotEmpty()
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Download,
                                            contentDescription = "Download Selected",
                                            tint = if (selectedIds.isNotEmpty()) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            currentVideos.filter { it.id in selectedIds }.forEach { onDelete(it) }
                                            isSelectionMode = false
                                            selectedIds.clear()
                                        },
                                        enabled = selectedIds.isNotEmpty()
                                    ) {
                                        LottieTelegramDelete(
                                            size = 22.dp,
                                            isPlaying = selectedIds.isNotEmpty(),
                                            tint = if (selectedIds.isNotEmpty()) MaterialTheme.colorScheme.error
                                            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                                        )
                                    }
                                },
                                colors = TopAppBarDefaults.topAppBarColors(
                                    containerColor = Color.Transparent,
                                    scrolledContainerColor = Color.Transparent
                                )
                            )
                        }
                    } else if (isSearchActive) {
                        // Cloud search active top bar
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier
                                .fillMaxWidth()
                                .statusBarsPadding()
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            shape = RoundedCornerShape(28.dp),
                            border = NextColors.cardBorder()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(onClick = {
                                    isSearchActive = false
                                    cloudTypedQuery = ""
                                    onSearchQueryChange("")
                                }) {
                                    Icon(imageVector = NextIcons.ArrowBack, contentDescription = "Back")
                                }
                                OutlinedTextField(
                                    value = cloudTypedQuery,
                                    onValueChange = {
                                        cloudTypedQuery = it
                                        // onSearchQueryChange is handled by LaunchedEffect debounce
                                    },
                                    placeholder = { Text("Search videos...", style = MaterialTheme.typography.bodyMedium) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(horizontal = 8.dp),
                                    singleLine = true,
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedContainerColor = Color.Transparent,
                                        unfocusedContainerColor = Color.Transparent,
                                        disabledContainerColor = Color.Transparent,
                                        focusedBorderColor = Color.Transparent,
                                        unfocusedBorderColor = Color.Transparent
                                    ),
                                    textStyle = MaterialTheme.typography.bodyLarge,
                                    trailingIcon = {
                                        IconButton(onClick = {
                                            if (cloudTypedQuery.isNotEmpty()) {
                                                cloudTypedQuery = ""
                                                onSearchQueryChange("")
                                            } else {
                                                isSearchActive = false
                                                onSearchQueryChange("")
                                            }
                                        }) {
                                            Icon(imageVector = NextIcons.Close, contentDescription = "Close search")
                                        }
                                    }
                                )
                            }
                        }
                    } else if (selectedTabIndex == 1 && searchUiMode != SearchUiMode.NONE) {
                        // Channel search active top bar
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier
                                .fillMaxWidth()
                                .statusBarsPadding()
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            shape = RoundedCornerShape(28.dp),
                            border = NextColors.cardBorder()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(onClick = {
                                    if (searchUiMode == SearchUiMode.CHAT) {
                                        searchUiMode = SearchUiMode.LIST
                                    } else {
                                        searchUiMode = SearchUiMode.NONE
                                        typedQuery = ""
                                        viewModel.setSearchQuery("")
                                    }
                                }) {
                                    Icon(imageVector = NextIcons.ArrowBack, contentDescription = "Back")
                                }
                                OutlinedTextField(
                                    value = typedQuery,
                                    onValueChange = {
                                        typedQuery = it
                                        viewModel.setSearchQuery(it)
                                    },
                                    placeholder = { Text("Search channel messages...", style = MaterialTheme.typography.bodyMedium) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(horizontal = 8.dp),
                                    singleLine = true,
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedContainerColor = Color.Transparent,
                                        unfocusedContainerColor = Color.Transparent,
                                        disabledContainerColor = Color.Transparent,
                                        focusedBorderColor = Color.Transparent,
                                        unfocusedBorderColor = Color.Transparent
                                    ),
                                    textStyle = MaterialTheme.typography.bodyLarge,
                                    trailingIcon = {
                                        IconButton(onClick = {
                                            if (typedQuery.isNotEmpty()) {
                                                typedQuery = ""
                                                viewModel.setSearchQuery("")
                                            } else {
                                                searchUiMode = SearchUiMode.NONE
                                                viewModel.setSearchQuery("")
                                            }
                                        }) {
                                            Icon(imageVector = NextIcons.Close, contentDescription = "Close search")
                                        }
                                    }
                                )
                            }
                        }
                    } else {
                        // Normal top bar (original Telegram Cloud layout with Explore-style title blur + slide choreography)
                        val activeScrollFraction = when (selectedTabIndex) {
                            0 -> cloudTopBarMorph
                            1 -> channelCollapseProgress
                            else -> libraryCollapseProgress
                        }.coerceIn(0f, 1f)
                        MochyScrollBlurHeader(
                            scrollFraction = activeScrollFraction,
                            backdrop = backdrop,
                            animateFraction = false,
                            applyStatusBarsPadding = false,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            TopAppBar(
                                title = {
                                    if (selectedTabIndex == 0) {
                                        // Explore-style collapsed title: slides, scales, and blurs smoothly into place when scrolled
                                        Text(
                                            text = profileDisplayName,
                                            style = MaterialTheme.typography.titleMedium.copy(
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 18.sp,
                                            ),
                                            color = Color.White,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(10.dp))
                                                .clickable(enabled = cloudTopBarMorph > 0.35f) {
                                                    showAccountSwitcherSheet = true
                                                }
                                                .padding(horizontal = 4.dp, vertical = 2.dp)
                                                .graphicsLayer {
                                                    val m = cloudTopBarMorph.coerceIn(0f, 1f)
                                                    alpha = m
                                                    val scale = 0.90f + 0.10f * m
                                                    scaleX = scale
                                                    scaleY = scale
                                                    transformOrigin = TransformOrigin(0f, 0.5f)
                                                    translationY = with(density) { 10.dp.toPx() } * (1f - m)
                                                    val blurPx = (((1f - m) * 14f) / 3f).toInt() * 3f
                                                    renderEffect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && blurPx > 0.5f) {
                                                        createMochyElementBlurEffect(blurPx)
                                                    } else {
                                                        null
                                                    }
                                                }
                                        )
                                    } else if (selectedTabIndex == 1) {
                                        val p = channelCollapseProgress.coerceIn(0f, 1f)
                                        // Channels tab
                                        if (selectedChannel != null) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                modifier = Modifier.graphicsLayer {
                                                    val scale = 1f - 0.08f * p
                                                    scaleX = scale
                                                    scaleY = scale
                                                    transformOrigin = TransformOrigin(0f, 0.5f)
                                                    translationY = -4.dp.toPx() * (1f - p)
                                                    val blurPx = ((sin(p * PI.toFloat()) * 8f) / 3f).toInt() * 3f
                                                    renderEffect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && blurPx > 0.5f) {
                                                        createMochyElementBlurEffect(blurPx)
                                                    } else {
                                                        null
                                                    }
                                                }
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(36.dp)
                                                        .clip(RoundedCornerShape(11.dp))
                                                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f))
                                                        .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f), RoundedCornerShape(11.dp)),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    if (!selectedChannel.channel_photo.isNullOrEmpty()) {
                                                        val photoBytes = remember(selectedChannel.channel_photo) {
                                                            try {
                                                                Base64.decode(selectedChannel.channel_photo, Base64.DEFAULT)
                                                            } catch (e: Exception) { null }
                                                        }
                                                        if (photoBytes != null) {
                                                            val bitmap = remember(photoBytes) {
                                                                BitmapFactory.decodeByteArray(photoBytes, 0, photoBytes.size)
                                                            }
                                                            if (bitmap != null) {
                                                                Image(
                                                                    bitmap = bitmap.asImageBitmap(),
                                                                    contentDescription = "Channel Avatar",
                                                                    modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(11.dp)),
                                                                    contentScale = ContentScale.Crop
                                                                )
                                                            }
                                                        }
                                                    } else {
                                                        val fallbackTitle = resolveTelegramChannelTitle(
                                                            title = selectedChannel.channel_title,
                                                            username = selectedChannel.channel_username,
                                                        )
                                                        Text(
                                                            text = fallbackTitle.take(1).uppercase().ifEmpty { "C" },
                                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                            fontWeight = FontWeight.Bold,
                                                            style = MaterialTheme.typography.titleSmall
                                                        )
                                                    }
                                                }
                                                Column {
                                                    Text(
                                                        text = resolveTelegramChannelTitle(
                                                            title = selectedChannel.channel_title,
                                                            username = selectedChannel.channel_username,
                                                        ),
                                                        style = MaterialTheme.typography.titleMedium,
                                                        fontWeight = FontWeight.Bold,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    val formattedSubs = remember(selectedChannel.member_count) {
                                                        formatTelegramCountCompact(selectedChannel.member_count)
                                                    }
                                                    val displayVideoCount = if (channelVideos.isNotEmpty()) {
                                                        maxOf(selectedChannel.video_count, channelVideos.size)
                                                    } else {
                                                        selectedChannel.video_count
                                                    }
                                                    val channelHeaderSubtitle = if (displayVideoCount > 0) {
                                                        "$formattedSubs subscribers • $displayVideoCount ${if (displayVideoCount == 1) "video" else "videos"}"
                                                    } else {
                                                        "$formattedSubs subscribers"
                                                    }
                                                    Text(
                                                        text = channelHeaderSubtitle,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        fontSize = 10.sp,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }
                                        } else {
                                            Box(contentAlignment = Alignment.CenterStart) {
                                                val subAlpha = (1f - p * 1.8f).coerceIn(0f, 1f)
                                                Text(
                                                    text = "Channels",
                                                    style = MaterialTheme.typography.titleLarge,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.graphicsLayer {
                                                        translationY = -7.dp.toPx() * (1f - p)
                                                        val scale = 1f - 0.14f * p
                                                        scaleX = scale
                                                        scaleY = scale
                                                        transformOrigin = TransformOrigin(0f, 0.5f)
                                                        val blurPx = ((sin(p * PI.toFloat()) * 10f) / 3f).toInt() * 3f
                                                        renderEffect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && blurPx > 0.5f) {
                                                            createMochyElementBlurEffect(blurPx)
                                                        } else {
                                                            null
                                                        }
                                                    }
                                                )
                                                if (subAlpha > 0.001f) {
                                                    Text(
                                                        text = "Your Telegram feeds",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.74f),
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier.graphicsLayer {
                                                            alpha = subAlpha
                                                            translationY = 13.dp.toPx() - p * 6.dp.toPx()
                                                            val blurPx = ((p * 12f) / 3f).toInt() * 3f
                                                            renderEffect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && blurPx > 0.5f) {
                                                                createMochyElementBlurEffect(blurPx)
                                                            } else {
                                                                null
                                                            }
                                                        }
                                                    )
                                                }
                                            }
                                        }
                                    } else {
                                        // Library tab (original title with Explore-style blur + slide animation)
                                        val p = libraryCollapseProgress.coerceIn(0f, 1f)
                                        val subAlpha = (1f - p * 1.8f).coerceIn(0f, 1f)
                                        Box(contentAlignment = Alignment.CenterStart) {
                                            Text(
                                                text = "Telegram Library",
                                                style = MaterialTheme.typography.titleLarge,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.graphicsLayer {
                                                    translationY = -7.dp.toPx() * (1f - p)
                                                    val scale = 1f - 0.14f * p
                                                    scaleX = scale
                                                    scaleY = scale
                                                    transformOrigin = TransformOrigin(0f, 0.5f)
                                                    val blurPx = ((sin(p * PI.toFloat()) * 10f) / 3f).toInt() * 3f
                                                    renderEffect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && blurPx > 0.5f) {
                                                        createMochyElementBlurEffect(blurPx)
                                                    } else {
                                                        null
                                                    }
                                                }
                                            )
                                            if (subAlpha > 0.001f) {
                                                Text(
                                                    text = "Saved, liked & downloads",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.74f),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.graphicsLayer {
                                                        alpha = subAlpha
                                                        translationY = 13.dp.toPx() - p * 6.dp.toPx()
                                                        val blurPx = ((p * 12f) / 3f).toInt() * 3f
                                                        renderEffect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && blurPx > 0.5f) {
                                                            createMochyElementBlurEffect(blurPx)
                                                        } else {
                                                            null
                                                        }
                                                    }
                                                )
                                            }
                                        }
                                    }
                                },
                                navigationIcon = {
                                    val navBackAction = {
                                        if (selectedTabIndex == 1 && selectedChannel != null) {
                                            onSelectChannel(null)
                                        } else if (selectedTabIndex != 0) {
                                            selectedTabIndex = 0
                                        } else {
                                            onNavigateUp()
                                        }
                                    }
                                    if (selectedTabIndex == 0) {
                                        Box(modifier = Modifier.padding(start = 10.dp)) {
                                            MochiTopCircleButton(
                                                onClick = navBackAction,
                                                morph = cloudTopBarMorph,
                                            ) {
                                                Icon(
                                                    imageVector = NextIcons.ArrowBack,
                                                    contentDescription = "Back",
                                                    tint = Color.White,
                                                    modifier = Modifier.size(18.dp),
                                                )
                                            }
                                        }
                                    } else {
                                        IconButton(onClick = navBackAction) {
                                            Icon(imageVector = NextIcons.ArrowBack, contentDescription = "Back")
                                        }
                                    }
                                },
                                actions = {
                                    if (selectedTabIndex == 0) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier.padding(end = 10.dp),
                                        ) {
                                            MochiTopCircleButton(
                                                onClick = { isSearchActive = true },
                                                morph = cloudTopBarMorph,
                                            ) {
                                                Icon(
                                                    painter = painterResource(id = NextIcons.TelegramNavSearch),
                                                    contentDescription = "Search",
                                                    tint = Color.White,
                                                    modifier = Modifier.size(17.dp),
                                                )
                                            }
                                            Box {
                                                MochiTopCircleButton(
                                                    onClick = { showDownloadsSheet = true },
                                                    morph = cloudTopBarMorph,
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.ArrowDownward,
                                                        contentDescription = "Downloads",
                                                        tint = Color.White,
                                                        modifier = Modifier.size(17.dp),
                                                    )
                                                }
                                                if (activeDownloadTasks.isNotEmpty()) {
                                                    Box(
                                                        modifier = Modifier
                                                            .align(Alignment.TopEnd)
                                                            .offset(x = 3.dp, y = (-3).dp)
                                                            .clip(CircleShape)
                                                            .background(Color.White)
                                                            .padding(horizontal = 4.5.dp, vertical = 1.dp)
                                                    ) {
                                                        Text(
                                                            text = "${activeDownloadTasks.size}",
                                                            color = MochiTokens.SheetBackground,
                                                            fontSize = 9.sp,
                                                            fontWeight = FontWeight.Bold
                                                        )
                                                    }
                                                }
                                            }
                                            Box {
                                                var menuExpanded by remember { mutableStateOf(false) }
                                                MochiTopCircleButton(
                                                    onClick = { menuExpanded = true },
                                                    morph = cloudTopBarMorph,
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.MoreVert,
                                                        contentDescription = "More options",
                                                        tint = Color.White,
                                                        modifier = Modifier.size(18.dp),
                                                    )
                                                }
                                                if (menuExpanded) {
                                                    MochiActionBottomSheet(
                                                        onDismissRequest = { menuExpanded = false }
                                                    ) {
                                                        MochiActionSheetHeader(
                                                            title = profileDisplayName,
                                                            subtitle = "Telegram Cloud • Sync & tools",
                                                            leading = {
                                                                if (profileBitmap != null) {
                                                                    Image(
                                                                        bitmap = profileBitmap.asImageBitmap(),
                                                                        contentDescription = null,
                                                                        modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(10.dp)),
                                                                        contentScale = ContentScale.Crop,
                                                                    )
                                                                } else {
                                                                    Icon(
                                                                        painter = painterResource(id = NextIcons.TelegramMonochrome),
                                                                        contentDescription = null,
                                                                        tint = Color.White,
                                                                        modifier = Modifier.size(20.dp),
                                                                    )
                                                                }
                                                            }
                                                        )
                                                        Row(
                                                            modifier = Modifier.fillMaxWidth(),
                                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                                        ) {
                                                            MochiQuickActionTile(
                                                                label = "Switch Account",
                                                                icon = Icons.Rounded.Person,
                                                                onClick = {
                                                                    menuExpanded = false
                                                                    showAccountSwitcherSheet = true
                                                                },
                                                                modifier = Modifier.weight(1f)
                                                            )
                                                            MochiQuickActionTile(
                                                                label = "Refresh",
                                                                painter = painterResource(id = NextIcons.TelegramNavRefresh),
                                                                onClick = {
                                                                    menuExpanded = false
                                                                    onRefresh()
                                                                },
                                                                modifier = Modifier.weight(1f)
                                                            )
                                                        }
                                                        MochiActionSheetRow(
                                                            title = "Sort & Filter",
                                                            subtitle = "Order by date, size, or name",
                                                            painter = painterResource(id = NextIcons.TelegramNavSort),
                                                            onClick = {
                                                                menuExpanded = false
                                                                showSortDialog = true
                                                            }
                                                        )
                                                        MochiActionSheetRow(
                                                            title = "Telegram Cloud Settings",
                                                            subtitle = "Auto-downloads, storage & playback options",
                                                            icon = Icons.Rounded.Settings,
                                                            onClick = {
                                                                menuExpanded = false
                                                                showCloudSettingsSheet = true
                                                            }
                                                        )
                                                        MochiActionSheetRow(
                                                            title = "Data and Storage",
                                                            subtitle = "Manage disk cache & auto-download",
                                                            icon = Icons.Rounded.Storage,
                                                            onClick = {
                                                                menuExpanded = false
                                                                onOpenStorageSettings()
                                                            }
                                                        )
                                                        MochiActionSheetRow(
                                                            title = "Watch Later Queue",
                                                            icon = Icons.Rounded.Schedule,
                                                            onClick = {
                                                                menuExpanded = false
                                                                showWatchLaterSheet = true
                                                            }
                                                        )
                                                        MochiActionSheetRow(
                                                            title = "Join Watch Party",
                                                            subtitle = "Watch synchronously with a room code",
                                                            icon = Icons.Rounded.LiveTv,
                                                            onClick = {
                                                                menuExpanded = false
                                                                onJoinWatchPartyClick()
                                                            }
                                                        )
                                                        MochiActionSheetRow(
                                                            title = "Turbo & Channel Boost (/boost)",
                                                            subtitle = "Speed booster & telegram boost link",
                                                            icon = Icons.Rounded.RocketLaunch,
                                                            onClick = {
                                                                menuExpanded = false
                                                                if (selectedChannel != null) {
                                                                    boostChannelTarget = selectedChannel
                                                                } else {
                                                                    isTurboBoostActive = !isTurboBoostActive
                                                                }
                                                            }
                                                        )
                                                        MochiActionSheetRow(
                                                            title = "Guides & Bot (/learn)",
                                                            subtitle = "Telegram bot tutorials & commands",
                                                            icon = Icons.Rounded.School,
                                                            onClick = {
                                                                menuExpanded = false
                                                                uriHandler.openUri("https://t.me/kryptonplayerbot?start=learn")
                                                            }
                                                        )
                                                        MochiActionSheetRow(
                                                            title = "Disconnect Account",
                                                            painter = painterResource(id = NextIcons.TelegramLinkBroken),
                                                            isDestructive = true,
                                                            onClick = {
                                                                menuExpanded = false
                                                                onDisconnect()
                                                            }
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    } else {
                                        // Channels Tab Actions
                                        if (selectedChannel != null) {
                                            IconButton(onClick = { searchUiMode = SearchUiMode.LIST }) {
                                                Icon(
                                                    painter = painterResource(id = NextIcons.TelegramNavSearch),
                                                    contentDescription = "Search",
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        } else {
                                            IconButton(onClick = { showAddChannelDialog = true }) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Add,
                                                    contentDescription = "Add Channel",
                                                    tint = Color.White
                                                )
                                            }
                                        }
                                        IconButton(onClick = { showDownloadsSheet = true }) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = Icons.Rounded.ArrowDownward,
                                                    contentDescription = "Downloads",
                                                    tint = if (activeDownloadTasks.isNotEmpty()) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(22.dp)
                                                )
                                                if (activeDownloadTasks.isNotEmpty()) {
                                                    Box(
                                                        modifier = Modifier
                                                            .align(Alignment.TopEnd)
                                                            .offset(x = 6.dp, y = (-4).dp)
                                                            .clip(CircleShape)
                                                            .background(Color.White)
                                                            .padding(horizontal = 4.5.dp, vertical = 1.dp)
                                                    ) {
                                                        Text(
                                                            text = "${activeDownloadTasks.size}",
                                                            color = MochiTokens.SheetBackground,
                                                            fontSize = 9.sp,
                                                            fontWeight = FontWeight.Bold
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                        Box {
                                            var channelMenuExpanded by remember { mutableStateOf(false) }
                                            IconButton(onClick = { channelMenuExpanded = true }) {
                                                Icon(
                                                    imageVector = Icons.Rounded.MoreVert,
                                                    contentDescription = "More options",
                                                    tint = Color.White.copy(alpha = 0.85f)
                                                )
                                            }
                                            if (channelMenuExpanded) {
                                                MochiActionBottomSheet(
                                                    onDismissRequest = { channelMenuExpanded = false }
                                                ) {
                                                    MochiActionSheetHeader(
                                                        title = selectedChannel?.let {
                                                            resolveTelegramChannelTitle(it.channel_title, it.channel_username)
                                                        } ?: "Telegram Channels",
                                                        subtitle = if (selectedChannel != null) "Channel feed & tools" else "${channels.size} channels",
                                                        leading = {
                                                            Icon(
                                                                imageVector = Icons.Rounded.ChatBubbleOutline,
                                                                contentDescription = null,
                                                                tint = Color.White,
                                                                modifier = Modifier.size(21.dp)
                                                            )
                                                        }
                                                    )
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                                    ) {
                                                        MochiQuickActionTile(
                                                            label = "Refresh",
                                                            painter = painterResource(id = NextIcons.TelegramNavRefresh),
                                                            onClick = {
                                                                channelMenuExpanded = false
                                                                onRefresh()
                                                            },
                                                            modifier = Modifier.weight(1f)
                                                        )
                                                        MochiQuickActionTile(
                                                            label = "Add Channel",
                                                            icon = Icons.Rounded.Add,
                                                            onClick = {
                                                                channelMenuExpanded = false
                                                                showAddChannelDialog = true
                                                            },
                                                            modifier = Modifier.weight(1f)
                                                        )
                                                    }
                                                    MochiActionSheetRow(
                                                        title = "Telegram Cloud Settings",
                                                        subtitle = "Auto-downloads, storage & playback options",
                                                        icon = Icons.Rounded.Settings,
                                                        onClick = {
                                                            channelMenuExpanded = false
                                                            showCloudSettingsSheet = true
                                                        }
                                                    )
                                                    MochiActionSheetRow(
                                                        title = "Data and Storage",
                                                        subtitle = "Manage disk cache & auto-download",
                                                        icon = Icons.Rounded.Storage,
                                                        onClick = {
                                                            channelMenuExpanded = false
                                                            onOpenStorageSettings()
                                                        }
                                                    )
                                                    MochiActionSheetRow(
                                                        title = "Watch Later Queue",
                                                        subtitle = "Manage background & offline downloads",
                                                        icon = Icons.Rounded.Schedule,
                                                        onClick = {
                                                            channelMenuExpanded = false
                                                            showWatchLaterSheet = true
                                                        }
                                                    )
                                                    if (selectedChannel != null) {
                                                        MochiActionSheetRow(
                                                            title = "Go to Top",
                                                            icon = NextIcons.ArrowUpward,
                                                            onClick = {
                                                                channelMenuExpanded = false
                                                                scrollToTopTrigger = true
                                                            }
                                                        )
                                                    }
                                                    if (channels.isNotEmpty()) {
                                                        MochiActionSheetRow(
                                                            title = "Switch Channel",
                                                            icon = Icons.Rounded.ChatBubbleOutline,
                                                            onClick = {
                                                                channelMenuExpanded = false
                                                                showSwitchChannelSheet = true
                                                            }
                                                        )
                                                    }
                                                    if (selectedChannel != null) {
                                                        MochiActionSheetRow(
                                                            title = "Boost Channel (/boost)",
                                                            subtitle = "Open official Telegram boost link",
                                                            icon = Icons.Rounded.RocketLaunch,
                                                            onClick = {
                                                                channelMenuExpanded = false
                                                                boostChannelTarget = selectedChannel
                                                            }
                                                        )
                                                        MochiActionSheetRow(
                                                            title = "Guides & Bot (/learn)",
                                                            subtitle = "Telegram bot tutorials & commands",
                                                            icon = Icons.Rounded.School,
                                                            onClick = {
                                                                channelMenuExpanded = false
                                                                uriHandler.openUri("https://t.me/kryptonplayerbot?start=learn")
                                                            }
                                                        )
                                                        MochiActionSheetRow(
                                                            title = "Remove Current Channel",
                                                            icon = Icons.Rounded.DeleteOutline,
                                                            isDestructive = true,
                                                            onClick = {
                                                                channelMenuExpanded = false
                                                                channelToRemoveConfirm = selectedChannel
                                                            }
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                        }
                                    },
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = Color.Transparent,
                                scrolledContainerColor = Color.Transparent
                            ),
                            scrollBehavior = scrollBehavior
                        )
                    }
                }
            },
            bottomBar = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Floating Bottom Navigation Bar + side action circles
        if (!isSearchActive && !isSelectionMode && searchUiMode == SearchUiMode.NONE) {
            val currentVideos2 = (uiState as? TelegramUiState.Success)?.videos ?: emptyList()
            val hasVideos2 = if (selectedTabIndex == 0) {
                currentVideos2.isNotEmpty()
            } else if (selectedTabIndex == 1) {
                selectedChannel != null && channelVideos.isNotEmpty()
            } else {
                viewModel.likedVideos.collectAsState().value.isNotEmpty() || currentVideos2.isNotEmpty()
            }
            val resolvedCloudRecent2 = remember(currentVideos2, playbackProgressMap) {
                resolveTelegramRecentOrContinue(currentVideos2, playbackProgressMap)
            }
            val resolvedChannelRecent2 = remember(channelVideos, playbackProgressMap) {
                resolveTelegramRecentOrContinue(channelVideos, playbackProgressMap)
            }
            val continueWatchingVideo2 = if (selectedTabIndex == 0) {
                resolvedCloudRecent2?.first ?: continueWatchingCloudVideo ?: currentVideos2.firstOrNull()
            } else if (selectedTabIndex == 1) {
                resolvedChannelRecent2?.first ?: continueWatchingChannelVideo ?: channelVideos.firstOrNull()
            } else {
                resolvedCloudRecent2?.first ?: continueWatchingCloudVideo ?: currentVideos2.firstOrNull()
            }

            val density = androidx.compose.ui.platform.LocalDensity.current
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val navAvailableWidthDp = maxWidth.value
                val isCompactNavWidth = navAvailableWidthDp < 410f
                val navFabSize = when {
                    navAvailableWidthDp < 340f -> 42.dp
                    navAvailableWidthDp < 375f -> 46.dp
                    isCompactNavWidth -> 50.dp
                    else -> 56.dp
                }
                val navHorizontalPad = when {
                    navAvailableWidthDp < 340f -> 8.dp
                    navAvailableWidthDp < 375f -> 10.dp
                    isCompactNavWidth -> 12.dp
                    else -> 16.dp
                }
                val navGap = when {
                    navAvailableWidthDp < 340f -> 6.dp
                    isCompactNavWidth -> 8.dp
                    else -> 10.dp
                }
                val navIconSize = when {
                    navAvailableWidthDp < 340f -> 17.dp
                    isCompactNavWidth -> 18.dp
                    else -> 20.dp
                }
                val rawNavLabelSp = when {
                    navAvailableWidthDp < 340f -> 8.0f
                    navAvailableWidthDp < 375f -> 8.5f
                    else -> 9.0f
                }
                val navLabelScaleCap = density.fontScale.coerceIn(1f, 1.15f) / density.fontScale.coerceAtLeast(1f)
                val navLabelFontSize = (rawNavLabelSp * navLabelScaleCap).sp
                val navPillShape = RoundedCornerShape(navFabSize / 2)
                val navTabShape = RoundedCornerShape(((navFabSize - 8.dp) / 2).coerceAtLeast(16.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = navHorizontalPad)
                        .padding(bottom = 16.dp + if (isMiniPlayerVisible) 80.dp else 0.dp),
                    horizontalArrangement = Arrangement.spacedBy(navGap, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                // Left circle: Continue Watching in Mochi Obsidian Glass
                val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
                if (continueWatchingVideo2 != null) {
                    Box(
                        modifier = Modifier
                            .size(navFabSize)
                            .shadow(
                                elevation = 8.dp,
                                shape = CircleShape,
                                spotColor = Color.Black.copy(alpha = 0.4f),
                            )
                            .clip(CircleShape)
                            .then(
                                if (backdrop != null) {
                                    Modifier.drawInteractiveGlass(
                                        isDark = isDark,
                                        backdrop = backdrop,
                                        layer = null,
                                        luminance = { 0.5f },
                                        shape = CircleShape,
                                        interaction = continueFabInteraction,
                                        minScrim = 0.14f,
                                        maxScrim = 0.36f,
                                    )
                                } else {
                                    Modifier.background(MochiTokens.CardSurface.copy(alpha = 0.88f))
                                }
                            )
                            .border(
                                width = 0.85.dp,
                                color = Color.White.copy(alpha = 0.18f),
                                shape = CircleShape,
                            )
                            .tvFocusable(shape = CircleShape)
                            .bouncyPress()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {
                                    onPlayVideo(
                                        viewModel.getPlayableUri(continueWatchingVideo2),
                                        continueWatchingVideo2.nameWithExtension
                                    )
                                }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(id = NextIcons.ContinuePlay),
                            contentDescription = "Continue Playing",
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                } else if (!isCompactNavWidth && hasVideos2) {
                    Spacer(modifier = Modifier.size(navFabSize))
                }

                // Centre: My Cloud | Channels | Library nav pill (Mochi Monochrome Pill)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(navFabSize),
                    contentAlignment = Alignment.Center,
                ) {
                    BoxWithConstraints(
                        modifier = Modifier
                            .widthIn(max = 308.dp)
                            .fillMaxWidth()
                            .fillMaxHeight()
                        .drawInteractiveGlass(
                            isDark = true,
                            backdrop = backdrop,
                            layer = null,
                            luminance = { 0.5f },
                            shape = navPillShape,
                            interaction = pillInteraction,
                        )
                        .border(
                            width = 0.85.dp,
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = 0.24f),
                                    Color.White.copy(alpha = 0.08f),
                                ),
                            ),
                            shape = navPillShape,
                        )
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    val tabWidth = ((maxWidth - 2.dp) / 3f).coerceAtLeast(0.dp)
                    val indicatorOffset by animateDpAsState(
                        targetValue = (tabWidth + 1.dp) * selectedTabIndex,
                        animationSpec = spring(
                            dampingRatio = 0.86f,
                            stiffness = 480f,
                        ),
                        label = "cloudTabIndicatorOffset",
                    )

                    Box(
                        modifier = Modifier
                            .width(tabWidth)
                            .fillMaxHeight()
                            .graphicsLayer {
                                translationX = indicatorOffset.toPx()
                            }
                            .clip(navTabShape)
                            .background(Color.White.copy(alpha = 0.14f))
                            .border(
                                width = 0.7.dp,
                                color = Color.White.copy(alpha = 0.22f),
                                shape = navTabShape,
                            ),
                    )

                    Row(
                        modifier = Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // My Cloud Button
                        val cloudColor by animateColorAsState(
                            targetValue = if (selectedTabIndex == 0) Color.White else MochiTokens.SubtleText,
                            animationSpec = spring(stiffness = 520f),
                            label = "cloudTabColor",
                        )
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(navTabShape)
                                .tvFocusable(shape = navTabShape)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = { selectedTabIndex = 0 }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Cloud,
                                    contentDescription = "My Cloud",
                                    tint = cloudColor,
                                    modifier = Modifier.size(navIconSize)
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "My Cloud",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (selectedTabIndex == 0) FontWeight.Bold else FontWeight.Medium,
                                    color = cloudColor,
                                    fontSize = navLabelFontSize,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        // Divider
                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .height(18.dp)
                                .background(Color.White.copy(alpha = 0.10f))
                        )

                        // Channels Button
                        val channelsColor by animateColorAsState(
                            targetValue = if (selectedTabIndex == 1) Color.White else MochiTokens.SubtleText,
                            animationSpec = spring(stiffness = 520f),
                            label = "channelsTabColor",
                        )
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(navTabShape)
                                .tvFocusable(shape = navTabShape)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = {
                                        if (selectedTabIndex == 1) {
                                            if (selectedChannel != null) {
                                                onSelectChannel(null)
                                            } else {
                                                coroutineScope.launch {
                                                    channelLazyListState.animateScrollToItem(0)
                                                }
                                            }
                                        } else {
                                            selectedTabIndex = 1
                                            onSelectChannel(null)
                                        }
                                    }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ChatBubbleOutline,
                                    contentDescription = "Channels",
                                    tint = channelsColor,
                                    modifier = Modifier.size((navIconSize - 1.dp).coerceAtLeast(16.dp))
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "Channels",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (selectedTabIndex == 1) FontWeight.Bold else FontWeight.Medium,
                                    color = channelsColor,
                                    fontSize = navLabelFontSize,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        // Divider
                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .height(18.dp)
                                .background(Color.White.copy(alpha = 0.10f))
                        )

                        // Library Button
                        val libraryColor by animateColorAsState(
                            targetValue = if (selectedTabIndex == 2) Color.White else MochiTokens.SubtleText,
                            animationSpec = spring(stiffness = 520f),
                            label = "libraryTabColor",
                        )
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(navTabShape)
                                .tvFocusable(shape = navTabShape)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = { selectedTabIndex = 2 }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.VideoLibrary,
                                    contentDescription = "Library",
                                    tint = libraryColor,
                                    modifier = Modifier.size((navIconSize - 1.dp).coerceAtLeast(16.dp))
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "Library",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (selectedTabIndex == 2) FontWeight.Bold else FontWeight.Medium,
                                    color = libraryColor,
                                    fontSize = navLabelFontSize,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    }
                }

                // Right circle: Reels in Mochi Obsidian Glass
                if (hasVideos2) {
                    Box(
                        modifier = Modifier
                            .size(navFabSize)
                            .shadow(
                                elevation = 8.dp,
                                shape = CircleShape,
                                spotColor = Color.Black.copy(alpha = 0.4f),
                            )
                            .clip(CircleShape)
                            .then(
                                if (backdrop != null) {
                                    Modifier.drawInteractiveGlass(
                                        isDark = isDark,
                                        backdrop = backdrop,
                                        layer = null,
                                        luminance = { 0.5f },
                                        shape = CircleShape,
                                        interaction = reelsFabInteraction,
                                        minScrim = 0.14f,
                                        maxScrim = 0.36f,
                                    )
                                } else {
                                    Modifier.background(MochiTokens.CardSurface.copy(alpha = 0.88f))
                                }
                            )
                            .border(
                                width = 0.85.dp,
                                color = Color.White.copy(alpha = 0.18f),
                                shape = CircleShape,
                            )
                            .tvFocusable(shape = CircleShape)
                            .bouncyPress()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {
                                    if (selectedTabIndex == 0) {
                                        onReelsClick(currentVideos2, 0, "Telegram Cloud")
                                    } else if (selectedTabIndex == 1) {
                                        onReelsClick(channelVideos, 0, selectedChannel?.channel_title ?: "Channel Videos")
                                    } else {
                                        val liked = viewModel.likedVideos.value
                                        onReelsClick(if (liked.isNotEmpty()) liked else currentVideos2, 0, "Liked Reels")
                                    }
                                }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(id = NextIcons.Reel),
                            contentDescription = "Reels",
                            tint = Color.White,
                            modifier = Modifier.size(if (isCompactNavWidth) 21.dp else 24.dp)
                        )
                    }
                    } else if (!isCompactNavWidth && continueWatchingVideo2 != null) {
                        Spacer(modifier = Modifier.size(navFabSize))
                    }
                }
            }
        }

                    }
                },
            ) { paddingValues ->
                val scaffoldBottomInset = paddingValues.calculateBottomPadding() + if (isMiniPlayerVisible) 80.dp else 0.dp
                val dynamicListBottomPadding = listBottomPadding + scaffoldBottomInset
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .layerBackdrop(backdrop)
                ) {
                    if (selectedTabIndex == 0) {

                        val isRefreshing = (uiState as? TelegramUiState.Success)?.isRefreshing == true
                        val pullToRefreshState = androidx.compose.material3.pulltorefresh.rememberPullToRefreshState()
                        
                        PullToRefreshBox(
                            isRefreshing = isRefreshing,
                            onRefresh = onRefresh,
                            modifier = Modifier.fillMaxSize(),
                            state = pullToRefreshState,
                            indicator = {
                                PullToRefreshDefaults.IndicatorBox(
                                    state = pullToRefreshState,
                                    isRefreshing = isRefreshing,
                                    modifier = Modifier
                                        .align(Alignment.TopCenter)
                                        .padding(top = paddingValues.calculateTopPadding())
                                        .size(56.dp),
                                    containerColor = MochiTokens.ElevatedSurface.copy(alpha = 0.92f),
                                ) {
                                    LoadingIndicator(
                                        modifier = Modifier
                                            .align(Alignment.Center)
                                            .size(28.dp),
                                        color = Color.White,
                                    )
                                }
                            }
                        ) {
                            when (uiState) {
                                is TelegramUiState.Loading -> {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(top = paddingValues.calculateTopPadding()),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(16.dp)
                                        ) {
                                            LoadingIndicator(
                                                modifier = Modifier.size(56.dp),
                                                color = MaterialTheme.colorScheme.primary,
                                            )
                                            Text(
                                                text = "Loading...",
                                                style = MaterialTheme.typography.bodyLarge,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                                is TelegramUiState.Error -> {
                                    Text(
                                        text = "Error: ${uiState.message}",
                                        color = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.align(Alignment.Center)
                                    )
                                }
                                is TelegramUiState.Success -> {
                                    val distinctVideos = remember(uiState.videos) { uiState.videos.distinctBy { it.id } }
                                    val filteredVideos = remember(distinctVideos, showDownloadedOnly, downloadedKeys) {
                                        if (showDownloadedOnly) {
                                            distinctVideos.filter { video ->
                                                viewModel.isVideoDownloaded(video, downloadedKeys)
                                            }
                                        } else {
                                            distinctVideos
                                        }
                                    }
                                    val currentDownloadedCount = remember(distinctVideos, downloadedKeys) {
                                        distinctVideos.count { viewModel.isVideoDownloaded(it, downloadedKeys) }
                                    }
                                    val currentTotalBytes = remember(distinctVideos) {
                                        distinctVideos.sumOf { it.size.coerceAtLeast(0L) }
                                    }
                                    val isUnfilteredCloudList = !showDownloadedOnly && searchQuery.isBlank() && cloudTypedQuery.isBlank()
                                    LaunchedEffect(isUnfilteredCloudList, distinctVideos.size, currentDownloadedCount, currentTotalBytes) {
                                        if (isUnfilteredCloudList) {
                                            cachedFullCloudCount = distinctVideos.size
                                            cachedFullCloudDownloadedCount = currentDownloadedCount
                                            cachedFullCloudBytes = currentTotalBytes
                                        }
                                    }
                                    val totalFiles = if (isUnfilteredCloudList || cachedFullCloudCount == 0) {
                                        distinctVideos.size
                                    } else {
                                        cachedFullCloudCount
                                    }
                                    val downloadedCount = if (isUnfilteredCloudList) {
                                        currentDownloadedCount
                                    } else if (showDownloadedOnly) {
                                        filteredVideos.size
                                    } else {
                                        cachedFullCloudDownloadedCount
                                    }
                                    val totalBytes = if (isUnfilteredCloudList || cachedFullCloudBytes == 0L) {
                                        currentTotalBytes
                                    } else {
                                        cachedFullCloudBytes
                                    }
                                    val formattedTotalSize = remember(totalBytes) {
                                        if (totalBytes > 0L) formatCloudBytes(totalBytes) else ""
                                    }
                                    val resolvedCloudSpotlight = remember(distinctVideos, playbackProgressMap) {
                                        resolveTelegramRecentOrContinue(distinctVideos, playbackProgressMap)
                                    }
                                    val featuredVideo = remember(resolvedCloudSpotlight, continueWatchingCloudVideo, distinctVideos) {
                                        resolvedCloudSpotlight?.first ?: continueWatchingCloudVideo ?: distinctVideos.firstOrNull()
                                    }
                                    val featuredLabel = resolvedCloudSpotlight?.second
                                        ?: if (continueWatchingCloudVideo != null) "Continue watching" else "Latest upload"

                                    Box(modifier = Modifier.fillMaxSize()) {
                                        if (isMyCloudHeroActive) {
                                            MochiProfileHeroBanner(
                                                bitmap = profileBitmap,
                                                height = heroBannerHeight,
                                                scrollProgress = { cloudScrollProgress },
                                                backgroundColor = heroBgColor,
                                            )
                                        }

                                        LazyColumn(
                                            state = cloudLazyListState,
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .then(
                                                    if (isMyCloudHeroActive) Modifier
                                                    else Modifier.padding(top = paddingValues.calculateTopPadding())
                                                ),
                                            contentPadding = PaddingValues(bottom = dynamicListBottomPadding)
                                        ) {
                                            if (isMyCloudHeroActive) {
                                                // Mochi Artist-style full-bleed profile hero foreground
                                                item(key = "mochy_my_cloud_hero") {
                                                    Column(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .padding(top = (heroBannerHeight * 0.50f).coerceAtLeast(165.dp))
                                                            .padding(horizontal = 22.dp)
                                                    ) {
                                                        Text(
                                                            text = profileDisplayName,
                                                            style = MaterialTheme.typography.displaySmall.copy(
                                                                fontSize = 36.sp,
                                                                lineHeight = 40.sp,
                                                                fontWeight = FontWeight.Bold,
                                                                letterSpacing = (-0.8).sp,
                                                            ),
                                                            color = Color.White,
                                                            maxLines = 2,
                                                            overflow = TextOverflow.Ellipsis,
                                                            modifier = Modifier
                                                                .clip(RoundedCornerShape(8.dp))
                                                                .clickable { showAccountSwitcherSheet = true },
                                                        )
                                                        Spacer(modifier = Modifier.height(5.dp))
                                                        Row(
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                            modifier = Modifier
                                                                .clip(RoundedCornerShape(6.dp))
                                                                .clickable { showAccountSwitcherSheet = true },
                                                        ) {
                                                            Icon(
                                                                painter = painterResource(id = NextIcons.TelegramMonochrome),
                                                                contentDescription = null,
                                                                tint = Color.White.copy(alpha = 0.84f),
                                                                modifier = Modifier.size(13.dp),
                                                            )
                                                            val statsLine = remember(totalFiles, formattedTotalSize, downloadedCount) {
                                                                buildList {
                                                                    add("Telegram Cloud")
                                                                    add("$totalFiles ${if (totalFiles == 1) "video" else "videos"}")
                                                                    if (formattedTotalSize.isNotEmpty()) add(formattedTotalSize)
                                                                    if (downloadedCount > 0) add("$downloadedCount offline")
                                                                }.joinToString(" • ")
                                                            }
                                                            Text(
                                                                text = statsLine,
                                                                style = MaterialTheme.typography.bodySmall.copy(
                                                                    fontWeight = FontWeight.SemiBold,
                                                                    fontSize = 12.sp,
                                                                ),
                                                                color = Color.White.copy(alpha = 0.72f),
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis,
                                                            )
                                                        }
                                                        Spacer(modifier = Modifier.height(14.dp))
                                                        // Mochi frosted matte silver Play Pill + Circle Actions
                                                        Row(
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(9.dp),
                                                        ) {
                                                            val canPlay = distinctVideos.isNotEmpty()
                                                            Row(
                                                                verticalAlignment = Alignment.CenterVertically,
                                                                modifier = Modifier
                                                                    .height(35.dp)
                                                                    .clip(RoundedCornerShape(50))
                                                                    .background(Color.White.copy(alpha = if (canPlay) 0.68f else 0.28f))
                                                                    .then(if (canPlay) Modifier.bouncyPress() else Modifier)
                                                                    .clickable(
                                                                        enabled = canPlay,
                                                                        interactionSource = remember { MutableInteractionSource() },
                                                                        indication = null,
                                                                        onClick = {
                                                                            val target = featuredVideo ?: distinctVideos.firstOrNull()
                                                                            if (target != null) {
                                                                                onPlayVideo(viewModel.getPlayableUri(target), target.nameWithExtension)
                                                                            }
                                                                        },
                                                                    )
                                                                    .padding(start = 17.dp, end = 19.dp),
                                                            ) {
                                                                Icon(
                                                                    imageVector = Icons.Rounded.PlayArrow,
                                                                    contentDescription = null,
                                                                    tint = Color(0xFF1F1F23),
                                                                    modifier = Modifier.size(18.dp),
                                                                )
                                                                Spacer(modifier = Modifier.width(6.dp))
                                                                Text(
                                                                    text = "Play",
                                                                    style = MaterialTheme.typography.labelLarge.copy(
                                                                        fontSize = 15.sp,
                                                                        fontWeight = FontWeight.Bold,
                                                                        letterSpacing = (-0.3).sp,
                                                                    ),
                                                                    color = Color(0xFF1F1F23),
                                                                )
                                                            }
                                                            MochiHeroCircleAction(
                                                                enabled = canPlay,
                                                                onClick = {
                                                                    val picked = distinctVideos.randomOrNull()
                                                                    if (picked != null) {
                                                                        onPlayVideo(viewModel.getPlayableUri(picked), picked.nameWithExtension)
                                                                    }
                                                                },
                                                            ) {
                                                                Icon(
                                                                    imageVector = Icons.Rounded.Shuffle,
                                                                    contentDescription = "Shuffle Play",
                                                                    tint = Color(0xFF1F1F23),
                                                                    modifier = Modifier.size(16.dp),
                                                                )
                                                            }
                                                            MochiHeroCircleAction(
                                                                enabled = canPlay,
                                                                onClick = {
                                                                    onReelsClick(distinctVideos, 0, "Telegram Cloud")
                                                                },
                                                            ) {
                                                                Icon(
                                                                    painter = painterResource(id = NextIcons.Reel),
                                                                    contentDescription = "Reels Mode",
                                                                    tint = Color(0xFF1F1F23),
                                                                    modifier = Modifier.size(16.dp),
                                                                )
                                                            }
                                                            MochiHeroCircleAction(
                                                                onClick = { showAccountSwitcherSheet = true },
                                                            ) {
                                                                Icon(
                                                                    imageVector = Icons.Rounded.Person,
                                                                    contentDescription = "Switch Account",
                                                                    tint = Color(0xFF1F1F23),
                                                                    modifier = Modifier.size(16.dp),
                                                                )
                                                            }
                                                        }
                                                    }
                                                }

                                                // Mochi Spotlight Card ("New release" -> "Continue watching" / "Latest in cloud")
                                                if (featuredVideo != null) {
                                                    item(key = "mochy_cloud_spotlight") {
                                                        val featuredProgress = downloadProgressMap[featuredVideo.externalId ?: ""]
                                                            ?: downloadProgressMap[featuredVideo.id.toString()]
                                                            ?: downloadProgressMap[featuredVideo.nameWithExtension]
                                                        val isFeaturedDownloaded = remember(featuredVideo, featuredProgress, downloadedKeys) {
                                                            viewModel.isVideoDownloaded(featuredVideo, downloadedKeys)
                                                        }
                                                        val featuredExt = remember(featuredVideo.nameWithExtension) {
                                                            featuredVideo.nameWithExtension.substringAfterLast('.', "").uppercase()
                                                        }
                                                        val spotlightStreamUri = remember(featuredVideo.uriString) {
                                                            try { Uri.parse(featuredVideo.uriString) } catch (_: Exception) { null }
                                                        }
                                                        val spotThumbId = spotlightStreamUri?.getQueryParameter("thumbFileId")
                                                            ?: (featuredVideo.artworkUri?.substringAfterLast("/api/thumbnail/")?.takeIf { it.isNotEmpty() && !it.startsWith("http") })
                                                            ?: if (featuredVideo.isImage) spotlightStreamUri?.getQueryParameter("fileId") else null

                                                        Box(
                                                            modifier = Modifier
                                                                .fillMaxWidth()
                                                                .padding(horizontal = 22.dp)
                                                                .padding(top = 18.dp)
                                                                .clip(RoundedCornerShape(20.dp))
                                                                .background(Color.White.copy(alpha = 0.08f))
                                                                .border(1.dp, Color.White.copy(alpha = 0.13f), RoundedCornerShape(20.dp))
                                                                .clickable {
                                                                    onPlayVideo(viewModel.getPlayableUri(featuredVideo), featuredVideo.nameWithExtension)
                                                                }
                                                                .padding(horizontal = 15.dp, vertical = 12.dp),
                                                        ) {
                                                            Column(modifier = Modifier.fillMaxWidth()) {
                                                                Row(
                                                                    verticalAlignment = Alignment.CenterVertically,
                                                                    modifier = Modifier.fillMaxWidth(),
                                                                ) {
                                                                    Text(
                                                                        text = featuredLabel,
                                                                        style = MaterialTheme.typography.labelMedium.copy(
                                                                            fontWeight = FontWeight.SemiBold,
                                                                            fontSize = 12.5.sp,
                                                                        ),
                                                                        color = Color.White,
                                                                        maxLines = 1,
                                                                        modifier = Modifier.weight(1f),
                                                                    )
                                                                    Text(
                                                                        text = featuredVideo.formattedFileSize,
                                                                        style = MaterialTheme.typography.labelSmall.copy(
                                                                            fontWeight = FontWeight.SemiBold,
                                                                            fontSize = 11.sp,
                                                                        ),
                                                                        color = Color.White.copy(alpha = 0.68f),
                                                                        maxLines = 1,
                                                                    )
                                                                }
                                                                Spacer(modifier = Modifier.height(8.dp))
                                                                Row(
                                                                    verticalAlignment = Alignment.CenterVertically,
                                                                    modifier = Modifier.fillMaxWidth(),
                                                                ) {
                                                                    Box(
                                                                        modifier = Modifier
                                                                            .size(46.dp)
                                                                            .clip(RoundedCornerShape(9.dp))
                                                                            .background(MochiTokens.ElevatedSurface),
                                                                    ) {
                                                                        TelegramAsyncImage(
                                                                            thumbFileId = spotThumbId,
                                                                            chatId = spotlightStreamUri?.getQueryParameter("chatId")?.toLongOrNull(),
                                                                            messageId = spotlightStreamUri?.getQueryParameter("messageId")?.toLongOrNull(),
                                                                            fallbackUrl = featuredVideo.artworkUri,
                                                                            contentDescription = null,
                                                                            modifier = Modifier.fillMaxSize(),
                                                                            contentScale = ContentScale.Crop,
                                                                            tdlibMediaResolver = viewModel.tdlibMediaResolver,
                                                                            imageDiskCache = viewModel.imageDiskCache,
                                                                        )
                                                                    }
                                                                    Column(
                                                                        modifier = Modifier
                                                                            .weight(1f)
                                                                            .padding(horizontal = 11.dp),
                                                                    ) {
                                                                        Text(
                                                                            text = featuredVideo.displayName.ifBlank { featuredVideo.nameWithExtension },
                                                                            style = MaterialTheme.typography.bodyLarge.copy(
                                                                                fontSize = 15.sp,
                                                                                fontWeight = FontWeight.Bold,
                                                                            ),
                                                                            color = Color.White,
                                                                            maxLines = 1,
                                                                            overflow = TextOverflow.Ellipsis,
                                                                        )
                                                                        Text(
                                                                            text = listOfNotNull(
                                                                                featuredExt.takeIf { it.isNotEmpty() },
                                                                                featuredVideo.formattedDuration.takeIf { it.isNotEmpty() },
                                                                                if (isFeaturedDownloaded) "Offline" else "Stream",
                                                                            ).joinToString(" • "),
                                                                            style = MaterialTheme.typography.bodySmall.copy(
                                                                                fontSize = 11.5.sp,
                                                                                fontWeight = FontWeight.Medium,
                                                                            ),
                                                                            color = Color.White.copy(alpha = 0.60f),
                                                                            maxLines = 1,
                                                                            overflow = TextOverflow.Ellipsis,
                                                                        )
                                                                    }
                                                                    MochiHeroCircleAction(
                                                                        onClick = {
                                                                            onPlayVideo(viewModel.getPlayableUri(featuredVideo), featuredVideo.nameWithExtension)
                                                                        },
                                                                    ) {
                                                                        Icon(
                                                                            imageVector = Icons.Rounded.PlayArrow,
                                                                            contentDescription = "Play",
                                                                            tint = Color(0xFF1F1F23),
                                                                            modifier = Modifier.size(18.dp),
                                                                        )
                                                                    }
                                                                    Spacer(modifier = Modifier.width(6.dp))
                                                                    if (isFeaturedDownloaded && featuredProgress == null) {
                                                                        Box(
                                                                            contentAlignment = Alignment.Center,
                                                                            modifier = Modifier
                                                                                .size(34.dp)
                                                                                .clip(CircleShape)
                                                                                .background(Color.White.copy(alpha = 0.68f)),
                                                                        ) {
                                                                            Icon(
                                                                                imageVector = Icons.Rounded.CheckCircle,
                                                                                contentDescription = "Saved",
                                                                                tint = Color(0xFF1F1F23),
                                                                                modifier = Modifier.size(16.dp),
                                                                            )
                                                                        }
                                                                    } else {
                                                                        val isSpotPaused = viewModel.isDownloadPaused(featuredVideo)
                                                                        MochiDownloadActionControl(
                                                                            downloadProgress = featuredProgress,
                                                                            isPaused = isSpotPaused,
                                                                            onStartDownload = { onDownload(featuredVideo) },
                                                                            onPauseResume = {
                                                                                if (isSpotPaused) viewModel.resumeDownload(featuredVideo)
                                                                                else viewModel.pauseDownload(featuredVideo)
                                                                            },
                                                                            size = 34.dp,
                                                                        )
                                                                    }
                                                                }
                                                            }
                                                        }
                                                    }
                                                }

                                                // Mochi Section Title ("Top songs ... >" equivalent)
                                                item(key = "mochy_cloud_section_title") {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .padding(start = 22.dp, end = 22.dp, top = 22.dp, bottom = 4.dp),
                                                    ) {
                                                        Row(
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            modifier = Modifier
                                                                .clip(RoundedCornerShape(8.dp))
                                                                .clickable { showSortDialog = true }
                                                                .padding(vertical = 2.dp),
                                                        ) {
                                                            Text(
                                                                text = "Cloud Videos",
                                                                style = MaterialTheme.typography.titleMedium.copy(
                                                                    fontSize = 18.sp,
                                                                    fontWeight = FontWeight.Bold,
                                                                    letterSpacing = (-0.4).sp,
                                                                ),
                                                                color = Color.White,
                                                            )
                                                            Spacer(modifier = Modifier.width(8.dp))
                                                            Icon(
                                                                imageVector = Icons.Rounded.MoreHoriz,
                                                                contentDescription = "Sort and Filter",
                                                                tint = Color.White.copy(alpha = 0.72f),
                                                                modifier = Modifier.size(18.dp),
                                                            )
                                                            Spacer(modifier = Modifier.width(4.dp))
                                                            Icon(
                                                                imageVector = NextIcons.ArrowForward,
                                                                contentDescription = null,
                                                                tint = Color.White.copy(alpha = 0.58f),
                                                                modifier = Modifier.size(15.dp),
                                                            )
                                                        }
                                                    }
                                                }
                                            }

                                            // Mochi Monochrome Filter Chips Row
                                            item {
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .horizontalScroll(rememberScrollState())
                                                        .padding(horizontal = 22.dp, vertical = 4.dp),
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    FilterChip(
                                                        selected = !showDownloadedOnly,
                                                        onClick = { if (showDownloadedOnly) onShowDownloadedOnlyChange(false) },
                                                        label = { Text("All ($totalFiles)") },
                                                        shape = RoundedCornerShape(16.dp),
                                                        colors = FilterChipDefaults.filterChipColors(
                                                            selectedContainerColor = Color.White,
                                                            selectedLabelColor = MochiTokens.SheetBackground,
                                                            containerColor = MochiTokens.CardSurface,
                                                            labelColor = Color.White
                                                        ),
                                                        border = null
                                                    )

                                                    FilterChip(
                                                        selected = showDownloadedOnly,
                                                        onClick = { onShowDownloadedOnlyChange(!showDownloadedOnly) },
                                                        leadingIcon = {
                                                            Icon(
                                                                imageVector = Icons.Rounded.Bolt,
                                                                contentDescription = null,
                                                                modifier = Modifier.size(16.dp),
                                                                tint = if (showDownloadedOnly) MochiTokens.SheetBackground else Color.White.copy(alpha = 0.85f)
                                                            )
                                                        },
                                                        label = { Text("Downloaded ($downloadedCount)") },
                                                        shape = RoundedCornerShape(16.dp),
                                                        colors = FilterChipDefaults.filterChipColors(
                                                            selectedContainerColor = Color.White,
                                                            selectedLabelColor = MochiTokens.SheetBackground,
                                                            containerColor = MochiTokens.CardSurface,
                                                            labelColor = Color.White
                                                        ),
                                                        border = null
                                                    )

                                                    FilterChip(
                                                        selected = false,
                                                        onClick = { showSortDialog = true },
                                                        leadingIcon = {
                                                            Icon(
                                                                painter = painterResource(id = NextIcons.TelegramNavSort),
                                                                contentDescription = "Sort",
                                                                modifier = Modifier.size(15.dp),
                                                                tint = Color.White.copy(alpha = 0.85f)
                                                            )
                                                        },
                                                        label = { Text("Sort") },
                                                        shape = RoundedCornerShape(16.dp),
                                                        colors = FilterChipDefaults.filterChipColors(
                                                            containerColor = MochiTokens.CardSurface,
                                                            labelColor = Color.White
                                                        ),
                                                        border = null
                                                    )

                                                    FilterChip(
                                                        selected = isTurboBoostActive,
                                                        onClick = {
                                                            isTurboBoostActive = !isTurboBoostActive
                                                            if (isTurboBoostActive) {
                                                                android.widget.Toast.makeText(
                                                                    context,
                                                                    "Turbo Boost Enabled: High-speed connection active!",
                                                                    android.widget.Toast.LENGTH_SHORT
                                                                ).show()
                                                            }
                                                        },
                                                        leadingIcon = {
                                                            Icon(
                                                                imageVector = Icons.Rounded.RocketLaunch,
                                                                contentDescription = null,
                                                                modifier = Modifier.size(15.dp),
                                                                tint = if (isTurboBoostActive) MochiTokens.SheetBackground else Color.White.copy(alpha = 0.85f)
                                                            )
                                                        },
                                                        label = {
                                                            Text(
                                                                text = if (isTurboBoostActive) "Turbo 32X" else "Boost",
                                                                fontWeight = if (isTurboBoostActive) FontWeight.Bold else FontWeight.Medium
                                                            )
                                                        },
                                                        shape = RoundedCornerShape(16.dp),
                                                        colors = FilterChipDefaults.filterChipColors(
                                                            selectedContainerColor = Color.White,
                                                            selectedLabelColor = MochiTokens.SheetBackground,
                                                            containerColor = MochiTokens.CardSurface,
                                                            labelColor = Color.White
                                                        ),
                                                        border = null
                                                    )
                                                }
                                            }

                                        if (isTurboBoostActive) {
                                            item {
                                                Surface(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(horizontal = 16.dp, vertical = 4.dp),
                                                    shape = RoundedCornerShape(14.dp),
                                                    color = MochiTokens.CardSurface,
                                                    border = BorderStroke(0.6.dp, MochiTokens.HairlineBorder)
                                                ) {
                                                    Row(
                                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Rounded.RocketLaunch,
                                                            contentDescription = null,
                                                            tint = Color.White,
                                                            modifier = Modifier.size(17.dp)
                                                        )
                                                        Text(
                                                            text = "Turbo Boost Active • High speed connection & instant buffer cache",
                                                            style = MaterialTheme.typography.labelMedium,
                                                            color = Color.White,
                                                            fontWeight = FontWeight.Medium,
                                                            modifier = Modifier.weight(1f)
                                                        )
                                                        IconButton(
                                                            onClick = { isTurboBoostActive = false },
                                                            modifier = Modifier.size(24.dp)
                                                        ) {
                                                            Icon(
                                                                imageVector = Icons.Default.Close,
                                                                contentDescription = "Dismiss",
                                                                tint = MochiTokens.SubtleText,
                                                                modifier = Modifier.size(14.dp)
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }

                                        if (filteredVideos.isEmpty()) {
                                            item {
                                                val isBoostCloud = cloudTypedQuery.trim().equals("/boost", ignoreCase = true) || cloudTypedQuery.contains("boost", ignoreCase = true)
                                                val isLearnCloud = cloudTypedQuery.trim().equals("/learn", ignoreCase = true) || cloudTypedQuery.contains("learn", ignoreCase = true)
                                                ArchiveTuneEmptyPlaceholder(
                                                    icon = if (showDownloadedOnly) Icons.Default.CloudDownload else Icons.Default.CloudQueue,
                                                    title = if (cloudTypedQuery.isNotEmpty()) {
                                                        if (isBoostCloud) "Boost Telegram Cloud"
                                                        else if (isLearnCloud) "Bot Guides & Tutorials (/learn)"
                                                        else "No matching videos"
                                                    } else if (showDownloadedOnly) "No offline videos" else "Telegram Cloud is empty",
                                                    subtitle = if (showDownloadedOnly) "Download videos from your cloud to watch without internet"
                                                    else if (isBoostCloud) "Boost your cloud downloads and streaming speeds with multi-socket acceleration!"
                                                    else if (isLearnCloud) "Learn how to save, link, and stream videos directly from Telegram Cloud."
                                                    else "Videos and documents sent to your saved messages or bot will appear here",
                                                    actionButtonText = if (showDownloadedOnly) "Show All Videos"
                                                    else if (isBoostCloud) "Boost Speed"
                                                    else if (isLearnCloud) "Open Guides (/learn)"
                                                    else null,
                                                    onActionClick = if (showDownloadedOnly) ({ onShowDownloadedOnlyChange(false) })
                                                    else if (isBoostCloud) ({ isTurboBoostActive = true })
                                                    else if (isLearnCloud) ({ uriHandler.openUri("https://t.me/kryptonplayerbot?start=learn") })
                                                    else null,
                                                    showBoostIcon = isBoostCloud,
                                                    showLearnIcon = isLearnCloud,
                                                    lottieRes = if (cloudTypedQuery.isNotEmpty()) {
                                                        if (isBoostCloud) UiR.raw.anim_duck_boost
                                                        else if (isLearnCloud) UiR.raw.anim_duck_learn
                                                        else UiR.raw.anim_duck_search
                                                    } else UiR.raw.anim_duck_empty
                                                )
                                            }
                                        } else {
                                            itemsIndexed(filteredVideos, key = { index, video -> "${video.id}_${video.path}_$index" }) { _, video ->
                                                val progress = downloadProgressMap[video.externalId ?: ""]
                                                    ?: downloadProgressMap[video.id.toString()]
                                                    ?: downloadProgressMap[video.nameWithExtension]
                                                val isSelected = video.id in selectedIds
                                                TelegramVideoItem(
                                                    video = video,
                                                    downloadProgress = progress,
                                                    isSelected = isSelected,
                                                    isSelectionMode = isSelectionMode,
                                                    viewModel = viewModel,
                                                    onClick = {
                                                        if (isSelectionMode) {
                                                            if (isSelected) selectedIds.remove(video.id)
                                                            else selectedIds.add(video.id)
                                                            if (selectedIds.isEmpty()) isSelectionMode = false
                                                        } else {
                                                            if (isSearchActive) {
                                                                scrollToVideoId = video.id
                                                                isSearchActive = false
                                                                cloudTypedQuery = ""
                                                                onSearchQueryChange("")
                                                            } else {
                                                                if (video.isImage) {
                                                                    val images = uiState.videos.filter { it.isImage }
                                                                    val index = images.indexOf(video)
                                                                    onImageClick(images, index)
                                                                } else {
                                                                    onPlayVideo(viewModel.getPlayableUri(video), video.nameWithExtension)
                                                                }
                                                            }
                                                        }
                                                    },
                                                    onMoreOptionsClick = { onItemLongClick(video) },
                                                    onDownload = { onDownload(video) },
                                                    onLongClick = {
                                                        if (!isSelectionMode) {
                                                            isSelectionMode = true
                                                            selectedIds.clear()
                                                            selectedIds.add(video.id)
                                                        }
                                                    }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        }
                    }

                    if (selectedTabIndex == 1) {
                        if (selectedChannel == null) {
                            val distinctChannels = remember(channels) { channels.distinctBy { it.channel_id } }
                            val filteredChannels = remember(distinctChannels, channelSearchFilter) {
                                if (channelSearchFilter.isBlank()) {
                                    distinctChannels
                                } else {
                                    val q = channelSearchFilter.trim().lowercase().removePrefix("@")
                                    distinctChannels.filter {
                                        (it.channel_title?.lowercase()?.contains(q) == true) ||
                                        (it.channel_username?.lowercase()?.removePrefix("@")?.contains(q) == true)
                                    }
                                }
                            }
                            val channelsPullToRefreshState = androidx.compose.material3.pulltorefresh.rememberPullToRefreshState()
                            PullToRefreshBox(
                                isRefreshing = isChannelLoading,
                                onRefresh = onRefresh,
                                state = channelsPullToRefreshState,
                                modifier = Modifier.fillMaxSize(),
                                indicator = {
                                    PullToRefreshDefaults.IndicatorBox(
                                        state = channelsPullToRefreshState,
                                        isRefreshing = isChannelLoading,
                                        modifier = Modifier
                                            .align(Alignment.TopCenter)
                                            .padding(top = paddingValues.calculateTopPadding())
                                            .size(56.dp),
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f),
                                    ) {
                                        LoadingIndicator(
                                            modifier = Modifier
                                                .align(Alignment.Center)
                                                .size(28.dp),
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                }
                            ) {
                                LazyColumn(
                                    state = channelLazyListState,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(top = paddingValues.calculateTopPadding()),
                                    contentPadding = PaddingValues(bottom = dynamicListBottomPadding)
                                ) {
                                    if (distinctChannels.isNotEmpty()) {
                                        item {
                                            Surface(
                                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                                shape = RoundedCornerShape(24.dp),
                                                border = NextColors.cardBorder(),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 16.dp, vertical = 6.dp)
                                            ) {
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(horizontal = 8.dp, vertical = 2.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.Search,
                                                        contentDescription = "Search",
                                                        tint = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.padding(start = 8.dp).size(20.dp)
                                                    )
                                                    OutlinedTextField(
                                                        value = channelSearchFilter,
                                                        onValueChange = { channelSearchFilter = it },
                                                        placeholder = {
                                                            Text(
                                                                "Search channels...",
                                                                style = MaterialTheme.typography.bodyMedium,
                                                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                                                            )
                                                        },
                                                        modifier = Modifier
                                                            .weight(1f)
                                                            .padding(horizontal = 4.dp),
                                                        singleLine = true,
                                                        colors = OutlinedTextFieldDefaults.colors(
                                                            focusedContainerColor = Color.Transparent,
                                                            unfocusedContainerColor = Color.Transparent,
                                                            disabledContainerColor = Color.Transparent,
                                                            focusedBorderColor = Color.Transparent,
                                                            unfocusedBorderColor = Color.Transparent
                                                        ),
                                                        textStyle = MaterialTheme.typography.bodyMedium,
                                                        trailingIcon = {
                                                            if (channelSearchFilter.isNotEmpty()) {
                                                                IconButton(onClick = { channelSearchFilter = "" }) {
                                                                    Icon(
                                                                        imageVector = Icons.Default.Close,
                                                                        contentDescription = "Clear search",
                                                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                                        modifier = Modifier.size(18.dp)
                                                                    )
                                                                }
                                                            }
                                                        }
                                                    )
                                                }
                                            }
                                        }
                                        if (channelSearchFilter.isEmpty()) {
                                            item {
                                                TelegramChannelsHeroBanner(
                                                    title = "Subscribed Channels",
                                                    subtitle = "${distinctChannels.size} channels & groups connected",
                                                    onAddChannel = { showAddChannelDialog = true },
                                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                                                )
                                            }
                                        }
                                    }

                                    if (distinctChannels.isEmpty()) {
                                        item {
                                            if (isChannelLoading) {
                                                ChannelLoadingPlaceholder(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(top = 40.dp, bottom = 40.dp),
                                                    lottieRes = UiR.raw.anim_duck_search,
                                                    title = "Loading Channels...",
                                                    subtitle = "Syncing your subscribed Telegram channels"
                                                )
                                            } else {
                                                ChannelLoadingPlaceholder(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(top = 20.dp, bottom = 40.dp),
                                                    lottieRes = UiR.raw.anim_duck_empty,
                                                    title = "No Channels Added",
                                                    subtitle = "Add Telegram public or private channels to stream and download videos directly with zero cloud fees.",
                                                    isLoading = false,
                                                    suggestions = listOf("/boost", "/learn"),
                                                    onSuggestionClick = { suggestion ->
                                                        if (suggestion == "/boost") {
                                                            showAddChannelDialog = true
                                                        } else if (suggestion == "/learn") {
                                                            uriHandler.openUri("https://t.me/kryptonplayerbot?start=learn")
                                                        }
                                                    },
                                                    actionButtonText = "Add Channel",
                                                    onActionClick = { showAddChannelDialog = true }
                                                )
                                            }
                                        }
                                    } else if (filteredChannels.isEmpty()) {
                                        item {
                                            val isBoostFilter = channelSearchFilter.trim().equals("/boost", ignoreCase = true) || channelSearchFilter.contains("boost", ignoreCase = true)
                                            val isLearnFilter = channelSearchFilter.trim().equals("/learn", ignoreCase = true) || channelSearchFilter.contains("learn", ignoreCase = true)
                                            ChannelLoadingPlaceholder(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(top = 20.dp, bottom = 40.dp),
                                                lottieRes = if (isBoostFilter) UiR.raw.anim_duck_boost else if (isLearnFilter) UiR.raw.anim_duck_learn else UiR.raw.anim_duck_search,
                                                title = if (isBoostFilter) "Boost Channel" else if (isLearnFilter) "Bot Guides & Tutorials (/learn)" else "No Matching Channels",
                                                subtitle = if (isBoostFilter) "Open any channel to boost it, or add a new channel below." else if (isLearnFilter) "Learn how to link bots, forward media, and stream cloud content with zero fees." else "No channels match \"$channelSearchFilter\".",
                                                isLoading = false,
                                                suggestions = if (isBoostFilter) listOf("/learn") else if (isLearnFilter) listOf("/boost") else listOf("/boost", "/learn"),
                                                onSuggestionClick = { suggestion ->
                                                    channelSearchFilter = suggestion
                                                },
                                                actionButtonText = if (isBoostFilter) "Add Channel" else if (isLearnFilter) "Open Guides (/learn)" else "Clear Search",
                                                onActionClick = if (isBoostFilter) { { showAddChannelDialog = true } } else if (isLearnFilter) { { uriHandler.openUri("https://t.me/kryptonplayerbot?start=learn") } } else { { channelSearchFilter = "" } },
                                                showBoostIcon = isBoostFilter,
                                                showLearnIcon = isLearnFilter
                                            )
                                        }
                                    } else {
                                        itemsIndexed(filteredChannels, key = { index, channel -> "${channel.channel_id}_$index" }) { _, channel ->
                                            ArchiveTuneChannelCard(
                                                channel = channel,
                                                onClick = {
                                                    channelSearchFilter = ""
                                                    onSelectChannel(channel)
                                                },
                                                onRemoveClick = { channelToRemoveConfirm = channel },
                                                onBoostClick = { boostChannelTarget = channel }
                                            )
                                        }
                                    }
                                }
                            }
                        } else {
                            // Channel selected: either LIST search results or normal CHAT view
                            val pullToRefreshState = androidx.compose.material3.pulltorefresh.rememberPullToRefreshState()
                            
                            PullToRefreshBox(
                                isRefreshing = isChannelLoading,
                                onRefresh = onRefresh,
                                state = pullToRefreshState,
                                modifier = Modifier.fillMaxSize(),
                                indicator = {
                                    PullToRefreshDefaults.IndicatorBox(
                                        state = pullToRefreshState,
                                        isRefreshing = isChannelLoading,
                                        modifier = Modifier
                                            .align(Alignment.TopCenter)
                                            .size(56.dp),
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f),
                                    ) {
                                        LoadingIndicator(
                                            modifier = Modifier
                                                .align(Alignment.Center)
                                                .size(28.dp),
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                }
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(top = paddingValues.calculateTopPadding())
                                ) {
                                    // ArchiveTune Top Channel Switcher Shelf
                                    val distinctChannels = remember(channels) { channels.distinctBy { it.channel_id } }
                                    LazyRow(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 4.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        // "All Channels" button to easily return to the channels hub
                                        item {
                                            Surface(
                                                onClick = { onSelectChannel(null) },
                                                shape = RoundedCornerShape(16.dp),
                                                color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.65f),
                                                border = NextColors.cardBorder()
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = NextIcons.ArrowBack,
                                                        contentDescription = "All Channels",
                                                        tint = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                    Text(
                                                        text = "All Channels",
                                                        style = MaterialTheme.typography.labelMedium,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = MaterialTheme.colorScheme.onSurface
                                                    )
                                                }
                                            }
                                        }

                                        // Channel quick-switch chips
                                        itemsIndexed(distinctChannels, key = { index, ch -> "${ch.channel_id}_$index" }) { _, ch ->
                                            val isCurrent = ch.channel_id == selectedChannel?.channel_id
                                            Surface(
                                                onClick = { if (!isCurrent) onSelectChannel(ch) },
                                                shape = RoundedCornerShape(16.dp),
                                                color = if (isCurrent) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f)
                                                       else MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.5f),
                                                border = if (isCurrent) NextColors.cardBorder(MaterialTheme.colorScheme.primary.copy(alpha = 0.4f))
                                                       else NextColors.cardBorder()
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(18.dp)
                                                            .clip(CircleShape)
                                                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)),
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        val name = resolveTelegramChannelTitle(
                                                            title = ch.channel_title,
                                                            username = ch.channel_username,
                                                            fallback = "C",
                                                        )
                                                        Text(
                                                            text = name.take(1).uppercase().ifEmpty { "C" },
                                                            style = MaterialTheme.typography.labelSmall,
                                                            fontSize = 10.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            color = MaterialTheme.colorScheme.primary
                                                        )
                                                    }
                                                    Text(
                                                        text = resolveTelegramChannelTitle(
                                                            title = ch.channel_title,
                                                            username = ch.channel_username,
                                                        ),
                                                        style = MaterialTheme.typography.labelMedium,
                                                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                                                        color = if (isCurrent) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }
                                        }

                                        // Boost Channel Button in Shelf
                                        item {
                                            Surface(
                                                onClick = { boostChannelTarget = selectedChannel },
                                                shape = RoundedCornerShape(16.dp),
                                                color = Color(0xFFFF9800).copy(alpha = 0.15f),
                                                border = NextColors.cardBorder(Color(0xFFFF9800).copy(alpha = 0.35f))
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.RocketLaunch,
                                                        contentDescription = "Boost Channel",
                                                        tint = Color(0xFFFF9800),
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                    Text(
                                                        text = "Boost",
                                                        style = MaterialTheme.typography.labelMedium,
                                                        fontWeight = FontWeight.Bold,
                                                        color = Color(0xFFFF9800)
                                                    )
                                                }
                                            }
                                        }

                                        // Add Channel Button
                                        item {
                                            Surface(
                                                onClick = { showAddChannelDialog = true },
                                                shape = RoundedCornerShape(16.dp),
                                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                                border = NextColors.cardBorder()
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.Add,
                                                        contentDescription = "Add Channel",
                                                        tint = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                    Text(
                                                        text = "Add",
                                                        style = MaterialTheme.typography.labelMedium,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = MaterialTheme.colorScheme.primary
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    if (searchUiMode == SearchUiMode.LIST) {
                                        // Custom search list view
                                        if (matchingPosts.isEmpty()) {
                                            val isBoostQuery = debouncedTypedQuery.trim().equals("/boost", ignoreCase = true) || debouncedTypedQuery.contains("boost", ignoreCase = true)
                                            val isLearnQuery = debouncedTypedQuery.trim().equals("/learn", ignoreCase = true) || debouncedTypedQuery.contains("learn", ignoreCase = true)
                                            val channelDisplayName = resolveTelegramChannelTitle(
                                                title = selectedChannel.channel_title,
                                                username = selectedChannel.channel_username,
                                            )
                                            ChannelLoadingPlaceholder(
                                                lottieRes = if (debouncedTypedQuery.isEmpty()) {
                                                    UiR.raw.anim_duck_empty
                                                } else if (isBoostQuery) {
                                                    UiR.raw.anim_duck_boost
                                                } else if (isLearnQuery) {
                                                    UiR.raw.anim_duck_learn
                                                } else {
                                                    UiR.raw.anim_duck_search
                                                },
                                                title = if (debouncedTypedQuery.isEmpty()) {
                                                    "Search Channel Messages"
                                                } else if (isBoostQuery) {
                                                    "Boost $channelDisplayName"
                                                } else if (isLearnQuery) {
                                                    "Bot Guides & Tutorials (/learn)"
                                                } else {
                                                    "No Matching Posts"
                                                },
                                                subtitle = if (debouncedTypedQuery.isEmpty()) {
                                                    "Type keywords or tap a suggestion below to search videos, files, and captions in $channelDisplayName."
                                                } else if (isBoostQuery) {
                                                    "Boost $channelDisplayName to unlock higher speeds, exclusive perks, and continuous streaming updates!"
                                                } else if (isLearnQuery) {
                                                    "Learn how to link bots, forward media, and stream cloud content in $channelDisplayName."
                                                } else {
                                                    "No posts found matching \"$debouncedTypedQuery\". Try another keyword or boost the channel!"
                                                },
                                                isLoading = false,
                                                suggestions = if (debouncedTypedQuery.isEmpty()) {
                                                    listOf("/boost", "/learn", "#video", "#movie", "1080p", "4K")
                                                } else if (isBoostQuery) {
                                                    listOf("/learn", "#video", "#movie", "1080p")
                                                } else if (isLearnQuery) {
                                                    listOf("/boost", "#video", "#movie")
                                                } else {
                                                    listOf("/boost", "/learn", "#video", "#movie")
                                                },
                                                onSuggestionClick = { suggestion ->
                                                    if (suggestion == "/boost") {
                                                        boostChannelTarget = selectedChannel
                                                    } else if (suggestion == "/learn") {
                                                        uriHandler.openUri("https://t.me/kryptonplayerbot?start=learn")
                                                    } else {
                                                        typedQuery = suggestion
                                                        viewModel.setSearchQuery(suggestion)
                                                    }
                                                },
                                                actionButtonText = if (isBoostQuery) "Boost Now" else if (isLearnQuery) "Open Guides (/learn)" else "Boost Channel",
                                                onActionClick = if (isLearnQuery) { { uriHandler.openUri("https://t.me/kryptonplayerbot?start=learn") } } else { { boostChannelTarget = selectedChannel } },
                                                showBoostIcon = isBoostQuery,
                                                showLearnIcon = isLearnQuery,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .weight(1f)
                                            )
                                        } else {
                                            LazyColumn(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .weight(1f),
                                                contentPadding = PaddingValues(bottom = 16.dp, start = 12.dp, end = 12.dp, top = 8.dp),
                                                verticalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                itemsIndexed(matchingPosts, key = { index, post -> "${post.postId}_$index" }) { _, post ->
                                                    Card(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .clickable {
                                                                currentMatchIndex = matchingPosts.indexOf(post)
                                                                scrollToPostId = post.postId
                                                                searchUiMode = SearchUiMode.CHAT
                                                            },
                                                        shape = RoundedCornerShape(16.dp),
                                                        colors = CardDefaults.cardColors(
                                                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                                                        ),
                                                        border = NextColors.cardBorder()
                                                    ) {
                                                        Row(
                                                            modifier = Modifier.padding(12.dp),
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                                                        ) {
                                                                Box(
                                                                    modifier = Modifier
                                                                        .size(42.dp)
                                                                        .clip(RoundedCornerShape(12.dp))
                                                                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f))
                                                                        .border(NextColors.cardBorder(MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)), RoundedCornerShape(12.dp)),
                                                                    contentAlignment = Alignment.Center
                                                                ) {
                                                                    val chPhoto = selectedChannel?.channel_photo
                                                                    if (!chPhoto.isNullOrEmpty()) {
                                                                        val photoBytes = remember(chPhoto) {
                                                                            try {
                                                                                Base64.decode(chPhoto, Base64.DEFAULT)
                                                                            } catch (e: Exception) { null }
                                                                        }
                                                                        if (photoBytes != null) {
                                                                            val bitmap = remember(photoBytes) {
                                                                                BitmapFactory.decodeByteArray(photoBytes, 0, photoBytes.size)
                                                                            }
                                                                            if (bitmap != null) {
                                                                                Image(
                                                                                    bitmap = bitmap.asImageBitmap(),
                                                                                    contentDescription = "Channel Avatar",
                                                                                    modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp)),
                                                                                    contentScale = ContentScale.Crop
                                                                                )
                                                                            }
                                                                        }
                                                                    } else {
                                                                        Icon(imageVector = Icons.Default.Chat, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                                                                    }
                                                                }
                                                            
                                                            Column(modifier = Modifier.weight(1f)) {
                                                                Row(
                                                                    modifier = Modifier.fillMaxWidth(),
                                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                                    verticalAlignment = Alignment.CenterVertically
                                                                ) {
                                                                    Text(
                                                                        text = selectedChannel.channel_title ?: "Channel Message",
                                                                        style = MaterialTheme.typography.bodyMedium,
                                                                        fontWeight = FontWeight.Bold,
                                                                        color = MaterialTheme.colorScheme.onSurface,
                                                                        maxLines = 1,
                                                                        overflow = TextOverflow.Ellipsis
                                                                    )
                                                                    Text(
                                                                        text = formatPostDate(post.date),
                                                                        style = MaterialTheme.typography.labelSmall,
                                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                                    )
                                                                }
                                                                Spacer(modifier = Modifier.height(4.dp))
                                                                val captionText = post.caption ?: post.fileName ?: "Message #${post.messageId}"
                                                                val snippet = captionText.take(100) + if (captionText.length > 100) "..." else ""
                                                                Text(
                                                                    text = highlightSearchQuery(text = snippet, query = debouncedTypedQuery),
                                                                    style = MaterialTheme.typography.bodyMedium,
                                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                                    maxLines = 2,
                                                                    overflow = TextOverflow.Ellipsis
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                        
                                        // Glassmorphic results bottom bar
                                        Surface(
                                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .border(
                                                    NextColors.cardBorder(),
                                                    shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)
                                                )
                                                .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 20.dp, vertical = 12.dp),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.Search,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.size(20.dp)
                                                    )
                                                    Text(
                                                        text = "${matchingPosts.size} results",
                                                        style = MaterialTheme.typography.titleSmall,
                                                        fontWeight = FontWeight.Bold,
                                                        color = MaterialTheme.colorScheme.onSurface
                                                    )
                                                }
                                                Button(
                                                    onClick = {
                                                        if (matchingPosts.isNotEmpty()) {
                                                            searchUiMode = SearchUiMode.CHAT
                                                        }
                                                    },
                                                    enabled = matchingPosts.isNotEmpty(),
                                                    shape = RoundedCornerShape(20.dp)
                                                ) {
                                                    Text("Show as Chat", fontWeight = FontWeight.Bold)
                                                }
                                            }
                                        }
                                    } else {
                                        // Chat view (SearchUiMode.CHAT or NONE)
                                        Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                                            key(selectedChannel.channel_id) {
                                                ChannelFeedContent(
                                                    viewModel = viewModel,
                                                    channel = selectedChannel,
                                                    onPlayVideo = onPlayVideo,
                                                    onImageClick = onImageClick,
                                                    onSearchClick = { searchUiMode = SearchUiMode.LIST },
                                                    onBackClick = { onSelectChannel(null) },
                                                    scrollToPostId = scrollToPostId,
                                                    onScrollCompleted = { scrollToPostId = null },
                                                    scrollToTopTrigger = scrollToTopTrigger,
                                                    onScrollToTopCompleted = { scrollToTopTrigger = false },
                                                    searchQuery = debouncedTypedQuery,
                                                    modifier = Modifier.fillMaxSize()
                                                )
                                            }
                                            
                                            // Floating Up/Down navigation chevrons for matches in CHAT mode
                                            if (searchUiMode == SearchUiMode.CHAT && matchingPosts.isNotEmpty()) {
                                                Column(
                                                    modifier = Modifier
                                                        .align(Alignment.BottomEnd)
                                                        .padding(end = 16.dp, bottom = 16.dp),
                                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    FloatingActionButton(
                                                        onClick = {
                                                            if (currentMatchIndex > 0) {
                                                                currentMatchIndex--
                                                            } else {
                                                                currentMatchIndex = matchingPosts.size - 1
                                                            }
                                                        },
                                                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                                        contentColor = MaterialTheme.colorScheme.primary,
                                                        shape = CircleShape,
                                                        modifier = Modifier.size(48.dp).border(NextColors.cardBorder(), CircleShape)
                                                    ) {
                                                        Icon(imageVector = NextIcons.ArrowUpward, contentDescription = "Previous Match")
                                                    }
                                                    FloatingActionButton(
                                                        onClick = {
                                                            if (currentMatchIndex < matchingPosts.size - 1) {
                                                                currentMatchIndex++
                                                            } else {
                                                                currentMatchIndex = 0
                                                            }
                                                        },
                                                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                                        contentColor = MaterialTheme.colorScheme.primary,
                                                        shape = CircleShape,
                                                        modifier = Modifier.size(48.dp).border(NextColors.cardBorder(), CircleShape)
                                                    ) {
                                                        Icon(imageVector = NextIcons.ArrowDownward, contentDescription = "Next Match")
                                                    }
                                                }
                                            }
                                        }
                                        
                                        // Bottom match count bar in CHAT search mode
                                        if (searchUiMode == SearchUiMode.CHAT && matchingPosts.isNotEmpty()) {
                                            Surface(
                                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .border(
                                                        NextColors.cardBorder(),
                                                        shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)
                                                    )
                                                    .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                                            ) {
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(horizontal = 20.dp, vertical = 12.dp),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Default.Search,
                                                            contentDescription = null,
                                                            tint = MaterialTheme.colorScheme.primary,
                                                            modifier = Modifier.size(20.dp)
                                                        )
                                                        Text(
                                                            text = "${currentMatchIndex + 1} of ${matchingPosts.size}",
                                                            style = MaterialTheme.typography.titleSmall,
                                                            fontWeight = FontWeight.Bold,
                                                            color = MaterialTheme.colorScheme.onSurface
                                                        )
                                                    }
                                                    Button(
                                                        onClick = { searchUiMode = SearchUiMode.LIST },
                                                        shape = RoundedCornerShape(20.dp)
                                                    ) {
                                                        Text("Show as List", fontWeight = FontWeight.Bold)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (selectedTabIndex == 2) {
                        TelegramLibraryContent(
                            viewModel = viewModel,
                            onPlayVideo = { uri, title, _, _ -> onPlayVideo(uri, title) },
                            onReelsClick = { videos, idx, title ->
                                onReelsClick(videos, idx, title)
                            },
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(top = paddingValues.calculateTopPadding())
                        )
                    }
                }
            }
        }

    if (showDownloadsSheet) {
        TelegramDownloadsSheet(
            viewModel = viewModel,
            backdrop = backdrop,
            onDismiss = { showDownloadsSheet = false },
            onPlayVideo = { uri, title -> onPlayVideo(uri, title) }
        )
    }

    if (showCloudSettingsSheet) {
        TelegramCloudSettingsSheet(
            viewModel = viewModel,
            backdrop = backdrop,
            onOpenStorageSettings = onOpenStorageSettings,
            onOpenTdlibDiagnostics = onOpenTdlibDiagnostics,
            onDismiss = { showCloudSettingsSheet = false }
        )
    }

    if (showSortDialog) {
        TelegramSortFilterBottomSheet(
            currentSort = sortOrder,
            currentFilterOnlyDownloaded = showDownloadedOnly,
            onSortSelected = {
                onSortOrderChange(it)
                showSortDialog = false
            },
            onFilterChanged = onShowDownloadedOnlyChange,
            onDismiss = { showSortDialog = false }
        )
    }

    if (showAddChannelDialog) {
        var newChannelUsername by remember { mutableStateOf("") }
        var inputError by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { showAddChannelDialog = false },
            title = { Text("Add Channel / Group") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Enter the public channel username (e.g. @MoviesHD), link, or channel ID (-100...).\n\nNote: For private channels (+invite link), add your Telegram Bot as Admin to the channel first.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    OutlinedTextField(
                        value = newChannelUsername,
                        onValueChange = {
                            newChannelUsername = it
                            inputError = null
                        },
                        label = { Text("Username, Link, or Channel ID") },
                        singleLine = true,
                        isError = inputError != null,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (inputError != null) {
                        Text(
                            text = inputError!!,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val raw = newChannelUsername.trim()
                    if (raw.isNotBlank()) {
                        val formatted = when {
                            raw.startsWith("-100") || raw.toLongOrNull() != null -> raw
                            raw.startsWith("https://t.me/+") || raw.startsWith("t.me/+") || raw.startsWith("+") -> {
                                // Private invite link
                                raw
                            }
                            raw.startsWith("https://t.me/joinchat/") || raw.startsWith("t.me/joinchat/") -> {
                                raw
                            }
                            raw.startsWith("@") -> raw
                            raw.startsWith("https://t.me/") -> "@" + raw.substringAfter("https://t.me/").removePrefix("@")
                            raw.startsWith("t.me/") -> "@" + raw.substringAfter("t.me/").removePrefix("@")
                            else -> "@$raw"
                        }
                        onAddChannel(formatted)
                        showAddChannelDialog = false
                    }
                }) {
                    Text("Add")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddChannelDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showAccountSwitcherSheet) {
        AccountSwitcherBottomSheet(
            activeToken = playerPreferences.telegramToken,
            activeUserId = playerPreferences.telegramUserId,
            accounts = savedAccounts,
            onDismiss = { showAccountSwitcherSheet = false },
            onSwitchAccount = { account ->
                viewModel.switchAccount(account)
            },
            onAddAccount = { token, onResult ->
                viewModel.addAccount(token, onResult)
            },
            onRemoveAccount = { account ->
                viewModel.removeAccount(account)
            },
            onLogoutActive = {
                onDisconnect()
            }
        )
    }

    if (showSwitchChannelSheet) {
        ModalBottomSheet(
            onDismissRequest = { showSwitchChannelSheet = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier
                .fillMaxHeight(0.7f)
                .border(
                    NextColors.cardBorder(),
                    shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
                )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 8.dp)
            ) {
                Text(
                    text = "Switch Channel",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(bottom = 16.dp)
                )
                
                val distinctChannels = remember(channels) { channels.distinctBy { it.channel_id } }
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(distinctChannels, key = { index, channel -> "${channel.channel_id}_$index" }) { _, channel ->
                        val isSelected = selectedChannel?.channel_id == channel.channel_id
                        
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(
                                    if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
                                    else Color.Transparent
                                )
                                .clickable {
                                    onSelectChannel(channel)
                                    showSwitchChannelSheet = false
                                }
                                .border(
                                    NextColors.cardBorder(if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.2f)),
                                    RoundedCornerShape(16.dp)
                                )
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            // 52dp Nagram Squircle Avatar with Gradients
                            val gradientColors = remember(channel.channel_id) {
                                val gradients = listOf(
                                    listOf(Color(0xFFE53935), Color(0xFFFF7043)),
                                    listOf(Color(0xFF8E24AA), Color(0xFFBA68C8)),
                                    listOf(Color(0xFF1E88E5), Color(0xFF42A5F5)),
                                    listOf(Color(0xFF00ACC1), Color(0xFF26C6DA)),
                                    listOf(Color(0xFF43A047), Color(0xFF66BB6A)),
                                    listOf(Color(0xFFFB8C00), Color(0xFFFFB74D)),
                                    listOf(Color(0xFF5E35B1), Color(0xFF7E57C2))
                                )
                                val idx = kotlin.math.abs((channel.channel_id % gradients.size).toInt())
                                gradients[idx]
                            }

                            Box(
                                modifier = Modifier
                                    .size(52.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(Brush.linearGradient(gradientColors)),
                                contentAlignment = Alignment.Center
                            ) {
                                if (!channel.channel_photo.isNullOrEmpty()) {
                                    val photoBytes = remember(channel.channel_photo) {
                                        try {
                                            Base64.decode(channel.channel_photo, Base64.DEFAULT)
                                        } catch (e: Exception) {
                                            null
                                        }
                                    }
                                    if (photoBytes != null) {
                                        val bitmap = remember(photoBytes) {
                                            BitmapFactory.decodeByteArray(photoBytes, 0, photoBytes.size)
                                        }
                                        if (bitmap != null) {
                                            Image(
                                                bitmap = bitmap.asImageBitmap(),
                                                contentDescription = "Channel Avatar",
                                                modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(16.dp)),
                                                contentScale = ContentScale.Crop
                                            )
                                        }
                                    }
                                } else {
                                    val fallbackTitle = resolveTelegramChannelTitle(
                                        title = channel.channel_title,
                                        username = channel.channel_username,
                                    )
                                    Text(
                                        text = fallbackTitle.take(1).uppercase(),
                                        color = Color.White,
                                        fontWeight = FontWeight.ExtraBold,
                                        style = MaterialTheme.typography.titleLarge
                                    )
                                }
                            }
                            
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = resolveTelegramChannelTitle(
                                        title = channel.channel_title,
                                        username = channel.channel_username,
                                    ),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = formatTelegramChannelStatsSubtitle(
                                        memberCount = channel.member_count,
                                        videoCount = channel.video_count,
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 12.sp
                                )
                            }
                            
                            FilledTonalIconButton(
                                onClick = {
                                    channelToRemoveConfirm = channel
                                },
                                shape = RoundedCornerShape(10.dp),
                                colors = IconButtonDefaults.filledTonalIconButtonColors(
                                    containerColor = MaterialTheme.colorScheme.error.copy(alpha = 0.12f),
                                    contentColor = MaterialTheme.colorScheme.error
                                ),
                                modifier = Modifier.size(36.dp)
                            ) {
                                LottieTelegramDelete(
                                    size = 20.dp,
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }
            }
        }
    }


    if (channelToRemoveConfirm != null) {
        val target = channelToRemoveConfirm!!
        AlertDialog(
            onDismissRequest = { channelToRemoveConfirm = null },
            title = { Text("Remove Channel") },
            text = { Text("Are you sure you want to remove '${resolveTelegramChannelTitle(target.channel_title, target.channel_username, "this channel")}'? All cached videos will be deleted from your database.") },
            confirmButton = {
                Button(
                    onClick = {
                        onRemoveChannel(target.channel_id)
                        if (selectedChannel?.channel_id == target.channel_id) {
                            onSelectChannel(null)
                        }
                        channelToRemoveConfirm = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text("Remove")
                }
            },
            dismissButton = {
                TextButton(onClick = { channelToRemoveConfirm = null }) { Text("Cancel") }
            }
        )
    }

    if (showWatchLaterSheet) {
        WatchLaterBottomSheet(
            viewModel = viewModel,
            onDismiss = { showWatchLaterSheet = false }
        )
    }

    boostChannelTarget?.let { channel ->
        TelegramBoostBottomSheet(
            channel = channel,
            onDismiss = { boostChannelTarget = null }
        )
    }
    }
}

@Composable
fun ArchiveTuneNavigationTitle(
    title: String,
    modifier: Modifier = Modifier,
    label: String? = null,
    subtitle: String? = null,
    thumbnail: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        thumbnail?.invoke()

        Column(
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.weight(1f)
        ) {
            label?.let {
                Text(
                    text = it.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    letterSpacing = 1.2.sp,
                    overflow = TextOverflow.Ellipsis,
                    maxLines = 1
                )
                Spacer(modifier = Modifier.height(2.dp))
            }

            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.onSurface,
                overflow = TextOverflow.Ellipsis,
                maxLines = 1
            )

            subtitle?.let {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    overflow = TextOverflow.Ellipsis,
                    maxLines = 1
                )
            }
        }

        trailingContent?.invoke()
    }
}

@Composable
fun ArchiveTuneEmptyPlaceholder(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String? = null,
    actionButtonText: String? = null,
    onActionClick: (() -> Unit)? = null,
    @androidx.annotation.RawRes lottieRes: Int? = null,
    @androidx.annotation.DrawableRes stickerRes: Int? = null,
    showBoostIcon: Boolean = false,
    showLearnIcon: Boolean = false,
    modifier: Modifier = Modifier
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 40.dp)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            if (lottieRes != null) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(118.dp)
                        .clip(RoundedCornerShape(26.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.85f))
                        .border(
                            1.5.dp,
                            Brush.verticalGradient(
                                listOf(
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)
                                )
                            ),
                            RoundedCornerShape(26.dp)
                        )
                ) {
                    LottieStickerImage(
                        resId = lottieRes,
                        size = 100.dp,
                        modifier = Modifier.clip(RoundedCornerShape(22.dp))
                    )
                }
            } else if (stickerRes != null) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(118.dp)
                        .clip(RoundedCornerShape(26.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.85f))
                        .border(
                            1.5.dp,
                            Brush.verticalGradient(
                                listOf(
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)
                                )
                            ),
                            RoundedCornerShape(26.dp)
                        )
                ) {
                    AnimatedStickerImage(
                        resId = stickerRes,
                        size = 100.dp,
                        modifier = Modifier.clip(RoundedCornerShape(22.dp))
                    )
                }
            } else {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(88.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.08f))
                        .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.2f), CircleShape)
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(40.dp)
                    )
                }
            }

            Spacer(Modifier.height(16.dp))

            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )

            if (!subtitle.isNullOrEmpty()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                    textAlign = TextAlign.Center
                )
            }

            if (!actionButtonText.isNullOrEmpty() && onActionClick != null) {
                Spacer(Modifier.height(20.dp))
                val isBoostBtn = showBoostIcon || actionButtonText.contains("boost", ignoreCase = true)
                val isLearnBtn = showLearnIcon || actionButtonText.contains("learn", ignoreCase = true) || actionButtonText.contains("guide", ignoreCase = true)
                FilledTonalButton(
                    onClick = onActionClick,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = if (isBoostBtn) {
                            Color(0xFFFF9800).copy(alpha = 0.18f)
                        } else if (isLearnBtn) {
                            Color(0xFF2196F3).copy(alpha = 0.18f)
                        } else {
                            MaterialTheme.colorScheme.primaryContainer
                        },
                        contentColor = if (isBoostBtn) {
                            Color(0xFFFF9800)
                        } else if (isLearnBtn) {
                            Color(0xFF2196F3)
                        } else {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        }
                    )
                ) {
                    if (isBoostBtn) {
                        LottieTelegramBoost(size = 20.dp)
                    } else if (isLearnBtn) {
                        Icon(
                            imageVector = Icons.Rounded.School,
                            contentDescription = null,
                            tint = Color(0xFF2196F3),
                            modifier = Modifier.size(18.dp)
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(text = actionButtonText, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun ArchiveTuneChannelCard(
    channel: dev.roxy.kryptonplayer.core.data.network.models.ChannelResponse,
    onClick: () -> Unit,
    onRemoveClick: () -> Unit,
    onBoostClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(20.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = { menuExpanded = true }
            ),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = MochiTokens.CardSurface
        ),
        border = BorderStroke(0.6.dp, MochiTokens.HairlineBorder),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Telegram Chat-Style Circular Avatar
            val fallbackGradients = remember {
                listOf(
                    listOf(Color(0xFF2AABEE), Color(0xFF229ED9)), // Telegram Blue
                    listOf(Color(0xFF7A68F8), Color(0xFF5D48E0)), // Violet
                    listOf(Color(0xFF00B4D8), Color(0xFF0077B6)), // Cyan
                    listOf(Color(0xFF4AC27E), Color(0xFF38A169)), // Emerald
                    listOf(Color(0xFFE5A642), Color(0xFFD68A1E)), // Amber
                    listOf(Color(0xFFEE5D8E), Color(0xFFD81B60)), // Pink
                    listOf(Color(0xFFE56555), Color(0xFFD34A40))  // Coral Red
                )
            }
            val gradientColors = remember(channel.channel_id) {
                val idx = kotlin.math.abs(channel.channel_id.hashCode()) % fallbackGradients.size
                fallbackGradients[idx]
            }

            val photoBytes = remember(channel.channel_photo) {
                if (!channel.channel_photo.isNullOrEmpty()) {
                    try {
                        Base64.decode(channel.channel_photo, Base64.DEFAULT)
                    } catch (e: Exception) {
                        null
                    }
                } else null
            }
            val bitmap = remember(photoBytes) {
                if (photoBytes != null) {
                    try {
                        BitmapFactory.decodeByteArray(photoBytes, 0, photoBytes.size)
                    } catch (e: Exception) {
                        null
                    }
                } else null
            }
            val subtitleText = remember(channel) {
                formatTelegramChannelStatsSubtitle(
                    memberCount = channel.member_count,
                    videoCount = channel.video_count,
                )
            }

            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(Brush.linearGradient(colors = gradientColors))
                    .border(
                        NextColors.cardBorder(MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
                        CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = "Channel Avatar",
                        modifier = Modifier.fillMaxSize().clip(CircleShape),
                        contentScale = ContentScale.Crop
                    )
                } else {
                    val fallbackTitle = resolveTelegramChannelTitle(
                        title = channel.channel_title,
                        username = channel.channel_username,
                        fallback = "C",
                    )
                    Text(
                        text = fallbackTitle.take(1).uppercase().ifEmpty { "C" },
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleMedium
                    )
                }
            }

            // Telegram Chat Info Column
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = resolveTelegramChannelTitle(
                            title = channel.channel_title,
                            username = channel.channel_username,
                        ),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    LottieVerifiedBadge(size = 18.dp)
                }

                Text(
                    text = subtitleText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontSize = 13.sp
                )
            }

            // Trailing Section (Telegram Chat style)
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (channel.video_count > 0) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MochiTokens.ElevatedSurface,
                        border = BorderStroke(0.6.dp, MochiTokens.HairlineBorder)
                    ) {
                        Text(
                            text = "${channel.video_count} vids",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.85f),
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Box {
                        IconButton(
                            onClick = { menuExpanded = true },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = "Channel Options",
                                tint = MochiTokens.SubtleText,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        if (menuExpanded) {
                            val shelfUriHandler = androidx.compose.ui.platform.LocalUriHandler.current
                            val channelTitle = resolveTelegramChannelTitle(
                                title = channel.channel_title,
                                username = channel.channel_username,
                            )
                            MochiActionBottomSheet(
                                onDismissRequest = { menuExpanded = false }
                            ) {
                                MochiActionSheetHeader(
                                    title = channelTitle,
                                    subtitle = subtitleText,
                                    leading = {
                                        if (bitmap != null) {
                                            Image(
                                                bitmap = bitmap.asImageBitmap(),
                                                contentDescription = null,
                                                modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(10.dp)),
                                                contentScale = ContentScale.Crop
                                            )
                                        } else {
                                            Text(
                                                text = channelTitle.take(1).uppercase().ifEmpty { "C" },
                                                color = Color.White,
                                                fontWeight = FontWeight.Bold,
                                                style = MaterialTheme.typography.titleMedium
                                            )
                                        }
                                    }
                                )
                                if (onBoostClick != null) {
                                    MochiActionSheetRow(
                                        title = "Boost Channel (/boost)",
                                        subtitle = "Open official Telegram boost link",
                                        icon = Icons.Rounded.RocketLaunch,
                                        onClick = {
                                            menuExpanded = false
                                            onBoostClick()
                                        }
                                    )
                                }
                                MochiActionSheetRow(
                                    title = "Guides & Bot (/learn)",
                                    subtitle = "Telegram bot tutorials & commands",
                                    icon = Icons.Rounded.School,
                                    onClick = {
                                        menuExpanded = false
                                        shelfUriHandler.openUri("https://t.me/kryptonplayerbot?start=learn")
                                    }
                                )
                                MochiActionSheetRow(
                                    title = "Remove Channel",
                                    icon = Icons.Rounded.DeleteOutline,
                                    isDestructive = true,
                                    onClick = {
                                        menuExpanded = false
                                        onRemoveClick()
                                    }
                                )
                            }
                        }
                    }

                    Icon(
                        imageVector = NextIcons.ArrowForward,
                        contentDescription = "Open Channel",
                        tint = MochiTokens.SubtleText,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}


@OptIn(ExperimentalMaterial3ExpressiveApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun TelegramVideoItem(
    video: Video,
    downloadProgress: Float?,
    isLoading: Boolean = false,
    isSelected: Boolean = false,
    isSelectionMode: Boolean = false,
    viewModel: TelegramViewModel? = null,
    onClick: () -> Unit,
    onMoreOptionsClick: () -> Unit,
    onDownload: () -> Unit,
    onLongClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (isSelected) {
                    Modifier.background(Color.White.copy(alpha = 0.09f))
                } else {
                    Modifier
                }
            )
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .padding(horizontal = 22.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(width = 68.dp, height = 46.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(MochiTokens.ElevatedSurface)
        ) {
            val streamUri = try { Uri.parse(video.uriString) } catch (e: Exception) { null }
            val chatId = streamUri?.getQueryParameter("chatId")?.toLongOrNull()
            val messageId = streamUri?.getQueryParameter("messageId")?.toLongOrNull()
            val fileIdFromUri = streamUri?.getQueryParameter("fileId")
            val thumbFileIdFromUri = streamUri?.getQueryParameter("thumbFileId")
                ?: (video.artworkUri?.substringAfterLast("/api/thumbnail/")?.takeIf { it.isNotEmpty() && !it.startsWith("http") })
                ?: if (video.isImage) fileIdFromUri else null

            TelegramAsyncImage(
                thumbFileId = thumbFileIdFromUri,
                chatId = chatId,
                messageId = messageId,
                fallbackUrl = video.artworkUri,
                contentDescription = "Thumbnail",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                tdlibMediaResolver = viewModel?.tdlibMediaResolver,
                imageDiskCache = viewModel?.imageDiskCache
            )

            if (isLoading) {
                LoadingIndicator(
                    modifier = Modifier.align(Alignment.Center).size(26.dp),
                    color = Color.White,
                )
            }

            if (video.formattedDuration.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(3.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(Color.Black.copy(alpha = 0.72f))
                        .padding(horizontal = 4.dp, vertical = 1.dp)
                ) {
                    Text(
                        text = video.formattedDuration,
                        color = Color.White,
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 8.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Box(modifier = Modifier.align(Alignment.TopStart)) {
                androidx.compose.animation.AnimatedVisibility(
                    visible = isSelectionMode,
                    enter = fadeIn() + scaleIn(),
                    exit = fadeOut() + scaleOut()
                ) {
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .padding(3.dp)
                            .clip(CircleShape)
                            .background(
                                if (isSelected) Color.White
                                else Color.Black.copy(alpha = 0.65f)
                            )
                            .border(
                                1.2.dp,
                                if (isSelected) Color.White
                                else Color.White.copy(alpha = 0.55f),
                                CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Filled.CheckCircle,
                                contentDescription = "Selected",
                                tint = MochiTokens.SheetBackground,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = video.displayName.ifBlank { video.nameWithExtension },
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontSize = 14.5.sp,
                    lineHeight = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val ext = remember(video.nameWithExtension) {
                video.nameWithExtension.substringAfterLast('.', "").uppercase()
            }
            val metaLine = remember(ext, video.formattedFileSize, video.formattedDuration) {
                listOfNotNull(
                    ext.takeIf { it.isNotEmpty() },
                    video.formattedFileSize.takeIf { it.isNotEmpty() },
                    video.formattedDuration.takeIf { it.isNotEmpty() },
                ).joinToString(" • ")
            }
            if (metaLine.isNotEmpty()) {
                Text(
                    text = metaLine,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                    color = Color.White.copy(alpha = 0.60f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        if (!isSelectionMode) {
            val downloadedKeys by viewModel?.downloadedKeys?.collectAsState() ?: remember { mutableStateOf(emptySet()) }
            val isDownloaded = remember(video, downloadProgress, downloadedKeys) {
                if (viewModel != null) {
                    viewModel.isVideoDownloaded(video, downloadedKeys)
                } else {
                    downloadedKeys.contains(video.nameWithExtension) ||
                        (video.externalId != null && downloadedKeys.contains(video.externalId)) ||
                        downloadedKeys.contains(video.id.toString())
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (isDownloaded && downloadProgress == null) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = "Saved",
                        tint = Color.White.copy(alpha = 0.72f),
                        modifier = Modifier
                            .padding(horizontal = 4.dp)
                            .size(18.dp),
                    )
                } else if (downloadProgress != null) {
                    val isSavingToGallery = viewModel?.isSavingToGallery(video) == true
                    val isPaused = viewModel?.isDownloadPaused(video) == true
                    if (isSavingToGallery) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(MochiTokens.ElevatedSurface)
                                .border(0.75.dp, Color(0xFF4ADE80).copy(alpha = 0.45f), CircleShape)
                        ) {
                            CircularProgressIndicator(
                                progress = { downloadProgress.coerceIn(0.01f, 1f) },
                                modifier = Modifier.size(26.dp),
                                strokeWidth = 2.dp,
                                color = Color(0xFF4ADE80),
                                trackColor = Color.White.copy(alpha = 0.14f)
                            )
                            Icon(
                                imageVector = Icons.Rounded.PhotoLibrary,
                                contentDescription = "Saving to Gallery",
                                tint = Color(0xFF4ADE80),
                                modifier = Modifier.size(13.dp)
                            )
                        }
                    } else {
                        MochiDownloadActionControl(
                            downloadProgress = downloadProgress,
                            isPaused = isPaused,
                            onStartDownload = onDownload,
                            onPauseResume = {
                                if (isPaused) viewModel?.resumeDownload(video)
                                else viewModel?.pauseDownload(video)
                            },
                            size = 30.dp,
                        )
                    }
                } else {
                    MochiDownloadActionControl(
                        downloadProgress = null,
                        isPaused = false,
                        onStartDownload = onDownload,
                        onPauseResume = {},
                        size = 30.dp,
                    )
                }

                IconButton(
                    onClick = onMoreOptionsClick,
                    modifier = Modifier.size(30.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreHoriz,
                        contentDescription = "More Options",
                        tint = Color.White.copy(alpha = 0.76f),
                        modifier = Modifier.size(19.dp),
                    )
                }
            }
        }
    }
}



@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TelegramSortFilterBottomSheet(
    currentSort: TelegramSortOrder,
    currentFilterOnlyDownloaded: Boolean,
    onSortSelected: (TelegramSortOrder) -> Unit,
    onFilterChanged: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState()
    
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        dragHandle = { BottomSheetDefaults.DragHandle() },
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = "Sort & Filter",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .border(NextColors.cardBorder(), RoundedCornerShape(16.dp))
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = "Downloaded Only",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Show only files saved locally",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = currentFilterOnlyDownloaded,
                    onCheckedChange = onFilterChanged
                )
            }
            
            Text(
                text = "Sort By",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            
            val sortOptions = listOf(
                TelegramSortOrder.DATE_ADDED_DESC to "Date added (Newest first)",
                TelegramSortOrder.DATE_ADDED_ASC to "Date added (Oldest first)",
                TelegramSortOrder.NAME_ASC to "Name (A to Z)",
                TelegramSortOrder.NAME_DESC to "Name (Z to A)",
                TelegramSortOrder.SIZE_DESC to "Size (Largest first)",
                TelegramSortOrder.SIZE_ASC to "Size (Smallest first)",
                TelegramSortOrder.DURATION_DESC to "Duration (Longest first)",
                TelegramSortOrder.DURATION_ASC to "Duration (Shortest first)"
            )
            
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(260.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                sortOptions.forEach { (order, label) ->
                    val isSelected = currentSort == order
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f)
                                else Color.Transparent
                            )
                            .clickable { onSortSelected(order) }
                            .padding(vertical = 12.dp, horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        RadioButton(
                            selected = isSelected,
                            onClick = { onSortSelected(order) }
                        )
                        Text(
                            text = label,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
            
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

internal fun formatTelegramFileSize(size: Long): String {
    if (size <= 0) return "0 B"
    val units = arrayOf("B", "KB", "MB", "GB", "TB")
    val digitGroups = (Math.log10(size.toDouble()) / Math.log10(1024.0)).toInt()
    return String.format("%.1f %s", size / Math.pow(1024.0, digitGroups.toDouble()), units[digitGroups])
}
@androidx.annotation.RequiresApi(Build.VERSION_CODES.S)
private fun createTelegramSwipeBlurEffect(radiusPx: Float): androidx.compose.ui.graphics.RenderEffect? {
    if (radiusPx <= 0.35f) return null
    return android.graphics.RenderEffect
        .createBlurEffect(radiusPx, radiusPx, android.graphics.Shader.TileMode.DECAL)
        .asComposeRenderEffect()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TelegramConnectScreen(
    isLinking: Boolean,
    linkError: String?,
    onLinkClick: (String) -> Unit,
    onNavigateUp: () -> Unit
) {
    var code by rememberSaveable { mutableStateOf("") }
    var showGuideSheet by rememberSaveable { mutableStateOf(false) }
    var containerWidthPx by remember { mutableIntStateOf(0) }
    val swipeOffsetX = remember { Animatable(0f) }
    var passedSwipeThreshold by remember { mutableStateOf(false) }
    val currentOnBack by rememberUpdatedState(onNavigateUp)
    val scope = rememberCoroutineScope()
    val haptics = dev.roxy.kryptonplayer.core.ui.components.LocalMochyHaptics.current
    val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val density = androidx.compose.ui.platform.LocalDensity.current
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val minSwipePx = with(density) { 88.dp.toPx() }

    val cleanedCode = remember(code) { TelegramViewModel.cleanToken(code) }
    val showDetectedHint = remember(code, cleanedCode) {
        code.isNotBlank() && cleanedCode.isNotBlank() && cleanedCode != code.trim()
    }
    val canSubmit = !isLinking && cleanedCode.isNotBlank()

    val copyWithToast: (String, String) -> Unit = { value, label ->
        haptics.play(dev.roxy.kryptonplayer.core.ui.components.HapticCue.TICK)
        clipboard.setText(AnnotatedString(value))
        Toast.makeText(context, "$label copied", Toast.LENGTH_SHORT).show()
    }

    val openBotSafely: () -> Unit = {
        haptics.play(dev.roxy.kryptonplayer.core.ui.components.HapticCue.TAP)
        try {
            uriHandler.openUri(TELEGRAM_BOT_URL)
        } catch (_: Exception) {
            copyWithToast(TELEGRAM_BOT_URL, "Bot URL")
        }
    }

    val dismissWithSwipe: () -> Unit = {
        scope.launch {
            val target = containerWidthPx.toFloat().coerceAtLeast(900f)
            haptics.play(dev.roxy.kryptonplayer.core.ui.components.HapticCue.TAP)
            swipeOffsetX.animateTo(target, tween(170, easing = FastOutLinearInEasing))
            currentOnBack()
        }
    }

    // Pure monochrome obsidian palette matching Mochy OnboardingDesign + Krypton theme
    val canvas = Color(0xFF000000)
    val surface = Color(0xFF141519)
    val fieldBg = Color(0xFF1C1C1E)
    val pillBg = Color(0xFF28282E)
    val lightDisc = Color(0xFFE5E5EA)
    val darkInk = Color(0xFF111114)
    val muted = Color(0xFF8E8E93)
    val subtleText = Color.White.copy(alpha = 0.68f)
    val hairline = Color.White.copy(alpha = 0.08f)
    val divider = Color.White.copy(alpha = 0.06f)
    val errorTint = Color(0xFFF07A70)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(canvas)
            .onSizeChanged { containerWidthPx = it.width }
    ) {
        // Main page layer with left-edge swipe-to-go-back translation, fade & API 31+ DECAL blur
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val offset = swipeOffsetX.value.coerceAtLeast(0f)
                    val w = containerWidthPx.toFloat().coerceAtLeast(1f)
                    val p = (offset / w).coerceIn(0f, 1f)
                    translationX = offset
                    alpha = 1f - p * 0.14f
                    if (offset > 1f) {
                        shadowElevation = 24f * (1f - p * 0.4f)
                    }
                    renderEffect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && p > 0.005f) {
                        createTelegramSwipeBlurEffect(p * 10f)
                    } else {
                        null
                    }
                }
                .background(canvas)
        ) {
            val sidePad = if (maxWidth < 340.dp) 20.dp else 26.dp

            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .widthIn(max = 560.dp)
                    .fillMaxSize()
            ) {
                // Quiet monochrome top bar: Back circle + labeled Guide pill
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = statusBarTop + 14.dp, start = sidePad, end = sidePad, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(fieldBg)
                            .bouncyPress(0.92f)
                            .clickable {
                                haptics.play(dev.roxy.kryptonplayer.core.ui.components.HapticCue.TAP)
                                currentOnBack()
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(id = UiR.drawable.mochy_arrow_back_ios),
                            contentDescription = "Back",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    Row(
                        modifier = Modifier
                            .height(36.dp)
                            .clip(CircleShape)
                            .background(fieldBg)
                            .border(0.6.dp, hairline, CircleShape)
                            .bouncyPress(0.94f)
                            .clickable {
                                haptics.play(dev.roxy.kryptonplayer.core.ui.components.HapticCue.TAP)
                                showGuideSheet = true
                            }
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            painter = painterResource(id = UiR.drawable.ic_custom_shield),
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.88f),
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "Guide",
                            fontFamily = dev.roxy.kryptonplayer.core.ui.theme.JioHotstarFontFamily,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White
                        )
                    }
                }

                // Scrollable body
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = sidePad)
                        .padding(top = 20.dp, bottom = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(24.dp)
                ) {
                    // Airy pairing hero: authentic Krypton scalloped mark <-> monochrome Telegram plane
                    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(CircleShape)
                                    .background(fieldBg)
                                    .border(0.75.dp, Color.White.copy(alpha = 0.10f), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    painter = painterResource(id = UiR.drawable.ic_launcher_monochrome),
                                    contentDescription = "Krypton Player",
                                    tint = Color.White,
                                    modifier = Modifier.size(30.dp)
                                )
                            }

                            // Crisp 3-dot link indicator (lights up white when a code is ready or linking)
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val dotColor = when {
                                    isLinking || canSubmit -> Color.White
                                    else -> Color.White.copy(alpha = 0.28f)
                                }
                                repeat(3) { idx ->
                                    val dotSize = if (idx == 1) 5.dp else 3.5.dp
                                    Box(
                                        modifier = Modifier
                                            .size(dotSize)
                                            .clip(CircleShape)
                                            .background(dotColor)
                                    )
                                }
                            }

                            Box(
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(CircleShape)
                                    .background(if (isLinking) fieldBg else lightDisc)
                                    .then(
                                        if (isLinking) Modifier.border(0.75.dp, Color.White.copy(alpha = 0.14f), CircleShape)
                                        else Modifier
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                if (isLinking) {
                                    LottieStickerImage(
                                        resId = UiR.raw.anim_telegram_lock_open,
                                        size = 30.dp,
                                        isPlaying = true,
                                        contentDescription = "Linking"
                                    )
                                } else {
                                    Icon(
                                        painter = painterResource(id = UiR.drawable.ic_telegram_monochrome),
                                        contentDescription = "Telegram",
                                        tint = darkInk,
                                        modifier = Modifier.size(26.dp)
                                    )
                                }
                            }
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "Telegram Cloud",
                                fontFamily = dev.roxy.kryptonplayer.core.ui.theme.JioHotstarFontFamily,
                                fontSize = 34.sp,
                                lineHeight = 38.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = (-1.2).sp,
                                color = Color.White
                            )
                            Text(
                                text = "Paste the code from @kryptonplayerbot to stream and save your Telegram videos in HD.",
                                fontFamily = dev.roxy.kryptonplayer.core.ui.theme.JioHotstarFontFamily,
                                fontSize = 15.sp,
                                lineHeight = 21.sp,
                                color = muted
                            )
                        }
                    }

                    // Focused authentication input section (borderless, no nested boxy card)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateContentSize(tween(180)),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "LINKING CODE",
                            fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 1.sp,
                            color = muted,
                            modifier = Modifier.padding(start = 4.dp)
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(56.dp)
                                .clip(CircleShape)
                                .background(fieldBg)
                                .border(
                                    width = 0.75.dp,
                                    color = when {
                                        linkError != null -> errorTint.copy(alpha = 0.48f)
                                        canSubmit -> Color.White.copy(alpha = 0.22f)
                                        else -> hairline
                                    },
                                    shape = CircleShape
                                )
                                .padding(start = 18.dp, end = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                painter = painterResource(id = UiR.drawable.token),
                                contentDescription = null,
                                tint = if (code.isNotBlank()) Color.White else muted,
                                modifier = Modifier.size(18.dp)
                            )

                            Box(
                                modifier = Modifier.weight(1f),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                if (code.isEmpty()) {
                                    Text(
                                        text = "ARCH-XXXX or bot link",
                                        fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                                        fontSize = 13.5.sp,
                                        color = muted.copy(alpha = 0.65f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                androidx.compose.foundation.text.BasicTextField(
                                    value = code,
                                    onValueChange = { code = it },
                                    singleLine = true,
                                    enabled = !isLinking,
                                    textStyle = androidx.compose.ui.text.TextStyle(
                                        fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color.White
                                    ),
                                    cursorBrush = androidx.compose.ui.graphics.SolidColor(Color.White),
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                    keyboardActions = KeyboardActions(
                                        onDone = {
                                            if (canSubmit) onLinkClick(code)
                                        }
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }

                            if (code.isNotEmpty()) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(CircleShape)
                                        .background(pillBg)
                                        .bouncyPress(0.92f)
                                        .clickable(enabled = !isLinking) {
                                            haptics.play(dev.roxy.kryptonplayer.core.ui.components.HapticCue.TICK)
                                            code = ""
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = NextIcons.Close,
                                        contentDescription = "Clear",
                                        tint = Color.White.copy(alpha = 0.85f),
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            } else {
                                Row(
                                    modifier = Modifier
                                        .height(38.dp)
                                        .clip(CircleShape)
                                        .background(lightDisc)
                                        .bouncyPress(0.94f)
                                        .clickable(enabled = !isLinking) {
                                            val pasted = clipboard.getText()?.text?.trim().orEmpty()
                                            if (pasted.isNotEmpty()) {
                                                haptics.play(dev.roxy.kryptonplayer.core.ui.components.HapticCue.TICK)
                                                code = pasted
                                            } else {
                                                Toast.makeText(context, "Clipboard is empty", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                        .padding(horizontal = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ContentPaste,
                                        contentDescription = "Paste",
                                        tint = darkInk,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = "Paste",
                                        fontFamily = dev.roxy.kryptonplayer.core.ui.theme.JioHotstarFontFamily,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = darkInk
                                    )
                                }
                            }
                        }

                        // Smart parsed token confirmation (only appears when cleaning a URL/command prefix)
                        AnimatedVisibility(visible = showDetectedHint) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                LottieStickerImage(
                                    resId = UiR.raw.anim_telegram_check,
                                    size = 15.dp,
                                    isPlaying = true,
                                    contentDescription = null
                                )
                                Text(
                                    text = "Detected code: $cleanedCode",
                                    fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                                    fontSize = 11.5.sp,
                                    color = subtleText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        // Soft inline error banner
                        AnimatedVisibility(visible = linkError != null) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color(0xFF231619))
                                    .padding(horizontal = 14.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ErrorOutline,
                                    contentDescription = null,
                                    tint = errorTint,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = linkError.orEmpty(),
                                    fontFamily = dev.roxy.kryptonplayer.core.ui.theme.JioHotstarFontFamily,
                                    fontSize = 12.5.sp,
                                    lineHeight = 17.sp,
                                    color = errorTint
                                )
                            }
                        }

                        // Single quiet row of quick bot actions
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ConnectMiniChip(
                                icon = Icons.Rounded.OpenInNew,
                                label = "Open Bot",
                                onClick = openBotSafely
                            )
                            ConnectMiniChip(
                                label = "/token",
                                isMono = true,
                                onClick = { copyWithToast("/token", "/token") }
                            )
                            ConnectMiniChip(
                                label = "/start",
                                isMono = true,
                                onClick = { copyWithToast("/start", "/start") }
                            )
                        }
                    }

                    // Single clean guide sheet trigger (authentic monochrome animated shield)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(surface)
                            .border(0.6.dp, hairline, RoundedCornerShape(20.dp))
                            .bouncyPress(0.985f)
                            .clickable {
                                haptics.play(dev.roxy.kryptonplayer.core.ui.components.HapticCue.TAP)
                                showGuideSheet = true
                            }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(pillBg),
                            contentAlignment = Alignment.Center
                        ) {
                            LottieStickerImage(
                                resId = UiR.raw.anim_telegram_shield,
                                size = 22.dp,
                                isPlaying = true,
                                contentDescription = null
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "How Telegram Cloud works",
                                fontFamily = dev.roxy.kryptonplayer.core.ui.theme.JioHotstarFontFamily,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White
                            )
                            Text(
                                text = "Setup steps, commands & privacy",
                                fontFamily = dev.roxy.kryptonplayer.core.ui.theme.JioHotstarFontFamily,
                                fontSize = 12.sp,
                                color = muted
                            )
                        }
                        Icon(
                            painter = painterResource(id = UiR.drawable.mochy_chevron_right),
                            contentDescription = "Open guide",
                            tint = muted,
                            modifier = Modifier.size(16.dp)
                        )
                    }

                    // Restrained monochrome capabilities list (no neon dots or boxy clutter)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        MochyConnectFeatureRow(
                            icon = Icons.Rounded.PlayArrow,
                            title = "Stream directly in HD",
                            subtitle = "Zero wait — play files straight from Telegram"
                        )
                        HorizontalDivider(thickness = 0.5.dp, color = divider)
                        MochyConnectFeatureRow(
                            icon = Icons.Rounded.Download,
                            title = "Offline downloads & auto-cache",
                            subtitle = "Pause, resume & control Wi-Fi usage"
                        )
                        HorizontalDivider(thickness = 0.5.dp, color = divider)
                        MochyConnectFeatureRow(
                            icon = Icons.Rounded.Groups,
                            title = "Channels, Reels & Watch Party",
                            subtitle = "Browse channels and watch synced with friends"
                        )
                    }
                }

                // Pinned bottom CTA with soft top fade (matching Mochy OnboardingDesign.kt)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(canvas)
                        .navigationBarsPadding()
                        .imePadding()
                        .padding(horizontal = sidePad)
                        .padding(top = 8.dp, bottom = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .clip(CircleShape)
                            .background(if (canSubmit || isLinking) Color.White else fieldBg)
                            .bouncyPress(if (canSubmit) 0.97f else 1f)
                            .clickable(enabled = canSubmit) {
                                haptics.play(dev.roxy.kryptonplayer.core.ui.components.HapticCue.TAP)
                                onLinkClick(code)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        if (isLinking) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.2.dp,
                                    color = darkInk,
                                    trackColor = darkInk.copy(alpha = 0.22f)
                                )
                                Text(
                                    text = "Linking…",
                                    fontFamily = dev.roxy.kryptonplayer.core.ui.theme.JioHotstarFontFamily,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = darkInk
                                )
                            }
                        } else {
                            Text(
                                text = "Link Account",
                                fontFamily = dev.roxy.kryptonplayer.core.ui.theme.JioHotstarFontFamily,
                                fontSize = 15.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (canSubmit) darkInk else Color.White.copy(alpha = 0.34f)
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            painter = painterResource(id = UiR.drawable.ic_custom_lock),
                            contentDescription = null,
                            tint = muted,
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = "Token only · Never asks for phone number or OTP",
                            fontFamily = dev.roxy.kryptonplayer.core.ui.theme.JioHotstarFontFamily,
                            fontSize = 11.5.sp,
                            color = muted
                        )
                    }
                }
            }
        }

        // Subtle left-edge swipe-to-go-back zone below top Back button
        if (!showGuideSheet) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(top = statusBarTop + 62.dp)
                    .width(28.dp)
                    .fillMaxHeight()
                    .pointerInput(containerWidthPx) {
                        detectHorizontalDragGestures(
                            onDragStart = { passedSwipeThreshold = false },
                            onDragEnd = {
                                val threshold = maxOf(containerWidthPx * 0.28f, minSwipePx)
                                if (swipeOffsetX.value >= threshold) {
                                    dismissWithSwipe()
                                } else {
                                    scope.launch {
                                        swipeOffsetX.animateTo(
                                            0f,
                                            spring(dampingRatio = 0.84f, stiffness = 420f)
                                        )
                                    }
                                }
                            },
                            onDragCancel = {
                                scope.launch {
                                    swipeOffsetX.animateTo(
                                        0f,
                                        spring(dampingRatio = 0.84f, stiffness = 420f)
                                    )
                                }
                            },
                            onHorizontalDrag = { change, dragAmount ->
                                val next = (swipeOffsetX.value + dragAmount).coerceAtLeast(0f)
                                if (next > 0f || dragAmount > 0f) {
                                    change.consume()
                                    val threshold = maxOf(containerWidthPx * 0.28f, minSwipePx)
                                    val crossed = next >= threshold
                                    if (crossed != passedSwipeThreshold) {
                                        passedSwipeThreshold = crossed
                                        haptics.play(dev.roxy.kryptonplayer.core.ui.components.HapticCue.TICK)
                                    }
                                    scope.launch { swipeOffsetX.snapTo(next) }
                                }
                            }
                        )
                    }
            )
        }
    }

    if (showGuideSheet) {
        TelegramCloudGuideSheet(onDismiss = { showGuideSheet = false })
    }
}

@Composable
private fun MochyConnectFeatureRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(Color(0xFF1C1C1E))
                .border(0.6.dp, Color.White.copy(alpha = 0.08f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.92f),
                modifier = Modifier.size(16.dp)
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(1.dp)
        ) {
            Text(
                text = title,
                fontFamily = dev.roxy.kryptonplayer.core.ui.theme.JioHotstarFontFamily,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White
            )
            Text(
                text = subtitle,
                fontFamily = dev.roxy.kryptonplayer.core.ui.theme.JioHotstarFontFamily,
                fontSize = 12.sp,
                color = Color(0xFF8E8E93)
            )
        }
    }
}

@Composable
private fun ConnectMiniChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    isMono: Boolean = false,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(Color(0xFF1C1C1E))
            .border(0.6.dp, Color.White.copy(alpha = 0.08f), CircleShape)
            .bouncyPress(0.94f)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = Color.White.copy(alpha = 0.9f),
                modifier = Modifier.size(13.dp)
            )
        }
        Text(
            text = label,
            fontFamily = if (isMono) androidx.compose.ui.text.font.FontFamily.Monospace else dev.roxy.kryptonplayer.core.ui.theme.JioHotstarFontFamily,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color.White
        )
    }
}

@Composable
private fun StepItem(
    number: Int,
    text: String,
    content: @Composable (() -> Unit)? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .background(MaterialTheme.colorScheme.primaryContainer, CircleShape)
                .border(NextColors.cardBorder(MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = number.toString(),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
        Column(
            modifier = Modifier.weight(1f)
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (content != null) {
                Spacer(modifier = Modifier.height(4.dp))
                content()
            }
        }
    }
}


@Composable
fun TelegramChannelsHeroBanner(
    title: String,
    subtitle: String,
    onAddChannel: () -> Unit,
    modifier: Modifier = Modifier
) {
    val primaryColor = MaterialTheme.colorScheme.primary
    val secondaryColor = MaterialTheme.colorScheme.secondary

    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        border = NextColors.cardBorder(),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            primaryColor.copy(alpha = 0.20f),
                            secondaryColor.copy(alpha = 0.10f),
                            Color.Transparent
                        )
                    )
                )
                .padding(18.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(CircleShape)
                            .background(primaryColor.copy(alpha = 0.18f))
                            .border(1.dp, primaryColor.copy(alpha = 0.35f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Chat,
                            contentDescription = null,
                            tint = primaryColor,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    Column {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Button(
                    onClick = onAddChannel,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Add,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Add", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
fun WatchPartyBanner(
    onJoinClick: () -> Unit
) {
    val infiniteTransition = rememberInfiniteTransition(label = "popcornPulse")
    val scale by infiniteTransition.animateFloat(
        initialValue = 0.9f,
        targetValue = 1.1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "popcornPulse"
    )

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        border = NextColors.cardBorder(MaterialTheme.colorScheme.primary.copy(alpha = 0.3f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .background(
                        brush = androidx.compose.ui.graphics.Brush.radialGradient(
                            colors = listOf(
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.25f),
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.0f)
                            )
                        ),
                        shape = CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.LiveTv,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .size(28.dp)
                        .graphicsLayer(
                            scaleX = scale,
                            scaleY = scale
                        )
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Sync Play (Watch Party)",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Text(
                    text = "Watch videos synchronously with friends. Long-press any video to host a room, or tap join.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                )
                Spacer(modifier = Modifier.height(12.dp))
                Button(
                    onClick = onJoinClick,
                    shape = RoundedCornerShape(20.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary
                    ),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                    modifier = Modifier.height(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.LiveTv,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Join Watch Party", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun AnimatedAddChannelItem(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.92f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "addButtonScale"
    )
    
    var targetRotation by remember { mutableFloatStateOf(0f) }
    val rotation by animateFloatAsState(
        targetValue = targetRotation,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow
        ),
        label = "addButtonRotation"
    )
    
    val infiniteTransition = rememberInfiniteTransition(label = "glowTransition")
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.4f,
        targetValue = 0.85f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseAlpha"
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .width(64.dp)
            .clip(RoundedCornerShape(8.dp))
            .tvFocusable(shape = RoundedCornerShape(8.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = {
                    targetRotation += 90f
                    onClick()
                }
            )
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .padding(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f))
                .border(
                    width = 1.5.dp,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = pulseAlpha),
                    shape = CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Filled.Add,
                contentDescription = "Add Channel",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .size(20.dp)
                    .graphicsLayer {
                        rotationZ = rotation
                    }
            )
        }
        
        Spacer(modifier = Modifier.height(4.dp))
        
        Text(
            text = "Add",
            style = MaterialTheme.typography.labelSmall,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.primary
        )
    }
}

private fun mochySmoothStep(from: Float, to: Float, x: Float): Float {
    val t = ((x - from) / (to - from)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

@Composable
private fun MochiTopCircleButton(
    onClick: () -> Unit,
    morph: Float = 0f,
    size: Dp = 34.dp,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .drawBehind {
                drawCircle(Color.Black.copy(alpha = 0.34f + 0.14f * morph.coerceIn(0f, 1f)))
            }
            .border(0.6.dp, Color.White.copy(alpha = 0.14f), CircleShape)
            .tvFocusable(shape = CircleShape)
            .bouncyPress()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        content = content,
    )
}

@Composable
private fun MochiHeroCircleAction(
    onClick: () -> Unit,
    enabled: Boolean = true,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = if (enabled) 0.68f else 0.24f))
            .then(if (enabled) Modifier.bouncyPress() else Modifier)
            .tvFocusable(shape = CircleShape, enabled = enabled)
            .clickable(
                enabled = enabled,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        content = content,
    )
}

@Composable
private fun MochiProfileHeroBanner(
    bitmap: Bitmap?,
    height: Dp,
    scrollProgress: () -> Float,
    backgroundColor: Color,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(height)
            .graphicsLayer {
                val p = scrollProgress().coerceIn(0f, 1f)
                translationY = -p * size.height * 0.8f
                val zoom = 1f + p * 0.18f
                scaleX = zoom
                scaleY = zoom
                transformOrigin = TransformOrigin(0.5f, 0.35f)
                alpha = 1f - mochySmoothStep(0.24f, 0.88f, p)
                compositingStrategy = if (p > 0f && p < 0.88f) {
                    CompositingStrategy.Offscreen
                } else {
                    CompositingStrategy.Auto
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && p > 0.02f) {
                    val softRadius = mochySmoothStep(0.02f, 0.72f, p) * 28f
                    renderEffect = createMochyElementBlurEffect(softRadius)
                }
            }
            .drawWithContent {
                drawContent()
                val p = scrollProgress().coerceIn(0f, 1f)
                if (p > 0f && p < 0.88f) {
                    drawRect(Color.Black.copy(alpha = 0.22f * p))
                }
            },
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                Color(0xFF232632),
                                Color(0xFF101218),
                                backgroundColor,
                            ),
                        ),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(id = NextIcons.TelegramMonochrome),
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.08f),
                    modifier = Modifier.size(130.dp),
                )
            }
        }

        // Mochy BannerScrims: top readability dim + soft melt into page backgroundColor
        Box(
            modifier = Modifier
                .matchParentSize()
                .drawBehind {
                    val h = size.height
                    drawRect(Color.Black.copy(alpha = 0.14f))
                    drawRect(
                        brush = Brush.verticalGradient(
                            0f to Color.Black.copy(alpha = 0.52f),
                            1f to Color.Transparent,
                            endY = h * 0.30f,
                        ),
                        size = androidx.compose.ui.geometry.Size(size.width, h * 0.30f),
                    )
                    drawRect(
                        brush = Brush.verticalGradient(
                            0f to Color.Transparent,
                            0.50f to backgroundColor.copy(alpha = 0.56f),
                            0.82f to backgroundColor.copy(alpha = 0.92f),
                            1f to backgroundColor,
                            startY = h * 0.40f,
                            endY = h,
                        ),
                        topLeft = Offset(0f, h * 0.40f),
                        size = androidx.compose.ui.geometry.Size(size.width, h * 0.60f),
                    )
                },
        )
    }
}

private fun formatCloudBytes(bytes: Long): String {
    if (bytes <= 0L) return ""
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    val gb = mb / 1024.0
    return when {
        gb >= 1.0 -> String.format(java.util.Locale.US, "%.1f GB", gb)
        mb >= 1.0 -> String.format(java.util.Locale.US, "%.0f MB", mb)
        else -> String.format(java.util.Locale.US, "%.0f KB", kb.coerceAtLeast(1.0))
    }
}

/** Resolves a clean user display name strictly from Telegram's first_name without falling back to @username. */
internal fun resolveTelegramDisplayName(
    firstName: String?,
    fallback: String = "Telegram Cloud",
): String {
    return firstName
        ?.trim()
        ?.takeIf { it.isNotEmpty() && !it.equals("Unknown", ignoreCase = true) }
        ?: fallback
}

/** Resolves a clean channel title, stripping any accidental @ handle if falling back to username. */
internal fun resolveTelegramChannelTitle(
    title: String?,
    username: String? = null,
    fallback: String = "Channel",
): String {
    return title
        ?.trim()
        ?.takeIf { it.isNotEmpty() }
        ?: username
            ?.trim()
            ?.removePrefix("@")
            ?.takeIf { it.isNotEmpty() && !it.equals("Unknown", ignoreCase = true) }
        ?: fallback
}

/** Formats subscriber and member counts compactly (e.g. 1.2K, 1.5M). */
internal fun formatTelegramCountCompact(count: Int): String {
    return when {
        count >= 1_000_000 -> String.format("%.1fM", count / 1_000_000f).replace(".0", "")
        count >= 1000 -> String.format("%.1fK", count / 1000f).replace(".0", "")
        else -> count.toString()
    }
}

/** Formats the channel subtitle strictly from subscriber/video counts without exposing @username. */
internal fun formatTelegramChannelStatsSubtitle(
    memberCount: Int,
    videoCount: Int,
    emptyFallback: String = "Telegram Channel",
): String = buildString {
    if (memberCount > 0) {
        append("${formatTelegramCountCompact(memberCount)} subs")
    }
    if (videoCount > 0) {
        if (isNotEmpty()) append(" • ")
        append("$videoCount videos")
    }
    if (isEmpty()) {
        append(emptyFallback)
    }
}

/**
 * Matches Telegram Cloud / Channel videos against saved playback progress using exact URI,
 * `fileId`, `/api/stream/<id>`, and offline filename so Continue watching & Recently played
 * still update when `getPlayableUri()` adds `&username=` or switches to an offline `file://` path.
 */
private fun resolveTelegramRecentOrContinue(
    videos: List<Video>,
    progressMap: Map<String, Pair<Long, Long>>,
): Pair<Video, String>? {
    if (videos.isEmpty() || progressMap.isEmpty()) return null
    val byFileId = HashMap<String, Pair<Long, Long>>()
    val byFileName = HashMap<String, Pair<Long, Long>>()

    fun putNewer(map: MutableMap<String, Pair<Long, Long>>, key: String, value: Pair<Long, Long>) {
        val existing = map[key]
        if (existing == null || value.second > existing.second) {
            map[key] = value
        }
    }

    progressMap.forEach { (uriKey, pair) ->
        if (pair.second <= 0L) return@forEach
        val fileId = extractTelegramProgressFileId(uriKey)
        if (!fileId.isNullOrBlank()) putNewer(byFileId, fileId, pair)
        if (uriKey.startsWith("file://") || uriKey.startsWith("/")) {
            val baseName = runCatching {
                java.net.URLDecoder.decode(uriKey.substringBefore('?').substringAfterLast('/'), "UTF-8")
            }.getOrElse { uriKey.substringBefore('?').substringAfterLast('/') }.lowercase()
            if (baseName.length >= 6 && baseName != "video.mp4") {
                putNewer(byFileName, baseName, pair)
            }
        }
    }

    var bestInProgress: Pair<Video, Long>? = null
    var bestRecent: Pair<Video, Long>? = null
    for (video in videos) {
        val candidates = ArrayList<Pair<Long, Long>>(4)
        progressMap[video.uriString]?.let(candidates::add)
        progressMap[video.path]?.let(candidates::add)
        video.externalId?.takeIf { it.isNotBlank() }?.let { ext ->
            byFileId[ext]?.let(candidates::add)
        }
        extractTelegramProgressFileId(video.uriString)?.let { fid ->
            byFileId[fid]?.let(candidates::add)
        }
        val nameKey = video.nameWithExtension.lowercase()
        if (nameKey.length >= 6 && nameKey != "video.mp4") {
            byFileName[nameKey]?.let(candidates::add)
        }
        val latest = candidates.filter { it.second > 0L }.maxByOrNull { it.second } ?: continue
        val pos = latest.first
        val lastPlayed = latest.second
        if (bestRecent == null || lastPlayed > bestRecent!!.second) {
            bestRecent = video.copy(
                playbackPosition = pos,
                lastPlayedAt = java.util.Date(lastPlayed),
            ) to lastPlayed
        }
        val isFinished = video.duration > 0L && pos >= video.duration * 0.95f
        if (pos > 2_000L && !isFinished) {
            if (bestInProgress == null || lastPlayed > bestInProgress!!.second) {
                bestInProgress = video.copy(
                    playbackPosition = pos,
                    lastPlayedAt = java.util.Date(lastPlayed),
                ) to lastPlayed
            }
        }
    }

    return when {
        bestInProgress != null -> bestInProgress!!.first to "Continue watching"
        bestRecent != null -> bestRecent!!.first to "Recently played"
        else -> null
    }
}

private fun extractTelegramProgressFileId(rawUri: String): String? {
    if ("fileId=" in rawUri) {
        return rawUri.substringAfter("fileId=").substringBefore('&').substringBefore('#')
            .takeIf { it.isNotBlank() }
    }
    if ("/api/stream/" in rawUri) {
        return rawUri.substringAfter("/api/stream/").substringBefore('?').substringBefore('/')
            .takeIf { it.isNotBlank() }
    }
    return null
}
