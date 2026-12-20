// Ported & adapted from Mochy Music v10.4.0 (5812043e), GPL-3.0:
// https://github.com/realidkroo/Mochy-Music
// Full Krypton Player branding, content, stats, community links & attribution preserved.
package dev.roxy.kryptonplayer.settings.composables

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.widget.ImageView
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddAPhoto
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil3.compose.AsyncImage
import com.airbnb.lottie.compose.LottieConstants
import dev.roxy.kryptonplayer.core.data.update.AppUpdateInfo
import dev.roxy.kryptonplayer.core.data.update.UpdateState
import dev.roxy.kryptonplayer.core.ui.R
import dev.roxy.kryptonplayer.core.ui.components.AnimatedStickerImage
import dev.roxy.kryptonplayer.core.ui.components.CancelButton
import dev.roxy.kryptonplayer.core.ui.components.DoneButton
import dev.roxy.kryptonplayer.core.ui.components.LottieStickerImage
import dev.roxy.kryptonplayer.core.ui.components.MochiSettingsColors
import dev.roxy.kryptonplayer.core.ui.components.MochyBottomBlurScrim
import dev.roxy.kryptonplayer.core.ui.components.MochyNavigationDock
import dev.roxy.kryptonplayer.core.ui.components.MochyPromptButton
import dev.roxy.kryptonplayer.core.ui.components.MochyPromptButtonState
import dev.roxy.kryptonplayer.core.ui.components.MochyScrollBlurHeader
import dev.roxy.kryptonplayer.core.ui.components.NetworkStreamLaunchAnchor
import dev.roxy.kryptonplayer.core.ui.components.NextDialog
import dev.roxy.kryptonplayer.core.ui.components.RoundedHighlight
import dev.roxy.kryptonplayer.core.ui.components.SettingsGridTransition
import dev.roxy.kryptonplayer.core.ui.components.containerTransformSource
import dev.roxy.kryptonplayer.core.ui.components.localContainerTransformSource
import dev.roxy.kryptonplayer.core.ui.components.mochyItemPress
import dev.roxy.kryptonplayer.core.ui.components.toPromptButtonState
import dev.roxy.kryptonplayer.core.ui.designsystem.NextIcons
import dev.roxy.kryptonplayer.core.ui.liquidglass.layerBackdrop
import dev.roxy.kryptonplayer.core.ui.liquidglass.rememberBackdrop
import dev.roxy.kryptonplayer.feature.settings.R as SettingsR
import dev.roxy.kryptonplayer.settings.HubUserStatsSummary
import dev.roxy.kryptonplayer.settings.Setting
import dev.roxy.kryptonplayer.settings.contributors.ContributorUiModel
import dev.roxy.kryptonplayer.settings.contributors.GitHubContributorsRepository
import dev.roxy.kryptonplayer.settings.navigation.aboutPreferencesNavigationRoute
import dev.roxy.kryptonplayer.settings.navigation.appearancePreferencesNavigationRoute
import dev.roxy.kryptonplayer.settings.navigation.audioPreferencesNavigationRoute
import dev.roxy.kryptonplayer.settings.navigation.discordPreferencesNavigationRoute
import dev.roxy.kryptonplayer.settings.navigation.statsPreferencesNavigationRoute
import dev.roxy.kryptonplayer.settings.navigation.storagePreferencesNavigationRoute
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

private const val HubIdCardAspect = 1.89f
private const val HubCardTopDp = 30f
private val HubSheetCornerDp = 32.dp
private val HubCardCornerDp = 22.dp
private val HubPageCardShape = RoundedCornerShape(HubCardCornerDp)
private val HubTopBarLogoTop = 20.dp
private const val HubMarqueePeriodNanos = 5_200_000_000f

private const val KRYPTON_GITHUB_ISSUES_URL = "https://github.com/RoxyBasicNeedBot/Krypton-Player/issues"
private const val MOCHY_REPO_URL = "https://github.com/realidkroo/Mochy-Music"

private val HubGreetings = listOf(
    "Hello again",
    "Welcome back",
    "Good to see you",
    "Hey",
)

private enum class HubHeaderStage { Collapsed, Pulling, Expanding, Expanded }

