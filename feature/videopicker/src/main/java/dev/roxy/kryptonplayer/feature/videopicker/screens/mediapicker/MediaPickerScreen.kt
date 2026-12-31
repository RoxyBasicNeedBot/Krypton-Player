package dev.roxy.kryptonplayer.feature.videopicker.screens.mediapicker

import android.net.Uri
import android.os.Build
import dev.roxy.kryptonplayer.core.common.CrashBreadcrumbs
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.ui.platform.LocalConfiguration
import android.content.res.Configuration
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.ZeroCornerSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.material3.OutlinedTextFieldDefaults
import dev.roxy.kryptonplayer.feature.videopicker.composables.FolderInfoDialog
import dev.roxy.kryptonplayer.feature.videopicker.composables.highlights.ExploreHighlightsSubNavBar
import dev.roxy.kryptonplayer.feature.videopicker.composables.highlights.ExploreSubMode
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import dev.roxy.kryptonplayer.core.ui.components.AnimatedAppLogo
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.NavigationBar
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.foundation.Image
import androidx.compose.material3.Surface

import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Widgets
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Scaffold

import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.LoadingIndicator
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewScreenSizes
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.isGranted
import com.google.accompanist.permissions.rememberPermissionState
import com.google.accompanist.permissions.shouldShowRationale
import dev.roxy.kryptonplayer.core.common.MainTargetTab
import dev.roxy.kryptonplayer.core.common.MediaPickerTabController
import dev.roxy.kryptonplayer.core.common.extensions.extractFirstPlayableUrl
import dev.roxy.kryptonplayer.core.common.extensions.isValidPlayableUri
import dev.roxy.kryptonplayer.core.common.hasMediaAccessPermission
import dev.roxy.kryptonplayer.core.common.storagePermissions
import dev.roxy.kryptonplayer.core.common.storagePermission
import dev.roxy.kryptonplayer.core.media.services.MediaService
import dev.roxy.kryptonplayer.core.model.ApplicationPreferences
import dev.roxy.kryptonplayer.core.model.Folder
import dev.roxy.kryptonplayer.core.model.MediaLayoutMode
import dev.roxy.kryptonplayer.core.model.MediaViewMode
import dev.roxy.kryptonplayer.core.model.Video
import dev.roxy.kryptonplayer.core.ui.R
import dev.roxy.kryptonplayer.core.ui.base.DataState
import dev.roxy.kryptonplayer.core.ui.components.CancelButton
import dev.roxy.kryptonplayer.core.ui.components.NextDialog
import dev.roxy.kryptonplayer.core.ui.components.NextTopAppBar
import dev.roxy.kryptonplayer.core.ui.composables.PermissionMissingView
import dev.roxy.kryptonplayer.core.ui.designsystem.NextIcons
import dev.roxy.kryptonplayer.core.ui.extensions.copy
import dev.roxy.kryptonplayer.core.ui.preview.DayNightPreview
import dev.roxy.kryptonplayer.core.ui.preview.VideoPickerPreviewParameterProvider
import dev.roxy.kryptonplayer.core.ui.theme.KryptonPlayerTheme
import dev.roxy.kryptonplayer.core.ui.theme.PremiumMeshBackground
import dev.roxy.kryptonplayer.core.ui.theme.LocalMeshBackgroundEnabled
import dev.roxy.kryptonplayer.core.ui.theme.ForceDarkContent
import dev.roxy.kryptonplayer.core.ui.components.AmbientThemeGlow
import dev.roxy.kryptonplayer.core.ui.components.MochiActionBottomSheet
import dev.roxy.kryptonplayer.core.ui.components.MochiActionSheetHeader
import dev.roxy.kryptonplayer.core.ui.components.MochiActionSheetRow
import dev.roxy.kryptonplayer.core.ui.components.MochiQuickActionTile
import dev.roxy.kryptonplayer.core.ui.components.MochyNavigationDock
import dev.roxy.kryptonplayer.core.ui.components.SimpFloatingNavigationBar
import dev.roxy.kryptonplayer.core.ui.components.MainNavTab
import dev.roxy.kryptonplayer.core.ui.liquidglass.PlatformBackdrop
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.rounded.Search
import dev.roxy.kryptonplayer.core.ui.liquidglass.rememberBackdrop
import dev.roxy.kryptonplayer.core.ui.liquidglass.layerBackdrop
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import dev.roxy.kryptonplayer.core.ui.components.MochyScrollBlurHeader
import dev.roxy.kryptonplayer.core.ui.components.MochyNetworkStreamButton
import dev.roxy.kryptonplayer.core.ui.components.MochyNetworkStreamSheet
import dev.roxy.kryptonplayer.core.ui.components.createMochyElementBlurEffect
import dev.roxy.kryptonplayer.core.ui.components.rememberMochyCollapseProgress
import kotlin.math.PI
import kotlin.math.sin
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import dev.roxy.kryptonplayer.core.common.playback.PlaybackMediaItem
import dev.roxy.kryptonplayer.core.ui.theme.LocalPlaybackController

import androidx.hilt.navigation.compose.hiltViewModel
import dev.roxy.kryptonplayer.feature.videopicker.composables.CenterCircularProgressBar
import dev.roxy.kryptonplayer.feature.videopicker.composables.MediaView
import dev.roxy.kryptonplayer.feature.videopicker.composables.MiniPlayerHostState
import dev.roxy.kryptonplayer.feature.videopicker.composables.shouldShowMiniPlayer
import dev.roxy.kryptonplayer.feature.videopicker.composables.TmdbExploreView
import dev.roxy.kryptonplayer.feature.videopicker.composables.NoVideosFound
import dev.roxy.kryptonplayer.feature.videopicker.composables.MovieDetailDialog
import dev.roxy.kryptonplayer.feature.videopicker.screens.search.EmbeddedSearchTabView
import dev.roxy.kryptonplayer.feature.videopicker.screens.search.TmdbSearchRoute
import dev.roxy.kryptonplayer.feature.videopicker.composables.ActorDetailDialog
import dev.roxy.kryptonplayer.core.ui.components.LiquidGlassIconButton
import dev.roxy.kryptonplayer.feature.videopicker.composables.QuickSettingsDialog
import dev.roxy.kryptonplayer.feature.videopicker.composables.RenameDialog
import dev.roxy.kryptonplayer.feature.videopicker.composables.TextIconToggleButton
import dev.roxy.kryptonplayer.feature.videopicker.composables.VideoInfoDialog
import dev.roxy.kryptonplayer.feature.videopicker.state.SelectedFolder
import dev.roxy.kryptonplayer.feature.videopicker.state.SelectedVideo
import dev.roxy.kryptonplayer.feature.videopicker.composables.rememberFolderPaletteColors
import dev.roxy.kryptonplayer.core.ui.theme.toImmersiveBackground
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.foundation.border
import dev.roxy.kryptonplayer.feature.videopicker.state.rememberSelectionManager
import android.content.Intent
import android.provider.DocumentsContract
import android.widget.Toast
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.rememberGraphicsLayer
import dev.roxy.kryptonplayer.core.ui.liquidglass.rememberGlassLuminance
import dev.roxy.kryptonplayer.core.ui.liquidglass.rememberGlassInteraction
import dev.roxy.kryptonplayer.core.ui.components.bouncyPress
import dev.roxy.kryptonplayer.core.ui.components.launchSafely
import dev.roxy.kryptonplayer.core.ui.liquidglass.drawInteractiveGlass
import dev.roxy.kryptonplayer.core.ui.liquidglass.liquidGlassBorderLaser
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.ui.draw.scale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.RocketLaunch
import dev.roxy.kryptonplayer.core.data.update.AppUpdateInfo
import dev.roxy.kryptonplayer.core.data.update.UpdateState
import dev.roxy.kryptonplayer.core.ui.components.ExpressiveUpdateBottomSheet
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent

@EntryPoint
@InstallIn(SingletonComponent::class)
interface MediaPickerEntryPoint {
    fun mediaService(): MediaService
}

private enum class FileOperationType {
    COPY,
    MOVE,
}

