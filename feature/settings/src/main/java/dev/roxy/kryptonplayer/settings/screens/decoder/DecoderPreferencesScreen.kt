package dev.roxy.kryptonplayer.settings.screens.decoder

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import dev.roxy.kryptonplayer.core.ui.components.RadioTextButton
import dev.roxy.kryptonplayer.core.ui.components.mochyHighlightTarget
import dev.roxy.kryptonplayer.core.ui.theme.JioHotstarFontFamily
import dev.roxy.kryptonplayer.core.ui.theme.KryptonPlayerTheme
import dev.roxy.kryptonplayer.feature.settings.R as SettingsR
import dev.roxy.kryptonplayer.settings.composables.OptionsDialog
import dev.roxy.kryptonplayer.settings.composables.settings.MochyCustomiseSegmented
import dev.roxy.kryptonplayer.settings.composables.settings.MochySettingEntry
import dev.roxy.kryptonplayer.settings.composables.settings.MochySettingsSection
import dev.roxy.kryptonplayer.settings.composables.settings.MochySubColors
import dev.roxy.kryptonplayer.settings.composables.settings.MochySubSearchBar
import dev.roxy.kryptonplayer.settings.composables.settings.MochySubSettingsScaffold
import dev.roxy.kryptonplayer.settings.composables.settings.matchingQuery
import dev.roxy.kryptonplayer.settings.extensions.name

private data class DecoderOptionMeta(
    val shortLabel: String,
    val subtitle: String,
    val badge: String,
    val primaryStage: String,
    val routeSummary: String,
    val iconRes: Int,
)

