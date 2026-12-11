@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package dev.roxy.kryptonplayer.core.ui.components

import android.Manifest
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import coil3.request.ImageRequest
import coil3.request.crossfade
import dev.roxy.kryptonplayer.core.data.torrent.NetworkFileKind
import dev.roxy.kryptonplayer.core.data.torrent.NetworkTorrentBridge
import dev.roxy.kryptonplayer.core.data.torrent.NetworkTorrentFileActionState
import dev.roxy.kryptonplayer.core.data.torrent.NetworkTorrentFileUi
import dev.roxy.kryptonplayer.core.data.torrent.NetworkTorrentUiState
import java.io.File

private val TORRENT_ACCENT = Color(0xFF38BDF8)
private val SUCCESS_ACCENT = Color(0xFF4ADE80)
private val SANDBOX_SHIELD_GREEN = Color(0xFF4CD964)
private val SANDBOX_SHIELD_FILL = Color(0x1F30D158)

@Composable
fun NetworkTorrentExplorerSheet(
    bridge: NetworkTorrentBridge,
    onBackToUrlInput: () -> Unit,
    onClose: () -> Unit,
    onPlayStream: (String) -> Unit,
) {
    val context = LocalContext.current
    DisposableEffect(Unit) {
        dev.roxy.kryptonplayer.core.common.AppDiagnosticsHub.recordOverlay("NetworkTorrentExplorerSheet", true, "NetworkStream")
        onDispose {
            dev.roxy.kryptonplayer.core.common.AppDiagnosticsHub.recordOverlay("NetworkTorrentExplorerSheet", false, "NetworkStream")
        }
    }
    val uiState by bridge.uiState.collectAsStateWithLifecycle()
    val fileStates by bridge.fileStates.collectAsStateWithLifecycle()
    val sandboxState by bridge.sandboxState.collectAsStateWithLifecycle()

    val activePackId = (uiState as? NetworkTorrentUiState.Ready)?.packId
    var selectedFilter by rememberSaveable(activePackId) { mutableStateOf("ALL") }
    var fileSearchQuery by rememberSaveable(activePackId) { mutableStateOf("") }
    var galleryStartIndex by remember { mutableStateOf<Int?>(null) }
    var galleryImagesSnapshot by remember { mutableStateOf<List<NetworkTorrentFileUi>>(emptyList()) }
    var pendingPermissionFile by remember { mutableStateOf<NetworkTorrentFileUi?>(null) }
    var showSandboxSheet by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(showSandboxSheet) {
        if (showSandboxSheet) {
            bridge.refreshSandboxStats()
        }
    }

    val writePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val file = pendingPermissionFile
        pendingPermissionFile = null
        if (granted && file != null) {
            bridge.downloadFileToLocalStorage(file)
        } else if (!granted) {
            Toast.makeText(context, "Storage permission required to save in Downloads", Toast.LENGTH_SHORT).show()
        }
    }

    LaunchedEffect(fileStates, pendingPermissionFile) {
        val current = uiState as? NetworkTorrentUiState.Ready ?: return@LaunchedEffect
        val needsPermKey = fileStates.entries.firstOrNull { it.value.needsStoragePermission }?.key ?: return@LaunchedEffect
        val target = current.files.firstOrNull { it.fileKey == needsPermKey } ?: return@LaunchedEffect
        if (pendingPermissionFile?.fileKey != target.fileKey) {
            pendingPermissionFile = target
            writePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }
    }

    MochiActionBottomSheet(
        onDismissRequest = onClose,
        scrollable = false,
    ) {
        when (val state = uiState) {
            NetworkTorrentUiState.Idle,
            is NetworkTorrentUiState.Resolving -> {
                val resolving = state as? NetworkTorrentUiState.Resolving
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    MochiActionSheetHeader(
                        title = resolving?.title ?: "Resolving Source",
                        subtitle = resolving?.detail ?: "Connecting to peers & extracting metadata...",
                        leading = {
                            CircularProgressIndicator(
                                modifier = Modifier.size(22.dp),
                                color = TORRENT_ACCENT,
                                strokeWidth = 2.2.dp,
                            )
                        },
                        titleBadge = {
                            MochiSandboxBadge(
                                verified = sandboxState.isolatedProcessVerified,
                                onClick = { showSandboxSheet = true },
                            )
                        },
                        trailing = {
                            IconButton(onClick = onBackToUrlInput) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Cancel",
                                    tint = MochiTokens.SubtleText,
                                )
                            }
                        },
                    )
                    if (resolving?.progress != null) {
                        LinearProgressIndicator(
                            progress = { resolving.progress!!.coerceIn(0.05f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(CircleShape),
                            color = TORRENT_ACCENT,
                            trackColor = Color.White.copy(alpha = 0.12f),
                            strokeCap = StrokeCap.Round,
                        )
                    } else {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(CircleShape),
                            color = TORRENT_ACCENT,
                            trackColor = Color.White.copy(alpha = 0.12f),
                            strokeCap = StrokeCap.Round,
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    MochiActionPill(
                        label = "Back to Network Stream",
                        icon = Icons.AutoMirrored.Rounded.ArrowBack,
                        onClick = onBackToUrlInput,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            is NetworkTorrentUiState.Error -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    MochiActionSheetHeader(
                        title = "Could Not Resolve Pack",
                        subtitle = state.message,
                        titleBadge = {
                            MochiSandboxBadge(
                                verified = sandboxState.isolatedProcessVerified,
                                onClick = { showSandboxSheet = true },
                            )
                        },
                        trailing = {
                            IconButton(onClick = onClose) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Close",
                                    tint = MochiTokens.SubtleText,
                                )
                            }
                        },
                    )
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MochiTokens.DestructiveSurface,
                        border = BorderStroke(0.6.dp, MochiTokens.DestructiveAccent.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = state.message,
                            color = MochiTokens.DestructiveAccent,
                            fontSize = 12.5.sp,
                            modifier = Modifier.padding(14.dp),
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    MochiActionPill(
                        label = "Back to URL / File Picker",
                        icon = Icons.AutoMirrored.Rounded.ArrowBack,
                        onClick = onBackToUrlInput,
                        isPrimary = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            is NetworkTorrentUiState.Ready -> {
                val videoCount = remember(state.files) { state.files.count { it.kind == NetworkFileKind.VIDEO } }
                val imageCount = remember(state.files) { state.files.count { it.kind == NetworkFileKind.IMAGE } }
                val archiveCount = remember(state.files) { state.files.count { it.kind == NetworkFileKind.ARCHIVE } }
                val subtitleCount = remember(state.files) { state.files.count { it.kind == NetworkFileKind.SUBTITLE } }
                val otherCount = remember(state.files) { state.files.count { it.kind == NetworkFileKind.OTHER } }
                val extractableArchiveCount = remember(state.files) {
                    state.files.count {
                        it.kind == NetworkFileKind.ARCHIVE &&
                            (it.fileName.endsWith(".zip", ignoreCase = true) ||
                                it.fileName.endsWith(".cbz", ignoreCase = true))
                    }
                }

                val filteredFiles = remember(state.files, selectedFilter, fileSearchQuery) {
                    val byKind = when (selectedFilter) {
                        "VIDEOS" -> state.files.filter { it.kind == NetworkFileKind.VIDEO }
                        "IMAGES" -> state.files.filter { it.kind == NetworkFileKind.IMAGE }
                        "ARCHIVES" -> state.files.filter { it.kind == NetworkFileKind.ARCHIVE }
                        "SUBTITLES" -> state.files.filter { it.kind == NetworkFileKind.SUBTITLE }
                        "OTHER" -> state.files.filter { it.kind == NetworkFileKind.OTHER }
                        else -> state.files
                    }
                    val trimmedSearch = fileSearchQuery.trim()
                    if (trimmedSearch.isEmpty()) {
                        byKind
                    } else {
                        byKind.filter {
                            it.fileName.contains(trimmedSearch, ignoreCase = true) ||
                                it.relativePath.contains(trimmedSearch, ignoreCase = true)
                        }
                    }
                }

                MochiActionSheetHeader(
                    title = state.title,
                    subtitle = "${state.formattedTotalSize} • ${state.files.size} files",
                    leading = {
                        Icon(
                            imageVector = when (state.sourceType.uppercase()) {
                                "ZIP", "CBZ" -> Icons.Rounded.FolderZip
                                else -> Icons.Rounded.Movie
                            },
                            contentDescription = null,
                            tint = TORRENT_ACCENT,
                            modifier = Modifier.size(22.dp),
                        )
                    },
                    titleBadge = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Surface(
                                shape = RoundedCornerShape(7.dp),
                                color = TORRENT_ACCENT.copy(alpha = 0.16f),
                                border = BorderStroke(0.6.dp, TORRENT_ACCENT.copy(alpha = 0.4f)),
                            ) {
                                Text(
                                    text = state.sourceType.uppercase(),
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                            MochiSandboxBadge(
                                text = if (state.sandboxVerified) "SANDBOX" else "SANDBOX BETA",
                                verified = state.sandboxVerified,
                                onClick = { showSandboxSheet = true },
                            )
                        }
                    },
                    trailing = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = { showSandboxSheet = true },
                                modifier = Modifier.size(34.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Shield,
                                    contentDescription = "Sandbox Shield",
                                    tint = if (state.sandboxVerified) SANDBOX_SHIELD_GREEN else MochiTokens.SubtleText,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            IconButton(
                                onClick = onBackToUrlInput,
                                modifier = Modifier.size(34.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = "Back",
                                    tint = MochiTokens.SubtleText,
                                )
                            }
                        }
                    },
                )

                if (state.blockedUnsafeCount > 0) {
                    Surface(
                        onClick = { showSandboxSheet = true },
                        shape = RoundedCornerShape(12.dp),
                        color = SANDBOX_SHIELD_FILL,
                        border = BorderStroke(0.6.dp, SANDBOX_SHIELD_GREEN.copy(alpha = 0.40f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Shield,
                                contentDescription = null,
                                tint = SANDBOX_SHIELD_GREEN,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = "Sandbox Shield blocked ${state.blockedUnsafeCount} unsafe executable/script file(s)",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = Color.White,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }

                if (state.files.size > 4) {
                    OutlinedTextField(
                        value = fileSearchQuery,
                        onValueChange = { fileSearchQuery = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        placeholder = {
                            Text(
                                text = "Filter files in pack...",
                                color = MochiTokens.SubtleText,
                                fontSize = 12.5.sp,
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = null,
                                tint = MochiTokens.SubtleText,
                                modifier = Modifier.size(17.dp),
                            )
                        },
                        trailingIcon = if (fileSearchQuery.isNotEmpty()) {
                            {
                                IconButton(
                                    onClick = { fileSearchQuery = "" },
                                    modifier = Modifier.size(30.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Clear filter",
                                        tint = MochiTokens.SubtleText,
                                        modifier = Modifier.size(15.dp),
                                    )
                                }
                            }
                        } else {
                            null
                        },
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = MochiTokens.CardSurface,
                            unfocusedContainerColor = MochiTokens.CardSurface,
                            focusedBorderColor = Color.White.copy(alpha = 0.65f),
                            unfocusedBorderColor = MochiTokens.HairlineBorder,
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            cursorColor = Color.White,
                        ),
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    ExplorerFilterPill(
                        label = "All (${state.files.size})",
                        selected = selectedFilter == "ALL",
                        onClick = { selectedFilter = "ALL" },
                    )
                    if (videoCount > 0) {
                        ExplorerFilterPill(
                            label = "Videos ($videoCount)",
                            selected = selectedFilter == "VIDEOS",
                            onClick = { selectedFilter = if (selectedFilter == "VIDEOS") "ALL" else "VIDEOS" },
                        )
                    }
                    if (imageCount > 0) {
                        ExplorerFilterPill(
                            label = "Images ($imageCount)",
                            selected = selectedFilter == "IMAGES",
                            onClick = { selectedFilter = if (selectedFilter == "IMAGES") "ALL" else "IMAGES" },
                        )
                    }
                    if (archiveCount > 0) {
                        ExplorerFilterPill(
                            label = "Archives ($archiveCount)",
                            selected = selectedFilter == "ARCHIVES",
                            onClick = { selectedFilter = if (selectedFilter == "ARCHIVES") "ALL" else "ARCHIVES" },
                        )
                    }
                    if (subtitleCount > 0) {
                        ExplorerFilterPill(
                            label = "Subtitles ($subtitleCount)",
                            selected = selectedFilter == "SUBTITLES",
                            onClick = { selectedFilter = if (selectedFilter == "SUBTITLES") "ALL" else "SUBTITLES" },
                        )
                    }
                    if (otherCount > 0) {
                        ExplorerFilterPill(
                            label = "Files ($otherCount)",
                            selected = selectedFilter == "OTHER",
                            onClick = { selectedFilter = if (selectedFilter == "OTHER") "ALL" else "OTHER" },
                        )
                    }
                }

                if (extractableArchiveCount > 0) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "$extractableArchiveCount archive(s) ready for sandbox extraction",
                            fontSize = 11.sp,
                            color = MochiTokens.SubtleText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        MochiActionPill(
                            label = "Unzip All ($extractableArchiveCount)",
                            icon = Icons.Rounded.FolderZip,
                            onClick = { bridge.extractAllArchivesInPack(state.packId) },
                            isPrimary = true,
                        )
                    }
                }

                if (filteredFiles.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 160.dp, max = 260.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "No matching files in pack",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                            )
                            MochiActionPill(
                                label = "Clear Filter",
                                icon = Icons.Rounded.Close,
                                onClick = {
                                    selectedFilter = "ALL"
                                    fileSearchQuery = ""
                                },
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .heightIn(min = 180.dp, max = 420.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(filteredFiles, key = { it.fileKey }) { file ->
                            val actionState = fileStates[file.fileKey]
                            val previewModel = remember(file, actionState?.cachedLocalPath) {
                                if (file.kind == NetworkFileKind.IMAGE || file.kind == NetworkFileKind.VIDEO) {
                                    bridge.resolvePreviewImageUrl(file)
                                        ?: actionState?.cachedLocalPath
                                            ?.takeIf { File(it).exists() }
                                            ?.let { Uri.fromFile(File(it)).toString() }
                                } else {
                                    null
                                }
                            }
                            TorrentExplorerFileCard(
                                file = file,
                                actionState = actionState,
                                previewModel = previewModel,
                                onStream = {
                                    val resolved = bridge.resolveStreamUri(file)
                                    onPlayStream(resolved)
                                },
                                onViewImage = {
                                    val imagesInView = filteredFiles.filter { it.kind == NetworkFileKind.IMAGE }
                                    val idx = imagesInView.indexOfFirst { it.fileKey == file.fileKey }
                                        .coerceAtLeast(0)
                                    galleryImagesSnapshot = imagesInView.ifEmpty { listOf(file) }
                                    galleryStartIndex = idx
                                },
                                onSaveAppCache = {
                                    bridge.saveFileToAppCache(file)
                                },
                                onDownloadLocal = {
                                    bridge.downloadFileToLocalStorage(file)
                                },
                                onCancelOperation = {
                                    bridge.cancelFileOperation(file)
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    val startIdx = galleryStartIndex
    if (startIdx != null && galleryImagesSnapshot.isNotEmpty()) {
        ZoomableNetworkImageDialog(
            imageFiles = galleryImagesSnapshot,
            startIndex = startIdx,
            fileStates = fileStates,
            resolvePreviewUrl = { targetFile -> bridge.resolvePreviewImageUrl(targetFile) },
            onSaveCache = { targetFile -> bridge.saveFileToAppCache(targetFile) },
            onDownloadLocal = { targetFile -> bridge.downloadFileToLocalStorage(targetFile) },
            onDismiss = {
                galleryStartIndex = null
                galleryImagesSnapshot = emptyList()
            },
        )
    }

    if (showSandboxSheet) {
        SandboxShieldSheet(
            sandboxState = sandboxState,
            onStrictAnonymousChange = { enabled ->
                bridge.setStrictAnonymousMode(enabled)
            },
            onIncludeAdultChange = { enabled ->
                bridge.setIncludeAdultSearch(enabled)
            },
            onClearSandboxCache = {
                bridge.clearSandboxCache()
            },
            onDismiss = { showSandboxSheet = false },
        )
    }
}

@Composable
private fun ExplorerFilterPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = if (selected) Color.White else MochiTokens.CardSurface,
        border = BorderStroke(0.6.dp, if (selected) Color.White else MochiTokens.HairlineBorder),
        modifier = Modifier.bouncyPress(),
    ) {
        Text(
            text = label,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (selected) Color.Black else Color.White.copy(alpha = 0.85f),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun TorrentExplorerFileCard(
    file: NetworkTorrentFileUi,
    actionState: NetworkTorrentFileActionState?,
    previewModel: String?,
    onStream: () -> Unit,
    onViewImage: () -> Unit,
    onSaveAppCache: () -> Unit,
    onDownloadLocal: () -> Unit,
    onCancelOperation: () -> Unit,
) {
    val context = LocalContext.current
    val isCached = actionState?.isCached == true ||
        (!file.localCachePath.isNullOrBlank() && File(file.localCachePath).exists())
    val isWorking = actionState?.isWorking == true
    val exportedPath = actionState?.exportedDisplayPath
    val isZipOrCbz = file.kind == NetworkFileKind.ARCHIVE &&
        (file.fileName.endsWith(".zip", ignoreCase = true) ||
            file.fileName.endsWith(".cbz", ignoreCase = true))

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MochiTokens.CardSurface,
        border = BorderStroke(0.6.dp, MochiTokens.HairlineBorder),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val thumbSize = if (file.kind == NetworkFileKind.IMAGE || file.kind == NetworkFileKind.VIDEO) {
                    46.dp
                } else {
                    38.dp
                }
                val thumbModifier = Modifier
                    .size(thumbSize)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MochiTokens.ElevatedSurface)
                    .border(0.6.dp, MochiTokens.HairlineBorder, RoundedCornerShape(10.dp))
                    .then(
                        if (file.kind == NetworkFileKind.IMAGE) {
                            Modifier.clickable(onClick = onViewImage)
                        } else {
                            Modifier
                        },
                    )

                Box(
                    modifier = thumbModifier,
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = when (file.kind) {
                            NetworkFileKind.VIDEO -> Icons.Rounded.Movie
                            NetworkFileKind.IMAGE -> Icons.Rounded.Image
                            NetworkFileKind.ARCHIVE -> Icons.Rounded.FolderZip
                            NetworkFileKind.SUBTITLE -> Icons.Rounded.Subtitles
                            NetworkFileKind.OTHER -> Icons.Rounded.Description
                        },
                        contentDescription = null,
                        tint = if (file.kind == NetworkFileKind.VIDEO) TORRENT_ACCENT else Color.White.copy(alpha = 0.85f),
                        modifier = Modifier.size(20.dp),
                    )
                    if ((file.kind == NetworkFileKind.IMAGE || file.kind == NetworkFileKind.VIDEO) &&
                        !previewModel.isNullOrBlank()
                    ) {
                        var thumbState by remember(previewModel) {
                            mutableStateOf<AsyncImagePainter.State>(AsyncImagePainter.State.Empty)
                        }
                        AsyncImage(
                            model = ImageRequest.Builder(context)
                                .data(previewModel)
                                .crossfade(true)
                                .build(),
                            contentDescription = file.fileName,
                            contentScale = ContentScale.Crop,
                            onState = { thumbState = it },
                            modifier = Modifier
                                .fillMaxSize()
                                .alpha(if (thumbState is AsyncImagePainter.State.Success) 1f else 0f),
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = file.fileName,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val metaParts = buildList {
                        add(file.formattedSize)
                        val folder = file.relativePath.substringBeforeLast('/', missingDelimiterValue = "")
                        if (folder.isNotBlank() && folder != file.fileName) {
                            add(folder)
                        }
                    }
                    Text(
                        text = metaParts.joinToString(" • "),
                        fontSize = 11.sp,
                        color = MochiTokens.SubtleText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (isCached || exportedPath != null) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = "Saved",
                        tint = SUCCESS_ACCENT,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            if (isWorking) {
                val pct = ((actionState?.progress ?: 0f) * 100).toInt().coerceIn(0, 100)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    LinearProgressIndicator(
                        progress = { (actionState?.progress ?: 0.05f).coerceIn(0.05f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(CircleShape),
                        color = TORRENT_ACCENT,
                        trackColor = Color.White.copy(alpha = 0.12f),
                        strokeCap = StrokeCap.Round,
                    )
                    Text(
                        text = "Transferring $pct%...",
                        fontSize = 10.5.sp,
                        color = MochiTokens.SubtleText,
                    )
                }
            }

            if (exportedPath != null) {
                Text(
                    text = "Saved to device: $exportedPath",
                    fontSize = 11.sp,
                    color = SUCCESS_ACCENT,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            } else if (!actionState?.errorMessage.isNullOrBlank()) {
                Text(
                    text = actionState?.errorMessage ?: "",
                    fontSize = 11.sp,
                    color = MochiTokens.DestructiveAccent,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            } else if (file.kind == NetworkFileKind.OTHER) {
                Text(
                    text = "Sandboxed media viewer allows video, image & subtitle playback",
                    fontSize = 10.5.sp,
                    color = MochiTokens.SubtleText,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                when (file.kind) {
                    NetworkFileKind.VIDEO -> {
                        MochiActionPill(
                            label = if (isCached) "Play" else "Stream",
                            icon = Icons.Rounded.PlayArrow,
                            onClick = onStream,
                            isPrimary = true,
                        )
                    }
                    NetworkFileKind.IMAGE -> {
                        MochiActionPill(
                            label = "View Image",
                            icon = Icons.Rounded.Image,
                            onClick = onViewImage,
                            isPrimary = true,
                        )
                    }
                    NetworkFileKind.ARCHIVE -> {
                        if (isZipOrCbz) {
                            MochiActionPill(
                                label = if (isWorking) "Extracting..." else "Unzip in Sandbox",
                                icon = Icons.Rounded.FolderZip,
                                enabled = !isWorking,
                                onClick = onSaveAppCache,
                                isPrimary = true,
                            )
                        }
                    }
                    NetworkFileKind.SUBTITLE,
                    NetworkFileKind.OTHER -> Unit
                }

                if (!isZipOrCbz) {
                    MochiActionPill(
                        label = if (isCached) "Cached" else "App Cache",
                        icon = Icons.Rounded.SaveAlt,
                        enabled = !isCached && !isWorking,
                        onClick = onSaveAppCache,
                    )
                }

                MochiActionPill(
                    label = if (exportedPath != null) "Saved Local" else "Download",
                    icon = Icons.Rounded.Download,
                    enabled = !isWorking,
                    onClick = onDownloadLocal,
                )

                if (isWorking) {
                    MochiActionPill(
                        label = "Cancel",
                        icon = Icons.Rounded.Close,
                        onClick = onCancelOperation,
                        isDestructive = true,
                    )
                }
            }
        }
    }
}

@Composable
private fun MochiActionPill(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isPrimary: Boolean = false,
    isDestructive: Boolean = false,
    enabled: Boolean = true,
) {
    val bg = when {
        isDestructive -> MochiTokens.DestructiveSurface
        isPrimary && enabled -> Color.White
        else -> MochiTokens.ElevatedSurface
    }
    val fg = when {
        isDestructive -> MochiTokens.DestructiveAccent
        !enabled -> MochiTokens.SubtleText
        isPrimary -> Color.Black
        else -> Color.White
    }
    val borderColor = when {
        isDestructive -> MochiTokens.DestructiveAccent.copy(alpha = 0.35f)
        isPrimary && enabled -> Color.White
        else -> MochiTokens.HairlineBorder
    }
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        color = bg,
        border = BorderStroke(0.6.dp, borderColor),
        modifier = modifier.bouncyPress(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(15.dp),
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = label,
                fontSize = 11.5.sp,
                fontWeight = if (isPrimary) FontWeight.Bold else FontWeight.SemiBold,
                color = fg,
            )
        }
    }
}

@Composable
private fun ZoomableNetworkImageDialog(
    imageFiles: List<NetworkTorrentFileUi>,
    startIndex: Int,
    fileStates: Map<String, NetworkTorrentFileActionState>,
    resolvePreviewUrl: (NetworkTorrentFileUi) -> String?,
    onSaveCache: (NetworkTorrentFileUi) -> Unit,
    onDownloadLocal: (NetworkTorrentFileUi) -> Unit,
    onDismiss: () -> Unit,
) {
    if (imageFiles.isEmpty()) return

    val context = LocalContext.current
    val pagerState = rememberPagerState(
        initialPage = startIndex.coerceIn(0, imageFiles.lastIndex),
        pageCount = { imageFiles.size },
    )
    var currentPageZoomed by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black),
        ) {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize(),
                pageSpacing = 16.dp,
                userScrollEnabled = !currentPageZoomed,
            ) { page ->
                val pageFile = imageFiles[page]
                val pageActionState = fileStates[pageFile.fileKey]

                var scale by remember(pageFile.fileKey) { mutableFloatStateOf(1f) }
                var offset by remember(pageFile.fileKey) { mutableStateOf(Offset.Zero) }
                var containerSize by remember { mutableStateOf(IntSize.Zero) }
                var reloadNonce by remember(pageFile.fileKey) { mutableIntStateOf(0) }

                LaunchedEffect(pagerState.currentPage) {
                    if (pagerState.currentPage != page) {
                        scale = 1f
                        offset = Offset.Zero
                    }
                }

                LaunchedEffect(scale, pagerState.currentPage) {
                    if (pagerState.currentPage == page) {
                        currentPageZoomed = scale > 1.05f
                    }
                }

                val model = remember(pageFile, pageActionState?.cachedLocalPath, reloadNonce) {
                    pageActionState?.cachedLocalPath
                        ?.takeIf { File(it).exists() }
                        ?.let { Uri.fromFile(File(it)).toString() }
                        ?: resolvePreviewUrl(pageFile)
                }

                var imageState by remember(model, reloadNonce) {
                    mutableStateOf<AsyncImagePainter.State>(AsyncImagePainter.State.Empty)
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .onSizeChanged { containerSize = it }
                        .pointerInput(pageFile.fileKey) {
                            detectTapGestures(
                                onDoubleTap = {
                                    if (scale > 1.05f) {
                                        scale = 1f
                                        offset = Offset.Zero
                                    } else {
                                        scale = 2.5f
                                        offset = Offset.Zero
                                    }
                                },
                            )
                        }
                        .pointerInput(pageFile.fileKey, containerSize) {
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false)
                                do {
                                    val event = awaitPointerEvent()
                                    val pressedCount = event.changes.count { it.pressed }
                                    val anyConsumed = event.changes.any { it.isConsumed }
                                    if (!anyConsumed && (pressedCount >= 2 || scale > 1.05f)) {
                                        val zoomChange = event.calculateZoom()
                                        val panChange = event.calculatePan()
                                        if (zoomChange != 1f || (scale > 1.05f && panChange != Offset.Zero)) {
                                            val newScale = (scale * zoomChange).coerceIn(1f, 5f)
                                            if (newScale <= 1.05f) {
                                                scale = 1f
                                                offset = Offset.Zero
                                            } else {
                                                scale = newScale
                                                val maxX = ((newScale - 1f) * containerSize.width / 2f).coerceAtLeast(0f)
                                                val maxY = ((newScale - 1f) * containerSize.height / 2f).coerceAtLeast(0f)
                                                offset = Offset(
                                                    x = (offset.x + panChange.x).coerceIn(-maxX, maxX),
                                                    y = (offset.y + panChange.y).coerceIn(-maxY, maxY),
                                                )
                                            }
                                            event.changes.forEach { change ->
                                                if (change.positionChanged()) {
                                                    change.consume()
                                                }
                                            }
                                        }
                                    }
                                } while (event.changes.any { it.pressed })
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    if (model != null) {
                        key(model, reloadNonce) {
                            AsyncImage(
                                model = ImageRequest.Builder(context)
                                    .data(model)
                                    .crossfade(true)
                                    .build(),
                                contentDescription = pageFile.fileName,
                                contentScale = ContentScale.Fit,
                                onState = { imageState = it },
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        scaleX = scale
                                        scaleY = scale
                                        translationX = offset.x
                                        translationY = offset.y
                                        alpha = if (imageState is AsyncImagePainter.State.Success) 1f else 0f
                                    },
                            )
                        }
                    }

                    val isLoading = (model != null &&
                        (imageState is AsyncImagePainter.State.Empty || imageState is AsyncImagePainter.State.Loading)) ||
                        (model == null && pageActionState?.isWorking == true)
                    val isError = imageState is AsyncImagePainter.State.Error ||
                        (model == null && pageActionState?.isWorking != true)

                    if (isLoading) {
                        CircularProgressIndicator(
                            color = TORRENT_ACCENT,
                            modifier = Modifier.align(Alignment.Center),
                        )
                    } else if (isError) {
                        Column(
                            modifier = Modifier.align(Alignment.Center),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.BrokenImage,
                                contentDescription = "Failed to load image",
                                tint = MochiTokens.SubtleText,
                                modifier = Modifier.size(48.dp),
                            )
                            Text(
                                text = "Preview unavailable",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                color = MochiTokens.SubtleText,
                            )
                            MochiActionPill(
                                label = "Retry",
                                icon = Icons.Rounded.Refresh,
                                onClick = { reloadNonce++ },
                                isPrimary = true,
                            )
                        }
                    }
                }
            }

            val currentFile = imageFiles[pagerState.currentPage]
            val currentAction = fileStates[currentFile.fileKey]
            val isCurrentCached = currentAction?.isCached == true ||
                (!currentFile.localCachePath.isNullOrBlank() && File(currentFile.localCachePath).exists())
            val currentExportedPath = currentAction?.exportedDisplayPath
            val isCurrentWorking = currentAction?.isWorking == true

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .background(Color.Black.copy(alpha = 0.68f))
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = currentFile.fileName,
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Surface(
                    shape = CircleShape,
                    color = MochiTokens.ElevatedSurface,
                    border = BorderStroke(0.6.dp, MochiTokens.HairlineBorder),
                ) {
                    Text(
                        text = "${pagerState.currentPage + 1} / ${imageFiles.size}",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close preview",
                        tint = Color.White,
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .background(Color.Black.copy(alpha = 0.74f))
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                MochiActionPill(
                    label = if (isCurrentCached) "Cached" else "App Cache",
                    icon = Icons.Rounded.SaveAlt,
                    enabled = !isCurrentCached && !isCurrentWorking,
                    onClick = { onSaveCache(currentFile) },
                    modifier = Modifier.weight(1f),
                )
                MochiActionPill(
                    label = if (currentExportedPath != null) "Saved Local" else "Download",
                    icon = Icons.Rounded.Download,
                    enabled = !isCurrentWorking,
                    onClick = { onDownloadLocal(currentFile) },
                    isPrimary = true,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}