@Composable
fun MediaPickerRoute(
    viewModel: MediaPickerViewModel = hiltViewModel(),
    onPlayVideo: (uri: Uri) -> Unit,
    onPlayVideos: (uris: List<Uri>) -> Unit,
    onFolderClick: (folderPath: String) -> Unit,
    onSettingsClick: () -> Unit,
    onSearchClick: () -> Unit,
    onTelegramClick: () -> Unit,
    onNavigateUp: () -> Unit,
    onReelsClick: (videos: List<Video>, startIndex: Int, playlistKey: String) -> Unit,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val updateState by viewModel.updateState.collectAsStateWithLifecycle()
    val isUpdateSnoozed by viewModel.isUpdateSnoozed.collectAsStateWithLifecycle()

    MediaPickerScreen(
        uiState = uiState,
        updateState = updateState,
        isUpdateSnoozed = isUpdateSnoozed,
        onPlayVideo = onPlayVideo,
        onPlayVideos = onPlayVideos,
        onNavigateUp = onNavigateUp,
        onFolderClick = onFolderClick,
        onSettingsClick = onSettingsClick,
        onSearchClick = onSearchClick,
        onTelegramClick = onTelegramClick,
        onEvent = viewModel::onEvent,
        onReelsClick = onReelsClick,
        onSnoozeUpdate = viewModel::snoozeUpdatePrompt,
        onDownloadUpdate = { viewModel.downloadAndInstall(it) },
        onInstallUpdate = { viewModel.installApk(it) },
        onSkipUpdateVersion = { viewModel.skipVersion(it) },
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class, ExperimentalPermissionsApi::class)
@Composable
internal fun MediaPickerScreen(
    uiState: MediaPickerUiState,
    updateState: UpdateState = UpdateState.Idle,
    isUpdateSnoozed: Boolean = false,
    onNavigateUp: () -> Unit = {},
    onPlayVideo: (Uri) -> Unit = {},
    onPlayVideos: (List<Uri>) -> Unit = {},
    onFolderClick: (String) -> Unit = {},
    onSettingsClick: () -> Unit = {},
    onSearchClick: () -> Unit = {},
    onTelegramClick: () -> Unit = {},
    onEvent: (MediaPickerUiEvent) -> Unit = {},
    onReelsClick: (List<Video>, Int, String) -> Unit = { _, _, _ -> },
    onSnoozeUpdate: () -> Unit = {},
    onDownloadUpdate: (AppUpdateInfo) -> Unit = {},
    onInstallUpdate: (Uri?) -> Unit = {},
    onSkipUpdateVersion: (String) -> Unit = {},
) {
    val selectionManager = rememberSelectionManager()
    val playbackController = LocalPlaybackController.current
    val playbackState = playbackController?.state?.collectAsStateWithLifecycle()?.value
    val isMiniPlayerVisible = shouldShowMiniPlayer(playbackState)

    var showUpdateSheet by rememberSaveable { mutableStateOf(false) }
    var discoveredUpdateInfo by remember { mutableStateOf<AppUpdateInfo?>(null) }

    LaunchedEffect(updateState) {
        when (val state = updateState) {
            is UpdateState.Available -> discoveredUpdateInfo = state.info
            is UpdateState.Downloading -> if (state.info != null) discoveredUpdateInfo = state.info
            is UpdateState.ReadyToInstall -> if (state.info != null) discoveredUpdateInfo = state.info
            else -> {}
        }
    }

    val isUpdateAvailable = updateState is UpdateState.Available ||
            (updateState is UpdateState.Downloading && discoveredUpdateInfo != null) ||
            (updateState is UpdateState.ReadyToInstall && discoveredUpdateInfo != null)

    val shouldShowUpdatePill = isUpdateAvailable &&
            !isUpdateSnoozed &&
            !selectionManager.isInSelectionMode
    val context = LocalContext.current
    val permissionState = rememberPermissionState(permission = storagePermission)
    var hasMediaAccess by remember { mutableStateOf(context.hasMediaAccessPermission()) }
    val currentlyGranted = permissionState.status.isGranted || hasMediaAccess
    var wasMediaAccessGranted by remember { mutableStateOf(currentlyGranted) }

    val storagePermissionsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        val granted = context.hasMediaAccessPermission()
        hasMediaAccess = granted
        if (granted) {
            onEvent(MediaPickerUiEvent.Refresh)
        }
    }

    LaunchedEffect(currentlyGranted) {
        if (currentlyGranted && !wasMediaAccessGranted) {
            onEvent(MediaPickerUiEvent.Refresh)
        }
        wasMediaAccessGranted = currentlyGranted
    }
    val homeLazyGridState = rememberLazyGridState()
    val exploreScrollState = rememberScrollState()
    val highlightsScrollState = rememberScrollState()
    val bestOfScrollState = rememberScrollState()
    val savedScrollState = rememberScrollState()
    val folderLazyGridState = remember(uiState.folderName) { LazyGridState() }
    val lazyGridState = if (uiState.folderName == null) homeLazyGridState else folderLazyGridState

    val homeCollapseProgress by rememberMochyCollapseProgress(homeLazyGridState, enterDp = 24.dp, exitDp = 6.dp)
    val exploreMainCollapseProgress by rememberMochyCollapseProgress(exploreScrollState, enterDp = 24.dp, exitDp = 6.dp)
    val highlightsCollapseProgress by rememberMochyCollapseProgress(highlightsScrollState, enterDp = 24.dp, exitDp = 6.dp)
    val bestOfCollapseProgress by rememberMochyCollapseProgress(bestOfScrollState, enterDp = 24.dp, exitDp = 6.dp)
    val savedCollapseProgress by rememberMochyCollapseProgress(savedScrollState, enterDp = 24.dp, exitDp = 6.dp)

    val folderScrollOffset by remember(folderLazyGridState) {
        derivedStateOf {
            if (folderLazyGridState.firstVisibleItemIndex > 0) 1f
            else (folderLazyGridState.firstVisibleItemScrollOffset / 280f).coerceIn(0f, 1f)
        }
    }
    val selectVideoFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent(),
        onResult = { it?.let { onPlayVideo(it) } },
    )
    val mediaService = remember(context) {
        try {
            EntryPointAccessors.fromApplication(
                context.applicationContext,
                MediaPickerEntryPoint::class.java,
            ).mediaService()
        } catch (_: Throwable) {
            null
        }
    }
    val coroutineScope = rememberCoroutineScope()
    var pendingFileOperation by rememberSaveable { mutableStateOf<FileOperationType?>(null) }
    val copyMoveFolderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
        onResult = { treeUri ->
            val op = pendingFileOperation
            pendingFileOperation = null
            if (treeUri != null && op != null) {
                val selectedVideosToProcess = selectionManager.allSelectedVideos.toList()
                if (selectedVideosToProcess.isEmpty()) return@rememberLauncherForActivityResult

                coroutineScope.launch(Dispatchers.IO) {
                    try {
                        try {
                            context.contentResolver.takePersistableUriPermission(
                                treeUri,
                                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                            )
                        } catch (_: Exception) { }

                        val docUri = DocumentsContract.buildDocumentUriUsingTree(
                            treeUri,
                            DocumentsContract.getTreeDocumentId(treeUri),
                        )

                        var processedCount = 0
                        val successfulSourceUris = mutableListOf<Uri>()
                        selectedVideosToProcess.forEach { video ->
                            val sourceUri = video.uriString.toUri()
                            val fileName = video.nameWithExtension.ifBlank { video.name }
                            val createdDocUri = DocumentsContract.createDocument(
                                context.contentResolver,
                                docUri,
                                "video/*",
                                fileName,
                            ) ?: throw IOException("Could not create destination file: $fileName")

                            context.contentResolver.openInputStream(sourceUri).use { input ->
                                if (input == null) throw IOException("Could not open source file: $fileName")
                                context.contentResolver.openOutputStream(createdDocUri).use { output ->
                                    if (output == null) throw IOException("Could not write destination file: $fileName")
                                    input.copyTo(output)
                                }
                            }

                            if (op == FileOperationType.MOVE) {
                                successfulSourceUris.add(sourceUri)
                            }
                            processedCount++
                        }

                        if (op == FileOperationType.MOVE && successfulSourceUris.isNotEmpty()) {
                            if (mediaService != null) {
                                mediaService.deleteMedia(successfulSourceUris)
                            } else {
                                successfulSourceUris.forEach { uri ->
                                    try {
                                        DocumentsContract.deleteDocument(context.contentResolver, uri)
                                    } catch (_: Exception) {
                                        context.contentResolver.delete(uri, null, null)
                                    }
                                }
                            }
                        }

                        withContext(Dispatchers.Main) {
                            val message = if (op == FileOperationType.COPY) {
                                "Successfully copied $processedCount video(s)"
                            } else {
                                "Successfully moved $processedCount video(s)"
                            }
                            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                            selectionManager.exitSelectionMode()
                            onEvent(MediaPickerUiEvent.Refresh)
                        }
                    } catch (e: Exception) {
                        withContext(Dispatchers.Main) {
                            Toast.makeText(
                                context,
                                "Operation failed: ${e.localizedMessage ?: "Unknown error"}",
                                Toast.LENGTH_LONG,
                            ).show()
                        }
                    }
                }
            }
        },
    )

    val backdrop = rememberBackdrop()

    // TMDB States
    val tmdbExploreViewModel: TmdbExploreViewModel = hiltViewModel()
    val tmdbExploreState by tmdbExploreViewModel.uiState.collectAsStateWithLifecycle()
    val exploreSeeAllGridState = remember(tmdbExploreState.activeSeeAllCategory) { LazyGridState() }
    val exploreSeeAllCollapseState = rememberMochyCollapseProgress(exploreSeeAllGridState, enterDp = 24.dp, exitDp = 6.dp)
    val exploreSeeAllCollapseProgress by exploreSeeAllCollapseState

    var detailBackStack by remember { mutableStateOf<List<TmdbDetailDestination>>(emptyList()) }
    var selectedTab by rememberSaveable { mutableStateOf(MediaPickerTab.HOME) }
    var snapNextTabSwitch by remember { mutableStateOf(false) }
    var exploreSubMode by rememberSaveable { mutableStateOf(ExploreSubMode.EXPLORE) }

    val profilePrefs = remember { context.getSharedPreferences("krypton_profile_prefs", Context.MODE_PRIVATE) }
    var profilePicUri by remember { mutableStateOf(profilePrefs.getString("profile_pic_uri", null)) }
    var currentUsername by remember {
        mutableStateOf(profilePrefs.getString("username", null)?.takeIf { it.isNotBlank() } ?: "Roxy")
    }

    DisposableEffect(profilePrefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
            if (key == "profile_pic_uri") {
                profilePicUri = prefs.getString("profile_pic_uri", null)
            } else if (key == "username") {
                currentUsername = prefs.getString("username", null)?.takeIf { it.isNotBlank() } ?: "Roxy"
            }
        }
        profilePrefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose {
            profilePrefs.unregisterOnSharedPreferenceChangeListener(listener)
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        val currentAccess = context.hasMediaAccessPermission()
        if (currentAccess != hasMediaAccess) {
            hasMediaAccess = currentAccess
            if (currentAccess) {
                onEvent(MediaPickerUiEvent.Refresh)
            }
        }
        val target = MediaPickerTabController.targetTab.value
        if (target != null) {
            snapNextTabSwitch = true
            when (target) {
                MainTargetTab.HOME -> {
                    selectedTab = MediaPickerTab.HOME
                }
                MainTargetTab.SEARCH -> {
                    selectedTab = MediaPickerTab.SEARCH
                }
                MainTargetTab.EXPLORE -> {
                    detailBackStack = emptyList()
                    selectedTab = MediaPickerTab.EXPLORE
                }
            }
            MediaPickerTabController.targetTab.value = null
        }
    }

    LaunchedEffect(Unit) {
        MediaPickerTabController.targetTab.collect { target ->
            if (target != null) {
                val shouldSnap = MediaPickerTabController.pendingSnap.value
                val nextTab = when (target) {
                    MainTargetTab.HOME -> MediaPickerTab.HOME
                    MainTargetTab.SEARCH -> MediaPickerTab.SEARCH
                    MainTargetTab.EXPLORE -> MediaPickerTab.EXPLORE
                }
                if (nextTab == MediaPickerTab.EXPLORE && selectedTab != MediaPickerTab.EXPLORE) {
                    detailBackStack = emptyList()
                }
                if (selectedTab != nextTab) {
                    snapNextTabSwitch = shouldSnap
                    selectedTab = nextTab
                }
                MediaPickerTabController.pendingSnap.value = false
                MediaPickerTabController.targetTab.value = null
            }
        }
    }

    LaunchedEffect(selectedTab) {
        when (selectedTab) {
            MediaPickerTab.HOME -> MediaPickerTabController.reportActiveTab(MainTargetTab.HOME)
            MediaPickerTab.SEARCH -> MediaPickerTabController.reportActiveTab(MainTargetTab.SEARCH)
            MediaPickerTab.EXPLORE -> MediaPickerTabController.reportActiveTab(MainTargetTab.EXPLORE)
            MediaPickerTab.SETTINGS -> Unit
        }
    }

    val currentDestination = detailBackStack.lastOrNull()

    BackHandler(enabled = detailBackStack.isNotEmpty()) {
        detailBackStack = detailBackStack.dropLast(1)
    }

    BackHandler(enabled = selectedTab == MediaPickerTab.EXPLORE && tmdbExploreState.activeHighlightDetail != null && detailBackStack.isEmpty()) {
        tmdbExploreViewModel.closeHighlight()
    }

    BackHandler(enabled = selectedTab == MediaPickerTab.EXPLORE && tmdbExploreState.activeSeeAllCategory != null && tmdbExploreState.activeHighlightDetail == null && detailBackStack.isEmpty()) {
        tmdbExploreViewModel.clearSeeAll()
    }

    BackHandler(enabled = selectedTab == MediaPickerTab.EXPLORE && exploreSubMode != ExploreSubMode.EXPLORE && tmdbExploreState.activeSeeAllCategory == null && tmdbExploreState.activeHighlightDetail == null && detailBackStack.isEmpty()) {
        if (exploreSubMode == ExploreSubMode.BEST_OF && tmdbExploreState.selectedBestOfCategory != BestOfCategory.HOME) {
            tmdbExploreViewModel.selectBestOfCategory(BestOfCategory.HOME)
        } else {
            exploreSubMode = ExploreSubMode.EXPLORE
        }
    }

    BackHandler(enabled = selectedTab != MediaPickerTab.HOME && !(selectedTab == MediaPickerTab.EXPLORE && exploreSubMode != ExploreSubMode.EXPLORE) && tmdbExploreState.activeSeeAllCategory == null && detailBackStack.isEmpty()) {
        snapNextTabSwitch = false
        selectedTab = MediaPickerTab.HOME
    }

    var searchTabFocusTrigger by remember { mutableStateOf(0) }
    LaunchedEffect(Unit) {
        var initial = true
        MediaPickerTabController.searchFocusTrigger.collect { tick ->
            if (initial) {
                initial = false
            } else if (tick > 0) {
                snapNextTabSwitch = false
                selectedTab = MediaPickerTab.SEARCH
                searchTabFocusTrigger += 1
            }
        }
    }
    var showMoreMenu by rememberSaveable { mutableStateOf(false) }
    var showQuickSettingsDialog by rememberSaveable { mutableStateOf(false) }
    var showUrlDialog by rememberSaveable { mutableStateOf(false) }
    var showFolderInfoDialog by rememberSaveable { mutableStateOf(false) }
    var isManualPullToRefresh by remember { mutableStateOf(false) }

    LaunchedEffect(uiState.refreshing) {
        if (!uiState.refreshing) {
            isManualPullToRefresh = false
        }
    }

    // In-Folder search states (searches only within current folder)
    var isFolderSearching by rememberSaveable { mutableStateOf(false) }
    var folderSearchQuery by rememberSaveable { mutableStateOf("") }
    val searchFocusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current

    LaunchedEffect(uiState.folderName) {
        isFolderSearching = false
        folderSearchQuery = ""
    }

    LaunchedEffect(isFolderSearching) {
        if (isFolderSearching) {
            kotlinx.coroutines.delay(120)
            searchFocusRequester.requestFocus()
            keyboardController?.show()
        }
    }

    var showRenameActionFor: Video? by rememberSaveable { mutableStateOf(null) }
    var showInfoActionFor: Video? by rememberSaveable { mutableStateOf(null) }
    var showDeleteVideosConfirmation by rememberSaveable { mutableStateOf(false) }

    val selectedItemsSize = selectionManager.selectedFolders.size + selectionManager.selectedVideos.size
    val totalItemsSize = (uiState.mediaDataState as? DataState.Success)?.value?.run { folderList.size + mediaList.size } ?: 0



    val rawFolderForBg = (uiState.mediaDataState as? DataState.Success)?.value
    val isInsideFolder = uiState.folderName != null
    val folderCoverModel = remember(rawFolderForBg, isInsideFolder) {
        if (!isInsideFolder || rawFolderForBg == null) null
        else {
            val targetVideo = rawFolderForBg.recentlyPlayedVideo ?: rawFolderForBg.firstVideo ?: rawFolderForBg.mediaList.firstOrNull() ?: rawFolderForBg.allMediaList.firstOrNull()
            targetVideo?.let { video ->
                when {
                    !video.artworkUri.isNullOrBlank() -> video.artworkUri
                    video.isImage -> video.uriString.ifEmpty { video.path }
                    video.uriString.isNotBlank() && !video.uriString.startsWith("http") -> video.uriString
                    video.path.isNotBlank() -> video.path
                    else -> null
                }
            }
        }
    }
    val (folderDominant, _, _) = rememberFolderPaletteColors(folderCoverModel)
    val folderBackgroundColor by animateColorAsState(
        targetValue = if (isInsideFolder && !isFolderSearching) folderDominant.toImmersiveBackground() else MaterialTheme.colorScheme.surface,
        animationSpec = spring(stiffness = Spring.StiffnessLow),
        label = "folderBackgroundColor",
    )

    PremiumMeshBackground(
        enabled = LocalMeshBackgroundEnabled.current && uiState.folderName == null,
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (isInsideFolder && !isFolderSearching) Modifier.background(folderBackgroundColor)
                    else Modifier
                )
        ) {
            val isWideScreen = maxWidth >= 600.dp

                val isHomeRoot = selectedTab == MediaPickerTab.HOME && uiState.folderName == null && !selectionManager.isInSelectionMode
                val isInsideExploreSeeAll = selectedTab == MediaPickerTab.EXPLORE && !selectionManager.isInSelectionMode && tmdbExploreState.activeSeeAllCategory != null
                val isExploreRoot = selectedTab == MediaPickerTab.EXPLORE && !selectionManager.isInSelectionMode && !isInsideExploreSeeAll
                val isSearchRoot = selectedTab == MediaPickerTab.SEARCH && uiState.folderName == null && !selectionManager.isInSelectionMode
                val isBottomNavVisible = uiState.folderName == null && currentDestination == null && !selectionManager.isInSelectionMode && !isInsideExploreSeeAll
                val isExploreSubNavVisible = isBottomNavVisible && selectedTab == MediaPickerTab.EXPLORE && tmdbExploreState.activeSeeAllCategory == null
                val targetReelsFabBottomPadding =
                    (if (isBottomNavVisible) 80.dp else 0.dp) +
                        (if (isMiniPlayerVisible) 76.dp else 0.dp)
                val reelsFabBottomPadding by animateDpAsState(
                    targetValue = targetReelsFabBottomPadding,
                    animationSpec = spring(
                        dampingRatio = 0.84f,
                        stiffness = 460f,
                    ),
                    label = "reelsFabBottomPadding",
                )
                val exploreCollapseProgress = when {
                    exploreSubMode == ExploreSubMode.HIGHLIGHTS -> highlightsCollapseProgress
                    exploreSubMode == ExploreSubMode.BEST_OF -> bestOfCollapseProgress
                    exploreSubMode == ExploreSubMode.SAVED -> savedCollapseProgress
                    else -> exploreMainCollapseProgress
                }

                Scaffold(
                    containerColor = Color.Transparent,
                    modifier = Modifier.fillMaxSize(),
                floatingActionButton = {
                    val currentVideos = (uiState.mediaDataState as? DataState.Success)?.value?.mediaList ?: emptyList()
                    if (currentVideos.isNotEmpty() && !selectionManager.isInSelectionMode && selectedTab == MediaPickerTab.HOME) {
                        val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
                        Box(
                            modifier = Modifier
                                .padding(bottom = reelsFabBottomPadding.coerceAtLeast(0.dp))
                                .size(56.dp)
                                .shadow(
                                    elevation = 8.dp,
                                    shape = CircleShape,
                                    spotColor = Color.Black.copy(alpha = 0.35f),
                                )
                                .clip(CircleShape)
                                .then(
                                    if (backdrop != null) {
                                        Modifier.drawInteractiveGlass(
                                            isDark = isDark,
                                            backdrop = backdrop,
                                            layer = null,
                                            luminance = { 0.5f },
                                            shape = CircleShape,
                                            interaction = null,
                                            minScrim = 0.12f,
                                            maxScrim = 0.35f,
                                        )
                                    } else {
                                        Modifier.background(
                                            if (isDark) Color(0x33FFFFFF) else Color(0x66FFFFFF)
                                        )
                                    }
                                )
                                .liquidGlassBorderLaser(
                                    laserColor = Color(0xFFFFD54F),
                                    coreColor = Color(0xFFFFFBEB),
                                    haloColor = Color(0xFFF59E0B),
                                    speedMillis = 3600,
                                    strokeWidth = 1.3.dp,
                                    glowWidth = 3.5.dp,
                                )
                                .bouncyPress()
                                .clickable {
                                    CrashBreadcrumbs.recordClick("Reels FAB (Liquid Glass)", "MediaPickerScreen", "Opening Reels with ${currentVideos.size} videos")
                                    onReelsClick(currentVideos, 0, uiState.folderName ?: "All Videos")
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painter = painterResource(id = NextIcons.Reel),
                                contentDescription = "Reels",
                                tint = Color.White,
                                modifier = Modifier.size(26.dp),
                            )
                        }
                    }
                },
                topBar = {
                    if (selectedTab == MediaPickerTab.HOME && uiState.folderName != null && isFolderSearching) {
                        NextTopAppBar(
                            title = {
                                OutlinedTextField(
                                    value = folderSearchQuery,
                                    onValueChange = { folderSearchQuery = it },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .focusRequester(searchFocusRequester),
                                    placeholder = {
                                        Text(
                                            text = "Search in ${uiState.folderName}...",
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    singleLine = true,
                                    shape = CircleShape,
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                                        unfocusedBorderColor = Color.Transparent,
                                    ),
                                    trailingIcon = {
                                        if (folderSearchQuery.isNotEmpty()) {
                                            IconButton(onClick = { folderSearchQuery = "" }) {
                                                Icon(
                                                    imageVector = NextIcons.Close,
                                                    contentDescription = "Clear search",
                                                )
                                            }
                                        }
                                    },
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                    keyboardActions = KeyboardActions(onSearch = {
                                        keyboardController?.hide()
                                    }),
                                )
                            },
                            navigationIcon = {
                                IconButton(onClick = {
                                    isFolderSearching = false
                                    folderSearchQuery = ""
                                }) {
                                    Icon(
                                        imageVector = NextIcons.ArrowBack,
                                        contentDescription = "Exit search",
                                    )
                                }
                            },
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
                            ),
                        )
                    } else if (selectedTab == MediaPickerTab.HOME && uiState.folderName != null && !selectionManager.isInSelectionMode) {
                        val folderTitle = uiState.folderName ?: ""
                        val currentFolder = (uiState.mediaDataState as? DataState.Success)?.value
                        val folderVideos = currentFolder?.let {
                            if (it.allMediaList.isNotEmpty()) it.allMediaList else it.mediaList
                        } ?: emptyList()
                        val p = folderScrollOffset.coerceIn(0f, 1f)
                        val titleAlpha = ((p - 0.16f) / 0.84f).coerceIn(0f, 1f)

                        MochyScrollBlurHeader(
                            scrollFraction = p,
                            backdrop = backdrop,
                            tintColor = folderBackgroundColor,
                            animateFraction = false,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(60.dp)
                                    .padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                LiquidGlassIconButton(
                                    onClick = onNavigateUp,
                                    size = 40.dp,
                                    backdrop = backdrop,
                                ) {
                                    Icon(
                                        imageVector = NextIcons.ArrowBack,
                                        contentDescription = stringResource(id = R.string.navigate_up),
                                        tint = Color.White,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }

                                Spacer(modifier = Modifier.width(10.dp))

                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .graphicsLayer {
                                            alpha = titleAlpha
                                            translationY = (1f - titleAlpha) * 8.dp.toPx()
                                            val s = 0.94f + 0.06f * titleAlpha
                                            scaleX = s
                                            scaleY = s
                                            transformOrigin = TransformOrigin(0f, 0.5f)
                                        },
                                ) {
                                    Text(
                                        text = folderTitle,
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            fontWeight = FontWeight.Bold,
                                        ),
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "${folderVideos.size} ${if (folderVideos.size == 1) "video" else "videos"}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White.copy(alpha = 0.70f),
                                        maxLines = 1,
                                    )
                                }

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    LiquidGlassIconButton(
                                        onClick = { isFolderSearching = true },
                                        size = 40.dp,
                                        backdrop = backdrop,
                                    ) {
                                        Icon(
                                            imageVector = NextIcons.Search,
                                            contentDescription = "Search videos in folder",
                                            tint = Color.White,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                    Box {
                                        LiquidGlassIconButton(
                                            onClick = { showMoreMenu = true },
                                            size = 40.dp,
                                            backdrop = backdrop,
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.MoreVert,
                                                contentDescription = "Folder options",
                                                tint = Color.White,
                                                modifier = Modifier.size(20.dp),
                                            )
                                        }
                                        if (currentFolder != null) {
                                            FolderMoreMenuContent(
                                                expanded = showMoreMenu,
                                                onDismissRequest = { showMoreMenu = false },
                                                folder = currentFolder,
                                                currentLayoutMode = uiState.preferences.mediaLayoutMode,
                                                onPlayAll = {
                                                    showMoreMenu = false
                                                    val videos = if (currentFolder.allMediaList.isNotEmpty()) currentFolder.allMediaList else currentFolder.mediaList
                                                    if (videos.isNotEmpty()) {
                                                        onPlayVideos(videos.map { it.uriString.toUri() })
                                                    }
                                                },
                                                onShuffleAll = {
                                                    showMoreMenu = false
                                                    val videos = (if (currentFolder.allMediaList.isNotEmpty()) currentFolder.allMediaList else currentFolder.mediaList).shuffled()
                                                    if (videos.isNotEmpty()) {
                                                        onPlayVideos(videos.map { it.uriString.toUri() })
                                                    }
                                                },
                                                onSelectVideos = {
                                                    showMoreMenu = false
                                                    selectionManager.enterSelectionMode()
                                                },
                                                onSortClick = {
                                                    showMoreMenu = false
                                                    showQuickSettingsDialog = true
                                                },
                                                onToggleLayoutMode = {
                                                    showMoreMenu = false
                                                    val newMode = if (uiState.preferences.mediaLayoutMode == MediaLayoutMode.GRID) {
                                                        MediaLayoutMode.LIST
                                                    } else {
                                                        MediaLayoutMode.GRID
                                                    }
                                                    onEvent(MediaPickerUiEvent.UpdateMenu(uiState.preferences.copy(mediaLayoutMode = newMode)))
                                                },
                                                onRefresh = {
                                                    showMoreMenu = false
                                                    onEvent(MediaPickerUiEvent.Refresh)
                                                },
                                                onShowFolderInfo = {
                                                    showMoreMenu = false
                                                    showFolderInfoDialog = true
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    } else if (selectedTab == MediaPickerTab.SETTINGS || isSearchRoot) {
                        // MochySettingsView and EmbeddedSearchTabView render their own full-bleed Mochi glass headers.
                    } else if (isHomeRoot) {
                        val p = homeCollapseProgress.coerceIn(0f, 1f)
                        val logoAlpha = (1f - p * 1.65f).coerceIn(0f, 1f)
                        val homeAlpha = ((p - 0.22f) / 0.78f).coerceIn(0f, 1f)
                        MochyScrollBlurHeader(
                            scrollFraction = p,
                            backdrop = backdrop,
                            animateFraction = false,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(60.dp)
                                    .padding(horizontal = 16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Box(
                                    modifier = Modifier.weight(1f),
                                    contentAlignment = Alignment.CenterStart,
                                ) {
                                    if (logoAlpha > 0.001f) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier.graphicsLayer {
                                                alpha = logoAlpha
                                                val scale = 1f - p * 0.22f
                                                scaleX = scale
                                                scaleY = scale
                                                transformOrigin = TransformOrigin(0f, 0.5f)
                                                val blurPx = ((p * 15f) / 3f).toInt() * 3f
                                                renderEffect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && blurPx > 0.5f) {
                                                    createMochyElementBlurEffect(blurPx)
                                                } else {
                                                    null
                                                }
                                            },
                                        ) {
                                            AnimatedAppLogo(
                                                modifier = Modifier.size(26.dp),
                                                useGradient = false,
                                                singleColor = MaterialTheme.colorScheme.onSurface,
                                                animateOnEntry = true,
                                                allowTapToReplay = true,
                                            )
                                            Text(
                                                text = stringResource(R.string.app_name),
                                                style = MaterialTheme.typography.titleLarge.copy(
                                                    fontWeight = FontWeight.SemiBold,
                                                    letterSpacing = 0.25.sp,
                                                ),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }

                                    if (homeAlpha > 0.001f) {
                                        Text(
                                            text = "Home",
                                            style = MaterialTheme.typography.headlineSmall.copy(
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 26.sp,
                                                letterSpacing = (-0.5).sp,
                                            ),
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.graphicsLayer {
                                                alpha = homeAlpha
                                                val scale = 0.90f + 0.10f * homeAlpha
                                                scaleX = scale
                                                scaleY = scale
                                                transformOrigin = TransformOrigin(0f, 0.5f)
                                                val blurPx = (((1f - homeAlpha) * 14f) / 3f).toInt() * 3f
                                                renderEffect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && blurPx > 0.5f) {
                                                    createMochyElementBlurEffect(blurPx)
                                                } else {
                                                    null
                                                }
                                            },
                                        )
                                    }
                                }

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.graphicsLayer {
                                        val s = 1f - p * 0.06f
                                        scaleX = s
                                        scaleY = s
                                        transformOrigin = TransformOrigin(1f, 0.5f)
                                    },
                                ) {
                                    MochyNetworkStreamButton(
                                        onClick = {
                                            CrashBreadcrumbs.recordClick("Link / Network Stream Icon", "Home Top Bar", "Opening Network Stream Dialog")
                                            showUrlDialog = true
                                        },
                                        size = 38.dp,
                                        contentDescription = stringResource(id = R.string.open_network_stream),
                                        tint = MaterialTheme.colorScheme.onSurface,
                                        backdrop = backdrop,
                                    )
                                    AnimatedTelegramButton(
                                        onClick = {
                                            CrashBreadcrumbs.recordClick("Telegram Cloud Icon", "Home Top Bar", "Navigating to Telegram Screen")
                                            onTelegramClick()
                                        },
                                        backdrop = backdrop,
                                    )
                                    HeaderProfileAvatar(
                                        profilePicUri = profilePicUri,
                                        onClick = {
                                            CrashBreadcrumbs.recordClick("Profile Avatar Icon", "Home Top Bar", "Navigating to Krypton Hub")
                                            onSettingsClick()
                                        },
                                    )
                                }
                            }
                        }
                    } else if (isInsideExploreSeeAll) {
                        val activeCategory = tmdbExploreState.activeSeeAllCategory
                        if (activeCategory != null) {
                            val rawSeeAllItems = when (activeCategory) {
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
                            val categoryCount = remember(activeCategory, rawSeeAllItems) {
                                rawSeeAllItems.distinctBy { it.uniqueKey }.size
                            }
                            val kindLabel = when (activeCategory) {
                                ExploreCategory.POPULAR_ACTORS -> if (categoryCount == 1) "person" else "people"
                                ExploreCategory.TRENDING_TV, ExploreCategory.TOP_RATED_TV -> "series"
                                else -> if (categoryCount == 1) "movie" else "movies"
                            }
                            val p = exploreSeeAllCollapseProgress.coerceIn(0f, 1f)
                            val titleAlpha = ((p - 0.14f) / 0.86f).coerceIn(0f, 1f)

                            MochyScrollBlurHeader(
                                scrollFraction = p,
                                backdrop = backdrop,
                                tintColor = Color(0xFF07080A),
                                animateFraction = false,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(62.dp)
                                        .padding(horizontal = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    LiquidGlassIconButton(
                                        onClick = tmdbExploreViewModel::clearSeeAll,
                                        size = 40.dp,
                                        backdrop = backdrop,
                                    ) {
                                        Icon(
                                            imageVector = NextIcons.ArrowBack,
                                            contentDescription = "Back",
                                            tint = Color.White,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }

                                    Spacer(modifier = Modifier.width(10.dp))

                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .graphicsLayer {
                                                alpha = titleAlpha
                                                translationY = (1f - titleAlpha) * 8.dp.toPx()
                                                val s = 0.92f + 0.08f * titleAlpha
                                                scaleX = s
                                                scaleY = s
                                                transformOrigin = TransformOrigin(0f, 0.5f)
                                                val blurPx = (1f - titleAlpha) * 12f
                                                renderEffect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && blurPx > 0.5f) {
                                                    createMochyElementBlurEffect(blurPx)
                                                } else {
                                                    null
                                                }
                                            },
                                    ) {
                                        Text(
                                            text = activeCategory.displayName,
                                            style = MaterialTheme.typography.titleMedium.copy(
                                                fontWeight = FontWeight.Bold,
                                            ),
                                            color = Color.White,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = "$categoryCount $kindLabel",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White.copy(alpha = 0.70f),
                                            maxLines = 1,
                                        )
                                    }

                                    Spacer(modifier = Modifier.width(8.dp))

                                    LiquidGlassIconButton(
                                        onClick = {
                                            CrashBreadcrumbs.recordClick("Search Icon", "Explore See All Top Bar", "Opening TMDB Search")
                                            detailBackStack = detailBackStack + TmdbDetailDestination.TmdbSearch
                                        },
                                        size = 40.dp,
                                        backdrop = backdrop,
                                    ) {
                                        Icon(
                                            imageVector = NextIcons.Search,
                                            contentDescription = "Search Movies, Shows & Actors",
                                            tint = Color.White,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                }
                            }
                        }
                    } else if (isExploreRoot) {
                        val p = exploreCollapseProgress.coerceIn(0f, 1f)
                        MochyScrollBlurHeader(
                            scrollFraction = p,
                            backdrop = backdrop,
                            animateFraction = false,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(62.dp)
                                    .padding(horizontal = 16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Box(
                                    modifier = Modifier.weight(1f),
                                    contentAlignment = Alignment.CenterStart,
                                ) {
                                    val subAlpha = (1f - p * 1.8f).coerceIn(0f, 1f)
                                    Text(
                                        text = "Explore",
                                        style = MaterialTheme.typography.headlineSmall.copy(
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 27.sp,
                                            letterSpacing = (-0.4).sp,
                                        ),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.graphicsLayer {
                                            translationY = -7.dp.toPx() * (1f - p)
                                            val scale = 1f - 0.16f * p
                                            scaleX = scale
                                            scaleY = scale
                                            transformOrigin = TransformOrigin(0f, 0.5f)
                                            val blurPx = ((sin(p * PI.toFloat()) * 10f) / 3f).toInt() * 3f
                                            renderEffect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && blurPx > 0.5f) {
                                                createMochyElementBlurEffect(blurPx)
                                            } else {
                                                null
                                            }
                                        },
                                    )
                                    if (subAlpha > 0.001f) {
                                        Text(
                                            text = "Movies, series & stars",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.74f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.graphicsLayer {
                                                alpha = subAlpha
                                                translationY = 13.dp.toPx() - p * 6.dp.toPx()
                                                val blurPx = ((p * 12f) / 3f).toInt() * 3f
                                                renderEffect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && blurPx > 0.5f) {
                                                    createMochyElementBlurEffect(blurPx)
                                                } else {
                                                    null
                                                }
                                            },
                                        )
                                    }
                                }

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.graphicsLayer {
                                        val s = 1f - p * 0.06f
                                        scaleX = s
                                        scaleY = s
                                        transformOrigin = TransformOrigin(1f, 0.5f)
                                    },
                                ) {
                                    LiquidGlassIconButton(
                                        onClick = {
                                            detailBackStack = detailBackStack + TmdbDetailDestination.TmdbSearch
                                        },
                                        size = 38.dp,
                                        backdrop = backdrop,
                                    ) {
                                        Icon(
                                            imageVector = NextIcons.Search,
                                            contentDescription = "Search Movies, Shows & Actors",
                                            modifier = Modifier.size(20.dp),
                                            tint = MaterialTheme.colorScheme.onSurface,
                                        )
                                    }
                                    HeaderProfileAvatar(
                                        profilePicUri = profilePicUri,
                                        onClick = {
                                            CrashBreadcrumbs.recordClick("Profile Avatar Icon", "Explore Top Bar", "Navigating to Krypton Hub")
                                            onSettingsClick()
                                        },
                                    )
                                }
                            }
                        }
                    } else {
                        NextTopAppBar(
                            title = {
                                val titleText = (uiState.folderName ?: stringResource(R.string.app_name)).takeIf { !selectionManager.isInSelectionMode } ?: ""
                                if (titleText.isNotEmpty()) {
                                    Text(
                                        text = titleText,
                                        style = MaterialTheme.typography.titleLarge.copy(
                                            fontWeight = FontWeight.SemiBold,
                                            letterSpacing = 0.2.sp
                                        ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            },
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = Color.Transparent,
                                scrolledContainerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                            ),
                            navigationIcon = {
                                if (selectionManager.isInSelectionMode) {
                                    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
                                    Row(
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .then(
                                                if (backdrop != null) {
                                                    Modifier.drawInteractiveGlass(
                                                        isDark = isDark,
                                                        backdrop = backdrop,
                                                        layer = null,
                                                        luminance = { 0.5f },
                                                        shape = CircleShape,
                                                        interaction = null,
                                                        minScrim = 0.16f,
                                                        maxScrim = 0.42f,
                                                    )
                                                } else {
                                                    Modifier.background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.85f))
                                                }
                                            )
                                            .border(
                                                width = 1.dp,
                                                brush = Brush.verticalGradient(
                                                    colors = listOf(
                                                        Color.White.copy(alpha = 0.35f),
                                                        Color.White.copy(alpha = 0.08f),
                                                    ),
                                                ),
                                                shape = CircleShape,
                                            )
                                            .bouncyPress()
                                            .clickable { selectionManager.exitSelectionMode() }
                                            .padding(horizontal = 12.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Icon(
                                            imageVector = NextIcons.Close,
                                            contentDescription = stringResource(id = R.string.navigate_up),
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Text(
                                            text = stringResource(R.string.m_n_selected, selectedItemsSize, totalItemsSize),
                                            style = MaterialTheme.typography.labelLarge,
                                        )
                                    }
                                } else if (selectedTab == MediaPickerTab.HOME && uiState.folderName != null) {
                                    FilledTonalIconButton(onClick = onNavigateUp) {
                                        Icon(
                                            imageVector = NextIcons.ArrowBack,
                                            contentDescription = stringResource(id = R.string.navigate_up),
                                        )
                                    }
                                }
                            },
                            actions = {
                                if (selectionManager.isInSelectionMode) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.padding(end = 4.dp),
                                    ) {
                                        LiquidGlassIconButton(
                                            onClick = {
                                                val uris = selectionManager.allSelectedVideos.map { it.uriString }
                                                if (uris.isNotEmpty()) {
                                                    onEvent(MediaPickerUiEvent.ShareVideos(uris))
                                                }
                                            },
                                            enabled = selectionManager.allSelectedVideos.isNotEmpty(),
                                            size = 38.dp,
                                            backdrop = backdrop,
                                        ) {
                                            Icon(
                                                imageVector = NextIcons.Share,
                                                contentDescription = stringResource(R.string.share),
                                                modifier = Modifier.size(20.dp),
                                                tint = MaterialTheme.colorScheme.onSurface,
                                            )
                                        }
                                        LiquidGlassIconButton(
                                            onClick = {
                                                if (selectedItemsSize != totalItemsSize) {
                                                    (uiState.mediaDataState as? DataState.Success)?.value?.let { folder ->
                                                        folder.folderList.forEach { selectionManager.selectFolder(it) }
                                                        folder.mediaList.forEach { selectionManager.selectVideo(it) }
                                                    }
                                                } else {
                                                    selectionManager.clearSelection()
                                                }
                                            },
                                            size = 38.dp,
                                            backdrop = backdrop,
                                        ) {
                                            Icon(
                                                imageVector = if (selectedItemsSize != totalItemsSize) {
                                                    NextIcons.SelectAll
                                                } else {
                                                    NextIcons.DeselectAll
                                                },
                                                contentDescription = if (selectedItemsSize != totalItemsSize) {
                                                    stringResource(R.string.select_all)
                                                } else {
                                                    stringResource(R.string.deselect_all)
                                                },
                                                modifier = Modifier.size(20.dp),
                                                tint = MaterialTheme.colorScheme.onSurface,
                                            )
                                        }
                                    }
                                }
                            },
                        )
                    }
                },
                bottomBar = {
                    if (selectionManager.isInSelectionMode) {
                        FloatingSelectionBar(
                            show = selectionManager.allSelectedVideos.isNotEmpty() || selectionManager.selectedFolders.isNotEmpty(),
                            showRenameAction = selectionManager.isSingleVideoSelected,
                            showInfoAction = selectionManager.isSingleVideoSelected,
                            backdrop = backdrop,
                            onPlayAction = {
                                val videoUris = selectionManager.allSelectedVideos.map { it.uriString.toUri() }
                                onPlayVideos(videoUris)
                                selectionManager.exitSelectionMode()
                            },
                            onCopyAction = {
                                pendingFileOperation = FileOperationType.COPY
                                if (!copyMoveFolderPickerLauncher.launchSafely(context, null)) {
                                    pendingFileOperation = null
                                }
                            },
                            onMoveAction = {
                                pendingFileOperation = FileOperationType.MOVE
                                if (!copyMoveFolderPickerLauncher.launchSafely(context, null)) {
                                    pendingFileOperation = null
                                }
                            },
                            onRenameAction = {
                                val selectedVideo = selectionManager.selectedVideos.firstOrNull() ?: return@FloatingSelectionBar
                                val video = (uiState.mediaDataState as? DataState.Success)?.value?.mediaList
                                    ?.find { it.uriString == selectedVideo.uriString } ?: return@FloatingSelectionBar
                                showRenameActionFor = video
                            },
                            onInfoAction = {
                                val selectedVideo = selectionManager.selectedVideos.firstOrNull() ?: return@FloatingSelectionBar
                                val video = (uiState.mediaDataState as? DataState.Success)?.value?.mediaList
                                    ?.find { it.uriString == selectedVideo.uriString } ?: return@FloatingSelectionBar
                                showInfoActionFor = video
                                selectionManager.clearSelection()
                            },
                            onDeleteAction = {
                                if (MediaService.willSystemAsksForDeleteConfirmation()) {
                                    onEvent(MediaPickerUiEvent.DeleteVideos(selectionManager.allSelectedVideos.map { it.uriString }))
                                    selectionManager.exitSelectionMode()
                                } else {
                                    showDeleteVideosConfirmation = true
                                }
                            },
                        )
                    }
                },
            ) { scaffoldPadding ->
                val hoistedDockClearance = if (isBottomNavVisible) 80.dp else 0.dp
                val isFolderDetail = uiState.folderName != null && !isFolderSearching
                val updatedScaffoldPadding = if (isFolderDetail && !selectionManager.isInSelectionMode) {
                    PaddingValues(
                        start = if (isWideScreen) 24.dp else 0.dp,
                        top = 0.dp,
                        end = if (isWideScreen) 24.dp else 0.dp,
                        bottom = scaffoldPadding.calculateBottomPadding() +
                                hoistedDockClearance +
                                (if (isMiniPlayerVisible) 80.dp else 0.dp) +
                                (if (isWideScreen) 16.dp else 0.dp),
                    )
                } else {
                    scaffoldPadding.copy(
                        start = if (isWideScreen) 24.dp else 0.dp,
                        end = if (isWideScreen) 24.dp else 0.dp,
                        bottom = scaffoldPadding.calculateBottomPadding() +
                                hoistedDockClearance +
                                (if (isMiniPlayerVisible) 80.dp else 0.dp) +
                                (if (isWideScreen) 16.dp else 0.dp),
                    )
                }

                AnimatedContent(
                    targetState = selectedTab,
                    transitionSpec = {
                        // When jumping from 4th nav (Settings Hub), let NavHost handle the single clean slide
                        // instead of double-sliding & double-fading inside layerBackdrop.
                        if (snapNextTabSwitch) {
                            EnterTransition.None togetherWith ExitTransition.None
                        } else if (targetState.ordinal > initialState.ordinal) {
                            (slideInHorizontally(animationSpec = spring(dampingRatio = 0.92f, stiffness = 420f)) { width -> width / 8 } +
                                fadeIn(animationSpec = spring(dampingRatio = 1f, stiffness = 480f)))
                                .togetherWith(
                                    slideOutHorizontally(animationSpec = spring(dampingRatio = 0.92f, stiffness = 420f)) { width -> -width / 8 } +
                                        fadeOut(animationSpec = spring(dampingRatio = 1f, stiffness = 480f)),
                                )
                        } else {
                            (slideInHorizontally(animationSpec = spring(dampingRatio = 0.92f, stiffness = 420f)) { width -> -width / 8 } +
                                fadeIn(animationSpec = spring(dampingRatio = 1f, stiffness = 480f)))
                                .togetherWith(
                                    slideOutHorizontally(animationSpec = spring(dampingRatio = 0.92f, stiffness = 420f)) { width -> width / 8 } +
                                        fadeOut(animationSpec = spring(dampingRatio = 1f, stiffness = 480f)),
                                )
                        }
                    },
                    label = "MediaTabTransition",
                    modifier = Modifier
                        .fillMaxSize()
                        .layerBackdrop(backdrop),
                ) { currentTab ->
                    if (currentTab == MediaPickerTab.HOME) {
                    when (uiState.mediaDataState) {
                        is DataState.Error -> {
                        }

                        is DataState.Loading -> {
                            CenterCircularProgressBar(modifier = Modifier.padding(scaffoldPadding))
                        }

                        is DataState.Success -> {
                            val content = @Composable {
                                PermissionMissingView(
                                    isGranted = hasMediaAccess || permissionState.status.isGranted,
                                    showRationale = permissionState.status.shouldShowRationale,
                                    permission = permissionState.permission,
                                    launchPermissionRequest = { storagePermissionsLauncher.launch(storagePermissions) },
                                ) {
                                    val rawFolder = uiState.mediaDataState.value
                                    if (rawFolder == null || (rawFolder.folderList.isEmpty() && rawFolder.mediaList.isEmpty())) {
                                        NoVideosFound(contentPadding = updatedScaffoldPadding)
                                        return@PermissionMissingView
                                    }

                                    val displayFolder = remember(rawFolder, isFolderSearching, folderSearchQuery) {
                                        if (isFolderSearching && folderSearchQuery.isNotBlank()) {
                                            val query = folderSearchQuery.trim()
                                            val poolOfVideos = if (rawFolder.folderList.isEmpty()) rawFolder.mediaList else rawFolder.allMediaList
                                            val matchingVideos = poolOfVideos.filter {
                                                it.displayName.contains(query, ignoreCase = true) ||
                                                it.nameWithExtension.contains(query, ignoreCase = true)
                                            }
                                            val matchingFolders = rawFolder.folderList.filter {
                                                it.name.contains(query, ignoreCase = true)
                                            }
                                            rawFolder.copy(
                                                mediaList = matchingVideos,
                                                folderList = matchingFolders,
                                            )
                                        } else {
                                            rawFolder
                                        }
                                    }

                                    if (isFolderSearching && folderSearchQuery.isNotBlank() && displayFolder.mediaList.isEmpty() && displayFolder.folderList.isEmpty()) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .padding(updatedScaffoldPadding),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Column(
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                                modifier = Modifier.padding(24.dp),
                                            ) {
                                                Icon(
                                                    imageVector = NextIcons.Search,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                                    modifier = Modifier.size(56.dp),
                                                )
                                                Text(
                                                    text = "No results found for \"$folderSearchQuery\"",
                                                    style = MaterialTheme.typography.titleMedium,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    textAlign = TextAlign.Center,
                                                )
                                                Text(
                                                    text = "No videos or subfolders in \"${uiState.folderName}\" matched your query.",
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    textAlign = TextAlign.Center,
                                                )
                                            }
                                        }
                                        return@PermissionMissingView
                                    }

                                    val rootFolder = displayFolder ?: rawFolder
                                    if (rootFolder == null || rootFolder.folderList.isEmpty() && rootFolder.mediaList.isEmpty()) {
                                        NoVideosFound(contentPadding = updatedScaffoldPadding)
                                        return@PermissionMissingView
                                    }

                                    val mediaViewContent = @Composable {
                                        MediaView(
                                            rootFolder = rootFolder,
                                            isFolderDetail = isFolderDetail,
                                            preferences = uiState.preferences,
                                            recentVideos = if (currentTab == MediaPickerTab.HOME) uiState.recentVideos else emptyList(),
                                            fullBleedHero = currentTab == MediaPickerTab.HOME && !isFolderDetail,
                                            onFolderClick = onFolderClick,
                                            onVideoClick = { onPlayVideo(it) },
                                            onPlayVideos = onPlayVideos,
                                            selectionManager = selectionManager,
                                            lazyGridState = lazyGridState,
                                            contentPadding = updatedScaffoldPadding,
                                            onVideoLoaded = { onEvent(MediaPickerUiEvent.AddToSync(it)) },
                                            onNavigateUp = onNavigateUp,
                                            onReelsClick = { videos ->
                                                onReelsClick(videos, 0, uiState.folderName ?: "All Videos")
                                            },
                                            onQuickSettingsClick = { showQuickSettingsDialog = true },
                                            onSearchClick = {
                                                if (uiState.folderName != null) {
                                                    isFolderSearching = true
                                                } else {
                                                    onSearchClick()
                                                }
                                            },
                                            onMoreClick = { showMoreMenu = !showMoreMenu },
                                            onPlayNext = { video ->
                                                val controller = playbackController
                                                val snapshot = controller?.state?.value
                                                if (controller != null && snapshot != null && !snapshot.isIdle && snapshot.currentItem != null) {
                                                    val mediaItem = PlaybackMediaItem(
                                                        mediaId = video.uriString,
                                                        uri = video.uriString.toUri(),
                                                        title = video.displayName.ifBlank { video.nameWithExtension },
                                                        artworkUri = video.artworkUri?.takeIf { it.isNotBlank() }?.toUri(),
                                                        durationMs = video.duration.coerceAtLeast(0L),
                                                    )
                                                    val insertIndex = (snapshot.currentIndex + 1).coerceIn(0, snapshot.playlist.size)
                                                    controller.addMediaItem(insertIndex, mediaItem)
                                                } else {
                                                    onPlayVideo(video.uriString.toUri())
                                                }
                                            },
                                            onShareVideo = { video ->
                                                onEvent(MediaPickerUiEvent.ShareVideos(listOf(video.uriString)))
                                            },
                                            onRenameVideo = { video ->
                                                showRenameActionFor = video
                                            },
                                            onInfoVideo = { video ->
                                                showInfoActionFor = video
                                            },
                                            onDeleteVideo = { video ->
                                                if (MediaService.willSystemAsksForDeleteConfirmation()) {
                                                    onEvent(MediaPickerUiEvent.DeleteVideos(listOf(video.uriString)))
                                                } else {
                                                    selectionManager.clearSelection()
                                                    selectionManager.selectVideo(video)
                                                    showDeleteVideosConfirmation = true
                                                }
                                            },
                                            moreMenuContent = {
                                                if (uiState.folderName == null) {
                                                    val folder = (uiState.mediaDataState as? DataState.Success)?.value
                                                    val videoToPlay = folder?.recentlyPlayedVideo ?: folder?.firstVideo
                                                    NavigationMoreMenuContent(
                                                        expanded = showMoreMenu,
                                                        onDismissRequest = { showMoreMenu = false },
                                                        onOpenLocalVideo = {
                                                            showMoreMenu = false
                                                            selectVideoFileLauncher.launch("video/*")
                                                        },
                                                        onOpenNetworkStream = {
                                                            showMoreMenu = false
                                                            showUrlDialog = true
                                                        },
                                                        onPlayRecentlyPlayed = {
                                                            showMoreMenu = false
                                                            if (videoToPlay != null) {
                                                                onPlayVideo(videoToPlay.uriString.toUri())
                                                            }
                                                        },
                                                        recentlyPlayedEnabled = videoToPlay != null,
                                                    )
                                                }
                                            },
                                        )
                                    }

                                    if (isFolderDetail) {
                                        ForceDarkContent {
                                            mediaViewContent()
                                        }
                                    } else {
                                        mediaViewContent()
                                    }
                                }
                            }

                            if (uiState.folderName == null) {
                                val pullToRefreshState = rememberPullToRefreshState()
                                val isExplicitRefreshing = uiState.refreshing && isManualPullToRefresh
                                PullToRefreshBox(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(start = scaffoldPadding.calculateStartPadding(LocalLayoutDirection.current)),
                                    isRefreshing = isExplicitRefreshing,
                                    state = pullToRefreshState,
                                    onRefresh = {
                                        isManualPullToRefresh = true
                                        onEvent(MediaPickerUiEvent.Refresh)
                                    },
                                    indicator = {
                                        PullToRefreshDefaults.IndicatorBox(
                                            state = pullToRefreshState,
                                            isRefreshing = isExplicitRefreshing,
                                            modifier = Modifier
                                                .align(Alignment.TopCenter)
                                                .padding(top = scaffoldPadding.calculateTopPadding())
                                                .size(56.dp),
                                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        ) {
                                            LoadingIndicator(
                                                modifier = Modifier
                                                    .align(Alignment.Center)
                                                    .size(28.dp),
                                                color = MaterialTheme.colorScheme.primary,
                                            )
                                        }
                                    },
                                ) {
                                    content()
                                }
                            } else {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(start = scaffoldPadding.calculateStartPadding(LocalLayoutDirection.current)),
                                ) {
                                    content()
                                }
                            }
                        }
                    }
                } else if (currentTab == MediaPickerTab.SEARCH) {
                    EmbeddedSearchTabView(
                        onPlayVideo = onPlayVideo,
                        onFolderClick = { path ->
                            snapNextTabSwitch = false
                            selectedTab = MediaPickerTab.HOME
                            onFolderClick(path)
                        },
                        contentPadding = updatedScaffoldPadding,
                        focusTrigger = searchTabFocusTrigger,
                        profilePicUri = profilePicUri,
                        onAvatarClick = onSettingsClick,
                    )
                } else if (currentTab == MediaPickerTab.EXPLORE) {
                    TmdbExploreView(
                        tmdbExploreState = tmdbExploreState,
                        onSeeAllCategoryClick = tmdbExploreViewModel::showSeeAll,
                        onClearSeeAll = tmdbExploreViewModel::clearSeeAll,
                        onTmdbMediaClick = { id, isTv ->
                            detailBackStack = detailBackStack + TmdbDetailDestination.MovieDetail(id, isTv)
                        },
                        onTmdbActorClick = { id ->
                            detailBackStack = detailBackStack + TmdbDetailDestination.ActorDetail(id)
                        },
                        onSearchClick = {
                            CrashBreadcrumbs.recordClick("Search Icon", "TmdbExploreView", "Opening TMDB Search")
                            detailBackStack = detailBackStack + TmdbDetailDestination.TmdbSearch
                        },
                        onLoadMore = tmdbExploreViewModel::loadNextPage,
                        contentPadding = updatedScaffoldPadding,
                        onRetry = tmdbExploreViewModel::fetchAllData,
                        scrollState = exploreScrollState,
                        seeAllGridState = exploreSeeAllGridState,
                        seeAllCollapseProgress = exploreSeeAllCollapseProgress,
                        subMode = exploreSubMode,
                        highlightsScrollState = highlightsScrollState,
                        onHighlightClick = tmdbExploreViewModel::openHighlight,
                        onToggleInterest = tmdbExploreViewModel::toggleInterest,
                        onAddCustomInterest = tmdbExploreViewModel::addCustomInterest,
                        onDismissHighlightsIntro = tmdbExploreViewModel::dismissHighlightsIntro,
                        onRefreshHighlights = { tmdbExploreViewModel.refreshHighlights() },
                        onCloseHighlightDetail = tmdbExploreViewModel::closeHighlight,
                        bestOfScrollState = bestOfScrollState,
                        onSelectBestOfCategory = tmdbExploreViewModel::selectBestOfCategory,
                        onEnsureBestOfCardEnriched = tmdbExploreViewModel::ensureBestOfCardEnriched,
                        onRefreshBestOf = { tmdbExploreViewModel.refreshBestOf() },
                        savedScrollState = savedScrollState,
                        onBrowseExploreFromSaved = { exploreSubMode = ExploreSubMode.EXPLORE },
                    )
                } else {
                    LaunchedEffect(currentTab) {
                        selectedTab = MediaPickerTab.HOME
                        onSettingsClick()
                    }
                }
            }
        }

        val chromeOwner = remember { Any() }
        LaunchedEffect(chromeOwner, isBottomNavVisible, isExploreSubNavVisible) {
            MiniPlayerHostState.updateMediaPickerChrome(
                owner = chromeOwner,
                bottomNavHidden = !isBottomNavVisible,
                exploreSubNavVisible = isExploreSubNavVisible,
            )
        }
        DisposableEffect(chromeOwner) {
            onDispose {
                MiniPlayerHostState.resetMediaPickerChrome(owner = chromeOwner)
            }
        }

        // Fixed overlay above the hoisted bottom dock so toggling Explore never resizes Scaffold padding.
        AnimatedVisibility(
            visible = isExploreSubNavVisible,
            enter = slideInVertically(
                initialOffsetY = { it / 2 },
                animationSpec = spring(dampingRatio = 0.86f, stiffness = 520f),
            ) + fadeIn(animationSpec = tween(160)),
            exit = slideOutVertically(
                targetOffsetY = { it / 2 },
                animationSpec = tween(140),
            ) + fadeOut(animationSpec = tween(130)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 82.dp),
        ) {
            ExploreHighlightsSubNavBar(
                selectedMode = exploreSubMode,
                onModeSelected = { nextMode ->
                    exploreSubMode = nextMode
                    if (nextMode == ExploreSubMode.BEST_OF) {
                        tmdbExploreViewModel.selectBestOfCategory(tmdbExploreState.selectedBestOfCategory)
                    }
                },
                backdrop = backdrop,
            )
        }
        val updatePillBottomPadding = (if (isBottomNavVisible) 88.dp else 12.dp) +
            (if (isExploreSubNavVisible) 54.dp else 0.dp) +
            (if (isMiniPlayerVisible) 76.dp else 0.dp)

        AnimatedVisibility(
            visible = shouldShowUpdatePill,
            enter = slideInVertically(
                initialOffsetY = { it },
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                ),
            ) + fadeIn(animationSpec = tween(350)),
            exit = slideOutVertically(
                targetOffsetY = { it },
                animationSpec = tween(250),
            ) + fadeOut(animationSpec = tween(200)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = updatePillBottomPadding, start = 16.dp, end = 16.dp)
                .widthIn(max = 540.dp)
                .fillMaxWidth(),
        ) {
            discoveredUpdateInfo?.let { updateInfo ->
                HomeScreenUpdatePill(
                    info = updateInfo,
                    updateState = updateState,
                    onClick = {
                        showUpdateSheet = true
                    },
                    onSnooze = onSnoozeUpdate,
                )
            }
        }
    }
}


    LaunchedEffect(lazyGridState.isScrollInProgress) {
        if (showMoreMenu && lazyGridState.isScrollInProgress) {
            showMoreMenu = false
        }
    }

    LaunchedEffect(selectionManager.isInSelectionMode) {
        if (selectionManager.isInSelectionMode) {
            showMoreMenu = false
        }
    }

    BackHandler(enabled = isFolderSearching) {
        isFolderSearching = false
        folderSearchQuery = ""
    }

    BackHandler(enabled = showFolderInfoDialog) {
        showFolderInfoDialog = false
    }

    BackHandler(enabled = showMoreMenu) {
        showMoreMenu = false
    }

    BackHandler(enabled = selectionManager.isInSelectionMode) {
        selectionManager.exitSelectionMode()
    }

    if (showQuickSettingsDialog) {
        QuickSettingsDialog(
            applicationPreferences = uiState.preferences,
            onDismiss = { showQuickSettingsDialog = false },
            updatePreferences = { onEvent(MediaPickerUiEvent.UpdateMenu(it)) },
            backdrop = backdrop,
        )
    }

    if (showUrlDialog) {
        NetworkUrlDialog(
            onDismiss = { showUrlDialog = false },
            onDone = { rawInput ->
                val candidate = extractFirstPlayableUrl(rawInput) ?: rawInput.trim()
                if (isValidPlayableUri(candidate)) {
                    onPlayVideo(candidate.toUri())
                } else {
                    Toast.makeText(context, "Enter a valid stream URL", Toast.LENGTH_SHORT).show()
                }
            },
            onProfileClick = {
                showUrlDialog = false
                onSettingsClick()
            },
        )
    }

    if (showFolderInfoDialog) {
        (uiState.mediaDataState as? DataState.Success)?.value?.let { currentFolder ->
            FolderInfoDialog(
                folder = currentFolder,
                onDismiss = { showFolderInfoDialog = false },
            )
        }
    }

    showRenameActionFor?.let { video ->
        RenameDialog(
            name = video.displayName,
            onDismiss = { showRenameActionFor = null },
            onDone = {
                onEvent(MediaPickerUiEvent.RenameVideo(video.uriString.toUri(), it))
                showRenameActionFor = null
                selectionManager.clearSelection()
            },
        )
    }

    showInfoActionFor?.let { video ->
        VideoInfoDialog(
            video = video,
            onDismiss = { showInfoActionFor = null },
        )
    }

    if (showDeleteVideosConfirmation) {
        DeleteConfirmationDialog(
            selectedVideos = selectionManager.selectedVideos,
            selectedFolders = selectionManager.selectedFolders,
            onConfirm = {
                onEvent(MediaPickerUiEvent.DeleteVideos(selectionManager.allSelectedVideos.map { it.uriString }))
                selectionManager.clearSelection()
                showDeleteVideosConfirmation = false
            },
            onCancel = { showDeleteVideosConfirmation = false },
        )
    }



    currentDestination?.let { destination ->
        when (destination) {
            is TmdbDetailDestination.MovieDetail -> {
                MovieDetailDialog(
                    movieId = destination.id,
                    isTvShow = destination.isTv,
                    onDismiss = { detailBackStack = detailBackStack.dropLast(1) },
                    onPlayVideo = { video ->
                        detailBackStack = emptyList() // Clear backstack on playback
                        onPlayVideo(video.uriString.toUri())
                    },
                    onActorClick = { actorId ->
                        detailBackStack = detailBackStack + TmdbDetailDestination.ActorDetail(actorId)
                    },
                    onMovieClick = { mediaId, isTv ->
                        detailBackStack = detailBackStack + TmdbDetailDestination.MovieDetail(mediaId, isTv)
                    }
                )
            }
            is TmdbDetailDestination.ActorDetail -> {
                ActorDetailDialog(
                    actorId = destination.id,
                    onDismiss = { detailBackStack = detailBackStack.dropLast(1) },
                    onMediaClick = { mediaId, isTv ->
                        detailBackStack = detailBackStack + TmdbDetailDestination.MovieDetail(mediaId, isTv)
                    }
                )
            }
            is TmdbDetailDestination.TmdbSearch -> {
                TmdbSearchRoute(
                    onNavigateUp = { detailBackStack = detailBackStack.dropLast(1) },
                    onMediaClick = { mediaId, isTv ->
                        detailBackStack = detailBackStack + TmdbDetailDestination.MovieDetail(mediaId, isTv)
                    },
                    onActorClick = { actorId ->
                        detailBackStack = detailBackStack + TmdbDetailDestination.ActorDetail(actorId)
                    }
                )
            }
        }
    }

    if (showUpdateSheet && discoveredUpdateInfo != null) {
        val currentVersionName = remember {
            try {
                val pInfo = context.packageManager.getPackageInfo(context.packageName, 0)
                pInfo.versionName ?: "1.0.0"
            } catch (_: Exception) {
                "1.0.0"
            }
        }

        ExpressiveUpdateBottomSheet(
            info = discoveredUpdateInfo!!,
            updateState = updateState,
            currentVersionName = currentVersionName,
            onDownload = {
                onDownloadUpdate(discoveredUpdateInfo!!)
            },
            onInstall = {
                val uri = (updateState as? UpdateState.ReadyToInstall)?.apkUri
                onInstallUpdate(uri)
            },
            onDismiss = {
                showUpdateSheet = false
            },
            onRemindLater = {
                showUpdateSheet = false
                onSnoozeUpdate()
            },
            onSkipVersion = {
                showUpdateSheet = false
                onSkipUpdateVersion(discoveredUpdateInfo!!.tagName.ifBlank { discoveredUpdateInfo!!.versionName })
            },
            onOpenReleaseUrl = if (discoveredUpdateInfo!!.releaseUrl.isNotBlank()) {
                {
                    try {
                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(discoveredUpdateInfo!!.releaseUrl)).apply {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK
                        }
                        context.startActivity(intent)
                    } catch (_: Exception) {}
                }
            } else null,
        )
    }
}

