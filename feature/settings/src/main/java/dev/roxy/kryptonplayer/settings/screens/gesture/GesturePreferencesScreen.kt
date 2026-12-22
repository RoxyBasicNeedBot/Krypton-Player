package dev.roxy.kryptonplayer.settings.screens.gesture

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.roxy.kryptonplayer.core.common.extensions.round
import dev.roxy.kryptonplayer.core.common.extensions.toString
import dev.roxy.kryptonplayer.core.model.DoubleTapGesture
import dev.roxy.kryptonplayer.core.model.PlayerPreferences
import dev.roxy.kryptonplayer.core.ui.R
import dev.roxy.kryptonplayer.core.ui.components.MochiSwitch
import dev.roxy.kryptonplayer.core.ui.components.NextDialogWithDoneAndCancelButtons
import dev.roxy.kryptonplayer.core.ui.components.RadioTextButton
import dev.roxy.kryptonplayer.core.ui.components.mochyHighlightTarget
import dev.roxy.kryptonplayer.core.ui.preview.DayNightPreview
import dev.roxy.kryptonplayer.core.ui.theme.KryptonPlayerTheme
import dev.roxy.kryptonplayer.feature.settings.R as SettingsR
import dev.roxy.kryptonplayer.settings.composables.OptionsDialog
import dev.roxy.kryptonplayer.settings.composables.settings.MochyBareSliderCard
import dev.roxy.kryptonplayer.settings.composables.settings.MochyCustomiseCardHeight
import dev.roxy.kryptonplayer.settings.composables.settings.MochyCustomiseCardTitle
import dev.roxy.kryptonplayer.settings.composables.settings.MochyCustomisePreviewFrame
import dev.roxy.kryptonplayer.settings.composables.settings.MochyCustomiseTextInset
import dev.roxy.kryptonplayer.settings.composables.settings.MochySettingEntry
import dev.roxy.kryptonplayer.settings.composables.settings.MochySettingsSection
import dev.roxy.kryptonplayer.settings.composables.settings.MochySubColors
import dev.roxy.kryptonplayer.settings.composables.settings.MochySubSettingsScaffold
import dev.roxy.kryptonplayer.settings.composables.settings.mochyCaptionStyle
import dev.roxy.kryptonplayer.settings.composables.settings.mochyCardValueStyle
import dev.roxy.kryptonplayer.settings.composables.settings.mochySwitchEntry
import dev.roxy.kryptonplayer.settings.composables.settings.mochyTextStyle
import dev.roxy.kryptonplayer.settings.extensions.name
import kotlin.math.abs
import kotlin.math.roundToInt

private val LabCardShape = RoundedCornerShape(22.dp)
private val InnerPreviewShape = RoundedCornerShape(14.dp)

@Composable
fun GesturePreferencesScreen(
    onNavigateUp: () -> Unit,
    viewModel: GesturePreferencesViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    GesturePreferencesContent(
        uiState = uiState,
        onEvent = viewModel::onEvent,
        onNavigateUp = onNavigateUp,
    )
}

