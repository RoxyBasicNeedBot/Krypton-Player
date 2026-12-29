/*
 * Screen transition motion specs ported from Mochy Music v10.4.0 (5812043e), GPL-3.0:
 * - ui/utils/MochyMotion.kt (NavSlide, NavFade, Snappy)
 * - MainActivity.kt (NavHost forward/pop slide + fade cadence)
 * - ui/component/ContainerTransform.kt & ui/screens/NavigationBuilder.kt (recede spring & return ease)
 */
package dev.roxy.kryptonplayer.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.roxy.kryptonplayer.core.common.MediaPickerTabController
import dev.roxy.kryptonplayer.core.data.update.AppUpdateInfo
import dev.roxy.kryptonplayer.core.data.update.UpdateState
import dev.roxy.kryptonplayer.core.ui.R
import dev.roxy.kryptonplayer.core.ui.components.AppUpdateSheet
import dev.roxy.kryptonplayer.core.ui.components.LiquidGlassQrScannerDialog
import dev.roxy.kryptonplayer.core.ui.components.MochiActionBottomSheet
import dev.roxy.kryptonplayer.core.ui.components.MochiActionSheetHeader
import dev.roxy.kryptonplayer.core.ui.components.MochiActionSheetRow
import dev.roxy.kryptonplayer.core.ui.components.MochiSettingsColors
import dev.roxy.kryptonplayer.core.ui.components.MochyContainerMotion
import dev.roxy.kryptonplayer.core.ui.components.MochyNetworkStreamSheet
import dev.roxy.kryptonplayer.core.ui.components.NetworkStreamLaunchAnchor
import dev.roxy.kryptonplayer.core.ui.components.NetworkStreamPlayPayload
import dev.roxy.kryptonplayer.core.ui.components.SettingsGridTransition
import dev.roxy.kryptonplayer.core.ui.components.launchNetworkStreamIntent
import dev.roxy.kryptonplayer.core.ui.components.localContainerTransformTarget
import dev.roxy.kryptonplayer.core.ui.designsystem.NextIcons
import dev.roxy.kryptonplayer.settings.composables.AllSettingsContent
import dev.roxy.kryptonplayer.settings.composables.DumpLogIssueSheet
import dev.roxy.kryptonplayer.settings.composables.MochyHubContent

private const val HUB_GITHUB_URL = "https://github.com/RoxyBasicNeedBot/Krypton-Player"
private const val HUB_TELEGRAM_URL = "https://t.me/KryptonPlayer"

/**
 * Exact screen open & back transition tokens ported from Mochy Music v10.4.0 (5812043e, GPL-3.0).
 * Shared by [SettingsScreen] (Hub <-> App Settings) and `SettingsNavGraph` (every settings route).
 */
object MochyNavTransitions {
    /** Navigation screen slide physics (Mochi ui/utils/MochyMotion.kt: NavSlide). */
    val NavSlide: SpringSpec<IntOffset> = spring(
        dampingRatio = 0.92f,
        stiffness = 420f,
    )

    /** Navigation crossfade physics matched to [NavSlide] (Mochi ui/utils/MochyMotion.kt: NavFade). */
    val NavFade: SpringSpec<Float> = spring(
        dampingRatio = 1f,
        stiffness = 480f,
    )

    /** Receding page scale spring (Mochi ContainerTransform.kt / NavigationBuilder.kt: HomeRecedeSpring). */
    val RecedeScale: SpringSpec<Float> = spring(
        dampingRatio = 0.88f,
        stiffness = 150f,
        visibilityThreshold = 0.001f,
    )

    /** Zero-landing-slope close curve (Mochi ContainerTransform.kt: ContainerCloseEasing). */
    val ReturnEasing: Easing = CubicBezierEasing(0.26f, 0.04f, 0.0f, 1.0f)

    /** Fixed return duration in ms (Mochi ContainerTransform.kt: ContainerCloseMillis). */
    const val ReturnDurationMs: Int = 600

    /** Returning page scale ease (Mochi NavigationBuilder.kt: HomeReturnEase). */
    val ReturnScale: TweenSpec<Float> = tween(
        durationMillis = ReturnDurationMs,
        easing = ReturnEasing,
    )

    /** Fast tactile spring for tab/icon micro-interactions (Mochi ui/utils/MochyMotion.kt: Snappy). */
    val Snappy: SpringSpec<Float> = spring(
        dampingRatio = 0.82f,
        stiffness = 460f,
        visibilityThreshold = 0.001f,
    )

    const val RecedeTargetScale: Float = 0.92f
    const val RecedeTargetAlpha: Float = 0.45f
    const val SlideFractionDivisor: Int = 8