/**
 * Sleek, floating update pill / banner on MediaPickerScreen for Krypton Player.
 *
 * Implements non-intrusive auto-update discoverability:
 * - Positioned cleanly above the bottom navigation bar / mini player
 * - Extra-large rounded pill (`RoundedCornerShape(24.dp)`), Material 3 `primaryContainer` tonal surface with subtle border and elevation
 * - Leading circular badge with pulsing rocket/download icon
 * - Text: "Update Available" with target version badge (e.g. `v0.16.3`), and subtitle "Tap to review & install"
 * - Trailing close button that snoozes the prompt for 24 hours (saving snooze timestamp)
 * - Smooth animated entrance: `slideInVertically() + fadeIn()` when update is discovered
 * - Branded strictly for "Krypton Player"
 */
@Composable
private fun HomeScreenUpdatePill(
    info: AppUpdateInfo,
    updateState: UpdateState,
    onClick: () -> Unit,
    onSnooze: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isDownloading = updateState is UpdateState.Downloading
    val isReadyToInstall = updateState is UpdateState.ReadyToInstall

    val infiniteTransition = rememberInfiniteTransition(label = "krypton_pulse_rocket")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(1100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "pulse_scale",
    )
    val glowAlpha by infiniteTransition.animateFloat(
        initialValue = 0.18f,
        targetValue = 0.42f,
        animationSpec = infiniteRepeatable(
            animation = tween(1100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "glow_alpha",
    )

    val targetVersion = info.versionName.ifBlank { info.tagName.removePrefix("v").removePrefix("V") }.trim()
    val displayVersion = if (targetVersion.startsWith("v", ignoreCase = true)) {
        targetVersion
    } else {
        "v$targetVersion"
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        tonalElevation = 6.dp,
        shadowElevation = 8.dp,
        border = BorderStroke(
            width = 1.dp,
            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.25f),
        ),
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Leading Circular Badge with Pulsing Rocket / Download Icon
            Box(
                modifier = Modifier.size(44.dp),
                contentAlignment = Alignment.Center,
            ) {
                // Pulsing outer aura glow
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .scale(pulseScale)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = glowAlpha)),
                )
                // Solid primary inner badge
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    MaterialTheme.colorScheme.primary,
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.88f),
                                ),
                            ),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (isReadyToInstall) {
                            Icons.Rounded.Download
                        } else {
                            Icons.Rounded.RocketLaunch
                        },
                        contentDescription = "Krypton Player Update Available",
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier
                            .size(20.dp)
                            .scale(pulseScale),
                    )
                }
            }

            // Central Info Column: Title + Version Badge + Subtitle
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 12.dp),
                verticalArrangement = Arrangement.Center,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = when {
                            isDownloading -> "Downloading Update"
                            isReadyToInstall -> "Update Ready"
                            else -> "Update Available"
                        },
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.Bold,
                        ),
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )

                    // Target Version Badge (e.g. v0.16.3)
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.primary,
                    ) {
                        Text(
                            text = displayVersion,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                            ),
                            color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }

                Spacer(modifier = Modifier.height(2.dp))

                Text(
                    text = when {
                        isDownloading -> {
                            val progress = (updateState as? UpdateState.Downloading)?.progress ?: 0
                            "$progress% • Tap to view progress"
                        }
                        isReadyToInstall -> "Tap to install now"
                        else -> "Tap to review & install"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            // Trailing close button that snoozes for 24 hours
            IconButton(
                onClick = onSnooze,
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.08f)),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Snooze Krypton Player update for 24 hours",
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun DeleteConfirmationDialog(
    modifier: Modifier = Modifier,
    selectedVideos: Set<SelectedVideo>,
    selectedFolders: Set<SelectedFolder>,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    NextDialog(
        onDismissRequest = onCancel,
        title = {
            Text(
                text = when {
                    selectedVideos.isEmpty() -> when (selectedFolders.size) {
                        1 -> stringResource(R.string.delete_one_folder)
                        else -> stringResource(R.string.delete_folders, selectedFolders.size)
                    }

                    selectedFolders.isEmpty() -> when (selectedVideos.size) {
                        1 -> stringResource(R.string.delete_one_video)
                        else -> stringResource(R.string.delete_videos, selectedVideos.size)
                    }

                    else -> stringResource(R.string.delete_items, selectedFolders.size + selectedVideos.size)
                },
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                modifier = modifier,
            ) {
                Text(text = stringResource(R.string.delete))
            }
        },
        dismissButton = { CancelButton(onClick = onCancel) },
        modifier = modifier,
        content = {
            Text(
                text = if ((selectedFolders.size + selectedVideos.size) == 1) {
                    stringResource(R.string.delete_item_info)
                } else {
                    stringResource(R.string.delete_items_info)
                },
                style = MaterialTheme.typography.titleSmall,
            )
        },
    )
}

@Composable
private fun NetworkUrlDialog(
    onDismiss: () -> Unit,
    onDone: (String) -> Unit,
    onProfileClick: (() -> Unit)? = null,
) {
    MochyNetworkStreamSheet(
        onDismiss = onDismiss,
        onPlayStream = onDone,
        onProfileClick = onProfileClick,
    )
}

@Composable
private fun FloatingSelectionBar(
    modifier: Modifier = Modifier,
    show: Boolean,
    showRenameAction: Boolean,
    showInfoAction: Boolean,
    backdrop: PlatformBackdrop? = null,
    onPlayAction: () -> Unit,
    onCopyAction: () -> Unit,
    onMoveAction: () -> Unit,
    onRenameAction: () -> Unit,
    onInfoAction: () -> Unit,
    onDeleteAction: () -> Unit,
) {
    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.BottomCenter
    ) {
        AnimatedVisibility(
            modifier = modifier
                .widthIn(max = 600.dp)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            visible = show,
        enter = slideInVertically(
            initialOffsetY = { it },
            animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        ) + fadeIn(),
        exit = slideOutVertically(
            targetOffsetY = { it },
        ) + fadeOut(),
    ) {
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center,
        ) {
            val shape = CircleShape
            val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
            val layer = rememberGraphicsLayer()
            val luminance = rememberGlassLuminance(layer, enabled = backdrop != null)
            val interaction = rememberGlassInteraction()

            val glassModifier = if (backdrop != null) {
                Modifier.drawInteractiveGlass(
                    isDark = isDark,
                    backdrop = backdrop,
                    layer = layer,
                    luminance = { luminance.value },
                    shape = shape,
                    interaction = interaction,
                    pressedScale = 1.02f,
                    blurScale = 1.25f,
                    minScrim = 0.12f,
                    maxScrim = 0.40f,
                )
            } else {
                Modifier
                    .clip(shape)
                    .background(
                        color = if (isDark) Color(0xFF161616).copy(alpha = 0.85f)
                        else MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.90f),
                        shape = shape,
                    )
            }

            Row(
                modifier = Modifier
                    .shadow(
                        elevation = 16.dp,
                        shape = shape,
                        spotColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.25f),
                        ambientColor = Color.Black.copy(alpha = 0.5f),
                    )
                    .then(glassModifier)
                    .liquidGlassBorderLaser(
                        laserColor = Color(0xFFFFD54F),
                        speedMillis = 3600,
                    )
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FloatingBarIconButton(
                    icon = NextIcons.Play,
                    contentDescription = stringResource(R.string.play),
                    tint = MaterialTheme.colorScheme.primary,
                    onClick = onPlayAction,
                )
                FloatingBarIconButton(
                    icon = NextIcons.Copy,
                    contentDescription = stringResource(R.string.copy),
                    onClick = onCopyAction,
                )
                FloatingBarIconButton(
                    icon = NextIcons.Move,
                    contentDescription = stringResource(R.string.move),
                    onClick = onMoveAction,
                )
                if (showRenameAction) {
                    FloatingBarIconButton(
                        icon = NextIcons.Edit,
                        contentDescription = stringResource(R.string.rename),
                        onClick = onRenameAction,
                    )
                }
                if (showInfoAction) {
                    FloatingBarIconButton(
                        icon = NextIcons.Info,
                        contentDescription = stringResource(id = R.string.info),
                        onClick = onInfoAction,
                    )
                }
                FloatingBarIconButton(
                    iconRes = NextIcons.DeleteCustom,
                    contentDescription = stringResource(id = R.string.delete),
                    tint = MaterialTheme.colorScheme.error,
                    onClick = onDeleteAction,
                )
            }
        }
    }
}
}

