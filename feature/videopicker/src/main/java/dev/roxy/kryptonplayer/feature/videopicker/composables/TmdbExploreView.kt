package dev.roxy.kryptonplayer.feature.videopicker.composables


import android.os.Build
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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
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
import dev.roxy.kryptonplayer.core.ui.components.createMochyElementBlurEffect
import dev.roxy.kryptonplayer.core.ui.components.shimmer
import dev.roxy.kryptonplayer.feature.videopicker.screens.mediapicker.ExploreCategory
import dev.roxy.kryptonplayer.feature.videopicker.screens.mediapicker.ExploreItem
import dev.roxy.kryptonplayer.feature.videopicker.screens.mediapicker.TmdbExploreUiState
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Star
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.platform.LocalConfiguration
import dev.roxy.kryptonplayer.core.model.EntertainmentHighlight
import dev.roxy.kryptonplayer.feature.videopicker.composables.bestof.BestOfSection
import dev.roxy.kryptonplayer.feature.videopicker.composables.highlights.ExploreSubMode
import dev.roxy.kryptonplayer.feature.videopicker.composables.highlights.HighlightDetailModal
import dev.roxy.kryptonplayer.feature.videopicker.composables.highlights.HighlightsSection
import dev.roxy.kryptonplayer.feature.videopicker.composables.saved.ExploreSavedSection
import dev.roxy.kryptonplayer.feature.videopicker.screens.mediapicker.BestOfCategory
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
    subMode: ExploreSubMode = ExploreSubMode.EXPLORE,
    highlightsScrollState: ScrollState = rememberScrollState(),
    onHighlightClick: (EntertainmentHighlight) -> Unit = {},
    onToggleInterest: (String) -> Unit = {},
    onAddCustomInterest: (String) -> Unit = {},
    onDismissHighlightsIntro: () -> Unit = {},
    onRefreshHighlights: () -> Unit = {},
    onCloseHighlightDetail: () -> Unit = {},
    bestOfScrollState: ScrollState = rememberScrollState(),
    onSelectBestOfCategory: (BestOfCategory) -> Unit = {},
    onEnsureBestOfCardEnriched: (Int, Boolean) -> Unit = { _, _ -> },
    onRefreshBestOf: () -> Unit = {},
    savedScrollState: ScrollState = rememberScrollState(),
    onBrowseExploreFromSaved: () -> Unit = {},
) {
    val actorMinWidth = 136.dp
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
        val layoutDirection = LocalLayoutDirection.current
        val kindLabel = when (category) {
            ExploreCategory.POPULAR_ACTORS -> if (items.size == 1) "person" else "people"
            ExploreCategory.TRENDING_TV, ExploreCategory.TOP_RATED_TV -> "series"
            else -> if (items.size == 1) "movie" else "movies"
        }
        val kindPill = when (category) {
            ExploreCategory.POPULAR_ACTORS -> "PEOPLE"
            ExploreCategory.TRENDING_TV, ExploreCategory.TOP_RATED_TV -> "TV SERIES"
            else -> "MOVIES"
        }
        val headerCollapse by remember(seeAllGridState) {
            derivedStateOf {
                if (seeAllGridState.firstVisibleItemIndex > 0) 1f
                else (seeAllGridState.firstVisibleItemScrollOffset / 180f).coerceIn(0f, 1f)
            }
        }

        // Always start a newly selected category smoothly at the top hero header.
        LaunchedEffect(category) {
            seeAllGridState.scrollToItem(0)
        }

        // Full-bleed vertical grid scrolling directly beneath MediaPickerScreen's MochyScrollBlurHeader.
        BoxWithConstraints(
            modifier = modifier
                .fillMaxSize()
                .background(Color(0xFF07080A)),
        ) {
            val startPad = contentHorizontalPadding + contentPadding.calculateStartPadding(layoutDirection)
            val endPad = contentHorizontalPadding + contentPadding.calculateEndPadding(layoutDirection)
            val maxWidth = this.maxWidth - startPad - endPad - itemSpacing
            val maxActors = (maxWidth / actorMinWidth).toInt().coerceAtLeast(1)
            val maxMedia = (maxWidth / mediaMinWidth).toInt().coerceAtLeast(1)
            val spans = lcm(maxActors, maxMedia)

            val singleActorSpan = spans / maxActors
            val singleMediaSpan = spans / maxMedia

            LazyVerticalGrid(
                modifier = Modifier.fillMaxSize(),
                state = seeAllGridState,
                columns = GridCells.Fixed(spans),
                contentPadding = PaddingValues(
                    start = startPad,
                    end = endPad,
                    top = contentPadding.calculateTopPadding() + 4.dp,
                    bottom = contentPadding.calculateBottomPadding() + 24.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(itemSpacing),
                horizontalArrangement = Arrangement.spacedBy(itemSpacing),
            ) {
                // Large scrolling title header matching Home's folder detail screen;
                // blurs/scales out as the compact frosted top-bar title morphs in.
                item(
                    key = "see_all_header_${category.name}",
                    span = { GridItemSpan(spans) },
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 10.dp)
                            .graphicsLayer {
                                val p = headerCollapse.coerceIn(0f, 1f)
                                alpha = (1f - p * 1.15f).coerceIn(0f, 1f)
                                val scale = 1f - p * 0.08f
                                scaleX = scale
                                scaleY = scale
                                transformOrigin = TransformOrigin(0f, 0.5f)
                                translationY = -p * 10.dp.toPx()
                                val blurPx = ((p * 14f) / 3f).toInt() * 3f
                                renderEffect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && blurPx > 0.5f) {
                                    createMochyElementBlurEffect(blurPx)
                                } else {
                                    null
                                }
                            },
                    ) {
                        Text(
                            text = category.displayName,
                            style = MaterialTheme.typography.headlineMedium.copy(
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 29.sp,
                                letterSpacing = (-0.6).sp,
                            ),
                            color = Color.White,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = Color.White.copy(alpha = 0.09f),
                                border = BorderStroke(0.6.dp, Color.White.copy(alpha = 0.16f)),
                            ) {
                                Text(
                                    text = kindPill,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 0.7.sp,
                                    color = Color.White.copy(alpha = 0.90f),
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                                )
                            }
                            Text(
                                text = "${items.size} $kindLabel loaded",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = Color.White.copy(alpha = 0.62f),
                            )
                        }
                    }
                }

                items(
                    items = items,
                    key = { item -> item.uniqueKey },
                    span = { item ->
                        when (item) {
                            is ExploreItem.ActorItem -> GridItemSpan(singleActorSpan)
                            else -> GridItemSpan(singleMediaSpan)
                        }
                    },
                ) { item ->
                    when (item) {
                        is ExploreItem.MovieItem -> {
                            TmdbMediaCard(
                                title = item.title,
                                posterPath = item.posterPath,
                                rating = item.rating,
                                releaseDate = item.releaseDate,
                                onClick = { onTmdbMediaClick(item.id, false) },
                                modifier = Modifier.padding(4.dp),
                            )
                        }
                        is ExploreItem.TvShowItem -> {
                            TmdbMediaCard(
                                title = item.name,
                                posterPath = item.posterPath,
                                rating = item.rating,
                                releaseDate = item.firstAirDate,
                                onClick = { onTmdbMediaClick(item.id, true) },
                                modifier = Modifier.padding(4.dp),
                            )
                        }
                        is ExploreItem.ActorItem -> {
                            TmdbActorCard(
                                name = item.name,
                                profilePath = item.profilePath,
                                department = item.department,
                                onClick = { onTmdbActorClick(item.id) },
                                modifier = Modifier.padding(4.dp),
                            )
                        }
                    }
                }

                if (tmdbExploreState.hasReachedEnd[category] != true) {
                    item(
                        key = "see_all_loader_${category.name}",
                        span = { GridItemSpan(spans) },
                    ) {
                        LaunchedEffect(category) {
                            onLoadMore(category)
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator()
                        }
                    }
                }
            }
        }
    } else if (tmdbExploreState.isLoading && tmdbExploreState.popularMovies.isEmpty() && tmdbExploreState.trending.isEmpty() && subMode == ExploreSubMode.EXPLORE) {
        Column(
            modifier = modifier
                .fillMaxSize()
                .background(Color(0xFF07080A))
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
    } else if (tmdbExploreState.error != null && tmdbExploreState.popularMovies.isEmpty() && subMode == ExploreSubMode.EXPLORE) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(Color(0xFF07080A))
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
        AnimatedContent(
            targetState = subMode,
            transitionSpec = {
                if (targetState.ordinal > initialState.ordinal) {
                    (slideInHorizontally(
                        animationSpec = spring(dampingRatio = 0.92f, stiffness = 480f),
                    ) { width -> width / 10 } + fadeIn(tween(160)))
                        .togetherWith(
                            slideOutHorizontally(
                                animationSpec = spring(dampingRatio = 0.92f, stiffness = 480f),
                            ) { width -> -width / 10 } + fadeOut(tween(130))
                        )
                } else {
                    (slideInHorizontally(
                        animationSpec = spring(dampingRatio = 0.92f, stiffness = 480f),
                    ) { width -> -width / 10 } + fadeIn(tween(160)))
                        .togetherWith(
                            slideOutHorizontally(
                                animationSpec = spring(dampingRatio = 0.92f, stiffness = 480f),
                            ) { width -> width / 10 } + fadeOut(tween(130))
                        )
                }
            },
            label = "ExploreSubModeTransition",
            modifier = modifier.fillMaxSize(),
        ) { mode ->
            when (mode) {
                ExploreSubMode.EXPLORE -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0xFF07080A))
                            .verticalScroll(scrollState)
                            .padding(
                                start = contentPadding.calculateStartPadding(layoutDirection),
                                end = contentPadding.calculateEndPadding(layoutDirection),
                            )
                    ) {
                        val billboardItems = remember(tmdbExploreState.trending, tmdbExploreState.popularMovies) {
                            (tmdbExploreState.trending + tmdbExploreState.popularMovies).distinctBy { it.uniqueKey }.take(8)
                        }

                        if (billboardItems.isNotEmpty()) {
                            JioHotstarHeroBillboard(
                                items = billboardItems,
                                topInsetPadding = contentPadding.calculateTopPadding(),
                                onMediaClick = onTmdbMediaClick,
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                        } else {
                            Spacer(modifier = Modifier.height(contentPadding.calculateTopPadding()))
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

                        // Section 3: Trending & Popular Artists
                        ExploreSection(
                            title = ExploreCategory.POPULAR_ACTORS.displayName,
                            items = tmdbExploreState.popularActors,
                            onSeeAllClick = { onSeeAllCategoryClick(ExploreCategory.POPULAR_ACTORS) },
                            onMediaClick = onTmdbMediaClick,
                            onActorClick = onTmdbActorClick
                        )

                        // Section 4: Critically Acclaimed Movies (Top Rated)
                        ExploreSection(
                            title = ExploreCategory.TOP_RATED_MOVIES.displayName,
                            items = tmdbExploreState.topRatedMovies,
                            onSeeAllClick = { onSeeAllCategoryClick(ExploreCategory.TOP_RATED_MOVIES) },
                            onMediaClick = onTmdbMediaClick,
                            onActorClick = onTmdbActorClick
                        )

                        // Section 5: Action & Adventure
                        ExploreSection(
                            title = ExploreCategory.ACTION_MOVIES.displayName,
                            items = tmdbExploreState.actionMovies,
                            onSeeAllClick = { onSeeAllCategoryClick(ExploreCategory.ACTION_MOVIES) },
                            onMediaClick = onTmdbMediaClick,
                            onActorClick = onTmdbActorClick
                        )

                        // Section 6: Top Rated TV Series
                        ExploreSection(
                            title = ExploreCategory.TOP_RATED_TV.displayName,
                            items = tmdbExploreState.topRatedTvShows,
                            onSeeAllClick = { onSeeAllCategoryClick(ExploreCategory.TOP_RATED_TV) },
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

                        Spacer(modifier = Modifier.height(contentPadding.calculateBottomPadding() + 48.dp))
                    }
                }

                ExploreSubMode.HIGHLIGHTS -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0xFF07080A))
                            .verticalScroll(highlightsScrollState)
                            .padding(
                                start = contentPadding.calculateStartPadding(layoutDirection),
                                end = contentPadding.calculateEndPadding(layoutDirection),
                            ),
                    ) {
                        Spacer(modifier = Modifier.height(contentPadding.calculateTopPadding() + 4.dp))

                        HighlightsSection(
                            highlights = tmdbExploreState.highlights,
                            celebrities = tmdbExploreState.celebrities,
                            onHighlightClick = onHighlightClick,
                            selectedInterests = tmdbExploreState.selectedInterests,
                            onToggleInterest = onToggleInterest,
                            onAddCustomInterest = onAddCustomInterest,
                            hideIntroCard = tmdbExploreState.hideHighlightsIntro,
                            onDismissIntro = onDismissHighlightsIntro,
                            isRefreshing = tmdbExploreState.isRefreshingHighlights,
                            onRefreshHighlights = onRefreshHighlights,
                            onActorClick = onTmdbActorClick,
                            onTmdbTitleClick = onTmdbMediaClick,
                        )

                        Spacer(modifier = Modifier.height(contentPadding.calculateBottomPadding() + 48.dp))
                    }
                }

                ExploreSubMode.BEST_OF -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0xFF07080A))
                            .verticalScroll(bestOfScrollState)
                            .padding(
                                start = contentPadding.calculateStartPadding(layoutDirection),
                                end = contentPadding.calculateEndPadding(layoutDirection),
                            ),
                    ) {
                        Spacer(modifier = Modifier.height(contentPadding.calculateTopPadding() + 4.dp))

                        BestOfSection(
                            selectedCategory = tmdbExploreState.selectedBestOfCategory,
                            countryName = tmdbExploreState.countryName,
                            regionalAdjective = tmdbExploreState.regionalAdjective,
                            seriesItems = tmdbExploreState.bestOfSeries,
                            movieItems = tmdbExploreState.bestOfMovies,
                            starItems = tmdbExploreState.bestOfStars,
                            regionalMovieItems = tmdbExploreState.bestOfRegionalMovies,
                            regionalSeriesItems = tmdbExploreState.bestOfRegionalSeries,
                            enrichments = tmdbExploreState.bestOfEnrichments,
                            isRefreshing = tmdbExploreState.isRefreshingBestOf,
                            onSelectCategory = onSelectBestOfCategory,
                            onEnsureCardEnriched = onEnsureBestOfCardEnriched,
                            onRefresh = onRefreshBestOf,
                            onMediaClick = onTmdbMediaClick,
                            onActorClick = onTmdbActorClick,
                        )

                        Spacer(modifier = Modifier.height(contentPadding.calculateBottomPadding() + 48.dp))
                    }
                }

                ExploreSubMode.SAVED -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0xFF07080A))
                            .verticalScroll(savedScrollState)
                            .padding(
                                start = contentPadding.calculateStartPadding(layoutDirection),
                                end = contentPadding.calculateEndPadding(layoutDirection),
                            ),
                    ) {
                        Spacer(modifier = Modifier.height(contentPadding.calculateTopPadding() + 4.dp))

                        ExploreSavedSection(
                            onMediaClick = onTmdbMediaClick,
                            onBrowseExplore = onBrowseExploreFromSaved,
                        )

                        Spacer(modifier = Modifier.height(contentPadding.calculateBottomPadding() + 48.dp))
                    }
                }
            }
        }
    }

    tmdbExploreState.activeHighlightDetail?.let { activeHighlight ->
        HighlightDetailModal(
            highlight = activeHighlight,
            onDismiss = onCloseHighlightDetail,
            isLoadingDetails = tmdbExploreState.isLoadingHighlightDetail,
            relatedHighlights = tmdbExploreState.relatedHighlights,
            onSelectRelatedHighlight = onHighlightClick,
            onOpenTmdbTitle = onTmdbMediaClick,
        )
    }
}


