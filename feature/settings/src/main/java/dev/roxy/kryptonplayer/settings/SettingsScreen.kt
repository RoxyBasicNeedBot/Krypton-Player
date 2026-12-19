package dev.roxy.kryptonplayer.settings

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddAPhoto
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp as lerpDp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import dev.roxy.kryptonplayer.core.data.update.AppUpdateInfo
import dev.roxy.kryptonplayer.core.data.update.UpdateState
import dev.roxy.kryptonplayer.core.ui.R
import dev.roxy.kryptonplayer.core.ui.components.AppUpdateSheet
import dev.roxy.kryptonplayer.core.ui.components.CancelButton
import dev.roxy.kryptonplayer.core.ui.components.DoneButton
import dev.roxy.kryptonplayer.core.ui.components.MochiActionBottomSheet
import dev.roxy.kryptonplayer.core.ui.components.MochiActionSheetHeader
import dev.roxy.kryptonplayer.core.ui.components.MochiActionSheetRow
import dev.roxy.kryptonplayer.core.ui.components.MochyBottomBlurScrim
import dev.roxy.kryptonplayer.core.ui.components.MochyMotion
import dev.roxy.kryptonplayer.core.ui.components.MochyNavigationDock
import dev.roxy.kryptonplayer.core.ui.components.MochyNetworkStreamSheet
import dev.roxy.kryptonplayer.core.ui.components.MochyPromptButton
import dev.roxy.kryptonplayer.core.ui.components.MochyPromptButtonState
import dev.roxy.kryptonplayer.core.ui.components.MochyScrollBlurHeader
import dev.roxy.kryptonplayer.core.ui.components.NetworkStreamPlayPayload
import dev.roxy.kryptonplayer.core.ui.components.NextDialog
import dev.roxy.kryptonplayer.core.ui.components.launchNetworkStreamIntent
import dev.roxy.kryptonplayer.core.ui.components.mochyItemPress
import dev.roxy.kryptonplayer.core.ui.components.mochyScrollFadeEdge
import dev.roxy.kryptonplayer.core.ui.components.rememberMochyCollapseProgress
import dev.roxy.kryptonplayer.core.ui.components.toPromptButtonState
import dev.roxy.kryptonplayer.core.ui.designsystem.NextIcons
import dev.roxy.kryptonplayer.core.ui.liquidglass.layerBackdrop
import dev.roxy.kryptonplayer.core.ui.liquidglass.rememberBackdrop
import dev.roxy.kryptonplayer.settings.composables.AllSettingsContent
import dev.roxy.kryptonplayer.settings.composables.DumpLogIssueSheet
import dev.roxy.kryptonplayer.settings.contributors.ContributorUiModel
import dev.roxy.kryptonplayer.settings.screens.about.ContributionSupportSection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/** Monochrome OLED obsidian tokens aligned with Telegram Cloud and Explore tab motion physics. */
private object SettingsGlassTokens {
    val Canvas = Color(0xFF000000)
    val CardTop = Color(0xD815171D)
    val CardBottom = Color(0xD80A0B0F)
    val RowPressed = Color(0xFF1F222A)
    val PillBg = Color(0xFF16181F)
    val PillPressed = Color(0xFF232630)
    val IconBadgeBg = Color.White.copy(alpha = 0.06f)
    val HairlineBorder = Color.White.copy(alpha = 0.09f)
    val InnerHighlight = Color.White.copy(alpha = 0.11f)
    val Divider = Color.White.copy(alpha = 0.06f)
    val IceWhite = Color(0xFFF5F6FA)
    val SilverSecondary = Color(0xFF9EA4B3)
    val SilverMuted = Color(0xFF6B707D)
    val CardRadius = 22.dp
}