/**
 * Mochi Music v10.4.0 (`5812043e`, GPL-3.0) faithful 4th-nav Hub adapted 100% for Krypton Player:
 * - Pinned `#0A0A0A` dot-grid header with scrolling giant `"KRYPTON"` wordmark column
 * - Interactive 3D-tilt Cinema Profile ID card with wavy scalloped marquee strip & pull-to-flip Pass back
 * - Curved `#000000` sheet sliding over the header with collapsing frosted GPU blur top bar + greeting morph
 * - App Settings banner (with bottom-anchored character animation), Quick Actions, Watching Stats odometer strip,
 *   Mochi Version card (unbounded major-version watermark + green spring Update pill + MochyPromptButton),
 *   Developer & Contributors fan-out avatar card, Support/Contribute & Dump Log geometric accent tiles,
 *   Discord RPC banner, Quick Preferences 2x2 tiles, Community & Credits star card, and GPL-3.0 attribution.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MochyHubContent(
    appName: String,
    appVersion: String,
    primaryAbi: String,
    developerName: String,
    userStats: HubUserStatsSummary,
    updateState: UpdateState,
    pendingUpdateInfo: AppUpdateInfo?,
    onOpenAllSettings: () -> Unit,
    onSettingClick: (Setting) -> Unit,
    onUpdateAction: () -> Unit,
    onOpenLocalVideo: () -> Unit,
    onOpenNetworkStream: () -> Unit,
    onOpenTelegram: () -> Unit,
    onOpenGitHub: () -> Unit,
    onNavigateToHome: () -> Unit,
    onNavigateToExplore: () -> Unit,
    onSearchClick: () -> Unit,
    onOpenDumpLog: () -> Unit = {},
    hubVisibilityScope: AnimatedVisibilityScope? = null,
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val scrollState = rememberScrollState()
    val backdrop = rememberBackdrop(MochyV10Tokens.Canvas)
    var netStreamCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }

    val profilePrefs = remember {
        context.getSharedPreferences("krypton_profile_prefs", Context.MODE_PRIVATE)
    }
    var profilePicUri by remember { mutableStateOf(profilePrefs.getString("profile_pic_uri", null)) }
    var currentUsername by remember {
        mutableStateOf(profilePrefs.getString("username", null)?.takeIf { it.isNotBlank() } ?: "Roxy")
    }
    var cardNumber by remember {
        val stored = profilePrefs.getString("hub_card_number", null)
        mutableStateOf(
            if (!stored.isNullOrBlank()) {
                stored
            } else {
                val generated = (10_000_000_000L + Random.nextLong(89_999_999_999L)).toString()
                profilePrefs.edit().putString("hub_card_number", generated).apply()
                generated
            },
        )
    }
    val greetingPrefix = remember { HubGreetings.random() }

    DisposableEffect(profilePrefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
            when (key) {
                "profile_pic_uri" -> profilePicUri = prefs.getString("profile_pic_uri", null)
                "username" -> currentUsername = prefs.getString("username", null)?.takeIf { it.isNotBlank() } ?: "Roxy"
                "hub_card_number" -> {
                    prefs.getString("hub_card_number", null)?.takeIf { it.isNotBlank() }?.let { cardNumber = it }
                }
            }
        }
        profilePrefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose {
            profilePrefs.unregisterOnSharedPreferenceChangeListener(listener)
        }
    }

    var showEditProfileDialog by rememberSaveable { mutableStateOf(false) }
    var showContributorsSheet by rememberSaveable { mutableStateOf(false) }
    var showSupportSheet by rememberSaveable { mutableStateOf(false) }
    var contributors by remember { mutableStateOf(GitHubContributorsRepository.getCachedContributors()) }
    var isLoadingContributors by remember { mutableStateOf(contributors.isEmpty()) }

    LaunchedEffect(Unit) {
        if (contributors.isEmpty()) isLoadingContributors = true
        contributors = GitHubContributorsRepository.fetchContributors(forceRefresh = false)
        isLoadingContributors = false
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
                            FileOutputStream(destFile).use { output ->
                                input.copyTo(output)
                            }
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
        HubEditProfileDialog(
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

    if (showContributorsSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showContributorsSheet = false },
            sheetState = sheetState,
            containerColor = MochyV10Tokens.Canvas,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        ) {
            HubContributorsBottomSheetContent(
                developerName = developerName,
                contributors = contributors,
                isLoadingContributors = isLoadingContributors,
                onRefreshContributors = {
                    scope.launch {
                        isLoadingContributors = true
                        contributors = GitHubContributorsRepository.fetchContributors(forceRefresh = true)
                        isLoadingContributors = false
                    }
                },
                onOpenAbout = {
                    showContributorsSheet = false
                    SettingsGridTransition.clearPending()
                    onSettingClick(Setting.ABOUT)
                },
                onClose = { showContributorsSheet = false },
            )
        }
    }

    if (showSupportSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showSupportSheet = false },
            sheetState = sheetState,
            containerColor = Color(0xFF0E0E11),
            shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
        ) {
            HubSupportBottomSheetContent(
                appName = appName,
                appVersion = appVersion,
                onStarGitHub = {
                    showSupportSheet = false
                    onOpenGitHub()
                },
                onOpenIssues = {
                    showSupportSheet = false
                    openHubUrlSafely(uriHandler, KRYPTON_GITHUB_ISSUES_URL, context)
                },
                onOpenTelegram = {
                    showSupportSheet = false
                    onOpenTelegram()
                },
                onOpenDiscord = {
                    showSupportSheet = false
                    SettingsGridTransition.clearPending()
                    onSettingClick(Setting.DISCORD)
                },
                onOpenDumpLog = {
                    showSupportSheet = false
                    onOpenDumpLog()
                },
                onOpenAbout = {
                    showSupportSheet = false
                    SettingsGridTransition.clearPending()
                    onSettingClick(Setting.ABOUT)
                },
                onOpenMochyRepo = {
                    openHubUrlSafely(uriHandler, MOCHY_REPO_URL, context)
                },
                onClose = { showSupportSheet = false },
            )
        }
    }

    // ---- Mochi v10.4.0 pull-down & flip header choreography ------------------------------------
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val topPx = with(density) { statusBarTop.toPx() }
    val sheetCornerPx = with(density) { HubSheetCornerDp.toPx() }

    var headerStage by remember { mutableStateOf(HubHeaderStage.Collapsed) }
    var expand by remember { mutableFloatStateOf(0f) }
    var expandJob by remember { mutableStateOf<Job?>(null) }
    var pullPx by remember { mutableFloatStateOf(0f) }
    var downInHeader by remember { mutableStateOf(false) }

    val flip = remember { Animatable(0f) }
    val tiltX = remember { Animatable(0f) }
    val tiltY = remember { Animatable(0f) }
    var tiltTarget by remember { mutableStateOf(Offset.Zero) }
    val cardPress = remember { MutableInteractionSource() }
    val cardPressed by cardPress.collectIsPressedAsState()
    var headerCovered by remember { mutableStateOf(false) }

    // Single frame clock for scrolling giant wordmark & subtle ID card breathing sway;
    // pauses automatically when leaving or backgrounding the screen.
    var isHubResumed by remember { mutableStateOf(true) }
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
        isHubResumed = true
    }
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_PAUSE) {
        isHubResumed = false
    }
    val v10Time = rememberMochyV10Time(
        running = isHubResumed,
        held = { headerCovered && headerStage == HubHeaderStage.Collapsed },
    )
    val wordmarkMeasurer = rememberTextMeasurer()

    // 0 = pull chevron, 1 = blur-morph caption hint ("tap to flip · pull down")
    val hintWords = remember { Animatable(0f) }
    LaunchedEffect(headerStage) {
        if (headerStage != HubHeaderStage.Collapsed) {
            hintWords.animateTo(0f, tween(240, easing = FastOutSlowInEasing))
            return@LaunchedEffect
        }
        while (true) {
            delay(3600L)
            snapshotFlow { !headerCovered && headerStage == HubHeaderStage.Collapsed }.first { it }
            hintWords.animateTo(1f, spring(dampingRatio = 0.92f, stiffness = 280f))
            delay(2400L)
            hintWords.animateTo(0f, spring(dampingRatio = 0.92f, stiffness = 280f))
        }
    }

    // Weighty spring finger-tilt settle
    LaunchedEffect(Unit) {
        snapshotFlow { tiltTarget }.collect { target ->
            val isSettling = target == Offset.Zero
            val spec = if (isSettling) {
                spring<Float>(dampingRatio = 0.44f, stiffness = Spring.StiffnessLow)
            } else {
                spring(stiffness = Spring.StiffnessMediumLow)
            }
            launch { tiltX.animateTo(target.y, spec) }
            launch { tiltY.animateTo(target.x, spec) }
        }
    }

    fun animateExpand(target: Float, initialVelocity: Float = 0f) {
        expandJob?.cancel()
        val from = expand
        expandJob = scope.launch {
            animate(
                initialValue = from,
                targetValue = target,
                initialVelocity = initialVelocity,
                animationSpec = spring(
                    dampingRatio = 0.88f,
                    stiffness = 260f,
                    visibilityThreshold = 0.0005f,
                ),
            ) { v, _ -> expand = v }
        }
    }

    fun collapseHeader(initialVelocity: Float = 0f) {
        headerStage = HubHeaderStage.Collapsed
        pullPx = 0f
        animateExpand(0f, initialVelocity)
        scope.launch {
            flip.animateTo(
                targetValue = 0f,
                animationSpec = spring(
                    dampingRatio = 0.86f,
                    stiffness = 260f,
                    visibilityThreshold = 0.0005f,
                ),
            )
        }
    }

    fun expandHeaderAndFlip(initialVelocity: Float = 0f) {
        headerStage = HubHeaderStage.Expanding
        pullPx = 0f
        tiltTarget = Offset.Zero
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        animateExpand(1f, initialVelocity)
        scope.launch {
            delay(90L)
            flip.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = 0.80f,
                    stiffness = 230f,
                    visibilityThreshold = 0.0005f,
                ),
            )
            headerStage = HubHeaderStage.Expanded
        }
    }

    BackHandler(enabled = headerStage != HubHeaderStage.Collapsed) {
        collapseHeader()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MochyV10Tokens.Canvas),
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(MochyV10Tokens.Canvas)
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        downInHeader = false
                    }
                },
        ) {
            val viewportH = constraints.maxHeight.toFloat().coerceAtLeast(1f)
            val horizontalInsetPx = with(density) { 20.dp.toPx() }
            val maxCardWPx = with(density) { 380.dp.toPx() }
            val cardW = minOf(constraints.maxWidth - 2f * horizontalInsetPx, maxCardWPx).coerceAtLeast(160f)
            val cardH = cardW / HubIdCardAspect
            val collapsedH = topPx + with(density) { HubCardTopDp.dp.toPx() } + cardH + with(density) { 58.dp.toPx() }
            val cardTopCollapsed = topPx + with(density) { HubCardTopDp.dp.toPx() }
            val cardTopExpanded = (viewportH * 0.44f - cardH / 2f).coerceAtLeast(topPx + with(density) { 24.dp.toPx() })
            val pullRange = (viewportH - collapsedH).coerceAtLeast(with(density) { 220.dp.toPx() })
            val headerCoverRange = (collapsedH - topPx - with(density) { 64.dp.toPx() }).coerceAtLeast(with(density) { 120.dp.toPx() })

            val collapseProgress by remember(headerCoverRange) {
                derivedStateOf {
                    ((scrollState.value - headerCoverRange * 0.36f) / (headerCoverRange * 0.64f))
                        .coerceIn(0f, 1f)
                }
            }
            val headerFullyCovered by remember(collapsedH, sheetCornerPx) {
                derivedStateOf {
                    expand == 0f && scrollState.value.toFloat() > collapsedH + sheetCornerPx
                }
            }
            LaunchedEffect(headerFullyCovered) {
                headerCovered = headerFullyCovered
            }

            val pullConnection = remember(pullRange) {
                object : NestedScrollConnection {
                    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                        if (headerStage != HubHeaderStage.Pulling || available.y >= 0f) return Offset.Zero
                        val before = pullPx
                        pullPx = (pullPx + available.y).coerceAtLeast(0f)
                        expand = (pullPx * 0.62f / pullRange).coerceIn(0f, 0.85f)
                        if (pullPx == 0f) headerStage = HubHeaderStage.Collapsed
                        return Offset(0f, pullPx - before)
                    }

                    override fun onPostScroll(
                        consumed: Offset,
                        available: Offset,
                        source: NestedScrollSource,
                    ): Offset {
                        val canPull = headerStage == HubHeaderStage.Collapsed || headerStage == HubHeaderStage.Pulling
                        if (!canPull || !downInHeader || source != NestedScrollSource.UserInput || available.y <= 0f) {
                            return Offset.Zero
                        }
                        headerStage = HubHeaderStage.Pulling
                        pullPx += available.y
                        expand = (pullPx * 0.62f / pullRange).coerceIn(0f, 0.85f)
                        return Offset(0f, available.y)
                    }

                    override suspend fun onPreFling(available: Velocity): Velocity {
                        if (headerStage != HubHeaderStage.Pulling) return Velocity.Zero
                        val vel = (available.y * 0.62f / pullRange).coerceIn(-6f, 6f)
                        if (expand > 0.16f || available.y > 1400f) {
                            expandHeaderAndFlip(vel)
                        } else {
                            collapseHeader(vel)
                        }
                        return available
                    }
                }
            }

            // Real GPU backdrop source layer for top frosted scroll header & bottom floating dock
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .layerBackdrop(backdrop)
                    .background(MochyV10Tokens.Canvas),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .nestedScroll(pullConnection)
                        .verticalScroll(
                            state = scrollState,
                            enabled = headerStage == HubHeaderStage.Collapsed || headerStage == HubHeaderStage.Pulling,
                        ),
                ) {
                    // ---- 1. Pinned Mochi v10.4.0 Dot-Grid + Giant Wordmark ID Card Header ----
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .layout { measurable, constraints ->
                                val baseH = collapsedH + sheetCornerPx
                                val h = mochyLerpF(baseH, viewportH, expand).roundToInt().coerceAtLeast(1)
                                val placeable = measurable.measure(
                                    constraints.copy(minHeight = h, maxHeight = h),
                                )
                                layout(constraints.maxWidth, h) {
                                    placeable.place(0, 0)
                                }
                            }
                            .graphicsLayer {
                                translationY = scrollState.value.toFloat() * (1f - expand)
                                alpha = if (headerFullyCovered) 0f else 1f
                            }
                            .pointerInput(Unit) {
                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                                    downInHeader = true
                                    var acc = Offset.Zero
                                    while (true) {
                                        val event = awaitPointerEvent(PointerEventPass.Initial)
                                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                        if (!change.pressed) break
                                        if (headerStage == HubHeaderStage.Collapsed || headerStage == HubHeaderStage.Pulling) {
                                            acc += change.positionChange()
                                            tiltTarget = Offset(
                                                x = (acc.x * 0.08f).coerceIn(-22f, 22f),
                                                y = (-acc.y * 0.06f).coerceIn(-16f, 16f),
                                            )
                                        }
                                    }
                                    tiltTarget = Offset.Zero
                                }
                            }
                            .pointerInput(headerStage) {
                                if (headerStage != HubHeaderStage.Expanded) return@pointerInput
                                var dy = 0f
                                detectVerticalDragGestures(
                                    onDragEnd = {
                                        if (dy < -with(density) { 56.dp.toPx() }) {
                                            collapseHeader()
                                        } else {
                                            animateExpand(1f)
                                        }
                                        dy = 0f
                                    },
                                    onDragCancel = { animateExpand(1f) },
                                ) { change, amount ->
                                    change.consume()
                                    dy += amount
                                    expand = (1f + dy.coerceAtMost(0f) / pullRange * 0.8f).coerceIn(0.45f, 1f)
                                }
                            }
                            .clipToBounds()
                            .drawBehind {
                                drawRect(
                                    color = lerp(MochyV10Tokens.HeaderSurfaceDark, Color(0xFF0E1016), expand),
                                )
                            }
                            .mochyGiantWordmarkColumn(
                                word = "KRYPTON",
                                time = v10Time,
                                measurer = wordmarkMeasurer,
                                color = {
                                    lerp(MochyV10Tokens.HeaderSurfaceText, Color(0xFF1A1D26), expand)
                                },
                                centerXFraction = 0.86f,
                                fontSizeDp = 172.dp,
                                speedDpPerSec = 22.dp,
                            )
                            .mochyDotGrid(
                                color = {
                                    lerp(MochyV10Tokens.HeaderSurfaceDots, Color(0xFF232630), expand)
                                },
                            ),
                    ) {
                        val showBack by remember { derivedStateOf { flip.value >= 0.5f } }
                        val cardPressScale by animateFloatAsState(
                            targetValue = if (cardPressed && headerStage == HubHeaderStage.Collapsed) 0.968f else 1f,
                            animationSpec = spring(dampingRatio = 0.72f, stiffness = 500f),
                            label = "hub_id_card_press",
                        )

                        // Floating 3D-tilted Cinema Profile ID Card
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .widthIn(max = 420.dp)
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp)
                                .aspectRatio(HubIdCardAspect)
                                .offset {
                                    IntOffset(
                                        x = 0,
                                        y = mochyLerpF(cardTopCollapsed, cardTopExpanded, expand).roundToInt(),
                                    )
                                }
                                .graphicsLayer {
                                    val live = headerStage == HubHeaderStage.Collapsed || headerStage == HubHeaderStage.Pulling
                                    val sway = if (live && !headerCovered) 1f else 0f
                                    val t = v10Time.sway
                                    val leanY = flip.value * 180f + tiltY.value + sway * sin(t * 0.9f) * 2.2f
                                    val leanX = tiltX.value + sway * cos(t * 0.7f) * 1.4f -
                                        (if (headerStage == HubHeaderStage.Pulling) expand * 12f else 0f)
                                    rotationX = leanX
                                    rotationY = leanY
                                    val cover = (scrollState.value / collapsedH.coerceAtLeast(1f)).coerceIn(0f, 1f) * (1f - expand)
                                    val depthScale = 1f - cover * 0.05f
                                    scaleX = cardPressScale * depthScale
                                    scaleY = cardPressScale * depthScale
                                    cameraDistance = 14f * this.density
                                    alpha = 1f - cover * 0.42f
                                }
                                .clickable(
                                    interactionSource = cardPress,
                                    indication = remember { RoundedHighlight(cornerRadius = HubCardCornerDp) },
                                ) {
                                    haptics.performHapticFeedback(HapticFeedbackType.KeyboardTap)
                                    if (headerStage == HubHeaderStage.Expanded) {
                                        collapseHeader()
                                    } else if (headerStage == HubHeaderStage.Collapsed) {
                                        showEditProfileDialog = true
                                    }
                                }
                                .testTag("mochy_hub_identity_card"),
                        ) {
                            if (!showBack) {
                                KryptonProfileIdCardFront(
                                    appName = appName,
                                    appVersion = appVersion,
                                    primaryAbi = primaryAbi,
                                    username = currentUsername,
                                    profilePicUri = profilePicUri,
                                    cardNumber = cardNumber,
                                    onAvatarClick = {
                                        photoPickerLauncher.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                        )
                                    },
                                    onEditClick = { showEditProfileDialog = true },
                                    marqueeRunning = { !headerCovered },
                                    pressed = { cardPressed && headerStage == HubHeaderStage.Collapsed },
                                )
                            } else {
                                KryptonProfileIdCardBack(
                                    appName = appName,
                                    appVersion = appVersion,
                                    cardNumber = cardNumber,
                                    userStats = userStats,
                                    marqueeRunning = { !headerCovered },
                                    modifier = Modifier.graphicsLayer { rotationY = 180f },
                                )
                            }
                        }

                        // Pull chevron / blur-morphing hint below the ID card
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .offset {
                                    IntOffset(
                                        x = 0,
                                        y = (cardTopCollapsed + cardH + 13.dp.toPx()).roundToInt(),
                                    )
                                }
                                .height(30.dp)
                                .clip(CircleShape)
                                .clickable {
                                    if (headerStage == HubHeaderStage.Collapsed) {
                                        expandHeaderAndFlip()
                                    } else {
                                        collapseHeader()
                                    }
                                }
                                .padding(horizontal = 12.dp)
                                .graphicsLayer {
                                    val cover = (scrollState.value / collapsedH.coerceAtLeast(1f)).coerceIn(0f, 1f)
                                    alpha = (1f - expand * 4f).coerceIn(0f, 1f) * (1f - cover * 3f).coerceIn(0f, 1f)
                                    translationY = ((sin(v10Time.sway * 2.4f) + 1f) / 2f) * 3.5.dp.toPx()
                                },
                        ) {
                            Icon(
                                painter = painterResource(id = SettingsR.drawable.mochy10_expand_more),
                                contentDescription = "Pull down to flip pass",
                                tint = Color.White.copy(alpha = 0.40f),
                                modifier = Modifier
                                    .size(26.dp)
                                    .graphicsLayer {
                                        val w = hintWords.value
                                        alpha = 1f - w
                                        scaleX = 1f - 0.3f * w
                                        scaleY = 1f - 0.3f * w
                                        renderEffect = createMochy10ElementBlur(w * 12f)
                                    },
                            )
                            Text(
                                text = "pull down · cinema pass",
                                style = TextStyle(
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.5.sp,
                                    letterSpacing = 0.4.sp,
                                    color = Color.White.copy(alpha = 0.62f),
                                ),
                                maxLines = 1,
                                modifier = Modifier.graphicsLayer {
                                    val w = hintWords.value
                                    alpha = w
                                    scaleX = 0.86f + 0.14f * w
                                    scaleY = 0.86f + 0.14f * w
                                    renderEffect = createMochy10ElementBlur((1f - w) * 12f)
                                },
                            )
                        }

                        // Expanded pass actions underneath the flipped back card
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .fillMaxWidth()
                                .widthIn(max = 380.dp)
                                .offset {
                                    IntOffset(
                                        x = 0,
                                        y = (cardTopExpanded + cardH + 28.dp.toPx()).roundToInt(),
                                    )
                                }
                                .padding(horizontal = 28.dp)
                                .graphicsLayer {
                                    alpha = ((expand - 0.72f) / 0.28f).coerceIn(0f, 1f)
                                    translationY = (1f - expand) * 32.dp.toPx()
                                },
                        ) {
                            Text(
                                text = "Krypton Cinema Pass",
                                style = TextStyle(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 20.sp,
                                    letterSpacing = (-0.5).sp,
                                    color = Color.White,
                                ),
                                textAlign = TextAlign.Center,
                            )
                            Text(
                                text = "${formatWatchTimeShort(userStats.totalWatchTimeMs)} watched · ${userStats.watchedVideosCount} played · ${userStats.totalVideosInLibrary} in library",
                                style = TextStyle(
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 12.sp,
                                    color = Color.White.copy(alpha = 0.66f),
                                ),
                                textAlign = TextAlign.Center,
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Surface(
                                    onClick = {
                                        collapseHeader()
                                        SettingsGridTransition.clearPending()
                                        onSettingClick(Setting.STATS)
                                    },
                                    shape = CircleShape,
                                    color = Color.White,
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Icon(
                                            painter = painterResource(id = SettingsR.drawable.mochy10_stats),
                                            contentDescription = null,
                                            tint = Color.Black,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Text(
                                            text = "Watching Stats",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp,
                                            color = Color.Black,
                                        )
                                    }
                                }
                                Surface(
                                    onClick = { collapseHeader() },
                                    shape = CircleShape,
                                    color = Color(0xFF1E2027),
                                    border = BorderStroke(0.75.dp, MochyV10Tokens.Border),
                                ) {
                                    Text(
                                        text = "Close",
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.sp,
                                        color = Color.White,
                                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                                    )
                                }
                            }
                            Text(
                                text = "swipe up or tap close",
                                style = TextStyle(
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    color = Color.White.copy(alpha = 0.36f),
                                ),
                            )
                        }
                    }

                    // ---- 2. Curved Pure-Black Sheet Sliding Smoothly Over Header ----
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .zIndex(if (headerStage == HubHeaderStage.Collapsed) 1f else 0f)
                            .layout { measurable, constraints ->
                                val placeable = measurable.measure(constraints)
                                val overlap = (sheetCornerPx * (1f - expand)).roundToInt().coerceIn(0, placeable.height)
                                layout(placeable.width, (placeable.height - overlap).coerceAtLeast(0)) {
                                    placeable.place(0, -overlap)
                                }
                            },
                        contentAlignment = Alignment.TopCenter,
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(topStart = HubSheetCornerDp, topEnd = HubSheetCornerDp))
                                .background(MochyV10Tokens.Canvas)
                                .graphicsLayer {
                                    alpha = (1f - expand * 2.1f).coerceIn(0f, 1f)
                                    translationY = expand * 24.dp.toPx()
                                },
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .widthIn(max = 640.dp)
                                    .padding(horizontal = 20.dp),
                            ) {
                                Spacer(modifier = Modifier.height(24.dp))

                                // Section A: Quick actions (Mochi v10.4.0 "What you want to do?")
                                HubSectionHeading(text = "What you want to do?")

                                // Featured App Settings Banner (morphs smoothly into All Settings & back)
                                HubAppSettingsBannerCard(
                                    onClick = {
                                        SettingsGridTransition.clearPending()
                                        onOpenAllSettings()
                                    },
                                    visibilityScope = hubVisibilityScope,
                                )

                                Spacer(modifier = Modifier.height(12.dp))

                                // 2-column Quick Media Action Tiles (Mochi v10.4.0 ActionTile rhythm)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    HubActionTile(
                                        iconRes = SettingsR.drawable.mochy10_play,
                                        label = "Local video",
                                        subtitle = "Browse device media",
                                        animation = SettingsIconAnimation.BOUNCE,
                                        onClick = onOpenLocalVideo,
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("hub_quick_local_video"),
                                    )
                                    HubActionTile(
                                        iconPainter = painterResource(id = NextIcons.NetworkStreamCustom),
                                        label = "Network stream",
                                        subtitle = "HLS, DASH & direct URL",
                                        animation = SettingsIconAnimation.PULSE,
                                        onClick = {
                                            NetworkStreamLaunchAnchor.record(netStreamCoords, HubCardCornerDp)
                                            onOpenNetworkStream()
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .onGloballyPositioned { netStreamCoords = it }
                                            .testTag("hub_quick_network_stream"),
                                    )
                                }

                                Spacer(modifier = Modifier.height(12.dp))

                                // Watching Stats Card (expands smoothly into Stats & shrinks back)
                                HubWatchingStatsCard(
                                    userStats = userStats,
                                    transformKey = SettingsGridTransition.cardTransformKey(statsPreferencesNavigationRoute),
                                    onClick = {
                                        SettingsGridTransition.arm(statsPreferencesNavigationRoute)
                                        onSettingClick(Setting.STATS)
                                    },
                                )

                                Spacer(modifier = Modifier.height(26.dp))

                                // Section B: Krypton stuff (Mochi v10.4.0 "mochy stuff")
                                HubSectionHeading(text = "Krypton stuff")

                                // Version & Updates Card with giant major watermark + Update pill + MochyPromptButton
                                HubVersionUpdatesCard(
                                    appVersion = appVersion,
                                    primaryAbi = primaryAbi,
                                    updateState = updateState,
                                    pendingUpdateInfo = pendingUpdateInfo,
                                    onUpdateClick = onUpdateAction,
                                    onAboutClick = {
                                        SettingsGridTransition.clearPending()
                                        onSettingClick(Setting.ABOUT)
                                    },
                                )

                                Spacer(modifier = Modifier.height(12.dp))

                                // App Info & Contributors card with spreading avatars (Mochi v10.4.0 DeveloperCard)
                                HubDeveloperFanCard(
                                    developerName = developerName,
                                    contributors = contributors,
                                    onClick = { showContributorsSheet = true },
                                )

                                Spacer(modifier = Modifier.height(12.dp))

                                // Mochi v10.4.0 Geometric Accent Tiles: Support/Contribute + Dump Log/Issues
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    HubSupportStarTile(
                                        onClick = { showSupportSheet = true },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("hub_support_tile"),
                                    )
                                    HubDumpLogTriangleTile(
                                        onClick = onOpenDumpLog,
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("hub_dump_log_card"),
                                    )
                                }

                                Spacer(modifier = Modifier.height(12.dp))

                                // Discord Rich Presence Banner Card (expands smoothly into Discord RPC & shrinks back)
                                HubDiscordBannerCard(
                                    transformKey = SettingsGridTransition.cardTransformKey(discordPreferencesNavigationRoute),
                                    onClick = {
                                        SettingsGridTransition.arm(discordPreferencesNavigationRoute)
                                        onSettingClick(Setting.DISCORD)
                                    },
                                )

                                Spacer(modifier = Modifier.height(12.dp))

                                // Quick Preferences 2x2 Grid (Appearance, Watch Party, Audio & EQ, Storage)
                                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        HubShortcutTile(
                                            title = "Appearance",
                                            subtitle = "AMOLED, dock & style",
                                            iconRes = SettingsR.drawable.mochy10_palette,
                                            testTag = "hub_tile_appearance",
                                            transformKey = SettingsGridTransition.cardTransformKey(appearancePreferencesNavigationRoute),
                                            onClick = {
                                                SettingsGridTransition.arm(appearancePreferencesNavigationRoute)
                                                onSettingClick(Setting.APPEARANCE)
                                            },
                                            modifier = Modifier.weight(1f),
                                        )
                                        HubShortcutTile(
                                            title = "Watch Party",
                                            subtitle = "Telegram Cloud sync",
                                            iconRes = SettingsR.drawable.mochy10_cast_connected,
                                            testTag = "hub_tile_watch_party",
                                            onClick = {
                                                SettingsGridTransition.clearPending()
                                                onSettingClick(Setting.WATCH_PARTY)
                                            },
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        HubShortcutTile(
                                            title = "Audio & EQ",
                                            subtitle = "Volume boost & tracks",
                                            iconRes = SettingsR.drawable.mochy10_equalizer,
                                            testTag = "hub_tile_audio",
                                            transformKey = SettingsGridTransition.cardTransformKey(audioPreferencesNavigationRoute),
                                            onClick = {
                                                SettingsGridTransition.arm(audioPreferencesNavigationRoute)
                                                onSettingClick(Setting.AUDIO)
                                            },
                                            modifier = Modifier.weight(1f),
                                        )
                                        HubShortcutTile(
                                            title = "Storage",
                                            subtitle = "Cache & downloads",
                                            iconRes = SettingsR.drawable.mochy10_storage,
                                            testTag = "hub_tile_storage",
                                            transformKey = SettingsGridTransition.cardTransformKey(storagePreferencesNavigationRoute),
                                            onClick = {
                                                SettingsGridTransition.arm(storagePreferencesNavigationRoute)
                                                onSettingClick(Setting.STORAGE)
                                            },
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(12.dp))

                                // Community, Contribution & Credits Card (Mochi v10.4.0 SocialsTile with dual stars)
                                HubCommunityStarCard(
                                    onOpenGitHub = onOpenGitHub,
                                    onOpenIssues = {
                                        openHubUrlSafely(uriHandler, KRYPTON_GITHUB_ISSUES_URL, context)
                                    },
                                    onOpenTelegram = onOpenTelegram,
                                    aboutTransformKey = SettingsGridTransition.cardTransformKey(aboutPreferencesNavigationRoute),
                                    onOpenAbout = {
                                        SettingsGridTransition.arm(aboutPreferencesNavigationRoute)
                                        onSettingClick(Setting.ABOUT)
                                    },
                                    onOpenContributors = { showContributorsSheet = true },
                                )

                                Spacer(modifier = Modifier.height(26.dp))

                                // Minimal Signature Footer with GPL-3.0 Attribution
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 8.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(38.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(MochiSettingsColors.Stage)
                                            .border(0.75.dp, MochyV10Tokens.Border, RoundedCornerShape(12.dp)),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            painter = painterResource(id = R.drawable.ic_launcher_monochrome),
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(26.dp),
                                        )
                                    }
                                    Text(
                                        text = "${appName.uppercase()} • PURE AMOLED",
                                        style = MaterialTheme.typography.labelSmall,
                                        letterSpacing = 1.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MochiSettingsColors.TextSecondary.copy(alpha = 0.72f),
                                    )
                                    Text(
                                        text = "v$appVersion · $primaryAbi · Crafted by $developerName",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontSize = 10.sp,
                                        color = MochiSettingsColors.TextMuted,
                                    )
                                    Text(
                                        text = "Hub UI inspired by Mochy Music v10.4.0 (GPL-3.0)",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontSize = 9.5.sp,
                                        color = MochiSettingsColors.TextMuted.copy(alpha = 0.72f),
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .clickable { openHubUrlSafely(uriHandler, MOCHY_REPO_URL, context) }
                                            .padding(horizontal = 8.dp, vertical = 2.dp),
                                    )
                                }

                                // Generous bottom spacing so content scrolls cleanly above floating dock
                                Spacer(modifier = Modifier.height(148.dp))
                            }
                        }
                    }
                }
            }

            // ---- 3. Progressive GPU Frosted Glass Top Bar (sibling of layerBackdrop!) ----
            val showTopBar = collapseProgress > 0.008f && headerStage == HubHeaderStage.Collapsed
            if (showTopBar) {
                MochyScrollBlurHeader(
                    scrollFraction = collapseProgress,
                    backdrop = backdrop,
                    tintColor = MochyV10Tokens.Canvas,
                    maxBlurRadius = 24.dp,
                    animateFraction = false,
                    modifier = Modifier.align(Alignment.TopCenter),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 640.dp)
                            .align(Alignment.Center)
                            .padding(
                                start = 20.dp,
                                end = 20.dp,
                                top = HubTopBarLogoTop,
                                bottom = 14.dp,
                            ),
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_launcher_monochrome),
                            contentDescription = appName,
                            tint = Color.White,
                            modifier = Modifier
                                .size(30.dp)
                                .graphicsLayer {
                                    val p = collapseProgress
                                    val scale = 1f - p * 0.16f
                                    scaleX = scale
                                    scaleY = scale
                                    transformOrigin = TransformOrigin(0f, 0.5f)
                                    alpha = mochyEaseOutCubic((p * 1.8f).coerceIn(0f, 1f))
                                },
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "$greetingPrefix, $currentUsername!",
                            style = TextStyle(
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp,
                                letterSpacing = (-0.5).sp,
                                color = Color.White,
                                platformStyle = PlatformTextStyle(includeFontPadding = false),
                                lineHeightStyle = LineHeightStyle(
                                    LineHeightStyle.Alignment.Center,
                                    LineHeightStyle.Trim.Both,
                                ),
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .graphicsLayer {
                                    val p = ((collapseProgress - 0.30f) / 0.70f).coerceIn(0f, 1f)
                                    val eased = mochyEaseOutCubic(p)
                                    alpha = eased
                                    translationY = (1f - eased) * 12.dp.toPx()
                                    renderEffect = createMochy10ElementBlur((1f - eased) * 8f)
                                },
                        )
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF1D1F26))
                                .border(0.75.dp, MochyV10Tokens.Border, CircleShape)
                                .clickable { showEditProfileDialog = true }
                                .graphicsLayer {
                                    val p = ((collapseProgress - 0.35f) / 0.65f).coerceIn(0f, 1f)
                                    val eased = mochyEaseOutCubic(p)
                                    alpha = eased
                                    scaleX = 0.8f + 0.2f * eased
                                    scaleY = 0.8f + 0.2f * eased
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            val avatarUri = profilePicUri
                            if (!avatarUri.isNullOrBlank()) {
                                val model = if (avatarUri.contains("://")) avatarUri else "file://$avatarUri"
                                AsyncImage(
                                    model = model,
                                    contentDescription = currentUsername,
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Crop,
                                )
                            } else {
                                Text(
                                    text = currentUsername.firstOrNull()?.uppercaseChar()?.toString() ?: "R",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Bottom dock & scrim are hoisted to MainActivity so tab switching stays pinned with zero duplicate blurs.
    }
}

/**
 * Mochi v10.4.0 `ProfileIdCard` front face adapted for Krypton Player:
 * scalloped wavy right marquee strip, Krypton mark, circular profile avatar, username edit hint,
 * app version + ABI metadata, and monospace member number.
 */
