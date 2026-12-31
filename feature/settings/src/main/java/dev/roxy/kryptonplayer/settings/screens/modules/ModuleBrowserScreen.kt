// Adapted visually from Mochy Music's ModuleBrowserScreen / ModuleStoreChrome / ModuleBrowserParts:
// https://github.com/realidkroo/Mochy-Music
package dev.roxy.kryptonplayer.settings.screens.modules

import android.content.Context
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.widget.Toast
import androidx.annotation.DrawableRes
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import dev.roxy.kryptonplayer.core.data.modules.KryptonCatalogModule
import dev.roxy.kryptonplayer.core.data.modules.KryptonModuleCatalog
import dev.roxy.kryptonplayer.core.data.modules.KryptonModuleCategory
import dev.roxy.kryptonplayer.core.data.modules.KryptonModuleEntry
import dev.roxy.kryptonplayer.core.ui.components.MochiActionBottomSheet
import dev.roxy.kryptonplayer.core.ui.components.MochyBetaBadge
import dev.roxy.kryptonplayer.core.ui.theme.JioHotstarFontFamily
import dev.roxy.kryptonplayer.feature.settings.R as SettingsR
import java.util.Locale

private val StoreCanvas = Color.Black
private val BrowserCard = Color(0xFF292929)
private val BrowserChipOn = Color(0xFF525252)
private val BrowserRaised = Color(0xFF3E3E3E)
private val BrowserBone = Color(0xFF4A4A4A)
private val BrowserPill = Color(0xFF5C5C5C)
private val BrowserPillQuiet = Color(0xFF3A3A3A)
private val BrowserSoft = Color.White.copy(alpha = 0.55f)
private val StorePadding = 20.dp
private val CardRadius = 16.dp
private val FeaturedMaxWidth = 380.dp
private val FeaturedPeek = 72.dp
private val GlowHeight = 420.dp

private val ChartTrendingTint = Color(0xFFFF9F43)
private val ChartPopularTint = Color(0xFFFF8AD8)
private val ChartTopPicksTint = Color(0xFFFFFFFF)
private val ChartNewestTint = Color(0xFF5AE4D0)
private val TelegramBlue = Color(0xFF2AABEE)

private data class StoreRankingCard(
    val id: String,
    val title: String,
    val blurb: String,
    val tint: Color,
    val leader: KryptonCatalogModule,
)

private enum class StoreInstallStatus {
    GET,
    UPDATE,
    ADDED,
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ModuleBrowserScreen(
    onNavigateUp: () -> Unit,
    onModuleInstalled: (String) -> Unit,
    viewModel: ModulesViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val keyboard = LocalSoftwareKeyboardController.current

    val entries by viewModel.entries.collectAsStateWithLifecycle()
    val catalogState by viewModel.catalogState.collectAsStateWithLifecycle()
    val favouriteIds by viewModel.favouriteIds.collectAsStateWithLifecycle()
    val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()

    var query by rememberSaveable { mutableStateOf("") }
    var selectedCategory by rememberSaveable { mutableStateOf<String?>(null) }
    var favouritesOnly by rememberSaveable { mutableStateOf(false) }
    var detailModule by remember { mutableStateOf<KryptonCatalogModule?>(null) }
    var showFindSheet by remember { mutableStateOf(false) }
    var pendingInstallUrl by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        viewModel.refreshCatalog(force = false)
    }

    LaunchedEffect(statusMessage) {
        val msg = statusMessage ?: return@LaunchedEffect
        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        viewModel.clearStatusMessage()
    }

    val snapshot = catalogState.snapshot
    val allModules = snapshot.modules
    val activeCategory = remember(selectedCategory) {
        selectedCategory?.let { KryptonModuleCategory.parse(it) }
    }

    val installedByKey = remember(entries) {
        val map = mutableMapOf<String, KryptonModuleEntry>()
        entries.forEach { entry ->
            map[entry.id.lowercase(Locale.ROOT)] = entry
            KryptonModuleCatalog.normalizeRepoKey(entry.sourceUrl)?.let { repoKey ->
                map[repoKey] = entry
            }
        }
        map
    }

    fun installStatusOf(module: KryptonCatalogModule): Pair<StoreInstallStatus, KryptonModuleEntry?> {
        val matched = installedByKey[module.id.lowercase(Locale.ROOT)]
            ?: KryptonModuleCatalog.normalizeRepoKey(module.githubUrl)?.let { installedByKey[it] }
            ?: KryptonModuleCatalog.normalizeRepoKey(module.zipUrl)?.let { installedByKey[it] }
            ?: KryptonModuleCatalog.normalizeRepoKey(module.manifestUrl)?.let { installedByKey[it] }
        if (matched == null) return StoreInstallStatus.GET to null
        val hasUpdate = module.version.isNotBlank() &&
            matched.version.isNotBlank() &&
            !module.version.equals(matched.version, ignoreCase = true) &&
            compareSemver(module.version, matched.version) > 0
        return (if (hasUpdate) StoreInstallStatus.UPDATE else StoreInstallStatus.ADDED) to matched
    }

    val updateModules = remember(allModules, installedByKey) {
        allModules.filter { installStatusOf(it).first == StoreInstallStatus.UPDATE }
    }

