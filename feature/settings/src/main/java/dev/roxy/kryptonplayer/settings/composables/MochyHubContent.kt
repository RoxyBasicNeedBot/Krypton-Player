package dev.roxy.kryptonplayer.settings.composables

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.widget.ImageView
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.annotation.RawRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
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
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddAPhoto
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.VideoLibrary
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp as lerpDp
import androidx.compose.ui.unit.sp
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
import dev.roxy.kryptonplayer.core.ui.components.NextDialog
import dev.roxy.kryptonplayer.core.ui.components.mochyItemPress
import dev.roxy.kryptonplayer.core.ui.components.mochyScrollFadeEdge
import dev.roxy.kryptonplayer.core.ui.components.rememberMochyCollapseProgress
import dev.roxy.kryptonplayer.core.ui.components.toPromptButtonState
import dev.roxy.kryptonplayer.core.ui.designsystem.NextIcons
import dev.roxy.kryptonplayer.core.ui.liquidglass.layerBackdrop
import dev.roxy.kryptonplayer.core.ui.liquidglass.rememberBackdrop
import dev.roxy.kryptonplayer.settings.HubUserStatsSummary
import dev.roxy.kryptonplayer.settings.Setting
import dev.roxy.kryptonplayer.settings.contributors.ContributorUiModel
import dev.roxy.kryptonplayer.settings.contributors.GitHubContributorsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * Full Mochi-style 4th-Tab Krypton Hub Experience:
 * - Atmospheric Hero Stage with user's circular Profile Photo, Username, Krypton Player title, and live Watch Statistics
 * - Signature featured "App Settings" card (opens dedicated All Settings screen)
 * - Live animated Updates card with MochyPromptButton
 * - 2x2 Textured Bento Quick-Access tiles (Appearance, Watch Party, Statistics, Storage)
 * - Lead Developer (ROXY) & Community card with in-app Contributors & Credits sheet (no Boost or duplicate Telegram cards)
 * - Real GPU-blurred scroll header + floating Mochi navigation dock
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
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val backdrop = rememberBackdrop(MochiSettingsColors.Canvas)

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

    var showEditProfileDialog by rememberSaveable { mutableStateOf(false) }
    var showContributorsSheet by rememberSaveable { mutableStateOf(false) }
    var contributors by remember { mutableStateOf(GitHubContributorsRepository.getCachedContributors()) }
    var isLoadingContributors by remember { mutableStateOf(contributors.isEmpty()) }

    LaunchedEffect(Unit) {
        if (contributors.isEmpty()) {
            isLoadingContributors = true
        }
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
            containerColor = MochiSettingsColors.Canvas,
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
                    onSettingClick(Setting.ABOUT)
                },
                onClose = { showContributorsSheet = false },
            )
        }
    }

    val collapseProgress by rememberMochyCollapseProgress(listState)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MochiSettingsColors.Canvas),
    ) {
        // Live GPU backdrop source layer for scroll header & floating navigation dock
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
                    .mochyScrollFadeEdge(topFadeHeight = 18.dp, bottomFadeHeight = 56.dp),
                contentPadding = PaddingValues(
                    start = 18.dp,
                    end = 18.dp,
                    top = 92.dp,
                    bottom = 132.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                item(key = "hub_status_spacer") {
                    Spacer(modifier = Modifier.statusBarsPadding())
                }

                // 1. Atmospheric Mochi Hero Stage Card with User Profile Photo, Name & Live Stats
                item(key = "hub_hero_stage") {
                    MochyStaggeredReveal(index = 0) {
                        MochyHeroStageCard(
                            appName = appName,
                            versionName = appVersion,
                            abi = primaryAbi,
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

                // 2. Signature Featured "App Settings" Hero Card (opens All Settings)
                item(key = "hub_all_settings_card") {
                    MochyStaggeredReveal(index = 1) {
                        AppSettingsHeroCard(
                            onClick = onOpenAllSettings,
                        )
                    }
                }

                // 3. Signature Mochi Updates Card with animated MochyPromptButton
                item(key = "hub_updates_card") {
                    MochyStaggeredReveal(index = 2) {
                        MochyUpdatesHubCard(
                            appVersion = appVersion,
                            updateState = updateState,
                            pendingUpdateInfo = pendingUpdateInfo,
                            onUpdateClick = onUpdateAction,
                            onChangelogClick = { onSettingClick(Setting.ABOUT) },
                        )
                    }
                }

                // 4. 2x2 Textured Bento Quick Shortcuts
                item(key = "hub_bento_header") {
                    MochyStaggeredReveal(index = 3) {
                        HubSectionLabel(title = "Quick Access")
                    }
                }

                item(key = "hub_bento_row_1") {
                    MochyStaggeredReveal(index = 4) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            HubBentoTile(
                                title = "Appearance",
                                subtitle = "AMOLED, dock & style",
                                iconRes = R.drawable.mochy_ic_discover_tune,
                                texture = MochyCardTexture.DOT_MATRIX,
                                testTag = "hub_tile_appearance",
                                onClick = { onSettingClick(Setting.APPEARANCE) },
                                modifier = Modifier.weight(1f),
                            )
                            HubBentoTile(
                                title = "Watch Party",
                                subtitle = "Telegram Cloud sync",
                                iconRes = R.drawable.mochy_ic_autoplay,
                                texture = MochyCardTexture.DIAGONAL_GRAIN,
                                testTag = "hub_tile_watch_party",
                                onClick = { onSettingClick(Setting.WATCH_PARTY) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }

                item(key = "hub_bento_row_2") {
                    MochyStaggeredReveal(index = 5) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            HubBentoTile(
                                title = "Statistics",
                                subtitle = "Watch history & stats",
                                lottieRes = R.raw.anim_telegram_chart,
                                texture = MochyCardTexture.CONCENTRIC_RADAR,
                                testTag = "hub_tile_stats",
                                onClick = { onSettingClick(Setting.STATS) },
                                modifier = Modifier.weight(1f),
                            )
                            HubBentoTile(
                                title = "Storage",
                                subtitle = "Cache & downloads",
                                iconRes = R.drawable.mochy_ic_memory,
                                texture = MochyCardTexture.DOT_MATRIX,
                                testTag = "hub_tile_storage",
                                onClick = { onSettingClick(Setting.STORAGE) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }

                item(key = "hub_bento_row_3") {
                    MochyStaggeredReveal(index = 6) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            HubBentoTile(
                                title = "Discord RPC",
                                subtitle = "Live watching status",
                                iconRes = NextIcons.Discord,
                                texture = MochyCardTexture.CONCENTRIC_RADAR,
                                testTag = "hub_tile_discord",
                                onClick = { onSettingClick(Setting.DISCORD) },
                                modifier = Modifier.weight(1f),
                            )
                            HubBentoTile(
                                title = "Audio & EQ",
                                subtitle = "Volume boost & tracks",
                                iconRes = R.drawable.mochy_ic_graphic_eq,
                                texture = MochyCardTexture.DIAGONAL_GRAIN,
                                testTag = "hub_tile_audio",
                                onClick = { onSettingClick(Setting.AUDIO) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }

                // 4b. Diagnostics, Dump Log & Create Issue
                item(key = "hub_dump_log_header") {
                    MochyStaggeredReveal(index = 6) {
                        HubSectionLabel(title = "Diagnostics & Issue Reporting")
                    }
                }

                item(key = "hub_dump_log_card") {
                    MochyStaggeredReveal(index = 6) {
                        HubDumpLogCard(onClick = onOpenDumpLog)
                    }
                }

                // 5. Lead Developer, Community & Credits Spotlight (deduplicated, no Boost)
                item(key = "hub_creator_header") {
                    MochyStaggeredReveal(index = 6) {
                        HubSectionLabel(title = "Developer, Community & Credits")
                    }
                }

                item(key = "hub_lead_dev_card") {
                    MochyStaggeredReveal(index = 7) {
                        HubLeadDeveloperCard(
                            developerName = developerName,
                            onOpenTelegram = onOpenTelegram,
                            onOpenGitHub = onOpenGitHub,
                            onOpenContributors = { showContributorsSheet = true },
                        )
                    }
                }

                // 6. Live GitHub Contributors Spotlight Section
                item(key = "hub_our_contributors_header") {
                    MochyStaggeredReveal(index = 8) {
                        HubSectionLabel(title = "Our Contributors")
                    }
                }

                item(key = "hub_our_contributors_card") {
                    MochyStaggeredReveal(index = 9) {
                        HubOurContributorsCard(
                            contributors = contributors,
                            isLoading = isLoadingContributors,
                            onOpenContributorsSheet = { showContributorsSheet = true },
                        )
                    }
                }

                // 7. Minimal Signature Footer
                item(key = "hub_footer") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp, bottom = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MochiSettingsColors.Stage)
                                .border(0.75.dp, MochiSettingsColors.Border, RoundedCornerShape(12.dp)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_launcher_monochrome),
                                contentDescription = null,
                                tint = MochiSettingsColors.TextPrimary,
                                modifier = Modifier.size(28.dp),
                            )
                        }
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = "${appName.uppercase()} • PURE AMOLED",
                                style = MaterialTheme.typography.labelSmall,
                                letterSpacing = 1.6.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MochiSettingsColors.TextSecondary.copy(alpha = 0.72f),
                            )
                            Text(
                                text = "v$appVersion · $primaryAbi · Crafted by $developerName",
                                style = MaterialTheme.typography.labelSmall,
                                fontSize = 10.sp,
                                color = MochiSettingsColors.TextMuted,
                            )
                        }
                    }
                }
            }
        }

        // Smooth Mochi collapsing frosted glass header (latch-and-settle curve, zero bottom border seam)
        MochyScrollBlurHeader(
            scrollFraction = collapseProgress,
            backdrop = backdrop,
            tintColor = MochiSettingsColors.Canvas,
            animateFraction = false,
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            val headerHeight = lerpDp(86.dp, 58.dp, collapseProgress)
            val titleScale = 1f - 0.22f * collapseProgress
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 640.dp)
                    .align(Alignment.Center)
                    .height(headerHeight)
                    .padding(horizontal = 18.dp),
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
                            translationY = (1f - collapseProgress) * 6f
                        },
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_launcher_monochrome),
                        contentDescription = null,
                        tint = MochiSettingsColors.AccentWhite,
                        modifier = Modifier.size(28.dp),
                    )
                    Text(
                        text = appName,
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Bold,
                        color = MochiSettingsColors.TextPrimary,
                        letterSpacing = (-0.5).sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        // Progressive bottom depth scrim + live GPU-blurred floating Mochi navigation dock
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
                    3 -> Unit
                }
            },
            onSearchDoubleTap = onSearchClick,
            backdrop = backdrop,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}

