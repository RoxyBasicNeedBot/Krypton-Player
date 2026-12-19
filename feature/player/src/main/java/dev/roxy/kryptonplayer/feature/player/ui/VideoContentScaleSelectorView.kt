package dev.roxy.kryptonplayer.feature.player.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.FitScreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.roxy.kryptonplayer.core.common.playback.PlaybackController
import dev.roxy.kryptonplayer.core.common.playback.PlaybackStateSnapshot
import dev.roxy.kryptonplayer.core.model.VideoContentScale
import dev.roxy.kryptonplayer.core.ui.R
import dev.roxy.kryptonplayer.core.ui.theme.JioHotstarFontFamily
import dev.roxy.kryptonplayer.core.ui.theme.LocalPlaybackController
import dev.roxy.kryptonplayer.feature.player.mpv.PlaybackSession
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow

internal data class AspectRatioOption(
    val value: String,
    val label: String,
)

internal val VIDEO_ASPECT_RATIO_OPTIONS = listOf(
    AspectRatioOption("auto", "Auto"),
    AspectRatioOption("16:9", "16:9"),
    AspectRatioOption("16:10", "16:10"),
    AspectRatioOption("4:3", "4:3"),
    AspectRatioOption("1:1", "1:1"),
    AspectRatioOption("2.35:1", "2.35:1"),
    AspectRatioOption("21:9", "21:9"),
    AspectRatioOption("18:9", "18:9"),
    AspectRatioOption("19.5:9", "19.5:9"),
    AspectRatioOption("5:4", "5:4"),
    AspectRatioOption("9:16", "9:16"),
)

internal fun formatAspectRatioLabel(ratio: String): String =
    VIDEO_ASPECT_RATIO_OPTIONS.firstOrNull { it.value.equals(ratio, ignoreCase = true) }?.label
        ?: if (ratio.isBlank() || ratio.equals("auto", ignoreCase = true) || ratio == "-1") "Auto" else ratio

private enum class DisplayScaleOption(
    val label: String,
    val icon: ImageVector,
    val contentScale: VideoContentScale,
    val isBalancedFill: Boolean = false,
) {
    FIT("Fit", Icons.Rounded.FitScreen, VideoContentScale.BEST_FIT),
    FILL("Fill", Icons.Rounded.OpenInFull, VideoContentScale.BEST_FIT, isBalancedFill = true),
    CROP("Crop", Icons.Rounded.Crop, VideoContentScale.CROP),
    STRETCH("Stretch", Icons.Rounded.AspectRatio, VideoContentScale.STRETCH),
    HUNDRED("100%", Icons.Rounded.FullscreenExit, VideoContentScale.HUNDRED_PERCENT),
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BoxScope.VideoContentScaleSelectorView(
    modifier: Modifier = Modifier,
    show: Boolean,
    videoContentScale: VideoContentScale,
    onVideoContentScaleChanged: (VideoContentScale) -> Unit,
    onDismiss: () -> Unit,
    player: PlaybackController? = LocalPlaybackController.current,
    videoAspectOverride: String? = null,
    onVideoAspectOverrideChanged: ((String) -> Unit)? = null,
) {
    val haptic = LocalHapticFeedback.current
    val fallbackStateFlow = remember { MutableStateFlow(PlaybackStateSnapshot()) }
    val playbackState by (player?.state ?: fallbackStateFlow).collectAsState()
    val currentAspect = (videoAspectOverride ?: playbackState.videoAspectOverride)
        .trim()
        .ifBlank { "auto" }

    var balancedFillSelected by remember { mutableStateOf(false) }

    LaunchedEffect(videoContentScale) {
        if (videoContentScale != VideoContentScale.BEST_FIT && balancedFillSelected) {
            balancedFillSelected = false
        }
    }

    LaunchedEffect(balancedFillSelected, videoContentScale, playbackState.isInitialized) {
        if (balancedFillSelected && videoContentScale == VideoContentScale.BEST_FIT && PlaybackSession.isInitialized) {
            // Wait one frame so PlayerContentFrame's BEST_FIT effect finishes before applying partial fill.
            withFrameNanos { }
            PlaybackSession.setPropertyString("keepaspect", "yes")
            PlaybackSession.setPropertyDouble("panscan", 0.5)
            PlaybackSession.setPropertyString("video-unscaled", "no")
        }
    }

    val applyAspect: (String) -> Unit = { ratio ->
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        if (onVideoAspectOverrideChanged != null) {
            onVideoAspectOverrideChanged(ratio)
        } else {
            player?.setVideoAspectOverride(ratio)
        }
    }

    val activeScaleOption = when {
        balancedFillSelected && videoContentScale == VideoContentScale.BEST_FIT -> DisplayScaleOption.FILL
        videoContentScale == VideoContentScale.BEST_FIT -> DisplayScaleOption.FIT
        videoContentScale == VideoContentScale.CROP -> DisplayScaleOption.CROP
        videoContentScale == VideoContentScale.STRETCH -> DisplayScaleOption.STRETCH
        videoContentScale == VideoContentScale.HUNDRED_PERCENT -> DisplayScaleOption.HUNDRED
        else -> DisplayScaleOption.FIT
    }

    val isModified = !currentAspect.equals("auto", ignoreCase = true) ||
        activeScaleOption != DisplayScaleOption.FIT

    val sourceInfo = remember(playbackState.videoWidth, playbackState.videoHeight, playbackState.videoAspectRatio) {
        val w = playbackState.videoWidth
        val h = playbackState.videoHeight
        val ar = playbackState.videoAspectRatio
        when {
            w > 0 && h > 0 && ar > 0f -> "${w}×$h • ${String.format(Locale.US, "%.2f", ar)}:1"
            w > 0 && h > 0 -> "${w}×$h"
            else -> null
        }
    }

    OverlayView(
        modifier = modifier,
        show = show,
        title = stringResource(R.string.video_zoom),
    ) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(top = 6.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            // Scale Mode Section
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FamMonochromeSectionHeader(text = "Scale Mode")
                    if (isModified) {
                        ResetPillAction(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                balancedFillSelected = false
                                onVideoContentScaleChanged(VideoContentScale.BEST_FIT)
                                if (PlaybackSession.isInitialized) {
                                    PlaybackSession.setPropertyDouble("panscan", 0.0)
                                }
                                applyAspect("auto")
                            },
                        )
                    }
                }

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    DisplayScaleOption.entries.forEach { option ->
                        val selected = option == activeScaleOption
                        MonochromeScalePill(
                            label = option.label,
                            icon = option.icon,
                            selected = selected,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                if (option.isBalancedFill) {
                                    balancedFillSelected = true
                                    if (videoContentScale != VideoContentScale.BEST_FIT) {
                                        onVideoContentScaleChanged(VideoContentScale.BEST_FIT)
                                    }
                                } else {
                                    val wasFill = balancedFillSelected
                                    balancedFillSelected = false
                                    onVideoContentScaleChanged(option.contentScale)
                                    if (wasFill && option == DisplayScaleOption.FIT && PlaybackSession.isInitialized) {
                                        PlaybackSession.setPropertyDouble("panscan", 0.0)
                                    }
                                }
                            },
                        )
                    }
                }
            }

            HorizontalDivider(
                thickness = 0.75.dp,
                color = FamPlayerMonochrome.BorderSubtle.copy(alpha = 0.8f),
            )

            // Aspect Ratio Section
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FamMonochromeSectionHeader(text = "Aspect Ratio")
                    if (sourceInfo != null) {
                        Text(
                            text = sourceInfo,
                            fontFamily = JioHotstarFontFamily,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = FamPlayerMonochrome.Muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    VIDEO_ASPECT_RATIO_OPTIONS.forEach { option ->
                        val selected = currentAspect.equals(option.value, ignoreCase = true)
                        MonochromeAspectPill(
                            label = option.label,
                            selected = selected,
                            onClick = { applyAspect(option.value) },
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            // Done Action Pill
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                FamMonochromePillButton(
                    text = "Done",
                    primary = false,
                    compact = true,
                    onClick = onDismiss,
                )
            }
        }
    }
}

