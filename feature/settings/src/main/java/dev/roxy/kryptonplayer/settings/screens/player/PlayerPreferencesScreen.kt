package dev.roxy.kryptonplayer.settings.screens.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.roxy.kryptonplayer.core.common.extensions.isPipFeatureSupported
import dev.roxy.kryptonplayer.core.common.extensions.round
import dev.roxy.kryptonplayer.core.common.extensions.toString
import dev.roxy.kryptonplayer.core.model.ControlButtonsPosition
import dev.roxy.kryptonplayer.core.model.PlayerPreferences
import dev.roxy.kryptonplayer.core.model.Resume
import dev.roxy.kryptonplayer.core.model.ScreenOrientation
import dev.roxy.kryptonplayer.core.ui.R
import dev.roxy.kryptonplayer.core.ui.components.ClickablePreferenceItem
import dev.roxy.kryptonplayer.core.ui.components.MochiCategoryHeroCard
import dev.roxy.kryptonplayer.core.ui.components.MochiMiniSegmented
import dev.roxy.kryptonplayer.core.ui.components.MochiPreviewFrame
import dev.roxy.kryptonplayer.core.ui.components.MochiSectionLabel
import dev.roxy.kryptonplayer.core.ui.components.MochiSettingsCard
import dev.roxy.kryptonplayer.core.ui.components.MochiSettingsColors
import dev.roxy.kryptonplayer.core.ui.components.MochiSubScreenTopBar
import dev.roxy.kryptonplayer.core.ui.components.PreferenceSlider
import dev.roxy.kryptonplayer.core.ui.components.PreferenceSwitch
import dev.roxy.kryptonplayer.core.ui.components.RadioTextButton
import dev.roxy.kryptonplayer.core.ui.components.mochyHighlightTarget
import dev.roxy.kryptonplayer.core.ui.designsystem.NextIcons
import dev.roxy.kryptonplayer.core.ui.preview.DayNightPreview
import dev.roxy.kryptonplayer.core.ui.theme.KryptonPlayerTheme
import dev.roxy.kryptonplayer.settings.composables.OptionsDialog
import dev.roxy.kryptonplayer.settings.extensions.name