    val rankingCards = remember(snapshot) {
        buildList {
            snapshot.trendingModules().firstOrNull()?.let {
                add(StoreRankingCard("trending", "Trending", "Most popular community modules right now", ChartTrendingTint, it))
            }
            snapshot.popularModules().firstOrNull()?.let {
                add(StoreRankingCard("popular", "Popular", "Top themes & tools picked by Krypton users", ChartPopularTint, it))
            }
            snapshot.topPickModules().firstOrNull()?.let {
                add(StoreRankingCard("picks", "Top Picks", "Curated zero-code packs ready for 1-tap install", ChartTopPicksTint, it))
            }
            snapshot.newestModules().firstOrNull()?.let {
                add(StoreRankingCard("newest", "Newest", "Freshly updated releases from GitHub & Topic #713", ChartNewestTint, it))
            }
        }
    }

    val filteredModules = remember(allModules, query, activeCategory, favouritesOnly, favouriteIds) {
        KryptonModuleCatalog.matching(
            modules = allModules,
            query = query,
            selectedCategory = activeCategory,
            favouritesOnly = favouritesOnly,
            favouriteIds = favouriteIds,
        )
    }

    val isUrlSearch = remember(query) { KryptonModuleCatalog.isLikelyUrlQuery(query) }
    val populatedCategories = remember(allModules) {
        KryptonModuleCategory.entries.filter { cat ->
            allModules.any { it.category == cat }
        }
    }
    val chipsAnchorIndex =
        1 + // store_header
            (if (catalogState.isLoading && allModules.isEmpty()) 1 else 0) +
            (if (rankingCards.isNotEmpty()) 1 else 0) +
            (if (updateModules.isNotEmpty()) 1 else 0) +
            1 + // store_topic_banner
            populatedCategories.size +
            1 + // store_search_by
            1 // store_all_heading

    val listState = rememberLazyListState()
    val carouselState = rememberLazyListState()
    val focusedCarouselIdx by remember(rankingCards.size) {
        derivedStateOf { carouselState.firstVisibleItemIndex.coerceIn(0, (rankingCards.size - 1).coerceAtLeast(0)) }
    }
    val glowBannerUrl = rankingCards.getOrNull(focusedCarouselIdx)?.leader?.bannerUrl
        ?: allModules.firstOrNull()?.bannerUrl

    val density = LocalDensity.current
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val glowScrollPx by remember(density) {
        derivedStateOf {
            if (listState.firstVisibleItemIndex > 0) with(density) { GlowHeight.toPx() }
            else listState.firstVisibleItemScrollOffset.toFloat()
        }
    }
    val glowHeightPx = with(density) { GlowHeight.toPx() }

