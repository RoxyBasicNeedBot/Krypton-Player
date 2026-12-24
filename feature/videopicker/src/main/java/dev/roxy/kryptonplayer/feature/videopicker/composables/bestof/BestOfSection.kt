package dev.roxy.kryptonplayer.feature.videopicker.composables.bestof

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import dev.roxy.kryptonplayer.core.data.network.NetworkConfig
import dev.roxy.kryptonplayer.core.data.network.models.BestOfCardEnrichment
import dev.roxy.kryptonplayer.core.ui.components.MochiTokens
import dev.roxy.kryptonplayer.core.ui.components.shimmer
import dev.roxy.kryptonplayer.core.ui.theme.JioHotstarFontFamily
import dev.roxy.kryptonplayer.feature.videopicker.composables.highlights.HighlightIcons
import dev.roxy.kryptonplayer.feature.videopicker.screens.mediapicker.BestOfCategory
import dev.roxy.kryptonplayer.feature.videopicker.screens.mediapicker.BestOfStarUi
import dev.roxy.kryptonplayer.feature.videopicker.screens.mediapicker.ExploreItem
import java.util.Locale

private val TMDB_GENRE_MAP = mapOf(
    28 to "Action",
    12 to "Adventure",
    16 to "Animation",
    35 to "Comedy",
    80 to "Crime",
    99 to "Documentary",
    18 to "Drama",
    10751 to "Family",
    14 to "Fantasy",
    36 to "History",
    27 to "Horror",
    10402 to "Music",
    9648 to "Mystery",
    10749 to "Romance",
    878 to "Sci-Fi",
    10770 to "TV Movie",
    53 to "Thriller",
    10752 to "War",
    37 to "Western",
    10759 to "Action & Adventure",
    10762 to "Kids",
    10763 to "News",
    10764 to "Reality",
    10765 to "Sci-Fi & Fantasy",
    10766 to "Soap",
    10767 to "Talk",
    10768 to "War & Politics",
)

private fun resolveGenreLabels(genreIds: List<Int>): List<String> {
    if (genreIds.isEmpty()) return emptyList()
    return genreIds.mapNotNull { TMDB_GENRE_MAP[it] }.distinct().take(3)
}

private fun formatCompactVotes(count: Int): String {
    return when {
        count >= 1_000_000 -> String.format(Locale.US, "%.1fM", count / 1_000_000f).replace(".0M", "M")
        count >= 1_000 -> "${count / 1_000}K"
        count > 0 -> count.toString()
        else -> ""
    }
}

/**
 * IMDb Best Of–inspired ranked discovery experience styled authentically in Krypton's
 * Telegram Cloud & Highlights monochrome obsidian glass aesthetic (`MochiTokens`).
 * Features a composite Home overview hub, Geo-IP regional categories, and live TMDB cards
 * enriched with Streaming platforms, Tags, Certifications, and Featuring cast strips.
 */
