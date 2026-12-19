/*
 * App Info, About, Contribution & Open-Source Attribution screen for Krypton Player.
 *
 * Frosted-glass editorial layout, rotating version ring, overlapping avatar stack,
 * contribution link rows, and license/credits presentation adapted from
 * Mochy Music v10.4.0 (commit 5812043e), GPL-3.0:
 *   https://github.com/realidkroo/Mochy-Music
 *   - ui/screens/update/AboutSheet.kt
 *   - ui/screens/update/VersionRing.kt
 *   - ui/screens/donate/DonateSheet.kt & DonateParts.kt
 *
 * Licensed under the GNU General Public License v3.0 (GPL-3.0).
 */
package dev.roxy.kryptonplayer.settings.screens.about

import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.annotation.DrawableRes
import androidx.annotation.RawRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SyncProblem
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.airbnb.lottie.compose.LottieConstants
import dev.roxy.kryptonplayer.core.data.update.AppUpdateInfo
import dev.roxy.kryptonplayer.core.data.update.GitHubCommitInfo
import dev.roxy.kryptonplayer.core.data.update.GitHubReleaseHighlights
import dev.roxy.kryptonplayer.core.data.update.UpdateState
import dev.roxy.kryptonplayer.core.ui.R
import dev.roxy.kryptonplayer.core.ui.components.AppUpdateSheet
import dev.roxy.kryptonplayer.core.ui.components.CleanMarkdownText
import dev.roxy.kryptonplayer.core.ui.components.LottieStickerImage
import dev.roxy.kryptonplayer.core.ui.components.MochiSectionLabel
import dev.roxy.kryptonplayer.core.ui.components.MochiSettingsCard
import dev.roxy.kryptonplayer.core.ui.components.MochiSettingsColors
import dev.roxy.kryptonplayer.core.ui.components.MochyMotion
import dev.roxy.kryptonplayer.core.ui.components.MochyScrollBlurHeader
import dev.roxy.kryptonplayer.core.ui.components.WhatsNewScreenState
import dev.roxy.kryptonplayer.core.ui.components.WhatsNewUpdateOverlay
import dev.roxy.kryptonplayer.core.ui.components.mochyItemPress
import dev.roxy.kryptonplayer.core.ui.components.mochyScrollFadeEdge
import dev.roxy.kryptonplayer.core.ui.components.toScreenState
import dev.roxy.kryptonplayer.core.ui.designsystem.NextIcons
import dev.roxy.kryptonplayer.core.ui.liquidglass.layerBackdrop
import dev.roxy.kryptonplayer.core.ui.liquidglass.rememberBackdrop
import dev.roxy.kryptonplayer.core.ui.preview.DayNightPreview
import dev.roxy.kryptonplayer.core.ui.theme.KryptonPlayerTheme
import dev.roxy.kryptonplayer.settings.contributors.ContributorUiModel
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Locale