private const val BillboardLoopMultiplier = 400
private const val ExploreHeroAdvanceMillis = 4500L
private const val ExploreHeroSlideMillis = 1050
private val ExploreHeroSlideEasing = CubicBezierEasing(0.32f, 0f, 0.15f, 1f)

/**
 * Mochy-Style Full-Bleed Hero Carousel for the Explore Tab:
 * - Full-bleed edge-to-edge backdrop with seamless top/bottom scrims (no card border)
 * - Automatic 4.5s advance with Mochy parallax media/text drift, matching Home's MochyHeroCarousel
 */
@Composable
fun JioHotstarHeroBillboard(
    items: List<ExploreItem>,
    onMediaClick: (Int, Boolean) -> Unit,
    modifier: Modifier = Modifier,
    topInsetPadding: androidx.compose.ui.unit.Dp = 0.dp,
) {
    val validItems = remember(items) {
        items.filter { it is ExploreItem.MovieItem || it is ExploreItem.TvShowItem }.take(8)
    }
    if (validItems.isEmpty()) return

    val screenHeight = LocalConfiguration.current.screenHeightDp.dp
    val heroHeightDp = (screenHeight * 0.56f).coerceIn(360.dp, 510.dp) + topInsetPadding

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

    if (isLooping && !isDragged) {
        LaunchedEffect(pagerState, totalItems, isDragged) {
            while (isActive) {
                snapshotFlow { pagerState.isScrollInProgress }.first { !it }
                delay(ExploreHeroAdvanceMillis)
                if (!isDragged && !pagerState.isScrollInProgress) {
                    val nextPage = if (pagerState.settledPage >= pageCount - 1) initialPage else pagerState.settledPage + 1
                    pagerState.animateScrollToPage(
                        page = nextPage,
                        animationSpec = tween(durationMillis = ExploreHeroSlideMillis, easing = ExploreHeroSlideEasing)
                    )
                }
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(heroHeightDp)
                .clip(RoundedCornerShape(0.dp))
        ) {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize()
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

                val pageOffset = ((page - pagerState.currentPage) - pagerState.currentPageOffsetFraction).coerceIn(-1f, 1f)

                val backdropImage = backdropPath ?: posterPath
                val backdropUrl = backdropImage?.let {
                    NetworkConfig.tmdbImageUrl(if (backdropPath != null) "w1280" else "w780", it)
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clickable { onMediaClick(id, isTv) }
                ) {
                    if (backdropUrl != null) {
                        AsyncImage(
                            model = backdropUrl,
                            contentDescription = title,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    val d = pageOffset.coerceIn(-1f, 1f)
                                    val scale = 1f + 0.36f * abs(d)
                                    scaleX = scale
                                    scaleY = scale
                                    translationX = d * size.width * 0.18f
                                },
                            contentScale = ContentScale.Crop
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.linearGradient(
                                        colors = listOf(Color(0xFF1A1B20), Color(0xFF07080A))
                                    )
                                )
                        )
                    }

                    // Mochy-calibrated multi-stop scrim melting seamlessly into top bar and #07080A obsidian surface
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .drawWithCache {
                                val scrim = Brush.verticalGradient(
                                    0.0f to Color(0xC007080A),
                                    0.22f to Color(0x6607080A),
                                    0.46f to Color(0x3D07080A),
                                    0.64f to Color(0x6607080A),
                                    0.86f to Color(0xEB07080A),
                                    1.0f to Color(0xFF07080A),
                                    startY = 0f,
                                    endY = size.height,
                                )
                                onDrawBehind { drawRect(scrim) }
                            }
                    )

                    // Foreground metadata & Mochy CTA with parallax text drift
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                val d = pageOffset
                                translationX = d * size.width * 0.60f
                                alpha = (1f - abs(d) * 1.9f).coerceIn(0f, 1f)
                            }
                    ) {
                        // Subtle Trending & Rating chips cleanly below the Explore top header
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = topInsetPadding + 8.dp, start = 18.dp, end = 18.dp)
                                .align(Alignment.TopCenter),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = Color.Black.copy(alpha = 0.42f),
                                border = BorderStroke(0.6.dp, Color.White.copy(alpha = 0.18f))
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
                                    color = Color.Black.copy(alpha = 0.45f),
                                    border = BorderStroke(0.6.dp, Color(0xFFFFC107).copy(alpha = 0.40f))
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

                        // Bottom Content: Eyebrow, Title, Overview & Mochy 34dp Pill CTA
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .align(Alignment.BottomStart)
                                .padding(horizontal = 20.dp, vertical = 18.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            val year = releaseDate?.take(4)?.takeIf { it.isNotBlank() }
                            val eyebrow = if (year != null) {
                                "${if (isTv) "SERIES" else "MOVIE"} • $year"
                            } else {
                                if (isTv) "SERIES" else "MOVIE"
                            }

                            Text(
                                text = eyebrow,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.8.sp,
                                color = Color.White.copy(alpha = 0.78f)
                            )

                            Text(
                                text = title,
                                style = MaterialTheme.typography.headlineSmall.copy(
                                    fontSize = 24.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    lineHeight = 28.sp,
                                    letterSpacing = (-0.3).sp
                                ),
                                color = Color.White,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )

                            if (!overview.isNullOrBlank()) {
                                Text(
                                    text = overview,
                                    fontSize = 12.5.sp,
                                    color = Color.White.copy(alpha = 0.75f),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    lineHeight = 17.sp
                                )
                            }

                            Spacer(modifier = Modifier.height(4.dp))

                            Box(
                                modifier = Modifier
                                    .height(34.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.86f))
                                    .clickable { onMediaClick(id, isTv) }
                                    .padding(horizontal = 16.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.PlayArrow,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                        tint = Color(0xFF1F1F1F)
                                    )
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text(
                                        text = "View Details",
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.sp,
                                        color = Color(0xFF1F1F1F)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Sleek Mochy indicator strip below full-bleed hero
        if (totalItems > 1) {
            Spacer(modifier = Modifier.height(8.dp))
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
                    val indicatorColor = if (isSelected) Color.White else Color.White.copy(alpha = 0.28f)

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
                                        animationSpec = tween(durationMillis = 680, easing = ExploreHeroSlideEasing)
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
                                .width(136.dp)
                                .clickable { onActorClick(item.id) }
                        ) {
                            val imageUrl = item.profilePath?.let { dev.roxy.kryptonplayer.core.data.network.NetworkConfig.tmdbImageUrl("w342", it) }
                            if (imageUrl != null) {
                                AsyncImage(
                                    model = imageUrl,
                                    contentDescription = item.name,
                                    modifier = Modifier
                                        .size(124.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.surfaceVariant)
                                        .border(2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f), CircleShape),
                                    contentScale = ContentScale.Crop
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(124.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                        .border(2.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f), CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = item.name.take(2),
                                        style = MaterialTheme.typography.headlineSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = item.name,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center
                            )
                            if (item.department != null) {
                                Text(
                                    text = item.department,
                                    fontSize = 12.sp,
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


