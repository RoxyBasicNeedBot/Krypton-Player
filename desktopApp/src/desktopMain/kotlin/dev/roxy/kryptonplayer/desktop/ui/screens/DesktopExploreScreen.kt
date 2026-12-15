package dev.roxy.kryptonplayer.desktop.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import dev.roxy.kryptonplayer.desktop.core.DesktopNetworkConfig
import dev.roxy.kryptonplayer.desktop.core.ImdbTitle
import dev.roxy.kryptonplayer.desktop.core.TmdbEpisode
import dev.roxy.kryptonplayer.desktop.core.TmdbMovie
import dev.roxy.kryptonplayer.desktop.core.TmdbMovieDetails
import dev.roxy.kryptonplayer.desktop.core.TmdbPerson
import dev.roxy.kryptonplayer.desktop.core.TmdbPersonDetails
import dev.roxy.kryptonplayer.desktop.core.TmdbTvSeasonDetails
import dev.roxy.kryptonplayer.desktop.core.TmdbTvShow
import dev.roxy.kryptonplayer.desktop.core.TmdbTvShowDetails
import dev.roxy.kryptonplayer.desktop.core.safeResults
import dev.roxy.kryptonplayer.desktop.resources.Res
import dev.roxy.kryptonplayer.desktop.resources.ic_imdb_logo
import dev.roxy.kryptonplayer.desktop.resources.ic_tmdb_logo
import dev.roxy.kryptonplayer.desktop.ui.DesktopLottieSticker
import dev.roxy.kryptonplayer.desktop.ui.LocalDesktopContainer
import dev.roxy.kryptonplayer.desktop.ui.MochiPalette
import dev.roxy.kryptonplayer.desktop.ui.MochiPillButton
import dev.roxy.kryptonplayer.desktop.ui.openUrlInBrowser
import java.util.Locale
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource

enum class DesktopExploreCategory(val title: String) {
    TRENDING_MOVIES("Trending Movies"),
    POPULAR_MOVIES("Popular Movies"),
    TRENDING_TV("Trending TV Shows"),
    POPULAR_TV("Popular TV Series"),
    TOP_RATED_MOVIES("Top Rated Movies"),
    TOP_RATED_TV("Top Rated TV"),
    UPCOMING_MOVIES("Upcoming Releases"),
    POPULAR_STARS("Popular Stars"),
}

sealed interface DesktopExploreItem {
    val uniqueKey: String

    data class Movie(val movie: TmdbMovie) : DesktopExploreItem {
        override val uniqueKey: String = "m_${movie.id}"
    }

    data class TvShow(val show: TmdbTvShow) : DesktopExploreItem {
        override val uniqueKey: String = "t_${show.id}"
    }

    data class Person(val person: TmdbPerson) : DesktopExploreItem {
        override val uniqueKey: String = "p_${person.id}"
    }
}

sealed interface DesktopExploreNavTarget {
    data object Home : DesktopExploreNavTarget
    data class SeeAll(val category: DesktopExploreCategory) : DesktopExploreNavTarget
    data class MediaDetail(val id: Int, val isTv: Boolean) : DesktopExploreNavTarget
    data class ActorDetail(val personId: Int) : DesktopExploreNavTarget
}