    val isChipsPinned by remember(chipsAnchorIndex) {
        derivedStateOf {
            val chipItem = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "store_chips_anchor" }
            if (chipItem != null) {
                chipItem.offset <= 0
            } else {
                listState.firstVisibleItemIndex > chipsAnchorIndex
            }
        }
    }

    fun openExternal(url: String) {
        runCatching { uriHandler.openUri(url) }
            .onFailure { Toast.makeText(context, "Couldn't open link", Toast.LENGTH_SHORT).show() }
    }

    fun startInstallUrl(url: String) {
        detailModule = null
        pendingInstallUrl = url
        showFindSheet = true
    }

    fun onModuleAction(module: KryptonCatalogModule) {
        val (status, installed) = installStatusOf(module)
        when (status) {
            StoreInstallStatus.ADDED -> installed?.let { onModuleInstalled(it.id) }
            StoreInstallStatus.GET, StoreInstallStatus.UPDATE -> {
                val url = module.preferredInstallUrl
                if (url != null) {
                    startInstallUrl(url)
                } else {
                    openExternal(module.telegramPostUrl)
                }
            }
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(StoreCanvas),
    ) {
        val gridColumns = when {
            maxWidth >= 900.dp -> 3
            maxWidth >= 600.dp -> 2
            else -> 1
        }
        val featuredWidth = (maxWidth - StorePadding - FeaturedPeek).coerceAtMost(FeaturedMaxWidth).coerceAtLeast(240.dp)

        // Ambient glow behind top Store header synced to focused trending card
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(GlowHeight)
                .graphicsLayer {
                    translationY = -glowScrollPx * 0.45f
                    alpha = (1f - (glowScrollPx / glowHeightPx)).coerceIn(0f, 1f)
                },
        ) {
            Crossfade(
                targetState = glowBannerUrl,
                animationSpec = tween(700),
                label = "storeGlow",
            ) { url ->
                if (!url.isNullOrBlank()) {
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(url)
                            .size(96, 96)
                            .crossfade(true)
                            .build(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .alpha(0.32f),
                    )
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Black.copy(alpha = 0.62f),
                            0.65f to Color.Black.copy(alpha = 0.86f),
                            1f to StoreCanvas,
                        ),
                    ),
            )
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .widthIn(max = 1100.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(
                top = statusTop + 10.dp,
                bottom = navBottom + 48.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            // Top bar + Store title
            item(key = "store_header") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = StorePadding),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.45f))
                                .clickable(onClick = onNavigateUp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painter = painterResource(SettingsR.drawable.mochy10_arrow_back),
                                contentDescription = "Back",
                                tint = Color.White,
                                modifier = Modifier.size(20.dp),
                            )
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(BrowserCard.copy(alpha = 0.9f))
                                    .clickable { openExternal(snapshot.telegramTopicUrl) }
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    painter = painterResource(SettingsR.drawable.mochy10_telegram),
                                    contentDescription = null,
                                    tint = TelegramBlue,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = "Topic #${snapshot.telegramTopicId}",
                                    fontFamily = JioHotstarFontFamily,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.sp,
                                    color = Color.White,
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(BrowserCard.copy(alpha = 0.9f))
                                    .clickable { viewModel.refreshCatalog(force = true) },
                                contentAlignment = Alignment.Center,
                            ) {
                                if (catalogState.isLoading) {
                                    CircularProgressIndicator(
                                        color = Color.White,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(15.dp),
                                    )
                                } else {
                                    Icon(
                                        painter = painterResource(SettingsR.drawable.mochy10_refresh),
                                        contentDescription = "Refresh store",
                                        tint = Color.White,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(14.dp))

                    Row(
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "Store",
                            fontFamily = JioHotstarFontFamily,
                            fontWeight = FontWeight.Black,
                            fontSize = 44.sp,
                            lineHeight = 46.sp,
                            letterSpacing = (-1.6).sp,
                            color = Color.White,
                        )
                        MochyBetaBadge(
                            label = "BETA",
                            modifier = Modifier.padding(top = 10.dp),
                        )
                    }
                    Text(
                        text = "Community themes, subtitles & packs from GitHub and Telegram",
                        fontFamily = JioHotstarFontFamily,
                        fontSize = 13.sp,
                        color = BrowserSoft,
                    )
                }
            }

            // Loading skeleton if completely empty
            if (catalogState.isLoading && allModules.isEmpty()) {
                item(key = "store_bones") {
                    Column(
                        modifier = Modifier.padding(horizontal = StorePadding),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        repeat(3) { BrowserBoneCard() }
                    }
                }
            }

            // Trending / Featured snapping carousel
            if (rankingCards.isNotEmpty()) {
                item(key = "store_carousel") {
                    val snap = rememberSnapFlingBehavior(lazyListState = carouselState, snapPosition = SnapPosition.Start)
                    LazyRow(
                        state = carouselState,
                        flingBehavior = snap,
                        contentPadding = PaddingValues(horizontal = StorePadding),
                        horizontalArrangement = Arrangement.spacedBy(17.dp),
                    ) {
                        items(rankingCards, key = { it.id }) { card ->
                            RankingCarouselCard(
                                card = card,
                                width = featuredWidth,
                                onClick = { detailModule = card.leader },
                            )
                        }
                    }
                }
            }

            // Conditional updates banner
            if (updateModules.isNotEmpty()) {
                item(key = "store_updates") {
                    UpdatesBannerRow(
                        updates = updateModules,
                        modifier = Modifier.padding(horizontal = StorePadding),
                        onClick = { detailModule = updateModules.first() },
                    )
                }
            }

            // Telegram Topic #713 Community Banner
            item(key = "store_topic_banner") {
                TelegramTopicCard(
                    topicUrl = snapshot.telegramTopicUrl,
                    topicId = snapshot.telegramTopicId,
                    modifier = Modifier.padding(horizontal = StorePadding),
                    onOpenTopic = { openExternal(snapshot.telegramTopicUrl) },
                    onAddManual = {
                        pendingInstallUrl = null
                        showFindSheet = true
                    },
                )
            }

            // Best in <Category> compact rows
            if (populatedCategories.isNotEmpty()) {
                items(populatedCategories, key = { "best_${it.wire}" }) { category ->
                    val topItems = remember(snapshot, category) { snapshot.bestIn(category, limit = 3) }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = StorePadding),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "Best in ${category.displayLabel()}",
                            fontFamily = JioHotstarFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 20.sp,
                            color = Color.White,
                        )
                        topItems.forEach { module ->
                            val (status, _) = installStatusOf(module)
                            BrowserRowCard(
                                module = module,
                                status = status,
                                onOpenDetail = { detailModule = module },
                                onActionClick = { onModuleAction(module) },
                            )
                        }
                    }
                }
            }

            // Search by quick-filter matte tiles (Mochi Music SearchByTiles style)
            item(key = "store_search_by") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = StorePadding),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "Search by",
                        fontFamily = JioHotstarFontFamily,
                        fontWeight = FontWeight.Black,
                        fontSize = 30.sp,
                        letterSpacing = (-0.8).sp,
                        color = Color.White,
                    )
                    SearchByGrid(
                        modules = allModules,
                        selectedCategory = activeCategory,
                        onSelectCategory = { cat ->
                            favouritesOnly = false
                            selectedCategory = if (selectedCategory == cat.wire) null else cat.wire
                        },
                    )
                }
            }

            // All modules heading + always-open pill search bar
            item(key = "store_all_heading") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = StorePadding),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Text(
                        text = "All modules",
                        fontFamily = JioHotstarFontFamily,
                        fontWeight = FontWeight.Black,
                        fontSize = 30.sp,
                        letterSpacing = (-0.8).sp,
                        color = Color.White,
                    )
                    StoreSearchField(
                        value = query,
                        onValueChange = { query = it },
                        onSearch = {
                            keyboard?.hide()
                            if (isUrlSearch) {
                                startInstallUrl(query.trim())
                            }
                        },
                    )
                    if (isUrlSearch) {
                        PastedLinkQuickCard(
                            url = query.trim(),
                            onCheck = {
                                keyboard?.hide()
                                startInstallUrl(query.trim())
                            },
                        )
                    }
                    if (!catalogState.error.isNullOrBlank()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(CardRadius))
                                .background(BrowserCard)
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = catalogState.error.orEmpty(),
                                fontFamily = JioHotstarFontFamily,
                                fontSize = 12.sp,
                                color = BrowserSoft,
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = "Retry",
                                fontFamily = JioHotstarFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                color = Color.White,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(BrowserPill)
                                    .clickable { viewModel.refreshCatalog(force = true) }
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
            }

            // Anchor for floating sticky chips
            item(key = "store_chips_anchor") {
                Box(modifier = Modifier.height(44.dp)) {
                    if (!isChipsPinned) {
                        StoreChipsRow(
                            selectedCategory = activeCategory,
                            favouritesOnly = favouritesOnly,
                            showFavourites = favouriteIds.isNotEmpty(),
                            onSelectAll = {
                                selectedCategory = null
                                favouritesOnly = false
                            },
                            onSelectFavourites = {
                                selectedCategory = null
                                favouritesOnly = !favouritesOnly
                            },
                            onSelectCategory = { cat ->
                                favouritesOnly = false
                                selectedCategory = if (selectedCategory == cat.wire) null else cat.wire
                            },
                        )
                    }
                }
            }

            // Filtered modules list / grid
            if (filteredModules.isEmpty()) {
                item(key = "store_empty") {
                    EmptySearchCard(
                        query = query,
                        onOpenTopic = { openExternal(snapshot.telegramTopicUrl) },
                        onPasteLink = {
                            pendingInstallUrl = if (isUrlSearch) query.trim() else null
                            showFindSheet = true
                        },
                        modifier = Modifier.padding(horizontal = StorePadding),
                    )
                }
            } else if (gridColumns == 1) {
                items(filteredModules, key = { "card_${it.id}" }) { module ->
                    val (status, _) = installStatusOf(module)
                    FeaturedCatalogCard(
                        module = module,
                        status = status,
                        isFavourite = module.id in favouriteIds,
                        onToggleFavourite = { viewModel.toggleFavourite(module.id) },
                        onOpenDetail = { detailModule = module },
                        onActionClick = { onModuleAction(module) },
                        modifier = Modifier.padding(horizontal = StorePadding),
                    )
                }
            } else {
                val rows = filteredModules.chunked(gridColumns)
                items(rows, key = { row -> "grid_${row.joinToString("_") { it.id }}" }) { row ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = StorePadding),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        row.forEach { module ->
                            val (status, _) = installStatusOf(module)
                            FeaturedCatalogCard(
                                module = module,
                                status = status,
                                isFavourite = module.id in favouriteIds,
                                onToggleFavourite = { viewModel.toggleFavourite(module.id) },
                                onOpenDetail = { detailModule = module },
                                onActionClick = { onModuleAction(module) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (row.size < gridColumns) {
                            repeat(gridColumns - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }

            item(key = "store_footer") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = StorePadding, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "Have a .zip module? Share it from Telegram straight into Krypton Player.",
                        fontFamily = JioHotstarFontFamily,
                        fontSize = 12.sp,
                        color = Color.White.copy(alpha = 0.45f),
                    )
                    Text(
                        text = "Open t.me/KryptonPlayer/713",
                        fontFamily = JioHotstarFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp,
                        color = TelegramBlue,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { openExternal(snapshot.telegramTopicUrl) }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }
        }

        // Pinned sticky category chips bar once scrolled past anchor
        if (isChipsPinned) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Black.copy(alpha = 0.94f),
                            0.78f to Color.Black.copy(alpha = 0.78f),
                            1f to Color.Transparent,
                        ),
                    )
                    .padding(top = statusTop + 8.dp, bottom = 14.dp),
            ) {
                StoreChipsRow(
                    selectedCategory = activeCategory,
                    favouritesOnly = favouritesOnly,
                    showFavourites = favouriteIds.isNotEmpty(),
                    onSelectAll = {
                        selectedCategory = null
                        favouritesOnly = false
                    },
                    onSelectFavourites = {
                        selectedCategory = null
                        favouritesOnly = !favouritesOnly
                    },
                    onSelectCategory = { cat ->
                        favouritesOnly = false
                        selectedCategory = if (selectedCategory == cat.wire) null else cat.wire
                    },
                )
            }
        }
    }

    detailModule?.let { module ->
        val (status, installed) = installStatusOf(module)
        StoreModuleDetailSheet(
            module = module,
            status = status,
            installedVersion = installed?.version,
            isFavourite = module.id in favouriteIds,
            onToggleFavourite = { viewModel.toggleFavourite(module.id) },
            onShare = { shareText(context, "${module.name} for Krypton Player\n${module.primaryShareUrl}") },
            onOpenGitHub = module.githubUrl?.let { url -> { openExternal(url) } },
            onOpenTelegram = { openExternal(module.telegramPostUrl) },
            onPrimaryAction = { onModuleAction(module) },
            onDismiss = { detailModule = null },
        )
    }

    if (showFindSheet) {
        FindModulesSheet(
            viewModel = viewModel,
            initialUrl = pendingInstallUrl,
            onInitialUrlConsumed = { pendingInstallUrl = null },
            onDismiss = {
                pendingInstallUrl = null
                showFindSheet = false
            },
            onAdded = { moduleId ->
                pendingInstallUrl = null
                showFindSheet = false
                onModuleInstalled(moduleId)
            },
        )
    }
}