@Composable
private fun KryptonProfileIdCardFront(
    appName: String,
    appVersion: String,
    primaryAbi: String,
    username: String,
    profilePicUri: String?,
    cardNumber: String,
    onAvatarClick: () -> Unit,
    onEditClick: () -> Unit,
    marqueeRunning: () -> Boolean,
    pressed: () -> Boolean,
) {
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(24.dp))
            .background(MochyV10Tokens.IdCardSurface)
            .border(0.75.dp, Color.White.copy(alpha = 0.06f), RoundedCornerShape(24.dp))
            .drawWithContent {
                drawContent()
                if (pressed()) {
                    drawRect(Color.White.copy(alpha = 0.09f))
                }
            },
    ) {
        val unit = maxWidth / 332f
        Row(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(
                        start = unit * 20f,
                        top = unit * 15f,
                        end = unit * 10f,
                        bottom = unit * 14f,
                    ),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(unit * 6f),
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_launcher_monochrome),
                        contentDescription = null,
                        tint = MochyV10Tokens.IdCardMutedText,
                        modifier = Modifier.size(unit * 16f),
                    )
                    Text(
                        text = appName.uppercase(),
                        color = MochyV10Tokens.IdCardMutedText,
                        fontFamily = FontFamily.Monospace,
                        fontSize = (unit.value * 9.5f).sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.8.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Spacer(modifier = Modifier.weight(1f))

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(unit * 82f)
                            .clip(CircleShape)
                            .background(Color(0xFF23252C))
                            .border(0.75.dp, Color.White.copy(alpha = 0.14f), CircleShape)
                            .clickable(onClick = onAvatarClick)
                            .testTag("hub_profile_avatar"),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (!profilePicUri.isNullOrBlank()) {
                            val model = if (profilePicUri.contains("://")) profilePicUri else "file://$profilePicUri"
                            AsyncImage(
                                model = model,
                                contentDescription = username,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_launcher_monochrome),
                                contentDescription = "Krypton Player Logo",
                                tint = Color.White.copy(alpha = 0.88f),
                                modifier = Modifier.size(unit * 42f),
                            )
                        }
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(unit * 2f)
                                .size(unit * 24f)
                                .clip(CircleShape)
                                .background(Color.White)
                                .border(1.5.dp, MochyV10Tokens.IdCardSurface, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painter = painterResource(id = SettingsR.drawable.mochy10_add),
                                contentDescription = "Change Profile Photo",
                                tint = Color.Black,
                                modifier = Modifier.size(unit * 13f),
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(unit * 14f))

                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(onClick = onEditClick)
                                .padding(end = unit * 4f),
                        ) {
                            Text(
                                text = username,
                                color = MochyV10Tokens.IdCardBodyText,
                                fontSize = (unit.value * 25f).sp,
                                lineHeight = (unit.value * 27f).sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = (-0.6).sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            Spacer(modifier = Modifier.width(unit * 5f))
                            Icon(
                                painter = painterResource(id = SettingsR.drawable.mochy10_edit),
                                contentDescription = "Edit display name",
                                tint = MochyV10Tokens.IdCardBodyText.copy(alpha = 0.56f),
                                modifier = Modifier.size(unit * 12f),
                            )
                        }
                        Spacer(modifier = Modifier.height(unit * 3f))
                        Text(
                            text = "v$appVersion · $primaryAbi",
                            color = MochyV10Tokens.IdCardMutedText,
                            fontSize = (unit.value * 11f).sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Spacer(modifier = Modifier.weight(1f))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "CINEMA MEMBER",
                        color = MochyV10Tokens.IdCardMutedText.copy(alpha = 0.65f),
                        fontFamily = FontFamily.Monospace,
                        fontSize = (unit.value * 8.5f).sp,
                        letterSpacing = 0.5.sp,
                        maxLines = 1,
                    )
                    Text(
                        text = "KRP  #$cardNumber",
                        color = MochyV10Tokens.IdCardMutedText,
                        fontFamily = FontFamily.Monospace,
                        fontSize = (unit.value * 9.8f).sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            HubMarqueeStrip(
                text = "KRYPTON",
                color = MochyV10Tokens.IdCardStripText,
                background = MochyV10Tokens.IdCardStripBg,
                fontSizeSp = unit.value * 15f,
                running = marqueeRunning,
                modifier = Modifier
                    .width(unit * 42f)
                    .fillMaxHeight(),
            )
        }
    }
}