@Composable
private fun GesturePreferencesContent(
    uiState: GesturePreferencesUiState,
    onEvent: (GesturePreferencesUiEvent) -> Unit,
    onNavigateUp: () -> Unit = {},
) {
    val prefs = uiState.preferences

    MochySubSettingsScaffold(
        title = stringResource(id = R.string.gestures),
        onBack = onNavigateUp,
    ) {
        Text(
            text = "Tune horizontal scrubbing, edge swipes, tap skipping, and speed holds.",
            style = mochyTextStyle(14f, FontWeight.Medium, MochySubColors.Muted, -0.1f),
            modifier = Modifier.padding(horizontal = 4.dp),
        )

        Spacer(modifier = Modifier.height(20.dp))

        // --- Group 1: Horizontal Seek ---
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .mochyHighlightTarget("gesture_seek", cornerRadius = 22.dp),
        ) {
            Text(
                text = "Horizontal seek",
                style = mochyTextStyle(17f, FontWeight.Bold),
                modifier = Modifier.padding(start = 4.dp, bottom = 10.dp),
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(MochyCustomiseCardHeight)
                    .clip(LabCardShape)
                    .background(MochySubColors.LabCard),
            ) {
                MochyCustomisePreviewFrame(
                    modifier = Modifier.align(Alignment.BottomEnd),
                    width = 148.dp,
                    top = 56.dp,
                ) {
                    HorizontalSeekPreview(
                        enabled = prefs.useSeekControls,
                        sensitivity = prefs.seekSensitivity,
                    )
                }
                MochyCustomiseCardTitle(
                    title = stringResource(id = R.string.seek_gesture),
                    canReset = prefs.useSeekControls &&
                        abs(prefs.seekSensitivity - PlayerPreferences.DEFAULT_SEEK_SENSITIVITY) > 0.01f,
                    onReset = {
                        onEvent(
                            GesturePreferencesUiEvent.UpdateSeekSensitivity(
                                PlayerPreferences.DEFAULT_SEEK_SENSITIVITY,
                            ),
                        )
                    },
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 16.dp, end = 18.dp),
                ) {
                    MochiSwitch(
                        checked = prefs.useSeekControls,
                        onCheckedChange = { onEvent(GesturePreferencesUiEvent.ToggleUseSeekControls) },
                    )
                }
                Text(
                    text = stringResource(id = R.string.seek_gesture_description),
                    style = mochyCaptionStyle(),
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(
                        start = MochyCustomiseTextInset,
                        top = 58.dp,
                        end = 148.dp + 28.dp,
                    ),
                )
                Text(
                    text = if (prefs.useSeekControls) {
                        "${prefs.seekSensitivity.round(1).toString(decimalPlaces = 1)}x"
                    } else {
                        "Off"
                    },
                    style = mochyCardValueStyle(),
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = MochyCustomiseTextInset, bottom = 22.dp),
                )
            }

            Spacer(modifier = Modifier.height(11.dp))

            MochyBareSliderCard(
                title = stringResource(id = R.string.seek_gesture_sensitivity),
                valueText = "${prefs.seekSensitivity.round(1).toString(decimalPlaces = 1)}x",
                startLabel = "0.1x",
                endLabel = "2.0x",
                fraction = ((prefs.seekSensitivity.coerceIn(0.1f, 2.0f) - 0.1f) / 1.9f),
                enabled = prefs.useSeekControls,
                onFractionChange = { f ->
                    val next = (0.1f + f * 1.9f).coerceIn(0.1f, 2.0f)
                    onEvent(GesturePreferencesUiEvent.UpdateSeekSensitivity(next))
                },
            )
        }

        Spacer(modifier = Modifier.height(26.dp))

        // --- Group 2: Vertical Edge Swipes ---
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .mochyHighlightTarget("gesture_vertical", cornerRadius = 22.dp),
        ) {
            Text(
                text = "Vertical edge swipes",
                style = mochyTextStyle(17f, FontWeight.Bold),
                modifier = Modifier.padding(start = 4.dp, bottom = 10.dp),
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(LabCardShape)
                    .background(MochySubColors.LabCard)
                    .padding(bottom = 16.dp),
            ) {
                MochyCustomiseCardTitle(title = "Dual-edge swipe zones")
                Text(
                    text = "Swipe left edge for brightness · right edge for volume",
                    style = mochyCaptionStyle(),
                    modifier = Modifier.padding(
                        start = MochyCustomiseTextInset,
                        end = MochyCustomiseTextInset,
                        top = 2.dp,
                        bottom = 12.dp,
                    ),
                )
                VerticalEdgeSwipesPreview(
                    brightnessEnabled = prefs.enableBrightnessSwipeGesture,
                    volumeEnabled = prefs.enableVolumeSwipeGesture,
                    brightnessSensitivity = prefs.brightnessGestureSensitivity,
                    volumeSensitivity = prefs.volumeGestureSensitivity,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            MochySettingsSection(
                title = null,
                items = listOf(
                    mochySwitchEntry(
                        key = "brightness_gesture",
                        title = stringResource(id = R.string.brightness_gesture),
                        description = stringResource(id = R.string.brightness_gesture_description),
                        iconRes = SettingsR.drawable.mochy10_contrast,
                        checked = prefs.enableBrightnessSwipeGesture,
                        onCheckedChange = {
                            onEvent(GesturePreferencesUiEvent.ToggleEnableBrightnessSwipeGesture)
                        },
                    ),
                    mochySwitchEntry(
                        key = "volume_gesture",
                        title = stringResource(id = R.string.volume_gesture),
                        description = stringResource(id = R.string.volume_gesture_description),
                        iconRes = SettingsR.drawable.mochy10_volume_up,
                        checked = prefs.enableVolumeSwipeGesture,
                        onCheckedChange = {
                            onEvent(GesturePreferencesUiEvent.ToggleEnableVolumeSwipeGesture)
                        },
                    ),
                ),
            )

            val brightnessModified = prefs.enableBrightnessSwipeGesture &&
                abs(prefs.brightnessGestureSensitivity - PlayerPreferences.DEFAULT_BRIGHTNESS_GESTURE_SENSITIVITY) > 0.01f
            val volumeModified = prefs.enableVolumeSwipeGesture &&
                abs(prefs.volumeGestureSensitivity - PlayerPreferences.DEFAULT_VOLUME_GESTURE_SENSITIVITY) > 0.01f

            if (brightnessModified) {
                InlineResetRow(
                    label = "Brightness sensitivity modified",
                    contentDescription = stringResource(id = R.string.reset_brightness_gesture_sensitivity),
                    onReset = {
                        onEvent(
                            GesturePreferencesUiEvent.UpdateBrightnessGestureSensitivity(
                                PlayerPreferences.DEFAULT_BRIGHTNESS_GESTURE_SENSITIVITY,
                            ),
                        )
                    },
                )
            }
            MochyBareSliderCard(
                title = stringResource(id = R.string.brightness_gesture_sensitivity),
                valueText = "${prefs.brightnessGestureSensitivity.round(1).toString(decimalPlaces = 1)}x",
                startLabel = "0.1x",
                endLabel = "2.0x",
                fraction = ((prefs.brightnessGestureSensitivity.coerceIn(0.1f, 2.0f) - 0.1f) / 1.9f),
                enabled = prefs.enableBrightnessSwipeGesture,
                onFractionChange = { f ->
                    val next = (0.1f + f * 1.9f).coerceIn(0.1f, 2.0f)
                    onEvent(GesturePreferencesUiEvent.UpdateBrightnessGestureSensitivity(next))
                },
            )

            Spacer(modifier = Modifier.height(11.dp))

            if (volumeModified) {
                InlineResetRow(
                    label = "Volume sensitivity modified",
                    contentDescription = stringResource(id = R.string.reset_volume_gesture_sensitivity),
                    onReset = {
                        onEvent(
                            GesturePreferencesUiEvent.UpdateVolumeGestureSensitivity(
                                PlayerPreferences.DEFAULT_VOLUME_GESTURE_SENSITIVITY,
                            ),
                        )
                    },
                )
            }
            MochyBareSliderCard(
                title = stringResource(id = R.string.volume_gesture_sensitivity),
                valueText = "${prefs.volumeGestureSensitivity.round(1).toString(decimalPlaces = 1)}x",
                startLabel = "0.1x",
                endLabel = "2.0x",
                fraction = ((prefs.volumeGestureSensitivity.coerceIn(0.1f, 2.0f) - 0.1f) / 1.9f),
                enabled = prefs.enableVolumeSwipeGesture,
                onFractionChange = { f ->
                    val next = (0.1f + f * 1.9f).coerceIn(0.1f, 2.0f)
                    onEvent(GesturePreferencesUiEvent.UpdateVolumeGestureSensitivity(next))
                },
            )
        }

        Spacer(modifier = Modifier.height(26.dp))

        // --- Group 3: Double Tap, Zoom & Long Press ---
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .mochyHighlightTarget("gesture_taps", cornerRadius = 22.dp),
        ) {
            Text(
                text = "Tap, zoom & speed hold",
                style = mochyTextStyle(17f, FontWeight.Bold),
                modifier = Modifier.padding(start = 4.dp, bottom = 10.dp),
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(LabCardShape)
                    .background(MochySubColors.LabCard)
                    .padding(bottom = 16.dp),
            ) {
                MochyCustomiseCardTitle(
                    title = "Tap, pinch & hold",
                    canReset = prefs.seekIncrement != PlayerPreferences.DEFAULT_SEEK_INCREMENT,
                    onReset = {
                        onEvent(
                            GesturePreferencesUiEvent.UpdateSeekIncrement(
                                PlayerPreferences.DEFAULT_SEEK_INCREMENT,
                            ),
                        )
                    },
                )
                Text(
                    text = "${prefs.doubleTapGesture.name()} · ${prefs.seekIncrement}s skip · ${prefs.longPressControlsSpeed.round(1)}x hold",
                    style = mochyCaptionStyle(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(
                        start = MochyCustomiseTextInset,
                        end = MochyCustomiseTextInset,
                        top = 2.dp,
                        bottom = 12.dp,
                    ),
                )
                TapZoomHoldPreview(
                    doubleTapGesture = prefs.doubleTapGesture,
                    seekIncrement = prefs.seekIncrement,
                    useLongPress = prefs.useLongPressControls,
                    longPressSpeed = prefs.longPressControlsSpeed,
                    useZoomControls = prefs.useZoomControls,
                    enablePanGesture = prefs.enablePanGesture,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }

            Spacer(modifier = Modifier.height(11.dp))

            MochyBareSliderCard(
                title = stringResource(id = R.string.seek_increment),
                valueText = stringResource(id = R.string.seconds, prefs.seekIncrement),
                startLabel = "1s",
                endLabel = "60s",
                fraction = ((prefs.seekIncrement.coerceIn(1, 60) - 1) / 59f),
                onFractionChange = { f ->
                    val next = (1f + f * 59f).roundToInt().coerceIn(1, 60)
                    onEvent(GesturePreferencesUiEvent.UpdateSeekIncrement(next))
                },
            )

            Spacer(modifier = Modifier.height(14.dp))

            MochySettingsSection(
                title = null,
                items = listOf(
                    MochySettingEntry(
                        key = "double_tap",
                        title = stringResource(id = R.string.double_tap),
                        description = "${stringResource(id = R.string.double_tap_description)} · ${prefs.doubleTapGesture.name()}",
                        iconRes = SettingsR.drawable.mochy10_replay,
                        onClick = {
                            onEvent(GesturePreferencesUiEvent.ShowDialog(GesturePreferenceDialog.DoubleTapDialog))
                        },
                        trailingContent = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                VerticalDivider(
                                    modifier = Modifier.height(28.dp),
                                    thickness = 0.75.dp,
                                    color = Color.White.copy(alpha = 0.12f),
                                )
                                MochiSwitch(
                                    checked = prefs.doubleTapGesture != DoubleTapGesture.NONE,
                                    onCheckedChange = { onEvent(GesturePreferencesUiEvent.ToggleDoubleTapGesture) },
                                )
                            }
                        },
                    ),
                    mochySwitchEntry(
                        key = "zoom_gesture",
                        title = stringResource(id = R.string.zoom_gesture),
                        description = stringResource(id = R.string.zoom_gesture_description),
                        iconRes = SettingsR.drawable.mochy10_fullscreen,
                        checked = prefs.useZoomControls,
                        onCheckedChange = { onEvent(GesturePreferencesUiEvent.ToggleUseZoomControls) },
                    ),
                    mochySwitchEntry(
                        key = "pan_gesture",
                        title = stringResource(id = R.string.pan_gesture),
                        description = stringResource(id = R.string.pan_gesture_description),
                        iconRes = SettingsR.drawable.mochy10_swipe,
                        checked = prefs.enablePanGesture,
                        subOptionOf = prefs.useZoomControls,
                        onCheckedChange = { onEvent(GesturePreferencesUiEvent.ToggleEnablePanGesture) },
                    ),
                    MochySettingEntry(
                        key = "long_press_gesture",
                        title = stringResource(id = R.string.long_press_gesture),
                        description = stringResource(
                            id = R.string.long_press_gesture_desc,
                            prefs.longPressControlsSpeed,
                        ),
                        iconRes = SettingsR.drawable.mochy10_touch_hold,
                        onClick = {
                            onEvent(
                                GesturePreferencesUiEvent.ShowDialog(
                                    GesturePreferenceDialog.LongPressControlsSpeedDialog,
                                ),
                            )
                        },
                        trailingContent = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                VerticalDivider(
                                    modifier = Modifier.height(28.dp),
                                    thickness = 0.75.dp,
                                    color = Color.White.copy(alpha = 0.12f),
                                )
                                MochiSwitch(
                                    checked = prefs.useLongPressControls,
                                    onCheckedChange = {
                                        onEvent(GesturePreferencesUiEvent.ToggleUseLongPressControls)
                                    },
                                )
                            }
                        },
                    ),
                ),
            )
        }
    }

    uiState.showDialog?.let { showDialog ->
        when (showDialog) {
            GesturePreferenceDialog.DoubleTapDialog -> {
                OptionsDialog(
                    text = stringResource(id = R.string.double_tap),
                    onDismissClick = { onEvent(GesturePreferencesUiEvent.ShowDialog(null)) },
                ) {
                    items(DoubleTapGesture.entries.toTypedArray()) { gesture ->
                        RadioTextButton(
                            text = gesture.name(),
                            selected = gesture == prefs.doubleTapGesture,
                            onClick = {
                                onEvent(GesturePreferencesUiEvent.UpdateDoubleTapGesture(gesture))
                                onEvent(GesturePreferencesUiEvent.ShowDialog(null))
                            },
                        )
                    }
                }
            }

            GesturePreferenceDialog.LongPressControlsSpeedDialog -> {
                var longPressControlsSpeed by remember(prefs.longPressControlsSpeed) {
                    mutableFloatStateOf(prefs.longPressControlsSpeed)
                }

                NextDialogWithDoneAndCancelButtons(
                    title = stringResource(R.string.long_press_gesture),
                    onDoneClick = {
                        onEvent(GesturePreferencesUiEvent.UpdateLongPressControlsSpeed(longPressControlsSpeed))
                        onEvent(GesturePreferencesUiEvent.ShowDialog(null))
                    },
                    onDismissClick = { onEvent(GesturePreferencesUiEvent.ShowDialog(null)) },
                    content = {
                        Text(
                            text = "${longPressControlsSpeed.round(1)}x",
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 20.dp),
                            textAlign = TextAlign.Center,
                            style = mochyCardValueStyle().copy(fontSize = 30.sp),
                        )
                        Slider(
                            value = longPressControlsSpeed,
                            onValueChange = { longPressControlsSpeed = it.round(1) },
                            valueRange = 0.2f..4.0f,
                            colors = SliderDefaults.colors(
                                thumbColor = Color.White,
                                activeTrackColor = Color.White,
                                inactiveTrackColor = MochySubColors.Track,
                            ),
                        )
                    },
                )
            }
        }
    }
}

