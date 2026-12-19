// Ported and adapted from Mochi Music v10.4.0 (commit 5812043e, GPL-3.0):
// ui/screens/settings/SettingsPane.kt, SettingsRows.kt & SettingsRecommendations.kt
// Copyright (c) Mochy Music contributors. Adapted for Krypton Player under GPL-3.0.

package dev.roxy.kryptonplayer.settings.composables.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.airbnb.lottie.compose.LottieConstants
import dev.roxy.kryptonplayer.core.ui.R
import dev.roxy.kryptonplayer.core.ui.components.HapticCue
import dev.roxy.kryptonplayer.core.ui.components.LocalMochyHaptics
import dev.roxy.kryptonplayer.core.ui.components.LottieStickerImage
import dev.roxy.kryptonplayer.core.ui.components.MochiSettingsCard
import dev.roxy.kryptonplayer.core.ui.components.MochiSettingsColors
import dev.roxy.kryptonplayer.core.ui.components.RoundedHighlight
import dev.roxy.kryptonplayer.core.ui.components.mochyItemPress
import dev.roxy.kryptonplayer.feature.settings.R as SettingsR
import dev.roxy.kryptonplayer.settings.composables.AnimatedSettingsIcon
import dev.roxy.kryptonplayer.settings.composables.MochyStaggeredReveal

private val PaneSectionCornerRadius = 22.dp
private val PaneBubbleColor = Color(0xFF171718)
private val PaneRowPressedColor = Color(0xFF23242A)
private val PaneBadgeColor = Color(0xFF272830)
private val PaneUpdateBadgeDot = Color(0xFF4ADE80)

/**
 * Mochi Music v10.4.0 List View body:
 * Optional dismissible [RecommendedPaneCard] followed by grouped [SettingsPaneSection] cards.
 */
@Composable
internal fun KryptonSettingsListContent(
    groups: List<KryptonSettingsGroup>,
    recommendations: List<KryptonRecommendedTip>,
    hideRecommendationsCard: Boolean,
    onDismissRecommendation: (String) -> Unit,
    onDismissAllRecommendations: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val showRecs = !hideRecommendationsCard && recommendations.isNotEmpty()
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (showRecs) {
            MochyStaggeredReveal(index = 0) {
                RecommendedPaneCard(
                    recommendations = recommendations,
                    onDismissTip = onDismissRecommendation,
                    onDismissAll = onDismissAllRecommendations,
                )
            }
        }

        groups.forEachIndexed { idx, group ->
            MochyStaggeredReveal(index = idx + if (showRecs) 1 else 0) {
                SettingsPaneSection(
                    title = group.title,
                    items = group.items,
                )
            }
        }
    }
}

/**
 * Port of Mochi Music v10.4.0's `RecommendedCard` for List View mode.
 */
@Composable
internal fun RecommendedPaneCard(
    recommendations: List<KryptonRecommendedTip>,
    onDismissTip: (String) -> Unit,
    onDismissAll: () -> Unit,
) {
    if (recommendations.isEmpty()) return
    val haptics = LocalMochyHaptics.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(PaneBubbleColor)
            .border(0.7.dp, MochiSettingsColors.Border, RoundedCornerShape(24.dp))
            .padding(horizontal = 8.dp, vertical = 10.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 6.dp, top = 4.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "RECOMMENDED",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 11.5.sp,
                    letterSpacing = 0.9.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
                color = Color.White.copy(alpha = 0.56f),
            )
            Text(
                text = "Hide",
                style = MaterialTheme.typography.labelMedium.copy(
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                ),
                color = MochiSettingsColors.TextSecondary,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(onClick = onDismissAll)
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            )
        }

        recommendations.forEachIndexed { index, recommendation ->
            if (index > 0) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 64.dp, end = 10.dp)
                        .height(0.8.dp)
                        .background(Color.White.copy(alpha = 0.08f)),
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = remember { RoundedHighlight(cornerRadius = 16.dp) },
                    ) {
                        haptics.play(HapticCue.TAP)
                        recommendation.onClick()
                    }
                    .padding(horizontal = 10.dp, vertical = 10.dp)
                    .testTag("list_rec_${recommendation.id}"),
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(recommendation.accentTint.copy(alpha = 0.14f))
                        .border(0.7.dp, recommendation.accentTint.copy(alpha = 0.25f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(id = recommendation.iconRes),
                        contentDescription = null,
                        tint = recommendation.accentTint,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = recommendation.title,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "Settings › ${recommendation.pageLabel} · ${recommendation.detail}",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp),
                        color = Color.White.copy(alpha = 0.55f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .clickable { onDismissTip(recommendation.id) },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(id = SettingsR.drawable.mochy10_close),
                        contentDescription = "Dismiss tip",
                        tint = Color.White.copy(alpha = 0.42f),
                        modifier = Modifier.size(15.dp),
                    )
                }
            }
        }
    }
}

/**
 * Grouped obsidian settings pane container adapted from Mochi Music v10.4.0 `SettingsSection` / `SettingsRows`.
 */