@Composable
private fun FloatingBarIconButton(
    icon: ImageVector,
    contentDescription: String,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .size(44.dp)
            .clip(CircleShape)
            .bouncyPress()
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            modifier = Modifier.size(22.dp),
            tint = tint,
        )
    }
}

@Composable
private fun FloatingBarIconButton(
    iconRes: Int,
    contentDescription: String,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .size(44.dp)
            .clip(CircleShape)
            .bouncyPress()
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(id = iconRes),
            contentDescription = contentDescription,
            modifier = Modifier.size(22.dp),
            tint = tint,
        )
    }
}


@PreviewScreenSizes
@PreviewLightDark
@Composable
private fun MediaPickerScreenPreview(
    @PreviewParameter(VideoPickerPreviewParameterProvider::class)
    videos: List<Video>,
) {
    KryptonPlayerTheme {
        MediaPickerScreen(
            uiState = MediaPickerUiState(
                folderName = null,
                mediaDataState = DataState.Success(
                    value = Folder(
                        name = "Root Folder",
                        path = "/root",
                        dateModified = System.currentTimeMillis(),
                        folderList = listOf(
                            Folder(name = "Folder 1", path = "/root/folder1", dateModified = System.currentTimeMillis()),
                            Folder(name = "Folder 2", path = "/root/folder2", dateModified = System.currentTimeMillis()),
                        ),
                        mediaList = videos,
                    ),
                ),
                preferences = ApplicationPreferences().copy(
                    mediaViewMode = MediaViewMode.FOLDER_TREE,
                    mediaLayoutMode = MediaLayoutMode.GRID,
                ),
            ),
        )
    }
}

