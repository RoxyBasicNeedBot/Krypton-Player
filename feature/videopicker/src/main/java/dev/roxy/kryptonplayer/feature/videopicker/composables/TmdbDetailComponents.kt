package dev.roxy.kryptonplayer.feature.videopicker.composables

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.PlaylistAddCheck
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import dev.roxy.kryptonplayer.core.data.network.NetworkConfig
import dev.roxy.kryptonplayer.core.data.network.models.TmdbCompany
import dev.roxy.kryptonplayer.core.data.network.models.TmdbCountry
import dev.roxy.kryptonplayer.core.data.network.models.TmdbCrewMember
import dev.roxy.kryptonplayer.core.data.network.models.TmdbReview
import dev.roxy.kryptonplayer.core.data.network.models.TmdbWatchProviderCountry
import dev.roxy.kryptonplayer.core.ui.components.HapticCue
import dev.roxy.kryptonplayer.core.ui.components.LocalMochyHaptics
import dev.roxy.kryptonplayer.core.ui.theme.NextColors
import dev.roxy.kryptonplayer.feature.videopicker.screens.mediapicker.ExploreItem
import java.text.NumberFormat
import java.util.Locale

// Utility formatting functions

fun countryCodeToEmoji(countryCode: String?): String {
    if (countryCode == null || countryCode.length != 2) return "🌐"
    return try {
        val firstChar = Character.codePointAt(countryCode.uppercase(Locale.US), 0) - 0x41 + 0x1F1E6
        val secondChar = Character.codePointAt(countryCode.uppercase(Locale.US), 1) - 0x41 + 0x1F1E6
        String(Character.toChars(firstChar)) + String(Character.toChars(secondChar))
    } catch (_: Exception) {
        "🌐"
    }
}

fun formatRuntimeMinutes(minutes: Int): String {
    if (minutes <= 0) return ""
    val hours = minutes / 60
    val mins = minutes % 60
    return if (hours > 0) {
        if (mins > 0) "${hours}h ${mins}m" else "${hours}h"
    } else {
        "${mins}m"
    }
}

fun formatCurrencyValue(amount: Long): String {
    if (amount <= 0L) return "N/A"
    return try {
        val formatted = NumberFormat.getIntegerInstance(Locale.US).format(amount)
        "$$formatted"
    } catch (_: Exception) {
        "$$amount"
    }
}

fun formatReviewTimestamp(dateStr: String?): String {
    if (dateStr.isNullOrBlank()) return "Recent"
    return try {
        val clean = dateStr.substringBefore("T")
        val parts = clean.split("-")
        if (parts.size == 3) {
            val year = parts[0]
            val monthInt = parts[1].toIntOrNull() ?: 1
            val day = parts[2].toIntOrNull() ?: 1
            val months = listOf("", "Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
            val month = months.getOrNull(monthInt) ?: parts[1]
            "$day-$month-$year"
        } else {
            dateStr
        }
    } catch (_: Exception) {
        dateStr
    }
}

fun languageCodeToDisplayName(code: String?): String {
    if (code.isNullOrBlank()) return "English"
    return try {
        val loc = Locale(code)
        loc.displayLanguage.replaceFirstChar { it.uppercase(Locale.US) }.ifBlank { code }
    } catch (_: Exception) {
        code
    }
}

// Multi-source ratings badges row (TMDB, IMDb, Rotten Tomatoes)

@Composable
fun TmdbMultiRatingsRow(
    rating: Double,
    modifier: Modifier = Modifier,
    imdbRating: Double? = null,
    imdbVoteCount: Int? = null,
    metacriticScore: Int? = null
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // TMDB Badge (Cyan/Teal Pill with official TMDB SVG)
        val tmdbScore = (rating * 10).coerceIn(0.0, 100.0).toInt()
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(Color(0xFF032541).copy(alpha = 0.85f))
                .border(1.dp, Color(0xFF01D277).copy(alpha = 0.5f), RoundedCornerShape(6.dp))
                .padding(horizontal = 7.dp, vertical = 3.5.dp)
        ) {
            Icon(
                painter = painterResource(dev.roxy.kryptonplayer.core.ui.R.drawable.ic_tmdb_logo),
                contentDescription = "TMDB",
                tint = Color(0xFF01D277),
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = "${tmdbScore}%",
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
        }

        // IMDb Badge (Yellow Pill with real api.imdbapi.dev score + vote count when available)
        val resolvedImdbScore = imdbRating?.takeIf { it > 0.0 } ?: rating
        val imdbScoreText = String.format(Locale.US, "%.1f", resolvedImdbScore)
        val voteLabel = imdbVoteCount?.takeIf { it > 0 }?.let { count ->
            when {
                count >= 1_000_000 -> String.format(Locale.US, "%.1fM", count / 1_000_000.0)
                count >= 1_000 -> "${count / 1_000}K"
                else -> count.toString()
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(Color(0xFF1E1E24).copy(alpha = 0.85f))
                .border(1.dp, Color(0xFFF5C518).copy(alpha = 0.5f), RoundedCornerShape(6.dp))
                .padding(horizontal = 7.dp, vertical = 3.5.dp)
        ) {
            Icon(
                painter = painterResource(dev.roxy.kryptonplayer.core.ui.R.drawable.ic_imdb_logo),
                contentDescription = "IMDb",
                tint = Color.Unspecified,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = if (voteLabel != null) "$imdbScoreText ($voteLabel)" else imdbScoreText,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
        }

        // Metascore badge when IMDb returns real Metacritic score, else Rotten Tomatoes indicator
        if (metacriticScore != null && metacriticScore > 0) {
            val metaBg = when {
                metacriticScore >= 61 -> Color(0xFF54A72A)
                metacriticScore >= 40 -> Color(0xFFE0A800)
                else -> Color(0xFFD93025)
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xFF1B1D25).copy(alpha = 0.9f))
                    .border(1.dp, metaBg.copy(alpha = 0.55f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 7.dp, vertical = 3.5.dp)
            ) {
                Box(
                    modifier = Modifier
                        .background(metaBg, RoundedCornerShape(3.dp))
                        .padding(horizontal = 5.dp, vertical = 1.dp)
                ) {
                    Text(
                        text = metacriticScore.toString(),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (metacriticScore in 40..60) Color.Black else Color.White
                    )
                }
                Text(
                    text = "Metascore",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White
                )
            }
        } else {
            val rottenScore = ((rating * 10) + 3).coerceIn(15.0, 99.0).toInt()
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xFF241518).copy(alpha = 0.85f))
                    .border(1.dp, Color(0xFFFA320A).copy(alpha = 0.5f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 7.dp, vertical = 3.5.dp)
            ) {
                Icon(
                    painter = painterResource(dev.roxy.kryptonplayer.core.ui.R.drawable.ic_rotten_tomatoes_logo),
                    contentDescription = "Rotten Tomatoes",
                    tint = Color.Unspecified,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "${rottenScore}%",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }
        }
    }
}

