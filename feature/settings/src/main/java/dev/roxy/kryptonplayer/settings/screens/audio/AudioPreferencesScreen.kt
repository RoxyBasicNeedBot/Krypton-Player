package dev.roxy.kryptonplayer.settings.screens.audio

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.roxy.kryptonplayer.core.ui.R
import dev.roxy.kryptonplayer.core.ui.components.ClickablePreferenceItem
import dev.roxy.kryptonplayer.core.ui.components.MochiCategoryHeroCard
import dev.roxy.kryptonplayer.core.ui.components.MochiEffectCard
import dev.roxy.kryptonplayer.core.ui.components.MochiPreviewFrame
import dev.roxy.kryptonplayer.core.ui.components.MochiSectionLabel
import dev.roxy.kryptonplayer.core.ui.components.MochiSettingsColors
import dev.roxy.kryptonplayer.core.ui.components.MochiSubScreenTopBar
import dev.roxy.kryptonplayer.core.ui.components.PreferenceSwitch
import dev.roxy.kryptonplayer.core.ui.components.RadioTextButton
import dev.roxy.kryptonplayer.core.ui.components.mochyHighlightTarget
import dev.roxy.kryptonplayer.core.ui.designsystem.NextIcons
import dev.roxy.kryptonplayer.core.ui.theme.KryptonPlayerTheme
import dev.roxy.kryptonplayer.settings.composables.OptionsDialog
import dev.roxy.kryptonplayer.settings.utils.LocalesHelper
import kotlin.math.PI
import kotlin.math.sin

private val EqBandWeights = floatArrayOf(
    0.58f, 0.72f, 0.88f, 0.96f, 0.84f, 0.92f, 1.00f,
    0.94f, 0.86f, 0.91f, 0.79f, 0.70f, 0.62f, 0.54f,
)

