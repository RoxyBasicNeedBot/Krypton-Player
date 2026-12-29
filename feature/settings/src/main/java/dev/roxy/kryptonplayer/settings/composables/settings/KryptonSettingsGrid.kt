// Ported and adapted from Mochi Music v10.4.0 (commit 5812043e, GPL-3.0):
// ui/screens/settings/SettingsGridView.kt
// Copyright (c) Mochy Music contributors. Adapted for Krypton Player under GPL-3.0.

package dev.roxy.kryptonplayer.settings.composables.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.roxy.kryptonplayer.core.ui.components.HapticCue
import dev.roxy.kryptonplayer.core.ui.components.LocalMochyHaptics
import dev.roxy.kryptonplayer.core.ui.components.MochiSettingsColors
import dev.roxy.kryptonplayer.core.ui.components.RoundedHighlight
import dev.roxy.kryptonplayer.core.ui.components.SettingsGridTransition
import dev.roxy.kryptonplayer.core.ui.components.containerTransformSource
import dev.roxy.kryptonplayer.feature.settings.R as SettingsR
import dev.roxy.kryptonplayer.settings.navigation.aboutPreferencesNavigationRoute
import dev.roxy.kryptonplayer.settings.navigation.appearancePreferencesNavigationRoute
import dev.roxy.kryptonplayer.settings.navigation.audioPreferencesNavigationRoute
import dev.roxy.kryptonplayer.settings.navigation.backupRestorePreferencesNavigationRoute
import dev.roxy.kryptonplayer.settings.navigation.decoderPreferencesNavigationRoute
import dev.roxy.kryptonplayer.settings.navigation.discordPreferencesNavigationRoute
import dev.roxy.kryptonplayer.settings.navigation.generalPreferencesNavigationRoute
import dev.roxy.kryptonplayer.settings.navigation.gesturePreferencesNavigationRoute
import dev.roxy.kryptonplayer.settings.navigation.lyricsPreferencesNavigationRoute
import dev.roxy.kryptonplayer.settings.navigation.mediaLibraryPreferencesNavigationRoute
import dev.roxy.kryptonplayer.settings.navigation.modulesPreferencesNavigationRoute
import dev.roxy.kryptonplayer.settings.navigation.playerPreferencesNavigationRoute
import dev.roxy.kryptonplayer.settings.navigation.statsPreferencesNavigationRoute
import dev.roxy.kryptonplayer.settings.navigation.storagePreferencesNavigationRoute
import dev.roxy.kryptonplayer.settings.navigation.subtitlePreferencesNavigationRoute
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

internal val SettingsGridCardCornerRadius = 20.dp
private val SettingsGridCardShape = RoundedCornerShape(SettingsGridCardCornerRadius)
private val SettingsGridCardColor = Color(0xFF171718)
private val SettingsGridCardPressedColor = Color(0xFF212124)
private val SettingsGridCardBorderColor = Color.White.copy(alpha = 0.055f)
private val SettingsSectionLabelColor = Color(0xFFAEAEB2)
private val SettingsCardHeight = 108.dp
private val SettingsGridGap = 10.dp
private val SettingsUpdateBadgeColor = Color(0xFF4ADE80)

