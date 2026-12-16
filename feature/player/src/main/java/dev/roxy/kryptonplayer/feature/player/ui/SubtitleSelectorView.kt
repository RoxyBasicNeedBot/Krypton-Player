package dev.roxy.kryptonplayer.feature.player.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.FormatBold
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.SubtitlesOff
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.roxy.kryptonplayer.core.common.playback.PlaybackController
import dev.roxy.kryptonplayer.core.model.Font
import dev.roxy.kryptonplayer.core.model.PlayerPreferences
import dev.roxy.kryptonplayer.core.ui.R
import dev.roxy.kryptonplayer.core.ui.components.MochyMotion
import dev.roxy.kryptonplayer.core.ui.theme.JioHotstarFontFamily
import dev.roxy.kryptonplayer.feature.player.extensions.displayName
import dev.roxy.kryptonplayer.feature.player.state.PlayerTrackType
import dev.roxy.kryptonplayer.feature.player.state.SubtitleOptionsEvent
import dev.roxy.kryptonplayer.feature.player.state.rememberSubtitleOptionsState
import dev.roxy.kryptonplayer.feature.player.state.rememberTracksState
import kotlinx.coroutines.delay
import java.util.Locale

@Composable
fun BoxScope.SubtitleSelectorView(
    modifier: Modifier = Modifier,
    show: Boolean,
    player: PlaybackController,
    onSelectSubtitleClick: () -> Unit,
    onDownloadOnlineSubtitleClick: () -> Unit = {},
    onEvent: (SubtitleOptionsEvent) -> Unit = {},
    playerPreferences: PlayerPreferences? = null,
    onUpdatePlayerPreferences: ((PlayerPreferences) -> PlayerPreferences) -> Unit = {},
    onDismiss: () -> Unit,
) {
    val subtitleTracksState = rememberTracksState(player, PlayerTrackType.SUBTITLE)
    val subtitleOptionsState = rememberSubtitleOptionsState(player, onEvent)

    val selectedTrackIndex = subtitleTracksState.tracks.indexOfFirst { it.isSelected }
    val activeTrackName = if (selectedTrackIndex != -1) {
        subtitleTracksState.tracks[selectedTrackIndex].displayName(selectedTrackIndex)
    } else {
        null
    }

    var selectedTabIndex by remember { mutableIntStateOf(0) }
    var toastMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(toastMessage) {
        if (toastMessage != null) {
            delay(1800)
            toastMessage = null
        }
    }

    // Subtitle Style states (sync with preferences)
    var currentFontSize by remember(playerPreferences?.subtitleTextSize) {
        mutableFloatStateOf(playerPreferences?.subtitleTextSize?.toFloat() ?: 20f)
    }
    var isBold by remember(playerPreferences?.subtitleTextBold) {
        mutableStateOf(playerPreferences?.subtitleTextBold ?: true)
    }
    var hasBackground by remember(playerPreferences?.subtitleBackground) {
        mutableStateOf(playerPreferences?.subtitleBackground ?: false)
    }
    var selectedFont by remember(playerPreferences?.subtitleFont) {
        mutableStateOf(playerPreferences?.subtitleFont ?: Font.DEFAULT)
    }

    OverlayView(
        modifier = modifier,
        show = show,
        title = "Subtitle Settings",
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Header Summary Card
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = FamPlayerMonochrome.Surface2,
                border = BorderStroke(1.dp, FamPlayerMonochrome.BorderSubtle),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(FamPlayerMonochrome.White),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Subtitles,
                            contentDescription = null,
                            tint = FamPlayerMonochrome.InkOnWhite,
                            modifier = Modifier.size(22.dp),
                        )
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = "Subtitles",
                            fontFamily = JioHotstarFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            color = FamPlayerMonochrome.White,
                        )
                        Text(
                            text = activeTrackName ?: "No Subtitles Active",
                            fontFamily = JioHotstarFontFamily,
                            fontSize = 12.sp,
                            color = FamPlayerMonochrome.Muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    FamMonochromeChip(
                        text = "${subtitleTracksState.tracks.size} tracks",
                        selected = activeTrackName != null,
                    )
                }
            }

            // Pill Navigation Tabs: Tracks, Style, Sync
            FamMonochromePillTabRow(
                tabs = listOf(
                    Icons.AutoMirrored.Rounded.List to "Tracks",
                    Icons.Rounded.Style to "Style",
                    Icons.Rounded.Sync to "Sync",
                ),
                selectedIndex = selectedTabIndex,
                onTabSelected = { selectedTabIndex = it },
            )

            // Tab Content with horizontal slide & fade transitions
            AnimatedContent(
                targetState = selectedTabIndex,
                transitionSpec = {
                    val forward = targetState >= initialState
                    (
                        slideInHorizontally(tween(220, easing = MochyMotion.EaseOut)) { width ->
                            if (forward) width / 5 else -width / 5
                        } + fadeIn(tween(180))
                    ) togetherWith (
                        slideOutHorizontally(tween(180, easing = MochyMotion.EaseInOut)) { width ->
                            if (forward) -width / 5 else width / 5
                        } + fadeOut(tween(150))
                    ) using SizeTransform(clip = false)
                },
                label = "subtitleTabTransition",
            ) { currentTab ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    when (currentTab) {
                        // TAB 0: Tracks & Online Download
                        0 -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                FamMonochromePillButton(
                                    text = "Download Online",
                                    primary = true,
                                    compact = true,
                                    leadingIcon = Icons.Rounded.Download,
                                    onClick = {
                                        onDismiss()
                                        onDownloadOnlineSubtitleClick()
                                    },
                                    modifier = Modifier.weight(1f),
                                )

                                FamMonochromePillButton(
                                    text = "Open Local",
                                    primary = false,
                                    compact = true,
                                    leadingIcon = Icons.Rounded.FolderOpen,
                                    onClick = {
                                        onSelectSubtitleClick()
                                        onDismiss()
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                            }

                            FamMonochromeSectionHeader("Available Tracks (${subtitleTracksState.tracks.size})")

                            if (subtitleTracksState.tracks.isEmpty()) {
                                Surface(
                                    shape = RoundedCornerShape(18.dp),
                                    color = FamPlayerMonochrome.Surface2,
                                    border = BorderStroke(1.dp, FamPlayerMonochrome.BorderSubtle),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        text = "No subtitle tracks found. Tap 'Download Online' above to search subtitles.",
                                        fontFamily = JioHotstarFontFamily,
                                        color = FamPlayerMonochrome.Muted,
                                        fontSize = 13.sp,
                                        modifier = Modifier.padding(16.dp),
                                    )
                                }
                            } else {
                                subtitleTracksState.tracks.forEachIndexed { index, track ->
                                    val isSelected = track.isSelected
                                    val trackName = track.displayName(index)
                                    val mimeStr = track.codec?.uppercase() ?: "TEXT"

                                    FamMonochromeListRow(
                                        title = trackName,
                                        badges = listOf(mimeStr),
                                        leadingIcon = Icons.Rounded.Subtitles,
                                        selected = isSelected,
                                        showRadio = true,
                                        onClick = {
                                            subtitleTracksState.switchTrack(index)
                                            onDismiss()
                                        },
                                    )
                                }

                                // Disable Subtitles Row
                                val isNoneSelected = subtitleTracksState.tracks.none { it.isSelected }
                                FamMonochromeListRow(
                                    title = stringResource(R.string.disable),
                                    subtitle = "Hide subtitle overlay",
                                    leadingIcon = Icons.Rounded.SubtitlesOff,
                                    selected = isNoneSelected,
                                    showRadio = true,
                                    onClick = {
                                        subtitleTracksState.switchTrack(-1)
                                        onDismiss()
                                    },
                                )
                            }
                        }

                        // TAB 1: Subtitle Style & Live Preview
                        1 -> {
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = Color(0xFF0A0A0C),
                                border = BorderStroke(1.dp, FamPlayerMonochrome.BorderSubtle),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(104.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(104.dp)
                                        .background(
                                            Brush.verticalGradient(
                                                listOf(
                                                    FamPlayerMonochrome.Surface2.copy(alpha = 0.45f),
                                                    Color(0xFF08080A),
                                                ),
                                            ),
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    val fontFamily = when (selectedFont) {
                                        Font.DEFAULT -> FontFamily.Default
                                        Font.MONOSPACE -> FontFamily.Monospace
                                        Font.SANS_SERIF -> FontFamily.SansSerif
                                        Font.SERIF -> FontFamily.Serif
                                    }
                                    Box(
                                        modifier = if (hasBackground) {
                                            Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(Color.Black.copy(alpha = 0.85f))
                                                .padding(horizontal = 10.dp, vertical = 5.dp)
                                        } else {
                                            Modifier.padding(horizontal = 12.dp)
                                        },
                                    ) {
                                        Text(
                                            text = "Sample Subtitle Text (Live Preview)",
                                            color = FamPlayerMonochrome.White,
                                            fontSize = (currentFontSize * 0.8f).sp,
                                            fontWeight = if (isBold) FontWeight.Bold else FontWeight.Normal,
                                            fontFamily = fontFamily,
                                            textAlign = TextAlign.Center,
                                        )
                                    }
                                }
                            }

                            // Size Slider Card
                            SubtitleSectionCard(
                                title = "Subtitle Text Size",
                                icon = Icons.Rounded.FormatSize,
                                badgeText = "${currentFontSize.toInt()} sp",
                                badgeHighlighted = true,
                            ) {
                                Slider(
                                    value = currentFontSize,
                                    onValueChange = {
                                        currentFontSize = it
                                        onUpdatePlayerPreferences { prefs -> prefs.copy(subtitleTextSize = it.toInt()) }
                                    },
                                    valueRange = 12f..36f,
                                    steps = 12,
                                    colors = famMonochromeSliderColors(),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }

                            // Font Selector Card
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = FamPlayerMonochrome.Surface2,
                                border = BorderStroke(1.dp, FamPlayerMonochrome.BorderSubtle),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Text(
                                        text = "Font Family",
                                        fontFamily = JioHotstarFontFamily,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 14.sp,
                                        color = FamPlayerMonochrome.White,
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Font.entries.forEach { fontOption ->
                                            val isFontSelected = selectedFont == fontOption
                                            Box(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clip(CircleShape)
                                                    .background(
                                                        if (isFontSelected) FamPlayerMonochrome.White else FamPlayerMonochrome.Surface3,
                                                    )
                                                    .clickable {
                                                        selectedFont = fontOption
                                                        onUpdatePlayerPreferences { prefs -> prefs.copy(subtitleFont = fontOption) }
                                                    }
                                                    .padding(horizontal = 6.dp, vertical = 9.dp),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Text(
                                                    text = fontOption.name.lowercase().replaceFirstChar { it.uppercase() },
                                                    fontFamily = JioHotstarFontFamily,
                                                    fontWeight = if (isFontSelected) FontWeight.Bold else FontWeight.SemiBold,
                                                    fontSize = 11.sp,
                                                    color = if (isFontSelected) FamPlayerMonochrome.InkOnWhite else FamPlayerMonochrome.Silver,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            // Bold & Background Toggles
                            FamMonochromeToggleRow(
                                title = "Bold Subtitle Text",
                                subtitle = "Higher stroke contrast on dark scenes",
                                leadingIcon = Icons.Rounded.FormatBold,
                                checked = isBold,
                                onCheckedChange = {
                                    isBold = it
                                    onUpdatePlayerPreferences { prefs -> prefs.copy(subtitleTextBold = it) }
                                },
                            )

                            FamMonochromeToggleRow(
                                title = "Subtitle Background Box",
                                subtitle = "Add dark translucent box behind captions",
                                leadingIcon = Icons.Rounded.Style,
                                checked = hasBackground,
                                onCheckedChange = {
                                    hasBackground = it
                                    onUpdatePlayerPreferences { prefs -> prefs.copy(subtitleBackground = it) }
                                },
                            )
                        }

                        // TAB 2: Subtitle Synchronization (Delay & Speed)
                        2 -> {
                            val delayVal = subtitleOptionsState.delayMilliseconds
                            SubtitleSectionCard(
                                title = "Subtitle Delay Offset",
                                icon = Icons.Rounded.Sync,
                                badgeText = if (delayVal >= 0) "+${delayVal} ms" else "${delayVal} ms",
                                badgeHighlighted = delayVal != 0L,
                            ) {
                                val delaySteps = listOf(
                                    -500L to "-500",
                                    -50L to "-50",
                                    null to "Reset",
                                    50L to "+50",
                                    500L to "+500",
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    delaySteps.forEach { (delta, label) ->
                                        val isReset = delta == null
                                        val isActiveReset = isReset && delayVal != 0L
                                        Box(
                                            modifier = Modifier
                                                .weight(if (isReset) 1.05f else 1f)
                                                .clip(CircleShape)
                                                .background(
                                                    if (isActiveReset) FamPlayerMonochrome.White else FamPlayerMonochrome.Surface3,
                                                )
                                                .clickable {
                                                    if (delta == null) {
                                                        subtitleOptionsState.setDelay(0L)
                                                        toastMessage = "Subtitle delay reset to 0 ms"
                                                    } else {
                                                        subtitleOptionsState.setDelay(delayVal + delta)
                                                    }
                                                }
                                                .padding(vertical = 10.dp),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(
                                                text = if (isReset) label else "${label}ms",
                                                fontFamily = JioHotstarFontFamily,
                                                fontWeight = if (isActiveReset) FontWeight.Bold else FontWeight.SemiBold,
                                                fontSize = 11.sp,
                                                color = if (isActiveReset) FamPlayerMonochrome.InkOnWhite else FamPlayerMonochrome.White,
                                                maxLines = 1,
                                            )
                                        }
                                    }
                                }
                            }

                            val speedRatio = subtitleOptionsState.speedMultiplier
                            SubtitleSectionCard(
                                title = "Subtitle Speed Ratio",
                                icon = Icons.Rounded.Speed,
                                badgeText = String.format(Locale.US, "%.2fx", speedRatio),
                                badgeHighlighted = kotlin.math.abs(speedRatio - 1f) > 0.001f,
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    FamMonochromePillButton(
                                        text = "-0.05x",
                                        primary = false,
                                        compact = true,
                                        onClick = {
                                            subtitleOptionsState.setSpeed((speedRatio - 0.05f).coerceAtLeast(0.5f))
                                        },
                                        modifier = Modifier.weight(1f),
                                    )
                                    FamMonochromePillButton(
                                        text = "1.00x Reset",
                                        primary = kotlin.math.abs(speedRatio - 1f) > 0.001f,
                                        compact = true,
                                        onClick = {
                                            subtitleOptionsState.setSpeed(1.0f)
                                            toastMessage = "Subtitle speed reset to 1.00x"
                                        },
                                        modifier = Modifier.weight(1.1f),
                                    )
                                    FamMonochromePillButton(
                                        text = "+0.05x",
                                        primary = false,
                                        compact = true,
                                        onClick = {
                                            subtitleOptionsState.setSpeed((speedRatio + 0.05f).coerceAtMost(2.0f))
                                        },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    }

                    FamMonochromeToastBanner(
                        message = toastMessage,
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                }
            }
        }
    }
}

@Composable
private fun SubtitleSectionCard(
    title: String,
    icon: ImageVector,
    badgeText: String,
    badgeHighlighted: Boolean,
    content: @Composable () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = FamPlayerMonochrome.Surface2,
        border = BorderStroke(1.dp, FamPlayerMonochrome.BorderSubtle),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(FamPlayerMonochrome.Surface3),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = FamPlayerMonochrome.Silver,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Text(
                        text = title,
                        fontFamily = JioHotstarFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                        color = FamPlayerMonochrome.White,
                    )
                }

                FamMonochromeChip(
                    text = badgeText,
                    selected = badgeHighlighted,
                )
            }

            content()
        }
    }
}