@Composable
fun AudioPreferencesScreen(
    onNavigateUp: () -> Unit,
    viewModel: AudioPreferencesViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    AudioPreferencesContent(
        uiState = uiState,
        onEvent = viewModel::onEvent,
        onNavigateUp = onNavigateUp,
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AudioPreferencesContent(
    uiState: AudioPreferencesUiState,
    onEvent: (AudioPreferencesUiEvent) -> Unit,
    onNavigateUp: () -> Unit,
) {
    val prefs = uiState.preferences
    val languages = remember { listOf(Pair("None", "")) + LocalesHelper.getAvailableLocales() }
    val heroBadges = remember(prefs.enableVolumeBoost, prefs.requireAudioFocus) {
        listOf(
            if (prefs.enableVolumeBoost) "Volume Boost On" else "Unity Gain",
            if (prefs.requireAudioFocus) "Focus Lock" else "Focus Shared",
        )
    }

    Scaffold(
        topBar = {
            MochiSubScreenTopBar(
                title = stringResource(id = R.string.audio),
                subtitle = "Acoustic stage, focus & safety",
                onNavigateUp = onNavigateUp,
            )
        },
        containerColor = MochiSettingsColors.Canvas,
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(state = rememberScrollState())
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 620.dp)
                    .padding(horizontal = 16.dp)
                    .navigationBarsPadding(),
            ) {
                Spacer(modifier = Modifier.height(14.dp))

                MochiCategoryHeroCard(
                    lottieRes = R.raw.mochy_anim_equalizer,
                    title = "Acoustic Engine",
                    subtitle = "Focus handling, headset safety & gain boost",
                    badges = heroBadges,
                    lottieSize = 44.dp,
                    lottieSpeed = 0.7f,
                )

                MochiSectionLabel(text = stringResource(id = R.string.playback))
                Column(
                    modifier = Modifier.mochyHighlightTarget("audio_controls", cornerRadius = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    MochiEffectCard(
                        title = "Audio Stage & Gain Boost",
                        subtitle = if (prefs.enableVolumeBoost) {
                            "Dynamic headroom amplification enabled above system max"
                        } else {
                            "Clean reference gain stage without software boost"
                        },
                        badge = if (prefs.enableVolumeBoost) "BOOST ON" else "NORMAL",
                        enabled = prefs.enableVolumeBoost,
                        onToggle = { onEvent(AudioPreferencesUiEvent.ToggleVolumeBoost) },
                        preview = {
                            AudioEqualizerPreviewStage(enableVolumeBoost = prefs.enableVolumeBoost)
                        },
                        footer = {
                            AudioSafetyStatusStrip(
                                requireAudioFocus = prefs.requireAudioFocus,
                                pauseOnHeadsetDisconnect = prefs.pauseOnHeadsetDisconnect,
                                onToggleFocus = { onEvent(AudioPreferencesUiEvent.ToggleRequireAudioFocus) },
                                onToggleHeadsetPause = { onEvent(AudioPreferencesUiEvent.TogglePauseOnHeadsetDisconnect) },
                            )
                        },
                    )

                    Column(
                        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                    ) {
                        ClickablePreferenceItem(
                            title = stringResource(id = R.string.preferred_audio_lang),
                            description = LocalesHelper.getLocaleDisplayLanguage(prefs.preferredAudioLanguage)
                                .takeIf { it.isNotBlank() } ?: stringResource(R.string.preferred_audio_lang_description),
                            icon = NextIcons.Language,
                            onClick = { onEvent(AudioPreferencesUiEvent.ShowDialog(AudioPreferenceDialog.AudioLanguageDialog)) },
                            isFirstItem = true,
                        )
                        PreferenceSwitch(
                            title = stringResource(R.string.require_audio_focus),
                            description = stringResource(R.string.require_audio_focus_desc),
                            icon = NextIcons.Focus,
                            isChecked = prefs.requireAudioFocus,
                            onClick = { onEvent(AudioPreferencesUiEvent.ToggleRequireAudioFocus) },
                        )
                        PreferenceSwitch(
                            title = stringResource(id = R.string.pause_on_headset_disconnect),
                            description = stringResource(id = R.string.pause_on_headset_disconnect_desc),
                            icon = NextIcons.HeadsetOff,
                            isChecked = prefs.pauseOnHeadsetDisconnect,
                            onClick = { onEvent(AudioPreferencesUiEvent.TogglePauseOnHeadsetDisconnect) },
                        )
                        PreferenceSwitch(
                            title = stringResource(id = R.string.system_volume_panel),
                            description = stringResource(id = R.string.system_volume_panel_desc),
                            icon = NextIcons.Headset,
                            isChecked = prefs.showSystemVolumePanel,
                            onClick = { onEvent(AudioPreferencesUiEvent.ToggleShowSystemVolumePanel) },
                        )
                        PreferenceSwitch(
                            title = stringResource(id = R.string.volume_boost),
                            description = stringResource(id = R.string.volume_boost_desc),
                            icon = NextIcons.VolumeUp,
                            isChecked = prefs.enableVolumeBoost,
                            onClick = { onEvent(AudioPreferencesUiEvent.ToggleVolumeBoost) },
                            isLastItem = true,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }

    uiState.showDialog?.let { showDialog ->
        when (showDialog) {
            AudioPreferenceDialog.AudioLanguageDialog -> {
                OptionsDialog(
                    text = stringResource(id = R.string.preferred_audio_lang),
                    onDismissClick = { onEvent(AudioPreferencesUiEvent.ShowDialog(null)) },
                ) {
                    items(languages) {
                        RadioTextButton(
                            text = it.first,
                            selected = it.second == prefs.preferredAudioLanguage,
                            onClick = {
                                onEvent(AudioPreferencesUiEvent.UpdateAudioLanguage(it.second))
                                onEvent(AudioPreferencesUiEvent.ShowDialog(null))
                            },
                        )
                    }
                }
            }
        }
    }
}

/**
 * Interactive 14-band acoustic frequency visualizer whose peak headroom responds smoothly
 * when software volume boost is enabled.
 */
@Composable
private fun AudioEqualizerPreviewStage(enableVolumeBoost: Boolean) {
    val haptic = LocalHapticFeedback.current
    var isPreviewActive by remember { mutableStateOf(true) }

    val infiniteTransition = rememberInfiniteTransition(label = "audio_eq_stage")
    val phase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "audio_eq_phase",
    )

    val boostGain by animateFloatAsState(
        targetValue = when {
            !isPreviewActive -> 0.24f
            enableVolumeBoost -> 1.0f
            else -> 0.58f
        },
        animationSpec = tween(durationMillis = 260),
        label = "audio_eq_boost",
    )

    MochiPreviewFrame(
        cornerRadius = 14.dp,
        showBottomFade = true,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    isPreviewActive = !isPreviewActive
                }
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.mochy_ic_graphic_eq),
                        contentDescription = null,
                        tint = if (enableVolumeBoost) MochiSettingsColors.TextPrimary else MochiSettingsColors.TextSecondary,
                        modifier = Modifier.size(15.dp),
                    )
                    Text(
                        text = if (enableVolumeBoost) "14-BAND BOOST STAGE" else "14-BAND UNITY STAGE",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.4.sp,
                        ),
                        color = MochiSettingsColors.TextSecondary,
                    )
                }

                Image(
                    painter = painterResource(id = R.drawable.mochy_ic_hires),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .height(17.dp)
                        .width(68.dp)
                        .alpha(if (enableVolumeBoost) 0.92f else 0.55f),
                )
            }

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(68.dp),
            ) {
                val barCount = EqBandWeights.size
                val slotWidth = size.width / barCount
                val barWidth = (slotWidth * 0.52f).coerceIn(6.dp.toPx(), 12.dp.toPx())
                val corner = CornerRadius(barWidth / 2f, barWidth / 2f)
                val maxBarHeight = size.height

                // Subtle headroom threshold rule at 68% height
                val headroomY = size.height * 0.30f
                drawLine(
                    color = Color.White.copy(alpha = if (enableVolumeBoost) 0.14f else 0.06f),
                    start = Offset(0f, headroomY),
                    end = Offset(size.width, headroomY),
                    strokeWidth = 0.75.dp.toPx(),
                )

                for (i in 0 until barCount) {
                    val left = slotWidth * i + (slotWidth - barWidth) / 2f
                    val wave = 0.5f + 0.5f * sin(phase * (1f + (i % 3) * 0.5f) + i * 0.72f)
                    val normalizedHeight = (0.20f + 0.80f * wave * EqBandWeights[i]) * boostGain
                    val activeHeight = (maxBarHeight * normalizedHeight).coerceIn(6.dp.toPx(), maxBarHeight)
                    val top = size.height - activeHeight

                    // Recessed matte track
                    drawRoundRect(
                        color = MochiSettingsColors.Row.copy(alpha = 0.55f),
                        topLeft = Offset(left, 0f),
                        size = Size(barWidth, maxBarHeight),
                        cornerRadius = corner,
                    )

                    // Active frequency bar
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = if (enableVolumeBoost) {
                                listOf(
                                    Color.White,
                                    Color(0xFFC5CAD6),
                                    Color(0xFF7D8392),
                                )
                            } else {
                                listOf(
                                    Color(0xFFA7ADBA),
                                    Color(0xFF6B707D),
                                )
                            },
                            startY = top,
                            endY = size.height,
                        ),
                        topLeft = Offset(left, top),
                        size = Size(barWidth, activeHeight),
                        cornerRadius = corner,
                    )
                }
            }
        }
    }
}

