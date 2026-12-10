@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package dev.roxy.kryptonplayer.feature.videopicker.screens.search

import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp as lerpDp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.roxy.kryptonplayer.core.common.CrashBreadcrumbs
import dev.roxy.kryptonplayer.core.common.MediaPickerTabController
import dev.roxy.kryptonplayer.core.domain.SearchResults
import dev.roxy.kryptonplayer.core.domain.asRootFolder
import dev.roxy.kryptonplayer.core.model.ApplicationPreferences
import dev.roxy.kryptonplayer.core.model.Folder
import dev.roxy.kryptonplayer.core.model.MediaLayoutMode
import dev.roxy.kryptonplayer.core.ui.R
import dev.roxy.kryptonplayer.core.ui.components.ChannelLoadingPlaceholder
import dev.roxy.kryptonplayer.core.ui.components.ListSectionTitle
import dev.roxy.kryptonplayer.core.ui.components.MochyMotion
import dev.roxy.kryptonplayer.core.ui.components.MochyScrollBlurHeader
import dev.roxy.kryptonplayer.core.ui.components.NextSegmentedListItem
import dev.roxy.kryptonplayer.core.ui.components.NextTopAppBar
import dev.roxy.kryptonplayer.core.ui.components.createMochyElementBlurEffect
import dev.roxy.kryptonplayer.core.ui.components.rememberMochyCollapseProgress
import dev.roxy.kryptonplayer.core.ui.designsystem.NextIcons
import dev.roxy.kryptonplayer.core.ui.extensions.plus
import dev.roxy.kryptonplayer.core.ui.liquidglass.layerBackdrop
import dev.roxy.kryptonplayer.core.ui.liquidglass.rememberBackdrop
import dev.roxy.kryptonplayer.core.ui.theme.LocalPlaybackController
import dev.roxy.kryptonplayer.core.ui.theme.PremiumMeshBackground
import dev.roxy.kryptonplayer.feature.videopicker.composables.FolderItem
import dev.roxy.kryptonplayer.feature.videopicker.composables.MediaView

private enum class SearchCategoryFilter(val label: String, val icon: ImageVector) {
    ALL("All Media", Icons.Rounded.VideoLibrary),
    VIDEOS("Videos", Icons.Rounded.Movie),
    FOLDERS("Folders", Icons.Rounded.Folder),
}

@Composable
fun SearchRoute(
    viewModel: SearchViewModel = hiltViewModel(),
    onPlayVideo: (uri: Uri) -> Unit,
    onFolderClick: (folderPath: String) -> Unit,
    onNavigateUp: () -> Unit,
) {
    LaunchedEffect(Unit) {
        CrashBreadcrumbs.recordNav("SearchRoute")
    }

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    SearchScreen(
        uiState = uiState,
        onNavigateUp = {
            CrashBreadcrumbs.recordClick("Back Button", "SearchScreen")
            onNavigateUp()
        },
        onFolderClick = {
            CrashBreadcrumbs.recordClick("Folder Search Result: $it", "SearchScreen")
            onFolderClick(it)
        },
        onVideoClick = {
            CrashBreadcrumbs.recordClick("Video Search Result: $it", "SearchScreen")
            onPlayVideo(it)
        },
        onEvent = viewModel::onEvent,
    )
}

/**
 * Embedded Search Tab View used directly inside MediaPickerScreen Tab 1 ("Search").
 * Restores local device video & folder search with a modern AMOLED glass search bar,
 * filter pills (All Media, Videos, Folders), recent search history, and popular folders.
 */
