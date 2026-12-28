package dev.roxy.kryptonplayer.core.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import dev.roxy.kryptonplayer.core.data.network.extractor.M3uChannelEntry
import dev.roxy.kryptonplayer.core.data.network.extractor.M3uPlaylist
import dev.roxy.kryptonplayer.core.data.network.extractor.OpenDirectoryEntry
import dev.roxy.kryptonplayer.core.data.network.extractor.OpenDirectoryListing
import dev.roxy.kryptonplayer.core.ui.theme.JioHotstarFontFamily

private val BROWSER_BG = Color(0xFF10120F)
private val BROWSER_CARD = Color(0xFF1B1E19)
private val BROWSER_INPUT = Color(0xFF0B0D0A)
private val BROWSER_ACCENT = Color(0xFFC4D1BC)
private val BROWSER_ACCENT_INK = Color(0xFF111410)
private val BROWSER_MUTED = Color(0xFF989D94)
private val BROWSER_BORDER = Color.White.copy(alpha = 0.11f)

/**
 * M3UAndroid-inspired channel browser for multi-channel `.m3u` / `.m3u8` IPTV playlists.
 */
@Composable
fun M3uPlaylistBrowserDialog(
    playlist: M3uPlaylist,
    onDismiss: () -> Unit,
    onPlayChannel: (M3uChannelEntry) -> Unit,
    onDownloadChannel: (M3uChannelEntry) -> Unit,
) {
    var selectedGroup by remember(playlist.sourceUrl) { mutableStateOf("ALL") }
    var search by remember(playlist.sourceUrl) { mutableStateOf("") }

    val filtered = remember(playlist, selectedGroup, search) {
        val q = search.trim()
        playlist.channels.filter { ch ->
            (selectedGroup == "ALL" || ch.group == selectedGroup) &&
                (q.isEmpty() || ch.name.contains(q, ignoreCase = true) || ch.group.contains(q, ignoreCase = true))
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight()
                .background(BROWSER_BG)
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.LiveTv,
                    contentDescription = null,
                    tint = BROWSER_ACCENT,
                    modifier = Modifier.size(20.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = playlist.title,
                        fontFamily = JioHotstarFontFamily,
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${filtered.size} / ${playlist.channels.size} channels",
                        fontFamily = JioHotstarFontFamily,
                        fontSize = 11.5.sp,
                        color = BROWSER_MUTED,
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close playlist",
                        tint = Color.White,
                    )
                }
            }

            // Search bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(BROWSER_INPUT)
                    .border(0.6.dp, BROWSER_BORDER, RoundedCornerShape(14.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    tint = BROWSER_MUTED,
                    modifier = Modifier.size(16.dp),
                )
                Box(modifier = Modifier.weight(1f)) {
                    if (search.isEmpty()) {
                        Text(
                            text = "Search channels or group…",
                            fontFamily = JioHotstarFontFamily,
                            fontSize = 12.5.sp,
                            color = BROWSER_MUTED,
                        )
                    }
                    BasicTextField(
                        value = search,
                        onValueChange = { search = it },
                        singleLine = true,
                        textStyle = TextStyle(
                            fontFamily = JioHotstarFontFamily,
                            fontSize = 13.sp,
                            color = Color.White,
                        ),
                        cursorBrush = SolidColor(BROWSER_ACCENT),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            // Group chips
            if (playlist.groups.size > 2) {
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(playlist.groups, key = { it }) { group ->
                        val active = group == selectedGroup
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (active) BROWSER_ACCENT else BROWSER_CARD)
                                .border(0.5.dp, if (active) BROWSER_ACCENT else BROWSER_BORDER, CircleShape)
                                .clickable { selectedGroup = group }
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Text(
                                text = group,
                                fontFamily = JioHotstarFontFamily,
                                fontSize = 11.5.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                color = if (active) BROWSER_ACCENT_INK else Color.White,
                            )
                        }
                    }
                }
            }

            HorizontalDivider(thickness = 0.6.dp, color = BROWSER_BORDER)

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(filtered, key = { "${it.name}|${it.url}" }) { ch ->
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = BROWSER_CARD,
                        border = BorderStroke(0.5.dp, BROWSER_BORDER),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onPlayChannel(ch) },
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(0xFF141712)),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (!ch.logoUrl.isNullOrBlank()) {
                                    AsyncImage(
                                        model = ch.logoUrl,
                                        contentDescription = null,
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier.size(34.dp),
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.LiveTv,
                                        contentDescription = null,
                                        tint = BROWSER_ACCENT,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = ch.name,
                                    fontFamily = JioHotstarFontFamily,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = ch.group,
                                    fontFamily = JioHotstarFontFamily,
                                    fontSize = 11.sp,
                                    color = BROWSER_MUTED,
                                    maxLines = 1,
                                )
                            }
                            IconButton(
                                onClick = { onDownloadChannel(ch) },
                                modifier = Modifier.size(34.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Download,
                                    contentDescription = "Download channel",
                                    tint = BROWSER_MUTED,
                                    modifier = Modifier.size(17.dp),
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(BROWSER_ACCENT),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = "Play channel",
                                    tint = BROWSER_ACCENT_INK,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Folder & episode browser for Apache / nginx / Caddy `Index of /...` open directories.
 */
@Composable
fun OpenDirectoryBrowserDialog(
    listing: OpenDirectoryListing,
    canNavigateUp: Boolean,
    isLoading: Boolean,
    onNavigateUp: () -> Unit,
    onOpenFolder: (OpenDirectoryEntry) -> Unit,
    onPlayFile: (OpenDirectoryEntry) -> Unit,
    onDownloadFile: (OpenDirectoryEntry) -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight()
                .background(BROWSER_BG)
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 6.dp, end = 8.dp, top = 10.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (canNavigateUp) {
                    IconButton(onClick = onNavigateUp) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Parent folder",
                            tint = Color.White,
                        )
                    }
                } else {
                    Box(modifier = Modifier.padding(start = 10.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.FolderOpen,
                            contentDescription = null,
                            tint = BROWSER_ACCENT,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f).padding(start = 6.dp)) {
                    Text(
                        text = listing.title,
                        fontFamily = JioHotstarFontFamily,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = if (isLoading) "Loading folder…" else "${listing.folderCount} folders · ${listing.videoCount} videos",
                        fontFamily = JioHotstarFontFamily,
                        fontSize = 11.5.sp,
                        color = BROWSER_MUTED,
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close folder browser",
                        tint = Color.White,
                    )
                }
            }

            HorizontalDivider(thickness = 0.6.dp, color = BROWSER_BORDER)

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(listing.entries, key = { it.url }) { entry ->
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = BROWSER_CARD,
                        border = BorderStroke(0.5.dp, BROWSER_BORDER),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (entry.isFolder) onOpenFolder(entry) else onPlayFile(entry)
                            },
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = if (entry.isFolder) Icons.Rounded.FolderOpen else Icons.Rounded.Movie,
                                contentDescription = null,
                                tint = if (entry.isFolder) BROWSER_ACCENT else Color.White,
                                modifier = Modifier.size(20.dp),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = entry.name,
                                    fontFamily = JioHotstarFontFamily,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                val meta = buildList {
                                    if (entry.sizeHint.isNotBlank()) add(entry.sizeHint)
                                    if (entry.matchingSubtitles.isNotEmpty()) add("${entry.matchingSubtitles.size} sub")
                                }.joinToString(" · ")
                                if (meta.isNotEmpty()) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        if (entry.matchingSubtitles.isNotEmpty()) {
                                            Icon(
                                                imageVector = Icons.Rounded.Subtitles,
                                                contentDescription = null,
                                                tint = BROWSER_ACCENT,
                                                modifier = Modifier.size(12.dp),
                                            )
                                        }
                                        Text(
                                            text = meta,
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 10.5.sp,
                                            color = BROWSER_MUTED,
                                        )
                                    }
                                }
                            }
                            if (!entry.isFolder) {
                                IconButton(
                                    onClick = { onDownloadFile(entry) },
                                    modifier = Modifier.size(34.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Download,
                                        contentDescription = "Download video",
                                        tint = BROWSER_MUTED,
                                        modifier = Modifier.size(17.dp),
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(BROWSER_ACCENT),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.PlayArrow,
                                        contentDescription = "Play video",
                                        tint = BROWSER_ACCENT_INK,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