/**
 * Compact interactive footer status chips inside the audio stage card allowing 1-tap toggle
 * of Audio Focus and Pause on Headset Disconnect.
 */
@Composable
private fun AudioSafetyStatusStrip(
    requireAudioFocus: Boolean,
    pauseOnHeadsetDisconnect: Boolean,
    onToggleFocus: () -> Unit,
    onToggleHeadsetPause: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        AudioSafetyPill(
            label = "Audio Focus",
            active = requireAudioFocus,
            onClick = onToggleFocus,
            modifier = Modifier.weight(1f),
        )
        AudioSafetyPill(
            label = "Headset Pause",
            active = pauseOnHeadsetDisconnect,
            onClick = onToggleHeadsetPause,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun AudioSafetyPill(
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bg by animateColorAsState(
        targetValue = if (active) MochiSettingsColors.Row else MochiSettingsColors.Stage,
        animationSpec = tween(durationMillis = 180),
        label = "audio_safety_bg",
    )
    val border by animateColorAsState(
        targetValue = if (active) Color.White.copy(alpha = 0.16f) else MochiSettingsColors.BorderSubtle,
        animationSpec = tween(durationMillis = 180),
        label = "audio_safety_border",
    )

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = bg,
        border = BorderStroke(0.7.dp, border),
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                modifier = Modifier.weight(1f),
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(
                            if (active) MochiSettingsColors.AccentWhite else MochiSettingsColors.TextMuted,
                        ),
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                    color = if (active) MochiSettingsColors.TextPrimary else MochiSettingsColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = if (active) "ON" else "OFF",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
                color = if (active) MochiSettingsColors.TextPrimary else MochiSettingsColors.TextMuted,
            )
        }
    }
}

@PreviewLightDark
@Composable
private fun AudioPreferencesScreenPreview() {
    KryptonPlayerTheme {
        AudioPreferencesContent(
            uiState = AudioPreferencesUiState(),
            onNavigateUp = {},
            onEvent = {},
        )
    }
}