private const val INLINE_CONTRIBUTORS_LIMIT = 6

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AboutScreen(
    onLibrariesClick: () -> Unit,
    onNavigateUp: () -> Unit,
    viewModel: AboutViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val scope = rememberCoroutineScope()

    val (currentVersionCode, currentVersionName) = remember {
        try {
            val pInfo = context.packageManager.getPackageInfo(context.packageName, 0)
            val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pInfo.longVersionCode.toInt()
            } else {
                @Suppress("DEPRECATION")
                pInfo.versionCode
            }
            val name = pInfo.versionName ?: "1.0.0"
            Pair(code, name)
        } catch (_: Exception) {
            Pair(1, "1.0.0")
        }
    }

    val isAppDebuggable = remember {
        (context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0
    }
    val primaryAbi = remember {
        (Build.SUPPORTED_ABIS?.firstOrNull() ?: "universal").uppercase()
    }

    val updateState by viewModel.updateState.collectAsStateWithLifecycle()
    val changelogReleases by viewModel.changelogReleases.collectAsStateWithLifecycle()
    val isLoadingChangelog by viewModel.isLoadingChangelog.collectAsStateWithLifecycle()
    val gitHubCommits by viewModel.gitHubCommits.collectAsStateWithLifecycle()
    val isLoadingCommits by viewModel.isLoadingCommits.collectAsStateWithLifecycle()
    val contributors by viewModel.contributors.collectAsStateWithLifecycle()
    val isLoadingContributors by viewModel.isLoadingContributors.collectAsStateWithLifecycle()

    var showUpdateDialog by remember { mutableStateOf(false) }
    var pendingUpdateInfo by remember { mutableStateOf<AppUpdateInfo?>(null) }
    var showChangelogSheet by remember { mutableStateOf(false) }
    var showWhatsNewPreview by rememberSaveable { mutableStateOf(false) }
    var whatsNewPreviewState by remember { mutableStateOf<WhatsNewScreenState?>(null) }
    var showContributorsSheet by rememberSaveable { mutableStateOf(false) }
    var showContributeSheet by rememberSaveable { mutableStateOf(false) }
    var showCreditsSheet by rememberSaveable { mutableStateOf(false) }
    var contributorsExpanded by rememberSaveable { mutableStateOf(false) }
    var showUpToDateDialog by remember { mutableStateOf(false) }
    var showUpdateErrorDialog by remember { mutableStateOf(false) }
    var updateErrorMessage by remember { mutableStateOf("") }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.resumePendingInstall()
    }

    LaunchedEffect(updateState) {
        when (val state = updateState) {
            is UpdateState.Available -> {
                pendingUpdateInfo = state.info
            }
            is UpdateState.Downloading -> {
                val info = state.info
                if (info != null) pendingUpdateInfo = info
            }
            is UpdateState.ReadyToInstall -> {
                val info = state.info
                if (info != null) pendingUpdateInfo = info
            }
            is UpdateState.Error -> {
                val info = state.info
                if (info != null) pendingUpdateInfo = info
            }
            else -> Unit
        }
    }

    // Update Bottom Sheet
    val currentPendingUpdate = pendingUpdateInfo
    if (showUpdateDialog && currentPendingUpdate != null) {
        val apkUri = (updateState as? UpdateState.ReadyToInstall)?.apkUri

        AppUpdateSheet(
            info = currentPendingUpdate,
            updateState = updateState,
            currentVersionName = currentVersionName,
            onDownload = { viewModel.downloadAndInstall(currentPendingUpdate) },
            onDownloadAsset = { asset -> viewModel.downloadAndInstall(currentPendingUpdate, asset) },
            onInstall = { viewModel.installApk(apkUri) },
            onCancelDownload = { viewModel.cancelDownload() },
            onRemindLater = {
                viewModel.snoozeUpdatePrompt()
                showUpdateDialog = false
            },
            onSkipVersion = {
                viewModel.skipVersion(currentPendingUpdate.tagName.ifBlank { currentPendingUpdate.versionName })
                showUpdateDialog = false
            },
            onOpenReleaseUrl = if (currentPendingUpdate.releaseUrl.isNotBlank()) {
                { uriHandler.openUriOrToast(currentPendingUpdate.releaseUrl, context) }
            } else null,
            onDismiss = { showUpdateDialog = false },
        )
    }

    // Up-to-Date Dialog
    if (showUpToDateDialog) {
        AlertDialog(
            onDismissRequest = { showUpToDateDialog = false },
            icon = {
                Surface(
                    shape = CircleShape,
                    color = MochiSettingsColors.IconBadge,
                    border = BorderStroke(0.75.dp, MochiSettingsColors.Border),
                    modifier = Modifier.size(52.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            modifier = Modifier.size(26.dp),
                            tint = MochiSettingsColors.TextPrimary,
                        )
                    }
                }
            },
            title = {
                Text(
                    text = "You're up to date",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MochiSettingsColors.TextPrimary,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center,
                )
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = "Krypton Player is running the latest release.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MochiSettingsColors.TextSecondary,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    AboutMetadataBadge(text = "v$currentVersionName (#$currentVersionCode)")
                }
            },
            confirmButton = {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (pendingUpdateInfo != null) {
                        TextButton(onClick = {
                            showUpToDateDialog = false
                            showUpdateDialog = true
                        }) {
                            Text("Download APK", color = MochiSettingsColors.TextPrimary)
                        }
                    }
                    Button(
                        onClick = { showUpToDateDialog = false },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MochiSettingsColors.AccentWhite,
                            contentColor = MochiSettingsColors.Canvas,
                        ),
                    ) {
                        Text("OK", fontWeight = FontWeight.Bold)
                    }
                }
            },
            shape = RoundedCornerShape(24.dp),
            containerColor = MochiSettingsColors.Card,
        )
    }

    // Update Error Dialog
    if (showUpdateErrorDialog) {
        AlertDialog(
            onDismissRequest = { showUpdateErrorDialog = false },
            icon = {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.size(52.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.SyncProblem,
                            contentDescription = null,
                            modifier = Modifier.size(26.dp),
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    }
                }
            },
            title = {
                Text(
                    text = "Update Check Failed",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MochiSettingsColors.TextPrimary,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center,
                )
            },
            text = {
                Text(
                    text = updateErrorMessage.ifBlank { "Unable to reach update servers. Please check your connection." },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MochiSettingsColors.TextSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showUpdateErrorDialog = false
                    scope.launch {
                        val info = viewModel.checkForUpdates(currentVersionCode, currentVersionName, manual = true)
                        if (info != null) {
                            pendingUpdateInfo = info
                            showUpdateDialog = true
                        } else {
                            updateErrorMessage = (viewModel.updateState.value as? UpdateState.Error)?.message
                                ?: "Unable to reach update servers. Please check your connection."
                            showUpdateErrorDialog = true
                        }
                    }
                }) {
                    Text("Retry", fontWeight = FontWeight.Bold, color = MochiSettingsColors.AccentWhite)
                }
            },
            dismissButton = {
                TextButton(onClick = { showUpdateErrorDialog = false }) {
                    Text("Dismiss", color = MochiSettingsColors.TextSecondary)
                }
            },
            shape = RoundedCornerShape(24.dp),
            containerColor = MochiSettingsColors.Card,
        )
    }

    // In-App Post-Update "What's New" Visual Tour Preview
    val activeWhatsNewPreview = whatsNewPreviewState
    if (showWhatsNewPreview && activeWhatsNewPreview != null) {
        Dialog(
            onDismissRequest = { showWhatsNewPreview = false },
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false,
            ),
        ) {
            WhatsNewUpdateOverlay(
                state = activeWhatsNewPreview,
                onDismiss = { showWhatsNewPreview = false },
                onOpenReleaseUrl = { url -> uriHandler.openUriOrToast(url, context) },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }

    // Changelog Modal Bottom Sheet
    if (showChangelogSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showChangelogSheet = false },
            sheetState = sheetState,
            containerColor = MochiSettingsColors.Canvas,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        ) {
            ChangelogSheetContent(
                releases = changelogReleases,
                commits = gitHubCommits,
                currentVersionName = currentVersionName,
                isLoading = isLoadingChangelog,
                isLoadingCommits = isLoadingCommits,
                onRefresh = { viewModel.loadChangelog(forceRefresh = true) },
                onRefreshCommits = { viewModel.loadCommits(forceRefresh = true) },
                onUpdateClick = { release ->
                    pendingUpdateInfo = release
                    showChangelogSheet = false
                    showUpdateDialog = true
                },
                onClose = {
                    scope.launch { sheetState.hide() }.invokeOnCompletion {
                        showChangelogSheet = false
                    }
                },
            )
        }
    }

    // Community Contributors Modal Bottom Sheet
    if (showContributorsSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showContributorsSheet = false },
            sheetState = sheetState,
            containerColor = MochiSettingsColors.Canvas,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        ) {
            AboutContributorsSheetContent(
                contributors = contributors,
                isLoading = isLoadingContributors,
                onRefresh = { viewModel.loadContributors(forceRefresh = true) },
                onClose = {
                    scope.launch { sheetState.hide() }.invokeOnCompletion {
                        showContributorsSheet = false
                    }
                },
            )
        }
    }

    // Reusable Mochi Contribution & Credits Modal Sheet
    if (showContributeSheet) {
        MochyContributeModalSheet(
            versionName = currentVersionName,
            onDismiss = { showContributeSheet = false },
            onLibrariesClick = onLibrariesClick,
            onOpenCreditsSheet = { showCreditsSheet = true },
        )
    }

    // Full Upstream Credits Modal Sheet
    if (showCreditsSheet) {
        MochyCreditsModalSheet(
            onDismiss = { showCreditsSheet = false },
            onLibrariesClick = onLibrariesClick,
        )
    }

    val listState = rememberLazyListState()
    val backdrop = rememberBackdrop(MochiSettingsColors.Canvas)

    val scrollFraction by remember {
        derivedStateOf {
            if (listState.firstVisibleItemIndex > 0) {
                1f
            } else {
                (listState.firstVisibleItemScrollOffset / 110f).coerceIn(0f, 1f)
            }
        }
    }

    val ringScrollProgress: () -> Float = remember(listState) {
        {
            if (listState.firstVisibleItemIndex > 0) {
                1f
            } else {
                (listState.firstVisibleItemScrollOffset / 240f).coerceIn(0f, 1f)
            }
        }
    }

    val infiniteTransition = rememberInfiniteTransition(label = "checkUpdateAnim")
    val checkingRotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "syncRotation",
    )
    val isChecking = updateState is UpdateState.Checking
    val syncRotation = if (isChecking) checkingRotation else 0f

    val updateCardIconRes = if (updateState is UpdateState.Idle) R.drawable.mochy_app_update else 0
    val updateCardIcon = when (updateState) {
        is UpdateState.UpToDate -> Icons.Rounded.CheckCircle
        is UpdateState.Available -> Icons.Rounded.Download
        is UpdateState.Downloading -> Icons.Rounded.Download
        is UpdateState.ReadyToInstall -> Icons.Rounded.CheckCircle
        is UpdateState.Error -> Icons.Rounded.SyncProblem
        is UpdateState.Checking -> NextIcons.Sync
        else -> null
    }

    val updateSubtitle = when (val state = updateState) {
        is UpdateState.Checking -> "Checking for updates..."
        is UpdateState.Available -> "Version ${state.info.versionName} available — Tap to download"
        is UpdateState.UpToDate -> "Krypton Player is up to date (v$currentVersionName)"
        is UpdateState.Downloading -> "Downloading update: ${state.progress}%"
        is UpdateState.ReadyToInstall -> "Update downloaded — Tap to install"
        is UpdateState.Error -> "Check failed: ${state.message} — Tap to retry"
        else -> "Tap to check for new release"
    }

    val isUpdateAvail = updateState is UpdateState.Available

    Scaffold(
        containerColor = MochiSettingsColors.Canvas,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { _ ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MochiSettingsColors.Canvas),
        ) {
            // Sibling 1: scrollable content captured into backdrop (zero self-sampling)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .layerBackdrop(backdrop)
                    .background(MochiSettingsColors.Canvas),
                contentAlignment = Alignment.TopCenter,
            ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 640.dp)
                        .mochyScrollFadeEdge(topFadeHeight = 16.dp, bottomFadeHeight = 36.dp),
                    contentPadding = PaddingValues(
                        start = 18.dp,
                        end = 18.dp,
                        top = 74.dp,
                        bottom = 48.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    item(key = "about_status_spacer") {
                        Spacer(modifier = Modifier.statusBarsPadding())
                    }

                    // 1. Mochi v10.4.0 Hero Identity Card with rotating VersionRing & subtle sheen
                    item(key = "about_identity") {
                        AboutIdentityCard(
                            appName = stringResource(id = R.string.app_name),
                            versionName = currentVersionName,
                            versionCode = currentVersionCode,
                            isDebug = isAppDebuggable,
                            abi = primaryAbi,
                            scrollProgress = ringScrollProgress,
                            onOpenGitHub = { uriHandler.openUriOrToast(KRYPTON_GITHUB_REPO_URL, context) },
                            onOpenTelegram = { uriHandler.openUriOrToast(KRYPTON_TELEGRAM_URL, context) },
                            onOpenChangelog = {
                                viewModel.loadChangelog(forceRefresh = false)
                                viewModel.loadCommits(forceRefresh = false)
                                showChangelogSheet = true
                            },
                            modifier = Modifier.mochyStaggeredEntrance(index = 0),
                        )
                    }

                    // 2. Contribution & Community section + expandable live Contributors stack
                    item(key = "about_contribute_community") {
                        Column(
                            modifier = Modifier.mochyStaggeredEntrance(index = 1),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                AboutSectionHeader(
                                    title = "Contribute & Community",
                                    modifier = Modifier.weight(1f),
                                )
                                Surface(
                                    shape = CircleShape,
                                    color = MochiSettingsColors.Row,
                                    border = BorderStroke(0.6.dp, MochiSettingsColors.BorderSubtle),
                                    modifier = Modifier
                                        .padding(top = 8.dp)
                                        .clickable { showContributeSheet = true }
                                        .testTag("about_open_contribute_sheet"),
                                ) {
                                    Text(
                                        text = "Quick Sheet",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MochiSettingsColors.TextSecondary,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    )
                                }
                            }

                            MochyContributeCard(
                                versionName = currentVersionName,
                                onOpenUrl = { url -> uriHandler.openUriOrToast(url, context) },
                                onShareApp = { shareKryptonApp(context = context, versionName = currentVersionName) },
                            )

                            AboutContributorsExpandableCard(
                                contributors = contributors,
                                isLoading = isLoadingContributors,
                                expanded = contributorsExpanded,
                                onToggleExpand = {
                                    val next = !contributorsExpanded
                                    contributorsExpanded = next
                                    if (next) viewModel.loadContributors(forceRefresh = false)
                                },
                                onRefresh = { viewModel.loadContributors(forceRefresh = true) },
                                onOpenAllSheet = {
                                    viewModel.loadContributors(forceRefresh = false)
                                    showContributorsSheet = true
                                },
                                onOpenProfile = { url -> uriHandler.openUriOrToast(url, context) },
                            )
                        }
                    }

                    // 3. Updates & Changelog (all update state handling preserved)
                    item(key = "about_updates") {
                        AboutCardGroup(
                            title = "Updates & Changelog",
                            modifier = Modifier.mochyStaggeredEntrance(index = 2),
                            items = listOf(
                                AboutRowItem(
                                    title = "What's New in v$currentVersionName",
                                    subtitle = "Visual feature highlights & GitHub release images",
                                    iconVector = Icons.Rounded.AutoAwesome,
                                    badge = "TOUR",
                                    testTag = "about_whats_new",
                                    onClick = {
                                        val (installedCode, installedName) = viewModel.getInstalledVersionInfo()
                                        val effectiveCode = installedCode.takeIf { it > 0 } ?: currentVersionCode
                                        val effectiveName = installedName.ifBlank { currentVersionName }
                                        val initialPayload = GitHubReleaseHighlights.buildFallbackPayload(
                                            versionName = effectiveName,
                                            versionCode = effectiveCode,
                                        )
                                        whatsNewPreviewState = initialPayload.toScreenState(isLoading = true)
                                        showWhatsNewPreview = true
                                        scope.launch {
                                            val resolved = runCatching {
                                                viewModel.loadInstalledWhatsNew(forceRefresh = false)
                                            }.getOrDefault(initialPayload)
                                            whatsNewPreviewState = resolved.toScreenState(isLoading = false)
                                        }
                                    },
                                ),
                                AboutRowItem(
                                    title = "Changelog",
                                    subtitle = "Release history & recent GitHub commits",
                                    iconRes = R.drawable.mochy_ic_replay,
                                    badge = "v$currentVersionName",
                                    testTag = "about_changelog",
                                    onClick = {
                                        viewModel.loadChangelog(forceRefresh = false)
                                        viewModel.loadCommits(forceRefresh = false)
                                        showChangelogSheet = true
                                    },
                                ),
                                AboutRowItem(
                                    title = "Check for updates",
                                    subtitle = updateSubtitle,
                                    iconRes = updateCardIconRes,
                                    iconVector = updateCardIcon,
                                    iconRotation = syncRotation,
                                    badge = if (isUpdateAvail) "NEW" else null,
                                    highlightBadge = isUpdateAvail,
                                    testTag = "about_check_updates",
                                    onClick = {
                                        when (val state = updateState) {
                                            is UpdateState.ReadyToInstall -> viewModel.installApk(state.apkUri)
                                            is UpdateState.Available -> {
                                                pendingUpdateInfo = state.info
                                                showUpdateDialog = true
                                            }
                                            is UpdateState.Downloading -> showUpdateDialog = true
                                            is UpdateState.Checking -> Unit
                                            else -> {
                                                scope.launch {
                                                    val info = viewModel.checkForUpdates(currentVersionCode, currentVersionName, manual = true)
                                                    if (info != null) {
                                                        if (info.isUpdateAvailable) {
                                                            pendingUpdateInfo = info
                                                            showUpdateDialog = true
                                                        } else {
                                                            showUpToDateDialog = true
                                                        }
                                                    } else {
                                                        val err = (viewModel.updateState.value as? UpdateState.Error)?.message
                                                        if (!err.isNullOrBlank()) {
                                                            updateErrorMessage = err
                                                            showUpdateErrorDialog = true
                                                        } else if (viewModel.updateState.value is UpdateState.UpToDate) {
                                                            showUpToDateDialog = true
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    },
                                ),
                            ),
                        )
                    }

                    // 4. Lead Developer Card
                    item(key = "about_lead_dev") {
                        Column(
                            modifier = Modifier.mochyStaggeredEntrance(index = 3),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            AboutSectionHeader(title = "Lead Developer")
                            LeadDeveloperCard(
                                developerName = stringResource(id = R.string.app_developer),
                                onOpenTelegram = { uriHandler.openUriOrToast(KRYPTON_TELEGRAM_URL, context) },
                                onOpenGitHub = { uriHandler.openUriOrToast(KRYPTON_GITHUB_REPO_URL, context) },
                            )
                        }
                    }

                    // 5. Open-Source Attribution & Credits (Mochy Music GPL-3.0, Next Player, mpv-android, mpvRx, FFmpeg, libass)
                    item(key = "about_attribution_credits") {
                        AboutAttributionSection(
                            onOpenUrl = { url -> uriHandler.openUriOrToast(url, context) },
                            onOpenAllCredits = { showCreditsSheet = true },
                            onLibrariesClick = onLibrariesClick,
                            modifier = Modifier.mochyStaggeredEntrance(index = 4),
                        )
                    }

                    item(key = "about_nav_spacer") {
                        Spacer(modifier = Modifier.navigationBarsPadding())
                    }
                }
            }

            // Sibling 2: Floating Mochi scroll-reactive frosted glass header
            MochyScrollBlurHeader(
                scrollFraction = scrollFraction,
                backdrop = backdrop,
                tintColor = MochiSettingsColors.Canvas,
                modifier = Modifier.align(Alignment.TopCenter),
            ) {
                val easedScroll = MochyMotion.EaseOut.transform(scrollFraction)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 640.dp)
                        .align(Alignment.Center)
                        .height(64.dp)
                        .padding(horizontal = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MochiSettingsColors.CardElevated.copy(alpha = 0.92f),
                        border = BorderStroke(0.75.dp, MochiSettingsColors.Border),
                    ) {
                        IconButton(
                            onClick = onNavigateUp,
                            modifier = Modifier.testTag("about_back_button"),
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.mochy_arrow_back_ios),
                                contentDescription = stringResource(id = R.string.navigate_up),
                                tint = MochiSettingsColors.TextPrimary,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }

                    Text(
                        text = stringResource(id = R.string.about_name),
                        fontSize = (24f - 4f * easedScroll).sp,
                        fontWeight = FontWeight.Bold,
                        color = MochiSettingsColors.TextPrimary,
                        letterSpacing = (-0.4f + 0.15f * easedScroll).sp,
                        modifier = Modifier.weight(1f),
                    )

                    Surface(
                        shape = CircleShape,
                        color = MochiSettingsColors.CardElevated.copy(alpha = 0.92f),
                        border = BorderStroke(0.75.dp, MochiSettingsColors.Border),
                    ) {
                        IconButton(
                            onClick = { shareKryptonApp(context = context, versionName = currentVersionName) },
                            modifier = Modifier.testTag("about_header_share_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Share,
                                contentDescription = "Share Krypton Player",
                                tint = MochiSettingsColors.TextPrimary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AboutIdentityCard(
    appName: String,
    versionName: String,
    versionCode: Int,
    isDebug: Boolean,
    abi: String,
    scrollProgress: () -> Float,
    onOpenGitHub: () -> Unit,
    onOpenTelegram: () -> Unit,
    onOpenChangelog: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    var replayNonce by remember { mutableIntStateOf(0) }
    val heroTransition = rememberInfiniteTransition(label = "kryptonHeroAmbient")
    val breatheScale by heroTransition.animateFloat(
        initialValue = 0.96f,
        targetValue = 1.04f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "emblemBreathe",
    )
    val sheenOffset by heroTransition.animateFloat(
        initialValue = -0.6f,
        targetValue = 1.6f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 4800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "heroSheenSweep",
    )
    val betaDotAlpha by heroTransition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "betaDotPulse",
    )
    val spinDegrees by animateFloatAsState(
        targetValue = replayNonce * 360f,
        animationSpec = tween(durationMillis = 520),
        label = "emblemSpin",
    )

    MochiSettingsCard(
        modifier = modifier.clip(RoundedCornerShape(26.dp)),
        containerColor = MochiSettingsColors.Card,
        borderColor = MochiSettingsColors.Border,
        cornerRadius = 26.dp,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .drawWithContent {
                    drawContent()
                    // Subtle frosted-glass diagonal sheen sweep across the hero identity surface
                    val w = size.width
                    val h = size.height
                    val x = w * sheenOffset
                    drawRect(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color.White.copy(alpha = 0.045f),
                                Color.Transparent,
                            ),
                            start = Offset(x - w * 0.35f, 0f),
                            end = Offset(x + w * 0.35f, h),
                        ),
                    )
                },
        ) {
            // Rotating Mochi v10.4.0 concentric version ring softly behind the emblem
            KryptonVersionRing(
                text = "KRYPTON $versionName",
                scrollProgress = scrollProgress,
                radius = 126.dp,
                band = 36.dp,
                ringColor = Color.White.copy(alpha = 0.045f),
                textColor = Color.White.copy(alpha = 0.18f),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 0.dp)
                    .graphicsLayer {
                        translationY = -44.dp.toPx()
                    },
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val emblemInteraction = remember { MutableInteractionSource() }
                Box(
                    modifier = Modifier
                        .mochyItemPress(emblemInteraction, pressedScale = 0.92f)
                        .size(84.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(MochiSettingsColors.Stage.copy(alpha = 0.92f))
                        .border(0.85.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(24.dp))
                        .clickable(
                            interactionSource = emblemInteraction,
                            indication = null,
                        ) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            replayNonce++
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_launcher_monochrome),
                        contentDescription = appName,
                        tint = MochiSettingsColors.TextPrimary,
                        modifier = Modifier
                            .size(56.dp)
                            .graphicsLayer {
                                scaleX = breatheScale
                                scaleY = breatheScale
                                rotationZ = spinDegrees
                            },
                    )
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = appName,
                            fontSize = 27.sp,
                            lineHeight = 31.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.7).sp,
                            color = MochiSettingsColors.TextPrimary,
                        )
                        LottieStickerImage(
                            resId = R.raw.anim_verified_badge,
                            size = 21.dp,
                            iterations = LottieConstants.IterateForever,
                            speed = 0.85f,
                            contentDescription = "Verified",
                        )
                    }

                    // Still in Beta status pill (subtle pulse dot)
                    Surface(
                        shape = CircleShape,
                        color = Color(0xFF1F222C),
                        border = BorderStroke(0.65.dp, Color.White.copy(alpha = 0.12f)),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .graphicsLayer { alpha = betaDotAlpha }
                                    .clip(CircleShape)
                                    .background(Color(0xFFF6C177)),
                            )
                            Text(
                                text = "Still in Beta",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.15.sp,
                                color = MochiSettingsColors.TextPrimary,
                            )
                        }
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    AboutMetadataBadge(text = "v$versionName")
                    if (versionCode > 0) AboutMetadataBadge(text = "#$versionCode")
                    AboutMetadataBadge(text = if (isDebug) "Debug" else "Release")
                    if (abi.isNotBlank()) AboutMetadataBadge(text = abi)
                }

                // Editorial description surface modeled after Mochi Music v10.4.0 AboutSheet
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(MochiSettingsColors.Row.copy(alpha = 0.78f))
                        .border(0.6.dp, MochiSettingsColors.BorderSubtle, RoundedCornerShape(16.dp))
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                ) {
                    Text(
                        text = "A sleek, open-source video player built for crisp playback, smooth gestures, and styled subtitles — powered by libmpv, FFmpeg & libass.",
                        fontSize = 12.8.sp,
                        lineHeight = 18.sp,
                        fontWeight = FontWeight.Medium,
                        color = MochiSettingsColors.TextSecondary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    MochyAboutChip(label = "GitHub", iconRes = R.drawable.ic_github, onClick = onOpenGitHub)
                    MochyAboutChip(label = "Telegram", iconRes = R.drawable.ic_telegram, onClick = onOpenTelegram)
                    MochyAboutChip(label = "What's New", iconRes = R.drawable.mochy_ic_replay, onClick = onOpenChangelog)
                }
            }
        }
    }
}