@Composable
fun BestOfSection(
    selectedCategory: BestOfCategory,
    countryName: String,
    regionalAdjective: String,
    seriesItems: List<ExploreItem.TvShowItem>,
    movieItems: List<ExploreItem.MovieItem>,
    starItems: List<BestOfStarUi>,
    regionalMovieItems: List<ExploreItem.MovieItem>,
    regionalSeriesItems: List<ExploreItem.TvShowItem>,
    enrichments: Map<String, BestOfCardEnrichment>,
    isRefreshing: Boolean,
    onSelectCategory: (BestOfCategory) -> Unit,
    onEnsureCardEnriched: (Int, Boolean) -> Unit,
    onRefresh: () -> Unit,
    onMediaClick: (Int, Boolean) -> Unit,
    onActorClick: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val rotationTransition = rememberInfiniteTransition(label = "best_of_refresh")
    val refreshSpin by rotationTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 850, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "best_of_refresh_spin",
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(Color(0xFF07080A))
            .padding(vertical = 8.dp),
    ) {
        // 1. Monochrome Obsidian Hero Header Card + Geo-IP Region Badge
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
                                .background(Color.White.copy(alpha = 0.09f))
                                .border(0.75.dp, Color.White.copy(alpha = 0.16f), CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = HighlightIcons.BestOfTrophyFilled,
                                contentDescription = null,
                                tint = Color(0xFFF5C518),
                                modifier = Modifier.size(16.dp),
                            )
                        }

                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = Color.White.copy(alpha = 0.07f),
                            border = BorderStroke(0.6.dp, Color.White.copy(alpha = 0.14f)),
                        ) {
                            Text(
                                text = "BEST OF • LIVE TMDB",
                                fontFamily = JioHotstarFontFamily,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.7.sp,
                                color = Color.White.copy(alpha = 0.92f),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }

                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = Color(0xFFFF8A6C).copy(alpha = 0.14f),
                            border = BorderStroke(0.6.dp, Color(0xFFFF8A6C).copy(alpha = 0.35f)),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Public,
                                    contentDescription = null,
                                    tint = Color(0xFFFF8A6C),
                                    modifier = Modifier.size(12.dp),
                                )
                                Text(
                                    text = countryName.ifBlank { "Global" },
                                    fontFamily = JioHotstarFontFamily,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFFFFB09C),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.07f))
                            .border(0.7.dp, Color.White.copy(alpha = 0.14f), CircleShape)
                            .clickable(enabled = !isRefreshing) { onRefresh() },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Refresh Best Of charts",
                            tint = Color.White,
                            modifier = Modifier
                                .size(17.dp)
                                .graphicsLayer {
                                    rotationZ = if (isRefreshing) refreshSpin else 0f
                                },
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = if (selectedCategory == BestOfCategory.HOME) {
                        "Best Of • Top Charts"
                    } else {
                        selectedCategory.resolveTabLabel(regionalAdjective)
                    },
                    fontFamily = JioHotstarFontFamily,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.3).sp,
                    color = Color.White,
                )

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = selectedCategory.resolveSubtitle(countryName, regionalAdjective),
                    fontFamily = JioHotstarFontFamily,
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp,
                    color = MochiTokens.SubtleText,
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // 2. Sticky 6-Tab Bar (Home | Movies | Series | Stars | Regional Movies | Regional Series)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            BestOfCategory.entries.forEach { category ->
                val isSelected = selectedCategory == category
                FilterChip(
                    selected = isSelected,
                    onClick = { onSelectCategory(category) },
                    label = {
                        Text(
                            text = category.resolveTabLabel(regionalAdjective),
                            fontFamily = JioHotstarFontFamily,
                            fontSize = 12.5.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        )
                    },
                    shape = RoundedCornerShape(999.dp),
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = Color.White,
                        selectedLabelColor = Color(0xFF07080A),
                        containerColor = MochiTokens.CardSurface,
                        labelColor = Color.White.copy(alpha = 0.88f),
                    ),
                    border = if (!isSelected) {
                        BorderStroke(0.65.dp, MochiTokens.HairlineBorder)
                    } else null,
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // 3. Content Area per Tab
        AnimatedContent(
            targetState = selectedCategory,
            transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
            label = "BestOfCategorySwitch",
        ) { activeTab ->
            when (activeTab) {
                BestOfCategory.HOME -> {
                    BestOfHomeOverview(
                        regionalAdjective = regionalAdjective,
                        movieItems = movieItems,
                        seriesItems = seriesItems,
                        starItems = starItems,
                        regionalMovieItems = regionalMovieItems,
                        regionalSeriesItems = regionalSeriesItems,
                        isLoading = isRefreshing && movieItems.isEmpty() && seriesItems.isEmpty(),
                        onNavigateTab = onSelectCategory,
                        onMediaClick = onMediaClick,
                        onActorClick = onActorClick,
                    )
                }

                BestOfCategory.MOVIES -> {
                    BestOfTitleList(
                        items = movieItems.map { item ->
                            BestOfMediaUi(
                                id = item.id,
                                isTvShow = false,
                                title = item.title,
                                posterPath = item.posterPath,
                                backdropPath = item.backdropPath,
                                rating = item.rating,
                                voteCount = item.voteCount,
                                releaseDate = item.releaseDate,
                                overview = item.overview,
                                genreIds = item.genreIds,
                                badgePrefix = activeTab.resolveBadgePrefix(regionalAdjective),
                                formatTag = "Movie",
                            )
                        },
                        enrichments = enrichments,
                        isLoading = isRefreshing && movieItems.isEmpty(),
                        onEnsureEnriched = onEnsureCardEnriched,
                        onItemClick = onMediaClick,
                        onActorClick = onActorClick,
                    )
                }

                BestOfCategory.SERIES -> {
                    BestOfTitleList(
                        items = seriesItems.map { item ->
                            BestOfMediaUi(
                                id = item.id,
                                isTvShow = true,
                                title = item.name,
                                posterPath = item.posterPath,
                                backdropPath = item.backdropPath,
                                rating = item.rating,
                                voteCount = item.voteCount,
                                releaseDate = item.firstAirDate,
                                overview = item.overview,
                                genreIds = item.genreIds,
                                badgePrefix = activeTab.resolveBadgePrefix(regionalAdjective),
                                formatTag = "TV Series",
                            )
                        },
                        enrichments = enrichments,
                        isLoading = isRefreshing && seriesItems.isEmpty(),
                        onEnsureEnriched = onEnsureCardEnriched,
                        onItemClick = onMediaClick,
                        onActorClick = onActorClick,
                    )
                }

                BestOfCategory.STARS -> {
                    BestOfStarsGrid(
                        stars = starItems,
                        isLoading = isRefreshing && starItems.isEmpty(),
                        onActorClick = onActorClick,
                    )
                }

                BestOfCategory.REGIONAL_MOVIES -> {
                    BestOfTitleList(
                        items = regionalMovieItems.map { item ->
                            BestOfMediaUi(
                                id = item.id,
                                isTvShow = false,
                                title = item.title,
                                posterPath = item.posterPath,
                                backdropPath = item.backdropPath,
                                rating = item.rating,
                                voteCount = item.voteCount,
                                releaseDate = item.releaseDate,
                                overview = item.overview,
                                genreIds = item.genreIds,
                                badgePrefix = activeTab.resolveBadgePrefix(regionalAdjective),
                                formatTag = "$regionalAdjective Movie",
                            )
                        },
                        enrichments = enrichments,
                        isLoading = isRefreshing && regionalMovieItems.isEmpty(),
                        onEnsureEnriched = onEnsureCardEnriched,
                        onItemClick = onMediaClick,
                        onActorClick = onActorClick,
                    )
                }

                BestOfCategory.REGIONAL_SERIES -> {
                    BestOfTitleList(
                        items = regionalSeriesItems.map { item ->
                            BestOfMediaUi(
                                id = item.id,
                                isTvShow = true,
                                title = item.name,
                                posterPath = item.posterPath,
                                backdropPath = item.backdropPath,
                                rating = item.rating,
                                voteCount = item.voteCount,
                                releaseDate = item.firstAirDate,
                                overview = item.overview,
                                genreIds = item.genreIds,
                                badgePrefix = activeTab.resolveBadgePrefix(regionalAdjective),
                                formatTag = "$regionalAdjective Series",
                            )
                        },
                        enrichments = enrichments,
                        isLoading = isRefreshing && regionalSeriesItems.isEmpty(),
                        onEnsureEnriched = onEnsureCardEnriched,
                        onItemClick = onMediaClick,
                        onActorClick = onActorClick,
                    )
                }
            }
        }
    }
}

