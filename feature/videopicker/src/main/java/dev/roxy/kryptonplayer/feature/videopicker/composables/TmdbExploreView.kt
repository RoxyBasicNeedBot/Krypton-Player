package dev.roxy.kryptonplayer.feature.videopicker.composables


import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import dev.roxy.kryptonplayer.core.ui.designsystem.NextIcons
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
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
import androidx.compose.material.icons.rounded.Refresh
import coil3.compose.AsyncImage
import dev.roxy.kryptonplayer.core.ui.R
import dev.roxy.kryptonplayer.core.ui.components.LottieStickerImage
import dev.roxy.kryptonplayer.core.ui.components.shimmer
import dev.roxy.kryptonplayer.feature.videopicker.screens.mediapicker.ExploreCategory
import dev.roxy.kryptonplayer.feature.videopicker.screens.mediapicker.ExploreItem
import dev.roxy.kryptonplayer.feature.videopicker.screens.mediapicker.TmdbExploreUiState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Star
import androidx.compose.runtime.rememberCoroutineScope
import dev.roxy.kryptonplayer.core.data.network.NetworkConfig
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs

@Composable
fun TmdbExploreView(
    tmdbExploreState: TmdbExploreUiState,
    onSeeAllCategoryClick: (ExploreCategory) -> Unit,
    onClearSeeAll: () -> Unit,
    onTmdbMediaClick: (Int, Boolean) -> Unit,
    onTmdbActorClick: (Int) -> Unit,
    onSearchClick: () -> Unit,
    onLoadMore: (ExploreCategory) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    onRetry: () -> Unit = {},
    scrollState: ScrollState = rememberScrollState(),
    seeAllGridState: LazyGridState = rememberLazyGridState(),
) {
    val actorMinWidth = 110.dp
    val mediaMinWidth = 125.dp
    val contentHorizontalPadding = 8.dp
    val itemSpacing = 2.dp

    if (tmdbExploreState.activeSeeAllCategory != null) {
        val category = tmdbExploreState.activeSeeAllCategory
        val title = category.displayName
        val rawItems = when (category) {
            ExploreCategory.POPULAR_MOVIES -> tmdbExploreState.popularMovies
            ExploreCategory.TRENDING_TV -> tmdbExploreState.popularTvShows
            ExploreCategory.POPULAR_ACTORS -> tmdbExploreState.popularActors
            ExploreCategory.UPCOMING_MOVIES -> tmdbExploreState.upcomingMovies
            ExploreCategory.TOP_RATED_MOVIES -> tmdbExploreState.topRatedMovies
            ExploreCategory.TOP_RATED_TV -> tmdbExploreState.topRatedTvShows
            ExploreCategory.ACTION_MOVIES -> tmdbExploreState.actionMovies
            ExploreCategory.COMEDY_MOVIES -> tmdbExploreState.comedyMovies
            ExploreCategory.SCIFI_MOVIES -> tmdbExploreState.scifiMovies
        }
        val items = remember(rawItems) { rawItems.distinctBy { it.uniqueKey } }

        Column(
            modifier = modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface)
                .padding(contentPadding)
        ) {
            // Header with Back button
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilledTonalIconButton(
                    onClick = onClearSeeAll,
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.7f),
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    )
                ) {
                    Icon(
                        imageVector = NextIcons.ArrowBack,
                        contentDescription = "Back",
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.2.sp
                    ),
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            // Vertical Grid of results
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val maxWidth = this.maxWidth - (contentHorizontalPadding * 2) - itemSpacing
                val maxActors = (maxWidth / actorMinWidth).toInt().coerceAtLeast(1)
                val maxMedia = (maxWidth / mediaMinWidth).toInt().coerceAtLeast(1)
                val spans = lcm(maxActors, maxMedia)

                val singleActorSpan = spans / maxActors
                val singleMediaSpan = spans / maxMedia

                LazyVerticalGrid(
                    modifier = Modifier.fillMaxSize(),
                    state = seeAllGridState,
                    columns = GridCells.Fixed(spans),
                    contentPadding = PaddingValues(horizontal = contentHorizontalPadding, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(itemSpacing),
                    horizontalArrangement = Arrangement.spacedBy(itemSpacing),
                ) {
                    items(
                        items = items,
                        key = { item -> item.uniqueKey },
                        span = { item ->
                            when (item) {
                                is ExploreItem.ActorItem -> GridItemSpan(singleActorSpan)
                                else -> GridItemSpan(singleMediaSpan)
                            }
                        }
                    ) { item ->
                        when (item) {
                            is ExploreItem.MovieItem -> {
                                TmdbMediaCard(
                                    title = item.title,
                                    posterPath = item.posterPath,
                                    rating = item.rating,
                                    releaseDate = item.releaseDate,
                                    onClick = { onTmdbMediaClick(item.id, false) },
                                    modifier = Modifier.padding(4.dp)
                                )
                            }
                            is ExploreItem.TvShowItem -> {
                                TmdbMediaCard(
                                    title = item.name,
                                    posterPath = item.posterPath,
                                    rating = item.rating,
                                    releaseDate = item.firstAirDate,
                                    onClick = { onTmdbMediaClick(item.id, true) },
                                    modifier = Modifier.padding(4.dp)
                                )
                            }
                            is ExploreItem.ActorItem -> {
                                TmdbActorCard(
                                    name = item.name,
                                    profilePath = item.profilePath,
                                    department = item.department,
                                    onClick = { onTmdbActorClick(item.id) },
                                    modifier = Modifier.padding(4.dp)
                                )
                            }
                        }
                    }

                    if (tmdbExploreState.hasReachedEnd[category] != true) {
                        item(
                            span = { GridItemSpan(spans) }
                        ) {
                            LaunchedEffect(category) {
                                onLoadMore(category)
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator()
                            }
                        }
                    }
                }
            }
        }
    } else if (tmdbExploreState.isLoading && tmdbExploreState.popularMovies.isEmpty()) {
        Column(
            modifier = modifier
                .fillMaxSize()
                .background(Color(0xFF07090E))
                .verticalScroll(rememberScrollState())
                .padding(contentPadding)
        ) {
            Spacer(modifier = Modifier.height(8.dp))
            Column(modifier = Modifier.fillMaxWidth()) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(420.dp)
                        .padding(horizontal = 14.dp, vertical = 4.dp),
                    shape = RoundedCornerShape(22.dp),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .shimmer()
                    )
                }
                Spacer(modifier = Modifier.height(14.dp))
                dev.roxy.kryptonplayer.core.ui.components.ExploreGridSkeleton(cardWidth = 125.dp)
            }
        }
    } else if (tmdbExploreState.error != null && tmdbExploreState.popularMovies.isEmpty()) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(Color(0xFF07090E))
                .padding(contentPadding),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    LottieStickerImage(
                        resId = R.raw.anim_telegram_link_broken,
                        size = 110.dp,
                        contentDescription = "Connection Lost"
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    Text(
                        text = "Unable to Connect",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    Text(
                        text = "Check your internet connection and try again.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 8.dp)
                    )

                    Spacer(modifier = Modifier.height(18.dp))

                    Button(
                        onClick = onRetry,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary
                        ),
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Retry Connection",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp
                        )
                    }
                }
            }
        }
    } else {
        val layoutDirection = LocalLayoutDirection.current
        Column(
            modifier = modifier
                .fillMaxSize()
                .background(Color(0xFF07090E))
                .verticalScroll(scrollState)
                .padding(
                    start = contentPadding.calculateStartPadding(layoutDirection),
                    end = contentPadding.calculateEndPadding(layoutDirection),
                )
        ) {
            Spacer(modifier = Modifier.height(contentPadding.calculateTopPadding()))
            val billboardItems = remember(tmdbExploreState.trending, tmdbExploreState.popularMovies) {
                (tmdbExploreState.trending + tmdbExploreState.popularMovies).distinctBy { it.uniqueKey }.take(8)
            }

            if (billboardItems.isNotEmpty()) {
                JioHotstarHeroBillboard(
                    items = billboardItems,
                    onMediaClick = onTmdbMediaClick
                )
                Spacer(modifier = Modifier.height(10.dp))
            }

            // Section 1: Popular Movies
            ExploreSection(
                title = ExploreCategory.POPULAR_MOVIES.displayName,
                items = tmdbExploreState.popularMovies,
                onSeeAllClick = { onSeeAllCategoryClick(ExploreCategory.POPULAR_MOVIES) },
                onMediaClick = onTmdbMediaClick,
                onActorClick = onTmdbActorClick
            )

            // Section 2: Your Next Watch (Trending TV)
            ExploreSection(
                title = ExploreCategory.TRENDING_TV.displayName,
                items = tmdbExploreState.popularTvShows,
                onSeeAllClick = { onSeeAllCategoryClick(ExploreCategory.TRENDING_TV) },
                onMediaClick = onTmdbMediaClick,
                onActorClick = onTmdbActorClick
            )

            // Section 3: Critically Acclaimed Movies (Top Rated)
            ExploreSection(
                title = ExploreCategory.TOP_RATED_MOVIES.displayName,
                items = tmdbExploreState.topRatedMovies,
                onSeeAllClick = { onSeeAllCategoryClick(ExploreCategory.TOP_RATED_MOVIES) },
                onMediaClick = onTmdbMediaClick,
                onActorClick = onTmdbActorClick
            )

            // Section 4: Action & Adventure
            ExploreSection(
                title = ExploreCategory.ACTION_MOVIES.displayName,
                items = tmdbExploreState.actionMovies,
                onSeeAllClick = { onSeeAllCategoryClick(ExploreCategory.ACTION_MOVIES) },
                onMediaClick = onTmdbMediaClick,
                onActorClick = onTmdbActorClick
            )

            // Section 5: Top Rated TV Series
            ExploreSection(
                title = ExploreCategory.TOP_RATED_TV.displayName,
                items = tmdbExploreState.topRatedTvShows,
                onSeeAllClick = { onSeeAllCategoryClick(ExploreCategory.TOP_RATED_TV) },
                onMediaClick = onTmdbMediaClick,
                onActorClick = onTmdbActorClick
            )

            // Section 6: Popular Cast & Stars
            ExploreSection(
                title = ExploreCategory.POPULAR_ACTORS.displayName,
                items = tmdbExploreState.popularActors,
                onSeeAllClick = { onSeeAllCategoryClick(ExploreCategory.POPULAR_ACTORS) },
                onMediaClick = onTmdbMediaClick,
                onActorClick = onTmdbActorClick
            )

            // Section 7: Comedies & Fun
            ExploreSection(
                title = ExploreCategory.COMEDY_MOVIES.displayName,
                items = tmdbExploreState.comedyMovies,
                onSeeAllClick = { onSeeAllCategoryClick(ExploreCategory.COMEDY_MOVIES) },
                onMediaClick = onTmdbMediaClick,
                onActorClick = onTmdbActorClick
            )

            // Section 8: Sci-Fi & Supernatural
            ExploreSection(
                title = ExploreCategory.SCIFI_MOVIES.displayName,
                items = tmdbExploreState.scifiMovies,
                onSeeAllClick = { onSeeAllCategoryClick(ExploreCategory.SCIFI_MOVIES) },
                onMediaClick = onTmdbMediaClick,
                onActorClick = onTmdbActorClick
            )

            // Section 9: Worth The Wait (Upcoming Movies)
            ExploreSection(
                title = ExploreCategory.UPCOMING_MOVIES.displayName,
                items = tmdbExploreState.upcomingMovies,
                onSeeAllClick = { onSeeAllCategoryClick(ExploreCategory.UPCOMING_MOVIES) },
                onMediaClick = onTmdbMediaClick,
                onActorClick = onTmdbActorClick
            )

            Spacer(modifier = Modifier.height(contentPadding.calculateBottomPadding() + 24.dp))
        }
    }
}