@Composable
fun DesktopExploreScreen(
    bottomContentPadding: Dp,
    onSearchInCloud: (String) -> Unit,
    externalTarget: DesktopExploreNavTarget? = null,
    onConsumeExternalTarget: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val container = LocalDesktopContainer.current
    val scope = rememberCoroutineScope()

    val backStack = remember { mutableStateListOf<DesktopExploreNavTarget>(DesktopExploreNavTarget.Home) }
    LaunchedEffect(externalTarget) {
        if (externalTarget != null) {
            backStack.add(externalTarget)
            onConsumeExternalTarget()
        }
    }

    var isLoading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }

    var trendingMovies by remember { mutableStateOf<List<TmdbMovie>>(emptyList()) }
    var popularMovies by remember { mutableStateOf<List<TmdbMovie>>(emptyList()) }
    var trendingTv by remember { mutableStateOf<List<TmdbTvShow>>(emptyList()) }
    var popularTv by remember { mutableStateOf<List<TmdbTvShow>>(emptyList()) }
    var topRatedMovies by remember { mutableStateOf<List<TmdbMovie>>(emptyList()) }
    var topRatedTv by remember { mutableStateOf<List<TmdbTvShow>>(emptyList()) }
    var upcomingMovies by remember { mutableStateOf<List<TmdbMovie>>(emptyList()) }
    var popularStars by remember { mutableStateOf<List<TmdbPerson>>(emptyList()) }

    val categoryPages = remember { mutableMapOf<DesktopExploreCategory, Int>() }
    var isLoadingMore by remember { mutableStateOf(false) }

    fun loadAllShelves() {
        scope.launch {
            isLoading = true
            loadError = null
            runCatching {
                coroutineScope {
                    val trM = async { container.network.tmdbApi.getTrendingMovies(1).safeResults() }
                    val popM = async { container.network.tmdbApi.getPopularMovies(1).safeResults() }
                    val trTv = async { container.network.tmdbApi.getTrendingTvShows(1).safeResults() }
                    val popTv = async { container.network.tmdbApi.getPopularTvShows(1).safeResults() }
                    val topM = async { container.network.tmdbApi.getTopRatedMovies(1).safeResults() }
                    val topTv = async { container.network.tmdbApi.getTopRatedTvShows(1).safeResults() }
                    val upM = async { container.network.tmdbApi.getUpcomingMovies(1).safeResults() }
                    val stars = async { container.network.tmdbApi.getPopularPeople(1).safeResults() }

                    trendingMovies = trM.await()
                    popularMovies = popM.await()
                    trendingTv = trTv.await()
                    popularTv = popTv.await()
                    topRatedMovies = topM.await()
                    topRatedTv = topTv.await()
                    upcomingMovies = upM.await()
                    popularStars = stars.await()
                }
            }.onFailure { err ->
                loadError = err.message ?: "Unable to connect to TMDb metadata gateway"
            }
            isLoading = false
        }
    }

    LaunchedEffect(Unit) {
        loadAllShelves()
    }

    fun loadMoreForCategory(category: DesktopExploreCategory) {
        if (isLoadingMore) return
        isLoadingMore = true
        val nextPage = (categoryPages[category] ?: 1) + 1
        scope.launch {
            runCatching {
                when (category) {
                    DesktopExploreCategory.TRENDING_MOVIES -> {
                        val more = container.network.tmdbApi.getTrendingMovies(nextPage).safeResults()
                        trendingMovies = (trendingMovies + more).distinctBy { it.id }
                    }
                    DesktopExploreCategory.POPULAR_MOVIES -> {
                        val more = container.network.tmdbApi.getPopularMovies(nextPage).safeResults()
                        popularMovies = (popularMovies + more).distinctBy { it.id }
                    }
                    DesktopExploreCategory.TRENDING_TV -> {
                        val more = container.network.tmdbApi.getTrendingTvShows(nextPage).safeResults()
                        trendingTv = (trendingTv + more).distinctBy { it.id }
                    }
                    DesktopExploreCategory.POPULAR_TV -> {
                        val more = container.network.tmdbApi.getPopularTvShows(nextPage).safeResults()
                        popularTv = (popularTv + more).distinctBy { it.id }
                    }
                    DesktopExploreCategory.TOP_RATED_MOVIES -> {
                        val more = container.network.tmdbApi.getTopRatedMovies(nextPage).safeResults()
                        topRatedMovies = (topRatedMovies + more).distinctBy { it.id }
                    }
                    DesktopExploreCategory.TOP_RATED_TV -> {
                        val more = container.network.tmdbApi.getTopRatedTvShows(nextPage).safeResults()
                        topRatedTv = (topRatedTv + more).distinctBy { it.id }
                    }
                    DesktopExploreCategory.UPCOMING_MOVIES -> {
                        val more = container.network.tmdbApi.getUpcomingMovies(nextPage).safeResults()
                        upcomingMovies = (upcomingMovies + more).distinctBy { it.id }
                    }
                    DesktopExploreCategory.POPULAR_STARS -> {
                        val more = container.network.tmdbApi.getPopularPeople(nextPage).safeResults()
                        popularStars = (popularStars + more).distinctBy { it.id }
                    }
                }
                categoryPages[category] = nextPage
            }
            isLoadingMore = false
        }
    }

    fun popBack() {
        if (backStack.size > 1) {
            backStack.removeAt(backStack.lastIndex)
        }
    }

    val currentTarget = backStack.lastOrNull() ?: DesktopExploreNavTarget.Home

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MochiPalette.ExploreCanvas),
    ) {
        when (currentTarget) {
            is DesktopExploreNavTarget.Home -> {
                when {
                    isLoading && popularMovies.isEmpty() && trendingMovies.isEmpty() -> {
                        ExploreLoadingSkeleton()
                    }
                    loadError != null && popularMovies.isEmpty() && trendingMovies.isEmpty() -> {
                        ExploreErrorView(
                            errorMessage = loadError.orEmpty(),
                            onRetry = { loadAllShelves() },
                        )
                    }
                    else -> {
                        val scrollState = rememberScrollState()
                        Box(modifier = Modifier.fillMaxSize()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(scrollState)
                                    .padding(end = 10.dp),
                            ) {
                                val billboard = remember(trendingMovies, popularMovies) {
                                    (trendingMovies + popularMovies).distinctBy { it.id }.take(8)
                                }
                                if (billboard.isNotEmpty()) {
                                    ExploreHeroBillboard(
                                        items = billboard,
                                        onViewDetails = { movieId ->
                                            backStack.add(DesktopExploreNavTarget.MediaDetail(movieId, isTv = false))
                                        },
                                        onSearchInCloud = onSearchInCloud,
                                    )
                                }

                                Spacer(modifier = Modifier.height(14.dp))

                                ExploreShelfSection(
                                    title = DesktopExploreCategory.TRENDING_MOVIES.title,
                                    items = trendingMovies.map { DesktopExploreItem.Movie(it) },
                                    onSeeAll = { backStack.add(DesktopExploreNavTarget.SeeAll(DesktopExploreCategory.TRENDING_MOVIES)) },
                                    onMediaClick = { id, isTv -> backStack.add(DesktopExploreNavTarget.MediaDetail(id, isTv)) },
                                    onPersonClick = { id -> backStack.add(DesktopExploreNavTarget.ActorDetail(id)) },
                                )
                                ExploreShelfSection(
                                    title = DesktopExploreCategory.POPULAR_MOVIES.title,
                                    items = popularMovies.map { DesktopExploreItem.Movie(it) },
                                    onSeeAll = { backStack.add(DesktopExploreNavTarget.SeeAll(DesktopExploreCategory.POPULAR_MOVIES)) },
                                    onMediaClick = { id, isTv -> backStack.add(DesktopExploreNavTarget.MediaDetail(id, isTv)) },
                                    onPersonClick = { id -> backStack.add(DesktopExploreNavTarget.ActorDetail(id)) },
                                )
                                ExploreShelfSection(
                                    title = DesktopExploreCategory.TRENDING_TV.title,
                                    items = trendingTv.map { DesktopExploreItem.TvShow(it) },
                                    onSeeAll = { backStack.add(DesktopExploreNavTarget.SeeAll(DesktopExploreCategory.TRENDING_TV)) },
                                    onMediaClick = { id, isTv -> backStack.add(DesktopExploreNavTarget.MediaDetail(id, isTv)) },
                                    onPersonClick = { id -> backStack.add(DesktopExploreNavTarget.ActorDetail(id)) },
                                )
                                ExploreShelfSection(
                                    title = DesktopExploreCategory.POPULAR_TV.title,
                                    items = popularTv.map { DesktopExploreItem.TvShow(it) },
                                    onSeeAll = { backStack.add(DesktopExploreNavTarget.SeeAll(DesktopExploreCategory.POPULAR_TV)) },
                                    onMediaClick = { id, isTv -> backStack.add(DesktopExploreNavTarget.MediaDetail(id, isTv)) },
                                    onPersonClick = { id -> backStack.add(DesktopExploreNavTarget.ActorDetail(id)) },
                                )
                                ExploreShelfSection(
                                    title = DesktopExploreCategory.TOP_RATED_MOVIES.title,
                                    items = topRatedMovies.map { DesktopExploreItem.Movie(it) },
                                    onSeeAll = { backStack.add(DesktopExploreNavTarget.SeeAll(DesktopExploreCategory.TOP_RATED_MOVIES)) },
                                    onMediaClick = { id, isTv -> backStack.add(DesktopExploreNavTarget.MediaDetail(id, isTv)) },
                                    onPersonClick = { id -> backStack.add(DesktopExploreNavTarget.ActorDetail(id)) },
                                )
                                ExploreShelfSection(
                                    title = DesktopExploreCategory.TOP_RATED_TV.title,
                                    items = topRatedTv.map { DesktopExploreItem.TvShow(it) },
                                    onSeeAll = { backStack.add(DesktopExploreNavTarget.SeeAll(DesktopExploreCategory.TOP_RATED_TV)) },
                                    onMediaClick = { id, isTv -> backStack.add(DesktopExploreNavTarget.MediaDetail(id, isTv)) },
                                    onPersonClick = { id -> backStack.add(DesktopExploreNavTarget.ActorDetail(id)) },
                                )
                                ExploreShelfSection(
                                    title = DesktopExploreCategory.UPCOMING_MOVIES.title,
                                    items = upcomingMovies.map { DesktopExploreItem.Movie(it) },
                                    onSeeAll = { backStack.add(DesktopExploreNavTarget.SeeAll(DesktopExploreCategory.UPCOMING_MOVIES)) },
                                    onMediaClick = { id, isTv -> backStack.add(DesktopExploreNavTarget.MediaDetail(id, isTv)) },
                                    onPersonClick = { id -> backStack.add(DesktopExploreNavTarget.ActorDetail(id)) },
                                )
                                ExploreShelfSection(
                                    title = DesktopExploreCategory.POPULAR_STARS.title,
                                    items = popularStars.map { DesktopExploreItem.Person(it) },
                                    onSeeAll = { backStack.add(DesktopExploreNavTarget.SeeAll(DesktopExploreCategory.POPULAR_STARS)) },
                                    onMediaClick = { id, isTv -> backStack.add(DesktopExploreNavTarget.MediaDetail(id, isTv)) },
                                    onPersonClick = { id -> backStack.add(DesktopExploreNavTarget.ActorDetail(id)) },
                                )

                                Spacer(modifier = Modifier.height(bottomContentPadding))
                            }
                            VerticalScrollbar(
                                adapter = rememberScrollbarAdapter(scrollState),
                                modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
                            )
                        }
                    }
                }
            }

            is DesktopExploreNavTarget.SeeAll -> {
                val cat = currentTarget.category
                val items = when (cat) {
                    DesktopExploreCategory.TRENDING_MOVIES -> trendingMovies.map { DesktopExploreItem.Movie(it) }
                    DesktopExploreCategory.POPULAR_MOVIES -> popularMovies.map { DesktopExploreItem.Movie(it) }
                    DesktopExploreCategory.TRENDING_TV -> trendingTv.map { DesktopExploreItem.TvShow(it) }
                    DesktopExploreCategory.POPULAR_TV -> popularTv.map { DesktopExploreItem.TvShow(it) }
                    DesktopExploreCategory.TOP_RATED_MOVIES -> topRatedMovies.map { DesktopExploreItem.Movie(it) }
                    DesktopExploreCategory.TOP_RATED_TV -> topRatedTv.map { DesktopExploreItem.TvShow(it) }
                    DesktopExploreCategory.UPCOMING_MOVIES -> upcomingMovies.map { DesktopExploreItem.Movie(it) }
                    DesktopExploreCategory.POPULAR_STARS -> popularStars.map { DesktopExploreItem.Person(it) }
                }

                ExploreSeeAllGrid(
                    title = cat.title,
                    items = items,
                    isLoadingMore = isLoadingMore,
                    bottomContentPadding = bottomContentPadding,
                    onBack = { popBack() },
                    onLoadMore = { loadMoreForCategory(cat) },
                    onMediaClick = { id, isTv -> backStack.add(DesktopExploreNavTarget.MediaDetail(id, isTv)) },
                    onPersonClick = { id -> backStack.add(DesktopExploreNavTarget.ActorDetail(id)) },
                )
            }

            is DesktopExploreNavTarget.MediaDetail -> {
                ExploreMediaDetailView(
                    mediaId = currentTarget.id,
                    isTv = currentTarget.isTv,
                    bottomContentPadding = bottomContentPadding,
                    onBack = { popBack() },
                    onMediaClick = { id, tv -> backStack.add(DesktopExploreNavTarget.MediaDetail(id, tv)) },
                    onPersonClick = { id -> backStack.add(DesktopExploreNavTarget.ActorDetail(id)) },
                    onSearchInCloud = onSearchInCloud,
                )
            }

            is DesktopExploreNavTarget.ActorDetail -> {
                ExploreActorDetailView(
                    personId = currentTarget.personId,
                    bottomContentPadding = bottomContentPadding,
                    onBack = { popBack() },
                    onMediaClick = { id, tv -> backStack.add(DesktopExploreNavTarget.MediaDetail(id, tv)) },
                )
            }
        }
    }
}