/**
 * Back face of the Cinema Profile ID Card revealed when pulling down the header or tapping the chevron.
 */
@Composable
private fun KryptonProfileIdCardBack(
    appName: String,
    appVersion: String,
    cardNumber: String,
    userStats: HubUserStatsSummary,
    marqueeRunning: () -> Boolean,
    modifier: Modifier = Modifier,
) {
    val sweepTransition = rememberInfiniteTransition(label = "pass_scan_sweep")
    val scanProgress by sweepTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "pass_scan_line",
    )
    val bars = remember(cardNumber, userStats.watchedVideosCount) {
        val seed = (cardNumber + userStats.watchedVideosCount.toString()).hashCode()
        List(44) { idx ->
            val v = ((seed xor (idx * 2654435761L.toInt())) and 0x7)
            when {
                idx < 3 || idx > 40 -> true
                v in 0..3 -> true
                else -> false
            }
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(24.dp))
            .background(MochyV10Tokens.IdCardSurface)
            .border(0.75.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(24.dp)),
    ) {
        val unit = maxWidth / 332f
        Row(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(horizontal = unit * 20f, vertical = unit * 18f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "$appName PASS",
                        color = Color(0xFFD0D0D0),
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = (unit.value * 9.5f).sp,
                        letterSpacing = 0.8.sp,
                    )
                    Text(
                        text = "v$appVersion",
                        color = MochyV10Tokens.IdCardMutedText,
                        fontFamily = FontFamily.Monospace,
                        fontSize = (unit.value * 9f).sp,
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(unit * 64f)
                        .clip(RoundedCornerShape(unit * 8f))
                        .background(Color(0xFF0E0E10))
                        .padding(horizontal = unit * 10f, vertical = unit * 10f),
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val slotW = size.width / bars.size
                        bars.forEachIndexed { idx, solid ->
                            if (solid) {
                                drawRect(
                                    color = Color(0xFFD9D9D9),
                                    topLeft = Offset(idx * slotW, 0f),
                                    size = Size(slotW * 0.72f, size.height),
                                )
                            }
                        }
                        val beamX = size.width * scanProgress
                        drawRect(
                            color = MochyV10Tokens.UpdatePillFg.copy(alpha = 0.78f),
                            topLeft = Offset((beamX - 1.5.dp.toPx()).coerceAtLeast(0f), 0f),
                            size = Size(2.dp.toPx(), size.height),
                        )
                    }
                }

                Text(
                    text = "KRP-${userStats.watchedVideosCount}  ${cardNumber.takeLast(8).chunked(4).joinToString(" ")}",
                    color = Color(0xFFD9D9D9),
                    fontFamily = FontFamily.Monospace,
                    fontSize = (unit.value * 9.5f).sp,
                    letterSpacing = 1.4.sp,
                    maxLines = 1,
                )
            }

            HubMarqueeStrip(
                text = "KRYPTON",
                color = Color(0xFF6B6B6B),
                background = MochyV10Tokens.IdCardStripBg,
                fontSizeSp = unit.value * 15f,
                running = marqueeRunning,
                modifier = Modifier
                    .width(unit * 42f)
                    .fillMaxHeight(),
            )
        }
    }
}

