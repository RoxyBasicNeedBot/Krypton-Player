package dev.roxy.kryptonplayer.feature.player.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.roxy.kryptonplayer.core.common.playback.PlaybackController
import dev.roxy.kryptonplayer.core.ui.R
import dev.roxy.kryptonplayer.core.ui.theme.JioHotstarFontFamily
import dev.roxy.kryptonplayer.feature.player.extensions.displayName
import dev.roxy.kryptonplayer.feature.player.state.PlayerTrackType
import dev.roxy.kryptonplayer.feature.player.state.rememberTracksState
import kotlinx.coroutines.delay

@Composable
fun BoxScope.AudioTrackSelectorView(
    modifier: Modifier = Modifier,
    show: Boolean,
    player: PlaybackController,
    playerPreferences: dev.roxy.kryptonplayer.core.model.PlayerPreferences? = null,
    onUpdatePlayerPreferences: ((dev.roxy.kryptonplayer.core.model.PlayerPreferences) -> dev.roxy.kryptonplayer.core.model.PlayerPreferences) -> Unit = {},
    onDismiss: () -> Unit,
) {
    val audioTracksState = rememberTracksState(player, PlayerTrackType.AUDIO)
    val selectedTrackIndex = audioTracksState.tracks.indexOfFirst { it.isSelected }
    val activeTrackName = if (selectedTrackIndex != -1) {
        audioTracksState.tracks[selectedTrackIndex].displayName(selectedTrackIndex)
    } else {
        null
    }

    var audioBoostEnabled by remember(playerPreferences?.enableVolumeBoost) {
        mutableStateOf(playerPreferences?.enableVolumeBoost ?: true)
    }
    var audioDelayMs by remember { mutableLongStateOf(0L) }
    var toastMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(toastMessage) {
        if (toastMessage != null) {
            delay(1800)
            toastMessage = null
        }
    }

    OverlayView(
        modifier = modifier,
        show = show,
        title = "Audio Settings & Streams",
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Header summary card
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
                            imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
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
                            text = "Audio Streams",
                            fontFamily = JioHotstarFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            color = FamPlayerMonochrome.White,
                        )
                        Text(
                            text = if (activeTrackName != null) {
                                "Active: $activeTrackName"
                            } else {
                                "${audioTracksState.tracks.size} tracks available"
                            },
                            fontFamily = JioHotstarFontFamily,
                            fontSize = 12.sp,
                            color = FamPlayerMonochrome.Muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    FamMonochromeChip(
                        text = "${audioTracksState.tracks.size} tracks",
                        selected = activeTrackName != null,
                    )
                }
            }

            // Audio Tracks List
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FamMonochromeSectionHeader("Available Audio Streams (${audioTracksState.tracks.size})")

                if (audioTracksState.tracks.isEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = FamPlayerMonochrome.Surface2,
                        border = BorderStroke(1.dp, FamPlayerMonochrome.BorderSubtle),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = "No audio tracks detected in media",
                            fontFamily = JioHotstarFontFamily,
                            color = FamPlayerMonochrome.Muted,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                } else {
                    audioTracksState.tracks.forEachIndexed { index, track ->
                        val isSelected = track.isSelected
                        val trackName = track.displayName(index)

                        val channelStr = when (track.channels) {
                            1 -> "Mono"
                            2 -> "Stereo"
                            6 -> "5.1 Surround"
                            8 -> "7.1 Surround"
                            0 -> null
                            else -> "${track.channels} CH"
                        }
                        val sampleRateStr = if (track.sampleRate > 0) "${track.sampleRate / 1000} kHz" else null
                        val codecStr = track.codec?.uppercase()

                        FamMonochromeListRow(
                            title = trackName,
                            badges = listOfNotNull(codecStr, channelStr, sampleRateStr),
                            leadingIcon = Icons.AutoMirrored.Rounded.VolumeUp,
                            selected = isSelected,
                            showRadio = true,
                            onClick = {
                                audioTracksState.switchTrack(index)
                                onDismiss()
                            },
                        )
                    }

                    // Mute / Disable Track Card
                    val isNoneSelected = audioTracksState.tracks.none { it.isSelected }
                    FamMonochromeListRow(
                        title = stringResource(R.string.disable),
                        subtitle = "Mute active audio stream",
                        leadingIcon = Icons.AutoMirrored.Rounded.VolumeOff,
                        selected = isNoneSelected,
                        showRadio = true,
                        onClick = {
                            audioTracksState.switchTrack(-1)
                            onDismiss()
                        },
                    )
                }
            }

            HorizontalDivider(color = FamPlayerMonochrome.BorderSubtle.copy(alpha = 0.7f))

            // Audio Enhancement & Boost
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FamMonochromeSectionHeader("Audio Boost & Enhancement")

                FamMonochromeToggleRow(
                    title = "Audio Volume Boost",
                    subtitle = "Boost volume up to 200% for quiet movies",
                    leadingIcon = Icons.Rounded.GraphicEq,
                    checked = audioBoostEnabled,
                    onCheckedChange = {
                        audioBoostEnabled = it
                        onUpdatePlayerPreferences { pref -> pref.copy(enableVolumeBoost = it) }
                    },
                )
            }

            // Audio Synchronization / Delay
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FamMonochromeSectionHeader("Audio Synchronization (Delay)")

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
                                        imageVector = Icons.Rounded.Sync,
                                        contentDescription = null,
                                        tint = FamPlayerMonochrome.Silver,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                                Text(
                                    text = "Offset Delay",
                                    fontFamily = JioHotstarFontFamily,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.sp,
                                    color = FamPlayerMonochrome.White,
                                )
                            }

                            FamMonochromeChip(
                                text = if (audioDelayMs >= 0) "+${audioDelayMs} ms" else "${audioDelayMs} ms",
                                selected = audioDelayMs != 0L,
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            FamMonochromePillButton(
                                text = "-100ms",
                                primary = false,
                                compact = true,
                                onClick = { audioDelayMs -= 100L },
                                modifier = Modifier.weight(1f),
                            )
                            FamMonochromePillButton(
                                text = "Reset",
                                primary = audioDelayMs != 0L,
                                compact = true,
                                onClick = {
                                    audioDelayMs = 0L
                                    toastMessage = "Audio delay reset to 0 ms"
                                },
                                modifier = Modifier.weight(0.9f),
                            )
                            FamMonochromePillButton(
                                text = "+100ms",
                                primary = false,
                                compact = true,
                                onClick = { audioDelayMs += 100L },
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