@Composable
private fun MonochromeScalePill(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val bgColor by animateColorAsState(
        targetValue = if (selected) FamPlayerMonochrome.White else FamPlayerMonochrome.Surface2,
        animationSpec = spring(stiffness = 500f),
        label = "scalePillBg",
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) FamPlayerMonochrome.InkOnWhite else FamPlayerMonochrome.Silver,
        animationSpec = spring(stiffness = 500f),
        label = "scalePillFg",
    )
    val borderColor = if (selected) FamPlayerMonochrome.White else FamPlayerMonochrome.BorderSubtle

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = bgColor,
        border = BorderStroke(0.8.dp, borderColor),
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 13.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = label,
                fontFamily = JioHotstarFontFamily,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                fontSize = 12.5.sp,
                color = contentColor,
                maxLines = 1,
            )
        }
    }
}

@Composable
internal fun MonochromeAspectPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bgColor by animateColorAsState(
        targetValue = if (selected) FamPlayerMonochrome.White else FamPlayerMonochrome.Surface2,
        animationSpec = spring(stiffness = 500f),
        label = "aspectPillBg",
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) FamPlayerMonochrome.InkOnWhite else FamPlayerMonochrome.Silver,
        animationSpec = spring(stiffness = 500f),
        label = "aspectPillFg",
    )
    val borderColor = if (selected) FamPlayerMonochrome.White else FamPlayerMonochrome.BorderSubtle

    Surface(
        shape = CircleShape,
        color = bgColor,
        border = BorderStroke(0.8.dp, borderColor),
        modifier = modifier
            .height(34.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 13.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                fontFamily = JioHotstarFontFamily,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                fontSize = 12.sp,
                color = contentColor,
                maxLines = 1,
                letterSpacing = 0.2.sp,
            )
        }
    }
}

@Composable
private fun ResetPillAction(onClick: () -> Unit) {
    Surface(
        shape = CircleShape,
        color = FamPlayerMonochrome.Surface3,
        border = BorderStroke(0.6.dp, FamPlayerMonochrome.BorderSubtle),
        modifier = Modifier
            .clip(CircleShape)
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Refresh,
                contentDescription = "Reset",
                tint = FamPlayerMonochrome.Silver,
                modifier = Modifier.size(12.dp),
            )
            Text(
                text = "Reset",
                fontFamily = JioHotstarFontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 11.sp,
                color = FamPlayerMonochrome.Silver,
            )
        }
    }
}