@Composable
private fun InlineResetRow(
    label: String,
    contentDescription: String,
    onReset: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 6.dp, end = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = mochyCaptionStyle(),
        )
        Row(
            modifier = Modifier
                .clip(CircleShape)
                .background(MochySubColors.GroupCard)
                .clickable {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onReset()
                }
                .padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                painter = painterResource(id = SettingsR.drawable.mochy10_refresh),
                contentDescription = contentDescription,
                tint = Color.White.copy(alpha = 0.8f),
                modifier = Modifier.size(12.dp),
            )
            Text(
                text = "Reset",
                style = mochyTextStyle(11f, FontWeight.SemiBold, Color.White.copy(alpha = 0.85f), 0f),
            )
        }
    }
}

@Composable
private fun HorizontalSeekPreview(
    enabled: Boolean,
    sensitivity: Float,
) {
    val transition = rememberInfiniteTransition(label = "horizontal_seek_preview")
    val sweep by transition.animateFloat(
        initialValue = -1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "seek_sweep",
    )

    val activeAlpha by animateFloatAsState(
        targetValue = if (enabled) 1f else 0.35f,
        animationSpec = tween(durationMillis = 220),
        label = "seek_preview_alpha",
    )

    val effectiveSweep = if (enabled) sweep else 0f
    val maxTravelDp = 34f * sensitivity.coerceIn(0.45f, 1.4f)
    val deltaSeconds = (effectiveSweep * 12f).roundToInt()
    val progressFraction = (0.5f + effectiveSweep * 0.24f).coerceIn(0.12f, 0.88f)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .alpha(activeAlpha)
            .padding(horizontal = 12.dp, vertical = 14.dp),
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .clip(CircleShape)
                .background(MochySubColors.LabRow)
                .padding(horizontal = 10.dp, vertical = 4.dp),
        ) {
            Text(
                text = if (enabled) "-0:12 ⇄ +0:12" else "Disabled",
                style = mochyTextStyle(9.5f, FontWeight.SemiBold, Color.White.copy(alpha = 0.85f), 0f),
                maxLines = 1,
            )
        }

        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .fillMaxWidth()
                .height(28.dp),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth(0.84f)
                    .height(2.dp),
            ) {
                drawLine(
                    color = MochySubColors.Bone,
                    start = Offset(0f, size.height / 2f),
                    end = Offset(size.width, size.height / 2f),
                    strokeWidth = 1.5.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f)),
                )
            }

            Box(
                modifier = Modifier
                    .offset { IntOffset((effectiveSweep * maxTravelDp).dp.roundToPx(), 0) }
                    .size(width = 42.dp, height = 20.dp)
                    .clip(CircleShape)
                    .background(if (enabled) Color.White else MochySubColors.Track),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (enabled) {
                        when {
                            deltaSeconds > 0 -> "+${deltaSeconds}s"
                            deltaSeconds < 0 -> "${deltaSeconds}s"
                            else -> "0s"
                        }
                    } else {
                        "Off"
                    },
                    style = mochyTextStyle(
                        9.5f,
                        FontWeight.Bold,
                        if (enabled) MochySubColors.Canvas else MochySubColors.Muted,
                        0f,
                    ),
                )
            }
        }

        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(bottom = 14.dp)
                .height(3.dp)
                .clip(CircleShape)
                .background(MochySubColors.BoneDim),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(progressFraction)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = if (enabled) 0.9f else 0.35f)),
            )
        }
    }
}