// Redesigned Explore Mini Nav Bar (List, Save, Like, Rate, More) with real persisted state

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TmdbActionCapsule(
    mediaId: Int,
    isTvShow: Boolean,
    movieTitle: String,
    posterPath: String? = null,
    backdropPath: String? = null,
    rating: Double = 0.0,
    year: String? = null,
    imdbId: String? = null,
    trailerKey: String? = null,
    onWatchTrailer: (() -> Unit)? = null,
    onMoreClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val haptics = LocalMochyHaptics.current

    // Initialize synchronously before collecting so frame 1 already reflects persisted state.
    remember(context.applicationContext) {
        ExploreCollectionsStore.init(context)
    }

    val snapshot by ExploreCollectionsStore.state.collectAsStateWithLifecycle()
    val savedItem = remember(mediaId, isTvShow, movieTitle, posterPath, backdropPath, rating, year) {
        SavedExploreItem(
            id = mediaId,
            isTv = isTvShow,
            title = movieTitle,
            posterPath = posterPath,
            backdropPath = backdropPath,
            rating = rating,
            year = year,
        )
    }
    val itemKey = savedItem.key
    val isWatchlist = snapshot.isInWatchlist(itemKey)
    val isFavorite = snapshot.isFavorite(itemKey)
    val isWatched = snapshot.isWatched(itemKey)
    val userRating = snapshot.ratingFor(itemKey)
    val listCount = snapshot.listsContaining(itemKey).size

    var showListSheet by remember(mediaId, isTvShow) { mutableStateOf(false) }
    var showRateSheet by remember(mediaId, isTvShow) { mutableStateOf(false) }
    var showMoreSheet by remember(mediaId, isTvShow) { mutableStateOf(false) }

    val capsuleShape = RoundedCornerShape(24.dp)
    val topSheen = remember {
        Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.09f),
                Color.Transparent,
            ),
        )
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(68.dp)
            .shadow(12.dp, capsuleShape, clip = false)
            .clip(capsuleShape)
            .background(Color(0xFF14161E).copy(alpha = 0.96f))
            .background(topSheen)
            .border(1.dp, Color.White.copy(alpha = 0.13f), capsuleShape),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // 1. Custom Lists (+)
            ExploreMiniNavItem(
                icon = if (listCount > 0) Icons.AutoMirrored.Rounded.PlaylistAddCheck else Icons.Rounded.Add,
                label = if (listCount > 0) "$listCount List${if (listCount == 1) "" else "s"}" else "List",
                active = listCount > 0,
                activeColor = Color(0xFF30D158),
                contentDesc = "Add to List",
                onClick = {
                    haptics.play(HapticCue.TAP)
                    showListSheet = true
                },
                modifier = Modifier.weight(1f),
            )

            // 2. Watchlist / Save (Bookmark)
            ExploreMiniNavItem(
                icon = if (isWatchlist) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                label = if (isWatchlist) "Saved" else "Save",
                active = isWatchlist,
                activeColor = Color(0xFFF59E0B),
                contentDesc = "Watchlist",
                onClick = {
                    val added = ExploreCollectionsStore.toggleWatchlist(context, savedItem)
                    haptics.play(if (added) HapticCue.TOGGLE_ON else HapticCue.TOGGLE_OFF)
                    Toast.makeText(
                        context,
                        if (added) "Saved to Watchlist" else "Removed from Watchlist",
                        Toast.LENGTH_SHORT,
                    ).show()
                },
                modifier = Modifier.weight(1f),
            )

            // 3. Favorite / Like (Heart)
            ExploreMiniNavItem(
                icon = if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                label = if (isFavorite) "Liked" else "Like",
                active = isFavorite,
                activeColor = Color(0xFFFF4D6D),
                contentDesc = "Favorite",
                onClick = {
                    val added = ExploreCollectionsStore.toggleFavorite(context, savedItem)
                    haptics.play(if (added) HapticCue.CONFIRM else HapticCue.TOGGLE_OFF)
                    Toast.makeText(
                        context,
                        if (added) "Added to Favorites" else "Removed from Favorites",
                        Toast.LENGTH_SHORT,
                    ).show()
                },
                modifier = Modifier.weight(1f),
            )

            // 4. Rate 1–10 (Star)
            ExploreMiniNavItem(
                icon = if (userRating != null) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                label = if (userRating != null) "$userRating/10" else "Rate",
                active = userRating != null,
                activeColor = Color(0xFFFFD60A),
                contentDesc = "Rate",
                onClick = {
                    haptics.play(HapticCue.TAP)
                    showRateSheet = true
                },
                modifier = Modifier.weight(1f),
            )

            // 5. More Actions (...) — opens right in place as a clean bottom sheet
            ExploreMiniNavItem(
                icon = Icons.Rounded.MoreHoriz,
                label = if (isWatched) "Watched" else "More",
                active = isWatched,
                activeColor = Color(0xFF60A5FA),
                showBadgeDot = isWatched,
                contentDesc = "More Options",
                onClick = {
                    haptics.play(HapticCue.TAP)
                    if (mediaId <= 0 && onMoreClick != null) {
                        onMoreClick()
                    } else {
                        showMoreSheet = true
                    }
                },
                modifier = Modifier.weight(1f),
            )
        }
    }

    if (showListSheet) {
        ExploreAddToListSheet(
            item = savedItem,
            snapshot = snapshot,
            onDismiss = { showListSheet = false },
            onToggleList = { list ->
                val added = ExploreCollectionsStore.toggleItemInList(context, list.id, savedItem)
                if (added != null) {
                    haptics.play(if (added) HapticCue.TOGGLE_ON else HapticCue.TOGGLE_OFF)
                    Toast.makeText(
                        context,
                        if (added) "Added to \"${list.name}\"" else "Removed from \"${list.name}\"",
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            },
            onCreateList = { rawName ->
                val result = ExploreCollectionsStore.createList(context, rawName, savedItem)
                if (result != null) {
                    val (created, added) = result
                    haptics.play(HapticCue.CONFIRM)
                    Toast.makeText(
                        context,
                        if (added) "Added to \"${created.name}\"" else "Already in \"${created.name}\"",
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            },
        )
    }

    if (showRateSheet) {
        ExploreRateTitleSheet(
            movieTitle = movieTitle,
            currentRating = userRating,
            onDismiss = { showRateSheet = false },
            onSelectRating = { score ->
                ExploreCollectionsStore.setRating(context, savedItem, score)
                haptics.play(if (score != null) HapticCue.CONFIRM else HapticCue.TOGGLE_OFF)
                Toast.makeText(
                    context,
                    if (score != null) "Rated $score/10" else "Rating cleared",
                    Toast.LENGTH_SHORT,
                ).show()
                showRateSheet = false
            },
        )
    }

    if (showMoreSheet) {
        ExploreMoreActionsSheet(
            item = savedItem,
            imdbId = imdbId,
            trailerKey = trailerKey,
            isWatched = isWatched,
            onDismiss = { showMoreSheet = false },
            onToggleWatched = {
                val marked = ExploreCollectionsStore.toggleWatched(context, savedItem)
                haptics.play(if (marked) HapticCue.CONFIRM else HapticCue.TOGGLE_OFF)
                Toast.makeText(
                    context,
                    if (marked) "Marked as Watched" else "Marked as Unwatched",
                    Toast.LENGTH_SHORT,
                ).show()
            },
            onWatchTrailer = onWatchTrailer,
        )
    }
}

@Composable
private fun ExploreMiniNavItem(
    icon: ImageVector,
    label: String,
    active: Boolean,
    activeColor: Color,
    contentDesc: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showBadgeDot: Boolean = false,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.90f else if (active) 1.02f else 1f,
        animationSpec = spring(dampingRatio = 0.58f, stiffness = 700f),
        label = "mini_nav_scale",
    )
    val pillBg by animateColorAsState(
        targetValue = if (active) activeColor.copy(alpha = 0.16f) else Color.Transparent,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "mini_nav_bg",
    )
    val pillBorder by animateColorAsState(
        targetValue = if (active) activeColor.copy(alpha = 0.34f) else Color.Transparent,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "mini_nav_border",
    )
    val tint by animateColorAsState(
        targetValue = if (active) activeColor else Color.White.copy(alpha = 0.86f),
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "mini_nav_tint",
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .fillMaxHeight()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(18.dp))
            .background(pillBg)
            .then(
                if (pillBorder.alpha > 0.01f) {
                    Modifier.border(0.75.dp, pillBorder, RoundedCornerShape(18.dp))
                } else {
                    Modifier
                },
            )
            .semantics {
                role = Role.Button
                selected = active
            }
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClickLabel = contentDesc,
                onClick = onClick,
            )
            .padding(horizontal = 4.dp, vertical = 4.dp),
    ) {
        Box(contentAlignment = Alignment.TopEnd) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(21.dp),
            )
            if (showBadgeDot) {
                Box(
                    modifier = Modifier
                        .offset(x = 3.dp, y = (-1).dp)
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(activeColor),
                )
            }
        }
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = label,
            fontSize = 10.5.sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
            color = if (active) activeColor else Color.White.copy(alpha = 0.72f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExploreAddToListSheet(
    item: SavedExploreItem,
    snapshot: ExploreCollectionsSnapshot,
    onDismiss: () -> Unit,
    onToggleList: (ExploreCustomList) -> Unit,
    onCreateList: (String) -> Unit,
) {
    val keyboard = LocalSoftwareKeyboardController.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var newListName by remember { mutableStateOf("") }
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
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Save to list",
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
            )
            Text(
                text = item.title,
                fontSize = 13.sp,
                color = Color(0xFF9EA2B0),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            // Create new list inline
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Box(
                    contentAlignment = Alignment.CenterStart,
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.White.copy(alpha = 0.08f))
                        .border(0.75.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(14.dp))
                        .padding(horizontal = 14.dp),
                ) {
                    if (newListName.isEmpty()) {
                        Text(
                            text = "New list name (e.g. Weekend)",
                            color = Color.White.copy(alpha = 0.42f),
                            fontSize = 13.5.sp,
                            maxLines = 1,
                        )
                    }
                    BasicTextField(
                        value = newListName,
                        onValueChange = { newListName = it.replace('\n', ' ').take(48) },
                        singleLine = true,
                        textStyle = TextStyle(color = Color.White, fontSize = 14.sp),
                        cursorBrush = SolidColor(Color(0xFF30D158)),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(
                            onDone = {
                                if (newListName.isNotBlank()) {
                                    keyboard?.hide()
                                    onCreateList(newListName)
                                    newListName = ""
                                }
                            },
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics { contentDescription = "New list name" },
                    )
                }
                val canCreate = newListName.isNotBlank()
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .height(46.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (canCreate) Color(0xFF30D158) else Color.White.copy(alpha = 0.12f))
                        .clickable(enabled = canCreate) {
                            keyboard?.hide()
                            onCreateList(newListName)
                            newListName = ""
                        }
                        .padding(horizontal = 16.dp),
                ) {
                    Text(
                        text = "Create",
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (canCreate) Color.Black else Color.White.copy(alpha = 0.45f),
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                snapshot.lists.forEach { list ->
                    val included = item.key in list.itemKeys
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (included) Color(0xFF1A2A22) else Color.White.copy(alpha = 0.06f))
                            .border(
                                0.75.dp,
                                if (included) Color(0xFF30D158).copy(alpha = 0.45f) else Color.White.copy(alpha = 0.08f),
                                RoundedCornerShape(16.dp),
                            )
                            .clickable { onToggleList(list) }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(26.dp)
                                .clip(CircleShape)
                                .background(if (included) Color(0xFF30D158) else Color.White.copy(alpha = 0.14f)),
                        ) {
                            Icon(
                                imageVector = if (included) Icons.Rounded.Check else Icons.Rounded.Add,
                                contentDescription = null,
                                tint = if (included) Color.Black else Color.White,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = list.name,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${list.itemKeys.size} title${if (list.itemKeys.size == 1) "" else "s"}",
                                fontSize = 11.5.sp,
                                color = Color(0xFF9EA2B0),
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExploreRateTitleSheet(
    movieTitle: String,
    currentRating: Int?,
    onDismiss: () -> Unit,
    onSelectRating: (Int?) -> Unit,
) {
    var selectedScore by remember(currentRating) { mutableIntStateOf(currentRating ?: 8) }
    val moodLabel = when (selectedScore) {
        1, 2 -> "Skip it"
        3, 4 -> "Meh"
        5, 6 -> "Watchable"
        7 -> "Good"
        8 -> "Great"
        9 -> "Amazing"
        else -> "Masterpiece"
    }
    val scoreColor = when {
        selectedScore >= 8 -> Color(0xFF30D158)
        selectedScore >= 5 -> Color(0xFFFFD60A)
        else -> Color(0xFFFF6961)
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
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
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = "Rate this title",
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = movieTitle,
                fontSize = 13.sp,
                color = Color(0xFF9EA2B0),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(16.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Star,
                    contentDescription = null,
                    tint = scoreColor,
                    modifier = Modifier.size(28.dp),
                )
                Text(
                    text = "$selectedScore / 10",
                    fontSize = 28.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White,
                )
                Text(
                    text = "· $moodLabel",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = scoreColor,
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
            // Two rows of 5 pills (1..5 and 6..10) for effortless thumb tapping
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(1..5, 6..10).forEach { range ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        range.forEach { score ->
                            val isSelected = selectedScore == score
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(46.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (isSelected) scoreColor else Color.White.copy(alpha = 0.08f))
                                    .clickable { selectedScore = score },
                            ) {
                                Text(
                                    text = score.toString(),
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isSelected) Color.Black else Color.White,
                                )
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(18.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (currentRating != null) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.12f))
                            .clickable { onSelectRating(null) },
                    ) {
                        Text(
                            text = "Clear",
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFFFF8A80),
                        )
                    }
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(if (currentRating != null) 2f else 1f)
                        .height(48.dp)
                        .clip(CircleShape)
                        .background(Color.White)
                        .clickable { onSelectRating(selectedScore) },
                ) {
                    Text(
                        text = "Save rating",
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.Black,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExploreMoreActionsSheet(
    item: SavedExploreItem,
    imdbId: String?,
    trailerKey: String?,
    isWatched: Boolean,
    onDismiss: () -> Unit,
    onToggleWatched: () -> Unit,
    onWatchTrailer: (() -> Unit)?,
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val tmdbUrl = if (item.id > 0) {
        if (item.isTv) "https://www.themoviedb.org/tv/${item.id}" else "https://www.themoviedb.org/movie/${item.id}"
    } else {
        null
    }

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
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = item.title,
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(bottom = 4.dp),
            )

            ExploreSheetRow(
                icon = if (isWatched) Icons.Rounded.CheckCircle else Icons.Rounded.Visibility,
                label = if (isWatched) "Watched — tap to unmark" else "Mark as Watched",
                tint = if (isWatched) Color(0xFF60A5FA) else Color.White,
                onClick = {
                    onToggleWatched()
                    onDismiss()
                },
            )

            if (!trailerKey.isNullOrBlank() && onWatchTrailer != null) {
                ExploreSheetRow(
                    icon = Icons.Filled.PlayArrow,
                    label = "Watch Trailer",
                    tint = Color.White,
                    onClick = {
                        onDismiss()
                        onWatchTrailer()
                    },
                )
            }

            if (tmdbUrl != null) {
                ExploreSheetRow(
                    icon = Icons.Rounded.Share,
                    label = "Share",
                    tint = Color.White,
                    onClick = {
                        onDismiss()
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, "${item.title}: $tmdbUrl")
                        }
                        runCatching { context.startActivity(Intent.createChooser(shareIntent, "Share")) }
                    },
                )
            }

            ExploreSheetRow(
                icon = Icons.Rounded.ContentCopy,
                label = "Copy title",
                tint = Color.White,
                onClick = {
                    onDismiss()
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    cm?.setPrimaryClip(ClipData.newPlainText("title", item.title))
                    Toast.makeText(context, "Copied \"${item.title}\"", Toast.LENGTH_SHORT).show()
                },
            )

            if (!imdbId.isNullOrBlank()) {
                ExploreSheetRow(
                    icon = Icons.Rounded.ContentCopy,
                    label = "Copy IMDb ID ($imdbId)",
                    tint = Color(0xFFF5C518),
                    onClick = {
                        onDismiss()
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        cm?.setPrimaryClip(ClipData.newPlainText("imdb_id", imdbId))
                        Toast.makeText(context, "Copied $imdbId", Toast.LENGTH_SHORT).show()
                    },
                )
            }

            if (tmdbUrl != null) {
                ExploreSheetRow(
                    icon = Icons.AutoMirrored.Rounded.OpenInNew,
                    label = "Open in TMDB",
                    tint = Color.White,
                    onClick = {
                        onDismiss()
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(tmdbUrl))) }
                    },
                )
            }

            if (!imdbId.isNullOrBlank()) {
                ExploreSheetRow(
                    icon = Icons.Rounded.Star,
                    label = "Open on IMDb",
                    tint = Color(0xFFF5C518),
                    onClick = {
                        onDismiss()
                        val url = "https://www.imdb.com/title/$imdbId/"
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                    },
                )
            }
        }
    }
}

