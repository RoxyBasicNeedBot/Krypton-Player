@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
package dev.roxy.kryptonplayer

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.navigation.NavController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import dagger.hilt.android.AndroidEntryPoint
import dev.roxy.kryptonplayer.assistant.AssistantCommand
import dev.roxy.kryptonplayer.assistant.executePlaybackVoiceControl
import dev.roxy.kryptonplayer.assistant.executeVoicePlay
import dev.roxy.kryptonplayer.assistant.executeVoiceReels
import dev.roxy.kryptonplayer.assistant.parseAssistantIntent
import dev.roxy.kryptonplayer.core.common.MainTargetTab
import dev.roxy.kryptonplayer.core.common.MediaPickerTabController
import dev.roxy.kryptonplayer.core.common.hasMediaAccessPermission
import dev.roxy.kryptonplayer.core.common.playback.PlaybackController
import dev.roxy.kryptonplayer.core.common.playback.PlaybackIntentExtras
import dev.roxy.kryptonplayer.core.common.playback.PlaybackStateSnapshot
import dev.roxy.kryptonplayer.core.common.storagePermissions
import dev.roxy.kryptonplayer.core.data.modules.KryptonModuleRegistry
import dev.roxy.kryptonplayer.core.data.repository.MediaRepository
import dev.roxy.kryptonplayer.core.data.update.AppUpdateInfo
import dev.roxy.kryptonplayer.core.data.update.AppUpdateManager
import dev.roxy.kryptonplayer.core.data.update.UpdateState
import dev.roxy.kryptonplayer.core.media.services.MediaService
import dev.roxy.kryptonplayer.core.media.sync.MediaSynchronizer
import dev.roxy.kryptonplayer.core.ui.components.AppPermissionBottomSheet
import dev.roxy.kryptonplayer.core.ui.components.AppPermissionType
import dev.roxy.kryptonplayer.core.ui.components.AppUpdateSheet
import dev.roxy.kryptonplayer.core.ui.components.LocalMochyHaptics
import dev.roxy.kryptonplayer.core.ui.components.LocalSharedTransitionScope
import dev.roxy.kryptonplayer.core.ui.components.MochyBottomBlurScrim
import dev.roxy.kryptonplayer.core.ui.components.MochyNavigationDock
import dev.roxy.kryptonplayer.core.ui.components.WhatsNewUpdateOverlay
import dev.roxy.kryptonplayer.core.ui.components.rememberMochyHaptics
import dev.roxy.kryptonplayer.core.ui.liquidglass.layerBackdrop
import dev.roxy.kryptonplayer.core.ui.liquidglass.rememberBackdrop
import dev.roxy.kryptonplayer.core.ui.theme.KryptonPlayerTheme
import dev.roxy.kryptonplayer.core.ui.theme.LocalPlaybackController
import dev.roxy.kryptonplayer.crash.CrashBreadcrumbs
import dev.roxy.kryptonplayer.feature.player.PlayerActivity
import dev.roxy.kryptonplayer.feature.videopicker.composables.MiniPlayer
import dev.roxy.kryptonplayer.feature.videopicker.composables.MiniPlayerHostState
import dev.roxy.kryptonplayer.feature.videopicker.composables.shouldShowMiniPlayer
import dev.roxy.kryptonplayer.feature.videopicker.navigation.MediaPickerRoute
import dev.roxy.kryptonplayer.feature.videopicker.navigation.navigateToTelegramCloud
import dev.roxy.kryptonplayer.settings.navigation.PendingModuleImport
import dev.roxy.kryptonplayer.settings.navigation.navigateToModules
import dev.roxy.kryptonplayer.navigation.MediaRootRoute
import dev.roxy.kryptonplayer.navigation.SETTINGS_ROUTE
import dev.roxy.kryptonplayer.navigation.mediaNavGraph
import dev.roxy.kryptonplayer.navigation.settingsNavGraph
import dev.roxy.kryptonplayer.onboarding.KryptonOnboardingFlow
import dev.roxy.kryptonplayer.onboarding.KryptonOnboardingSheetShell
import dev.roxy.kryptonplayer.settings.MochyNavTransitions
import dev.roxy.kryptonplayer.settings.screens.audio.AudioLabEngine
import dev.roxy.kryptonplayer.settings.navigation.navigateToSettings
import dev.roxy.kryptonplayer.settings.navigation.settingsNavigationRoute
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var synchronizer: MediaSynchronizer

    @Inject
    lateinit var mediaService: MediaService

    @Inject
    lateinit var appUpdateManager: AppUpdateManager

    @Inject
    lateinit var playbackController: PlaybackController

    @Inject
    lateinit var mediaRepository: MediaRepository

    @Inject
    lateinit var kryptonModuleRegistry: KryptonModuleRegistry

    private val viewModel: MainViewModel by viewModels()

    private val sharedUrlFlow = MutableStateFlow<String?>(null)
    private val pendingAssistantCommand = MutableStateFlow<AssistantCommand?>(null)
    private val pendingModuleZipUri = MutableStateFlow<Uri?>(null)

    private fun extractUrl(text: String?): String? {
        if (text == null) return null
        val regex = "((?:https?|tdlib)://[^\\s]+)".toRegex()
        val matchResult = regex.find(text)
        return matchResult?.value
    }

    private fun isCandidateModuleZipIntent(intent: Intent, uri: Uri): Boolean {
        if (!uri.scheme.equals("content", ignoreCase = true)) return false
        val mime = (intent.type ?: runCatching { contentResolver.getType(uri) }.getOrNull()).orEmpty().lowercase()
        if (mime.startsWith("video/") || mime.startsWith("audio/") || mime.startsWith("image/")) return false
        if (mime in setOf(
                "application/zip",
                "application/x-zip-compressed",
                "application/x-zip",
                "multipart/x-zip",
                "application/x-compressed",
                "application/java-archive",
            )
        ) return true
        val path = uri.lastPathSegment.orEmpty().lowercase()
        return path.endsWith(".zip") || path.endsWith(".kryptonmodule") || path.endsWith(".json")
    }

    private fun handleIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        if (intent.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
            val url = extractUrl(sharedText)
            if (url != null) {
                sharedUrlFlow.value = url
            }
        } else if (intent.action == Intent.ACTION_SEND) {
            val sharedUri = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                ?: intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
            if (sharedUri != null && isCandidateModuleZipIntent(intent, sharedUri)) {
                pendingModuleZipUri.value = sharedUri
                return
            }
        } else if (intent.action == Intent.ACTION_VIEW) {
            val viewUri = intent.data
            if (viewUri != null && isCandidateModuleZipIntent(intent, viewUri)) {
                pendingModuleZipUri.value = viewUri
                return
            }
        }
        parseAssistantIntent(intent)?.let { command ->
            pendingAssistantCommand.value = command
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        if (hasMediaAccessPermission()) {
            synchronizer.startSync()
        }
        if (appUpdateManager.canRequestPackageInstalls() && appUpdateManager.hasPendingInstall()) {
            appUpdateManager.resumePendingInstall()
        }
    }

    @OptIn(ExperimentalPermissionsApi::class, ExperimentalSharedTransitionApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AudioLabEngine.init(applicationContext)
        mediaService.initialize(this@MainActivity)
        if (savedInstanceState == null) {
            handleIntent(intent)
        }

        setContent {
            val appUiState by viewModel.uiState.collectAsStateWithLifecycle()
            val activeLook by kryptonModuleRegistry.activeLook.collectAsStateWithLifecycle()
            val isOnboardingCompleted by viewModel.isOnboardingCompleted.collectAsStateWithLifecycle()
            val whatsNewState by viewModel.whatsNewState.collectAsStateWithLifecycle()
            val shouldUseDarkTheme = shouldUseDarkTheme(uiState = appUiState)

            val updateState by viewModel.updateState.collectAsStateWithLifecycle()
            var showStartupUpdateDialog by remember { mutableStateOf(false) }
            var pendingStartupUpdateInfo by remember { mutableStateOf<AppUpdateInfo?>(null) }
            var dismissedVersion by rememberSaveable { mutableStateOf<String?>(null) }
            var activePermissionSheetType by remember { mutableStateOf<AppPermissionType?>(null) }

            LaunchedEffect(updateState, isOnboardingCompleted, activePermissionSheetType, whatsNewState) {
                when (val state = updateState) {
                    is UpdateState.Available -> {
                        pendingStartupUpdateInfo = state.info
                        val versionKey = state.info.tagName.ifBlank { state.info.versionName }
                        if (isOnboardingCompleted &&
                            whatsNewState == null &&
                            activePermissionSheetType == null &&
                            !viewModel.isUpdatePromptSnoozed(versionKey) &&
                            dismissedVersion != state.info.versionName
                        ) {
                            showStartupUpdateDialog = true
                        }
                    }
                    is UpdateState.Downloading -> {
                        if (state.info != null) {
                            pendingStartupUpdateInfo = state.info
                        }
                        if (whatsNewState == null) {
                            showStartupUpdateDialog = true
                        }
                    }
                    is UpdateState.ReadyToInstall -> {
                        if (state.info != null) {
                            pendingStartupUpdateInfo = state.info
                        }
                        if (whatsNewState == null) {
                            showStartupUpdateDialog = true
                        }
                    }
                    is UpdateState.Verifying -> {
                        if (whatsNewState == null) {
                            showStartupUpdateDialog = true
                        }
                    }
                    is UpdateState.Error -> {
                        if (state.info != null) {
                            pendingStartupUpdateInfo = state.info
                            if (whatsNewState == null) {
                                showStartupUpdateDialog = true
                            }
                        }
                    }
                    is UpdateState.Idle, is UpdateState.UpToDate, is UpdateState.Checking -> {
                        // Keep sheet closed
                    }
                }
            }

            LaunchedEffect(shouldUseDarkTheme) {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(
                        lightScrim = Color.TRANSPARENT,
                        darkScrim = Color.TRANSPARENT,
                        detectDarkMode = { shouldUseDarkTheme },
                    ),
                    navigationBarStyle = SystemBarStyle.auto(
                        lightScrim = Color.TRANSPARENT,
                        darkScrim = Color.TRANSPARENT,
                        detectDarkMode = { shouldUseDarkTheme },
                    ),
                )
            }

            KryptonPlayerTheme(
                darkTheme = shouldUseDarkTheme,
                highContrastDarkTheme = shouldUseHighContrastDarkTheme(uiState = appUiState),
                dynamicColor = shouldUseDynamicTheming(uiState = appUiState),
                customThemeValue = customThemeValue(uiState = appUiState),
                pureBlack = shouldUsePureBlack(uiState = appUiState),
                useSystemFont = shouldUseSystemFont(uiState = appUiState),
                enableMeshBackground = shouldEnableMeshBackground(uiState = appUiState),
                activeLook = activeLook,
            ) {
                // Expressive Material 3 update bottom sheet
                if (showStartupUpdateDialog && pendingStartupUpdateInfo != null && whatsNewState == null) {
                    val info = pendingStartupUpdateInfo!!
                    val apkUri = (updateState as? UpdateState.ReadyToInstall)?.apkUri

                    val currentVersionName = remember {
                        try {
                            val pInfo = applicationContext.packageManager.getPackageInfo(applicationContext.packageName, 0)
                            pInfo.versionName ?: "1.0.0"
                        } catch (_: Exception) {
                            "1.0.0"
                        }
                    }

                    AppUpdateSheet(
                        info = info,
                        updateState = updateState,
                        currentVersionName = currentVersionName,
                        onDownload = {
                            viewModel.downloadAndInstall(info)
                        },
                        onDownloadAsset = { asset ->
                            viewModel.downloadAndInstall(info, asset)
                        },
                        onInstall = {
                            viewModel.installApk(apkUri)
                        },
                        onDismiss = {
                            dismissedVersion = info.versionName
                            showStartupUpdateDialog = false
                        },
                        onRemindLater = {
                            viewModel.snoozeUpdatePrompt(info.tagName.ifBlank { info.versionName })
                            dismissedVersion = info.versionName
                            showStartupUpdateDialog = false
                        },
                        onSkipVersion = {
                            viewModel.skipVersion(info.tagName.ifBlank { info.versionName })
                            dismissedVersion = info.versionName
                            showStartupUpdateDialog = false
                        },
                        onCancelDownload = {
                            viewModel.cancelDownload()
                        },
                        onOpenReleaseUrl = if (info.releaseUrl.isNotBlank()) {
                            {
                                try {
                                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(info.releaseUrl)).apply {
                                        flags = Intent.FLAG_ACTIVITY_NEW_TASK
                                    }
                                    startActivity(intent)
                                } catch (_: Exception) {}
                            }
                        } else null,
                    )
                }

                val mochyHaptics = rememberMochyHaptics()
                CompositionLocalProvider(
                    LocalPlaybackController provides playbackController,
                    LocalMochyHaptics provides mochyHaptics,
                    LocalHapticFeedback provides mochyHaptics,
                ) {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.surface,
                    ) {
                        val permPrefs = remember { getSharedPreferences("krypton_permission_prefs", Context.MODE_PRIVATE) }
                        var isCurrentSheetRePermission by remember { mutableStateOf(false) }
                        var hasPerformedInitialRefresh by rememberSaveable { mutableStateOf(false) }

                        val storagePermissionLauncher = rememberLauncherForActivityResult(
                            contract = ActivityResultContracts.RequestMultiplePermissions()
                        ) { _ ->
                            if (hasMediaAccessPermission()) {
                                hasPerformedInitialRefresh = true
                                synchronizer.startSync()
                                lifecycleScope.launch(Dispatchers.IO) {
                                    synchronizer.refresh()
                                }
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    val notifGranted = ContextCompat.checkSelfPermission(
                                        this@MainActivity,
                                        Manifest.permission.POST_NOTIFICATIONS
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (!notifGranted) {
                                        val requestedNotif = permPrefs.getBoolean("has_requested_notifications", false)
                                        val isRePerm = requestedNotif && !ActivityCompat.shouldShowRequestPermissionRationale(
                                            this@MainActivity,
                                            Manifest.permission.POST_NOTIFICATIONS
                                        )
                                        isCurrentSheetRePermission = isRePerm
                                        activePermissionSheetType = AppPermissionType.NOTIFICATION
                                    }
                                }
                            }
                        }

                        val notificationPermissionLauncher = rememberLauncherForActivityResult(
                            contract = ActivityResultContracts.RequestPermission()
                        ) { _ ->
                            activePermissionSheetType = null
                        }

                        fun checkPermissionsState() {
                            if (!viewModel.isOnboardingCompleted.value) {
                                activePermissionSheetType = null
                                return
                            }
                            val storageGranted = hasMediaAccessPermission()

                            if (!storageGranted) {
                                val requestedStorage = permPrefs.getBoolean("has_requested_storage", false)
                                val isRePerm = requestedStorage && storagePermissions.none { perm ->
                                    ActivityCompat.shouldShowRequestPermissionRationale(
                                        this@MainActivity,
                                        perm
                                    )
                                }
                                isCurrentSheetRePermission = isRePerm
                                activePermissionSheetType = AppPermissionType.STORAGE
                            } else {
                                synchronizer.startSync()
                                if (!hasPerformedInitialRefresh) {
                                    hasPerformedInitialRefresh = true
                                    lifecycleScope.launch(Dispatchers.IO) {
                                        synchronizer.refresh()
                                    }
                                }
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    val notifGranted = ContextCompat.checkSelfPermission(
                                        this@MainActivity,
                                        Manifest.permission.POST_NOTIFICATIONS
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (!notifGranted) {
                                        val requestedNotif = permPrefs.getBoolean("has_requested_notifications", false)
                                        val isRePerm = requestedNotif && !ActivityCompat.shouldShowRequestPermissionRationale(
                                            this@MainActivity,
                                            Manifest.permission.POST_NOTIFICATIONS
                                        )
                                        isCurrentSheetRePermission = isRePerm
                                        activePermissionSheetType = AppPermissionType.NOTIFICATION
                                    } else {
                                        activePermissionSheetType = null
                                    }
                                } else {
                                    activePermissionSheetType = null
                                }
                            }
                        }

                        LifecycleEventEffect(event = Lifecycle.Event.ON_START) {
                            checkPermissionsState()
                            if (viewModel.isOnboardingCompleted.value) {
                                viewModel.checkForUpdatesOnForeground()
                            }
                        }

                        if (isOnboardingCompleted && whatsNewState == null) {
                            activePermissionSheetType?.let { sheetType ->
                                AppPermissionBottomSheet(
                                    type = sheetType,
                                    isRePermission = isCurrentSheetRePermission,
                                    onGrant = {
                                        activePermissionSheetType = null
                                        if (sheetType == AppPermissionType.STORAGE) {
                                            permPrefs.edit().putBoolean("has_requested_storage", true).apply()
                                            storagePermissionLauncher.launch(storagePermissions)
                                        } else {
                                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                                permPrefs.edit().putBoolean("has_requested_notifications", true).apply()
                                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                            }
                                        }
                                    },
                                    onDismiss = {
                                        activePermissionSheetType = null
                                    }
                                )
                            }
                        }

                        val mainNavController = rememberNavController()

                        DisposableEffect(mainNavController) {
                            val listener = NavController.OnDestinationChangedListener { _, destination, arguments ->
                                val rawRoute = destination.route?.substringAfterLast('.') ?: destination.displayName
                                val route = if (rawRoute.startsWith("MediaPickerRoute")) {
                                    val folderId = arguments?.getString("folderId")?.let { Uri.decode(it) }
                                    if (folderId.isNullOrBlank()) {
                                        "MediaPicker (Home)"
                                    } else {
                                        val folderName = File(folderId).name.ifBlank { folderId }
                                        "MediaPicker Folder ($folderName)"
                                    }
                                } else {
                                    rawRoute
                                }
                                CrashBreadcrumbs.recordNav(route)
                            }
                            mainNavController.addOnDestinationChangedListener(listener)
                            onDispose {
                                mainNavController.removeOnDestinationChangedListener(listener)
                            }
                        }

                        val assistantCommand by pendingAssistantCommand.collectAsStateWithLifecycle()
                        LaunchedEffect(assistantCommand, mainNavController) {
                            val command = assistantCommand ?: return@LaunchedEffect
                            pendingAssistantCommand.value = null
                            val popToPickerRoot = {
                                runCatching { mainNavController.popBackStack(SETTINGS_ROUTE, inclusive = true) }
                                runCatching { mainNavController.popBackStack(route = MediaPickerRoute(), inclusive = false) }
                            }
                            when (command) {
                                is AssistantCommand.OpenTab -> {
                                    popToPickerRoot()
                                    val query = command.query?.trim()
                                    if (!query.isNullOrEmpty() && command.tab == MainTargetTab.SEARCH) {
                                        MediaPickerTabController.submitSearchQuery(query)
                                    } else {
                                        MediaPickerTabController.openTab(command.tab)
                                    }
                                }
                                AssistantCommand.OpenTelegramCloud -> {
                                    popToPickerRoot()
                                    mainNavController.navigateToTelegramCloud()
                                }
                                AssistantCommand.OpenSettings -> {
                                    mainNavController.navigateToSettings()
                                }
                                AssistantCommand.OpenReels -> {
                                    lifecycleScope.launch(Dispatchers.IO) {
                                        executeVoiceReels(this@MainActivity, mediaRepository)
                                    }
                                }
                                is AssistantCommand.PlayVideo -> {
                                    lifecycleScope.launch(Dispatchers.IO) {
                                        val started = executeVoicePlay(
                                            context = this@MainActivity,
                                            query = command.query,
                                            mediaRepository = mediaRepository,
                                            playbackController = playbackController,
                                        )
                                        if (!started) {
                                            withContext(Dispatchers.Main) {
                                                popToPickerRoot()
                                                val fallbackQuery = command.query?.trim().orEmpty()
                                                if (fallbackQuery.isNotEmpty()) {
                                                    MediaPickerTabController.submitSearchQuery(fallbackQuery)
                                                } else {
                                                    MediaPickerTabController.openTab(MainTargetTab.HOME)
                                                }
                                            }
                                        }
                                    }
                                }
                                is AssistantCommand.ControlPlayback -> {
                                    executePlaybackVoiceControl(command.action, playbackController)
                                }
                            }
                        }

                        // Shared URL handling disabled since yt-dlp downloader is removed
                        val incomingModuleUri by pendingModuleZipUri.collectAsStateWithLifecycle()
                        LaunchedEffect(incomingModuleUri, isOnboardingCompleted, mainNavController) {
                            val uri = incomingModuleUri ?: return@LaunchedEffect
                            if (!isOnboardingCompleted) return@LaunchedEffect
                            pendingModuleZipUri.value = null
                            PendingModuleImport.enqueue(uri)
                            mainNavController.navigateToModules()
                        }

                        val playerPrefs = (appUiState as? MainActivityUiState.Success)?.playerPreferences

                        Box(modifier = Modifier.fillMaxSize()) {
                        KryptonOnboardingSheetShell(
                            showOnboarding = !isOnboardingCompleted,
                            onboardingContent = {
                                KryptonOnboardingFlow(
                                    gesturesEnabled = (playerPrefs?.enableVolumeSwipeGesture ?: true) &&
                                        (playerPrefs?.enableBrightnessSwipeGesture ?: true),
                                    lyricsBlurEnabled = playerPrefs?.lyricsLineBlur ?: true,
                                    autoPipEnabled = playerPrefs?.autoPip ?: true,
                                    onGesturesChanged = viewModel::setGestureControlsEnabled,
                                    onLyricsBlurChanged = viewModel::setLyricsBlurEnabled,
                                    onAutoPipChanged = viewModel::setAutoPipEnabled,
                                    onStorageGranted = {
                                        hasPerformedInitialRefresh = true
                                        synchronizer.startSync()
                                        lifecycleScope.launch(Dispatchers.IO) {
                                            synchronizer.refresh()
                                        }
                                    },
                                    onComplete = {
                                        viewModel.completeOnboarding()
                                    },
                                )
                            },
                        ) {
                            val rootBackdrop = rememberBackdrop(MaterialTheme.colorScheme.background)
                            Box(modifier = Modifier.fillMaxSize()) {
                            SharedTransitionLayout(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .layerBackdrop(rootBackdrop),
                            ) {
                                CompositionLocalProvider(LocalSharedTransitionScope provides this) {
                                    NavHost(
                                        navController = mainNavController,
                                        startDestination = MediaRootRoute,
                                        // Exact Mochy Music v10.4.0 transitions shared across the whole NavHost
                                        // (required in Navigation 2.9 so child screens inside SettingsNavGraph
                                        // actually play open/back parallax & recede springs).
                                        enterTransition = { MochyNavTransitions.forwardEnter() },
                                        exitTransition = { MochyNavTransitions.forwardExit() },
                                        popEnterTransition = { MochyNavTransitions.popEnter() },
                                        popExitTransition = { MochyNavTransitions.popExit() },
                                    ) {
                                        mediaNavGraph(
                                            context = this@MainActivity,
                                            navController = mainNavController,
                                        )
                                        settingsNavGraph(navController = mainNavController)
                                    }
                                }
                            }

                            val playbackState by playbackController.state.collectAsStateWithLifecycle()
                            val isMiniPlayerActive = shouldShowMiniPlayer(playbackState)
                            var lastActivePlaybackState by remember { mutableStateOf<PlaybackStateSnapshot?>(null) }
                            LaunchedEffect(playbackState) {
                                if (shouldShowMiniPlayer(playbackState)) {
                                    lastActivePlaybackState = playbackState
                                }
                            }
                            val displayPlaybackState = if (isMiniPlayerActive) playbackState else lastActivePlaybackState

                            val currentBackStackEntry by mainNavController.currentBackStackEntryAsState()
                            val currentRoute = currentBackStackEntry?.destination?.route
                            val isSettingsRoot = currentRoute == settingsNavigationRoute
                            val isTelegramCloud = currentRoute?.contains("TelegramCloudRoute", ignoreCase = true) == true
                            val isSearchRoute = currentRoute?.contains("SearchRoute", ignoreCase = true) == true
                            val isImageGallery = currentRoute?.contains("ImageGalleryRoute", ignoreCase = true) == true
                            val isMediaPickerRoute = currentRoute == null || currentRoute.contains("MediaPickerRoute", ignoreCase = true)
                            val rawFolderId = currentBackStackEntry?.arguments?.getString("folderId")
                            val isMediaPickerFolderDetail = isMediaPickerRoute &&
                                !rawFolderId.isNullOrBlank() &&
                                rawFolderId != "null"
                            val isExploreSubNavVisible by MiniPlayerHostState.isExploreSubNavVisible.collectAsStateWithLifecycle()
                            val isMediaPickerBottomNavHidden by MiniPlayerHostState.isMediaPickerBottomNavHidden.collectAsStateWithLifecycle()
                            val activeMainTab by MediaPickerTabController.activeTab.collectAsStateWithLifecycle()
                            val isSettingsHubVisible by MediaPickerTabController.isSettingsHubVisible.collectAsStateWithLifecycle()

                            val isBottomNavVisible = when {
                                isTelegramCloud || isSearchRoute || isImageGallery || isMediaPickerFolderDetail -> false
                                isMediaPickerRoute -> !isMediaPickerBottomNavHidden
                                isSettingsRoot -> isSettingsHubVisible
                                currentRoute != null -> (
                                    !currentRoute.contains("Preferences", ignoreCase = true) &&
                                        !currentRoute.contains("module", ignoreCase = true) &&
                                        !currentRoute.contains("Stats", ignoreCase = true) &&
                                        !currentRoute.contains("Backup", ignoreCase = true) &&
                                        !currentRoute.contains("Storage", ignoreCase = true) &&
                                        !currentRoute.contains("libraries", ignoreCase = true) &&
                                        !currentRoute.contains("theme_creator", ignoreCase = true) &&
                                        !currentRoute.contains("palette_picker", ignoreCase = true)
                                    )
                                else -> true
                            }
                            val selectedDockIndex = if (isSettingsRoot) {
                                3
                            } else {
                                when (activeMainTab) {
                                    MainTargetTab.HOME -> 0
                                    MainTargetTab.SEARCH -> 1
                                    MainTargetTab.EXPLORE -> 2
                                }
                            }
                            val targetMiniPlayerBottomPadding = when {
                                isBottomNavVisible && isMediaPickerRoute && isExploreSubNavVisible -> 142.dp
                                isBottomNavVisible -> 88.dp
                                else -> 12.dp
                            }
                            val miniPlayerBottomPadding by animateDpAsState(
                                targetValue = targetMiniPlayerBottomPadding,
                                animationSpec = spring(
                                    dampingRatio = 0.84f,
                                    stiffness = 460f,
                                ),
                                label = "miniPlayerBottomPadding",
                            )

                            val navigateToMainTab: (MainTargetTab) -> Unit = { target ->
                                MediaPickerTabController.openTab(target, snap = !isMediaPickerRoute)
                                if (!isMediaPickerRoute) {
                                    if (!mainNavController.popBackStack(SETTINGS_ROUTE, inclusive = true)) {
                                        if (!mainNavController.popBackStack(settingsNavigationRoute, inclusive = true)) {
                                            mainNavController.navigateUp()
                                        }
                                    }
                                }
                            }

                            // Single persistent floating navigation dock shared across Home/Search/Explore/Krypton Hub
                            // so tab switching never mounts duplicate GPU-blurred docks or slides the bar itself.
                            AnimatedVisibility(
                                visible = isBottomNavVisible,
                                enter = slideInVertically(
                                    initialOffsetY = { it / 2 },
                                    animationSpec = spring(
                                        dampingRatio = 0.86f,
                                        stiffness = 520f,
                                    ),
                                ) + fadeIn(animationSpec = tween(durationMillis = 160)),
                                exit = slideOutVertically(
                                    targetOffsetY = { it / 2 },
                                    animationSpec = tween(durationMillis = 140),
                                ) + fadeOut(animationSpec = tween(durationMillis = 130)),
                                modifier = Modifier.align(Alignment.BottomCenter),
                            ) {
                                Box(modifier = Modifier.fillMaxWidth()) {
                                    MochyBottomBlurScrim(
                                        modifier = Modifier.align(Alignment.BottomCenter),
                                    )
                                    MochyNavigationDock(
                                        selectedTabIndex = selectedDockIndex,
                                        onTabSelected = { index ->
                                            when (index) {
                                                0 -> navigateToMainTab(MainTargetTab.HOME)
                                                1 -> navigateToMainTab(MainTargetTab.SEARCH)
                                                2 -> navigateToMainTab(MainTargetTab.EXPLORE)
                                                3 -> {
                                                    if (!isSettingsRoot) {
                                                        mainNavController.navigateToSettings()
                                                    }
                                                }
                                            }
                                        },
                                        onSearchDoubleTap = {
                                            navigateToMainTab(MainTargetTab.SEARCH)
                                            MediaPickerTabController.requestSearchFocus()
                                        },
                                        backdrop = rootBackdrop,
                                        modifier = Modifier.align(Alignment.BottomCenter),
                                    )
                                }
                            }

                            AnimatedVisibility(
                                visible = isMiniPlayerActive && displayPlaybackState != null,
                                enter = slideInVertically(
                                    initialOffsetY = { it / 2 },
                                    animationSpec = spring(
                                        dampingRatio = 0.80f,
                                        stiffness = 420f,
                                    ),
                                ) + fadeIn(animationSpec = tween(durationMillis = 220)) + scaleIn(
                                    initialScale = 0.94f,
                                    animationSpec = spring(
                                        dampingRatio = 0.80f,
                                        stiffness = 420f,
                                    ),
                                ),
                                exit = slideOutVertically(
                                    targetOffsetY = { it / 2 },
                                    animationSpec = tween(durationMillis = 180),
                                ) + fadeOut(animationSpec = tween(durationMillis = 160)) + scaleOut(
                                    targetScale = 0.94f,
                                    animationSpec = tween(durationMillis = 160),
                                ),
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .navigationBarsPadding()
                                    .padding(bottom = miniPlayerBottomPadding.coerceAtLeast(0.dp)),
                            ) {
                                val renderState = displayPlaybackState ?: return@AnimatedVisibility
                                MiniPlayer(
                                    playbackController = playbackController,
                                    playbackState = renderState,
                                    onMiniPlayerClick = {
                                        val activeItem = renderState.currentItem ?: return@MiniPlayer
                                        val context = this@MainActivity
                                        val intent = Intent(context, PlayerActivity::class.java).apply {
                                            action = Intent.ACTION_VIEW
                                            data = activeItem.uri
                                            if (activeItem.title.isNotBlank()) {
                                                putExtra(PlaybackIntentExtras.EXTRA_TITLE, activeItem.title)
                                            }
                                            activeItem.artworkUri?.toString()?.takeIf { it.isNotBlank() }?.let {
                                                putExtra("artwork_uri", it)
                                            }
                                            if (activeItem.httpHeaders.isNotEmpty()) {
                                                putExtra(
                                                    PlaybackIntentExtras.EXTRA_HEADERS,
                                                    PlaybackIntentExtras.toHeaderArray(activeItem.httpHeaders),
                                                )
                                            }
                                            val uriStr = activeItem.uri.toString()
                                            if (uriStr.startsWith("tdlib://") || uriStr.contains("offline_media")) {
                                                putExtra("is_telegram_cloud", true)
                                            }
                                            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                                        }
                                        context.startActivity(intent)
                                    },
                                )
                            }
                        }
                        }

                        val activeWhatsNew = whatsNewState
                        AnimatedVisibility(
                            visible = isOnboardingCompleted && activeWhatsNew != null,
                            enter = fadeIn(tween(durationMillis = 280)) +
                                scaleIn(initialScale = 0.98f, animationSpec = tween(durationMillis = 280)),
                            exit = fadeOut(tween(durationMillis = 220)) +
                                scaleOut(targetScale = 0.98f, animationSpec = tween(durationMillis = 220)),
                        ) {
                            if (activeWhatsNew != null) {
                                LaunchedEffect(activeWhatsNew.versionCode, activeWhatsNew.versionName) {
                                    viewModel.markPostUpdateWhatsNewShown()
                                }
                                WhatsNewUpdateOverlay(
                                    state = activeWhatsNew,
                                    onDismiss = { viewModel.dismissPostUpdateWhatsNew() },
                                    modifier = Modifier.fillMaxSize(),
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
 * Returns `true` if dark theme should be used, as a function of the [uiState] and the
 * current system context.
 */
@Composable
fun shouldUseDarkTheme(
    uiState: MainActivityUiState,
): Boolean = true

@Composable
fun shouldUseHighContrastDarkTheme(
    uiState: MainActivityUiState,
): Boolean = when (uiState) {
    MainActivityUiState.Loading -> false
    is MainActivityUiState.Success -> uiState.preferences.useHighContrastDarkTheme
}

@Composable
fun shouldUseDynamicTheming(uiState: MainActivityUiState): Boolean = when (uiState) {
    MainActivityUiState.Loading -> false
    is MainActivityUiState.Success -> uiState.preferences.useDynamicColors
}

@Composable
fun shouldUsePureBlack(uiState: MainActivityUiState): Boolean = when (uiState) {
    MainActivityUiState.Loading -> true
    is MainActivityUiState.Success -> uiState.preferences.pureBlack
}

@Composable
fun shouldUseSystemFont(uiState: MainActivityUiState): Boolean = when (uiState) {
    MainActivityUiState.Loading -> false
    is MainActivityUiState.Success -> uiState.preferences.useSystemFont
}

@Composable
fun customThemeValue(uiState: MainActivityUiState): String = when (uiState) {
    MainActivityUiState.Loading -> ""
    is MainActivityUiState.Success -> uiState.preferences.customThemeValue
}

@Composable
fun shouldEnableMeshBackground(uiState: MainActivityUiState): Boolean = when (uiState) {
    MainActivityUiState.Loading -> false
    is MainActivityUiState.Success -> uiState.preferences.enableMeshBackground
}