@Composable
private fun RankingCarouselCard(
    card: StoreRankingCard,
    width: Dp,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    Box(
        modifier = Modifier
            .width(width)
            .aspectRatio(0.95f)
            .clip(RoundedCornerShape(24.dp))
            .background(BrowserCard)
            .clickable(onClick = onClick),
    ) {
        if (!card.leader.bannerUrl.isNullOrBlank()) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(card.leader.bannerUrl)
                    .crossfade(true)
                    .build(),
                contentDescription = card.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        0.38f to Color.Black.copy(alpha = 0.2f),
                        1f to Color.Black.copy(alpha = 0.88f),
                    ),
                ),
        )
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(14.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.55f))
                .padding(horizontal = 10.dp, vertical = 5.dp),
        ) {
            Text(
                text = card.leader.name,
                fontFamily = JioHotstarFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 11.sp,
                color = card.tint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = card.title,
                fontFamily = JioHotstarFontFamily,
                fontWeight = FontWeight.Black,
                fontSize = 34.sp,
                lineHeight = 36.sp,
                letterSpacing = (-1).sp,
                color = card.tint,
            )
            Text(
                text = card.blurb,
                fontFamily = JioHotstarFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                color = Color.White.copy(alpha = 0.82f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun UpdatesBannerRow(
    updates: List<KryptonCatalogModule>,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(65.dp)
            .clip(RoundedCornerShape(CardRadius))
            .background(BrowserRaised)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(SettingsR.drawable.mochy10_update),
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(24.dp),
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = if (updates.size == 1) "1 module update available" else "${updates.size} module updates available",
            fontFamily = JioHotstarFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 16.sp,
            color = Color.White,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Row(horizontalArrangement = Arrangement.spacedBy((-8).dp)) {
            updates.take(2).forEach { mod ->
                AsyncImage(
                    model = ImageRequest.Builder(context).data(mod.iconUrl).crossfade(true).build(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(BrowserBone)
                        .border(1.5.dp, BrowserRaised, RoundedCornerShape(10.dp)),
                )
            }
        }
    }
}

@Composable
private fun TelegramTopicCard(
    topicUrl: String,
    topicId: Int,
    modifier: Modifier = Modifier,
    onOpenTopic: () -> Unit,
    onAddManual: () -> Unit,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(BrowserCard)
            .clickable(onClick = onOpenTopic)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(46.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(TelegramBlue.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(SettingsR.drawable.mochy10_telegram),
                contentDescription = null,
                tint = TelegramBlue,
                modifier = Modifier.size(24.dp),
            )
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = "Module Group · Topic #$topicId",
                fontFamily = JioHotstarFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "Find .zip packs & repos · Share any .zip to import",
                fontFamily = JioHotstarFontFamily,
                fontSize = 12.sp,
                color = BrowserSoft,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = "OPEN",
                fontFamily = JioHotstarFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 10.sp,
                color = Color.Black,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color.White)
                    .clickable(onClick = onOpenTopic)
                    .padding(horizontal = 12.dp, vertical = 5.dp),
            )
            Text(
                text = "+ File",
                fontFamily = JioHotstarFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 11.sp,
                color = Color.White.copy(alpha = 0.72f),
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(onClick = onAddManual)
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
    }
}

@Composable
private fun BrowserRowCard(
    module: KryptonCatalogModule,
    status: StoreInstallStatus,
    onOpenDetail: () -> Unit,
    onActionClick: () -> Unit,
) {
    val context = LocalContext.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 70.dp)
            .clip(RoundedCornerShape(CardRadius))
            .background(BrowserCard)
            .clickable(onClick = onOpenDetail)
            .padding(start = 12.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(49.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(BrowserBone),
            contentAlignment = Alignment.Center,
        ) {
            if (!module.iconUrl.isNullOrBlank()) {
                AsyncImage(
                    model = ImageRequest.Builder(context).data(module.iconUrl).crossfade(true).build(),
                    contentDescription = module.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    painter = painterResource(storeCategoryIcon(module.category)),
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.85f),
                    modifier = Modifier.size(24.dp),
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = module.name,
                fontFamily = JioHotstarFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${module.category.displayLabel()} · ${module.author}",
                fontFamily = JioHotstarFontFamily,
                fontSize = 12.sp,
                color = BrowserSoft,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        StoreActionPill(status = status, onClick = onActionClick)
    }
}

@Composable
private fun SearchByGrid(
    modules: List<KryptonCatalogModule>,
    selectedCategory: KryptonModuleCategory?,
    onSelectCategory: (KryptonModuleCategory) -> Unit,
) {
    val rows = KryptonModuleCategory.entries.chunked(2)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        rows.forEach { pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                pair.forEach { category ->
                    SearchByTile(
                        category = category,
                        items = modules.filter { it.category == category },
                        selected = selectedCategory == category,
                        onClick = { onSelectCategory(category) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun SearchByTile(
    category: KryptonModuleCategory,
    items: List<KryptonCatalogModule>,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val tint = storeCategoryTint(category)
    Box(
        modifier = modifier
            .height(82.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(if (selected) BrowserChipOn else BrowserCard)
            .border(
                width = if (selected) 1.dp else 0.dp,
                color = if (selected) tint.copy(alpha = 0.7f) else Color.Transparent,
                shape = RoundedCornerShape(22.dp),
            )
            .clickable(onClick = onClick),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val radius = size.height * 0.48f
            drawCircle(
                color = tint.copy(alpha = 0.68f),
                radius = radius,
                center = Offset(size.height * 0.14f, size.height * 0.66f),
            )
        }
        Icon(
            painter = painterResource(storeCategoryIcon(category)),
            contentDescription = null,
            tint = Color.Black.copy(alpha = 0.75f),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 12.dp, bottom = 14.dp)
                .size(20.dp),
        )
        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 12.dp, end = 12.dp),
            horizontalArrangement = Arrangement.spacedBy((-8).dp),
        ) {
            items.take(3).forEach { mod ->
                AsyncImage(
                    model = ImageRequest.Builder(context).data(mod.iconUrl).crossfade(true).build(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(BrowserBone)
                        .border(1.5.dp, BrowserCard, CircleShape),
                )
            }
        }
        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 14.dp, bottom = 12.dp),
            horizontalAlignment = Alignment.End,
        ) {
            Text(
                text = category.displayLabel(),
                fontFamily = JioHotstarFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                color = Color.White,
            )
            Text(
                text = "${items.size} ${if (items.size == 1) "module" else "modules"}",
                fontFamily = JioHotstarFontFamily,
                fontSize = 10.sp,
                color = BrowserSoft,
            )
        }
    }
}

@Composable
private fun StoreSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    onSearch: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(46.dp)
            .clip(RoundedCornerShape(23.dp))
            .background(BrowserCard)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(SettingsR.drawable.mochy10_search_outline),
            contentDescription = null,
            tint = BrowserSoft,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(10.dp))
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) {
                Text(
                    text = "Search modules or paste GitHub / .zip link",
                    fontFamily = JioHotstarFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    color = BrowserSoft,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = TextStyle(
                    fontFamily = JioHotstarFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    color = Color.White,
                ),
                cursorBrush = SolidColor(Color.White),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSearch() }),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (value.isNotEmpty()) {
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(BrowserPillQuiet)
                    .clickable { onValueChange("") },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(SettingsR.drawable.mochy10_close),
                    contentDescription = "Clear search",
                    tint = Color.White,
                    modifier = Modifier.size(13.dp),
                )
            }
        }
    }
}