private fun decoderMeta(priority: DecoderPriority): DecoderOptionMeta = when (priority) {
    DecoderPriority.PREFER_DEVICE -> DecoderOptionMeta(
        shortLabel = "HW+",
        subtitle = "Uses MediaCodec hardware first, falls back to FFmpeg",
        badge = "Recommended",
        primaryStage = "HW+ / MediaCodec",
        routeSummary = "Route: MediaCodec HW+ → FFmpeg SW fallback",
        iconRes = SettingsR.drawable.mochy10_memory,
    )

    DecoderPriority.PREFER_APP -> DecoderOptionMeta(
        shortLabel = "SW",
        subtitle = "Prioritizes bundled FFmpeg software for maximum format support",
        badge = "Software",
        primaryStage = "FFmpeg SW",
        routeSummary = "Route: FFmpeg SW → MediaCodec HW+ fallback",
        iconRes = SettingsR.drawable.mochy10_slow_motion_video,
    )

    DecoderPriority.DEVICE_ONLY -> DecoderOptionMeta(
        shortLabel = "HW Only",
        subtitle = "Enforces strict hardware acceleration for lowest battery draw",
        badge = "Strict HW",
        primaryStage = "MediaCodec HW",
        routeSummary = "Route: Strict MediaCodec hardware pipeline",
        iconRes = SettingsR.drawable.mochy10_lock,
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

@Composable
private fun DecoderPreferencesContent(
    uiState: DecoderPreferencesUiState,
    onEvent: (DecoderPreferencesUiEvent) -> Unit,
    onNavigateUp: () -> Unit,
) {
    val preferences = uiState.preferences
    val activePriorityLabel = preferences.decoderPriority.name()
    val haptic = LocalHapticFeedback.current
    var query by rememberSaveable { mutableStateOf("") }

    val priorityTitle = stringResource(id = R.string.decoder_priority)
    val showPipelineCard = matchesQuery(
        query,
        priorityTitle,
        activePriorityLabel,
        "decoder priority pipeline codec mediacodec ffmpeg hardware software acceleration fallback",
    )

    val modeEntries = DecoderPriority.entries.map { priority ->
        val meta = decoderMeta(priority)
        val selected = priority == preferences.decoderPriority
        MochySettingEntry(
            key = priority.name,
            title = priority.name(),
            description = "${meta.badge} · ${meta.subtitle}",
            iconRes = meta.iconRes,
            keywords = "decoder priority codec ${meta.badge} ${meta.primaryStage} mediacodec ffmpeg hardware software",
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onEvent(DecoderPreferencesUiEvent.UpdateDecoderPriority(priority))
            },
            trailingContent = {
                SelectionDot(selected = selected)
            },
        )
    }.matchingQuery(query)

    MochySubSettingsScaffold(
        title = stringResource(id = R.string.decoder),
        onBack = onNavigateUp,
        searchBar = {
            MochySubSearchBar(
                query = query,
                onQueryChange = { query = it },
                placeholder = "Search decoder settings...",
            )
        },
    ) {
        if (!showPipelineCard && modeEntries.isEmpty()) {
            Text(
                text = "Nothing matches \"$query\"",
                fontFamily = JioHotstarFontFamily,
                fontSize = 15.sp,
                color = Color.White.copy(alpha = 0.6f),
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 12.dp),
            )
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .mochyHighlightTarget("decoder_priority", cornerRadius = 28.dp),
            ) {
                if (showPipelineCard) {
                    DecoderPipelinePreviewCard(
                        selectedPriority = preferences.decoderPriority,
                        activePriorityLabel = activePriorityLabel,
                        onSelectPriority = { priority ->
                            onEvent(DecoderPreferencesUiEvent.UpdateDecoderPriority(priority))
                        },
                        onOpenDialog = {
                            onEvent(DecoderPreferencesUiEvent.ShowDialog(DecoderPreferenceDialog.DecoderPriorityDialog))
                        },
                    )
                    Spacer(modifier = Modifier.height(18.dp))
                }

                if (modeEntries.isNotEmpty()) {
                    MochySettingsSection(
                        title = stringResource(id = R.string.playback),
                        items = modeEntries,
                    )
                }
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

@Composable
private fun DecoderPipelinePreviewCard(
    selectedPriority: DecoderPriority,
    activePriorityLabel: String,
    onSelectPriority: (DecoderPriority) -> Unit,
    onOpenDialog: () -> Unit,
) {
    val activeMeta = decoderMeta(selectedPriority)
    val orderedPriorities = listOf(
        DecoderPriority.PREFER_DEVICE,
        DecoderPriority.PREFER_APP,
        DecoderPriority.DEVICE_ONLY,
    )
    val selectedSegmentIndex = orderedPriorities.indexOf(selectedPriority).coerceAtLeast(0)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(MochySubColors.LabCard)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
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
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(MochySubColors.IconCircle),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(id = SettingsR.drawable.mochy10_memory),
                    contentDescription = null,
                    tint = MochySubColors.IconInk,
                    modifier = Modifier.size(16.dp),
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                Text(
                    text = stringResource(R.string.decoder_priority),
                    fontFamily = JioHotstarFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    color = MochySubColors.Ink,
                )
                Text(
                    text = activePriorityLabel,
                    fontFamily = JioHotstarFontFamily,
                    fontSize = 12.sp,
                    color = MochySubColors.Muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Icon(
                painter = painterResource(id = SettingsR.drawable.mochy10_navigate_next),
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.5f),
                modifier = Modifier.size(20.dp),
            )
        }

        DecoderPipelinePreviewStage(meta = activeMeta)

        MochyCustomiseSegmented(
            options = orderedPriorities.map { decoderMeta(it).shortLabel },
            selectedIndex = selectedSegmentIndex,
            onSelect = { index ->
                onSelectPriority(orderedPriorities[index])
            },
        )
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

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(15.dp))
            .background(MochySubColors.FrameFill)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth(0.86f)
                    .height(14.dp),
            ) {
                val y = size.height / 2f
                drawLine(
                    color = Color.White.copy(alpha = 0.16f),
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = 1.4.dp.toPx(),
                )
                val packetX = size.width * flowProgress
                drawCircle(
                    color = Color.White.copy(alpha = 0.24f),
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

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(MochySubColors.LabCard.copy(alpha = 0.72f))
                .padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(Color.White),
            )
            Text(
                text = meta.routeSummary,
                fontFamily = JioHotstarFontFamily,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Medium,
                color = Color.White.copy(alpha = 0.76f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun PipelineNodePill(
    label: String,
    active: Boolean,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (active) Color.White else MochySubColors.LabRow)
            .padding(horizontal = 7.dp, vertical = 4.dp),
    ) {
        Text(
            text = label,
            fontFamily = JioHotstarFontFamily,
            fontSize = 9.sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
            color = if (active) MochySubColors.Canvas else MochySubColors.Ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SelectionDot(selected: Boolean) {
    if (selected) {
        Box(
            modifier = Modifier
                .size(20.dp)
                .clip(CircleShape)
                .background(Color.White),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(id = SettingsR.drawable.mochy10_check),
                contentDescription = null,
                tint = MochySubColors.Canvas,
                modifier = Modifier.size(13.dp),
            )
        }
    } else {
        Box(
            modifier = Modifier
                .size(20.dp)
                .clip(CircleShape)
                .border(1.4.dp, Color.White.copy(alpha = 0.28f), CircleShape),
        )
    }
}

private fun matchesQuery(query: String, vararg fields: String): Boolean {
    if (query.isBlank()) return true
    val terms = query.trim().lowercase().split(' ').filter { it.isNotBlank() }
    if (terms.isEmpty()) return true
    val haystack = fields.joinToString(" ").lowercase()
    return terms.all { it in haystack }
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
