package dev.roxy.kryptonplayer.settings.screens.discord

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.roxy.kryptonplayer.core.data.discord.DiscordLoginState
import dev.roxy.kryptonplayer.core.data.discord.NowPlayingVideo
import dev.roxy.kryptonplayer.core.data.discord.PresenceConnection
import dev.roxy.kryptonplayer.core.data.discord.PresenceImage
import dev.roxy.kryptonplayer.core.data.discord.PresenceKind
import dev.roxy.kryptonplayer.core.ui.R
import dev.roxy.kryptonplayer.core.ui.components.MochyMotion
import dev.roxy.kryptonplayer.core.ui.components.MochyScrollBlurHeader
import dev.roxy.kryptonplayer.core.ui.components.mochyScrollFadeEdge
import dev.roxy.kryptonplayer.core.ui.liquidglass.layerBackdrop
import dev.roxy.kryptonplayer.core.ui.liquidglass.rememberBackdrop
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val HeaderHeight = 64.dp

@Composable
fun DiscordPreferencesScreen(
    onNavigateUp: () -> Unit,
    viewModel: DiscordViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val signedIn by viewModel.signedIn.collectAsStateWithLifecycle()
    val profile by viewModel.profile.collectAsStateWithLifecycle()
    val loginState by viewModel.loginState.collectAsStateWithLifecycle()
    val connection by viewModel.connection.collectAsStateWithLifecycle()
    val nowPlaying by viewModel.nowPlaying.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val diagnostics by viewModel.diagnostics.collectAsStateWithLifecycle()

    val previewVideo = nowPlaying ?: NowPlayingVideo.SamplePreview
    var clientIdInput by remember {
        mutableStateOf(settings.customClientId.ifBlank { viewModel.effectiveClientId })
    }
    var showGuideExpanded by remember {
        mutableStateOf(!signedIn && !viewModel.isOAuthConfigured)
    }
    LaunchedEffect(signedIn) {
        if (!signedIn && !viewModel.isOAuthConfigured) {
            showGuideExpanded = true
        }
    }

    val imagesOnly = remember {
        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
    }
    val pickSmall = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { picked ->
        if (picked != null) {
            viewModel.editSettings { copy(smallImage = PresenceImage.CUSTOM, smallCustomImage = picked.toString()) }
        }
    }
    val pickLarge = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { picked ->
        if (picked != null) {
            viewModel.editSettings { copy(largeImage = PresenceImage.CUSTOM, largeCustomImage = picked.toString()) }
        }
    }

    LaunchedEffect(signedIn) {
        if (signedIn) viewModel.refreshProfile()
    }
    LaunchedEffect(loginState) {
        val failed = loginState as? DiscordLoginState.Failed
        if (failed != null) {
            Toast.makeText(context, failed.message, Toast.LENGTH_LONG).show()
            viewModel.dismissError()
        }
    }
    // Back from browser without an answer: wait briefly so the OAuth callback coroutine lands cleanly first
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        scope.launch {
            delay(1_500L)
            viewModel.cancelWaiting()
        }
    }

    fun launchBrowserOAuth(clientIdOverride: String? = null) {
        if (!clientIdOverride.isNullOrBlank()) {
            viewModel.saveClientId(clientIdOverride)
        }
        val authUri = viewModel.buildAuthorizeUri(clientIdOverride) ?: run {
            showGuideExpanded = true
            return
        }
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, authUri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }.onFailure {
            viewModel.cancelWaiting()
            Toast.makeText(context, "There's no browser to open Discord's login page in.", Toast.LENGTH_LONG).show()
        }
    }

    val density = LocalDensity.current
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val headerBottomPx = with(density) { (statusBarTop + HeaderHeight).toPx() }
    var previewBottomPx by remember { mutableFloatStateOf(Float.MAX_VALUE) }
    val previewHidden by remember(headerBottomPx) {
        derivedStateOf { previewBottomPx < headerBottomPx }
    }

    val scrollState = rememberScrollState()
    val scrollFraction by remember {
        derivedStateOf { (scrollState.value / 110f).coerceIn(0f, 1f) }
    }
    val backdrop = rememberBackdrop(DiscordColors.Canvas)
    val liveStatusText = statusLine(
        oauthReady = viewModel.isOAuthConfigured,
        signedIn = signedIn,
        enabled = settings.enabled,
        connection = connection,
        loginState = loginState,
        missingScope = diagnostics.hasMissingSocialScopeWarning,
    )
    val autoExpandDiagnostics = diagnostics.hasMissingSocialScopeWarning ||
        !diagnostics.lastError.isNullOrBlank() ||
        (signedIn && settings.enabled && connection == PresenceConnection.RETRYING)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(DiscordColors.Canvas),
    ) {
        // Source backdrop layer so the scroll-reactive header and floating preview refract monochrome depth.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .layerBackdrop(backdrop)
                .background(DiscordColors.Canvas),
            contentAlignment = Alignment.TopCenter,
        ) {
            // Subtle monochrome obsidian atmospheric sheen matching Telegram Cloud.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.0f to Color(0xFF14161D).copy(alpha = 0.42f),
                            0.28f to Color(0xFF0A0B0F).copy(alpha = 0.28f),
                            0.70f to Color.Transparent,
                            1.0f to Color(0xFF101218).copy(alpha = 0.30f),
                        ),
                    ),
            )

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 640.dp)
                    .mochyScrollFadeEdge(topFadeHeight = 16.dp, bottomFadeHeight = 32.dp)
                    .verticalScroll(scrollState)
                    .padding(horizontal = 20.dp),
            ) {
                Spacer(Modifier.height(statusBarTop + HeaderHeight + 6.dp))

                BlurredAnimatedText(
                    text = if (signedIn && settings.enabled) connection.label else "Rich presence on your profile",
                    color = DiscordColors.Secondary,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(bottom = 12.dp, start = 4.dp),
                )

                DiscordToggleCard(
                    checked = settings.enabled,
                    onCheckedChange = { on -> viewModel.editSettings { copy(enabled = on) } },
                    status = liveStatusText,
                    enabled = signedIn,
                    connection = connection,
                    hasWarning = diagnostics.hasMissingSocialScopeWarning,
                )

                Spacer(Modifier.height(12.dp))

                DiscordProfileCard(
                    profile = profile.takeIf { signedIn },
                    video = previewVideo,
                    settings = settings,
                    modifier = Modifier.onGloballyPositioned {
                        previewBottomPx = it.boundsInWindow().bottom
                    },
                )

                Spacer(Modifier.height(12.dp))

                AccountButton(
                    oauthReady = viewModel.isOAuthConfigured,
                    signedIn = signedIn,
                    loginState = loginState,
                    onLogin = {
                        if (viewModel.isOAuthConfigured) {
                            launchBrowserOAuth()
                        } else {
                            showGuideExpanded = true
                        }
                    },
                    onLogOut = viewModel::logOut,
                )

                Spacer(Modifier.height(12.dp))

                DiscordDiagnosticsCard(
                    diagnostics = diagnostics,
                    connection = connection,
                    signedIn = signedIn,
                    enabled = settings.enabled,
                    onSendTest = {
                        val message = viewModel.sendTestPresence()
                        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                    },
                    initiallyExpanded = autoExpandDiagnostics,
                )

                if (!signedIn) {
                    Spacer(Modifier.height(12.dp))
                    DiscordHowToLoginCard(
                        clientId = clientIdInput,
                        onClientIdChange = { id ->
                            clientIdInput = id
                            viewModel.saveClientId(id)
                        },
                        hasBuiltInClientId = viewModel.isOAuthConfigured,
                        redirectUri = viewModel.redirectUriFor(clientIdInput),
                        loginState = loginState,
                        onStartOAuth = { id -> launchBrowserOAuth(id) },
                        onConnectToken = { token ->
                            scope.launch {
                                val res = viewModel.connectWithToken(token)
                                if (res.isSuccess) {
                                    Toast.makeText(context, "Signed in with Discord!", Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                        initiallyExpanded = showGuideExpanded,
                    )
                }

                DiscordSectionTitle("CUSTOMIZE")
                DiscordPlaceholderCard()

                DiscordSectionTitle("Options")
                DiscordCard {
                    DiscordCardTitle("Refresh interval")
                    Spacer(Modifier.height(4.dp))
                    DiscordStepSlider(
                        value = settings.refreshSeconds,
                        values = (3..60).toList(),
                        label = { "${it}s" },
                        onValueChange = { seconds -> viewModel.editSettings { copy(refreshSeconds = seconds) } },
                    )
                }

                DiscordSectionTitle("Behaviour")
                DiscordSwitchCard(
                    title = "Clear status when paused",
                    description = "Takes the video off your profile as soon as you pause, and puts it back when you play again.",
                    checked = settings.clearOnPause,
                    onCheckedChange = { on -> viewModel.editSettings { copy(clearOnPause = on) } },
                )

                DiscordSectionTitle("Activity")
                DiscordCard {
                    DiscordCardTitle("Select the activity type")
                    Spacer(Modifier.height(10.dp))
                    DiscordSegmented(
                        options = PresenceKind.entries,
                        selected = settings.kind,
                        label = { it.label },
                        onSelect = { kind -> viewModel.editSettings { copy(kind = kind) } },
                    )
                }
                Spacer(Modifier.height(12.dp))
                DiscordTextCard(
                    title = "Activity name",
                    value = settings.activityName,
                    onValueChange = { text -> viewModel.editSettings { copy(activityName = text) } },
                    hint = "Krypton Player",
                )

                DiscordSectionTitle("Strings customisation")
                DiscordNoticeCard("Empty a box to hide that line")
                Spacer(Modifier.height(12.dp))
                DiscordTextCard(
                    title = "Details string",
                    value = settings.details,
                    onValueChange = { text -> viewModel.editSettings { copy(details = text) } },
                )
                Spacer(Modifier.height(12.dp))
                DiscordTextCard(
                    title = "State string",
                    value = settings.state,
                    onValueChange = { text -> viewModel.editSettings { copy(state = text) } },
                )
                Spacer(Modifier.height(12.dp))
                DiscordTextCard(
                    title = "Large image hover text",
                    value = settings.largeText,
                    onValueChange = { text -> viewModel.editSettings { copy(largeText = text) } },
                )
                Spacer(Modifier.height(12.dp))
                DiscordTextCard(
                    title = "Small image hover text",
                    value = settings.smallText,
                    onValueChange = { text -> viewModel.editSettings { copy(smallText = text) } },
                )

                DiscordSectionTitle("Image customisation")
                DiscordImageSourceCard(
                    title = "Small image source",
                    selected = settings.smallImage,
                    options = PresenceImage.ForSmall,
                    onSelect = { image ->
                        if (image == PresenceImage.CUSTOM && settings.smallCustomImage.isBlank()) {
                            pickSmall.launch(imagesOnly)
                        } else {
                            viewModel.editSettings { copy(smallImage = image) }
                        }
                    },
                    customPicture = settings.smallCustomImage,
                    onCustomPictureChange = { url -> viewModel.editSettings { copy(smallCustomImage = url) } },
                    onPickCustom = { pickSmall.launch(imagesOnly) },
                )
                Spacer(Modifier.height(12.dp))
                DiscordImageSourceCard(
                    title = "Big image source",
                    selected = settings.largeImage,
                    options = PresenceImage.ForLarge,
                    onSelect = { image ->
                        if (image == PresenceImage.CUSTOM && settings.largeCustomImage.isBlank()) {
                            pickLarge.launch(imagesOnly)
                        } else {
                            viewModel.editSettings { copy(largeImage = image) }
                        }
                    },
                    customPicture = settings.largeCustomImage,
                    onCustomPictureChange = { url -> viewModel.editSettings { copy(largeCustomImage = url) } },
                    onPickCustom = { pickLarge.launch(imagesOnly) },
                )

                DiscordSectionTitle("Buttons")
                DiscordButtonCard(
                    title = "1st button",
                    button = settings.button1,
                    onChange = { button -> viewModel.editSettings { copy(button1 = button) } },
                )
                Spacer(Modifier.height(12.dp))
                DiscordButtonCard(
                    title = "2nd button",
                    button = settings.button2,
                    onChange = { button -> viewModel.editSettings { copy(button2 = button) } },
                )
                Text(
                    text = "Discord only shows the buttons to other people, never on your own profile.",
                    color = DiscordColors.Secondary,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(start = 4.dp, top = 10.dp),
                )

                // Room for the floating frosted live preview over the bottom cards
                Spacer(Modifier.height(220.dp))
            }
        }

        // Scroll-reactive frosted obsidian glass top bar matching AboutScreen / Telegram Cloud.
        MochyScrollBlurHeader(
            scrollFraction = scrollFraction,
            backdrop = backdrop,
            tintColor = DiscordColors.Canvas,
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            val easedScroll = MochyMotion.EaseOut.transform(scrollFraction)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 640.dp)
                    .align(Alignment.Center)
                    .height(HeaderHeight)
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    shape = CircleShape,
                    color = Color(0xE0181A22),
                    border = BorderStroke(0.75.dp, DiscordColors.BorderStrong),
                ) {
                    IconButton(
                        onClick = onNavigateUp,
                        modifier = Modifier.size(38.dp),
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.mochy_arrow_back_ios),
                            contentDescription = "Back",
                            tint = DiscordColors.Primary,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    Text(
                        text = "Discord",
                        fontSize = (22f - 3f * easedScroll).sp,
                        fontWeight = FontWeight.Bold,
                        color = DiscordColors.Primary,
                        maxLines = 1,
                    )
                    BlurredAnimatedText(
                        text = liveStatusText,
                        color = if (diagnostics.hasMissingSocialScopeWarning) {
                            DiscordColors.ErrorRose
                        } else {
                            DiscordColors.Secondary
                        },
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }

        DiscordFloatingPreview(
            visible = previewHidden,
            video = previewVideo,
            settings = settings,
            backdrop = backdrop,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .widthIn(max = 640.dp)
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp),
        )
    }
}