@Composable
private fun ExploreHeroBillboard(
    items: List<TmdbMovie>,
    onViewDetails: (Int) -> Unit,
    onSearchInCloud: (String) -> Unit,
) {
    val pagerState = rememberPagerState(pageCount = { items.size })
    val scope = rememberCoroutineScope()

    LaunchedEffect(items.size) {
        if (items.size <= 1) return@LaunchedEffect
        while (true) {
            delay(4800L)
            if (!pagerState.isScrollInProgress) {
                pagerState.animateScrollToPage((pagerState.currentPage + 1) % items.size)
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(400.dp),
    ) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
        ) { page ->
            val movie = items[page]
            val imagePath = movie.backdrop_path ?: movie.poster_path
            val backdropUrl = DesktopNetworkConfig.tmdbImageUrl(
                size = if (movie.backdrop_path != null) "w1280" else "w780",
                path = imagePath,
            )

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerHoverIcon(PointerIcon.Hand)
                    .clickable { onViewDetails(movie.id) },
            ) {
                if (backdropUrl.isNotBlank()) {
                    AsyncImage(
                        model = backdropUrl,
                        contentDescription = movie.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                // Multi-stop vertical gradient scrim melting into #07090E
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0.00f to Color(0x9907090E),
                                0.35f to Color(0x2807090E),
                                0.65f to Color(0xAA07090E),
                                0.88f to Color(0xED07090E),
                                1.00f to MochiPalette.ExploreCanvas,
                            ),
                        ),
                )

                // Left-to-right readability vignette
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.horizontalGradient(
                                0.00f to Color(0xCC07090E),
                                0.55f to Color(0x4407090E),
                                1.00f to Color.Transparent,
                            ),
                        ),
                )

                // Trending badge + Star rating at top
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 28.dp, vertical = 20.dp)
                        .align(Alignment.TopCenter),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = Color.Black.copy(alpha = 0.50f),
                        border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.18f)),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFFFF4D6D)),
                            )
                            Text(
                                text = "#${page + 1} TRENDING MOVIE",
                                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.sp),
                                color = Color.White,
                            )
                        }
                    }

                    if (movie.vote_average > 0.0) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = Color.Black.copy(alpha = 0.55f),
                            border = BorderStroke(0.8.dp, MochiPalette.RatingGold.copy(alpha = 0.45f)),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Star,
                                    contentDescription = null,
                                    tint = Color(0xFFFFC107),
                                    modifier = Modifier.size(14.dp),
                                )
                                Text(
                                    text = String.format(Locale.US, "%.1f", movie.vote_average),
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = Color.White,
                                )
                            }
                        }
                    }
                }

                // Bottom-left Title, Overview & White CTA Pill
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth(0.68f)
                        .padding(start = 28.dp, end = 28.dp, bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = movie.title,
                        style = MaterialTheme.typography.headlineLarge.copy(fontSize = 30.sp),
                        color = Color.White,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    movie.release_date?.take(4)?.takeIf { it.isNotBlank() }?.let { yr ->
                        Text(
                            text = "$yr • Featured on TMDb",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White.copy(alpha = 0.72f),
                        )
                    }
                    movie.overview?.takeIf { it.isNotBlank() }?.let { overview ->
                        Text(
                            text = overview,
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White.copy(alpha = 0.80f),
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = { onViewDetails(movie.id) },
                            shape = RoundedCornerShape(50),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color.White,
                                contentColor = Color(0xFF07090E),
                            ),
                            modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("View Details", fontWeight = FontWeight.SemiBold)
                        }
                        OutlinedButton(
                            onClick = { onSearchInCloud(movie.title) },
                            shape = RoundedCornerShape(50),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.28f)),
                            modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                        ) {
                            Icon(Icons.Rounded.Cloud, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Search in Cloud", color = Color.White)
                        }
                    }
                }
            }
        }

        // Bottom-right Carousel Arrows & Dots
        Row(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(24.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            repeat(items.size) { idx ->
                val active = pagerState.currentPage == idx
                Box(
                    modifier = Modifier
                        .height(6.dp)
                        .width(if (active) 20.dp else 6.dp)
                        .clip(CircleShape)
                        .background(if (active) Color.White else Color.White.copy(alpha = 0.30f))
                        .pointerHoverIcon(PointerIcon.Hand)
                        .clickable { scope.launch { pagerState.animateScrollToPage(idx) } },
                )
            }
            Spacer(modifier = Modifier.width(6.dp))
            IconButton(
                onClick = {
                    scope.launch {
                        pagerState.animateScrollToPage((pagerState.currentPage - 1 + items.size) % items.size)
                    }
                },
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.6f))
                    .pointerHoverIcon(PointerIcon.Hand),
            ) {
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, contentDescription = "Previous", tint = Color.White)
            }
            IconButton(
                onClick = {
                    scope.launch {
                        pagerState.animateScrollToPage((pagerState.currentPage + 1) % items.size)
                    }
                },
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.6f))
                    .pointerHoverIcon(PointerIcon.Hand),
            ) {
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = "Next", tint = Color.White)
            }
        }
    }
}