@Composable
private fun MochyHeroStageCard(
    appName: String,
    versionName: String,
    abi: String,
    username: String,
    profilePicUri: String?,
    userStats: HubUserStatsSummary,
    onEditProfile: () -> Unit,
    onPickPhoto: () -> Unit,
    onStatsClick: () -> Unit,
    onOpenLocalVideo: () -> Unit,
    onOpenNetworkStream: () -> Unit,
) {
    val infiniteTransition = rememberInfiniteTransition(label = "profile_ring_anim")
    val ringAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 12000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "profile_ring_angle",
    )

    MochyGlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("mochy_hub_identity_card"),
        texture = MochyCardTexture.AURORA_MESH,
        cornerRadius = 28.dp,
        enable3DTilt = false,
        shimmerSweep = false,
        elevated = true,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Circular User Profile Avatar with quiet cold hairline ring
            Box(
                modifier = Modifier
                    .size(96.dp)
                    .clickable(onClick = onPickPhoto)
                    .testTag("hub_profile_avatar"),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { rotationZ = ringAngle }
                        .border(
                            width = 1.dp,
                            brush = Brush.sweepGradient(
                                colors = listOf(
                                    Color(0xFF4B5060).copy(alpha = 0.72f),
                                    Color(0xFF1F2129).copy(alpha = 0.20f),
                                    Color(0xFF3E424F).copy(alpha = 0.55f),
                                    Color(0xFF1F2129).copy(alpha = 0.20f),
                                    Color(0xFF4B5060).copy(alpha = 0.72f),
                                ),
                            ),
                            shape = CircleShape,
                        ),
                )

                Box(
                    modifier = Modifier
                        .size(84.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color(0xFF1B1D24), Color(0xFF101116)),
                            ),
                        )
                        .border(0.75.dp, MochiSettingsColors.Border, CircleShape),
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
                            contentDescription = "Krypton Player Logo",
                            tint = Color.White,
                            modifier = Modifier.size(44.dp),
                        )
                    }
                }

                // Edit photo badge
                Surface(
                    shape = CircleShape,
                    color = Color.White,
                    border = BorderStroke(1.5.dp, Color(0xFF0E1016)),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .size(28.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.AddAPhoto,
                            contentDescription = "Change Profile Photo",
                            tint = Color.Black,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
            }

            // User Name + Edit Pill & Krypton Player Brand Identity
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .clickable(onClick = onEditProfile)
                        .padding(horizontal = 10.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = username,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = (-0.5).sp,
                        color = Color.White,
                    )
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = "Edit Profile Name",
                        tint = Color.White.copy(alpha = 0.72f),
                        modifier = Modifier.size(15.dp),
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = appName,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = Color.White.copy(alpha = 0.88f),
                    )
                    HubMetaPill(text = "v$versionName")
                    HubMetaPill(text = abi)
                }
            }

            // User Watch Statistics Strip directly under Krypton Player
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color(0xFF181A21))
                    .border(0.75.dp, MochiSettingsColors.Border, RoundedCornerShape(18.dp))
                    .clickable(onClick = onStatsClick)
                    .padding(horizontal = 10.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HubHeroStatItem(
                    iconRes = R.drawable.mochy_ic_watch_time,
                    value = formatWatchTimeShort(userStats.totalWatchTimeMs),
                    label = "Watch Time",
                    modifier = Modifier.weight(1f),
                )
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(28.dp)
                        .background(MochiSettingsColors.Divider),
                )
                HubHeroStatItem(
                    iconRes = R.drawable.mochy_ic_autoplay,
                    value = userStats.watchedVideosCount.toString(),
                    label = "Watched",
                    modifier = Modifier.weight(1f),
                )
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(28.dp)
                        .background(MochiSettingsColors.Divider),
                )
                HubHeroStatItem(
                    iconRes = R.drawable.grid_view,
                    value = userStats.totalVideosInLibrary.toString(),
                    label = "Library",
                    modifier = Modifier.weight(1f),
                )
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(28.dp)
                        .background(MochiSettingsColors.Divider),
                )
                HubHeroStatItem(
                    iconRes = R.drawable.snippet_folder,
                    value = userStats.uniqueFoldersCount.toString(),
                    label = "Folders",
                    modifier = Modifier.weight(1f),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                HubActionPill(
                    label = "Local Video",
                    iconVector = Icons.Rounded.VideoLibrary,
                    onClick = onOpenLocalVideo,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("hub_quick_local_video"),
                )
                HubActionPill(
                    label = "Network Stream",
                    iconPainter = painterResource(id = NextIcons.NetworkStreamCustom),
                    onClick = onOpenNetworkStream,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("hub_quick_network_stream"),
                )
            }
        }
    }
}