private val ExploreTabSpring = spring<Float>(
    dampingRatio = 0.85f,
    stiffness = 450f,
)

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
    val appName = stringResource(id = R.string.app_name)
    val developerName = stringResource(id = R.string.app_developer)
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
    val contributors by viewModel.contributors.collectAsStateWithLifecycle()
    val isLoadingContributors by viewModel.isLoadingContributors.collectAsStateWithLifecycle()
    var showAllSettings by rememberSaveable { mutableStateOf(false) }
    var showUpdateSheet by remember { mutableStateOf(false) }
    var pendingUpdateInfo by remember { mutableStateOf<AppUpdateInfo?>(null) }
    var awaitingManualCheckFeedback by remember { mutableStateOf(false) }
    var isMoreMenuExpanded by rememberSaveable { mutableStateOf(false) }
    var showNetworkStreamDialog by rememberSaveable { mutableStateOf(false) }
    var showDumpLogSheet by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.loadContributors(forceRefresh = false)
    }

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
                showNetworkStreamDialog = false
                launchNetworkStreamIntent(context, NetworkStreamPlayPayload(url = url))
            },
            onResolved = { payload ->
                showNetworkStreamDialog = false
                launchNetworkStreamIntent(context, payload)
            },
        )
    }

    if (showDumpLogSheet) {
        DumpLogIssueSheet(
            onDismiss = { showDumpLogSheet = false },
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
                showNetworkStreamDialog = true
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
        containerColor = SettingsGlassTokens.Canvas,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { _ ->
        AnimatedContent(
            targetState = showAllSettings,
            transitionSpec = {
                if (targetState) {
                    // Forward: Settings Hub -> Deep Search (Explore-tab spring physics)
                    (slideInHorizontally(
                        animationSpec = spring(dampingRatio = 0.85f, stiffness = 450f),
                    ) { width -> width / 4 } +
                        fadeIn(tween(240, easing = MochyMotion.EaseOut)))
                        .togetherWith(
                            scaleOut(
                                animationSpec = tween(220, easing = MochyMotion.EaseInOut),
                                targetScale = 0.96f,
                            ) + fadeOut(tween(180, easing = MochyMotion.EaseInOut)),
                        )
                } else {
                    // Back: Deep Search -> Settings Hub (Explore-tab spring physics)
                    (scaleIn(
                        animationSpec = spring(dampingRatio = 0.85f, stiffness = 450f),
                        initialScale = 0.96f,
                    ) + fadeIn(tween(220, easing = MochyMotion.EaseOut)))
                        .togetherWith(
                            slideOutHorizontally(
                                animationSpec = spring(dampingRatio = 0.85f, stiffness = 450f),
                            ) { width -> width / 4 } +
                                fadeOut(tween(180, easing = MochyMotion.EaseInOut)),
                        )
                }
            },
            label = "mochy_hub_settings_transition",
        ) { inAllSettings ->
            if (!inAllSettings) {
                MonochromeSettingsHub(
                    appName = appName,
                    appVersion = appVersion,
                    primaryAbi = primaryAbi,
                    developerName = developerName,
                    userStats = userStats,
                    updateState = updateState,
                    pendingUpdateInfo = pendingUpdateInfo,
                    contributors = contributors,
                    isLoadingContributors = isLoadingContributors,
                    onRefreshContributors = { viewModel.loadContributors(forceRefresh = true) },
                    onOpenAllSettings = { showAllSettings = true },
                    onMoreMenuClick = { isMoreMenuExpanded = true },
                    moreMenuContent = quickMenu,
                    onSettingClick = onItemClick,
                    onUpdateAction = handleUpdateAction,
                    onOpenLocalVideo = { selectVideoFileLauncher.launch("video/*") },
                    onOpenNetworkStream = { showNetworkStreamDialog = true },
                    onOpenDumpLog = { showDumpLogSheet = true },
                    onNavigateToHome = onNavigateToHome,
                    onNavigateToExplore = onNavigateToExplore,
                    onSearchClick = onSearchClick,
                )
            } else {
                AllSettingsContent(
                    appVersion = appVersion,
                    updateState = updateState,
                    onBackToHub = { showAllSettings = false },
                    onItemClick = onItemClick,
                    onUpdateAction = handleUpdateAction,
                    onMoreMenuClick = { isMoreMenuExpanded = true },
                    moreMenuContent = quickMenu,
                )
            }
        }
    }
}

@Composable
private fun MonochromeSettingsHub(
    appName: String,
    appVersion: String,
    primaryAbi: String,
    developerName: String,
    userStats: HubUserStatsSummary,
    updateState: UpdateState,
    pendingUpdateInfo: AppUpdateInfo?,
    contributors: List<ContributorUiModel>,
    isLoadingContributors: Boolean,
    onRefreshContributors: () -> Unit,
    onOpenAllSettings: () -> Unit,
    onMoreMenuClick: () -> Unit,
    moreMenuContent: @Composable () -> Unit,
    onSettingClick: (Setting) -> Unit,
    onUpdateAction: () -> Unit,
    onOpenLocalVideo: () -> Unit,
    onOpenNetworkStream: () -> Unit,
    onOpenDumpLog: () -> Unit,
    onNavigateToHome: () -> Unit,
    onNavigateToExplore: () -> Unit,
    onSearchClick: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val backdrop = rememberBackdrop(SettingsGlassTokens.Canvas)
    val collapseProgress by rememberMochyCollapseProgress(listState)

    val profilePrefs = remember { context.getSharedPreferences("krypton_profile_prefs", Context.MODE_PRIVATE) }
    var profilePicUri by remember { mutableStateOf(profilePrefs.getString("profile_pic_uri", null)) }
    var currentUsername by remember {
        mutableStateOf(profilePrefs.getString("username", null)?.takeIf { it.isNotBlank() } ?: "Roxy")
    }
    var showEditProfileDialog by rememberSaveable { mutableStateOf(false) }

    DisposableEffect(profilePrefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
            when (key) {
                "profile_pic_uri" -> profilePicUri = prefs.getString("profile_pic_uri", null)
                "username" -> currentUsername = prefs.getString("username", null)?.takeIf { it.isNotBlank() } ?: "Roxy"
            }
        }
        profilePrefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { profilePrefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val savedPath = withContext(Dispatchers.IO) {
                    runCatching {
                        val destFile = File(context.filesDir, "user_profile_avatar_${System.currentTimeMillis()}.jpg")
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            FileOutputStream(destFile).use { output -> input.copyTo(output) }
                        }
                        context.filesDir.listFiles()?.forEach { file ->
                            if (file.name.startsWith("user_profile_avatar_") && file.absolutePath != destFile.absolutePath) {
                                runCatching { file.delete() }
                            }
                        }
                        destFile.absolutePath
                    }.getOrNull() ?: uri.toString()
                }
                profilePicUri = savedPath
                profilePrefs.edit().putString("profile_pic_uri", savedPath).apply()
            }
        }
    }

    if (showEditProfileDialog) {
        SettingsEditProfileDialog(
            initialName = currentUsername,
            profilePicUri = profilePicUri,
            onPickPhoto = {
                photoPickerLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                )
            },
            onDismiss = { showEditProfileDialog = false },
            onSaveName = { newName ->
                val cleanName = newName.trim().ifBlank { "Roxy" }
                currentUsername = cleanName
                profilePrefs.edit().putString("username", cleanName).apply()
                showEditProfileDialog = false
            },
        )
    }

    val appearanceName = stringResource(id = R.string.appearance_name)
    val mediaLibraryName = stringResource(id = R.string.media_library)
    val mediaLibraryDesc = stringResource(id = R.string.media_library_description)
    val playerName = stringResource(id = R.string.player_name)
    val playerDesc = stringResource(id = R.string.player_description)
    val gesturesName = stringResource(id = R.string.gestures_name)
    val gesturesDesc = stringResource(id = R.string.gestures_description)
    val audioName = stringResource(id = R.string.audio)
    val audioDesc = stringResource(id = R.string.audio_desc)
    val decoderName = stringResource(id = R.string.decoder)
    val decoderDesc = stringResource(id = R.string.decoder_desc)
    val subtitleName = stringResource(id = R.string.subtitle)
    val subtitleDesc = stringResource(id = R.string.subtitle_desc)
    val generalName = stringResource(id = R.string.general_name)
    val generalDesc = stringResource(id = R.string.general_description)
    val aboutName = stringResource(id = R.string.about_name)

    val experienceItems = remember(appearanceName, mediaLibraryName, mediaLibraryDesc) {
        listOf(
            SettingsRowModel(
                title = appearanceName,
                subtitle = "Pure OLED black, blur glass & dock style",
                iconRes = R.drawable.mochy_ic_discover_tune,
                testTag = "setting_appearance",
                onClick = { onSettingClick(Setting.APPEARANCE) },
            ),
            SettingsRowModel(
                title = mediaLibraryName,
                subtitle = mediaLibraryDesc,
                iconRes = R.drawable.folder_thumb,
                testTag = "setting_media_library",
                onClick = { onSettingClick(Setting.MEDIA_LIBRARY) },
            ),
            SettingsRowModel(
                title = "Storage & Cache",
                subtitle = "Downloads, cache quota & cleanup",
                iconRes = R.drawable.storage,
                testTag = "setting_storage",
                onClick = { onSettingClick(Setting.STORAGE) },
            ),
        )
    }

    val playbackItems = remember(
        playerName, playerDesc, gesturesName, gesturesDesc,
        audioName, audioDesc, decoderName, decoderDesc,
        subtitleName, subtitleDesc,
    ) {
        listOf(
            SettingsRowModel(
                title = playerName,
                subtitle = playerDesc,
                iconRes = R.drawable.mochy_ic_autoplay,
                testTag = "setting_player",
                onClick = { onSettingClick(Setting.PLAYER) },
            ),
            SettingsRowModel(
                title = gesturesName,
                subtitle = gesturesDesc,
                iconRes = R.drawable.mochy_swipe,
                testTag = "setting_gestures",
                onClick = { onSettingClick(Setting.GESTURES) },
            ),
            SettingsRowModel(
                title = audioName,
                subtitle = audioDesc,
                iconRes = R.drawable.mochy_ic_graphic_eq,
                testTag = "setting_audio",
                onClick = { onSettingClick(Setting.AUDIO) },
            ),
            SettingsRowModel(
                title = decoderName,
                subtitle = decoderDesc,
                iconRes = R.drawable.mochy_ic_memory,
                testTag = "setting_decoder",
                onClick = { onSettingClick(Setting.DECODER) },
            ),
            SettingsRowModel(
                title = subtitleName,
                subtitle = subtitleDesc,
                iconRes = R.drawable.mochy_ic_translate,
                testTag = "setting_subtitle",
                onClick = { onSettingClick(Setting.SUBTITLE) },
            ),
            SettingsRowModel(
                title = "Lyrics",
                subtitle = "Live karaoke glow, blur & providers",
                iconRes = R.drawable.mochy_lyrics_card,
                testTag = "setting_lyrics",
                onClick = { onSettingClick(Setting.LYRICS) },
            ),
        )
    }

    val connectedItems = remember {
        listOf(
            SettingsRowModel(
                title = "Telegram Cloud & Watch Party",
                subtitle = "Zero-fee cloud streaming & synced rooms",
                iconRes = R.drawable.sync,
                testTag = "setting_watch_party",
                onClick = { onSettingClick(Setting.WATCH_PARTY) },
            ),
            SettingsRowModel(
                title = "Discord Rich Presence",
                subtitle = "Live watching status & custom RPC layout",
                iconRes = NextIcons.Discord,
                testTag = "setting_discord",
                onClick = { onSettingClick(Setting.DISCORD) },
            ),
        )
    }

    val systemItems = remember(generalName, generalDesc, aboutName) {
        listOf(
            SettingsRowModel(
                title = generalName,
                subtitle = generalDesc,
                iconRes = R.drawable.mochy_ic_support,
                testTag = "setting_general",
                onClick = { onSettingClick(Setting.GENERAL) },
            ),
            SettingsRowModel(
                title = "Statistics",
                subtitle = "Watch history & folder breakdown",
                iconRes = R.drawable.mochy_ic_watch_time,
                testTag = "setting_stats",
                onClick = { onSettingClick(Setting.STATS) },
            ),
            SettingsRowModel(
                title = "Backup & Restore",
                subtitle = "Export, import & migrate preferences",
                iconRes = R.drawable.mochy_ic_replay,
                testTag = "setting_backup_restore",
                onClick = { onSettingClick(Setting.BACKUP_RESTORE) },
            ),
            SettingsRowModel(
                title = "Dump Log & Create Issue",
                subtitle = "Sanitized diagnostics & GitHub issue helper",
                iconVector = Icons.Rounded.BugReport,
                testTag = "setting_dump_log",
                onClick = onOpenDumpLog,
            ),
            SettingsRowModel(
                title = aboutName,
                subtitle = "Version info, credits & open-source licenses",
                iconRes = R.drawable.mochy_ic_license,
                testTag = "setting_about",
                onClick = { onSettingClick(Setting.ABOUT) },
            ),
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(SettingsGlassTokens.Canvas),
    ) {
        // Live backdrop source layer (siblings outside this Box safely sample `backdrop`)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .layerBackdrop(backdrop)
                .background(SettingsGlassTokens.Canvas),
            contentAlignment = Alignment.TopCenter,
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 640.dp)
                    .mochyScrollFadeEdge(topFadeHeight = 16.dp, bottomFadeHeight = 64.dp),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 90.dp,
                    bottom = 136.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                item(key = "settings_status_spacer") {
                    Spacer(modifier = Modifier.statusBarsPadding())
                }

                // 1. Monochrome OLED Profile & Stats Glass Card
                item(key = "settings_profile_card") {
                    SettingsStaggeredEntrance(index = 0) {
                        SettingsProfileGlassCard(
                            appName = appName,
                            appVersion = appVersion,
                            primaryAbi = primaryAbi,
                            username = currentUsername,
                            profilePicUri = profilePicUri,
                            userStats = userStats,
                            onEditProfile = { showEditProfileDialog = true },
                            onPickPhoto = {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                )
                            },
                            onStatsClick = { onSettingClick(Setting.STATS) },
                            onOpenLocalVideo = onOpenLocalVideo,
                            onOpenNetworkStream = onOpenNetworkStream,
                        )
                    }
                }

                // 2. Updates & Releases Glass Card
                item(key = "settings_updates_card") {
                    SettingsStaggeredEntrance(index = 1) {
                        SettingsUpdatesGlassCard(
                            appVersion = appVersion,
                            updateState = updateState,
                            pendingUpdateInfo = pendingUpdateInfo,
                            onUpdateClick = onUpdateAction,
                            onChangelogClick = { onSettingClick(Setting.ABOUT) },
                        )
                    }
                }

                // 3. Experience & Library
                item(key = "settings_group_experience") {
                    SettingsStaggeredEntrance(index = 2) {
                        SettingsGlassGroup(
                            title = "Experience & Library",
                            items = experienceItems,
                        )
                    }
                }

                // 4. Playback & Engine
                item(key = "settings_group_playback") {
                    SettingsStaggeredEntrance(index = 3) {
                        SettingsGlassGroup(
                            title = "Playback & Engine",
                            items = playbackItems,
                        )
                    }
                }

                // 5. Cloud & Connected
                item(key = "settings_group_connected") {
                    SettingsStaggeredEntrance(index = 4) {
                        SettingsGlassGroup(
                            title = "Cloud & Connected",
                            items = connectedItems,
                        )
                    }
                }

                // 6. System & Diagnostics
                item(key = "settings_group_system") {
                    SettingsStaggeredEntrance(index = 5) {
                        SettingsGlassGroup(
                            title = "System & Diagnostics",
                            items = systemItems,
                        )
                    }
                }

                // 7. Contribution & Open-Source Support Section (Mochi 4th-nav inspired)
                item(key = "settings_contribution_support") {
                    SettingsStaggeredEntrance(index = 6) {
                        ContributionSupportSection(
                            appName = appName,
                            appVersion = appVersion,
                            primaryAbi = primaryAbi,
                            contributors = contributors,
                            isLoadingContributors = isLoadingContributors,
                            onRefreshContributors = onRefreshContributors,
                            onDiscordClick = { onSettingClick(Setting.DISCORD) },
                            onOpenCredits = { onSettingClick(Setting.ABOUT) },
                        )
                    }
                }

                // 8. Minimal OLED Footer
                item(key = "settings_footer") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp, bottom = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.White.copy(alpha = 0.05f))
                                .border(0.5.dp, SettingsGlassTokens.HairlineBorder, RoundedCornerShape(12.dp)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_launcher_monochrome),
                                contentDescription = null,
                                tint = SettingsGlassTokens.IceWhite,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                        Text(
                            text = "${appName.uppercase()} • PURE OLED",
                            style = MaterialTheme.typography.labelSmall,
                            letterSpacing = 1.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = SettingsGlassTokens.SilverSecondary.copy(alpha = 0.72f),
                        )
                        Text(
                            text = "v$appVersion · $primaryAbi · Crafted by $developerName",
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = 10.sp,
                            color = SettingsGlassTokens.SilverMuted,
                        )
                    }
                }
            }
        }

        // Frosted Glass Scroll-Reactive Top Bar (sibling of layerBackdrop, zero hard divider line)
        MochyScrollBlurHeader(
            scrollFraction = collapseProgress,
            backdrop = backdrop,
            tintColor = SettingsGlassTokens.Canvas,
            maxBlurRadius = 22.dp,
            animateFraction = false,
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            val headerHeight = lerpDp(80.dp, 58.dp, collapseProgress)
            val titleScale = 1f - 0.18f * collapseProgress
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 640.dp)
                    .align(Alignment.Center)
                    .height(headerHeight)
                    .padding(horizontal = 16.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .graphicsLayer {
                            transformOrigin = TransformOrigin(0f, 0.5f)
                            scaleX = titleScale
                            scaleY = titleScale
                            translationY = (1f - collapseProgress) * 4f
                        },
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_launcher_monochrome),
                        contentDescription = null,
                        tint = SettingsGlassTokens.IceWhite,
                        modifier = Modifier.size(26.dp),
                    )
                    Text(
                        text = "Settings",
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold,
                        color = SettingsGlassTokens.IceWhite,
                        letterSpacing = (-0.5).sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.align(Alignment.CenterEnd),
                ) {
                    SettingsTopCircleButton(
                        onClick = onOpenAllSettings,
                        testTag = "settings_search_button",
                    ) {
                        Icon(
                            imageVector = NextIcons.Search,
                            contentDescription = "Search settings",
                            tint = SettingsGlassTokens.IceWhite,
                            modifier = Modifier.size(18.dp),
                        )
                    }

                    Box {
                        SettingsTopCircleButton(
                            onClick = onMoreMenuClick,
                            testTag = "settings_more_button",
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = "Quick actions",
                                tint = SettingsGlassTokens.IceWhite,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        moreMenuContent()
                    }
                }
            }
        }

        // Progressive bottom blur scrim + live floating monochrome navigation dock
        MochyBottomBlurScrim(
            modifier = Modifier.align(Alignment.BottomCenter),
        )
        MochyNavigationDock(
            selectedTabIndex = 3,
            onTabSelected = { index ->
                when (index) {
                    0 -> onNavigateToHome()
                    1 -> onSearchClick()
                    2 -> onNavigateToExplore()
                    3 -> scope.launch { listState.animateScrollToItem(0) }
                }
            },
            onSearchDoubleTap = onSearchClick,
            backdrop = backdrop,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}