/**
 * Vertically-oriented marquee strip with smooth scalloped edge ported from Mochi v10.4.0.
 */
@Composable
private fun HubMarqueeStrip(
    text: String,
    color: Color,
    background: Color,
    fontSizeSp: Float,
    running: () -> Boolean,
    modifier: Modifier = Modifier,
    separator: String = "   ",
) {
    val measurer = rememberTextMeasurer()
    val style = remember(color, fontSizeSp) {
        TextStyle(
            color = color,
            fontFamily = FontFamily.SansSerif,
            fontSize = fontSizeSp.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.8.sp,
        )
    }
    val layout = remember(text, separator, style) {
        measurer.measure("$text$separator", style)
    }
    var progress by remember { mutableFloatStateOf(0f) }
    val isRunning by rememberUpdatedState(running)

    LaunchedEffect(Unit) {
        var last = 0L
        while (true) {
            if (!isRunning()) {
                snapshotFlow { isRunning() }.first { it }
                last = 0L
            }
            withFrameNanos { now ->
                if (last != 0L) {
                    progress = (progress + (now - last) / HubMarqueePeriodNanos) % 1f
                }
                last = now
            }
        }
    }

    Canvas(modifier = modifier.mochyScallopedStripBackground(background)) {
        val step = layout.size.width.toFloat().coerceAtLeast(1f)
        val waveInset = size.width * 0.14f
        val bandCenterX = waveInset + (size.width - waveInset) / 2f
        rotate(-90f, pivot = Offset.Zero) {
            val textTop = bandCenterX - layout.size.height / 2f
            var x = -size.height - step + progress * step
            while (x < step) {
                drawText(layout, topLeft = Offset(x, textTop))
                x += step
            }
        }
    }
}

@Composable
private fun HubSectionHeading(text: String) {
    Text(
        text = text,
        style = TextStyle(
            fontWeight = FontWeight.Bold,
            fontSize = 20.sp,
            letterSpacing = (-0.5).sp,
            color = MochyV10Tokens.SectionHeadingColor,
        ),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(start = 2.dp, bottom = 14.dp),
    )
}

/**
 * Mochi v10.4.0 `MascotBannerCard` adapted for Krypton Player's featured App Settings entry,
 * preserving the bottom-anchored `app_settings_character` animation slot.
 */
@Composable
private fun HubAppSettingsBannerCard(
    onClick: () -> Unit,
    visibilityScope: AnimatedVisibilityScope? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .height(98.dp)
            .then(
                if (visibilityScope != null) {
                    Modifier.localContainerTransformSource(
                        key = "hub-all-settings",
                        visibilityScope = visibilityScope,
                        cornerRadius = HubCardCornerDp,
                    )
                } else {
                    Modifier
                },
            )
            .mochyTactilePress(interaction)
            .clip(HubPageCardShape)
            .background(MochyV10Tokens.PageCard)
            .clickable(
                interactionSource = interaction,
                indication = remember { RoundedHighlight(cornerRadius = HubCardCornerDp) },
                onClick = onClick,
            )
            .padding(start = 16.dp, end = 18.dp)
            .testTag("hub_app_settings_card"),
    ) {
        val slotShape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
        Box(
            modifier = Modifier
                .align(Alignment.Bottom)
                .padding(top = 10.dp)
                .width(78.dp)
                .fillMaxHeight()
                .clip(slotShape)
                .background(Color(0xFF0E1015))
                .testTag("all_settings_character_slot"),
            contentAlignment = Alignment.BottomCenter,
        ) {
            AnimatedStickerImage(
                resId = R.drawable.app_settings_character,
                size = Dp.Unspecified,
                scaleType = ImageView.ScaleType.CENTER_CROP,
                contentDescription = "App Settings character animation",
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .border(0.75.dp, MochyV10Tokens.Border, slotShape),
            )
        }

        Spacer(modifier = Modifier.width(14.dp))

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = "Appearance, audio, player & more",
                style = TextStyle(
                    fontWeight = FontWeight.Medium,
                    fontSize = 11.5.sp,
                    letterSpacing = (-0.2).sp,
                    color = MochyV10Tokens.SubtleLabelColor,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "App Settings",
                    style = TextStyle(
                        fontWeight = FontWeight.Bold,
                        fontSize = 21.sp,
                        lineHeight = 24.sp,
                        letterSpacing = (-0.6).sp,
                        color = Color.White,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                LottieStickerImage(
                    resId = R.raw.mochy_settings_roll,
                    size = 19.dp,
                    iterations = LottieConstants.IterateForever,
                    speed = 0.65f,
                    contentDescription = null,
                )
            }
        }

        Icon(
            painter = painterResource(id = SettingsR.drawable.mochy10_navigate_next),
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.60f),
            modifier = Modifier.size(20.dp),
        )
    }
}

/**
 * Mochi v10.4.0 `ActionTile` geometry (`114.dp`, icon top-left, crisp title bottom-left).
 */
