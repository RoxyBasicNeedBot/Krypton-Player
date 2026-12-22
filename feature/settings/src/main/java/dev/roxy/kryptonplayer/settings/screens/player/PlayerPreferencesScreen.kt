package dev.roxy.kryptonplayer.settings.screens.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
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
import dev.roxy.kryptonplayer.core.ui.components.RadioTextButton
import dev.roxy.kryptonplayer.core.ui.components.mochyHighlightTarget
import dev.roxy.kryptonplayer.core.ui.designsystem.NextIcons
import dev.roxy.kryptonplayer.core.ui.preview.DayNightPreview
import dev.roxy.kryptonplayer.core.ui.theme.JioHotstarFontFamily
import dev.roxy.kryptonplayer.core.ui.theme.KryptonPlayerTheme
import dev.roxy.kryptonplayer.feature.settings.R as SettingsR
import dev.roxy.kryptonplayer.settings.composables.OptionsDialog
import dev.roxy.kryptonplayer.settings.composables.settings.MochyBareSliderCard
import dev.roxy.kryptonplayer.settings.composables.settings.MochyCustomiseSegmented
import dev.roxy.kryptonplayer.settings.composables.settings.MochySettingsSection
import dev.roxy.kryptonplayer.settings.composables.settings.MochySubColors
import dev.roxy.kryptonplayer.settings.composables.settings.MochySubSearchBar
import dev.roxy.kryptonplayer.settings.composables.settings.MochySubSettingsScaffold
import dev.roxy.kryptonplayer.settings.composables.settings.matchingQuery
import dev.roxy.kryptonplayer.settings.composables.settings.mochyLinkEntry
import dev.roxy.kryptonplayer.settings.composables.settings.mochySwitchEntry
import dev.roxy.kryptonplayer.settings.extensions.name
import kotlin.math.abs
import kotlin.math.roundToInt

private const val MIN_TIMEOUT_SECONDS = 1
private const val MAX_TIMEOUT_SECONDS = 60
private const val MIN_PLAYBACK_SPEED = 0.2f
private const val MAX_PLAYBACK_SPEED = 4.0f
private const val DEFAULT_PLAYBACK_SPEED = 1.0f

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