@Composable
private fun ExploreSheetRow(
    icon: ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White.copy(alpha = 0.06f))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(20.dp),
        )
        Spacer(modifier = Modifier.width(14.dp))
        Text(
            text = label,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            color = tint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

// Comments preview card and full comments sheet

@Composable
fun TmdbCommentsPreviewCard(
    review: TmdbReview?,
    reviewCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = Color(0xFF181A22),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Comments",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "$reviewCount",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFFA0A0AB)
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = "View all comments",
                        tint = Color(0xFFA0A0AB),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            if (review != null) {
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    // Avatar Circle with initial and micro badge
                    Box(modifier = Modifier.size(34.dp)) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF8D4F28)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = review.author.take(1).uppercase(Locale.US),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(11.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFE58B24))
                                .border(1.5.dp, Color(0xFF181A22), CircleShape)
                                .align(Alignment.BottomEnd)
                        )
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = review.author,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = review.content.replace("\n", " "),
                            fontSize = 13.sp,
                            color = Color(0xFFC0C0CB),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            lineHeight = 18.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun TmdbFullCommentsDialog(
    movieTitle: String,
    reviews: List<TmdbReview>,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val avatarColors = listOf(
        Color(0xFF8D4F28),
        Color(0xFFB55D2B),
        Color(0xFF9C4124),
        Color(0xFF7A4020),
        Color(0xFF6B3E26)
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = Color(0xFF0F1015)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
            ) {
                // Top App Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(40.dp)
                            .background(Color.White.copy(alpha = 0.12f), CircleShape)
                            .border(1.dp, Color.White.copy(alpha = 0.15f), CircleShape)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    Text(
                        text = "Comments (${reviews.size})",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )

                    IconButton(
                        onClick = {
                            Toast.makeText(context, "Comment options", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier
                            .size(40.dp)
                            .background(Color.White.copy(alpha = 0.12f), CircleShape)
                            .border(1.dp, Color.White.copy(alpha = 0.15f), CircleShape)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreHoriz,
                            contentDescription = "Options",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                HorizontalDivider(color = Color.White.copy(alpha = 0.08f))

                // Scrollable reviews list
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    items(reviews) { review ->
                        val initial = review.author.take(1).uppercase(Locale.US)
                        val colorIndex = Math.abs(review.author.hashCode()) % avatarColors.size
                        val avatarColor = avatarColors[colorIndex]
                        var likesCount by remember { mutableStateOf(1) }
                        var hasLiked by remember { mutableStateOf(false) }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xFF161720))
                                .border(1.dp, Color.White.copy(alpha = 0.06f), RoundedCornerShape(12.dp))
                                .padding(14.dp)
                        ) {
                            // Header Row: Avatar, Username, Date, Menu
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                // Avatar Circle with micro badge
                                Box(modifier = Modifier.size(42.dp)) {
                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(CircleShape)
                                            .background(avatarColor),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = initial,
                                            fontSize = 17.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .size(13.dp)
                                            .clip(CircleShape)
                                            .background(Color(0xFFE58B24))
                                            .border(1.5.dp, Color(0xFF161720), CircleShape)
                                            .align(Alignment.BottomEnd)
                                    )
                                }

                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = review.author,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White
                                        )
                                        Text(
                                            text = "•",
                                            fontSize = 13.sp,
                                            color = Color(0xFF888894)
                                        )
                                        Text(
                                            text = formatReviewTimestamp(review.created_at),
                                            fontSize = 13.sp,
                                            color = Color(0xFFA0A0AB)
                                        )
                                    }
                                }

                                IconButton(
                                    onClick = {
                                        Toast.makeText(context, "Review options", Toast.LENGTH_SHORT).show()
                                    },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.MoreHoriz,
                                        contentDescription = "Review options",
                                        tint = Color(0xFFA0A0AB),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))

                            // Comment Text Body
                            Text(
                                text = review.content,
                                fontSize = 14.sp,
                                color = Color(0xFFDCDCE6),
                                lineHeight = 20.sp
                            )

                            Spacer(modifier = Modifier.height(12.dp))

                            // Action Footer Row: Heart with Count, Chat Bubble, Star Rating
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                                ) {
                                    // Like Button
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        modifier = Modifier.clickable {
                                            hasLiked = !hasLiked
                                            if (hasLiked) likesCount++ else likesCount--
                                        }
                                    ) {
                                        Icon(
                                            imageVector = if (hasLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                            contentDescription = "Like",
                                            tint = if (hasLiked) Color(0xFFEF5350) else Color(0xFFA0A0AB),
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = "$likesCount",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (hasLiked) Color(0xFFEF5350) else Color(0xFFA0A0AB)
                                        )
                                    }

                                    // Reply / Chat Bubble
                                    Icon(
                                        imageVector = Icons.Rounded.ChatBubbleOutline,
                                        contentDescription = "Replies",
                                        tint = Color(0xFFA0A0AB),
                                        modifier = Modifier.size(16.dp)
                                    )
                                }

                                // Star rating badge on right
                                val ratingVal = review.author_details?.rating?.toInt() ?: 5
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Text(
                                        text = "$ratingVal",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White
                                    )
                                    Icon(
                                        imageVector = Icons.Filled.Star,
                                        contentDescription = "Rating",
                                        tint = Color(0xFFFFD700),
                                        modifier = Modifier.size(13.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Floating nav dock preview
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 24.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        shape = RoundedCornerShape(32.dp),
                        color = Color(0xFF1E2028),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxSize(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Active Home Tab
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(Color(0xFFE58B24))
                                    .padding(horizontal = 18.dp, vertical = 8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Home,
                                    contentDescription = "Home",
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Icon(
                                imageVector = Icons.Rounded.Tv,
                                contentDescription = "TV",
                                tint = Color(0xFFA0A0AB),
                                modifier = Modifier.size(22.dp)
                            )
                            Icon(
                                imageVector = Icons.Rounded.Movie,
                                contentDescription = "Movies",
                                tint = Color(0xFFA0A0AB),
                                modifier = Modifier.size(22.dp)
                            )
                            Icon(
                                imageVector = Icons.Rounded.Person,
                                contentDescription = "Profile",
                                tint = Color(0xFFA0A0AB),
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

// Information section

@Composable
fun TmdbInformationSection(
    runtime: Int,
    status: String?,
    originalLanguage: String?,
    originalTitle: String?,
    budget: Long,
    revenue: Long,
    countries: List<TmdbCountry>,
    companies: List<TmdbCompany>,
    genres: List<String>,
    modifier: Modifier = Modifier,
    networks: List<TmdbCompany> = emptyList(),
    alternativeTitles: List<String> = emptyList(),
    watchProviders: Map<String, TmdbWatchProviderCountry>? = null
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = "Information",
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White
        )

        Spacer(modifier = Modifier.height(14.dp))

        // Genres Chips
        Text(
            text = "Genres",
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color(0xFFA0A0AB)
        )
        Spacer(modifier = Modifier.height(6.dp))
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            items(genres) { genre ->
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = Color(0xFF1E2028),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f))
                ) {
                    Text(
                        text = genre,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        // 2-column key-value grid
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            // Row 1: Runtime | Status
            Row(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Runtime", fontSize = 13.sp, color = Color(0xFFA0A0AB))
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = formatRuntimeMinutes(runtime).ifBlank { "N/A" },
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("Status", fontSize = 13.sp, color = Color(0xFFA0A0AB))
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = status ?: "Released",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
            }

            // Row 2: Original Language | Budget
            Row(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Original Language", fontSize = 13.sp, color = Color(0xFFA0A0AB))
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = languageCodeToDisplayName(originalLanguage),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("Budget", fontSize = 13.sp, color = Color(0xFFA0A0AB))
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = formatCurrencyValue(budget),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
            }

            // Row 3: Revenue
            if (revenue > 0L) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text("Revenue", fontSize = 13.sp, color = Color(0xFFA0A0AB))
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = formatCurrencyValue(revenue),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
            }

            // Row 4: Original Title
            if (!originalTitle.isNullOrBlank()) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text("Original Title", fontSize = 13.sp, color = Color(0xFFA0A0AB))
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = originalTitle,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
            }

            // Row 5: Country with Native Flag
            val firstCountry = countries.firstOrNull()
            if (firstCountry != null) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text("Country", fontSize = 13.sp, color = Color(0xFFA0A0AB))
                    Spacer(modifier = Modifier.height(4.dp))
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = Color(0xFF1E2028),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f))
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(countryCodeToEmoji(firstCountry.iso_3166_1), fontSize = 16.sp)
                            Text(firstCountry.name, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                        }
                    }
                }
            }

            // Row 6: Studios & Production Companies (with official logos)
            val companyList = companies.filter { it.name.isNotBlank() }
            if (companyList.isNotEmpty()) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Movie,
                            contentDescription = null,
                            tint = Color(0xFF01D277),
                            modifier = Modifier.size(15.dp)
                        )
                        Text("Studios & Production", fontSize = 13.sp, color = Color(0xFFA0A0AB), fontWeight = FontWeight.SemiBold)
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(companyList) { comp ->
                            if (!comp.logo_path.isNullOrBlank()) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = Color.White.copy(alpha = 0.95f),
                                    modifier = Modifier.height(42.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    ) {
                                        AsyncImage(
                                            model = NetworkConfig.tmdbImageUrl("w185", comp.logo_path.orEmpty()),
                                            contentDescription = comp.name,
                                            modifier = Modifier.height(26.dp).widthIn(max = 80.dp),
                                            contentScale = ContentScale.Fit
                                        )
                                        Text(
                                            text = comp.name,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.Black
                                        )
                                    }
                                }
                            } else {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = Color(0xFF1E2028),
                                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
                                    modifier = Modifier.height(42.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                    ) {
                                        Text(
                                            text = comp.name,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = Color.White
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Row 7: TV Networks (with official logos)
            val networkList = networks.filter { it.name.isNotBlank() }
            if (networkList.isNotEmpty()) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Tv,
                            contentDescription = null,
                            tint = Color(0xFF01D277),
                            modifier = Modifier.size(15.dp)
                        )
                        Text("Networks", fontSize = 13.sp, color = Color(0xFFA0A0AB), fontWeight = FontWeight.SemiBold)
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(networkList) { net ->
                            if (!net.logo_path.isNullOrBlank()) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = Color.White.copy(alpha = 0.95f),
                                    modifier = Modifier.height(40.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    ) {
                                        AsyncImage(
                                            model = NetworkConfig.tmdbImageUrl("w185", net.logo_path.orEmpty()),
                                            contentDescription = net.name,
                                            modifier = Modifier.height(24.dp).widthIn(max = 80.dp),
                                            contentScale = ContentScale.Fit
                                        )
                                        Text(
                                            text = net.name,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.Black
                                        )
                                    }
                                }
                            } else {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = Color(0xFF1E2028),
                                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
                                    modifier = Modifier.height(40.dp)
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier.padding(horizontal = 12.dp)
                                    ) {
                                        Text(
                                            text = net.name,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Row 8: Streaming Platforms / Watch Providers
            if (watchProviders != null) {
                val currentCountryProviders = watchProviders[Locale.getDefault().country]
                    ?: watchProviders["IN"]
                    ?: watchProviders["US"]
                    ?: watchProviders.values.firstOrNull()

                val streamingProviders = ((currentCountryProviders?.flatrate ?: emptyList()) + (currentCountryProviders?.rent ?: emptyList()) + (currentCountryProviders?.buy ?: emptyList()))
                    .distinctBy { it.provider_id }

                if (streamingProviders.isNotEmpty()) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayCircle,
                                contentDescription = null,
                                tint = Color(0xFF01D277),
                                modifier = Modifier.size(15.dp)
                            )
                            Text("Streaming On", fontSize = 13.sp, color = Color(0xFFA0A0AB), fontWeight = FontWeight.SemiBold)
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            items(streamingProviders) { provider ->
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier.width(62.dp)
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = Color(0xFF1E2028),
                                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)),
                                        modifier = Modifier.size(46.dp)
                                    ) {
                                        AsyncImage(
                                            model = NetworkConfig.tmdbImageUrl("w92", provider.logo_path),
                                            contentDescription = provider.provider_name,
                                            modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(10.dp)),
                                            contentScale = ContentScale.Crop
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = provider.provider_name,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = Color.White.copy(alpha = 0.85f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Row 9: Other Titles (Also Known As)
            val altTitles = alternativeTitles.filter { it.isNotBlank() && it != originalTitle }.distinct()
            if (altTitles.isNotEmpty()) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Language,
                            contentDescription = null,
                            tint = Color(0xFF01D277),
                            modifier = Modifier.size(15.dp)
                        )
                        Text("Other Titles (Also Known As)", fontSize = 13.sp, color = Color(0xFFA0A0AB), fontWeight = FontWeight.SemiBold)
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(altTitles.take(12)) { alt ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = Color(0xFF1E2028),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f))
                            ) {
                                Text(
                                    text = alt,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = Color.White.copy(alpha = 0.9f),
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Row 10: Releases (Flag + Country)
            if (firstCountry != null) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text("Releases", fontSize = 13.sp, color = Color(0xFFA0A0AB))
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = Color(0xFF1E2028),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f))
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text(countryCodeToEmoji(firstCountry.iso_3166_1), fontSize = 16.sp)
                                Text(firstCountry.name, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                            }
                        }
                    }
                }
            }
        }
    }
}