@Preview
@Composable
private fun ButtonPreview() {
    Surface {
        TextIconToggleButton(
            text = "Title",
            icon = NextIcons.Title,
            onClick = {},
        )
    }
}

@DayNightPreview
@Composable
private fun MediaPickerNoVideosFoundPreview() {
    KryptonPlayerTheme {
        Surface {
            MediaPickerScreen(
                uiState = MediaPickerUiState(
                    folderName = null,
                    mediaDataState = DataState.Success(null),
                    preferences = ApplicationPreferences(),
                ),
            )
        }
    }
}

@DayNightPreview
@Composable
private fun MediaPickerLoadingPreview() {
    KryptonPlayerTheme {
        Surface {
            MediaPickerScreen(
                uiState = MediaPickerUiState(
                    folderName = null,
                    mediaDataState = DataState.Loading,
                    preferences = ApplicationPreferences(),
                ),
            )
        }
    }
}

@Composable
private fun FolderMoreMenuContent(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    folder: Folder,
    currentLayoutMode: MediaLayoutMode,
    onPlayAll: () -> Unit,
    onShuffleAll: () -> Unit,
    onSelectVideos: () -> Unit,
    onSortClick: () -> Unit,
    onToggleLayoutMode: () -> Unit,
    onRefresh: () -> Unit,
    onShowFolderInfo: () -> Unit,
) {
    if (!expanded) return

    MochiActionBottomSheet(
        onDismissRequest = onDismissRequest,
    ) {
        MochiActionSheetHeader(
            title = folder.name.ifBlank { "Folder" },
            subtitle = "${folder.allMediaList.size} videos",
            leading = {
                Icon(
                    imageVector = Icons.Rounded.VideoLibrary,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(22.dp),
                )
            },
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            MochiQuickActionTile(
                label = "Play All (${folder.allMediaList.size})",
                icon = NextIcons.Play,
                onClick = onPlayAll,
                modifier = Modifier.weight(1f),
            )
            MochiQuickActionTile(
                label = "Shuffle All",
                icon = Icons.Rounded.Shuffle,
                onClick = onShuffleAll,
                modifier = Modifier.weight(1f),
            )
        }
        MochiActionSheetRow(
            title = "Select Videos",
            icon = NextIcons.SelectAll,
            onClick = onSelectVideos,
        )
        MochiActionSheetRow(
            title = "Sort By...",
            icon = NextIcons.Tune,
            onClick = onSortClick,
        )
        MochiActionSheetRow(
            title = if (currentLayoutMode == MediaLayoutMode.GRID) "View as List" else "View as Grid",
            icon = if (currentLayoutMode == MediaLayoutMode.GRID) {
                Icons.AutoMirrored.Rounded.ViewList
            } else {
                Icons.Default.GridView
            },
            onClick = onToggleLayoutMode,
        )
        MochiActionSheetRow(
            title = "Refresh Folder",
            icon = NextIcons.Sync,
            onClick = onRefresh,
        )
        MochiActionSheetRow(
            title = "Folder Info",
            icon = NextIcons.Info,
            onClick = onShowFolderInfo,
        )
    }
}