    // Matches Mochy Music v10.4.0 MainActivity.kt NavHost transitions: pure compositor slide + fade
    // (no full-screen scaleOut/scaleIn over GPU-blurred layerBackdrop surfaces).
    fun forwardEnter(): EnterTransition =
        slideInHorizontally(animationSpec = NavSlide) { it / SlideFractionDivisor } +
            fadeIn(animationSpec = NavFade)

    fun forwardExit(): ExitTransition =
        slideOutHorizontally(animationSpec = NavSlide) { -it / SlideFractionDivisor } +
            fadeOut(animationSpec = NavFade)

    fun popEnter(): EnterTransition =
        slideInHorizontally(animationSpec = NavSlide) { -it / SlideFractionDivisor } +
            fadeIn(animationSpec = NavFade)

    fun popExit(): ExitTransition =
        slideOutHorizontally(animationSpec = NavSlide) { it / SlideFractionDivisor } +
            fadeOut(animationSpec = NavFade)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onNavigateUp: () -> Unit,
    onItemClick: (Setting) -> Unit,
    onNavigateToHome: () -> Unit = onNavigateUp,
    onNavigateToExplore: () -> Unit = onNavigateUp,
    onSearchClick: () -> Unit = {},
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val appVersion = remember { context.appVersion().ifBlank { "0.16" } }
    val primaryAbi = remember {
        when ((Build.SUPPORTED_ABIS?.firstOrNull() ?: "universal").lowercase()) {
            "arm64-v8a" -> "ARM64"
            "armeabi-v7a" -> "ARMv7"
            else -> "UNIVERSAL"
        }
    }

    val updateState by viewModel.updateState.collectAsStateWithLifecycle()
    val userStats by viewModel.userStats.collectAsStateWithLifecycle()
    var showAllSettings by rememberSaveable { mutableStateOf(false) }
    var showUpdateSheet by remember { mutableStateOf(false) }
    var pendingUpdateInfo by remember { mutableStateOf<AppUpdateInfo?>(null) }
    var awaitingManualCheckFeedback by remember { mutableStateOf(false) }
    var isMoreMenuExpanded by rememberSaveable { mutableStateOf(false) }
    var showNetworkStreamDialog by rememberSaveable { mutableStateOf(false) }
    var showQrScannerDialog by rememberSaveable { mutableStateOf(false) }
    var showDumpLogSheet by rememberSaveable { mutableStateOf(false) }

    BackHandler(enabled = showAllSettings) {
        showAllSettings = false
    }

    val openUriSafely: (String) -> Unit = { url ->
        runCatching { uriHandler.openUri(url) }.onFailure {
            Toast.makeText(context, context.getString(R.string.error_opening_link), Toast.LENGTH_SHORT).show()
        }
    }