@Composable
private fun SettingsStaggeredEntrance(
    index: Int,
    content: @Composable () -> Unit,
) {
    val progress = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        delay((index * 36L).coerceAtMost(260L))
        progress.animateTo(
            targetValue = 1f,
            animationSpec = ExploreTabSpring,
        )
    }

    Box(
        modifier = Modifier.graphicsLayer {
            val t = progress.value
            alpha = t.coerceIn(0f, 1f)
            translationY = (1f - t) * 20.dp.toPx()
            val scale = 0.97f + 0.03f * t
            scaleX = scale
            scaleY = scale
        },
    ) {
        content()
    }
}

@Composable
private fun SettingsGlassCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(SettingsGlassTokens.CardRadius)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        SettingsGlassTokens.CardTop,
                        SettingsGlassTokens.CardBottom,
                    ),
                ),
            )
            .border(0.5.dp, SettingsGlassTokens.HairlineBorder, shape)
            .drawWithCache {
                val topRim = Brush.horizontalGradient(
                    0f to Color.Transparent,
                    0.5f to SettingsGlassTokens.InnerHighlight,
                    1f to Color.Transparent,
                )
                onDrawBehind {
                    drawRect(
                        brush = topRim,
                        size = size.copy(height = 1.dp.toPx()),
                    )
                }
            },
        content = content,
    )
}

