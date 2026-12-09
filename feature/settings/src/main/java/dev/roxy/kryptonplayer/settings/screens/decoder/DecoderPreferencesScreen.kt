package dev.roxy.kryptonplayer.settings.screens.decoder

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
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
import dev.roxy.kryptonplayer.core.model.DecoderPriority
import dev.roxy.kryptonplayer.core.ui.R
import dev.roxy.kryptonplayer.core.ui.components.MochiCategoryHeroCard
import dev.roxy.kryptonplayer.core.ui.components.MochiPreviewFrame
import dev.roxy.kryptonplayer.core.ui.components.MochiSectionLabel
import dev.roxy.kryptonplayer.core.ui.components.MochiSettingsCard
import dev.roxy.kryptonplayer.core.ui.components.MochiSettingsColors
import dev.roxy.kryptonplayer.core.ui.components.MochiSubScreenTopBar
import dev.roxy.kryptonplayer.core.ui.components.RadioTextButton
import dev.roxy.kryptonplayer.core.ui.components.mochyHighlightTarget
import dev.roxy.kryptonplayer.core.ui.designsystem.NextIcons
import dev.roxy.kryptonplayer.core.ui.theme.KryptonPlayerTheme
import dev.roxy.kryptonplayer.settings.composables.OptionsDialog
import dev.roxy.kryptonplayer.settings.extensions.name

private data class DecoderOptionMeta(
    val subtitle: String,
    val badge: String,
    val primaryStage: String,
    val routeSummary: String,
)

private fun decoderMeta(priority: DecoderPriority): DecoderOptionMeta = when (priority) {
    DecoderPriority.PREFER_DEVICE -> DecoderOptionMeta(
        subtitle = "Uses MediaCodec hardware first, falls back to FFmpeg",
        badge = "RECOMMENDED",
        primaryStage = "HW+ / MediaCodec",
        routeSummary = "Route: MediaCodec HW+ -> FFmpeg SW fallback",
    )

    DecoderPriority.PREFER_APP -> DecoderOptionMeta(
        subtitle = "Prioritizes bundled FFmpeg software for maximum format support",
        badge = "SOFTWARE",
        primaryStage = "FFmpeg SW",
        routeSummary = "Route: FFmpeg SW -> MediaCodec HW+ fallback",
    )

    DecoderPriority.DEVICE_ONLY -> DecoderOptionMeta(
        subtitle = "Enforces strict hardware acceleration for lowest battery draw",
        badge = "STRICT HW",
        primaryStage = "MediaCodec HW",
        routeSummary = "Route: Strict MediaCodec hardware pipeline",
    )
}

