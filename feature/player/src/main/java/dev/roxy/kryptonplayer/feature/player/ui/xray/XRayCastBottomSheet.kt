package dev.roxy.kryptonplayer.feature.player.ui.xray

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.Title
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import dev.roxy.kryptonplayer.core.common.playback.PlaybackController
import dev.roxy.kryptonplayer.core.data.network.models.TmdbCastMember
import dev.roxy.kryptonplayer.core.ui.R
import dev.roxy.kryptonplayer.core.ui.designsystem.NextIcons
import dev.roxy.kryptonplayer.core.ui.theme.JioHotstarFontFamily
import dev.roxy.kryptonplayer.feature.player.PlayerViewModel
import dev.roxy.kryptonplayer.feature.player.XRayUiState
import dev.roxy.kryptonplayer.feature.player.extensions.displayName
import dev.roxy.kryptonplayer.feature.player.extensions.formatted
import dev.roxy.kryptonplayer.feature.player.ui.FamPlayerMonochrome
import java.io.File
import java.util.Locale
import kotlin.time.Duration.Companion.milliseconds

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun XRayCastBottomSheet(
    player: PlaybackController? = null,
    viewModel: PlayerViewModel,
    videoTitle: String,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val state by viewModel.xRayState.collectAsStateWithLifecycle()
    val initialCleanTitle = remember(videoTitle) {
        dev.roxy.kryptonplayer.core.common.Utils.cleanMediaTitle(videoTitle).first
    }
    var searchQuery by remember(videoTitle) { mutableStateOf(initialCleanTitle) }
    var selectedTab by remember { mutableIntStateOf(0) }
    val tabs = remember { listOf("Cast & Characters", "Media Information") }

    val context = LocalContext.current
    val keyboardController = LocalSoftwareKeyboardController.current

    fun performSearch() {
        val trimmed = searchQuery.trim()
        if (trimmed.isNotEmpty()) {
            keyboardController?.hide()
            viewModel.loadXRayData(trimmed)
        }
    }

    LaunchedEffect(videoTitle) {
        viewModel.loadXRayData(videoTitle)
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
                .padding(top = 6.dp, bottom = 26.dp),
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
                        modifier = Modifier.size(40.dp),
                        shape = RoundedCornerShape(12.dp),
                        color = FamPlayerMonochrome.Surface2,
                        border = BorderStroke(0.7.dp, FamPlayerMonochrome.BorderSubtle),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                painter = painterResource(R.drawable.ic_xray_custom),
                                contentDescription = null,
                                tint = FamPlayerMonochrome.White,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Amazon X-Ray Cinema",
                            fontFamily = JioHotstarFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                            letterSpacing = (-0.3).sp,
                            color = FamPlayerMonochrome.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "Live Cast Guide & Media Specifications",
                            fontFamily = JioHotstarFontFamily,
                            fontSize = 12.sp,
                            color = FamPlayerMonochrome.Muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                Surface(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onDismiss),
                    shape = CircleShape,
                    color = FamPlayerMonochrome.Surface2,
                    border = BorderStroke(0.7.dp, FamPlayerMonochrome.BorderSubtle),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = NextIcons.Close,
                            contentDescription = "Close",
                            tint = FamPlayerMonochrome.Silver,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Monochrome Pill Tab Bar
            MonochromePillTabBar(
                tabs = tabs,
                selectedTab = selectedTab,
                onTabSelected = { selectedTab = it },
            )

            Spacer(modifier = Modifier.height(14.dp))

            if (selectedTab == 0) {
                // TAB 0: Amazon X-Ray Cast & Character Guide
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = {
                        Text(
                            text = "Search movie or show for X-Ray cast...",
                            fontFamily = JioHotstarFontFamily,
                            fontSize = 13.sp,
                            color = FamPlayerMonochrome.Muted,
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
                    leadingIcon = {
                        Icon(
                            imageVector = NextIcons.Search,
                            contentDescription = "Search",
                            modifier = Modifier.size(18.dp),
                        )
                    },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            Row(
                                modifier = Modifier.padding(end = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(CircleShape)
                                        .clickable { searchQuery = "" },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = NextIcons.Close,
                                        contentDescription = "Clear search",
                                        tint = FamPlayerMonochrome.Muted,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                                if (searchQuery.isNotBlank()) {
                                    Surface(
                                        shape = CircleShape,
                                        color = FamPlayerMonochrome.Surface3,
                                        border = BorderStroke(0.7.dp, FamPlayerMonochrome.BorderSubtle),
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clip(CircleShape)
                                            .clickable { performSearch() },
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = NextIcons.Search,
                                                contentDescription = "Perform Search",
                                                tint = FamPlayerMonochrome.White,
                                                modifier = Modifier.size(15.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { performSearch() }),
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = FamPlayerMonochrome.Surface2,
                        unfocusedContainerColor = FamPlayerMonochrome.Surface2,
                        disabledContainerColor = FamPlayerMonochrome.Surface2,
                        focusedBorderColor = FamPlayerMonochrome.White,
                        unfocusedBorderColor = FamPlayerMonochrome.BorderSubtle,
                        focusedTextColor = FamPlayerMonochrome.White,
                        unfocusedTextColor = FamPlayerMonochrome.White,
                        cursorColor = FamPlayerMonochrome.White,
                        focusedLeadingIconColor = FamPlayerMonochrome.White,
                        unfocusedLeadingIconColor = FamPlayerMonochrome.Muted,
                        focusedTrailingIconColor = FamPlayerMonochrome.Silver,
                        unfocusedTrailingIconColor = FamPlayerMonochrome.Muted,
                        focusedPlaceholderColor = FamPlayerMonochrome.Muted,
                        unfocusedPlaceholderColor = FamPlayerMonochrome.Muted,
                    ),
                )

                Spacer(modifier = Modifier.height(14.dp))

                when (val s = state) {
                    is XRayUiState.Loading -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(260.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                CircularProgressIndicator(
                                    color = FamPlayerMonochrome.White,
                                    trackColor = FamPlayerMonochrome.Surface3,
                                    strokeWidth = 2.5.dp,
                                    modifier = Modifier.size(32.dp),
                                )
                                Text(
                                    text = "Fetching cast & credits...",
                                    fontFamily = JioHotstarFontFamily,
                                    fontSize = 12.sp,
                                    color = FamPlayerMonochrome.Muted,
                                )
                            }
                        }
                    }

                    is XRayUiState.Error -> {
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
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    text = s.message,
                                    fontFamily = JioHotstarFontFamily,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 13.sp,
                                    lineHeight = 18.sp,
                                    color = FamPlayerMonochrome.Silver,
                                    textAlign = TextAlign.Center,
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Lightbulb,
                                        contentDescription = null,
                                        tint = FamPlayerMonochrome.Muted,
                                        modifier = Modifier.size(15.dp),
                                    )
                                    Text(
                                        text = "Tip: Use the search bar above to look up by movie title.",
                                        fontFamily = JioHotstarFontFamily,
                                        fontSize = 11.5.sp,
                                        color = FamPlayerMonochrome.Muted,
                                        textAlign = TextAlign.Center,
                                    )
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Surface(
                                    shape = CircleShape,
                                    color = FamPlayerMonochrome.White,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .clickable {
                                            keyboardController?.hide()
                                            viewModel.loadXRayData(searchQuery.trim().ifBlank { videoTitle })
                                        },
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Refresh,
                                            contentDescription = null,
                                            tint = FamPlayerMonochrome.InkOnWhite,
                                            modifier = Modifier.size(15.dp),
                                        )
                                        Text(
                                            text = "Retry",
                                            fontFamily = JioHotstarFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.5.sp,
                                            color = FamPlayerMonochrome.InkOnWhite,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    is XRayUiState.Success -> {
                        // Movie / Show Spotlight Card
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            color = FamPlayerMonochrome.Surface2,
                            border = BorderStroke(0.7.dp, FamPlayerMonochrome.BorderSubtle),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                val posterPath = s.posterPath
                                val posterUrl = when {
                                    posterPath.isNullOrBlank() -> null
                                    posterPath.startsWith("http://") || posterPath.startsWith("https://") -> posterPath
                                    else -> "https://image.tmdb.org/t/p/w185$posterPath"
                                }

                                if (posterUrl != null) {
                                    AsyncImage(
                                        model = posterUrl,
                                        contentDescription = s.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .width(64.dp)
                                            .height(96.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(FamPlayerMonochrome.Surface3)
                                            .border(
                                                0.7.dp,
                                                FamPlayerMonochrome.BorderSubtle,
                                                RoundedCornerShape(10.dp),
                                            ),
                                    )
                                }

                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = s.title,
                                            fontFamily = JioHotstarFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 15.5.sp,
                                            color = FamPlayerMonochrome.White,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                        if (s.rating > 0.0) {
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Surface(
                                                shape = CircleShape,
                                                color = FamPlayerMonochrome.Surface3,
                                                border = BorderStroke(0.7.dp, FamPlayerMonochrome.BorderSubtle),
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                                                ) {
                                                    Icon(
                                                        imageVector = NextIcons.Star,
                                                        contentDescription = null,
                                                        tint = FamPlayerMonochrome.White,
                                                        modifier = Modifier.size(12.dp),
                                                    )
                                                    Text(
                                                        text = String.format(Locale.US, "%.1f", s.rating),
                                                        style = TextStyle(
                                                            fontFamily = JioHotstarFontFamily,
                                                            fontWeight = FontWeight.Bold,
                                                            fontSize = 11.5.sp,
                                                            fontFeatureSettings = "tnum",
                                                        ),
                                                        color = FamPlayerMonochrome.Silver,
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    val metaText = buildList {
                                        s.releaseYear?.takeIf { it.isNotBlank() }?.let(::add)
                                        if (s.genres.isNotEmpty()) {
                                            add(s.genres.take(2).joinToString(", "))
                                        }
                                    }.joinToString("  •  ")

                                    if (metaText.isNotEmpty()) {
                                        Text(
                                            text = metaText,
                                            fontFamily = JioHotstarFontFamily,
                                            fontSize = 11.5.sp,
                                            color = FamPlayerMonochrome.Muted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.padding(top = 2.dp),
                                        )
                                    }

                                    if (!s.director.isNullOrBlank()) {
                                        Spacer(modifier = Modifier.height(3.dp))
                                        Text(
                                            text = "Directed by ${s.director}",
                                            fontFamily = JioHotstarFontFamily,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 11.5.sp,
                                            color = FamPlayerMonochrome.Silver,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }

                                    if (!s.overview.isNullOrBlank()) {
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = s.overview,
                                            fontFamily = JioHotstarFontFamily,
                                            fontSize = 11.5.sp,
                                            lineHeight = 15.5.sp,
                                            color = FamPlayerMonochrome.Muted,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        Text(
                            text = if (s.genres.contains("Music Video") || s.genres.contains("Song")) {
                                "FEATURED ARTISTS & SINGERS (${s.cast.size})"
                            } else {
                                "CAST & CHARACTERS (${s.cast.size})"
                            },
                            fontFamily = JioHotstarFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            letterSpacing = 0.9.sp,
                            color = FamPlayerMonochrome.Muted,
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        if (s.cast.isEmpty()) {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp),
                                color = FamPlayerMonochrome.Surface2,
                                border = BorderStroke(0.7.dp, FamPlayerMonochrome.BorderSubtle),
                            ) {
                                Text(
                                    text = "No cast details found for this title.",
                                    fontFamily = JioHotstarFontFamily,
                                    fontSize = 12.5.sp,
                                    color = FamPlayerMonochrome.Muted,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 24.dp, horizontal = 16.dp),
                                )
                            }
                        } else {
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(2),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 310.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                items(s.cast) { member ->
                                    XRayCastCard(member)
                                }
                            }
                        }
                    }

                    is XRayUiState.Idle -> Unit
                }
            } else {
                // TAB 1: Technical Media Specifications
                MediaSpecificationsContent(
                    player = player,
                    videoTitle = videoTitle,
                    context = context,
                )
            }
        }
    }
}

@Composable
private fun MonochromePillTabBar(
    tabs: List<String>,
    selectedTab: Int,
    onTabSelected: (Int) -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = CircleShape,
        color = FamPlayerMonochrome.Surface2,
        border = BorderStroke(0.7.dp, FamPlayerMonochrome.BorderSubtle),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            tabs.forEachIndexed { index, title ->
                val isSelected = selectedTab == index
                val bgColor by animateColorAsState(
                    targetValue = if (isSelected) FamPlayerMonochrome.White else Color.Transparent,
                    animationSpec = spring(stiffness = 500f),
                    label = "xrayTabBg",
                )
                val labelColor by animateColorAsState(
                    targetValue = if (isSelected) FamPlayerMonochrome.InkOnWhite else FamPlayerMonochrome.Silver,
                    animationSpec = spring(stiffness = 500f),
                    label = "xrayTabLabel",
                )
                val iconColor by animateColorAsState(
                    targetValue = if (isSelected) FamPlayerMonochrome.InkOnWhite else FamPlayerMonochrome.Muted,
                    animationSpec = spring(stiffness = 500f),
                    label = "xrayTabIcon",
                )

                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .clip(CircleShape)
                        .clickable { onTabSelected(index) },
                    shape = CircleShape,
                    color = bgColor,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = if (index == 0) Icons.Rounded.Movie else Icons.Rounded.Info,
                            contentDescription = null,
                            tint = iconColor,
                            modifier = Modifier.size(15.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = title,
                            fontFamily = JioHotstarFontFamily,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            fontSize = 12.sp,
                            color = labelColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MonochromeSpecChip(
    text: String,
    emphasized: Boolean = false,
) {
    Surface(
        shape = CircleShape,
        color = if (emphasized) FamPlayerMonochrome.White else FamPlayerMonochrome.Surface3,
        border = if (emphasized) {
            null
        } else {
            BorderStroke(0.7.dp, FamPlayerMonochrome.BorderSubtle)
        },
    ) {
        Text(
            text = text,
            style = TextStyle(
                fontFamily = JioHotstarFontFamily,
                fontWeight = if (emphasized) FontWeight.Bold else FontWeight.Medium,
                fontSize = 11.sp,
                fontFeatureSettings = "tnum",
            ),
            color = if (emphasized) FamPlayerMonochrome.InkOnWhite else FamPlayerMonochrome.Silver,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MediaSpecificationsContent(
    player: PlaybackController?,
    videoTitle: String,
    context: Context,
) {
    val snapshot = player?.state?.collectAsStateWithLifecycle()?.value
    val videoTrack = snapshot?.videoTracks?.firstOrNull { it.isSelected } ?: snapshot?.videoTracks?.firstOrNull()
    val audioTrack = snapshot?.audioTracks?.firstOrNull { it.isSelected } ?: snapshot?.audioTracks?.firstOrNull()

    val durationMs = snapshot?.durationMs?.takeIf { it > 0L }
    val durationStr = durationMs?.milliseconds?.formatted() ?: "Live / Unknown"

    val frameW = snapshot?.videoWidth?.takeIf { it > 0 } ?: videoTrack?.width?.takeIf { it > 0 }
    val frameH = snapshot?.videoHeight?.takeIf { it > 0 } ?: videoTrack?.height?.takeIf { it > 0 }

    val resolutionStr = if (frameW != null && frameH != null && frameW > 0 && frameH > 0) {
        "$frameW x $frameH"
    } else {
        "Unknown"
    }

    val resolutionBadge = if (frameH != null && frameH > 0) {
        when {
            frameH >= 2160 -> "4K UHD"
            frameH >= 1440 -> "2K QHD"
            frameH >= 1080 -> "1080p FHD"
            frameH >= 720 -> "720p HD"
            else -> "${frameH}p"
        }
    } else {
        "HD"
    }

    val fpsVal = snapshot?.containerFps?.takeIf { it > 0f } ?: videoTrack?.fps ?: 0f
    val fpsStr = if (fpsVal > 0f) {
        if (fpsVal % 1f == 0f) {
            "${fpsVal.toInt()} fps"
        } else {
            String.format(Locale.US, "%.2f fps", fpsVal)
        }
    } else {
        "Unknown"
    }

    val videoMimeStr = snapshot?.videoCodec ?: videoTrack?.codec ?: "Unknown"
    val videoCodecStr = videoMimeStr.uppercase()

    val videoBitrate = snapshot?.videoBitrate?.takeIf { it > 0 } ?: videoTrack?.bitrate ?: 0
    val videoBitrateStr = if (videoBitrate > 0) {
        if (videoBitrate >= 1_000_000) {
            String.format(Locale.US, "%.2f Mbps", videoBitrate / 1_000_000f)
        } else {
            "${videoBitrate / 1000} kbps"
        }
    } else {
        "Unknown"
    }

    val audioMimeStr = snapshot?.audioCodec ?: audioTrack?.codec ?: "Unknown"
    val audioCodecStr = audioMimeStr.uppercase()

    val channelCount = snapshot?.audioChannels?.takeIf { it > 0 } ?: audioTrack?.channels ?: 0
    val audioChannelsStr = when (channelCount) {
        1 -> "Mono (1.0)"
        2 -> "Stereo (2.0)"
        6 -> "Surround (5.1)"
        8 -> "Surround (7.1)"
        0 -> "Unknown"
        else -> "$channelCount Channels"
    }

    val sampleRate = snapshot?.audioSampleRate?.takeIf { it > 0 } ?: audioTrack?.sampleRate ?: 0
    val sampleRateStr = if (sampleRate > 0) "$sampleRate Hz" else "Unknown"
    val audioLanguageStr = audioTrack?.language?.ifBlank { "Default" } ?: "Default"

    val uri = snapshot?.currentItem?.uri
    val uriStr = uri?.toString() ?: ""
    val fileSizeStr = remember(uri) {
        if (uri == null) return@remember "Unknown"
        try {
            if (uri.scheme == "file") {
                uri.path?.let { File(it).takeIf { f -> f.exists() }?.length() }?.let { formatFileSize(it) } ?: "Unknown"
            } else if (uri.scheme == "content") {
                context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                    formatFileSize(pfd.statSize)
                } ?: "Unknown"
            } else if (uri.scheme?.startsWith("http") == true) {
                "Network Stream"
            } else {
                "Unknown"
            }
        } catch (_: Exception) {
            "Unknown"
        }
    }

    fun copyToClipboard(label: String, text: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText(label, text))
        Toast.makeText(context, "Copied $label to clipboard", Toast.LENGTH_SHORT).show()
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 420.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Hero Card with Monochrome Spec Badges
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = FamPlayerMonochrome.Surface2,
            border = BorderStroke(0.7.dp, FamPlayerMonochrome.BorderSubtle),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        modifier = Modifier.size(36.dp),
                        shape = RoundedCornerShape(10.dp),
                        color = FamPlayerMonochrome.Surface3,
                        border = BorderStroke(0.7.dp, FamPlayerMonochrome.BorderSubtle),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.VideoLibrary,
                                contentDescription = null,
                                tint = FamPlayerMonochrome.White,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = videoTitle.substringBeforeLast(".").ifBlank { videoTitle },
                        fontFamily = JioHotstarFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        color = FamPlayerMonochrome.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    MonochromeSpecChip(text = resolutionBadge, emphasized = true)
                    MonochromeSpecChip(text = videoCodecStr)
                    MonochromeSpecChip(text = audioCodecStr)
                    MonochromeSpecChip(text = durationStr)
                }
            }
        }

        // General Information Card
        SpecSectionCard(title = "GENERAL") {
            InfoPropertyRow(
                icon = Icons.Rounded.Title,
                label = "Filename",
                value = videoTitle,
                onClick = { copyToClipboard("Filename", videoTitle) },
            )
            InfoPropertyRow(
                icon = Icons.Rounded.Schedule,
                label = "Duration",
                value = durationStr,
                onClick = { copyToClipboard("Duration", durationStr) },
            )
            InfoPropertyRow(
                icon = Icons.Rounded.Storage,
                label = "File Size",
                value = fileSizeStr,
                onClick = { copyToClipboard("File Size", fileSizeStr) },
            )
            if (uriStr.isNotBlank()) {
                InfoPropertyRow(
                    icon = Icons.Rounded.Folder,
                    label = "URI / Location",
                    value = uriStr,
                    onClick = { copyToClipboard("Location", uriStr) },
                )
            }
        }

        // Video Specifications Card
        SpecSectionCard(title = "VIDEO TRACK") {
            InfoPropertyRow(
                icon = Icons.Rounded.AspectRatio,
                label = "Resolution",
                value = resolutionStr,
                onClick = { copyToClipboard("Resolution", resolutionStr) },
            )
            InfoPropertyRow(
                icon = Icons.Rounded.Speed,
                label = "Frame Rate",
                value = fpsStr,
                onClick = { copyToClipboard("Frame Rate", fpsStr) },
            )
            InfoPropertyRow(
                icon = Icons.Rounded.Movie,
                label = "MIME / Codec",
                value = "$videoMimeStr ($videoCodecStr)",
                onClick = { copyToClipboard("Video Codec", "$videoMimeStr ($videoCodecStr)") },
            )
            InfoPropertyRow(
                icon = Icons.Rounded.Speed,
                label = "Bitrate",
                value = videoBitrateStr,
                onClick = { copyToClipboard("Bitrate", videoBitrateStr) },
            )
        }

        // Audio Specifications Card
        SpecSectionCard(title = "AUDIO TRACK") {
            InfoPropertyRow(
                icon = Icons.Rounded.Audiotrack,
                label = "Format / Codec",
                value = "$audioMimeStr ($audioCodecStr)",
                onClick = { copyToClipboard("Audio Codec", "$audioMimeStr ($audioCodecStr)") },
            )
            InfoPropertyRow(
                icon = Icons.Rounded.GraphicEq,
                label = "Channels",
                value = audioChannelsStr,
                onClick = { copyToClipboard("Channels", audioChannelsStr) },
            )
            InfoPropertyRow(
                icon = Icons.Rounded.Speed,
                label = "Sample Rate",
                value = sampleRateStr,
                onClick = { copyToClipboard("Sample Rate", sampleRateStr) },
            )
            InfoPropertyRow(
                icon = Icons.Rounded.Info,
                label = "Language",
                value = audioLanguageStr,
                onClick = { copyToClipboard("Audio Language", audioLanguageStr) },
            )
        }

        // Subtitle & Stream Summary Card
        val subtitleTracks = snapshot?.subtitleTracks.orEmpty()
        if (subtitleTracks.isNotEmpty()) {
            SpecSectionCard(title = "SUBTITLES (${subtitleTracks.size})") {
                subtitleTracks.forEachIndexed { idx, track ->
                    val subName = track.displayName(idx)
                    val subMime = track.codec ?: "text"
                    InfoPropertyRow(
                        icon = Icons.Rounded.Subtitles,
                        label = "Subtitle ${idx + 1}",
                        value = "$subName ($subMime)",
                        onClick = { copyToClipboard("Subtitle", "$subName ($subMime)") },
                    )
                }
            }
        }

        // Copy All Specs Button
        Button(
            onClick = {
                val fullSpecs = buildString {
                    appendLine("=== MEDIA SPECIFICATIONS ===")
                    appendLine("Title: $videoTitle")
                    appendLine("Duration: $durationStr")
                    appendLine("File Size: $fileSizeStr")
                    appendLine("Resolution: $resolutionStr")
                    appendLine("Frame Rate: $fpsStr")
                    appendLine("Video Codec: $videoMimeStr ($videoCodecStr)")
                    appendLine("Video Bitrate: $videoBitrateStr")
                    appendLine("Audio Codec: $audioMimeStr ($audioCodecStr)")
                    appendLine("Audio Channels: $audioChannelsStr")
                    appendLine("Sample Rate: $sampleRateStr")
                    appendLine("Language: $audioLanguageStr")
                    if (uriStr.isNotBlank()) appendLine("URI: $uriStr")
                }
                copyToClipboard("Full Media Specifications", fullSpecs)
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(46.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = FamPlayerMonochrome.White,
                contentColor = FamPlayerMonochrome.InkOnWhite,
            ),
        ) {
            Icon(
                imageVector = Icons.Rounded.ContentCopy,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "Copy All Media Specifications",
                fontFamily = JioHotstarFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
            )
        }

        Spacer(modifier = Modifier.height(4.dp))
    }
}

@Composable
private fun SpecSectionCard(
    title: String,
    content: @Composable () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = FamPlayerMonochrome.Surface2,
        border = BorderStroke(0.7.dp, FamPlayerMonochrome.BorderSubtle),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = title,
                fontFamily = JioHotstarFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp,
                letterSpacing = 0.9.sp,
                color = FamPlayerMonochrome.Muted,
            )
            HorizontalDivider(
                thickness = 0.7.dp,
                color = FamPlayerMonochrome.BorderSubtle.copy(alpha = 0.75f),
            )
            content()
        }
    }
}

@Composable
fun InfoPropertyRow(
    icon: ImageVector,
    label: String,
    value: String,
    onClick: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(vertical = 5.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = FamPlayerMonochrome.Muted,
            modifier = Modifier.size(15.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = label,
            fontFamily = JioHotstarFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 11.5.sp,
            color = FamPlayerMonochrome.Muted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.width(108.dp),
        )
        Text(
            text = value,
            style = TextStyle(
                fontFamily = JioHotstarFontFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 12.sp,
                fontFeatureSettings = "tnum",
            ),
            color = FamPlayerMonochrome.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (onClick != null) {
            Spacer(modifier = Modifier.width(6.dp))
            Icon(
                imageVector = Icons.Rounded.ContentCopy,
                contentDescription = "Copy",
                tint = FamPlayerMonochrome.Disabled,
                modifier = Modifier.size(13.dp),
            )
        }
    }
}

private fun formatFileSize(bytes: Long): String {
    if (bytes <= 0L) return "Unknown"
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    val gb = mb / 1024.0
    return when {
        gb >= 1.0 -> String.format(Locale.US, "%.2f GB", gb)
        mb >= 1.0 -> String.format(Locale.US, "%.1f MB", mb)
        kb >= 1.0 -> String.format(Locale.US, "%.1f KB", kb)
        else -> "$bytes B"
    }
}

@Composable
private fun XRayCastCard(member: TmdbCastMember) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = FamPlayerMonochrome.Surface2,
        border = BorderStroke(0.7.dp, FamPlayerMonochrome.BorderSubtle),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val profilePath = member.profile_path
            val photoUrl = when {
                profilePath.isNullOrBlank() -> null
                profilePath.startsWith("http://") || profilePath.startsWith("https://") -> profilePath
                else -> "https://image.tmdb.org/t/p/w185$profilePath"
            }

            if (photoUrl != null) {
                AsyncImage(
                    model = photoUrl,
                    contentDescription = member.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(FamPlayerMonochrome.Surface3)
                        .border(0.7.dp, FamPlayerMonochrome.BorderSubtle, CircleShape),
                )
            } else {
                val initials = member.name
                    .trim()
                    .split(Regex("\\s+"))
                    .filter { it.isNotEmpty() }
                    .take(2)
                    .joinToString("") { it.first().uppercaseChar().toString() }
                    .ifEmpty { "?" }

                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(FamPlayerMonochrome.Surface3)
                        .border(0.7.dp, FamPlayerMonochrome.BorderSubtle, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = initials,
                        fontFamily = JioHotstarFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = FamPlayerMonochrome.Silver,
                    )
                }
            }

            Spacer(modifier = Modifier.width(10.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = member.name,
                    fontFamily = JioHotstarFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.5.sp,
                    color = FamPlayerMonochrome.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val character = member.character
                if (!character.isNullOrBlank()) {
                    Text(
                        text = character,
                        fontFamily = JioHotstarFontFamily,
                        fontSize = 11.sp,
                        color = FamPlayerMonochrome.Muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