@Composable
private fun VerticalEdgeSwipesPreview(
    brightnessEnabled: Boolean,
    volumeEnabled: Boolean,
    brightnessSensitivity: Float,
    volumeSensitivity: Float,
    modifier: Modifier = Modifier,
) {
    val transition = rememberInfiniteTransition(label = "vertical_edge_swipes")
    val brightnessWave by transition.animateFloat(
        initialValue = 0.32f,
        targetValue = 0.84f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "brightness_meter_wave",
    )
    val volumeWave by transition.animateFloat(
        initialValue = 0.78f,
        targetValue = 0.28f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2300, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "volume_meter_wave",
    )

    val brightnessLevel = if (brightnessEnabled) {
        (0.50f + (brightnessWave - 0.50f) * brightnessSensitivity.coerceIn(0.45f, 1.35f)).coerceIn(0.12f, 0.96f)
    } else {
        0.15f
    }
    val volumeLevel = if (volumeEnabled) {
        (0.50f + (volumeWave - 0.50f) * volumeSensitivity.coerceIn(0.45f, 1.35f)).coerceIn(0.12f, 0.96f)
    } else {
        0.15f
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(122.dp)
            .clip(InnerPreviewShape)
            .background(MochySubColors.FrameFill)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        EdgeMeterColumn(
            modifier = Modifier.weight(1f),
            enabled = brightnessEnabled,
            level = brightnessLevel,
            iconRes = SettingsR.drawable.mochy10_contrast,
            zoneLabel = "LEFT · SUN",
        )

        Box(
            modifier = Modifier
                .weight(0.95f)
                .fillMaxHeight(),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .fillMaxHeight(0.72f)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                MochySubColors.Bone,
                                Color.Transparent,
                            ),
                        ),
                    ),
            )
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(MochySubColors.LabCard),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(id = SettingsR.drawable.mochy10_play),
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.72f),
                    modifier = Modifier.size(13.dp),
                )
            }
        }

        EdgeMeterColumn(
            modifier = Modifier.weight(1f),
            enabled = volumeEnabled,
            level = volumeLevel,
            iconRes = SettingsR.drawable.mochy10_volume_up,
            zoneLabel = "RIGHT · VOL",
        )
    }
}