@Composable
fun DecoderPreferencesScreen(
    onNavigateUp: () -> Unit,
    viewModel: DecoderPreferencesViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    DecoderPreferencesContent(
        uiState = uiState,
        onEvent = viewModel::onEvent,
        onNavigateUp = onNavigateUp,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DecoderPreferencesContent(
    uiState: DecoderPreferencesUiState,
    onEvent: (DecoderPreferencesUiEvent) -> Unit,
    onNavigateUp: () -> Unit,
) {
    val preferences = uiState.preferences
    val activePriorityLabel = preferences.decoderPriority.name()

    Scaffold(
        topBar = {
            MochiSubScreenTopBar(
                title = stringResource(id = R.string.decoder),
                subtitle = "Video pipeline & codec fallback order",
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
                    lottieRes = R.raw.mochy_anim_decoder_chip,
                    title = "Hardware Acceleration",
                    subtitle = "Video pipeline & codec fallback order",
                    badges = listOf(activePriorityLabel),
                    lottieSize = 44.dp,
                    lottieSpeed = 0.7f,
                )

                MochiSectionLabel(text = stringResource(id = R.string.playback))
                Column(
                    modifier = Modifier.mochyHighlightTarget("decoder_priority", cornerRadius = 24.dp),
                ) {
                    DecoderPipelineStageCard(
                        selectedPriority = preferences.decoderPriority,
                        activePriorityLabel = activePriorityLabel,
                        onSelectPriority = { priority ->
                            onEvent(DecoderPreferencesUiEvent.UpdateDecoderPriority(priority))
                        },
                        onOpenDialog = {
                            onEvent(DecoderPreferencesUiEvent.ShowDialog(DecoderPreferenceDialog.DecoderPriorityDialog))
                        },
                    )
                }

                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }

    uiState.showDialog?.let { showDialog ->
        when (showDialog) {
            DecoderPreferenceDialog.DecoderPriorityDialog -> {
                OptionsDialog(
                    text = stringResource(id = R.string.decoder_priority),
                    onDismissClick = { onEvent(DecoderPreferencesUiEvent.ShowDialog(null)) },
                ) {
                    items(DecoderPriority.entries.toTypedArray()) {
                        RadioTextButton(
                            text = it.name(),
                            selected = it == preferences.decoderPriority,
                            onClick = {
                                onEvent(DecoderPreferencesUiEvent.UpdateDecoderPriority(it))
                                onEvent(DecoderPreferencesUiEvent.ShowDialog(null))
                            },
                        )
                    }
                }
            }
        }
    }
}

/**
 * Interactive Decoder Pipeline Stage Card pairing an animated signal-flow preview
 * (`Container -> Demuxer -> Active Codec -> Surface`) with direct-tap Mochi priority rows.
 */
@Composable
private fun DecoderPipelineStageCard(
    selectedPriority: DecoderPriority,
    activePriorityLabel: String,
    onSelectPriority: (DecoderPriority) -> Unit,
    onOpenDialog: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val activeMeta = decoderMeta(selectedPriority)

    MochiSettingsCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Header row opening the classic OptionsDialog selector on tap
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onOpenDialog)
                    .padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MochiSettingsColors.IconBadge),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.mochy_ic_memory),
                        contentDescription = null,
                        tint = MochiSettingsColors.TextPrimary,
                        modifier = Modifier.size(21.dp),
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = stringResource(R.string.decoder_priority),
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = MochiSettingsColors.TextPrimary,
                    )
                    Text(
                        text = activePriorityLabel,
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
                        color = MochiSettingsColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Icon(
                    painter = painterResource(id = R.drawable.mochy_chevron_right),
                    contentDescription = null,
                    tint = MochiSettingsColors.TextMuted,
                    modifier = Modifier.size(16.dp),
                )
            }

            // Live animated decoder pipeline stage frame
            DecoderPipelinePreviewStage(meta = activeMeta)

            HorizontalDivider(
                thickness = 0.6.dp,
                color = MochiSettingsColors.Divider,
            )

            // Direct-tap selectable Mochi priority cards for all DecoderPriority entries
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DecoderPriority.entries.forEach { priority ->
                    val optionMeta = decoderMeta(priority)
                    DecoderPriorityOptionCard(
                        title = priority.name(),
                        subtitle = optionMeta.subtitle,
                        badge = optionMeta.badge,
                        selected = priority == selectedPriority,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelectPriority(priority)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun DecoderPipelinePreviewStage(meta: DecoderOptionMeta) {
    val transition = rememberInfiniteTransition(label = "decoder_pipeline_flow")
    val flowProgress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "decoder_flow_progress",
    )

    MochiPreviewFrame(cornerRadius = 14.dp) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                // Animated signal path behind stage pills
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth(0.86f)
                        .height(14.dp),
                ) {
                    val y = size.height / 2f
                    drawLine(
                        color = Color.White.copy(alpha = 0.14f),
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = 1.4.dp.toPx(),
                    )
                    val packetX = size.width * flowProgress
                    drawCircle(
                        color = Color.White.copy(alpha = 0.25f),
                        radius = 6.dp.toPx(),
                        center = Offset(packetX, y),
                    )
                    drawCircle(
                        color = Color.White,
                        radius = 2.6.dp.toPx(),
                        center = Offset(packetX, y),
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PipelineNodePill(label = "Container", active = false)
                    PipelineNodePill(label = "Demuxer", active = false)
                    AnimatedContent(
                        targetState = meta.primaryStage,
                        transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
                        label = "decoder_stage_pill",
                        modifier = Modifier.weight(1f, fill = false),
                    ) { stageLabel ->
                        PipelineNodePill(label = stageLabel, active = true)
                    }
                    PipelineNodePill(label = "Surface", active = false)
                }
            }

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(9.dp),
                color = MochiSettingsColors.Card.copy(alpha = 0.85f),
                border = BorderStroke(0.6.dp, MochiSettingsColors.BorderSubtle),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(MochiSettingsColors.AccentWhite),
                    )
                    Text(
                        text = meta.routeSummary,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Medium,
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

@Composable
private fun PipelineNodePill(
    label: String,
    active: Boolean,
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (active) MochiSettingsColors.AccentWhite else MochiSettingsColors.CardElevated,
        border = BorderStroke(
            width = if (active) 0.dp else 0.7.dp,
            color = if (active) Color.Transparent else MochiSettingsColors.Border,
        ),
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 9.sp,
                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
            ),
            color = if (active) MochiSettingsColors.Canvas else MochiSettingsColors.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun DecoderPriorityOptionCard(
    title: String,
    subtitle: String,
    badge: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val borderColor by animateColorAsState(
        targetValue = if (selected) Color.White else MochiSettingsColors.BorderSubtle,
        animationSpec = tween(durationMillis = 180),
        label = "decoder_opt_border",
    )
    val containerColor by animateColorAsState(
        targetValue = if (selected) MochiSettingsColors.CardElevated else MochiSettingsColors.Stage,
        animationSpec = tween(durationMillis = 180),
        label = "decoder_opt_bg",
    )

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = containerColor,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 0.75.dp,
            color = borderColor,
        ),
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = MochiSettingsColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Surface(
                        shape = RoundedCornerShape(5.dp),
                        color = MochiSettingsColors.Row,
                        border = BorderStroke(0.5.dp, MochiSettingsColors.BorderSubtle),
                    ) {
                        Text(
                            text = badge,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.5.dp),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 8.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.3.sp,
                            ),
                            color = if (selected) MochiSettingsColors.TextPrimary else MochiSettingsColors.TextMuted,
                        )
                    }
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                    ),
                    color = MochiSettingsColors.TextSecondary,
                )
            }

            if (selected) {
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(MochiSettingsColors.AccentWhite),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = NextIcons.Check,
                        contentDescription = null,
                        tint = MochiSettingsColors.Canvas,
                        modifier = Modifier.size(13.dp),
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .border(1.2.dp, MochiSettingsColors.Border, CircleShape),
                )
            }
        }
    }
}

@PreviewLightDark
@Composable
private fun DecoderPreferencesScreenPreview() {
    KryptonPlayerTheme {
        DecoderPreferencesContent(
            uiState = DecoderPreferencesUiState(),
            onEvent = {},
            onNavigateUp = {},
        )
    }
}