@Composable
fun PlayerPreferencesScreen(
    onNavigateUp: () -> Unit,
    viewModel: PlayerPreferencesViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    PlayerPreferencesContent(
        uiState = uiState,
        onEvent = viewModel::onEvent,
        onNavigateUp = onNavigateUp,
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PlayerPreferencesContent(
    uiState: PlayerPreferencesUiState,
    onEvent: (PlayerPreferencesUiEvent) -> Unit,
    onNavigateUp: () -> Unit = {},
) {
    val prefs = uiState.preferences
    val isPipSupported = LocalContext.current.isPipFeatureSupported
    val resetIconButtonColors = IconButtonDefaults.filledIconButtonColors(
        containerColor = MochiSettingsColors.Row,
        contentColor = MochiSettingsColors.TextPrimary,
    )

    val speedLabel = "${prefs.defaultPlaybackSpeed.round(1).toString(decimalPlaces = 1)}x"
    val heroBadges = remember(speedLabel, isPipSupported, prefs.autoPip, prefs.autoplay) {
        buildList {
            add("$speedLabel Speed")
            if (isPipSupported) {
                add(if (prefs.autoPip) "Auto PiP" else "PiP Off")
            }
            add(if (prefs.autoplay) "Autoplay" else "Single Play")
        }
    }

    Scaffold(
        topBar = {
            MochiSubScreenTopBar(
                title = stringResource(id = R.string.player_name),
                subtitle = "HUD timing, speed, PiP & resume",
                onNavigateUp = onNavigateUp,
            )
        },
        containerColor = MochiSettingsColors.Canvas,
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(state = rememberScrollState())
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 620.dp)
                    .padding(horizontal = 16.dp)
                    .navigationBarsPadding(),
            ) {
                Spacer(modifier = Modifier.height(14.dp))

                MochiCategoryHeroCard(
                    lottieRes = R.raw.mochy_anim_player_cinema,
                    title = "Playback Cinema",
                    subtitle = "Controls timing, PiP, resume & speed",
                    badges = heroBadges,
                    lottieSize = 44.dp,
                    lottieSpeed = 0.7f,
                )

                MochiSectionLabel(text = stringResource(id = R.string.interface_name))
                Column(
                    modifier = Modifier.mochyHighlightTarget("player_interface", cornerRadius = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    CinemaControlsPreviewCard(
                        prefs = prefs,
                        speedLabel = speedLabel,
                        onSelectButtonsPosition = { position ->
                            onEvent(PlayerPreferencesUiEvent.UpdatePreferredControlButtonsPosition(position))
                        },
                        onOpenAlignmentDialog = {
                            onEvent(PlayerPreferencesUiEvent.ShowDialog(PlayerPreferenceDialog.ControlButtonsDialog))
                        },
                    )

                    Column(
                        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                    ) {
                        PreferenceSwitch(
                            title = stringResource(id = R.string.material_you_controls),
                            description = stringResource(id = R.string.material_you_controls_description),
                            icon = NextIcons.Appearance,
                            isChecked = prefs.useMaterialYouControls,
                            onClick = { onEvent(PlayerPreferencesUiEvent.ToggleUseMaterialYouControls) },
                            isFirstItem = true,
                        )
                        PreferenceSlider(
                            title = stringResource(R.string.controller_timeout),
                            description = stringResource(R.string.seconds, prefs.controllerAutoHideTimeout),
                            icon = NextIcons.Timer,
                            value = prefs.controllerAutoHideTimeout.toFloat(),
                            valueRange = 1.0f..60.0f,
                            onValueChange = { onEvent(PlayerPreferencesUiEvent.UpdateControlAutoHideTimeout(it.toInt())) },
                            trailingContent = {
                                FilledIconButton(
                                    onClick = {
                                        onEvent(
                                            PlayerPreferencesUiEvent.UpdateControlAutoHideTimeout(
                                                PlayerPreferences.DEFAULT_CONTROLLER_AUTO_HIDE_TIMEOUT,
                                            ),
                                        )
                                    },
                                    colors = resetIconButtonColors,
                                ) {
                                    Icon(
                                        imageVector = NextIcons.History,
                                        contentDescription = stringResource(id = R.string.reset_controller_timeout),
                                    )
                                }
                            },
                        )
                        PreferenceSwitch(
                            title = "Seekbar Thumbnails",
                            description = "Show video preview while scrubbing the seekbar",
                            icon = NextIcons.Video,
                            isChecked = prefs.showSeekbarThumbnails,
                            onClick = { onEvent(PlayerPreferencesUiEvent.ToggleSeekbarThumbnails) },
                        )
                        PreferenceSwitch(
                            title = "Buffer & Speed Indicator",
                            description = "Show live download speed (Mbps) and cache beside Pause",
                            icon = NextIcons.Speed,
                            isChecked = prefs.showBufferSpeed,
                            onClick = { onEvent(PlayerPreferencesUiEvent.ToggleShowBufferSpeed) },
                            isLastItem = true,
                        )
                    }
                }

                MochiSectionLabel(text = stringResource(id = R.string.playback))
                Column(
                    modifier = Modifier.mochyHighlightTarget("player_playback", cornerRadius = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                ) {
                    ClickablePreferenceItem(
                        title = stringResource(id = R.string.resume),
                        description = stringResource(id = R.string.resume_description),
                        icon = NextIcons.Resume,
                        onClick = { onEvent(PlayerPreferencesUiEvent.ShowDialog(PlayerPreferenceDialog.ResumeDialog)) },
                        isFirstItem = true,
                    )
                    PreferenceSlider(
                        title = stringResource(id = R.string.default_playback_speed),
                        description = speedLabel,
                        icon = NextIcons.Speed,
                        value = prefs.defaultPlaybackSpeed,
                        valueRange = 0.2f..4.0f,
                        onValueChange = { onEvent(PlayerPreferencesUiEvent.UpdateDefaultPlaybackSpeed(it)) },
                        trailingContent = {
                            FilledIconButton(
                                onClick = { onEvent(PlayerPreferencesUiEvent.UpdateDefaultPlaybackSpeed(1f)) },
                                colors = resetIconButtonColors,
                            ) {
                                Icon(
                                    imageVector = NextIcons.History,
                                    contentDescription = stringResource(id = R.string.reset_default_playback_speed),
                                )
                            }
                        },
                    )
                    PreferenceSwitch(
                        title = stringResource(id = R.string.autoplay_settings),
                        description = stringResource(
                            id = R.string.autoplay_settings_description,
                        ),
                        icon = NextIcons.Player,
                        isChecked = prefs.autoplay,
                        onClick = { onEvent(PlayerPreferencesUiEvent.ToggleAutoplay) },
                    )
                    if (isPipSupported) {
                        PreferenceSwitch(
                            title = stringResource(id = R.string.pip_settings),
                            description = stringResource(
                                id = R.string.pip_settings_description,
                            ),
                            icon = NextIcons.Pip,
                            isChecked = prefs.autoPip,
                            onClick = { onEvent(PlayerPreferencesUiEvent.ToggleAutoPip) },
                        )
                    }
                    PreferenceSwitch(
                        title = stringResource(id = R.string.background_play),
                        description = stringResource(
                            id = R.string.background_play_description,
                        ),
                        icon = NextIcons.Headset,
                        isChecked = prefs.autoBackgroundPlay,
                        onClick = { onEvent(PlayerPreferencesUiEvent.ToggleAutoBackgroundPlay) },
                    )
                    PreferenceSwitch(
                        title = stringResource(id = R.string.remember_brightness_level),
                        description = stringResource(
                            id = R.string.remember_brightness_level_description,
                        ),
                        icon = NextIcons.Brightness,
                        isChecked = prefs.rememberPlayerBrightness,
                        onClick = { onEvent(PlayerPreferencesUiEvent.ToggleRememberBrightnessLevel) },
                    )
                    PreferenceSwitch(
                        title = stringResource(id = R.string.remember_selections),
                        description = stringResource(id = R.string.remember_selections_description),
                        icon = NextIcons.Selection,
                        isChecked = prefs.rememberSelections,
                        onClick = { onEvent(PlayerPreferencesUiEvent.ToggleRememberSelections) },
                    )
                    ClickablePreferenceItem(
                        title = stringResource(id = R.string.player_screen_orientation),
                        description = prefs.playerScreenOrientation.name(),
                        icon = NextIcons.Rotation,
                        onClick = {
                            onEvent(PlayerPreferencesUiEvent.ShowDialog(PlayerPreferenceDialog.PlayerScreenOrientationDialog))
                        },
                        isLastItem = true,
                    )
                }

                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }

    uiState.showDialog?.let { showDialog ->
        when (showDialog) {
            PlayerPreferenceDialog.ResumeDialog -> {
                OptionsDialog(
                    text = stringResource(id = R.string.resume),
                    onDismissClick = { onEvent(PlayerPreferencesUiEvent.ShowDialog(null)) },
                ) {
                    items(Resume.entries.toTypedArray()) {
                        RadioTextButton(
                            text = it.name(),
                            selected = (it == prefs.resume),
                            onClick = {
                                onEvent(PlayerPreferencesUiEvent.UpdatePlaybackResume(it))
                                onEvent(PlayerPreferencesUiEvent.ShowDialog(null))
                            },
                        )
                    }
                }
            }

            PlayerPreferenceDialog.PlayerScreenOrientationDialog -> {
                OptionsDialog(
                    text = stringResource(id = R.string.player_screen_orientation),
                    onDismissClick = { onEvent(PlayerPreferencesUiEvent.ShowDialog(null)) },
                ) {
                    items(ScreenOrientation.entries.toTypedArray()) {
                        RadioTextButton(
                            text = it.name(),
                            selected = it == prefs.playerScreenOrientation,
                            onClick = {
                                onEvent(PlayerPreferencesUiEvent.UpdatePreferredPlayerOrientation(it))
                                onEvent(PlayerPreferencesUiEvent.ShowDialog(null))
                            },
                        )
                    }
                }
            }

            PlayerPreferenceDialog.ControlButtonsDialog -> {
                OptionsDialog(
                    text = stringResource(id = R.string.control_buttons_alignment),
                    onDismissClick = { onEvent(PlayerPreferencesUiEvent.ShowDialog(null)) },
                ) {
                    items(ControlButtonsPosition.entries.toTypedArray()) {
                        RadioTextButton(
                            text = it.name(),
                            selected = it == prefs.controlButtonsPosition,
                            onClick = {
                                onEvent(PlayerPreferencesUiEvent.UpdatePreferredControlButtonsPosition(it))
                                onEvent(PlayerPreferencesUiEvent.ShowDialog(null))
                            },
                        )
                    }
                }
            }
        }
    }
}

/**
 * Interactive 16:9 Cinema Controls HUD preview showing live speed, auto-hide timeout,
 * Material You vs obsidian accent, seekbar thumbnail popover, and control button alignment.
 */
@Composable
private fun CinemaControlsPreviewCard(
    prefs: PlayerPreferences,
    speedLabel: String,
    onSelectButtonsPosition: (ControlButtonsPosition) -> Unit,
    onOpenAlignmentDialog: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    var isPreviewPlaying by remember { mutableStateOf(true) }

    val playPillScale by animateFloatAsState(
        targetValue = if (isPreviewPlaying) 1f else 0.92f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
        label = "cinema_play_scale",
    )
    val accentBg by animateColorAsState(
        targetValue = if (prefs.useMaterialYouControls) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MochiSettingsColors.AccentWhite
        },
        animationSpec = tween(durationMillis = 200),
        label = "cinema_hud_accent_bg",
    )
    val accentContent by animateColorAsState(
        targetValue = if (prefs.useMaterialYouControls) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MochiSettingsColors.Canvas
        },
        animationSpec = tween(durationMillis = 200),
        label = "cinema_hud_accent_fg",
    )

    val isButtonsRight = prefs.controlButtonsPosition == ControlButtonsPosition.RIGHT

    MochiSettingsCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenAlignmentDialog),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = "Cinema Controls Preview",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = MochiSettingsColors.TextPrimary,
                    )
                    Text(
                        text = "${if (prefs.useMaterialYouControls) "Dynamic theme" else "Obsidian HUD"} · ${prefs.controlButtonsPosition.name()} dock",
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                        color = MochiSettingsColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MochiSettingsColors.Row,
                    border = BorderStroke(0.6.dp, MochiSettingsColors.BorderSubtle),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.mochy_ic_replay),
                            contentDescription = null,
                            tint = MochiSettingsColors.TextSecondary,
                            modifier = Modifier.size(12.dp),
                        )
                        Text(
                            text = "${prefs.controllerAutoHideTimeout}s",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = MochiSettingsColors.TextPrimary,
                        )
                    }
                }
            }

            MochiPreviewFrame(
                aspectRatio = 16f / 9f,
                showBottomFade = true,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color(0xFF101218),
                                    Color(0xFF0A0B0E),
                                    Color(0xFF060709),
                                ),
                            ),
                        )
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    // Top HUD bar with media tag and auto-hide readout
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.mochy_ic_autoplay),
                                contentDescription = null,
                                tint = MochiSettingsColors.TextSecondary,
                                modifier = Modifier.size(13.dp),
                            )
                            Text(
                                text = "Cinema Stage",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Medium,
                                ),
                                color = MochiSettingsColors.TextSecondary,
                            )
                        }

                        Surface(
                            shape = CircleShape,
                            color = MochiSettingsColors.CardElevated.copy(alpha = 0.92f),
                            border = BorderStroke(0.6.dp, MochiSettingsColors.BorderSubtle),
                        ) {
                            Text(
                                text = "AUTO-HIDE ${prefs.controllerAutoHideTimeout}s",
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    letterSpacing = 0.3.sp,
                                ),
                                color = MochiSettingsColors.TextPrimary,
                            )
                        }
                    }

                    // Center playback pill & speed indicator
                    Row(
                        modifier = Modifier.align(Alignment.Center),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MochiSettingsColors.CardElevated.copy(alpha = 0.85f),
                            border = BorderStroke(0.6.dp, MochiSettingsColors.BorderSubtle),
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.mochy_ic_replay),
                                contentDescription = null,
                                tint = MochiSettingsColors.TextSecondary,
                                modifier = Modifier
                                    .padding(7.dp)
                                    .size(14.dp),
                            )
                        }

                        Surface(
                            modifier = Modifier
                                .size(42.dp)
                                .graphicsLayer {
                                    scaleX = playPillScale
                                    scaleY = playPillScale
                                },
                            shape = CircleShape,
                            color = accentBg,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                isPreviewPlaying = !isPreviewPlaying
                            },
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (isPreviewPlaying) NextIcons.Pause else NextIcons.Play,
                                    contentDescription = null,
                                    tint = accentContent,
                                    modifier = Modifier.size(21.dp),
                                )
                            }
                        }

                        Surface(
                            shape = CircleShape,
                            color = MochiSettingsColors.CardElevated.copy(alpha = 0.9f),
                            border = BorderStroke(0.6.dp, MochiSettingsColors.BorderSubtle),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    painter = painterResource(id = R.drawable.mochy_ic_slow_motion),
                                    contentDescription = null,
                                    tint = MochiSettingsColors.TextSecondary,
                                    modifier = Modifier.size(12.dp),
                                )
                                Text(
                                    text = speedLabel,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    ),
                                    color = MochiSettingsColors.TextPrimary,
                                )
                            }
                        }
                    }

                    // Bottom seekbar, thumbnail preview & button alignment bar
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        AnimatedVisibility(
                            visible = prefs.showSeekbarThumbnails,
                            enter = fadeIn(tween(180)),
                            exit = fadeOut(tween(150)),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.38f),
                                contentAlignment = Alignment.CenterEnd,
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = MochiSettingsColors.CardElevated,
                                    border = BorderStroke(0.7.dp, MochiSettingsColors.Border),
                                ) {
                                    Text(
                                        text = "01:24",
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        ),
                                        color = MochiSettingsColors.TextPrimary,
                                    )
                                }
                            }
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.dp)
                                .clip(CircleShape)
                                .background(MochiSettingsColors.Row),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .fillMaxWidth(0.38f)
                                    .clip(CircleShape)
                                    .background(accentBg),
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            if (isButtonsRight) {
                                PreviewTimeLabel("01:24 / 03:40")
                                PreviewUtilityPills()
                            } else {
                                PreviewUtilityPills()
                                PreviewTimeLabel("01:24 / 03:40")
                            }
                        }
                    }
                }
            }

            HorizontalDivider(
                thickness = 0.6.dp,
                color = MochiSettingsColors.Divider,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = stringResource(id = R.string.control_buttons_alignment),
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                    color = MochiSettingsColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                MochiMiniSegmented(
                    options = listOf(
                        stringResource(id = R.string.control_buttons_alignment_left),
                        stringResource(id = R.string.control_buttons_alignment_right),
                    ),
                    selectedIndex = if (isButtonsRight) 1 else 0,
                    onSelect = { index ->
                        val next = if (index == 1) ControlButtonsPosition.RIGHT else ControlButtonsPosition.LEFT
                        onSelectButtonsPosition(next)
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun PreviewUtilityPills() {
    Row(
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        listOf("CC", "PiP", "Fit").forEach { label ->
            Surface(
                shape = RoundedCornerShape(5.dp),
                color = MochiSettingsColors.Row.copy(alpha = 0.85f),
                border = BorderStroke(0.5.dp, MochiSettingsColors.BorderSubtle),
            ) {
                Text(
                    text = label,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                    color = MochiSettingsColors.TextSecondary,
                )
            }
        }
    }
}

@Composable
private fun PreviewTimeLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
        color = MochiSettingsColors.TextMuted,
    )
}

@DayNightPreview
@Composable
private fun PlayerPreferencesScreenPreview() {
    KryptonPlayerTheme {
        PlayerPreferencesContent(
            uiState = PlayerPreferencesUiState(),
            onEvent = {},
        )
    }
}