@Composable
private fun EdgeMeterColumn(
    enabled: Boolean,
    level: Float,
    iconRes: Int,
    zoneLabel: String,
    modifier: Modifier = Modifier,
) {
    val zoneAlpha by animateFloatAsState(
        targetValue = if (enabled) 1f else 0.30f,
        animationSpec = tween(durationMillis = 220),
        label = "edge_zone_alpha",
    )

    Box(
        modifier = modifier
            .fillMaxHeight()
            .alpha(zoneAlpha)
            .clip(RoundedCornerShape(10.dp))
            .background(MochySubColors.LabCard.copy(alpha = 0.78f))
            .padding(horizontal = 10.dp, vertical = 9.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(
                modifier = Modifier.fillMaxHeight(),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.Start,
            ) {
                Icon(
                    painter = painterResource(id = iconRes),
                    contentDescription = null,
                    tint = if (enabled) Color.White else MochySubColors.Muted,
                    modifier = Modifier.size(15.dp),
                )
                Text(
                    text = if (enabled) "${(level * 100).roundToInt()}%" else "OFF",
                    style = mochyTextStyle(13f, FontWeight.Bold, Color.White, -0.2f),
                )
                Text(
                    text = zoneLabel,
                    style = mochyTextStyle(9f, FontWeight.Medium, MochySubColors.Muted, 0.3f),
                )
            }

            Box(
                modifier = Modifier
                    .width(7.dp)
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(MochySubColors.Track),
                contentAlignment = Alignment.BottomCenter,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .fillMaxHeight(level)
                        .clip(CircleShape)
                        .background(if (enabled) Color.White else MochySubColors.Muted),
                )
            }
        }
    }
}

