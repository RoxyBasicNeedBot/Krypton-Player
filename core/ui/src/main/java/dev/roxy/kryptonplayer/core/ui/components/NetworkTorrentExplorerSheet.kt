@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package dev.roxy.kryptonplayer.core.ui.components

import android.Manifest
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import dev.roxy.kryptonplayer.core.data.torrent.NetworkFileKind
import dev.roxy.kryptonplayer.core.data.torrent.NetworkTorrentBridge
import dev.roxy.kryptonplayer.core.data.torrent.NetworkTorrentFileActionState
import dev.roxy.kryptonplayer.core.data.torrent.NetworkTorrentFileUi
import dev.roxy.kryptonplayer.core.data.torrent.NetworkTorrentUiState
import java.io.File

private val TORRENT_ACCENT = Color(0xFF38BDF8)
private val SUCCESS_ACCENT = Color(0xFF4ADE80)

@Composable
fun NetworkTorrentExplorerSheet(
    bridge: NetworkTorrentBridge,
    onBackToUrlInput: () -> Unit,
    onClose: () -> Unit,
    onPlayStream: (String) -> Unit,
) {
    val context = LocalContext.current
    androidx.compose.runtime.DisposableEffect(Unit) {
        dev.roxy.kryptonplayer.core.common.AppDiagnosticsHub.recordOverlay("NetworkTorrentExplorerSheet", true, "NetworkStream")
        onDispose {
            dev.roxy.kryptonplayer.core.common.AppDiagnosticsHub.recordOverlay("NetworkTorrentExplorerSheet", false, "NetworkStream")
        }
    }
    val uiState by bridge.uiState.collectAsStateWithLifecycle()
    val fileStates by bridge.fileStates.collectAsStateWithLifecycle()

    var selectedFilter by rememberSaveable { mutableStateOf("ALL") }
    var previewImageFile by remember { mutableStateOf<NetworkTorrentFileUi?>(null) }
    var pendingPermissionFile by remember { mutableStateOf<NetworkTorrentFileUi?>(null) }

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

    MochiActionBottomSheet(onDismissRequest = onClose) {
        when (val state = uiState) {
            NetworkTorrentUiState.Idle,
            is NetworkTorrentUiState.Resolving -> {
                val resolving = state as? NetworkTorrentUiState.Resolving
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
                    icon = Icons.Rounded.ArrowBack,
                    onClick = onBackToUrlInput,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            is NetworkTorrentUiState.Error -> {
                MochiActionSheetHeader(
                    title = "Could Not Resolve Pack",
                    subtitle = state.message,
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
                    icon = Icons.Rounded.ArrowBack,
                    onClick = onBackToUrlInput,
                    isPrimary = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            is NetworkTorrentUiState.Ready -> {
                val videoCount = remember(state.files) { state.files.count { it.kind == NetworkFileKind.VIDEO } }
                val imageCount = remember(state.files) { state.files.count { it.kind == NetworkFileKind.IMAGE } }
                val otherCount = remember(state.files) {
                    state.files.count { it.kind != NetworkFileKind.VIDEO && it.kind != NetworkFileKind.IMAGE }
                }
                val filteredFiles = remember(state.files, selectedFilter) {
                    when (selectedFilter) {
                        "VIDEOS" -> state.files.filter { it.kind == NetworkFileKind.VIDEO }
                        "IMAGES" -> state.files.filter { it.kind == NetworkFileKind.IMAGE }
                        "OTHER" -> state.files.filter { it.kind != NetworkFileKind.VIDEO && it.kind != NetworkFileKind.IMAGE }
                        else -> state.files
                    }
                }

                MochiActionSheetHeader(
                    title = state.title,
                    subtitle = "${state.formattedTotalSize} • ${state.files.size} files",
                    leading = {
                        Icon(
                            imageVector = when (state.sourceType.uppercase()) {
                                "ZIP" -> Icons.Rounded.FolderZip
                                else -> Icons.Rounded.Movie
                            },
                            contentDescription = null,
                            tint = TORRENT_ACCENT,
                            modifier = Modifier.size(22.dp),
                        )
                    },
                    titleBadge = {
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
                    },
                    trailing = {
                        IconButton(onClick = onBackToUrlInput) {
                            Icon(
                                imageVector = Icons.Rounded.ArrowBack,
                                contentDescription = "Back",
                                tint = MochiTokens.SubtleText,
                            )
                        }
                    },
                )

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
                    if (otherCount > 0) {
                        ExplorerFilterPill(
                            label = "Files ($otherCount)",
                            selected = selectedFilter == "OTHER",
                            onClick = { selectedFilter = if (selectedFilter == "OTHER") "ALL" else "OTHER" },
                        )
                    }
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(filteredFiles, key = { it.fileKey }) { file ->
                        val actionState = fileStates[file.fileKey]
                        TorrentExplorerFileCard(
                            file = file,
                            actionState = actionState,
                            onStream = {
                                val resolved = bridge.resolveStreamUri(file)
                                onPlayStream(resolved)
                            },
                            onViewImage = {
                                previewImageFile = file
                            },
                            onSaveAppCache = {
                                bridge.saveFileToAppCache(file)
                            },
                            onDownloadLocal = {
                                bridge.downloadFileToLocalStorage(file)
                            },
                            onOpenDocument = { localPath ->
                                openLocalFileWithChooser(context, File(localPath), file.mimeType)
                            },
                        )
                    }
                }
            }
        }
    }

    previewImageFile?.let { file ->
        val actionState = fileStates[file.fileKey]
        val previewModel = remember(file, actionState?.cachedLocalPath) {
            actionState?.cachedLocalPath?.takeIf { File(it).exists() }?.let { android.net.Uri.fromFile(File(it)).toString() }
                ?: bridge.resolvePreviewImageUrl(file)
        }
        ZoomableNetworkImageDialog(
            title = file.fileName,
            model = previewModel,
            isCached = actionState?.isCached == true || file.localCachePath != null,
            exportedPath = actionState?.exportedDisplayPath,
            isWorking = actionState?.isWorking == true,
            onSaveCache = { bridge.saveFileToAppCache(file) },
            onDownloadLocal = { bridge.downloadFileToLocalStorage(file) },
            onDismiss = { previewImageFile = null },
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
    onStream: () -> Unit,
    onViewImage: () -> Unit,
    onSaveAppCache: () -> Unit,
    onDownloadLocal: () -> Unit,
    onOpenDocument: (String) -> Unit,
) {
    val isCached = actionState?.isCached == true ||
        (!file.localCachePath.isNullOrBlank() && File(file.localCachePath).exists())
    val cachedPath = actionState?.cachedLocalPath ?: file.localCachePath
    val isWorking = actionState?.isWorking == true
    val exportedPath = actionState?.exportedDisplayPath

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
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MochiTokens.ElevatedSurface),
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
                        modifier = Modifier.size(19.dp),
                    )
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
                        if (file.fileName.endsWith(".zip", ignoreCase = true)) {
                            MochiActionPill(
                                label = if (isWorking) "Extracting..." else "Unzip to Cache",
                                icon = Icons.Rounded.FolderZip,
                                enabled = !isWorking,
                                onClick = onSaveAppCache,
                                isPrimary = true,
                            )
                        }
                    }
                    NetworkFileKind.SUBTITLE,
                    NetworkFileKind.OTHER -> {
                        if (cachedPath != null && File(cachedPath).exists()) {
                            MochiActionPill(
                                label = "Open",
                                icon = Icons.Rounded.OpenInNew,
                                onClick = { onOpenDocument(cachedPath) },
                                isPrimary = true,
                            )
                        }
                    }
                }

                if (!(file.kind == NetworkFileKind.ARCHIVE && file.fileName.endsWith(".zip", ignoreCase = true))) {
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
            }
        }
    }
}

