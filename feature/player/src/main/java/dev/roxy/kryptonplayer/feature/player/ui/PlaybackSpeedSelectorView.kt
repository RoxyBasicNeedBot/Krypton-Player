package dev.roxy.kryptonplayer.feature.player.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.roxy.kryptonplayer.core.common.extensions.round
import dev.roxy.kryptonplayer.core.common.playback.PlaybackController
import dev.roxy.kryptonplayer.core.ui.R
import dev.roxy.kryptonplayer.core.ui.designsystem.NextIcons
import dev.roxy.kryptonplayer.core.ui.theme.JioHotstarFontFamily
import dev.roxy.kryptonplayer.feature.player.state.rememberPlaybackParametersState
import kotlinx.coroutines.delay

@Composable
fun BoxScope.PlaybackSpeedSelectorView(
    modifier: Modifier = Modifier,
    show: Boolean,
    player: PlaybackController,
) {
    val hapticFeedback = LocalHapticFeedback.current
    val playbackParametersState = rememberPlaybackParametersState(player)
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
        title = stringResource(R.string.select_playback_speed),
    ) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(top = 4.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val minValue = 0.2f
            val maxValue = 4.0f
            val stepSize = 0.1f
            val steps = ((maxValue - minValue) / stepSize).toInt() - 1
            val currentSpeedRounded = playbackParametersState.speed.round(2)

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = FamPlayerMonochrome.Surface2,
                border = BorderStroke(1.dp, FamPlayerMonochrome.BorderSubtle),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FamMonochromeSectionHeader("Fine Speed Control")
                        FamMonochromeChip(
                            text = "${currentSpeedRounded}x",
                            selected = kotlin.math.abs(playbackParametersState.speed - 1.0f) < 0.01f,
                            leadingIcon = NextIcons.Speed,
                            onClick = {
                                playbackParametersState.setPlaybackSpeed(1f)
                                toastMessage = "Speed reset to 1.0x"
                            },
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        FilledTonalIconButton(
                            onClick = {
                                val newSpeed =
                                    (playbackParametersState.speed - stepSize).coerceAtLeast(minValue)
                                playbackParametersState.setPlaybackSpeed(newSpeed)
                            },
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = FamPlayerMonochrome.Surface3,
                                contentColor = FamPlayerMonochrome.White,
                            ),
                            shape = CircleShape,
                            modifier = Modifier.size(44.dp),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_remove),
                                contentDescription = null,
                            )
                        }

                        Text(
                            text = "${currentSpeedRounded}x",
                            fontFamily = JioHotstarFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 28.sp,
                            letterSpacing = (-0.5).sp,
                            color = FamPlayerMonochrome.White,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.weight(1f),
                        )

                        FilledTonalIconButton(
                            onClick = {
                                val newSpeed = (playbackParametersState.speed + stepSize).coerceAtMost(maxValue)
                                playbackParametersState.setPlaybackSpeed(newSpeed)
                            },
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = FamPlayerMonochrome.Surface3,
                                contentColor = FamPlayerMonochrome.White,
                            ),
                            shape = CircleShape,
                            modifier = Modifier.size(44.dp),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_add),
                                contentDescription = null,
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Slider(
                            value = playbackParametersState.speed,
                            valueRange = minValue..maxValue,
                            steps = steps,
                            colors = famMonochromeSliderColors(),
                            onValueChange = {
                                hapticFeedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                playbackParametersState.setPlaybackSpeed(it)
                            },
                            modifier = Modifier.weight(1f),
                        )
                        FilledTonalIconButton(
                            onClick = {
                                playbackParametersState.setPlaybackSpeed(1f)
                                toastMessage = "Speed reset to 1.0x"
                            },
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = FamPlayerMonochrome.Surface3,
                                contentColor = FamPlayerMonochrome.White,
                            ),
                            shape = CircleShape,
                            modifier = Modifier.size(40.dp),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_reset),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }

            FamMonochromeSectionHeader("Quick Presets")
            dev.roxy.kryptonplayer.core.ui.components.PlaybackSpeedPillSelector(
                currentSpeed = playbackParametersState.speed,
                onSpeedSelected = {
                    hapticFeedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    playbackParametersState.setPlaybackSpeed(it)
                },
                speeds = listOf(0.25f, 0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f, 3.0f, 4.0f),
            )

            Spacer(modifier = Modifier.height(2.dp))
            FamMonochromeSectionHeader("Audio Processing")
            FamMonochromeToggleRow(
                title = stringResource(R.string.skip_silence),
                subtitle = "Automatically compress or skip quiet pauses",
                leadingIcon = NextIcons.GraphicEq,
                checked = playbackParametersState.skipSilenceEnabled,
                onCheckedChange = { playbackParametersState.setIsSkipSilenceEnabled(it) },
            )

            FamMonochromeToastBanner(
                message = toastMessage,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
        }
    }
}