    val selectVideoFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent(),
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                val intent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, "video/*")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                    setPackage(context.packageName)
                }
                context.startActivity(intent)
            } catch (_: Exception) {
                val fallback = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, "video/*")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                runCatching { context.startActivity(fallback) }
            }
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.resumePendingInstall()
    }

    LaunchedEffect(showAllSettings) {
        MediaPickerTabController.setSettingsHubVisible(!showAllSettings)
    }
    DisposableEffect(Unit) {
        onDispose {
            MediaPickerTabController.setSettingsHubVisible(true)
        }
    }

    LaunchedEffect(updateState) {
        when (val state = updateState) {
            is UpdateState.Available -> {
                pendingUpdateInfo = state.info
                if (awaitingManualCheckFeedback) {
                    showUpdateSheet = true
                    awaitingManualCheckFeedback = false
                }
            }
            is UpdateState.Downloading -> {
                if (state.info != null) pendingUpdateInfo = state.info
                awaitingManualCheckFeedback = false
            }
            is UpdateState.ReadyToInstall -> {
                if (state.info != null) pendingUpdateInfo = state.info
                awaitingManualCheckFeedback = false
            }
            is UpdateState.UpToDate -> {
                if (awaitingManualCheckFeedback) {
                    Toast.makeText(context, "You're on the latest version (v$appVersion)", Toast.LENGTH_SHORT).show()
                    awaitingManualCheckFeedback = false
                }
            }
            is UpdateState.Error -> {
                if (state.info != null) {
                    pendingUpdateInfo = state.info
                    if (awaitingManualCheckFeedback || showUpdateSheet) {
                        showUpdateSheet = true
                    }
                } else if (awaitingManualCheckFeedback) {
                    Toast.makeText(context, state.message, Toast.LENGTH_SHORT).show()
                    viewModel.resetUpdateState()
                }
                awaitingManualCheckFeedback = false
            }
            else -> Unit
        }
    }

    val handleUpdateAction: () -> Unit = {
        when (val state = updateState) {
            is UpdateState.Available -> {
                pendingUpdateInfo = state.info
                showUpdateSheet = true
            }
            is UpdateState.Downloading -> showUpdateSheet = true
            is UpdateState.ReadyToInstall -> viewModel.installApk(state.apkUri)
            is UpdateState.Checking -> Unit
            else -> {
                awaitingManualCheckFeedback = true
                viewModel.checkForUpdates(manual = true)
            }
        }
    }

    if (showUpdateSheet && pendingUpdateInfo != null) {
        val info = pendingUpdateInfo!!
        val apkUri = (updateState as? UpdateState.ReadyToInstall)?.apkUri

        AppUpdateSheet(
            info = info,
            updateState = updateState,
            currentVersionName = appVersion,
            onDownload = { viewModel.downloadAndInstall(info) },
            onDownloadAsset = { asset -> viewModel.downloadAndInstall(info, asset) },
            onInstall = { viewModel.installApk(apkUri) },
            onCancelDownload = { viewModel.cancelDownload() },
            onRemindLater = {
                viewModel.snoozeUpdatePrompt()
                showUpdateSheet = false
            },
            onSkipVersion = {
                viewModel.skipVersion(info.tagName.ifBlank { info.versionName })
                showUpdateSheet = false
            },
            onOpenReleaseUrl = if (info.releaseUrl.isNotBlank()) {
                { openUriSafely(info.releaseUrl) }
            } else {
                null
            },
            onDismiss = { showUpdateSheet = false },
        )
    }

    if (showNetworkStreamDialog) {
        SettingsNetworkUrlDialog(
            onDismiss = { showNetworkStreamDialog = false },
            onDone = { url ->
                launchNetworkStreamIntent(context, NetworkStreamPlayPayload(url = url))
            },
            onResolved = { payload ->
                launchNetworkStreamIntent(context, payload)
            },
        )
    }

    if (showDumpLogSheet) {
        DumpLogIssueSheet(
            onDismiss = { showDumpLogSheet = false },
        )
    }

    if (showQrScannerDialog) {
        LiquidGlassQrScannerDialog(
            onDismiss = { showQrScannerDialog = false },
        )
    }

    val quickMenu: @Composable () -> Unit = {
        SettingsQuickMenu(
            expanded = isMoreMenuExpanded,
            onDismissRequest = { isMoreMenuExpanded = false },
            onOpenLocalVideo = {
                isMoreMenuExpanded = false
                selectVideoFileLauncher.launch("video/*")
            },
            onOpenNetworkStream = {
                isMoreMenuExpanded = false
                NetworkStreamLaunchAnchor.clear()
                showNetworkStreamDialog = true
            },
            onOpenQrScanner = {
                isMoreMenuExpanded = false
                showQrScannerDialog = true
            },
            onOpenDumpLog = {
                isMoreMenuExpanded = false
                showDumpLogSheet = true
            },
            onCheckForUpdates = {
                isMoreMenuExpanded = false
                when (val state = updateState) {
                    is UpdateState.Available -> {
                        pendingUpdateInfo = state.info
                        showUpdateSheet = true
                    }
                    is UpdateState.Downloading, is UpdateState.ReadyToInstall -> {
                        showUpdateSheet = true
                    }
                    is UpdateState.Checking -> Unit
                    else -> {
                        awaitingManualCheckFeedback = true
                        viewModel.checkForUpdates(manual = true)
                    }
                }
            },
        )
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { _ ->
        AnimatedContent(
            targetState = showAllSettings,
            transitionSpec = {
                if (targetState) {
                    // Exact Mochy container-transform open: App Settings expands from Hub card while Hub recedes & dims
                    ContentTransform(
                        targetContentEnter = EnterTransition.None,
                        initialContentExit = scaleOut(
                            animationSpec = MochyContainerMotion.HomeRecedeSpring,
                            targetScale = 0.92f,
                        ),
                        targetContentZIndex = 1f,
                        sizeTransform = SizeTransform(clip = false),
                    )
                } else {
                    // Exact Mochy container-transform back: App Settings shrinks back into Hub card while Hub rises
                    ContentTransform(
                        targetContentEnter = scaleIn(
                            animationSpec = MochyContainerMotion.HomeReturnEase,
                            initialScale = 0.92f,
                        ),
                        initialContentExit = ExitTransition.None,
                        targetContentZIndex = -1f,
                        sizeTransform = SizeTransform(clip = false),
                    )
                }
            },
            label = "mochy_hub_settings_transition",
        ) { inAllSettings ->
            if (!inAllSettings) {
                val hubDimProgress by transition.animateFloat(
                    transitionSpec = {
                        if (targetState == EnterExitState.PostExit) {
                            MochyContainerMotion.HomeRecedeSpring
                        } else {
                            MochyContainerMotion.HomeReturnEase
                        }
                    },
                    label = "hub_recede_dim",
                ) { state -> if (state == EnterExitState.Visible) 0f else 1f }
                Box(modifier = Modifier.fillMaxSize()) {
                    MochyHubContent(
                        appName = stringResource(id = R.string.app_name),
                        appVersion = appVersion,
                        primaryAbi = primaryAbi,
                        developerName = stringResource(id = R.string.app_developer),
                        userStats = userStats,
                        updateState = updateState,
                        pendingUpdateInfo = pendingUpdateInfo,
                        hubVisibilityScope = this@AnimatedContent,
                        onOpenAllSettings = { showAllSettings = true },
                        onSettingClick = onItemClick,
                        onUpdateAction = handleUpdateAction,
                        onOpenLocalVideo = { selectVideoFileLauncher.launch("video/*") },
                        onOpenNetworkStream = { showNetworkStreamDialog = true },
                        onOpenQrScanner = { showQrScannerDialog = true },
                        onOpenTelegram = { openUriSafely(HUB_TELEGRAM_URL) },
                        onOpenGitHub = { openUriSafely(HUB_GITHUB_URL) },
                        onNavigateToHome = onNavigateToHome,
                        onNavigateToExplore = onNavigateToExplore,
                        onSearchClick = onSearchClick,
                        onOpenDumpLog = { showDumpLogSheet = true },
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .drawBehind {
                                val a = hubDimProgress.coerceIn(0f, 1f) * 0.55f
                                if (a > 0.001f) drawRect(Color.Black.copy(alpha = a))
                            },
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .localContainerTransformTarget(
                            key = "hub-all-settings",
                            visibilityScope = this@AnimatedContent,
                            sourceCornerRadius = 22.dp,
                        )
                        .background(MochiSettingsColors.Canvas),
                ) {
                    AllSettingsContent(
                        appVersion = appVersion,
                        updateState = updateState,
                        onBackToHub = {
                            SettingsGridTransition.clearPending()
                            showAllSettings = false
                        },
                        onItemClick = onItemClick,
                        onUpdateAction = handleUpdateAction,
                        onMoreMenuClick = { isMoreMenuExpanded = true },
                        moreMenuContent = quickMenu,
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsQuickMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    onOpenLocalVideo: () -> Unit,
    onOpenNetworkStream: () -> Unit,
    onOpenQrScanner: () -> Unit,
    onOpenDumpLog: () -> Unit,
    onCheckForUpdates: () -> Unit,
) {
    if (!expanded) return

    MochiActionBottomSheet(
        onDismissRequest = onDismissRequest,
    ) {
        MochiActionSheetHeader(
            title = "Quick Actions",
            subtitle = "Open media or check app updates",
            leading = {
                Icon(
                    imageVector = Icons.Rounded.Settings,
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
            title = "Scan QR Code",
            icon = Icons.Rounded.QrCodeScanner,
            onClick = onOpenQrScanner,
        )
        MochiActionSheetRow(
            title = "Dump Log & Create Issue",
            icon = Icons.Rounded.BugReport,
            onClick = onOpenDumpLog,
        )
        MochiActionSheetRow(
            title = "Check for updates",
            icon = NextIcons.Update,
            onClick = onCheckForUpdates,
        )
    }
}

@Composable
private fun SettingsNetworkUrlDialog(
    onDismiss: () -> Unit,
    onDone: (String) -> Unit,
    onResolved: (NetworkStreamPlayPayload) -> Unit,
) {
    MochyNetworkStreamSheet(
        onDismiss = onDismiss,
        onPlayStream = onDone,
        onPlayResolvedStream = onResolved,
    )
}

private fun Context.appVersion(): String {
    return try {
        val packageInfo = packageManager.getPackageInfo(packageName, 0)
        packageInfo.versionName ?: ""
    } catch (_: Exception) {
        ""
    }
}

enum class Setting {
    APPEARANCE,
    MODULES,
    MEDIA_LIBRARY,
    PLAYER,
    GESTURES,
    DECODER,
    AUDIO,
    SUBTITLE,
    LYRICS,
    GENERAL,
    STATS,
    BACKUP_RESTORE,
    STORAGE,
    WATCH_PARTY,
    DISCORD,
    ABOUT,
}
