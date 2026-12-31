package dev.roxy.kryptonplayer.feature.videopicker.composables.saved

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import dev.roxy.kryptonplayer.core.data.network.NetworkConfig
import dev.roxy.kryptonplayer.core.ui.components.HapticCue
import dev.roxy.kryptonplayer.core.ui.components.LocalMochyHaptics
import dev.roxy.kryptonplayer.core.ui.components.MochiTokens
import dev.roxy.kryptonplayer.core.ui.theme.JioHotstarFontFamily
import dev.roxy.kryptonplayer.feature.videopicker.composables.ExploreCollectionsSnapshot
import dev.roxy.kryptonplayer.feature.videopicker.composables.ExploreCollectionsStore
import dev.roxy.kryptonplayer.feature.videopicker.composables.ExploreCustomList
import dev.roxy.kryptonplayer.feature.videopicker.composables.SavedExploreItem
import java.util.Locale

private enum class SavedCollectionTab(val label: String) {
    SAVED("Saved"),
    LIKED("Liked"),
    LISTS("Lists"),
    RATED("Rated"),
    WATCHED("Watched"),
}

private enum class SavedMediaFilter(val label: String) {
    ALL("All"),
    MOVIES("Movies"),
    TV("TV Shows"),
}

/**
 * Dedicated Explore sub-tab surfacing everything persisted by [ExploreCollectionsStore]:
 * Watchlist (Saved), Favorites (Liked), Custom Lists, 1–10 Ratings, and Watched titles.
 * Matches the obsidian monochrome glass aesthetic of Highlights & Best Of.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExploreSavedSection(
    onMediaClick: (Int, Boolean) -> Unit,
    onBrowseExplore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val haptics = LocalMochyHaptics.current

    // Initialize synchronously before collecting so frame 1 shows persisted data immediately.
    remember(context.applicationContext) {
        ExploreCollectionsStore.init(context)
    }
    val snapshot by ExploreCollectionsStore.state.collectAsStateWithLifecycle()

    var activeTab by rememberSaveable { mutableStateOf(SavedCollectionTab.SAVED) }
    var mediaFilter by rememberSaveable { mutableStateOf(SavedMediaFilter.ALL) }
    var expandedListId by rememberSaveable { mutableStateOf<String?>(null) }
    var showCreateListSheet by rememberSaveable { mutableStateOf(false) }
    var listPendingDelete by remember { mutableStateOf<ExploreCustomList?>(null) }

    val watchlistItems = remember(snapshot.watchlist) {
        snapshot.watchlist.values.sortedByDescending { it.addedAt }
    }
    val likedItems = remember(snapshot.favorites) {
        snapshot.favorites.values.sortedByDescending { it.addedAt }
    }
    val ratedEntries = remember(snapshot.ratings, snapshot.itemsByKey) {
        snapshot.ratings.entries
            .mapNotNull { (key, score) -> snapshot.itemsByKey[key]?.let { it to score } }
            .sortedWith(
                compareByDescending<Pair<SavedExploreItem, Int>> { it.second }
                    .thenByDescending { it.first.addedAt },
            )
    }
    val watchedItems = remember(snapshot.watched, snapshot.itemsByKey) {
        snapshot.watched
            .mapNotNull { snapshot.itemsByKey[it] }
            .sortedByDescending { it.addedAt }
    }
    val totalUniqueTitles = remember(snapshot) {
        buildSet {
            addAll(snapshot.watchlist.keys)
            addAll(snapshot.favorites.keys)
            addAll(snapshot.watched)
            addAll(snapshot.ratings.keys)
            snapshot.lists.forEach { addAll(it.itemKeys) }
        }.size
    }

    // Auto-expand the first populated list once when entering the Lists tab if nothing is picked yet.
    val resolvedExpandedListId = remember(expandedListId, snapshot.lists) {
        when {
            expandedListId != null && snapshot.lists.any { it.id == expandedListId } -> expandedListId
            else -> snapshot.lists.firstOrNull { it.itemKeys.isNotEmpty() }?.id
                ?: snapshot.lists.firstOrNull()?.id
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(Color(0xFF07080A))
            .padding(vertical = 8.dp),
    ) {
        // 1. Monochrome Obsidian Hero Summary Card
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            shape = RoundedCornerShape(20.dp),
            color = MochiTokens.CardSurface,
            border = BorderStroke(0.8.dp, MochiTokens.HairlineBorder),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFF59E0B).copy(alpha = 0.16f))
                                .border(0.75.dp, Color(0xFFF59E0B).copy(alpha = 0.34f), CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Bookmark,
                                contentDescription = null,
                                tint = Color(0xFFF59E0B),
                                modifier = Modifier.size(16.dp),
                            )
                        }

                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = Color.White.copy(alpha = 0.07f),
                            border = BorderStroke(0.6.dp, Color.White.copy(alpha = 0.14f)),
                        ) {
                            Text(
                                text = "MY LIBRARY • LOCAL",
                                fontFamily = JioHotstarFontFamily,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.7.sp,
                                color = Color.White.copy(alpha = 0.92f),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = Color.White.copy(alpha = 0.10f),
                        border = BorderStroke(0.7.dp, Color.White.copy(alpha = 0.18f)),
                        modifier = Modifier.clickable {
                            haptics.play(HapticCue.TAP)
                            showCreateListSheet = true
                        },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = "New List",
                                fontFamily = JioHotstarFontFamily,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = "Saved & Lists",
                    fontFamily = JioHotstarFontFamily,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.3).sp,
                    color = Color.White,
                )

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = if (totalUniqueTitles > 0) {
                        "$totalUniqueTitles title${if (totalUniqueTitles == 1) "" else "s"} stored across ${snapshot.lists.size} list${if (snapshot.lists.size == 1) "" else "s"}."
                    } else {
                        "Your watchlist, likes, ratings, watched titles, and custom lists live right here."
                    },
                    fontFamily = JioHotstarFontFamily,
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp,
                    color = MochiTokens.SubtleText,
                )

                Spacer(modifier = Modifier.height(14.dp))

                // Interactive 4-stat quick-jump strip
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SavedStatPill(
                        label = "Saved",
                        count = watchlistItems.size,
                        accent = Color(0xFFF59E0B),
                        selected = activeTab == SavedCollectionTab.SAVED,
                        onClick = {
                            haptics.play(HapticCue.TICK)
                            activeTab = SavedCollectionTab.SAVED
                            mediaFilter = SavedMediaFilter.ALL
                        },
                        modifier = Modifier.weight(1f),
                    )
                    SavedStatPill(
                        label = "Liked",
                        count = likedItems.size,
                        accent = Color(0xFFFF4D6D),
                        selected = activeTab == SavedCollectionTab.LIKED,
                        onClick = {
                            haptics.play(HapticCue.TICK)
                            activeTab = SavedCollectionTab.LIKED
                            mediaFilter = SavedMediaFilter.ALL
                        },
                        modifier = Modifier.weight(1f),
                    )
                    SavedStatPill(
                        label = "Rated",
                        count = ratedEntries.size,
                        accent = Color(0xFFFFD60A),
                        selected = activeTab == SavedCollectionTab.RATED,
                        onClick = {
                            haptics.play(HapticCue.TICK)
                            activeTab = SavedCollectionTab.RATED
                            mediaFilter = SavedMediaFilter.ALL
                        },
                        modifier = Modifier.weight(1f),
                    )
                    SavedStatPill(
                        label = "Watched",
                        count = watchedItems.size,
                        accent = Color(0xFF60A5FA),
                        selected = activeTab == SavedCollectionTab.WATCHED,
                        onClick = {
                            haptics.play(HapticCue.TICK)
                            activeTab = SavedCollectionTab.WATCHED
                            mediaFilter = SavedMediaFilter.ALL
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // 2. Collection Filter Chips (Saved | Liked | Lists | Rated | Watched)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SavedCollectionTab.entries.forEach { tab ->
                val count = when (tab) {
                    SavedCollectionTab.SAVED -> watchlistItems.size
                    SavedCollectionTab.LIKED -> likedItems.size
                    SavedCollectionTab.LISTS -> snapshot.lists.size
                    SavedCollectionTab.RATED -> ratedEntries.size
                    SavedCollectionTab.WATCHED -> watchedItems.size
                }
                val isSelected = activeTab == tab
                val accent = when (tab) {
                    SavedCollectionTab.SAVED -> Color(0xFFF59E0B)
                    SavedCollectionTab.LIKED -> Color(0xFFFF4D6D)
                    SavedCollectionTab.LISTS -> Color(0xFF30D158)
                    SavedCollectionTab.RATED -> Color(0xFFFFD60A)
                    SavedCollectionTab.WATCHED -> Color(0xFF60A5FA)
                }
                val icon = when (tab) {
                    SavedCollectionTab.SAVED -> Icons.Rounded.Bookmark
                    SavedCollectionTab.LIKED -> Icons.Rounded.Favorite
                    SavedCollectionTab.LISTS -> Icons.AutoMirrored.Rounded.PlaylistPlay
                    SavedCollectionTab.RATED -> Icons.Rounded.Star
                    SavedCollectionTab.WATCHED -> Icons.Rounded.CheckCircle
                }
                FilterChip(
                    selected = isSelected,
                    onClick = {
                        haptics.play(HapticCue.TICK)
                        activeTab = tab
                        mediaFilter = SavedMediaFilter.ALL
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = if (isSelected) Color.Black else accent,
                            modifier = Modifier.size(15.dp),
                        )
                    },
                    label = {
                        Text(
                            text = "${tab.label} ($count)",
                            fontFamily = JioHotstarFontFamily,
                            fontSize = 12.5.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                        )
                    },
                    shape = RoundedCornerShape(999.dp),
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = Color.White.copy(alpha = 0.06f),
                        labelColor = Color.White.copy(alpha = 0.84f),
                        selectedContainerColor = Color.White,
                        selectedLabelColor = Color.Black,
                    ),
                    border = if (!isSelected) {
                        BorderStroke(0.7.dp, Color.White.copy(alpha = 0.12f))
                    } else {
                        null
                    },
                )
            }
        }

        // Optional Movies / TV filter when active grid contains both media types
        val currentGridItems: List<SavedExploreItem> = when (activeTab) {
            SavedCollectionTab.SAVED -> watchlistItems
            SavedCollectionTab.LIKED -> likedItems
            SavedCollectionTab.RATED -> ratedEntries.map { it.first }
            SavedCollectionTab.WATCHED -> watchedItems
            SavedCollectionTab.LISTS -> emptyList()
        }
        val hasBothMediaTypes = remember(currentGridItems) {
            currentGridItems.any { !it.isTv } && currentGridItems.any { it.isTv }
        }
        if (activeTab != SavedCollectionTab.LISTS && hasBothMediaTypes) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SavedMediaFilter.entries.forEach { filter ->
                    val selected = mediaFilter == filter
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = if (selected) Color.White.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.05f),
                        border = BorderStroke(
                            0.6.dp,
                            if (selected) Color.White.copy(alpha = 0.34f) else Color.White.copy(alpha = 0.10f),
                        ),
                        modifier = Modifier.clickable {
                            haptics.play(HapticCue.TICK)
                            mediaFilter = filter
                        },
                    ) {
                        Text(
                            text = filter.label,
                            fontFamily = JioHotstarFontFamily,
                            fontSize = 11.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = if (selected) Color.White else MochiTokens.SubtleText,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // 3. Active Tab Content
        when (activeTab) {
            SavedCollectionTab.SAVED -> {
                val filtered = remember(watchlistItems, mediaFilter) { watchlistItems.filterByMedia(mediaFilter) }
                if (filtered.isEmpty()) {
                    SavedEmptyStateCard(
                        icon = Icons.Rounded.Bookmark,
                        accent = Color(0xFFF59E0B),
                        title = "No saved titles yet",
                        message = "Open any movie or show in Explore and tap Save on the mini bar to keep it in your Watchlist.",
                        ctaLabel = "Browse Explore",
                        onCtaClick = onBrowseExplore,
                    )
                } else {
                    SavedPosterGrid(
                        items = filtered,
                        snapshot = snapshot,
                        badgeFor = { item -> if (item.isTv) SavedBadge("TV", Color.White.copy(alpha = 0.90f), Color(0xCC11131A)) else null },
                        removeLabel = "Remove from Watchlist",
                        onItemClick = { onMediaClick(it.id, it.isTv) },
                        onRemoveClick = { item ->
                            ExploreCollectionsStore.toggleWatchlist(context, item)
                            haptics.play(HapticCue.TOGGLE_OFF)
                            Toast.makeText(context, "Removed from Watchlist", Toast.LENGTH_SHORT).show()
                        },
                    )
                }
            }

            SavedCollectionTab.LIKED -> {
                val filtered = remember(likedItems, mediaFilter) { likedItems.filterByMedia(mediaFilter) }
                if (filtered.isEmpty()) {
                    SavedEmptyStateCard(
                        icon = Icons.Rounded.Favorite,
                        accent = Color(0xFFFF4D6D),
                        title = "No liked titles yet",
                        message = "Tap Like on any movie or show detail page to collect your favorites here.",
                        ctaLabel = "Browse Explore",
                        onCtaClick = onBrowseExplore,
                    )
                } else {
                    SavedPosterGrid(
                        items = filtered,
                        snapshot = snapshot,
                        badgeFor = { item -> if (item.isTv) SavedBadge("TV", Color.White.copy(alpha = 0.90f), Color(0xCC11131A)) else null },
                        removeLabel = "Remove from Favorites",
                        onItemClick = { onMediaClick(it.id, it.isTv) },
                        onRemoveClick = { item ->
                            ExploreCollectionsStore.toggleFavorite(context, item)
                            haptics.play(HapticCue.TOGGLE_OFF)
                            Toast.makeText(context, "Removed from Favorites", Toast.LENGTH_SHORT).show()
                        },
                    )
                }
            }

            SavedCollectionTab.RATED -> {
                val filtered = remember(ratedEntries, mediaFilter) {
                    ratedEntries.filter { (item, _) -> item.matchesFilter(mediaFilter) }
                }
                if (filtered.isEmpty()) {
                    SavedEmptyStateCard(
                        icon = Icons.Rounded.Star,
                        accent = Color(0xFFFFD60A),
                        title = "Nothing rated yet",
                        message = "Tap Rate on any title in Explore to score it from 1 to 10 and track your favorites.",
                        ctaLabel = "Browse Explore",
                        onCtaClick = onBrowseExplore,
                    )
                } else {
                    val scoresByKey = remember(filtered) { filtered.associate { (item, score) -> item.key to score } }
                    SavedPosterGrid(
                        items = filtered.map { it.first },
                        snapshot = snapshot,
                        badgeFor = { item ->
                            scoresByKey[item.key]?.let { score ->
                                val color = when {
                                    score >= 8 -> Color(0xFF30D158)
                                    score >= 5 -> Color(0xFFFFD60A)
                                    else -> Color(0xFFFF6961)
                                }
                                SavedBadge("★ $score/10", color, Color(0xDD0D0F14))
                            }
                        },
                        removeLabel = "Clear rating",
                        onItemClick = { onMediaClick(it.id, it.isTv) },
                        onRemoveClick = { item ->
                            ExploreCollectionsStore.setRating(context, item, null)
                            haptics.play(HapticCue.TOGGLE_OFF)
                            Toast.makeText(context, "Rating cleared", Toast.LENGTH_SHORT).show()
                        },
                    )
                }
            }

            SavedCollectionTab.WATCHED -> {
                val filtered = remember(watchedItems, mediaFilter) { watchedItems.filterByMedia(mediaFilter) }
                if (filtered.isEmpty()) {
                    SavedEmptyStateCard(
                        icon = Icons.Rounded.CheckCircle,
                        accent = Color(0xFF60A5FA),
                        title = "No watched titles yet",
                        message = "Open More on any title's mini bar and tap Mark as Watched to track what you've finished.",
                        ctaLabel = "Browse Explore",
                        onCtaClick = onBrowseExplore,
                    )
                } else {
                    SavedPosterGrid(
                        items = filtered,
                        snapshot = snapshot,
                        badgeFor = { SavedBadge("Watched", Color(0xFF60A5FA), Color(0xDD0D0F14)) },
                        removeLabel = "Mark as Unwatched",
                        onItemClick = { onMediaClick(it.id, it.isTv) },
                        onRemoveClick = { item ->
                            ExploreCollectionsStore.toggleWatched(context, item)
                            haptics.play(HapticCue.TOGGLE_OFF)
                            Toast.makeText(context, "Marked as Unwatched", Toast.LENGTH_SHORT).show()
                        },
                    )
                }
            }

            SavedCollectionTab.LISTS -> {
                SavedListsSection(
                    snapshot = snapshot,
                    expandedListId = resolvedExpandedListId,
                    onToggleExpand = { listId ->
                        haptics.play(HapticCue.TICK)
                        expandedListId = if (resolvedExpandedListId == listId) "" else listId
                    },
                    onCreateListClick = {
                        haptics.play(HapticCue.TAP)
                        showCreateListSheet = true
                    },
                    onDeleteListClick = { list ->
                        haptics.play(HapticCue.TAP)
                        listPendingDelete = list
                    },
                    onMediaClick = onMediaClick,
                    onRemoveItemFromList = { list, item ->
                        val removed = ExploreCollectionsStore.toggleItemInList(context, list.id, item)
                        if (removed != null) {
                            haptics.play(HapticCue.TOGGLE_OFF)
                            Toast.makeText(context, "Removed from \"${list.name}\"", Toast.LENGTH_SHORT).show()
                        }
                    },
                    onBrowseExplore = onBrowseExplore,
                )
            }
        }
    }

    if (showCreateListSheet) {
        CreateSavedListSheet(
            onDismiss = { showCreateListSheet = false },
            onCreateList = { rawName ->
                val result = ExploreCollectionsStore.createList(context, rawName)
                if (result != null) {
                    val (created, _) = result
                    expandedListId = created.id
                    activeTab = SavedCollectionTab.LISTS
                    haptics.play(HapticCue.CONFIRM)
                    Toast.makeText(context, "List \"${created.name}\" ready", Toast.LENGTH_SHORT).show()
                }
                showCreateListSheet = false
            },
        )
    }

    listPendingDelete?.let { list ->
        AlertDialog(
            onDismissRequest = { listPendingDelete = null },
            containerColor = Color(0xFF14161E),
            title = {
                Text(
                    text = "Delete \"${list.name}\"?",
                    fontFamily = JioHotstarFontFamily,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                )
            },
            text = {
                Text(
                    text = if (list.itemKeys.isEmpty()) {
                        "This empty list will be removed."
                    } else {
                        "This removes the list (${list.itemKeys.size} title${if (list.itemKeys.size == 1) "" else "s"}). Your Saved, Liked, Rated, and Watched items stay untouched."
                    },
                    fontFamily = JioHotstarFontFamily,
                    color = Color(0xFF9EA2B0),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        ExploreCollectionsStore.deleteList(context, list.id)
                        haptics.play(HapticCue.TOGGLE_OFF)
                        Toast.makeText(context, "Deleted \"${list.name}\"", Toast.LENGTH_SHORT).show()
                        if (expandedListId == list.id) expandedListId = null
                        listPendingDelete = null
                    },
                ) {
                    Text("Delete", color = Color(0xFFFF6961), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { listPendingDelete = null }) {
                    Text("Cancel", color = Color.White.copy(alpha = 0.78f))
                }
            },
        )
    }
}

private data class SavedBadge(
    val text: String,
    val fg: Color,
    val bg: Color,
)

private fun SavedExploreItem.matchesFilter(filter: SavedMediaFilter): Boolean = when (filter) {
    SavedMediaFilter.ALL -> true
    SavedMediaFilter.MOVIES -> !isTv
    SavedMediaFilter.TV -> isTv
}

private fun List<SavedExploreItem>.filterByMedia(filter: SavedMediaFilter): List<SavedExploreItem> =
    if (filter == SavedMediaFilter.ALL) this else filter { it.matchesFilter(filter) }

@Composable
private fun SavedStatPill(
    label: String,
    count: Int,
    accent: Color,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) accent.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.05f))
            .border(
                0.75.dp,
                if (selected) accent.copy(alpha = 0.42f) else Color.White.copy(alpha = 0.09f),
                RoundedCornerShape(14.dp),
            )
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 4.dp),
    ) {
        Text(
            text = count.toString(),
            fontFamily = JioHotstarFontFamily,
            fontSize = 16.sp,
            fontWeight = FontWeight.ExtraBold,
            color = if (selected) accent else Color.White,
            maxLines = 1,
        )
        Text(
            text = label,
            fontFamily = JioHotstarFontFamily,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            color = if (selected) accent.copy(alpha = 0.90f) else MochiTokens.SubtleText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SavedListsSection(
    snapshot: ExploreCollectionsSnapshot,
    expandedListId: String?,
    onToggleExpand: (String) -> Unit,
    onCreateListClick: () -> Unit,
    onDeleteListClick: (ExploreCustomList) -> Unit,
    onMediaClick: (Int, Boolean) -> Unit,
    onRemoveItemFromList: (ExploreCustomList, SavedExploreItem) -> Unit,
    onBrowseExplore: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (snapshot.lists.isEmpty()) {
            SavedEmptyStateCard(
                icon = Icons.AutoMirrored.Rounded.PlaylistPlay,
                accent = Color(0xFF30D158),
                title = "No custom lists",
                message = "Create lists like Weekend Watch, Sci-Fi Night, or Rewatch to organize titles from Explore.",
                ctaLabel = "Create a list",
                onCtaClick = onCreateListClick,
                modifier = Modifier.fillMaxWidth(),
                applyHorizontalPadding = false,
            )
            return@Column
        }

        snapshot.lists.forEach { list ->
            key(list.id) {
                val resolvedItems = remember(list.itemKeys, snapshot.itemsByKey) {
                    list.itemKeys.mapNotNull { snapshot.itemsByKey[it] }
                }
                val isExpanded = expandedListId == list.id
                Surface(
                shape = RoundedCornerShape(18.dp),
                color = MochiTokens.CardSurface,
                border = BorderStroke(
                    0.75.dp,
                    if (isExpanded) Color(0xFF30D158).copy(alpha = 0.36f) else MochiTokens.HairlineBorder,
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onToggleExpand(list.id) }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                    ) {
                        // Mini stacked poster preview
                        Box(modifier = Modifier.size(width = 50.dp, height = 44.dp)) {
                            val previews = resolvedItems.take(3)
                            if (previews.isEmpty()) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(width = 34.dp, height = 44.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(Color.White.copy(alpha = 0.08f))
                                        .border(0.6.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(8.dp)),
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.PlaylistPlay,
                                        contentDescription = null,
                                        tint = Color(0xFF30D158),
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            } else {
                                previews.reversed().forEachIndexed { idx, previewItem ->
                                    val stackPos = previews.size - 1 - idx
                                    val imgUrl = previewItem.posterPath?.let { NetworkConfig.tmdbImageUrl("w185", it) }
                                    Box(
                                        modifier = Modifier
                                            .offset(x = (stackPos * 9).dp)
                                            .size(width = 31.dp, height = 44.dp)
                                            .clip(RoundedCornerShape(7.dp))
                                            .background(Color(0xFF1E2028))
                                            .border(0.8.dp, Color.Black, RoundedCornerShape(7.dp)),
                                    ) {
                                        if (imgUrl != null) {
                                            AsyncImage(
                                                model = imgUrl,
                                                contentDescription = null,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize(),
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.width(12.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = list.name,
                                fontFamily = JioHotstarFontFamily,
                                fontSize = 15.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${resolvedItems.size} title${if (resolvedItems.size == 1) "" else "s"}",
                                fontFamily = JioHotstarFontFamily,
                                fontSize = 11.5.sp,
                                color = MochiTokens.SubtleText,
                            )
                        }

                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .clickable { onDeleteListClick(list) }
                                .semantics { contentDescription = "Delete ${list.name}" },
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = null,
                                tint = Color.White.copy(alpha = 0.56f),
                                modifier = Modifier.size(18.dp),
                            )
                        }

                        Icon(
                            imageVector = if (isExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.72f),
                            modifier = Modifier.size(22.dp),
                        )
                    }

                    AnimatedVisibility(
                        visible = isExpanded,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut(),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 14.dp),
                        ) {
                            if (resolvedItems.isEmpty()) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 14.dp),
                                ) {
                                    Text(
                                        text = "No titles in \"${list.name}\" yet. Tap + List on any movie or show to add it.",
                                        fontFamily = JioHotstarFontFamily,
                                        fontSize = 12.sp,
                                        color = MochiTokens.SubtleText,
                                        textAlign = TextAlign.Center,
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Text(
                                        text = "Browse Explore",
                                        fontFamily = JioHotstarFontFamily,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF30D158),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(999.dp))
                                            .clickable(onClick = onBrowseExplore)
                                            .padding(horizontal = 12.dp, vertical = 6.dp),
                                    )
                                }
                            } else {
                                SavedPosterGrid(
                                    items = resolvedItems,
                                    snapshot = snapshot,
                                    badgeFor = { item ->
                                        if (item.isTv) SavedBadge("TV", Color.White.copy(alpha = 0.90f), Color(0xCC11131A)) else null
                                    },
                                    removeLabel = "Remove from ${list.name}",
                                    onItemClick = { onMediaClick(it.id, it.isTv) },
                                    onRemoveClick = { item -> onRemoveItemFromList(list, item) },
                                    horizontalPaddingDp = 12,
                                )
                            }
                        }
                    }
                }
            }
        }
        }

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = Color.White.copy(alpha = 0.04f),
            border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.14f)),
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onCreateListClick),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier.padding(vertical = 13.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = null,
                    tint = Color(0xFF30D158),
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Create new list",
                    fontFamily = JioHotstarFontFamily,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White.copy(alpha = 0.92f),
                )
            }
        }
    }
}

@Composable
private fun SavedPosterGrid(
    items: List<SavedExploreItem>,
    snapshot: ExploreCollectionsSnapshot,
    badgeFor: (SavedExploreItem) -> SavedBadge?,
    removeLabel: String,
    onItemClick: (SavedExploreItem) -> Unit,
    onRemoveClick: (SavedExploreItem) -> Unit,
    horizontalPaddingDp: Int = 16,
) {
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPaddingDp.dp),
    ) {
        val columnCount = if (maxWidth >= 560.dp) 4 else 3
        val rows = remember(items, columnCount) { items.chunked(columnCount) }

        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            rows.forEach { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    rowItems.forEach { item ->
                        SavedPosterCard(
                            item = item,
                            badge = badgeFor(item),
                            userRating = snapshot.ratingFor(item.key),
                            removeLabel = removeLabel,
                            onClick = { onItemClick(item) },
                            onRemoveClick = { onRemoveClick(item) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    repeat(columnCount - rowItems.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun SavedPosterCard(
    item: SavedExploreItem,
    badge: SavedBadge?,
    userRating: Int?,
    removeLabel: String,
    onClick: () -> Unit,
    onRemoveClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val imageUrl = item.posterPath?.let { NetworkConfig.tmdbImageUrl("w342", it) }
    val yearText = item.year?.takeIf { it.isNotBlank() }
    val tmdbText = if (item.rating.isFinite() && item.rating > 0.0) {
        String.format(Locale.US, "%.1f", item.rating)
    } else {
        null
    }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF171922))
                .border(0.7.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(14.dp)),
        ) {
            if (imageUrl != null) {
                AsyncImage(
                    model = imageUrl,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color(0xFF1F2330), Color(0xFF11131A)),
                            ),
                        )
                        .padding(8.dp),
                ) {
                    Text(
                        text = item.title,
                        fontFamily = JioHotstarFontFamily,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White.copy(alpha = 0.72f),
                        textAlign = TextAlign.Center,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            if (badge != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(badge.bg)
                        .border(0.6.dp, badge.fg.copy(alpha = 0.35f), RoundedCornerShape(999.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = badge.text,
                        fontFamily = JioHotstarFontFamily,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        color = badge.fg,
                        maxLines = 1,
                    )
                }
            }

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.64f))
                    .border(0.6.dp, Color.White.copy(alpha = 0.20f), CircleShape)
                    .clickable(onClick = onRemoveClick)
                    .semantics { contentDescription = removeLabel },
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(13.dp),
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = item.title,
            fontFamily = JioHotstarFontFamily,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color.White,
            maxLines = 2,
            lineHeight = 14.5.sp,
            overflow = TextOverflow.Ellipsis,
        )

        val metaParts = buildList {
            if (yearText != null) add(yearText)
            if (tmdbText != null) add("★ $tmdbText")
            else if (userRating != null) add("You $userRating/10")
        }
        if (metaParts.isNotEmpty()) {
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = metaParts.joinToString(" · "),
                fontFamily = JioHotstarFontFamily,
                fontSize = 10.sp,
                color = MochiTokens.SubtleText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SavedEmptyStateCard(
    icon: ImageVector,
    accent: Color,
    title: String,
    message: String,
    ctaLabel: String,
    onCtaClick: () -> Unit,
    modifier: Modifier = Modifier,
    applyHorizontalPadding: Boolean = true,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .then(if (applyHorizontalPadding) Modifier.padding(horizontal = 16.dp) else Modifier),
        shape = RoundedCornerShape(20.dp),
        color = MochiTokens.CardSurface,
        border = BorderStroke(0.75.dp, MochiTokens.HairlineBorder),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(54.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.14f))
                    .border(0.8.dp, accent.copy(alpha = 0.34f), CircleShape),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(26.dp),
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = title,
                fontFamily = JioHotstarFontFamily,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = message,
                fontFamily = JioHotstarFontFamily,
                fontSize = 12.5.sp,
                lineHeight = 18.sp,
                color = MochiTokens.SubtleText,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(18.dp))
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = Color.White,
                modifier = Modifier.clickable(onClick = onCtaClick),
            ) {
                Text(
                    text = ctaLabel,
                    fontFamily = JioHotstarFontFamily,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.Black,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 9.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CreateSavedListSheet(
    onDismiss: () -> Unit,
    onCreateList: (String) -> Unit,
) {
    val keyboard = LocalSoftwareKeyboardController.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var name by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color(0xFF14161E),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = "Create new list",
                fontFamily = JioHotstarFontFamily,
                fontSize = 21.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
            )
            Box(
                contentAlignment = Alignment.CenterStart,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.White.copy(alpha = 0.08f))
                    .border(0.75.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 14.dp),
            ) {
                if (name.isEmpty()) {
                    Text(
                        text = "List name (e.g. Weekend Watch)",
                        fontFamily = JioHotstarFontFamily,
                        color = Color.White.copy(alpha = 0.42f),
                        fontSize = 13.5.sp,
                        maxLines = 1,
                    )
                }
                BasicTextField(
                    value = name,
                    onValueChange = { name = it.replace('\n', ' ').take(48) },
                    singleLine = true,
                    textStyle = TextStyle(color = Color.White, fontSize = 14.sp),
                    cursorBrush = SolidColor(Color(0xFF30D158)),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            if (name.isNotBlank()) {
                                keyboard?.hide()
                                onCreateList(name)
                            }
                        },
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { contentDescription = "New list name" },
                )
            }
            val canCreate = name.isNotBlank()
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clip(CircleShape)
                    .background(if (canCreate) Color(0xFF30D158) else Color.White.copy(alpha = 0.12f))
                    .clickable(enabled = canCreate) {
                        keyboard?.hide()
                        onCreateList(name)
                    },
            ) {
                Text(
                    text = "Create list",
                    fontFamily = JioHotstarFontFamily,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (canCreate) Color.Black else Color.White.copy(alpha = 0.45f),
                )
            }
        }
    }
}