@Composable
private fun PastedLinkQuickCard(
    url: String,
    onCheck: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(CardRadius))
            .background(Color(0xFF1F2B3D))
            .clickable(onClick = onCheck)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            painter = painterResource(SettingsR.drawable.mochy10_link),
            contentDescription = null,
            tint = Color(0xFF7CB8FF),
            modifier = Modifier.size(18.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Check & preview link",
                fontFamily = JioHotstarFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                color = Color.White,
            )
            Text(
                text = url,
                fontFamily = JioHotstarFontFamily,
                fontSize = 11.sp,
                color = Color.White.copy(alpha = 0.7f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = "CHECK",
            fontFamily = JioHotstarFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 10.sp,
            color = Color.Black,
            modifier = Modifier
                .clip(CircleShape)
                .background(Color.White)
                .padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun StoreChipsRow(
    selectedCategory: KryptonModuleCategory?,
    favouritesOnly: Boolean,
    showFavourites: Boolean,
    onSelectAll: () -> Unit,
    onSelectFavourites: () -> Unit,
    onSelectCategory: (KryptonModuleCategory) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = StorePadding),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StoreFilterChip(
            label = "All",
            selected = selectedCategory == null && !favouritesOnly,
            onClick = onSelectAll,
        )
        if (showFavourites) {
            StoreFilterChip(
                label = "Favourites",
                selected = favouritesOnly,
                onClick = onSelectFavourites,
            )
        }
        KryptonModuleCategory.entries.forEach { cat ->
            StoreFilterChip(
                label = cat.displayLabel(),
                selected = selectedCategory == cat && !favouritesOnly,
                onClick = { onSelectCategory(cat) },
            )
        }
    }
}