@Composable
private fun MochiActionPill(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isPrimary: Boolean = false,
    enabled: Boolean = true,
) {
    val bg = when {
        isPrimary && enabled -> Color.White
        isPrimary -> MochiTokens.ElevatedSurface
        else -> MochiTokens.ElevatedSurface
    }
    val fg = when {
        !enabled -> MochiTokens.SubtleText
        isPrimary -> Color.Black
        else -> Color.White
    }
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        color = bg,
        border = BorderStroke(0.6.dp, if (isPrimary && enabled) Color.White else MochiTokens.HairlineBorder),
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
    title: String,
    model: String?,
    isCached: Boolean,
    exportedPath: String?,
    isWorking: Boolean,
    onSaveCache: () -> Unit,
    onDownloadLocal: () -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        var scale by remember { mutableFloatStateOf(1f) }
        var offset by remember { mutableStateOf(Offset.Zero) }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black),
        ) {
            if (model != null) {
                AsyncImage(
                    model = model,
                    contentDescription = title,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                scale = (scale * zoom).coerceIn(1f, 5f)
                                offset = if (scale > 1f) offset + pan else Offset.Zero
                            }
                        }
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onDoubleTap = {
                                    if (scale > 1f) {
                                        scale = 1f
                                        offset = Offset.Zero
                                    } else {
                                        scale = 2.5f
                                    }
                                },
                            )
                        }
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationX = offset.x
                            translationY = offset.y
                        },
                )
            } else {
                CircularProgressIndicator(
                    color = TORRENT_ACCENT,
                    modifier = Modifier.align(Alignment.Center),
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .background(Color.Black.copy(alpha = 0.65f))
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = title,
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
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
                    .background(Color.Black.copy(alpha = 0.72f))
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                MochiActionPill(
                    label = if (isCached) "Cached" else "App Cache",
                    icon = Icons.Rounded.SaveAlt,
                    enabled = !isCached && !isWorking,
                    onClick = onSaveCache,
                    modifier = Modifier.weight(1f),
                )
                MochiActionPill(
                    label = if (exportedPath != null) "Saved Local" else "Download",
                    icon = Icons.Rounded.Download,
                    enabled = !isWorking,
                    onClick = onDownloadLocal,
                    isPrimary = true,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

private fun openLocalFileWithChooser(
    context: android.content.Context,
    file: File,
    mimeType: String,
) {
    runCatching {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType.ifBlank { "*/*" })
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Open ${file.name}"))
    }.onFailure {
        Toast.makeText(context, "No app installed to open ${file.name}", Toast.LENGTH_SHORT).show()
    }
}
