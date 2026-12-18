package dev.roxy.kryptonplayer.settings.screens.discord

import android.content.Intent
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.roxy.kryptonplayer.core.data.discord.DiscordAuthManager
import dev.roxy.kryptonplayer.core.data.discord.DiscordLoginState
import dev.roxy.kryptonplayer.core.data.discord.PresenceButtonConfig
import dev.roxy.kryptonplayer.core.data.discord.PresenceButtonTarget
import dev.roxy.kryptonplayer.core.data.discord.PresenceFormatter
import dev.roxy.kryptonplayer.core.data.discord.PresenceImage
import dev.roxy.kryptonplayer.core.data.discord.PresenceKind
import dev.roxy.kryptonplayer.core.ui.components.MochiSectionLabel
import dev.roxy.kryptonplayer.core.ui.components.MochiSettingsCard
import dev.roxy.kryptonplayer.core.ui.components.MochiSettingsColors
import dev.roxy.kryptonplayer.core.ui.components.MochiSubScreenTopBar
import dev.roxy.kryptonplayer.core.ui.components.MochiSwitch
import dev.roxy.kryptonplayer.core.ui.components.mochyHighlightTarget
import dev.roxy.kryptonplayer.core.ui.designsystem.NextIcons
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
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

    var showConnectSheet by remember { mutableStateOf(false) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.cancelWaiting()
        if (signedIn) viewModel.refreshProfile()
    }

    LaunchedEffect(loginState) {
        val failed = loginState as? DiscordLoginState.Failed
        if (failed != null) {
            Toast.makeText(
                context,
                failed.message,
                Toast.LENGTH_LONG,
            ).show()
            viewModel.dismissError()
        }
    }

    fun launchBrowserOAuth(overrideClientId: String? = null) {
        val authUri = viewModel.buildAuthorizeUri(overrideClientId) ?: run {
            showConnectSheet = true
            return
        }
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, authUri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }.onFailure {
            viewModel.cancelWaiting()
            Toast.makeText(context, "No browser app found to open Discord sign-in.", Toast.LENGTH_LONG).show()
        }
    }

    if (showConnectSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showConnectSheet = false },
            sheetState = sheetState,
            containerColor = MochiSettingsColors.Canvas,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        ) {
            DiscordConnectSheetContent(
                initialClientId = settings.customClientId.ifBlank { viewModel.effectiveClientId },
                isBusy = loginState == DiscordLoginState.Finishing,
                onConnectWithToken = { token ->
                    scope.launch {
                        val res = viewModel.connectWithToken(token)
                        if (res.isSuccess) {
                            showConnectSheet = false
                            Toast.makeText(context, "Discord account connected!", Toast.LENGTH_SHORT).show()
                        }
                    }
                },
                onLaunchOAuth = { clientId ->
                    showConnectSheet = false
                    launchBrowserOAuth(clientId)
                },
                onDismiss = { showConnectSheet = false },
            )
        }
    }

    Scaffold(
        containerColor = MochiSettingsColors.Canvas,
        topBar = {
            MochiSubScreenTopBar(
                title = "Discord Rich Presence",
                subtitle = if (signedIn) connection.label else "Mochi RPC integration",
                onNavigateUp = onNavigateUp,
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MochiSettingsColors.Canvas)
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 640.dp),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 48.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item(key = "discord_preview_card") {
                    DiscordProfilePreviewCard(
                        profile = profile,
                        signedIn = signedIn,
                        connection = connection,
                        nowPlaying = nowPlaying,
                        settings = settings,
                    )
                }

                item(key = "discord_auth_actions") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (!signedIn) {
                            Button(
                                onClick = {
                                    if (viewModel.isOAuthConfigured) {
                                        launchBrowserOAuth()
                                    } else {
                                        showConnectSheet = true
                                    }
                                },
                                enabled = loginState != DiscordLoginState.Finishing,
                                shape = RoundedCornerShape(16.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = DiscordColors.Blurple,
                                    contentColor = Color.White,
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp),
                            ) {
                                if (loginState == DiscordLoginState.Finishing) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = Color.White,
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                } else {
                                    Icon(
                                        painter = painterResource(id = NextIcons.Discord),
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                }
                                Text(
                                    text = when (loginState) {
                                        DiscordLoginState.InBrowser -> "Waiting for browser…"
                                        DiscordLoginState.Finishing -> "Connecting…"
                                        else -> "Connect Discord"
                                    },
                                    fontWeight = FontWeight.Bold,
                                )
                            }

                            OutlinedButton(
                                onClick = { showConnectSheet = true },
                                shape = RoundedCornerShape(16.dp),
                                border = BorderStroke(0.85.dp, MochiSettingsColors.Border),
                                modifier = Modifier.height(48.dp),
                            ) {
                                Text(
                                    text = "Token / App ID",
                                    color = MochiSettingsColors.TextPrimary,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        } else {
                            OutlinedButton(
                                onClick = { viewModel.refreshProfile() },
                                shape = RoundedCornerShape(16.dp),
                                border = BorderStroke(0.85.dp, MochiSettingsColors.Border),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(46.dp),
                            ) {
                                Text(
                                    text = "Refresh Profile",
                                    color = MochiSettingsColors.TextPrimary,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            OutlinedButton(
                                onClick = { viewModel.logOut() },
                                shape = RoundedCornerShape(16.dp),
                                border = BorderStroke(0.85.dp, Color(0xFFEF4444).copy(alpha = 0.45f)),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(46.dp),
                            ) {
                                Text(
                                    text = "Sign Out",
                                    color = Color(0xFFFCA5A5),
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                }

                item(key = "discord_section_controls") {
                    MochiSectionLabel(text = "Rich Presence Controls")
                    MochiSettingsCard(
                        modifier = Modifier.mochyHighlightTarget("discord_rpc_toggle"),
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            DiscordSwitchRow(
                                title = "Enable Discord Rich Presence",
                                subtitle = if (!signedIn) {
                                    "Connect Discord above to start broadcasting"
                                } else {
                                    "Broadcast active cinema playback live to Discord friends"
                                },
                                checked = settings.enabled,
                                onCheckedChange = { enabled ->
                                    viewModel.editSettings { copy(enabled = enabled) }
                                },
                            )
                            HorizontalDivider(thickness = 0.6.dp, color = MochiSettingsColors.Divider)
                            DiscordSwitchRow(
                                title = "Clear Status When Paused",
                                subtitle = "Remove status immediately on pause instead of freezing timestamp",
                                checked = settings.clearOnPause,
                                onCheckedChange = { clear ->
                                    viewModel.editSettings { copy(clearOnPause = clear) }
                                },
                            )
                            HorizontalDivider(thickness = 0.6.dp, color = MochiSettingsColors.Divider)
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text(
                                    text = "Gateway Update Cadence",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MochiSettingsColors.TextPrimary,
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf(3, 5, 10, 15, 30).forEach { sec ->
                                        val selected = settings.refreshSeconds == sec
                                        DiscordSelectChip(
                                            label = "${sec}s",
                                            selected = selected,
                                            onClick = { viewModel.editSettings { copy(refreshSeconds = sec) } },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                item(key = "discord_section_activity") {
                    MochiSectionLabel(text = "Activity Mode & Text Lines")
                    MochiSettingsCard {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(
                                text = "Status Prefix Type",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MochiSettingsColors.TextSecondary,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                PresenceKind.entries.forEach { kind ->
                                    DiscordSelectChip(
                                        label = kind.label,
                                        selected = settings.kind == kind,
                                        onClick = { viewModel.editSettings { copy(kind = kind) } },
                                    )
                                }
                            }

                            DiscordTemplateField(
                                label = "Activity Name",
                                value = settings.activityName,
                                onValueChange = { value ->
                                    viewModel.editSettings { copy(activityName = value) }
                                },
                            )
                            DiscordTemplateField(
                                label = "Top Line (Details)",
                                value = settings.details,
                                onValueChange = { value ->
                                    viewModel.editSettings { copy(details = value) }
                                },
                            )
                            DiscordTemplateField(
                                label = "Second Line (State)",
                                value = settings.state,
                                onValueChange = { value ->
                                    viewModel.editSettings { copy(state = value) }
                                },
                            )

                            Text(
                                text = "Supported placeholders (tap to append to Second Line):",
                                style = MaterialTheme.typography.labelSmall,
                                color = MochiSettingsColors.TextSecondary,
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                PresenceFormatter.Placeholders.forEach { (token, _) ->
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = MochiSettingsColors.Row,
                                        border = BorderStroke(0.6.dp, MochiSettingsColors.BorderSubtle),
                                        modifier = Modifier.clickable {
                                            viewModel.editSettings {
                                                val updated = if (state.isBlank()) token else "$state $token"
                                                copy(state = updated)
                                            }
                                        },
                                    ) {
                                        Text(
                                            text = token,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MochiSettingsColors.TextPrimary,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                item(key = "discord_section_images") {
                    MochiSectionLabel(text = "Artwork & Badges")
                    MochiSettingsCard {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(
                                text = "Large Cover Slot",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MochiSettingsColors.TextSecondary,
                            )
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                PresenceImage.ForLarge.forEach { choice ->
                                    DiscordSelectChip(
                                        label = choice.label,
                                        selected = settings.largeImage == choice,
                                        onClick = { viewModel.editSettings { copy(largeImage = choice) } },
                                    )
                                }
                            }

                            AnimatedVisibility(visible = settings.largeImage == PresenceImage.CUSTOM) {
                                DiscordTemplateField(
                                    label = "Custom Large Artwork HTTPS URL",
                                    value = settings.largeCustomImage,
                                    onValueChange = { url ->
                                        viewModel.editSettings { copy(largeCustomImage = url) }
                                    },
                                )
                            }

                            DiscordTemplateField(
                                label = "Cover Hover Caption",
                                value = settings.largeText,
                                onValueChange = { value ->
                                    viewModel.editSettings { copy(largeText = value) }
                                },
                            )

                            HorizontalDivider(thickness = 0.6.dp, color = MochiSettingsColors.Divider)

                            Text(
                                text = "Small Corner Badge",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MochiSettingsColors.TextSecondary,
                            )
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                PresenceImage.ForSmall.forEach { choice ->
                                    DiscordSelectChip(
                                        label = choice.label,
                                        selected = settings.smallImage == choice,
                                        onClick = { viewModel.editSettings { copy(smallImage = choice) } },
                                    )
                                }
                            }
                        }
                    }
                }

                item(key = "discord_section_buttons") {
                    MochiSectionLabel(text = "Profile Action Buttons")
                    DiscordButtonEditorCard(
                        title = "Button 1",
                        button = settings.button1,
                        onUpdate = { updated -> viewModel.editSettings { copy(button1 = updated) } },
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    DiscordButtonEditorCard(
                        title = "Button 2",
                        button = settings.button2,
                        onUpdate = { updated -> viewModel.editSettings { copy(button2 = updated) } },
                    )
                    Text(
                        text = "Tip: Leave button label blank to hide that button on Discord. Requires an Application Client ID for external buttons.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MochiSettingsColors.TextMuted,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun DiscordConnectSheetContent(
    initialClientId: String,
    isBusy: Boolean,
    onConnectWithToken: (String) -> Unit,
    onLaunchOAuth: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var selectedMode by remember { mutableIntStateOf(if (initialClientId.isNotBlank()) 1 else 0) }
    var tokenInput by remember { mutableStateOf("") }
    var clientIdInput by remember { mutableStateOf(initialClientId) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "Connect Discord Account",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MochiSettingsColors.TextPrimary,
        )
        Text(
            text = "Sign in with a Discord session token directly or link your Discord Developer Application via PKCE OAuth2.",
            style = MaterialTheme.typography.bodySmall,
            color = MochiSettingsColors.TextSecondary,
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DiscordSelectChip(
                label = "Direct Token",
                selected = selectedMode == 0,
                onClick = { selectedMode = 0 },
            )
            DiscordSelectChip(
                label = "OAuth2 PKCE (App ID)",
                selected = selectedMode == 1,
                onClick = { selectedMode = 1 },
            )
        }

        if (selectedMode == 0) {
            DiscordTemplateField(
                label = "Discord OAuth / Session Token",
                value = tokenInput,
                onValueChange = { tokenInput = it },
                isSecret = true,
            )
            Button(
                onClick = { onConnectWithToken(tokenInput) },
                enabled = !isBusy && tokenInput.trim().length >= 20,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = DiscordColors.Blurple),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
            ) {
                Text(
                    text = if (isBusy) "Verifying…" else "Verify & Connect",
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                )
            }
        } else {
            DiscordTemplateField(
                label = "Discord Application Client ID",
                value = clientIdInput,
                onValueChange = { clientIdInput = it.filter(Char::isDigit) },
            )
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MochiSettingsColors.Stage,
                border = BorderStroke(0.6.dp, MochiSettingsColors.BorderSubtle),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        clipboard.setText(AnnotatedString(DiscordAuthManager.CUSTOM_CALLBACK_URI))
                        Toast.makeText(context, "Copied redirect URI", Toast.LENGTH_SHORT).show()
                    },
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        text = "OAuth2 Redirect URI (tap to copy)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MochiSettingsColors.TextSecondary,
                    )
                    Text(
                        text = DiscordAuthManager.CUSTOM_CALLBACK_URI,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFFB5BFFF),
                    )
                }
            }
            Button(
                onClick = { onLaunchOAuth(clientIdInput.trim()) },
                enabled = clientIdInput.trim().length >= 10,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = DiscordColors.Blurple),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
            ) {
                Text(
                    text = "Open Discord OAuth in Browser",
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                )
            }
        }

        OutlinedButton(
            onClick = onDismiss,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(0.75.dp, MochiSettingsColors.Border),
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp),
        ) {
            Text(text = "Cancel", color = MochiSettingsColors.TextSecondary)
        }
        Spacer(modifier = Modifier.height(6.dp))
    }
}

@Composable
private fun DiscordButtonEditorCard(
    title: String,
    button: PresenceButtonConfig,
    onUpdate: (PresenceButtonConfig) -> Unit,
) {
    MochiSettingsCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MochiSettingsColors.TextPrimary,
            )
            DiscordTemplateField(
                label = "Button Label (blank hides button)",
                value = button.text,
                onValueChange = { onUpdate(button.copy(text = it)) },
            )
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PresenceButtonTarget.entries.forEach { target ->
                    DiscordSelectChip(
                        label = target.label,
                        selected = button.target == target,
                        onClick = { onUpdate(button.copy(target = target)) },
                    )
                }
            }
        }
    }
}

@Composable
private fun DiscordSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MochiSettingsColors.TextPrimary,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MochiSettingsColors.TextSecondary,
            )
        }
        MochiSwitch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun DiscordSelectChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (selected) DiscordColors.Blurple.copy(alpha = 0.24f) else MochiSettingsColors.Row,
        border = BorderStroke(
            width = if (selected) 1.dp else 0.65.dp,
            color = if (selected) DiscordColors.Blurple else MochiSettingsColors.BorderSubtle,
        ),
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) Color.White else MochiSettingsColors.TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        )
    }
}

@Composable
private fun DiscordTemplateField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    isSecret: Boolean = false,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        label = { Text(text = label, fontSize = 12.sp) },
        visualTransformation = if (isSecret) {
            PasswordVisualTransformation()
        } else {
            androidx.compose.ui.text.input.VisualTransformation.None
        },
        shape = RoundedCornerShape(14.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = DiscordColors.Blurple,
            unfocusedBorderColor = MochiSettingsColors.Border,
            focusedTextColor = MochiSettingsColors.TextPrimary,
            unfocusedTextColor = MochiSettingsColors.TextPrimary,
            focusedLabelColor = Color(0xFFB5BFFF),
            unfocusedLabelColor = MochiSettingsColors.TextSecondary,
            focusedContainerColor = MochiSettingsColors.Stage,
            unfocusedContainerColor = MochiSettingsColors.Stage,
        ),
        modifier = Modifier.fillMaxWidth(),
    )
}