@Composable
private fun NavigationMoreMenuContent(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    onOpenLocalVideo: () -> Unit,
    onOpenNetworkStream: () -> Unit,
    onPlayRecentlyPlayed: () -> Unit,
    recentlyPlayedEnabled: Boolean,
) {
    if (!expanded) return

    MochiActionBottomSheet(
        onDismissRequest = onDismissRequest,
    ) {
        MochiActionSheetHeader(
            title = "Library Options",
            subtitle = "Open local files, stream URLs or resume",
            leading = {
                Icon(
                    imageVector = Icons.Rounded.VideoLibrary,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(22.dp),
                )
            },
        )
        MochiActionSheetRow(
            title = stringResource(id = R.string.open_local_video),
            icon = NextIcons.FileOpen,
            onClick = onOpenLocalVideo,
        )
        MochiActionSheetRow(
            title = stringResource(id = R.string.open_network_stream),
            painter = painterResource(id = NextIcons.NetworkStreamCustom),
            onClick = onOpenNetworkStream,
        )
        MochiActionSheetRow(
            title = stringResource(id = R.string.recently_played),
            painter = painterResource(id = NextIcons.ContinuePlay),
            enabled = recentlyPlayedEnabled,
            onClick = onPlayRecentlyPlayed,
        )
    }
}