@Composable
internal fun SettingsPaneSection(
    title: String,
    items: List<KryptonSettingsItem>,
    modifier: Modifier = Modifier,
) {
    if (items.isEmpty()) return
    Column(
        modifier = modifier.animateContentSize(animationSpec = tween(220)),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = title.uppercase(),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.9.sp,
            color = MochiSettingsColors.TextSecondary,
            modifier = Modifier.padding(horizontal = 6.dp),
        )
        MochiSettingsCard(
            containerColor = MochiSettingsColors.Card,
            borderColor = MochiSettingsColors.Border,
            cornerRadius = PaneSectionCornerRadius,
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                items.forEachIndexed { index, item ->
                    SettingsPaneLinkRow(item = item)
                    if (index < items.lastIndex) {
                        HorizontalDivider(
                            modifier = Modifier.padding(start = 68.dp, end = 16.dp),
                            thickness = 0.6.dp,
                            color = MochiSettingsColors.Divider,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun SettingsPaneLinkRow(
    item: KryptonSettingsItem,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalMochyHaptics.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    var animTrigger by remember { mutableIntStateOf(0) }
    val rowBg by animateColorAsState(
        targetValue = if (isPressed) PaneRowPressedColor.copy(alpha = 0.72f) else MochiSettingsColors.Card,
        animationSpec = tween(140),
        label = "settings_pane_row_bg",
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .background(rowBg)
            .mochyItemPress(interactionSource, pressedScale = 0.985f)
            .clickable(
                interactionSource = interactionSource,
                indication = remember { RoundedHighlight(cornerRadius = 14.dp) },
                onClick = {
                    haptics.play(HapticCue.TAP)
                    animTrigger++
                    item.onClick()
                },
            )
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag(item.testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(if (item.iconBadgeColor != Color(0xFF21232B)) item.iconBadgeColor else PaneBadgeColor)
                .border(0.65.dp, MochiSettingsColors.BorderSubtle, RoundedCornerShape(11.dp)),
            contentAlignment = Alignment.Center,
        ) {
            AnimatedContent(
                targetState = item.isLoading,
                transitionSpec = { fadeIn(tween(150)).togetherWith(fadeOut(tween(150))) },
                label = "settings_row_icon_loading",
            ) { loading ->
                if (loading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MochiSettingsColors.AccentWhite,
                    )
                } else {
                    AnimatedSettingsIcon(
                        painter = painterResource(id = item.iconRes),
                        animationType = item.animation,
                        tint = MochiSettingsColors.TextPrimary,
                        triggerKey = animTrigger,
                        iconSize = 19.dp,
                    )
                }
            }
            if (item.hasBadgeDot && !item.isLoading) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(PaneUpdateBadgeDot),
                )
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = MochiSettingsColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = item.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MochiSettingsColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        // Trailing chevron matching Mochi v10.4.0 NextArrow()
        Icon(
            painter = painterResource(id = R.drawable.mochy_chevron_right),
            contentDescription = null,
            tint = MochiSettingsColors.TextMuted,
            modifier = Modifier.size(18.dp),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SettingsSearchEmptyCard(
    query: String,
    onClearSearch: () -> Unit,
    onSuggestionClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val suggestions = remember {
        listOf("Aspect", "Gamma", "Anime4K", "Discord", "Intro Skip", "Subtitle", "Backup", "Mochy")
    }
    MochiSettingsCard(
        modifier = modifier,
        containerColor = MochiSettingsColors.Card,
        borderColor = MochiSettingsColors.Border,
        cornerRadius = PaneSectionCornerRadius,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            LottieStickerImage(
                resId = R.raw.anim_duck_search,
                size = 86.dp,
                iterations = LottieConstants.IterateForever,
                speed = 0.9f,
                contentDescription = null,
            )
            Text(
                text = "Nothing matches \"$query\"",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MochiSettingsColors.TextPrimary,
                textAlign = TextAlign.Center,
            )
            Text(
                text = "Try searching for aspect ratio, gamma, Anime4K, Discord RPC, Telegram, subtitles, or backup.",
                style = MaterialTheme.typography.bodySmall,
                color = MochiSettingsColors.TextSecondary,
                textAlign = TextAlign.Center,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(top = 4.dp),
            ) {
                suggestions.forEach { tag ->
                    Surface(
                        shape = CircleShape,
                        color = MochiSettingsColors.Row,
                        border = BorderStroke(0.7.dp, MochiSettingsColors.Border),
                        onClick = { onSuggestionClick(tag) },
                    ) {
                        Text(
                            text = tag,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            style = MaterialTheme.typography.labelMedium,
                            color = MochiSettingsColors.TextPrimary,
                        )
                    }
                }
            }
            Surface(
                shape = CircleShape,
                color = MochiSettingsColors.CardElevated,
                border = BorderStroke(0.75.dp, MochiSettingsColors.Border),
                onClick = onClearSearch,
                modifier = Modifier.padding(top = 4.dp),
            ) {
                Text(
                    text = "Clear search",
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = MochiSettingsColors.AccentWhite,
                )
            }
        }
    }
}