@Composable
private fun ExploreShelfSection(
    title: String,
    items: List<DesktopExploreItem>,
    onSeeAll: () -> Unit,
    onMediaClick: (Int, Boolean) -> Unit,
    onPersonClick: (Int) -> Unit,
) {
    if (items.isEmpty()) return
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 18.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge.copy(fontSize = 18.sp),
                color = Color.White,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                IconButton(
                    onClick = {
                        scope.launch {
                            val target = (listState.firstVisibleItemIndex - 3).coerceAtLeast(0)
                            listState.animateScrollToItem(target)
                        }
                    },
                    modifier = Modifier.size(28.dp).pointerHoverIcon(PointerIcon.Hand),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                        contentDescription = "Scroll Left",
                        tint = MochiPalette.OnSurfaceVariant,
                    )
                }
                IconButton(
                    onClick = {
                        scope.launch {
                            val target = (listState.firstVisibleItemIndex + 3).coerceAtMost(items.lastIndex)
                            listState.animateScrollToItem(target)
                        }
                    },
                    modifier = Modifier.size(28.dp).pointerHoverIcon(PointerIcon.Hand),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = "Scroll Right",
                        tint = MochiPalette.OnSurfaceVariant,
                    )
                }
                TextButton(
                    onClick = onSeeAll,
                    modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                ) {
                    Text("See All", color = Color.White.copy(alpha = 0.85f), fontWeight = FontWeight.Medium)
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.85f),
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }

        LazyRow(
            state = listState,
            contentPadding = PaddingValues(horizontal = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(items, key = { it.uniqueKey }) { item ->
                when (item) {
                    is DesktopExploreItem.Movie -> TmdbPosterCard(
                        title = item.movie.title,
                        posterPath = item.movie.poster_path,
                        rating = item.movie.vote_average,
                        year = item.movie.release_date?.take(4),
                        onClick = { onMediaClick(item.movie.id, false) },
                    )
                    is DesktopExploreItem.TvShow -> TmdbPosterCard(
                        title = item.show.name,
                        posterPath = item.show.poster_path,
                        rating = item.show.vote_average,
                        year = item.show.first_air_date?.take(4),
                        onClick = { onMediaClick(item.show.id, true) },
                    )
                    is DesktopExploreItem.Person -> TmdbPersonCard(
                        name = item.person.name,
                        profilePath = item.person.profile_path,
                        department = item.person.known_for_department,
                        onClick = { onPersonClick(item.person.id) },
                    )
                }
            }
        }
    }
}