/**
 * Home Overview matching IMDb Best Of's landing hub: composite multi-panel collage cards
 * for every global & IP-regional category, plus a Featured Spotlights backdrop carousel.
 */
@Composable
private fun BestOfHomeOverview(
    regionalAdjective: String,
    movieItems: List<ExploreItem.MovieItem>,
    seriesItems: List<ExploreItem.TvShowItem>,
    starItems: List<BestOfStarUi>,
    regionalMovieItems: List<ExploreItem.MovieItem>,
    regionalSeriesItems: List<ExploreItem.TvShowItem>,
    isLoading: Boolean,
    onNavigateTab: (BestOfCategory) -> Unit,
    onMediaClick: (Int, Boolean) -> Unit,
    onActorClick: (Int) -> Unit,
) {
    if (isLoading) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            repeat(3) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(210.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .shimmer(),
                )
            }
        }
        return
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // 1. Most Popular Movies Entry Collage Card
        BestOfCollageEntryCard(
            title = "Most Popular Movies",
            description = "Trending cinema hits and breakout blockbusters fans couldn't stop watching.",
            ctaLabel = "See the list",
            badgeLabel = "List • ${movieItems.size.coerceAtLeast(20)} Movies",
            posterUrls = movieItems.mapNotNull { it.posterPath?.let { p -> NetworkConfig.tmdbImageUrl("w342", p) } }.take(3),
            accentColor = Color(0xFFF5C518),
            onClick = { onNavigateTab(BestOfCategory.MOVIES) },
        )

        // 2. Most Popular Series Entry Collage Card
        BestOfCollageEntryCard(
            title = "Most Popular Series",
            description = "Top shows with new episodes, active seasons, and peak viewer buzz right now.",
            ctaLabel = "See the list",
            badgeLabel = "List • ${seriesItems.size.coerceAtLeast(20)} Series",
            posterUrls = seriesItems.mapNotNull { it.posterPath?.let { p -> NetworkConfig.tmdbImageUrl("w342", p) } }.take(3),
            accentColor = Color(0xFFF5C518),
            onClick = { onNavigateTab(BestOfCategory.SERIES) },
        )

        // 3. Most Popular Stars Entry Collage Card (2-portrait split)
        BestOfCollageEntryCard(
            title = "Most Popular Stars",
            description = "Discover the actors, actresses & breakout talent topping daily charts worldwide.",
            ctaLabel = "See the stars",
            badgeLabel = "Stars • ${starItems.size.coerceAtLeast(20)} Profiles",
            posterUrls = starItems.mapNotNull { it.profilePath?.let { p -> NetworkConfig.tmdbImageUrl("w500", p) } }.take(2),
            accentColor = Color(0xFFFF8A6C),
            onClick = { onNavigateTab(BestOfCategory.STARS) },
        )

        // 4. Spotlight Trending Showcase Rail (opens straight to trailer & full details)
        val spotlightItems = remember(seriesItems, movieItems) {
            val paired = mutableListOf<Triple<Int, Boolean, String>>()
            val backdrops = mutableListOf<Pair<String, String>>()
            movieItems.take(3).forEach { m ->
                val bg = m.backdropPath?.let { NetworkConfig.tmdbImageUrl("w780", it) }
                    ?: m.posterPath?.let { NetworkConfig.tmdbImageUrl("w500", it) }
                    ?: return@forEach
                paired.add(Triple(m.id, false, m.title))
                backdrops.add(bg to "MOVIE • ★ ${String.format(Locale.US, "%.1f", m.rating)}")
            }
            seriesItems.take(3).forEach { s ->
                val bg = s.backdropPath?.let { NetworkConfig.tmdbImageUrl("w780", it) }
                    ?: s.posterPath?.let { NetworkConfig.tmdbImageUrl("w500", it) }
                    ?: return@forEach
                paired.add(Triple(s.id, true, s.name))
                backdrops.add(bg to "SERIES • ★ ${String.format(Locale.US, "%.1f", s.rating)}")
            }
            paired.zip(backdrops)
        }
        if (spotlightItems.isNotEmpty()) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .width(4.dp)
                            .height(20.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(Color(0xFFF5C518)),
                    )
                    Text(
                        text = "Trending Videos & Spotlights",
                        fontFamily = JioHotstarFontFamily,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                    )
                }

                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                ) {
                    items(spotlightItems) { (meta, mediaInfo) ->
                        val (id, isTv, title) = meta
                        val (imgUrl, tag) = mediaInfo
                        Surface(
                            onClick = { onMediaClick(id, isTv) },
                            modifier = Modifier.width(240.dp),
                            shape = RoundedCornerShape(16.dp),
                            color = MochiTokens.CardSurface,
                            border = BorderStroke(0.75.dp, MochiTokens.HairlineBorder),
                        ) {
                            Column {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(16f / 9f)
                                        .background(MochiTokens.ElevatedSurface),
                                ) {
                                    AsyncImage(
                                        model = imgUrl,
                                        contentDescription = title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(
                                                Brush.verticalGradient(
                                                    0.4f to Color.Transparent,
                                                    1.0f to Color.Black.copy(alpha = 0.72f),
                                                )
                                            ),
                                    )
                                    Row(
                                        modifier = Modifier
                                            .align(Alignment.BottomStart)
                                            .padding(10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(26.dp)
                                                .clip(CircleShape)
                                                .background(Color.Black.copy(alpha = 0.7f))
                                                .border(0.8.dp, Color.White.copy(alpha = 0.5f), CircleShape),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.PlayArrow,
                                                contentDescription = null,
                                                tint = Color.White,
                                                modifier = Modifier.size(16.dp),
                                            )
                                        }
                                        Text(
                                            text = tag,
                                            fontFamily = JioHotstarFontFamily,
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White,
                                        )
                                    }
                                }
                                Text(
                                    text = title,
                                    fontFamily = JioHotstarFontFamily,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        // 5. Geo-IP Adapted Regional Movies Card
        if (regionalMovieItems.isNotEmpty()) {
            BestOfCollageEntryCard(
                title = "Top $regionalAdjective Movies",
                description = "Popular theatrical releases & streaming hits selected for your region.",
                ctaLabel = "See the list",
                badgeLabel = "$regionalAdjective • ${regionalMovieItems.size} Films",
                posterUrls = regionalMovieItems.mapNotNull { it.posterPath?.let { p -> NetworkConfig.tmdbImageUrl("w342", p) } }.take(3),
                accentColor = Color(0xFFFF8A6C),
                onClick = { onNavigateTab(BestOfCategory.REGIONAL_MOVIES) },
            )
        }

        // 6. Geo-IP Adapted Regional Series Card
        if (regionalSeriesItems.isNotEmpty()) {
            BestOfCollageEntryCard(
                title = "Top $regionalAdjective Series",
                description = "Most-watched regional web series and standout seasons tailored by location.",
                ctaLabel = "See the list",
                badgeLabel = "$regionalAdjective • ${regionalSeriesItems.size} Series",
                posterUrls = regionalSeriesItems.mapNotNull { it.posterPath?.let { p -> NetworkConfig.tmdbImageUrl("w342", p) } }.take(3),
                accentColor = Color(0xFF7DD3FC),
                onClick = { onNavigateTab(BestOfCategory.REGIONAL_SERIES) },
            )
        }

        // 7. Quick Breakout Stars Preview Strip
        if (starItems.isNotEmpty()) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onNavigateTab(BestOfCategory.STARS) }
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Breakout Stars Right Now",
                        fontFamily = JioHotstarFontFamily,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                    )
                    Text(
                        text = "See all →",
                        fontFamily = JioHotstarFontFamily,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFFFF8A6C),
                    )
                }

                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                ) {
                    items(starItems.take(8)) { star ->
                        Box(modifier = Modifier.width(128.dp)) {
                            BestOfStarCard(
                                rank = starItems.indexOf(star) + 1,
                                star = star,
                                onClick = { onActorClick(star.id) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BestOfCollageEntryCard(
    title: String,
    description: String,
    ctaLabel: String,
    badgeLabel: String,
    posterUrls: List<String>,
    accentColor: Color,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        shape = RoundedCornerShape(20.dp),
        color = MochiTokens.CardSurface,
        border = BorderStroke(0.8.dp, MochiTokens.HairlineBorder),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Split Composite Multi-Poster Strip with Bottom-Left Badge (IMDb Home Collage Motif)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(152.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MochiTokens.ElevatedSurface),
            ) {
                if (posterUrls.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        posterUrls.forEach { url ->
                            AsyncImage(
                                model = url,
                                contentDescription = title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight(),
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0.45f to Color.Transparent,
                                1.0f to Color.Black.copy(alpha = 0.72f),
                            )
                        ),
                )

                Surface(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(10.dp),
                    shape = RoundedCornerShape(8.dp),
                    color = Color.Black.copy(alpha = 0.78f),
                    border = BorderStroke(0.6.dp, Color.White.copy(alpha = 0.2f)),
                ) {
                    Text(
                        text = badgeLabel,
                        fontFamily = JioHotstarFontFamily,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(
                    modifier = Modifier
                        .width(30.dp)
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(accentColor),
                )
                Text(
                    text = title,
                    fontFamily = JioHotstarFontFamily,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White,
                )
                Text(
                    text = description,
                    fontFamily = JioHotstarFontFamily,
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp,
                    color = MochiTokens.SubtleText,
                )
                Row(
                    modifier = Modifier.padding(top = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = ctaLabel,
                        fontFamily = JioHotstarFontFamily,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFFFF8A6C),
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = null,
                        tint = Color(0xFFFF8A6C),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

private data class BestOfMediaUi(
    val id: Int,
    val isTvShow: Boolean,
    val title: String,
    val posterPath: String?,
    val backdropPath: String?,
    val rating: Double,
    val voteCount: Int,
    val releaseDate: String?,
    val overview: String?,
    val genreIds: List<Int>,
    val badgePrefix: String,
    val formatTag: String,
)

@Composable
private fun BestOfTitleList(
    items: List<BestOfMediaUi>,
    enrichments: Map<String, BestOfCardEnrichment>,
    isLoading: Boolean,
    onEnsureEnriched: (Int, Boolean) -> Unit,
    onItemClick: (Int, Boolean) -> Unit,
    onActorClick: (Int) -> Unit,
) {
    if (isLoading) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            repeat(3) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(310.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .shimmer(),
                )
            }
        }
        return
    }

    if (items.isEmpty()) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            shape = RoundedCornerShape(18.dp),
            color = MochiTokens.CardSurface,
            border = BorderStroke(0.7.dp, MochiTokens.HairlineBorder),
        ) {
            Text(
                text = "Tap refresh above to sync the latest TMDB rankings.",
                fontFamily = JioHotstarFontFamily,
                fontSize = 13.5.sp,
                color = MochiTokens.SubtleText,
                modifier = Modifier.padding(18.dp),
            )
        }
        return
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        items.forEachIndexed { index, item ->
            val key = "${if (item.isTvShow) "tv" else "movie"}_${item.id}"
            LaunchedEffect(key) {
                onEnsureEnriched(item.id, item.isTvShow)
            }
            BestOfRankedMediaCard(
                rank = index + 1,
                item = item,
                enrichment = enrichments[key],
                onClick = { onItemClick(item.id, item.isTvShow) },
                onActorClick = onActorClick,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BestOfRankedMediaCard(
    rank: Int,
    item: BestOfMediaUi,
    enrichment: BestOfCardEnrichment?,
    onClick: () -> Unit,
    onActorClick: (Int) -> Unit,
) {
    val backdropUrl = item.backdropPath?.let { NetworkConfig.tmdbImageUrl("w780", it) }
        ?: item.posterPath?.let { NetworkConfig.tmdbImageUrl("w500", it) }
    val posterUrl = item.posterPath?.let { NetworkConfig.tmdbImageUrl("w342", it) }
    val year = item.releaseDate?.take(4)?.takeIf { it.isNotBlank() }
    val fallbackGenres = remember(item.genreIds) { resolveGenreLabels(item.genreIds) }
    val tags = enrichment?.tags?.takeIf { it.isNotEmpty() } ?: fallbackGenres
    val streamingProviders = enrichment?.streamingProviders.orEmpty()
    val featuringCast = remember(enrichment?.featuringCast) {
        enrichment?.featuringCast.orEmpty().distinctBy { it.id }
    }
    val rankAccent = when (rank) {
        1 -> Color(0xFFFF8A6C)
        2 -> Color(0xFFF5C518)
        3 -> Color(0xFF7DD3FC)
        else -> Color.White.copy(alpha = 0.88f)
    }

    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = MochiTokens.CardSurface,
        border = BorderStroke(0.8.dp, MochiTokens.HairlineBorder),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // 1. Hero Backdrop Banner + Rank Badge + Rating Pill
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 8.5f)
                    .background(MochiTokens.ElevatedSurface),
            ) {
                if (!backdropUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = backdropUrl,
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0.0f to Color.Black.copy(alpha = 0.25f),
                                0.52f to Color.Black.copy(alpha = 0.14f),
                                1.0f to MochiTokens.CardSurface,
                            )
                        )
                )

                Surface(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(12.dp),
                    shape = RoundedCornerShape(8.dp),
                    color = if (rank <= 3) rankAccent else Color(0xFF101116).copy(alpha = 0.88f),
                    border = if (rank > 3) BorderStroke(0.7.dp, Color.White.copy(alpha = 0.22f)) else null,
                ) {
                    Text(
                        text = "#$rank ${item.badgePrefix}",
                        fontFamily = JioHotstarFontFamily,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 0.5.sp,
                        color = if (rank <= 3) Color(0xFF0A0B0E) else Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                }

                if (item.rating > 0.0) {
                    val votesText = formatCompactVotes(item.voteCount)
                    Surface(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(12.dp),
                        shape = RoundedCornerShape(999.dp),
                        color = Color(0xFF101116).copy(alpha = 0.88f),
                        border = BorderStroke(0.7.dp, Color.White.copy(alpha = 0.18f)),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Star,
                                contentDescription = null,
                                tint = Color(0xFFF5C518),
                                modifier = Modifier.size(13.dp),
                            )
                            Text(
                                text = buildString {
                                    append(String.format(Locale.US, "%.1f", item.rating))
                                    if (votesText.isNotBlank()) append(" ($votesText)")
                                },
                                fontFamily = JioHotstarFontFamily,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                            )
                        }
                    }
                }
            }

            // 2. Poster + Title + Metadata Line + STREAMING Platforms
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Surface(
                        modifier = Modifier
                            .width(88.dp)
                            .aspectRatio(2f / 3f),
                        shape = RoundedCornerShape(12.dp),
                        color = MochiTokens.ElevatedSurface,
                        border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.14f)),
                    ) {
                        if (!posterUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = posterUrl,
                                contentDescription = item.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = item.title,
                            fontFamily = JioHotstarFontFamily,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.ExtraBold,
                            lineHeight = 22.sp,
                            color = Color.White,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )

                        val metaParts = listOfNotNull(
                            item.formatTag,
                            enrichment?.runtimeOrSeasonsLabel ?: year,
                            enrichment?.certification,
                        )
                        if (metaParts.isNotEmpty()) {
                            Text(
                                text = metaParts.joinToString(" • "),
                                fontFamily = JioHotstarFontFamily,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MochiTokens.SubtleText,
                            )
                        }

                        // STREAMING Platform Badges (Prime Video, Netflix, JioHotstar, etc. + S1-5)
                        if (streamingProviders.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Text(
                                    text = "STREAMING",
                                    fontFamily = JioHotstarFontFamily,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Black,
                                    letterSpacing = 1.0.sp,
                                    color = Color(0xFFFF8A6C),
                                )
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    streamingProviders.forEach { provider ->
                                        val logoUrl = provider.logoPath?.let { NetworkConfig.tmdbImageUrl("w92", it) }
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(2.dp),
                                        ) {
                                            Surface(
                                                shape = RoundedCornerShape(10.dp),
                                                color = Color.White.copy(alpha = 0.08f),
                                                border = BorderStroke(0.7.dp, Color.White.copy(alpha = 0.16f)),
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                ) {
                                                    if (!logoUrl.isNullOrBlank()) {
                                                        AsyncImage(
                                                            model = logoUrl,
                                                            contentDescription = provider.name,
                                                            contentScale = ContentScale.Crop,
                                                            modifier = Modifier
                                                                .size(20.dp)
                                                                .clip(RoundedCornerShape(5.dp)),
                                                        )
                                                    }
                                                    Text(
                                                        text = provider.name,
                                                        fontFamily = JioHotstarFontFamily,
                                                        fontSize = 11.5.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = Color.White,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                }
                                            }
                                            enrichment?.seasonRangeLabel?.let { sRange ->
                                                Text(
                                                    text = sRange,
                                                    fontFamily = JioHotstarFontFamily,
                                                    fontSize = 10.sp,
                                                    color = MochiTokens.SubtleText,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // 3. The Plot / Editorial Overview
                if (!item.overview.isNullOrBlank()) {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = "The Plot",
                            fontFamily = JioHotstarFontFamily,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                        )
                        Text(
                            text = item.overview,
                            fontFamily = JioHotstarFontFamily,
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            color = Color.White.copy(alpha = 0.80f),
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                // 4. Genre / Interest Tags Row
                if (tags.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                        verticalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        tags.forEach { tag ->
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = Color.Transparent,
                                border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.24f)),
                            ) {
                                Text(
                                    text = tag,
                                    fontFamily = JioHotstarFontFamily,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = Color.White.copy(alpha = 0.92f),
                                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp),
                                )
                            }
                        }
                    }
                }

                // 5. FEATURING Circular Cast Row (tappable directly to ActorDetailDialog)
                if (featuringCast.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "FEATURING",
                            fontFamily = JioHotstarFontFamily,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Black,
                            letterSpacing = 1.0.sp,
                            color = Color(0xFFFF8A6C),
                        )

                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            items(featuringCast, key = { "feat_${item.id}_${it.id}" }) { cast ->
                                val avatarUrl = cast.profilePath?.let { NetworkConfig.tmdbImageUrl("w185", it) }
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier
                                        .width(74.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { onActorClick(cast.id) }
                                        .padding(vertical = 2.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(64.dp)
                                            .clip(CircleShape)
                                            .background(MochiTokens.ElevatedSurface)
                                            .border(1.dp, Color.White.copy(alpha = 0.24f), CircleShape),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        if (!avatarUrl.isNullOrBlank()) {
                                            AsyncImage(
                                                model = avatarUrl,
                                                contentDescription = cast.name,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize(),
                                            )
                                        } else {
                                            Text(
                                                text = cast.name.take(2).uppercase(Locale.US),
                                                fontFamily = JioHotstarFontFamily,
                                                fontSize = 18.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = Color.White,
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = cast.name,
                                        fontFamily = JioHotstarFontFamily,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color.White,
                                        maxLines = 2,
                                        lineHeight = 14.sp,
                                        textAlign = TextAlign.Center,
                                        overflow = TextOverflow.Ellipsis,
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

/**
 * 2-column 4:5 portrait photo grid matching IMDb's "Most Popular Stars" layout
 * (tappable portraits, BREAKOUT STAR ribbon, ranked block + Known For credits).
 */
@Composable
private fun BestOfStarsGrid(
    stars: List<BestOfStarUi>,
    isLoading: Boolean,
    onActorClick: (Int) -> Unit,
) {
    if (isLoading) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            repeat(3) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    repeat(2) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .aspectRatio(0.68f)
                                .clip(RoundedCornerShape(18.dp))
                                .shimmer(),
                        )
                    }
                }
            }
        }
        return
    }

    if (stars.isEmpty()) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            shape = RoundedCornerShape(18.dp),
            color = MochiTokens.CardSurface,
            border = BorderStroke(0.7.dp, MochiTokens.HairlineBorder),
        ) {
            Text(
                text = "Tap refresh above to load trending stars & artists.",
                fontFamily = JioHotstarFontFamily,
                fontSize = 13.5.sp,
                color = MochiTokens.SubtleText,
                modifier = Modifier.padding(18.dp),
            )
        }
        return
    }

    val rows = remember(stars) { stars.chunked(2) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        rows.forEachIndexed { rowIdx, pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                pair.forEachIndexed { colIdx, star ->
                    val rank = rowIdx * 2 + colIdx + 1
                    BestOfStarCard(
                        rank = rank,
                        star = star,
                        onClick = { onActorClick(star.id) },
                        modifier = Modifier.weight(1f),
                    )
                }
                if (pair.size == 1) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun BestOfStarCard(
    rank: Int,
    star: BestOfStarUi,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val portraitUrl = star.profilePath?.let { NetworkConfig.tmdbImageUrl("w500", it) }
    val creditSummary = remember(star) {
        star.knownForTitles.takeIf { it.isNotEmpty() }?.joinToString(", ")
            ?: star.department?.takeIf { it.isNotBlank() }
            ?: "Actor / Artist"
    }

    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = MochiTokens.CardSurface,
        border = BorderStroke(0.8.dp, MochiTokens.HairlineBorder),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(4f / 5f)
                    .background(MochiTokens.ElevatedSurface),
            ) {
                if (!portraitUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = portraitUrl,
                        contentDescription = star.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = star.name.take(2).uppercase(Locale.US),
                            fontFamily = JioHotstarFontFamily,
                            fontSize = 30.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White,
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0.65f to Color.Transparent,
                                1.0f to Color.Black.copy(alpha = 0.55f),
                            )
                        )
                )

                if (star.isBreakout) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(start = 8.dp, bottom = 8.dp),
                        shape = RoundedCornerShape(6.dp),
                        color = Color(0xFFF5C518),
                    ) {
                        Text(
                            text = "BREAKOUT STAR",
                            fontFamily = JioHotstarFontFamily,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Black,
                            letterSpacing = 0.5.sp,
                            color = Color.Black,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp)
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.62f))
                        .border(0.8.dp, Color.White.copy(alpha = 0.35f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = "View ${star.name}",
                        tint = Color.White,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF14161D))
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                Surface(
                    modifier = Modifier.size(width = 34.dp, height = 38.dp),
                    shape = RoundedCornerShape(9.dp),
                    color = if (rank <= 3) Color(0xFFFF8A6C) else Color.White.copy(alpha = 0.12f),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = "$rank",
                            fontFamily = JioHotstarFontFamily,
                            fontSize = if (rank >= 10) 15.sp else 18.sp,
                            fontWeight = FontWeight.Black,
                            color = if (rank <= 3) Color(0xFF1B0A3C) else Color.White,
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = star.name,
                        fontFamily = JioHotstarFontFamily,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = creditSummary,
                        fontFamily = JioHotstarFontFamily,
                        fontSize = 11.5.sp,
                        color = MochiTokens.SubtleText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