@Composable
fun EmbeddedSearchTabView(
    onPlayVideo: (uri: Uri) -> Unit,
    onFolderClick: (folderPath: String) -> Unit,
    contentPadding: PaddingValues = PaddingValues(),
    focusTrigger: Int = 0,
    profilePicUri: String? = null,
    onAvatarClick: () -> Unit = {},
    viewModel: SearchViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    var selectedFilter by rememberSaveable { mutableStateOf(SearchCategoryFilter.ALL) }
    var isSearchFocused by remember { mutableStateOf(false) }

    val searchBackdrop = rememberBackdrop(MaterialTheme.colorScheme.background)
    val suggestionsListState = rememberLazyListState()
    val resultsGridState = rememberLazyGridState()

    val suggestionsCollapse by rememberMochyCollapseProgress(suggestionsListState)
    val resultsCollapse by rememberMochyCollapseProgress(resultsGridState)
    val scrollCollapse = if (uiState.query.isBlank()) suggestionsCollapse else resultsCollapse

    val activeCollapse by animateFloatAsState(
        targetValue = if (isSearchFocused || uiState.query.isNotBlank()) 1f else 0f,
        animationSpec = tween(
            durationMillis = MochyMotion.CollapseDurationMs,
            easing = MochyMotion.CollapseEasing,
        ),
        label = "embedded_search_active_collapse",
    )
    val collapseProgress = maxOf(scrollCollapse, activeCollapse)

    BackHandler(enabled = isSearchFocused) {
        isSearchFocused = false
        focusManager.clearFocus()
        keyboardController?.hide()
    }

    val pendingAssistantQuery by MediaPickerTabController.pendingSearchQuery.collectAsStateWithLifecycle()
    LaunchedEffect(pendingAssistantQuery) {
        val externalQuery = pendingAssistantQuery
        if (externalQuery != null) {
            MediaPickerTabController.pendingSearchQuery.value = null
            viewModel.onEvent(SearchUiEvent.OnQueryChange(externalQuery))
            if (externalQuery.isNotBlank()) {
                viewModel.onEvent(SearchUiEvent.OnSearch(externalQuery))
            }
        }
    }

    LaunchedEffect(focusTrigger) {
        if (focusTrigger > 0) {
            runCatching {
                focusRequester.requestFocus()
                keyboardController?.show()
            }
        }
    }

    val filteredResults = remember(uiState.searchResults, selectedFilter) {
        when (selectedFilter) {
            SearchCategoryFilter.ALL -> uiState.searchResults
            SearchCategoryFilter.VIDEOS -> uiState.searchResults.copy(folders = emptyList())
            SearchCategoryFilter.FOLDERS -> uiState.searchResults.copy(videos = emptyList())
        }
    }

    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val expandedHeaderContentHeight = 180.dp
    val listContentPadding = PaddingValues(
        top = statusBarTop + expandedHeaderContentHeight,
        bottom = contentPadding.calculateBottomPadding(),
    )

    Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .layerBackdrop(searchBackdrop),
        ) {
            if (uiState.query.isBlank()) {
                SuggestionsContent(
                    searchHistory = uiState.searchHistory,
                    popularFolders = uiState.popularFolders,
                    preferences = uiState.preferences,
                    listState = suggestionsListState,
                    contentPadding = listContentPadding,
                    onHistoryItemClick = { viewModel.onEvent(SearchUiEvent.OnHistoryItemClick(it)) },
                    onRemoveHistoryItem = { viewModel.onEvent(SearchUiEvent.OnRemoveHistoryItem(it)) },
                    onClearHistory = { viewModel.onEvent(SearchUiEvent.OnClearHistory) },
                    onFolderClick = onFolderClick,
                )
            } else {
                SearchResultsContent(
                    query = uiState.query,
                    searchResults = filteredResults,
                    preferences = uiState.preferences,
                    isSearching = uiState.isSearching,
                    gridState = resultsGridState,
                    contentPadding = listContentPadding,
                    onFolderClick = onFolderClick,
                    onVideoClick = onPlayVideo,
                    onVideoLoaded = { viewModel.onEvent(SearchUiEvent.AddToSync(it)) },
                    onHistoryItemClick = { viewModel.onEvent(SearchUiEvent.OnHistoryItemClick(it)) },
                )
            }
        }

        // Mochi SearchGlassTopBar: smooth collapse of "Search" headline into compact blur-frosted bar + avatar
        MochyScrollBlurHeader(
            scrollFraction = collapseProgress,
            backdrop = searchBackdrop,
            animateFraction = false,
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            val p = collapseProgress.coerceIn(0f, 1f)
            val headerTopGap = 12.dp
            val titleHeight = 46.dp
            val searchTopOffset = lerpDp(headerTopGap + titleHeight + 4.dp, headerTopGap, p)

            Box(modifier = Modifier.fillMaxWidth()) {
                // Morphing "Search" headline that blurs, shrinks and glides upward on scroll/focus
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(top = headerTopGap, start = 18.dp, end = 66.dp)
                        .height(titleHeight)
                        .graphicsLayer {
                            val a = (1f - p * 1.6f).coerceIn(0f, 1f)
                            alpha = a
                            translationY = -p * 24.dp.toPx()
                            val scale = 1f - p * 0.18f
                            scaleX = scale
                            scaleY = scale
                            transformOrigin = TransformOrigin(0f, 0.5f)
                            val blurPx = ((p * 14f) / 3f).toInt() * 3f
                            renderEffect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && a > 0.001f && blurPx > 0.5f) {
                                createMochyElementBlurEffect(blurPx)
                            } else {
                                null
                            }
                        },
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Text(
                        text = stringResource(R.string.search),
                        style = MaterialTheme.typography.headlineLarge.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 30.sp,
                            letterSpacing = (-0.5).sp,
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                // Gliding Search Bar + Filter Pills that rise smoothly and reserve space for the avatar
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            top = searchTopOffset,
                            start = 16.dp,
                            end = 16.dp,
                            bottom = 10.dp,
                        ),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedTextField(
                        value = uiState.query,
                        onValueChange = { viewModel.onEvent(SearchUiEvent.OnQueryChange(it)) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(end = lerpDp(0.dp, 46.dp, p))
                            .focusRequester(focusRequester)
                            .onFocusChanged { isSearchFocused = it.isFocused }
                            .testTag("embedded_search_input"),
                        placeholder = {
                            Text(
                                text = stringResource(R.string.search_videos_and_folders),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(21.dp),
                            )
                        },
                        trailingIcon = {
                            if (uiState.query.isNotEmpty()) {
                                IconButton(
                                    onClick = {
                                        CrashBreadcrumbs.recordClick("Clear Search Query", "EmbeddedSearchTabView")
                                        viewModel.onEvent(SearchUiEvent.OnQueryChange(""))
                                    },
                                ) {
                                    Icon(
                                        imageVector = NextIcons.Close,
                                        contentDescription = stringResource(R.string.clear_history),
                                        tint = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            } else if (uiState.isSearching) {
                                LoadingIndicator(
                                    modifier = Modifier.size(24.dp),
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = {
                                viewModel.onEvent(SearchUiEvent.OnSearch(uiState.query))
                                keyboardController?.hide()
                            },
                        ),
                        shape = RoundedCornerShape(18.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = Color(0xFF171922),
                            unfocusedContainerColor = Color(0xFF12131A),
                            focusedBorderColor = Color.White.copy(alpha = 0.34f),
                            unfocusedBorderColor = Color.White.copy(alpha = 0.14f),
                            cursorColor = Color.White,
                        ),
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SearchCategoryFilter.entries.forEach { filter ->
                            val isSelected = selectedFilter == filter
                            Surface(
                                onClick = { selectedFilter = filter },
                                shape = RoundedCornerShape(50),
                                color = if (isSelected) Color.White else Color(0xFF15171F),
                                border = BorderStroke(
                                    width = 0.8.dp,
                                    color = if (isSelected) Color.White else Color.White.copy(alpha = 0.16f),
                                ),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(
                                        imageVector = filter.icon,
                                        contentDescription = null,
                                        tint = if (isSelected) Color.Black else Color.White.copy(alpha = 0.85f),
                                        modifier = Modifier.size(15.dp),
                                    )
                                    Text(
                                        text = filter.label,
                                        fontSize = 12.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (isSelected) Color.Black else Color.White.copy(alpha = 0.90f),
                                    )
                                }
                            }
                        }
                    }
                }

                // Persistent top-right Avatar gliding slightly to center beside the collapsed search field
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = lerpDp(headerTopGap + 5.dp, headerTopGap + 9.dp, p), end = 16.dp)
                        .size(38.dp)
                        .clip(CircleShape)
                        .clickable {
                            CrashBreadcrumbs.recordClick("Profile Avatar Icon", "Search Top Bar", "Navigating to Krypton Hub")
                            onAvatarClick()
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    if (!profilePicUri.isNullOrBlank()) {
                        val model = if (profilePicUri.contains("://")) profilePicUri else "file://$profilePicUri"
                        AsyncImage(
                            model = model,
                            placeholder = painterResource(id = R.drawable.person),
                            error = painterResource(id = R.drawable.person),
                            contentDescription = "Profile",
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape),
                            contentScale = ContentScale.Crop,
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.person),
                                contentDescription = "Profile",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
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
internal fun SearchScreen(
    uiState: SearchUiState,
    onNavigateUp: () -> Unit = {},
    onFolderClick: (String) -> Unit = {},
    onVideoClick: (Uri) -> Unit = {},
    onEvent: (SearchUiEvent) -> Unit = {},
) {
    val focusRequester = remember { FocusRequester() }
    val playbackController = LocalPlaybackController.current
    val playbackState = playbackController?.state?.collectAsStateWithLifecycle()?.value
    val isMiniPlayerVisible = playbackState != null &&
        playbackState.currentItem != null &&
        !playbackState.isIdle
    val keyboardController = LocalSoftwareKeyboardController.current

    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        PremiumMeshBackground {
            Scaffold(
                containerColor = Color.Transparent,
                topBar = {
                    NextTopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = Color.Transparent,
                        ),
                        title = {
                            OutlinedTextField(
                                value = uiState.query,
                                onValueChange = { onEvent(SearchUiEvent.OnQueryChange(it)) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(focusRequester),
                                placeholder = {
                                    Text(
                                        text = stringResource(R.string.search_videos_and_folders),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                                    )
                                },
                                textStyle = MaterialTheme.typography.bodyLarge,
                                trailingIcon = {
                                    if (uiState.query.isNotEmpty()) {
                                        IconButton(
                                            onClick = {
                                                CrashBreadcrumbs.recordClick("Clear Search Query", "SearchScreen")
                                                onEvent(SearchUiEvent.OnQueryChange(""))
                                            },
                                        ) {
                                            Icon(
                                                imageVector = NextIcons.Close,
                                                contentDescription = stringResource(R.string.clear_history),
                                            )
                                        }
                                    } else if (uiState.isSearching) {
                                        LoadingIndicator(
                                            modifier = Modifier.size(28.dp),
                                            color = MaterialTheme.colorScheme.secondary,
                                        )
                                    }
                                },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(
                                    onSearch = {
                                        onEvent(SearchUiEvent.OnSearch(uiState.query))
                                        keyboardController?.hide()
                                    },
                                ),
                                shape = CircleShape,
                                colors = OutlinedTextFieldDefaults.colors(
                                    unfocusedBorderColor = Color.Transparent,
                                    focusedBorderColor = Color.Transparent,
                                    errorBorderColor = Color.Transparent,
                                    disabledBorderColor = Color.Transparent,
                                ),
                            )
                        },
                        navigationIcon = {
                            FilledTonalIconButton(onClick = onNavigateUp) {
                                Icon(
                                    imageVector = NextIcons.ArrowBack,
                                    contentDescription = stringResource(id = R.string.navigate_up),
                                )
                            }
                        },
                    )
                },
            ) { scaffoldPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(scaffoldPadding),
                ) {
                    val updatedScaffoldPadding = PaddingValues(
                        bottom = if (isMiniPlayerVisible) 80.dp else 0.dp,
                    )

                    if (uiState.query.isBlank()) {
                        SuggestionsContent(
                            searchHistory = uiState.searchHistory,
                            popularFolders = uiState.popularFolders,
                            preferences = uiState.preferences,
                            contentPadding = updatedScaffoldPadding,
                            onHistoryItemClick = { onEvent(SearchUiEvent.OnHistoryItemClick(it)) },
                            onRemoveHistoryItem = { onEvent(SearchUiEvent.OnRemoveHistoryItem(it)) },
                            onClearHistory = { onEvent(SearchUiEvent.OnClearHistory) },
                            onFolderClick = onFolderClick,
                        )
                    } else {
                        SearchResultsContent(
                            query = uiState.query,
                            searchResults = uiState.searchResults,
                            preferences = uiState.preferences,
                            isSearching = uiState.isSearching,
                            contentPadding = updatedScaffoldPadding,
                            onFolderClick = onFolderClick,
                            onVideoClick = onVideoClick,
                            onVideoLoaded = { onEvent(SearchUiEvent.AddToSync(it)) },
                            onHistoryItemClick = { onEvent(SearchUiEvent.OnHistoryItemClick(it)) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SuggestionsContent(
    searchHistory: List<String>,
    popularFolders: List<Folder>,
    preferences: ApplicationPreferences,
    listState: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues = PaddingValues(),
    onHistoryItemClick: (String) -> Unit,
    onRemoveHistoryItem: (String) -> Unit,
    onClearHistory: () -> Unit,
    onFolderClick: (String) -> Unit,
) {
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(vertical = 8.dp) + contentPadding,
    ) {
        if (searchHistory.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ListSectionTitle(
                        text = stringResource(R.string.recent_searches),
                        contentPadding = PaddingValues(top = 12.dp, bottom = 8.dp),
                    )
                    TextButton(onClick = onClearHistory) {
                        Text(text = stringResource(R.string.clear_history))
                    }
                }
            }

            items(
                items = searchHistory,
                key = { "history_$it" },
            ) { query ->
                SearchHistoryItem(
                    query = query,
                    onClick = { onHistoryItemClick(query) },
                    onRemove = { onRemoveHistoryItem(query) },
                )
            }
        }

        if (popularFolders.isNotEmpty()) {
            item {
                ListSectionTitle(
                    text = stringResource(R.string.popular_folders),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        top = if (searchHistory.isNotEmpty()) 20.dp else 12.dp,
                        bottom = 8.dp,
                    ),
                )
            }

            itemsIndexed(
                items = popularFolders,
                key = { _, folder -> "popular_${folder.path}" },
            ) { index, folder ->
                FolderItem(
                    folder = folder,
                    isRecentlyPlayedFolder = false,
                    preferences = preferences.copy(mediaLayoutMode = MediaLayoutMode.LIST),
                    modifier = Modifier.padding(horizontal = 8.dp),
                    isFirstItem = index == 0,
                    isLastItem = index == popularFolders.lastIndex,
                    onClick = { onFolderClick(folder.path) },
                )
            }
        }

        if (searchHistory.isEmpty() && popularFolders.isEmpty()) {
            item {
                ChannelLoadingPlaceholder(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 20.dp, bottom = 40.dp),
                    lottieRes = R.raw.anim_duck_search,
                    title = stringResource(R.string.search_videos_and_folders),
                    subtitle = "Search your device storage for videos, movies, and folders.",
                    isLoading = false,
                    suggestions = listOf("Movies", "Downloads", "Camera", "Telegram"),
                    onSuggestionClick = { onHistoryItemClick(it) },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SearchHistoryItem(
    query: String,
    onClick: () -> Unit,
    onRemove: () -> Unit,
) {
    NextSegmentedListItem(
        modifier = Modifier.padding(horizontal = 8.dp),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        onClick = onClick,
        leadingContent = {
            Icon(
                imageVector = Icons.Rounded.History,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        trailingContent = {
            IconButton(
                onClick = onRemove,
                modifier = Modifier.size(24.dp),
            ) {
                Icon(
                    imageVector = NextIcons.Close,
                    contentDescription = stringResource(R.string.delete),
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        content = {
            Text(
                text = query,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
    )
}

@Composable
private fun SearchResultsContent(
    query: String = "",
    searchResults: SearchResults,
    preferences: ApplicationPreferences,
    isSearching: Boolean,
    gridState: LazyGridState = rememberLazyGridState(),
    contentPadding: PaddingValues = PaddingValues(),
    onFolderClick: (String) -> Unit,
    onVideoClick: (Uri) -> Unit,
    onVideoLoaded: (Uri) -> Unit,
    onHistoryItemClick: ((String) -> Unit)? = null,
) {
    AnimatedVisibility(
        visible = isSearching,
        enter = fadeIn(),
        exit = fadeOut(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    top = contentPadding.calculateTopPadding() + 32.dp,
                    bottom = contentPadding.calculateBottomPadding(),
                ),
            contentAlignment = Alignment.TopCenter,
        ) {
            ChannelLoadingPlaceholder(
                lottieRes = R.raw.anim_duck_search,
                title = "Searching Device...",
                subtitle = "Scanning local directories and media files",
                isLoading = true,
            )
        }
    }

    AnimatedVisibility(
        visible = !isSearching,
        enter = fadeIn(),
        exit = fadeOut(),
    ) {
        if (searchResults.isEmpty) {
            val isLearn = query.trim().equals("/learn", ignoreCase = true) || query.contains("learn", ignoreCase = true)
            val uriHandler = LocalUriHandler.current
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        top = contentPadding.calculateTopPadding() + 32.dp,
                        bottom = contentPadding.calculateBottomPadding(),
                    ),
                contentAlignment = Alignment.TopCenter,
            ) {
                ChannelLoadingPlaceholder(
                    lottieRes = if (isLearn) R.raw.anim_duck_learn else R.raw.anim_duck_empty,
                    title = if (isLearn) "Storage & Search Guides (/learn)" else stringResource(R.string.no_results_found),
                    subtitle = if (isLearn) {
                        "Learn how to use filters, folder navigation, and video search shortcuts."
                    } else {
                        "No videos or folders matched your query."
                    },
                    isLoading = false,
                    showBoostIcon = false,
                    showLearnIcon = isLearn,
                    actionButtonText = if (isLearn) "Open Guides (/learn)" else null,
                    onActionClick = if (isLearn) {
                        {
                            try {
                                uriHandler.openUri("https://t.me/kryptonplayerbot?start=learn")
                            } catch (_: Exception) {
                            }
                        }
                    } else {
                        null
                    },
                    suggestions = listOf("Movies", "Downloads", "Camera", "Telegram"),
                    onSuggestionClick = onHistoryItemClick,
                )
            }
        } else {
            MediaView(
                rootFolder = searchResults.asRootFolder(),
                preferences = preferences,
                lazyGridState = gridState,
                onFolderClick = onFolderClick,
                onVideoClick = onVideoClick,
                onVideoLoaded = onVideoLoaded,
                contentPadding = contentPadding,
            )
        }
    }
}