@Composable
private fun HubHeroStatItem(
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
                tint = MochiSettingsColors.TextPrimary.copy(alpha = 0.88f),
                modifier = Modifier.size(13.dp),
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.ExtraBold,
                color = MochiSettingsColors.TextPrimary,
                maxLines = 1,
            )
        }
        Text(
            text = label,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            color = MochiSettingsColors.TextSecondary,
            maxLines = 1,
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
                        .border(0.75.dp, MochiSettingsColors.Border, CircleShape)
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
                        unfocusedBorderColor = MochiSettingsColors.Border,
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
                    border = BorderStroke(0.75.dp, MochiSettingsColors.Border),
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
            // a) Lead Architect Spotlight Card
            item(key = "sheet_lead_spotlight") {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MochiSettingsColors.Card,
                    border = BorderStroke(0.75.dp, MochiSettingsColors.Border),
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
                                .border(0.75.dp, MochiSettingsColors.Border, CircleShape),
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

            // b) Live "Our Contributors" Section Header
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
                        color = MochiSettingsColors.Card,
                        border = BorderStroke(0.75.dp, MochiSettingsColors.Border),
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

            // c) Core Acknowledgements & Ecosystem
            item(key = "sheet_open_source_foundations") {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MochiSettingsColors.Card,
                    border = BorderStroke(0.75.dp, MochiSettingsColors.Border),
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
                                painter = painterResource(id = R.drawable.mochy_ic_license),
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
                border = BorderStroke(0.75.dp, MochiSettingsColors.Border),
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
        color = if (isExpanded) MochiSettingsColors.CardElevated else MochiSettingsColors.Card,
        border = BorderStroke(
            width = 0.75.dp,
            color = if (isExpanded) Color(0xFF3E4250) else MochiSettingsColors.Border,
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
                        border = BorderStroke(0.75.dp, MochiSettingsColors.Border),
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
private fun HubOurContributorsCard(
    contributors: List<ContributorUiModel>,
    isLoading: Boolean,
    onOpenContributorsSheet: () -> Unit,
) {
    val topContributors = remember(contributors) { contributors.take(5) }

    MochyGlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("hub_our_contributors_card"),
        texture = MochyCardTexture.DIAGONAL_GRAIN,
        cornerRadius = 24.dp,
        enable3DTilt = false,
        onClick = onOpenContributorsSheet,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(11.dp))
                            .background(MochiSettingsColors.Stage)
                            .border(0.75.dp, MochiSettingsColors.Border, RoundedCornerShape(11.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        LottieStickerImage(
                            resId = R.raw.github,
                            size = 24.dp,
                            iterations = LottieConstants.IterateForever,
                            speed = 0.85f,
                            contentDescription = null,
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text(
                            text = "Our Contributors",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MochiSettingsColors.TextPrimary,
                        )
                        Text(
                            text = "RoxyBasicNeedBot/Krypton-Player",
                            style = MaterialTheme.typography.bodySmall,
                            fontSize = 11.sp,
                            color = MochiSettingsColors.TextSecondary,
                        )
                    }
                }

                if (isLoading && topContributors.isEmpty()) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = Color.White,
                    )
                } else if (contributors.isNotEmpty()) {
                    HubMetaPill(text = "${contributors.size} total")
                }
            }

            if (isLoading && topContributors.isEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    repeat(3) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(MochiSettingsColors.Row)
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(MochiSettingsColors.IconBadge),
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(0.48f)
                                        .height(11.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(MochiSettingsColors.IconBadge),
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(0.32f)
                                        .height(9.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(MochiSettingsColors.CardElevated),
                                )
                            }
                        }
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    topContributors.forEachIndexed { index, contributor ->
                        val rank = index + 1
                        val contribLabel = if (contributor.contributions == 1) {
                            "1 contribution"
                        } else {
                            "${contributor.contributions} contributions"
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(MochiSettingsColors.Row)
                                .border(0.75.dp, MochiSettingsColors.BorderSubtle, RoundedCornerShape(14.dp))
                                .clickable(onClick = onOpenContributorsSheet)
                                .padding(horizontal = 12.dp, vertical = 9.dp)
                                .testTag("hub_contributor_row_${contributor.login}"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            HubContributorAvatar(
                                contributor = contributor,
                                sizeDp = 36,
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
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MochiSettingsColors.TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false),
                                    )
                                    if (contributor.isLeadDev) {
                                        HubMetaPill(text = "Lead")
                                    }
                                }
                                HubMetaPill(text = "#$rank · $contribLabel")
                            }

                            Icon(
                                painter = painterResource(id = R.drawable.mochy_chevron_right),
                                contentDescription = null,
                                tint = MochiSettingsColors.TextMuted,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }

            HorizontalDivider(
                thickness = 0.6.dp,
                color = MochiSettingsColors.Divider,
            )

            Surface(
                onClick = onOpenContributorsSheet,
                shape = RoundedCornerShape(14.dp),
                color = MochiSettingsColors.Row,
                border = BorderStroke(0.75.dp, MochiSettingsColors.Border),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("hub_see_all_contributors_pill"),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.mochy_ic_license),
                        contentDescription = null,
                        tint = MochiSettingsColors.TextPrimary,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "See All Contributors & Credits",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MochiSettingsColors.TextPrimary,
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Icon(
                        painter = painterResource(id = R.drawable.mochy_chevron_right),
                        contentDescription = null,
                        tint = MochiSettingsColors.TextMuted,
                        modifier = Modifier.size(15.dp),
                    )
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
            .border(0.75.dp, MochiSettingsColors.Border, CircleShape),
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

/**
 * Signature Mochi Featured "App Settings" Card — primary entry into all 14 settings modules,
 * with a bottom-anchored character artwork slot matching Mochi Music's ModuleStoreCard layout.
 */
@Composable
private fun HubDumpLogCard(
    onClick: () -> Unit,
) {
    MochyGlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("hub_dump_log_card"),
        texture = MochyCardTexture.DIAGONAL_GRAIN,
        cornerRadius = 24.dp,
        enable3DTilt = false,
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MochiSettingsColors.IconBadge)
                    .border(0.75.dp, MochiSettingsColors.Border, RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.mochy_ic_support),
                    contentDescription = null,
                    tint = MochiSettingsColors.TextPrimary,
                    modifier = Modifier.size(20.dp),
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = "Dump Log & Create Issue",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MochiSettingsColors.TextPrimary,
                )
                Text(
                    text = "Capture sanitized TDLib, player & device logs or report a GitHub issue",
                    style = MaterialTheme.typography.bodySmall,
                    color = MochiSettingsColors.TextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Surface(
                shape = CircleShape,
                color = MochiSettingsColors.IconBadge,
                border = BorderStroke(0.75.dp, MochiSettingsColors.Border),
                modifier = Modifier.size(32.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        painter = painterResource(id = R.drawable.mochy_chevron_right),
                        contentDescription = null,
                        tint = MochiSettingsColors.TextPrimary,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun AppSettingsHeroCard(
    onClick: () -> Unit,
) {
    MochyGlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .height(112.dp)
            .testTag("hub_app_settings_card"),
        texture = MochyCardTexture.CONCENTRIC_RADAR,
        cornerRadius = 26.dp,
        enable3DTilt = true,
        maxTilt = 4.5f,
        shimmerSweep = false,
        elevated = true,
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 18.dp, end = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            AppSettingsCharacterSlot(
                modifier = Modifier
                    .align(Alignment.Bottom)
                    .padding(top = 10.dp)
                    .width(78.dp)
                    .fillMaxHeight()
                    .testTag("all_settings_character_slot"),
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "App Settings",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MochiSettingsColors.TextPrimary,
                    )
                    LottieStickerImage(
                        resId = R.raw.mochy_settings_roll,
                        size = 20.dp,
                        iterations = LottieConstants.IterateForever,
                        speed = 0.65f,
                        contentDescription = null,
                    )
                }
                Text(
                    text = "Player, gestures, audio, subtitles, lyrics, decoder & system",
                    style = MaterialTheme.typography.bodySmall,
                    color = MochiSettingsColors.TextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Surface(
                shape = CircleShape,
                color = MochiSettingsColors.IconBadge,
                border = BorderStroke(0.7.dp, MochiSettingsColors.Border),
                modifier = Modifier.size(34.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        painter = painterResource(id = R.drawable.mochy_chevron_right),
                        contentDescription = null,
                        tint = MochiSettingsColors.TextPrimary,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

/**
 * Designated bottom-cropped animated sticker slot beside "App Settings" (mirrors Mochi Music's
 * ModuleStoreCard cutout sitting flush on the card's bottom edge).
 */
@Composable
private fun AppSettingsCharacterSlot(
    modifier: Modifier = Modifier,
) {
    val slotShape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
    Box(
        modifier = modifier
            .clip(slotShape)
            .background(Color(0xFF0E1015)),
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
                .border(
                    width = 0.75.dp,
                    color = MochiSettingsColors.Border,
                    shape = slotShape,
                ),
        )
    }
}

/**
 * Mochi Signature Updates Card featuring the animated [MochyPromptButton].
 */
@Composable
private fun MochyUpdatesHubCard(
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

    MochyGlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("hub_updates_card"),
        texture = MochyCardTexture.DIAGONAL_GRAIN,
        cornerRadius = 24.dp,
        enable3DTilt = false,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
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
                        color = MochiSettingsColors.TextPrimary,
                    )
                    Text(
                        text = when (updateState) {
                            is UpdateState.Available -> "New release v${updateState.info.versionName} ready"
                            is UpdateState.Downloading -> "Downloading update package…"
                            is UpdateState.ReadyToInstall -> "Verified APK ready to install"
                            else -> "Installed build v$appVersion"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MochiSettingsColors.TextSecondary,
                    )
                }

                val changelogInteraction = remember { MutableInteractionSource() }
                val isChangelogPressed by changelogInteraction.collectIsPressedAsState()
                Surface(
                    onClick = onChangelogClick,
                    interactionSource = changelogInteraction,
                    modifier = Modifier
                        .mochyItemPress(changelogInteraction, pressedScale = 0.95f)
                        .testTag("hub_changelog_chip"),
                    shape = CircleShape,
                    color = if (isChangelogPressed) MochiSettingsColors.Row else MochiSettingsColors.CardElevated,
                    border = BorderStroke(
                        width = 0.75.dp,
                        color = if (isChangelogPressed) Color(0xFF3E4250) else MochiSettingsColors.Border,
                    ),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.mochy_ic_replay),
                            contentDescription = null,
                            tint = MochiSettingsColors.TextPrimary,
                            modifier = Modifier.size(13.dp),
                        )
                        Text(
                            text = "What's New",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MochiSettingsColors.TextPrimary,
                        )
                    }
                }
            }

            MochyPromptButton(
                state = buttonState,
                onClick = onUpdateClick,
                height = 50.dp,
                containerColor = Color(0xFF1A1C24),
                progressFillColor = Color.White,
                readyContainerColor = Color.White,
                onReadyContentColor = Color.Black,
                modifier = Modifier.testTag("mochy_hub_update_pill"),
            )
        }
    }
}