private const val BillboardLoopMultiplier = 400

/**
 * Cinema Peek Hero Carousel for the Explore Tab:
 * - Forward-looping HorizontalPager with scale/alpha focus interpolation and backdrop parallax
 * - Non-canceling auto-advance loop that resets cleanly on user drag
 * - Clean cinema backdrop, top rank & star rating pills, typography, and Explore pill CTA
 */
@Composable
fun JioHotstarHeroBillboard(
    items: List<ExploreItem>,
    onMediaClick: (Int, Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val validItems = remember(items) {
        items.filter { it is ExploreItem.MovieItem || it is ExploreItem.TvShowItem }.take(8)
    }
    if (validItems.isEmpty()) return

    val totalItems = validItems.size
    val isLooping = totalItems > 1
    val pageCount = if (isLooping) totalItems * BillboardLoopMultiplier else totalItems
    val initialPage = if (isLooping) (BillboardLoopMultiplier / 2) * totalItems else 0

    val pagerState = key(totalItems) {
        rememberPagerState(
            initialPage = initialPage,
            pageCount = { pageCount }
        )
    }
    val isDragged by pagerState.interactionSource.collectIsDraggedAsState()
    val coroutineScope = rememberCoroutineScope()

    // Key only on (pagerState, totalItems, isDragged) — never on currentPage, so animateScrollToPage
    // is never canceled mid-slide when the page index ticks over halfway through a transition.
    if (isLooping && !isDragged) {
        LaunchedEffect(pagerState, totalItems, isDragged) {
            while (isActive) {
                snapshotFlow { pagerState.isScrollInProgress }.first { !it }
                delay(4800L)
                if (!isDragged && !pagerState.isScrollInProgress) {
                    val nextPage = (pagerState.settledPage + 1).coerceAtMost(pageCount - 1)
                    pagerState.animateScrollToPage(
                        page = nextPage,
                        animationSpec = tween(durationMillis = 720, easing = FastOutSlowInEasing)
                    )
                }
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        HorizontalPager(
            state = pagerState,
            contentPadding = PaddingValues(horizontal = 20.dp),
            pageSpacing = 12.dp,
            modifier = Modifier
                .fillMaxWidth()
                .height(332.dp)
        ) { page ->
            val realPage = page.mod(totalItems)
            val item = validItems[realPage]
            val id: Int
            val title: String
            val posterPath: String?
            val backdropPath: String?
            val rating: Double
            val releaseDate: String?
            val overview: String?
            val isTv: Boolean

            when (item) {
                is ExploreItem.MovieItem -> {
                    id = item.id
                    title = item.title
                    posterPath = item.posterPath
                    backdropPath = item.backdropPath
                    rating = item.rating
                    releaseDate = item.releaseDate
                    overview = item.overview
                    isTv = false
                }
                is ExploreItem.TvShowItem -> {
                    id = item.id
                    title = item.name
                    posterPath = item.posterPath
                    backdropPath = item.backdropPath
                    rating = item.rating
                    releaseDate = item.firstAirDate
                    overview = item.overview
                    isTv = true
                }
                else -> return@HorizontalPager
            }

            val pageOffset = ((pagerState.currentPage - page) + pagerState.currentPageOffsetFraction).coerceIn(-1f, 1f)
            val focus = 1f - abs(pageOffset)

            val backdropImage = backdropPath ?: posterPath
            val backdropUrl = backdropImage?.let {
                NetworkConfig.tmdbImageUrl(if (backdropPath != null) "w1280" else "w780", it)
            }

            Card(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val scale = 0.93f + 0.07f * focus
                        scaleX = scale
                        scaleY = scale
                        alpha = 0.58f + 0.42f * focus
                    }
                    .clickable { onMediaClick(id, isTv) },
                shape = RoundedCornerShape(24.dp),
                border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.14f)),
                colors = CardDefaults.cardColors(
                    containerColor = Color(0xFF0A0D14)
                ),
                elevation = CardDefaults.cardElevation(defaultElevation = 12.dp)
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    if (backdropUrl != null) {
                        AsyncImage(
                            model = backdropUrl,
                            contentDescription = title,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    scaleX = 1.08f
                                    scaleY = 1.08f
                                    translationX = pageOffset * 26f
                                },
                            contentScale = ContentScale.Crop
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.linearGradient(
                                        colors = listOf(Color(0xFF1A1E2E), Color(0xFF0A0D14))
                                    )
                                )
                        )
                    }

                    // Top subtle vignette for rank & rating chips
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(92.dp)
                            .align(Alignment.TopCenter)
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color.Black.copy(alpha = 0.62f),
                                        Color.Transparent
                                    )
                                )
                            )
                    )

                    // Rich cinema bottom gradient for razor-sharp typography contrast
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(235.dp)
                            .align(Alignment.BottomCenter)
                            .background(
                                Brush.verticalGradient(
                                    0.0f to Color.Transparent,
                                    0.35f to Color(0x66080A10),
                                    0.70f to Color(0xE0080A10),
                                    1.0f to Color(0xFF080A10)
                                )
                            )
                    )

                    // Top Row: Spotlight Rank Pill + TMDB Rating Pill
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                            .align(Alignment.TopCenter),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = Color.Black.copy(alpha = 0.56f),
                            border = BorderStroke(0.7.dp, Color.White.copy(alpha = 0.20f))
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.5.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFFFF4D6D))
                                )
                                Text(
                                    text = "#${realPage + 1} TRENDING",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 0.9.sp,
                                    color = Color.White
                                )
                            }
                        }

                        if (rating > 0.0) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = Color.Black.copy(alpha = 0.60f),
                                border = BorderStroke(0.7.dp, Color(0xFFFFC107).copy(alpha = 0.45f))
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Star,
                                        contentDescription = "Rating",
                                        tint = Color(0xFFFFC107),
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Spacer(modifier = Modifier.width(3.5.dp))
                                    Text(
                                        text = String.format(Locale.US, "%.1f", rating),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White
                                    )
                                }
                            }
                        }
                    }

                    // Bottom Content: Clean Eyebrow, Title, Overview & Action Pill
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.BottomStart)
                            .padding(horizontal = 18.dp, vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val year = releaseDate?.take(4)?.takeIf { it.isNotBlank() }
                        val eyebrow = if (year != null) {
                            "${if (isTv) "SERIES" else "MOVIE"}  •  $year"
                        } else {
                            if (isTv) "SERIES" else "MOVIE"
                        }

                        Text(
                            text = eyebrow,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp,
                            color = Color.White.copy(alpha = 0.78f)
                        )

                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontSize = 22.sp,
                                fontWeight = FontWeight.ExtraBold,
                                lineHeight = 26.sp,
                                letterSpacing = (-0.3).sp
                            ),
                            color = Color.White,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )

                        if (!overview.isNullOrBlank()) {
                            Text(
                                text = overview,
                                fontSize = 12.sp,
                                color = Color.White.copy(alpha = 0.76f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                lineHeight = 16.5.sp
                            )
                        }

                        Spacer(modifier = Modifier.height(2.dp))

                        Button(
                            onClick = { onMediaClick(id, isTv) },
                            shape = RoundedCornerShape(50),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color.White,
                                contentColor = Color.Black
                            ),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                            modifier = Modifier.height(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = Color.Black
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = "View Details",
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.5.sp,
                                color = Color.Black
                            )
                        }
                    }
                }
            }
        }

        // Sleek external pill indicator strip
        if (totalItems > 1) {
            Spacer(modifier = Modifier.height(10.dp))
            val realCurrentPage = pagerState.currentPage.mod(totalItems)
            Row(
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                repeat(totalItems) { pageIndex ->
                    val isSelected = realCurrentPage == pageIndex
                    val width by animateDpAsState(
                        targetValue = if (isSelected) 22.dp else 6.dp,
                        animationSpec = tween(durationMillis = 260),
                        label = "billboardIndicatorWidth"
                    )
                    val indicatorColor = if (isSelected) Color.White else Color.White.copy(alpha = 0.26f)

                    Box(
                        modifier = Modifier
                            .padding(horizontal = 3.dp)
                            .width(width)
                            .height(5.dp)
                            .clip(CircleShape)
                            .background(indicatorColor)
                            .clickable {
                                val target = (pagerState.settledPage + (pageIndex - realCurrentPage))
                                    .coerceIn(0, pageCount - 1)
                                coroutineScope.launch {
                                    pagerState.animateScrollToPage(
                                        page = target,
                                        animationSpec = tween(durationMillis = 520, easing = FastOutSlowInEasing)
                                    )
                                }
                            }
                    )
                }
            }
        }
    }
}