@Composable
private fun SettingsTopCircleButton(
    onClick: () -> Unit,
    testTag: String,
    content: @Composable () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val bgColor by animateColorAsState(
        targetValue = if (isPressed) Color.White.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.07f),
        animationSpec = tween(140, easing = MochyMotion.EaseOut),
        label = "settings_top_btn_bg",
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(38.dp)
            .mochyItemPress(interactionSource, pressedScale = 0.92f)
            .clip(CircleShape)
            .background(bgColor)
            .border(0.5.dp, Color.White.copy(alpha = 0.14f), CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            )
            .testTag(testTag),
    ) {
        content()
    }
}

@Composable
private fun SettingsProfileGlassCard(
    appName: String,
    appVersion: String,
    primaryAbi: String,
    username: String,
    profilePicUri: String?,
    userStats: HubUserStatsSummary,
    onEditProfile: () -> Unit,
    onPickPhoto: () -> Unit,
    onStatsClick: () -> Unit,
    onOpenLocalVideo: () -> Unit,
    onOpenNetworkStream: () -> Unit,
) {
    SettingsGlassCard(
        modifier = Modifier.testTag("settings_profile_glass_card"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // Circular Avatar with edit badge
                Box(
                    modifier = Modifier
                        .size(60.dp)
                        .clickable(onClick = onPickPhoto),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF181A22))
                            .border(0.5.dp, Color.White.copy(alpha = 0.16f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (!profilePicUri.isNullOrBlank()) {
                            val model = if (profilePicUri.contains("://")) profilePicUri else "file://$profilePicUri"
                            AsyncImage(
                                model = model,
                                contentDescription = username,
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop,
                            )
                        } else {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_launcher_monochrome),
                                contentDescription = appName,
                                tint = SettingsGlassTokens.IceWhite,
                                modifier = Modifier.size(30.dp),
                            )
                        }
                    }

                    Surface(
                        shape = CircleShape,
                        color = SettingsGlassTokens.IceWhite,
                        border = BorderStroke(1.5.dp, Color(0xFF0A0B0F)),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .size(22.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.AddAPhoto,
                                contentDescription = "Change avatar",
                                tint = Color(0xFF0A0B0D),
                                modifier = Modifier.size(11.dp),
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable(onClick = onEditProfile)
                            .padding(end = 6.dp),
                    ) {
                        Text(
                            text = username,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = SettingsGlassTokens.IceWhite,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = "Edit name",
                            tint = SettingsGlassTokens.SilverSecondary,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = appName,
                            style = MaterialTheme.typography.labelMedium,
                            color = SettingsGlassTokens.SilverSecondary,
                        )
                        SettingsTinyPill(text = "v$appVersion")
                        SettingsTinyPill(text = primaryAbi)
                    }
                }
            }

            // Compact Watch Stats Strip
            val statsInteraction = remember { MutableInteractionSource() }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .mochyItemPress(statsInteraction, pressedScale = 0.985f)
                    .clip(RoundedCornerShape(15.dp))
                    .background(Color.White.copy(alpha = 0.035f))
                    .border(0.5.dp, SettingsGlassTokens.Divider, RoundedCornerShape(15.dp))
                    .clickable(
                        interactionSource = statsInteraction,
                        indication = null,
                        onClick = onStatsClick,
                    )
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SettingsStatCell(
                    iconRes = R.drawable.mochy_ic_watch_time,
                    value = formatWatchTimeShort(userStats.totalWatchTimeMs),
                    label = "Watch Time",
                    modifier = Modifier.weight(1f),
                )
                SettingsVerticalDivider()
                SettingsStatCell(
                    iconRes = R.drawable.mochy_ic_autoplay,
                    value = userStats.watchedVideosCount.toString(),
                    label = "Watched",
                    modifier = Modifier.weight(1f),
                )
                SettingsVerticalDivider()
                SettingsStatCell(
                    iconRes = R.drawable.grid_view,
                    value = userStats.totalVideosInLibrary.toString(),
                    label = "Library",
                    modifier = Modifier.weight(1f),
                )
                SettingsVerticalDivider()
                SettingsStatCell(
                    iconRes = R.drawable.snippet_folder,
                    value = userStats.uniqueFoldersCount.toString(),
                    label = "Folders",
                    modifier = Modifier.weight(1f),
                )
            }

            // Quick Media Entry Pills
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SettingsActionPill(
                    label = "Local Video",
                    iconVector = Icons.Rounded.VideoLibrary,
                    onClick = onOpenLocalVideo,
                    modifier = Modifier.weight(1f),
                )
                SettingsActionPill(
                    label = "Network Stream",
                    iconPainter = painterResource(id = NextIcons.NetworkStreamCustom),
                    onClick = onOpenNetworkStream,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun SettingsUpdatesGlassCard(
    appVersion: String,
    updateState: UpdateState,
    pendingUpdateInfo: AppUpdateInfo?,
    onUpdateClick: () -> Unit,
    onChangelogClick: () -> Unit,
) {
    val buttonState: MochyPromptButtonState = remember(updateState, pendingUpdateInfo) {
        when (updateState) {
            is UpdateState.Idle -> MochyPromptButtonState.UpdateAvailable(
                customText = "Check for Updates",
            )
            else -> updateState.toPromptButtonState(
                fileSize = pendingUpdateInfo?.fileSize?.takeIf { it > 0L }
                    ?: pendingUpdateInfo?.apkAssets?.firstOrNull()?.size
                    ?: 0L,
            )
        }
    }

    SettingsGlassCard(
        modifier = Modifier.testTag("settings_updates_glass_card"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(11.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Updates & Releases",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = SettingsGlassTokens.IceWhite,
                    )
                    Text(
                        text = when (updateState) {
                            is UpdateState.Available -> "New release v${updateState.info.versionName} ready"
                            is UpdateState.Downloading -> "Downloading update package…"
                            is UpdateState.ReadyToInstall -> "Verified APK ready to install"
                            else -> "Installed build v$appVersion"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        fontSize = 12.sp,
                        color = SettingsGlassTokens.SilverSecondary,
                    )
                }

                val chipInteraction = remember { MutableInteractionSource() }
                Surface(
                    onClick = onChangelogClick,
                    interactionSource = chipInteraction,
                    shape = CircleShape,
                    color = Color.White.copy(alpha = 0.06f),
                    border = BorderStroke(0.5.dp, SettingsGlassTokens.HairlineBorder),
                    modifier = Modifier.mochyItemPress(chipInteraction, pressedScale = 0.95f),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.mochy_ic_replay),
                            contentDescription = null,
                            tint = SettingsGlassTokens.IceWhite,
                            modifier = Modifier.size(13.dp),
                        )
                        Text(
                            text = "What's New",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = SettingsGlassTokens.IceWhite,
                        )
                    }
                }
            }

            MochyPromptButton(
                state = buttonState,
                onClick = onUpdateClick,
                height = 48.dp,
                containerColor = Color(0xFF191B23),
                progressFillColor = SettingsGlassTokens.IceWhite,
                readyContainerColor = SettingsGlassTokens.IceWhite,
                onReadyContentColor = Color(0xFF0A0B0D),
            )
        }
    }
}

