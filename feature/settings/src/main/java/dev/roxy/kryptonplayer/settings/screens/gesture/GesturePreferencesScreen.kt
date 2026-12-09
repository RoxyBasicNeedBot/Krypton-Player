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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.vector.ImageVector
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
import dev.roxy.kryptonplayer.core.ui.components.MochiCategoryHeroCard
import dev.roxy.kryptonplayer.core.ui.components.MochiEffectCard
import dev.roxy.kryptonplayer.core.ui.components.MochiPreviewFrame
import dev.roxy.kryptonplayer.core.ui.components.MochiSectionLabel
import dev.roxy.kryptonplayer.core.ui.components.MochiSettingsCard
import dev.roxy.kryptonplayer.core.ui.components.MochiSettingsColors
import dev.roxy.kryptonplayer.core.ui.components.MochiSliderCard
import dev.roxy.kryptonplayer.core.ui.components.MochiSubScreenTopBar
import dev.roxy.kryptonplayer.core.ui.components.MochiSwitch
import dev.roxy.kryptonplayer.core.ui.components.NextDialogWithDoneAndCancelButtons
import dev.roxy.kryptonplayer.core.ui.components.RadioTextButton
import dev.roxy.kryptonplayer.core.ui.components.mochyHighlightTarget
import dev.roxy.kryptonplayer.core.ui.designsystem.NextIcons
import dev.roxy.kryptonplayer.core.ui.preview.DayNightPreview
import dev.roxy.kryptonplayer.core.ui.theme.KryptonPlayerTheme
import dev.roxy.kryptonplayer.settings.composables.OptionsDialog
import dev.roxy.kryptonplayer.settings.extensions.name
import kotlin.math.abs
import kotlin.math.roundToInt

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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MochiSettingsColors.Canvas),
    ) {
        MochiSubScreenTopBar(
            title = stringResource(id = R.string.gestures),
            subtitle = "Interactive touch & swipe customization",
            onNavigateUp = onNavigateUp,
        )

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(state = rememberScrollState()),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 620.dp)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 32.dp),
            ) {
                MochiCategoryHeroCard(
                    lottieRes = R.raw.mochy_anim_gestures,
                    title = "Touch & Swipe Gestures",
                    subtitle = "Seek scrubbing, edge brightness/volume & tap speed holds",
                    lottieSize = 44.dp,
                    lottieSpeed = 0.65f,
                    lottieReverseOnRepeat = true,
                    badges = buildList {
                        if (prefs.useSeekControls) {
                            add("Seek ${prefs.seekSensitivity.round(1).toString(decimalPlaces = 1)}x")
                        }
                        if (prefs.enableBrightnessSwipeGesture || prefs.enableVolumeSwipeGesture) {
                            add("Edge Swipes")
                        }
                        if (prefs.useLongPressControls) {
                            add("${prefs.longPressControlsSpeed.round(1)}x Hold")
                        }
                    },
                    modifier = Modifier.padding(top = 14.dp, bottom = 4.dp),
                )

                // --- Group 1: Horizontal Seek Controls ---
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .mochyHighlightTarget("gesture_seek", cornerRadius = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    SectionHeaderWithReset(
                        title = "Horizontal Seek",
                        showReset = prefs.useSeekControls &&
                            abs(prefs.seekSensitivity - PlayerPreferences.DEFAULT_SEEK_SENSITIVITY) > 0.01f,
                        resetContentDescription = stringResource(id = R.string.reset_seek_sensitivity),
                        onReset = {
                            onEvent(
                                GesturePreferencesUiEvent.UpdateSeekSensitivity(
                                    PlayerPreferences.DEFAULT_SEEK_SENSITIVITY,
                                ),
                            )
                        },
                    )

                    MochiEffectCard(
                        title = stringResource(id = R.string.seek_gesture),
                        subtitle = stringResource(id = R.string.seek_gesture_description),
                        badge = if (prefs.useSeekControls) {
                            "${prefs.seekSensitivity.round(1).toString(decimalPlaces = 1)}x"
                        } else {
                            null
                        },
                        enabled = prefs.useSeekControls,
                        onToggle = { onEvent(GesturePreferencesUiEvent.ToggleUseSeekControls) },
                        preview = {
                            HorizontalSeekPreview(
                                enabled = prefs.useSeekControls,
                                sensitivity = prefs.seekSensitivity,
                            )
                        },
                    )

                    MochiSliderCard(
                        title = stringResource(id = R.string.seek_gesture_sensitivity),
                        subtitle = "Horizontal drag response multiplier",
                        valueText = "${prefs.seekSensitivity.round(1).toString(decimalPlaces = 1)}x",
                        value = prefs.seekSensitivity.coerceIn(0.1f, 2.0f),
                        valueRange = 0.1f..2.0f,
                        minLabel = "0.1x",
                        maxLabel = "2.0x",
                        enabled = prefs.useSeekControls,
                        onValueChange = { onEvent(GesturePreferencesUiEvent.UpdateSeekSensitivity(it)) },
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                // --- Group 2: Vertical Edge Swipes ---
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .mochyHighlightTarget("gesture_vertical", cornerRadius = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    MochiSectionLabel(text = "Vertical Edge Swipes")

                    MochiSettingsCard {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "Dual-Edge Swipe Zones",
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontSize = 15.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    ),
                                    color = MochiSettingsColors.TextPrimary,
                                )
                                Text(
                                    text = "Swipe left edge for brightness · right edge for volume",
                                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
                                    color = MochiSettingsColors.TextSecondary,
                                )
                            }

                            VerticalEdgeSwipesPreview(
                                brightnessEnabled = prefs.enableBrightnessSwipeGesture,
                                volumeEnabled = prefs.enableVolumeSwipeGesture,
                                brightnessSensitivity = prefs.brightnessGestureSensitivity,
                                volumeSensitivity = prefs.volumeGestureSensitivity,
                            )
                        }
                    }

                    MochiGestureToggleCard(
                        title = stringResource(id = R.string.brightness_gesture),
                        subtitle = stringResource(id = R.string.brightness_gesture_description),
                        icon = NextIcons.Brightness,
                        checked = prefs.enableBrightnessSwipeGesture,
                        showReset = prefs.enableBrightnessSwipeGesture &&
                            abs(prefs.brightnessGestureSensitivity - PlayerPreferences.DEFAULT_BRIGHTNESS_GESTURE_SENSITIVITY) > 0.01f,
                        resetContentDescription = stringResource(id = R.string.reset_brightness_gesture_sensitivity),
                        onReset = {
                            onEvent(
                                GesturePreferencesUiEvent.UpdateBrightnessGestureSensitivity(
                                    PlayerPreferences.DEFAULT_BRIGHTNESS_GESTURE_SENSITIVITY,
                                ),
                            )
                        },
                        onToggle = { onEvent(GesturePreferencesUiEvent.ToggleEnableBrightnessSwipeGesture) },
                    )

                    MochiSliderCard(
                        title = stringResource(id = R.string.brightness_gesture_sensitivity),
                        subtitle = "Left-edge vertical swipe sensitivity",
                        valueText = "${prefs.brightnessGestureSensitivity.round(1).toString(decimalPlaces = 1)}x",
                        value = prefs.brightnessGestureSensitivity.coerceIn(0.1f, 2.0f),
                        valueRange = 0.1f..2.0f,
                        minLabel = "0.1x",
                        maxLabel = "2.0x",
                        enabled = prefs.enableBrightnessSwipeGesture,
                        onValueChange = {
                            onEvent(GesturePreferencesUiEvent.UpdateBrightnessGestureSensitivity(it))
                        },
                    )

                    MochiGestureToggleCard(
                        title = stringResource(id = R.string.volume_gesture),
                        subtitle = stringResource(id = R.string.volume_gesture_description),
                        icon = NextIcons.VolumeUp,
                        checked = prefs.enableVolumeSwipeGesture,
                        showReset = prefs.enableVolumeSwipeGesture &&
                            abs(prefs.volumeGestureSensitivity - PlayerPreferences.DEFAULT_VOLUME_GESTURE_SENSITIVITY) > 0.01f,
                        resetContentDescription = stringResource(id = R.string.reset_volume_gesture_sensitivity),
                        onReset = {
                            onEvent(
                                GesturePreferencesUiEvent.UpdateVolumeGestureSensitivity(
                                    PlayerPreferences.DEFAULT_VOLUME_GESTURE_SENSITIVITY,
                                ),
                            )
                        },
                        onToggle = { onEvent(GesturePreferencesUiEvent.ToggleEnableVolumeSwipeGesture) },
                    )

                    MochiSliderCard(
                        title = stringResource(id = R.string.volume_gesture_sensitivity),
                        subtitle = "Right-edge vertical swipe sensitivity",
                        valueText = "${prefs.volumeGestureSensitivity.round(1).toString(decimalPlaces = 1)}x",
                        value = prefs.volumeGestureSensitivity.coerceIn(0.1f, 2.0f),
                        valueRange = 0.1f..2.0f,
                        minLabel = "0.1x",
                        maxLabel = "2.0x",
                        enabled = prefs.enableVolumeSwipeGesture,
                        onValueChange = {
                            onEvent(GesturePreferencesUiEvent.UpdateVolumeGestureSensitivity(it))
                        },
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                // --- Group 3: Double Tap, Zoom & Long Press ---
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .mochyHighlightTarget("gesture_taps", cornerRadius = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    SectionHeaderWithReset(
                        title = "Double Tap, Zoom & Long Press",
                        showReset = prefs.seekIncrement != PlayerPreferences.DEFAULT_SEEK_INCREMENT,
                        resetContentDescription = stringResource(id = R.string.reset_seek_increment),
                        onReset = {
                            onEvent(
                                GesturePreferencesUiEvent.UpdateSeekIncrement(
                                    PlayerPreferences.DEFAULT_SEEK_INCREMENT,
                                ),
                            )
                        },
                    )

                    MochiSettingsCard {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "Tap, Pinch & Speed Hold",
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontSize = 15.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    ),
                                    color = MochiSettingsColors.TextPrimary,
                                )
                                Text(
                                    text = "${prefs.doubleTapGesture.name()} · ${prefs.seekIncrement}s skip · ${prefs.longPressControlsSpeed.round(1)}x hold",
                                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
                                    color = MochiSettingsColors.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }

                            TapZoomHoldPreview(
                                doubleTapGesture = prefs.doubleTapGesture,
                                seekIncrement = prefs.seekIncrement,
                                useLongPress = prefs.useLongPressControls,
                                longPressSpeed = prefs.longPressControlsSpeed,
                                useZoomControls = prefs.useZoomControls,
                                enablePanGesture = prefs.enablePanGesture,
                            )
                        }
                    }

                    MochiGestureSwitchWithDividerCard(
                        title = stringResource(id = R.string.double_tap),
                        subtitle = "${stringResource(id = R.string.double_tap_description)} · ${prefs.doubleTapGesture.name()}",
                        icon = NextIcons.DoubleTap,
                        checked = prefs.doubleTapGesture != DoubleTapGesture.NONE,
                        onCardClick = {
                            onEvent(GesturePreferencesUiEvent.ShowDialog(GesturePreferenceDialog.DoubleTapDialog))
                        },
                        onToggle = { onEvent(GesturePreferencesUiEvent.ToggleDoubleTapGesture) },
                    )

                    MochiSliderCard(
                        title = stringResource(id = R.string.seek_increment),
                        subtitle = "Skip duration on double tap",
                        valueText = stringResource(id = R.string.seconds, prefs.seekIncrement),
                        value = prefs.seekIncrement.toFloat().coerceIn(1f, 60f),
                        valueRange = 1f..60f,
                        minLabel = "1s",
                        maxLabel = "60s",
                        onValueChange = {
                            onEvent(GesturePreferencesUiEvent.UpdateSeekIncrement(it.roundToInt().coerceIn(1, 60)))
                        },
                    )

                    MochiSettingsCard {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            MochiGestureToggleRow(
                                title = stringResource(id = R.string.zoom_gesture),
                                subtitle = stringResource(id = R.string.zoom_gesture_description),
                                icon = NextIcons.Pinch,
                                checked = prefs.useZoomControls,
                                enabled = true,
                                onToggle = { onEvent(GesturePreferencesUiEvent.ToggleUseZoomControls) },
                            )
                            HorizontalDivider(
                                thickness = 0.6.dp,
                                color = MochiSettingsColors.Divider,
                            )
                            MochiGestureToggleRow(
                                title = stringResource(id = R.string.pan_gesture),
                                subtitle = stringResource(id = R.string.pan_gesture_description),
                                icon = NextIcons.Pan,
                                checked = prefs.enablePanGesture,
                                enabled = prefs.useZoomControls,
                                onToggle = { onEvent(GesturePreferencesUiEvent.ToggleEnablePanGesture) },
                            )
                        }
                    }

                    MochiGestureSwitchWithDividerCard(
                        title = stringResource(id = R.string.long_press_gesture),
                        subtitle = stringResource(
                            id = R.string.long_press_gesture_desc,
                            prefs.longPressControlsSpeed,
                        ),
                        icon = NextIcons.Tap,
                        checked = prefs.useLongPressControls,
                        onCardClick = {
                            onEvent(
                                GesturePreferencesUiEvent.ShowDialog(
                                    GesturePreferenceDialog.LongPressControlsSpeedDialog,
                                ),
                            )
                        },
                        onToggle = { onEvent(GesturePreferencesUiEvent.ToggleUseLongPressControls) },
                    )
                }
            }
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
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Slider(
                            value = longPressControlsSpeed,
                            onValueChange = { longPressControlsSpeed = it.round(1) },
                            valueRange = 0.2f..4.0f,
                        )
                    },
                )
            }
        }
    }
}