@Composable
private fun TapZoomHoldPreview(
    doubleTapGesture: DoubleTapGesture,
    seekIncrement: Int,
    useLongPress: Boolean,
    longPressSpeed: Float,
    useZoomControls: Boolean,
    enablePanGesture: Boolean,
    modifier: Modifier = Modifier,
) {
    val transition = rememberInfiniteTransition(label = "tap_zoom_hold_preview")
    val ambientRipple by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "tap_ripple_loop",
    )
    val holdPulse by transition.animateFloat(
        initialValue = 0.97f,
        targetValue = 1.04f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "hold_speed_pulse",
    )

    var leftTapSeq by remember { mutableIntStateOf(0) }
    var rightTapSeq by remember { mutableIntStateOf(0) }
    val leftBurst = remember { Animatable(0f) }
    val rightBurst = remember { Animatable(0f) }

    LaunchedEffect(leftTapSeq) {
        if (leftTapSeq > 0) {
            leftBurst.snapTo(1f)
            leftBurst.animateTo(0f, tween(durationMillis = 520, easing = FastOutSlowInEasing))
        }
    }
    LaunchedEffect(rightTapSeq) {
        if (rightTapSeq > 0) {
            rightBurst.snapTo(1f)
            rightBurst.animateTo(0f, tween(durationMillis = 520, easing = FastOutSlowInEasing))
        }
    }

    val showSkipZones = doubleTapGesture == DoubleTapGesture.FAST_FORWARD_AND_REWIND ||
        doubleTapGesture == DoubleTapGesture.BOTH
    val showPlayPauseCenter = doubleTapGesture == DoubleTapGesture.PLAY_PAUSE ||
        doubleTapGesture == DoubleTapGesture.BOTH

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(124.dp)
            .clip(InnerPreviewShape)
            .background(MochySubColors.FrameFill)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DoubleTapSkipZone(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .clip(RoundedCornerShape(10.dp))
                .clickable { leftTapSeq++ },
            label = "« ${seekIncrement}s",
            enabled = showSkipZones,
            ambientProgress = ambientRipple,
            burstAmount = leftBurst.value,
        )

        Column(
            modifier = Modifier
                .weight(1.25f)
                .fillMaxHeight(),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                modifier = Modifier
                    .graphicsLayer {
                        val s = if (useLongPress) holdPulse else 1f
                        scaleX = s
                        scaleY = s
                    }
                    .clip(CircleShape)
                    .background(if (useLongPress) Color.White else MochySubColors.LabCard)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    painter = painterResource(id = SettingsR.drawable.mochy10_speed),
                    contentDescription = null,
                    tint = if (useLongPress) MochySubColors.Canvas else MochySubColors.Muted,
                    modifier = Modifier.size(11.dp),
                )
                Text(
                    text = if (useLongPress) "${longPressSpeed.round(1)}x" else "Hold off",
                    style = mochyTextStyle(
                        10f,
                        FontWeight.Bold,
                        if (useLongPress) MochySubColors.Canvas else MochySubColors.Muted,
                        0f,
                    ),
                )
            }

            Box(
                modifier = Modifier
                    .size(32.dp)
                    .alpha(if (showPlayPauseCenter) 1f else 0.25f)
                    .clip(CircleShape)
                    .background(MochySubColors.LabCard)
                    .border(
                        width = 1.dp,
                        color = if (showPlayPauseCenter) Color.White.copy(alpha = 0.55f) else MochySubColors.BoneDim,
                        shape = CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(id = SettingsR.drawable.mochy10_play),
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(14.dp),
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MiniStatusPill(label = "Pinch", active = useZoomControls)
                MiniStatusPill(label = "Pan", active = useZoomControls && enablePanGesture)
            }
        }

        DoubleTapSkipZone(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .clip(RoundedCornerShape(10.dp))
                .clickable { rightTapSeq++ },
            label = "${seekIncrement}s »",
            enabled = showSkipZones,
            ambientProgress = (ambientRipple + 0.5f) % 1f,
            burstAmount = rightBurst.value,
        )
    }
}

