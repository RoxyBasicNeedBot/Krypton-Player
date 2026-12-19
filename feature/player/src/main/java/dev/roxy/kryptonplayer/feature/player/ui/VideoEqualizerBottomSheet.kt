package dev.roxy.kryptonplayer.feature.player.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ColorLens
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tonality
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.roxy.kryptonplayer.core.common.playback.PlaybackController
import dev.roxy.kryptonplayer.core.ui.theme.JioHotstarFontFamily
import kotlin.math.roundToInt

private data class VideoEqPreset(
    val label: String,
    val brightness: Int,
    val contrast: Int,
    val gamma: Int,
    val saturation: Int,
    val hue: Int,
)

private val VIDEO_EQ_PRESETS = listOf(
    VideoEqPreset("Neutral", brightness = 0, contrast = 0, gamma = 0, saturation = 0, hue = 0),
    VideoEqPreset("Cinema", brightness = -2, contrast = 8, gamma = 4, saturation = 4, hue = 0),
    VideoEqPreset("Vivid", brightness = 2, contrast = 14, gamma = 0, saturation = 22, hue = 0),
    VideoEqPreset("Night", brightness = -12, contrast = -6, gamma = 10, saturation = -8, hue = 0),
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun VideoEqualizerBottomSheet(
    player: PlaybackController,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val snapshot by player.state.collectAsState()
    val haptic = LocalHapticFeedback.current

    val brightness = snapshot.videoBrightness
    val contrast = snapshot.videoContrast
    val gamma = snapshot.videoGamma
    val saturation = snapshot.videoSaturation
    val hue = snapshot.videoHue

    val modifiedCount = listOf(brightness, contrast, gamma, saturation, hue).count { it != 0 }
    val hasChanges = modifiedCount > 0

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = FamPlayerMonochrome.Surface1.copy(alpha = 0.96f),
        scrimColor = Color.Black.copy(alpha = 0.24f),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 10.dp, bottom = 6.dp)
                    .size(width = 38.dp, height = 4.dp)
                    .clip(CircleShape)
                    .background(FamPlayerMonochrome.Handle),
            )
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Picture EQ",
                        fontFamily = JioHotstarFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 19.sp,
                        letterSpacing = (-0.3).sp,
                        color = FamPlayerMonochrome.White,
                    )
                    Text(
                        text = if (hasChanges) "$modifiedCount adjusted • Live preview" else "Neutral • Live libmpv color controls",
                        fontFamily = JioHotstarFontFamily,
                        fontSize = 12.sp,
                        color = FamPlayerMonochrome.Muted,
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Surface(
                        shape = CircleShape,
                        color = if (hasChanges) FamPlayerMonochrome.Surface3 else FamPlayerMonochrome.Surface2,
                        border = BorderStroke(
                            0.7.dp,
                            if (hasChanges) FamPlayerMonochrome.White.copy(alpha = 0.30f) else FamPlayerMonochrome.BorderSubtle,
                        ),
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable(enabled = hasChanges) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                player.resetVideoEqualizer()
                            },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Reset All",
                                tint = if (hasChanges) FamPlayerMonochrome.White else FamPlayerMonochrome.Disabled,
                                modifier = Modifier.size(13.dp),
                            )
                            Text(
                                text = "Reset All",
                                fontFamily = JioHotstarFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.5.sp,
                                color = if (hasChanges) FamPlayerMonochrome.White else FamPlayerMonochrome.Disabled,
                            )
                        }
                    }

                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(34.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close",
                            tint = FamPlayerMonochrome.Silver,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                }
            }

            // Quick Preset Pills
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                VIDEO_EQ_PRESETS.forEach { preset ->
                    val isSelected = brightness == preset.brightness &&
                        contrast == preset.contrast &&
                        gamma == preset.gamma &&
                        saturation == preset.saturation &&
                        hue == preset.hue
                    val bg by animateColorAsState(
                        targetValue = if (isSelected) FamPlayerMonochrome.White else FamPlayerMonochrome.Surface2,
                        animationSpec = spring(stiffness = 500f),
                        label = "eqPresetBg",
                    )
                    val fg by animateColorAsState(
                        targetValue = if (isSelected) FamPlayerMonochrome.InkOnWhite else FamPlayerMonochrome.Silver,
                        animationSpec = spring(stiffness = 500f),
                        label = "eqPresetFg",
                    )
                    Surface(
                        shape = CircleShape,
                        color = bg,
                        border = BorderStroke(
                            0.7.dp,
                            if (isSelected) FamPlayerMonochrome.White else FamPlayerMonochrome.BorderSubtle,
                        ),
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                player.setVideoEqualizer(
                                    brightness = preset.brightness,
                                    contrast = preset.contrast,
                                    gamma = preset.gamma,
                                    saturation = preset.saturation,
                                    hue = preset.hue,
                                )
                            },
                    ) {
                        Text(
                            text = preset.label,
                            fontFamily = JioHotstarFontFamily,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            fontSize = 11.5.sp,
                            color = fg,
                            modifier = Modifier.padding(horizontal = 13.dp, vertical = 6.dp),
                        )
                    }
                }
            }

            HorizontalDivider(
                thickness = 0.75.dp,
                color = FamPlayerMonochrome.BorderSubtle.copy(alpha = 0.75f),
            )

            // Five live bipolar sliders (-100..100)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                VideoEqSliderRow(
                    icon = Icons.Rounded.Contrast,
                    label = "Contrast",
                    value = contrast,
                    onValueChange = { next ->
                        player.setVideoEqualizer(contrast = next)
                    },
                    onReset = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        player.setVideoEqualizer(contrast = 0)
                    },
                )
                VideoEqSliderRow(
                    icon = Icons.Rounded.Brightness6,
                    label = "Brightness",
                    value = brightness,
                    onValueChange = { next ->
                        player.setVideoEqualizer(brightness = next)
                    },
                    onReset = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        player.setVideoEqualizer(brightness = 0)
                    },
                )
                VideoEqSliderRow(
                    icon = Icons.Rounded.Tonality,
                    label = "Gamma",
                    value = gamma,
                    onValueChange = { next ->
                        player.setVideoEqualizer(gamma = next)
                    },
                    onReset = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        player.setVideoEqualizer(gamma = 0)
                    },
                )
                VideoEqSliderRow(
                    icon = Icons.Rounded.Palette,
                    label = "Saturation",
                    value = saturation,
                    onValueChange = { next ->
                        player.setVideoEqualizer(saturation = next)
                    },
                    onReset = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        player.setVideoEqualizer(saturation = 0)
                    },
                )
                VideoEqSliderRow(
                    icon = Icons.Rounded.ColorLens,
                    label = "Hue",
                    value = hue,
                    onValueChange = { next ->
                        player.setVideoEqualizer(hue = next)
                    },
                    onReset = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        player.setVideoEqualizer(hue = 0)
                    },
                )
            }

            Spacer(modifier = Modifier.height(2.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VideoEqSliderRow(
    icon: ImageVector,
    label: String,
    value: Int,
    onValueChange: (Int) -> Unit,
    onReset: () -> Unit,
) {
    val isNeutral = value == 0
    val formattedValue = if (value > 0) "+$value" else "$value"
    val interactionSource = remember { MutableInteractionSource() }
    val isDragged by interactionSource.collectIsDraggedAsState()
    val isPressed by interactionSource.collectIsPressedAsState()
    val isInteracting = isDragged || isPressed

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = FamPlayerMonochrome.Surface2,
        border = BorderStroke(
            0.7.dp,
            if (!isNeutral) FamPlayerMonochrome.White.copy(alpha = 0.22f) else FamPlayerMonochrome.BorderSubtle,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (!isNeutral) FamPlayerMonochrome.White else FamPlayerMonochrome.Silver,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = label,
                        fontFamily = JioHotstarFontFamily,
                        fontWeight = if (!isNeutral) FontWeight.SemiBold else FontWeight.Medium,
                        fontSize = 13.sp,
                        color = if (!isNeutral) FamPlayerMonochrome.White else FamPlayerMonochrome.Silver,
                    )
                }

                // Tapping numeric value badge resets that channel back to 0
                Surface(
                    shape = CircleShape,
                    color = if (!isNeutral) FamPlayerMonochrome.White.copy(alpha = 0.14f) else Color.Transparent,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable(enabled = !isNeutral, onClick = onReset),
                ) {
                    Text(
                        text = formattedValue,
                        style = TextStyle(
                            fontFamily = JioHotstarFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            fontFeatureSettings = "tnum",
                        ),
                        color = if (!isNeutral) FamPlayerMonochrome.White else FamPlayerMonochrome.Muted,
                        textAlign = TextAlign.End,
                        modifier = Modifier
                            .widthIn(min = 34.dp)
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
            }

            Slider(
                value = value.toFloat(),
                valueRange = -100f..100f,
                onValueChange = { raw ->
                    val snapped = raw.roundToInt().coerceIn(-100, 100)
                    // Gentle magnetic snap to neutral 0 within ±2 for precision
                    val finalVal = if (snapped in -2..2) 0 else snapped
                    if (finalVal != value) {
                        onValueChange(finalVal)
                    }
                },
                interactionSource = interactionSource,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(28.dp),
                track = { sliderState ->
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(12.dp),
                    ) {
                        val cy = size.height / 2f
                        val centerX = size.width / 2f
                        val fraction = ((sliderState.value + 100f) / 200f).coerceIn(0f, 1f)
                        val activeX = size.width * fraction
                        val trackStroke = if (isInteracting) 3.5.dp.toPx() else 2.5.dp.toPx()

                        // Background track
                        drawLine(
                            color = Color.White.copy(alpha = 0.16f),
                            start = Offset(0f, cy),
                            end = Offset(size.width, cy),
                            strokeWidth = trackStroke,
                            cap = StrokeCap.Round,
                        )

                        // Active bipolar fill from center (0) to current value
                        if (activeX != centerX) {
                            drawLine(
                                color = Color.White,
                                start = Offset(centerX, cy),
                                end = Offset(activeX, cy),
                                strokeWidth = trackStroke,
                                cap = StrokeCap.Round,
                            )
                        }

                        // Subtle neutral center tick mark
                        drawLine(
                            color = Color.White.copy(alpha = 0.45f),
                            start = Offset(centerX, cy - 4.dp.toPx()),
                            end = Offset(centerX, cy + 4.dp.toPx()),
                            strokeWidth = 1.dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                    }
                },
                thumb = {
                    Box(
                        modifier = Modifier
                            .size(if (isInteracting) 16.dp else 12.dp)
                            .clip(CircleShape)
                            .background(Color.White),
                    )
                },
            )
        }
    }
}