@Composable
private fun HubBentoTile(
    title: String,
    subtitle: String,
    @DrawableRes iconRes: Int = 0,
    @RawRes lottieRes: Int = 0,
    texture: MochyCardTexture,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    MochyGlassCard(
        modifier = modifier
            .heightIn(min = 114.dp)
            .testTag(testTag),
        texture = texture,
        cornerRadius = 22.dp,
        enable3DTilt = true,
        maxTilt = 5.5f,
        onClick = onClick,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MochiSettingsColors.IconBadge)
                        .border(0.75.dp, MochiSettingsColors.Border, RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    when {
                        lottieRes != 0 -> LottieStickerImage(
                            resId = lottieRes,
                            size = 24.dp,
                            iterations = LottieConstants.IterateForever,
                            speed = 0.85f,
                            contentDescription = null,
                        )
                        iconRes != 0 -> Icon(
                            painter = painterResource(id = iconRes),
                            contentDescription = null,
                            tint = MochiSettingsColors.TextPrimary,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                }
                Icon(
                    painter = painterResource(id = R.drawable.mochy_chevron_right),
                    contentDescription = null,
                    tint = MochiSettingsColors.TextMuted,
                    modifier = Modifier.size(16.dp),
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MochiSettingsColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    fontSize = 11.5.sp,
                    color = MochiSettingsColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun HubLeadDeveloperCard(
    developerName: String,
    onOpenTelegram: () -> Unit,
    onOpenGitHub: () -> Unit,
    onOpenContributors: () -> Unit,
) {
    val infiniteTransition = rememberInfiniteTransition(label = "dev_ring_glow")
    val ringRotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 9000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "dev_ring_rotation",
    )

    MochyGlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("hub_lead_dev_card"),
        texture = MochyCardTexture.DOT_MATRIX,
        cornerRadius = 24.dp,
        enable3DTilt = true,
        maxTilt = 3.5f,
        onClick = onOpenContributors,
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
                // Avatar with animated rotating specular ring
                Box(
                    modifier = Modifier.size(62.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { rotationZ = ringRotation }
                            .border(
                                width = 1.dp,
                                brush = Brush.sweepGradient(
                                    colors = listOf(
                                        Color(0xFF474C5C).copy(alpha = 0.65f),
                                        Color(0xFF1F2128).copy(alpha = 0.18f),
                                        Color(0xFF393E4B).copy(alpha = 0.50f),
                                        Color(0xFF1F2128).copy(alpha = 0.18f),
                                        Color(0xFF474C5C).copy(alpha = 0.65f),
                                    ),
                                ),
                                shape = CircleShape,
                            ),
                    )
                    AsyncImage(
                        model = "https://github.com/RoxyBasicNeedBot.png?size=160",
                        placeholder = painterResource(id = R.drawable.dev_profile),
                        error = painterResource(id = R.drawable.dev_profile),
                        contentDescription = "Lead Developer",
                        modifier = Modifier
                            .size(54.dp)
                            .clip(CircleShape),
                        contentScale = ContentScale.Crop,
                    )
                }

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
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MochiSettingsColors.TextPrimary,
                        )
                        LottieStickerImage(
                            resId = R.raw.anim_verified_badge,
                            size = 16.dp,
                            iterations = LottieConstants.IterateForever,
                            speed = 0.85f,
                            contentDescription = "Verified Creator",
                        )
                        HubMetaPill(text = "LEAD DEV")
                    }
                    Text(
                        text = "Creator • Core Architecture, Player Engine & Cloud",
                        style = MaterialTheme.typography.bodySmall,
                        color = MochiSettingsColors.TextSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Icon(
                    painter = painterResource(id = R.drawable.mochy_chevron_right),
                    contentDescription = null,
                    tint = MochiSettingsColors.TextMuted,
                    modifier = Modifier.size(18.dp),
                )
            }

            HorizontalDivider(
                thickness = 0.6.dp,
                color = MochiSettingsColors.Divider,
            )

            // Single clean row of Community, Repository & In-App Contributors/Credits pills (no Boost, no duplicate Telegram)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                HubDrawablePill(
                    label = "Telegram",
                    iconRes = R.drawable.ic_telegram,
                    onClick = onOpenTelegram,
                    modifier = Modifier.weight(1f),
                )
                HubDrawablePill(
                    label = "GitHub",
                    iconRes = R.drawable.ic_github,
                    onClick = onOpenGitHub,
                    modifier = Modifier.weight(1f),
                )
                HubDrawablePill(
                    label = "Credits",
                    iconRes = R.drawable.mochy_ic_license,
                    onClick = onOpenContributors,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("hub_credits_button"),
                )
            }
        }
    }
}