@Composable
private fun StoreFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .height(32.dp)
            .clip(CircleShape)
            .background(if (selected) BrowserChipOn else BrowserCard)
            .clickable(onClick = onClick)
            .padding(horizontal = 15.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontFamily = JioHotstarFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 13.sp,
            color = if (selected) Color.White else BrowserSoft,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FeaturedCatalogCard(
    module: KryptonCatalogModule,
    status: StoreInstallStatus,
    isFavourite: Boolean,
    onToggleFavourite: () -> Unit,
    onOpenDetail: () -> Unit,
    onActionClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(CardRadius))
            .background(BrowserCard)
            .clickable(onClick = onOpenDetail),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f)
                .background(BrowserBone),
        ) {
            if (!module.bannerUrl.isNullOrBlank()) {
                AsyncImage(
                    model = ImageRequest.Builder(context).data(module.bannerUrl).crossfade(true).build(),
                    contentDescription = module.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            1f to BrowserCard,
                        ),
                    ),
            )
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp)
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.55f))
                    .clickable(onClick = onToggleFavourite),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(SettingsR.drawable.mochy10_star),
                    contentDescription = if (isFavourite) "Remove favourite" else "Favourite",
                    tint = if (isFavourite) Color(0xFFFF5A7A) else Color.White.copy(alpha = 0.85f),
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 10.dp, top = 8.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(BrowserBone),
                    contentAlignment = Alignment.Center,
                ) {
                    if (!module.iconUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = ImageRequest.Builder(context).data(module.iconUrl).crossfade(true).build(),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Icon(
                            painter = painterResource(storeCategoryIcon(module.category)),
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = module.name,
                        fontFamily = JioHotstarFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "v${module.version} · ${module.author}",
                        fontFamily = JioHotstarFontFamily,
                        fontSize = 12.sp,
                        color = BrowserSoft,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                StoreActionPill(status = status, onClick = onActionClick)
            }
            if (module.flairs.isNotEmpty() || module.official) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (module.official) {
                        StoreFlairPill(label = "Official", bg = Color(0xFF1F3B2C), fg = Color(0xFF69F0AE))
                    }
                    module.flairs.take(2).forEach { flair ->
                        StoreFlairPill(label = flair, bg = Color(0xFF3A3A3D), fg = Color(0xFFE0E0E4))
                    }
                }
            }
        }
    }
}