private data class SettingsRowModel(
    val title: String,
    val subtitle: String,
    @DrawableRes val iconRes: Int = 0,
    val iconVector: ImageVector? = null,
    val testTag: String,
    val onClick: () -> Unit,
)

@Composable
private fun SettingsGlassGroup(
    title: String,
    items: List<SettingsRowModel>,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title.uppercase(),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.1.sp,
            color = SettingsGlassTokens.SilverSecondary,
            modifier = Modifier.padding(start = 6.dp, top = 2.dp),
        )

        SettingsGlassCard {
            items.forEachIndexed { index, item ->
                val interactionSource = remember { MutableInteractionSource() }
                val isPressed by interactionSource.collectIsPressedAsState()
                val rowBg by animateColorAsState(
                    targetValue = if (isPressed) SettingsGlassTokens.RowPressed.copy(alpha = 0.65f) else Color.Transparent,
                    animationSpec = tween(140, easing = MochyMotion.EaseOut),
                    label = "settings_row_bg",
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 60.dp)
                        .background(rowBg)
                        .mochyItemPress(interactionSource, pressedScale = 0.988f)
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            onClick = item.onClick,
                        )
                        .padding(horizontal = 15.dp, vertical = 12.dp)
                        .testTag(item.testTag),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(13.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(SettingsGlassTokens.IconBadgeBg)
                            .border(0.5.dp, SettingsGlassTokens.HairlineBorder, RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        when {
                            item.iconRes != 0 -> Icon(
                                painter = painterResource(id = item.iconRes),
                                contentDescription = null,
                                tint = SettingsGlassTokens.IceWhite,
                                modifier = Modifier.size(19.dp),
                            )
                            item.iconVector != null -> Icon(
                                imageVector = item.iconVector,
                                contentDescription = null,
                                tint = SettingsGlassTokens.IceWhite,
                                modifier = Modifier.size(19.dp),
                            )
                        }
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = item.title,
                            style = MaterialTheme.typography.bodyLarge,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            color = SettingsGlassTokens.IceWhite,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = item.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            fontSize = 12.sp,
                            color = SettingsGlassTokens.SilverSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    Icon(
                        painter = painterResource(id = R.drawable.mochy_chevron_right),
                        contentDescription = null,
                        tint = SettingsGlassTokens.SilverMuted,
                        modifier = Modifier.size(17.dp),
                    )
                }

                if (index < items.lastIndex) {
                    HorizontalDivider(
                        modifier = Modifier.padding(start = 66.dp, end = 15.dp),
                        thickness = 0.5.dp,
                        color = SettingsGlassTokens.Divider,
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsStatCell(
    @DrawableRes iconRes: Int,
    value: String,
    label: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                painter = painterResource(id = iconRes),
                contentDescription = null,
                tint = SettingsGlassTokens.IceWhite.copy(alpha = 0.88f),
                modifier = Modifier.size(12.dp),
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = SettingsGlassTokens.IceWhite,
                maxLines = 1,
            )
        }
        Text(
            text = label,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            color = SettingsGlassTokens.SilverSecondary,
            maxLines = 1,
        )
    }
}

@Composable
private fun SettingsVerticalDivider() {
    Box(
        modifier = Modifier
            .width(0.5.dp)
            .height(26.dp)
            .background(SettingsGlassTokens.Divider),
    )
}

@Composable
private fun SettingsTinyPill(text: String) {
    Surface(
        shape = RoundedCornerShape(7.dp),
        color = Color.White.copy(alpha = 0.055f),
        border = BorderStroke(0.5.dp, SettingsGlassTokens.HairlineBorder),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = SettingsGlassTokens.IceWhite.copy(alpha = 0.86f),
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun SettingsActionPill(
    label: String,
    iconVector: ImageVector? = null,
    iconPainter: Painter? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val containerColor by animateColorAsState(
        targetValue = if (isPressed) SettingsGlassTokens.PillPressed else SettingsGlassTokens.PillBg,
        animationSpec = tween(140, easing = MochyMotion.EaseOut),
        label = "settings_action_pill_bg",
    )

    Surface(
        onClick = onClick,
        interactionSource = interactionSource,
        shape = RoundedCornerShape(13.dp),
        color = containerColor,
        border = BorderStroke(0.5.dp, SettingsGlassTokens.HairlineBorder),
        modifier = modifier
            .heightIn(min = 42.dp)
            .mochyItemPress(interactionSource, pressedScale = 0.965f),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            when {
                iconPainter != null -> Icon(
                    painter = iconPainter,
                    contentDescription = null,
                    tint = SettingsGlassTokens.IceWhite,
                    modifier = Modifier.size(16.dp),
                )
                iconVector != null -> Icon(
                    imageVector = iconVector,
                    contentDescription = null,
                    tint = SettingsGlassTokens.IceWhite,
                    modifier = Modifier.size(16.dp),
                )
            }
            Spacer(modifier = Modifier.width(7.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = SettingsGlassTokens.IceWhite,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SettingsEditProfileDialog(
    initialName: String,
    profilePicUri: String?,
    onPickPhoto: () -> Unit,
    onDismiss: () -> Unit,
    onSaveName: (String) -> Unit,
) {
    var name by rememberSaveable(initialName) { mutableStateOf(initialName) }
    NextDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit Profile") },
        content = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(74.dp)
                        .clip(CircleShape)
                        .background(SettingsGlassTokens.PillBg)
                        .border(0.5.dp, SettingsGlassTokens.HairlineBorder, CircleShape)
                        .clickable(onClick = onPickPhoto),
                    contentAlignment = Alignment.Center,
                ) {
                    if (!profilePicUri.isNullOrBlank()) {
                        val model = if (profilePicUri.contains("://")) profilePicUri else "file://$profilePicUri"
                        AsyncImage(
                            model = model,
                            contentDescription = "Profile Photo",
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.AddAPhoto,
                            contentDescription = "Pick Photo",
                            tint = SettingsGlassTokens.IceWhite,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }
                Text(
                    text = "Tap photo to update avatar",
                    style = MaterialTheme.typography.labelSmall,
                    color = SettingsGlassTokens.SilverSecondary,
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("Display Name") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Person,
                            contentDescription = null,
                        )
                    },
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = SettingsGlassTokens.IceWhite,
                        unfocusedBorderColor = SettingsGlassTokens.HairlineBorder,
                    ),
                )
            }
        },
        confirmButton = {
            DoneButton(
                enabled = name.isNotBlank(),
                onClick = { onSaveName(name) },
            )
        },
        dismissButton = { CancelButton(onClick = onDismiss) },
    )
}

@Composable
private fun SettingsQuickMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    onOpenLocalVideo: () -> Unit,
    onOpenNetworkStream: () -> Unit,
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

private fun formatWatchTimeShort(ms: Long): String {
    if (ms <= 0L) return "0m"
    if (ms < 60_000L) {
        val seconds = (ms / 1000L).coerceAtLeast(1L)
        return "${seconds}s"
    }
    val totalMinutes = ms / 60_000L
    val hours = totalMinutes / 60L
    val mins = totalMinutes % 60L
    return if (hours > 0L) "${hours}h ${mins}m" else "${totalMinutes}m"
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