private fun statusLine(
    oauthReady: Boolean,
    signedIn: Boolean,
    enabled: Boolean,
    connection: PresenceConnection,
    loginState: DiscordLoginState,
    missingScope: Boolean,
): String = when {
    loginState == DiscordLoginState.Finishing -> "Signing in…"
    !signedIn && !oauthReady -> "Set up sign-in below to turn it on"
    !signedIn -> "Log in below to turn it on"
    missingScope -> "Missing social presence scope"
    !enabled -> "Off — toggle on to broadcast"
    connection == PresenceConnection.LIVE -> "Live on your profile now"
    connection == PresenceConnection.CONNECTING -> "Connecting to Discord…"
    connection == PresenceConnection.RETRYING -> "Can't reach Discord • retrying…"
    else -> "Ready • shows when you play"
}

@Composable
private fun AccountButton(
    oauthReady: Boolean,
    signedIn: Boolean,
    loginState: DiscordLoginState,
    onLogin: () -> Unit,
    onLogOut: () -> Unit,
) {
    val (text, action) = when {
        signedIn -> "Log out from Discord" to onLogOut
        loginState == DiscordLoginState.Finishing -> "Signing in…" to null
        loginState == DiscordLoginState.InBrowser -> "Waiting for Discord… Tap to open it again" to onLogin
        !oauthReady -> "Sign in with Discord" to onLogin
        else -> "Log in with Discord" to onLogin
    }
    val inviting = !signedIn
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp)
            .clip(CircleShape)
            .background(if (inviting) DiscordColors.ButtonPrimaryFill else DiscordColors.Card)
            .border(
                0.75.dp,
                if (inviting) Color.Transparent else DiscordColors.BorderStrong,
                CircleShape,
            )
            .clickable(enabled = action != null) { action?.invoke() },
    ) {
        BlurredAnimatedText(
            text = text,
            color = when {
                action == null -> DiscordColors.Secondary
                inviting -> DiscordColors.ButtonPrimaryInk
                else -> DiscordColors.Primary
            },
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
    if (inviting) {
        LoginNote(
            text = if (oauthReady) {
                "Opens Discord's own login page in your browser. Your password stays with Discord."
            } else {
                "Follow the 3 steps below to connect in browser, or paste your token directly."
            },
            modifier = Modifier.padding(top = 8.dp),
        )
        LoginNote(
            text = "Discord's page bundles status sharing permissions. Krypton only reads your name and picture, and shows what you're watching.",
            modifier = Modifier.padding(top = 4.dp, bottom = 6.dp),
        )
    }
}

@Composable
private fun LoginNote(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        color = DiscordColors.Secondary,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        textAlign = TextAlign.Center,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
    )
}
