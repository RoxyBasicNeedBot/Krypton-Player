package dev.roxy.kryptonplayer.feature.player.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.roxy.kryptonplayer.core.common.Utils
import dev.roxy.kryptonplayer.core.common.playback.PlaybackController
import dev.roxy.kryptonplayer.core.model.BookmarkItem
import dev.roxy.kryptonplayer.core.ui.R
import dev.roxy.kryptonplayer.core.ui.designsystem.NextIcons
import dev.roxy.kryptonplayer.core.ui.theme.JioHotstarFontFamily
import dev.roxy.kryptonplayer.feature.player.PlayerViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookmarkBottomSheet(
    viewModel: PlayerViewModel,
    player: PlaybackController,
    mediaUri: String,
    onSeekTo: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val bookmarks by viewModel.bookmarks.collectAsStateWithLifecycle()
    val playerSnapshot by player.state.collectAsStateWithLifecycle()

    var noteText by remember { mutableStateOf("") }
    val currentPosition = playerSnapshot.currentPositionMs.coerceAtLeast(0L)
    val formattedTime = Utils.formatDurationMillis(currentPosition)
    val canAddBookmark = mediaUri.isNotBlank()

    LaunchedEffect(mediaUri) {
        viewModel.setMediaUriForBookmarks(mediaUri)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = FamPlayerMonochrome.Surface1.copy(alpha = 0.96f),
        scrimColor = Color.Black.copy(alpha = 0.35f),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 10.dp, bottom = 6.dp)
                    .size(width = 38.dp, height = 4.dp)
                    .clip(CircleShape)
                    .background(FamPlayerMonochrome.Handle),
            )
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = FamPlayerMonochrome.Surface2,
                        border = BorderStroke(0.7.dp, FamPlayerMonochrome.BorderSubtle),
                        modifier = Modifier.size(40.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                painter = painterResource(R.drawable.ic_feather_bookmark),
                                contentDescription = null,
                                tint = FamPlayerMonochrome.White,
                                modifier = Modifier.size(19.dp),
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Scene Bookmarks & Notes",
                            fontFamily = JioHotstarFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                            letterSpacing = (-0.3).sp,
                            color = FamPlayerMonochrome.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "${bookmarks.size} saved ${if (bookmarks.size == 1) "moment" else "moments"}",
                            fontFamily = JioHotstarFontFamily,
                            fontSize = 12.sp,
                            color = FamPlayerMonochrome.Muted,
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(34.dp),
                ) {
                    Icon(
                        imageVector = NextIcons.Close,
                        contentDescription = "Close",
                        tint = FamPlayerMonochrome.Silver,
                        modifier = Modifier.size(19.dp),
                    )
                }
            }

            HorizontalDivider(
                thickness = 0.75.dp,
                color = FamPlayerMonochrome.BorderSubtle.copy(alpha = 0.75f),
            )

            // Add Bookmark Card
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = FamPlayerMonochrome.Surface2,
                border = BorderStroke(0.7.dp, FamPlayerMonochrome.BorderSubtle),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = FamPlayerMonochrome.White,
                        ) {
                            Text(
                                text = formattedTime,
                                style = TextStyle(
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    fontFeatureSettings = "tnum",
                                ),
                                color = FamPlayerMonochrome.InkOnWhite,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                            )
                        }
                        Text(
                            text = "Current Timestamp",
                            fontFamily = JioHotstarFontFamily,
                            fontSize = 12.sp,
                            color = FamPlayerMonochrome.Muted,
                        )
                    }

                    OutlinedTextField(
                        value = noteText,
                        onValueChange = { noteText = it },
                        placeholder = {
                            Text(
                                text = "Note or label (e.g. Best scene, dialogue)",
                                fontFamily = JioHotstarFontFamily,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        textStyle = TextStyle(
                            fontFamily = JioHotstarFontFamily,
                            fontSize = 13.5.sp,
                            color = FamPlayerMonochrome.White,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = FamPlayerMonochrome.Surface3,
                            unfocusedContainerColor = FamPlayerMonochrome.Surface3,
                            focusedTextColor = FamPlayerMonochrome.White,
                            unfocusedTextColor = FamPlayerMonochrome.White,
                            cursorColor = FamPlayerMonochrome.White,
                            focusedBorderColor = FamPlayerMonochrome.White,
                            unfocusedBorderColor = FamPlayerMonochrome.BorderSubtle,
                            focusedPlaceholderColor = FamPlayerMonochrome.Muted,
                            unfocusedPlaceholderColor = FamPlayerMonochrome.Muted,
                        ),
                    )

                    Button(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp),
                        enabled = canAddBookmark,
                        onClick = {
                            viewModel.addBookmark(
                                mediaUri = mediaUri,
                                title = noteText.trim().ifEmpty { "Scene at $formattedTime" },
                                positionMs = currentPosition,
                                formattedTime = formattedTime,
                            )
                            noteText = ""
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = FamPlayerMonochrome.White,
                            contentColor = FamPlayerMonochrome.InkOnWhite,
                            disabledContainerColor = FamPlayerMonochrome.Surface3,
                            disabledContentColor = FamPlayerMonochrome.Disabled,
                        ),
                    ) {
                        Icon(
                            imageVector = NextIcons.BookmarkAdd,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (canAddBookmark) "Bookmark This Scene" else "No Active Video Loaded",
                            fontFamily = JioHotstarFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.5.sp,
                        )
                    }
                }
            }

            // Bookmarks List
            if (bookmarks.isEmpty()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = FamPlayerMonochrome.Surface2,
                    border = BorderStroke(0.7.dp, FamPlayerMonochrome.BorderSubtle),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_feather_bookmark),
                            contentDescription = null,
                            tint = FamPlayerMonochrome.Muted,
                            modifier = Modifier.size(22.dp),
                        )
                        Text(
                            text = "No bookmarks yet",
                            fontFamily = JioHotstarFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            color = FamPlayerMonochrome.White,
                        )
                        Text(
                            text = "Tap 'Bookmark This Scene' to save moments.",
                            fontFamily = JioHotstarFontFamily,
                            fontSize = 12.sp,
                            color = FamPlayerMonochrome.Muted,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            } else {
                val distinctBookmarks = remember(bookmarks) { bookmarks.distinctBy { it.id } }
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false),
                ) {
                    itemsIndexed(
                        items = distinctBookmarks,
                        key = { index, bookmark -> "${bookmark.id}_$index" },
                    ) { _, bookmark ->
                        BookmarkCard(
                            bookmark = bookmark,
                            onClick = {
                                onSeekTo(bookmark.positionMs.coerceAtLeast(0L))
                                onDismiss()
                            },
                            onDelete = { viewModel.deleteBookmark(bookmark.id) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BookmarkCard(
    bookmark: BookmarkItem,
    onClick: () -> Unit,
    onDelete: () -> Unit,
) {
    val displayTime = bookmark.formattedTime.ifBlank {
        Utils.formatDurationMillis(bookmark.positionMs.coerceAtLeast(0L))
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = FamPlayerMonochrome.Surface2,
        border = BorderStroke(0.7.dp, FamPlayerMonochrome.BorderSubtle),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Time Badge
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = FamPlayerMonochrome.Surface3,
                border = BorderStroke(0.7.dp, FamPlayerMonochrome.White.copy(alpha = 0.20f)),
            ) {
                Text(
                    text = displayTime,
                    style = TextStyle(
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        fontFeatureSettings = "tnum",
                    ),
                    color = FamPlayerMonochrome.White,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            // Note Text
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = bookmark.title.ifBlank { "Scene Bookmark" },
                    fontFamily = JioHotstarFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.5.sp,
                    color = FamPlayerMonochrome.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "Jump to $displayTime",
                    fontFamily = JioHotstarFontFamily,
                    fontSize = 11.5.sp,
                    color = FamPlayerMonochrome.Muted,
                    maxLines = 1,
                )
            }

            Spacer(modifier = Modifier.width(4.dp))

            // Jump Button
            IconButton(
                onClick = onClick,
                modifier = Modifier.size(34.dp),
            ) {
                Icon(
                    imageVector = NextIcons.Play,
                    contentDescription = "Jump to Bookmark",
                    tint = FamPlayerMonochrome.White,
                    modifier = Modifier.size(19.dp),
                )
            }

            // Delete Button
            IconButton(
                onClick = onDelete,
                modifier = Modifier.size(34.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "Delete Bookmark",
                    tint = FamPlayerMonochrome.Muted,
                    modifier = Modifier.size(19.dp),
                )
            }
        }
    }
}