/**
 * Animated horizontal seek miniature preview with sweeping touch pill, scrub delta pill
 * (`-0:12 <-> +0:12`), and live miniature timeline scrubber.
 */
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
    val maxTravelDp = 42f * sensitivity.coerceIn(0.45f, 1.5f)
    val deltaSeconds = (effectiveSweep * 12f).roundToInt()
    val progressFraction = (0.48f + effectiveSweep * 0.22f).coerceIn(0.12f, 0.88f)

    MochiPreviewFrame(
        cornerRadius = 14.dp,
        showBottomFade = true,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(114.dp)
                .alpha(activeAlpha)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            // Top skip preview badge
            Surface(
                modifier = Modifier.align(Alignment.TopCenter),
                shape = CircleShape,
                color = MochiSettingsColors.CardElevated,
                border = BorderStroke(0.75.dp, MochiSettingsColors.BorderSubtle),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "-0:12",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = if (enabled && deltaSeconds < 0) Color.White else MochiSettingsColors.TextMuted,
                    )
                    Text(
                        text = "⇄",
                        style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp),
                        color = if (enabled) MochiSettingsColors.TextSecondary else MochiSettingsColors.TextMuted,
                    )
                    Text(
                        text = "+0:12",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = if (enabled && deltaSeconds > 0) Color.White else MochiSettingsColors.TextMuted,
                    )
                }
            }

            // Center animated swipe track and gliding capsule pill
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .fillMaxWidth()
                    .height(34.dp),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(modifier = Modifier.fillMaxWidth(0.72f).height(2.dp)) {
                    drawLine(
                        color = Color.White.copy(alpha = 0.16f),
                        start = Offset(0f, size.height / 2f),
                        end = Offset(size.width, size.height / 2f),
                        strokeWidth = 1.5.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)),
                    )
                }

                Box(
                    modifier = Modifier
                        .offset {
                            IntOffset((effectiveSweep * maxTravelDp).dp.roundToPx(), 0)
                        }
                        .size(width = 48.dp, height = 22.dp)
                        .clip(CircleShape)
                        .background(
                            if (enabled) Color.White else MochiSettingsColors.Row,
                        )
                        .border(
                            width = 0.75.dp,
                            color = Color.White.copy(alpha = 0.25f),
                            shape = CircleShape,
                        ),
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
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                        color = if (enabled) MochiSettingsColors.Canvas else MochiSettingsColors.TextMuted,
                    )
                }
            }

            // Bottom miniature timeline bar
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "01:14",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = MochiSettingsColors.TextMuted,
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(3.5.dp)
                        .clip(CircleShape)
                        .background(MochiSettingsColors.Row),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(progressFraction)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = if (enabled) 0.9f else 0.35f)),
                    )
                }
                Text(
                    text = "03:42",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = MochiSettingsColors.TextMuted,
                )
            }
        }
    }
}