// Cast and crew section

@Composable
fun TmdbCastAndCrewSection(
    cast: List<CastMemberData>,
    crew: List<TmdbCrewMember>,
    director: String?,
    onActorClick: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = "Cast & Crew",
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White
        )

        Spacer(modifier = Modifier.height(14.dp))

        // Top Billed Cast: Larger Circular Avatars
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            items(cast.take(15)) { actor ->
                val profileUrl = actor.profilePath?.let { dev.roxy.kryptonplayer.core.data.network.NetworkConfig.tmdbImageUrl("w342", it) }
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .width(128.dp)
                        .clickable { onActorClick(actor.id) }
                ) {
                    // Circular Avatar
                    Surface(
                        onClick = { onActorClick(actor.id) },
                        shape = CircleShape,
                        color = Color(0xFF1E2028),
                        border = BorderStroke(1.5.dp, Color(0xFF00D6FF).copy(alpha = 0.35f)),
                        shadowElevation = 6.dp,
                        modifier = Modifier.size(116.dp)
                    ) {
                        if (profileUrl != null) {
                            AsyncImage(
                                model = profileUrl,
                                contentDescription = actor.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = actor.name.take(2).uppercase(Locale.US),
                                    fontSize = 28.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Text(
                        text = actor.name,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )

                    if (!actor.character.isNullOrBlank()) {
                        Text(
                            text = actor.character,
                            fontSize = 12.5.sp,
                            color = Color(0xFFA0A0AB),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        // Featured Crew > (2-Column Grid)
        val featuredCrew = crew.filter {
            val job = it.job?.lowercase(Locale.US) ?: ""
            job.contains("director") || job.contains("producer") || job.contains("screenplay") || job.contains("stunt") || job.contains("writer")
        }.distinctBy { it.name to it.job }.take(8)

        if (featuredCrew.isNotEmpty() || !director.isNullOrBlank()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Featured crew",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = Color(0xFFA0A0AB),
                    modifier = Modifier.size(20.dp)
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            val displayCrew = if (featuredCrew.isNotEmpty()) featuredCrew else listOfNotNull(
                director?.let { TmdbCrewMember(id = 0, name = it, job = "Director", department = "Directing", profile_path = null) }
            )

            val chunked = displayCrew.chunked(2)
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                chunked.forEach { rowCrew ->
                    Row(modifier = Modifier.fillMaxWidth()) {
                        rowCrew.forEach { member ->
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = member.name,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = member.job ?: "Crew",
                                    fontSize = 13.sp,
                                    color = Color(0xFFA0A0AB)
                                )
                            }
                        }
                        if (rowCrew.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

// Media section and community lists

@Composable
fun TmdbMediaSection(
    postersCount: Int,
    backdropsCount: Int,
    posterUrl: String?,
    backdropUrl: String?,
    onMediaClick: () -> Unit = {},
    onPostersClick: () -> Unit = onMediaClick,
    onBackdropsClick: () -> Unit = onMediaClick,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = "Media",
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White
        )

        Spacer(modifier = Modifier.height(14.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Posters Card (Clickable to explore official posters)
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Color(0xFF1E2028),
                border = BorderStroke(1.dp, Color(0xFFFF3366).copy(alpha = 0.35f)),
                modifier = Modifier
                    .weight(1f)
                    .height(130.dp)
                    .clickable(onClick = onPostersClick)
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    if (posterUrl != null) {
                        AsyncImage(
                            model = posterUrl,
                            contentDescription = "Posters",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color.Transparent, Color.Black.copy(alpha = 0.75f))
                                )
                            )
                    )
                    // Pill count badge at bottom left
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(10.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.Black.copy(alpha = 0.75f))
                            .border(1.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(12.dp))
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = "$postersCount Posters",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                }
            }

            // Backdrops Card (Clickable to explore backdrops)
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Color(0xFF1E2028),
                border = BorderStroke(1.dp, Color(0xFF00D6FF).copy(alpha = 0.35f)),
                modifier = Modifier
                    .weight(1f)
                    .height(130.dp)
                    .clickable(onClick = onBackdropsClick)
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    if (backdropUrl != null) {
                        AsyncImage(
                            model = backdropUrl,
                            contentDescription = "Backdrops",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color.Transparent, Color.Black.copy(alpha = 0.75f))
                                )
                            )
                    )
                    // Pill count badge at bottom left
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(10.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.Black.copy(alpha = 0.75f))
                            .border(1.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(12.dp))
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = "$backdropsCount Backdrops",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun TmdbCommunityListsSection(
    posterUrl: String?,
    backdropUrl: String?,
    modifier: Modifier = Modifier
) {
    val sampleLists = listOf(
        CommunityListSample("Hollywood Films", "Abhijith Shetty", 9, 1804),
        CommunityListSample("thriller sci-fi...", "Asaliah", 5, 42),
        CommunityListSample("Mind Bending Masterpieces", "CinephileX", 14, 210)
    )

    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = "Community lists",
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White
        )

        Spacer(modifier = Modifier.height(14.dp))

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            items(sampleLists) { item ->
                Column(modifier = Modifier.width(170.dp)) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color(0xFF1E2028),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(115.dp)
                    ) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            if (posterUrl != null) {
                                AsyncImage(
                                    model = posterUrl,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color.Black.copy(alpha = 0.45f))
                            )
                            // Likes and items count badges at bottom
                            Row(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .padding(8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Favorite,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Text("${item.likes}", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White)
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Movie,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Text("${item.itemsCount}", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White)
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    Text(
                        text = item.title,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = item.author,
                        fontSize = 12.sp,
                        color = Color(0xFFA0A0AB),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

data class CommunityListSample(
    val title: String,
    val author: String,
    val likes: Int,
    val itemsCount: Int
)

// Related and recommended horizontal carousels

@Composable
fun TmdbExploreItemsCarousel(
    title: String,
    items: List<ExploreItem>,
    onItemClick: (Int, Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    if (items.isEmpty()) return

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = Color(0xFFA0A0AB),
                modifier = Modifier.size(22.dp)
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            items(items) { item ->
                val (id, itemTitle, posterPath, rating, isTv) = when (item) {
                    is ExploreItem.MovieItem -> Quintuple(item.id, item.title, item.posterPath, item.rating, false)
                    is ExploreItem.TvShowItem -> Quintuple(item.id, item.name, item.posterPath, item.rating, true)
                    else -> Quintuple(0, "", null, 0.0, false)
                }
                val posterUrl = posterPath?.let { dev.roxy.kryptonplayer.core.data.network.NetworkConfig.tmdbImageUrl("w342", it) }

                Column(
                    modifier = Modifier
                        .width(120.dp)
                        .clickable { onItemClick(id, isTv) }
                ) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color(0xFF1E2028),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)),
                        shadowElevation = 6.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(175.dp)
                    ) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            if (posterUrl != null) {
                                AsyncImage(
                                    model = posterUrl,
                                    contentDescription = itemTitle,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Box(
                                    modifier = Modifier.fillMaxSize(),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = itemTitle,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.padding(6.dp)
                                    )
                                }
                            }

                            // Score Badge at Top-Right
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(6.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color.Black.copy(alpha = 0.78f))
                                    .border(1.dp, Color.White.copy(alpha = 0.15f), RoundedCornerShape(6.dp))
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = String.format(Locale.US, "%.1f", rating),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    Text(
                        text = itemTitle,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

private data class Quintuple<A, B, C, D, E>(
    val first: A,
    val second: B,
    val third: C,
    val fourth: D,
    val fifth: E
)

// In-app trailer video player

@Composable
fun TmdbInAppTrailerPlayerDialog(
    trailerKey: String,
    title: String,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = false
        )
    ) {
        val context = LocalContext.current
        var webViewRef by remember { mutableStateOf<WebView?>(null) }

        DisposableEffect(Unit) {
            onDispose {
                webViewRef?.apply {
                    loadUrl("about:blank")
                    stopLoading()
                    destroy()
                }
            }
        }

        Surface(
            modifier = Modifier.fillMaxSize(),
            color = Color.Black
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                // Top Header Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        IconButton(onClick = onDismiss) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Close Trailer",
                                tint = Color.White
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Column {
                            Text(
                                text = title,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Official Trailer",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFFE50914) // Netflix Red
                            )
                        }
                    }

                    // External YouTube fallback button
                    IconButton(
                        onClick = {
                            val intent = Intent(
                                Intent.ACTION_VIEW,
                                Uri.parse("https://www.youtube.com/watch?v=$trailerKey")
                            )
                            context.startActivity(intent)
                        }
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                            contentDescription = "Open in YouTube",
                            tint = Color.White.copy(alpha = 0.7f),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                // In-App Video Player Frame
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    AndroidView(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 9f)
                            .background(Color.Black),
                        factory = { ctx ->
                            WebView(ctx).apply {
                                layoutParams = ViewGroup.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT
                                )
                                setBackgroundColor(android.graphics.Color.BLACK)
                                settings.javaScriptEnabled = true
                                settings.domStorageEnabled = true
                                settings.mediaPlaybackRequiresUserGesture = false
                                settings.loadWithOverviewMode = true
                                settings.useWideViewPort = true
                                webChromeClient = WebChromeClient()
                                webViewClient = WebViewClient()

                                val embedHtml = """
                                    <!DOCTYPE html>
                                    <html>
                                    <head>
                                        <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no">
                                        <style>
                                            * { margin: 0; padding: 0; box-sizing: border-box; background-color: #000; }
                                            html, body { width: 100%; height: 100%; overflow: hidden; display: flex; align-items: center; justify-content: center; }
                                            iframe { width: 100%; height: 100%; border: none; }
                                        </style>
                                    </head>
                                    <body>
                                        <iframe 
                                            src="https://www.youtube-nocookie.com/embed/$trailerKey?autoplay=1&playsinline=1&rel=0&modestbranding=1&controls=1" 
                                            allow="accelerometer; autoplay; clipboard-write; encrypted-media; gyroscope; picture-in-picture; web-share" 
                                            allowfullscreen>
                                        </iframe>
                                    </body>
                                    </html>
                                """.trimIndent()

                                loadDataWithBaseURL("https://www.youtube-nocookie.com", embedHtml, "text/html", "UTF-8", null)
                                webViewRef = this
                            }
                        }
                    )
                }
            }
        }
    }
}