@Composable
fun ExploreSection(
    title: String,
    items: List<ExploreItem>,
    onSeeAllClick: () -> Unit,
    onMediaClick: (Int, Boolean) -> Unit,
    onActorClick: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    if (items.isEmpty()) return
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onSeeAllClick)
                .padding(horizontal = 14.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = title,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.15.sp,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = "See All",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            items(items.take(15)) { item ->
                when (item) {
                    is ExploreItem.MovieItem -> {
                        Box(modifier = Modifier.width(125.dp)) {
                            TmdbMediaCard(
                                title = item.title,
                                posterPath = item.posterPath,
                                rating = item.rating,
                                releaseDate = item.releaseDate,
                                onClick = { onMediaClick(item.id, false) }
                            )
                        }
                    }
                    is ExploreItem.TvShowItem -> {
                        Box(modifier = Modifier.width(125.dp)) {
                            TmdbMediaCard(
                                title = item.name,
                                posterPath = item.posterPath,
                                rating = item.rating,
                                releaseDate = item.firstAirDate,
                                onClick = { onMediaClick(item.id, true) }
                            )
                        }
                    }
                    is ExploreItem.ActorItem -> {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .width(110.dp)
                                .clickable { onActorClick(item.id) }
                        ) {
                            val imageUrl = item.profilePath?.let { dev.roxy.kryptonplayer.core.data.network.NetworkConfig.tmdbImageUrl("w185", it) }
                            if (imageUrl != null) {
                                AsyncImage(
                                    model = imageUrl,
                                    contentDescription = item.name,
                                    modifier = Modifier
                                        .size(100.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.surfaceVariant)
                                        .border(2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f), CircleShape),
                                    contentScale = ContentScale.Crop
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(100.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                        .border(2.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f), CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = item.name.take(2),
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = item.name,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center
                            )
                            if (item.department != null) {
                                Text(
                                    text = item.department,
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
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
    }
}