/**
 * Miniature dual-edge player frame showing animated left Brightness Sun meter and
 * right Volume Speaker meter pulsing independently according to enabled states.
 */
@Composable
private fun VerticalEdgeSwipesPreview(
    brightnessEnabled: Boolean,
    volumeEnabled: Boolean,
    brightnessSensitivity: Float,
    volumeSensitivity: Float,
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

    MochiPreviewFrame(cornerRadius = 14.dp) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(126.dp)
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            EdgeMeterColumn(
                modifier = Modifier.weight(1f),
                enabled = brightnessEnabled,
                level = brightnessLevel,
                icon = NextIcons.Brightness,
                accentColor = Color(0xFFFFE082),
                zoneLabel = "LEFT · SUN",
            )

            // Center miniature video stage divider
            Box(
                modifier = Modifier
                    .weight(1.1f)
                    .fillMaxHeight(),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .fillMaxHeight(0.74f)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    MochiSettingsColors.Border,
                                    Color.Transparent,
                                ),
                            ),
                        ),
                )
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(MochiSettingsColors.CardElevated)
                        .border(0.7.dp, MochiSettingsColors.BorderSubtle, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = NextIcons.Play,
                        contentDescription = null,
                        tint = MochiSettingsColors.TextSecondary,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }

            EdgeMeterColumn(
                modifier = Modifier.weight(1f),
                enabled = volumeEnabled,
                level = volumeLevel,
                icon = NextIcons.VolumeUp,
                accentColor = Color.White,
                zoneLabel = "RIGHT · VOL",
            )
        }
    }
}