@Composable
private fun AboutContributorsExpandableCard(
    contributors: List<ContributorUiModel>,
    isLoading: Boolean,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onRefresh: () -> Unit,
    onOpenAllSheet: () -> Unit,
    onOpenProfile: (String) -> Unit,
) {
    val stackAvatars = remember(contributors) {
        contributors.take(5).map { it.login to it.avatarUrl }
    }
    val visibleContributors = remember(contributors) {
        contributors.take(INLINE_CONTRIBUTORS_LIMIT)
    }

    MochiSettingsCard(
        containerColor = MochiSettingsColors.Card,
        borderColor = MochiSettingsColors.Border,
        cornerRadius = 22.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (isLoading && contributors.isEmpty()) {
                MochySkeletonRow(height = 56.dp)
            } else {
                MochyAvatarStackRow(
                    avatars = stackAvatars,
                    title = "Community Contributors",
                    subtitle = if (expanded) {
                        "Live commits from GitHub · Tap to collapse"
                    } else {
                        "Tap to expand live GitHub contributors"
                    },
                    countBadge = if (contributors.isNotEmpty()) "${contributors.size}" else null,
                    trailingIcon = if (expanded) {
                        Icons.Rounded.KeyboardArrowUp
                    } else {
                        Icons.Rounded.KeyboardArrowDown
                    },
                    onClick = onToggleExpand,
                    modifier = Modifier.testTag("about_contributors_github"),
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(tween(260, easing = MochyMotion.EaseOut)) + fadeIn(),
                exit = shrinkVertically(tween(220, easing = MochyMotion.EaseInOut)) + fadeOut(),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (isLoading && visibleContributors.isEmpty()) {
                        repeat(3) { MochySkeletonRow(height = 50.dp) }
                    } else if (visibleContributors.isEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 6.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "Unable to reach GitHub right now.",
                                fontSize = 12.5.sp,
                                color = MochiSettingsColors.TextSecondary,
                            )
                            TextButton(onClick = onRefresh) {
                                Text("Retry", color = MochiSettingsColors.TextPrimary, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    } else {
                        visibleContributors.forEachIndexed { index, contributor ->
                            val rank = index + 1
                            val commitLabel = if (contributor.contributions == 1) {
                                "1 commit"
                            } else {
                                "${contributor.contributions} commits"
                            }
                            val rowInteraction = remember { MutableInteractionSource() }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier
                                    .mochyItemPress(rowInteraction, pressedScale = 0.98f)
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(MochiSettingsColors.Stage.copy(alpha = 0.72f))
                                    .border(0.6.dp, MochiSettingsColors.BorderSubtle, RoundedCornerShape(16.dp))
                                    .clickable(
                                        interactionSource = rowInteraction,
                                        indication = null,
                                        onClick = { onOpenProfile(contributor.profileUrl) },
                                    )
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                            ) {
                                MochyPersonAvatar(
                                    name = contributor.login,
                                    avatarUrl = contributor.avatarUrl,
                                    size = 38.dp,
                                    fallbackRes = if (contributor.isLeadDev) R.drawable.dev_profile else null,
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(
                                            text = "@${contributor.login}",
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MochiSettingsColors.TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false),
                                        )
                                        if (contributor.isLeadDev) {
                                            AboutMetadataBadge(text = "Lead")
                                        }
                                    }
                                    Text(
                                        text = "#$rank · $commitLabel",
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = MochiSettingsColors.TextSecondary,
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Rounded.OpenInBrowser,
                                    contentDescription = "Open GitHub profile",
                                    tint = MochiSettingsColors.TextMuted,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OutlinedButton(
                                onClick = onOpenAllSheet,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(0.75.dp, MochiSettingsColors.Border),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = MochiSettingsColors.TextPrimary,
                                ),
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(
                                    text = if (contributors.size > INLINE_CONTRIBUTORS_LIMIT) {
                                        "View All ${contributors.size} Contributors"
                                    } else {
                                        "Open Contributors Sheet"
                                    },
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MochiSettingsColors.Row,
                                border = BorderStroke(0.75.dp, MochiSettingsColors.BorderSubtle),
                            ) {
                                IconButton(
                                    onClick = onRefresh,
                                    enabled = !isLoading,
                                    modifier = Modifier.size(40.dp),
                                ) {
                                    if (isLoading) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp,
                                            color = MochiSettingsColors.AccentWhite,
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Rounded.Refresh,
                                            contentDescription = "Refresh contributors",
                                            tint = MochiSettingsColors.TextSecondary,
                                            modifier = Modifier.size(18.dp),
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
}

@Composable
private fun AboutAttributionSection(
    onOpenUrl: (String) -> Unit,
    onOpenAllCredits: () -> Unit,
    onLibrariesClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val stackAvatars = remember {
        KryptonUpstreamCredits.take(5).map { it.name to githubAvatarUrl(it.githubUser) }
    }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        AboutSectionHeader(title = "Credits & Open-Source Attribution")

        // Upstream projects card honoring Mochi v10.4.0's "We wouldn't exist without..."
        MochiSettingsCard(
            containerColor = MochiSettingsColors.Card,
            borderColor = MochiSettingsColors.Border,
            cornerRadius = 22.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                KryptonUpstreamCredits.forEach { credit ->
                    MochyCreditRowCard(
                        credit = credit,
                        onClick = { onOpenUrl(credit.url) },
                    )
                }

                MochyAvatarStackRow(
                    avatars = stackAvatars,
                    title = "View full credits & source links",
                    subtitle = "Including Mochy Music (GPL-3.0) & video engine stack",
                    onClick = onOpenAllCredits,
                    modifier = Modifier.testTag("about_ecosystem_credits"),
                )
            }
        }

        // License highlight card styled after Mochi v10.4.0 LicenseCard
        MochiSettingsCard(
            containerColor = MochiSettingsColors.Card,
            borderColor = MochiSettingsColors.Border,
            cornerRadius = 22.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MochyContributeActionRow(
                    title = "GNU General Public License v3.0",
                    subtitle = "GPL-3.0 · Krypton Player & Mochy Music UI inspiration",
                    iconRes = R.drawable.mochy_ic_license,
                    badgeColor = MochiSettingsColors.IconBadge,
                    iconTint = MochiSettingsColors.TextPrimary,
                    testTag = "about_gpl_license",
                    onClick = { onOpenUrl(KRYPTON_LICENSE_URL) },
                )

                MochyContributeActionRow(
                    title = stringResource(id = R.string.libraries),
                    subtitle = "Browse all open-source libraries & dependency licenses",
                    iconVector = Icons.Rounded.Description,
                    badgeColor = MochiSettingsColors.Stage,
                    iconTint = MochiSettingsColors.TextPrimary,
                    testTag = "about_libraries",
                    onClick = onLibrariesClick,
                )
            }
        }
    }
}

@Composable
private fun LeadDeveloperCard(
    developerName: String,
    onOpenTelegram: () -> Unit,
    onOpenGitHub: () -> Unit,
) {
    MochiSettingsCard(
        containerColor = MochiSettingsColors.Card,
        borderColor = MochiSettingsColors.Border,
        cornerRadius = 22.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                AsyncImage(
                    model = githubAvatarUrl("RoxyBasicNeedBot"),
                    placeholder = painterResource(id = R.drawable.dev_profile),
                    error = painterResource(id = R.drawable.dev_profile),
                    contentDescription = "Lead Developer Profile",
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .border(
                            width = 0.75.dp,
                            color = MochiSettingsColors.Border,
                            shape = CircleShape,
                        ),
                    contentScale = ContentScale.Crop,
                )

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = developerName,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MochiSettingsColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        LottieStickerImage(
                            resId = R.raw.anim_verified_badge,
                            size = 18.dp,
                            iterations = LottieConstants.IterateForever,
                            speed = 0.85f,
                            contentDescription = "Verified Creator",
                        )
                    }
                    Text(
                        text = "Lead Developer & Maintainer",
                        style = MaterialTheme.typography.bodySmall,
                        color = MochiSettingsColors.TextSecondary,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    AboutMetadataBadge(text = "Core Architecture & UI")
                }
            }

            HorizontalDivider(
                thickness = 0.6.dp,
                color = MochiSettingsColors.Divider,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                MochyAboutChip(
                    label = "Telegram",
                    iconRes = R.drawable.ic_telegram,
                    onClick = onOpenTelegram,
                    modifier = Modifier.weight(1f),
                )
                MochyAboutChip(
                    label = "GitHub",
                    iconRes = R.drawable.ic_github,
                    onClick = onOpenGitHub,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun MochyAboutChip(
    label: String,
    @DrawableRes iconRes: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        interactionSource = interactionSource,
        modifier = modifier
            .heightIn(min = 38.dp)
            .mochyItemPress(interactionSource, pressedScale = 0.96f),
        shape = RoundedCornerShape(12.dp),
        color = MochiSettingsColors.Row,
        border = BorderStroke(0.75.dp, MochiSettingsColors.Border),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(
                painter = painterResource(id = iconRes),
                contentDescription = null,
                tint = MochiSettingsColors.TextPrimary,
                modifier = Modifier.size(15.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
                color = MochiSettingsColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun AboutMetadataBadge(
    text: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.heightIn(min = 24.dp),
        shape = RoundedCornerShape(8.dp),
        color = MochiSettingsColors.Row,
        border = BorderStroke(0.6.dp, MochiSettingsColors.BorderSubtle),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            color = MochiSettingsColors.TextSecondary,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

@Composable
private fun AboutSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
) {
    MochiSectionLabel(
        text = title,
        modifier = modifier.fillMaxWidth(),
    )
}

private data class AboutRowItem(
    val title: String,
    val subtitle: String,
    @DrawableRes val iconRes: Int = 0,
    @RawRes val lottieRes: Int = 0,
    val iconVector: ImageVector? = null,
    val iconRotation: Float = 0f,
    val badge: String? = null,
    val highlightBadge: Boolean = false,
    val testTag: String = "",
    val onClick: () -> Unit,
)

@Composable
private fun AboutCardGroup(
    title: String,
    items: List<AboutRowItem>,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        AboutSectionHeader(title = title)
        MochiSettingsCard(
            containerColor = MochiSettingsColors.Card,
            borderColor = MochiSettingsColors.Border,
            cornerRadius = 22.dp,
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                items.forEachIndexed { index, item ->
                    val interactionSource = remember { MutableInteractionSource() }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 60.dp)
                            .mochyItemPress(interactionSource, pressedScale = 0.985f)
                            .clickable(
                                interactionSource = interactionSource,
                                indication = null,
                                onClick = item.onClick,
                            )
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                            .then(if (item.testTag.isNotBlank()) Modifier.testTag(item.testTag) else Modifier),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        val isLottieIcon = item.lottieRes != 0
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(11.dp))
                                .background(
                                    if (isLottieIcon) MochiSettingsColors.Stage else MochiSettingsColors.IconBadge,
                                )
                                .border(
                                    width = 0.65.dp,
                                    color = MochiSettingsColors.BorderSubtle,
                                    shape = RoundedCornerShape(11.dp),
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            when {
                                item.lottieRes != 0 -> LottieStickerImage(
                                    resId = item.lottieRes,
                                    size = 26.dp,
                                    iterations = LottieConstants.IterateForever,
                                    speed = 0.85f,
                                    contentDescription = null,
                                )
                                item.iconRes != 0 -> Icon(
                                    painter = painterResource(id = item.iconRes),
                                    contentDescription = null,
                                    tint = MochiSettingsColors.TextPrimary,
                                    modifier = Modifier
                                        .size(19.dp)
                                        .graphicsLayer { rotationZ = item.iconRotation },
                                )
                                item.iconVector != null -> Icon(
                                    imageVector = item.iconVector,
                                    contentDescription = null,
                                    tint = MochiSettingsColors.TextPrimary,
                                    modifier = Modifier
                                        .size(19.dp)
                                        .graphicsLayer { rotationZ = item.iconRotation },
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
                                fontWeight = FontWeight.Medium,
                                color = MochiSettingsColors.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (item.subtitle.isNotBlank()) {
                                Text(
                                    text = item.subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MochiSettingsColors.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        if (item.badge != null) {
                            Surface(
                                shape = CircleShape,
                                color = if (item.highlightBadge) MochiSettingsColors.AccentWhite else MochiSettingsColors.Row,
                                border = if (item.highlightBadge) null else BorderStroke(0.6.dp, MochiSettingsColors.BorderSubtle),
                            ) {
                                Text(
                                    text = item.badge,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (item.highlightBadge) MochiSettingsColors.Canvas else MochiSettingsColors.TextSecondary,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                )
                            }
                        }

                        Icon(
                            painter = painterResource(id = R.drawable.mochy_chevron_right),
                            contentDescription = null,
                            tint = MochiSettingsColors.TextMuted,
                            modifier = Modifier.size(18.dp),
                        )
                    }

                    if (index < items.lastIndex) {
                        HorizontalDivider(
                            modifier = Modifier.padding(start = 68.dp, end = 16.dp),
                            thickness = 0.6.dp,
                            color = MochiSettingsColors.Divider,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Compatibility helper retained for any callers referencing AboutSegmentedCard.
 */
@Composable
fun AboutSegmentedCard(
    title: String,
    subtitle: String,
    icon: ImageVector? = null,
    iconDrawableRes: Int? = null,
    iconUrl: Any? = null,
    iconRotation: Float = 0f,
    @Suppress("UNUSED_PARAMETER") accentColor: Color = MochiSettingsColors.AccentWhite,
    badge: String? = null,
    showUpdateIndicator: Boolean = false,
    @Suppress("UNUSED_PARAMETER") index: Int = 0,
    @Suppress("UNUSED_PARAMETER") count: Int = 1,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        interactionSource = interactionSource,
        modifier = modifier
            .fillMaxWidth()
            .mochyItemPress(interactionSource, pressedScale = 0.985f),
        shape = RoundedCornerShape(20.dp),
        color = MochiSettingsColors.Card,
        border = BorderStroke(0.75.dp, MochiSettingsColors.Border),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(MochiSettingsColors.IconBadge)
                    .border(0.65.dp, MochiSettingsColors.BorderSubtle, RoundedCornerShape(11.dp)),
                contentAlignment = Alignment.Center,
            ) {
                when {
                    iconUrl != null -> AsyncImage(
                        model = iconUrl,
                        contentDescription = null,
                        modifier = Modifier
                            .size(28.dp)
                            .clip(RoundedCornerShape(8.dp)),
                        contentScale = ContentScale.Crop,
                    )
                    icon != null -> Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MochiSettingsColors.TextPrimary,
                        modifier = Modifier
                            .size(19.dp)
                            .graphicsLayer { rotationZ = iconRotation },
                    )
                    iconDrawableRes != null -> Icon(
                        painter = painterResource(id = iconDrawableRes),
                        contentDescription = null,
                        tint = MochiSettingsColors.TextPrimary,
                        modifier = Modifier
                            .size(19.dp)
                            .graphicsLayer { rotationZ = iconRotation },
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = MochiSettingsColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MochiSettingsColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            if (badge != null) {
                Surface(
                    shape = CircleShape,
                    color = if (showUpdateIndicator) MochiSettingsColors.AccentWhite else MochiSettingsColors.Row,
                    border = if (showUpdateIndicator) null else BorderStroke(0.6.dp, MochiSettingsColors.BorderSubtle),
                ) {
                    Text(
                        text = badge,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (showUpdateIndicator) MochiSettingsColors.Canvas else MochiSettingsColors.TextSecondary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
            }

            Icon(
                painter = painterResource(id = R.drawable.mochy_chevron_right),
                contentDescription = null,
                tint = MochiSettingsColors.TextMuted,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun ChangelogSheetContent(
    releases: List<AppUpdateInfo>,
    commits: List<GitHubCommitInfo>,
    currentVersionName: String,
    isLoading: Boolean,
    isLoadingCommits: Boolean,
    onRefresh: () -> Unit,
    onRefreshCommits: () -> Unit,
    onUpdateClick: (AppUpdateInfo) -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    var selectedTab by remember { mutableStateOf(0) }
    val dateFormat = remember { SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()) }
    val displayDateFormat = remember { SimpleDateFormat("MMMM d, yyyy", Locale.getDefault()) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight(0.85f)
            .padding(horizontal = 20.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "Release Notes",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MochiSettingsColors.TextPrimary,
                )
                Spacer(modifier = Modifier.width(8.dp))
                AboutMetadataBadge(text = "v$currentVersionName")
            }

            IconButton(onClick = onClose) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_close),
                    contentDescription = "Close",
                    tint = MochiSettingsColors.TextSecondary,
                )
            }
        }

        // Segmented Tab Selector (Releases / Recent Commits)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(MochiSettingsColors.Card)
                .border(0.75.dp, MochiSettingsColors.Border, RoundedCornerShape(16.dp))
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (selectedTab == 0) MochiSettingsColors.AccentWhite else Color.Transparent)
                    .clickable { selectedTab = 0 }
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "Releases",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (selectedTab == 0) FontWeight.Bold else FontWeight.Medium,
                        color = if (selectedTab == 0) MochiSettingsColors.Canvas else MochiSettingsColors.TextSecondary,
                    )
                    if (releases.isNotEmpty()) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = if (selectedTab == 0) MochiSettingsColors.Canvas.copy(alpha = 0.14f) else MochiSettingsColors.Row,
                        ) {
                            Text(
                                text = "${releases.size}",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (selectedTab == 0) MochiSettingsColors.Canvas else MochiSettingsColors.TextSecondary,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (selectedTab == 1) MochiSettingsColors.AccentWhite else Color.Transparent)
                    .clickable { selectedTab = 1 }
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "Recent Commits",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (selectedTab == 1) FontWeight.Bold else FontWeight.Medium,
                        color = if (selectedTab == 1) MochiSettingsColors.Canvas else MochiSettingsColors.TextSecondary,
                    )
                    if (commits.isNotEmpty()) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = if (selectedTab == 1) MochiSettingsColors.Canvas.copy(alpha = 0.14f) else MochiSettingsColors.Row,
                        ) {
                            Text(
                                text = "${commits.size}",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (selectedTab == 1) MochiSettingsColors.Canvas else MochiSettingsColors.TextSecondary,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        if (selectedTab == 0) {
            if (isLoading && releases.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(color = MochiSettingsColors.AccentWhite)
                }
            } else if (releases.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(
                        text = "No changelog entries found.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MochiSettingsColors.TextSecondary,
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Button(
                        onClick = onRefresh,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MochiSettingsColors.AccentWhite,
                            contentColor = MochiSettingsColors.Canvas,
                        ),
                    ) {
                        Text("Retry", fontWeight = FontWeight.Bold)
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    contentPadding = PaddingValues(bottom = 24.dp),
                ) {
                    items(releases) { release ->
                        val formattedDate = remember(release.releaseDate) {
                            try {
                                if (release.releaseDate.length >= 10) {
                                    val d = dateFormat.parse(release.releaseDate.substring(0, 10))
                                    d?.let { displayDateFormat.format(it) } ?: release.releaseDate
                                } else {
                                    release.releaseDate
                                }
                            } catch (_: Exception) {
                                release.releaseDate
                            }
                        }

                        MochiSettingsCard(
                            containerColor = MochiSettingsColors.Card,
                            borderColor = MochiSettingsColors.Border,
                            cornerRadius = 20.dp,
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
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = "v${release.versionName}",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MochiSettingsColors.TextPrimary,
                                        )
                                        if (release.versionName == currentVersionName) {
                                            Spacer(modifier = Modifier.width(6.dp))
                                            AboutMetadataBadge(text = "INSTALLED")
                                        }
                                    }

                                    if (formattedDate.isNotBlank()) {
                                        Text(
                                            text = formattedDate,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MochiSettingsColors.TextSecondary,
                                        )
                                    }
                                }

                                if (release.changelog.isNotBlank()) {
                                    Spacer(modifier = Modifier.height(10.dp))
                                    CleanMarkdownText(
                                        markdown = release.changelog,
                                        accentColor = MochiSettingsColors.AccentWhite,
                                    )
                                }

                                if (release.apkAssets.isNotEmpty()) {
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        release.apkAssets.forEach { asset ->
                                            val chipLabel = when (asset.abi.lowercase()) {
                                                "arm64-v8a", "arm64" -> "ARM64"
                                                "armeabi-v7a", "armv7" -> "ARMv7"
                                                "universal" -> "Universal"
                                                else -> asset.abi.uppercase()
                                            }
                                            AboutMetadataBadge(text = chipLabel)
                                        }
                                    }
                                }

                                if (release.isUpdateAvailable) {
                                    Spacer(modifier = Modifier.height(12.dp))
                                    Button(
                                        onClick = { onUpdateClick(release) },
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(12.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = MochiSettingsColors.AccentWhite,
                                            contentColor = MochiSettingsColors.Canvas,
                                        ),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Download,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Update to v${release.versionName}", fontWeight = FontWeight.Bold)
                                    }
                                } else {
                                    Spacer(modifier = Modifier.height(8.dp))
                                    OutlinedButton(
                                        onClick = { onUpdateClick(release) },
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(0.75.dp, MochiSettingsColors.Border),
                                        colors = ButtonDefaults.outlinedButtonColors(
                                            contentColor = MochiSettingsColors.TextPrimary,
                                        ),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Download,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Download APK (v${release.versionName})")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            if (isLoadingCommits && commits.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(color = MochiSettingsColors.AccentWhite)
                }
            } else if (commits.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(
                        text = "No recent commits found.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MochiSettingsColors.TextSecondary,
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Button(
                        onClick = onRefreshCommits,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MochiSettingsColors.AccentWhite,
                            contentColor = MochiSettingsColors.Canvas,
                        ),
                    ) {
                        Text("Retry", fontWeight = FontWeight.Bold)
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 24.dp),
                ) {
                    items(commits) { commit ->
                        val formattedDate = remember(commit.date) {
                            try {
                                if (commit.date.length >= 10) {
                                    val d = dateFormat.parse(commit.date.substring(0, 10))
                                    d?.let { displayDateFormat.format(it) } ?: commit.date
                                } else {
                                    commit.date
                                }
                            } catch (_: Exception) {
                                commit.date
                            }
                        }

                        MochiSettingsCard(
                            containerColor = MochiSettingsColors.Card,
                            borderColor = MochiSettingsColors.Border,
                            cornerRadius = 16.dp,
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.weight(1f, fill = false),
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = MochiSettingsColors.Row,
                                            border = BorderStroke(0.6.dp, MochiSettingsColors.BorderSubtle),
                                        ) {
                                            Text(
                                                text = commit.shortSha,
                                                style = MaterialTheme.typography.labelMedium,
                                                fontFamily = FontFamily.Monospace,
                                                fontWeight = FontWeight.Bold,
                                                color = MochiSettingsColors.TextPrimary,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = commit.authorName,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MochiSettingsColors.TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }

                                    if (formattedDate.isNotBlank()) {
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = formattedDate,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MochiSettingsColors.TextSecondary,
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(8.dp))

                                Text(
                                    text = commit.message,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MochiSettingsColors.TextPrimary,
                                )

                                Spacer(modifier = Modifier.height(8.dp))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End,
                                ) {
                                    TextButton(
                                        onClick = {
                                            if (commit.commitUrl.isNotBlank()) {
                                                uriHandler.openUriOrToast(commit.commitUrl, context)
                                            }
                                        },
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.OpenInBrowser,
                                            contentDescription = null,
                                            tint = MochiSettingsColors.TextPrimary,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("View on GitHub", color = MochiSettingsColors.TextPrimary)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AboutContributorsSheetContent(
    contributors: List<ContributorUiModel>,
    isLoading: Boolean,
    onRefresh: () -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    var selectedLogin by rememberSaveable { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight(0.85f)
            .navigationBarsPadding()
            .padding(horizontal = 20.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MochiSettingsColors.Stage,
                    border = BorderStroke(0.75.dp, MochiSettingsColors.Border),
                    modifier = Modifier.size(40.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        LottieStickerImage(
                            resId = R.raw.github,
                            size = 26.dp,
                            iterations = LottieConstants.IterateForever,
                            speed = 0.85f,
                            contentDescription = null,
                        )
                    }
                }
                Column {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "Community Contributors",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MochiSettingsColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (contributors.isNotEmpty()) {
                            AboutMetadataBadge(text = "${contributors.size}")
                        }
                    }
                    Text(
                        text = "RoxyBasicNeedBot/Krypton-Player",
                        style = MaterialTheme.typography.bodySmall,
                        color = MochiSettingsColors.TextSecondary,
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onRefresh,
                    enabled = !isLoading,
                    modifier = Modifier.testTag("about_contributors_refresh"),
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MochiSettingsColors.AccentWhite,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Refresh contributors",
                            tint = MochiSettingsColors.TextSecondary,
                        )
                    }
                }
                IconButton(onClick = onClose) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_close),
                        contentDescription = "Close",
                        tint = MochiSettingsColors.TextSecondary,
                    )
                }
            }
        }

        HorizontalDivider(
            thickness = 0.6.dp,
            color = MochiSettingsColors.Divider,
        )

        Spacer(modifier = Modifier.height(12.dp))

        if (isLoading && contributors.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                CircularProgressIndicator(color = MochiSettingsColors.AccentWhite)
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "Fetching contributors from GitHub…",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MochiSettingsColors.TextSecondary,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                itemsIndexed(
                    items = contributors,
                    key = { _, contributor -> contributor.login },
                ) { index, contributor ->
                    val rank = index + 1
                    val isSelected = selectedLogin == contributor.login
                    val commitLabel = if (contributor.contributions == 1) {
                        "1 commit"
                    } else {
                        "${contributor.contributions} commits"
                    }

                    Surface(
                        onClick = {
                            selectedLogin = if (isSelected) null else contributor.login
                        },
                        shape = RoundedCornerShape(18.dp),
                        color = if (isSelected) MochiSettingsColors.CardElevated else MochiSettingsColors.Card,
                        border = BorderStroke(
                            width = 0.75.dp,
                            color = if (isSelected) Color(0xFF3E4250) else MochiSettingsColors.Border,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("about_contributor_${contributor.login}"),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                AboutContributorAvatar(contributor = contributor)

                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(
                                            text = "@${contributor.login}",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MochiSettingsColors.TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false),
                                        )
                                        if (contributor.isLeadDev) {
                                            AboutMetadataBadge(text = "Lead")
                                        }
                                    }
                                    AboutMetadataBadge(text = "#$rank · $commitLabel")
                                }

                                Icon(
                                    imageVector = if (isSelected) {
                                        Icons.Rounded.KeyboardArrowUp
                                    } else {
                                        Icons.Rounded.KeyboardArrowDown
                                    },
                                    contentDescription = if (isSelected) "Collapse details" else "Expand details",
                                    tint = MochiSettingsColors.TextSecondary,
                                    modifier = Modifier.size(20.dp),
                                )
                            }

                            AnimatedVisibility(
                                visible = isSelected,
                                enter = expandVertically() + fadeIn(),
                                exit = shrinkVertically() + fadeOut(),
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    HorizontalDivider(
                                        thickness = 0.6.dp,
                                        color = MochiSettingsColors.Divider,
                                    )
                                    Text(
                                        text = if (contributor.isLeadDev) {
                                            "Lead Developer & Maintainer — Ranked #$rank on RoxyBasicNeedBot/Krypton-Player with $commitLabel."
                                        } else {
                                            "Community Contributor — Ranked #$rank on RoxyBasicNeedBot/Krypton-Player with $commitLabel."
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MochiSettingsColors.TextSecondary,
                                    )
                                    OutlinedButton(
                                        onClick = {
                                            uriHandler.openUriOrToast(contributor.profileUrl, context)
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(0.75.dp, MochiSettingsColors.Border),
                                        colors = ButtonDefaults.outlinedButtonColors(
                                            contentColor = MochiSettingsColors.TextPrimary,
                                        ),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.OpenInBrowser,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Open GitHub Profile")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AboutContributorAvatar(contributor: ContributorUiModel) {
    val initial = contributor.login.firstOrNull()?.uppercaseChar()?.toString() ?: "?"
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(MochiSettingsColors.IconBadge)
            .border(0.75.dp, MochiSettingsColors.Border, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = initial,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = MochiSettingsColors.TextSecondary,
        )
        AsyncImage(
            model = contributor.avatarUrl,
            placeholder = if (contributor.isLeadDev) painterResource(id = R.drawable.dev_profile) else null,
            error = if (contributor.isLeadDev) painterResource(id = R.drawable.dev_profile) else null,
            contentDescription = "@${contributor.login}",
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
        )
    }
}

internal fun UriHandler.openUriOrToast(uri: String, context: Context) {
    try {
        openUri(uri = uri)
    } catch (_: Exception) {
        Toast.makeText(context, context.getString(R.string.error_opening_link), Toast.LENGTH_SHORT).show()
    }
}

@DayNightPreview
@Composable
private fun AboutSegmentedCardPreview() {
    KryptonPlayerTheme {
        AboutSegmentedCard(
            title = "Source Code",
            subtitle = "GitHub Repository",
            onClick = {},
        )
    }
}