@Composable
private fun HubActionTile(
    label: String,
    subtitle: String,
    animation: SettingsIconAnimation,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes iconRes: Int = 0,
    iconPainter: Painter? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val isPressed by interaction.collectIsPressedAsState()
    var animKey by remember { mutableIntStateOf(0) }
    LaunchedEffect(isPressed) {
        if (isPressed) animKey += 1
    }

    Column(
        verticalArrangement = Arrangement.SpaceBetween,
        modifier = modifier
            .height(114.dp)
            .mochyTactilePress(interaction)
            .clip(HubPageCardShape)
            .background(if (isPressed) MochyV10Tokens.PageCardPressed else MochyV10Tokens.PageCard)
            .clickable(
                interactionSource = interaction,
                indication = remember { RoundedHighlight(cornerRadius = HubCardCornerDp) },
                onClick = onClick,
            )
            .padding(horizontal = 18.dp, vertical = 16.dp),
    ) {
        if (iconPainter != null) {
            AnimatedSettingsIcon(
                painter = iconPainter,
                animationType = animation,
                tint = Color(0xFFD8D8D8),
                triggerKey = animKey,
                iconSize = 23.dp,
            )
        } else if (iconRes != 0) {
            AnimatedSettingsIcon(
                iconRes = iconRes,
                animationType = animation,
                tint = Color(0xFFD8D8D8),
                triggerKey = animKey,
                iconSize = 23.dp,
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = label,
                style = TextStyle(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.5.sp,
                    letterSpacing = (-0.3).sp,
                    color = MochyV10Tokens.TileLabelColor,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = TextStyle(
                    fontWeight = FontWeight.Normal,
                    fontSize = 11.sp,
                    color = MochyV10Tokens.SubtleLabelColor,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Mochi v10.4.0 `RepoFiguresCard` layout adapted for Krypton Player's live **Watching Stats**.
 */
@Composable
private fun HubWatchingStatsCard(
    userStats: HubUserStatsSummary,
    transformKey: String? = null,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val isPressed by interaction.collectIsPressedAsState()
    val figures = remember(userStats) {
        listOf(
            formatWatchTimeShort(userStats.totalWatchTimeMs) to "Watch time",
            userStats.watchedVideosCount.toString() to "Watched",
            userStats.totalVideosInLibrary.toString() to "In library",
            userStats.uniqueFoldersCount.toString() to "Folders",
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (transformKey != null) {
                    Modifier.containerTransformSource(
                        key = transformKey,
                        cornerRadius = HubCardCornerDp,
                    )
                } else {
                    Modifier
                },
            )
            .mochyTactilePress(interaction)
            .clip(HubPageCardShape)
            .background(if (isPressed) MochyV10Tokens.PageCardPressed else MochyV10Tokens.PageCard)
            .clickable(
                interactionSource = interaction,
                indication = remember { RoundedHighlight(cornerRadius = HubCardCornerDp) },
                onClick = onClick,
            )
            .padding(horizontal = 20.dp, vertical = 18.dp)
            .testTag("hub_tile_stats"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painter = painterResource(id = SettingsR.drawable.mochy10_stats),
                contentDescription = null,
                tint = Color(0xFFD8D8D8),
                modifier = Modifier.size(19.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "Watching stats",
                style = TextStyle(
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp,
                    letterSpacing = (-0.5).sp,
                    color = Color.White,
                ),
                modifier = Modifier.weight(1f),
            )
            Icon(
                painter = painterResource(id = SettingsR.drawable.mochy10_navigate_next),
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.60f),
                modifier = Modifier.size(20.dp),
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            figures.forEachIndexed { idx, (value, label) ->
                if (idx > 0) {
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .height(28.dp)
                            .background(Color.White.copy(alpha = 0.16f)),
                    )
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 6.dp),
                    horizontalAlignment = if (idx == 0) Alignment.Start else Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = value,
                        style = TextStyle(
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 18.sp,
                            letterSpacing = (-0.6).sp,
                            color = Color.White,
                            platformStyle = PlatformTextStyle(includeFontPadding = false),
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = label,
                        style = TextStyle(
                            fontWeight = FontWeight.Medium,
                            fontSize = 10.sp,
                            color = Color(0xFFD1D1D6).copy(alpha = 0.72f),
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

private data class HubVersionDisplay(
    val major: String,
    val headline: String,
    val semver: String,
)

private fun parseHubVersionDisplay(raw: String): HubVersionDisplay {
    val token = raw.substringBefore(' ').trim().ifEmpty { "0.16" }
    val numeric = token.substringBefore('-')
    val major = numeric.substringBefore('.').ifBlank { token }
    val sub = numeric.substringAfter('.', "")
    val displayMajor = if (major == "0" && sub.isNotBlank()) sub.substringBefore('.') else major
    val channelRaw = token.substringAfter('-', "").trim().ifEmpty {
        when {
            raw.contains("alpha", ignoreCase = true) -> "Alpha"
            raw.contains("rc", ignoreCase = true) -> "RC"
            raw.contains("beta", ignoreCase = true) -> "Beta"
            else -> "Release"
        }
    }
    val channel = channelRaw.replaceFirstChar { it.uppercase() }
    return HubVersionDisplay(
        major = displayMajor,
        headline = "v$numeric",
        semver = channel,
    )
}

@Composable
private fun hubFigureSp(dp: Float): TextUnit = with(LocalDensity.current) { dp.dp.toSp() }

/**
 * Mochi v10.4.0 `VersionCard` with giant sliced major-version watermark, green spring Update capsule,
 * and integrated `MochyPromptButton` action wired to `onUpdateClick`.
 */
@Composable
private fun HubVersionUpdatesCard(
    appVersion: String,
    primaryAbi: String,
    updateState: UpdateState,
    pendingUpdateInfo: AppUpdateInfo?,
    onUpdateClick: () -> Unit,
    onAboutClick: () -> Unit,
) {
    val version = remember(appVersion) { parseHubVersionDisplay(appVersion) }
    val interaction = remember { MutableInteractionSource() }
    val watermarkMeasurer = rememberTextMeasurer()
    val hasUpdate = updateState is UpdateState.Available

    val buttonState: MochyPromptButtonState = remember(updateState, pendingUpdateInfo) {
        when (updateState) {
            is UpdateState.Idle -> MochyPromptButtonState.UpdateAvailable(customText = "Check for Updates")
            else -> updateState.toPromptButtonState(
                fileSize = pendingUpdateInfo?.fileSize?.takeIf { it > 0L }
                    ?: pendingUpdateInfo?.apkAssets?.firstOrNull()?.size
                    ?: 0L,
            )
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .mochyTactilePress(interaction)
            .clip(HubPageCardShape)
            .background(MochyV10Tokens.PageCard)
            .clickable(
                interactionSource = interaction,
                indication = remember { RoundedHighlight(cornerRadius = HubCardCornerDp) },
                onClick = onUpdateClick,
            )
            .clipToBounds()
            .testTag("hub_updates_card"),
    ) {
        val k = (maxWidth.value / 320f).coerceIn(0.75f, 1.2f)
        val watermarkSizeSp = hubFigureSp(164f * k)

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .drawWithCache {
                    val layout = watermarkMeasurer.measure(
                        text = version.major,
                        style = TextStyle(
                            fontWeight = FontWeight.Black,
                            fontSize = watermarkSizeSp,
                            letterSpacing = (-10f * k).sp,
                            color = Color.White.copy(alpha = 0.055f),
                            platformStyle = PlatformTextStyle(includeFontPadding = false),
                        ),
                        softWrap = false,
                        maxLines = 1,
                    )
                    val x = size.width * 0.58f
                    val y = size.height * 0.08f
                    onDrawBehind {
                        drawText(layout, topLeft = Offset(x, y))
                    }
                }
                .padding(horizontal = 20.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_launcher_monochrome),
                        contentDescription = null,
                        tint = MochyV10Tokens.MutedLabelColor,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(7.dp))
                    Text(
                        text = "version",
                        style = TextStyle(
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            letterSpacing = (-0.2).sp,
                            color = MochyV10Tokens.MutedLabelColor,
                        ),
                    )
                }

                val changelogInteraction = remember { MutableInteractionSource() }
                Surface(
                    onClick = onAboutClick,
                    interactionSource = changelogInteraction,
                    modifier = Modifier
                        .mochyItemPress(changelogInteraction, pressedScale = 0.95f)
                        .testTag("hub_changelog_chip"),
                    shape = CircleShape,
                    color = Color(0xFF1F2127),
                    border = BorderStroke(0.75.dp, MochyV10Tokens.Border),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            painter = painterResource(id = SettingsR.drawable.mochy10_info),
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(13.dp),
                        )
                        Text(
                            text = "App info",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = version.headline,
                        style = TextStyle(
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = hubFigureSp(38f * k),
                            lineHeight = hubFigureSp(38f * k),
                            letterSpacing = (-1.6).sp,
                            color = Color.White,
                            platformStyle = PlatformTextStyle(includeFontPadding = false),
                        ),
                        maxLines = 1,
                        modifier = Modifier.alignByBaseline(),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "/$primaryAbi · ${version.semver}",
                        style = TextStyle(
                            fontFamily = FontFamily.Monospace,
                            fontSize = hubFigureSp(11.5f * k),
                            color = Color(0xFFB0B0B0),
                        ),
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.alignByBaseline(),
                    )
                }

                AnimatedVisibility(
                    visible = hasUpdate,
                    enter = scaleIn(
                        animationSpec = spring(dampingRatio = 0.45f, stiffness = 420f),
                        initialScale = 0.35f,
                    ) + fadeIn(tween(160)),
                    exit = scaleOut(
                        animationSpec = tween(140, easing = FastOutSlowInEasing),
                        targetScale = 0.35f,
                    ) + fadeOut(tween(120)),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(MochyV10Tokens.UpdatePillBg)
                            .clickable(onClick = onUpdateClick)
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Icon(
                            painter = painterResource(id = SettingsR.drawable.mochy10_arrow_downward),
                            contentDescription = null,
                            tint = MochyV10Tokens.UpdatePillFg,
                            modifier = Modifier.size(12.dp),
                        )
                        Text(
                            text = "Update",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            color = MochyV10Tokens.UpdatePillFg,
                            maxLines = 1,
                        )
                    }
                }
            }

            MochyPromptButton(
                state = buttonState,
                onClick = onUpdateClick,
                height = 48.dp,
                containerColor = Color(0xFF1D1F26),
                progressFillColor = Color.White,
                readyContainerColor = Color.White,
                onReadyContentColor = Color.Black,
                modifier = Modifier.testTag("mochy_hub_update_pill"),
            )
        }
    }
}

/**
 * Mochi v10.4.0 `DeveloperCard`: overlapping contributor avatar stack that fans out smoothly
 * with a damped spring on press.
 */
@Composable
private fun HubDeveloperFanCard(
    developerName: String,
    contributors: List<ContributorUiModel>,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val spread by animateFloatAsState(
        targetValue = if (pressed) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 420f),
        label = "dev_card_spread",
    )
    val avatars = remember(contributors) {
        if (contributors.isNotEmpty()) {
            contributors.take(4)
        } else {
            listOf(
                ContributorUiModel(
                    login = "RoxyBasicNeedBot",
                    avatarUrl = "https://github.com/RoxyBasicNeedBot.png?size=160",
                    profileUrl = "https://github.com/RoxyBasicNeedBot",
                    contributions = 1,
                    isLeadDev = true,
                ),
            )
        }
    }
    val face = 30.dp

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .mochyTactilePress(interaction)
            .clip(HubPageCardShape)
            .background(if (pressed) MochyV10Tokens.PageCardPressed else MochyV10Tokens.PageCard)
            .clickable(
                interactionSource = interaction,
                indication = remember { RoundedHighlight(cornerRadius = HubCardCornerDp) },
                onClick = onClick,
            )
            .padding(horizontal = 18.dp, vertical = 16.dp)
            .testTag("hub_lead_dev_card"),
    ) {
        Box(
            modifier = Modifier.size(
                width = face + face * 0.42f * (avatars.size - 1).coerceAtLeast(0),
                height = face,
            ),
        ) {
            avatars.forEachIndexed { idx, contributor ->
                Box(
                    modifier = Modifier
                        .size(face)
                        .graphicsLayer {
                            translationX = idx * face.toPx() * (0.42f + 0.30f * spread)
                        }
                        .clip(CircleShape)
                        .background(Color(0xFF23252C))
                        .border(1.5.dp, MochyV10Tokens.PageCard, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    AsyncImage(
                        model = contributor.avatarUrl,
                        placeholder = if (contributor.isLeadDev) painterResource(id = R.drawable.dev_profile) else null,
                        error = if (contributor.isLeadDev) painterResource(id = R.drawable.dev_profile) else null,
                        contentDescription = contributor.login,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.width(14.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "App info & contributors",
                style = TextStyle(
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    letterSpacing = (-0.4).sp,
                    color = Color.White,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = if (contributors.size > 1) {
                    "Crafted by $developerName · ${contributors.size} contributors"
                } else {
                    "Crafted by $developerName & open-source"
                },
                style = TextStyle(
                    fontSize = 11.5.sp,
                    color = MochyV10Tokens.SubtleLabelColor,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Icon(
            painter = painterResource(id = SettingsR.drawable.mochy10_chevron_right),
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.50f),
            modifier = Modifier.size(16.dp),
        )
    }
}

/**
 * Mochi v10.4.0 `SupportTile` with cached warm rounded 5-point star silhouette.
 */
@Composable
private fun HubSupportStarTile(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .height(112.dp)
            .mochyTactilePress(interaction)
            .clip(HubPageCardShape)
            .background(MochyV10Tokens.PageCard)
            .drawWithCache {
                val star = buildMochyRoundedStarPath(
                    center = Offset(size.width * 0.92f, size.height * 0.50f),
                    outerRadius = size.height * 0.62f,
                    innerRadius = size.height * 0.30f,
                    rotationDeg = 12f,
                )
                onDrawBehind {
                    drawPath(star, color = MochyV10Tokens.StarWarmTint)
                }
            }
            .clickable(
                interactionSource = interaction,
                indication = remember { RoundedHighlight(cornerRadius = HubCardCornerDp) },
                onClick = onClick,
            )
            .padding(horizontal = 18.dp, vertical = 16.dp),
    ) {
        Icon(
            painter = painterResource(id = SettingsR.drawable.mochy10_sparks),
            contentDescription = null,
            tint = Color(0xFFEAEAEA),
            modifier = Modifier
                .align(Alignment.TopStart)
                .size(20.dp),
        )
        Text(
            text = "Support &\ncontribute",
            style = TextStyle(
                fontWeight = FontWeight.Bold,
                fontSize = 15.5.sp,
                lineHeight = 19.sp,
                letterSpacing = (-0.3).sp,
                color = MochyV10Tokens.TileLabelColor,
            ),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.BottomStart),
        )
    }
}

/**
 * Mochi v10.4.0 `PlaygroundTile` with cached cool rounded triangle silhouette,
 * adapted for Krypton Player's Dump Log & GitHub Issue Reporter.
 */
@Composable
private fun HubDumpLogTriangleTile(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .height(112.dp)
            .mochyTactilePress(interaction)
            .clip(HubPageCardShape)
            .background(MochyV10Tokens.PageCard)
            .drawWithCache {
                val tri = buildMochyRoundedPolygonPath(
                    center = Offset(size.width * 0.88f, size.height * 0.24f),
                    radius = size.height * 0.56f,
                    sides = 3,
                    rotationDeg = -22f,
                    cornerRatio = 0.28f,
                )
                onDrawBehind {
                    drawPath(tri, color = MochyV10Tokens.TriangleCoolTint)
                }
            }
            .clickable(
                interactionSource = interaction,
                indication = remember { RoundedHighlight(cornerRadius = HubCardCornerDp) },
                onClick = onClick,
            )
            .padding(horizontal = 18.dp, vertical = 16.dp),
    ) {
        Icon(
            painter = painterResource(id = SettingsR.drawable.mochy10_bug_report),
            contentDescription = null,
            tint = Color(0xFFEAEAEA),
            modifier = Modifier
                .align(Alignment.TopStart)
                .size(20.dp),
        )
        Text(
            text = "Dump log &\ncreate issue",
            style = TextStyle(
                fontWeight = FontWeight.Bold,
                fontSize = 15.5.sp,
                lineHeight = 19.sp,
                letterSpacing = (-0.3).sp,
                color = MochyV10Tokens.TileLabelColor,
            ),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.BottomStart),
        )
    }
}

/**
 * Discord Rich Presence Banner Card in Mochi v10.4.0's compact horizontal banner style.
 */
@Composable
private fun HubDiscordBannerCard(
    transformKey: String? = null,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .height(86.dp)
            .then(
                if (transformKey != null) {
                    Modifier.containerTransformSource(
                        key = transformKey,
                        cornerRadius = HubCardCornerDp,
                    )
                } else {
                    Modifier
                },
            )
            .mochyTactilePress(interaction)
            .clip(HubPageCardShape)
            .background(MochyV10Tokens.PageCard)
            .clickable(
                interactionSource = interaction,
                indication = remember { RoundedHighlight(cornerRadius = HubCardCornerDp) },
                onClick = onClick,
            )
            .padding(horizontal = 20.dp)
            .testTag("hub_tile_discord"),
    ) {
        Box(
            modifier = Modifier
                .size(46.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF1F222C))
                .border(0.75.dp, MochyV10Tokens.Border, RoundedCornerShape(14.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(id = SettingsR.drawable.mochy10_discord),
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(24.dp),
            )
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Live watching status",
                style = TextStyle(
                    fontWeight = FontWeight.Medium,
                    fontSize = 12.sp,
                    letterSpacing = (-0.2).sp,
                    color = MochyV10Tokens.SubtleLabelColor,
                ),
                maxLines = 1,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = "Discord Rich Presence",
                style = TextStyle(
                    fontWeight = FontWeight.Bold,
                    fontSize = 19.sp,
                    letterSpacing = (-0.5).sp,
                    color = Color.White,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            painter = painterResource(id = SettingsR.drawable.mochy10_navigate_next),
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.56f),
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun HubShortcutTile(
    title: String,
    subtitle: String,
    @DrawableRes iconRes: Int,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    transformKey: String? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val isPressed by interaction.collectIsPressedAsState()

    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .then(
                if (transformKey != null) {
                    Modifier.containerTransformSource(
                        key = transformKey,
                        cornerRadius = HubCardCornerDp,
                    )
                } else {
                    Modifier
                },
            )
            .mochyTactilePress(interaction)
            .clip(HubPageCardShape)
            .background(if (isPressed) MochyV10Tokens.PageCardPressed else MochyV10Tokens.PageCard)
            .clickable(
                interactionSource = interaction,
                indication = remember { RoundedHighlight(cornerRadius = HubCardCornerDp) },
                onClick = onClick,
            )
            .padding(16.dp)
            .testTag(testTag),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF1F2127)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(id = iconRes),
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(18.dp),
                )
            }
            Icon(
                painter = painterResource(id = SettingsR.drawable.mochy10_chevron_right),
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.42f),
                modifier = Modifier.size(14.dp),
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = TextStyle(
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.5.sp,
                    letterSpacing = (-0.3).sp,
                    color = MochyV10Tokens.TileLabelColor,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = TextStyle(
                    fontSize = 11.sp,
                    color = MochyV10Tokens.SubtleLabelColor,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Mochi v10.4.0 `SocialsTile` with dual cached rounded 5-point stars,
 * adapted for Krypton Player's GitHub, Issues/PRs, Telegram, About & Credits links.
 */
@Composable
private fun HubCommunityStarCard(
    onOpenGitHub: () -> Unit,
    onOpenIssues: () -> Unit,
    onOpenTelegram: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenContributors: () -> Unit,
    aboutTransformKey: String? = null,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(HubPageCardShape)
            .background(MochyV10Tokens.PageCard)
            .drawWithCache {
                val topStar = buildMochyRoundedStarPath(
                    center = Offset(size.width * 0.72f, size.height * 0.14f),
                    outerRadius = size.height * 0.34f,
                    innerRadius = size.height * 0.16f,
                    rotationDeg = -18f,
                )
                val bottomStar = buildMochyRoundedStarPath(
                    center = Offset(size.width * 0.92f, size.height * 0.86f),
                    outerRadius = size.height * 0.38f,
                    innerRadius = size.height * 0.18f,
                    rotationDeg = 18f,
                )
                onDrawBehind {
                    drawPath(topStar, color = MochyV10Tokens.StarWarmTint)
                    drawPath(bottomStar, color = MochyV10Tokens.StarWarmTint)
                }
            }
            .padding(horizontal = 20.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = "Star, report bugs & join community",
                style = TextStyle(
                    fontWeight = FontWeight.Medium,
                    fontSize = 12.sp,
                    color = Color(0xFF9A9A9A),
                ),
            )
            Text(
                text = "Community & Credits",
                style = TextStyle(
                    fontWeight = FontWeight.Bold,
                    fontSize = 22.sp,
                    letterSpacing = (-0.6).sp,
                    color = Color.White,
                ),
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            HubCompactPill(
                label = "GitHub",
                iconRes = SettingsR.drawable.mochy10_github,
                onClick = onOpenGitHub,
                modifier = Modifier.weight(1f),
            )
            HubCompactPill(
                label = "Telegram",
                iconRes = SettingsR.drawable.mochy10_telegram,
                onClick = onOpenTelegram,
                modifier = Modifier.weight(1f),
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            HubCompactPill(
                label = "Issues & PRs",
                iconRes = SettingsR.drawable.mochy10_commit,
                onClick = onOpenIssues,
                modifier = Modifier.weight(1f),
            )
            HubCompactPill(
                label = "Credits",
                iconRes = SettingsR.drawable.mochy10_license,
                onClick = onOpenContributors,
                modifier = Modifier
                    .weight(1f)
                    .testTag("hub_credits_button"),
            )
            HubCompactPill(
                label = "About",
                iconRes = SettingsR.drawable.mochy10_info,
                onClick = onOpenAbout,
                modifier = Modifier
                    .weight(1f)
                    .then(
                        if (aboutTransformKey != null) {
                            Modifier.containerTransformSource(
                                key = aboutTransformKey,
                                cornerRadius = 13.dp,
                            )
                        } else {
                            Modifier
                        },
                    ),
            )
        }
    }
}

@Composable
private fun HubCompactPill(
    label: String,
    @DrawableRes iconRes: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val isPressed by interaction.collectIsPressedAsState()

    Surface(
        onClick = onClick,
        interactionSource = interaction,
        modifier = modifier
            .heightIn(min = 40.dp)
            .mochyTactilePress(interaction, pressedScale = 0.96f),
        shape = RoundedCornerShape(13.dp),
        color = if (isPressed) Color(0xFF282A33) else Color(0xFF1B1D23),
        border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.08f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(
                painter = painterResource(id = iconRes),
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(14.dp),
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Support / Contribution bottom sheet styled after Mochi v10.4.0's `DonateSheet.kt`
 * with explicit credit to Mochy Music (GPL-3.0).
 */
@Composable
private fun HubSupportBottomSheetContent(
    appName: String,
    appVersion: String,
    onStarGitHub: () -> Unit,
    onOpenIssues: () -> Unit,
    onOpenTelegram: () -> Unit,
    onOpenDiscord: () -> Unit,
    onOpenDumpLog: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenMochyRepo: () -> Unit,
    onClose: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "thank you! :3",
                fontSize = 32.sp,
                lineHeight = 36.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-1.1).sp,
                color = Color.White,
            )
            Text(
                text = "Support $appName v$appVersion — open-source, ad-free & community driven.",
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White.copy(alpha = 0.62f),
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        HubSheetLinkRow(
            title = "Star on GitHub",
            subtitle = "RoxyBasicNeedBot/Krypton-Player",
            iconRes = SettingsR.drawable.mochy10_star,
            onClick = onStarGitHub,
        )
        HubSheetLinkRow(
            title = "Issues & Pull Requests",
            subtitle = "Report bugs or contribute features",
            iconRes = SettingsR.drawable.mochy10_commit,
            onClick = onOpenIssues,
        )
        HubSheetLinkRow(
            title = "Join Telegram Channel",
            subtitle = "@KryptonPlayer updates & community",
            iconRes = SettingsR.drawable.mochy10_telegram,
            onClick = onOpenTelegram,
        )
        HubSheetLinkRow(
            title = "Discord Rich Presence",
            subtitle = "Share your live watching status",
            iconRes = SettingsR.drawable.mochy10_discord,
            onClick = onOpenDiscord,
        )
        HubSheetLinkRow(
            title = "Dump Log & Report Bug",
            subtitle = "Attach sanitized player & TDLib logs",
            iconRes = SettingsR.drawable.mochy10_bug_report,
            onClick = onOpenDumpLog,
        )
        HubSheetLinkRow(
            title = "About & Licenses",
            subtitle = "Credits, libraries & build info",
            iconRes = SettingsR.drawable.mochy10_info,
            onClick = onOpenAbout,
        )

        Spacer(modifier = Modifier.height(4.dp))

        Text(
            text = "Hub design & vector assets adapted from Mochy Music (realidkroo/Mochy-Music, GPL-3.0).",
            fontSize = 12.sp,
            lineHeight = 17.sp,
            fontWeight = FontWeight.Medium,
            color = Color.White.copy(alpha = 0.56f),
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .clickable(onClick = onOpenMochyRepo)
                .padding(vertical = 4.dp),
        )

        Spacer(modifier = Modifier.height(4.dp))

        Surface(
            onClick = onClose,
            shape = CircleShape,
            color = Color(0xFF1F2127),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = "Done",
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = Color.White,
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
    }
}

@Composable
private fun HubSheetLinkRow(
    title: String,
    subtitle: String,
    @DrawableRes iconRes: Int,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .mochyTactilePress(interaction, pressedScale = 0.97f)
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xFF18191F))
            .clickable(
                interactionSource = interaction,
                indication = remember { RoundedHighlight(cornerRadius = 18.dp) },
                onClick = onClick,
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color.White),
        ) {
            Icon(
                painter = painterResource(id = iconRes),
                contentDescription = null,
                tint = Color.Black,
                modifier = Modifier.size(18.dp),
            )
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.3).sp,
                color = Color.White.copy(alpha = 0.90f),
            )
            Text(
                text = subtitle,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                color = Color.White.copy(alpha = 0.50f),
            )
        }
        Icon(
            painter = painterResource(id = SettingsR.drawable.mochy10_chevron_right),
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.42f),
            modifier = Modifier.size(15.dp),
        )
    }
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

@Composable
private fun HubEditProfileDialog(
    initialName: String,
    profilePicUri: String?,
    onPickPhoto: () -> Unit,
    onDismiss: () -> Unit,
    onSaveName: (String) -> Unit,
) {
    var name by rememberSaveable(initialName) { mutableStateOf(initialName) }
    NextDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit Cinema Profile") },
        content = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(76.dp)
                        .clip(CircleShape)
                        .background(MochiSettingsColors.CardElevated)
                        .border(0.75.dp, MochyV10Tokens.Border, CircleShape)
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
                            tint = Color.White,
                            modifier = Modifier.size(26.dp),
                        )
                    }
                }
                Text(
                    text = "Tap photo to update avatar",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                        focusedBorderColor = MochiSettingsColors.AccentWhite,
                        unfocusedBorderColor = MochyV10Tokens.Border,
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
private fun HubContributorsBottomSheetContent(
    developerName: String,
    contributors: List<ContributorUiModel>,
    isLoadingContributors: Boolean,
    onRefreshContributors: () -> Unit,
    onOpenAbout: () -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    var selectedLogin by rememberSaveable { mutableStateOf<String?>(null) }
    val leadContributor = remember(contributors) {
        contributors.firstOrNull { it.isLeadDev }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight(0.86f)
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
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
                    border = BorderStroke(0.75.dp, MochyV10Tokens.Border),
                    modifier = Modifier.size(42.dp),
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
                    Text(
                        text = "Lead Dev & Contributors",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                    )
                    Text(
                        text = "Live GitHub contributors & open-source craft",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.70f),
                    )
                }
            }

            IconButton(
                onClick = onRefreshContributors,
                enabled = !isLoadingContributors,
                modifier = Modifier.testTag("hub_sheet_refresh_contributors"),
            ) {
                if (isLoadingContributors) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = Color.White,
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Refresh Contributors",
                        tint = Color.White.copy(alpha = 0.85f),
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 4.dp),
        ) {
            item(key = "sheet_lead_spotlight") {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MochyV10Tokens.PageCard,
                    border = BorderStroke(0.75.dp, MochyV10Tokens.Border),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        AsyncImage(
                            model = leadContributor?.avatarUrl
                                ?: "https://github.com/RoxyBasicNeedBot.png?size=160",
                            placeholder = painterResource(id = R.drawable.dev_profile),
                            error = painterResource(id = R.drawable.dev_profile),
                            contentDescription = developerName,
                            modifier = Modifier
                                .size(56.dp)
                                .clip(CircleShape)
                                .border(0.75.dp, MochyV10Tokens.Border, CircleShape),
                            contentScale = ContentScale.Crop,
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = developerName,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MochiSettingsColors.TextPrimary,
                                )
                                LottieStickerImage(
                                    resId = R.raw.anim_verified_badge,
                                    size = 16.dp,
                                    iterations = LottieConstants.IterateForever,
                                    speed = 0.85f,
                                    contentDescription = "Verified",
                                )
                                HubMetaPill(text = "CREATOR & LEAD")
                            }
                            Text(
                                text = "@RoxyBasicNeedBot • Core Engine, AMOLED UI, Telegram Cloud & libmpv Architecture",
                                style = MaterialTheme.typography.bodySmall,
                                color = MochiSettingsColors.TextSecondary,
                            )
                            if (leadContributor != null) {
                                val count = leadContributor.contributions
                                HubMetaPill(
                                    text = if (count == 1) "1 commit" else "$count commits",
                                )
                            }
                        }
                    }
                }
            }

            item(key = "sheet_contributors_header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 2.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Our Contributors",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                    )
                    if (contributors.isNotEmpty()) {
                        HubMetaPill(text = "${contributors.size} ranked")
                    }
                }
            }

            if (isLoadingContributors && contributors.isEmpty()) {
                item(key = "sheet_contributors_loading") {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MochyV10Tokens.PageCard,
                        border = BorderStroke(0.75.dp, MochyV10Tokens.Border),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = MochiSettingsColors.AccentWhite,
                            )
                            Text(
                                text = "Loading contributors from GitHub…",
                                style = MaterialTheme.typography.bodySmall,
                                color = MochiSettingsColors.TextSecondary,
                            )
                        }
                    }
                }
            } else {
                itemsIndexed(
                    items = contributors,
                    key = { _, contributor -> contributor.login },
                ) { index, contributor ->
                    val rank = index + 1
                    val isSelected = selectedLogin == contributor.login
                    HubExpandableContributorCard(
                        rank = rank,
                        contributor = contributor,
                        isExpanded = isSelected,
                        onToggleExpand = {
                            selectedLogin = if (isSelected) null else contributor.login
                        },
                        onOpenProfileExplicit = {
                            openHubUrlSafely(uriHandler, contributor.profileUrl, context)
                        },
                    )
                }
            }

            item(key = "sheet_open_source_foundations") {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MochyV10Tokens.PageCard,
                    border = BorderStroke(0.75.dp, MochyV10Tokens.Border),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                painter = painterResource(id = SettingsR.drawable.mochy10_license),
                                contentDescription = null,
                                tint = MochiSettingsColors.TextPrimary,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = "Open-Source Foundations",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MochiSettingsColors.TextPrimary,
                            )
                        }
                        ContributorCreditRow(
                            name = "Mochy Music v10.4.0 (GPL-3.0)",
                            role = "Hub layout, ID card, dot-grid header & vector icons by realidkroo/Mochy-Music",
                        )
                        ContributorCreditRow(
                            name = "libmpv & mpvRx Engine",
                            role = "Hardware/Vulkan 4K HDR pipeline, GLSL shaders & libass subtitles",
                        )
                        ContributorCreditRow(
                            name = "FFmpeg & Next Player UI",
                            role = "Multi-format software/hardware decoding & Compose player shell",
                        )
                        ContributorCreditRow(
                            name = "TDLib (Telegram Database Library)",
                            role = "Zero-lag Telegram Cloud streaming & Watch Party sync",
                        )
                        ContributorCreditRow(
                            name = "Jetpack Compose & Liquid Glass",
                            role = "Pure AMOLED obsidian UI & real-time GPU backdrop blur",
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 2.dp, bottom = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedButton(
                onClick = onOpenAbout,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(0.75.dp, MochyV10Tokens.Border),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MochiSettingsColors.TextPrimary),
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp),
            ) {
                Text(
                    text = "About & Licenses",
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Button(
                onClick = onClose,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color.White,
                    contentColor = Color.Black,
                ),
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp),
            ) {
                Text("Done", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun HubExpandableContributorCard(
    rank: Int,
    contributor: ContributorUiModel,
    isExpanded: Boolean,
    onToggleExpand: () -> Unit,
    onOpenProfileExplicit: () -> Unit,
) {
    val commitText = if (contributor.contributions == 1) {
        "1 commit"
    } else {
        "${contributor.contributions} commits"
    }

    Surface(
        onClick = onToggleExpand,
        shape = RoundedCornerShape(18.dp),
        color = if (isExpanded) MochiSettingsColors.CardElevated else MochyV10Tokens.PageCard,
        border = BorderStroke(
            width = 0.75.dp,
            color = if (isExpanded) Color(0xFF3E4250) else MochyV10Tokens.Border,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("hub_sheet_contributor_${contributor.login}"),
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
                HubContributorAvatar(
                    contributor = contributor,
                    sizeDp = 42,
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
                            text = "@${contributor.login}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (contributor.isLeadDev) {
                            HubMetaPill(text = "Lead")
                        }
                    }
                    HubMetaPill(text = "#$rank · $commitText")
                }

                Icon(
                    imageVector = if (isExpanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                    contentDescription = if (isExpanded) "Collapse details" else "Expand details",
                    tint = Color.White.copy(alpha = 0.72f),
                    modifier = Modifier.size(20.dp),
                )
            }

            AnimatedVisibility(
                visible = isExpanded,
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
                            "Lead Developer & Core Architect — Ranked #$rank on RoxyBasicNeedBot/Krypton-Player with $commitText."
                        } else {
                            "Open-Source Community Contributor — Ranked #$rank on RoxyBasicNeedBot/Krypton-Player with $commitText."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MochiSettingsColors.TextSecondary,
                    )
                    OutlinedButton(
                        onClick = onOpenProfileExplicit,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(0.75.dp, MochyV10Tokens.Border),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MochiSettingsColors.TextPrimary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(40.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.OpenInBrowser,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Open GitHub Profile",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HubContributorAvatar(
    contributor: ContributorUiModel,
    sizeDp: Int,
) {
    val initial = contributor.login.firstOrNull()?.uppercaseChar()?.toString() ?: "?"
    Box(
        modifier = Modifier
            .size(sizeDp.dp)
            .clip(CircleShape)
            .background(MochiSettingsColors.IconBadge)
            .border(0.75.dp, MochyV10Tokens.Border, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = initial,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = Color.White.copy(alpha = 0.80f),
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

@Composable
private fun HubMetaPill(text: String) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MochiSettingsColors.Row,
        border = BorderStroke(0.6.dp, MochyV10Tokens.Border),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            color = MochiSettingsColors.TextPrimary.copy(alpha = 0.88f),
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.5.dp),
        )
    }
}

@Composable
private fun ContributorCreditRow(
    name: String,
    role: String,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = name,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = Color.White,
        )
        Text(
            text = role,
            style = MaterialTheme.typography.bodySmall,
            color = Color.White.copy(alpha = 0.68f),
        )
    }
}

private fun openHubUrlSafely(
    uriHandler: UriHandler,
    uri: String,
    context: Context,
) {
    try {
        uriHandler.openUri(uri)
    } catch (_: Exception) {
        Toast.makeText(context, context.getString(R.string.error_opening_link), Toast.LENGTH_SHORT).show()
    }
}
