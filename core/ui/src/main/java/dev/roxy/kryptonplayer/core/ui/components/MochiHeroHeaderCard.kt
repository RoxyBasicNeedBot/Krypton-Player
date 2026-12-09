package dev.roxy.kryptonplayer.core.ui.components

import androidx.annotation.RawRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Handcrafted obsidian hero header card pairing a dark-staged Lottie emblem
 * with crisp typography and subtle status chips.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MochiCategoryHeroCard(
    @RawRes lottieRes: Int,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    badges: List<String> = emptyList(),
    lottieSize: Dp = 58.dp,
    lottieSpeed: Float = 0.85f,
    lottieReverseOnRepeat: Boolean = false,
    onClick: (() -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
) {
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    var isPlaying by remember { mutableStateOf(true) }
    var replayNonce by remember { mutableIntStateOf(0) }

    LaunchedEffect(replayNonce) {
        if (replayNonce > 0) {
            isPlaying = false
            withFrameNanos { }
            isPlaying = true
        }
    }

    val stageShape = RoundedCornerShape(16.dp)
    val visibleBadges = remember(badges) { badges.filter { it.isNotBlank() } }

    MochiSettingsCard(
        modifier = modifier.mochyItemPress(interactionSource = interactionSource),
        containerColor = MochiSettingsColors.Card,
        borderColor = MochiSettingsColors.Border,
        cornerRadius = 20.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    role = if (onClick != null) Role.Button else null,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        replayNonce++
                        onClick?.invoke()
                    },
                )
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(lottieSize + 16.dp)
                    .clip(stageShape)
                    .background(MochiSettingsColors.Stage)
                    .border(
                        width = 0.75.dp,
                        color = MochiSettingsColors.BorderSubtle,
                        shape = stageShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                LottieStickerImage(
                    resId = lottieRes,
                    size = lottieSize,
                    isPlaying = isPlaying,
                    speed = lottieSpeed,
                    reverseOnRepeat = lottieReverseOnRepeat,
                    contentDescription = title,
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-0.2).sp,
                    ),
                    color = MochiSettingsColors.TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )

                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontSize = 12.5.sp,
                            lineHeight = 16.5.sp,
                        ),
                        color = MochiSettingsColors.TextSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (visibleBadges.isNotEmpty()) {
                    FlowRow(
                        modifier = Modifier.padding(top = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        visibleBadges.forEach { badge ->
                            Surface(
                                shape = RoundedCornerShape(7.dp),
                                color = MochiSettingsColors.Row,
                                border = BorderStroke(0.6.dp, MochiSettingsColors.BorderSubtle),
                            ) {
                                Text(
                                    text = badge,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        letterSpacing = 0.2.sp,
                                    ),
                                    color = MochiSettingsColors.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }

            if (trailingContent != null) {
                trailingContent()
            }
        }
    }
}