@Composable
private fun EdgeMeterColumn(
    enabled: Boolean,
    level: Float,
    icon: ImageVector,
    accentColor: Color,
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
            .background(MochiSettingsColors.Card.copy(alpha = 0.65f))
            .border(0.65.dp, MochiSettingsColors.BorderSubtle, RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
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
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (enabled) accentColor else MochiSettingsColors.TextMuted,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = if (enabled) "${(level * 100).roundToInt()}%" else "OFF",
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    color = MochiSettingsColors.TextPrimary,
                )
                Text(
                    text = zoneLabel,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 9.sp,
                        letterSpacing = 0.4.sp,
                    ),
                    color = MochiSettingsColors.TextMuted,
                )
            }

            Box(
                modifier = Modifier
                    .width(8.dp)
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(MochiSettingsColors.Row),
                contentAlignment = Alignment.BottomCenter,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .fillMaxHeight(level)
                        .clip(CircleShape)
                        .background(if (enabled) accentColor else MochiSettingsColors.TextMuted),
                )
            }
        }
    }
}

/**
 * Interactive miniature preview for Double Tap skip ripples, Long Press speed pill,
 * and Pinch Zoom / Pan capabilities.
 */
@Composable
private fun TapZoomHoldPreview(
    doubleTapGesture: DoubleTapGesture,
    seekIncrement: Int,
    useLongPress: Boolean,
    longPressSpeed: Float,
    useZoomControls: Boolean,
    enablePanGesture: Boolean,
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

    MochiPreviewFrame(cornerRadius = 14.dp) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(126.dp)
                .padding(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Left rewind double-tap zone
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

                // Center Play/Pause + Long-press speed + Zoom/Pan chips
                Column(
                    modifier = Modifier
                        .weight(1.25f)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.SpaceBetween,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Surface(
                        modifier = Modifier.graphicsLayer {
                            val s = if (useLongPress) holdPulse else 1f
                            scaleX = s
                            scaleY = s
                        },
                        shape = CircleShape,
                        color = if (useLongPress) Color.White else MochiSettingsColors.Row,
                        border = BorderStroke(0.65.dp, MochiSettingsColors.BorderSubtle),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = NextIcons.Speed,
                                contentDescription = null,
                                tint = if (useLongPress) MochiSettingsColors.Canvas else MochiSettingsColors.TextMuted,
                                modifier = Modifier.size(12.dp),
                            )
                            Text(
                                text = if (useLongPress) "${longPressSpeed.round(1)}x" else "Hold Off",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold,
                                ),
                                color = if (useLongPress) MochiSettingsColors.Canvas else MochiSettingsColors.TextMuted,
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .alpha(if (showPlayPauseCenter) 1f else 0.25f)
                            .clip(CircleShape)
                            .background(MochiSettingsColors.CardElevated)
                            .border(
                                width = 1.dp,
                                color = if (showPlayPauseCenter) Color.White.copy(alpha = 0.55f) else MochiSettingsColors.Border,
                                shape = CircleShape,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = NextIcons.Play,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(15.dp),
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

                // Right fast-forward double-tap zone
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

        Surface(
            shape = CircleShape,
            color = MochiSettingsColors.CardElevated.copy(alpha = 0.85f),
            border = BorderStroke(0.6.dp, MochiSettingsColors.BorderSubtle),
        ) {
            Text(
                text = label,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
                color = if (enabled) Color.White else MochiSettingsColors.TextMuted,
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
        targetValue = if (active) MochiSettingsColors.Row else MochiSettingsColors.Stage,
        animationSpec = tween(durationMillis = 200),
        label = "pill_bg_$label",
    )
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = bgColor,
        border = BorderStroke(
            width = 0.6.dp,
            color = if (active) Color.White.copy(alpha = 0.26f) else MochiSettingsColors.BorderSubtle,
        ),
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 9.5.sp,
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
            ),
            color = if (active) MochiSettingsColors.TextPrimary else MochiSettingsColors.TextMuted,
        )
    }
}

@Composable
private fun SectionHeaderWithReset(
    title: String,
    showReset: Boolean,
    resetContentDescription: String,
    onReset: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        MochiSectionLabel(text = title)
        if (showReset) {
            Surface(
                modifier = Modifier.padding(top = 8.dp),
                shape = CircleShape,
                color = MochiSettingsColors.CardElevated,
                border = BorderStroke(0.65.dp, MochiSettingsColors.BorderSubtle),
                onClick = onReset,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = NextIcons.History,
                        contentDescription = resetContentDescription,
                        tint = MochiSettingsColors.TextSecondary,
                        modifier = Modifier.size(13.dp),
                    )
                    Text(
                        text = "Reset",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                        color = MochiSettingsColors.TextSecondary,
                    )
                }
            }
        }
    }
}