@Composable
private fun DoubleTapSkipZone(
    label: String,
    enabled: Boolean,
    ambientProgress: Float,
    burstAmount: Float,
    modifier: Modifier = Modifier,
) {
    val zoneAlpha by animateFloatAsState(
        targetValue = if (enabled) 1f else 0.26f,
        animationSpec = tween(durationMillis = 220),
        label = "skip_zone_alpha",
    )

    Box(
        modifier = modifier.alpha(zoneAlpha),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            if (!enabled) return@Canvas
            val maxRadius = size.minDimension * 0.44f
            val ringRadius = maxRadius * (0.35f + 0.65f * ambientProgress)
            val ringAlpha = (1f - ambientProgress) * 0.28f
            drawCircle(
                color = Color.White.copy(alpha = ringAlpha),
                radius = ringRadius,
                style = Stroke(width = 1.2.dp.toPx()),
            )
            if (burstAmount > 0.01f) {
                drawCircle(
                    color = Color.White.copy(alpha = burstAmount * 0.35f),
                    radius = maxRadius * (1.05f - burstAmount * 0.35f),
                )
            }
        }

        Box(
            modifier = Modifier
                .clip(CircleShape)
                .background(MochySubColors.LabCard.copy(alpha = 0.88f))
                .padding(horizontal = 10.dp, vertical = 5.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = mochyTextStyle(
                    10.5f,
                    FontWeight.SemiBold,
                    if (enabled) Color.White else MochySubColors.Muted,
                    0f,
                ),
            )
        }
    }
}

@Composable
private fun MiniStatusPill(
    label: String,
    active: Boolean,
) {
    val bgColor by animateColorAsState(
        targetValue = if (active) Color.White.copy(alpha = 0.16f) else MochySubColors.LabCard,
        animationSpec = tween(durationMillis = 200),
        label = "pill_bg_$label",
    )
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(bgColor)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 9.5.sp,
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
            ),
            color = if (active) Color.White else MochySubColors.Muted,
        )
    }
}

@DayNightPreview
@Composable
private fun GesturePreferencesScreenPreview() {
    KryptonPlayerTheme {
        GesturePreferencesContent(
            uiState = GesturePreferencesUiState(),
            onEvent = {},
        )
    }
}