@Composable
private fun PlayerPreferencesContent(
    uiState: PlayerPreferencesUiState,
    onEvent: (PlayerPreferencesUiEvent) -> Unit,
    onNavigateUp: () -> Unit = {},
) {
    val prefs = uiState.preferences
    val isPipSupported = LocalContext.current.isPipFeatureSupported
    val haptic = LocalHapticFeedback.current
    var query by rememberSaveable { mutableStateOf("") }

    val speedLabel = "${prefs.defaultPlaybackSpeed.round(1).toString(decimalPlaces = 1)}x"
    val timeoutTitle = stringResource(R.string.controller_timeout)
    val timeoutValue = stringResource(R.string.seconds, prefs.controllerAutoHideTimeout)
    val speedTitle = stringResource(id = R.string.default_playback_speed)

    val showPreview = matchesQuery(
        query,
        "cinema controls preview hud alignment dock buttons position left right material you obsidian timeout thumbnail buffer speed",
    )
    val showTimeoutSlider = matchesQuery(
        query,
        timeoutTitle,
        "controller timeout auto hide hud controls seconds timer interface",
    )
    val showSpeedSlider = matchesQuery(
        query,
        speedTitle,
        "default playback speed rate tempo slow fast",
    )

    val interfaceItems = listOf(
        mochySwitchEntry(
            key = "Material You controls",
            title = stringResource(id = R.string.material_you_controls),
            description = stringResource(id = R.string.material_you_controls_description),
            iconRes = SettingsR.drawable.mochy10_palette,
            keywords = "dynamic theme color hud accent controls",
            checked = prefs.useMaterialYouControls,
            onCheckedChange = { onEvent(PlayerPreferencesUiEvent.ToggleUseMaterialYouControls) },
        ),
        mochySwitchEntry(
            key = "Seekbar thumbnails",
            title = "Seekbar Thumbnails",
            description = "Show video preview while scrubbing the seekbar",
            iconRes = SettingsR.drawable.mochy10_insert_photo,
            keywords = "seekbar scrub preview frame thumbnail",
            checked = prefs.showSeekbarThumbnails,
            onCheckedChange = { onEvent(PlayerPreferencesUiEvent.ToggleSeekbarThumbnails) },
        ),
        mochySwitchEntry(
            key = "Buffer and speed indicator",
            title = "Buffer & Speed Indicator",
            description = "Show live download speed (Mbps) and cache beside Pause",
            iconRes = SettingsR.drawable.mochy10_speed,
            keywords = "buffer cache download network mbps speed indicator",
            checked = prefs.showBufferSpeed,
            onCheckedChange = { onEvent(PlayerPreferencesUiEvent.ToggleShowBufferSpeed) },
        ),
        mochyLinkEntry(
            key = "Control buttons alignment",
            title = stringResource(id = R.string.control_buttons_alignment),
            value = prefs.controlButtonsPosition.name(),
            iconRes = SettingsR.drawable.mochy10_tune,
            keywords = "alignment dock left right control buttons position",
            onClick = {
                onEvent(PlayerPreferencesUiEvent.ShowDialog(PlayerPreferenceDialog.ControlButtonsDialog))
            },
        ),
    ).matchingQuery(query)

    val playbackItems = buildList {
        add(
            mochyLinkEntry(
                key = "Resume",
                title = stringResource(id = R.string.resume),
                value = prefs.resume.name(),
                iconRes = SettingsR.drawable.mochy10_replay,
                keywords = "resume continue position last watched playback",
                onClick = {
                    onEvent(PlayerPreferencesUiEvent.ShowDialog(PlayerPreferenceDialog.ResumeDialog))
                },
            ),
        )
        add(
            mochySwitchEntry(
                key = "Autoplay",
                title = stringResource(id = R.string.autoplay_settings),
                description = stringResource(id = R.string.autoplay_settings_description),
                iconRes = SettingsR.drawable.mochy10_auto_play,
                keywords = "autoplay next queue video continue",
                checked = prefs.autoplay,
                onCheckedChange = { onEvent(PlayerPreferencesUiEvent.ToggleAutoplay) },
            ),
        )
        if (isPipSupported) {
            add(
                mochySwitchEntry(
                    key = "Picture-in-picture",
                    title = stringResource(id = R.string.pip_settings),
                    description = stringResource(id = R.string.pip_settings_description),
                    iconRes = SettingsR.drawable.mochy10_fullscreen,
                    keywords = "pip picture in picture floating mini window auto",
                    checked = prefs.autoPip,
                    onCheckedChange = { onEvent(PlayerPreferencesUiEvent.ToggleAutoPip) },
                ),
            )
        }
        add(
            mochySwitchEntry(
                key = "Background play",
                title = stringResource(id = R.string.background_play),
                description = stringResource(id = R.string.background_play_description),
                iconRes = SettingsR.drawable.mochy10_volume_up,
                keywords = "background audio play screen off minimize",
                checked = prefs.autoBackgroundPlay,
                onCheckedChange = { onEvent(PlayerPreferencesUiEvent.ToggleAutoBackgroundPlay) },
            ),
        )
        add(
            mochySwitchEntry(
                key = "Remember brightness level",
                title = stringResource(id = R.string.remember_brightness_level),
                description = stringResource(id = R.string.remember_brightness_level_description),
                iconRes = SettingsR.drawable.mochy10_contrast,
                keywords = "brightness screen level remember persist",
                checked = prefs.rememberPlayerBrightness,
                onCheckedChange = { onEvent(PlayerPreferencesUiEvent.ToggleRememberBrightnessLevel) },
            ),
        )
        add(
            mochySwitchEntry(
                key = "Remember selections",
                title = stringResource(id = R.string.remember_selections),
                description = stringResource(id = R.string.remember_selections_description),
                iconRes = SettingsR.drawable.mochy10_list,
                keywords = "remember selections audio subtitle track zoom",
                checked = prefs.rememberSelections,
                onCheckedChange = { onEvent(PlayerPreferencesUiEvent.ToggleRememberSelections) },
            ),
        )
        add(
            mochyLinkEntry(
                key = "Player screen orientation",
                title = stringResource(id = R.string.player_screen_orientation),
                value = prefs.playerScreenOrientation.name(),
                iconRes = SettingsR.drawable.mochy10_screen_rotation,
                keywords = "orientation landscape portrait rotate sensor screen",
                onClick = {
                    onEvent(PlayerPreferencesUiEvent.ShowDialog(PlayerPreferenceDialog.PlayerScreenOrientationDialog))
                },
            ),
        )
    }.matchingQuery(query)

    val hasInterfaceContent = showPreview || interfaceItems.isNotEmpty() || showTimeoutSlider
    val hasPlaybackContent = playbackItems.isNotEmpty() || showSpeedSlider

    MochySubSettingsScaffold(
        title = stringResource(id = R.string.player_name),
        onBack = onNavigateUp,
        searchBar = {
            MochySubSearchBar(
                query = query,
                onQueryChange = { query = it },
                placeholder = "Search player settings...",
            )
        },
    ) {
        if (!hasInterfaceContent && !hasPlaybackContent) {
            Text(
                text = "Nothing matches \"$query\"",
                fontFamily = JioHotstarFontFamily,
                fontSize = 15.sp,
                color = Color.White.copy(alpha = 0.6f),
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 12.dp),
            )
        } else {
            if (hasInterfaceContent) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .mochyHighlightTarget("player_interface", cornerRadius = 28.dp),
                ) {
                    Text(
                        text = stringResource(id = R.string.interface_name),
                        fontFamily = JioHotstarFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        color = Color.White,
                        modifier = Modifier.padding(start = 4.dp, bottom = 10.dp),
                    )

                    if (showPreview) {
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
                        if (interfaceItems.isNotEmpty() || showTimeoutSlider) {
                            Spacer(modifier = Modifier.height(12.dp))
                        }
                    }

                    if (interfaceItems.isNotEmpty()) {
                        MochySettingsSection(
                            title = null,
                            items = interfaceItems,
                        )
                    }

                    if (showTimeoutSlider) {
                        val timeoutFraction = (prefs.controllerAutoHideTimeout - MIN_TIMEOUT_SECONDS).toFloat() /
                            (MAX_TIMEOUT_SECONDS - MIN_TIMEOUT_SECONDS).toFloat()
                        MochyBareSliderCard(
                            title = timeoutTitle,
                            valueText = timeoutValue,
                            startLabel = "${MIN_TIMEOUT_SECONDS}s",
                            endLabel = "${MAX_TIMEOUT_SECONDS}s",
                            fraction = timeoutFraction,
                            onFractionChange = { f ->
                                val next = (MIN_TIMEOUT_SECONDS + f.coerceIn(0f, 1f) * (MAX_TIMEOUT_SECONDS - MIN_TIMEOUT_SECONDS))
                                    .roundToInt()
                                    .coerceIn(MIN_TIMEOUT_SECONDS, MAX_TIMEOUT_SECONDS)
                                if (next != prefs.controllerAutoHideTimeout) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onEvent(PlayerPreferencesUiEvent.UpdateControlAutoHideTimeout(next))
                                }
                            },
                        )
                        SliderResetRow(
                            visible = prefs.controllerAutoHideTimeout != PlayerPreferences.DEFAULT_CONTROLLER_AUTO_HIDE_TIMEOUT,
                            label = "Reset to ${PlayerPreferences.DEFAULT_CONTROLLER_AUTO_HIDE_TIMEOUT}s",
                            contentDescription = stringResource(id = R.string.reset_controller_timeout),
                            onReset = {
                                onEvent(
                                    PlayerPreferencesUiEvent.UpdateControlAutoHideTimeout(
                                        PlayerPreferences.DEFAULT_CONTROLLER_AUTO_HIDE_TIMEOUT,
                                    ),
                                )
                            },
                        )
                        Spacer(modifier = Modifier.height(18.dp))
                    }
                }
            }

            if (hasPlaybackContent) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .mochyHighlightTarget("player_playback", cornerRadius = 28.dp),
                ) {
                    Text(
                        text = stringResource(id = R.string.playback),
                        fontFamily = JioHotstarFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        color = Color.White,
                        modifier = Modifier.padding(start = 4.dp, bottom = 10.dp),
                    )

                    if (playbackItems.isNotEmpty()) {
                        MochySettingsSection(
                            title = null,
                            items = playbackItems,
                        )
                    }

                    if (showSpeedSlider) {
                        val speedFraction = (prefs.defaultPlaybackSpeed - MIN_PLAYBACK_SPEED) /
                            (MAX_PLAYBACK_SPEED - MIN_PLAYBACK_SPEED)
                        MochyBareSliderCard(
                            title = speedTitle,
                            valueText = speedLabel,
                            startLabel = "0.2x",
                            endLabel = "4.0x",
                            fraction = speedFraction,
                            onFractionChange = { f ->
                                val next = (MIN_PLAYBACK_SPEED + f.coerceIn(0f, 1f) * (MAX_PLAYBACK_SPEED - MIN_PLAYBACK_SPEED))
                                    .round(1)
                                    .coerceIn(MIN_PLAYBACK_SPEED, MAX_PLAYBACK_SPEED)
                                if (next != prefs.defaultPlaybackSpeed) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onEvent(PlayerPreferencesUiEvent.UpdateDefaultPlaybackSpeed(next))
                                }
                            },
                        )
                        SliderResetRow(
                            visible = abs(prefs.defaultPlaybackSpeed - DEFAULT_PLAYBACK_SPEED) > 0.01f,
                            label = "Reset to 1.0x",
                            contentDescription = stringResource(id = R.string.reset_default_playback_speed),
                            onReset = {
                                onEvent(PlayerPreferencesUiEvent.UpdateDefaultPlaybackSpeed(DEFAULT_PLAYBACK_SPEED))
                            },
                        )
                        Spacer(modifier = Modifier.height(18.dp))
                    }
                }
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
            Color.White
        },
        animationSpec = tween(durationMillis = 200),
        label = "cinema_hud_accent_bg",
    )
    val accentContent by animateColorAsState(
        targetValue = if (prefs.useMaterialYouControls) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MochySubColors.Canvas
        },
        animationSpec = tween(durationMillis = 200),
        label = "cinema_hud_accent_fg",
    )

    val isButtonsRight = prefs.controlButtonsPosition == ControlButtonsPosition.RIGHT

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(MochySubColors.LabCard)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClick = onOpenAlignmentDialog)
                .padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = "Controls preview",
                    fontFamily = JioHotstarFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    color = MochySubColors.Ink,
                )
                Text(
                    text = "${if (prefs.useMaterialYouControls) "Dynamic theme" else "Monochrome HUD"} · ${prefs.controlButtonsPosition.name()} dock",
                    fontFamily = JioHotstarFontFamily,
                    fontSize = 12.sp,
                    color = MochySubColors.Muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(MochySubColors.SubPill)
                    .padding(horizontal = 9.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Icon(
                    painter = painterResource(id = SettingsR.drawable.mochy10_timer),
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.72f),
                    modifier = Modifier.size(12.dp),
                )
                Text(
                    text = "${prefs.controllerAutoHideTimeout}s",
                    fontFamily = JioHotstarFontFamily,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(15.dp))
                .background(MochySubColors.FrameFill)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFF2B2B2D),
                            Color(0xFF141416),
                            Color(0xFF0A0A0C),
                        ),
                    ),
                )
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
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
                        painter = painterResource(id = SettingsR.drawable.mochy10_auto_play),
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.65f),
                        modifier = Modifier.size(13.dp),
                    )
                    Text(
                        text = "Player HUD",
                        fontFamily = JioHotstarFontFamily,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color.White.copy(alpha = 0.65f),
                    )
                }

                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(MochySubColors.LabRow)
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = "AUTO-HIDE ${prefs.controllerAutoHideTimeout}s",
                        fontFamily = JioHotstarFontFamily,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.3.sp,
                        color = MochySubColors.Ink,
                    )
                }
            }

            Row(
                modifier = Modifier.align(Alignment.Center),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(MochySubColors.LabRow),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(id = SettingsR.drawable.mochy10_replay),
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.78f),
                        modifier = Modifier.size(14.dp),
                    )
                }

                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .graphicsLayer {
                            scaleX = playPillScale
                            scaleY = playPillScale
                        }
                        .clip(CircleShape)
                        .background(accentBg)
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            isPreviewPlaying = !isPreviewPlaying
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (isPreviewPlaying) NextIcons.Pause else NextIcons.Play,
                        contentDescription = null,
                        tint = accentContent,
                        modifier = Modifier.size(21.dp),
                    )
                }

                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(MochySubColors.LabRow)
                        .padding(horizontal = 8.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        painter = painterResource(id = SettingsR.drawable.mochy10_slow_motion_video),
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.72f),
                        modifier = Modifier.size(12.dp),
                    )
                    Text(
                        text = speedLabel,
                        fontFamily = JioHotstarFontFamily,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                    )
                }

                AnimatedVisibility(
                    visible = prefs.showBufferSpeed,
                    enter = fadeIn(tween(180)),
                    exit = fadeOut(tween(140)),
                ) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(MochySubColors.LabRow)
                            .padding(horizontal = 7.dp, vertical = 5.dp),
                    ) {
                        Text(
                            text = "12.4 Mbps",
                            fontFamily = JioHotstarFontFamily,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color.White.copy(alpha = 0.8f),
                        )
                    }
                }
            }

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
                        modifier = Modifier.fillMaxWidth(0.38f),
                        contentAlignment = Alignment.CenterEnd,
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(MochySubColors.SubPill)
                                .padding(horizontal = 7.dp, vertical = 3.dp),
                        ) {
                            Text(
                                text = "01:24",
                                fontFamily = JioHotstarFontFamily,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(CircleShape)
                        .background(MochySubColors.Bone),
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

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(MochySubColors.LabRow)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(id = R.string.control_buttons_alignment),
                fontFamily = JioHotstarFontFamily,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White.copy(alpha = 0.8f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            MochyCustomiseSegmented(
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

@Composable
private fun SliderResetRow(
    visible: Boolean,
    label: String,
    contentDescription: String,
    onReset: () -> Unit,
) {
    AnimatedVisibility(
        visible = visible,
        enter = expandVertically(tween(200)) + fadeIn(tween(200)),
        exit = shrinkVertically(tween(180)) + fadeOut(tween(160)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp, end = 4.dp),
            horizontalArrangement = Arrangement.End,
        ) {
            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(MochySubColors.SubPill)
                    .clickable(onClick = onReset)
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Icon(
                    painter = painterResource(id = SettingsR.drawable.mochy10_refresh),
                    contentDescription = contentDescription,
                    tint = Color.White.copy(alpha = 0.78f),
                    modifier = Modifier.size(12.dp),
                )
                Text(
                    text = label,
                    fontFamily = JioHotstarFontFamily,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color.White.copy(alpha = 0.85f),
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
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(5.dp))
                    .background(MochySubColors.LabRow)
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            ) {
                Text(
                    text = label,
                    fontFamily = JioHotstarFontFamily,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color.White.copy(alpha = 0.75f),
                )
            }
        }
    }
}

@Composable
private fun PreviewTimeLabel(text: String) {
    Text(
        text = text,
        fontFamily = JioHotstarFontFamily,
        fontSize = 9.5.sp,
        color = MochySubColors.Muted,
    )
}

private fun matchesQuery(query: String, vararg fields: String): Boolean {
    if (query.isBlank()) return true
    val terms = query.trim().lowercase().split(' ').filter { it.isNotBlank() }
    if (terms.isEmpty()) return true
    val haystack = fields.joinToString(" ").lowercase()
    return terms.all { it in haystack }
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
