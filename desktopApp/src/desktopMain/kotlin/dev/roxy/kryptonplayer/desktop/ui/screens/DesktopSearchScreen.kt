package dev.roxy.kryptonplayer.desktop.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import dev.roxy.kryptonplayer.core.model.Video
import dev.roxy.kryptonplayer.desktop.core.DesktopNetworkConfig
import dev.roxy.kryptonplayer.desktop.core.TmdbSearchResult
import dev.roxy.kryptonplayer.desktop.core.safeResults
import dev.roxy.kryptonplayer.desktop.ui.DesktopGlassCard
import dev.roxy.kryptonplayer.desktop.ui.DesktopLottieSticker
import dev.roxy.kryptonplayer.desktop.ui.LocalDesktopContainer
import dev.roxy.kryptonplayer.desktop.ui.MochiPalette
import dev.roxy.kryptonplayer.desktop.ui.desktopInputGuard
import dev.roxy.kryptonplayer.desktop.ui.prettyMediaTitle
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DesktopSearchScreen(
    bottomContentPadding: Dp,
    onPlayLocalVideos: (videos: List<Video>, startIndex: Int) -> Unit,
    onOpenTmdbMedia: (id: Int, isTv: Boolean) -> Unit,
    onOpenTmdbActor: (personId: Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val container = LocalDesktopContainer.current
    val scope = rememberCoroutineScope()
    val localVideos by container.mediaScanner.videos.collectAsState()
    val searchHistory by container.preferencesStore.searchHistory.collectAsState()

    var query by rememberSaveable { mutableStateOf("") }
    var tmdbResults by remember { mutableStateOf<List<TmdbSearchResult>>(emptyList()) }
    var isSearchingTmdb by remember { mutableStateOf(false) }

    val matchingLocal = remember(localVideos, query) {
        val q = query.trim().lowercase(Locale.ROOT)
        if (q.isEmpty()) {
            emptyList()
        } else {
            localVideos.filter {
                it.displayName.lowercase(Locale.ROOT).contains(q) ||
                    it.nameWithExtension.lowercase(Locale.ROOT).contains(q)
            }
        }
    }

    LaunchedEffect(query) {
        val q = query.trim()
        if (q.length < 2) {
            tmdbResults = emptyList()
            isSearchingTmdb = false
            return@LaunchedEffect
        }
        isSearchingTmdb = true
        delay(350L)
        val results = runCatching {
            container.network.tmdbApi.searchMulti(q).safeResults()
        }.getOrDefault(emptyList())
        tmdbResults = results
        isSearchingTmdb = false
    }

    fun recordQuery(q: String) {
        val trimmed = q.trim()
        if (trimmed.isNotEmpty()) {
            scope.launch { container.preferencesStore.addSearchQuery(trimmed) }
        }
    }

    val listState = rememberLazyListState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MochiPalette.PitchBlack)
            .padding(horizontal = 24.dp),
    ) {
        Spacer(modifier = Modifier.height(14.dp))

        Text("Search Local & TMDb", style = MaterialTheme.typography.headlineSmall, color = Color.White)
        Spacer(modifier = Modifier.height(10.dp))

        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Search your local videos, movies, TV series, or actors...") },
            leadingIcon = {
                Icon(Icons.Rounded.Search, contentDescription = null, tint = MochiPalette.OnSurfaceVariant)
            },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { query = "" }) {
                        Icon(Icons.Rounded.Clear, contentDescription = "Clear search")
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(50),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { recordQuery(query) }),
            modifier = Modifier
                .fillMaxWidth()
                .desktopInputGuard(),
        )

        Spacer(modifier = Modifier.height(14.dp))

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().padding(end = 10.dp),
                contentPadding = PaddingValues(bottom = bottomContentPadding),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (searchHistory.queries.isNotEmpty()) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("Recent Searches", style = MaterialTheme.typography.titleSmall, color = MochiPalette.OnSurfaceVariant)
                                TextButton(
                                    onClick = { scope.launch { container.preferencesStore.clearSearchHistory() } },
                                    modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                                ) {
                                    Text("Clear All", color = MochiPalette.OnSurfaceVariant)
                                }
                            }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                searchHistory.queries.forEach { hist ->
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = MochiPalette.ContainerHigh,
                                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.10f)),
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier
                                                .pointerHoverIcon(PointerIcon.Hand)
                                                .clickable { query = hist }
                                                .padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.History,
                                                contentDescription = null,
                                                tint = MochiPalette.OnSurfaceVariant,
                                                modifier = Modifier.size(14.dp),
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(hist, style = MaterialTheme.typography.labelMedium, color = Color.White)
                                            Spacer(modifier = Modifier.width(4.dp))
                                            IconButton(
                                                onClick = { scope.launch { container.preferencesStore.removeSearchQuery(hist) } },
                                                modifier = Modifier.size(20.dp),
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Clear,
                                                    contentDescription = "Remove",
                                                    tint = MochiPalette.OnSurfaceVariant,
                                                    modifier = Modifier.size(12.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (query.trim().isEmpty()) {
                    item {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 42.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                DesktopLottieSticker(assetName = "anim_duck_search.json", size = 120.dp)
                                Text(
                                    text = "Type a title to search local Windows videos & TMDb simultaneously",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MochiPalette.OnSurfaceVariant,
                                )
                            }
                        }
                    }
                } else {
                    // Local Windows Library Section
                    item {
                        Text(
                            text = "Local Windows Videos (${matchingLocal.size})",
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                        )
                    }
                    if (matchingLocal.isEmpty()) {
                        item {
                            Text(
                                text = "No matching local videos found.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MochiPalette.OnSurfaceVariant,
                            )
                        }
                    } else {
                        itemsIndexed(matchingLocal, key = { _, v -> v.path }) { idx, video ->
                            DesktopGlassCard(
                                onClick = {
                                    recordQuery(query)
                                    onPlayLocalVideos(matchingLocal, idx)
                                },
                                shape = RoundedCornerShape(14.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Icon(Icons.Rounded.Movie, contentDescription = null, tint = MochiPalette.AmberLaser)
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = prettyMediaTitle(video.displayName),
                                            style = MaterialTheme.typography.titleSmall,
                                            color = Color.White,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = "${video.formattedFileSize} • ${video.path}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MochiPalette.OnSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = "Play", tint = Color.White)
                                }
                            }
                        }
                    }

                    // TMDb Multi-Search Section
                    item {
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = "TMDb Movies, TV & People",
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White,
                            )
                            if (isSearchingTmdb) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.White)
                            }
                        }
                    }

                    if (tmdbResults.isNotEmpty()) {
                        item {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                items(tmdbResults) { item ->
                                    when (item) {
                                        is TmdbSearchResult.Movie -> SearchTmdbCard(
                                            title = item.title,
                                            subtitle = item.release_date?.take(4) ?: "Movie",
                                            imagePath = item.poster_path,
                                            rating = item.vote_average,
                                            isRound = false,
                                            onClick = {
                                                recordQuery(query)
                                                onOpenTmdbMedia(item.id, false)
                                            },
                                        )
                                        is TmdbSearchResult.TvShow -> SearchTmdbCard(
                                            title = item.name,
                                            subtitle = item.first_air_date?.take(4) ?: "TV Series",
                                            imagePath = item.poster_path,
                                            rating = item.vote_average,
                                            isRound = false,
                                            onClick = {
                                                recordQuery(query)
                                                onOpenTmdbMedia(item.id, true)
                                            },
                                        )
                                        is TmdbSearchResult.Person -> SearchTmdbCard(
                                            title = item.name,
                                            subtitle = item.known_for_department ?: "Person",
                                            imagePath = item.profile_path,
                                            rating = 0.0,
                                            isRound = true,
                                            onClick = {
                                                recordQuery(query)
                                                onOpenTmdbActor(item.id)
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    } else if (!isSearchingTmdb && query.trim().length >= 2) {
                        item {
                            Text(
                                text = "No TMDb results for \"$query\".",
                                style = MaterialTheme.typography.bodySmall,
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
}

@Composable
private fun SearchTmdbCard(
    title: String,
    subtitle: String,
    imagePath: String?,
    rating: Double,
    isRound: Boolean,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .width(146.dp)
            .clip(RoundedCornerShape(14.dp))
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(if (isRound) 1f else 2f / 3f)
                .clip(if (isRound) CircleShape else RoundedCornerShape(14.dp))
                .background(MochiPalette.Container)
                .border(
                    1.dp,
                    Color.White.copy(alpha = 0.10f),
                    if (isRound) CircleShape else RoundedCornerShape(14.dp),
                ),
        ) {
            val url = DesktopNetworkConfig.tmdbImageUrl("w342", imagePath)
            if (url.isNotBlank()) {
                AsyncImage(
                    model = url,
                    contentDescription = title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            if (rating > 0.0) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = Color.Black.copy(alpha = 0.72f),
                    modifier = Modifier.align(Alignment.TopEnd).padding(6.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    ) {
                        Icon(Icons.Rounded.Star, contentDescription = null, tint = Color(0xFFFFC107), modifier = Modifier.size(11.dp))
                        Text(
                            text = String.format(Locale.US, "%.1f", rating),
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = Color.White,
                        )
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(title, style = MaterialTheme.typography.titleSmall.copy(fontSize = 13.sp), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(subtitle, style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp), color = MochiPalette.OnSurfaceVariant, maxLines = 1)
    }
}