@Composable
private fun HubSectionLabel(title: String) {
    Text(
        text = title.uppercase(),
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.0.sp,
        color = MochiSettingsColors.TextSecondary,
        modifier = Modifier.padding(start = 6.dp, top = 4.dp),
    )
}

@Composable
private fun HubMetaPill(text: String) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MochiSettingsColors.Row,
        border = BorderStroke(0.6.dp, MochiSettingsColors.Border),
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
private fun HubActionPill(
    label: String,
    iconVector: ImageVector? = null,
    iconPainter: Painter? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val containerColor by animateColorAsState(
        targetValue = if (isPressed) Color(0xFF262933) else Color(0xFF1A1C23),
        animationSpec = tween(150),
        label = "action_pill_bg",
    )
    val borderColor by animateColorAsState(
        targetValue = if (isPressed) Color(0xFF3E4250) else MochiSettingsColors.Border,
        animationSpec = tween(150),
        label = "action_pill_border",
    )

    Surface(
        onClick = onClick,
        interactionSource = interactionSource,
        modifier = modifier
            .heightIn(min = 44.dp)
            .mochyItemPress(interactionSource, pressedScale = 0.96f),
        shape = RoundedCornerShape(14.dp),
        color = containerColor,
        border = BorderStroke(0.75.dp, borderColor),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            if (iconPainter != null) {
                Icon(
                    painter = iconPainter,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(16.dp),
                )
            } else if (iconVector != null) {
                Icon(
                    imageVector = iconVector,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(16.dp),
                )
            }
            Spacer(modifier = Modifier.width(7.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun HubDrawablePill(
    label: String,
    @DrawableRes iconRes: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val containerColor by animateColorAsState(
        targetValue = if (isPressed) Color(0xFF262933) else Color(0xFF191B22),
        animationSpec = tween(150),
        label = "drawable_pill_bg",
    )
    val borderColor by animateColorAsState(
        targetValue = if (isPressed) Color(0xFF3E4250) else MochiSettingsColors.Border,
        animationSpec = tween(150),
        label = "drawable_pill_border",
    )

    Surface(
        onClick = onClick,
        interactionSource = interactionSource,
        modifier = modifier
            .heightIn(min = 42.dp)
            .mochyItemPress(interactionSource, pressedScale = 0.96f),
        shape = RoundedCornerShape(13.dp),
        color = containerColor,
        border = BorderStroke(0.75.dp, borderColor),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(
                painter = painterResource(id = iconRes),
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(15.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