@Composable
internal fun KryptonSettingsGridContent(
    lookup: Map<String, KryptonSettingsItem>,
    recommendations: List<KryptonRecommendedTip>,
    hideRecommendationsCard: Boolean,
    onDismissRecommendation: (String) -> Unit,
    onDismissAllRecommendations: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val showRecs = !hideRecommendationsCard && recommendations.isNotEmpty()
    val player = lookup["player"]
    val decoder = lookup["decoder"]
    val audio = lookup["audio"]
    val subtitle = lookup["subtitle"]
    val lyrics = lookup["lyrics"]
    val gestures = lookup["gestures"]
    val appearance = lookup["appearance"]
    val modules = lookup["modules"]
    val mediaLibrary = lookup["media_library"]
    val general = lookup["general"]
    val discord = lookup["discord"]
    val watchParty = lookup["watch_party"]
    val storage = lookup["storage"]
    val stats = lookup["stats"]
    val backup = lookup["backup_restore"]
    val updates = lookup["updates"]
    val about = lookup["about"]

    Column(
        modifier = modifier.fillMaxWidth(),
    ) {
        if (showRecs) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Quick Setup",
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                        color = SettingsSectionLabelColor,
                    )
                    Text(
                        text = "Hide",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                        color = MochiSettingsColors.TextSecondary,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable(onClick = onDismissAllRecommendations)
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                            .testTag("settings_hide_recommendations"),
                    )
                }
                GridRecommendationsCard(
                    recommendations = recommendations,
                    onDismissTip = onDismissRecommendation,
                )
            }
        }

        // Playback & Video
        Column(modifier = Modifier.fillMaxWidth()) {
            SettingsGridSectionTitle(
                text = "Playback & Video",
                topPadding = if (showRecs) 22.dp else 2.dp,
            )
            Column(verticalArrangement = Arrangement.spacedBy(SettingsGridGap)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(SettingsGridGap),
                ) {
                    if (player != null) {
                        KryptonSettingsGridCard(
                            item = player,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (decoder != null) {
                        KryptonSettingsGridCard(
                            item = decoder,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                if (audio != null) {
                    KryptonSettingsGridCard(
                        item = audio,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(SettingsGridGap),
                ) {
                    if (subtitle != null) {
                        KryptonSettingsGridCard(
                            item = subtitle,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (lyrics != null) {
                        KryptonSettingsGridCard(
                            item = lyrics,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                if (gestures != null) {
                    KryptonSettingsGridCard(
                        item = gestures,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        // Look & Feel
        Column(modifier = Modifier.fillMaxWidth()) {
            SettingsGridSectionTitle(text = "Look & Library")
            Column(verticalArrangement = Arrangement.spacedBy(SettingsGridGap)) {
                if (appearance != null) {
                    KryptonSettingsGridCard(
                        item = appearance,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (modules != null) {
                    KryptonSettingsGridCard(
                        item = modules,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(SettingsGridGap),
                ) {
                    if (mediaLibrary != null) {
                        KryptonSettingsGridCard(
                            item = mediaLibrary,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (general != null) {
                        KryptonSettingsGridCard(
                            item = general,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        // Social & Cloud
        Column(modifier = Modifier.fillMaxWidth()) {
            SettingsGridSectionTitle(text = "Social & Cloud")
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(SettingsGridGap),
            ) {
                if (discord != null) {
                    KryptonSettingsGridCard(
                        item = discord,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (watchParty != null) {
                    KryptonSettingsGridCard(
                        item = watchParty,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        // Data & System
        Column(modifier = Modifier.fillMaxWidth()) {
            SettingsGridSectionTitle(text = "Data & Usage")
            Column(verticalArrangement = Arrangement.spacedBy(SettingsGridGap)) {
                if (storage != null) {
                    KryptonSettingsGridCard(
                        item = storage,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(SettingsGridGap),
                ) {
                    if (stats != null) {
                        KryptonSettingsGridCard(
                            item = stats,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (backup != null) {
                        KryptonSettingsGridCard(
                            item = backup,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        // Updates & About
        Column(modifier = Modifier.fillMaxWidth()) {
            SettingsGridSectionTitle(text = "Updates & About")
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(SettingsGridGap),
            ) {
                if (updates != null) {
                    KryptonSettingsGridCard(
                        item = updates,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (about != null) {
                    KryptonSettingsGridCard(
                        item = about,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsGridSectionTitle(
    text: String,
    topPadding: Dp = 22.dp,
) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge.copy(
            fontSize = 14.sp,
            lineHeight = 18.sp,
            fontWeight = FontWeight.Medium,
        ),
        color = SettingsSectionLabelColor,
        modifier = Modifier.padding(top = topPadding, bottom = 10.dp),
    )
}

@Composable
private fun GridRecommendationsCard(
    recommendations: List<KryptonRecommendedTip>,
    onDismissTip: (String) -> Unit,
) {
    val haptics = LocalMochyHaptics.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(SettingsGridCardShape)
            .background(SettingsGridCardColor)
            .border(0.7.dp, SettingsGridCardBorderColor, SettingsGridCardShape),
    ) {
        recommendations.forEachIndexed { index, recommendation ->
            if (index > 0) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .height(0.8.dp)
                        .background(Color.White.copy(alpha = 0.08f)),
                )
            }
            val interactionSource = remember { MutableInteractionSource() }
            val isPressed by interactionSource.collectIsPressedAsState()
            val scale by animateFloatAsState(
                targetValue = if (isPressed) 0.985f else 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMedium,
                ),
                label = "grid_rec_press_scale",
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                    }
                    .clickable(
                        interactionSource = interactionSource,
                        indication = remember { RoundedHighlight(cornerRadius = 14.dp) },
                        onClick = {
                            haptics.play(HapticCue.TAP)
                            SettingsGridTransition.clearPending()
                            recommendation.onClick()
                        },
                    )
                    .padding(start = 16.dp, end = 12.dp, top = 14.dp, bottom = 14.dp)
                    .testTag("rec_${recommendation.id}"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(recommendation.accentTint.copy(alpha = 0.14f))
                        .border(0.7.dp, recommendation.accentTint.copy(alpha = 0.25f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(id = recommendation.iconRes),
                        contentDescription = null,
                        tint = recommendation.accentTint,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = recommendation.title,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = 14.5.sp,
                            lineHeight = 18.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Settings › ${recommendation.pageLabel} · ${recommendation.detail}",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 11.5.sp,
                            lineHeight = 14.sp,
                            fontWeight = FontWeight.Normal,
                        ),
                        color = Color.White.copy(alpha = 0.56f),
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

private fun settingsRouteForItemId(id: String): String? = when (id) {
    "appearance" -> appearancePreferencesNavigationRoute
    "modules" -> modulesPreferencesNavigationRoute
    "media_library" -> mediaLibraryPreferencesNavigationRoute
    "player" -> playerPreferencesNavigationRoute
    "gestures" -> gesturePreferencesNavigationRoute
    "decoder" -> decoderPreferencesNavigationRoute
    "audio" -> audioPreferencesNavigationRoute
    "subtitle" -> subtitlePreferencesNavigationRoute
    "lyrics" -> lyricsPreferencesNavigationRoute
    "general" -> generalPreferencesNavigationRoute
    "stats" -> statsPreferencesNavigationRoute
    "backup_restore" -> backupRestorePreferencesNavigationRoute
    "storage" -> storagePreferencesNavigationRoute
    "discord" -> discordPreferencesNavigationRoute
    "about" -> aboutPreferencesNavigationRoute
    else -> null
}

@Composable
internal fun KryptonSettingsGridCard(
    item: KryptonSettingsItem,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalMochyHaptics.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val route = remember(item.id) { settingsRouteForItemId(item.id) }
    val transformKey = remember(route) { route?.let(SettingsGridTransition::cardTransformKey) }

    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.968f else 1f,
        animationSpec = spring(
            dampingRatio = 0.72f,
            stiffness = 560f,
        ),
        label = "settings_grid_card_scale",
    )

    val cardBg = if (isPressed) SettingsGridCardPressedColor else SettingsGridCardColor

    Box(
        modifier = modifier
            .height(SettingsCardHeight)
            .then(
                if (transformKey != null) {
                    Modifier.containerTransformSource(
                        key = transformKey,
                        cornerRadius = SettingsGridCardCornerRadius,
                    )
                } else {
                    Modifier
                },
            )
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .clip(SettingsGridCardShape)
            .background(cardBg)
            .then(
                if (item.hasBadgeDot) {
                    Modifier.border(
                        width = 0.9.dp,
                        color = SettingsUpdateBadgeColor.copy(alpha = 0.36f),
                        shape = SettingsGridCardShape,
                    )
                } else {
                    Modifier
                },
            )
            .clickable(
                interactionSource = interactionSource,
                indication = remember { RoundedHighlight(cornerRadius = SettingsGridCardCornerRadius) },
                onClick = {
                    haptics.play(HapticCue.TAP)
                    if (route != null) {
                        SettingsGridTransition.arm(route)
                    } else {
                        SettingsGridTransition.clearPending()
                    }
                    item.onClick()
                },
            )
            .testTag(item.testTag),
    ) {
        // Mochi v10.4.0 cached decorative vector artwork peeking from the right side
        GridCardArtworkLayer(artwork = item.artwork)

        if (item.hasBadgeDot) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(14.dp)
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(SettingsUpdateBadgeColor),
            )
        }

        // Exact Mochi Music v10.4.0 bottom-left stack: static pure white 19.dp icon + title
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, bottom = 15.dp),
        ) {
            AnimatedContent(
                targetState = item.isLoading,
                transitionSpec = { fadeIn(tween(150)).togetherWith(fadeOut(tween(150))) },
                label = "grid_card_icon_loading",
            ) { loading ->
                if (loading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = Color.White,
                    )
                } else {
                    Icon(
                        painter = painterResource(id = item.iconRes),
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(19.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.height(7.dp))
            Text(
                text = item.shortTitle,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontSize = 14.5.sp,
                    lineHeight = 18.sp,
                    fontWeight = FontWeight.Medium,
                ),
                color = Color.White.copy(alpha = 0.94f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Port of Mochi Music v10.4.0's sliding spring Grid ↔ List view switcher pill.
 */
@Composable
internal fun KryptonSettingsViewSwitcher(
    isGridView: Boolean,
    onSelectGrid: (Boolean) -> Unit,
    showRestoreTips: Boolean,
    onRestoreTips: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalMochyHaptics.current
    val pillWidth = 116.dp
    val pillHeight = 42.dp
    val innerPad = 4.dp
    val segmentWidth = (pillWidth - innerPad * 2) / 2
    val pillShape = remember { RoundedCornerShape(21.dp) }
    val thumbShape = remember { RoundedCornerShape(17.dp) }

    val slideFraction = animateFloatAsState(
        targetValue = if (isGridView) 0f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "settings_view_pill_slide",
    )

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 24.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "View",
                style = MaterialTheme.typography.labelLarge.copy(
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                ),
                color = SettingsSectionLabelColor,
            )
            if (showRestoreTips) {
                Text(
                    text = "Show setup tips",
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                    color = MochiSettingsColors.TextSecondary,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable(onClick = onRestoreTips)
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                        .testTag("settings_restore_recommendations"),
                )
            }
        }
        Box(
            modifier = Modifier
                .size(width = pillWidth, height = pillHeight)
                .clip(pillShape)
                .background(Color(0xFF232325))
                .border(0.6.dp, SettingsGridCardBorderColor, pillShape),
        ) {
            // Sliding active thumb indicator
            Box(
                modifier = Modifier
                    .padding(innerPad)
                    .size(width = segmentWidth, height = pillHeight - innerPad * 2)
                    .graphicsLayer {
                        translationX = slideFraction.value * size.width
                    }
                    .clip(thumbShape)
                    .background(Color(0xFF3E3E42)),
            )

            // Center hairline divider matching Mochi v10.4.0
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .width(1.dp)
                    .height(16.dp)
                    .background(Color.White.copy(alpha = 0.22f)),
            )

            Row(modifier = Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .semantics {
                            contentDescription = "Grid view"
                            selected = isGridView
                        }
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = remember { RoundedHighlight(cornerRadius = 17.dp) },
                            role = Role.Tab,
                        ) {
                            if (!isGridView) haptics.play(HapticCue.TICK)
                            onSelectGrid(true)
                        }
                        .testTag("settings_view_grid_tab"),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(id = SettingsR.drawable.mochy10_grid_view),
                        contentDescription = null,
                        tint = Color.White.copy(alpha = if (isGridView) 0.96f else 0.55f),
                        modifier = Modifier.size(18.dp),
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .semantics {
                            contentDescription = "List view"
                            selected = !isGridView
                        }
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = remember { RoundedHighlight(cornerRadius = 17.dp) },
                            role = Role.Tab,
                        ) {
                            if (isGridView) haptics.play(HapticCue.TICK)
                            onSelectGrid(false)
                        }
                        .testTag("settings_view_list_tab"),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(id = SettingsR.drawable.mochy10_list),
                        contentDescription = null,
                        tint = Color.White.copy(alpha = if (!isGridView) 0.96f else 0.55f),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

// --- Cached decorative vector artworks ported from Mochi Music v10.4.0 (zero per-frame allocations) ---

@Composable
private fun BoxScope.GridCardArtworkLayer(artwork: KryptonGridArtwork) {
    when (artwork) {
        KryptonGridArtwork.AUDIO_EQ -> AudioEqCardArtwork()
        KryptonGridArtwork.PLAYER_TRIANGLE -> PlayerTriangleCardArtwork()
        KryptonGridArtwork.DECODER_CUBE -> DecoderCubeCardArtwork()
        KryptonGridArtwork.SUBTITLE_LINES -> SubtitleLinesCardArtwork()
        KryptonGridArtwork.LYRICS_CARD -> LyricsTiltedCardArtwork()
        KryptonGridArtwork.GESTURES_FRAMES -> GesturesFramesCardArtwork()
        KryptonGridArtwork.APPEARANCE_PALETTE -> AppearancePaletteCardArtwork()
        KryptonGridArtwork.MODULES_PUZZLE -> ModulesPuzzleCardArtwork()
        KryptonGridArtwork.MEDIA_LIBRARY_CHEVRON -> MediaLibraryChevronCardArtwork()
        KryptonGridArtwork.GENERAL_GEAR -> GeneralGearCardArtwork()
        KryptonGridArtwork.DISCORD_NODES -> DiscordNodesCardArtwork()
        KryptonGridArtwork.WATCH_PARTY_SHIELD -> WatchPartyShieldCardArtwork()
        KryptonGridArtwork.STORAGE_SLABS -> StorageSlabsCardArtwork()
        KryptonGridArtwork.STATS_WAVEFORM -> StatsWaveformCardArtwork()
        KryptonGridArtwork.BACKUP_STACK -> BackupStackCardArtwork()
        KryptonGridArtwork.UPDATES_ARROW -> UpdatesArrowCardArtwork()
        KryptonGridArtwork.ABOUT_DIAMOND -> AboutDiamondCardArtwork()
    }
}

@Composable
private fun BoxScope.AudioEqCardArtwork() {
    Box(
        modifier = Modifier
            .matchParentSize()
            .drawWithCache {
                val barColor = Color(0xFF42623B)
                val barW = 16.dp.toPx()
                val corner = CornerRadius(barW / 2f, barW / 2f)
                val gap = 22.dp.toPx()
                val baseX = size.width * 0.78f
                val pivot = Offset(size.width * 0.84f, size.height * 0.28f)
                onDrawBehind {
                    rotate(degrees = 20f, pivot = pivot) {
                        drawRoundRect(
                            color = barColor,
                            topLeft = Offset(baseX - gap, -22.dp.toPx()),
                            size = Size(barW, 72.dp.toPx()),
                            cornerRadius = corner,
                        )
                        drawRoundRect(
                            color = barColor,
                            topLeft = Offset(baseX, -24.dp.toPx()),
                            size = Size(barW, 102.dp.toPx()),
                            cornerRadius = corner,
                        )
                        drawRoundRect(
                            color = barColor,
                            topLeft = Offset(baseX + gap, -18.dp.toPx()),
                            size = Size(barW, 74.dp.toPx()),
                            cornerRadius = corner,
                        )
                    }
                }
            },
    )
}

@Composable
private fun BoxScope.StatsWaveformCardArtwork() {
    Box(
        modifier = Modifier
            .matchParentSize()
            .drawWithCache {
                val accent = Color(0xFF334957)
                val muted = Color(0xFF263540)
                val barW = 6.dp.toPx()
                val gap = 10.dp.toPx()
                val corner = CornerRadius(barW / 2f, barW / 2f)
                val heights = floatArrayOf(0.24f, 0.48f, 0.70f, 0.40f, 0.82f, 0.56f)
                val startX = size.width - (heights.size * gap) - 8.dp.toPx()
                val midY = size.height * 0.36f
                onDrawBehind {
                    heights.forEachIndexed { index, frac ->
                        val h = size.height * frac * 0.65f
                        drawRoundRect(
                            color = if (index % 2 == 0) accent else muted,
                            topLeft = Offset(startX + index * gap, midY - h / 2f),
                            size = Size(barW, h),
                            cornerRadius = corner,
                        )
                    }
                }
            },
    )
}

@Composable
private fun BoxScope.PlayerTriangleCardArtwork() {
    Box(
        modifier = Modifier
            .matchParentSize()
            .drawWithCache {
                val color = Color(0xFF342E42)
                val w = size.width
                val h = size.height
                val p1 = Offset(w * 0.62f, h * 0.14f)
                val p2 = Offset(w * 1.12f, h * 0.24f)
                val p3 = Offset(w * 0.78f, h * 0.92f)
                val path = roundedTrianglePath(p1, p2, p3, radius = 14.dp.toPx())
                onDrawBehind {
                    drawPath(path, color = color)
                }
            },
    )
}

@Composable
private fun BoxScope.AppearancePaletteCardArtwork() {
    Box(
        modifier = Modifier
            .matchParentSize()
            .drawWithCache {
                val discColor = Color(0xFF23252C)
                val topWashColor = Color(0xFF243B27)
                val redDot = Color(0xFF7B4145)
                val greenDot = Color(0xFF396C3B)
                val blueDot = Color(0xFF34357A)
                val w = size.width
                val h = size.height
                val discCenter = Offset(w * 0.85f, h * 0.34f)
                val discRadius = h * 0.82f
                val washCenter = Offset(w * 0.91f, h * 0.08f)
                val washRadius = h * 0.42f
                val dotR = 11.dp.toPx()
                val redPos = Offset(w * 0.74f, h * 0.35f)
                val greenPos = Offset(w * 0.82f, h * 0.62f)
                val bluePos = Offset(w * 0.92f, h * 0.65f)
                onDrawBehind {
                    drawCircle(color = discColor, radius = discRadius, center = discCenter)
                    drawCircle(color = topWashColor, radius = washRadius, center = washCenter)
                    drawCircle(color = redDot, radius = dotR, center = redPos)
                    drawCircle(color = greenDot, radius = dotR, center = greenPos)
                    drawCircle(color = blueDot, radius = dotR, center = bluePos)
                }
            },
    )
}

@Composable
private fun BoxScope.LyricsTiltedCardArtwork() {
    Box(
        modifier = Modifier
            .matchParentSize()
            .drawWithCache {
                val color = Color(0xFF23384D)
                val boxSize = 78.dp.toPx()
                val radius = CornerRadius(18.dp.toPx(), 18.dp.toPx())
                val topLeft = Offset(size.width * 0.62f, -20.dp.toPx())
                val pivot = Offset(topLeft.x + boxSize / 2f, topLeft.y + boxSize / 2f)
                onDrawBehind {
                    rotate(degrees = 12f, pivot = pivot) {
                        drawRoundRect(
                            color = color,
                            topLeft = topLeft,
                            size = Size(boxSize, boxSize),
                            cornerRadius = radius,
                        )
                    }
                }
            },
    )
}

@Composable
private fun BoxScope.SubtitleLinesCardArtwork() {
    Box(
        modifier = Modifier
            .matchParentSize()
            .drawWithCache {
                val linePrimary = Color(0xFF1A5056)
                val lineMuted = Color(0xFF163D42)
                val w = size.width
                val h = size.height
                val barH = 10.dp.toPx()
                val corner = CornerRadius(barH / 2f, barH / 2f)
                onDrawBehind {
                    drawRoundRect(
                        color = linePrimary,
                        topLeft = Offset(w * 0.54f, h * 0.16f),
                        size = Size(w * 0.42f, barH),
                        cornerRadius = corner,
                    )
                    drawRoundRect(
                        color = lineMuted,
                        topLeft = Offset(w * 0.64f, h * 0.34f),
                        size = Size(w * 0.32f, barH),
                        cornerRadius = corner,
                    )
                    drawRoundRect(
                        color = linePrimary.copy(alpha = 0.72f),
                        topLeft = Offset(w * 0.58f, h * 0.52f),
                        size = Size(w * 0.36f, barH),
                        cornerRadius = corner,
                    )
                }
            },
    )
}

@Composable
private fun BoxScope.MediaLibraryChevronCardArtwork() {
    Box(
        modifier = Modifier
            .matchParentSize()
            .drawWithCache {
                val color = Color(0xFF1F5424)
                val stroke = Stroke(width = 11.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                val w = size.width
                val h = size.height
                val path = Path().apply {
                    moveTo(w * 0.78f, -10.dp.toPx())
                    lineTo(w * 0.70f, h * 0.30f)
                    lineTo(w * 1.06f, h * 0.42f)
                    moveTo(w * 0.72f, h * 0.28f)
                    lineTo(w * 1.08f, -6.dp.toPx())
                }
                onDrawBehind {
                    drawPath(path, color = color, style = stroke)
                }
            },
    )
}

@Composable
private fun BoxScope.GeneralGearCardArtwork() {
    Box(
        modifier = Modifier
            .matchParentSize()
            .drawWithCache {
                val color = Color(0xFF33394E)
                val center = Offset(size.width * 0.88f, size.height * 0.16f)
                val outerR = 44.dp.toPx()
                val innerR = 34.dp.toPx()
                val holeR = 15.dp.toPx()
                val teeth = 8
                val gearPath = Path().apply {
                    val step = (2.0 * PI / teeth).toFloat()
                    for (i in 0 until teeth) {
                        val a0 = i * step
                        val a1 = a0 + step * 0.18f
                        val a2 = a0 + step * 0.48f
                        val a3 = a0 + step * 0.66f
                        val p0 = Offset(center.x + innerR * cos(a0), center.y + innerR * sin(a0))
                        val p1 = Offset(center.x + outerR * cos(a1), center.y + outerR * sin(a1))
                        val p2 = Offset(center.x + outerR * cos(a2), center.y + outerR * sin(a2))
                        val p3 = Offset(center.x + innerR * cos(a3), center.y + innerR * sin(a3))
                        if (i == 0) moveTo(p0.x, p0.y) else lineTo(p0.x, p0.y)
                        lineTo(p1.x, p1.y)
                        lineTo(p2.x, p2.y)
                        lineTo(p3.x, p3.y)
                    }
                    close()
                }
                onDrawBehind {
                    drawPath(gearPath, color = color)
                    drawCircle(color = SettingsGridCardColor, radius = holeR, center = center)
                }
            },
    )
}

@Composable
private fun BoxScope.WatchPartyShieldCardArtwork() {
    Box(
        modifier = Modifier
            .matchParentSize()
            .drawWithCache {
                val shieldColor = Color(0xFF5A3F21)
                val cx = size.width * 0.85f
                val cy = size.height * 0.48f
                val sw = 40.dp.toPx()
                val sh = 44.dp.toPx()
                val shieldPath = Path().apply {
                    moveTo(cx, cy - sh)
                    cubicTo(cx + sw * 0.55f, cy - sh * 0.85f, cx + sw, cy - sh * 0.68f, cx + sw, cy - sh * 0.52f)
                    lineTo(cx + sw, cy + sh * 0.10f)
                    cubicTo(cx + sw, cy + sh * 0.62f, cx + sw * 0.45f, cy + sh * 0.90f, cx, cy + sh * 1.06f)
                    cubicTo(cx - sw * 0.45f, cy + sh * 0.90f, cx - sw, cy + sh * 0.62f, cx - sw, cy + sh * 0.10f)
                    lineTo(cx - sw, cy - sh * 0.52f)
                    cubicTo(cx - sw, cy - sh * 0.68f, cx - sw * 0.55f, cy - sh * 0.85f, cx, cy - sh)
                    close()
                }
                val lockW = 24.dp.toPx()
                val lockH = 19.dp.toPx()
                val lockTopLeft = Offset(cx - lockW / 2f, cy - 2.dp.toPx())
                val lockCorner = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                val shackleR = 8.dp.toPx()
                val shackleStroke = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round)
                val shackleRect = Rect(
                    left = cx - shackleR,
                    top = lockTopLeft.y - shackleR * 1.15f,
                    right = cx + shackleR,
                    bottom = lockTopLeft.y + shackleR * 0.85f,
                )
                val shacklePath = Path().apply {
                    arcTo(shackleRect, startAngleDegrees = 180f, sweepAngleDegrees = 180f, forceMoveTo = true)
                    lineTo(shackleRect.right, lockTopLeft.y + 3.dp.toPx())
                    moveTo(shackleRect.left, shackleRect.center.y)
                    lineTo(shackleRect.left, lockTopLeft.y + 3.dp.toPx())
                }
                onDrawBehind {
                    rotate(degrees = -12f, pivot = Offset(cx, cy)) {
                        drawPath(shieldPath, color = shieldColor)
                        drawPath(shacklePath, color = SettingsGridCardColor, style = shackleStroke)
                        drawRoundRect(
                            color = SettingsGridCardColor,
                            topLeft = lockTopLeft,
                            size = Size(lockW, lockH),
                            cornerRadius = lockCorner,
                        )
                        drawCircle(
                            color = shieldColor,
                            radius = 2.5.dp.toPx(),
                            center = Offset(cx, lockTopLeft.y + lockH * 0.48f),
                        )
                    }
                }
            },
    )
}

@Composable
private fun BoxScope.DiscordNodesCardArtwork() {
    Box(
        modifier = Modifier
            .matchParentSize()
            .drawWithCache {
                val color = Color(0xFF414E34)
                val stroke = Stroke(width = 6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                val cx = size.width * 0.78f
                val cy = size.height * 0.24f
                val ringR = 19.dp.toPx()
                val dotR = 6.5.dp.toPx()
                val stemPath = Path().apply {
                    moveTo(cx, cy - ringR)
                    lineTo(cx + 3.dp.toPx(), -14.dp.toPx())
                    moveTo(cx - 14.dp.toPx(), -6.dp.toPx())
                    lineTo(cx - 14.dp.toPx(), 12.dp.toPx())
                    moveTo(cx + ringR, cy - 3.dp.toPx())
                    lineTo(size.width + 12.dp.toPx(), cy - 10.dp.toPx())
                }
                onDrawBehind {
                    drawCircle(color = color, radius = ringR, center = Offset(cx, cy), style = stroke)
                    drawCircle(color = color, radius = dotR, center = Offset(cx, cy))
                    drawPath(stemPath, color = color, style = stroke)
                }
            },
    )
}

@Composable
private fun BoxScope.DecoderCubeCardArtwork() {
    Box(
        modifier = Modifier
            .matchParentSize()
            .drawWithCache {
                val color = Color(0xFF474952)
                val cx = size.width * 0.75f
                val cy = size.height * 0.26f
                val r = 20.dp.toPx()
                val dx = r * 0.88f
                val dy = r * 0.50f
                val topFace = Path().apply {
                    moveTo(cx, cy - r)
                    lineTo(cx + dx, cy - dy)
                    lineTo(cx, cy)
                    lineTo(cx - dx, cy - dy)
                    close()
                }
                val leftFace = Path().apply {
                    moveTo(cx - dx, cy - dy)
                    lineTo(cx, cy)
                    lineTo(cx, cy + r)
                    lineTo(cx - dx, cy + dy)
                    close()
                }
                val rightFace = Path().apply {
                    moveTo(cx + dx, cy - dy)
                    lineTo(cx, cy)
                    lineTo(cx, cy + r)
                    lineTo(cx + dx, cy + dy)
                    close()
                }
                val seamW = 2.6.dp.toPx()
                val arcStroke = Stroke(width = 5.5.dp.toPx(), cap = StrokeCap.Round)
                val arcRect = Rect(
                    left = cx - 42.dp.toPx(),
                    top = cy - 40.dp.toPx(),
                    right = cx + 42.dp.toPx(),
                    bottom = cy + 42.dp.toPx(),
                )
                onDrawBehind {
                    drawArc(
                        color = color.copy(alpha = 0.75f),
                        startAngle = -70f,
                        sweepAngle = 125f,
                        useCenter = false,
                        topLeft = arcRect.topLeft,
                        size = arcRect.size,
                        style = arcStroke,
                    )
                    drawLine(
                        color = color.copy(alpha = 0.75f),
                        start = Offset(cx - 22.dp.toPx(), -10.dp.toPx()),
                        end = Offset(cx - 8.dp.toPx(), cy - 16.dp.toPx()),
                        strokeWidth = 5.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                    drawPath(topFace, color = color)
                    drawPath(leftFace, color = color)
                    drawPath(rightFace, color = color)
                    drawLine(SettingsGridCardColor, Offset(cx - dx, cy - dy), Offset(cx, cy), strokeWidth = seamW)
                    drawLine(SettingsGridCardColor, Offset(cx + dx, cy - dy), Offset(cx, cy), strokeWidth = seamW)
                    drawLine(SettingsGridCardColor, Offset(cx, cy), Offset(cx, cy + r), strokeWidth = seamW)
                }
            },
    )
}

@Composable
private fun BoxScope.GesturesFramesCardArtwork() {
    Box(
        modifier = Modifier
            .matchParentSize()
            .drawWithCache {
                val frameFill = Color(0xFF1E1E21)
                val frameBorder = Color(0xFF39393E)
                val frontFill = Color(0xFF3D3D42)
                val w = size.width
                val h = size.height
                val radius = CornerRadius(14.dp.toPx(), 14.dp.toPx())
                val backTopLeft = Offset(w * 0.56f, -14.dp.toPx())
                val backSize = Size(w * 0.26f, h * 0.66f)
                val frontTopLeft = Offset(w * 0.85f, h * 0.34f)
                val frontSize = Size(w * 0.22f, h * 0.82f)
                val borderStroke = Stroke(width = 1.6.dp.toPx())
                onDrawBehind {
                    drawRoundRect(color = frameFill, topLeft = backTopLeft, size = backSize, cornerRadius = radius)
                    drawRoundRect(
                        color = frameBorder,
                        topLeft = backTopLeft,
                        size = backSize,
                        cornerRadius = radius,
                        style = borderStroke,
                    )
                    drawRoundRect(color = frontFill, topLeft = frontTopLeft, size = frontSize, cornerRadius = radius)
                }
            },
    )
}

@Composable
private fun BoxScope.StorageSlabsCardArtwork() {
    Box(
        modifier = Modifier
            .matchParentSize()
            .drawWithCache {
                val slabColor = Color(0xFF617188)
                val topSlabColor = Color(0xFF56657A)
                val w = size.width
                val h = size.height
                val slabW = 104.dp.toPx()
                val slabH = 18.dp.toPx()
                val corner = CornerRadius(5.dp.toPx(), 5.dp.toPx())
                val startX = w - 78.dp.toPx()
                val pivot = Offset(w * 0.86f, h * 0.50f)
                val dotR = 2.4.dp.toPx()
                onDrawBehind {
                    rotate(degrees = 12f, pivot = pivot) {
                        drawRoundRect(
                            color = topSlabColor,
                            topLeft = Offset(startX + 4.dp.toPx(), -10.dp.toPx()),
                            size = Size(slabW, 24.dp.toPx()),
                            cornerRadius = corner,
                        )
                        for (i in 0..2) {
                            val y = 20.dp.toPx() + i * 24.dp.toPx()
                            drawRoundRect(
                                color = slabColor,
                                topLeft = Offset(startX, y),
                                size = Size(slabW, slabH),
                                cornerRadius = corner,
                            )
                            drawCircle(
                                color = SettingsGridCardColor,
                                radius = dotR,
                                center = Offset(startX + 64.dp.toPx(), y + slabH / 2f),
                            )
                        }
                    }
                }
            },
    )
}

@Composable
private fun BoxScope.BackupStackCardArtwork() {
    Box(
        modifier = Modifier
            .matchParentSize()
            .drawWithCache {
                val outer = Color(0xFF3E3354)
                val inner = Color(0xFF2D2540)
                val center = Offset(size.width * 0.84f, size.height * 0.24f)
                val strokeOuter = Stroke(width = 8.dp.toPx(), cap = StrokeCap.Round)
                val strokeInner = Stroke(width = 6.dp.toPx(), cap = StrokeCap.Round)
                onDrawBehind {
                    drawArc(
                        color = outer,
                        startAngle = 110f,
                        sweepAngle = 220f,
                        useCenter = false,
                        topLeft = Offset(center.x - 36.dp.toPx(), center.y - 36.dp.toPx()),
                        size = Size(72.dp.toPx(), 72.dp.toPx()),
                        style = strokeOuter,
                    )
                    drawArc(
                        color = inner,
                        startAngle = 135f,
                        sweepAngle = 190f,
                        useCenter = false,
                        topLeft = Offset(center.x - 20.dp.toPx(), center.y - 20.dp.toPx()),
                        size = Size(40.dp.toPx(), 40.dp.toPx()),
                        style = strokeInner,
                    )
                }
            },
    )
}

@Composable
private fun BoxScope.UpdatesArrowCardArtwork() {
    Box(
        modifier = Modifier
            .matchParentSize()
            .drawWithCache {
                val ring = Color(0xFF244B44)
                val stroke = Stroke(width = 7.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                val cx = size.width * 0.82f
                val cy = size.height * 0.28f
                val chevron = Path().apply {
                    moveTo(cx - 18.dp.toPx(), cy + 6.dp.toPx())
                    lineTo(cx, cy - 12.dp.toPx())
                    lineTo(cx + 18.dp.toPx(), cy + 6.dp.toPx())
                    moveTo(cx, cy - 10.dp.toPx())
                    lineTo(cx, cy + 28.dp.toPx())
                }
                onDrawBehind {
                    drawCircle(
                        color = ring.copy(alpha = 0.55f),
                        radius = 34.dp.toPx(),
                        center = Offset(cx, cy),
                        style = Stroke(width = 4.dp.toPx()),
                    )
                    drawPath(chevron, color = ring, style = stroke)
                }
            },
    )
}

@Composable
private fun BoxScope.ModulesPuzzleCardArtwork() {
    Box(
        modifier = Modifier
            .matchParentSize()
            .drawWithCache {
                val mainFill = Color(0xFF3E3820)
                val accentFill = Color(0xFF282D38)
                val tile = 26.dp.toPx()
                val gap = 6.dp.toPx()
                val baseX = size.width * 0.78f
                val baseY = size.height * 0.14f
                val corner = CornerRadius(8.dp.toPx(), 8.dp.toPx())
                onDrawBehind {
                    rotate(degrees = 14f, pivot = Offset(baseX + tile * 0.5f, baseY + tile * 0.6f)) {
                        drawRoundRect(
                            color = accentFill,
                            topLeft = Offset(baseX - tile - gap, baseY + gap),
                            size = Size(tile, tile),
                            cornerRadius = corner,
                        )
                        drawRoundRect(
                            color = mainFill,
                            topLeft = Offset(baseX, baseY - gap * 0.5f),
                            size = Size(tile, tile),
                            cornerRadius = corner,
                        )
                        drawRoundRect(
                            color = accentFill.copy(alpha = 0.9f),
                            topLeft = Offset(baseX - gap * 0.5f, baseY + tile + gap * 0.5f),
                            size = Size(tile * 0.85f, tile * 0.85f),
                            cornerRadius = corner,
                        )
                        drawCircle(
                            color = Color(0xFFF2D14B).copy(alpha = 0.25f),
                            radius = 5.dp.toPx(),
                            center = Offset(baseX + tile * 0.5f, baseY + tile * 0.5f - gap * 0.5f),
                        )
                    }
                }
            },
    )
}

@Composable
private fun BoxScope.AboutDiamondCardArtwork() {
    Box(
        modifier = Modifier
            .matchParentSize()
            .drawWithCache {
                val fill = Color(0xFF453A2A)
                val accent = Color(0xFF2F281E)
                val cx = size.width * 0.84f
                val cy = size.height * 0.24f
                val r = 34.dp.toPx()
                val diamond = Path().apply {
                    moveTo(cx, cy - r)
                    lineTo(cx + r, cy)
                    lineTo(cx, cy + r)
                    lineTo(cx - r, cy)
                    close()
                }
                onDrawBehind {
                    rotate(degrees = 14f, pivot = Offset(cx, cy)) {
                        drawPath(diamond, color = fill)
                        drawCircle(color = accent, radius = 10.dp.toPx(), center = Offset(cx, cy))
                    }
                }
            },
    )
}

private fun roundedTrianglePath(a: Offset, b: Offset, c: Offset, radius: Float): Path {
    val pts = listOf(a, b, c)
    return Path().apply {
        for (i in 0..2) {
            val prev = pts[(i + 2) % 3]
            val curr = pts[i]
            val next = pts[(i + 1) % 3]
            val toPrev = (prev - curr).normalized()
            val toNext = (next - curr).normalized()
            val start = curr + toPrev * radius
            val end = curr + toNext * radius
            if (i == 0) moveTo(start.x, start.y) else lineTo(start.x, start.y)
            quadraticTo(curr.x, curr.y, end.x, end.y)
        }
        close()
    }
}

private fun Offset.normalized(): Offset {
    val len = hypot(x.toDouble(), y.toDouble()).toFloat()
    return if (len > 0.001f) Offset(x / len, y / len) else Offset.Zero
}