@Composable
private fun StoreActionPill(
    status: StoreInstallStatus,
    onClick: () -> Unit,
) {
    val label = when (status) {
        StoreInstallStatus.GET -> "GET"
        StoreInstallStatus.UPDATE -> "UPDATE"
        StoreInstallStatus.ADDED -> "ADDED"
    }
    val bg = when (status) {
        StoreInstallStatus.GET -> BrowserPill
        StoreInstallStatus.UPDATE -> Color.White
        StoreInstallStatus.ADDED -> BrowserPillQuiet
    }
    val fg = when (status) {
        StoreInstallStatus.UPDATE -> Color.Black
        StoreInstallStatus.ADDED -> Color.White.copy(alpha = 0.72f)
        StoreInstallStatus.GET -> Color.White
    }
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .height(22.dp)
                .widthIn(min = 52.dp)
                .clip(CircleShape)
                .background(bg)
                .padding(horizontal = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                fontFamily = JioHotstarFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 10.sp,
                color = fg,
            )
        }
    }
}

@Composable
private fun StoreFlairPill(label: String, bg: Color, fg: Color) {
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(bg)
            .padding(horizontal = 9.dp, vertical = 3.dp),
    ) {
        Text(
            text = label,
            fontFamily = JioHotstarFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 10.sp,
            color = fg,
            maxLines = 1,
        )
    }
}

@Composable
private fun BrowserBoneCard() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(70.dp)
            .clip(RoundedCornerShape(CardRadius))
            .background(BrowserCard)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(49.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(BrowserBone),
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.width(110.dp).height(12.dp).clip(CircleShape).background(BrowserBone))
            Box(Modifier.width(72.dp).height(8.dp).clip(CircleShape).background(BrowserBone))
        }
        Box(Modifier.width(50.dp).height(20.dp).clip(CircleShape).background(BrowserBone))
    }
}

@Composable
private fun EmptySearchCard(
    query: String,
    onOpenTopic: () -> Unit,
    onPasteLink: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(CardRadius))
            .background(BrowserCard)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = if (query.isBlank()) "Nothing here yet." else "No catalog match for \"$query\".",
            fontFamily = JioHotstarFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 14.sp,
            color = Color.White,
        )
        Text(
            text = "Try searching inside the Telegram module group or paste a GitHub / .zip link directly.",
            fontFamily = JioHotstarFontFamily,
            fontSize = 12.sp,
            color = BrowserSoft,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "Open Topic #713",
                fontFamily = JioHotstarFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                color = Color.Black,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color.White)
                    .clickable(onClick = onOpenTopic)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            )
            Text(
                text = "Add by link",
                fontFamily = JioHotstarFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp,
                color = Color.White,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(BrowserPill)
                    .clickable(onClick = onPasteLink)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StoreModuleDetailSheet(
    module: KryptonCatalogModule,
    status: StoreInstallStatus,
    installedVersion: String?,
    isFavourite: Boolean,
    onToggleFavourite: () -> Unit,
    onShare: () -> Unit,
    onOpenGitHub: (() -> Unit)?,
    onOpenTelegram: () -> Unit,
    onPrimaryAction: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val accent = remember(module.accentHex) {
        runCatching { module.accentHex?.let { Color(AndroidColor.parseColor(it)) } }.getOrNull() ?: Color.White
    }
    MochiActionBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (!module.bannerUrl.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(2.1f)
                        .clip(RoundedCornerShape(18.dp))
                        .background(BrowserBone),
                ) {
                    AsyncImage(
                        model = ImageRequest.Builder(context).data(module.bannerUrl).crossfade(true).build(),
                        contentDescription = module.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(58.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(BrowserBone),
                    contentAlignment = Alignment.Center,
                ) {
                    if (!module.iconUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = ImageRequest.Builder(context).data(module.iconUrl).crossfade(true).build(),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Icon(
                            painter = painterResource(storeCategoryIcon(module.category)),
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(26.dp),
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = module.name,
                        fontFamily = JioHotstarFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 20.sp,
                        color = Color.White,
                    )
                    Text(
                        text = if (status == StoreInstallStatus.UPDATE && installedVersion != null) {
                            "v$installedVersion → v${module.version} · ${module.author}"
                        } else {
                            "v${module.version} · ${module.author}"
                        },
                        fontFamily = JioHotstarFontFamily,
                        fontSize = 13.sp,
                        color = BrowserSoft,
                    )
                }
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(BrowserCard)
                        .clickable(onClick = onToggleFavourite),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(SettingsR.drawable.mochy10_star),
                        contentDescription = "Favourite",
                        tint = if (isFavourite) Color(0xFFFF5A7A) else Color.White,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(BrowserCard)
                        .clickable(onClick = onShare),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(SettingsR.drawable.mochy10_share),
                        contentDescription = "Share",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            // Facts strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .clip(RoundedCornerShape(14.dp))
                    .background(BrowserCard)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                FactChip("CATEGORY", module.category.displayLabel())
                FactDivider()
                FactChip("SOURCE", module.installType.uppercase(Locale.ROOT))
                if (module.sizeBytes > 0L) {
                    FactDivider()
                    FactChip("SIZE", formatCompactBytes(module.sizeBytes))
                }
                if (module.updatedAt.length >= 10) {
                    FactDivider()
                    FactChip("UPDATED", module.updatedAt.take(10))
                }
            }

            if (module.description.isNotBlank()) {
                Text(
                    text = module.description,
                    fontFamily = JioHotstarFontFamily,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = Color.White.copy(alpha = 0.85f),
                )
            }

            if (module.flairs.isNotEmpty() || module.official) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (module.official) {
                        StoreFlairPill(label = "Official", bg = Color(0xFF1F3B2C), fg = Color(0xFF69F0AE))
                    }
                    module.flairs.forEach { flair ->
                        StoreFlairPill(label = flair, bg = Color(0xFF3A3A3D), fg = Color(0xFFE0E0E4))
                    }
                }
            }

            // Primary action pill
            val ctaLabel = when (status) {
                StoreInstallStatus.GET -> "Preview & Add"
                StoreInstallStatus.UPDATE -> "Preview Update"
                StoreInstallStatus.ADDED -> "Open Installed Module"
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .clip(CircleShape)
                    .background(Color.White)
                    .clickable(onClick = onPrimaryAction),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = ctaLabel,
                    fontFamily = JioHotstarFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = Color.Black,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (onOpenGitHub != null) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .height(42.dp)
                            .clip(CircleShape)
                            .background(BrowserCard)
                            .clickable(onClick = onOpenGitHub),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            painter = painterResource(SettingsR.drawable.mochy10_github),
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "GitHub",
                            fontFamily = JioHotstarFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            color = Color.White,
                        )
                    }
                }
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(42.dp)
                        .clip(CircleShape)
                        .background(BrowserCard)
                        .clickable(onClick = onOpenTelegram),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        painter = painterResource(SettingsR.drawable.mochy10_telegram),
                        contentDescription = null,
                        tint = TelegramBlue,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Topic #713",
                        fontFamily = JioHotstarFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = Color.White,
                    )
                }
            }
        }
    }
}