@Composable
private fun TmdbPosterCard(
    title: String,
    posterPath: String?,
    rating: Double,
    year: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()

    Column(
        modifier = modifier
            .width(154.dp)
            .clip(RoundedCornerShape(14.dp))
            .hoverable(interactionSource)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(14.dp))
                .background(MochiPalette.Container)
                .border(
                    width = if (isHovered) 1.5.dp else 1.dp,
                    color = if (isHovered) Color.White.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.08f),
                    shape = RoundedCornerShape(14.dp),
                ),
        ) {
            val url = DesktopNetworkConfig.tmdbImageUrl("w500", posterPath)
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
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Star,
                            contentDescription = null,
                            tint = Color(0xFFFFC107),
                            modifier = Modifier.size(11.dp),
                        )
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
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium),
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        year?.takeIf { it.isNotBlank() }?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                color = MochiPalette.OnSurfaceVariant,
            )
        }
    }
}

@Composable
private fun TmdbPersonCard(
    name: String,
    profilePath: String?,
    department: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()

    Column(
        modifier = modifier
            .width(128.dp)
            .hoverable(interactionSource)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(116.dp)
                .clip(CircleShape)
                .background(MochiPalette.Container)
                .border(
                    width = if (isHovered) 2.dp else 1.dp,
                    color = if (isHovered) Color.White.copy(alpha = 0.6f) else Color.White.copy(alpha = 0.14f),
                    shape = CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            val url = DesktopNetworkConfig.tmdbImageUrl("w342", profilePath)
            if (url.isNotBlank()) {
                AsyncImage(
                    model = url,
                    contentDescription = name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Text(
                    text = name.take(1).uppercase(Locale.ROOT),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MochiPalette.OnSurfaceVariant,
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = name,
            style = MaterialTheme.typography.titleSmall.copy(fontSize = 13.sp),
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        department?.takeIf { it.isNotBlank() }?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                color = MochiPalette.OnSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ExploreSeeAllGrid(
    title: String,
    items: List<DesktopExploreItem>,
    isLoadingMore: Boolean,
    bottomContentPadding: Dp,
    onBack: () -> Unit,
    onLoadMore: () -> Unit,
    onMediaClick: (Int, Boolean) -> Unit,
    onPersonClick: (Int) -> Unit,
) {
    val gridState = rememberLazyGridState()
    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
        Spacer(modifier = Modifier.height(12.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            MochiPillButton(
                text = "Back",
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                onClick = onBack,
            )
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                color = Color.White,
            )
        }
        Spacer(modifier = Modifier.height(14.dp))
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 158.dp),
                state = gridState,
                modifier = Modifier.fillMaxSize().padding(end = 10.dp),
                contentPadding = PaddingValues(bottom = bottomContentPadding),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                items(items, key = { it.uniqueKey }) { item ->
                    when (item) {
                        is DesktopExploreItem.Movie -> TmdbPosterCard(
                            title = item.movie.title,
                            posterPath = item.movie.poster_path,
                            rating = item.movie.vote_average,
                            year = item.movie.release_date?.take(4),
                            onClick = { onMediaClick(item.movie.id, false) },
                        )
                        is DesktopExploreItem.TvShow -> TmdbPosterCard(
                            title = item.show.name,
                            posterPath = item.show.poster_path,
                            rating = item.show.vote_average,
                            year = item.show.first_air_date?.take(4),
                            onClick = { onMediaClick(item.show.id, true) },
                        )
                        is DesktopExploreItem.Person -> TmdbPersonCard(
                            name = item.person.name,
                            profilePath = item.person.profile_path,
                            department = item.person.known_for_department,
                            onClick = { onPersonClick(item.person.id) },
                        )
                    }
                }

                item(span = { GridItemSpan(maxLineSpan) }) {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (isLoadingMore) {
                            CircularProgressIndicator(color = Color.White, modifier = Modifier.size(28.dp))
                        } else {
                            OutlinedButton(
                                onClick = onLoadMore,
                                shape = RoundedCornerShape(50),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
                                modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                            ) {
                                Text("Load More", color = Color.White)
                            }
                        }
                    }
                }
            }
            VerticalScrollbar(
                adapter = rememberScrollbarAdapter(gridState),
                modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExploreMediaDetailView(
    mediaId: Int,
    isTv: Boolean,
    bottomContentPadding: Dp,
    onBack: () -> Unit,
    onMediaClick: (Int, Boolean) -> Unit,
    onPersonClick: (Int) -> Unit,
    onSearchInCloud: (String) -> Unit,
) {
    val container = LocalDesktopContainer.current
    var movieDetails by remember { mutableStateOf<TmdbMovieDetails?>(null) }
    var tvDetails by remember { mutableStateOf<TmdbTvShowDetails?>(null) }
    var imdbTitle by remember { mutableStateOf<ImdbTitle?>(null) }
    var selectedSeasonNumber by remember { mutableIntStateOf(1) }
    var seasonDetails by remember { mutableStateOf<TmdbTvSeasonDetails?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(mediaId, isTv) {
        isLoading = true
        errorMsg = null
        movieDetails = null
        tvDetails = null
        imdbTitle = null
        seasonDetails = null
        runCatching {
            if (isTv) {
                val tv = container.network.tmdbApi.getTvShowDetails(mediaId)
                tvDetails = tv
                val firstSeason = tv.seasons?.firstOrNull { it.season_number > 0 }?.season_number ?: 1
                selectedSeasonNumber = firstSeason
                val imdbId = tv.external_ids?.imdb_id
                if (!imdbId.isNullOrBlank()) {
                    imdbTitle = runCatching { container.network.imdbApi.getTitle(imdbId) }.getOrNull()
                }
            } else {
                val mv = container.network.tmdbApi.getMovieDetails(mediaId)
                movieDetails = mv
                val imdbId = mv.imdb_id ?: mv.external_ids?.imdb_id
                if (!imdbId.isNullOrBlank()) {
                    imdbTitle = runCatching { container.network.imdbApi.getTitle(imdbId) }.getOrNull()
                }
            }
        }.onFailure { err ->
            errorMsg = err.message ?: "Failed to load details"
        }
        isLoading = false
    }

    LaunchedEffect(mediaId, isTv, selectedSeasonNumber) {
        if (isTv && tvDetails != null) {
            seasonDetails = runCatching {
                container.network.tmdbApi.getTvSeasonDetails(mediaId, selectedSeasonNumber)
            }.getOrNull()
        }
    }

    if (isLoading) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = Color.White)
        }
        return
    }

    if (errorMsg != null || (movieDetails == null && tvDetails == null)) {
        Column(
            modifier = Modifier.fillMaxSize().padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(errorMsg ?: "Details unavailable", color = Color.White)
            Spacer(modifier = Modifier.height(12.dp))
            MochiPillButton(text = "Back", icon = Icons.AutoMirrored.Rounded.ArrowBack, onClick = onBack)
        }
        return
    }

    val title = movieDetails?.title ?: tvDetails?.name.orEmpty()
    val backdropPath = movieDetails?.backdrop_path ?: tvDetails?.backdrop_path
    val posterPath = movieDetails?.poster_path ?: tvDetails?.poster_path
    val overview = movieDetails?.overview ?: tvDetails?.overview.orEmpty()
    val tagline = movieDetails?.tagline ?: tvDetails?.tagline
    val genres = movieDetails?.genres ?: tvDetails?.genres.orEmpty()
    val releaseYear = (movieDetails?.release_date ?: tvDetails?.first_air_date)?.take(4).orEmpty()
    val runtimeMin = movieDetails?.runtime ?: tvDetails?.episode_run_time?.firstOrNull()
    val tmdbRating = movieDetails?.vote_average ?: tvDetails?.vote_average ?: 0.0
    val cast = (movieDetails?.credits?.cast ?: tvDetails?.credits?.cast).orEmpty()
    val videos = (movieDetails?.videos?.results ?: tvDetails?.videos?.results).orEmpty()
    val trailerKey = videos.firstOrNull {
        it.site.equals("YouTube", ignoreCase = true) && it.type.equals("Trailer", ignoreCase = true)
    }?.key ?: videos.firstOrNull { it.site.equals("YouTube", ignoreCase = true) }?.key
    val images = (movieDetails?.images?.backdrops ?: tvDetails?.images?.backdrops).orEmpty()
    val watchProviders = movieDetails?.watch_providers?.results ?: tvDetails?.watch_providers?.results
    val usProviders = watchProviders?.get("US") ?: watchProviders?.get("IN") ?: watchProviders?.values?.firstOrNull()

    val scrollState = rememberScrollState()
    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(end = 10.dp),
        ) {
            // Backdrop Hero
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(360.dp),
            ) {
                val heroUrl = DesktopNetworkConfig.tmdbImageUrl("w1280", backdropPath ?: posterPath)
                if (heroUrl.isNotBlank()) {
                    AsyncImage(
                        model = heroUrl,
                        contentDescription = title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0f to Color(0x8807090E),
                                0.55f to Color(0xAA07090E),
                                1f to MochiPalette.ExploreCanvas,
                            ),
                        ),
                )

                MochiPillButton(
                    text = "Back",
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    onClick = onBack,
                    modifier = Modifier.align(Alignment.TopStart).padding(20.dp),
                )

                Row(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .padding(horizontal = 28.dp, vertical = 18.dp),
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    val posterUrl = DesktopNetworkConfig.tmdbImageUrl("w500", posterPath)
                    if (posterUrl.isNotBlank()) {
                        AsyncImage(
                            model = posterUrl,
                            contentDescription = title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .width(136.dp)
                                .aspectRatio(2f / 3f)
                                .clip(RoundedCornerShape(14.dp))
                                .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(14.dp)),
                        )
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.headlineLarge.copy(fontSize = 28.sp),
                            color = Color.White,
                        )
                        if (!tagline.isNullOrBlank()) {
                            Text(
                                text = tagline,
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.White.copy(alpha = 0.72f),
                            )
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (releaseYear.isNotBlank()) {
                                Text(releaseYear, color = MochiPalette.OnSurfaceVariant, style = MaterialTheme.typography.labelMedium)
                            }
                            if (runtimeMin != null && runtimeMin > 0) {
                                Text("• ${runtimeMin}m", color = MochiPalette.OnSurfaceVariant, style = MaterialTheme.typography.labelMedium)
                            }
                            // TMDB Badge
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = Color(0xFF032541),
                                border = BorderStroke(1.dp, Color(0xFF01D277).copy(alpha = 0.5f)),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                ) {
                                    Icon(
                                        painter = painterResource(Res.drawable.ic_tmdb_logo),
                                        contentDescription = "TMDB",
                                        tint = Color(0xFF01D277),
                                        modifier = Modifier.size(14.dp),
                                    )
                                    Text(
                                        text = "${(tmdbRating * 10).toInt()}%",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White,
                                    )
                                }
                            }
                            // IMDb Badge (live IMDb rating if loaded, fallback TMDB score)
                            val imdbScore = imdbTitle?.rating?.aggregateRating ?: tmdbRating
                            if (imdbScore > 0.0) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = Color(0xFF1E1E24),
                                    border = BorderStroke(1.dp, Color(0xFFF5C518).copy(alpha = 0.55f)),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                    ) {
                                        Icon(
                                            painter = painterResource(Res.drawable.ic_imdb_logo),
                                            contentDescription = "IMDb",
                                            tint = Color.Unspecified,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Text(
                                            text = String.format(Locale.US, "%.1f", imdbScore),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White,
                                        )
                                    }
                                }
                            }
                        }

                        if (genres.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                genres.forEach { genre ->
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = Color.White.copy(alpha = 0.10f),
                                    ) {
                                        Text(
                                            text = genre.name,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                        )
                                    }
                                }
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = { onSearchInCloud(title) },
                                shape = RoundedCornerShape(50),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color.White,
                                    contentColor = Color(0xFF07090E),
                                ),
                                modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                            ) {
                                Icon(Icons.Rounded.Cloud, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Search in Telegram Cloud", fontWeight = FontWeight.SemiBold)
                            }
                            if (!trailerKey.isNullOrBlank()) {
                                OutlinedButton(
                                    onClick = { openUrlInBrowser("https://www.youtube.com/watch?v=$trailerKey") },
                                    shape = RoundedCornerShape(50),
                                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
                                    modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                                ) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Watch Trailer", color = Color.White)
                                }
                            }
                        }
                    }
                }
            }

            Column(
                modifier = Modifier.padding(horizontal = 28.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                if (overview.isNotBlank()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Overview", style = MaterialTheme.typography.titleMedium, color = Color.White)
                        Text(overview, style = MaterialTheme.typography.bodyMedium, color = MochiPalette.OnSurfaceVariant)
                    }
                }

                // Watch Providers
                val flatrate = usProviders?.flatrate.orEmpty()
                if (flatrate.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Where to Watch", style = MaterialTheme.typography.titleMedium, color = Color.White)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(flatrate) { provider ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MochiPalette.Container,
                                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        AsyncImage(
                                            model = DesktopNetworkConfig.tmdbImageUrl("w92", provider.logo_path),
                                            contentDescription = provider.provider_name,
                                            modifier = Modifier.size(26.dp).clip(RoundedCornerShape(6.dp)),
                                        )
                                        Text(
                                            text = provider.provider_name,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = Color.White,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // TV Seasons & Episodes Picker
                val seasons = tvDetails?.seasons.orEmpty().filter { it.season_number > 0 }
                if (isTv && seasons.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Seasons & Episodes", style = MaterialTheme.typography.titleMedium, color = Color.White)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(seasons) { season ->
                                MochiPillButton(
                                    text = season.name.ifBlank { "Season ${season.season_number}" },
                                    selected = selectedSeasonNumber == season.season_number,
                                    onClick = { selectedSeasonNumber = season.season_number },
                                )
                            }
                        }
                        val eps = seasonDetails?.episodes.orEmpty()
                        if (eps.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                eps.take(20).forEach { ep ->
                                    EpisodeDetailRow(ep = ep, onSearchEpisode = { onSearchInCloud("$title S${ep.season_number}E${ep.episode_number}") })
                                }
                            }
                        }
                    }
                }

                // Cast Row
                if (cast.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Top Cast", style = MaterialTheme.typography.titleMedium, color = Color.White)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            items(cast.take(20), key = { it.id }) { member ->
                                Column(
                                    modifier = Modifier
                                        .width(114.dp)
                                        .pointerHoverIcon(PointerIcon.Hand)
                                        .clickable { onPersonClick(member.id) },
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    AsyncImage(
                                        model = DesktopNetworkConfig.tmdbImageUrl("w185", member.profile_path),
                                        contentDescription = member.name,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(88.dp)
                                            .clip(CircleShape)
                                            .background(MochiPalette.Container)
                                            .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape),
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = member.name,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    member.character?.takeIf { it.isNotBlank() }?.let { ch ->
                                        Text(
                                            text = ch,
                                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                                            color = MochiPalette.OnSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Gallery Stills
                if (images.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Gallery & Stills", style = MaterialTheme.typography.titleMedium, color = Color.White)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(images.take(12)) { img ->
                                AsyncImage(
                                    model = DesktopNetworkConfig.tmdbImageUrl("w780", img.file_path),
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(width = 240.dp, height = 135.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .border(1.dp, Color.White.copy(alpha = 0.1f), RoundedCornerShape(12.dp)),
                                )
                            }
                        }
                    }
                }

                // Similar Movies / Shows
                val similarMovies = movieDetails?.similar?.safeResults().orEmpty()
                val similarShows = tvDetails?.similar?.safeResults().orEmpty()
                if (similarMovies.isNotEmpty() || similarShows.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("More Like This", style = MaterialTheme.typography.titleMedium, color = Color.White)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            if (similarMovies.isNotEmpty()) {
                                items(similarMovies.take(14), key = { it.id }) { m ->
                                    TmdbPosterCard(
                                        title = m.title,
                                        posterPath = m.poster_path,
                                        rating = m.vote_average,
                                        year = m.release_date?.take(4),
                                        onClick = { onMediaClick(m.id, false) },
                                    )
                                }
                            } else {
                                items(similarShows.take(14), key = { it.id }) { tv ->
                                    TmdbPosterCard(
                                        title = tv.name,
                                        posterPath = tv.poster_path,
                                        rating = tv.vote_average,
                                        year = tv.first_air_date?.take(4),
                                        onClick = { onMediaClick(tv.id, true) },
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(bottomContentPadding))
            }
        }
        VerticalScrollbar(
            adapter = rememberScrollbarAdapter(scrollState),
            modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
        )
    }
}

@Composable
private fun EpisodeDetailRow(
    ep: TmdbEpisode,
    onSearchEpisode: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MochiPalette.Container,
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AsyncImage(
                model = DesktopNetworkConfig.tmdbImageUrl("w300", ep.still_path),
                contentDescription = ep.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(width = 132.dp, height = 74.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MochiPalette.ContainerHigh),
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "${ep.episode_number}. ${ep.name}",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                ep.overview?.takeIf { it.isNotBlank() }?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MochiPalette.OnSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            OutlinedButton(
                onClick = onSearchEpisode,
                shape = RoundedCornerShape(50),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
            ) {
                Text("Cloud", color = Color.White, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
private fun ExploreActorDetailView(
    personId: Int,
    bottomContentPadding: Dp,
    onBack: () -> Unit,
    onMediaClick: (Int, Boolean) -> Unit,
) {
    val container = LocalDesktopContainer.current
    var person by remember { mutableStateOf<TmdbPersonDetails?>(null) }
    var isLoading by remember { mutableStateOf(true) }

    LaunchedEffect(personId) {
        isLoading = true
        person = runCatching { container.network.tmdbApi.getPersonDetails(personId) }.getOrNull()
        isLoading = false
    }

    if (isLoading) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = Color.White)
        }
        return
    }

    val p = person
    if (p == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            MochiPillButton(text = "Back", icon = Icons.AutoMirrored.Rounded.ArrowBack, onClick = onBack)
        }
        return
    }

    val scrollState = rememberScrollState()
    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(horizontal = 28.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            MochiPillButton(text = "Back", icon = Icons.AutoMirrored.Rounded.ArrowBack, onClick = onBack)

            Row(
                horizontalArrangement = Arrangement.spacedBy(20.dp),
                verticalAlignment = Alignment.Top,
            ) {
                AsyncImage(
                    model = DesktopNetworkConfig.tmdbImageUrl("w500", p.profile_path),
                    contentDescription = p.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(164.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(MochiPalette.Container)
                        .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(20.dp)),
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(p.name, style = MaterialTheme.typography.headlineLarge, color = Color.White)
                    val birthLine = listOfNotNull(p.birthday, p.place_of_birth).filter { it.isNotBlank() }.joinToString(" • ")
                    if (birthLine.isNotBlank()) {
                        Text(birthLine, style = MaterialTheme.typography.bodySmall, color = MochiPalette.OnSurfaceVariant)
                    }
                    p.biography?.takeIf { it.isNotBlank() }?.let { bio ->
                        Text(
                            text = bio,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MochiPalette.OnSurfaceVariant,
                            maxLines = 8,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            val movieCredits = p.movie_credits?.cast.orEmpty().distinctBy { it.id }
            if (movieCredits.isNotEmpty()) {
                Text("Movie Filmography", style = MaterialTheme.typography.titleMedium, color = Color.White)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(movieCredits.take(25), key = { it.id }) { movie ->
                        TmdbPosterCard(
                            title = movie.title,
                            posterPath = movie.poster_path,
                            rating = movie.vote_average,
                            year = movie.release_date?.take(4),
                            onClick = { onMediaClick(movie.id, false) },
                        )
                    }
                }
            }

            val tvCredits = p.tv_credits?.cast.orEmpty().distinctBy { it.id }
            if (tvCredits.isNotEmpty()) {
                Text("TV Appearances", style = MaterialTheme.typography.titleMedium, color = Color.White)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(tvCredits.take(25), key = { it.id }) { show ->
                        TmdbPosterCard(
                            title = show.name,
                            posterPath = show.poster_path,
                            rating = show.vote_average,
                            year = show.first_air_date?.take(4),
                            onClick = { onMediaClick(show.id, true) },
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(bottomContentPadding))
        }
        VerticalScrollbar(
            adapter = rememberScrollbarAdapter(scrollState),
            modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
        )
    }
}

@Composable
private fun ExploreLoadingSkeleton() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(340.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(MochiPalette.Container),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            repeat(6) {
                Box(
                    modifier = Modifier
                        .size(width = 150.dp, height = 225.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MochiPalette.Container),
                )
            }
        }
    }
}

@Composable
private fun ExploreErrorView(
    errorMessage: String,
    onRetry: () -> Unit,
) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MochiPalette.SurfaceVariant,
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)),
            modifier = Modifier.padding(32.dp),
        ) {
            Column(
                modifier = Modifier.padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                DesktopLottieSticker(assetName = "anim_telegram_link_broken.json", size = 100.dp)
                Text("Unable to Load Explore", style = MaterialTheme.typography.titleLarge, color = Color.White)
                Text(
                    text = errorMessage.ifBlank { "Check your network connection or TMDb API configuration." },
                    style = MaterialTheme.typography.bodySmall,
                    color = MochiPalette.OnSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Button(
                    onClick = onRetry,
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.White,
                        contentColor = Color(0xFF07090E),
                    ),
                    modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Retry", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