/**
 * Shared matte obsidian row layout used by toggle and divider-switch rows on the Gestures screen.
 */
@Composable
private fun GestureRowLayout(
    title: String,
    subtitle: String,
    icon: ImageVector,
    enabled: Boolean = true,
    onClick: () -> Unit,
    trailing: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.45f)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(MochiSettingsColors.IconBadge)
                .border(0.65.dp, MochiSettingsColors.BorderSubtle, RoundedCornerShape(11.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (enabled) MochiSettingsColors.TextPrimary else MochiSettingsColors.TextMuted,
                modifier = Modifier.size(19.dp),
            )
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
                color = MochiSettingsColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                ),
                color = MochiSettingsColors.TextSecondary,
            )
        }

        trailing()
    }
}

@Composable
private fun MochiGestureToggleCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    checked: Boolean,
    showReset: Boolean,
    resetContentDescription: String,
    onReset: () -> Unit,
    onToggle: () -> Unit,
) {
    MochiSettingsCard {
        GestureRowLayout(
            title = title,
            subtitle = subtitle,
            icon = icon,
            onClick = onToggle,
        ) {
            if (showReset) {
                Surface(
                    modifier = Modifier.size(30.dp),
                    shape = CircleShape,
                    color = MochiSettingsColors.Row,
                    border = BorderStroke(0.6.dp, MochiSettingsColors.BorderSubtle),
                    onClick = onReset,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = NextIcons.History,
                            contentDescription = resetContentDescription,
                            tint = MochiSettingsColors.TextSecondary,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                }
            }

            MochiSwitch(
                checked = checked,
                onCheckedChange = { onToggle() },
            )
        }
    }
}

@Composable
private fun MochiGestureToggleRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    checked: Boolean,
    enabled: Boolean,
    onToggle: () -> Unit,
) {
    GestureRowLayout(
        title = title,
        subtitle = subtitle,
        icon = icon,
        enabled = enabled,
        onClick = onToggle,
    ) {
        MochiSwitch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = { onToggle() },
        )
    }
}

/**
 * Matte obsidian clickable card with a vertical divider and trailing [MochiSwitch]
 * for preferences that have both an enable toggle and a configuration dialog.
 */
@Composable
private fun MochiGestureSwitchWithDividerCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    checked: Boolean,
    onCardClick: () -> Unit,
    onToggle: () -> Unit,
) {
    MochiSettingsCard {
        GestureRowLayout(
            title = title,
            subtitle = subtitle,
            icon = icon,
            onClick = onCardClick,
        ) {
            VerticalDivider(
                modifier = Modifier.height(34.dp),
                thickness = 0.75.dp,
                color = MochiSettingsColors.Divider,
            )

            MochiSwitch(
                checked = checked,
                onCheckedChange = { onToggle() },
            )
        }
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