@Composable
private fun FactChip(label: String, value: String) {
    Column(horizontalAlignment = Alignment.Start) {
        Text(
            text = label,
            fontFamily = JioHotstarFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 9.sp,
            color = BrowserSoft,
        )
        Text(
            text = value,
            fontFamily = JioHotstarFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp,
            color = Color.White,
        )
    }
}

@Composable
private fun FactDivider() {
    Box(
        modifier = Modifier
            .width(1.dp)
            .height(22.dp)
            .background(Color.White.copy(alpha = 0.14f)),
    )
}

private fun KryptonModuleCategory.displayLabel(): String = when (this) {
    KryptonModuleCategory.LOOKS -> "Looks"
    KryptonModuleCategory.SUBTITLES -> "Subtitles"
    KryptonModuleCategory.SOURCES -> "Sources"
    KryptonModuleCategory.TOOLS -> "Tools"
}

@DrawableRes
private fun storeCategoryIcon(category: KryptonModuleCategory): Int = when (category) {
    KryptonModuleCategory.LOOKS -> SettingsR.drawable.mochy10_sparks
    KryptonModuleCategory.SUBTITLES -> SettingsR.drawable.mochy10_lyrics
    KryptonModuleCategory.SOURCES -> SettingsR.drawable.mochy10_network_node
    KryptonModuleCategory.TOOLS -> SettingsR.drawable.mochy10_puzzle
}

private fun storeCategoryTint(category: KryptonModuleCategory): Color = when (category) {
    KryptonModuleCategory.LOOKS -> Color(0xFFF2D14B)
    KryptonModuleCategory.SUBTITLES -> Color(0xFF7CB8FF)
    KryptonModuleCategory.SOURCES -> Color(0xFF69F0AE)
    KryptonModuleCategory.TOOLS -> Color(0xFFFF8AD8)
}

private fun compareSemver(a: String, b: String): Int {
    val cleanA = a.trim().removePrefix("v").removePrefix("V")
    val cleanB = b.trim().removePrefix("v").removePrefix("V")
    val coreA = cleanA.substringBefore('-').substringBefore('+')
    val coreB = cleanB.substringBefore('-').substringBefore('+')
    val pa = coreA.split('.').map { it.takeWhile(Char::isDigit).toLongOrNull() ?: 0L }
    val pb = coreB.split('.').map { it.takeWhile(Char::isDigit).toLongOrNull() ?: 0L }
    val max = maxOf(pa.size, pb.size)
    for (i in 0 until max) {
        val cmp = pa.getOrElse(i) { 0L }.compareTo(pb.getOrElse(i) { 0L })
        if (cmp != 0) return cmp
    }
    val preA = cleanA.substringAfter('-', "")
    val preB = cleanB.substringAfter('-', "")
    return when {
        preA.isEmpty() && preB.isNotEmpty() -> 1
        preA.isNotEmpty() && preB.isEmpty() -> -1
        else -> preA.compareTo(preB)
    }
}

private fun formatCompactBytes(bytes: Long): String = when {
    bytes >= 1_048_576L -> String.format(Locale.US, "%.1f MB", bytes / 1_048_576.0)
    bytes >= 1024L -> "${bytes / 1024L} KB"
    else -> "$bytes B"
}

private fun shareText(context: Context, text: String) {
    runCatching {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(Intent.createChooser(intent, "Share module"))
    }
}