@Composable
private fun MediaNavigationBar(
    selectedTab: MediaPickerTab,
    onTabSelected: (MediaPickerTab) -> Unit,
    onSearchClick: () -> Unit,
    onSettingsClick: () -> Unit,
    onMoreClick: () -> Unit,
    moreMenuContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    navigationBarStyle: String = "CURVED_DOCK",
    backdrop: PlatformBackdrop? = null,
    isWideScreen: Boolean = false,
    showHighlightsSubNav: Boolean = false,
    exploreSubMode: ExploreSubMode = ExploreSubMode.EXPLORE,
    onExploreSubModeSelected: (ExploreSubMode) -> Unit = {},
) {
    val selectedIndex = when (selectedTab) {
        MediaPickerTab.HOME -> 0
        MediaPickerTab.SEARCH -> 1
        MediaPickerTab.EXPLORE -> 2
        MediaPickerTab.SETTINGS -> 3
    }

    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.BottomCenter
    ) {
        val bg = MaterialTheme.colorScheme.background
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(
                    androidx.compose.ui.graphics.Brush.verticalGradient(
                        0.0f to androidx.compose.ui.graphics.Color.Transparent,
                        0.45f to bg.copy(alpha = 0.45f),
                        0.80f to bg.copy(alpha = 0.82f),
                        1.0f to bg.copy(alpha = 0.96f),
                    )
                )
        )
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AnimatedVisibility(
                visible = showHighlightsSubNav,
                enter = slideInVertically(
                    initialOffsetY = { it / 2 },
                    animationSpec = spring(dampingRatio = 0.82f, stiffness = 460f),
                ) + fadeIn(animationSpec = tween(220)),
                exit = slideOutVertically(
                    targetOffsetY = { it / 2 },
                    animationSpec = tween(180),
                ) + fadeOut(animationSpec = tween(160)),
            ) {
                ExploreHighlightsSubNavBar(
                    selectedMode = exploreSubMode,
                    onModeSelected = onExploreSubModeSelected,
                    backdrop = backdrop,
                    modifier = Modifier.padding(top = 6.dp, bottom = 2.dp),
                )
            }

            MochyNavigationDock(
                selectedTabIndex = selectedIndex,
                onTabSelected = { index ->
                    when (index) {
                        0 -> onTabSelected(MediaPickerTab.HOME)
                        1 -> onTabSelected(MediaPickerTab.SEARCH)
                        2 -> onTabSelected(MediaPickerTab.EXPLORE)
                        3 -> onSettingsClick()
                    }
                },
                onSearchDoubleTap = onSearchClick,
                backdrop = backdrop,
                modifier = modifier.then(
                    if (isWideScreen) Modifier.widthIn(max = 520.dp) else Modifier.fillMaxWidth()
                )
            )
        }
    }
}



enum class MediaPickerTab {
    HOME,
    SEARCH,
    EXPLORE,
    SETTINGS
}

@Composable
private fun AnimatedTelegramButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    backdrop: PlatformBackdrop? = null,
) {
    LiquidGlassIconButton(
        onClick = onClick,
        size = 38.dp,
        containerColor = Color.White.copy(alpha = 0.08f),
        borderBrush = Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.22f),
                Color.White.copy(alpha = 0.08f),
            ),
        ),
        backdrop = backdrop,
        modifier = modifier,
    ) {
        Icon(
            painter = painterResource(id = NextIcons.TelegramMonochrome),
            contentDescription = "Telegram Cloud",
            tint = Color.White,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun HeaderProfileAvatar(
    profilePicUri: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(38.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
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
